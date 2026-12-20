# 05 — Reader data, export/import and sync (data sovereignty)

## Principles

1. **The reader owns everything they create.** Notes, highlights, bookmarks, read marks, reading plans,
   history, settings.
2. **It never leaves the device unless the reader sends it.** No accounts, no server copies, no analytics,
   no crash reports, no Google Auto Backup (see 02).
3. **Open formats.** Exports are readable without the app (JSON for machines, Markdown for people).
4. **The reader picks where copies go.** Sync uses storage the reader already controls.
5. **Nothing is lost silently.** Deletes are soft (tombstones) so sync can propagate them; a 30-day
   "Recently deleted" view lets the reader undo.

## Data model (`userdata.db`, Room)

Every row has: `id` (UUID v4 string, generated on the device), `createdAt`, `updatedAt` (epoch ms, device
clock), `deletedAt` (nullable tombstone), `deviceId` (random UUID per install, for conflict tie-breaks).

| Table | Fields | Notes |
|---|---|---|
| `mark` | `key`, `kind` (verse / lesson / section / word / sermon), `bm` (bool), `hl` (none, yellow, green, blue, rose), `note` (text, Markdown allowed), `quote` (snippet of the free text it's attached to, never licensed text), `label` (e.g. "Genesis 1:3"), `tags` (list) | **`key` format is the website's**, so exports interchange: `v:<book-slug>/<chapter>/<verse>`, `l:<docId>`, section keys as in `reference/pwa.js`. Add `vr:<book-slug>/<c1>:<v1>-<c2>:<v2>` for verse ranges and `w:<Strong's>` for word notes. One row per key. |
| `read` | `key` (`l:<docId>`, `ch:<book-slug>/<c>`), `readOn` (YYYY-MM-DD) | Lessons and Bible chapters read |
| `plan` | `type` (series / mcheyne / custom), `series`, `startLessonId`, `pace` (daily, weekly, self), `startedOn`, `active` | Mirrors the site's plan object |
| `history` | `target` (route), `title`, `openedAt` | Last-read position per screen; capped (e.g. 500 rows) and clearable |
| `collection` | `name`, `items` (list of mark keys) | Optional (Phase 4): teacher's lesson-prep folders |
| `settings` | key/value | Also exported, except device-specific ones |

## Export

Settings › Your data › **Export**. Produces, via the Storage Access Framework "Create document" picker
(the reader chooses the place: Downloads, SD card, Google Drive, Dropbox, Nextcloud, …):

1. **`readinghisword-<date>.json`** — the full data set, a superset of the website's format:
```json
{ "app": "readinghisword", "format": 2, "exported": "2026-12-20T15:04:05Z", "device": "<deviceId>",
  "license": "Your own notes. The app is public domain (CC0).",
  "marks": { "v:genesis/1/3": {"bm": true, "hl": "yellow", "note": "…", "ts": 1797000000000,
                               "id": "…", "created": …, "deleted": null, "tags": []} },
  "read":  { "l:<docId>": "2026-12-14", "ch:genesis/1": "2026-12-15" },
  "plans": [ … ], "collections": [ … ], "settings": { … } }
```
   `format: 2` adds fields; a format-1 reader (the website) ignores unknown fields, and the app imports
   format-1 files from the website. Document both in `docs/export-format.md` in the app repo.
   *As built (Phase 4, see `docs/export-format.md`):* the website reads `marks` and `read` as they are, so
   tombstones go in a separate `deleted` map (in `marks` the website would show them as empty notes), and
   `read` keeps the website's bare lesson ids (`"<docId>": "2026-12-14"`, chapters as `ch:…`), with every
   read record's metadata and un-read tombstones in `readInfo`. Marks carry their device as `dev`.
2. **Optionally `readinghisword-notes-<date>.md`** — human-readable: grouped by book and lesson, each
   note under a heading with its reference, the quoted text, highlight color and date.
3. **Optional encryption:** "Protect with a passphrase" wraps the JSON in a documented envelope:
   `{"app":"readinghisword","enc":"AES-256-GCM","kdf":"PBKDF2-HMAC-SHA256","iter":310000,"salt":…, "iv":…, "data":…}`
   (base64 fields). No passphrase recovery; say so plainly.

## Import

Accepts website exports (format 1), app exports (format 2, plain or encrypted) and old website
`migrate.html` data. **Merge rule (same as the website):** per key, the newer `ts`/`updatedAt` wins;
tombstones win over older edits; ties broken by `deviceId`. Read marks: keep the earliest date. Show a
summary ("12 new, 3 updated, 0 conflicts") and offer Undo (snapshot before import).

## Sync through the reader's own storage

**One mechanism covers every provider:** Android's Storage Access Framework. Google Drive, Dropbox,
OneDrive, Nextcloud, Syncthing folders and SD cards all appear in the system file picker as document
providers. The app needs no SDKs, no API keys and no accounts of its own.

- Settings › Your data › **Sync** › "Choose a sync file or folder". The reader picks a folder (e.g. in their
  Drive). The app takes a persistable URI permission and stores the URI.
- The app keeps **one sync file per device** in that folder: `rhw-sync-<deviceId>.json` (same format as
  export, optionally encrypted with the reader's passphrase). Writing only your own file avoids write
  conflicts between devices on providers with weak locking.
- **Sync = read every `rhw-sync-*.json` in the folder, merge into the local DB (rule above), then write
  this device's file.** Run when the app opens, when it goes to the background after changes (debounced),
  and on demand ("Sync now"). Use WorkManager with a network constraint only if the provider needs it
  (SAF hides this; just handle IO errors and retry).
- Show the last successful sync time and any error in plain words. Never block reading on sync.
- Tombstones older than 90 days, present in every device file, can be compacted.
- "Stop syncing" releases the URI permission and leaves the files where they are.

## What the app must never do

- Send reader data anywhere other than a place the reader picked.
- Include licensed Bible text (NIV, ESV, NASB, CSB, NKJV, NLT, …) in notes, exports or share text. Quote
  snippets only from free versions (same rule as the website's `pwa.js`).
- Read the reader's files beyond the sync folder or chosen import file.

## Tests (required)

- Round-trip: export → wipe → import reproduces the DB exactly.
- Website format-1 sample imports correctly (write fixture files from `reference/pwa.js` behavior).
- Two simulated devices with conflicting edits and deletes converge to the same state after two syncs,
  in any order.
- Encrypted export decrypts with the right passphrase and fails cleanly with a wrong one.
- Room migration tests for every schema version.

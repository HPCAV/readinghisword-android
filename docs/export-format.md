# Reading His Word export files

The reader's own data (bookmarks, highlights, notes, what they have read, reading plans) leaves the device
only as a file they save somewhere they choose (More › Your data, or Notes › Your data). This page
describes those files so they can be read without the app. Code: `app/src/main/kotlin/com/readinghisword/app/userdata/`
(`ExportFormat.kt`, `ExportCrypto.kt`, `MarkdownExport.kt`, `UserDataMerge.kt`).

Files never contain licensed Bible text: a mark's `text` is a verse from a free version the reader had
on screen (the app holds no licensed versions), and `snip` is the opening words of Dick's outline section.

## Format 1 (the website)

Written by readinghisword.com (`study/pwa.js`, `exportData`), file name `reading-his-word-notes-<date>.json`:

```json
{ "app": "readinghisword", "format": 1, "exported": "2026-12-14T18:22:05.112Z",
  "license": "Your own notes. The app is public domain (CC0).",
  "marks": { "v:genesis/1/3": { "t": "verse", "ref": "genesis/1/3", "label": "Genesis 1:3",
                                "href": "#/genesis/1/3", "text": "And God said…", "textId": "KJV",
                                "hl": "yellow", "note": "…", "bm": true, "ts": 1797000000000 } },
  "read": { "<lessonId>": "2026-12-14" },
  "plan": { "series": "genesis", "start": "<lessonId>", "cadence": "daily", "startDate": "2026-12-14",
            "remind": null, "created": 1797000000500 } }
```

- `marks` — one object per key. Keys: `v:<book-slug>/<c>/<v>` (verse), `l:<lessonId>` (lesson),
  `o:<lessonId>:<section>` (outline section; `sec` is the section's number from 0, `snip` its opening words).
  The app adds `vr:<book-slug>/<c1>:<v1>-<c2>:<v2>` (verse range) and `w:<Strong's>` (word).
  Fields: `t` (verse / lesson / outline), `lesson`, `sec`, `snip`, `label`, `href` (in-app links `#/…` only),
  `hl` ("" or yellow / green / blue / rose), `note`, `bm`, `ref`, `text`, `textId`, `ts` (last change, epoch ms).
  Importers keep only these fields; an unknown color becomes yellow.
- `read` — lesson id → the day it was marked read (YYYY-MM-DD). Keys are **bare lesson ids**, as the
  website looks them up.
- `plan` — the website's one reading plan, or `null`.

## Format 2 (the app)

File name `readinghisword-<date>.json`. A **superset of format 1**: `app`, `marks`, `read` and `plan` keep
exactly their format-1 meaning, so the website imports an app export as it is (it ignores the rest), and
nothing the website would misread is put in them. Everything else is in new fields.

```json
{ "app": "readinghisword", "format": 2, "exported": "2026-12-20T15:04:05Z", "device": "<deviceId>",
  "license": "Your own notes. The app is public domain (CC0).",
  "marks":   { "v:genesis/1/3": { …format-1 fields…, "ts": 1797000000000,
                                  "id": "<uuid>", "created": 1796000000000, "dev": "<deviceId>", "tags": ["creation"] } },
  "deleted": { "v:exodus/3/14": { …the mark as it was…, "ts": …, "id": …, "created": …, "dev": …, "tags": [],
                                  "deleted": 1797000500000 } },
  "read":    { "<lessonId>": "2026-12-14", "ch:genesis/1": "2026-12-15" },
  "readInfo": { "l:<lessonId>": { "on": "2026-12-14", "id": …, "created": …, "ts": …, "dev": … },
                "l:<other>":    { "on": "2026-12-03", "id": …, "created": …, "ts": …, "dev": …, "deleted": 1797000600000 } },
  "plan":    { …the current plan, website shape… },
  "plans":   [ { "id": …, "type": "series", "series": "genesis", "startLessonId": …, "pace": "daily",
                 "startedOn": "2026-12-14", "active": true, "plan": { …website shape… },
                 "created": …, "ts": …, "dev": … } ],
  "collections": [ { "id": …, "name": "Sunday class", "items": ["v:genesis/1/1", "l:<lessonId>"],
                     "created": …, "ts": …, "dev": … } ],
  "history": [ { "target": "lesson/<lessonId>", "title": "…", "openedAt": …, "id": …, "created": …, "ts": …, "dev": … } ],
  "settings": { "<key>": { "value": <any JSON>, "id": …, "created": …, "ts": …, "dev": … } } }
```

Every record carries `id` (UUID), `created`, `ts` (last change, epoch ms), `dev` (the device that made the
change) and, for a soft delete (tombstone), `deleted` (epoch ms). Differences from the sketch in
`docs/kit/05-USER-DATA-AND-SYNC.md`, both for the website's sake:

- **Deleted marks are in `deleted`, not in `marks`.** The website would show a tombstone in `marks` as an
  empty note. A tombstone keeps the mark's content for 30 days (so it can be restored), then only the key
  and times; bare tombstones are dropped after 90 days.
- **`read` keeps bare lesson ids** (the website's shape); chapters read are `ch:<book-slug>/<c>`.
  `readInfo` has every read record, un-read ones (tombstones) included, keyed `l:<lessonId>` / `ch:…`.
  An importer that knows `readInfo` uses it; entries only in `read` count as read on that day.

Settings whose key starts with `device.` (such as this install's `device.id`) are never exported.

Missing fields are fine: an importer treats a missing `id` as a stable id derived from the key, a missing
`created` as `ts`, a missing `dev` as `""`.

## Importing and merging

The app imports format 1 (website), format 2 (plain or protected) and the old `migrate.html` dump of the
study.readinghisword.com localStorage (`{"rhw.app.marks": "<json>", …}`). The merge is a pure function
(`UserDataMerge.merge`), the same one Phase 5's sync folder will use:

1. Per key, the **newer change wins** (`ts`, or `deleted` if later).
2. A **tombstone wins** over an older edit and over an edit at the same moment.
3. Remaining ties go to the larger `dev`, then to the record's content, so every device picks the same one.
4. **Read marks keep the earliest date** when both copies say "read".
5. A format-1 `plan` is taken only when the reader has no plan (the website's rule); format-2 `plans` merge
   by `id` like everything else, and the current plan is the most recently changed active one.

The result does not depend on the order copies are merged in (tests: `UserDataMergeTest`). The app shows
a summary ("New: 3 · Updated: 1 · Deleted: 0 · Conflicts: 1"; a conflict is an item where the reader's own newer
version was kept over a different one in the file) and offers **Undo**, which puts back the snapshot taken
just before the import.

## Markdown notes (optional)

`readinghisword-notes-<date>.md`, for people: Bible marks grouped by book in Bible order, then lesson
marks grouped by lesson. Each item is a `####` heading with its reference, the quoted text (with the
version), a line with highlight color, bookmark and date, any tags, then the note. Deleted marks are left
out. It is not read back by the importer; keep the JSON for that.

## Protected files (passphrase)

"Protect with a passphrase" wraps the whole format-2 JSON in this envelope:

```json
{ "app": "readinghisword", "enc": "AES-256-GCM", "kdf": "PBKDF2-HMAC-SHA256", "iter": 310000,
  "salt": "<base64, 16 bytes>", "iv": "<base64, 12 bytes>", "data": "<base64: ciphertext followed by the 16-byte tag>" }
```

- Key: PBKDF2-HMAC-SHA256 over the passphrase's UTF-8 bytes, with `salt` and `iter` iterations, 32 bytes.
- Cipher: AES-256-GCM with `iv`, 128-bit tag appended to the ciphertext (the layout Java, WebCrypto and
  Python's `cryptography` use), no additional data. The plaintext is the UTF-8 format-2 JSON.
- Base64 is standard (RFC 4648, with padding). Salt and IV are new for every file.
- A wrong passphrase (or a damaged file) fails the GCM check; the app says "That passphrase doesn't open
  this file" and changes nothing. **There is no recovery**: without the passphrase nobody can read the file.

Opening one without the app (Python 3 with the `cryptography` package):

```python
import base64, json, sys, getpass
from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.kdf.pbkdf2 import PBKDF2HMAC
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

env = json.load(open(sys.argv[1]))
b = lambda k: base64.b64decode(env[k])
key = PBKDF2HMAC(algorithm=hashes.SHA256(), length=32, salt=b("salt"), iterations=env["iter"]) \
    .derive(getpass.getpass("Passphrase: ").encode("utf-8"))
print(AESGCM(key).decrypt(b("iv"), b("data"), None).decode("utf-8"))
```

In a browser, the same with WebCrypto: `importKey("raw", passphraseBytes, "PBKDF2")`, `deriveKey({name:
"PBKDF2", hash: "SHA-256", salt, iterations: iter}, …, {name: "AES-GCM", length: 256})`, then
`decrypt({name: "AES-GCM", iv}, key, data)`.

## On the device

`userdata.db` (Room; schema in `app/schemas/`, one JSON per version, tested in `UserDataMigrationTest`).
Tables `mark`, `read`, `plan`, `history` (last 500 screens), `collection`, `settings`, each row with `id`,
`createdAt`, `updatedAt`, `deletedAt`, `deviceId`. Up to version 0.4 the data was in
`files/userdata/userdata.json`; the first start of a newer version moves it into the database and keeps
the file as `files/userdata/userdata.before-db.json`. The database is excluded from Google's automatic
backup like the rest of the app's files.

## Sync folder (Phase 5)

Settings › Your data › **Sync between your devices**: the reader picks a folder with the system picker (any
document provider: Google Drive, Dropbox, OneDrive, Nextcloud, Syncthing, an SD card); the app keeps a
persistable permission to it and nothing else. Code: `app/…/userdata/sync/`.

- Each device writes only its own file, **`rhw-sync-<deviceId>.json`**: the format-2 export above, in the
  passphrase envelope when the reader set a sync passphrase (kept in the app's private preferences on each
  device, never in the folder; the same passphrase on every device). Other devices' files are only read.
- **A sync** reads every `rhw-sync-*.json`, merges them in memory with the rule above, writes the result into
  `userdata.db` in one transaction, then replaces the own file: a temporary `rhw-tmp-<deviceId>.part` is
  written and read back, then renamed into place (or, where the provider can't rename, the file is rewritten
  and read back). The own file isn't rewritten when nothing changed. A file that can't be read (damaged,
  another passphrase) is skipped and named in the status; the rest still sync.
- **When:** the app opens; the app goes to the background after changes (3 s later); "Sync now".
- **Tombstones** older than 90 days are dropped only when every device's file has the tombstone too or has no
  copy of the record (and every file could be read), so a stale device can't bring a deleted record back.
  While a folder is set, the start-up housekeeping keeps old tombstones for this rule.
- **Stop syncing** gives the folder permission back to Android and leaves every file where it is.

Tests: `SyncEngineTest` (three devices in every order through a plain directory behind the same `SyncFolder`
interface the SAF folder implements; a write cut off half-way; passphrases right and wrong; compaction).

## Shared notes (Notes › share button)

The bookmarks, highlights and notes the reader ticks, as text for another app (an AI chat, an email): the same
layout as the Markdown notes, opening with a short explanation of what is quoted, and with `**My note:**` before
each note. It goes through Android's share sheet or the clipboard, to the app the reader picks; over 100,000
characters it is shared as a `.txt` file. It is not read back by the importer.

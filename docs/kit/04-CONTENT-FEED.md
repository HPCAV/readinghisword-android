# 04 — The content feed (Phase 0: small additions to the website)

The app never scrapes web pages. The website publishes an **app feed** under `https://readinghisword.com/app/v1/`
that describes everything the app can download, as versioned **packs**. Building the feed is Phase 0 and
happens in the website's own infrastructure, following its rules (free hosting, no npm dependencies in
`build/build.mjs`, URLs never change).

## Where the files live today

- **Lessons and the outline site** are built by GitHub Actions from the repo `HPCAV/readinghisword.com`
  (`build/build.mjs`), hourly, and uploaded by FTPS to Namecheap `public_html`.
- **Study Tools data** (`/study/data/…`, the Bible folders, sermons, audio) lives only on the Namecheap
  server (`/home/readqrbm/public_html/study`), uploaded through cPanel. It is *not* in git.

So the feed has two producers:

1. **`build/build.mjs`** (GitHub Actions) writes the lesson packs: `/app/v1/lessons/…` (see below) and
   `/app/v1/packs/outlines-en.json`. It already has every outline's HTML in memory.
2. **`/app/v1/make-manifest.php`** on the server, run by a cPanel cron job (free) every hour at :45 (after
   the :23 site build) and on demand. It hashes the files under `public_html/study` and `public_html/app/v1`,
   writes one file list per pack, builds zip bundles for packs whose content changed, and writes
   `manifest.json` last (atomically: write to a temp name, then rename). It must be idempotent and cheap
   when nothing changed (keep a cache of path → mtime, size, sha256).

## Manifest

`GET /app/v1/manifest.json` (small, < 50 KB; served with `Cache-Control: no-cache` and an ETag):

```json
{
  "format": 1,
  "generated": "2026-12-20T14:45:03Z",
  "minAppVersion": 1,
  "packs": [
    {
      "id": "outlines-en",
      "kind": "outlines",            // outlines | bible | study-book | words | audio | sermons | sermons-lang | dict | topics | images | extras | ui
      "lang": "en",
      "title": "Lesson outlines (English)",
      "version": "sha256 of the pack's file list (first 16 hex)",
      "bytes": 3812345,              // sum of files
      "files": 352,
      "list": "packs/outlines-en.json",
      "bundle": "bundles/outlines-en-<version>.zip",   // optional; whole pack in one download
      "bundleBytes": 912345,
      "requires": [],                 // other pack ids this one needs
      "license": "CC0-1.0"
    }
  ]
}
```

`GET /app/v1/packs/<id>.json` — the file list:

```json
{ "id": "bible-kjv", "version": "…", "base": "/study/kjv/",
  "files": [ { "p": "Gen.json", "b": 208143, "h": "<sha256 hex>" }, … ] }
```

File URLs are `base + p` (so most packs point at the existing `/study/…` files; nothing is duplicated).
`h` is the SHA-256 of the file bytes as served (no transfer encoding). The app verifies every file.

## Packs to publish

| Pack id | Contents (existing paths) | Approx. size | Default |
|---|---|---|---|
| `lessons-index` | `/series.json`, `/search.json`, plus `/app/v1/lessons/index.json` (new, see below) | 0.1 MB | Bundled in the APK and refreshed |
| `outlines-en` | `/app/v1/lessons/en/<docId>.html` (new: clean outline HTML, one per lesson) | ~4 MB | **Bundled in the APK** |
| `outlines-<lang>` (24) | `/study/data/outlines/<lang>/*.html` + `index.json` | ~4–6 MB each | **Auto on first launch for the reader's language** |
| `figures` | `/study/data/dick-figures.json`, `/study/figures/*.svg` | ~3 MB | Bundled |
| `bible-<dir>` (~58) | `/study/<dir>/<BookId>.json` | 1–13 MB each | Reader's default version auto on first launch; English KJV bundled |
| `study-<book-slug>` (66) | `/study/data/<book-slug>/<c>.json` | 0.8–17 MB each; 416 MB total | Reader chooses |
| `words` | `/study/data/words/*.json` | 78 MB | Reader chooses |
| `audio` | `/study/audio/*.mp3` (bundle only; list from `/study/data/audio.json`) | 41 MB | Reader chooses |
| `dict` | `/study/data/dict/**` | ? (measure) | Reader chooses |
| `topics` | `/study/data/topics/**`, `/study/data/extra/harmony.json` | ? | Reader chooses |
| `images-<book-slug>` | `/study/data/images/bypassage/<book>.json` + the thumbs it lists | ? | Reader chooses |
| `sermons-index` | `/study/data/sermons/*.json` (66 books + `<lang>.json` lists of translated ids) | 3.0 MB | Auto: the app queues it once on launch |
| `sermons-by-<id prefix>` (~95) | `/study/sermons/<id>.html` (`spurgeon-0660` → `sermons-by-spurgeon`) | 0.04–52 MB (Spurgeon 52 MB, Maclaren 25 MB) | Reader chooses (offered when a sermon isn't on the device) |
| `sermons-<lang>` (23) | `/study/sermons/<lang>/*.html` | 2.5–19 MB | Reader chooses |
| `bios` | `/study/commentators/**`, `/study/preachers/**` (HTML in 25 languages + 8.7 MB of portraits) | 33.5 MB | Feed says auto; the app offers it when a bio is opened (too big to fetch unasked) |
| `plans` | `/app/v1/plans/mcheyne.json` (new, from the M'Cheyne page's data) | < 0.1 MB | Bundled |
| `ui` | `/app/v1/ui/strings-<lang>.json` (new, generated from `study/i18n.js`, so string fixes reach the app without a release) | ~60 KB per language | Bundled; refreshed |

Measure the "?" sizes in Phase 0 and fill them in.

Gap found in Phase 6 (Dec 20, 2026): the word study panel also reads `/study/data/extra/kjvcounts/<H|G><nn>.json`
(KJV word counts) and `/study/data/syn/bystrong.json`, `syn/trench.json`, `syn/girdlestone.json` (synonyms), but no
pack in the live feed lists them (`words` has base `/study/data/words/`; `topics` carries only `extra/harmony.json`).
The app looks these paths up in any pack on the device whose `base` contains them, so adding them to a pack with base
`/study/data/` (e.g. the `topics` pack, or a new `words-extra`) makes them work with no app change.

## New lesson files (built by `build/build.mjs`)

- `/app/v1/lessons/index.json`:
  `[{id, series, order, date, passage, heading, url, updated, translated: {"es": {passage, heading}, …}}]`
  — `updated` is the Google Doc's modified time; the localized passage/heading come from what the build
  already knows (book names from `build/langs.json`, headings from the translation files).
- `/app/v1/lessons/en/<docId>.html`: just the `<article class="card outline">…</article>` fragment, with
  figures *not* inlined (the app inserts them from `figures`, as the site does), all links absolute.
- Keep the docId as the key everywhere: it's stable across renames, and it's what reader data refers to
  (`l:<docId>`).

## Bundled content and APK size

- Ship in the base APK (assets, stored uncompressed where it speeds reading, or as one zip):
  `lessons-index`, `outlines-en`, `figures`, `bible-kjv`, `plans`, `ui`, the fonts. Target ≤ 25 MB of
  content. The app copies them into the content store on first launch and records their versions, so
  later updates are just diffs.
- **Keeping packs current (Phase 6, Dec 21, 2026):** on app start, at most once a day (counted from the last
  check the feed answered), WorkManager runs a quiet feed check (`ContentEngine.refreshCatalogs`, any network,
  waits while offline, never shown). Every pack on the device whose version changed is queued: the catalog packs
  (`ui`, `lessons-index`, `outlines-*`, `figures`, `plans`, `study-core`, `sermons-index`) under the usual rule
  (any network up to 5 MB, larger as the reader chose); everything else (Bibles, study, sermons, bios, …) only on
  an unmetered network, even when the reader allows mobile data for their own downloads. A download the reader
  queued is left alone, and "Check for updates" moves a waiting background update onto the reader's rule.
  Installed packs reach open screens through `ContentEvents.generation`. Translated-sermon languages are the
  `<lang>.json` files of the installed `sermons-index` (no list in the app).
- **First launch, reader's language ≠ English:** the app immediately (with the reader's consent on
  metered networks) downloads `outlines-<lang>` and the default `bible-<dir>` for that language. The UI is
  usable in English content meanwhile, and shows progress. Downloads resume after interruptions.
- Optional (decide in Phase 1 with Dick): a Play Asset Delivery install-time pack containing all 24
  `outlines-<lang>` packs (~100 MB raw, much less zipped) so non-English readers have their outlines with
  no first-launch download at all. Trade-off: every install gets bigger.

## Offline transfer ("sneakernet")

For readers with no internet at all: the app can **export** any installed pack (or a chosen set) as a
single `.rhwpack` file (a zip containing the pack JSON files and the content files) and **import** such
a file from storage, Bluetooth, SD card or a messaging app. Hashes are verified on import against the
pack list inside the file; the file can be older than the live manifest (the app updates it later when
online). This lets one connected person equip a whole class.

## Versioning rules

- `format` changes only with incompatible manifest changes; the app refuses newer formats and asks the
  reader to update the app.
- Pack ids never change. A retired pack stays in the manifest with `"retired": true` for at least a year.
- Content URLs follow the site's rule: permanent. New layouts get new paths, old ones keep working.

## Assetlinks (for deep links and Play)

Publish `/.well-known/assetlinks.json` with the app's package name and the SHA-256 fingerprint of the
**Play App Signing** key (from Play Console › App integrity), plus the upload key's fingerprint for test
builds. Verify with Google's Digital Asset Links tester. Keep the existing `/.well-known/` certificate
renewal files untouched.

# 02 — Architecture

## Stack

| Concern | Choice | Why |
|---|---|---|
| Language | Kotlin (latest stable) | Standard for Android |
| UI | Jetpack Compose + Material 3, Material 3 adaptive (list-detail, supporting pane) | Phone/tablet layouts from one code path |
| Navigation | Navigation Compose with type-safe routes | Deep links map cleanly |
| Database | Room on SQLite, with FTS4 tables for search | Offline content and reader data |
| Preferences | DataStore (Proto or Preferences) | Settings |
| Background work | WorkManager (unique, chained, constrained work) | Resumable downloads that survive reboots |
| Networking | OkHttp (HTTP/2, disk cache off; the app manages its own files) | Range requests, ETags |
| JSON | kotlinx.serialization (streaming for big files) | Chapter files are up to ~600 KB |
| Rich HTML (outlines, commentaries, lexicon entries, sermons) | A single shared `WebView` renderer with local CSS and fonts, fed from local files only (no network access from the WebView: `blockNetworkLoads = true`) | These texts are HTML with lists, tables, Hebrew/Greek, figures; reimplementing HTML rendering natively is not worth it |
| Images | Coil, loading local files only | Figures, teaching images |
| DI | Hilt or manual (Koin is fine too) | Builder's choice; keep it simple |
| Tests | JUnit, Robolectric, Compose UI tests, Room migration tests | CI can run them without an emulator |
| Build/CI | Gradle (Kotlin DSL), GitHub Actions: build, test, lint, assemble release AAB | Free |

**Not allowed:** Firebase, Google Analytics, Crashlytics, any ad or attribution SDK, any library that
phones home. Google Play Services must not be required (the app must run on devices without them, e.g.
Huawei, de-Googled phones, and in China). Check every dependency for network behavior.

## Repository

- New public repo **`HPCAV/readinghisword-android`** (Dick creates it or authorizes the builder to).
  License: CC0 1.0 (`LICENSE`, same text as the website's), with a `NOTICE` listing third-party licenses
  (fonts: OFL; libraries: Apache 2.0; Bible texts: see 03).
- Package name / applicationId: **`com.readinghisword.app`**.
- The website repo **`HPCAV/readinghisword.com`** stays separate. Phase 0 adds the content feed there
  (see `04-CONTENT-FEED.md`), following that repo's rules: `build/build.mjs` is plain Node with no npm
  dependencies; the Study Tools data lives on the Namecheap server, not in git.

## Modules

```
app/                 Application, navigation graph, deep links, adaptive scaffold
core/design/         Theme (colors, type, shapes), components, RTL helpers, the HTML renderer
core/i18n/           25-language strings (generated from reference/ui-all.json + i18n.js), book names, number formats
core/ref/            Passage reference parser (port of reference/ref.js) and formatter
core/content/        Content repository: manifest, packs, file store, Room DAOs for content, search index
core/download/       WorkManager workers: manifest refresh, pack download, verify, install, remove
core/userdata/       Notes, highlights, bookmarks, reading history, plans (Room DB separate from content DB)
core/sync/           Export/import (JSON + Markdown), Storage Access Framework sync, encryption
feature/lessons/     Library, series, lesson reader, outline translations, figures
feature/bible/       Chapter reader, parallel versions, verse actions
feature/study/       Interlinear, word panel, lexicons, commentaries, cross-references, dictionaries, topics, harmony, images, audio
feature/sermons/     Sermons by passage, preachers, commentator and preacher bios
feature/plans/       Lesson plans (series from a chosen lesson), M'Cheyne
feature/library/     Downloads & storage screen, settings, about, licenses
```

## Two databases, never mixed

1. **`content.db`** — rebuildable from downloaded packs. Can be deleted and re-created at any time.
   Holds indexes (lessons, series, books, verse texts for search via FTS, sermon index, dictionary index).
   Large HTML blobs (commentary, lexicon entries, sermons) stay as files on disk, referenced by path, so
   the DB stays small and fast.
2. **`userdata.db`** — the reader's own data. Never deleted by the app except at the reader's explicit
   request. Schema in `05-USER-DATA-AND-SYNC.md`. Room migrations are mandatory and tested; a lost
   migration means lost notes.

Set `android:allowBackup="false"` and provide `dataExtractionRules` that exclude both databases from
Google's automatic cloud backup and device-to-device transfer, *unless* Dick decides otherwise. Reasoning:
the reader, not Google, decides where copies go (export/sync). Mention this on the About/Privacy screen.

## Offline model

- **Content is packs.** A pack is a named, versioned set of files (e.g. `outlines-en`, `outlines-es`,
  `bible-kjv`, `study-genesis`, `words`, `audio`). The manifest (`/app/v1/manifest.json`) lists every
  pack with its files, sizes and SHA-256 hashes. See `04-CONTENT-FEED.md`.
- **Install = download every file into a staging folder, verify hashes, then atomically move the folder
  into place and index it.** A partly downloaded pack is never visible to the UI.
- **Update = diff by hash.** Only changed files are fetched. Lessons change weekly (new outlines,
  occasional typo fixes), so `outlines-*` packs update often and cheaply.
- **Resumable:** each file is fetched with `Range` if a partial file exists; WorkManager retries with
  exponential backoff; work is unique per pack, so restarts don't duplicate.
- **Constraints:** default "Wi-Fi or unmetered only" for packs over 5 MB; the reader can allow mobile data.
  Respect Data Saver.
- **Bundled content** (works on first launch before any download) ships in the app: see 04 for the
  size budget and how to choose what goes in the base APK versus Play Asset Delivery install-time packs.
- **Storage:** app-specific internal storage (`filesDir/content/<pack>/`). Show used and free space.
  Handle `ENOSPC` gracefully (pause, tell the reader, offer to remove packs).
- **Online-only extras** (if Dick approves licensed translations through API.Bible): fetched on demand,
  never stored beyond what the license allows, clearly marked "needs internet".

## Rendering text

- **Bible text** (plain strings): native Compose `Text` with `AnnotatedString` (verse numbers,
  highlights, note markers). Use `LazyColumn` per chapter. Parallel versions: columns on tablets,
  stacked per verse on phones (the site's "prow" layout).
- **HTML content:** one `WebView`-based composable with a fixed local stylesheet (derived from the site's
  `style.css`), local fonts, `dir` and `lang` set from the content's language, links intercepted and routed
  natively (verse references like `<a class="ref" data-r="2Ki.13.25">` open the Bible screen). JavaScript
  off unless a feature truly needs it. Pool and reuse WebViews; they're expensive on low-end devices.
- **Long outlines:** the outline HTML uses nested `<ol>` with `list-style-type` decimal → lower-alpha →
  lower-roman; keep the site's numbering exactly (Dick reads them aloud in class by number).

## Search (offline)

- FTS4 tables in `content.db`: lessons (title, passage, heading, series, plain outline text), verse text
  for each installed Bible version, dictionary headwords, Nave topics, sermon titles.
- Passage references are parsed first (`core/ref`): "Gen 1:1", "1. Mose 3", "约翰福音 3:16", "يوحنا ٣:١٦"
  jump straight to the passage.
- Results grouped by type, with the reader's language first.

## Performance budgets (on a 2 GB RAM, Android 8 phone)

- Cold start to the last-read screen: < 2 s.
- Open a saved chapter with 3 parallel versions: < 300 ms.
- Open a lesson: < 400 ms.
- APK/AAB base download: keep under ~40 MB if possible (see 04 for what's bundled).

# Reading His Word — Android app project kit

This kit is everything an AI developer (or a human one) needs to build the native Android app for
ReadingHisWord.com from scratch. It was prepared on Dec 19, 2026 from the live site and its GitHub repo.

**Owner:** Dick Clark (Google Play developer account under crotalus@gmail.com, "Reading His Word").
**Contact address for the Play listing:** play@readinghisword.com (forwards to Dick).

## How to use this kit

1. Give the builder the whole folder (upload it as project knowledge, or attach the zip).
2. Paste the **starting prompt** below as the first message.
3. The builder works phase by phase (see `08-PHASES.md`). Each phase ends with a short report to Dick and
   an installable test build. Dick approves before the next phase starts.

## Files, in reading order

| File | What it covers |
|---|---|
| `01-PRODUCT-BRIEF.md` | What the app is, for whom, Dick's decisions, standing rules, non-goals |
| `02-ARCHITECTURE.md` | Kotlin/Compose stack, modules, offline model, storage, downloads |
| `03-CONTENT-SOURCES.md` | Every content source on readinghisword.com, with formats, sizes and licenses |
| `04-CONTENT-FEED.md` | The small additions the website needs so the app can download and update content (Phase 0) |
| `05-USER-DATA-AND-SYNC.md` | Notes, highlights, bookmarks, reading history: data model, export/import, sync through the reader's own storage |
| `06-UI-SPEC.md` | Screens, navigation, phone and tablet layouts, design tokens, accessibility |
| `07-LANGUAGES.md` | The 25 interface languages, RTL, fonts, book names, the passage parser |
| `08-PHASES.md` | The build plan: phases, deliverables, acceptance checks, effort estimates |
| `09-PLAY-RELEASE.md` | Play Console setup, closed testing (12 testers × 14 days), data-safety answers, privacy policy draft |
| `10-RULES-FOR-THE-BUILDER.md` | Guardrails: what never to do, what needs Dick's approval |
| `assets/` | Logo files (SVG master, 1024 px mark, horizontal lockups) |
| `reference/` | Source files from the website to port or reuse (strings, passage parser, export format) |
| `reference/samples/` | Real samples of every data format the app reads |

## Starting prompt (paste this into the builder's first message)

> You are building the native Android app for ReadingHisWord.com, a free, public-domain library of Dick
> Clark's Sunday School lesson outlines with Bible study tools. Read every file in this kit before writing
> code, starting with README.md and 10-RULES-FOR-THE-BUILDER.md. Work strictly phase by phase as
> 08-PHASES.md lays out. Before starting a phase, restate its deliverables and acceptance checks in a few
> lines and list anything you need from Dick. At the end of each phase, give Dick an installable debug
> build, a short report of what changed, and the results of the acceptance checks. Never store keys or
> passwords in the repo or in chat. Ask Dick before anything that costs money, changes the website's
> URLs or behavior, or can't be undone. Keep the app offline-first: every feature must work with no
> connection once its content is on the device, and no reader data may ever leave the device except
> where the reader explicitly sends it.

## What is already decided (Dick, Dec 19, 2026)

- **Native Android app** (Kotlin), Google Play only for now. iPhone/iPad readers keep using the website,
  which is already installable and works offline.
- **Fully usable with intermittent internet.** Not every Bible version is available offline (licensed
  translations such as NIV, ESV, NASB, CSB can't be).
- **Tablet-friendly.**
- **On the device after install, before the reader picks more:** all lesson outlines (English), the
  outline translations in the reader's language, and one full Bible in the reader's language.
- **Data sovereignty:** notes, highlights, bookmarks and reading history stay on the device and are
  never sent to Dick or anyone else. Readers can export/import them in open formats and sync them
  through storage they own (their own Google Drive, Dropbox, Nextcloud, or a folder).

# 08 — Build plan

Each phase ends with: an installable build (debug APK, plus an AAB once Play is set up), a short report
to Dick (what changed, what to try, anything he must decide), and the acceptance checks below passing in
CI where they can be automated. Dick approves before the next phase.

Effort estimates are in model tokens for an AI builder doing the work agentically (reading, writing,
building, debugging), as a rough guide to scale. They assume a capable coding model and include rework.

| Phase | Scope | Est. tokens |
|---|---|---|
| 0 | Content feed on the website | 0.5–1M |
| 1 | App skeleton, design system, languages, content engine | 2–3M |
| 2 | Lessons | 1.5–2.5M |
| 3 | Bible reader (text) | 2–3M |
| 4 | Notes, plans, export/import | 1.5–2.5M |
| 5 | Sync and encrypted backup, pack transfer | 1–2M |
| **→ Closed test can start here (first useful release)** | | **~9–14M so far** |
| 6 | Study tools: interlinear, word studies, commentaries, cross-refs, dictionaries, topics, harmony, images, audio | 6–10M |
| 7 | Sermons, preachers and commentator bios, translated sermons | 2–3M |
| 8 | Tablet polish, accessibility, performance, 25-language QA | 3–5M |
| 9 | Production release on Play | 0.5–1M |
| **Total** | | **~21–34M** |

## Phase 0 — Content feed (website)

Deliverables: `04-CONTENT-FEED.md` implemented: `build/build.mjs` writes `/app/v1/lessons/index.json` and
`/app/v1/lessons/en/<docId>.html`; `make-manifest.php` + cron writes pack lists, bundles and
`manifest.json`; `plans/mcheyne.json`; `ui/strings-<lang>.json`; the default-Bible-per-language table
(approved by Dick); measured sizes for every pack.

Acceptance:
- `manifest.json` validates against a JSON Schema committed to the website repo.
- Every file in every pack list downloads and matches its hash (a checker script, run in CI or by hand).
- Re-running the manifest job with no content changes changes nothing (same versions, same ETag).
- A new outline added in Drive appears in `outlines-en` within ~1 hour of the site build.
- The website itself is unchanged for visitors (no URL changes; existing pages pass the site's checks).

## Phase 1 — Skeleton, design system, languages, content engine

Deliverables: repo, CI (build, unit tests, lint, debug APK artifact), theme and components, fonts,
adaptive scaffold with the five destinations (placeholders), first-run flow, 25-language strings
generated from `i18n.js` with RTL working, `core/ref` parser port with golden tests, content store
(manifest refresh, pack install/update/remove with staging + hash verification, WorkManager, Wi-Fi-only
setting, storage screen skeleton), bundled packs copied on first launch, `.rhwpack` export/import.

Acceptance:
- Fresh install in airplane mode: app opens, language picker works, English content counts are right.
- Kill the app or toggle airplane mode mid-download 20 times: the pack ends up installed exactly once,
  with all hashes verified, no partial pack ever visible.
- An updated pack downloads only changed files (verify by request log).
- Parser golden tests: 100 % match with `ref.js` output.
- Arabic UI mirrors correctly; Latin digits in references.

## Phase 2 — Lessons

Deliverables: Today (basic), series list, series page, lesson reader with figures, translations with the
AI note and English toggle, verse-reference peek, read marks, lesson search, share/print/read-aloud,
deep links for `/lessons/…`, `/l/<docId>/`, `/series/<slug>/` (needs `assetlinks.json` once signed).

Acceptance:
- All ~350 outlines render with numbering identical to the website (spot-check 20 across series, plus a
  scripted structural comparison of list depths and counts).
- Figures appear after the right items for every lesson listed in `dick-figures.json`.
- Works with no connection after first launch (English) and after the language core pack (others).

## Phase 3 — Bible reader (text)

Deliverables: book/chapter navigation, reference box, 1–4 parallel versions, versions download screen
(by language), plain-text mode without study data, verse actions (copy/share with license notices), text
search per installed version (FTS), read-aloud, chapter read marks.

Acceptance:
- Every installed version opens every chapter; known gaps (BLT OT, Canisius Daniel, ONPU Psalms) show a
  clear message, not a blank.
- License notices shown wherever a CC BY-SA / BY-ND / BY text is displayed or shared.
- Chapter open < 300 ms with 3 versions on a low-end test device.

## Phase 4 — Notes, plans, export/import

Deliverables: marks (bookmark, highlight, note) on verses, ranges, lessons and outline sections; Notes
screen; reading plans (series from a chosen lesson with daily/weekly/self pace, M'Cheyne); Today screen
complete; reminders through the system calendar or a local notification (reader's choice, no server);
export (JSON, Markdown, encrypted), import (website format 1 and app format 2), Recently deleted.

Acceptance: the tests in `05-USER-DATA-AND-SYNC.md` (round-trip, website import, migrations).

## Phase 5 — Sync, backups, offline transfer polish

Deliverables: SAF folder sync with per-device files, status UI, conflict handling, passphrase option;
`.rhwpack` multi-pack export for equipping other devices.

Acceptance: two-device convergence tests; sync to a Google Drive folder and a Nextcloud folder on real
devices; pulling the network mid-sync never corrupts local data.

### → Closed test (Play) starts after Phase 5
See `09-PLAY-RELEASE.md`. The 14-day clock runs while Phases 6–8 continue; push only well-tested builds to
the closed track during those 14 days.

## Phase 6 — Study tools

Deliverables: per-book study packs; interlinear under verses (site's "Interlinear" setting); word study
panel (lexicons in the site's order: strongs, bdb, gesenius, thayer, abbott, lsj, tbesh, tbesg; concordance;
etymology & usage; LXX notes; synonyms), pronunciations (audio pack) and device TTS fallback; commentaries
(intro, prologue, verse comments, ranges, "nearest preceding" logic as on the site); cross-references with
votes; "Dick Clark on this passage" (sections of his outlines covering the verses); dictionaries (Easton,
Smith, ISBE) with in-text links; Nave's topics; KJV word counts; Harmony of the Gospels; teaching images;
Door43 notes for hi/te/ta.

Acceptance: feature parity checklist against the website's Study Tools (make it in Phase 6 by walking the
site), verified offline with the packs installed; HTML content links (`a.ref[data-r]`) all route natively.

## Phase 7 — Sermons and bios

Deliverables: sermons by passage (book/chapter lists, sermons on the chosen verse first), sermon reader,
translated sermons per language, preacher and commentator bios with portraits, downloadable sermon
packs.

## Phase 8 — Polish

Deliverables: three-pane tablet layouts tuned, keyboard/mouse, dark mode review, TalkBack pass, font
scaling to 200 %, performance on a 2 GB device, battery/network audit (no wakeups without downloads),
string review in all 25 languages (screenshots per language for Dick or native reviewers).

## Phase 9 — Production

Deliverables: production access application, store listing in the languages Dick chooses, release notes,
staged rollout. See `09-PLAY-RELEASE.md`.

## What Dick needs to provide or decide (collect early)

1. Create/authorize the GitHub repo `HPCAV/readinghisword-android`.
2. Approve the default Bible per language (Phase 0).
3. Keep the upload key safe (the builder generates it on Dick's machine or Dick generates it; it never
   goes into the repo or chat).
4. 12+ closed testers (Gmail accounts) who'll stay opted in for 14 days.
5. A test phone and ideally a tablet (any Android 8+), plus one cheap/old phone.
6. Whether licensed translations should ever be in the app (default: no).
7. Store listing text approval and screenshots approval.

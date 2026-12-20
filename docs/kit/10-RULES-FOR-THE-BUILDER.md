# 10 — Rules for the builder

## Never
- Commit, paste or log keys, passwords, keystores or tokens. Not in the repo, CI logs or chat. If Dick
  needs to enter one, stop and ask him to type it himself.
- Add analytics, crash reporting, ads, attribution, A/B testing or any SDK that sends data anywhere.
- Require Google Play Services or a Google account to use the app.
- Send reader data anywhere except a place the reader chose (export file, sync folder).
- Store or quote licensed Bible text (NIV, ESV, NASB, CSB, NKJV, NLT, CEV, GNT, and any API-only version).
- Change the substance of Dick's outlines or any published text. Typos you notice go in a list for Dick.
- Change, move or remove any existing URL on readinghisword.com, or the Apps Script backend's deployment
  URL. New paths only (`/app/v1/…`, `/privacy/`, `/.well-known/assetlinks.json`).
- Use communist flags or the current Russian state flag; follow the site's badge set.
- Spend money or sign up for paid services (or free tiers that need a card) without Dick's approval.

## Ask Dick first
- Anything hard to undo: publishing to a track other than internal, changing the package name, rotating
  keys, deleting server files, bulk changes to the website's data.
- Default Bible per language, licensed-translation policy, store listing text and screenshots, the
  privacy policy wording.
- Any change to the website beyond the Phase 0 feed and the privacy page.

## Website rules (if you touch `HPCAV/readinghisword.com`)
- `build/build.mjs` is plain Node (20+) with **no npm packages, frameworks or bundlers**.
- Every web page must read fine without JavaScript.
- Drive is the source of truth for outlines; never copy outline text into the repo.
- Run `node build/build.mjs` locally and check the pages before committing; after committing confirm the
  "Build and deploy site" GitHub Actions run succeeded.
- Study Tools files on the server: commit the source copy in `study/` first, run
  `node scripts/check-study.mjs`, then upload through cPanel. Bump `?v=` stamps for changed JS/CSS.
- Everything the site and app publish of their own is CC0; keep the notices (footer, About, LICENSE).

## Working style
- Phase by phase (`08-PHASES.md`). Restate the phase's deliverables and checks before starting.
- Small, reviewable commits with clear messages; tests with every feature; CI green before reporting.
- Report briefly: what changed, how to try it, what Dick must decide. Name lessons by date and passage,
  not by file id.
- Spelling of names and places follows the ESV; American spelling in UI text written in English.
- When something in this kit turns out to be wrong (a format changed, a size is off), fix the kit's
  document in the app repo's `docs/` and say so in the report.

# 03 — Content sources (as they exist on readinghisword.com today)

All URLs are on `https://readinghisword.com`. Real samples of each format are in `reference/samples/`.
Sizes are from `/study/data/sizes.json` (Dec 19, 2026).

**The app must not hit these URLs directly in production.** It downloads packs listed in the app manifest
(`04-CONTENT-FEED.md`), whose files are these same files (or copies of them). This section documents the
formats so the app can parse them.

## 1. Lessons (Dick's outlines, English)

| What | URL | Format |
|---|---|---|
| Series list | `/series.json` | `[{slug, title, order, n, current}]` — `current: true` is the series still being written |
| Every lesson | `/search.json` | `[{id, u, p, h, s, ss, d}]` — id = Google Doc id (stable), u = page path `/lessons/<date>-<passage>/`, p = passage ("Genesis 1"), h = heading ("It Was Good"), s = series title, ss = series slug, d = date (YYYY-MM-DD) |
| Lesson page | `/lessons/<date>-<passage>/` | Full HTML page; the outline is inside `<article class="card outline">` |
| Lesson as text | `/lessons/<date>-<passage>/outline.txt` | Plain text with bullets |
| Stable link | `/l/<docId>/` | Redirects to the lesson page (used in emails) |

Order within a series is by date. ~350 lessons; a new one most weeks. Outline HTML is small (≈5–15 KB
each). Phase 0 adds clean per-lesson outline HTML files for the app so it doesn't scrape full pages.

**Figures in lessons:** `/study/data/dick-figures.json` maps a lesson path to figures:
`{"/lessons/2022-11-13-2-kings-15/": [{"near": "<phrase in an outline item>", "html": "<figure>…</figure>"}]}`.
Each figure goes right after the outline item whose text contains `near` (same rule as the site).
Local SVGs are under `/study/figures/`.

**Study resources** (hand-built pages such as the Rulers of Israel chart): `/resources/<id>/`.

## 2. Outline translations (AI-translated, 24 languages)

| What | URL | Format |
|---|---|---|
| Which lessons are translated | `/study/data/outlines/<lang>/index.json` | Array of lesson paths `["/lessons/2018-09-09-what-is-a-prophet/", …]` (350 for most languages) |
| One translated outline | `/study/data/outlines/<lang>/<key>.html` | `<key>` = the lesson path with leading/trailing `/` removed and `/` → `~`, e.g. `lessons~2018-09-16-hosea-1-3.html`. HTML fragment: `<article class="card outline" id="outline">…` |

Localized passage names and lesson page titles: `/<lang>/lessons/<slug>/` (the `<title>`). Phase 0 should
put translated passage and heading into the app manifest instead. Translated outlines must show the
site's AI-translation note (string `trNote` in the language pack) and link to the English original.

## 3. Bible texts

### Built into the Study Tools chapter data (8 English public-domain versions)
KJV, BSB, WEB, ASV, YLT, Darby, Geneva 1599, Douay-Rheims (DRC, realigned to KJV numbering). Also
published one file per book: `/study/<dir>/<BookId>.json` with dirs `kjv bsb web asv ylt darby geneva drc`.

### Free versions in other languages (~50 dirs)
`/study/<dir>/<BookId>.json`, e.g. `/study/kjv/Gen.json`. Format: `{"<chapter>": {"<verse>": "text"}}`.
BookId is the 3-letter id from `meta.json` (`Gen`, `Exo`, … `Rev`). All are aligned to **KJV verse
numbering** (Synodal and Hebrew numbering were remapped), except where noted in the manifest.

- The list, with language, name, source and notes: `reference/bibles-MANIFEST.json` (from the repo's
  `langpacks/bibles/MANIFEST.json`) and the `LOCALDIR` / `LIVE` tables in the Study Tools' `app.js`
  (excerpted in `reference/appjs-bible-tables.js`).
- Sizes per book per dir: `sizes.json` → `local.<dir>.<BookId>` (bytes). Whole versions are 1–13 MB.
- **Licenses:** most are public domain. Exceptions that must show their notice: Biblica Open versions
  (OCCB, OCCBT, ONEN, IRV/OTCV/OTSA/TAIRV/TEIRV family, ONAV, ONBV, ONBVP, OVCB, OPLNT …) are CC BY-SA 4.0;
  UBG is CC BY-ND; PDDPT is CC BY 4.0; FEB is CC BY-SA 4.0. Each version's notice string is in `app.js`
  (`LIVE[].notice`); copy them verbatim into the app's version metadata. Gaps: BLT is NT only; Canisius
  (PCV1939) lacks Daniel; ONPU lacks Psalms.

### Default Bible per language (for the bundled "one full Bible")
Use the Study Tools' default for each language: the first free (non-licensed) id in that language pack's `defaultTr` list in `reference/i18n.js` (`PACKS.<code>.defaultTr`; English's list is in `app.js`: KJV, NIV, NASB, CSB, BSB);
e.g. English KJV (or BSB, Dick to confirm), Spanish RVR1909, French LSG, Chinese CUVS (zh) / CUVT (zh-TW),
Arabic AVD (Van Dyck), Hindi HCV/IRV, Korean KRV, Vietnamese VI1934, Portuguese ALM1911/BLT… The builder
must produce the full table from `i18n.js` in Phase 0 and get Dick's OK.

### Licensed versions (NIV, ESV, NASB, CSB, NKJV, NLT, …)
Fetched live through the site's `/study/api.php` with keys kept on the server. **Not for the app v1.**
API.Bible's terms tie keys to an application and require usage reporting (FUMS); ESV has its own terms.
If Dick wants them in the app later, it needs its own API.Bible registration and terms review; they would
be online-only and never stored.

## 4. Study data (per chapter)

| What | URL | Size |
|---|---|---|
| Books | `/study/data/meta.json` | `{books: [{id, slug, name, chapters, t: "ot"/"nt"}]}` |
| Chapter | `/study/data/<book-slug>/<chapter>.json` | 416 MB for all 1,189 chapters; Genesis 16.8 MB |
| Word studies | `/study/data/words/<prefix>.json` (G26.json holds G2600–G2699 etc.) | 153 files, 78 MB |
| Pronunciations | `/study/audio/<Strong's>.mp3`, list in `/study/data/audio.json` | 13,942 files, 41 MB |
| Sizes | `/study/data/sizes.json` | per book, per local Bible dir, words, audio |

**Chapter file shape** (`reference/samples/chapter-genesis-1.trimmed.json`):
```
{ chapter, lang,
  intro:    {henry, clarke, jfb, kd: html},        // commentary introductions to the chapter
  prologue: {henry, gill, jfb, kd: html},          // book prologues (chapter 1 only)
  verses: [ { v,
              texts: {KJV, BSB, WEB, ASV, YLT, Darby, Geneva, DRC},
              words: [ {s: Strong's, lemma, tr: translit, gl: gloss, m: morph code, md: morph description, sx, g} ],
              comm:  {henry, clarke, gill, jfb, kd, calvin, luther, rashi, scofield, geneva, kant, …: html},
              commRange: {henry: "1-5"},             // commentary covering a range of verses
              xref: [ {r: target ref, kw, t, src, votes} ] } ] }
```
Commentaries are public domain classics (Matthew Henry, Adam Clarke, John Gill, JFB, Keil & Delitzsch,
Calvin, Luther, Rashi, Scofield 1917, Geneva notes, …). Original-language text: STEPBible TAHOT/TAGNT
(CC BY 4.0, attribution required). Lexicons: TBESG/TBESH (CC BY 4.0), Strong's, Thayer, Abbott-Smith, LSJ,
BDB, Gesenius (public domain).

**Word file shape** (`words-G26.excerpt.json`): `{ "G2600": {s, lemma, tr, gloss, lex: {tbesg, strongs,
thayer, abbott, lsj, …: html}, …} }`. Lexicon HTML contains `<a class="ref" data-r="2Ki.13.25">` links.

## 5. Other study content

| What | URL / format |
|---|---|
| Dictionaries | `/study/data/dict/<easton|smith|isbe>/<bucket>.json`, cross-links `/study/data/dict/alias.json`, in-text links `/study/data/dict/links/<book-slug>.json` |
| Nave's topics | `/study/data/topics/nave/index.json` (`[[slug, name]]`) and `/study/data/topics/nave/<bucket>.json` |
| Harmony of the Gospels | `/study/data/extra/harmony.json` (A. T. Robertson 1922) |
| Teaching images | `/study/data/images/bypassage/<book-slug>.json` → `{"<chapter>": [[id, caption, thumbPath, v1, v2]]}`; thumbs under `/study/images/thumbs/` (Library of Congress, public domain). Missing for some books (404 is normal) |
| Sermons by passage | `/study/data/sermons/<book-slug>.json` → `{"<chapter>": [{id, title, ref, v1, v2, vol, no, url, by}]}`; each sermon is `/study/sermons/<id>.html`; translations listed in `/study/data/sermons/<lang>.json` and stored at `/study/sermons/<lang>/<id>.html` |
| Commentator and preacher bios | `/study/commentators/<id>.html` and `/study/commentators/<lang>/<id>.html`; preachers similarly under `/study/preachers/` |
| Reading plans | M'Cheyne one-year plan page `/study/plans/mcheyne.html` (Phase 0 should add a JSON form) |
| Door43 notes (hi, te, ta) | Verse notes and study questions, CC BY-SA 4.0 (see app.js `d43*`) |
| Gesenius page scans | `/study/gscan/…` (images); low priority for the app |

## 6. Interface languages and strings

- Language list with names, flags/badges, direction: `reference/langs.json` (`langs`, `packs`) and
  `reference/ui-all.json` (`langs`, `str`, `books`).
- Every interface string in all 25 languages: `reference/i18n.js` (≈1 MB; the `RHWI18N` object) — the
  Study Tools' and app layer's strings, including Notes, Offline, Plans, Search, Install views.
- Book names in every language: `ui-all.json` → `books`, and `reference/books-en.json`.
- See `07-LANGUAGES.md`.

## 7. What the site's current web app stores (for import compatibility)

`reference/pwa.js` is the website's installable-app layer. Readers may already have notes there. Its
export file is:
```
{ "app": "readinghisword", "format": 1, "exported": ISO-date, "license": "...",
  "marks": { "<key>": {bm: bool, hl: "yellow|green|blue|rose|", note: "text", ts: epoch-ms, …base fields} },
  "read":  { "<lessonId>": "YYYY-MM-DD" },
  "plan":  { … } }
```
Mark keys: `v:<book-slug>/<chapter>/<verse>` for verses, `l:<lessonId>` for lessons. The app must import
this file exactly (merge: newest `ts` wins) so readers can move from the website to the app.

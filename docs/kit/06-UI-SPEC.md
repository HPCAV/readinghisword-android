# 06 — Screens, navigation and layouts

Model the screens on the website's installable app (`reference/pwa.js` views and the Study Tools), not on
generic Bible apps. Dick's readers already know the site.

## Top-level destinations

Bottom navigation bar on phones; navigation rail on tablets and large screens; navigation drawer is not
used. Labels come from the language packs (strings in parentheses).

1. **Today** (`tPlan`/"Today"): the reading plan's next lesson, continue-reading cards (last lesson, last
   chapter), the newest outline, "caught up" state.
2. **Lessons** (`lessons`): series list → series → lesson. Search box on top.
3. **Bible** (`tStudy`): chapter reader with parallel versions and the study helps.
4. **Notes** (`tNotes`): bookmarks, highlights, notes; filter; export/import/sync.
5. **More** (`tMore`): Downloads & storage (`offline`), Sermons, Dictionaries & topics, Harmony,
   M'Cheyne plan, Settings, About, Licenses.

Global search (`search`) is reachable from every top bar.

## Key screens

### Lesson reader
- Header: passage (localized), heading, series › lesson n of N, date.
- Outline (HTML renderer) with the site's numbering and indentation; Dick's figures placed after their
  outline items.
- Every outline section has a **+** (add note/highlight), as on the site (`secAdd`).
- Translated outline: the AI-translation note (`dickTrNote`) and a toggle "Show English original".
- Actions: mark read, bookmark, share, print/PDF, read aloud, "Study the passage" (opens Bible at the
  passage), previous/next lesson in series.
- Tapping a verse reference in the outline opens a peek sheet with the verse text in the reader's
  versions, and "Open in Bible".

### Bible reader
- Book/chapter picker (grid of books with localized names; chapter grid), reference box with the passage
  parser, previous/next chapter, verse stepping.
- Versions: 1–4 at once (site rule "Show 1 to 4 translations"). Only installed versions are selectable
  offline; others show "Download (size)".
- Verse row: number, texts, highlight color, bookmark star, note indicator; tap → verse actions bar
  (bookmark, highlight/note, copy, share, word study, commentary, cross-references, sermons).
- Interlinear on/off (site: "Interlinear" checkbox): word blocks under each verse (original, translit,
  gloss, Strong's, morphology) when `study-<book>` is installed; otherwise a "Download study data for
  <Book> (size)" prompt. Without study data, show "plain text" mode with the note `plainNote`.
- Side panels (tablet) or bottom sheets (phone): **Commentary** (choose commentator; intro/prologue;
  verse comments; "commentary covering verses x–y"), **Word study** (tabs Lexicon, Concordance,
  Etymology & usage, Cross-references; pronunciation button), **Dick Clark on this passage** (sections of
  his outlines that cover the verses: strings `dickOn`, `dickAll…`), **Sermons**, **Images**, **Topics**,
  **Dictionary** entries linked from names/places in the KJV text.

### Notes
- Tabs: All, Bookmarks, Highlights, Notes (site strings). Filter box. Group by book/lesson.
- Item: label, quote, color, note preview, date; tap → opens the target; long-press → edit/delete.
- "Your data" card: Export, Import, Sync status, Recently deleted.

### Downloads & storage
- Sections: Lessons (per language), Bible versions (by language, reader's first), Study data (per book,
  "Whole Bible"), Word studies, Pronunciations, Sermons, Dictionaries & topics, Images.
- Each row: name, size, status (not installed / installing 45 % / installed / update available), action.
- Top: storage used/free, "Download only on Wi-Fi" switch, "Update all", "Export packs for another device",
  "Import pack file".
- Licensed translations note (`licNote`) adapted for the app.

### First run
1. Language (preselected from the device; the 25 site languages with their badges/flags).
2. "Your Bible" — the language's default free version, changeable.
3. Short privacy statement: "Your notes stay on this device. No account. No tracking." + where to set up sync.
4. Starts the reader's-language core download in the background and lands on Today.

## Layouts by window size (Material 3 window size classes)

| Width | Layout |
|---|---|
| Compact (phones) | One pane; panels as bottom sheets; bottom bar |
| Medium (small tablets, foldables, landscape phones) | List-detail where it helps (series list + lesson; notes list + item); rail |
| Expanded (tablets, Chromebooks) | Up to three panes: e.g. **lesson outline \| Bible passage \| commentary or word study**. Panes resizable; reader's arrangement remembered |

Support split-screen and free-form windows, keyboard shortcuts on tablets/Chromebooks (←/→ chapter, ↑/↓
verse, `/` search, `Ctrl+B` bookmark, `Ctrl+P` print), mouse hover states and right-click menus.

## Design tokens

- Colors: navy `#1f3a5f` (primary), gold `#d4a94e` (accent), paper `#f6f1e7` (background in light mode),
  flame `#f6e3b4`. Derive a dark theme (navy-black background, paper text, gold accent) and honor the
  system setting plus an in-app override. Sepia-like "paper" reading surface in light mode.
- Highlight colors: yellow, green, blue, rose — use the site's CSS values from `style.css` / `pwa.css`
  (classes `mk-yellow` etc.) and make dark-mode equivalents with AA contrast.
- Type: Cormorant Garamond for display headings, Source Serif 4 for reading text, Inter for UI. Reading
  text size adjustable (Settings and pinch-to-zoom on reading panes), line height 1.5–1.7.
- Script fonts: Noto Serif/Sans Ethiopic (Amharic), Devanagari (Hindi), Tamil, Telugu, Arabic (Noto
  Naskh), Hebrew (SBL Hebrew or Noto Serif Hebrew, with cantillation marks rendered), Greek (Gentium or
  Noto Serif). CJK: use system fonts (bundling is too large).
- Icons: Material Symbols; the app icon is `assets/rhw-mark.svg` (make adaptive icon layers: navy
  background, mark foreground; monochrome layer for themed icons).

## Accessibility

TalkBack labels for every control (use the site's aria strings where they exist), logical focus order,
48 dp touch targets, scaled text to 200 % without clipping, no color-only meaning (highlights also carry
an icon/label for screen readers), reduce-motion respected.

## Empty, offline and error states

Every screen has them, written plainly: what's missing, why, and one action ("Download Genesis study data
(16.8 MB)", "Try again", "Choose another version"). Never show a raw error.

# 07 — Languages

## The interface languages (25 at the start; 29 since Dec 2026)

From `reference/langs.json` / `ui-all.json` (same order as the site's language menu):

`en` English · `es` Español · `pt-PT` Português (Portugal) · `pt` Português (Brasil) · `fr` Français ·
`it` Italiano · `de` Deutsch · `nl` Nederlands · `pl` Polski · `uk` Українська · `ru` Русский ·
`ht` Kreyòl ayisyen · `sw` Kiswahili · `am` አማርኛ · `yo` Yorùbá · `ha` Hausa · `ln` Lingála · `ar` العربية (RTL) · `ug` ئۇيغۇرچە (RTL) ·
`hi` हिन्दी · `ta` தமிழ் · `te` తెలుగు · `bn` বাংলা · `my` မြန်မာ · `zh` 简体中文 · `zh-TW` 繁體中文 · `ko` 한국어 · `vi` Tiếng Việt ·
`tl` Tagalog

- The reader's choice is independent of the device language (Android per-app language preferences,
  `LocaleManager` on API 33+, AppCompat fallback below). Default: device language if supported, else English.
- Brand name per language comes from the packs (`strings.brand`, e.g. "Leyendo Su Palabra", "Lire Sa
  Parole"). The Play listing name stays "Reading His Word".
- Flags/badges: copy the SVGs in `ui-all.json` → `langs[].flag` exactly. Dick's rules: no communist flags,
  no current Russian state flag; Vietnamese uses the heritage flag; Chinese uses a red 中文 badge; Russian
  a navy "РУС" badge. Indian languages use the script badges the site uses.

## Strings

- Source of truth: `reference/i18n.js` (the `RHWI18N` object: English strings plus `PACKS` per language:
  `name`, `strings`, `books`, `psalm`, `aliases`, `numbered`, `defaultTr`). `ui-all.json` has the site
  shell's strings.
- Generate Android resources at build time with a small Gradle task or script:
  `values-<qualifier>/strings.xml` per language (`es`, `pt-rPT`, `pt-rBR` for `pt`, `zh-rCN`, `zh-rTW`,
  `b+ug`, `tl` → `fil` fallback etc.). Convert `{0}` placeholders to `%1$s`, escape apostrophes, keep HTML
  only where the string is rendered as HTML.
- Strings that exist only for the web (install instructions, browser storage) are dropped or rewritten
  for the app; new app strings are written in English first, then translated (Dick allows AI
  translation; mark them for native review in `docs/i18n-review.md`).
- Also ship the `ui` pack (04) so string fixes can arrive without an app release: the app prefers a
  downloaded string over the built-in one when its pack version is newer.
- Plurals: the site uses paired keys (`nLesson`/`nLessons`, `itemsHere1`/`itemsHereN`). Map to Android
  plurals with correct rules for each language (Arabic has six forms; Polish/Ukrainian/Russian three).

## Right-to-left

Arabic and Uyghur: mirror layouts (Compose does this with `LayoutDirection.Rtl`), but keep verse numbers
and references in the site's Latin digits (`ar-u-nu-latn`, as the site does), and keep Hebrew/Greek
interlinear blocks in their own direction (Hebrew RTL, Greek LTR) regardless of the UI direction. HTML
content gets `dir` and `lang` attributes. Test bidirectional mixed strings (an Arabic note quoting
"John 3:16").

## Book names and the passage parser

- Book ids are the 3-letter ids in `meta.json` (`Gen` … `Rev`). Localized names: `PACKS.<lang>.books`;
  aliases for parsing: `PACKS.<lang>.aliases` and `numbered` (ordinal forms like "1. Mose", "1 Rois").
- **Port `reference/ref.js` to Kotlin** in `core/ref` with its behavior intact. It: accepts every language's
  names at once; any script; Devanagari vowel signs kept; Arabic vowel/hamza marks and tatweel folded after
  NFD; Devanagari and Arabic-Indic digits; the Arabic comma; "Joh 3,16"; Roman numerals; hyphenated
  Vietnamese names; Chinese forms; Arabic ordinals after the name; open ranges ("41:37-").
- Build a golden test file from the site: run `ref.js` in Node over a few hundred inputs in all languages
  (the builder writes the input list) and require the Kotlin port to match exactly.
- Psalms numbering: the site shows Synodal psalm numbers on the Russian side; Bible data itself is aligned
  to KJV numbering. Keep that behavior (`psalm` key in the packs).

## Content language vs interface language

- Outlines: English original; translations for 24 languages (AI-translated, with the note). The reader
  can always switch to English.
- Commentaries, lexicons, dictionaries: English (site rule), except Door43 notes in hi/te/ta and
  translated sermons/bios where they exist.
- Bible versions: any installed version, any language, side by side.

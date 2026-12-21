# Reading His Word for Android

Native Android app (Kotlin, Jetpack Compose) for [ReadingHisWord.com](https://readinghisword.com):
Dick Clark's Sunday School lesson outlines with Bible study tools, offline-first, in 29 languages.
No accounts, no ads, no analytics; reader data stays on the device.

The plan, specs and rules are in [`docs/kit/`](docs/kit/README.md). Work goes phase by phase
([`08-PHASES.md`](docs/kit/08-PHASES.md)).

## Modules

| Module | What it is |
|---|---|
| `app` | The Android app: theme, the five top-level tabs (bottom bar on phones, rail on tablets), first-run language choice, the site's interface strings in 29 languages |
| `core/ref` | Passage reference parser: a Kotlin port of the site's `study/ref.js`, checked against ref.js's own answers for 13,601 inputs in all 29 languages |

More modules (design, content, download, userdata, sync, features) arrive in Phase 1 and later.

## Building

JDK 17+ and the Android SDK (platform 37.1). `./gradlew test` runs the unit tests;
`./gradlew :app:assembleDebug` builds an installable debug APK. CI uploads the APK as an artifact.

Interface strings come from the website's `study/i18n.js`: `node tools/export-strings.mjs tools/reference app/src/main/res`
regenerates `values*/strings_site.xml` and the language list. Don't edit those files by hand.

### Parser data and golden tests

`core/ref` reads its book names and spellings from `refdata.json`, generated from the website's
`ref.js` and `i18n.js` (copies in `tools/reference/`). When those change on the site:

```
cp <site>/study/ref.js <site>/study/i18n.js tools/reference/
node tools/export-refdata.mjs tools/reference core/ref/src/main/resources/rhw/ref/refdata.json
node tools/make-ref-golden.mjs tools/reference core/ref/src/test/resources/ref-golden.json
./gradlew :core:ref:test
```

If ref.js's logic changed (not just its data), port the change to `RefParser.kt` too; the golden test
will say where they differ.

The interlinear's transliteration in the reader's own script (`core/ref` `Phon.kt`) is a port of the site's
`study/phon.js`. Its golden test runs phon.js over every transliteration in `tools/reference/phon-words.json`
(real words from a sample of study chapters and word studies) in every language. When phon.js changes:

```
cp <site>/study/phon.js tools/reference/
node tools/make-phon-golden.mjs tools/reference core/ref/src/test/resources/phon-golden.json   # add --fetch to refresh the sample words
./gradlew :core:ref:test
```

## License

CC0 1.0 (public domain). See `LICENSE` and `NOTICE`.

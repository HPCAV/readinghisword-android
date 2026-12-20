# Reading His Word for Android

Native Android app (Kotlin, Jetpack Compose) for [ReadingHisWord.com](https://readinghisword.com):
Dick Clark's Sunday School lesson outlines with Bible study tools, offline-first, in 25 languages.
No accounts, no ads, no analytics; reader data stays on the device.

The plan, specs and rules are in [`docs/kit/`](docs/kit/README.md). Work goes phase by phase
([`08-PHASES.md`](docs/kit/08-PHASES.md)).

## Modules

| Module | What it is |
|---|---|
| `core/ref` | Passage reference parser: a Kotlin port of the site's `study/ref.js`, checked against ref.js's own answers for 11,168 inputs in all 25 languages |

More modules (app, design, i18n, content, download, userdata, sync, features) arrive in Phase 1 and later.

## Building

JDK 17+. `./gradlew test` runs the unit tests.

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

## License

CC0 1.0 (public domain). See `LICENSE` and `NOTICE`.

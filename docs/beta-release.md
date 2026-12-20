# Beta releases (download from readinghisword.com)

The workflow **Beta release** (`.github/workflows/release.yml`) builds the signed release APK,
installs it on an emulator and walks the main screens, then publishes a GitHub Release
`v<versionName>` with:

- `readinghisword-<version>.apk` and the same file as `readinghisword-beta.apk`
- `readinghisword-<version>.apk.sha256`
- `latest.json` (format 1: versionName, versionCode, minSdk, published, file, url, size, sha256,
  certSha256, notes, commit)

The website mirrors the newest release into `https://readinghisword.com/app/beta/` and shows it on
`/app/`. The app can read `https://readinghisword.com/app/beta/latest.json` to tell beta users
about a newer version (compare `versionCode` with `BuildConfig.VERSION_CODE`).

## Publishing a beta

1. Bump `versionCode` (+1) and `versionName` in `app/build.gradle.kts`, and merge.
2. Actions → **Beta release** → **Run workflow** (optionally type what's new).
   Pushing a tag `v<versionName>` does the same.

## Signing

The release key is never in the repo. The workflow reads two repository secrets,
`RHW_KEYSTORE_BASE64` and `RHW_KEYSTORE_PASSWORD` (optional: `RHW_KEY_ALIAS`, default `readinghisword`, and
`RHW_KEY_PASSWORD`, default the keystore password), and Gradle
signs when `RHW_KEYSTORE_FILE` is set. Without it, `assembleRelease` builds an unsigned APK
(CI does this to check R8).

Certificate SHA-256 of the release key:
`29:8F:15:CF:75:40:76:AF:A4:98:E2:E6:F0:DB:7C:72:F8:45:69:73:F2:04:EB:22:C2:90:B9:93:C4:BF:85:4B`

Every update must be signed with this same key. For Google Play, upload this key as the app
signing key (Play Console, "use your own key"), so the website beta and the Play app are one app.

# 09 — Google Play release

**Account:** personal developer account under crotalus@gmail.com, developer name "Reading His Word"
(set up Dec 19, 2026). **Contact email:** play@readinghisword.com. **Website:** https://readinghisword.com.

## Testing rule for new personal accounts (check the current Play Console Help before relying on it)

Personal accounts created after Nov 13, 2023 must run a **closed test with at least 12 testers who stay
opted in continuously for 14 days** before applying for production access. Internal testing does not
count. After the 14 days, Google asks questions about the test, the app and its readiness; vague answers
get rejected, so keep notes during the test (feedback received, fixes shipped).

Plan:
1. Internal testing track for Dick and the builder from Phase 1 on (fast, no review).
2. Closed testing track ("Testers") as soon as Phase 5 is approved. Testers join through an email list or
   a Google Group; share the opt-in link. Ask for at least 15 people to allow for drop-outs.
3. Keep a feedback log (`docs/closed-test-log.md` in the app repo): dates, tester reports, fixes.
4. After 14 continuous days with ≥ 12 opted in, apply for production with concrete answers.

## Signing

- Use **Play App Signing**. The builder generates an **upload key** (keystore) — preferably on Dick's
  computer, or in the build environment and handed to Dick as a file — and never commits it or prints its
  password in chat. Store the keystore and passwords in Dick's password manager and one offline copy.
- CI signs release builds with the upload key from encrypted GitHub Actions secrets (only if Dick wants
  CI releases; otherwise Dick signs locally).
- Put both fingerprints (Play App Signing key and upload key) in `/.well-known/assetlinks.json` (04).

## Store listing (draft — Dick approves the wording)

- **App name:** Reading His Word
- **Short description (≤ 80 chars):** Sunday School outlines and Bible study that work offline. Free, no ads.
- **Full description:** what's in it (lesson outlines by series, 25 languages, free Bibles, interlinear,
  commentaries, sermons, notes), offline-first, no account, no tracking, notes stay on your device, public
  domain. Don't name the church beyond the site's About wording.
- **Category:** Books & Reference (or Education). **Tags:** Bible, Bible study, Sunday School.
- **Graphics:** icon 512×512 from `assets/rhw-mark-1024.png`; feature graphic 1024×500 (navy, mark +
  "Reading His Word"; based on `assets/rhw-logo-horizontal-navy.png`); phone and 7"/10" tablet screenshots
  (Lessons, Bible with parallel versions, tablet three-pane, Notes, Downloads, Arabic UI).
- **Translations of the listing:** at least es, pt, fr, zh, ar, hi, ko (Dick decides).

## App content forms

- **Privacy policy URL:** required even though nothing is collected. Phase 0 or 9 adds
  `https://readinghisword.com/privacy/` (draft below) to the website, in English at least.
- **Data safety:** No data collected; no data shared. Data is not encrypted in transit *by the app's own
  servers* because none is sent; content downloads use HTTPS. Readers can request deletion by
  uninstalling (all data is on the device). Answer "No" to collection for every data type. Mention
  that exports and sync go only where the user chooses.
- **Ads:** No ads. **In-app purchases:** none.
- **Content rating:** questionnaire → expect "Everyone".
- **Target audience:** 13+ (or general audience; avoid the "Designed for Families" program unless Dick
  wants it, since it adds requirements).
- **News app:** no. **Government app:** no. **Health:** no. **Financial features:** none.
- **Target API level:** whatever Play currently requires for new apps (check the console at release).
- **Permissions:** `INTERNET`, `ACCESS_NETWORK_STATE`, `POST_NOTIFICATIONS` (only if reminders/download
  notifications are on; ask at the moment it's needed), `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_DATA_SYNC`
  only if large downloads use a foreground service (WorkManager long-running work). No storage
  permissions (SAF needs none), no location, no contacts, no camera, no accounts.

## Privacy policy draft (for /privacy/)

> **Reading His Word: privacy**
>
> The Reading His Word app and website don't collect personal information. There are no accounts, ads,
> analytics or tracking.
>
> **Your notes stay with you.** Bookmarks, highlights, notes, reading plans and reading history are stored
> only on your device. We never receive them. If you export them or turn on sync, they're saved only to the
> place you choose (for example a folder in your own Google Drive, Dropbox or Nextcloud), under that
> service's terms.
>
> **Downloads.** The app downloads lesson outlines, Bible texts and study materials from readinghisword.com.
> Like any website, our server records standard access logs (IP address, time, the file requested, browser
> or app version) to keep the site running; these are kept for a limited time and never sold or shared.
>
> **Email reading plans** on the website (if you sign up) use your email address only to send the lessons
> you asked for; every email has a one-click unsubscribe.
>
> **Contact:** play@readinghisword.com
>
> This policy and the app are in the public domain (CC0).

(Check the email-plan paragraph and the log-retention wording with Dick; the site keeps cPanel's
archived Apache logs.)

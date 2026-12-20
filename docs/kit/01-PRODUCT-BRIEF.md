# 01 — Product brief

## What Reading His Word is

ReadingHisWord.com is Dick Clark's free library of verse-by-verse Sunday School lesson outlines (taught at
Southview Baptist Church, Lincoln, Nebraska), with Bible study tools around them. Everything the site
itself publishes is public domain (CC0 1.0 fallback). It has no ads and no tracking.

Today the site has:

- **Lessons:** ~350 outlines in series (In the Beginning, Israel Before Kings, The Kingdoms of Israel,
  Minor Prophets, Sermon on the Mount, …). New outlines are added weekly; the newest series is "current"
  and never completes. Each outline is AI-translated into the other interface languages (350 per language).
- **Study Tools** (`/study/`): parallel Bibles (8 built-in English public-domain versions plus ~50 free
  versions in other languages, plus licensed versions fetched live through API.Bible), interlinear
  Hebrew/Greek with Strong's numbers, 8 lexicons, ~10 classic commentaries, cross-references, Bible
  dictionaries (Easton, Smith, ISBE), Nave's topics, KJV word counts, a Harmony of the Gospels, Library of
  Congress teaching images, Dick's maps and figures, Hebrew/Greek pronunciations, classic sermons by book
  and chapter (Spurgeon, Maclaren, Whitefield, Wesley, and preachers in other languages), reading plans
  (M'Cheyne), notes, highlights, bookmarks and an offline mode.
- **25 interface languages**, including Arabic and Uyghur (right-to-left), Amharic (Ethiopic script),
  Hindi, Tamil, Telugu, Chinese (Simplified and Traditional), Korean and Vietnamese.
- **Email reading plans** (daily or weekly lessons by email). Not part of the app.

## Who the app is for

1. **Sunday School students and teachers** who want the outlines and the Bible on their phone or tablet in
   class, often with poor reception in church buildings.
2. **Missionaries and believers with intermittent or censored internet** (China, rural Africa and India,
   travel). Google services may be blocked; data may be expensive.
3. **Teachers on tablets** preparing lessons with the outline, the passage and commentaries side by side.

## Requirements

### Must
- **Offline-first.** Everything on the device works with no connection, with no spinners or errors for
  content that's saved. Downloads resume after interruptions and never re-download unchanged files.
- **Useful from the first launch with no further downloads:** all English outlines, the outline
  translations for the reader's language, and one full Bible in the reader's language (see
  `04-CONTENT-FEED.md` for how they ship).
- **Reader controls downloads:** per book, per Bible version, per feature (word studies, commentaries,
  pronunciations, sermons), with sizes shown before downloading, a "Wi-Fi only" option and a storage
  screen to remove things.
- **Tablet layouts:** two or three panes (e.g., outline | passage | commentary), landscape and portrait,
  keyboard and mouse friendly on Chromebooks and tablets with keyboards.
- **Data sovereignty:** see `05-USER-DATA-AND-SYNC.md`. No accounts. No analytics, crash reporting
  services or ad SDKs. The only network calls are content downloads from readinghisword.com (and, if
  Dick approves, live licensed translations from API.Bible).
- **25 interface languages** with the reader's choice remembered; RTL done properly.
- **Accessible:** TalkBack, font scaling up to 200 %, sufficient contrast, no information by color alone.
- **Runs on older, cheaper phones:** minSdk 24 (Android 7.0), smooth on 2 GB RAM devices.
- **Public domain:** the app's own code and content are CC0, like the site. Bible texts and other works
  keep their own notices (several free versions are CC BY-SA or CC BY-ND; see `03-CONTENT-SOURCES.md`).

### Should
- Read-aloud of outlines and Bible text with the device's text-to-speech (works offline where the
  device has the voice).
- Share a verse or lesson as text or a link to readinghisword.com.
- Print or export a lesson as PDF (Android print framework).
- Deep links: `https://readinghisword.com/lessons/...`, `/l/<docId>/`, `/study/#/<book>/<c>/<v>` open in
  the app when installed (Android App Links; needs `/.well-known/assetlinks.json` on the site).

### Won't (non-goals for v1)
- iOS app, web app changes beyond the small content feed in Phase 0, accounts, social features, comments,
  ads, in-app purchases, donations through Play billing, analytics of any kind, email reading plans
  inside the app (the app may link to the sign-up page).

## Standing rules from Dick (apply everywhere)

- No ads, ever. A small donate link may come later (outside Play billing; check Play policy first).
- **No communist flags and no current Russian state flag anywhere.** Vietnamese uses the heritage flag
  (yellow with three red stripes). Chinese uses a red 中文 badge, not a flag. Russian uses a navy "РУС"
  badge. Copy the site's flag/badge set in `reference/ui-all.json` (`langs[].flag` SVGs) exactly.
- Spelling of names and places follows the ESV. Don't edit outline content; the app shows it as
  published.
- Don't name the church in marketing text (social posts, store listing) beyond what the site's About page
  says.
- Hosting stays free: no paid services without Dick's approval.

## Brand

- Name: **Reading His Word**. Mark: a lamp (gold flame) over an open book, on navy (assets/).
- Colors: navy `#1f3a5f`, gold `#d4a94e`, paper `#f6f1e7`. Pale flame `#f6e3b4`.
- Fonts: Cormorant Garamond (display), Source Serif 4 (reading text), Inter (interface). All OFL; bundle
  them (Google Fonts downloads are blocked in China).
- Footer verse on the site: Psalm 119:105, "Your word is a lamp to my feet and a light to my path."
  Use it on the About screen.

// Fetches the content bundled in the app into app assets, as the feed's packs (readinghisword.com
// docs/app-feed.md, "Packs": lessons-index, outlines-en, ui, figures, plans, study-core, bible-kjv, bible-bsb):
//
//   <out>/bundled.json      {format, generated, source, from, packs: [<manifest entry>, …]}
//   <out>/<id>/pack.json    the pack's list, as /app/v1/packs/<id>.json serves it: {id, version, base, files}
//   <out>/<id>/<p>          every file of the pack, at its list path (its URL is base + p)
//
// When the feed is live (/app/v1/manifest.json), the lists come from it and every file is checked against them.
// Until then the same lists are made here from the same files, the same way the server's make-manifest.php does
// (version = first 16 hex of SHA-256 over "p\tb\th" lines sorted by p, joined by "\n", then "\n" + base), so the
// bundled packs diff cleanly against the live feed later. Two differences while the feed isn't live: figures
// holds only the figures the lessons use (the server lists the whole folder), and plans only mcheyne.json.
//
// Run: [RHW_SITE=http://localhost:8000] node tools/fetch-content.mjs app/src/main/assets/content [--cache tools/.cache]. CC0.
import fs from "node:fs";
import path from "node:path";
import crypto from "node:crypto";

const SITE = process.env.RHW_SITE || "https://readinghisword.com";   // RHW_SITE: a test docroot
const FEED = SITE + "/app/v1/";
const BUNDLED = ["lessons-index", "outlines-en", "ui", "figures", "plans", "study-core", "bible-kjv", "bible-bsb"];
const args = process.argv.slice(2);
const out = args[0];
const cacheDir = args.includes("--cache") ? args[args.indexOf("--cache") + 1] : null;
if (!out) { console.error("usage: fetch-content.mjs <outDir> [--cache dir]"); process.exit(2); }

async function get(url, { binary = false, tries = 4 } = {}) {
  for (let i = 1; ; i++) {
    try {
      const r = await fetch(url, { headers: { "User-Agent": "ReadingHisWord-app-build" } });
      if (r.status === 404) return null;
      if (!r.ok) throw new Error(`HTTP ${r.status}`);
      return binary ? Buffer.from(await r.arrayBuffer()) : await r.text();
    } catch (e) {
      if (i >= tries) throw new Error(`${url}: ${e.message}`);
      await new Promise((res) => setTimeout(res, 1500 * i));
    }
  }
}
// JSON from the site. A page of HTML instead (a deploy in progress, or an error page served with 200) is
// retried like a network error, and the message names the URL.
async function getJson(url, { tries = 4 } = {}) {
  for (let i = 1; ; i++) {
    const t = await get(url);
    if (t == null) return null;
    try { return { text: t, value: JSON.parse(t) }; } catch (e) {
      if (i >= tries) throw new Error(`${url}: not JSON (starts ${JSON.stringify(t.slice(0, 40))})`);
      await new Promise((res) => setTimeout(res, 5000 * i));
    }
  }
}
async function pool(items, n, fn) {
  let i = 0;
  await Promise.all(Array.from({ length: n }, async () => { while (i < items.length) { const k = i++; await fn(items[k], k); } }));
}
const sha = (b) => crypto.createHash("sha256").update(b).digest("hex");
const fileUrl = (base, p) => SITE + base + p.split("/").map(encodeURIComponent).join("/");
// PHP's strcmp order (bytes), which is what the server sorts by.
const byPath = (a, b) => Buffer.compare(Buffer.from(a.p), Buffer.from(b.p));

/** The version the server gives a pack list (make-manifest.php). */
function packVersion(files, base) {
  const canon = [...files].sort(byPath).map((f) => `${f.p}\t${f.b}\t${f.h}`).join("\n") + "\n" + base;
  return sha(Buffer.from(canon, "utf8")).slice(0, 16);
}

/** A file of a pack: from the cache when it is there (and matches `want`, if given), else from the site. */
async function fetchFile(base, p, want) {
  const cacheFile = cacheDir && path.join(cacheDir, "files", base, p);
  if (cacheFile && fs.existsSync(cacheFile)) {
    const b = fs.readFileSync(cacheFile);
    if (!want || (b.length === want.b && sha(b) === want.h)) return b;
  }
  const b = await get(fileUrl(base, p), { binary: true });
  if (b && cacheFile) { fs.mkdirSync(path.dirname(cacheFile), { recursive: true }); fs.writeFileSync(cacheFile, b); }
  return b;
}

function writePack(id, list, listText, files) {
  const dir = path.join(out, id);
  for (const [p, b] of files) {
    const f = path.join(dir, p);
    fs.mkdirSync(path.dirname(f), { recursive: true });
    fs.writeFileSync(f, b);
  }
  fs.writeFileSync(path.join(dir, "pack.json"), listText);
}

fs.rmSync(out, { recursive: true, force: true });
fs.mkdirSync(out, { recursive: true });

const manifest = await getJson(FEED + "manifest.json").then((r) => r?.value ?? null).catch((e) => {
  console.warn(`manifest not usable, building packs from the site's files instead: ${e.message}`);
  return null;
});
const entries = [];

if (manifest && manifest.format === 1) {
  // The live feed: its lists exactly as served, every file verified against them.
  for (const id of BUNDLED) {
    const entry = manifest.packs.find((p) => p.id === id && !p.retired);
    if (!entry) throw new Error(`The feed has no pack ${id}`);
    const listUrl = new URL(entry.list, FEED).href;
    const got = await getJson(listUrl);
    if (!got) throw new Error(`${listUrl} missing`);
    const { text: listText, value: list } = got;
    const files = new Map();
    await pool(list.files, 6, async (f) => {
      const b = await fetchFile(list.base, f.p, f);
      if (!b || b.length !== f.b || sha(b) !== f.h) throw new Error(`${id}/${f.p}: not as the pack list says (the feed may be mid-update; run again)`);
      files.set(f.p, b);
    });
    writePack(id, list, listText, files);
    entries.push(entry);
  }
} else {
  // Not live yet: the same packs from the same files (the site build's /app/v1/ files and /study/).
  const json = async (u) => { const r = await getJson(SITE + u); if (!r) throw new Error(`${u} missing`); return r.value; };
  const lessonIndex = await json("/app/v1/lessons/index.json");
  const ui = await json("/app/v1/ui/index.json");
  const bibles = (await json("/app/v1/bibles.json")).bibles;
  const meta = await json("/study/data/meta.json");
  const figText = await get(SITE + "/study/data/dick-figures.json");
  const figs = [...new Set([...figText.matchAll(/src=\\"(figures\/[^"\\]+)\\"/g)].map((m) => m[1]))];
  const bible = (dir) => {
    const b = bibles.find((x) => x.dir === dir);
    const more = { lang: b.lang, license: b.license, bibleId: b.id, short: b.short };
    if (b.defaultFor?.length) more.defaultFor = b.defaultFor;
    if (b.scope) more.scope = b.scope;
    return { kind: "bible", title: b.name, base: `/study/${dir}/`, paths: meta.books.map((x) => x.id + ".json"), more };
  };
  const PACKS = {
    "lessons-index": { kind: "lessons", title: "Lesson and series lists", base: "/", paths: ["series.json", "search.json", "app/v1/lessons/index.json"] },
    "outlines-en": { kind: "outlines", title: "Lesson outlines (English)", base: "/app/v1/lessons/en/",
      paths: lessonIndex.map((l) => l.id).filter((id) => /^[A-Za-z0-9_-]+$/.test(id)).map((id) => id + ".html"),
      more: { lang: "en", requires: ["lessons-index"] } },
    ui: { kind: "ui", title: "Interface languages and Bible catalog", base: "/app/v1/",
      paths: ["bibles.json", "ui/index.json", ...ui.langs.map((l) => "ui/" + l.file)] },
    figures: { kind: "figures", title: "Maps, charts and pictures in the lessons", base: "/study/", paths: ["data/dick-figures.json", ...figs] },
    plans: { kind: "plans", title: "Reading plans", base: "/study/data/extra/plans/", paths: ["mcheyne.json"] },
    "study-core": { kind: "study-core", title: "Bible book list and study sizes", base: "/study/data/", paths: ["meta.json", "sizes.json"] },
    "bible-kjv": bible("kjv"),
    "bible-bsb": bible("bsb"),
  };
  for (const id of BUNDLED) {
    const pk = PACKS[id];
    const files = new Map();
    const list = [];
    let missing = [];
    await pool([...new Set(pk.paths)], 6, async (p) => {
      const b = await fetchFile(pk.base, p);
      if (!b) { missing.push(p); return; }
      files.set(p, b);
      list.push({ p, b: b.length, h: sha(b) });
    });
    if (missing.length) console.warn(`${id}: ${missing.length} files not on the site, left out:`, missing.slice(0, 5).join(" "));
    if (id.startsWith("bible-") && missing.length) throw new Error(`${id}: books missing`);
    list.sort(byPath);
    const version = packVersion(list, pk.base);
    // The server's encoding (json_encode with unescaped slashes and Unicode) is JSON.stringify's.
    const listText = JSON.stringify({ id, version, base: pk.base, files: list });
    writePack(id, list, listText, files);
    const { lang, ...more } = pk.more || {};
    entries.push({
      id, kind: pk.kind, ...(lang ? { lang } : {}), title: pk.title, version, bytes: list.reduce((s, f) => s + f.b, 0), files: list.length,
      list: `packs/${id}.json`, base: pk.base, default: "bundled", requires: [], license: "CC0-1.0", ...more,
    });
  }
}

// The bundled packs' own index: manifest entries, so the app can show titles and versions before it reaches the feed.
const index = { format: 1, generated: new Date().toISOString(), source: SITE, from: manifest ? "feed" : "site", packs: entries };
fs.writeFileSync(path.join(out, "bundled.json"), JSON.stringify(index, null, 1));
for (const e of entries) console.log(`${e.id.padEnd(14)} ${e.version}  ${String(e.files).padStart(4)} files  ${(e.bytes / 1048576).toFixed(1)} MB`);
console.log(`Bundled ${entries.length} packs from the ${manifest ? "live feed" : "site (the feed is not live yet)"} into ${out}`);

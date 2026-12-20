// Fetches the content bundled in the app (docs/kit/04-CONTENT-FEED.md, "Bundled content") from the live
// site into app assets, laid out as packs with a SHA-256 file list each, ready for the content store.
// Until the Phase 0 feed (/app/v1/) is live, the English outlines are cut from the lesson pages
// (<article class="card outline">), exactly as the site shows them.
// Run: node tools/fetch-content.mjs app/src/main/assets/content [--cache tools/.cache]. CC0.
import fs from "node:fs";
import path from "node:path";
import crypto from "node:crypto";

const SITE = "https://readinghisword.com";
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
async function pool(items, n, fn) {
  let i = 0;
  await Promise.all(Array.from({ length: n }, async () => { while (i < items.length) { const k = i++; await fn(items[k], k); } }));
}
const sha = (b) => crypto.createHash("sha256").update(b).digest("hex");
const packs = {};
function write(pack, rel, data) {
  const p = path.join(out, pack, rel);
  fs.mkdirSync(path.dirname(p), { recursive: true });
  const buf = Buffer.isBuffer(data) ? data : Buffer.from(data, "utf8");
  fs.writeFileSync(p, buf);
  (packs[pack] ||= []).push({ p: rel, b: buf.length, h: sha(buf) });
}

fs.rmSync(out, { recursive: true, force: true });
fs.mkdirSync(out, { recursive: true });

// lessons-index
const seriesText = await get(SITE + "/series.json");
const searchText = await get(SITE + "/search.json");
write("lessons-index", "series.json", seriesText);
write("lessons-index", "search.json", searchText);
const lessons = JSON.parse(searchText);

// outlines-en: one fragment per lesson, keyed by Google Doc id
let failed = [];
await pool(lessons, 6, async (l) => {
  const cacheFile = cacheDir && path.join(cacheDir, "lessons", l.id + ".html");
  let frag = cacheFile && fs.existsSync(cacheFile) ? fs.readFileSync(cacheFile, "utf8") : null;
  if (!frag) {
    const page = await get(SITE + l.u);
    const i = page ? page.indexOf('<article class="card outline"') : -1;
    const j = i >= 0 ? page.indexOf("</article>", i) : -1;
    if (i < 0 || j < 0) { failed.push(l.u); return; }
    frag = page.slice(i, j + "</article>".length);
    if (cacheFile) { fs.mkdirSync(path.dirname(cacheFile), { recursive: true }); fs.writeFileSync(cacheFile, frag); }
  }
  write("outlines-en", l.id + ".html", frag);
});
if (failed.length) console.warn("outline not found on", failed.length, "pages:", failed.slice(0, 5).join(" "));

// figures: the map of lesson → figures, and the local SVGs they use
const figText = await get(SITE + "/study/data/dick-figures.json");
write("figures", "dick-figures.json", figText);
const svgs = [...new Set([...figText.matchAll(/src=\\"(figures\/[^"\\]+)\\"/g)].map((m) => m[1]))];
await pool(svgs, 4, async (rel) => {
  const b = await get(SITE + "/study/" + rel, { binary: true });
  if (b) write("figures", rel, b);
});

// meta (book list) and the bundled English Bibles, one file per book: the King James Version and,
// as the modern free English translation (Dick, Dec 19, 2026), the Berean Standard Bible (public domain).
const metaText = await get(SITE + "/study/data/meta.json");
write("meta", "meta.json", metaText);
const books = JSON.parse(metaText).books;
for (const dir of ["kjv", "bsb"]) {
  await pool(books, 6, async (b) => {
    const t = await get(SITE + `/study/${dir}/${b.id}.json`);
    if (!t) throw new Error(dir + " book missing: " + b.id);
    write("bible-" + dir, b.id + ".json", t);
  });
}

// The bundled packs' own index, in the manifest's pack-list shape (04-CONTENT-FEED.md).
const index = { format: 1, generated: new Date().toISOString(), source: SITE, packs: [] };
for (const id of Object.keys(packs).sort()) {
  const files = packs[id].sort((a, b) => (a.p < b.p ? -1 : 1));
  const version = sha(Buffer.from(JSON.stringify(files))).slice(0, 16);
  fs.writeFileSync(path.join(out, id, "pack.json"), JSON.stringify({ id, version, files }));
  index.packs.push({ id, version, files: files.length, bytes: files.reduce((s, f) => s + f.b, 0) });
}
fs.writeFileSync(path.join(out, "bundled.json"), JSON.stringify(index, null, 1));
for (const p of index.packs) console.log(p.id.padEnd(14), String(p.files).padStart(4), "files", (p.bytes / 1e6).toFixed(2), "MB");

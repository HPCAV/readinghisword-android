// Runs the website's phon.js (the interlinear's transliteration in the reader's own script) over every distinct
// transliteration in a sample of real study data, in every interface language, and writes the answers.
// The Kotlin port (core/ref Phon.kt) must reproduce every answer exactly.
//
// Run: node tools/make-phon-golden.mjs tools/reference <out.json>
//   Reads the inputs from tools/reference/phon-words.json (committed, so CI needs no network).
// Refresh the inputs from readinghisword.com first with --fetch (needs network; behind the proxy run with
//   NODE_USE_ENV_PROXY=1 NODE_EXTRA_CA_CERTS=/root/.ccr/ca-bundle.crt). CC0.
import fs from "node:fs";
import vm from "node:vm";
import path from "node:path";
import { loadSite } from "./load-site.mjs";

const args = process.argv.slice(2);
const fetchMode = args.includes("--fetch");
const [refDir, out] = args.filter((a) => !a.startsWith("--"));
const wordsFile = path.join(refDir, "phon-words.json");

const SITE = "https://readinghisword.com/study/data/";
// Chapters with plenty of names, Aramaic, poetry, and all three Greek editions.
const CHAPTERS = ["genesis/1", "genesis/5", "genesis/10", "exodus/20", "1-chronicles/1", "psalms/23", "psalms/119", "isaiah/53",
  "daniel/2", "malachi/4", "matthew/1", "luke/3", "john/1", "acts/2", "romans/8", "1-corinthians/13", "revelation/22"];
const WORDS = ["H00", "H19", "G00", "G25"];
// Hand-written edge cases: empty, breaks at the ends, unknown characters, capitals, Cyrillic y + ē.
const EXTRA = [["", 0], ["'", 1], ["-", 0], ["a", 0], ["'a'", 1], ["yē", 0], ["Yē", 1], ["yēsous", 0], ["ha.yah", 1], ["ḥesed", 1],
  ["Iēsous Christos", 0], ["ui-on", 0], ["psalmos", 0], ["xulon", 0], ["tz", 1], ["shh", 1], ["ngg", 0], ["ab’ba", 0], ["a\u1fbdb", 0],
  ["ABBA", 1], ["sHa", 1], ["Ō", 0], ["ĒŌ", 1], ["hen", 0], ["sin", 0], ["sun", 0], ["wa", 0], ["wi", 0], ["yu", 1], ["lalal", 1]];

async function fetchInputs() {
  const seen = new Map();
  const add = (tr, heb) => { if (typeof tr === "string" && tr) seen.set(tr + "\u0000" + (heb ? 1 : 0), [tr, heb ? 1 : 0]); };
  for (const c of CHAPTERS) {
    const r = await fetch(SITE + c + ".json");
    if (!r.ok) throw new Error(c + ": HTTP " + r.status);
    const d = await r.json();
    for (const v of d.verses || []) {
      for (const w of v.words || []) add(w.tr, /^H/.test(w.s || ""));
    }
  }
  for (const f of WORDS) {
    const r = await fetch(SITE + "words/" + f + ".json");
    if (!r.ok) throw new Error(f + ": HTTP " + r.status);
    const d = await r.json();
    for (const [s, e] of Object.entries(d)) add(e.tr, /^H/.test(s));
  }
  return [...seen.values()].sort((a, b) => (a[0] < b[0] ? -1 : a[0] > b[0] ? 1 : a[1] - b[1]));
}

if (fetchMode) {
  const inputs = await fetchInputs();
  fs.writeFileSync(wordsFile, "[\n" + inputs.map((x) => JSON.stringify(x)).join(",\n") + "\n]\n");
  console.log("wrote", wordsFile, inputs.length, "transliterations");
}

const inputs = JSON.parse(fs.readFileSync(wordsFile, "utf8")).concat(EXTRA);
const ctx = {};
ctx.window = ctx;
vm.createContext(ctx);
vm.runInContext(fs.readFileSync(path.join(refDir, "phon.js"), "utf8"), ctx, { filename: "phon.js" });
const P = ctx.RHWPhon;

// Every interface language, the languages being added, and an unknown code.
const site = loadSite(refDir);
const langs = [...new Set(site.I18N.LANGS.map((l) => l.code).concat(["bn", "ha", "ln", "my", "xx"]))].sort();
const res = { langs, rtl: langs.filter((l) => P.rtl(l)), cases: inputs, out: {} };
for (const l of langs) res.out[l] = inputs.map(([tr, heb]) => P.conv(tr, !!heb, l));
fs.mkdirSync(path.dirname(out), { recursive: true });
fs.writeFileSync(out, "{\"langs\":" + JSON.stringify(res.langs) + ",\n\"rtl\":" + JSON.stringify(res.rtl) +
  ",\n\"cases\":" + JSON.stringify(res.cases) + ",\n\"out\":{\n" +
  langs.map((l) => JSON.stringify(l) + ":" + JSON.stringify(res.out[l])).join(",\n") + "\n}}\n");
console.log("wrote", out, inputs.length, "transliterations x", langs.length, "languages");

// Writes core/ref's data file from the website's ref.js and i18n.js, so the Kotlin parser uses
// exactly the site's book names and spellings. Run: node tools/export-refdata.mjs tools/reference <out.json>. CC0.
import fs from "node:fs";
import path from "node:path";
import { loadSite, booksFor } from "./load-site.mjs";

const [refDir, out] = process.argv.slice(2);
const refSrc = fs.readFileSync(path.join(refDir, "ref.js"), "utf8");
const grab = (name) => {
  const m = new RegExp("var " + name + " = ([\\s\\S]*?);\\n").exec(refSrc);
  if (!m) throw new Error("ref.js: " + name + " not found");
  return Function('"use strict"; return (' + m[1] + ");")();
};
const site = loadSite(refDir);
const line = site.src.split("\n").find((l) => l.includes("var PACKS = /*PACKS*/"));
const packs = JSON.parse(line.slice(line.indexOf("/*PACKS*/") + 9, line.indexOf("/*/PACKS*/")));
// Spanish extras for numbered books, in NUMBERED order (ref.js lines after ALIASES_ES)
const esNumbered = Function('"use strict"; return (' + /(\[\["samuel"[\s\S]*?\]\])\.forEach/.exec(refSrc)[1] + ");")();

const data = {
  source: "readinghisword.com study/ref.js + study/i18n.js",
  books: site.meta.books.map((b) => ({ id: b.id, slug: b.slug, name: b.name, chapters: b.chapters })),
  aliases: grab("ALIASES"),
  numbered: grab("NUMBERED"),
  aliasesEs: grab("ALIASES_ES"),
  numberedEs: esNumbered,
  numWords: grab("NUM_WORDS"),
  stems: grab("STEMS"),
  cjkSuffix: grab("CJK_SUFFIX"),
  packs: Object.keys(packs).map((c) => ({ code: c, aliases: packs[c].aliases || {}, numbered: packs[c].numbered || {} })),
  langs: site.I18N.LANGS.map((l) => {
    const books = booksFor(site, l.code);
    return { code: l.code, psalm: site.I18N.psalm(), names: Object.fromEntries(books.map((b) => [b.id, b.name])) };
  }),
};
fs.mkdirSync(path.dirname(out), { recursive: true });
fs.writeFileSync(out, JSON.stringify(data));
console.log("wrote", out, fs.statSync(out).size, "bytes;", data.packs.length, "packs,", data.langs.length, "languages");

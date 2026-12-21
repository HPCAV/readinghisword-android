// Runs the website's ref.js over a fixed list of inputs in all the site's languages and writes the answers.
// The Kotlin port (core/ref) must reproduce every answer exactly.
// Run: node tools/make-ref-golden.mjs tools/reference <out.json>. CC0.
import fs from "node:fs";
import path from "node:path";
import { loadSite, booksFor } from "./load-site.mjs";

const [refDir, out] = process.argv.slice(2);
const site = loadSite(refDir);
const R = site.RHWRef;
const line = site.src.split("\n").find((l) => l.includes("var PACKS = /*PACKS*/"));
const packs = JSON.parse(line.slice(line.indexOf("/*PACKS*/") + 9, line.indexOf("/*/PACKS*/")));

// Hand-written cases: the forms the kit and ref.js comments name, plus errors and edge cases.
const COMMON = [
  "John 3:16", "Jn 3:16-18", "1 Jn 3:16-18", "John 22", "Gen 1", "Gen", "genesis 1:1", "Ps 23", "Psalm 119:105",
  "Song of Songs 2:4", "SOS 1", "1st John 1:9", "First Peter 2", "II Kings 2:11", "I John 4:8", "Isaiah 53", "Is 40:31",
  "Joh 3,16", "Jude 5", "Jude 5-7", "Jude 1", "Jude 3-", "Gen 41:37-", "Rom 8:28–39", "Rom 8:28 to 39", "Rom 8:28 through 9:5",
  "Mat 5-7", "Mat 5-9", "Mat 5:3-7:29", "Gen 50:26-51:1", "Gen 0", "Gen 1:0", "Gen 2:5-2:1", "Gen 3:4-3:4", "Phil 4:13",
  "Philemon 4", "Obad 1:3", "Samuel 3", "Kings", "John", "Jo 3", "Jó 1", "Jo", "Sam 1", "1 Sam 3:10", "2 sam 7",
  "3 John 4", "4 John 1", "1 thess 4", "1 thessal 4:16", "Revelation 22:21", "Rev 23", "Habakkuk 2:4", "",
  "   ", "123", "3:16", "Xyz 3:16", "John 3:16abc", "John 3 16", "John 3.16", "1. Mose 3", "5. Mose 6:4", "Ecc 12:13",
  "Ezek 37", "Zech 9:9", "Acts 2:38", "Hebrews 11:1-40", "Heb 11 - 12", "Heb 11-11", "Ps 119:1-", "Mk 16:9-20",
  "1º Reyes 18", "1ª Samuel 1", "Ph", "Phil", "Jud", "Ju", "Pr 3:5-6", "Jas 1:2-4", "Gal. 5:22", "Gen.1.1", "Gen1:1",
  "ゆ 1", "John 3:16–", "Ps 151", "Psalms 150:6", "Song 8:14", "Lamentations 3:22-23", "Nah 1:7", "Est 4:14",
  "1Co 13", "1co13", "2 Corinthians 5:17", "1 Tim 3:16", "2 Tim 3:16-17", "Titus 2:11", "1 Pet 5:7", "2 Pet 3:9",
  "Thi-thiên 23", "Rô-ma 8:28", "Giăng 3:16", "يوحنا ٣:١٦", "يوحنا ٣،١٦", "यूहन्ना ३:१६", "约翰福音 3:16", "约翰福音3章16节",
  "诗篇 23篇", "约一 4:8", "林前 13", "撒上 3:1", "要 3:16", "요한복음 3장 16절", "시편 23편", "롬 8:28~39", "요한1서 4:8",
  "Иоанна 3:16", "1 Цар 3", "3 Царств 18", "Мф 5:3", "Ін 3:16", "Яков 1:5", "Матвія 5", "1 Коринфянам 13",
  "سامۇئىل «1» 3:1", "1-سامۇئىل 3:1", "1-Samuel 3:1", "Yuhanna 3:16", "Мат 5", "ዮሐንስ 3:16", "யோவான் 3:16", "యోహాను 3:16",
  "Juan 3:16", "Jean 3:16", "Johannes 3:16", "Giovanni 3:16", "Jan 3:16", "João 3:16", "Jó 42:2", "Juan 3", "Salmo 23",
  "Sal 23:1", "Gn 1:1", "Ex 20", "Mt 5:1-12", "Mc 1", "Lc 2:1-20", "Hch 2", "Ap 21", "Ef 2:8-9", "Flp 4:13",
  "Rm 8", "Rm 8:28–39", "Jn 1:1", "Kol 3", "Ps 23 1", "Mat 5 3-12", "Gen 1-3", "Gen 1-4", "Gen 49-55", "Obadiah 2-4",
  "2 John 3-", "2 John 12", "2 John 14", "Gen ٣", "Genesis ۳:۴", "Gen ৩:১৬", "John ৩:১৬-১৮", "Gen ၃:၁၆", "John ၃:၁၆-၁၈",
];

const cases = [];
const add = (lang, input) => cases.push({ lang, in: input });
for (const l of site.I18N.LANGS) {
  for (const c of COMMON) add(l.code, c);
}
// Every book name in every language, with assorted forms.
const forms = [(n, b) => n, (n, b) => n + " " + Math.min(3, b.chapters), (n, b) => n + " 1:1", (n, b) => n + " " + b.chapters + ":2-4",
  (n, b) => n + " " + (b.chapters + 1), (n, b) => n.slice(0, Math.max(2, Math.ceil(n.length / 2)))];
for (const l of site.I18N.LANGS) {
  const books = booksFor(site, l.code);
  books.forEach((b, i) => add(l.code, forms[i % forms.length](b.name, b)));
  books.forEach((b, i) => add(l.code, forms[(i + 3) % forms.length](b.name.toLowerCase(), b)));
}
// A sample of each pack's own spellings.
for (const code of Object.keys(packs)) {
  const p = packs[code];
  let k = 0;
  for (const id of Object.keys(p.aliases || {})) {
    for (const a of p.aliases[id]) { if (k++ % 3 === 0) add(code, a + " " + (k % 5 + 1) + ":" + (k % 7 + 1)); }
  }
  for (const stem of Object.keys(p.numbered || {})) {
    p.numbered[stem].forEach((n, j) => { add(code, (j % 3 + 1) + " " + n + " 1"); add(code, n + " 2"); });
  }
}

const results = cases.map((c) => {
  const books = booksFor(site, c.lang);
  R.setLang(c.lang);
  R.setPsalm(site.I18N.psalm());
  const r = { lang: c.lang, in: c.in, out: R.parse(c.in, books) };
  if (!/\d/.test(c.in)) r.sug = R.suggest(c.in, books, 8).map((s) => s.id);
  return r;
});
fs.mkdirSync(path.dirname(out), { recursive: true });
fs.writeFileSync(out, JSON.stringify(results, null, 0).replace(/\},\{"lang"/g, '},\n{"lang"'));
const ok = results.filter((r) => r.out.ok).length;
console.log("wrote", out, results.length, "cases,", ok, "parse ok");

// Loads the website's ref.js and i18n.js in a sandbox, the way the Study Tools page does. CC0.
import fs from "node:fs";
import vm from "node:vm";
import path from "node:path";

export function loadSite(refDir) {
  const store = {};
  const ctx = {
    localStorage: { getItem: (k) => (k in store ? store[k] : null), setItem: (k, v) => { store[k] = String(v); } },
    navigator: { languages: ["en-US"], language: "en-US" },
    document: { readyState: "complete", documentElement: {}, getElementById: () => null, querySelectorAll: () => [], addEventListener() {} },
  };
  ctx.window = ctx;
  vm.createContext(ctx);
  for (const f of ["ref.js", "i18n.js"]) {
    vm.runInContext(fs.readFileSync(path.join(refDir, f), "utf8"), ctx, { filename: f });
  }
  const meta = JSON.parse(fs.readFileSync(path.join(refDir, "meta.json"), "utf8"));
  return { RHWRef: ctx.RHWRef, I18N: ctx.RHWI18N, meta, src: fs.readFileSync(path.join(refDir, "i18n.js"), "utf8") };
}

// The books array the study page hands to the parser in a given interface language:
// localized names, with the English name kept in `en`.
export function booksFor(site, lang) {
  site.I18N.set(lang);
  return site.meta.books.map((b) => ({ id: b.id, slug: b.slug, name: site.I18N.bookName(b.id, b.name), en: b.name, chapters: b.chapters }));
}

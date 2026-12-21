/* Reading His Word: passage reference parser for the study tool's search box. Public domain (CC0).
 * Works in the browser (window.RHWRef) and in Node (module.exports) for tests. No dependencies.
 *
 *   RHWRef.parse("1 Jn 3:16-18", books) ->
 *     { ok: true, id: "1Jn", slug: "1-john", name: "1 John", mode: "range", c1: 3, v1: 16, c2: 3, v2: 18, label: "1 John 3:16–18" }
 *   RHWRef.parse("John 22", books) ->
 *     { ok: false, msg: "John has 21 chapters.", suggest: "John 21" }
 *   RHWRef.suggest("ph", books) -> [ {id, name}, ... ] book names for type-ahead
 *
 * books: the "books" array from data/meta.json ({id, slug, name, chapters}).
 * Modes: "chapter" (book or book + chapter), "verse" (one verse), "range" (verses, may cross chapters).
 */
(function (root) {
  "use strict";

  // Abbreviations and other names, by meta.json id. Numbered books list the name without its number.
  var ALIASES = {
    Gen: ["genesis", "gen", "ge", "gn"],
    Exo: ["exodus", "exod", "exo", "ex"],
    Lev: ["leviticus", "lev", "le", "lv"],
    Num: ["numbers", "num", "nu", "nm", "nb"],
    Deu: ["deuteronomy", "deut", "deu", "dt", "de"],
    Jos: ["joshua", "josh", "jos", "jsh"],
    Jdg: ["judges", "judg", "jdg", "jg", "jdgs"],
    Rut: ["ruth", "ru", "rth", "rut"],
    Ezr: ["ezra", "ezr"],
    Neh: ["nehemiah", "neh", "ne"],
    Est: ["esther", "esth", "est", "es"],
    Job: ["job", "jb"],
    Psa: ["psalms", "psalm", "ps", "psa", "pss", "psm", "pslm", "psalter"],
    Pro: ["proverbs", "prov", "pro", "prv", "pr"],
    Ecc: ["ecclesiastes", "eccl", "eccles", "ecc", "ec", "qoh", "qoheleth"],
    Sng: ["songofsongs", "songofsolomon", "song", "songs", "sos", "so", "ss", "canticles", "canticle", "cant", "sng"],
    Isa: ["isaiah", "isa", "is"],
    Jer: ["jeremiah", "jer", "je", "jr"],
    Lam: ["lamentations", "lam", "la"],
    Ezk: ["ezekiel", "ezek", "eze", "ezk"],
    Dan: ["daniel", "dan", "da", "dn"],
    Hos: ["hosea", "hos", "ho"],
    Jol: ["joel", "jl", "joe", "jol"],
    Amo: ["amos", "am", "amo"],
    Oba: ["obadiah", "obad", "oba", "ob"],
    Jon: ["jonah", "jon", "jnh"],
    Mic: ["micah", "mic", "mi"],
    Nam: ["nahum", "nah", "na", "nam"],
    Hab: ["habakkuk", "hab", "hb"],
    Zep: ["zephaniah", "zeph", "zep", "zp"],
    Hag: ["haggai", "hag", "hg"],
    Zec: ["zechariah", "zech", "zec", "zc"],
    Mal: ["malachi", "mal", "ml"],
    Mat: ["matthew", "matt", "mat", "mt"],
    Mrk: ["mark", "mrk", "mk", "mr", "mar"],
    Luk: ["luke", "luk", "lk"],
    Jhn: ["john", "jhn", "jn", "joh"],
    Act: ["acts", "act", "ac"],
    Rom: ["romans", "rom", "ro", "rm"],
    Gal: ["galatians", "gal", "ga"],
    Eph: ["ephesians", "eph", "ephes"],
    Php: ["philippians", "phil", "php", "pp", "philip"],
    Col: ["colossians", "col"],
    Tit: ["titus", "tit"],
    Phm: ["philemon", "philem", "phlm", "phm", "pm"],
    Heb: ["hebrews", "heb"],
    Jas: ["james", "jas", "jms", "jm"],
    Jud: ["jude", "jud", "jd"],
    Rev: ["revelation", "revelations", "rev", "re", "rv", "apocalypse", "apoc"]
  };
  // Numbered books: name stem -> ids by number
  var NUMBERED = [
    { ids: ["1Sa", "2Sa"], names: ["samuel", "sam", "sa", "sm", "sml"] },
    { ids: ["1Ki", "2Ki"], names: ["kings", "kgs", "ki", "kin", "kg", "kngs"] },
    { ids: ["1Ch", "2Ch"], names: ["chronicles", "chron", "chr", "ch", "chro"] },
    { ids: ["1Co", "2Co"], names: ["corinthians", "cor", "co", "corin"] },
    { ids: ["1Th", "2Th"], names: ["thessalonians", "thess", "thes", "th"] },
    { ids: ["1Ti", "2Ti"], names: ["timothy", "tim", "ti", "tm"] },
    { ids: ["1Pe", "2Pe"], names: ["peter", "pet", "pe", "pt", "ptr"] },
    { ids: ["1Jn", "2Jn", "3Jn"], names: ["john", "jn", "jhn", "joh", "jo"] },
    { ids: ["Gen", "Exo", "Lev", "Num", "Deu"], names: [] }   // German "1. Mose" … "5. Mose" (names come from the German pack)
  ];
  // Spanish names and abbreviations (accents are ignored when matching)
  var ALIASES_ES = {
    Gen: ["genesis", "gn"], Exo: ["exodo", "ex", "exo"], Lev: ["levitico", "lv"], Num: ["numeros", "nm", "num"],
    Deu: ["deuteronomio", "dt", "deut"], Jos: ["josue", "jos"], Jdg: ["jueces", "jue", "jc"], Rut: ["rut", "rt"],
    Ezr: ["esdras", "esd"], Neh: ["nehemias", "neh"], Est: ["ester", "est"], Job: ["job"],
    Psa: ["salmos", "salmo", "sal", "sl"], Pro: ["proverbios", "prov", "pr"], Ecc: ["eclesiastes", "ecl"],
    Sng: ["cantares", "cantar", "cantardeloscantares", "cnt", "cant"], Isa: ["isaias", "is"], Jer: ["jeremias", "jer"],
    Lam: ["lamentaciones", "lm"], Ezk: ["ezequiel", "ez"], Dan: ["daniel", "dn"], Hos: ["oseas", "os"], Jol: ["joel", "jl"],
    Amo: ["amos", "am"], Oba: ["abdias", "abd"], Jon: ["jonas", "jon"], Mic: ["miqueas", "miq"], Nam: ["nahum", "nah"],
    Hab: ["habacuc", "hab"], Zep: ["sofonias", "sof"], Hag: ["hageo", "hag"], Zec: ["zacarias", "zac"], Mal: ["malaquias", "mal"],
    Mat: ["mateo", "mt"], Mrk: ["marcos", "mc", "mr"], Luk: ["lucas", "lc"], Jhn: ["juan", "jn"], Act: ["hechos", "hch", "hech"],
    Rom: ["romanos", "ro", "rom"], Gal: ["galatas", "ga", "gal"], Eph: ["efesios", "ef"], Php: ["filipenses", "flp", "fil"],
    Col: ["colosenses", "col"], Tit: ["tito", "tit"], Phm: ["filemon", "flm"], Heb: ["hebreos", "heb"],
    Jas: ["santiago", "stg", "sant"], Jud: ["judas", "jds"], Rev: ["apocalipsis", "ap", "apoc"]
  };
  Object.keys(ALIASES_ES).forEach(function (id) {
    ALIASES_ES[id].forEach(function (a) { if (ALIASES[id].indexOf(a) < 0) ALIASES[id].push(a); });
  });
  [["samuel", "sam", "s"], ["reyes", "rey", "r"], ["cronicas", "cron", "cr"], ["corintios", "corin", "co"],
   ["tesalonicenses", "tes", "ts"], ["timoteo", "tim", "ti"], ["pedro", "ped", "p"], ["juan", "jn"]].forEach(function (names, i) {
    names.forEach(function (n) { if (NUMBERED[i].names.indexOf(n) < 0) NUMBERED[i].names.push(n); });
  });
  var NUM_WORDS = { "1": 1, "2": 2, "3": 3, "4": 4, "5": 5, i: 1, ii: 2, iii: 3, "1st": 1, "2nd": 2, "3rd": 3, first: 1, second: 2, third: 3 };

  var index = null, indexFor = null;
  function fold(s) {   // drop Latin/Cyrillic accents and Arabic vowel marks, hamza marks and tatweel (Devanagari signs stay)
    s = String(s || "").replace(/[łŁ]/g, "l").replace(/[øØ]/g, "o").replace(/[đĐ]/g, "d");
    return (s.normalize ? s.normalize("NFD") : s).replace(/[\u0300-\u036f\u064B-\u0652\u0670\u0654\u0655\u0640]/g, "");
  }
  function key(s) { return fold(s).toLowerCase().replace(/[^\p{L}\p{M}\p{N}]/gu, ""); }   // any alphabet (Latin, Cyrillic, Devanagari, Arabic…)
  function build(books) {
    if (indexFor === books && index) return index;
    var byId = {}, plain = {}, numbered = {};
    books.forEach(function (b) { byId[b.id] = b; });
    Object.keys(ALIASES).forEach(function (id) { if (byId[id]) ALIASES[id].forEach(function (a) { plain[a] = id; }); });
    NUMBERED.forEach(function (g) {
      g.names.forEach(function (n) { g.ids.forEach(function (id, i) { if (byId[id]) numbered[(i + 1) + n] = id; }); });
    });
    // Every full name, without spaces, is accepted too ("1samuel", "songofsongs").
    books.forEach(function (b) {   // abbreviations already claimed win (Portuguese "Jó" must not take "Jo" = João)
      [b.name, b.en].forEach(function (nm) { var k = key(nm); if (!k) return; if (/^\d/.test(k)) { if (!numbered[k]) numbered[k] = b.id; } else if (!plain[k]) plain[k] = b.id; });
    });
    index = { byId: byId, plain: plain, numbered: numbered };
    indexFor = books;
    return index;
  }
  var PSALM = "Psalm";
  function displayName(b) { return b.id === "Psa" ? PSALM : b.name; }
  // The study page renames the books for its interface language; the index is rebuilt to match.
  function setPsalm(p) { PSALM = p || "Psalm"; index = null; indexFor = null; }

  // Split "1st John 3:16" into number prefix, book words and the numbers that follow.
  function splitInput(text) {
    var s = fold(text).toLowerCase().replace(/(\d)\s*[ºª°]/g, "$1")
      .replace(/(\p{L}\p{M}*)[-‐‑‒–—―−](?=\p{L})/gu, "$1")   // hyphens inside a name (Vietnamese "Thi-thiên", "Rô-ma")
      .replace(/[‐-―−]/g, "-")      // dashes
      .replace(/(\d)\s*(?:to|through|thru)\s*(\d)/g, "$1-$2")
      .replace(/\s+/g, " ").trim();
    var m = /^(?:(1st|2nd|3rd|first|second|third|iii|ii|i|[1-5])(?:\s+|\.\s*|(?=\p{L})))?\s*(\p{L}[\p{L}\p{M} .'’]*?)\.?\s*(\d.*)?$/u.exec(s);
    if (!m) return null;
    var num = m[1] || "", words = m[2] || "", rest = (m[3] || "").trim();
    // Roman "i"/"ii"/"iii" only count as a number when separated from the name ("I John", not "Isaiah").
    if (/^i+$/.test(num) && !/^(i{1,3})[ .]/.test(s)) { words = num + words; num = ""; }
    return { num: num ? NUM_WORDS[num] : 0, words: key(words), rest: rest };
  }

  function findBook(num, words, books) {
    var ix = build(books);
    if (num) {
      // The interface language's own numbered names win over the numbered stems of other languages (Russian «1 Цар» is
      // 1 Samuel, Ukrainian «1 Цар» 1 Kings); a full name with its number that no stem builds comes next («3 Царств»).
      var own = OWN[LANG] || {};
      var id = (own[num + words] && ix.byId[own[num + words]] ? own[num + words] : null) || ix.numbered[num + words] || ix.plain[num + words];
      if (id) return { book: ix.byId[id] };
      // prefix of a numbered full name: "1 thessal"
      var cands = books.filter(function (b) { return key(b.name).indexOf(num + words) === 0; });
      if (cands.length === 1) return { book: cands[0] };
      if (cands.length > 1) return { ambiguous: cands };
      return null;
    }
    if (ix.plain[words]) return { book: ix.byId[ix.plain[words]] };
    // a numbered book named without its number: "Samuel" -> 1 or 2 Samuel? "John" is the Gospel (in plain).
    var groups = NUMBERED.filter(function (g) { return g.names.indexOf(words) >= 0; });
    if (groups.length) return { ambiguous: groups[0].ids.map(function (id) { return ix.byId[id]; }).filter(Boolean) };
    if (words.length >= 2) {
      var pre = books.filter(function (b) { return !/^\d/.test(b.name) && key(b.name).indexOf(words) === 0; });
      if (pre.length === 1) return { book: pre[0] };
      if (pre.length > 1) return { ambiguous: pre };
      var anyAlias = Object.keys(ix.plain).filter(function (a) { return a.indexOf(words) === 0; })
        .map(function (a) { return ix.plain[a]; }).filter(function (id, i, arr) { return arr.indexOf(id) === i; });
      if (anyAlias.length === 1) return { book: ix.byId[anyAlias[0]] };
    }
    return null;
  }

  function label(b, r) {
    var n = displayName(b);
    if (r.mode === "chapter") return n + " " + r.c1;
    if (r.mode === "verse") return n + " " + r.c1 + ":" + r.v1;
    return n + " " + r.c1 + ":" + r.v1 + "–" + (r.c2 !== r.c1 ? r.c2 + ":" : "") + (r.v2 >= 999 ? "end" : r.v2);
  }

  function parseCJK(raw, books) {
    var s = raw.replace(/[０-９]/g, function (d) { return String.fromCharCode(d.charCodeAt(0) - 0xFEE0); })
      .replace(/[：﹕]/g, ":").replace(/[，、]/g, ",").replace(/[－—–～~至到]/g, "-").replace(/\s+/g, "")
      .replace(/(\d+)章(\d+)节?/g, "$1:$2").replace(/(\d+)[章篇]/g, "$1").replace(/(\d+)节/g, "$1");
    var m = /^([^\d]+?)(\d.*)?$/.exec(s);
    if (!m) return null;
    var name = m[1], id = CJK[name] || CJK[name.replace(/[书書篇記记]$/, "")];
    if (!id) return { ok: false, msg: "“" + raw + "” isn’t a book name I know." };
    var b = books.filter(function (x) { return x.id === id; })[0];
    if (!b) return null;
    var g = NUMBERED.filter(function (x) { return x.ids.indexOf(id) >= 0 && x.names.length; })[0];
    var en = g && g.ids.length < 5 ? (g.ids.indexOf(id) + 1) + " " + g.names[0] : (ALIASES[id] || [b.en || b.name])[0];
    return parse(en + (m[2] ? " " + m[2] : ""), books);
  }
  function parse(text, books) {
    var raw = String(text || "").trim()
      .replace(/[\u0966-\u096F]/g, function (d) { return String(d.charCodeAt(0) - 0x0966); })   // Devanagari digits
      .replace(/[\u0660-\u0669]/g, function (d) { return String(d.charCodeAt(0) - 0x0660); })   // Arabic-Indic digits
      .replace(/[\u06F0-\u06F9]/g, function (d) { return String(d.charCodeAt(0) - 0x06F0); })
      .replace(/[\u09E6-\u09EF]/g, function (d) { return String(d.charCodeAt(0) - 0x09E6); })   // Bengali digits
      .replace(/[\u1040-\u1049]/g, function (d) { return String(d.charCodeAt(0) - 0x1040); })   // Myanmar digits
      .replace(/\u060C/g, ",").replace(/\u061B/g, ";")   // Arabic comma, semicolon
      .replace(/^(\D*?\p{L})\s*«\s*([1-5])\s*»/u, "$2 $1")   // Uyghur puts a book's number after its name: «سامۇئىل «1» 3:1» = 1 Samuel 3:1
      .replace(/^([1-5])\s*-\s*(?=\p{L})/u, "$1 ");   // "1-سامۇئىل", "1-Samuel"
    if (CJK_RE.test(raw)) { var cj = parseCJK(raw, books); if (cj) return cj; }
    if (/[\uac00-\ud7a3]/.test(raw)) raw = raw   // Korean: 요한복음 3장 16절, 시편 23편, 롬 8:28~39, 요한1서
      .replace(/(\d+)\s*장\s*(\d+)\s*절?/g, "$1:$2").replace(/(\d+)\s*[장편]/g, "$1").replace(/(\d+)\s*절/g, "$1")
      .replace(/[~～]/g, "-").replace(/요한\s*([123])\s*서/, function (m, n) { return "요한" + "일이삼"[n - 1] + "서"; });
    raw = raw.replace(/^j[óò](?=[\s.\d]|$)/i, "Job");   // Portuguese "Jó" = Job; "Jo" = João (John)
    if (!raw) return { ok: false, msg: "Type a passage, like John 3:16." };
    var p = splitInput(raw);
    if (!p || !p.words) return { ok: false, msg: "Start with a book name, like John 3:16 or Gen 1." };
    var f = findBook(p.num, p.words, books);
    if (!f) return { ok: false, msg: "“" + raw + "” isn’t a book name I know." };
    if (f.ambiguous) return { ok: false, msg: "Which book did you mean:", options: f.ambiguous.map(function (b) { return b.name; }), suggest: f.ambiguous[0].name + " 1" };
    var b = f.book, rest = p.rest;
    var one = b.chapters === 1;
    var r = { mode: "chapter", c1: 1, v1: 0, c2: 1, v2: 0 };
    if (rest) {
      // c[:. ]v[-[c:]v]   or   c[-c]
      // a trailing dash means "to the end of the chapter": 41:37- → 41:37 through the chapter's last verse (Dick, Dec 4, 2026)
      var open = /^(\d+)\s*[:.,]\s*(\d+)\s*-\s*$/.exec(rest);
      if (open) rest = open[1] + ":" + open[2] + "-999";
      else if (one && /^\d+\s*-\s*$/.test(rest)) rest = "1:" + parseInt(rest, 10) + "-999";   // Jude 5- → Jude 5 to the end
      else rest = rest.replace(/^(\d+)\s*-\s*$/, "$1");
      var m = /^(\d+)(?:\s*[:.,]\s*(\d+)|\s+(\d+))?(?:\s*-\s*(\d+)(?:\s*[:.,]\s*(\d+))?)?\s*$/.exec(rest);
      if (!m) return { ok: false, msg: "I couldn’t read “" + rest + "”. Try a form like 3, 3:16 or 3:16–18.", suggest: label(b, { mode: "chapter", c1: 1 }) };
      var a = +m[1], v = m[2] ? +m[2] : m[3] ? +m[3] : 0, e1 = m[4] ? +m[4] : 0, e2 = m[5] ? +m[5] : 0;
      if (one && !v) {                       // Jude 5, Jude 5-7: verses of the only chapter
        if (a === 1 && !e1) r = { mode: "chapter", c1: 1, v1: 0, c2: 1, v2: 0 };
        else { v = a; a = 1; r = null; }
      }
      if (r === null || v) {
        if (!v) v = 1;
        if (e1 && e2) r = { mode: "range", c1: a, v1: v, c2: e1, v2: e2 };
        else if (e1) r = { mode: "range", c1: a, v1: v, c2: a, v2: e1 };
        else r = { mode: "verse", c1: a, v1: v, c2: a, v2: v };
      } else if (e1) {
        r = e1 === a ? { mode: "chapter", c1: a, v1: 0, c2: a, v2: 0 } : { mode: "range", c1: a, v1: 1, c2: e1, v2: 999, chapters: true };
      } else r = { mode: "chapter", c1: a, v1: 0, c2: a, v2: 0 };
    }
    var nm = displayName(b);
    if (r.c1 < 1 || r.v1 < 0) return { ok: false, msg: "Chapters and verses start at 1.", suggest: nm + " 1" };
    if (r.c1 > b.chapters) {
      return { ok: false, msg: b.name + (b.chapters === 1 ? " has only one chapter." : " has " + b.chapters + " chapters."), suggest: nm + " " + b.chapters };
    }
    if (r.mode === "range") {
      if (r.c2 > b.chapters) { r.c2 = b.chapters; r.v2 = 999; }
      if (r.c2 < r.c1 || (r.c2 === r.c1 && r.v2 < r.v1)) return { ok: false, msg: "That range ends before it starts.", suggest: label(b, { mode: "verse", c1: r.c1, v1: r.v1 }) };
      if (r.c2 === r.c1 && r.v2 === r.v1) r.mode = "verse";
      if (r.c2 - r.c1 > 2) return { ok: false, msg: "Ranges can cover up to three chapters. To read more, go chapter by chapter.", suggest: nm + " " + r.c1 };
    }
    if (r.mode === "chapter") { r.c2 = r.c1; }
    var out = { ok: true, id: b.id, slug: b.slug, name: b.name, mode: r.mode, c1: r.c1, v1: r.v1, c2: r.c2, v2: r.v2 };
    out.label = r.chapters ? nm + " " + r.c1 + "–" + r.c2 : label(b, out);
    out.hash = hash(out);
    return out;
  }

  function hash(r) {
    var base = "#/" + r.slug + "/" + r.c1;
    if (r.mode === "chapter") return base;
    if (r.mode === "verse") return base + "/" + r.v1;
    return base + "/" + r.v1 + "-" + (r.c2 !== r.c1 ? r.c2 + ":" : "") + r.v2;
  }

  // Type-ahead: books whose name or abbreviation starts with what was typed (before any numbers).
  function suggest(text, books, max) {
    var p = splitInput(text);
    if (!p || p.rest) return [];
    var ix = build(books), seen = {}, out = [];
    var want = (p.num ? p.num : "") + p.words;
    if (!want) return [];
    var add = function (b) { if (b && !seen[b.id]) { seen[b.id] = 1; out.push({ id: b.id, name: b.name, slug: b.slug, chapters: b.chapters }); } };
    books.forEach(function (b) { if (key(b.name).indexOf(want) === 0) add(b); });
    Object.keys(p.num ? ix.numbered : ix.plain).forEach(function (a) {
      if (a.indexOf(want) === 0) add(ix.byId[(p.num ? ix.numbered : ix.plain)[a]]);
    });
    if (!p.num) books.forEach(function (b) { if (/^\d/.test(b.name) && key(b.name).slice(1).indexOf(want) === 0) add(b); });
    return out.slice(0, max || 8);
  }

  // Language packs (i18n.js) add their own book names and abbreviations; any language's spellings are accepted.
  var STEMS = ["samuel", "kings", "chronicles", "corinthians", "thessalonians", "timothy", "peter", "john", "mose"];
  // Chinese (and any other CJK) names: exact lookups, since they aren't spelled with letters
  var CJK = {}, CJK_RE = /[\u3400-\u9fff\uf900-\ufaff]/;
  var CJK_SUFFIX = {   // Chinese puts the number after the name: 撒母耳记上 / 撒上, 林前 / 哥林多前书, 约一 / 约翰一书
    samuel: [["上"], ["下"]], kings: [["上"], ["下"]], chronicles: [["上"], ["下"]],
    corinthians: [["前"], ["后", "後"]], thessalonians: [["前"], ["后", "後"]], timothy: [["前"], ["后", "後"]], peter: [["前"], ["后", "後"]],
    john: [["一", "壹"], ["二", "贰", "貳"], ["三", "叁", "參"]]
  };
  var OWN = {}, LANG = "en";   // per language: its own names that start with a number ("3царств" → 1Ki)
  function setLang(code) { LANG = code || "en"; }
  function addAliases(aliases, numbered, code) {
    if (code) {
      var o = OWN[code] = OWN[code] || {};
      Object.keys(aliases || {}).forEach(function (id) { aliases[id].forEach(function (a) { var k = key(a); if (/^\d/.test(k) && !o[k]) o[k] = id; }); });
    }
    Object.keys(aliases || {}).forEach(function (id) {
      if (!ALIASES[id]) ALIASES[id] = [];   // 1/2/3 books have no English list; Korean 삼상, 고전, 요일… need one
      aliases[id].forEach(function (a) { if (CJK_RE.test(a)) CJK[a] = id; });
      aliases[id].forEach(function (a) { a = key(a) || String(a); if (a && ALIASES[id].indexOf(a) < 0) ALIASES[id].push(a); });
    });
    Object.keys(numbered || {}).forEach(function (stem) {
      var i = STEMS.indexOf(stem); if (i < 0) return;
      numbered[stem].forEach(function (n) {
        if (!CJK_RE.test(n) || !CJK_SUFFIX[stem]) return;
        CJK_SUFFIX[stem].forEach(function (forms, k) {
          forms.forEach(function (f) { ["", "书", "書"].forEach(function (end) { CJK[n + f + end] = NUMBERED[i].ids[k]; }); });
        });
      });
      numbered[stem].forEach(function (n) { n = key(n) || String(n); if (n && NUMBERED[i].names.indexOf(n) < 0) NUMBERED[i].names.push(n); });
    });
    index = null; indexFor = null;
  }
  var api = { parse: parse, suggest: suggest, hash: hash, displayName: displayName, setPsalm: setPsalm, addAliases: addAliases, setLang: setLang };
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  else root.RHWRef = api;
})(this);

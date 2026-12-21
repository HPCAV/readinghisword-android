/* phon.js: the interlinear's transliteration in the reader's own script (Dick, Dec 20, 2026).
   Input: the `tr` of a word (Hebrew: a capital letter starts the stressed syllable, ' = aleph/ayin;
   Greek: ē ō long vowels, h = rough breathing, capitals only begin sentences or names).
   Output: a pronunciation guide in the reader's script or spelling. English keeps `tr` as it is.
   RHWPhon.conv(tr, heb, lang) → string; RHWPhon.rtl(lang) → true for right-to-left output. */
(function (root) {
  "use strict";
  var CONS = ["sh", "ch", "kh", "tz", "ts", "th", "ph", "ps", "ng", "gg", "b", "c", "d", "f", "g", "h", "j", "k", "l", "m", "n", "p", "q", "r", "s", "t", "v", "w", "x", "y", "z"];
  var VOW = ["ai", "ei", "oi", "ou", "au", "eu", "ui", "a", "e", "i", "o", "u", "ē", "ō"];

  // Split a transliteration into [{k:"c"|"v"|"x", t, st}] (x = a break: ' or ᾽ or -; st = stressed vowel).
  function tokens(tr, heb) {
    var low = tr.toLowerCase(), out = [], i = 0, stressNext = false;
    var lastCap = -1; if (heb) for (var q = 0; q < tr.length; q++) if (/[A-ZĒŌ]/.test(tr.charAt(q))) lastCap = q;
    while (i < low.length) {
      var ch = tr.charAt(i);
      if (heb && i === lastCap) stressNext = true;
      var hit = null, list = CONS.concat(VOW);
      // Greek: "ng"/"gg" only as written; otherwise longest match first
      for (var n = 0; n < list.length; n++) if (low.substr(i, list[n].length) === list[n]) { hit = list[n]; break; }
      if (hit) {
        // ai, ei, oi ... before another vowel split (e.g. "ui-on"): keep simple, digraph wins
        var isV = VOW.indexOf(hit) >= 0;
        out.push({ k: isV ? "v" : "c", t: hit, st: isV && stressNext });
        if (isV) stressNext = false;
        i += hit.length;
      } else {
        if (ch === "'" || ch === "\u1fbd" || ch === "-" || ch === "\u2019") out.push({ k: "x", t: ch === "-" ? "-" : "'" });
        i++;
      }
    }
    // a glottal mark at the very start or end of a word isn't pronounced
    while (out.length && out[0].k === "x" && out[0].t === "'") out.shift();
    while (out.length && out[out.length - 1].k === "x" && out[out.length - 1].t === "'") out.pop();
    return out;
  }
  function vow(t) { return t && t.k === "v"; }
  function con(t) { return t && t.k === "c"; }

  /* ---------- Latin spellings for languages written in Latin letters ---------- */
  var LAT = {
    es: { sh: "sh", ch: "j", kh: "j", h: "j", y: "y", ts: "ts", tz: "ts", ē: "e", ō: "o", acc: true },
    pt: { sh: "x", ch: "kh", kh: "kh", y: "i", ē: "e", ō: "o", acc: true },
    fr: { sh: "ch", ch: "kh", kh: "kh", u: "ou", ou: "ou", ē: "è", ō: "ô", y: "y", e: "é", acc: false },
    it: { sh: "sh", ch: "kh", kh: "kh", y: "i", ē: "e", ō: "o", acc: true },
    de: { sh: "sch", ch: "ch", kh: "ch", y: "j", z: "s", ts: "z", tz: "z", v: "w", ē: "e", ō: "o", acc: false },
    nl: { sh: "sj", ch: "ch", kh: "ch", y: "j", u: "oe", ou: "oe", ē: "ee", ō: "oo", acc: false },
    pl: { sh: "sz", ch: "ch", kh: "ch", y: "j", ts: "c", tz: "c", v: "w", ē: "e", ō: "o", acc: false },
    ht: { sh: "ch", ch: "kh", kh: "kh", u: "ou", ou: "ou", ē: "è", ō: "ò", e: "e", acc: false },
    sw: { ch: "kh", kh: "kh", ē: "e", ō: "o", acc: false },
    yo: { sh: "ṣ", ch: "h", kh: "h", ē: "ẹ", ō: "ọ", acc: false },
    tl: { sh: "sy", ch: "kh", kh: "kh", ē: "e", ō: "o", acc: false },
    vi: { sh: "s", ch: "kh", kh: "kh", ē: "ê", ō: "ô", acc: false }
  };
  LAT["pt-PT"] = LAT.pt;
  var ACUTE = { a: "á", e: "é", i: "í", o: "ó", u: "ú" };
  function latin(tk, L) {
    var s = "";
    tk.forEach(function (t) {
      if (t.k === "x") { if (t.t === "-") s += "-"; else s += "’"; return; }
      var x = L[t.t] != null ? L[t.t] : t.t;
      if (t.k === "v" && t.st && L.acc) x = (ACUTE[x.charAt(0)] || x.charAt(0)) + x.slice(1);
      s += x;
    });
    return s;
  }

  /* ---------- Cyrillic ---------- */
  function cyr(tk, uk) {
    var C = { sh: "ш", ch: "х", kh: "х", tz: "ц", ts: "ц", th: "т", ph: "ф", ps: "пс", ng: "нг", gg: "нг", b: "б", c: "к", d: "д", f: "ф",
      g: uk ? "ґ" : "г", h: uk ? "г" : "х", j: "дж", k: "к", l: "л", m: "м", n: "н", p: "п", q: "к", r: "р", s: "с", t: "т", v: "в", w: "в", x: "кс", y: "й", z: "з" };
    var V = { a: "а", e: "е", i: uk ? "і" : "и", o: "о", u: "у", ē: "е", ō: "о", ai: "ай", ei: "ей", oi: "ой", ou: "у", au: "ав", eu: "ев", ui: uk ? "уї" : "уи" };
    var s = "";
    tk.forEach(function (t, n) {
      if (t.k === "x") { if (t.t === "-") s += "-"; return; }
      var x;
      if (t.k === "c") {
        // y + vowel → я/е/ю/йо
        if (t.t === "y" && vow(tk[n + 1])) { t.yy = 1; return; }
        x = C[t.t];
      } else {
        x = V[t.t];
        if (n && tk[n - 1].yy) x = { a: "я", e: uk ? "є" : "е", i: uk ? "ї" : "и", o: "йо", u: "ю" }[t.t.charAt(0)] + V[t.t].slice(1);
        if (t.st) x = x.charAt(0) + "\u0301" + x.slice(1);
      }
      s += x;
    });
    return s;
  }

  /* ---------- Indic (Devanagari, Telugu, Tamil) ---------- */
  var INDIC = {
    hi: { C: { sh: "श", ch: "ख़", kh: "ख़", tz: "त्स", ts: "त्स", th: "थ", ph: "फ़", ps: "प्स", ng: "ङ्ग", gg: "ङ्ग", b: "ब", c: "क", d: "द", f: "फ़", g: "ग", h: "ह", j: "ज", k: "क", l: "ल", m: "म", n: "न", p: "प", q: "क़", r: "र", s: "स", t: "त", v: "व", w: "व", x: "क्स", y: "य", z: "ज़" },
      I: { a: "आ", e: "ए", i: "ई", o: "ओ", u: "ऊ", ē: "ए", ō: "ओ", ai: "ऐ", ei: "ए", oi: "ओइ", ou: "ऊ", au: "औ", eu: "एउ", ui: "उइ" },
      M: { a: "ा", e: "े", i: "ी", o: "ो", u: "ू", ē: "े", ō: "ो", ai: "ै", ei: "े", oi: "ोइ", ou: "ू", au: "ौ", eu: "ेउ", ui: "ुइ" }, X: "्" },
    te: { C: { sh: "ష", ch: "ఖ", kh: "ఖ", tz: "త్స", ts: "త్స", th: "థ", ph: "ఫ", ps: "ప్స", ng: "ంగ", gg: "ంగ", b: "బ", c: "క", d: "ద", f: "ఫ", g: "గ", h: "హ", j: "జ", k: "క", l: "ల", m: "మ", n: "న", p: "ప", q: "క", r: "ర", s: "స", t: "త", v: "వ", w: "వ", x: "క్స", y: "య", z: "జ" },
      I: { a: "అ", e: "ఎ", i: "ఇ", o: "ఒ", u: "ఉ", ē: "ఏ", ō: "ఓ", ai: "ఐ", ei: "ఏ", oi: "ఒయి", ou: "ఊ", au: "ఔ", eu: "ఎవు", ui: "ఉయి" },
      M: { a: "", e: "ె", i: "ి", o: "ొ", u: "ు", ē: "ే", ō: "ో", ai: "ై", ei: "ే", oi: "ొయి", ou: "ూ", au: "ౌ", eu: "ెవు", ui: "ుయి" }, X: "్" },
    ta: { C: { sh: "ஷ", ch: "க", kh: "க", tz: "ட்ஸ", ts: "ட்ஸ", th: "த", ph: "ஃப", ps: "ப்ஸ", ng: "ங்க", gg: "ங்க", b: "ப", c: "க", d: "த", f: "ஃப", g: "க", h: "ஹ", j: "ஜ", k: "க", l: "ல", m: "ம", n: "ன", p: "ப", q: "க", r: "ர", s: "ஸ", t: "த", v: "வ", w: "வ", x: "க்ஸ", y: "ய", z: "ஸ" },
      I: { a: "அ", e: "எ", i: "இ", o: "ஒ", u: "உ", ē: "ஏ", ō: "ஓ", ai: "ஐ", ei: "ஏ", oi: "ஒயி", ou: "ஊ", au: "ஔ", eu: "எவு", ui: "உயி" },
      M: { a: "", e: "ெ", i: "ி", o: "ொ", u: "ு", ē: "ே", ō: "ோ", ai: "ை", ei: "ே", oi: "ொயி", ou: "ூ", au: "ௌ", eu: "ெவு", ui: "ுயி" }, X: "்" }
  };
  function indic(tk, S, lang) {
    var s = "", pc = false;
    tk.forEach(function (t, n) {
      if (t.k === "x") { if (pc) s += S.X; pc = false; if (t.t === "-") s += "-"; return; }
      if (t.k === "c") {
        var c = S.C[t.t];
        if (lang === "ta" && t.t === "n" && n === 0) c = "ந";   // Tamil: ந at the start of a word
        if (pc) s += S.X;
        s += c; pc = true;
      } else {
        s += pc ? S.M[t.t] : S.I[t.t]; pc = false;
      }
    });
    if (pc) s += S.X;
    return s;
  }

  /* ---------- Ethiopic (Amharic) ---------- */
  var ETH = { h: 0x1200, l: 0x1208, m: 0x1218, r: 0x1228, s: 0x1230, sh: 0x1238, q: 0x1240, b: 0x1260, v: 0x1268, t: 0x1270, th: 0x1270,
    ch: 0x12B8, kh: 0x12B8, n: 0x1290, k: 0x12A8, c: 0x12A8, w: 0x12C8, z: 0x12D8, y: 0x12E8, d: 0x12F0, j: 0x1300, g: 0x1308,
    tz: 0x1338, ts: 0x1338, p: 0x1350, f: 0x1348, ph: 0x1348, "'": 0x12A0 };
  var EORD = { a: 3, e: 4, ē: 4, i: 2, o: 6, ō: 6, u: 1, ou: 1, ei: 4, ai: 3, oi: 6, au: 3, eu: 4, ui: 1 };
  function eth(tk) {
    var s = "";
    for (var n = 0; n < tk.length; n++) {
      var t = tk[n];
      if (t.k === "x") { if (t.t === "-") s += "-"; continue; }
      if (t.k === "c") {
        var parts = t.t === "x" ? ["k", "s"] : t.t === "ps" ? ["p", "s"] : t.t === "ng" || t.t === "gg" ? ["n", "g"] : [t.t];
        for (var p = 0; p < parts.length; p++) {
          var base = ETH[parts[p]], last = p === parts.length - 1;
          if (last && vow(tk[n + 1])) { var v = tk[n + 1].t; s += String.fromCharCode(base + EORD[v]); if (v === "ai" || v === "oi" || v === "ui") s += "ይ"; if (v === "au") s += "ው"; n++; }
          else s += String.fromCharCode(base + 5);
        }
      } else {
        s += String.fromCharCode(0x12A0 + EORD[t.t]);
        if (t.t === "ai" || t.t === "oi" || t.t === "ui") s += "ይ";
      }
    }
    return s;
  }

  /* ---------- Hangul (Korean loanword style) ---------- */
  var KL = { g: 0, gg: 0, k: 15, c: 15, q: 15, x: 15, n: 2, d: 3, t: 16, th: 16, r: 5, l: 5, m: 6, b: 7, v: 7, w: 11, p: 17, ph: 17, f: 17, ps: 17,
    s: 9, sh: 9, z: 12, j: 12, tz: 14, ts: 14, ch: 18, kh: 18, h: 18, y: 11, ng: 0, "'": 11 };
  var KV = { a: 0, e: 5, ē: 5, i: 20, o: 8, ō: 8, u: 13, ai: 1, ei: 5, oi: 11, ou: 13, au: 8, eu: 13, ui: 16 };
  var KY = { 0: 2, 5: 7, 8: 12, 13: 17, 20: 20, 1: 3 };     // y + vowel
  var KSH = { 0: 2, 5: 7, 8: 12, 13: 17, 20: 20, 1: 3 };    // sh + vowel → 샤 셰 쇼 슈 시
  var KW = { 0: 9, 5: 15, 8: 14, 20: 16, 13: 13 };         // w + vowel → 와 웨 워 위
  var KT = { m: 16, n: 4, ng: 21, l: 8 };                   // finals allowed
  function syl(l, v, t) { return String.fromCharCode(0xAC00 + (l * 21 + v) * 28 + (t || 0)); }
  function addFinal(s, f) { var c = s.charCodeAt(s.length - 1) - 0xAC00; if (s && c >= 0 && c < 11172 && c % 28 === 0) return s.slice(0, -1) + String.fromCharCode(0xAC00 + c + f); return null; }
  function ko(tk) {
    var s = "";
    for (var n = 0; n < tk.length; n++) {
      var t = tk[n];
      if (t.k === "x") { if (t.t === "-") s += "-"; continue; }
      if (t.k === "v") { s += syl(11, KV[t.t]); continue; }
      var nx = tk[n + 1];
      if (vow(nx)) {
        var v = KV[nx.t], l = KL[t.t];
        if (t.t === "y") v = KY[v] != null ? KY[v] : v;
        if (t.t === "sh") v = KSH[v] != null ? KSH[v] : v;
        if (t.t === "w") { l = 11; v = KW[v] != null ? KW[v] : v; }
        if (t.t === "ps") s += "프";
        if (t.t === "x") s += "크", l = 9;
        // r/l between vowels after a vowel: Korean writes ㄹ final + ㄹ (e.g. 엘로힘 uses ㄹㄹ only for l)
        if (t.t === "l" && s) { var f = addFinal(s, 8); if (f) s = f; }
        s += syl(l, v); n++;
      } else {
        // consonant with no vowel after it
        if (KT[t.t] && s) { var f2 = addFinal(s, KT[t.t]); if (f2) { s = f2; continue; } }
        if (t.t === "'" || (t.t === "h" && !nx)) continue;
        if (t.t === "r" && s && !nx) { s += "르"; continue; }
        var l2 = KL[t.t], v2 = t.t === "sh" ? 20 : 18;
        if (t.t === "ps") { s += "프스"; continue; }
        if (t.t === "x") { s += "크스"; continue; }
        if (t.t === "tz" || t.t === "ts") { s += "츠"; continue; }
        s += syl(l2, v2);
      }
    }
    return s;
  }

  /* ---------- Arabic script (Arabic, Uyghur) ---------- */
  function ar(tk) {
    var C = { sh: "ش", ch: "خ", kh: "خ", tz: "تس", ts: "تس", th: "ث", ph: "ف", ps: "بس", ng: "نغ", gg: "نغ", b: "ب", c: "ك", d: "د", f: "ف", g: "غ", h: "ه", j: "ج",
      k: "ك", l: "ل", m: "م", n: "ن", p: "ب", q: "ق", r: "ر", s: "س", t: "ت", v: "ف", w: "و", x: "كس", y: "ي", z: "ز" };
    var V = { a: "ا", e: "ي", i: "ي", o: "و", u: "و", ē: "ي", ō: "و", ai: "اي", ei: "ي", oi: "وي", ou: "و", au: "او", eu: "يو", ui: "وي" };
    var VI = { a: "أ", e: "إي", i: "إي", o: "أو", u: "أو", ē: "إي", ō: "أو", ai: "أي", ei: "إي", oi: "أوي", ou: "أو", au: "أو", eu: "إيو", ui: "أوي" };
    var s = "", prev = null;
    tk.forEach(function (t, n) {
      if (t.k === "x") { if (t.t === "-") s += "-"; prev = null; return; }
      if (t.k === "c") { s += C[t.t]; prev = "c"; return; }
      // short unstressed e and a inside a word: a diacritic, not a letter
      if (prev === "c" && !t.st && n < tk.length - 1 && (t.t === "e" || t.t === "a")) s += t.t === "e" ? "ِ" : "َ";
      else s += prev === "c" ? V[t.t] : VI[t.t];
      prev = "v";
    });
    return s;
  }
  function ug(tk) {
    var C = { sh: "ش", ch: "خ", kh: "خ", tz: "تس", ts: "تس", th: "ت", ph: "ف", ps: "پس", ng: "ڭ", gg: "ڭگ", b: "ب", c: "ك", d: "د", f: "ف", g: "گ", h: "ھ", j: "ج",
      k: "ك", l: "ل", m: "م", n: "ن", p: "پ", q: "ق", r: "ر", s: "س", t: "ت", v: "ۋ", w: "ۋ", x: "كس", y: "ي", z: "ز" };
    var V = { a: "ا", e: "ې", i: "ى", o: "و", u: "ۇ", ē: "ې", ō: "و", ai: "اي", ei: "ېي", oi: "وي", ou: "ۇ", au: "اۋ", eu: "ېۋ", ui: "ۇي" };
    var s = "", prev = null;
    tk.forEach(function (t) {
      if (t.k === "x") { if (t.t === "-") s += "-"; prev = null; return; }
      if (t.k === "c") { s += C[t.t]; prev = "c"; return; }
      s += (prev === "c" ? "" : "ئ") + V[t.t]; prev = "v";
    });
    return s;
  }

  /* ---------- Chinese: pinyin-style syllables (Simplified), zhuyin (Traditional) ---------- */
  var PY_I = { b: "b", p: "p", ph: "f", f: "f", v: "w", w: "w", m: "m", d: "d", t: "t", th: "t", n: "n", l: "l", r: "l", g: "g", gg: "g", k: "k", c: "k", q: "k", x: "k",
    h: "h", ch: "h", kh: "h", s: "s", sh: "sh", z: "z", j: "j", tz: "c", ts: "c", y: "y", ng: "n", ps: "p" };
  var PY_F = { a: "a", e: "ei", ē: "ei", i: "i", o: "o", ō: "o", u: "u", ai: "ai", ei: "ei", oi: "ui", ou: "ou", au: "ao", eu: "you", ui: "ui" };
  // A vowel plus a following n/ng becomes a Mandarin final.
  var PY_N = { a: "an", ei: "en", e: "en", i: "in", o: "ong", u: "un", ai: "an", ou: "ong", au: "ang", ui: "un", eu: "en", oi: "ong" };
  var PY_NG = { a: "ang", ei: "eng", e: "eng", i: "ing", o: "ong", u: "ong", ai: "ang", ou: "ong", au: "ang", ui: "ong", eu: "eng", oi: "ong" };
  function pySyl(ini, fin) {
    if (ini === "s" && fin.charAt(0) === "i" && fin !== "i!") ini = "x";
    if (fin === "i!") fin = "i";
    if (ini === "y") return { a: "ya", ei: "ye", e: "ye", i: "yi", o: "yo", u: "you", ai: "yai", ou: "you", an: "yan", en: "yin", in: "yin", ong: "yong", ang: "yang", eng: "ying", ing: "ying", un: "yun" }[fin] || "y" + fin;
    if (ini === "w") return { a: "wa", ei: "wei", e: "wei", i: "wei", o: "wo", u: "wu", ai: "wai", an: "wan", en: "wen", in: "wen", ong: "weng", ang: "wang", eng: "weng", ing: "weng", un: "wen" }[fin] || "w" + fin;
    if (!ini) return { i: "yi", u: "wu", ui: "wei", in: "yin", ing: "ying", un: "wen", ong: "weng", ou: "ou" }[fin] || fin;
    if (fin === "you") fin = "ou";
    if (fin === "o" && !/^[bpmf]$/.test(ini)) fin = "uo";
    if (fin === "ong" && /^[bpmf]$/.test(ini)) fin = "eng";
    if (fin === "ei" && /^(d|t|z|c|s|sh)$/.test(ini)) fin = "e";
    if (fin === "i" && /^(sh|z|c)$/.test(ini)) fin = "i";
    if (fin === "u" && /^[jqx]$/.test(ini)) fin = "u";
    return ini + fin;
  }
  function pinyinSyls(tk) {
    var out = [];
    function nasal(f, m) { var nn = tk[m]; if (nn && nn.k === "c" && (nn.t === "n" || nn.t === "ng") && !vow(tk[m + 1])) { return [(nn.t === "n" ? PY_N : PY_NG)[f] || f + "n", 1]; } return [f, 0]; }
    for (var n = 0; n < tk.length; n++) {
      var t = tk[n];
      if (t.k === "x") continue;
      if (t.k === "v") { var r = nasal(t.t === "ē" ? "e" : t.t === "ō" ? "o" : t.t, n + 1); out.push(pySyl("", r[1] ? r[0] : PY_F[t.t])); n += r[1]; continue; }
      var ini = PY_I[t.t] || "";
      if (vow(tk[n + 1])) {
        var v = tk[n + 1].t, r2 = nasal(v === "ē" ? "e" : v === "ō" ? "o" : v, n + 2);
        out.push(pySyl(ini, r2[1] ? r2[0] : PY_F[v])); n += 1 + r2[1];
      } else if (t.t !== "'" && !(t.t === "h" && !tk[n + 1])) {
        out.push(/^(s|z|c)$/.test(ini) ? ini + "i" : ini === "sh" ? "shi" : pySyl(ini, ini === "y" ? "i" : "e"));
      }
    }
    return out;
  }
  var ZY_I = { b: "ㄅ", p: "ㄆ", m: "ㄇ", f: "ㄈ", d: "ㄉ", t: "ㄊ", n: "ㄋ", l: "ㄌ", g: "ㄍ", k: "ㄎ", h: "ㄏ", j: "ㄐ", q: "ㄑ", x: "ㄒ", zh: "ㄓ", ch: "ㄔ", sh: "ㄕ", r: "ㄖ", z: "ㄗ", c: "ㄘ", s: "ㄙ" };
  var ZY_F = { a: "ㄚ", o: "ㄛ", e: "ㄜ", ei: "ㄟ", ai: "ㄞ", ao: "ㄠ", ou: "ㄡ", an: "ㄢ", en: "ㄣ", ang: "ㄤ", eng: "ㄥ", i: "ㄧ", u: "ㄨ", uo: "ㄨㄛ", ui: "ㄨㄟ",
    in: "ㄧㄣ", ing: "ㄧㄥ", un: "ㄨㄣ", ong: "ㄨㄥ", uan: "ㄨㄢ", ian: "ㄧㄢ", iu: "ㄧㄡ", ia: "ㄧㄚ", ie: "ㄧㄝ", iao: "ㄧㄠ", ua: "ㄨㄚ", uai: "ㄨㄞ", ue: "ㄩㄝ", iong: "ㄩㄥ", iun: "ㄩㄣ", uen: "ㄨㄣ", ueng: "ㄨㄥ", uang: "ㄨㄤ", iang: "ㄧㄤ", iai: "ㄧㄞ", io: "ㄧㄛ" };
  function zySyl(p) {
    var m = /^(zh|ch|sh|[bpmfdtnlgkhjqxrzcsyw]?)(.*)$/.exec(p), ini = m[1], fin = m[2];
    if (ini === "y") { ini = ""; fin = fin === "i" || fin.charAt(0) === "i" ? fin : "i" + fin; if (fin === "iou") fin = "iu"; }
    if (ini === "w") { ini = ""; fin = fin.charAt(0) === "u" ? fin : "u" + fin; if (fin === "uei") fin = "ui"; }
    if (/^(zh|ch|sh|r|z|c|s)$/.test(ini) && fin === "i") return ZY_I[ini];
    var f = ZY_F[fin];
    if (f == null) f = fin.split("").map(function (c) { return ZY_F[c] || ""; }).join("");
    return (ZY_I[ini] || "") + f;
  }

  /* ---------- dispatch ---------- */
  function conv(tr, heb, lang) {
    if (!tr || !lang || lang === "en") return tr;
    var tk = tokens(tr, heb);
    switch (lang) {
      case "ru": return cyr(tk, false);
      case "uk": return cyr(tk, true);
      case "hi": case "te": case "ta": return indic(tk, INDIC[lang], lang);
      case "am": return eth(tk);
      case "ko": return ko(tk);
      case "ar": return ar(tk);
      case "ug": return ug(tk);
      case "zh": return pinyinSyls(tk).join("·");
      case "zh-TW": return pinyinSyls(tk).map(zySyl).join(" ");
      default: return LAT[lang] ? latin(tk, LAT[lang]) : tr;
    }
  }
  root.RHWPhon = { conv: conv, rtl: function (l) { return l === "ar" || l === "ug"; }, tokens: tokens };
  if (typeof module !== "undefined") module.exports = root.RHWPhon;
})(typeof window !== "undefined" ? window : globalThis);

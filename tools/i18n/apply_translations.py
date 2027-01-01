#!/usr/bin/env python3
"""Write app-only translations from a simple text file into values-<q>/strings*.xml.

Input file (one per language), UTF-8, lines:
    key=Translated text            (plain text: & ' " are escaped here; write \\n for a line break)
    plural_key.one=...             (one line per quantity of a <plurals>)
    +key=...                       (append this text to the existing value of key in values-<q>/strings.xml)
    # comment / blank lines ignored
Keys are routed to the file that holds them in values/ (strings.xml, strings_data.xml, ...).
Missing keys in an existing values-<q>/strings.xml are appended; the other files are (re)written whole.

Usage: apply_translations.py <res dir> <qualifier> <input.txt>
"""
import re, sys, os
from collections import OrderedDict

FILES = ["strings.xml", "strings_data.xml", "strings_sync.xml", "strings_words.xml",
         "strings_passage.xml", "strings_sermons.xml", "strings_feedback.xml", "strings_share.xml"]
HEADER = ("<!-- App-only strings: machine translation from values/%s, awaiting native review "
          "(docs/i18n-review.md). -->")

def esc(v):
    v = v.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    v = re.sub(r"(?<!\\)'", r"\\'", v)
    v = re.sub(r'(?<!\\)"', r'\\"', v)
    if v[:1] in "@?":
        v = "\\" + v
    return v

def en_keys(res, f):
    t = open(os.path.join(res, "values", f), encoding="utf-8").read()
    out = OrderedDict()
    for m in re.finditer(r'<(string|plurals)\s+name="([^"]+)"([^>]*)>(.*?)</\1>', t, re.S):
        if 'translatable="false"' in m.group(3):
            continue
        q = re.findall(r'quantity="(\w+)"', m.group(4)) if m.group(1) == "plurals" else None
        out[m.group(2)] = q
    return out

def main(res, q, src):
    tr, plur, app = {}, {}, {}
    for ln in open(src, encoding="utf-8"):
        ln = ln.rstrip("\n")
        if not ln.strip() or ln.lstrip().startswith("#"):
            continue
        k, v = ln.split("=", 1)
        k = k.strip()
        if k.startswith("+"):
            app[k[1:]] = v
        elif "." in k:
            b, qty = k.split(".", 1)
            plur.setdefault(b, OrderedDict())[qty] = v
        else:
            tr[k] = v
    used = set()
    for f in FILES:
        keys = en_keys(res, f)
        blocks = []
        for k, isp in keys.items():
            if isp is None:
                if k in tr:
                    blocks.append((k, ['    <string name="%s">%s</string>' % (k, esc(tr[k]))])); used.add(k)
            elif k in plur:
                b = ['    <plurals name="%s">' % k]
                for qty, v in plur[k].items():
                    b.append('        <item quantity="%s">%s</item>' % (qty, esc(v)))
                b.append("    </plurals>")
                blocks.append((k, b)); used.add(k)
        path = os.path.join(res, "values-" + q, f)
        if f == "strings.xml":
            t = open(path, encoding="utf-8").read()
            have = set(re.findall(r'name="([^"]+)"', t))
            new = [l for k, b in blocks if k not in have for l in b]
            for k, v in app.items():
                m = re.search(r'(<string name="%s"[^>]*>)(.*?)(</string>)' % re.escape(k), t, re.S)
                if m and esc(v) not in m.group(2):
                    t = t[:m.start(2)] + m.group(2) + esc(v) + t[m.end(2):]
            if new:
                t = t.replace("</resources>", "\n".join(new) + "\n</resources>")
            open(path, "w", encoding="utf-8").write(t)
        elif blocks:
            open(path, "w", encoding="utf-8").write(
                '<?xml version="1.0" encoding="utf-8"?>\n' + HEADER % f + "\n<resources>\n"
                + "\n".join(l for _, b in blocks for l in b) + "\n</resources>\n")
    unknown = (set(tr) | set(plur)) - used
    if unknown:
        print(q, "unused keys:", sorted(unknown))

if __name__ == "__main__":
    main(*sys.argv[1:])

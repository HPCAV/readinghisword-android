#!/usr/bin/env python3
"""Check that every translatable key in each English app strings file exists in every values-<q>/ copy,
with the same placeholders (%1$s, %d, %%), the same kind (string/plurals) and a parseable XML file.
Usage: check_translations.py [res dir]   (default app/src/main/res). Exit 1 on any problem."""
import re, sys, os, glob
import xml.etree.ElementTree as ET

FILES = ["strings.xml", "strings_data.xml", "strings_sync.xml", "strings_words.xml",
         "strings_passage.xml", "strings_sermons.xml", "strings_feedback.xml", "strings_share.xml"]
PH = re.compile(r"%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[sdfxXc%]")

def load(path):
    root = ET.parse(path).getroot()
    out = {}
    for el in root:
        if el.get("translatable") == "false":
            continue
        n = el.get("name")
        if el.tag == "string":
            out[n] = ("string", {"": "".join(el.itertext())})
        elif el.tag == "plurals":
            out[n] = ("plurals", {i.get("quantity"): "".join(i.itertext()) for i in el})
        elif el.tag == "string-array":
            out[n] = ("array", {str(i): "".join(x.itertext()) for i, x in enumerate(el)})
    return out

def ph(s):
    return sorted(PH.findall(s))

def main(res):
    bad = 0
    langs = sorted(d for d in glob.glob(os.path.join(res, "values-*"))
                   if os.path.exists(os.path.join(d, "strings_site.xml")))
    for f in FILES:
        en = load(os.path.join(res, "values", f))
        for d in langs:
            p = os.path.join(d, f)
            if not os.path.exists(p):
                print("MISSING FILE", p); bad += 1; continue
            try:
                tr = load(p)
            except ET.ParseError as e:
                print("XML ERROR", p, e); bad += 1; continue
            for k, (kind, vals) in en.items():
                if k not in tr:
                    print("MISSING", p, k); bad += 1; continue
                tkind, tvals = tr[k]
                if tkind != kind:
                    print("KIND", p, k, kind, tkind); bad += 1; continue
                if kind == "string":
                    if ph(vals[""]) != ph(tvals[""]):
                        print("PLACEHOLDER", p, k, ph(vals[""]), ph(tvals[""])); bad += 1
                elif kind == "plurals":
                    want = set(ph(vals["other"]))
                    if "other" not in tvals:
                        print("PLURAL no other", p, k); bad += 1
                    for q, v in tvals.items():
                        got = set(ph(v))
                        # a quantity may spell the number out ("one" → "a single"), but never add one
                        if not got <= want or (q == "other" and got != want):
                            print("PLACEHOLDER", p, k, q, sorted(want), sorted(got)); bad += 1
                else:
                    if len(vals) != len(tvals):
                        print("ARRAY LENGTH", p, k); bad += 1
            for k in tr:
                if k not in en:
                    print("EXTRA", p, k); bad += 1
    print("languages:", len(langs), "problems:", bad)
    return 1 if bad else 0

if __name__ == "__main__":
    sys.exit(main(sys.argv[1] if len(sys.argv) > 1 else "app/src/main/res"))

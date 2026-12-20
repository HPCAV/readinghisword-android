#!/usr/bin/env bash
# Rebuilds app/src/main/res/font from the brand fonts' variable TTFs in github.com/google/fonts (all SIL OFL 1.1):
# static instances (Android 7 has no variable-font support), subset to Latin, Latin Extended, Vietnamese,
# Cyrillic, monotonic Greek and punctuation; hinting dropped. Hebrew, polytonic Greek and other scripts fall back
# to the system's Noto fonts. Needs Python with fontTools (pip install fonttools).
# Usage: tools/fonts/make-fonts.sh <dir with the downloaded variable TTFs> [python]
set -euo pipefail
SRC=${1:?directory with CormorantGaramond[wght].ttf, SourceSerif4[opsz,wght].ttf, SourceSerif4-Italic[opsz,wght].ttf, Inter[opsz,wght].ttf}
PY=${2:-python3}
OUT="$(cd "$(dirname "$0")/../.." && pwd)/app/src/main/res/font"
TMP=$(mktemp -d)
U="U+0000-00FF,U+0100-024F,U+0250-02FF,U+0300-036F,U+0370-03FF,U+0400-052F,U+1E00-1EFF,U+2000-206F,U+20A0-20CF,U+2100-215F,U+2190-21FF,U+2212,U+2215,U+25CC,U+FB00-FB06,U+FEFF,U+FFFD"
inst() { # source output axis=value...
  local src=$1 out=$2; shift 2
  "$PY" -I -m fontTools.varLib.instancer "$SRC/$src" "$@" --update-name-table -q -o "$TMP/i.ttf"
  "$PY" -I -m fontTools.subset "$TMP/i.ttf" --unicodes="$U" --layout-features+=onum,lnum,tnum,pnum,frac,sups,subs \
    --name-IDs=0,1,2,3,4,5,6,13,14 --notdef-outline --no-hinting --desubroutinize --output-file="$OUT/$out"
}
inst "CormorantGaramond[wght].ttf" cormorant_garamond_semibold.ttf wght=600
inst "SourceSerif4[opsz,wght].ttf" source_serif_4_regular.ttf wght=400 opsz=18
inst "SourceSerif4[opsz,wght].ttf" source_serif_4_semibold.ttf wght=600 opsz=18
inst "SourceSerif4[opsz,wght].ttf" source_serif_4_bold.ttf wght=700 opsz=18
inst "SourceSerif4-Italic[opsz,wght].ttf" source_serif_4_italic.ttf wght=400 opsz=18
inst "Inter[opsz,wght].ttf" inter_regular.ttf wght=400 opsz=14
inst "Inter[opsz,wght].ttf" inter_medium.ttf wght=500 opsz=14
inst "Inter[opsz,wght].ttf" inter_semibold.ttf wght=600 opsz=14
rm -rf "$TMP"

#!/bin/sh
# Renders an app's Play Store graphics (icon, feature graphic per language) from their sources with headless Edge or
# Chrome (no other tools needed; perl comes with Git Bash).
# Usage: tools/store/render.sh <hiralearn|katalearn>   (from the project root)
# Output: fastlane/<app>/metadata/android/<locale>/images/
set -e
app="${1:?usage: tools/store/render.sh <hiralearn|katalearn>}"
case "$app" in
    hiralearn) title=HiraLearn; kana="か き く け"
        taglines="en-US|Read, write and hear hiragana
hu-HU|Hiragana: olvasás, írás, hallás
de-DE|Hiragana lesen, schreiben, hören" ;;
    katalearn) title=KataLearn; kana="カ キ ク ケ"
        taglines="en-US|Read, write and hear katakana
hu-HU|Katakana: olvasás, írás, hallás
de-DE|Katakana lesen, schreiben, hören" ;;
    *) echo "unknown app: $app" >&2; exit 1 ;;
esac
browser="${BROWSER_BIN:-/c/Program Files (x86)/Microsoft/Edge/Application/msedge.exe}"
meta=fastlane/$app/metadata/android
icon=tools/store/icon-$app.svg
winpath() { cygpath -w "$PWD/$1" 2>/dev/null || echo "$PWD/$1"; }
fileurl() { echo "file:///$(cygpath -m "$1" 2>/dev/null || echo "$1")"; }
shoot() { # page, png, width, height
    "$browser" --headless --disable-gpu --hide-scrollbars --force-device-scale-factor=1 \
        --window-size="$3,$4" --screenshot="$(winpath "$2")" "$(fileurl "$1")" >/dev/null 2>&1
}

mkdir -p "$meta/en-US/images"
page="$(mktemp -d)/icon.html"
printf '<html><body style="margin:0;overflow:hidden">%s</body></html>' "$(cat "$icon")" > "$page"
shoot "$page" "$meta/en-US/images/icon.png" 512 512

# Feature graphic per language: fonts inlined as base64, the icon's glyph, the app's kana and a tagline per locale.
set -- $kana
echo "$taglines" | while IFS='|' read -r locale tagline; do
    page="$(mktemp -d)/feature.html"
    mkdir -p "$meta/$locale/images"
    LANG_CODE="${locale%%-*}" TAGLINE="$tagline" TITLE="$title" K1="$1" K2="$2" K3="$3" K4="$4" ICON="$icon" \
    KLEE="$(base64 -w0 shared/src/main/res/font/klee_one_regular.ttf)" \
    SERIF="$(base64 -w0 shared/src/main/res/font/noto_serif_jp_regular.ttf)" \
    SERIF_SB="$(base64 -w0 shared/src/main/res/font/noto_serif_jp_semibold.ttf)" \
    perl -CSD -MEncode -0pe '
        BEGIN { local $/; open my $f, "<:encoding(UTF-8)", $ENV{ICON} or die; my $svg = <$f>;
                ($main::glyph) = $svg =~ m{(  <g fill="none" stroke="#1E1D24".*?  </g>)}s or die "no glyph in $ENV{ICON}"; }
        sub v { decode_utf8($ENV{$_[0]}) }
        s/__GLYPH__/$main::glyph/; s/__LANG__/v("LANG_CODE")/e; s/__TITLE__/v("TITLE")/e; s/__TAGLINE__/v("TAGLINE")/e;
        s/__K(\d)__/v("K$1")/ge; s/__KLEE__/$ENV{KLEE}/; s/__SERIF__/$ENV{SERIF}/; s/__SERIF_SB__/$ENV{SERIF_SB}/;
    ' tools/store/feature.html > "$page"
    shoot "$page" "$meta/$locale/images/featureGraphic.png" 1024 500
done
echo "rendered $meta"

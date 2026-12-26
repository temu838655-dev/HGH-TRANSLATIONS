#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/../.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
for i in {0..6}; do
  sed "s/rotate(-12 146/rotate($((i*4-12)) 146/g" tools/welcome/dora.svg > "$tmp/wave.svg"
  ios=app/ios/Sources/Brand.xcassets/wave$i.imageset
  mkdir -p "$ios"
  echo '{"images":[{"idiom":"universal","scale":"3x","filename":"icon.png"}],"info":{"author":"xcode","version":1}}' > "$ios/Contents.json"
  inkscape "$tmp/wave.svg" -w 480 -o "$tmp/out.png"
  cp "$tmp/out.png" "$ios/icon.png"
  cp "$tmp/out.png" "app/android/src/main/res/drawable-nodpi/wave$i.png"
done

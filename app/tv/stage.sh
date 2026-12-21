#!/bin/sh
set -eu
cd "$(dirname "$0")"
for platform in tizen webos android; do
    dest="build/$platform"
    mkdir -p "$dest"
    cp web/* node_modules/qrcode-generator/qrcode.js "$dest/"
    if [ "$platform" != android ]; then cp "$platform"/* "$dest/"; fi
    if [ "$platform" = tizen ]; then
        sed 's|</body>|<script src="hdmi.js"></script></body>|' web/index.html > "$dest/index.html"
    fi
done

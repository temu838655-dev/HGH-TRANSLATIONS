#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
bash xbox/build.sh
mkdir -p mobile-assets
cp xbox/build/xbox.html mobile-assets/
cp tv-web/index.html mobile-assets/tv-pair.html

#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
mkdir -p mobile-assets
cp tv-web/index.html mobile-assets/tv-pair.html

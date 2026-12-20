#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
mkdir -p build
cd build
rev=a6511a645736f4988f77323284c6f0f36bf93aef
if [ ! -d upstream/.git ]; then
  git init -q upstream
  git -C upstream fetch --depth=1 https://github.com/unknownskl/xbox-xcloud-player.git "$rev"
  git -C upstream checkout -q --detach FETCH_HEAD
fi
test "$(git -C upstream rev-parse HEAD)" = "$rev"
npm install --no-audit --no-fund --ignore-scripts --no-save esbuild@0.25.12 uuid@11.1.0 ip-address@10.0.1
cp ../player.js ../session.mjs ../xhome.mjs .
./node_modules/.bin/esbuild player.js --bundle --platform=browser --target=es2020 --outfile=xbox.js --drop:console
cp ../index.html .
cp ../NOTICE.txt .

node ../bundle.mjs

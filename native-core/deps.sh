#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
root="$PWD/vendor"
mkdir -p "$root"
cd "$root"
fetch_repo() {
  local path="$1" url="$2" rev="$3"
  if [ ! -d "$path/.git" ]; then
    git init -q "$path"
    git -C "$path" fetch --depth 1 "$url" "$rev"
    git -C "$path" checkout -q --detach FETCH_HEAD
  fi
  test "$(git -C "$path" rev-parse HEAD)" = "$rev"
}
fetch_repo ios https://github.com/inficity/chiaki-ios.git 0208bffb60394d2ee1a3ea30c695574e30b4b9d1
core="$root/ios/third_party/chiaki-ng"
fetch_repo "$core" https://github.com/chiaki-ng/chiaki-ng.git 0c4a45df0cae2af2ba2daef84e881850b07038a3
git -C "$core" submodule update --init --depth 1 third-party/nanopb third-party/jerasure third-party/gf-complete
if [ "$1" = ios ]; then
  cd ios
  sed -i '' 's/^PLATFORMS=.*/PLATFORMS=(iphoneos iphonesimulator)/' scripts/platforms.sh
  bash scripts/build-deps.sh
  bash scripts/build-chiaki.sh
  exit
fi
export ANDROID_NDK_ROOT="${ANDROID_NDK_HOME:?}"
export PATH="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/bin:$PATH"
curl -fLsS --retry 3 https://github.com/openssl/openssl/releases/download/openssl-3.5.9/openssl-3.5.9.tar.gz -o ssl.tar.gz
echo "603f5602e2eef00d77fbd429d34dcd5822bb301757a1bc9cdb24c670f1eb859a  ssl.tar.gz" | sha256sum -c -
curl -fLsS --retry 3 https://downloads.xiph.org/releases/opus/opus-1.5.2.tar.gz -o opus.tar.gz
echo "65c1d2f78b9f2fb20082c38cbe47c951ad5839345876e46941612ee87f9a7ce1  opus.tar.gz" | sha256sum -c -
tar xf opus.tar.gz
for abi in arm64-v8a x86_64; do
  target=android-arm64
  if [ "$abi" = x86_64 ]; then target=android-x86_64; fi
  prefix="$root/$abi"
  mkdir -p "$prefix/ssl"
  tar xf ssl.tar.gz -C "$prefix/ssl" --strip-components=1
  (cd "$prefix/ssl"
   ./Configure "$target" -D__ANDROID_API__=26 no-shared no-tests no-apps no-docs no-engine no-dso no-ui-console --prefix="$prefix"
   make -j4 build_generated >/dev/null
   make -j4 libcrypto.a >/dev/null
   mkdir -p "$prefix/lib"
   cp libcrypto.a "$prefix/lib"
   cp -R include "$prefix/"
  )
  flags=(-DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_ROOT/build/cmake/android.toolchain.cmake" -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-26 -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON)
  cmake -S opus-1.5.2 -B "$prefix/opus" "${flags[@]}" -DCMAKE_INSTALL_PREFIX="$prefix" -DOPUS_BUILD_SHARED_LIBRARY=OFF -DOPUS_BUILD_PROGRAMS=OFF -DCMAKE_POLICY_VERSION_MINIMUM=3.5
  cmake --build "$prefix/opus" -j4 --target install >/dev/null
  cmake -S ios/ChiakiCore -B "$prefix/core" "${flags[@]}" -DDEPS_PREFIX="$prefix"
  cmake --build "$prefix/core" -j4
  cp "$prefix/core/libchiaki.a" "$prefix/lib"
  cp -R "$core/lib/include/chiaki" "$prefix/include/"
  cp "$prefix/core/include/chiaki/config.h" "$prefix/include/chiaki/"
done

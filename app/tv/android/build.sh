#!/bin/bash
# Standalone lab builds. Supply a private, local debug keystore.
set -eu
cd "$(dirname "$0")/.."
: "${BT:?Android build-tools directory}" "${JAR:?android.jar}" "${LIB:?Java-WebSocket and slf4j-api directory}" "${KEYSTORE:?debug keystore}"
sh stage.sh
for target in ${TARGETS:-Receiver Phone}; do
    out=$(mktemp -d "$PWD/build/$target.XXXXXX")
    deps=()
    assets=()
    if [ "$target" = Receiver ]; then
        manifest=android/src/main/AndroidManifest.xml
        assets=(-A build/android)
        sources=(android/src/main/java/vn/hgh/tv/Receiver.java)
    else
        manifest=android/lab.xml
        sources=(../android/src/debug/java/vn/hgh/*.java)
        deps=("$LIB/Java-WebSocket-1.5.7.jar" "$LIB/slf4j-api-2.0.16.jar")
    fi
    cp "$manifest" "$out/AndroidManifest.xml"
    "$BT/aapt2" link -I "$JAR" --manifest "$out/AndroidManifest.xml" "${assets[@]}" -o "$out/base.apk"
    java com.sun.tools.javac.Main -source 8 -target 8 -classpath "$JAR:$(IFS=:; echo "${deps[*]}")" -d "$out" "${sources[@]}"
    "$BT/d8" --min-api 26 --lib "$JAR" --output "$out" $(find "$out" -name '*.class') "${deps[@]}"
    (cd "$out"; zip -q base.apk classes.dex)
    "$BT/zipalign" -f 4 "$out/base.apk" "$out/aligned.apk"
    pass=pass:android
    if [ -n "${PASSFILE:-}" ]; then pass="file:$PASSFILE"; fi
    "$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass "$pass" --out "build/HGH-$target.apk" "$out/aligned.apk"
    "$BT/apksigner" verify "build/HGH-$target.apk"
done

#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Define ANDROID_HOME}" "${JAVA_HOME:?Define JAVA_HOME}"
BT="${BUILD_TOOLS_DIR:-$ANDROID_HOME/build-tools/36.0.0}"
PLATFORM="${ANDROID_JAR:-$ANDROID_HOME/platforms/android-35/android.jar}"
export PATH="$JAVA_HOME/bin:$PATH"
mkdir -p build/gen build/classes build/dex
"$BT/aapt2" compile --dir app/src/main/res -o build/res.zip
sed 's/<manifest /<manifest package="com.retroxml.manager.generic" /' app/src/main/AndroidManifest.xml >build/AndroidManifest.xml
"$BT/aapt2" link --min-sdk-version 26 --target-sdk-version 35 --version-code 12 --version-name 1.11 --custom-package com.retroxml.manager -I "$PLATFORM" --manifest build/AndroidManifest.xml --java build/gen -A app/src/main/assets -o build/unsigned.apk --auto-add-overlay -R build/res.zip
find app/src/main/java build/gen -name '*.java' -print > build/sources.txt
javac -encoding UTF-8 --release 8 -classpath "$PLATFORM" -d build/classes @build/sources.txt
jar cf build/classes.jar -C build/classes .
"$BT/d8" --min-api 26 --lib "$PLATFORM" --output build/dex build/classes.jar
(cd build/dex; zip -q -j ../unsigned.apk classes*.dex)
"$BT/zipalign" -P 16 -f 4 build/unsigned.apk build/aligned.apk
if [[ -n "${RETRO_KEYSTORE:-}" ]]; then
 : "${RETRO_ALIAS:?Define RETRO_ALIAS}" "${RETRO_STOREPASS:?Define RETRO_STOREPASS}" "${RETRO_KEYPASS:?Define RETRO_KEYPASS}"
 "$BT/apksigner" sign --ks "$RETRO_KEYSTORE" --ks-key-alias "$RETRO_ALIAS" --ks-pass env:RETRO_STOREPASS --key-pass env:RETRO_KEYPASS --out build/RetroXML-Generico-1.11.apk build/aligned.apk
 "$BT/apksigner" verify --verbose --print-certs build/RetroXML-Generico-1.11.apk
fi

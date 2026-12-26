#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
for d in "$HOME"/jdk/*/bin; do [ -x "$d/javac" ] && PATH="$d:$PATH"; done
SDK="$HOME/Android/sdk"
BT="$SDK/build-tools/35.0.0"
JAR="$SDK/platforms/android-34/android.jar"
VERSION_CODE="${VERSION_CODE:-1}"
VERSION_NAME="${VERSION_NAME:-1.0}"
rm -rf build
mkdir -p build/compiled build/classes build/dex

"$BT/aapt2" compile --dir app/src/main/res -o build/compiled/res.zip
"$BT/aapt2" link -o build/unsigned.apk -I "$JAR" \
  --manifest app/src/main/AndroidManifest.xml \
  -A app/src/main/assets \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  --min-sdk-version 26 --target-sdk-version 34 \
  build/compiled/res.zip

javac -encoding UTF-8 -source 17 -target 17 -cp "$JAR" -d build/classes \
  app/src/main/java/com/fabricio/radar/*.java
"$BT/d8" --lib "$JAR" --min-api 26 --output build/dex build/classes/com/fabricio/radar/*.class

cd build/dex
zip -q ../unsigned.apk classes.dex
cd ../..
"$BT/zipalign" -f 4 build/unsigned.apk build/aligned.apk

if [ ! -f radar-release.keystore ]; then
  keytool -genkeypair -keystore radar-release.keystore -alias radar \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "${KEYSTORE_PASS:-troque-esta-senha}" -keypass "${KEYSTORE_PASS:-troque-esta-senha}" \
    -dname "CN=Radar das Ofertas, O=Fabricio, C=BR"
fi
"$BT/apksigner" sign --ks radar-release.keystore --ks-pass pass:${KEYSTORE_PASS:-troque-esta-senha} \
  --key-pass pass:${KEYSTORE_PASS:-troque-esta-senha} --out radar-ofertas.apk build/aligned.apk
"$BT/apksigner" verify --verbose radar-ofertas.apk
"$BT/aapt2" dump badging radar-ofertas.apk > build/badging.txt
head -5 build/badging.txt
ls -la radar-ofertas.apk

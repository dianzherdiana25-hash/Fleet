#!/bin/sh
# Fleet build: plain javac + d8 + aapt. No Gradle required.
set -e
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:?set JAVA_HOME to a JDK 17}"
SDK="${ANDROID_SDK_ROOT:-$HOME/android-sdk}"
BT="$SDK/build-tools/34.0.0"
AJAR="$SDK/platforms/android-34/android.jar"
export PATH="$JAVA_HOME/bin:$PATH"
KS="${KEYSTORE:-$HOME/.fleet-release.keystore}"
if [ ! -f "$KS" ]; then
  echo "Generating a signing key at $KS (set KEYSTORE to use your own)"
  keytool -genkeypair -v -keystore "$KS" -alias fleet -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass android -keypass android -dname "CN=Fleet"
fi
rm -rf build && mkdir -p build/classes build/dex
javac -encoding UTF-8 -source 8 -target 8 -cp "$AJAR" -d build/classes $(find src -name "*.java")
"$BT/d8" --release --lib "$AJAR" --output build/dex $(find build/classes -name "*.class")
"$BT/aapt" package -f -M AndroidManifest.xml -S res -A assets -I "$AJAR" -F build/app-unsigned.apk
( cd build/dex && zip -q ../app-unsigned.apk classes.dex )
"$BT/zipalign" -f 4 build/app-unsigned.apk build/app-aligned.apk
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android --out Fleet.apk build/app-aligned.apk
"$BT/apksigner" verify Fleet.apk
echo "Built Fleet.apk"

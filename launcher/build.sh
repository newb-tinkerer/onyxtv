#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
SDK_DIR="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
BUILD_TOOLS="$SDK_DIR/build-tools/36.1.0"
PLATFORM_JAR="$SDK_DIR/platforms/android-36/android.jar"

BUILD_DIR="$SCRIPT_DIR/build"
CLASSES_DIR="$BUILD_DIR/classes"
RES_COMPILED="$BUILD_DIR/res.zip"
KEYSTORE="$SCRIPT_DIR/debug.keystore"

rm -rf "$BUILD_DIR"
mkdir -p "$CLASSES_DIR"

echo "1. Compiling resources with aapt2..."
"$BUILD_TOOLS/aapt2" compile --dir "$SCRIPT_DIR/res" -o "$RES_COMPILED"

echo "2. Linking manifest and resources with aapt2..."
"$BUILD_TOOLS/aapt2" link \
  -o "$BUILD_DIR/unsigned.apk" \
  -I "$PLATFORM_JAR" \
  --manifest "$SCRIPT_DIR/AndroidManifest.xml" \
  --min-sdk-version 29 \
  --target-sdk-version 34 \
  --auto-add-overlay \
  "$RES_COMPILED"

echo "3. Compiling Java sources..."
javac --release 11 \
  -classpath "$PLATFORM_JAR" \
  -d "$CLASSES_DIR" \
  "$SCRIPT_DIR/src/com/tvos/launcher/"*.java

echo "4. Dexing with d8..."
"$BUILD_TOOLS/d8" \
  --min-api 29 \
  --lib "$PLATFORM_JAR" \
  --output "$BUILD_DIR" \
  "$CLASSES_DIR/com/tvos/launcher/"*.class

echo "5. Packaging classes.dex into APK..."
(cd "$BUILD_DIR" && zip -q -u unsigned.apk classes.dex)

echo "6. Aligning APK..."
"$BUILD_TOOLS/zipalign" -f -p 4 "$BUILD_DIR/unsigned.apk" "$BUILD_DIR/aligned.apk"

echo "7. Signing APK..."
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -noprompt \
    -keystore "$KEYSTORE" \
    -storepass android -keypass android \
    -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=OnyxTV,OU=TV,O=NewbTinkerer,L=Local,S=Local,C=US" >/dev/null 2>&1
fi

"$BUILD_TOOLS/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-pass pass:android \
  --key-pass pass:android \
  --out "$BUILD_DIR/onyxtv-launcher.apk" \
  "$BUILD_DIR/aligned.apk"

ls -lh "$BUILD_DIR/onyxtv-launcher.apk"
echo "Build succeeded: $BUILD_DIR/onyxtv-launcher.apk"

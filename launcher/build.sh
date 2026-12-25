#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
if [ ! -d "$SDK_DIR" ] && [ -d "$HOME/Android/Sdk" ]; then
  SDK_DIR="$HOME/Android/Sdk"
fi

BUILD_TOOLS="$(ls -d "$SDK_DIR"/build-tools/* 2>/dev/null | sort -V | tail -n 1 || true)"
PLATFORM_DIR="$(ls -d "$SDK_DIR"/platforms/android-* 2>/dev/null | sort -V | tail -n 1 || true)"
PLATFORM_JAR="$PLATFORM_DIR/android.jar"

if [ -z "$BUILD_TOOLS" ] || [ ! -x "$BUILD_TOOLS/aapt2" ]; then
  echo "ERROR: Android SDK build-tools not found under $SDK_DIR/build-tools" >&2
  exit 1
fi
if [ -z "$PLATFORM_DIR" ] || [ ! -f "$PLATFORM_JAR" ]; then
  echo "ERROR: Android SDK platform android.jar not found under $SDK_DIR/platforms" >&2
  exit 1
fi

BUILD_DIR="$SCRIPT_DIR/build"
CLASSES_DIR="$BUILD_DIR/classes"
RES_COMPILED="$BUILD_DIR/res.zip"
KEYSTORE="$SCRIPT_DIR/debug.keystore"
VERSION_NAME="$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' "$SCRIPT_DIR/AndroidManifest.xml" | head -n 1)"
APK_NAME="onyxtv-v${VERSION_NAME:-dev}.apk"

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
  --release \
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
  --out "$BUILD_DIR/$APK_NAME" \
  "$BUILD_DIR/aligned.apk"

cp "$BUILD_DIR/$APK_NAME" "$BUILD_DIR/onyxtv-latest.apk"

ls -lh "$BUILD_DIR/$APK_NAME" "$BUILD_DIR/onyxtv-latest.apk"
echo "Build succeeded: $BUILD_DIR/$APK_NAME (and $BUILD_DIR/onyxtv-latest.apk)"

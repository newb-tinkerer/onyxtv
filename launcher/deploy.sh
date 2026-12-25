#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
VERSION_NAME="$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' "$SCRIPT_DIR/AndroidManifest.xml" | head -n 1)"
APK_PATH="$SCRIPT_DIR/build/onyxtv-v${VERSION_NAME:-dev}.apk"
PKG="com.tvos.launcher"
SERIAL="${1:-}"

run_adb() {
  if [ -n "$SERIAL" ]; then
    adb -s "$SERIAL" "$@"
  else
    adb "$@"
  fi
}

echo "==> Building OnyxTV APK..."
bash "$SCRIPT_DIR/build.sh"

echo "==> Installing APK to TV..."
run_adb install -r "$APK_PATH"

echo "==> AOT-compiling OnyxTV to native code..."
run_adb shell cmd package compile -m speed -f "$PKG" || true

echo "==> Granting permissions (BLUETOOTH_CONNECT, LOCATION, WRITE_SECURE_SETTINGS, OTA install)..."
run_adb shell pm grant "$PKG" android.permission.BLUETOOTH_CONNECT
run_adb shell pm grant "$PKG" android.permission.ACCESS_FINE_LOCATION || true
run_adb shell pm grant "$PKG" android.permission.ACCESS_COARSE_LOCATION || true
run_adb shell pm grant "$PKG" android.permission.WRITE_SECURE_SETTINGS || true
run_adb shell appops set "$PKG" REQUEST_INSTALL_PACKAGES allow || true

echo "==> Configuring default Home & Assistant shortcut..."
run_adb shell cmd package set-home-activity "$PKG/.MainActivity" || true
run_adb shell settings put secure assistant "$PKG/.AssistTriggerActivity"
run_adb shell cmd role add-role-holder android.app.role.ASSISTANT "$PKG"

echo "==> Ensuring RemoteButtonService accessibility service is enabled..."
CURRENT_ACC="$(run_adb shell settings get secure enabled_accessibility_services | tr -d '\r')"
SVC="$PKG/.RemoteButtonService"
if [ -z "$CURRENT_ACC" ] || [ "$CURRENT_ACC" = "null" ]; then
  run_adb shell settings put secure enabled_accessibility_services "$SVC"
elif [[ "$CURRENT_ACC" != *"$SVC"* ]]; then
  run_adb shell settings put secure enabled_accessibility_services "$CURRENT_ACC:$SVC"
fi
run_adb shell settings put secure accessibility_enabled 1

echo "==> Launching OnyxTV..."
run_adb shell am start -n "$PKG/.MainActivity" >/dev/null
echo "Done! OnyxTV deployed and configured."

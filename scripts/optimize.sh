#!/usr/bin/env bash
set -euo pipefail

# OnyxTV — Boot-Safe Android TV / Google TV OS Optimizer
# - Uses only reversible `pm disable-user --user 0` (never destructive uninstalls)
# - Skips all Android 14 system_server-bound providers, APEX/Mainline modules,
#   Bluetooth, TV Settings, Remote Services, and Google Cast receiver
# - Refuses to disable stock launchers unless OnyxTV is already installed
#
# Usage:
#   ./scripts/optimize.sh                 # uses default connected adb device
#   ./scripts/optimize.sh 192.168.1.50:5555

SERIAL="${1:-}"
PKG="com.tvos.launcher"

run_adb() {
  if [ -n "$SERIAL" ]; then
    adb -s "$SERIAL" "$@"
  else
    adb "$@"
  fi
}

echo "==> Verifying ADB connection..."
run_adb get-state >/dev/null

echo "==> Safety check: ensuring OnyxTV ($PKG) is installed before disabling stock launcher..."
if ! run_adb shell pm path "$PKG" 2>/dev/null | grep -q "package:"; then
  echo "ERROR: OnyxTV ($PKG) is not installed on this device."
  echo "Run ./launcher/deploy.sh first so you always have a working Home launcher."
  exit 1
fi

echo "==> Disabling boot-safe bloatware & telemetry (100% reversible via rollback.sh)..."
PACKAGES_TO_DISABLE=(
  # Stock Google TV / Android TV launchers (safe: OnyxTV verified installed above)
  "com.google.android.apps.tv.launcherx"
  "com.google.android.tvlauncher"
  "com.google.android.tungsten.setupwraith"

  # Heavy background assistant & ambient screensavers
  "com.google.android.katniss"
  "com.google.android.apps.tv.dreamx"
  "com.google.android.backdrop"
  "com.android.dreams.basic"

  # Standalone telemetry, feedback & unused services (never system-critical)
  "com.google.android.syncadapters.calendar"
  "com.google.android.play.games"
  "com.google.android.tts"
  "com.google.android.marvin.talkback"
  "com.android.printspooler"
  "com.google.android.feedback"
  "com.android.tv.feedbackconsent"
  "com.google.android.tv.remotecontrol.logging"
  "com.google.android.partnersetup"
  "com.google.android.onetimeinitializer"
  "com.google.android.apps.education.cast2class"
)

for pkg in "${PACKAGES_TO_DISABLE[@]}"; do
  printf "  Disabling %-46s " "$pkg"
  (run_adb shell pm disable-user --user 0 "$pkg" 2>&1 || true) | tr '\r\n' ' '
  echo ""
done

echo "==> Tuning persistent OS memory, animation & screensaver settings..."
run_adb shell settings put global cached_apps_freezer enabled
run_adb shell settings put global activity_manager_constants max_cached_processes=4
run_adb shell settings put global window_animation_scale 0.25
run_adb shell settings put global transition_animation_scale 0.25
run_adb shell settings put global animator_duration_scale 0.5
run_adb shell settings put secure screensaver_enabled 0

echo "==> Setting OnyxTV as default Home, Assistant shortcut & enabling RemoteButtonService..."
run_adb shell cmd package set-home-activity "$PKG/.MainActivity"
run_adb shell settings put secure assistant "$PKG/.AssistTriggerActivity"
run_adb shell cmd role add-role-holder android.app.role.ASSISTANT "$PKG" || true
run_adb shell settings put secure enabled_accessibility_services "$PKG/.RemoteButtonService"
run_adb shell settings put secure accessibility_enabled 1

echo "==> AOT-compiling OnyxTV to native code for instant launch..."
run_adb shell cmd package compile -m speed -f "$PKG" || true

echo "==> Trimming system caches..."
run_adb shell pm trim-caches 1000M || true

echo "Done! OS optimizations applied safely. Run ./scripts/rollback.sh anytime to revert."

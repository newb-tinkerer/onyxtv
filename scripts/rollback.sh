#!/usr/bin/env bash
set -euo pipefail

# OnyxTV — Full One-Command Rollback Script
# Re-enables all stock packages and restores default Android TV OS settings.
#
# Usage:
#   ./scripts/rollback.sh                 # uses default connected adb device
#   ./scripts/rollback.sh 192.168.1.50:5555

SERIAL="${1:-}"

run_adb() {
  if [ -n "$SERIAL" ]; then
    adb -s "$SERIAL" "$@"
  else
    adb "$@"
  fi
}

echo "==> Verifying ADB connection..."
run_adb get-state >/dev/null

echo "==> Re-enabling stock packages..."
PACKAGES_TO_RESTORE=(
  "com.google.android.apps.tv.launcherx"
  "com.google.android.tvrecommendations"
  "com.google.android.tvlauncher"
  "com.google.android.tungsten.setupwraith"
  "com.google.android.katniss"
  "com.google.android.apps.tv.dreamx"
  "com.google.android.backdrop"
  "com.android.dreams.basic"
  "com.google.android.apps.mediashell"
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

for pkg in "${PACKAGES_TO_RESTORE[@]}"; do
  printf "  Enabling %-46s " "$pkg"
  (run_adb shell pm enable "$pkg" 2>&1 || true) | tr '\r\n' ' '
  echo ""
done

echo "==> Restoring baseline Android TV OS settings..."
run_adb shell settings delete global cached_apps_freezer || true
run_adb shell settings delete global activity_manager_constants || true
run_adb shell settings delete secure assistant || true
run_adb shell settings delete secure enabled_accessibility_services || true
run_adb shell settings put secure accessibility_enabled 0
run_adb shell settings put global window_animation_scale 0.5
run_adb shell settings put global transition_animation_scale 0.5
run_adb shell settings put global animator_duration_scale 0.5
run_adb shell settings put secure screensaver_enabled 1

echo "==> Restoring stock Google TV Home launcher..."
run_adb shell cmd package set-home-activity com.google.android.apps.tv.launcherx/.home.HomeActivity 2>/dev/null || true

echo "Done! Stock Android TV / Google TV settings restored."

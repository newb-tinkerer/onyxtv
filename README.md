<div align="center">

# OnyxTV

A ~88 KB minimalist Android TV / Google TV launcher and a set of safe ADB debloat scripts.

No ads, no recommendations, no Gradle, no third-party libraries, no root.

[![APK Size](https://img.shields.io/badge/APK-~88_KB-111319?style=flat-square&logo=android&logoColor=white)](launcher/build.sh)
[![Android TV](https://img.shields.io/badge/Android_TV-10--14-111319?style=flat-square)](launcher/AndroidManifest.xml)
[![License: MIT](https://img.shields.io/badge/License-MIT-111319?style=flat-square)](LICENSE)

<br/>

<img src="docs/screenshots/home.png" alt="OnyxTV Home Screen" width="100%" />

</div>

---

## Why I built this

My Chromecast with Google TV (HD) only has ~1.4 GB of usable RAM and 4.4 GB of storage. The stock Google TV home screen constantly reloads ads and recommendations in the background, making the whole box feel sluggish.

I wanted a dead-simple dark launcher that stays out of the way, shows basic system stats at a glance, and lets me kill background apps with one button press. Everything here is plain Java built directly with `aapt2`, `javac`, and `d8`, so the whole APK comes out to around **88 KB**.

---

## What's included

### System stats & top-bar controls

<div align="center">
  <img src="docs/screenshots/telemetry-hud.png" alt="Telemetry HUD" width="80%" />
</div>

<br/>

- **CPU:** Calculated from `/sys/devices/system/cpu/cpu*/cpuidle/state*/time` deltas across all cores (works on Android 14 without root, since `/proc/stat` is blocked by SELinux).
- **RAM & Disk:** Live used/total readouts with thin usage bars.
- **Bluetooth (`ᛒ 1`):** Shows how many Bluetooth devices are currently connected. Clicking it opens a dropdown with paired devices, live status, and a shortcut to **Remotes & Accessories**.
- **Wi-Fi:** Shows connection state (slashed when offline). Clicking it opens a dropdown with the network name, IP address, signal strength, link speed, and a shortcut to **Network Settings**.
- **OnyxTV Settings (sliders icon):** Opens a floating dropdown with **Clock Format** (`Auto` / `24h` / `12h`), **Remote Shortcuts** (remap any hardware remote button on any Android TV remote), **Hidden Apps** (restore hidden tiles), **Refresh Performance (`↻`)**, and **Software Update** (checks GitHub Releases in the background, highlights with a blue dot & ring when a new version is ready, and installs over-the-air via Android's `PackageInstaller`).
- **Auto Localization:** Automatically matches Android TV's system language (`English`, `Română`, `Deutsch`, `Español`, `Français`, `Italiano`, defaulting to English for unsupported locales), including localized Force Stop automation.

---

### One-button refresh & Force Stop (`↻` or Remote Assistant button)

<div align="center">
  <img src="docs/screenshots/refresh-demo.gif" alt="Refresh Performance Demo" width="100%" />
  <sub><em>Pressing ↻ (or the black Google Assistant button on the Chromecast remote) clears background memory and force-stops running apps behind a dark overlay, then drops you back on the home screen.</em></sub>
</div>

On unrooted Android TV 14, third-party apps can't call `forceStopPackage()` directly. Instead, `RemoteButtonService` (an AccessibilityService running in the same process) opens each active app's App Info screen and taps **Force stop → OK** behind a fullscreen overlay so you don't have to watch Android Settings flash by.

---

### Over-the-air updates (`↓`)

<div align="center">
  <img src="docs/screenshots/ota-update.png" alt="Software Update Dropdown" width="100%" />
  <sub><em>Clicking ↓ opens a dropdown with the installed and available versions, scrollable release notes, and an inline download bar.</em></sub>
</div>

`OtaUpdater` checks the GitHub Releases API in the background. When a newer release is out, the top-bar icon lights up with a blue dot and ring. Clicking **Update Now** streams the APK straight into Android's `PackageInstaller` for a one-click update without needing ADB.

---

### App dock & scrollable carousel

<div align="center">
  <img src="docs/screenshots/dock-navigation.gif" alt="App Dock Navigation" width="100%" />
  <sub><em>Up to 5 apps sit in a stationary grid aligned with the page margins. A small white dot under an app name means it's currently active in memory.</em></sub>
</div>

<br/>

<div align="center">
  <img src="docs/screenshots/app-carousel.gif" alt="Scrollable Carousel" width="100%" />
  <sub><em>Once 6 or more apps are installed, the dock switches to a horizontal scrolling row.</em></sub>
</div>

---

### Top-bar focus states

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/screenshots/top-controls.png" alt="Refresh Performance Focus" width="100%" /><br/>
      <sub><b>Refresh Performance</b></sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/screenshots/refresh-overlay.png" alt="Refresh Overlay" width="100%" /><br/>
      <sub><b>Force-stop overlay</b></sub>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center">
      <img src="docs/screenshots/bluetooth-focus.png" alt="Bluetooth Focus" width="100%" /><br/>
      <sub><b>Remotes &amp; Accessories</b></sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/screenshots/wifi-focus.png" alt="Wi-Fi Focus" width="100%" /><br/>
      <sub><b>Network &amp; Internet</b></sub>
    </td>
  </tr>
</table>

---

## Setup

### Requirements
- Android SDK (`build-tools`, `platforms`, `adb` in `PATH`) and JDK 11+
- USB or Wireless ADB debugging enabled on your TV
- Connected via `adb connect <TV_IP>:<PORT>`

### 1. Build & install the launcher

```bash
./launcher/deploy.sh
```

If you have multiple ADB devices connected, pass the serial:

```bash
./launcher/deploy.sh 192.168.1.50:5555
```

This builds `launcher/build/onyxtv-launcher.apk`, installs and AOT-compiles it, grants `BLUETOOTH_CONNECT`, `WRITE_SECURE_SETTINGS`, and OTA install permissions, sets OnyxTV as the default Home & Assistant target, and enables `RemoteButtonService`.

### 2. Optional: OS debloat script

```bash
./scripts/optimize.sh
```

To undo everything and go back to stock:

```bash
./scripts/rollback.sh
```

---

## About `optimize.sh` (safety notes)

I kept the OS script strictly to changes that won't soft-brick an Android TV 14 device:

- Checks that OnyxTV is actually installed before touching the stock launcher.
- Uses `pm disable-user --user 0` instead of uninstalling packages, so `rollback.sh` can re-enable everything cleanly.
- Leaves Play Services, TV Settings, Bluetooth, remote services, Android 14 system providers, and Google Cast (`mediashell`) alone.
- Turns on `cached_apps_freezer`, sets `max_cached_processes=4`, speeds up window/transition animations (`0.25x` / `0.5x`), disables the ambient screensaver, AOT-compiles OnyxTV, and trims caches.

---

## Remote shortcuts (Chromecast Voice Remote)

| Button | What it does |
| :--- | :--- |
| **Google Assistant (black button)** | Runs Refresh Performance (Force Stop + RAM clean) from any app |
| **Any app / custom remote button** | Configurable in **OnyxTV Settings → Remote Shortcuts** *(defaults: YouTube & Netflix → Jellyfin on Chromecast)* |
| **Long-press any app card** | Opens Onyx menu: *Open App*, *Rearrange Apps* (iOS-style wiggle + D-pad lock), *Force Stop*, *Hide App*, *App Info* |

---

## Repo layout

```text
onyxtv/
├── docs/screenshots/                 # Screenshots and GIFs
├── launcher/
│   ├── AndroidManifest.xml
│   ├── build.sh                      # Raw aapt2 + javac + d8 + apksigner build
│   ├── deploy.sh                     # Build, install, permissions & role setup
│   ├── res/xml/remote_button_service.xml
│   └── src/com/tvos/launcher/
│       ├── MainActivity.java         # Home screen, telemetry HUD, dock, rearrange mode & dropdowns
│       ├── AppCardView.java          # App cards, glass surfaces, wiggle & running dots
│       ├── AppGlyphs.java            # Built-in crisp vector logos for popular TV apps
│       ├── AmbientBackdropView.java  # Dithered dark background
│       ├── TopBarIcons.java          # Vector top-bar icons & telemetry bars
│       ├── OnyxPrefs.java            # SharedPreferences for clock, order, hidden apps & remote map
│       ├── OnyxStrings.java          # Multi-language localization table
│       ├── RemoteButtonService.java  # Generic key remapper, key capture & force-stop overlay
│       ├── OtaUpdater.java           # GitHub Releases OTA checker & PackageInstaller
│       └── AssistTriggerActivity.java# Handles android.intent.action.ASSIST
├── scripts/
│   ├── optimize.sh                   # Reversible OS-level debloat & tuning
│   └── rollback.sh                   # Restores stock packages & settings
├── LICENSE
└── README.md
```

---

## License

[MIT](LICENSE) — Newb Tinkerer

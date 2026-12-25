<div align="center">

# OnyxTV

A ~120 KB minimalist Android TV / Google TV launcher and a set of safe ADB debloat scripts.

No ads, no recommendations, no background polling, no Gradle, no third-party libraries, no root.

[![Release](https://img.shields.io/badge/Release-v1.0.4-111319?style=flat-square)](https://github.com/newb-tinkerer/onyxtv/releases)
[![Downloader Code](https://img.shields.io/badge/Downloader_Code-4457989-111319?style=flat-square)](#option-1-install-directly-on-your-tv-no-pc-or-adb-required)
[![APK Size](https://img.shields.io/badge/APK-~120_KB-111319?style=flat-square&logo=android&logoColor=white)](launcher/build.sh)
[![Android TV](https://img.shields.io/badge/Android_TV-10--14-111319?style=flat-square)](launcher/AndroidManifest.xml)
[![License: MIT](https://img.shields.io/badge/License-MIT-111319?style=flat-square)](LICENSE)

<br/>

<img src="docs/screenshots/home.png" alt="OnyxTV Home Screen" width="100%" />

</div>

---

## Why I built this

My Chromecast with Google TV (HD) only has ~1.4 GB of usable RAM and 4.4 GB of storage. The stock Google TV home screen constantly reloads ads and recommendations in the background, making the whole box feel sluggish.

I wanted a dead-simple dark launcher that stays out of the way, stays completely silent at idle, shows RAM and storage at a glance, and lets me force-stop background apps with one button press. Everything here is plain Java built directly with `aapt2`, `javac`, and `d8 --release`, so the whole APK comes out to around **120 KB** and runs on **under 1 MB of Java heap** with **zero idle wakeups**.

There is no catch, no tracking, and no data collection of any kind. The only network request OnyxTV ever makes is checking GitHub Releases for updates. Everything is open source, safe to try, and completely reversible. It is just a free launcher built to help older or low-RAM TV devices feel fast again.

**Transparency note:** OnyxTV is vibe-coded, built iteratively with AI assistance and tested directly on my own Chromecast with Google TV. All of the source code is plain Java with zero third-party dependencies, so it is straightforward to read and audit yourself.

---

## Features & Demos

### 1. Event-driven status bar & quick controls

<div align="center">
  <img src="docs/screenshots/telemetry-hud.png" alt="Top-Bar Telemetry & Quick Controls" width="76%" />
</div>

<br/>

- **RAM & Disk (`0.7/1.4G | 1.4/4.4G`):** Fixed-width tabular numerals (`tnum`) with thin color-coded usage bars. Refreshes strictly on events (resume, screen-on, package changes, and Refresh Performance), with no background timers and zero idle redraws.
- **Clock & Date:** Driven by `ACTION_TIME_TICK` with `24-hour` / `12-hour` toggle.
- **Bluetooth (`ᛒ 1`):** Event-driven via `BroadcastReceiver`. Shows how many Bluetooth devices are currently connected and opens a quick-status dropdown with paired devices, live battery/status, one-click **Disconnect** for connected paired devices (excluding the TV remote), and a shortcut to **Settings → Remotes & Accessories**.
- **Wi-Fi / Ethernet:** Event-driven via `NetworkCallback` with dedicated icons for Wi-Fi, wired Ethernet, and offline state. Opens a dropdown with network name, IP address, signal strength, link speed / band, and a shortcut to **Network Settings**.
- **OnyxTV Settings (sliders icon):** Lazily inflated dropdown with **Clock Format**, **Override Home Button**, **TV Setup**, **Remote Shortcuts**, **Hidden Apps**, **Refresh Performance (`↻`)**, and inline **Software Update** checks.
- **Auto Localization:** Automatically matches Android TV's system language (`English`, `Română`, `Deutsch`, `Español`, `Français`, `Italiano`, defaulting to English), loading only the active locale in memory.

---

### 2. App dock, D-pad navigation & full-bleed carousel

<div align="center">
  <img src="docs/screenshots/dock-navigation.gif" alt="App Dock Navigation Demo" width="100%" />
  <sub><em>Responsive 60fps D-pad navigation with top-bar ↔ dock focus memory, edge-locked rows, and crisp pre-rendered vector logos for 18+ popular TV apps. A subtle white dot under an app name marks apps launched since the last Force Stop.</em></sub>
</div>

<br/>

<div align="center">
  <img src="docs/screenshots/app-carousel.gif" alt="Full-Bleed App Carousel Demo" width="100%" />
  <sub><em>Up to 5 apps sit in a stationary grid aligned with the page margins. With 6 or more apps, the dock switches automatically to a clean full-bleed horizontal carousel scrolling smoothly edge-to-edge.</em></sub>
</div>

---

### 3. Rearrange Mode (wiggle, grab lock & smooth FLIP swaps)

<div align="center">
  <img src="docs/screenshots/rearrange-demo.gif" alt="Rearrange Apps Demo" width="100%" />
  <sub><em>Long-press any app → <b>Rearrange Apps</b> to enter wiggle mode. Press OK to grab a tile (highlighted in blue), move it left or right with smooth neighbor glide animations, press OK to drop, and Back to finish. Order persists immediately.</em></sub>
</div>

---

### 4. One-button Refresh Performance & Force Stop (`↻` or Remote Assistant button)

<div align="center">
  <img src="docs/screenshots/refresh-demo.gif" alt="Refresh Performance Demo" width="100%" />
  <sub><em>Triggering Refresh Performance (via the Assistant button, a remapped shortcut, or OnyxTV Settings) clears background memory and force-stops active apps behind a dark spinner overlay, then fades cleanly back to the home screen with the result summary.</em></sub>
</div>

On unrooted Android TV 14, third-party apps can't call `forceStopPackage()` directly. Instead, `RemoteButtonService` (an `AccessibilityService` scoped strictly to Android TV Settings and stock launchers so it never wakes up during video playback) opens each active app's App Info screen and taps **Force stop → OK** behind a fullscreen dark overlay, and can also override the TV Home button without ADB.

Need a VPN or background utility to stay alive? Long-press its card and toggle **Protect from Refresh** to exclude it from both background kills and Force Stop. Protected apps show a subtle `• Protected` tag in the spotlight subtitle.

---

### 5. OnyxTV Settings, TV Setup, Remote Shortcuts, Hidden Apps & OTA Updates

<div align="center">
  <img src="docs/screenshots/ota-update.png" alt="OnyxTV Settings & OTA Updates" width="100%" />
  <sub><em>Clicking the sliders icon opens OnyxTV Settings over a subtle dim scrim with an active top-bar ring, Clock Format (OK or ◀ ▶), Override Home Button, TV Setup, Remote Shortcuts, Hidden Apps, Refresh Performance, and inline GitHub Releases OTA updates.</em></sub>
</div>

`OtaUpdater` checks the GitHub Releases API in the background using `If-None-Match` ETag caching (and automatically retries once network comes online after boot). When a newer release is out, the settings icon lights up with a blue dot and ring, and clicking **Update Now** streams the APK straight into Android's `PackageInstaller` without needing ADB.

<br/>

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/screenshots/remote-shortcuts.png" alt="Remote Shortcuts Manager" width="100%" /><br/>
      <sub><b>Remote Shortcuts</b>: Remap any hardware button (including Assistant) to any app or Refresh Performance. Use ◀ ▶ / OK to change, hold OK to remove.</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/screenshots/hidden-apps.png" alt="Hidden Apps Manager" width="100%" /><br/>
      <sub><b>Hidden Apps</b>: Hide unwanted apps from the dock and restore them individually or all at once anytime.</sub>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center">
      <img src="docs/screenshots/top-controls.png" alt="Long-Press App Menu" width="100%" /><br/>
      <sub><b>Long-Press App Menu</b>: Open, Rearrange, Force Stop, Protect from Refresh, Hide, Uninstall (coral highlight), and App Info.</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/screenshots/refresh-overlay.png" alt="Force-Stop Overlay" width="100%" /><br/>
      <sub><b>Force-Stop Overlay</b>: Clean dark spinner overlay hiding Android TV Settings automation underneath.</sub>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center">
      <img src="docs/screenshots/bluetooth-focus.png" alt="Bluetooth Dropdown" width="100%" /><br/>
      <sub><b>Bluetooth Dropdown</b>: Paired devices, live connection / battery status, one-click Disconnect for accessories, and shortcut to Remotes & Accessories.</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/screenshots/wifi-focus.png" alt="Network & Internet Dropdown" width="100%" /><br/>
      <sub><b>Network & Internet Dropdown</b>: SSID / Ethernet status, LAN IP address, signal strength, link speed, and Network Settings.</sub>
    </td>
  </tr>
</table>

---

## Setup

### Option 1: Install directly on your TV (No PC or ADB required)

You can install and configure OnyxTV using just your TV remote:

1. Open the **Google Play Store** on your TV and install **Downloader by AFTVnews** (free).
2. Open **Downloader**, enter the code **`4457989`**, and press **Go** *(automatically downloads the [latest release APK](https://github.com/newb-tinkerer/onyxtv/releases/latest/download/onyxtv-latest.apk))*.
3. When prompted, allow **Install unknown apps** for Downloader and tap **Install**.
4. Open **OnyxTV** from your Apps list. The built-in **TV Setup** checklist will pop up automatically on first launch (and is always available under **OnyxTV Settings → TV Setup**):
   - **Remote & Home Service:** Opens TV Accessibility Settings → enable **OnyxTV Remote Service**. This immediately enables **Override Home Button** (so pressing Home opens OnyxTV without ADB), **Refresh Performance** (Force Stop), and **Remote Shortcuts**.
   - **Bluetooth Devices** *(Android 12+)*: Click **Allow** to show paired devices and battery levels in the top bar.
   - **Wi-Fi Network Name:** Click **Allow** to display your Wi-Fi SSID in the Network dropdown.
   - **App Updates (OTA):** Enable **Install unknown apps** for OnyxTV so future releases update directly inside the launcher.

<div align="center">
  <img src="docs/screenshots/tv-setup.png" alt="OnyxTV Built-In TV Setup Checklist" width="100%" />
  <sub><em>In-app <b>TV Setup</b> checklist for enabling Accessibility, Bluetooth, Wi-Fi SSID, and OTA update permissions directly on the TV without a PC.</em></sub>
</div>

*(Want to visit the stock Google TV home screen temporarily? Toggle **OnyxTV Settings → Override Home Button → Off** anytime.)*

---

### Option 2: Build & deploy from a PC via ADB (+ optional OS debloat)

For power users who want to compile from source or apply the extra OS-level debloat (`pm disable-user`, cached apps freezer, and animation scales, which Android restricts to ADB):

#### Requirements
- Android SDK (`build-tools`, `platforms`, `adb` in `PATH`) and JDK 11+
- USB or Wireless ADB debugging enabled on your TV
- Connected via `adb connect <TV_IP>:<PORT>`

#### 1. Build & install the launcher

```bash
./launcher/deploy.sh
```

If you have multiple ADB devices connected, pass the serial:

```bash
./launcher/deploy.sh 192.168.1.50:5555
```

This builds `launcher/build/onyxtv-v<version>.apk` (and `onyxtv-latest.apk`), installs and AOT-compiles it, grants `BLUETOOTH_CONNECT`, location (`ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` for Wi-Fi SSID), `WRITE_SECURE_SETTINGS` (for instant direct Settings slices), and OTA install permissions, sets OnyxTV as the default Home & Assistant target, and enables `RemoteButtonService`.

#### 2. Optional: OS debloat script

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
- Turns on `cached_apps_freezer`, sets `max_cached_processes=4`, tunes window/transition/animator scales to smooth values (`0.75x` / `0.75x` / `1.0x`), disables the ambient screensaver, AOT-compiles OnyxTV, and trims caches.

### Recommended OS animation scales

Very low OS animation scales (such as `0.25x` / `0.5x`) compress 60 Hz transitions down to a few frames and can make Android TV feel choppy or snappy rather than smooth. For fluid OS-wide transitions alongside OnyxTV, the recommended scales (applied automatically by `optimize.sh`) are:

```bash
adb shell settings put global window_animation_scale 0.75
adb shell settings put global transition_animation_scale 0.75
adb shell settings put global animator_duration_scale 1.0
```

*(If you ran an older version of `optimize.sh` and updated OnyxTV via OTA, re-run `./scripts/optimize.sh` or the three commands above to switch from `0.25x / 0.5x` to the smoother defaults.)*

---

## Remote shortcuts

| Button | What it does |
| :--- | :--- |
| **Google Assistant button** | Runs **Refresh Performance** by default, or remap to any app in **OnyxTV Settings → Remote Shortcuts** |
| **Any app / custom remote button** | Remap any hardware button to any installed app or **Refresh Performance** *(defaults: Button 3 → YouTube, Button 4 → Jellyfin on Chromecast)* |
| **Long-press any app card** | Opens Onyx menu: *Open App*, *Rearrange Apps*, *Force Stop*, *Protect from Refresh*, *Hide App*, *Uninstall App*, *App Info* |

---

## Repo layout

```text
onyxtv/
├── docs/screenshots/                 # Screenshots and GIF demos
├── launcher/
│   ├── AndroidManifest.xml
│   ├── build.sh                      # Raw aapt2 + javac + d8 --release + apksigner build
│   ├── deploy.sh                     # Build, install, permissions & role setup
│   ├── res/xml/remote_button_service.xml
│   └── src/com/tvos/launcher/
│       ├── MainActivity.java         # Home screen, event-driven HUD, dock, rearrange & lazy dropdowns
│       ├── AppCardView.java          # App cards, shared glass surfaces, wiggle & running dots
│       ├── AppGlyphs.java            # Pre-rendered crisp vector logos for 18+ popular TV apps
│       ├── AmbientBackdropView.java  # 1/6-res dithered opaque dark background
│       ├── TopBarIcons.java          # Zero-allocation vector top-bar icons (BT, Wi-Fi/Ethernet, Settings)
│       ├── OnyxPrefs.java            # Cached SharedPreferences for clock, order, whitelist & remote map
│       ├── OnyxStrings.java          # Lazy-loaded localization table (6 languages)
│       ├── RemoteButtonService.java  # Zero-allocation key remapper, key capture & force-stop overlay
│       ├── OtaUpdater.java           # ETag-cached GitHub Releases OTA checker & PackageInstaller
│       └── AssistTriggerActivity.java# Routes android.intent.action.ASSIST to user mapping or Refresh
├── scripts/
│   ├── optimize.sh                   # Reversible OS-level debloat & tuning
│   └── rollback.sh                   # Restores stock packages & settings
├── LICENSE
└── README.md
```

---

## License

[MIT](LICENSE) - Newb Tinkerer

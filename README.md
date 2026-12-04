<div align="center">

# OnyxTV

**A ~40 KB, pure-onyx minimalist launcher & boot-safe OS optimizer for Android TV / Google TV.**

Zero ads. Zero recommendations. Zero Gradle. Zero third-party dependencies. No root required.

[![APK Size](https://img.shields.io/badge/APK_Size-~40_KB-111319?style=flat-square&logo=android&logoColor=white)](launcher/build.sh)
[![Android TV](https://img.shields.io/badge/Android_TV-10_to_14-111319?style=flat-square)](launcher/AndroidManifest.xml)
[![Dependencies](https://img.shields.io/badge/Dependencies-0_(Pure_Java)-111319?style=flat-square)](launcher/src/com/tvos/launcher)
[![Root](https://img.shields.io/badge/Root-Not_Required-111319?style=flat-square)](scripts/optimize.sh)
[![License: MIT](https://img.shields.io/badge/License-MIT-111319?style=flat-square)](LICENSE)

<br/>

<img src="docs/screenshots/home.png" alt="OnyxTV Home Screen" width="100%" />

</div>

---

## Why OnyxTV?

Budget streaming devices like the **Chromecast with Google TV (HD / 4K)** ship with 1.5–2 GB of RAM and 4.4 GB of usable storage, yet the stock Google TV launcher burns hundreds of megabytes loading ads, recommendations, and background telemetry.

**OnyxTV** replaces that clutter with a calm, dark-room **Pure Onyx** interface compiled directly with `aapt2`, `javac`, and `d8` into a **~40 KB APK**—paired with a 100% reversible, boot-safe OS optimization script.

---

## Visual Feature Tour

### 1. Live System Telemetry HUD & Quick Controls

<div align="center">
  <img src="docs/screenshots/telemetry-hud.png" alt="OnyxTV Telemetry HUD Close-up" width="82%" />
</div>

<br/>

- **CPU (`cpuidle` kernel delta):** Reads `/sys/devices/system/cpu/cpu*/cpuidle/state*/time` across all cores for accurate, SELinux-safe CPU utilization on Android 10–14 without root.
- **RAM & Disk:** Real-time used/total memory (`ActivityManager.MemoryInfo`) and internal storage (`StatFs`) with ultra-thin progress bars that stay calm monochrome white and shift to warm amber/coral only under heavy load.
- **Bluetooth Pill (`ᛒ 1`):** Displays the live count of connected Bluetooth accessories (remotes, headphones, gamepads) updated instantly via ACL broadcast events, and opens **Remotes & Accessories** on click.
- **Wi-Fi Indicator:** Crisp vector signal arcs (dimmed with diagonal slash when offline) that jump straight to **Network & Internet**.

---

### 2. One-Button Seamless Performance Reset (`↻` & Remote Button)

<div align="center">
  <img src="docs/screenshots/refresh-demo.gif" alt="OnyxTV Performance Reset Demo" width="100%" />
  <sub><em>Clicking ↻ (or pressing the Chromecast remote's black Google Assistant button from any app) clears background memory and force-stops active apps behind a smooth 60fps Pure Onyx overlay—zero flashing Settings screens, no reboot, no root.</em></sub>
</div>

---

### 3. Smoked-Glass App Dock & Scrollable Carousel

<div align="center">
  <img src="docs/screenshots/dock-navigation.gif" alt="OnyxTV App Dock Navigation" width="100%" />
  <sub><em>Stationary 4-app grid aligned pixel-perfectly to the page margins, with dithered onyx backdrop, beveled smoked-glass tiles, baseline-aligned labels, and macOS-style running-app indicator dots.</em></sub>
</div>

<br/>

<div align="center">
  <img src="docs/screenshots/app-carousel.gif" alt="OnyxTV 6+ App Scrollable Carousel" width="100%" />
  <sub><em>When 6 or more apps are installed, OnyxTV automatically switches to a smooth horizontal scrolling carousel with dynamic card sizing and spotlight transitions.</em></sub>
</div>

---

### 4. Contextual Top-Bar Focus & Controls

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/screenshots/top-controls.png" alt="Refresh Performance Focus" width="100%" /><br/>
      <sub><b>Refresh Performance</b> — Force stop apps &amp; clear background memory</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/screenshots/refresh-overlay.png" alt="Pure Onyx Refresh Overlay" width="100%" /><br/>
      <sub><b>Pure Onyx Overlay</b> — Hides Android Settings while force-stopping</sub>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center">
      <img src="docs/screenshots/bluetooth-focus.png" alt="Bluetooth Focus" width="100%" /><br/>
      <sub><b>Remotes &amp; Accessories</b> — Live connected device count &amp; pairing</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/screenshots/wifi-focus.png" alt="Wi-Fi Focus" width="100%" /><br/>
      <sub><b>Network &amp; Internet</b> — One-click Wi-Fi &amp; connection settings</sub>
    </td>
  </tr>
</table>

---

## Quick Start

### Prerequisites
- **Android SDK** (`build-tools` + `platforms` + `adb` in your `PATH`) and **JDK 11+**
- **ADB Debugging** (USB or Wireless Debugging) enabled on your Android TV / Chromecast
- Device connected via `adb connect <TV_IP>:<PORT>`

### 1. Build & Deploy OnyxTV (One Command)

```bash
./launcher/deploy.sh
```

Or target a specific ADB device serial:

```bash
./launcher/deploy.sh 192.168.1.50:5555
```

`deploy.sh` automatically:
1. Compiles, dexes, aligns, and signs `launcher/build/onyxtv-launcher.apk` (~40 KB)
2. Installs the APK to your TV
3. Grants `BLUETOOTH_CONNECT` and `WRITE_SECURE_SETTINGS`
4. Registers `OnyxTV` as the default Assistant shortcut target
5. Enables `RemoteButtonService` and launches OnyxTV

### 2. Apply Boot-Safe OS Optimizations *(Optional)*

```bash
./scripts/optimize.sh
```

### 3. Revert Everything Anytime

```bash
./scripts/rollback.sh
```

---

## Boot-Safe OS Optimizations

`scripts/optimize.sh` only touches **OS-level** settings and is designed to **never brick a device**:

- **Mandatory Pre-Flight Guard:** Refuses to disable the stock launcher unless OnyxTV (`com.tvos.launcher`) is already installed.
- **100% Reversible Disables:** Uses `pm disable-user --user 0` (never destructive `pm uninstall`), so every package can be re-enabled instantly with `./scripts/rollback.sh`.
- **Zero Critical System Touches:** Never disables Android 14 `system_server`-bound providers, APEX/Mainline modules, Play Services, TV Settings, Bluetooth, Remote Service, or the Google Cast receiver (`mediashell`).
- **OS Memory & Fluidity Tuning:** Enables `cached_apps_freezer`, caps `max_cached_processes=4`, trims animation scales (`0.25x` / `0.5x`), disables the system ambient screensaver, AOT-compiles OnyxTV (`-m speed`), and trims system caches.

---

## Remote Button Mapping

| Chromecast Remote Button | Action |
| :--- | :--- |
| **Google Assistant (Black Button)** | Triggers **Refresh Performance** (Force Stop + RAM clean behind Onyx overlay) globally from any app |
| **YouTube Button** | Launches YouTube |
| **Netflix Button** | Launches Jellyfin *(customizable in `RemoteButtonService.java`)* |
| **Long-Press Any App Tile** | Opens quick menu (*Open App* / *App Info & Force Stop*) |

---

## Project Structure

```text
onyxtv/
├── docs/
│   └── screenshots/
│       ├── home.png                  # Main OnyxTV home screen
│       ├── telemetry-hud.png         # Zoomed CPU / RAM / Disk HUD & quick controls
│       ├── refresh-demo.gif          # Live animated Performance Reset demo
│       ├── dock-navigation.gif       # Live animated 4-app dock & spotlight demo
│       ├── app-carousel.gif          # Live animated 6+ app scrollable carousel demo
│       ├── app-carousel.png          # 7-app carousel static preview
│       ├── refresh-overlay.png       # Pure Onyx overlay during Force Stop
│       ├── top-controls.png          # Refresh Performance focus state
│       ├── bluetooth-focus.png       # Remotes & Accessories focus state
│       └── wifi-focus.png            # Network & Internet focus state
├── launcher/
│   ├── AndroidManifest.xml           # Launcher, Assist target & Accessibility service
│   ├── build.sh                      # Zero-Gradle build (aapt2 + javac + d8 + apksigner)
│   ├── deploy.sh                     # One-command build, install & permission setup
│   ├── res/xml/
│   │   └── remote_button_service.xml # Accessibility service config
│   └── src/com/tvos/launcher/
│       ├── MainActivity.java         # Home UI, telemetry HUD, dock & quick controls
│       ├── AppCardView.java          # Smoked-glass tiles, vector glyphs & running dots
│       ├── AmbientBackdropView.java  # Dithered pure-onyx obsidian backdrop
│       ├── RemoteButtonService.java  # Global key remapper & Onyx Force-Stop overlay
│       └── AssistTriggerActivity.java# Headless ASSIST role handler
├── scripts/
│   ├── optimize.sh                   # Boot-safe Android TV OS optimizer
│   └── rollback.sh                   # Full one-command stock restore
├── LICENSE
└── README.md
```

---

## License

Released under the [MIT License](LICENSE) — created by **Newb Tinkerer**.

<p align="center">
  <img src="assets/logo.png" alt="WeTube Stream" width="112">
</p>

<h1 align="center">WeTube Stream</h1>
<p align="center"><strong>by WFS Project</strong></p>
<p align="center">
  A fast, privacy-focused native YouTube client for <strong>Windows, macOS, Linux, and Android</strong> — powered by a shared Rust core (<code>wetube-core</code>), GPUI + libmpv on Desktop, and Jetpack Compose + Media3 ExoPlayer on Mobile.
</p>

<p align="center">
  <a href="https://github.com/wawan-wfs/WeTube-Stream/releases">
    <img src="https://img.shields.io/badge/Version-0.11.0--alpha-ff0033?style=for-the-badge" alt="Version 0.11.0-alpha">
  </a>
  <img src="https://img.shields.io/badge/Desktop-Windows%20%7C%20macOS%20%7C%20Linux-24292e?style=for-the-badge" alt="Desktop Platforms">
  <img src="https://img.shields.io/badge/Mobile-Android%20(ARM64%20%7C%20ARMv7%20%7C%20x86__64%20%7C%20Universal)-3ddc84?style=for-the-badge&logo=android&logoColor=white" alt="Android Platforms">
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-MIT-blue?style=for-the-badge" alt="MIT License">
  </a>
</p>

---

**WeTube Stream** is a fork of [Stream Tube by Avaneesh Inamdar](https://github.com/Avaneesh-Inamdar/Stream-Tube-Desktop), expanded by **WFS Project** with a complete native **Android app for both Phones and Tablets**, a serverless **LAN Cast / Remote control** between Mobile and Desktop, an offline **Local Music Gallery**, persistent public **MP4/MP3/M4A** downloads, full **Dark & Light themes** across every platform, and an **in-app GitHub Releases auto-updater** with SHA-256 verification.

## Visual Showcase

### Desktop — Dark Mode, Light Mode, Watch Player & Settings

<table>
  <tr>
    <th width="50%">Dark Mode (Home Feed)</th>
    <th width="50%">Light Mode (Home Feed)</th>
  </tr>
  <tr>
    <td><img src="docs/screenshots/desktop-home-dark.png" alt="WeTube Stream Desktop Home Dark Mode"></td>
    <td><img src="docs/screenshots/desktop-home-light.png" alt="WeTube Stream Desktop Home Light Mode"></td>
  </tr>
  <tr>
    <th>Watch Player &amp; Studio Controls</th>
    <th>Settings, Appearance &amp; Mini-Player</th>
  </tr>
  <tr>
    <td><img src="docs/screenshots/desktop-watch-dark.png" alt="WeTube Stream Desktop Watch Player"></td>
    <td><img src="docs/screenshots/desktop-settings-dark.png" alt="WeTube Stream Desktop Settings"></td>
  </tr>
  <tr>
    <th>Settings (Light Mode)</th>
    <th>About — Project by WFS</th>
  </tr>
  <tr>
    <td><img src="docs/screenshots/desktop-settings-light.png" alt="WeTube Stream Desktop Settings Light Mode"></td>
    <td><img src="docs/screenshots/desktop-about-dark.png" alt="WeTube Stream Desktop About page"></td>
  </tr>
</table>

### Android Mobile — Floating Pill Navbar, Dark/Light Themes & Signature Features

<table>
  <tr>
    <th width="33%">Home — Dark Mode</th>
    <th width="33%">Home — Light Mode</th>
    <th width="33%">Watch Player</th>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/mobile-home-dark.png" alt="Mobile Home Dark Mode" width="240"></td>
    <td align="center"><img src="docs/screenshots/mobile-home-light.png" alt="Mobile Home Light Mode" width="240"></td>
    <td align="center"><img src="docs/screenshots/mobile-watch-dark.png" alt="Mobile Watch Player" width="240"></td>
  </tr>
  <tr>
    <th>Vertical Shorts Feed</th>
    <th>Local Music Gallery</th>
    <th>Serverless LAN Cast &amp; Remote</th>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/mobile-shorts-dark.png" alt="Mobile Shorts" width="240"></td>
    <td align="center"><img src="docs/screenshots/mobile-music-gallery.png" alt="Mobile Music Gallery" width="240"></td>
    <td align="center"><img src="docs/screenshots/mobile-remote-cast.png" alt="Mobile Remote Desktop Cast" width="240"></td>
  </tr>
</table>

<table>
  <tr>
    <th width="33%">Watch Player — Light</th>
    <th width="33%">Shorts — Light</th>
    <th width="33%">Settings — Dark / Light</th>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/mobile-watch-light.png" alt="Mobile Watch Player Light Mode" width="240"></td>
    <td align="center"><img src="docs/screenshots/mobile-shorts-light.png" alt="Mobile Shorts Light Mode" width="240"></td>
    <td align="center"><img src="docs/screenshots/mobile-settings-dark.png" alt="Mobile Settings Dark Mode" width="115"> <img src="docs/screenshots/mobile-settings-light.png" alt="Mobile Settings Light Mode" width="115"></td>
  </tr>
</table>

<p align="center">
  <sub>Android Settings: Categorized preferences, Effects, Tablet Mode, Privacy defaults &amp; GitHub Releases Auto-Updater</sub>
</p>

### Android Tablet — Adaptive Portrait &amp; Landscape Layouts

<table>
  <tr>
    <th width="42%">Tablet Portrait (Floating Bottom Pill &amp; 2-Column Grid)</th>
    <th width="58%">Tablet Landscape (NavigationRail &amp; 3-Column Grid)</th>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/tablet-home-portrait.png" alt="Android Tablet Home Portrait" width="280"></td>
    <td align="center"><img src="docs/screenshots/tablet-home-landscape.png" alt="Android Tablet Home Landscape" width="460"></td>
  </tr>
  <tr>
    <th width="50%">Two-Pane Tablet Watch Player</th>
    <th width="50%">Two-Pane Tablet Settings &amp; Tablet Mode</th>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/tablet-watch-landscape.png" alt="Android Tablet Two-Pane Watch Player" width="420"></td>
    <td align="center"><img src="docs/screenshots/tablet-settings-landscape.png" alt="Android Tablet Two-Pane Settings" width="420"></td>
  </tr>
  <tr>
    <th>Tablet Landscape — Light</th>
    <th>Tablet Portrait — Light</th>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/tablet-home-landscape-light.png" alt="Android Tablet Home Landscape Light" width="420"></td>
    <td align="center"><img src="docs/screenshots/tablet-home-portrait-light.png" alt="Android Tablet Home Portrait Light" width="260"></td>
  </tr>
  <tr>
    <th>Tablet Watch — Light</th>
    <th>Tablet Settings — Light</th>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/tablet-watch-landscape-light.png" alt="Android Tablet Two-Pane Watch Light" width="420"></td>
    <td align="center"><img src="docs/screenshots/tablet-settings-landscape-light.png" alt="Android Tablet Two-Pane Settings Light" width="420"></td>
  </tr>
</table>

---

## Features Overview

### Shared Core & Community Integrations (`wetube-core`)
- **Direct YouTube Browsing & Feeds:** Home categories, Explore tabs, Shorts feed, Search with live suggestions & filters (duration, upload date, sort order), Channel pages & playlists, Live streams with Jump-to-Live and Live Chat.
- **Community Enhancements:** Built-in **SponsorBlock** auto-skip/skip notice/minimum segment duration, **DeArrow** crowdsourced titles & thumbnails, **Return YouTube Dislike (RYD)** counts, and **Annotations Restored** archive support.
- **10 Interface Languages (Instant Hot-Reload):** English, Bahasa Indonesia, Japanese, Korean, Chinese (Simplified), Spanish, Portuguese, German, French, and Arabic.
- **Appearance & Accessibility:** Instant **Dark**, **Light**, and **Follow system** modes, **OLED pure black**, **High contrast**, **Reduce motion**, and 7 customizable accent colors.
- **Privacy-First Defaults & Cross-Platform Parity:** Both Mobile and Desktop keep **Resume playback** and **Restore previous session tabs** **OFF by default**, and share parity preferences (`autoplay_next`, `exit_fullscreen_at_end`, `original_audio`, `controls_hide_ms`, `sb_notify`, `sb_min_duration`, `hide_upcoming`, `search_history_enabled`). Includes **Incognito mode**, channel/keyword filters, IPv4-only toggle, fail-closed HTTP/SOCKS proxy support, local-only watch history (optional Google sign-in), and backup import/export (Takeout, NewPipe, FreeTube, OPML, JSON).

### Desktop Features (Windows, macOS & Linux)
- **libmpv Engine & Studio Controls:** Hardware decoding, up to 4K + codec selection (`vp9`/`av1`/`h264`), Dual CC subtitles & `.srt`/`.vtt`/`.ass` import, clickable transcript search & export (`.txt`/`.srt`/`.md`), timestamp notes & seekbar bookmarks, chapters + 1-click Chapter Loop, A–B Loop & 1-click video/audio/GIF clip export (`yt-dlp` + `FFmpeg` + MP3 download option), Stable Volume, Persistent Audio Boost (`+3/+6/+10 dB`), EQ presets, Podcast Compressor, Silence Skipper, Audio Sync ±50ms, Player Control Lock, Volume Boost up to 150%, Rotate/Mirror/Pan/Zoom/Sharpen Filters, and HDR Tone Mapping.
- **Desktop Multitasking & Offline Music:** Multi-tab browsing with Pinned tabs & `Ctrl+Shift+T` reopen, live multi-tab UI invalidation, Command Palette (`Ctrl+Shift+P`), Keyboard Shortcuts overlay (`?`), resizable floating Picture-in-Picture (`Shift+O`), Focus/Zen mode (`Z`), Theater mode, **Offline Music Gallery** tab in Downloads (`Play All` / `Shuffle All` with background-offloaded folder/storage scans), Windows system tray with Explorer `TaskbarCreated` recovery & global hardware media keys, taskbar download progress, and OBS `now_playing.json` output.
- **Browser Handoff & Self-Updater:** Included [Tampermonkey/Violentmonkey userscript](userscript/wetube-stream.user.js) (`wetube-stream://open|queue|pip|audio|search|clip`) and SHA-256 verified ZIP/installer/AppImage self-updater.
- **Autoplay & Cast Target:** Receives remote playback, queue actions, search queries, and transport commands from WeTube Stream Mobile, with unfocused/minimized autoplay continuity and ping-pong loop prevention.

### Android Mobile & Tablet Features (Kotlin + Jetpack Compose + Media3)
- **Adaptive Phone & Tablet Compose UI:** Edge-to-edge Dark/Light/OLED/High-Contrast UI featuring a **Floating Neon Pill bottom navigation bar** on Phones and **Tablet Portrait** (including after search submission), shifting cleanly to an adaptive left **NavigationRail** + top centered Search pill + **two-pane split layouts** (Watch, Settings, Library, Playlist) on **Tablet Landscape**, plus dedicated **Tablet Mode** controls in Settings.
- **Media3 ExoPlayer + Gestures:** Auto-PiP on Android 12+, resilient background playback with WakeLock + network retry + next-track prefetch, MediaSession lock-screen notification controls, 2x long-press boost, double-tap seek, swipe-to-seek/brightness/volume in fullscreen, zoom-to-fill, configurable controls auto-hide delay & exit-fullscreen-on-end, direct Fullscreen Screen Lock button, Sleep Timer, A–B Loop & 1-click Chapter Loop, Playback Queue, Equalizer + Persistent Loudness Boost (`0..+10 dB`), Interactive Transcript (WebVTT/JSON3/XML + `TXT`/`SRT`/`MD` export/share) & Live Chat.
- **Persistent Public Video & Audio Downloads (MP4 / MP3 / M4A):** Multi-quality MP4 (with single-variant HLS-to-MP4 remux), M4A, and pure-Rust LAME-free **MP3** encoder (`wetube-android-ffi`), exported directly to public **`Movies/WeTube`** and **`Music/WeTube`** via MediaStore so downloaded media **survives app uninstallation** and plays natively in third-party players, plus a Playlist **"Download All"** format/quality picker, Wi-Fi-only switch, Smart Downloads, `.nomedia` guard on temp staging, and **16 KB ELF page-aligned** native libraries (`arm64-v8a`, `x86_64`).
- **Local Music Gallery:** Accessible from **Downloads → Music Gallery** — scans all local audio tracks across the device (plus downloaded WeTube MP3/M4A tracks), supports **Grid (Thumbnail)** & **List** views, category tabs (`All`, `Favorites`, `Playlists`, `Albums`, `Artists`, `Folders`), Shuffle, Repeat, Queue drawer, and persistent mini-player.
- **Serverless WeTube Cast & Remote Control:** Automatically discovers WeTube Desktop on the same Wi-Fi/LAN via UDP (`38421`) or manual `IP:Port` without any external server, pairs via a 6-digit PIN, and controls Play/Pause, Seek, Volume, Speed, Loop, Audio-Only, Fullscreen, Queue, Search on Desktop, and 1-tap **Cast phone video** (`Keep position`).

---

## Downloads & Release Guide

Prebuilt packages for every platform are published on [**GitHub Releases**](https://github.com/wawan-wfs/WeTube-Stream/releases) and verified with `SHA256SUMS.txt` and build provenance attestations.

| Platform | Edition | Asset Pattern | Notes |
| --- | --- | --- | --- |
| **Windows (x64)** | **Installer** | `WeTubeStream-<ver>-windows-x64-setup.exe` | Per-user Inno Setup installer; bundles `libmpv-2.dll`, Vulkan loader fallback & `wetube-stream://` handler. |
| **Windows (x64)** | **Portable** | `WeTubeStream-<ver>-windows-x64-portable.zip` | Extract anywhere and run `wetube-stream.exe` with no installation. Supports in-app self-update! |
| **macOS (Apple Silicon)** | **Installer** | `WeTubeStream-<ver>-macos-arm64.dmg` | Drag `WeTube Stream.app` to `/Applications` (install `mpv` via `brew install mpv` for playback). |
| **macOS (Apple Silicon)** | **Portable** | `WeTubeStream-<ver>-macos-arm64-portable.zip` | Standalone `.app` bundle ready to run. |
| **macOS (Intel)** | **Installer / Portable** | `WeTubeStream-<ver>-macos-x86_64.dmg` / `-portable.zip` | Native `x86_64` builds for Intel Macs (`brew install mpv` for `libmpv`). |
| **Linux (x86_64)** | **AppImage (Portable)** | `WeTubeStream-<ver>-linux-x86_64.AppImage` | Single executable bundling `libmpv` — runs on any modern distro without installing dependencies. |
| **Linux (x86_64)** | **Portable Tarball** | `WeTubeStream-<ver>-linux-x86_64-portable.tar.gz` | Standalone binary + `.desktop` helper script (`install.sh`). |
| **Linux (Debian / Ubuntu)** | **DEB Package** | `wetube-stream_<ver>_amd64.deb` | System integration via `apt install ./wetube-stream_*.deb`. |
| **Linux (Fedora / RHEL)** | **RPM Package** | `wetube-stream-<ver>.x86_64.rpm` | System integration via `dnf install ./wetube-stream-*.rpm`. |

### Choosing the Right Android APK

Android builds ship per-architecture split APKs (smallest download size) plus a **Universal APK** for convenience:

| APK File | Device Architecture | Who should pick this? |
| --- | --- | --- |
| **`WeTubeStream-<ver>-android-universal.apk`** | `arm64-v8a` + `armeabi-v7a` + `x86_64` | **Not sure what CPU/kernel your phone uses? Pick this!** Works on virtually every Android 8.0+ phone, tablet, or emulator. |
| `WeTubeStream-<ver>-android-arm64-v8a.apk` | 64-bit ARM (`aarch64`) | Almost all modern Android smartphones & tablets (2018+). Smaller download size. |
| `WeTubeStream-<ver>-android-armeabi-v7a.apk` | 32-bit ARM (`armv7`) | Older 32-bit Android phones or 32-bit Android Go devices. |
| `WeTubeStream-<ver>-android-x86_64.apk` | 64-bit x86 (`x86_64`) | Android emulators (MuMu, Android Studio AVD, WSA) and x86 Chromebooks/tablets. |

> [!TIP]
> You can check your exact ABI anytime inside **WeTube Stream Android → Settings → About** (displayed right next to the version, e.g., `v0.11.0-alpha (arm64-v8a)`).

---

## Automatic Updates & Version Checks

Both **Desktop** and **Android** connect directly to `wawan-wfs/WeTube-Stream` on GitHub Releases:

- **Status Badge:** Open **Settings → About** (Desktop or Mobile) to see whether you are running the **latest version** or an **outdated build** with the newest release tag.
- **Automatic Startup Check:** Enabled by default (`Check for updates automatically` / `Cek pembaruan otomatis` — can be toggled off anytime in Settings) and supports skipping a specific release tag.
- **Easy / Automatic Upgrade with SHA-256 Verification:**
  - **Windows Setup:** Downloads the installer, verifies its GitHub SHA-256 digest, installs silently, and restarts WeTube Stream automatically.
  - **Windows Portable:** Downloads the portable ZIP, verifies SHA-256, atomically swaps files in the portable folder, and relaunches automatically.
  - **Linux AppImage:** Replaces `$APPIMAGE` atomically after SHA-256 verification and relaunches (or opens verified `.tar.gz`/packages).
  - **macOS:** Downloads and verifies SHA-256 checksum before opening the `.dmg` / `.zip`.
  - **Android:** Detects `Build.SUPPORTED_ABIS` automatically to download the exact split APK (or `universal.apk` fallback), verifies its SHA-256 digest, and launches Android's system package installer directly.

---

## Build From Source

Requires the current **stable Rust toolchain** (`rustup.rs`, Rust edition `2024`) with `--locked` builds.

### Windows (x64)
Install Visual Studio Build Tools (**Desktop development with C++** + Windows SDK), place `libmpv-2.dll` (from [shinchiro's mpv builds](https://github.com/shinchiro/mpv-winbuild-cmake/releases)) in `third_party\mpv\` or alongside the `.exe`, then run:

```powershell
cargo build --release --locked
.\target\release\wetube-stream.exe
```

### Linux (x86_64)
Install dependencies (Debian/Ubuntu example from [.github/workflows/linux.yml](.github/workflows/linux.yml)) and `libmpv`:

```sh
sudo apt install build-essential pkg-config cmake clang libmpv2 \
  libfontconfig1-dev libfreetype-dev libwayland-dev libxkbcommon-dev libxkbcommon-x11-dev \
  libx11-dev libx11-xcb-dev libxcb1-dev libxcb-xkb-dev libvulkan-dev libssl-dev libzstd-dev
cargo build --release --locked
./target/release/wetube-stream
```

### macOS (Apple Silicon & Intel)
Install Xcode Command Line Tools and `mpv` (`brew install mpv`), then build `.app` + `.dmg` + `-portable.zip`:

```sh
bash packaging/macos/build-app.sh
```

### Android (Kotlin + Jetpack Compose + Media3 + Rust NDK)
Prerequisites: JDK 17 (`JAVA_HOME`), Android SDK 35 + Build-Tools 35.0.0 (`ANDROID_HOME`), Android NDK 27 (`ANDROID_NDK_HOME`), and Rust targets (`aarch64-linux-android`, `armv7-linux-androideabi`, `x86_64-linux-android`):

```powershell
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
powershell -NoProfile -ExecutionPolicy Bypass -File mobile\android\build-apk.ps1
```

Outputs split APKs (`arm64-v8a`, `armeabi-v7a`, `x86_64`) and `universal` APKs under `mobile\android\app\build\outputs\apk\`.

---

## Data & Compatibility

Profiles store `settings.json` and `streamtube.db` in:

| Platform | Default Data Directory |
| --- | --- |
| **Windows** | `%APPDATA%\WeTubeStream\` |
| **macOS** | `~/Library/Application Support/WeTubeStream/` |
| **Linux** | `${XDG_DATA_HOME:-~/.local/share}/WeTubeStream/` |
| **Android** | App-private `filesDir` |

- `WETUBE_STREAM_DATA_DIR` overrides the Desktop profile directory for isolated development or portable testing.
- `yt-dlp` and `FFmpeg` are optional external tools for clip exports and downloads (Desktop can download them from **Settings → Downloads**).

---

## Project Architecture

```text
crates/wetube-core/         Shared Rust engine (InnerTube API, stream resolver, proxy, SQLite store, 10-language i18n)
crates/wetube-android-ffi/  JNI bridge compiling to libwetube_android_ffi.so (arm64-v8a, armeabi-v7a, x86_64)
mobile/android/             Native Android app (Kotlin, Jetpack Compose, Media3 ExoPlayer, PiP, Cast client, AppUpdater)
src/                        Desktop GPUI application shell, Watch/Settings/Library pages, libmpv player, LAN Remote server, Updater
installer/                  Windows Inno Setup script (wetube-stream.iss)
packaging/                  Linux (.desktop, metainfo, install scripts) & macOS (.app / .dmg builder)
scripts/                    Local release verification helper (verify-release.ps1)
.github/workflows/          CI & tagged Release workflows for Windows, macOS, Linux & Android
```

## Credits & License

**WeTube Stream by WFS Project**, forked from **Stream Tube by Avaneesh Inamdar**.
Original attribution and dual copyright notices are preserved in [LICENSE](LICENSE).

Built with [GPUI](https://www.gpui.rs), [mpv](https://mpv.io), [Media3](https://developer.android.com/media/media3), [yt-dlp](https://github.com/yt-dlp/yt-dlp), [FFmpeg](https://ffmpeg.org), [SponsorBlock](https://sponsor.ajay.app), [DeArrow](https://dearrow.ajay.app), [Return YouTube Dislike](https://returnyoutubedislike.com), and the annotation archive saved by [Archive Team](https://wiki.archiveteam.org/index.php/YouTube/Annotations).

Licensed under the [MIT License](LICENSE). See [docs/THIRD_PARTY.md](docs/THIRD_PARTY.md) for third-party component notices. Independent project; not affiliated with or endorsed by YouTube or Google.

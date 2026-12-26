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

**WeTube Stream** is a fork of [Stream Tube by Avaneesh Inamdar](https://github.com/Avaneesh-Inamdar/Stream-Tube-Desktop), expanded by **WFS Project** with a complete native **Android app for both Phones and Tablets**, a serverless **LAN Cast / Remote control** between Mobile and Desktop, an offline **Local Music Gallery**, persistent public **MP4/MP3/M4A** downloads, full **Dark & Light themes** across every platform, **account-synced like / subscribe / comment** when you sign in, a **karaoke engine** with four vocal modes, a 40-curve **equalizer**, a persistent **offline-first cache**, and an **in-app GitHub Releases auto-updater** with SHA-256 verification.

> [!NOTE]
> Current release line: **v0.11.0-alpha**. Screenshots below were captured from the current build (Android on a MuMu x86_64 emulator at phone and tablet sizes; Desktop on Windows).

## Visual Showcase

### Desktop — Windows, macOS & Linux (Dark and Light)

<table>
  <tr>
    <th width="50%">Home — Dark</th>
    <th width="50%">Home — Light</th>
  </tr>
  <tr>
    <td><img src="docs/screenshots/desktop-home-dark.png" alt="Desktop Home Dark"></td>
    <td><img src="docs/screenshots/desktop-home-light.png" alt="Desktop Home Light"></td>
  </tr>
  <tr>
    <th>Watch Player — Dark</th>
    <th>Watch Player — Light</th>
  </tr>
  <tr>
    <td><img src="docs/screenshots/desktop-watch-dark.png" alt="Desktop Watch Dark"></td>
    <td><img src="docs/screenshots/desktop-watch-light.png" alt="Desktop Watch Light"></td>
  </tr>
  <tr>
    <th>Settings — Dark</th>
    <th>Settings — Light</th>
  </tr>
  <tr>
    <td><img src="docs/screenshots/desktop-settings-dark.png" alt="Desktop Settings Dark"></td>
    <td><img src="docs/screenshots/desktop-settings-light.png" alt="Desktop Settings Light"></td>
  </tr>
  <tr>
    <th>About &amp; Updates — Dark</th>
    <th>About &amp; Updates — Light</th>
  </tr>
  <tr>
    <td><img src="docs/screenshots/desktop-about-dark.png" alt="Desktop About Dark"></td>
    <td><img src="docs/screenshots/desktop-about-light.png" alt="Desktop About Light"></td>
  </tr>
</table>

### Android Phone — Dark and Light

<table>
  <tr>
    <th width="25%">Home — Dark</th>
    <th width="25%">Home — Light</th>
    <th width="25%">Watch — Dark</th>
    <th width="25%">Watch — Light</th>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/mobile-home-dark.png" alt="Mobile Home Dark" width="200"></td>
    <td align="center"><img src="docs/screenshots/mobile-home-light.png" alt="Mobile Home Light" width="200"></td>
    <td align="center"><img src="docs/screenshots/mobile-watch-dark.png" alt="Mobile Watch Dark" width="200"></td>
    <td align="center"><img src="docs/screenshots/mobile-watch-light.png" alt="Mobile Watch Light" width="200"></td>
  </tr>
  <tr>
    <th>Shorts — Dark</th>
    <th>Shorts — Light</th>
    <th>Settings — Dark</th>
    <th>Settings — Light</th>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/mobile-shorts-dark.png" alt="Mobile Shorts Dark" width="200"></td>
    <td align="center"><img src="docs/screenshots/mobile-shorts-light.png" alt="Mobile Shorts Light" width="200"></td>
    <td align="center"><img src="docs/screenshots/mobile-settings-dark.png" alt="Mobile Settings Dark" width="200"></td>
    <td align="center"><img src="docs/screenshots/mobile-settings-light.png" alt="Mobile Settings Light" width="200"></td>
  </tr>
  <tr>
    <th>Audio &amp; Karaoke — Dark</th>
    <th>Audio &amp; Karaoke — Light</th>
    <th>Local Music Gallery</th>
    <th>LAN Cast &amp; Remote</th>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/mobile-eq-dark.png" alt="Mobile Equalizer and Karaoke Dark" width="200"></td>
    <td align="center"><img src="docs/screenshots/mobile-eq-light.png" alt="Mobile Equalizer and Karaoke Light" width="200"></td>
    <td align="center"><img src="docs/screenshots/mobile-music-gallery.png" alt="Mobile Music Gallery" width="200"></td>
    <td align="center"><img src="docs/screenshots/mobile-remote-cast.png" alt="Mobile Remote Desktop Cast" width="200"></td>
  </tr>
</table>

### Android Tablet — Adaptive Portrait &amp; Landscape (Dark and Light)

<table>
  <tr>
    <th width="40%">Portrait — Dark (floating bottom pill, 3-column grid)</th>
    <th width="60%">Landscape — Dark (NavigationRail)</th>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/tablet-home-portrait.png" alt="Android Tablet Home Portrait Dark" width="260"></td>
    <td align="center"><img src="docs/screenshots/tablet-home-landscape.png" alt="Android Tablet Home Landscape Dark" width="420"></td>
  </tr>
  <tr>
    <th>Portrait — Light</th>
    <th>Landscape — Light</th>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/tablet-home-portrait-light.png" alt="Android Tablet Home Portrait Light" width="260"></td>
    <td align="center"><img src="docs/screenshots/tablet-home-landscape-light.png" alt="Android Tablet Home Landscape Light" width="420"></td>
  </tr>
  <tr>
    <th>Two-pane Watch — Dark</th>
    <th>Two-pane Watch — Light</th>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/tablet-watch-landscape.png" alt="Android Tablet Watch Dark" width="420"></td>
    <td align="center"><img src="docs/screenshots/tablet-watch-landscape-light.png" alt="Android Tablet Watch Light" width="420"></td>
  </tr>
  <tr>
    <th>Two-pane Settings — Dark</th>
    <th>Two-pane Settings — Light</th>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/tablet-settings-landscape.png" alt="Android Tablet Settings Dark" width="420"></td>
    <td align="center"><img src="docs/screenshots/tablet-settings-landscape-light.png" alt="Android Tablet Settings Light" width="420"></td>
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

- **YouTube Account Sync:** When you sign in (TV device login, or a connected browser session), **like / dislike**, **subscribe / unsubscribe** and **posting comments and replies** are sent to your real YouTube account on both Desktop and Android. A refused request is rolled back and explained with a toast/snackbar. Signed out, likes and subscriptions stay on the device, and the comment box is hidden behind a sign-in hint. Posting comments may require the connected browser session (Settings → General → *YouTube watch history* → Connect).
- **Karaoke Engine (Desktop + Android):** four vocal modes — **Soft vocals**, **Remove vocals** (keeps bass, drums and wide instruments), **Max removal (classic)** (phase cancel with the bass restored) and **Vocals only** (practice mode). Soft / Remove / Vocals use spectral centre-gating (only bins that are truly centre-panned inside 200–4800 Hz are attenuated); Android adds a strength slider.

### Desktop Features (Windows, macOS & Linux)
- **libmpv Engine & Studio Controls:** Hardware decoding, up to 4K + codec selection (`vp9`/`av1`/`h264`), Dual CC subtitles & `.srt`/`.vtt`/`.ass` import, clickable transcript search & export (`.txt`/`.srt`/`.md`), timestamp notes & seekbar bookmarks, chapters + 1-click Chapter Loop, A–B Loop & 1-click video/audio/GIF clip export (`yt-dlp` + `FFmpeg` + MP3 download option), Stable Volume, Persistent Audio Boost (`+3/+6/+10 dB`), EQ presets, Podcast Compressor, Silence Skipper, Audio Sync ±50ms, Player Control Lock, Volume Boost up to 150%, Rotate/Mirror/Pan/Zoom/Sharpen Filters, and HDR Tone Mapping.
- **Desktop Multitasking & Offline Music:** Multi-tab browsing with Pinned tabs & `Ctrl+Shift+T` reopen, live multi-tab UI invalidation, Command Palette (`Ctrl+Shift+P`), Keyboard Shortcuts overlay (`?`), resizable floating Picture-in-Picture (`Shift+O`), Focus/Zen mode (`Z`), Theater mode, **Offline Music Gallery** tab in Downloads (`Play All` / `Shuffle All` with background-offloaded folder/storage scans), Windows system tray with Explorer `TaskbarCreated` recovery & global hardware media keys, taskbar download progress, and OBS `now_playing.json` output.
- **Browser Handoff & Self-Updater:** Included [Tampermonkey/Violentmonkey userscript](userscript/wetube-stream.user.js) (`wetube-stream://open|queue|pip|audio|search|clip`) and SHA-256 verified ZIP/installer/AppImage self-updater.
- **Autoplay & Cast Target:** Receives remote playback, queue actions, search queries, and transport commands from WeTube Stream Mobile, with unfocused/minimized autoplay continuity and ping-pong loop prevention.

### Android Mobile & Tablet Features (Kotlin + Jetpack Compose + Media3)
- **Adaptive Phone & Tablet Compose UI:** Edge-to-edge Dark/Light/OLED/High-Contrast UI featuring a **Floating Neon Pill bottom navigation bar** on Phones and **Tablet Portrait** (including after search submission), shifting cleanly to an adaptive left **NavigationRail** + top centered Search pill + **two-pane split layouts** (Watch, Settings, Library, Playlist) on **Tablet Landscape**, plus dedicated **Tablet Mode** controls in Settings.
- **Background Survival & PiP:** Foreground playback service that survives backgrounding, session snapshot/restore after process death, crash and exit-reason logging, battery-optimisation shortcut, and a PiP window with **Pause**, **Next** and **Play in background** actions. The in-app floating mini-player snaps flush to both screen edges.
- **Offline-First Cache & Network Tuning:** Persistent stale-while-revalidate API cache (reopening the app does not refetch Home, Shorts, channels or playlists until you pull to refresh), a 256 MB image cache, in-flight request de-duplication, DNS pre-warm, and ExoPlayer buffer/retry tuning for slow and fast links. Optional **Data Saver** (caps video at 360p) and an **offline banner**.
- **Equalizer & Audio:** **40 EQ curves** grouped by Genre / Voice / Tone / Mood & Device, five tone sliders (Low-mid, Mid, Presence, Warmth, Clarity, ±12 dB), up to 20 saved presets, 3D surround, reverb, pitch, loudness boost, skip silence and fade between tracks.
- **UI Effects:** Press-scale, entrance and shimmer animations, like-burst, haptics, animated playing bars, nav-bar bounce and a thumbnail-derived dynamic accent — all behind one **master switch** (Settings → Effects & animations) and respecting system *reduce motion*.
- **Android Auto, Widget, Tile & Shortcuts:** Media library for Android Auto, a playback home-screen widget, a *Resume* quick-settings tile, launcher shortcuts and a `wetube-stream://resume` deep link; weekly **Rewind** stats card on the *You* tab, horizontal swipe-to-seek, and backup / restore of preferences.
- **Mandatory Update Gate:** If a newer release has been published for more than **30 days**, the app shows only a full-screen *Update required* page with a large download progress panel (percent, MB, speed, ETA, cancel) until you update.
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
- **30-Day Update Gate (Android):** once a newer release has been public for more than 30 days, the app is blocked behind an *Update required* screen until you update. It only triggers for a strictly newer version with a trusted, SHA-256-verified APK asset and a successful last check — never offline or on a failed check.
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
site/                       Static landing page (EN + ID); `node site/refresh.mjs` rebuilds it and packs the cPanel zip
installer/                  Windows Inno Setup script (wetube-stream.iss)
packaging/                  Linux (.desktop, metainfo, install scripts) & macOS (.app / .dmg builder)
scripts/                    Local release verification helper (verify-release.ps1)
.github/workflows/          CI & tagged Release workflows for Windows, macOS, Linux & Android
```

## Landing Page & cPanel Package

The marketing site lives in [`site/`](site/README.md) (English at `/`, Indonesian at `/id/`) and is deployed to GitHub Pages by `.github/workflows/pages.yml`.

```sh
node site/refresh.mjs      # sync docs/screenshots -> site images, build, pack the cPanel zip
node site/check.mjs        # link / anchor / JSON-LD / image checks
SITE_URL=https://example.com/ node site/pack-cpanel.mjs   # zip for your own domain
```

Upload `dist/wetube-stream-landing-cpanel.zip` to `public_html` and extract it (includes `.htaccess` for gzip, caching and security headers).

## Credits & License

**WeTube Stream by WFS Project**, forked from **Stream Tube by Avaneesh Inamdar**.
Original attribution and dual copyright notices are preserved in [LICENSE](LICENSE).

Built with [GPUI](https://www.gpui.rs), [mpv](https://mpv.io), [Media3](https://developer.android.com/media/media3), [yt-dlp](https://github.com/yt-dlp/yt-dlp), [FFmpeg](https://ffmpeg.org), [SponsorBlock](https://sponsor.ajay.app), [DeArrow](https://dearrow.ajay.app), [Return YouTube Dislike](https://returnyoutubedislike.com), and the annotation archive saved by [Archive Team](https://wiki.archiveteam.org/index.php/YouTube/Annotations).

Licensed under the [MIT License](LICENSE). See [docs/THIRD_PARTY.md](docs/THIRD_PARTY.md) for third-party component notices. Independent project; not affiliated with or endorsed by YouTube or Google.

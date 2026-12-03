# Contributing to WeTube Stream

WeTube Stream is maintained by WFS Project and derived from Stream Tube by
Avaneesh Inamdar. Preserve both project identity and original attribution.

## Build and checks

Follow [Build and run](README.md#build-and-run) for platform prerequisites.
Use current stable Rust and the committed lockfile:

```sh
cargo check --locked
cargo test --locked
```

For release or packaging changes, run `cargo build --release --locked` or
`powershell -ExecutionPolicy Bypass -File scripts/verify-release.ps1`.
libmpv is loaded at runtime: compilation and unit tests do not require its DLL,
but playback validation does. Windows CI builds and tests; Linux CI builds and
checks packages. Record which checks you ran and any checks you could not run.

## Scope and style

- Keep each change focused. Discuss large features with the maintainer before
  starting; an official WFS issue tracker is not configured yet.
- Reuse shared UI helpers in `src/ui/mod.rs` and `src/ui/widgets.rs`.
- Match surrounding formatting. Inspect `cargo fmt --check`; avoid unrelated
  reformatting in an existing file.
- Prefer existing dependencies. Explain any added dependency and include
  `Cargo.lock` when dependency resolution changes.
- Add a focused regression check for behavior changes when practical.
- Keep application updates disabled until the official WFS repository is agreed
  and configured. Do not invent repository, download or support URLs.
- Preserve legacy profile, backup and link compatibility unless migration is
  explicitly part of the change.

## UI and playback validation

Run the app and exercise the affected flow. Build success alone does not verify
rendering, playback or interaction.

For visible changes, include screenshots with the current WeTube Stream branding
and credit **by WFS Project**. Check dark and light themes, keyboard interaction,
text contrast, a small desktop window, and interface scaling. Verify that controls
and long labels remain usable. For playback changes, record the video, backend,
quality, audio/caption state and whether libmpv was available.

Manual UI checklist for theme, menu and layout changes:

- **Appearance and theme persistence:** switch between Light, Dark and Follow
  system from both the top-right Appearance menu and Settings → General. Verify
  the selection stays in sync, persists across restart, updates all open tabs
  and back/forward history without stale colors, and reacts to OS theme changes
  when Follow system is active.
- **Shared menus:** check Appearance, account, video actions and Settings
  dropdowns (including long Region/Language lists) for `Up`/`Down`/`Home`/`End`
  navigation, `Enter`/`Space` activation, `Escape` focus restoration, `Tab`
  traversal, selected-item scroll visibility, outside click not stealing target
  focus, and no leaked playback shortcuts while open.
- **Small window (`720x480`) and `125%` scale:** check top bar, Downloads
  popover, Settings, History (visual and `Tab` order), Subscriptions, Playlist,
  Channel, Watch/Theater, Shorts (including overlay comments above video),
  modals and toasts.
- **PiP & Miniplayer:** toggle Picture-in-Picture (`Shift+O` or player/miniplayer
  button), verify miniplayer hides while PiP is open, resize PiP window, open
  Player settings inside PiP without clipping, toggle Audio-only stage in both
  PiP and miniplayer without stuck `2x >>` badge, test PiP keyboard shortcuts,
  Return to Watch, and miniplayer click-to-seek / mute.
- **Watch Pro & Library Pro:** test Focus/Zen mode (`Z`), searchable Transcript
  panel, timestamp Notes/Bookmarks (`B`, seekbar pins, Library jump, delete,
  Markdown copy, backup export/import), Chapters copy, Home Continue watching shelf + dismiss/hide,
  History Watch insights card, Subscriptions feed search, duration filter
  (`<5m`/`5–20m`/`>20m`) & Play queue, Queue Reverse/Dedup, A–B clip exporter
  (requires yt-dlp & FFmpeg), Channel Play latest/audio, Search filter count +
  Playlist Shuffle/Play audio & Dedup, Studio Rotate/Mirror/Zoom, Mono/Balance
  audio, Podcast compressor, Silence skipper, Audio output device picker, Live
  jump-to-live button, local subtitle import (`.srt`/`.vtt`/`.ass`), break
  reminder, offline playback from Downloads + storage counter, 12-week History
  activity heatmap, Library notes search/tag filter & global Markdown export,
  frame stepping (`,`/`.`), Audio/Subtitle sync, Dual CC subtitles,
  Chapter Loop, Transcript quote copy & TXT/SRT/MD export, Note tags
  (`Key`/`Quote`/`Code`), Queue Reverse/Dedup/Undo Clear, DeArrow title toggle,
  Incognito mode (`Ctrl+Shift+N`), OLED pure black, High contrast & Reduce motion
  options, Pinned tabs + clickable mute indicator, Settings → General UI
  language switcher (10 languages), Maintenance & diagnostics (Optimize DB,
  scheduled auto-backup, redacted diagnostic report, OBS `now_playing.json`,
  cache clearers & DB size), Deep-Link v2 (`queue`/`pip`/`audio`/`search`/
  `clip`), Tab session restore, Pro Video controls (Zoom Pan, Sharpen, HDR tone
  mapping, queue pre-buffering), and Windows desktop integration (System Tray,
  Global media keys, Taskbar download progress).

Use a separate profile for experiments. Example on Windows:

```powershell
$env:WETUBE_STREAM_DATA_DIR = "$PWD\target\dev-profile"
cargo run --locked
```

## Reporting bugs

Use the maintainer's agreed project channel until the official WFS tracker exists.
Do not send fork-specific reports to the upstream project.

Include:

- Version from Settings > About, OS, GPU and graphics driver when relevant.
- Steps to reproduce, expected result and observed result.
- Video URL, playback backend and Stats for nerds (Shift+I) for playback failures.
- Relevant error text and screenshots, with account details and local paths redacted.

Never attach cookies, access tokens, account credentials or a full profile database.

## Pull requests

Use the [PR template](.github/pull_request_template.md). Describe the problem,
resulting behavior, validation and remaining limits. Link an issue only when one
exists. Check workflow results for the target repository; do not claim checks
passed if they were not run.

Changes must not add undisclosed telemetry or send account data to new destinations.
Do not submit obfuscated code or unrelated rewrites.

## License and attribution

Contributions use the project's [MIT License](LICENSE). Keep existing copyright
notices, vendor notices and third-party licenses. WFS Project credit does not
replace Avaneesh Inamdar's original copyright or dependency attribution. See
[third-party notes](docs/THIRD_PARTY.md) when changing packaged components.

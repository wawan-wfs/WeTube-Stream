# Third-party components and attribution

WeTube Stream by WFS Project is derived from
[Stream Tube by Avaneesh Inamdar](https://github.com/Avaneesh-Inamdar/Stream-Tube-Desktop).
Both copyright notices are retained in the root [MIT license](../LICENSE).

The root MIT license covers project source; it does not relicense dependencies
or external tools.

| Component | Source and license information | Use in this project |
| --- | --- | --- |
| Rust crates | Exact versions in [Cargo.lock](../Cargo.lock); each crate retains its published license | Linked application dependencies |
| GPUI Windows backend patch | [Vendor notes](../vendor/gpui-pre-windows/PATCHES.md) and notices in that directory | Right-to-left text fix |
| yt-dlp EJS solver | [yt-dlp/ejs](https://github.com/yt-dlp/ejs); embedded files carry `SPDX-License-Identifier: Unlicense` | Scripts in `third_party/ejs/` |
| libmpv | [mpv copyright information](https://github.com/mpv-player/mpv/blob/master/Copyright); exact terms depend on build configuration and linked libraries | Runtime playback library, bundled by Windows/AppImage packaging |
| Vulkan loader | [Khronos Vulkan-Loader](https://github.com/KhronosGroup/Vulkan-Loader); preserve the pinned source's `LICENSE.txt` | Windows fallback loader; packaging copies its license |
| yt-dlp | [License information](https://github.com/yt-dlp/yt-dlp#license); executable builds may include separately licensed components | Optional downloaded/installed tool |
| FFmpeg | [Legal information](https://ffmpeg.org/legal.html); terms depend on build configuration | Optional downloaded/installed tool |

SponsorBlock, DeArrow, Return YouTube Dislike and the annotation archive are
external integrations. Their service terms and attribution remain independent
of this repository's license.

Before distributing binaries, review licenses of the exact libmpv, FFmpeg and
other builds being shipped, and include required notices and source availability
information. Existing packaging is not a complete third-party license inventory.

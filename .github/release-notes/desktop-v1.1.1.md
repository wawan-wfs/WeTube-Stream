## WeTube Stream Desktop 1.1.1

Independent **Desktop** release (`desktop-v1.1.1`) for **Windows (x64 & ARM64)**, **Linux**, and **macOS** — now shipping native **Windows ARM64** builds alongside x64.

---

### Highlights
- **Native Windows ARM64 support:** adds `WeTubeStream-1.1.1-windows-arm64-setup.exe` and `WeTubeStream-1.1.1-windows-arm64-portable.zip` built on `windows-11-arm` with native `aarch64` `libmpv-2.dll` and Khronos Vulkan Loader.
- **Includes all Desktop 1.1.0 improvements:** queue exhaustion autoplay, account-synced Home & Explore chips (incl. Hype via `FEhype_leaderboard`), inline comment replies, and split `desktop-v*` / `mobile-v*` release tracks.

---

### Downloads (12 Desktop Packages + `SHA256SUMS.txt`)
| Platform | Package File | Type |
|---|---|---|
| Windows x64 | `WeTubeStream-1.1.1-windows-x64-setup.exe` | Installer (x64, recommended) |
| Windows x64 | `WeTubeStream-1.1.1-windows-x64-portable.zip` | Portable ZIP (x64) |
| Windows ARM64 | `WeTubeStream-1.1.1-windows-arm64-setup.exe` | Installer (ARM64) |
| Windows ARM64 | `WeTubeStream-1.1.1-windows-arm64-portable.zip` | Portable ZIP (ARM64) |
| Linux x64 | `WeTubeStream-1.1.1-linux-x86_64.AppImage` | AppImage (universal Linux) |
| Linux x64 | `wetube-stream_1.1.1_amd64.deb` | Debian / Ubuntu package |
| Linux x64 | `wetube-stream-1.1.1.x86_64.rpm` | Fedora / RHEL / openSUSE package |
| Linux x64 | `WeTubeStream-1.1.1-linux-x86_64-portable.tar.gz` | Portable tarball |
| macOS Apple Silicon (ARM64) | `WeTubeStream-1.1.1-macos-arm64.dmg` | Disk Image (M1/M2/M3/M4) |
| macOS Apple Silicon (ARM64) | `WeTubeStream-1.1.1-macos-arm64-portable.zip` | Portable `.app` archive |
| macOS Intel (`x86_64`) | `WeTubeStream-1.1.1-macos-x86_64.dmg` | Disk Image (Intel Mac) |
| macOS Intel (`x86_64`) | `WeTubeStream-1.1.1-macos-x86_64-portable.zip` | Portable `.app` archive |

---

### Integrity Notes
- Verify checksums against `SHA256SUMS.txt` (`sha256sum -c SHA256SUMS.txt`, `shasum -a 256 -c SHA256SUMS.txt`, or `Get-FileHash <file> -Algorithm SHA256`).
- Build provenance attestation: `gh attestation verify <file> --repo wawan-wfs/WeTube-Stream`.
- macOS builds use ad-hoc code signing.

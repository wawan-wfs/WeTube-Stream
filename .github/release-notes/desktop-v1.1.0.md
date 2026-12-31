## WeTube Stream Desktop 1.1.0

Independent **Desktop** release (`desktop-v1.1.0`) for **Windows**, **Linux**, and **macOS**.

---

### Highlights
- **Queue exhaustion autoplay:** when the playback queue finishes, Desktop now clears the finished queue, fetches related recommendations via `watch_next` if needed, and seamlessly continues playing both on the Watch page and in the background.
- **Account-synced Home & Explore chips (incl. Hype):** extracts personalized YouTube Home filter chips (`home_with_chips()`), routes Music / Hype / Gaming / custom chips through the connected account before falling back to anonymous browse, and uses the working `FEhype_leaderboard` endpoint for **Hype**.
- **Inline comment replies:** replying to a comment places the reply composer directly underneath that comment instead of duplicating a top composer box.
- **Split Desktop & Mobile release tracks:** Desktop now ships under `desktop-v*` tags and its updater ignores `mobile-v*` / `android-v*` releases so Desktop and Android can evolve independently.

---

### Downloads (12 Desktop Packages + `SHA256SUMS.txt`)
| Platform | Package File | Type |
|---|---|---|
| Windows x64 | `WeTubeStream-1.1.0-windows-x64-setup.exe` | Installer (recommended) |
| Windows x64 | `WeTubeStream-1.1.0-windows-x64-portable.zip` | Portable ZIP |
| Windows ARM64 | `WeTubeStream-1.1.0-windows-arm64-setup.exe` | Installer (ARM64) |
| Windows ARM64 | `WeTubeStream-1.1.0-windows-arm64-portable.zip` | Portable ZIP (ARM64) |
| Linux x64 | `WeTubeStream-1.1.0-linux-x86_64.AppImage` | AppImage (universal Linux) |
| Linux x64 | `wetube-stream_1.1.0_amd64.deb` | Debian / Ubuntu package |
| Linux x64 | `wetube-stream-1.1.0.x86_64.rpm` | Fedora / RHEL / openSUSE package |
| Linux x64 | `WeTubeStream-1.1.0-linux-x86_64-portable.tar.gz` | Portable tarball |
| macOS Apple Silicon (ARM64) | `WeTubeStream-1.1.0-macos-arm64.dmg` | Disk Image (M1/M2/M3/M4) |
| macOS Apple Silicon (ARM64) | `WeTubeStream-1.1.0-macos-arm64-portable.zip` | Portable `.app` archive |
| macOS Intel (`x86_64`) | `WeTubeStream-1.1.0-macos-x86_64.dmg` | Disk Image (Intel Mac) |
| macOS Intel (`x86_64`) | `WeTubeStream-1.1.0-macos-x86_64-portable.zip` | Portable `.app` archive |

---

### Integrity Notes
- Verify checksums against `SHA256SUMS.txt` (`sha256sum -c SHA256SUMS.txt`, `shasum -a 256 -c SHA256SUMS.txt`, or `Get-FileHash <file> -Algorithm SHA256`).
- Build provenance attestation: `gh attestation verify <file> --repo wawan-wfs/WeTube-Stream`.
- macOS builds use ad-hoc code signing.

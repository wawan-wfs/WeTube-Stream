## WeTube Stream Android 1.1.0

Independent **Android** release (`mobile-v1.1.0`) for **phones**, **tablets**, and **Android Auto** (`versionCode = 9`).

---

### Highlights
- **Queue exhaustion autoplay:** seamlessly advances to recommended related videos (fetching online recommendations when needed) and unplayed local music tracks when Repeat is OFF, while avoiding Shorts, upcoming streams, and recent repeats.
- **Faster Home category tabs:** prefetches top category tabs in the background after Home (`All`) loads so switching to Music, Hype, Gaming, or News feels instant.
- **Account-synced Home & Explore chips (incl. Hype):** extracts personalized YouTube Home filter chips from the connected account, routes chip tabs through authenticated browse before anonymous fallback, and fixes **Hype** loading using `FEhype_leaderboard`.
- **Search suggestion icons fixed:** local search history rows show a history clock icon while live YouTube autocomplete suggestions show a search magnifying glass icon.
- **YouTube-style comment & reply composer:** top-level comment composer stays docked at the bottom of the Comments sheet (Watch & Shorts), and tapping **Reply** moves an auto-focused, highlighted composer directly beneath the target comment with smooth auto-scroll.
- **Reliable background pause & resume recovery:** handles idle player states, audio focus interruptions from other apps, expired YouTube stream URLs, and MediaSession play commands from notifications, lock screen, Bluetooth, and widgets.
- **Split Desktop & Mobile release tracks:** Android now ships under `mobile-v*` / `android-v*` tags and its updater ignores `desktop-v*` releases so Mobile and Desktop can update independently.

---

### Downloads (4 Android APKs + `SHA256SUMS.txt`)
| ABI | Package File | Best For |
|---|---|---|
| `arm64-v8a` | `WeTubeStream-1.1.0-android-arm64-v8a.apk` | Most modern phones (recommended) |
| `armeabi-v7a` | `WeTubeStream-1.1.0-android-armeabi-v7a.apk` | Older 32-bit ARM devices |
| `x86_64` | `WeTubeStream-1.1.0-android-x86_64.apk` | Emulators & ChromeOS |
| Universal | `WeTubeStream-1.1.0-android-universal.apk` | All ABIs combined |

Android **8.0 (API 26)** or later is required. APKs are signed with the permanent WFS Project release key so existing installations upgrade in place.

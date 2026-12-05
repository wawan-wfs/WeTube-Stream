#!/bin/bash
set -euo pipefail

cd "$(dirname "$0")/../.."

if [[ $(uname -s) != Darwin ]]; then
    echo "Build the app on macOS with Xcode installed." >&2
    exit 1
fi

TARGET_TRIPLE="${1:-}"
OUTPUT_ROOT="${2:-$PWD/dist/macos}"

if [[ -n "$TARGET_TRIPLE" ]]; then
    cargo build --release --locked --target "$TARGET_TRIPLE" >&2
    case "$TARGET_TRIPLE" in
        aarch64-apple-darwin) ARCH_LABEL="arm64" ;;
        x86_64-apple-darwin) ARCH_LABEL="x86_64" ;;
        *) ARCH_LABEL="$TARGET_TRIPLE" ;;
    esac
    target_sub="$TARGET_TRIPLE/release"
else
    cargo build --release --locked >&2
    ARCH_LABEL=$(uname -m)
    target_sub="release"
fi

version=$(grep -m1 '^version' Cargo.toml | cut -d'"' -f2)
test -n "$version"
target_dir=$(cargo metadata --format-version 1 --no-deps --locked | plutil -extract target_directory raw -o - -)
binary="$target_dir/$target_sub/wetube-stream"
test -x "$binary"
actual_archs=$(lipo -archs "$binary")
echo "Built binary architectures: $actual_archs (expected $ARCH_LABEL)" >&2
test "$actual_archs" = "$ARCH_LABEL"

minimum_system=$(xcrun vtool -show-build "$binary" | awk '$1 == "minos" { print $2 }')
minimum_system="${minimum_system:-13.0}"

mkdir -p "$OUTPUT_ROOT"
OUTPUT_ROOT=$(cd "$OUTPUT_ROOT" && pwd -P)
stage=$(mktemp -d "$OUTPUT_ROOT/stage-${version}-${ARCH_LABEL}.XXXXXXXX")
app="$stage/WeTube Stream.app"
iconset="$stage/WeTubeStream.iconset"
mkdir -p "$app/Contents/MacOS" "$app/Contents/Resources" "$iconset"

install -m 755 "$binary" "$app/Contents/MacOS/wetube-stream"
strip "$app/Contents/MacOS/wetube-stream" || true
install -m 644 LICENSE "$app/Contents/Resources/LICENSE"

for size in 16 32 128 256; do
    sips -z "$size" "$size" assets/logo.png --out "$iconset/icon_${size}x${size}.png" >/dev/null
    double=$((size * 2))
    sips -z "$double" "$double" assets/logo.png --out "$iconset/icon_${size}x${size}@2x.png" >/dev/null
done
iconutil -c icns "$iconset" -o "$app/Contents/Resources/WeTubeStream.icns"
rm -r "$iconset"

cat > "$app/Contents/Info.plist" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "https://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>CFBundleExecutable</key>
    <string>wetube-stream</string>
    <key>CFBundleIconFile</key>
    <string>WeTubeStream.icns</string>
    <key>CFBundleIdentifier</key>
    <string>org.wfsproject.WeTubeStream</string>
    <key>CFBundleName</key>
    <string>WeTube Stream</string>
    <key>CFBundleDisplayName</key>
    <string>WeTube Stream</string>
    <key>CFBundlePackageType</key>
    <string>APPL</string>
    <key>CFBundleShortVersionString</key>
    <string>${version%%-*}</string>
    <key>CFBundleVersion</key>
    <string>${version%%-*}</string>
    <key>LSMinimumSystemVersion</key>
    <string>$minimum_system</string>
    <key>LSApplicationCategoryType</key>
    <string>public.app-category.entertainment</string>
    <key>NSHighResolutionCapable</key>
    <true/>
    <key>CFBundleURLTypes</key>
    <array>
        <dict>
            <key>CFBundleTypeRole</key>
            <string>Viewer</string>
            <key>CFBundleURLName</key>
            <string>org.wfsproject.WeTubeStream.link</string>
            <key>CFBundleURLSchemes</key>
            <array>
                <string>wetube-stream</string>
                <string>streamtube</string>
            </array>
        </dict>
    </array>
</dict>
</plist>
EOF

plutil -lint "$app/Contents/Info.plist" >&2
codesign --force --sign - "$app" >&2
codesign --verify --strict "$app" >&2

portable_zip="$OUTPUT_ROOT/WeTubeStream-${version}-macos-${ARCH_LABEL}-portable.zip"
dmg_out="$OUTPUT_ROOT/WeTubeStream-${version}-macos-${ARCH_LABEL}.dmg"
rm -f "$portable_zip" "$dmg_out"

ditto -c -k --sequesterRsrc --keepParent "$app" "$portable_zip"

dmg_src="$stage/dmg-root"
mkdir -p "$dmg_src"
cp -R "$app" "$dmg_src/WeTube Stream.app"
ln -s /Applications "$dmg_src/Applications"
for attempt in 1 2 3; do
    if hdiutil create -volname "WeTube Stream $version" -srcfolder "$dmg_src" -ov -format UDZO "$dmg_out" >/dev/null; then
        break
    fi
    if [[ "$attempt" -eq 3 ]]; then
        echo "hdiutil create failed after 3 attempts" >&2
        exit 1
    fi
    sleep 2
done

rm -rf "$stage"
printf 'PORTABLE_ZIP=%s\nDMG=%s\n' "$portable_zip" "$dmg_out"

#!/bin/sh
# Installs WeTube Stream for the current user (no root needed).
# Usage: ./install.sh            install
#        ./install.sh --uninstall remove
set -e
here="$(cd "$(dirname "$0")" && pwd)"
bin="$HOME/.local/bin"
apps="${XDG_DATA_HOME:-$HOME/.local/share}/applications"
icons="${XDG_DATA_HOME:-$HOME/.local/share}/icons/hicolor/256x256/apps"

if [ "$1" = "--uninstall" ]; then
    rm -f "$bin/wetube-stream" "$apps/wetube-stream.desktop" "$icons/wetube-stream.png"
    echo "WeTube Stream removed. Your saved history and settings were kept."
    exit 0
fi

mkdir -p "$bin" "$apps" "$icons"
install -m 755 "$here/wetube-stream" "$bin/wetube-stream"
install -m 644 "$here/wetube-stream.png" "$icons/wetube-stream.png"
sed "s|^Exec=wetube-stream|Exec=$bin/wetube-stream|" "$here/wetube-stream.desktop" > "$apps/wetube-stream.desktop"
command -v update-desktop-database >/dev/null 2>&1 && update-desktop-database "$apps" >/dev/null 2>&1 || true
# wetube-stream:// links (the browser userscript) open the app
command -v xdg-mime >/dev/null 2>&1 && xdg-mime default wetube-stream.desktop x-scheme-handler/wetube-stream >/dev/null 2>&1 || true

echo "WeTube Stream installed to $bin/wetube-stream"
if ! ldconfig -p 2>/dev/null | grep -q "libmpv\.so"; then
    echo
    echo "WeTube Stream plays video through libmpv, which isn't installed yet:"
    echo "  Debian/Ubuntu:  sudo apt install libmpv2   (Ubuntu 22.04: libmpv1)"
    echo "  Fedora:         sudo dnf install mpv-libs"
    echo "  Arch:           sudo pacman -S mpv"
fi
echo "Downloads above 360p use yt-dlp and FFmpeg. Install them with your package manager,"
echo "or let WeTube Stream fetch them (Settings -> Downloads)."

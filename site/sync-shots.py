"""Converts docs/screenshots/*.png into site/public/img/*.jpg (web size) and writes src/shots.json
(real pixel sizes, so <img width/height> match and the page never shifts).
Needs Pillow:  pip install pillow.   Run via:  node site/refresh.mjs
"""
import json
import sys
from pathlib import Path

from PIL import Image

root = Path(__file__).resolve().parent
src = root.parent / "docs" / "screenshots"
dst = root / "public" / "img"
dst.mkdir(parents=True, exist_ok=True)


def max_width(name: str, w: int, h: int) -> int:
    if name.startswith("tablet"):
        return 900 if h > w else 1400
    if name.startswith("desktop"):
        return 1400
    return 540


dims = {}
for png in sorted(src.glob("*.png")):
    name = png.stem
    im = Image.open(png).convert("RGB")
    w, h = im.size
    mw = max_width(name, w, h)
    if w > mw:
        im = im.resize((mw, round(h * mw / w)), Image.LANCZOS)
    out = dst / f"{name}.jpg"
    im.save(out, "JPEG", quality=82, optimize=True, progressive=True)
    dims[name] = list(im.size)
    print(f"{name}: {w}x{h} -> {im.size[0]}x{im.size[1]} ({out.stat().st_size // 1024} KB)")

(root / "src" / "shots.json").write_text(json.dumps(dims, indent=2, sort_keys=True) + "\n", encoding="utf-8")
print(f"{len(dims)} screenshots synced")

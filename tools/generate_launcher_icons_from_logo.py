"""Turn the supplied Mutqin "M" logo into Android launcher assets.

The artwork arrives as a square with its own navy rounded border baked in. An
adaptive icon is masked by the launcher, so keeping that border would draw a
second, mismatched frame inside the launcher's shape. This crops to the glyph
itself and rebuilds every layer from scratch:

  * assets/logo.png                      the master, ivory ground
  * mipmap-*/ic_launcher.png             legacy square, launcher rounds it
  * mipmap-*/ic_launcher_round.png       legacy round, circular crop
  * mipmap-*/ic_launcher_foreground.png  adaptive foreground, transparent
  * mipmap-*/ic_launcher_monochrome.png  themed icon, white silhouette

Run from the project root:  python tools/generate_launcher_icons_from_logo.py
"""

from __future__ import annotations

from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
SOURCE = Path(
    ".cloud-attachments/"
    "7d8667558d3309a5d79d0a65bb7ce38a09d5d740c01caced21de7e518327423c.webp"
)
IVORY = (247, 244, 237)
RES = ROOT / "app" / "src" / "main" / "res"

# 108 dp adaptive foreground at each density.
FOREGROUND_DP = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}
# Legacy launcher bitmaps.
LEGACY_DP = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}


def is_teal(r: int, g: int, b: int) -> bool:
    """The left half of the M is teal; the border and the right half are navy."""
    return max(r, g, b) - min(r, g, b) > 60 and g > r


def is_glyph(r: int, g: int, b: int) -> bool:
    """Teal has saturation; the navy half is dark. The ivory ground is neither."""
    high, low = max(r, g, b), min(r, g, b)
    return (high - low > 40 and high > 70) or high < 90


def glyph_box(image: Image.Image) -> tuple[int, int, int, int]:
    """Bounding box of the M, ignoring the artwork's own navy border.

    A colour mask cannot separate the M's navy half from the border, but the
    teal half is unique to the glyph. Its left edge and its top/bottom give the
    M's extent, and the M is symmetric about the artwork's centre line, so the
    navy half is the mirror of the teal one. Nothing navy is ever measured, so
    the border's rounded corners cannot leak in.
    """
    w, h = image.size
    px = image.load()
    left, top, bottom = 10**9, 10**9, -1
    for y in range(h):
        for x in range(w):
            if is_teal(*px[x, y]):
                left = min(left, x)
                top = min(top, y)
                bottom = max(bottom, y)
    if bottom < 0:
        raise SystemExit("no teal pixels found in the artwork")
    centre = w / 2.0
    right = int(round(centre + (centre - left)))
    return (left, top, right + 1, bottom + 1)


def glyph(image: Image.Image, box: tuple[int, int, int, int]) -> Image.Image:
    """The M on a transparent ground, trimmed to its own pixels."""
    cut = image.crop(box).convert("RGBA")
    px = cut.load()
    for y in range(cut.height):
        for x in range(cut.width):
            r, g, b, _ = px[x, y]
            px[x, y] = (r, g, b, 255 if is_glyph(r, g, b) else 0)
    return cut


def silhouette(mark: Image.Image) -> Image.Image:
    """The M as a solid white shape, for the monochrome layer."""
    out = mark.copy()
    px = out.load()
    for y in range(out.height):
        for x in range(out.width):
            px[x, y] = (255, 255, 255, px[x, y][3])
    return out


def fit(mark: Image.Image, size: int, fraction: float, background):
    """Centre the mark on a square canvas at `fraction` of its side."""
    side = max(1, int(size * fraction))
    scaled = mark.resize((side, side), Image.LANCZOS)
    canvas = Image.new("RGBA", (size, size), background)
    offset = (size - side) // 2
    canvas.alpha_composite(scaled, (offset, offset))
    return canvas


def main() -> None:
    source = Image.open(ROOT / SOURCE).convert("RGB")
    box = glyph_box(source)
    mark = glyph(source, box)
    white = silhouette(mark)

    # assets/logo.png is the artwork as supplied: it is the brand mark, and the
    # in-app logo keeps its own border. Only the launcher layers are rebuilt.
    (ROOT / "assets").mkdir(exist_ok=True)
    source.save(ROOT / "assets" / "logo.png", optimize=True)

    for density, dp in LEGACY_DP.items():
        folder = RES / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        # Supersample then downscale: the M's curves alias badly at 48 px.
        square = fit(mark, dp * 4, 0.78, IVORY + (255,)).resize((dp, dp), Image.LANCZOS)
        square.convert("RGB").save(folder / "ic_launcher.png", optimize=True)

        round_big = fit(mark, dp * 4, 0.70, IVORY + (255,))
        mask = Image.new("L", (dp * 4, dp * 4), 0)
        ImageDraw.Draw(mask).ellipse((0, 0, dp * 4 - 1, dp * 4 - 1), fill=255)
        round_icon = Image.new("RGBA", (dp * 4, dp * 4), IVORY + (0,))
        round_icon.paste(round_big, (0, 0), mask)
        round_icon.resize((dp, dp), Image.LANCZOS).save(
            folder / "ic_launcher_round.png", optimize=True
        )

    for density, dp in FOREGROUND_DP.items():
        folder = RES / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        # 0.62 of 108 dp keeps the mark inside the 66 dp safe circle.
        fit(mark, dp, 0.62, (0, 0, 0, 0)).save(
            folder / "ic_launcher_foreground.png", optimize=True
        )
        fit(white, dp, 0.62, (0, 0, 0, 0)).save(
            folder / "ic_launcher_monochrome.png", optimize=True
        )

    print(f"glyph box: {box}, mark: {mark.size}")
    print("wrote assets/logo.png and", len(LEGACY_DP) * 4, "icon bitmaps")


if __name__ == "__main__":
    main()

"""Turn the supplied Memmu artwork (flat teal mark on black) into a transparent PNG.

The source is a JPEG-ish webp with a solid black field, so the alpha channel can
be recovered by luminance: the mark is bright teal and the background is black.
Keeping the script in the repo means the asset can be regenerated from a new
export instead of hand-editing pixels.
"""

from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "public" / "brand" / "memmu-source.webp"
TARGET = ROOT / "public" / "brand" / "memmu.png"

image = Image.open(SOURCE).convert("RGBA")
pixels = image.load()
width, height = image.size

for y in range(height):
    for x in range(width):
        r, g, b, _ = pixels[x, y]
        # Black field -> transparent. Anything with real luminance stays opaque;
        # the narrow ramp keeps the antialiased edge from turning into a fringe.
        alpha = max(r, g, b)
        if alpha < 24:
            pixels[x, y] = (0, 0, 0, 0)
        elif alpha < 110:
            pixels[x, y] = (r, g, b, int((alpha - 24) * 255 / 86))
        else:
            pixels[x, y] = (r, g, b, 255)

# 512px is enough for the largest use on the site (a 132px mascot at 3x DPR)
# and keeps the file small; the source export stays next to it for re-cropping.
image.thumbnail((512, 512), Image.LANCZOS)
image.save(TARGET, optimize=True)
print(f"wrote {TARGET} {image.size[0]}x{image.size[1]}")

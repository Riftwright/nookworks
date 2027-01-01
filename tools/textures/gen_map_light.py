"""The light on a map ahead of one's own marker (client/MapLight). Original pixel art. Deterministic.

- misc/map_light.png, 80 px: from the middle of its left edge to the right, two pixels of it to one of the map's, so that its
  sides stay smooth whichever way it is turned. Pale at the marker, amber further out and along its sides, by which it shows
  on sand and snow too; it thins out towards its end.

Run from the repo root:  python tools/textures/gen_map_light.py
"""
import math
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "src/main/resources/assets/nookworks/textures/misc/map_light.png"

SIDE, FINE = 40, 2  # MapLight.SIDE, in the map's pixels, and how many of the picture's to one of them
REACH, SPREAD = 36.0, 24.0  # how far it goes, and how many degrees to each side
NEAR, FAR, SIDES = (255, 244, 190), (255, 206, 70), (225, 140, 25)
STRENGTH = 0.85


def ease(low, high, v):
    t = max(0.0, min(1.0, (v - low) / (high - low)))
    return t * t * (3 - 2 * t)


def mix(a, b, t):
    return tuple(a[i] + (b[i] - a[i]) * t for i in range(3))


def light():
    img = Image.new("RGBA", (SIDE * FINE, SIDE * FINE), (0, 0, 0, 0))
    for y in range(img.height):
        for x in range(img.width):
            u, v = (x + 0.5) / FINE, (y + 0.5) / FINE - SIDE / 2
            far, off = math.hypot(u, v), abs(math.degrees(math.atan2(v, u)))
            if far < REACH and off < SPREAD:
                colour = mix(mix(NEAR, FAR, ease(0, REACH / 2, far)), SIDES, ease(10, SPREAD, off))
                strength = STRENGTH * (1 - (far / REACH) ** 1.6) * (1 - ease(SPREAD - 3, SPREAD, off))
                img.putpixel((x, y), tuple(round(c) for c in colour) + (round(255 * strength),))
    return img


if __name__ == "__main__":
    light().save(OUT)
    print(OUT.relative_to(ROOT).as_posix())

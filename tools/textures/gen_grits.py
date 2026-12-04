"""Deepslate Gravel, Nether Grit, End Gravel and Basalt Gravel: what the Crusher makes of cobbled deepslate,
netherrack, End Stone and basalt, for the Sifter.
All original pixel art, drawn from scratch. Deterministic.

Drawn again 2026-12-02 (the user: these four alone looked rough beside the rest). What was wrong, seen beside the
ground they lie among: sixty colours a tile where a block of loose ground has six to eight; the bed between the
pebbles a near-black (or, in End Gravel, an olive) speck at every crack, so the tile was salt and pepper; pixel noise
on top of that. Now each is seven colours - a gap, a shadow, the stone, its lit side, a highlight, and a chip of
another tint with its own lit pixel - set down as small pebbles: a pebble is one tone, a step lighter at the pixel
nearest the light (top left) and a step darker where its lower right edge meets the next, with a gap only where its
corner does. No texkit pass: its cluster and pixel noise is what made these busy, and the shades here are already a
ramp of one hue. Pebbles differ a little in size and never share a tone with the pebble beside them, and of a hundred
and fifty layouts the evenest is kept (unevenness()): a bar or a blotch in one tile shows the repeat on a wall.

Run from the repo root:  python tools/textures/gen_grits.py
"""
import random
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
BLOCK = ROOT / "src/main/resources/assets/nookworks/textures/block"

# gap, shadow, the stone, its lit side, highlight; then the chip of another tint: its body and its lit pixel.
# Each sits by its parent's brightness (deepslate, netherrack, End Stone) as gravel sits by stone; Basalt Gravel stays
# the darkest and neutral where Deepslate Gravel is blue-grey, with a paler grey chip as basalt's own streaks are.
PALETTES = {
    "deepslate_gravel": [(50, 50, 58), (62, 62, 70), (75, 75, 82), (90, 90, 95), (107, 107, 110), (92, 88, 86), (110, 106, 102)],
    "nether_grit": [(62, 20, 25), (80, 27, 30), (98, 37, 38), (114, 48, 46), (132, 63, 57), (118, 62, 56), (140, 80, 70)],
    "end_gravel": [(180, 174, 124), (199, 194, 139), (215, 215, 150), (228, 231, 166), (241, 245, 185), (206, 210, 162), (224, 228, 180)],
    "basalt_gravel": [(30, 30, 35), (42, 42, 47), (55, 55, 60), (70, 70, 74), (88, 88, 91), (82, 82, 86), (102, 102, 105)],
}
PEBBLES = 50
LAYOUTS = 150


def _wrap(d):
    return (d + 8) % 16 - 8


def _spread(rng, n, candidates=4):
    """n points over the tile, wrapping at its edges, apart but not in a lattice: each the farthest from those already
    placed of four random tries (with a dozen tries they stood in rows, and so did the pebbles' lit corners)."""
    points = [(rng.uniform(0, 16), rng.uniform(0, 16))]
    while len(points) < n:
        tries = [(rng.uniform(0, 16), rng.uniform(0, 16)) for _ in range(candidates)]
        points.append(max(tries, key=lambda p: min(_wrap(p[0] - q[0]) ** 2 + _wrap(p[1] - q[1]) ** 2 for q in points)))
    return points


def grit(pal, seed, other=0.11, pale=0.22, dark=0.2, gap=0.4):
    """One layout: fifty pebbles of four to six pixels, packed so they touch - each pixel belongs to the pebble nearest
    it (some drawn out long, some across, some a little bigger). Wraps at the edges."""
    rng = random.Random(seed)
    stones = [(x, y, rng.uniform(0.78, 1.28), 0.85 + 0.45 * rng.random() ** 1.5) for x, y in _spread(rng, PEBBLES)]

    def owner(x, y):
        def reach(k):
            px, py, stretch, size = stones[k]
            return ((_wrap(x + 0.5 - px) / stretch) ** 2 + (_wrap(y + 0.5 - py) * stretch) ** 2) / size ** 2
        return min(range(len(stones)), key=reach)

    cell = {(x, y): owner(x, y) for y in range(16) for x in range(16)}
    members = {}
    for (x, y), k in cell.items():
        members.setdefault(k, []).append((x, y))
    # a pebble's tone is not its neighbours': like tones side by side run together into blotches a tile wide
    beside = {k: set() for k in members}
    for (x, y), k in cell.items():
        for q in (cell[((x + 1) % 16, y)], cell[(x, (y + 1) % 16)]):
            if q != k:
                beside[k].add(q)
                beside[q].add(k)
    kinds = {}
    img = Image.new("RGBA", (16, 16))
    for k, pixels in sorted(members.items()):
        px, py, _, _ = stones[k]
        offs = {p: (_wrap(p[0] + 0.5 - px), _wrap(p[1] + 0.5 - py)) for p in pixels}
        cx = sum(o[0] for o in offs.values()) / len(offs)
        cy = sum(o[1] for o in offs.values()) / len(offs)
        lean = {p: -(o[0] - cx) - (o[1] - cy) for p, o in offs.items()}  # towards the light, top left
        for _ in range(4):
            roll = rng.random()
            kind = "other" if roll < other else "pale" if roll < other + pale else "dark" if roll < other + pale + dark else "mid"
            near = [kinds[q] for q in beside[k] if q in kinds]
            if near.count(kind) <= (1 if kind == "mid" else 0):
                break
        kinds[k] = kind
        base = {"other": 2, "pale": 3, "dark": 1, "mid": 2}[kind]
        by_light = sorted(pixels, key=lambda p: -lean[p])
        # not every pebble catches the light, and not always at its very corner: all alike, they made a weave
        lit = None if rng.random() > 0.8 else by_light[0] if len(pixels) < 4 or rng.random() < 0.65 else by_light[1]
        shaded = rng.random() < 0.7
        for p in pixels:
            x, y = p
            under = cell[(x, (y + 1) % 16)] != k
            right = cell[((x + 1) % 16, y)] != k
            level = base
            if len(pixels) > 1 and p == lit:
                level = base + 1
            elif len(pixels) > 4 and lean[p] > 1.0:
                level = base + (1 if rng.random() < 0.6 else 0)
            elif under and right and len(pixels) > 2 and shaded:
                level = 0 if rng.random() < gap else base - 1
            elif (under or right) and lean[p] < -0.6 and shaded:
                level = base - 1
            level = max(0, min(4, level))
            if kind == "other" and level >= 2:
                colour = pal[6] if level > 2 else pal[5]
            else:
                colour = pal[level]
            img.putpixel(p, colour + (255,))
    return img


def _lum(c):
    return 0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]


def unevenness(img):
    """How much of the tile's contrast lies in patches and lines rather than in pebbles: the spread of the brightness
    of 4x4 squares (at every offset, wrapping) over the spread of the pixels; how far the brightest or darkest whole
    row or column stands from the tile's mean (one row 13 brighter was a line across every block of a wall); and a
    little for each pixel that the longest run of one colour along a row or a column goes past three."""
    lum = [[_lum(img.getpixel((x, y))) for x in range(16)] for y in range(16)]
    flat = [v for row in lum for v in row]
    mean = sum(flat) / 256
    sd = (sum((v - mean) ** 2 for v in flat) / 256) ** 0.5
    squares = [sum(lum[(oy + j) % 16][(ox + i) % 16] for j in range(4) for i in range(4)) / 16
               for oy in range(16) for ox in range(16)]
    patch = (sum((v - mean) ** 2 for v in squares) / len(squares)) ** 0.5
    run = 0
    for along_row in (True, False):
        for a in range(16):
            n = 1
            for b in range(1, 32):
                here = img.getpixel((b % 16, a)) if along_row else img.getpixel((a, b % 16))
                before = img.getpixel(((b - 1) % 16, a)) if along_row else img.getpixel((a, (b - 1) % 16))
                n = n + 1 if here == before else 1
                run = max(run, n)
    lines = [sum(row) / 16 for row in lum] + [sum(lum[y][x] for y in range(16)) / 16 for x in range(16)]
    line = max(abs(v - mean) for v in lines)
    return patch / sd + 0.5 * line / sd + 0.03 * max(0, run - 3)


def best(pal, seed):
    """The evenest of the layouts drawn from the seed."""
    return min((grit(pal, seed * 1000 + i) for i in range(LAYOUTS)), key=unevenness)


def main():
    for name, seed in (("deepslate_gravel", 91), ("nether_grit", 90), ("end_gravel", 92), ("basalt_gravel", 93)):
        best(PALETTES[name], seed).save(BLOCK / f"{name}.png")
    print("wrote the grits")


if __name__ == "__main__":
    main()

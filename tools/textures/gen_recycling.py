"""The textures of recycling (DECISIONS, "Recycling", 2026-10-18): Scrap and what is built of it. Original
pixel art, drawn flat and shaded with texkit.shade as metal. Deterministic.

- Scrap Bale (block/<age>scrap_bale_side, _top): a cube of crushed junk as a scrapyard's baler packs it, bound with
  steel straps (after the user's reference picture) - pressed layers on the sides, a jumble on top, each piece shaded
  as a lump, rusty, copper and painted bits among the steel; in the scrap item's colours.
- Corrugated Sheet (block/<age>corrugated_sheet): galvanized roofing, its ridges lit from the left (the model stands
  them out in relief, x 1-2, 5-6, 9-10 and 13-14: the texture's light stripes are where they are), a row of roofing
  screws on the ridges top and bottom. Its three older ages are placed pixel by pixel (RUSTED).
- Painted sheets (block/<colour>_corrugated_sheet): the same sheet painted.
- Patched Sheet Metal (block/patched_sheet_metal_0..4): steel plates hung one over the other, riveted, rust running down
  from the laps and from under the patches of other metal - five drawings the block picks among at random (PLATES).
- item/scrap: a heap of scrap, after the reference picture the user gave. (The Baler's icon, a press drawn flat, gave
  way to its block on 2026-11-10: tools/textures/gen_baler.py.)

The bare bale and sheet rust over four ages as copper weathers (DECISIONS): the galvanized grey goes dull, then rust
spreads, then it is rust nearly all over. The bale's ages are drawn from the same layout and one rust map, so a block
keeps its shapes as it ages and only its colours move; on the sheet the rust begins at the screws and runs down the
flutes, and what is rusted in one age is rusted wider in the next. The older sheets and the plates were drawn anew on
2026-12-24 (docs/decisions/icons-and-textures.md): before, rust lay in rings and blotches at the same place in every tile.

Run from the repo root:  python tools/textures/gen_recycling.py
"""
import random
from pathlib import Path

from PIL import Image

import itemkit
import texkit

ROOT = Path(__file__).resolve().parents[2]
TEX = ROOT / "src/main/resources/assets/nookworks/textures"
AGES = ("", "exposed_", "weathered_", "oxidized_")

# Five tones each (shadow .. highlight). The four stages of rust a pixel goes through.
CLEAN = [(82, 90, 102), (114, 122, 134), (142, 150, 162), (170, 178, 188), (196, 202, 210)]  # galvanized: bluer and darker than white paint
DULL = [(82, 82, 84), (112, 111, 110), (138, 136, 133), (162, 158, 153), (184, 180, 172)]
RUST = [(110, 60, 34), (146, 82, 44), (174, 104, 56), (196, 128, 74), (212, 152, 96)]
DEEP = [(66, 36, 24), (90, 48, 30), (116, 62, 36), (140, 78, 44), (164, 98, 56)]
STAGES = (CLEAN, DULL, RUST, DEEP)
CREVICE = (54, 52, 54)
PAINT = {
    "red": [(92, 26, 24), (128, 38, 32), (158, 50, 40), (184, 66, 52), (204, 90, 72)],
    "green": [(34, 66, 40), (48, 92, 54), (62, 116, 66), (82, 140, 82), (110, 162, 104)],
    "blue": [(30, 52, 92), (42, 72, 126), (56, 94, 156), (76, 118, 180), (104, 142, 198)],
    "white": [(150, 152, 150), (186, 188, 186), (212, 214, 210), (230, 230, 226), (244, 244, 240)],
}
COPPER_DULL = [(92, 50, 34), (120, 66, 44), (146, 86, 58), (166, 106, 76), (184, 128, 98)]


def value_noise(seed, size=4):
    """Smooth noise in [0, 1) over 16x16, wrapping at the edges (so a face tiles)."""
    rng = random.Random(seed)
    n = 16 // size
    grid = [[rng.random() for _ in range(n)] for _ in range(n)]
    out = [[0.0] * 16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            gx, gy = x / size, y / size
            x0, y0 = int(gx), int(gy)
            fx, fy = gx - x0, gy - y0
            fx, fy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)
            a, b = grid[y0 % n][x0 % n], grid[y0 % n][(x0 + 1) % n]
            c, d = grid[(y0 + 1) % n][x0 % n], grid[(y0 + 1) % n][(x0 + 1) % n]
            out[y][x] = (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy
    return out


def stage(age, score):
    """Which rust stage a pixel with this rust score (0 = last to rust, 1 = first) shows at an age."""
    if age == 0:
        return 0
    if age == 1:
        return 2 if score > 0.86 else 1
    if age == 2:
        return 3 if score > 0.82 else 2 if score > 0.46 else 1
    return 1 if score < 0.06 else 2 if score < 0.36 else 3


def rust_map(seed, spots=(), crevices=()):
    """The rust score of each pixel: smooth noise, raised round the crevices and in streaks running down from spots."""
    a, b = value_noise(seed, 4), value_noise(seed + 1, 2)
    score = [[0.7 * a[y][x] + 0.3 * b[y][x] for x in range(16)] for y in range(16)]
    for x, y in crevices:
        for dx, dy in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):
            score[(y + dy) % 16][(x + dx) % 16] += 0.2 if (dx, dy) == (0, 0) else 0.1
    for x, y in spots:
        for k in range(0, 6):
            score[(y + k) % 16][x] += 0.45 - 0.07 * k
    lo = min(min(r) for r in score)
    hi = max(max(r) for r in score)
    return [[(v - lo) / (hi - lo) for v in r] for r in score]


def paint(layout, score, age, stages=STAGES, crevice=CREVICE):
    """layout: per pixel (material, tone) - material "metal" rusts, a list of five colours is fixed, None is a
    crevice. Painted and copper bits take rust only at the last age, and then darker."""
    img = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            cell = layout[y][x]
            if cell is None:
                img.putpixel((x, y), crevice + (255,))
                continue
            mat, tone = cell
            st = stage(age, score[y][x])
            if mat == "metal":
                colour = stages[st][tone]
            else:
                colour = mat[tone] if st < 3 or score[y][x] < 0.5 else RUST[max(0, tone - 1)]
            img.putpixel((x, y), colour + (255,))
    return img


# ---------------------------------------------------------------- the bale

# The bale after the reference picture the user gave (2026-10-18): crushed steel bound with steel straps, in the scrap
# item's colours - warm greys, browner rust - and shaded as vanilla's lumpy blocks are (raw iron, ancient debris):
# each piece a lump lit at its upper left and shadowed at its lower right, the gaps between a dark grey of the same
# hue rather than near-black lines (the user: crisp lines read badly; study vanilla when a texture stalls).
WARM = [(70, 64, 61), (98, 92, 89), (124, 117, 114), (150, 143, 140), (178, 171, 168)]
WARM_DULL = [(72, 66, 60), (96, 89, 82), (118, 110, 101), (140, 131, 121), (162, 152, 141)]
BALE_RUST = [(78, 44, 32), (104, 62, 44), (128, 80, 58), (150, 100, 76), (170, 122, 98)]
WARM_RUST = [(96, 52, 34), (124, 70, 46), (148, 90, 60), (168, 110, 78), (184, 130, 98)]  # the scrap's browner rust
BALE_STAGES = (WARM, WARM_DULL, WARM_RUST, DEEP)
GAP = (74, 63, 57)       # the gap between pieces: the steel's own shadow
GAP_DEEP = (56, 47, 42)  # where a gap is wide
STRAP = [(72, 74, 80), (90, 92, 98), (108, 110, 116), (128, 130, 136), (150, 152, 158)]
# The bits of colour among the steel: duller than fresh paint, scuffed - an old car door, a drum, a sign.
BALE_PAINT = [
    [(74, 34, 30), (98, 46, 40), (120, 60, 50), (140, 78, 64), (158, 98, 84)],
    [(44, 58, 78), (58, 74, 96), (74, 92, 116), (94, 112, 134), (118, 134, 152)],
    [(58, 70, 50), (74, 88, 62), (92, 106, 76), (112, 124, 94), (134, 144, 116)],
    [(150, 146, 136), (172, 168, 158), (190, 186, 176), (204, 200, 190), (216, 212, 202)],
]
BALE_MIX = (0.76, 0.16, 0.04)  # steel, rusty steel, copper; the rest a scrap of paint


def offset(a, b):
    """The shortest way from b to a round a 16 px face that tiles."""
    return ((a - b + 8) % 16) - 8


def jumble(seed, count, squash, gap=0.34):
    """
    Crushed junk: cells round scattered points (wrapping, so a face tiles), each a crushed piece, a gap where two meet.
    {@code squash} weighs the vertical distance: above 1 the cells come out flat and wide, pieces pressed down in
    layers, as on a bale's sides; 1 is the jumble on top. Returns the layout (material, tone per pixel; None in a gap),
    the gaps, and which piece owns each pixel.
    """
    rng = random.Random(seed)
    points = [(rng.uniform(0, 16), rng.uniform(0, 16)) for _ in range(count)]
    pieces = []
    for _ in points:
        roll = rng.random()
        m, r, c = BALE_MIX
        mat = ("metal" if roll < m else BALE_RUST if roll < m + r else COPPER_DULL if roll < m + r + c
               else rng.choice(BALE_PAINT))
        pieces.append((mat, rng.choice((1, 2, 2, 3))))
    owner = [[None] * 16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            d = sorted(((offset(x + 0.5, p[0]) ** 2 + (squash * offset(y + 0.5, p[1])) ** 2) ** 0.5, i)
                       for i, p in enumerate(points))
            if d[1][0] - d[0][0] >= gap * squash ** 0.5:
                owner[y][x] = d[0][1]
    reach = {}  # each piece's extent, to shade it as one lump
    for y in range(16):
        for x in range(16):
            i = owner[y][x]
            if i is not None:
                ox, oy = offset(x + 0.5, points[i][0]), offset(y + 0.5, points[i][1])
                rx, ry = reach.get(i, (1.0, 1.0))
                reach[i] = (max(rx, abs(ox)), max(ry, abs(oy)))
    layout = [[None] * 16 for _ in range(16)]
    gaps = []
    for y in range(16):
        for x in range(16):
            i = owner[y][x]
            if i is None:
                gaps.append((x, y))
                continue
            mat, base = pieces[i]
            ox, oy = offset(x + 0.5, points[i][0]), offset(y + 0.5, points[i][1])
            rx, ry = reach[i]
            lean = -(ox / rx + oy / ry)  # +2 at its upper left .. -2 at its lower right
            tone = base + (1 if lean > 0.7 else -1 if lean < -0.9 else 0)
            if owner[(y - 1) % 16][x] is None and lean > -0.3:
                tone = max(tone, base + 1)  # a lit rim where it meets the gap above
            if owner[(y + 1) % 16][x] is None:
                tone = min(tone, base - 1)
            layout[y][x] = (mat, max(0, min(4, tone)))
    return layout, gaps, owner


def strap(layout, owner, cols, rows):
    """Steel straps round the bale, 2 px wide, lit along one edge; the scrap beside a strap a step into its shadow."""
    for sx in cols:
        for y in range(16):
            layout[y][sx] = (STRAP, 3)
            layout[y][sx + 1] = (STRAP, 2)
            owner[y][sx] = owner[y][sx + 1] = -1
            if layout[y][(sx + 2) % 16]:
                m, t = layout[y][(sx + 2) % 16]
                layout[y][(sx + 2) % 16] = (m, max(0, t - 1))
    for sy in rows:
        for x in range(16):
            layout[sy][x] = (STRAP, 4 if x not in cols else 3)
            layout[sy + 1][x] = (STRAP, 2)
            owner[sy][x] = owner[sy + 1][x] = -1
            if x not in cols and x - 1 not in cols and layout[(sy + 2) % 16][x]:
                m, t = layout[(sy + 2) % 16][x]
                layout[(sy + 2) % 16][x] = (m, max(0, t - 1))


def paint_bale(layout, owner, score, age):
    """paint(), the gaps in GAP, deeper where a gap is wide (a gap above and below it too)."""
    img = paint(layout, score, age, BALE_STAGES, GAP)
    for y in range(16):
        for x in range(16):
            if owner[y][x] is None and owner[(y - 1) % 16][x] is None and owner[(y + 1) % 16][x] is None:
                img.putpixel((x, y), GAP_DEEP + (255,))
    return img


# ---------------------------------------------------------------- the sheets

# Per column, period four: the trough lit side, the ridge's lit flank, its crown, the shadow beyond it.
SHEET_TONES = (2, 4, 3, 1)
# on the ridges' crowns (columns 2 and 10, a tone below the lit flank), so a screw's lit head shows against them
SCREWS = ((2, 2), (10, 2), (2, 13), (10, 13))


def sheet_layout(material):
    layout = []
    for y in range(16):
        row = []
        for x in range(16):
            tone = SHEET_TONES[x % 4]
            if y == 0 and tone > 1:
                tone -= 1  # the sheet's cut edge, a shade down
            row.append((material, tone))
        layout.append(row)
    for x, y in SCREWS:  # a screw head as vanilla draws a rivet (the copper block's): lit, its shadow under it - not a
        layout[y][x] = (material, 4)      # dark pixel, which read as a hole (the play-through, 2026-10-18)
        layout[y + 1][x] = (material, 0)
    return layout


# The sheet's older ages, each in its own shades, darkest first. The ribs' light is the same in all. The rust runs down
# from the screws along the ribs, and as it ages spreads across them here and there in soft-edged patches: between the
# first sheets' big even patches and the thin dark streaks they had for a day (the user, 2026-12-24).
RUSTED = {
    "exposed_": (itemkit.tones("0 503022 1 6e3c26 2 80462a 3 5c5a5b 4 7a5a4c 5 727376 6 b46e40 7 8c8c8d 8 ad866c 9 a4a4a2 a bcbbb7"), [
        "5975597559215975",
        "7a957a957a617a95",
        "7aa57a957aa47a95",
        "7a057a957a357a95",
        "7a647a957a857a95",
        "7a627a957a857a95",
        "7a627a957a957a95",
        "7a627a957a957a95",
        "7a647a957a957a95",
        "7a857a957a957a95",
        "7a957a957a957a95",
        "7a957a957a957a85",
        "7a957a957a957a65",
        "7aa57a957aa57a85",
        "7a057a957a057a95",
        "7a857a957a627a95",
    ]),
    "weathered_": (itemkit.tones("0 4b2b1e 1 6c3a24 2 824729 3 795847 4 9c5932 5 6e6d6c 6 936d56 7 b46d3f 8 888683 9 ab8266 a c38251 b 9f9b96 c bc9778 d b4b0a8"), [
        "5b425b825b425b83",
        "8c728d928c728db3",
        "8da28d928da28db2",
        "8a028c728a028d92",
        "6a428c726a428d92",
        "6a418c726a418d92",
        "6a428c726a428c72",
        "6a728d928c728c72",
        "8a728d928c728c72",
        "8c728d928d728a72",
        "8c728db28d728c72",
        "8d728db28c728c72",
        "8d928db38d928d92",
        "8da28db38da28d92",
        "8d028db28c028db2",
        "8c728d928c428db3",
    ]),
    "oxidized_": (itemkit.tones("0 3c231c 1 46271c 2 582f1f 3 683922 4 753f26 5 854b2a 6 8d4e2d 7 92542e 8 9d5b34 9 a35f38 a aa663a b b16e41 c bc7a48"), [
        "3841264226433a52",
        "5c81496249635ca3",
        "5cc1498249b35ca3",
        "5c02498249035ca2",
        "4ca2498249815c82",
        "4b82498249814c82",
        "49814b8249814b82",
        "49814ba249624982",
        "49615ca249624982",
        "49625ca349624962",
        "49627ca349614c62",
        "4c625ca349814c62",
        "4c814ba249814b82",
        "4bb14b8249b24b82",
        "4b01498249024b82",
        "5b82498249625c82",
    ]),
}


# ---------------------------------------------------------------- patched sheet metal

# 1-5 the steel, darkest first; B-E a patch of faded green paint, F-J of rusty steel, L-O of darker steel; s and t where a
# little rust has run from a rivet or from under a lap, q and r where much has (`patched` lays it on). The five have their
# top and bottom rows alike, so that a sheet runs on from block to block until the next lap; the upright joints stand on
# the block's edge. The steel's warm, dull grey and the rust's soft blotches are the first plates' (the user, 2026-12-24).
METAL = itemkit.tones("1 625d5a 2 746f6b 3 807a76 4 8b8580 5 aaa49e "
                      "B 58634f C 67745f D 78866e E 8b9982 "
                      "F 583c31 G 72503f H 855f4b I 966d57 J a67f69 "
                      "L 4f4f50 M 5f5f60 N 71706f O 8a8784")
PLATE_RUST = ((130, 82, 58), (106, 64, 44))
PLATE_SPREAD = ((11, 0.24), (12, 0.36), (13, 0.27), (14, 0.27), (15, 0.30))  # per drawing: the blotches' seed, how much rust
PLATES = [
    [
        "4333333333333332",
        "4333333333333332",
        "4454333333333532",
        "4414444333333131",
        "4444444444433st1",
        "4444444444444s31",
        "4344444444444t42",
        "4333334444444442",
        "4333333334444442",
        "4333333333334441",
        "4333333333333332",
        "4222333333333332",
        "4252222333333532",
        "42q2222222233131",
        "42st222222222231",
        "4333333333333332",
    ],
    [
        "4333333333333332",
        "4333333333333332",
        "4333333333332222",
        "4333333332222221",
        "4333332222222221",
        "4332222222222331",
        "4252222522333532",
        "4212222133333132",
        "5554555555454442",
        "1s11sssqs111ss11",
        "42t3233st333t332",
        "42r3333t33334442",
        "4rs3333334444442",
        "4ts3334444444441",
        "43t4444444444441",
        "4333333333333332",
    ],
    [
        "4333333333333332",
        "4333333333333332",
        "4353333333333532",
        "4414433333333131",
        "5554555555454441",
        "1FFFFFFFF11sqqs1",
        "4HHHHHHHH133sr32",
        "4IHHHHHHG133tr32",
        "4IHHHHHGG1333s32",
        "4IHHHGGGG1333t21",
        "4HHGGGGGG1222222",
        "4HJGGGGJG1222222",
        "4GGGGGGGG1222222",
        "421ss1s111222221",
        "422st2t222222221",
        "4333333333333332",
    ],
    [
        "4333333333333332",
        "433333EEEEDDDD42",
        "435344DCCCCCCC12",
        "441444DCECCCEC11",
        "444444DCCCCCCC11",
        "444444CCCCCCCB11",
        "444444CCCCCBBB12",
        "444444CCCBBBBB12",
        "445444CBBBBBBB12",
        "441444tBBBBBBB11",
        "555455stBBBBEB12",
        "11qqs1qtBBBBBB12",
        "43rs331111qq1132",
        "43s3333333sr3331",
        "43t33333333t3331",
        "4333333333333332",
    ],
    [
        "4333333333333332",
        "4333333333333332",
        "4353333333333532",
        "4212223333333131",
        "42NNNNNNMMMMM331",
        "42NMMMMMMMMMM121",
        "55MMOMMMMMOLL142",
        "11MMMMMMLLLLL112",
        "43MMMLLLLLLLL132",
        "44LLLLLLLLLLL131",
        "4441s1111qqs1332",
        "4444t4444sr44332",
        "433334444tr44442",
        "4333333334s44441",
        "4333333333t33441",
        "4333333333333332",
    ],
]


def patched(which):
    """
    One drawing of the plate, its rust laid over it in soft blotches, two strengths, more toward the foot - most of it
    where the drawing has it run from the rivets and the laps, little on a patch and hardly any on a lit edge.
    """
    rows = itemkit.check(PLATES[which])
    seed, amount = PLATE_SPREAD[which]
    noise, fine = value_noise(seed, 4), value_noise(seed + 50, 2)
    img = Image.new("RGBA", (16, 16))
    for y, row in enumerate(rows):
        lap = row.count("1") >= 3  # the shadow under a lap or a patch: under its rust there is shadow, not plate
        for x, ch in enumerate(row):
            if ch in "stqr":
                ch = "1" if lap else next((c for c in row[x + 1:] + row[x - 1::-1] if c in "234"), "3")
            n = 0.7 * noise[y][x] + 0.3 * fine[y][x] + (0.08 if y > 10 else 0)
            if any(rows[(y + dy) % 16][(x + dx) % 16] in "stqr" for dy in (-1, 0, 1) for dx in (-1, 0, 1)):
                n += 0.14
            n += {"q": 0.2, "r": 0.2, "s": 0.1, "t": 0.1}.get(row[x], 0) - (0.18 if ch in "BCDEFGHIJLMNO" else 0.3 if ch == "5" else 0)
            colour = METAL[ch]
            if n > 1 - amount:
                f = 0.7 if n > 1 - amount * 0.5 else 0.4
                rust = PLATE_RUST[0] if (x * 3 + y) % 4 else PLATE_RUST[1]
                colour = tuple(round(c + (r - c) * f) for c, r in zip(colour, rust))
            img.putpixel((x, y), colour + (255,))
    return img


# ---------------------------------------------------------------- items

# Drawn after the reference picture the user gave (2026-10-18): a heap of scrap - a big bent sheet of steel at the
# back, a washer at the front, a tilted rusty plate, rusty bits, dark brown gaps between - in its warm greys and browns.
SCRAP_ITEM = """
................
................
......kWk.......
.....kLGRk...k..
....kLGkrRk.kWk.
..k.kGDkkRkLWWLk
.kLkWGkDGkLLLRLk
.kGLLGkkDkLWLRGk
.RokDGLkkGkLGRDk
kooRkkLWLkkkDGk.
kRrkWKKKWkPPpk..
.kkkLKKKLkPpopk.
..kkkLGLkkpPpork
...k.kkk.kkprrk.
..........kk....
................
"""

SCRAP_COLOURS = {
    "K": (36, 27, 23), "k": (58, 44, 38), "D": (90, 84, 83), "G": (121, 114, 113), "L": (148, 142, 141),
    "W": (178, 172, 170), "r": (88, 51, 37), "R": (117, 72, 52), "o": (148, 92, 66), "p": (128, 94, 80),
    "P": (156, 120, 104),
}

def from_map(text, colours):
    rows = [r for r in text.strip("\n").split("\n")]
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != ".":
                img.putpixel((x, y), colours[ch] + (255,))
    return img


# ---------------------------------------------------------------- out

def save(img, name, seed=None, keep=(), **tuning):
    if seed is not None:
        img = texkit.shade(img, seed, keep=keep, tile=True, material="metal", **tuning)
    path = TEX / f"block/{name}.png"
    img.save(path)


def main():
    # seeds picked from sheets of twelve: pressed layers on the sides, a broken jumble on top; the straps cross the
    # top as they come up the sides
    side, side_gaps, side_owner = jumble(371, 15, 1.5)
    top, top_gaps, top_owner = jumble(332, 12, 1.0)
    strap(side, side_owner, (11,), (11,))
    strap(top, top_owner, (11,), (3,))
    side_rust = rust_map(303, crevices=side_gaps)
    top_rust = rust_map(304, crevices=top_gaps)
    sheet_rust = rust_map(305, spots=[(x, y + 1) for x, y in SCREWS])
    for age, prefix in enumerate(AGES):
        save(paint_bale(side, side_owner, side_rust, age), f"{prefix}scrap_bale_side", 310 + age, keep=(GAP_DEEP,),
             clusters=0.55, grain=0.14, size=3, reach=1)
        save(paint_bale(top, top_owner, top_rust, age), f"{prefix}scrap_bale_top", 320 + age, keep=(GAP_DEEP,),
             clusters=0.55, grain=0.14, size=3, reach=1)
    save(paint(sheet_layout("metal"), sheet_rust, 0), "corrugated_sheet", 330, clusters=0.4, grain=0.06, size=4, reach=1)
    for prefix, (tones, rows) in RUSTED.items():
        save(itemkit.paint(itemkit.check(rows), tones), f"{prefix}corrugated_sheet")
    for i, (colour, tones) in enumerate(PAINT.items()):
        save(paint(sheet_layout(tones), sheet_rust, 0), f"{colour}_corrugated_sheet", 350 + i, clusters=0.4, grain=0, size=5, reach=1)
    for which in range(len(PLATES)):
        save(patched(which), f"patched_sheet_metal_{which}")
    texkit.icon(from_map(SCRAP_ITEM, SCRAP_COLOURS), 370, keep=(SCRAP_COLOURS["K"],), material="metal").save(TEX / "item/scrap.png")
    print("wrote the recycling textures")


if __name__ == "__main__":
    main()

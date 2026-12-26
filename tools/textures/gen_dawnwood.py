"""Dawnwood: every texture of the wood that comes back from a Rare Seed. All original pixel art. Deterministic.

Dawnwood is a relict: a conifer thought long gone, whose seeds still turn up in old soil. It is drawn to sit apart
from every vanilla wood - a red-brown bark in long stringy strips, over pale olive timber, greener than oak and duller
than bamboo, with the dawn at its heart: the middle of a cut log is amber - under soft, feathery bright-green needles.

block/dawnwood_log, dawnwood_log_top                 bark in long peeling strips; the cut end, rings round a pith
block/stripped_dawnwood_log, stripped_dawnwood_log_top
block/dawnwood_planks
block/dawnwood_leaves                                 feathery sprays with gaps between (cutout), not tinted
block/dawnwood_sapling                                a young tree: tiers of drooping sprays on a thin stem
block/dawnwood_door_top, dawnwood_door_bottom, dawnwood_trapdoor
item/dawnwood_door, item/rare_seed                    (the door's icon the author's own drawing since 2026-11-21:
                                                      left as it is, hand_finished.py)

The timber - logs, planks, door (and the shelf, gen_dawnwood_extras.py) - is placed pixel by pixel, in seven or eight
shades, as vanilla's woods are: drawn anew on 2026-12-24, the best of four painters' sets joined, and taken by the author
from a page of before and after (docs/decisions/icons-and-textures.md). The leaves, the sapling and the trapdoor are
drawn flat in a few shades, then finished with texkit.shade; outlines and the colours that mark something are kept exact.

Run from the repo root:  python tools/textures/gen_dawnwood.py
"""
import random
from pathlib import Path

from PIL import Image

import hand_finished
import itemkit
import texkit

ROOT = Path(__file__).resolve().parents[2]
BLOCK = ROOT / "src/main/resources/assets/nookworks/textures/block"
ITEM = ROOT / "src/main/resources/assets/nookworks/textures/item"
CLEAR = (0, 0, 0, 0)

# The sapling's stem and the Rare Seed's cones: a brown cinnamon, darkest to palest, and the pale inner bark.
BARK = [(46, 30, 22), (68, 47, 34), (90, 64, 44), (114, 82, 56), (140, 104, 72), (166, 129, 92)]
INNER = (188, 155, 112)
# Sage heartwood, darkest to palest: the trapdoor, and the edges and fittings of the signs and boats.
SAGE = [(76, 72, 45), (96, 92, 59), (118, 114, 75), (140, 136, 91), (160, 156, 107), (180, 176, 125), (200, 196, 146)]
# The timber's olive, palest to darkest: greener in the shade, warmer in the light. The planks' own is a hair clearer.
OLIVE = itemkit.tones("a c4be89 b b4ae7a c a59f6e d 979162 e 8a8359 k 817a51 j 78714b f 6a6343 g 585237")
PLANK = itemkit.tones("a c6c08b b b5af7b c a59f6e d 979162 e 877f55 h 786f49 f 716946 g 5b5538")
# The bark, a red-brown, darkest to palest.
RIND = itemkit.tones("0 311f17 1 482e20 2 5e3f2a 3 734d33 4 86603f 5 9a714b")
# The rim of bark round a cut end, and the dawn at the log's heart: the pith (p, o) and the rings next to it.
RIM = itemkit.tones("2 5e3f2a 3 774f34 4 8e633f")
DAWN = itemkit.tones("m b19c64 n a59160 o b88d50 p a3774a")
# The door's handle.
HANDLE = itemkit.tones("H 2f2d2a h 6a6761 i 474440")
# Feathery needles, deepest shade to the lit tips.
NEEDLE = [(30, 66, 32), (46, 94, 38), (68, 124, 48), (96, 158, 62), (114, 170, 72), (140, 190, 94)]  # the lit tips soft, not glaring


def px(img, x, y, colour, wrap=False):
    if wrap:
        x, y = x % img.width, y % img.height
    if 0 <= x < img.width and 0 <= y < img.height:
        img.putpixel((x, y), colour if len(colour) == 4 else colour + (255,))


def value_noise(size, cells, seed):
    """Smooth noise that wraps at the edges, 0..1, for irregular rings and patches."""
    rng = random.Random(seed)
    grid = [[rng.random() for _ in range(cells)] for _ in range(cells)]

    def at(x, y):
        u, v = x * cells / size, y * cells / size
        x0, y0 = int(u) % cells, int(v) % cells
        x1, y1 = (x0 + 1) % cells, (y0 + 1) % cells
        fx, fy = u - int(u), v - int(v)
        fx, fy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)
        top = grid[y0][x0] * (1 - fx) + grid[y0][x1] * fx
        bottom = grid[y1][x0] * (1 - fx) + grid[y1][x1] * fx
        return top * (1 - fy) + bottom * fy
    return at


# ---------------------------------------------------------------- bark and the cut end


def bark():
    """
    Long stringy strips, lit along their left and in shade at their right, between narrow furrows; each strip steps a pixel
    aside and back at a height of its own, so that no wedge or scale stands out on a wall, and nothing pale marks the
    tile. Tiles up and down: a log is a column of these.
    """
    return itemkit.paint([
        "2431243203530250",
        "2421243103530350",
        "2420243103530340",
        "0420243102430340",
        "0320243202530340",
        "0320443102520330",
        "1420443103420331",
        "2421442104421320",
        "2531442023421320",
        "2530432023411310",
        "0521342023300410",
        "0521242023300431",
        "0511242012300332",
        "1512254003310342",
        "2522254103230342",
        "2432253103330250",
    ], RIND)


def rings(stripped):
    """
    The cut end, clear growth rings with their corners cut, as vanilla's are, round a small amber heart: the dawn in
    Dawnwood. Round it a rim of bark - or, stripped, of the pale outer wood, its rings drawn for itself.
    """
    rows = [
        "3443322344332233",
        "4cbaaabbddcbbbc3",
        "4cejjjkkfffjjeb2",
        "3cfcccbbcbcjceb2",
        "3ajbdeedbbdfckb3",
        "2ajcdjjeedfccfb3",
        "2bebdemmmneccec2",
        "3bebckmopmedcfb2",
        "4bjcckmppneccjb2",
        "4bkcddmnnneccjc2",
        "3bkcdjdeeeddcjd3",
        "3bjcckkkdddcced3",
        "3becccccccccceb2",
        "2bejjjjjddjjfkc2",
        "2cbbbbcccbbbbdc2",
        "2332223233322232",
    ]
    if stripped:
        rows = [
            "ccckkcccceeccccd",
            "ccbaaabbbbbbbbcd",
            "dbdjjjeejjjjjebd",
            "dbjcbbbbccdjdecd",
            "cajbddddccdfcjcd",
            "cajbdeeeedfccjcd",
            "cbebdemmmnecbebd",
            "dbebcemopmeddjdd",
            "dbjccemppnjddjbc",
            "cbfcddmnnnjccjcc",
            "cbfcdjdeedddcjcd",
            "dbfccddeeedcdedd",
            "dbeccccccccceebk",
            "dbejjjjkeejkkeee",
            "ccbbbbcccccddccd",
            "ceecceddccddbddc",
        ]
    return itemkit.paint(rows, {**OLIVE, **RIM, **DAWN})


def stripped_side():
    """Stripped: long quiet fibres running up one base, a breath of shade at both edges for the trunk's round. Tiles up and down."""
    return itemkit.paint([
        "cdbcdcdbcacdcdcd",
        "cdbcdddbcacdaccd",
        "cbbcdccbcaddaccd",
        "dbbbecbbcaddaccd",
        "dbabecbceaddabbc",
        "ecacdcadebddabbc",
        "ecbcdcadebcdbbbc",
        "cddcdbadecccbbbd",
        "cddadbadecccbbbe",
        "bddadaadebbdccbe",
        "bddacbadecbdddbd",
        "bddbcbbddcbddddd",
        "cedcdbbbccbcdddc",
        "cecbdbcbccbcdddc",
        "cebbdccbcccccddc",
        "cdbbdcdbcbcdcdcd",
    ], OLIVE)


def planks():
    """
    Four boards of one base, a seam two and three shades down under each: the upper row of a board lit, the lower in
    shade, and streaks of grain broken into both. Between the first planks, whose speckle read as thatch from afar, and
    the ones that followed them, too smooth (the user, 2026-12-24). Where two boards meet end to end there is only a
    soft upright cut, no darker than the grain: a firmer one reads as brick on a wall.
    """
    return itemkit.paint([
        "bbabbccbabbdabbb",
        "cbceddcccccdccbc",
        "ddcddeeddcceeedd",
        "fffgffhfffggfhff",
        "babdabbbccbabbcb",
        "cccdccdeedccccbc",
        "edeeccdddeeddcdd",
        "ffhgfgffffhfffff",
        "bbccbbabbbbbbdab",
        "cddeccbcccdccdec",
        "ddddeedcccdedecd",
        "fhffffgffhffggff",
        "babbbcbdabbccbbb",
        "ccceddcdccccdecc",
        "deedddceccdddeed",
        "gffhffggffffhfff",
    ], PLANK)


# ---------------------------------------------------------------- needles


def spray(img, x, y, length, dx, dy_every, droop=True, wrap=True, tip=True):
    """
    One feathery spray: a thin twig with a needle off each side at every pixel along it, the upper needle lit, the
    lower in shade - a flat fern-like frond, as a dawn redwood's are. It runs {@code dx} (+1 right, -1 left) and falls a
    pixel every {@code dy_every} pixels.
    """
    for i in range(length):
        sx, sy = x + dx * i, y + (i // dy_every if droop else 0)
        px(img, sx, sy, NEEDLE[2], wrap)
        near_tip = i >= length - 2
        px(img, sx, sy - 1, NEEDLE[5 if near_tip and tip else 4], wrap)
        px(img, sx, sy + 1, NEEDLE[1 if i % 2 else 2], wrap)
        if i % 3 == 1 and not near_tip:  # longer needles now and then, feathering the edge
            px(img, sx - dx, sy - 2, NEEDLE[3], wrap)
            px(img, sx - dx, sy + 2, NEEDLE[1], wrap)


# The openings cut through the leaves: one to three pixels each, single, paired, bent or broken.
OPENINGS = [((0, 0),), ((0, 0), (1, 0)), ((0, 0), (0, 1)), ((0, 0), (1, 0), (1, 1)), ((0, 0), (1, 0), (0, 1)),
            ((0, 0), (1, 1)), ((0, 0), (1, 0), (2, 1)), ((1, 0), (0, 1), (1, 1))]


def leaves():
    """
    Many short sprays laid across the dark of the tree's inside, lit along their upper side, with small openings
    right through (cutout) - about sixty pixels, as vanilla's leaves have sixty to a hundred, so a canopy is airy, not a
    wall. Everything at the scale of a pixel or two, as vanilla's leaves are: the inside is a fine mottle of three
    shades (a big dark patch of it repeated block after block as diagonal streaks); the sprays go two to every band of
    four rows, in different quarters of it; and the openings go two or three to every four-by-four cell, so they are
    spread evenly, cut only where the inside or a spray's shaded underside shows - a lit spray lies over an opening,
    never cut by one. Wraps at the edges.
    """
    img = Image.new("RGBA", (16, 16), CLEAR)
    fine, broad = value_noise(16, 8, 64), value_noise(16, 4, 65)
    field = {(x, y): fine(x, y) * 0.6 + broad(x, y) * 0.4 for y in range(16) for x in range(16)}
    for i, (x, y) in enumerate(sorted(field, key=field.get)):  # deep a fifth, in shade a half, the rest a little lit
        px(img, x, y, NEEDLE[0] if i < 52 else NEEDLE[1] if i < 180 else NEEDLE[2])
    rng = random.Random(63)
    sprays = []
    for gy in range(0, 16, 4):
        for gx in rng.sample(range(0, 16, 4), 2):
            sprays.append((gx + rng.randrange(4), gy + rng.randrange(3), rng.randint(3, 5), rng.choice((1, -1)), rng.choice((2, 3, 9))))
    for x, y, length, dx, every in sprays:
        spray(img, x, y, length, dx, every)
    shaded = {NEEDLE[0], NEEDLE[1], NEEDLE[2]}
    rng = random.Random(66)
    for cy in range(0, 16, 4):
        for cx in range(0, 16, 4):
            for _ in range(rng.randint(2, 3)):
                shape = rng.choice(OPENINGS)
                ox, oy = cx + rng.randrange(4), cy + rng.randrange(4)
                where = [((ox + a) % 16, (oy + b) % 16) for a, b in shape]
                if all(img.getpixel(p)[3] and img.getpixel(p)[:3] in shaded for p in where):
                    for p in where:
                        img.putpixel(p, CLEAR)
    return texkit.shade(img, 61, keep=(NEEDLE[5],), tile=True, reach=1, material="plain", **texkit.PLANT)


def sapling():
    """
    A young tree: a thin cinnamon stem, and on it three tiers of drooping sprays, widest at the bottom, the leader
    standing up at the top - the shape of the grown tree, small.
    """
    img = Image.new("RGBA", (16, 16), CLEAR)
    for y in range(4, 16):
        px(img, 7, y, BARK[3] if y > 10 else BARK[2])
    px(img, 8, 15, BARK[2])
    px(img, 6, 15, BARK[1])
    tiers = ((11, 6), (7, 5), (4, 3))
    for y, reach in tiers:
        spray(img, 6, y, reach, -1, 3, wrap=False)
        spray(img, 8, y, reach, 1, 3, wrap=False)
    px(img, 7, 3, NEEDLE[3])
    px(img, 7, 2, NEEDLE[4])
    px(img, 7, 1, NEEDLE[5])
    return texkit.shade(img, 71, keep=(NEEDLE[5], BARK[1]), reach=1, material="plain", **texkit.PLANT)


# ---------------------------------------------------------------- door and trapdoor


def door(top):
    """
    A garden door: a window of four panes above, cut out as vanilla's doors are see-through there; below, upright boards
    set back in one frame, and the handle.
    """
    return itemkit.paint([
        "gggggggggggggggg",
        "gjecddcddceekkjg",
        "gjedddccdckkkejg",
        "gjebcbaacbdddejg",
        "gdeb...bj...gkkg",
        "geea...cj...gkkg",
        "geda...cj...gekg",
        "gddadbccjcbcgejg",
        "gddcjjjjjkkjgejg",
        "gdec...dj...gejg",
        "geec...dj...gejg",
        "gcec...dj...gejg",
        "gkdkggggggggfdjg",
        "gkdceeddededddjg",
        "gkdceedddkkeedjg",
        "gkdceedddeeeekjg",
    ] if top else [
        "gjdcddeecdekkkjg",
        "gjdbcbcccddddejg",
        "gjdbffffffffgejg",
        "gedbdejcejceHkjg",
        "gddbdejcejcdhkjg",
        "gdebccjcejddiejg",
        "gdebccjdejdegekg",
        "gdeddcjedjcegekg",
        "gdkdddjddjckgekg",
        "gdkccdjddjckgekg",
        "gjeccdjedjdegekg",
        "gjeccejedjddgdjg",
        "gjecdkkeejdegdjg",
        "gjejggggggggfdjg",
        "gjjdekkedjjjjkjg",
        "gggggggggggggggg",
    ], {**OLIVE, **HANDLE})


def trapdoor():
    """
    A frame (2 px, the darker wood) holding a lattice of thin strips on the diagonals, crossing in the middle, a
    diamond open between them every eight pixels: light and a look through, as vanilla's wooden trapdoors give, in a
    pattern none of theirs has. (The user, 2026-10-11: oak's four windows in a cross, as it was, read as oak in another
    colour; this lattice picked over a kumiko diamond and boards in a chevron.)
    """
    img = Image.new("RGBA", (16, 16))
    for i in range(16):
        # the frame's inner line, its shaded side: a trapdoor's 3-px edges are read off rows 0-2 (vanilla's template),
        # and the lattice there left gaps bitten out of every edge (r21, 2026-11-06)
        for x, y in ((i, 2), (i, 13), (2, i), (13, i)):
            px(img, x, y, SAGE[2])
        for x, y in ((i, 1), (i, 14), (1, i), (14, i)):
            px(img, x, y, SAGE[3])
        for x, y in ((i, 0), (i, 15), (0, i), (15, i)):
            px(img, x, y, SAGE[1])
    for y in range(3, 13):
        for x in range(3, 13):
            a, b = (x + y - 15) % 8, (x - y) % 8  # the diagonals through the middle, and every eight pixels out
            if a == 0 or b == 0:
                px(img, x, y, SAGE[4])  # a strip
            elif a == 1 or b == 1:
                px(img, x, y, SAGE[2])  # its shaded side
            else:
                img.putpixel((x, y), CLEAR)
    return texkit.shade(img, 92, keep=(SAGE[1], SAGE[2], SAGE[4]), material="wood", **texkit.SMOOTH)


# The Dawnwood items' colours (itemkit): the sage of its planks with a wider range than a block face needs - a slot
# shows an item small, and a narrow range read as washed out - shadows a little cooler, lights a little warmer; iron and
# glass for the fittings.
ITEM_WOOD = {"1": (88, 92, 58), "2": (112, 114, 74), "3": (136, 134, 88), "4": (160, 156, 104), "5": (184, 178, 124),
             "6": (210, 202, 150), "d": (66, 70, 44)}
ITEM_IRON = {"k": (168, 170, 176), "j": (110, 112, 120), "K": (62, 64, 72)}
ITEM_GLASS = {"a": (220, 232, 216), "b": (180, 202, 190), "c": (146, 168, 158)}


def door_item():
    """
    The door as an item, as vanilla draws its door items: the whole door in its ring - the four-paned window above,
    its glass catching the light, a rail lit along its top, the panel below set back in its frame (in shadow along its
    top and left, lit along its foot), the iron handle; the hinge stile lit, the far one in shade.
    """
    rows = itemkit.check([
        "................",
        "....66666665....",
        "....5ab3ab32....",
        "....5bc3bc32....",
        "....54444432....",
        "....5ab3ab32....",
        "....5bc3bc32....",
        "....56666662....",
        "....533333k2....",
        "....522222K2....",
        "....52444452....",
        "....52434452....",
        "....52444452....",
        "....55555552....",
        "....53333322....",
        "................",
    ])
    return itemkit.sprite(rows, {**ITEM_WOOD, **ITEM_GLASS, **ITEM_IRON})


# The Rare Seed: two of the tree's cones on a forked stalk, with a sprig of its needles where the stalk meets - a
# Metasequoia's cones hang on long bare stalks, their scales in opposite pairs, so in rows of diamonds. Drawn small, about
# twelve pixels across as vanilla's seeds are, with room round it in the slot (2026-10-02, the user's pick and nudge: a
# pixel higher). Shades 1 (deepest) to 7 are the bark's (and its inner wood); k and j the stalk, dark and lit; c to f the
# needles.
RARE_SEED = [
    "................",
    ".........e......",
    ".......dcd......",
    "........k.......",
    ".......j.k......",
    "......k...k.....",
    ".....k....53....",
    "...6746..6746...",
    "...5341..5341...",
    "...7463..7453...",
    "...3413..2412...",
    "...4634...53....",
    "................",
    "................",
    "................",
    "................",
]
STALK = {"k": (54, 36, 26), "j": (82, 58, 40)}


def rare_seed():
    """
    The cones ringed as vanilla rings an item (texkit.outline), the stalk and the needles not: a ring round a line one
    pixel wide makes it three, as a cherry's stem is drawn without one.
    """
    shades = {str(i + 1): c for i, c in enumerate(BARK)} | {"7": INNER} | STALK | dict(zip("abcdef", NEEDLE))
    img = Image.new("RGBA", (16, 16), CLEAR)
    cones = Image.new("RGBA", (16, 16), CLEAR)
    for y, row in enumerate(RARE_SEED):
        for x, ch in enumerate(row):
            if ch != ".":
                px(img, x, y, shades[ch])
                if ch.isdigit():
                    px(cones, x, y, shades[ch])
    ring = texkit.outline(cones)
    for y in range(16):
        for x in range(16):
            if not img.getpixel((x, y))[3] and ring.getpixel((x, y))[3]:
                img.putpixel((x, y), ring.getpixel((x, y)))
    return img


def main():
    out = {
        BLOCK / "dawnwood_log.png": bark(),
        BLOCK / "dawnwood_log_top.png": rings(False),
        BLOCK / "stripped_dawnwood_log.png": stripped_side(),
        BLOCK / "stripped_dawnwood_log_top.png": rings(True),
        BLOCK / "dawnwood_planks.png": planks(),
        BLOCK / "dawnwood_leaves.png": leaves(),
        BLOCK / "dawnwood_sapling.png": sapling(),
        BLOCK / "dawnwood_door_top.png": door(True),
        BLOCK / "dawnwood_door_bottom.png": door(False),
        BLOCK / "dawnwood_trapdoor.png": trapdoor(),
        ITEM / "dawnwood_door.png": door_item(),
        ITEM / "rare_seed.png": rare_seed(),
    }
    for path, img in out.items():
        if hand_finished.kept(path):  # the author's own drawing stands for it (HAND_FINISHED.md)
            continue
        path.parent.mkdir(parents=True, exist_ok=True)
        img.save(path)
    print(f"wrote {sum(not hand_finished.kept(p) for p in out)} dawnwood textures")


if __name__ == "__main__":
    main()

"""Cut flowers standing in set-down bottles as bud vases (the user, 2026-11-30: 一輪挿し - 誰が見ても美しくて、置きたくなる
ようなブロック; バニラの花のテクスチャをそのまま使い回さない; 全ての花に対応). Original pixel art, one flower to a bottle.

Every flower in vanilla's #minecraft:flowers has its own cut flower: one stem down the bottle's neck, its bloom and a
leaf or two. The stem and leaves - and most blooms - are drawn on two upright planes crossed at the stem: the front one
is turned to whoever put the flower in, the other shows its side. Each plane is drawn as a thin sheet seen from both
sides: its far face is its near face's picture the other way round, and a flower that looks one way has a back of its
own there (green sepals behind a sunflower's head), and a profile that faces forward from either side (a daisy's edge,
its yellow heart to the front). The two planes are models of their own (front and side), for the renderer leaves out
whichever is seen edge-on: a plane seen edge-on is a ragged seam down the middle of the bloom. A tulip's bloom is a cup
over the planes, open at its top: four walls with its petals' tips cut out of them, seen from inside too (the walls'
far faces, darker), a ring of inner petals inside, its dark heart at the bottom, on a narrower foot - one flower from
any side, its inside seen from above. The chorus flower is a sprig of its plant, built of boxes as the plant is: a purple stalk, an arm out to either
side with a closed bud on each, and the flower itself, a small purple cube turned a corner to the front, its blossom
opening at its top. Those boxes are the model that is always drawn.

Each is drawn at five heights: its stem whole; cut back a step and two by the Fine Shears; and raised a step and two,
for a flower standing behind others in a set of bottles (the renderer works out which, from the side it was put in
from), as a florist stands the back of an arrangement taller. A cut flower stands lower in the bottle, as a real one
cut at the foot does, keeping at least a block pixel of stem over the bottle's mouth; a raised one no higher than its
bloom still fits under the block's top. A leaf that would go under the water is stripped, as a florist strips it.

The pictures are 16 x 32 at two texels to a block pixel (the set-down bottle is three block pixels across, its neck
one: a flower in proportion to it is a few block pixels across). Rows 24-31 lie inside the bottle, seen through its
glass: only the stem goes there, down to the water. Light from the top left, as vanilla's. Every picture is mipmapped
as vanilla's flowers are (strict_cutout), so a stem half a block pixel wide does not thin away at a distance.

Each flower is drawn from text: a bloom (and whatever of the plant goes with it), the column its stem leaves it at,
its colours, how its stem stands and leans, and its leaves. Letters are colours of the flower's own palette; A-D are
the greens (dark to light: the shared ones, or the flower's own); '.' is clear.

- textures/block/vase/<flower>[_side|_back|_glow|_side_glow][_up2|_up1|_cut1|_cut2].png, <tulip>_cup.png,
  chorus_flower.png (+ .mcmeta); the Dead Twig's too (a cut flower wilted away, drawn as one of them)
- textures/item/cut_flower/<flower>.png and models/item/cut_flower/<flower>.json: each Cut Flower's icon, its own
  picture's bloom and stem cut clean at the foot (a tulip's cup and the chorus sprig drawn flat for it), chosen by the
  item's flower in items/cut_flower.json; and the Dead Twig's (items/dead_twig.json)
- models/vase_flower_front<height>/, vase_flower_side<height>/ (the planes), vase_flower<height>/ (a tulip's cup, the
  chorus sprig), vase_flower_glow_front<height>/, vase_flower_glow_side<height>/ - each <namespace>/<item>.json, found
  by item id (client/render/DishModels)

Run from the repo root:  python tools/textures/gen_vase_flowers.py
"""
import json
from pathlib import Path

from PIL import Image

import texkit

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/nookworks"
W, H = 16, 32
STEM_X = 7          # the stem's column; the planes cross at the block's middle, between columns 7 and 8
NECK_ROW = 24       # the first row inside the bottle (its mouth is at the top of this row, 4.5 block pixels up)
BASE = 16           # the row a bloom's foot stands on, its stem whole: 3.5 block pixels of stem show over the mouth
CUT = 3             # rows a step of the Fine Shears takes off the stem (a block pixel and a half)
LOWEST_FOOT = 21    # a bloom's foot never stands lower: a block pixel of stem stays over the mouth
LEAF_LOW = 22       # a leaf may reach down to this row; lower, it would be in the water, and is stripped
# the heights a flower is drawn at, in steps of CUT rows: raised (at the back of a set), whole, cut back
HEIGHTS = [(-2, "_up2"), (-1, "_up1"), (0, ""), (1, "_cut1"), (2, "_cut2")]
CLEAR = (0, 0, 0, 0)
MCMETA = {"texture": {"mipmap_strategy": "strict_cutout"}}

GREENS = {"A": (32, 76, 30), "B": (54, 114, 42), "C": (86, 154, 60), "D": (134, 192, 90)}
GREY_GREENS = {"A": (34, 38, 36), "B": (56, 62, 58), "C": (82, 90, 84), "D": (116, 124, 116)}     # the eyeblossom's
GOLD_GREENS = {"A": (84, 40, 12), "B": (132, 76, 20), "C": (184, 128, 38), "D": (226, 186, 78)}   # the golden dandelion's
ROSE_GREENS = {"A": (24, 56, 26), "B": (36, 84, 36), "C": (56, 118, 48), "D": (92, 156, 70)}      # dark, as a rose's
CORN_GREENS = {"A": (40, 70, 44), "B": (64, 102, 66), "C": (94, 136, 92), "D": (134, 172, 128)}   # the cornflower's grey-green
TULIP_GREENS = {"A": (34, 86, 40), "B": (62, 132, 60), "C": (100, 168, 84), "D": (150, 204, 120)}  # a tulip's broad blue-green
AZALEA_GREENS = {"A": (60, 84, 34), "B": (90, 112, 44), "C": (112, 146, 46), "D": (150, 178, 70)}

STEM = ((40, 92, 34), (62, 126, 46), (88, 152, 60))           # under water, the stem, its lit upper part
PALE_STEM = ((70, 116, 44), (100, 156, 64), (138, 188, 90))   # a dandelion's hollow stalk
DARK_STEM = ((26, 34, 18), (44, 56, 26), (62, 76, 36))        # the wither rose's
GREY_STEM = ((40, 36, 38), (62, 56, 58), (86, 78, 80))        # the eyeblossom's
TWIG = ((64, 40, 30), (92, 60, 44), (120, 82, 60))            # a cherry branch, the azalea's twig
CHORUS = ((70, 40, 72), (100, 64, 102), (132, 96, 134))       # a chorus stalk
BROWN_STEM = ((84, 36, 12), (118, 56, 20), (150, 80, 30))      # the golden dandelion's
TEAL_STEM = ((22, 70, 52), (32, 96, 70), (46, 124, 90))       # the torchflower's
ROSE_STEM = ((26, 60, 28), (40, 88, 38), (60, 116, 50))       # a rose's, darker, with thorns

# leaves, drawn out to the right of the stem from the row they leave it (the last row); mirrored for the left
LEAVES = {
    "small": ["..CD",
              ".BC.",
              "AB.."],
    "long": ["....D",
             "...CB",
             "..CB.",
             ".BB..",
             "AB..."],
    "broad": ["..CD.",
              ".CCCB",
              "BCCB.",
              "ABB..",
              "A...."],
    "jagged": [".D.D",
               "CCCB",
               "BBA.",
               "A..."],
    "round": [".CD",
              "CCB",
              "BB.",
              "A.."],
    # a tulip's: one broad blade clasping the stem low, rising beside it and turning out at its tip
    "blade": ["..D",
              ".CD",
              ".CB",
              "CCB",
              "CB.",
              "CB.",
              "B..",
              "A.."],
    "narrow": ["...D",
               "..C.",
               ".CB.",
               "B...",
               "A..."],
    # a rose's: a leaflet on a short stalk, its edge toothed
    "serrated": [".D.D",
                 "DCCB",
                 ".CBA",
                 "BA..",
                 "A..."],
}


class Sprite:
    def __init__(self, w=W, h=H):
        self.img = Image.new("RGBA", (w, h), CLEAR)
        self.px = self.img.load()
        self.w, self.h = w, h
        self.glowing = set()

    def put(self, x, y, c):
        if 0 <= x < self.w and 0 <= y < self.h and c is not None:
            self.px[x, y] = tuple(c[:3]) + (255,)

    def art(self, rows, x0, y0, colours, glow=""):
        for dy, line in enumerate(rows):
            for dx, ch in enumerate(line):
                if ch not in ". ":
                    self.put(x0 + dx, y0 + dy, colours[ch])
                    if ch in glow:
                        self.glowing.add((x0 + dx, y0 + dy))

    def glow_of(self, finished):
        """{@code finished} with all but the glowing pixels cleared: drawn over the flower at full light."""
        img = Image.new("RGBA", (self.w, self.h), CLEAR)
        src = finished.load()
        for x, y in self.glowing:
            img.putpixel((x, y), src[x, y])
        return img


def stem_x(row, attach_row, lean):
    """The stem's column at {@code row}: {@code lean} is [(k, dx)] - within k rows under the bloom, dx over."""
    dx = 0
    for k, shift in lean:
        if row <= attach_row + k:
            dx = shift
    return STEM_X + dx


def foot(spec, drop):
    """The row a flower's bloom stands on, its stem cut back {@code drop} rows (raised, when it is less than none): never
    so low that no stem shows, nor so high that the bloom would go over the picture's top - or, for a cup or a sprig,
    over the block's."""
    whole = BASE - spec.get("rise", 0)
    if drop <= 0:
        if spec.get("cup"):
            highest = 7
        elif spec.get("sprig"):
            highest = 5
        else:
            highest = max(len(spec["art"]), len(spec.get("side") or [])) - 1
        return max(whole + drop, highest, 0)
    return min(whole + drop, max(whole, spec.get("lowest", LOWEST_FOOT)))


def draw(spec, drop, which, water=NECK_ROW):
    """One picture of {@code spec} cut back {@code drop} rows: "front", "side" or "back". Its stem is darker from row
    {@code water} down, under the water and the glass."""
    s = Sprite()
    rows = spec["art"]
    attach = spec["attach"]
    if which == "side" and spec.get("side"):
        rows, attach = spec["side"], spec.get("side_attach", attach)
    elif which == "back" and spec.get("back"):
        rows = [line.translate(str.maketrans(spec["back"])) for line in rows]
    greens = spec.get("greens", GREENS)
    colours = {**greens, **spec["colours"]}
    attach_row = foot(spec, drop)
    lean = spec.get("lean", [])
    dark, mid, lit = spec.get("stem", STEM)
    for y in range(H - 1, attach_row - (1 if spec.get("cup") else 0), -1):
        c = dark if y >= water else (lit if y <= attach_row + 2 else mid)
        s.put(stem_x(y, attach_row, lean), y, c)
        if spec.get("thorns") and y < NECK_ROW - 1 and y % 4 == 1:
            s.put(stem_x(y, attach_row, lean) + (1 if y % 8 == 1 else -1), y, dark)
    for row_k, where, shape in spec.get("leaves", []):
        y = attach_row + row_k  # the row it leaves the stem
        if y > LEAF_LOW:
            continue  # it would be under the water: stripped
        leaf = LEAVES[shape]
        x = stem_x(y, attach_row, lean)
        for dy, line in enumerate(leaf):
            for dx, ch in enumerate(line):
                if ch in ". ":
                    continue
                yy = y - (len(leaf) - 1) + dy
                if yy > LEAF_LOW:
                    continue
                xx = x + 1 + dx if where > 0 else x - 1 - dx
                s.put(xx, yy, greens[ch])
    if rows:
        x0 = stem_x(attach_row, attach_row, lean) - attach
        s.art(rows, x0, attach_row - len(rows) + 1, colours, spec.get("glow", ""))
    return s


def cup_picture(spec):
    """A tulip's cup on one 16 x 16 picture: its wall seen from outside at the top left, from inside beside it, its
    heart beside that; under them its foot's side and underside, and the walls' underside."""
    cup = spec["cup"]
    colours = {**spec.get("greens", GREENS), **spec["colours"]}
    s = Sprite(16, 16)
    w = len(cup["outer"][0])
    fw = len(cup["foot"][0])
    s.art(cup["outer"], 0, 0, colours)
    s.art(cup["inner"], w, 0, colours)
    s.art(cup["heart"], 2 * w, 0, colours)
    s.art(cup["foot"], 0, 6, colours)
    s.art(cup["under"], fw, 6, colours)
    s.art(cup["base"], 10, 6, colours)
    s.art(cup["ring_out"], 0, 11, colours)
    s.art(cup["ring_in"], len(cup["ring_out"][0]), 11, colours)
    return s


def cup_elements(spec, drop):
    """A tulip's cup standing on the stem's top, in block pixels: a narrower foot, and on it four walls, each with a face
    out and a face in (the one's picture the other's the other way round, so their cut-outs meet), the heart lying at
    their foot, and a smaller ring of inner petals inside, turned an eighth. Its walls are whole at the bottom: the
    foot's narrowing is a box of its own, so no wall seen edge-on shows a sliver of its cut-out foot."""
    cup = spec["cup"]
    w, h = len(cup["outer"][0]), len(cup["outer"])
    fw, fh = len(cup["foot"][0]), len(cup["foot"])
    y0 = 0.5 + (H - foot(spec, drop)) / 2  # the top of the stem's last row
    y1 = y0 + fh / 2                       # the walls' foot, where the heart lies
    y2 = y1 + h / 2
    lo, hi = 8 - w / 4, 8 + w / 4
    flo, fhi = 8 - fw / 4, 8 + fw / 4
    t = "#cup"
    out = {"uv": [0, 0, w, h], "texture": t}
    inside = {"uv": [2 * w, 0, w, h], "texture": t}
    foot_side = {"uv": [0, 6, fw, 6 + fh], "texture": t}
    walls = [
        {"from": [lo, y1, lo], "to": [hi, y2, hi], "shade_direction_override": "up",
         "faces": {"north": out, "south": out, "east": out, "west": out,
                   "down": {"uv": [10, 6, 10 + w, 6 + w], "texture": t}}},
        {"from": [lo, y1, hi], "to": [hi, y2, hi], "shade_direction_override": "up", "faces": {"north": inside}},
        {"from": [lo, y1, lo], "to": [hi, y2, lo], "shade_direction_override": "up", "faces": {"south": inside}},
        {"from": [hi, y1, lo], "to": [hi, y2, hi], "shade_direction_override": "up", "faces": {"west": inside}},
        {"from": [lo, y1, lo], "to": [lo, y2, hi], "shade_direction_override": "up", "faces": {"east": inside}},
        {"from": [lo, y1, lo], "to": [hi, y1, hi], "shade_direction_override": "up",
         "faces": {"up": {"uv": [2 * w, 0, 3 * w, w], "texture": t}}},
    ]
    # inside them a ring of inner petals, smaller and turned an eighth: seen between the outer petals' tips and from
    # above, the petals in two layers round the heart, a mouth no longer square (the second review)
    rw, rh = len(cup["ring_out"][0]), len(cup["ring_out"])
    rlo, rhi = 8 - rw / 4, 8 + rw / 4
    ry2 = y1 + rh / 2
    ring_out = {"uv": [0, 11, rw, 11 + rh], "texture": t}
    ring_in = {"uv": [2 * rw, 11, rw, 11 + rh], "texture": t}
    turn = {"origin": [8, y1, 8], "axis": "y", "angle": 45}
    turned = [
        {"from": [rlo, y1, rlo], "to": [rhi, ry2, rhi], "shade_direction_override": "up", "rotation": turn,
         "faces": {"north": ring_out, "south": ring_out, "east": ring_out, "west": ring_out}},
        {"from": [rlo, y1, rhi], "to": [rhi, ry2, rhi], "shade_direction_override": "up", "rotation": turn, "faces": {"north": ring_in}},
        {"from": [rlo, y1, rlo], "to": [rhi, ry2, rlo], "shade_direction_override": "up", "rotation": turn, "faces": {"south": ring_in}},
        {"from": [rhi, y1, rlo], "to": [rhi, ry2, rhi], "shade_direction_override": "up", "rotation": turn, "faces": {"west": ring_in}},
        {"from": [rlo, y1, rlo], "to": [rlo, ry2, rhi], "shade_direction_override": "up", "rotation": turn, "faces": {"east": ring_in}},
    ]
    return [
        {"from": [flo, y0, flo], "to": [fhi, y1, fhi], "shade_direction_override": "up",
         "faces": {"north": foot_side, "south": foot_side, "east": foot_side, "west": foot_side,
                   "down": {"uv": [fw, 6, 2 * fw, 6 + fw], "texture": t}}},
    ] + walls + turned


# The chorus flower's sprig. Its picture is 32 x 32, so a uv unit is a block pixel at two texels to it, as the others'.
CHORUS_COLOURS = {"P": (86, 50, 90), "p": (118, 80, 122), "q": (148, 110, 150), "Q": (180, 144, 182),
                  "w": (234, 214, 238), "h": (254, 246, 255)}
CHORUS_ART = {
    # (texel x, y): rows
    (0, 0): ["Q", "q", "q", "p", "q", "q", "Q", "q", "p", "q", "q", "Q", "q", "q", "p", "q", "Q", "q", "p", "q"],  # stalk
    (30, 0): ["QQ", "qp"],                                                 # a joint's face, a pixel square
    (0, 20): ["pqqQqqq"],                                                  # an arm, its end at the left
    (4, 0): ["qwwq", "pqqp", "pqqp", "PppP"],                              # the flower's side: purple, its petals over
    (10, 0): ["qwwq", "whhw", "whhw", "qwwq"],                             # its top: the blossom opening
    (16, 0): ["PppP", "pqqp", "pqqp", "PppP"],                             # its foot
    (4, 6): ["qwq", "pqp", "PpP"],                                         # the larger bud's side, white at its tip
    (8, 6): ["qwq", "whw", "qwq"],                                         # its top, about to open
    (12, 6): ["PpP", "pqp", "PpP"],                                        # its foot
    (16, 6): ["wq", "pP"],                                                 # the smaller bud's side
    (20, 6): ["wh", "hw"],                                                 # its top
    (24, 6): ["pP", "Pp"],                                                 # its foot
}


def chorus_picture():
    s = Sprite(32, 32)
    for (x, y), rows in CHORUS_ART.items():
        s.art(rows, x, y, CHORUS_COLOURS)
    return s


def chorus_elements(spec, drop):
    """The chorus sprig, in block pixels: a stalk half a pixel square from the bottle's floor to the flower, the flower a
    cube on its top; an arm out to the left from a thicker joint two pixels under it, turning up to the larger bud, and
    a shorter one out to the right a pixel under it, to the smaller bud - the plant's knobbly right angles."""
    top = 0.5 + (H - foot(spec, drop)) / 2  # the flower's foot
    t = "#chorus"
    cap = {"uv": [0, 0, 0.5, 0.5], "texture": t}

    def column(x, z, y0, y1):
        side = {"uv": [0, 0, 0.5, y1 - y0], "texture": t}
        return {"from": [x, y0, z], "to": [x + 0.5, y1, z + 0.5], "shade_direction_override": "up",
                "faces": {"north": side, "south": side, "east": side, "west": side, "up": cap, "down": cap}}

    def arm(x0, x1, y0, end):
        a = {"uv": [0, 10, x1 - x0, 10.5], "texture": t}
        return {"from": [x0, y0, 7.75], "to": [x1, y0 + 0.5, 8.25], "shade_direction_override": "up",
                "faces": {"north": a, "south": a, "up": a, "down": a, end: cap}}

    def cube(cx, y0, size, side_uv, top_uv, foot_uv):
        # turned a quarter about its stalk, a corner to the front: from any side it shows two faces and its top, a
        # cube, not a sign held up on a stick
        side = {"uv": side_uv, "texture": t}
        return {"from": [cx - size / 2, y0, 8 - size / 2], "to": [cx + size / 2, y0 + size, 8 + size / 2], "shade_direction_override": "up",
                "rotation": {"origin": [cx, y0, 8], "axis": "y", "angle": 45},
                "faces": {"north": side, "south": side, "east": side, "west": side,
                          "up": {"uv": top_uv, "texture": t}, "down": {"uv": foot_uv, "texture": t}}}

    knot = {"uv": [15, 0, 16, 1], "texture": t}
    return [
        column(7.75, 7.75, 0.5, top),
        {"from": [7.5, top - 2.25, 7.5], "to": [8.5, top - 1.25, 8.5], "shade_direction_override": "up",
         "faces": {"north": knot, "south": knot, "east": knot, "west": knot, "up": knot, "down": knot}},
        arm(4.5, 7.75, top - 2, "west"),
        column(4.5, 7.75, top - 1.5, top - 0.5),
        cube(4.75, top - 0.5, 1.5, [2, 3, 3.5, 4.5], [4, 3, 5.5, 4.5], [6, 3, 7.5, 4.5]),
        arm(8.25, 11.0, top - 1, "east"),
        column(10.5, 7.75, top - 0.5, top + 0.25),
        cube(10.75, top + 0.25, 1.0, [8, 3, 9, 4], [10, 3, 11, 4], [12, 3, 13, 4]),
        cube(8.0, top, 2.0, [2, 0, 4, 2], [5, 0, 7, 2], [8, 0, 10, 2]),
    ]


def petals(o, d, m, l, h):
    return {"o": o, "d": d, "m": m, "l": l, "h": h}


FLOWERS = {
    "dandelion": {
        # a flat head of rays, lit at their tips, on a hollow stalk
        "art": ["..y.y..",
                ".yhyhy.",
                "yhlllhy",
                ".ylmly.",
                "yhlllhy",
                ".yhyhy.",
                "..yBy.."],
        "side": ["y..",
                 "hy.",
                 "lB.",
                 "mB.",
                 "lB.",
                 "hy.",
                 ".B."],
        "attach": 3, "side_attach": 1, "stem": PALE_STEM, "rise": 1, "back": {"l": "B", "m": "C", "h": "y"},
        "colours": {"y": (236, 176, 34), "h": (255, 236, 120), "l": (255, 216, 64), "m": (226, 160, 30)},
    },
    "golden_dandelion": {
        # gem-bright: a golden star of rays with a white glint, on vanilla's red-brown stalk with gold-brown leaves
        "art": ["h..h..h",
                ".hGGGh.",
                ".GhsGG.",
                "hGsoGGh",
                ".GGoGG.",
                ".hGGGh.",
                "...o..."],
        "attach": 3, "stem": BROWN_STEM, "greens": GOLD_GREENS,
        "colours": {"h": (255, 240, 150), "G": (232, 178, 30), "s": (255, 255, 236), "o": (170, 92, 18)},
        "leaves": [(4, -1, "small"), (6, 1, "narrow")],
    },
    "poppy": {
        "art": [".hl.lh.",
                "hllmlll",
                "lmkkkmm",
                "lmkgkmd",
                "dmmkmmd",
                ".dmmmd.",
                "..dBd.."],
        "side": ["hl...",
                 "lmm..",
                 "lmmd.",
                 ".mmd.",
                 "..dB."],
        "back": {"k": "m", "g": "B"},
        "attach": 3, "side_attach": 3, "lean": [(3, 1)],
        "colours": {**petals((96, 18, 16), (150, 26, 26), (200, 38, 36), (238, 64, 54), (255, 120, 100)),
                    "k": (30, 22, 20), "g": (70, 110, 42)},
        "leaves": [(5, -1, "jagged")],
    },
    "blue_orchid": {
        "art": ["...l.....",
                "..lhm....",
                ".lhchm.l.",
                "..lmd.lhm",
                "...mB.lcm",
                "....B..m.",
                "....B.B..",
                ".....BB..",
                ".....B..."],
        "attach": 5, "rise": 1,
        "colours": {**petals((16, 80, 150), (26, 120, 200), (40, 164, 236), (90, 206, 252), (190, 238, 255)),
                    "c": (236, 252, 255)},
        "leaves": [(4, 1, "small")],
    },
    "allium": {
        "art": ["..hll..",
                ".hlhlm.",
                "hlmlmmd",
                "lhlmlmd",
                "lmlmmmd",
                ".dmmmd.",
                "..ddd..",
                "...B..."],
        "attach": 3, "rise": 3,
        "colours": petals((86, 50, 120), (126, 78, 172), (170, 106, 224), (206, 158, 244), (236, 212, 254)),
    },
    "azure_bluet": {
        "art": [".w...w.",
                "wyw.wyw",
                ".s.w.s.",
                "..wyw..",
                "..Bs.B.",
                ".w.BB..",
                "wyw.B..",
                ".sB.B..",
                "..BBB..",
                "...B..."],
        "attach": 3,
        "colours": {"w": (250, 250, 250), "s": (200, 220, 222), "y": (250, 214, 64)},
        "leaves": [(3, -1, "small")],
    },
    "oxeye_daisy": {
        "art": ["..w.w..",
                ".wwsww.",
                "wsyyysw",
                "wsyoysw",
                "wsyyysw",
                ".wwsww.",
                "..wBw.."],
        # seen edge-on: the ring of petals a thin upright line, its yellow heart standing out in front (to the left)
        "side": [".w.",
                 ".sw",
                 "oyw",
                 "oyw",
                 "oyw",
                 ".sw",
                 ".B."],
        "back": {"y": "C", "o": "B"},
        "attach": 3, "side_attach": 1, "lean": [(3, -1)], "rise": 1,
        "colours": {"w": (250, 250, 248), "s": (206, 222, 222), "y": (252, 206, 54), "o": (214, 142, 30)},
        "leaves": [(5, 1, "small")],
    },
    "cornflower": {
        "art": [".l.h.l.",
                "lmlhlml",
                ".mmdmm.",
                "lmdkdml",
                ".mmdmm.",
                "..BCB..",
                "...B..."],
        "back": {"k": "m", "d": "m"},
        "attach": 3, "rise": 1, "greens": CORN_GREENS,
        "colours": {**petals((40, 56, 160), (60, 84, 204), (92, 128, 236), (134, 164, 248), (196, 214, 255)),
                    "k": (76, 46, 150)},
        "leaves": [(4, -1, "narrow"), (7, 1, "narrow")],
    },
    "lily_of_the_valley": {
        # an arching stalk, white bells hanging under it on short stalks, smaller toward its tip, beside a broad leaf
        "art": ["..BBBBB..",
                ".B..B..B.",
                ".B.www.B.",
                "B..wsw.ww",
                "B.......s",
                "B.w......",
                "Bwsw.....",
                "B........",
                "B........"],
        # end-on, the bells hang either side of the stalk
        "side": [".B.",
                 ".Bw",
                 ".Bs",
                 "wB.",
                 "sB.",
                 ".Bw",
                 ".Bs",
                 ".B.",
                 ".B."],
        "attach": 0, "side_attach": 1, "rise": 2,
        "colours": {"w": (252, 252, 252), "s": (214, 216, 216)},
        "leaves": [(4, -1, "broad")],
    },
    "wither_rose": {
        "art": ["..lhl..",
                ".lmhmd.",
                "lmdlhmd",
                "dmhdmdd",
                ".ddmdd.",
                "..oAo.."],
        "attach": 3, "stem": DARK_STEM, "thorns": True,
        "colours": {"h": (126, 110, 98), "l": (88, 74, 66), "m": (54, 42, 36), "d": (32, 24, 22), "o": (18, 14, 12),
                    "A": (40, 50, 22)},
        "greens": {"A": (24, 32, 16), "B": (40, 50, 22), "C": (58, 70, 32), "D": (80, 92, 46)},
        "leaves": [(4, -1, "serrated")],
    },
    "torchflower": {
        "art": ["...h...",
                "..hy...",
                "..yyo..",
                ".yyoo..",
                ".yoor..",
                ".ooor..",
                "..orr..",
                ".TrrT..",
                "T.TT.T.",
                "...T..."],
        "attach": 3, "stem": TEAL_STEM, "rise": 2,
        "colours": {"h": (255, 250, 196), "y": (252, 224, 84), "o": (246, 150, 40), "r": (206, 60, 28), "T": (30, 104, 72)},
    },
    "open_eyeblossom": {
        # opened wide as an eye: pale petals spread either way, a glowing orange slit at its heart
        "art": ["h.......h",
                "lh.....hl",
                ".lhlmlhl.",
                ".lcceccl.",
                "..ceeec..",
                "...lml...",
                "....G...."],
        "side": [".h.",
                 "hl.",
                 "el.",
                 "cl.",
                 ".m.",
                 ".m.",
                 ".G."],
        "back": {"c": "m", "e": "m"},
        "attach": 4, "side_attach": 1, "stem": GREY_STEM, "greens": GREY_GREENS, "glow": "ce", "rise": 1,
        "colours": {"h": (252, 248, 252), "l": (230, 222, 232), "m": (180, 164, 178), "c": (240, 164, 56),
                    "e": (236, 112, 20), "G": (62, 56, 58)},
        "leaves": [(4, -1, "narrow"), (6, 1, "small")],
    },
    "closed_eyeblossom": {
        # its petals shut into a pointed grey bud
        "art": ["..h..",
                ".hl..",
                ".hlm.",
                ".lmm.",
                "lmmmd",
                ".lmd.",
                "..d..",
                "..G.."],
        "attach": 2, "stem": GREY_STEM, "greens": GREY_GREENS, "rise": 1,
        "colours": {"h": (190, 178, 188), "l": (150, 138, 148), "m": (118, 106, 112), "d": (84, 74, 78), "G": (62, 56, 58)},
        "leaves": [(4, 1, "narrow"), (6, -1, "small")],
    },
    "sunflower": {
        "art": ["...lhl...",
                ".hlmlmh..",
                ".lmbcbml.",
                "lmbcscbml",
                "hmcsbscmh",
                "lmbcscbml",
                ".lmbcbml.",
                ".dlmlmld.",
                "...dBd..."],
        "side": [".hl.",
                 ".cml",
                 "bcbm",
                 "cscm",
                 "bcbm",
                 ".cml",
                 ".md.",
                 ".B.."],
        "back": {"b": "B", "c": "C", "s": "A"},
        "attach": 4, "side_attach": 1, "rise": 4,
        "colours": {"d": (210, 120, 30), "m": (244, 182, 40), "l": (255, 212, 64), "h": (255, 236, 120),
                    "b": (70, 42, 22), "c": (110, 70, 34), "s": (152, 100, 48)},
        "leaves": [(4, 1, "broad")],
    },
    "lilac": {
        # a cone of small four-petalled florets round a green stalk, with gaps between them, widest low down
        "art": ["....h....",
                "...hlh...",
                "..h.m.h..",
                ".hlhBhlh.",
                "..m.B.m..",
                ".h..B..h.",
                "hlh.B.hlh",
                ".d.hBh.d.",
                "...lBl...",
                "...dBd...",
                "....B...."],
        "attach": 4, "rise": 3,
        "colours": petals((132, 62, 108), (170, 86, 140), (206, 118, 172), (232, 160, 206), (250, 206, 236)),
        "leaves": [(5, 1, "small")],
    },
    "peony": {
        # a ruffled bloom, its petals in rows round a darker heart, lit at their scalloped edges, on a collar of sepals
        "art": ["..hl.lh..",
                ".hlmhmlh.",
                "hlmdldmlh",
                "lmdhmhdml",
                "hmlmdmlmh",
                ".lmdmdml.",
                "..dmmmd..",
                ".CBdodBC.",
                "..CBABC.."],
        "side": [".hl.lh.",
                 "hlmhmlh",
                 "lmdldml",
                 ".dmmmd.",
                 "..dod..",
                 ".CBABC."],
        "attach": 4, "side_attach": 3, "rise": 1,
        "colours": petals((150, 64, 104), (190, 96, 140), (226, 140, 184), (244, 184, 216), (255, 224, 240)),
        "leaves": [(4, -1, "broad")],
    },
    "rose_bush": {
        # a rose: its petals wound in a spiral round its heart, the stem dark and thorned, toothed leaflets
        "art": ["..lhl..",
                ".lmhml.",
                "lmdlhmd",
                "lmhdmmd",
                "dmmhmdd",
                ".dmmdd.",
                "..ABA.."],
        "attach": 3, "lean": [(4, 1)], "stem": ROSE_STEM, "greens": ROSE_GREENS, "thorns": True, "rise": 1,
        "colours": petals((96, 16, 16), (136, 26, 24), (192, 36, 40), (236, 50, 46), (255, 100, 88)),
        "leaves": [(3, -1, "serrated"), (6, 1, "serrated")],
    },
    "pitcher_plant": {
        "art": [".p.vp..",
                "pvpvvp.",
                ".tTTt..",
                ".tTTt..",
                "tTTTTk.",
                "tTttTk.",
                ".tTTk..",
                "..tk...",
                "...B..."],
        "attach": 3, "rise": 3,
        "colours": {"p": (120, 84, 204), "v": (188, 158, 255), "t": (124, 214, 200), "T": (112, 168, 200),
                    "k": (78, 86, 152)},
        "leaves": [(3, -1, "long")],
    },
    "flowering_azalea": {
        # a twig of azalea: rounded clusters of its small leaves, and two open pink flowers
        "art": ["..PhP....",
                ".PhcP.AA.",
                "..PP.ABCA",
                ".AA.t.AA.",
                "ABCAt....",
                ".AA.t.PhP",
                "....tPhcP",
                "....t.PP.",
                "....t...."],
        "attach": 4, "stem": TWIG, "greens": AZALEA_GREENS,
        "colours": {"P": (208, 112, 226), "h": (242, 190, 250), "c": (150, 70, 132), "t": (96, 76, 46)},
    },
    "cherry_leaves": {
        "art": ["..pPp....",
                ".pPhPp.pP",
                "..pPp.pPh",
                "...t..tp.",
                "....t.t..",
                ".pP..tt..",
                "pPhp.t...",
                ".pPtt....",
                "...t....."],
        "attach": 3, "stem": TWIG, "rise": 2,
        "colours": {"p": (238, 146, 196), "P": (250, 196, 228), "h": (255, 236, 246), "t": (106, 70, 52)},
    },
    "pink_petals": {
        "art": [".P.P...",
                "PpPpP..",
                ".PcP.P.",
                "..B.PcP",
                "..B..P.",
                "...BB..",
                "...B..."],
        "attach": 3, "lean": [(3, 1)],
        "colours": {"P": (250, 186, 224), "p": (238, 130, 186), "c": (232, 96, 160)},
        "leaves": [(3, -1, "round")],
    },
    "wildflowers": {
        # a few florets of the meadow on a branched stalk: two yellow, one white
        "art": [".y......",
                "yoy...w.",
                ".y...wsw",
                ".B.y..w.",
                "..yoyB..",
                "..BBy...",
                "...BB...",
                "...B...."],
        "attach": 3, "lean": [(3, -1)],
        "colours": {"y": (254, 214, 58), "o": (232, 160, 34), "w": (250, 254, 254), "s": (214, 180, 70)},
        "leaves": [(3, 1, "small")],
    },
    "chorus_flower": {
        # a sprig of the chorus plant, built of boxes as the plant is (chorus_elements)
        "art": [], "attach": 0, "rise": 1, "lowest": 19, "sprig": True, "colours": {},
        # in the hand, drawn flat: the flower on its stalk, a bud on an arm either side
        "icon_art": ["..qwwwq..",
                     "..whhhw..",
                     "..pqwqp..",
                     "...PpP...",
                     "wq..p....",
                     "qp..p..wq",
                     ".p..p..qp",
                     ".pppp..p.",
                     "....pppp.",
                     "....p...."],
        "icon_attach": 4, "icon_colours": "chorus",
    },
    "spore_blossom": {
        # its pink bloom over the rosette of leaves it hangs from in a cave, stood the right way up
        "art": ["..pPp..",
                ".pPhPp.",
                "pPPcPPp",
                ".pPPPp.",
                "BC.p.CB",
                ".BCBCB.",
                "..BBB..",
                "...B..."],
        "attach": 3,
        "colours": {"p": (220, 92, 170), "P": (246, 116, 190), "h": (254, 170, 220), "c": (124, 54, 96)},
    },
    "cactus_flower": {
        "art": [".h.l.h.",
                "hlhlhll",
                "llmlmmd",
                ".lmmmd.",
                "..gGg.."],
        "side": ["h.l..",
                 "hlhl.",
                 "lmmd.",
                 ".gG.."],
        "back": {"m": "l", "h": "l"},
        "attach": 3, "side_attach": 2,
        "colours": {"h": (255, 186, 180), "l": (248, 136, 134), "m": (212, 112, 136), "d": (160, 86, 120),
                    "g": (100, 150, 50), "G": (82, 124, 38)},
    },
    "mangrove_propagule": {
        # the long pod of a mangrove seedling, two young leaves opening at its top, its foot gone brown
        "art": ["D.....D",
                "CD...DB",
                ".CC.CB.",
                "..BCB..",
                "...p...",
                "..lpq..",
                "..lpq..",
                "..lpq..",
                "..lpq..",
                "...pq.."],
        "attach": 3, "stem": PALE_STEM,
        "colours": {"l": (150, 206, 110), "p": (104, 170, 72), "q": (70, 128, 50)},
    },
}
for tulip, (colour, heart) in {
        "red_tulip": ([(96, 16, 18), (140, 24, 26), (206, 40, 38), (242, 72, 62), (255, 138, 120)], (34, 14, 16)),
        "orange_tulip": ([(120, 56, 14), (160, 74, 20), (222, 118, 30), (250, 160, 52), (255, 204, 124)], (84, 40, 12)),
        "white_tulip": ([(110, 136, 136), (150, 176, 176), (208, 222, 222), (240, 244, 244), (255, 255, 255)],
                        (186, 196, 104)),
        "pink_tulip": ([(140, 86, 160), (176, 116, 196), (226, 166, 238), (246, 206, 250), (255, 238, 255)],
                       (112, 118, 168))}.items():
    # a tulip's cup: its front petal's tip at the middle of each wall, the petals beside it showing their tips at its
    # corners, darker where it curves under to its foot; inside, darker, and at the bottom its heart - a blotch, six
    # stamens round a pale pistil
    FLOWERS[tulip] = {
        "art": [],
        "attach": 0, "rise": 1, "greens": TULIP_GREENS,
        "cup": {"outer": ["..h..",
                          "m.l.m",
                          "mlhlm",
                          "dllld",
                          "ddmdd"],
                "inner": ["..m..",
                          "d.m.d",
                          "dmmmd",
                          "ddmdd",
                          "oKKKo"],
                "heart": ["oKKKo",
                          "KKyKK",
                          "KyYyK",
                          "KKyKK",
                          "oKKKo"],
                "foot": ["dmd",
                         "odo"],
                "under": ["odo",
                          "oBo",
                          "odo"],
                "base": ["odddo",
                         "ddddd",
                         "ddodd",
                         "ddddd",
                         "odddo"],
                # the inner petals: lit where they show over the outer ones, darker inside
                "ring_out": [".h.",
                             "lhl",
                             "mlm",
                             "mmm",
                             "dmd"],
                "ring_in": [".m.",
                            "dmd",
                            "ddd",
                            "ddd",
                            "odo"]},
        "colours": {**petals(*colour), "K": heart, "y": (236, 196, 64), "Y": (210, 226, 140)},
        "leaves": [(6, 1, "blade")],
        # in the hand, the cup drawn flat: its wall over its foot
        "icon_art": ["..h..",
                     "m.l.m",
                     "mlhlm",
                     "dllld",
                     "ddmdd",
                     ".dmd.",
                     "..o.."],
        "icon_attach": 2,
    }
# what a cut flower wilts to (models in the nookworks namespace, by the Dead Twig's id): a bare stalk bent over at its
# top where the bloom shrivelled, two leaves curled dry on it
FLOWERS["dead_twig"] = {
    "art": ["..DDd....",
            ".D..Dd...",
            "....Db...",
            ".....b...",
            "..dD.b...",
            "...Ddb.Dd",
            ".....bD..",
            ".....b..."],
    "attach": 5, "rise": 1, "namespace": "nookworks",
    "stem": ((66, 52, 36), (100, 80, 54), (128, 104, 70)),
    "colours": {"b": (104, 82, 56), "d": (176, 140, 86), "D": (118, 86, 52)},
}
# a cut flower of another mod's flower, in the hand: a plain pale five-petalled one (in a vase it is drawn as its plant)
GENERIC = {
    "art": ["..p.p..",
            ".pPpPp.",
            "pPPyPPp",
            ".pPPPp.",
            "..pBp.."],
    "attach": 3, "rise": 1,
    "colours": {"p": (232, 168, 198), "P": (250, 212, 230), "y": (250, 214, 64)},
    "leaves": [(4, -1, "small")],
}
# item id -> the flower it is drawn as, where two share one
SAME_AS = {"flowering_azalea_leaves": "flowering_azalea"}


def finished(img, seed):
    return texkit.shade(img, seed, material="plain", clusters=0.3, grain=0.04, size=3, reach=1)


def front_planes(lift=0.0, back=True):
    """The front plane, facing south (the renderer turns it to the viewer): a thin sheet, its far face (north) its near
    face's picture the other way round, as the sheet seen from behind would. With {@code lift}, each face stands that
    far off the plane on its own side: a glow drawn over the flower, not into it. Without {@code back}, no far face (a
    glow has nothing to light there)."""
    y0, y1 = 0.5, 0.5 + H / 2
    elements = [{"from": [4, y0, 8 + lift], "to": [12, y1, 8 + lift], "shade_direction_override": "up",
                 "faces": {"south": {"uv": [0, 0, 16, 16], "texture": "#front"}}}]
    if back:
        elements.append({"from": [4, y0, 8 - lift], "to": [12, y1, 8 - lift], "shade_direction_override": "up",
                         "faces": {"north": {"uv": [16, 0, 0, 16], "texture": "#back"}}})
    return elements


def side_planes(lift=0.0):
    """The side plane, crossing the front one at the stem, east and west as the front one's south and north."""
    y0, y1 = 0.5, 0.5 + H / 2
    return [{"from": [8 + lift, y0, 4], "to": [8 + lift, y1, 12], "shade_direction_override": "up",
             "faces": {"east": {"uv": [0, 0, 16, 16], "texture": "#side"}}},
            {"from": [8 - lift, y0, 4], "to": [8 - lift, y1, 12], "shade_direction_override": "up",
             "faces": {"west": {"uv": [16, 0, 0, 16], "texture": "#side"}}}]


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes((json.dumps(data, indent=2) + "\n").encode("utf-8"))


def save(img, path):
    img.save(path)
    write(Path(str(path) + ".mcmeta"), MCMETA)


def model(folder, item, textures, elements, namespace="minecraft"):
    write(ASSETS / f"models/{folder}/{namespace}/{item}.json", {
        "render_type": "minecraft:cutout", "ambientocclusion": False, "textures": textures, "elements": elements})


CUT_END = (176, 214, 128)  # the clean cut at a stem's foot, the pale inside of it


def icon(spec, seed):
    """A cut flower's icon, 16 x 16: its picture's bloom and stem (a cup or a sprig drawn flat), from a row over the
    bloom down, its stem alone in the last two rows and cut clean at the foot."""
    flat = dict(spec)
    if spec.get("icon_art"):
        flat["art"], flat["attach"] = spec["icon_art"], spec["icon_attach"]
        flat.pop("cup", None)
        flat.pop("sprig", None)
        if spec.get("icon_colours") == "chorus":
            flat["colours"], flat["stem"] = CHORUS_COLOURS, CHORUS
    img = finished(draw(flat, 0, "front", water=H).img, seed)
    px = img.load()
    top = min(y for y in range(H) for x in range(W) if px[x, y][3])
    y0 = max(0, min(top - 1, H - 16))
    out = img.crop((0, y0, 16, y0 + 16))
    o = out.load()
    stem = foot(flat, 0)
    for y in (14, 15):
        column = stem_x(y0 + y, stem, flat.get("lean", []))
        for x in range(16):
            if x != column:
                o[x, y] = CLEAR
    o[stem_x(y0 + 15, stem, flat.get("lean", [])), 15] = CUT_END + (255,)
    return out


def write_items(icons):
    """The Cut Flower's icon by its flower ({@code icons}: picture name -> the item ids drawn so), and the Dead Twig's."""
    tex = ASSETS / "textures/item/cut_flower"
    tex.mkdir(parents=True, exist_ok=True)
    for old in tex.glob("*.png"):
        old.unlink()
    for old in (ASSETS / "models/item/cut_flower").glob("*.json"):
        old.unlink()
    cases = []
    for name, (img, ids) in icons.items():
        img.save(tex / f"{name}.png")
        write(ASSETS / f"models/item/cut_flower/{name}.json",
              {"parent": "minecraft:item/generated", "textures": {"layer0": f"nookworks:item/cut_flower/{name}"}})
        if ids:
            cases.append({"when": ids if len(ids) > 1 else ids[0],
                          "model": {"type": "minecraft:model", "model": f"nookworks:item/cut_flower/{name}"}})
    write(ASSETS / "items/cut_flower.json", {"model": {
        "type": "minecraft:select", "property": "minecraft:component", "component": "nookworks:flower", "cases": cases,
        "fallback": {"type": "minecraft:model", "model": "nookworks:item/cut_flower/generic"}}})


def main():
    out = ASSETS / "textures/block/vase"
    out.mkdir(parents=True, exist_ok=True)
    for old in list(out.glob("*.png")) + list(out.glob("*.mcmeta")):
        old.unlink()
    for folder in (ASSETS / "models").glob("vase_flower*"):
        for old in folder.rglob("*.json"):
            old.unlink()
    icons = {"generic": (icon(GENERIC, 400), [])}
    for seed, (name, spec) in enumerate(FLOWERS.items()):
        items = [name] + [i for i, p in SAME_AS.items() if p == name]
        ns = spec.get("namespace", "minecraft")
        if ns == "minecraft":
            icons[name] = (icon(spec, 300 + seed), [f"minecraft:{i}" for i in items])
        else:
            twig = icon(spec, 300 + seed)
            twig.save(ASSETS / f"textures/item/{name}.png")
            write(ASSETS / f"models/item/{name}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"nookworks:item/{name}"}})
            write(ASSETS / f"items/{name}.json", {"model": {"type": "minecraft:model", "model": f"nookworks:item/{name}"}})
        if spec.get("sprig"):
            save(finished(chorus_picture().img, 500 + seed), out / f"{name}.png")
            tex = f"nookworks:block/vase/{name}"
            for step, h in HEIGHTS:
                for item in items:
                    model(f"vase_flower{h}", item, {"chorus": tex, "particle": tex}, chorus_elements(spec, step * CUT))
            continue
        if spec.get("cup"):
            save(finished(cup_picture(spec).img, 500 + seed), out / f"{name}_cup.png")
        for k, (step, h) in enumerate(HEIGHTS):
            tex = lambda kind: f"nookworks:block/vase/{name}{kind}{h}"
            front = draw(spec, step * CUT, "front")
            front_img = finished(front.img, 700 + seed * 7 + k)
            save(front_img, out / f"{name}{h}.png")
            side, side_img, side_tex = front, front_img, tex("")
            if spec.get("side"):
                side = draw(spec, step * CUT, "side")
                side_img = finished(side.img, 900 + seed * 7 + k)
                save(side_img, out / f"{name}_side{h}.png")
                side_tex = tex("_side")
            back_tex = tex("")
            if spec.get("back"):
                save(finished(draw(spec, step * CUT, "back").img, 800 + seed * 7 + k), out / f"{name}_back{h}.png")
                back_tex = tex("_back")
            for item in items:
                model(f"vase_flower_front{h}", item, {"front": tex(""), "back": back_tex, "particle": tex("")},
                      front_planes(), ns)
                model(f"vase_flower_side{h}", item, {"side": side_tex, "particle": tex("")}, side_planes(), ns)
                if spec.get("cup"):
                    cup = f"nookworks:block/vase/{name}_cup"
                    model(f"vase_flower{h}", item, {"cup": cup, "particle": cup}, cup_elements(spec, step * CUT), ns)
            if spec.get("glow"):
                save(front.glow_of(front_img), out / f"{name}_glow{h}.png")
                save(side.glow_of(side_img), out / f"{name}_side_glow{h}.png")
                for item in items:
                    model(f"vase_flower_glow_front{h}", item, {"front": tex("_glow"), "particle": tex("")},
                          front_planes(lift=0.1, back=False))
                    model(f"vase_flower_glow_side{h}", item, {"side": tex("_side_glow"), "particle": tex("")},
                          side_planes(lift=0.1))
    write_items(icons)
    print(f"wrote {len(FLOWERS)} vase flowers for {len(FLOWERS) + len(SAME_AS)} items, and {len(icons)} cut flower icons")


if __name__ == "__main__":
    main()

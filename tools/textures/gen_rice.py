"""Rice: the grains (brown and white, as small heaps), the bran, the crop - a clump standing in water that heads up
into a second block of drooping panicles - and the Rice Polisher's model. All original pixel art, and the models and
blockstates. Deterministic.

- item/brown_rice.png, white_rice.png, rice_bran.png
- models/block/rice_polisher.json: a spruce box with a hopper's funnel on top, a chute at the front and a crank at the
  side, in vanilla textures referenced by name
- block/rice_stage0..3.png        the lower block, in the water: a fan of blades from one clump
- block/rice_panicles_stage0..3.png the upper block: the fan carries on, heads come up green and hang heavy and gold
- models/block/rice_stage*.json, rice_panicles_stage*.json (crop models, cutout), blockstates/rice*.json

The crop is shaded as it is drawn (the colours placed by light, nearer leaves lighter); the grains and the bran's sack are placed pixel by pixel (itemkit) and left as placed.

The crop model shows the texture on four planes, so each texture is the plant seen side on, rooted at the middle of
the bottom edge. The lower texture's blades leave its top edge where the upper texture's pick them up.

Run from the repo root:  python tools/textures/gen_rice.py
"""
import json
from pathlib import Path

from PIL import Image

import hand_finished
import itemkit

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/nookworks"
CLEAR = (0, 0, 0, 0)

# the grains as items: highlight, light, body, a cool shade - and G, brown rice's germ, a darker fleck at one end
WHITE_GRAIN = {"H": (255, 255, 250), "L": (245, 242, 232), "B": (229, 224, 207), "S": (192, 193, 205), "G": (192, 193, 205)}
BROWN_GRAIN = {"H": (236, 208, 150), "L": (214, 176, 114), "B": (188, 144, 86), "S": (148, 104, 60), "G": (112, 76, 36)}
BRAN = [(150, 112, 64), (190, 152, 98), (218, 186, 132), (238, 214, 168)]


def px(img, x, y, c):
    if 0 <= x < 16 and 0 <= y < 16:
        img.putpixel((x, y), c + (255,) if len(c) == 3 else c)


# The plant (2026-12-17; the user, of rice and onions after the corn: 「稲や玉ねぎもついでに見直してみて」, then 「いいよ」 to
# the drafts in AI_review/rice_onion_2026-12-17/): three clumps to a picture, their leaves opening like fans out of the water,
# and when it heads up, heads on bowed stalks that hang with their weight, gold when ripe over leaves still green at the
# water, as the corn's are. Shaded as it is drawn, so texkit has no part in it.
RICE_GREEN = {"0": (38, 72, 34), "1": (54, 100, 38), "2": (80, 136, 46), "3": (108, 158, 56), "4": (146, 188, 78)}
RICE_STRAW = {"0": (72, 92, 36), "1": (98, 118, 42), "2": (134, 148, 54), "3": (168, 174, 72), "4": (200, 198, 98)}
RICE_GOLD = {"k": (152, 106, 42), "K": (198, 150, 60), "y": (226, 186, 90), "Y": (246, 222, 140)}
RICE_UNRIPE = {"k": (96, 118, 46), "K": (130, 156, 62), "y": (164, 188, 84), "Y": (200, 212, 118)}
# Each leaf of the grown plant: its place at the water's top edge (where the block above picks it up), its root, its light
# (0 on the far side, 1 between, 2 on the near side) and the side it bends to. The same in every picture of the grown
# plant, so that the two blocks join.
RICE_BLADES = [(0, 2, 0, -1), (6, 8, 0, -1), (10, 9, 0, 1), (15, 13, 0, 1), (1, 2, 1, -1), (4, 3, 1, 1), (8, 9, 1, 1),
               (12, 12, 1, -1), (14, 13, 1, 1), (3, 3, 2, 1), (7, 8, 2, -1), (13, 13, 2, -1)]
RICE_TONE = [("0", "0", "1", "1"), ("1", "2", "2", "3"), ("1", "2", "3", "4")]  # by light: the root, below, above, the tip
RICE_TOPS = {0: [10, 9, 8, 10, 7, 8, 6, 9, 8, 5, 4, 6], 1: [10, 8, 9, 10, 8, 9, 6, 8, 9, 5, 4, 6],  # each leaf's top, above
             2: [11, 9, 10, 11, 9, 10, 8, 9, 10, 7, 7, 8], 3: [12, 10, 11, 12, 10, 11, 9, 10, 11, 8, 9, 10]}
RICE_HEADS = [(3, 3, -1, 5, 8), (4, 1, 1, 6, 9), (8, 2, 1, 6, 9), (12, 0, 1, 6, 9)]  # stalk x, top, side, length green, ripe


def leaf_curve(img, foot, bend, tip, colour):
    """A leaf a pixel wide along the quadratic curve from its foot by its bend to its tip, one square to a step (no
    corner squares on a diagonal); {@code colour(t, y)} gives its colour a fraction {@code t} along it, at row {@code y}."""
    path = []
    for i in range(201):
        t = i / 200
        q = (round((1 - t) ** 2 * foot[0] + 2 * (1 - t) * t * bend[0] + t * t * tip[0]),
             round((1 - t) ** 2 * foot[1] + 2 * (1 - t) * t * bend[1] + t * t * tip[1]))
        if not path or path[-1] != q:
            path.append(q)
    thin = [path[0]]
    for i in range(1, len(path) - 1):
        (a, b), (c, d), (e, f) = thin[-1], path[i], path[i + 1]
        if abs(a - e) == 1 and abs(b - f) == 1 and (a == c or b == d):
            continue
        thin.append(path[i])
    thin.append(path[-1])
    for i, (x, y) in enumerate(thin):
        px(img, x, y, colour(i / max(1, len(thin) - 1), y))


def lower(stage):
    """The plant in the water: three clumps of a few blades, then full fans that run out of the top of the block."""
    img = Image.new("RGBA", (16, 16), CLEAR)
    if stage == 3:
        for i, (x, root, light, _) in enumerate(RICE_BLADES):
            low, mid = 12 - i % 3, 5 + (i * 2) % 5
            tone = RICE_TONE[light]
            leaf_curve(img, (root, 15), (root, 8), (x, 0), lambda t, y, tone=tone, light=light, low=low, mid=mid: RICE_GREEN[
                tone[0] if y >= low else tone[1] if y >= mid or light < 2 and y > 2 else tone[2]])
        return img
    height = (6, 10, 14)[stage]
    for k, c in enumerate((2, 8, 13)):
        h = height - ((0, 1, 1) if stage < 2 else (1, 0, 2))[k]
        leaves = [(c + 1, c + 3, h * 0.75, 0), (c, c - 3, h * 0.7, 0)] if stage else []
        leaves += [(c, c - 2, h * 0.85, 1), (c + 1, c + 2, h * 0.9, 1)]
        if stage == 2:
            leaves += [(c, c - 1, h * 0.95, 1)]
        leaves += [(c + k % 2, c + k % 2, h, 2)]
        for root, x, rise, light in leaves:
            tone = RICE_TONE[light]
            leaf_curve(img, (root, 15), (root, 15 - rise * 1.05), (x, 15 - rise + (2 if abs(x - root) > 1 else 0)),
                       lambda t, y, tone=tone: RICE_GREEN[tone[3] if t > 0.85 else tone[2] if t > 0.5 else tone[1] if t > 0.2 else tone[0]])
    return img


def rice_head(img, x, top, length, grains, stalk, side, low):
    """A head of rice: its stalk up from the water at {@code x}, over in a bow to {@code side}, and the head hanging with
    its weight, two grains across."""
    for y in range(15, top, -1):
        px(img, x, y, stalk if y < top + 6 else low)
    px(img, x + side, top, stalk)
    for j in range(length):
        if j < length - 2:
            px(img, x + 2 * side, top + j, grains["yKkKykKkKk"[j]])
        if j > 0:
            px(img, x + 3 * side, top + j, grains["yYyYKyYyKy"[j]] if j < length - 1 else grains["K"])


def upper(stage):
    """The top block. 0: the fans' upper half. 1: green heads come up out of it. 2: green heads, bowing. 3: gold heads
    hanging heavy, the leaves yellowing from their tips but green at the water."""
    img = Image.new("RGBA", (16, 16), CLEAR)

    def colour(key, y):
        if stage < 3:
            return RICE_GREEN[key]
        w = max(0.0, min(0.75, (15 - y) * 0.08))
        return tuple(round(a * (1 - w) + b * w) for a, b in zip(RICE_GREEN[key], RICE_STRAW[key]))
    for i, ((x, _, light, side), top) in enumerate(zip(RICE_BLADES, RICE_TOPS[stage])):
        out = (3, 2, 1)[light] + i % 2
        tone = RICE_TONE[light]
        leaf_curve(img, (x, 15), (x + side * 0.6, top - 3), (x + side * (out + 1), top + (3, 3, 1)[light]),
                   lambda t, y, tone=tone: colour(tone[3] if t > 0.72 else tone[2], y))
    if stage == 1:
        for x, y in ((2, 3), (8, 1), (12, 3)):
            for row in range(15, y + 3, -1):
                px(img, x, row, RICE_GREEN["3" if row < 11 else "2"])
            for dx, dy, c in ((0, 0, "Y"), (0, 1, "y"), (0, 2, "K"), (1, 1, "K"), (1, 2, "y"), (0, 3, "y"), (1, 3, "k")):
                px(img, x + dx, y + dy, RICE_UNRIPE[c])
    for x, top, side, green, ripe in RICE_HEADS:
        if stage == 2:
            rice_head(img, x, top + 1, green, RICE_UNRIPE, RICE_GREEN["3"], side, RICE_GREEN["2"])
        if stage == 3:
            rice_head(img, x, top, ripe, RICE_GOLD, colour("3", 3), side, colour("2", 8))
    return img


# A loose heap of small grains (itemkit), placed by hand: lying, aslant and half hidden, the slot showing between them.
# Each grain lit at its upper left (H, L), its body (B) and a cool shade at its lower right (S); G is the end where brown
# rice keeps its germ, a shade on white rice. Ringed once round the whole heap, the ring only a step under the grain's
# shade, as a pale thing's is. (Seven big grains each ringed on its own swelled into capsules: white rice read as bone
# shards, brown as peanuts.) Gathered into a heap the size of vanilla's dusts in the slot's middle, twelve by eleven with
# the ring (the user, 2026-11-21, after the check for 配置・大きさ・余白・角度: it lay strewn along the slot's bottom,
# sixteen wide); grains a heap of powder would lose - drawn as one, white rice read as sugar.
RICE_HEAP = itemkit.check([
    "................",
    "................",
    "................",
    "................",
    "......HLB.......",
    ".......BG.HL....",
    "....HS...BS.....",
    "......HLB.......",
    "...HLB.BG.HS....",
    "....BGHL.HLB....",
    ".....BS...BG....",
    "...HS..HLB.HS...",
    ".....HS.BG......",
    "................",
    "................",
    "................",
])


def rice_item(colours, lit, dark):
    """The heap in {@code colours}, ringed {@code lit} and {@code dark} of its shade (itemkit.sprite)."""
    return itemkit.sprite(RICE_HEAP, colours, lit=lit, dark=dark, holes=True)


# Rice bran (itemkit) in a small cloth sack, as it is kept for the pickling bed: a sack a little taller than wide, its
# top gathered into a tan ruffle with the pale bran showing in its mouth (b, B), tied at the neck with a single red
# cord (r, R its lit turn) whose two ends hang loose by the knot; the cloth in three values lit from the upper left (H,
# L, M, S) with a fold down its belly (F); and in front of it a little heap of the spilled powder (b, B, d, e). Ringed
# once round it all in the cloth's own dark - the cord and the bran count as cloth for it. (Drawn as a formula and
# grained, the cord spread into a strawberry top, the weave went mottled and the spill ran off the edge unringed.)
SACK = {"H": (222, 196, 150), "L": (200, 168, 120), "M": (166, 132, 88), "S": (126, 96, 60), "F": (140, 108, 70),
        "r": (190, 52, 40), "R": (226, 86, 64), "b": BRAN[3], "B": BRAN[2], "d": BRAN[1], "e": BRAN[0]}
SACK_RING = dict(SACK, r=SACK["M"], R=SACK["M"], b=SACK["M"], B=SACK["M"])
BRAN_SACK = itemkit.check([
    "................",
    "................",
    "....H.L.M.......",
    "....LbbBMS......",
    ".....LMMS.......",
    "....rRrrrR......",
    "...HLMMMMrr.....",
    "..HLLMMFMrSr....",
    "..LLMMMFMMMS....",
    "..LLMMMMFMMS....",
    "..LLMMMMFMMS....",
    "..LMMMMMFMSS....",
    "..LMMMMMMMSSbB..",
    "...SMMMMMSbBBdd.",
    "....SSSSSbBddde.",
    "................",
])


def bran():
    return itemkit.sprite(BRAN_SACK, SACK, ring_from=SACK_RING)


def box(frm, to, tex, faces="nsewud", uv=None):
    names = {"n": "north", "s": "south", "e": "east", "w": "west", "u": "up", "d": "down"}
    out = {}
    for f in faces:
        face = {"texture": tex[f] if isinstance(tex, dict) else tex}
        if uv:
            face["uv"] = uv
        out[names[f]] = face
    return {"from": frm, "to": to, "faces": out}


def polisher_model(part="all"):
    """Facing north: the chute at the front, the crank on the east side, the funnel on top. In parts: the base, the hand
    crank, and the axle a Motor drives it by, out of the north face at the height of the motor's shaft with a flange on
    the box ("all" is base and crank, for the item)."""
    textures = {"particle": "minecraft:block/spruce_planks", "planks": "minecraft:block/spruce_planks",
                "funnel": "minecraft:block/hopper_outside", "funnel_in": "minecraft:block/hopper_inside",
                "dark": "minecraft:block/dark_oak_planks", "iron": "nookworks:block/black_iron",
                "grip": "minecraft:block/stripped_spruce_log"}
    crank = [box([14, 5, 7], [15, 7, 9], "#iron"), box([15, 5, 7], [16, 12, 9], "#iron"), box([14, 10, 7.5], [15, 12, 8.5], "#grip")]
    # the flange on the box, five across with its corners cut, so it reads round as it turns (a six-pixel square plate
    # read as a board - the user, 2026-10-10): a column and a piece either side, none overlapping
    axle = [box([6.5, 6.5, 0], [9.5, 9.5, 2], "#iron"), box([6.5, 5.5, 1.5], [9.5, 10.5, 2], "#iron"),
            box([5.5, 6.5, 1.5], [6.5, 9.5, 2], "#iron"), box([9.5, 6.5, 1.5], [10.5, 9.5, 2], "#iron")]
    if part == "crank":
        return {"textures": textures, "elements": crank}
    if part == "axle":
        return {"textures": textures, "elements": axle}
    side = {"n": "#planks", "s": "#planks", "e": "#planks", "w": "#planks", "u": "#planks", "d": "#planks"}
    els = [
        box([2, 0, 2], [14, 10, 14], side),
        box([3, 10, 3], [13, 11, 13], "#funnel"),
        box([4, 11, 4], [12, 14, 12], {"n": "#funnel", "s": "#funnel", "e": "#funnel", "w": "#funnel", "u": "#funnel_in",
                                       "d": "#funnel"}),
        box([6, 2, 0], [10, 5, 2], {"n": "#dark", "s": "#planks", "e": "#planks", "w": "#planks", "u": "#planks", "d": "#planks"}),
    ]
    if part == "all":
        els += crank
    return {"parent": "minecraft:block/block", "textures": textures, "elements": els}


FACINGS = (("north", 0), ("east", 90), ("south", 180), ("west", 270))


def driven_states(name):
    """The machine turned to its facing. Its hand crank, and the axle out to a Motor when one drives it, are drawn by
    client/render/CrankRenderer, which turns them as the handle is worked (models/block/<name>_crank and _axle)."""
    parts = []
    for facing, y in FACINGS:
        parts.append({"when": {"facing": facing}, "apply": dict({"model": f"nookworks:block/{name}_base"}, **({"y": y} if y else {}))})
    return {"multipart": parts}


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes((json.dumps(data, indent=2) + "\n").encode("utf-8"))


def main():
    tex = ASSETS / "textures/block"
    rice_item(WHITE_GRAIN, 0.82, 0.7).save(ASSETS / "textures/item/white_rice.png")  # a light cool grey ring
    rice_item(BROWN_GRAIN, 0.85, 0.7).save(ASSETS / "textures/item/brown_rice.png")
    if not hand_finished.kept(ASSETS / "textures/item/rice_bran.png"):  # the author's own drawing stands for it
        bran().save(ASSETS / "textures/item/rice_bran.png")
    for stage in range(4):
        for i, (name, fn) in enumerate((("rice", lower), ("rice_panicles", upper))):
            fn(stage).save(tex / f"{name}_stage{stage}.png")
            write_json(ASSETS / f"models/block/{name}_stage{stage}.json", {
                "parent": "minecraft:block/crop", "render_type": "minecraft:cutout",
                "textures": {"crop": f"nookworks:block/{name}_stage{stage}"}})
    for name in ("rice", "rice_panicles"):
        write_json(ASSETS / f"blockstates/{name}.json",
                   {"variants": {f"age={a}": {"model": f"nookworks:block/{name}_stage{a}"} for a in range(4)}})
    for name in ("brown_rice", "white_rice", "rice_bran"):
        write_json(ASSETS / f"models/item/{name}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"nookworks:item/{name}"}})
        write_json(ASSETS / f"items/{name}.json", {"model": {"type": "minecraft:model", "model": f"nookworks:item/{name}"}})
    write_json(ASSETS / "models/block/rice_polisher.json", polisher_model())
    for part in ("base", "crank", "axle"):
        write_json(ASSETS / f"models/block/rice_polisher_{part}.json", polisher_model(part))
    write_json(ASSETS / "blockstates/rice_polisher.json", driven_states("rice_polisher"))
    write_json(ASSETS / "items/rice_polisher.json", {"model": {"type": "minecraft:model", "model": "nookworks:block/rice_polisher"}})
    print("wrote rice")


if __name__ == "__main__":
    main()

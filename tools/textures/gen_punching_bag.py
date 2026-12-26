"""The Punching Bag: its four leathers and its item's model. Original pixel art.

An eight-sided bag of leather with a lace down its front, on a sprung stand of iron and brass. The shape is written twice,
here (the item, in the hand and the inventory) and in PunchingBagModel.java (the one set up, which rocks): change both.

- item/punching_bag_<leather>.png: 64 px square, the item's and the set-up one's alike
- models/item/punching_bag.json (black) and punching_bag_<leather>.json, items/punching_bag.json (which one, by the
  item's nookworks:punching_bag_leather)

Sizes are in pixels, 16 to a block: y up from the ground, the front towards -z. Drawn flat, then finished with texkit: a
grain on the leather, a faint cloudiness on the metal; seams, stitches, rivets and lace are kept exact.

Run from the repo root:  python tools/textures/gen_punching_bag.py
"""
import json
import math
from pathlib import Path

from PIL import Image, ImageDraw

import texkit

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/nookworks"

BRASS, BRASS_LIT, BRASS_DARK = (206, 158, 72), (244, 210, 128), (146, 100, 42)
IRON, IRON_LIT, IRON_DARK = (62, 62, 70), (96, 96, 106), (38, 38, 45)
CREAM = (232, 220, 192)

# the leather of the head and of the body, the bands at either end, the stitches, the line round it, the lace
LEATHERS = {
    "black": dict(head=(134, 30, 34), body=(46, 43, 50), band=(28, 26, 31), stitch=(116, 104, 100), line=BRASS, lace=CREAM),
    "brown": dict(head=(120, 34, 34), body=(152, 88, 46), band=(66, 40, 30), stitch=(214, 176, 120), line=CREAM, lace=CREAM),
    "white": dict(head=(66, 42, 32), body=(214, 200, 168), band=(66, 42, 32), stitch=(158, 134, 96), line=BRASS, lace=(120, 34, 34)),
    "green": dict(head=(54, 34, 28), body=(36, 78, 66), band=(54, 34, 28), stitch=(130, 158, 130), line=BRASS, lace=CREAM),
}

# where each part lies in the picture (u, v of its first face), as PunchingBagModel has them
WRAP, LID_TOP, LID_BOTTOM, BASE_LID, BASE_SIDE, DOME = (0, 0), (32, 0), (32, 11), (0, 24), (44, 24), (0, 49)
POST, COIL, LOOP, LINK, LINK_CROSSED, STRAP = (0, 41), (8, 41), (24, 41), (34, 41), (39, 41), (44, 41)
TOP, BOTTOM = 31, 7  # of the bag
HALF = 2 / math.tan(math.pi / 8)  # from the axis to a side: of the bag (sides 4 wide) and of the plate (6 wide)
BASE_HALF = 3 / math.tan(math.pi / 8)


def solid(c):
    return (*c, 255)


def box_faces(draw, at, w, h, deep, color):
    """A box's six faces as the game lays them out."""
    u, v = at
    draw.rectangle((u + deep, v, u + deep + 2 * w - 1, v + deep - 1), fill=solid(color))
    draw.rectangle((u, v + deep, u + 2 * (w + deep) - 1, v + deep + h - 1), fill=solid(color))


def texture(c):
    leather, metal = Image.new("RGBA", (64, 64)), Image.new("RGBA", (64, 64))
    d, m = ImageDraw.Draw(leather), ImageDraw.Draw(metal)
    d.rectangle((0, 0, 31, 23), fill=solid(c["body"]))
    d.rectangle((0, 0, 31, 7), fill=solid(c["head"]))
    d.rectangle((0, 21, 31, 23), fill=solid(c["band"]))
    box_faces(d, LID_TOP, 4, 1, 10, c["band"])
    box_faces(d, DOME, 3, 1, 7, c["head"])
    box_faces(d, LID_BOTTOM, 4, 1, 10, c["band"])
    box_faces(d, STRAP, 1, 6, 1, c["band"])
    box_faces(m, BASE_LID, 6, 1, 15, IRON)
    m.rectangle((*BASE_SIDE, BASE_SIDE[0] + 5, BASE_SIDE[1] + 1), fill=solid(IRON_DARK))
    box_faces(m, POST, 2, 6, 2, IRON_DARK)
    box_faces(m, COIL, 4, 1, 4, BRASS)
    out = texkit.finish(leather, 31, clusters=0.75, grain=0.22, size=4, reach=1)
    out.alpha_composite(texkit.finish(metal, 32, **texkit.SMOOTH))
    px = out.load()

    def dim(p, f):
        return tuple(int(v * f) for v in p[:3]) + (255,)

    # each side is rounded by its edges: a darker seam between two, a lighter row beside it
    for x in range(32):
        for y in range(24):
            px[x, y] = dim(px[x, y], 0.78 if x % 8 == 4 else 1.05 if x % 8 == 5 else 1.0)
    for x in range(32):
        px[x, 7] = px[x, 20] = solid(c["line"])
        if x % 4 in (1, 2):  # rivets
            px[x, 22] = px[x, 1] = solid(BRASS_LIT if x % 4 == 1 else BRASS_DARK)
    for x in range(5, 32, 8):  # stitches beside the seams
        for y in range(9, 20, 2):
            px[x, y] = solid(c["stitch"])
    # laced down the front: a dark slit, the lace crossing it
    for y in range(9, 20):
        for x, k in enumerate(("l..l", " ll ", "l..l", " .. ")[(y - 9) % 4]):
            if k != " ":
                px[x, y] = solid(c["lace"]) if k == "l" else dim(solid(c["band"]), 0.62)
    # the plate's brass rim
    u, v = BASE_LID
    for x in range(u + 14, u + 28):
        px[x, v] = px[x, v + 14] = solid(BRASS)
        px[x, v + 1] = px[x, v + 13] = solid(IRON_LIT)
    for x in range(u, u + 42):
        px[x, v + 15] = solid(BRASS)
    u, v = COIL
    for x in range(u, u + 16):
        px[x, v + 4] = solid((BRASS_LIT, BRASS, BRASS_DARK, BRASS)[x % 4])
    # the ring on top, and the chain's links, across each other
    colors = {"L": solid(BRASS_LIT), "B": solid(BRASS), "D": solid(BRASS_DARK), ".": (0, 0, 0, 0)}
    for at, rows in ((LOOP, (".LB.", "B..D", "BDDD")), (LINK, ("L.D", "L.D", "LBD", ".L.", ".D.", "LBD", "L.D", "L.D")),
                     (LINK_CROSSED, (".D.", "LBD", "L.D", "L.D", "L.D", "L.D", "LBD", ".L."))):
        for y, row in enumerate(rows):
            for x, k in enumerate(row):
                px[at[0] + x, at[1] + y] = colors[k]
    return out


def item_model():
    """The standing bag, 32 pixels of it: the game takes nothing above that, so it stands 3.2 below the block's floor."""
    def n(*values):
        return [round(v, 3) for v in values]

    out = []

    def element(x0, y0, z0, x1, y1, z1, faces, turned):
        e = {"from": n(8 + x0, y0 - 3.2, 8 + z0), "to": n(8 + x1, y1 - 3.2, 8 + z1)}
        if turned:
            e["rotation"] = {"origin": [8, 8, 8], "axis": "y", "angle": 45}
        e["faces"] = {side: {"uv": n(u / 4, v / 4, (u + w) / 4, (v + h) / 4), "texture": "#bag"} | ({"rotation": 90} if spun else {})
                      for side, ((u, v, w, h), spun) in faces.items()}
        out.append(e)

    def sides(half, w, y0, y1, at):
        for a in (0, 1):
            def face(i):
                return (*at(i), w, y1 - y0), False
            element(-w / 2, y0, -half, w / 2, y1, half, {"north": face(a), "south": face(4 + a)}, a)
            element(-half, y0, -w / 2, half, y1, w / 2, {"west": face(2 + a), "east": face(6 + a)}, a)

    def lid(y, w, deep, at, boxes=4, below=False):
        """Eight-sided and one high: four boxes across each other, a hair apart in height. below: seen from there too."""
        u, v = at
        front, flank = ((u + deep, v + deep, w, 1), False), ((u, v + deep, deep, 1), False)
        top, under = (u + deep, v, w, deep), (u + deep + w, v, w, deep)
        for k in range(boxes):
            low, high = y + k * 0.01, y + 1 + k * 0.01
            if k < 2:
                element(-w / 2, low, -deep / 2, w / 2, high, deep / 2,
                        {"north": front, "south": front, "west": flank, "east": flank, "up": (top, False)}
                        | ({"down": (under, False)} if below else {}), k)
            else:
                element(-deep / 2, low, -w / 2, deep / 2, high, w / 2,
                        {"west": front, "east": front, "north": flank, "south": flank, "up": (top, True)}
                        | ({"down": (under, True)} if below else {}), k - 2)

    def foot(w, deep, at, drawn):
        """The plate's underside, seen when somebody above holds one (the ring round it is open: 2026-12-26)."""
        u, v = at
        under = (u + drawn + w, v, w, deep)
        for k in range(4):
            y = k * 0.01
            across, along = (w / 2, deep / 2) if k < 2 else (deep / 2, w / 2)
            element(-across, y, -along, across, y, along, {"down": (under, k >= 2)}, k % 2)

    sides(HALF, 4, BOTTOM, TOP, lambda i: (WRAP[0] + 4 * i, WRAP[1]))
    sides(BASE_HALF, 6, 0, 2, lambda i: BASE_SIDE)
    foot(6, 2 * BASE_HALF, BASE_LID, 15)
    lid(TOP - 0.8, 4, 10, LID_TOP)
    lid(TOP + 0.1, 3, 7, DOME)
    lid(BOTTOM - 0.4, 4, 10, LID_BOTTOM, below=True)
    lid(2, 6, 15, BASE_LID)
    for k in range(3):  # the spring, up to the bag and not into it: the sides of both are in one plane
        lid(3.2 + 1.2 * k, 4, 4, COIL, 1)
        if k % 2:
            out[-1]["rotation"] = {"origin": [8, 8, 8], "axis": "y", "angle": 45}
    ring = ((*LOOP, 4, 3), False)
    element(-2, TOP + 1.1, 0, 2, TOP + 4.1, 0, {"north": ring, "south": ring}, 0)

    def view(rotation, translation, scale):
        return {"rotation": rotation, "translation": translation, "scale": [scale] * 3}

    return {"gui_light": "side", "textures": {"bag": "nookworks:item/punching_bag_black", "particle": "#bag"}, "elements": out, "display": {
        "gui": view([22, 200, 0], [0, -1.95, 0], 0.43), "fixed": view([0, 180, 0], [0, -2.45, 0], 0.5), "ground": view([0, 0, 0], [0, 1, 0], 0.3),
        "firstperson_righthand": view([0, 215, 0], [0, 1, 0], 0.24), "firstperson_lefthand": view([0, 145, 0], [0, 1, 0], 0.24),
        "thirdperson_righthand": view([70, 180, 0], [0, 1, -1], 0.34), "thirdperson_lefthand": view([70, 180, 0], [0, 1, -1], 0.34)}}


def write(path, value, **how):
    (ASSETS / path).write_text(json.dumps(value, **how) + "\n", encoding="utf-8", newline="\n")


def main():
    for leather, colors in LEATHERS.items():
        texture(colors).save(ASSETS / f"textures/item/punching_bag_{leather}.png")
    write("models/item/punching_bag.json", item_model())
    plain = {"type": "minecraft:model", "model": "nookworks:item/punching_bag"}
    cases = []
    for leather in list(LEATHERS)[1:]:
        write(f"models/item/punching_bag_{leather}.json",
              {"parent": "nookworks:item/punching_bag", "textures": {"bag": f"nookworks:item/punching_bag_{leather}"}}, indent=2)
        cases.append({"when": leather, "model": {"type": "minecraft:model", "model": f"nookworks:item/punching_bag_{leather}"}})
    write("items/punching_bag.json", {"model": {"type": "minecraft:select", "property": "minecraft:component",
                                                "component": "nookworks:punching_bag_leather", "cases": cases, "fallback": plain}}, indent=2)


if __name__ == "__main__":
    main()

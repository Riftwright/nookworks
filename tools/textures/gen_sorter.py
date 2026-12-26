"""The Item Sorter and the Precision Sorter, in the machines' black steel frame (two pixels wide, a pale stud in each
corner), placed pixel by pixel from a few colours: pale steel for the Item Sorter, dark steel with brass for the
Precision Sorter. Every face says what goes on there:

- {kind}_sorter_front[_swapped][_{gear}] : the filter plate, ringed with the fitted Sorter Gear's metal (the sorter's own
                                           with none): the things going by, and under them two chevrons to the outlet
                                           registered items leave by, the leading one in the gear's metal (brass with
                                           none); the Precision Sorter has a brass strip and a lit lamp in its ring
- {kind}_sorter_outlet_registered        : that outlet, its hood in brass; _outlet is the other one's
- {kind}_sorter_top                      : the intake, a funnel (rimmed with brass on the Precision Sorter)
- {kind}_sorter_back / _bottom           : the plate, with louvres and with rivets

It also writes the sorters' models (a cube, a texture a face: the two outlets change places when it is swapped) and
blockstates, and those of 0.2.0's Golden, Diamond and Netherite Item Sorters, which show as Item Sorters with that gear
for the moment they last. Light comes from the upper left. Original work, deterministic.
Run from the repo root:  python tools/textures/gen_sorter.py
"""
import json
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/nookworks"
OUT = ASSETS / "textures/block"

STUD_HI, STUD, STUD_LO, STUD_DK = (219, 222, 227), (174, 177, 182), (134, 137, 142), (89, 92, 96)
BAR, BAR_IN = (36, 38, 42), (22, 24, 27)
# inside the front: the wall the arrow hangs before, the ledge the things lie on, the dark behind them and in the shadows
WALL, LEDGE, SHADOW = (38, 41, 47), (54, 57, 64), (17, 18, 22)

# steel from light (1) to dark (9), 0 the dark inside an opening
STEEL = {
    "item": {"1": (178, 182, 188), "2": (158, 162, 169), "3": (141, 145, 152), "4": (125, 129, 137), "5": (106, 110, 118),
             "6": (84, 88, 96), "7": (62, 65, 72), "8": (42, 44, 50), "9": (28, 30, 34), "0": (10, 11, 13)},
    "precision": {"1": (114, 119, 128), "2": (93, 98, 106), "3": (78, 82, 90), "4": (65, 69, 76), "5": (54, 57, 63),
                  "6": (44, 46, 52), "7": (35, 37, 42), "8": (27, 29, 33), "9": (20, 21, 25), "0": (10, 11, 13)},
}
BRASS = {"W": (250, 226, 152), "X": (230, 190, 98), "Y": (198, 152, 68), "Z": (152, 106, 44), "z": (101, 68, 30)}
# the front's ring, from the glint to its dark corner: with no gear the sorter's own steel; netherite pale enough to stand out from the black frame
RINGS = {"item": ((196, 199, 205), (170, 174, 181), (146, 150, 158), (110, 114, 122), (80, 84, 91)),
         "precision": ((108, 113, 122), (88, 93, 101), (72, 76, 83), (54, 57, 63), (38, 40, 45))}
GEARS = {
    "none": None,
    "gold": ((255, 245, 176), (248, 212, 84), (220, 168, 46), (174, 120, 32), (122, 78, 28)),
    "diamond": ((218, 253, 248), (132, 232, 221), (68, 192, 181), (38, 142, 139), (24, 98, 103)),
    "netherite": ((228, 208, 197), (172, 149, 143), (131, 109, 107), (99, 80, 81), (70, 56, 59)),
    "velarium": ((226, 212, 252), (174, 146, 238), (128, 97, 202), (92, 65, 158), (66, 44, 116)),
}
# in the ring's top edge on the Precision Sorter: a strip of brass, and a lamp that is lit
STRIP = "WXXXXY.gG"
LAMP = {"g": (56, 156, 74), "G": (120, 236, 120)}
CHEVRON = {"a": (150, 154, 162), "b": (116, 120, 128), "c": (90, 94, 102)}
# the things going by, none in a gear's colour: green, bone, blue
THINGS = (
    {"a": (138, 166, 98), "b": (102, 132, 68), "c": (88, 116, 58), "d": (58, 80, 40)},
    {"a": (216, 207, 182), "b": (178, 167, 140), "c": (156, 145, 119), "d": (108, 99, 79)},
    {"a": (116, 146, 204), "b": (74, 102, 166), "c": (64, 90, 150), "d": (42, 60, 104)},
)
FACINGS = (("north", 0), ("east", 90), ("south", 180), ("west", 270))

# the arrow, ten wide: the chevron behind (a-c, light to dark), a dark gap (#), the leading one (h, l, m)
ARROW = ("abb#hll...",
         ".abb#hll..",
         "..abb#hll.",
         "...abb#hll",
         "..ccc#mmm.",
         ".ccc#mmm..",
         "ccc#mmm...")
PLATE = ("665556666555",
         "533322223333",
         "433333222233",
         "433333333333",
         "444333333444",
         "443333334444",
         "433333333344",
         "433334443333",
         "444443333333",
         "443333333444",
         "433322223333",
         "322222112222")
# an outlet: a hood over a dark mouth with a chute's lip (a-e: the hood's metal, light to dark), two rivets
OUTLET = ("............",
          ".6........6.",
          "............",
          "..aaaaaaab..",
          "..bbbbbbbc..",
          "..c000000d..",
          "..c000000d..",
          "..c898898d..",
          "..c766766d..",
          ".aaaabbaabc.",
          ".cdddddddde.",
          "............")


def blank():
    return Image.new("RGBA", (16, 16), (0, 0, 0, 0))


def put(img, x, y, c):
    if 0 <= x < 16 and 0 <= y < 16:
        img.putpixel((x, y), tuple(c) + (255,))


def rect(img, x0, y0, x1, y1, c):
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            put(img, x, y, c)


def draw(img, x0, y0, rows, colours):
    """Rows of letters onto the picture; a dot leaves what is there."""
    for y, row in enumerate(rows):
        for x, letter in enumerate(row):
            if letter != ".":
                put(img, x0 + x, y0 + y, colours[letter])


def shadow(img, x0, y0, rows):
    """What hangs before the wall throws its shadow on it, one down and one right."""
    for y, row in enumerate(rows):
        for x, letter in enumerate(row):
            if letter != "." and x0 + x + 1 <= 12 and y0 + y + 1 <= 12:
                put(img, x0 + x + 1, y0 + y + 1, SHADOW)


def mirrored(rows):
    return tuple(row[::-1] for row in rows)


def framed(img):
    """The machines' frame round it."""
    for i in range(16):
        for x, y in ((i, 0), (i, 15), (0, i), (15, i)):
            put(img, x, y, BAR)
    for i in range(1, 15):
        for x, y in ((i, 1), (i, 14), (1, i), (14, i)):
            put(img, x, y, BAR_IN)
    for x, y in ((0, 0), (14, 0), (0, 14), (14, 14)):
        put(img, x, y, STUD_HI if (x, y) == (0, 0) else STUD)
        put(img, x + 1, y, STUD)
        put(img, x, y + 1, STUD_LO)
        put(img, x + 1, y + 1, STUD_DK)
    return img


def ring(img, metal):
    """One pixel of the metal round the plate, lit from the upper left."""
    glint, light, mid, dark, deep = metal
    for i in range(12):
        put(img, 2 + i, 2, glint if i < 3 else light)
        put(img, 2, 2 + i, glint if i < 3 else light if i < 7 else mid)
    for i in range(1, 12):
        put(img, 2 + i, 13, deep if i > 8 else dark)
        put(img, 13, 1 + i, light if i == 1 else mid if i < 5 else dark if i < 10 else deep)


def front(kind, gear, swapped):
    img = blank()
    ring(img, GEARS[gear] or RINGS[kind])
    if kind == "precision":
        draw(img, 4, 2, (STRIP,), {**BRASS, **LAMP})
    rect(img, 3, 3, 12, 4, SHADOW)
    rect(img, 3, 5, 12, 5, LEDGE)
    rect(img, 3, 6, 12, 12, WALL)
    for x, thing in zip((4, 7, 10), THINGS):
        draw(img, x, 3, ("ab", "cd"), thing)
    lead = GEARS[gear] or (BRASS["W"], BRASS["X"], BRASS["Y"])
    arrow = mirrored(ARROW) if swapped else ARROW
    shadow(img, 3, 6, arrow)
    draw(img, 3, 6, arrow, {**CHEVRON, **dict(zip("hlm", lead)), "#": SHADOW})
    return framed(img)


def plate(kind):
    img = blank()
    draw(img, 2, 2, PLATE, STEEL[kind])
    return img


def outlet(kind, registered):
    steel = STEEL[kind]
    hood = (BRASS["X"], BRASS["Y"], BRASS["Z"], BRASS["z"], (70, 46, 20)) if registered else [steel[t] for t in "13578"]
    img = plate(kind)
    draw(img, 2, 2, OUTLET, {**steel, **dict(zip("abcde", hood))})
    return framed(img)


def top(kind):
    """The intake: a rim, three steps down, the hole. The light falls on the far side from it: south and east."""
    steel = STEEL[kind]
    north, west, east, south = ("789", "678", "457", "346") if kind == "item" else ("789", "678", "346", "235")
    img = blank()
    for y in range(12):
        for x in range(12):
            deep = min(x, y, 11 - x, 11 - y)
            if deep == 0:
                lit = y == 0 or x == 0 and y < 11
                worn = (x if y in (0, 11) else y) // 2 % 3 == 2
                if (x, y) in ((11, 0), (0, 11)):
                    c = steel["3"] if kind == "item" else BRASS["Y"]
                elif kind == "item":
                    c = steel[("2" if worn else "1") if lit else "4" if worn else "3"]
                else:
                    c = BRASS[("Y" if worn else "X") if lit else "z" if worn and x == 11 else "Z"]
            elif deep <= 3:
                c = steel[(north if y == deep else south if 11 - y == deep else west if x == deep else east)[deep - 1]]
            elif (x, y) in ((7, 7), (6, 7), (7, 6)):
                c = steel["9" if kind == "item" else "8"]
            else:
                c = steel["0"]
            put(img, x + 2, y + 2, c)
    return framed(img)


def back(kind):
    img = plate(kind)
    for y in (4, 7, 10):  # louvres
        draw(img, 4, y, ("88888888", "12221122"), STEEL[kind])
    return framed(img)


def bottom(kind):
    img = plate(kind)
    for x in (3, 11):
        for y in (3, 11):
            draw(img, x, y, ("12", "26"), STEEL[kind])
    return framed(img)


def suffix(swapped, gear):
    return ("_swapped" if swapped else "") + ("" if gear == "none" else "_" + gear)


def model(kind, swapped, gear):
    """Facing north its right side, seen from the front, is west: registered items leave there unless it is swapped."""
    t = lambda n: f"nookworks:block/{kind}_sorter_{n}"
    east, west = ("outlet_registered", "outlet") if swapped else ("outlet", "outlet_registered")
    tex = {"particle": t("back"), "north": t("front" + suffix(swapped, gear)), "east": t(east), "south": t("back"), "west": t(west),
           "up": t("top"), "down": t("bottom")}
    return {"parent": "minecraft:block/block", "textures": tex, "elements": [{"from": [0, 0, 0], "to": [16, 16, 16],
            "faces": {s: {"texture": "#" + s, "cullface": s} for s in ("north", "east", "south", "west", "up", "down")}}]}


def states(kind, fixed_gear=None):
    """Facing, swapped and gear; a sorter of 0.2.0 shows as an Item Sorter with its own gear whatever its state says."""
    variants = {}
    for facing, y in FACINGS:
        for swapped in (False, True):
            for gear in GEARS:
                variant = {"model": f"nookworks:block/{kind}_sorter" + suffix(swapped, fixed_gear or gear)}
                if y:
                    variant["y"] = y
                variants[f"facing={facing},gear={gear},swapped={str(swapped).lower()}"] = variant
    return {"variants": variants}


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes((json.dumps(data, indent=2) + "\n").encode("utf8"))


def main():
    for kind in STEEL:
        images = {"outlet": outlet(kind, False), "outlet_registered": outlet(kind, True), "top": top(kind), "back": back(kind),
                  "bottom": bottom(kind)}
        for gear in GEARS:
            for swapped in (False, True):
                images["front" + suffix(swapped, gear)] = front(kind, gear, swapped)
                write_json(ASSETS / f"models/block/{kind}_sorter{suffix(swapped, gear)}.json", model(kind, swapped, gear))
        for name, img in images.items():
            img.save(OUT / f"{kind}_sorter_{name}.png")
        write_json(ASSETS / f"blockstates/{kind}_sorter.json", states(kind))
        write_json(ASSETS / f"items/{kind}_sorter.json", {"model": {"type": "minecraft:model", "model": f"nookworks:block/{kind}_sorter"}})
    for old in ("gold", "diamond", "netherite"):
        write_json(ASSETS / f"blockstates/{old}_sorter.json", states("item", old))
        write_json(ASSETS / f"items/{old}_sorter.json", {"model": {"type": "minecraft:model", "model": f"nookworks:block/item_sorter_{old}"}})
    print("wrote the sorters")


if __name__ == "__main__":
    main()

"""The Wind Chime: a garden chime of metal tubes hung from a wooden disc, hung as a bottle is - from a Thin Rope's end
or on a line - that chimes now and then in the wind, more in rain and in a storm (the user, 2026-11-10:
「できそうなことはぜんぶやっていいよ」, of the sound session's survey: only the Thin Chain was heard of what hangs). Its own
picture, drawn here (no vanilla pixels): the disc on its cord, four tubes of four lengths, the clapper among them on its
string and the sail under it that the wind catches.

A block since the play-test after 1.5 (the user, 2026-11-12: 「ちゃんとブロックとして作ろう。アイコンぶら下げるだけはダサすぎる。」):
its model is the chime in the round - a cord, a wooden disc, five metal tubes of five lengths round the clapper on its
string, and the sail under them - set hanging under a block as a lantern is, and drawn the same on a Thin Rope (it hangs
as a lantern does there: #nookworks:hangs_as_lantern). Vanilla's textures by name: spruce for the disc, iron for the
tubes, dark oak for the clapper, oak for the sail; our thin rope for the cords.

- textures/item/wind_chime.png   the item in the inventory
- models/block/wind_chime.json, blockstates/wind_chime.json, models/item/wind_chime.json, items/wind_chime.json
- data: the recipe and the loot table; the item is in #nookworks:hangs_from_rope and #nookworks:hangs_as_lantern

Run from the repo root:  python tools/textures/gen_wind_chime.py
"""
import json
import math
from pathlib import Path

import itemkit

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/nookworks"
DATA = ROOT / "src/main/resources/data/nookworks"

# The item's picture (the user's pick of three drafts and the block's own shape, 2026-12-07: 「Aでいいよ」; the picture
# before it, face-on and touching the slot's top and bottom, read as a goblet or a trophy to those not told what it was).
# Seen from a little above: the round disc on its cord; four tubes of four lengths out of step (long outside and short
# inside drew an arch), each on a pixel of cord (butted on the disc they read as legs); the clapper swung against a tube,
# on a string one pixel wide (two read as a post) and in a lighter wood than the block's dark oak (lost on the tooltip's
# dark ground); the sail lowest, small and in mid oak (a pale square was the brightest thing in the picture). 14x14 with
# a clear pixel on every side. Placed pixel by pixel with its own dark edges: no ring is added.
COLOURS = {
    "s": (200, 180, 134), "r": (146, 124, 82), "q": (104, 84, 52),                             # cord
    "W": (150, 108, 64), "w": (116, 80, 46), "D": (82, 54, 30), "E": (56, 36, 20),             # the disc: spruce
    "H": (252, 253, 255), "K": (232, 237, 245), "L": (212, 220, 233), "M": (156, 167, 190),    # the tubes: iron, lit
    "S": (88, 100, 130), "o": (44, 50, 74),                                                    # and in shade
    "C": (154, 106, 62), "c": (100, 66, 36),                                                   # the clapper
    "Q": (232, 204, 152), "P": (204, 170, 116), "p": (160, 124, 76), "j": (104, 76, 42),       # the sail: oak
}
ICON = [
    "................",
    ".......sr.......",
    ".....DWsrWD.....",
    "..DWWWWWWWWWWD..",
    ".DwwwwwwwwwwwwD.",
    "..EEEEEEEEEEEE..",
    "..r..r.q..r..r..",
    ".HS.HS.q..HS.HS.",
    ".KS.KS.q..LS.KS.",
    ".LS.LSCCC.Mo.LS.",
    ".Mo.LSccc....LS.",
    "....Mo.q.....LS.",
    "......QPp....Mo.",
    "......PPp.......",
    "......ppj.......",
    "................",
]


def icon():
    return itemkit.sprite(itemkit.check(ICON), COLOURS, ring=False)


def recipe():
    return {"type": "minecraft:crafting_shaped", "category": "misc",
            "pattern": [" S ", "WWW", "NNN"],
            "key": {"S": "minecraft:string", "W": "#minecraft:wooden_slabs", "N": "minecraft:iron_nugget"},
            "result": {"id": "nookworks:wind_chime", "count": 1}}


def box(frm, to, tex):
    """A box with every face drawn from {tex}. A cord takes the Thin Rope's cord, its first column, as the rope's own model
    does (gen_hanging_planter.py thin_rope_model): left to their own from/to, the cords' faces took the black iron
    fitting drawn beside it in block/thin_rope.png, and the clapper's string the clear part, so the sail hung from nothing
    (the user, 2026-12-07, through the icon session)."""
    def face(side):
        if tex == "#cord":
            return {"texture": tex, "uv": [0, 0, 1, 1] if side in ("up", "down") else [0, 0, 1, 16]}
        return {"texture": tex}
    return {"from": [round(c, 3) for c in frm], "to": [round(c, 3) for c in to],
            "faces": {side: face(side) for side in ("north", "south", "east", "west", "up", "down")}}


# The tubes round the clapper, (angle in degrees, length in px), hung from just under the disc on short strings.
TUBES = ((18, 7.0), (90, 5.0), (162, 6.0), (234, 4.5), (306, 5.5))
TUBE_R = 2.2      # how far from the middle
TUBE = 0.8        # how thick
DISC_Y = 12.0     # the disc's underside


def block_model():
    """The chime hanging from the top of its block: a cord up to the top, the disc, the tubes, the clapper's string with
    the clapper among the tubes and the sail at its foot."""
    els = [box([7.75, 13, 7.75], [8.25, 16, 8.25], "#cord")]
    els.append(box([5, DISC_Y, 6], [11, DISC_Y + 1, 10], "#disc"))
    els.append(box([6, DISC_Y, 5], [10, DISC_Y + 1, 11], "#disc"))
    for angle, length in TUBES:
        cx = 8 + TUBE_R * math.cos(math.radians(angle))
        cz = 8 + TUBE_R * math.sin(math.radians(angle))
        top = DISC_Y - 0.6
        els.append(box([cx - 0.1, top, cz - 0.1], [cx + 0.1, DISC_Y, cz + 0.1], "#cord"))  # its string
        els.append(box([cx - TUBE / 2, top - length, cz - TUBE / 2], [cx + TUBE / 2, top, cz + TUBE / 2], "#tube"))
    els.append(box([7.85, 3.5, 7.85], [8.15, DISC_Y, 8.15], "#cord"))  # the clapper's string, on to the sail
    els.append(box([6.9, 7.6, 6.9], [9.1, 8.3, 9.1], "#clapper"))
    els.append(box([6.5, 0.5, 7.9], [9.5, 3.5, 8.1], "#sail"))
    return {"parent": "minecraft:block/block", "ambientocclusion": False,
            "textures": {"cord": "nookworks:block/thin_rope", "disc": "minecraft:block/spruce_planks",
                         "tube": "minecraft:block/iron_block", "clapper": "minecraft:block/dark_oak_planks",
                         "sail": "minecraft:block/oak_planks", "particle": "minecraft:block/spruce_planks"},
            "elements": els}


def blockstate():
    turn = {"north": 0, "east": 90, "south": 180, "west": 270}
    return {"variants": {f"facing={f}": ({"model": "nookworks:block/wind_chime", "y": y} if y else {"model": "nookworks:block/wind_chime"})
                         for f, y in turn.items()}}


def loot():
    return {"type": "minecraft:block", "random_sequence": "nookworks:blocks/wind_chime", "pools": [
        {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "nookworks:wind_chime"}],
         "condition": {"type": "minecraft:survives_explosion"}}]}


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8", newline="\n")


if __name__ == "__main__":
    icon().save(ASSETS / "textures/item/wind_chime.png")
    write_json(ASSETS / "models/item/wind_chime.json", {"parent": "minecraft:item/generated", "textures": {"layer0": "nookworks:item/wind_chime"}})
    write_json(ASSETS / "items/wind_chime.json", {"model": {"type": "minecraft:model", "model": "nookworks:item/wind_chime"}})
    write_json(ASSETS / "models/block/wind_chime.json", block_model())
    write_json(ASSETS / "blockstates/wind_chime.json", blockstate())
    write_json(DATA / "loot_table/blocks/wind_chime.json", loot())
    recipe_file = DATA / "recipe/wind_chime.json"
    kept = json.loads(recipe_file.read_text(encoding="utf-8")).get("neoforge:conditions") if recipe_file.exists() else None
    write_json(recipe_file, {"neoforge:conditions": kept, **recipe()} if kept else recipe())
    print("wrote the wind chime")

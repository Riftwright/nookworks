"""The ingot lying in the Vegetable Oil Cauldron (dev.nookworks.quench.OilCauldronBlock): its two textures, its models at
every height of the oil, and the cauldron's blockstate.

The bar of gen_materials (its two palettes: tempered, and the plain one that came too late), here as a small block: a
foot 8x4 and two high, and on it a slab 7x3 and one high, so its edges step in as the item's do. It floats askew with its
foot half in the oil; on a cauldron whose last oil it took it lies on the bottom.

Run from the repo root:  python tools/textures/gen_quench.py
"""
import json
from pathlib import Path

from PIL import Image

from gen_materials import TEMPERED_BAR, VELARIUM_BAR

ASSETS = Path(__file__).resolve().parents[2] / "src/main/resources/assets/nookworks"

# Shades as in gen_materials' BAR, 1 (deepest) to 7, t u v the fleck. One pixel of it is one of the block's.
SHEET = [
    "7776665.........",  # the slab's top, 7x3
    "66u5655.........",
    "655vt54.........",
    "54444443........",  # the foot's top, 8x4: only its edge shows, half a pixel wide
    "44444433........",
    "44444433........",
    "33333332........",
    "6555545.444.....",  # the slab's long side, and its end
    "444t3443.3433...",  # the foot's long side, and its end
    "33322332.2322...",
]
# (height of the ingot's foot, the texture's name of it) for every state that has one
HEIGHTS = {"dry": 4, "level1": 8, "level2": 11, "full": 14}


def texture(colours):
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(SHEET):
        for x, c in enumerate(row):
            if c != ".":
                img.putpixel((x, y), tuple(colours[c]) + (255,))
    return img


def box(x0, y0, z0, x1, y1, z1, top, side, end, down=False):
    def face(uv):
        return {"uv": uv, "texture": "#ingot"}

    faces = {"up": face(top), "north": face(side), "south": face(side), "east": face(end), "west": face(end)}
    if down:
        faces["down"] = face(top)
    return {"from": [x0, y0, z0], "to": [x1, y1, z1],
            "rotation": {"origin": [8, 8, 8], "axis": "y", "angle": 22.5}, "faces": faces}


def model(name, y):
    return {
        "textures": {"ingot": "nookworks:block/" + name, "particle": "nookworks:block/" + name},
        "elements": [
            box(4, y, 6, 12, y + 2, 10, [0, 3, 8, 7], [0, 8, 8, 10], [9, 8, 13, 10], down=True),
            box(4.5, y + 2, 6.5, 11.5, y + 3, 9.5, [0, 0, 7, 3], [0, 7, 7, 8], [8, 7, 11, 8]),
        ],
    }


def write(path, data):
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8", newline="\n")


def main():
    states = [
        {"when": {"level": "1", "ingot": "none|tempered|plain"}, "apply": {"model": "nookworks:block/vegetable_oil_cauldron_level1"}},
        {"when": {"level": "2"}, "apply": {"model": "nookworks:block/vegetable_oil_cauldron_level2"}},
        {"when": {"level": "3"}, "apply": {"model": "nookworks:block/vegetable_oil_cauldron_full"}},
        {"when": {"ingot": "tempered_dry"}, "apply": {"model": "minecraft:block/cauldron"}},
    ]
    # levels 2 and 3 are never dry; should a command make them so, the oil shows and the ingot lies under it
    for kind, colours in (("tempered", TEMPERED_BAR), ("plain", VELARIUM_BAR)):
        name = "quenched_ingot_" + kind
        texture(colours).save(ASSETS / "textures/block" / (name + ".png"))
        for level, key in ((1, "level1"), (2, "level2"), (3, "full")):
            write(ASSETS / "models/block" / f"{name}_{key}.json", model(name, HEIGHTS[key]))
            states.append({"when": {"level": str(level), "ingot": kind}, "apply": {"model": f"nookworks:block/{name}_{key}"}})
    write(ASSETS / "models/block/quenched_ingot_tempered_dry.json", model("quenched_ingot_tempered", HEIGHTS["dry"]))
    states.append({"when": {"ingot": "tempered_dry"}, "apply": {"model": "nookworks:block/quenched_ingot_tempered_dry"}})
    write(ASSETS / "blockstates/vegetable_oil_cauldron.json", {"multipart": states})
    print("wrote the quenched ingot's textures, models and the oil cauldron's blockstate")


if __name__ == "__main__":
    main()

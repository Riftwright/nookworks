"""Gas Lamp (ガスランプ): its glass and flame pictures, its two models, its blockstate and its item.

The user, 2026-12-01, of a gas lamp among my lamp ideas: 「ガスランプもいいよね。でも消えちゃうのは使いにくいな」, then
「ガスランプは試作作ってみて」; shown the first try (a street lantern of black iron with a mantle), they sent photographs of
an antique chimney lamp and a camping gas lantern: 「なんかこういう感じのアンティークな奴を想像してた」. So, as in those:
- a round brass foot, a low dome on it and a short stem (the foot of the second photograph, the gas canister's place);
- the burner's collar, a knob out of its side on a short shaft (to the east, drawn facing north), and on the collar the
  crown that cups the chimney's foot, wider than the glass (the photographs' pierced gallery: the Kitchen Tap's knurled
  brass);
- the glass chimney: a round bulb, a step in, and a tall neck to the block's top, open at its mouth;
- inside, on a short wick tube, the flame: a gas flame, blue at its root, white in its heart, yellow and orange to its
  tip, flickering (an animated picture, four frames), and giving light (light_emission). With the gas off there is no
  flame and the glass is clear; lit, the bulb round the flame is filled with its warm light and the neck above takes a
  little of it, all glowing. A thin upright glint down each face's left, as a round chimney shines.
The brass is the Kitchen Tap's (an old, brushed brass, as the photographs' worn one); the glass and the flame are drawn
here. No face is left out that is not covered whole by the part it rests on, but the chimney's open mouth
(tools/check_model_faces.py, ALLOWED). Run from the repo root:  python tools/textures/gen_gas_lamp.py
"""
import json
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/nookworks"
NW = "nookworks:block/"
ALL = ("north", "south", "east", "west", "up", "down")

# the flame, three pixels wide and five high, root at the bottom: four frames of a flicker
FLAME_COLOURS = {"O": (255, 146, 46), "Y": (255, 212, 84), "W": (255, 250, 222), "B": (118, 158, 255)}
FLAMES = [
    [".O.", ".Y.", "OWO", "YWY", ".B."],
    [".O.", "OY.", "YWO", "YWY", ".B."],
    ["...", ".O.", "OYO", "YWY", ".B."],
    [".O.", ".YO", "OWY", "YWY", ".B."],
]
FLAME_W, FLAME_H = 3, 5


def flame():
    """The flame's picture: its frames one under another (16 x 64), each drawn in the top left corner."""
    img = Image.new("RGBA", (16, 16 * len(FLAMES)))
    for i, rows in enumerate(FLAMES):
        for y, row in enumerate(rows):
            for x, c in enumerate(row):
                if c != ".":
                    img.putpixel((x, 16 * i + y), FLAME_COLOURS[c] + (255,))
    return img


# where on the glass's picture each part of the chimney takes its faces from: the neck the top rows, the bulb from row 8
NECK_ROW, BULB_ROW = 0, 8


def glass(lit):
    """The chimney's glass: clear and faintly cool with the gas off. Lit, the bulb's rows (from BULB_ROW) are filled with
    the flame's warm light, warmest at its middle, and the neck's (from NECK_ROW) take a little of it. A thin upright
    glint in the second column, all the way down."""
    img = Image.new("RGBA", (16, 16))
    for y in range(16):
        if not lit:
            colour = (214, 228, 232, 30)
        elif y >= BULB_ROW:
            warm = max(0.0, 1.0 - abs(y - (BULB_ROW + 2.5)) / 3.5)
            colour = (255, round(196 + 30 * warm), round(120 + 50 * warm), round(78 + 46 * warm))
        else:
            colour = (255, 226, 178, 46)
        for x in range(16):
            img.putpixel((x, y), colour)
        img.putpixel((1, y), (255, 250, 232, 120) if lit else (255, 255, 255, 76))
    return img


def box(frm, to, texture, leave=(), uv=None, light=False):
    """An element with every face on {@code texture} but those in {@code leave} (covered whole by what they rest on);
    {@code uv}: a row of the picture each face starts at, one texel a pixel (the glass's parts, NECK_ROW and BULB_ROW)."""
    faces = {}
    for side in ALL:
        if side in leave:
            continue
        face = {"texture": "#" + texture}
        if uv is not None:
            w = to[2] - frm[2] if side in ("east", "west") else to[0] - frm[0]
            h = to[2] - frm[2] if side in ("up", "down") else to[1] - frm[1]
            face["uv"] = [0, uv, w, uv + h]
        faces[side] = face
    element = {"from": frm, "to": to, "faces": faces}
    if light:
        element["light_emission"] = 15
    return element


def flame_planes():
    """The flame: two planes crossed at the chimney's middle, seen from both sides."""
    y0, y1 = 5, 5 + FLAME_H
    lo, hi = 8 - FLAME_W / 2, 8 + FLAME_W / 2
    uv = [0, 0, FLAME_W, FLAME_H]
    return [
        {"from": [8, y0, lo], "to": [8, y1, hi], "light_emission": 15,
         "faces": {"east": {"texture": "#flame", "uv": uv}, "west": {"texture": "#flame", "uv": uv}}},
        {"from": [lo, y0, 8], "to": [hi, y1, 8], "light_emission": 15,
         "faces": {"north": {"texture": "#flame", "uv": uv}, "south": {"texture": "#flame", "uv": uv}}},
    ]


def model(lit):
    elements = [
        # the foot, the low dome on it, a short stem
        box([4.5, 0, 4.5], [11.5, 0.5, 11.5], "brass"),
        box([5, 0.5, 5], [11, 1.75, 11], "brass", leave=("down",)),
        box([6.5, 1.75, 6.5], [9.5, 2.75, 9.5], "brass", leave=("down", "up")),
        # the burner's collar, its knob out of the east side on a shaft
        box([6.25, 2.75, 6.25], [9.75, 4, 9.75], "brass", leave=("up",)),
        box([9.75, 3, 7.75], [10.5, 3.5, 8.25], "brass", leave=("west",)),
        box([10.5, 2.75, 7.25], [11, 3.75, 8.75], "knurl"),
        # the crown that cups the chimney's foot, the wick tube in it
        box([5.5, 4, 5.5], [10.5, 4.75, 10.5], "knurl"),
        box([7.5, 4.75, 7.5], [8.5, 5, 8.5], "brass", leave=("down",)),
        # the chimney: the bulb, a step in, the neck up to its open mouth
        box([5.75, 4.75, 5.75], [10.25, 9.25, 10.25], "glass", leave=("down",), uv=BULB_ROW, light=lit),
        box([6.25, 9.25, 6.25], [9.75, 10, 9.75], "glass", leave=("down",), uv=BULB_ROW, light=lit),
        box([6.75, 10, 6.75], [9.25, 16, 9.25], "glass", leave=("down", "up"), uv=NECK_ROW, light=lit),
    ]
    textures = {"particle": NW + "kitchen_tap_brass", "brass": NW + "kitchen_tap_brass", "knurl": NW + "kitchen_tap_knurl",
                "glass": NW + ("gas_lamp_glass_lit" if lit else "gas_lamp_glass")}
    if lit:
        elements += flame_planes()
        textures["flame"] = NW + "gas_lamp_flame"
    return {"parent": "minecraft:block/block", "render_type": "minecraft:translucent", "ambientocclusion": False,
            "textures": textures, "elements": elements}


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes((json.dumps(data, indent=2) + "\n").encode("utf-8"))


def main():
    textures = ASSETS / "textures/block"
    flame().save(textures / "gas_lamp_flame.png")
    write(textures / "gas_lamp_flame.png.mcmeta", {"animation": {"frametime": 3, "interpolate": True}})
    glass(True).save(textures / "gas_lamp_glass_lit.png")
    glass(False).save(textures / "gas_lamp_glass.png")
    write(ASSETS / "models/block/gas_lamp.json", model(True))
    write(ASSETS / "models/block/gas_lamp_off.json", model(False))
    variants = {}
    for facing, turn in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        for lit in (True, False):
            for powered in (False, True):
                for water in (False, True):
                    entry = {"model": NW + ("gas_lamp" if lit else "gas_lamp_off")}
                    if turn:
                        entry["y"] = turn
                    variants[f"facing={facing},lit={str(lit).lower()},powered={str(powered).lower()},"
                             f"waterlogged={str(water).lower()}"] = entry
    write(ASSETS / "blockstates/gas_lamp.json", {"variants": variants})
    write(ASSETS / "items/gas_lamp.json", {"model": {"type": "minecraft:model", "model": NW + "gas_lamp"}})
    print("wrote the gas lamp")


if __name__ == "__main__":
    main()

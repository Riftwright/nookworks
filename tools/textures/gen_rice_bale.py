"""The Rice Bale (kome-dawara): its textures, its model and its blockstate. Original pixel art, placed pixel by pixel in a
few clean colours. Deterministic.

The bale lies on its side, as hay does: a block of golden rice straw, its corners taken off twice so its section is an
octagon and it reads round - and stacks into a storehouse pile with the gaps showing between the bales. Its stalks run
its length, bound round with two twisted straw ropes. Its ends are the round straw lids (sandawara), coiled and a little
domed, lit from the upper left and set in the darker ends of the sack's straws. No rope runs its length or crosses the
lids: with one, the end read as a window's cross or a parcel, and the author, who had asked for it once, took the bale
without it when the two were shown side by side (2026-12-24).

- block/rice_bale_side.png   the straw of the sack, the stalks running down the texture (the bale's length), and the two
                             ropes across it, a shadow under each
- block/rice_bale_end.png    the lid
- models/block/rice_bale.json (lying along z), blockstates/rice_bale.json (along x, z; y stands it on end), items/

Run from the repo root:  python tools/textures/gen_rice_bale.py
"""
import json
from pathlib import Path

import itemkit

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/nookworks"

# Rice straw, darkest to palest (0-5), and the twisted rope, browner so that it reads at a glance (a-c).
STRAW = itemkit.tones("0 86693a 1 9b7f4a 2 b89c61 3 cdb57a 4 dfcb93 5 eddcab a 76552c b 9c763f c b48c54")
# The lid's straw, a hair warmer.
LID = itemkit.tones("0 8a6c39 1 ad8f53 2 c8aa69 3 d9c081 4 e6d298 5 f0e3b4")

SIDE = [
    "4342243324343233",
    "4342343323343234",
    "4332343224343224",
    "accbaccbaccbaccb",
    "ccbaccbaccbaccba",
    "1010010001010001",
    "4342343324343234",
    "4342343324343233",
    "4332333314343234",
    "3352343324343234",
    "5342333314343234",
    "accbaccbaccbaccb",
    "ccbaccbaccbaccba",
    "1010010001010001",
    "3342342324342234",
    "5342342324343234",
]

END = [
    "0112344323321110",
    "1134233443243211",
    "1341211111122431",
    "1321344334431221",
    "2413442222443132",
    "3214423443243123",
    "4124234433242124",
    "3143244554233123",
    "4143243543232132",
    "3124234432232123",
    "2134323322321132",
    "3213432223331123",
    "2321333333321032",
    "1231111111111321",
    "1123242332342211",
    "0111233423321110",
]


# The section, three boxes over each other: the full height a notch in from the sides, the full width a notch in from
# top and bottom, and one a pixel in all round between them - an octagon with its corners stepped twice.
SECTION = ((2, 0, 14, 16), (0, 2, 16, 14), (1, 1, 15, 15))


def model():
    """Lying along z, the lids north and south. The sides take the straw with its rows along the bale (turned a
    quarter on the east and west faces, whose texture runs up the face)."""
    def face(uv, rotation=0, cull=None):
        f = {"uv": uv, "texture": "#end" if cull in ("north", "south") else "#side"}
        if rotation:
            f["rotation"] = rotation
        if cull:
            f["cullface"] = cull
        return f
    elements = []
    for x0, y0, x1, y1 in SECTION:
        elements.append({"from": [x0, y0, 0], "to": [x1, y1, 16], "faces": {
            "north": face([16 - x1, 16 - y1, 16 - x0, 16 - y0], cull="north"),
            "south": face([x0, 16 - y1, x1, 16 - y0], cull="south"),
            "up": face([x0, 0, x1, 16]), "down": face([x0, 0, x1, 16]),
            "east": face([y0, 0, y1, 16], 90), "west": face([y0, 0, y1, 16], 90)}})
    return {"parent": "minecraft:block/block",
            "textures": {"particle": "nookworks:block/rice_bale_side", "side": "nookworks:block/rice_bale_side",
                         "end": "nookworks:block/rice_bale_end"},
            "elements": elements}


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes((json.dumps(data, indent=2) + "\n").encode("utf-8"))


def main():
    tex = ASSETS / "textures/block"
    itemkit.paint(itemkit.check(SIDE), STRAW).save(tex / "rice_bale_side.png")
    itemkit.paint(itemkit.check(END), LID).save(tex / "rice_bale_end.png")
    for gone in ("rice_bale_side_turned", "rice_bale_rope", "rice_bale_knot"):  # the round bale's, before
        (tex / f"{gone}.png").unlink(missing_ok=True)
    write_json(ASSETS / "models/block/rice_bale.json", model())
    write_json(ASSETS / "blockstates/rice_bale.json", {"variants": {
        "axis=z": {"model": "nookworks:block/rice_bale"},
        "axis=x": {"model": "nookworks:block/rice_bale", "y": 90},
        "axis=y": {"model": "nookworks:block/rice_bale", "x": 90}}})
    write_json(ASSETS / "items/rice_bale.json", {"model": {"type": "minecraft:model", "model": "nookworks:block/rice_bale"}})
    print("wrote the rice bale")


if __name__ == "__main__":
    main()

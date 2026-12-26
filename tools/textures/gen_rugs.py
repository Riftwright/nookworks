"""Rugs (2026-12-11): patterned rugs that join into one big rug with a border round the outside, and plain
carpets in colours vanilla lacks. The author: 「カーペットってもう少し色のバリエーションや模様付きみたいなのがあれば
いいのにね」, then 「模様や色は、いくつか試作して写真を見せて」, and shown them: 「どれも素敵…全部いれていいよ」.

A rug block knows which of its four sides join another of the same rug (block.RugBlock); each of the sixteen ways
has its own texture, made here from two drawings: the field, a 16x16 tile whose pattern runs on across joined
squares, and the border, a few rows drawn along the top and turned for the other sides, with a corner where two
borders meet. The fabric pass shades each pixel by where it is alone (texkit's ramp and position noise), so the same
pixel of two variants comes out the same and the joins show no seam.

The plain carpets need no texture: their model takes vanilla's white wool by name and tints it (registry.ModRugs).

Writes textures/block/rug/<rug>_<mask>.png (mask bits: north 1, east 2, south 4, west 8 - set where that side joins),
the models, blockstates, item models, recipes and loot tables, adds them to the vanilla tags wool carpets
are in, and writes build/rugs_preview.png (every rug as a 3x3 rug, at 8x).
"""
import json
import sys
from pathlib import Path

from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
import texkit  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/nookworks"
TEX = ASSETS / "textures/block/rug"

N, E, S, W = 1, 2, 4, 8


# ---- the rugs: a field tile and a border (rows from the outer edge in, each a colour along the side, with its corner colour)

def striped():
    cream, navy, red = (226, 214, 186), (52, 66, 104), (156, 52, 52)
    def field(x, y):
        m = x % 8
        return navy if m in (1, 2) else red if m == 5 else cream
    border = [(lambda x: navy, navy), (lambda x: navy, navy), (lambda x: red, red)]
    return field, border


def gingham():
    white, pink, red, dark = (236, 228, 214), (212, 138, 134), (176, 56, 60), (128, 36, 44)
    def field(x, y):
        a, b = (x // 4) % 2 == 0, (y // 4) % 2 == 0
        return red if a and b else pink if a or b else white
    border = [(lambda x: dark, dark), (lambda x: dark, dark), (lambda x: white, white)]
    return field, border


def bordered():
    green, dark, gold = (82, 110, 74), (44, 62, 42), (196, 160, 80)
    def field(x, y):
        return green
    border = [(lambda x: dark, dark), (lambda x: dark, dark), (lambda x: gold, gold), (lambda x: dark, dark)]
    return field, border


def medallion():
    red, navy, cream, gold, deep = (138, 40, 40), (44, 56, 96), (222, 200, 152), (200, 150, 60), (30, 38, 66)
    def field(x, y):
        dx, dy = abs(x - 8), abs(y - 8)          # a medallion in the middle of every tile
        d = dx + dy
        if d == 0:
            return gold
        if d <= 2:
            return cream
        if d == 3:
            return navy
        cx, cy = min(x, 16 - x), min(y, 16 - y)  # a small flower where four tiles meet
        c = cx + cy
        if c == 0:
            return gold
        if c == 1:
            return cream
        if (dx == 0 or dy == 0) and d == 5:
            return gold                          # dots on the medallion's points
        return red
    border = [(lambda x: deep, deep), (lambda x: gold if x % 4 == 1 else navy, navy),
              (lambda x: navy, navy), (lambda x: cream, cream)]
    return field, border


def kilim():
    terra, cream, black, mustard = (178, 86, 48), (232, 214, 170), (44, 34, 32), (210, 160, 50)
    def field(x, y):
        d = abs(x - 8) + abs(y - 8)
        if d <= 1:
            return mustard
        if d == 3:
            return black
        if d == 5:
            return cream
        c = min(x, 16 - x) + min(y, 16 - y)
        if c <= 1:
            return mustard
        if c == 2:
            return black
        return terra
    border = [(lambda x: black, black), (lambda x: cream if (x // 2) % 2 == 0 else black, black),
              (lambda x: black, black)]
    return field, border


def floral():
    cream, yellow, pink, blue, leaf = (232, 222, 196), (226, 190, 70), (214, 120, 140), (112, 142, 204), (110, 140, 80)
    dark, green = (78, 104, 64), (106, 136, 86)
    flowers = [((4, 4), pink), ((12, 12), blue)]
    def field(x, y):
        for (fx, fy), petal in flowers:
            dx, dy = x - fx, y - fy
            if dx == 0 and dy == 0:
                return yellow
            if abs(dx) + abs(dy) == 1:
                return petal
            if (dx, dy) in ((2, 1), (1, 2), (-2, -1), (-1, -2)):
                return leaf
        return cream
    border = [(lambda x: dark, dark), (lambda x: green, green), (lambda x: cream, cream)]
    return field, border


RUGS = {"medallion": medallion, "kilim": kilim, "floral": floral, "striped": striped, "gingham": gingham, "bordered": bordered}

# plain carpets: the tint over vanilla's white wool (it averages about 92% white, so each is set a little lighter)
PLAIN = {
    "beige": (232, 212, 174), "terracotta": (212, 114, 80), "navy": (60, 74, 124), "wine": (138, 46, 64),
    "sage": (164, 190, 142), "mustard": (206, 152, 44), "dusty_rose": (224, 164, 164), "slate": (122, 138, 156),
}


# what each is made of: four carpets (white unless named in BASE) and two more things, giving four
RECIPES = {
    "medallion_rug": ["#c:dyes/blue", "#c:dyes/yellow"],
    "kilim_rug": ["#c:dyes/black", "#c:dyes/yellow"],
    "floral_rug": ["#minecraft:small_flowers", "#c:dyes/green"],
    "striped_rug": ["#c:dyes/blue", "#c:dyes/red"],
    "gingham_rug": ["#c:dyes/red", "#c:dyes/white"],
    "bordered_rug": ["#c:dyes/black", "#c:dyes/yellow"],
    "beige_carpet": ["#c:dyes/brown", "#c:dyes/white"],
    "terracotta_carpet": ["#c:dyes/orange", "#c:dyes/brown"],
    "navy_carpet": ["#c:dyes/blue", "#c:dyes/black"],
    "wine_carpet": ["#c:dyes/red", "#c:dyes/black"],
    "sage_carpet": ["#c:dyes/green", "#c:dyes/white"],
    "mustard_carpet": ["#c:dyes/yellow", "#c:dyes/brown"],
    "dusty_rose_carpet": ["#c:dyes/pink", "#c:dyes/gray"],
    "slate_carpet": ["#c:dyes/light_blue", "#c:dyes/gray"],
}
BASE = {"medallion_rug": "minecraft:red_carpet", "kilim_rug": "minecraft:orange_carpet", "bordered_rug": "minecraft:green_carpet"}


# ---- drawing

def compose(field, border, mask):
    px = [[field(x, y) for x in range(16)] for y in range(16)]
    b = len(border)
    def side(open_, put):
        if open_:
            for k, (row, _) in enumerate(border):
                for t in range(16):
                    put(k, t, row(t))
    side(not mask & N, lambda k, t, c: px[k].__setitem__(t, c))
    side(not mask & S, lambda k, t, c: px[15 - k].__setitem__(15 - t, c))
    side(not mask & W, lambda k, t, c: px[15 - t].__setitem__(k, c))
    side(not mask & E, lambda k, t, c: px[t].__setitem__(15 - k, c))
    corners = [(N, W, lambda i, j: (j, i)), (N, E, lambda i, j: (j, 15 - i)),
               (S, W, lambda i, j: (15 - j, i)), (S, E, lambda i, j: (15 - j, 15 - i))]
    for a, c, at in corners:
        if not mask & a and not mask & c:
            for i in range(b):
                for j in range(b):
                    y, x = at(i, j)
                    px[y][x] = border[min(i, j)][1]
    return px


def fabric(px, seed):
    """Wool's grain, by position alone: a soft wash, single fibres a shade off, and rows of knots."""
    img = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            c = px[y][x]
            t = (0.45 * texkit._smooth(x, y, 4, 4, seed, 16, 16, True) + 0.3 * texkit._hash(x, y, seed)
                 + (0.18 if (x + y // 2) % 2 == 0 else -0.18))
            r, g, b = texkit._shade(texkit.ramp(c), t * 0.8)
            img.putpixel((x, y), (r, g, b, 255))
    return img


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes((json.dumps(data, indent=2) + "\n").encode("utf-8"))


def main():
    TEX.mkdir(parents=True, exist_ok=True)
    sheet = Image.new("RGBA", (len(RUGS) * (3 * 16 + 4), 3 * 16), (0, 0, 0, 0))
    for i, (name, make) in enumerate(RUGS.items()):
        field, border = make()
        tiles = {}
        for mask in range(16):
            img = fabric(compose(field, border, mask), 7)
            img.save(TEX / f"{name}_{mask}.png")
            tiles[mask] = img
            write_json(ASSETS / f"models/block/rug/{name}_{mask}.json",
                       {"parent": "nookworks:block/rug_base", "textures": {"rug": f"nookworks:block/rug/{name}_{mask}"}})
        variants = {}
        for mask in range(16):
            key = ",".join(f"{d}={'true' if mask & bit else 'false'}" for d, bit in (("east", E), ("north", N), ("south", S), ("west", W)))
            variants[key] = {"model": f"nookworks:block/rug/{name}_{mask}"}
        write_json(ASSETS / f"blockstates/{name}_rug.json", {"variants": variants})
        write_json(ASSETS / f"items/{name}_rug.json", {"model": {"type": "minecraft:model", "model": f"nookworks:block/rug/{name}_0"}})
        # the preview: a 3x3 rug
        for gy in range(3):
            for gx in range(3):
                mask = (N if gy > 0 else 0) | (S if gy < 2 else 0) | (W if gx > 0 else 0) | (E if gx < 2 else 0)
                sheet.paste(tiles[mask], (i * 52 + gx * 16, gy * 16))
    write_json(ASSETS / "models/block/rug_base.json", {
        "parent": "minecraft:block/thin_block",
        "textures": {"particle": "#rug"},
        "elements": [{"from": [0, 0, 0], "to": [16, 1, 16], "faces": {
            "down": {"uv": [0, 0, 16, 16], "texture": "#rug", "cullface": "down"},
            "up": {"uv": [0, 0, 16, 16], "texture": "#rug"},
            "north": {"uv": [0, 0, 16, 1], "texture": "#rug", "cullface": "north"},
            "south": {"uv": [0, 15, 16, 16], "texture": "#rug", "cullface": "south"},
            "west": {"uv": [0, 0, 1, 16], "rotation": 90, "texture": "#rug", "cullface": "west"},
            "east": {"uv": [15, 0, 16, 16], "rotation": 270, "texture": "#rug", "cullface": "east"}}}]})
    write_json(ASSETS / "models/block/tinted_carpet.json", {
        "parent": "minecraft:block/thin_block",
        "textures": {"particle": "minecraft:block/white_wool", "wool": "minecraft:block/white_wool"},
        "elements": [{"from": [0, 0, 0], "to": [16, 1, 16], "faces": {
            f: dict({"uv": [0, 0, 16, 16] if f in ("down", "up") else [0, 15, 16, 16], "texture": "#wool", "tintindex": 0},
                    **({"cullface": f} if f != "up" else {}))
            for f in ("down", "up", "north", "south", "west", "east")}}]})
    for name, rgb in PLAIN.items():
        write_json(ASSETS / f"blockstates/{name}_carpet.json", {"variants": {"": {"model": "nookworks:block/tinted_carpet"}}})
        write_json(ASSETS / f"items/{name}_carpet.json", {"model": {"type": "minecraft:model", "model": "nookworks:block/tinted_carpet",
                   "tints": [{"type": "minecraft:constant", "value": (rgb[0] << 16) | (rgb[1] << 8) | rgb[2]}]}})
    data = ROOT / "src/main/resources/data"
    for name, extra in RECIPES.items():
        ingredients = ["minecraft:white_carpet" if name not in BASE else BASE[name]] * 4 + extra
        write_json(data / f"nookworks/recipe/{name}.json", {"type": "minecraft:crafting_shapeless", "category": "building",
                   "group": "rug" if name.endswith("_rug") else "new_carpet", "ingredients": ingredients,
                   "result": {"count": 4, "id": f"nookworks:{name}"}})
        write_json(data / f"nookworks/loot_table/blocks/{name}.json", {"type": "minecraft:block", "random_sequence": f"nookworks:blocks/{name}",
                   "pools": [{"rolls": 1, "bonus_rolls": 0.0, "entries": [{"type": "minecraft:item", "name": f"nookworks:{name}"}],
                              "condition": {"type": "minecraft:survives_explosion"}}]})
    # the plain carpets are wool carpets, as the beds and cushions of their colours are beds and cushions (12-25), and with
    # them dampen vibrations, are washed away by water, and a step on one sounds with the block below; the rugs do the
    # same by name, and are a group of their own to sort by (they join one another, which no wool carpet does)
    carpets = [f"nookworks:{name}_carpet" for name in PLAIN]
    rugs = [f"nookworks:{name}" for name in RECIPES if f"nookworks:{name}" not in carpets]
    for kind in ("block", "item"):
        write_json(data / f"minecraft/tags/{kind}/wool_carpets.json", {"values": carpets})
    write_json(data / "nookworks/tags/item/rugs.json", {"values": rugs})
    for tag in ("block/dampens_vibrations", "item/dampens_vibrations", "block/washed_away_by_fluids", "block/combination_step_sound_blocks"):
        path = data / f"minecraft/tags/{tag}.json"
        tagged = json.loads(path.read_text(encoding="utf-8")) if path.exists() else {"values": []}
        tagged["values"] = [v for v in tagged["values"] if v not in rugs + carpets] + rugs
        write_json(path, tagged)
    beds_and_cushions(data)
    out = ROOT / "build/rugs_preview.png"
    out.parent.mkdir(exist_ok=True)
    sheet.resize((sheet.width * 8, sheet.height * 8), Image.NEAREST).save(out)
    print("wrote", len(RUGS) * 16, "rug textures,", len(PLAIN), "plain carpets; preview", out)


# ---- beds and cushions in the same colours (prototype): vanilla's white bed and cushion, tinted

OFF = 0.05  # how far the blanket's tinted faces stand off the white bed's own, so the two never fight
# each blanket face over vanilla's white bed: (texture, face, element from, element to, uv); the blanket is the rectangle
# that a coloured vanilla bed has in its colour (rows 7-10 of the sides, the head's top below the pillow, the foot's top);
# each reaches over the edge to the next one's plane, or the white bed's own edge shows between them as a dotted line
BLANKET = {
    "head": [("white_bed_head_up", "up", [-OFF, 9 + OFF, 8], [16 + OFF, 9 + OFF, 16], [0, 8, 16, 16]),
             ("white_bed_head_west", "west", [-OFF, 5, 8], [-OFF, 9 + OFF, 16], [8, 7, 16, 11]),
             ("white_bed_head_east", "east", [16 + OFF, 5, 8], [16 + OFF, 9 + OFF, 16], [0, 7, 8, 11])],
    "foot": [("white_bed_foot_up", "up", [-OFF, 9 + OFF, 0], [16 + OFF, 9 + OFF, 16 + OFF], [0, 0, 16, 16]),
             ("white_bed_foot_west", "west", [-OFF, 5, 0], [-OFF, 9 + OFF, 16 + OFF], [0, 7, 16, 11]),
             ("white_bed_foot_east", "east", [16 + OFF, 5, 0], [16 + OFF, 9 + OFF, 16 + OFF], [0, 7, 16, 11]),
             ("white_bed_foot_south", "south", [-OFF, 5, 16 + OFF], [16 + OFF, 9 + OFF, 16 + OFF], [0, 7, 16, 11])],
}


def beds_and_cushions(data):
    for part, faces in BLANKET.items():
        elements = []
        for texture, face, start, end, uv in faces:
            f = {"uv": uv, "texture": f"#{texture}", "tintindex": 0}
            if face != "up":
                f["cullface"] = face
            elements.append({"from": start, "to": end, "faces": {face: f}})
        write_json(ASSETS / f"models/block/bed_{part}_blanket.json", {
            "parent": "minecraft:block/template_bed",
            "textures": dict({"particle": "minecraft:block/oak_planks"}, **{t: f"minecraft:block/{t}" for t, *_ in faces}),
            "elements": elements})
    turn = {"north": 0, "east": 90, "south": 180, "west": 270}
    for name, rgb in PLAIN.items():
        dyes = RECIPES[f"{name}_carpet"]
        tint = [{"type": "minecraft:constant", "value": (rgb[0] << 16) | (rgb[1] << 8) | rgb[2]}]
        parts = []
        for facing, y in turn.items():
            for part in ("head", "foot"):
                when = {"facing": facing, "part": part}
                for model in (f"minecraft:block/white_bed_{part}", f"nookworks:block/bed_{part}_blanket"):
                    apply = {"model": model}
                    if y:
                        apply["y"] = y
                    parts.append({"when": when, "apply": apply})
        write_json(ASSETS / f"blockstates/{name}_bed.json", {"multipart": parts})
        foot = {"left_rotation": [0.0, 0.0, 0.0, 1.0], "right_rotation": [0.0, 0.0, 0.0, 1.0], "scale": [1.0, 1.0, 1.0], "translation": [0.0, 0.0, 1.0]}
        write_json(ASSETS / f"items/{name}_bed.json", {"model": {"type": "minecraft:composite", "models": [
            {"type": "minecraft:model", "model": "minecraft:block/white_bed_head"},
            {"type": "minecraft:model", "model": "nookworks:block/bed_head_blanket", "tints": tint},
            {"type": "minecraft:model", "model": "minecraft:block/white_bed_foot", "transformation": foot},
            {"type": "minecraft:model", "model": "nookworks:block/bed_foot_blanket", "tints": tint, "transformation": foot}]}})
        write_json(ASSETS / f"items/{name}_cushion.json", {"model": {"type": "minecraft:model", "model": "minecraft:item/white_cushion", "tints": tint}})
        write_json(data / f"nookworks/recipe/{name}_bed.json", {"type": "minecraft:crafting_shapeless", "category": "misc", "group": "new_bed",
                   "ingredients": ["minecraft:white_bed"] + dyes, "result": {"count": 1, "id": f"nookworks:{name}_bed"}})
        write_json(data / f"nookworks/recipe/{name}_cushion.json", {"type": "minecraft:crafting_shapeless", "category": "misc", "group": "new_cushion",
                   "ingredients": ["minecraft:white_cushion"] * 4 + dyes, "result": {"count": 4, "id": f"nookworks:{name}_cushion"}})
        write_json(data / f"nookworks/loot_table/blocks/{name}_bed.json", {"type": "minecraft:block", "random_sequence": f"nookworks:blocks/{name}_bed",
                   "pools": [{"rolls": 1, "condition": {"type": "minecraft:survives_explosion"}, "entries": [{"type": "minecraft:item",
                              "name": f"nookworks:{name}_bed", "condition": {"type": "minecraft:match_block", "blocks": f"nookworks:{name}_bed",
                                                                             "state": {"part": "head"}}}]}]})
    beds = [f"nookworks:{name}_bed" for name in PLAIN]
    cushions = [f"nookworks:{name}_cushion" for name in PLAIN]
    for tag, ids in (("block/beds", beds), ("item/beds", beds), ("item/cushions", cushions)):
        path = data / f"minecraft/tags/{tag}.json"
        tagged = json.loads(path.read_text(encoding="utf-8")) if path.exists() else {"values": []}
        tagged["values"] = [v for v in tagged["values"] if v not in ids] + ids
        write_json(path, tagged)


if __name__ == "__main__":
    main()

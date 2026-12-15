"""Generate the Velarium gear textures (all original pixel art). Deterministic.

The sword, the axe, the spear, the four armour pieces and the worn armour are the set the user picked on 2026-12-14, drawn in
velarium_set.py; the shovel stayed as it was, and is here.

Items:  velarium_sword / _pickaxe / _hoe / _axe / _shovel / _spear, the spear in the hand (velarium_spear_in_hand, 32x32),
        and the four armour pieces (placed by hand). The horse's and the nautilus's armour have no picture of ours: their
        icons are vanilla's diamond ones in Velarium's colours, put on by the game as it loads (BEAST_COLOURS below)
Entity: textures/entity/equipment/{humanoid,humanoid_leggings}/velarium.png (worn armour, 64x32) and
        humanoid_baby/velarium.png (all four pieces on a baby's smaller model, one 64x64 sheet),
        horse_body/velarium.png (64x64) and nautilus_body/velarium.png (128x128)

Velarium is a metal - past netherite, and drawn as one: a deep violet steel with a cold blue-green sheen running
through it, the colours of the hand-finished Block of Velarium. The tool and armour icons are placed pixel by pixel,
shaded as vanilla shades its metal gear: an edge catching the light on the upper left, the far side in shadow, a dark
outline all round, and the sheen as a fleck or two of teal along the lit edge where a real blade would flash. The
hammer's sprite is drawn outside the scripts (HAND_FINISHED.md); gen_hammers.py, retired, drew it before.

Run from the repo root:  python tools/textures/gen_velarium_gear.py
"""
import math
import random
from pathlib import Path

from PIL import Image

import hand_finished
import velarium_set as picked

ROOT = Path(__file__).resolve().parents[2]
ITEM = ROOT / "src/main/resources/assets/nookworks/textures/item"
EQUIP = ROOT / "src/main/resources/assets/nookworks/textures/entity/equipment"

CLEAR = (0, 0, 0, 0)
OUTLINE = (26, 14, 46)
DEEP, DARK, MID, LIGHT, EDGE = (52, 30, 94), (78, 50, 138), (112, 80, 182), (150, 122, 218), (196, 178, 244)
SHEEN, GLINT = (92, 210, 172), (172, 250, 222)  # the Block of Velarium's teal
# the handle: the stick's shades (outline, dark, mid, light), wound with a dark leather grip near the hand
STICK = ((40, 30, 11), (73, 54, 21), (104, 78, 30), (137, 103, 39))
GRIP = ((30, 22, 18), (58, 42, 34), (84, 62, 48))
BRASS = ((96, 66, 26), (150, 110, 44), (206, 160, 70), (240, 206, 120))


def blank(w=16, h=16):
    return Image.new("RGBA", (w, h), CLEAR)


def rgba(c):
    return c + (255,) if len(c) == 3 else c


# ---------------------------------------------------------------- tools
# The tool icons, placed pixel by pixel (2026-10-09; the user: the first ones were not pretty, the axe's angle wrong -
# its head stood upright on a slanting handle). Every head is drawn along the handle's slant: the handle a one-pixel
# stair from the lower left, the head square to it, the blades shaded in bands from the edge facing the upper left (lit)
# to the far edge (shadow), as vanilla shades its tools, with one or two flecks of the Velarium teal on the lit edge.
# 0 the violet outline; 1-7 the metal, deepest to highlight; t u v the teal, shadow to glint; a-d the handle's wood
# (a its outline), e-g the leather grip (e its outline), w-z brass (w deepest).
TOOL_SHADES = {
    "0": OUTLINE, "1": (30, 14, 62), "2": DEEP, "3": DARK, "4": MID, "5": LIGHT, "6": (178, 154, 236), "7": (212, 198, 250),
    "t": (60, 160, 140), "u": SHEEN, "v": GLINT,
    "a": STICK[0], "b": STICK[1], "c": STICK[2], "d": STICK[3], "e": GRIP[0], "f": GRIP[1], "g": GRIP[2],
    "w": BRASS[0], "x": BRASS[1], "y": BRASS[2], "z": BRASS[3],
}
TOOL_ICONS = {
    # the head arched over the handle's end, both points the same length from it
    "velarium_pickaxe": [
        "................",
        "................",
        "..0000..........",
        ".0245v00........",
        "..00235600......",
        "....0024670.....",
        "......024670....",
        ".......024u0....",
        "......ac02460...",
        ".....ada.0250...",
        "....aca...0360..",
        "...ega....0250..",
        "..efe......040..",
        ".ege.......020..",
        "..e.........0...",
        "................",
    ],
    # a pointed blade along the handle's line
    "velarium_shovel": [
        "................",
        "...........000..",
        "..........07640.",
        ".........076430.",
        "........0v64320.",
        ".......0764320..",
        "........04320...",
        ".......ad020....",
        "......aca.0.....",
        ".....ada........",
        "....aca.........",
        "...ega..........",
        "..efe...........",
        ".ege............",
        "..e.............",
        "................",
    ],
    # a bar out over the handle's top, its blade turned down at the end
    "velarium_hoe": [
        "................",
        ".....00000000...",
        "....0766v66650..",
        "...05333333330..",
        "...06300000c0...",
        "...0u30..ada....",
        "...0420.aca.....",
        "...030.ada......",
        "....0.aca.......",
        ".....ada........",
        "....aca.........",
        "...ega..........",
        "..efe...........",
        ".ege............",
        "..e.............",
        "................",
    ],
}

def tool_icon(rows):
    """One tool icon, as placed (the outline included: no grain pass, which would break its edges)."""
    img = Image.new("RGBA", (len(rows[0]), len(rows)), CLEAR)
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != ".":
                img.putpixel((x, y), rgba(TOOL_SHADES[ch]))
    return img


def tools():
    return {**{name: tool_icon(rows) for name, rows in TOOL_ICONS.items()}, **{f"velarium_{n}": draw() for n, draw in (
        ("sword", picked.sword), ("axe", picked.axe), ("spear", picked.spear), ("spear_in_hand", picked.spear_in_hand))}}


def armour_icons():
    return {f"velarium_{n}": picked.letters(rows).image() for n, rows in (
        ("helmet", picked.HELMET), ("chestplate", picked.CHEST), ("leggings", picked.LEGS), ("boots", picked.BOOTS))}


# ---------------------------------------------------------------- worn armour

SIDES = ("right", "front", "left", "back")


# The worn armour's own shades (the icons and tools keep theirs): the same violet steel, its shadows turning towards
# indigo and its lights towards a pinkish lilac, as a painter turns them. No near-black: a plate's end is one DEEP row,
# drawn only where a plate really ends.
W_DEEP, W_DARK, W_MID, W_LIGHT = (40, 30, 98), (70, 52, 144), (108, 80, 184), (148, 118, 218)
W_LILAC, W_EDGE = (180, 150, 234), (214, 188, 248)


def plate(img, x, y, w, h, rows=None, rivets=True, ends=True, lit_top=True, seed=0):
    """
    One armour plate on a face: its top rim catching the light, the plate lit towards the top and darkening down, lit
    down its left side and shaded down its right, rivets at its upper corners. {@code ends}: the plate ends at the
    bottom of {@code rows}, and its last row is in DEEP shade - only there: a dark row at the foot of every face cut
    the figure into stripes. {@code rows} limits it to part of the face (the rest stays clear), as a boot covers only
    the foot. A scuff or two catches the light towards the upper left, a dent or two is dark towards the lower right.
    """
    y0, y1 = rows if rows else (0, h)
    last = y1 - 1 if ends else y1
    for j in range(y0, y1):
        t = (j - y0) / max(1, last - y0 - 1)
        for i in range(w):
            if j == y0 and lit_top:
                c = W_EDGE if 0 < i < w - 1 else W_LIGHT
            elif j == last:
                c = W_DEEP
            elif i == 0:
                c = W_LIGHT
            elif i == w - 1:
                c = W_DARK
            else:
                c = W_LIGHT if t < 0.2 else W_MID if t < 0.6 else W_DARK
            img.putpixel((x + i, y + j), rgba(c))
    if rivets and w >= 5 and y1 - y0 >= 4:
        img.putpixel((x + 1, y + y0 + 1), rgba(W_EDGE))
        img.putpixel((x + w - 2, y + y0 + 1), rgba(W_EDGE))
    if w >= 4 and y1 - y0 >= 5:
        rng = random.Random(seed * 131 + x * 7 + y)
        inner_w, inner_h = w - 2, (last - y0 - 1)
        for _ in range(1 if w < 6 else 2):  # scuffs, upper left; dents, lower right
            sx = x + 1 + rng.randrange(max(1, inner_w // 2))
            sy = y + y0 + 1 + rng.randrange(max(1, inner_h // 2))
            if img.getpixel((sx, sy))[:3] in (W_MID, W_LIGHT):
                img.putpixel((sx, sy), rgba(W_LILAC))
            dx = x + w - 2 - rng.randrange(max(1, inner_w // 2))
            dy = y + last - 1 - rng.randrange(max(1, inner_h // 2))
            if img.getpixel((dx, dy))[:3] == W_MID:  # a step down only: deeper, a dent read as a hole
                img.putpixel((dx, dy), rgba(W_DARK))


def box(u, v, w, h, d):
    """Where each face of a model cube textured from (u, v) sits: the layout every vanilla entity model uses."""
    return {"top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d), "right": (u, v + d, d, h),
            "front": (u + d, v + d, w, h), "left": (u + d + w, v + d, d, h), "back": (u + d + w + d, v + d, w, h)}


# ---------------------------------------------------------------- the beasts' armour

# The cloth under the plates: the Velarium teal dyed dark.
CLOTH = ((20, 54, 66), (30, 78, 90), (42, 104, 112), (62, 136, 138))
STRAP = ((26, 20, 18), (46, 34, 28))

# AbstractEquineModel's cubes, which the horse's armour is drawn on.
HORSE_BODY = box(0, 32, 10, 10, 22)
HORSE_HEAD = box(0, 13, 6, 5, 7)
HORSE_MUZZLE = box(0, 25, 4, 5, 5)
HORSE_NECK = box(0, 35, 4, 12, 7)
HORSE_LEG = box(48, 21, 4, 11, 4)


# The icons of the horse's and the nautilus's armour are vanilla's, in our colours (the user, 2026-12-13), as vanilla's own
# are one picture in each metal's colours. No recoloured picture is shipped (it would still be Mojang's): the items atlas
# (assets/minecraft/atlases/items.json) has the game map the diamond icons' colours, named here, to ours when it loads
# them, as it makes the armour trims. A colour vanilla changes is left as it is there; AssetAudit says so first.
BEAST_COLOURS = {
    # the saddle cloth: the worn armour's teal
    (111, 108, 15): (30, 78, 90), (159, 154, 0): (42, 112, 116), (194, 190, 10): (66, 154, 150),
    # the horse's plates, dark to light; the two lightest are the nautilus's too
    (26, 170, 167): (66, 40, 118), (32, 197, 181): (92, 62, 156), (74, 237, 217): (128, 98, 200),
    (161, 251, 232): (168, 142, 232), (255, 255, 255): (212, 198, 250),
    # the nautilus's
    (20, 126, 122): (40, 22, 76), (25, 155, 145): (64, 40, 116), (30, 183, 171): (84, 56, 146), (67, 222, 201): (112, 80, 182),
}
PALETTES = ROOT / "src/main/resources/assets/nookworks/textures/palettes"


def palettes():
    """The two rows of colours the atlas reads: which to change, and into what."""
    for name, row in (("diamond_beast_armor", BEAST_COLOURS.keys()), ("velarium_beast_armor", BEAST_COLOURS.values())):
        img = Image.new("RGBA", (len(BEAST_COLOURS), 1), CLEAR)
        for x, c in enumerate(row):
            img.putpixel((x, 0), rgba(c))
        PALETTES.mkdir(parents=True, exist_ok=True)
        img.save(PALETTES / f"{name}.png")


def put(img, x, y, c):
    img.putpixel((x, y), rgba(c))


def lames(img, x, y, w, h, step, rows=None, lit=0):
    """Overlapping bands across a face, each lit along its top edge and dark where the next one covers it."""
    y0, y1 = rows or (0, h)
    for j in range(y0, y1):
        k = (j - y0) % step
        for i in range(w):
            c = W_LILAC if k == 0 else W_DARK if k == step - 1 else W_MID if k > (step - 1) // 2 + lit else W_LIGHT
            put(img, x + i, y + j, c)


def worn_horse():
    """
    A horse's armour: plates over the head, the nape, the chest and the rump, a teal cloth edged in brass over the back
    where the saddle goes, with a strap under the belly, and guards at the top of each leg. The throat, the ears, the
    mane, the tail and the legs below stay the horse's own. Every side face is drawn from the front backwards and laid
    on both sides of the horse, so that they match.
    """
    img = Image.new("RGBA", (64, 64), CLEAR)

    def both(cube, at, colour):
        """A pixel {@code at} = (from the front, down) on the right face and the same on the left."""
        i, j = at
        x, y, w, _ = cube["right"]
        put(img, x + w - 1 - i, y + j, colour)
        x, y, _, _ = cube["left"]
        put(img, x + i, y + j, colour)

    # The head: a plate over brow and cheeks, the eyes left open under a brow ridge, a stone between them.
    x, y, w, h = HORSE_HEAD["top"]  # its first row is the poll, its last the nose's end
    for j in range(h):
        for i in range(w):
            put(img, x + i, y + j, W_EDGE if i in (2, 3) and j > 1 else W_LILAC if j == 0 else W_LIGHT if 0 < i < w - 1 else W_MID)
    put(img, x + 2, y + 4, SHEEN)
    put(img, x + 3, y + 4, GLINT)
    _, _, d, h = HORSE_HEAD["right"]
    for j in range(h):
        for i in range(d):
            both(HORSE_HEAD, (i, j), W_LILAC if j == 0 else W_DEEP if j == h - 1 else W_LIGHT if j == 1 or i > 4 else W_MID)
    for i in (1, 2, 3):
        both(HORSE_HEAD, (i, 2), W_DARK)
        for x, w in ((HORSE_HEAD["right"][0], d), (HORSE_HEAD["left"][0], 0)):
            img.putpixel((x + w - 1 - i if w else x + i, HORSE_HEAD["right"][1] + 1), CLEAR)  # the eye
    both(HORSE_HEAD, (5, 2), BRASS[2])  # a rivet at the jaw
    x, y, w, h = HORSE_HEAD["back"]
    plate(img, x, y, w, h, rivets=False)
    x, y, w, h = HORSE_HEAD["front"]
    plate(img, x, y, w, h, rivets=False, ends=False)
    x, y, w, h = HORSE_MUZZLE["top"]
    for j in range(h):
        for i in range(w):
            put(img, x + i, y + j, W_DARK if j == h - 1 else W_EDGE if i in (1, 2) else W_LIGHT)
    for j in range(3):
        for i in range(HORSE_MUZZLE["right"][2]):
            if j < 2 or i > 1:  # the plate's lower edge rises towards the nostrils
                both(HORSE_MUZZLE, (i, j), W_DEEP if j == 2 or (j == 1 and i < 2) else W_LILAC if j == 0 else W_MID)

    # The nape: bands down the back half of the neck, the throat bare; every other band comes a pixel further forward.
    _, _, d, h = HORSE_NECK["right"]
    for j in range(h):
        k = j % 3
        reach = 5 if (j // 3) % 2 == 0 else 4
        for i in range(d - reach, d):
            c = W_LILAC if k == 0 else W_MID if k == 1 else W_DARK
            both(HORSE_NECK, (i, j), W_DEEP if i == d - reach and k == 2 else W_LIGHT if i == d - reach and k == 1 else c)
    x, y, w, h = HORSE_NECK["back"]
    lames(img, x, y, w, h, 3)
    x, y, w, h = HORSE_NECK["top"]
    for j in range(h):
        for i in range(w):
            put(img, x + i, y + j, W_MID)

    # The body. Along it from the front: the chest's plate, the cloth (6 to 16), the rump's plate.
    front, rear = 6, 16
    _, _, d, h = HORSE_BODY["right"]
    for j in range(h):
        for i in range(d):
            if i < front:
                k = j % 5
                both(HORSE_BODY, (i, j), W_DEEP if j == h - 1 else W_LILAC if k == 0 else W_DARK if k == 4 or i == front - 1
                     else W_LIGHT if k == 1 else W_MID)
            elif i >= rear:
                k = j % 5
                if j == h - 1 and i > rear + 3:
                    continue  # cut up over the hind leg's back
                both(HORSE_BODY, (i, j), W_DEEP if j == h - 1 else W_LILAC if k == 0 else W_DARK if k == 4 or i == rear
                     else W_LIGHT if k == 1 else W_MID)
            elif j < 8:
                rim = i in (front, rear - 1) or j == 7
                c = BRASS[2] if i == front else BRASS[1] if rim else CLOTH[2 if j < 3 else 1]
                if rim and j == 7:
                    c = BRASS[1] if i % 2 else BRASS[0]
                elif not rim and (i - front) % 3 == 1:
                    c = CLOTH[3 if j < 4 else 2]  # the folds
                both(HORSE_BODY, (i, j), c)
            elif i in (10, 11):
                both(HORSE_BODY, (i, j), BRASS[2] if j == 8 and i == 10 else STRAP[1 if i == 10 else 0])
    for at, c in (((2, 3), SHEEN), ((3, 2), GLINT), ((18, 6), SHEEN), ((19, 7), SHEEN), ((17, 2), BRASS[2]), ((4, 6), BRASS[2])):
        both(HORSE_BODY, at, c)
    for i in (8, 13):  # a stone in brass on either side of where a saddle's strap comes down
        for di, dj, c in ((0, -1, BRASS[3]), (-1, 0, BRASS[2]), (1, 0, BRASS[1]), (0, 1, BRASS[0]), (0, 0, GLINT if i == 8 else SHEEN)):
            both(HORSE_BODY, (i + di, 5 + dj), c)
    x, y, w, h = HORSE_BODY["top"]  # its first row is at the tail
    for j in range(h):
        i = h - 1 - j  # from the front, as on the sides
        for k in range(w):
            mid = 2 < k < w - 3
            if front <= i < rear:
                c = BRASS[3 if mid else 2] if i in (front, rear - 1) else CLOTH[3 if mid else 2]
            else:
                n = (i - rear) % 3 if i >= rear else i % 3
                c = W_EDGE if n == 0 and mid else W_LILAC if n == 0 else W_LIGHT if n == 1 else W_MID
            put(img, x + k, y + j, c)
    x, y, w, h = HORSE_BODY["bottom"]
    for j in range(h):
        if h - 1 - j in (10, 11):
            for k in range(w):
                put(img, x + k, y + j, STRAP[0])
    x, y, w, h = HORSE_BODY["front"]  # the chest: two plates and a brass boss with a stone where they meet
    plate(img, x, y, w, h, rows=(0, 5), ends=False, seed=3)
    plate(img, x, y, w, h, rows=(5, h), seed=5)
    for i in range(w):
        put(img, x + i, y + 4, W_DARK)
    for i, j, c in ((4, 3, 3), (5, 3, 3), (3, 4, 2), (3, 5, 2), (6, 4, 1), (6, 5, 1), (4, 6, 1), (5, 6, 0)):
        put(img, x + i, y + j, BRASS[c])
    for i, j, c in ((4, 4, GLINT), (5, 4, SHEEN), (4, 5, SHEEN), (5, 5, (60, 160, 140))):
        put(img, x + i, y + j, c)
    x, y, w, h = HORSE_BODY["back"]
    plate(img, x, y, w, h, rows=(0, 5), ends=False, seed=7)
    plate(img, x, y, w, h, rows=(5, h), seed=9)
    for i in range(w):
        put(img, x + i, y + 4, W_DARK)

    # The legs: a guard round the top of each.
    x, y, w, h = HORSE_LEG["top"]
    for j in range(h):
        for i in range(w):
            put(img, x + i, y + j, W_MID)
    for n, name in enumerate(SIDES):
        x, y, w, h = HORSE_LEG[name]
        plate(img, x, y, w, h, rows=(0, 5), rivets=False, seed=n)
    return img


# NautilusArmorModel's cubes: the shell's upper half, its lower half, which runs four further back to the mouth, and the
# wall across the mouth. The shell leads and the mouth trails: a nautilus swims shell first.
SHELL_UPPER = box(0, 0, 14, 10, 16)
SHELL_LOWER = box(0, 26, 14, 8, 20)
SHELL_WALL = box(48, 26, 14, 8, 0)


# The coil's line on a side of the shell, (from the front, down), placed by hand: from the lip of the mouth under, up the
# front, over and in to the stone. Worked out from a spiral's formula it came out with corners.
COIL = ((14, 11), (13, 12), (12, 13), (11, 13), (10, 13), (9, 13), (8, 12), (7, 11), (6, 10), (6, 9), (6, 8), (7, 7), (8, 6),
        (9, 5), (10, 5), (11, 5), (12, 6), (13, 7), (13, 8), (13, 9), (12, 10), (11, 11), (10, 11), (9, 10))
COIL_STONE = {(9, 8): GLINT, (10, 8): SHEEN, (9, 9): SHEEN, (10, 9): (60, 160, 140)}
COIL_HEART = (9.8, 8.9)
RAMP = (W_DEEP, W_DARK, W_MID, W_LIGHT, W_LILAC, W_EDGE)
PLATES = 8


def shell_side():
    """
    One side of the shell, 20 from the front back and 18 down (the upper half's 16 by 10 over the lower's 20 by 8): plates
    fanning out of the coil, the seams between them swept back as a nautilus's stripes are, a brass line winding into
    the coil with a stone at its heart, and a brass lip round the mouth. None where there is no shell.
    """
    cx, cy = COIL_HEART
    lip = {10 + j: i for j, i in enumerate((15, 15, 16, 17, 18, 18, 19, 19))}  # how far back the lower half's rows go
    out = []
    for j in range(18):
        row = []
        for i in range(20):
            if i > (15 if j < 10 else lip[j]):
                row.append(None)
                continue
            if j >= 10 and (i == lip[j] or i == lip[j] - 1 and j > 10 and lip[j] > lip[j - 1]):
                row.append(BRASS[3 if j < 13 else 2 if j < 16 else 1])
                continue
            if (i, j) in COIL_STONE:
                row.append(COIL_STONE[i, j])
                continue
            if (i, j) in COIL:
                row.append(BRASS[3 if j < 8 else 2 if j < 12 else 1])
                continue
            dx, dy = i - cx, j - cy
            r = math.hypot(dx, dy)
            if any(y == j and x < i for x, y in COIL) and any(y == j and x > i for x, y in COIL) and r < 4.6:  # in the coil
                row.append(W_LIGHT if dy < -1 else W_MID if dy < 2 else W_DARK)
                continue
            a = math.atan2(-dy, dx) % (2 * math.pi)  # 0 at the mouth's top, then up and over to the front
            seam = (a / (2 * math.pi) * PLATES + 0.09 * (r - 4.5)) % 1
            width = min(0.5, PLATES / (2 * math.pi * r))  # a pixel at any distance
            light = 2.9 - 0.16 * dy - 0.05 * dx + (0.3 if r > 5.5 else -0.4)
            light += -2.0 if seam < width else 0.9 if seam > 1 - width else 0
            row.append(RAMP[max(0, min(5, round(light)))])
        out.append(row)
    return out


def shell_rim():
    """Where the shell's plates end along its rim, from the top of the mouth over the back, down the front and under: 16
    along the top, 18 down, 20 along the bottom."""
    cx, cy = COIL_HEART
    rim = [(15 - n, 0) for n in range(16)] + [(0, n) for n in range(18)] + [(n, 17) for n in range(20)]
    marks = []
    for i, j in rim:
        a = math.atan2(cy - j, i - cx) % (2 * math.pi)
        marks.append(int(a / (2 * math.pi) * PLATES + 0.09 * (math.hypot(i - cx, j - cy) - 4.5)))
    ends = [n for n in range(1, len(marks)) if marks[n] != marks[n - 1]]
    laps = set(ends)
    for a, b in zip([0] + ends, ends + [len(marks)]):  # a wide plate laps once or twice more on its way across
        parts = max(1, round((b - a) / 5))
        laps.update(a + round((b - a) * k / parts) for k in range(1, parts))
    return sorted(laps)


def worn_nautilus():
    """A nautilus's armour: both sides from {@link shell_side}, and its plates going on over the back, down the front and
    under the belly, narrow bands there, each bowed across
    the shell and lapping the next. (Rivets on them made a face of each plate, and a brass ridge tied them up as a present.)"""
    img = Image.new("RGBA", (128, 128), CLEAR)
    side = shell_side()
    seams = shell_rim()

    def across(x, y, n, dim=0.0):
        """Row {@code n} of the rim's way round, across the shell's 14."""
        for k in range(14):
            mid = min(k, 13 - k)
            at = n + (2 if mid > 4 else 1 if mid > 1 else 0)  # the plates' ends bow back along the middle
            before = max([s for s in seams if s <= at], default=-1)
            after = min([s for s in seams if s > at], default=len(side) * 3 + 2)
            t = (at - before) / max(1, after - before - 1)
            light = 4.6 - 2.9 * t - dim - (0.9 if mid == 0 else 0.3 if mid == 1 else 0) + (0.5 if mid == 6 else 0)
            if at == after - 1:
                light -= 0.5  # the shade where the next one laps it
            c = RAMP[max(0, min(5, round(light)))]
            put(img, x + k, y, c)

    for j in range(18):
        for i in range(20):
            c = side[j][i]
            if c is None:
                continue
            cube, row = (SHELL_UPPER, j) if j < 10 else (SHELL_LOWER, j - 10)
            x, y, d, _ = cube["right"]
            put(img, x + d - 1 - i, y + row, c)
            x, y, _, _ = cube["left"]
            put(img, x + i, y + row, c)
    x, y, _, h = SHELL_UPPER["top"]  # the first row at the mouth
    for j in range(h):
        across(x, y + j, j)
    x, y, _, h = SHELL_UPPER["front"]
    for j in range(h):
        across(x, y + j, 16 + j, 0.04 * j)
    x, y, _, h = SHELL_LOWER["front"]
    for j in range(h):
        across(x, y + j, 26 + j, 0.4 + 0.08 * j)
    x, y, w, h = SHELL_UPPER["back"]  # over the mouth: one plate, its brass lip where the body comes out
    plate(img, x, y, w, h, rivets=False, ends=False, seed=4)
    for k in range(w):
        put(img, x + k, y + h - 1, BRASS[2 if 2 < k < w - 3 else 1])
        put(img, x + k, y + h - 2, W_DARK)
    x, y, w, h = SHELL_LOWER["bottom"]
    dip = (0, 0, 1, 2, 3, 3, 3, 3, 3, 3, 2, 1, 0, 0)  # how far the lip is cut in across the belly
    for j in range(h):  # the first row at the mouth
        across(x, y + j, 34 + 19 - j, 1.3)
        for k in range(w):
            if j < dip[k]:
                img.putpixel((x + k, y + j), CLEAR)
            elif j == dip[k] or dip[k] < 3 and j == dip[k] + 1 and 0 < k < w - 1 and 1 < dip[k] + 1:
                put(img, x + k, y + j, BRASS[1])
    x, y, w, h = SHELL_WALL["front"]  # inside the mouth
    for j in range(h):
        for k in range(w):
            put(img, x + k, y + j, (30, 14, 62) if 0 < k < w - 1 and j else W_DEEP)
    x, y, w, _ = SHELL_UPPER["bottom"]
    for j in range(4):
        for k in range(w):
            put(img, x + k, y + j, (30, 14, 62))
    return img


def main():
    ITEM.mkdir(parents=True, exist_ok=True)
    for name, img in {**tools(), **armour_icons()}.items():
        if not hand_finished.kept(ITEM / f"{name}.png"):  # the author's own drawings stand for some
            img.save(ITEM / f"{name}.png")
    for folder, sheet in (("humanoid", picked.worn_outer), ("humanoid_baby", picked.worn_baby), ("humanoid_leggings", picked.worn_leggings),
                          ("horse_body", worn_horse), ("nautilus_body", worn_nautilus)):
        out = EQUIP / folder
        out.mkdir(parents=True, exist_ok=True)
        sheet().save(out / "velarium.png")
    palettes()
    print("wrote velarium gear textures")


if __name__ == "__main__":
    main()

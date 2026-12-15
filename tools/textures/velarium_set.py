"""The Velarium set as the user picked it on 2026-12-14 (DECISIONS): the sword, the axe, the spear (in the slot and in the hand), the
helmet, the chestplate, the leggings and the boots, and the armour as worn, by a grown one and a baby. gen_velarium_gear.py writes them.

They go with the user's own Velarium Pickaxe. Tools are laid out upright in a frame of their own - u up the handle, v across it, facing
the light at -v - out of flat facets, then turned 45 degrees onto the slot and ringed, as vanilla's are built. Armour is placed by
hand, row by row.
"""
import math

from PIL import Image

RING, RING_LIT = (26, 14, 46), (44, 26, 80)
M = [None, (38, 20, 76), (60, 34, 112), (86, 54, 152), (118, 84, 192), (152, 122, 222), (184, 160, 242), (222, 208, 255), (246, 240, 255)]
T = {"t": (40, 120, 116), "u": (84, 206, 170), "v": (184, 255, 228)}
WOOD = [(40, 30, 11), (73, 54, 21), (104, 78, 30), (137, 103, 39)]
WRAP = [(20, 38, 44), (30, 62, 70), (48, 92, 98)]
GRIP = [(30, 22, 18), (58, 42, 34), (84, 62, 48)]
BRASS = [(82, 54, 20), (146, 104, 42), (206, 160, 70), (246, 214, 130)]


def rgba(c):
    return tuple(c) + (255,)


class Icon:
    def __init__(self, size=16):
        self.n = size
        self.px = {}

    def facet(self, poly, tone, frame=None):
        """Every pixel whose centre is in `poly` (points (u, v) in the tool's frame, or (x, y) with frame None)."""
        pts = [frame(p) for p in poly] if frame else poly
        for y in range(self.n):
            for x in range(self.n):
                if inside(x + 0.5, y + 0.5, pts):
                    self.px[x, y] = tone

    def ring(self, tone=RING, lit=None):
        """The dark line round what is drawn so far, outside it; `lit` where only its lower right is drawn (the light's side)."""
        add = {}
        for (x, y) in self.px:
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                p = x + dx, y + dy
                if p not in self.px and 0 <= p[0] < self.n and 0 <= p[1] < self.n:
                    if lit and (dx, dy) in ((-1, 0), (0, -1)):
                        add.setdefault(p, lit)
                    else:
                        add[p] = tone
        self.px.update(add)

    def image(self):
        im = Image.new("RGBA", (self.n, self.n), (0, 0, 0, 0))
        for (x, y), c in self.px.items():
            if 0 <= x < self.n and 0 <= y < self.n:
                im.putpixel((x, y), rgba(c))
        return im


def inside(x, y, pts):
    hit = False
    j = len(pts) - 1
    for i in range(len(pts)):
        (xi, yi), (xj, yj) = pts[i], pts[j]
        if (yi > y) != (yj > y) and x < (xj - xi) * (y - yi) / (yj - yi) + xi:
            hit = not hit
        j = i
    return hit


def slant(ox, oy):
    """The tool's frame on the slot: its foot at (ox, oy), u to the upper right, v to the lower right."""
    r = math.sqrt(0.5)
    return lambda p: (ox + (p[0] + p[1]) * r, oy + (p[1] - p[0]) * r)


def handle(icon, n, top=None, wraps=((3, 4), (8, 9)), grip=2):
    """The handle of the user's pickaxe: a stair of pixels from the lower left, a lit one and its dark side, wound in two places."""
    for i in range(n):
        x, y = 1 + i, 14 - i
        band = next((True for a, b in wraps if a <= i <= b), False)
        if i < grip:
            lit, dark = GRIP[1 + (i % 2)], GRIP[0]
        elif band:
            lit, dark = WRAP[2 if i % 2 else 1], WRAP[0]
        else:
            lit, dark = WOOD[2 + (i % 2)] if i % 2 else WOOD[2], WOOD[0]
        icon.px.setdefault((x, y), lit)
        for p in ((x + 1, y), (x, y + 1)):
            icon.px.setdefault(p, dark)
        icon.px.setdefault((x - 1, y), WOOD[0] if not band else WRAP[0])


def letters(rows):
    icon = Icon()
    key = {str(i): M[i] for i in range(1, 9)} | {"0": RING, "q": RING_LIT} | T | {"w": BRASS[0], "x": BRASS[1], "y": BRASS[2], "z": BRASS[3],
           "e": GRIP[0], "f": GRIP[1], "g": GRIP[2]}
    assert len(rows) == 16, len(rows)
    for y, row in enumerate(rows):
        assert len(row) == 16, (y, row, len(row))
        for x, c in enumerate(row):
            if c != ".":
                icon.px[x, y] = key[c]
    return icon


# ---------------------------------------------------------------- tools

def sword():
    i = Icon()
    f = slant(0.3, 15.7)
    # the blade: a pale bevel on the light's side, the flat, a dark bevel; its tip cut to a point
    i.facet([(7, -1.45), (18.4, -1.45), (20.4, 0.0), (18.4, 1.45), (7, 1.45)], M[4], f)
    i.facet([(7, -1.45), (18.4, -1.45), (20.4, 0.0), (7, -0.35)], M[7], f)
    i.facet([(7, 0.45), (19.4, 0.45), (18.4, 1.45), (7, 1.45)], M[2], f)
    for p in ((6, 8), (7, 7), (8, 6)):
        if p in i.px:
            i.px[p] = M[6]
    i.ring()
    g = Icon()
    g.facet([(6.0, -3.6), (7.45, -3.6), (7.45, 3.6), (6.0, 3.6)], BRASS[2], f)
    g.facet([(6.0, 0.7), (7.45, 0.7), (7.45, 3.6), (6.0, 3.6)], BRASS[1], f)
    g.facet([(6.7, -3.6), (7.45, -3.6), (7.45, -1.2), (6.7, -1.2)], BRASS[3], f)
    g.ring(BRASS[0])
    i.px.update(g.px)
    h = Icon()
    for k in range(1, 5):
        x, y = k, 15 - k
        h.px[x, y] = GRIP[2] if k % 2 else GRIP[1]
        for p in ((x + 1, y), (x, y + 1), (x - 1, y), (x, y - 1)):
            h.px.setdefault(p, GRIP[0])
    for p, c in h.px.items():
        if p not in i.px:
            i.px[p] = c
    for p, c in {(1, 14): BRASS[3], (0, 14): BRASS[1], (1, 15): BRASS[0], (0, 15): BRASS[0], (1, 13): BRASS[1], (2, 14): BRASS[0]}.items():
        i.px[p] = c
    i.px[5, 10] = T["u"]
    return i.image()


def axe():
    i = Icon()
    f = slant(1.0, 15.0)
    e = 15.2
    # one bit: narrow at the eye, flaring to a curved edge on the light's side; a short poll behind the handle
    i.facet([(e - 3.4, 0.8), (e - 0.2, 0.8), (e + 0.4, -1.6), (e + 2.0, -3.6), (e + 0.4, -5.0), (e - 1.8, -5.5), (e - 4.0, -5.2), (e - 5.8, -4.0), (e - 4.0, -1.8)], M[4], f)
    i.facet([(e - 0.2, 0.8), (e + 0.4, -1.6), (e + 2.0, -3.6), (e + 0.8, -4.2), (e - 1.0, -1.6), (e - 1.4, 0.8)], M[6], f)
    i.facet([(e - 3.4, 0.8), (e - 2.6, 0.8), (e - 2.9, -1.9), (e - 4.6, -4.0), (e - 5.8, -4.0), (e - 4.0, -1.8)], M[3], f)
    i.facet([(e + 2.0, -3.6), (e + 0.4, -5.0), (e - 1.8, -5.5), (e - 4.0, -5.2), (e - 5.8, -4.0), (e - 4.2, -4.3), (e - 1.8, -4.5), (e + 0.6, -3.5)], M[7], f)
    i.facet([(e - 3.2, 0.8), (e - 0.3, 0.8), (e - 0.6, 2.3), (e - 2.9, 2.3)], M[2], f)
    i.ring()
    handle(i, 11)
    i.px[10, 4] = T["u"]
    return i.image()


def spear():
    i = Icon()
    f = slant(0.4, 15.6)
    i.facet([(12.4, -1.0), (14.0, -3.0), (17.4, -1.7), (20.9, 0.0), (17.4, 1.7), (14.0, 3.0), (12.4, 1.0)], M[4], f)
    i.facet([(12.4, -1.0), (14.0, -3.0), (17.4, -1.7), (20.9, 0.0), (13.6, -0.35), (12.4, -0.2)], M[7], f)
    i.facet([(12.4, 1.0), (14.0, 3.0), (17.4, 1.7), (20.9, 0.0), (14.0, 0.9)], M[2], f)
    i.ring()
    handle(i, 11, wraps=((3, 4), (8, 9)))
    i.px[10, 5] = T["u"]
    return i.image()


def spear_in_hand():
    """The spear as it is held: twice the size, its point to the upper left, as vanilla's spear model takes it. The same head and stone;
    the shaft the same stair all the way down, wound where the hands go."""
    i = Icon(32)
    f = slant(0.4, 31.6)
    i.facet([(33.4, -1.0), (35.2, -2.75), (39.4, -1.6), (43.4, 0.0), (39.4, 1.6), (35.2, 2.75), (33.4, 1.0)], M[4], f)
    i.facet([(33.4, -1.0), (35.2, -2.75), (39.4, -1.6), (43.4, 0.0), (35.0, -0.4), (33.4, -0.2)], M[6], f)
    i.facet([(34.6, -2.2), (35.2, -2.75), (39.4, -1.6), (43.4, 0.0), (38.8, -0.9)], M[7], f)
    i.facet([(33.4, 1.0), (35.2, 2.75), (39.4, 1.6), (43.4, 0.0), (35.6, 0.8)], M[2], f)
    i.ring()
    for n in range(25):
        x, y = 1 + n, 30 - n
        lit, dark = (GRIP[1 + n % 2], GRIP[0]) if n < 2 else (WRAP[1 + n % 2], WRAP[0]) if 10 <= n <= 16 or n == 23 else (WOOD[2 + n % 2], WOOD[0])
        i.px.setdefault((x, y), lit)
        for p in ((x + 1, y), (x, y + 1), (x - 1, y), (x, y - 1)):
            i.px.setdefault(p, dark)
    i.px[24, 7] = T["u"]
    i.px[25, 7] = T["v"]
    return i.image().transpose(Image.Transpose.FLIP_LEFT_RIGHT)


# ---------------------------------------------------------------- armour, in the slot

HELMET = [
    "................",
    "................",
    "................",
    ".....000000.....",
    "....07655440....",
    "...0765554430...",
    "...0655544330...",
    "..065544433320..",
    "..0yzzuvyyxxw0..",
    "..065000000320..",
    "..065011110320..",
    "..054011110220..",
    "..0430....0210..",
    "...00......00...",
    "................",
    "................"]

CHEST = [
    "................",
    "................",
    ".0000......0000.",
    "0765400..0044330",
    "07655yz00yx43320",
    "065545yzvx433220",
    "0554165544312210",
    "0430065544300210",
    ".000765544330 00"[:13].replace(" ", "0") + "00.",
    "...0765544320...",
    "...0655443320...",
    "...0yzzyyxxw0...",
    "...0544333220...",
    "....04433220....",
    ".....000000.....",
    "................"]

LEGS = [
    "................",
    "...0000000000...",
    "...0yzzuvyxw0...",
    "...0765544330...",
    "...0655443320...",
    "...0655003320...",
    "...0654003320...",
    "...0654003320...",
    "...0yz0..0yx0...",
    "...0650..0430...",
    "...0550..0330...",
    "...0550..0330...",
    "...0540..0320...",
    "...0430..0220...",
    "...0000..0000...",
    "................"]

BOOTS = [
    "................",
    "................",
    "................",
    "................",
    "...0000..0000...",
    "...0yz0..0yx0...",
    "...0650..0430...",
    "...0650..0430...",
    "...0550..0330...",
    "..06550..03330..",
    ".076540..043330.",
    "0765430..0433220",
    "0654330..0332210",
    "0000000..0000000",
    "................",
    "................"]


# ---------------------------------------------------------------- armour, worn

KEY = {str(i): M[i] for i in range(1, 9)} | T | {"w": BRASS[0], "x": BRASS[1], "y": BRASS[2], "z": BRASS[3]}


def put(im, x, y, rows):
    for j, r in enumerate(rows):
        for i, c in enumerate(r):
            if c != ".":
                im.putpixel((x + i, y + j), rgba(KEY[c]))


def mirror(rows):
    return [r[::-1] for r in rows]


def worn_outer():
    """The helmet, the chestplate and the boots on a grown one (64x32)."""
    im = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    # helmet: a round crown, a brass band with the stone over the brow, cheek guards and a guard on the neck
    put(im, 8, 0, ["34455443", "45566554", "55677654", "56677655", "56677655", "55666554", "45566554", "44555544"])
    put(im, 16, 0, ["22222222"] * 8)
    side = ["45556665", "44555554", "xxyyyyyz", "34444554", "33444443", "33333443", "2222.332", "......22"]
    put(im, 0, 8, side)
    put(im, 8, 8, ["66777655", "56666544", "zyyuvyyx", "55555443", "54222243", "44....32", "33....22", "3......2"])
    put(im, 16, 8, mirror(["44455555", "44444554", "wxxyyyyy", "33334444", "33333443", "22333333", "2222.222", "......12"]))
    put(im, 24, 8, ["55566555", "44555544", "xxyyyyxx", "34444443", "33444433", "23333332", "22222222", ".222222."])
    # chestplate: a breastplate with a brass collar that holds the stone, a brass belt
    put(im, 20, 20, ["76x..x54", "765xx544", "6665u443", "66554444", "65554443", "55544433", "33322222", "55444332", "45544332", "yzzyyxxw", "44433322", ".332222."])
    put(im, 32, 20, ["65544554", "66555544", "65544544", "55554443", "55444443", "54444433", "33322222", "44443332", "44433332", "xyyyyxxw", "33333222", ".222222."])
    flank = ["4554", "4444", "4443", "4433", "4433", "3433", "2222", "3433", "3333", "xxyx", "2322", ".22."]
    put(im, 16, 20, flank)
    put(im, 28, 20, mirror(flank))
    put(im, 20, 16, ["44555544"] * 2 + ["55....44"] * 2)
    # sleeves: a round shoulder with a brass rim
    put(im, 44, 16, ["5665", "6776", "6776", "5665"])
    put(im, 40, 20, ["6776", "5665", "5554", "4443", "xyyx", "2222"])
    put(im, 44, 20, ["7665", "6655", "5544", "4433", "zyyx", "2222"])
    put(im, 48, 20, ["4444", "4443", "3333", "3332", "xxxw", "2222"])
    put(im, 52, 20, ["5655", "5554", "4444", "4433", "xyxx", "2222"])
    # boots: a brass cuff over a plain shaft, a dark sole
    put(im, 0, 20, ["...."] * 6 + ["yyyx", "5554", "5444", "4443", "4433", "2222"])
    put(im, 4, 20, ["...."] * 6 + ["zyyx", "6654", "5543", "6554", "5443", "2222"])
    put(im, 8, 20, ["...."] * 6 + ["xxxw", "4433", "4333", "4333", "3332", "2222"])
    put(im, 12, 20, ["...."] * 6 + ["xyyx", "4554", "4443", "4443", "3332", "2222"])
    put(im, 8, 16, ["2222"] * 4)
    return im


def worn_leggings():
    """The leggings on a grown one: the belt with its stone, and the legs down to where the boots begin (64x32)."""
    im = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    put(im, 4, 16, ["5554"] * 4)
    put(im, 0, 20, ["5554", "5554", "5444", "4444", "4443", "4443", "5443", "4443", "4433", "3332", "3322", "2222"])
    put(im, 4, 20, ["6654", "6554", "6554", "5544", "5443", "5433", "6554", "5544", "5443", "4433", "3332", "2222"])
    put(im, 8, 20, ["4443", "4433", "4333", "3333", "3332", "3322", "4333", "3333", "3332", "3322", "2222", "2222"])
    put(im, 12, 20, ["5554", "5544", "4444", "4443", "4433", "4333", "4443", "4433", "3333", "3332", "2222", "2222"])
    put(im, 20, 27, ["zyyuvyyx", "65554444", "55544433", "44444333", "33333222"])
    put(im, 32, 27, ["xyyyyyxx", "54444443", "44444433", "44333333", "33322222"])
    put(im, 16, 27, ["xyyx", "4443", "4433", "3333", "2222"])
    put(im, 28, 27, ["xyyx", "4443", "4333", "3332", "2222"])
    return im


def worn_baby():
    """The same armour on a baby (a zombie's, a piglin's), to the smaller model's cubes (HumanoidModel.createBabyArmorMesh; 64x64): the
    helmet's is nine wide, the faces of the rest four or five pixels tall, every piece on one sheet."""
    im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    # helmet
    put(im, 8, 0, ["344555443", "455666554", "556777654", "566777655", "566777655", "556666554", "455666554", "445555544"])
    put(im, 17, 0, ["222222222"] * 8)
    put(im, 0, 8, ["45556665", "44555554", "xxyyyyyz", "34444554", "33444443", "33333443", "2222.332", "......22"])
    put(im, 8, 8, ["667777655", "566666544", "zyyuvuyyx", "555555443", "542222243", "44.....32", "33.....22", "3.......2"])
    put(im, 17, 8, mirror(["44455555", "44444554", "wxxyyyyy", "33334444", "33333443", "22333333", "2222.222", "......12"]))
    put(im, 25, 8, ["555666555", "444555544", "xxyyyyyxx", "344444443", "334444433", "233333332", "222222222", ".2222222."])
    # chestplate: the body with the collar's stone and the belt, and the sleeves
    put(im, 3, 17, ["455554", "455554", "5....4"])
    put(im, 3, 20, ["7xuvx4", "665544", "655443", "yzzyyx", "433322"])
    put(im, 0, 20, ["455", "444", "443", "xxy", "222"])
    put(im, 9, 20, ["554", "444", "344", "yxx", "222"])
    put(im, 12, 20, ["655554", "555443", "544433", "xyyyxw", "332222"])
    for v in (17, 25):
        put(im, 33, v, ["56", "67", "56"])
        put(im, 30, v + 3, ["676", "555", "443", "xyy", "222"])
        put(im, 33, v + 3, ["76", "65", "43", "zy", "22"])
        put(im, 35, v + 3, ["544", "443", "333", "xxw", "222"])
        put(im, 38, v + 3, ["55", "44", "43", "xy", "22"])
    # leggings: the belt round the waist (5.9 x 2 x 2.9: its faces fall between pixels, so the whole patch is painted), the legs
    put(im, 0, 36, ["444444444444444444"] * 3 + ["xyxyyuvyxxyxxyyyyx", "444655443433444433"])
    for v in (17, 24):
        put(im, 21, v, ["554"] * 3)
        put(im, 18, v + 3, ["554", "444", "443", "332"])
        put(im, 21, v + 3, ["654", "543", "654", "332"])
        put(im, 24, v + 3, ["443", "333", "433", "222"])
        put(im, 27, v + 3, ["554", "443", "433", "222"])
    # boots: a foot, one pixel tall, its sole dark
    for v in (25, 29):
        put(im, 3, v, ["554", "665", "776"])
        put(im, 6, v, ["222"] * 3)
        put(im, 0, v + 3, ["yxx654xxw443"])
    return im

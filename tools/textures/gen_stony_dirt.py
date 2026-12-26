"""Stony Dirt: ground halfway between dirt and cobblestone - stones packed close, with earth between them. Original
pixel art (not vanilla's dirt or cobblestone). Deterministic.

Of three drafts - a few small stones in dirt, half and half, stones packed close with earth between - the user took the
last (2026-10-04). Redrawn 2026-10-06 so it sits beside vanilla's dirt and cobblestone without a seam (the user:
"となりに丸石や土のブロックを置いても上手く馴染むように"), and again 2026-12-24, placed pixel by pixel, from the page of
before and after of the building blocks.

- block/stony_dirt.png: half earth, half stones: a few large, a few of middle size, some small, no chips, each lit at its
  upper left with its foot in shade. The earth is in dirt's four browns, the stones about as grey as cobblestone's: only
  the colours are measured off vanilla's textures; the drawing is ours. The block is turned at random, so no stone is cut
  by an edge: each lies whole, many right up to one, on all four sides alike, and any side meets any other.
- models/block/stony_dirt.json (cube_all), blockstates/stony_dirt.json (turned about y at random, as vanilla's dirt
  is, so the stones do not line up block to block), items/stony_dirt.json

Run from the repo root:  python tools/textures/gen_stony_dirt.py
"""
import json
from pathlib import Path

import itemkit

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/nookworks"

# vanilla dirt's browns, darkest first (the colours only, measured off its texture), and the stones' greys.
GROUND = itemkit.tones("a 593d29 b 79553a c 966c4a d b9855c 2 747373 3 888788 4 a0a0a0 5 b4b4b4")

STONY = [
    "bc5444bcbbabcbdb",
    "b544433abcb443cb",
    "c444332abb444432",
    "bb3322abcb443332",
    "abaaaabdbb33322a",
    "43bcbb44bab22aab",
    "4332bb4332aaabbc",
    "322abc322abcb44b",
    "baabb44aabbb4443",
    "bbab544443abb332",
    "cbdb5444332bb22a",
    "bbca4443332bbaab",
    "dbba333322bb44bb",
    "bb44b222aabb4332",
    "b4433aaabcbb322a",
    "c3322abcbdcbaaab",
]


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes((json.dumps(data, indent=2) + "\n").encode("utf-8"))


def main():
    itemkit.paint(itemkit.check(STONY), GROUND).save(ASSETS / "textures/block/stony_dirt.png")
    write_json(ASSETS / "models/block/stony_dirt.json", {"parent": "minecraft:block/cube_all", "textures": {"all": "nookworks:block/stony_dirt"}})
    turns = [{"model": "nookworks:block/stony_dirt", **({"y": y} if y else {})} for y in (0, 90, 180, 270)]
    write_json(ASSETS / "blockstates/stony_dirt.json", {"variants": {"": turns}})
    write_json(ASSETS / "items/stony_dirt.json", {"model": {"type": "minecraft:model", "model": "nookworks:block/stony_dirt"}})
    print("wrote stony dirt")


if __name__ == "__main__":
    main()

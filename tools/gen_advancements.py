"""The Nookworks advancement tab: every advancement's JSON, from one table. Deterministic.

One tab off nookworks:root, a branch for each part of the mod, in vanilla's tone: a short title and one line saying
what to do (the titles and lines are in the lang files, under advancements.nookworks.<id>.title / .description).

Most are "have this item" (minecraft:inventory_changed). When any of several items will do, they go in ONE item
predicate's list: several predicates in a criterion all have to be met at once, which is how "make something out of
Velarium" came to ask for all ten pieces together.

Run from the repo root:  python tools/gen_advancements.py
"""
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import part_graph  # noqa: E402

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "src/main/resources/data/nookworks/advancement"


def has(*items):
    """Have any one of these items."""
    return {"trigger": "minecraft:inventory_changed",
            "conditions": {"items": [{"items": [f"nookworks:{i}" if ":" not in i else i for i in items]}]}}


# 26.3's form: a criterion's location, entity or player is one loot condition (several would be joined by
# minecraft:all_of), each keyed by "type"; block_state_property is match_block.
def placed(block):
    return {"trigger": "minecraft:placed_block", "conditions": {"location":
        {"type": "minecraft:match_block", "blocks": f"nookworks:{block}"}}}


def placed_any(tag):
    """Place a block of this block tag: the tag can hold other mods' blocks too, as farmersdelight:rice."""
    return {"trigger": "minecraft:placed_block", "conditions": {"location":
        {"type": "minecraft:location_check", "predicate": {"block": {"blocks": f"#nookworks:{tag}"}}}}}


def used_on_entity(item):
    return {"trigger": "minecraft:player_interacted_with_entity", "conditions": {"item": {"items": f"nookworks:{item}"}}}


def shorn(item):
    """Shear a sheep with this item: the click counts only when the sheep comes away shorn (a villager traded with
    while holding them is no shearing)."""
    return {"trigger": "minecraft:player_interacted_with_entity", "conditions": {
        "item": {"items": f"nookworks:{item}"},
        "entity": {"type": "minecraft:entity_properties", "entity": "this",
                   "predicate": {"minecraft:type_specific/sheep": {"sheared": True}}}}}


def by_the_mod():
    """Awarded by the mod's own code, when no vanilla trigger tells the deed from a mere click (a mob bottled, not a
    boat boarded with the bottle in hand; a field sprinkled with wood vinegar, not a Distiller loaded with it)."""
    return {"trigger": "minecraft:impossible"}


def riding(entity):
    return {"trigger": "minecraft:started_riding", "conditions": {"player":
        {"type": "minecraft:entity_properties", "entity": "this",
         "predicate": {"minecraft:vehicle": {"minecraft:entity_type": f"nookworks:{entity}"}}}}}


HAMMERS = ("stone_hammer", "copper_hammer", "iron_hammer", "golden_hammer", "diamond_hammer", "netherite_hammer", "velarium_hammer")
VELARIUM = ("velarium_sword", "velarium_pickaxe", "velarium_axe", "velarium_shovel", "velarium_hoe", "velarium_hammer",
            "velarium_helmet", "velarium_chestplate", "velarium_leggings", "velarium_boots")
CHAIRS = [f"{w}_chair" for w in ("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "pale_oak", "poplar",
                                 "crimson", "warped", "bamboo", "dawnwood")]

VELARIUM_ARMOR = ("velarium_helmet", "velarium_chestplate", "velarium_leggings", "velarium_boots")


def wearing(slot, items):
    """Wear one of these in this slot: 26.3's equipment predicate, as vanilla's Light as a Rabbit writes it. The
    inventory changes as a piece is put on, which sets the trigger off."""
    return {"trigger": "minecraft:inventory_changed", "conditions": {"player": {
        "type": "minecraft:entity_properties", "entity": "this",
        "predicate": {"minecraft:equipment": {slot: {"items": [f"nookworks:{i}" for i in items]}}}}}}


def ate(tag):
    return {"trigger": "minecraft:consume_item", "conditions": {"item": {"items": f"#nookworks:{tag}"}}}


# id: (parent, icon, frame, criteria)
#
# Rebuilt from zero on 2026-11-28/29 (DECISIONS, "Advancements and the quest book, rebuilt from zero"): a moment worth
# remembering at vanilla's temperature, one to three a part - something done, tasted, found or reached, never a thing
# made (making is the pack's quest book's to guide). Light: nothing asks for a collection, as a player of Nookworks
# alone uses only the parts they want. What no vanilla trigger tells is the mod's to award (feature/ModAdvancements).
# Each still hangs from what it really takes. Ids are the old ones where the moment is the same.
TREE = {
    # home
    "seat": ("root", "oak_chair", "task", {"seat": riding("seat")}),
    "rope": ("root", "thin_rope", "task", {"hung": by_the_mod()}),  # a thing hung on a span between two posts
    "dried_fish": ("rope", "dried_fish", "task", {"fish": has("dried_fish")}),
    "poster": ("root", "poster", "task", {"hung": by_the_mod()}),  # a Poster put up on a wall
    # soil and wood
    "rare_seed": ("root", "rare_seed", "task", {"seed": has("rare_seed")}),
    "dawnwood": ("rare_seed", "dawnwood_log", "task", {"log": has("dawnwood_log")}),
    # the kitchen
    "meal": ("root", "tonkatsu", "task", {"ate": ate("home_cooking")}),
    # hidden until had: raw meat or fish that disagreed (feature/FoodPoisoning, as the symptoms start)
    "food_poisoning": ("root", "minecraft:rotten_flesh", "task", {"sick": by_the_mod()}),
    # tools
    "hammer": ("root", "iron_hammer", "task", {"swing": by_the_mod()}),  # two or more blocks out of one swing
    "lode_pearl": ("root", "lode_pearl", "task", {"home": by_the_mod()}),  # a Lode Pearl's landing at its lodestone
    # the workshop
    "oil_press": ("root", "vegetable_oil_bottle", "task",
                  # at the first oil pressed, to whoever turned it (OilPressBlockEntity); or oil in hand, as it was until 1.13
                  {"oil": has("vegetable_oil_bottle", "vegetable_oil_bucket"), "pressed": by_the_mod()}),
    "motor": ("oil_press", "drive_wheel", "task", {"belt": by_the_mod()}),  # a belted hand machine turned, to the Motor's owner
    "generator": ("root", "machine_chassis", "goal", {"job": by_the_mod()}),  # a powered machine's first job done, to its owner
    "experience": ("generator", "experience_bucket", "task", {"bucket": has("experience_bucket")}),
    # mercury and Velarium, the longest road
    "cinnabar": ("generator", "minecraft:cinnabar", "task", {"cinnabar": has("minecraft:cinnabar")}),
    "mercury": ("cinnabar", "mercury_bucket", "task", {"mercury": has("mercury_bucket")}),
    "velarium_nugget": ("mercury", "velarium_nugget", "goal", {"nugget": has("velarium_nugget")}),
    "tempered": ("velarium_nugget", "tempered_velarium_ingot", "task", {"tempered": has("tempered_velarium_ingot")}),
    "velarium_gear": ("tempered", "velarium_chestplate", "goal",
                      {slot: wearing(slot, VELARIUM_ARMOR) for slot in ("head", "chest", "legs", "feet")}),
    # the If, and mobs
    "if_world": ("mercury", "if_mirror", "goal", {"if": {"trigger": "minecraft:changed_dimension", "conditions": {"to": "nookworks:if"}}}),
    "mob_bottle": ("root", "mob_bottle", "task", {"bottled": by_the_mod()}),  # MobBottleItem.tryCapture
}

# What an advancement asks for that is no item in hand stands for this item of ours: a deed done with it, a block of no
# item, a place reached through it. Every other advancement stands for the items its criteria name. An empty list:
# nothing of ours, so no part takes it away.
STANDS_FOR = {
    "seat": CHAIRS,
    "rope": ["thin_rope", "thin_chain", "rope"],
    "poster": ["poster"],
    "meal": ["iron_pot", "frying_pan"],
    "food_poisoning": [],
    "hammer": list(HAMMERS),
    "lode_pearl": ["lode_pearl"],
    "oil_press": ["vegetable_oil_bottle", "vegetable_oil_bucket"],
    "motor": ["motor"],  # the Drive Wheel is in no part: the Motor alone says whether a belt can turn anything
    # a powered machine's first job, on any mod's power: what every powered machine is built on, not our generators
    # (r27: Generators off, for a pack powered by another mod, took First Spark and the seven under it); shown with a
    # chassis too, as an icon of a part switched off would be an item gone
    "generator": ["machine_chassis"],
    "velarium_gear": list(VELARIUM_ARMOR),
    "mob_bottle": ["mob_bottle"],
    "if_world": ["if_mirror"],
}


def criterion_items(name, criteria):
    """The items of ours an advancement stands for (any one of them will do)."""
    if name in STANDS_FOR:
        return [f"nookworks:{i}" for i in STANDS_FOR[name]]
    found = []
    for criterion in criteria.values():
        conditions = criterion.get("conditions", {})
        if criterion["trigger"] == "minecraft:inventory_changed":
            for predicate in conditions["items"]:
                items = predicate["items"]
                for i in items if isinstance(items, list) else [items]:
                    if i.startswith("#"):
                        found += [m for m in part_graph.tag_members(i) or [] if m.startswith("nookworks:")]
                    else:
                        found.append(i)
        elif criterion["trigger"] == "minecraft:placed_block" and conditions["location"]["type"] == "minecraft:match_block":
            found.append(conditions["location"]["blocks"])
        elif criterion["trigger"] == "minecraft:player_interacted_with_entity":
            found.append(conditions["item"]["items"])
        else:
            raise ValueError(f"{name}: say in STANDS_FOR which item of ours its criterion {criterion['trigger']} stands for")
    return found


def conditions_of(name, can_go):
    """An advancement's conditions: its parents', then its own - one of the items it stands for can be had - when all of
    them can go (a part switched off takes the advancement, and every one under it, as nothing it stands for is had)."""
    if name not in TREE:
        return []  # the root, kept by hand: always there
    parent, _, _, criteria = TREE[name]
    found = conditions_of(parent, can_go)
    items = [i for i in criterion_items(name, criteria) if i.startswith("nookworks:")]
    if items and all(i in can_go for i in items):
        own = {"type": "nookworks:available", "items": sorted(set(items)), "any": True}
        if own not in found:
            found.append(own)
    if name == "food_poisoning":
        found.append({"type": "nookworks:anything"})  # it stands for no item, and goes with the tab, everything off
    return found


# Shown in the tab only once had: a joke found by doing it. ("Too Hot to Handle" went to nookTechnology, 2026-11-29.)
# And In One Swing: with "3x3 Mining" off, or stood down for another hammer mod, nothing earns it, and neither
# can be seen when the advancements load (the user, 2026-12-04, r27).
HIDDEN = {"food_poisoning", "hammer"}

# The pack's quest advancements, nookworks:quest/<name> (DECISIONS, "What the quest book counts"): no display, so
# nothing in the tab, no toast, no chat line - what the quest book asks that only the mod can tell, awarded by its code
# (feature/ModAdvancements.quest, criterion "done"; Nook Quests resets quest/ ones). Each name: the groups of items of
# ours it stands for, every group needed and any item of a group enough - a part switched off takes the quest's
# advancement with it, as the tab's.
QUEST = {
    "load_lifted": [["rope"]],  # a tied load hoisted a block or more on its rope (RopeBlock)
    "lit_line": [["thin_rope", "thin_chain", "rope"]],  # four lights or more lit at once by a post's signal (RopeSignals)
    "dice_by_redstone": [["dice"]],  # a die rolled by a redstone signal comes to rest (DiceBlock)
    "two_dishes": [["iron_pot", "frying_pan"]],  # two different dishes done in one pot, taken out (IronPotBlock)
    "tap_kitchen": [["kitchen_tap"], ["electric_stove"], ["iron_pot", "frying_pan"]],  # a dish of tap water done on a stove
    "tank_filled": [["copper_tank"], ["copper_pipe"]],  # a Copper Tank filled to the brim through a pipe
    "replanted": [],  # saplings set again by Rootbound after a felling (feature/Rootbound)
    "moved_machine": [["wrench"]],  # a machine taken up by the Wrench with its contents, set down again
    "printed_photo": [["printing_press"], ["camera"]],  # a photo printed at the Printing Press, for who pressed print
    "bottled_enchanting": [["liquid_experience_bottle"]],  # a Liquid Experience Bottle made a Bottle o' Enchanting
    "full_table": [["plate"]],  # sat down at a table whose plates hold four different dishes (furniture/FullTable)
    "rescued_trader": [["mob_bottle"], ["trading_counter"], ["if_mirror"]],  # a villager from the If set to work at a counter
}
QUEST_OUT = OUT / "quest"


def quest_advancement(groups, can_go):
    data = {"criteria": {"done": by_the_mod()}, "requirements": [["done"]], "sends_telemetry_event": False}
    conditions = []
    for group in groups:
        items = sorted(f"nookworks:{i}" for i in group)
        if all(i in can_go for i in items):
            conditions.append({"type": "nookworks:available", "items": items, "any": True})
    return {"neoforge:conditions": conditions, **data} if conditions else data


def advancement(parent, icon, frame, criteria):
    display = {"icon": {"id": icon if ":" in icon else f"nookworks:{icon}"}}
    return {"criteria": criteria, "display": display, "requirements": [list(criteria)], "sends_telemetry_event": False,
            "parent": f"nookworks:{parent}", "_frame": frame}


def main():
    can_go = set(part_graph.can_go({"sources": part_graph.sources()}))
    written = 0
    for name, (parent, icon, frame, criteria) in TREE.items():
        data = advancement(parent, icon, frame, criteria)
        data.pop("_frame")
        conditions = conditions_of(name, can_go)
        if conditions:
            data = {"neoforge:conditions": conditions, **data}
        display = data["display"]
        display["title"] = {"translate": f"advancements.nookworks.{name}.title"}
        display["description"] = {"translate": f"advancements.nookworks.{name}.description"}
        if frame != "task":
            display["frame"] = frame
        if name in HIDDEN:
            display["hidden"] = True
        (OUT / f"{name}.json").write_bytes((json.dumps(data, indent=2) + "\n").encode("utf-8"))
        written += 1
    # the ones the table no longer has go: their files would load as advancements still
    gone = [f for f in OUT.glob("*.json") if f.stem != "root" and f.stem not in TREE]
    QUEST_OUT.mkdir(exist_ok=True)
    for name, groups in QUEST.items():
        (QUEST_OUT / f"{name}.json").write_bytes((json.dumps(quest_advancement(groups, can_go), indent=2) + "\n").encode("utf-8"))
    gone += [f for f in QUEST_OUT.glob("*.json") if f.stem not in QUEST]
    for f in gone:
        f.unlink()
    print(f"wrote {written} advancements (root is kept by hand) and {len(QUEST)} quest ones, removed {len(gone)}")


if __name__ == "__main__":
    main()

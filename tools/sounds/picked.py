"""The sounds the user picked by ear on 2026-12-26: made with OpenAI's sound model (through Codex) from a written list, one
prompt a take, in three rounds, and heard one by one on a page beside what played there until then (DECISIONS.md, docs/decisions/sounds.md,
"Every sound heard and picked").

From the repo root (numpy, scipy, and ffmpeg on the PATH):
    python tools/sounds/picked.py RECORDINGS [name-part ...]
RECORDINGS is the folder the takes were delivered into (out/, out2/, out3/ - a round each - with NW/<name>_<take>.wav in
it); it is not in the repo. For every sound below (or only those whose event name holds one of the name parts) it writes
assets/nookworks/sounds/<file>_<n>.ogg, takes away the files the event played before, and sets the event's entry in
sounds.json. gen_sounds.py leaves these events alone.

What was heard is kept as it was heard: a take is only turned up or down (its highest peaks held by the kit's soft knee,
4 dB of them at most), a drone recorded to go round and played now and then is faded in and out, and each is set, by the
volume in sounds.json, to be heard as loud as the sound it took the place of (measured by sfx.loudness, vanilla's by its files and
its own volumes) - except where that one was next to nothing, or far louder than the rest, and where the user said so (the
Motor: "ちょっと音量低めに").
"""
import json
import sys
from collections import namedtuple
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
import sfx  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/nookworks"
MODID = "nookworks"

# round: the folder the takes lie in; takes: their numbers there; loud: how loud it is heard, in dB (sfx.loudness), when the
# code plays it at volume 1; code: the loudest the code does play it, where that is under 1 (the volume here can go over
# 1 by as much); pitch: set against the pitch the code plays it at, so it is heard as it was recorded; how: "once";
# "phrase", recorded to go round but played now and then; "held", going round for as long as the thing runs; made: the name it was
# recorded under, where that is not the event's
Pick = namedtuple("Pick", "round takes loud code pitch how made", defaults=(1.0, 1.0, "once", None))

PICKED = {
    "block.generator.run": Pick("out", (1, 2, 3), -38, how="phrase"),
    "block.diesel_generator.run": Pick("out", (1,), -38, how="phrase"),
    "block.electric_furnace.run": Pick("out", (1,), -44, how="phrase"),
    "block.laser.run": Pick("out", (1,), -44, how="phrase"),
    "block.retort.run": Pick("out2", (1, 2, 3), -36, how="phrase"),
    "block.distiller.run": Pick("out2", (1, 2, 3), -34, how="phrase"),
    "block.electrolytic_cell.run": Pick("out", (1, 2, 3), -34.5, how="phrase"),
    "block.printing_press.run": Pick("out", (1, 2, 3), -33),
    "block.barter_terminal.run": Pick("out", (1,), -44, how="phrase"),
    "block.repair_box.done": Pick("out", (1, 2), -25),
    "block.repair_box.mend": Pick("out", (1, 2, 3), -30),
    "block.ventilation_fan.run": Pick("out", (1, 2), -42.5, how="phrase"),
    "entity.thin_chain.tie": Pick("out", (1, 2, 3), -28),
    "entity.thin_chain.untie": Pick("out", (1, 2, 3), -29),
    "entity.thin_chain.break": Pick("out", (1, 2, 3), -23.5),
    "entity.thin_chain.rattle": Pick("out", (1, 2, 3, 4), -30.5),
    "block.absorption_pad.drain": Pick("out3", (2,), -34, pitch=1.667),
    "item.camera.shutter": Pick("out2", (1, 2, 3), -23),
    "block.motor.run": Pick("out", (1,), -45.5, how="held"),
    "block.drive_wheel.turn": Pick("out", (1,), -41.5, how="held"),
    "block.spawner_controller.run": Pick("out", (1, 2, 3), -38.5, how="phrase"),
    "block.trash_can.swallow": Pick("out", (1,), -29),
    "block.dice.roll": Pick("out", (1, 2), -29, code=0.7, pitch=0.625),
    "block.recycler.run": Pick("out", (1, 2, 3), -32.5, how="phrase"),
    "block.hand_quern.turn": Pick("out", (1, 2, 3, 4), -23),
    "block.oil_press.turn": Pick("out", (1, 2, 3, 4), -23.5),
    "block.iron_pot.fry": Pick("out2", (1, 2, 3), -30, how="phrase"),
    "block.iron_pot.boil": Pick("out", (1, 2, 3), -27.5, how="phrase"),
    "block.grill.sizzle": Pick("out", (1, 2, 3), -29.5, how="phrase"),
    "item.wrench.turn": Pick("out", (1, 2, 3, 4), -23.5),
    "item.oil_can.squirt": Pick("out", (1, 2, 3), -30),
    "block.machine.stop": Pick("out", (1, 2, 3), -27.5),
    "block.machine_bell.ring": Pick("out", (1, 2, 3), -23),
    "block.sorter.sort": Pick("out", (1, 2), -36.5),
    "block.iron_pot.done": Pick("out", (1, 2, 3), -26.5),
    "block.iron_pot.add": Pick("out3", (2,), -27.5),
    "block.iron_pot.plop": Pick("out", (1, 2), -26),
    "block.iron_pot.serve": Pick("out3", (1,), -28.5),
    "block.plate.clink": Pick("out", (1, 2, 3, 4), -28.5),
    "block.tray.dough": Pick("out2", (1, 2, 3), -27.5),
    "block.grill.place": Pick("out", (1, 2), -28),
    "block.switch.click": Pick("out2", (1, 2, 3), -29),
    "item.building_wand.mark": Pick("out", (1, 2), -30.5),
    "item.magnet.switch": Pick("out", (1, 2), -31.5),
    "block.kitchen_tap.pour": Pick("out2", (1,), -36.5, how="held"),
    "block.valve.turn": Pick("out", (1, 2, 3), -23, code=0.7),
    "block.iron_lid.open": Pick("out", (1, 2), -24.5, code=0.5),
    "block.iron_lid.close": Pick("out", (1, 2), -20, code=0.5),
    "block.dice.clack": Pick("out3", (1,), -26, code=0.8, pitch=0.625),
    "item.building_wand.fail": Pick("out2", (1, 2), -24),
    "block.daemon_door.open": Pick("out2", (1, 2, 3), -24),
    "block.daemon_door.close": Pick("out2", (1, 2, 3), -24),
    "block.warp_anchor.on": Pick("out", (1, 2), -30, code=0.5, pitch=0.625),
    "block.warp_anchor.off": Pick("out", (1,), -26, code=0.5, pitch=0.625),
    "block.trading_counter.bell": Pick("out2", (1, 2), -24, code=0.6, pitch=0.625),
    "block.machine_bell.switch": Pick("out", (1, 2), -18, code=0.4, pitch=1.818),
    "block.nested_timer.tick": Pick("out", (1, 2), -22.5, code=0.2, pitch=0.714),
    "block.noodle_maker.turn": Pick("out", (1, 2, 4), -28.5),
    "block.machine.put": Pick("out2", (1, 2, 3), -25.5),
    "block.nukadoko.bury": Pick("out3", (2,), -24.5, code=0.6, pitch=0.833),
    "block.nukadoko.dig": Pick("out3", (2,), -24.5, code=0.6, pitch=0.833),
    "block.sifter.sift": Pick("out", (1, 2, 3, 4), -32, code=0.6, pitch=0.769),
    "block.oil_press.drip": Pick("out3", (2,), -33, code=0.6, pitch=1.25),
    "block.if_gate.fail": Pick("out2", (1, 2), -25.5, pitch=0.588),
    "item.storage_upgrade.fit": Pick("out", (1, 2, 3), -22, code=0.8, pitch=0.909),
    "entity.punching_bag.hit": Pick("out", (1, 2, 3, 4), -32.5),
    "entity.punching_bag.place": Pick("out", (1,), -33.5),
    "entity.punching_bag.hang": Pick("out", (1,), -26),
    "entity.punching_bag.take_down": Pick("out", (1,), -35),
    # ---- where the code played one of vanilla's sounds itself
    "block.crate.open": Pick("out", (1, 2, 3), -23.5, code=0.5, made="x.crate.open"),
    "block.crate.close": Pick("out", (1, 2), -24.5, code=0.5, made="x.crate.close"),
    "block.storage_barrel.open": Pick("out", (1, 2), -22, code=0.5, made="x.storage_barrel.open"),
    "block.storage_barrel.close": Pick("out", (1, 2), -23, code=0.5, made="x.storage_barrel.close"),
    "block.light.snuff": Pick("out2", (1, 2, 3), -38, made="x.light.snuff"),
    "block.light.strike": Pick("out2", (1, 2, 3), -25, made="x.light.strike"),
    "block.placed_books.put": Pick("out2", (1, 2, 3), -34, made="x.book.put"),
    "block.placed_books.take": Pick("out2", (1, 2, 3), -28.5, code=0.8, made="x.book.page"),
    "block.plant.snip": Pick("out", (1, 2, 4), -25, made="x.plant.snip"),
    "item.leaf_gathering.switch": Pick("out", (1, 2, 3), -36, code=0.8, made="x.leaves.gather"),
    "item.nook_dowsing_rod.search": Pick("out2", (1, 2), -35.5, code=0.6, made="item.dowsing_rod.search"),
    "item.nook_dowsing_rod.answer": Pick("out2", (1, 2), -35.5, code=0.8, made="item.dowsing_rod.answer"),
    "block.drive_belt.fit_rope": Pick("out3", (3,), -31.5, made="x.belt.fit_rope"),
    "block.drive_belt.fit_chain": Pick("out3", (3,), -25.5, made="x.belt.fit_chain"),
    "block.drive_belt.snap_rope": Pick("out3", (3,), -32, made="x.belt.snap_rope"),
    "block.drive_belt.snap_chain": Pick("out3", (3,), -25.5, made="x.belt.snap_chain"),
    "block.elevator.ride": Pick("out", (1, 2), -22, code=0.4, made="x.elevator.ride"),
    "entity.cushion.place": Pick("out", (1, 2), -34, code=0.75, made="x.cushion.place"),
    "block.if_mirror.set": Pick("out2", (1, 2), -35.5, made="x.if_mirror.touch"),
    "block.if_mirror.pass": Pick("out2", (1, 2), -32, made="x.if_gate.through"),
    "item.armor.equip_velarium": Pick("out", (1,), -26.5, made="x.gear.equip"),
    "item.wool_shears.comb": Pick("out", (1, 2), -24, made="x.wool_shears.cut"),
    "item.wrench.join": Pick("out2", (1, 2, 3), -24.5, code=0.8, made="x.wrench.knock"),
    "entity.label.stick": Pick("out", (1,), -24, code=0.6),
    "entity.label.peel": Pick("out2", (1, 2, 3), -24, code=0.6),
    "block.laser.cut": Pick("out2", (1, 2, 3), -20, code=0.6),
    "block.enchanting_table.bottle": Pick("out", (1, 2), -30, made="x.enchanting.done"),
    "block.spawn_egg_brewer.done": Pick("out", (1,), -25, made="x.spawn_egg_brewer.done"),
    "item.lode_pearl.throw": Pick("out", (1, 2), -19, code=0.5, made="x.lode_pearl.throw"),
    "item.lode_pearl.arrive": Pick("out2", (1, 2), -23.5, made="x.lode_pearl.arrive"),
    "block.lodestone.bind": Pick("out2", (1, 2), -23.5, made="x.lodestone.bind"),
    "entity.rope.untie": Pick("out3", (2,), -25.5, made="x.rope.untie"),
    "entity.rope.cut": Pick("out2", (1, 2, 3), -24, made="x.rope.cut"),
    "entity.rope.break": Pick("out", (1,), -28, made="x.rope.snap"),
    "block.filament_bulb.on": Pick("out", (1, 2), -28.5, made="x.filament_bulb.on"),
    "block.filament_bulb.off": Pick("out2", (1, 2, 3), -31.5, made="x.filament_bulb.off"),
    "block.hook.hang_plant": Pick("out2", (1, 2, 3), -29, made="x.hook.hang_plant"),
    "block.hook.pick_plant": Pick("out2", (1, 2, 3), -32, made="x.hook.pick_plant"),
    "block.hook.hang_lantern": Pick("out", (1, 2), -23, made="x.hook.hang_lantern"),
    "block.hook.take_lantern": Pick("out", (1, 2), -23, made="x.hook.take_lantern"),
    "block.spawner_link.bind": Pick("out2", (1, 2), -34, made="x.spawner_link.bind"),
    "block.trading_counter.sold": Pick("out", (1, 2, 3), -27, code=0.6, made="x.trading_counter.sold"),
    "block.daemon_door.portal": Pick("out2", (1, 2), -30.5, code=0.5, how="phrase", made="x.daemon_door.portal"),
    "block.daemon_door.travel": Pick("out2", (1, 2), -22, code=0.5, made="x.daemon_door.travel"),
}

# what the user wanted no sound for (2026-12-26): the Camera raised and lowered, sitting down, a warp stopped by an Anchor, a
# thing hung on a rope and taken down, a candle's crackle, a Support's shape changed with an axe. Their events are gone.

LEVEL = -23.0  # dB, as gen_sounds.py's files
PEAK = -1.5
KNEE = 4.0  # dB of a take's highest peaks the soft knee may take
ALIKE = (0.97, 1.0, 1.03)  # a sound with one take is played a hair lower or higher by turns, so it does not sound stamped


def file_of(event):
    kind, thing, what = event.split(".")
    return f"{kind}/{thing}_{what}"


def ready(x, how):
    """A take made ready: its level as near LEVEL as its peaks let it, nothing else changed but a drone's fades."""
    x = np.asarray(x, dtype=float)
    level = min(LEVEL, sfx.loudness(x) + PEAK - 20 * np.log10(np.max(np.abs(x))) + KNEE)
    more = dict(loop=True) if how == "held" else dict(fin=0.15, fout=0.5) if how == "phrase" else {}
    return sfx.finish(x, level=level, peak=PEAK, lowcut=20.0, highcut=20000.0, **more)


def goes_round(x):
    """Whether a take was recorded to go round: over a second long, and still going at its last moment."""
    heard = lambda s: np.sqrt(np.mean(np.square(s)))  # noqa: E731
    return len(x) > sfx.n_of(1.0) and heard(x[-sfx.n_of(0.06):]) > 0.5 * heard(x)


def main(args):
    if not args:
        sys.exit(__doc__)
    recordings, parts = Path(args[0]), args[1:]
    table = json.loads((ASSETS / "sounds.json").read_bytes())
    for event, pick in PICKED.items():
        if parts and not any(p in event for p in parts):
            continue
        for stale in (ASSETS / "sounds").glob(f"{file_of(event)}*.ogg"):
            if stale.stem == Path(file_of(event)).name or stale.stem[len(Path(file_of(event)).name):].lstrip("_").isdigit():
                stale.unlink()
        entry = []
        for n, take in enumerate(pick.takes, 1):
            x = sfx.read_audio(recordings / pick.round / "NW" / f"{pick.made or event}_{take}.wav")
            if pick.how == "once" and goes_round(x):  # it would start and stop like a switch
                sys.exit(f"{event}, take {take}: recorded to go round; it is a \"phrase\" or \"held\", not \"once\"")
            x = ready(x, pick.how)
            level = sfx.loudness(x)
            want = 10 ** ((pick.loud - level) / 20)
            volume = float(f"{min(want, 1 / pick.code):.2g}")
            name = f"{file_of(event)}_{n}"
            sfx.write_ogg(ASSETS / "sounds" / f"{name}.ogg", x)
            one = pick.how != "held" and len(pick.takes) == 1
            for bend in ALIKE if one else (1.0,):
                sound = {"name": f"{MODID}:{name}", "volume": volume}
                if round(pick.pitch * bend, 3) != 1.0:
                    sound["pitch"] = round(pick.pitch * bend, 3)
                entry.append(sound)
            short = 20 * np.log10(want * pick.code) if want * pick.code > 1.01 else 0.0
            print(f"{name}.ogg  {len(x) / sfx.SR:.2f} s  {level:6.1f} dB  volume {volume:g}" + (f"  - {short:.1f} dB under what was asked" if short else ""))
        # the subtitle it has, where it has one: a die's clack is called what its roll is
        subtitle = table.get(event, {}).get("subtitle", f"subtitles.{MODID}.{event}")
        table[event] = {"subtitle": subtitle, "sounds": entry}
    (ASSETS / "sounds.json").write_bytes((json.dumps(table, indent=2) + "\n").encode("utf-8"))


if __name__ == "__main__":
    main(sys.argv[1:])

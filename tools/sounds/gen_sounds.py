"""The sounds of the mod that are computed (tools/sounds/sfx.py): no recording, no other mod's or Mojang's sound in them. Most of its
sounds are the ones the user picked by ear on 2026-12-26 (picked.py); these eleven are what they kept then of the ones made
here before, and they are made here still. (The other recipes are in the history, up to version 1.16.)

    python tools/sounds/gen_sounds.py [name-part ...] [--wav DIR]

writes assets/nookworks/sounds/<file>_<n>.ogg for every sound below (or only those whose event name holds one of
the name parts) and sets each one's entry in assets/nookworks/sounds.json to its files. --wav also leaves the
uncompressed sounds in DIR, for looking at (tools/sounds/look.py). The same bytes every run (needs ffmpeg on the PATH).

How they are meant (DECISIONS.md, "Sound is left to me"):
- A machine's work sound is heard now and then, a second or two of it, never a loop: each is a short phrase of what the
  machine is doing, faded in and out, in several variants so two in a row are not the same sound.
- Soft and dull rather than bright, as vanilla's are: heard through a machine's case, in a workshop's air.
- What turns keeps one pitch in every variant (a pitch that wanders reads as a motor changing speed).
- No creaking wood, and no steady tone on the mains' 50/60 Hz or their doubles.

A script cannot listen: the recipes were worked on against judges that can hear. tools/sounds/hear.py puts a recipe
before two of them at once (what AudioSet's labels call it, what kind of sound CLAP takes it for), judge.py puts every
sound before them beside what it replaced and beside vanilla's own, with a third judge held back, and bench.py measures
ours against vanilla's whole library. What they taught is written at the head of that part of sfx.py; the short of it: a
struck thing of a few clean partials is an instrument, a ping is a bubble, a low sine sliding down is a drum, a clean glide
is a "boing", low noise that swells and fades is an explosion, plain high noise is static - real things are noisier,
denser and less even. The judges are no truth either (judge.py's control says how far each is right about vanilla's own
sounds), and the user's own ear goes before them all.
"""
import json
import sys
import zlib
from pathlib import Path

import numpy as np
from scipy import signal

sys.path.insert(0, str(Path(__file__).resolve().parent))
import sfx  # noqa: E402
from sfx import (SR, n_of, white, colored, lp, hp, bp, reson_bank, svf, env_points, fade, wobble, place, mix, modes,  # noqa: E402
                 click, bubbles, crackles, crunches, room, norm, bed, hiss, boxed, burst, thud, cracks, boil,
                 ring_of, dense_modes, WOOD, STONE, breathy_boil, glide)

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/nookworks"
MODID = "nookworks"


def iron_modes(rng, lo, hi, count=100, t60_lo=0.22, t60_hi=0.10, tilt=-1.2):
    """Many close iron modes, each living as long as its pitch says and no longer (t60_lo at the bottom to t60_hi at
    the top): left to chance a few outlast the rest, and what is left ringing is a note."""
    raw = dense_modes(rng, lo, hi, count, t60_lo, t60_hi, tilt=tilt)
    log_span = np.log(hi / lo)
    out = []
    for f, _, a in raw:
        u = np.log(f / lo) / log_span
        t60 = t60_lo * (t60_hi / t60_lo) ** u * rng.uniform(0.92, 1.08)
        out.append((f, t60, a))
    return out


def part_modes(name, lo, hi, count, t60_lo, t60_hi, tilt, damp=1.0):
    """A thing's own modes, by its name: the same at every blow and in every sound of it (drawn anew at each blow,
    three taps on one anvil are three anvils). damp shortens them - a hand or a workpiece on it."""
    modes = iron_modes(np.random.default_rng(zlib.crc32(name.encode())), lo, hi, count, t60_lo, t60_hi, tilt)
    return [(f, t60 * damp, a) for f, t60, a in modes]


def blow_of(rng, dur, bands, attack, tilt=-2.0):
    """The blow itself: a burst of noise in bands, brought to full scale."""
    return norm(burst(dur, rng, bands, tilt=tilt, attack=attack))


# ------------------------------------------------------------------ the machines' work sounds


def crusher_run(rng, v):
    """Jaws on rock: two or three bites of stone cracking and crumbling, low and heavy - a bite is the crumble
    itself surging, with a small rounded give under it. Dry and high (1.3 to 5 kHz) it was gravel rubbed, stiff
    paper crushed (the review of 2026-12-02); with a hard blow at each bite it is a pistol shot."""
    dur = 1.38
    n = n_of(dur)
    x = np.zeros(n)
    bites = [0.06 + float(rng.uniform(0.0, 0.04))]
    while bites[-1] + 0.42 < dur - 0.16:
        bites.append(bites[-1] + float(rng.uniform(0.39, 0.46)))
    bite_env = np.full(n, 0.1)
    t = np.arange(n) / SR
    for at in bites:
        bite_env = np.maximum(bite_env, np.exp(-((t - (at + 0.09)) / 0.13) ** 2))
    crunch = crunches(dur, rng, 95.0, f_lo=320.0, f_hi=1900.0, sigma=0.75, density=np.clip(bite_env, 0.0, 1.0), ms=(6.0, 22.0), q=(1.2, 2.8))[:n]
    chips = cracks(dur, rng, 60.0, lo=600.0, hi=3000.0, sigma=0.8, density=np.clip(bite_env, 0.0, 1.0), ms=(2.0, 10.0), ring=0.0)[:n]
    x += 0.9 * norm(crunch) + 0.4 * norm(chips)
    for k, at in enumerate(bites):
        gain = (1.0, 0.85, 0.92)[k % 3] * float(rng.uniform(0.9, 1.05))
        give = blow_of(rng, 0.16, ((180.0, 520.0, 0.08, 1.0), (520.0, 1500.0, 0.045, 0.7)), 0.02, tilt=-2.6)   # the big piece giving way
        place(x, give, at + 0.03, 0.22 * gain)
        place(x, norm(thud(0.18, rng, f=85.0, t60=0.07, tone=0.0, top=900.0)), at + 0.03, 0.14 * gain)
    rub = bp(colored(n, rng, -3.5), 300.0, 1400.0) * bite_env * wobble(n, rng, 24.0, 0.4, 1.0)
    x = mix(x, bed(rub, -30.0))
    x = fade(lp(hp(x, 110.0), 3600.0, 3), 0.03, 0.22)
    return room(x, rng, 0.2, 0.08, tone=2800.0)


RAM = dict(lo=200.0, hi=3600.0, count=100, t60_lo=0.3, t60_hi=0.09, tilt=-1.3)


def compressor_run(rng, v):
    """A press: air drawn, the heavy ram landing on its load, the air let go. The ram is iron with weight under
    it - dull noise, no falling tone in it: a thump sweeping down under a hiss was a cannon, a kick drum, a
    muffled explosion (the review of 2026-12-02: seven tenths of it was low), and the blow left bare, with
    nothing under 150 Hz, a pistol shot."""
    x = np.zeros(n_of(1.25))
    n_draw = n_of(0.25)
    draw = bp(colored(n_draw, rng, -2.0), 800.0, 2800.0) * (env_points(n_draw, [(0.0, 0.0), (0.19, 1.0), (0.25, 0.0)]) ** 1.5)
    place(x, norm(draw), 0.0, 0.32)
    place(x, blow_of(rng, 0.025, ((800.0, 3000.0, 0.007, 1.0),), 0.0006), 0.245, 0.2)
    blow = blow_of(rng, 0.2, ((95.0, 300.0, 0.11, 1.0), (300.0, 1300.0, 0.045, 0.5)), 0.012, tilt=-2.8)
    iron = ring_of(0.6, part_modes("compressor.ram", **RAM), rng)
    squeeze = cracks(0.14, rng, 70.0, lo=350.0, hi=1800.0, sigma=0.65, ms=(4.0, 15.0), ring=0.0)[:n_of(0.14)]
    place(x, blow, 0.26, 0.8)
    place(x, norm(iron), 0.266, 0.5)
    place(x, norm(thud(0.3, rng, f=80.0, t60=0.14, tone=0.0, top=1000.0)), 0.26, 0.9)
    place(x, norm(squeeze), 0.28, 0.12)
    exhaust = hiss(0.55, rng, f_from=3600.0, f_to=1500.0, attack=0.012, t60=0.34, q=0.9)
    place(x, norm(exhaust), 0.46 + float(rng.uniform(-0.025, 0.025)), 0.42)
    x = boxed(x, rng, 240.0, 750.0, count=3, q=(2.0, 4.0), amount=0.18, cut=4600.0)
    x = lp(hp(x, 70.0), 4600.0, 3)
    return room(x, rng, 0.22, 0.1, tone=3300.0)


def stone_maker_run(rng, v):
    """Lava meeting water: steam coming up and hissing on, sinking slowly, spitting as it goes, the new stone's knock."""
    dur = 1.4
    n = n_of(dur)
    shape = env_points(n, [(0, 0), (0.07, 1.0), (0.45, 0.7), (1.4, 0.0)])
    steam = svf(white(n, rng), 3600 + 4600 * np.exp(-np.arange(n) / SR / 0.5), 0.9, "bp") * shape * wobble(n, rng, 14.0, 0.75, 1.0)
    spit = crackles(dur, rng, 110, 2500, 8000, sigma=0.8, density=shape, ms=(0.4, 2.0))[:n]
    x = mix(norm(steam), 0.22 * norm(spit))
    place(x, norm(burst(0.1, rng, STONE)), 0.2 + rng.uniform(0, 0.05), 0.25)
    return room(lp(x, 9500), rng, 0.2, 0.08)


def stirring_tank_run(rng, v):
    """A paddle going round in a full tank: the liquid thrown up and falling back, bubbles carried under."""
    dur = 1.8
    n = n_of(dur)
    t = np.arange(n) / SR
    turn = 1.55  # paddle strokes a second, the same in every variant
    swing = 0.5 - 0.5 * np.cos(2 * np.pi * turn * t + rng.uniform(0, 2 * np.pi))
    fall = boil(dur, rng, 110, 380, 2600, sigma=0.6, density=0.12 + 0.88 * swing ** 2, splash=0.6)[:n]
    glug = bubbles(dur, rng, 6, 180, 420, sigma=0.4, density=swing)[:n]
    wash = lp(svf(colored(n, rng, -3), 500 + 900 * swing ** 1.5, 1.2, "bp") * (0.3 + 0.7 * swing), 3000, 4)
    x = mix(norm(fall), 0.35 * norm(glug), bed(wash, -27))
    x = fade(boxed(x, rng, 250, 600, 2, amount=0.2, cut=5000), 0.14, 0.42)
    return room(x, rng, 0.2, 0.08)


def water_pump_run(rng, v):
    """Two strokes of a pump: the valve's dry clack, the water drawn up and falling through."""
    x = np.zeros(n_of(1.55))
    for k, at in enumerate((0.03, 0.74 + rng.uniform(-0.04, 0.04))):
        valve = burst(0.1, rng, ((250.0, 900.0, 0.03, 1.0), (900.0, 3500.0, 0.015, 0.8)))
        water = breathy_boil(0.45, rng, 60, 300, 1600, sigma=0.6, density=env_points(n_of(0.45), [(0, 0.3), (0.12, 1.0), (0.45, 0.1)]), splash=0.7, breath=0.6)
        n = n_of(0.45)
        wash = bp(colored(n, rng, -3), 400, 2500) * env_points(n, [(0, 0), (0.08, 1), (0.25, 0.5), (0.45, 0)]) * wobble(n, rng, 16.0, 0.4, 1.0)
        g = 1.0 if k == 0 else 0.85
        place(x, norm(valve), at, 0.7 * g)
        place(x, norm(water), at + 0.06, 0.7 * g)
        place(x, norm(wash), at + 0.05, 0.2 * g)
    return room(lp(x, 5000), rng, 0.2, 0.08)


# ------------------------------------------------------------------ hand work, the kitchen and small things

def rice_polisher_turn(rng, v):
    """Grain rubbing on grain: a short dry rustle (a fifth of a second - a Motor turns it every half second)."""
    dur = 0.2
    n = n_of(dur)
    shape = env_points(n, [(0, 0), (0.025, 1.0), (0.09, 0.6), (0.2, 0.0)])
    grains = crackles(dur, rng, 520, 2400, 8000, sigma=0.6, density=shape, ms=(0.25, 1.2))[:n]
    rub = bp(white(n, rng), 2200, 7200) * shape * wobble(n, rng, 45.0, 0.5, 1.0)
    return hp(mix(norm(grains), bed(rub, -22)), 900)


# ------------------------------------------------------------------ the kitchen's handling
# (the user, 2026-11-14, of the sound audit: a borrowed vanilla sound reads as corner-cutting even where it is natural)
# Small things struck, set down and taken up: each a noise burst with the thing's own dense, short modes under it - a
# few clean partials were an instrument to the judges, a ping a bubble. What a thing is made of is the same at every
# sound of it (its modes are drawn once, from its own name); only the touch differs.


def iron_pot_sear(rng, v):
    """Food meeting hot oil or a hot grate: a rush of spitting that thins out in most of a second. All pops and
    crackle, hardly any hiss under them: a swell of noise there, however shaped, was a whip to our judges."""
    dur = 0.9
    n = n_of(dur)
    thick = env_points(n, [(0, 0.2), (0.03, 1.0), (0.2, 0.55), (0.55, 0.2), (dur, 0.0)]) * wobble(n, rng, 17.0, 0.6, 1.0)
    pops = cracks(dur, rng, 110, 1200, 5000, sigma=0.9, density=thick, ms=(1.2, 6), ring=0.15)[:n]
    fine = cracks(dur, rng, 420, 2000, 6000, sigma=0.7, density=thick, ms=(0.4, 1.8), ring=0.0)[:n]
    seethe = bp(colored(n, rng, -2), 1500, 5000) * thick
    x = fade(mix(norm(pops), 0.6 * norm(fine), bed(seethe, -33)), 0.004, 0.3)
    return room(lp(x, 6500), rng, 0.14, 0.05, tone=5000)


def tray_knock(rng, v):
    """Wood set on wood - a tray, a wooden bowl: one hollow knock and its small settling."""
    x = np.zeros(n_of(0.32))
    knock = burst(0.14, rng, WOOD, attack=0.0008)
    place(x, norm(knock), 0.0, 1.0)
    hollow = reson_bank(knock, [(float(rng.uniform(380, 460)), 6.0, 1.0), (float(rng.uniform(760, 900)), 5.0, 0.5)])
    place(x, norm(hollow), 0.0, 0.35)
    place(x, norm(burst(0.06, rng, WOOD)), rng.uniform(0.05, 0.08), rng.uniform(0.18, 0.28))
    return room(x, rng, 0.15, 0.06)


def placed_bottles_clink(rng, v):
    """A glass bottle set down: its thick foot ticking on the wood, the glass answering short - full, it hardly rings.
    (Rung out as an empty one it was a bell to our judges; with no ring at all, a click of anything.)"""
    x = np.zeros(n_of(0.35))
    glass = dense_modes(sfx.rng_for(MODID, "bottle", "glass"), 2300.0, 10000.0, 20, 0.115, 0.035, tilt=-2.5)
    tick = burst(0.04, rng, ((1300.0, 4500.0, 0.009, 1.0), (4500.0, 9000.0, 0.004, 0.5), (300.0, 1100.0, 0.02, 0.5)), attack=0.0005)
    place(x, norm(tick), 0.0, 0.8)
    place(x, norm(ring_of(0.22, glass, rng)), 0.0, 0.32)
    place(x, norm(burst(0.08, rng, WOOD)), 0.002, 0.24)
    return room(lp(x, 11000), rng, 0.14, 0.05, tone=5000)


# a wind chime's six tubes: G5 A5 B5 D6 E6 G6, the five notes of G major's pentatonic - any two of them agree, so
# two chimes heard at once, or two variants one after the other, never quarrel
CHIME_NOTES = (783.99, 880.0, 987.77, 1174.66, 1318.51, 1567.98)


def kitchen_tap_turn(rng, v):
    """A brass tap's lever given its quarter turn: the spindle's short, dry squeak in its gland - kyu - and the lever
    meeting its stop. Played a little higher opening than shutting. Mostly squeak: with more of the thread's rub in it
    the judges heard a whip, and a run of ticks was a ratchet."""
    x = np.zeros(n_of(0.3))
    dur = 0.09
    n = n_of(dur)
    env = env_points(n, [(0, 0), (0.015, 1.0), (dur * 0.65, 0.7), (dur, 0.0)])
    f0 = float(rng.uniform(2100, 2600))
    squeak = glide(n, rng, f0, f0 * float(rng.uniform(1.15, 1.28)), amps=(1.0, 0.35, 0.12), rough=0.5) * env
    place(x, norm(squeak), 0.0, 0.7)
    rub = bp(colored(n + 64, rng, -2)[64:], 900, 4000) * env * wobble(n, rng, 90.0, 0.3, 1.0)
    place(x, norm(rub), 0.0, 0.15)
    at = dur + 0.005 + rng.uniform(0, 0.01)
    place(x, norm(burst(0.04, rng, ((400.0, 1500.0, 0.015, 1.0), (1500.0, 5000.0, 0.006, 0.6)))), at, 0.7)
    place(x, norm(ring_of(0.08, dense_modes(rng, 1800.0, 5200.0, 7, 0.04, 0.015), rng)), at, 0.22)
    return room(lp(x, 8000), rng, 0.12, 0.05)


def chime_tube(rng, f, dur):
    """One tube of a wind chime touched by its wooden clapper: a free tube's partials (the first rings on, the upper
    ones are soon gone), each a close pair that beats slowly, as no tube is quite round. The touch is soft: the ring
    comes up over a few milliseconds and the clapper is barely heard."""
    f *= 1 + rng.uniform(-0.002, 0.002)
    tube = []
    for ratio, t60, amp in ((1.0, 1.25, 1.0), (2.756, 0.6, 0.5), (5.404, 0.28, 0.16), (8.933, 0.12, 0.04)):
        t60 *= rng.uniform(0.85, 1.1)
        amp *= rng.uniform(0.75, 1.0)
        tube.append((f * ratio, t60, amp))
        tube.append((f * ratio * (1 + rng.uniform(0.0012, 0.003)), t60 * 0.9, amp * rng.uniform(0.3, 0.6)))
    ring = fade(norm(ring_of(dur, tube, rng)), 0.003, 0.0)
    return place(ring, click(rng, 2.5, 2500.0, 300.0), 0.0, 0.08)


def wind_chime_chime(rng, v):
    """A garden wind chime in a breath of wind: a few tubes touched one after another, some of them twice, each
    ringing on over the next - a second or two of it. Out of doors: almost no room about it."""
    dur = 2.0
    x = np.zeros(n_of(dur))
    count = (2, 3, 3, 4, 4, 5)[v % 6]
    at = 0.0
    for k, i in enumerate(rng.choice(len(CHIME_NOTES), size=count, replace=True)):
        place(x, chime_tube(rng, CHIME_NOTES[int(i)], dur - at), at, rng.uniform(0.7, 1.0) if k == 0 else rng.uniform(0.3, 0.9))
        at += rng.uniform(0.05, 0.2)
    return room(x, rng, 0.3, 0.04, tone=6000)


# ------------------------------------------------------------------ the table

# event: (maker, variants, volume in sounds.json, extra) - extra: pitch = the pitch the code plays it at when that is
# not about 1 (the file is stored slowed or quickened by it, so it is heard as made), and finish()'s settings.
# Every file is finished to one loudness (-23 dB as sfx.loudness hears it), so the volume alone says how loud a sound
# plays: a machine's work about -34 to -40 dB (0.28 to 0.14), a stroke of hand work about -30.
SOUNDS = {
    "block.crusher.run": (crusher_run, 3, 0.35, {}),
    "block.compressor.run": (compressor_run, 3, 0.36, dict(level=-25.0)),
    "block.stone_maker.run": (stone_maker_run, 3, 0.18, {}),
    "block.stirring_tank.run": (stirring_tank_run, 3, 0.18, {}),
    "block.water_pump.run": (water_pump_run, 3, 0.18, {}),
    "block.rice_polisher.turn": (rice_polisher_turn, 4, 0.32, {}),
    "block.wind_chime.chime": (wind_chime_chime, 6, 0.45, dict(fout=0.25)),
    # the sound audit of 2026-11-14 (the user: 「バニラの音を使いまわすと…手抜き感を感じやすいから、音としては自然だとしても、
    # 良くなる音やちょっとでも違和感の原因になりそうな音は、新しく作ったほうがいい」): things set down and taken up are about as
    # loud as vanilla's own
    "block.iron_pot.sear": (iron_pot_sear, 3, 0.5, dict(fout=0.2)),
    "block.tray.knock": (tray_knock, 4, 0.6, {}),
    "block.placed_bottles.clink": (placed_bottles_clink, 4, 0.5, {}),
    "block.kitchen_tap.turn": (kitchen_tap_turn, 3, 0.6, {}),
}


# Held back: its recipe stays above to be worked on; its event goes on playing the vanilla sound it played (with the volume and
# the pitch written here), and no file of it ships. The user's own ear, twice: 2026-11-10 (「実際に聞き比べて比較したい」, every sound
# heard beside what it would replace) and 2026-12-26, when they kept it again beside a new one.
HELD_BACK = {
    "block.water_pump.run": [("minecraft:block.water.ambient", 0.25, 1.3)],
}


def file_of(event):
    kind, thing, what = event.split(".")
    return f"{kind}/{thing}_{what}"


def render(event, variant):
    make, _, _, extra = SOUNDS[event]
    extra = dict(extra)
    pitch = extra.pop("pitch", 1.0)
    x = sfx.finish(make(sfx.rng_for(MODID, event, variant), variant), **extra)
    if pitch != 1.0:  # the code plays it at this pitch: stored the other way, so it is heard as made
        x = sfx.finish(signal.resample_poly(x, int(round(pitch * 100)), 100), **{**extra, "lowcut": 20.0, "highcut": 20000.0})
    return x


def main(args):
    wav = None
    if "--wav" in args:
        wav = Path(args[args.index("--wav") + 1])
        wav.mkdir(parents=True, exist_ok=True)
        args = [a for a in args if a != "--wav" and a != str(wav)]
    table = json.loads((ASSETS / "sounds.json").read_bytes())
    for event, (make, variants, volume, extra) in SOUNDS.items():
        if args and not any(a in event for a in args):
            continue
        if event in HELD_BACK:
            for stale in (ASSETS / "sounds").glob(f"{file_of(event)}_*.ogg"):
                stale.unlink()
            if HELD_BACK[event] is None:
                print(f"{event}: held back, plays the placeholder sounds.json has for it")
                continue
            table[event] = {"subtitle": f"subtitles.{MODID}.{event}", "sounds": [
                {"name": name, "volume": vol} if pitch is None else {"name": name, "type": "event", "volume": vol, "pitch": pitch}
                for name, vol, pitch in HELD_BACK[event]]}
            print(f"{event}: held back, plays {', '.join(name for name, _, _ in HELD_BACK[event])}")
            continue
        entry = []
        for v in range(variants):
            x = render(event, v)
            name = f"{file_of(event)}_{v + 1}"
            sfx.write_ogg(ASSETS / "sounds" / f"{name}.ogg", x)
            if wav:
                sfx.write_wav(wav / f"{name.replace('/', '-')}.wav", x)
            entry.append({"name": f"{MODID}:{name}", "volume": volume})
            print(f"{name}.ogg  {len(x) / SR:.2f} s  {sfx.loudness(x):6.1f} dB  peak {20 * np.log10(np.max(np.abs(x))):5.1f}")
        table[event] = {"subtitle": f"subtitles.{MODID}.{event}", "sounds": entry}
    (ASSETS / "sounds.json").write_bytes((json.dumps(table, indent=2) + "\n").encode("utf-8"))


if __name__ == "__main__":
    main(sys.argv[1:])

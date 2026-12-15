"""The mod's own sound effects, computed (tools/sounds/sfx.py): no recording, no other mod's or Mojang's sound in them.

    python tools/sounds/gen_sounds.py [name-part ...] [--wav DIR]

writes assets/nookworks/sounds/<file>_<n>.ogg for every sound below (or only those whose event name holds one of
the name parts) and sets each one's entry in assets/nookworks/sounds.json to its files. --wav also leaves the
uncompressed sounds in DIR, for looking at (tools/sounds/look.py). The same bytes every run (needs ffmpeg on the PATH).

How they are meant (DECISIONS.md, "Sound is left to me"):
- A machine's work sound is heard now and then, a second or two of it, never a loop: each is a short phrase of what the
  machine is doing, faded in and out, in several variants so two in a row are not the same sound. The Motor alone hums
  for as long as it runs (the user, 2026-11-12: it ran all the while and sounded and fell silent by turns): one loop
  made whole (sfx.Loop), which the game fades in and out. So does the Drive Wheel clatter while it turns (2026-11-15),
  and a Kitchen Tap's stream is heard while it pours: what goes on is a loop, what works in strokes a phrase.
- Soft and dull rather than bright, as vanilla's are: heard through a machine's case, in a workshop's air.
- What turns keeps one pitch in every variant (a pitch that wanders reads as a motor changing speed).
- No creaking wood, and no steady tone on the mains' 50/60 Hz or their doubles.
The Trash Can keeps the sound the user picked from Kenney's packs (make_sounds.py); the other three picked then are
ours now - the Drive Wheel's since the outside listener's second look, the Spawner Controller's and the Motor's by the
user's own ear.

A script cannot listen, and nobody else is asked to (the user plays with the sound off and has no one to ask): the
recipes are worked on against judges that can hear. tools/sounds/hear.py puts a recipe before two of them at once
(what AudioSet's labels call it, what kind of sound CLAP takes it for), judge.py puts every sound before them beside
what it replaced and beside vanilla's own, with a third judge held back, and bench.py measures ours against vanilla's
whole library. What they taught is written at the head of that part of sfx.py; the short of it: a struck thing of a
few clean partials is an instrument, a ping is a bubble, a low sine sliding down is a drum, a clean glide is a "boing",
low noise that swells and fades is an explosion, plain high noise is static - real things are noisier, denser and
less even. The judges are no truth either (judge.py's control says how far each is right about vanilla's own sounds).
"""
import json
import sys
import zlib
from pathlib import Path

import numpy as np
from scipy import signal

sys.path.insert(0, str(Path(__file__).resolve().parent))
import sfx  # noqa: E402
from sfx import (SR, n_of, white, colored, lp, hp, bp, reson, reson_bank, svf, exp_decay, env_ad, env_points, fade, wobble,  # noqa: E402
                 place, mix, drive, modes, modal, click, strike, thump, bubble, bubbles, crackles, crunches,
                 harmonics, pulses, room, norm, bed, hiss, boxed, PLATE, BAR, CUP,
                 burst, clang, thud, cracks, whirr, buzz, boil, ring_of, dense_modes, WOOD, STONE, HEAVY,
                 air_chord, clicks, band_tone, rmsn, loopable, breathy_boil, Loop, glide)

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/nookworks"
MODID = "nookworks"


def slow_curve(n, rng, rate, lo=0.0, hi=1.0):
    """A smooth chance curve between lo and hi for rates under 10 Hz, where wobble() cannot go (its low-pass is held
    at 10 Hz): a few slow sines of chance phase about the rate."""
    n = int(n)
    t = np.arange(n) / SR
    x = np.zeros(n)
    for mult, w in ((0.55, 1.0), (0.85, 0.75), (1.18, 0.55), (1.55, 0.35)):
        x += w * np.sin(2.0 * np.pi * rate * mult * t + rng.uniform(0.0, 2.0 * np.pi))
    x = (x - np.min(x)) / (np.max(x) - np.min(x) + 1e-12)
    return lo + (hi - lo) * x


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

def generator_run(rng, v):
    """A firebox: wood snapping, a log cracking and settling, the flames' flutter - nothing booming under it."""
    dur = 2.3
    n = n_of(dur)
    snaps = cracks(dur, rng, 16, 800, 3500, sigma=0.8, density=wobble(n, rng, 3.0, 0.15, 1.0), ms=(1.5, 7), ring=0.2)[:n]
    logs = cracks(dur, rng, 2.5, 300, 1200, sigma=0.5, ms=(8, 22), ring=0.0)[:n]
    flame = bp(colored(n, rng, -4), 200, 1200) * wobble(n, rng, 9.0, 0.3, 1.0) * wobble(n, rng, 2.0, 0.6, 1.0)
    x = mix(norm(snaps), 0.5 * norm(logs), bed(flame, -30))
    x = fade(lp(hp(x, 150), 5000), 0.1, 0.4)
    return room(x, rng, 0.18, 0.08)


def diesel_generator_run(rng, v):
    """A small diesel at its idle: one firing after another, each ringing in the exhaust and the block, run together
    into a low, loping note; the exhaust's puffs and the valves' clatter on top of it."""
    dur = 1.9
    n = n_of(dur)
    rate = 22.0  # firings a second, the same in every variant (its harmonics keep clear of the mains' 50/60 Hz lines)
    fire = np.zeros(n)
    at, i = rng.uniform(0, 1.0 / rate), 0
    while at < dur:
        k = n_of(rng.uniform(0.003, 0.006))  # no two firings quite alike: a push, and the roughness of the burn in it
        shot = np.hanning(k) * (1 + 0.3 * white(k, rng))
        place(fire, shot, at, (1.0, 0.72, 0.9, 0.65)[i % 4] * (1 + rng.uniform(-0.15, 0.15)))  # a four-stroke's uneven round
        at += (1.0 / rate) * (1 + rng.uniform(-0.03, 0.03))
        i += 1
    block = reson_bank(fire, [(88.0, 2.5, 1.0), (176.0, 2.5, 0.8), (310.0, 3.0, 0.6), (540.0, 3.0, 0.4), (900.0, 2.5, 0.25)]) + 0.3 * lp(fire, 1500)
    strokes = lp(np.abs(fire), 40.0)
    puffs = bp(colored(n, rng, -2), 200, 2400) * strokes / (np.max(strokes) + 1e-12)
    clatter = cracks(dur, rng, 44, 1200, 4000, sigma=0.5, ms=(1.0, 3.0), ring=0.2)[:n]
    x = mix(norm(block), 0.45 * norm(puffs), 0.08 * norm(clatter))
    x = fade(drive(lp(x, 3200) * 1.2, 1.5), 0.12, 0.4)
    return room(x, rng, 0.2, 0.07)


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


RECYCLER_ROLL = part_modes("recycler.rollers", 320.0, 3400.0, 30, 1.0, 1.0, -1.1)
RECYCLER_SCRAP = dict(lo=340.0, hi=3800.0, count=92, t60_lo=0.30, t60_hi=0.085, tilt=-1.15)


def recycler_run(rng, v):
    """Toothed rollers chewing scrap: the rollers' grind ringing in their own steel (one set of modes and one
    turning rate in every variant), the bites, and one damped piece going through. High cracks and a white rub
    were sandpaper and gravel (the review of 2026-12-02); pieces left ringing after the bites are coins dropped."""
    dur = 1.48
    n = n_of(dur)
    t = np.arange(n) / SR
    rate = 3.8
    phase = float(rng.uniform(0.0, 2.0 * np.pi))
    tooth = 0.35 + 0.65 * (0.5 + 0.5 * np.sin(2.0 * np.pi * rate * t + phase)) ** 1.5
    chatter = 0.5 + 0.5 * np.abs(np.sin(np.pi * 29.0 * t + float(rng.uniform(0.0, np.pi)))) ** 2
    drive_env = tooth * chatter * slow_curve(n, rng, 3.0, 0.6, 1.0)
    raw = bp(colored(n, rng, -2.2), 280.0, 3400.0) * drive_env
    rollers = reson_bank(raw, [(f, 18.0, a) for f, _, a in RECYCLER_ROLL]) + 0.14 * raw
    chew = crunches(dur, rng, 70.0, f_lo=300.0, f_hi=1850.0, sigma=0.75, density=np.clip(tooth, 0.0, 1.0), ms=(5.0, 20.0), q=(1.3, 3.0))[:n]
    rip = cracks(dur, rng, 30.0, lo=650.0, hi=2800.0, sigma=0.8, density=np.clip(tooth, 0.0, 1.0), ms=(3.0, 12.0), ring=0.0)[:n]
    x = mix(0.8 * norm(chew), 0.22 * norm(rip), bed(rollers, -16.0))
    at = float(rng.uniform(0.3, 0.7))
    piece = ring_of(0.2, part_modes("recycler.scrap", **RECYCLER_SCRAP, damp=0.4), rng)
    hit = blow_of(rng, 0.09, ((180.0, 620.0, 0.04, 1.0), (620.0, 2000.0, 0.02, 0.6)), 0.006, tilt=-2.4)
    place(x, hit, at, 0.3)
    place(x, norm(piece), at + 0.001, 0.2)
    x = boxed(x, rng, 210.0, 760.0, count=3, q=(2.0, 3.8), amount=0.22, cut=4200.0)
    x = fade(lp(hp(x, 100.0), 4000.0, 3), 0.06, 0.26)
    return room(x, rng, 0.2, 0.08, tone=3200.0)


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


def electric_furnace_run(rng, v):
    """Heating coils at work: hot air moving, soft, the metal ticking as it swells - no hum in it."""
    dur = 1.9
    n = n_of(dur)
    air = bp(colored(n, rng, -3), 250, 2200) * wobble(n, rng, 1.2, 0.8, 1.0) * wobble(n, rng, 9.0, 0.85, 1.0)
    x = bed(air, -18)
    at = rng.uniform(0.15, 0.5)
    for k in range(3 + v % 3):
        f = float(rng.uniform(2200, 4200))
        tick = norm(ring_of(0.08, dense_modes(rng, f, f * 2.2, 5, 0.035, 0.015), rng))  # the metal's own small ping
        place(x, tick, at, rng.uniform(0.1, 0.22))
        place(x, norm(burst(0.03, rng, ((f * 0.5, f * 2.0, 0.005, 1.0),))), at, 0.1)
        at += rng.uniform(0.18, 0.55)
    return fade(lp(hp(x, 180), 5000), 0.3, 0.6)


def laser_run(rng, v):
    """A beam held on: a thin, steady whine with a shimmer in it, the air singeing."""
    dur = 1.6
    n = n_of(dur)
    f0 = 740.0  # the same in every variant
    whine = harmonics(n, rng, f0, [1.0, 0.5, 0.33, 0.12], width=0.006, beat=0.0045, twin=0.3, steady=0.7)
    singe = hp(white(n, rng), 4500) * wobble(n, rng, 26.0, 0.0, 1.0) ** 2
    x = bed(whine, -14) * wobble(n, rng, 2.0, 0.85, 1.0) * wobble(n, rng, 11.0, 0.85, 1.0) + bed(singe, -36)
    return fade(lp(x, 6500), 0.2, 0.5)


def retort_run(rng, v):
    """A sealed iron vessel over its fire: the boil heard through the wall, dull and close; the fire under it."""
    dur = 1.9
    n = n_of(dur)
    bub = boil(dur, rng, 75, 260, 1300, sigma=0.6, density=wobble(n, rng, 2.5, 0.4, 1.0), splash=0.15)[:n]
    roil = bp(colored(n, rng, -3), 200, 1800) * wobble(n, rng, 6.0, 0.4, 1.0)
    inside = lp(mix(norm(bub), bed(roil, -22)), 1700, 4)
    inside = inside + 0.5 * reson_bank(inside, [(330 * (1 + rng.uniform(-0.04, 0.04)), 5.0, 1.0), (720, 4.0, 0.6)])
    fire = crackles(dur, rng, 7, 800, 4000, sigma=0.9)[:n]
    x = fade(mix(norm(inside), 0.14 * norm(fire)), 0.12, 0.4)
    return room(x, rng, 0.18, 0.07)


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


DISTILLER_FLASK = part_modes("distiller.flask", 1300.0, 4600.0, 26, 1.0, 1.0, -1.2)
DISTILLER_RECV = dict(lo=1900.0, hi=5400.0, count=32, t60_lo=0.065, t60_hi=0.02, tilt=-1.4)


def distiller_run(rng, v):
    """Glassware at work: a round boil in the flask, each bubble with its speck of spray, the flask's glass
    answering faintly, a drop falling into the receiver. Bare sine bubbles and a sweeping drop were a cartoon's
    pop (the review of 2026-12-02); the user, hearing the first remake: a boil should bubble lower, and something
    like sand was mixed in - so 430 Hz to 1.75 kHz, and no wash of noise under it. Lower still, with no spray, it
    is a stomach rumbling to the judges."""
    dur = 1.52
    n = n_of(dur)
    surge = slow_curve(n, rng, 2.6, 0.45, 1.0)
    simmer = boil(dur, rng, 60.0, 430.0, 1750.0, sigma=0.55, density=surge, splash=0.18, rise=0.07)[:n]
    glass = reson_bank(simmer, [(f, 7.5, a) for f, _, a in DISTILLER_FLASK])
    x = mix(0.9 * norm(simmer), 0.12 * norm(glass))
    at = float(rng.uniform(0.24, 0.42))
    for _ in range(2 + v % 2):
        if at < dur - 0.26:
            drop = bubble(rng, float(rng.uniform(820.0, 1250.0)), rise=0.1)
            recv = ring_of(0.08, part_modes("distiller.receiver", **DISTILLER_RECV), rng)
            place(x, norm(drop), at + 0.003, 0.3)
            place(x, norm(recv), at + 0.001, 0.06)
        at += float(rng.uniform(0.36, 0.52))
    x = fade(lp(hp(x, 180.0), 4600.0, 3), 0.1, 0.35)
    return room(x, rng, 0.16, 0.06, tone=3800.0)


def electrolytic_cell_run(rng, v):
    """Gas coming off the plates: a fine fizz like soda water, a bigger bubble breaking through it now and then."""
    dur = 1.45
    n = n_of(dur)
    grain_ = wobble(n, rng, 55.0, 0.35, 1.0) * wobble(n, rng, 4.0, 0.6, 1.0)  # the fizz is made of specks, never even
    fizz = bp(colored(n, rng, -2), 1800, 6000) * grain_
    specks = cracks(dur, rng, 90, 2500, 6000, sigma=0.6, ms=(0.4, 1.5), ring=0.0)[:n]
    big = breathy_boil(dur, rng, 4, 450, 900, sigma=0.4, splash=0.5, breath=0.5)[:n]
    x = fade(mix(bed(fizz, -19), 0.3 * norm(specks), 0.35 * norm(big)), 0.1, 0.38)
    return room(lp(x, 6500), rng, 0.15, 0.06, tone=5000)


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


def ventilation_fan_run(rng, v):
    """A fan: the air through its blades, soft and even - a sigh of air, nothing heavy under it."""
    dur = 1.9
    n = n_of(dur)
    t = np.arange(n) / SR
    turns = 23.0  # turns a second, the same in every variant; four blades
    rush = bp(colored(n, rng, -3), 400, 3200) * (1 + 0.15 * np.sin(2 * np.pi * turns * 4 * t + wobble(n, rng, 2.0)))
    x = bed(rush, -17) * wobble(n, rng, 1.5, 0.85, 1.0)
    return fade(lp(hp(x, 250), 4500, 4), 0.25, 0.5)


PRESS_LEVER = dict(lo=500.0, hi=4400.0, count=72, t60_lo=0.14, t60_hi=0.045, tilt=-1.05)
PRESS_BED = dict(lo=210.0, hi=3800.0, count=100, t60_lo=0.34, t60_hi=0.10, tilt=-1.15)


def printing_press_run(rng, v):
    """A platen press: the lever thrown, the cast-iron platen landing on the bed, the sheet drawn off, the lever
    home. The bed is dense iron with dull weight under it, and the lever's own ring is kept small: on a drum's
    thud and a wood knock it was a box being knocked (the review of 2026-12-02), and a thin bright lever is a tin
    can."""
    x = np.zeros(n_of(0.92))
    place(x, blow_of(rng, 0.055, ((320.0, 1400.0, 0.02, 1.0), (1400.0, 3600.0, 0.009, 0.4)), 0.002, tilt=-2.0), 0.0, 0.3)
    place(x, norm(ring_of(0.16, part_modes("printing_press.lever", **PRESS_LEVER, damp=0.7), rng)), 0.001, 0.15)
    hit_at = 0.105 + float(rng.uniform(-0.008, 0.008))
    bed_ring = ring_of(0.6, part_modes("printing_press.bed", **PRESS_BED), rng)
    bed_blow = blow_of(rng, 0.16, ((100.0, 320.0, 0.085, 1.0), (320.0, 1400.0, 0.04, 0.85), (1400.0, 3600.0, 0.015, 0.3)), 0.005, tilt=-2.4)
    bed_weight = thud(0.24, rng, f=80.0, t60=0.11, tone=0.0, top=1200.0)
    place(x, bed_blow, hit_at, 0.66)
    place(x, norm(bed_ring), hit_at + 0.002, 1.0)
    place(x, norm(bed_weight), hit_at, 0.6)
    n_sh = n_of(0.26)
    sheet = bp(colored(n_sh + 64, rng, -1.8)[64:], 1300.0, 4000.0) * env_points(n_sh, [(0.0, 0.0), (0.06, 1.0), (0.17, 0.55), (0.26, 0.0)]) * wobble(n_sh, rng, 34.0, 0.45, 1.0)
    place(x, norm(sheet), 0.34 + float(rng.uniform(-0.02, 0.02)), 0.15)
    home_at = 0.62 + float(rng.uniform(-0.02, 0.02))
    place(x, blow_of(rng, 0.055, ((280.0, 1200.0, 0.02, 1.0), (1200.0, 3200.0, 0.008, 0.35)), 0.002, tilt=-2.2), home_at, 0.26)
    place(x, norm(ring_of(0.3, part_modes("printing_press.bed", **PRESS_BED, damp=0.55), rng)), home_at + 0.002, 0.3)
    x = lp(hp(x, 65.0), 4400.0, 3)
    return room(x, rng, 0.22, 0.1, tone=3400.0)


# ------------------------------------------------------------------ hand work, the kitchen and small things

def rice_polisher_turn(rng, v):
    """Grain rubbing on grain: a short dry rustle (a fifth of a second - a Motor turns it every half second)."""
    dur = 0.2
    n = n_of(dur)
    shape = env_points(n, [(0, 0), (0.025, 1.0), (0.09, 0.6), (0.2, 0.0)])
    grains = crackles(dur, rng, 520, 2400, 8000, sigma=0.6, density=shape, ms=(0.25, 1.2))[:n]
    rub = bp(white(n, rng), 2200, 7200) * shape * wobble(n, rng, 45.0, 0.5, 1.0)
    return hp(mix(norm(grains), bed(rub, -22)), 900)


def hand_quern_turn(rng, v):
    """A millstone taken round on its bed: grains of grit that knock, between 300 Hz and 1.7 kHz, on at once and
    off at once, the rub under them only faint. All above 1 kHz it was sandpaper, a stiff brush (the review of
    2026-12-02); as a band of low noise that swells and dies it was an explosion to the judges, in every variant."""
    dur = 0.62
    n = n_of(dur)
    shape = env_points(n, [(0.0, 0.0), (0.03, 1.0), (0.45, 0.9), (0.56, 0.5), (0.62, 0.0)])
    rub = bp(colored(n, rng, -3.5), 300.0, 1500.0) * shape * wobble(n, rng, 22.0, 0.3, 1.0)
    grind = crunches(dur, rng, 55.0, f_lo=300.0, f_hi=1700.0, sigma=0.7, density=np.clip(shape, 0.0, 1.0), ms=(6.0, 25.0), q=(1.2, 3.0))[:n]
    x = mix(bed(rub, -31.0), norm(grind))
    x = fade(lp(hp(x, 200.0), 3000.0, 3), 0.008, 0.06)
    return room(x, rng, 0.14, 0.06, tone=2600.0)


def oil_press_turn(rng, v):
    """The press screwed down a turn: seeds giving under it, hull by hull - the hulls' dry cracks in front, and
    under them grains of a lower crunch, on at once and off at once. The cracks alone were crisps, twigs (the
    review of 2026-12-02); a low dense cake swelling in under them is an explosion to the judges. No creak."""
    dur = 0.5
    n = n_of(dur)
    shape = env_points(n, [(0.0, 0.0), (0.02, 1.0), (0.3, 0.9), (0.42, 0.5), (0.5, 0.0)])
    hulls = cracks(dur, rng, 28.0, lo=800.0, hi=4500.0, sigma=0.9, density=np.clip(shape, 0.0, 1.0), ms=(4.0, 20.0), ring=0.0)[:n]
    husks = cracks(dur, rng, 100.0, lo=1300.0, hi=5000.0, sigma=0.6, density=np.clip(shape, 0.0, 1.0), ms=(0.6, 3.0), ring=0.0)[:n]
    cake = crunches(dur, rng, 45.0, f_lo=420.0, f_hi=1700.0, sigma=0.7, density=np.clip(shape, 0.0, 1.0), ms=(6.0, 18.0), q=(1.2, 2.6))[:n]
    x = mix(norm(hulls), 0.28 * norm(husks), 0.45 * norm(cake))
    x = fade(lp(hp(x, 250.0), 5500.0, 3), 0.006, 0.06)
    return room(x, rng, 0.14, 0.06, tone=3400.0)


def iron_pot_fry(rng, v):
    """Hot oil: the fat spitting and popping, never evenly, a low seethe under it."""
    dur = 1.7
    n = n_of(dur)
    fits = wobble(n, rng, 5.0, 0.3, 1.0) * wobble(n, rng, 17.0, 0.6, 1.0)
    pops = cracks(dur, rng, 34, 1200, 5000, sigma=0.9, density=fits, ms=(1.2, 6), ring=0.15)[:n]
    fine = cracks(dur, rng, 160, 2000, 6000, sigma=0.7, density=fits, ms=(0.4, 1.8), ring=0.0)[:n]
    seethe = bp(colored(n, rng, -2), 1500, 5000) * fits
    x = fade(mix(norm(pops), 0.5 * norm(fine), bed(seethe, -31)), 0.1, 0.4)
    return room(lp(x, 6500), rng, 0.14, 0.05, tone=5000)


def iron_pot_boil(rng, v):
    """A pot on the boil: bubbles rolling up and breaking at the top, round and close in the iron."""
    dur = 1.7
    n = n_of(dur)
    roll = boil(dur, rng, 70, 380, 2300, sigma=0.6, density=wobble(n, rng, 3.0, 0.4, 1.0), splash=0.35)[:n]
    pot = roll + 0.4 * reson_bank(roll, [(float(rng.uniform(520, 600)), 4.0, 1.0), (float(rng.uniform(980, 1080)), 4.0, 0.5)])
    steam = hp(white(n, rng), 4000) * wobble(n, rng, 2.0, 0.3, 1.0)
    x = fade(mix(norm(pot), bed(steam, -40)), 0.1, 0.4)
    return room(lp(x, 7000), rng, 0.14, 0.06)


def grill_sizzle(rng, v):
    """Fat falling on the coals: it spits, flares into a soft hiss and crackles on."""
    dur = 1.5
    n = n_of(dur)
    x = np.zeros(n)
    at = rng.uniform(0.0, 0.08)
    for k in range(2 + v % 2):
        m = n_of(0.8)
        flare = env_points(m, [(0, 0), (0.06, 1.0), (0.25, 0.45), (0.8, 0.0)]) * wobble(m, rng, 24.0, 0.3, 1.0)
        place(x, bed(bp(colored(m, rng, -2), 1500, 5000) * flare, -21), at, (1.0, 0.6, 0.75)[k])
        place(x, norm(cracks(0.5, rng, 40, 1500, 5000, sigma=0.8, ms=(0.8, 4), ring=0.1)), at, 0.5 * (1.0, 0.6, 0.75)[k])
        at += rng.uniform(0.3, 0.5)
    x = fade(x, 0.02, 0.35)
    return room(lp(x, 6500), rng, 0.14, 0.05, tone=5000)


def repair_box_mend(rng, v):
    """A small hammer on a small anvil: two or three light taps."""
    x = np.zeros(n_of(0.6))
    f0 = float(rng.uniform(1750, 2050))
    at = 0.0
    for k in range(2 + v % 2):
        tap = strike(0.22, modes(f0 * (1 + rng.uniform(-0.012, 0.012)), 0.13, BAR, 4, rng, bright=0.6, damp=0.6), rng, 0.6, 1.2, 7500)
        low = reson(click(rng, 2.0, 1500), 520, 3.0)
        place(x, norm(tap), at, (1.0, 0.6, 0.8)[k])
        place(x, norm(low), at, 0.25 * (1.0, 0.6, 0.8)[k])
        at += rng.uniform(0.13, 0.17)
    return room(x, rng, 0.2, 0.08)


def repair_box_done(rng, v):
    """Done: one clear, light ring of the anvil, heard across a workshop."""
    f0 = float(rng.uniform(1560, 1640))
    ring = strike(1.1, modes(f0, 0.95, BAR, 4, rng, bright=0.6, damp=0.8), rng, 0.5, 1.2, 8000)
    twin = modal(1.1, [(f0 * 1.004, 0.9, 0.5)])  # a hair off: the ring beats slowly, as a real one does
    x = norm(ring) + 0.3 * twin
    place(x, norm(reson(click(rng, 2.0, 1500), 480, 3.0)), 0.0, 0.3)
    return room(x, rng, 0.25, 0.1)


def dice_roll(rng, v):
    """A die thrown on a table: it skips, each bounce sooner and softer, and rattles to rest."""
    x = np.zeros(n_of(0.62))
    at, gap, gain = 0.0, rng.uniform(0.1, 0.13), 1.0
    for k in range(7):
        f = float(rng.uniform(1000, 1500))
        knock = strike(0.05, [(f, 0.02, 1.0), (f * rng.uniform(1.8, 2.3), 0.013, 0.6), (f * rng.uniform(3.0, 3.6), 0.008, 0.3)], rng, 0.8, 0.8, 5500)
        table = reson(click(rng, 1.5, 1200), float(rng.uniform(210, 270)), 3.5)
        place(x, norm(knock), at, gain)
        place(x, norm(table), at, 0.4 * gain)
        at += gap
        gap *= rng.uniform(0.6, 0.72)
        gain *= rng.uniform(0.68, 0.8)
        if gap < 0.012:
            break
    return room(x, rng, 0.15, 0.06)


def camera_shutter(rng, v):
    """A brass camera's shutter: the release, the blades running across, and shut with a clack."""
    x = np.zeros(n_of(0.3))
    release = burst(0.03, rng, ((1500.0, 6500.0, 0.006, 1.0), (500.0, 1500.0, 0.01, 0.6)))
    gap = 0.05 + rng.uniform(-0.006, 0.006)
    n = n_of(gap)
    blades = bp(white(n, rng), 2500, 9000) * env_points(n, [(0, 0.2), (gap * 0.5, 1.0), (gap, 0.3)]) * wobble(n, rng, 300.0, 0.4, 1.0)
    shut = burst(0.08, rng, ((350.0, 1300.0, 0.022, 1.0), (1300.0, 5000.0, 0.014, 0.9), (5000.0, 10000.0, 0.006, 0.4)))
    spring = ring_of(0.08, dense_modes(rng, 2500.0, 7000.0, 8, 0.04, 0.015), rng)
    place(x, norm(release), 0.0, 0.6)
    place(x, norm(blades), 0.004, 0.22)
    place(x, norm(shut), gap, 1.0)
    place(x, norm(spring), gap + 0.004, 0.08)
    return room(x, rng, 0.12, 0.05, tone=5000)


def wrench_turn(rng, v):
    """A ratchet wrench taken round: its pawl over a few teeth, the last one seating."""
    x = np.zeros(n_of(0.36))
    at, count = 0.0, 4 + v % 2
    for k in range(count):
        last = k == count - 1
        tooth = burst(0.04, rng, ((1800.0, 7500.0, 0.008, 1.0), (700.0, 1800.0, 0.012, 0.7 if last else 0.4)))
        ping = ring_of(0.05, dense_modes(rng, 2200.0, 6000.0, 6, 0.03, 0.012), rng)
        place(x, norm(tooth), at, 1.0 if last else rng.uniform(0.5, 0.7))
        place(x, norm(ping), at, 0.2)
        at += rng.uniform(0.042, 0.052) * (1.0 + 0.1 * k)
    return room(x, rng, 0.12, 0.05, tone=5000)


def oil_can_squirt(rng, v):
    """A thumb oiler: its tin bottom pressed in and springing back - pok, pok - a drop of oil out of the spout."""
    x = np.zeros(n_of(0.32))
    f = float(rng.uniform(640, 760))
    for k, (at, up) in enumerate(((0.0, 1.0), (0.105 + rng.uniform(-0.01, 0.01), 1.22))):
        tin = strike(0.12, modes(f * up, 0.055, PLATE, 5, rng, bright=0.7, damp=0.5), rng, 0.5, 1.5, 5000)
        place(x, norm(tin), at, 1.0 if k == 0 else 0.75)
    n = n_of(0.05)
    drop = bp(white(n, rng), 2500, 6500) * env_points(n, [(0, 0), (0.008, 1.0), (0.05, 0.0)])
    place(x, norm(drop), 0.012, 0.1)
    return room(x, rng, 0.12, 0.05)


def motor_run(rng, v):
    """A workshop's motor running, three seconds that go round (a loop made whole): four soft pushes a turn run
    together into a low hum that is plainly something turning, the rotor's slots singing faintly over it, the cooling
    fan's air. The hum is at 86.7 Hz, four times the shaft's 21.7 turns a second - clear of the mains' 100 and 120.

    The one the user picked by ear, 2026-11-12, of five on a listening page (D, 「工場のモーターの低いうなり」), over
    whirrs that the judges had found more motor-like: so it is drawn from the random source that candidate was drawn
    from, not this event's own - the same bars, the same roughness, the sound that was heard."""
    rng = sfx.rng_for(MODID, "motor_loop", "hum")
    loop = Loop(3.0)
    lead = loop.lead(rng)
    shaft = 21.667
    push = loop.pulses(rng, shaft, (1.0, 0.86, 0.95, 0.8), lead, jitter=0.02, rough=0.08, lo=60, hi=1500, tilt=-7.0)
    push = loop.body(push, ((173.0, 3.0, 1.0), (410.0, 4.0, 0.7), (930.0, 5.0, 0.35)), dry=0.5)
    slots = loop.pulses(rng, shaft, rng.uniform(0.55, 1.0, 28), lead, jitter=0.03, rough=0.1, lo=500, hi=2500, tilt=-6.0)
    air = (loop.noise(rng, 250, 1800, tilt=-4.5) * loop.turn(rng, shaft * 5, lead, 0.25)
           * loop.slow(rng, ((1, 1.0), (3, 0.6), (4, 0.4)), 0.85, 1.0))
    x = rmsn(push) + bed(slots, -19) + bed(air, -14)
    return loop.room(loop.keep(x, 50, 3800), rng)


def wheel_clatter(rng, roll_db=None):
    """A toothed wheel taking its belt, as a small clatter that goes on: one wheel, one voice - three small clacks to a
    tooth's time (11.5 a second), all of a kind, never quite even - made whole over eight teeth (Loop). roll_db: the
    wheel's low turning under them, that far below the clacks. What the judges taught: two voices by turns (a clack in,
    a duller one out) are a horse's hooves; all of a kind they are a ratchet, a clock, and with the low turning under
    them gears."""
    loop = Loop(8 * 0.26)  # 0.26 s a tooth, as its knocks came when it was a phrase
    lead = loop.lead(rng, 0.006)
    x = loop.pulses(rng, 1.0 / 0.26, (1.0, 0.8, 0.9), lead, jitter=0.05, rough=0.25, lo=500.0, hi=2400.0, tilt=-2.0)
    x = loop.body(x, ((1050.0, 9.0, 1.0), (1700.0, 10.0, 0.6), (2500.0, 9.0, 0.3)), dry=0.4)
    if roll_db is not None:
        roll = loop.noise(rng, 150.0, 700.0, tilt=-4.0) * loop.slow(rng, ((3, 1.0), (5, 0.6)), 0.7, 1.0)
        x = mix(bed(x, -18), bed(roll, -18 + roll_db))
    return loop.room(loop.keep(x, 250.0, 4000.0), rng, 0.14, 0.05)


def drive_wheel_turn(rng, v):
    """A Drive Wheel turning (played round and round while it turns, faded in and out by client/WheelClatter): a small
    clatter and nothing else. It was a phrase heard now and then - the belt's seam knocking over the rim, the belt's
    dry rub between, koto, shu, koto - and the rub was 「サッサッサッサッ」 to the user playing (2026-11-15: 「ちょっと変」; the
    judges heard sandpaper and a broom in it). Of two tries without the rub, knocks alone and a low rolling, they said
    what it should be: 「小さなカタカタがずっと鳴ってるイメージ」. Of the two made for that they took this, the clatter alone
    (a), over the one with the wheel's low turning under it (b: wheel_clatter(rng of (.., "b", 0), roll_db=-10)), and
    asked for it a little quieter (「もう少し音が小さめでもいいかも」: 0.18 in the table became 0.12). From the seed it was
    heard with."""
    return wheel_clatter(sfx.rng_for(MODID, "block.drive_wheel.turn", "a", 0))


def spawner_controller_run(rng, v):
    """Something not quite of this world at work: a soft, clear chord of air that swells, wavers and goes - no buzz."""
    dur = 1.9
    n = n_of(dur)
    notes = [(196.0, 1.0), (293.7, 0.8), (440.0, 0.6), (587.3, 0.35)]  # open fifths: neither glad nor sad; the same in every variant
    chord = air_chord(n, rng, notes)
    breath = bp(colored(n, rng, -3), 400, 2500) * wobble(n, rng, 0.7, 0.3, 1.0)
    shape = env_points(n, [(0, 0), (0.5, 1.0), (1.0, 0.8), (1.9, 0.0)])
    x = (bed(chord, -16) + bed(breath, -33)) * shape
    return room(lp(x, 3500), rng, 0.6, 0.25, tone=3000)


# ------------------------------------------------------------------ a machine stopping, its bell, and small things about the house

MACHINE_CONTACTOR = dict(lo=550.0, hi=4200.0, count=64, t60_lo=0.08, t60_hi=0.03, tilt=-1.1)
MACHINE_CASE = dict(lo=210.0, hi=3200.0, count=96, t60_lo=0.32, t60_hi=0.10, tilt=-1.25)
MACHINE_DRIVE = dict(lo=300.0, hi=2800.0, count=80, t60_lo=0.20, t60_hi=0.065, tilt=-1.3)


def machine_stop(rng, v):
    """A machine come to a stop: its contactor dropping out, then two dull clunks inside its steel case, the
    second lower, softer and late. One case and one drive, the same modes at both clunks and in every variant:
    drawn anew each time, a dozen modes dying in a tenth of a second, it was a knock on a wooden box (the review
    of 2026-12-02). Nothing rings and nothing beeps."""
    x = np.zeros(n_of(0.55))
    ct_blow = blow_of(rng, 0.045, ((240.0, 720.0, 0.022, 0.75), (720.0, 2400.0, 0.014, 1.0), (2400.0, 4600.0, 0.006, 0.35)), 0.0008, tilt=-1.9)
    ct_ring = ring_of(0.11, part_modes("machine.contactor", **MACHINE_CONTACTOR), rng)
    place(x, ct_blow, 0.0, 0.48)
    place(x, norm(ct_ring), 0.001, 0.32)
    at = 0.09 + float(rng.uniform(-0.008, 0.008))
    for gap_f, damp, gain, cut, f_thud in ((0.15, 0.92, 1.0, 3800.0, 92.0), (0.0, 0.78, 0.58, 2400.0, 76.0)):
        knock = blow_of(rng, 0.18, ((130.0, 480.0, 0.075, 1.0), (480.0, 1650.0, 0.032, 0.75), (1650.0, 3600.0, 0.012, 0.25)), 0.0025, tilt=-2.4)
        case = ring_of(0.34, part_modes("machine.case", **MACHINE_CASE, damp=damp), rng)
        drive = ring_of(0.24, part_modes("machine.drive", **MACHINE_DRIVE, damp=damp), rng)
        clunk = np.zeros(n_of(0.36))
        place(clunk, knock, 0.0, 0.72)
        place(clunk, norm(case), 0.0, 0.78)
        place(clunk, norm(drive), 0.0, 0.42)
        place(x, norm(lp(clunk, cut, 2)), at, gain)
        place(x, norm(thud(0.18, rng, f=f_thud, t60=0.09, tone=0.0, top=1000.0)), at, 0.34 * gain)
        at += gap_f * (1.0 + float(rng.uniform(-0.06, 0.06)))
    n_air = n_of(0.12)
    air = bp(colored(n_air + 64, rng, -4.0)[64:], 600.0, 2200.0) * env_points(n_air, [(0.0, 0.0), (0.015, 1.0), (0.12, 0.0)]) ** 2
    place(x, bed(air, -33.0), 0.02)
    x = lp(hp(x, 70.0), 4200.0, 3)
    return room(x, rng, 0.18, 0.07, tone=3000.0)


def machine_bell_ring(rng, v):
    """A small electric bell on a machine's side: its hammer trembling on a steel gong for most of a second, the gong
    ringing out after. The same bell at every ring - the gong's notes are fixed - only the hammer's dance differs."""
    dur = 1.5
    f0 = 1510.0
    gong = [(f0, 0.55, 1.0), (f0 * 1.0035, 0.5, 0.6),  # a pair a hair apart, as a real gong's are: it beats
            (f0 * 2.32, 0.4, 0.7), (f0 * 2.335, 0.36, 0.35), (f0 * 3.9, 0.26, 0.3), (f0 * 5.75, 0.16, 0.1)]
    cast = sfx.rng_for(MODID, "machine_bell", "gong")  # the many small modes of the casting: this bell's, every time
    gong += [(f, t60, a * 0.2) for f, t60, a in dense_modes(cast, 2600.0, 9000.0, 14, 0.2, 0.06, tilt=-3.0)]
    x = np.zeros(n_of(dur))
    at, until = 0.0, 0.7 + 0.05 * (v % 3)
    while at < until:
        blow = rng.uniform(0.7, 1.0) * (0.6 if at < 0.03 else 1.0)  # the first touch is the lightest
        place(x, ring_of(dur - at, gong, rng), at, blow)
        place(x, click(rng, 0.8, 9000.0, 1500.0), at, 0.5 * blow)  # the hammer's own tick
        at += (1.0 / 23.0) * (1 + rng.uniform(-0.07, 0.07))
    return room(lp(x, 9000), rng, 0.3, 0.1, tone=5000)


def sorter_sort(rng, v):
    """A sorter's gate letting one thing through: a light flap falling shut, and its small bounce."""
    x = np.zeros(n_of(0.14))
    flap = burst(0.05, rng, ((500.0, 1900.0, 0.016, 1.0), (1900.0, 5200.0, 0.007, 0.5), (220.0, 500.0, 0.022, 0.4)), attack=0.0008)
    place(x, norm(flap), 0.0, 1.0)
    bounce = burst(0.03, rng, ((700.0, 2600.0, 0.009, 1.0), (2600.0, 6000.0, 0.005, 0.4)))
    place(x, norm(bounce), rng.uniform(0.028, 0.04), rng.uniform(0.22, 0.34))
    return room(x, rng, 0.1, 0.04)


def seat_sit(rng, v):
    """Sitting down on a wooden seat: cloth brushing it, the weight landing dull and soft, a leg settling on the
    floor. No creak in it. (The cloth is kept faint and smooth: louder, or fluttering, it was a zip or a scrape to
    our judges, and the landing without the seat's own wood in it something ruder.)"""
    x = np.zeros(n_of(0.42))
    n = n_of(0.1)
    cloth = bp(colored(n + 64, rng, -3)[64:], 500, 2500) * env_points(n, [(0, 0), (0.045, 1.0), (0.1, 0.0)]) ** 1.5
    place(x, bed(cloth, -27), 0.0)
    at = 0.05 + rng.uniform(-0.005, 0.005)
    land = burst(0.22, rng, ((110.0, 400.0, 0.085, 1.0), (400.0, 1500.0, 0.035, 0.5), (1500.0, 5000.0, 0.012, 0.12)), attack=0.003)
    place(x, norm(land), at, 1.0)
    place(x, norm(burst(0.08, rng, WOOD)), at + 0.004, 0.22)  # the seat's boards answering
    place(x, norm(burst(0.06, rng, WOOD)), at + 0.14 + rng.uniform(-0.02, 0.03), rng.uniform(0.14, 0.22))
    return room(x, rng, 0.15, 0.06)


# ------------------------------------------------------------------ the kitchen's handling, a switch, the wand, the Magnet
# (the user, 2026-11-14, of the sound audit: a borrowed vanilla sound reads as corner-cutting even where it is natural)
# Small things struck, set down and taken up: each a noise burst with the thing's own dense, short modes under it - a
# few clean partials were an instrument to the judges, a ping a bubble. What a thing is made of is the same at every
# sound of it (its modes are drawn once, from its own name); only the touch differs.

def pot_iron(t60=0.3):
    """The Iron Pot's rim: thick cast iron, dull, its ring short."""
    return dense_modes(sfx.rng_for(MODID, "iron_pot", "rim"), 620.0, 4200.0, 16, t60, t60 * 0.22, tilt=-2.0)


def iron_pot_done(rng, v):
    """Done: a ladle knocked twice on the pot's rim, as a cook knocks it off - thick iron, the second knock the softer."""
    x = np.zeros(n_of(0.75))
    at = 0.0
    for k in range(2):
        gain = (1.0, 0.7)[k]
        knock = burst(0.08, rng, ((300.0, 900.0, 0.03, 1.0), (900.0, 3200.0, 0.014, 0.7), (3200.0, 7000.0, 0.006, 0.25)), attack=0.0006)
        place(x, norm(knock), at, 0.8 * gain)
        place(x, norm(ring_of(0.55, pot_iron(), rng)), at, 0.55 * gain)
        at += rng.uniform(0.16, 0.2)
    return room(lp(x, 8000), rng, 0.2, 0.08)


def iron_pot_add(rng, v):
    """Something set into a pot or pan with nothing in it to splash or spit: it lands soft and damp, the iron answering faintly."""
    x = np.zeros(n_of(0.3))
    land = burst(0.14, rng, ((140.0, 520.0, 0.05, 1.0), (520.0, 1700.0, 0.022, 0.5), (1700.0, 5000.0, 0.008, 0.12)), attack=0.002)
    place(x, norm(land), 0.0, 1.0)
    place(x, norm(ring_of(0.25, pot_iron(0.12), rng)), 0.003, 0.18)
    return room(x, rng, 0.14, 0.06)


def iron_pot_plop(rng, v):
    """Dropped into the pot's water: the splash, the hollow plop under it, a drop or two falling back."""
    x = np.zeros(n_of(0.5))
    splash = burst(0.09, rng, ((700.0, 2600.0, 0.03, 1.0), (2600.0, 7000.0, 0.014, 0.5)), attack=0.002)
    place(x, norm(splash), 0.0, 0.5)
    place(x, norm(bubble(rng, float(rng.uniform(330, 420)), rise=0.35)), 0.012, 1.0)
    for _ in range(2 + v % 2):
        place(x, norm(bubble(rng, float(rng.uniform(700, 1400)), rise=0.2)), rng.uniform(0.06, 0.22), rng.uniform(0.15, 0.3))
    return room(lp(x, 7000), rng, 0.14, 0.06)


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


def iron_pot_serve(rng, v):
    """Served: a ladleful poured into a bowl - a short run of soft glugs, settling. (The user, 2026-11-15, took a bottle
    filling over a ladle knocked on the rim and the dish set down: what is poured is what they hear in it.)"""
    dur = 0.55
    n = n_of(dur)
    flow = env_points(n, [(0, 0.3), (0.05, 1.0), (0.3, 0.7), (0.45, 0.25), (dur, 0.0)])
    glug = boil(dur, rng, 30, 300, 1000, sigma=0.5, density=flow, splash=0.3, rise=0.2)[:n]
    trickle = bp(colored(n, rng, -2), 1800, 5500) * flow * wobble(n, rng, 14.0, 0.5, 1.0)
    x = fade(mix(norm(glug), bed(trickle, -33)), 0.01, 0.2)
    return room(lp(x, 6000), rng, 0.14, 0.06)


def plate_clink(rng, v):
    """A glazed plate set down on a table: the clack of its foot, its rim rocking down after, the wood under it."""
    x = np.zeros(n_of(0.3))
    body = dense_modes(sfx.rng_for(MODID, "plate", "body"), 1500.0, 8000.0, 18, 0.11, 0.035, tilt=-2.5)
    clack = burst(0.05, rng, ((900.0, 3200.0, 0.012, 1.0), (3200.0, 8000.0, 0.006, 0.6), (250.0, 900.0, 0.02, 0.5)), attack=0.0005)
    place(x, norm(clack), 0.0, 0.8)
    place(x, norm(ring_of(0.25, body, rng)), 0.0, 0.5)
    rock = rng.uniform(0.035, 0.06)
    place(x, norm(burst(0.03, rng, ((1200.0, 4000.0, 0.008, 1.0), (4000.0, 8000.0, 0.004, 0.5)))), rock, rng.uniform(0.2, 0.32))
    place(x, norm(ring_of(0.2, body, rng)), rock, 0.14)
    place(x, norm(burst(0.07, rng, WOOD)), 0.002, 0.18)
    return room(x, rng, 0.14, 0.05)


def tray_knock(rng, v):
    """Wood set on wood - a tray, a wooden bowl: one hollow knock and its small settling."""
    x = np.zeros(n_of(0.32))
    knock = burst(0.14, rng, WOOD, attack=0.0008)
    place(x, norm(knock), 0.0, 1.0)
    hollow = reson_bank(knock, [(float(rng.uniform(380, 460)), 6.0, 1.0), (float(rng.uniform(760, 900)), 5.0, 0.5)])
    place(x, norm(hollow), 0.0, 0.35)
    place(x, norm(burst(0.06, rng, WOOD)), rng.uniform(0.05, 0.08), rng.uniform(0.18, 0.28))
    return room(x, rng, 0.15, 0.06)


def tray_dough(rng, v):
    """Dough set down on a board: it gives as it lands - a soft, short pat and the breath of air pressed out of it,
    nothing hard in it and nothing deep. (The user, 2026-11-15, of a firmer pat with the board answering: 「もう少し
    柔らかいイメージで作り直して」. Made slow and low it was a far-off bang to our judges: softness is in the breath.)"""
    x = np.zeros(n_of(0.3))
    pat = burst(0.12, rng, ((150.0, 420.0, 0.04, 1.0), (420.0, 1100.0, 0.024, 0.5), (1100.0, 2200.0, 0.01, 0.1)), attack=0.012)
    place(x, norm(pat), 0.0, 0.8)
    n = n_of(0.14)
    puff = bp(colored(n + 64, rng, -4)[64:], 300, 1100) * env_points(n, [(0, 0), (0.03, 1.0), (0.08, 0.4), (0.14, 0.0)]) ** 1.4
    place(x, bed(puff, -25), 0.006)
    return room(lp(x, 2400), rng, 0.12, 0.05)


def grill_place(rng, v):
    """Food laid on a cold iron grate: it lands soft, the thin bars ticking under it."""
    x = np.zeros(n_of(0.3))
    grate = dense_modes(sfx.rng_for(MODID, "grill", "bars"), 1500.0, 7000.0, 20, 0.05, 0.02, tilt=-3.0)
    land = burst(0.12, rng, ((160.0, 600.0, 0.045, 1.0), (600.0, 2000.0, 0.02, 0.5), (2000.0, 5000.0, 0.007, 0.12)), attack=0.003)
    place(x, norm(land), 0.0, 1.0)
    place(x, norm(ring_of(0.12, grate, rng)), 0.002, 0.1)  # hardly more than a tick: laid, not dropped
    return room(x, rng, 0.14, 0.05)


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


def switch_click(rng, v):
    """An electric switch thrown: the contact snapping over and its spring's small second tick, in a little case."""
    x = np.zeros(n_of(0.12))
    snap = burst(0.03, rng, ((1200.0, 4200.0, 0.007, 1.0), (4200.0, 9000.0, 0.004, 0.5), (350.0, 1200.0, 0.012, 0.4)), attack=0.0003)
    place(x, norm(snap), 0.0, 1.0)
    second = burst(0.02, rng, ((1500.0, 5000.0, 0.005, 1.0), (5000.0, 9000.0, 0.003, 0.4)))
    place(x, norm(second), rng.uniform(0.011, 0.016), rng.uniform(0.3, 0.45))
    case = dense_modes(sfx.rng_for(MODID, "switch", "case"), 900.0, 3600.0, 8, 0.05, 0.02)
    place(x, norm(ring_of(0.08, case, rng)), 0.0, 0.2)
    return room(x, rng, 0.1, 0.04)


def building_wand_mark(rng, v):
    """The wand's tip touched to a corner: one light, dry tap."""
    x = np.zeros(n_of(0.14))
    tap = burst(0.05, rng, ((500.0, 1800.0, 0.014, 1.0), (1800.0, 5200.0, 0.007, 0.6), (5200.0, 9000.0, 0.003, 0.2)), attack=0.0005)
    place(x, norm(tap), 0.0, 1.0)
    tip = dense_modes(sfx.rng_for(MODID, "wand", "tip"), 2200.0, 7000.0, 8, 0.07, 0.03)
    place(x, norm(ring_of(0.1, tip, rng)), 0.0, 0.25)
    return room(x, rng, 0.1, 0.04)


def magnet_switch(rng, v):
    """The Magnet switched: hardly a sound - a soft "fu", a breath between the lips, as its pull takes hold or lets
    go. (The user, 2026-11-15, of an iron keeper's clack: 「これも「フッ」みたいなかすかな音でいい」. With a low part
    under it, it was a door shut somewhere to our judges: it is all breath now.)"""
    n = n_of(0.22)
    breath = bp(colored(n + 64, rng, -2.5)[64:], 800, 3600) * env_points(n, [(0, 0), (0.05, 1.0), (0.11, 0.4), (0.22, 0.0)]) ** 1.3
    lips = reson(breath, float(rng.uniform(1350, 1650)), 2.0)
    x = mix(norm(breath), 0.5 * norm(lips))
    return room(lp(x, 4500), rng, 0.1, 0.04)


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


def tap_trickle(rng, rate, f_lo, f_hi, splash, rush_db, rush, depth, sigma, rise=0.2, cut=7000.0):
    """A thin stream falling a block into a pot, 2.4 s folded into a loop: small bubbles close together and steady, the
    stream's soft rush, no heavy stir under it and little spray (spray, sparse, is rain to the judges)."""
    loop, cross = 2.4, 0.3
    dur = loop + cross
    n = n_of(dur)
    plunge = boil(dur, rng, rate, f_lo, f_hi, sigma=sigma, density=wobble(n, rng, 3.0, depth, 1.0), splash=splash, rise=rise)[:n]
    flow = bp(colored(n, rng, -2), *rush) * wobble(n, rng, 14.0, 0.75, 1.0)
    return loopable(lp(mix(norm(plunge), bed(flow, rush_db)), cut), loop, cross)


def kitchen_tap_pour(rng, v):
    """A Kitchen Tap running into the pot under it (played round and round while it pours, faded in and out by
    client/TapStream): a thin, quiet stream. The first two tries were a full plunge - a hundred and more bubbles a
    second down to 500 Hz, spray, the water's low stir - and to the user a tap wide open: 「蛇口全開でダバダバ出ちゃってる
    ように聞こえる。もう少しおとなしめでいいと思うな」 (2026-11-15). Of the two made for that they took this - small bubbles,
    topo topo (a) - over the stream's soft rush foremost (b: tap_trickle(rng of (.., "b", 0), 70, 600.0, 1600.0, 0.05,
    -20, (900.0, 4000.0), 0.85, 0.35, cut=5500.0)). From the seed it was heard with."""
    return tap_trickle(sfx.rng_for(MODID, "block.kitchen_tap.pour", "a", 0), 100, 700.0, 1700.0, 0.1, -28, (1200.0, 5000.0),
                       0.85, 0.35, rise=0.15)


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
# plays: a machine's work about -34 to -40 dB (0.28 to 0.14; the Motor's hum the user picked is at -38), a stroke of
# hand work about -30, a thing meant to be noticed (the Repair Box's ring, the shutter) -25 and up.
SOUNDS = {
    "block.generator.run": (generator_run, 3, 0.18, {}),
    "block.diesel_generator.run": (diesel_generator_run, 3, 0.2, {}),
    "block.crusher.run": (crusher_run, 3, 0.35, {}),
    "block.compressor.run": (compressor_run, 3, 0.36, dict(level=-25.0)),
    "block.recycler.run": (recycler_run, 3, 0.35, {}),
    "block.stone_maker.run": (stone_maker_run, 3, 0.18, {}),
    "block.electric_furnace.run": (electric_furnace_run, 3, 0.14, dict(fout=0.3)),
    "block.laser.run": (laser_run, 2, 0.14, dict(fout=0.3)),
    "block.retort.run": (retort_run, 3, 0.22, {}),
    "block.stirring_tank.run": (stirring_tank_run, 3, 0.18, {}),
    "block.distiller.run": (distiller_run, 3, 0.28, {}),
    "block.electrolytic_cell.run": (electrolytic_cell_run, 3, 0.28, {}),
    "block.water_pump.run": (water_pump_run, 3, 0.18, {}),
    "block.ventilation_fan.run": (ventilation_fan_run, 2, 0.11, dict(fout=0.3)),
    "block.printing_press.run": (printing_press_run, 3, 0.32, {}),
    "block.rice_polisher.turn": (rice_polisher_turn, 4, 0.32, {}),
    "block.hand_quern.turn": (hand_quern_turn, 4, 1.0, {}),
    "block.oil_press.turn": (oil_press_turn, 4, 1.0, {}),
    "block.iron_pot.fry": (iron_pot_fry, 3, 0.45, {}),
    "block.iron_pot.boil": (iron_pot_boil, 3, 0.6, {}),
    "block.grill.sizzle": (grill_sizzle, 3, 0.5, {}),
    "block.repair_box.mend": (repair_box_mend, 3, 0.45, {}),
    "block.repair_box.done": (repair_box_done, 2, 0.8, {}),
    "block.dice.roll": (dice_roll, 4, 0.55, dict(pitch=1.6)),
    "item.camera.shutter": (camera_shutter, 3, 1.0, {}),
    "item.wrench.turn": (wrench_turn, 4, 1.0, {}),
    "item.oil_can.squirt": (oil_can_squirt, 3, 0.7, {}),
    # recipes for three of the four the user picked from Kenney's packs (make_sounds.py), which the outside listener
    # called a rumble, a mains hum and a buzzer: the user, 2026-11-10, of those picks - asked to choose, they chose, and
    # cannot tell good from bad; if better can be made, replace them. Heard blind beside Kenney's, the Drive Wheel's
    # was taken (Kenney's a mains hum to it both times); the other two it called as unfit as what they would replace.
    # The Motor's, 2026-11-12 (the user: 「モーターの音がイマイチ。音自体もあまりモーターに聞こえないし、ずっと動いてるのに
    # なったり止まったりしてるのも変。」): one loop, played for as long as the Motor runs, picked by their ear of five and
    # at the loudness they picked (「やや小さい」: -42.5 dB at the block, a little under the -38.5 Kenney's played at).
    # Finished to -26 and not the others' -23: a hum this low has its level in its lowest tones, which the ear weighs
    # little, and at -23 its peaks would be at full scale. The filters are set clear of it (it is cut to its band
    # round the loop already).
    "block.motor.run": (motor_run, 1, 0.15, dict(loop=True, level=-26.0, lowcut=20.0, highcut=20000.0)),
    "block.drive_wheel.turn": (drive_wheel_turn, 1, 0.12, dict(loop=True)),  # a little quieter than heard, as asked
    "block.spawner_controller.run": (spawner_controller_run, 3, 0.17, {}),
    # for the features of 2026-11-11 (the user: 「できそうなことはぜんぶやっていいよ」): a machine's stop heard, the bell that
    # rings for it, a sorter's gate, sitting down, the wind chime. A cue meant to be noticed about -27 dB, the bell
    # at full, what is only there to be felt (the gate) under a machine's work. All five taken by the user's ear, 2026-11-11.
    "block.machine.stop": (machine_stop, 3, 0.6, {}),
    "block.machine_bell.ring": (machine_bell_ring, 3, 1.0, {}),
    "block.sorter.sort": (sorter_sort, 4, 0.22, {}),
    "block.seat.sit": (seat_sit, 3, 0.4, {}),
    "block.wind_chime.chime": (wind_chime_chime, 6, 0.45, dict(fout=0.25)),
    # the sound audit of 2026-11-14 (the user: 「バニラの音を使いまわすと…手抜き感を感じやすいから、音としては自然だとしても、
    # 良くなる音やちょっとでも違和感の原因になりそうな音は、新しく作ったほうがいい」): the kitchen's handling, a dish
    # done, an electric switch, the Building Wand's mark, the Magnet. Things set down and taken up are about as loud as
    # vanilla's own; the cue of a dish done a little over them.
    "block.iron_pot.done": (iron_pot_done, 3, 0.7, {}),
    "block.iron_pot.add": (iron_pot_add, 3, 0.6, {}),
    "block.iron_pot.plop": (iron_pot_plop, 3, 0.7, {}),
    "block.iron_pot.sear": (iron_pot_sear, 3, 0.5, dict(fout=0.2)),
    "block.iron_pot.serve": (iron_pot_serve, 3, 0.6, {}),
    "block.plate.clink": (plate_clink, 4, 0.55, {}),
    "block.tray.knock": (tray_knock, 4, 0.6, {}),
    "block.tray.dough": (tray_dough, 3, 0.6, {}),
    "block.grill.place": (grill_place, 3, 0.55, {}),
    "block.placed_bottles.clink": (placed_bottles_clink, 4, 0.5, {}),
    "block.switch.click": (switch_click, 3, 0.5, {}),
    "item.building_wand.mark": (building_wand_mark, 3, 0.45, {}),
    "item.magnet.switch": (magnet_switch, 3, 0.4, {}),  # faint, as asked
    "block.kitchen_tap.turn": (kitchen_tap_turn, 3, 0.6, {}),
    "block.kitchen_tap.pour": (kitchen_tap_pour, 1, 0.22, dict(loop=True)),
}


# Held back: their recipes stay above to be worked on; their events go on playing what they played (the vanilla event,
# the volume and the pitch written here, or Kenney's file), and no file of theirs ships. Decided by the user's own ear
# (2026-11-10 night: 「実際に聞き比べて比較したい」): every sound heard beside what it would replace, both as the game plays
# them (AI_review/sounds/compare in the main checkout, made by compare_tool/compare_page.py there), and five kept as
# they were (the Motor's among them, Kenney's then; a loop of ours since 2026-11-12) - with the Oil Can's, which the
# judgings had let in. The judgings before it (tools/sounds/judge.py, and Gemini in Antigravity twice, DECISIONS.md
# "Sound is left to me") had held back sixteen; the user took eleven of them.
HELD_BACK = {
    "block.diesel_generator.run": [("minecraft:entity.minecart.riding", 0.25, 0.55)],
    "block.water_pump.run": [("minecraft:block.water.ambient", 0.25, 1.3)],
    "block.electric_furnace.run": [("minecraft:block.beacon.ambient", 0.25, 1.4)],
    "block.laser.run": [("minecraft:block.beacon.ambient", 0.3, 1.8)],
    # the honey block's slide it played before, at the pitch the code gave it then (the code plays it at 1.0 now)
    "item.oil_can.squirt": [("minecraft:block.honey_block.slide", 1.0, 1.4)],
    # A new sound waits here for the user's ear as None: its event plays the placeholder sounds.json has for it, left as
    # it is there. The five of 2026-11-11 (a machine's stop, the Machine Bell, the sorter, sitting down, the Wind Chime)
    # waited so, and were all taken over their vanilla stand-ins the same day (AI_review/sounds/compare_new).
    # The thirteen of the sound audit (2026-11-14) waited so. Heard by the user beside their stand-ins, 2026-11-15
    # (AI_review/sounds/compare_audit): nine taken - a dish done, the plop, the sear, a plate, wooden tableware, a
    # cold grill, a bottle, the switch, the Building Wand's mark. Three made again at their word and waiting once
    # more: dough (「もう少し柔らかいイメージで」), the Magnet (「「フッ」みたいなかすかな音でいい」), and the dish served,
    # where they took the stand-in over a ladle knocked on the rim (it is a ladleful poured now). An ingredient set in
    # was left unchosen. At the second hearing the same day (AI_review/sounds/compare_audit2) they took the dough, the
    # Magnet and the ingredient set in, and for the dish served chose the stand-in again, a bottle filling: twice
    # their ear, so it stays - the recipe above is kept, and is not to be put before them again unasked.
    "block.iron_pot.serve": None,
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

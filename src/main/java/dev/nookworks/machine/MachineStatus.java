package dev.nookworks.machine;

import java.util.Locale;

/**
 * What a machine is doing right now, and if it has stopped, why - shown on its screen, so a stalled line can be
 * read at a glance instead of worked out.
 */
public enum MachineStatus {
    RUNNING(Tone.GOOD),
    /** Nothing to work on. */
    IDLE(Tone.QUIET),
    NO_FUEL(Tone.QUIET),
    /** A generator with nowhere to put more power. */
    FULL(Tone.QUIET),
    REDSTONE(Tone.QUIET),
    NO_POWER(Tone.BAD),
    OUTPUT_BLOCKED(Tone.WARN),
    NO_REAGENT(Tone.WARN),
    NO_MERCURY(Tone.WARN),
    MERCURY_FULL(Tone.WARN),
    /** A planter with seeds but no free soil in front of it. */
    NO_SPACE(Tone.WARN),
    /** A Vacuum Distiller without its tower. */
    INCOMPLETE(Tone.BAD),
    /** A Water Pump with no water source under it. */
    NO_WATER(Tone.WARN),
    /** Waiting for the chunk next door to load before it can tell whether its water is refilled. */
    UNLOADED(Tone.QUIET),
    /** A Repair Box with gear to mend and no experience to mend it with. */
    NO_EXPERIENCE(Tone.WARN),
    /**
     * A tank with no room for what the machine makes: pumped water, pressed oil, stirred biodiesel. Amber, as the machine
     * stands until someone draws it off, and as nookTechnology's reads (r21: grey here, amber there).
     */
    TANK_FULL(Tone.WARN),
    /** A Laser with nothing in its beam to cut, burn or hurt: it waits on a trickle of power, the beam off. */
    STANDBY(Tone.QUIET),
    /** A Laser at a tree, storing the surge to fell it: the beam off until it has it. */
    CHARGING(Tone.QUIET),
    /** A Planter whose field is someone else's land (a claim, spawn protection): it plants nothing there. */
    PROTECTED(Tone.WARN),
    /** A Generator whose cables run on past the reach a network is followed through: machines further on get nothing. */
    TOO_MANY_CABLES(Tone.WARN),
    /** A machine whose water tank, filled by pipe or bucket, has too little in it for a run (not a pump's source below). */
    LOW_WATER(Tone.WARN),
    /** A Motor standing by: another motor turns the machine it is set against. */
    ANOTHER_MOTOR(Tone.QUIET),
    /** A Barter Terminal with no Ventilation Fan at the end of its ducts, nor against it. */
    NO_FAN(Tone.BAD),
    /** A Barter Terminal's room with a gap in it; the Nether's air is seen leaking out there. */
    ROOM_OPEN(Tone.BAD),
    /** A Barter Terminal's room too big, too small or not a clean cuboid inside. */
    ROOM_SIZE(Tone.BAD),
    /** A Barter Terminal's room floored with something other than the Nether's ground. */
    NETHER_FLOOR(Tone.BAD),
    /** A Barter Terminal's room with no grown piglin in it to barter. */
    NO_PIGLINS(Tone.QUIET),
    /** A Barter Terminal's room with more piglins in it than its floor takes: kept, but not bartering. */
    CROWDED(Tone.WARN),
    /** A Barter Terminal's room on land a claim keeps from its owner: nothing handed in or taken out. */
    ROOM_PROTECTED(Tone.WARN),
    /**
     * A Stirring Tank set to make biodiesel, its methanol and caustic soda in, with less vegetable oil in its tank than a
     * batch takes (it said "idle", as if nothing were in it, r8).
     */
    LOW_OIL(Tone.WARN),
    /** A Compressor with fewer than nine of a thing it packs: waiting for the rest (it said "idle, nothing in it"). */
    NEEDS_NINE(Tone.QUIET),
    /** A Motor turning with no machine at work (powered, it always turns). */
    IDLING(Tone.QUIET),
    /** A Motor held still by a redstone signal: shown plainly (the user, 2026-10-25: the redstone wording read as fussy). */
    STOPPED(Tone.QUIET),
    /**
     * A Stirring Tank making biodiesel of piped methanol, its charge slot empty, with less in its methanol tank than a
     * batch takes (since 1.5; last, so the statuses before it keep their numbers).
     */
    LOW_METHANOL(Tone.WARN),
    /** A Laser with a grown pumpkin or melon in its beam, storing the surge to cut it (since 1.5). */
    CHARGING_CUT(Tone.QUIET),
    /** A Motor turning a Create shaft set against its axle, no machine of ours at work (the 1.21.1 port's Create part). */
    TURNING_CREATE(Tone.GOOD),
    /** A Motor whose Create network carries more than it can: Create stops it, as it stops any network (the port's Create part). */
    OVERSTRESSED(Tone.BAD),
    /**
     * A Motor whose way round is set (an add-on's Forward or Reverse) at a Create network that already turns the other
     * way: it gives nothing there and stands by, nothing broken (the port's Create part; never without such an add-on -
     * Nookworks' own Motor follows the network's way).
     */
    CREATE_AGAINST(Tone.QUIET),
    /** A Motor turning with nothing its shaft can turn set on it: a wheel on its back, say (it said no more than "idling"; last here: the numbers before it are the port's own). */
    NOTHING_ON_SHAFT(Tone.QUIET),
    /** A Vacuum Distiller with less wood vinegar in its tank than a run takes, and nothing else to work on (it said "idle"). */
    LOW_WOOD_VINEGAR(Tone.QUIET);

    public enum Tone {
        GOOD, QUIET, WARN, BAD
    }

    private final Tone tone;

    MachineStatus(Tone tone) {
        this.tone = tone;
    }

    public Tone tone() {
        return this.tone;
    }

    /**
     * Whether a machine stopped like this wants someone to see to it - an amber or red status, or out of fuel - so its
     * stop is heard (MachineAlerts) and a Machine Bell beside it rings; idle, held by redstone or full is as meant.
     */
    public boolean alerts() {
        return this.tone == Tone.WARN || this.tone == Tone.BAD || this == NO_FUEL;
    }

    /**
     * Whether a machine stopped like this waits on its line and starts again by itself: the next machine taking its output
     * slower than it makes it, or the one before sending it less than it uses. Its stop is heard and rung for only once
     * nothing has moved for {@link MachineAlerts#WAIT} ticks (the user, 2026-12-18: a Stone Maker over a slower Crusher
     * had its bell ring on and on).
     */
    public boolean waits() {
        return switch (this) {
            case OUTPUT_BLOCKED, TANK_FULL, MERCURY_FULL, LOW_WATER, LOW_OIL, LOW_METHANOL, NO_REAGENT, NO_MERCURY -> true;
            default -> false;
        };
    }

    public String translationKey() {
        return "gui.nookworks.machine.status." + this.name().toLowerCase(Locale.ROOT);
    }

    public static MachineStatus byId(int id) {
        return id >= 0 && id < values().length ? values()[id] : IDLE;
    }
}

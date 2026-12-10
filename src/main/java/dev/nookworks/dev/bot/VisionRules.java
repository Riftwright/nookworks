package dev.nookworks.dev.bot;

import org.jspecify.annotations.Nullable;

/**
 * What the agent bot does with what its eyes saw (dev tooling; the eyes are tools/vision/reflexes.py reading the frames
 * the agent client streams). Pure judgements, tested without a game in BotRulesTests; the client's bot asks them.
 *
 * <p>The eyes are a second sense beside the bot's own rules, not a replacement: with no fresh signal (no watching
 * process, or a stale one) every rule here says "carry on as without them".
 */
public final class VisionRules {
    /** How old a signal may be (from its frame's capture) and still count: about four frames at 15 a second. */
    public static final long MAX_AGE_MS = 400L;

    private VisionRules() {
    }

    /**
     * The floor around the player as the depth samples showed it: a grid of {@code size} x {@code size} block columns from
     * ({@code x0}, {@code z0}), at {@code levels} heights from {@code y0} (the height a floor's top is at: the feet's
     * block y when standing on it). Each cell one character: {@code F} a floor top seen there, {@code E} seen empty (a
     * ray passed down through that height there and landed lower, and none landed on it), {@code M} both, {@code L} lava
     * seen there by the learned detector (stage 2: a lava box whose depth samples lie on that column at that height),
     * {@code ?} not seen. Cells are ordered level, then z, then x.
     */
    public record Floor(int x0, int y0, int z0, int size, int levels, String cells, long frameMs) {
        public char at(int x, int y, int z) {
            int dx = x - this.x0;
            int dz = z - this.z0;
            int k = y - this.y0;
            if (dx < 0 || dz < 0 || k < 0 || dx >= this.size || dz >= this.size || k >= this.levels) {
                return '?';
            }
            int i = (k * this.size + dz) * this.size + dx;
            return i < this.cells.length() ? this.cells.charAt(i) : '?';
        }
    }

    /**
     * Whether a step onto the block column (x, z), feet at y (so its floor's top at y), is to be refused: the eyes, fresh,
     * saw that height there empty - rays went down through it and landed lower, none on it - or saw lava there. Not seen, seen with a floor,
     * or mixed (an edge cut by the cell): the step goes ahead on the planner's word.
     */
    public static boolean vetoStep(@Nullable Floor floor, int x, int y, int z, long nowMs) {
        if (floor == null || nowMs - floor.frameMs() > MAX_AGE_MS) {
            return false;
        }
        char c = floor.at(x, y, z);
        return c == 'E' || c == 'L';
    }

    /**
     * As {@link #vetoStep(Floor, int, int, int, long)}, but never on a floor whose top is not whole ({@code partialFloor}:
     * a stair block, a slab - the rays land on its lower half and read the step's height empty), nor on a column of the
     * way being followed down ({@code planned}). In solo trial 1 (2026-12-09) every step down a stair was refused or
     * held back: 13-15 s for seven steps, the view swinging, and off the stair's side. Lava seen is refused all the same.
     */
    public static boolean vetoStep(@Nullable Floor floor, int x, int y, int z, long nowMs, boolean partialFloor, boolean planned) {
        if (floor == null || nowMs - floor.frameMs() > MAX_AGE_MS) {
            return false;
        }
        char c = floor.at(x, y, z);
        return c == 'L' || c == 'E' && !partialFloor && !planned;
    }

    /** Whether a block's top is whole (a full block's, a top slab's): a floor the eyes read right. Not a stair, a bottom
     *  slab, a path or farmland's lower top, nor air. */
    public static boolean wholeTop(net.minecraft.world.level.BlockGetter level, net.minecraft.core.BlockPos p) {
        var s = level.getBlockState(p);
        return net.minecraft.world.level.block.Block.isFaceFull(s.getCollisionShape(level, p), net.minecraft.core.Direction.UP);
    }

    /**
     * Whether to make for air now: the bot's own rule (air low and under water), or the eyes seeing it under water with a
     * third of its air gone - the drownings of #3 came with two reflexes taking turns while it was plainly under water.
     */
    public static boolean needsAir(boolean ownRule, boolean underwaterSeen, long seenAgeMs, int air, int maxAir) {
        return ownRule || underwaterSeen && seenAgeMs <= MAX_AGE_MS && air < maxAir * 2 / 3;
    }

    /** How fast the view may turn (degrees a tick): slowed while the eyes see it spinning or jerking, else as set. */
    public static float turnSpeed(float set, boolean spinSeen, long seenAgeMs) {
        return spinSeen && seenAgeMs <= 3000L ? Math.min(set, 10.0F) : set;
    }

    /**
     * The "looks right" score for a minute of play, 0-100, from what the eyes counted: spins (whirls of the view), jerks
     * (back-and-forth turns), crouch flickers, things thrown, seconds stuck (walking into a wall), deaths seen.
     */
    public static int looksRight(int spins, int jerks, int flickers, int thrown, double stuckSeconds, int deaths) {
        return looksRight(spins, jerks, flickers, thrown, stuckSeconds, deaths, -1.0);
    }

    /** Degrees of turning per metre walked that a walk may take (a winding way, a look at what is passed) unmarked. */
    public static final double TURN_PER_M_OK = 10.0;

    /**
     * As {@link #looksRight(int, int, int, int, double, int)}, with the view's turning per metre walked in the minute
     * ({@code turnPerMetre}, below 0 when it walked too little to count): two points off for each degree a metre over
     * {@link #TURN_PER_M_OK}, at most 40. Whirls and jerks miss steady looking about - in solo trial 1 (2026-12-09) a walk
     * turned 748 degrees over 54 m and a swim 2107 over 51 m, and both minutes scored 90-100.
     */
    public static int looksRight(int spins, int jerks, int flickers, int thrown, double stuckSeconds, int deaths, double turnPerMetre) {
        return looksRight(spins, jerks, flickers, thrown, stuckSeconds, deaths, turnPerMetre, -1.0);
    }

    /** Degrees of turning per metre on steps up and down that pass unmarked: facing each step's middle on a hillside's
     *  zigzag costs some (A6's walks: 13-26 deg/m), a turn round at a step far more (61 on a walk that jumped beside a
     *  notch nine times). */
    public static final double STEP_TURN_PER_M_OK = 25.0;

    /**
     * As above, with the view's turning per metre on steps up and down in the minute ({@code stepTurnPerMetre}, below 0
     * when it went too little on steps to count): a point off for each degree a metre over {@link #STEP_TURN_PER_M_OK},
     * at most 20 (A6: in solo trial 1, 27 of 41 rises turned more than 90 degrees, some on the spot).
     */
    public static int looksRight(int spins, int jerks, int flickers, int thrown, double stuckSeconds, int deaths, double turnPerMetre,
            double stepTurnPerMetre) {
        double s = 100.0 - 10.0 * spins - 5.0 * jerks - 5.0 * flickers - 2.0 * thrown - stuckSeconds / 3.0 - 25.0 * deaths
                - Math.min(40.0, 2.0 * Math.max(0.0, turnPerMetre - TURN_PER_M_OK))
                - Math.min(20.0, Math.max(0.0, stepTurnPerMetre - STEP_TURN_PER_M_OK));
        return (int) Math.round(Math.max(0.0, Math.min(100.0, s)));
    }
}

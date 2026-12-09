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
        double s = 100.0 - 10.0 * spins - 5.0 * jerks - 5.0 * flickers - 2.0 * thrown - stuckSeconds / 3.0 - 25.0 * deaths;
        return (int) Math.round(Math.max(0.0, Math.min(100.0, s)));
    }
}

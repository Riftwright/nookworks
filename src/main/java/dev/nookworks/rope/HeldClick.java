package dev.nookworks.rope;

import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;

/**
 * A button held is one click. The game clicks again every four ticks while the use button is held, and where the first
 * click changes what the next one means, a press a moment too long did both: a hung lantern put out and then taken
 * down, a vine's berries picked and then the whole vine taken down, a line tied on a post and then let go (as berries
 * taken off a Hook were hung again, r21). The click that does the first thing is {@link #mark}ed; the one that would do
 * the second asks {@link #repeats}, and does nothing while it comes on a held button's beat - each such click keeping
 * the beat going, so the button may be held as long as one likes. A click made anew - the button let go a moment, or a
 * quick second click, sooner than the game repeats one - does what it always did. Server side: the server decides.
 */
public final class HeldClick {
    /** A held button's next click comes four ticks on: taken as one from three to six ticks after the last. */
    private static final int SOONEST = 3;
    private static final int LATEST = 6;
    private static final Map<Player, Integer> LAST = new WeakHashMap<>();

    private HeldClick() {}

    /** {@code player}'s click did something that changes what the same click means next. */
    public static void mark(Player player) {
        MinecraftServer server = player.level().getServer();
        if (server != null) {
            LAST.put(player, server.getTickCount());
        }
    }

    /** Whether {@code player}'s click now is the held button's own, after one {@link #mark}ed: it should do nothing. */
    public static boolean repeats(Player player) {
        MinecraftServer server = player.level().getServer();
        Integer last = LAST.get(player);
        if (server == null || last == null) {
            return false;
        }
        int since = server.getTickCount() - last;
        if (since < SOONEST || since > LATEST) {
            return false;
        }
        LAST.put(player, server.getTickCount());
        return true;
    }
}

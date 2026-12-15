package dev.nookworks.rope;

import java.util.Map;
import java.util.WeakHashMap;

import dev.nookworks.Nookworks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * A button held is one click. The game clicks again every four ticks while the use button is held, and where the first
 * click changes what the next one means, a press a moment too long did both: a hung lantern put out and then taken
 * down, a vine's berries picked and then the whole vine taken down, a line tied on a post and then let go (as berries
 * taken off a Hook were hung again, r21), the last gravel sifted and then the Sifter's screen opened over the finds. The click that does the first thing is {@link #mark}ed; the one that would do
 * the second asks {@link #repeats}, and does nothing while it comes on a held button's beat - each such click keeping
 * the beat going, so the button may be held as long as one likes. A click made anew - the button let go a moment, or a
 * quick second click, sooner than the game repeats one - does what it always did. Server side: the server decides.
 * <p>
 * The commonest of these needs no mark: the last of what was in hand put on a plate, and the empty hand of the same
 * press taking it straight back ({@link #emptied}).
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public final class HeldClick {
    /** A held button's next click comes four ticks on: taken as one from three to six ticks after the last. */
    private static final int SOONEST = 3;
    private static final int LATEST = 6;
    private static final Map<Player, Integer> LAST = new WeakHashMap<>();

    /** Each player's last click on a block with something in hand: from which slot, and when. */
    private static final Map<Player, Full> FULL = new WeakHashMap<>();

    private record Full(int slot, int tick) {}

    private HeldClick() {}

    /** Before any other listener, which may take the click for itself (a bottle set down, a book laid on a pile). */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        MinecraftServer server = player.level().getServer();
        if (server != null && event.getHand() == InteractionHand.MAIN_HAND && !event.getItemStack().isEmpty()
                && !(player instanceof FakePlayer)) { // a machine that clicks has no button to hold
            FULL.put(player, new Full(player.getInventory().getSelectedSlot(), server.getTickCount()));
        }
    }

    /**
     * Whether {@code player}'s empty-handed click now is the held button's own, after the one that used up the last of
     * what that same slot held: a block that gives back what was put on it should do nothing.
     */
    public static boolean emptied(Player player) {
        MinecraftServer server = player.level().getServer();
        Full last = FULL.get(player);
        if (server == null || last == null || last.slot() != player.getInventory().getSelectedSlot()) {
            return false;
        }
        int since = server.getTickCount() - last.tick();
        if (since < SOONEST || since > LATEST) {
            return false;
        }
        FULL.put(player, new Full(last.slot(), server.getTickCount()));
        return true;
    }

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

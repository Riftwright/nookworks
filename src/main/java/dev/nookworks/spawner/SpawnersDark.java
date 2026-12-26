package dev.nookworks.spawner;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * What is made to stand by a spawner gives no light: the Warp Anchor, the Spawner Link Sender and Receiver, the
 * Spawner Controller. They only look lit (their models' own glow). Until 1.16.2 they gave 4 or 7, and a mob that wants
 * the dark refuses any block light at all in the Overworld and the End: an anchor on its spawner left it 4 tries in a
 * hundred, a running sender 52, and Dark Matter beside them went out (the review of 2026-12-24, measured).
 * <p>
 * A chunk's light is saved as it was and only looked at again where a block's light changes. What stands in a world
 * from before no longer changes any, so each looks once as it loads, or its old glow would stay, even after it is gone.
 */
public final class SpawnersDark {
    private SpawnersDark() {}

    /** Has the light at {@code pos} worked out anew: called as one of the four loads. */
    public static void look(Level level, BlockPos pos) {
        if (level instanceof ServerLevel server) {
            server.getChunkSource().getLightEngine().checkBlock(pos);
        }
    }
}

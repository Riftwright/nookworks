package dev.nookworks.feature;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Whether a hit on a block is one to look at. NeoForge tells of a hit as the client's packet comes in, before the game asks
 * whether the block is in reach: a changed client may name any place in the world, and reading the block there had the
 * server load the land round it, or make it (found by Nook Technology, 2026-12-15). Asked before anything is read of it.
 */
public final class HitReach {
    private HitReach() {}

    /**
     * Whether {@code event}'s block is loaded and within its player's reach, as the game is about to ask (a block's width
     * of grace with it): the game takes no other hit. Another mod's machine (a fake player) hits by no packet and from
     * wherever it stands: of one only the loaded land is asked.
     */
    public static boolean holds(PlayerInteractEvent.LeftClickBlock event) {
        Player player = event.getEntity();
        BlockPos pos = event.getPos();
        return event.getLevel().isLoaded(pos) && (player instanceof FakePlayer || player.isWithinBlockInteractionRange(pos, 1.0));
    }
}

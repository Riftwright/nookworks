package dev.nookworks.decor;

import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * A bottle or a book set down as a block (PlacedBottlesBlock, PlacedBooksBlock) is told as vanilla tells a block placed
 * from its item: trigger {@code minecraft:placed_block} at the place, and one more of statistic {@code minecraft:used}
 * of the item. Both set down on a click that is cancelled before vanilla's use, so neither came by itself, and the
 * pack's quest of a shelf dressed (a bottle on a Wall Shelf) could not be told.
 */
public final class SetDown {
    private SetDown() {}

    /** {@code player} set {@code held} down at {@code at} (the block is there now; called before the item is used up). */
    public static void placed(Player player, BlockPos at, ItemStack held) {
        if (player instanceof ServerPlayer server && !held.isEmpty()) {
            CriteriaTriggers.PLACED_BLOCK.trigger(server, at, held);
            server.awardStat(Stats.ITEM_USED.get(held.getItem()));
        }
    }
}

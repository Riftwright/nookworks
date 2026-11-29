package dev.nookworks.furniture;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import dev.nookworks.Nookworks;
import dev.nookworks.cooking.PlateBlockEntity;
import dev.nookworks.feature.ModAdvancements;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/**
 * A table laid: sitting down at a seat beside a table ({@code #nookworks:desks}, and every desk joined to it - a long
 * table) whose Plates hold {@link #DISHES} different dishes or more is the pack's quest "around the table" (quest
 * advancement {@code full_table}), for the player who sat down.
 */
public final class FullTable {
    public static final TagKey<Block> TABLES = TagKey.create(Registries.BLOCK, Nookworks.id("desks"));
    /** Different dishes on the table's plates. */
    public static final int DISHES = 4;
    /** Desks of one table looked at, at most: a hall of tables end to end is looked at no further. */
    private static final int MOST_DESKS = 64;

    private FullTable() {}

    /** {@code player} sat down on the seat at {@code seat}. */
    public static void sat(Level level, BlockPos seat, Player player) {
        if (!level.isClientSide() && dishesBeside(level, seat) >= DISHES) {
            ModAdvancements.quest(player, "full_table");
        }
    }

    /** How many different dishes the plates on the table beside the seat at {@code seat} hold (none with no table). */
    public static int dishesBeside(Level level, BlockPos seat) {
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos next = seat.relative(side);
            if (level.isLoaded(next) && level.getBlockState(next).is(TABLES) && seen.add(next)) {
                open.add(next);
            }
        }
        List<ItemStack> dishes = new ArrayList<>();
        int looked = 0;
        while (!open.isEmpty() && looked++ < MOST_DESKS) {
            BlockPos desk = open.poll();
            if (level.getBlockEntity(desk.above()) instanceof PlateBlockEntity plate && !plate.food().isEmpty()
                    && dishes.stream().noneMatch(dish -> ItemStack.isSameItemSameComponents(dish, plate.food()))) {
                dishes.add(plate.food());
            }
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos next = desk.relative(side);
                if (level.isLoaded(next) && level.getBlockState(next).is(TABLES) && seen.add(next)) {
                    open.add(next);
                }
            }
        }
        return dishes.size();
    }
}

package dev.nookworks.decor;

import java.util.function.IntSupplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * The places of a set-down set (bottles, books, bowls), filled from the first on and counted so. A set loaded with a mod
 * gone has a hole where that mod's thing stood, and with the hole first it counted as empty: an empty hand took nothing,
 * and a new thing went in only if there was no old one after it (the review of 12-24).
 */
public final class SetPlaces {
    /** A thing moved from one place to another, for what is kept beside it. */
    @FunctionalInterface
    public interface Moved {
        void move(int from, int to);
    }

    /** No gaps between the places: each thing moves up over one that is gone, {@code beside} told of each. */
    public static void closeUp(NonNullList<ItemStack> things, Moved beside) {
        int to = 0;
        for (int from = 0; from < things.size(); from++) {
            if (!things.get(from).isEmpty()) {
                if (from != to) {
                    things.set(to, things.get(from));
                    things.set(from, ItemStack.EMPTY);
                    beside.move(from, to);
                }
                to++;
            }
        }
    }

    /**
     * From a set's {@code onLoad}: its block set to say how many there are now, once its chunk is in, where it was saved
     * with more. (One with nothing left stays as it is: breaking it gives nothing.)
     */
    public static void matchCount(BlockEntity set, IntegerProperty places, IntSupplier count) {
        BlockState saved = set.getBlockState();
        if (!(set.getLevel() instanceof ServerLevel server) || !saved.hasProperty(places)
                || count.getAsInt() == 0 || saved.getValue(places) == count.getAsInt()) {
            return;
        }
        BlockPos pos = set.getBlockPos();
        server.getServer().execute(() -> {
            BlockState state = server.getBlockState(pos);
            if (!set.isRemoved() && server.getBlockEntity(pos) == set && count.getAsInt() > 0 && state.hasProperty(places)
                    && state.getValue(places) != count.getAsInt()) {
                server.setBlock(pos, state.setValue(places, count.getAsInt()), Block.UPDATE_CLIENTS);
            }
        });
    }

    private SetPlaces() {}
}

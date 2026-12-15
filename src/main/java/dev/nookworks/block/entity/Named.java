package dev.nookworks.block.entity;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Nameable;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;

/**
 * A block entity that goes by the name its item was given at an anvil: over its screen, and on its item again when it is
 * taken up (the user, 2026-12-14: two Sorters named for what they sort are told apart). The game keeps that name itself,
 * among the components the item had that the block made nothing of ({@link BlockEntity#components()}), and saves them: so
 * a machine named and set down before this has its name back. Its loot table copies it onto the item
 * ({@code copy_components}, {@code minecraft:custom_name}).
 */
public interface Named extends Nameable {
    /** The name it was given, else its block's. */
    @Override
    default Component getName() {
        Component given = this.getCustomName();
        return given != null ? given : ((BlockEntity) this).getBlockState().getBlock().getName();
    }

    @Override
    default @Nullable Component getCustomName() {
        return ((BlockEntity) this).components().get(DataComponents.CUSTOM_NAME);
    }
}

package dev.nookworks.port.render;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 26.3's {@code BlockTintSource}: the colour of one tint index of a block's model, held (no world) or where it stands.
 * 1.21.1 asks a {@code BlockColor} for every index at once, with a null world for a held block; the port's
 * {@link RegisterColorHandlersEvent.BlockTintSources} turns a list of these, by index, into one.
 */
public interface BlockTintSource {
    int color(BlockState state);

    default int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
        return this.color(state);
    }

    /**
     * The colour of the bits the block throws when it is broken, walked or landed on (tint index 0 only, as 26.3's): its
     * colour where it stands unless it says otherwise. 1.21.1 tints them through the block's {@code BlockColor}; the
     * port's {@code TerrainParticleTintMixin} asks this instead for a block registered through these sources.
     */
    default int colorAsTerrainParticle(BlockState state, BlockAndTintGetter level, BlockPos pos) {
        return this.colorInWorld(state, level, pos);
    }
}

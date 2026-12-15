package dev.nookworks.furniture;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A bed in one of the eight shades vanilla lacks ({@link dev.nookworks.registry.ModRugs}). PORT: 1.21.1 draws a bed with
 * its block entity's renderer, which takes a dye's picture and knows no other colour; ours is drawn as 26.3 draws every
 * bed, with a block model (models/block/bed_head and bed_foot, vanilla's white bed's picture, the blanket tinted), and
 * so keeps no block entity.
 */
public class ShadeBedBlock extends BedBlock {
    public ShadeBedBlock(DyeColor nearest, Properties properties) {
        super(nearest, properties);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return null;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }
}

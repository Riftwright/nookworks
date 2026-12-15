package dev.nookworks.mercury;

import dev.nookworks.block.BodyShapes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A Distillation Column of the Vacuum Distiller's tower: a block with no work of its own, its shape the round tube between
 * its flanges ({@link BodyShapes#DISTILLATION_COLUMN}) since 1.12. Registered as a {@code Block} still, as add-ons
 * compiled against it see it.
 */
public class DistillationColumnBlock extends Block {
    public DistillationColumnBlock(Properties properties) {
        super(properties);
    }

    /** No way through for mobs: it stands in their way (DECISIONS, "Mobs' way through"). */
    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BodyShapes.DISTILLATION_COLUMN;
    }

    /** It holds up what it did as a whole block - a torch, a lantern, a plate set on it - as before its shape followed its look. */
    @Override
    protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        return BodyShapes.SUPPORT;
    }
}

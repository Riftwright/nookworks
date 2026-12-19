package dev.nookworks.crop;

import dev.nookworks.registry.ModKitchen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Onions: planted from an onion, as a potato is, in farmland. Hollow green leaves come up in a fan and the bulb swells
 * at the foot of them, half out of the soil by harvest, when the leaves flop over.
 */
public class OnionBlock extends CropBlock {
    /**
     * As tall as the picture shown at each age (two ages to a picture, as carrots have, and the last its own: KitchenTests
     * holds them together). Ripe, the leaves have broken over and the plant is a little lower than before.
     */
    private static final int[] PICTURE_OF_AGE = {0, 0, 1, 1, 2, 2, 2, 3};
    private static final int[] DRAWN = {5, 10, 14, 13};
    private static final VoxelShape[] SHAPES = Block.boxes(7, age -> Block.column(16.0, 0.0, DRAWN[PICTURE_OF_AGE[age]]));

    public OnionBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected ItemLike getBaseSeedId() {
        return ModKitchen.ONION.get();
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[this.getAge(state)];
    }

    /** Picked ripe by a player: one more of their {@code nookworks:crops_harvested} ({@link dev.nookworks.crop.Harvests}). */
    @Override
    public void playerDestroy(net.minecraft.server.level.ServerLevel level, net.minecraft.server.level.ServerPlayer player, BlockPos pos,
            BlockState state, net.minecraft.world.level.block.entity.@org.jspecify.annotations.Nullable BlockEntity blockEntity,
            net.minecraft.world.item.ItemStack destroyedWith) {
        super.playerDestroy(level, player, pos, state, blockEntity, destroyedWith);
        if (this.isMaxAge(state)) {
            Harvests.picked(player);
        }
    }
}

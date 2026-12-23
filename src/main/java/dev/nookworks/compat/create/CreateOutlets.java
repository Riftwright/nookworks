package dev.nookworks.compat.create;

import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltHelper;
import com.simibubi.create.content.logistics.chute.AbstractChuteBlock;
import com.simibubi.create.content.logistics.chute.ChuteBlockEntity;
import com.simibubi.create.content.logistics.funnel.AbstractFunnelBlock;
import com.simibubi.create.content.logistics.funnel.BeltFunnelBlock;
import com.simibubi.create.content.logistics.funnel.FunnelBlock;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.filtering.FilteringBehaviour;

import dev.nookworks.machine.ForeignOutlets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Create's outlets on our machines ({@link ForeignOutlets}): a funnel set to take out, on any side, in the open or over a
 * belt or a depot; and a chute over a machine whose fan draws up. (A chute under a machine is a container to it.) A
 * brass funnel's filter says what it takes: the rest goes as it went. One stopped by redstone is an outlet still: what is
 * made waits for it, as behind a locked hopper. A Packager is not counted: it brings things to a machine as much as it
 * takes them, and one set there for its ingredients alone would have stopped it.
 */
final class CreateOutlets implements ForeignOutlets.Hook {
    static final CreateOutlets INSTANCE = new CreateOutlets();

    private CreateOutlets() {}

    @Override
    public boolean takes(ServerLevel level, BlockPos at, Direction side, ItemStack stack) {
        BlockState state = level.getBlockState(at);
        boolean outlet = state.getBlock() instanceof AbstractFunnelBlock
                ? AbstractFunnelBlock.getFunnelFacing(state) == side && takesOut(level, at, state, side)
                : side == Direction.UP && state.getBlock() instanceof AbstractChuteBlock
                        && level.getBlockEntity(at) instanceof ChuteBlockEntity chute && chute.getItemMotion() > 0.0F;
        if (!outlet) {
            return false;
        }
        FilteringBehaviour filter = BlockEntityBehaviour.get(level, at, FilteringBehaviour.TYPE);
        return filter == null || filter.test(stack);
    }

    /** Every block of Create's: a funnel whose filter passes a thing over looks at it all the same, and so does a Packager. */
    @Override
    public boolean answersFor(BlockState state) {
        return state.getBlock() instanceof AbstractFunnelBlock || state.getBlock() instanceof AbstractChuteBlock
                || BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("create");
    }

    /** Whether the funnel takes out of what it is set on, not puts in. */
    private static boolean takesOut(ServerLevel level, BlockPos at, BlockState state, Direction facing) {
        if (!(state.getBlock() instanceof BeltFunnelBlock)) {
            return state.getOptionalValue(FunnelBlock.EXTRACTING).orElse(false);
        }
        return switch (state.getValue(BeltFunnelBlock.SHAPE)) {
            case PUSHING -> true;
            case PULLING -> false;
            // along its belt it goes by the belt's way; a belt standing still has none, and what is made then waits for it
            case RETRACTED, EXTENDED -> {
                BeltBlockEntity belt = BeltHelper.getSegmentBE(level, at.below());
                yield belt != null && (belt.getSpeed() == 0.0F || belt.getMovementFacing() == facing);
            }
        };
    }
}

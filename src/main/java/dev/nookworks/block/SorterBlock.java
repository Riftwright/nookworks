package dev.nookworks.block;

import org.jspecify.annotations.Nullable;

import dev.nookworks.registry.ModBlockEntities;
import dev.nookworks.sorter.SorterBlockEntity;
import dev.nookworks.sorter.SorterGear;
import dev.nookworks.sorter.SorterTier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import dev.nookworks.port.core.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import dev.nookworks.port.core.BlockRemoval;
import dev.nookworks.port.core.RemovalHooks;
import com.mojang.serialization.MapCodec;
import dev.nookworks.port.core.BlockCodecs;

/**
 * Item Sorter or Precision Sorter. Items go in from the top (or any side), and it draws them itself from a container
 * above it, as a hopper does; items registered in the GUI leave through the right-hand outlet, everything else through
 * the left, as seen when looking at the front. SWAPPED mirrors that. GEAR shows the Sorter Gear fitted, on the front's
 * panel. See {@link SorterBlockEntity}.
 */
public class SorterBlock extends BaseEntityBlock implements RemovalHooks {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty SWAPPED = BooleanProperty.create("swapped");
    /** The gear fitted, as it shows: kept to what the block entity holds. */
    public static final EnumProperty<SorterGear> GEAR = EnumProperty.create("gear", SorterGear.class);

    public final SorterTier tier;

    public SorterBlock(SorterTier tier, BlockBehaviour.Properties properties) {
        super(properties);
        this.tier = tier;
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SWAPPED, false)
                .setValue(GEAR, SorterGear.NONE));
    }

    /** One sorter turning into another (an old one made an Item Sorter) keeps what it holds, filter and all. */
    @Override
    public boolean shouldChangedStateKeepBlockEntity(BlockState oldState) {
        return oldState.getBlock() instanceof SorterBlock;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SWAPPED, GEAR);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    /** Where registered items leave. "Right" is the viewer's right when looking at the front face. */
    public static Direction registeredSide(BlockState state) {
        Direction facing = state.getValue(FACING);
        Direction right = facing.getCounterClockWise();
        return state.getValue(SWAPPED) ? right.getOpposite() : right;
    }

    public static Direction otherSide(BlockState state) {
        return registeredSide(state).getOpposite();
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SorterBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, ModBlockEntities.SORTER.get(), SorterBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof SorterBlockEntity sorter) {
            player.openMenu(sorter);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    /**
     * Mirrored (a structure placed mirrored), its front turns as a rotation would, and its hand changes too: the
     * registered outlet stays by the chest it fed, now on the other hand (it fed the other chest, r7 review).
     */
    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        BlockState turned = state.rotate(mirror.getRotation(state.getValue(FACING)));
        return mirror == Mirror.NONE ? turned : turned.cycle(SWAPPED);
    }

    /**
     * Broken, it tells a comparator reading it through a block, as a chest does: one there kept its last reading, the
     * block gone (r23 self-review: a removal tells comparators only when what takes its place gives a reading).
     */
    @Override
    public void affectNeighborsAfterRemoval(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos,
            boolean movedByPiston) {
        // PORT: vanilla's part of affectNeighborsAfterRemoval runs in 1.21.1's super.onRemove
        dev.nookworks.port.core.Containers.updateNeighboursAfterDestroy(state, level, pos);
    }

    /** A comparator reads what it holds, as a hopper's (the 2026-11-24 audit: a sorter stands in for a hopper, and gave none). */
    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return net.minecraft.world.inventory.AbstractContainerMenu.getRedstoneSignalFromBlockEntity(level.getBlockEntity(pos));
    }

    // PORT: 1.21.1 calls only onRemove where 26.3 calls the old block entity's preRemoveSideEffects and this
    // block's affectNeighborsAfterRemoval: BlockRemoval runs them in 26.3's order
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        BlockRemoval.onRemove(this, state, level, pos, newState, movedByPiston,
                () -> super.onRemove(state, level, pos, newState, movedByPiston));
    }

    // PORT: 1.21.1 asks every block for a codec (26.3 has none); only the block-list data report reads it
    @Override
    protected MapCodec<? extends SorterBlock> codec() {
        return BlockCodecs.of(this);
    }
}

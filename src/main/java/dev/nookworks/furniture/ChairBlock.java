package dev.nookworks.furniture;

import java.util.Map;

import dev.nookworks.block.Clicks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import dev.nookworks.port.core.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import com.mojang.serialization.MapCodec;
import dev.nookworks.port.core.BlockCodecs;

/**
 * A wooden chair. Right-click it to sit down, sneak to get up again.
 * <p>
 * The chair itself holds no state about who is on it: sitting spawns a {@link SeatEntity} that lives only as
 * long as the rider does, which keeps the block a plain decorative block and means a chair broken out from
 * under somebody simply drops them.
 */
public class ChairBlock extends HorizontalDirectionalBlock implements SimpleWaterloggedBlock {
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    /** The seat plate's top, in pixels: where {@link SeatEntity#SEAT_HEIGHT} seats its rider for. */
    public static final int CHAIR_SEAT_TOP = 9;

    /**
     * Seat plate and legs, and the back behind the seat on the side the chair faces away from: a chair facing north
     * has its back to the south. By the way it faces. The outline takes in the whole back, up to its crest above the
     * block; what stops a player stays within the block, as before, so a chair is still hopped over as a chair is.
     */
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(
            Shapes.or(Block.box(2.0, 0.0, 2.0, 14.0, 9.0, 14.0), Block.box(2.0, 9.0, 12.0, 14.0, 22.0, 14.0)));
    private static final Map<Direction, VoxelShape> COLLISION = Shapes.rotateHorizontal(
            Shapes.or(Block.box(2.0, 0.0, 2.0, 14.0, 9.0, 14.0), Block.box(2.0, 9.0, 12.0, 14.0, 16.0, 14.0)));

    public ChairBlock(BlockBehaviour.Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, WATERLOGGED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        boolean water = context.getLevel().getFluidState(context.getClickedPos()).getType() == Fluids.WATER;
        return this.defaultBlockState()
                .setValue(FACING, this.facingWhenPlaced(context))
                .setValue(WATERLOGGED, water);
    }

    /**
     * A chair set down beside a table ({@code #nookworks:desks}) faces it (the user, 2026-12-14): set from behind, as one draws a chair up to a
     * desk, it had its back to the desk. Of two tables the one clicked against, else the one looked at most. With no table it looks at you, the
     * way a chair is set out for someone; a Wrench turns it any way.
     */
    protected Direction facingWhenPlaced(BlockPlaceContext context) {
        for (Direction side : context.getNearestLookingDirections()) {
            if (side.getAxis().isHorizontal() && context.getLevel().getBlockState(context.getClickedPos().relative(side)).is(FullTable.TABLES)) {
                return side;
            }
        }
        return context.getHorizontalDirection().getOpposite();
    }

    /** Standing water in the block keeps flowing out of it, as it does from any waterlogged block. */
    @Override
    protected BlockState updateShape(BlockState state, Direction directionToNeighbour, BlockState neighbourState,
            LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        LevelAccessor ticks = level;
        if (state.getValue(WATERLOGGED)) {
            ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        return super.updateShape(state, directionToNeighbour, neighbourState, level, pos, neighbourPos);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    /** How high above the block's floor its rider sits, room overhead allowing. */
    public double seatHeight() {
        return SeatEntity.SEAT_HEIGHT;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return COLLISION.get(state.getValue(FACING));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (player.isSecondaryUseActive() || player.isPassenger()) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        // A seat refused (taken, the ceiling too low) spends the click: from a PASS the server went on to use the held
        // item on the chair, and set a block down against it, while the client had already taken the click as a sit.
        return SeatEntity.sit(level, pos, player) ? InteractionResult.SUCCESS : Clicks.REFUSED;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    /**
     * Its back stands a block high: no way through for mobs, which go round a chair, not over its seat (DECISIONS,
     * "Mobs' way through"). A stool or bench has no back and stays a way over, as low as a step.
     */
    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return this instanceof StoolBlock && super.isPathfindable(state, type);
    }

    // PORT: 1.21.1 asks every block for a codec (26.3 has none); only the block-list data report reads it
    @Override
    protected MapCodec<? extends ChairBlock> codec() {
        return BlockCodecs.of(this);
    }
}

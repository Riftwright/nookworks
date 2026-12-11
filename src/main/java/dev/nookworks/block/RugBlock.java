package dev.nookworks.block;

import dev.nookworks.feature.CarpetUnderlay;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import org.jspecify.annotations.Nullable;

/**
 * A patterned rug (the author 2026-12-11, registry.ModRugs): rugs of one kind laid side by side join into one big rug, its border round
 * the outside only. Each side says whether it joins the next square: that square holds the same rug, or has it laid under
 * a bed or seat standing there ({@link CarpetUnderlay}), so a chair set on a big rug leaves no border round its legs.
 * The textures: tools/textures/gen_rugs.py.
 */
public class RugBlock extends CarpetBlock {
    public static final BooleanProperty NORTH = BlockStateProperties.NORTH;
    public static final BooleanProperty EAST = BlockStateProperties.EAST;
    public static final BooleanProperty SOUTH = BlockStateProperties.SOUTH;
    public static final BooleanProperty WEST = BlockStateProperties.WEST;

    public RugBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(NORTH, false).setValue(EAST, false).setValue(SOUTH, false).setValue(WEST, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState> builder) {
        builder.add(NORTH, EAST, SOUTH, WEST);
    }

    private static @Nullable BooleanProperty side(Direction direction) {
        return switch (direction) {
            case NORTH -> NORTH;
            case EAST -> EAST;
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            default -> null;
        };
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return joined(context.getLevel(), context.getClickedPos(), defaultBlockState());
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
                                     BlockPos neighbourPos, BlockState neighbourState, RandomSource random) {
        BlockState updated = super.updateShape(state, level, ticks, pos, direction, neighbourPos, neighbourState, random);
        BooleanProperty side = side(direction);
        return side == null || !updated.is(this) ? updated : updated.setValue(side, joins(level, pos, direction));
    }

    /** {@code state} with each side set by what is beside {@code pos} now. */
    public BlockState joined(BlockGetter level, BlockPos pos, BlockState state) {
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            state = state.setValue(side(direction), joins(level, pos, direction));
        }
        return state;
    }

    private boolean joins(BlockGetter level, BlockPos pos, Direction direction) {
        BlockPos next = pos.relative(direction);
        if (level.getBlockState(next).is(this)) {
            return true;
        }
        BlockState under = CarpetUnderlay.underAnywhere(level, next);
        return under != null && under.is(this);
    }
}

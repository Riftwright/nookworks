package dev.nookworks.block;

import org.jspecify.annotations.Nullable;

import dev.nookworks.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Gas Lamp (the user, 2026-12-01: 「ガスランプもいいよね。でも消えちゃうのは使いにくいな」, then 「ガスランプは試作作ってみて」,
 * and of the first try, with photographs of antique chimney lamps and a gas lantern: 「なんかこういう感じのアンティークな奴を
 * 想像してた」): a table lamp - a glass chimney, round below and tall above, set in a brass crown on a brass burner with a
 * knob at its side, over a round brass foot; a gas flame burning inside. It never goes out of itself - there is no fuel
 * to run dry: a click turns its gas off and on (the knob; the Kitchen Tap's squeak), and a redstone signal coming lights
 * it, one going puts it out, as a Filament Bulb. Set down, it is lit. It stands on a block's top, a table, a post.
 * Lit, it gives a lantern's light. Models: tools/textures/gen_gas_lamp.py.
 */
public class GasLampBlock extends Block implements SimpleWaterloggedBlock {
    public static final int LIGHT_LEVEL = 15;
    /** Toward whoever set it down: its knob is at their side of it. */
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** Its gas on, the flame burning. */
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    /** Whether a redstone signal reached it when it last looked: only a change switches it (as the Filament Bulb). */
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    /** The foot and burner, the chimney over them. */
    private static final VoxelShape SHAPE = Shapes.or(Block.box(4.5, 0, 4.5, 11.5, 4.75, 11.5), Block.box(5.75, 4.75, 5.75, 10.25, 16, 10.25));

    public GasLampBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH)
                .setValue(LIT, true).setValue(POWERED, false).setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT, POWERED, WATERLOGGED);
    }

    /** Its light: a lantern's, lit; none with its gas off. */
    public static int light(BlockState state) {
        return state.getValue(LIT) ? LIGHT_LEVEL : 0;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        BlockState state = this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite())
                .setValue(WATERLOGGED, level.getFluidState(pos).isSourceOfType(Fluids.WATER)).setValue(POWERED, level.hasNeighborSignal(pos));
        return state.canSurvive(level, pos) ? state : null;
    }

    /** It stands on what holds a lantern up: a block's top, a table, a post. */
    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return Block.canSupportCenter(level, pos.below(), Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side,
            BlockPos neighbourPos, BlockState neighbourState, RandomSource random) {
        if (state.getValue(WATERLOGGED)) {
            ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        return side == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, level, ticks, pos, side, neighbourPos, neighbourState, random);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource() : super.getFluidState(state);
    }

    /**
     * A click turns its gas off or on, whatever is in hand, as a lever (the click rules of 2026-11-05; sneak to set a
     * block against it) - by a player who may build there, as the Filament Bulb.
     */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.mayBuild() || !level.mayInteract(player, pos)) {
            return InteractionResult.PASS;
        }
        if (level instanceof ServerLevel server) {
            switchTo(server, pos, state.cycle(LIT));
            server.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
        }
        return InteractionResult.SUCCESS;
    }

    /** Set down, it notes the signal there as it stands, and stays lit. */
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean movedByPiston) {
        if (!old.is(this) && level instanceof ServerLevel server && server.hasNeighborSignal(pos) != state.getValue(POWERED)) {
            server.setBlock(pos, state.setValue(POWERED, server.hasNeighborSignal(pos)), Block.UPDATE_CLIENTS);
        }
    }

    /** A signal come lights it; a signal gone puts it out - only as the signal changes, so a hand still switches it between. */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation,
            boolean movedByPiston) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        boolean signal = server.hasNeighborSignal(pos);
        if (signal != state.getValue(POWERED)) {
            switchTo(server, pos, state.setValue(POWERED, signal).setValue(LIT, signal));
        }
    }

    /** Set to {@code state}, with the squeak of its knob turned when that lights it or puts it out. */
    private static void switchTo(ServerLevel level, BlockPos pos, BlockState state) {
        if (level.getBlockState(pos).getValue(LIT) != state.getValue(LIT)) {
            level.playSound(null, pos, ModSounds.GAS_LAMP_TURN.get(), SoundSource.BLOCKS, 0.6F, state.getValue(LIT) ? 1.1F : 0.95F);
        }
        level.setBlock(pos, state, Block.UPDATE_ALL);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    /** As a lantern: no way through for a mob. */
    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }
}

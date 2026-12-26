package dev.nookworks.crop;

import org.jspecify.annotations.Nullable;

import dev.nookworks.registry.ModCrops;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.CommonHooks;
import dev.nookworks.port.core.BlockShapes;
import com.mojang.serialization.MapCodec;
import dev.nookworks.port.core.BlockCodecs;

/**
 * Rice, the lower half: planted in a block of standing water one deep, on soil (dirt, grass, farmland, mud, clay). It
 * grows through four stages, then heads up into the block above ({@link RicePaniclesBlock}); the panicles ripen
 * gold and are the harvest. The plant itself stays when they are cut, and heads up again.
 * <p>
 * It stands in its water: the block is always a water source, like seagrass, and turns back into water when broken.
 */
public class RiceBlock extends BushBlock implements BonemealableBlock, LiquidBlockContainer {
    public static final int MAX_AGE = 3;
    public static final IntegerProperty AGE = BlockStateProperties.AGE_3;
    /** One random tick in this many grows it a stage, in good light: about as quick as wheat. */
    static final int GROWTH_CHANCE = 5;
    /** As tall as the plant is drawn at each stage (KitchenTests holds them together). */
    private static final VoxelShape[] SHAPES = {BlockShapes.column(8.0, 0.0, 7.0), BlockShapes.column(10.0, 0.0, 11.0),
            BlockShapes.column(12.0, 0.0, 15.0), BlockShapes.column(12.0, 0.0, 16.0)};

    public RiceBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(AGE, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AGE);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(AGE)];
    }

    /**
     * Where rice may be planted: a paddy's floor with its water over it. PORT: the water is asked for here too, where
     * another mod's farm machine asks - Industrial Foregoing's Plant Sower sets a plant on whatever soil will have it, and
     * rice on dry farmland was a spring there (2026-12-16). What stands already asks its floor alone ({@link #canSurvive}).
     */
    @Override
    protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
        return isFloor(state) && flooded(level, pos.above());
    }

    private static boolean isFloor(BlockState state) {
        // Mud and clay are not #dirt, but they are what a paddy is floored with. Grass, podzol and mycelium are no longer
        // #dirt in 26.3 (they are #grass_blocks), so a flooded field of grass is named apart. PORT: 1.21.1's #dirt has them.
        return state.is(BlockTags.DIRT) || state.getBlock() instanceof FarmBlock || state.is(Blocks.MUD)
                || state.is(Blocks.CLAY);
    }

    /** Whether the cell at {@code pos} holds a water source with no liquid over it. */
    private static boolean flooded(BlockGetter level, BlockPos pos) {
        FluidState water = level.getFluidState(pos);
        return water.is(FluidTags.WATER) && water.isSource() && level.getFluidState(pos.above()).isEmpty();
    }

    /** Only into a full block of water with open air above: rice wants its feet wet and its head dry. */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        FluidState water = context.getLevel().getFluidState(context.getClickedPos());
        BlockPos above = context.getClickedPos().above();
        return water.is(FluidTags.WATER) && water.isSource() && context.getLevel().getFluidState(above).isEmpty()
                ? super.getStateForPlacement(context) : null;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        // the soil has its say first, as BushBlock lets it (another mod's farmland)
        BlockState soil = level.getBlockState(pos.below());
        var decision = soil.canSustainPlant(level, pos.below(), Direction.UP, state);
        return (decision.isDefault() ? isFloor(soil) : decision.isTrue()) && level.getFluidState(pos.above()).isEmpty();
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState neighbourState, LevelAccessor level,
            BlockPos pos, BlockPos neighbourPos) {
        LevelAccessor ticks = level;
        BlockState result = super.updateShape(state, side, neighbourState, level, pos, neighbourPos);
        ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        if (result.isAir()) {
            // Drowned or cut off from its soil: it comes away next tick, dropping what it would if broken (a grain
            // at least), and leaves its water behind. Doing it here would lose the drops: there is no level to drop in.
            ticks.scheduleTick(pos, this, 1);
            return state;
        }
        return result;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.canSurvive(level, pos)) {
            level.destroyBlock(pos, true); // the loot, and the water it stood in (its fluid state) stays
        } else {
            super.tick(state, level, pos, random);
        }
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return Fluids.WATER.getSource(false);
    }

    @Override
    public boolean canPlaceLiquid(@Nullable Player user, BlockGetter level, BlockPos pos, BlockState state, Fluid type) {
        return false;
    }

    @Override
    public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid) {
        return false;
    }

    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return true;
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        // its own stages, then heading up; the heads above ripen on their own ticks (this one ripening them too, they
        // ripened twice as fast as the plant grew). NeoForge's crop events ask and are told, as for vanilla's crops.
        if (level.getRawBrightness(pos.above(), 0) >= 9
                && (state.getValue(AGE) < MAX_AGE || level.getBlockState(pos.above()).isAir())
                && CommonHooks.canCropGrow(level, pos, state, random.nextInt(GROWTH_CHANCE) == 0)
                && grow(level, pos, state)) {
            CommonHooks.fireCropGrowPost(level, pos, state);
        }
    }

    /** One step: a stage of the plant, then heading up, then a stage of the heads above. */
    static boolean grow(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getValue(AGE) < MAX_AGE) {
            level.setBlock(pos, state.setValue(AGE, state.getValue(AGE) + 1), Block.UPDATE_CLIENTS);
            return true;
        }
        BlockPos above = pos.above();
        BlockState top = level.getBlockState(above);
        if (top.isAir()) {
            level.setBlock(above, ModCrops.RICE_PANICLES.get().defaultBlockState(), Block.UPDATE_ALL);
            return true;
        }
        if (top.getBlock() instanceof RicePaniclesBlock && top.getValue(RicePaniclesBlock.AGE) < RicePaniclesBlock.MAX_AGE) {
            level.setBlock(above, top.setValue(RicePaniclesBlock.AGE, top.getValue(RicePaniclesBlock.AGE) + 1), Block.UPDATE_CLIENTS);
            return true;
        }
        return false;
    }

    /** Whether {@link #grow} would do anything. */
    static boolean canGrow(LevelReader level, BlockPos pos, BlockState state) {
        if (state.getValue(AGE) < MAX_AGE) {
            return true;
        }
        BlockState top = level.getBlockState(pos.above());
        return top.isAir() || top.getBlock() instanceof RicePaniclesBlock && top.getValue(RicePaniclesBlock.AGE) < RicePaniclesBlock.MAX_AGE;
    }

    @Override
    public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state) {
        return canGrow(level, pos, state);
    }

    @Override
    public boolean isBonemealSuccess(Level level, RandomSource random, BlockPos pos, BlockState state) {
        return true;
    }

    @Override
    public void performBonemeal(ServerLevel level, RandomSource random, BlockPos pos, BlockState state) {
        grow(level, pos, state);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(ModCrops.BROWN_RICE.get());
    }

    // PORT: 1.21.1 asks every block for a codec (26.3 has none); only the block-list data report reads it
    @Override
    protected MapCodec<? extends RiceBlock> codec() {
        return BlockCodecs.of(this);
    }
}

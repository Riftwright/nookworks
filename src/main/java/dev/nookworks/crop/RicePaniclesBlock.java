package dev.nookworks.crop;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.CommonHooks;

import dev.nookworks.registry.ModCrops;
import dev.nookworks.port.core.BlockShapes;
import com.mojang.serialization.MapCodec;
import dev.nookworks.port.core.BlockCodecs;

/**
 * Rice, the upper half: the heads, on a full-grown {@link RiceBlock}. Green at first, gold and hanging when ripe.
 * Ripe, they drop 2-4 rice (more with Fortune); before that, nothing. The plant below stays and heads up again.
 */
public class RicePaniclesBlock extends BushBlock implements BonemealableBlock {
    public static final int MAX_AGE = 3;
    public static final IntegerProperty AGE = BlockStateProperties.AGE_3;
    /** As tall as the heads and leaves are drawn at each stage (KitchenTests holds them together). */
    private static final VoxelShape[] SHAPES = {BlockShapes.column(12.0, 0.0, 12.0), BlockShapes.column(12.0, 0.0, 15.0),
            BlockShapes.column(12.0, 0.0, 15.0), BlockShapes.column(12.0, 0.0, 16.0)};

    public RicePaniclesBlock(Properties properties) {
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

    /** Only on a full-grown plant. */
    @Override
    protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getBlock() instanceof RiceBlock && state.getValue(RiceBlock.AGE) == RiceBlock.MAX_AGE;
    }

    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return state.getValue(AGE) < MAX_AGE;
    }

    /** They ripen as the plant grows, NeoForge's crop events asked and told as for vanilla's crops. */
    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(AGE) < MAX_AGE && level.getRawBrightness(pos, 0) >= 9
                && CommonHooks.canCropGrow(level, pos, state, random.nextInt(RiceBlock.GROWTH_CHANCE) == 0)) {
            level.setBlock(pos, state.setValue(AGE, state.getValue(AGE) + 1), Block.UPDATE_CLIENTS);
            CommonHooks.fireCropGrowPost(level, pos, state);
        }
    }

    @Override
    public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state) {
        return state.getValue(AGE) < MAX_AGE;
    }

    @Override
    public boolean isBonemealSuccess(Level level, RandomSource random, BlockPos pos, BlockState state) {
        return true;
    }

    @Override
    public void performBonemeal(ServerLevel level, RandomSource random, BlockPos pos, BlockState state) {
        level.setBlock(pos, state.setValue(AGE, Math.min(MAX_AGE, state.getValue(AGE) + 1)), Block.UPDATE_CLIENTS);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(ModCrops.BROWN_RICE.get());
    }

    /** Picked ripe by a player: one more of their {@code nookworks:crops_harvested} ({@link dev.nookworks.crop.Harvests}). */
    @Override
    public void playerDestroy(net.minecraft.world.level.Level level, net.minecraft.world.entity.player.Player player, BlockPos pos,
            BlockState state, net.minecraft.world.level.block.entity.@org.jspecify.annotations.Nullable BlockEntity blockEntity,
            ItemStack destroyedWith) {
        super.playerDestroy(level, player, pos, state, blockEntity, destroyedWith);
        if (state.getValue(AGE) >= MAX_AGE) {
            if (player instanceof net.minecraft.server.level.ServerPlayer server) {
                Harvests.picked(server); // PORT: 1.21.1 hands the player and level as such, on both sides
            }
        }
    }

    // PORT: 1.21.1 asks every block for a codec (26.3 has none); only the block-list data report reads it
    @Override
    protected MapCodec<? extends RicePaniclesBlock> codec() {
        return BlockCodecs.of(this);
    }
}

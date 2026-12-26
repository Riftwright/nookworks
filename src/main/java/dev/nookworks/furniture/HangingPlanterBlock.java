package dev.nookworks.furniture;

import dev.nookworks.block.RopeBlock;
import dev.nookworks.item.WoolShearsItem;
import dev.nookworks.registry.GlazedPots;
import dev.nookworks.registry.ModSounds;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.CommonHooks;

/**
 * Hanging Planter: a glazed bowl on four cords, hung from whatever is above it (anything a lantern can hang from,
 * a chain, a rope), with a trailing plant spilling over the rim. Decoration only. It falls if what holds it goes.
 * <p>
 * The plant grows down below it, now and then or with bone meal, a block at a time ({@link TrailingPlantBlock}) up
 * to {@link #MAX_TRAIL} blocks, and stops at anything in its way. The Fine Shears on the planter or its strands trim it
 * ({@link #TRIMMED}): it grows no further by itself, as a vine cut with them (the user, 2026-11-29; theirs alone, 2026-12-04).
 */
public class HangingPlanterBlock extends Block implements BonemealableBlock {
    /** The bowl and the cords to the hook: you walk under the trailing leaves, not into them. */
    private static final VoxelShape SHAPE = Shapes.or(Block.box(3, 2, 3, 13, 8, 13), Block.box(7, 8, 7, 9, 16, 9));
    /** How many blocks the plant trails down below the planter at most. */
    public static final int MAX_TRAIL = 3;
    /** One random tick in this many grows the plant: a block every few minutes. */
    private static final int GROWTH_CHANCE = 5;
    /**
     * Cut with shears: the plant keeps the length it has and grows no more by itself. Bone meal still grows it, as it
     * does a vine's tip cut with shears. Taken down and hung again, the planter grows again.
     */
    public static final BooleanProperty TRIMMED = BooleanProperty.create("trimmed");

    public HangingPlanterBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(TRIMMED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TRIMMED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return Block.canSupportCenter(level, pos.above(), Direction.DOWN) || level.getBlockState(pos.above()).getBlock() instanceof ChainBlock
                || level.getBlockState(pos.above()).getBlock() instanceof RopeBlock;
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction side, BlockPos neighbourPos, BlockState neighbourState, RandomSource random) {
        return side == Direction.UP && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, level, ticks, pos, side, neighbourPos, neighbourState, random);
    }

    /** The strands this planter grows. */
    public TrailingPlantBlock trail() {
        return GlazedPots.trailOf(this);
    }

    /** Where the plant under the planter at {@code pos} would grow next, or null if it is full grown or blocked. */
    public static BlockPos growthSpot(LevelReader level, BlockPos pos) {
        if (!(level.getBlockState(pos).getBlock() instanceof HangingPlanterBlock planter)) {
            return null;
        }
        BlockPos cursor = pos.below();
        for (int i = 0; i < MAX_TRAIL; i++, cursor = cursor.below()) {
            if (!level.getBlockState(cursor).is(planter.trail())) {
                return !level.isOutsideBuildHeight(cursor) && level.isEmptyBlock(cursor) ? cursor : null;
            }
        }
        return null;
    }

    /** Grows the plant under the planter at {@code pos} a block further down, if it can. */
    public static boolean grow(ServerLevel level, BlockPos pos) {
        BlockPos spot = growthSpot(level, pos);
        if (spot == null) {
            return false;
        }
        level.setBlockAndUpdate(spot, ((HangingPlanterBlock) level.getBlockState(pos).getBlock()).trail().defaultBlockState());
        return true;
    }

    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return !state.getValue(TRIMMED);
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(TRIMMED)) {
            return;
        }
        BlockPos spot = growthSpot(level, pos);
        // another mod may stop it, or hurry it, as our corn and rice (a season, a greenhouse)
        if (spot != null && CommonHooks.canCropGrow(level, spot, state, random.nextInt(GROWTH_CHANCE) == 0) && grow(level, pos)) {
            CommonHooks.fireCropGrowPost(level, spot, state);
        }
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit) {
        return trim(stack, level, pos, pos, player, hand, hit.getDirection());
    }

    /**
     * The Fine Shears used on the planter at {@code planter} (or on its strands, at {@code clicked}) trim it, with
     * vanilla's sound of a vine's tip cut and a use of the shears. Theirs alone, as a vine's cut (the user, 2026-12-04):
     * vanilla's and other mods' shears do nothing to it. Changing a block, so not in adventure mode, as vanilla's trim.
     * Already trimmed, or not the Fine Shears: nothing.
     */
    static InteractionResult trim(ItemStack held, Level level, BlockPos planter, BlockPos clicked, Player player,
            InteractionHand hand, Direction face) {
        BlockState state = level.getBlockState(planter);
        if (!(held.getItem() instanceof WoolShearsItem) || !(state.getBlock() instanceof HangingPlanterBlock)
                || state.getValue(TRIMMED) || !player.mayUseItemAt(clicked, face, held)) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        level.setBlockAndUpdate(planter, state.setValue(TRIMMED, true));
        level.playSound(null, clicked, ModSounds.PLANT_SNIP.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
        level.gameEvent(GameEvent.BLOCK_CHANGE, planter, GameEvent.Context.of(player, state.setValue(TRIMMED, true)));
        if (player instanceof ServerPlayer server) {
            CriteriaTriggers.ITEM_USED_ON_BLOCK.trigger(server, clicked, held);
        }
        held.hurtAndBreak(1, player, hand);
        return InteractionResult.SUCCESS;
    }

    @Override
    public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state, BonemealSource source) {
        return growthSpot(level, pos) != null;
    }

    @Override
    public boolean isBonemealSuccess(Level level, RandomSource random, BlockPos pos, BlockState state, BonemealSource source) {
        return true;
    }

    @Override
    public void performBonemeal(ServerLevel level, RandomSource random, BlockPos pos, BlockState state, BonemealSource source) {
        grow(level, pos);
    }

    /** It hangs at a mob's head height: no way through (as a hanging lantern). (DECISIONS, "Mobs' way through") */
    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }
}

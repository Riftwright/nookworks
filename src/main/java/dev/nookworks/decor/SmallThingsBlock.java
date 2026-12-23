package dev.nookworks.decor;

import java.util.List;
import java.util.function.BiConsumer;

import org.jspecify.annotations.Nullable;

import dev.nookworks.cooking.TrayBlock;
import dev.nookworks.registry.ModSounds;
import dev.nookworks.rope.HeldClick;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.LevelAccessor;
import dev.nookworks.port.core.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;
import net.minecraft.world.ItemInteractionResult;
import dev.nookworks.port.core.BlockRemoval;
import dev.nookworks.port.core.RemovalHooks;
import com.mojang.serialization.MapCodec;
import dev.nookworks.port.core.BlockCodecs;

/**
 * Small things of different kinds standing on one block ({@link SmallThings}): each is worked as where it stands alone, by
 * aiming at it - a glass poured into, drunk from, a flower stood in it; a bottle or a dish taken up with an empty hand, any
 * of them with a sneaking one; the candles lit and put out together, as candles on a block are. A sea pickle or a turtle
 * egg among other things is there to be looked at: an egg neither hatches nor is trodden on.
 * <p>
 * It is in {@code #minecraft:candles}, by which vanilla knows candles that are lit (a splash of water puts them out), and
 * is lit only while candles stand in it.
 */
public class SmallThingsBlock extends BaseEntityBlock implements RemovalHooks {
    /** The side whoever set the first thing down stood on: the front. */
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** How many candles stand here: lit, they give three of light each, as vanilla's. */
    public static final IntegerProperty CANDLES = IntegerProperty.create("candles", 0, SmallThings.MOST);
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    /** A bottle that glows stands here ({@link BottleLook#glows}). */
    public static final BooleanProperty GLOWS = BooleanProperty.create("glows");
    /** With nothing in it, as no player leaves it: something to aim at, so that it can be broken. */
    private static final VoxelShape NOTHING = Block.box(5, 0, 5, 11, 4, 11);

    public SmallThingsBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(CANDLES, 0).setValue(LIT, false)
                .setValue(GLOWS, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, CANDLES, LIT, GLOWS);
    }

    /** The state that holds {@code things}, its candles lit if {@code lit}. */
    static BlockState state(List<ItemStack> things, Direction facing, boolean lit) {
        int candles = (int) things.stream().filter(SmallThings.CANDLE::is).count();
        return dev.nookworks.registry.ModBlocks.SMALL_THINGS.get().defaultBlockState().setValue(FACING, facing).setValue(CANDLES, candles)
                .setValue(LIT, lit && candles > 0).setValue(GLOWS, things.stream().anyMatch(BottleLook::glows));
    }

    /** The light {@code state} gives: its candles', or a glowing bottle's. */
    public static int light(BlockState state) {
        return Math.max(state.getValue(LIT) ? 3 * state.getValue(CANDLES) : 0, state.getValue(GLOWS) ? BottleLook.LIGHT : 0);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return level.getBlockEntity(pos) instanceof SmallThingsBlockEntity set && set.count() > 0 ? set.outline() : NOTHING;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return level.getBlockEntity(pos) instanceof SmallThingsBlockEntity set && set.count() > 0 ? set.solid() : NOTHING;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return Block.canSupportCenter(level, pos.below(), Direction.UP) || Block.canSupportRigidBlock(level, pos.below());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState neighbourState, LevelAccessor level,
            BlockPos pos, BlockPos neighbourPos) {
        return side == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, side, neighbourState, level, pos, neighbourPos);
    }

    /** What stands in a bottle of experience may change while nobody sees it, as in bottles alone. */
    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof SmallThingsBlockEntity set) {
            set.wonder(random, Vases.WONDER_ODDS, () -> !Vases.seen(level, pos));
        }
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        InteractionResult result = tend(level, pos, player, hand, stack, hit);
        return result == null ? ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION : dev.nookworks.port.core.ItemInteractions.of(result);
    }

    /**
     * What {@code held} does to the thing clicked: water or a drink poured into a vessel or taken up from it (a bottle used
     * sneaking is set down beside it instead, where the world sets bottles down, as at glasses alone), a flower stood in a vessel or a bottle and its stem cut, a dish in
     * a bowl set beside the one clicked. Null for none of these.
     */
    static @Nullable InteractionResult tend(Level level, BlockPos pos, Player player, InteractionHand hand, ItemStack held, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof SmallThingsBlockEntity set) || held.isEmpty()) {
            return null;
        }
        int place = set.placeAt(hit);
        boolean setDown = player.isSecondaryUseActive() && SmallThings.BOTTLE.is(held) && SmallThings.BOTTLE.allowed();
        if (!setDown && SmallThings.VESSEL.is(set.thing(place))) {
            InteractionResult poured = TablewareBlock.pour(level, pos, player, hand, held, place);
            if (poured != null) {
                return poured;
            }
        }
        if (!player.isSecondaryUseActive() && SmallThings.BOWL.is(set.thing(place)) && SmallThings.BOWL.is(held)) {
            InteractionResult joined = SmallThings.join(level, pos, hit.getDirection(), player, held, SmallThings.BOWL);
            return joined == InteractionResult.CONSUME ? null : joined; // two there: the third is eaten, as beside two alone
        }
        if (held.getItem() instanceof BucketItem && !held.is(net.minecraft.world.item.Items.BUCKET)) {
            return InteractionResult.CONSUME; // no glass takes a bucketful, and on the floor it would wash them all away
        }
        return VaseHolder.tend(level, pos, player, hand, held, place, set);
    }

    /**
     * An empty hand on the thing clicked: the flower in it comes out; a bottle or a dish is taken up, as any of them is
     * sneaking; a drink is drunk; lit candles are put out.
     */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty() || !player.mayBuild() || !(level.getBlockEntity(pos) instanceof SmallThingsBlockEntity set)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide() && HeldClick.emptied(player)) {
            return InteractionResult.SUCCESS; // the press that put the last one there, not one to take it back
        }
        int place = set.placeAt(hit);
        ItemStack thing = set.thing(place);
        if (thing.isEmpty()) {
            return InteractionResult.PASS;
        }
        if (set.vases().has(place)) {
            if (!level.isClientSide() && VaseHolder.takeOut(level, pos, player, place, set)) {
                TrayBlock.keepHandEmpty(player.getInventory());
            }
            return InteractionResult.SUCCESS;
        }
        if (player.isSecondaryUseActive() || SmallThings.kind(thing).lifts()) {
            return takeUp(level, pos, player, place);
        }
        if (SmallThings.CANDLE.is(thing) && state.getValue(LIT)) {
            putOut(state, level, pos, set, player);
            return InteractionResult.SUCCESS;
        }
        return SmallThings.VESSEL.is(thing) ? sip(level, pos, player, place, set) : InteractionResult.PASS;
    }

    private static InteractionResult takeUp(Level level, BlockPos pos, Player player, int place) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        ItemStack taken = SmallThings.take(level, pos, place);
        if (!taken.isEmpty() && !player.getInventory().add(taken)) {
            player.drop(taken, false);
        }
        TrayBlock.keepHandEmpty(player.getInventory());
        if (SmallThings.BOWL.is(taken)) {
            level.playSound(null, pos, ModSounds.TRAY_KNOCK.get(), SoundSource.BLOCKS, 0.3F, 1.25F);
        } else if (SmallThings.BOTTLE.is(taken) || SmallThings.VESSEL.is(taken)) {
            level.playSound(null, pos, ModSounds.PLACED_BOTTLES_CLINK.get(), SoundSource.BLOCKS, 0.4F, 1.2F);
        } else {
            SmallThings.kind(taken).sound(level, pos, taken); // a candle's own, an egg's
        }
        level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
        return InteractionResult.SUCCESS;
    }

    /** The drink in the vessel at {@code place} drunk, when it has a sip ({@link TablewareDrinks}). */
    private static InteractionResult sip(Level level, BlockPos pos, Player player, int place, SmallThingsBlockEntity set) {
        InteractionResult taken = TablewareDrinks.taken(level, pos, player, place);
        if (taken != null) {
            return taken;
        }
        Fluid liquid = set.liquid(place);
        TablewareDrinks.Sip sip = liquid == null ? null : TablewareDrinks.sip(liquid);
        BlockState vessel = SmallThings.VESSEL.look(set.thing(place), level.getBlockState(pos).getValue(FACING), false, false);
        if (sip == null || vessel == null) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (sip.drink(player, liquid, vessel)) {
            set.setLiquid(place, null);
            level.playSound(null, pos, SoundEvents.GENERIC_DRINK, SoundSource.PLAYERS, 0.6F,
                    1.0F + (level.getRandom().nextFloat() - 0.5F) * 0.2F);
            level.gameEvent(player, GameEvent.DRINK, pos);
        }
        return InteractionResult.SUCCESS;
    }

    /** Flint and steel, a fire charge, anything that lights a candle. */
    @Override
    public @Nullable BlockState getToolModifiedState(BlockState state, UseOnContext context, ItemAbility ability, boolean simulate) {
        if (ability == ItemAbilities.FIRESTARTER_LIGHT && context.getItemInHand().canPerformAction(ability)
                && state.getValue(CANDLES) > 0 && !state.getValue(LIT)) {
            return state.setValue(LIT, true);
        }
        return super.getToolModifiedState(state, context, ability, simulate);
    }

    /** A burning arrow lights the candles, as it does candles alone. */
    @Override
    protected void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        if (!level.isClientSide() && projectile.isOnFire() && state.getValue(CANDLES) > 0 && !state.getValue(LIT)) {
            level.setBlock(hit.getBlockPos(), state.setValue(LIT, true), Block.UPDATE_ALL_IMMEDIATE);
        }
    }

    /** A gust of wind puts them out. */
    @Override
    protected void onExplosionHit(BlockState state, Level level, BlockPos pos, Explosion explosion, BiConsumer<ItemStack, BlockPos> onHit) {
        if (explosion.canTriggerBlocks() && state.getValue(LIT) && level.getBlockEntity(pos) instanceof SmallThingsBlockEntity set) {
            putOut(state, level, pos, set, null);
        }
        super.onExplosionHit(state, level, pos, explosion, onHit);
    }

    /** The candles put out, all of them, with a wisp of smoke from each. */
    private static void putOut(BlockState state, Level level, BlockPos pos, SmallThingsBlockEntity set, @Nullable Player player) {
        forWicks(pos, set, (x, z) -> level.addParticle(ParticleTypes.SMOKE, x, pos.getY() + 0.5, z, 0, 0.1F, 0));
        level.setBlock(pos, state.setValue(LIT, false), Block.UPDATE_ALL_IMMEDIATE);
        level.playSound(null, pos, SoundEvents.CANDLE_EXTINGUISH, SoundSource.BLOCKS, 1.0F, 1.0F);
        level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
    }

    private interface Wick {
        void at(double x, double z);
    }

    private static void forWicks(BlockPos pos, SmallThingsBlockEntity set, Wick wick) {
        double[][] spots = set.spots();
        for (int i = 0; i < spots.length; i++) {
            if (SmallThings.CANDLE.is(set.thing(i))) {
                wick.at(pos.getX() + spots[i][0] / 16, pos.getZ() + spots[i][1] / 16);
            }
        }
    }

    /** Each candle's flame, now and then its smoke and its crackle: as vanilla's candles. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(LIT) && level.getBlockEntity(pos) instanceof SmallThingsBlockEntity set) {
            double y = pos.getY() + 0.5;
            forWicks(pos, set, (x, z) -> {
                float chance = random.nextFloat();
                if (chance < 0.3F) {
                    level.addParticle(ParticleTypes.SMOKE, x, y, z, 0, 0, 0);
                    if (chance < 0.17F) {
                        level.playLocalSound(x, y, z, SoundEvents.CANDLE_AMBIENT, SoundSource.BLOCKS, 1.0F + random.nextFloat(),
                                random.nextFloat() * 0.7F + 0.3F, false);
                    }
                }
                level.addParticle(ParticleTypes.SMALL_FLAME, x, y, z, 0, 0, 0);
            });
        }
    }

    /** The sound of the first thing set down: a glass's, a candle's. */
    @Override
    public SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, @Nullable Entity entity) {
        if (level.getBlockEntity(pos) instanceof SmallThingsBlockEntity set && set.count() > 0) {
            ItemStack first = set.thing(0);
            BlockState look = SmallThings.kind(first).look(first, Direction.NORTH, false, false);
            if (look != null) {
                return look.getSoundType();
            }
        }
        return super.getSoundType(state, level, pos, entity);
    }

    /** The pick-block key gives the last thing set down. */
    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos) instanceof SmallThingsBlockEntity set && set.count() > 0 ? picked(set.thing(set.count() - 1)) : ItemStack.EMPTY;
    }

    /** With a player aiming at it, what they aim at: the flower in a thing, or the thing. */
    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        if (level.getBlockEntity(pos) instanceof SmallThingsBlockEntity set
                && target instanceof BlockHitResult hit && hit.getBlockPos().equals(pos)) {
            int place = set.placeAt(hit);
            ItemStack flower = set.flower(place);
            return flower.isEmpty() ? picked(set.thing(place)) : flower.copy();
        }
        return super.getCloneItemStack(state, target, level, pos, player);
    }

    /** A vessel without its drink, as one picked where it stands alone. */
    private static ItemStack picked(ItemStack thing) {
        return SmallThings.VESSEL.is(thing) ? SmallThings.pour(thing, null) : thing.copy();
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SmallThingsBlockEntity(pos, state);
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
    protected MapCodec<? extends SmallThingsBlock> codec() {
        return BlockCodecs.of(this);
    }
}

package dev.nookworks.decor;

import dev.nookworks.registry.ModSounds;
import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.cooking.TrayBlock;
import dev.nookworks.feature.Permission;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.rope.HeldClick;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.common.util.TriState;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.LevelAccessor;
import dev.nookworks.port.core.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import dev.nookworks.port.core.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.minecraft.world.ItemInteractionResult;
import dev.nookworks.port.core.BlockRemoval;
import dev.nookworks.port.core.RemovalHooks;
import com.mojang.serialization.MapCodec;
import dev.nookworks.port.core.BlockCodecs;

/**
 * Bottles set down on a block (the user, 2026-10-12: "置けるタイプの瓶", small - "黄昏の森とかbeautiflyで使える瓶のサイズ
 * 感"). Sneak and right-click the top of a block with a bottle - empty, a potion, honey, oil, anything in
 * {@link BottleLook}'s data map - and it stands there; up to four to a block, each where the last left room. An empty
 * hand takes the last one back up (into the inventory, as a tray's food). What is in each shows in its colour
 * (models: block/placed_bottle_*, tint i for place i). Broken, the bottles drop.
 * <p>
 * A cut flower used on a bottle stands in it as a bud vase (the user, 2026-11-30: 一輪挿し; {@link Vases}), and that
 * bottle loses its cork ({@link #FLOWER}); the flowers are drawn by client/render/PlacedBottlesRenderer. The Fine Shears
 * cut a flower's stem back; an empty hand on a bottle with a flower takes the flower out.
 * <p>
 * Bottles of experience give light, as a torch does (the user, 2026-12-01: 「経験値入りの瓶やエンチャント瓶を置いたときに、
 * めちゃくちゃ光るように…松明と同じくらい」): {@link #LIT} while any bottle there glows ({@link BottleLook#glows}).
 */
public class PlacedBottlesBlock extends BaseEntityBlock implements RemovalHooks {
    public static final int MAX = 4;
    public static final IntegerProperty BOTTLES = IntegerProperty.create("bottles", 1, MAX);
    public static final List<BooleanProperty> FILLED = List.of(BooleanProperty.create("filled_0"), BooleanProperty.create("filled_1"),
            BooleanProperty.create("filled_2"), BooleanProperty.create("filled_3"));
    /** A flower stands in the bottle: it has no cork (models: block/placed_bottle_cork_i, shown only without). */
    public static final List<BooleanProperty> FLOWER = List.of(BooleanProperty.create("flower_0"), BooleanProperty.create("flower_1"),
            BooleanProperty.create("flower_2"), BooleanProperty.create("flower_3"));
    /** One of the bottles glows ({@link BottleLook#glows}): the block gives {@link BottleLook#LIGHT}. */
    public static final BooleanProperty LIT = net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;
    /** What may stand in a bottle as a bud vase: a Cut Flower or a Dead Twig ({@link Vases#STANDS}). */
    public static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> VASE_FLOWERS = Vases.STANDS;
    /** Where each stands, its centre in pixels: two to the back, two to the front, a little out of line. */
    public static final double[][] AT = {{5.0, 5.0}, {11.0, 4.5}, {4.5, 11.0}, {11.0, 11.5}};
    /** The bottles alone, by how many stand: what is walked against. */
    private static final VoxelShape[] SHAPES = new VoxelShape[MAX];
    /** The bottles' mouth, where a flower's stem leaves it, in pixels up. */
    public static final double MOUTH = 4.5;

    static {
        VoxelShape shape = Shapes.empty();
        for (int i = 0; i < MAX; i++) {
            shape = Shapes.or(shape, Block.box(AT[i][0] - 1.5, 0, AT[i][1] - 1.5, AT[i][0] + 1.5, 6, AT[i][1] + 1.5));
            SHAPES[i] = shape;
        }
    }

    public PlacedBottlesBlock(Properties properties) {
        super(properties);
        BlockState state = this.stateDefinition.any().setValue(BOTTLES, 1).setValue(LIT, false);
        for (BooleanProperty filled : FILLED) {
            state = state.setValue(filled, false);
        }
        for (BooleanProperty flower : FLOWER) {
            state = state.setValue(flower, false);
        }
        this.registerDefaultState(state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BOTTLES, LIT);
        FILLED.forEach(builder::add);
        FLOWER.forEach(builder::add);
    }

    /**
     * Ticks now and then while a flower stands in a bottle, for experience's wonder: what stands in a bottle of
     * experience may change, while nobody sees it ({@link Vases.Water#WONDER}). Any bottle with a flower, filled or not:
     * a pack's may say "wonder" with no colour (r26).
     */
    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        for (int i = 0; i < MAX; i++) {
            if (state.getValue(FLOWER.get(i))) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof PlacedBottlesBlockEntity bottles) {
            bottles.wonder(random, Vases.WONDER_ODDS, () -> !Vases.seen(level, pos));
        }
    }

    /** Which bottle a click at {@code hit} on the block at {@code pos} is on, by {@code player} ({@link VaseHolder#pick}). */
    static int placeAt(BlockHitResult hit, BlockPos pos, int count, @Nullable Player player, PlacedBottlesBlockEntity bottles) {
        return VaseHolder.pick(hit, pos, java.util.Arrays.copyOf(AT, count), MOUTH, bottles);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        InteractionResult result = tend(level, pos, player, hand, stack, hit);
        return result == null ? ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION : dev.nookworks.port.core.ItemInteractions.of(result);
    }

    /**
     * A cut flower or a twig used on a bottle stands in it, the Fine Shears cut its stem, a planted flower's item is
     * told to be cut first ({@link VaseHolder#tend}): whatever the bottle holds - water keeps a flower, an empty bottle
     * lets it wilt in a day, anything else at once ({@link Vases}). Null when {@code held} has nothing to do with it.
     */
    static @Nullable InteractionResult tend(Level level, BlockPos pos, Player player, net.minecraft.world.InteractionHand hand,
            ItemStack held, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof PlacedBottlesBlockEntity bottles) || bottles.count() == 0) {
            return null;
        }
        InteractionResult result = VaseHolder.tend(level, pos, player, hand, held, placeAt(hit, pos, bottles.count(), player, bottles), bottles);
        if (result == InteractionResult.SUCCESS && !level.isClientSide()) {
            refresh(level, pos, bottles);
        }
        return result;
    }

    /**
     * Aimed at: the bottles, and each flower standing in one, its stem and bloom as they are drawn
     * ({@link VaseHolder#flowerShape}), so a click on the flower is a click on its bottle.
     */
    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape bottles = SHAPES[state.getValue(BOTTLES) - 1];
        return level.getBlockEntity(pos) instanceof PlacedBottlesBlockEntity vases
                ? Shapes.or(bottles, VaseHolder.flowerShape(java.util.Arrays.copyOf(AT, vases.count()), MOUTH, vases)) : bottles;
    }

    /** Walked against: the bottles, not the flowers in them. */
    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(BOTTLES) - 1];
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState neighbourState, LevelAccessor level,
            BlockPos pos, BlockPos neighbourPos) {
        return side == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, side, neighbourState, level, pos, neighbourPos);
    }

    /**
     * An empty hand on a bottle with a flower in it takes the flower out; on a bare one, it takes that bottle back up,
     * into the inventory - the last one set down taking its place, its flower with it, so no vase in the set comes apart
     * (it took the last one, flower and all, whichever was clicked: the second review, 2026-12-01). With none left the
     * block goes. Not in adventure mode, where bottles set out are decoration, as books are (r21: they could be taken
     * where books could not).
     */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty() || !player.mayBuild()
                || !(level.getBlockEntity(pos) instanceof PlacedBottlesBlockEntity bottles) || bottles.count() == 0) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide() && HeldClick.emptied(player)) {
            return InteractionResult.SUCCESS; // the press that put the last one there, not one to take it back
        }
        if (!level.isClientSide()) {
            int place = placeAt(hit, pos, bottles.count(), player, bottles);
            if (VaseHolder.takeOut(level, pos, player, place, bottles)) {
                TrayBlock.keepHandEmpty(player.getInventory());
                refresh(level, pos, bottles);
                return InteractionResult.SUCCESS;
            }
            ItemStack taken = bottles.take(place);
            if (!taken.isEmpty() && !player.getInventory().add(taken)) {
                player.drop(taken, false);
            }
            TrayBlock.keepHandEmpty(player.getInventory());
            // taken up, not poured out (it was the sound of a bottle emptied)
            level.playSound(null, pos, ModSounds.PLACED_BOTTLES_CLINK.get(), SoundSource.BLOCKS, 0.4F, 1.2F);
            level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos); // a sculk sensor hears it, as a book put on a shelf
            refresh(level, pos, bottles);
        }
        return InteractionResult.SUCCESS;
    }

    /**
     * The block's state to match its bottles: how many, which have something in them or a flower, whether any glows;
     * none, and it goes.
     */
    static void refresh(Level level, BlockPos pos, PlacedBottlesBlockEntity bottles) {
        int count = bottles.count();
        if (count == 0) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            return;
        }
        BlockState state = level.getBlockState(pos).setValue(BOTTLES, count).setValue(LIT, lit(bottles));
        for (int i = 0; i < MAX; i++) {
            state = state.setValue(FILLED.get(i), i < count && BottleLook.liquid(bottles.bottle(i)) != -1)
                    .setValue(FLOWER.get(i), i < count && !bottles.flower(i).isEmpty());
        }
        level.setBlock(pos, state, Block.UPDATE_ALL);
    }

    /** Whether any of {@code bottles} glows. */
    static boolean lit(PlacedBottlesBlockEntity bottles) {
        for (int i = 0; i < bottles.count(); i++) {
            if (BottleLook.glows(bottles.bottle(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Where {@code held}'s bottle would stand, clicking {@code clicked}'s {@code face}: beside the others there, or on top
     * of {@code clicked}; null when it cannot be set down (not a bottle, no room, water there - so a glass bottle aimed at
     * a river bed still fills).
     */
    public static @Nullable BlockPos placeFor(Level level, BlockPos clicked, Direction face, ItemStack held) {
        if (BottleLook.of(held) == null) {
            return null;
        }
        Block block = ModBlocks.PLACED_BOTTLES.get();
        BlockPos at = level.getBlockState(clicked).is(block) ? clicked : face == Direction.UP ? clicked.above() : null;
        if (at == null) {
            return null;
        }
        BlockState there = level.getBlockState(at);
        if (there.is(block)) {
            return there.getValue(BOTTLES) < MAX ? at : null;
        }
        return there.canBeReplaced() && there.getFluidState().isEmpty() && block.defaultBlockState().canSurvive(level, at) ? at : null;
    }

    /**
     * Sets {@code held}'s bottle down on top of {@code clicked}, or beside the others there; whether it did. A new stand
     * of bottles goes up on the block above the one clicked, so claim mods and spawn protection are asked about it, as
     * the player putting a block there (r15: a bottle went down on anyone's claim). Public for tests.
     */
    public static boolean setDown(Level level, BlockPos clicked, Direction face, Player player, ItemStack held) {
        BlockPos at = placeFor(level, clicked, face, held);
        if (at == null) {
            return false;
        }
        Block block = ModBlocks.PLACED_BOTTLES.get();
        boolean added = level.getBlockState(at).is(block);
        if (!added) {
            if (level instanceof ServerLevel server && !Permission.mayPlace(server, at, face, player, block.defaultBlockState())) {
                return false;
            }
            level.setBlock(at, block.defaultBlockState(), Block.UPDATE_ALL);
        }
        if (!(level.getBlockEntity(at) instanceof PlacedBottlesBlockEntity bottles) || !bottles.add(held)) {
            return false;
        }
        dev.nookworks.decor.SetDown.placed(player, at, held);
        held.consume(1, player);
        refresh(level, at, bottles);
        level.playSound(null, at, ModSounds.PLACED_BOTTLES_CLINK.get(), SoundSource.BLOCKS, 0.6F, 1.0F);
        level.gameEvent(player, added ? GameEvent.BLOCK_CHANGE : GameEvent.BLOCK_PLACE, at);
        return true;
    }

    /** The pick-block key gives the last bottle set down, as it is (a potion, that potion). */
    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos) instanceof PlacedBottlesBlockEntity bottles && bottles.count() > 0
                ? bottles.bottle(bottles.count() - 1).copy() : ItemStack.EMPTY;
    }

    /** With a player aiming at it, the pick-block key gives what they aim at: the flower in a bottle, or the bottle. */
    @Override
    public ItemStack getCloneItemStack(BlockState state, net.minecraft.world.phys.HitResult target, LevelReader level, BlockPos pos, Player player) {
        if (level.getBlockEntity(pos) instanceof PlacedBottlesBlockEntity bottles && bottles.count() > 0
                && player.pick(player.blockInteractionRange(), 1.0F, false) instanceof BlockHitResult hit && hit.getBlockPos().equals(pos)) {
            int place = placeAt(hit, pos, bottles.count(), player, bottles);
            return (bottles.flower(place).isEmpty() ? bottles.bottle(place) : bottles.flower(place)).copy();
        }
        return super.getCloneItemStack(state, target, level, pos, player);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PlacedBottlesBlockEntity(pos, state);
    }

    @EventBusSubscriber(modid = Nookworks.MODID)
    static final class Placing {
        /**
         * Sneak and right-click with a bottle: set it down (a potion is drunk only without sneaking, as ever). Where it
         * cannot stand the click goes on as usual, unless it was on bottles already there (four, full: nothing happens).
         * Setting one down is putting a block down: not for a spectator, nor in adventure mode (unless the bottle may be
         * placed on what was clicked), and heard at low priority, after a claim mod (r15: a spectator set bottles down).
         */
        @SubscribeEvent(priority = EventPriority.LOW)
        static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
            Player player = event.getEntity();
            // sneaking, the game does not ask the block about a held item: a flower or the Fine Shears used on the
            // bottles are seen to here, as they are by the block without sneaking
            if (player.isSecondaryUseActive() && !player.isSpectator() && event.getUseItem() != TriState.FALSE
                    && event.getLevel().getBlockState(event.getPos()).is(ModBlocks.PLACED_BOTTLES.get())) {
                InteractionResult tended = tend(event.getLevel(), event.getPos(), player, event.getHand(), event.getItemStack(),
                        event.getHitVec());
                if (tended != null) {
                    event.setCanceled(true);
                    event.setCancellationResult(tended);
                    return;
                }
            }
            if (!dev.nookworks.feature.Features.enabled("placed_items")) {
                return; // a world without things set down (the parts list): a bottle is vanilla's (those set down are tended still)
            }
            if (!player.isSecondaryUseActive() || event.getFace() == null || player.isSpectator() || event.getUseItem() == TriState.FALSE
                    || !player.mayUseItemAt(event.getPos().relative(event.getFace()), event.getFace(), event.getItemStack())) {
                return;
            }
            boolean ours = event.getLevel().getBlockState(event.getPos()).is(ModBlocks.PLACED_BOTTLES.get());
            if (placeFor(event.getLevel(), event.getPos(), event.getFace(), event.getItemStack()) == null
                    && !(ours && BottleLook.of(event.getItemStack()) != null)) {
                return;
            }
            if (!event.getLevel().isClientSide()) {
                setDown(event.getLevel(), event.getPos(), event.getFace(), player, event.getItemStack());
            }
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
        }

        private Placing() {}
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
    protected MapCodec<? extends PlacedBottlesBlock> codec() {
        return BlockCodecs.of(this);
    }
}

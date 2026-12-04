package dev.nookworks.decor;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.cooking.TrayBlock;
import dev.nookworks.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.util.TriState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Tableware for decor (the user, 2026-10-31): a wine glass, a mug - set on a table, up to four to a block, each more
 * one set beside the last as candles are. Empty for now (「とりあえず、今はただのコップで」); if wine or coffee come
 * later they are to go in these, as a state of their own beside COUNT, so the ids and counts kept here stay.
 * <p>
 * A cut flower or a twig stands in one as in a set-down bottle (the user, 2026-12-01: コップやワイングラス、瓶には植え
 * られる; {@link VaseHolder}, {@link TablewareBlockEntity}): with nothing to drink in it, a flower lasts a day and wilts.
 * Water can be poured into each ({@link #DRINK}; the user, 2026-12-01: ワイングラスやマグに水を入れられるようにする):
 * from a bottle of water into the one clicked, from a bucket into all of them, and taken back up with a glass bottle;
 * with water in it, a flower keeps. What a vessel holds is a state of its own beside COUNT, as this was meant for, and
 * an enum, so wine or coffee can be values added to it later.
 */
public class TablewareBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final IntegerProperty COUNT = IntegerProperty.create("count", 1, 4);

    /** What a vessel holds. Values may be added (wine, coffee), never taken away or renamed: worlds keep them. */
    public enum Drink implements net.minecraft.util.StringRepresentable {
        EMPTY("empty"),
        WATER("water");

        private final String name;

        Drink(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return this.name;
        }
    }

    /** What each vessel holds, by its place in the set; drawn as models of their own (block/<vessel>_water_<count>_<place>). */
    public static final java.util.List<net.minecraft.world.level.block.state.properties.EnumProperty<Drink>> DRINK = java.util.List.of(
            net.minecraft.world.level.block.state.properties.EnumProperty.create("drink_0", Drink.class),
            net.minecraft.world.level.block.state.properties.EnumProperty.create("drink_1", Drink.class),
            net.minecraft.world.level.block.state.properties.EnumProperty.create("drink_2", Drink.class),
            net.minecraft.world.level.block.state.properties.EnumProperty.create("drink_3", Drink.class));
    /** The vessels alone, by state: a box round each, so a click lands on the one aimed at. */
    private static final java.util.Map<BlockState, VoxelShape> SHAPES = new java.util.concurrent.ConcurrentHashMap<>();
    /** Where each glass stands, by how many, facing north, in pixels (tools/textures/gen_tableware.py's spots). */
    private static final double[][][] GLASS_SPOTS = {{{8, 8}}, {{5.5, 7.5}, {10.5, 8.5}}, {{5.5, 6}, {10.5, 6.5}, {8, 10.5}},
            {{5, 5}, {11, 5}, {5, 11}, {11, 11}}};
    /** Where each mug stands, spaced wider for the handles. */
    private static final double[][][] MUG_SPOTS = {{{8, 8}}, {{4.5, 7.5}, {11, 8.5}}, {{4.5, 5.5}, {11, 6}, {7.5, 11}},
            {{5, 5}, {11, 5}, {5, 11}, {11, 11}}};

    public TablewareBlock(Properties properties) {
        super(properties);
        BlockState state = this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(COUNT, 1);
        for (var drink : DRINK) {
            state = state.setValue(drink, Drink.EMPTY);
        }
        this.registerDefaultState(state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, COUNT);
        DRINK.forEach(builder::add);
    }

    /** What the vessel at {@code place} of {@code state} holds. */
    public static Drink drink(BlockState state, int place) {
        return place >= 0 && place < DRINK.size() && state.hasProperty(DRINK.get(place)) ? state.getValue(DRINK.get(place)) : Drink.EMPTY;
    }

    /** Whether {@code state} is mugs (else wine glasses). */
    public static boolean mugs(BlockState state) {
        return state.is(ModBlocks.MUG.get());
    }

    /** Where each vessel of {@code state} stands, in pixels, turned with the block. */
    public static double[][] spots(BlockState state) {
        double[][] north = (mugs(state) ? MUG_SPOTS : GLASS_SPOTS)[state.getValue(COUNT) - 1];
        double[][] turned = new double[north.length][];
        for (int i = 0; i < north.length; i++) {
            double x = north[i][0];
            double z = north[i][1];
            turned[i] = switch (state.getValue(FACING)) {
                case EAST -> new double[] {16 - z, x};
                case SOUTH -> new double[] {16 - x, 16 - z};
                case WEST -> new double[] {z, 16 - x};
                default -> new double[] {x, z};
            };
        }
        return turned;
    }

    /** A box round each vessel of {@code state}: a glass's bowl, a mug and its handle. */
    static VoxelShape vessels(BlockState state) {
        return SHAPES.computeIfAbsent(state, s -> {
            VoxelShape shape = Shapes.empty();
            double half = mugs(s) ? 3.0 : 1.75;
            double top = mugs(s) ? 5.0 : 7.0;
            for (double[] spot : spots(s)) {
                shape = Shapes.or(shape, Block.box(Math.max(0, spot[0] - half), 0, Math.max(0, spot[1] - half),
                        Math.min(16, spot[0] + half), top, Math.min(16, spot[1] + half)));
            }
            return shape;
        });
    }

    /** The rim a flower stands at, in pixels up: a wine glass's bowl, a mug's lip. */
    public static double rim(BlockState state) {
        return mugs(state) ? 5.0 : 7.0;
    }

    /** Which vessel a click at {@code hit} is on, by {@code player} ({@link VaseHolder#pick}). */
    static int placeAt(BlockHitResult hit, BlockPos pos, BlockState state, @Nullable Player player, TablewareBlockEntity vessels) {
        return VaseHolder.pick(hit, pos, spots(state), rim(state), vessels);
    }

    /** Another of the same, clicked onto it, joins it; else a new one, facing whoever sets it down. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState there = context.getLevel().getBlockState(context.getClickedPos());
        if (there.is(this)) {
            return there.setValue(COUNT, Math.min(4, there.getValue(COUNT) + 1));
        }
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
        return !context.isSecondaryUseActive() && context.getItemInHand().is(this.asItem()) && state.getValue(COUNT) < 4
                || super.canBeReplaced(state, context);
    }

    /** Aimed at: the vessels, and each flower standing in one, its stem and bloom as drawn ({@link VaseHolder#flowerShape}). */
    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape shape = vessels(state);
        return level.getBlockEntity(pos) instanceof TablewareBlockEntity vessels
                ? Shapes.or(shape, VaseHolder.flowerShape(spots(state), rim(state), vessels)) : shape;
    }

    /** Walked against: the vessels, not the flowers in them. */
    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return vessels(state);
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return Block.canSupportCenter(level, pos.below(), Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side,
            BlockPos neighbourPos, BlockState neighbourState, RandomSource random) {
        return side == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, level, ticks, pos, side, neighbourPos, neighbourState, random);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit) {
        InteractionResult result = tend(state, level, pos, player, hand, stack, hit);
        return result == null ? InteractionResult.TRY_WITH_EMPTY_HAND : result;
    }

    /** Water poured or taken up ({@link #pour}), else a flower tended ({@link VaseHolder#tend}); null for neither. */
    static @Nullable InteractionResult tend(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
            ItemStack held, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof TablewareBlockEntity vessels)) {
            return null;
        }
        int place = placeAt(hit, pos, state, player, vessels);
        InteractionResult poured = pour(state, level, pos, player, hand, held, place, vessels);
        return poured != null ? poured : VaseHolder.tend(level, pos, player, hand, held, place, vessels);
    }

    /**
     * A bottle of water poured into the vessel at {@code place}, if it holds nothing (the bottle left empty); a bucket of
     * water into every one holding nothing (the bucket left empty, as a cauldron leaves it); a glass bottle filled from
     * the vessel's water. In creative the hand keeps what it held, as filling a bottle at a cauldron does. A full vessel
     * with a bottle of water is the end of the click, not a drink begun. Not in adventure mode. Null when {@code held}
     * is none of these.
     */
    static @Nullable InteractionResult pour(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
            ItemStack held, int place, TablewareBlockEntity vessels) {
        var contents = held.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS);
        boolean waterBottle = held.is(net.minecraft.world.item.Items.POTION) && contents != null
                && contents.is(net.minecraft.world.item.alchemy.Potions.WATER);
        boolean bottle = held.is(net.minecraft.world.item.Items.GLASS_BOTTLE);
        boolean bucket = held.is(net.minecraft.world.item.Items.WATER_BUCKET);
        if (!waterBottle && !bottle && !bucket || place >= state.getValue(COUNT)) {
            return null;
        }
        if (!player.mayBuild()) {
            return InteractionResult.PASS;
        }
        java.util.List<Integer> filling = new java.util.ArrayList<>();
        if (bucket) {
            for (int i = 0; i < state.getValue(COUNT); i++) {
                if (drink(state, i) == Drink.EMPTY) {
                    filling.add(i);
                }
            }
        } else if (waterBottle ? drink(state, place) == Drink.EMPTY : drink(state, place) == Drink.WATER) {
            filling.add(place);
        }
        if (filling.isEmpty()) {
            // nothing to pour into: still the end of the click - a FAIL lets the game go on to the item itself, and a
            // bucket poured its water on the floor (the glasses washed off with it), a bottle was drunk (r26)
            return bottle ? null : InteractionResult.CONSUME;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        Drink becomes = bottle ? Drink.EMPTY : Drink.WATER;
        BlockState now = state;
        for (int i : filling) {
            now = now.setValue(DRINK.get(i), becomes);
        }
        long time = level.getGameTime();
        for (int i : filling) {
            vessels.vases().rewater(i, time, becomes == Drink.WATER ? Vases.Water.DRY : Vases.Water.WATER,
                    becomes == Drink.WATER ? Vases.Water.WATER : Vases.Water.DRY);
        }
        level.setBlock(pos, now, Block.UPDATE_ALL);
        vessels.setChanged();
        ItemStack left = bucket ? new ItemStack(net.minecraft.world.item.Items.BUCKET)
                : bottle ? net.minecraft.world.item.alchemy.PotionContents.createItemStack(net.minecraft.world.item.Items.POTION,
                        net.minecraft.world.item.alchemy.Potions.WATER)
                : new ItemStack(net.minecraft.world.item.Items.GLASS_BOTTLE);
        player.setItemInHand(hand, net.minecraft.world.item.ItemUtils.createFilledResult(held, player, left));
        level.playSound(null, pos, bottle ? net.minecraft.sounds.SoundEvents.BOTTLE_FILL
                : bucket ? net.minecraft.sounds.SoundEvents.BUCKET_EMPTY : net.minecraft.sounds.SoundEvents.BOTTLE_EMPTY,
                net.minecraft.sounds.SoundSource.BLOCKS, 0.7F, 1.2F);
        level.gameEvent(player, bottle ? net.minecraft.world.level.gameevent.GameEvent.FLUID_PICKUP
                : net.minecraft.world.level.gameevent.GameEvent.FLUID_PLACE, pos);
        return InteractionResult.SUCCESS;
    }

    /** An empty hand on a vessel with a flower in it takes the flower out; the vessels themselves are broken to be taken. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty() || !player.mayBuild() || !(level.getBlockEntity(pos) instanceof TablewareBlockEntity vessels)) {
            return InteractionResult.PASS;
        }
        int place = placeAt(hit, pos, state, player, vessels);
        if (!vessels.vases().has(place)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide() && VaseHolder.takeOut(level, pos, player, place, vessels)) {
            TrayBlock.keepHandEmpty(player.getInventory());
        }
        return InteractionResult.SUCCESS;
    }

    /** With a player aiming at it, the pick-block key gives what they aim at: the flower in a vessel, or the vessel. */
    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData, Player player) {
        if (level.getBlockEntity(pos) instanceof TablewareBlockEntity vessels
                && player.pick(player.blockInteractionRange(), 1.0F, false) instanceof BlockHitResult hit && hit.getBlockPos().equals(pos)) {
            ItemStack flower = vessels.flower(placeAt(hit, pos, state, player, vessels));
            if (!flower.isEmpty()) {
                return flower.copy();
            }
        }
        return super.getCloneItemStack(level, pos, state, includeData, player);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TablewareBlockEntity(pos, state);
    }

    @EventBusSubscriber(modid = Nookworks.MODID)
    static final class Sneaking {
        /** Sneaking, the game does not ask the block about a held item: a flower or the Fine Shears are seen to here. */
        @SubscribeEvent(priority = EventPriority.LOW)
        static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
            Player player = event.getEntity();
            BlockState state = event.getLevel().getBlockState(event.getPos());
            if (!player.isSecondaryUseActive() || player.isSpectator() || event.getUseItem() == TriState.FALSE
                    || !(state.getBlock() instanceof TablewareBlock)) {
                return;
            }
            InteractionResult tended = tend(state, event.getLevel(), event.getPos(), player, event.getHand(), event.getItemStack(),
                    event.getHitVec());
            if (tended != null) {
                event.setCanceled(true);
                event.setCancellationResult(tended);
            }
        }

        private Sneaking() {}
    }
}

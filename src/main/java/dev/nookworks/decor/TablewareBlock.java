package dev.nookworks.decor;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.cooking.TrayBlock;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.rope.HeldClick;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.common.util.TriState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.LevelAccessor;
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
import dev.nookworks.port.core.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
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
 * Tableware for decor (the user, 2026-10-31): a wine glass, a mug - set on a table, up to four to a block, each more
 * one set beside the last as candles are. Empty for now (「とりあえず、今はただのコップで」); if wine or coffee come
 * later they are to go in these, as a state of their own beside COUNT, so the ids and counts kept here stay.
 * <p>
 * A cut flower or a twig stands in one as in a set-down bottle (the user, 2026-12-01: コップやワイングラス、瓶には植え
 * られる; {@link VaseHolder}, {@link TablewareBlockEntity}): with nothing to drink in it, a flower lasts a day and wilts.
 * Water can be poured into each ({@link #DRINK}; the user, 2026-12-01: ワイングラスやマグに水を入れられるようにする):
 * from a bottle of water into the one clicked, and taken back up with a glass bottle; with water in it, a flower keeps.
 * A bucket pours into none of them (the user, 2026-12-08: 「そもそもバケツからグラスに注ぐのおかしくない？」, then 「やめる」;
 * it had filled every empty one, as into a cauldron). What a vessel holds is a state of its own beside COUNT, as this was meant for, and
 * an enum, so wine or coffee can be values added to it later.
 * <p>
 * Add-ons' drinks (2026-12-08, for the drinks add-on): {@link Drink#LIQUID} is a liquid named in the block entity
 * ({@link TablewareBlockEntity#liquid}), poured from its bottle and taken back up as water is, drunk with an
 * empty hand when an add-on gives it a sip ({@link TablewareDrinks}). An add-on makes vessels of its own with
 * {@link #TablewareBlock(Properties, Vessel)}, how they stand in a {@link Vessel}, and adds its blocks to the block
 * entity type {@code nookworks:tableware} (NeoForge's {@code BlockEntityTypeAddBlocksEvent}): they pour, take flowers and
 * are drawn as these are.
 */
public class TablewareBlock extends HorizontalDirectionalBlock implements RemovalHooks, EntityBlock {
    public static final IntegerProperty COUNT = IntegerProperty.create("count", 1, 4);

    /** What a vessel holds. Values may be added (wine, coffee), never taken away or renamed: worlds keep them. */
    public enum Drink implements net.minecraft.util.StringRepresentable {
        EMPTY("empty"),
        WATER("water"),
        /** A liquid of an add-on's, named in the block entity ({@link TablewareBlockEntity#liquid}); since the drinks API (2026-12-08). */
        LIQUID("liquid");

        private final String name;

        Drink(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return this.name;
        }
    }

    /**
     * What each vessel holds, by its place in the set; drawn as models of their own (block/<vessel>_water_<count>_<place>,
     * and block/<vessel>_liquid_<count>_<place>, tinted by tint index place + 1 with the liquid's colour).
     */
    public static final java.util.List<net.minecraft.world.level.block.state.properties.EnumProperty<Drink>> DRINK = java.util.List.of(
            net.minecraft.world.level.block.state.properties.EnumProperty.create("drink_0", Drink.class),
            net.minecraft.world.level.block.state.properties.EnumProperty.create("drink_1", Drink.class),
            net.minecraft.world.level.block.state.properties.EnumProperty.create("drink_2", Drink.class),
            net.minecraft.world.level.block.state.properties.EnumProperty.create("drink_3", Drink.class));
    /** The vessels alone, by state: a box round each, so a click lands on the one aimed at. */
    private static final java.util.Map<BlockState, VoxelShape> SHAPES = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * How a kind of vessel stands: where each stands by how many there are (one to four), facing north, in pixels; half
     * the width of the box round each and its top, which a click is aimed at; and the rim a flower stands at.
     */
    public record Vessel(double[][][] spots, double half, double top, double rim) {
        /** A wine glass: a round foot, a thin stem, an open bowl (tools/textures/gen_tableware.py's spots). */
        public static final Vessel GLASS = new Vessel(new double[][][] {{{8, 8}}, {{5.5, 7.5}, {10.5, 8.5}},
                {{5.5, 6}, {10.5, 6.5}, {8, 10.5}}, {{5, 5}, {11, 5}, {5, 11}, {11, 11}}}, 1.75, 7.0, 7.0);
        /** A mug, spaced wider for the handles. */
        public static final Vessel MUG = new Vessel(new double[][][] {{{8, 8}}, {{4.5, 7.5}, {11, 8.5}},
                {{4.5, 5.5}, {11, 6}, {7.5, 11}}, {{5, 5}, {11, 5}, {5, 11}, {11, 11}}}, 3.0, 5.0, 5.0);

        public Vessel {
            if (spots.length != 4) {
                throw new IllegalArgumentException("a vessel's spots are for one to four: " + spots.length);
            }
            for (int n = 0; n < 4; n++) {
                if (spots[n].length != n + 1) {
                    throw new IllegalArgumentException("spots for " + (n + 1) + " vessels give " + spots[n].length);
                }
            }
        }
    }

    private final Vessel vessel;

    /** A wine glass, as Nookworks' before vessels were told apart ({@link Vessel#GLASS}). */
    public TablewareBlock(Properties properties) {
        this(properties, Vessel.GLASS);
    }

    public TablewareBlock(Properties properties, Vessel vessel) {
        super(properties);
        this.vessel = vessel;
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

    /** A vessel loaded holding a liquid gone from the world ({@link TablewareBlockEntity#onLoad}) is left empty. */
    @Override
    protected void tick(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos, net.minecraft.util.RandomSource random) {
        if (level.getBlockEntity(pos) instanceof TablewareBlockEntity vessels && vessels.holdsGoneLiquid()) {
            BlockState now = state;
            for (int place = 0; place < DRINK.size() && now.hasProperty(DRINK.get(place)); place++) {
                if (drink(now, place) == Drink.LIQUID && !TablewareDrinks.servable(vessels.liquid(place))) {
                    now = now.setValue(DRINK.get(place), Drink.EMPTY);
                    vessels.setLiquid(place, null);
                }
            }
            level.setBlock(pos, now, Block.UPDATE_ALL);
            vessels.setChanged();
        }
    }

    /** What the vessel at {@code place} of {@code state} holds. */
    public static Drink drink(BlockState state, int place) {
        return place >= 0 && place < DRINK.size() && state.hasProperty(DRINK.get(place)) ? state.getValue(DRINK.get(place)) : Drink.EMPTY;
    }

    /** What a vessel holding {@code liquid} (null for nothing) has in its state. */
    static Drink drinkOf(@Nullable Fluid liquid) {
        return liquid == null ? Drink.EMPTY : liquid.isSame(Fluids.WATER) ? Drink.WATER : Drink.LIQUID;
    }

    /** Whether {@code state} is mugs (else wine glasses). */
    public static boolean mugs(BlockState state) {
        return state.is(ModBlocks.MUG.get());
    }

    /** How the vessels of {@code state} stand. */
    public static Vessel vessel(BlockState state) {
        return state.getBlock() instanceof TablewareBlock tableware ? tableware.vessel : Vessel.GLASS;
    }

    /** Where each vessel of {@code state} stands, in pixels, turned with the block. */
    public static double[][] spots(BlockState state) {
        double[][] north = vessel(state).spots()[state.getValue(COUNT) - 1];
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
            double half = vessel(s).half();
            double top = vessel(s).top();
            for (double[] spot : spots(s)) {
                shape = Shapes.or(shape, Block.box(Math.max(0, spot[0] - half), 0, Math.max(0, spot[1] - half),
                        Math.min(16, spot[0] + half), top, Math.min(16, spot[1] + half)));
            }
            return shape;
        });
    }

    /** The rim a flower stands at, in pixels up: a wine glass's bowl, a mug's lip. */
    public static double rim(BlockState state) {
        return vessel(state).rim();
    }

    /** Which vessel a click at {@code hit} is on, by {@code player} ({@link VaseHolder#pick}). */
    static int placeAt(BlockHitResult hit, BlockPos pos, BlockState state, @Nullable Player player, TablewareBlockEntity vessels) {
        return VaseHolder.pick(hit, pos, spots(state), rim(state), vessels);
    }

    /**
     * Which vessel at {@code pos} a click at {@code hit} is on, of tableware or of a mixed set ({@link SmallThingsBlock}); -1
     * when there is none there, or the click is on something else of the set. For add-ons: with {@link #liquid}, {@link #fill}
     * and {@link #empty}, which take the place it gives, this works a vessel wherever it stands.
     */
    public static int placeAt(Level level, BlockPos pos, BlockHitResult hit) {
        BlockState state = level.getBlockState(pos);
        if (level.getBlockEntity(pos) instanceof SmallThingsBlockEntity set) {
            int place = set.placeAt(hit);
            return SmallThings.VESSEL.is(set.thing(place)) ? place : -1;
        }
        return state.getBlock() instanceof TablewareBlock && level.getBlockEntity(pos) instanceof TablewareBlockEntity vessels
                ? placeAt(hit, pos, state, null, vessels) : -1;
    }

    /**
     * What the vessel at {@code place} of the tableware at {@code pos} holds: water, a liquid of an add-on's, or null for
     * nothing (or no vessel there).
     */
    public static @Nullable Fluid liquid(LevelReader level, BlockPos pos, int place) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof SmallThingsBlock) {
            return level.getBlockEntity(pos) instanceof SmallThingsBlockEntity set ? set.liquid(place) : null;
        }
        if (!(state.getBlock() instanceof TablewareBlock) || place < 0 || place >= state.getValue(COUNT)) {
            return null;
        }
        return switch (drink(state, place)) {
            case WATER -> Fluids.WATER;
            case LIQUID -> level.getBlockEntity(pos) instanceof TablewareBlockEntity vessels ? vessels.liquid(place) : null;
            default -> null;
        };
    }

    /**
     * Pours {@code liquid} (water, or one that may be served: {@link TablewareDrinks#servable}) into the empty vessel at
     * {@code place} of the tableware at {@code pos}, as a bottle of it does, on the server: true when it went in. For an
     * add-on's own vessels and jugs; the caller takes the liquid from what it poured out of.
     */
    public static boolean fill(Level level, BlockPos pos, int place, Fluid liquid) {
        BlockState state = level.getBlockState(pos);
        if (level.getBlockEntity(pos) instanceof SmallThingsBlockEntity set) {
            if (level.isClientSide() || !bare(level, pos, place) || !TablewareDrinks.servable(liquid)) {
                return false;
            }
            set.setLiquid(place, TablewareDrinks.source(liquid));
            return true;
        }
        if (level.isClientSide() || !(state.getBlock() instanceof TablewareBlock) || place < 0 || place >= state.getValue(COUNT)
                || drink(state, place) != Drink.EMPTY || !TablewareDrinks.servable(liquid)
                || !(level.getBlockEntity(pos) instanceof TablewareBlockEntity vessels)) {
            return false;
        }
        set(level, pos, state, vessels, java.util.List.of(place), TablewareDrinks.source(liquid));
        return true;
    }

    /** Empties the vessel at {@code place} of the tableware at {@code pos} on the server, giving what it held (null for nothing). */
    public static @Nullable Fluid empty(Level level, BlockPos pos, int place) {
        Fluid was = liquid(level, pos, place);
        if (was != null && !level.isClientSide() && level.getBlockEntity(pos) instanceof SmallThingsBlockEntity set) {
            set.setLiquid(place, null);
            return was;
        }
        if (was == null || level.isClientSide() || !(level.getBlockEntity(pos) instanceof TablewareBlockEntity vessels)) {
            return null;
        }
        set(level, pos, level.getBlockState(pos), vessels, java.util.List.of(place), null);
        return was;
    }

    /** Whether a vessel stands at {@code place} of {@code pos}, of tableware or of a mixed set, with nothing in it. */
    private static boolean bare(Level level, BlockPos pos, int place) {
        BlockState state = level.getBlockState(pos);
        if (level.getBlockEntity(pos) instanceof SmallThingsBlockEntity set) {
            return SmallThings.VESSEL.is(set.thing(place)) && set.liquid(place) == null;
        }
        return state.getBlock() instanceof TablewareBlock && place >= 0 && place < state.getValue(COUNT) && drink(state, place) == Drink.EMPTY;
    }

    /**
     * The vessels at {@code places} come to hold {@code liquid} (water, a liquid, or null for nothing): the block's state,
     * the liquids its block entity names, and the flowers standing in them as the new liquid has them.
     */
    private static void set(Level level, BlockPos pos, BlockState state, TablewareBlockEntity vessels, java.util.List<Integer> places,
            @Nullable Fluid liquid) {
        Drink becomes = drinkOf(liquid);
        long time = level.getGameTime();
        BlockState now = state;
        for (int i : places) {
            Vases.Water was = vessels.water(i);
            now = now.setValue(DRINK.get(i), becomes);
            vessels.setLiquid(i, becomes == Drink.LIQUID ? liquid : null);
            vessels.vases().rewater(i, time, was, TablewareDrinks.vase(liquid));
        }
        level.setBlock(pos, now, Block.UPDATE_ALL);
        vessels.setChanged();
        level.sendBlockUpdated(pos, now, now, Block.UPDATE_ALL);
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
    protected BlockState updateShape(BlockState state, Direction side, BlockState neighbourState, LevelAccessor level,
            BlockPos pos, BlockPos neighbourPos) {
        return side == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, side, neighbourState, level, pos, neighbourPos);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        InteractionResult result = tend(state, level, pos, player, hand, stack, hit);
        return result == null ? ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION : dev.nookworks.port.core.ItemInteractions.of(result);
    }

    /**
     * Water poured or taken up ({@link #pour}), else a flower tended ({@link VaseHolder#tend}); null for neither. A bottle
     * used sneaking pours nothing: it is set down beside the vessels ({@link SmallThings}), as a bottle is anywhere else
     * (the user, 2026-12-22, on the proposal: sneaking sets it down, not sneaking pours) - unless the world sets none down.
     */
    static @Nullable InteractionResult tend(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
            ItemStack held, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof TablewareBlockEntity vessels)) {
            return null;
        }
        int place = placeAt(hit, pos, state, player, vessels);
        InteractionResult poured = player.isSecondaryUseActive() && SmallThings.BOTTLE.is(held) && SmallThings.BOTTLE.allowed() ? null
                : place < state.getValue(COUNT) ? pour(level, pos, player, hand, held, place) : null;
        return poured != null ? poured : VaseHolder.tend(level, pos, player, hand, held, place, vessels);
    }

    /**
     * A bottle of water or of a liquid that may be served ({@link TablewareDrinks#servable}) poured into the vessel at
     * {@code place} (of tableware, or of a mixed set), if it holds nothing (the bottle left empty); a glass bottle filled from the vessel's water or liquid
     * (a liquid with no bottle stays). In creative the hand keeps what it held, as filling a bottle at a cauldron does. A
     * full vessel with a bottle is the end of the click, not a drink begun. A full bucket pours into no vessel, and is the
     * end of the click too: let on, it poured its water out on the floor and washed the glasses off (r26). Not in
     * adventure mode. Null when {@code held} is none of these.
     */
    static @Nullable InteractionResult pour(Level level, BlockPos pos, Player player, InteractionHand hand, ItemStack held, int place) {
        boolean bottle = held.is(net.minecraft.world.item.Items.GLASS_BOTTLE);
        Fluid bottled = bottle ? null : dev.nookworks.fluid.Bottles.fluidOf(held);
        if (!bottle && bottled == null && held.getItem() instanceof net.minecraft.world.item.BucketItem bucket
                && bucket.content != Fluids.EMPTY) {
            return InteractionResult.CONSUME; // a bucket pours into no glass (the user, 2026-12-08), nor on the floor
        }
        if (!TablewareDrinks.servable(bottled)) {
            bottled = null;
        }
        if (!bottle && bottled == null) {
            return null;
        }
        if (!player.mayBuild()) {
            return InteractionResult.PASS;
        }
        Fluid taken = bottle ? liquid(level, pos, place) : null;
        if (bottled != null ? !bare(level, pos, place) : taken == null || TablewareDrinks.bottle(taken).isEmpty()) {
            // nothing to pour into: still the end of the click - a FAIL lets the game go on to the item itself, and a
            // bottle was drunk (r26)
            return bottle ? null : InteractionResult.CONSUME;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (HeldClick.repeats(player)) {
            return InteractionResult.SUCCESS; // the press that poured, not one to take it up again
        }
        HeldClick.mark(player);
        if (bottled != null) {
            fill(level, pos, place, bottled);
        } else {
            empty(level, pos, place);
        }
        ItemStack left = bottle ? TablewareDrinks.bottle(taken) : new ItemStack(net.minecraft.world.item.Items.GLASS_BOTTLE);
        player.setItemInHand(hand, net.minecraft.world.item.ItemUtils.createFilledResult(held, player, left));
        level.playSound(null, pos, bottle ? net.minecraft.sounds.SoundEvents.BOTTLE_FILL : net.minecraft.sounds.SoundEvents.BOTTLE_EMPTY,
                net.minecraft.sounds.SoundSource.BLOCKS, 0.7F, 1.2F);
        level.gameEvent(player, bottle ? net.minecraft.world.level.gameevent.GameEvent.FLUID_PICKUP
                : net.minecraft.world.level.gameevent.GameEvent.FLUID_PLACE, pos);
        return InteractionResult.SUCCESS;
    }

    /**
     * An empty hand on a vessel with a flower in it takes the flower out; sneaking, on one without, takes the vessel up
     * with what it holds ({@link #takeUp}); else on one holding a liquid with a sip ({@link TablewareDrinks}), drinks it.
     */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty() || !player.mayBuild() || !(level.getBlockEntity(pos) instanceof TablewareBlockEntity vessels)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide() && HeldClick.emptied(player)) {
            return InteractionResult.SUCCESS; // the press that put the last one there, not one to take it back
        }
        int place = placeAt(hit, pos, state, player, vessels);
        if (!vessels.vases().has(place)) {
            return player.isSecondaryUseActive() ? takeUp(state, level, pos, player, place, vessels)
                    : sip(state, level, pos, player, place, vessels);
        }
        if (!level.isClientSide() && VaseHolder.takeOut(level, pos, player, place, vessels)) {
            TrayBlock.keepHandEmpty(player.getInventory());
        }
        return InteractionResult.SUCCESS;
    }

    /**
     * {@code player} takes the vessel at {@code place} up, into the inventory, with what it holds (water or a liquid:
     * {@link dev.nookworks.registry.ModDataComponents#POURED}); set down again, it holds it still, and it goes on a Wooden
     * Tray (the drinks add-on, 2026-12-08: 「NWのトレイに乗せたり」). The last one set down takes its place, as in a set of
     * bottles; with none left the block goes. Sneaking, so that an empty hand still drinks.
     */
    private static InteractionResult takeUp(BlockState state, Level level, BlockPos pos, Player player, int place, TablewareBlockEntity vessels) {
        int count = state.getValue(COUNT);
        if (place < 0 || place >= count) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        ItemStack taken = new ItemStack(state.getBlock());
        Fluid held = liquid(level, pos, place);
        if (held != null) {
            taken.set(dev.nookworks.registry.ModDataComponents.POURED.get(),
                    net.minecraft.core.registries.BuiltInRegistries.FLUID.wrapAsHolder(TablewareDrinks.source(held)));
        }
        int last = count - 1;
        if (last == 0) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        } else {
            BlockState now = state.setValue(COUNT, last).setValue(DRINK.get(place), drink(state, last)).setValue(DRINK.get(last), Drink.EMPTY);
            vessels.closeUp(place, last);
            level.setBlock(pos, now, Block.UPDATE_ALL);
            vessels.setChanged();
            level.sendBlockUpdated(pos, now, now, Block.UPDATE_ALL);
        }
        if (!player.getInventory().add(taken)) {
            player.drop(taken, false);
        }
        TrayBlock.keepHandEmpty(player.getInventory());
        level.playSound(null, pos, dev.nookworks.registry.ModSounds.PLACED_BOTTLES_CLINK.get(), net.minecraft.sounds.SoundSource.BLOCKS,
                0.4F, 1.2F);
        level.gameEvent(player, net.minecraft.world.level.gameevent.GameEvent.BLOCK_CHANGE, pos);
        return InteractionResult.SUCCESS;
    }

    /**
     * A vessel set down holds what it held when it was taken up ({@link #takeUp}): the one just set, the set's last. One
     * with nothing in it holds nothing.
     */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.@Nullable LivingEntity placer,
            ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof TablewareBlockEntity vessels)) {
            return;
        }
        int place = state.getValue(COUNT) - 1;
        net.minecraft.core.Holder<Fluid> poured = stack.get(dev.nookworks.registry.ModDataComponents.POURED.get());
        Fluid liquid = poured != null && TablewareDrinks.servable(poured.value()) ? TablewareDrinks.source(poured.value()) : null;
        if (liquid != null || drink(state, place) != Drink.EMPTY) {
            set(level, pos, state, vessels, java.util.List.of(place), liquid);
        }
    }

    /** {@code player} drinks the liquid in the vessel at {@code place}, when it has a sip ({@link TablewareDrinks}). */
    private static InteractionResult sip(BlockState state, Level level, BlockPos pos, Player player, int place, TablewareBlockEntity vessels) {
        Fluid liquid = drink(state, place) == Drink.LIQUID ? vessels.liquid(place) : null;
        TablewareDrinks.Sip sip = liquid == null ? null : TablewareDrinks.sip(liquid);
        if (sip == null) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (sip.drink(player, liquid, state)) {
            set(level, pos, state, vessels, java.util.List.of(place), null);
            level.playSound(null, pos, net.minecraft.sounds.SoundEvents.GENERIC_DRINK, net.minecraft.sounds.SoundSource.PLAYERS,
                    0.6F, 1.0F + (level.getRandom().nextFloat() - 0.5F) * 0.2F);
            level.gameEvent(player, net.minecraft.world.level.gameevent.GameEvent.DRINK, pos);
        }
        return InteractionResult.SUCCESS;
    }

    /** With a player aiming at it, the pick-block key gives what they aim at: the flower in a vessel, or the vessel. */
    @Override
    public ItemStack getCloneItemStack(BlockState state, net.minecraft.world.phys.HitResult target, LevelReader level, BlockPos pos, Player player) {
        if (level.getBlockEntity(pos) instanceof TablewareBlockEntity vessels
                && player.pick(player.blockInteractionRange(), 1.0F, false) instanceof BlockHitResult hit && hit.getBlockPos().equals(pos)) {
            ItemStack flower = vessels.flower(placeAt(hit, pos, state, player, vessels));
            if (!flower.isEmpty()) {
                return flower.copy();
            }
        }
        return super.getCloneItemStack(state, target, level, pos, player);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TablewareBlockEntity(pos, state);
    }

    @EventBusSubscriber(modid = Nookworks.MODID)
    static final class Sneaking {
        /** Sneaking, the game does not ask the block about a held item: a flower or the Fine Shears are seen to here, in a mixed set too. */
        @SubscribeEvent(priority = EventPriority.LOW)
        static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
            Player player = event.getEntity();
            BlockState state = event.getLevel().getBlockState(event.getPos());
            if (!player.isSecondaryUseActive() || player.isSpectator() || event.getUseItem() == TriState.FALSE
                    || !(state.getBlock() instanceof TablewareBlock || state.getBlock() instanceof SmallThingsBlock)) {
                return;
            }
            InteractionResult tended = state.getBlock() instanceof SmallThingsBlock
                    ? SmallThingsBlock.tend(event.getLevel(), event.getPos(), player, event.getHand(), event.getItemStack(), event.getHitVec())
                    : tend(state, event.getLevel(), event.getPos(), player, event.getHand(), event.getItemStack(), event.getHitVec());
            if (tended != null) {
                event.setCanceled(true);
                event.setCancellationResult(tended);
            }
        }

        private Sneaking() {}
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
    protected MapCodec<? extends TablewareBlock> codec() {
        return BlockCodecs.of(this);
    }
}

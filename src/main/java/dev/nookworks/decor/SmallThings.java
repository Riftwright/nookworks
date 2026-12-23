package dev.nookworks.decor;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.cooking.Plating;
import dev.nookworks.cooking.PlacedBowlsBlock;
import dev.nookworks.cooking.PlacedBowlsBlockEntity;
import dev.nookworks.feature.Features;
import dev.nookworks.feature.Permission;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModDataComponents;
import dev.nookworks.registry.ModKitchen;
import dev.nookworks.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SeaPickleBlock;
import net.minecraft.world.level.block.TurtleEggBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.UseItemOnBlockEvent;

/**
 * Small things of different kinds side by side on one block (the user, 2026-12-22: 「一つのブロックの上に、マグカップとかワイン
 * グラスを一個ずつとか置くことできる？」, then 「シーピクルスとか亀の卵とか、バニラの小さめのアイテムも…何でもかんでも置けるのは
 * スマートじゃないから、普通に考えて、一緒に置けそうなものを選定したい」). What already stands several to a block may stand
 * mixed, {@link #MOST} in all: candles, sea pickles, turtle eggs, glasses and mugs, set-down bottles, and dishes in bowls
 * (「ごはんとカップを横に並べて置くのは自然な感じがする」) - no plates, which leave no room beside them, no pots, lanterns, heads or books.
 * <p>
 * One kind alone keeps the block it always had, vanilla's its vanilla behaviour: only when a thing of another kind (or a
 * candle of another colour) is set beside it do they stand in {@link SmallThingsBlock}, and when one kind is left there
 * they stand in their own block again.
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public final class SmallThings {
    /** This many things to a block, as candles, eggs, glasses and bottles alone. */
    public static final int MOST = 4;
    /** The part of the features list that lets vanilla's candles, sea pickles and turtle eggs stand mixed. */
    public static final String PART = "small_things";

    /** A Wine Glass, a Mug, an add-on's vessel: with what is poured in it ({@link ModDataComponents#POURED}). */
    public static final SmallThing VESSEL = new Vessels();
    /** A bottle that can be set down ({@link BottleLook}). */
    public static final SmallThing BOTTLE = new Bottles();
    public static final SmallThing CANDLE = new Candles();
    public static final SmallThing SEA_PICKLE = new SeaPickles();
    public static final SmallThing TURTLE_EGG = new TurtleEggs();
    /** A dish in its own bowl, or an empty Bowl. */
    public static final SmallThing BOWL = new Bowls();
    /** What is of no kind any more (a pack's bottle that is one no longer): it stays, and can be taken. */
    private static final SmallThing OTHER = new Other();

    private static final List<SmallThing> KINDS = new CopyOnWriteArrayList<>(
            List.of(VESSEL, BOTTLE, CANDLE, SEA_PICKLE, TURTLE_EGG, BOWL));

    private SmallThings() {}

    /** An add-on's kind of small thing, asked before ours. At setup. */
    public static void register(SmallThing kind) {
        KINDS.addFirst(kind);
    }

    /** Takes a kind away again (for tests). */
    public static void unregister(SmallThing kind) {
        KINDS.remove(kind);
    }

    /** What kind of small thing {@code stack} is; null for none. */
    public static @Nullable SmallThing of(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        for (SmallThing kind : KINDS) {
            if (kind.is(stack)) {
                return kind;
            }
        }
        return null;
    }

    /** The kind of a thing standing in a mixed set, whatever it is. */
    static SmallThing kind(ItemStack stack) {
        SmallThing kind = of(stack);
        return kind == null ? OTHER : kind;
    }

    /** The kind that stands alone in {@code state} at {@code pos}, with what stands there; null when nothing to mix does. */
    private static @Nullable Alone standing(LevelReader level, BlockPos pos, BlockState state) {
        for (SmallThing kind : KINDS) {
            List<ItemStack> things = kind.standing(level, pos, state);
            if (things != null && !things.isEmpty()) {
                return new Alone(kind, things);
            }
        }
        return null;
    }

    private record Alone(SmallThing kind, List<ItemStack> things) {}

    /** Whether small things stand at {@code pos}, of one kind or mixed, that something could stand beside. */
    private static boolean holds(LevelReader level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.is(ModBlocks.SMALL_THINGS.get()) || standing(level, pos, state) != null;
    }

    /**
     * What stands in {@code hand} set down beside the small things clicked, or beside those on the cell the click would
     * place it in (as vanilla adds a candle to candles from the table's top): null when that is not what the click does -
     * no small thing, none there, more of a kind that has a block of its own there, a set too full - and the game goes on.
     */
    static @Nullable InteractionResult use(UseOnContext context) {
        Player player = context.getPlayer();
        ItemStack held = context.getItemInHand();
        SmallThing kind = of(held);
        if (player == null || player.isSpectator() || kind == null || !kind.joins(held, context.isSecondaryUseActive())) {
            return null;
        }
        Level level = context.getLevel();
        BlockPos clicked = context.getClickedPos();
        Direction face = context.getClickedFace();
        BlockPos at = holds(level, clicked) ? clicked : face == Direction.UP || !kind.bySneaking() ? clicked.relative(face) : null;
        return at == null ? null : join(level, at, face, player, held, kind);
    }

    /** {@code held}, of {@code kind}, set down beside what stands at {@code at}: null when it is not to stand there. */
    static @Nullable InteractionResult join(Level level, BlockPos at, Direction face, Player player, ItemStack held, SmallThing kind) {
        BlockState there = level.getBlockState(at);
        SmallThingsBlockEntity mixed = level.getBlockEntity(at) instanceof SmallThingsBlockEntity set ? set : null;
        Alone alone = mixed == null ? standing(level, at, there) : null;
        if (mixed == null && alone == null || !kind.allowed() || alone != null && !alone.kind().allowed()
                || !there.getFluidState().isEmpty()) {
            return null;
        }
        List<ItemStack> things = new ArrayList<>(mixed != null ? mixed.things() : alone.things());
        Direction facing = there.hasProperty(HorizontalDirectionalBlock.FACING) ? there.getValue(HorizontalDirectionalBlock.FACING)
                : player.getDirection().getOpposite();
        ItemStack one = held.copyWithCount(1);
        var picked = one.get(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA);
        if (picked != null && picked.copyTag().getString("id").equals(String.valueOf(net.minecraft.world.level.block.entity.BlockEntityType.getKey(
                dev.nookworks.registry.ModBlockEntities.SMALL_THINGS.get())))) { // PORT: 1.21.1 has the kind by name, in the tag
            one.remove(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA); // picked with Ctrl in creative: a whole set in a candle, and each time one more in that
        }
        List<ItemStack> with = new ArrayList<>(things);
        with.add(one);
        if (alone != null && alone.kind() == kind && kind.alone(with, facing, false) != null) {
            return null; // more of the same: its own block sees to it
        }
        if (things.size() >= MOST || things.stream().filter(kind::is).count() >= kind.most()) {
            // full: a sneaking use ends here, as on four bottles; a plain one goes on to place the thing next to it
            return kind.bySneaking() ? InteractionResult.CONSUME : null;
        }
        if (!kind.fits(level, at) || !ModBlocks.SMALL_THINGS.get().defaultBlockState().canSurvive(level, at)
                || !player.mayUseItemAt(at, face, held)) {
            return null;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        boolean lit = there.is(BlockTags.CANDLES) && there.hasProperty(CandleBlock.LIT) && there.getValue(CandleBlock.LIT);
        BlockState becomes = SmallThingsBlock.state(with, facing, lit);
        if (level instanceof ServerLevel server && !Permission.mayPlace(server, at, face, player, becomes)) {
            return InteractionResult.FAIL;
        }
        if (alone != null) {
            VaseSlots vases = new VaseSlots(MOST);
            alone.kind().lift(level, at, vases);
            level.setBlock(at, becomes, Block.UPDATE_ALL);
            if (!(level.getBlockEntity(at) instanceof SmallThingsBlockEntity set)) {
                return InteractionResult.FAIL;
            }
            set.set(with, vases);
        } else {
            // asked for anew: being asked about the block put it back with a block entity of its own (Permission)
            if (!(level.getBlockEntity(at) instanceof SmallThingsBlockEntity set) || !set.add(one)) {
                return InteractionResult.FAIL;
            }
            level.setBlock(at, becomes, Block.UPDATE_ALL);
        }
        SetDown.placed(player, at, held);
        held.consume(1, player);
        kind.sound(level, at, one);
        level.gameEvent(player, GameEvent.BLOCK_CHANGE, at);
        return InteractionResult.SUCCESS;
    }

    /**
     * The thing at {@code place} of the mixed set at {@code pos} taken out of it, with what is poured in it, on the server:
     * the others close up, and stand in their own block again when they are all of one kind. Empty when none stands there,
     * or a flower stands in it (take that out first).
     */
    public static ItemStack take(Level level, BlockPos pos, int place) {
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof SmallThingsBlockEntity set)) {
            return ItemStack.EMPTY;
        }
        ItemStack taken = set.remove(place);
        if (!taken.isEmpty()) {
            settle(level, pos, set);
        }
        return taken;
    }

    /** The block at {@code pos} to match what its set holds: none, things of one kind (their own block), or a mixed set. */
    static void settle(Level level, BlockPos pos, SmallThingsBlockEntity set) {
        List<ItemStack> things = set.things();
        if (things.isEmpty()) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            return;
        }
        BlockState state = level.getBlockState(pos);
        Direction facing = state.getValue(SmallThingsBlock.FACING);
        boolean lit = state.getValue(SmallThingsBlock.LIT);
        SmallThing kind = kind(things.getFirst());
        BlockState alone = things.stream().allMatch(kind::is) ? kind.alone(things, facing, lit) : null;
        if (alone == null || !alone.canSurvive(level, pos)) {
            level.setBlock(pos, SmallThingsBlock.state(things, facing, lit), Block.UPDATE_ALL);
            return;
        }
        VaseSlots vases = new VaseSlots(MOST);
        set.clearInto(vases);
        level.setBlock(pos, alone, Block.UPDATE_ALL);
        kind.settle(level, pos, things, vases);
    }

    /**
     * After the block clicked has had its say, before the item is used: a crafting table still opens under the candles on
     * it, and a glass is still poured into. A claim mod that stops the click has stopped it before this.
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void onUse(UseItemOnBlockEvent event) {
        if (event.getUsePhase() != UseItemOnBlockEvent.UsePhase.ITEM_AFTER_BLOCK) {
            return;
        }
        InteractionResult result = use(event.getUseOnContext());
        if (result != null) {
            event.cancelWithResult(dev.nookworks.port.core.ItemInteractions.of(result));
        }
    }

    /** What is poured in {@code vessel} (water, an add-on's liquid), or null. */
    static @Nullable Fluid poured(ItemStack vessel) {
        Holder<Fluid> poured = vessel.get(ModDataComponents.POURED.get());
        return poured != null && TablewareDrinks.servable(poured.value()) ? TablewareDrinks.source(poured.value()) : null;
    }

    /** {@code vessel} holding {@code liquid}, or nothing for null. */
    static ItemStack pour(ItemStack vessel, @Nullable Fluid liquid) {
        ItemStack with = vessel.copy();
        if (liquid == null) {
            with.remove(ModDataComponents.POURED.get());
        } else {
            with.set(ModDataComponents.POURED.get(), BuiltInRegistries.FLUID.wrapAsHolder(TablewareDrinks.source(liquid)));
        }
        return with;
    }

    /** Whether {@code things} are all the same item. */
    private static boolean oneItem(List<ItemStack> things) {
        return things.stream().allMatch(thing -> thing.is(things.getFirst().getItem()));
    }

    private static List<ItemStack> several(Block block, int count) {
        List<ItemStack> things = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            things.add(new ItemStack(block));
        }
        return things;
    }

    private static final class Vessels implements SmallThing {
        private static @Nullable TablewareBlock block(ItemStack stack) {
            return stack.getItem() instanceof BlockItem item && item.getBlock() instanceof TablewareBlock block ? block : null;
        }

        private static TablewareBlock.Vessel vessel(ItemStack stack) {
            TablewareBlock block = block(stack);
            return block == null ? TablewareBlock.Vessel.GLASS : TablewareBlock.vessel(block.defaultBlockState());
        }

        @Override
        public boolean is(ItemStack stack) {
            return block(stack) != null;
        }

        @Override
        public double half(ItemStack stack) {
            return vessel(stack).half();
        }

        @Override
        public double top(ItemStack stack) {
            return vessel(stack).top();
        }

        @Override
        public double rim(ItemStack stack) {
            return vessel(stack).rim();
        }

        @Override
        public Vases.Water water(ItemStack stack) {
            return TablewareDrinks.vase(poured(stack));
        }

        /** Sneaking too with a drink in it: Nook Cask & Cup drinks one in the hand on a plain use, and sets it down sneaking. */
        @Override
        public boolean joins(ItemStack stack, boolean sneaking) {
            return !sneaking || poured(stack) != null;
        }

        @Override
        public @Nullable List<ItemStack> standing(LevelReader level, BlockPos pos, BlockState state) {
            if (!(state.getBlock() instanceof TablewareBlock)) {
                return null;
            }
            List<ItemStack> things = new ArrayList<>();
            for (int place = 0; place < state.getValue(TablewareBlock.COUNT); place++) {
                things.add(pour(new ItemStack(state.getBlock()), TablewareBlock.liquid(level, pos, place)));
            }
            return things;
        }

        @Override
        public void lift(Level level, BlockPos pos, VaseSlots vases) {
            if (level.getBlockEntity(pos) instanceof TablewareBlockEntity vessels) {
                vessels.vases().giveTo(vases);
            }
        }

        @Override
        public @Nullable BlockState alone(List<ItemStack> things, Direction facing, boolean lit) {
            TablewareBlock block = block(things.getFirst());
            if (block == null || things.size() > MOST || !oneItem(things)) {
                return null;
            }
            BlockState state = block.defaultBlockState().setValue(TablewareBlock.FACING, facing).setValue(TablewareBlock.COUNT, things.size());
            for (int place = 0; place < things.size(); place++) {
                state = state.setValue(TablewareBlock.DRINK.get(place), TablewareBlock.drinkOf(poured(things.get(place))));
            }
            return state;
        }

        @Override
        public void settle(Level level, BlockPos pos, List<ItemStack> things, VaseSlots vases) {
            if (level.getBlockEntity(pos) instanceof TablewareBlockEntity vessels) {
                for (int place = 0; place < things.size(); place++) {
                    Fluid liquid = poured(things.get(place));
                    vessels.setLiquid(place, TablewareBlock.drinkOf(liquid) == TablewareBlock.Drink.LIQUID ? liquid : null);
                }
                vases.giveTo(vessels.vases());
                vessels.setChanged();
                BlockState state = level.getBlockState(pos);
                level.sendBlockUpdated(pos, state, state, Block.UPDATE_ALL);
            }
        }

        @Override
        public @Nullable BlockState look(ItemStack stack, Direction facing, boolean lit, boolean flower) {
            return this.alone(List.of(stack), facing, lit);
        }

        @Override
        public double @Nullable [] foot(ItemStack stack) {
            return new double[] {8, 8}; // a mug's handle does not count
        }
    }

    private static final class Bottles implements SmallThing {
        @Override
        public boolean is(ItemStack stack) {
            return BottleLook.of(stack) != null;
        }

        @Override
        public double half(ItemStack stack) {
            return 1.5;
        }

        @Override
        public double top(ItemStack stack) {
            return 6;
        }

        @Override
        public double rim(ItemStack stack) {
            return PlacedBottlesBlock.MOUTH;
        }

        @Override
        public Vases.Water water(ItemStack stack) {
            return Vases.of(stack);
        }

        @Override
        public boolean bySneaking() {
            return true;
        }

        @Override
        public boolean lifts() {
            return true;
        }

        @Override
        public boolean allowed() {
            return Features.enabled("placed_items");
        }

        @Override
        public @Nullable List<ItemStack> standing(LevelReader level, BlockPos pos, BlockState state) {
            if (!state.is(ModBlocks.PLACED_BOTTLES.get()) || !(level.getBlockEntity(pos) instanceof PlacedBottlesBlockEntity bottles)) {
                return null;
            }
            List<ItemStack> things = new ArrayList<>();
            for (int place = 0; place < bottles.count(); place++) {
                things.add(bottles.bottle(place).copy());
            }
            return things;
        }

        @Override
        public void lift(Level level, BlockPos pos, VaseSlots vases) {
            if (level.getBlockEntity(pos) instanceof PlacedBottlesBlockEntity bottles) {
                bottles.vases().giveTo(vases);
                bottles.leave();
            }
        }

        @Override
        public @Nullable BlockState alone(List<ItemStack> things, Direction facing, boolean lit) {
            return things.size() > PlacedBottlesBlock.MAX ? null
                    : ModBlocks.PLACED_BOTTLES.get().defaultBlockState().setValue(PlacedBottlesBlock.BOTTLES, things.size());
        }

        @Override
        public void settle(Level level, BlockPos pos, List<ItemStack> things, VaseSlots vases) {
            if (level.getBlockEntity(pos) instanceof PlacedBottlesBlockEntity bottles) {
                things.forEach(bottles::add);
                vases.giveTo(bottles.vases());
                bottles.setChanged();
                PlacedBottlesBlock.refresh(level, pos, bottles);
            }
        }

        @Override
        public @Nullable BlockState look(ItemStack stack, Direction facing, boolean lit, boolean flower) {
            return ModBlocks.PLACED_BOTTLES.get().defaultBlockState()
                    .setValue(PlacedBottlesBlock.FILLED.getFirst(), BottleLook.liquid(stack) != -1)
                    .setValue(PlacedBottlesBlock.FLOWER.getFirst(), flower);
        }

        @Override
        public double @Nullable [] foot(ItemStack stack) {
            return PlacedBottlesBlock.AT[0];
        }

        @Override
        public void sound(Level level, BlockPos pos, ItemStack stack) {
            level.playSound(null, pos, ModSounds.PLACED_BOTTLES_CLINK.get(), SoundSource.BLOCKS, 0.6F, 1.0F);
        }
    }

    /** Vanilla's candles, and any other mod's that is a candle as vanilla's are: {@code #minecraft:candles}, no more to it. */
    private static final class Candles implements SmallThing {
        private static @Nullable CandleBlock block(ItemStack stack) {
            return stack.getItem() instanceof BlockItem item && item.getBlock() instanceof CandleBlock block && candle(block.defaultBlockState())
                    ? block : null;
        }

        private static boolean candle(BlockState state) {
            return state.getBlock() instanceof CandleBlock && state.is(BlockTags.CANDLES) && !state.hasBlockEntity();
        }

        @Override
        public boolean is(ItemStack stack) {
            return block(stack) != null;
        }

        @Override
        public double half(ItemStack stack) {
            return 1;
        }

        @Override
        public double top(ItemStack stack) {
            return 6;
        }

        @Override
        public boolean allowed() {
            return Features.enabled(PART);
        }

        @Override
        public @Nullable List<ItemStack> standing(LevelReader level, BlockPos pos, BlockState state) {
            return candle(state) && !state.getValue(CandleBlock.WATERLOGGED) && this.is(new ItemStack(state.getBlock()))
                    ? several(state.getBlock(), state.getValue(CandleBlock.CANDLES)) : null;
        }

        @Override
        public @Nullable BlockState alone(List<ItemStack> things, Direction facing, boolean lit) {
            CandleBlock block = block(things.getFirst());
            return block == null || things.size() > CandleBlock.MAX_CANDLES || !oneItem(things) ? null
                    : block.defaultBlockState().setValue(CandleBlock.CANDLES, things.size()).setValue(CandleBlock.LIT, lit);
        }

        @Override
        public @Nullable BlockState look(ItemStack stack, Direction facing, boolean lit, boolean flower) {
            return this.alone(List.of(stack), facing, lit);
        }
    }

    private static final class SeaPickles implements SmallThing {
        @Override
        public boolean is(ItemStack stack) {
            return stack.is(Items.SEA_PICKLE);
        }

        @Override
        public double half(ItemStack stack) {
            return 2;
        }

        @Override
        public double top(ItemStack stack) {
            return 6;
        }

        @Override
        public boolean allowed() {
            return Features.enabled(PART);
        }

        /** Out of water only, where they give no light. */
        @Override
        public @Nullable List<ItemStack> standing(LevelReader level, BlockPos pos, BlockState state) {
            return state.is(Blocks.SEA_PICKLE) && !state.getValue(SeaPickleBlock.WATERLOGGED)
                    ? several(Blocks.SEA_PICKLE, state.getValue(SeaPickleBlock.PICKLES)) : null;
        }

        @Override
        public @Nullable BlockState alone(List<ItemStack> things, Direction facing, boolean lit) {
            return things.size() > SeaPickleBlock.MAX_PICKLES ? null : Blocks.SEA_PICKLE.defaultBlockState()
                    .setValue(SeaPickleBlock.WATERLOGGED, false).setValue(SeaPickleBlock.PICKLES, things.size());
        }

        @Override
        public @Nullable BlockState look(ItemStack stack, Direction facing, boolean lit, boolean flower) {
            return this.alone(List.of(stack), facing, lit);
        }
    }

    private static final class TurtleEggs implements SmallThing {
        @Override
        public boolean is(ItemStack stack) {
            return stack.is(Items.TURTLE_EGG);
        }

        @Override
        public double half(ItemStack stack) {
            return 2;
        }

        @Override
        public double top(ItemStack stack) {
            return 7;
        }

        @Override
        public boolean allowed() {
            return Features.enabled(PART);
        }

        /** Eggs on sand are to hatch, not to be laid among other things. */
        @Override
        public boolean fits(LevelReader level, BlockPos pos) {
            return !TurtleEggBlock.onSand(level, pos);
        }

        /** None that lie on sand or have begun to crack: those are left to hatch. */
        @Override
        public @Nullable List<ItemStack> standing(LevelReader level, BlockPos pos, BlockState state) {
            return state.is(Blocks.TURTLE_EGG) && state.getValue(TurtleEggBlock.HATCH) == 0 && this.fits(level, pos)
                    ? several(Blocks.TURTLE_EGG, state.getValue(TurtleEggBlock.EGGS)) : null;
        }

        @Override
        public @Nullable BlockState alone(List<ItemStack> things, Direction facing, boolean lit) {
            return things.size() > TurtleEggBlock.MAX_EGGS ? null
                    : Blocks.TURTLE_EGG.defaultBlockState().setValue(TurtleEggBlock.EGGS, things.size());
        }

        @Override
        public @Nullable BlockState look(ItemStack stack, Direction facing, boolean lit, boolean flower) {
            return this.alone(List.of(stack), facing, lit);
        }
    }

    private static final class Bowls implements SmallThing {
        @Override
        public boolean is(ItemStack stack) {
            return Plating.setsDownAsBowl(stack);
        }

        /** A bowl is eight pixels across, drawn at {@link PlacedBowlsBlock#SCALE}. */
        @Override
        public double half(ItemStack stack) {
            return 3.4;
        }

        @Override
        public double top(ItemStack stack) {
            return 4;
        }

        @Override
        public boolean bySneaking() {
            return true;
        }

        @Override
        public boolean lifts() {
            return true;
        }

        @Override
        public boolean front() {
            return true;
        }

        @Override
        public int most() {
            return PlacedBowlsBlock.MAX;
        }

        @Override
        public boolean allowed() {
            return Features.enabled("placed_items");
        }

        @Override
        public @Nullable List<ItemStack> standing(LevelReader level, BlockPos pos, BlockState state) {
            if (!state.is(ModKitchen.PLACED_BOWLS.get()) || !(level.getBlockEntity(pos) instanceof PlacedBowlsBlockEntity bowls)) {
                return null;
            }
            List<ItemStack> things = new ArrayList<>();
            for (int place = 0; place < bowls.count(); place++) {
                things.add(bowls.bowl(place).copy());
            }
            return things;
        }

        @Override
        public void lift(Level level, BlockPos pos, VaseSlots vases) {
            if (level.getBlockEntity(pos) instanceof PlacedBowlsBlockEntity bowls) {
                while (bowls.count() > 0) {
                    bowls.take();
                }
            }
        }

        @Override
        public @Nullable BlockState alone(List<ItemStack> things, Direction facing, boolean lit) {
            return things.size() > PlacedBowlsBlock.MAX ? null : ModKitchen.PLACED_BOWLS.get().defaultBlockState()
                    .setValue(PlacedBowlsBlock.BOWLS, things.size()).setValue(PlacedBowlsBlock.FACING, facing);
        }

        @Override
        public void settle(Level level, BlockPos pos, List<ItemStack> things, VaseSlots vases) {
            if (level.getBlockEntity(pos) instanceof PlacedBowlsBlockEntity bowls) {
                things.forEach(bowls::add);
            }
        }

        @Override
        public @Nullable BlockState look(ItemStack stack, Direction facing, boolean lit, boolean flower) {
            return null; // a dish, drawn as one
        }

        @Override
        public void sound(Level level, BlockPos pos, ItemStack stack) {
            level.playSound(null, pos, ModSounds.TRAY_KNOCK.get(), SoundSource.BLOCKS, 0.5F, 1.07F);
        }
    }

    private static final class Other implements SmallThing {
        @Override
        public boolean is(ItemStack stack) {
            return of(stack) == null;
        }

        @Override
        public double half(ItemStack stack) {
            return 2;
        }

        @Override
        public double top(ItemStack stack) {
            return 6;
        }

        @Override
        public boolean lifts() {
            return true;
        }

        @Override
        public @Nullable List<ItemStack> standing(LevelReader level, BlockPos pos, BlockState state) {
            return null;
        }

        @Override
        public @Nullable BlockState alone(List<ItemStack> things, Direction facing, boolean lit) {
            return null;
        }

        @Override
        public @Nullable BlockState look(ItemStack stack, Direction facing, boolean lit, boolean flower) {
            return null;
        }

        @Override
        public boolean asItem() {
            return true;
        }
    }
}

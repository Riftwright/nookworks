package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;

import dev.nookworks.fluid.CopperTankBlockEntity;
import dev.nookworks.fluid.CopperTankColumn;
import dev.nookworks.fluid.FluidPipeBlockEntity;
import dev.nookworks.fluid.LineContent;
import dev.nookworks.fluid.Tanks;
import dev.nookworks.machine.SightGlass;
import dev.nookworks.oil.OilFluids;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModDataComponents;
import dev.nookworks.registry.ModOil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/**
 * Copper Tanks stacked are one tank ({@link CopperTankColumn}; nookTechnology's TankTests, brought here with the column,
 * 2026-12-01): one tank to a pipe at any of them - filled from the bottom up, drawn from the top down; a tank of another
 * liquid ends a column; a bucket or a bottle on one fills or draws the column; the readout and a comparator read it
 * whole; a full tank set on empty ones settles down into them; a run taller than sixteen is cut into columns of sixteen
 * from its bottom; a stranger's tank across a claim's edge is no part of a column. A pipe that keeps the handler it was
 * given follows the stack as it grows and shrinks, and a tank broken off a column is out of it at once: no fluid made or
 * lost; a pipe at a tank left alone is handed that tank's own handler again. A machine sending its output up fills a
 * column over it from the bottom.
 */
final class CopperTankColumnTests {
    static void register() {
        NookworksGameTests.test("copper_tanks_stacked_fill_from_the_bottom_and_draw_from_the_top", CopperTankColumnTests::column);
        NookworksGameTests.test("copper_tanks_of_two_liquids_are_two_columns", CopperTankColumnTests::twoLiquids);
        NookworksGameTests.test("a_bucket_on_a_stacked_copper_tank_fills_the_column", CopperTankColumnTests::bucket);
        NookworksGameTests.test("a_bottle_at_a_stacked_copper_tank_draws_from_the_column", CopperTankColumnTests::bottle);
        NookworksGameTests.test("stacked_copper_tanks_filled_by_bucket_show_their_fill", CopperTankColumnTests::sightGlasses);
        NookworksGameTests.test("stacked_copper_tanks_read_whole_to_the_hand_and_a_comparator", CopperTankColumnTests::readout);
        NookworksGameTests.test("a_comparator_at_stacked_copper_tanks_hears_a_tank_set_on_or_taken_off", CopperTankColumnTests::comparatorHears);
        NookworksGameTests.test("a_full_copper_tank_on_empty_ones_settles_into_them", 200, CopperTankColumnTests::settles);
        NookworksGameTests.test("copper_tanks_cached_by_a_pipe_follow_the_stack", CopperTankColumnTests::cachedFollows);
        NookworksGameTests.test("copper_tanks_broken_under_a_pulling_pipe_make_no_fluid", 120, CopperTankColumnTests::brokenWhilePulled);
        NookworksGameTests.test("copper_tanks_poured_after_a_break_lose_nothing", CopperTankColumnTests::pouredAfterABreak);
        NookworksGameTests.test("copper_tanks_refuse_a_second_fluid", CopperTankColumnTests::secondFluid);
        NookworksGameTests.test("copper_tanks_taller_than_sixteen_are_cut_from_the_bottom", CopperTankColumnTests::tallRun);
        NookworksGameTests.test("copper_tanks_left_alone_hand_a_cached_pipe_their_own_handler", CopperTankColumnTests::leftAlone);
        NookworksGameTests.test("copper_tanks_of_a_stranger_across_a_claims_edge_are_no_column", CopperTankColumnTests::strangers);
        NookworksGameTests.test("copper_tanks_stacked_on_a_machine_fill_from_the_bottom", CopperTankColumnTests::onAMachine);
    }

    private static List<CopperTankBlockEntity> stack(GameTestHelper helper, int x, int z, int count) {
        List<CopperTankBlockEntity> tanks = new ArrayList<>();
        for (int y = 1; y <= count; y++) {
            helper.setBlock(new BlockPos(x, y, z), ModBlocks.COPPER_TANK.get());
            tanks.add(helper.getBlockEntity(new BlockPos(x, y, z), CopperTankBlockEntity.class));
        }
        return tanks;
    }

    /** The fluid side a pipe on the north of the tank at {@code pos} sees. */
    private static ResourceHandler<FluidResource> pipeAt(GameTestHelper helper, BlockPos pos) {
        return helper.getLevel().getCapability(Capabilities.Fluid.BLOCK, helper.absolutePos(pos), Direction.NORTH);
    }

    private static int insert(ResourceHandler<FluidResource> handler, FluidResource fluid, int amount) {
        try (Transaction transaction = Transaction.openRoot()) {
            int taken = handler.insert(0, fluid, amount, transaction);
            transaction.commit();
            return taken;
        }
    }

    private static int extract(ResourceHandler<FluidResource> handler, FluidResource fluid, int amount) {
        try (Transaction transaction = Transaction.openRoot()) {
            int given = handler.extract(0, fluid, amount, transaction);
            transaction.commit();
            return given;
        }
    }

    private static String amounts(List<CopperTankBlockEntity> tanks) {
        return tanks.stream().map(tank -> String.valueOf(tank.amount())).toList().toString();
    }

    private static void use(GameTestHelper helper, Player player, ItemStack stack, BlockPos pos) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos at = helper.absolutePos(pos);
        helper.getBlockState(pos).useItemOn(player.getMainHandItem(), helper.getLevel(), player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at), Direction.NORTH, at, false));
    }

    /**
     * Three tanks: 40,000 mB poured in at the top fill the bottom and the middle and half the top; 20,000 drawn at the
     * bottom empty the top first; 10,000 more poured in at the full bottom go up into the middle.
     */
    static void column(GameTestHelper helper) {
        List<CopperTankBlockEntity> tanks = stack(helper, 3, 3, 3);
        FluidResource water = FluidResource.of(Fluids.WATER);
        check(helper, insert(pipeAt(helper, new BlockPos(3, 3, 3)), water, 40_000) == 40_000, "the column takes 40,000 mB at its top");
        check(helper, tanks.get(0).amount() == 16_000 && tanks.get(1).amount() == 16_000 && tanks.get(2).amount() == 8_000,
                "filled from the bottom up: " + amounts(tanks));
        check(helper, extract(pipeAt(helper, new BlockPos(3, 1, 3)), water, 20_000) == 20_000, "and gives 20,000 at its bottom");
        check(helper, tanks.get(0).amount() == 16_000 && tanks.get(1).amount() == 4_000 && tanks.get(2).amount() == 0,
                "drawn from the top down: " + amounts(tanks));
        check(helper, insert(pipeAt(helper, new BlockPos(3, 1, 3)), water, 10_000) == 10_000 && tanks.get(1).amount() == 14_000,
                "poured in at the full bottom, it goes up into the middle: " + amounts(tanks));
        helper.succeed();
    }

    /** Water at the bottom, vegetable oil over it: oil poured in at the top fills the oil's tanks and leaves the water be. */
    static void twoLiquids(GameTestHelper helper) {
        List<CopperTankBlockEntity> tanks = stack(helper, 3, 3, 3);
        Tanks.set(tanks.get(0).fluidHandler(), Fluids.WATER, 2_000);
        Tanks.set(tanks.get(1).fluidHandler(), OilFluids.SOURCE.get(), 2_000);
        FluidResource oil = FluidResource.of(OilFluids.SOURCE.get());
        check(helper, insert(pipeAt(helper, new BlockPos(3, 3, 3)), oil, 40_000) == 30_000, "the oil's two tanks take 30,000 more");
        check(helper, tanks.get(0).amount() == 2_000 && tanks.get(0).resource().getFluid().isSame(Fluids.WATER)
                && tanks.get(1).amount() == 16_000 && tanks.get(2).amount() == 16_000, "the water is left be: " + amounts(tanks));
        helper.succeed();
    }

    /** A full bottom tank with an empty one on it: a water bucket used on the bottom one pours into the column. */
    static void bucket(GameTestHelper helper) {
        List<CopperTankBlockEntity> tanks = stack(helper, 3, 3, 2);
        Tanks.set(tanks.get(0).fluidHandler(), Fluids.WATER, CopperTankBlockEntity.CAPACITY);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        use(helper, player, new ItemStack(Items.WATER_BUCKET), new BlockPos(3, 1, 3));
        check(helper, player.getMainHandItem().is(Items.BUCKET) && tanks.get(1).amount() == 1_000,
                "the bucket is emptied into the tank over the full one: " + amounts(tanks));
        helper.succeed();
    }

    /**
     * A full bottom tank under an empty one: a glass bottle used on the empty top tank draws from the column (alone, the
     * empty tank had too little), and one of oil poured in at the bottom is refused - the column holds water.
     */
    static void bottle(GameTestHelper helper) {
        List<CopperTankBlockEntity> tanks = stack(helper, 3, 3, 2);
        Tanks.set(tanks.get(0).fluidHandler(), Fluids.WATER, CopperTankBlockEntity.CAPACITY);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        use(helper, player, new ItemStack(Items.GLASS_BOTTLE), new BlockPos(3, 2, 3));
        check(helper, waterBottle(player.getMainHandItem()) && tanks.get(0).amount() == CopperTankBlockEntity.CAPACITY - 250,
                "a bottle of water drawn through the empty top tank: " + player.getMainHandItem() + " " + amounts(tanks));
        ItemStack oil = dev.nookworks.fluid.Bottles.filled(OilFluids.SOURCE.get());
        check(helper, !oil.isEmpty(), "there is a bottle of vegetable oil");
        use(helper, player, oil, new BlockPos(3, 1, 3));
        check(helper, ItemStack.isSameItemSameComponents(player.getMainHandItem(), oil) && tanks.get(1).amount() == 0,
                "oil is not poured into a column of water: " + amounts(tanks));
        helper.succeed();
    }

    /** Whether {@code stack} is a bottle of water. */
    private static boolean waterBottle(ItemStack stack) {
        var fluid = dev.nookworks.fluid.Bottles.fluidOf(stack);
        return fluid != null && fluid.isSame(Fluids.WATER);
    }

    /**
     * Each tank of a column shows its own fill: 64 buckets of wood vinegar used on the top tank of four fill each, and
     * each one's sight glass - its block state, which the client draws and a reloaded chunk keeps - says what it holds;
     * 24,000 drawn at the bottom empty the top and half the third, and their glasses follow.
     */
    static void sightGlasses(GameTestHelper helper) {
        List<CopperTankBlockEntity> tanks = stack(helper, 3, 3, 4);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos top = new BlockPos(3, 4, 3);
        for (int i = 0; i < 64; i++) {
            use(helper, player, new ItemStack(ModOil.WOOD_VINEGAR_BUCKET.get()), top);
        }
        check(helper, tanks.stream().allMatch(tank -> tank.amount() == CopperTankBlockEntity.CAPACITY), "64 buckets fill the four: " + amounts(tanks));
        shown(helper, tanks, "filled by bucket");
        check(helper, extract(pipeAt(helper, new BlockPos(3, 1, 3)), FluidResource.of(OilFluids.WOOD_VINEGAR.get()), 24_000) == 24_000,
                "24,000 drawn at the bottom");
        shown(helper, tanks, "drawn from the top down");
        helper.succeed();
    }

    /** Each tank's sight glass (its block state) says what it holds. */
    private static void shown(GameTestHelper helper, List<CopperTankBlockEntity> tanks, String when) {
        for (CopperTankBlockEntity tank : tanks) {
            var state = helper.getLevel().getBlockState(tank.getBlockPos());
            LineContent content = LineContent.of(tank.resource(), tank.amount());
            int level = SightGlass.level(tank.amount(), CopperTankBlockEntity.CAPACITY);
            check(helper, state.getValue(LineContent.PROPERTY) == content && state.getValue(SightGlass.LEVEL) == level,
                    when + ": the tank holding " + tank.amount() + " shows " + state.getValue(LineContent.PROPERTY) + " "
                            + state.getValue(SightGlass.LEVEL) + ", not " + content + " " + level + " (" + amounts(tanks) + ")");
        }
    }

    /**
     * Four tanks, 32,000 mB in the lowest two: the empty top tank's readout says the four's whole, and its comparator
     * reads half; a lone tank's readout is as it was.
     */
    static void readout(GameTestHelper helper) {
        List<CopperTankBlockEntity> tanks = stack(helper, 3, 3, 4);
        Tanks.set(tanks.get(0).fluidHandler(), Fluids.WATER, CopperTankBlockEntity.CAPACITY);
        Tanks.set(tanks.get(1).fluidHandler(), Fluids.WATER, CopperTankBlockEntity.CAPACITY);
        List<Object> args = new ArrayList<>();
        String[] key = new String[1];
        Consumer<net.minecraft.network.chat.Component> read = line -> {
            if (line.getContents() instanceof TranslatableContents translatable) {
                key[0] = translatable.getKey();
                args.clear();
                args.addAll(List.of(translatable.getArgs()));
            }
        };
        tanks.get(3).readout(read);
        // read by what it says, not by whose key: an older nookTechnology, its own column still hooked in, says the same
        // in a key of its own (2026-12-01)
        check(helper, "nookworks.copper_tank.column".equals(key[0]) || "gui.nooktech.copper_tank_column".equals(key[0]),
                "the readout is the column's: " + key[0]);
        check(helper, args.size() == 4 && args.get(0).equals(4) && args.get(2) instanceof Component held && "32,000".equals(held.getString())
                        && args.get(3) instanceof Component room && "64,000".equals(room.getString()),
                "four tanks, 32,000 of 64,000 mB: " + args);
        int signal = tanks.get(3).comparatorSignal();
        check(helper, signal == 1 + 32_000 * 14 / 64_000, "the empty top tank's comparator reads the column half full: " + signal);
        helper.setBlock(new BlockPos(1, 1, 1), ModBlocks.COPPER_TANK.get());
        helper.getBlockEntity(new BlockPos(1, 1, 1), CopperTankBlockEntity.class).readout(read);
        check(helper, "nookworks.copper_tank.empty".equals(key[0]), "a lone tank reads as itself: " + key[0]);
        helper.succeed();
    }

    /**
     * Two full tanks, a comparator at the lower: an empty tank set on top makes the column a third emptier, and taken off
     * again full, though no liquid moved - the comparator hears both (r27: it kept its old reading till liquid moved).
     */
    static void comparatorHears(GameTestHelper helper) {
        BlockPos at = new BlockPos(4, 1, 3);
        helper.setBlock(at.below(), Blocks.STONE);
        helper.setBlock(at, Blocks.COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING, Direction.WEST));
        stack(helper, 3, 3, 2);
        check(helper, insert(pipeAt(helper, new BlockPos(3, 1, 3)), FluidResource.of(Fluids.WATER), 2 * CopperTankBlockEntity.CAPACITY)
                == 2 * CopperTankBlockEntity.CAPACITY, "the two tanks filled by a pipe");
        BlockPos top = new BlockPos(3, 3, 3);
        int third = 1 + 2 * CopperTankBlockEntity.CAPACITY * 14 / (3 * CopperTankBlockEntity.CAPACITY);
        helper.startSequence()
                .thenExecuteAfter(4, () -> check(helper, signal(helper, at) == 15, "two full tanks read 15: " + signal(helper, at)))
                .thenExecute(() -> helper.setBlock(top, ModBlocks.COPPER_TANK.get()))
                .thenExecuteAfter(4, () -> check(helper, signal(helper, at) == third,
                        "an empty tank set on top: the comparator reads " + third + ", not " + signal(helper, at)))
                .thenExecute(() -> helper.setBlock(top, Blocks.AIR))
                .thenExecuteAfter(4, () -> check(helper, signal(helper, at) == 15,
                        "the empty tank taken off: 15 again, not " + signal(helper, at)))
                .thenSucceed();
    }

    private static int signal(GameTestHelper helper, BlockPos comparator) {
        return helper.getBlockEntity(comparator, ComparatorBlockEntity.class).getOutputSignal();
    }

    /** A full tank set on two empty ones pours down into them. */
    static void settles(GameTestHelper helper) {
        List<CopperTankBlockEntity> tanks = stack(helper, 3, 3, 3);
        Tanks.set(tanks.get(2).fluidHandler(), Fluids.WATER, CopperTankBlockEntity.CAPACITY);
        helper.succeedWhen(() -> check(helper, tanks.get(0).amount() == CopperTankBlockEntity.CAPACITY && tanks.get(2).amount() == 0,
                "it settles to the bottom: " + amounts(tanks)));
    }

    /** Breaks the block at {@code pos} as a player's hand would, its drops let fall (the helper's own breaking drops nothing). */
    private static void breakBlock(GameTestHelper helper, BlockPos pos) {
        helper.getLevel().destroyBlock(helper.absolutePos(pos), true);
    }

    /** What the Copper Tanks dropped in the arena hold, all together. */
    private static int dropped(GameTestHelper helper) {
        int amount = 0;
        for (ItemEntity item : helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(2),
                item -> item.getItem().is(ModBlocks.COPPER_TANK.get().asItem()))) {
            amount += item.getItem().getOrDefault(ModDataComponents.FLUID_CONTENTS.get(), SimpleFluidContent.EMPTY).getAmount();
        }
        return amount;
    }

    /**
     * A pipe's cache of a lone tank, two more tanks then set on it: 40,000 mB poured in through the cache it kept fill all
     * three from the bottom; the top one broken, its item holds its 8,000, and 48,000 asked through the same cache give
     * exactly the 32,000 the two left hold.
     */
    static void cachedFollows(GameTestHelper helper) {
        BlockPos lone = new BlockPos(3, 1, 3);
        helper.setBlock(lone, ModBlocks.COPPER_TANK.get());
        BlockCapabilityCache<ResourceHandler<FluidResource>, @Nullable Direction> cache = BlockCapabilityCache.create(Capabilities.Fluid.BLOCK,
                helper.getLevel(), helper.absolutePos(lone), Direction.NORTH);
        check(helper, cache.getCapability() != null, "a pipe's cache finds the lone tank");
        helper.setBlock(lone.above(), ModBlocks.COPPER_TANK.get());
        helper.setBlock(lone.above(2), ModBlocks.COPPER_TANK.get());
        helper.runAfterDelay(1, () -> {
            List<CopperTankBlockEntity> tanks = List.of(helper.getBlockEntity(lone, CopperTankBlockEntity.class),
                    helper.getBlockEntity(lone.above(), CopperTankBlockEntity.class), helper.getBlockEntity(lone.above(2), CopperTankBlockEntity.class));
            FluidResource water = FluidResource.of(Fluids.WATER);
            check(helper, insert(cache.getCapability(), water, 40_000) == 40_000, "the kept cache takes 40,000 mB: the stack set on it, not the lone tank");
            check(helper, tanks.get(0).amount() == 16_000 && tanks.get(1).amount() == 16_000 && tanks.get(2).amount() == 8_000,
                    "filled from the bottom up: " + amounts(tanks));
            breakBlock(helper, lone.above(2));
            check(helper, dropped(helper) == 8_000, "the top tank broken, its item holds its 8,000 mB: " + dropped(helper));
            int given = extract(cache.getCapability(), water, 48_000);
            check(helper, given == 32_000, "48,000 asked through the same cache give the 32,000 left, not the broken tank's too: " + given);
            helper.succeed();
        });
    }

    private static void place(GameTestHelper helper, BlockPos pos, BlockState state) {
        helper.setBlock(pos, Block.updateFromNeighbourShapes(state, helper.getLevel(), helper.absolutePos(pos)));
    }

    /**
     * Two full tanks, a pipe pulling from the lower one into a far tank: the upper one broken while the pipe draws it
     * down, the water in the lower tank, the far one, the pipes and the dropped tank is still the 32,000 mB there was.
     */
    static void brokenWhilePulled(GameTestHelper helper) {
        List<CopperTankBlockEntity> tanks = stack(helper, 1, 3, 2);
        tanks.forEach(tank -> Tanks.set(tank.fluidHandler(), Fluids.WATER, CopperTankBlockEntity.CAPACITY));
        helper.setBlock(new BlockPos(4, 1, 3), ModBlocks.COPPER_TANK.get());
        CopperTankBlockEntity far = helper.getBlockEntity(new BlockPos(4, 1, 3), CopperTankBlockEntity.class);
        List<FluidPipeBlockEntity> pipes = new ArrayList<>();
        for (int x = 2; x <= 3; x++) {
            place(helper, new BlockPos(x, 1, 3), ModBlocks.COPPER_PIPE.get().defaultBlockState());
            pipes.add(helper.getBlockEntity(new BlockPos(x, 1, 3), FluidPipeBlockEntity.class));
        }
        check(helper, pipes.getFirst().cycle(helper.getLevel(), Direction.WEST) == FluidPipeBlockEntity.SideSetting.PULLING,
                "the pipe beside the lower tank is set to pull from it");
        helper.runAfterDelay(5, () -> {
            check(helper, tanks.get(1).amount() < CopperTankBlockEntity.CAPACITY, "the pipe draws the column from the top: " + amounts(tanks));
            breakBlock(helper, new BlockPos(1, 2, 3));
        });
        helper.runAfterDelay(80, () -> {
            int inPipes = pipes.stream().mapToInt(FluidPipeBlockEntity::stored).sum();
            int total = tanks.getFirst().amount() + far.amount() + inPipes + dropped(helper);
            check(helper, far.amount() > 0, "the far tank fills");
            check(helper, total == 2 * CopperTankBlockEntity.CAPACITY, "no water made or lost: lower tank " + tanks.getFirst().amount() + ", far tank "
                    + far.amount() + ", pipes " + inPipes + ", dropped " + dropped(helper) + " = " + total);
            helper.succeed();
        });
    }

    /**
     * A pipe's handlers of both tanks of a column kept, the top tank broken: poured in through the top one's, nothing is
     * taken (it would go nowhere); through the bottom one's, the tank left takes it.
     */
    static void pouredAfterABreak(GameTestHelper helper) {
        List<CopperTankBlockEntity> tanks = stack(helper, 3, 3, 2);
        ResourceHandler<FluidResource> top = pipeAt(helper, new BlockPos(3, 2, 3));
        ResourceHandler<FluidResource> bottom = pipeAt(helper, new BlockPos(3, 1, 3));
        breakBlock(helper, new BlockPos(3, 2, 3));
        FluidResource water = FluidResource.of(Fluids.WATER);
        check(helper, insert(top, water, 4_000) == 0, "the broken tank's handler takes nothing");
        check(helper, insert(bottom, water, 4_000) == 4_000 && tanks.getFirst().amount() == 4_000, "the tank left takes it: " + amounts(tanks));
        helper.succeed();
    }

    /** Water in the bottom tank: vegetable oil poured in at the empty top tank is refused, not laid over the water. */
    static void secondFluid(GameTestHelper helper) {
        List<CopperTankBlockEntity> tanks = stack(helper, 3, 3, 2);
        Tanks.set(tanks.getFirst().fluidHandler(), Fluids.WATER, 2_000);
        check(helper, insert(pipeAt(helper, new BlockPos(3, 2, 3)), FluidResource.of(OilFluids.SOURCE.get()), 1_000) == 0,
                "oil is refused by a column of water");
        check(helper, tanks.get(1).amount() == 0, "the top tank stays empty: " + amounts(tanks));
        helper.succeed();
    }

    /**
     * Seventeen tanks in a run (the top eight above the arena, which a fresh test world leaves free): the lowest and the
     * sixteenth tank both give the same column of the lowest sixteen, the seventeenth stands as a column of its own, and
     * 20,000 mB poured in at it fill it alone, 16,000, the sixteen under it left empty.
     */
    static void tallRun(GameTestHelper helper) {
        List<CopperTankBlockEntity> tanks = stack(helper, 3, 3, CopperTankColumn.MOST + 1);
        List<CopperTankBlockEntity> lowest = tanks.subList(0, CopperTankColumn.MOST);
        check(helper, CopperTankColumn.tanks(tanks.getFirst()).equals(lowest), "the lowest tank gives the lowest sixteen");
        check(helper, CopperTankColumn.tanks(tanks.get(CopperTankColumn.MOST - 1)).equals(lowest), "and so does the sixteenth, the same column");
        check(helper, CopperTankColumn.tanks(tanks.getLast()).equals(List.of(tanks.getLast())), "the seventeenth is a column of its own");
        FluidResource water = FluidResource.of(Fluids.WATER);
        int taken = insert(pipeAt(helper, new BlockPos(3, CopperTankColumn.MOST + 1, 3)), water, 20_000);
        check(helper, taken == CopperTankBlockEntity.CAPACITY && tanks.getLast().amount() == CopperTankBlockEntity.CAPACITY,
                "poured in at the seventeenth, it alone takes 16,000 mB: " + taken);
        check(helper, lowest.stream().allMatch(tank -> tank.amount() == 0), "the sixteen under it left empty: " + amounts(lowest));
        for (int y = CopperTankColumn.MOST + 1; y >= 10; y--) { // what stands above the arena, which nothing else clears
            helper.setBlock(new BlockPos(3, y, 3), Blocks.AIR);
        }
        helper.succeed();
    }

    /**
     * Two tanks, a pipe's cache of the lower one handed their column: the upper one broken, the cache it kept is handed
     * the lower tank's own handler again.
     */
    static void leftAlone(GameTestHelper helper) {
        List<CopperTankBlockEntity> tanks = stack(helper, 3, 3, 2);
        CopperTankBlockEntity lower = tanks.getFirst();
        helper.runAfterDelay(1, () -> {
            BlockCapabilityCache<ResourceHandler<FluidResource>, @Nullable Direction> cache = BlockCapabilityCache.create(Capabilities.Fluid.BLOCK,
                    helper.getLevel(), helper.absolutePos(new BlockPos(3, 1, 3)), Direction.NORTH);
            // told by what it holds, not by its class: an older nookTechnology hands out a column of its own, the same
            FluidResource water = FluidResource.of(Fluids.WATER);
            var stacked = cache.getCapability();
            check(helper, stacked != null && stacked.getCapacityAsLong(0, water) == 2L * CopperTankBlockEntity.CAPACITY,
                    "stacked, the cache is handed the column of two: " + stacked);
            breakBlock(helper, new BlockPos(3, 2, 3));
            // the tank's own: a side's is its tank wrapped to note what pipes bring in - but no column
            var alone = cache.getCapability();
            check(helper, alone != null && alone.getCapacityAsLong(0, water) == CopperTankBlockEntity.CAPACITY
                    && alone.getAmountAsLong(0) == lower.fluidHandler().getAmountAsLong(0),
                    "left alone, the cache is handed the tank's own handler: " + alone);
            helper.succeed();
        });
    }

    /**
     * A claimed tank over a stranger's tank set under the claim's floor (a claim mod's refusal stood in by a
     * BreakBlockEvent listener, as the claim tests do): no column - the stranger would draw the claimed tank dry
     * through it (nookTechnology's U4-1). One owner's stacked tanks are one column.
     */
    static void strangers(GameTestHelper helper) {
        List<CopperTankBlockEntity> tanks = stack(helper, 1, 1, 2);
        CopperTankBlockEntity under = tanks.get(0);
        CopperTankBlockEntity over = tanks.get(1);
        UUID claimant = UUID.randomUUID();
        over.setOwner(claimant);
        under.setOwner(UUID.randomUUID());
        BlockPos claimed = helper.absolutePos(new BlockPos(1, 2, 1));
        Consumer<BreakBlockEvent> claim = event -> {
            if (claimed.equals(event.getPos())) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(BreakBlockEvent.class, claim);
        try {
            check(helper, CopperTankColumn.tanks(under).size() == 1 && CopperTankColumn.tanks(over).size() == 1,
                    "a stranger's Copper Tank under a claimed one is no column with it: " + CopperTankColumn.tanks(under).size());
        } finally {
            NeoForge.EVENT_BUS.unregister(claim);
        }
        under.setOwner(claimant);
        check(helper, CopperTankColumn.tanks(under).size() == 2, "one owner's stacked tanks are one column");
        helper.succeed();
    }

    /**
     * Two tanks stood on a machine that sends its output up ({@link Tanks#above}): what it sends fills the column from
     * the bottom - 20,000 mB fill the lower tank and 4,000 of the upper, where the lower alone took 16,000 and no more.
     */
    static void onAMachine(GameTestHelper helper) {
        List<CopperTankBlockEntity> tanks = new ArrayList<>();
        for (int y = 2; y <= 3; y++) {
            helper.setBlock(new BlockPos(3, y, 3), ModBlocks.COPPER_TANK.get());
            tanks.add(helper.getBlockEntity(new BlockPos(3, y, 3), CopperTankBlockEntity.class));
        }
        ResourceHandler<FluidResource> up = Tanks.above(helper.getLevel(), helper.absolutePos(new BlockPos(3, 1, 3)));
        check(helper, up != null && insert(up, FluidResource.of(Fluids.WATER), 20_000) == 20_000, "the column takes 20,000 mB from below");
        check(helper, tanks.get(0).amount() == 16_000 && tanks.get(1).amount() == 4_000, "from the bottom up: " + amounts(tanks));
        helper.succeed();
    }

    private CopperTankColumnTests() {}
}

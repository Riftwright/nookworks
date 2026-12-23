package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import java.util.ArrayList;
import java.util.List;

import dev.nookworks.experience.Move;
import dev.nookworks.fluid.CopperFittingBlock;
import dev.nookworks.fluid.CopperPipeBlockEntity;
import dev.nookworks.fluid.CopperTankBlockEntity;
import dev.nookworks.fluid.FluidPipeBlockEntity;
import dev.nookworks.fluid.LineContent;
import dev.nookworks.fluid.SightGlassBlockEntity;
import dev.nookworks.fluid.ValveBlock;
import dev.nookworks.machine.SightGlass;
import dev.nookworks.oil.OilFluids;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModDataComponents;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModOil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;

/** The copper line's fittings and tank: the Sight Glass, the Valve, the Copper Tank; and how a pipe's branch shares. */
final class LineTests {
    static void register() {
        NookworksGameTests.test("sight_glass_passes_fluid_on_as_a_pipe", 60, LineTests::sightGlassPassesFluidOn);
        NookworksGameTests.test("sight_glass_shows_what_stands_in_it", 60, LineTests::sightGlassShowsWhatStandsInIt);
        NookworksGameTests.test("valve_shut_stops_the_line_and_open_lets_it_run", 200, LineTests::valveShutStopsTheLine);
        NookworksGameTests.test("valve_turns_with_a_signal", LineTests::valveTurnsWithASignal);
        NookworksGameTests.test("copper_tank_takes_buckets_and_bottles", LineTests::copperTankTakesBucketsAndBottles);
        NookworksGameTests.test("copper_tank_keeps_its_contents_when_broken", LineTests::copperTankKeepsItsContents);
        NookworksGameTests.test("copper_tank_says_which_liquid_it_does_not_hold", LineTests::copperTankSaysWhy);
        NookworksGameTests.test("pipe_branch_shares_what_comes_at_a_beat", 200, helper -> branchShares(helper, 0, 12, 250, 9));
        NookworksGameTests.test("pipe_branch_shares_what_comes_at_a_beat_among_its_arms", 200, helper -> branchShares(helper, 1, 12, 250, 9));
        NookworksGameTests.test("pipe_branch_shares_a_steady_trickle", 200, helper -> branchShares(helper, 0, 1, 20, 90));
        NookworksGameTests.test("pipe_draws_on_two_tanks_alike", 200, LineTests::drawsOnTwoTanksAlike);
    }

    /**
     * A pipe that branches three ways into tanks as far off as each other, {@code arm} pipes between, gives each as much,
     * whether {@code each} mB comes every tick or, as a machine's work does, every so many (a multiple of six: the side
     * it began with turned with the ticks, and one tank had it all; found by Nook Cask & Cup's session, 2026-12-21).
     */
    private static void branchShares(GameTestHelper helper, int arm, int every, int each, int times) {
        BlockPos branch = new BlockPos(3, 2, 3);
        List<BlockPos> positions = new ArrayList<>(List.of(branch, branch.above()));
        List<BlockState> states = new ArrayList<>(List.of(ModBlocks.COPPER_PIPE.get().defaultBlockState(), ModBlocks.COPPER_PIPE.get().defaultBlockState()));
        List<BlockPos> tanks = new ArrayList<>();
        for (Direction way : List.of(Direction.EAST, Direction.WEST, Direction.SOUTH)) {
            for (int along = 1; along <= arm; along++) {
                positions.add(branch.relative(way, along));
                states.add(ModBlocks.COPPER_PIPE.get().defaultBlockState());
            }
            tanks.add(branch.relative(way, arm + 1));
            positions.add(tanks.getLast());
            states.add(ModBlocks.COPPER_TANK.get().defaultBlockState());
        }
        lay(helper, positions, states);
        var feeder = helper.getBlockEntity(branch.above(), CopperPipeBlockEntity.class);
        int[] tick = {-10}; // by then every pipe knows how far a taker is
        helper.onEachTick(() -> {
            int now = tick[0]++;
            if (now >= 0 && now % every == 0 && now < every * times) {
                check(helper, Move.insert(feeder.handlerFor(null), FluidResource.of(Fluids.WATER), each) == each, "the line takes it");
            }
        });
        helper.startSequence().thenExecuteAfter(every * times + 30, () -> {
            List<Integer> got = tanks.stream().map(at -> helper.getBlockEntity(at, CopperTankBlockEntity.class).amount()).toList();
            check(helper, got.stream().allMatch(amount -> amount == each * times / 3), "each tank as much: " + got);
        }).thenSucceed();
    }

    /** A pipe pulling from a tank on either side, into one below, draws on both, not on the one until it is empty. */
    private static void drawsOnTwoTanksAlike(GameTestHelper helper) {
        BlockPos pipe = new BlockPos(3, 3, 3);
        lay(helper, List.of(pipe, pipe.east(), pipe.west(), pipe.below()), List.of(ModBlocks.COPPER_PIPE.get().defaultBlockState(),
                ModBlocks.COPPER_TANK.get().defaultBlockState(), ModBlocks.COPPER_TANK.get().defaultBlockState(), ModBlocks.COPPER_TANK.get().defaultBlockState()));
        List<CopperTankBlockEntity> sources = List.of(helper.getBlockEntity(pipe.east(), CopperTankBlockEntity.class),
                helper.getBlockEntity(pipe.west(), CopperTankBlockEntity.class));
        sources.forEach(tank -> tank.fluidHandler().set(0, FluidResource.of(Fluids.WATER), 12_000));
        var puller = helper.getBlockEntity(pipe, CopperPipeBlockEntity.class);
        for (Direction side : List.of(Direction.EAST, Direction.WEST)) {
            check(helper, puller.cycle(helper.getLevel(), side) == FluidPipeBlockEntity.SideSetting.PULLING, "it pulls from the " + side);
        }
        var into = helper.getBlockEntity(pipe.below(), CopperTankBlockEntity.class);
        helper.succeedWhen(() -> {
            check(helper, into.amount() >= 12_000, "it fills: " + into.amount());
            int apart = Math.abs(sources.getFirst().amount() - sources.getLast().amount());
            check(helper, apart <= CopperPipeBlockEntity.BUFFER, "both drawn alike: " + sources.getFirst().amount() + " and " + sources.getLast().amount());
        });
    }

    private static BlockState fitting(Block block, Direction.Axis axis) {
        return block.defaultBlockState().setValue(CopperFittingBlock.AXIS, axis);
    }

    /** Sets the blocks, then works out each one's joins from its neighbours, as placing them one by one would. */
    private static void lay(GameTestHelper helper, List<BlockPos> positions, List<BlockState> states) {
        for (int i = 0; i < positions.size(); i++) {
            helper.setBlock(positions.get(i), states.get(i));
        }
        for (BlockPos pos : positions) {
            BlockPos at = helper.absolutePos(pos);
            helper.getLevel().setBlock(at, Block.updateFromNeighbourShapes(helper.getLevel().getBlockState(at), helper.getLevel(), at), Block.UPDATE_ALL);
        }
    }

    /** A pipe, a sight glass and a tank in a row: the glass is a length of the line, and the water runs through it. */
    private static void sightGlassPassesFluidOn(GameTestHelper helper) {
        BlockPos pipe = new BlockPos(1, 2, 1);
        BlockPos glass = pipe.east();
        BlockPos tank = glass.east();
        lay(helper, List.of(pipe, glass, tank), List.of(ModBlocks.COPPER_PIPE.get().defaultBlockState(),
                fitting(ModBlocks.SIGHT_GLASS.get(), Direction.Axis.X), ModBlocks.COPPER_TANK.get().defaultBlockState()));
        check(helper, helper.getBlockState(glass).getValue(PipeBlock.WEST)
                && helper.getBlockState(glass).getValue(PipeBlock.EAST), "the glass joins the pipe and the tank");
        check(helper, !helper.getBlockState(glass).getValue(PipeBlock.UP), "and nothing across its axis");
        var upstream = helper.getBlockEntity(pipe, CopperPipeBlockEntity.class);
        int poured = Move.insert(upstream.handlerFor(null), FluidResource.of(Fluids.WATER), 1_000);
        check(helper, poured == 1_000, "a bucket goes into the pipe");
        var sink = helper.getBlockEntity(tank, CopperTankBlockEntity.class);
        helper.succeedWhen(() -> check(helper, sink.amount() == 1_000, "all of it through the glass into the tank: " + sink.amount()));
    }

    /** With nowhere to go, what stands in the glass shows: water, full. Oil after it, and empty once flushed. */
    private static void sightGlassShowsWhatStandsInIt(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 2, 2);
        lay(helper, List.of(pos), List.of(fitting(ModBlocks.SIGHT_GLASS.get(), Direction.Axis.Z)));
        var glass = helper.getBlockEntity(pos, SightGlassBlockEntity.class);
        Move.insert(glass.handlerFor(null), FluidResource.of(Fluids.WATER), 1_000);
        helper.runAfterDelay(12, () -> {
            BlockState shown = helper.getBlockState(pos);
            check(helper, shown.getValue(LineContent.PROPERTY) == LineContent.WATER, "shows water: " + shown.getValue(LineContent.PROPERTY));
            check(helper, shown.getValue(SightGlass.LEVEL) == SightGlass.STEPS, "and full: " + shown.getValue(SightGlass.LEVEL));
            glass.flush(helper.getLevel());
        });
        helper.runAfterDelay(40, () -> {
            check(helper, helper.getBlockState(pos).getValue(LineContent.PROPERTY) == LineContent.EMPTY, "flushed, empty");
            check(helper, helper.getBlockState(pos).getValue(SightGlass.LEVEL) == 0, "and nothing in the glass");
            helper.succeed();
        });
    }

    /** Shut, a valve holds the line back both ways; opened, it runs on through. */
    private static void valveShutStopsTheLine(GameTestHelper helper) {
        BlockPos pipe = new BlockPos(1, 2, 1);
        BlockPos valve = pipe.east();
        BlockPos tank = valve.east();
        lay(helper, List.of(pipe, valve, tank), List.of(ModBlocks.COPPER_PIPE.get().defaultBlockState(),
                fitting(ModBlocks.VALVE.get(), Direction.Axis.X).setValue(ValveBlock.OPEN, false),
                ModBlocks.COPPER_TANK.get().defaultBlockState()));
        var upstream = helper.getBlockEntity(pipe, CopperPipeBlockEntity.class);
        Move.insert(upstream.handlerFor(null), FluidResource.of(Fluids.WATER), 1_000);
        var sink = helper.getBlockEntity(tank, CopperTankBlockEntity.class);
        helper.runAfterDelay(40, () -> {
            check(helper, sink.amount() == 0, "shut, none gets past: " + sink.amount());
            check(helper, upstream.stored() == 1_000, "and the line before it stays full: " + upstream.stored());
            BlockPos at = helper.absolutePos(valve);
            helper.getLevel().setBlock(at, helper.getLevel().getBlockState(at).setValue(ValveBlock.OPEN, true), Block.UPDATE_ALL);
            helper.getLevel().invalidateCapabilities(at);
        });
        helper.runAfterDelay(120, () -> {
            check(helper, sink.amount() == 1_000, "opened, it all runs on: " + sink.amount());
            helper.succeed();
        });
    }

    /** As a trapdoor: a signal coming on opens the valve, going off shuts it. */
    private static void valveTurnsWithASignal(GameTestHelper helper) {
        BlockPos valve = new BlockPos(2, 2, 2);
        lay(helper, List.of(valve), List.of(fitting(ModBlocks.VALVE.get(), Direction.Axis.X).setValue(ValveBlock.OPEN, false)));
        helper.setBlock(valve.above(), Blocks.REDSTONE_BLOCK);
        check(helper, helper.getBlockState(valve).getValue(ValveBlock.OPEN), "the signal opens it");
        helper.setBlock(valve.above(), Blocks.AIR);
        check(helper, !helper.getBlockState(valve).getValue(ValveBlock.OPEN), "and it shuts when the signal goes");
        helper.succeed();
    }

    private static BlockHitResult hit(GameTestHelper helper, BlockPos pos) {
        return new BlockHitResult(Vec3.atCenterOf(helper.absolutePos(pos)), Direction.NORTH, helper.absolutePos(pos), false);
    }

    private static void use(GameTestHelper helper, Player player, BlockPos pos, ItemStack stack) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        helper.getBlockState(pos).useItemOn(stack, helper.getLevel(), player, InteractionHand.MAIN_HAND, hit(helper, pos));
    }

    /**
     * A bucket of water pours in and an empty bucket draws a bucket out; bottles move a quarter bucket each; a bottle
     * of oil will not go in on water. The glass shows what is in and how much.
     */
    private static void copperTankTakesBucketsAndBottles(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, ModBlocks.COPPER_TANK.get());
        var tank = helper.getBlockEntity(pos, CopperTankBlockEntity.class);
        // a mock player without a connection: the refusal below says so on the action bar, which a server player
        // with no connection could not be sent
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        use(helper, player, pos, new ItemStack(Items.WATER_BUCKET));
        check(helper, tank.amount() == 1_000, "a bucket of water in: " + tank.amount());
        check(helper, player.getMainHandItem().is(Items.BUCKET), "leaving the bucket empty");
        use(helper, player, pos, PotionContents.createItemStack(Items.POTION, Potions.WATER));
        check(helper, tank.amount() == 1_250, "a bottle of water in: " + tank.amount());
        use(helper, player, pos, new ItemStack(ModOil.VEGETABLE_OIL_BOTTLE.get()));
        check(helper, tank.amount() == 1_250 && player.getMainHandItem().is(ModOil.VEGETABLE_OIL_BOTTLE.get()), "oil will not go in on water");
        use(helper, player, pos, new ItemStack(Items.GLASS_BOTTLE));
        check(helper, tank.amount() == 1_000, "an empty bottle draws a quarter out");
        use(helper, player, pos, new ItemStack(Items.BUCKET));
        check(helper, tank.amount() == 0 && player.getMainHandItem().is(Items.WATER_BUCKET), "an empty bucket draws the rest");
        tank.fluidHandler().set(0, FluidResource.of(OilFluids.BIODIESEL.get()), CopperTankBlockEntity.CAPACITY / 2);
        check(helper, helper.getBlockState(pos).getValue(LineContent.PROPERTY) == LineContent.BIODIESEL, "the glass shows biodiesel");
        check(helper, helper.getBlockState(pos).getValue(SightGlass.LEVEL) == 3, "half full");
        helper.succeed();
    }

    private static boolean says(java.util.List<net.minecraft.network.chat.Component> said, String key) {
        return !said.isEmpty() && said.getLast().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents words
                && words.getKey().equals(key);
    }

    /**
     * Lava at an empty Copper Tank: it said "something else is in it, or it is full" (the user, 2026-11-14, with a picture
     * of the empty tank). It names the liquid no Copper Tank holds now; oil at a tank of water is still "something
     * else is in it"; an empty bucket at an empty tank, too little. Nothing moves either way.
     */
    private static void copperTankSaysWhy(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, ModBlocks.COPPER_TANK.get());
        var tank = helper.getBlockEntity(pos, CopperTankBlockEntity.class);
        java.util.List<net.minecraft.network.chat.Component> said = new java.util.ArrayList<>();
        var player = MockPlayers.hearing(helper, GameType.SURVIVAL, said);
        use(helper, player, pos, new ItemStack(Items.LAVA_BUCKET));
        check(helper, says(said, "message.nookworks.copper_tank.cannot_hold") && said.getLast().getString().contains(
                net.minecraft.network.chat.Component.translatable("block.minecraft.lava").getString()), "lava, by name: " + said);
        check(helper, tank.amount() == 0 && player.getMainHandItem().is(Items.LAVA_BUCKET), "and the lava stays in its bucket");
        use(helper, player, pos, new ItemStack(Items.BUCKET));
        check(helper, says(said, "message.nookworks.copper_tank.too_little"), "an empty bucket at an empty tank: too little: " + said);
        tank.fluidHandler().set(0, FluidResource.of(Fluids.WATER), 2_000);
        use(helper, player, pos, new ItemStack(ModOil.VEGETABLE_OIL_BUCKET.get()));
        check(helper, says(said, "message.nookworks.copper_tank.will_not_take"), "oil at water: something else is in it: " + said);
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    /** Broken, a tank keeps what is in it on the item, and set down again it holds the same. */
    private static void copperTankKeepsItsContents(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, ModBlocks.COPPER_TANK.get());
        var tank = helper.getBlockEntity(pos, CopperTankBlockEntity.class);
        tank.fluidHandler().set(0, FluidResource.of(OilFluids.SOURCE.get()), 5_500);
        BlockPos at = helper.absolutePos(pos);
        List<ItemStack> drops = Block.getDrops(helper.getBlockState(pos), helper.getLevel(), at, tank, null, new ItemStack(Items.IRON_PICKAXE));
        ItemStack dropped = drops.stream().filter(s -> s.is(ModItems.COPPER_TANK.get())).findFirst().orElse(ItemStack.EMPTY);
        SimpleFluidContent held = dropped.getOrDefault(ModDataComponents.FLUID_CONTENTS.get(), SimpleFluidContent.EMPTY);
        check(helper, held.getAmount() == 5_500 && held.is(OilFluids.SOURCE.get()), "the item holds the oil: " + held.getAmount());
        helper.setBlock(pos, Blocks.AIR);
        helper.setBlock(pos, ModBlocks.COPPER_TANK.get());
        var again = helper.getBlockEntity(pos, CopperTankBlockEntity.class);
        again.applyComponentsFromItemStack(dropped);
        check(helper, again.amount() == 5_500, "set down again, it holds the same: " + again.amount());
        helper.succeed();
    }
}

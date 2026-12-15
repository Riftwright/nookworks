package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import java.util.List;

import dev.nookworks.block.MotorBlock;
import dev.nookworks.drive.DriveWheelBlock;
import dev.nookworks.feature.Fireproofing;
import dev.nookworks.feature.Lubrication;
import dev.nookworks.fluid.CopperFittingBlock;
import dev.nookworks.fluid.ValveBlock;
import dev.nookworks.machine.MachineBlockEntity;
import dev.nookworks.machine.MachineLayout;
import dev.nookworks.mobcapture.SpawnEggBrewerMenu;
import dev.nookworks.oil.OilPressBlockEntity;
import dev.nookworks.poster.PrintingPressMenu;
import dev.nookworks.registry.ModBarter;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModCooking;
import dev.nookworks.registry.ModCrops;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModKitchen;
import dev.nookworks.registry.ModOil;
import dev.nookworks.registry.ModVentilation;
import dev.nookworks.rope.HeldClick;
import dev.nookworks.sorter.SorterMenu;
import dev.nookworks.sorter.SorterTier;
import dev.nookworks.storage.StorageMenu;
import dev.nookworks.ventilation.VentFanBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import dev.nookworks.port.core.ColorBlocks;

/**
 * Right-clicks as the game makes them: through {@code ServerPlayerGameMode.useItemOn}, which asks the item first
 * ({@code onItemUseFirst}), then the block with the item, then the block as if the hand were empty, and only then the
 * item's own use. A test that calls a block's or an item's method straight skips that order - which is how a door
 * came to open instead of taking the oil, and a tank to swallow the pipe being set against it.
 */
final class ClickTests {
    static void register() {
        NookworksGameTests.test("a_wrench_turns_a_machine_instead_of_opening_it", ClickTests::aWrenchTurnsAMachine);
        NookworksGameTests.test("sifter_held_sifting_opens_no_screen", ClickTests::heldSiftingOpensNoScreen);
        NookworksGameTests.test("a_held_press_takes_nothing_back", ClickTests::aHeldPressTakesNothingBack);
        NookworksGameTests.test("a_wheel_goes_on_the_shaft", ClickTests::aWheelGoesOnTheShaft);
        NookworksGameTests.test("idle_clicks_say_what_would", ClickTests::idleClicksSayWhatWould);
        NookworksGameTests.test("the_shaft_comes_round_to_a_wheel", ClickTests::theShaftComesRoundToAWheel);
        NookworksGameTests.test("tools_work_on_doors_trapdoors_and_beds", ClickTests::toolsWorkOnDoorsAndBeds);
        NookworksGameTests.test("things_go_on_blocks_an_empty_hand_reads", ClickTests::thingsGoOnBlocksAnEmptyHandReads);
        NookworksGameTests.test("screens_fit_a_small_window", ClickTests::screensFitASmallWindow);
        NookworksGameTests.test("a_refused_click_sets_nothing_down", ClickTests::aRefusedClickSetsNothingDown);
        NookworksGameTests.test("machines_take_nothing_by_a_click", ClickTests::machinesTakeNothingByAClick);
        NookworksGameTests.test("hand_worked_blocks_take_by_a_click", ClickTests::handWorkedBlocksTakeByAClick);
        NookworksGameTests.test("the_oil_press_says_which_seeds_it_will_not_press", ClickTests::theOilPressSaysWhichSeedsItWillNotPress);
        NookworksGameTests.test("toggles_switch_whatever_is_held", ClickTests::togglesSwitchWhateverIsHeld);
        NookworksGameTests.test("the_wrench_turns_an_empty_valve", ClickTests::theWrenchTurnsAnEmptyValve);
    }

    /** A player in the level, with a connection to send it messages and screens, standing clear of the test. */
    private static ServerPlayer clicker(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper);
        Vec3 aside = helper.absoluteVec(new Vec3(0.5, 8, 0.5));
        player.moveTo(aside.x, aside.y, aside.z);
        return player;
    }

    private static void done(GameTestHelper helper, ServerPlayer player) {
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    /** Right-clicks the middle of {@code face} of {@code pos} holding {@code stack}. */
    private static void click(GameTestHelper helper, ServerPlayer player, ItemStack stack, BlockPos pos, Direction face) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos at = helper.absolutePos(pos);
        Vec3 point = Vec3.atCenterOf(at).relative(face, 0.5);
        player.gameMode.useItemOn(player, helper.getLevel(), stack, InteractionHand.MAIN_HAND, new BlockHitResult(point, face, at, false));
    }

    /**
     * A click a block turns down is spent: a rope held to a rope that cannot reach lower (stone under its end) is not set
     * down against it all the same (r7 multiplayer test: the server went on from the block's FAIL to the held item, and
     * placed it - a warp receiver refused its pairing, then; receivers no longer pair).
     */
    private static void aRefusedClickSetsNothingDown(GameTestHelper helper) {
        BlockPos at = new BlockPos(3, 3, 3);
        helper.setBlock(at.above(), Blocks.STONE);
        helper.setBlock(at.above().east(), Blocks.STONE); // a rope could hang beside it, were it set down there
        helper.setBlock(at, ModBlocks.ROPE.get().defaultBlockState());
        helper.setBlock(at.below(), Blocks.STONE); // nowhere lower for the rope to go: the rope refuses
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 aside = helper.absoluteVec(new Vec3(0.5, 8, 0.5));
        player.moveTo(aside.x, aside.y, aside.z);
        ItemStack ropes = new ItemStack(ModBlocks.ROPE.get().asItem(), 2);
        click(helper, player, ropes, at, Direction.EAST);
        check(helper, helper.getBlockState(at.east()).isAir(), "nothing set down beside the refusing rope: " + helper.getBlockState(at.east()));
        check(helper, player.getMainHandItem().getCount() == 2, "the ropes stay in hand: " + player.getMainHandItem());
        done(helper, player);
    }

    /** A survival player in the level, standing clear of the test: what a click puts in leaves the hand. */
    private static ServerPlayer survivor(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 aside = helper.absoluteVec(new Vec3(0.5, 8, 0.5));
        player.moveTo(aside.x, aside.y, aside.z);
        return player;
    }

    /**
     * Nothing goes into a machine with a screen by a click: coal held to a Generator, raw iron to an Electric Furnace or a
     * Crusher, gold to a Barter Terminal stay in hand, and the click goes on to the empty hand's use, which opens the
     * screen, as at vanilla's furnace (the user, 2026-11-05). The block's own use is asked straight: a machine's screen
     * cannot be sent to a test's player.
     */
    private static void machinesTakeNothingByAClick(GameTestHelper helper) {
        ServerPlayer player = survivor(helper);
        var machines = List.of(ModBlocks.GENERATOR.get(), ModBlocks.ELECTRIC_FURNACE.get(), ModBlocks.CRUSHER.get(),
                ModBarter.BARTER_TERMINAL.get());
        var held = List.of(Items.COAL, Items.RAW_IRON, Items.IRON_ORE, Items.GOLD_INGOT);
        for (int i = 0; i < machines.size(); i++) {
            BlockPos pos = new BlockPos(1 + 2 * (i % 3), 2, 1 + 3 * (i / 3)); // inside the arena (7 by 7): not at x 7, in the gap
            helper.setBlock(pos, machines.get(i));
            ItemStack stack = new ItemStack(held.get(i), 3);
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            BlockPos at = helper.absolutePos(pos);
            ItemInteractionResult result = helper.getBlockState(pos).useItemOn(stack, helper.getLevel(), player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(at).relative(Direction.UP, 0.5), Direction.UP, at, false));
            check(helper, stack.getCount() == 3 && helper.getBlockEntity(pos, MachineBlockEntity.class).isEmpty(),
                    machines.get(i).getName().getString() + ": nothing went in from " + stack);
            check(helper, result == ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION,
                    machines.get(i).getName().getString() + ": the click goes on to its screen, got " + result);
        }
        done(helper, player);
    }

    /**
     * Wheat seeds held to an Oil Press: the click did nothing and said nothing, and the press looked broken (a review,
     * 2026-12-10). It says these seeds do not press; they stay in the hand and the press is as it was. Only for seeds
     * (c:seeds) it has no pressing for: pumpkin seeds still go in, a stick is said nothing, a block is still set against it.
     */
    private static void theOilPressSaysWhichSeedsItWillNotPress(GameTestHelper helper) {
        List<net.minecraft.network.chat.Component> said = new java.util.ArrayList<>();
        ServerPlayer player = MockPlayers.hearing(helper, GameType.SURVIVAL, said);
        Vec3 aside = helper.absoluteVec(new Vec3(0.5, 8, 0.5));
        player.moveTo(aside.x, aside.y, aside.z);
        BlockPos pos = new BlockPos(1, 2, 1);
        helper.setBlock(pos, ModOil.OIL_PRESS.get());
        OilPressBlockEntity press = helper.getBlockEntity(pos, OilPressBlockEntity.class);

        click(helper, player, new ItemStack(Items.STICK, 2), pos, Direction.UP);
        check(helper, said.isEmpty() && player.getMainHandItem().getCount() == 2, "a stick: nothing said, nothing taken: " + said);

        click(helper, player, new ItemStack(Items.WHEAT_SEEDS, 5), pos, Direction.UP);
        check(helper, said.size() == 1 && said.getLast().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents words
                && words.getKey().equals("nookworks.oil_press.seeds_do_not_press"), "wheat seeds: these do not press: " + said);
        check(helper, player.getMainHandItem().is(Items.WHEAT_SEEDS) && player.getMainHandItem().getCount() == 5,
                "and they stay in the hand: " + player.getMainHandItem());
        check(helper, press.getItem(OilPressBlockEntity.INPUT).isEmpty() && press.getItem(OilPressBlockEntity.CAKE).isEmpty()
                && press.stored() == 0, "the press as it was: " + press.getItem(OilPressBlockEntity.INPUT));

        click(helper, player, new ItemStack(Items.PUMPKIN_SEEDS, 3), pos, Direction.UP);
        check(helper, said.size() == 1, "pumpkin seeds: nothing more said: " + said);
        check(helper, player.getMainHandItem().isEmpty() && press.getItem(OilPressBlockEntity.INPUT).is(Items.PUMPKIN_SEEDS)
                && press.getItem(OilPressBlockEntity.INPUT).getCount() == 3, "and they went in: " + press.getItem(OilPressBlockEntity.INPUT));

        click(helper, player, new ItemStack(Blocks.COBBLESTONE), pos, Direction.EAST);
        check(helper, helper.getBlockState(pos.east()).is(Blocks.COBBLESTONE) && said.size() == 1,
                "a block is set against the press as before: " + helper.getBlockState(pos.east()));
        done(helper, player);
    }

    /**
     * What is worked by hand, with no screen, still takes by a click: seeds go into the Oil Press, and gravel is sifted
     * on the Sifter, one at a time (the user, 2026-11-05: kept, as the put-on blocks are).
     */
    private static void handWorkedBlocksTakeByAClick(GameTestHelper helper) {
        ServerPlayer player = survivor(helper);
        BlockPos press = new BlockPos(1, 2, 1);
        helper.setBlock(press, ModOil.OIL_PRESS.get());
        click(helper, player, new ItemStack(ModOil.SUNFLOWER_SEEDS.get(), 4), press, Direction.UP);
        check(helper, player.getMainHandItem().isEmpty(), "the seeds left the hand: " + player.getMainHandItem());
        check(helper, helper.getBlockEntity(press, OilPressBlockEntity.class).getItem(OilPressBlockEntity.INPUT).getCount() == 4,
                "and went into the press");

        BlockPos sifter = new BlockPos(3, 2, 1);
        helper.setBlock(sifter, ModBlocks.SIFTER.get());
        click(helper, player, new ItemStack(Blocks.GRAVEL, 3), sifter, Direction.UP);
        check(helper, player.getMainHandItem().getCount() == 2, "one gravel was sifted by hand: " + player.getMainHandItem());
        check(helper, player.containerMenu == player.inventoryMenu, "and no screen opened");
        done(helper, player);
    }

    /**
     * A Valve, a Ventilation Fan and an Experience Tank's tap turn at a click with anything in hand, as a lever does; a
     * pipe is set against a valve sneaking (the user, 2026-11-05).
     */
    private static void togglesSwitchWhateverIsHeld(GameTestHelper helper) {
        ServerPlayer player = survivor(helper);
        BlockPos valve = new BlockPos(1, 2, 1);
        helper.setBlock(valve, ModBlocks.VALVE.get());
        click(helper, player, new ItemStack(ModBlocks.COPPER_PIPE.get(), 4), valve, Direction.UP);
        check(helper, !helper.getBlockState(valve).getValue(ValveBlock.OPEN), "a click with a pipe in hand shut the valve");
        check(helper, helper.getBlockState(valve.above()).isAir(), "and set no pipe down");
        player.setShiftKeyDown(true);
        click(helper, player, new ItemStack(ModBlocks.COPPER_PIPE.get(), 4), valve, Direction.UP);
        player.setShiftKeyDown(false);
        check(helper, helper.getBlockState(valve.above()).is(ModBlocks.COPPER_PIPE.get()), "sneaking, the pipe goes on it");
        check(helper, !helper.getBlockState(valve).getValue(ValveBlock.OPEN), "and the valve stays shut");

        BlockPos fan = new BlockPos(3, 2, 1);
        helper.setBlock(fan, ModVentilation.VENT_FAN.get());
        click(helper, player, new ItemStack(Blocks.STONE), fan, Direction.UP);
        check(helper, helper.getBlockState(fan).getValue(VentFanBlock.SWITCHED), "a click with stone in hand switched the fan on");
        check(helper, helper.getBlockState(fan.above()).isAir(), "and set no stone down");

        BlockPos xp = new BlockPos(5, 2, 1);
        helper.setBlock(xp, ModBlocks.EXPERIENCE_TANK.get());
        click(helper, player, new ItemStack(ModBlocks.EXPERIENCE_PIPE.get()), xp, Direction.NORTH);
        check(helper, helper.getBlockState(xp).getValue(BlockStateProperties.OPEN), "a click on the tap with a pipe in hand turned it");
        done(helper, player);
    }

    /** The wrench turns a Valve with nothing in it, as anything else, rather than opening or shutting it. */
    private static void theWrenchTurnsAnEmptyValve(GameTestHelper helper) {
        ServerPlayer player = survivor(helper);
        BlockPos valve = new BlockPos(1, 2, 1);
        helper.setBlock(valve, ModBlocks.VALVE.get().defaultBlockState().setValue(CopperFittingBlock.AXIS, Direction.Axis.Z));
        click(helper, player, new ItemStack(ModItems.WRENCH.get()), valve, Direction.UP);
        check(helper, helper.getBlockState(valve).getValue(CopperFittingBlock.AXIS) != Direction.Axis.Z,
                "the valve turned: " + helper.getBlockState(valve));
        check(helper, helper.getBlockState(valve).getValue(ValveBlock.OPEN), "and is still open");
        done(helper, player);
    }

    /**
     * The use key held on a Sifter, gravel in hand: when the last is sifted the clicks of the same press open no screen;
     * let go and pressed again, it opens.
     */
    private static void heldSiftingOpensNoScreen(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, ModBlocks.SIFTER.get());
        ServerPlayer player = survivor(helper);
        click(helper, player, new ItemStack(Items.GRAVEL), pos, Direction.UP);
        check(helper, player.getMainHandItem().isEmpty(), "the gravel was sifted");
        helper.runAfterDelay(4, () -> { // as often as a held button clicks
            click(helper, player, ItemStack.EMPTY, pos, Direction.UP);
            check(helper, player.containerMenu == player.inventoryMenu, "the same press opens nothing");
            helper.runAfterDelay(4, () -> {
                click(helper, player, ItemStack.EMPTY, pos, Direction.UP);
                check(helper, player.containerMenu == player.inventoryMenu, "nor held on");
                // asked straight: a machine's screen cannot be sent to a test's player
                helper.runAfterDelay(12, () -> {
                    check(helper, !HeldClick.emptied(player), "pressed anew, it opens");
                    done(helper, player);
                });
            });
        });
    }

    /**
     * The last of what was in hand put on a plate, a tray or a grill stays there while the button is held: the empty hand
     * of the same press takes nothing back. Pressed anew, it does.
     */
    private static void aHeldPressTakesNothingBack(GameTestHelper helper) {
        ServerPlayer player = survivor(helper);
        var blocks = List.of(ModKitchen.PLATE.get(), ModKitchen.WOODEN_TRAY.get(), ModCooking.GRILL.get());
        var foods = List.of(Items.BREAD, Items.BREAD, Items.BEEF);
        putAndHold(helper, player, blocks, foods, 0);
    }

    private static void putAndHold(GameTestHelper helper, ServerPlayer player, List<? extends net.minecraft.world.level.block.Block> blocks,
            List<net.minecraft.world.item.Item> foods, int i) {
        if (i == blocks.size()) {
            done(helper, player);
            return;
        }
        BlockPos pos = new BlockPos(1 + 2 * i, 2, 2);
        helper.setBlock(pos.below(), Blocks.STONE);
        helper.setBlock(pos, blocks.get(i));
        var food = foods.get(i);
        String where = " (" + blocks.get(i) + ")";
        player.getInventory().clearContent();
        click(helper, player, new ItemStack(food), pos, Direction.UP);
        check(helper, player.getInventory().isEmpty(), "put there" + where);
        helper.runAfterDelay(4, () -> {
            click(helper, player, ItemStack.EMPTY, pos, Direction.UP);
            check(helper, player.getInventory().isEmpty(), "the button held, it stays" + where);
            helper.runAfterDelay(4, () -> {
                click(helper, player, ItemStack.EMPTY, pos, Direction.UP);
                check(helper, player.getInventory().isEmpty(), "held on, it stays" + where);
                helper.runAfterDelay(12, () -> {
                    click(helper, player, ItemStack.EMPTY, pos, Direction.UP);
                    check(helper, player.getInventory().countItem(food) == 1, "pressed anew, it comes back" + where);
                    putAndHold(helper, player, blocks, foods, i + 1);
                });
            });
        });
    }

    /** A Drive Wheel clicked on the end of a Motor's shaft is set on it, without sneaking. */
    private static void aWheelGoesOnTheShaft(GameTestHelper helper) {
        BlockPos motor = new BlockPos(2, 2, 2);
        helper.setBlock(motor, ModOil.MOTOR.get().defaultBlockState().setValue(MotorBlock.FACING, Direction.EAST));
        ServerPlayer player = survivor(helper);
        click(helper, player, new ItemStack(ModOil.DRIVE_WHEEL_ITEM.get()), motor, Direction.EAST);
        BlockState wheel = helper.getBlockState(motor.east());
        check(helper, wheel.is(ModOil.DRIVE_WHEEL.get()) && wheel.getValue(DriveWheelBlock.FACING) == Direction.WEST, "on the shaft: " + wheel);
        check(helper, player.getMainHandItem().isEmpty() && player.containerMenu == player.inventoryMenu, "out of the hand, no screen opened");
        done(helper, player);
    }

    /**
     * A Drive Wheel clicked on the back of a Motor with nothing on its shaft is set there, and the shaft comes round to it;
     * with a wheel on the shaft already, the shaft stays as it is.
     */
    private static void theShaftComesRoundToAWheel(GameTestHelper helper) {
        BlockPos motor = new BlockPos(3, 2, 2);
        helper.setBlock(motor, ModOil.MOTOR.get().defaultBlockState().setValue(MotorBlock.FACING, Direction.EAST));
        ServerPlayer player = survivor(helper);
        click(helper, player, new ItemStack(ModOil.DRIVE_WHEEL_ITEM.get()), motor, Direction.WEST);
        check(helper, helper.getBlockState(motor.west()).is(ModOil.DRIVE_WHEEL.get()), "set on the back: " + helper.getBlockState(motor.west()));
        check(helper, helper.getBlockState(motor).getValue(MotorBlock.FACING) == Direction.WEST, "the shaft came round to it");
        var state = helper.getBlockState(motor);
        MotorBlock.turnTo(helper.getLevel(), helper.absolutePos(motor), Direction.EAST);
        check(helper, helper.getBlockState(motor) == state, "a shaft with a wheel on it stays: " + helper.getBlockState(motor));
        click(helper, player, new ItemStack(ModCrops.RICE_POLISHER_ITEM.get()), motor, Direction.EAST);
        check(helper, helper.getBlockState(motor.east()).is(ModCrops.RICE_POLISHER.get()) && helper.getBlockState(motor) == state,
                "nor does a machine set on its other side turn it away from the wheel: " + helper.getBlockState(motor));

        BlockPos idle = new BlockPos(3, 2, 5);
        BlockState east = ModOil.MOTOR.get().defaultBlockState().setValue(MotorBlock.FACING, Direction.EAST);
        helper.setBlock(idle, east);
        helper.setBlock(idle.west().below(), Blocks.STONE);
        click(helper, player, new ItemStack(ModCrops.RICE_POLISHER_ITEM.get()), idle.west().below(), Direction.UP);
        check(helper, helper.getBlockState(idle.west()).is(ModCrops.RICE_POLISHER.get()) && helper.getBlockState(idle).getValue(MotorBlock.FACING) == Direction.EAST,
                "a machine set down on the ground beside an idle Motor says nothing of it: " + helper.getBlockState(idle));
        helper.setBlock(idle.west(), Blocks.AIR);
        click(helper, player, new ItemStack(ModCrops.RICE_POLISHER_ITEM.get()), idle, Direction.WEST);
        check(helper, helper.getBlockState(idle).getValue(MotorBlock.FACING) == Direction.WEST, "set against it, the shaft comes round: " + helper.getBlockState(idle));
        done(helper, player);
    }

    /**
     * Clicks that do nothing say what would (played from nothing, 2026-12-14): the Wrench on an empty pipe and on a cable, a Thin Rope on a
     * Drive Wheel, a bucket on a pot with less in it. And a written book lying out is called by its title.
     */
    private static void idleClicksSayWhatWould(GameTestHelper helper) {
        List<Component> said = new java.util.ArrayList<>();
        ServerPlayer player = MockPlayers.hearing(helper, GameType.SURVIVAL, said);
        Vec3 aside = helper.absoluteVec(new Vec3(0.5, 8, 0.5));
        player.moveTo(aside.x, aside.y, aside.z);
        BlockPos pipe = new BlockPos(1, 2, 1);
        BlockPos cable = new BlockPos(3, 2, 1);
        BlockPos wheel = new BlockPos(5, 2, 1);
        BlockPos pot = new BlockPos(1, 2, 4);
        BlockPos books = new BlockPos(3, 2, 4);
        helper.setBlock(pipe, ModBlocks.COPPER_PIPE.get());
        helper.setBlock(cable, ModBlocks.ENERGY_CABLE.get());
        helper.setBlock(wheel, ModOil.DRIVE_WHEEL.get());
        helper.setBlock(pot, ModCooking.IRON_POT.get());
        helper.getBlockEntity(pot, dev.nookworks.cooking.IronPotBlockEntity.class).addLiquid(dev.nookworks.cooking.PotRecipe.Liquid.WATER, 600);
        says(helper, player, said, new ItemStack(ModItems.WRENCH.get()), pipe, "message.nookworks.wrench.sneak_for_sides");
        says(helper, player, said, new ItemStack(ModItems.WRENCH.get()), cable, "message.nookworks.wrench.sneak_for_sides");
        says(helper, player, said, new ItemStack(ModItems.THIN_ROPE.get()), wheel, "block.nookworks.drive_wheel.thin_rope");
        says(helper, player, said, new ItemStack(Items.BUCKET), pot, "nookworks.iron_pot.not_a_bucket");
        says(helper, player, said, new ItemStack(Items.WATER_BUCKET), pot, "nookworks.iron_pot.no_room.bottle");

        // a loaded hand machine: the handle takes an empty hand. An empty one, and a block that will be set against it, say nothing
        BlockPos quern = new BlockPos(5, 2, 4);
        helper.setBlock(quern, dev.nookworks.registry.ModKitchen.HAND_QUERN.get());
        said.clear();
        click(helper, player, new ItemStack(Items.STICK), quern, Direction.UP);
        check(helper, said.isEmpty(), "an empty quern has no handle to speak of: " + said);
        helper.getBlockEntity(quern, dev.nookworks.machine.MachineBlockEntity.class).setItem(0, new ItemStack(Items.WHEAT, 3));
        says(helper, player, said, new ItemStack(Items.STICK), quern, "nookworks.crank.empty_hand");
        says(helper, player, said, new ItemStack(Items.BAMBOO), quern, "nookworks.crank.empty_hand");
        said.clear();
        click(helper, player, new ItemStack(Blocks.STONE), quern, Direction.UP);
        check(helper, said.isEmpty(), "a stone is set against it, without a word: " + said);

        helper.setBlock(books.below(), Blocks.STONE);
        helper.setBlock(books, ModBlocks.PLACED_BOOKS.get());
        var pile = helper.getBlockEntity(books, dev.nookworks.decor.PlacedBooksBlockEntity.class);
        ItemStack named = new ItemStack(Items.BOOK);
        named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Someone's Diary"));
        pile.add(new ItemStack(Items.BOOK), 0.0F, false, helper.getLevel().getRandom());
        pile.add(named, 0.0F, false, helper.getLevel().getRandom());
        List<Component> lines = new java.util.ArrayList<>();
        pile.jade(lines::add);
        check(helper, lines.size() == 1 && lines.getFirst().getString().equals("Someone's Diary"), "the named book by its name, the plain one not at all: " + lines);
        done(helper, player);
    }

    private static void says(GameTestHelper helper, ServerPlayer player, List<Component> said, ItemStack held, BlockPos at, String key) {
        said.clear();
        click(helper, player, held, at, Direction.UP);
        check(helper, said.stream().anyMatch(c -> c.getContents() instanceof TranslatableContents words && words.getKey().equals(key)), key + " is said: " + said);
    }

    /** The wrench turns a machine that has a screen, and the screen does not open. */
    private static void aWrenchTurnsAMachine(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, ModBlocks.GENERATOR.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        ServerPlayer player = clicker(helper);
        click(helper, player, new ItemStack(ModItems.WRENCH.get()), pos, Direction.UP);
        check(helper, helper.getBlockState(pos).getValue(BlockStateProperties.HORIZONTAL_FACING) != Direction.NORTH,
                "the generator turned: it faces " + helper.getBlockState(pos).getValue(BlockStateProperties.HORIZONTAL_FACING));
        check(helper, player.containerMenu == player.inventoryMenu, "and its screen did not open");
        done(helper, player);
    }

    /** The oil can oils a door, the coating coats a fence gate, soap washes a bed - none of them opened or slept in. */
    private static void toolsWorkOnDoorsAndBeds(GameTestHelper helper) {
        var level = helper.getLevel();
        ServerPlayer player = clicker(helper);

        BlockPos door = new BlockPos(1, 2, 1);
        helper.setBlock(door.below(), Blocks.STONE);
        helper.setBlock(door, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        helper.setBlock(door.above(), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        click(helper, player, new ItemStack(ModOil.OIL_CAN.get()), door, Direction.NORTH);
        check(helper, Lubrication.isLubricated(level, helper.absolutePos(door)), "the door took the oil");
        check(helper, !helper.getBlockState(door).getValue(DoorBlock.OPEN), "and did not open instead");

        BlockPos motor = new BlockPos(1, 2, 3); // a Motor too: its hum goes (MotorBlock#animateTick), no screen opened
        helper.setBlock(motor, ModOil.MOTOR.get());
        click(helper, player, new ItemStack(ModOil.OIL_CAN.get()), motor, Direction.NORTH);
        check(helper, Lubrication.isLubricated(level, helper.absolutePos(motor)), "the motor took the oil");
        check(helper, player.containerMenu == player.inventoryMenu, "and its screen did not open instead");

        BlockPos gate = new BlockPos(3, 2, 1); // a wooden trapdoor or door does not burn in vanilla; a fence gate does
        helper.setBlock(gate, Blocks.OAK_FENCE_GATE);
        click(helper, player, new ItemStack(ModItems.FIREPROOF_COATING.get()), gate, Direction.NORTH);
        check(helper, Fireproofing.isCoated(level, helper.absolutePos(gate)), "the fence gate took the coating");
        check(helper, !helper.getBlockState(gate).getValue(FenceGateBlock.OPEN), "and did not open instead");

        BlockPos foot = new BlockPos(5, 2, 1);
        helper.setBlock(foot, ColorBlocks.BED.pick(DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.FOOT));
        helper.setBlock(foot.south(), ColorBlocks.BED.pick(DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.HEAD));
        click(helper, player, new ItemStack(ModOil.SOAP.get()), foot, Direction.UP);
        check(helper, helper.getBlockState(foot).is(ColorBlocks.BED.pick(DyeColor.WHITE)) && helper.getBlockState(foot.south()).is(ColorBlocks.BED.pick(DyeColor.WHITE)),
                "soap washed the bed white, both halves: " + helper.getBlockState(foot) + ", " + helper.getBlockState(foot.south()));
        check(helper, !player.isSleeping(), "rather than going to bed");
        done(helper, player);
    }

    /**
     * Blocks whose empty-hand click only reads them out or takes something out leave any other click to the item: a
     * lantern goes on a grill standing as a table, and a pipe on an experience tank (whose tap stays shut), a copper
     * tank, a water pump and a mercury tank.
     */
    private static void thingsGoOnBlocksAnEmptyHandReads(GameTestHelper helper) {
        ServerPlayer player = clicker(helper);
        BlockPos grill = new BlockPos(1, 2, 1);
        helper.setBlock(grill, ModCooking.GRILL.get());
        click(helper, player, new ItemStack(Blocks.LANTERN), grill, Direction.UP);
        check(helper, helper.getBlockState(grill.above()).is(Blocks.LANTERN), "a lantern stands on the grill: " + helper.getBlockState(grill.above()));

        BlockPos xp = new BlockPos(3, 2, 1);
        helper.setBlock(xp, ModBlocks.EXPERIENCE_TANK.get());
        click(helper, player, new ItemStack(ModBlocks.EXPERIENCE_PIPE.get()), xp, Direction.UP);
        check(helper, helper.getBlockState(xp.above()).is(ModBlocks.EXPERIENCE_PIPE.get()), "a pipe goes on the experience tank");
        check(helper, !helper.getBlockState(xp).getValue(BlockStateProperties.OPEN), "and its tap stays shut");
        click(helper, player, ItemStack.EMPTY, xp, Direction.NORTH);
        check(helper, helper.getBlockState(xp).getValue(BlockStateProperties.OPEN), "an empty hand still turns the tap");

        for (var tank : List.of(new BlockPos(5, 2, 1), new BlockPos(1, 2, 4), new BlockPos(3, 2, 4))) {
            var block = tank.getX() == 5 ? ModBlocks.COPPER_TANK.get() : tank.getX() == 1 ? ModBlocks.WATER_PUMP.get() : ModBlocks.MERCURY_TANK.get();
            var pipe = block == ModBlocks.MERCURY_TANK.get() ? ModBlocks.MERCURY_PIPE.get() : ModBlocks.COPPER_PIPE.get();
            helper.setBlock(tank, block);
            click(helper, player, new ItemStack(pipe), tank, Direction.UP);
            check(helper, helper.getBlockState(tank.above()).is(pipe), "a pipe goes on the " + block.getName().getString());
        }
        done(helper, player);
    }

    /**
     * Every screen fits the 240 px a small window gives the GUI (854x480 at scale 2, 1280x720 at scale 3): taller, its
     * title goes off the top of the window. The biggest is the Storage Barrel's, six rows and the inventory.
     */
    private static void screensFitASmallWindow(GameTestHelper helper) {
        int small = 240;
        check(helper, PrintingPressMenu.INVENTORY_Y + 82 <= small, "the Printing Press is "
                + (PrintingPressMenu.INVENTORY_Y + 82) + " px tall");
        check(helper, MachineLayout.HEIGHT <= small, "a machine screen is " + MachineLayout.HEIGHT);
        int storage = StorageMenu.GRID_Y + StorageMenu.MAX_VISIBLE_ROWS * 18 + 26 + 84;
        check(helper, storage <= small, "a Storage Barrel's screen is " + storage);
        int sorter = SorterMenu.playerY(SorterTier.PRECISION) + 82;
        check(helper, sorter <= small, "the Precision Sorter's is " + sorter);
        check(helper, SpawnEggBrewerMenu.INVENTORY_Y + 82 <= small, "the Spawn Egg Brewer's is too tall");
        helper.succeed();
    }

    private ClickTests() {}
}

package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.List;

import dev.nookworks.cooking.HandMachineBlock;
import dev.nookworks.cooking.HandMachineBlockEntity;
import dev.nookworks.crop.RicePolisherBlock;
import dev.nookworks.crop.RicePolisherBlockEntity;
import dev.nookworks.oil.OilPressBlockEntity;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModCooking;
import dev.nookworks.registry.ModCrops;
import dev.nookworks.registry.ModKitchen;
import dev.nookworks.registry.ModOil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The machines worked by a handle send on what they make much as a dropper does (the user, 2026-10-31: 「ドロッパー
 * みたいに、よこにアイテムポイする方式に」): into a container under them, as before, else one in front, else out of the
 * front onto the ground just there - so an Oil Press with a pipe under it for its oil still has its cakes gathered. A
 * carpet in front is no wall; a slab is, and then what it makes waits inside.
 */
final class HandOutTests {
    private HandOutTests() {}

    static void register() {
        test("a_hand_worked_machine_throws_what_it_makes_out_of_its_front", HandOutTests::thrown);
        test("an_oil_press_over_a_pipe_throws_its_cakes_out_and_runs_its_oil_down", HandOutTests::pressOverPipe);
        test("what_is_picked_up_while_turning_a_handle_goes_past_that_hand", HandOutTests::pickedUpAtTheHandle);
    }

    private static void thrown(GameTestHelper helper) {
        var level = helper.getLevel();
        // a Noodle Maker with nothing round it: its noodles fly out in front (north, as it faces here)
        BlockPos makerAt = new BlockPos(2, 2, 2);
        helper.setBlock(makerAt, ModKitchen.NOODLE_MAKER.get());
        var maker = helper.getBlockEntity(makerAt, HandMachineBlockEntity.class);
        maker.setItem(HandMachineBlockEntity.INPUT, new ItemStack(ModKitchen.UDON_DOUGH.get()));
        for (int i = 0; i < 4; i++) {
            maker.turn(level);
        }
        check(helper, maker.getItem(HandMachineBlockEntity.OUTPUT).isEmpty(), "the noodles do not stay in it");
        List<ItemEntity> noodles = lying(helper, ModKitchen.RAW_UDON.get());
        check(helper, noodles.size() == 1 && noodles.get(0).getItem().getCount() == 2
                && noodles.get(0).getZ() < helper.absolutePos(makerAt).getZ(), "they come out of its front: " + noodles);

        // a Rice Polisher facing east, a carpet in front of its chute: the rice comes out over the carpet
        BlockPos polisherAt = new BlockPos(2, 2, 6);
        helper.setBlock(polisherAt.east(), Blocks.MOSS_CARPET);
        helper.setBlock(polisherAt, ModCrops.RICE_POLISHER.get().defaultBlockState().setValue(RicePolisherBlock.FACING, Direction.EAST));
        var polisher = helper.getBlockEntity(polisherAt, RicePolisherBlockEntity.class);
        polisher.setItem(RicePolisherBlockEntity.INPUT, new ItemStack(ModCrops.BROWN_RICE.get(), 4));
        for (int i = 0; i < RicePolisherBlockEntity.TURNS; i++) {
            polisher.turn(level);
        }
        List<ItemEntity> rice = lying(helper, ModCrops.WHITE_RICE.get());
        check(helper, rice.size() == 1 && rice.get(0).getX() > helper.absolutePos(polisherAt).getX() + 1,
                "a carpet in front is no wall: the rice comes out to the east: " + rice);

        // a Hand Quern with a slab in front of its spout: the flour waits inside, nothing on the floor
        BlockPos quernAt = new BlockPos(6, 2, 2);
        helper.setBlock(quernAt.north(), Blocks.STONE_SLAB);
        helper.setBlock(quernAt, ModKitchen.HAND_QUERN.get().defaultBlockState().setValue(HandMachineBlock.FACING, Direction.NORTH));
        var quern = helper.getBlockEntity(quernAt, HandMachineBlockEntity.class);
        quern.setItem(HandMachineBlockEntity.INPUT, new ItemStack(Items.WHEAT, 2));
        for (int i = 0; i < 3; i++) {
            quern.turn(level);
        }
        check(helper, quern.getItem(HandMachineBlockEntity.OUTPUT).is(ModCooking.FLOUR.get()) && lying(helper, ModCooking.FLOUR.get()).isEmpty(),
                "a slab in front keeps the flour in");
        // the slab taken away, it goes out at the next hand-out
        helper.setBlock(quernAt.north(), Blocks.AIR);
        helper.runAfterDelay(10, () -> {
            check(helper, quern.getItem(HandMachineBlockEntity.OUTPUT).isEmpty() && lying(helper, ModCooking.FLOUR.get()).size() == 1,
                    "with the slab gone, the flour comes out by itself");
            helper.succeed();
        });
    }

    private static void pressOverPipe(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pressAt = new BlockPos(2, 3, 2);
        BlockPos pipeAt = pressAt.below();
        helper.setBlock(pipeAt, ModBlocks.COPPER_PIPE.get());
        helper.setBlock(pipeAt.below(), ModBlocks.COPPER_TANK.get());
        helper.setBlock(pressAt, ModOil.OIL_PRESS.get());
        // a press beside it with a hopper under it, as in worlds played before: its cakes go into the hopper
        BlockPos oldAt = new BlockPos(6, 3, 2);
        helper.setBlock(oldAt.below(), Blocks.HOPPER);
        helper.setBlock(oldAt, ModOil.OIL_PRESS.get());
        helper.runAfterDelay(2, () -> { // the press and the tank are in by now: the pipe joins them
            BlockPos at = helper.absolutePos(pipeAt);
            level.setBlock(at, Block.updateFromNeighbourShapes(level.getBlockState(at), level, at), 3);
            var press = helper.getBlockEntity(pressAt, OilPressBlockEntity.class);
            var old = helper.getBlockEntity(oldAt, OilPressBlockEntity.class);
            var hopper = (HopperBlockEntity) level.getBlockEntity(helper.absolutePos(oldAt.below()));
            for (OilPressBlockEntity each : new OilPressBlockEntity[] {press, old}) {
                each.setItem(OilPressBlockEntity.INPUT, new ItemStack(ModOil.SUNFLOWER_SEEDS.get(), 64));
            }
            // a cake one seed in four: sixty-four seeds without one would be one press in some ten million
            while (lying(helper, ModOil.OIL_CAKE.get()).isEmpty() && !press.getItem(OilPressBlockEntity.INPUT).isEmpty()) {
                press.turn(level);
            }
            while (hopper.countItem(ModOil.OIL_CAKE.get()) == 0 && !old.getItem(OilPressBlockEntity.INPUT).isEmpty()) {
                old.turn(level);
            }
            List<ItemEntity> cakes = lying(helper, ModOil.OIL_CAKE.get());
            check(helper, cakes.size() == 1 && cakes.get(0).getZ() < helper.absolutePos(pressAt).getZ() && press.getItem(OilPressBlockEntity.CAKE).isEmpty(),
                    "with a pipe under it, its cake comes out of its front: " + cakes);
            check(helper, hopper.countItem(ModOil.OIL_CAKE.get()) == 1 && old.getItem(OilPressBlockEntity.CAKE).isEmpty(),
                    "with a hopper under it, the cake goes into the hopper, as before");
            int pressed = press.stored();
            helper.runAfterDelay(40, () -> {
                check(helper, press.stored() < pressed, "and the oil runs down into the pipe: " + pressed + " -> " + press.stored());
                helper.succeed();
            });
        });
    }

    /**
     * A player standing where the flour falls grinds on: what is picked up goes past the hand at the handle, into another slot
     * (it landed in that hand, and the quern stopped with "Turn the handle with an empty hand": Nook Cask & Cup's session,
     * 2026-12-25). In a hand that holds some already, in a hand with no other slot free, and away from the handle, it goes where
     * the game puts it.
     */
    private static void pickedUpAtTheHandle(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 aside = helper.absoluteVec(new Vec3(0.5, 8, 0.5));
        player.snapTo(aside.x, aside.y, aside.z);
        Inventory inventory = player.getInventory();
        inventory.setSelectedSlot(0);

        BlockPos quernAt = new BlockPos(2, 2, 3);
        helper.setBlock(quernAt, ModKitchen.HAND_QUERN.get().defaultBlockState().setValue(HandMachineBlock.FACING, Direction.NORTH));
        var quern = helper.getBlockEntity(quernAt, HandMachineBlockEntity.class);
        quern.setItem(HandMachineBlockEntity.INPUT, new ItemStack(Items.WHEAT, 3));
        turnAndPickUp(helper, player, quernAt, 9);
        check(helper, quern.getItem(HandMachineBlockEntity.INPUT).isEmpty(), "all the wheat is ground in one go: " + quern.getItem(HandMachineBlockEntity.INPUT));
        check(helper, player.getMainHandItem().isEmpty() && inventory.getItem(1).is(ModCooking.FLOUR.get()) && inventory.getItem(1).getCount() == 3,
                "the flour is in the next slot, the hand empty: " + player.getMainHandItem() + ", " + inventory.getItem(1));

        // two things made, the bran and the rice: neither in the hand
        inventory.clearContent();
        BlockPos polisherAt = new BlockPos(5, 2, 3);
        helper.setBlock(polisherAt, ModCrops.RICE_POLISHER.get().defaultBlockState().setValue(RicePolisherBlock.FACING, Direction.NORTH));
        var polisher = helper.getBlockEntity(polisherAt, RicePolisherBlockEntity.class);
        polisher.setItem(RicePolisherBlockEntity.INPUT, new ItemStack(ModCrops.BROWN_RICE.get(), RicePolisherBlockEntity.GRAINS_PER_BRAN));
        turnAndPickUp(helper, player, polisherAt, RicePolisherBlockEntity.TURNS * RicePolisherBlockEntity.GRAINS_PER_BRAN);
        check(helper, polisher.getItem(RicePolisherBlockEntity.INPUT).isEmpty() && player.getMainHandItem().isEmpty()
                && inventory.countItem(ModCrops.WHITE_RICE.get()) == RicePolisherBlockEntity.GRAINS_PER_BRAN && inventory.countItem(ModCrops.RICE_BRAN.get()) == 1,
                "so the rice and its bran: " + player.getMainHandItem() + ", " + polisher.getItem(RicePolisherBlockEntity.INPUT));

        // just after a turn still, but with flour taken in hand: what is picked up joins it there
        ItemStack flour = new ItemStack(ModCooking.FLOUR.get());
        inventory.clearContent();
        inventory.setItem(0, flour.copyWithCount(3));
        give(helper, player, flour);
        check(helper, player.getMainHandItem().getCount() == 4, "flour in hand is added to: " + player.getMainHandItem());
        // no other slot free: the hand's is where it goes, and it is not lost
        for (int slot = 1; slot < Inventory.INVENTORY_SIZE; slot++) {
            inventory.setItem(slot, new ItemStack(Items.DIRT, 64));
        }
        inventory.setItem(0, ItemStack.EMPTY);
        give(helper, player, flour);
        check(helper, player.getMainHandItem().is(ModCooking.FLOUR.get()), "with no other slot free it is in the hand: " + player.getMainHandItem());

        inventory.clearContent();
        helper.runAfterDelay(30, () -> {
            give(helper, player, flour);
            check(helper, player.getMainHandItem().is(ModCooking.FLOUR.get()), "away from the handle a while, it goes into the empty hand as ever: " + inventory.getItem(1));
            helper.succeed();
        });
    }

    /** Clicks the machine's handle with whatever is in hand, picking up all that falls out after each click. */
    private static void turnAndPickUp(GameTestHelper helper, ServerPlayer player, BlockPos machine, int clicks) {
        BlockPos at = helper.absolutePos(machine);
        for (int i = 0; i < clicks; i++) {
            player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(at).relative(Direction.UP, 0.5), Direction.UP, at, false));
            helper.getEntities(EntityTypes.ITEM).forEach(lying -> lying.playerTouch(player));
        }
    }

    /** {@code stack} lying at the player's feet, picked up. */
    private static void give(GameTestHelper helper, ServerPlayer player, ItemStack stack) {
        ItemEntity lying = new ItemEntity(helper.getLevel(), player.getX(), player.getY(), player.getZ(), stack.copy());
        helper.getLevel().addFreshEntity(lying);
        lying.playerTouch(player);
        check(helper, lying.getItem().isEmpty() || lying.isRemoved(), "picked up: " + lying.getItem());
    }

    /** The items of {@code item} lying in the test's area. */
    private static List<ItemEntity> lying(GameTestHelper helper, Item item) {
        return helper.getEntities(EntityTypes.ITEM).stream().filter(entity -> entity.getItem().is(item)).toList();
    }
}

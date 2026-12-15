package dev.nookworks.gametest;

import static dev.nookworks.gametest.MachineTests.placeByHand;
import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.List;
import java.util.Optional;

import dev.nookworks.carry.CarriedBlock;
import dev.nookworks.carry.Carrying;
import dev.nookworks.feature.WrenchRecovery;
import dev.nookworks.item.WrenchItem;
import dev.nookworks.item.WrenchMode;
import dev.nookworks.block.MachineBellBlock;
import dev.nookworks.machine.MachineAlerts;
import dev.nookworks.machine.MachineStatus;
import dev.nookworks.recycling.RecyclerBlock;
import dev.nookworks.recycling.RecyclerBlockEntity;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModDataComponents;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModRecycling;
import dev.nookworks.rope.TiedLoadEntity;
import dev.nookworks.rope.TiedLoads;
import net.minecraft.core.BlockPos;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/**
 * The machines' bug hunt of 2026-12-10 (AI_review/reset_2026-12-10/BUG2.md, part B1): the Recycler's two blocks under
 * what takes a block up whole - the Wrench's Recover mode, and a carry (a rope tied round it) - and under what listens
 * at a machine, the Machine Bell.
 */
final class B1BugTests {
    private B1BugTests() {}

    /** Passed over when a pack switches recycling off. */
    static final String[] NEED_RECYCLING = {"b1_wrench_recovers_a_recycler_by_its_intake", "b1_recycler_is_carried_whole_by_its_body",
            "b1_recycler_is_carried_whole_by_its_intake", "b1_recycler_tied_with_rope_stands_whole_again",
            "b1_machine_bell_by_a_recycler_intake_hears_it_stop"};

    static void register() {
        test("b1_wrench_recovers_a_recycler_by_its_intake", B1BugTests::wrenchRecoversByIntake);
        test("b1_recycler_is_carried_whole_by_its_body", B1BugTests::carriedWholeByBody);
        test("b1_recycler_is_carried_whole_by_its_intake", B1BugTests::carriedWholeByIntake);
        test("b1_recycler_tied_with_rope_stands_whole_again", 100, B1BugTests::tiedWithRope);
        test("b1_machine_bell_by_a_recycler_intake_hears_it_stop", 100, B1BugTests::bellByIntake);
    }

    private static BlockPos recycler(GameTestHelper helper, BlockPos pos) {
        placeByHand(helper, new ItemStack(ModRecycling.RECYCLER_ITEM.get()), pos);
        check(helper, half(helper, pos) == DoubleBlockHalf.LOWER && half(helper, pos.above()) == DoubleBlockHalf.UPPER,
                "a Recycler set down: " + helper.getBlockState(pos) + " under " + helper.getBlockState(pos.above()));
        RecyclerBlockEntity body = helper.getBlockEntity(pos, RecyclerBlockEntity.class);
        body.energy().set(5000);
        body.setItem(RecyclerBlockEntity.INPUT, new ItemStack(Items.IRON_BARS, 3));
        return pos;
    }

    private static @org.jspecify.annotations.Nullable DoubleBlockHalf half(GameTestHelper helper, BlockPos pos) {
        BlockState state = helper.getBlockState(pos);
        return state.is(ModRecycling.RECYCLER.get()) ? state.getValue(RecyclerBlock.HALF) : null;
    }

    private static int count(ServerPlayer player, Item item) {
        int n = 0;
        for (ItemStack stack : dev.nookworks.port.core.ContainerItems.of(player.getInventory())) {
            if (stack.is(item)) {
                n += stack.getCount();
            }
        }
        return n;
    }

    private static List<ItemEntity> dropped(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(3));
    }

    /**
     * The Wrench's Recover mode used on a Recycler's intake - the half at eye level - takes the Recycler up as it does used
     * on its body: the machine in the inventory with its power, and what was in it. (The intake's loot is nothing and the
     * body went as broken by a hand without a pickaxe, the Wrench in it: the Recycler was gone for good.)
     */
    private static void wrenchRecoversByIntake(GameTestHelper helper) {
        BlockPos body = recycler(helper, new BlockPos(2, 1, 2));
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 aside = helper.absoluteVec(new Vec3(0.5, 8, 0.5));
        player.moveTo(aside.x, aside.y, aside.z);
        ItemStack wrench = new ItemStack(ModItems.WRENCH.get());
        WrenchItem.setMode(wrench, WrenchMode.RECOVER);
        player.getInventory().selected = 0;
        player.setItemInHand(InteractionHand.MAIN_HAND, wrench);
        WrenchRecovery.recover(helper.getLevel(), helper.absolutePos(body.above()), player, InteractionHand.MAIN_HAND);
        check(helper, helper.getBlockState(body).isAir() && helper.getBlockState(body.above()).isAir(), "both halves taken up");
        check(helper, count(player, ModRecycling.RECYCLER_ITEM.get()) == 1,
                "the Recycler in the inventory: " + count(player, ModRecycling.RECYCLER_ITEM.get()));
        for (ItemStack stack : dev.nookworks.port.core.ContainerItems.of(player.getInventory())) {
            if (stack.is(ModRecycling.RECYCLER_ITEM.get())) {
                check(helper, Integer.valueOf(5000).equals(stack.get(ModDataComponents.HELD_ENERGY.get())),
                        "with its power: " + stack.get(ModDataComponents.HELD_ENERGY.get()));
            }
        }
        check(helper, count(player, Items.IRON_BARS) == 3, "and what was in it: " + count(player, Items.IRON_BARS));
        check(helper, dropped(helper).isEmpty(), "nothing left lying: " + dropped(helper));
        // and by its body, as before
        BlockPos other = recycler(helper, new BlockPos(5, 1, 2));
        WrenchRecovery.recover(helper.getLevel(), helper.absolutePos(other), player, InteractionHand.MAIN_HAND);
        check(helper, helper.getBlockState(other).isAir() && helper.getBlockState(other.above()).isAir()
                && count(player, ModRecycling.RECYCLER_ITEM.get()) == 2 && count(player, Items.IRON_BARS) == 6 && dropped(helper).isEmpty(),
                "by its body the same: " + count(player, ModRecycling.RECYCLER_ITEM.get()) + " Recyclers, " + dropped(helper));
        helper.succeed();
    }

    /** A Recycler taken up by its body goes with its intake, and is set down again whole, with what it held. */
    private static void carriedWholeByBody(GameTestHelper helper) {
        BlockPos body = recycler(helper, new BlockPos(2, 1, 2));
        carriedWhole(helper, body, body, new BlockPos(5, 1, 2));
    }

    /** And by its intake: the body goes with it, not broken off under it. */
    private static void carriedWholeByIntake(GameTestHelper helper) {
        BlockPos body = recycler(helper, new BlockPos(2, 1, 2));
        carriedWhole(helper, body, body.above(), new BlockPos(5, 2, 2));
    }

    /**
     * A Machine Bell beside a Recycler's intake hears the Recycler stop, as one beside its body does: the intake is the
     * machine too. (It watched the intake's own block, which is no machine, and never rang.) A lone intake set over
     * another machine is not that machine.
     */
    private static void bellByIntake(GameTestHelper helper) {
        BlockPos body = recycler(helper, new BlockPos(2, 1, 2));
        helper.getBlockEntity(body, RecyclerBlockEntity.class).energy().set(0); // something to shred, and no power for it
        BlockPos lone = new BlockPos(5, 2, 2);
        helper.setBlock(lone.below(), ModBlocks.CRUSHER.get());
        helper.setBlock(lone, ModRecycling.RECYCLER.get().defaultBlockState().setValue(RecyclerBlock.HALF, DoubleBlockHalf.UPPER));
        helper.runAfterDelay(5, () -> {
            RecyclerBlockEntity machine = helper.getBlockEntity(body, RecyclerBlockEntity.class);
            check(helper, machine.guiStatus() == MachineStatus.NO_POWER, "the Recycler stands for want of power: " + machine.guiStatus());
            check(helper, MachineBellBlock.machineStopped(helper.getLevel(), helper.absolutePos(body.east())), "heard beside its body");
            check(helper, MachineBellBlock.machineStopped(helper.getLevel(), helper.absolutePos(body.above().east())),
                    "and beside its intake");
            check(helper, MachineAlerts.isMachine(helper.getLevel().getBlockEntity(helper.absolutePos(body.above()))),
                    "the intake is the machine: a bell gives it no signal");
            check(helper, !MachineAlerts.isMachine(helper.getLevel().getBlockEntity(helper.absolutePos(lone))),
                    "a lone intake is no machine, nor the Crusher under it");
            helper.succeed();
        });
    }

    /**
     * Two Recyclers tied up with rope, one by its body and one by its intake, stand as loads where they stood, and untied
     * a moment later are Recyclers again, whole, where they were.
     */
    private static void tiedWithRope(GameTestHelper helper) {
        BlockPos a = recycler(helper, new BlockPos(1, 1, 2));
        BlockPos b = recycler(helper, new BlockPos(5, 1, 2));
        TiedLoadEntity byBody = TiedLoads.tie(helper.getLevel(), helper.absolutePos(a), null);
        TiedLoadEntity byIntake = TiedLoads.tie(helper.getLevel(), helper.absolutePos(b.above()), null);
        check(helper, byBody != null && byIntake != null, "both tied up: " + byBody + ", " + byIntake);
        check(helper, helper.getBlockState(a).isAir() && helper.getBlockState(a.above()).isAir()
                && helper.getBlockState(b).isAir() && helper.getBlockState(b.above()).isAir(), "each load in place of its two blocks");
        helper.runAfterDelay(20, () -> {
            check(helper, byBody.isAlive() && byIntake.isAlive(), "the loads stand");
            check(helper, TiedLoads.untie(byBody, null).placed() && TiedLoads.untie(byIntake, null).placed(), "untied");
            for (BlockPos body : List.of(a, b)) {
                check(helper, half(helper, body) == DoubleBlockHalf.LOWER && half(helper, body.above()) == DoubleBlockHalf.UPPER,
                        "a Recycler again where it stood: " + helper.getBlockState(body) + " under " + helper.getBlockState(body.above()));
                RecyclerBlockEntity machine = helper.getBlockEntity(body, RecyclerBlockEntity.class);
                check(helper, machine.energyStored() == 5000 && machine.getItem(RecyclerBlockEntity.INPUT).getCount() == 3,
                        "with its power and what it held: " + machine.energyStored() + " FE, " + machine.getItem(RecyclerBlockEntity.INPUT));
            }
            check(helper, dropped(helper).isEmpty(), "nothing dropped: " + dropped(helper));
            helper.succeed();
        });
    }

    /** The Recycler whose body is at {@code body} taken up at {@code taken} and put with that block at {@code put}. */
    private static void carriedWhole(GameTestHelper helper, BlockPos body, BlockPos taken, BlockPos put) {
        Optional<CarriedBlock> carried = Carrying.take(helper.getLevel(), helper.absolutePos(taken), null);
        check(helper, carried.isPresent(), "taken up: " + Carrying.check(helper.getLevel(), helper.absolutePos(taken), null));
        check(helper, carried.get().parts().size() == 2, "both halves carried: " + carried.get().parts().size());
        check(helper, helper.getBlockState(body).isAir() && helper.getBlockState(body.above()).isAir(), "both halves gone from where it stood");
        check(helper, dropped(helper).isEmpty(), "nothing dropped or spilled: " + dropped(helper));
        check(helper, Carrying.put(helper.getLevel(), helper.absolutePos(put), Rotation.NONE, carried.get(), null).placed(), "set down");
        BlockPos now = put.offset(body.subtract(taken));
        check(helper, half(helper, now) == DoubleBlockHalf.LOWER && half(helper, now.above()) == DoubleBlockHalf.UPPER,
                "whole where it was set down: " + helper.getBlockState(now) + " under " + helper.getBlockState(now.above()));
        RecyclerBlockEntity machine = helper.getBlockEntity(now, RecyclerBlockEntity.class);
        check(helper, machine.energyStored() == 5000 && machine.getItem(RecyclerBlockEntity.INPUT).getCount() == 3,
                "with its power and what it held: " + machine.energyStored() + " FE, " + machine.getItem(RecyclerBlockEntity.INPUT));
        helper.runAfterDelay(5, () -> {
            check(helper, half(helper, now) == DoubleBlockHalf.LOWER && half(helper, now.above()) == DoubleBlockHalf.UPPER,
                    "and still whole a moment later");
            check(helper, dropped(helper).isEmpty(), "nothing dropped since: " + dropped(helper));
            helper.succeed();
        });
    }
}

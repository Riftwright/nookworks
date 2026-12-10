package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import java.util.ArrayList;
import java.util.List;

import dev.nookworks.cooking.IronPotBlockEntity;
import dev.nookworks.cooking.KitchenTapBlock;
import dev.nookworks.cooking.KitchenTapBlockEntity;
import dev.nookworks.experience.Move;
import dev.nookworks.fluid.CopperPipeBlockEntity;
import dev.nookworks.fluid.CopperTankBlockEntity;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModCooking;
import dev.nookworks.registry.ModDataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/**
 * The Kitchen Tap, as a tap (the user, 2026-11-15: 「「蛇口」というブロックを追加するのであれば、きちんとした見た目と、蛇口と
 * して必要な挙動や仕様をちゃんと考えてほしい」): set on what holds a liquid and on nothing else; open, it pours from a pipe,
 * a tank or a cauldron into what stands under it - a pot, or another cauldron - and a bucket held to it is filled;
 * redstone turns it as it does the Valve; a pipe joins it only at its back, and no pipe joins a pot.
 */
final class KitchenTapTests {
    private KitchenTapTests() {}

    static final String[] NEED_KITCHEN = {"a_kitchen_tap_pours_a_pipe_into_the_pot_under_it",
            "a_kitchen_tap_goes_only_on_what_holds_a_liquid", "a_kitchen_tap_pours_a_tank_into_a_pot",
            "a_kitchen_tap_pours_one_cauldron_into_another", "a_kitchen_tap_fills_a_bucket_and_is_turned_by_redstone",
            "a_kitchen_tap_draws_nothing_with_nothing_under_it", "a_kitchen_tap_stands_only_where_liquid_reaches_it",
            "a_kitchen_tap_leaves_a_bucket_it_cannot_fill", "a_kitchen_tap_pours_across_a_block_of_air",
            "a_kitchen_tap_taken_away_keeps_its_cup_in_its_item"};

    static void register() {
        NookworksGameTests.test(NEED_KITCHEN[0], 400, KitchenTapTests::pours);
        NookworksGameTests.test(NEED_KITCHEN[1], KitchenTapTests::onlyOnSources);
        NookworksGameTests.test(NEED_KITCHEN[2], 300, KitchenTapTests::tankIntoPot);
        NookworksGameTests.test(NEED_KITCHEN[3], 300, KitchenTapTests::cauldronIntoCauldron);
        NookworksGameTests.test(NEED_KITCHEN[4], 200, KitchenTapTests::bucketAndRedstone);
        NookworksGameTests.test(NEED_KITCHEN[5], 200, KitchenTapTests::drawsForNobody);
        NookworksGameTests.test(NEED_KITCHEN[6], KitchenTapTests::whereItStands);
        NookworksGameTests.test(NEED_KITCHEN[7], KitchenTapTests::emptyBucketRefused);
        NookworksGameTests.test(NEED_KITCHEN[8], 400, KitchenTapTests::acrossAir);
        NookworksGameTests.test(NEED_KITCHEN[9], KitchenTapTests::cupKeptInItem);
    }

    /**
     * Taken away, its cup goes with it in its item, and is in the cup again where the item is set down (r27): it was
     * given back to what the tap stood on, and an empty cauldron, which takes only whole buckets, took none of a cup
     * part poured - lost. Broken by a hand, and popped (its drops worked out before it goes), the cup is in the item
     * once, and the cauldron is given nothing besides.
     */
    private static void cupKeptInItem(GameTestHelper helper) {
        var level = helper.getLevel();
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        for (int i = 0; i < 2; i++) {
            BlockPos cauldron = new BlockPos(2 + i * 3, 2, 4);
            BlockPos tap = cauldron.north();
            helper.setBlock(cauldron.below(), Blocks.STONE);
            helper.setBlock(cauldron, Blocks.CAULDRON);
            helper.setBlock(tap, tapFacing(Direction.NORTH, false));
            var cup = helper.getBlockEntity(tap, KitchenTapBlockEntity.class);
            try (Transaction tx = Transaction.openRoot()) {
                check(helper, cup.handler().insert(0, FluidResource.of(Fluids.LAVA), 600, tx) == 600, "600 mB of lava waits in its cup");
                tx.commit();
            }
            String how = i == 0 ? "broken by a hand" : "popped";
            if (i == 0) {
                player.gameMode.destroyBlock(helper.absolutePos(tap));
            } else {
                level.destroyBlock(helper.absolutePos(tap), true); // its drops worked out before it goes, as a piston pops it
            }
            check(helper, helper.getBlockState(cauldron).is(Blocks.CAULDRON), how + ": the cauldron is given nothing");
            List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(tap)).inflate(1.5));
            check(helper, drops.size() == 1 && drops.get(0).getItem().is(ModCooking.KITCHEN_TAP_ITEM.get()), how + ": one tap dropped, " + drops);
            ItemStack item = drops.get(0).getItem();
            FluidStack kept = item.getOrDefault(ModDataComponents.FLUID_CONTENTS.get(), SimpleFluidContent.EMPTY).copy();
            check(helper, kept.is(Fluids.LAVA) && kept.getAmount() == 600 && item.getMaxStackSize() == 1,
                    how + ": its item keeps the 600 mB, one to a stack: " + kept.getAmount() + " " + item.getMaxStackSize());
            drops.forEach(ItemEntity::discard);

            helper.setBlock(tap, tapFacing(Direction.NORTH, false));
            var again = helper.getBlockEntity(tap, KitchenTapBlockEntity.class);
            again.applyComponentsFromItemStack(item);
            check(helper, again.held() == 600, how + ": set down again, the 600 mB is in its cup: " + again.held());
        }
        helper.succeed();
    }

    /**
     * Open with nothing under it, it draws nothing: a cauldron's bucket went into its cup out of sight and was lost with
     * the tap (1.7 review). Set a cauldron under it and the bucket goes there.
     */
    private static void drawsForNobody(GameTestHelper helper) {
        BlockPos upper = new BlockPos(2, 3, 3);
        BlockPos tap = upper.north();
        BlockPos lower = tap.below();
        helper.setBlock(upper.below(), Blocks.STONE);
        helper.setBlock(upper, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
        helper.setBlock(tap, tapFacing(Direction.NORTH, true));
        var cup = helper.getBlockEntity(tap, dev.nookworks.cooking.KitchenTapBlockEntity.class);
        helper.runAfterDelay(40, () -> {
            check(helper, helper.getBlockState(upper).is(Blocks.WATER_CAULDRON) && cup.held() == 0,
                    "nothing under it: the cauldron keeps its water, " + cup.held() + " mB in the tap");
            helper.setBlock(lower.below(), Blocks.STONE);
            helper.setBlock(lower, Blocks.CAULDRON);
            helper.succeedWhen(() -> check(helper, helper.getBlockState(lower).is(Blocks.WATER_CAULDRON)
                    && helper.getBlockState(upper).is(Blocks.CAULDRON), "a cauldron set under it: the water goes there"));
        });
    }

    /**
     * It stays on a cauldron whatever fills it - powder snow gives no liquid to be asked about, and a tap on an empty
     * cauldron fell off as it filled (1.7 review) - and goes on no pipe side that lets nothing out to it: an Experience
     * Pipe, a Valve's side off its axis.
     */
    private static void whereItStands(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos cauldron = new BlockPos(2, 2, 3);
        BlockPos tap = cauldron.north();
        helper.setBlock(cauldron, Blocks.CAULDRON);
        helper.setBlock(tap, tapFacing(Direction.NORTH, false));
        helper.setBlock(cauldron, Blocks.POWDER_SNOW_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
        check(helper, helper.getBlockState(tap).is(ModCooking.KITCHEN_TAP.get()), "the tap stays on a cauldron of powder snow");
        BlockPos xp = new BlockPos(5, 2, 3);
        helper.setBlock(xp, ModBlocks.EXPERIENCE_PIPE.get());
        check(helper, !tapFacing(Direction.NORTH, false).canSurvive(level, helper.absolutePos(xp.north())), "no tap on an Experience Pipe");
        BlockPos valve = new BlockPos(5, 2, 6); // inside the arena (7 by 7), as everything here: x 8 was in the gap beside it
        helper.setBlock(valve, ModBlocks.VALVE.get().defaultBlockState().setValue(dev.nookworks.fluid.CopperFittingBlock.AXIS, Direction.Axis.X));
        check(helper, !tapFacing(Direction.NORTH, false).canSurvive(level, helper.absolutePos(valve.north())),
                "no tap on a Valve's side off its axis");
        helper.setBlock(valve, ModBlocks.VALVE.get().defaultBlockState().setValue(dev.nookworks.fluid.CopperFittingBlock.AXIS, Direction.Axis.Z));
        check(helper, tapFacing(Direction.NORTH, false).canSurvive(level, helper.absolutePos(valve.north())), "but on its end");
        helper.succeed();
    }

    /**
     * Across a block of open air (the user, 2026-12-01: 「蛇口は1ブロックくらいの空間は許容して入るようにしてほしい」): a tap
     * on a tank a block up pours into a cauldron on the floor, a block of air between, and its stream is drawn that block
     * longer; a torch in the gap stops nothing, but a block that would catch the stream - glass - does, and two blocks of
     * air are too far. A pot set right under it is poured into as ever.
     */
    private static void acrossAir(GameTestHelper helper) {
        // four taps, each on the north side of a tank standing on stone; the cauldrons on stone, two blocks under the taps
        // (the third three blocks under); a torch under the second tap, glass under the fourth. All inside the arena (7 by
        // 7), whose chunks are kept ticking: the third and fourth stood at x 7 and 10, in the gap beside it, now and then in
        // a chunk nothing ticked, where a tap pours nothing - and 'too far' and 'glass catches it' held untried (2026-12-10)
        int[] xs = {0, 2, 4, 6};
        BlockPos[] taps = new BlockPos[4];
        BlockPos[] cauldrons = new BlockPos[4];
        for (int i = 0; i < 4; i++) {
            int tapY = i == 2 ? 5 : 4;
            BlockPos tank = new BlockPos(xs[i], tapY, 3);
            helper.setBlock(tank.below(), Blocks.STONE);
            helper.setBlock(tank, ModBlocks.COPPER_TANK.get());
            Move.insert(helper.getBlockEntity(tank, CopperTankBlockEntity.class).handlerFor(null), FluidResource.of(Fluids.WATER), 2_000);
            taps[i] = tank.north();
            cauldrons[i] = new BlockPos(xs[i], 2, 2);
            helper.setBlock(cauldrons[i].below(), Blocks.STONE);
            helper.setBlock(cauldrons[i], Blocks.CAULDRON);
        }
        helper.setBlock(taps[1].below(), Blocks.WALL_TORCH.defaultBlockState().setValue(net.minecraft.world.level.block.WallTorchBlock.FACING, Direction.NORTH)); // on the stone under the tank
        helper.setBlock(taps[3].below(), Blocks.GLASS);
        for (int i = 0; i < 4; i++) {
            helper.setBlock(taps[i], tapFacing(Direction.NORTH, true));
        }
        var first = helper.getBlockEntity(taps[0], dev.nookworks.cooking.KitchenTapBlockEntity.class);
        helper.runAfterDelay(100, () -> {
            check(helper, helper.getBlockState(cauldrons[0]).is(Blocks.WATER_CAULDRON), "across a block of air, the cauldron on the floor filled");
            check(helper, first.fell() == 1, "and the stream drawn a block longer: " + first.fell());
            check(helper, helper.getBlockState(cauldrons[1]).is(Blocks.WATER_CAULDRON), "a torch in the gap stops nothing");
            check(helper, helper.getBlockState(cauldrons[2]).is(Blocks.CAULDRON), "two blocks of air are too far");
            check(helper, helper.getBlockState(cauldrons[3]).is(Blocks.CAULDRON), "glass in the gap catches the stream: nothing poured");
            // a pot set right under the first: it pours there, as ever
            helper.setBlock(taps[0].below(), ModCooking.IRON_POT.get());
            var pot = helper.getBlockEntity(taps[0].below(), IronPotBlockEntity.class);
            helper.succeedWhen(() -> {
                check(helper, pot.amount() > 0, "a pot set right under it is poured into: " + pot.amount());
                check(helper, first.fell() == 0, "the stream as short as ever: " + first.fell());
            });
        });
    }

    /** An empty bucket held to a tap with less than a bucket behind it fills nothing and leaves the tap as it was. */
    private static void emptyBucketRefused(GameTestHelper helper) {
        BlockPos tank = new BlockPos(2, 2, 3);
        BlockPos tap = tank.north();
        helper.setBlock(tank, ModBlocks.COPPER_TANK.get());
        var source = helper.getBlockEntity(tank, CopperTankBlockEntity.class);
        Move.insert(source.handlerFor(null), FluidResource.of(Fluids.WATER), 600);
        helper.setBlock(tap, tapFacing(Direction.NORTH, false));
        ServerPlayer player = MockPlayers.hearing(helper, GameType.SURVIVAL, new ArrayList<>());
        Vec3 near = helper.absoluteVec(new Vec3(2.5, 2, 0.5));
        player.snapTo(near.x, near.y, near.z);
        ItemStack bucket = new ItemStack(Items.BUCKET);
        player.setItemInHand(InteractionHand.MAIN_HAND, bucket);
        BlockPos at = helper.absolutePos(tap);
        player.gameMode.useItemOn(player, helper.getLevel(), bucket, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at), Direction.NORTH, at, false));
        check(helper, !helper.getBlockState(tap).getValue(KitchenTapBlock.OPEN), "the tap is not turned by a bucket it cannot fill");
        check(helper, player.getMainHandItem().is(Items.BUCKET) && source.amount() == 600, "the bucket empty, the tank as it was");
        helper.succeed();
    }

    private static BlockState tapFacing(Direction facing, boolean open) {
        return ModCooking.KITCHEN_TAP.get().defaultBlockState().setValue(KitchenTapBlock.FACING, facing).setValue(KitchenTapBlock.OPEN, open);
    }

    private static void rejoin(GameTestHelper helper, BlockPos pos) {
        BlockPos at = helper.absolutePos(pos);
        helper.getLevel().setBlock(at, Block.updateFromNeighbourShapes(helper.getLevel().getBlockState(at), helper.getLevel(), at), Block.UPDATE_ALL);
    }

    /**
     * On a pipe: the pipe joins its back; shut, the line keeps its water; open, the water runs through it into the pot
     * under its spout, a bucket in about two seconds, and it is marked pouring. Nothing joins it but at its back.
     */
    private static void pours(GameTestHelper helper) {
        BlockPos tap = new BlockPos(2, 3, 2);
        BlockPos pipe = tap.south();
        BlockPos pot = tap.below();
        helper.setBlock(pot.below(), Blocks.STONE);
        helper.setBlock(pot, ModCooking.IRON_POT.get());
        helper.setBlock(pipe, ModBlocks.COPPER_PIPE.get());
        BlockState shut = tapFacing(Direction.NORTH, false);
        check(helper, shut.canSurvive(helper.getLevel(), helper.absolutePos(tap)), "a tap may be set on a pipe");
        helper.setBlock(tap, shut);
        rejoin(helper, pipe);
        check(helper, helper.getBlockState(pipe).getValue(PipeBlock.NORTH), "the pipe joins the tap set on it");

        var level = helper.getLevel();
        BlockPos tapAt = helper.absolutePos(tap);
        for (Direction side : new Direction[] {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.EAST, Direction.WEST}) {
            check(helper, level.getCapability(Capabilities.Fluid.BLOCK, tapAt, side) == null, "no pipe joins it " + side);
        }
        check(helper, level.getCapability(Capabilities.Fluid.BLOCK, tapAt, Direction.SOUTH) != null, "a pipe joins it at its back");

        var line = helper.getBlockEntity(pipe, CopperPipeBlockEntity.class);
        check(helper, Move.insert(line.handlerFor(null), FluidResource.of(Fluids.WATER), 1_000) == 1_000, "a bucket into the pipe");
        var vessel = helper.getBlockEntity(pot, IronPotBlockEntity.class);
        boolean[] opened = {false};
        boolean[] poured = {false};
        long[] openedAt = {0};
        int[] early = {-1};
        helper.runAfterDelay(40, () -> {
            check(helper, vessel.amount() == 0, "shut, none reaches the pot: " + vessel.amount());
            helper.setBlock(tap, helper.getBlockState(tap).setValue(KitchenTapBlock.OPEN, true));
            opened[0] = true;
            openedAt[0] = level.getGameTime();
        });
        helper.onEachTick(() -> {
            poured[0] |= helper.getBlockState(tap).getValue(KitchenTapBlock.POURING);
            if (opened[0] && early[0] < 0 && level.getGameTime() - openedAt[0] >= 10) {
                early[0] = vessel.amount();
            }
        });
        helper.succeedWhen(() -> {
            check(helper, opened[0], "opened");
            check(helper, vessel.amount() == 1_000, "open, the bucket goes through into the pot: " + vessel.amount());
            check(helper, early[0] >= 0 && early[0] < 1_000, "not all in a tick, as a tap runs: " + early[0] + " after half a second");
            check(helper, poured[0], "and the tap was seen pouring");
        });
    }

    /**
     * It goes on a pipe, a Copper Tank or a cauldron, and not on dirt or stone, nor on a pot. And no pipe joins an Iron
     * Pot set beside it: the tap pours into a pot (「蛇口使うのであれば、鍋に向かって銅管が開く必要ないよね？」).
     */
    private static void onlyOnSources(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos[] behind = {new BlockPos(0, 2, 1), new BlockPos(2, 2, 1), new BlockPos(4, 2, 1), new BlockPos(6, 2, 1), new BlockPos(6, 2, 4)};
        helper.setBlock(behind[0], Blocks.DIRT);
        helper.setBlock(behind[1], Blocks.STONE);
        helper.setBlock(behind[2], ModBlocks.COPPER_TANK.get());
        helper.setBlock(behind[3], Blocks.CAULDRON);
        helper.setBlock(behind[4], ModCooking.IRON_POT.get());
        boolean[] expected = {false, false, true, true, false};
        String[] what = {"dirt", "stone", "a Copper Tank", "a cauldron", "an Iron Pot"};
        for (int i = 0; i < behind.length; i++) {
            BlockPos tap = behind[i].north();
            boolean survives = tapFacing(Direction.NORTH, false).canSurvive(level, helper.absolutePos(tap));
            check(helper, survives == expected[i], (expected[i] ? "a tap goes on " : "no tap goes on ") + what[i]);
        }
        BlockPos pot = new BlockPos(2, 2, 4);
        BlockPos pipe = pot.west();
        helper.setBlock(pot, ModCooking.IRON_POT.get());
        helper.setBlock(pipe, ModBlocks.COPPER_PIPE.get());
        rejoin(helper, pipe);
        check(helper, !helper.getBlockState(pipe).getValue(PipeBlock.EAST), "a pipe does not join a pot beside it");
        helper.succeed();
    }

    /** On a Copper Tank's side, over a pot: open, the tank's water goes into the pot, as much as the pot holds. */
    private static void tankIntoPot(GameTestHelper helper) {
        BlockPos tank = new BlockPos(2, 3, 3);
        BlockPos tap = tank.north();
        BlockPos pot = tap.below();
        helper.setBlock(tank.below(), Blocks.STONE);
        helper.setBlock(tank, ModBlocks.COPPER_TANK.get());
        helper.setBlock(pot.below(), Blocks.STONE);
        helper.setBlock(pot, ModCooking.IRON_POT.get());
        var source = helper.getBlockEntity(tank, CopperTankBlockEntity.class);
        check(helper, Move.insert(source.handlerFor(null), FluidResource.of(Fluids.WATER), 3_000) == 3_000, "three buckets in the tank");
        helper.setBlock(tap, tapFacing(Direction.NORTH, true));
        var vessel = helper.getBlockEntity(pot, IronPotBlockEntity.class);
        helper.succeedWhen(() -> {
            check(helper, vessel.amount() == IronPotBlockEntity.CAPACITY, "the pot filled from the tank: " + vessel.amount());
            check(helper, source.amount() <= 2_000, "out of the tank: " + source.amount());
        });
    }

    /** On a full water cauldron's side, over an empty cauldron: the water goes from the one into the other. */
    private static void cauldronIntoCauldron(GameTestHelper helper) {
        BlockPos upper = new BlockPos(2, 3, 3);
        BlockPos tap = upper.north();
        BlockPos lower = tap.below();
        helper.setBlock(upper.below(), Blocks.STONE);
        helper.setBlock(upper, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
        helper.setBlock(lower.below(), Blocks.STONE);
        helper.setBlock(lower, Blocks.CAULDRON);
        check(helper, tapFacing(Direction.NORTH, true).canSurvive(helper.getLevel(), helper.absolutePos(tap)), "a tap goes on the cauldron");
        helper.setBlock(tap, tapFacing(Direction.NORTH, true));
        helper.succeedWhen(() -> {
            BlockState below = helper.getBlockState(lower);
            check(helper, below.is(Blocks.WATER_CAULDRON) && below.getValue(LayeredCauldronBlock.LEVEL) == 3,
                    "the lower cauldron full of water: " + below);
            check(helper, helper.getBlockState(upper).is(Blocks.CAULDRON), "and the upper one empty: " + helper.getBlockState(upper));
        });
    }

    /** An empty bucket held to a tap on a tank is filled from it; a redstone signal opens the tap, and its end shuts it. */
    private static void bucketAndRedstone(GameTestHelper helper) {
        BlockPos tank = new BlockPos(2, 2, 3);
        BlockPos tap = tank.north();
        helper.setBlock(tank, ModBlocks.COPPER_TANK.get());
        var source = helper.getBlockEntity(tank, CopperTankBlockEntity.class);
        Move.insert(source.handlerFor(null), FluidResource.of(Fluids.WATER), 2_000);
        helper.setBlock(tap, tapFacing(Direction.NORTH, false));
        ServerPlayer player = MockPlayers.hearing(helper, GameType.SURVIVAL, new ArrayList<>());
        Vec3 near = helper.absoluteVec(new Vec3(2.5, 2, 0.5));
        player.snapTo(near.x, near.y, near.z);
        ItemStack bucket = new ItemStack(Items.BUCKET);
        player.setItemInHand(InteractionHand.MAIN_HAND, bucket);
        BlockPos at = helper.absolutePos(tap);
        player.gameMode.useItemOn(player, helper.getLevel(), bucket, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at), Direction.NORTH, at, false));
        check(helper, player.getInventory().countItem(Items.WATER_BUCKET) == 1 && source.amount() == 1_000,
                "a bucket filled at the shut tap from the tank: " + player.getInventory().getNonEquipmentItems() + ", " + source.amount());
        check(helper, !helper.getBlockState(tap).getValue(KitchenTapBlock.OPEN), "and the tap still shut");
        helper.setBlock(tap.east(), Blocks.REDSTONE_BLOCK);
        check(helper, helper.getBlockState(tap).getValue(KitchenTapBlock.OPEN), "a signal opens it");
        helper.setBlock(tap.east(), Blocks.AIR);
        check(helper, !helper.getBlockState(tap).getValue(KitchenTapBlock.OPEN), "and its end shuts it");
        helper.succeed();
    }
}

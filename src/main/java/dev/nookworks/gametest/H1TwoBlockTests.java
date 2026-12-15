package dev.nookworks.gametest;

import static dev.nookworks.gametest.MachineTests.placeByHand;
import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.List;

import dev.nookworks.block.RepairBoxBlock;
import dev.nookworks.decor.ChevalMirrorBlock;
import dev.nookworks.drive.BeltKind;
import dev.nookworks.drive.Belts;
import dev.nookworks.drive.DriveWheelBlock;
import dev.nookworks.drive.DriveWheelBlockEntity;
import dev.nookworks.experience.RepairBoxBlockEntity;
import dev.nookworks.feature.WrenchRecovery;
import dev.nookworks.furniture.BenchBlock;
import dev.nookworks.furniture.ChairBlock;
import dev.nookworks.furniture.WallShelfBlock;
import dev.nookworks.item.WrenchItem;
import dev.nookworks.item.WrenchMode;
import dev.nookworks.machine.MachineStatus;
import dev.nookworks.recycling.RecyclerBlock;
import dev.nookworks.recycling.RecyclerBlockEntity;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModOil;
import dev.nookworks.registry.ModRecycling;
import dev.nookworks.registry.ModWoods;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/**
 * The bug hunt of 2026-12-10, wave 4 (AI_review/reset_2026-12-10/WAVE4.md, part H1): every block of ours that is more
 * than one block, under what acts on one block.
 */
final class H1TwoBlockTests {
    private H1TwoBlockTests() {}

    /** Passed over when a pack switches recycling off. */
    static final String[] NEED_RECYCLING = {"h1_redstone_at_a_recycler_intake_stops_it", "h1_a_recycler_blown_up_is_one_recycler"};

    static void register() {
        test("h1_redstone_at_a_recycler_intake_stops_it", H1TwoBlockTests::redstoneAtIntake);
        test("h1_a_recycler_blown_up_is_one_recycler", H1TwoBlockTests::recyclerBlownUp);
        test("h1_a_standing_mirror_pushed_over_is_one_mirror", H1TwoBlockTests::mirrorPushed);
        test("h1_half_a_double_repair_box_recovered_leaves_the_other", H1TwoBlockTests::repairBoxHalf);
        test("h1_a_belted_drive_wheel_recovered_gives_its_belt_once", H1TwoBlockTests::beltedWheel);
        test("h1_a_bench_turned_is_apart_from_no_bench_it_was_not_parted_from", H1TwoBlockTests::benchTurned);
    }

    private static BlockPos recycler(GameTestHelper helper, BlockPos pos) {
        placeByHand(helper, new ItemStack(ModRecycling.RECYCLER_ITEM.get()), pos);
        BlockState lower = helper.getBlockState(pos);
        BlockState upper = helper.getBlockState(pos.above());
        check(helper, lower.is(ModRecycling.RECYCLER.get()) && upper.is(ModRecycling.RECYCLER.get())
                && upper.getValue(RecyclerBlock.HALF) == DoubleBlockHalf.UPPER, "a Recycler set down: " + lower + " under " + upper);
        RecyclerBlockEntity body = helper.getBlockEntity(pos, RecyclerBlockEntity.class);
        body.energy().set(5000);
        body.setItem(RecyclerBlockEntity.INPUT, new ItemStack(Items.IRON_BARS, 3));
        return pos;
    }

    private static int lying(GameTestHelper helper, Item item) {
        int n = 0;
        for (ItemEntity entity : helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(3))) {
            if (entity.getItem().is(item)) {
                n += entity.getItem().getCount();
            }
        }
        return n;
    }

    /**
     * A redstone signal at a Recycler's intake - the half at eye level, where a lever's line or a block of redstone is
     * set - stops it as one at its body does: the intake is the machine too. (Only the body's own place was asked, so
     * a block of redstone beside the intake, or dust run up to it, did nothing.)
     */
    @SuppressWarnings("unused") // not registered until the author decides (2026-12-10)
    private static void redstoneAtIntake(GameTestHelper helper) {
        BlockPos byIntake = recycler(helper, new BlockPos(2, 1, 2));
        BlockPos byBody = recycler(helper, new BlockPos(5, 1, 2));
        BlockPos free = recycler(helper, new BlockPos(2, 1, 5));
        helper.setBlock(byIntake.above().east(), Blocks.REDSTONE_BLOCK);
        helper.setBlock(byBody.east(), Blocks.REDSTONE_BLOCK);
        helper.runAfterDelay(10, () -> {
            MachineStatus running = helper.getBlockEntity(free, RecyclerBlockEntity.class).guiStatus();
            check(helper, running == MachineStatus.RUNNING, "one with no signal runs: " + running);
            MachineStatus body = helper.getBlockEntity(byBody, RecyclerBlockEntity.class).guiStatus();
            check(helper, body == MachineStatus.REDSTONE, "a signal at its body stops it: " + body);
            MachineStatus intake = helper.getBlockEntity(byIntake, RecyclerBlockEntity.class).guiStatus();
            check(helper, intake == MachineStatus.REDSTONE, "a signal at its intake stops it: " + intake);
            helper.succeed();
        });
    }

    /** Blown up beside its intake, a Recycler is gone whole or stands whole: one Recycler dropped at most, with what it held. */
    private static void recyclerBlownUp(GameTestHelper helper) {
        BlockPos body = recycler(helper, new BlockPos(3, 1, 3));
        Vec3 at = helper.absoluteVec(new Vec3(4.5, 2.5, 3.5));
        helper.getLevel().explode(null, at.x, at.y, at.z, 3.0F, Level.ExplosionInteraction.TNT);
        helper.runAfterDelay(5, () -> {
            boolean lower = helper.getBlockState(body).is(ModRecycling.RECYCLER.get());
            boolean upper = helper.getBlockState(body.above()).is(ModRecycling.RECYCLER.get());
            int machines = lying(helper, ModRecycling.RECYCLER_ITEM.get());
            int bars = lying(helper, Items.IRON_BARS);
            check(helper, lower == upper, "whole or gone, not half: body " + lower + ", intake " + upper);
            check(helper, machines == (lower ? 0 : 1), "one Recycler for one blown up: " + machines + " lying, standing " + lower);
            check(helper, bars == (lower ? 0 : 3), "with what it held: " + bars);
            helper.succeed();
        });
    }

    /** A piston pushed into either half of a Standing Mirror knocks it over: both halves gone, one mirror dropped. */
    private static void mirrorPushed(GameTestHelper helper) {
        BlockPos low = new BlockPos(3, 1, 1);
        BlockPos high = new BlockPos(3, 1, 5);
        for (BlockPos pos : List.of(low, high)) {
            placeByHand(helper, new ItemStack(ModItems.STANDING_MIRROR.get()), pos);
            check(helper, helper.getBlockState(pos).is(ModBlocks.STANDING_MIRROR.get())
                    && helper.getBlockState(pos.above()).getValue(ChevalMirrorBlock.HALF) == DoubleBlockHalf.UPPER, "a mirror set down at " + pos);
        }
        helper.setBlock(low.west(), Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.setBlock(low.west(2), Blocks.REDSTONE_BLOCK);
        helper.setBlock(high.above().west(), Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.setBlock(high.above().west(2), Blocks.REDSTONE_BLOCK);
        helper.runAfterDelay(20, () -> {
            for (BlockPos pos : List.of(low, high)) {
                check(helper, !helper.getBlockState(pos).is(ModBlocks.STANDING_MIRROR.get())
                        && !helper.getBlockState(pos.above()).is(ModBlocks.STANDING_MIRROR.get()),
                        "both halves gone at " + pos + ": " + helper.getBlockState(pos) + " under " + helper.getBlockState(pos.above()));
            }
            int mirrors = lying(helper, ModItems.STANDING_MIRROR.get());
            check(helper, mirrors == 2, "two mirrors knocked over, two dropped: " + mirrors);
            helper.succeed();
        });
    }

    /**
     * The Wrench's Recover mode on one half of a double Repair Box takes that half up with what it held; the other stays,
     * a single box, with its own.
     */
    private static void repairBoxHalf(GameTestHelper helper) {
        BlockPos left = new BlockPos(2, 1, 2);
        BlockPos right = new BlockPos(3, 1, 2);
        // both set down by one player facing one way: a fresh mock player each time faces as it likes on 26.4, and two
        // boxes facing different ways are two singles there (2026-12-10)
        net.minecraft.world.entity.player.Player placer = helper.makeMockPlayer(GameType.CREATIVE);
        placer.setYRot(180.0F);
        for (BlockPos at : new BlockPos[] {left, right}) {
            ItemStack box = new ItemStack(ModItems.REPAIR_BOX.get());
            placer.setItemInHand(InteractionHand.MAIN_HAND, box);
            BlockPos below = helper.absolutePos(at.below());
            box.useOn(new net.minecraft.world.item.context.UseOnContext(placer, InteractionHand.MAIN_HAND,
                    new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(below), net.minecraft.core.Direction.UP, below, false)));
        }
        check(helper, helper.getBlockState(left).getValue(RepairBoxBlock.TYPE) != ChestType.SINGLE
                && helper.getBlockState(right).getValue(RepairBoxBlock.TYPE) != ChestType.SINGLE,
                "two set side by side are a double: " + helper.getBlockState(left) + ", " + helper.getBlockState(right));
        ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        helper.getBlockEntity(left, RepairBoxBlockEntity.class).setItem(0, pick.copy());
        helper.getBlockEntity(right, RepairBoxBlockEntity.class).setItem(0, sword.copy());
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 aside = helper.absoluteVec(new Vec3(0.5, 8, 0.5));
        player.snapTo(aside.x, aside.y, aside.z);
        ItemStack wrench = new ItemStack(ModItems.WRENCH.get());
        WrenchItem.setMode(wrench, WrenchMode.RECOVER);
        player.getInventory().setSelectedSlot(0);
        player.setItemInHand(InteractionHand.MAIN_HAND, wrench);
        WrenchRecovery.recover(helper.getLevel(), helper.absolutePos(left), player, InteractionHand.MAIN_HAND);
        check(helper, helper.getBlockState(left).isAir(), "the half clicked is taken up");
        check(helper, player.getInventory().countItem(ModItems.REPAIR_BOX.get()) == 1 && player.getInventory().countItem(Items.IRON_PICKAXE) == 1
                && player.getInventory().countItem(Items.IRON_SWORD) == 0,
                "one box and what that half held: " + player.getInventory().countItem(ModItems.REPAIR_BOX.get()) + " boxes, "
                        + player.getInventory().countItem(Items.IRON_PICKAXE) + " pickaxes, " + player.getInventory().countItem(Items.IRON_SWORD) + " swords");
        BlockState other = helper.getBlockState(right);
        check(helper, other.is(ModBlocks.REPAIR_BOX.get()) && other.getValue(RepairBoxBlock.TYPE) == ChestType.SINGLE,
                "the other half stays, a single box: " + other);
        check(helper, helper.getBlockEntity(right, RepairBoxBlockEntity.class).getItem(0).is(Items.IRON_SWORD), "with its own");
        check(helper, lying(helper, Items.IRON_SWORD) == 0 && lying(helper, ModItems.REPAIR_BOX.get()) == 0, "nothing dropped");
        helper.succeed();
    }

    /** A belted Drive Wheel taken up with the Wrench: the wheel and the belt's eight rope, once, and the far wheel lets go. */
    private static void beltedWheel(GameTestHelper helper) {
        BlockPos near = new BlockPos(1, 2, 1);
        BlockPos far = new BlockPos(5, 2, 1);
        for (BlockPos pos : List.of(near, far)) {
            helper.setBlock(pos, ModOil.DRIVE_WHEEL.get().defaultBlockState().setValue(DriveWheelBlock.FACING, Direction.NORTH));
        }
        DriveWheelBlockEntity a = helper.getBlockEntity(near, DriveWheelBlockEntity.class);
        DriveWheelBlockEntity b = helper.getBlockEntity(far, DriveWheelBlockEntity.class);
        check(helper, Belts.tie(helper.getLevel(), a, b, BeltKind.ROPE, null, new ItemStack(ModItems.ROPE.get())) == null, "tied");
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 aside = helper.absoluteVec(new Vec3(0.5, 8, 0.5));
        player.snapTo(aside.x, aside.y, aside.z);
        ItemStack wrench = new ItemStack(ModItems.WRENCH.get());
        WrenchItem.setMode(wrench, WrenchMode.RECOVER);
        player.getInventory().setSelectedSlot(0);
        player.setItemInHand(InteractionHand.MAIN_HAND, wrench);
        WrenchRecovery.recover(helper.getLevel(), helper.absolutePos(near), player, InteractionHand.MAIN_HAND);
        check(helper, helper.getBlockState(near).isAir() && player.getInventory().countItem(ModOil.DRIVE_WHEEL.get().asItem()) == 1, "the wheel taken up");
        helper.runAfterDelay(60, () -> {
            int rope = player.getInventory().countItem(ModItems.ROPE.get()) + lying(helper, ModItems.ROPE.get());
            check(helper, b.belts().isEmpty(), "the far wheel lets go: " + b.belts());
            check(helper, rope == 8, "the belt's eight rope, once: " + player.getInventory().countItem(ModItems.ROPE.get()) + " in hand, "
                    + lying(helper, ModItems.ROPE.get()) + " lying");
            helper.succeed();
        });
    }

    /**
     * A bench kept apart from the one on its left, turned a quarter with the Wrench so that another bench is on its left:
     * it joins that one, which it was never parted from. (The mark went round with it: the turned bench stood apart, legs
     * and all, from a bench that showed itself joined to it.)
     */
    private static void benchTurned(GameTestHelper helper) {
        Block bench = ModWoods.BENCHES.get("oak").get();
        BlockPos middle = new BlockPos(3, 1, 3);
        BlockPos east = middle.east();
        BlockPos south = middle.south();
        Level level = helper.getLevel();
        // facing north, a bench's left is east; one facing east has south on its left
        helper.setBlock(middle, bench.defaultBlockState().setValue(ChairBlock.FACING, Direction.NORTH));
        helper.setBlock(east, Block.updateFromNeighbourShapes(bench.defaultBlockState().setValue(ChairBlock.FACING, Direction.NORTH), level,
                helper.absolutePos(east)));
        helper.setBlock(south, bench.defaultBlockState().setValue(ChairBlock.FACING, Direction.EAST));
        check(helper, helper.getBlockState(middle).getValue(BenchBlock.LEFT), "joined to the bench on its left: " + helper.getBlockState(middle));
        BenchBlock.toggleApart(level, helper.absolutePos(middle), helper.getBlockState(middle), Direction.EAST);
        check(helper, helper.getBlockState(middle).getValue(BenchBlock.LEFT_APART) && !helper.getBlockState(middle).getValue(BenchBlock.LEFT),
                "kept apart from it: " + helper.getBlockState(middle));
        // the Wrench's turn, as WrenchItem.turnAt makes it
        BlockPos at = helper.absolutePos(middle);
        BlockState turned = Block.updateFromNeighbourShapes(WrenchItem.turn(level, at, level.getBlockState(at), false), level, at);
        level.setBlockAndUpdate(at, turned);
        BlockState now = helper.getBlockState(middle);
        check(helper, now.getValue(ChairBlock.FACING) == Direction.EAST, "turned to face east: " + now);
        BlockState other = helper.getBlockState(south);
        check(helper, other.getValue(BenchBlock.RIGHT), "the bench now on its left is joined to it: " + other);
        check(helper, now.getValue(BenchBlock.LEFT) && !now.getValue(BenchBlock.LEFT_APART), "and it to that bench: " + now);
        // turned right round where it stands, its left is its right: still apart from the bench it was parted from
        BlockState parted = bench.defaultBlockState().setValue(BenchBlock.LEFT_APART, true);
        BlockState round = parted.rotate(level, at, Rotation.CLOCKWISE_180);
        check(helper, round.getValue(BenchBlock.RIGHT_APART) && !round.getValue(BenchBlock.LEFT_APART), "turned right round: " + round);
        // with a structure the neighbours turn too, and the marks go round with it
        check(helper, parted.rotate(Rotation.CLOCKWISE_90).getValue(BenchBlock.LEFT_APART), "a structure's turn keeps its marks");
        // a Wall Shelf the same
        BlockState shelf = ModWoods.WALL_SHELVES.get("oak").get().defaultBlockState().setValue(WallShelfBlock.LEFT_APART, true);
        BlockState shelfTurned = shelf.rotate(level, at, Rotation.CLOCKWISE_90);
        check(helper, !shelfTurned.getValue(WallShelfBlock.LEFT_APART) && !shelfTurned.getValue(WallShelfBlock.RIGHT_APART),
                "a Wall Shelf turned a quarter where it hangs: " + shelfTurned);
        check(helper, shelf.rotate(level, at, Rotation.CLOCKWISE_180).getValue(WallShelfBlock.RIGHT_APART)
                && shelf.rotate(Rotation.CLOCKWISE_90).getValue(WallShelfBlock.LEFT_APART), "right round, and with a structure: as a bench");
        helper.succeed();
    }
}

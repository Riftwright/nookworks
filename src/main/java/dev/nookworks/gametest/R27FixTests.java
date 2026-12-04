package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import java.util.List;
import java.util.function.Consumer;

import dev.nookworks.cooking.PlacedBowlsBlock;
import dev.nookworks.cooking.PlacedBowlsBlockEntity;
import dev.nookworks.cooking.Plating;
import dev.nookworks.cooking.Serving;
import dev.nookworks.cooking.TrayBlock;
import dev.nookworks.cooking.TrayBlockEntity;
import dev.nookworks.experience.ExperienceTankBlock;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModKitchen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

/** r27's total review (2026-12-04): what it mended that no theme's own class holds. */
final class R27FixTests {
    private R27FixTests() {}

    static final String[] NEED_KITCHEN = {"a_laden_tray_or_plate_refused_by_a_claim_copies_nothing",
            "an_empty_hand_takes_up_the_bowl_or_lot_clicked"};
    static final String[] NEED_LIQUID_EXPERIENCE = {"an_empty_hand_reads_an_experience_tank"};

    static void register() {
        NookworksGameTests.test(NEED_KITCHEN[0], R27FixTests::refusedTrayAndPlateCopyNothing);
        NookworksGameTests.test(NEED_KITCHEN[1], R27FixTests::takesWhatWasClicked);
        NookworksGameTests.test(NEED_LIQUID_EXPERIENCE[0], R27FixTests::experienceTankRead);
    }

    /**
     * An empty hand on set-down bowls or a Wooden Tray takes up the bowl or the lot clicked, as set-down bottles do: it
     * took the last one set down, so an empty Bowl set beside a stew came up when the stew was clicked. Facing south (as
     * drawn) and north (turned half round, so what was on the left is on the right).
     */
    private static void takesWhatWasClicked(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Direction[] facings = {Direction.SOUTH, Direction.NORTH};
        for (int f = 0; f < facings.length; f++) {
            Direction facing = facings[f];
            boolean turned = facing == Direction.NORTH;
            BlockPos at = new BlockPos(1 + f * 3, 2, 1);
            helper.setBlock(at.below(), Blocks.STONE);
            helper.setBlock(at, ModKitchen.PLACED_BOWLS.get().defaultBlockState().setValue(PlacedBowlsBlock.FACING, facing)
                    .setValue(PlacedBowlsBlock.BOWLS, 2));
            PlacedBowlsBlockEntity bowls = helper.getBlockEntity(at, PlacedBowlsBlockEntity.class);
            bowls.add(new ItemStack(Items.MUSHROOM_STEW));
            bowls.add(new ItemStack(Items.BOWL));
            BlockPos abs = helper.absolutePos(at);
            double first = PlacedBowlsBlock.APART / 16; // the first set down stands left of the middle as drawn facing south
            Vec3 onStew = new Vec3(abs.getX() + 0.5 + (turned ? first : -first), abs.getY() + 0.1, abs.getZ() + 0.5);
            player.getInventory().clearContent();
            level.getBlockState(abs).useWithoutItem(level, player, new BlockHitResult(onStew, Direction.UP, abs, false));
            check(helper, player.getInventory().countItem(Items.MUSHROOM_STEW) == 1 && bowls.count() == 1 && bowls.take().is(Items.BOWL),
                    facing + ": the stew clicked came up, the empty bowl stayed");

            BlockPos trayAt = at.south(3);
            helper.setBlock(trayAt.below(), Blocks.STONE);
            helper.setBlock(trayAt, ModKitchen.WOODEN_TRAY.get().defaultBlockState().setValue(TrayBlock.FACING, facing));
            TrayBlockEntity tray = helper.getBlockEntity(trayAt, TrayBlockEntity.class);
            tray.items().set(0, new ItemStack(Items.BREAD, 2));
            tray.items().set(1, new ItemStack(Items.COOKED_BEEF, 2));
            float[] place = Serving.trayPlaces(tray.items())[0];
            BlockPos trayAbs = helper.absolutePos(trayAt);
            double x = place[0] / 16, z = place[1] / 16;
            Vec3 onBread = new Vec3(trayAbs.getX() + (turned ? 1 - x : x), trayAbs.getY() + 0.1, trayAbs.getZ() + (turned ? 1 - z : z));
            player.getInventory().clearContent();
            level.getBlockState(trayAbs).useWithoutItem(level, player, new BlockHitResult(onBread, Direction.UP, trayAbs, false));
            check(helper, player.getInventory().countItem(Items.BREAD) == 1 && tray.items().get(1).getCount() == 2,
                    facing + ": a bread clicked came off the tray, the beef put on after it stayed");
        }
        helper.succeed();
    }

    /**
     * An empty hand on an Experience Tank's body reads it, as a Copper Tank is read, and leaves its tap shut; with
     * anything in hand the click goes on to the item (a pipe set down against it).
     */
    private static void experienceTankRead(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        BlockPos at = new BlockPos(2, 1, 2);
        helper.setBlock(at, ModBlocks.EXPERIENCE_TANK.get().defaultBlockState().setValue(ExperienceTankBlock.FACING, Direction.NORTH));
        BlockPos abs = helper.absolutePos(at);
        BlockHitResult back = new BlockHitResult(Vec3.atCenterOf(abs).add(0, 0, 0.5), Direction.SOUTH, abs, false);
        check(helper, !ExperienceTankBlock.onTap(level.getBlockState(abs), abs, back.getLocation()), "its back is not its tap");
        InteractionResult read = level.getBlockState(abs).useWithoutItem(level, player, back);
        check(helper, read.consumesAction() && !level.getBlockState(abs).getValue(ExperienceTankBlock.OPEN),
                "an empty hand reads it, its tap left shut: " + read);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModBlocks.EXPERIENCE_PIPE.get()));
        InteractionResult held = level.getBlockState(abs).useWithoutItem(level, player, back);
        check(helper, held == InteractionResult.PASS, "a pipe in hand is let through to be set down: " + held);
        helper.succeed();
    }

    /**
     * A Wooden Tray or a Plate lifted with food on it, set down where a claim mod refuses the placing after the fact: the
     * block is taken back up and the item handed back laden, as it was. Nothing of its food comes out of the block taken
     * back, or every refused click dropped the food again, the item still full (as the Storage Barrel did, r7).
     */
    private static void refusedTrayAndPlateCopyNothing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 stand = helper.absoluteVec(new Vec3(5.5, 1, 5.5));
        player.snapTo(stand.x, stand.y, stand.z);
        int[] refused = {0};
        Consumer<BlockEvent.EntityPlaceEvent> claim = event -> {
            if (event.getEntity() == player) {
                event.setCanceled(true);
                refused[0]++;
            }
        };
        NeoForge.EVENT_BUS.addListener(BlockEvent.EntityPlaceEvent.class, claim);
        AfterTest.undo(helper, () -> NeoForge.EVENT_BUS.unregister(claim));

        ItemStack tray = new ItemStack(ModKitchen.WOODEN_TRAY_ITEM.get());
        tray.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(
                new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 4), new ItemStack(Items.BREAD, 3))));
        tray.set(DataComponents.MAX_STACK_SIZE, 1);
        ItemStack plate = new ItemStack(ModKitchen.PLATE_ITEM.get());
        Plating.setOnPlate(plate, new ItemStack(Items.COOKED_BEEF));
        String[] names = {"a laden tray", "a laden plate"};
        ItemStack[] items = {tray, plate};
        for (int i = 0; i < items.length; i++) {
            BlockPos floor = new BlockPos(1 + i * 2, 0, 1);
            BlockPos cell = floor.above();
            BlockPos clicked = helper.absolutePos(floor);
            int before = refused[0];
            player.setItemInHand(InteractionHand.MAIN_HAND, items[i].copy());
            InteractionResult result = player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(clicked).add(0, 0.5, 0), Direction.UP, clicked, false)));
            check(helper, refused[0] > before && !result.consumesAction(), names[i] + ": set down, and refused by the claim, " + result);
            check(helper, helper.getBlockState(cell).isAir(), names[i] + ": the cell left empty");
            List<ItemEntity> out = level.getEntitiesOfClass(ItemEntity.class, helper.getBounds());
            check(helper, out.isEmpty(), names[i] + ": nothing came out of it, " + out);
            ItemStack hand = player.getMainHandItem();
            check(helper, hand.getCount() == 1 && ItemStack.isSameItemSameComponents(hand, items[i]),
                    names[i] + ": the hand keeps the item as it was, food and all: " + hand.getComponentsPatch());
        }
        helper.succeed();
    }
}

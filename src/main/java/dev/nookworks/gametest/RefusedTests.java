package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import dev.nookworks.Nookworks;
import dev.nookworks.block.StorageBlock;
import dev.nookworks.label.LabelItem;
import dev.nookworks.poster.Posters;
import dev.nookworks.punchingbag.BagLeather;
import dev.nookworks.punchingbag.PunchingBagItem;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModRugs;
import dev.nookworks.rope.HungItemEntity;
import dev.nookworks.rope.RopeHanging;
import dev.nookworks.rope.RopeSpans;
import dev.nookworks.storage.StorageBlockEntity;
import dev.nookworks.storage.StorageUpgradeItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemUtil;

/**
 * What another mod keeps out of the world is not used up for nothing: a poster, a label, a frame, a cushion, a Punching Bag or a
 * thing on a rope that it refuses stays in hand, and a Storage Upgrade whose barrel it will not have leaves all that the old one
 * held (a review, 2026-12-26). Each runs alone, in a batch of its own ({@code refused_}).
 */
final class RefusedTests {
    private RefusedTests() {}

    static void register() {
        test("refused_things_stay_in_hand", RefusedTests::staysInHand);
        test("refused_things_on_a_rope_stay_in_hand", RefusedTests::staysInHandAtARope);
        test("refused_lower_down_its_rope_a_thing_comes_off", 100, RefusedTests::comesOff);
        test("refused_storage_upgrade_leaves_the_barrel_as_it_was", RefusedTests::barrelStays);
        test("refused_storage_upgrade_undone_drops_what_the_barrel_held", RefusedTests::barrelGone);
        test("refused_storage_upgrade_set_back_holds_what_it_held_once", RefusedTests::barrelSetBack);
    }

    /** {@code doing} with every entity but players and items kept from joining the test's part of the world, as another mod may. */
    private static void refusingEntities(GameTestHelper helper, Runnable doing) {
        Consumer<EntityJoinLevelEvent> refuse = event -> {
            Entity entity = event.getEntity();
            if (event.getLevel() == helper.getLevel() && !(entity instanceof Player) && !(entity instanceof ItemEntity)
                    && helper.getBounds().inflate(2).contains(entity.position())) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, refuse);
        try {
            doing.run();
        } finally {
            NeoForge.EVENT_BUS.unregister(refuse);
        }
    }

    /** What was set down in the test's part of the world: no player, no item, no mob that came by (an add-on's rat did, beside it). */
    private static List<Entity> things(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(Entity.class, helper.getBounds().inflate(2),
                entity -> !(entity instanceof Player) && !(entity instanceof ItemEntity) && !(entity instanceof Mob));
    }

    /** Clicked on its block while refused, each stays in hand and nothing stands there; let be, the same click uses one up. */
    private static void staysInHand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        BlockPos wall = new BlockPos(3, 2, 3);
        helper.setBlock(wall, Blocks.STONE);
        helper.setBlock(wall.above(), Blocks.STONE);
        record Click(ItemStack stack, BlockPos on, Direction face) {}
        for (Click click : List.of(
                new Click(Posters.item(Nookworks.id("safety_cross")).copyWithCount(2), wall, Direction.NORTH),
                new Click(LabelItem.of(new ItemStack(Items.STONE)).copyWithCount(2), wall, Direction.NORTH),
                new Click(new ItemStack(ModItems.BRASS_ITEM_FRAME.get(), 2), wall, Direction.NORTH),
                new Click(new ItemStack(ModRugs.CUSHION_ITEMS.getFirst().get(), 2), wall.above(), Direction.UP),
                new Click(PunchingBagItem.of(BagLeather.BLACK).copyWithCount(2), wall.above(), Direction.UP))) {
            BlockPos at = helper.absolutePos(click.on());
            player.setItemInHand(InteractionHand.MAIN_HAND, click.stack());
            Runnable once = () -> player.gameMode.useItemOn(player, level, click.stack(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(at).relative(click.face(), 0.5), click.face(), at, false));
            refusingEntities(helper, once);
            check(helper, click.stack().getCount() == 2 && things(helper).isEmpty(), click.stack() + " refused: still in hand, and nothing there: "
                    + things(helper));
            once.run();
            check(helper, click.stack().getCount() == 1 && things(helper).size() == 1, click.stack() + " let be: one used, one there: " + things(helper));
            things(helper).forEach(Entity::discard);
        }
        level.getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    /** The same of a bottle at a rope's end, and of one on a rope strung between two posts. */
    private static void staysInHandAtARope(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = RopeTests.player(helper, 16);
        BlockPos end = new BlockPos(5, 3, 5);
        helper.setBlock(end.above(), Blocks.STONE);
        helper.setBlock(end, ModBlocks.THIN_ROPE.get());
        ItemStack bottles = new ItemStack(Items.GLASS_BOTTLE, 2);
        refusingEntities(helper, () -> RopeHanging.underRope(level, player, helper.absolutePos(end), bottles));
        check(helper, bottles.getCount() == 2 && hung(helper).isEmpty(), "refused at a rope's end, not used up: " + bottles);
        RopeHanging.underRope(level, player, helper.absolutePos(end), bottles);
        check(helper, bottles.getCount() == 1 && hung(helper).size() == 1, "let be, it hangs there: " + bottles);
        hung(helper).forEach(Entity::discard);

        BlockPos[] posts = RopeTests.posts(helper, 2, 4);
        BlockPos a = helper.absolutePos(posts[0]);
        BlockPos b = helper.absolutePos(posts[1]);
        RopeSpans.tie(level, player, a, player.getMainHandItem());
        RopeSpans.tie(level, player, b, player.getMainHandItem());
        Vec3 target = RopeSpans.at(a, b, 0.5);
        player.snapTo(target.x, target.y - 1.62, target.z - 2.0, 0.0F, 0.0F);
        refusingEntities(helper, () -> RopeHanging.onSpan(level, player, bottles));
        check(helper, bottles.getCount() == 1 && hung(helper).isEmpty(), "refused on a rope between posts, not used up: " + bottles);
        RopeHanging.onSpan(level, player, bottles);
        check(helper, bottles.isEmpty() && hung(helper).size() == 1, "let be, it hangs there: " + bottles);
        level.getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    private static List<HungItemEntity> hung(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(HungItemEntity.class, helper.getBounds().inflate(2));
    }

    /** A rope let down further takes what hangs on it to its new end; refused there, it comes off and lies on the ground. */
    private static void comesOff(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = RopeTests.player(helper, 16);
        BlockPos end = new BlockPos(3, 6, 3);
        helper.setBlock(end.above(), Blocks.STONE);
        helper.setBlock(end, ModBlocks.THIN_ROPE.get());
        ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
        bottle.set(DataComponents.CUSTOM_NAME, Component.literal("Kept"));
        RopeHanging.underRope(level, player, helper.absolutePos(end), bottle);
        check(helper, hung(helper).size() == 1, "it hangs there");
        Consumer<EntityJoinLevelEvent> refuse = event -> {
            if (event.getEntity() instanceof HungItemEntity thing && helper.getBounds().inflate(2).contains(thing.position())) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, refuse);
        AfterTest.undo(helper, () -> NeoForge.EVENT_BUS.unregister(refuse));
        helper.setBlock(end.below(), ModBlocks.THIN_ROPE.get());
        helper.succeedWhen(() -> {
            List<ItemStack> lying = lying(helper);
            check(helper, hung(helper).isEmpty() && lying.size() == 1 && lying.getFirst().getHoverName().getString().equals("Kept"),
                    "come off, and lying there: " + hung(helper) + ", " + lying);
        });
    }

    private static List<ItemStack> lying(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(3)).stream().map(ItemEntity::getItem).toList();
    }

    private static int count(List<ItemStack> stacks, Item item) {
        return stacks.stream().filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    /** A wooden barrel of forty cobblestone and a bundle, or a Storage Barrel of three hundred cobblestone, to be made the next one. */
    private static void barrels(GameTestHelper helper, BlockPos wooden, BlockPos iron) {
        helper.setBlock(wooden, Blocks.BARREL);
        BarrelBlockEntity barrel = helper.getBlockEntity(wooden, BarrelBlockEntity.class);
        barrel.setItem(0, new ItemStack(Items.COBBLESTONE, 40));
        barrel.setItem(4, new ItemStack(Items.BUNDLE)); // no Storage Barrel's to hold
        helper.setBlock(iron, ModBlocks.IRON_STORAGE.get());
        ItemUtil.insertItemReturnRemaining(helper.getBlockEntity(iron, StorageBlockEntity.class).inventory(), new ItemStack(Items.COBBLESTONE, 300), false, null);
    }

    /** A Storage Upgrade where another mod lets no block be changed: not done, and the old barrel as full as it was. */
    private static void barrelStays(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        BlockPos wooden = new BlockPos(2, 2, 2);
        BlockPos iron = new BlockPos(4, 2, 2);
        barrels(helper, wooden, iron);
        boolean[] done = new boolean[2];
        unchangeable(helper, List.of(wooden, iron), () -> {
            done[0] = StorageUpgradeItem.upgrade(level, helper.absolutePos(wooden), ModBlocks.IRON_STORAGE.get(), player);
            done[1] = StorageUpgradeItem.upgrade(level, helper.absolutePos(iron), ModBlocks.GOLD_STORAGE.get(), player);
        });
        check(helper, !done[0] && !done[1], "neither is done, so neither upgrade is used up: " + done[0] + ", " + done[1]);
        BarrelBlockEntity barrel = helper.getBlockEntity(wooden, BarrelBlockEntity.class);
        check(helper, helper.getBlockState(wooden).is(Blocks.BARREL) && barrel.getItem(0).getCount() == 40 && barrel.getItem(4).is(Items.BUNDLE),
                "the wooden barrel holds what it held: " + barrel.getItem(0) + ", " + barrel.getItem(4));
        StorageBlockEntity storage = helper.getBlockEntity(iron, StorageBlockEntity.class);
        long held = storage.inventory().getAmountAsLong(0);
        check(helper, helper.getBlockState(iron).is(ModBlocks.IRON_STORAGE.get()) && storage.inventory().getResource(0).equals(ItemResource.of(Items.COBBLESTONE))
                && total(storage) == 300, "and the Iron one: " + held + " in its first slot, " + total(storage) + " in all");
        check(helper, lying(helper).isEmpty(), "nothing lies on the ground: " + lying(helper));
        check(helper, StorageUpgradeItem.upgrade(level, helper.absolutePos(wooden), ModBlocks.IRON_STORAGE.get(), player)
                && StorageUpgradeItem.upgrade(level, helper.absolutePos(iron), ModBlocks.GOLD_STORAGE.get(), player)
                && total(helper.getBlockEntity(wooden, StorageBlockEntity.class)) == 40 && total(helper.getBlockEntity(iron, StorageBlockEntity.class)) == 300,
                "let be, both are, with all they held");
        level.getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    private static long total(StorageBlockEntity storage) {
        long sum = 0;
        for (int slot = 0; slot < storage.inventory().size(); slot++) {
            sum += storage.inventory().getAmountAsLong(slot);
        }
        return sum;
    }

    /**
     * {@code doing} while another mod lets nothing be changed at {@code guarded}: what stood there stands again before whoever
     * changed it can look, its own block entity in it, as if {@code Level.setBlock} had done nothing.
     */
    private static void unchangeable(GameTestHelper helper, List<BlockPos> guarded, Runnable doing) {
        ServerLevel level = helper.getLevel();
        Map<BlockPos, BlockEntity> stood = guarded.stream().map(helper::absolutePos).collect(Collectors.toMap(at -> at, level::getBlockEntity));
        Consumer<BlockEvent.NeighborNotifyEvent> keep = event -> {
            BlockEntity was = event.getLevel() == level ? stood.get(event.getPos()) : null;
            if (was != null && level.getBlockState(event.getPos()) != was.getBlockState()) {
                level.setBlock(event.getPos(), was.getBlockState(), Block.UPDATE_CLIENTS);
                level.setBlockEntity(was);
            }
        };
        NeoForge.EVENT_BUS.addListener(BlockEvent.NeighborNotifyEvent.class, keep);
        try {
            doing.run();
        } finally {
            NeoForge.EVENT_BUS.unregister(keep);
        }
    }

    /** The new barrel taken away again as it is set, the old one gone with it: what it held lies there, and the upgrade is kept. */
    private static void barrelGone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        BlockPos wooden = new BlockPos(2, 2, 2);
        BlockPos iron = new BlockPos(4, 2, 2);
        barrels(helper, wooden, iron);
        Consumer<BlockEvent.NeighborNotifyEvent> undo = event -> {
            if (event.getLevel() == level && event.getState().getBlock() instanceof StorageBlock
                    && List.of(helper.absolutePos(wooden), helper.absolutePos(iron)).contains(event.getPos())) {
                level.setBlock(event.getPos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        };
        NeoForge.EVENT_BUS.addListener(BlockEvent.NeighborNotifyEvent.class, undo);
        boolean first;
        boolean second;
        try {
            first = StorageUpgradeItem.upgrade(level, helper.absolutePos(wooden), ModBlocks.IRON_STORAGE.get(), player);
            second = StorageUpgradeItem.upgrade(level, helper.absolutePos(iron), ModBlocks.GOLD_STORAGE.get(), player);
        } finally {
            NeoForge.EVENT_BUS.unregister(undo);
        }
        check(helper, !first && !second && helper.getBlockState(wooden).isAir() && helper.getBlockState(iron).isAir(), "neither is done: " + first + ", " + second);
        check(helper, count(lying(helper), Items.COBBLESTONE) == 340 && count(lying(helper), Items.BUNDLE) == 1,
                "all they held lies there: " + lying(helper));
        level.getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    /**
     * The old barrel set back in the new one's place as that is set down: it holds what it held, and nothing lies on the ground -
     * once, though the wooden one is given its cobblestone back by whoever sets it back as well.
     */
    private static void barrelSetBack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        BlockPos wooden = new BlockPos(2, 2, 2);
        BlockPos iron = new BlockPos(4, 2, 2);
        barrels(helper, wooden, iron);
        Consumer<BlockEvent.NeighborNotifyEvent> undo = event -> {
            if (event.getLevel() != level) {
                return;
            }
            if (event.getPos().equals(helper.absolutePos(wooden)) && event.getState().is(ModBlocks.IRON_STORAGE.get())) {
                level.setBlock(event.getPos(), Blocks.BARREL.defaultBlockState(), Block.UPDATE_CLIENTS);
                helper.getBlockEntity(wooden, BarrelBlockEntity.class).setItem(0, new ItemStack(Items.COBBLESTONE, 40));
            } else if (event.getPos().equals(helper.absolutePos(iron)) && event.getState().is(ModBlocks.GOLD_STORAGE.get())) {
                level.setBlock(event.getPos(), ModBlocks.IRON_STORAGE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        };
        NeoForge.EVENT_BUS.addListener(BlockEvent.NeighborNotifyEvent.class, undo);
        boolean first;
        boolean second;
        try {
            first = StorageUpgradeItem.upgrade(level, helper.absolutePos(wooden), ModBlocks.IRON_STORAGE.get(), player);
            second = StorageUpgradeItem.upgrade(level, helper.absolutePos(iron), ModBlocks.GOLD_STORAGE.get(), player);
        } finally {
            NeoForge.EVENT_BUS.unregister(undo);
        }
        check(helper, !first && !second && helper.getBlockState(wooden).is(Blocks.BARREL) && helper.getBlockState(iron).is(ModBlocks.IRON_STORAGE.get()),
                "neither is done: " + first + ", " + second);
        BarrelBlockEntity barrel = helper.getBlockEntity(wooden, BarrelBlockEntity.class);
        check(helper, barrel.countItem(Items.COBBLESTONE) == 40 && barrel.getItem(4).is(Items.BUNDLE) && barrel.countItem(Items.BUNDLE) == 1
                && total(helper.getBlockEntity(iron, StorageBlockEntity.class)) == 300, "each holds what it held: "
                + barrel.countItem(Items.COBBLESTONE) + ", " + barrel.getItem(4) + "; " + total(helper.getBlockEntity(iron, StorageBlockEntity.class)));
        check(helper, lying(helper).isEmpty(), "and nothing lies there: " + lying(helper));
        level.getServer().getPlayerList().remove(player);
        helper.succeed();
    }
}

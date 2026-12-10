package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import dev.nookworks.feature.Fireproofing;
import dev.nookworks.feature.JoinOverrides;
import dev.nookworks.feature.Lubrication;
import dev.nookworks.mobcapture.MobBottleItem;
import dev.nookworks.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** The second bug hunt of 2026-12-10, storage and logistics, items and vanilla hooks: what it mended. */
final class B4HuntTests {
    private B4HuntTests() {}

    static final String[] NEED_MOB_BOTTLE = {"b4_a_bottle_emptied_by_hand_stacks_with_new_ones",
            "b4_a_bottled_mob_forgets_the_lead_it_was_on"};

    static void register() {
        NookworksGameTests.test(NEED_MOB_BOTTLE[0], B4HuntTests::emptiedByHandStacks);
        NookworksGameTests.test(NEED_MOB_BOTTLE[1], B4HuntTests::forgetsTheLead);
        NookworksGameTests.test("b4_a_coated_log_stripped_keeps_its_coat", B4HuntTests::strippedKeepsItsCoat);
        NookworksGameTests.test("b4_an_oiled_copper_trapdoor_waxed_keeps_its_oil", B4HuntTests::waxedKeepsItsOil);
        NookworksGameTests.test("b4_copper_bars_waxed_keep_the_sides_set_by_hand", B4HuntTests::waxedKeepsItsSides);
    }

    /** {@code stack} used by {@code player} on the block at {@code pos} (relative), on its top, as a click with it is. */
    private static InteractionResult useOn(GameTestHelper helper, Player player, ItemStack stack, BlockPos pos) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos at = helper.absolutePos(pos);
        return stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false)));
    }

    /**
     * A log coated with Fireproof Coating and then stripped with an axe is the same log, its coat on it: NeoForge reports
     * any block an item's use sets as a block placed, and the coat went with that as if a new block had been put down - a
     * cabin's coated walls, stripped for their look, burned. A block really put down where a coated one stood (planks into
     * coated grass; a second slab on a coated slab, by hand) is new and uncoated, as before.
     */
    private static void strippedKeepsItsCoat(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos log = new BlockPos(2, 1, 2);
        helper.setBlock(log, Blocks.OAK_LOG);
        Fireproofing.coat(helper.getLevel(), helper.absolutePos(log));
        check(helper, useOn(helper, player, new ItemStack(Items.IRON_AXE), log).consumesAction(), "the axe strips the log");
        check(helper, helper.getBlockState(log).is(Blocks.STRIPPED_OAK_LOG), "stripped it is");
        check(helper, Fireproofing.isCoated(helper.getLevel(), helper.absolutePos(log)), "a coated log stripped is coated still");
        // the control: a block put down where a coated one stood is a new block
        BlockPos slab = new BlockPos(4, 1, 2);
        helper.setBlock(slab, Blocks.OAK_SLAB);
        Fireproofing.coat(helper.getLevel(), helper.absolutePos(slab));
        check(helper, useOn(helper, player, new ItemStack(Items.OAK_SLAB), slab).consumesAction(), "a second slab goes on the first");
        check(helper, helper.getBlockState(slab).getValue(SlabBlock.TYPE) == SlabType.DOUBLE, "a double slab now");
        check(helper, !Fireproofing.isCoated(helper.getLevel(), helper.absolutePos(slab)), "what is put down is new, and not coated");
        helper.succeed();
    }

    /** An oiled copper trapdoor waxed with honeycomb (or scraped with an axe) is the same trapdoor, and stays oiled. */
    private static void waxedKeepsItsOil(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos door = new BlockPos(2, 1, 2);
        helper.setBlock(door, Blocks.COPPER_TRAPDOOR.weathering().unaffected());
        Lubrication.lubricate(helper.getLevel(), helper.absolutePos(door));
        check(helper, useOn(helper, player, new ItemStack(Items.HONEYCOMB), door).consumesAction(), "the honeycomb waxes the trapdoor");
        check(helper, helper.getBlockState(door).is(Blocks.COPPER_TRAPDOOR.waxed().unaffected()), "waxed it is");
        check(helper, Lubrication.isLubricated(helper.getLevel(), helper.absolutePos(door)), "an oiled trapdoor waxed is oiled still");
        check(helper, useOn(helper, player, new ItemStack(Items.IRON_AXE), door).consumesAction(), "the axe takes the wax off");
        check(helper, Lubrication.isLubricated(helper.getLevel(), helper.absolutePos(door)), "and scraped, oiled still");
        helper.succeed();
    }

    /** Copper bars with a side the Wrench parted, waxed: the side stays parted, the next time a neighbour changes too. */
    private static void waxedKeepsItsSides(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos bars = new BlockPos(2, 1, 2);
        helper.setBlock(bars.east(), Blocks.STONE);
        BlockPos at = helper.absolutePos(bars);
        // shaped among its neighbours, as one set down by hand is
        helper.getLevel().setBlockAndUpdate(at, Block.updateFromNeighbourShapes(
                Blocks.COPPER_BARS.weathering().unaffected().defaultBlockState(), helper.getLevel(), at));
        Direction east = helper.getTestRotation().rotate(Direction.EAST);
        check(helper, JoinOverrides.joined(helper.getLevel().getBlockState(at), east), "the bars join the stone beside them");
        check(helper, !JoinOverrides.toggle(helper.getLevel(), at, helper.getLevel().getBlockState(at), east), "the Wrench parts that side");
        check(helper, !JoinOverrides.joined(helper.getLevel().getBlockState(at), east), "parted it is");
        check(helper, useOn(helper, player, new ItemStack(Items.HONEYCOMB), bars).consumesAction(), "the honeycomb waxes the bars");
        check(helper, helper.getBlockState(bars).is(Blocks.COPPER_BARS.waxed().unaffected()), "waxed they are");
        helper.setBlock(bars.west(), Blocks.STONE); // a neighbour changes: the bars are shaped again
        check(helper, JoinOverrides.joined(helper.getLevel().getBlockState(at), helper.getTestRotation().rotate(Direction.WEST)),
                "they join the new stone on the other side");
        check(helper, !JoinOverrides.joined(helper.getLevel().getBlockState(at), east), "and the side parted by hand is parted still");
        helper.succeed();
    }

    /** The filled bottle {@code player} carries, or an empty stack. */
    private static ItemStack filledBottle(ServerPlayer player) {
        for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
            if (MobBottleItem.captured(stack) != null) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    /**
     * A Mob Bottle whose mob was let out by a click on a block is an empty bottle like any other: it kept the dimension
     * its mob was bottled in (the pack's quests read it off a filled one), so it would not stack with the bottles never
     * used, nor with one used in another dimension.
     */
    private static void emptiedByHandStacks(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Pig pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(3, 1, 3));
        pig.setHealth(1.0F);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.MOB_BOTTLE.get()));
        check(helper, MobBottleItem.tryCapture(player, InteractionHand.MAIN_HAND, pig).consumesAction(), "the pig is caught");
        ItemStack bottle = player.getMainHandItem();
        check(helper, MobBottleItem.captured(bottle) == EntityTypes.PIG && MobBottleItem.bottledIn(bottle) != null,
                "the bottle in hand holds the pig, and says where it was bottled");
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
        BlockPos floor = helper.absolutePos(new BlockPos(1, 1, 1));
        check(helper, bottle.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false))).consumesAction(), "the pig is let out");
        check(helper, MobBottleItem.captured(bottle) == null, "the bottle is empty");
        check(helper, MobBottleItem.bottledIn(bottle) == null, "an empty bottle says nothing of where a mob was bottled");
        check(helper, ItemStack.isSameItemSameComponents(bottle, new ItemStack(ModItems.MOB_BOTTLE.get())),
                "and stacks with a bottle never used: " + bottle.getComponentsPatch());
        helper.succeed();
    }

    /**
     * A mob on a lead keeps near whatever holds the lead (vanilla gives it a home there, saved with it). Bottled, the lead
     * falls - but the bottle was filled before it fell, home and all: let out somewhere else, the mob kept to a few blocks
     * round where its fence post had been, or kept heading back there, for good.
     */
    private static void forgetsTheLead(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        helper.setBlock(new BlockPos(2, 1, 2), Blocks.OAK_FENCE);
        LeashFenceKnotEntity post = LeashFenceKnotEntity.getOrCreateKnot(helper.getLevel(), helper.absolutePos(new BlockPos(2, 1, 2)));
        Cow cow = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(3, 1, 3));
        cow.setHealth(1.0F);
        cow.setLeashedTo(post, true);
        helper.runAfterDelay(5, () -> {
            check(helper, cow.isLeashed() && cow.hasHome(), "tied to the post, the cow keeps near it (vanilla's home)");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.MOB_BOTTLE.get()));
            check(helper, MobBottleItem.tryCapture(player, InteractionHand.MAIN_HAND, cow).consumesAction(), "the cow is caught");
            ItemStack bottle = filledBottle(player);
            CompoundTag data = MobBottleItem.capturedData(bottle);
            check(helper, data != null, "the cow is in the bottle");
            check(helper, !data.contains("home_radius") && !data.contains("home_pos"), "the bottle holds no home by the post");
            Entity out = MobBottleItem.letOut(helper.getLevel(), bottle, helper.absolutePos(new BlockPos(5, 1, 5)));
            check(helper, out instanceof Mob mob && !mob.hasHome(), "let out, the cow is tied to no place");
            helper.succeed();
        });
    }
}

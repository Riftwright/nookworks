package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.List;

import dev.nookworks.carry.Carrying;
import dev.nookworks.label.LabelEntity;
import dev.nookworks.photo.Photo;
import dev.nookworks.photo.PhotoPrints;
import dev.nookworks.poster.PaintingFrames;
import dev.nookworks.poster.PosterEntity;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModItems;
import dev.nookworks.rope.HungItemEntity;
import dev.nookworks.rope.RopeHanging;
import dev.nookworks.rope.RopeKnotEntity;
import dev.nookworks.rope.TiedLoadEntity;
import dev.nookworks.rope.TiedLoads;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.Painting;
import net.minecraft.world.entity.decoration.PaintingVariants;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import dev.nookworks.port.core.EntityClicks;

/**
 * The bug hunt of 2026-12-10, part three (ropes, carried blocks, travel, posters): what a read of the whole part found.
 */
final class BugHunt3Tests {
    private BugHunt3Tests() {}

    static void register() {
        test("b3_frame_stays_on_with_something_in_the_main_hand", BugHunt3Tests::frameStaysOnWithAFullHand);
        test("b3_spawner_controller_is_tied_up_by_nothing", BugHunt3Tests::spawnerControllerStaysPut);
        test("b3_rope_pulled_up_goes_off_the_hand", BugHunt3Tests::ropePulledUpGoesOffTheHand);
        test("b3_hung_thing_taken_down_goes_off_the_hand", BugHunt3Tests::hungThingGoesOffTheHand);
        test("b3_load_untied_gives_its_rope_off_the_hand", BugHunt3Tests::untiedRopeGoesOffTheHand);
        test("b3_frame_taken_off_goes_off_the_hand", BugHunt3Tests::frameGoesOffTheHand);
        test("b3_labels_stay_on_reshaped_machines", BugHunt3Tests::labelsStayOnReshapedMachines);
        test("b3_held_click_leaves_the_lantern_hanging", BugHunt3Tests::heldClickLeavesTheLantern);
        test("b3_held_click_leaves_the_picked_vine_hanging", BugHunt3Tests::heldClickLeavesTheVine);
        test("b3_held_click_keeps_the_line_on_its_post", BugHunt3Tests::heldClickKeepsTheLine);
    }

    /**
     * A frame comes off a picture for a sneaking player's empty hand - the main hand. With something in it (a block to
     * build with, a sword) the click went on to the empty other hand, which took the frame off all the same: sneaking
     * beside a framed poster or painting with anything in hand pulled its frame into the inventory.
     */
    private static void frameStaysOnWithAFullHand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos wall = new BlockPos(2, 2, 3);
        helper.setBlock(wall, Blocks.STONE);
        var poster = new PosterEntity(level, helper.absolutePos(wall.north()), Direction.NORTH, PhotoPrints.id(42, new Photo.Size(1, 1)));
        check(helper, poster.survives(), "the print hangs on the wall");
        level.addFreshEntity(poster);
        poster.setFrame(new ItemStack(ModItems.BRASS_ITEM_FRAME.get()));
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 8));
        player.setShiftKeyDown(true);
        // the click as the game makes it: the main hand first, then - that one doing nothing - the other
        for (InteractionHand hand : InteractionHand.values()) {
            if (poster.interactAt(player, poster.position(), hand).consumesAction()) {
                break;
            }
        }
        check(helper, poster.frame().is(ModItems.BRASS_ITEM_FRAME.get()), "stone in hand, sneaking: the poster keeps its frame: " + poster.frame());
        check(helper, player.getInventory().countItem(ModItems.BRASS_ITEM_FRAME.get()) == 0, "and none came to the player");

        helper.setBlock(wall.above(2), Blocks.STONE);
        var kebab = level.registryAccess().lookupOrThrow(Registries.PAINTING_VARIANT).getOrThrow(PaintingVariants.KEBAB);
        var painting = new Painting(level, helper.absolutePos(wall.above(2).north()), Direction.NORTH, kebab);
        check(helper, painting.survives(), "the painting hangs on the wall");
        level.addFreshEntity(painting);
        PaintingFrames.setFrame(painting, new ItemStack(Items.ITEM_FRAME));
        for (InteractionHand hand : InteractionHand.values()) {
            if (EntityClicks.interactOn(player, painting, hand, Vec3.ZERO).consumesAction()) {
                break;
            }
        }
        check(helper, PaintingFrames.frame(painting).is(Items.ITEM_FRAME), "nor does the painting lose its: " + PaintingFrames.frame(painting));
        check(helper, player.getInventory().countItem(Items.ITEM_FRAME) == 0, "and none came to the player");

        // an empty main hand still takes each off, and a frame in the other hand still frames a bare picture
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        check(helper, poster.interactAt(player, poster.position(), InteractionHand.MAIN_HAND).consumesAction() && poster.frame().isEmpty(),
                "an empty hand, sneaking, takes the poster's frame off");
        player.getInventory().clearContent();
        check(helper, EntityClicks.interactOn(player, painting, InteractionHand.MAIN_HAND, Vec3.ZERO).consumesAction() && PaintingFrames.frame(painting).isEmpty(),
                "and the painting's");
        player.getInventory().clearContent();
        player.setShiftKeyDown(false);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.GLOW_ITEM_FRAME));
        check(helper, !poster.interactAt(player, poster.position(), InteractionHand.MAIN_HAND).consumesAction()
                && poster.interactAt(player, poster.position(), InteractionHand.OFF_HAND).consumesAction()
                && poster.frame().is(Items.GLOW_ITEM_FRAME), "a frame in the other hand frames it: " + poster.frame());
        helper.succeed();
    }

    /**
     * The Spawner Controller is its place, as its links and the Item Warps are (DECISIONS, "Tying blocks with rope and
     * hoisting them": kept off by {@code #c:relocation_not_supported}): no rope ties it up and no add-on's cart takes it.
     * Given a shape of its own (2026-12-06) it was put in {@code #nookworks:carriable} with the machines that had been
     * whole blocks - the tag that stands over the relocation one - and was carried from then on.
     */
    private static void spawnerControllerStaysPut(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 1;
        for (Block block : new Block[] {ModBlocks.SPAWNER_CONTROLLER.get(), ModBlocks.SPAWNER_LINK_SENDER.get(), ModBlocks.SPAWNER_LINK_RECEIVER.get()}) {
            BlockPos rel = new BlockPos(x, 1, 1);
            x += 2;
            helper.setBlock(rel, block);
            BlockState state = helper.getBlockState(rel);
            ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
            check(helper, TiedLoads.tie(level, helper.absolutePos(rel), player) == null && helper.getBlockState(rel).is(block),
                    block + " is not tied up, and stands where it stood: " + helper.getBlockState(rel));
            Carrying.Check asked = Carrying.check(level, helper.absolutePos(rel), null);
            check(helper, asked.why() == Carrying.Why.NOT_CARRIABLE && !Carrying.couldCarry(state), block + " is not carried: " + asked);
            check(helper, state.is(Tags.Blocks.RELOCATION_NOT_SUPPORTED) && !state.is(Carrying.CARRIABLE),
                    block + " is Create's to leave, and no carry's either");
        }
        helper.succeed();
    }

    // ---- what an empty hand takes goes off the hand ----
    //
    // An empty hand's click that hands something back - a length of rope pulled up, a thing taken down from a rope, the
    // rope off an untied load, a frame off a picture - put it in the first free slot, and that is the hand itself when
    // nothing lower is free. The same click again (a second click, or the button held a moment too long: the game
    // clicks again every four ticks) then used it where it had come from: the rope went down again, the bottle was hung
    // again, the chest tied again, the picture framed again. As berries taken off a Hook, a dish off a Plate and the
    // rest (TrayBlock.keepHandEmpty), they go to another free slot.

    private static ServerPlayer emptyHanded(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 aside = helper.absoluteVec(new Vec3(0.5, 8, 0.5));
        player.moveTo(aside.x, aside.y, aside.z);
        player.getAbilities().flying = true; // one falling to the void would hang the batch
        player.onUpdateAbilities();
        player.getInventory().clearContent();
        player.getInventory().selected = 0; // the first free slot is the hand
        return player;
    }

    /** A click on the block at {@code rel} with whatever the main hand holds, as the game sends it. */
    private static void click(GameTestHelper helper, ServerPlayer player, BlockPos rel, Direction face) {
        BlockPos at = helper.absolutePos(rel);
        player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at).add(Vec3.atLowerCornerOf(face.getNormal()).scale(0.5)), face, at, false));
    }

    /** A rope pulled up by an empty hand, twice: two lengths come up, the second click does not let the first down again. */
    private static void ropePulledUpGoesOffTheHand(GameTestHelper helper) {
        for (Block rope : new Block[] {ModBlocks.ROPE.get(), ModBlocks.THIN_ROPE.get()}) {
            int x = rope == ModBlocks.ROPE.get() ? 1 : 3;
            helper.setBlock(new BlockPos(x, 5, 2), Blocks.STONE);
            for (int y = 4; y >= 2; y--) {
                helper.setBlock(new BlockPos(x, y, 2), rope);
            }
            ServerPlayer player = emptyHanded(helper);
            click(helper, player, new BlockPos(x, 4, 2), Direction.NORTH);
            check(helper, helper.getBlockState(new BlockPos(x, 2, 2)).isAir() && player.getInventory().countItem(rope.asItem()) == 1,
                    rope + ": the bottom length pulled up, into the inventory");
            ItemStack inHand = player.getMainHandItem().copy();
            click(helper, player, new BlockPos(x, 4, 2), Direction.NORTH);
            check(helper, helper.getBlockState(new BlockPos(x, 3, 2)).isAir() && helper.getBlockState(new BlockPos(x, 2, 2)).isAir()
                    && player.getInventory().countItem(rope.asItem()) == 2, rope + ": the same click again pulls the next length up: "
                    + helper.getBlockState(new BlockPos(x, 3, 2)) + " " + helper.getBlockState(new BlockPos(x, 2, 2)));
            check(helper, inHand.isEmpty(), rope + ": the length pulled up went to another slot than the hand's: " + inHand);
        }
        helper.succeed();
    }

    /** A bottle taken down from a Thin Rope's end by an empty hand is not hung there again by the same click made twice. */
    private static void hungThingGoesOffTheHand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos end = new BlockPos(2, 4, 2);
        helper.setBlock(end.above(), Blocks.STONE);
        helper.setBlock(end, ModBlocks.THIN_ROPE.get());
        ServerPlayer player = emptyHanded(helper);
        check(helper, RopeHanging.underRope(level, player, helper.absolutePos(end), new ItemStack(Items.GLASS_BOTTLE)).consumesAction(),
                "a bottle hung from the rope's end");
        AABB under = new AABB(helper.absolutePos(end.below()));
        List<HungItemEntity> hung = level.getEntitiesOfClass(HungItemEntity.class, under);
        check(helper, hung.size() == 1, "it hangs there: " + hung);
        check(helper, EntityClicks.interactOn(player, hung.get(0), InteractionHand.MAIN_HAND, Vec3.ZERO).consumesAction() && hung.get(0).isRemoved()
                && player.getInventory().countItem(Items.GLASS_BOTTLE) == 1, "an empty hand takes it down, into the inventory");
        ItemStack inHand = player.getMainHandItem().copy();
        click(helper, player, end, Direction.NORTH); // the click again, the rope now under the crosshair
        check(helper, level.getEntitiesOfClass(HungItemEntity.class, under, h -> !h.isRemoved()).isEmpty()
                && player.getInventory().countItem(Items.GLASS_BOTTLE) == 1, "the same click again hangs nothing back");
        check(helper, inHand.isEmpty(), "the bottle went to another slot than the hand's: " + inHand);
        helper.succeed();
    }

    /** A load untied by a sneaking empty hand is not tied again by the same click made twice, with the rope it gave. */
    private static void untiedRopeGoesOffTheHand(GameTestHelper helper) {
        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, Blocks.CHEST);
        ServerPlayer player = emptyHanded(helper);
        player.setShiftKeyDown(true);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ROPE.get()));
        click(helper, player, rel, Direction.UP);
        TiedLoadEntity load = TiedLoads.at(helper.getLevel(), helper.absolutePos(rel));
        check(helper, load != null && player.getMainHandItem().isEmpty(), "tied with the one rope in hand");
        check(helper, EntityClicks.interactOn(player, load, InteractionHand.MAIN_HAND, Vec3.ZERO).consumesAction() && load.isRemoved()
                && helper.getBlockState(rel).is(Blocks.CHEST) && player.getInventory().countItem(ModItems.ROPE.get()) == 1,
                "sneaking, an empty hand unties it, the rope into the inventory");
        ItemStack inHand = player.getMainHandItem().copy();
        click(helper, player, rel, Direction.UP);
        check(helper, helper.getBlockState(rel).is(Blocks.CHEST) && TiedLoads.at(helper.getLevel(), helper.absolutePos(rel)) == null,
                "the same click again ties nothing: " + helper.getBlockState(rel));
        check(helper, inHand.isEmpty(), "the rope went to another slot than the hand's: " + inHand);
        helper.succeed();
    }

    /** A frame taken off a poster by a sneaking empty hand is not put back on by the same click made twice. */
    private static void frameGoesOffTheHand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos wall = new BlockPos(2, 2, 3);
        helper.setBlock(wall, Blocks.STONE);
        var poster = new PosterEntity(level, helper.absolutePos(wall.north()), Direction.NORTH, PhotoPrints.id(42, new Photo.Size(1, 1)));
        check(helper, poster.survives(), "the print hangs on the wall");
        level.addFreshEntity(poster);
        poster.setFrame(new ItemStack(ModItems.DARK_OAK_ITEM_FRAME.get()));
        ServerPlayer player = emptyHanded(helper);
        player.setShiftKeyDown(true);
        check(helper, EntityClicks.interactOn(player, poster, InteractionHand.MAIN_HAND, Vec3.ZERO).consumesAction() && poster.frame().isEmpty()
                && player.getInventory().countItem(ModItems.DARK_OAK_ITEM_FRAME.get()) == 1, "sneaking, an empty hand takes the frame off");
        ItemStack inHand = player.getMainHandItem().copy();
        EntityClicks.interactOn(player, poster, InteractionHand.MAIN_HAND, Vec3.ZERO);
        check(helper, poster.frame().isEmpty() && player.getInventory().countItem(ModItems.DARK_OAK_ITEM_FRAME.get()) == 1,
                "the same click again puts no frame back: " + poster.frame());
        check(helper, inHand.isEmpty(), "the frame went to another slot than the hand's: " + inHand);
        helper.succeed();
    }

    // ---- labels stuck before the machines were reshaped ----

    /**
     * A label stuck on a machine's face while the machine was a whole block (before 1.12.0) stays when the machine has a
     * shape of its own: it goes back onto the face that is there now, a pixel or two in, where it came off and dropped as
     * the world loaded. One whose block is taken away still comes off.
     */
    private static void labelsStayOnReshapedMachines(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Block[] machines = {ModBlocks.DISTILLATION_COLUMN.get(), ModBlocks.CONDENSER.get(), ModBlocks.STIRRING_TANK.get(),
                ModBlocks.DISTILLER.get(), ModBlocks.WATER_PUMP.get()};
        BlockPos[] places = {new BlockPos(1, 1, 1), new BlockPos(3, 1, 1), new BlockPos(5, 1, 1), new BlockPos(1, 1, 4), new BlockPos(4, 1, 4)};
        List<LabelEntity> labels = new java.util.ArrayList<>();
        for (int i = 0; i < machines.length; i++) {
            helper.setBlock(places[i], machines[i]);
            for (int up : new int[] {-4, 4}) {
                // as it was saved: on the block's own square, nothing sunk
                LabelEntity label = new LabelEntity(level, helper.absolutePos(places[i]), Direction.NORTH, new ItemStack(Items.IRON_INGOT), 0, up, 0);
                level.addFreshEntity(label);
                labels.add(label);
            }
        }
        helper.runAfterDelay(12, () -> {
            for (int i = 0; i < labels.size(); i++) {
                LabelEntity label = labels.get(i);
                check(helper, !label.isRemoved() && label.survives(), "the label " + (i % 2 == 0 ? "low" : "high") + " on " + machines[i / 2]
                        + " stays: removed " + label.isRemoved());
            }
            check(helper, level.getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(new BlockPos(3, 1, 3))).inflate(6)).isEmpty(),
                    "and none dropped");
            helper.setBlock(places[0], Blocks.AIR);
            helper.runAfterDelay(8, () -> {
                check(helper, labels.get(0).isRemoved() && labels.get(1).isRemoved(), "its machine taken away, a label still comes off");
                check(helper, !labels.get(2).isRemoved(), "the next machine's stays");
                helper.succeed();
            });
        });
    }

    // ---- a button held is one click ----
    //
    // The game clicks again every four ticks while the button is held. Where the first click changes what the next one
    // means, a press a moment too long did both: a hung lantern put out and then taken down, a vine's berries picked and
    // then the vine taken down, a line tied on a post and then let go. The click that follows within a held button's
    // beat does nothing more (rope.HeldClick); a click made anew, the button let go between, does what it always did.

    private static HungItemEntity hungUnderRope(GameTestHelper helper, ServerPlayer player, ItemStack what) {
        ServerLevel level = helper.getLevel();
        BlockPos end = new BlockPos(2, 4, 2);
        helper.setBlock(end.above(), Blocks.STONE);
        helper.setBlock(end, ModBlocks.THIN_ROPE.get());
        check(helper, RopeHanging.underRope(level, player, helper.absolutePos(end), what).consumesAction(), "hung from the rope's end");
        List<HungItemEntity> hung = level.getEntitiesOfClass(HungItemEntity.class, new AABB(helper.absolutePos(end.below())).inflate(0.5, 1.5, 0.5));
        check(helper, hung.size() == 1, "it hangs there: " + hung);
        return hung.get(0);
    }

    /**
     * The player with both hands empty again: a mod may give a player joining for the first time something (Apotheosis
     * its book), which lands in the hand a moment after the player was emptied.
     */
    private static ServerPlayer bare(ServerPlayer player) {
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        return player;
    }

    private static void heldClickLeavesTheLantern(GameTestHelper helper) {
        ServerPlayer player = emptyHanded(helper);
        HungItemEntity lantern = hungUnderRope(helper, player, new ItemStack(Items.LANTERN));
        player.setShiftKeyDown(true);
        check(helper, EntityClicks.interactOn(bare(player), lantern, InteractionHand.MAIN_HAND, Vec3.ZERO).consumesAction() && !lantern.isRemoved()
                && !lantern.item().is(Items.LANTERN), "sneaking, an empty hand puts it out: " + lantern.item());
        helper.runAfterDelay(4, () -> {
            EntityClicks.interactOn(bare(player), lantern, InteractionHand.MAIN_HAND, Vec3.ZERO);
            check(helper, !lantern.isRemoved(), "the button still held, the click four ticks on leaves it hanging");
            helper.runAfterDelay(4, () -> {
                EntityClicks.interactOn(bare(player), lantern, InteractionHand.MAIN_HAND, Vec3.ZERO);
                check(helper, !lantern.isRemoved(), "and the one after");
                helper.runAfterDelay(12, () -> {
                    EntityClicks.interactOn(bare(player), lantern, InteractionHand.MAIN_HAND, Vec3.ZERO);
                    check(helper, lantern.isRemoved() && player.getInventory().countItem(lantern.item().getItem()) == 1,
                            "a click made anew takes the unlit lantern down");
                    helper.succeed();
                });
            });
        });
    }

    private static void heldClickLeavesTheVine(GameTestHelper helper) {
        ServerPlayer player = emptyHanded(helper);
        HungItemEntity vine = hungUnderRope(helper, player, new ItemStack(Items.GLOW_BERRIES));
        vine.setVineBerries(0, true);
        Vec3 at = new Vec3(0, vine.getBbHeight() - 0.2, 0);
        check(helper, EntityClicks.interactOn(bare(player), vine, InteractionHand.MAIN_HAND, at).consumesAction() && !vine.isRemoved() && !vine.vineBerries(0),
                "an empty hand picks its berries");
        helper.runAfterDelay(4, () -> {
            EntityClicks.interactOn(bare(player), vine, InteractionHand.MAIN_HAND, at);
            check(helper, !vine.isRemoved(), "the button still held, the click four ticks on leaves the vine hanging");
            helper.runAfterDelay(4, () -> {
                EntityClicks.interactOn(bare(player), vine, InteractionHand.MAIN_HAND, at);
                check(helper, !vine.isRemoved(), "and the one after");
                helper.runAfterDelay(12, () -> {
                    EntityClicks.interactOn(bare(player), vine, InteractionHand.MAIN_HAND, at);
                    check(helper, vine.isRemoved(), "a click made anew takes the bare vine down");
                    helper.succeed();
                });
            });
        });
    }

    private static void heldClickKeepsTheLine(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos a = new BlockPos(1, 1, 2);
        BlockPos b = new BlockPos(4, 1, 2);
        helper.setBlock(a, Blocks.OAK_FENCE);
        helper.setBlock(b, Blocks.OAK_FENCE);
        ServerPlayer player = emptyHanded(helper);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.THIN_ROPE.get(), 8));
        click(helper, player, a, Direction.NORTH);
        check(helper, RopeKnotEntity.heldBy(level, player) != null, "tied on, the end in hand");
        helper.runAfterDelay(4, () -> {
            click(helper, player, a, Direction.NORTH);
            check(helper, RopeKnotEntity.heldBy(level, player) != null, "the button still held, the click four ticks on does not let it go");
            helper.runAfterDelay(4, () -> {
                click(helper, player, a, Direction.NORTH);
                check(helper, RopeKnotEntity.heldBy(level, player) != null, "nor the one after");
                helper.runAfterDelay(12, () -> {
                    click(helper, player, b, Direction.NORTH);
                    RopeKnotEntity knot = RopeKnotEntity.at(level, helper.absolutePos(a));
                    check(helper, knot != null && knot.ties(helper.absolutePos(b)) && RopeKnotEntity.heldBy(level, player) == null,
                            "a click on the next post ties it off");
                    helper.runAfterDelay(4, () -> {
                        click(helper, player, b, Direction.NORTH);
                        check(helper, RopeKnotEntity.heldBy(level, player) == null, "the button still held there starts no new line");
                        helper.runAfterDelay(12, () -> {
                            click(helper, player, b, Direction.NORTH);
                            check(helper, RopeKnotEntity.heldBy(level, player) != null, "a click made anew starts one");
                            click(helper, player, b, Direction.NORTH);
                            check(helper, RopeKnotEntity.heldBy(level, player) == null, "and a quick second click lets it go, as before");
                            helper.succeed();
                        });
                    });
                });
            });
        });
    }
}

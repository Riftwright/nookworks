package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.mojang.logging.LogUtils;

import dev.nookworks.feature.BehindFrames;
import dev.nookworks.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;

/**
 * A chest opened through the item frame or the sign on its front (the user, 2026-12-29): which click is meant for what is
 * behind, that the server opens it for the click made of it, and that nothing with a screen is left out.
 */
final class BehindFramesTests {
    private static final BlockPos AT = new BlockPos(3, 2, 3);

    private BehindFramesTests() {}

    static void register() {
        test("behind_frames_a_framed_chest_opens", BehindFramesTests::framedChest);
        test("behind_frames_what_the_frame_keeps", BehindFramesTests::framesOwn);
        test("behind_frames_a_signed_chest_opens", BehindFramesTests::signedChest);
        test("behind_frames_a_sign_is_reached_with_a_shield", BehindFramesTests::signWithShield);
        test("behind_frames_a_frame_is_not_reached_through_a_mob", BehindFramesTests::pastMob);
        test("behind_frames_knows_every_screen", 200, BehindFramesTests::everyScreen);
    }

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 spot = Vec3.atBottomCenterOf(helper.absolutePos(AT.north(2)));
        player.snapTo(spot.x, spot.y, spot.z, 0, 0);
        player.setYHeadRot(0); // a new mob's head is up to 6 degrees aside, and it is the head that looks: four blocks off, past the frame one time in seven
        return player;
    }

    private static ItemFrame frame(GameTestHelper helper, EntityType<? extends ItemFrame> type, Item item, Direction face) {
        ItemFrame frame = new ItemFrame(type, helper.getLevel(), helper.absolutePos(AT.relative(face)), face);
        if (type != EntityTypes.ITEM_FRAME && type != EntityTypes.GLOW_ITEM_FRAME) {
            frame = new dev.nookworks.poster.NookItemFrame(type, helper.getLevel(), helper.absolutePos(AT.relative(face)), face);
        }
        frame.setItem(new ItemStack(item), false);
        helper.getLevel().addFreshEntity(frame);
        return frame;
    }

    private static BlockHitResult behind(ServerPlayer player, ItemFrame frame) {
        return BehindFrames.behindFrame(player, frame, frame.position().add(0.1, 0.2, 0));
    }

    /** Each frame, with a thing in it, on a chest's front and on its top: the click is the chest's, and opens it. */
    private static void framedChest(GameTestHelper helper) {
        helper.setBlock(AT, Blocks.CHEST);
        ServerPlayer player = player(helper);
        List<EntityType<? extends ItemFrame>> types = List.of(EntityTypes.ITEM_FRAME, EntityTypes.GLOW_ITEM_FRAME, ModEntities.DARK_OAK_ITEM_FRAME.get(),
                ModEntities.DARK_OAK_GLOW_ITEM_FRAME.get(), ModEntities.BRASS_ITEM_FRAME.get(), ModEntities.BRASS_GLOW_ITEM_FRAME.get());
        BlockPos chest = helper.absolutePos(AT);
        for (var type : types) {
            for (Direction face : List.of(Direction.NORTH, Direction.UP, Direction.EAST)) {
                ItemFrame frame = frame(helper, type, Items.DIAMOND, face);
                for (ItemStack held : List.of(ItemStack.EMPTY, new ItemStack(Items.STONE, 3))) {
                    player.setItemInHand(InteractionHand.MAIN_HAND, held);
                    String what = type + " facing " + face + ", " + held + " in hand: ";
                    BlockHitResult hit = behind(player, frame);
                    check(helper, hit != null && hit.getBlockPos().equals(chest) && hit.getDirection() == face, what + "aimed at " + hit);
                    double out = hit.getLocation().subtract(Vec3.atCenterOf(chest)).get(face.getAxis()) * face.getAxisDirection().getStep();
                    check(helper, Math.abs(out - 0.5) < 1.0E-6, what + "on the chest's face, " + out);
                    player.gameMode.useItemOn(player, helper.getLevel(), held, InteractionHand.MAIN_HAND, hit);
                    check(helper, player.containerMenu instanceof ChestMenu, what + "the chest opens: " + player.containerMenu);
                    player.closeContainer();
                }
                check(helper, frame.getRotation() == 0 && frame.getItem().is(Items.DIAMOND), type + ": the diamond is as it was");
                frame.discard();
            }
        }
        helper.succeed();
    }

    /** Sneaking, putting something in, a map, and a frame on what does not open: the frame's own. */
    private static void framesOwn(GameTestHelper helper) {
        helper.setBlock(AT, Blocks.CHEST);
        ServerPlayer player = player(helper);
        ItemFrame full = frame(helper, ModEntities.BRASS_ITEM_FRAME.get(), Items.DIAMOND, Direction.NORTH);
        check(helper, behind(player, full) != null, "the control: the chest's");
        player.setShiftKeyDown(true);
        check(helper, behind(player, full) == null, "sneaking, the diamond is turned");
        player.setShiftKeyDown(false);
        ItemStack map = new ItemStack(Items.FILLED_MAP);
        map.set(DataComponents.MAP_ID, new MapId(0));
        full.setItem(map, false);
        check(helper, full.hasFramedMap() && behind(player, full) == null, "a map covers the chest");
        full.setItem(new ItemStack(Items.DIAMOND), false);
        helper.setBlock(AT, Blocks.STONE);
        check(helper, behind(player, full) == null, "stone does not open");
        helper.setBlock(AT, Blocks.CHEST);
        full.discard();

        ItemFrame empty = frame(helper, EntityTypes.ITEM_FRAME, Items.AIR, Direction.NORTH);
        check(helper, behind(player, empty) != null, "an empty frame, nothing in hand: the chest's");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND));
        check(helper, behind(player, empty) == null, "an empty frame takes what is in hand");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TORCH));
        check(helper, behind(player, empty) == null, "and in the other hand");
        empty.discard();
        helper.succeed();
    }

    /** Four blocks off, a frame on a chest is looked for again where the game's pick is a miss: not past a mob who stands between, which is why it is one. */
    private static void pastMob(GameTestHelper helper) {
        helper.setBlock(AT.south(2), Blocks.CHEST);
        ItemFrame frame = new ItemFrame(EntityTypes.ITEM_FRAME, helper.getLevel(), helper.absolutePos(AT.south()), Direction.NORTH);
        frame.setItem(new ItemStack(Items.DIAMOND), false);
        helper.getLevel().addFreshEntity(frame);
        ServerPlayer player = player(helper);
        Vec3 spot = frame.position().add(0, -player.getEyeHeight(), -4.0);
        player.snapTo(spot.x, spot.y, spot.z, 0, 0);
        var hit = BehindFrames.hungInBlockReach(player);
        check(helper, hit != null && hit.getEntity() == frame, "the frame, with nothing between: " + hit);
        var mob = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, AT);
        mob.snapTo(spot.x, spot.y, spot.z + 3.3, 0, 0);
        check(helper, BehindFrames.hungInBlockReach(player) == null, "somebody stands between");
        mob.snapTo(spot.x + 2.0, spot.y, spot.z + 3.3, 0, 0);
        check(helper, BehindFrames.hungInBlockReach(player) != null, "and steps aside");
        helper.succeed();
    }

    private static SignBlockEntity sign(GameTestHelper helper) {
        helper.setBlock(AT.north(), Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.NORTH));
        return helper.getBlockEntity(AT.north(), SignBlockEntity.class);
    }

    private static BlockHitResult signHit(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(AT.north());
        return new BlockHitResult(Vec3.atCenterOf(at).add(0, 0, 0.4), Direction.NORTH, at, false);
    }

    /** A sign on a chest's front: the chest's, but sneaking, with dye for it, or where the sign has a command of its own. */
    private static void signedChest(GameTestHelper helper) {
        helper.setBlock(AT, Blocks.CHEST);
        ServerPlayer player = player(helper);
        SignBlockEntity sign = sign(helper);
        BlockHitResult at = signHit(helper);
        BlockHitResult hit = BehindFrames.behindSign(player, InteractionHand.MAIN_HAND, at);
        check(helper, hit != null && hit.getBlockPos().equals(helper.absolutePos(AT)) && hit.getDirection() == Direction.NORTH, "aimed at " + hit);
        player.gameMode.useItemOn(player, helper.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
        check(helper, player.containerMenu instanceof ChestMenu, "the chest opens: " + player.containerMenu);
        player.closeContainer();

        for (Item forSigns : List.of(Items.GLOW_INK_SAC, Items.HONEYCOMB)) {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(forSigns));
            check(helper, BehindFrames.behindSign(player, InteractionHand.MAIN_HAND, at) == null, forSigns + " goes on the sign");
        }
        for (boolean waxed : new boolean[] {false, true}) { // the signs of a map older than 1.20 are not waxed, and run theirs too
            for (ClickEvent does : List.of(new ClickEvent.RunCommand("say go"), new ClickEvent.Custom(dev.nookworks.Nookworks.id("go"), java.util.Optional.empty()),
                    new ClickEvent.SuggestCommand("say go"))) {
                sign.setWaxed(waxed);
                sign.updateText(text -> {
                    var changed = text.asMutable();
                    changed.setLine(0, Component.literal("go").withStyle(style -> style.withClickEvent(does)));
                    return changed.asImmutable();
                }, SignTextSlot.FRONT);
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                check(helper, (BehindFrames.behindSign(player, InteractionHand.MAIN_HAND, at) == null) == !(does instanceof ClickEvent.SuggestCommand),
                        "a sign that does something does it, " + does + (waxed ? ", waxed" : ", not waxed"));
            }
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.HONEYCOMB));
        check(helper, BehindFrames.behindSign(player, InteractionHand.MAIN_HAND, at) != null, "a waxed sign takes no more of it: the chest's");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setShiftKeyDown(true);
        check(helper, BehindFrames.behindSign(player, InteractionHand.MAIN_HAND, at) == null, "sneaking: the sign's");
        player.setShiftKeyDown(false);

        sign(helper);
        helper.setBlock(AT, Blocks.STONE);
        check(helper, BehindFrames.behindSign(player, InteractionHand.MAIN_HAND, at) == null, "a sign on stone: the sign's");
        BlockHitResult stone = new BlockHitResult(Vec3.atCenterOf(helper.absolutePos(AT)), Direction.UP, helper.absolutePos(AT), false);
        check(helper, BehindFrames.behindSign(player, InteractionHand.MAIN_HAND, stone) == null, "stone is no sign");
        helper.succeed();
    }

    /** Sneaking with a shield in the other hand, a sign on a chest is written on; one on stone is left to vanilla's rule. */
    private static void signWithShield(GameTestHelper helper) {
        helper.setBlock(AT, Blocks.CHEST);
        ServerPlayer player = player(helper);
        sign(helper);
        BlockHitResult at = signHit(helper);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
        player.setShiftKeyDown(true);
        check(helper, CommonHooks.onRightClickBlock(player, InteractionHand.MAIN_HAND, at.getBlockPos(), at).getUseBlock().isTrue(), "the sign on a chest");
        BehindFrames.set(player.getUUID(), false);
        check(helper, CommonHooks.onRightClickBlock(player, InteractionHand.MAIN_HAND, at.getBlockPos(), at).getUseBlock().isDefault(), "switched off by this player");
        BehindFrames.set(player.getUUID(), true);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE));
        check(helper, CommonHooks.onRightClickBlock(player, InteractionHand.MAIN_HAND, at.getBlockPos(), at).getUseBlock().isDefault(), "with a block in hand");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.setBlock(AT, Blocks.STONE);
        sign(helper);
        check(helper, CommonHooks.onRightClickBlock(player, InteractionHand.MAIN_HAND, at.getBlockPos(), at).getUseBlock().isDefault(), "the sign on stone");
        player.setShiftKeyDown(false);
        helper.succeed();
    }

    /** Takes a player away, or needs a place made for it: not clicked here. */
    private static final Set<String> NOT_CLICKED = Set.of("nookworks:if_mirror", "nookworks:dock_a_daemon_door", "minecraft:dragon_egg");

    /**
     * Every block of vanilla's and ours set down and clicked with an empty hand: whatever opened a screen, a frame on it
     * is reached through. A new block whose screen is not told by its block entity or its menu goes into the tag.
     */
    private static void everyScreen(GameTestHelper helper) {
        ServerPlayer player = MenuFuzzTests.player(helper, AT.north(2)); // opens a screen with no client to tell
        BlockPos at = helper.absolutePos(AT);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(at).relative(Direction.NORTH, 0.5), Direction.NORTH, at, false);
        List<String> missed = new ArrayList<>();
        List<String> silent = new ArrayList<>();
        int screens = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            var id = BuiltInRegistries.BLOCK.getKey(block);
            if (!Set.of("minecraft", "nookworks").contains(id.getNamespace()) || NOT_CLICKED.contains(id.toString())) {
                continue;
            }
            helper.getLevel().setBlock(at, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            if (!helper.getLevel().getBlockState(at).is(block)) {
                continue;
            }
            boolean told = BehindFrames.opens(helper.getLevel(), at);
            helper.getLevel().getBlockState(at).useWithoutItem(helper.getLevel(), player, hit);
            boolean opened = player.containerMenu != player.inventoryMenu;
            if (opened) {
                screens++;
                player.doCloseContainer();
            }
            if (opened != told) {
                (opened ? missed : silent).add(id.toString());
            }
            helper.getLevel().setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        LogUtils.getLogger().info("behind frames: {} screens; told to open but did not, set down alone: {}", screens, silent);
        check(helper, missed.isEmpty(), "open a screen, and a frame on them is not reached through: " + missed);
        check(helper, screens >= 60, "screens opened: " + screens);
        helper.succeed();
    }
}

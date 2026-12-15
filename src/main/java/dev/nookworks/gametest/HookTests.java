package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.nookworks.decor.Lanterns;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModRope;
import dev.nookworks.rope.HookBlock;
import dev.nookworks.rope.HookBlock.Sprig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Lanterns on a Hook: what hangs, what it gives off and gives back, and putting it out and lighting it where it hangs.
 * The rope and the berries on one are in {@link RopeTests}.
 */
final class HookTests {
    static void register() {
        NookworksGameTests.test("hook_takes_every_lantern", HookTests::everyLantern);
        NookworksGameTests.test("hook_is_drawn_with_whatever_hangs", HookTests::drawnWithWhateverHangs);
        NookworksGameTests.test("hook_lantern_is_put_out_and_lit", 60, HookTests::putOutAndLit);
        NookworksGameTests.test("hook_lantern_is_lit_by_a_dispenser", 60, HookTests::litByADispenser);
        NookworksGameTests.test("hook_lantern_is_not_for_an_adventurer", HookTests::notForAnAdventurer);
    }

    private static final BlockPos WALL = new BlockPos(2, 3, 2);
    private static final BlockPos CEILING = new BlockPos(5, 3, 2);

    /** A bare hook on a wall at {@link #WALL}, pointing east, and one under a ceiling at {@link #CEILING}. */
    private static void hooks(GameTestHelper helper) {
        helper.setBlock(WALL.west(), Blocks.STONE);
        helper.setBlock(WALL, ModRope.HOOK.get().defaultBlockState().setValue(HookBlock.FACE, AttachFace.WALL)
                .setValue(HookBlock.FACING, Direction.EAST));
        helper.setBlock(CEILING.above(), Blocks.STONE);
        helper.setBlock(CEILING, ModRope.HOOK.get().defaultBlockState().setValue(HookBlock.FACE, AttachFace.CEILING)
                .setValue(HookBlock.FACING, Direction.NORTH));
    }

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(3.5, 2, 4.5));
        player.snapTo(near.x, near.y, near.z);
        player.getAbilities().flying = true; // one falling to the void would hang the batch
        player.onUpdateAbilities();
        player.getInventory().clearContent();
        player.getInventory().setSelectedSlot(0);
        return player;
    }

    private static InteractionResult click(GameTestHelper helper, ServerPlayer player, BlockPos rel, InteractionHand hand) {
        BlockPos at = helper.absolutePos(rel);
        return player.gameMode.useItemOn(player, helper.getLevel(), player.getItemInHand(hand), hand,
                new BlockHitResult(Vec3.atCenterOf(at), Direction.SOUTH, at, false));
    }

    /** A click of the use button as the game makes it: the main hand, and the off hand when the main one did nothing. */
    private static void press(GameTestHelper helper, ServerPlayer player, BlockPos rel) {
        if (!click(helper, player, rel, InteractionHand.MAIN_HAND).consumesAction()) {
            click(helper, player, rel, InteractionHand.OFF_HAND);
        }
    }

    private static Sprig hung(GameTestHelper helper, BlockPos rel) {
        return helper.getBlockState(rel).getValue(HookBlock.SPRIG);
    }

    /**
     * Every lantern there is - whatever is in #minecraft:lanterns, so one Minecraft adds is not forgotten here - hangs on
     * a hook on a wall and under a ceiling, gives the light its own block gives, drops with the hook, and comes off into
     * an empty hand's inventory as it was.
     */
    private static void everyLantern(GameTestHelper helper) {
        List<Item> lanterns = BuiltInRegistries.ITEM.stream().filter(item -> new ItemStack(item).is(BlockItemTags.LANTERNS.item())).toList();
        check(helper, lanterns.size() >= 20 && Arrays.stream(Sprig.values()).filter(Sprig::isLantern).count() == 20
                && lanterns.containsAll(Arrays.stream(Sprig.values()).filter(Sprig::isLantern).map(Sprig::item).toList()),
                "twenty lanterns, ten lit and ten gone out: " + lanterns);
        hooks(helper);
        ServerPlayer player = player(helper);
        for (Item lantern : lanterns) {
            Block block = ((BlockItem) lantern).getBlock();
            if (!(block instanceof LanternBlock) || !List.of("minecraft", "nookworks").contains(BuiltInRegistries.ITEM.getKey(lantern).getNamespace())) {
                continue; // another mod's lantern is set down by a hook as it is anywhere
            }
            for (BlockPos hook : List.of(WALL, CEILING)) {
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(lantern, 2));
                click(helper, player, hook, InteractionHand.MAIN_HAND);
                BlockState state = helper.getBlockState(hook);
                check(helper, state.getValue(HookBlock.SPRIG).item() == lantern && player.getMainHandItem().getCount() == 1,
                        lantern + " hangs on it: " + state);
                check(helper, state.getLightEmission() == block.defaultBlockState().getLightEmission(), lantern + " gives its own light: " + state.getLightEmission());
                check(helper, state.getCollisionShape(helper.getLevel(), helper.absolutePos(hook)).isEmpty(), "and there is nothing to walk into");
                List<ItemStack> drops = Block.getDrops(state, helper.getLevel(), helper.absolutePos(hook), null, null, ItemStack.EMPTY);
                check(helper, drops.size() == 2 && drops.stream().anyMatch(s -> s.is(ModRope.HOOK_ITEM.get())) && drops.stream().anyMatch(s -> s.is(lantern)),
                        "broken, it drops the hook and the lantern: " + drops);
                player.getInventory().clearContent();
                click(helper, player, hook, InteractionHand.MAIN_HAND);
                check(helper, hung(helper, hook) == Sprig.NONE && player.getInventory().countItem(lantern) == 1 && player.getMainHandItem().isEmpty(),
                        "an empty hand takes it off, not into the hand: " + helper.getBlockState(hook));
                player.getInventory().clearContent();
            }
        }
        // one thing at a time: a lantern is not hung over the berries, and the berries stay
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLOW_BERRIES));
        click(helper, player, WALL, InteractionHand.MAIN_HAND);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LANTERN));
        click(helper, player, WALL, InteractionHand.MAIN_HAND);
        check(helper, hung(helper, WALL) == Sprig.GLOW_BERRIES, "the berries stay: " + helper.getBlockState(WALL));
        helper.succeed();
    }

    /** Each way a hook is and whatever hangs on it, the blockstate file draws something - and cold glass only on what is out. */
    private static void drawnWithWhateverHangs(GameTestHelper helper) {
        try (var in = HookTests.class.getResourceAsStream("/assets/nookworks/blockstates/hook.json")) {
            var parts = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("multipart");
            for (BlockState state : ModRope.HOOK.get().getStateDefinition().getPossibleStates()) {
                int hooks = 0;
                int glass = 0;
                for (JsonElement part : parts) {
                    JsonObject when = part.getAsJsonObject().getAsJsonObject("when");
                    if (when.get("face").getAsString().equals(state.getValue(HookBlock.FACE).getSerializedName())
                            && when.get("facing").getAsString().equals(state.getValue(HookBlock.FACING).getSerializedName())
                            && List.of(when.get("sprig").getAsString().split("\\|")).contains(state.getValue(HookBlock.SPRIG).getSerializedName())) {
                        boolean soot = part.getAsJsonObject().getAsJsonObject("apply").get("model").getAsString().contains("_soot");
                        hooks += soot ? 0 : 1;
                        glass += soot ? 1 : 0;
                    }
                }
                boolean out = state.getValue(HookBlock.SPRIG).getSerializedName().startsWith("unlit_");
                check(helper, hooks == 1 && glass == (out ? 1 : 0), state + " is drawn once: " + hooks + " and " + glass);
            }
        } catch (IOException e) {
            throw new IllegalStateException("cannot read the hook's blockstates", e);
        }
        helper.succeed();
    }

    /**
     * Sneaking with an empty hand puts the lantern out where it hangs, its weathering and wax kept, and the button held on
     * does not take it off; flint and steel lights it, worn once, from the off hand too. A spectator does neither.
     */
    private static void putOutAndLit(GameTestHelper helper) {
        for (Sprig sprig : Sprig.values()) {
            BlockState state = ModRope.HOOK.get().defaultBlockState().setValue(HookBlock.WATERLOGGED, true).setValue(HookBlock.SPRIG, sprig);
            BlockState out = HookBlock.withLantern(state, Lanterns::unlit);
            BlockState lit = HookBlock.withLantern(state, Lanterns::lit);
            boolean unlit = sprig.getSerializedName().startsWith("unlit_");
            check(helper, (out != null) == (sprig.isLantern() && !unlit) && (lit != null) == unlit, sprig + " is put out or lit: " + out + ", " + lit);
            check(helper, out == null || out.getValue(HookBlock.SPRIG).getSerializedName().equals("unlit_" + sprig.getSerializedName())
                    && out.getValue(HookBlock.WATERLOGGED) && HookBlock.withLantern(out, Lanterns::lit) == state, sprig + " out and back: " + out);
        }
        hooks(helper);
        helper.setBlock(WALL, helper.getBlockState(WALL).setValue(HookBlock.SPRIG, Sprig.WAXED_EXPOSED_COPPER_LANTERN));
        ServerPlayer player = player(helper);
        player.setShiftKeyDown(true);
        player.setGameMode(GameType.SPECTATOR);
        press(helper, player, WALL);
        check(helper, hung(helper, WALL) == Sprig.WAXED_EXPOSED_COPPER_LANTERN, "a spectator does not put it out");
        player.setGameMode(GameType.SURVIVAL);
        press(helper, player, WALL);
        check(helper, hung(helper, WALL) == Sprig.UNLIT_WAXED_EXPOSED_COPPER_LANTERN && helper.getBlockState(WALL).getLightEmission() == 0,
                "sneaking, an empty hand puts it out: " + helper.getBlockState(WALL));
        helper.runAfterDelay(4, () -> {
            press(helper, player, WALL);
            check(helper, hung(helper, WALL) == Sprig.UNLIT_WAXED_EXPOSED_COPPER_LANTERN, "the button still held, it is left hanging");
            player.setShiftKeyDown(false);
            ItemStack flint = new ItemStack(Items.FLINT_AND_STEEL);
            player.setItemInHand(InteractionHand.MAIN_HAND, flint);
            press(helper, player, WALL);
            check(helper, hung(helper, WALL) == Sprig.WAXED_EXPOSED_COPPER_LANTERN && helper.getBlockState(WALL).getLightEmission() == 15
                    && flint.getDamageValue() == 1, "flint and steel lights it, worn once: " + helper.getBlockState(WALL));

            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.setItemInHand(InteractionHand.OFF_HAND, flint);
            helper.setBlock(CEILING, helper.getBlockState(CEILING).setValue(HookBlock.SPRIG, Sprig.UNLIT_SOUL_LANTERN));
            press(helper, player, CEILING);
            check(helper, hung(helper, CEILING) == Sprig.SOUL_LANTERN && flint.getDamageValue() == 2,
                    "with flint and steel in the off hand, an empty hand lights it: " + helper.getBlockState(CEILING));
            helper.runAfterDelay(12, () -> {
                press(helper, player, CEILING);
                check(helper, hung(helper, CEILING) == Sprig.NONE && player.getInventory().countItem(Items.SOUL_LANTERN) == 1,
                        "and a lit one it takes off: " + helper.getBlockState(CEILING));
                player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                helper.setBlock(CEILING, helper.getBlockState(CEILING).setValue(HookBlock.SPRIG, Sprig.UNLIT_LANTERN));
                press(helper, player, CEILING);
                check(helper, hung(helper, CEILING) == Sprig.NONE && player.getInventory().countItem(ModItems.UNLIT_LANTERN.get()) == 1,
                        "an unlit one comes off into an empty hand too: " + helper.getBlockState(CEILING));
                helper.succeed();
            });
        });
    }

    /**
     * In adventure mode a lantern is neither taken off a hook, put out there nor hung on one, as it is neither on a rope;
     * berries come off for anyone (r28).
     */
    private static void notForAnAdventurer(GameTestHelper helper) {
        hooks(helper);
        ServerPlayer player = player(helper);
        player.setGameMode(GameType.ADVENTURE);
        helper.setBlock(WALL, helper.getBlockState(WALL).setValue(HookBlock.SPRIG, Sprig.LANTERN));
        press(helper, player, WALL);
        player.setShiftKeyDown(true);
        press(helper, player, WALL);
        player.setShiftKeyDown(false);
        check(helper, hung(helper, WALL) == Sprig.LANTERN && player.getInventory().isEmpty(), "the lantern stays, and stays lit: " + helper.getBlockState(WALL));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LANTERN));
        press(helper, player, CEILING);
        check(helper, hung(helper, CEILING) == Sprig.NONE && player.getMainHandItem().getCount() == 1, "none is hung: " + helper.getBlockState(CEILING));
        player.getInventory().clearContent();
        helper.setBlock(CEILING, helper.getBlockState(CEILING).setValue(HookBlock.SPRIG, Sprig.GLOW_BERRIES));
        press(helper, player, CEILING);
        check(helper, hung(helper, CEILING) == Sprig.NONE && player.getInventory().countItem(Items.GLOW_BERRIES) == 1, "berries are picked by anyone");
        helper.succeed();
    }

    /** A dispenser's flint and steel lights the lantern on the hook before it, as it lights one standing there. */
    private static void litByADispenser(GameTestHelper helper) {
        hooks(helper);
        helper.setBlock(CEILING, helper.getBlockState(CEILING).setValue(HookBlock.SPRIG, Sprig.UNLIT_LANTERN));
        BlockPos dispenser = CEILING.south();
        helper.setBlock(dispenser, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.NORTH));
        helper.getBlockEntity(dispenser, DispenserBlockEntity.class).setItem(0, new ItemStack(Items.FLINT_AND_STEEL));
        helper.setBlock(dispenser.south(), Blocks.REDSTONE_BLOCK);
        helper.runAfterDelay(20, () -> {
            check(helper, hung(helper, CEILING) == Sprig.LANTERN, "lit: " + helper.getBlockState(CEILING));
            check(helper, helper.getBlockEntity(dispenser, DispenserBlockEntity.class).getItem(0).getDamageValue() == 1, "the flint and steel worn once");
            helper.succeed();
        });
    }

    private HookTests() {}
}

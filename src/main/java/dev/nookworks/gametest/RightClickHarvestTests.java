package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import dev.nookworks.port.test.GameTestHelper;
import dev.nookworks.registry.ModCrops;
import dev.nookworks.registry.ModKitchen;
import dev.nookworks.registry.ModOil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Right Click Harvest (tried 2026-12-17) on our crops, with the real mod: a click with an empty hand harvests a ripe
 * vanilla crop (any {@code CropBlock}) and sets it back to its first stage. Our onions are such a crop and are
 * harvested so. The Sunflower Seeds' crop and the End Seed's sprout are crops too, but their last stage is a bud that
 * opens into another plant, never ripe as a crop: a click leaves the bud. Corn and rice are not crops to it and keep our
 * own click. Registered only with the mod.
 */
final class RightClickHarvestTests {
    private RightClickHarvestTests() {}

    static void register() {
        if (!Foreign.loaded("rightclickharvest")) {
            return;
        }
        NookworksGameTests.test("xmod_rch_control_ripe_wheat_is_harvested", 40, h -> harvested(h, (CropBlock) Blocks.WHEAT));
        NookworksGameTests.test("xmod_rch_ripe_onions_are_harvested", 40, h -> harvested(h, ModKitchen.ONION_CROP.get()));
        NookworksGameTests.test("xmod_rch_a_sunflower_bud_is_left", 40, h -> budLeft(h, ModOil.SUNFLOWER_CROP.get()));
        NookworksGameTests.test("xmod_rch_an_end_sprout_bud_is_left", 40, h -> budLeft(h, ModCrops.END_SPROUT.get()));
    }

    static final BlockPos AT = new BlockPos(2, 2, 2);

    /** Farmland under {@code AT}, {@code state} on it. */
    private static void plant(GameTestHelper helper, BlockState state) {
        helper.setBlock(AT.below(), Blocks.FARMLAND);
        helper.setBlock(AT, state);
    }

    /** A survival player with an empty hand clicks the top of the block at {@code AT}, as the game makes a click. */
    private static ServerPlayer click(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        BlockPos at = helper.absolutePos(AT);
        player.moveTo(Vec3.atBottomCenterOf(at.north(2)));
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        Vec3 point = Vec3.atCenterOf(at).relative(Direction.UP, 0.5);
        player.gameMode.useItemOn(player, helper.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(point, Direction.UP, at, false));
        return player;
    }

    private static int dropped(GameTestHelper helper) {
        int count = 0;
        for (ItemEntity item : helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(AT)).inflate(3))) {
            count += item.getItem().getCount();
        }
        return count;
    }

    private static void harvested(GameTestHelper helper, CropBlock crop) {
        plant(helper, crop.getStateForAge(crop.getMaxAge()));
        ServerPlayer player = click(helper);
        helper.runAfterDelay(5, () -> {
            BlockState now = helper.getBlockState(AT);
            check(helper, now.is(crop) && crop.getAge(now) == 0, "harvested and set back to its first stage: " + now);
            check(helper, dropped(helper) > 0 || !player.getInventory().isEmpty(), "and the harvest given");
            helper.succeed();
        });
    }

    private static void budLeft(GameTestHelper helper, Block block) {
        BlockState bud = block.defaultBlockState().setValue(dev.nookworks.crop.BloomingCropBlock.AGE, 2);
        plant(helper, bud);
        click(helper);
        helper.runAfterDelay(5, () -> {
            check(helper, helper.getBlockState(AT) == bud, "the bud is left as it was: " + helper.getBlockState(AT));
            check(helper, dropped(helper) == 0, "and nothing dropped: " + dropped(helper));
            helper.succeed();
        });
    }
}

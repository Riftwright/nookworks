package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import java.util.ArrayList;
import java.util.List;

import dev.nookworks.cooking.ElectricStoveBlockEntity;
import dev.nookworks.cooking.IronPotBlockEntity;
import dev.nookworks.cooking.PotRecipe;
import dev.nookworks.crop.CornBlock;
import dev.nookworks.registry.ModCooking;
import dev.nookworks.registry.ModCrops;
import dev.nookworks.registry.ModKitchen;
import dev.nookworks.registry.ModStats;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** The bug hunt of 2026-12-10, the kitchen, the crops and the furniture: what it found, each as a player met it. */
final class Bug2KitchenTests {
    private Bug2KitchenTests() {}

    static final String[] NEED_KITCHEN = {"b2_ripe_corn_picked_by_its_top_is_a_harvest",
            "b2_a_pot_on_a_powered_stove_says_why_it_cooks_nothing"};

    static void register() {
        NookworksGameTests.test(NEED_KITCHEN[0], Bug2KitchenTests::cornPickedByItsTop);
        NookworksGameTests.test(NEED_KITCHEN[1], Bug2KitchenTests::potOnStoveSaysWhy);
    }

    /**
     * Ripe corn broken by its top half - where its ears are, and where a player aims - is a harvest as it is from the
     * bottom: the plant's lower half went as the top was about to be broken, the top with it, and the game then found
     * nothing left to break, so the harvest was never counted ({@code nookworks:crops_harvested}, the pack's quest).
     */
    private static void cornPickedByItsTop(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        CornBlock corn = (CornBlock) ModKitchen.CORN_CROP.get();
        BlockState ripe = corn.defaultBlockState().setValue(CornBlock.AGE, CornBlock.MAX_AGE);
        BlockPos byTop = new BlockPos(1, 2, 1);
        BlockPos byFoot = new BlockPos(3, 2, 1);
        for (BlockPos foot : new BlockPos[] {byTop, byFoot}) {
            helper.setBlock(foot.below(), Blocks.FARMLAND);
            helper.setBlock(foot, ripe);
            helper.setBlock(foot.above(), ripe.setValue(CornBlock.HALF, DoubleBlockHalf.UPPER));
        }
        int before = player.getStats().getValue(Stats.CUSTOM.get(ModStats.CROPS_HARVESTED.get()));
        player.gameMode.destroyBlock(helper.absolutePos(byFoot));
        int afterFoot = player.getStats().getValue(Stats.CUSTOM.get(ModStats.CROPS_HARVESTED.get()));
        check(helper, afterFoot == before + 1, "ripe corn broken by its foot is one harvest: " + (afterFoot - before));
        player.gameMode.destroyBlock(helper.absolutePos(byTop.above()));
        int afterTop = player.getStats().getValue(Stats.CUSTOM.get(ModStats.CROPS_HARVESTED.get()));
        check(helper, helper.getBlockState(byTop).isAir() && helper.getBlockState(byTop.above()).isAir(), "the whole plant went");
        check(helper, afterTop == afterFoot + 1, "ripe corn broken by its top is one harvest too: " + (afterTop - afterFoot));
        int ears = helper.getEntities(EntityTypes.ITEM).stream()
                .map(ItemEntity::getItem).filter(stack -> stack.is(ModKitchen.CORN.get())).mapToInt(stack -> stack.getCount()).sum();
        check(helper, ears >= 4 && ears <= 8, "each plant dropped its two to four ears, once: " + ears);
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    /**
     * A pot that cooks nothing says why on an Electric Stove with power, as over a fire: the stove lights only while
     * the pot has something to cook, so the pot read "Not on the heat" on a stove full of power, and said neither that
     * nothing cooks dry nor that rice cooks in water. Out of power, it is not on the heat.
     */
    private static void potOnStoveSaysWhy(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 2, 1);
        helper.setBlock(pos.below(), ModCooking.ELECTRIC_STOVE.get());
        helper.setBlock(pos, ModCooking.IRON_POT.get());
        ElectricStoveBlockEntity stove = helper.getBlockEntity(pos.below(), ElectricStoveBlockEntity.class);
        IronPotBlockEntity pot = helper.getBlockEntity(pos, IronPotBlockEntity.class);
        stove.energy().set(ElectricStoveBlockEntity.CAPACITY);
        check(helper, pot.addIngredient(new ItemStack(ModCrops.WHITE_RICE.get())), "rice goes in, dry");
        String cold = Component.translatable("nookworks.iron_pot.cold").getString();
        String dry = Component.translatable("nookworks.iron_pot.dry").getString();
        helper.runAfterDelay(5, () -> {
            List<String> lines = new ArrayList<>();
            pot.readout(line -> lines.add(line.getString()));
            check(helper, lines.contains(dry) && !lines.contains(cold), "on a stove with power it says nothing cooks dry: " + lines);
            pot.addLiquid(PotRecipe.Liquid.OIL, 250);
            Component why = pot.stuck();
            check(helper, why != null && why.getContents() instanceof TranslatableContents words
                    && words.getKey().equals("nookworks.iron_pot.cooks_in_water"), "rice in oil: it cooks in water: " + why);
            lines.clear();
            pot.readout(line -> lines.add(line.getString()));
            check(helper, !lines.contains(cold), "and is not called off the heat: " + lines);
            stove.energy().set(0);
            lines.clear();
            pot.readout(line -> lines.add(line.getString()));
            check(helper, lines.contains(cold) && pot.stuck() == null, "with no power in the stove it is off the heat: " + lines);
            helper.succeed();
        });
    }
}

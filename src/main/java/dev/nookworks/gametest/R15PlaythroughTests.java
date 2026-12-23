package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import dev.nookworks.Nookworks;
import dev.nookworks.compat.recipes.InfoPages;
import dev.nookworks.mercury.DistillerBlockEntity;
import dev.nookworks.mercury.RetortBlockEntity;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModOil;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;

/**
 * The r15 survival playthrough (2026-10-14, AI_review/r15/playthrough): "Missing a reagent" saying nothing of which, the
 * Sifter without a JEI page, the advancement tab hidden until a thing of ours was made, and eight wood vinegar that came
 * out five methanol. (Its wood vinegar advancement, given for loading a Distiller, went with the tab's rebuild of
 * 2026-11-29.)
 */
final class R15PlaythroughTests {
    private R15PlaythroughTests() {}

    static void register() {
        test("missing_reagent_is_named", R15PlaythroughTests::missingReagentNamed);
        test("sifter_has_a_jei_page", R15PlaythroughTests::sifterPage);
        test("advancement_tab_opens_with_the_first_log", R15PlaythroughTests::tabOpensWithTheFirstLog);
        test("distiller_pours_eight_wood_vinegar_and_lets_every_empty_bottle_into_a_chest", R15PlaythroughTests::methanolIntoAChest);
        test("distiller_with_no_container_drops_every_empty_bottle", R15PlaythroughTests::methanolOnTheGround);
    }

    private static BooleanSupplier done(GameTestHelper helper, ServerPlayer player, String id) {
        AdvancementHolder holder = helper.getLevel().getServer().getAdvancements().get(Nookworks.id(id));
        check(helper, holder != null, id + " is loaded");
        return () -> player.getAdvancements().getOrStartProgress(holder).isDone();
    }

    /** The translation keys in {@code text} and its siblings, in order. */
    private static List<String> keys(Component text) {
        List<String> keys = new ArrayList<>();
        if (text.getContents() instanceof TranslatableContents translatable) {
            keys.add(translatable.getKey());
        }
        text.getSiblings().forEach(sibling -> keys.addAll(keys(sibling)));
        return keys;
    }

    /**
     * "Missing an ingredient" goes on to say which: one copper ingot in wants another and a zinc one for brass, two
     * only the zinc, in whichever of the three slots; a charge with what it takes, or nothing the Retort takes, has
     * nothing to add.
     */
    private static void missingReagentNamed(GameTestHelper helper) {
        check(helper, Language.getInstance().has("gui.nookworks.machine.status.no_reagent.detail"), "the line is translated");
        ItemStack copper = new ItemStack(Items.COPPER_INGOT);
        ItemStack zinc = new ItemStack(ModItems.ZINC_INGOT.get());
        Component both = RetortBlockEntity.missingNames(List.of(ItemStack.EMPTY, copper, ItemStack.EMPTY));
        check(helper, both != null && keys(both).equals(List.of("item.minecraft.copper_ingot", "nookworks.list.separator",
                zinc.getItem().getDescriptionId())), "nothing in: copper and zinc named, " + (both == null ? null : keys(both)));
        Component zincOnly = RetortBlockEntity.missingNames(List.of(ItemStack.EMPTY, ItemStack.EMPTY, new ItemStack(Items.COPPER_INGOT, 2)));
        check(helper, zincOnly != null && keys(zincOnly).equals(List.of(zinc.getItem().getDescriptionId())),
                "two copper in one stack: only the zinc, " + (zincOnly == null ? null : keys(zincOnly)));
        check(helper, RetortBlockEntity.missingNames(List.of(zinc, new ItemStack(Items.COPPER_INGOT, 2), ItemStack.EMPTY)) == null,
                "both in, zinc first: nothing missing");
        check(helper, RetortBlockEntity.missingNames(List.of(new ItemStack(Items.STONE), ItemStack.EMPTY, ItemStack.EMPTY)) == null,
                "nothing the Retort takes: nothing to say");
        // wood chips are pulped with caustic soda and sulfur: one of them in, the other named
        Component sulfur = RetortBlockEntity.missingNames(List.of(new ItemStack(ModItems.CAUSTIC_SODA.get()), ItemStack.EMPTY,
                new ItemStack(ModItems.WOOD_CHIPS.get())));
        check(helper, sulfur != null && keys(sulfur).equals(List.of(ModItems.SULFUR_DUST.get().getDescriptionId())),
                "the soda in: the sulfur named, " + (sulfur == null ? null : keys(sulfur)));
        helper.succeed();
    }

    /** The Sifter has a JEI page of its own, as the Brass Mesh fitted to it does. */
    private static void sifterPage(GameTestHelper helper) {
        List<String> pages = new ArrayList<>();
        InfoPages.each((item, text) -> {
            if (item == ModItems.SIFTER.get()) {
                pages.addAll(keys(text));
            }
        });
        check(helper, pages.equals(List.of("jei.nookworks.info.sifter")), "the Sifter's page: " + pages);
        check(helper, Language.getInstance().has("jei.nookworks.info.sifter"), "and it is written");
        helper.succeed();
    }

    /**
     * The Nookworks tab is there from the first log, as vanilla's own tab is with a crafting table: it stayed hidden
     * until a rope, sconce, crate, Sifter or stone hammer was made. A crafting table opens it too.
     */
    private static void tabOpensWithTheFirstLog(GameTestHelper helper) {
        for (ItemStack first : List.of(new ItemStack(Items.SPRUCE_LOG), new ItemStack(Items.CRAFTING_TABLE))) {
            ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
            BooleanSupplier root = done(helper, player, "root");
            check(helper, !root.getAsBoolean(), "a new player has not opened it");
            player.getInventory().add(first.copy()); // (add empties the stack it is given)
            CriteriaTriggers.INVENTORY_CHANGED.trigger(player, player.getInventory(), first);
            check(helper, root.getAsBoolean(), "opened by " + first);
        }
        helper.succeed();
    }

    /** A Vacuum Distiller's tower at {@code pos}, powered and loaded with eight wood vinegar, run until they are done. */
    private static DistillerBlockEntity distil(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, ModBlocks.DISTILLER.get());
        helper.setBlock(pos.above(1), ModBlocks.DISTILLATION_COLUMN.get());
        helper.setBlock(pos.above(2), ModBlocks.DISTILLATION_COLUMN.get());
        helper.setBlock(pos.above(3), ModBlocks.CONDENSER.get());
        var distiller = helper.getBlockEntity(pos, DistillerBlockEntity.class);
        distiller.setItem(DistillerBlockEntity.INPUT, new ItemStack(ModOil.WOOD_VINEGAR.get(), 8));
        // poured into its tank (since 2026-11-10) and distilled from there until its methanol tank is full
        for (int tick = 0; tick < 8 * (DistillerBlockEntity.TICKS + 5) * 4 && (!distiller.getItem(DistillerBlockEntity.INPUT).isEmpty()
                || distiller.woodVinegarStored() >= DistillerBlockEntity.WOOD_VINEGAR_RUN); tick++) {
            distiller.energy().set((int) distiller.energy().getCapacityAsLong());
            DistillerBlockEntity.serverTick(helper.getLevel(), helper.absolutePos(pos), helper.getBlockState(pos), distiller);
        }
        // the tick that finished the last one has passed it on
        DistillerBlockEntity.serverTick(helper.getLevel(), helper.absolutePos(pos), helper.getBlockState(pos), distiller);
        check(helper, distiller.getItem(DistillerBlockEntity.INPUT).isEmpty(), "all eight distilled");
        return distiller;
    }

    /**
     * Eight wood vinegar are poured in and every bottle comes out empty into the chest under the Distiller (the playthrough
     * counted five methanol of eight, with nothing under it and creepers going off by the tower); none of the wood vinegar
     * is lost: what is not distilled waits, and what is made a quarter of what it took (the rest water).
     */
    private static void methanolIntoAChest(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos.below(), Blocks.CHEST);
        var distiller = distil(helper, pos);
        var chest = helper.getBlockEntity(pos.below(), ChestBlockEntity.class);
        int inChest = chest.countItem(Items.GLASS_BOTTLE);
        int inMachine = 0;
        for (int slot = 1; slot < distiller.getContainerSize(); slot++) {
            inMachine += distiller.getItem(slot).getCount();
        }
        check(helper, inChest == 8 && inMachine == 0, "eight empty bottles in the chest, got " + inChest + " (and " + inMachine + " in the machine)");
        check(helper, distiller.methanolStored() * 4 + distiller.woodVinegarStored() == 8 * dev.nookworks.oil.OilFluids.BOTTLE,
                "none of it lost: " + distiller.methanolStored() + " methanol, " + distiller.woodVinegarStored() + " wood vinegar");
        helper.succeed();
    }

    /**
     * With nothing under it to take them, the emptied bottles come out into the world - beside it, the ground under it being
     * solid and the column on top (it was set down inside the column, which pushed it out: MachineIO.dropOut, 2026-11-01)
     * - and every one of the eight is still there a few seconds on.
     */
    private static void methanolOnTheGround(GameTestHelper helper) {
        BlockPos pos = new BlockPos(3, 2, 3);
        helper.setBlock(pos.below(), Blocks.STONE);
        distil(helper, pos);
        helper.runAfterDelay(60, () -> {
            int lying = 0;
            for (var item : helper.getLevel().getEntities(EntityTypes.ITEM, new AABB(helper.absolutePos(pos)).inflate(4),
                    e -> e.getItem().is(Items.GLASS_BOTTLE))) {
                lying += item.getItem().getCount();
            }
            check(helper, lying == 8, "eight empty bottles lying about the tower, got " + lying);
            helper.succeed();
        });
    }
}

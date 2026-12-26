package dev.nookworks.compat.recipes;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dev.nookworks.Decimals;
import dev.nookworks.compat.recipes.PageLayout.Role;
import dev.nookworks.feature.Features;
import dev.nookworks.machine.LootSummaries;
import dev.nookworks.mercury.DistillerBlockEntity;
import dev.nookworks.mercury.MercuryRecipes;
import dev.nookworks.mercury.StirringTankBlockEntity;
import dev.nookworks.oil.OilFluids;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModOil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;

/** The pages of the three mercury process steps, read from their data maps, and the Stirring Tank's mud and biodiesel. */
public final class MercuryPages {
    /** {@code inputs}: everything that comes to the same (every log), turning through one slot; one alone where there are reagents. */
    public record Retort(List<ItemStack> inputs, MercuryRecipes.Retorting recipe) {
        ItemStack input() {
            return this.inputs.getFirst();
        }
    }

    public record Amalgam(ItemStack input, MercuryRecipes.Amalgamation recipe) {}

    public record Distil(ItemStack input, MercuryRecipes.Distillation recipe) {}

    /** Dirt and water stirred into mud: one page, its input turning through everything that makes mud. */
    public record Mud(List<ItemStack> inputs) {}

    /** Oil, methanol and caustic soda stirred into biodiesel: one page, all its numbers the tank's. */
    public record Biodiesel() {}

    private static final int W = 150;
    private static final int H = 40;

    public static final RecipePage<Retort> RETORTING = new RecipePage<>("retorting", Retort.class,
            Component.translatable("jei.nookworks.retorting"), ModItems.RETORT.get(), W, H + 2, ModItems.RETORT.get(),
            RecipePage.at(ModItems.RETORT.get()), level -> retorting(), MercuryPages::lay);
    public static final RecipePage<Amalgam> AMALGAMATION = new RecipePage<>("amalgamation", Amalgam.class,
            Component.translatable("jei.nookworks.amalgamation"), ModItems.STIRRING_TANK.get(), W, H, ModItems.STIRRING_TANK.get(),
            RecipePage.at(ModItems.STIRRING_TANK.get()), level -> amalgamation(), MercuryPages::lay);
    public static final RecipePage<Distil> DISTILLATION = new RecipePage<>("distillation", Distil.class,
            Component.translatable("jei.nookworks.distillation"), ModItems.DISTILLER.get(), W + 10, H + 18, ModItems.DISTILLER.get(),
            RecipePage.at(ModItems.DISTILLER.get()), level -> distillation(), MercuryPages::lay);
    /** What the Stirring Tank is built for, and only its information page told of: looked up, biodiesel showed the Iron Pot's alone. */
    public static final RecipePage<Biodiesel> BIODIESEL = new RecipePage<>("biodiesel", Biodiesel.class,
            Component.translatable("gui.nookworks.tank.biodiesel"), ModItems.STIRRING_TANK.get(), W, H + 10, ModItems.STIRRING_TANK.get(),
            RecipePage.at(ModItems.STIRRING_TANK.get()),
            level -> Features.enabled(ModOil.BIODIESEL_BUCKET.get()) ? List.of(new Biodiesel()) : List.of(), MercuryPages::lay);
    public static final RecipePage<Mud> MUD = new RecipePage<>("mud", Mud.class,
            Component.translatable("jei.nookworks.mud"), ModItems.STIRRING_TANK.get(), W, H, ModItems.STIRRING_TANK.get(),
            RecipePage.at(ModItems.STIRRING_TANK.get()),
            level -> List.of(new Mud(StirringTankBlockEntity.muddied().stream().map(ItemStack::new).toList())), MercuryPages::lay);

    private MercuryPages() {}

    // ---- the Sealed Retort ----

    private static List<Retort> retorting() {
        List<Retort> list = new ArrayList<>();
        Map<MercuryRecipes.Retorting, List<ItemStack>> alike = new HashMap<>();
        BuiltInRegistries.ITEM.listElements().forEach(h -> {
            var r = Features.enabled(h.value()) ? MercuryRecipes.retorting(new ItemStack(h)) : null;
            if (r == null) {
                return;
            }
            // one page for all the logs: there were twenty-two alike (played from nothing, 2026-12-14)
            if (r.reagents().isEmpty() && alike.containsKey(r)) {
                alike.get(r).add(new ItemStack(h));
                return;
            }
            List<ItemStack> inputs = new ArrayList<>(List.of(new ItemStack(h)));
            list.add(new Retort(inputs, r));
            if (r.reagents().isEmpty()) {
                alike.put(r, inputs);
            }
        });
        return list;
    }

    private static void lay(Retort r, PageLayout page) {
        // what goes in side by side, as the Retort's slots are all alike since 1.9; a reagent that is the key itself
        // (brass's second copper) shown as one stack of two
        int key = 1;
        List<List<ItemStack>> others = new ArrayList<>();
        for (var reagent : r.recipe().reagents()) {
            if (reagent.size() == 1 && r.input().is(reagent.get(0))) {
                key++;
            } else {
                others.add(reagent.stream().map(ItemStack::new).toList());
            }
        }
        page.input(1, 5).items(key > 1 ? List.of(r.input().copyWithCount(key)) : r.inputs());
        for (int i = 0; i < others.size(); i++) {
            page.input(19 + i * 18, 5).items(others.get(i));
        }
        int outputs = 1 + (1 + others.size()) * 18 + 32; // after the inputs and the arrow
        page.arrow(outputs - 28, 5, 100);
        int x = outputs;
        if (r.recipe().count() > 0) {
            page.output(x, 5).item(new ItemStack(r.recipe().byproduct(), r.recipe().count()));
            x += 20;
        }
        if (r.recipe().mercury() > 0) {
            page.output(x, 5).item(ModItems.MERCURY_BUCKET.get());
            x += 20;
        }
        if (r.recipe().remainder().isPresent()) {
            page.output(x, 5).item(new ItemStack(r.recipe().remainder().get()));
            x += 20;
        }
        // a liquid it gives off into its tank, to be piped out (wood vinegar from logs, since 1.5)
        if (r.recipe().liquid().isPresent()) {
            var liquid = r.recipe().liquid().get();
            page.output(x, 5).fluid(liquid.getFluid(), liquid.getAmount(), Math.max(liquid.getAmount(), OilFluids.BOTTLE));
            page.held(Role.OUTPUT, liquid.getFluid());
        }
        if (r.recipe().mercury() > 0) {
            page.text(Component.translatable("jei.nookworks.mercury_made", Decimals.grouped(r.recipe().mercury())), 1, 28, W - 1);
        }
        r.recipe().liquid().ifPresent(liquid -> {
            int at = outputs + (r.recipe().count() > 0 ? 20 : 0);
            page.text(Component.translatable("jei.nookworks.millibuckets", Decimals.grouped(liquid.getAmount())), at, 26, W - at);
        });
    }

    // ---- the Stirring Tank ----

    private static List<Amalgam> amalgamation() {
        List<Amalgam> list = new ArrayList<>();
        BuiltInRegistries.ITEM.listElements().forEach(h -> {
            var r = Features.enabled(h.value()) ? MercuryRecipes.amalgamation(new ItemStack(h)) : null;
            if (r != null) {
                list.add(new Amalgam(new ItemStack(h), r));
            }
        });
        return list;
    }

    private static void lay(Amalgam r, PageLayout page) {
        page.input(1, 5).item(r.input());
        page.input(21, 5).item(ModItems.MERCURY_BUCKET.get());
        page.output(83, 5).large().item(r.recipe().output());
        page.arrow(48, 5, 80);
        page.text(Component.translatable("jei.nookworks.mercury_used", Decimals.grouped(r.recipe().mercury())), 1, 28, W - 1);
    }

    private static void lay(Mud r, PageLayout page) {
        page.input(1, 5).items(r.inputs());
        page.input(21, 5).item(Items.WATER_BUCKET);
        page.output(83, 5).large().item(Items.MUD);
        page.arrow(48, 5, 80);
        page.text(Component.translatable("jei.nookworks.water_used", Decimals.grouped(StirringTankBlockEntity.WATER_PER_MUD)), 1, 28, W - 1);
    }

    private static void lay(Biodiesel r, PageLayout page) {
        int oil = StirringTankBlockEntity.OIL_PER_BATCH;
        int methanol = StirringTankBlockEntity.METHANOL_PER_BATCH;
        page.input(1, 5).fluid(OilFluids.SOURCE.get(), oil, oil);
        page.input(19, 5).fluid(OilFluids.METHANOL.get(), methanol, methanol);
        page.input(37, 5).item(ModItems.CAUSTIC_SODA.get());
        page.output(97, 5).large().fluid(OilFluids.BIODIESEL.get(), oil, oil);
        page.held(Role.INPUT, OilFluids.SOURCE.get());
        page.held(Role.INPUT, OilFluids.METHANOL.get());
        page.held(Role.OUTPUT, OilFluids.BIODIESEL.get());
        page.arrow(62, 5, 80);
        page.text(Component.translatable("jei.nookworks.soda_lasts", StirringTankBlockEntity.BATCHES_PER_SODA), 1, 30, W - 1, 2 * PageLayout.LINE);
    }

    // ---- the Vacuum Distiller ----

    private static List<Distil> distillation() {
        List<Distil> list = new ArrayList<>();
        BuiltInRegistries.ITEM.listElements().forEach(h -> {
            var r = Features.enabled(h.value()) ? MercuryRecipes.distillation(new ItemStack(h)) : null;
            if (r != null) {
                list.add(new Distil(new ItemStack(h), r));
            }
        });
        return list;
    }

    private static void lay(Distil r, PageLayout page) {
        page.input(1, 5).item(r.input());
        if (DistillerBlockEntity.pours(r.input()) && r.recipe().result().map(h -> h.value() == ModOil.METHANOL.get()).orElse(false)) {
            // wood vinegar, poured into its tank or piped in, distils to methanol in its tank and water, a bucket's
            // worth a run (since the play-test after 1.5)
            int run = DistillerBlockEntity.WOOD_VINEGAR_RUN;
            long methanol = (long) OilFluids.BOTTLE * r.recipe().count();
            page.held(Role.INPUT, OilFluids.WOOD_VINEGAR.get());
            page.held(Role.OUTPUT, OilFluids.METHANOL.get());
            page.input(1, 24).fluid(OilFluids.WOOD_VINEGAR.get(), run, run);
            page.output(61, 5).fluid(OilFluids.METHANOL.get(), methanol, run);
            page.output(83, 5).fluid(Fluids.WATER, run - methanol, run);
        } else if (r.recipe().result().isPresent()) {
            PageLayout.Slot made = page.output(61, 5).item(new ItemStack(r.recipe().result().get(), r.recipe().count()));
            if (r.recipe().result().get().value() == ModOil.METHANOL.get()) {
                // or as the liquid, into a pipe or tank beside the Distiller, the bottle back empty (since 1.5)
                page.output(83, 5).fluid(OilFluids.METHANOL.get(), (long) OilFluids.BOTTLE * r.recipe().count(), OilFluids.BOTTLE);
            } else {
                made.large();
            }
        } else if (r.recipe().lootTable().isPresent()) {
            var drops = LootSummaries.get(r.recipe().lootTable().get().identifier());
            for (int i = 0; i < drops.size(); i++) {
                var drop = drops.get(i);
                int cell = r.recipe().mercury() > 0 ? i + 1 : i; // the mercury stands first
                Component chance = Component.empty().append(Decimals.fixed(drop.chance() * 100, 2)).append("%");
                page.output(61 + (cell % 5) * 18, 1 + (cell / 5) * 18).item(drop.stack())
                        .tip(Component.translatable("jei.nookworks.sifting.chance", drop.countText(), chance).withStyle(ChatFormatting.GOLD));
            }
        }
        if (r.recipe().mercury() > 0) {
            // recovered mercury - none from wood vinegar, which is no amalgam: no bucket there, or a viewer would name it
            // a way to mercury. With what comes out, on the arrow's right: under what goes in it was read as put in too
            // (played from nothing, 2026-12-14)
            boolean many = r.recipe().lootTable().isPresent();
            page.output(many ? 61 : 89, many ? 1 : 5).item(ModItems.MERCURY_BUCKET.get());
        }
        page.arrow(26, 5, 120);
        if (r.recipe().mercury() > 0) {
            page.text(Component.translatable("jei.nookworks.mercury_back", Decimals.grouped(r.recipe().mercury())), 1, 46, W + 9);
        }
        if (r.recipe().bonusChance() > 0) {
            page.text(Component.translatable("jei.nookworks.bonus", Math.round(r.recipe().bonusChance() * 100), r.recipe().bonus()), 1, 32, W + 9);
        }
    }
}

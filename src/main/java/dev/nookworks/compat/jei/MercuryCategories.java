package dev.nookworks.compat.jei;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import dev.nookworks.Nookworks;
import dev.nookworks.feature.Features;
import dev.nookworks.fluid.Bottles;
import dev.nookworks.machine.LootSummaries;
import dev.nookworks.mercury.DistillerBlockEntity;
import dev.nookworks.mercury.MercuryRecipes;
import dev.nookworks.mercury.StirringTankBlockEntity;
import dev.nookworks.oil.OilFluids;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModOil;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.AbstractRecipeCategory;
import mezz.jei.api.recipe.RecipeType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.material.Fluid;

/** JEI pages for the three mercury process steps, read from their data maps, and the Stirring Tank's mud. */
public final class MercuryCategories {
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

    public static final RecipeType<Biodiesel> BIODIESEL = new RecipeType<>(Nookworks.id("biodiesel"), Biodiesel.class);
    public static final RecipeType<Retort> RETORTING = new RecipeType<>(Nookworks.id("retorting"), Retort.class);
    public static final RecipeType<Amalgam> AMALGAMATION = new RecipeType<>(Nookworks.id("amalgamation"), Amalgam.class);
    public static final RecipeType<Distil> DISTILLATION = new RecipeType<>(Nookworks.id("distillation"), Distil.class);
    public static final RecipeType<Mud> MUD = new RecipeType<>(Nookworks.id("mud"), Mud.class);

    private static final int W = 150;
    private static final int H = 40;
    private static final int TEXT = 0xFF404040;

    public static List<Retort> retortRecipes() {
        List<Retort> list = new ArrayList<>();
        Map<MercuryRecipes.Retorting, List<ItemStack>> alike = new HashMap<>();
        BuiltInRegistries.ITEM.holders().forEach(h -> {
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

    public static List<Amalgam> amalgamRecipes() {
        List<Amalgam> list = new ArrayList<>();
        BuiltInRegistries.ITEM.holders().forEach(h -> {
            var r = Features.enabled(h.value()) ? MercuryRecipes.amalgamation(new ItemStack(h)) : null;
            if (r != null) {
                list.add(new Amalgam(new ItemStack(h), r));
            }
        });
        return list;
    }

    public static List<Distil> distilRecipes() {
        List<Distil> list = new ArrayList<>();
        BuiltInRegistries.ITEM.holders().forEach(h -> {
            var r = Features.enabled(h.value()) ? MercuryRecipes.distillation(new ItemStack(h)) : null;
            if (r != null) {
                list.add(new Distil(new ItemStack(h), r));
            }
        });
        return list;
    }

    public static List<Biodiesel> biodieselRecipes() {
        return Features.enabled(ModOil.BIODIESEL_BUCKET.get()) ? List.of(new Biodiesel()) : List.of();
    }

    public static List<Mud> mudRecipes() {
        return List.of(new Mud(StirringTankBlockEntity.muddied().stream().map(ItemStack::new).toList()));
    }

    private static void text(IRecipeExtrasBuilder builder, Component text, int x, int y) {
        JeiPlace.at(builder.addText(text.copy().withStyle(ChatFormatting.DARK_GRAY), W - x, 10), x, y).setColor(TEXT);
    }

    public static class RetortCategory extends AbstractRecipeCategory<Retort> {
        public RetortCategory(IGuiHelper gui) {
            super(RETORTING, Component.translatable("jei.nookworks.retorting"), icon(gui, ModItems.RETORT.get()), W, H + 2);
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, Retort r, IFocusGroup focuses) {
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
            var first = builder.addInputSlot(1, 5).setStandardSlotBackground();
            if (key > 1) {
                first.addItemStack(r.input().copyWithCount(key));
            } else {
                first.addItemStacks(r.inputs());
            }
            for (int i = 0; i < others.size(); i++) {
                builder.addInputSlot(19 + i * 18, 5).setStandardSlotBackground().addItemStacks(others.get(i));
            }
            int x = outputsAt(r);
            if (r.recipe().count() > 0) {
                builder.addOutputSlot(x, 5).setStandardSlotBackground().addItemStack(new ItemStack(r.recipe().byproduct(), r.recipe().count()));
                x += 20;
            }
            if (r.recipe().mercury() > 0) {
                builder.addOutputSlot(x, 5).setStandardSlotBackground().addItemLike(ModItems.MERCURY_BUCKET.get());
                x += 20;
            }
            if (r.recipe().remainder().isPresent()) {
                builder.addOutputSlot(x, 5).setStandardSlotBackground().addItemStack(new ItemStack(r.recipe().remainder().get()));
                x += 20;
            }
            // a liquid it gives off into its tank, to be piped out (wood vinegar from logs, since 1.5)
            if (r.recipe().liquid().isPresent()) {
                var liquid = r.recipe().liquid().get();
                builder.addOutputSlot(x, 5).setStandardSlotBackground()
                        .addFluidStack(liquid.getFluid(), liquid.getAmount()).setFluidRenderer(Math.max(liquid.getAmount(), OilFluids.BOTTLE), false, 16, 16);
                held(builder, RecipeIngredientRole.OUTPUT, liquid.getFluid());
            }
        }

        @Override
        public void createRecipeExtras(IRecipeExtrasBuilder builder, Retort r, IFocusGroup focuses) {
            builder.addAnimatedRecipeArrow(100, outputsAt(r) - 28, 5);
            if (r.recipe().mercury() > 0) {
                text(builder, Component.translatable("jei.nookworks.mercury_made", r.recipe().mercury()), 1, 28);
            }
            r.recipe().liquid().ifPresent(liquid -> text(builder, Component.translatable("jei.nookworks.millibuckets", liquid.getAmount()),
                    outputsAt(r) + (r.recipe().count() > 0 ? 20 : 0), 26));
        }

        /** How many slots its inputs take: the key (with any reagent that is the key itself) and the other reagents. */
        private static int inputSlots(Retort r) {
            return 1 + (int) r.recipe().reagents().stream().filter(reagent -> !(reagent.size() == 1 && r.input().is(reagent.get(0)))).count();
        }

        /** Where the outputs begin: after the inputs and the arrow. */
        private static int outputsAt(Retort r) {
            return 1 + inputSlots(r) * 18 + 32;
        }
    }

    public static class AmalgamCategory extends AbstractRecipeCategory<Amalgam> {
        public AmalgamCategory(IGuiHelper gui) {
            super(AMALGAMATION, Component.translatable("jei.nookworks.amalgamation"), icon(gui, ModItems.STIRRING_TANK.get()), W, H);
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, Amalgam r, IFocusGroup focuses) {
            builder.addInputSlot(1, 5).setStandardSlotBackground().addItemStack(r.input());
            builder.addInputSlot(21, 5).setStandardSlotBackground().addItemLike(ModItems.MERCURY_BUCKET.get());
            builder.addOutputSlot(83, 5).setOutputSlotBackground().addItemStack(r.recipe().output());
        }

        @Override
        public void createRecipeExtras(IRecipeExtrasBuilder builder, Amalgam r, IFocusGroup focuses) {
            builder.addAnimatedRecipeArrow(80, 48, 5);
            text(builder, Component.translatable("jei.nookworks.mercury_used", r.recipe().mercury()), 1, 28);
        }
    }

    public static class MudCategory extends AbstractRecipeCategory<Mud> {
        public MudCategory(IGuiHelper gui) {
            super(MUD, Component.translatable("jei.nookworks.mud"), icon(gui, ModItems.STIRRING_TANK.get()), W, H);
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, Mud r, IFocusGroup focuses) {
            builder.addInputSlot(1, 5).setStandardSlotBackground().addItemStacks(r.inputs());
            builder.addInputSlot(21, 5).setStandardSlotBackground().addItemLike(Items.WATER_BUCKET);
            builder.addOutputSlot(83, 5).setOutputSlotBackground().addItemLike(Items.MUD);
        }

        @Override
        public void createRecipeExtras(IRecipeExtrasBuilder builder, Mud r, IFocusGroup focuses) {
            builder.addAnimatedRecipeArrow(80, 48, 5);
            text(builder, Component.translatable("jei.nookworks.water_used", StirringTankBlockEntity.WATER_PER_MUD), 1, 28);
        }
    }

    /** What the Stirring Tank is built for, and only its information page told of: looked up, biodiesel showed the Iron Pot's alone. */
    public static class BiodieselCategory extends AbstractRecipeCategory<Biodiesel> {
        public BiodieselCategory(IGuiHelper gui) {
            super(BIODIESEL, Component.translatable("gui.nookworks.tank.biodiesel"), icon(gui, ModItems.STIRRING_TANK.get()), W, H);
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, Biodiesel r, IFocusGroup focuses) {
            fluid(builder.addInputSlot(1, 5), OilFluids.SOURCE.get(), StirringTankBlockEntity.OIL_PER_BATCH).setStandardSlotBackground();
            fluid(builder.addInputSlot(19, 5), OilFluids.METHANOL.get(), StirringTankBlockEntity.METHANOL_PER_BATCH).setStandardSlotBackground();
            builder.addInputSlot(37, 5).setStandardSlotBackground().addItemLike(ModItems.CAUSTIC_SODA.get());
            fluid(builder.addOutputSlot(97, 5), OilFluids.BIODIESEL.get(), StirringTankBlockEntity.OIL_PER_BATCH).setOutputSlotBackground();
            held(builder, RecipeIngredientRole.INPUT, OilFluids.SOURCE.get());
            held(builder, RecipeIngredientRole.INPUT, OilFluids.METHANOL.get());
            held(builder, RecipeIngredientRole.OUTPUT, OilFluids.BIODIESEL.get());
        }

        @Override
        public void createRecipeExtras(IRecipeExtrasBuilder builder, Biodiesel r, IFocusGroup focuses) {
            builder.addAnimatedRecipeArrow(80, 62, 5);
            text(builder, Component.translatable("jei.nookworks.soda_lasts", StirringTankBlockEntity.BATCHES_PER_SODA), 1, 30);
        }
    }

    private static IRecipeSlotBuilder fluid(IRecipeSlotBuilder slot, Fluid fluid, int amount) {
        return slot.addFluidStack(fluid, amount).setFluidRenderer(amount, false, 16, 16);
    }

    /**
     * A liquid's bucket and bottle given to a page that shows the liquid itself: looked up by either - which is what a player has in
     * hand - the page is found. Not shown on it.
     */
    static void held(IRecipeLayoutBuilder builder, RecipeIngredientRole role, Fluid fluid) {
        var unseen = builder.addInvisibleIngredients(role);
        unseen.addItemStack(new ItemStack(fluid.getBucket()));
        ItemStack bottle = Bottles.filled(fluid);
        if (!bottle.isEmpty()) {
            unseen.addItemStack(bottle);
        }
    }

    public static class DistilCategory extends AbstractRecipeCategory<Distil> {
        public DistilCategory(IGuiHelper gui) {
            super(DISTILLATION, Component.translatable("jei.nookworks.distillation"), icon(gui, ModItems.DISTILLER.get()), W + 10, H + 18);
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, Distil r, IFocusGroup focuses) {
            builder.addInputSlot(1, 5).setStandardSlotBackground().addItemStack(r.input());
            if (DistillerBlockEntity.pours(r.input()) && r.recipe().result().map(h -> h.value() == ModOil.METHANOL.get()).orElse(false)) {
                // wood vinegar, poured into its tank or piped in, distils to methanol in its tank and water, a bucket's
                // worth a run (since the play-test after 1.5)
                int run = DistillerBlockEntity.WOOD_VINEGAR_RUN;
                long methanol = (long) OilFluids.BOTTLE * r.recipe().count();
                held(builder, RecipeIngredientRole.INPUT, OilFluids.WOOD_VINEGAR.get());
                held(builder, RecipeIngredientRole.OUTPUT, OilFluids.METHANOL.get());
                builder.addInputSlot(1, 24).setStandardSlotBackground().addFluidStack(OilFluids.WOOD_VINEGAR.get(), run)
                        .setFluidRenderer(run, false, 16, 16);
                builder.addOutputSlot(61, 5).setStandardSlotBackground().addFluidStack(OilFluids.METHANOL.get(), methanol)
                        .setFluidRenderer(run, false, 16, 16);
                builder.addOutputSlot(83, 5).setStandardSlotBackground().addFluidStack(net.minecraft.world.level.material.Fluids.WATER, run - methanol)
                        .setFluidRenderer(run, false, 16, 16);
            } else if (r.recipe().result().isPresent()) {
                boolean two = r.recipe().result().get().value() == ModOil.METHANOL.get();
                IRecipeSlotBuilder made = builder.addOutputSlot(61, 5).addItemStack(new ItemStack(r.recipe().result().get(), r.recipe().count()));
                if (!two) {
                    made.setOutputSlotBackground();
                } else {
                    made.setStandardSlotBackground();
                    // or as the liquid, into a pipe or tank beside the Distiller, the bottle back empty (since 1.5)
                    builder.addOutputSlot(83, 5).setStandardSlotBackground()
                            .addFluidStack(OilFluids.METHANOL.get(), (long) OilFluids.BOTTLE * r.recipe().count())
                            .setFluidRenderer(OilFluids.BOTTLE, false, 16, 16);
                }
            } else if (r.recipe().lootTable().isPresent()) {
                var key = r.recipe().lootTable().get().location();
                var drops = LootSummaries.get(key);
                for (int i = 0; i < drops.size(); i++) {
                    var drop = drops.get(i);
                    int cell = r.recipe().mercury() > 0 ? i + 1 : i; // the mercury stands first
                    String chance = String.format(Locale.ROOT, "%.2f%%", drop.chance() * 100);
                    builder.addOutputSlot(61 + (cell % 5) * 18, 1 + (cell / 5) * 18).setStandardSlotBackground().addItemStack(drop.stack())
                            .addRichTooltipCallback((view, tooltip) -> tooltip.add(
                                    Component.translatable("jei.nookworks.sifting.chance", 1, chance).withStyle(ChatFormatting.GOLD)));
                }
            }
            if (r.recipe().mercury() > 0) {
                // recovered mercury - none from wood vinegar, which is no amalgam: no bucket there, or JEI would name it
                // a way to mercury. With what comes out, on the arrow's right: under what goes in it was read as put in too
                // (played from nothing, 2026-12-14)
                boolean many = r.recipe().lootTable().isPresent();
                builder.addOutputSlot(many ? 61 : 89, many ? 1 : 5).setStandardSlotBackground().addItemLike(ModItems.MERCURY_BUCKET.get());
            }
        }

        @Override
        public void createRecipeExtras(IRecipeExtrasBuilder builder, Distil r, IFocusGroup focuses) {
            builder.addAnimatedRecipeArrow(120, 26, 5);
            if (r.recipe().mercury() > 0) {
                text(builder, Component.translatable("jei.nookworks.mercury_back", r.recipe().mercury()), 1, 46);
            }
            if (r.recipe().bonusChance() > 0) {
                text(builder, Component.translatable("jei.nookworks.bonus", Math.round(r.recipe().bonusChance() * 100), r.recipe().bonus()), 1, 32);
            }
        }
    }

    private static IDrawable icon(IGuiHelper gui, ItemLike item) {
        return gui.createDrawableItemLike(item);
    }

    private MercuryCategories() {}
}

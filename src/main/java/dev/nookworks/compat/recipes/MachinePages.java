package dev.nookworks.compat.recipes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import dev.nookworks.block.entity.SifterBlockEntity;
import dev.nookworks.feature.Features;
import dev.nookworks.label.LabelItem;
import dev.nookworks.machine.CrusherBlockEntity;
import dev.nookworks.machine.CrushingRecipe;
import dev.nookworks.machine.Electrolysis;
import dev.nookworks.machine.LootSummaries;
import dev.nookworks.machine.MachineTuning;
import dev.nookworks.mobcapture.MobBottleItem;
import dev.nookworks.poster.PosterVariant;
import dev.nookworks.poster.Posters;
import dev.nookworks.poster.PrintingPressBlockEntity;
import dev.nookworks.recycling.RecyclingRecipe;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModRecycling;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.common.Tags;
import net.minecraft.world.level.Level;

/** The pages of the machines that grind, sift, take apart, brew and print. */
public final class MachinePages {
    /** One thing in, one stack out. */
    public record Crushing(ItemStack input, ItemStack output) {}

    public record Recycling(ItemStack input, ItemStack output, float average, int ticks) {}

    public record Electrolysing(ItemStack input, Electrolysis recipe) {}

    /** One input's table; {@code fine} when it is the table rolled through the Brass Mesh. */
    public record Sifting(ItemStack input, List<LootSummaries.Drop> drops, boolean fine) {}

    /** The mob whose spawn egg is brewed. */
    public record Brewing(EntityType<?> mob) {}

    /** A design to print with what its inks come to, or {@link PrintingPressBlockEntity#LABEL} for labels. */
    public record Print(ResourceLocation design, List<Item> inks) {
        boolean labels() {
            return PrintingPressBlockEntity.LABEL.equals(this.design);
        }
    }

    private static final int SIFTING_COLUMNS = 6;
    /** Rows of results: the biggest tables of ours give 20 things. A data pack's bigger one shares out its last slot. */
    private static final int SIFTING_ROWS = 4;

    /** Crusher: one item in, one stack out (data map {@code nookworks:crushing}). */
    public static final RecipePage<Crushing> CRUSHING = new RecipePage<>("crushing", Crushing.class,
            Component.translatable("block.nookworks.crusher"), ModItems.CRUSHER.get(), 82, 26, ModItems.CRUSHER.get(),
            RecipePage.at(ModItems.CRUSHER.get()), level -> crushing(), MachinePages::lay);

    /**
     * Recycler: a piece of metal junk in, half its metal back (data map {@code nookworks:recycling}). The output shows what
     * a new piece gives, rounded; its tooltip gives the average, which can be a fraction (a rail is three eighths of an
     * ingot), and on gear that wears says a worn piece gives less.
     */
    public static final RecipePage<Recycling> RECYCLING = new RecipePage<>("recycling", Recycling.class,
            Component.translatable("block.nookworks.recycler"), ModRecycling.RECYCLER_ITEM.get(), 82, 26, ModRecycling.RECYCLER_ITEM.get(),
            RecipePage.at(ModRecycling.RECYCLER_ITEM.get()), level -> recycling(), MachinePages::lay);

    /** Electrolytic Cell: one item in, what the current makes of it out, with the water it takes and any mercury it loses. */
    public static final RecipePage<Electrolysing> ELECTROLYSIS = new RecipePage<>("electrolysis", Electrolysing.class,
            Component.translatable("block.nookworks.electrolytic_cell"), ModItems.ELECTROLYTIC_CELL.get(), 160, 47, ModItems.ELECTROLYTIC_CELL.get(),
            RecipePage.at(ModItems.ELECTROLYTIC_CELL.get()), level -> electrolysis(), MachinePages::lay);

    /**
     * Sifter: possible results with their chance, from the tables the server plays with (see {@link LootSummaries}): a
     * data pack's changes show here, and so does another item a pack has made siftable.
     */
    public static final RecipePage<Sifting> SIFTING = new RecipePage<>("sifting", Sifting.class,
            Component.translatable("block.nookworks.sifter"), ModItems.SIFTER.get(), 160, SIFTING_ROWS * 18 + 2, ModItems.SIFTER.get(),
            RecipePage.at(ModItems.SIFTER.get()), level -> sifting(), MachinePages::lay);

    /** Spawn Egg Brewer: a Mob Bottle holding the mob + an egg (+ blaze powder as fuel) = its spawn egg. */
    public static final RecipePage<Brewing> BREWING = new RecipePage<>("spawn_egg_brewing", Brewing.class,
            Component.translatable("block.nookworks.spawn_egg_brewer"), ModItems.SPAWN_EGG_BREWER.get(), 120, 40, ModItems.SPAWN_EGG_BREWER.get(),
            RecipePage.at(ModItems.SPAWN_EGG_BREWER.get()), level -> brewing(), MachinePages::lay);

    /**
     * The Printing Press: a sheet of Fine Paper and the design's inks make a copy of a poster; with a sample in its slot,
     * the same sheet and a drop of each ink make eight labels of it. The labels' page shows a few samples, each with the
     * labels it makes, turning over together.
     */
    public static final RecipePage<Print> PRINTING = new RecipePage<>("printing", Print.class,
            Component.translatable("block.nookworks.printing_press"), ModItems.PRINTING_PRESS.get(), 130, 40, ModItems.PRINTING_PRESS.get(),
            RecipePage.at(ModItems.PRINTING_PRESS.get()), MachinePages::printing, MachinePages::lay);

    /** What the labels' page shows being printed. Any item can be; these are only examples. */
    private static final List<Item> SAMPLES = List.of(Items.COBBLESTONE, Items.OAK_LOG, Items.IRON_INGOT, Items.WHEAT,
            Items.REDSTONE, Items.COAL, Items.GLASS, Items.STRING);

    private MachinePages() {}

    // ---- crushing ----

    private static List<Crushing> crushing() {
        List<Crushing> list = new ArrayList<>();
        BuiltInRegistries.ITEM.holders().forEach(holder -> {
            // The Crusher's own lookup: a tag recipe nothing fills is not a recipe (without an industrial mod there
            // is no iron dust), nor one that makes a part's item with the part off (flour, with the kitchen off) -
            // a viewer must not offer a grind that the Crusher would refuse.
            CrushingRecipe recipe = CrushingRecipe.of(new ItemStack(holder));
            if (recipe != null && Features.enabled(holder.value())) {
                ItemStack out = recipe.output();
                if (new ItemStack(holder).isDamageableItem()) { // new gear: the most it gives back (worn, less)
                    out = out.copyWithCount(Math.max(1, (int) Math.ceil(out.getCount() * CrushingRecipe.GEAR_RECOVERY)));
                }
                list.add(new Crushing(new ItemStack(holder), out));
            }
        });
        return list;
    }

    private static void lay(Crushing recipe, PageLayout page) {
        page.input(1, 5).item(recipe.input());
        page.output(61, 5).large().item(recipe.output());
        page.arrow(26, 5, CrusherBlockEntity.TICKS_PER_ITEM);
    }

    // ---- recycling ----

    /** Every piece the Recycler takes, as the Recycler itself looks it up. */
    private static List<Recycling> recycling() {
        List<Recycling> list = new ArrayList<>();
        List<Recycling> aged = new ArrayList<>();
        BuiltInRegistries.ITEM.holders().forEach(holder -> {
            ItemStack input = new ItemStack(holder);
            RecyclingRecipe recipe = Features.enabled(holder.value()) ? RecyclingRecipe.of(input) : null;
            if (recipe != null) {
                float average = recipe.expected();
                // copper junk's weathered and waxed forms after the rest, not eight copper bars on the first page
                String path = holder.key().location().getPath();
                (path.startsWith("waxed_") || path.startsWith("exposed_") || path.startsWith("weathered_") || path.startsWith("oxidized_")
                        ? aged : list).add(new Recycling(input, new ItemStack(recipe.result(), Math.max(1, Math.min(64, Math.round(average)))), average,
                        recipe.ticks()));
            }
        });
        list.addAll(aged);
        return list;
    }

    private static void lay(Recycling recipe, PageLayout page) {
        page.input(1, 5).item(recipe.input());
        page.output(61, 5).large().item(recipe.output()).tip(shown -> {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.translatable("jei.nookworks.recycling.average", figure(recipe.average())).withStyle(ChatFormatting.GRAY));
            if (recipe.input().isDamageableItem()) {
                lines.add(Component.translatable("jei.nookworks.recycling.worn").withStyle(ChatFormatting.GRAY));
            }
            return lines;
        });
        page.arrow(26, 5, recipe.ticks());
    }

    /** 4, 22.5, 0.19: whole numbers bare, the rest to two places at most. */
    private static String figure(float value) {
        return new BigDecimal(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    // ---- electrolysis ----

    private static List<Electrolysing> electrolysis() {
        List<Electrolysing> list = new ArrayList<>();
        BuiltInRegistries.ITEM.holders().forEach(holder -> {
            Electrolysis recipe = Features.enabled(holder.value()) ? Electrolysis.of(new ItemStack(holder)) : null;
            if (recipe != null) {
                list.add(new Electrolysing(new ItemStack(holder), recipe));
            }
        });
        return list;
    }

    private static void lay(Electrolysing r, PageLayout page) {
        page.input(1, 5).item(r.input());
        page.output(61, 5).large().item(r.recipe().output());
        page.arrow(26, 5, 100);
        List<Component> lines = new ArrayList<>();
        if (r.recipe().bonusChance() > 0) {
            lines.add(Component.translatable("jei.nookworks.bonus", Math.round(r.recipe().bonusChance() * 100), r.recipe().bonus()));
        }
        lines.add(Component.translatable("jei.nookworks.electrolysis.water", r.recipe().water()));
        if (r.recipe().needsMercury()) {
            lines.add(Component.translatable("jei.nookworks.electrolysis.mercury", r.recipe().mercury()));
        }
        int y = 28; // under the output's frame
        for (Component line : lines) {
            page.text(line, 1, y, 159);
            y += 9;
        }
    }

    // ---- sifting ----

    private static List<Sifting> sifting() {
        List<Sifting> list = new ArrayList<>();
        for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(SifterBlockEntity.SIFTABLE)) {
            ResourceLocation id = holder.unwrapKey().orElseThrow().location();
            for (boolean fine : new boolean[] {false, true}) {
                List<LootSummaries.Drop> drops = LootSummaries.sifted(id, fine);
                if (!drops.isEmpty()) {
                    list.add(new Sifting(new ItemStack(holder), drops, fine));
                }
            }
        }
        return list;
    }

    private static void lay(Sifting recipe, PageLayout page) {
        int middle = (SIFTING_ROWS - 2) * 9; // the input and the arrow stand at the middle of the rows
        page.input(1, middle + (recipe.fine() ? 1 : 14)).item(recipe.input());
        if (recipe.fine()) {
            page.input(1, middle + 24).item(ModItems.BRASS_MESH.get())
                    .tip(Component.translatable("jei.nookworks.sifting.fine").withStyle(ChatFormatting.GOLD));
        }
        int slots = SIFTING_COLUMNS * SIFTING_ROWS;
        List<LootSummaries.Drop> drops = recipe.drops();
        // beside the arrow, however few there are
        int top = 1 + (SIFTING_ROWS - Math.min(SIFTING_ROWS, (drops.size() + SIFTING_COLUMNS - 1) / SIFTING_COLUMNS)) * 9;
        for (int i = 0; i < Math.min(drops.size(), slots); i++) {
            // the last slot takes turns with whatever did not fit, each with its own odds
            List<LootSummaries.Drop> here = i == slots - 1 ? drops.subList(i, drops.size()) : List.of(drops.get(i));
            // plain slots: a viewer's own for a result alone is 26 px wide, and in a grid of 18 each covered a side of the one before it
            page.output(52 + (i % SIFTING_COLUMNS) * 18, top + (i / SIFTING_COLUMNS) * 18)
                    .items(here.stream().map(LootSummaries.Drop::stack).toList())
                    .tip(shown -> here.stream().filter(drop -> ItemStack.isSameItemSameComponents(drop.stack(), shown)).findFirst()
                            .map(drop -> List.<Component>of(Component.translatable("jei.nookworks.sifting.chance", drop.countText(),
                                    LootSummaries.chanceText(drop.chance())).withStyle(ChatFormatting.GOLD))).orElse(List.of()));
        }
        page.stillArrow(23, 14 + middle);
    }

    // ---- brewing spawn eggs ----

    private static List<Brewing> brewing() {
        List<Brewing> list = new ArrayList<>();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            if (MobBottleItem.bottleable(type)) { // only what a bottle will take: the rule the bottle itself uses
                list.add(new Brewing(type));
            }
        }
        return list;
    }

    private static void lay(Brewing recipe, PageLayout page) {
        page.input(1, 1).item(MobBottleItem.filled(recipe.mob()));
        page.input(1, 21).anyOf(Ingredient.of(Tags.Items.EGGS)); // 1.21.1 has no #minecraft:eggs: the common tag the Brewer takes
        page.input(30, 21).item(Items.BLAZE_POWDER);
        MobBottleItem.spawnEgg(recipe.mob()).ifPresent(egg -> page.output(98, 11).large().item(new ItemStack(egg)));
        page.arrow(62, 11, 200);
    }

    // ---- printing ----

    private static List<Print> printing(@Nullable Level level) {
        List<Print> list = new ArrayList<>();
        list.add(new Print(PrintingPressBlockEntity.LABEL, PosterVariant.PROCESS_INKS));
        if (level != null) {
            Posters.ids(level.registryAccess()).forEach(id -> {
                PosterVariant design = Posters.get(level, id);
                list.add(new Print(id, design == null ? PosterVariant.PROCESS_INKS : design.inkCost()));
            });
        }
        return list;
    }

    private static void lay(Print print, PageLayout page) {
        page.input(1, 1).item(new ItemStack(ModItems.FINE_PAPER.get(), PosterVariant.PAPER_PER_COPY));
        Map<Item, Integer> counts = new LinkedHashMap<>();
        print.inks().forEach(ink -> counts.merge(ink, 1, Integer::sum));
        int x = 1;
        for (var ink : counts.entrySet()) {
            page.input(x, 21).item(new ItemStack(ink.getKey(), ink.getValue()));
            x += 18;
        }
        if (print.labels()) {
            PageLayout.Slot sample = page.input(37, 1).items(SAMPLES.stream().map(ItemStack::new).toList())
                    .tip(Component.translatable("gui.nookworks.printing_press.sample.hint").withStyle(ChatFormatting.GRAY));
            PageLayout.Slot out = page.output(110, 11).large().items(SAMPLES.stream()
                    .map(item -> LabelItem.of(new ItemStack(item)).copyWithCount(PrintingPressBlockEntity.LABELS_PER_COPY)).toList());
            page.together(sample, out);
        } else {
            page.output(110, 11).large().item(Posters.item(print.design()));
        }
        page.arrow(80, 11, MachineTuning.time(PrintingPressBlockEntity.TICKS));
    }
}

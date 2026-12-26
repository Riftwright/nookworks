package dev.nookworks.compat.recipes;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Decimals;
import dev.nookworks.compat.recipes.PageLayout.Role;
import dev.nookworks.cooking.HandWork;
import dev.nookworks.cooking.PicklingRecipe;
import dev.nookworks.cooking.PotRecipe;
import dev.nookworks.cooking.TrayBlockEntity;
import dev.nookworks.crop.RicePolisherBlockEntity;
import dev.nookworks.feature.Features;
import dev.nookworks.oil.OilFluids;
import dev.nookworks.oil.PressingRecipe;
import dev.nookworks.registry.ModCooking;
import dev.nookworks.registry.ModCrops;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModKitchen;
import dev.nookworks.registry.ModOil;
import dev.nookworks.registry.ModRope;
import dev.nookworks.rope.Drying;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.registries.datamaps.DataMapType;

/**
 * The pages of the kitchen and the hand-worked machines: what the Iron Pot cooks (its recipes, a datapack
 * registry), what the Oil Press gets out of a seed and the Nukadoko makes of a vegetable (data maps), what the
 * Rice Polisher makes of brown rice, what dries hung on a rope in the sun (a data map), and dough rising on a tray.
 */
public final class KitchenPages {
    public record Pressing(ItemStack input, PressingRecipe recipe) {}

    public record Pickling(ItemStack input, PicklingRecipe recipe) {}

    public record Polishing(ItemStack input) {}

    /** One entry of a hand machine's data map ({@link HandWork}). */
    public record HandWorking(ItemStack input, HandWork work) {}

    /** What dries into {@code result} hung in the sun for {@code ticks}: every input of the data map that does so. */
    public record Dried(List<ItemStack> inputs, ItemStack result, int ticks) {}

    /** Dough set down on a Wooden Tray, and what it has risen into after {@code ticks}. */
    public record Rising(ItemStack input, ItemStack result, int ticks) {}

    /**
     * The Iron Pot: up to six ingredients (each as many as a batch takes), the water or oil it cooks in and how much a
     * batch takes, what it is served into if anything, and the dish.
     */
    public static final RecipePage<PotRecipe> POT = pot("iron_pot", "block.nookworks.iron_pot", ModCooking.IRON_POT_ITEM.get(), false);
    /** The Frying Pan's recipes ({@code "pan": true}): its own page, as it cooks only those. */
    public static final RecipePage<PotRecipe> PAN = pot("frying_pan", "block.nookworks.frying_pan", ModCooking.FRYING_PAN_ITEM.get(), true);

    /** The Oil Press: a seed, the oil it gives after so many turns of the handle, and the cake it may leave. */
    public static final RecipePage<Pressing> PRESSING = new RecipePage<>("pressing", Pressing.class,
            Component.translatable("block.nookworks.oil_press"), ModOil.OIL_PRESS_ITEM.get(), 120, 48, ModOil.OIL_PRESS_ITEM.get(),
            RecipePage.at(ModOil.OIL_PRESS_ITEM.get(), ModOil.MOTOR_ITEM.get()),
            all((stack, item) -> {
                PressingRecipe recipe = item.builtInRegistryHolder().getData(PressingRecipe.DATA_MAP);
                return recipe == null ? null : new Pressing(stack, recipe);  // not corn or rice bran with the kitchen off
            }), KitchenPages::lay);

    /** The Nukadoko: a vegetable pushed into the bran, and the pickle it is after so long. */
    public static final RecipePage<Pickling> PICKLING = new RecipePage<>("pickling", Pickling.class,
            Component.translatable("block.nookworks.nukadoko"), ModCooking.NUKADOKO_ITEM.get(), 100, 40, ModCooking.NUKADOKO_ITEM.get(),
            RecipePage.at(ModCooking.NUKADOKO_ITEM.get()),
            all((stack, item) -> {
                PicklingRecipe recipe = PicklingRecipe.of(stack);
                return recipe == null ? null : new Pickling(stack, recipe);
            }), KitchenPages::lay);

    /** The Rice Polisher: brown rice in, white rice out, and a bran for every so many grains. */
    public static final RecipePage<Polishing> POLISHING = new RecipePage<>("polishing", Polishing.class,
            Component.translatable("block.nookworks.rice_polisher"), ModCrops.RICE_POLISHER_ITEM.get(), 120, 40, ModCrops.RICE_POLISHER_ITEM.get(),
            RecipePage.at(ModCrops.RICE_POLISHER_ITEM.get(), ModOil.MOTOR_ITEM.get()), level -> polishing(), KitchenPages::lay);

    public static final RecipePage<HandWorking> MILLING = hand("milling", "block.nookworks.hand_quern", ModKitchen.HAND_QUERN_ITEM.get(), HandWork.MILLING);
    public static final RecipePage<HandWorking> NOODLE_MAKING = hand("noodle_making", "block.nookworks.noodle_maker", ModKitchen.NOODLE_MAKER_ITEM.get(),
            HandWork.NOODLE_MAKING);

    /** Hung on a Thin Rope out in the sun: what goes up, what comes down, and how much sunshine it takes. */
    public static final RecipePage<Dried> DRYING = new RecipePage<>("drying", Dried.class,
            Component.translatable("jei.nookworks.drying"), ModItems.THIN_ROPE.get(), 140, 60, null,
            List.of(List.of(ModItems.THIN_ROPE.get()), List.of(ModRope.THIN_CHAIN.get())), level -> drying(), KitchenPages::lay);

    /** Dough on a Wooden Tray, left to rise. */
    public static final RecipePage<Rising> RISING = new RecipePage<>("rising", Rising.class,
            Component.translatable("jei.nookworks.rising"), ModKitchen.WOODEN_TRAY_ITEM.get(), 100, 40, ModKitchen.WOODEN_TRAY_ITEM.get(),
            RecipePage.at(ModKitchen.WOODEN_TRAY_ITEM.get()),
            level -> List.of(new Rising(new ItemStack(ModKitchen.BREAD_DOUGH.get()), new ItemStack(ModKitchen.RISEN_DOUGH.get()), TrayBlockEntity.RISE_TICKS)),
            KitchenPages::lay);

    private KitchenPages() {}

    /** One recipe for each item whose part is on and that {@code recipe} makes one of (null: none). */
    private static <T> Function<@Nullable Level, List<T>> all(java.util.function.BiFunction<ItemStack, Item, @Nullable T> recipe) {
        return level -> {
            List<T> list = new ArrayList<>();
            BuiltInRegistries.ITEM.holders().forEach(holder -> {
                T made = Features.enabled(holder.value()) ? recipe.apply(new ItemStack(holder), holder.value()) : null;
                if (made != null) {
                    list.add(made);
                }
            });
            return list;
        };
    }

    /** "12 s", "10 min": how long something takes, from ticks. */
    static Component duration(int ticks) {
        int seconds = ticks / 20;
        return seconds >= 120 ? Component.translatable("jei.nookworks.minutes", seconds / 60)
                : Component.translatable("jei.nookworks.seconds", seconds);
    }

    // ---- the pot and the pan ----

    private static RecipePage<PotRecipe> pot(String id, String title, ItemLike pot, boolean pan) {
        return new RecipePage<>(id, PotRecipe.class, Component.translatable(title), pot, 132, 58, pot, RecipePage.at(pot),
                level -> level == null ? List.of() : PotRecipe.all(level).stream().map(RecipeHolder::value).filter(r -> r.pan() == pan).toList(),
                KitchenPages::lay);
    }

    private static void lay(PotRecipe recipe, PageLayout page) {
        int across = recipe.ingredients().size() > 6 ? 4 : 3; // a pack's recipe may have eight: two were left out
        for (int i = 0; i < recipe.ingredients().size(); i++) {
            PotRecipe.Part part = recipe.ingredients().get(i);
            page.input(1 + (i % across) * 18, 1 + (i / across) * 18)
                    .items(java.util.Arrays.stream(part.ingredient().getItems()).map(s -> new ItemStack(s.getItemHolder(), part.count())).toList());
        }
        page.input(1, 40).fluid(recipe.liquid().fluid(), recipe.amount(), Math.max(1, recipe.amount())); // the slot full: how much is in the text beside it
        recipe.container().ifPresent(item -> page.input(64, 40).item(new ItemStack(item)));
        page.output(110, 10).large().item(new ItemStack(recipe.result().item(), recipe.result().count()));
        page.arrow(78, 10, Math.max(20, recipe.time()));
        page.text(duration(recipe.time()), 76, 28, 40);
        page.text(Component.translatable("jei.nookworks.millibuckets", Decimals.grouped(recipe.amount())), 20, 44, 42);
    }

    // ---- the hand machines ----

    private static void lay(Pressing r, PageLayout page) {
        page.input(1, 5).item(r.input());
        page.output(61, 5).fluid(OilFluids.SOURCE.get(), r.recipe().oil(), Math.max(1, r.recipe().oil()));
        page.held(Role.OUTPUT, OilFluids.SOURCE.get());
        if (r.recipe().cake() > 0) {
            String chance = String.format(Locale.ROOT, "%.0f%%", r.recipe().cake() * 100);
            page.output(83, 5).item(new ItemStack(ModOil.OIL_CAKE.get()))
                    .tip(Component.translatable("jei.nookworks.chance", chance).withStyle(ChatFormatting.GOLD));
        }
        page.stillArrow(26, 5);
        page.text(Component.translatable("jei.nookworks.millibuckets", Decimals.grouped(r.recipe().oil())), 61, 25, 58);
        page.text(Component.translatable("jei.nookworks.turns", r.recipe().turns()), 1, 37, 118);
    }

    private static List<Polishing> polishing() {
        List<Polishing> list = new ArrayList<>();
        for (var h : BuiltInRegistries.ITEM.getTagOrEmpty(RicePolisherBlockEntity.RICE)) {
            list.add(new Polishing(new ItemStack(h)));
        }
        return list;
    }

    private static void lay(Polishing r, PageLayout page) {
        page.input(1, 5).item(r.input());
        page.output(61, 5).item(new ItemStack(ModCrops.WHITE_RICE.get()));
        page.output(83, 5).item(new ItemStack(ModCrops.RICE_BRAN.get()))
                .tip(Component.translatable("jei.nookworks.polishing.bran", RicePolisherBlockEntity.GRAINS_PER_BRAN).withStyle(ChatFormatting.GOLD));
        page.stillArrow(26, 5);
        page.text(Component.translatable("jei.nookworks.turns", RicePolisherBlockEntity.TURNS), 1, 28, 118);
    }

    /** A hand-cranked machine: what goes in, what comes out, and how many turns it takes; a Motor turns it too. */
    private static RecipePage<HandWorking> hand(String id, String title, ItemLike machine, DataMapType<Item, HandWork> work) {
        return new RecipePage<>(id, HandWorking.class, Component.translatable(title), machine, 120, 40, machine,
                RecipePage.at(machine, ModOil.MOTOR_ITEM.get()),
                all((stack, item) -> {
                    HandWork recipe = HandWork.of(work, stack);
                    return recipe == null ? null : new HandWorking(stack, recipe);
                }), KitchenPages::lay);
    }

    private static void lay(HandWorking r, PageLayout page) {
        page.input(1, 5).item(r.input());
        page.output(61, 5).large().item(r.work().output());
        page.stillArrow(26, 5);
        page.text(Component.translatable("jei.nookworks.turns", r.work().turns()), 1, 28, 118);
    }

    // ---- left to themselves ----

    private static void lay(Pickling r, PageLayout page) {
        page.input(1, 5).item(r.input());
        page.output(61, 5).large().item(new ItemStack(r.recipe().result()));
        page.arrow(26, 5, 200);
        page.text(duration(r.recipe().time()), 1, 28, 98);
    }

    /**
     * Everything the drying data map names, gathered by what it dries into and how long it takes: the raw fish of
     * every mod in one page, as they all come out Dried Fish. None with neither the Thin Rope nor the Thin Chain in the world.
     */
    private static List<Dried> drying() {
        if (!Features.enabled(ModItems.THIN_ROPE.get()) && !Features.enabled(ModRope.THIN_CHAIN.get().asItem())) {
            return List.of();
        }
        Map<List<Object>, List<ItemStack>> byResult = new LinkedHashMap<>();
        Map<List<Object>, Drying> what = new HashMap<>();
        BuiltInRegistries.ITEM.holders().forEach(h -> {
            Drying drying = Features.enabled(h.value()) ? Drying.of(h) : null;
            if (drying != null) {
                List<Object> key = List.of(drying.result().value(), drying.ticks());
                byResult.computeIfAbsent(key, k -> new ArrayList<>()).add(new ItemStack(h));
                what.put(key, drying);
            }
        });
        List<Dried> list = new ArrayList<>();
        byResult.forEach((key, inputs) -> list.add(new Dried(inputs, new ItemStack(what.get(key).result()), what.get(key).ticks())));
        return list;
    }

    private static void lay(Dried r, PageLayout page) {
        page.input(1, 5).items(r.inputs());
        page.output(61, 5).large().item(r.result());
        page.arrow(26, 5, 200);
        page.text(Component.translatable("jei.nookworks.drying.time", duration(r.ticks())), 1, 28, 138);
        page.text(Component.translatable("jei.nookworks.drying.how"), 1, 39, 138, 20);
    }

    private static void lay(Rising r, PageLayout page) {
        page.input(1, 5).item(r.input());
        page.output(61, 5).large().item(r.result());
        page.arrow(26, 5, 200);
        page.text(duration(r.ticks()), 1, 28, 98);
    }
}

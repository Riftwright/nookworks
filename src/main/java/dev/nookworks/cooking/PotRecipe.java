package dev.nookworks.cooking;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import dev.nookworks.Nookworks;
import dev.nookworks.oil.OilFluids;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import dev.nookworks.port.recipe.RecipeSerializers;

/**
 * Something the Iron Pot cooks: these ingredients in {@code amount} mB of water (boiled: rice, soup) or oil (fried or
 * stir-fried), heated for {@code time} ticks, make {@code result}. A pot holding several times the ingredients (and the
 * liquid) cooks several batches at once. A dish with a {@code container} is ladled out into it (a bowl, a glass
 * bottle) a serving at a time; anything else is taken out by hand, all at once.
 * <p>
 * An ordinary recipe of its own type, {@code nookworks:pot} (the user, 2026-10-01): a data pack's /reload changes them,
 * and KubeJS, CraftTweaker and the like add and take them away as any other recipe. Ours are in
 * {@code data/nookworks/recipe/pot/}:
 * <pre>{"type": "nookworks:pot", "ingredients": [{"ingredient": "nookworks:white_rice", "count": 1}], "liquid": "water",
 *  "amount": 250, "time": 300, "container": "minecraft:bowl", "result": {"id": "nookworks:cooked_rice", "count": 1}}</pre>
 * The server sends them to each player on joining and on a /reload, for JEI and for a client's own guesses.
 */
public record PotRecipe(List<Part> ingredients, Liquid liquid, int amount, int time, Optional<Holder<Item>> container,
        Result result, boolean pan, Optional<Integer> color) implements Recipe<PotRecipe.Input> {
    /** A recipe of the pot itself, its water or oil left its own colour: as every recipe was before the Frying Pan. */
    public PotRecipe(List<Part> ingredients, Liquid liquid, int amount, int time, Optional<Holder<Item>> container, Result result) {
        this(ingredients, liquid, amount, time, container, result, false, Optional.empty());
    }

    /** A colour as "#rrggbb". */
    private static final Codec<Integer> HEX = Codec.STRING.comapFlatMap(s -> {
        try {
            return com.mojang.serialization.DataResult.success(Integer.parseInt(s.startsWith("#") ? s.substring(1) : s, 16) & 0xFFFFFF);
        } catch (NumberFormatException e) {
            return com.mojang.serialization.DataResult.error(() -> "Not a color (#rrggbb): " + s);
        }
    }, c -> String.format("#%06x", c));

    /** What the pot holds: its ingredients, and how much of which liquid. */
    public record Input(List<ItemStack> contents, @Nullable Liquid liquid, int held) implements RecipeInput {
        @Override
        public ItemStack getItem(int index) {
            return this.contents.get(index);
        }

        @Override
        public int size() {
            return this.contents.size();
        }
    }

    /** What the pot cooks in. */
    public enum Liquid implements StringRepresentable {
        WATER("water"),
        OIL("oil");

        public static final Codec<Liquid> CODEC = StringRepresentable.fromEnum(Liquid::values);
        private final String name;

        Liquid(String name) {
            this.name = name;
        }

        public Fluid fluid() {
            return this == WATER ? Fluids.WATER : OilFluids.SOURCE.get();
        }

        /** The liquid this fluid is, or null for one the pot does not take. */
        public static @Nullable Liquid of(Fluid fluid) {
            return fluid == Fluids.WATER ? WATER : fluid == OilFluids.SOURCE.get() ? OIL : null;
        }

        @Override
        public String getSerializedName() {
            return this.name;
        }
    }

    /**
     * What a batch makes. An item and a count rather than an ItemStack: recipes are read with the registries, before
     * items have their components, when a stack cannot yet be built.
     */
    public record Result(Holder<Item> item, int count) {
        public static final Codec<Result> CODEC = RecordCodecBuilder.create(i -> i.group(
                BuiltInRegistries.ITEM.holderByNameCodec().fieldOf("id").forGetter(Result::item),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(Result::count)).apply(i, Result::new));

        /** The dish from {@code batches} batches. */
        public ItemStack stack(int batches) {
            return new ItemStack(this.item, Math.min(Item.ABSOLUTE_MAX_STACK_SIZE, this.count * batches));
        }
    }

    /** One ingredient and how many of it a batch takes. */
    public record Part(Ingredient ingredient, int count) {
        public static final Codec<Part> CODEC = RecordCodecBuilder.create(i -> i.group(
                Ingredient.CODEC.fieldOf("ingredient").forGetter(Part::ingredient),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(Part::count)).apply(i, Part::new));
    }

    public static final MapCodec<PotRecipe> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Part.CODEC.listOf(1, 8).fieldOf("ingredients").forGetter(PotRecipe::ingredients),
            Liquid.CODEC.fieldOf("liquid").forGetter(PotRecipe::liquid),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("amount", 0).forGetter(PotRecipe::amount),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("time", 200).forGetter(PotRecipe::time),
            BuiltInRegistries.ITEM.holderByNameCodec().optionalFieldOf("container").forGetter(PotRecipe::container),
            Result.CODEC.fieldOf("result").forGetter(PotRecipe::result),
            // trial (cooking review, 2026-11-14): "pan" for what the Frying Pan fries in a little oil, not the pot;
            // "color" for what the water turns as it cooks (a stew's white, a soup's amber), drawn by the pot
            Codec.BOOL.optionalFieldOf("pan", false).forGetter(PotRecipe::pan),
            HEX.optionalFieldOf("color").forGetter(PotRecipe::color)).apply(i, PotRecipe::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, PotRecipe> STREAM_CODEC = ByteBufCodecs.fromCodecWithRegistries(MAP_CODEC.codec());

    public static final DeferredRegister<RecipeType<?>> TYPES = DeferredRegister.create(Registries.RECIPE_TYPE, Nookworks.MODID);
    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, Nookworks.MODID);
    public static final DeferredHolder<RecipeType<?>, RecipeType<PotRecipe>> TYPE = TYPES.register("pot", () -> RecipeType.simple(Nookworks.id("pot")));
    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<PotRecipe>> SERIALIZER =
            SERIALIZERS.register("pot", () -> RecipeSerializers.of(MAP_CODEC, STREAM_CODEC));
    // PORT: 26.3 registers the pot's own recipe book category (nookworks:iron_pot, where nothing shows); 1.21.1 has no
    // registry of them, and a special recipe stays out of its book anyway

    /** The pot recipes the server last sent: what a client knows of them (for JEI, and to guess what goes in). */
    private static volatile List<RecipeHolder<PotRecipe>> received = List.of();
    /**
     * The server's pot recipes and the recipe manager they were read from: one list for as long as that manager lasts
     * (1.21.1 makes a new one on every /reload, and copies its list on every ask), so the same list stands for the same
     * recipes, as 26.3's recipe map does.
     */
    private static volatile @Nullable ServerRecipes serverRecipes;

    private record ServerRecipes(RecipeManager manager, List<RecipeHolder<PotRecipe>> recipes) {}

    // ---- as a recipe ----

    @Override
    public boolean matches(Input input, Level level) {
        return this.batches(input.contents(), input.liquid(), input.held()) > 0;
    }

    @Override
    public ItemStack assemble(Input input, HolderLookup.Provider registries) {
        return this.result.stack(this.batches(input.contents(), input.liquid(), input.held()));
    }

    /** No grid: it cooks by what is in the pot. */
    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return true;
    }

    /** One batch's dish (1.21.1 asks every recipe; the pot's own logic reads {@link #result}). */
    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return this.result.stack(1);
    }

    /** Worked by its own logic (what is in the pot), as vanilla's special recipes are: nothing to lay out in a grid. */
    @Override
    public boolean isSpecial() {
        return true;
    }

    @Override
    public boolean showNotification() {
        return false;
    }

    @Override
    public String getGroup() {
        return "";
    }

    @Override
    public RecipeSerializer<PotRecipe> getSerializer() {
        return SERIALIZER.get();
    }

    @Override
    public RecipeType<PotRecipe> getType() {
        return TYPE.get();
    }

    /**
     * How many batches of this recipe {@code contents} make in {@code held} mB of {@code liquid}, or 0 when they do not:
     * the liquid has to be the recipe's, and every item in the pot has to belong to the recipe (a stray one spoils
     * nothing, but the pot will not guess what it is for).
     */
    public int batches(List<ItemStack> contents, @Nullable Liquid liquid, int held) {
        return this.batches(contents, liquid, held, true);
    }

    /**
     * How many batches of this recipe its own things in {@code contents} make in {@code held} mB of {@code liquid},
     * whatever else lies in the vessel beside them: what cooks when the vessel holds the makings of more than one dish
     * ({@link #findTurn}).
     */
    public int batchesAmong(List<ItemStack> contents, @Nullable Liquid liquid, int held) {
        return this.batches(contents, liquid, held, false);
    }

    private int batches(List<ItemStack> contents, @Nullable Liquid liquid, int held, boolean alone) {
        if (liquid != this.liquid) {
            return 0;
        }
        int[] have = new int[this.ingredients.size()];
        for (ItemStack stack : contents) {
            if (stack.isEmpty()) {
                continue;
            }
            int part = this.partFor(stack);
            if (part < 0) {
                if (alone) {
                    return 0;
                }
                continue;
            }
            have[part] += stack.getCount();
        }
        int batches = this.amount > 0 ? held / this.amount : Integer.MAX_VALUE;
        for (int p = 0; p < have.length; p++) {
            batches = Math.min(batches, have[p] / this.ingredients.get(p).count());
        }
        if (batches == Integer.MAX_VALUE) {
            return 0;
        }
        // no more at once than a dish of 99 (the most a stack is saved with): what is over waits for the next
        return Math.min(batches, Math.max(1, Item.ABSOLUTE_MAX_STACK_SIZE / Math.max(1, this.result.count())));
    }

    /** Which part {@code stack} counts towards, or -1. */
    public int partFor(ItemStack stack) {
        for (int p = 0; p < this.ingredients.size(); p++) {
            if (this.ingredients.get(p).ingredient().test(stack)) {
                return p;
            }
        }
        return -1;
    }

    // PORT: 26.3 sends the pot recipes to every player on joining and on a /reload (OnDatapackSyncEvent.sendRecipes);
    // 1.21.1 sends every recipe to every client itself. So 26.3's sending them ahead for REI has no place here either: REI 16
    // builds its pages on the same event, after PotRecipesClient

    /** What a client was sent ({@code RecipesUpdatedEvent}, client side); none on leaving. */
    public static void received(Collection<RecipeHolder<PotRecipe>> recipes) {
        received = List.copyOf(recipes);
    }

    /** Every pot recipe: the server's own, or on a client those the server sent. */
    public static Collection<RecipeHolder<PotRecipe>> all(Level level) {
        return level instanceof ServerLevel server ? serverRecipes(server.getRecipeManager()) : received;
    }

    /**
     * Forgets the server's list, for a recipe manager whose recipes were changed in place ({@code replaceRecipes}: the
     * dishes Farmer's Delight's Cooking Pot brings, compat.farmersdelight.FdKitchen).
     */
    public static void forget() {
        serverRecipes = null;
    }

    private static List<RecipeHolder<PotRecipe>> serverRecipes(RecipeManager manager) {
        ServerRecipes known = serverRecipes;
        if (known == null || known.manager() != manager) {
            known = new ServerRecipes(manager, manager.getAllRecipesFor(TYPE.get()));
            serverRecipes = known;
        }
        return known.recipes();
    }

    /** The first recipe the contents cook as, with at least one batch; null if none. */
    public static @Nullable RecipeHolder<PotRecipe> find(Level level, List<ItemStack> contents, @Nullable Liquid liquid, int held) {
        return find(level, contents, liquid, held, false);
    }

    /** The same among the recipes of one vessel: the Frying Pan's ({@code pan}) or the pot's. */
    public static @Nullable RecipeHolder<PotRecipe> find(Level level, List<ItemStack> contents, @Nullable Liquid liquid, int held, boolean pan) {
        for (RecipeHolder<PotRecipe> holder : all(level)) {
            if (holder.value().pan() == pan && holder.value().batches(contents, liquid, held) > 0) {
                return holder;
            }
        }
        return null;
    }

    /**
     * What the vessel cooks now. The recipe every thing in it belongs to, as ever ({@link #find}); or, when it holds the
     * makings of more than one dish, one of them at a time (the user, 2026-11-14, of coated pork, coated fish and
     * doughnut dough in one pot of oil that cooked nothing and said so: 「鍋に違う種類を一緒に入れるなってことだよね？（別に
     * 一緒に入れてもよい気もするが…）」 - and of the two ways out, B, frying them in turn). The turn is the first dish
     * the vessel has all of, going by the order its things lie in (the order they went in); of two dishes that begin with
     * the same thing, the one of more kinds (a bowl of rice and an egg make fried rice before the egg fries alone), then
     * by name. The rest lie there until the dish is taken out, and then the next one cooks.
     */
    public static @Nullable RecipeHolder<PotRecipe> findTurn(Level level, List<ItemStack> contents, @Nullable Liquid liquid, int held, boolean pan) {
        RecipeHolder<PotRecipe> whole = find(level, contents, liquid, held, pan);
        if (whole != null) {
            return whole;
        }
        for (ItemStack first : contents) {
            if (first.isEmpty()) {
                continue;
            }
            RecipeHolder<PotRecipe> turn = null;
            for (RecipeHolder<PotRecipe> holder : all(level)) {
                PotRecipe recipe = holder.value();
                if (recipe.pan() != pan || recipe.partFor(first) < 0 || recipe.batchesAmong(contents, liquid, held) <= 0) {
                    continue;
                }
                int kinds = recipe.ingredients().size();
                int best = turn == null ? -1 : turn.value().ingredients().size();
                if (kinds > best || kinds == best && holder.id().compareTo(turn.id()) < 0) {
                    turn = holder;
                }
            }
            if (turn != null) {
                return turn;
            }
        }
        return null;
    }

    /** The first recipe of the vessel that makes {@code dish}, or null: what a dish waiting in it was cooked as. */
    public static @Nullable PotRecipe making(Level level, ItemStack dish, boolean pan) {
        for (RecipeHolder<PotRecipe> holder : all(level)) {
            if (holder.value().pan() == pan && dish.is(holder.value().result().item())) {
                return holder.value();
            }
        }
        return null;
    }

    /** The recipe {@code id} names, or null. */
    public static @Nullable PotRecipe byId(Level level, ResourceLocation id) {
        for (RecipeHolder<PotRecipe> holder : all(level)) {
            if (holder.id().equals(id)) {
                return holder.value();
            }
        }
        return null;
    }

    /** Whether any recipe takes this item: only those go in. */
    public static boolean isIngredient(Level level, ItemStack stack) {
        return isIngredient(level, stack, false);
    }

    /** Whether any recipe of the vessel takes this item. */
    public static boolean isIngredient(Level level, ItemStack stack, boolean pan) {
        return all(level).stream().anyMatch(holder -> holder.value().pan() == pan && holder.value().partFor(stack) >= 0);
    }
}

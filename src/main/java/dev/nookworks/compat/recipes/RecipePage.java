package dev.nookworks.compat.recipes;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.feature.Features;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;

/**
 * One kind of recipe page - a machine's work, or a job of one that has several - as every recipe viewer shows it: its name and
 * icon, how large it is, the machines it is done at, its recipes and how each is laid out.
 *
 * @param <T> one recipe of it
 */
public final class RecipePage<T> implements RecipePages.Opens {
    private final ResourceLocation id;
    private final Class<T> type;
    private final Component title;
    private final ItemLike icon;
    private final int width;
    private final int height;
    private final @Nullable ItemLike machine;
    private final List<List<ItemLike>> stations;
    private final Function<@Nullable Level, List<T>> recipes;
    private final BiConsumer<T, PageLayout> layout;

    /**
     * @param machine  the page's recipes go with it: none while its part is switched off, or nothing reaches it any more; null for
     *                 a page that sees to that itself
     * @param stations where it is done, those of one list told of together
     */
    RecipePage(String id, Class<T> type, Component title, ItemLike icon, int width, int height, @Nullable ItemLike machine,
            List<List<ItemLike>> stations, Function<@Nullable Level, List<T>> recipes, BiConsumer<T, PageLayout> layout) {
        this.id = Nookworks.id(id);
        this.type = type;
        this.title = title;
        this.icon = icon;
        this.width = width;
        this.height = height;
        this.machine = machine;
        this.stations = stations;
        this.recipes = recipes;
        this.layout = layout;
    }

    public ResourceLocation id() {
        return this.id;
    }

    /** The class of its recipes. */
    public Class<T> type() {
        return this.type;
    }

    public Component title() {
        return this.title;
    }

    public ItemLike icon() {
        return this.icon;
    }

    public int width() {
        return this.width;
    }

    public int height() {
        return this.height;
    }

    /** The machines it is done at whose part is on: no Grill or Iron Pot with the kitchen off. */
    public List<List<ItemLike>> stations() {
        return RecipePages.on(this.stations);
    }

    /** Its recipes in the world {@code level} (null outside one), as the machine itself looks them up. */
    public List<T> recipes(@Nullable Level level) {
        return this.machine == null || Features.enabled(this.machine.asItem()) ? this.recipes.apply(level) : List.of();
    }

    public PageLayout lay(T recipe) {
        PageLayout page = new PageLayout();
        this.layout.accept(recipe, page);
        return page;
    }

    /** One machine, or several told of together. */
    static List<List<ItemLike>> at(ItemLike... machines) {
        return List.of(List.of(machines));
    }
}

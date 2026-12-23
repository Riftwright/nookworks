package dev.nookworks.compat.recipes;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;

import dev.nookworks.fluid.Bottles;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.material.Fluid;

/**
 * One recipe's page as it is laid out: the slots and what each shows, the arrow, and the lines of text, each at its place
 * from the page's top left corner. A slot's place is that of the thing in it (16 x 16), its frame a pixel outside it.
 */
public final class PageLayout {
    /** The colour of a page's text, as vanilla writes on its screens. */
    public static final int TEXT = 0xFF404040;
    /** How high a line of text is given room. */
    public static final int LINE = 10;

    public enum Role { INPUT, OUTPUT }

    /** A slot: items it shows in turn, or a liquid. */
    public static final class Slot {
        public final Role role;
        public final int x;
        public final int y;
        private boolean large;
        private final List<ItemStack> items = new ArrayList<>();
        private @Nullable Ingredient ingredient;
        private @Nullable Fluid fluid;
        private long amount;
        private long full;
        private @Nullable Function<ItemStack, List<Component>> tip;

        private Slot(Role role, int x, int y) {
            this.role = role;
            this.x = x;
            this.y = y;
        }

        public Slot item(ItemStack stack) {
            this.items.add(stack);
            return this;
        }

        public Slot item(ItemLike item) {
            return item(new ItemStack(item));
        }

        /** Shown one after another. */
        public Slot items(List<ItemStack> stacks) {
            this.items.addAll(stacks);
            return this;
        }

        /** Anything the ingredient takes, as the viewer shows ingredients (a tag by its name, where it does so). */
        public Slot anyOf(Ingredient any) {
            this.ingredient = any;
            any.items().forEach(holder -> this.items.add(new ItemStack(holder)));
            return this;
        }

        /** {@code amount} mB of a liquid, drawn as high as it stands in a slot that holds {@code full}. */
        public Slot fluid(Fluid liquid, long amount, long full) {
            this.fluid = liquid;
            this.amount = amount;
            this.full = full;
            return this;
        }

        /** The large frame of a result that stands alone; results beside one another stand in plain ones. */
        public Slot large() {
            this.large = true;
            return this;
        }

        /** Lines under the tooltip of the thing shown (empty for a liquid). */
        public Slot tip(Function<ItemStack, List<Component>> lines) {
            this.tip = lines;
            return this;
        }

        public Slot tip(Component line) {
            return tip(shown -> List.of(line));
        }

        public boolean isLarge() {
            return this.large;
        }

        public List<ItemStack> items() {
            return this.items;
        }

        public @Nullable Ingredient ingredient() {
            return this.ingredient;
        }

        public @Nullable Fluid fluid() {
            return this.fluid;
        }

        public long amount() {
            return this.amount;
        }

        public long full() {
            return this.full;
        }

        public boolean hasTip() {
            return this.tip != null;
        }

        /** The lines under the tooltip while {@code shown} is in the slot. */
        public List<Component> tips(ItemStack shown) {
            return this.tip == null ? List.of() : this.tip.apply(shown);
        }
    }

    /** The recipe's arrow, filling in {@code ticks}; 0 for work that goes by turns of a handle, whose arrow stands still. */
    public record Arrow(int x, int y, int ticks) {}

    /** A text in its room, grey and unshadowed; broken into lines where it is longer than the room. */
    public record Text(Component text, int x, int y, int width, int height) {}

    /** What finds the page without being shown on it. */
    public record Unseen(Role role, List<ItemStack> items) {}

    private final List<Slot> slots = new ArrayList<>();
    private final List<Arrow> arrows = new ArrayList<>();
    private final List<Text> texts = new ArrayList<>();
    private final List<Unseen> unseen = new ArrayList<>();
    private final List<List<Slot>> together = new ArrayList<>();

    PageLayout() {}

    public Slot input(int x, int y) {
        return slot(Role.INPUT, x, y);
    }

    public Slot output(int x, int y) {
        return slot(Role.OUTPUT, x, y);
    }

    private Slot slot(Role role, int x, int y) {
        Slot slot = new Slot(role, x, y);
        this.slots.add(slot);
        return slot;
    }

    public void arrow(int x, int y, int ticks) {
        this.arrows.add(new Arrow(x, y, ticks));
    }

    public void stillArrow(int x, int y) {
        arrow(x, y, 0);
    }

    public void text(Component text, int x, int y, int width) {
        text(text, x, y, width, LINE);
    }

    public void text(Component text, int x, int y, int width, int height) {
        this.texts.add(new Text(text, x, y, width, height));
    }

    /**
     * A liquid's bucket and bottle given to a page that shows the liquid itself: looked up by either - which is what a player has in
     * hand - the page is found. Not shown on it.
     */
    public void held(Role role, Fluid liquid) {
        List<ItemStack> items = new ArrayList<>(List.of(new ItemStack(BuiltInRegistries.ITEM.getValue(liquid.getBucket().identifier()))));
        ItemStack bottle = Bottles.filled(liquid);
        if (!bottle.isEmpty()) {
            items.add(bottle);
        }
        this.unseen.add(new Unseen(role, items));
    }

    /** These slots turn over together: the n-th thing of one belongs to the n-th of the other. */
    public void together(Slot one, Slot other) {
        this.together.add(List.of(one, other));
    }

    public List<Slot> slots() {
        return this.slots;
    }

    public List<Arrow> arrows() {
        return this.arrows;
    }

    public List<Text> texts() {
        return this.texts;
    }

    public List<Unseen> unseen() {
        return this.unseen;
    }

    public List<List<Slot>> together() {
        return this.together;
    }
}

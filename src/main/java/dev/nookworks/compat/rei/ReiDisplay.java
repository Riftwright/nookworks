package dev.nookworks.compat.rei;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import dev.nookworks.compat.recipes.PageLayout;
import dev.nookworks.compat.recipes.RecipePage;
import me.shedaniel.rei.api.common.category.CategoryIdentifier;
import me.shedaniel.rei.api.common.display.Display;
import me.shedaniel.rei.api.common.entry.EntryIngredient;
import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.api.common.util.EntryStacks;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** One recipe of one of our pages, laid out once: what it is found by, and what its page draws. */
record ReiDisplay<T>(RecipePage<T> page, T recipe, PageLayout layout) implements Display {
    static <T> ReiDisplay<T> of(RecipePage<T> page, T recipe) {
        return new ReiDisplay<>(page, recipe, page.lay(recipe));
    }

    @Override
    public List<EntryIngredient> getInputEntries() {
        return entries(PageLayout.Role.INPUT);
    }

    @Override
    public List<EntryIngredient> getOutputEntries() {
        return entries(PageLayout.Role.OUTPUT);
    }

    private List<EntryIngredient> entries(PageLayout.Role role) {
        List<EntryIngredient> entries = new ArrayList<>();
        this.layout.slots().stream().filter(slot -> slot.role == role).forEach(slot -> entries.add(shown(slot)));
        // found by, though not shown: a liquid's bucket and bottle
        this.layout.unseen().stream().filter(unseen -> unseen.role() == role)
                .forEach(unseen -> entries.add(EntryIngredient.of(unseen.items().stream().map(EntryStacks::of).toList())));
        return entries;
    }

    /** What a slot shows, each thing with the lines that belong under its tooltip. */
    static EntryIngredient shown(PageLayout.Slot slot) {
        if (slot.fluid() != null) {
            return EntryIngredient.of(ReiLiquid.of(slot.fluid(), slot.amount(), slot.full()));
        }
        return EntryIngredient.of(slot.items().stream().map(stack -> entry(slot, stack)).toList());
    }

    private static EntryStack<ItemStack> entry(PageLayout.Slot slot, ItemStack stack) {
        EntryStack<ItemStack> entry = EntryStacks.of(stack);
        return slot.hasTip() ? entry.tooltip(slot.tips(stack)) : entry;
    }

    @Override
    public CategoryIdentifier<?> getCategoryIdentifier() {
        return ReiPage.id(this.page);
    }

    @Override
    public Optional<ResourceLocation> getDisplayLocation() {
        return Optional.empty();
    }
}

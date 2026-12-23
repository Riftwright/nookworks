package dev.nookworks.compat.jei;

import java.util.List;

import dev.nookworks.client.gui.SorterScreen;
import dev.nookworks.compat.recipes.SorterDrops;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;

/** An item dragged from JEI's list onto a sorter ({@link SorterDrops}). */
final class SorterGhosts implements IGhostIngredientHandler<SorterScreen> {
    @Override
    public <I> List<Target<I>> getTargetsTyped(SorterScreen screen, ITypedIngredient<I> ingredient, boolean doStart) {
        if (!(ingredient.getIngredient() instanceof ItemStack)) {
            return List.of();
        }
        return SorterDrops.targets(screen).stream().<Target<I>>map(slot -> new Target<>() {
            @Override
            public Rect2i getArea() {
                return new Rect2i(slot.x(), slot.y(), 16, 16);
            }

            @Override
            public void accept(I dropped) {
                if (dropped instanceof ItemStack stack) {
                    slot.drop(stack);
                }
            }
        }).toList();
    }

    @Override
    public void onComplete() {}
}

package dev.nookworks.compat.rei;

import java.util.Objects;

import dev.nookworks.compat.recipes.RecipePages;
import me.shedaniel.rei.api.common.entry.comparison.ItemComparatorRegistry;
import me.shedaniel.rei.api.common.plugins.REICommonPlugin;
import me.shedaniel.rei.forge.REIPluginCommon;
import net.minecraft.core.component.DataComponentType;

/**
 * What REI is told on both sides, the server's too: a poster by its design, a label by the item it shows, a filled bottle by the
 * mob in it, each its own entry ({@link RecipePages#apart}).
 */
@REIPluginCommon
public class NookworksReiCommonPlugin implements REICommonPlugin {
    @Override
    public void registerItemComparators(ItemComparatorRegistry registry) {
        RecipePages.apart((item, components) -> registry.register((context, stack) -> {
            long hash = 1;
            for (DataComponentType<?> component : components) {
                hash = 31 * hash + Objects.hashCode(stack.get(component));
            }
            return hash;
        }, item));
    }
}

package dev.nookworks.compat.rei;

import java.util.List;

import dev.nookworks.compat.recipes.SearchWords;
import me.shedaniel.rei.api.client.entry.renderer.EntryRenderer;
import me.shedaniel.rei.api.client.entry.renderer.EntryRendererRegistry;
import me.shedaniel.rei.api.client.entry.renderer.ForwardingEntryRenderer;
import me.shedaniel.rei.api.client.gui.widgets.Tooltip;
import me.shedaniel.rei.api.client.gui.widgets.TooltipContext;
import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.api.common.entry.type.VanillaEntryTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Other words to find an item by ({@link SearchWords}), which REI has no place for: it searches what an item shows - its name,
 * its tooltip - and its id. A tooltip it makes only to search says so, though ({@link TooltipContext#isSearch}), and there the
 * words are added; nobody is shown them. A player who has REI search tooltips only after a {@code #} finds them there.
 */
final class ReiSearch extends ForwardingEntryRenderer<ItemStack> {
    private final SearchWords.Asked words;

    private ReiSearch(EntryRenderer<ItemStack> next, SearchWords.Asked words) {
        super(next);
        this.words = words;
    }

    static void register(EntryRendererRegistry registry) {
        SearchWords.Asked words = new SearchWords.Asked();
        registry.register(VanillaEntryTypes.ITEM, (entry, last) -> new ReiSearch(last, words));
    }

    @Override
    public @Nullable Tooltip getTooltip(EntryStack<ItemStack> entry, TooltipContext context) {
        Tooltip shown = super.getTooltip(entry, context);
        if (!context.isSearch() || entry.isEmpty()) {
            return shown;
        }
        List<Component> found = this.words.of(entry.getValue()).stream().<Component>map(Component::literal).toList();
        return found.isEmpty() ? shown : shown == null ? Tooltip.create(found) : shown.addAllTexts(found);
    }
}

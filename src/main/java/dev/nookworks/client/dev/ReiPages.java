package dev.nookworks.client.dev;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import dev.nookworks.Nookworks;
import dev.nookworks.compat.recipes.RecipePage;
import dev.nookworks.compat.recipes.RecipePages;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.REIRuntime;
import me.shedaniel.rei.api.client.gui.widgets.Widget;
import me.shedaniel.rei.api.client.registry.category.CategoryRegistry;
import me.shedaniel.rei.api.client.registry.display.DisplayCategory;
import me.shedaniel.rei.api.client.registry.display.DisplayRegistry;
import me.shedaniel.rei.api.client.registry.entry.EntryRegistry;
import me.shedaniel.rei.api.client.search.SearchFilter;
import me.shedaniel.rei.api.client.search.SearchProvider;
import me.shedaniel.rei.api.client.view.ViewSearchBuilder;
import me.shedaniel.rei.api.common.category.CategoryIdentifier;
import me.shedaniel.rei.api.common.display.Display;
import me.shedaniel.rei.api.common.util.EntryStacks;
import me.shedaniel.rei.plugin.common.BuiltinPlugin;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

/** DEVELOPMENT ONLY. REI's side of the bridge's {@code pages} command, as {@link JeiPages} is JEI's. */
final class ReiPages {
    private ReiPages() {}

    static void command(Minecraft mc, String[] a) {
        switch (a[1]) {
            case "dump" -> {
                for (RecipePage<?> page : RecipePages.ALL) {
                    Nookworks.LOGGER.info("[agent-input] REI: {} {} at {}", page.id(), displays(id(page)).size(),
                            CategoryRegistry.getInstance().get(id(page)).getWorkstations());
                }
                Nookworks.LOGGER.info("[agent-input] REI: {} information pages, {} things of ours listed", displays(BuiltinPlugin.INFO).size(),
                        EntryRegistry.getInstance().getEntryStacks().filter(stack -> stack.getIdentifier() != null
                                && stack.getIdentifier().getNamespace().equals(Nookworks.MODID)).count());
            }
            case "sheet" -> {
                int n = Integer.parseInt(a[2]);
                mc.setScreen(new PageSheetScreen(RecipePages.ALL.stream().map(page -> drawn(page, n)).toList()));
            }
            case "info" -> ViewSearchBuilder.builder().addUsagesFor(EntryStacks.of(BuiltInRegistries.ITEM.get(ResourceLocation.parse(a[2]))))
                    .setPreferredOpenedCategory(BuiltinPlugin.INFO).open();
            // what REI's own search finds by the words, and the words in its box for a picture
            case "find" -> {
                String words = String.join(" ", Arrays.copyOfRange(a, 2, a.length));
                SearchFilter filter = SearchProvider.getInstance().createFilter(words);
                List<String> found = EntryRegistry.getInstance().getPreFilteredList().stream().filter(filter)
                        .map(stack -> stack.getIdentifier() + " " + stack.asFormattedText().getString()).distinct().toList();
                Nookworks.LOGGER.info("[agent-input] REI finds by \"{}\": {} {}", words, found.size(), found.stream().limit(12).toList());
                if (REIRuntime.getInstance().getSearchTextField() != null) {
                    REIRuntime.getInstance().getSearchTextField().setText(words);
                }
            }
            default -> ViewSearchBuilder.builder().addCategory(CategoryIdentifier.of(Nookworks.id(a[2]))).open();
        }
    }

    private static CategoryIdentifier<Display> id(RecipePage<?> page) {
        return CategoryIdentifier.of(page.id());
    }

    private static List<? extends Display> displays(CategoryIdentifier<?> id) {
        return DisplayRegistry.getInstance().get(id);
    }

    @SuppressWarnings("unchecked")
    private static PageSheetScreen.Page drawn(RecipePage<?> page, int n) {
        DisplayCategory<Display> category = (DisplayCategory<Display>) CategoryRegistry.getInstance().get(id(page)).getCategory();
        List<? extends Display> displays = displays(id(page));
        Display display = displays.get(n % displays.size());
        int w = category.getDisplayWidth(display);
        int h = category.getDisplayHeight();
        List<Widget> widgets = new ArrayList<>();
        return new PageSheetScreen.Page(page.width(), page.height(), (graphics, x, y) -> {
            if (widgets.isEmpty()) {
                widgets.addAll(category.setupDisplay(display, new Rectangle(x, y, w, h)));
            }
            widgets.forEach(widget -> widget.render(graphics.graphics(), -1, -1, 0));
        });
    }
}

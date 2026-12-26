package dev.nookworks.compat.rei;

import java.util.List;
import java.util.stream.Stream;

import dev.nookworks.client.gui.MachineScreen;
import dev.nookworks.client.gui.SorterScreen;
import dev.nookworks.client.gui.SpawnEggBrewerScreen;
import dev.nookworks.client.gui.tab.TabbedScreen;
import dev.nookworks.compat.recipes.InfoPages;
import dev.nookworks.compat.recipes.RecipePage;
import dev.nookworks.compat.recipes.RecipePages;
import dev.nookworks.compat.recipes.SorterDrops;
import dev.nookworks.machine.MachineLayout;
import me.shedaniel.math.Point;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.entry.renderer.EntryRendererRegistry;
import me.shedaniel.rei.api.client.gui.drag.DraggableStack;
import me.shedaniel.rei.api.client.gui.drag.DraggableStackVisitor;
import me.shedaniel.rei.api.client.gui.drag.DraggedAcceptorResult;
import me.shedaniel.rei.api.client.gui.drag.DraggingContext;
import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.registry.category.CategoryRegistry;
import me.shedaniel.rei.api.client.registry.display.DisplayRegistry;
import me.shedaniel.rei.api.client.registry.entry.EntryRegistry;
import me.shedaniel.rei.api.client.registry.screen.ClickArea;
import me.shedaniel.rei.api.client.registry.screen.ExclusionZones;
import me.shedaniel.rei.api.client.registry.screen.ScreenRegistry;
import me.shedaniel.rei.api.common.category.CategoryIdentifier;
import me.shedaniel.rei.api.common.util.EntryStacks;
import me.shedaniel.rei.forge.REIPluginClient;
import me.shedaniel.rei.plugin.client.BuiltinClientPlugin;
import me.shedaniel.rei.plugin.common.BuiltinPlugin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

/**
 * REI integration (optional: REI is compile-only and only loads this class when it is installed). A player with REI in JEI's
 * place has the same pages: what they show is said in {@link dev.nookworks.compat.recipes}, for every recipe viewer.
 */
@REIPluginClient
public class NookworksReiPlugin implements REIClientPlugin {
    @Override
    public void registerEntryRenderers(EntryRendererRegistry registry) {
        ReiSearch.register(registry);
    }

    @Override
    public void registerCategories(CategoryRegistry registry) {
        RecipePages.ALL.forEach(page -> {
            registry.add(new ReiPage<>(page));
            stations(registry, ReiPage.id(page), page.stations());
        });
        for (RecipePages.Vanilla page : RecipePages.Vanilla.values()) {
            stations(registry, id(page), page.stations());
        }
    }

    private static void stations(CategoryRegistry registry, CategoryIdentifier<?> page, List<List<ItemLike>> stations) {
        stations.forEach(group -> group.forEach(station -> registry.addWorkstations(page, EntryStacks.of(station))));
    }

    /** REI's name for a page a click opens, the game's own among them. */
    private static CategoryIdentifier<?> id(RecipePages.Opens page) {
        return switch (page) {
            case RecipePage<?> ours -> ReiPage.id(ours);
            case RecipePages.Vanilla.CRAFTING -> BuiltinPlugin.CRAFTING;
            case RecipePages.Vanilla.SMELTING -> BuiltinPlugin.SMELTING;
            case RecipePages.Vanilla.FUEL -> BuiltinPlugin.FUEL;
            case RecipePages.Vanilla.CAMPFIRE -> BuiltinPlugin.CAMPFIRE;
        };
    }

    @Override
    public void registerDisplays(DisplayRegistry registry) {
        RecipePages.ALL.forEach(page -> displays(registry, page));
        InfoPages.shown((stack, text) -> BuiltinClientPlugin.getInstance().registerInformation(EntryStacks.of(stack), stack.getHoverName(), lines -> {
            lines.add(new ReiText(text));
            return lines;
        }));
    }

    private static <T> void displays(DisplayRegistry registry, RecipePage<T> page) {
        page.recipes(Minecraft.getInstance().level).forEach(recipe -> registry.add(ReiDisplay.of(page, recipe)));
    }

    @Override
    public void registerEntries(EntryRegistry registry) {
        RecipePages.hidden().forEach(stack -> registry.removeEntry(EntryStacks.of(stack)));
        RecipePages.hiddenLiquids().forEach(liquid -> registry.removeEntry(EntryStacks.of(liquid)));
    }

    /** The machine tabs on a screen's right edge (1.5), ours and an add-on's: REI's item list keeps off them. */
    @Override
    public void registerExclusionZones(ExclusionZones zones) {
        zones.register(AbstractContainerScreen.class, screen -> screen instanceof TabbedScreen tabbed && tabbed.tabs() != null
                ? tabbed.tabs().areas().stream().map(area -> new Rectangle(area.getX(), area.getY(), area.getWidth(), area.getHeight())).toList()
                : List.of());
    }

    @Override
    public void registerScreens(ScreenRegistry registry) {
        registry.registerClickArea(MachineScreen.class, context -> {
            MachineScreen screen = context.getScreen();
            MachineLayout layout = screen.getMenu().layout();
            List<RecipePages.Opens> pages = RecipePages.openedBy(layout);
            RecipePages.Area gauge = RecipePages.gauge(layout);
            Point mouse = context.getMousePosition();
            boolean on = !pages.isEmpty() && new Rectangle(screen.left() + gauge.x(), screen.top() + gauge.y(), gauge.width(), gauge.height()).contains(mouse);
            return on ? ClickArea.Result.success().categories(pages.stream().map(NookworksReiPlugin::id).toList()) : ClickArea.Result.fail();
        });
        registry.registerClickArea(SpawnEggBrewerScreen.class, context -> {
            SpawnEggBrewerScreen screen = context.getScreen();
            List<RecipePages.Opens> pages = RecipePages.openedByBrewer();
            RecipePages.Area arrow = RecipePages.brewerArrow();
            boolean on = !pages.isEmpty() && new Rectangle(screen.getLeftPos() + arrow.x(), screen.getTopPos() + arrow.y(), arrow.width(),
                    arrow.height()).contains(context.getMousePosition());
            return on ? ClickArea.Result.success().categories(pages.stream().map(NookworksReiPlugin::id).toList()) : ClickArea.Result.fail();
        });
        registry.registerDraggableStackVisitor(new Sorters());
    }

    /** An item dragged from REI's list onto a sorter ({@link SorterDrops}). */
    private static final class Sorters implements DraggableStackVisitor<SorterScreen> {
        @Override
        public <R extends Screen> boolean isHandingScreen(R screen) {
            return screen instanceof SorterScreen;
        }

        @Override
        public Stream<BoundsProvider> getDraggableAcceptingBounds(DraggingContext<SorterScreen> context, DraggableStack stack) {
            if (!(stack.getStack().getValue() instanceof ItemStack)) {
                return Stream.empty();
            }
            return SorterDrops.targets(context.getScreen()).stream()
                    .map(slot -> BoundsProvider.ofRectangle(new Rectangle(slot.x(), slot.y(), 16, 16)));
        }

        @Override
        public DraggedAcceptorResult acceptDraggedStack(DraggingContext<SorterScreen> context, DraggableStack stack) {
            Point at = context.getCurrentPosition();
            if (at != null && stack.getStack().getValue() instanceof ItemStack item) {
                for (SorterDrops.Target slot : SorterDrops.targets(context.getScreen())) {
                    if (slot.holds(at.x, at.y) && slot.drop(item)) {
                        return DraggedAcceptorResult.CONSUMED;
                    }
                }
            }
            return DraggedAcceptorResult.PASS;
        }
    }
}

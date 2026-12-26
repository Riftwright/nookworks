package dev.nookworks.compat.jei;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import dev.nookworks.Nookworks;
import dev.nookworks.client.gui.MachineScreen;
import dev.nookworks.client.gui.SorterScreen;
import dev.nookworks.client.gui.SpawnEggBrewerScreen;
import dev.nookworks.client.gui.tab.TabbedScreen;
import dev.nookworks.compat.recipes.InfoPages;
import dev.nookworks.compat.recipes.RecipePage;
import dev.nookworks.compat.recipes.RecipePages;
import dev.nookworks.compat.recipes.SearchWords;
import dev.nookworks.machine.MachineLayout;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.handlers.IGuiClickableArea;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IIngredientAliasRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jspecify.annotations.Nullable;

/**
 * JEI integration (optional: JEI is compile-only and only loads this class when it is installed).
 * Shows what every machine and kitchen block makes - the Crusher, Sifter, Spawn Egg Brewer, the mercury steps, the
 * Iron Pot, Oil Press, Nukadoko, Rice Polisher and Printing Press, and the Grill as a campfire - plus info pages for
 * things that are not recipes. Posters, Labels and filled Mob Bottles are told apart by what they carry.
 * <p>
 * What the pages show is said in {@link dev.nookworks.compat.recipes}, for every recipe viewer; here it is told to JEI.
 */
@JeiPlugin
public class NookworksJeiPlugin implements IModPlugin {
    @Override
    public ResourceLocation getPluginUid() {
        return Nookworks.id("jei_plugin");
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        IGuiHelper gui = registration.getJeiHelpers().getGuiHelper();
        RecipePages.ALL.forEach(page -> registration.addRecipeCategories(new JeiPage<>(page, gui)));
    }

    /** A poster by its design, a label by the item it shows, a filled bottle by the mob in it: each its own entry. */
    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        RecipePages.apart((item, types) -> registerFromDataComponentTypes(registration, item, types));
    }

    /**
     * PORT: JEI 31's {@code ISubtypeRegistration.registerFromDataComponentTypes}, which JEI 19 lacks: a stack's subtype
     * is the value of the one component, or the list of the values of several (absent ones as null), as JEI 31 makes it.
     */
    private static void registerFromDataComponentTypes(ISubtypeRegistration registration, Item item, DataComponentType<?>... types) {
        registration.registerSubtypeInterpreter(item, new ISubtypeInterpreter<ItemStack>() {
            @Override
            public @Nullable Object getSubtypeData(ItemStack stack, UidContext context) {
                if (types.length == 1) {
                    return stack.get(types[0]);
                }
                List<Object> data = new ArrayList<>(types.length);
                for (DataComponentType<?> type : types) {
                    data.add(stack.get(type));
                }
                return data;
            }

            @Override
            public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) {
                Object data = getSubtypeData(stack, context);
                return data == null ? "" : data.toString();
            }
        });
    }

    /** Every item found by its English name too, while the game is in another language, and ours by what else they go by. */
    @Override
    public void registerIngredientAliases(IIngredientAliasRegistration registration) {
        SearchWords.english((stack, name) -> registration.addAliases(VanillaTypes.ITEM_STACK, stack, List.of(name)));
        // PORT: JEI's own short form for an item came after the oldest JEI the jar takes (gradle.properties, jei_version_floor)
        SearchWords.ours((item, names) -> registration.addAliases(VanillaTypes.ITEM_STACK, new ItemStack(item), names));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        RecipePages.ALL.forEach(page -> recipes(registration, page));
        InfoPages.shown((stack, text) -> registration.addItemStackInfo(stack, InfoPages.fitted(text, INFO_WIDTH, Minecraft.getInstance().font::width)));
    }

    private static <T> void recipes(IRecipeRegistration registration, RecipePage<T> page) {
        registration.addRecipes(JeiPage.type(page), page.recipes(Minecraft.getInstance().level));
    }

    /** The width of an information page's text: JEI's page, less its scroll bar. */
    private static final int INFO_WIDTH = 170 - 16 - 2;

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        RecipePages.ALL.forEach(page -> stations(registration, JeiPage.type(page), page.stations()));
        for (RecipePages.Vanilla page : RecipePages.Vanilla.values()) {
            stations(registration, JeiPage.type(page), page.stations());
        }
    }

    private static void stations(IRecipeCatalystRegistration registration, RecipeType<?> type, List<List<ItemLike>> stations) {
        stations.forEach(group -> registration.addRecipeCatalysts(type, group.toArray(ItemLike[]::new)));
    }

    /** A machine's arrow opens the recipe pages it is the station of ({@link RecipePages#openedBy}). */
    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        // the machine tabs on a screen's right edge (1.5): JEI's item list keeps off them, on any screen that has them
        // (ours, and an add-on's built on dev.nookworks.client.gui.tab)
        registration.addGenericGuiContainerHandler(AbstractContainerScreen.class, new IGuiContainerHandler<AbstractContainerScreen<?>>() {
            @Override
            public List<Rect2i> getGuiExtraAreas(AbstractContainerScreen<?> screen) {
                return screen instanceof TabbedScreen tabbed && tabbed.tabs() != null ? tabbed.tabs().areas() : List.of();
            }
        });
        // an item dragged from the list onto a sorter's filter, Keep Out row or tag picker's sample (1.5)
        registration.addGhostIngredientHandler(SorterScreen.class, new SorterGhosts());
        registration.addGuiContainerHandler(MachineScreen.class, new IGuiContainerHandler<>() {
            @Override
            public Collection<IGuiClickableArea> getGuiClickableAreas(MachineScreen screen, double mouseX, double mouseY) {
                MachineLayout layout = screen.getMenu().layout();
                List<RecipePages.Opens> pages = RecipePages.openedBy(layout);
                if (pages.isEmpty()) {
                    return List.of();
                }
                RecipePages.Area gauge = RecipePages.gauge(layout);
                IGuiClickableArea area = IGuiClickableArea.createBasic(gauge.x(), gauge.y(), gauge.width(), gauge.height(),
                        pages.stream().map(JeiPage::type).toArray(RecipeType<?>[]::new));
                // PORT: no "Show recipes" over the gauge's own tooltip (26.3 draws only the first tooltip of a frame: ours)
                boolean quiet = screen.ownTooltipAt(screen.getGuiLeft() + (int) mouseX, screen.getGuiTop() + (int) mouseY);
                return List.of(new IGuiClickableArea() {
                    @Override
                    public net.minecraft.client.renderer.Rect2i getArea() {
                        return area.getArea();
                    }

                    @Override
                    public boolean isTooltipEnabled() {
                        return !quiet;
                    }

                    @Override
                    public void onClick(mezz.jei.api.recipe.IFocusFactory focusFactory, mezz.jei.api.runtime.IRecipesGui recipesGui) {
                        area.onClick(focusFactory, recipesGui);
                    }
                });
            }
        });
        registration.addGuiContainerHandler(SpawnEggBrewerScreen.class, new IGuiContainerHandler<>() {
            @Override
            public Collection<IGuiClickableArea> getGuiClickableAreas(SpawnEggBrewerScreen screen, double mouseX, double mouseY) {
                List<RecipePages.Opens> pages = RecipePages.openedByBrewer();
                if (pages.isEmpty()) {
                    return List.of();
                }
                RecipePages.Area arrow = RecipePages.brewerArrow();
                return List.of(IGuiClickableArea.createBasic(arrow.x(), arrow.y(), arrow.width(), arrow.height(),
                        pages.stream().map(JeiPage::type).toArray(RecipeType<?>[]::new)));
            }
        });
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        runtime.getIngredientManager().removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, RecipePages.hidden());
        // JEI lists every liquid itself: six of ours were left in a world with everything off (played, 2026-12-22)
        List<FluidStack> liquids = RecipePages.hiddenLiquids().stream().map(fluid -> new FluidStack(fluid, dev.nookworks.fluid.LiquidDispensing.BUCKET)).toList();
        if (!liquids.isEmpty()) {
            runtime.getIngredientManager().removeIngredientsAtRuntime(NeoForgeTypes.FLUID_STACK, liquids);
        }
    }
}

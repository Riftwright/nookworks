package dev.nookworks.compat.jei;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dev.nookworks.compat.recipes.PageLayout;
import dev.nookworks.compat.recipes.RecipePage;
import dev.nookworks.compat.recipes.RecipePages;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.AbstractRecipeCategory;
import net.minecraft.ChatFormatting;
import net.minecraft.world.item.ItemStack;

/** One of our recipe pages ({@link RecipePages}) as JEI shows it: JEI's own slots, arrows and text at the page's places. */
final class JeiPage<T> extends AbstractRecipeCategory<T> {
    private static final Map<RecipePage<?>, RecipeType<?>> TYPES = new HashMap<>();

    private final RecipePage<T> page;

    JeiPage(RecipePage<T> page, IGuiHelper gui) {
        super(type(page), page.title(), gui.createDrawableItemLike(page.icon()), page.width(), page.height());
        this.page = page;
    }

    /** JEI's name for a page of ours. */
    @SuppressWarnings("unchecked")
    static <T> RecipeType<T> type(RecipePage<T> page) {
        return (RecipeType<T>) TYPES.computeIfAbsent(page, p -> new RecipeType<>(p.id(), p.type()));
    }

    /** JEI's name for a page a click opens, the game's own among them. */
    static RecipeType<?> type(RecipePages.Opens page) {
        return switch (page) {
            case RecipePage<?> ours -> type(ours);
            case RecipePages.Vanilla.CRAFTING -> RecipeTypes.CRAFTING;
            case RecipePages.Vanilla.SMELTING -> RecipeTypes.SMELTING;
            case RecipePages.Vanilla.FUEL -> RecipeTypes.FUELING;
            case RecipePages.Vanilla.CAMPFIRE -> RecipeTypes.CAMPFIRE_COOKING;
        };
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, T recipe, IFocusGroup focuses) {
        PageLayout layout = this.page.lay(recipe);
        Map<PageLayout.Slot, IRecipeSlotBuilder> made = new HashMap<>();
        for (PageLayout.Slot slot : layout.slots()) {
            IRecipeSlotBuilder there = slot.role == PageLayout.Role.INPUT ? builder.addInputSlot(slot.x, slot.y) : builder.addOutputSlot(slot.x, slot.y);
            if (slot.isLarge()) {
                there.setOutputSlotBackground();
            } else {
                there.setStandardSlotBackground();
            }
            if (slot.fluid() != null) {
                there.addFluidStack(slot.fluid(), slot.amount()).setFluidRenderer(slot.full(), false, 16, 16);
            } else if (slot.ingredient() != null) {
                there.addIngredients(slot.ingredient());
            } else {
                there.addItemStacks(slot.items());
            }
            if (slot.hasTip()) {
                there.addRichTooltipCallback((view, tooltip) -> slot.tips(view.getDisplayedItemStack().orElse(ItemStack.EMPTY)).forEach(tooltip::add));
            }
            made.put(slot, there);
        }
        for (PageLayout.Unseen unseen : layout.unseen()) {
            builder.addInvisibleIngredients(unseen.role() == PageLayout.Role.INPUT ? RecipeIngredientRole.INPUT : RecipeIngredientRole.OUTPUT)
                    .addItemStacks(unseen.items());
        }
        for (List<PageLayout.Slot> together : layout.together()) {
            builder.createFocusLink(together.stream().map(made::get).toArray(IRecipeSlotBuilder[]::new));
        }
    }

    @Override
    public void createRecipeExtras(IRecipeExtrasBuilder builder, T recipe, IFocusGroup focuses) {
        PageLayout layout = this.page.lay(recipe);
        for (PageLayout.Arrow arrow : layout.arrows()) {
            if (arrow.ticks() > 0) { // PORT: JEI 19's own names for them
                builder.addAnimatedRecipeArrow(arrow.ticks(), arrow.x(), arrow.y());
            } else {
                builder.addRecipeArrow(arrow.x(), arrow.y());
            }
        }
        for (PageLayout.Text text : layout.texts()) {
            JeiPlace.at(builder.addText(text.text().copy().withStyle(ChatFormatting.DARK_GRAY), text.width(), text.height()), text.x(), text.y())
                    .setColor(PageLayout.TEXT);
        }
    }
}

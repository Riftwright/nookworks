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
import mezz.jei.api.recipe.category.AbstractRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeType;
import net.minecraft.ChatFormatting;
import net.minecraft.world.item.ItemStack;

/** One of our recipe pages ({@link RecipePages}) as JEI shows it: JEI's own slots, arrows and text at the page's places. */
final class JeiPage<T> extends AbstractRecipeCategory<T> {
    private static final Map<RecipePage<?>, IRecipeType<?>> TYPES = new HashMap<>();

    private final RecipePage<T> page;

    JeiPage(RecipePage<T> page, IGuiHelper gui) {
        super(type(page), page.title(), gui.createDrawableItemLike(page.icon()), page.width(), page.height());
        this.page = page;
    }

    /** JEI's name for a page of ours. */
    @SuppressWarnings("unchecked")
    static <T> IRecipeType<T> type(RecipePage<T> page) {
        return (IRecipeType<T>) TYPES.computeIfAbsent(page, p -> IRecipeType.create(p.id(), p.type()));
    }

    /** JEI's name for a page a click opens, the game's own among them. */
    static IRecipeType<?> type(RecipePages.Opens page) {
        return switch (page) {
            case RecipePage<?> ours -> type(ours);
            case RecipePages.Vanilla.CRAFTING -> RecipeTypes.CRAFTING;
            case RecipePages.Vanilla.SMELTING -> RecipeTypes.SMELTING;
            case RecipePages.Vanilla.FUEL -> RecipeTypes.SMELTING_FUEL;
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
                there.add(slot.fluid(), slot.amount()).setFluidRenderer(slot.full(), false, 16, 16);
            } else if (slot.ingredient() != null) {
                there.add(slot.ingredient());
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
            (arrow.ticks() > 0 ? builder.addAnimatedRecipeArrowWidget(arrow.ticks()) : builder.addRecipeArrowWidget()).setPosition(arrow.x(), arrow.y());
        }
        for (PageLayout.Text text : layout.texts()) {
            builder.addText(text.text().copy().withStyle(ChatFormatting.DARK_GRAY), text.width(), text.height())
                    .setPosition(text.x(), text.y()).setColor(PageLayout.TEXT);
        }
    }
}

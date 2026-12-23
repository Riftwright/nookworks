package dev.nookworks.compat.rei;

import java.util.ArrayList;
import java.util.List;

import dev.nookworks.compat.jei.CjkLines;
import dev.nookworks.compat.recipes.PageLayout;
import dev.nookworks.compat.recipes.RecipePage;
import dev.nookworks.compat.recipes.RecipePages;
import me.shedaniel.math.Point;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.gui.Renderer;
import me.shedaniel.rei.api.client.gui.widgets.Arrow;
import me.shedaniel.rei.api.client.gui.widgets.Slot;
import me.shedaniel.rei.api.client.gui.widgets.Widget;
import me.shedaniel.rei.api.client.gui.widgets.Widgets;
import me.shedaniel.rei.api.client.registry.display.DisplayCategory;
import me.shedaniel.rei.api.common.category.CategoryIdentifier;
import me.shedaniel.rei.api.common.util.EntryStacks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;

/** One of our recipe pages ({@link RecipePages}) as REI shows it: REI's own panel, slots, arrows and labels at the page's places. */
final class ReiPage<T> implements DisplayCategory<ReiDisplay<T>> {
    /** The panel's edge round the page. */
    private static final int EDGE = 5;
    /** REI's own colour for text on a panel in its dark look; the light one is ours ({@link PageLayout#TEXT}). */
    private static final int TEXT_ON_DARK = 0xFFBBBBBB;

    private final RecipePage<T> page;
    private final CategoryIdentifier<ReiDisplay<T>> id;

    ReiPage(RecipePage<T> page) {
        this.page = page;
        this.id = id(page);
    }

    /** REI's name for a page of ours. */
    static <T> CategoryIdentifier<ReiDisplay<T>> id(RecipePage<T> page) {
        return CategoryIdentifier.of(page.id());
    }

    @Override
    public CategoryIdentifier<ReiDisplay<T>> getCategoryIdentifier() {
        return this.id;
    }

    @Override
    public Component getTitle() {
        return this.page.title();
    }

    @Override
    public Renderer getIcon() {
        return EntryStacks.of(this.page.icon());
    }

    @Override
    public int getDisplayHeight() {
        return this.page.height() + 2 * EDGE;
    }

    @Override
    public int getDisplayWidth(ReiDisplay<T> display) {
        return this.page.width() + 2 * EDGE;
    }

    @Override
    public List<Widget> setupDisplay(ReiDisplay<T> display, Rectangle bounds) {
        PageLayout layout = display.layout();
        int left = bounds.getCenterX() - this.page.width() / 2;
        int top = bounds.y + EDGE;
        List<Widget> widgets = new ArrayList<>();
        widgets.add(Widgets.createRecipeBase(bounds));
        for (PageLayout.Arrow arrow : layout.arrows()) {
            Arrow drawn = Widgets.createArrow(new Point(left + arrow.x(), top + arrow.y()));
            widgets.add(arrow.ticks() > 0 ? drawn.animationDurationTicks(arrow.ticks()) : drawn.disableAnimation());
        }
        for (PageLayout.Slot slot : layout.slots()) {
            Point at = new Point(left + slot.x, top + slot.y);
            Slot drawn = Widgets.createSlot(at).entries(ReiDisplay.shown(slot));
            if (slot.isLarge()) {
                widgets.add(Widgets.createResultSlotBackground(at));
                drawn.disableBackground();
            }
            widgets.add(slot.role == PageLayout.Role.INPUT ? drawn.markInput() : drawn.markOutput());
        }
        Font font = Minecraft.getInstance().font;
        for (PageLayout.Text text : layout.texts()) {
            int y = top + text.y();
            for (Component line : lines(text, font)) {
                widgets.add(Widgets.createLabel(new Point(left + text.x(), y), line).leftAligned().noShadow().color(PageLayout.TEXT, TEXT_ON_DARK));
                y += font.lineHeight + 1;
            }
        }
        return widgets;
    }

    /** A page's text in its room's lines: Japanese and Chinese where they may break, the rest at its spaces. */
    private static List<Component> lines(PageLayout.Text text, Font font) {
        String plain = text.text().getString();
        if (font.width(plain) <= text.width()) {
            return List.of(text.text());
        }
        List<Component> lines = new ArrayList<>();
        if (CjkLines.needed(plain)) {
            CjkLines.wrap(plain, text.width(), font::width).lines().forEach(line -> lines.add(Component.literal(line)));
        } else {
            for (FormattedText line : font.getSplitter().splitLines(text.text(), text.width(), net.minecraft.network.chat.Style.EMPTY)) {
                lines.add(Component.literal(line.getString(Integer.MAX_VALUE)));
            }
        }
        return lines;
    }
}

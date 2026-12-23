package dev.nookworks.client.dev;

import java.util.ArrayList;
import java.util.List;

import dev.nookworks.port.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * DEVELOPMENT ONLY. One recipe of every page of ours on one screen, drawn by the recipe viewer that is installed: each page in a
 * place of the same size whichever viewer draws it, so that two games' pictures lie page beside page.
 */
final class PageSheetScreen extends dev.nookworks.port.gui.PortScreen {
    /** Round a page: the viewer's own panel. */
    static final int EDGE = 5;
    private static final int GAP = 4;

    interface Drawer {
        /** Draws a page whose panel's top left corner is at {@code x}, {@code y}. */
        void draw(GuiGraphicsExtractor graphics, int x, int y);
    }

    /** A page {@code width} x {@code height} without its panel's edge. */
    record Page(int width, int height, Drawer drawer) {}

    private record Placed(Page page, int x, int y) {}

    private final List<Page> pages;
    private final List<Placed> placed = new ArrayList<>();

    PageSheetScreen(List<Page> pages) {
        super(Component.literal("recipe pages"));
        this.pages = pages;
    }

    @Override
    protected void init() {
        this.placed.clear();
        int x = GAP;
        int y = GAP;
        int row = 0;
        for (Page page : this.pages) {
            int w = page.width() + 2 * EDGE;
            int h = page.height() + 2 * EDGE;
            if (x + w + GAP > this.width) {
                x = GAP;
                y += row + GAP;
                row = 0;
            }
            this.placed.add(new Placed(page, x, y));
            x += w + GAP;
            row = Math.max(row, h);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, this.width, this.height, 0xFF6F7F8F);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        this.placed.forEach(page -> page.page().drawer().draw(graphics, page.x(), page.y()));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

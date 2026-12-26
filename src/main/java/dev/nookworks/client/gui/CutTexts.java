package dev.nookworks.client.gui;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The texts a screen had to cut short with an ellipsis as it was drawn last, and where: a pointer on one is told the
 * whole of it. For titles (a block renamed on an anvil), names and lines with no words of their own on hover.
 */
public final class CutTexts {
    private record Cut(int x, int y, int width, Component whole) {}

    private final List<Cut> cuts = new ArrayList<>();

    /** Begins a drawing of the screen: what was cut in the last is forgotten. */
    public void begin() {
        this.cuts.clear();
    }

    /** {@link MachineStyle#fitText}, noted when it was cut. */
    public boolean text(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int width, int colour, boolean shadow) {
        boolean cut = MachineStyle.fitText(g, font, text, x, y, width, colour, shadow);
        if (cut) {
            this.cuts.add(new Cut(x, y, width, text));
        }
        return cut;
    }

    /** The whole of the text cut at {@code x}, {@code y} (measured as it was drawn: from the panel's corner), or null. */
    public @Nullable Component at(double x, double y) {
        for (Cut cut : this.cuts) {
            if (x >= cut.x - 1 && x < cut.x + cut.width + 1 && y >= cut.y - 1 && y < cut.y + 9) {
                return cut.whole;
            }
        }
        return null;
    }

    /** Shows it, if the pointer is on one. */
    public boolean tooltip(GuiGraphicsExtractor g, Font font, int left, int top, int mouseX, int mouseY) {
        Component whole = this.at(mouseX - left, mouseY - top);
        if (whole == null) {
            return false;
        }
        g.setTooltipForNextFrame(MachineStyle.wrap(font, List.of(whole)), mouseX, mouseY);
        return true;
    }
}

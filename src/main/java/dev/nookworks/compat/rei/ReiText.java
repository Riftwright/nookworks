package dev.nookworks.compat.rei;

import java.util.List;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.nookworks.compat.recipes.InfoPages;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

/**
 * An information page's text, broken into REI's lines as it is first drawn. REI gathers its pages on a thread of its own, where no
 * font may measure: broken there, the first Japanese letter not drawn before threw, and every information page was lost.
 */
final class ReiText implements Component {
    /** The width of a page's text: REI's page, less its margins and scroll bar. */
    private static final int WIDTH = (int) (150 * 0.95) - 11;

    private final Component page;
    private Component fitted;

    ReiText(Component page) {
        this.page = page;
    }

    private Component text() {
        if (this.fitted == null && RenderSystem.isOnRenderThread()) {
            this.fitted = InfoPages.fitted(this.page, WIDTH, Minecraft.getInstance().font::width);
        }
        return this.fitted != null ? this.fitted : this.page;
    }

    @Override
    public Style getStyle() {
        return text().getStyle();
    }

    @Override
    public ComponentContents getContents() {
        return text().getContents();
    }

    @Override
    public List<Component> getSiblings() {
        return text().getSiblings();
    }

    @Override
    public FormattedCharSequence getVisualOrderText() {
        return Language.getInstance().getVisualOrder(this);
    }
}

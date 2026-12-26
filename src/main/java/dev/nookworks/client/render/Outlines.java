package dev.nookworks.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/** Vanilla's own outline of the block aimed at, for the shapes we draw in its place. */
public final class Outlines {
    private Outlines() {}

    /**
     * The lines it is drawn with ({@code LevelRenderer.submitBlockOutline}): a third kind with Improved Transparency on,
     * which draws no other see-through line and stopped the game at one.
     */
    public static RenderType lines(boolean highContrast) {
        return highContrast ? RenderTypes.linesDepthBias()
                : Minecraft.getInstance().gameRenderer.useImprovedTransparency() ? RenderTypes.linesTranslucentNoDepthWrite()
                : RenderTypes.linesTranslucent();
    }
}

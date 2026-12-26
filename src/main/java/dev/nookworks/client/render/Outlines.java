package dev.nookworks.client.render;

import net.minecraft.client.renderer.RenderType;
import dev.nookworks.port.render.RenderTypes;

/** Vanilla's own outline of the block aimed at, for the shapes we draw in its place. */
public final class Outlines {
    private Outlines() {}

    /** The lines it is drawn with. PORT: 1.21.1 has one kind; 26.3 a third with Improved Transparency on, which is not here. */
    public static RenderType lines(boolean highContrast) {
        return highContrast ? RenderTypes.linesDepthBias() : RenderTypes.linesTranslucent();
    }
}

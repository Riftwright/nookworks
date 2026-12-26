package dev.nookworks.client.gui;

import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;
import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;

/**
 * Many small filled rectangles as one thing on the screen: what is drawn in code a pixel at a time - the settings'
 * rope, a window onto another dimension. The game holds every {@code fill} against all the others of its layer, every
 * frame, to see which lies over which: the rope's 2,700 of them were 2.6 million comparisons, 15 ms of a frame at 1080p
 * and GUI Scale 2 (the review of 2026-12-24). Given together they are one, drawn in the order they were put in.
 * <p>
 * {@code new Fills()}, then {@link #fill} as {@code GuiGraphicsExtractor#fill} takes it, then {@link #draw} once.
 */
public final class Fills {
    private final IntArrayList quads = new IntArrayList();
    private int left = Integer.MAX_VALUE;
    private int top = Integer.MAX_VALUE;
    private int right = Integer.MIN_VALUE;
    private int bottom = Integer.MIN_VALUE;

    /** A rectangle from (x0, y0) to (x1, y1), over those before it. */
    public void fill(int x0, int y0, int x1, int y1, int colour) {
        if (x0 >= x1 || y0 >= y1) {
            return;
        }
        this.quads.add(x0);
        this.quads.add(y0);
        this.quads.add(x1);
        this.quads.add(y1);
        this.quads.add(colour);
        this.left = Math.min(this.left, x0);
        this.top = Math.min(this.top, y0);
        this.right = Math.max(this.right, x1);
        this.bottom = Math.max(this.bottom, y1);
    }

    /** All of them on the screen, over what is there. */
    public void draw(GuiGraphicsExtractor g) {
        if (this.quads.isEmpty()) {
            return;
        }
        Matrix3x2f pose = new Matrix3x2f(g.pose());
        ScreenRectangle scissor = g.peekScissorStack();
        ScreenRectangle bounds = new ScreenRectangle(this.left, this.top, this.right - this.left, this.bottom - this.top).transformMaxBounds(pose);
        g.submitGuiElementRenderState(new State(this.quads.toIntArray(), pose, scissor, scissor == null ? bounds : scissor.intersection(bounds)));
    }

    private record State(int[] quads, Matrix3x2fc pose, @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds)
            implements GuiElementRenderState {
        @Override
        public void buildVertices(VertexConsumer vertices) {
            for (int i = 0; i < this.quads.length; i += 5) {
                int x0 = this.quads[i];
                int y0 = this.quads[i + 1];
                int x1 = this.quads[i + 2];
                int y1 = this.quads[i + 3];
                int colour = this.quads[i + 4];
                vertices.addVertexWith2DPose(this.pose, x0, y0).setColor(colour);
                vertices.addVertexWith2DPose(this.pose, x0, y1).setColor(colour);
                vertices.addVertexWith2DPose(this.pose, x1, y1).setColor(colour);
                vertices.addVertexWith2DPose(this.pose, x1, y0).setColor(colour);
            }
        }

        @Override
        public RenderPipeline pipeline() {
            return RenderPipelines.GUI;
        }

        @Override
        public TextureSetup textureSetup() {
            return TextureSetup.noTexture();
        }
    }
}

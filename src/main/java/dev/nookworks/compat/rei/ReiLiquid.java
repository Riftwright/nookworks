package dev.nookworks.compat.rei;

import org.joml.Matrix4f;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;

import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.entry.renderer.ForwardingEntryRenderer;
import me.shedaniel.rei.api.client.util.ClientEntryStacks;
import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.api.common.util.EntryStacks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;

/**
 * PORT (1.21.1 only): a liquid in a slot of our pages, in its own colours. REI 16 hands the light and the overlay of a
 * liquid's picture to each other's places, so it draws every liquid as in a cave with no torch, water and lava too: all but
 * black. Ours is drawn as a flat picture, which asks for no light; the tooltip stays REI's. REI's own list is left as it is.
 */
final class ReiLiquid<T> extends ForwardingEntryRenderer<T> {
    private final Fluid liquid;
    /** How high it stands, of the slot's height. */
    private final float ratio;

    private ReiLiquid(EntryStack<T> stack, Fluid liquid, float ratio) {
        super(stack.getDefinition().getRenderer());
        this.liquid = liquid;
        this.ratio = ratio;
    }

    static EntryStack<?> of(Fluid liquid, long amount, long full) {
        return drawn(EntryStacks.of(liquid, amount), liquid, Mth.clamp((float) amount / full, 0F, 1F));
    }

    private static <T> EntryStack<T> drawn(EntryStack<T> stack, Fluid liquid, float ratio) {
        return ClientEntryStacks.setRenderer(stack, new ReiLiquid<>(stack, liquid, ratio));
    }

    @Override
    public void render(EntryStack<T> entry, GuiGraphics graphics, Rectangle bounds, int mouseX, int mouseY, float delta) {
        IClientFluidTypeExtensions looks = IClientFluidTypeExtensions.of(this.liquid);
        ResourceLocation still = looks.getStillTexture();
        if (still == null) {
            return;
        }
        TextureAtlasSprite picture = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(still);
        int height = Math.max(1, Math.round(bounds.height * this.ratio));
        // the picture is cut, not squeezed: its lowest rows, as many as the liquid is high
        float top = picture.getV(1F - (float) height / bounds.height);
        int colour = looks.getTintColor() | 0xFF000000;
        graphics.flush();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS);
        Matrix4f pose = graphics.pose().last().pose();
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        int left = bounds.x;
        int right = bounds.getMaxX();
        int bottom = bounds.getMaxY();
        buffer.addVertex(pose, left, bottom, 0F).setUv(picture.getU0(), picture.getV1()).setColor(colour);
        buffer.addVertex(pose, right, bottom, 0F).setUv(picture.getU1(), picture.getV1()).setColor(colour);
        buffer.addVertex(pose, right, bottom - height, 0F).setUv(picture.getU1(), top).setColor(colour);
        buffer.addVertex(pose, left, bottom - height, 0F).setUv(picture.getU0(), top).setColor(colour);
        BufferUploader.drawWithShader(buffer.buildOrThrow());
    }
}

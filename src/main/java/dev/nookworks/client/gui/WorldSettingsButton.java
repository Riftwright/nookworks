package dev.nookworks.client.gui;

import dev.nookworks.NookworksNetwork;
import dev.nookworks.port.gui.GuiGraphicsExtractor;
import dev.nookworks.port.gui.InputWithModifiers;
import dev.nookworks.port.gui.PortButton;
import dev.nookworks.port.gui.RenderPipelines;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * PORT: the way to this world's settings beside the difficulty on the Options screen
 * ({@link dev.nookworks.client.WorldFeaturesClient#beside}): a square as large as the difficulty's lock, with the three
 * sliders of a machine's settings tab; its tooltip says what it opens.
 */
public final class WorldSettingsButton extends PortButton {
    public static final int SIZE = 20;

    public WorldSettingsButton() {
        super(0, 0, SIZE, SIZE, Component.translatable("nookworks.world_features.button"));
        setTooltip(Tooltip.create(getMessage()));
    }

    @Override
    public void onPress(InputWithModifiers input) {
        PacketDistributor.sendToServer(new NookworksNetwork.AskWorldParts());
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        this.extractDefaultSprite(graphics);
        graphics.blit(RenderPipelines.GUI_TEXTURED, MachineStyle.TABS, this.getX() + 2, this.getY() + 2, 0, 0, 16, 16, 48, 16);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        this.defaultButtonNarrationText(output);
    }
}

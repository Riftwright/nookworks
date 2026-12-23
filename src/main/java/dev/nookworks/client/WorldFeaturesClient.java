package dev.nookworks.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import dev.nookworks.Nookworks;
import dev.nookworks.NookworksNetwork;
import dev.nookworks.client.gui.WorldSettingsButton;
import dev.nookworks.client.gui.WorldSettingsScreen;
import dev.nookworks.feature.WorldFeatures;
import dev.nookworks.recycling.Compressing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.EqualSpacingLayout;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The client's side of each world's choice of parts ({@link WorldFeatures}): the button to its screen of settings on the Create World
 * screen's More tab, under vanilla's Game Rules, Experiments and Data Packs (its settings, if the pack switched the choice of parts off),
 * and forgetting a server's word on leaving it.
 */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class WorldFeaturesClient {
    private WorldFeaturesClient() {}

    /** Adds the button to the More tab's column of buttons, {@code moreTab} ({@code CreateWorldMoreTabMixin}). */
    public static void addButton(GridLayout moreTab) {
        int[] rows = {0};
        moreTab.visitChildren(child -> rows[0]++); // one button a row: ours goes under the last, another mod's too
        moreTab.addChild(Button.builder(Component.translatable("nookworks.world_features.button"), button -> open())
                .width(210).build(), rows[0], 0);
    }

    /**
     * PORT: Options, opened in a world, with the way to this world's settings at the end of the difficulty's place in its
     * header ({@code OptionsScreenMixin}). 26.3 has a button of its own under the difficulty on the pause menu's World
     * Options, a screen this version has not; the difficulty is here, and here a world's own settings are looked for (the
     * user, 2026-12-22). The place keeps its width: the difficulty (the Online button, on a server) gives the little
     * button its room, the lock stays beside it. None on a server without the mod.
     *
     * @param online what the game has there: the difficulty and its lock, or a button alone
     */
    public static LayoutElement beside(LayoutElement online) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getConnection() == null || !minecraft.getConnection().hasChannel(NookworksNetwork.AskWorldParts.TYPE)) {
            return online;
        }
        List<AbstractWidget> widgets = new ArrayList<>();
        online.visitWidgets(widgets::add);
        AbstractWidget widest = widgets.stream().max(Comparator.comparingInt(AbstractWidget::getWidth)).orElse(null);
        if (widest == null || widest.getWidth() < 3 * WorldSettingsButton.SIZE) {
            return online; // another mod's, and no room to take
        }
        int width = widgets.stream().mapToInt(AbstractWidget::getWidth).sum();
        widest.setWidth(widest.getWidth() - WorldSettingsButton.SIZE);
        EqualSpacingLayout row = new EqualSpacingLayout(width, 0, EqualSpacingLayout.Orientation.HORIZONTAL);
        widgets.forEach(row::addChild);
        row.addChild(new WorldSettingsButton());
        return row;
    }

    private static void open() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof CreateWorldScreen parent) {
            minecraft.setScreen(WorldSettingsScreen.creating(parent));
        }
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        WorldFeatures.leftServer();
        Compressing.leftServer(); // what the server said presses (the Compressor's slots), too
    }
}

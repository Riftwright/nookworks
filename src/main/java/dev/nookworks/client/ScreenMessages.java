package dev.nookworks.client;

import dev.nookworks.Nookworks;
import dev.nookworks.client.gui.MachineStyle;
import dev.nookworks.machine.MachineStatus;
import java.util.List;
import net.minecraft.client.Minecraft;
import dev.nookworks.port.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.Util;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.jspecify.annotations.Nullable;

/**
 * A message of ours over the hotbar told while a container is open: its screen lies over the hotbar, so nobody read that a
 * Sorter's filter was full. A display over the screen says it too, for three seconds.
 */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class ScreenMessages {
    private static final long SHOWN = 3000L;

    /** The screen a message came to, what it said, and till when it is shown. */
    private record Said(Screen screen, Component words, long till) {}

    private static @Nullable Said said;

    @SubscribeEvent
    static void onMessage(ClientChatReceivedEvent.System event) {
        if (event.isOverlay() && Minecraft.getInstance().screen instanceof AbstractContainerScreen<?> screen
                && event.getMessage().getContents() instanceof TranslatableContents words && words.getKey().startsWith("message.nookworks.")) {
            said = new Said(screen, event.getMessage().plainCopy(), Util.getMillis() + SHOWN);
        }
    }

    /** Above the panel where there is room, else over its title. */
    @SubscribeEvent
    static void onRender(ScreenEvent.Render.Post event) { // PORT: 26.3's Render.Foreground, which 1.21.1 lacks
        Said now = said;
        if (now == null) {
            return;
        }
        if (now.screen() != event.getScreen() || Util.getMillis() > now.till()) {
            said = null;
            return;
        }
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) now.screen();
        GuiGraphicsExtractor g = GuiGraphicsExtractor.of(event.getGuiGraphics());
        Minecraft mc = Minecraft.getInstance();
        int w = screen.getXSize();
        List<FormattedCharSequence> lines = MachineStyle.wrap(mc.font, now.words(), w - 16);
        int h = lines.size() * 9 + 5;
        int x = screen.getGuiLeft();
        int y = screen.getGuiTop() - h - 2;
        if (y < 2) {
            y = screen.getGuiTop() + 3;
            x += 3;
            w -= 6;
            lines = MachineStyle.wrap(mc.font, now.words(), w - 16);
        }
        g.nextStratum();
        MachineStyle.display(g, x, y, w, lines.size() * 9 + 5, MachineStatus.Tone.BAD);
        for (int i = 0; i < lines.size(); i++) {
            g.text(mc.font, lines.get(i), x + 11, y + 3 + i * 9, MachineStyle.toneColour(MachineStatus.Tone.BAD), false);
        }
    }

    private ScreenMessages() {}
}

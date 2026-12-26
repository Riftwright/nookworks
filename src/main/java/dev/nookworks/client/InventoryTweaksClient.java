package dev.nookworks.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import dev.nookworks.Nookworks;
import dev.nookworks.client.gui.StorageScreen;
import dev.nookworks.client.gui.WheelSteps;
import dev.nookworks.inventory.InventoryTweaks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * Client side of the inventory tweaks: scroll-wheel transfer and Shift+drag quick move.
 * Turns itself off when Mouse Tweaks is installed so the two never act twice, and works only on vanilla's screens and
 * ours: another mod's screen may use the wheel itself (a list to scroll, a page to turn), and taking the wheel from it
 * would move items instead.
 */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class InventoryTweaksClient {
    private static final boolean MOUSE_TWEAKS_PRESENT = ModList.get().isLoaded("mousetweaks");

    static {
        if (MOUSE_TWEAKS_PRESENT) {
            Nookworks.LOGGER.info("Nookworks' inventory tweaks (the scroll wheel and Shift+drag) stand down: Mouse Tweaks is installed.");
        }
    }
    /** Slot indices already quick-moved during the current Shift+drag. */
    private static final Set<Integer> dragged = new HashSet<>();
    private static final WheelSteps WHEEL = new WheelSteps();

    /** A screen of vanilla's or of ours: the only ones whose use of the wheel is known. */
    static boolean ours(Screen screen) {
        String name = screen.getClass().getName();
        return name.startsWith("net.minecraft.") || name.startsWith("dev.nookworks.");
    }

    @SubscribeEvent
    static void onMousePressed(ScreenEvent.MouseButtonPressed.Pre event) {
        dragged.clear();
        if (event.getScreen() instanceof AbstractContainerScreen<?> screen && screen.getRawHoveredSlot() != null) {
            dragged.add(screen.getRawHoveredSlot().index); // vanilla handles the first slot itself
        }
    }

    // Pre, not Post: AbstractContainerScreen.mouseDragged reports every drag over a slot as handled, so Post
    // never fires there. The event is not cancelled, so vanilla dragging still runs afterwards.
    @SubscribeEvent
    static void onMouseDragged(ScreenEvent.MouseDragged.Pre event) {
        if (MOUSE_TWEAKS_PRESENT || !NookworksClientConfig.SHIFT_DRAG.getAsBoolean() || !dev.nookworks.feature.Features.enabled("inventory_tweaks")
                || event.getMouseButton() != InputConstants.MOUSE_BUTTON_LEFT || !event.getMouseButtonEvent().hasShiftDown()
                || !(event.getScreen() instanceof AbstractContainerScreen<?> screen)
                || screen instanceof CreativeModeInventoryScreen || !ours(screen)) {
            return;
        }
        AbstractContainerMenu menu = screen.getMenu();
        Slot slot = screen.getRawHoveredSlot();
        if (slot == null || !slot.hasItem() || !menu.getCarried().isEmpty() || waitingForRow(screen) || !dragged.add(slot.index)) {
            return;
        }
        if (!slot.mayPlace(slot.getItem())) {
            return; // an output - an anvil's, a trade's, a furnace's: passed over, it would be bought or forged
        }
        send(menu, List.of(new InventoryTweaks.Click(slot.index, 0, ContainerInput.QUICK_MOVE)));
    }

    @SubscribeEvent
    static void onMouseScrolled(ScreenEvent.MouseScrolled.Pre event) {
        if (MOUSE_TWEAKS_PRESENT || !NookworksClientConfig.WHEEL_TRANSFER.getAsBoolean() || !dev.nookworks.feature.Features.enabled("inventory_tweaks")
                || event.getScrollDeltaY() == 0
                || !(event.getScreen() instanceof AbstractContainerScreen<?> screen)
                || screen instanceof CreativeModeInventoryScreen
                || !ours(screen)) {
            return; // another mod's screen may use the wheel itself
        }
        Slot slot = screen.getRawHoveredSlot();
        if (screen instanceof StorageScreen
                && (slot == null || !(slot.container instanceof Inventory))) {
            return; // over the barrel's own rows the wheel scrolls them; over your own inventory it moves things, as anywhere
        }
        // Bundles use the scroll wheel themselves.
        if (slot == null || slot.getItem().has(DataComponents.BUNDLE_CONTENTS) || waitingForRow(screen)) {
            return;
        }
        boolean down = event.getScrollDeltaY() < 0;
        boolean push = down != NookworksClientConfig.INVERT_WHEEL.getAsBoolean();
        AbstractContainerMenu menu = screen.getMenu();
        List<InventoryTweaks.Click> clicks = push ? InventoryTweaks.pushOne(menu, screen.getMinecraft().player, slot)
                : InventoryTweaks.pullOne(menu, screen.getMinecraft().player, slot);
        if (clicks.isEmpty()) {
            return;
        }
        event.setCanceled(true);
        // an item a notch, whatever the Scroll Sensitivity, which the turn has in it: a touchpad's swipe is tens of small
        // turns, and sent an item for each
        double turned = event.getScrollDeltaY() / Math.max(0.01, screen.getMinecraft().options.mouseWheelSensitivity().get());
        for (int steps = Math.abs(WHEEL.add(turned)); steps > 0 && !clicks.isEmpty(); steps--) {
            send(menu, clicks);
            clicks = steps == 1 ? List.of() : push ? InventoryTweaks.pushOne(menu, screen.getMinecraft().player, slot)
                    : InventoryTweaks.pullOne(menu, screen.getMinecraft().player, slot);
        }
    }

    /**
     * A Storage Barrel whose next row is still on its way: what is on screen is the row before, and a click sent now
     * would land on the new one.
     */
    private static boolean waitingForRow(Screen screen) {
        return screen instanceof StorageScreen storage && storage.waitingForRow();
    }

    private static void send(AbstractContainerMenu menu, List<InventoryTweaks.Click> clicks) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode == null || mc.player == null) {
            return;
        }
        for (InventoryTweaks.Click click : clicks) {
            mc.gameMode.handleContainerInput(menu.containerId, click.slot(), click.button(), click.input(), mc.player);
        }
    }

    private InventoryTweaksClient() {}
}

package dev.nookworks.compat.recipes;

import java.util.ArrayList;
import java.util.List;

import dev.nookworks.NookworksNetwork;
import dev.nookworks.client.gui.SorterScreen;
import dev.nookworks.sorter.SorterMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * An item dragged from a viewer's list onto a sorter's filter slot or its Keep Out row registers it there, and onto the tag
 * picker's sample slot while it is open makes it the sample - as a click there with the item in hand would (the user,
 * 2026-11-10). The client's menu takes it at once, and the server from {@link NookworksNetwork.SetGhost}.
 */
public final class SorterDrops {
    /** One slot that takes it, 16 x 16 at {@code x}, {@code y} in the window. */
    public record Target(SorterMenu menu, int slot, int x, int y) {
        public boolean holds(double mouseX, double mouseY) {
            return mouseX >= this.x && mouseX < this.x + 16 && mouseY >= this.y && mouseY < this.y + 16;
        }

        /** Whether the slot took {@code stack}. */
        public boolean drop(ItemStack stack) {
            if (stack.isEmpty() || !this.menu.setGhost(this.slot, stack)) {
                return false;
            }
            ClientPacketDistributor.sendToServer(new NookworksNetwork.SetGhost(this.menu.containerId, this.slot, stack.copyWithCount(1)));
            return true;
        }
    }

    private SorterDrops() {}

    /** The slots that would take an item now. */
    public static List<Target> targets(SorterScreen screen) {
        List<Target> targets = new ArrayList<>();
        var player = Minecraft.getInstance().player;
        if (player == null || player.isSpectator()) {
            return targets; // a spectator changes nothing in a menu: no slot lights up to take it
        }
        SorterMenu menu = screen.getMenu();
        for (Slot slot : menu.slots) {
            if (menu.takesGhost(slot.index) && slot.isActive()) {
                targets.add(new Target(menu, slot.index, screen.left() + slot.x, screen.top() + slot.y));
            }
        }
        return targets;
    }
}

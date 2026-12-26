package dev.nookworks.inventory;

import java.util.function.Predicate;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * A menu with ghost slots - slots that show a copy of an item and take nothing from the player, as a sorter's filter -
 * which an item dragged from a recipe viewer's list (JEI) can set, as a click there with the item in hand would. The
 * client applies the drop to its own menu as it sends it ({@code NookworksNetwork.SetGhost}), and the server from the
 * packet, through {@link #dropped}.
 */
public interface GhostSlots {
    /** The most data a ghost keeps, as the game measures a tag: a book of enchantments or a named tool is some hundred bytes. */
    int HEAVIEST = 8_192;

    /**
     * What a ghost slot keeps of {@code shown}: one of it, with all its data - or of one heavy with data (a shulker box of
     * written books, or what a changed client makes up) its kind alone, as Nook Technology's keep it. Data nested some 500
     * deep, which a client may send, lies deeper than the game reads once it is saved in the block, and the whole chunk
     * was made anew (the review of 2026-12-24).
     */
    static ItemStack of(ItemStack shown, HolderLookup.Provider registries) {
        if (shown.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack one = shown.copyWithCount(1);
        if (one.isComponentsPatchEmpty()) {
            return one;
        }
        Tag saved = ItemStack.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), one).result().orElse(null);
        return saved != null && saved.sizeInBytes() <= HEAVIEST ? one : new ItemStack(shown.getItem());
    }

    /**
     * Whether the wheel turned over a screen of {@code menu} stops there: its pointer over a slot that holds what no hand
     * takes out of it, a ghost. {@code under} says which slot the pointer is over, asked of the shown ones in their order.
     * A wheel a screen leaves unanswered goes on to other mods, and Mouse Tweaks (in the series' pack) plays a plain click
     * on that slot for each notch, to send what it holds to the other inventory: over a Sorter's filter that click cleared
     * the entry. Nook Technology's screens ask the same way.
     */
    static boolean keepsWheel(AbstractContainerMenu menu, Player player, Predicate<Slot> under) {
        for (Slot slot : menu.slots) {
            if (slot.isActive() && under.test(slot)) {
                return slot.hasItem() && !slot.mayPickup(player);
            }
        }
        return false;
    }

    /** Whether slot {@code slot} takes a dropped item just now (a ghost slot, and shown). */
    boolean takesGhost(int slot);

    /** Sets slot {@code slot} to {@code stack} as a click there with it in hand would: whether it took it. */
    boolean setGhost(int slot, ItemStack stack);

    /**
     * {@code item} dropped onto slot {@code slot} of {@code player}'s open menu {@code containerId}: set there if that
     * menu is still the one open, may still be used, and takes it there now. Whether it was set. Never by a spectator,
     * who may look into a menu but change nothing in it, as vanilla's menu clicks keep them (r22 CXC-008).
     */
    static boolean dropped(Player player, int containerId, int slot, ItemStack item) {
        return !item.isEmpty() && !player.isSpectator() && !player.isDeadOrDying() && player.containerMenu.containerId == containerId
                && player.containerMenu instanceof GhostSlots ghosts && player.containerMenu.stillValid(player)
                && ghosts.takesGhost(slot) && ghosts.setGhost(slot, of(item, player.level().registryAccess()));
    }
}

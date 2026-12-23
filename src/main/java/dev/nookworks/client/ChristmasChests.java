package dev.nookworks.client;

import java.time.format.DateTimeFormatter;
import java.util.List;

import net.minecraft.util.SpecialDates;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Vanilla draws a chest and a trapped chest as presents from December 24 to 26, and has no switch for it: a player's own
 * setting keeps their usual look (the user, 2026-12-23). A chest is drawn by three ways, each with a hook of its own that
 * asks here as it draws, so the setting takes hold at once: the block ({@code ChestRendererMixin}), the block carried by a
 * minecart ({@code IsXmasMixin}) and the item ({@code LocalTimeMixin}).
 */
public final class ChristmasChests {
    /** The days of the presents as vanilla's item models name them ("12-24"). */
    public static final List<String> DAYS = SpecialDates.CHRISTMAS_RANGE.stream().map(DateTimeFormatter.ofPattern("MM-dd")::format).toList();

    private ChristmasChests() {}

    /** Whether the player wants the chests' usual look on those days. */
    public static boolean usualLook() {
        return NookworksClientConfig.SPEC.isLoaded() && !NookworksClientConfig.CHRISTMAS_CHESTS.get();
    }

    /** What the model of {@code stack} is told the day is, {@code day} being today: no day at all where a chest would turn into a present. */
    public static String dayFor(ItemStack stack, String day, boolean usualLook) {
        return usualLook && DAYS.contains(day) && (stack.is(Items.CHEST) || stack.is(Items.TRAPPED_CHEST)) ? "" : day;
    }
}

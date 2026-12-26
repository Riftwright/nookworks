package dev.nookworks.client;

/**
 * Vanilla draws a chest and a trapped chest as presents from December 24 to 26, and has no switch for it: a player's own
 * setting keeps their usual look (the user, 2026-12-23). PORT: on 1.21.1 the block, the block carried by a minecart and
 * the item are all drawn by the chest's one renderer, which asks {@code Sheets.chooseMaterial} for its picture as it
 * draws: one hook there ({@code SheetsMixin}) takes hold of all three at once. (26.3 draws them by three ways.)
 */
public final class ChristmasChests {
    private ChristmasChests() {}

    /** Whether the player wants the chests' usual look on those days. */
    public static boolean usualLook() {
        return NookworksClientConfig.SPEC.isLoaded() && !NookworksClientConfig.CHRISTMAS_CHESTS.get();
    }

    /** Whether a chest is drawn as a present, {@code presents} being what the game has it. */
    public static boolean presents(boolean presents, boolean usualLook) {
        return presents && !usualLook;
    }
}

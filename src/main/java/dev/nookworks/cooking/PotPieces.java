package dev.nookworks.cooking;

/**
 * How many of each thing in an Iron Pot or a Frying Pan are drawn (the client's IronPotRenderer). Every kind gets a
 * piece in turn, then a second each, and so on, until {@link #MOST} are shown: a pot of four eggs shows four, as its
 * four Boiled Eggs do when they are done, and a soup of five things still shows each of them (the user, 2026-11-30:
 * 卵を鍋に４つ入れても、三つしか浮かんでない。しかも調理が完了したらちゃんと４つになる - it drew three of a kind at most).
 * Kept here, apart from the renderer, so a GameTest can count it.
 */
public final class PotPieces {
    /** Pieces in a vessel at most: a ring of six round one in the middle. */
    public static final int MOST = 7;

    private PotPieces() {}

    /**
     * For each kind ({@code counts}: how many of it there are, 0 for one not drawn), how many of it to draw, {@code room}
     * in all at most, a piece of each kind in turn.
     */
    public static int[] shown(int[] counts, int room) {
        int[] shown = new int[counts.length];
        int left = Math.max(0, room);
        boolean more = true;
        while (left > 0 && more) {
            more = false;
            for (int i = 0; i < counts.length && left > 0; i++) {
                if (shown[i] < counts[i]) {
                    shown[i]++;
                    left--;
                    more = true;
                }
            }
        }
        return shown;
    }

    /** How many of a finished dish to draw: as many as there are, up to {@link #MOST}, two fewer with dishes waiting beside it. */
    public static int dishShown(int count, boolean waiting) {
        return Math.min(count, waiting ? MOST - 2 : MOST);
    }
}

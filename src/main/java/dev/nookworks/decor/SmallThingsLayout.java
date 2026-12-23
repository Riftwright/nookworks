package dev.nookworks.decor;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.Direction;

/**
 * Where the things of a mixed set stand ({@link SmallThingsBlock}), worked out from how wide each is: two side by side;
 * more in two rows, dishes in the front one as whoever set the first thing down sees it and the rest behind (the user,
 * 2026-12-22: rice and a cup side by side), the rows filled in the order the things were set down. Things stand near one
 * another, as one lays a table, but none touches the next.
 */
public final class SmallThingsLayout {
    /** The room left between two things side by side, and between the rows, where the block has it, in pixels. */
    private static final double BESIDE = 2.0;
    private static final double BEHIND = 1.5;
    /** The room the things and what is between them take at most, in pixels: they stay on their block. */
    private static final double ROOM = 14.8;
    /** A thing stands this far out of its row's line at most, one back, the next forward. */
    private static final double OFF = 0.4;
    /** With no dish in front, the rows stand this far to either side of one another at most: none hides the one behind it. */
    private static final double ASIDE = 0.9;

    private SmallThingsLayout() {}

    /**
     * Where each of some things stands, {x, z} in pixels, on a block facing {@code facing}: {@code half} half the width of
     * each, {@code front} whether it stands to the front.
     */
    public static double[][] spots(double[] half, boolean[] front, Direction facing) {
        int n = half.length;
        List<Integer> back = new ArrayList<>();
        List<Integer> fore = new ArrayList<>();
        if (n <= 2) {
            for (int i = 0; i < n; i++) {
                back.add(i);
            }
        } else {
            for (int i = 0; i < n; i++) {
                (front[i] ? fore : back).add(i);
            }
            // two to a row: what the back row has no room for stands in front, and a front row too full gives way
            while (back.size() > 2) {
                fore.add(back.remove(2));
            }
            while (fore.size() > 2) {
                back.add(fore.removeLast());
            }
        }
        double[][] at = new double[n][];
        double deepBack = deep(back, half);
        double deepFore = deep(fore, half);
        double between = fore.isEmpty() ? BEHIND : gap(deepBack + deepFore, BEHIND);
        double total = deepBack + (fore.isEmpty() ? 0 : between + deepFore);
        double off = Math.min(OFF, between / 3);
        boolean dish = false;
        for (boolean one : front) {
            dish |= one;
        }
        double aside = dish || fore.isEmpty() ? 0 : Math.max(0, Math.min(ASIDE, (ROOM - Math.max(wide(back, half), wide(fore, half))) / 2));
        row(back, half, -aside, -total / 2 + deepBack / 2, off, at);
        row(fore, half, aside, total / 2 - deepFore / 2, off, at);
        for (int i = 0; i < n; i++) {
            at[i] = turn(at[i][0], at[i][1], facing);
        }
        return at;
    }

    private static double deep(List<Integer> row, double[] half) {
        return 2 * row.stream().mapToDouble(i -> half[i]).max().orElse(0);
    }

    private static double gap(double taken, double wanted) {
        return Math.max(0.1, Math.min(wanted, ROOM - taken));
    }

    /** How wide a row stands, with the room between its things. */
    private static double wide(List<Integer> row, double[] half) {
        double width = 2 * row.stream().mapToDouble(i -> half[i]).sum();
        return row.size() < 2 ? width : width + gap(width, BESIDE);
    }

    /** One row's things from left to right, about {@code middle}, at {@code z}; from the block's middle, in pixels. */
    private static void row(List<Integer> row, double[] half, double middle, double z, double off, double[][] at) {
        double beside = row.size() < 2 ? 0 : gap(2 * row.stream().mapToDouble(i -> half[i]).sum(), BESIDE);
        double x = middle - wide(row, half) / 2;
        for (int k = 0; k < row.size(); k++) {
            int i = row.get(k);
            at[i] = new double[] {x + half[i], z + (row.size() < 2 ? 0 : k % 2 == 0 ? -off : off)};
            x += 2 * half[i] + beside;
        }
    }

    /** {@code x}, {@code z} from the block's middle with the front to the south, on a block whose front is {@code facing}. */
    private static double[] turn(double x, double z, Direction facing) {
        return switch (facing) {
            case WEST -> new double[] {8 - z, 8 + x};
            case NORTH -> new double[] {8 - x, 8 - z};
            case EAST -> new double[] {8 + z, 8 - x};
            default -> new double[] {8 + x, 8 + z};
        };
    }
}

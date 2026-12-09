package dev.nookworks;

/**
 * Minecraft's {@code Mth.clamp}, which 26.4 took out in favour of {@link Math#clamp}. Kept as it was because
 * {@code Math.clamp} throws when {@code min > max}, where the old one gave {@code max} (or {@code min} for the
 * floating ones): a range worked out at run time that comes out empty must not crash.
 */
public final class Clamp {
    public static int clamp(int value, int min, int max) {
        return Math.min(Math.max(value, min), max);
    }

    public static long clamp(long value, long min, long max) {
        return Math.min(Math.max(value, min), max);
    }

    public static float clamp(float value, float min, float max) {
        return value < min ? min : Math.min(value, max);
    }

    public static double clamp(double value, double min, double max) {
        return value < min ? min : Math.min(value, max);
    }

    private Clamp() {}
}

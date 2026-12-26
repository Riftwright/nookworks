package dev.nookworks.punchingbag;

import java.util.ArrayList;
import java.util.List;

import dev.nookworks.Decimals;

/** The damage written in the air by a Punching Bag: each number jumps out, rises and is gone in under two seconds. */
public final class BagNumbers {
    /** Ticks. */
    public static final int LIFE = 34;
    private static final int MOST = 24;
    /** How much farther from the bag the next ones come out, in blocks, so that a burst's can be told apart. */
    private static final float[] OUT = {0.0F, 0.3F, 0.1F, 0.4F, 0.2F};

    private final List<Shown> shown = new ArrayList<>();
    private int count;

    /** A number in the air. {@code second}: every other one, which is on the bag's other side. */
    public static final class Shown {
        public final String text;
        public final Blows.Kind kind;
        public final float out;
        public final boolean second;
        private int age;

        private Shown(String text, Blows.Kind kind, float out, boolean second) {
            this.text = text;
            this.kind = kind;
            this.out = out;
            this.second = second;
        }

        public float size() {
            return this.kind.strong() ? 1.35F : 1.0F;
        }

        public int age() {
            return this.age;
        }
    }

    void add(Blows.Kind kind, float damage) {
        this.shown.add(new Shown(text(damage), kind, OUT[this.count % OUT.length], this.count % 2 == 1));
        this.count++;
        if (this.shown.size() > MOST) {
            this.shown.removeFirst();
        }
    }

    void tick() {
        this.shown.removeIf(number -> ++number.age >= LIFE);
    }

    public List<Shown> shown() {
        return this.shown;
    }

    /**
     * To a tenth; whole where it is whole, and from a hundred on; shortened from ten thousand on; written as the player's
     * language writes numbers. Public for tests.
     */
    public static String text(float damage) {
        if (damage < 99.95F) {
            return tenths(damage, "");
        }
        if (damage < 9999.5F) {
            return Decimals.grouped(Math.round(damage)).getString();
        }
        if (damage < 999.95E3F) {
            return tenths(damage / 1.0E3F, "k");
        }
        if (damage < 999.95E6F) {
            return tenths(damage / 1.0E6F, "M");
        }
        return damage < 999.95E9F ? tenths(damage / 1.0E9F, "B") : "∞";
    }

    private static String tenths(float number, String unit) {
        return Decimals.of(number, 1).getString() + unit;
    }
}

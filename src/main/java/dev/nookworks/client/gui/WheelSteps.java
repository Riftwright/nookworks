package dev.nookworks.client.gui;

/**
 * The mouse wheel in whole notches. A screen is handed the raw value: one of 1 a notch from an ordinary wheel, but tens
 * of small fractions for one swipe of a touchpad or a turn of a free-spinning wheel, and a list that moved a row for
 * each ran to its end. The fractions are added up, as vanilla does for the hotbar (its ScrollWheelHandler); turning
 * the other way starts again.
 */
public final class WheelSteps {
    /** Ten tenths fall a hair short of one. */
    private static final double HAIR = 1.0E-6;

    private double held;

    /** The whole notches {@code delta} makes with what is left of those before it: up positive, down negative. */
    public int add(double delta) {
        if (delta == 0) {
            return 0;
        }
        if (Math.signum(delta) != Math.signum(this.held)) {
            this.held = 0;
        }
        this.held += delta;
        int steps = (int) (this.held + Math.signum(this.held) * HAIR);
        this.held -= steps;
        return steps;
    }
}

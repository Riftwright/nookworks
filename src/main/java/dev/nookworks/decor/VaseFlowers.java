package dev.nookworks.decor;

import java.util.ArrayList;
import java.util.List;

/**
 * How the flowers standing in a set of bottles are arranged ({@link PlacedBottlesBlock}): how tall each stands and which
 * way it leans, worked out from where they stand and the side each was put in from - common to the renderer and the
 * GameTests. A florist stands the back of an arrangement taller and fans it out, so a flower behind another is seen
 * over it and between, not hidden: the flowers in a set of four stand in two rows of two, each behind another as seen
 * from the side they face, and drawn upright and level they hide half the set (the second review, 2026-12-01).
 * <p>
 * Each flower is drawn at one of five heights, the suffixes of its models' folders (tools/textures/gen_vase_flowers.py):
 * raised two steps and one (at the back of a set), whole, cut back one step and two (the Fine Shears). A step is a pixel
 * and a half.
 */
public final class VaseFlowers {
    /** The heights' suffixes, highest first; {@link #WHOLE} is the whole stem's. */
    public static final List<String> HEIGHTS = List.of("_up2", "_up1", "", "_cut1", "_cut2");
    public static final int WHOLE = 2;
    /** The kinds of a flower's model, the start of their folders: what is always drawn (a tulip's cup, the chorus
     * sprig, a resource pack's flower), the front plane, the side plane, and what of each glows. */
    public static final List<String> PARTS = List.of("vase_flower", "vase_flower_front", "vase_flower_side",
            "vase_flower_glow_front", "vase_flower_glow_side");
    /** How far behind the flower nearest the viewer a flower stands for a step taller, in pixels. */
    private static final double STEP_BEHIND = 3.5;
    /** The lean of a flower at the back, toward the set's middle and away; of one at the front, out and toward. */
    public static final float BACK_LEAN = 9.0F;
    public static final float FRONT_LEAN = 6.0F;

    private VaseFlowers() {}

    /** Every folder a flower's models may be in. */
    public static List<String> folders() {
        List<String> all = new ArrayList<>();
        for (String part : PARTS) {
            for (String height : HEIGHTS) {
                all.add(part + height);
            }
        }
        return all;
    }

    /** Which way a flower turned to {@code turn} (degrees, as an entity's yaw) faces, {x, z}: toward whoever put it in. */
    public static double[] facing(float turn) {
        double rad = Math.toRadians(turn);
        return new double[] {-Math.sin(rad), Math.cos(rad)};
    }

    /** Where vessel {@code place} of {@code spots} (in pixels) stands from the block's middle, {x, z} in pixels. */
    private static double[] at(double[][] spots, int place) {
        return new double[] {spots[place][0] - 8, spots[place][1] - 8};
    }

    /** {@link #rise(int, boolean[], float[], double[][])} for a set of bottles. */
    public static int rise(int place, boolean[] shown, float[] turns) {
        return rise(place, shown, turns, PlacedBottlesBlock.AT);
    }

    /** {@link #lean(int, boolean[], float[], double[][])} for a set of bottles. */
    public static float @org.jspecify.annotations.Nullable [] lean(int place, boolean[] shown, float[] turns) {
        return lean(place, shown, turns, PlacedBottlesBlock.AT);
    }

    /**
     * How many steps the flower at {@code place} stands raised, 0 to 2: by how far it stands behind the nearest other
     * flower of the set, seen from the side it faces. A flower alone, or beside the others, is not raised.
     */
    public static int rise(int place, boolean[] shown, float[] turns, double[][] spots) {
        double[] f = facing(turns[place]);
        double[] p = at(spots, place);
        double mine = p[0] * f[0] + p[1] * f[1];
        double behind = 0;
        for (int other = 0; other < Math.min(shown.length, spots.length); other++) {
            if (other != place && shown[other]) {
                double[] q = at(spots, other);
                behind = Math.max(behind, q[0] * f[0] + q[1] * f[1] - mine);
            }
        }
        return (int) Math.max(0, Math.min(2, Math.round(behind / STEP_BEHIND)));
    }

    /** The height a flower is drawn at, as an index of {@link #HEIGHTS}: raised {@code rise} steps, cut back {@code cut}. */
    public static int height(int cut, int rise) {
        return Math.max(0, Math.min(HEIGHTS.size() - 1, WHOLE + cut - rise));
    }

    /**
     * The lean of the flower at {@code place} in a set, {toward, degrees}: toward as a yaw ({x, z} = {sin, cos}), or
     * null for a flower with none in front of it or behind it (it leans its own way, as one alone does). One at the back
     * leans toward the set's middle, seen from the side it faces, and away, so it shows between the ones in front; one
     * at the front leans out and toward, so the ones behind it show.
     */
    public static float @org.jspecify.annotations.Nullable [] lean(int place, boolean[] shown, float[] turns, double[][] spots) {
        double[] f = facing(turns[place]);
        double[] r = {f[1], -f[0]};
        double[] p = at(spots, place);
        double near = p[0] * f[0] + p[1] * f[1];
        double across = p[0] * r[0] + p[1] * r[1];
        double before = 0;
        double after = 0;
        double sum = across;
        int count = 1;
        for (int other = 0; other < Math.min(shown.length, spots.length); other++) {
            if (other != place && shown[other]) {
                double[] q = at(spots, other);
                double d = q[0] * f[0] + q[1] * f[1] - near;
                before = Math.max(before, d);
                after = Math.max(after, -d);
                sum += q[0] * r[0] + q[1] * r[1];
                count++;
            }
        }
        double side = across - sum / count;
        double out = Math.abs(side) < 1 ? 0 : Math.signum(side);
        double x;
        double z;
        float degrees;
        if (before >= STEP_BEHIND / 2) {
            x = -out * r[0] - 0.7 * f[0];
            z = -out * r[1] - 0.7 * f[1];
            degrees = BACK_LEAN;
        } else if (after >= STEP_BEHIND / 2) {
            x = out * r[0] + 0.5 * f[0];
            z = out * r[1] + 0.5 * f[1];
            degrees = FRONT_LEAN;
        } else {
            return null;
        }
        return new float[] {(float) Math.toDegrees(Math.atan2(x, z)), degrees};
    }
}

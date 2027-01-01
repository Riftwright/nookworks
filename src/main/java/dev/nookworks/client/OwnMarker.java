package dev.nookworks.client;

import java.util.Collections;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import com.google.common.collect.MapMaker;

import net.minecraft.util.Mth;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;

/**
 * Which of the players' markers on a map is one's own. A map tells the game neither whose a marker is nor where its middle
 * lies, but every map lies on one grid (that of its zoom), so where one's own marker must be, and which way it points,
 * follows from where one is. A marker comes a little late, so it is held against the last two seconds of one's way, and one left
 * behind (another dimension's map in the hand) is not taken for it. Off the map one's marker is a dot at its edge, which tells
 * less of where one is, at a corner nothing: there it is known by the way it points, which the game gives a dot too.
 */
public final class OwnMarker {
    private static final int REMEMBERS = 40;
    /** How far from its place a marker may lie, in half pixels of the map (as markers are placed), and how far turned, in sixteenths. */
    private static final int NEAR = 4;
    private static final int TURNED = 1;
    /** What a tick of lateness counts, against half a pixel: of two that fit, the one that keeps up. */
    private static final double LATE = 0.02;
    /** Where the game puts a marker that is off the map this way or that. */
    private static final int LOW_EDGE = -128;
    private static final int HIGH_EDGE = 127;
    /** What a dot at an edge counts, above any that is on the map, and one at a corner above that: of two that fit, the one that tells more. */
    private static final double EDGE = 1000.0;

    /** Behind the remembered ticks: where one is at this moment ({@link #here}). */
    private static final int HERE = REMEMBERS;

    private final double[] x = new double[REMEMBERS + 1];
    private final double[] z = new double[REMEMBERS + 1];
    private final int[] turned = new int[REMEMBERS + 1];
    private boolean here;
    private int known;
    private int last;
    /** The dots that did not keep up with one, by which they are another's, and every marker left behind, on the map too. One's own is a new one whenever it changes. */
    private final Set<MapDecoration> others = Collections.newSetFromMap(new MapMaker().weakKeys().makeMap());

    /** Where one is this tick, and one's yaw. */
    public void add(double atX, double atZ, float yaw) {
        last = (last + 1) % REMEMBERS;
        set(last, atX, atZ, yaw);
        known = Math.min(known + 1, REMEMBERS);
    }

    /**
     * Where one is as the map is drawn, which may be between two ticks. Set down elsewhere at a stroke (a Hub Stone, {@code /tp}),
     * one's dot there can be in before the tick that remembers the place: without this it fitted nothing and was held to be another's for good.
     */
    public void here(double atX, double atZ, float yaw) {
        set(HERE, atX, atZ, yaw);
        here = true;
    }

    private void set(int i, double atX, double atZ, float yaw) {
        x[i] = atX;
        z[i] = atZ;
        turned[i] = sixteenth(yaw);
    }

    public void forget() {
        known = 0;
        here = false;
        others.clear();
    }

    /** One has gone to another world or come back to life, and these are left behind: until they are new again, none of them is one's own. */
    public void leave(Iterable<MapDecoration> markers) {
        known = 0;
        here = false;
        markers.forEach(others::add);
    }

    /** One's own marker among {@code markers}, those of a map of zoom {@code scale}, or null. */
    public @Nullable MapDecoration on(Iterable<MapDecoration> markers, int scale) {
        MapDecoration own = null;
        double least = Double.MAX_VALUE;
        for (MapDecoration marker : markers) {
            boolean outside = marker.type().is(MapDecorationTypes.PLAYER_OFF_MAP) || marker.type().is(MapDecorationTypes.PLAYER_OFF_LIMITS);
            if (outside || marker.type().is(MapDecorationTypes.PLAYER)) {
                double off = off(marker, scale, outside);
                if (outside && off == Double.MAX_VALUE && known == REMEMBERS) {
                    others.add(marker);
                }
                if (off < least) {
                    least = off;
                    own = marker;
                }
            }
        }
        return own;
    }

    /** How ill {@code marker} fits, at the moment it fits best; {@link Double#MAX_VALUE} where it never does. */
    private double off(MapDecoration marker, int scale, boolean outside) {
        if (others.contains(marker)) {
            return Double.MAX_VALUE;
        }
        boolean anyX = outside && atEdge(marker.x());
        boolean anyY = outside && atEdge(marker.y());
        double tells = (anyX ? EDGE : 0.0) + (anyY ? EDGE : 0.0);
        double least = Double.MAX_VALUE;
        for (int late = here ? -1 : 0; late < known; late++) {
            int i = late < 0 ? HERE : Math.floorMod(last - late, REMEMBERS);
            int turn = Math.abs(marker.rot() - turned[i]);
            turn = Math.min(turn, 16 - turn);
            int x = anyX ? 0 : Math.abs(marker.x() - place(this.x[i], scale));
            int y = anyY ? 0 : Math.abs(marker.y() - place(z[i], scale));
            if (turn <= TURNED && x <= NEAR && y <= NEAR) {
                least = Math.min(least, tells + x + y + turn + Math.max(late, 0) * LATE);
            }
        }
        return least;
    }

    private static boolean atEdge(int at) {
        return at == LOW_EDGE || at == HIGH_EDGE;
    }

    /** Where on a map of this zoom {@code at} is marked, as {@code MapItemSavedData} places it on the map made about there: half pixels from the middle. */
    private static int place(double at, int scale) {
        int size = 128 << scale;
        int middle = Mth.floor((at + 64.0) / size) * size + size / 2 - 64;
        return (int) ((at - middle) / (1 << scale) * 2.0 + 0.5);
    }

    /** A yaw in sixteenths of a turn, as {@code MapItemSavedData} rounds the server's. */
    private static int sixteenth(float yaw) {
        double wrapped = Mth.wrapDegrees(yaw);
        return (int) ((wrapped + (wrapped < 0.0 ? -8.0 : 8.0)) * 16.0 / 360.0) & 15;
    }
}

package dev.nookworks.port.transfer;

import java.util.HashMap;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/**
 * What other mods' stores gave less of, for real, than they had promised a transaction. Their handlers have no transactions:
 * {@link LegacyIn} promises by simulated calls and draws for real only as the root commits, so a store seen through two
 * handler objects at once - a drawer, and the controller that shows the same drawer - promises its one stack twice. On 26.3
 * the second is told there is nothing left; here the taker would be handed both (a Storage Terminal gave out 20 of 10
 * diamonds; found by a review, 2026-12-15). One who takes out of several stores in one transaction commits through
 * {@link #commit} and hands out what came.
 */
public final class Shortfalls {
    private static final ThreadLocal<@Nullable Map<ItemResource, Integer>> ASKED = new ThreadLocal<>();

    private Shortfalls() {}

    /** Commits {@code root} (a root transaction, no other being finished), and says how many of each item did not come. */
    public static Map<ItemResource, Integer> commit(Transaction root) {
        Map<ItemResource, Integer> outer = ASKED.get();
        Map<ItemResource, Integer> missing = new HashMap<>();
        ASKED.set(missing);
        try {
            root.commit();
        } finally {
            if (outer == null) {
                ASKED.remove();
            } else {
                ASKED.set(outer);
            }
        }
        return missing;
    }

    static void add(ItemResource resource, int amount) {
        Map<ItemResource, Integer> missing = ASKED.get();
        if (missing != null) {
            missing.merge(resource, amount, Integer::sum);
        }
    }
}

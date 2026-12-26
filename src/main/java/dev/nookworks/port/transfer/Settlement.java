package dev.nookworks.port.transfer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/**
 * One root transaction's real calls to other mods' handlers, and the putting right of what came out different from what
 * they had promised. 1.21.1's handlers have no transactions: each is asked by itself, so one store seen through two handler
 * objects (a machine cabled at two of its faces, a battery's two ports on one network) promises its one room twice, and
 * a handler may do otherwise than it said. 26.3's cannot: the second is told what the first has taken.
 *
 * <p>As a root commits: other mods' handlers that give are drawn from first; what does not come is held back from what goes
 * into other mods' handlers, and the rest of it taken off what ours took in. What another mod's handler does not take goes
 * back to those of ours that gave it, then to the other mod's it was drawn from. {@link Transaction#fellShort} tells
 * whoever stands outside the transaction - a machine that takes off its own count what a call says went, another mod that
 * put something in - how much less moved.
 */
final class Settlement {
    /** Energy, as a kind beside the fluids ({@link FluidResource}). */
    static final Object ENERGY = new Object();

    /** One handler's turn: its journal and what was pending on it before this root. */
    record Turn<T>(ForeignJournal<T> journal, T before) {
        boolean gives() {
            return this.journal.gives(this.before);
        }

        void take(Settlement settlement) {
            this.journal.real(this.before, settlement);
        }
    }

    private record Given(ForeignJournal<?> by, Object kind, int amount) {}

    private @Nullable List<Given> given;
    /** Promised to be given, and neither come nor yet held back from anyone. */
    private @Nullable Map<Object, Integer> missing;
    /** Promised to be taken, and not taken nor yet given back. */
    private @Nullable Map<Object, Integer> over;
    private @Nullable Map<Object, Integer> fellShort;

    /** How much less of {@code kind} moved than the transaction had been promised. */
    int fellShort(Object kind) {
        return this.fellShort == null ? 0 : this.fellShort.getOrDefault(kind, 0);
    }

    /** {@code by} gave {@code came} of the {@code promised} drawn from it. */
    void gave(ForeignJournal<?> by, Object kind, int promised, int came) {
        if (came > 0) {
            if (this.given == null) {
                this.given = new ArrayList<>(1);
            }
            this.given.add(new Given(by, kind, came));
        }
        if (came < promised) {
            this.missing = add(this.missing, kind, promised - came);
            this.fellShort = add(this.fellShort, kind, promised - came);
        }
    }

    /** How much of the {@code promised} is there to be put into another mod's handler: less what has not come. */
    int toPut(Object kind, int promised) {
        int less = this.missing == null ? 0 : Math.min(promised, this.missing.getOrDefault(kind, 0));
        if (less > 0) {
            this.missing.merge(kind, -less, Integer::sum);
        }
        return promised - less;
    }

    /** A handler took {@code taken} of the {@code put} into it. */
    void took(Object kind, int put, int taken) {
        if (taken < put) {
            this.over = add(this.over, kind, put - taken);
            this.fellShort = add(this.fellShort, kind, put - taken);
        }
    }

    private static Map<Object, Integer> add(@Nullable Map<Object, Integer> to, Object kind, int amount) {
        Map<Object, Integer> map = to == null ? new HashMap<>(2) : to;
        map.merge(kind, amount, Integer::sum);
        return map;
    }

    /** The real calls of {@code turns}, those that give first, then what {@code journals} - all of the root's - have to put right. */
    @Nullable RuntimeException run(List<Turn<?>> turns, SnapshotJournal<?>[] journals, @Nullable RuntimeException failure) {
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < turns.size(); i++) {
                Turn<?> turn = turns.get(i);
                if (turn == null || pass == 0 && !turn.gives()) {
                    continue;
                }
                turns.set(i, null);
                try {
                    turn.take(this);
                } catch (RuntimeException e) {
                    failure = Transaction.add(failure, e, "calling another mod's handler");
                }
            }
        }
        if (this.over != null) {
            for (var e : this.over.entrySet()) {
                int left = e.getValue();
                for (int i = journals.length - 1; i >= 0 && left > 0; i--) {
                    left -= journals[i].takeBack(e.getKey(), left);
                }
                for (int i = 0; this.given != null && i < this.given.size() && left > 0; i++) {
                    Given from = this.given.get(i);
                    if (from.kind().equals(e.getKey())) {
                        left -= from.by().putBack(from.kind(), Math.min(left, from.amount()));
                    }
                }
            }
        }
        if (this.missing != null) {
            for (var e : this.missing.entrySet()) {
                int left = e.getValue();
                for (int i = journals.length - 1; i >= 0 && left > 0; i--) {
                    left -= journals[i].giveUp(e.getKey(), left);
                }
            }
        }
        return failure;
    }
}

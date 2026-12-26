package dev.nookworks.port.transfer;

/**
 * The journal of another mod's 1.21.1 handler ({@link LegacyIn}): inside a transaction it only asks (simulated calls) and
 * keeps what is pending; as a root commits, {@link #real} makes the real calls for what that root added - before any
 * handler of ours is told that the root is final, so that what comes out different from what was promised is put right
 * first ({@link Settlement}).
 *
 * @param <T> what is pending
 */
abstract class ForeignJournal<T> extends SnapshotJournal<T> {
    /** Whether the root that found {@code before} pending takes something out of the handler. */
    abstract boolean gives(T before);

    /** The real calls for what was added to {@code before}, which is what stays pending (a root around this one's). */
    abstract void real(T before, Settlement settlement);

    /** Puts up to {@code amount} of {@code kind}, just taken out of the handler, back into it for real; how much went. */
    abstract int putBack(Object kind, int amount);

    /** What a handler says it moved, held to what it was asked. */
    static int held(int said, int asked) {
        return Math.max(0, Math.min(said, asked));
    }
}

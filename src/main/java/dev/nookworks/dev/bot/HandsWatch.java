package dev.nookworks.dev.bot;

import com.google.gson.JsonObject;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * Whose hands NookAI's are (dev tooling, NookAI next, stage E, 2026-12-07; the client's HumanHands asks this). By
 * default the human motion model's (tools/vision/motion_live.py), but only while it answers: asked for about two seconds
 * with no answer - its process not started, closed or crashed - the walker's own hands take over at once, and the
 * model's again from its first answer. Nothing stands waiting for it: a tick it does not answer, the walker drives.
 * {@code bot set hands human|script} forces either; {@code auto} is the default. Pure, tested in BotRulesTests.
 */
public final class HandsWatch {
    /** Ticks asked with no answer before the model counts as gone (two seconds). */
    public static final int SILENT_TICKS = 40;

    /** {@code bot set hands auto|human|script}. */
    public enum Mode {
        /** The model's hands while it answers, the walker's otherwise (the default). */
        AUTO,
        /** The model's hands, answer or not (a tick it does not answer, the walker drives that tick). */
        HUMAN,
        /** The walker's own hands. */
        SCRIPT;

        /** The mode a {@code bot set hands} value names, or null. */
        public static @Nullable Mode parse(String value) {
            return switch (value.toLowerCase(Locale.ROOT)) {
                case "auto" -> AUTO;
                case "human" -> HUMAN;
                case "script" -> SCRIPT;
                default -> null;
            };
        }

        public String word() {
            return this.name().toLowerCase(Locale.ROOT);
        }
    }

    private boolean answering;
    private int unanswered;

    /**
     * Whether a reply read back (the ask's own sequence number) answers it. A move must carry its turn and slot - one
     * short of them (the eyes' side between states) threw out of the walker (round L) - but the answer to a probe
     * carries none: motion_live answers it at once with its sequence number, tick and "probe". Read as a move, no probe
     * was ever heard, and in {@code auto} the model's hands never took over (trial 5, round N).
     */
    public static boolean answers(@Nullable JsonObject reply, boolean probe) {
        if (reply == null) {
            return false;
        }
        return probe || reply.has("dyaw") && reply.has("dpitch") && reply.has("slot");
    }

    /** An answer came. True when that is a change (the model's hands back): one event to log. */
    public boolean heard() {
        this.unanswered = 0;
        boolean was = this.answering;
        this.answering = true;
        return !was;
    }

    /** {@code ticks} more asked with no answer. True when the model has just gone silent: one event to log. */
    public boolean missed(int ticks) {
        this.unanswered = Math.min(SILENT_TICKS, this.unanswered + ticks);
        if (this.answering && this.unanswered >= SILENT_TICKS) {
            this.answering = false;
            return true;
        }
        return false;
    }

    /** Whether the model answers (it has answered, and not gone two seconds without since). */
    public boolean answering() {
        return this.answering;
    }

    /** Whether the model's hands are on in {@code mode}. */
    public boolean on(Mode mode) {
        return mode == Mode.HUMAN || mode == Mode.AUTO && this.answering;
    }

    /**
     * Whether an exchange waits (a few milliseconds) for the model's answer to this tick's intent: only while it
     * answers. A model not running would cost every tick the wait in full; silent, the answer is looked for without
     * waiting, and the first that comes (a tick late) brings the waits back.
     */
    public boolean waits() {
        return this.answering;
    }

    /** Back to "not heard yet" (the hands' mode changed). */
    public void reset() {
        this.answering = false;
        this.unanswered = 0;
    }
}

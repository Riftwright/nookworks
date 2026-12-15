package dev.nookworks.client.dev.vision;

import java.nio.MappedByteBuffer;

import org.jspecify.annotations.Nullable;

/**
 * NookAI's eyes, which the port does not have: 26.3's class of this name reads each frame and its depth back from the
 * GPU through 26.3's device API and hands them to a local process (tools/vision), a tool of the 26.3 line's for an agent
 * client alone and nothing a player meets. Here it is never on, and {@link VisionSignal} and the bot, which ask it, go on
 * as they do with the eyes switched off.
 */
public final class VisionStream {
    /** Where 26.3's stream file keeps its back channel, and the most it holds ({@link VisionSignal} reads it). */
    static final int BACK = 4096;
    static final int BACK_MAX = 65536 - BACK - 16;

    private VisionStream() {}

    /** The agent command {@code vision ...}: says that there is none. */
    public static String command(String[] a) {
        return "not in the 1.21.1 port (26.3's own tool)";
    }

    public static boolean isOn() {
        return false;
    }

    static @Nullable MappedByteBuffer mapped() {
        return null;
    }
}

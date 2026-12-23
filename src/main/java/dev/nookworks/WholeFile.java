package dev.nookworks;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * A file saved whole: written under another name beside its own, then put in its place in one step, so that a crash
 * between leaves the old one as it was. Windows refuses that step while another program has either file open, as a virus
 * scanner or the search index has a file just written, for an instant: it is tried again for a moment before it is
 * given up (12-22: it failed the world lock's test in one run of four; a photo or a world's choice of parts could go so).
 */
public final class WholeFile {
    /** How often the step is tried, a {@link #PAUSE} between two: under a quarter of a second in all, as the game waits for it. */
    public static final int TRIES = 10;
    private static final long PAUSE = 25;

    /** What is done between two tries: the pause. Public for tests, which let go of the file here. */
    public static Runnable between = WholeFile::pause;

    private WholeFile() {}

    /** Puts {@code written} in {@code file}'s place, over what is there; the old file is as it was if this throws. */
    public static void put(Path written, Path file) throws IOException {
        for (int left = TRIES - 1; ; left--) {
            try {
                Files.move(written, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                return;
            } catch (NoSuchFileException | AtomicMoveNotSupportedException e) {
                throw e; // no waiting mends these
            } catch (FileSystemException e) {
                if (left <= 0) {
                    throw e;
                }
                between.run();
            }
        }
    }

    private static void pause() {
        try {
            Thread.sleep(PAUSE);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt(); // the tries left go by at once
        }
    }
}

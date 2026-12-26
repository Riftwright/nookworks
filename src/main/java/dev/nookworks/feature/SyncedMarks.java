package dev.nookworks.feature;

import java.util.List;
import java.util.function.Supplier;

import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;

/** The marks of ours a chunk carries that its clients are sent: coatings, oiled hinges, joins set by hand, carpets under things. */
public final class SyncedMarks {
    private static final List<Supplier<? extends AttachmentType<?>>> OF_A_CHUNK =
            List.of(Fireproofing.COATED, Lubrication.LUBRICATED, JoinOverrides.SIDES, CarpetUnderlay.LAID);

    /** On the client: what was known of {@code chunk} goes, before the server says anew what it carries (nothing, if none). */
    public static void forget(IAttachmentHolder chunk) {
        for (Supplier<? extends AttachmentType<?>> type : OF_A_CHUNK) {
            if (chunk.hasData(type.get())) {
                chunk.removeData(type.get());
            }
        }
    }

    private SyncedMarks() {}
}

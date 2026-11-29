package dev.nookworks.feature;

import dev.nookworks.Nookworks;
import java.util.UUID;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Advancements the mod awards itself (their criterion is minecraft:impossible in tools/gen_advancements.py), where no
 * vanilla trigger tells the deed from a mere click: a thing hung on a span, a Poster put up, food poisoning, a hammer's
 * swing through more than one block, a Lode Pearl's landing, a belted machine turned and a powered machine's job done
 * (these two to the owner), a mob bottled. And the pack's quest advancements, {@code nookworks:quest/<name>} - no
 * display, no toast, nothing in the tab: what the quest book asks that only the mod can tell ({@link #quest}).
 */
public final class ModAdvancements {
    /** The criterion of every quest advancement (gen_advancements.py's QUEST). */
    public static final String QUEST_CRITERION = "done";

    private ModAdvancements() {
    }

    /**
     * Awards the advancement's criterion to the player, on the server. Nothing happens for a client, a fake player of
     * no account, or an advancement not loaded (a part of the mod switched off takes it out with its items).
     */
    public static void award(@Nullable Player player, String id, String criterion) {
        if (player instanceof ServerPlayer server) {
            AdvancementHolder holder = server.level().getServer().getAdvancements().get(Nookworks.id(id));
            if (holder != null) {
                server.getAdvancements().award(holder, criterion);
            }
        }
    }

    /**
     * Awards it to whoever placed a block of ours (its owner, as {@code DrawRights} records it): a machine's deed done with
     * no one at it. An owner away is given it at their next login ({@link OwnerCredits}). Nothing for an owner unknown (a
     * block placed before owners were kept, or by a command).
     */
    public static void awardOwner(ServerLevel level, @Nullable UUID owner, String id, String criterion) {
        OwnerCredits.advancement(level, owner, id, criterion);
    }

    /** Quest advancement {@code nookworks:quest/<name>} to the player who did it. */
    public static void quest(@Nullable Player player, String name) {
        award(player, "quest/" + name, QUEST_CRITERION);
    }

    /**
     * Quest advancement {@code nookworks:quest/<name>} to every player (not a spectator) within {@code range} blocks of
     * {@code pos}: a deed a contraption did, for whoever was there to see it.
     */
    public static void questNear(ServerLevel level, BlockPos pos, double range, String name) {
        Vec3 at = Vec3.atCenterOf(pos);
        for (ServerPlayer player : level.players()) {
            if (!player.isSpectator() && player.position().distanceToSqr(at) <= range * range) {
                quest(player, name);
            }
        }
    }
}

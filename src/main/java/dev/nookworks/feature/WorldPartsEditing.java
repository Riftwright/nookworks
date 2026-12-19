package dev.nookworks.feature;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import dev.nookworks.Nookworks;
import dev.nookworks.NookworksNetwork;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.util.Util;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * A world's choice of parts changed while it is open, from the mod's settings (the user, 2026-10-31: 「ゲーム中のNWの
 * コンフィグにも入れていいじゃない？」). The server writes the world's file ({@link WorldFeatures#FILE}), which is read as
 * the world opens, so the change takes effect the next time it does: switching a part's recipes and loot in and out
 * under a running world would leave it half one and half the other. Only the single player who owns the world, or an
 * operator, may change it; anyone may look. A locked world changes no more ({@link #lock}; the user, 2026-12-17).
 */
public final class WorldPartsEditing {
    /**
     * What a server shows a player of its world's parts: its file's choice; which parts its start-up config lets a world
     * have, and whether it lets worlds choose at all (the server's, not the player's own config: r19); whether this
     * player may change it; whether the world is locked, and whether this player may lock it.
     */
    public record View(Map<String, Boolean> parts, Map<String, Boolean> offered, boolean menu, boolean editable, boolean locked,
            boolean mayLock) {}

    /** On a client: shows the server's {@link View} (set by the client). */
    public static volatile Consumer<View> shown = view -> {};

    private WorldPartsEditing() {}

    /**
     * Whether {@code player} may change the world's parts: its single player owner, or an operator, the pack lets worlds
     * choose, and the world is not locked.
     */
    public static boolean mayChange(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        return WorldFeatures.menuShown() && !lockedFile(server) && (server.isSingleplayerOwner(player.nameAndId())
                || player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER));
    }

    /**
     * Whether {@code player} may lock the world: its single player owner (a server's world has no lock: its owner sets
     * it, as the difficulty lock is a single player's), where the pack lets worlds choose.
     */
    public static boolean mayLock(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        return WorldFeatures.menuShown() && !server.isDedicatedServer() && server.isSingleplayerOwner(player.nameAndId());
    }

    /**
     * Whether the world is locked, as its file says: whatever the pack's worldMenu says now (switching it off was a way
     * out of the lock), and never on a dedicated server, which has no lock (the user, 2026-12-17).
     */
    public static boolean lockedFile(MinecraftServer server) {
        if (server.isDedicatedServer()) {
            return false;
        }
        WorldFeatures.Choice chosen = WorldFeatures.read(world(server));
        return chosen != null && chosen.locked();
    }

    /**
     * What the world's file says now, every part named: what it was made with, or (no file) what is in force. With the
     * pack's worldMenu off the file is not read, so what is in force (r19 re-check).
     */
    public static Map<String, Boolean> inFile(MinecraftServer server) {
        // a locked world's file holds with worldMenu off as well, as it is read so (WorldFeatures.opening)
        WorldFeatures.Choice chosen = WorldFeatures.menuShown() || lockedFile(server) ? WorldFeatures.read(world(server)) : null;
        Map<String, Boolean> parts = new LinkedHashMap<>();
        // with no file, a part the start-up config switches off is on as far as the world goes: written as left out, it
        // stayed off when the pack switched it back on (r21 round three); worlds made on the Create World screen write it on
        Features.PARTS.keySet().forEach(part -> parts.put(part, chosen != null ? !chosen.leftOut(part)
                : !WorldFeatures.offered(part) || WorldFeatures.switchedOn(part)));
        return parts;
    }

    /** {@code player} asked to see the world's parts. */
    /** When each player last asked, so a client sending the ask over and over does not read the file each time. */
    private static final Map<UUID, Long> LAST_ASKED = new WeakHashMap<>();
    /**
     * At most one answer a quarter second: a person opens the parts list far less often (r21, 2026-11-06). On the wall
     * clock, as a paused singleplayer game's time stands still while its screens are open.
     */
    private static final long ASK_EVERY_MS = 250;

    public static void asked(ServerPlayer player) {
        long now = Util.getMillis();
        Long last = LAST_ASKED.get(player.getUUID());
        if (last != null && now - last >= 0 && now - last < ASK_EVERY_MS) {
            return;
        }
        LAST_ASKED.put(player.getUUID(), now);
        PacketDistributor.sendToPlayer(player, new NookworksNetwork.WorldPartsFile(view(player)));
    }

    /** What {@code player} is shown of the world's parts, by this server's config. */
    public static View view(ServerPlayer player) {
        Map<String, Boolean> offered = new LinkedHashMap<>();
        Features.PARTS.keySet().forEach(part -> offered.put(part, WorldFeatures.offered(part)));
        MinecraftServer server = player.level().getServer();
        return new View(inFile(server), offered, WorldFeatures.menuShown(), mayChange(player), lockedFile(server), mayLock(player));
    }

    /** {@code player} sent a new choice, {@code parts}: written for the next opening if they may, and said so. */
    public static void set(ServerPlayer player, Map<String, Boolean> parts) {
        if (lockedFile(player.level().getServer())) {
            player.sendSystemMessage(Component.translatable("nookworks.world_settings.locked"));
            return;
        }
        if (!mayChange(player)) {
            player.sendSystemMessage(Component.translatable("nookworks.world_features.not_allowed"));
            return;
        }
        Map<String, Boolean> known;
        try {
            known = save(world(player.level().getServer()), parts);
        } catch (IOException e) {
            Nookworks.LOGGER.error("Could not write the world's choice of Nookworks parts", e);
            player.sendSystemMessage(Component.translatable("nookworks.world_features.not_saved"));
            return;
        }
        Nookworks.LOGGER.info("{} changed this world's Nookworks parts, for its next opening: {}", player.getName().getString(), known);
        player.sendSystemMessage(Component.translatable("nookworks.world_features.saved"));
    }

    /**
     * {@code player} locked the world, from its screen of settings, with the parts switched there, {@code parts} (none
     * sent: as its file has them): from now on nothing there changes in it - its parts, nor its own settings, which the
     * client no longer lets be changed. The parts and the lock are written at once, so a choice that could not be written
     * is never locked in (CLI review 2026-12-17, 10); told back the world as it is now, which the screen then shows.
     */
    public static void lock(ServerPlayer player, Map<String, Boolean> parts) {
        MinecraftServer server = player.level().getServer();
        if (!mayLock(player) || !parts.isEmpty() && !mayChange(player)) {
            player.sendSystemMessage(Component.translatable("nookworks.world_features.not_allowed"));
            return;
        }
        if (!lockedFile(server)) {
            Map<String, Boolean> written = parts.isEmpty() ? inFile(server) : known(parts);
            try {
                WorldFeatures.write(world(server), written, true);
            } catch (IOException e) {
                Nookworks.LOGGER.error("Could not lock the world's Nookworks settings", e);
                player.sendSystemMessage(Component.translatable("nookworks.world_features.not_saved"));
                return;
            }
            WorldFeatures.lockedNow(world(server));
            if (!parts.isEmpty()) {
                Nookworks.LOGGER.info("{} changed this world's Nookworks parts, for its next opening: {}", player.getName().getString(), written);
                player.sendSystemMessage(Component.translatable("nookworks.world_features.saved"));
            }
            Nookworks.LOGGER.info("{} locked this world's Nookworks settings", player.getName().getString());
        }
        PacketDistributor.sendToPlayer(player, new NookworksNetwork.WorldPartsFile(view(player)));
    }

    /** Every part named, as {@code parts} has it (one not sent is on). */
    private static Map<String, Boolean> known(Map<String, Boolean> parts) {
        Map<String, Boolean> known = new LinkedHashMap<>();
        Features.PARTS.keySet().forEach(part -> known.put(part, parts.getOrDefault(part, true)));
        return known;
    }

    /** Writes {@code parts} into the world folder {@code world}'s file, every part named (one not sent is on); what was written. */
    public static Map<String, Boolean> save(Path world, Map<String, Boolean> parts) throws IOException {
        Map<String, Boolean> known = known(parts);
        WorldFeatures.Choice was = WorldFeatures.read(world);
        WorldFeatures.write(world, known, was != null && was.locked());
        return known;
    }

    private static Path world(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT);
    }
}

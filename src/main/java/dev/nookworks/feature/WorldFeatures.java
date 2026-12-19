package dev.nookworks.feature;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.jspecify.annotations.Nullable;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.nookworks.Nookworks;
import dev.nookworks.NookworksStartupConfig;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * Each world's own choice of the parts of the mod ({@link Features}): made on the Create World screen (a Nookworks
 * button on its More tab) and kept in the world's folder, in {@link #FILE}. A part is on in a world when the start-up
 * config leaves it on - the modpack's word, over every world - and the world did not leave it out. A world without the
 * file (made before there was a choice, or by a dedicated server, which has no such screen) follows the start-up config
 * alone, and so do all of them when the pack switches the choice off ({@code worldMenu}).
 * <p>
 * The choice has to be known before the world's data packs load: the recipe and advancement conditions are tested
 * then, and only then. It is read from the world's folder as the world's list of packs is made
 * ({@code ServerPacksSourceMixin}), which every way of opening a world - the client's, a dedicated server's, a
 * re-created world's - does just before it loads them; {@code /reload} loads them again with what was read. The Create
 * World screen loads its data packs before anything is chosen: a change made on the Nookworks screen loads them again,
 * as a change of data packs does, and is written into the new world's folder before the world opens
 * ({@code CreateWorldScreenMixin}). It is read once, as the world opens: the file is changed with the world closed.
 * <p>
 * A client playing on another's server goes by the server's word instead, sent on joining ({@link #heard}): its creative
 * tabs and JEI show what the server has, whatever the client's own settings say.
 * <p>
 * The same file says whether the world is locked ({@code "locked"}; the user, 2026-12-17): nothing on its screen of
 * settings - its parts, nor its own settings ({@link WorldSettingsFile}) - can be changed in it any more, as with the
 * difficulty lock. A world locks when it is made so, or from that screen in play; never the other way. It stays as it was
 * locked: a part that a later version adds is off in it ({@link #unnamed}; the user, 2026-12-19).
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public final class WorldFeatures {
    /** Where in a world's folder its choice is kept, beside NeoForge's per-world config files. */
    public static final String FILE = "serverconfig/nookworks-features.json";

    /** The key of the lock in a world's file. */
    static final String LOCKED = "locked";

    /**
     * What a world chose, part by part (false: left out), its folder - null while it is still on the Create World
     * screen - and whether it is locked. A part missing from the map was not left out ({@link #read} names every part).
     */
    public record Choice(@Nullable Path world, Map<String, Boolean> parts, boolean locked) {
        public Choice {
            parts = Collections.unmodifiableMap(new LinkedHashMap<>(parts));
        }

        public Choice(@Nullable Path world, Map<String, Boolean> parts) {
            this(world, parts, false);
        }

        boolean leftOut(String part) {
            return !this.parts.getOrDefault(part, true);
        }
    }

    /** The choice of the world whose data loads or is played here, or of the one being made; null for none. */
    private static volatile @Nullable Choice current;
    /** The folder of the world opened here last; null on the Create World screen, and before any. */
    private static volatile @Nullable Path folder;
    /** On a client playing on another's server: which parts that server has on. Null otherwise. */
    private static volatile @Nullable Map<String, Boolean> server;
    /** On a client playing on another's server: the items it keeps in whatever its parts take with them. Null otherwise. */
    private static volatile @Nullable List<String> serverKept;
    /**
     * Counted up at every change of which parts are on here (the world's choice, the server's word, the items it keeps):
     * what is worked out from them is kept till it moves ({@link Features#lost()}).
     */
    private static final AtomicInteger GENERATION = new AtomicInteger();

    private WorldFeatures() {}

    /** The folder of the world whose data packs load, or that is played here; null for one still being made. */
    public static @Nullable Path folder() {
        return folder;
    }

    /** Which change of the parts' state this is ({@link #GENERATION}). */
    public static int generation() {
        return GENERATION.get();
    }

    /** Which parts are on changed some other way (a test setting the start-up config): what was worked out from it goes. */
    public static void changed() {
        GENERATION.incrementAndGet();
    }

    /** Whether the pack lets each new world choose its parts: the Nookworks button on the Create World screen, and the files read. */
    public static boolean menuShown() {
        return NookworksStartupConfig.WORLD_MENU.getAsBoolean();
    }

    /** Whether a world may have part {@code part}: the start-up config leaves it on. One it switches off is off in every world. */
    public static boolean offered(String part) {
        var setting = NookworksStartupConfig.feature(part);
        return setting == null || setting.getAsBoolean();
    }

    /** Whether part {@code name} is switched on here, before what it needs ({@link Features#enabled(String)}). */
    static boolean switchedOn(String name) {
        Map<String, Boolean> said = server;
        if (said != null) {
            return said.getOrDefault(name, true);
        }
        if (!offered(name)) {
            return false;
        }
        Choice chosen = current;
        // a locked world's own choice holds with the pack's worldMenu off as well (see opening)
        return chosen == null || !menuShown() && !chosen.locked() || !chosen.leftOut(name);
    }

    /** Which parts are on here, by name: what a server tells its players. */
    public static Map<String, Boolean> effective() {
        Map<String, Boolean> on = new LinkedHashMap<>();
        Features.PARTS.keySet().forEach(part -> on.put(part, switchedOn(part)));
        return on;
    }

    /** The choice in force (for tests, which put it back as it was), or null for none. */
    public static @Nullable Choice current() {
        return current;
    }

    /** Puts {@code choice} in force: for tests, and for the Create World screen ({@link #choose}). */
    public static void restore(@Nullable Choice choice) {
        current = choice;
        changed();
    }

    /**
     * What the Create World screen starts from, part by part: the world it re-creates chose, or nothing was left out
     * yet. A part the start-up config switches off is shown off whatever this says.
     */
    public static Map<String, Boolean> choosing() {
        Choice chosen = current;
        Map<String, Boolean> parts = new LinkedHashMap<>();
        Features.PARTS.keySet().forEach(part -> parts.put(part, chosen == null || !chosen.leftOut(part)));
        return parts;
    }

    /** Whether the world the Create World screen re-creates was locked: the new one starts so too. */
    public static boolean choosingLocked() {
        Choice chosen = current;
        return chosen != null && chosen.locked();
    }

    /** The Create World screen is opening: its data packs load with nothing left out, whatever the last world chose. */
    public static void creatingWorld() {
        current = null;
        folder = null;
        WorldSettingsFile.creatingWorld();
        changed();
    }

    /** What the Nookworks screen chose, for the world still being made: its data packs are loaded again with it. */
    public static void choose(Map<String, Boolean> parts) {
        choose(parts, choosingLocked());
    }

    /** What the world's screen chose for the world still being made, its lock with it. */
    public static void choose(Map<String, Boolean> parts, boolean locked) {
        current = new Choice(null, parts, locked);
        changed();
    }

    /**
     * Whether the world played here is locked (its file says so, read as it opened, or locked since): a single player's
     * own, as the client shares the server's memory, or the server's.
     */
    public static boolean locked() {
        Choice chosen = current;
        return chosen != null && chosen.world() != null && chosen.locked();
    }

    /** The world {@code world} was locked in play: so it is from now on, as its file now says. */
    static void lockedNow(Path world) {
        Choice chosen = current;
        Path at = world.toAbsolutePath().normalize();
        if (chosen != null && at.equals(chosen.world())) {
            current = new Choice(at, chosen.parts(), true);
        } else if (chosen == null) {
            current = new Choice(at, Map.of(), true);
        }
        changed();
    }

    /** A world's data packs are about to load: what it chose, from its folder {@code world}, is in force from now on. */
    public static void opening(Path world) {
        folder = world;
        opening(world, !net.neoforged.fml.loading.FMLEnvironment.getDist().isClient());
    }

    /**
     * A world's data packs are about to load, on a dedicated server or not: what it chose, from its folder {@code world},
     * is in force from now on - where the pack lets worlds choose (worldMenu), and in a locked world whatever worldMenu
     * says now: switching it off in play was a way out of the lock (CLI review 2026-12-17, 1). A dedicated server has no
     * lock (the user, 2026-12-17: 「サーバーではロックなしでいいよ」): a locked world copied onto one opens unlocked, for its
     * operators to change, its file still saying it was locked.
     */
    public static void opening(Path world, boolean dedicated) {
        Choice file = read(world, true);
        boolean locked = file != null && file.locked();
        if (locked && dedicated) {
            file = new Choice(file.world(), file.parts(), false);
        }
        current = file != null && (menuShown() || file.locked()) ? file : null;
        WorldSettingsFile.opening(world, locked);
        changed();
    }

    /**
     * The world being made from the Create World screen has its folder, {@code world}: what was chosen is written into
     * it before the world opens (and reads it back). Nothing left out is written too, so each world made with the
     * choice on has its file to change later.
     */
    public static void made(Path world) {
        // the world's own settings, whether or not the pack lets it choose its parts
        boolean ownSettings = WorldSettingsFile.made(world);
        Choice chosen = current;
        boolean locked = chosen != null && chosen.locked();
        if (!menuShown() && !locked) {
            return; // a locked world re-created is locked too, with worldMenu off since as well: its recipes loaded without what it leaves out
        }
        if (locked && !ownSettings) {
            // what would be locked is the pack's file, every world's: the world is made unlocked (CLI review 2026-12-17, 11)
            Nookworks.LOGGER.warn("The new world is not locked: its own Nookworks settings could not be written");
            locked = false;
        }
        try {
            write(world, chosen != null ? chosen.parts() : Map.of(), locked);
        } catch (IOException e) {
            // the world opens all the same, as chosen; only a later opening would not know it
            Nookworks.LOGGER.error("Could not write the world's choice of Nookworks parts to {}", world.resolve(FILE), e);
        }
    }

    /** A world's choice from its folder, or null for none (no file, or one that cannot be read, which is logged). */
    public static @Nullable Choice read(Path world) {
        return read(world, false);
    }

    /**
     * Whether part {@code part} is on in a world whose file does not name it, {@code named} being those it does: the file is
     * from before that part came (every part there was is named). It is then off in a locked world, which stays as it was
     * locked (the user, 2026-12-19: 「新しい機能は入れない」), and on in any other; one split from an older part ({@code later},
     * {@link Features#LATER}) is as that one. A file that names no part at all was written by hand, and leaves none out.
     */
    public static boolean unnamed(String part, Map<String, Boolean> named, boolean locked, Map<String, String> later) {
        String from = later.getOrDefault(part, "");
        if (!from.isEmpty()) {
            Boolean was = named.get(from);
            return was != null ? was : unnamed(from, named, locked, later);
        }
        return !locked || named.isEmpty();
    }

    private static @Nullable Choice read(Path world, boolean opening) {
        Path file = world.resolve(FILE);
        String text;
        try {
            text = Files.readString(file, StandardCharsets.UTF_8);
        } catch (NoSuchFileException e) {
            return null;
        } catch (IOException e) {
            Nookworks.LOGGER.warn("Cannot read {}: the world follows the start-up config", file, e);
            return null;
        }
        try {
            JsonObject json = JsonParser.parseString(text).getAsJsonObject();
            Map<String, Boolean> parts = new LinkedHashMap<>();
            boolean locked = false;
            for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
                if (entry.getKey().startsWith("_")) {
                    continue; // the note for whoever opens the file
                }
                if (entry.getKey().equals(LOCKED)) {
                    locked = entry.getValue().isJsonPrimitive() && entry.getValue().getAsJsonPrimitive().isBoolean() && entry.getValue().getAsBoolean();
                    continue;
                }
                if (!Features.PARTS.containsKey(entry.getKey())) {
                    Nookworks.LOGGER.warn("{} names no part of the mod: {}", file, entry.getKey());
                } else if (entry.getValue().isJsonPrimitive() && entry.getValue().getAsJsonPrimitive().isBoolean()) {
                    parts.put(entry.getKey(), entry.getValue().getAsBoolean());
                } else {
                    Nookworks.LOGGER.warn("{}: {} is neither true nor false, and is left on", file, entry.getKey());
                    parts.put(entry.getKey(), true);
                }
            }
            Map<String, Boolean> every = new LinkedHashMap<>(parts);
            for (String part : Features.PARTS.keySet()) {
                if (!parts.containsKey(part)) {
                    every.put(part, unnamed(part, parts, locked, Features.LATER));
                }
            }
            if (opening && locked) {
                List<String> out = every.keySet().stream().filter(part -> !parts.containsKey(part) && !every.get(part)).toList();
                if (!out.isEmpty()) {
                    Nookworks.LOGGER.info("This world is locked and stays as it was: what Nookworks has added since is off in it: {}", out);
                }
            }
            return new Choice(world.toAbsolutePath().normalize(), every, locked);
        } catch (RuntimeException e) {
            Nookworks.LOGGER.warn("Cannot read {}: the world follows the start-up config", file, e);
            return null;
        }
    }

    /** Writes a world's choice into its folder, every part named (a part missing from {@code parts} was not left out). */
    public static void write(Path world, Map<String, Boolean> parts) throws IOException {
        write(world, parts, false);
    }

    /** Writes a world's choice and its lock into its folder, every part named. */
    public static void write(Path world, Map<String, Boolean> parts, boolean locked) throws IOException {
        JsonObject json = new JsonObject();
        json.addProperty("_comment", "The parts of Nookworks this world has (false: left out), chosen when it was made. "
                + "Read as the world opens: change it with the world closed, or the server stopped. A part switched off in "
                + "config/nookworks-startup.toml ([features]) is off in every world, whatever this says. \"locked\": the "
                + "world's settings were locked, as the difficulty can be: nothing on its screen of settings changes in play, "
                + "and a part this file does not name, which a later version added, is off.");
        if (locked) {
            json.addProperty(LOCKED, true);
        }
        Features.PARTS.keySet().forEach(part -> json.addProperty(part, parts.getOrDefault(part, true)));
        Path file = world.resolve(FILE);
        Files.createDirectories(file.getParent());
        Path written = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(written, new GsonBuilder().setPrettyPrinting().create().toJson(json) + "\n", StandardCharsets.UTF_8);
        Files.move(written, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    /**
     * On a client: the server's word on which parts it has, {@code parts}. A client hosting the world itself (single
     * player, or opened to LAN) already goes by the same choice and keeps to it.
     */
    public static void heard(Map<String, Boolean> parts, boolean ownServer) {
        server = ownServer ? null : Map.copyOf(parts);
        changed();
    }

    /** On a client: left the server; its word goes with it. */
    public static void leftServer() {
        server = null;
        serverKept = null;
        changed();
    }

    /**
     * The items had whatever the parts switched off take with them ({@link PartGraph}): the start-up config's
     * {@code [features] keepItems}, or on another's server, that server's.
     */
    public static List<String> kept() {
        List<String> said = serverKept;
        return said != null ? said : NookworksStartupConfig.keptItems();
    }

    /** On a client: the server's {@code [features] keepItems}, told before its parts ({@link #heard}). */
    public static void heardKept(List<String> items, boolean ownServer) {
        serverKept = ownServer ? null : List.copyOf(items);
        changed();
    }

    /**
     * A world closed: its choice goes with it. Only its own - not one already read for the next world, nor one being
     * made on the Create World screen.
     */
    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        closed(event.getServer());
    }

    /** {@code server}'s world has closed. Public for tests. */
    public static void closed(MinecraftServer server) {
        Choice chosen = current;
        if (chosen != null && sameWorld(chosen.world(), server)) {
            current = null;
            changed();
        }
    }

    private static boolean sameWorld(@Nullable Path world, MinecraftServer server) {
        return world != null && world.equals(server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize());
    }
}

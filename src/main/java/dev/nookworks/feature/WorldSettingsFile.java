package dev.nookworks.feature;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.toml.TomlFormat;

import dev.nookworks.Nookworks;
import dev.nookworks.NookworksConfig;
import net.neoforged.fml.loading.FMLConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Each world's own settings (the user, 2026-12-17: DECISIONS, "Each world its own settings, and a lock"). NeoForge reads
 * a synced config from the world's {@code serverconfig/} folder where it has a copy there, and from {@code config/} where it
 * has none (PORT: 26.3 reads {@code syncedconfig/}, which 1.21.1 does not know); so every single player's world gets its own copy of {@code nookworks-server.toml}, and a setting changed in one
 * world is that world's alone. A world made on the Create World screen gets it with what was chosen there ({@link #made});
 * one made before, the first time it opens on a client ({@link #opening}), as the settings stand then. A dedicated server's
 * world keeps the server's {@code config/} file: its owner sets it, as before.
 * <p>
 * On the Create World screen NeoForge has not loaded the world's settings (there is no world): the screen shows and
 * changes {@link #shown} and {@link #choose} instead, from the pack author's {@code config/nookworks-server.toml} - or the
 * world re-created, its own - and what was changed is written into the new world's copy. Where {@code config/} has none, it
 * is the one a pack ships in NeoForge's {@code defaultconfigs/} ({@link #start}); the first world made or opened writes
 * {@code config/}'s, as NeoForge did while every world read that one: the file a pack's author edits.
 */
public final class WorldSettingsFile {
    /** NeoForge's per-world folder for synced configs, and our file's name in it and in {@code config/}. */
    public static final String FOLDER = "serverconfig";
    public static final String FILE = "nookworks-server.toml";

    /** What the Create World screen changed, by the setting's path ("timber.enabled"), for the world being made. */
    private static final Map<String, Object> CHOSEN = new LinkedHashMap<>();
    /** What a new world starts from, by path, read when first asked; null till then. */
    private static @Nullable Map<String, Object> base;
    /** On a client: the world last opened - the one the Create World screen re-creates, if it does. */
    private static @Nullable Path lastOpened;

    private WorldSettingsFile() {}

    /** A world's own copy, in its folder {@code world}. */
    public static Path own(Path world) {
        return world.resolve(FOLDER).resolve(FILE);
    }

    // ---- the Create World screen

    /** The Create World screen opens for a new world: nothing chosen, and it starts from the pack's file. */
    public static synchronized void creatingWorld() {
        CHOSEN.clear();
        base = null;
        lastOpened = null;
    }

    /** What setting {@code value} is for the world being made: as changed on the screen, else as it would start. */
    public static synchronized Object shown(ModConfigSpec.ConfigValue<?> value) {
        Object chosen = CHOSEN.get(path(value));
        if (chosen != null) {
            return chosen;
        }
        if (base == null) {
            Path file = lastOpened != null && Files.isRegularFile(own(lastOpened)) ? own(lastOpened) : start(FMLPaths.CONFIGDIR.get(), defaults());
            base = values(read(file));
        }
        return base.getOrDefault(path(value), value.getDefault());
    }

    /** Setting {@code value} changed to {@code to} on the Create World screen. */
    public static synchronized void choose(ModConfigSpec.ConfigValue<?> value, Object to) {
        CHOSEN.put(path(value), to);
    }

    /** What the Create World screen changed (for tests, which put it back). */
    public static synchronized Map<String, Object> chosen() {
        return Map.copyOf(CHOSEN);
    }

    /** What the Create World screen changed is {@code chosen} again: its change undone, or a test putting it back. */
    public static synchronized void restoreChosen(Map<String, Object> chosen) {
        CHOSEN.clear();
        CHOSEN.putAll(chosen);
    }

    /**
     * The world being made from the Create World screen has its folder, {@code world}: its own copy is written before it
     * opens, from the pack's file (or the re-created world's) with what was changed on the screen. One there that cannot
     * be read leaves the defaults, as the screen showed them: what was seen there is what the world gets (the review
     * before 1.15.0). False if none was written: then the world goes on the pack's file, as worlds did before, and is
     * not made locked (CLI review 2026-12-17, 11).
     */
    public static boolean made(Path world) {
        Map<String, Object> changed;
        Path again;
        synchronized (WorldSettingsFile.class) {
            changed = new LinkedHashMap<>(CHOSEN);
            again = lastOpened != null && Files.isRegularFile(own(lastOpened)) ? own(lastOpened) : null;
        }
        return made(world, again, changed, FMLPaths.CONFIGDIR.get(), defaults());
    }

    /**
     * As above: {@code world}'s copy from {@code again} - the world re-created's - or, with null, from what worlds start
     * from in {@code configDir} and {@code defaultsDir}, with {@code changed}. Public for tests.
     */
    public static boolean made(Path world, @Nullable Path again, Map<String, Object> changed, Path configDir, Path defaultsDir) {
        Path from = again != null ? again : shared(configDir, defaultsDir);
        CommentedConfig base = parsed(from);
        if (base == null) {
            Nookworks.LOGGER.error("Cannot read {}: the new world's Nookworks settings start from their defaults, not from it. Mend that file, or delete it", from);
            base = TomlFormat.newConfig();
        }
        try {
            write(own(world), base, changed);
            return true;
        } catch (IOException | RuntimeException e) {
            // the world opens all the same, on the pack's file, as worlds did before they had their own
            Nookworks.LOGGER.error("Could not write the new world's own Nookworks settings to {}", own(world), e);
            return false;
        }
    }

    // ---- a world opening

    /**
     * A world's data packs are about to load, on a client: a single player's world (or one hosted for LAN), opening
     * before NeoForge reads its settings. One made before worlds had their own copy gets it now, so nothing changes in
     * play: the settings every world had till now. PORT: one whose owner put a copy there keeps it; 26.3 moves such a copy
     * from serverconfig/ to syncedconfig/ ({@link dev.nookworks.WorldConfigMove}), which here would take it away.
     * {@code locked}: its file says it was locked, and no switch that came since is on in it ({@link #keepLocked}), on a
     * dedicated server as well.
     */
    public static void opening(Path world, boolean locked) {
        if (!FMLEnvironment.dist.isClient()) {
            // a dedicated server's world, and the GameTest server's: the server's own file, as before - unless the world has
            // its own, as one played in single player brings with it: then that is the one to edit, and nothing else says so
            Path shared = FMLPaths.CONFIGDIR.get().resolve(FILE);
            if (Files.isRegularFile(own(world))) {
                Nookworks.LOGGER.warn("This world has its own Nookworks settings, and follows those: {}. {} is not read for it (delete the world's own to have it read)",
                        own(world).toAbsolutePath().normalize(), shared);
                if (locked) {
                    keepLocked(world);
                }
            }
            return;
        }
        synchronized (WorldSettingsFile.class) {
            lastOpened = world.toAbsolutePath().normalize();
            base = null;
            CHOSEN.clear();
        }
        ensureOwn(world, FMLPaths.CONFIGDIR.get(), defaults());
        if (locked) {
            keepLocked(world);
        }
    }

    /**
     * The locked world {@code world} stays as it was locked (the user, 2026-12-19): a switch of the features list
     * ({@link Features#SWITCHES}) its own copy does not have came with a later version, and is written there off before
     * NeoForge fills it in with its default - or as the switch it was split from ({@link Features#LATER}). A copy with none
     * of them was written by hand, and is left to NeoForge. True if it wrote any. Public for tests.
     */
    public static boolean keepLocked(Path world) {
        Path own = own(world);
        CommentedConfig file = Files.isRegularFile(own) ? parsed(own) : null;
        if (file == null) {
            return false;
        }
        Map<String, Boolean> named = new LinkedHashMap<>();
        Features.SWITCHES.forEach((id, s) -> {
            if (file.contains(s.setting())) {
                named.put(id, !Boolean.FALSE.equals(file.get(s.setting())));
            }
        });
        Map<String, Object> since = new LinkedHashMap<>();
        Features.SWITCHES.forEach((id, s) -> {
            if (!named.containsKey(id)) {
                since.put(s.setting(), WorldFeatures.unnamed(id, named, true, Features.LATER));
            }
        });
        if (named.isEmpty() || since.isEmpty()) {
            return false;
        }
        try {
            write(own, file, since);
            Nookworks.LOGGER.info("This world is locked and stays as it was: the settings Nookworks has added since are set so in it: {}", since);
            return true;
        } catch (IOException | RuntimeException e) {
            Nookworks.LOGGER.error("Could not write {}: what Nookworks has added since this world was locked is as by default in it", own, e);
            return false;
        }
    }

    /**
     * Gives the world folder {@code world} its own copy if it has none, from the file worlds start from in {@code configDir}
     * and {@code defaultsDir} ({@link #start}); true if it did. Public for tests.
     */
    public static boolean ensureOwn(Path world, Path configDir, Path defaultsDir) {
        Path own = own(world);
        if (Files.exists(own)) {
            return false; // its own already
        }
        try {
            Path shared = shared(configDir, defaultsDir);
            if (Files.isRegularFile(shared) && parsed(shared) != null) {
                Files.createDirectories(own.getParent());
                Files.copy(shared, own); // as NeoForge wrote it, comments and all
            } else {
                write(own, TomlFormat.newConfig(), Map.of()); // none to be read: the defaults
            }
            Nookworks.LOGGER.info("Nookworks: this world has its own settings now, as they stood: {}", own);
            return true;
        } catch (IOException | RuntimeException e) {
            Nookworks.LOGGER.error("Could not give this world its own Nookworks settings at {}; it keeps using {}", own, configDir.resolve(FILE), e);
            return false;
        }
    }

    // ---- the files

    /** Where a pack puts the settings files an install starts with, by NeoForge: {@code defaultconfigs/}, unless the pack named another. */
    private static Path defaults() {
        return FMLPaths.GAMEDIR.get().resolve(FMLConfig.defaultConfigPath());
    }

    /**
     * The file a world without settings of its own starts from: {@code configDir}'s, or where it has none, the one a pack
     * ships in {@code defaultsDir}, as NeoForge fills in a missing one; {@code configDir}'s, which is not there, with
     * neither. Public for tests.
     */
    public static Path start(Path configDir, Path defaultsDir) {
        Path shared = configDir.resolve(FILE);
        Path packs = defaultsDir.resolve(FILE);
        return Files.isRegularFile(shared) || !Files.isRegularFile(packs) ? shared : packs;
    }

    /** {@link #start}, {@code configDir}'s written first where it has none: the pack's, or every setting at its default. */
    private static Path shared(Path configDir, Path defaultsDir) {
        Path from = start(configDir, defaultsDir);
        Path shared = configDir.resolve(FILE);
        if (Files.isRegularFile(shared)) {
            return shared;
        }
        try {
            CommentedConfig packs = parsed(from);
            if (packs == null) {
                return from; // the pack's cannot be read: told by whoever reads it, and not spread
            }
            write(shared, packs, Map.of());
            return shared;
        } catch (IOException | RuntimeException e) {
            Nookworks.LOGGER.warn("Could not write {}", shared, e);
            return from;
        }
    }

    /** A TOML file as read, comments and all; an empty one for none, or null for one there that cannot be read (logged). */
    public static @Nullable CommentedConfig parsed(Path file) {
        if (!Files.isRegularFile(file)) {
            return TomlFormat.newConfig();
        }
        try {
            return TomlFormat.instance().createParser().parse(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            Nookworks.LOGGER.warn("Cannot read {}", file, e);
            return null;
        }
    }

    /** A TOML file as read, comments and all; an empty one for none, or one that cannot be read (logged). */
    static CommentedConfig read(Path file) {
        if (!Files.isRegularFile(file)) {
            return TomlFormat.newConfig();
        }
        try {
            return TomlFormat.instance().createParser().parse(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            Nookworks.LOGGER.warn("Cannot read {}: a new world's settings start from their defaults", file, e);
            return TomlFormat.newConfig();
        }
    }

    /**
     * Writes {@code file} whole: every setting of the world's config, {@code changed}'s value where it has one, else
     * {@code from}'s - the nearest good one, as NeoForge mends one out of range - else the default, each with its comment and each section with its own - as
     * NeoForge writes them, so it finds the file correct and leaves it as it is.
     */
    public static void write(Path file, CommentedConfig from, Map<String, Object> changed) throws IOException {
        CommentedConfig out = CommentedConfig.of(java.util.LinkedHashMap::new, TomlFormat.instance()); // in the settings' own order
        for (ModConfigSpec.ConfigValue<?> value : all()) {
            List<String> path = value.getPath();
            String key = String.join(".", path);
            Object v = good(value, changed.containsKey(key) ? changed.get(key) : typed(value, from.get(path)));
            if (v == null) {
                v = value.getDefault();
            }
            out.set(path, written(v));
            String comment = value.getSpec().getComment();
            if (comment != null) {
                out.setComment(path, comment);
            }
            for (int i = 1; i < path.size(); i++) {
                List<String> section = path.subList(0, i);
                String about = NookworksConfig.SPEC.getLevelComment(section);
                if (about != null && out.getComment(section) == null) {
                    out.setComment(section, about);
                }
            }
        }
        Files.createDirectories(file.getParent());
        Path written = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(written, TomlFormat.instance().createWriter().writeToString(out), StandardCharsets.UTF_8);
        Files.move(written, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    /** {@code v} if setting {@code value} takes it, else the nearest it does, or its default; null for null. */
    private static @Nullable Object good(ModConfigSpec.ConfigValue<?> value, @Nullable Object v) {
        if (v == null || value.getSpec().test(v)) {
            return v;
        }
        Object mended = value.getSpec().correct(v);
        return mended != null && value.getSpec().test(mended) ? mended : null;
    }

    /** The values of a file read, by path, in the types the settings hold; one missing or of another kind is left out. */
    static Map<String, Object> values(CommentedConfig file) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (ModConfigSpec.ConfigValue<?> value : all()) {
            Object v = good(value, typed(value, file.get(value.getPath())));
            if (v != null) {
                out.put(path(value), v);
            }
        }
        return out;
    }

    /** {@code raw}, as read from a file, in the type setting {@code value} holds, or null where it cannot be. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static @Nullable Object typed(ModConfigSpec.ConfigValue<?> value, @Nullable Object raw) {
        Object def = value.getDefault();
        if (raw == null) {
            return null;
        }
        if (def instanceof Enum<?> e) {
            String name = raw instanceof Enum<?> r ? r.name() : String.valueOf(raw);
            for (Object c : e.getDeclaringClass().getEnumConstants()) {
                if (((Enum) c).name().equalsIgnoreCase(name)) {
                    return c;
                }
            }
            return null;
        }
        if (def instanceof Integer && raw instanceof Number n) {
            return n.intValue();
        }
        if (def instanceof Long && raw instanceof Number n) {
            return n.longValue();
        }
        if (def instanceof Double && raw instanceof Number n) {
            return n.doubleValue();
        }
        if (def instanceof List<?> && raw instanceof List<?> list) {
            return new ArrayList<>(list);
        }
        return def.getClass().isInstance(raw) ? raw : null;
    }

    /** How a value is written: an enum by its name, as NeoForge writes one. */
    private static Object written(Object value) {
        return value instanceof Enum<?> e ? e.name() : value;
    }

    static String path(ModConfigSpec.ConfigValue<?> value) {
        return String.join(".", value.getPath());
    }

    /** Every setting of the world's config. */
    static List<ModConfigSpec.ConfigValue<?>> all() {
        List<ModConfigSpec.ConfigValue<?>> out = new ArrayList<>();
        collect(NookworksConfig.SPEC.getValues(), out);
        return out;
    }

    private static void collect(UnmodifiableConfig values, List<ModConfigSpec.ConfigValue<?>> out) {
        for (Object value : values.valueMap().values()) {
            if (value instanceof ModConfigSpec.ConfigValue<?> configValue) {
                out.add(configValue);
            } else if (value instanceof UnmodifiableConfig inner) {
                collect(inner, out);
            }
        }
    }
}

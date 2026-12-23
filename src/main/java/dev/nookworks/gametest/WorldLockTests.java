package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.toml.TomlFormat;
import com.google.gson.JsonParser;

import dev.nookworks.NookworksConfig;
import dev.nookworks.NookworksStartupConfig;
import dev.nookworks.WholeFile;
import dev.nookworks.feature.Features;
import dev.nookworks.feature.WorldFeatures;
import dev.nookworks.feature.WorldPartsEditing;
import dev.nookworks.feature.WorldSettingsFile;
import dev.nookworks.photo.Photo;
import dev.nookworks.photo.Photos;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.Util;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Each world its own settings, and a lock (the user, 2026-12-17: DECISIONS). A world's lock is kept in its file of parts
 * and read back; a locked world takes no change of its parts, and only its single player owner may lock it (no one on
 * a server, as here). Every world of a single player gets its own copy of the world's settings - from the Create World
 * screen with what was changed there, or on first opening from the settings every world had - that NeoForge finds
 * correct and so leaves as written. The screen itself is the client's, looked at in the game.
 */
final class WorldLockTests {
    private WorldLockTests() {}

    static void register() {
        NookworksGameTests.test("a_worlds_lock_is_kept_in_its_file", WorldLockTests::lockKept);
        NookworksGameTests.test("a_locked_world_takes_no_change_and_only_its_owner_locks", WorldLockTests::lockedRefuses);
        NookworksGameTests.test("each_world_gets_its_own_settings", WorldLockTests::ownSettings);
        NookworksGameTests.test("a_lock_holds_with_world_menu_off_and_not_on_a_dedicated_server", WorldLockTests::lockAndMenu);
        NookworksGameTests.test("a_locked_world_stays_without_what_a_later_version_adds", WorldLockTests::staysAsLocked);
        NookworksGameTests.test("a_part_or_switch_after_1_15_says_where_it_came_from", WorldLockTests::laterOnesSaySo);
        NookworksGameTests.test("a_save_refused_for_a_moment_is_made_again", WorldLockTests::refusedForAMoment);
    }

    /** The parts and switches of 1.15.0, the first version with locked worlds: every file of a locked world names these. Never added to. */
    private static final java.util.Set<String> OF_1_15 = java.util.Set.of("kitchen", "storage", "sorting", "warps", "elevator", "magnets", "hammers",
            "building_wand", "spawner_control", "mob_bottle", "laser", "liquid_experience", "printing", "carpet_underlay", "dark_matter", "lode_pearl",
            "daemon_door", "if_world", "barter_terminal", "trading_counter", "recycling", "generators", "electric_furnace", "planter", "water_pump",
            "motor", "electrolytic_cell", "stone_maker", "velarium", "machine_chassis", "sifter", "crusher", "retort", "stirring_tank", "distiller",
            "oil_press", "piping", "redstone", "dowsing_rod", "wrench", "fireproofing", "wool_shears", "furniture", "cloth", "lights", "ropes",
            "tableware", "garden", "trinkets", "dawnwood", "squint", "inventory_tweaks", "dispenser_liquids", "raw_foods", "village_map",
            "extra_recipes", "placed_items", "painting_frames",
            "timber", "vein_mining", "chest_sort", "recipe_choice", "raw_food_sickness", "unlit_campfires", "player_photos");

    /**
     * A locked world whose files are from before a part and a switch came (the user, 2026-12-19: 「新しい機能は入れない」): both
     * are off in it, in single player and on a dedicated server, what its files name is as it was, and the files keep them
     * so; in a world not locked both are on, as ever. The Lasers and vein mining stand for the new ones, not named in the files.
     */
    private static void staysAsLocked(GameTestHelper helper) {
        inTemp(helper, base -> {
            boolean menu = NookworksStartupConfig.WORLD_MENU.getAsBoolean();
            WorldFeatures.Choice was = WorldFeatures.current();
            try {
                menu(true);
                for (boolean locked : new boolean[] {true, false}) {
                    for (boolean dedicated : new boolean[] {false, true}) {
                        String which = (locked ? "locked" : "not locked") + (dedicated ? ", on a dedicated server" : ", in single player");
                        Path world = Files.createDirectories(base.resolve("world_" + locked + dedicated));
                        WorldFeatures.write(world, Map.of("kitchen", false), locked);
                        Path file = world.resolve(WorldFeatures.FILE);
                        var json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                        check(helper, json.remove("laser") != null, "the file named every part");
                        Files.writeString(file, json.toString(), StandardCharsets.UTF_8);
                        Path own = WorldSettingsFile.own(world);
                        WorldSettingsFile.write(own, TomlFormat.newConfig(), Map.of(String.join(".", NookworksConfig.TIMBER_MAX_BLOCKS.getPath()), 77,
                                String.join(".", NookworksConfig.CHEST_SORT_ALLOWED.getPath()), false));
                        CommentedConfig older = parse(own);
                        older.remove(NookworksConfig.VEIN_ENABLED.getPath());
                        Files.writeString(own, TomlFormat.instance().createWriter().writeToString(older), StandardCharsets.UTF_8);

                        WorldFeatures.opening(world, dedicated);
                        check(helper, Features.enabled("laser") != locked, "a part that came since, " + which + ": " + Features.enabled("laser"));
                        check(helper, !Features.enabled("kitchen") && Features.enabled("elevator"), "the parts its file names are as they were, " + which);
                        check(helper, WorldFeatures.choosing().get("laser") != locked, "and the screen shows it so, for a world re-created from it too, " + which);
                        CommentedConfig now = parse(own);
                        Object vein = now.get(NookworksConfig.VEIN_ENABLED.getPath());
                        check(helper, locked ? Boolean.FALSE.equals(vein) : vein == null, "a switch that came since, " + which + ": " + vein);
                        check(helper, Boolean.TRUE.equals(now.get(NookworksConfig.TIMBER_ENABLED.getPath()))
                                && Boolean.FALSE.equals(now.get(NookworksConfig.CHEST_SORT_ALLOWED.getPath()))
                                && ((Number) now.get(NookworksConfig.TIMBER_MAX_BLOCKS.getPath())).intValue() == 77, "its other settings are as they were, " + which);
                        check(helper, !locked || NookworksConfig.SPEC.isCorrect(now), "and NeoForge leaves the file so, " + which);
                        check(helper, !WorldSettingsFile.keepLocked(world) || !locked, "written once, " + which);
                    }
                }
                // files written by hand, which name nothing: nothing in them is from before anything
                Path hand = Files.createDirectories(base.resolve("by_hand").resolve("serverconfig")).getParent();
                Files.writeString(hand.resolve(WorldFeatures.FILE), "{\"locked\": true}", StandardCharsets.UTF_8);
                Files.writeString(Files.createDirectories(WorldSettingsFile.own(hand).getParent()).resolve(WorldSettingsFile.FILE), "# mine\n", StandardCharsets.UTF_8);
                WorldFeatures.opening(hand, false);
                check(helper, WorldFeatures.locked() && Features.enabled("laser") && Features.enabled("kitchen"), "a lock alone leaves nothing out");
                check(helper, parse(WorldSettingsFile.own(hand)).isEmpty(), "nor does an empty file of settings");

                // one split from an older one is as that one was, whether or not the world is locked
                Map<String, String> later = Map.of("ladles", "kitchen", "spoons", "ladles", "kites", "");
                for (boolean locked : new boolean[] {true, false}) {
                    for (boolean kitchen : new boolean[] {true, false}) {
                        Map<String, Boolean> named = Map.of("kitchen", kitchen, "laser", true);
                        check(helper, WorldFeatures.unnamed("ladles", named, locked, later) == kitchen
                                && WorldFeatures.unnamed("spoons", named, locked, later) == kitchen, "split from the kitchen, as the kitchen: " + named + locked);
                        check(helper, WorldFeatures.unnamed("kites", named, locked, later) != locked, "a new one, only where not locked");
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } finally {
                menu(menu);
                WorldFeatures.restore(was);
            }
        });
        helper.succeed();
    }

    /**
     * Every part and switch that came after 1.15.0 is in features.json's {@code _later}, as new or with the one it was split
     * from: left out of it, a part split from an older one would go from every locked world, whose files cannot name it.
     */
    private static void laterOnesSaySo(GameTestHelper helper) {
        java.util.Set<String> every = new java.util.TreeSet<>(Features.PARTS.keySet());
        every.addAll(Features.SWITCHES.keySet());
        check(helper, every.containsAll(OF_1_15), "a part or switch of 1.15.0 is gone or renamed, and the files of worlds name it: "
                + OF_1_15.stream().filter(one -> !every.contains(one)).sorted().toList());
        List<String> silent = every.stream().filter(one -> !OF_1_15.contains(one) && !Features.LATER.containsKey(one)).toList();
        check(helper, silent.isEmpty(), "name these in features.json's _later, each with the part or switch it was split from, or \"\" if new: " + silent);
        Features.LATER.forEach((one, from) -> {
            check(helper, every.contains(one) && !OF_1_15.contains(one), "_later names one that is not a later one: " + one);
            String at = from;
            for (int i = 0; !at.isEmpty() && !OF_1_15.contains(at); i++) {
                check(helper, i < Features.LATER.size() && Features.LATER.containsKey(at), "_later: " + one + " comes from nothing there is: " + from);
                at = Features.LATER.get(at);
            }
            check(helper, from.isEmpty() || Features.PARTS.containsKey(one) == Features.PARTS.containsKey(from), "_later: a part comes from a part, a switch from a switch: " + one);
        });
        helper.succeed();
    }

    /**
     * A world's parts, its settings and a photo's mark are saved though another program has the file open for a moment, as a
     * virus scanner does (Windows alone refuses to replace it then); held for good, the save says so and the old file is whole.
     */
    private static void refusedForAMoment(GameTestHelper helper) {
        boolean windows = Util.getPlatform() == Util.OS.WINDOWS;
        MinecraftServer server = helper.getLevel().getServer();
        inTemp(helper, base -> {
            Path world = base.resolve("world");
            Path parts = world.resolve(WorldFeatures.FILE);
            Path own = WorldSettingsFile.own(world);
            String timber = String.join(".", NookworksConfig.TIMBER_MAX_BLOCKS.getPath());
            try {
                WorldFeatures.write(world, Map.of(), false);
                WorldSettingsFile.write(own, TomlFormat.newConfig(), Map.of());
                int photo = Photos.add(server, new Photo(new byte[Photo.BYTES], "test", java.util.UUID.randomUUID(), 0, false));

                int waited = held(parts, 2, () -> WorldFeatures.write(world, Map.of("kitchen", false), true));
                WorldFeatures.Choice choice = WorldFeatures.read(world);
                check(helper, choice != null && choice.locked() && !choice.parts().get("kitchen"), "the parts and the lock are saved: " + choice);
                check(helper, waited == (windows ? 2 : 0), "once the file was let go: " + waited);
                waited = held(own, 2, () -> WorldSettingsFile.write(own, TomlFormat.newConfig(), Map.of(timber, 77)));
                check(helper, ((Number) parse(own).get(timber)).intValue() == 77 && waited == (windows ? 2 : 0), "the settings are saved: " + waited);
                waited = held(Photos.file(server, photo), 2, () -> Photos.printed(server, photo));
                Photo marked = Photo.CODEC.parse(NbtOps.INSTANCE, NbtIo.readCompressed(Photos.file(server, photo), NbtAccounter.unlimitedHeap())).getOrThrow();
                check(helper, marked.printed() && waited == (windows ? 2 : 0), "the photo's file has its mark: " + waited);

                if (windows) {
                    String was = Files.readString(parts, StandardCharsets.UTF_8);
                    boolean[] said = {false};
                    waited = held(parts, Integer.MAX_VALUE, () -> {
                        try {
                            WorldFeatures.write(world, Map.of(), false);
                        } catch (IOException e) {
                            said[0] = true;
                        }
                    });
                    check(helper, said[0] && waited == WholeFile.TRIES - 1, "held for good, it is given up and said: " + waited);
                    check(helper, Files.readString(parts, StandardCharsets.UTF_8).equals(was), "and the old file is whole");
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        helper.succeed();
    }

    /** A save. */
    private interface Save {
        void run() throws IOException;
    }

    /** Runs {@code save} with {@code file} open in another's hand until it has been refused {@code tries} times; how often it waited. */
    private static int held(Path file, int tries, Save save) throws IOException {
        int[] waited = {0};
        Runnable was = WholeFile.between;
        // java.io's streams open a file so that Windows lets nobody replace it meanwhile, as most programs do
        try (var hand = new java.io.FileInputStream(file.toFile())) {
            WholeFile.between = () -> {
                if (++waited[0] == tries) {
                    try {
                        hand.close();
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }
            };
            save.run();
        } finally {
            WholeFile.between = was;
        }
        return waited[0];
    }

    private static void lockKept(GameTestHelper helper) {
        inTemp(helper, base -> {
            Path world = base.resolve("world");
            try {
                WorldFeatures.write(world, Map.of("kitchen", false), true);
                var json = JsonParser.parseString(Files.readString(world.resolve(WorldFeatures.FILE), StandardCharsets.UTF_8)).getAsJsonObject();
                check(helper, json.has("locked") && json.get("locked").getAsBoolean(), "the lock is written: " + json);
                var read = WorldFeatures.read(world);
                check(helper, read != null && read.locked() && !read.parts().get("kitchen") && read.parts().get("laser")
                        && !read.parts().containsKey("locked"), "and read back, the parts with it, the lock no part: " + read);
                WorldPartsEditing.save(world, Map.of("laser", false));
                read = WorldFeatures.read(world);
                check(helper, read != null && read.locked() && !read.parts().get("laser"), "a world's parts written again keep its lock: " + read);
                WorldFeatures.write(world, Map.of("kitchen", false));
                read = WorldFeatures.read(world);
                check(helper, read != null && !read.locked() && !Files.readString(world.resolve(WorldFeatures.FILE), StandardCharsets.UTF_8).contains("\"locked\""),
                        "a world never locked says nothing of a lock");
                Files.writeString(world.resolve(WorldFeatures.FILE), "{\"locked\": \"yes\", \"laser\": false}", StandardCharsets.UTF_8);
                read = WorldFeatures.read(world);
                check(helper, read != null && !read.locked() && !read.parts().get("laser"), "only true locks: " + read);
                // the Create World screen: a world re-created from a locked one starts locked, and what is chosen goes into the new folder
                WorldFeatures.Choice was = WorldFeatures.current();
                try {
                    WorldFeatures.restore(new WorldFeatures.Choice(null, Map.of(), true));
                    check(helper, WorldFeatures.choosingLocked(), "re-created from a locked world, the new one starts locked");
                    WorldFeatures.choose(Map.of("elevator", false));
                    check(helper, WorldFeatures.current() != null && WorldFeatures.current().locked(), "a change of parts keeps the lock chosen");
                    WorldFeatures.choose(Map.of("elevator", false), false);
                    check(helper, !WorldFeatures.choosingLocked(), "and the padlock opened, it is not");
                } finally {
                    WorldFeatures.restore(was);
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        helper.succeed();
    }

    /**
     * This server's world locked: its parts take no change (the file as it was), whoever sends one; and no player here
     * may lock or unlock it - a server's world has no lock, its single player owner's alone. Put back as it was.
     */
    private static void lockedRefuses(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Path file = server.getWorldPath(LevelResource.ROOT).resolve(WorldFeatures.FILE);
        boolean menu = NookworksStartupConfig.WORLD_MENU.getAsBoolean();
        try {
            byte[] before = Files.exists(file) ? Files.readAllBytes(file) : null;
            try {
                menu(true);
                WorldFeatures.write(server.getWorldPath(LevelResource.ROOT), Map.of("laser", false), true);
                String locked = Files.readString(file, StandardCharsets.UTF_8);
                java.util.List<net.minecraft.network.chat.Component> said = new java.util.ArrayList<>();
                java.util.List<net.minecraft.network.chat.Component> chat = new java.util.ArrayList<>();
                ServerPlayer player = MockPlayers.hearing(helper, GameType.SURVIVAL, said, chat);
                check(helper, WorldPartsEditing.lockedFile(server) && !WorldPartsEditing.mayChange(player), "a locked world's parts may not be changed");
                WorldPartsEditing.set(player, Map.of("laser", true, "kitchen", false));
                check(helper, Files.readString(file, StandardCharsets.UTF_8).equals(locked), "a change sent is not written");
                check(helper, chat.stream().anyMatch(line -> line.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                        && t.getKey().equals("nookworks.world_settings.locked")), "and the player is told it is locked: " + chat + said);
                var view = WorldPartsEditing.view(player);
                check(helper, view.locked() && !view.mayLock() && !view.editable(), "the player is shown it locked, and may not lock: " + view);

                WorldFeatures.write(server.getWorldPath(LevelResource.ROOT), Map.of(), false);
                check(helper, !WorldPartsEditing.mayLock(player), "on a server no one may lock it (no single player owns it)");
                String open = Files.readString(file, StandardCharsets.UTF_8);
                WorldPartsEditing.lock(player, Map.of("kitchen", false));
                check(helper, !WorldPartsEditing.lockedFile(server) && Files.readString(file, StandardCharsets.UTF_8).equals(open),
                        "a lock sent by a player who may not, with parts, neither locks it nor writes them");

                // the pack's worldMenu switched off since: the world stays locked, its parts its own (CLI review 2026-12-17, 1)
                WorldFeatures.write(server.getWorldPath(LevelResource.ROOT), Map.of("laser", false), true);
                menu(false);
                check(helper, WorldPartsEditing.lockedFile(server) && !WorldPartsEditing.mayChange(player), "with worldMenu off a locked world stays locked");
                check(helper, !WorldPartsEditing.inFile(server).get("laser"), "and its parts are its file's");
                check(helper, WorldPartsEditing.view(player).locked(), "and it is shown locked");
                WorldFeatures.write(server.getWorldPath(LevelResource.ROOT), Map.of("laser", false), false);
                check(helper, !WorldPartsEditing.lockedFile(server) && WorldPartsEditing.inFile(server).get("laser"),
                        "an unlocked world with worldMenu off has the pack's parts, as before");
            } finally {
                menu(menu);
                if (before != null) {
                    Files.write(file, before);
                } else {
                    Files.deleteIfExists(file);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        helper.succeed();
    }

    /**
     * A world without its own copy gets the settings every world had (the shared file as it is; the defaults where no world
     * ever wrote one), once; one with a copy its owner had put in serverconfig/ keeps that one, where NeoForge 21.1 reads
     * it (PORT: 26.3 moves it to syncedconfig/). One made on the Create
     * World screen gets what was changed there over the shared file, every setting written and NeoForge's check passed,
     * so it keeps the file as it is; a value out of range in the shared file is the default in the new world's.
     */
    private static void ownSettings(GameTestHelper helper) {
        inTemp(helper, base -> {
            try {
                Path config = Files.createDirectories(base.resolve("config"));
                String timber = String.join(".", NookworksConfig.TIMBER_ENABLED.getPath());
                Files.writeString(config.resolve(WorldSettingsFile.FILE), toml(Map.of(
                        NookworksConfig.TIMBER_ENABLED, false,
                        NookworksConfig.HAMMER_ACTIVATION, "SNEAKING",
                        NookworksConfig.TIMBER_MAX_BLOCKS, 999_999_999)), StandardCharsets.UTF_8);
                Path world = Files.createDirectories(base.resolve("old_world"));
                Path none = base.resolve("no_defaultconfigs");
                check(helper, WorldSettingsFile.ensureOwn(world, config, none), "a world without its own settings gets them");
                check(helper, Files.readString(WorldSettingsFile.own(world), StandardCharsets.UTF_8)
                        .equals(Files.readString(config.resolve(WorldSettingsFile.FILE), StandardCharsets.UTF_8)), "the shared ones, as they are");
                Files.writeString(config.resolve(WorldSettingsFile.FILE), "", StandardCharsets.UTF_8);
                check(helper, !WorldSettingsFile.ensureOwn(world, config, none), "once: its own then stay its own");

                Path older = Files.createDirectories(base.resolve("older_world").resolve("serverconfig"));
                Files.writeString(older.resolve(WorldSettingsFile.FILE), "# its own from before\n", StandardCharsets.UTF_8);
                check(helper, !WorldSettingsFile.ensureOwn(older.getParent(), config, none)
                        && Files.readString(WorldSettingsFile.own(older.getParent()), StandardCharsets.UTF_8).startsWith("# its own from before"),
                        "a world that had its own keeps those");
                check(helper, Files.isRegularFile(older.resolve(WorldSettingsFile.FILE)) && !Files.exists(older.getParent().resolve("syncedconfig"))
                        && older.resolve(WorldSettingsFile.FILE).equals(WorldSettingsFile.own(older.getParent())),
                        "where NeoForge 21.1 reads them, not moved to 26.3's folder");

                Path fresh = Files.createDirectories(base.resolve("fresh_world"));
                check(helper, WorldSettingsFile.ensureOwn(fresh, base.resolve("no_config"), none), "with no shared file yet, the defaults");
                CommentedConfig defaults = parse(WorldSettingsFile.own(fresh));
                check(helper, NookworksConfig.SPEC.isCorrect(defaults), "written whole, as NeoForge writes it");
                check(helper, NookworksConfig.SPEC.isCorrect(parse(base.resolve("no_config").resolve(WorldSettingsFile.FILE))),
                        "and the shared file with them, for a pack's author to edit");

                // made on the Create World screen, from the shared file with what was changed there
                Files.writeString(config.resolve(WorldSettingsFile.FILE), toml(Map.of(NookworksConfig.TIMBER_MAX_BLOCKS, 999_999_999,
                        NookworksConfig.VEIN_ENABLED, false)), StandardCharsets.UTF_8);
                Path made = Files.createDirectories(base.resolve("made_world"));
                var file = (CommentedConfig) TomlFormat.instance().createParser().parse(Files.readString(config.resolve(WorldSettingsFile.FILE)));
                WorldSettingsFile.write(WorldSettingsFile.own(made), file, Map.of(timber, false, String.join(".", NookworksConfig.HAMMER_ACTIVATION.getPath()), NookworksConfig.Activation.ALWAYS));
                CommentedConfig written = parse(WorldSettingsFile.own(made));
                check(helper, NookworksConfig.SPEC.isCorrect(written), "NeoForge finds the new world's file correct, and leaves it as written");
                check(helper, Boolean.FALSE.equals(written.get(NookworksConfig.TIMBER_ENABLED.getPath())), "what was changed is in it");
                check(helper, "ALWAYS".equals(written.get(NookworksConfig.HAMMER_ACTIVATION.getPath())), "a choice by its name, as NeoForge writes one");
                check(helper, Boolean.FALSE.equals(written.get(NookworksConfig.VEIN_ENABLED.getPath())), "what was not changed is the shared file's");
                int most = ((Number) written.get(NookworksConfig.TIMBER_MAX_BLOCKS.getPath())).intValue();
                check(helper, most == ((Number) NookworksConfig.TIMBER_MAX_BLOCKS.getSpec().correct(999_999_999)).intValue()
                        && most != NookworksConfig.TIMBER_MAX_BLOCKS.getDefault(), "a value out of range there is the nearest here, as NeoForge mends it: " + most);

                // a pack that ships its settings in defaultconfigs/, on an install that has no config/ file yet
                Path packs = Files.createDirectories(base.resolve("defaultconfigs"));
                Files.writeString(packs.resolve(WorldSettingsFile.FILE), toml(Map.of(NookworksConfig.TIMBER_ENABLED, false)), StandardCharsets.UTF_8);
                for (boolean screen : new boolean[] {true, false}) {
                    Path clean = base.resolve("clean_" + screen);
                    check(helper, WorldSettingsFile.start(clean, packs).startsWith(packs), "worlds start from the pack's");
                    Path first = Files.createDirectories(base.resolve("first_" + screen));
                    check(helper, screen ? WorldSettingsFile.made(first, null, Map.of(), clean, packs) : WorldSettingsFile.ensureOwn(first, clean, packs), "written");
                    for (Path file2 : List.of(WorldSettingsFile.own(first), clean.resolve(WorldSettingsFile.FILE))) {
                        check(helper, Boolean.FALSE.equals(parse(file2).get(NookworksConfig.TIMBER_ENABLED.getPath())), "the pack's tree felling, off, in " + file2);
                    }
                    check(helper, WorldSettingsFile.start(clean, packs).startsWith(clean), "and from config/ from then on");
                }

                // the shared file damaged by hand: what the Create World screen showed and changed is what the world gets
                Path bad = Files.createDirectories(base.resolve("bad_config"));
                Files.writeString(bad.resolve(WorldSettingsFile.FILE), "[timber\nenabled = ", StandardCharsets.UTF_8);
                Path despite = Files.createDirectories(base.resolve("made_despite"));
                check(helper, WorldSettingsFile.made(despite, null, Map.of(timber, false), bad, packs), "its own settings are written all the same");
                CommentedConfig got = parse(WorldSettingsFile.own(despite));
                check(helper, NookworksConfig.SPEC.isCorrect(got) && Boolean.FALSE.equals(got.get(NookworksConfig.TIMBER_ENABLED.getPath())),
                        "the defaults, with what was changed on the screen");
                Path opened = Files.createDirectories(base.resolve("opened_despite"));
                check(helper, WorldSettingsFile.ensureOwn(opened, bad, packs) && NookworksConfig.SPEC.isCorrect(parse(WorldSettingsFile.own(opened))),
                        "a world from before gets the defaults too, not the damaged file");

                // what the Create World screen shows and keeps
                try {
                    WorldSettingsFile.creatingWorld();
                    WorldSettingsFile.choose(NookworksConfig.TIMBER_ENABLED, false);
                    check(helper, Boolean.FALSE.equals(WorldSettingsFile.shown(NookworksConfig.TIMBER_ENABLED)), "the screen shows what was changed");
                    check(helper, WorldSettingsFile.chosen().equals(Map.of(timber, false)), "and keeps it for the world being made");
                } finally {
                    WorldSettingsFile.creatingWorld(); // nothing chosen, as a server has it (the screen is the client's)
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        helper.succeed();
    }

    /**
     * A locked world opened with the pack's worldMenu switched off since keeps its lock and its own parts (switching it
     * off in play was a way out of the lock: the CLI review, 2026-12-17); on a dedicated server a world has no lock (the
     * user, 2026-12-17), its parts as worldMenu has them. A world never locked, with worldMenu off, has the pack's parts.
     */
    private static void lockAndMenu(GameTestHelper helper) {
        inTemp(helper, base -> {
            Path world = base.resolve("world");
            boolean menu = NookworksStartupConfig.WORLD_MENU.getAsBoolean();
            WorldFeatures.Choice was = WorldFeatures.current();
            try {
                WorldFeatures.write(world, Map.of("kitchen", false), true);
                menu(false);
                WorldFeatures.opening(world, false);
                check(helper, WorldFeatures.locked() && !Features.enabled("kitchen"), "worldMenu off since: still locked, its parts its own");
                WorldFeatures.opening(world, true);
                check(helper, !WorldFeatures.locked() && Features.enabled("kitchen"), "on a dedicated server with worldMenu off: no lock, the pack's parts");
                menu(true);
                WorldFeatures.opening(world, true);
                check(helper, !WorldFeatures.locked() && !Features.enabled("kitchen"), "on a dedicated server with worldMenu on: its parts, unlocked");
                WorldFeatures.opening(world, false);
                check(helper, WorldFeatures.locked() && !Features.enabled("kitchen"), "in single player with worldMenu on: locked, its parts");
                WorldFeatures.write(world, Map.of("kitchen", false), false);
                menu(false);
                WorldFeatures.opening(world, false);
                check(helper, !WorldFeatures.locked() && Features.enabled("kitchen"), "never locked, worldMenu off: the pack's parts, as before");

                // a locked world re-created with worldMenu off since: the new one is locked too, with the same parts - the
                // screen's recipes were loaded without them, and its first session had things with no recipe
                WorldFeatures.restore(new WorldFeatures.Choice(world, Map.of("kitchen", false), true));
                Path again = Files.createDirectories(base.resolve("again"));
                WorldFeatures.made(again);
                WorldFeatures.Choice made = WorldFeatures.read(again);
                check(helper, made != null && made.locked() && Boolean.FALSE.equals(made.parts().get("kitchen")), "re-created: locked, its parts the same: " + made);
                WorldFeatures.restore(new WorldFeatures.Choice(world, Map.of("kitchen", false), false));
                Path open = Files.createDirectories(base.resolve("open"));
                WorldFeatures.made(open);
                check(helper, WorldFeatures.read(open) == null, "one not locked has no choice of its own there, as before");

                // a settings file there that cannot be read is not taken for an empty one (CLI review 11)
                Path broken = base.resolve("broken.toml");
                Files.writeString(broken, "[timber\nenabled = ", StandardCharsets.UTF_8);
                check(helper, WorldSettingsFile.parsed(broken) == null, "a broken file reads as none");
                check(helper, WorldSettingsFile.parsed(base.resolve("missing.toml")) != null
                        && WorldSettingsFile.parsed(base.resolve("missing.toml")).isEmpty(), "a missing one as empty");
                // the Create World screen's change undone puts back what was changed there before (CLI review 9)
                Map<String, Object> chosen = WorldSettingsFile.chosen();
                try {
                    WorldSettingsFile.restoreChosen(Map.of("timber.enabled", false));
                    WorldSettingsFile.choose(NookworksConfig.VEIN_ENABLED, false);
                    WorldSettingsFile.restoreChosen(Map.of("timber.enabled", false));
                    check(helper, WorldSettingsFile.chosen().equals(Map.of("timber.enabled", false)), "put back: " + WorldSettingsFile.chosen());
                } finally {
                    WorldSettingsFile.restoreChosen(chosen);
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } finally {
                menu(menu);
                WorldFeatures.restore(was);
            }
        });
        helper.succeed();
    }

    /** The pack's worldMenu set to {@code on}, read as so at once (a start-up value keeps what it read till cleared). */
    private static void menu(boolean on) {
        NookworksStartupConfig.WORLD_MENU.set(on);
        NookworksStartupConfig.WORLD_MENU.clearCache();
        WorldFeatures.changed();
    }

    private static String toml(Map<ModConfigSpec.ConfigValue<?>, Object> values) {
        CommentedConfig out = TomlFormat.newConfig();
        values.forEach((value, v) -> out.set(value.getPath(), v));
        return TomlFormat.instance().createWriter().writeToString(out);
    }

    private static CommentedConfig parse(Path file) throws IOException {
        return TomlFormat.instance().createParser().parse(Files.readString(file, StandardCharsets.UTF_8));
    }

    private static void inTemp(GameTestHelper helper, Consumer<Path> body) {
        Path base;
        try {
            base = Files.createTempDirectory("nookworks-worldlock");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        try {
            body.accept(base);
        } finally {
            try (Stream<Path> files = Files.walk(base)) {
                files.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            } catch (IOException ignored) {
                // a temporary folder: the system clears it in time
            }
        }
    }
}

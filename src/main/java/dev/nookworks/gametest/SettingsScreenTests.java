package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.nookworks.NookworksConfig;
import dev.nookworks.NookworksStartupConfig;
import dev.nookworks.client.ChristmasChests;
import dev.nookworks.client.JukeboxMusic;
import dev.nookworks.client.NookworksClientConfig;
import dev.nookworks.client.OwnMarker;
import dev.nookworks.client.SettingsGroups;
import dev.nookworks.client.settings.SettingsModel.Entry;
import dev.nookworks.client.settings.SettingsModel.Group;
import dev.nookworks.client.settings.SettingsModel.Opt;
import dev.nookworks.client.settings.SettingsModel;
import dev.nookworks.compat.jei.CjkLines;
import dev.nookworks.feature.Features;
import dev.nookworks.feature.PartGraph;
import dev.nookworks.feature.PartsChange;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapDecorationType;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * The mod's own settings screen (2026-11-22) shows every setting of its three configs, each once, in a group of its
 * own - one added to a config and left out of {@link SettingsGroups} would be on NeoForge's list only - with its name and
 * explanation in the language file; and a number is chosen from steps inside its range that hold its default.
 */
final class SettingsScreenTests {
    private SettingsScreenTests() {}

    static void register() {
        NookworksGameTests.test("settings_screen_shows_every_setting_once", SettingsScreenTests::everySettingOnce);
        NookworksGameTests.test("settings_screen_numbers_step_within_their_range", SettingsScreenTests::stepsInRange);
        NookworksGameTests.test("settings_screen_pictures_belong_to_settings_and_exist", SettingsScreenTests::pictures);
        NookworksGameTests.test("a_headings_switch_shows_its_rows_even_where_none_may_be_switched", SettingsScreenTests::headings);
        NookworksGameTests.test("a_feature_is_found_by_the_names_of_its_things", SettingsScreenTests::foundByThings);
        NookworksGameTests.test("the_feature_that_took_another_is_named", SettingsScreenTests::takenBy);
        NookworksGameTests.test("a_setting_of_how_a_feature_works_knows_its_feature", SettingsScreenTests::featuresOfSettings);
        NookworksGameTests.test("a_name_on_two_lines_goes_on_where_a_word_begins", SettingsScreenTests::nameBreaks);
        NookworksGameTests.test("a_chest_keeps_its_usual_look_at_christmas_when_told", SettingsScreenTests::christmasChests);
        NookworksGameTests.test("the_games_music_gives_way_to_a_disc_by_how_loud_it_is", SettingsScreenTests::jukeboxMusic);
        NookworksGameTests.test("ones_own_marker_is_told_from_the_others_on_a_map", SettingsScreenTests::ownMarker);
        NookworksGameTests.test("ones_own_dot_is_told_from_the_others_off_a_map", SettingsScreenTests::ownDot);
        NookworksGameTests.test("a_map_keeps_ones_dot_however_far_off", SettingsScreenTests::farDots);
    }

    /** The map light's marker ({@link OwnMarker}), against markers as the game itself places them: every zoom, on both sides of the world's middle, every way. */
    private static void ownMarker(GameTestHelper helper) {
        RandomSource random = RandomSource.create(20261230L);
        for (int scale = 0; scale <= MapItemSavedData.MAX_SCALE; scale++) {
            int pixel = 1 << scale;
            for (int i = 0; i < 400; i++) {
                double x = (random.nextDouble() - 0.5) * 20000.0;
                double z = (random.nextDouble() - 0.5) * 20000.0;
                float yaw = (random.nextFloat() - 0.5F) * 2000.0F; // a player's own goes past a whole turn, the server's does not
                MapItemSavedData map = MapItemSavedData.createFresh(x, z, (byte) scale, true, false, Level.OVERWORLD);
                String at = "zoom " + scale + " at " + x + ", " + z + " facing " + yaw;
                OwnMarker own = new OwnMarker();
                own.add(x, z, yaw);
                map.addDecoration(MapDecorationTypes.PLAYER, null, "me", x, z, Mth.wrapDegrees(yaw), null);
                MapDecoration mine = map.getDecorations().iterator().next();
                check(helper, own.on(map.getDecorations(), scale) == mine, "one's own is known, " + at);
                if (!mine.type().is(MapDecorationTypes.PLAYER)) { // the outermost pixel: a dot (ownDot)
                    continue;
                }
                // a friend beside one, facing away; one at the same spot; one on the far side of the map facing alike
                map.addDecoration(MapDecorationTypes.PLAYER, null, "beside", x + pixel, z, Mth.wrapDegrees(yaw + 180.0F), null);
                map.addDecoration(MapDecorationTypes.PLAYER, null, "there", x, z, Mth.wrapDegrees(yaw + 90.0F), null);
                double across = mine.x() < 0 ? 20.0 * pixel : -20.0 * pixel;
                map.addDecoration(MapDecorationTypes.PLAYER, null, "alike", x + across, z, Mth.wrapDegrees(yaw), null);
                map.addDecoration(MapDecorationTypes.RED_BANNER, null, "banner", x, z, Mth.wrapDegrees(yaw), null);
                check(helper, own.on(map.getDecorations(), scale) == mine, "one's own is known among others, " + at);
                map.removeDecoration("me");
                check(helper, own.on(map.getDecorations(), scale) == null, "nobody else's is taken for it, " + at);
            }
        }
        // the marker comes late: one has run on and turned since, and another now stands where it lies, facing as one does now
        OwnMarker own = new OwnMarker();
        MapItemSavedData map = MapItemSavedData.createFresh(0.0, 0.0, (byte) 0, true, false, Level.OVERWORLD);
        check(helper, own.on(map.getDecorations(), 0) == null, "nothing on an empty map");
        for (int tick = 0; tick < 20; tick++) {
            own.add(tick, 0.0, tick * 9.0F);
        }
        map.addDecoration(MapDecorationTypes.PLAYER, null, "other", 10.0, 0.0, 171.0, null);
        check(helper, own.on(map.getDecorations(), 0) == null, "another where one was, facing as one does only now");
        map.addDecoration(MapDecorationTypes.PLAYER, null, "me", 10.0, 0.0, 90.0, null);
        MapDecoration late = own.on(map.getDecorations(), 0);
        check(helper, late != null && late.rot() == 4, "one's own of half a second ago is known: " + late);
        for (int tick = 0; tick < 40; tick++) {
            own.add(19.0, 0.0, 171.0F);
        }
        check(helper, own.on(map.getDecorations(), 0) == null, "one left behind is not taken for it for long");
        own.add(19.0, 0.0, 171.0F);
        map.addDecoration(MapDecorationTypes.PLAYER, null, "me", 19.0, 0.0, 171.0, null);
        check(helper, own.on(map.getDecorations(), 0) != null, "and is again once it keeps up");
        own.forget();
        check(helper, own.on(map.getDecorations(), 0) == null, "forgotten");
        helper.succeed();
    }

    /** The same off the map, where one is a dot at its edge: every zoom, all round it, near and far, every way. */
    private static void ownDot(GameTestHelper helper) {
        RandomSource random = RandomSource.create(20261231L);
        for (int scale = 0; scale <= MapItemSavedData.MAX_SCALE; scale++) {
            int size = 128 << scale;
            for (int i = 0; i < 400; i++) {
                boolean far = random.nextBoolean(); // the small dot, and an explorer's map
                double middleX = (random.nextInt(20) - 10) * size + size / 2 - 64;
                double middleZ = (random.nextInt(20) - 10) * size + size / 2 - 64;
                MapItemSavedData map = MapItemSavedData.createFresh(middleX, middleZ, (byte) scale, true, far, Level.OVERWORLD);
                double reach = far ? 4000.0 : 2.4 * size;
                double x;
                double z;
                do {
                    x = middleX + (random.nextDouble() - 0.5) * 2.0 * reach;
                    z = middleZ + (random.nextDouble() - 0.5) * 2.0 * reach;
                } while (Math.abs(x - middleX) < size / 2 && Math.abs(z - middleZ) < size / 2);
                float yaw = (random.nextFloat() - 0.5F) * 2000.0F;
                String at = "zoom " + scale + " at " + x + ", " + z + " off the map about " + middleX + ", " + middleZ + " facing " + yaw;
                OwnMarker own = new OwnMarker();
                own.add(x, z, yaw);
                map.addDecoration(MapDecorationTypes.PLAYER, null, "me", x, z, Mth.wrapDegrees(yaw), null);
                MapDecoration mine = map.getDecorations().iterator().next();
                check(helper, !mine.type().is(MapDecorationTypes.PLAYER) && own.on(map.getDecorations(), scale) == mine, "one's own dot is known, " + at);
                // friends beside one, facing otherwise
                map.addDecoration(MapDecorationTypes.PLAYER, null, "away", x, z, Mth.wrapDegrees(yaw + 180.0F), null);
                map.addDecoration(MapDecorationTypes.PLAYER, null, "aside", x, z, Mth.wrapDegrees(yaw + 90.0F), null);
                map.addDecoration(MapDecorationTypes.RED_BANNER, null, "banner", middleX, middleZ, Mth.wrapDegrees(yaw), null);
                check(helper, own.on(map.getDecorations(), scale) == mine, "one's own dot is known among others, " + at);
                map.removeDecoration("me");
                check(helper, own.on(map.getDecorations(), scale) == null, "nobody else's dot is taken for it, " + at);
            }
        }
        // of a dot at the side and one at the corner that both fit, the one that tells more
        MapItemSavedData map = MapItemSavedData.createFresh(0.0, 0.0, (byte) 0, true, false, Level.OVERWORLD);
        OwnMarker own = new OwnMarker();
        own.add(100.0, 20.0, 90.0F);
        map.addDecoration(MapDecorationTypes.PLAYER, null, "corner", -100.0, -100.0, 90.0, null);
        map.addDecoration(MapDecorationTypes.PLAYER, null, "me", 100.0, 20.0, 90.0, null);
        MapDecoration side = own.on(map.getDecorations(), 0);
        check(helper, side != null && side.x() == 127 && side.y() == 40, "the dot at one's own height: " + side);
        map.removeDecoration("me");
        // one left at a corner (another dimension's map): not lit again and again as one looks round, once one has turned from it
        MapDecoration left = own.on(map.getDecorations(), 0);
        check(helper, left != null, "nothing tells it from one's own yet");
        for (int tick = 0; tick < 40; tick++) {
            own.add(100.0, 20.0, 0.0F);
            own.on(map.getDecorations(), 0);
        }
        own.add(100.0, 20.0, 90.0F);
        check(helper, own.on(map.getDecorations(), 0) == null, "a dot that did not turn with one is not one's own");
        map.addDecoration(MapDecorationTypes.PLAYER, null, "corner", -100.0, -100.0, 90.0, null);
        check(helper, own.on(map.getDecorations(), 0) != null, "a new one may be");
        own.leave(map.getDecorations());
        own.add(100.0, 20.0, 90.0F);
        check(helper, own.on(map.getDecorations(), 0) == null, "one left behind in another world is not, from the first");
        map.addDecoration(MapDecorationTypes.PLAYER, null, "corner", -100.0, -100.0, 90.0, null);
        check(helper, own.on(map.getDecorations(), 0) != null, "back there, it is once it is new");
        // one left on the map itself, where one stands in the other world too (through the If Mirror)
        map.removeDecoration("corner");
        map.addDecoration(MapDecorationTypes.PLAYER, null, "me", 20.0, 20.0, 90.0, null);
        own.leave(map.getDecorations());
        own.add(20.0, 20.0, 90.0F);
        check(helper, own.on(map.getDecorations(), 0) == null, "one left on the map is not one's own in the other world");
        map.removeDecoration("me");
        map.addDecoration(MapDecorationTypes.PLAYER, null, "me", 20.0, 20.0, 90.0, null);
        check(helper, own.on(map.getDecorations(), 0) != null, "back on it, it is once it is new");
        own.forget();
        check(helper, own.on(map.getDecorations(), 0) == null, "forgotten");
        // set down far off at a stroke, standing still: the dot there is drawn before the next tick, and is one's own then and after
        for (int tick = 0; tick < 40; tick++) {
            own.add(20.0, 20.0, 0.0F);
        }
        map.removeDecoration("me");
        map.addDecoration(MapDecorationTypes.PLAYER, null, "me", 4000.0, 20.0, 90.0, null);
        own.here(4000.0, 20.0, 90.0F);
        check(helper, own.on(map.getDecorations(), 0) != null, "the dot where one was set down, between two ticks");
        own.add(4000.0, 20.0, 90.0F);
        check(helper, own.on(map.getDecorations(), 0) != null, "and after the tick");
        helper.succeed();
    }

    /** An ordinary map far off ({@code farMapDots}): the dot of an explorer's map, and none with the setting off, as in vanilla; nearer by and for all else as ever. */
    private static void farDots(GameTestHelper helper) {
        boolean before = NookworksConfig.FAR_MAP_DOTS.get();
        try {
            for (boolean on : new boolean[] {true, false}) {
                NookworksConfig.FAR_MAP_DOTS.set(on);
                for (int scale = 0; scale <= MapItemSavedData.MAX_SCALE; scale++) {
                    int pixel = 1 << scale;
                    String at = "zoom " + scale + ", switched " + (on ? "on" : "off");
                    MapItemSavedData map = MapItemSavedData.createFresh(0.0, 0.0, (byte) scale, true, false, Level.OVERWORLD);
                    double x = map.centerX;
                    double z = map.centerZ;
                    check(helper, marked(map, x, z).is(MapDecorationTypes.PLAYER), "on the map, " + at);
                    check(helper, marked(map, x + 319.0 * pixel, z).is(MapDecorationTypes.PLAYER_OFF_MAP), "off it, " + at);
                    var far = marked(map, x + 321.0 * pixel, z);
                    check(helper, on ? far != null && far.is(MapDecorationTypes.PLAYER_OFF_LIMITS) : far == null, "far off it, " + at + ": " + far);
                    far = marked(map, x, z - 1_000_000.0);
                    check(helper, on ? far != null && far.is(MapDecorationTypes.PLAYER_OFF_LIMITS) : far == null, "very far off it, " + at + ": " + far);
                    check(helper, marked(map, x, z).is(MapDecorationTypes.PLAYER), "back on it, " + at);
                    map.removeDecoration("me");
                    map.addDecoration(MapDecorationTypes.RED_BANNER, null, "banner", x + 1000.0 * pixel, z, 0.0, null);
                    check(helper, !map.getDecorations().iterator().hasNext(), "a banner off the map is not marked, " + at);
                    MapItemSavedData explorers = MapItemSavedData.createFresh(0.0, 0.0, (byte) scale, true, true, Level.OVERWORLD);
                    check(helper, marked(explorers, x + 321.0 * pixel, z).is(MapDecorationTypes.PLAYER_OFF_LIMITS), "an explorer's map as ever, " + at);
                }
            }
        } finally {
            NookworksConfig.FAR_MAP_DOTS.set(before);
        }
        helper.succeed();
    }

    /** What a player there is marked by on {@code map}; null where they are not. */
    private static Holder<MapDecorationType> marked(MapItemSavedData map, double x, double z) {
        map.addDecoration(MapDecorationTypes.PLAYER, null, "me", x, z, 0.0, null);
        var markers = map.getDecorations().iterator();
        return markers.hasNext() ? markers.next().type() : null;
    }

    /**
     * The switch over a group of rows (the features list's top and its groups): by the rows that may be switched; where
     * none may (a locked world, one only looked at), by every row. It showed "on" over a locked world with everything
     * off (CLI review 2026-12-17, 2).
     */
    private static void headings(GameTestHelper helper) {
        List<String> ids = List.of("a", "b", "c");
        java.util.function.Predicate<String> none = id -> false;
        check(helper, SettingsGroups.heading(ids, none, id -> false).equals(new SettingsGroups.Heading(false, false)),
                "locked, every row off: off");
        check(helper, SettingsGroups.heading(ids, none, id -> id.equals("a")).equals(new SettingsGroups.Heading(false, true)),
                "locked, one row on: partly");
        check(helper, SettingsGroups.heading(ids, none, id -> true).equals(new SettingsGroups.Heading(true, false)), "locked, every row on: on");
        check(helper, SettingsGroups.heading(ids, id -> !id.equals("c"), id -> !id.equals("c")).equals(new SettingsGroups.Heading(true, false)),
                "every row that may be switched is on: on, a row that may not left as it is");
        check(helper, SettingsGroups.heading(ids, id -> true, id -> id.equals("b")).equals(new SettingsGroups.Heading(false, true)),
                "some on: partly");
        helper.succeed();
    }

    /** Every picture is for a setting on the screen, and every shot named is in the mod (a name mistyped shows none). */
    private static void pictures(GameTestHelper helper) {
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (SettingsModel.Group group : allGroups()) {
            for (SettingsModel.Opt opt : group.opts()) {
                keys.add(opt.key());
            }
        }
        switched().forEach(opt -> keys.add(opt.key())); // drawn in the note of its row in the features list
        SettingsGroups.PICTURES.forEach((key, name) -> {
            check(helper, keys.contains(key), key + " has a picture but is no setting on the screen");
            if (!name.startsWith("@")) {
                check(helper, SettingsScreenTests.class.getResource("/assets/nookworks/textures/gui/settings/" + name + ".png") != null,
                        key + ": no picture " + name + ".png");
            } else {
                check(helper, java.util.Set.of("@chest_sort", "@world_menu").contains(name), key + ": nothing draws " + name);
            }
        });
        helper.succeed();
    }

    /** Both screens' groups: the mod's (the player's own and the start-up settings) and a world's (its own). */
    private static List<SettingsModel.Group> allGroups() {
        List<SettingsModel.Group> all = new ArrayList<>(SettingsGroups.modGroups());
        all.addAll(SettingsGroups.worldGroups());
        return all;
    }

    /** The world settings that are rows of a world's features list (its switches, and the parts' own), not of its settings. */
    private static List<SettingsModel.Opt> switched() {
        List<SettingsModel.Opt> opts = new ArrayList<>();
        dev.nookworks.feature.Features.SWITCHES.values().forEach(s -> opts.add(new SettingsModel.Opt(NookworksConfig.bool(s.setting()),
                NookworksConfig.SPEC, SettingsModel.Scope.WORLD, null, SettingsModel.Unit.PLAIN)));
        dev.nookworks.feature.Features.PART_SETTINGS.values().forEach(path -> opts.add(new SettingsModel.Opt(NookworksConfig.bool(path),
                NookworksConfig.SPEC, SettingsModel.Scope.WORLD, null, SettingsModel.Unit.PLAIN)));
        return opts;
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

    private static void everySettingOnce(GameTestHelper helper) {
        // a world's own settings on its screen alone, the rest on the mod's (the user, 2026-12-17)
        for (SettingsModel.Group group : SettingsGroups.modGroups()) {
            for (SettingsModel.Opt opt : group.opts()) {
                check(helper, opt.scope() != SettingsModel.Scope.WORLD, opt.key() + ", a world's own, is on the mod's screen");
            }
        }
        for (SettingsModel.Group group : SettingsGroups.worldGroups()) {
            check(helper, !group.opts().isEmpty(), "the world's group " + group.id() + " has settings");
            for (SettingsModel.Opt opt : group.opts()) {
                check(helper, opt.scope() == SettingsModel.Scope.WORLD, opt.key() + " is on a world's screen but is no world's setting");
            }
        }
        check(helper, Language.getInstance().has("nookworks.settings.group.features"), "the world's features have a group name");
        Map<ModConfigSpec.ConfigValue<?>, Integer> shown = new IdentityHashMap<>();
        for (SettingsModel.Group group : allGroups()) {
            check(helper, Language.getInstance().has("nookworks.settings.group." + group.id()), "group " + group.id() + " has a name");
            for (SettingsModel.Opt opt : group.opts()) {
                shown.merge(opt.value(), 1, Integer::sum);
                check(helper, Language.getInstance().has(opt.key()), opt.key() + " has a name");
            }
        }
        // the on/offs are rows of the world's features list (the user, 2026-12-17), each its own row there
        switched().forEach(opt -> shown.merge(opt.value(), 1, Integer::sum));
        List<ModConfigSpec.ConfigValue<?>> all = new ArrayList<>();
        collect(NookworksConfig.SPEC.getValues(), all);
        collect(NookworksClientConfig.SPEC.getValues(), all);
        collect(NookworksStartupConfig.SPEC.getValues(), all);
        check(helper, all.size() > 50, "the configs' settings read: " + all.size());
        SettingsGroups.MORE.forEach(part -> check(helper, dev.nookworks.feature.Features.PARTS.containsKey(part), part + " is a part"));
        String squint = SettingsGroups.partNote("squint").getString(); // the key as the player has it: it said C to one who had moved it
        check(helper, squint.contains("key.nookworks.squint"), "Squint's line names its key from the controls: " + squint);
        for (ModConfigSpec.ConfigValue<?> value : all) {
            String path = String.join(".", value.getPath());
            if (path.equals("features.keepItems")) {
                continue; // a list of item ids for a pack's own file, not a switch: left to NeoForge's list
            }
            check(helper, shown.getOrDefault(value, 0) == 1, path + " is shown once, shown " + shown.getOrDefault(value, 0));
        }
        helper.succeed();
    }

    private static void stepsInRange(GameTestHelper helper) {
        for (SettingsModel.Group group : allGroups()) {
            for (SettingsModel.Opt opt : group.opts()) {
                if (opt.value().getSpec().getRange() == null || !(opt.value().getDefault() instanceof Number def)) {
                    continue;
                }
                List<Double> steps = SettingsModel.steps(opt);
                ModConfigSpec.Range<?> range = opt.value().getSpec().getRange();
                double min = ((Number) range.getMin()).doubleValue();
                double max = ((Number) range.getMax()).doubleValue();
                check(helper, steps.size() >= 2 && steps.size() <= 60, opt.key() + ": " + steps.size() + " steps");
                check(helper, steps.contains(def.doubleValue()), opt.key() + " can be put back to its default " + def);
                for (double step : steps) {
                    check(helper, step >= min - 1e-9 && step <= max + 1e-9, opt.key() + ": step " + step + " out of " + min + ".." + max);
                    if (opt.value() instanceof ModConfigSpec.IntValue) {
                        check(helper, step == Math.rint(step), opt.key() + ": a whole number, not " + step);
                    }
                }
            }
        }
        helper.succeed();
    }

    /** Every thing of a feature is found in the features list by its own name (324 of 375 were not, 2026-12-22). */
    private static void foundByThings(GameTestHelper helper) {
        for (String part : Features.PARTS.keySet()) {
            for (Identifier thing : SettingsGroups.things(part)) {
                String name = Component.translatable(BuiltInRegistries.ITEM.getValue(thing).getDescriptionId()).getString();
                check(helper, !name.isBlank() && !name.contains("nookworks."), thing + " has a name: " + name);
                check(helper, SettingsGroups.thing(part, name.toLowerCase(Locale.ROOT)) != null
                        && SettingsGroups.allIn(SettingsGroups.thingNames(part), name.toLowerCase(Locale.ROOT)), part + " is found by " + name);
            }
        }
        check(helper, "nookworks:frying_pan".equals(String.valueOf(SettingsGroups.thing("kitchen", "frying pan"))), "the kitchen by its Frying Pan");
        check(helper, "nookworks:camera".equals(String.valueOf(SettingsGroups.thing("printing", "camera"))), "printing by the Camera, seen only printed");
        check(helper, SettingsGroups.thing("kitchen", "crusher") == null, "and not by another feature's");
        helper.succeed();
    }

    /** With the Machine Chassis alone off, each machine gone with it says so; with what it takes two to bring back, none is named. */
    private static void takenBy(GameTestHelper helper) {
        java.util.function.Predicate<String> on = part -> !part.equals("machine_chassis");
        var lost = PartGraph.lost(on, List.of());
        List<String> taken = Features.PARTS.keySet().stream().filter(on).filter(part -> PartsChange.taken(part, on, lost)).toList();
        check(helper, taken.contains("crusher") && taken.contains("electric_furnace"), "the machines go with the chassis: " + taken);
        for (String part : taken) {
            check(helper, PartsChange.takenBy(part, on, List.of()).equals(List.of("machine_chassis")), part + " by " + PartsChange.takenBy(part, on, List.of()));
        }
        java.util.function.Predicate<String> none = part -> false;
        check(helper, PartsChange.takenBy("generators", none, List.of()).isEmpty() || !PartsChange.takenBy("crusher", none, List.of()).contains("kitchen"),
                "with everything off nothing beside the matter is named");
        helper.succeed();
    }

    /** A feature named beside a setting is a row of the features list, and only what a world can switch off has settings said to be off. */
    private static void featuresOfSettings(GameTestHelper helper) {
        int of = 0;
        for (Group group : java.util.stream.Stream.concat(SettingsGroups.modGroups().stream(), SettingsGroups.worldGroups().stream()).toList()) {
            for (Entry entry : group.entries()) {
                if (!(entry instanceof Opt opt)) {
                    continue;
                }
                List<String> features = SettingsGroups.featuresOf(opt);
                check(helper, features.stream().allMatch(id -> Features.PARTS.containsKey(id) || Features.SWITCHES.containsKey(id)), opt.key() + " of " + features);
                check(helper, SettingsGroups.featureOff(opt, id -> true) == null, opt.key() + " with everything on");
                check(helper, features.isEmpty() == (SettingsGroups.featureOff(opt, id -> false) == null), opt.key() + " with everything off");
                of += features.isEmpty() ? 0 : 1;
                if (opt.value() == dev.nookworks.client.NookworksClientConfig.PUNCHING_BAG_NUMBERS) { // it said nothing of the bag switched off
                    check(helper, features.equals(List.of("punching_bag")), "the bag's numbers are of the bag: " + features);
                }
            }
        }
        check(helper, of >= 28, "the settings of features: " + of);
        helper.succeed();
    }

    /** Nine wide cells a line, a Latin letter half of one. */
    private static void nameBreaks(GameTestHelper helper) {
        java.util.function.ToIntFunction<String> wide = text -> text.chars().map(c -> c < 0x2000 ? 1 : 2).sum();
        String[] names = {"インベントリの｜操作", "生の肉や魚で｜食中毒", "焚き火は消して｜置く", "レッドストーン｜部品", "ドッカデーモン｜ドア", "チェストの｜並べ方"};
        for (String name : names) {
            String whole = name.replace("｜", "");
            int room = (whole.length() - 1) * 2; // all but the last character, which was left alone on the second line
            int at = CjkLines.nameBreak(whole, room, wide);
            check(helper, at == name.indexOf('｜'), whole + " goes on at " + at + ": " + whole.substring(0, at) + " / " + whole.substring(at));
        }
        check(helper, CjkLines.nameBreak("ディスペンサーで液体を注ぐ", 18, wide) == 8, "at the last word that fits: " + CjkLines.nameBreak("ディスペンサーで液体を注ぐ", 18, wide));
        check(helper, CjkLines.nameBreak("とても長くて二行にも入らない名前", 10, wide) == 0, "too long for two lines");
        helper.succeed();
    }

    /**
     * How much the game's music keeps of its volume beside a jukebox (the user, 2026-12-29), whose sound reaches 64
     * blocks: nothing where the disc is well heard, more and more towards where it fades away, all of it beyond. That the
     * hooks find their places in the client's code: ClientHookTests. That they fade it: seen in a game (the agent's "music").
     */
    private static void jukeboxMusic(GameTestHelper helper) {
        float last = -1.0F;
        for (int distance = 0; distance <= 80; distance++) {
            float heard = JukeboxMusic.loudness(4.0F, distance, 64.0F);
            float keeps = JukeboxMusic.musicKeeps(heard);
            check(helper, distance <= 48 ? keeps == 0.0F : distance < 64 ? keeps > last && keeps < 1.0F : keeps == 1.0F && heard == 0.0F,
                    distance + " blocks from a jukebox the music keeps " + keeps + ", the disc at " + heard);
            last = keeps;
        }
        float faint = JukeboxMusic.musicKeeps(JukeboxMusic.loudness(0.1F, 0.0, 16.0F));
        check(helper, faint > 0.0F && faint < 1.0F, "beside a disc another mod plays very low, it is lowered, not gone: " + faint);
        check(helper, JukeboxMusic.musicKeeps(0.0F) == 1.0F, "with no disc nothing is taken from it");
        helper.succeed();
    }

    /**
     * The setting that keeps a chest a chest from December 24 to 26 (the user, 2026-12-23): its item is told no day on
     * those days alone, and only a chest or a trapped chest; and vanilla's own models still turn those two into presents
     * by the days we know, in the one way we answer - a day added there, or another item with a present, would slip by.
     * That the hooks find their places in the client's code: ClientHookTests.
     */
    private static void christmasChests(GameTestHelper helper) {
        check(helper, ChristmasChests.DAYS.equals(List.of("12-24", "12-25", "12-26")), "the days: " + ChristmasChests.DAYS);
        for (var chest : List.of(Items.CHEST, Items.TRAPPED_CHEST)) {
            ItemStack stack = new ItemStack(chest);
            for (String day : ChristmasChests.DAYS) {
                check(helper, ChristmasChests.dayFor(stack, day, true).isEmpty(), chest + " is no present on " + day);
                check(helper, ChristmasChests.dayFor(stack, day, false).equals(day), chest + " is one with vanilla's look on " + day);
            }
            check(helper, ChristmasChests.dayFor(stack, "12-23", true).equals("12-23"), chest + " on another day");
            check(helper, ChristmasChests.dayFor(stack, "10-31", true).equals("10-31"), chest + ", a resource pack's own day");
            String path = "assets/minecraft/items/" + BuiltInRegistries.ITEM.getKey(chest).getPath() + ".json";
            JsonObject model = AssetAudit.asset(path);
            check(helper, model != null, path + " is there");
            model = model.getAsJsonObject("model");
            check(helper, model.get("property").getAsString().equals("minecraft:local_time") && model.get("pattern").getAsString().equals("MM-dd"),
                    path + " asks the day: " + model.get("property") + " " + model.get("pattern"));
            List<String> days = new ArrayList<>();
            for (JsonElement each : model.getAsJsonArray("cases")) {
                JsonElement when = each.getAsJsonObject().get("when");
                (when.isJsonArray() ? when.getAsJsonArray().asList() : List.of(when)).forEach(day -> days.add(day.getAsString()));
            }
            check(helper, days.equals(ChristmasChests.DAYS), path + "'s presents on " + days);
        }
        check(helper, ChristmasChests.dayFor(new ItemStack(Items.BARREL), "12-25", true).equals("12-25"), "another item is told the day");
        List<String> others = BuiltInRegistries.ITEM.keySet().stream().filter(id -> id.getNamespace().equals("minecraft"))
                .filter(id -> String.valueOf(AssetAudit.asset("assets/minecraft/items/" + id.getPath() + ".json")).contains("minecraft:local_time"))
                .map(Identifier::getPath).sorted().toList();
        check(helper, others.equals(List.of("chest", "trapped_chest")), "vanilla's items with a look for a day: " + others);
        helper.succeed();
    }
}

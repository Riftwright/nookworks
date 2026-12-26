package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.nookworks.NookworksConfig;
import dev.nookworks.NookworksStartupConfig;
import dev.nookworks.client.ChristmasChests;
import dev.nookworks.client.NookworksClientConfig;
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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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

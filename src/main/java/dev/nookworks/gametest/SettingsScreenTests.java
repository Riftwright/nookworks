package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import dev.nookworks.NookworksConfig;
import dev.nookworks.NookworksStartupConfig;
import dev.nookworks.client.NookworksClientConfig;
import dev.nookworks.client.SettingsGroups;
import dev.nookworks.client.settings.SettingsModel;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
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
}

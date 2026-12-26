package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import dev.nookworks.Nookworks;
import dev.nookworks.NookworksStartupConfig;
import dev.nookworks.feature.AddonImpact;
import dev.nookworks.feature.Features;
import dev.nookworks.feature.PartGraph;
import dev.nookworks.feature.PartsChange;
import dev.nookworks.feature.WorldFeatures;
import dev.nookworks.mercury.MercuryRecipes;
import dev.nookworks.registry.ModConditions;
import dev.nookworks.registry.ModItems;
import net.minecraft.core.registries.BuiltInRegistries;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.conditions.ICondition;

/**
 * Every part can be switched off, and what it leaves nothing to reach goes with it (the user, 2026-11-01:
 * 「「これをオフにしたら、これとコレが作れなくなるよ」って警告を出したうえで、オフにすること自体はできる」).
 */
final class PartGraphTests {
    private static final String CELL = "electrolytic_cell";
    /**
     * What the Electrolytic Cell takes with it: caustic soda is made by it alone, and paper, soap and biodiesel of that, and
     * the Diesel Generator burns nothing but biodiesel.
     */
    private static final Set<String> WITH_THE_CELL = Set.of("nookworks:biodiesel_bottle", "nookworks:biodiesel_bucket",
            "nookworks:caustic_soda", "nookworks:diesel_generator", "nookworks:fine_paper", "nookworks:label", "nookworks:poster",
            "nookworks:printing_press", "nookworks:soap", "nookworks:wood_pulp");

    private PartGraphTests() {}

    static void register() {
        test("the_part_table_answers_as_its_tool_does", PartGraphTests::answersAsTheTool);
        test("a_part_switched_off_takes_what_nothing_else_reaches", PartGraphTests::takesWhatNothingElseReaches);
        test("what_is_of_no_use_without_another_goes_with_it", PartGraphTests::noUseWithoutAnother);
        test("every_part_stands_in_one_group_of_the_list", PartGraphTests::everyPartInOneGroup);
        test("another_mods_recipes_held_up_by_our_parts_are_counted", PartGraphTests::addonRecipesCounted);
        test("a_start_up_switch_turned_off_is_told_what_it_takes", PartGraphTests::startupSwitchOffTold);
    }

    /**
     * The game's walk of the table (PartGraph) and tools/part_graph.py's give the same answer for each part switched off
     * alone, and nothing is lost with every part on; the table knows every item of ours, and nothing else.
     */
    private static void answersAsTheTool(GameTestHelper helper) {
        check(helper, PartGraph.lost(part -> true, List.of()).isEmpty(), "with every part on, nothing is lost");
        List<String> differ = new ArrayList<>();
        for (Map.Entry<String, List<String>> expected : PartGraph.EXPECTED.entrySet()) {
            String off = expected.getKey();
            Set<String> lost = PartGraph.lost(part -> !part.equals(off), List.of());
            if (!lost.equals(new TreeSet<>(expected.getValue()))) {
                differ.add(off + ": the game says " + lost + ", the tool " + expected.getValue());
            }
        }
        check(helper, differ.isEmpty(), "the game and the tool agree on what each part takes: " + differ);
        check(helper, PartGraph.EXPECTED.keySet().equals(Features.PARTS.keySet()), "the table has every part's answer");
        Set<String> ours = new HashSet<>();
        BuiltInRegistries.ITEM.keySet().stream().filter(id -> id.getNamespace().equals(Nookworks.MODID)).forEach(id -> ours.add(id.toString()));
        check(helper, ours.equals(new HashSet<>(PartGraph.ITEMS)), "the table knows every item of ours and no other: missing "
                + ours.stream().filter(id -> !PartGraph.ITEMS.contains(id)).toList() + ", no item "
                + PartGraph.ITEMS.stream().filter(id -> !ours.contains(id)).toList());
        helper.succeed();
    }

    /**
     * The Electrolytic Cell off (r19 CXM-003): caustic soda, made by it alone, goes, and the paper, posters, labels, soap
     * and biodiesel made with it; the Printing Press's part is left with nothing. Their items are not had, their recipes
     * not loaded, no machine makes them, and the parts list names them; an item a pack keeps brings them back. With it
     * on again, all of it is back.
     */
    private static void takesWhatNothingElseReaches(GameTestHelper helper) {
        WorldFeatures.Choice was = WorldFeatures.current();
        try {
            WorldFeatures.restore(new WorldFeatures.Choice(null, Map.of(CELL, false)));
            check(helper, !Features.enabled(ModItems.CAUSTIC_SODA.get()) && !Features.enabled(ModItems.PRINTING_PRESS.get())
                    && !Features.available("nookworks:fine_paper"), "caustic soda and what is made of it are not had");
            check(helper, Features.enabled(ModItems.BRASS_INGOT.get()) && Features.enabled(ModItems.SALT.get()),
                    "what does not stand on it stays");
            check(helper, Features.disabledItems().contains(ModItems.CAUSTIC_SODA.get()), "and JEI hides it");
            check(helper, !new ModConditions.Available(List.of("nookworks:fine_paper"), false).test(ICondition.IContext.EMPTY)
                    && new ModConditions.Available(List.of("nookworks:fine_paper", "nookworks:brass_ingot"), true).test(ICondition.IContext.EMPTY),
                    "the availability condition holds by every item named, or by any with \"any\"");
            check(helper, !conditionsHold("fine_paper"), "the Fine Paper recipe's own conditions do not hold");
            check(helper, MercuryRecipes.retorting(new ItemStack(ModItems.WOOD_CHIPS.get())) == null,
                    "a Sealed Retort makes no wood pulp, for which the soda is wanted");
            List<String> lost = PartsChange.newlyLost(part -> true, part -> !part.equals(CELL), List.of());
            check(helper, new HashSet<>(lost).equals(WITH_THE_CELL), "the parts list names what goes: " + lost);
            Set<String> lostNow = PartGraph.lost(part -> !part.equals(CELL), List.of());
            check(helper, PartsChange.taken("printing", part -> !part.equals(CELL), lostNow)
                    && !PartsChange.taken("kitchen", part -> !part.equals(CELL), lostNow), "the printing part is left with nothing, the kitchen is not");
            check(helper, PartGraph.lost(part -> !part.equals(CELL), List.of("nookworks:caustic_soda")).isEmpty(),
                    "a pack that keeps caustic soda keeps all that is made of it");
        } finally {
            WorldFeatures.restore(was);
        }
        check(helper, Features.enabled(ModItems.CAUSTIC_SODA.get()) && conditionsHold("fine_paper")
                && MercuryRecipes.retorting(new ItemStack(ModItems.WOOD_CHIPS.get())) != null, "with the cell on again, all of it is back");
        helper.succeed();
    }

    /**
     * Eight things could still be made with nothing left for them to work with (the user, 2026-12-25: 「直していいよ」), such
     * as the Drive Wheel with no Motor to be had: each goes with the part that takes what it works with - named by the
     * parts list, its recipe not loaded - and stays with any other off. A pack that keeps what it works with, or the thing
     * itself, keeps it.
     */
    private static void noUseWithoutAnother(GameTestHelper helper) {
        Map<String, Set<String>> goes = Map.of(
                "machine_chassis", Set.of("drive_wheel", "distiller", "condenser", "noodle_maker", "mercury_pipe", "mercury_tank"),
                "sifter", Set.of("distiller", "condenser", "noodle_maker"),
                "retort", Set.of("distiller", "condenser", "noodle_maker", "mercury_pipe", "mercury_tank"),
                "oil_press", Set.of("oil_lamp", "diesel_generator"),
                "distiller", Set.of("diesel_generator"),
                "electrolytic_cell", Set.of("diesel_generator"));
        List<String> wrong = new ArrayList<>();
        for (String part : Features.PARTS.keySet()) {
            Set<String> named = new HashSet<>(PartsChange.newlyLost(p -> true, p -> !p.equals(part), List.of()));
            for (Map.Entry<String, String> pair : Features.NO_USE_WITHOUT.entrySet()) {
                String id = pair.getKey();
                boolean had = Features.enabled(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)), p -> !p.equals(part));
                boolean other = Features.enabled(BuiltInRegistries.ITEM.get(ResourceLocation.parse(pair.getValue())), p -> !p.equals(part));
                if (had && !other) {
                    wrong.add(id + " stays with " + part + " off, and " + pair.getValue() + " does not");
                }
                boolean ofThePart = Features.PARTS.get(part).contains(ResourceLocation.parse(id));
                if (goes.getOrDefault(part, Set.of()).contains(id.substring(id.indexOf(':') + 1)) && !named.contains(id)) {
                    wrong.add("the parts list does not name " + id + " with " + part + " off: " + named);
                }
                if (!had && other && !ofThePart && !named.contains(id)) {
                    wrong.add(id + " goes with " + part + " unnamed");
                }
            }
        }
        check(helper, wrong.isEmpty(), "each goes with what it works with: " + wrong);
        check(helper, Features.NO_USE_WITHOUT.keySet().containsAll(goes.values().stream().flatMap(Set::stream).map(name -> "nookworks:" + name).toList())
                && Features.NO_USE_WITHOUT.size() == 8, "the eight of them: " + Features.NO_USE_WITHOUT.keySet());
        for (String part : List.of("kitchen", "storage", "magnets")) {
            check(helper, Features.enabled(ModItems.DIESEL_GENERATOR.get(), p -> !p.equals(part))
                    && Features.enabled(ModItems.OIL_LAMP.get(), p -> !p.equals(part)), "neither goes with " + part);
        }
        Predicate<String> noPress = part -> !part.equals("oil_press");
        check(helper, !PartGraph.lost(noPress, List.of("nookworks:vegetable_oil_bottle")).contains("nookworks:oil_lamp"),
                "a pack that keeps the oil keeps the Oil Lamp");
        check(helper, !PartGraph.lost(noPress, List.of("nookworks:oil_lamp")).contains("nookworks:oil_lamp"), "or the lamp itself");
        WorldFeatures.Choice was = WorldFeatures.current();
        try {
            WorldFeatures.restore(new WorldFeatures.Choice(null, Map.of("oil_press", false)));
            check(helper, !conditionsHold("oil_lamp") && !conditionsHold("diesel_generator") && conditionsHold("sconce"),
                    "in a world without the Oil Press neither is made, and a Sconce is");
            check(helper, Features.disabledItems().contains(ModItems.OIL_LAMP.get()), "and the recipe viewers and the tabs hide it");
        } finally {
            WorldFeatures.restore(was);
        }
        check(helper, conditionsHold("oil_lamp") && conditionsHold("diesel_generator"), "with it on again both are back");
        helper.succeed();
    }

    /**
     * An add-on's recipes carrying our conditions (as nookTechnology's do) are counted for the parts list by mod, as a
     * change stops them (the user, 2026-11-03: 「Tech使えなくなるよ?的な警告」): one needing the Motor stops with the
     * Motor off, one needing caustic soda with the Electrolytic Cell off (what nothing reaches counts), and one with ours
     * under a "not" is left out rather than guessed.
     */
    private static void addonRecipesCounted(GameTestHelper helper) {
        AddonImpact.Gate motor = AddonImpact.gate("tec", JsonParser.parseString(
                "{\"neoforge:conditions\":[{\"type\":\"nookworks:feature\",\"feature\":\"motor\"}],\"type\":\"minecraft:crafting_shaped\"}"));
        AddonImpact.Gate soda = AddonImpact.gate("tec", JsonParser.parseString(
                "{\"neoforge:conditions\":[{\"type\":\"neoforge:and\",\"values\":[{\"type\":\"nookworks:available\",\"items\":[\"nookworks:caustic_soda\"]}]}]}"));
        AddonImpact.Gate guessed = AddonImpact.gate("tec", JsonParser.parseString(
                "{\"neoforge:conditions\":[{\"type\":\"neoforge:not\",\"value\":{\"type\":\"nookworks:feature\",\"feature\":\"motor\"}}]}"));
        AddonImpact.Gate plain = AddonImpact.gate("tec", JsonParser.parseString("{\"type\":\"minecraft:crafting_shaped\"}"));
        check(helper, motor != null && motor.parts().equals(List.of("motor")) && soda != null && soda.needs().size() == 1,
                "our conditions are read, through an and");
        check(helper, guessed == null && plain == null, "a not over ours, or no condition of ours, makes no gate");
        List<AddonImpact.Gate> gates = List.of(motor, soda);
        check(helper, AddonImpact.newlyStopped(gates, part -> true, part -> !part.equals("motor"), List.of()).equals(Map.of("tec", 1)),
                "the Motor off stops the recipe that needs it");
        check(helper, AddonImpact.newlyStopped(gates, part -> true, part -> !part.equals(CELL), List.of()).equals(Map.of("tec", 1)),
                "the cell off stops the one needing what only it makes");
        check(helper, AddonImpact.newlyStopped(gates, part -> true, part -> !part.equals("kitchen"), List.of()).isEmpty(),
                "an unrelated part stops nothing");
        check(helper, AddonImpact.newlyStopped(gates, part -> !part.equals("motor"), part -> !part.equals("motor"), List.of()).isEmpty(),
                "what was stopped already is not counted again");
        helper.succeed();
    }

    /**
     * A part's start-up switch turned off on the settings screen is asked as the world's parts list asks (the user,
     * 2026-12-04, through the add-on's session: Velarium off with nookTechnology in says its machines go): with
     * nookTechnology's Heavy Hammer and Weighted Core as its files have them (its own conditions beside ours), Velarium
     * off stops both; a part they do not name stops neither, and Velarium already off nothing more. Every part has the
     * start-up switch the screen looks it up by.
     */
    private static void startupSwitchOffTold(GameTestHelper helper) {
        AddonImpact.Gate hammer = AddonImpact.gate("nooktech", JsonParser.parseString("{\"neoforge:conditions\":["
                + "{\"type\":\"nooktech:part\",\"part\":\"heavy_hammer\"},{\"type\":\"nookworks:feature\",\"feature\":\"velarium\"},"
                + "{\"type\":\"nookworks:available\",\"items\":[\"nookworks:reinforced_rod\",\"nookworks:machine_chassis\","
                + "\"nookworks:salt\",\"nookworks:tempered_velarium_ingot\"]}],\"type\":\"minecraft:crafting_shaped\"}"));
        AddonImpact.Gate core = AddonImpact.gate("nooktech", JsonParser.parseString("{\"neoforge:conditions\":["
                + "{\"type\":\"nookworks:feature\",\"feature\":\"velarium\"}],\"type\":\"minecraft:crafting_shaped\"}"));
        check(helper, hammer != null && core != null, "the add-on's recipes are read, its own conditions passed over");
        List<AddonImpact.Gate> gates = List.of(hammer, core);
        PartsChange.Loss velarium = PartsChange.switchingOff("velarium", part -> true, List.of(), gates);
        check(helper, velarium.addons().equals(Map.of("nooktech", 2)) && !velarium.none(),
                "Velarium off stops the add-on's two machines: " + velarium.addons());
        // r27: what needs Velarium besides its own items (_needs) went unnamed, and with no add-on no screen came at all
        List<String> named = PartsChange.switchingOff("velarium", part -> true, List.of(), List.of()).items();
        check(helper, named.contains("nookworks:velarium_hammer") && named.contains("nookworks:velarium_storage_barrel"),
                "Velarium off names the Velarium Hammer and Storage Barrel that need it: " + named);
        check(helper, PartsChange.switchingOff("mob_bottle", part -> true, List.of(), List.of()).items().stream()
                .anyMatch(id -> Features.PARTS.get("barter_terminal").stream().anyMatch(item -> item.toString().equals(id))),
                "Mob Bottles off names the Barter Terminal, whose part needs them");
        check(helper, PartsChange.switchingOff("kitchen", part -> true, List.of(), gates).addons().isEmpty(),
                "a part the add-on does not name stops none of them");
        check(helper, PartsChange.switchingOff("velarium", part -> !part.equals("velarium"), List.of(), gates).none(),
                "with Velarium off already, nothing more");
        check(helper, PartsChange.switchingOff(CELL, part -> true, List.of(), List.of()).items()
                        .equals(PartsChange.newlyLost(part -> true, part -> !part.equals(CELL), List.of())),
                "the items it takes are the parts list's");
        List<String> unswitched = Features.PARTS.keySet().stream().filter(part -> NookworksStartupConfig.feature(part) == null).toList();
        check(helper, unswitched.isEmpty(), "every part has a start-up switch: " + unswitched);
        helper.succeed();
    }

    /** Whether recipe {@code name}'s conditions, as its file has them, hold now. */
    private static boolean conditionsHold(String name) {
        String path = "/data/nookworks/recipe/" + name + ".json";
        try (var in = PartGraphTests.class.getResourceAsStream(path)) {
            var json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            var conditions = ICondition.LIST_CODEC.parse(JsonOps.INSTANCE, json.get("neoforge:conditions")).getOrThrow();
            return conditions.stream().allMatch(c -> c.test(ICondition.IContext.EMPTY));
        } catch (Exception e) {
            throw new IllegalStateException("cannot read " + path, e);
        }
    }

    /** The parts list's groups hold every part once, and only parts. */
    private static void everyPartInOneGroup(GameTestHelper helper) {
        List<String> grouped = new ArrayList<>();
        Features.GROUPS.values().forEach(grouped::addAll);
        check(helper, grouped.size() == new HashSet<>(grouped).size() && new HashSet<>(grouped).equals(Features.PARTS.keySet()),
                "every part in one group: " + grouped);
        helper.succeed();
    }
}

package dev.nookworks.gametest;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import dev.nookworks.Nookworks;
import dev.nookworks.NookworksConfig;
import dev.nookworks.NookworksStartupConfig;
import dev.nookworks.feature.Features;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.StructureUtils;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHooks;

/**
 * Headless in-game tests. Run all of them with {@code gradlew runGameTestServer}; the task fails if any test fails.
 * The tests live in classes by theme (blocks, mining, machines, mercury, storage, the kitchen, the reviews...), each
 * registering its own in {@code register()}, called below: a new feature adds its test to the class it belongs with,
 * or a new class registered here. {@link #check} is everyone's.
 * Arena: data/nookworks/structure/arena.nbt, 7 wide x 10 high x 7 deep, stone floor at y=0, open above.
 */
public final class NookworksGameTests {
    /** Per-test time limits in ticks (default 100); declared first because the registrations below use it. */
    private static final Map<String, Integer> TIMEOUTS = new HashMap<>();

    /**
     * What a test tries that a pack can switch off (a part of the mod, a server or start-up setting): run with it off -
     * a sweep of the settings, one at a time - the test passes untried instead of failing over what was switched off on
     * purpose, so whatever else fails is a real finding. Filled by {@link #switchable}, declared before the registrations.
     */
    private static final Map<String, BooleanSupplier> NEEDS = new HashMap<>();

    /**
     * Every test by name, in the order registered. 26.3 kept them in its TEST_FUNCTION registry; 1.21.1 has none, and
     * builds its tests in code ({@link #tests}), so they wait here until it asks.
     */
    private static final Map<String, Consumer<GameTestHelper>> FUNCTIONS = new LinkedHashMap<>();

    static final BlockPos CEILING = new BlockPos(3, 5, 3);

    /** The tests that set experience orbs loose, which run in a batch of their own (see tests). */
    private static final Set<String> ORB_TESTS = Set.of("absorption_pad_collects_orbs", "absorption_pad_takes_every_merged_orb",
            "absorption_pad_takes_an_orb_lying_on_it", QuestSupportTests.ABSORBED);

    static {
        switchable();
        DataTests.register();
        BlockAudit.register();
        FunnelAuditTests.register();
        StateCacheTests.register();
        CookingTests.register();
        KitchenTests.register();
        WorkshopTests.register();
        RopeTests.register();
        HungVineTests.register();
        BulbSwitchTests.register();
        RopeSignalTests.register();
        FixTests.register();
        R18FixTests.register();
        R19FixTests.register();
        R21FixTests.register();
        R25FixTests.register();
        WandTests.register();
        BotPathTests.register();
        BotRulesTests.register();
        BotDigTests.register();
        BotHallTests.register();
        BotTrialTests.register();
        BotFoodTests.register();
        LineTests.register();
        FeatureTests.register();
        PlayTests.register();
        ClickTests.register();
        HookTests.register();
        ReviewThreeTests.register();
        ReviewFourTests.register();
        CompatTests.register();
        RecipePageTests.register();
        BlockTests.register();
        MiningTests.register();
        TransportTests.register();
        SifterTests.register();
        MachineTests.register();
        PlanterReachTests.register();
        StoneMakerTests.register();
        RecyclingTests.register();
        TurnedPlanksTests.register();
        StorageTests.register();
        SorterRedstoneTests.register();
        MobTests.register();
        MercuryTests.register();
        WadeTests.register();
        InventoryTweakTests.register();
        EarlyReviewTests.register();
        TravelTests.register();
        IfTests.register();
        BarterTests.register();
        TradeTests.register();
        SoundTests.register();
        SaveCompat.register();
        PermissionTests.register();
        R7WrenchFluidsTests.register();
        R7WandItemsTests.register();
        R7StorageRopeTests.register();
        R7TravelIfTests.register();
        R7MobsTests.register();
        SpawnerPagesTests.register();
        R7KitchenDataCoreTests.register();
        R7ServerPerfTests.register();
        R8VinesTests.register();
        R8CounterRerollTests.register();
        R8WorldFeaturesTests.register();
        WorldLockTests.register();
        VanillaWorldTests.register();
        PartGraphTests.register();
        R8DieselGeneratorTests.register();
        R8PebblesTests.register();
        R8RopeBannersTests.register();
        R8AutoBugsTests.register();
        R9SorterTests.register();
        R8NetherTreesTests.register();
        R8CreativeGeneratorTests.register();
        R9PipeTests.register();
        R9RopeTests.register();
        R10RequestTests.register();
        R10ItemLossTests.register();
        R11DriveTests.register();
        ChainTests.register();
        SquintTests.register();
        RecipeChoiceTests.register();
        CameraTests.register();
        FrameTests.register();
        BugHunt3Tests.register();
        BiodieselTests.register();
        EndSeedTests.register();
        WarpAnchorTests.register();
        TablewareTests.register();
        SmallThingsTests.register();
        OilPressPortTests.register();
        SoundFeatureTests.register();
        HandOutTests.register();
        SortDirectionTests.register();
        SorterAllowTests.register();
        SorterCrafterTests.register();
        VanillaBlockTests.register();
        RedstoneHoldTests.register();
        R23FixTests.register();
        GaugePouringTests.register();
        MethanolTests.register();
        WoodVinegarTests.register();
        LiquidCauldronTests.register();
        LiquidDispensingTests.register();
        LaserFruitTests.register();
        QuenchingTests.register();
        DecorTests.register();
        R15Tests.register();
        R15ClaimTests.register();
        R15CheckFourTests.register();
        R15LateAuditTests.register();
        R15PlaythroughTests.register();
        WarpOwnerTests.register();
        TrustTests.register();
        R16FixTests.register();
        R16FixcheckTests.register();
        StructureCopyTests.register();
        TurnedShapeTests.register();
        EggsAndCampfiresTests.register();
        FryingPanTests.register();
        CookingTurnsTests.register();
        TableSettingTests.register();
        KitchenTapTests.register();
        LowItemTests.register();
        BenchTests.register();
        FurnitureApartTests.register();
        WrenchModeTests.register();
        RootboundTests.register();
        CompatSweepTests.register();
        ClientHookTests.register();
        ForeignBlockTests.register();
        MachineTabTests.register();
        CarryTests.register();
        ChestVehicleTests.register();
        TagPickerTests.register();
        SortingTagTests.register();
        OtherModPipesTests.register();
        OtherModLiquidsTests.register();
        OtherModCableTests.register(); // every run: another mod's cable, store and tank stood in by a jukebox (from 26.3, 2026-11-17)
        BridgeSettleTests.register(); // PORT: another mod's handlers that move less for real than they said (NW-05)
        IndustrialForegoingTests.register(); // its machines on our blocks and crops: only with its jar (and Titanium's)
        Ae2Tests.register(); // other mods' pipes, cables and buses on ours: each part only with its mod
        RightClickHarvestTests.register(); // Right Click Harvest on our crops: only with its jar
        OtherModStoresTests.register(); // drawers and barrels of other mods, and their controllers: only with each mod
        ClaimModTests.register(); // a claim mod's own claims: only with it
        RecipeCrossingTests.register(); // every run: the data check that no two recipes fight, other mods' recipes included
        PortAddonTests.register(); // the 1.21.1 port as an add-on's API: its mod-bus events and transfer stand-ins
        if (net.neoforged.fml.ModList.get().isLoaded("create")) {
            CreateTests.register(); // the 1.21.1 port's Create part: its tests name Create's classes, so only with Create
            CreateLogisticsTests.register();
            CreateOutletTests.register();
            CreateContraptionTests.register();
            CreateRecipeTests.register();
        }
        if (StandDownTests.any()) {
            StandDownTests.register(); // the 1.21.1 port beside the real mods that do a job of ours: only with one in run-gametest/mods
        }
        if (DaemonDoorModsTests.any()) {
            DaemonDoorModsTests.register(); // the Daemon Door into the Twilight Forest and the Tofu World: only with their jars
        }
        if (dev.nookworks.compat.farmersdelight.FarmersDelight.LOADED) {
            FarmersDelightTests.register(); // only with its jar in run-gametest/mods
        }
        AdvancementTests.register();
        QuestSupportTests.register();
        CopperTankColumnTests.register();
        R27FixTests.register();
        Bug2KitchenTests.register();
        MenuFuzzTests.register();
        SettingsScreenTests.register();
        B1BugTests.register();
        B4HuntTests.register();
        B6HuntTests.register();
        H1TwoBlockTests.register();
        MachineNameTests.register();
        PerfTests.register(); // benchmarks: run only when -PonlyTests names them (perf_)
        B7ClientTests.register();
        CarpetUnderlayTests.register();
        ForeignOutletTests.register();
        TotalReviewTests.register();
        TotalReviewAfterTests.register();
        PunchingBagTests.register();
        RefusedTests.register();
        if (dev.nookworks.gametest.fuzz.FuzzTests.wanted()) {
            dev.nookworks.gametest.fuzz.FuzzTests.register(NookworksGameTests::test); // -Pfuzz only (docs/fuzz.md)
        }
    }

    public static void register(IEventBus modEventBus) {
        if (!GameTestHooks.isGametestEnabled()) {
            return;
        }
        DataTests.listen();
        R15LateAuditTests.listen(modEventBus);
        ForeignBlockTests.listen(modEventBus); // stand-ins for another mod's blocks, in GameTest runs only
        OtherModCableTests.listen(modEventBus); // stand-ins for another mod's cables, stores and tanks
        BridgeSettleTests.listen(modEventBus); // PORT: another mod's machine with a power handler for each face
        CarryTests.listen(modEventBus); // a stand-in block entity that wants a word in being carried
        FunnelAuditTests.listen(modEventBus); // which blocks of ours have an item handler, for the funnel audit
        PerfTests.listen(modEventBus); // the benchmarks' timers, in a run that names them only
        modEventBus.addListener(NookworksGameTests::onRegisterTests);
        NeoForge.EVENT_BUS.addListener(NookworksGameTests::watchdog);
        NeoForge.EVENT_BUS.addListener(NookworksGameTests::rulesAs26);
    }

    /**
     * The test world's rules as 26.3's test server keeps them: it turns off only mob spawning and the weather; 1.21.1's
     * also stops random ticks and fire, which some of our tests count on (crops, leaves, fire) as in any world.
     */
    private static void rulesAs26(ServerStartedEvent event) {
        if (event.getServer() instanceof net.minecraft.gametest.framework.GameTestServer server) {
            GameRules rules = server.getGameRules();
            rules.getRule(GameRules.RULE_RANDOMTICKING).set(3, server); // the default
            rules.getRule(GameRules.RULE_DOFIRETICK).set(true, server);
        }
    }

    /**
     * A GameTest run that has not ended after this long is stopped, failing the build: a test that never finished once
     * kept the run going for hours, a progress line every tick, until its log held 72 GB (2026-10-23; a full run takes
     * under a minute). {@code -Dnookworks.gametestMinutes=N} for a longer one.
     */
    private static final long WATCHDOG_MINUTES = Long.getLong("nookworks.gametestMinutes", 20);
    /** When the GameTest server first ticked; by the clock, as the server runs its ticks as fast as it can. */
    private static long firstTick;

    private static void watchdog(ServerTickEvent.Post event) {
        if (!(event.getServer() instanceof net.minecraft.gametest.framework.GameTestServer)) {
            return;
        }
        long now = System.nanoTime();
        if (firstTick == 0) {
            firstTick = now;
        } else if (now - firstTick > java.util.concurrent.TimeUnit.MINUTES.toNanos(WATCHDOG_MINUTES)) {
            Nookworks.LOGGER.error("The GameTests are still running after {} minutes, so a test never finished: stopped", WATCHDOG_MINUTES);
            Runtime.getRuntime().halt(3);
        }
    }

    static void test(String name, Consumer<GameTestHelper> body) {
        if (FUNCTIONS.containsKey(name)) {
            throw new IllegalArgumentException("Duplicate test: " + name); // as 26.3's registry refused a name twice
        }
        FUNCTIONS.put(name, helper -> {
            BooleanSupplier on = NEEDS.get(name);
            if (on != null && !on.getAsBoolean()) {
                helper.succeed(); // what it tries is switched off
                return;
            }
            body.accept(helper);
        });
    }

    /** The tests that try a part of the mod or a setting a pack can switch off (r7's sweep of every switch). */
    private static void switchable() {
        needs(() -> Features.enabled("kitchen"), "bread_dough_rises_on_a_wooden_tray", "bread_is_made_of_flour",
                "corn_is_planted_from_its_kernels", "rice_bale_lies_on_its_side", "cream_stew_gives_the_milk_bucket_back",
                "an_iron_pot_cooks_between_two_hoppers", "iron_pot_fries_in_oil", "iron_pot_boils_rice_over_a_campfire",
                "pot_counts_its_bowls", "flour_coats_what_is_fried", "jei_sifting_page_shows_what_the_sifter_gives");
        needs(() -> Features.enabled("storage"), "storage_upgrades_turn_a_barrel_up_a_tier_where_it_stands",
                "velarium_barrel_holds_a_warehouse_of_warehouses");
        needs(() -> Features.enabled("sorting"), "sorter_gears_fit_and_old_sorters_keep_their_speed");
        needs(() -> Features.enabled("sorting"), SorterRedstoneTests.NEED_SORTERS);
        needs(() -> Features.enabled("mob_bottle"), "advancements_are_earned_as_a_player_would");
        needs(() -> Features.available("nookworks:velarium_boots"), "advancements_are_earned_as_a_player_would");
        // the advancements' deeds (AdvancementTests): each with what it is done with, as its advancement's conditions ask
        needs(() -> Features.available("nookworks:poster"), AdvancementTests.POSTER);
        needs(NookworksConfig.RAW_FOOD_SICKNESS, AdvancementTests.FOOD_POISONING);
        needs(NookworksConfig.HAMMER_ENABLED, AdvancementTests.HAMMER);
        needs(() -> Features.available("nookworks:iron_hammer"), AdvancementTests.HAMMER);
        needs(() -> Features.available("nookworks:lode_pearl"), AdvancementTests.LODE_PEARL);
        needs(() -> Features.available("nookworks:motor") && Features.available("nookworks:oil_press"), AdvancementTests.MOTOR);
        needs(() -> Features.available("nookworks:crusher")
                && (Features.available("nookworks:generator") || Features.available("nookworks:diesel_generator")), AdvancementTests.GENERATOR);
        needs(() -> Features.enabled("kitchen"), AdvancementTests.MEAL);
        needs(() -> Features.available("nookworks:velarium_helmet"), AdvancementTests.VELARIUM_GEAR);
        needs(() -> Features.enabled("liquid_experience"), "experience_bottles_fill_and_enchant",
                "retort_leaves_hoppered_bottles_in_the_hopper", "machine_screen_keeps_outputs_output_only");
        needs(() -> Features.enabled("liquid_experience"), R9PipeTests.NEED_LIQUID_EXPERIENCE);
        needs(() -> Features.enabled("liquid_experience"), BiodieselTests.NEED_LIQUID_EXPERIENCE);
        needs(() -> Features.enabled("kitchen"), R11DriveTests.NEED_KITCHEN);
        needs(() -> Features.enabled("kitchen"), FryingPanTests.NEED_KITCHEN);
        needs(() -> Features.enabled("kitchen"), CookingTurnsTests.NEED_KITCHEN);
        needs(() -> Features.enabled("kitchen"), TableSettingTests.NEED_KITCHEN);
        needs(() -> Features.enabled("kitchen"), KitchenTapTests.NEED_KITCHEN);
        needs(() -> Features.enabled("kitchen"), R27FixTests.NEED_KITCHEN);
        needs(() -> Features.enabled("kitchen"), Bug2KitchenTests.NEED_KITCHEN);
        needs(() -> Features.enabled("liquid_experience"), R27FixTests.NEED_LIQUID_EXPERIENCE);
        needs(() -> Features.enabled("mob_bottle"), B4HuntTests.NEED_MOB_BOTTLE);
        needs(() -> Features.enabled("kitchen"), "an_egg_fries_in_a_furnace_smoker_or_the_frying_pan",
                "the_iron_pot_boils_eggs_and_the_pan_rolls_tamagoyaki", "egg_dishes_fill_as_the_table_says");
        needs(() -> Features.enabled("dark_matter"), "cooked_food_chars_into_dark_matter");
        needs(() -> Features.enabled("recycling"), RecyclingTests.NEED_RECYCLING);
        needs(() -> Features.enabled("recycling"), B1BugTests.NEED_RECYCLING);
        needs(() -> Features.enabled("recycling"), H1TwoBlockTests.NEED_RECYCLING);
        needs(() -> Features.enabled("carpet_underlay"), CarpetUnderlayTests.NEED_PART);
        // the Crusher grinds wheat and bread into the kitchen's flour and breadcrumbs only with the kitchen on
        needs(() -> Features.enabled("kitchen"), "sorting_tags_match_the_machines",
                "compressor_takes_any_ninefold_recipe"); // brown rice packs into a Rice Bale, the kitchen's
        needs(() -> Features.enabled("lode_pearl"), "lode_pearls_bind_to_a_lodestone_and_stack");
        needs(() -> Features.enabled("lode_pearl"), "lode_pearl_lands_after_its_thrower_has_gone_far_off",
                "lode_pearl_comes_back_to_the_feet_of_a_full_inventory");
        needs(() -> Features.enabled("magnets"), "magnet_does_not_draw_drops_through_lava");
        needs(() -> Features.enabled("sorting"), "sorter_gives_nothing_back_into_a_trash_can",
                "sorter_leaves_a_shulker_box_a_shulker_box_refuses", "sorter_leaves_what_the_next_sorter_keeps_out");
        needs(NookworksStartupConfig::flourBakery, "bread_is_made_of_flour");
        needs(NookworksStartupConfig.EDIBLE_RAW_FOODS, "raw_kelp_sugar_and_mushrooms_can_be_eaten");
        needs(NookworksConfig.TIMBER_ENABLED, "timber_fells_tree", "timber_spares_a_cabin_against_the_tree",
                "timber_spares_a_village_house", "timber_fells_a_tree_by_the_road", "a_tree_grown_by_bone_meal_fells_from_the_bottom",
                "an_old_marked_stump_still_fells", "timber_leaves_decay_fast_but_spare_other_trees",
                "conflicting_mods_stand_our_features_down", "timber_fells_a_huge_fungus", "timber_spares_a_built_stem_wall",
                "timber_a_vined_tree_is_heard_as_a_few_breaks");
        needs(NookworksConfig.FAST_LEAF_DECAY, "timber_leaves_decay_fast_but_spare_other_trees",
                "timber_with_silk_touch_drops_the_leaves", "timber_leaves_can_go_at_once");
        needs(NookworksConfig.TIMBER_ENABLED, "timber_with_silk_touch_drops_the_leaves", "timber_leaves_can_go_at_once",
                "silk_touch_leaves_stop_before_the_axe_breaks");
        needs(NookworksConfig.FAST_LEAF_DECAY, "silk_touch_leaves_stop_before_the_axe_breaks");
        needs(NookworksConfig.TIMBER_ENABLED, "timber_leaves_at_once_take_their_vines_quietly");
        needs(NookworksConfig.FAST_LEAF_DECAY, "timber_leaves_at_once_take_their_vines_quietly");
        needs(NookworksConfig.PROTECT_TOOLS, "silk_touch_leaves_stop_before_the_axe_breaks");
        needs(NookworksConfig.TIMBER_ENABLED, "a_silk_touch_axe_switches_its_leaf_gathering", "a_silk_touch_axe_with_leaf_gathering_off_leaves_the_leaves");
        needs(NookworksConfig.FAST_LEAF_DECAY, "a_silk_touch_axe_switches_its_leaf_gathering", "a_silk_touch_axe_with_leaf_gathering_off_leaves_the_leaves");
        needs(NookworksConfig.VEIN_ENABLED, "vein_mines_connected_ore", "vein_runs_on_into_deepslate", "vein_stops_before_tool_breaks");
        needs(NookworksConfig.PROTECT_TOOLS, "vein_stops_before_tool_breaks");
        needs(NookworksConfig.HAMMER_ENABLED, "hammer_mines_3x3_facing_player", "hammer_spares_unsuitable_blocks",
                "hammer_mines_floor_when_looking_down", "earthmover_sweeps_dirt_and_wood");
        needs(NookworksConfig.WAND_ENABLED, "wand_places_what_the_item_holds", "building_wand_stays_bounded",
                "building_wand_keeps_out_of_a_strict_claim");
        needs(NookworksConfig.WAND_ENABLED, "building_wand_sets_no_double_slab_in_water", "building_wand_places_against_the_row_it_builds_on");
        needs(NookworksConfig.RAW_FOOD_SICKNESS, "raw_chicken_spares_the_creative_and_milk_cures", "raw_chicken_makes_you_ill_later",
                "raw_meat_and_fish_risk_by_kind");
    }

    /** The tests {@code names} try what {@code on} says is on (with whatever else they were given). */
    private static void needs(BooleanSupplier on, String... names) {
        for (String name : names) {
            BooleanSupplier before = NEEDS.get(name);
            NEEDS.put(name, before == null ? on : () -> before.getAsBoolean() && on.getAsBoolean());
        }
    }

    /** Every test that tries something a pack can switch off. Public for tests (each name must be a test). */
    static Set<String> switchableTests() {
        return NEEDS.keySet();
    }

    /** A test that needs longer than the default 100 ticks (e.g. item pipelines at hopper speed). */
    static void test(String name, int maxTicks, Consumer<GameTestHelper> body) {
        TIMEOUTS.put(name, maxTicks);
        test(name, body);
    }

    /**
     * 1.21.1 asks each mod for its tests on this event and builds them in code: the generator below is handed over, and
     * NeoForge calls it (leaving its tests out when -Dneoforge.enabledGameTestNamespaces names other mods only - the
     * namespace of a built test is its structure's, the arena's).
     */
    private static void onRegisterTests(RegisterGameTestsEvent event) {
        try {
            event.register(NookworksGameTests.class.getMethod("tests"));
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Every test registered above as 1.21.1 runs one: its name, a time limit, the arena, required to pass. A test's batch
     * is what 26.3 calls its environment: the tests of a batch run side by side in arenas next to each other, and the
     * batches one after another (in no set order). None of ours sets the time or the weather through it, so a batch is
     * only a name here, as each environment of ours was one with nothing in it.
     */
    @GameTestGenerator
    public static Collection<TestFunction> tests() {
        String defaults = Nookworks.id("default").toString();
        // The spawner tests run in a batch of their own (before or after the rest: the order of batches changes from
        // run to run): a spawner will not spawn while enough of its mob stand within reach of it, and in the shared batch
        // another test's pigs in the next arena along could be counted, so now and then one of them never saw a pig.
        String spawners = Nookworks.id("spawners").toString();
        // Dark Matter's disc reaches seven blocks, well past its own arena: it runs apart, where it can darken nobody else's.
        String dark = Nookworks.id("dark").toString();
        // An experience orb flies to any player within eight blocks, and many tests stand a player in their arena: the
        // pad's orb tests run apart, with nobody near, or now and then the orb went to the next arena's player instead.
        String orbs = Nookworks.id("orbs").toString();
        // -PonlyTests / -PrepeatTests (build.gradle): only some tests, each run again and again, each in a batch of its own
        String only = System.getProperty("nookworks.onlyTests", "");
        List<String> onlyPrefixes = only.isBlank() ? List.of() : List.of(only.split(","));
        int repeats = Math.max(1, Integer.getInteger("nookworks.repeatTests", 1));
        List<TestFunction> out = new ArrayList<>();
        FUNCTIONS.forEach((name, body) -> {
            if (!onlyPrefixes.isEmpty() && onlyPrefixes.stream().noneMatch(name::startsWith)) {
                return;
            }
            if (onlyPrefixes.isEmpty() && dev.nookworks.gametest.fuzz.FuzzTests.wanted() && !name.startsWith(dev.nookworks.gametest.fuzz.FuzzTests.PREFIX)) {
                return; // -Pfuzz runs its scenes and nothing else
            }
            if (name.startsWith(PerfTests.PREFIX) && !PerfTests.wanted()) {
                return; // a benchmark, not a check: only when named (-PonlyTests=perf_)
            }
            if (repeats > 1) {
                for (int i = 0; i < repeats; i++) {
                    String copy = name + "_again_" + i;
                    out.add(function(Nookworks.id(copy).toString(), copy, TIMEOUTS.getOrDefault(name, 100), body));
                }
                return;
            }
            // Where the Dock-a-Daemon Doors stand, and the If, are the whole server's, as are the recipes the recipe choice's
            // test adds for a while: each of their tests runs alone, in a batch of its own. So do those of what another mod
            // refuses: for a moment theirs lets no block of the world be changed.
            boolean own = name.startsWith("daemon_door_") || name.startsWith("if_") || name.startsWith("recipe_choice_")
                    || name.startsWith("refused_")
                    || name.startsWith("xmod_loop_") // (a ring of two mods' cables measures the tick time)
                    || name.startsWith(ClaimModTests.PREFIX) // (a claim covers the chunks round its arena)
                    || name.startsWith(PerfTests.PREFIX) || name.startsWith("fuzz_");
            String batch = own ? Nookworks.id(name).toString()
                    : name.startsWith("spawner_") || name.equals(QuestSupportTests.SPAWNS) ? spawners
                    : name.startsWith("dark_matter_") ? dark
                    : ORB_TESTS.contains(name) ? orbs : defaults;
            out.add(function(batch, name, TIMEOUTS.getOrDefault(name, 100), body));
        });
        return out;
    }

    /**
     * One test as 1.21.1 runs it: in the arena (data/nookworks/structure/arena.nbt), no ticks of setup, required to pass,
     * turned no way, under a roof of barriers (26.3's defaults). 1.21.1 hands the test its own helper; ours, on top of
     * it, is the one the test is written for.
     */
    private static TestFunction function(String batch, String name, int maxTicks, Consumer<GameTestHelper> body) {
        return new TestFunction(batch, name, Nookworks.id("arena").toString(), maxTicks, 0L, true,
                vanilla -> {
                    // PORT: 26.3's runner starts a test only once its arena's entities are loaded; 1.21.1's does not wait
                    // for them, and until they are in it ticks no block entity there. GameTestChunksMixin waits as 26.3
                    // does: should it ever stop doing so, every test that starts too soon says so here
                    ServerLevel level = vanilla.getLevel();
                    boolean in = StructureUtils.getStructureBoundingBox(vanilla.testInfo.getStructureBlockEntity()).intersectingChunks()
                            .allMatch(chunk -> level.areEntitiesLoaded(chunk.toLong()));
                    if (!in) {
                        throw new GameTestAssertException("the test started before its arena's entities were loaded (GameTestChunksMixin)");
                    }
                    body.accept(new GameTestHelper(vanilla.testInfo));
                });
    }

    /** Whether {@code name} is a test of ours (26.3 looked in its TEST_FUNCTION registry). */
    static boolean isTest(String name) {
        return FUNCTIONS.containsKey(name);
    }

    static void check(GameTestHelper helper, boolean condition, String message) {
        if (!condition) {
            throw helper.assertionException(Component.literal(message));
        }
    }

    /**
     * Holds up the server until the light engine has worked out every change made so far in the chunk of {@code pos}, and
     * the light those changes spread. Light is worked out on a thread of its own, started only when the server has time
     * to spare between ticks - which the test server, running its ticks back to back, seldom has: a test waiting for
     * light in ticks alone now and then ran out of them first (Dark Matter's, 2026-10-10: 600 ticks in a fifth of a
     * second, on a busy machine). Starts the work itself; gives up after ten seconds, leaving the test's check to fail.
     */
    static void settleLight(GameTestHelper helper, BlockPos pos) {
        BlockPos at = helper.absolutePos(pos);
        ThreadedLevelLightEngine light = helper.getLevel().getChunkSource().getLightEngine();
        CompletableFuture<?> done = light.waitForPendingTasks(SectionPos.blockToSectionCoord(at.getX()), SectionPos.blockToSectionCoord(at.getZ()));
        long until = System.nanoTime() + 10_000_000_000L;
        while (!done.isDone() && System.nanoTime() < until) {
            light.tryScheduleUpdate();
            LockSupport.parkNanos(200_000L);
        }
    }

    /**
     * Holds up the server until every chunk within {@code radius} chunks of chunk ({@code x}, {@code z}) is generated and
     * loaded in full. Ground never visited is generated on worker threads, in time, not in ticks - and the test server
     * runs its ticks back to back: a test waiting for far ground in ticks alone ran out of them first (the far Lode
     * Pearl's, 2026-10-17: 1200 ticks in under two seconds, while the run's first far chunks were still being made).
     * Only loads them: they stay loaded as long as some ticket of their own keeps them, no longer.
     */
    static void loadChunks(ServerLevel level, int x, int z, int radius) {
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                level.getChunk(x + dx, z + dz);
            }
        }
    }

    /**
     * Waits until {@code condition} holds, for something done off the server thread - entities read from disk, say - so
     * in time as well as ticks: each tick it does not hold yet, the server is held up a further {@code 20 ms}, so the
     * test's timeout gives it seconds of time, not the fraction of a second the test server's back-to-back ticks take
     * (a vine test's 120 ticks ran out before the entities round it had loaded, 2026-10-17).
     */
    static boolean inTime(BooleanSupplier condition) {
        if (condition.getAsBoolean()) {
            return true;
        }
        LockSupport.parkNanos(20_000_000L);
        return false;
    }

    private NookworksGameTests() {}
}

package dev.nookworks.gametest.fuzz;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTestHelper;

/**
 * Small scenes of our blocks, put together at random and played with at random - clicks, breaking, pistons, water,
 * explosions, screens, reloads - with everything there is counted after each step: nothing may be made, nothing may
 * vanish, nothing may throw or log an error, and what is saved and loaded comes back the same. Not in the suite: only
 * with {@code -Pfuzz=SEEDS} (docs/fuzz.md). A seed's scene is the same each time but for the game's own dice.
 */
public final class FuzzTests {
    private FuzzTests() {}

    public static final String PREFIX = "fuzz_";

    /**
     * One kind of scene: the blocks it is built of, the other things the players hold, what may go (fuel) and what may come of
     * itself (stone where lava meets water); {@code powered}, with machines that run and make things of things.
     */
    record Kind(String name, List<String> blocks, List<String> items, Set<String> mayGo, Set<String> mayCome, boolean powered) {
        Kind(String name, List<String> blocks, List<String> items) {
            this(name, blocks, items, Set.of(), Set.of(), false);
        }
    }

    private static final List<String> VANILLA_MOVERS = List.of("minecraft:hopper", "minecraft:chest", "minecraft:barrel", "minecraft:dropper",
            "minecraft:dispenser", "minecraft:piston", "minecraft:sticky_piston", "minecraft:shulker_box", "minecraft:trapped_chest", "minecraft:observer");
    /** What anybody may have about them, in every scene but the control's. */
    static final List<String> HANDY = List.of("wrench", "building_wand", "reinforced_building_wand", "soap", "wool_shears", "magnet", "advanced_magnet",
            "minecraft:shears", "minecraft:stick", "minecraft:cobblestone", "minecraft:diamond", "minecraft:iron_sword", "minecraft:glass_bottle", "minecraft:bundle",
            "minecraft:bucket", "minecraft:paper", "minecraft:string");
    /** The control: vanilla's blocks alone. What this finds is vanilla's way, or the harness's fault. */
    static final String CONTROL = "vanilla";

    private static final List<Kind> KINDS = List.of(
            new Kind(CONTROL, join(VANILLA_MOVERS, List.of("minecraft:oak_shelf", "minecraft:chiseled_bookshelf", "minecraft:decorated_pot", "minecraft:oak_fence")),
                    List.of("minecraft:shears", "minecraft:stick", "minecraft:cobblestone", "minecraft:diamond", "minecraft:bundle", "minecraft:oak_chest_boat",
                            "minecraft:chest_minecart", "minecraft:item_frame", "minecraft:book", "minecraft:lead", "minecraft:iron_sword")),
            new Kind("storage", join(VANILLA_MOVERS, List.of("crate", "iron_storage_barrel", "gold_storage_barrel", "diamond_storage_barrel", "velarium_storage_barrel",
                    "item_sorter", "precision_sorter", "gold_sorter", "magnet_chest", "item_warp_sender", "item_warp_receiver", "horizontal_item_warp_sender",
                    "horizontal_item_warp_receiver", "crate", "iron_storage_barrel", "item_sorter", "minecraft:barrel", "minecraft:barrel")),
                    List.of("iron_storage_upgrade", "iron_storage_upgrade", "gold_storage_upgrade", "diamond_storage_upgrade", "netherite_storage_upgrade", "velarium_storage_upgrade",
                            "gold_sorter_gear", "diamond_sorter_gear", "minecraft:chest_minecart", "minecraft:hopper_minecart", "minecraft:oak_chest_boat", "label")),
            new Kind("rope", List.of("rope", "thin_rope", "hook", "oak_support", "rope", "thin_rope", "minecraft:chest", "minecraft:barrel", "crate", "iron_storage_barrel",
                    "minecraft:oak_fence", "minecraft:lantern", "filament_bulb", "minecraft:iron_chain", "minecraft:hopper", "minecraft:sticky_piston", "minecraft:piston",
                    "wind_chime", "minecraft:shulker_box", "machine_bell", "minecraft:oak_slab"),
                    List.of("thin_chain", "minecraft:oak_chest_boat", "minecraft:oak_boat", "minecraft:chest_minecart", "minecraft:minecart", "minecraft:white_banner",
                            "minecraft:lead", "minecraft:soul_lantern", "minecraft:rail", "minecraft:item_frame", "cut_flower")),
            new Kind("table", List.of("wooden_tray", "plate", "mug", "wine_glass", "bookend", "oak_wall_shelf", "oak_desk", "oak_chair", "oak_stool", "oak_bench",
                    "glazed_flower_pot", "beige_carpet", "floral_rug", "striped_rug", "minecraft:white_carpet", "minecraft:white_bed", "beige_bed",
                    "standing_mirror", "dice", "hanging_planter_green", "hanging_planter_pink", "oil_lamp", "gas_lamp", "sconce", "glazed_flower_pot", "pebbles",
                    "minecraft:hopper", "minecraft:dispenser", "minecraft:piston", "minecraft:sticky_piston", "minecraft:oak_slab", "minecraft:flower_pot"),
                    List.of("cut_flower", "minecraft:poppy", "minecraft:dandelion", "minecraft:book", "minecraft:written_book", "minecraft:enchanted_book", "minecraft:potion",
                            "minecraft:bowl", "beige_cushion", "navy_cushion", "label", "poster", "brass_item_frame", "dark_oak_item_frame", "minecraft:oxeye_daisy",
                            "minecraft:rose_bush", "minecraft:item_frame", "minecraft:honey_bottle", "minecraft:white_dye")),
            new Kind("machines", join(VANILLA_MOVERS, List.of("generator", "crusher", "electric_furnace", "stone_maker", "sifter", "retort", "stirring_tank", "distiller",
                    "electrolytic_cell", "planter", "trading_counter", "spawn_egg_brewer", "printing_press", "repair_box", "compressor", "recycler", "barter_terminal",
                    "iron_pot", "grill", "nukadoko", "hand_quern", "noodle_maker", "rice_polisher", "oil_press", "frying_pan", "electric_stove", "kitchen_tap",
                    "laser", "motor", "drive_wheel", "mercury_tank", "copper_tank", "experience_tank", "copper_pipe", "mercury_pipe", "energy_cable")),
                    List.of("oil_can", "label"), Set.of("nw:trading_counter", "nw:nukadoko", "nw:rice_polisher", "chest", "trapped_chest", "barrel", "nw:crate", "stick"), Set.of(), false), // wood, which the Generator burns
            new Kind("liquids", List.of("copper_tank", "copper_tank", "copper_pipe", "copper_pipe", "valve", "sight_glass", "minecraft:cauldron", "minecraft:cauldron",
                    "mercury_tank", "mercury_tank", "mercury_pipe", "experience_tank", "experience_pipe", "kitchen_tap", "minecraft:dispenser", "minecraft:hopper",
                    "minecraft:piston", "minecraft:sticky_piston", "retort", "stirring_tank", "distiller", "electrolytic_cell", "oil_press", "generator", "diesel_generator"),
                    List.of("minecraft:lava_bucket", "minecraft:water_bucket", "mercury_bucket", "vegetable_oil_bucket", "biodiesel_bucket", "methanol_bucket",
                            "wood_vinegar", "methanol", "vegetable_oil_bottle", "biodiesel_bottle", "experience_bucket", "liquid_experience_bottle", "minecraft:glass_bottle",
                            "minecraft:bucket", "minecraft:lava_bucket", "minecraft:glass_bottle", "minecraft:bucket"),
                    Set.of("liquid lava", "liquid biodiesel", "liquid vegetable_oil", "liquid methanol", "stick"), Set.of("stone", "cobblestone", "obsidian"), false),
            new Kind("experience", List.of("experience_tank", "experience_tank", "experience_pipe", "experience_pipe", "absorption_pad", "absorption_pad", "copper_tank",
                    "copper_pipe", "minecraft:cauldron", "minecraft:dispenser", "minecraft:hopper", "minecraft:piston", "repair_box", "kitchen_tap", "retort"),
                    List.of("experience_bucket", "liquid_experience_bottle", "minecraft:bucket", "minecraft:glass_bottle", "experience_bucket", "minecraft:iron_sword")),
            new Kind("powered", List.of("crusher", "crusher", "electric_furnace", "electric_furnace", "compressor", "compressor", "energy_cable", "energy_cable",
                    "minecraft:hopper", "minecraft:hopper", "minecraft:chest", "minecraft:barrel", "minecraft:dropper", "item_sorter", "crate", "iron_storage_barrel",
                    "minecraft:piston", "minecraft:sticky_piston"),
                    List.of("minecraft:cobblestone", "minecraft:stone", "minecraft:gravel", "minecraft:iron_ingot", "minecraft:iron_nugget", "minecraft:iron_block",
                            "minecraft:raw_iron", "minecraft:coal", "minecraft:coal_block", "minecraft:wheat", "minecraft:hay_block", "minecraft:netherrack"),
                    Set.of(), Set.of(), true));

    private static List<String> join(List<String> a, List<String> b) {
        List<String> all = new ArrayList<>(a);
        all.addAll(b);
        return all;
    }

    public static boolean wanted() {
        return !System.getProperty("nookworks.fuzz", "").isBlank();
    }

    /** Hands the scenes to the suite's registration: {@code add} is {@code NookworksGameTests.test(name, ticks, body)}. */
    public static void register(Adder add) {
        for (Kind kind : KINDS) {
            add.test(PREFIX + kind.name(), 20_000_000, helper -> new FuzzRun(helper, kind).begin());
        }
    }

    @FunctionalInterface
    public interface Adder {
        void test(String name, int maxTicks, Consumer<GameTestHelper> body);
    }
}

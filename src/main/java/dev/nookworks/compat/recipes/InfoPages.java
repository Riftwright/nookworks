package dev.nookworks.compat.recipes;

import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

import dev.nookworks.Decimals;
import dev.nookworks.NookworksConfig;
import dev.nookworks.block.StorageBlock;
import dev.nookworks.compat.jei.CjkLines;
import dev.nookworks.decor.CutFlowers;
import dev.nookworks.feature.Features;
import dev.nookworks.label.LabelItem;
import dev.nookworks.machine.MachineTuning;
import dev.nookworks.registry.GlazedPots;
import dev.nookworks.registry.ModBarter;
import dev.nookworks.registry.ModCooking;
import dev.nookworks.registry.ModCrops;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModKitchen;
import dev.nookworks.registry.ModOil;
import dev.nookworks.registry.ModRecycling;
import dev.nookworks.registry.ModRope;
import dev.nookworks.registry.ModTrading;
import dev.nookworks.registry.ModTravel;
import dev.nookworks.registry.ModVentilation;
import dev.nookworks.registry.ModWoods;
import dev.nookworks.storage.StorageTier;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * The information pages a recipe viewer shows on our things, and on the few of vanilla's our features change. They are kept
 * apart from the viewers' plugins, so a test can read them and see every page is written in both languages.
 */
public final class InfoPages {
    /** Every page as a viewer's list wants it: the stack it goes on, and its text. None on the items of a part switched off. */
    public static void shown(BiConsumer<ItemStack, Component> page) {
        each((item, text) -> {
            if (!Features.enabled(item)) {
                return;
            }
            if (item == ModItems.LABEL.get()) {
                // a label is listed by what it shows (its subtypes): the page goes on the one listed, the creative
                // tab's, since on a blank label - listed nowhere - nobody found it
                page.accept(LabelItem.sample(), text);
            } else if (item == ModItems.CUT_FLOWER.get()) {
                // listed by the flower it was cut from: the page on each of them
                CutFlowers.all().forEach(flower -> page.accept(flower, text));
            } else {
                page.accept(new ItemStack(item), text);
            }
        });
    }

    /**
     * A page's text as a viewer can show it: Japanese and Chinese broken here into lines of {@code width} as {@code measure}
     * measures them ({@link CjkLines}), since no viewer knows where those may break; anything else as it is. A font measures on the
     * render thread alone: a letter not drawn before is drawn into its texture there.
     */
    public static Component fitted(Component text, int width, ToIntFunction<String> measure) {
        String plain = text.getString();
        return CjkLines.needed(plain) ? Component.literal(CjkLines.wrap(plain, width, measure)) : text;
    }

    /** Every page: the item it is shown on, and its text, worded for the parts of the mod that are on. */
    public static void each(BiConsumer<Item, Component> page) {
        each(page, Features::enabled);
    }

    /**
     * Every page, worded for the parts {@code on} says are on (by name, the parts they need counted). A page that names
     * a thing of a part switched off - Soap's Iron Pot, the Electric Furnace's Experience Pipe - reads as its
     * {@code .without_<part>} text instead, and the Spawner's, about nothing but the hammers, is left out with them. {@link
     * #shown} drops the pages on a switched-off part's own items. Public for tests.
     */
    public static void each(BiConsumer<Item, Component> page, Predicate<String> on) {
        info(page, ModItems.IRON_WORKBENCH.get(), "workbench");
        info(page, ModItems.BRASS_WORKBENCH.get(), "workbench");
        info(page, ModItems.LIQUID_EXPERIENCE_BOTTLE.get(), "liquid_experience_bottle");
        if (on.test("liquid_experience")) {
            // the tank and the pad ask for one, vanilla has no recipe for it, and ours was told on our bottle's page alone
            info(page, Items.EXPERIENCE_BOTTLE, "experience_bottle");
        }
        info(page, ModItems.ELECTROLYTIC_CELL.get(), "electrolytic_cell");
        info(page, ModItems.MERCURY_BUCKET.get(), "mercury");
        // where the whole mercury chain starts, which nothing else in the game says: the sulfur caves
        if (on.test("retort")) { // vanilla's things: a page only where the world has what it tells of (the parts list)
            info(page, Items.CINNABAR, "cinnabar");
            info(page, Items.SULFUR, "cinnabar");
        }
        info(page, ModItems.NOOK_DOWSING_ROD.get(), "nook_dowsing_rod");
        info(page, ModItems.WOOL_SHEARS.get(), "wool_shears");
        info(page, ModItems.CAMERA.get(), "camera");
        info(page, ModItems.MERCURY_TANK.get(), "mercury");
        info(page, ModItems.MERCURY_PIPE.get(), "mercury");
        info(page, ModItems.DISTILLER.get(), "distiller");
        info(page, ModItems.DISTILLATION_COLUMN.get(), "distiller");
        info(page, ModItems.CONDENSER.get(), "distiller");
        info(page, ModItems.VELARIUM_NUGGET.get(), "velarium_nugget");
        info(page, ModItems.RED_HOT_VELARIUM_INGOT.get(), "red_hot_velarium_ingot");
        info(page, ModItems.TEMPERED_VELARIUM_INGOT.get(), "tempered_velarium_ingot");
        info(page, ModItems.REINFORCED_ROD.get(), "reinforced_rod");
        info(page, ModItems.BRASS_INGOT.get(), "brass");
        info(page, ModItems.MACHINE_CHASSIS.get(), "machine_chassis");
        info(page, ModItems.CRUSHER.get(), "crusher");
        info(page, ModItems.STIRRING_TANK.get(), "stirring_tank");
        info(page, ModItems.SPAWN_EGG_BREWER.get(), "spawn_egg_brewer");
        info(page, ModItems.MACHINE_BELL.get(), "machine_bell");
        info(page, ModRecycling.COMPRESSOR_ITEM.get(), "compressor");
        info(page, ModRecycling.RECYCLER_ITEM.get(), "recycler");
        info(page, ModRecycling.BALER.get(), "baler");
        info(page, ModRecycling.SCRAP.get(), "scrap");
        ModRecycling.BUILDING_ITEMS.forEach((name, item) -> {
            if (ModRecycling.SCRAP_BALES.containsKey(name) || ModRecycling.CORRUGATED_SHEETS.containsKey(name)) {
                info(page, item.get(), "rusting_scrap");
            }
            if (name.endsWith("corrugated_sheet")) {
                info(page, item.get(), "corrugated_sheet");
            }
        });
        info(page, ModItems.CAUSTIC_SODA.get(), "caustic_soda");
        info(page, ModItems.PRINTING_PRESS.get(), "printing_press");
        info(page, ModItems.LABEL.get(), "label");
        info(page, ModItems.EXPERIENCE_BUCKET.get(), "liquid_experience");
        info(page, ModItems.EXPERIENCE_TANK.get(), "experience_tank"); // the block first, the liquid in it second
        info(page, ModItems.EXPERIENCE_TANK.get(), "liquid_experience");
        info(page, ModItems.EXPERIENCE_PIPE.get(), "experience_pipe");
        info(page, ModItems.EXPERIENCE_PIPE.get(), "liquid_experience");
        info(page, ModItems.ABSORPTION_PAD.get(), "absorption_pad");
        info(page, ModItems.REPAIR_BOX.get(), "repair_box");
        info(page, ModItems.TRASH_CAN.get(), "trash_can");
        info(page, ModItems.WRENCH.get(), "wrench");
        info(page, ModItems.FIREPROOF_COATING.get(), "fireproof_coating");
        info(page, ModItems.CRATE.get(), "crate");
        info(page, ModItems.MAGNET.get(), "magnet");
        info(page, ModItems.ADVANCED_MAGNET.get(), "magnet");
        for (var hammer : List.of(ModItems.STONE_HAMMER, ModItems.COPPER_HAMMER, ModItems.IRON_HAMMER, ModItems.GOLDEN_HAMMER,
                ModItems.DIAMOND_HAMMER, ModItems.NETHERITE_HAMMER, ModItems.VELARIUM_HAMMER)) {
            info(page, hammer.get(), "hammer");
        }
        info(page, ModItems.ENERGY_CABLE.get(), "energy_cable");
        info(page, ModItems.BUILDING_WAND.get(), "building_wand");
        info(page, ModItems.REINFORCED_BUILDING_WAND.get(), "reinforced_building_wand");
        info(page, ModItems.ITEM_SORTER.get(), "item_sorter");
        info(page, ModItems.PRECISION_SORTER.get(), "precision_sorter");
        for (var gear : List.of(ModItems.GOLD_SORTER_GEAR, ModItems.DIAMOND_SORTER_GEAR, ModItems.NETHERITE_SORTER_GEAR, ModItems.VELARIUM_SORTER_GEAR)) {
            info(page, gear.get(), "sorter_gear");
        }
        // The page names the hand-breaking limit, which is a server setting: a viewer may be reading it before the
        // server's copy has arrived, and then the default is the best there is.
        int breakLimit;
        try {
            breakLimit = NookworksConfig.STORAGE_BREAK_LIMIT.getAsInt();
        } catch (IllegalStateException notLoaded) {
            breakLimit = NookworksConfig.STORAGE_BREAK_LIMIT.getDefault();
        }
        for (Item barrel : List.of(ModItems.IRON_STORAGE.get(), ModItems.GOLD_STORAGE.get(), ModItems.DIAMOND_STORAGE.get(),
                ModItems.NETHERITE_STORAGE.get(), ModItems.VELARIUM_STORAGE.get())) {
            // an iron one opens on a barrel's 27 slots: that each holds two stacks was nowhere said (2026-12-14)
            StorageTier tier = ((StorageBlock) ((BlockItem) barrel).getBlock()).tier;
            page.accept(barrel, Component.translatable("jei.nookworks.info.storage_barrel", breakLimit, tier.slots, Decimals.grouped(tier.slotCapacity(1))));
        }

        info(page, ModItems.STONE_MAKER.get(), "stone_maker");
        info(page, ModItems.ELECTRIC_FURNACE.get(), "electric_furnace", on, "liquid_experience");
        info(page, ModItems.GENERATOR.get(), "generator");
        info(page, ModItems.DIESEL_GENERATOR.get(), "diesel_generator");
        info(page, ModItems.CREATIVE_GENERATOR.get(), "creative_generator");
        info(page, ModItems.MOB_BOTTLE.get(), "mob_bottle");
        info(page, ModBarter.BARTER_TERMINAL_ITEM.get(), "barter_terminal");
        info(page, ModTrading.TRADING_COUNTER_ITEM.get(), "trading_counter");
        info(page, ModItems.SPAWNER_LINK_SENDER.get(), "spawner_control");
        info(page, ModItems.SPAWNER_LINK_RECEIVER.get(), "spawner_control");
        info(page, ModItems.SPAWNER_CONTROLLER.get(), "spawner_control");
        if (on.test("hammers")) {
            info(page, Items.SPAWNER, "spawner_pickup"); // a Silk Touch hammer's, and nothing else picks a spawner up
        }
        info(page, ModItems.ELEVATOR.get(), "elevator");
        info(page, ModItems.ITEM_WARP_SENDER.get(), "item_warp");
        info(page, ModItems.ITEM_WARP_RECEIVER.get(), "item_warp");
        info(page, ModItems.HORIZONTAL_ITEM_WARP_SENDER.get(), "horizontal_item_warp");
        info(page, ModItems.HORIZONTAL_ITEM_WARP_RECEIVER.get(), "horizontal_item_warp");
        info(page, ModItems.MAGNET_CHEST.get(), "magnet_chest");
        info(page, ModItems.FERTILE_SOIL.get(), "nourished_soil");
        info(page, ModItems.LASER.get(), "laser");
        info(page, ModItems.PLANTER.get(), "planter");
        info(page, ModItems.DICE.get(), "dice");
        info(page, ModItems.PUNCHING_BAG.get(), "punching_bag");
        info(page, ModItems.PEBBLES.get(), "pebbles"); // that they lie four to a place is not plain from the item
        info(page, GlazedPots.HANGING_GREEN_ITEM.get(), "hanging_planter");
        info(page, GlazedPots.HANGING_PINK_ITEM.get(), "hanging_planter");
        info(page, ModItems.ROPE.get(), "rope");
        info(page, ModItems.THIN_ROPE.get(), "thin_rope");
        info(page, ModRope.THIN_CHAIN.get(), "thin_chain");
        info(page, ModRope.FILAMENT_BULB_ITEM.get(), "filament_bulb");
        info(page, ModRope.HOOK_ITEM.get(), "hook");
        info(page, ModRope.WIND_CHIME.get(), "wind_chime");
        info(page, ModRope.DRIED_FISH.get(), "dried_fish");
        info(page, ModItems.WATER_PUMP.get(), "water_pump");
        info(page, ModItems.NESTED_TIMER.get(), "nested_timer");
        info(page, ModCrops.BROWN_RICE.get(), "rice");
        info(page, ModCrops.RICE_POLISHER_ITEM.get(), "rice_polisher");
        info(page, ModKitchen.HAND_QUERN_ITEM.get(), "hand_quern");
        info(page, ModKitchen.NOODLE_MAKER_ITEM.get(), "noodle_maker");
        info(page, ModKitchen.BREAD_DOUGH.get(), "bread_dough");
        info(page, ModKitchen.WOODEN_TRAY_ITEM.get(), "wooden_tray");
        info(page, ModKitchen.RICE_BALE_ITEM.get(), "rice_bale");
        info(page, ModKitchen.CORN_KERNELS.get(), "corn_kernels");
        info(page, ModKitchen.CORN.get(), "corn");
        info(page, ModKitchen.ONION.get(), "onion");
        info(page, ModVentilation.VENT_FAN_ITEM.get(), "ventilation_fan", on, "barter_terminal");
        info(page, ModVentilation.RANGE_HOOD_ITEM.get(), "range_hood");
        info(page, ModVentilation.DUCT_ITEM.get(), "duct", on, "barter_terminal");
        info(page, ModVentilation.CHIMNEY_ITEM.get(), "chimney");
        info(page, ModVentilation.STONE_BRICK_CHIMNEY_ITEM.get(), "chimney");
        info(page, ModVentilation.NETHER_BRICK_CHIMNEY_ITEM.get(), "chimney");
        info(page, ModVentilation.COBBLESTONE_CHIMNEY_ITEM.get(), "chimney");
        info(page, ModVentilation.BRICK_FLUE_ITEM.get(), "flue");
        info(page, ModVentilation.STONE_BRICK_FLUE_ITEM.get(), "flue");
        info(page, ModVentilation.NETHER_BRICK_FLUE_ITEM.get(), "flue");
        info(page, ModVentilation.COBBLESTONE_FLUE_ITEM.get(), "flue");
        info(page, ModItems.IRON_STORAGE_UPGRADE.get(), "storage_upgrade");
        info(page, ModItems.GOLD_STORAGE_UPGRADE.get(), "storage_upgrade");
        info(page, ModItems.DIAMOND_STORAGE_UPGRADE.get(), "storage_upgrade");
        info(page, ModItems.NETHERITE_STORAGE_UPGRADE.get(), "storage_upgrade");
        info(page, ModItems.VELARIUM_STORAGE_UPGRADE.get(), "storage_upgrade");
        info(page, ModCrops.RICE_BRAN.get(), "rice_bran");
        info(page, ModCooking.GRILL_ITEM.get(), "grill");
        info(page, ModCooking.IRON_POT_ITEM.get(), "iron_pot");
        info(page, ModCooking.FRYING_PAN_ITEM.get(), "frying_pan");
        info(page, ModCooking.NUKADOKO_ITEM.get(), "nukadoko");
        info(page, ModItems.COPPER_PIPE.get(), "copper_pipe");
        info(page, ModItems.SIGHT_GLASS.get(), "sight_glass");
        info(page, ModItems.VALVE.get(), "valve");
        info(page, ModItems.COPPER_TANK.get(), "copper_tank");
        info(page, ModItems.OIL_LAMP.get(), "oil_lamp");
        info(page, ModItems.GAS_LAMP.get(), "gas_lamp");
        info(page, ModItems.BOOKEND.get(), "bookend");
        info(page, ModItems.STANDING_MIRROR.get(), "standing_mirror");
        // books are laid down sneaking, which nothing in the game says (the bottles have their page): the r18 review
        if (on.test("placed_items")) {
            info(page, Items.BOOK, "placed_book");
            info(page, Items.ENCHANTED_BOOK, "placed_book");
            info(page, Items.WRITTEN_BOOK, "placed_book");
            info(page, Items.WRITABLE_BOOK, "placed_book");
        }
        info(page, ModItems.UNLIT_LANTERN.get(), "unlit_lantern");
        info(page, ModItems.UNLIT_SOUL_LANTERN.get(), "unlit_lantern");
        ModItems.UNLIT_COPPER_LANTERNS.values().forEach(lantern -> info(page, lantern.get(), "unlit_lantern"));
        if (on.test("placed_items")) {
            info(page, Items.GLASS_BOTTLE, "placed_bottle");
            info(page, Items.HONEY_BOTTLE, "placed_bottle");
        }
        if (on.test(dev.nookworks.decor.SmallThings.PART)) {
            for (Item item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
                if (item instanceof net.minecraft.world.item.BlockItem block
                        && block.getBlock() instanceof net.minecraft.world.level.block.CandleBlock) {
                    info(page, item, "small_things");
                }
            }
            info(page, Items.SEA_PICKLE, "small_things");
            info(page, Items.TURTLE_EGG, "small_things");
        }
        // a planted flower gives cut flowers to the Fine Shears (2026-12-01), which a flower's own page says: each in
        // the tag, another mod's too; vanilla's by name if the tags are not there yet
        var tagged = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.tags.BlockItemTags.FLOWERS.item());
        // leaves stay leaves and grow back; a bed of petals loses a cluster a cut (decor/CutFlowers): each its own page (r27)
        java.util.function.Consumer<Item> vase = flower -> {
            if (on.test("wool_shears") && on.test("garden")) {
                info(page, flower,
                flower == Items.CHERRY_LEAVES || flower == Items.FLOWERING_AZALEA_LEAVES ? "vase_flower.leaves"
                        : flower == Items.PINK_PETALS || flower == Items.WILDFLOWERS ? "vase_flower.bed" : "vase_flower");
            }
        };
        if (tagged.isPresent() && tagged.get().size() > 0) {
            tagged.get().forEach(flower -> vase.accept(flower.value()));
        } else {
            for (String flower : List.of("dandelion", "golden_dandelion", "poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip",
                    "orange_tulip", "white_tulip", "pink_tulip", "oxeye_daisy", "cornflower", "lily_of_the_valley", "wither_rose",
                    "torchflower", "open_eyeblossom", "closed_eyeblossom", "sunflower", "lilac", "peony", "rose_bush", "pitcher_plant",
                    "flowering_azalea", "flowering_azalea_leaves", "cherry_leaves", "pink_petals", "wildflowers", "chorus_flower",
                    "spore_blossom", "cactus_flower", "mangrove_propagule")) {
                net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.Identifier.withDefaultNamespace(flower))
                        .ifPresent(vase);
            }
        }
        info(page, ModItems.CUT_FLOWER.get(), "cut_flower");
        info(page, ModItems.DEAD_TWIG.get(), "dead_twig");
        info(page, ModCooking.FLOUR.get(), "flour");
        info(page, ModOil.OIL_PRESS_ITEM.get(), "oil_press", on, "kitchen");
        info(page, ModOil.MOTOR_ITEM.get(), "motor");
        info(page, ModOil.DRIVE_WHEEL_ITEM.get(), "drive_wheel");
        info(page, ModOil.SUNFLOWER_SEEDS.get(), "sunflower_seeds");
        info(page, ModCrops.END_SEED.get(), "end_seed");
        info(page, ModOil.OIL_CAN.get(), "oil_can");
        info(page, ModOil.SOAP.get(), "soap", on, "kitchen"); // without the pot, made in the crafting grid
        info(page, ModOil.WOOD_VINEGAR.get(), "wood_vinegar");
        info(page, ModOil.METHANOL.get(), "methanol", on, "kitchen");
        info(page, ModOil.BIODIESEL_BOTTLE.get(), "biodiesel_bottle", on, "kitchen");
        info(page, ModItems.RETORT.get(), "retort"); // what it is for first, the experience it keeps second
        info(page, ModItems.RETORT.get(), "retort_experience", on, "liquid_experience");
        info(page, ModItems.SIFTER.get(), "sifter");
        info(page, ModItems.BRASS_MESH.get(), "brass_mesh");
        info(page, ModItems.LODE_PEARL.get(), "lode_pearl");
        info(page, ModItems.DARK_MATTER.get(), "dark_matter");
        info(page, ModItems.WARP_ANCHOR.get(), "warp_anchor");
        info(page, ModKitchen.PLATE_ITEM.get(), "plate");
        info(page, ModKitchen.PLATED_FRIED_RICE.get(), "plated_dish");
        info(page, ModKitchen.PLATED_STIR_FRIED_VEGETABLES.get(), "plated_dish");
        info(page, ModCooking.ELECTRIC_STOVE_ITEM.get(), "electric_stove");
        info(page, ModCooking.KITCHEN_TAP_ITEM.get(), "kitchen_tap");
        info(page, ModItems.WINE_GLASS.get(), "tableware");
        info(page, ModItems.MUG.get(), "tableware");
        info(page, ModTravel.DAEMON_DOOR_ITEM.get(), "daemon_door");
        info(page, ModTravel.DAEMON_PANEL_ITEM.get(), "daemon_door");
        info(page, ModTravel.IF_MIRROR_ITEM.get(), "if_mirror");
        info(page, ModItems.CHARRED_LUMP.get(), "charred_lump");
        if (on.test("wool_shears")) {
            info(page, Items.VINE, "vine");
        }
        info(page, ModWoods.RARE_SEED.get(), "rare_seed");
        // the log and the leaves have no recipe, and nothing on them named the seed they are grown from
        info(page, ModWoods.DAWNWOOD_LOG.get().asItem(), "dawnwood");
        info(page, ModWoods.DAWNWOOD_LEAVES.get().asItem(), "dawnwood");
        info(page, ModWoods.STRIPPED_DAWNWOOD_LOG.get().asItem(), "dawnwood");
        ModWoods.SUPPORT_ITEMS.values().forEach(support -> info(page, support.get(), "support"));
        ModWoods.CHAIR_ITEMS.values().forEach(chair -> info(page, chair.get(), "chair"));
        ModWoods.STOOL_ITEMS.values().forEach(stool -> info(page, stool.get(), "stool"));
        ModWoods.BENCH_ITEMS.values().forEach(bench -> info(page, bench.get(), "bench"));
        ModWoods.WALL_SHELF_ITEMS.values().forEach(shelf -> info(page, shelf.get(), "wall_shelf"));
        ModWoods.DESK_ITEMS.values().forEach(desk -> info(page, desk.get(), "desk"));
    }

    private static void info(BiConsumer<Item, Component> page, Item item, String key) {
        info(page, item, key, key);
    }

    /** The page {@code key}, which names a thing of {@code part}: with that part off, in its words for that. */
    private static void info(BiConsumer<Item, Component> page, Item item, String key, Predicate<String> on, String part) {
        info(page, item, key, on.test(part) ? key : key + ".without_" + part);
    }

    /** The page {@code key}, in the words of {@code wording} (its own, or those for a part switched off). */
    private static void info(BiConsumer<Item, Component> page, Item item, String key, String wording) {
        Component text = Component.translatable("jei.nookworks.info." + wording);
        if (TUNED_PAGES.contains(key) && MachineTuning.tuned()) {
            // the page's figures are the defaults: a server that sets them otherwise says by how much
            text = text.copy().append("\n\n").append(Component.translatable("jei.nookworks.info.tuned",
                    factor(NookworksConfig.MACHINE_ENERGY), factor(NookworksConfig.MACHINE_TIME),
                    factor(NookworksConfig.GENERATOR_OUTPUT)));
        }
        page.accept(item, text);
    }

    /** The pages that give a machine's power or pace in figures. */
    private static final Set<String> TUNED_PAGES = Set.of("stone_maker", "generator", "diesel_generator", "laser", "planter",
            "electric_furnace", "electrolytic_cell", "water_pump", "motor", "drive_wheel", "spawner_control", "compressor", "recycler",
            "crusher", "stirring_tank", "retort");

    private static Component factor(ModConfigSpec.DoubleValue value) {
        return Decimals.of(MachineTuning.factor(value), 3);
    }

    private InfoPages() {}
}

package dev.nookworks.client;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.nookworks.NookworksConfig;
import dev.nookworks.NookworksStartupConfig;
import dev.nookworks.feature.Features;
import dev.nookworks.client.settings.SettingsModel.Entry;
import dev.nookworks.client.settings.SettingsModel.Group;
import dev.nookworks.client.settings.SettingsModel.Header;
import dev.nookworks.client.settings.SettingsModel.Link;
import dev.nookworks.client.settings.SettingsModel.Opt;
import dev.nookworks.client.settings.SettingsModel.Scope;
import dev.nookworks.client.settings.SettingsModel.Unit;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * What the mod's settings screen ({@code client.gui.NookworksConfigScreen}) shows, kept apart from the screen so the
 * GameTests can read it on a server: every setting of the three configs in its group ({@link
 * dev.nookworks.client.settings.SettingsModel}), and the pictures some explanations have.
 */
public final class SettingsGroups {
    private SettingsGroups() {}

    private static Header head(String key, @Nullable String icon) {
        return new Header(key, icon);
    }

    private static Opt world(ModConfigSpec.ConfigValue<?> value) {
        return new Opt(value, NookworksConfig.SPEC, Scope.WORLD, null, Unit.PLAIN);
    }

    private static Opt world(ModConfigSpec.ConfigValue<?> value, Unit unit) {
        return new Opt(value, NookworksConfig.SPEC, Scope.WORLD, null, unit);
    }

    private static Opt world(ModConfigSpec.ConfigValue<?> value, @Nullable String icon, Unit unit) {
        return new Opt(value, NookworksConfig.SPEC, Scope.WORLD, icon, unit);
    }

    private static Opt client(ModConfigSpec.ConfigValue<?> value) {
        return new Opt(value, NookworksClientConfig.SPEC, Scope.CLIENT, null, Unit.PLAIN);
    }

    private static Opt client(ModConfigSpec.ConfigValue<?> value, Unit unit) {
        return new Opt(value, NookworksClientConfig.SPEC, Scope.CLIENT, null, unit);
    }

    private static Opt startup(ModConfigSpec.ConfigValue<?> value, @Nullable String icon) {
        return new Opt(value, NookworksStartupConfig.SPEC, Scope.STARTUP, icon, Unit.PLAIN);
    }

    /**
     * The settings whose explanation has a picture, where words alone leave it unclear (the user, 2026-11-22: 「説明だから、
     * 文字だけだと分かりにくいところに写真入れた方がいいんじゃない？」): a shot from the game in textures/gui/settings/NAME.png,
     * or, where the picture has words in it, "@NAME", drawn by the settings screen in the player's language.
     */
    public static final java.util.Map<String, String> PICTURES = java.util.Map.ofEntries(
            java.util.Map.entry("nookworks.configuration.hammer.enabled", "hammer_3x3"),
            java.util.Map.entry("nookworks.configuration.hammer.activation", "hammer_3x3"),
            java.util.Map.entry("nookworks.configuration.buildingWand.enabled", "building_wand"),
            java.util.Map.entry("nookworks.configuration.squint.hand", "squint_hand"),
            java.util.Map.entry("nookworks.configuration.hubStone.flow", "hub_stone_flow"),
            java.util.Map.entry("nookworks.configuration.chestSortAllowed", "@chest_sort"),
            java.util.Map.entry("nookworks.configuration.inventory.chestSort", "@chest_sort"),
            java.util.Map.entry("nookworks.configuration.inventory.chestSortOrder", "@chest_sort"),
            java.util.Map.entry("nookworks.configuration.inventory.chestSortReversed", "@chest_sort"),
            java.util.Map.entry("nookworks.configuration.worldMenu", "@world_menu"));

    /** The parts whose explanation says more than the line on what they are: what goes with them, or stays without. */
    public static final java.util.Set<String> MORE = java.util.Set.of("kitchen", "magnets", "hammers", "mob_bottle", "liquid_experience",
            "printing", "if_world", "velarium", "recycling", "carpet_underlay");

    /** What a part is, in a line; where it is worth knowing what goes with it, its start-up setting's words, which say both. */
    public static Component partNote(String part) {
        return Component.translatable(MORE.contains(part) ? PART_KEY + part + ".tooltip" : "nookworks.world_features." + part);
    }

    /** A part's start-up setting's name, before the part's own. */
    public static final String PART_KEY = "nookworks.configuration.features.";

    /** The row that opens this world's own choice of parts (the server's to give). */
    public static final String WORLD_PARTS = "nookworks.settings.world_parts";

    private static final String C = "nookworks.configuration.";
    private static final String H = "nookworks.settings.header.";

    /** Every group, in the order shown; a setting not in one would not be on this screen (NeoForge's list has it). */
    public static List<Group> groups() {
        List<Group> groups = new ArrayList<>();
        groups.add(new Group("mining", "nookworks:iron_hammer", List.of(
                head(C + "timber", "minecraft:iron_axe"),
                world(NookworksConfig.TIMBER_ENABLED),
                world(NookworksConfig.TIMBER_ACTIVATION),
                world(NookworksConfig.TIMBER_MAX_BLOCKS),
                world(NookworksConfig.FAST_LEAF_DECAY),
                world(NookworksConfig.INSTANT_LEAF_DECAY),
                head(C + "veinMining", "minecraft:iron_pickaxe"),
                world(NookworksConfig.VEIN_ENABLED),
                world(NookworksConfig.VEIN_ACTIVATION),
                world(NookworksConfig.VEIN_MAX_BLOCKS),
                head(C + "hammer", "nookworks:iron_hammer"),
                world(NookworksConfig.HAMMER_ENABLED),
                world(NookworksConfig.HAMMER_ACTIVATION),
                head(H + "all_three", "minecraft:anvil"),
                world(NookworksConfig.PROTECT_TOOLS))));
        groups.add(new Group("tools", "nookworks:magnet", List.of(
                head(C + "magnet", "nookworks:magnet"),
                world(NookworksConfig.MAGNET_ENABLED),
                head(C + "buildingWand", "nookworks:building_wand"),
                world(NookworksConfig.WAND_ENABLED),
                head("item.nookworks.camera", "nookworks:camera"),
                world(NookworksConfig.PLAYER_PHOTOS),
                head(H + "squint", "minecraft:spyglass"),
                client(NookworksClientConfig.SQUINT_ZOOM, Unit.TIMES),
                client(NookworksClientConfig.SQUINT_HAND))));
        groups.add(new Group("machines", "nookworks:generator", List.of(
                head(C + "machines", "nookworks:machine_chassis"),
                world(NookworksConfig.MACHINE_ENERGY, Unit.TIMES),
                world(NookworksConfig.MACHINE_TIME, Unit.TIMES),
                world(NookworksConfig.GENERATOR_OUTPUT, Unit.TIMES),
                world(NookworksConfig.MACHINE_VIBRATIONS),
                head("block.nookworks.sifter", "nookworks:sifter"),
                world(NookworksConfig.SIFTER_TICKS, Unit.TICKS),
                head(H + "reach", "nookworks:elevator"),
                world(NookworksConfig.ENERGY_CABLE_REACH, "nookworks:energy_cable", Unit.PLAIN),
                world(NookworksConfig.ELEVATOR_RANGE, "nookworks:elevator", Unit.BLOCKS),
                world(NookworksConfig.ITEM_WARP_RANGE, "nookworks:item_warp_sender", Unit.BLOCKS))));
        groups.add(new Group("food", "nookworks:iron_pot", List.of(
                world(NookworksConfig.RAW_FOOD_SICKNESS, "minecraft:chicken", Unit.PLAIN),
                world(NookworksConfig.CAMPFIRES_PLACED_UNLIT, "minecraft:campfire", Unit.PLAIN),
                startup(NookworksStartupConfig.FLOUR_BAKERY, "nookworks:flour"),
                startup(NookworksStartupConfig.WHEAT_BREAD, "minecraft:bread"),
                startup(NookworksStartupConfig.EDIBLE_RAW_FOODS, "minecraft:dried_kelp"))));
        groups.add(new Group("storage", "nookworks:iron_storage_barrel", List.of(
                head(H + "chest_sort", "minecraft:chest"),
                world(NookworksConfig.CHEST_SORT_ALLOWED),
                client(NookworksClientConfig.CHEST_SORT),
                client(NookworksClientConfig.CHEST_SORT_ORDER),
                client(NookworksClientConfig.CHEST_SORT_REVERSED),
                head(H + "storage_barrel", "nookworks:iron_storage_barrel"),
                world(NookworksConfig.STORAGE_BREAK_LIMIT, Unit.STACKS),
                head(H + "inventory", "minecraft:hopper"),
                client(NookworksClientConfig.WHEEL_TRANSFER),
                client(NookworksClientConfig.INVERT_WHEEL),
                client(NookworksClientConfig.SHIFT_DRAG),
                head(H + "recipes", "minecraft:crafting_table"),
                world(NookworksConfig.RECIPE_CHOICE),
                client(NookworksClientConfig.ENGLISH_SEARCH))));
        groups.add(new Group("sound_look", "nookworks:machine_bell", List.of(
                head(H + "machine_sounds", "nookworks:machine_bell"),
                client(NookworksClientConfig.MACHINE_SOUND_VOLUME, Unit.PERCENT),
                client(NookworksClientConfig.MACHINE_SOUND_FREQUENCY, Unit.PERCENT),
                client(NookworksClientConfig.MACHINE_STOP_CUE),
                head(H + "looks", "nookworks:standing_mirror"),
                client(NookworksClientConfig.MIRROR_PACK_LIGHT),
                client(NookworksClientConfig.HUB_STONE_FLOW))));
        groups.add(new Group("world", "minecraft:filled_map", List.of(
                world(NookworksConfig.TRADER_VILLAGE_MAP_CHANCE, "minecraft:filled_map", Unit.CHANCE),
                head("item.nookworks.end_seed", "nookworks:end_seed"),
                world(NookworksConfig.END_SEED_MOD_FLOWERS),
                world(NookworksConfig.END_SEED_LEFT_OUT_MODS),
                head(H + "new_worlds", "minecraft:grass_block"),
                startup(NookworksStartupConfig.WORLD_MENU, null))));
        groups.add(new Group("other_mods", "nookworks:wrench", List.of(
                head(C + "timber", "minecraft:iron_axe"),
                world(NookworksConfig.TIMBER_STAND_DOWN),
                world(NookworksConfig.TIMBER_CONFLICTS),
                head(C + "veinMining", "minecraft:iron_pickaxe"),
                world(NookworksConfig.VEIN_STAND_DOWN),
                world(NookworksConfig.VEIN_CONFLICTS),
                head(C + "hammer", "nookworks:iron_hammer"),
                world(NookworksConfig.HAMMER_STAND_DOWN),
                world(NookworksConfig.HAMMER_CONFLICTS),
                head(C + "magnet", "nookworks:magnet"),
                world(NookworksConfig.MAGNET_STAND_DOWN),
                world(NookworksConfig.MAGNET_CONFLICTS),
                head(C + "buildingWand", "nookworks:building_wand"),
                world(NookworksConfig.WAND_STAND_DOWN),
                world(NookworksConfig.WAND_CONFLICTS))));
        // the parts a pack switches off for every world, in the parts list's groups, each with the first of its items
        List<Entry> parts = new ArrayList<>();
        parts.add(new Link(WORLD_PARTS, "minecraft:grass_block")); // this world's own choice first: what most come here for
        Features.GROUPS.forEach((group, members) -> {
            parts.add(head("nookworks.world_features.group." + group, null));
            for (String part : members) {
                ModConfigSpec.BooleanValue value = NookworksStartupConfig.feature(part);
                List<net.minecraft.resources.ResourceLocation> items = Features.PARTS.getOrDefault(part, List.of());
                if (value != null) {
                    parts.add(startup(value, items.isEmpty() ? null : items.getFirst().toString()));
                }
            }
        });
        groups.add(new Group("parts", "nookworks:machine_chassis", parts, true));
        return groups;
    }
}

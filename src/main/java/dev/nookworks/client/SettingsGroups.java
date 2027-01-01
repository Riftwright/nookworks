package dev.nookworks.client;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

import org.jspecify.annotations.Nullable;

import dev.nookworks.NookworksConfig;
import dev.nookworks.NookworksStartupConfig;
import dev.nookworks.feature.Features;
import dev.nookworks.client.settings.SettingsModel.Entry;
import dev.nookworks.client.settings.SettingsModel.Group;
import dev.nookworks.client.settings.SettingsModel.Header;
import dev.nookworks.client.settings.SettingsModel.Opt;
import dev.nookworks.client.settings.SettingsModel.Scope;
import dev.nookworks.client.settings.SettingsModel.Unit;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * What the settings screens show, kept apart from the screens so the GameTests can read it on a server: every setting of
 * the three configs in its group ({@link dev.nookworks.client.settings.SettingsModel}), and the pictures some explanations
 * have. A world's own settings are on its screen ({@link #worldGroups}, {@code client.gui.WorldSettingsScreen}), the
 * player's own and the start-up ones on the mod's ({@link #modGroups}, {@code client.gui.NookworksConfigScreen}): the user,
 * 2026-12-17 (DECISIONS, "Each world its own settings, and a lock").
 */
public final class SettingsGroups {
    private SettingsGroups() {}

    /** How a heading's switch over a list's rows shows: on, and partly on (some rows on, some not). */
    public record Heading(boolean on, boolean partly) {}

    /**
     * The switch over rows {@code ids}: on when each row that may be switched ({@code switchable}) is on; partly on when
     * some of them are. With none that may be (a locked world, one only looked at), it shows what every row shows: it
     * showed "on" over a locked world with everything off (CLI review 2026-12-17, 2).
     */
    public static Heading heading(List<String> ids, Predicate<String> switchable,
            Predicate<String> on) {
        List<String> judged = ids.stream().filter(switchable).toList();
        if (judged.isEmpty()) {
            judged = ids;
        }
        boolean whole = !judged.isEmpty() && judged.stream().allMatch(on);
        return new Heading(whole, !whole && judged.stream().anyMatch(on));
    }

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
        return Component.translatable(MORE.contains(part) ? PART_KEY + part + ".tooltip" : "nookworks.world_features." + part,
                Component.keybind("key.nookworks.squint")); // Squint's names its key, as the player has it
    }

    /**
     * The things of part {@code part}, by id: its items, and those of no part that cannot be had without it (the Camera's
     * photos are seen only printed). None for a switch that is a setting.
     */
    public static List<Identifier> things(String part) {
        List<Identifier> things = new ArrayList<>(Features.PARTS.getOrDefault(part, List.of()));
        Features.NEEDS.forEach((id, needs) -> {
            if (id.contains(":") && needs.contains(part) && Features.PARTS.values().stream().noneMatch(items -> items.contains(Identifier.parse(id)))) {
                things.add(Identifier.parse(id));
            }
        });
        return things;
    }

    private static String nameOf(Identifier item) {
        // by its key: out of a world an item has no components yet, and its name is one of them
        return BuiltInRegistries.ITEM.getOptional(item).map(i -> Component.translatable(i.getDescriptionId()).getString()).orElse("");
    }

    /** Whether each word of {@code wanted}, a search in small letters, is in {@code words}. */
    public static boolean allIn(String words, String wanted) {
        String all = words.toLowerCase(Locale.ROOT);
        for (String word : wanted.split("[\\s\\u3000]+")) {
            if (!all.contains(word)) {
                return false;
            }
        }
        return true;
    }

    /** The first of part {@code part}'s things whose own name a search for {@code wanted} (small letters) finds, or null. */
    public static @Nullable Identifier thing(String part, String wanted) {
        for (Identifier thing : things(part)) {
            if (allIn(nameOf(thing), wanted)) {
                return thing;
            }
        }
        return null;
    }

    /** The names of part {@code part}'s things, a line each. */
    public static String thingNames(String part) {
        return String.join("\n", things(part).stream().map(SettingsGroups::nameOf).toList());
    }

    /**
     * The features (rows of the features list) a setting saying only how something works is about: with all of them off in
     * a world it does nothing there. Empty for one of no feature, or of too many to name (what all the machines share).
     */
    public static List<String> featuresOf(Opt opt) {
        return FEATURES.getOrDefault(opt.value(), List.of());
    }

    private static final Map<ModConfigSpec.ConfigValue<?>, List<String>> FEATURES = new IdentityHashMap<>();

    private static void of(List<String> features, ModConfigSpec.ConfigValue<?>... settings) {
        for (ModConfigSpec.ConfigValue<?> setting : settings) {
            FEATURES.put(setting, features);
        }
    }

    static {
        of(List.of("timber"), NookworksConfig.TIMBER_ACTIVATION, NookworksConfig.TIMBER_STAND_DOWN, NookworksConfig.TIMBER_CONFLICTS);
        of(List.of("timber", "laser"), NookworksConfig.TIMBER_MAX_BLOCKS, NookworksConfig.FAST_LEAF_DECAY,
                NookworksConfig.INSTANT_LEAF_DECAY); // the Laser's trees too
        of(List.of("vein_mining"), NookworksConfig.VEIN_ACTIVATION, NookworksConfig.VEIN_MAX_BLOCKS, NookworksConfig.VEIN_STAND_DOWN,
                NookworksConfig.VEIN_CONFLICTS);
        of(List.of("hammers"), NookworksConfig.HAMMER_ACTIVATION, NookworksConfig.HAMMER_STAND_DOWN, NookworksConfig.HAMMER_CONFLICTS);
        of(List.of("timber", "vein_mining", "hammers"), NookworksConfig.PROTECT_TOOLS);
        of(List.of("magnets"), NookworksConfig.MAGNET_STAND_DOWN, NookworksConfig.MAGNET_CONFLICTS);
        of(List.of("building_wand"), NookworksConfig.WAND_STAND_DOWN, NookworksConfig.WAND_CONFLICTS);
        of(List.of("squint"), NookworksClientConfig.SQUINT_ZOOM, NookworksClientConfig.SQUINT_HAND);
        of(List.of("machine_chassis"), NookworksConfig.ENERGY_CABLE_REACH); // the cable is of that part
        of(List.of("generators"), NookworksConfig.GENERATOR_OUTPUT);
        of(List.of("sifter"), NookworksConfig.SIFTER_TICKS);
        of(List.of("elevator"), NookworksConfig.ELEVATOR_RANGE);
        of(List.of("warps"), NookworksConfig.ITEM_WARP_RANGE);
        of(List.of("storage"), NookworksConfig.STORAGE_BREAK_LIMIT);
        of(List.of("village_map"), NookworksConfig.TRADER_VILLAGE_MAP_CHANCE);
        of(List.of("chest_sort"), NookworksClientConfig.CHEST_SORT, NookworksClientConfig.CHEST_SORT_ORDER, NookworksClientConfig.CHEST_SORT_REVERSED);
        of(List.of("inventory_tweaks"), NookworksClientConfig.WHEEL_TRANSFER, NookworksClientConfig.INVERT_WHEEL, NookworksClientConfig.SHIFT_DRAG);
        of(List.of("trinkets"), NookworksClientConfig.MIRROR_PACK_LIGHT); // the Standing Mirror
        of(List.of("punching_bag"), NookworksClientConfig.PUNCHING_BAG_NUMBERS);
        of(List.of("redstone"), NookworksClientConfig.HUB_STONE_FLOW);
        of(List.of("kitchen"), NookworksStartupConfig.FLOUR_BAKERY);
        of(List.of("raw_foods"), NookworksStartupConfig.EDIBLE_RAW_FOODS);
    }

    /** "%s is off in this world", for a setting whose features are all off there ({@code on} says which are on); null for any other. */
    public static @Nullable Component featureOff(Opt opt, Predicate<String> on) {
        List<String> features = featuresOf(opt);
        return features.isEmpty() || features.stream().anyMatch(on) ? null
                : Component.translatable("nookworks.settings.world_parts.feature_off", names(features));
    }

    /** The names of {@code features}, one after another. */
    public static Component names(List<String> features) {
        MutableComponent names = Component.translatable(PART_KEY + features.getFirst());
        for (int i = 1; i < features.size(); i++) {
            names.append(Component.translatable("nookworks.list.separator")).append(Component.translatable(PART_KEY + features.get(i)));
        }
        return names;
    }

    /** A part's start-up setting's name, before the part's own. */
    public static final String PART_KEY = "nookworks.configuration.features.";

    private static final String C = "nookworks.configuration.";
    private static final String H = "nookworks.settings.header.";

    /** The mod's settings screen: the player's own settings and the start-up ones, by what they are about. */
    public static List<Group> modGroups() {
        return only(scope -> scope != Scope.WORLD);
    }

    /**
     * A world's screen of settings: its own, by what they are about (its features come first, drawn by that screen), but
     * the on/offs that are rows of its features list ({@link Features#SWITCHES}, {@link Features#PART_SETTINGS}): the
     * settings say only how a thing works (the user, 2026-12-17).
     */
    public static List<Group> worldGroups() {
        java.util.Set<String> switched = new java.util.HashSet<>(Features.PART_SETTINGS.values());
        Features.SWITCHES.values().forEach(s -> switched.add(s.setting()));
        return only(scope -> scope == Scope.WORLD, opt -> !switched.contains(String.join(".", opt.value().getPath())));
    }

    /** The groups with only the settings of the scopes {@code kept}: a heading with none of them under it goes, and a group with none. */
    private static List<Group> only(Predicate<Scope> kept) {
        return only(kept, opt -> true);
    }

    private static List<Group> only(Predicate<Scope> kept, Predicate<Opt> shown) {
        List<Group> out = new ArrayList<>();
        for (Group group : all()) {
            List<Entry> entries = new ArrayList<>();
            Header header = null;
            for (Entry entry : group.entries()) {
                if (entry instanceof Header h) {
                    header = h;
                } else if (!(entry instanceof Opt opt) || kept.test(opt.scope()) && shown.test(opt)) {
                    if (header != null) {
                        entries.add(header);
                        header = null;
                    }
                    entries.add(entry);
                }
            }
            if (!entries.isEmpty()) {
                // a group whose first rows went shows what it has left: the picture of its first heading there (the tools, Squint alone)
                String icon = entries.getFirst() != group.entries().getFirst() && entries.getFirst() instanceof Header h && h.icon() != null
                        ? h.icon() : group.icon();
                out.add(new Group(group.id(), icon, entries, group.columns()));
            }
        }
        return out;
    }

    /** Every group, in the order shown, the world's settings and the player's side by side; a setting in none is on no screen (NeoForge's list has it). */
    private static List<Group> all() {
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
                head(H + "frames", "minecraft:item_frame"),
                client(NookworksClientConfig.OPEN_BEHIND_FRAMES),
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
                head(H + "music", "minecraft:jukebox"),
                client(NookworksClientConfig.JUKEBOX_FADES_MUSIC),
                head(H + "looks", "nookworks:standing_mirror"),
                client(NookworksClientConfig.MAP_LIGHT),
                client(NookworksClientConfig.MIRROR_PACK_LIGHT),
                client(NookworksClientConfig.HUB_STONE_FLOW),
                client(NookworksClientConfig.CHRISTMAS_CHESTS),
                client(NookworksClientConfig.PUNCHING_BAG_NUMBERS))));
        groups.add(new Group("world", "minecraft:filled_map", List.of(
                world(NookworksConfig.TRADER_VILLAGE_MAP_CHANCE, "minecraft:filled_map", Unit.CHANCE),
                world(NookworksConfig.FAR_MAP_DOTS, "minecraft:map", Unit.PLAIN),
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
        Features.GROUPS.forEach((group, members) -> {
            parts.add(head("nookworks.world_features.group." + group, null));
            for (String part : members) {
                ModConfigSpec.BooleanValue value = NookworksStartupConfig.feature(part);
                if (value != null) {
                    parts.add(startup(value, Features.icon(part)));
                }
            }
        });
        groups.add(new Group("parts", "nookworks:machine_chassis", parts, true));
        return groups;
    }
}

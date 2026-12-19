package dev.nookworks;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import dev.nookworks.feature.Features;
import dev.nookworks.feature.PartGraph;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Settings read once, as the game starts ({@code nookworks-startup.toml}): what they change is fixed then - what an
 * item is (whether it can be eaten) and which recipes load - so they cannot follow the world's settings. A server and
 * its players should have the same. The parts of the mod ({@code [features]}) are the modpack's say over every world: a
 * world can leave out more of them when it is made ({@link dev.nookworks.feature.WorldFeatures}), never bring back one
 * switched off here.
 */
public final class NookworksStartupConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue FLOUR_BAKERY;
    /**
     * Vanilla's bread from three wheat kept beside the bakery's dough (the user, 2026-11-12: two things in one setting -
     * the vanilla recipe kept or taken, and another way to make it - 「パンだけは小麦3つでも作れるのがデフォルトの方がいい」).
     */
    public static final ModConfigSpec.BooleanValue WHEAT_BREAD;
    public static final ModConfigSpec.BooleanValue EDIBLE_RAW_FOODS;
    /** Whether each new world chooses its parts on the Create World screen ({@link dev.nookworks.feature.WorldFeatures}). */
    public static final ModConfigSpec.BooleanValue WORLD_MENU;
    /** Each part of the mod a pack can switch off ({@link dev.nookworks.feature.Features}), by its name. */
    private static final Map<String, ModConfigSpec.BooleanValue> FEATURES = new LinkedHashMap<>();
    /** Items of ours had whatever the parts off take with them ({@link dev.nookworks.feature.PartGraph}). */
    private static final ModConfigSpec.ConfigValue<List<? extends String>> KEEP_ITEMS;

    // PORT: on 1.21.1 Nookworks is a guest in other mods' packs (the owner, 2026-11-17: having it installed never makes
    // the game less convenient for someone who came for another mod): what changes vanilla play for everyone - the
    // flour bakery, raw foods made edible - is off until a pack or a player turns it on. 26.3 has them on. The test
    // run keeps 26.3's defaults (-Dnookworks.defaults26, set by build.gradle), so every test tries the features.
    private static final boolean AS_26 = Boolean.getBoolean("nookworks.defaults26");

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        FLOUR_BAKERY = builder.comment("Cookies, cake and pumpkin pie are made of flour, as they are, and bread from dough that is left",
                "to rise and then baked. Off, the vanilla recipes from wheat are there too, the flour ones beside them as",
                "another way (and bread dough stays).")
                .translation("nookworks.configuration.flourBakery").gameRestart().define("flourBakery", AS_26);
        WHEAT_BREAD = builder.comment("Bread can also be made the vanilla way, from three wheat, beside the bakery's dough. Off, with the",
                "flour bakery on, bread comes from dough only.")
                .translation("nookworks.configuration.wheatBread").gameRestart().define("wheatBread", true);
        EDIBLE_RAW_FOODS = builder.comment("Things that can be eaten raw can be: kelp, sugar cane, sugar, salt, short grass, mushrooms",
                "and fungi (the red ones are poisonous), honeycomb, cocoa beans.")
                .translation("nookworks.configuration.edibleRawFoods").gameRestart().define("edibleRawFoods", AS_26);
        WORLD_MENU = builder.comment("Each new world chooses which parts below it has, on its settings screen (the Create World screen's",
                "More tab: Nookworks: This World's Settings), and can be locked there as the difficulty can; its choice is kept in",
                "the world's folder (serverconfig/nookworks-features.json). In a world, its owner or an operator can change it",
                "from the mod's settings, for the next time it opens; or edit the file with the world closed. A part switched off",
                "below is off in every world, and not offered. Off, every world has the parts below alone and none is locked,",
                "but for one locked before, which keeps its own choice and lock. A dedicated server has no lock.")
                .translation("nookworks.configuration.worldMenu").gameRestart().define("worldMenu", true);
        builder.comment("Parts of the mod a modpack can switch off, in every world (a world can leave out more when it is made:",
                "worldMenu above). Off, a part's items are made by no recipe, sit in no creative tab, are hidden in JEI and come",
                "out of no sifting or trade, and its advancements are gone; what a world already holds stays and works. The",
                "kitchen off takes the flour bakery with it (vanilla's bread, cake, cookies and pie stay).")
                .translation("nookworks.configuration.features").push("features");
        Map<String, String> english = english();
        for (String part : Features.PARTS.keySet()) {
            String tooltip = english.get("nookworks.configuration.features." + part + ".tooltip");
            if (tooltip != null) { // a pack's author reads the file: printing = true says nothing of the posters it takes
                builder.comment(tooltip);
            }
            FEATURES.put(part, builder.translation("nookworks.configuration.features." + part).gameRestart().define(part, true));
        }
        KEEP_ITEMS = builder.comment("Items of Nookworks kept whatever the parts switched off take with them: for a pack whose other mods or",
                        "data packs make them another way (brass from another mod's machine, with the Sealed Retort off). By id, as",
                        "\"nookworks:brass_ingot\"; what is made from them comes back too.")
                .translation("nookworks.configuration.features.keepItems").gameRestart()
                .defineListAllowEmpty("keepItems", List.of(), () -> "nookworks:",
                        o -> o instanceof String s && s.startsWith("nookworks:") && s.length() <= 128);
        builder.pop();
        SPEC = builder.build();
    }

    /**
     * Reads every value once, as the game starts: each keeps what the file said then until the next start, a change on
     * the settings screen saved for it but not taken up (they are built with {@code gameRestart()}). r27: they were taken
     * up at once in a world already open - the kitchen switched off there, the Sifter stopped giving rice while the
     * kitchen's recipes were still loaded. A value never read before a change would take it up: so all are read here.
     */
    public static void pin() {
        all().forEach(ModConfigSpec.ConfigValue::get);
    }

    /** Whether a value set since the game started differs from the one it started with: a restart takes it up. */
    public static boolean restartNeeded() {
        return SPEC.isLoaded() && all().anyMatch(value -> !java.util.Objects.equals(value.getRaw(), value.get()));
    }

    private static java.util.stream.Stream<ModConfigSpec.ConfigValue<?>> all() {
        java.util.stream.Stream.Builder<ModConfigSpec.ConfigValue<?>> all = java.util.stream.Stream.builder();
        all.add(FLOUR_BAKERY).add(WHEAT_BREAD).add(EDIBLE_RAW_FOODS).add(WORLD_MENU).add(KEEP_ITEMS);
        FEATURES.values().forEach(all::add);
        return all.build();
    }

    /**
     * The start-up settings a player's own have to match, by the name recipe conditions use for them: what a server tells
     * its players it plays with. The parts of the mod are not among them: a player goes by the server's
     * ({@link dev.nookworks.feature.WorldFeatures#heard}), whatever their own settings say.
     */
    public static Map<String, Boolean> values() {
        Map<String, Boolean> values = new LinkedHashMap<>();
        values.put("flour_bakery", FLOUR_BAKERY.getAsBoolean());
        values.put("wheat_bread", WHEAT_BREAD.getAsBoolean());
        values.put("edible_raw_foods", EDIBLE_RAW_FOODS.getAsBoolean());
        return values;
    }

    /**
     * What to tell a player whose own start-up settings are not the server's, or nothing when they match. Neither side
     * can change them while it runs - they decide what an item is (edible or not) and which recipes load - so a client
     * that differs eats, or shows recipes, as the server does not; it is told which settings, and how to set them.
     */
    public static Optional<Component> mismatch(Map<String, Boolean> server) {
        List<Component> differ = new ArrayList<>();
        values().forEach((name, mine) -> {
            Boolean theirs = server.get(name);
            if (theirs != null && !theirs.equals(mine)) {
                differ.add(Component.translatable("nookworks.startup_mismatch.setting",
                        Component.translatable(byName(name).getSpec().getTranslationKey()),
                        Component.translatable(theirs ? "options.on" : "options.off")));
            }
        });
        if (differ.isEmpty()) {
            return Optional.empty();
        }
        MutableComponent list = differ.getFirst().copy();
        for (int i = 1; i < differ.size(); i++) {
            list.append(Component.translatable("nookworks.list.separator")).append(differ.get(i));
        }
        return Optional.of(Component.translatable("nookworks.startup_mismatch", list)
                .withStyle(ChatFormatting.GOLD));
    }

    /** A setting by the name recipe conditions use for it ({@code nookworks:setting}), or null for none. */
    public static ModConfigSpec.BooleanValue byName(String name) {
        if (name.startsWith("feature.")) {
            return feature(name.substring("feature.".length()));
        }
        return switch (name) {
            case "flour_bakery" -> FLOUR_BAKERY;
            case "wheat_bread" -> WHEAT_BREAD;
            case "edible_raw_foods" -> EDIBLE_RAW_FOODS;
            default -> null;
        };
    }

    /** The mod's English texts, for the comments in the file; none if they cannot be read (the file is then bare). */
    private static Map<String, String> english() {
        try (var in = NookworksStartupConfig.class.getResourceAsStream("/assets/nookworks/lang/en_us.json")) {
            if (in == null) {
                return Map.of();
            }
            Map<String, String> texts = new LinkedHashMap<>();
            com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8))
                    .getAsJsonObject().entrySet().forEach(e -> texts.put(e.getKey(), e.getValue().getAsString()));
            return texts;
        } catch (java.io.IOException | RuntimeException unreadable) {
            return Map.of();
        }
    }

    /** The items {@code [features] keepItems} names: had whatever the parts switched off take with them. */
    public static List<String> keptItems() {
        List<? extends String> kept = KEEP_ITEMS.get();
        return List.copyOf(kept.size() > 512 ? kept.subList(0, 512) : kept); // as many as its packet carries
    }

    /** The setting that switches the part {@code name} on or off, or null for no such part. */
    public static ModConfigSpec.BooleanValue feature(String name) {
        return FEATURES.get(name);
    }

    /**
     * Whether the bakery's recipes load: its own setting, with the kitchen whose flour and dough it is made of, while the
     * dough can be had - with the Sifter or the Retort off there is no salt, and bread had no recipe at all (r21).
     */
    public static boolean flourBakery() {
        return FLOUR_BAKERY.getAsBoolean() && Features.enabled("kitchen") && Features.available(PartGraph.BREAD_DOUGH);
    }

    /**
     * Whether vanilla's bread from three wheat loads ({@code nookworks:setting "vanilla_bread"}): with the bakery stood
     * down, or kept beside it ({@link #WHEAT_BREAD}).
     */
    public static boolean vanillaBread() {
        return !flourBakery() || WHEAT_BREAD.getAsBoolean();
    }

    private NookworksStartupConfig() {}
}

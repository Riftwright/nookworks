package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.google.gson.JsonParser;

import dev.nookworks.Nookworks;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModCooking;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModKitchen;
import dev.nookworks.registry.ModRugs;
import dev.nookworks.sorter.SorterBlockEntity;
import dev.nookworks.sorter.SorterTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforgespi.language.IModInfo;

/**
 * The tags as groups to sort by (the user, 2026-12-25: 「一貫性と整合性が保たれて、他modとも互換性があり、仕分け時にちゃんと使いやすい
 * タグ付けになってるか」): what a Precision Sorter lists for a thing is short, each line a group with a name in every
 * language and none twice; every tag of vanilla's and of ours is either named, which offers it, or known to be bookkeeping -
 * a Minecraft update's new ones fail here until one or the other is chosen; and our things are in the tags that others of
 * their kind are in. The whole series is held to the same by nook_pack's tools/series_tags.py; these hold beside an add-on
 * too, whose own tags are its own to name ({@link #oursToName}).
 */
final class SortingTagTests {
    private SortingTagTests() {}

    static void register() {
        test("tags_listed_for_a_thing_are_few_and_named", SortingTagTests::fewAndNamed);
        test("tags_are_named_for_players_or_known_as_bookkeeping", SortingTagTests::namedOrBookkeeping);
        test("tags_are_offered_by_name_or_by_size", SortingTagTests::byNameOrSize);
        test("tags_hold_ours_beside_others_of_their_kind", SortingTagTests::besideTheirKin);
    }

    /** The most lines a thing may have: with the whole series in, the longest are seven. */
    private static final int MOST = 8;

    /**
     * Vanilla's tags that are the game's own bookkeeping, by the shape of their names: what an animal eats or follows, what
     * repairs or enchants what, what a mob would hold, what a sulfur cube does with it; and those whose things a common tag
     * lists already ({@code c:ores/iron}, {@code c:chains}).
     */
    private static final Pattern VANILLA_BOOKKEEPING = Pattern.compile(
            "repairs_.*|enchantable/.*|sulfur_cube_.*|piglin_.*|completes_.*"
                    + "|.*_(food|tool_materials|crafting_materials|weapons|tempt_items|taming_items|ores)"
                    + "|(cat_collar|wolf_collar|loom|sheep_wool)_dyes"
                    + "|bars|chains|concrete|concrete_powders|dyes|eggs|fence_gates|fences|glazed_terracotta|metal_nuggets"
                    + "|mushrooms|ores|sand|shulker_boxes|wooden_fences"); // PORT: no flowers, which have no common tag here: vanilla's are named
    /** And those by name: single uses (what puts a campfire out, what a loom, a lectern or a jukebox takes). */
    private static final Set<String> VANILLA_BOOKKEEPING_TOO = Set.of("beacon_payment_items", "breaks_decorated_pots", "brewing_potion_inputs",
            "cauldron_can_remove_dye", "cluster_max_harvestables", "copper", "creeper_drop_music_discs", "creeper_igniters", "dampens_vibrations",
            "decorated_pot_ingredients", "douses_campfires", "dyeable", "freeze_immune_wearables", "furnace_fuel_bottom_takeable", "furnace_minecart_fuel",
            "jukebox_containers", "knocks_back_players_even_with_zero_damage", "lectern_books", "non_flammable_wood", "noteblock_top_instruments", "panda_eats_from_ground", "smelts_to_glass",
            "stone_buttons", "trim_materials", "trimmable_armor", "villager_picks_up", "villager_plantable_seeds");

    /**
     * Our own tags that are no group to sort by: what a dish lies on, what hangs how, what a machine's part does - and
     * {@code pulpable/}, vanilla's planks, doors and the like less the nether's, each worth its own pulp in the Crusher.
     */
    private static final Set<String> OUR_BOOKKEEPING = Set.of("bowl_dishes", "burnable_supports", "dissolves_in_pot", "drive_belt_chains",
            "drive_belt_ropes", "earthmover_tools", "eaten_only_in_the_air", "goes_on_plates", "goes_on_trays", "hangs_as_lantern",
            "hangs_from_rope", "hangs_solid", "home_cooking", "new_crops", "no_squint", "not_repairable", "placeable_books",
            "repairs_velarium_armor", "served_on_plates", "spawner_pickup_tools", "vase_flowers", "velarium_tool_materials");

    /**
     * PORT: whether the suite runs with no other mod in the game but ours and its add-ons. Beside some, their things and their own
     * tags are in the lists too, vanilla's things among them, named or not as each mod has it: what is held then is what is ours to
     * hold, the names of vanilla's tags and of ours.
     */
    private static final boolean ALONE = ModList.get().getMods().stream().map(IModInfo::getModId)
            .allMatch(mod -> Set.of("minecraft", "neoforge", Nookworks.MODID, "jei", "jade").contains(mod) || SorterTags.needsNookworks(mod));

    private static TagKey<Item> tag(String id) {
        return TagKey.create(Registries.ITEM, ResourceLocation.parse(id));
    }

    /** For every item there is: no more than {@link #MOST} lines, each named in every language, no two alike in what they say or hold. */
    private static void fewAndNamed(GameTestHelper helper) {
        Map<String, Map<String, String>> languages = new java.util.LinkedHashMap<>();
        DataTests.ALL_LANGUAGES.forEach(code -> languages.put(code, texts(code)));
        Set<String> problems = new java.util.LinkedHashSet<>();
        int lines = 0;
        for (Item item : BuiltInRegistries.ITEM) {
            List<TagKey<Item>> tags = SorterTags.choices(new ItemStack(item));
            lines += tags.size();
            if (tags.size() > MOST && ALONE) {
                problems.add(item + " has " + tags.size() + " lines: " + tags.stream().map(tag -> tag.location().toString()).toList());
            }
            for (int i = 0; i < tags.size(); i++) {
                for (int j = 0; j < i; j++) {
                    if (SorterTags.sameThings(tags.get(i), tags.get(j))) {
                        problems.add(item + ": " + tags.get(i).location() + " and " + tags.get(j).location() + " hold the same things");
                    }
                }
            }
            languages.forEach((code, texts) -> {
                Set<String> said = new HashSet<>();
                for (TagKey<Item> tag : tags) {
                    String key = Tags.getTagTranslationKey(tag);
                    String text = texts.get(key);
                    if (text == null) {
                        if (ours(tag.location()) || (oursToName(tag) || languages.get("en_us").containsKey(key)) && ALONE) {
                            problems.add(tag.location() + " has no name in " + code);
                        }
                    } else if (!said.add(text) && ALONE) {
                        problems.add(item + " has two lines that say " + text + " in " + code);
                    }
                }
            });
        }
        check(helper, lines > 1_000, "found only " + lines + " lines in all");
        check(helper, problems.isEmpty(), String.join(" | ", problems));
        helper.succeed();
    }

    /**
     * Every item tag there is: a common one has a name (what only other mods fill is theirs to name); one of vanilla's of two
     * things or more, and any of ours, has a name or is known as bookkeeping, not both; and nothing names or lists one there
     * is not.
     */
    private static void namedOrBookkeeping(GameTestHelper helper) {
        Set<String> english = DataTests.lang("en_us");
        Set<String> withAddOns = texts("en_us").keySet();
        List<String> problems = new ArrayList<>();
        Set<String> there = new HashSet<>();
        BuiltInRegistries.ITEM.getTags().forEach(entry -> {
            var members = entry.getSecond();
            ResourceLocation id = members.key().location();
            String key = Tags.getTagTranslationKey(members.key());
            there.add(key);
            boolean named = english.contains(key);
            switch (id.getNamespace()) {
                case "c" -> {
                    if (oursToName(members.key()) && !withAddOns.contains(key) && ALONE) {
                        problems.add(id + " has no name: give it one in the eight languages");
                    }
                }
                case "minecraft" -> {
                    boolean known = VANILLA_BOOKKEEPING.matcher(id.getPath()).matches() || VANILLA_BOOKKEEPING_TOO.contains(id.getPath());
                    if (named == known && (named || members.size() > 1 && ALONE)) {
                        problems.add(id + (named ? " is both named and bookkeeping" : " is new: name it in the eight languages, to sort by, or list it as bookkeeping"));
                    }
                }
                case Nookworks.MODID -> {
                    if (named == (OUR_BOOKKEEPING.contains(id.getPath()) || id.getPath().startsWith("pulpable/"))) {
                        problems.add(id + (named ? " is both named and bookkeeping" : " is neither named, to sort by, nor listed as bookkeeping"));
                    }
                }
                default -> {}
            }
        });
        for (String key : english) {
            if ((key.startsWith("tag.item.minecraft.") || key.startsWith("tag.item.nookworks.")) && !there.contains(key)) {
                problems.add(key + " names no tag there is");
            }
        }
        // our common block and liquid tags too: a recipe viewer's tag pages are headed with them ("#c:mercury" was)
        Set<String> neoforge = neoForgesNames();
        int ours = 0;
        for (String kind : List.of("block", "fluid")) {
            for (ResourceLocation file : helper.getLevel().getServer().getResourceManager().listResources("tags/" + kind, id -> id.getNamespace().equals("c")).keySet()) {
                if (Nookworks.class.getResource("/data/c/" + file.getPath()) != null) {
                    ours++;
                    String key = "tag." + kind + ".c." + file.getPath().substring(("tags/" + kind + "/").length()).replace(".json", "").replace('/', '.');
                    if (!english.contains(key) && !neoforge.contains(key)) {
                        problems.add(key + " is a common tag of ours with no name");
                    }
                }
            }
        }
        check(helper, ours > 15 && neoforge.size() > 400, "found only " + ours + " common block and liquid tags of ours, " + neoforge.size() + " names of NeoForge's");
        for (String path : OUR_BOOKKEEPING) {
            if (!there.contains("tag.item.nookworks." + path.replace('/', '.'))) {
                problems.add("the bookkeeping lists nookworks:" + path + ", and there is none");
            }
        }
        check(helper, there.size() > 400, "found only " + there.size() + " tags");
        check(helper, problems.isEmpty(), String.join(" | ", problems));
        helper.succeed();
    }

    /**
     * Whether a tag is ours to name: vanilla's, our own, and a common one with a thing of vanilla's or ours in it. One that
     * only other mods fill is theirs - c:wires is Nook Technology's, which named its tags after its 1.6.0.
     */
    private static boolean oursToName(TagKey<Item> tag) {
        return ours(tag.location()) || tag.location().getNamespace().equals("c") && BuiltInRegistries.ITEM.getTag(tag)
                .map(members -> members.stream().anyMatch(item -> ours(BuiltInRegistries.ITEM.getKey(item.value())))).orElse(false);
    }

    private static boolean ours(ResourceLocation id) {
        return id.getNamespace().equals("minecraft") || id.getNamespace().equals(Nookworks.MODID);
    }

    /**
     * The texts of a language as this game has them: ours, and with them those of each add-on in it - in English where it has
     * no file in the language, as the game shows them.
     */
    private static Map<String, String> texts(String code) {
        Map<String, String> texts = new HashMap<>(DataTests.texts(code));
        ModList.get().getMods().stream().map(IModInfo::getModId).filter(SorterTags::needsNookworks).forEach(mod -> {
            var jar = ModList.get().getModFileById(mod).getFile();
            try {
                java.nio.file.Path file = jar.findResource("assets", mod, "lang", code + ".json");
                if (!java.nio.file.Files.exists(file)) {
                    file = jar.findResource("assets", mod, "lang", "en_us.json");
                }
                if (java.nio.file.Files.exists(file)) {
                    JsonParser.parseString(java.nio.file.Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject().entrySet()
                            .forEach(text -> texts.putIfAbsent(text.getKey(), text.getValue().getAsString()));
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        return texts;
    }

    /** The keys of the English names NeoForge gives the common tags. */
    private static Set<String> neoForgesNames() {
        try {
            java.nio.file.Path english = ModList.get().getModFileById("neoforge").getFile().findResource("assets", "c", "lang", "en_us.json");
            return JsonParser.parseString(java.nio.file.Files.readString(english)).getAsJsonObject().keySet();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * What offers a tag: a name in its mod's English file, whatever its size, where we know the names (vanilla's by ours, our
     * own, an add-on's); its size alone where we do not. The common tags pass but for the few on how a thing is handled. A tag
     * of one thing is listed only if it is a common one. And an entry made by a tag that is listed no more goes on sorting.
     */
    private static void byNameOrSize(GameTestHelper helper) {
        TagKey<Item> stairs = tag("minecraft:stairs");
        String key = Tags.getTagTranslationKey(stairs);
        check(helper, SorterTags.offered(stairs, 1_000, Set.of(key)) && !SorterTags.offered(stairs, 5, Set.of("tag.item.minecraft.slabs")),
                "where the names are known, by its name, whatever its size");
        check(helper, SorterTags.offered(stairs, SorterTags.MAX_SIZE, null) && !SorterTags.offered(stairs, SorterTags.MAX_SIZE + 1, null),
                "where they are not, by its size");
        Set<String> english = DataTests.lang("en_us");
        for (String namespace : List.of("minecraft", Nookworks.MODID)) {
            Set<String> names = SorterTags.named(namespace);
            check(helper, names != null && names.size() > 20 && english.containsAll(names)
                    && names.stream().allMatch(name -> name.startsWith("tag.item." + namespace + ".")), namespace + "'s names are our English file's: " + names);
        }
        check(helper, SorterTags.named("neoforge") == null && SorterTags.named("c") == null && SorterTags.named("no_such_mod") == null,
                "a mod that needs no Nookworks: its size decides");
        for (String listed : List.of("c:enchantables", "c:ingots/iron", "minecraft:planks", "minecraft:oak_logs", "nookworks:crushable", "nookworks:furniture")) {
            check(helper, SorterTags.sortable(tag(listed)), listed + " is a group to sort by (" + SorterTags.size(tag(listed)) + ")");
        }
        for (String kept : List.of("c:hidden_from_recipe_viewers", "c:glass_blocks/cheap", "c:ore_rates/singular", "minecraft:beacon_payment_items",
                "minecraft:trimmable_armor", "minecraft:enchantable/durability", "nookworks:hangs_from_rope", "nookworks:velarium_tool_materials",
                "neoforge:enchanting_fuels", "c:no_such_tag")) {
            check(helper, !SorterTags.sortable(tag(kept)), kept + " is none (" + SorterTags.size(tag(kept)) + ")");
        }
        ItemStack gate = new ItemStack(Items.OAK_FENCE_GATE);
        List<TagKey<Item>> gates = SorterTags.choices(gate);
        boolean same = SorterTags.sameThings(tag("c:fence_gates"), tag("c:fence_gates/wooden")); // PORT: beside a mod with gates of stone, not
        check(helper, (same || !ALONE) && gates.contains(tag("c:fence_gates")) && same != gates.contains(tag("c:fence_gates/wooden")), "of two tags of the same gates, the first alone: " + gates);
        check(helper, !SorterTags.sameThings(tag("minecraft:planks"), tag("nookworks:pulpable/planks")), "planks and those of no nether wood are not the same");

        BlockPos pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, ModBlocks.PRECISION_SORTER.get());
        SorterBlockEntity sorter = helper.getBlockEntity(pos, SorterBlockEntity.class);
        sorter.filter().setItem(0, SorterTags.entry(new ItemStack(Items.IRON_INGOT), tag("minecraft:beacon_payment_items")));
        check(helper, sorter.isRegistered(new ItemStack(Items.DIAMOND)) && !sorter.isRegistered(new ItemStack(Items.COBBLESTONE)),
                "an entry by a tag that is listed no more goes on sorting by it");
        // PORT: the Crusher's list as it is counted, with the metal it grinds only beside a dust mod, stands beside the other tags
        TagKey<Item> crushed = SorterTags.CRUSHABLE;
        check(helper, SorterTags.sameThings(crushed, crushed) && !SorterTags.sameThings(crushed, tag("nookworks:siftable"))
                && !SorterTags.sameThings(tag("nookworks:siftable"), crushed) && !SorterTags.sameThings(tag("minecraft:planks"), crushed), "the Crusher's list is like no other");
        helper.succeed();
    }

    /**
     * Ours in the tags others of their kind are in: what can be eaten in {@code c:foods} or {@code c:drinks}; an ingot, a
     * nugget, a dust, raw metal, a bucket, seeds in the common tag of its kind and in one of its own under it (another mod's
     * recipe asks for {@code c:ingots/zinc}); a bed, a cushion, a carpet in vanilla's, as a block too; and whatever is in a
     * tag under another common one is in that.
     */
    private static void besideTheirKin(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Map<Pattern, String> kinds = Map.of(Pattern.compile("(?!red_hot_).*_ingot"), "ingots", Pattern.compile(".*_nugget"), "nuggets",
                Pattern.compile(".*_dust"), "dusts", Pattern.compile("raw_(zinc|iron|gold|copper)"), "raw_materials",
                Pattern.compile(".*_bucket"), "buckets", Pattern.compile("(?!end_).*_seeds"), "seeds");
        Map<String, TagKey<Item>> vanilla = Map.of("_bed", ItemTags.BEDS, "_carpet", ItemTags.WOOL_CARPETS);
        int looked = 0;
        for (Item item : BuiltInRegistries.ITEM) {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
            if (!id.getNamespace().equals(Nookworks.MODID)) {
                continue;
            }
            looked++;
            ItemStack stack = new ItemStack(item);
            List<String> common = stack.getItemHolder().tags().map(TagKey::location).filter(tag -> tag.getNamespace().equals("c")).map(ResourceLocation::getPath).toList();
            // a lick of salt (RawFoods) makes no food of it
            if (stack.has(DataComponents.FOOD) && item != ModItems.SALT.get() && !common.contains("foods") && !common.contains("drinks")) {
                problems.add(id + " can be eaten and is in neither c:foods nor c:drinks");
            }
            kinds.forEach((like, kind) -> {
                if (like.matcher(id.getPath()).matches() && (!common.contains(kind) || common.stream().noneMatch(tag -> tag.startsWith(kind + "/")))) {
                    problems.add(id + " is not in c:" + kind + " and a tag of its own under it: " + common);
                }
            });
            vanilla.forEach((end, tag) -> {
                if (id.getPath().endsWith(end) && !stack.is(tag)) {
                    problems.add(id + " is not in " + tag.location());
                }
            });
            if (id.getPath().endsWith("_carpet") && !(item instanceof BlockItem block && block.getBlock().defaultBlockState().is(BlockTags.WOOL_CARPETS))) {
                problems.add(id + " is no wool carpet as a block");
            }
            for (String under : common) {
                String over = under.contains("/") ? under.substring(0, under.lastIndexOf('/')) : under;
                // PORT: vanilla's horse armors are in no tag of armors here: c:armors is what a player wears
                if (BuiltInRegistries.ITEM.getTag(tag("c:" + over)).isPresent() && !common.contains(over) && !under.equals("armors/horse")) {
                    problems.add(id + " is in c:" + under + " and not in c:" + over);
                }
            }
        }
        check(helper, looked > 300, "found only " + looked + " things of ours");
        // PORT: 1.21.1 has no tag of metal nuggets. Its llamas wear what is in the carpets' tag, and would show nothing of ours
        net.minecraft.world.entity.animal.horse.Llama llama = net.minecraft.world.entity.EntityType.LLAMA.create(helper.getLevel());
        check(helper, llama != null && llama.isBodyArmorItem(new ItemStack(Items.RED_CARPET)) && ModRugs.PLAIN_ITEMS.size() == 8
                && ModRugs.PLAIN_ITEMS.stream().noneMatch(carpet -> llama.isBodyArmorItem(new ItemStack(carpet.get()))), "a llama wears vanilla's carpets and none of ours");
        // PORT: Farmer's Delight cuts any c:foods/dough into raw pasta, and the udon dough is cut into udon (cutting_udon_dough): it stays out
        TagKey<Item> dough = tag("c:foods/dough");
        check(helper, new ItemStack(ModKitchen.BREAD_DOUGH.get()).is(dough) && new ItemStack(ModKitchen.RISEN_DOUGH.get()).is(dough)
                && new ItemStack(ModCooking.DONUT_DOUGH.get()).is(dough) && !new ItemStack(ModKitchen.UDON_DOUGH.get()).is(dough), "our doughs are doughs, but for the udon's");
        check(helper, problems.isEmpty(), String.join(" | ", problems));
        helper.succeed();
    }
}

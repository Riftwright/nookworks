package dev.nookworks.sorter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

import com.google.gson.JsonParser;

import dev.nookworks.Nookworks;
import dev.nookworks.registry.ModDataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;

/**
 * Tag entries in a Precision Sorter's filter. The player picks a sample item, the screen lists its tags, and each tag
 * they tick goes in the filter as its own entry: the sample's picture marked "#", carrying the tag
 * ({@link ModDataComponents#SORTER_TAG}). An entry like that catches everything in its tag and nothing else - an iron
 * ingot's {@code c:ingots/iron}, and not the diamond that shares the beacon's tag with it.
 * <p>
 * The list is of groups to sort by, each by its name (the user, 2026-12-25: 「仕分け時にちゃんと使いやすいタグ付け」): the common
 * {@code c:} tags, vanilla's own groups a player knows (planks, stairs, swords), and what a mod of this series names for
 * players. The rest - what a beacon takes, what a sulfur cube swallows, what our cooking asks for - is the games' own
 * bookkeeping, and of an iron sword's fourteen lines eight were such. An entry made by such a tag before goes on working.
 * <p>
 * Above the tags the screen offers the sample's mod: ticked, it goes in as a mod entry, marked "@" (as JEI's search
 * writes a mod), carrying the namespace of the sample's id ({@link ModDataComponents#SORTER_MOD}). It catches every item
 * of that mod - Minecraft's own for a vanilla sample - so vanilla things can be sorted from Nookworks' (the user,
 * 2026-10-06).
 */
public final class SorterTags {
    /**
     * Another mod's own tags bigger than this are not offered: a catch-all that holds most of the game would send
     * everything the same way. The common tags are offered whatever their size, and so are those named for players
     * ({@link #offered}): with a few mods in, every stair and slab there is passes 128, and is still one group.
     */
    public static final int MAX_SIZE = 128;

    /**
     * Common tags that say how a thing is handled and not what it is: what recipe viewers hide, the glass a recipe takes
     * as cheap, how much an ore drops and what it lies in, by which way a thing is dyed. One ending in "/" stands for all
     * under it.
     */
    private static final List<String> HANDLING = List.of("hidden_from_recipe_viewers", "glass_blocks/cheap", "ore_rates/", "ore_bearing_ground/", "dyeable/");

    /** The order the screen lists a sample's tags in: the common {@code c:} ones first, then vanilla's, then the rest. */
    private static final Comparator<TagKey<Item>> ORDER = Comparator
            .comparingInt((TagKey<Item> tag) -> switch (tag.location().getNamespace()) {
                case "c" -> 0;
                case "minecraft" -> 1;
                default -> 2;
            })
            .thenComparing(tag -> tag.location().getNamespace())
            .thenComparing(tag -> tag.location().getPath());

    /**
     * The tags of {@code sample} that can be sorted by, in the screen's order. Empty for an empty sample. Of two that hold
     * the very same things only the first is listed: they sort alike (every fence gate there is is a wooden one). Both sides
     * work the list out for themselves, and a line is ticked by its place in it: nothing here may differ between a client
     * and its server.
     */
    public static List<TagKey<Item>> choices(ItemStack sample) {
        if (sample.isEmpty()) {
            return List.of();
        }
        Stream<TagKey<Item>> tags = sample.getItemHolder().tags();
        if (!sample.is(CRUSHABLE) && contains(sample, CRUSHABLE)) {
            tags = Stream.concat(tags, Stream.of(CRUSHABLE));
        }
        List<TagKey<Item>> listed = new ArrayList<>();
        tags.filter(SorterTags::sortable).sorted(ORDER).forEach(tag -> {
            if (listed.stream().noneMatch(before -> sameThings(before, tag))) {
                listed.add(tag);
            }
        });
        return List.copyOf(listed);
    }

    /** Whether two tags hold the very same things - a machine's list all that is in it ({@link #contains}), gone through as it is counted. */
    public static boolean sameThings(TagKey<Item> a, TagKey<Item> b) {
        if (a.equals(b)) {
            return true;
        }
        if (live(b) != null) {
            return sameThings(b, a);
        }
        return size(a) == size(b) && things(a).allMatch(item -> item.builtInRegistryHolder().is(b));
    }

    /** Everything the tag holds, a machine's list as it is counted ({@link #live}). */
    private static Stream<Item> things(TagKey<Item> tag) {
        List<Item> live = live(tag);
        return live != null ? live.stream() : BuiltInRegistries.ITEM.getTag(tag).stream().flatMap(members -> members.stream()).map(item -> item.value());
    }

    // ---- the machines' lists ----

    /**
     * The Crusher's list. PORT: the tag (made from crushing.json by tools/gen_recycling.py) holds what the Crusher grinds
     * on its own and leaves out the metal it grinds to another mod's dust, which it takes only while some mod fills
     * {@code #c:dusts/<metal>}. In 1.21.1 packs that is common (Mekanism, EnderIO, Cyclic), and a tag cannot follow it:
     * a sorter's entry for this tag asks the Crusher's own recipe as well, so what the filter catches is what the Crusher
     * takes, in a pack with dust mods or without.
     */
    public static final TagKey<Item> CRUSHABLE = TagKey.create(net.minecraft.core.registries.Registries.ITEM, Nookworks.id("crushable"));

    /** Whether {@code stack} belongs to {@code tag} as a sorter's entry sees it: the tag, and for a machine's list the machine too. */
    public static boolean contains(ItemStack stack, TagKey<Item> tag) {
        if (stack.is(tag)) {
            return true;
        }
        return tag.equals(CRUSHABLE) && !stack.isEmpty() && dev.nookworks.machine.CrushingRecipe.ownOf(stack) != null;
    }

    /** The items in a machine's list as {@link #contains} has it, counted once per tag and data reload. */
    private static final Map<TagKey<Item>, List<Item>> LIVE = new ConcurrentHashMap<>();

    private static @Nullable List<Item> live(TagKey<Item> tag) {
        if (!tag.equals(CRUSHABLE)) {
            return null;
        }
        return LIVE.computeIfAbsent(tag, t -> BuiltInRegistries.ITEM.stream()
                .filter(item -> item != Items.AIR && contains(new ItemStack(item), t)).toList());
    }

    @net.neoforged.fml.common.EventBusSubscriber(modid = Nookworks.MODID)
    static final class Reloads {
        @net.neoforged.bus.api.SubscribeEvent
        static void tags(net.neoforged.neoforge.event.TagsUpdatedEvent event) {
            LIVE.clear();
        }

        @net.neoforged.bus.api.SubscribeEvent
        static void dataMaps(net.neoforged.neoforge.registries.datamaps.DataMapsUpdatedEvent event) {
            LIVE.clear();
        }

        private Reloads() {}
    }

    /**
     * Whether a tag is worth listing to sort by. A common {@code c:} tag is while anything is in it, but for the few that
     * say how a thing is handled ({@link #HANDLING}); one of one thing stays, for in a pack other mods' iron joins it. Any
     * other tag needs two things or more - one thing's sorts nothing the item itself would not (repairs_iron_armor; the
     * user, 2026-10-01) - and to be {@link #offered}.
     */
    public static boolean sortable(TagKey<Item> tag) {
        int size = size(tag);
        String path = tag.location().getPath();
        if (tag.location().getNamespace().equals("c")) {
            return size > 0 && HANDLING.stream().noneMatch(name -> name.endsWith("/") ? path.startsWith(name) : path.equals(name));
        }
        return size > 1 && offered(tag, size, named(tag.location().getNamespace()));
    }

    /**
     * Whether a tag that is not a common one is offered: by its name where its mod's names are known ({@link #named}) - a
     * tag with a name is a group made for players, whatever its size (#nookworks:crushable: the user, 2026-10-18), and one
     * without is bookkeeping - and else by its size alone.
     */
    public static boolean offered(TagKey<Item> tag, int size, @Nullable Set<String> names) {
        return names == null ? size <= MAX_SIZE : names.contains(Tags.getTagTranslationKey(tag));
    }

    /** What {@link #named} found for each namespace: read once, for the jars stay as they are while the game runs. */
    private static final Map<String, Optional<Set<String>>> NAMED = new ConcurrentHashMap<>();

    /**
     * The names of {@code namespace}'s item tags that say which are for players, by their translation keys, or null where
     * nothing says so and size decides: another mod's. Vanilla names none of its tags, so ours does ({@code
     * tag.item.minecraft.planks}); a mod that needs Nookworks names its own in its English file, and one that names none is
     * as any other mod's. Read from the mod's jar and not from the language in use: a server has no other languages, a
     * client may have a resource pack over them, and both must list the same.
     */
    public static @Nullable Set<String> named(String namespace) {
        return NAMED.computeIfAbsent(namespace, of -> {
            boolean ours = of.equals("minecraft") || of.equals(Nookworks.MODID);
            if (!ours && !needsNookworks(of)) {
                return Optional.empty();
            }
            Set<String> names = tagNames(ours ? Nookworks.MODID : of, "tag.item." + of + ".");
            return names.isEmpty() && !ours ? Optional.empty() : Optional.of(names);
        }).orElse(null);
    }

    /** Whether {@code mod} is an add-on of ours: it needs Nookworks. */
    public static boolean needsNookworks(String mod) {
        return ModList.get().getModContainerById(mod).map(container -> container.getModInfo().getDependencies().stream()
                .anyMatch(needs -> needs.getModId().equals(Nookworks.MODID) && needs.getType() == IModInfo.DependencyType.REQUIRED)).orElse(false);
    }

    /** The keys that begin with {@code prefix} in the English file in {@code mod}'s jar. */
    private static Set<String> tagNames(String mod, String prefix) {
        IModFileInfo file = ModList.get().getModFileById(mod);
        try {
            Path english = file == null ? null : file.getFile().findResource("assets", mod, "lang", "en_us.json"); // PORT: 26.3 reads it as bytes
            return english == null || !Files.exists(english) ? Set.of() : JsonParser.parseString(Files.readString(english)).getAsJsonObject().keySet().stream()
                    .filter(key -> key.startsWith(prefix)).collect(Collectors.toUnmodifiableSet());
        } catch (IOException | RuntimeException e) {
            Nookworks.LOGGER.warn("Could not read the names {} gives its tags", mod, e);
            return Set.of();
        }
    }

    /** How many items the tag holds. */
    public static int size(TagKey<Item> tag) {
        List<Item> live = live(tag);
        if (live != null) {
            return live.size();
        }
        return BuiltInRegistries.ITEM.getTag(tag).map(members -> members.size()).orElse(0);
    }

    /** Up to {@code max} of the tag's items, for its tooltip. */
    public static List<ItemStack> members(TagKey<Item> tag, int max) {
        List<Item> live = live(tag);
        if (live != null) {
            return live.stream().limit(max).map(ItemStack::new).toList();
        }
        return BuiltInRegistries.ITEM.getTag(tag).map(members -> members.stream().limit(max).map(item -> new ItemStack(item)).toList())
                .orElse(List.of());
    }

    /** The filter entry for {@code tag}, drawn as {@code sample}. */
    public static ItemStack entry(ItemStack sample, TagKey<Item> tag) {
        ItemStack entry = sample.copyWithCount(1);
        entry.set(ModDataComponents.SORTER_TAG.get(), tag);
        return entry;
    }

    /** The tag a filter entry stands for, or null for an entry that is its item alone. */
    public static @Nullable TagKey<Item> of(ItemStack entry) {
        return entry.get(ModDataComponents.SORTER_TAG.get());
    }

    /**
     * The tag's name as the game names it: the common tags have names (NeoForge's "Iron Ingots", which we give in the other
     * languages), and so have those of vanilla's, ours and an add-on's that are listed; one without - another mod's - is
     * named by what is in it - "Oak Planks and 11 more" - its id in the tooltip. (It was named by the last part of its id,
     * "beacon_payment_items", which says little in English and nothing in Japanese.)
     */
    public static Component name(TagKey<Item> tag) {
        String key = Tags.getTagTranslationKey(tag);
        if (Language.getInstance().has(key)) {
            return Component.translatable(key);
        }
        List<ItemStack> first = members(tag, 1);
        if (first.isEmpty()) {
            String path = tag.location().getPath();
            return Component.literal(path.substring(path.lastIndexOf('/') + 1));
        }
        int more = size(tag) - 1;
        return more > 0 ? Component.translatable("gui.nookworks.sorter.tag_like", first.get(0).getHoverName(), more)
                : Component.translatable("gui.nookworks.sorter.tag_of", first.get(0).getHoverName());
    }

    /**
     * {@link #name} of each of {@code tags}, those that would read the same with their ids before them: oak planks were in two
     * tags without a name, both "Oak Planks and 13 more" (played, 2026-12-22), and another mod's tags can be so yet.
     */
    public static List<Component> names(List<TagKey<Item>> tags) {
        List<Component> names = tags.stream().map(SorterTags::name).toList();
        List<String> texts = names.stream().map(Component::getString).toList();
        List<Component> told = new ArrayList<>();
        for (int i = 0; i < tags.size(); i++) {
            boolean twice = texts.indexOf(texts.get(i)) != texts.lastIndexOf(texts.get(i));
            ResourceLocation id = tags.get(i).location();
            told.add(!twice ? names.get(i) : Component.literal("#" + (id.getNamespace().equals("minecraft") ? id.getPath() : id) + " ").append(names.get(i)));
        }
        return told;
    }

    /**
     * The one tag an entry of a 0.2.0 Precision Sorter with its Tags switch on stood for, where there is a good one: the
     * most particular common tag ({@code c:ingots/iron} over {@code c:ingots}), else the smallest vanilla tag of two or
     * more ({@code minecraft:planks}). Null when there is none - the entry is then its item alone.
     */
    public static @Nullable TagKey<Item> bestFor(ItemStack stack) {
        List<TagKey<Item>> tags = choices(stack);
        TagKey<Item> common = tags.stream().filter(tag -> tag.location().getNamespace().equals("c"))
                .max(Comparator.comparingInt((TagKey<Item> tag) -> tag.location().getPath().split("/").length)
                        .thenComparing(tag -> -size(tag)))
                .orElse(null);
        if (common != null) {
            return common;
        }
        return tags.stream().filter(tag -> size(tag) >= 2).min(Comparator.comparingInt(SorterTags::size)).orElse(null);
    }

    // ---- mod entries ----

    /** How many items each mod has, as counted: see {@link #modSize}. */
    private static final Map<String, Integer> MOD_SIZES = new ConcurrentHashMap<>();
    /** The most of a mod's items {@link #modMembers} gives, and those of each mod asked about. */
    public static final int MEMBERS = 8;
    private static final Map<String, List<Item>> MOD_FIRST = new ConcurrentHashMap<>();

    /** The mod entry for {@code sample}'s mod, drawn as {@code sample}. */
    public static ItemStack modEntry(ItemStack sample) {
        ItemStack entry = sample.copyWithCount(1);
        entry.set(ModDataComponents.SORTER_MOD.get(), namespace(sample));
        return entry;
    }

    /** The mod a filter entry stands for, by its namespace, or null for an entry that is not a mod entry. */
    public static @Nullable String modOf(ItemStack entry) {
        return entry.get(ModDataComponents.SORTER_MOD.get());
    }

    /** The namespace of an item's id, which is its mod's: "minecraft" for vanilla's, "nookworks" for ours. */
    public static String namespace(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace();
    }

    /** Every item of the mod, in the game's own order. */
    private static Stream<Item> modItems(String namespace) {
        return BuiltInRegistries.ITEM.stream()
                .filter(item -> item != Items.AIR && BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(namespace));
    }

    /**
     * How many items the mod has: counted once, the item registry staying as it is while the game runs (in a big pack
     * it is tens of thousands of items, and the picker shows the count every frame).
     */
    public static int modSize(String namespace) {
        return MOD_SIZES.computeIfAbsent(namespace, n -> (int) modItems(n).count());
    }

    /** Up to {@code max} of the mod's items, for its tooltip: looked for once, as {@link #modSize} counts them. */
    public static List<ItemStack> modMembers(String namespace, int max) {
        return MOD_FIRST.computeIfAbsent(namespace, n -> modItems(n).limit(MEMBERS).toList()).stream().limit(max).map(ItemStack::new).toList();
    }

    /**
     * The mod's name as the mod list gives it ("Minecraft", "Nookworks"), or its namespace where no mod of that id is
     * installed (one taken out of the pack since its entry was made).
     */
    public static String modName(String namespace) {
        return ModList.get().getModContainerById(namespace).map(mod -> mod.getModInfo().getDisplayName()).orElse(namespace);
    }

    private SorterTags() {}
}

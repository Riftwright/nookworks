package dev.nookworks.compat.recipes;

import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.nookworks.Nookworks;
import dev.nookworks.client.NookworksClientConfig;
import dev.nookworks.compat.EnglishNames;
import dev.nookworks.registry.ModCrops;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModKitchen;
import dev.nookworks.registry.ModWoods;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.SessionSearchTrees;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.neoforge.client.CreativeModeTabSearchRegistry;
import org.jspecify.annotations.Nullable;

/**
 * What an item is found by in a recipe viewer's search besides the name it shows.
 */
public final class SearchWords {
    private SearchWords() {}

    /**
     * What a newcomer types for a thing of ours that goes by another name (played from nothing, 2026-12-14), as translation keys:
     * posters come out of the Printing Press and are no item of the list, "Dawnwood" is what grows from the seed, a desk is the
     * table there is.
     */
    public static void ours(BiConsumer<Item, List<String>> word) {
        word.accept(ModItems.PRINTING_PRESS.get(), List.of("item.nookworks.poster", "item.nookworks.photo"));
        word.accept(ModWoods.RARE_SEED.get(), List.of("block.nookworks.dawnwood_log"));
        word.accept(ModItems.LODE_PEARL.get(), List.of("jei.nookworks.alias.warp"));
        ModWoods.DESK_ITEMS.values().forEach(desk -> word.accept(desk.get(), List.of("jei.nookworks.alias.table")));
        word.accept(ModCrops.BROWN_RICE.get(), List.of("block.nookworks.rice")); // the plant's own name, in the field and on Jade: 稲 found nothing
        word.accept(ModItems.STANDING_MIRROR.get(), List.of("jei.nookworks.alias.mirror")); // 姿見 is found by neither 鏡 nor ミラー
        word.accept(ModKitchen.WOODEN_TRAY_ITEM.get(), List.of("jei.nookworks.alias.tray"));
        word.accept(ModItems.COPPER_PIPE.get(), List.of("jei.nookworks.alias.pipe")); // 銅管 is not found by パイプ, nor 铜管 by 管道, as our other pipes are
    }

    /**
     * Every item's English name while the game is in another language (the user, 2026-10-11: with the game in Japanese, "sword"
     * should find every sword in JEI's search, with no switching of languages). The names come from every mod's en_us.json, read
     * from the resources as loaded; a viewer starts again with a change of language, and so does this. Items whose name is made
     * from their contents - potions, tipped arrows - are named as the game names them; an enchanted book is also found by its
     * enchantments. A client setting turns it off (JEI then shows no "Search Aliases" lines either).
     */
    public static void english(BiConsumer<ItemStack, String> word) {
        if (!wantsEnglish()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Map<String, String> english = englishTexts(mc.getResourceManager());
        List<ItemStack> stacks = new ArrayList<>();
        if (mc.level != null) {
            if (CreativeModeTabs.tryRebuildTabContents(mc.level.enabledFeatures(), true, mc.level.registryAccess())) {
                refreshCreativeSearch(mc);
            }
            BuiltInRegistries.CREATIVE_MODE_TAB.forEach(tab -> stacks.addAll(tab.getSearchTabDisplayItems())); // potions and books one by one
        }
        BuiltInRegistries.ITEM.forEach(item -> stacks.add(item.getDefaultInstance())); // those in no tab too
        Set<String> given = new HashSet<>();
        int count = 0;
        for (ItemStack stack : stacks) {
            if (stack.isEmpty()) {
                continue;
            }
            int same = ItemStack.hashItemAndComponents(stack);
            for (String name : english(stack, english)) {
                if (given.add(same + "|" + name)) {
                    word.accept(stack, name);
                    count++;
                }
            }
        }
        Nookworks.LOGGER.debug("Recipe viewer: {} English names given to search by", count);
    }

    /** Whether English names are to be given: the setting is on, and the names are not English already. */
    private static boolean wantsEnglish() {
        return !(NookworksClientConfig.SPEC.isLoaded() && !NookworksClientConfig.ENGLISH_SEARCH.get())
                && !Minecraft.getInstance().getLanguageManager().getSelected().startsWith("en_");
    }

    /** The names {@code stack} has in English beside the one it shows: its own, and an enchanted book's enchantments. */
    private static Set<String> english(ItemStack stack, Map<String, String> english) {
        Set<String> names = new LinkedHashSet<>();
        names.add(EnglishNames.of(stack.getHoverName(), english));
        ItemEnchantments stored = stack.get(DataComponents.STORED_ENCHANTMENTS);
        if (stored != null) {
            stored.entrySet().forEach(e -> names.add(EnglishNames.of(Enchantment.getFullname(e.getKey(), e.getIntValue()), english)));
        }
        String shown = stack.getHoverName().getString();
        names.removeIf(name -> name.isBlank() || name.equalsIgnoreCase(shown));
        return names;
    }

    /**
     * The same words for a viewer that asks of each stack as it comes to it, on whatever thread, in place of being told of all
     * at once (REI). Made anew with each start of the viewer; the English texts are read at the first question.
     */
    public static final class Asked {
        private final Map<Item, List<String>> ours = new HashMap<>();
        private @Nullable Map<String, String> english;

        public Asked() {
            ours(this.ours::put);
        }

        /** What {@code stack} is found by besides the name it shows. */
        public List<String> of(ItemStack stack) {
            List<String> words = new ArrayList<>();
            this.ours.getOrDefault(stack.getItem(), List.of()).forEach(key -> words.add(Component.translatable(key).getString()));
            if (wantsEnglish()) {
                words.addAll(english(stack, this.texts()));
            }
            return words;
        }

        private synchronized Map<String, String> texts() {
            if (this.english == null) {
                this.english = englishTexts(Minecraft.getInstance().getResourceManager());
            }
            return this.english;
        }
    }

    /**
     * The creative screen's name and tag search, filled again from the tabs just rebuilt - as the screen fills them, and
     * only when it rebuilds them itself. Rebuilt here first with the same settings (an operator showing the operator
     * tab), the screen found nothing to rebuild and its search stayed empty (r15: "dirt" found nothing).
     */
    private static void refreshCreativeSearch(Minecraft mc) {
        if (mc.getConnection() == null || mc.level == null) {
            return;
        }
        SessionSearchTrees trees = mc.getConnection().searchTrees();
        CreativeModeTabs.allTabs().stream().filter(CreativeModeTab::hasSearchBar).forEach(tab -> {
            List<ItemStack> list = List.copyOf(tab.getDisplayItems());
            trees.updateCreativeTooltips(mc.level.registryAccess(), list, CreativeModeTabSearchRegistry.getNameSearchKey(tab));
            trees.updateCreativeTags(list, CreativeModeTabSearchRegistry.getTagSearchKey(tab));
        });
    }

    /** The English texts of the game and every mod, as the resource packs have them, the higher pack winning. */
    private static Map<String, String> englishTexts(ResourceManager resources) {
        Map<String, String> english = new HashMap<>();
        for (List<Resource> stack : resources.listResourceStacks("lang", id -> id.getPath().equals("lang/en_us.json")).values()) {
            for (Resource resource : stack) {
                try (Reader in = resource.openAsReader()) {
                    for (Map.Entry<String, JsonElement> e : JsonParser.parseReader(in).getAsJsonObject().entrySet()) {
                        if (e.getValue().isJsonPrimitive()) {
                            english.put(e.getKey(), e.getValue().getAsString());
                        }
                    }
                } catch (Exception e) {
                    Nookworks.LOGGER.debug("English names: skipped a language file ({})", e.toString());
                }
            }
        }
        return english;
    }
}

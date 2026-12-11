package dev.nookworks.registry;

import dev.nookworks.Nookworks;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.Compostable;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.world.level.storage.loot.providers.number.floats.ContextFloatProviders;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProvider;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ModifyDefaultComponentsEvent;

/**
 * Which of our items burn in a furnace, and which a composter takes. In 26.3 both are components an item carries
 * (minecraft:cooking_fuel, minecraft:compostable) against vanilla's named amounts, as its own items are given them;
 * until then they were NeoForge's furnace_fuels and compostables data maps, and for the wood the vanilla tags it is in.
 * The amounts are the ones those gave: the wood as vanilla's own pieces of each kind, a support as a fence, a bucket of
 * oil or biodiesel 16,000 ticks (a block of coal's), the compost chances 30, 50, 65 and 85 in a hundred. The wooden
 * furniture burns as a crafting table does (r21: it caught fire but no furnace took it), and so do the wooden
 * workstations that spill what they hold when broken (r25); a wall shelf, on iron brackets, does not, nor the Crate,
 * which keeps what it holds when broken: a furnace would burn it with its contents. A wood chip, a plank crushed to
 * one, burns as bamboo does: four of a log's give less than the log.
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public final class FuelAndCompost {
    private FuelAndCompost() {}

    @SubscribeEvent
    static void defaults(ModifyDefaultComponentsEvent event) {
        burns(event, ContextIntProviders.COOKING_TIME_WOOD_BLOCKS, "dawnwood_log", "dawnwood_wood", "stripped_dawnwood_log",
                "stripped_dawnwood_wood", "dawnwood_planks", "dawnwood_stairs", "dawnwood_fence", "dawnwood_fence_gate",
                "dawnwood_trapdoor", "dawnwood_pressure_plate", "dawnwood_shelf");
        burns(event, ContextIntProviders.COOKING_TIME_WOOD_SLABS, "dawnwood_slab");
        burns(event, ContextIntProviders.COOKING_TIME_WOOD_ITEMS_LARGE, "dawnwood_door", "dawnwood_sign");
        burns(event, ContextIntProviders.COOKING_TIME_HANGING_SIGNS, "dawnwood_hanging_sign");
        burns(event, ContextIntProviders.COOKING_TIME_BOATS, "dawnwood_boat", "dawnwood_chest_boat");
        burns(event, ContextIntProviders.COOKING_TIME_WOOD_ITEMS_EXTRA_SMALL, "dawnwood_button");
        burns(event, ContextIntProviders.COOKING_TIME_DRY_PLANTS, "rare_seed"); // a sapling's
        for (String wood : ModWoods.SUPPORT_WOODS) {
            if (!wood.equals("crimson") && !wood.equals("warped")) { // #nookworks:burnable_supports
                burns(event, ContextIntProviders.COOKING_TIME_WOOD_BLOCKS, wood + "_support", wood + "_chair", wood + "_stool",
                        wood + "_bench", wood + "_desk");
            }
        }
        burns(event, ContextIntProviders.COOKING_TIME_WOOD_BLOCKS, "rice_polisher", "nukadoko", "trading_counter");
        burns(event, ContextIntProviders.COOKING_TIME_WOOD_SLABS, "wooden_tray");
        burns(event, ContextIntProviders.COOKING_TIME_BAMBOO, "wood_chips");
        burns(event, ContextIntProviders.COOKING_TIME_COAL_BLOCK, "vegetable_oil_bucket", "biodiesel_bucket");
        burns(event, ContextIntProviders.COOKING_TIME_WOOD_ITEMS_SMALL, "dead_twig"); // a stick's
        burns(event, ContextIntProviders.COOKING_TIME_WOOL_CARPETS, "medallion_rug", "kilim_rug", "floral_rug", "striped_rug",
                "gingham_rug", "bordered_rug", "beige_carpet", "terracotta_carpet", "navy_carpet", "wine_carpet", "sage_carpet",
                "mustard_carpet", "dusty_rose_carpet", "slate_carpet"); // vanilla's carpets'
        burns(event, ContextIntProviders.COOKING_TIME_WOOL_SLABS, "beige_cushion", "terracotta_cushion", "navy_cushion",
                "wine_cushion", "sage_cushion", "mustard_cushion", "dusty_rose_cushion", "slate_cushion"); // vanilla's cushions'

        compost(event, ContextIntProviders.COMPOSTABLE_LOW, "dawnwood_leaves", "rare_seed", "brown_rice", "white_rice",
                "corn_kernels", "sunflower_seeds", "end_seed", "dead_twig");
        compost(event, ContextIntProviders.COMPOSTABLE_MEDIUM, "cut_flower"); // a flower's
        compost(event, ContextIntProviders.COMPOSTABLE_LOW_MEDIUM, "oil_cake", "rice_bran", "bread_dough", "risen_dough",
                "udon_dough", "raw_udon", "pancake_batter", "donut_dough");
        // the vegetables pickled and the wheat ground as the vegetables and wheat; what is baked or cooked of them as
        // bread and a baked potato. No fish nor meat, as vanilla's composter takes none
        compost(event, ContextIntProviders.COMPOSTABLE_MEDIUM, "corn", "onion", "carrot_nukazuke", "beetroot_nukazuke",
                "flour", "breadcrumbs");
        compost(event, ContextIntProviders.COMPOSTABLE_MEDIUM_HIGH, "rice_bale", "grilled_corn", "pancake", "donut",
                "fried_egg", "boiled_egg", "tamagoyaki", "french_fries", "salt_onigiri");
    }

    private static void burns(ModifyDefaultComponentsEvent event, ResourceKey<ContextIntProvider> time, String... items) {
        CookingFuel fuel = new CookingFuel(time, ContextFloatProviders.COOKING_DEFAULT_SPEED_MULTIPLIER);
        for (String name : items) {
            event.modify(item(name), (components, registries, it) ->
                    components.set(DataComponents.COOKING_FUEL, fuel));
        }
    }

    private static void compost(ModifyDefaultComponentsEvent event, ResourceKey<ContextIntProvider> layers, String... items) {
        Compostable compostable = new Compostable(layers);
        for (String name : items) {
            event.modify(item(name), (components, registries, it) ->
                    components.set(DataComponents.COMPOSTABLE, compostable));
        }
    }

    /** Ours by name: a name that is no item is a mistake here, not something to pass over. */
    private static Item item(String name) {
        return BuiltInRegistries.ITEM.getOptional(Nookworks.id(name))
                .orElseThrow(() -> new IllegalStateException("no item " + name));
    }
}

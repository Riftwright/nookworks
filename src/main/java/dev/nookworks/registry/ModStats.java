package dev.nookworks.registry;

import java.util.List;

import dev.nookworks.Nookworks;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.stats.StatFormatter;
import net.minecraft.stats.StatType;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Nookworks' statistics: what a player did, or what a machine of theirs did, that nothing of vanilla's counts - so the
 * pack's quests can ask for it (DECISIONS, "What the quest book counts"). Two statistic types, by item and by block, and
 * custom statistics ({@code stat custom nookworks:<name>}), each on the statistics screen with its name in the lang
 * files ({@code stat_type.nookworks.<id>}, {@code stat.nookworks.<id>}). A machine's are its owner's, given through
 * {@link dev.nookworks.feature.OwnerCredits} (kept for them while they are away).
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public final class ModStats {
    public static final DeferredRegister<StatType<?>> STAT_TYPES = DeferredRegister.create(Registries.STAT_TYPE, Nookworks.MODID);
    public static final DeferredRegister<ResourceLocation> CUSTOM_STATS = DeferredRegister.create(Registries.CUSTOM_STAT, Nookworks.MODID);

    /** Every item a machine of ours made, by the item, for the machine's owner ({@link dev.nookworks.machine.MachineJobs}). */
    public static final DeferredHolder<StatType<?>, StatType<Item>> MACHINE_MADE = STAT_TYPES.register("machine_made",
            () -> new StatType<>(BuiltInRegistries.ITEM, Component.translatable("stat_type.nookworks.machine_made")));
    /** Every job a machine of ours finished, by the machine's block, for its owner ({@link dev.nookworks.machine.MachineJobs}). */
    public static final DeferredHolder<StatType<?>, StatType<Block>> MACHINE_JOBS = STAT_TYPES.register("machine_jobs",
            () -> new StatType<>(BuiltInRegistries.BLOCK, Component.translatable("stat_type.nookworks.machine_jobs")));

    /** Mercury (mB) a Sealed Retort roasted out, for its owner. */
    public static final DeferredHolder<ResourceLocation, ResourceLocation> MERCURY_MADE = custom("mercury_made");
    /** FE a Diesel Generator made, for its owner. */
    public static final DeferredHolder<ResourceLocation, ResourceLocation> DIESEL_ENERGY = custom("diesel_energy");
    /** Gold, iron and copper amalgam a Vacuum Distiller distilled (not mixed amalgam, nor wood vinegar), for its owner. */
    public static final DeferredHolder<ResourceLocation, ResourceLocation> AMALGAMS_DISTILLED = custom("amalgams_distilled");
    /** Weathered copper an Electrolytic Cell brought back bright (its restoring entries only), for its owner. */
    public static final DeferredHolder<ResourceLocation, ResourceLocation> COPPER_RESTORED = custom("copper_restored");
    /** Durability a Repair Box mended, for its owner. */
    public static final DeferredHolder<ResourceLocation, ResourceLocation> DURABILITY_REPAIRED = custom("durability_repaired");
    /** Items an Item Sorter or Precision Sorter sent to an outlet, for its owner. */
    public static final DeferredHolder<ResourceLocation, ResourceLocation> ITEMS_SORTED = custom("items_sorted");
    /** Items an Item Warp sender delivered to its receiver, for the sender's owner. */
    public static final DeferredHolder<ResourceLocation, ResourceLocation> ITEMS_WARPED = custom("items_warped");
    /** Items a Magnet Chest pulled in, for its owner. */
    public static final DeferredHolder<ResourceLocation, ResourceLocation> ITEMS_PULLED_IN = custom("items_pulled_in");
    /** Trades a Trading Counter made, for its owner: not vanilla's traded_with_villager (DECISIONS, the Trading Counter). */
    public static final DeferredHolder<ResourceLocation, ResourceLocation> COUNTER_TRADES = custom("counter_trades");
    /** Barters the piglins of a Barter Terminal's room made for its gold, for its owner. */
    public static final DeferredHolder<ResourceLocation, ResourceLocation> PIGLIN_BARTERS = custom("piglin_barters");
    /** Mobs a Spawner Controller's spawners made on its power, for the controller's owner. */
    public static final DeferredHolder<ResourceLocation, ResourceLocation> SPAWNER_SPAWNS = custom("spawner_spawns");
    /** Experience points an Absorption Pad took in from orbs (not from players on it), for its owner. */
    public static final DeferredHolder<ResourceLocation, ResourceLocation> EXPERIENCE_ABSORBED = custom("experience_absorbed");
    /** Trees a Laser felled, for its owner. */
    public static final DeferredHolder<ResourceLocation, ResourceLocation> TREES_FELLED_BY_LASER = custom("trees_felled_by_laser");
    /** Blocks a hammer broke past the first in one swing, for the player swinging it. */
    public static final DeferredHolder<ResourceLocation, ResourceLocation> HAMMER_EXTRA_BLOCKS = custom("hammer_extra_blocks");
    /** Ripe rice, corn and onions picked, for the player who picked them. */
    public static final DeferredHolder<ResourceLocation, ResourceLocation> CROPS_HARVESTED = custom("crops_harvested");
    /** Dimensions a player went out to through a Dock-a-Daemon Door for the first time. */
    public static final DeferredHolder<ResourceLocation, ResourceLocation> NEW_DOOR_DIMENSIONS = custom("new_door_dimensions");

    private ModStats() {}

    private static DeferredHolder<ResourceLocation, ResourceLocation> custom(String name) {
        return CUSTOM_STATS.register(name, () -> Nookworks.id(name));
    }

    /** The custom statistics, in the order they are declared. */
    public static List<DeferredHolder<ResourceLocation, ResourceLocation>> customs() {
        return CUSTOM_STATS.getEntries().stream().map(holder -> {
            @SuppressWarnings("unchecked")
            DeferredHolder<ResourceLocation, ResourceLocation> stat = (DeferredHolder<ResourceLocation, ResourceLocation>) (DeferredHolder<?, ?>) holder;
            return stat;
        }).toList();
    }

    /** Each custom statistic made with its formatter before any is shown or counted, as vanilla makes its own (Stats#makeCustomStat). */
    @SubscribeEvent
    static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> customs().forEach(stat -> Stats.CUSTOM.get(stat.get(), StatFormatter.DEFAULT)));
    }
}

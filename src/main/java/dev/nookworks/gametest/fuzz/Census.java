package dev.nookworks.gametest.fuzz;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import dev.nookworks.block.StorageBlock;
import dev.nookworks.experience.ExperienceFluids;
import dev.nookworks.feature.CarpetUnderlay;
import dev.nookworks.mercury.MercuryFluids;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModItems;
import dev.nookworks.rope.ChestVehicles;
import dev.nookworks.rope.RopeKnotEntity;
import dev.nookworks.rope.RopeSpans;
import dev.nookworks.sorter.LegacySorterItem;
import dev.nookworks.sorter.SorterBlockEntity;
import dev.nookworks.sorter.SorterMenu;
import dev.nookworks.storage.StorageMenu;
import dev.nookworks.storage.StorageTier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import dev.nookworks.port.storage.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import dev.nookworks.port.storage.TagValueOutput;
import net.neoforged.neoforge.fluids.CauldronFluidContent;
import dev.nookworks.port.storage.ValueIO;
import dev.nookworks.port.storage.Nbt;

/**
 * Everything there is in a scene, counted: each block as what a silk-touch pickaxe would drop of it, what the block
 * entities, the entities and the players hold as it would be saved, down into boxes in boxes. Read from the saved data,
 * so that a new block or entity is counted without a word here - and what is held but not saved shows as lost.
 */
final class Census {
    /** Saved lists that show things and hold none: a sorter's filters, a label's picture. */
    private static final Set<String> GHOSTS = Set.of("Filter", "Deny", "shows", "Settings");

    /** What a machine turns into what, one for one or by weight: {thing, what it is counted as, how many of it}. */
    private static final Object[][] UNITS = {
            {"stone", "STONE", 1}, {"cobblestone", "STONE", 1}, {"gravel", "STONE", 1}, {"flint", "STONE", 1}, {"sand", "STONE", 1}, {"glass", "STONE", 1}, {"smooth_stone", "STONE", 1},
            {"iron_nugget", "IRON", 1}, {"iron_ingot", "IRON", 9}, {"iron_block", "IRON", 81}, {"raw_iron", "IRON", 9}, {"raw_iron_block", "IRON", 81}, {"iron_sword", "IRON", 1}, // smelted, one nugget
            {"diamond", "DIAMOND", 1}, {"diamond_block", "DIAMOND", 9},
            {"coal", "COAL", 1}, {"black_dye", "COAL", 1}, {"coal_block", "COAL", 9},
            {"wheat", "WHEAT", 1}, {"nw:flour", "WHEAT", 1}, {"hay_block", "WHEAT", 9},
            {"netherrack", "GRIT", 1}, {"nw:nether_grit", "GRIT", 1}, {"nether_brick", "GRIT", 1},
            {"nw:wood_chips", "CHIPS", 1}, {"chest", "CHIPS", 8}, {"trapped_chest", "CHIPS", 8}, {"barrel", "CHIPS", 7}};

    private final ServerLevel level;
    /** Whether the machines are running: what they make counted as what it was made of. */
    private final boolean units;
    private final HolderLookup.Provider registries;
    private final ItemStack silk;
    private final Map<BlockState, Map<String, Long>> worth = new IdentityHashMap<>();

    Census(ServerLevel level, boolean units) {
        this.level = level;
        this.units = units;
        this.registries = level.registryAccess();
        this.silk = new ItemStack(Items.NETHERITE_PICKAXE);
        this.silk.enchant(level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), 1);
    }

    static void add(Map<String, Long> into, String key, long count) {
        if (count != 0) {
            into.merge(key, count, Long::sum);
            into.remove(key, 0L);
        }
    }

    /** What is in {@code cells}, in every entity of the level and with {@code players}. */
    Map<String, Long> count(Iterable<BlockPos> cells, List<? extends ServerPlayer> players) {
        Map<String, Long> all = new TreeMap<>();
        for (BlockPos cell : cells) {
            BlockState state = this.level.getBlockState(cell);
            if (!state.isAir()) {
                this.worth(state, all, 1);
                BlockEntity entity = this.level.getBlockEntity(cell);
                if (entity != null) {
                    this.walk(entity.saveWithFullMetadata(this.registries), 1, all);
                }
            }
            BlockState carpet = this.level.getChunkAt(cell).getExistingData(CarpetUnderlay.LAID).map(laid -> laid.get(cell.asLong())).orElse(null);
            if (carpet != null) {
                this.worth(carpet, all, 1);
            }
        }
        for (Entity entity : this.level.getAllEntities()) {
            if (!(entity instanceof Player) && !entity.isRemoved()) {
                this.entity(entity, all);
            }
        }
        for (ServerPlayer player : players) {
            this.player(player, all);
        }
        all.remove("nw:creative_generator"); // the harness's own
        all.remove("redstone_block");
        if (this.units) {
            for (Object[] unit : UNITS) {
                Long there = all.remove(unit[0]);
                if (there != null) {
                    add(all, (String) unit[1], there * (Integer) unit[2]);
                }
            }
        }
        return all;
    }

    /** What a block is worth: what it drops, its contents apart. */
    void worth(BlockState state, Map<String, Long> into, long times) {
        this.worth.computeIfAbsent(state, s -> {
            Map<String, Long> drops = new HashMap<>();
            if (s.is(Blocks.REDSTONE_BLOCK) || s.is(Blocks.BARRIER) || s.is(Blocks.BEDROCK)) {
                return drops; // the harness's own
            }
            for (ItemStack stack : Block.getDrops(s, this.level, BlockPos.ZERO, null, null, this.silk)) {
                this.stack(stack, 1, drops);
            }
            if (s.getFluidState().isSource()) {
                liquid(s.getFluidState().getType(), 1000, drops);
            }
            CauldronFluidContent cauldron = CauldronFluidContent.getForBlock(s.getBlock());
            if (cauldron != null) {
                liquid(cauldron.fluid, 1000L * cauldron.currentLevel(s) / cauldron.maxLevel, drops);
            } else if (s.is(ModBlocks.MERCURY_CAULDRON.get())) {
                liquid(MercuryFluids.SOURCE.get(), 1000, drops);
            }
            return drops;
        }).forEach((key, count) -> add(into, key, count * times));
    }

    private static void liquid(Fluid fluid, long amount, Map<String, Long> into) {
        String name = BuiltInRegistries.FLUID.getKey(fluid).getPath().replace("flowing_", ""); // 26.4 has no flowing ones
        if (fluid != Fluids.EMPTY && !name.equals("water")) { // water is had for nothing
            add(into, "liquid " + name, amount);
        }
    }

    private void entity(Entity entity, Map<String, Long> all) {
        if (entity instanceof ExperienceOrb orb) {
            TagValueOutput saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, this.registries);
            ValueIO.saveWithoutId(orb, saved);
            CompoundTag tag = saved.buildResult();
            liquid(ExperienceFluids.SOURCE.get(), (long) ExperienceFluids.millibuckets(Nbt.getIntOr(tag, "Value", 0)) * Nbt.getIntOr(tag, "Count", 1), all);
            return;
        }
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, this.registries);
        ValueIO.saveWithoutId(entity, out);
        CompoundTag data = out.buildResult();
        this.walk(data, 1, all);
        if (data.contains("leash")) {
            add(all, "lead", 1); // as saved: loaded, it is on again a tick later
        }
        String type = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath();
        if (entity instanceof ItemFrame) { // picked, it gives what is in it
            add(all, id(BuiltInRegistries.ITEM.get(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()))), 1);
            return;
        }
        if (entity instanceof RopeKnotEntity knot) { // each span is told of by the knot at one of its ends
            for (BlockPos to : knot.spans()) {
                add(all, "nw:" + (knot.chains().contains(to) ? "thin_chain" : "thin_rope"), RopeSpans.ropesFor(knot.blockPosition(), to));
            }
            return;
        }
        ItemStack self = switch (type) {
            case "tied_load" -> new ItemStack(ModItems.ROPE.get()); // what it is tied up with
            case "item", "hung_item", "hung_banner", "rope_knot", "falling_block", "seat", "leash_knot" -> ItemStack.EMPTY;
            default -> {
                ItemStack pick = entity.getPickResult();
                yield pick == null ? ItemStack.EMPTY : pick;
            }
        };
        if (!self.isEmpty()) {
            add(all, id(self.getItem()), 1);
        }
        if (ChestVehicles.isTied(entity)) {
            add(all, id(ModItems.ROPE.get()), 1);
        }
    }

    void player(ServerPlayer player, Map<String, Long> all) {
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            this.stack(player.getInventory().getItem(slot), 1, all);
        }
        int level = player.experienceLevel;
        double points = level <= 16 ? level * (level + 6) : level <= 31 ? 2.5 * level * level - 40.5 * level + 360 : 4.5 * level * level - 162.5 * level + 2220;
        liquid(ExperienceFluids.SOURCE.get(), ExperienceFluids.millibuckets((int) points + Math.round(player.experienceProgress * player.getXpNeededForNextLevel())), all);
        this.stack(player.containerMenu.getCarried(), 1, all);
        this.menu(player.inventoryMenu, all);
        if (player.containerMenu != player.inventoryMenu) {
            this.stack(player.inventoryMenu.getCarried(), 1, all);
            this.menu(player.containerMenu, all);
        }
    }

    /** What lies in a screen's own slots (a crafting grid), given back when it closes. */
    private void menu(AbstractContainerMenu menu, Map<String, Long> all) {
        Map<Container, Set<Integer>> seen = new IdentityHashMap<>();
        for (Slot slot : menu.slots) {
            Container container = slot.container;
            if (menu instanceof SorterMenu && slot.index == SorterMenu.GEAR_SLOT) {
                continue; // the block entity's own, counted there
            }
            if (container instanceof Inventory || container instanceof BlockEntity || container instanceof Entity || container instanceof ResultContainer
                    || container instanceof net.minecraft.world.CompoundContainer || slot instanceof StorageMenu.StorageSlot
                    || menu instanceof SorterMenu && (slot.index < SorterMenu.GEAR_SLOT || slot.index == SorterMenu.SAMPLE_SLOT
                            || slot.index >= SorterMenu.DENY_SLOT && slot.index < SorterMenu.DENY_SLOT + SorterBlockEntity.DENY_SLOTS)) {
                continue;
            }
            if (seen.computeIfAbsent(container, c -> new java.util.HashSet<>()).add(slot.getContainerSlot())) {
                this.stack(slot.getItem(), 1, all);
            }
        }
    }

    void stack(ItemStack stack, long times, Map<String, Long> all) {
        if (stack.isEmpty()) {
            return;
        }
        if (stack.getComponentsPatch().isEmpty()) {
            this.item(stack.getItem(), stack.getCount() * times, all);
        } else {
            ItemStack.CODEC.encodeStart(this.registries.createSerializationContext(NbtOps.INSTANCE), stack.copyWithCount(1))
                    .ifSuccess(tag -> this.walk(tag, stack.getCount() * times, all))
                    .ifError(error -> add(all, "UNSAVED " + stack, stack.getCount() * times));
        }
    }

    private void item(Item item, long count, Map<String, Long> all) {
        if (item == Items.AIR) {
            return;
        }
        if (item instanceof LegacySorterItem && item != ModItems.ITEM_SORTER.get()) { // set down, it is an Item Sorter with its gear in it
            String tier = id(item).replace("nw:", "").replace("_sorter", "");
            add(all, "nw:item_sorter", count);
            add(all, "nw:" + tier + "_sorter_gear", count);
            return;
        }
        if (item instanceof BucketItem bucket && bucket.content != Fluids.EMPTY && item != Items.BUCKET) {
            add(all, "bucket", count);
            liquid(bucket.content, 1000 * count, all);
            return;
        }
        Fluid bottled = dev.nookworks.fluid.Bottles.fluidOf(new ItemStack(item));
        if (bottled != null || item == Items.POTION) {
            add(all, "glass_bottle", count);
            if (bottled != null) {
                liquid(bottled, 250 * count, all);
            }
            return;
        }
        if (item instanceof BlockItem block && block.getBlock() instanceof StorageBlock barrel) { // a wooden barrel and its upgrades, however it was made
            add(all, "barrel", count);
            for (int tier = 0; tier <= barrel.tier.ordinal(); tier++) {
                add(all, "nw:" + StorageTier.values()[tier].getSerializedName() + "_storage_upgrade", count);
            }
            return;
        }
        // a lantern put out by hand; a carpet or a bed washed with Soap; a flower stood in what is no water, a twig at once
        add(all, id(item).replace("nw:unlit_", "").replaceAll("^(nw:)?[a-z_]+_(carpet|bed)$", "$2").replace("nw:dead_twig", "nw:cut_flower"), count);
    }

    static String id(Item item) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        return id.getNamespace().equals("minecraft") ? id.getPath() : id.getNamespace().equals("nookworks") ? "nw:" + id.getPath() : id.toString();
    }

    /** Walks saved data for item stacks, blocks carried whole and liquids. */
    void walk(Tag tag, long times, Map<String, Long> all) {
        if (tag instanceof ListTag list) {
            list.forEach(each -> this.walk(each, times, all));
            return;
        }
        if (!(tag instanceof CompoundTag compound)) {
            return;
        }
        long inside = times;
        String id = Nbt.getStringOr(compound, "id", "");
        if (!id.isEmpty() && compound.contains("count")) {
            Item item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElse(Items.AIR);
            if (item != Items.AIR) {
                inside = times * Nbt.getIntOr(compound, "count", 1);
                this.item(item, inside, all);
            }
        } else if (!id.isEmpty() && compound.contains("amount")) {
            Fluid fluid = BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse(id)).orElse(Fluids.EMPTY);
            liquid(fluid, times * Nbt.getIntOr(compound, "amount", 0), all);
        } else if (compound.contains("item") && compound.contains("slot") && compound.contains("count")) {
            inside = times * Nbt.getIntOr(compound, "count", 0); // a Storage Barrel's slot: one of the thing, and how many
        }
        if (compound.contains("Mercury")) {
            add(all, "liquid mercury", times * Nbt.getIntOr(compound, "Mercury", 0));
        }
        if (compound.contains("nookworks:mercury")) { // a Mercury Tank picked up
            add(all, "liquid mercury", inside * Nbt.getIntOr(compound, "nookworks:mercury", 0));
        }
        for (String key : compound.getAllKeys()) {
            if (GHOSTS.contains(key)) {
                continue;
            }
            if ((key.equals("state") || key.equals("BlockState") || key.equals("blockState")) && !(compound.get(key) instanceof ListTag)) {
                BlockState block = BlockState.CODEC.parse(this.registries.createSerializationContext(NbtOps.INSTANCE), compound.get(key)).result().orElse(null);
                if (block != null) {
                    this.worth(block, all, times);
                }
                continue;
            }
            if (compound.get(key) instanceof CompoundTag one && one.contains("id") && !one.contains("count") && (key.equals("item") || key.equals("Item"))) {
                this.item(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(Nbt.getStringOr(one, "id", ""))).orElse(Items.AIR), inside, all); // one of a thing: its count left out
            }
            if (key.equals("minecraft:bundle_contents") && compound.get(key) instanceof ListTag list) {
                for (Tag each : list) {
                    if (each instanceof CompoundTag one && one.contains("id") && !one.contains("count")) {
                        this.item(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(Nbt.getStringOr(one, "id", ""))).orElse(Items.AIR), inside, all);
                    }
                }
            }
            this.walk(compound.get(key), inside, all);
        }
    }

    static Map<String, Long> difference(Map<String, Long> before, Map<String, Long> after) {
        Map<String, Long> diff = new TreeMap<>(after);
        before.forEach((key, count) -> add(diff, key, -count));
        return diff;
    }
}

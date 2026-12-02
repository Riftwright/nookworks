package dev.nookworks.gametest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Every block of ours (and an add-on's, in a run with it) that other mods' pipes, funnels and arms put items into, as
 * they do: through 1.21.1's {@code IItemHandler}, a whole stack at once. A vanilla hopper puts one item in at a time,
 * and each is checked against the block's rules again; a Create funnel or chute hands over the whole stack in one call.
 * A rule that looks at what a place already holds ("one bottle a place") stops the hopper's second item but not the
 * funnel's stack - the Auto Brewer took 16 glass bottles into a place meant for one, and its water fill turned them into
 * one water bottle (1.20.1 port, 2026-12-01). So for each block, from no side and each face, each place, and each item
 * it takes (all items in the game, a water bottle, a worn tool and an enchanted book beside them; past 24 to a place, a
 * spread of them): a whole stack put in must come to what one at a time comes to, where it stays as it went in; a
 * simulated insert or take must
 * answer what the real one does; nothing put in may be more after it; what goes into a place its screen shows must be
 * what that screen would let a player put there, and no more of it. A block whose items changed into something else as
 * they went in (a trash can) is only listed.
 *
 * <p>One block a tick. The whole table goes to {@code funnel_audit.txt} in the run's folder.
 */
final class FunnelAuditTests {
    private FunnelAuditTests() {}

    /** Nookworks' and its add-on's blocks are audited (the add-on's runs with Nookworks' tests have both). */
    private static final Set<String> NAMESPACES = Set.of(Nookworks.MODID, "nooktech");
    /** Past this many items to a place, a spread of them is tried. */
    private static final int SPREAD = 24;
    private static final Direction[] SIDES = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    /** Our blocks with an item handler of ours, in registry order, as the registration saw them. */
    private static final Set<Block> WITH_ITEMS = new LinkedHashSet<>();

    static void listen(IEventBus modBus) {
        // last of all, once every mod's providers are in
        modBus.addListener(EventPriority.LOWEST, RegisterCapabilitiesEvent.class, event -> {
            for (Block block : BuiltInRegistries.BLOCK) {
                if (NAMESPACES.contains(BuiltInRegistries.BLOCK.getKey(block).getNamespace())
                        && event.isBlockRegistered(dev.nookworks.port.transfer.Capabilities.Item.BLOCK, block)) {
                    WITH_ITEMS.add(block);
                }
            }
        });
    }

    static void register() {
        NookworksGameTests.test("other_mods_put_whole_stacks_in_as_a_hopper_would", 1200, FunnelAuditTests::audit);
        NookworksGameTests.test("a_broken_blocks_handler_kept_by_another_mod_takes_nothing", FunnelAuditTests::gone);
    }

    /**
     * Another mod keeps the handler it was given (Create's funnels, arms and chutes, until a block beside them changes):
     * once the block is broken, what that handler is handed must stay with the other mod, not go into a block entity that
     * is no longer there (VanillaContainerWrapper#gone).
     */
    private static void gone(GameTestHelper helper) {
        BlockPos crate = new BlockPos(1, 2, 1);
        BlockPos crusher = new BlockPos(3, 2, 1);
        helper.setBlock(crate, dev.nookworks.registry.ModBlocks.CRATE.get());
        helper.setBlock(crusher, dev.nookworks.registry.ModBlocks.CRUSHER.get());
        IItemHandler crateItems = Foreign.items(helper, crate, Direction.UP);
        IItemHandler crusherItems = Foreign.items(helper, crusher, Direction.UP);
        helper.assertTrue(crateItems != null && crusherItems != null, Component.literal("a crate and a crusher offer items"));
        helper.assertTrue(crateItems.insertItem(0, new ItemStack(Items.STONE, 5), false).isEmpty(), Component.literal("a crate takes stone while it stands"));
        ItemStack ore = null;
        int place = -1;
        for (Item item : List.of(Items.RAW_IRON, Items.COBBLESTONE, Items.IRON_ORE, Items.STONE, Items.GRAVEL)) {
            for (int i = 0; i < crusherItems.getSlots() && ore == null; i++) {
                if (crusherItems.insertItem(i, new ItemStack(item, 4), true).isEmpty()) {
                    ore = new ItemStack(item, 4);
                    place = i;
                }
            }
        }
        helper.assertTrue(ore != null, Component.literal("the crusher takes something to crush"));
        helper.assertTrue(crusherItems.insertItem(place, ore.copy(), false).isEmpty(), Component.literal("the crusher takes it while it stands"));
        helper.destroyBlock(crate);
        helper.destroyBlock(crusher);
        helper.assertTrue(crateItems.insertItem(0, new ItemStack(Items.STONE, 5), false).getCount() == 5,
                Component.literal("a broken crate's handler takes no stone"));
        helper.assertTrue(crateItems.extractItem(0, 64, false).isEmpty(), Component.literal("nor gives any"));
        helper.assertTrue(crusherItems.insertItem(place, ore.copy(), false).getCount() == ore.getCount(),
                Component.literal("a broken crusher's handler takes nothing"));
        helper.assertTrue(crusherItems.extractItem(place, 64, false).isEmpty(), Component.literal("nor gives anything"));
        helper.succeed();
    }

    private static void audit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
        List<ItemStack> candidates = candidates(level);
        Player player = helper.makeMockServerPlayer(GameType.SURVIVAL);
        Deque<Block> left = new ArrayDeque<>(WITH_ITEMS);
        Map<String, Set<String>> problems = new LinkedHashMap<>();
        Map<String, Set<String>> notes = new LinkedHashMap<>();
        List<String> done = new ArrayList<>();
        helper.assertTrue(!left.isEmpty(), Component.literal("no block of ours has an item handler: the registration was not seen"));
        helper.onEachTick(() -> {
            Block block = left.poll();
            if (block == null) {
                return;
            }
            String id = BuiltInRegistries.BLOCK.getKey(block).toString();
            try {
                done.add(id + ": " + new Audit(level, pos, block.defaultBlockState(), id, player, problems, notes).run(candidates));
            } catch (Throwable e) {
                add(problems, id + ": the audit itself stopped: " + e, "-");
            } finally {
                clear(level, pos);
                level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3)).forEach(ItemEntity::discard);
            }
            if (left.isEmpty()) {
                finish(helper, problems, notes, done);
            }
        });
    }

    private static void finish(GameTestHelper helper, Map<String, Set<String>> problems, Map<String, Set<String>> notes, List<String> done) {
        List<String> lines = new ArrayList<>();
        lines.add("Problems (" + problems.size() + ")");
        problems.forEach((text, sides) -> lines.add("  " + text + "  [sides " + String.join(",", sides) + "]"));
        lines.add("");
        lines.add("Items that changed or went as they were put in (" + notes.size() + ")");
        notes.forEach((text, sides) -> lines.add("  " + text + "  [sides " + String.join(",", sides) + "]"));
        lines.add("");
        lines.add("Blocks audited (" + done.size() + ")");
        done.forEach(line -> lines.add("  " + line));
        try {
            Files.write(Path.of("funnel_audit.txt"), lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            Nookworks.LOGGER.warn("Could not write funnel_audit.txt", e);
        }
        if (problems.isEmpty()) {
            helper.succeed();
        } else {
            helper.fail(Component.literal(problems.size() + " problems, e.g. " + String.join(" | ",
                    problems.keySet().stream().limit(6).toList()) + " (all in funnel_audit.txt)"));
        }
    }

    private static void add(Map<String, Set<String>> into, String text, String side) {
        into.computeIfAbsent(text, t -> new LinkedHashSet<>()).add(side);
    }

    /** Every item's own stack, and stacks that carry what a default one lacks. */
    private static List<ItemStack> candidates(ServerLevel level) {
        List<ItemStack> all = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (item != Items.AIR) {
                all.add(new ItemStack(item));
            }
        }
        all.add(PotionContents.createItemStack(Items.POTION, Potions.WATER));
        all.add(PotionContents.createItemStack(Items.POTION, Potions.AWKWARD));
        all.add(PotionContents.createItemStack(Items.SPLASH_POTION, Potions.WATER));
        ItemStack worn = new ItemStack(Items.IRON_PICKAXE);
        worn.setDamageValue(100);
        all.add(worn);
        all.add(EnchantedBookItem.createForEnchantment(new EnchantmentInstance(
                level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.MENDING), 1)));
        return all;
    }

    private static void clear(ServerLevel level, BlockPos pos) {
        level.removeBlockEntity(pos); // so nothing is dropped as the block goes
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /** One block's audit. */
    private record Audit(ServerLevel level, BlockPos pos, BlockState state, String id, Player player,
            Map<String, Set<String>> problems, Map<String, Set<String>> notes) {

        String run(List<ItemStack> candidates) {
            int trials = 0;
            int sides = 0;
            for (Direction side : SIDES) {
                IItemHandler handler = fresh(side);
                if (handler == null) {
                    continue;
                }
                sides++;
                if (this.level.getBlockEntity(this.pos) instanceof Container container) {
                    try {
                        takes(side, handler, container);
                    } catch (Throwable e) {
                        add(this.problems, this.id + ": taking out throws " + e, side(side));
                    }
                    handler = fresh(side);
                    if (handler == null) {
                        continue;
                    }
                }
                int size = handler.getSlots();
                int[] places = size > 16 ? new int[] {0, 1, size - 1} : java.util.stream.IntStream.range(0, size).toArray();
                Map<Integer, List<ItemStack>> takes = new LinkedHashMap<>();
                for (int place : places) {
                    List<ItemStack> taken = new ArrayList<>();
                    for (ItemStack candidate : candidates) {
                        try {
                            if (handler.insertItem(place, candidate.copyWithCount(1), true).isEmpty()) {
                                taken.add(candidate);
                            }
                        } catch (Throwable e) {
                            add(this.problems, this.id + " place " + place + " " + name(candidate) + ": a simulated insert of one throws " + e, side(side));
                        }
                    }
                    takes.put(place, spread(taken));
                }
                for (Map.Entry<Integer, List<ItemStack>> entry : takes.entrySet()) {
                    for (ItemStack stack : entry.getValue()) {
                        trials++;
                        try {
                            trial(side, entry.getKey(), stack);
                        } catch (Throwable e) {
                            add(this.problems, this.id + " place " + entry.getKey() + " " + name(stack) + ": throws " + e, side(side));
                        }
                    }
                }
            }
            return sides + " sides, " + trials + " trials";
        }

        /** The block placed anew, and its handler from {@code side}. */
        private @Nullable IItemHandler fresh(@Nullable Direction side) {
            clear(this.level, this.pos);
            this.level.setBlock(this.pos, this.state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            return this.level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, this.pos, side);
        }

        private void trial(@Nullable Direction side, int place, ItemStack stack) {
            String where = this.id + " place " + place + " " + name(stack);
            int max = stack.getMaxStackSize();

            // a whole stack, as a funnel hands it over
            IItemHandler handler = fresh(side);
            if (handler == null) {
                return;
            }
            BlockEntity be = this.level.getBlockEntity(this.pos);
            Container container = be instanceof Container c ? c : null;
            ItemStack[] before = contents(container);
            int heldBefore = held(handler, container, stack);
            ItemStack simulated = handler.insertItem(place, stack.copyWithCount(max), true);
            ItemStack real = handler.insertItem(place, stack.copyWithCount(max), false);
            int whole = max - real.getCount();
            if (simulated.getCount() != real.getCount()) {
                add(this.problems, where + ": a simulated insert of " + max + " leaves " + simulated.getCount() + ", the real one " + real.getCount(), side(side));
            }
            int held = held(handler, container, stack) - heldBefore;
            if (held > whole) {
                add(this.problems, where + ": " + whole + " went in, " + held + " are there", side(side));
            } else if (held < whole) {
                add(this.notes, where + ": " + whole + " went in, " + held + " of them are there as they were", side(side));
            }
            if (container != null && be instanceof MenuProvider menus) {
                screen(side, where, container, before, menus);
            }
            ItemStack takeSimulated = handler.extractItem(place, max, true);
            ItemStack taken = handler.extractItem(place, max, false);
            if (takeSimulated.getCount() != taken.getCount() || !ItemStack.isSameItemSameComponents(takeSimulated, taken) && !taken.isEmpty()) {
                add(this.problems, where + ": a simulated take gives " + takeSimulated.getCount() + " " + name(takeSimulated)
                        + ", the real one " + taken.getCount() + " " + name(taken), side(side));
            }

            // one at a time, as a hopper does
            handler = fresh(side);
            if (handler == null) {
                return;
            }
            int ones = 0;
            while (ones < max && handler.insertItem(place, stack.copyWithCount(1), false).isEmpty()) {
                ones++;
            }
            // judged only where what went in stays as it went (a belt's top sets each thing it takes down as an item on
            // the belt, as many things as may lie there: a stack is one, so is a single item)
            if (ones != whole && held == whole) {
                add(this.problems, where + ": a stack of " + max + " puts " + whole + " in, one at a time " + ones, side(side));
            }
        }

        /**
         * Every place filled (16 of something the place takes, else cobblestone; set straight into the container, as the
         * block's own work would leave it), then everything taken out through the handler, place by place, as a funnel
         * draws it: a simulated take must answer what the real one gives, and what the real one gives must be what left
         * the block - no more (made out of nothing), no less (lost on the way).
         */
        private void takes(@Nullable Direction side, IItemHandler handler, Container container) {
            for (int i = 0; i < container.getContainerSize(); i++) {
                ItemStack fill = new ItemStack(Items.COBBLESTONE, 16);
                for (Item item : List.of(Items.COAL, Items.RAW_IRON, Items.WHEAT, Items.GLASS_BOTTLE, Items.BONE_MEAL, Items.OAK_LOG)) {
                    if (container.canPlaceItem(i, new ItemStack(item))) {
                        fill = new ItemStack(item, Math.min(16, new ItemStack(item).getMaxStackSize()));
                        break;
                    }
                }
                container.setItem(i, fill);
            }
            for (int place = 0; place < handler.getSlots(); place++) {
                long before = total(container);
                ItemStack simulated = handler.extractItem(place, 64, true);
                ItemStack taken = handler.extractItem(place, 64, false);
                long gone = before - total(container);
                if (simulated.getCount() != taken.getCount() || !taken.isEmpty() && !ItemStack.isSameItemSameComponents(simulated, taken)) {
                    add(this.problems, this.id + " place " + place + ": a simulated take gives " + simulated.getCount() + " " + name(simulated)
                            + ", the real one " + taken.getCount() + " " + name(taken), side(side));
                }
                if (gone != taken.getCount()) {
                    add(this.problems, this.id + " place " + place + ": a take gives " + taken.getCount() + " " + name(taken) + ", "
                            + gone + " left the block", side(side));
                }
            }
        }

        private static long total(Container container) {
            long count = 0;
            for (int i = 0; i < container.getContainerSize(); i++) {
                count += container.getItem(i).getCount();
            }
            return count;
        }

        /** What went into a place the block's screen shows must be what the screen lets a player put there, and as many. */
        private void screen(@Nullable Direction side, String where, Container container, ItemStack[] before, MenuProvider menus) {
            AbstractContainerMenu menu;
            try {
                menu = menus.createMenu(0, this.player.getInventory(), this.player);
            } catch (Throwable e) {
                return; // a screen that wants more than a mock player to open: not judged
            }
            if (menu == null) {
                return;
            }
            for (int i = 0; i < container.getContainerSize() && i < before.length; i++) {
                ItemStack now = container.getItem(i);
                if (ItemStack.matches(now, before[i]) || now.isEmpty()) {
                    continue;
                }
                for (Slot slot : menu.slots) {
                    // a slot never active is only drawn (a Sorter shows what it holds so), never clicked
                    if (slot.container == container && slot.getContainerSlot() == i && slot.isActive()) {
                        if (!slot.mayPlace(now)) {
                            add(this.problems, where + ": goes into container slot " + i + ", where its screen takes no " + name(now), side(side));
                        } else if (now.getCount() > slot.getMaxStackSize(now)) {
                            add(this.problems, where + ": " + now.getCount() + " go into container slot " + i + ", where its screen takes "
                                    + slot.getMaxStackSize(now), side(side));
                        }
                    }
                }
            }
        }

        private static ItemStack[] contents(@Nullable Container container) {
            if (container == null) {
                return new ItemStack[0];
            }
            ItemStack[] all = new ItemStack[container.getContainerSize()];
            for (int i = 0; i < all.length; i++) {
                all[i] = container.getItem(i).copy();
            }
            return all;
        }

        /** How many of {@code stack} the block holds: in its container if it is one, else in what the handler shows. */
        private static int held(IItemHandler handler, @Nullable Container container, ItemStack stack) {
            int count = 0;
            if (container != null) {
                for (int i = 0; i < container.getContainerSize(); i++) {
                    ItemStack in = container.getItem(i);
                    count += ItemStack.isSameItemSameComponents(in, stack) ? in.getCount() : 0;
                }
                return count;
            }
            for (int i = 0; i < handler.getSlots(); i++) {
                ItemStack in = handler.getStackInSlot(i);
                count += ItemStack.isSameItemSameComponents(in, stack) ? in.getCount() : 0;
            }
            return count;
        }

        /** All of them, or past {@link #SPREAD} the odd ones out (stack sizes, components, containers) and a spread of the rest. */
        private static List<ItemStack> spread(List<ItemStack> taken) {
            if (taken.size() <= SPREAD) {
                return taken;
            }
            List<ItemStack> picked = new ArrayList<>();
            Set<Integer> sizes = new java.util.HashSet<>();
            for (ItemStack stack : taken) {
                boolean odd = sizes.add(stack.getMaxStackSize()) || !stack.getComponentsPatch().isEmpty()
                        || stack.is(Items.GLASS_BOTTLE) || stack.is(Items.BUCKET) || stack.is(Items.BOWL) || stack.is(Items.WATER_BUCKET);
                if (odd && picked.size() < SPREAD / 2) {
                    picked.add(stack);
                }
            }
            int room = SPREAD - picked.size();
            for (int i = 0; i < room; i++) {
                ItemStack stack = taken.get(i * taken.size() / room);
                if (!picked.contains(stack)) {
                    picked.add(stack);
                }
            }
            return picked;
        }

        private static String name(ItemStack stack) {
            String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            return stack.getComponentsPatch().isEmpty() ? id : id + "{...}";
        }

        private static String side(@Nullable Direction side) {
            return side == null ? "none" : side.getName();
        }
    }
}

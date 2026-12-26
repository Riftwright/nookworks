package dev.nookworks.sorter;

import java.util.HashSet;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import dev.nookworks.block.SorterBlock;
import dev.nookworks.registry.ModBlockEntities;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import dev.nookworks.port.storage.ContainerHelper;
import dev.nookworks.port.core.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import dev.nookworks.port.storage.ValueInput;
import dev.nookworks.port.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import dev.nookworks.port.transfer.Capabilities;
import dev.nookworks.port.transfer.ResourceHandler;
import dev.nookworks.port.transfer.ItemResource;
import dev.nookworks.port.transfer.ItemUtil;
import dev.nookworks.port.transfer.WorldlyContainerWrapper;
import dev.nookworks.port.transfer.Transaction;
import dev.nookworks.port.core.PreRemoveSideEffects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.HolderLookup;
import dev.nookworks.port.storage.ValueIO;

/**
 * Item Sorter logic. Five input slots, as a hopper has (hoppers feed it from any side), which it also fills itself from
 * the container above it, as a hopper draws from the block over it - one kind of item at a time; the other slots are
 * for what is put in, so a crafter's result and what its recipe leaves (a sunflower's dye and its seeds) both go in
 * (the user, 2026-11-24: one slot took the dye and the seeds fell out on the ground). Every so often - a hopper's pace, or faster with a Sorter Gear in
 * its gear slot ({@link SorterGear}) - it moves a batch to the registered or the other outlet: into the inventory on
 * that side if there is one (waiting if it is full), otherwise spat out like a dropper (waiting if the outlet is
 * blocked by a solid block). While it waits it draws nothing more in: what is still to sort stays in the chest above.
 * <p>
 * What it is never to take in stays above too (the user, 2026-10-08: "設定したアイテムは、ソーターで引かなくなる（ソーター
 * の上のチェストに残る）"): what its Keep Out row names, and what the inventory it would go to can never hold - a bundle
 * or a shulker box bound for a Storage Barrel, which takes neither (a bundle held so stopped the sorter for good). A
 * hopper cannot put either in, and one it holds already goes back up.
 */
public class SorterBlockEntity extends BlockEntity implements PreRemoveSideEffects, WorldlyContainer, MenuProvider, dev.nookworks.block.entity.Named, dev.nookworks.feature.DrawRights.Owned {
    /** Room for the bigger sorter; each uses {@link SorterTier#filterSlots} of them. */
    public static final int FILTER_SLOTS = 18;
    /** The Keep Out row: what the sorter never takes in. */
    public static final int DENY_SLOTS = 8;
    /** The input's slots: a hopper's five. Saves from before 1.9 hold the first alone. */
    public static final int INPUT_SLOTS = 5;
    private static final int[] INPUT = {0, 1, 2, 3, 4};

    private final NonNullList<ItemStack> input = NonNullList.withSize(INPUT_SLOTS, ItemStack.EMPTY);
    private final SimpleContainer filter = new SimpleContainer(FILTER_SLOTS) {
        @Override
        public void setChanged() {
            super.setChanged();
            SorterBlockEntity.this.setChanged();
        }
    };
    /** The Sorter Gear fitted, if any: one, in a slot of its own. */
    private final SimpleContainer gear = new SimpleContainer(1) {
        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return stack.getItem() instanceof SorterGearItem;
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public void setChanged() {
            super.setChanged();
            SorterBlockEntity.this.setChanged();
        }
    };
    /** The Keep Out row: ghosts, as the filter's are. */
    private final SimpleContainer deny = new SimpleContainer(DENY_SLOTS) {
        @Override
        public void setChanged() {
            super.setChanged();
            SorterBlockEntity.this.setChanged();
        }
    };
    private final SorterSettings settings = new SorterSettings();
    private int cooldown;
    /**
     * The inventory on each side - the container above, the two outlets - as NeoForge keeps it until it changes: asked
     * afresh each beat, with the verdict on what lies further down the line (which is not kept: a stale one would hold
     * or misroute an item). Made as first asked.
     */
    @SuppressWarnings("unchecked")
    private final @Nullable BlockCapabilityCache<ResourceHandler<ItemResource>, @Nullable Direction>[] sides = new BlockCapabilityCache[6];

    /**
     * Who set it down, as {@link dev.nookworks.feature.DrawRights} records it; null for one set down before owners were
     * kept. What it does is counted to them (the pack's quests: dev.nookworks.feature.OwnerCredits, given at their next
     * login if they are away).
     */
    private java.util.@org.jspecify.annotations.Nullable UUID owner;
    private final dev.nookworks.feature.DrawRights drawRights = new dev.nookworks.feature.DrawRights();

    @Override
    public java.util.@org.jspecify.annotations.Nullable UUID owner() {
        return this.owner;
    }

    @Override
    public void setOwner(java.util.@org.jspecify.annotations.Nullable UUID owner) {
        this.owner = owner;
        this.setChanged();
    }

    @Override
    public dev.nookworks.feature.DrawRights drawRights() {
        return this.drawRights;
    }

    public SorterBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SORTER.get(), pos, state);
    }

    public Container filter() {
        return this.filter;
    }

    /** The Keep Out row. */
    public Container deny() {
        return this.deny;
    }

    /**
     * Whether the Keep Out row keeps {@code stack} out: it names it, as the filter would catch it (the same item; a
     * Precision Sorter's Exact switch asks for the same condition too) - or, the row turned round
     * ({@link SorterSettings#KEEP_OUT_OTHERS}), it does not, and with nothing in the row nothing comes in.
     */
    public boolean denies(ItemStack stack) {
        boolean named = false;
        for (int i = 0; i < DENY_SLOTS && !named; i++) {
            named = this.settings.matches(stack, this.deny.getItem(i));
        }
        return named != this.settings.get(SorterSettings.KEEP_OUT_OTHERS);
    }

    /** The outlet {@code stack} would leave by. */
    private Direction outletFor(ItemStack stack) {
        BlockState state = this.getBlockState();
        return this.isRegistered(stack) ? SorterBlock.registeredSide(state) : SorterBlock.otherSide(state);
    }

    /** Whether the sorter is never to take {@code stack} in: kept out, or bound for an inventory that cannot hold it. */
    private boolean keepsOut(ServerLevel level, ItemStack stack) {
        Direction outlet = this.outletFor(stack);
        return this.denies(stack) || refuses(level, this.worldPosition, outlet, stack, this.itemsOn(level, outlet));
    }

    /** The inventory on {@code side}, as kept ({@link #sides}); none in a chunk not loaded, which is not loaded for it. */
    private @Nullable ResourceHandler<ItemResource> itemsOn(ServerLevel level, Direction side) {
        int i = side.ordinal();
        if (this.sides[i] == null) {
            this.sides[i] = BlockCapabilityCache.create(Capabilities.Item.BLOCK, level, this.worldPosition.relative(side),
                    side.getOpposite(), () -> !this.isRemoved(), () -> {});
        }
        return this.sides[i].getCapability();
    }

    /** The gear slot. */
    public Container gearSlot() {
        return this.gear;
    }

    /** How fast it works: its gear's pace, or a hopper's with none. */
    public SorterGear speed() {
        return SorterGearItem.of(this.gear.getItem(0));
    }

    public SorterSettings settings() {
        return this.settings;
    }

    public SorterTier sorterTier() {
        return this.tier();
    }

    public boolean isRegistered(ItemStack stack) {
        boolean caught = false;
        for (int i = 0; i < this.tier().filterSlots; i++) {
            if (this.settings.matches(stack, this.filter.getItem(i))) {
                caught = true;
                break;
            }
        }
        return this.settings.sortsAsRegistered(caught);
    }

    private SorterTier tier() {
        return this.getBlockState().getBlock() instanceof SorterBlock block ? block.tier : SorterTier.ITEM;
    }

    /** The least ticks between two of a sorter's clicks; and then only half the time (hoppers are silent). */
    public static final int CLICK_GAP = 40;
    private long lastClick = Long.MIN_VALUE / 2;

    /**
     * A small click as it sends something on, now and then: at most once in {@link #CLICK_GAP} ticks and half of those
     * times, so a sorter at work is heard without ticking at every item (the user, 2026-11-10, of the sound session's
     * survey: no sorter made a sound).
     */
    private void clickNowAndThen(ServerLevel level, BlockPos pos) {
        long now = level.getGameTime();
        if (now - this.lastClick >= CLICK_GAP) {
            this.lastClick = now;
            if (level.getRandom().nextBoolean()) {
                level.playSound(null, pos, dev.nookworks.registry.ModSounds.SORTER_SORT.get(), net.minecraft.sounds.SoundSource.BLOCKS,
                        1.0F, 0.95F + level.getRandom().nextFloat() * 0.1F);
            }
        }
    }

    /** Where its redstone mode is saved (since 1.7). */
    private static final String REDSTONE_KEY = "redstone_mode";
    /**
     * How it answers redstone, set in its screen's Settings tab as a machine's is (the user, 2026-11-14: 「機械と同じような
     * GUI出るんだから、設定タブでそろえたほうがよくない？」): a new one stops while powered.
     */
    private dev.nookworks.machine.RedstoneMode redstone = dev.nookworks.machine.RedstoneMode.DEFAULT;

    public dev.nookworks.machine.RedstoneMode redstoneMode() {
        return this.redstone;
    }

    public void setRedstoneMode(dev.nookworks.machine.RedstoneMode mode) {
        this.redstone = mode;
        this.setChanged();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SorterBlockEntity sorter) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        if (state.getBlock() instanceof LegacySorterBlock legacy) {
            sorter.becomeItemSorter(server, pos, state, legacy.gear);
            return;
        }
        SorterGear gear = sorter.speed();
        if (state.getValue(SorterBlock.GEAR) != gear) { // the front shows the gear fitted
            level.setBlock(pos, state.setValue(SorterBlock.GEAR, gear), Block.UPDATE_CLIENTS);
        }
        if (--sorter.cooldown > 0) {
            return;
        }
        // its redstone mode (the Settings tab, as a machine's): nothing drawn in or sent on. The signal is read only when
        // it matters - on its beat, and not for a sorter that runs whatever it is (every sorter from before 1.7): read
        // every tick of every sorter, it was work 1.6 never did (1.7 review)
        var mode = sorter.redstone;
        if (mode != dev.nookworks.machine.RedstoneMode.ALWAYS
                && (mode == dev.nookworks.machine.RedstoneMode.NEVER || !mode.allows(level.hasNeighborSignal(pos)))) {
            sorter.cooldown = 0; // asked again next tick
            return;
        }
        sorter.cooldown = gear.interval;
        // one batch a beat, from the first slot that can send one; a slot whose outlet is full or blocked waits, and
        // while any does nothing more is drawn in
        boolean waiting = false;
        for (int slot = 0; slot < INPUT_SLOTS; slot++) {
            ItemStack stack = sorter.input.get(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (sorter.keepsOut(server, stack)) {
                // kept out since it came in, or bound for an inventory that cannot hold it: back up where it came from
                // (an older sorter held a bundle for a Storage Barrel for good), or held, waiting, with nowhere to put it
                if (!sorter.giveBack(server, slot)) {
                    waiting = true;
                }
                continue;
            }
            Direction side = sorter.outletFor(stack);
            int batch = gear.batch;
            if (gear.interval < THROW_INTERVAL && sorter.throwsOut(server, pos, side)) {
                // Thrown out on the ground, not handed over: at a fast gear's pace that is a stream of item entities
                // (a Velarium gear, twenty stacks a second) for the server to carry. Thrown ones go at a hopper's beat,
                // as many at a time as the gear moves in it, up to a stack.
                batch = Math.min(stack.getMaxStackSize(), gear.batch * THROW_INTERVAL / gear.interval);
                sorter.cooldown = THROW_INTERVAL;
            }
            int offered = Math.min(batch, stack.getCount());
            int moved = sorter.output(server, pos, side, stack.copyWithCount(offered));
            if (moved > 0) {
                dev.nookworks.feature.OwnerCredits.custom(server, sorter.owner, dev.nookworks.registry.ModStats.ITEMS_SORTED, moved);
                stack.shrink(moved);
                sorter.setChanged();
                sorter.clickNowAndThen(server, pos);
            }
            if (moved < offered) {
                waiting = true; // the outlet is full or blocked: it keeps what it has
            }
            if (moved > 0) {
                break; // this beat's batch
            }
        }
        if (waiting) {
            return; // draws nothing more in until that goes
        }
        // Then the next batch from the container above, at the same pace: what the gear moves in a beat of this length
        // (a thrown beat is a hopper's, and moves as many as the gear does in one).
        sorter.drawFromAbove(server, pos, gear.batch * sorter.cooldown / gear.interval);
    }

    /**
     * Draws up to {@code most} items into the input from the container above, through its bottom face, as a hopper
     * draws from the block over it: the first thing that container gives out, as many of it as fit in the slot - or,
     * with something left in the input, more of that alone. Any container with NeoForge's item capability: a chest, a
     * barrel, a Storage Barrel, a hopper, another mod's. A Sorter above gives nothing out (what it holds only ever goes
     * sideways), nor does a Trash Can, which holds nothing; nor is a crafter drawn from, whose grid is its recipe (one
     * facing down crafts into the sorter). Claims are not asked, as a hopper does not ask: claim mods
     * claim whole columns, so a sorter under a claimed chest stands on that claim (docs/compat.md). What it keeps out
     * ({@link #keepsOut}) it passes over, and it stays in the container.
     */
    private void drawFromAbove(ServerLevel level, BlockPos pos, int most) {
        BlockPos above = pos.above();
        if (most <= 0 || !level.isLoaded(above)) {
            return; // over the top of the world (the rest of the column is the sorter's own chunk, loaded)
        }
        if (level.getBlockEntity(above) instanceof CrafterBlockEntity) {
            // A crafter's grid is its recipe, not a store: one set over a sorter, facing down, crafts into it. Drawn
            // from, its ingredients went off to be sorted and filled the one-slot input, and what it crafted fell out
            // on the ground (the user, 2026-11-24: 「自動作業台から搬出されたアイテム、ソーターが受け入れない」)
            return;
        }
        var handler = this.itemsOn(level, Direction.UP);
        if (handler == null) {
            return;
        }
        // into the first slot, one kind at a time: with anything held, more of that alone, and only when it is all
        // that is held (the other slots are for what is put in)
        ItemStack held = this.input.get(0);
        for (int slot = 1; slot < INPUT_SLOTS; slot++) {
            if (!this.input.get(slot).isEmpty()) {
                return;
            }
        }
        Set<ItemResource> left = Set.of(); // what is kept out, asked once each a pass: a big store full of one thing asked it a slot
        for (int index = 0; index < handler.size(); index++) {
            ItemResource resource = handler.getResource(index);
            if (resource.isEmpty() || !held.isEmpty() && !resource.matches(held) || left.contains(resource)) {
                continue;
            }
            if (held.isEmpty() && this.keepsOut(level, resource.toStack(1))) {
                if (left.isEmpty()) {
                    left = new HashSet<>();
                }
                left.add(resource);
                continue; // left where it is
            }
            int room = Math.min(most, resource.getMaxStackSize() - (held.isEmpty() ? 0 : held.getCount()));
            if (room <= 0) {
                return; // the input is a full stack already
            }
            try (Transaction transaction = Transaction.openRoot()) {
                int taken = handler.extract(resource, room, transaction);
                if (taken > 0) {
                    transaction.commit();
                    if (held.isEmpty()) {
                        this.input.set(0, resource.toStack(taken));
                    } else {
                        held.grow(taken);
                    }
                    this.setChanged();
                    return;
                }
            } // nothing given out of this one (a furnace's fuel, say): on to the next
        }
    }

    /**
     * Puts what an input slot holds back into the container above, as much as it takes; true once the slot is empty. With
     * no container there, or one that takes nothing in from below, it stays. Only into one that holds what it takes, so
     * that it could be drawn back out: a Trash Can on top takes everything and keeps nothing, and what had come in by a
     * side - from a hopper, a pipe - went into it for good (r10, items going missing).
     */
    private boolean giveBack(ServerLevel level, int slot) {
        if (level.getBlockEntity(this.worldPosition.above()) instanceof CrafterBlockEntity) {
            return false; // a crafter's grid is its recipe: seeds put back there stopped its crafting (r23 self-review)
        }
        var handler = this.itemsOn(level, Direction.UP);
        if (handler == null) {
            return false;
        }
        ItemStack held = this.input.get(slot);
        ItemResource resource = ItemResource.of(held);
        try (Transaction transaction = Transaction.openRoot()) {
            int put = handler.insert(resource, held.getCount(), transaction);
            if (put <= 0) {
                return false;
            }
            try (Transaction asked = Transaction.open(transaction)) {
                if (handler.extract(resource, put, asked) < put) {
                    return false; // swallowed, not held: it stays here
                }
            } // only asked: what was put in stays put
            transaction.commit();
            this.input.set(slot, put < held.getCount() ? held.copyWithCount(held.getCount() - put) : ItemStack.EMPTY);
            this.setChanged();
            return put == held.getCount();
        }
    }

    /**
     * Whether the inventory on {@code side} could never hold {@code stack}: one is there, and none of its slots
     * would take that item - a Storage Barrel and a bundle or a shulker box, a shulker box and another, a Sorter and what
     * it keeps out. Every slot is asked, however many: the first that would take it ends it, a refused kind is asked about
     * once a pass, and a long store that kept its answer to itself had a bundle drawn in for it and held for good. A full one does not refuse (it waits for room), nor does open ground,
     * a solid block or a chunk not loaded. {@code handler} is that inventory, as found there (none for nothing there).
     */
    public static boolean refuses(ServerLevel level, BlockPos pos, Direction side, ItemStack stack, @Nullable ResourceHandler<ItemResource> handler) {
        BlockPos target = pos.relative(side);
        if (handler == null) {
            return false;
        }
        ItemResource resource = ItemResource.of(stack);
        int asked = handler.size();
        // A sided container's own rule for that face, which the wrapper's isValid does not ask: a shulker box keeps
        // shulker boxes out only there, and a Sorter what it keeps out. Unasked, a sorter feeding one drew such an item
        // in and held it for good, sorting nothing more. A ring of sorters asking each other stops asking at its depth.
        int[] depth = DEPTH.get();
        WorldlyContainer sided = handler instanceof WorldlyContainerWrapper && depth[0] < MAX_DEPTH
                && level.getBlockEntity(target) instanceof WorldlyContainer worldly ? worldly : null;
        int[] slots = sided != null ? sided.getSlotsForFace(side.getOpposite()) : null;
        depth[0]++;
        try {
            if (sided instanceof SorterBlockEntity next) {
                // the same answer for each of its five slots: asked once, not once a slot - down a line of sorters that
                // was five to the power of the sorters after it, every beat (r23 self-review)
                return next.keepsOut(level, stack);
            }
            for (int index = 0; index < asked; index++) {
                if (handler.isValid(index, resource) && (sided == null || index >= slots.length
                        || sided.canPlaceItemThroughFace(slots[index], stack, side.getOpposite()))) {
                    return false;
                }
            }
        } finally {
            depth[0]--;
        }
        return true;
    }

    /** How deep {@link #refuses} is in sorters asking the sorters they feed (one thread a level, so one count each). */
    private static final ThreadLocal<int[]> DEPTH = ThreadLocal.withInitial(() -> new int[1]);
    private static final int MAX_DEPTH = 8;

    /** An old tiered sorter: it is an Item Sorter now, with the gear its tier was, keeping its filter and its load. */
    private void becomeItemSorter(ServerLevel level, BlockPos pos, BlockState state, SorterGear was) {
        if (this.gear.getItem(0).isEmpty()) {
            this.gear.setItem(0, gearItem(was));
        }
        level.setBlock(pos, ModBlocks.ITEM_SORTER.get().withPropertiesOf(state).setValue(SorterBlock.GEAR, was), Block.UPDATE_ALL);
    }

    /** The Sorter Gear item for {@code gear} (nothing for NONE). */
    public static ItemStack gearItem(SorterGear gear) {
        return switch (gear) {
            case NONE -> ItemStack.EMPTY;
            case GOLD -> new ItemStack(ModItems.GOLD_SORTER_GEAR.get());
            case DIAMOND -> new ItemStack(ModItems.DIAMOND_SORTER_GEAR.get());
            case NETHERITE -> new ItemStack(ModItems.NETHERITE_SORTER_GEAR.get());
            case VELARIUM -> new ItemStack(ModItems.VELARIUM_SORTER_GEAR.get());
        };
    }

    /** Ticks between throws onto the ground: a hopper's beat, whatever the gear. */
    static final int THROW_INTERVAL = SorterGear.NONE.interval;

    /** Whether nothing stands in the cell at {@code pos} that a thrown thing would meet (PORT: with a context, MachineIO.shapeAt). */
    private static boolean open(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos, net.minecraft.world.phys.shapes.CollisionContext.empty()).isEmpty();
    }

    /** Whether the outlet on {@code side} throws onto the ground: loaded, open, and no inventory there. */
    private boolean throwsOut(ServerLevel level, BlockPos pos, Direction side) {
        BlockPos target = pos.relative(side);
        return level.isLoaded(target) && this.itemsOn(level, side) == null
                && open(level, target) && cartAt(level, target, side) == null;
    }

    /**
     * An entity holding items at {@code target} - a chest or hopper minecart on a rail, a chest boat, another mod's cart
     * with NeoForge's automation handler (r23 self-review: only vanilla containers were found) - as a hopper or a dropper
     * finds one where no block holds items (the 2026-11-24 audit: a sorter threw onto the rail what a hopper would have
     * put in the cart).
     */
    private static @Nullable ResourceHandler<ItemResource> cartAt(ServerLevel level, BlockPos target, Direction side) {
        return dev.nookworks.machine.MachineIO.itemsAt(level, target, side.getOpposite());
    }

    /**
     * Sends {@code stack} out through {@code side}: into the container there, or a minecart or boat holding items, or
     * thrown onto open ground. Returns how
     * many went out - none while the outlet is blocked, a rail with no cart on it, or in a chunk not loaded.
     */
    private int output(ServerLevel level, BlockPos pos, Direction side, ItemStack stack) {
        BlockPos target = pos.relative(side);
        if (!level.isLoaded(target)) {
            return 0; // the outlet is in an unloaded chunk: wait rather than load it
        }
        var handler = this.itemsOn(level, side);
        if (handler != null) {
            ItemStack rest = ItemUtil.insertItemReturnRemaining(handler, stack, false, null);
            return stack.getCount() - rest.getCount();
        }
        if (!open(level, target)) {
            return 0; // blocked outlet: wait
        }
        var cart = cartAt(level, target, side);
        if (cart != null) {
            ItemStack rest = ItemUtil.insertItemReturnRemaining(cart, stack.copy(), false, null);
            return stack.getCount() - rest.getCount(); // a full cart: wait, as for a full chest
        }
        if (!dev.nookworks.machine.MachineIO.entitiesLoaded(level, target)) {
            return 0; // a cart there may not be in yet
        }
        ItemStack onto = dev.nookworks.machine.MachineIO.ontoRail(level, target, stack);
        if (onto != null) {
            return stack.getCount() - onto.getCount(); // landing on a rail: into a cart there, else wait for the next
        }
        Vec3 face = Vec3.atCenterOf(pos).add(side.getStepX() * 0.7, 0.0, side.getStepZ() * 0.7);
        DefaultDispenseItemBehavior.spawnItem(level, stack, 6, side, face);
        return stack.getCount();
    }

    /** Broken, it drops what it held and its gear (the filter holds only ghosts). */
    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        PreRemoveSideEffects.super.preRemoveSideEffects(pos, state);
        if (this.level != null && !this.level.isClientSide()) {
            Containers.dropContents(this.level, pos, this.gear);
        }
    }

    @Override
    public Component getDisplayName() {
        return this.getName();
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new SorterMenu(containerId, inventory, this.filter, this.gear, this.deny, this, this.worldPosition, this.tier(), this.settings);
    }

    @Override
    public void writeClientSideData(AbstractContainerMenu menu, RegistryFriendlyByteBuf buffer) {
        buffer.writeEnum(this.tier());
        buffer.writeBlockPos(this.worldPosition);
    }

    @Override
    protected void saveAdditional(CompoundTag portTag, HolderLookup.Provider portLookup) {
        ValueOutput output = ValueIO.output(this, portTag, portLookup); // PORT: 1.21.1 hands a tag
        super.saveAdditional(portTag, portLookup);
        ContainerHelper.saveAllItems(output, this.input);
        ContainerHelper.saveAllItems(output.child("Filter"), this.filter.getItems());
        ContainerHelper.saveAllItems(output.child("Gear"), this.gear.getItems());
        if (!this.deny.isEmpty()) { // a sorter with none saves as one from before the row did
            ContainerHelper.saveAllItems(output.child("Deny"), this.deny.getItems());
        }
        this.settings.save(output.child("Settings"));
        output.storeNullable("owner", net.minecraft.core.UUIDUtil.CODEC, this.owner);
        if (this.redstone != dev.nookworks.machine.RedstoneMode.ALWAYS) {
            // as a sorter from before loads with none: an old one saves as it was
            this.redstone.save(output, REDSTONE_KEY);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag portTag, HolderLookup.Provider portLookup) {
        ValueInput input = ValueIO.input(this, portTag, portLookup); // PORT: 1.21.1 hands a tag
        super.loadAdditional(portTag, portLookup);
        // loaded over what it held, not added to it (a /data merge or block data on an item: a slot not in the data kept
        // its old stack - the dupe and loss audit)
        this.input.clear();
        this.filter.getItems().clear();
        this.deny.getItems().clear();
        this.gear.getItems().clear();
        ContainerHelper.loadAllItems(input, this.input);
        input.child("Filter").ifPresent(f -> ContainerHelper.loadAllItems(f, this.filter.getItems()));
        input.child("Deny").ifPresent(d -> ContainerHelper.loadAllItems(d, this.deny.getItems()));
        input.child("Settings").ifPresent(this.settings::load);
        this.owner = input.read("owner", net.minecraft.core.UUIDUtil.CODEC).orElse(null);
        // a sorter from before had no mode and ran whatever the signal: so it goes on (one built into a redstone
        // contraption is not stopped by an update); a new one stops while powered, as a machine does
        this.redstone = dev.nookworks.machine.RedstoneMode.load(input, REDSTONE_KEY, dev.nookworks.machine.RedstoneMode.ALWAYS);
        if (this.settings.get(SorterSettings.MATCH_TAGS)) {
            // A 0.2.0 Precision Sorter with its Tags switch on, where every entry stood for all of its tags at once: each
            // becomes the entry for the one tag it was meant for (planks for a plank), or stays its item where none is.
            for (int i = 0; i < FILTER_SLOTS; i++) {
                ItemStack entry = this.filter.getItem(i);
                var tag = entry.isEmpty() || SorterTags.of(entry) != null ? null : SorterTags.bestFor(entry);
                if (tag != null) {
                    this.filter.setItem(i, SorterTags.entry(entry, tag));
                }
            }
            this.settings.clear(SorterSettings.MATCH_TAGS);
        }
        var gear = input.child("Gear");
        if (gear.isPresent()) {
            ContainerHelper.loadAllItems(gear.get(), this.gear.getItems());
        } else if (input.child("Filter").isPresent() && this.getBlockState().is(ModBlocks.PRECISION_SORTER.get())) {
            // A Precision Sorter from 0.2.0, when it moved a stack a tick of itself: its Velarium is a gear now.
            this.gear.setItem(0, gearItem(SorterGear.VELARIUM));
        }
    }

    // ---- WorldlyContainer: the input's slots, from every side ----

    @Override
    public int[] getSlotsForFace(Direction side) {
        return INPUT;
    }

    /** Anything, from any side - but what the sorter keeps out ({@link #keepsOut}), which stays in the hopper or pipe. */
    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction side) {
        return !(this.level instanceof ServerLevel server) || !this.keepsOut(server, stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return false;
    }

    @Override
    public int getContainerSize() {
        return INPUT_SLOTS;
    }

    @Override
    public boolean isEmpty() {
        return this.input.stream().allMatch(ItemStack::isEmpty);
    }

    @Override
    public ItemStack getItem(int slot) {
        return this.input.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int count) {
        ItemStack taken = ContainerHelper.removeItem(this.input, slot, count);
        this.setChanged();
        return taken;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(this.input, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        this.input.set(slot, stack);
        this.setChanged();
    }

    @Override
    public boolean stillValid(Player player) {
        return Container.stillValidBlockEntity(this, player);
    }

    @Override
    public void clearContent() {
        this.input.clear();
    }
}

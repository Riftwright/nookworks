package dev.nookworks.recycling;

import dev.nookworks.machine.MachineBlockEntity;
import dev.nookworks.machine.MachineIO;
import dev.nookworks.machine.MachineInfo;
import dev.nookworks.machine.MachineLayout;
import dev.nookworks.machine.MachineStatus;
import dev.nookworks.machine.MachineTuning;
import dev.nookworks.machine.OutputRetry;
import dev.nookworks.registry.ModRecycling;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import dev.nookworks.port.storage.ValueInput;
import dev.nookworks.port.storage.ValueOutput;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.HolderLookup;
import dev.nookworks.port.storage.ValueIO;

/**
 * Recycler (the lower block of the two): metal junk ({@link RecyclingRecipe}) into scrap - or gold into gold nuggets -
 * at 40 FE/t, a piece taking as long as its metal asks ({@link RecyclingRecipe#ticks()}: a rail a second, a chestplate
 * six). What goes in comes through the intake on top (or any side of either block); what
 * comes out goes into the container below or drops out. Two output slots, so scrap and gold nuggets can wait side by side.
 */
public class RecyclerBlockEntity extends MachineBlockEntity implements MachineInfo {
    public static final int FE_PER_TICK = 40;
    public static final int TICKS_PER_PIECE = 80;
    public static final int CAPACITY = 20_000;
    public static final int INPUT = 0;
    public static final int OUT_A = 1;
    public static final int OUT_B = 2;
    private static final int[] INPUT_SLOTS = {INPUT};
    private static final int[] OUTPUT_SLOTS = {OUT_A, OUT_B};

    private int progress;
    private final OutputRetry outputRetry = new OutputRetry();

    public RecyclerBlockEntity(BlockPos pos, BlockState state) {
        super(ModRecycling.RECYCLER_ENTITY.get(), pos, state, 3, CAPACITY, 400, 0);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, RecyclerBlockEntity recycler) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        recycler.flush(server, pos);
        RecyclingRecipe recipe = RecyclingRecipe.of(recycler.items.get(INPUT));
        if (recipe == null) {
            recycler.progress = 0;
            recycler.status = recycler.idleOrHeld(OUTPUT_SLOTS);
            return;
        }
        if (!recycler.roomFor(new ItemStack(recipe.result(), Math.min(64, (int) Math.ceil(recipe.expected()) + 1)))) {
            recycler.status = recycler.outputWaits();
            return;
        }
        if (!recycler.redstoneAllows()) {
            recycler.status = MachineStatus.REDSTONE;
            return;
        }
        if (recycler.energyStored() < recycler.workCost(FE_PER_TICK)) {
            recycler.status = MachineStatus.NO_POWER;
            return;
        }
        recycler.status = MachineStatus.RUNNING;
        recycler.payWork(FE_PER_TICK);
        if (++recycler.progress >= MachineTuning.time(recipe.ticks())) {
            recycler.progress = 0;
            ItemStack used = recycler.items.get(INPUT).copyWithCount(1);
            ItemStack out = recipe.outputFor(recycler.items.get(INPUT), level.getRandom());
            recycler.jobDone(level, null, java.util.List.of(used), java.util.List.of(out));
            recycler.items.get(INPUT).shrink(1);
            recycler.store(out);
            recycler.flush(server, pos);
            recycler.setChanged(); // its contents changed: the comparators by either half are told
        } else {
            // only its progress and power to keep: what a comparator reads, the contents, is as it was, so the comparators
            // round both halves are not told every tick it works (the recycler review's cost, dropped 2026-10-22)
            savePower(recycler);
        }
    }

    /** Whether an output slot is free, or holds the same item with room for as many as this could make. */
    private boolean roomFor(ItemStack most) {
        for (int slot : OUTPUT_SLOTS) {
            ItemStack held = this.items.get(slot);
            if (held.isEmpty() || ItemStack.isSameItemSameComponents(held, most) && held.getCount() + most.getCount() <= held.getMaxStackSize()) {
                return true;
            }
        }
        return false;
    }

    private void store(ItemStack out) {
        for (int slot : OUTPUT_SLOTS) {
            if (out.isEmpty()) {
                return;
            }
            ItemStack held = this.items.get(slot);
            if (held.isEmpty()) {
                this.items.set(slot, out);
                return;
            }
            if (ItemStack.isSameItemSameComponents(held, out)) {
                int move = Math.min(out.getCount(), held.getMaxStackSize() - held.getCount());
                held.grow(move);
                out.shrink(move);
            }
        }
    }

    /** Passes what is made on below (a hopper's beat after a try that found no room, as the Crusher does). */
    private void flush(ServerLevel level, BlockPos pos) {
        if (this.items.get(OUT_A).isEmpty() && this.items.get(OUT_B).isEmpty() || this.holdsOutput() || !this.outputRetry.due(level)) {
            return;
        }
        boolean moved = false;
        for (int slot : OUTPUT_SLOTS) {
            ItemStack out = this.items.get(slot);
            if (!out.isEmpty()) {
                ItemStack rest = deliver(level, pos, out);
                if (rest.getCount() != out.getCount()) {
                    this.items.set(slot, rest);
                    moved = true;
                }
            }
        }
        if (moved) {
            this.setChanged();
        }
        this.outputRetry.tried(level, !moved);
    }

    /**
     * Into the container below, or dropped where there is room for it: below the body, else on top of the intake (not
     * at the body's top as a one-block machine's, which is inside the intake), else - a hopper feeding the intake from
     * above - beside the body, the first side open; with none, it waits in the machine (it was set down on top all the
     * same, inside the block there: nookTechnology's find of 2026-11-01, in MachineIO.dropOut). Never onto a rail
     * ({@link MachineIO#railAt}): with one under it and no cart, it waits for the next.
     */
    private static ItemStack deliver(ServerLevel level, BlockPos pos, ItemStack stack) {
        ItemStack rest = MachineIO.intoBelow(level, pos, stack);
        if (rest.getCount() != stack.getCount() || MachineIO.itemsAt(level, pos.below(), Direction.UP) != null) {
            return rest;
        }
        ItemStack onto = MachineIO.ontoRail(level, pos.below(), stack);
        if (onto != null) {
            return onto;
        }
        if (dev.nookworks.machine.ForeignOutlets.takes(level, pos, stack) || dev.nookworks.machine.ForeignOutlets.takes(level, pos.above(), stack)) {
            return stack; // PORT: waiting for Create's funnel, on the body or the intake, to take it out
        }
        if (open(level, pos.below())) {
            MachineIO.popOut(level, pos, stack.copy());
            return ItemStack.EMPTY;
        }
        BlockPos at = pos.above(2);
        if (!open(level, at) || MachineIO.railAt(level, at)) {
            at = null;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos beside = pos.relative(side);
                // as MachineIO.dropOut: not into lava, fire or water beside it, nor a chunk not loaded (round two of r21)
                if (level.isLoaded(beside) && open(level, beside) && level.getFluidState(beside).isEmpty()
                        && !level.getBlockState(beside).is(BlockTags.FIRE) && MachineIO.railBelow(level, beside) == null) {
                    at = beside;
                    break;
                }
            }
            if (at == null) {
                return stack;
            }
        }
        level.addFreshEntity(new ItemEntity(level, at.getX() + 0.5, at.getY() + 0.1, at.getZ() + 0.5, stack.copy(), 0.0, 0.0, 0.0));
        return ItemStack.EMPTY;
    }

    private static boolean open(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos, net.minecraft.world.phys.shapes.CollisionContext.empty()).isEmpty(); // (PORT: with a context, MachineIO.shapeAt)
    }

    /**
     * The intake's handlers are this block entity's (ModCapabilities): they come and go with it, so the intake's place
     * is told too, as NeoForge asks, or a cache of them (a pipe's, a network's) would keep one gone.
     */
    @Override
    public void setRemoved() {
        super.setRemoved();
        if (this.level != null) {
            this.level.invalidateCapabilities(this.worldPosition.above());
        }
    }

    @Override
    public void clearRemoved() {
        super.clearRemoved();
        if (this.level != null) {
            this.level.invalidateCapabilities(this.worldPosition.above());
        }
    }

    /**
     * A signal at the intake is a signal at the machine, as at a door's either half: a block of redstone beside the
     * intake - the half at eye level - or dust run up to it did nothing, only the body's own place being asked (the bug
     * hunt of 2026-12-10; the user, 2026-12-14). A Machine Bell there gives the intake none, as it gives the body none
     * ({@link dev.nookworks.machine.MachineAlerts}).
     */
    @Override
    protected boolean redstoneAllows() {
        if (this.level == null) {
            return false;
        }
        BlockPos intake = this.worldPosition.above();
        boolean powered = this.level.hasNeighborSignal(this.worldPosition)
                || this.level.getBlockState(intake).is(this.getBlockState().getBlock()) && this.level.hasNeighborSignal(intake);
        return this.redstone.allows(powered);
    }

    /** A comparator by the intake reads the body too, so it hears of the body's changes. */
    @Override
    public void setChanged() {
        super.setChanged();
        if (this.level != null && !this.level.isClientSide()) {
            this.level.updateNeighbourForOutputSignal(this.worldPosition.above(), this.getBlockState().getBlock());
        }
    }

    /** The time the piece in the input takes, or the longest. */
    private int pieceTicks() {
        RecyclingRecipe recipe = RecyclingRecipe.of(this.items.get(INPUT));
        return MachineTuning.time(recipe == null ? TICKS_PER_PIECE : recipe.ticks());
    }

    @Override
    protected void swapped(int slot) {
        if (slot == INPUT) {
            this.progress = 0;
        }
    }

    @Override
    public MachineLayout layout() {
        return MachineLayout.RECYCLER;
    }

    @Override
    public int guiEnergyRate() {
        return MachineTuning.workEnergy(FE_PER_TICK);
    }

    @Override
    public int guiProgress() {
        return this.progress;
    }

    @Override
    public int guiProgressMax() {
        return this.pieceTicks();
    }

    @Override
    public Component status() {
        return this.progress > 0
                ? Component.translatable("nookworks.machine.recycler.working", this.energyText(),
                        MachineTuning.percent(this.progress, this.pieceTicks()))
                : Component.translatable("nookworks.machine.idle", this.energyText());
    }

    @Override
    protected void saveAdditional(CompoundTag portTag, HolderLookup.Provider portLookup) {
        ValueOutput output = ValueIO.output(this, portTag, portLookup); // PORT: 1.21.1 hands a tag
        super.saveAdditional(portTag, portLookup);
        output.putInt("Progress", this.progress);
    }

    @Override
    protected void loadAdditional(CompoundTag portTag, HolderLookup.Provider portLookup) {
        ValueInput input = ValueIO.input(this, portTag, portLookup); // PORT: 1.21.1 hands a tag
        super.loadAdditional(portTag, portLookup);
        this.progress = input.getIntOr("Progress", 0);
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? OUTPUT_SLOTS : INPUT_SLOTS;
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return takes(slot, stack);
    }

    /** What slot {@code slot} takes: the machine's rule, and its screen's on the client (MachineMenu). */
    public static boolean takes(int slot, ItemStack stack) {
        return slot == INPUT && RecyclingRecipe.of(stack) != null;
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return slot != INPUT && side == Direction.DOWN;
    }
}

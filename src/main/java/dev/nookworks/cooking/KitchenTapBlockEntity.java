package dev.nookworks.cooking;

import org.jspecify.annotations.Nullable;

import java.util.UUID;

import dev.nookworks.experience.Move;
import dev.nookworks.feature.DrawRights;
import dev.nookworks.fluid.OneTank;
import dev.nookworks.fluid.Tanks;
import dev.nookworks.registry.ModDataComponents;
import dev.nookworks.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import dev.nookworks.port.core.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import dev.nookworks.port.storage.ValueInput;
import dev.nookworks.port.storage.ValueOutput;
import dev.nookworks.port.transfer.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import dev.nookworks.port.transfer.ResourceHandler;
import dev.nookworks.port.transfer.FluidResource;
import dev.nookworks.port.transfer.Transaction;
import dev.nookworks.port.transfer.TransactionContext;
import dev.nookworks.port.storage.ValueIO;

/**
 * What runs through a {@link KitchenTapBlock}. It has a cup of its own, {@link #CAPACITY} - a bucket - between what it
 * is set on and what stands under its spout, because a cauldron gives and takes a liquid only a bucket at a time (the
 * user, 2026-11-15: 「大釜にも注げるといいな」 - the tap ran a trickle, and a cauldron took none of it).
 * <p>
 * Open, every tick it draws into the cup from what it is set on - a Copper Tank, a cauldron, another mod's tank, or a
 * Copper Pipe (which also pushes into it) - and pours from the cup into what is under the spout, {@link #PER_TICK} a
 * tick, a bucket in two seconds: what stands right under it, or across a block of open air, the one under that
 * ({@link #into}). What takes only whole buckets (a cauldron) is poured as long as a bucket would take
 * and given it at the end. While it runs it is marked pouring, and what it pours is kept, for the stream drawn and
 * heard. Shut, nothing runs; a pipe may still fill the cup, which waits for it to open.
 * <p>
 * It draws only while something under it would take what it draws, so nothing waits in the cup for nobody (a cauldron's
 * bucket went into it with nothing below, out of sight, and was lost with the tap: 1.7 review); taken away, its
 * cup goes with it in its item (r27). Whoever set it down owns it, and it takes from and pours into only what
 * they could break ({@link DrawRights}): a stranger's tap set on a claimed tank from outside the claim drew it dry by
 * the bucket (1.7 review).
 */
public class KitchenTapBlockEntity extends BlockEntity implements DrawRights.Owned {
    /** Ticks the stream is drawn after the last that ran. */
    public static final int POUR_SHOWN = 12;
    /** How much runs out of it in a tick, in mB: a bucket in two seconds. */
    public static final int PER_TICK = 25;
    /** Its cup: a bucket, as a cauldron gives one. */
    public static final int CAPACITY = 1_000;

    /** Who set it down; null for one of no player (a structure), which asks nobody. */
    private @Nullable UUID owner;
    /** What its owner may take from and give into across a claim's edge, as last asked. */
    private final DrawRights drawRights = new DrawRights();

    private long pouredAt = Long.MIN_VALUE / 2;
    private Fluid poured = Fluids.EMPTY;
    /** How many blocks of open air its stream last fell through before what it poured into: 0 to {@link #REACH}. */
    private int fell;
    /** How far it pours across open air: a block (the user, 2026-12-01). */
    public static final int REACH = 1;
    /** Ticks a whole-bucket vessel has been poured into so far (a cauldron), or 0. */
    private int filling;

    /** The cup: filled by a pipe or by the tap's own drawing; emptied only out of the spout ({@link #take}). */
    private final class Cup extends OneTank {
        Cup() {
            super(CAPACITY);
        }

        @Override
        public int extract(int index, FluidResource resource, int amount, TransactionContext transaction) {
            return 0; // a pipe joined to the tap's back pushes into it, never draws out
        }

        int take(FluidResource resource, int amount, TransactionContext transaction) {
            return super.extract(0, resource, amount, transaction);
        }

        @Override
        protected void onContentsChanged(int index, FluidStack previous) {
            KitchenTapBlockEntity.this.setChanged();
        }
    }

    private final Cup cup = new Cup();

    /** The cup as the spout empties it. */
    private final ResourceHandler<FluidResource> spout = new Outlet(false);

    public KitchenTapBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.KITCHEN_TAP.get(), pos, state);
    }

    /** The way in, for a pipe joined to its back. */
    public ResourceHandler<FluidResource> handler() {
        return this.cup;
    }

    /** What it poured last, for the stream drawn and heard under its spout. */
    public Fluid poured() {
        return this.poured;
    }

    /** How much its cup holds now, in mB. */
    public int held() {
        return this.cup.getAmountAsInt(0);
    }

    /** What it is set on, as a liquid's source: the face of the block behind it, or null. */
    @Nullable ResourceHandler<FluidResource> source() {
        if (this.level == null) {
            return null;
        }
        Direction facing = this.getBlockState().getValue(KitchenTapBlock.FACING);
        return this.level.getCapability(Capabilities.Fluid.BLOCK, this.worldPosition.relative(facing.getOpposite()), facing);
    }

    /** How many blocks of open air its stream fell through last it poured, for the stream drawn: 0 to {@link #REACH}. */
    public int fell() {
        return this.fell;
    }

    /**
     * Where its stream lands: the block right under the spout if that takes a liquid; else, with nothing there a stream
     * would hit - air, a torch, a flower, no liquid - the first block under that which does, up to {@link #REACH} blocks
     * of air between (the user, 2026-12-01: 「蛇口は1ブロックくらいの空間は許容して入るようにしてほしい」 - a cauldron or a
     * pot a block lower, as under a tap high on a tank of two). Null when none does.
     */
    @Nullable BlockPos into() {
        if (this.level == null) {
            return null;
        }
        BlockPos at = this.worldPosition.below();
        for (int gap = 0; ; gap++) {
            if (this.vesselAt(at) != null) {
                return at;
            }
            BlockState there = this.level.getBlockState(at);
            if (gap >= REACH || !there.getFluidState().isEmpty() || !there.getCollisionShape(this.level, at).isEmpty()) {
                return null;
            }
            at = at.below();
        }
    }

    /** What stands at {@code pos} as a vessel, poured into from above, or null. */
    private @Nullable ResourceHandler<FluidResource> vesselAt(BlockPos pos) {
        return this.level == null ? null : this.level.getCapability(Capabilities.Fluid.BLOCK, pos, Direction.UP);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, KitchenTapBlockEntity tap) {
        if (state.getValue(KitchenTapBlock.OPEN) && tap.run()) {
            tap.pouredAt = level.getGameTime();
        }
        boolean shown = level.getGameTime() - tap.pouredAt <= POUR_SHOWN;
        if (state.getValue(KitchenTapBlock.POURING) != shown) {
            level.setBlock(pos, state.setValue(KitchenTapBlock.POURING, shown), Block.UPDATE_CLIENTS);
        }
    }

    /** One tick open: the cup topped up from what it is set on, and poured from into what is under it. Whether it ran. */
    private boolean run() {
        BlockPos into = this.into();
        ResourceHandler<FluidResource> below = into == null ? null : this.vesselAt(into);
        if (below == null || !this.mayPour(into)) {
            this.filling = 0;
            return false;
        }
        int fell = this.worldPosition.getY() - 1 - into.getY();
        ResourceHandler<FluidResource> source = this.source();
        int room = CAPACITY - this.held();
        if (source != null && room > 0 && this.may(true)) {
            FluidResource kind = this.held() > 0 ? this.cup.getResource(0) : firstOut(source, below);
            if (!kind.isEmpty() && takesAny(below, kind)) {
                Move.transfer(source, this.cup, kind, room);
            }
        }
        int held = this.held();
        if (held <= 0) {
            this.filling = 0;
            return false;
        }
        FluidResource kind = this.cup.getResource(0);
        if (Move.transfer(this.spout, below, kind, Math.min(PER_TICK, held)) > 0) {
            this.filling = 0;
            this.pouredNow(kind.getFluid(), fell);
            if (this.level.getBlockEntity(into) instanceof IronPotBlockEntity pot) {
                pot.pouredFromTap(); // the pack's quest "a kitchen with running water"
            }
            return true;
        }
        // a vessel that takes only whole buckets (a cauldron): poured for as long as the cup's worth would run, then
        // given it all at once
        if (!wouldTake(below, kind, held)) {
            this.filling = 0;
            return false;
        }
        this.pouredNow(kind.getFluid(), fell);
        if (++this.filling * PER_TICK >= held) {
            Move.transfer(this.spout, below, kind, held);
            this.filling = 0;
        }
        return true;
    }

    /**
     * Whether its owner may draw from what it is set on ({@code draw}), or pour into what is under it ({@link #into}),
     * across a claim's edge ({@link DrawRights#mayMove}). Only on the server.
     */
    boolean may(boolean draw) {
        if (draw) {
            if (!(this.level instanceof net.minecraft.server.level.ServerLevel server)) {
                return false;
            }
            BlockPos from = this.worldPosition.relative(this.getBlockState().getValue(KitchenTapBlock.FACING).getOpposite());
            return DrawRights.mayMove(server, from, server.getBlockEntity(from), this.worldPosition, this);
        }
        BlockPos into = this.into();
        return into != null && this.mayPour(into);
    }

    /** Whether its owner may pour into what is at {@code into} across a claim's edge. Only on the server. */
    private boolean mayPour(BlockPos into) {
        return this.level instanceof net.minecraft.server.level.ServerLevel server
                && DrawRights.mayMove(server, this.worldPosition, this, into, server.getBlockEntity(into));
    }

    /**
     * Taken away, what waits in its cup goes with it in its item, as a Copper Tank's liquid does, and is in the cup again
     * where it is set down (r27). It was given back to what the tap stood on, and a cauldron (whole buckets only) or a
     * full pipe took none of a cup part poured: that was lost. Given back as well as kept, it would be two wherever the
     * drops are worked out before the block goes (popped by a piston, or as what it stood on went).
     */
    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        DataComponentGetter components = input::get; // PORT: 1.21.1 hands its own DataComponentInput
        Tanks.forgetStackLimit(components);
        FluidStack kept = components.getOrDefault(ModDataComponents.FLUID_CONTENTS.get(), SimpleFluidContent.EMPTY).copy();
        if (!kept.isEmpty()) {
            Tanks.set(this.cup, kept.getFluid(), Math.min(CAPACITY, kept.getAmount()));
        }
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (this.held() > 0) {
            components.set(ModDataComponents.FLUID_CONTENTS.get(),
                    SimpleFluidContent.copyOf(new FluidStack(this.cup.getResource(0).getFluid(), this.held())));
            Tanks.oneToAStack(components);
        }
    }

    @Override
    public void removeComponentsFromTag(CompoundTag portTag) {
        ValueOutput output = ValueIO.output(this, portTag); // PORT: 1.21.1 hands a tag
        super.removeComponentsFromTag(portTag);
        output.discard("cup");
    }

    @Override
    public @Nullable UUID owner() {
        return this.owner;
    }

    @Override
    public void setOwner(@Nullable UUID owner) {
        this.owner = owner;
        this.setChanged();
    }

    @Override
    public DrawRights drawRights() {
        return this.drawRights;
    }

    /** Whether {@code below} takes {@code amount} of {@code kind}: asked, nothing moved. */
    private static boolean wouldTake(ResourceHandler<FluidResource> below, FluidResource kind, int amount) {
        try (Transaction asking = Transaction.openRoot()) {
            return below.insert(kind, amount, asking) > 0;
        }
    }

    /** Whether {@code below} takes {@code kind} at all, by a tick's pour or by the bucket. */
    private static boolean takesAny(ResourceHandler<FluidResource> below, FluidResource kind) {
        return wouldTake(below, kind, PER_TICK) || wouldTake(below, kind, CAPACITY);
    }

    /**
     * The first liquid in {@code source} that it gives out - and that {@code below} takes, if one is named. A machine
     * shows what goes into it as well: the oil in a Stirring Tank stood before its biodiesel, and nothing ran.
     */
    private static FluidResource firstOut(ResourceHandler<FluidResource> source, @Nullable ResourceHandler<FluidResource> below) {
        for (int i = 0; i < source.size(); i++) {
            FluidResource kind = source.getResource(i);
            if (!kind.isEmpty() && source.getAmountAsLong(i) > 0 && (gives(source, kind, PER_TICK) || gives(source, kind, CAPACITY))
                    && (below == null || takesAny(below, kind))) {
                return kind;
            }
        }
        return FluidResource.EMPTY;
    }

    /** Whether {@code source} gives out {@code amount} of {@code kind} or some of it: asked, nothing moved. */
    // (what is held to the tap asks its outlet what is there with a transaction open, and does not say which)
    private static boolean gives(ResourceHandler<FluidResource> source, FluidResource kind, int amount) {
        try (Transaction asking = Transaction.open(Transaction.current())) {
            return source.extract(kind, amount, asking) > 0;
        }
    }

    /**
     * What a bucket or a bottle held to the tap is filled from: its cup first, then what it is set on - as one
     * transaction, so a bucket takes a whole bucket or nothing. Nothing goes in by it.
     */
    ResourceHandler<FluidResource> outlet() {
        return new Outlet(true);
    }

    /** The cup emptied out of the spout - and, for a held bucket or bottle, what the tap is set on after it. */
    private final class Outlet implements ResourceHandler<FluidResource> {
        private final boolean throughToSource;

        Outlet(boolean throughToSource) {
            this.throughToSource = throughToSource;
        }

        private @Nullable ResourceHandler<FluidResource> behind() {
            KitchenTapBlockEntity tap = KitchenTapBlockEntity.this;
            return this.throughToSource && tap.may(true) ? tap.source() : null;
        }

        @Override
        public int size() {
            return 1;
        }

        @Override
        public FluidResource getResource(int index) {
            KitchenTapBlockEntity tap = KitchenTapBlockEntity.this;
            if (tap.held() > 0) {
                return tap.cup.getResource(0);
            }
            ResourceHandler<FluidResource> behind = this.behind();
            return behind == null ? FluidResource.EMPTY : firstOut(behind, null);
        }

        @Override
        public long getAmountAsLong(int index) {
            KitchenTapBlockEntity tap = KitchenTapBlockEntity.this;
            long amount = tap.held();
            ResourceHandler<FluidResource> behind = this.behind();
            FluidResource kind = this.getResource(0);
            if (behind != null && !kind.isEmpty()) {
                for (int i = 0; i < behind.size(); i++) {
                    if (behind.getResource(i).equals(kind)) {
                        amount += behind.getAmountAsLong(i);
                    }
                }
            }
            return amount;
        }

        @Override
        public long getCapacityAsLong(int index, FluidResource resource) {
            return this.getAmountAsLong(index);
        }

        @Override
        public boolean isValid(int index, FluidResource resource) {
            return false;
        }

        @Override
        public int insert(int index, FluidResource resource, int amount, TransactionContext transaction) {
            return 0;
        }

        @Override
        public int extract(int index, FluidResource resource, int amount, TransactionContext transaction) {
            KitchenTapBlockEntity tap = KitchenTapBlockEntity.this;
            int taken = 0;
            if (tap.held() > 0 && tap.cup.getResource(0).equals(resource)) {
                taken = tap.cup.take(resource, amount, transaction);
            }
            ResourceHandler<FluidResource> behind = this.behind();
            if (taken < amount && behind != null) {
                taken += behind.extract(resource, amount - taken, transaction);
            }
            return taken;
        }
    }

    /** Something ran through it, falling through {@code fell} blocks of air: the stream shows, in its colour, as long. */
    private void pouredNow(Fluid fluid, int fell) {
        if (this.level == null || fluid == Fluids.EMPTY || fluid == this.poured && fell == this.fell) {
            return;
        }
        this.poured = fluid;
        this.fell = fell;
        this.setChanged();
        BlockState state = this.getBlockState();
        this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    /** On the client: the stream's sound held on while it pours. */
    public static void clientTick(Level level, BlockPos pos, BlockState state, KitchenTapBlockEntity tap) {
        if (level.isClientSide() && state.getValue(KitchenTapBlock.POURING)) {
            dev.nookworks.client.TapStream.keep(level, pos, state, tap.poured, tap.fell);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag portTag, HolderLookup.Provider portLookup) {
        ValueOutput output = ValueIO.output(this, portTag, portLookup); // PORT: 1.21.1 hands a tag
        super.saveAdditional(portTag, portLookup);
        if (this.poured != Fluids.EMPTY) {
            output.store("poured", BuiltInRegistries.FLUID.byNameCodec(), this.poured);
        }
        if (this.fell > 0) {
            output.putInt("fell", this.fell);
        }
        this.cup.serialize(output.child("cup"));
        output.storeNullable("owner", net.minecraft.core.UUIDUtil.CODEC, this.owner);
    }

    @Override
    protected void loadAdditional(CompoundTag portTag, HolderLookup.Provider portLookup) {
        ValueInput input = ValueIO.input(this, portTag, portLookup); // PORT: 1.21.1 hands a tag
        super.loadAdditional(portTag, portLookup);
        this.poured = input.read("poured", BuiltInRegistries.FLUID.byNameCodec()).orElse(Fluids.EMPTY);
        this.fell = Math.clamp(input.getIntOr("fell", 0), 0, REACH);
        input.child("cup").ifPresent(this.cup::deserialize);
        this.owner = input.read("owner", net.minecraft.core.UUIDUtil.CODEC).orElse(null);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** To the client, only what it pours and how far it falls (for the stream): the cup is the server's. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (this.poured != Fluids.EMPTY) {
            tag.putString("poured", BuiltInRegistries.FLUID.getKey(this.poured).toString());
        }
        if (this.fell > 0) {
            tag.putInt("fell", this.fell);
        }
        return tag;
    }
}

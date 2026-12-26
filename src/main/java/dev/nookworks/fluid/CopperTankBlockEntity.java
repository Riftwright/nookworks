package dev.nookworks.fluid;

import java.util.UUID;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Decimals;
import dev.nookworks.experience.Move;
import dev.nookworks.feature.DrawRights;
import dev.nookworks.machine.Readout;
import dev.nookworks.machine.SightGlass;
import dev.nookworks.oil.OilFluids;
import dev.nookworks.registry.ModBlockEntities;
import dev.nookworks.registry.ModDataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import dev.nookworks.port.core.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import dev.nookworks.port.storage.ValueInput;
import dev.nookworks.port.storage.ValueOutput;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import dev.nookworks.port.transfer.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import dev.nookworks.port.transfer.ResourceHandler;
import dev.nookworks.port.transfer.FluidResource;
import dev.nookworks.port.transfer.FluidStacksResourceHandler;
import dev.nookworks.port.core.BlockFlags;
import dev.nookworks.port.storage.ValueIO;

/**
 * Copper Tank: sixteen buckets of what the copper line carries - water, vegetable oil or biodiesel, one at a time -
 * with a sight glass down each side showing which and how much. Pipes, pumps and machines fill it through the ordinary
 * fluid capability, from any side but the bottom, and it pours out of its bottom into whatever is under it that takes
 * it - a pipe, a machine, another tank - a pipe's worth a tick; buckets and bottles by hand. It keeps what it holds
 * when broken. Tanks set one on another are one tank, up to sixteen ({@link CopperTankColumn}): what a neighbour is
 * handed, a bucket's and a bottle's, a comparator's and the readout are the column's.
 */
public class CopperTankBlockEntity extends BlockEntity implements Readout, DrawRights.Owned, WindowFluid {
    public static final int CAPACITY = 16_000;
    /** What it pours down a tick: as much as a Copper Pipe holds, so a line under it runs full. */
    public static final int POUR = CopperPipeBlockEntity.BUFFER;
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | BlockFlags.UPDATE_SKIP_ON_PLACE;
    /** On the client: the liquid its window shows, as the server told it (WindowFluid). */
    private Fluid windowFluid = Fluids.EMPTY;

    /**
     * Who set it down; null for one set down before owners were kept. A stranger's tank set beside a claimed line takes
     * nothing from it.
     */
    private @Nullable UUID owner;
    /** What its owner may take from and give into across a claim's edge, as last asked. */
    private final DrawRights drawRights = new DrawRights();

    private final FluidStacksResourceHandler fluid = Tanks.tank(CAPACITY, CopperTankBlockEntity::holds, true, true, this::changed);
    private final ResourceHandler<FluidResource> bottom = Tanks.drainOnly(this.fluid);
    private @Nullable BlockCapabilityCache<
            ResourceHandler<FluidResource>, @Nullable Direction> below;
    /** The column through this tank, and the same seen from below (giving out only): made the first time it is asked for. */
    private @Nullable CopperTankColumn column;
    private @Nullable ResourceHandler<FluidResource> columnBottom;
    /** The column as each side but the bottom sees it, a pipe's putting in told to its tanks ({@link CopperTankColumn#fromSide}). */
    private CopperTankColumn @Nullable [] columnSides;

    public CopperTankBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.COPPER_TANK.get(), pos, state);
    }

    /** What the copper line carries, ours or another mod's water. */
    public static boolean holds(Fluid fluid) {
        return fluid.isSame(Fluids.WATER) || fluid.isSame(OilFluids.SOURCE.get()) || fluid.isSame(OilFluids.BIODIESEL.get())
                || fluid.isSame(OilFluids.METHANOL.get()) || fluid.isSame(OilFluids.WOOD_VINEGAR.get());
    }

    public FluidStacksResourceHandler fluidHandler() {
        return this.fluid;
    }

    /**
     * What a neighbour on {@code side} sees: the tank, but from below one that only lets fluid out - and, with a tank
     * over or under it, the column it stands in ({@link CopperTankColumn}): the same live column for as long as it stands,
     * following the stack as it grows and shrinks, so a pipe keeps what it was handed. A tank set down or broken tells
     * the pipes at the tanks over and under it to ask again, for those turn between their own tank and their column.
     */
    public ResourceHandler<FluidResource> handlerFor(@Nullable Direction side) {
        if (!CopperTankColumn.stacked(this)) {
            return side == Direction.DOWN ? this.bottom : side == null ? this.fluid : this.piped(side);
        }
        if (this.column == null || this.columnBottom == null || this.columnSides == null) {
            this.column = CopperTankColumn.following(this);
            this.columnBottom = Tanks.drainOnly(this.column);
            CopperTankColumn[] sides = new CopperTankColumn[Direction.values().length];
            for (Direction each : Direction.values()) {
                sides[each.ordinal()] = this.column.fromSide(each);
            }
            this.columnSides = sides;
        }
        return side == Direction.DOWN ? this.columnBottom : side == null ? this.column : this.columnSides[side.ordinal()];
    }

    /**
     * The tank as one to fill and draw by hand, or from a machine under it: the column it stands in, else itself (what
     * a bucket, a bottle and {@link Tanks#above} use).
     */
    public ResourceHandler<FluidResource> whole() {
        CopperTankColumn column = CopperTankColumn.of(this);
        return column != null ? column : this.fluid;
    }

    /**
     * The game time liquid last came in from a Copper Pipe (a Sight Glass, a Valve) on one of its sides, or never: a tank
     * filled to the brim so is the pack's quest "fill a tank" ({@link #changed}). Not saved.
     */
    private long pipedAt = Long.MIN_VALUE;
    /** Whether it was full at the last change, so the brim is told once as it is reached. Not saved. */
    private boolean wasFull;

    /**
     * Marks liquid as coming in from a pipe now (API): for whatever fills this tank through a handler other than its
     * side's, which marks it - the column of stacked tanks ({@link CopperTankColumn}), an add-on's own. Call it as the
     * liquid goes in; a fill to the brim in this tick is then the pack's quest "fill a tank".
     */
    public void pipedIn() {
        if (this.level != null) {
            this.pipedAt = this.level.getGameTime();
        }
    }

    /** The tank as the neighbour on {@code side} sees it: as it is, a pipe's putting in marked. */
    private ResourceHandler<FluidResource> piped(Direction side) {
        ResourceHandler<FluidResource> tank = this.fluid;
        return new ResourceHandler<>() {
            @Override
            public int size() {
                return tank.size();
            }

            @Override
            public FluidResource getResource(int index) {
                return tank.getResource(index);
            }

            @Override
            public long getAmountAsLong(int index) {
                return tank.getAmountAsLong(index);
            }

            @Override
            public long getCapacityAsLong(int index, FluidResource resource) {
                return tank.getCapacityAsLong(index, resource);
            }

            @Override
            public boolean isValid(int index, FluidResource resource) {
                return tank.isValid(index, resource);
            }

            @Override
            public int insert(int index, FluidResource resource, int amount, dev.nookworks.port.transfer.TransactionContext transaction) {
                Level level = CopperTankBlockEntity.this.level;
                if (level != null && level.getBlockEntity(CopperTankBlockEntity.this.worldPosition.relative(side)) instanceof CopperPipeBlockEntity) {
                    CopperTankBlockEntity.this.pipedAt = level.getGameTime();
                }
                return tank.insert(index, resource, amount, transaction);
            }

            @Override
            public int extract(int index, FluidResource resource, int amount, dev.nookworks.port.transfer.TransactionContext transaction) {
                return tank.extract(index, resource, amount, transaction);
            }
        };
    }

    /**
     * Pours down into whatever is under it that takes what it holds - asked as a pipe's giving is, across a claim's floor
     * as across its edge: a claimed tank on a claim's bottom layer poured into a stranger's tank set under it (r15 fix
     * check 8). Into a tank under it, that tank itself, not the column the two stand in: one set full on empty ones
     * settles into them, rather than being handed back up the column it is part of.
     */
    public static void serverTick(Level level, BlockPos pos, BlockState state, CopperTankBlockEntity tank) {
        if (tank.amount() <= 0 || !(level instanceof ServerLevel server) || !server.isLoaded(pos.below())) {
            return;
        }
        if (tank.below == null) {
            tank.below = BlockCapabilityCache.create(
                    Capabilities.Fluid.BLOCK, server, pos.below(), Direction.UP);
        }
        BlockEntity there = server.getBlockEntity(pos.below());
        ResourceHandler<FluidResource> target = there instanceof CopperTankBlockEntity under ? under.fluidHandler() : tank.below.getCapability();
        if (target != null && DrawRights.mayMove(server, pos, tank, pos.below(), there)) {
            int amount = Math.min(POUR, tank.amount());
            // Into a tank of ours or a pipe's buffer, the room is known as NeoForge's insert counts it (capacity less what
            // it holds): poured no more than that, in one transaction - asked for more, Move.transfer had it refused in
            // part, rolled back and poured the room in a second - and not at all into one that is full, as a tank over a
            // full one, every tick, opened a transaction to move nothing (the performance pass, 2026-12-10).
            int room = there instanceof CopperTankBlockEntity under ? CAPACITY - under.amount()
                    : there instanceof FluidPipeBlockEntity pipe ? pipe.roomThrough(target) : amount;
            if (Math.min(amount, room) > 0) {
                Move.transfer(tank.fluid, target, tank.resource(), Math.min(amount, room));
            }
        }
    }

    public int amount() {
        return this.fluid.getAmountAsInt(0);
    }

    public FluidResource resource() {
        return this.fluid.getResource(0);
    }

    private void changed() {
        this.setChanged();
        boolean full = this.amount() >= CAPACITY;
        if (full && !this.wasFull && this.level instanceof net.minecraft.server.level.ServerLevel server
                && this.pipedAt == server.getGameTime()) {
            dev.nookworks.feature.ModAdvancements.questNear(server, this.worldPosition, 16, "tank_filled");
        }
        this.wasFull = full;
        if (this.level != null && !this.level.isClientSide()) {
            this.level.updateNeighbourForOutputSignal(this.worldPosition, this.getBlockState().getBlock());
            // a comparator at any tank of a column reads the whole: each hears of a change in one
            CopperTankColumn column = this.isRemoved() ? null : CopperTankColumn.of(this);
            if (column != null) {
                for (CopperTankBlockEntity tank : column.tanks()) {
                    if (tank != this) {
                        this.level.updateNeighbourForOutputSignal(tank.getBlockPos(), tank.getBlockState().getBlock());
                    }
                }
            }
        }
        this.show();
    }

    /** Brings the glass - which liquid, how high - to the contents, on the server, when it differs. */
    private void show() {
        if (this.level == null || this.level.isClientSide() || this.isRemoved()) {
            return;
        }
        BlockState state = this.getBlockState();
        if (!state.hasProperty(LineContent.PROPERTY)) {
            return;
        }
        LineContent content = LineContent.of(this.resource(), this.amount());
        int step = SightGlass.level(this.amount(), CAPACITY);
        if ((state.getValue(LineContent.PROPERTY) != content || state.getValue(SightGlass.LEVEL) != step)
                && this.level.getBlockState(this.worldPosition) == state) {
            this.level.setBlock(this.worldPosition, state.setValue(LineContent.PROPERTY, content).setValue(SightGlass.LEVEL, step), FLAGS);
        }
    }

    /** Set down (or loaded): the pipes at the tanks over and under it ask again, and are handed the column it now makes. */
    @Override
    public void onLoad() {
        super.onLoad();
        PipePorts.showOnLoad(this);
        if (this.level instanceof ServerLevel server) {
            server.getServer().execute(this::show);
            BlockPos pos = this.worldPosition;
            server.getServer().execute(() -> CopperTankColumn.neighboursAskAgain(server, pos));
        }
    }

    /** How full it is, from 1 (a drop) to 15 (full); 0 empty. A tank of a column reads the column's whole. */
    public int comparatorSignal() {
        CopperTankColumn column = CopperTankColumn.of(this);
        int amount = column != null ? column.amount() : this.amount();
        int capacity = column != null ? column.capacity() : CAPACITY;
        return amount <= 0 ? 0 : 1 + (int) ((long) amount * 14 / capacity);
    }

    @Override
    public void jade(Consumer<Component> lines) {
        // nothing: what is in it, and how much, Jade shows itself
    }

    @Override
    public void readout(Consumer<Component> lines) {
        CopperTankColumn column = CopperTankColumn.of(this);
        if (column != null) { // a tank of a column: the column's whole, and how many tanks it is
            int amount = column.amount();
            lines.accept(amount <= 0 ? Component.translatable("nookworks.copper_tank.column.empty", column.tanks().size(), Decimals.grouped(column.capacity()))
                    : Component.translatable("nookworks.copper_tank.column", column.tanks().size(), column.getResource(0).toStack(1).getHoverName(),
                            Decimals.grouped(amount), Decimals.grouped(column.capacity())));
            return;
        }
        if (this.amount() <= 0) {
            lines.accept(Component.translatable("nookworks.copper_tank.empty", Decimals.grouped(CAPACITY)));
        } else {
            lines.accept(Component.translatable("nookworks.copper_tank.holds", this.resource().toStack(1).getHoverName(),
                    Decimals.grouped(this.amount()), Decimals.grouped(CAPACITY)));
        }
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

    @Override
    protected void saveAdditional(CompoundTag portTag, HolderLookup.Provider portLookup) {
        ValueOutput output = ValueIO.output(this, portTag, portLookup); // PORT: 1.21.1 hands a tag
        super.saveAdditional(portTag, portLookup);
        output.storeNullable("Owner", UUIDUtil.CODEC, this.owner);
        this.fluid.serialize(output.child("Fluid"));
    }

    @Override
    protected void loadAdditional(CompoundTag portTag, HolderLookup.Provider portLookup) {
        ValueInput input = ValueIO.input(this, portTag, portLookup); // PORT: 1.21.1 hands a tag
        super.loadAdditional(portTag, portLookup);
        this.owner = input.read("Owner", UUIDUtil.CODEC).orElse(null);
        input.child("Fluid").ifPresent(this.fluid::deserialize);
    }

    /** The client is told which liquid is in the window (WindowFluid), with every change of the block's state. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return WindowFluid.tag(this.amount() > 0 ? this.resource().getFluid() : Fluids.EMPTY);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void handleUpdateTag(CompoundTag portTag, HolderLookup.Provider portLookup) {
        ValueInput input = ValueIO.input(this, portTag, portLookup); // PORT: 1.21.1 hands a tag
        this.told(input);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket portPacket, HolderLookup.Provider portLookup) {
        ValueInput input = ValueIO.input(this, portPacket.getTag(), portLookup); // PORT: 1.21.1 hands the packet
        this.told(input);
    }

    /** On the client: which liquid the window shows; the block drawn again in its colour. */
    private void told(ValueInput input) {
        Fluid told = WindowFluid.read(input);
        if (told != this.windowFluid) {
            this.windowFluid = told;
            if (this.level != null) {
                this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), Block.UPDATE_IMMEDIATE);
            }
        }
    }

    @Override
    public Fluid windowFluid() {
        return this.windowFluid;
    }


    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        DataComponentGetter components = input::get; // PORT: 1.21.1 hands its own DataComponentInput
        Tanks.forgetStackLimit(components);
        FluidStack held = components.getOrDefault(ModDataComponents.FLUID_CONTENTS.get(), SimpleFluidContent.EMPTY).copy();
        if (!held.isEmpty() && holds(held.getFluid())) {
            Tanks.set(this.fluid, held.getFluid(), Math.min(CAPACITY, held.getAmount()));
        }
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (this.amount() > 0) {
            components.set(ModDataComponents.FLUID_CONTENTS.get(), SimpleFluidContent.copyOf(new FluidStack(this.resource().getFluid(), this.amount())));
            Tanks.oneToAStack(components);
        }
    }

    @Override
    public void removeComponentsFromTag(CompoundTag portTag) {
        ValueOutput output = ValueIO.output(this, portTag); // PORT: 1.21.1 hands a tag
        super.removeComponentsFromTag(portTag);
        output.discard("Fluid");
    }
}

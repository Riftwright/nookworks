package dev.nookworks.fluid;

import java.util.UUID;
import java.util.List;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;

import dev.nookworks.block.PipeSides;
import dev.nookworks.experience.Move;
import dev.nookworks.feature.DrawRights;
import dev.nookworks.machine.MachineBlockEntity;
import dev.nookworks.machine.OutputRetry;
import dev.nookworks.machine.Readout;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import dev.nookworks.port.storage.ValueInput;
import dev.nookworks.port.storage.ValueOutput;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import dev.nookworks.port.transfer.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import dev.nookworks.port.transfer.ResourceHandler;
import dev.nookworks.port.transfer.FluidResource;
import dev.nookworks.port.transfer.FluidStacksResourceHandler;
import dev.nookworks.port.storage.ValueIO;
import dev.nookworks.port.core.StructureRotation;

/**
 * A pipe that carries fluid a step at a time (the Experience Pipe, the Copper Pipe), one kind at a time.
 * <p>
 * It is a fluid handler with a small buffer rather than a network: each tick it hands what it holds on, to tanks and
 * machines first and then along the line. Each pipe keeps one number, its {@link #reach}: how many pipes away the
 * nearest thing that takes its fluid is (0 when one is right beside it), worked out from its neighbours every tick the
 * way a redstone signal fades. Fluid goes to a neighbour pipe that is nearer to somewhere to go, all of it that fits,
 * and only evens out between pipes as near as each other. That carries the last drop along a line instead of leaving
 * a millibucket stuck in the pipe before the tank (which would keep any other fluid out of the line for good), and it
 * needs no graph to keep in sync. Both ends are plain NeoForge fluid capabilities, so it will just as happily feed
 * another mod's tank, or be fed by another mod's pump.
 * <p>
 * A pipe only pushes, except through a side set to pull with the Wrench ({@link #cycle}): through that side it draws
 * what the block there holds - a tank, a machine's output, another mod's tank - into the line, and it never pours
 * anything back that way. So a line can run from one tank to another, which pushing alone could not do: a tank does
 * not push. Which sides pull is kept here, not in the block state: six more three-way sides would multiply the pipe's
 * 4,096 states (8,192 for the Experience Pipe's) by 729 - every one built at each start, as the fittings' were before
 * they lost their switchable sides.
 * <p>
 * Across a claim's edge it neither draws nor hands on where claims say no ({@link DrawRights#mayMove}): a stranger's pipe
 * joined to a claimed line from outside gets nothing, and is not counted as a way to a taker either, so the line stands
 * still rather than pulling a tank dry into a pipe that cannot pass it on.
 */
public abstract class FluidPipeBlockEntity extends BlockEntity implements Readout, DrawRights.Owned, StructureRotation {
    /** Who set it down; null for one set down before owners were kept. */
    private @Nullable UUID owner;
    /** What its owner may draw from and hand into across a claim's edge, as last asked. */
    private final DrawRights drawRights = new DrawRights();

    /** A reach that means "nothing takes this fluid anywhere along the line". Also the longest line that still flows. */
    public static final int NOWHERE = 256;
    private static final Direction[] SIDES = Direction.values();
    private static final String PULLING = "Pulling";
    private static final int ALL_SIDES = (1 << 6) - 1;

    protected final FluidStacksResourceHandler fluid;
    /** The buffer as a pulling side shows it: it takes in, and nothing draws out of it that way. */
    private final ResourceHandler<FluidResource> intake;
    private final int buffer;
    /** The sides set to pull, a bit for each {@link Direction#ordinal()}. Saved; a pipe from before has none. */
    private int pulling;
    private int reach = NOWHERE;
    /**
     * Which side it hands out to first, and which it draws from first: the one after the last that got any, or gave any,
     * so a branch shares fairly. Turned with the ticks instead, what came every so many ticks met the same side each time.
     */
    private int turn;
    private int drawTurn;
    @SuppressWarnings("unchecked")
    private final @Nullable BlockCapabilityCache<ResourceHandler<FluidResource>, @Nullable Direction>[] caches = new BlockCapabilityCache[6];

    protected FluidPipeBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, int buffer) {
        super(type, pos, state);
        this.buffer = buffer;
        this.fluid = new OneTank(buffer) {
            @Override
            public boolean isValid(int index, FluidResource resource) {
                return FluidPipeBlockEntity.this.carries(resource);
            }

            @Override
            protected void onContentsChanged(int index, FluidStack previous) {
                FluidPipeBlockEntity.this.contentsChanged(previous);
            }

            @Override
            public int insert(int index, FluidResource resource, int amount, dev.nookworks.port.transfer.TransactionContext transaction) {
                return super.insert(index, FluidPipeBlockEntity.this.heldAs(this.getResource(index), resource), amount, transaction);
            }

            @Override
            public int extract(int index, FluidResource resource, int amount, dev.nookworks.port.transfer.TransactionContext transaction) {
                return super.extract(index, FluidPipeBlockEntity.this.heldAs(this.getResource(index), resource), amount, transaction);
            }
        };
        this.intake = Tanks.fillOnly(this.fluid);
    }

    /** The one fluid this pipe carries. */
    protected abstract boolean carries(FluidResource resource);

    /**
     * What {@code incoming} is held as in this pipe while it holds {@code held}: itself (one fluid to a pipe). The
     * Experience Pipe holds the experience liquids worth the same as one (ExperienceKinds).
     */
    protected FluidResource heldAs(FluidResource held, FluidResource incoming) {
        return incoming;
    }

    /** Whether {@code incoming} may join {@code held} in a pipe of this line. */
    protected final boolean alike(FluidResource held, FluidResource incoming) {
        return held.equals(this.heldAs(held, incoming));
    }

    /** The fluids an empty pipe asks its neighbours about, to know whether they would take anything it may carry. */
    protected abstract List<Fluid> candidates();

    /**
     * What pipes this one runs on with: a pipe of the same family is part of the same line, sharing its reach (the
     * Copper Pipe and the fittings set in it - a Sight Glass, a Valve - are one family). By default, its own type.
     */
    protected Object family() {
        return this.getType();
    }

    /** Whether fluid gets through it at all just now (a Valve that is shut: nothing in, nothing out, no reach). */
    protected boolean passes() {
        return true;
    }

    /**
     * The buffer changed; subclasses that show their contents update the block here. It only has to be saved: no
     * comparator reads a pipe (the Sight Glass's reading is its block's, and it tells comparators itself when that
     * changes), and the neighbour updates a full {@code setChanged} sends ran two to four times a tick for every pipe
     * of a flowing line (r16 S3).
     */
    protected void contentsChanged(FluidStack previous) {
        MachineBlockEntity.savePower(this);
    }

    public int stored() {
        return this.fluid.getAmountAsInt(0);
    }

    public FluidResource resource() {
        return this.fluid.getResource(0);
    }

    /**
     * Empties the pipe on the spot (a Wrench on it): a line full of the wrong fluid can be cleared a pipe at a time
     * without breaking it. What it held is let out as {@link #spill} lets it out. Returns what was in it.
     */
    public FluidStack flush(ServerLevel level) {
        int held = this.stored();
        if (held <= 0) {
            return FluidStack.EMPTY;
        }
        FluidStack was = new FluidStack(this.resource().getFluid(), held);
        this.fluid.set(0, FluidResource.EMPTY, 0);
        this.spill(level, was);
        return was;
    }

    /** What a flushed pipe does with what it held: poured away, with a splash. The Experience Pipe lets it out as orbs. */
    protected void spill(ServerLevel level, FluidStack held) {
        BlockPos pos = this.worldPosition;
        level.sendParticles(ParticleTypes.SPLASH, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                12, 0.25, 0.25, 0.25, 0.1);
        level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.6F, 1.3F);
    }

    /**
     * Whether this pipe's line leads to something besides {@code except} that takes {@code resource} now (asked, never
     * committed), walking at most {@code limit} pipes. The Stirring Tank sends biodiesel up into an empty pipe only when
     * it goes somewhere: a feed pipe set on a tank already holding biodiesel was filled with it, and the oil line
     * plugged (the round-two fix re-check). A pipe holding another liquid bars the way: sent in behind it, the liquid
     * met it head on and neither could pass (a Sealed Retort's wood vinegar behind water on its way to the Retort,
     * 2026-11-14 review) - it goes once that pipe has emptied.
     */
    public boolean leadsToTakerOf(ServerLevel level, FluidResource resource, BlockPos except, int limit) {
        java.util.ArrayDeque<FluidPipeBlockEntity> queue = new java.util.ArrayDeque<>();
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        queue.add(this);
        seen.add(this.worldPosition);
        while (!queue.isEmpty()) {
            FluidPipeBlockEntity pipe = queue.poll();
            BlockPos at = pipe.worldPosition;
            for (Direction side : SIDES) {
                BlockPos next = at.relative(side);
                if (next.equals(except) || !pipe.open(level, at, side) || pipe.pullsFrom(side)) {
                    continue;
                }
                FluidPipeBlockEntity other = pipe.pipeOn(level, at, side);
                if (other != null) {
                    if ((other.stored() <= 0 || this.alike(other.resource(), resource)) && seen.size() < limit && seen.add(next)) {
                        queue.add(other);
                    }
                    continue;
                }
                ResourceHandler<FluidResource> handler = pipe.handlerOn(level, at, side);
                if (handler != null && Tanks.wouldTake(handler, resource, pipe.buffer)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Whether this pipe's line, as far as {@code limit} pipes, is joined to the block at {@code target}: a line from a
     * Distiller's Condenser that also runs to the Distiller below it (its wood vinegar coming in, its water going out) gets
     * no methanol, which would plug it (nookTechnology's Tar Still keeps its benzene out of such a line the same way).
     */
    public boolean lineReaches(ServerLevel level, BlockPos target, int limit) {
        java.util.ArrayDeque<FluidPipeBlockEntity> queue = new java.util.ArrayDeque<>();
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        queue.add(this);
        seen.add(this.worldPosition);
        while (!queue.isEmpty()) {
            FluidPipeBlockEntity pipe = queue.poll();
            BlockPos at = pipe.worldPosition;
            for (Direction side : SIDES) {
                BlockPos next = at.relative(side);
                if (!pipe.open(level, at, side)) {
                    continue;
                }
                if (next.equals(target)) {
                    return true;
                }
                FluidPipeBlockEntity other = pipe.pipeOn(level, at, side);
                if (other != null && seen.size() < limit && seen.add(next)) {
                    queue.add(other);
                }
            }
        }
        return false;
    }

    /**
     * This pipe's line as far as {@code limit} pipes: its pipes, and what it is joined to besides them and the block at
     * {@code except} - every block with a fluid capability on a joined side of one of its pipes (tanks, machines, another
     * mod's pipe), whether the pipe hands to it or draws from it. Walked through shut valves (a shut valve is still the
     * same line), never into a chunk not loaded: {@code whole} is false when the walk stopped at one, or at the limit.
     */
    public Line line(ServerLevel level, BlockPos except, int limit) {
        java.util.Map<BlockPos, java.util.Set<Direction>> ends = new java.util.LinkedHashMap<>();
        java.util.ArrayDeque<FluidPipeBlockEntity> queue = new java.util.ArrayDeque<>();
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        boolean whole = true;
        queue.add(this);
        seen.add(this.worldPosition);
        while (!queue.isEmpty()) {
            FluidPipeBlockEntity pipe = queue.poll();
            BlockPos at = pipe.worldPosition;
            for (Direction side : SIDES) {
                BlockPos next = at.relative(side);
                if (next.equals(except) || !PipeSides.joined(pipe.getBlockState(), side)) {
                    continue;
                }
                if (!level.isLoaded(next)) {
                    whole = false;
                    continue;
                }
                FluidPipeBlockEntity other = pipe.pipeOn(level, at, side);
                if (other != null) {
                    if (seen.contains(next)) {
                        continue;
                    }
                    if (seen.size() >= limit) {
                        whole = false;
                    } else {
                        seen.add(next.immutable());
                        queue.add(other);
                    }
                } else if (pipe.handlerOn(level, at, side) != null) {
                    ends.computeIfAbsent(next.immutable(), end -> new java.util.LinkedHashSet<>()).add(side.getOpposite());
                }
            }
        }
        return new Line(java.util.Collections.unmodifiableSet(seen), java.util.Collections.unmodifiableMap(ends), whole);
    }

    /**
     * A pipe line as {@link #line} found it: its pipes, what it is joined to, nearest first (each with every face of it
     * the line touches), and whether it was walked whole.
     */
    public record Line(java.util.Set<BlockPos> pipes, java.util.Map<BlockPos, java.util.Set<Direction>> ends, boolean whole) {}

    /**
     * How much {@code handler} takes now if it is this pipe's buffer, or its pulling side's view of it (as NeoForge's
     * insert counts it: capacity less what it holds - none of another fluid, which this does not tell apart); otherwise
     * {@link Integer#MAX_VALUE}, nothing known.
     */
    public int roomThrough(ResourceHandler<FluidResource> handler) {
        return handler == this.fluid || handler == this.intake ? this.buffer - this.stored() : Integer.MAX_VALUE;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, FluidPipeBlockEntity pipe) {
        if (level instanceof ServerLevel server) {
            pipe.measure(server, pos);
            if (pipe.pulling != 0) {
                pipe.draw(server, pos);
            }
            if (pipe.stored() > 0) {
                pipe.give(server, pos);
            }
            pipe.ticked(server);
            // now and then, each pipe at its own tick: a side joining nothing looks for a handler put up since
            if (Math.floorMod(server.getGameTime() + pos.hashCode(), (long) FluidPipeBlock.LOOK) == 0
                    && pipe.getBlockState().getBlock() instanceof FluidPipeBlock block) {
                block.lookBeside(server, pos, pipe.getBlockState());
            }
        }
    }

    /** After each tick's work: a fitting that shows its contents reads them here. */
    protected void ticked(ServerLevel level) {}

    /** What sits on {@code side}: a pipe of this kind, or null. */
    private @Nullable FluidPipeBlockEntity pipeOn(ServerLevel level, BlockPos pos, Direction side) {
        return level.getBlockEntity(pos.relative(side)) instanceof FluidPipeBlockEntity pipe && pipe.family() == this.family() ? pipe : null;
    }

    private @Nullable ResourceHandler<FluidResource> handlerOn(ServerLevel level, BlockPos pos, Direction side) {
        int i = side.ordinal();
        if (this.caches[i] == null) {
            this.caches[i] = BlockCapabilityCache.create(Capabilities.Fluid.BLOCK, level, pos.relative(side), side.getOpposite());
        }
        return this.caches[i].getCapability();
    }

    private boolean open(ServerLevel level, BlockPos pos, Direction side) {
        // nothing leaves through a side that is not joined; and never load a chunk to look at it (asked after the side,
        // read off the pipe's own state: asked first, every side of every pipe looked up a chunk several times a tick)
        return this.passes() && (this.joinedSides() & 1 << side.ordinal()) != 0 && loadedBeside(level, pos, side);
    }

    /**
     * {@code level.isLoaded(pos.relative(side))}, as vanilla's Level.isLoaded reads it - inside the build height, and the
     * chunk there loaded - without making a BlockPos for it: asked of every joined side
     * several times a tick, those were some 50 bytes a tick for each pipe (the performance pass, 2026-12-10).
     */
    private static boolean loadedBeside(ServerLevel level, BlockPos pos, Direction side) {
        int chunkX = net.minecraft.core.SectionPos.blockToSectionCoord(pos.getX() + side.getStepX());
        int chunkZ = net.minecraft.core.SectionPos.blockToSectionCoord(pos.getZ() + side.getStepZ());
        return !level.isOutsideBuildHeight(pos.getY() + side.getStepY()) && level.getChunkSource().hasChunk(chunkX, chunkZ);
    }

    /** The block state {@link #joinedSides} was read off. */
    private @Nullable BlockState sidesOf;
    private int joinedSides;

    /**
     * The sides joined, a bit for each {@link Direction#ordinal()}: {@link PipeSides#joined} for each, read again only
     * when the block state is another. Asked of the state side by side, a pipe in a line looked up a property some
     * twenty-five times a tick (the performance pass, 2026-12-10).
     */
    private int joinedSides() {
        BlockState state = this.getBlockState();
        if (state != this.sidesOf) {
            int sides = 0;
            for (Direction side : SIDES) {
                if (PipeSides.joined(state, side)) {
                    sides |= 1 << side.ordinal();
                }
            }
            this.joinedSides = sides;
            this.sidesOf = state;
        }
        return this.joinedSides;
    }

    /** Works out {@link #reach} from the neighbours: 0 beside a taker, else one more than the nearest pipe's. */
    private void measure(ServerLevel level, BlockPos pos) {
        int best = NOWHERE;
        for (Direction side : SIDES) {
            if (!this.open(level, pos, side)) {
                continue;
            }
            FluidPipeBlockEntity other = this.pipeOn(level, pos, side);
            if (other != null) {
                if (this.pullsFrom(side)) {
                    this.setPulling(side, false); // a pipe of the line set where the tank stood: it joins as pipes do
                }
                if (other.reach + 1 < best && this.mayGive(level, pos, side, other)) {
                    best = other.reach + 1;
                }
            } else if (!this.pullsFrom(side) && this.takes(level, side, this.handlerOn(level, pos, side))
                    && this.mayGive(level, pos, side, null)) {
                // (a side it pulls from is where fluid comes from, never where it goes)
                best = 0;
                break;
            }
        }
        this.reach = Math.min(best, NOWHERE);
    }

    /**
     * Whether claims let what this pipe holds go into the block on {@code side} ({@code there}, its block entity, if
     * known): see {@link DrawRights#mayMove}. An empty pipe is not asked - it counts every way on, and is asked once it
     * has something to hand on - since each asking is a break event every listener hears.
     */
    private boolean mayGive(ServerLevel level, BlockPos pos, Direction side, @Nullable BlockEntity there) {
        if (this.stored() <= 0) {
            return true;
        }
        BlockPos next = pos.relative(side);
        return DrawRights.mayMove(level, pos, this, next, there != null ? there : level.getBlockEntity(next));
    }

    /** {@link #candidates()} as resources, made once: an empty pipe asked its neighbours with a new list every tick. */
    private @Nullable List<FluidResource> candidateResources;

    private List<FluidResource> candidateResources() {
        if (this.candidateResources == null) {
            this.candidateResources = this.candidates().stream().map(FluidResource::of).toList();
        }
        return this.candidateResources;
    }

    /**
     * Whether {@code handler} would take some of what this pipe holds (or, empty, of anything it may carry): asked with
     * a millibucket, then with a full buffer ({@link Tanks#wouldTake}), the most the pipe hands on at once. So a cauldron,
     * which takes a bucket or nothing, is a taker of a pipe that holds a bucket (the Copper Pipe, and the Experience Pipe
     * since 1.5) and the line fills toward it, the pipe beside it handing it a bucket once it holds one; a pipe that held
     * less could never fill it, and is not sent toward it - counted, it would draw a line full from a tank to stand there.
     * <p>
     * An empty pipe has every liquid it may carry to ask about, and a neighbour that takes none (a machine that only
     * gives, a tank full to the brim) was asked about them all, a transaction each, every tick for as long as both stood
     * there (Nook Cask &amp; Cup's session, 2026-12-24). Its "no" to everything stands for a hopper's beat now, and the
     * liquid last taken is asked about first.
     */
    private boolean takes(ServerLevel level, Direction side, @Nullable ResourceHandler<FluidResource> handler) {
        int i = side.ordinal();
        if (handler == null) {
            this.refuser[i] = null; // (not held on to once it is gone)
            return false;
        }
        if (this.stored() > 0) {
            return Tanks.wouldTake(handler, this.resource(), this.buffer);
        }
        if (this.refuser[i] == handler && level.getGameTime() < this.refusedUntil[i]) {
            return false;
        }
        List<FluidResource> all = this.candidateResources();
        for (int n = 0; n < all.size(); n++) {
            int at = (this.lastTaken + n) % all.size();
            if (Tanks.wouldTake(handler, all.get(at), this.buffer)) {
                this.lastTaken = at;
                this.refuser[i] = null;
                return true;
            }
        }
        this.refuser[i] = handler;
        this.refusedUntil[i] = level.getGameTime() + OutputRetry.BEAT;
        return false;
    }

    /** Who last refused all an empty pipe may carry, on each side, and until when that answer stands: see {@link #takes}. */
    @SuppressWarnings("unchecked")
    private final @Nullable ResourceHandler<FluidResource>[] refuser = new ResourceHandler[6];
    private final long[] refusedUntil = new long[6];
    /** Which of {@link #candidateResources} a neighbour last said yes to. */
    private int lastTaken;

    /**
     * Hands fluid on: first to anything that is not a pipe of this kind, then all it can to pipes nearer to a taker,
     * and last half the difference to pipes as near as this one that hold less. Nothing ever goes to a pipe farther
     * from a taker, which is what stops two pipes passing the same fluid back and forth.
     */
    private void give(ServerLevel level, BlockPos pos) {
        int first = this.turn;
        for (int pass = 0; pass < 3; pass++) {
            for (int n = 0; n < SIDES.length; n++) {
                int held = this.stored();
                if (held <= 0) {
                    return;
                }
                Direction side = SIDES[(first + n) % SIDES.length];
                if (!this.open(level, pos, side)) {
                    continue;
                }
                FluidPipeBlockEntity other = this.pipeOn(level, pos, side);
                int amount;
                if (pass == 0) {
                    if (other != null || this.pullsFrom(side)) {
                        continue; // pipes come after; and nothing goes back out of a side that pulls
                    }
                    amount = held;
                } else if (other == null) {
                    continue;
                } else if (pass == 1) {
                    if (other.reach >= this.reach) {
                        continue;
                    }
                    amount = held;
                } else {
                    if (other.reach != this.reach) {
                        continue;
                    }
                    amount = (held - other.stored()) / 2; // even out, never uphill
                    if (amount <= 0) {
                        continue;
                    }
                }
                ResourceHandler<FluidResource> target = this.handlerOn(level, pos, side);
                if (target != null && this.mayGive(level, pos, side, other)) { // (not across a claim's edge where it may not go)
                    if (other != null && (target == other.fluid || target == other.intake)) {
                        // A pipe's own buffer (or its pulling side's view of it, which fills it alike): it takes no more
                        // than its room, as NeoForge's insert counts it (capacity less what it holds). Asked for more,
                        // Move.transfer took it all out, had it refused in part, rolled back and moved the room in a second
                        // transaction - every move of a line standing full and drawn slowly; and into a full pipe it moved
                        // nothing at all. The same room moved in one transaction, and none tried for nothing (the
                        // performance pass, 2026-12-10).
                        amount = Math.min(amount, other.buffer - other.stored());
                        if (amount <= 0) {
                            continue;
                        }
                    }
                    if (Move.transfer(this.fluid, target, this.resource(), amount) > 0) {
                        this.turn = (side.ordinal() + 1) % SIDES.length;
                    }
                }
            }
        }
    }

    /**
     * Draws fluid in through the sides set to pull, as much as the buffer has room for: a pipe pulls no faster than it
     * hands on, so a pulling line runs as full as one a tank pours into (a bucket a tick, in a Copper Pipe or an
     * Experience Pipe). Only while something down the line takes what it carries ({@link #reach}) - or a line with
     * nowhere to go would fill itself from the tank and sit full - and only a fluid this pipe carries, the one it
     * holds if it holds any.
     */
    private void draw(ServerLevel level, BlockPos pos) {
        if (this.reach >= NOWHERE) {
            return;
        }
        int first = this.drawTurn;
        for (int n = 0; n < SIDES.length; n++) {
            Direction side = SIDES[(first + n) % SIDES.length];
            if (!this.pullsFrom(side) || !this.open(level, pos, side)) {
                continue;
            }
            if (this.pipeOn(level, pos, side) != null) {
                this.setPulling(side, false); // (as in measure, which may have stopped at a taker before this side)
                continue;
            }
            int room = this.buffer - this.stored();
            if (room <= 0) {
                return;
            }
            ResourceHandler<FluidResource> source = this.handlerOn(level, pos, side);
            if (source == null) {
                continue;
            }
            for (int i = 0; i < source.size(); i++) {
                FluidResource held = source.getResource(i);
                if (held.isEmpty() || !this.carries(held) || this.stored() > 0 && !this.alike(this.resource(), held)) {
                    continue;
                }
                BlockPos from = pos.relative(side);
                if (!DrawRights.mayMove(level, from, level.getBlockEntity(from), pos, this)) {
                    break; // across a claim's edge, where its owner may not take (asked only once there is something to take)
                }
                if (Move.transfer(source, this.fluid, held, room) > 0) {
                    this.drawTurn = (side.ordinal() + 1) % SIDES.length;
                    break;
                }
            }
        }
    }

    /** What the Wrench's sneak-click leaves a side as. */
    public enum SideSetting { JOINED, PULLING, OFF }

    /** Whether {@code side} is set to pull (whether or not anything is there to pull from just now). */
    public boolean pullsFrom(Direction side) {
        return (this.pulling & 1 << side.ordinal()) != 0;
    }

    /** The sides set to pull that are joined to what they pull from, a bit for each: what is drawn and read out. */
    public int pullingJoined() {
        if (this.pulling == 0) {
            return 0; // most pipes: asked by the renderer every frame
        }
        int sides = 0;
        for (Direction side : SIDES) {
            if (this.pullsFrom(side) && PipeSides.joined(this.getBlockState(), side)) {
                sides |= 1 << side.ordinal();
            }
        }
        return sides;
    }

    /** Whether {@code side} may be set to pull: it is joined to something that is not a pipe of this line. */
    public boolean mayPull(ServerLevel level, Direction side) {
        return PipeSides.joined(this.getBlockState(), side) && this.pipeOn(level, this.worldPosition, side) == null;
    }

    /**
     * The Wrench's sneak-click on {@code side}: joined, then pulling, then off, then joined again. Pulling comes next
     * to joined because it is a way of being joined - the arm stays, fluid passes, only which way changes - and so off
     * still turns straight back to joined, as it always has: a side put back on never starts draining a tank by
     * surprise. Only a side against something that is not a pipe of the line can pull; between two pipes the click
     * goes on switching the side off and on, both pipes together ({@link PipeSides#toggle}).
     */
    public SideSetting cycle(ServerLevel level, Direction side) {
        BlockState state = this.getBlockState();
        if (PipeSides.isOff(state, side)) {
            PipeSides.toggle(level, this.worldPosition, state, side);
            return SideSetting.JOINED;
        }
        if (!this.pullsFrom(side) && this.mayPull(level, side)) {
            this.setPulling(side, true);
            return SideSetting.PULLING;
        }
        this.setPulling(side, false);
        PipeSides.toggle(level, this.worldPosition, state, side);
        return SideSetting.OFF;
    }

    private void setPulling(Direction side, boolean on) {
        int was = this.pulling;
        this.pulling = on ? was | 1 << side.ordinal() : was & ~(1 << side.ordinal());
        if (this.pulling == was) {
            return;
        }
        this.setChanged();
        if (this.level != null && !this.level.isClientSide()) {
            BlockState state = this.getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_CLIENTS); // the client draws the flange
            this.level.invalidateCapabilities(this.worldPosition); // and that side now only takes in
        }
    }

    /** Which sides it pulls from, for Jade: the rest a look at the pipe tells. */
    @Override
    public void readout(Consumer<Component> lines) {
        int sides = this.pullingJoined();
        for (Direction side : SIDES) {
            if ((sides & 1 << side.ordinal()) != 0) {
                lines.accept(Component.translatable("nookworks.pipe.pulling",
                        Component.translatable("direction.nookworks." + side.getSerializedName())));
            }
        }
    }

    /** A Condenser beside it saved before it showed ports gets its port now (PipePorts#showBesideOnLoad). */
    @Override
    public void onLoad() {
        super.onLoad();
        PipePorts.showBesideOnLoad(this);
    }

    /**
     * A structure set down turned or mirrored turns the pulling sides with it, as {@link PipeSides#turned} turns the
     * joins and the sides switched off, or a pipe would pull from its old side's way.
     */
    @Override
    public void applyStructureRotation(Mirror mirror, Rotation rotation) {
        int turned = 0;
        for (Direction side : SIDES) {
            if (this.pullsFrom(side)) {
                turned |= 1 << rotation.rotate(mirror.mirror(side)).ordinal();
            }
        }
        this.pulling = turned;
    }

    /**
     * The buffer neighbours see, from any side that is not switched off - and, for a fitting that joins only along its
     * axis (a Sight Glass, a Valve), only from the two ends: a tank set on top of one poured into its side.
     */
    public @Nullable ResourceHandler<FluidResource> handlerFor(@Nullable Direction side) {
        if (side != null && PipeSides.isOff(this.getBlockState(), side)) {
            return null; // switched off with the wrench: nothing comes in or goes out this way
        }
        if (side != null && this.getBlockState().getBlock() instanceof CopperFittingBlock
                && side.getAxis() != this.getBlockState().getValue(CopperFittingBlock.AXIS)) {
            return null;
        }
        if (!this.passes()) {
            return null; // a shut valve
        }
        return side != null && this.pullsFrom(side) ? this.intake : this.fluid;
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
        output.storeNullable("Owner", net.minecraft.core.UUIDUtil.CODEC, this.owner);
        this.fluid.serialize(output.child("Fluid"));
        if (this.pulling != 0) {
            output.putByte(PULLING, (byte) this.pulling);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag portTag, HolderLookup.Provider portLookup) {
        ValueInput input = ValueIO.input(this, portTag, portLookup); // PORT: 1.21.1 hands a tag
        super.loadAdditional(portTag, portLookup);
        this.owner = input.read("Owner", net.minecraft.core.UUIDUtil.CODEC).orElse(null);
        input.child("Fluid").ifPresent(this.fluid::deserialize);
        this.pulling = input.getByteOr(PULLING, (byte) 0) & ALL_SIDES; // a pipe saved before there was pulling has none
    }

    /**
     * The client is told only which sides pull, to draw their flanges; what flows, the blocks' states show. A fitting
     * (a Sight Glass, a Valve) has no sides to set and sends nothing.
     */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (PipeSides.isPipe(this.getBlockState())) {
            tag.putByte(PULLING, (byte) this.pulling);
        }
        return tag;
    }

    @Override
    public @Nullable ClientboundBlockEntityDataPacket getUpdatePacket() {
        return PipeSides.isPipe(this.getBlockState()) ? ClientboundBlockEntityDataPacket.create(this) : null;
    }
}

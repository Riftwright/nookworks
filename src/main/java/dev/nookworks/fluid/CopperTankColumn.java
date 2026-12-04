package dev.nookworks.fluid;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

import dev.nookworks.feature.DrawRights;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/**
 * Copper Tanks set one on another are one tank (the user, 2026-12-01: 「NWのタンクも、積んだら繋がって一つのタンクとして
 * 扱えるように（要はtec側の仕様に揃えてほしい）」「NWだけナーフさせておく意味、無いかなって」 - nookTechnology had them so
 * since 2026-10-31, and only with it installed): a pipe, a pump, a machine, a bucket or a bottle at any of them fills the
 * column from the bottom up and draws it from the top down, and Jade and a comparator read the whole of it
 * ({@link CopperTankBlockEntity}, {@link CopperTankBlock}). Each tank keeps its own sixteen buckets and its own sight
 * glass, so the column shows filling from the bottom; a tank still pours down into the one under it, so one set full on
 * an empty one settles. A run is the tanks through one holding one fluid, or none - a tank of another fluid ends it; a
 * run taller than {@link #MOST} is cut into columns of that many from its bottom up.
 *
 * <p>A column is a live view from one tank, its anchor, and works its tanks out again whenever it is used (at most once
 * a game tick, and again as soon as one of them has been broken): a pipe or a pump keeps the handler it was given for as
 * long as nothing tells it otherwise, and a column that kept the tanks it was made with would go on filling only those
 * as the stack grew, and go on drawing from a tank broken off it - fluid that tank's dropped item already holds. Its
 * anchor broken, it holds and takes nothing.
 */
public final class CopperTankColumn implements ResourceHandler<FluidResource> {
    /** Tanks in one column at most. */
    public static final int MOST = 16;

    /** The tank the column is seen from: the column is the one through it. */
    private final CopperTankBlockEntity anchor;
    /** Its tanks as last worked out, the lowest first, and the game time they were. */
    private List<CopperTankBlockEntity> seen = List.of();
    private long seenAt = Long.MIN_VALUE;

    /** The side of its anchor it is seen from, or null: a Copper Pipe there putting liquid in is told to its tanks. */
    private final @Nullable Direction side;

    private CopperTankColumn(CopperTankBlockEntity anchor, @Nullable Direction side) {
        this.anchor = anchor;
        this.side = side;
    }

    /** The column through {@code anchor} as one tank to fill and draw, whatever it grows or shrinks to: what a pipe is handed. */
    static CopperTankColumn following(CopperTankBlockEntity anchor) {
        return new CopperTankColumn(anchor, null);
    }

    /**
     * The column as the neighbour on {@code side} of its anchor sees it: as it is, liquid a Copper Pipe there puts in told
     * to each of its tanks ({@link CopperTankBlockEntity#pipedIn}), as a lone tank's side tells it - a column filled to a
     * tank's brim by pipe is the pack's quest "fill a tank" too.
     */
    CopperTankColumn fromSide(Direction side) {
        return new CopperTankColumn(this.anchor, side);
    }

    /** The column through {@code tank}, to read or use there and then; null where it stands alone (its own tank serves). */
    public static @Nullable CopperTankColumn of(CopperTankBlockEntity tank) {
        CopperTankColumn column = new CopperTankColumn(tank, null);
        return column.tanks().size() > 1 ? column : null;
    }

    /**
     * The column through the tank {@code tank}: its tanks, the lowest first; the tank alone where it stands alone. The
     * run through it is walked down to its lowest tank and cut into columns of {@link #MOST} from there up, so each tank
     * of a column, asked, gives the same column.
     */
    public static List<CopperTankBlockEntity> tanks(CopperTankBlockEntity tank) {
        Level level = tank.getLevel();
        if (level == null) {
            return List.of(tank);
        }
        Fluid fluid = tank.amount() > 0 ? tank.resource().getFluid() : null;
        List<CopperTankBlockEntity> run = new ArrayList<>();
        for (BlockPos at = tank.getBlockPos().below(); joining(level, at, fluid, run.isEmpty() ? tank : run.getLast()) instanceof CopperTankBlockEntity under;
                at = at.below()) {
            if (fluid == null && under.amount() > 0) {
                fluid = under.resource().getFluid();
            }
            run.add(under);
        }
        Collections.reverse(run);
        int from = run.size() / MOST * MOST; // where the asking tank's column starts in the run
        run.add(tank);
        for (BlockPos at = tank.getBlockPos().above(); run.size() < from + MOST && joining(level, at, fluid, run.getLast()) instanceof CopperTankBlockEntity over;
                at = at.above()) {
            if (fluid == null && over.amount() > 0) {
                fluid = over.resource().getFluid();
            }
            run.add(over);
        }
        return List.copyOf(run.subList(from, run.size()));
    }

    /**
     * Whether a Copper Tank stands directly over or under {@code tank}: then a pipe beside it is handed its column, which
     * follows the stack, and otherwise the tank's own handler.
     */
    public static boolean stacked(CopperTankBlockEntity tank) {
        Level level = tank.getLevel();
        return level != null && (tankAt(level, tank.getBlockPos().above()) || tankAt(level, tank.getBlockPos().below()));
    }

    /**
     * Tells whatever keeps a handler for the tanks directly over and under {@code pos} - pipes, pumps, other mods'
     * machines - to ask for it again: a tank set down or broken at {@code pos}. Only those two can have changed between
     * their own handler and their column ({@link #stacked}); every other tank's column follows the stack by itself, and
     * the game itself tells those at {@code pos}.
     */
    static void neighboursAskAgain(Level level, BlockPos pos) {
        for (BlockPos at : List.of(pos.above(), pos.below())) {
            if (tankAt(level, at)) {
                level.invalidateCapabilities(at);
            }
        }
    }

    /**
     * Tells the comparators at every tank stacked over and under {@code pos} to read again: a tank set down or broken
     * there changes what their columns hold in all (a comparator at any tank reads its column's whole), and the game
     * itself tells only those around {@code pos}. The whole run is followed, as one tank more or less moves where a run
     * taller than {@link #MOST} is cut. Not on a chunk's loading: nothing changed then.
     */
    static void comparatorsAlong(Level level, BlockPos pos) {
        for (Direction way : List.of(Direction.UP, Direction.DOWN)) {
            BlockPos at = pos.relative(way);
            for (int i = 0; i < MOST * MOST && tankAt(level, at); i++, at = at.relative(way)) {
                level.updateNeighbourForOutputSignal(at, level.getBlockState(at).getBlock());
            }
        }
    }

    private static boolean tankAt(Level level, BlockPos at) {
        return level.isLoaded(at) && level.getBlockEntity(at) instanceof CopperTankBlockEntity tank && !tank.isRemoved();
    }

    /**
     * The tank at {@code at} if it joins a run of {@code fluid} (null: of none yet) beside {@code next} - empty, or
     * holding that fluid, and of an owner who may move with {@code next}'s; else null.
     */
    private static @Nullable CopperTankBlockEntity joining(Level level, BlockPos at, @Nullable Fluid fluid, CopperTankBlockEntity next) {
        if (!level.isLoaded(at) || !(level.getBlockEntity(at) instanceof CopperTankBlockEntity tank) || tank.isRemoved()) {
            return null;
        }
        return (fluid == null || tank.amount() <= 0 || tank.resource().getFluid().isSame(fluid)) && together(level, tank, next) ? tank : null;
    }

    /**
     * Whether stacked tanks {@code a} and {@code b} are one column: of one owner (or none), or of owners each of whom
     * may move what the other's holds ({@link DrawRights}, as a tank asks before pouring into the one under it) - a
     * stranger's tank set under a claim's floor or over its ceiling would draw the claimed column dry through it
     * (nookTechnology's U4-1). The owners are the server's: a client joins them as they stand.
     */
    private static boolean together(Level level, CopperTankBlockEntity a, CopperTankBlockEntity b) {
        if (Objects.equals(a.owner(), b.owner()) || !(level instanceof ServerLevel server)) {
            return true;
        }
        return DrawRights.mayMove(server, a.getBlockPos(), a, b.getBlockPos(), b) && DrawRights.mayMove(server, b.getBlockPos(), b, a.getBlockPos(), a);
    }

    /** Its tanks now, the lowest first: its anchor alone where that stands alone; none once its anchor is broken. */
    public List<CopperTankBlockEntity> tanks() {
        Level level = this.anchor.getLevel();
        if (level == null || this.anchor.isRemoved()) {
            return List.of();
        }
        long now = level.getGameTime();
        if (now != this.seenAt || this.broken()) {
            this.seen = tanks(this.anchor);
            this.seenAt = now;
        }
        return this.seen;
    }

    /** Whether a tank it last saw has been broken since. */
    private boolean broken() {
        for (CopperTankBlockEntity tank : this.seen) {
            if (tank.isRemoved()) {
                return true;
            }
        }
        return false;
    }

    /** What it holds, as much as it holds: its fluid's amount, all its tanks' together. */
    public int amount() {
        int amount = 0;
        for (CopperTankBlockEntity tank : this.tanks()) {
            amount += tank.amount();
        }
        return amount;
    }

    public int capacity() {
        return this.tanks().size() * CopperTankBlockEntity.CAPACITY;
    }

    @Override
    public int size() {
        return this.tanks().isEmpty() ? 0 : 1;
    }

    @Override
    public FluidResource getResource(int index) {
        for (CopperTankBlockEntity tank : this.tanks()) {
            if (tank.amount() > 0) {
                return tank.resource();
            }
        }
        return FluidResource.EMPTY;
    }

    @Override
    public long getAmountAsLong(int index) {
        return this.amount();
    }

    @Override
    public long getCapacityAsLong(int index, FluidResource resource) {
        long capacity = 0;
        for (CopperTankBlockEntity tank : this.tanks()) {
            capacity += tank.fluidHandler().getCapacityAsLong(0, resource);
        }
        return capacity;
    }

    @Override
    public boolean isValid(int index, FluidResource resource) {
        List<CopperTankBlockEntity> tanks = this.tanks();
        return !tanks.isEmpty() && tanks.getFirst().fluidHandler().isValid(0, resource);
    }

    /**
     * Filled from the bottom up: each tank as much as it takes, the lowest first. Nothing of a fluid other than the one it
     * holds: an empty tank over its last full one would take it, and the column would be two.
     */
    @Override
    public int insert(int index, FluidResource resource, int amount, TransactionContext transaction) {
        FluidResource held = this.getResource(0);
        if (!held.isEmpty() && !held.equals(resource)) {
            return 0;
        }
        Level level = this.anchor.getLevel();
        boolean piped = this.side != null && level != null
                && level.getBlockEntity(this.anchor.getBlockPos().relative(this.side)) instanceof CopperPipeBlockEntity;
        int taken = 0;
        for (CopperTankBlockEntity tank : this.tanks()) {
            if (taken >= amount) {
                break;
            }
            if (piped) {
                tank.pipedIn(); // marked as it goes in, as a lone tank's side marks it
            }
            taken += tank.fluidHandler().insert(0, resource, amount - taken, transaction);
        }
        return taken;
    }

    /** Drawn from the top down. */
    @Override
    public int extract(int index, FluidResource resource, int amount, TransactionContext transaction) {
        List<CopperTankBlockEntity> tanks = this.tanks();
        int given = 0;
        for (int i = tanks.size() - 1; i >= 0 && given < amount; i--) {
            given += tanks.get(i).fluidHandler().extract(0, resource, amount - given, transaction);
        }
        return given;
    }
}

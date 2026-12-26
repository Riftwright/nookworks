package dev.nookworks.machine;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import dev.nookworks.Nookworks;
import dev.nookworks.NookworksConfig;
import dev.nookworks.block.EnergyCableBlock;
import dev.nookworks.block.PipeSides;
import dev.nookworks.experience.Move;
import dev.nookworks.feature.DrawRights;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import dev.nookworks.port.core.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.nookworks.port.transfer.Capabilities;
import net.neoforged.neoforge.capabilities.ICapabilityInvalidationListener;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import dev.nookworks.port.transfer.ResourceHandler;
import dev.nookworks.port.transfer.EnergyHandler;
import dev.nookworks.port.transfer.ItemResource;
import dev.nookworks.port.transfer.ItemUtil;
import dev.nookworks.port.transfer.VanillaContainerWrapper;
import dev.nookworks.port.transfer.VanillaInventoryCodeHooks;
import dev.nookworks.port.transfer.Transaction;
import dev.nookworks.port.transfer.TransactionContext;

/**
 * Shared item output and energy distribution for Nookworks machines.
 * <p>
 * The energy network: a Generator - or another mod, through a cable's capability - sends power through Energy Cables
 * to every energy handler the cables touch. A network is walked once and shared by everything that sends into it, and
 * kept until something on it or beside it changes ({@link #networkChanged}), or for a second or two at most, so that
 * another mod's machine whose power comes and goes without a block changing is found again. Nothing is read through a
 * chunk that is not loaded already: a network stops at the edge of the loaded world, and never keeps a chunk loaded.
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public final class MachineIO {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Whether a network cut short by the reach has been named in the log yet this run: once is enough to point at it. */
    private static boolean toldOfCut;

    /**
     * What takes items at {@code pos} through {@code side}, as a hopper or a dropper finds it: the block's handler, else an
     * entity there that holds items - a chest or hopper minecart on a rail, a chest boat, or another mod's that gives
     * NeoForge's automation handler. Our machines looked for blocks alone, so what a hopper would have put in a chest
     * minecart under it a Sifter dropped onto the rail (the user, 2026-11-25: 「直していいよ」). Null with neither. A chest
     * tied up with rope where it rides takes and gives nothing, as for a hopper: what would have gone in waits.
     */
    public static @Nullable ResourceHandler<ItemResource> itemsAt(Level level, BlockPos pos, Direction side) {
        var handler = level.getCapability(Capabilities.Item.BLOCK, pos, side);
        if (handler != null) {
            return handler;
        }
        // a tied one answers with a handler of no slots (ChestVehicles.KEPT_SHUT)
        var found = VanillaInventoryCodeHooks.getEntityContainerOrHandler(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, side);
        return found.container() != null ? VanillaContainerWrapper.of(found.container()) : found.itemHandler();
    }

    /**
     * Whether the entities at {@code pos} are in: a cart or a boat there is found only then. A machine ticks only once
     * its own chunk's are, so the cell under it always is; one in front of it in the next chunk, or an Item Warp's
     * receiver far off, may have its blocks a moment before its entities, and what went out there then went beside a
     * cart not yet in (r23 self-review). Nothing is dropped there until they are.
     */
    public static boolean entitiesLoaded(Level level, BlockPos pos) {
        return !(level instanceof ServerLevel server) || server.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(pos));
    }

    /**
     * Whether a rail lies at {@code pos}: no machine drops anything there. What would have gone onto it waits in the
     * machine for the next cart, which it fills as a hopper would (the user, 2026-11-26: 「レール側だけ制御しとけばいいよね」).
     * A line loading carts needs nothing but the rail's own redstone: no detector rail to stop the machine between carts,
     * which left a tail on the rail for up to a second after a cart had gone (a detector rail looks again only every 20
     * ticks; r23 self-review). Vanilla's rails, and another mod's tagged as rails or made as one.
     */
    public static boolean railAt(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.is(BlockTags.RAILS) || state.getBlock() instanceof BaseRailBlock;
    }

    /**
     * The rail a thing let go at {@code pos} comes to rest on, falling straight down through open cells (four at most,
     * not through a liquid); null when it lands on none. A machine set a block or two above a rail dropped onto it all
     * the same (nookTechnology's find for its furnace ports, 2026-11-26: the rule is about where a thing lands).
     * nookTechnology's Conveyor Belt mirrors this loop on the client: a change to its reach or its liquid rule is told to
     * that add-on, or the belt's ends there go out of step.
     */
    public static @Nullable BlockPos railBelow(ServerLevel level, BlockPos pos) {
        BlockPos at = pos;
        for (int fall = 0; fall <= 4 && level.isLoaded(at); fall++) {
            if (railAt(level, at)) {
                return at;
            }
            if (!open(level, at) || !level.getFluidState(at).isEmpty()) {
                return null;
            }
            at = at.below();
        }
        return null;
    }

    /**
     * What is let go at {@code pos} when it would land on a rail ({@link #railBelow}): into a cart standing there, the
     * rest given back to wait; all of it with no cart. Null when it lands on no rail, for the caller to drop it.
     */
    public static @Nullable ItemStack ontoRail(ServerLevel level, BlockPos pos, ItemStack stack) {
        BlockPos rail = railBelow(level, pos);
        if (rail == null) {
            return null;
        }
        var cart = entitiesLoaded(level, rail) ? itemsAt(level, rail, Direction.UP) : null;
        return cart == null ? stack : ItemUtil.insertItemReturnRemaining(cart, stack.copy(), false, null);
    }

    /**
     * Into the container below {@code pos} if there is one (returns what did not fit), otherwise dropped out where there
     * is room ({@link #dropOut}); with no room, or a rail under it with no cart on it, all of it comes back and waits in
     * the machine - as it does for another mod's pipe set on it to take it out ({@link ForeignOutlets}).
     */
    public static ItemStack deliverBelow(ServerLevel level, BlockPos pos, ItemStack stack) {
        var handler = itemsAt(level, pos.below(), Direction.UP);
        if (handler != null) {
            return ItemUtil.insertItemReturnRemaining(handler, stack.copy(), false, null);
        }
        ItemStack onto = ontoRail(level, pos.below(), stack);
        if (onto != null) {
            return onto; // into a cart on a rail further down, or waiting for one
        }
        if (ForeignOutlets.takes(level, pos, stack)) {
            return stack;
        }
        return dropOut(level, pos, stack.copy()) ? ItemStack.EMPTY : stack;
    }

    /**
     * The same for what an old world kept in a slot the machine no longer has: put out by the mod's doing, maybe with its
     * owner far away, it lies until it is fetched, as what a broken barrel spills does, and does not go in five minutes.
     */
    static ItemStack putOutLeftover(ServerLevel level, BlockPos pos, ItemStack stack) {
        if (itemsAt(level, pos.below(), Direction.UP) != null || railBelow(level, pos.below()) != null) {
            return deliverBelow(level, pos, stack);
        }
        return dropOut(level, pos, stack.copy(), true) ? ItemStack.EMPTY : stack;
    }

    /** Into the container below {@code pos} if there is one; what did not go in, or all of it with none, comes back. */
    public static ItemStack intoBelow(ServerLevel level, BlockPos pos, ItemStack stack) {
        var handler = itemsAt(level, pos.below(), Direction.UP);
        return handler == null ? stack : ItemUtil.insertItemReturnRemaining(handler, stack.copy(), false, null);
    }

    /**
     * What a machine worked by its handle has made, sent on much as a dropper sends what it holds (the user, 2026-10-31:
     * 「ドロッパーみたいに、よこにアイテムポイする方式に」 - an Oil Press with a pipe under it for its oil still has its cakes
     * gathered): into a container under it, as before, else into one in front of it, else out of its front - the spout
     * or chute each is drawn with - dropping onto the ground just in front, for a hopper set in the floor there or a
     * Magnet Chest to gather. {@code stack} is shrunk by what went; with a block in front that is neither a container nor
     * open where things come out, or a rail with no cart on it ({@link #railAt}), the rest waits in the machine, as it
     * does for another mod's pipe set on it ({@link ForeignOutlets}). Nothing goes into a chunk not loaded.
     */
    public static void handOut(ServerLevel level, BlockPos pos, Direction front, ItemStack stack) {
        for (Direction side : new Direction[] {Direction.DOWN, front}) {
            BlockPos next = pos.relative(side);
            if (stack.isEmpty() || !level.isLoaded(next)) {
                continue;
            }
            var target = itemsAt(level, next, side.getOpposite());
            if (target != null) {
                stack.shrink(Move.insert(target, ItemResource.of(stack), stack.getCount()));
            } else if (side == front && mouthOpen(level, next, front) && entitiesLoaded(level, next)
                    && ontoRail(level, next, stack) instanceof ItemStack onto) {
                stack.setCount(onto.getCount()); // landing on a rail: into a cart there, else it waits
            } else if (side == front && mouthOpen(level, next, front) && entitiesLoaded(level, next)
                    && !ForeignOutlets.takes(level, pos, stack)) {
                // out of the spout, a fifth of a block up, with a little push: it drops in the block in front, not two or
                // three blocks off as a dropper throws (seen in the game: a press on a pipe sent its cakes four blocks)
                var random = level.getRandom();
                double push = random.triangle(0.07, 0.015);
                level.addFreshEntity(new ItemEntity(level, pos.getX() + 0.5 + front.getStepX() * 0.65, pos.getY() + 0.2,
                        pos.getZ() + 0.5 + front.getStepZ() * 0.65, stack.copy(), front.getStepX() * push + random.triangle(0.0, 0.015),
                        0.1, front.getStepZ() * push + random.triangle(0.0, 0.015)));
                stack.setCount(0);
            }
        }
    }

    /**
     * Whether a thing handed out of a machine's front has room to come out into {@code next}: nothing there in the half of
     * the block nearest the machine, from just over a carpet to half way up. A carpet or a snow layer in front is no wall;
     * a slab, a stair, a fence or a pipe is.
     */
    private static boolean mouthOpen(ServerLevel level, BlockPos next, Direction front) {
        VoxelShape shape = shapeAt(level, next);
        if (shape.isEmpty()) {
            return true;
        }
        double x0 = front.getStepX() > 0 ? 0.0 : front.getStepX() < 0 ? 0.5 : 0.0;
        double z0 = front.getStepZ() > 0 ? 0.0 : front.getStepZ() < 0 ? 0.5 : 0.0;
        double x1 = front.getStepX() != 0 ? x0 + 0.5 : 1.0;
        double z1 = front.getStepZ() != 0 ? z0 + 0.5 : 1.0;
        return !Shapes.joinIsNotEmpty(shape, Shapes.box(x0, 0.1, z0, x1, 0.5, z1), BooleanOp.AND);
    }

    /**
     * Drops it out of the block where there is room ({@link #dropOut}); with none, or a rail under it, on top all the
     * same, as before 1.3:
     * for a caller that has nowhere to keep it. Kept as it was for other mods (nookTechnology 0.1.1 calls it, by this
     * signature); ours call {@link #dropOut} and keep what finds no room.
     */
    public static void popOut(ServerLevel level, BlockPos pos, ItemStack stack) {
        if (dropOut(level, pos, stack)) {
            return;
        }
        BlockPos beside = open(level, pos.above()) ? null : openBeside(level, pos); // (a rail under it, and a hopper on top)
        level.addFreshEntity(beside == null ? new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, stack, 0.0, 0.0, 0.0)
                : new ItemEntity(level, beside.getX() + 0.5, beside.getY() + 0.1, beside.getZ() + 0.5, stack, 0.0, 0.0, 0.0));
    }

    /**
     * Drops below the block if that space is open, otherwise on top if that is, otherwise beside it, the first side
     * open (as the Recycler does); false, and nothing dropped, with all of them closed. It was dropped on top whatever
     * stood there, so with a block on top as well (stone over a Crusher standing on stone, a Vacuum Distiller's column)
     * it came out inside that block and was pushed out of it wherever it could go (nookTechnology's find, 2026-11-01).
     * Never onto a rail, where it would land ({@link #railBelow}): with one under it, false - kept for the next cart, not set down on top or
     * beside instead - and one on top or beside is passed over.
     */
    public static boolean dropOut(ServerLevel level, BlockPos pos, ItemStack stack) {
        return dropOut(level, pos, stack, false);
    }

    static boolean dropOut(ServerLevel level, BlockPos pos, ItemStack stack, boolean lasting) {
        if (railBelow(level, pos.below()) != null) {
            return false;
        }
        Vec3 at = null;
        if (open(level, pos.below())) {
            at = new Vec3(pos.getX() + 0.5, pos.getY() - 0.4, pos.getZ() + 0.5);
        } else if (open(level, pos.above()) && !railAt(level, pos.above())) {
            at = new Vec3(pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5);
        } else {
            BlockPos beside = openBeside(level, pos);
            if (beside != null) {
                at = new Vec3(beside.getX() + 0.5, beside.getY() + 0.1, beside.getZ() + 0.5);
            }
        }
        if (at == null) {
            return false;
        }
        ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, stack, 0.0, 0.0, 0.0);
        if (lasting) {
            item.setUnlimitedLifetime();
        }
        level.addFreshEntity(item);
        return true;
    }

    /**
     * The first side of {@code pos} a thing may be set down in: not lava, fire or water, which only an open cell under it
     * ever took before; no rail; nor the next chunk before its entities are in (as the front of handOut: nookTechnology's
     * find, 2026-11-28). Null with none.
     */
    public static @Nullable BlockPos openBeside(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos beside = pos.relative(side);
            if (level.isLoaded(beside) && entitiesLoaded(level, beside) && open(level, beside) && level.getFluidState(beside).isEmpty()
                    && !level.getBlockState(beside).is(BlockTags.FIRE) && railBelow(level, beside) == null) {
                return beside;
            }
        }
        return null;
    }

    private static boolean open(ServerLevel level, BlockPos pos) {
        return shapeAt(level, pos).isEmpty();
    }

    /**
     * What a thing lying in the cell at {@code pos} would meet. PORT: asked with a context, as a moving entity asks: asked
     * without one, 1.21.1 answers from what it worked out for the block with no world round it, and Industrial Foregoing's
     * Transporter, whose shape is its block entity's, was nothing at all there - a Crusher let its dust go into it (2026-12-16).
     */
    private static VoxelShape shapeAt(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos, net.minecraft.world.phys.shapes.CollisionContext.empty());
    }

    /**
     * An energy receiver reached through the network, and every side of it the network touches. A machine can
     * refuse energy on one face and take it on another, so all of them are kept, not just the first one found.
     */
    public record Receiver(BlockPos pos, List<Direction> sides) {}

    /**
     * A block that is part of a machine whose block entity stands at another place (a Recycler's intake, over its body):
     * power sent to it is asked of claims as sent to the body, whose owner it is.
     */
    public interface Part {
        /** Where the block entity of the machine whose part stands at {@code pos} as {@code state} is. */
        BlockPos body(BlockState state, BlockPos pos);
    }

    /**
     * What a receiver takes power through, as last found: its handler through each side the network touches, and the
     * block entity that answers for it to claims (its own, or a part's body). Found again when NeoForge says what stands
     * there changed (a block entity set down or taken away, its chunk loaded or unloaded, a block saying its handlers
     * changed), and after a walk's time at most, as the networks are, for another mod's machine that changes unsaid.
     * Until then it is asked as found: every generator on a network looked up every receiver's chunk, block, block entity
     * and each side's capability every tick (the 10-19 performance audit).
     */
    private static final class Feed implements ICapabilityInvalidationListener {
        @Nullable EnergyHandler handler;
        @Nullable BlockEntity owner;
        /**
         * The chunk it was found in, to see it leave the full world: dropping below FULL (on its way to unloading) is
         * told by no invalidation, and a receiver there was nobody's to the per-tick {@link #loadedChunk} it stands for.
         */
        @Nullable LevelChunk chunk;
        /** When it is to be found again; never found yet, or told of a change: now. */
        long until = Long.MIN_VALUE;
        long usedAt;
        boolean listening;

        @Override
        public boolean onInvalidate() {
            this.until = Long.MIN_VALUE;
            this.listening = false;
            // let go of what was there: a base everyone left keeps its feeds until a generator sweeps them, and they
            // held its unloaded chunks and block entities meanwhile (found again before any is read)
            this.handler = null;
            this.owner = null;
            this.chunk = null;
            return false; // listened for again as it is next found
        }
    }

    /**
     * The chunk {@code pos} is in, if it is loaded - without loading it, or keeping it loaded. Reading a block through
     * the level does both: each read leaves a ticket that holds its chunk a tick longer, so a network read every tick
     * would hold every chunk it runs through loaded for good, after everyone had gone, and load one that had gone
     * unloaded on the spot, the server waiting on it.
     */
    public static @Nullable LevelChunk loadedChunk(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
    }

    /**
     * The receiver's energy handler, through whichever of its touched sides will take energy: an insert is offered
     * to each side in turn. The amount and capacity are the first side's - one machine, one store. Null when no
     * side has a handler any more, or its chunk is not loaded.
     */
    public static @Nullable EnergyHandler handlerOf(ServerLevel level, Receiver receiver) {
        return handlerOf(level, receiver, null, null);
    }

    /**
     * As {@link #handlerOf(ServerLevel, Receiver)}, for power sent from {@code origin} by {@code giver} (the block entity
     * there; null for a cable another mod puts power into): null too where claims keep it from the receiver
     * ({@link DrawRights#mayMove}). Asked only of a receiver with room - one that is full is handed back, to be given
     * nothing. One that tells of no room at all (a capacity of 0: another mod's cable that keeps nothing and passes power
     * straight on) is not taken for full, as it may take power all the same: it is asked too (r15 fix check 4, N3). Its
     * block entity is read through its loaded chunk, as the rest is: read through the level, every receiver's chunk was
     * held loaded by the generator asking every tick (r15 fix check 3).
     */
    public static @Nullable EnergyHandler handlerOf(ServerLevel level, Receiver receiver, @Nullable BlockPos origin, @Nullable BlockEntity giver) {
        Kept kept = KEPT.computeIfAbsent(level.dimension(), k -> new Kept());
        return given(level, kept.feeds.computeIfAbsent(receiver, r -> new Feed()), receiver, origin, giver);
    }

    /** {@link #handlerOf(ServerLevel, Receiver, BlockPos, BlockEntity)}, through the receiver's {@code feed}. */
    private static @Nullable EnergyHandler given(ServerLevel level, Feed feed, Receiver receiver, @Nullable BlockPos origin,
            @Nullable BlockEntity giver) {
        long now = level.getGameTime();
        if (now >= feed.until || feed.chunk != null && !feed.chunk.getFullStatus().isOrAfter(FullChunkStatus.FULL)) {
            feed.until = find(level, receiver, feed) ? until(now, receiver.pos()) : now + 1;
        }
        feed.usedAt = now;
        EnergyHandler handler = feed.handler;
        if (handler == null || origin == null
                || handler.getCapacityAsLong() > 0 && handler.getAmountAsLong() >= handler.getCapacityAsLong()
                || DrawRights.mayMove(level, origin, giver, receiver.pos(), feed.owner)) {
            return handler;
        }
        return null; // across a claim's edge from where the power comes, where it may not go
    }

    /**
     * Finds what {@code receiver} takes power through, read through its loaded chunk; out of the loaded world, nothing (it
     * gets nothing, and is not loaded to be given it) - and false, to be looked for again next tick, as the chunk may come
     * back into the full world with no word from NeoForge. Otherwise NeoForge tells the feed when it may have changed.
     */
    private static boolean find(ServerLevel level, Receiver receiver, Feed feed) {
        if (!feed.listening) {
            level.registerCapabilityListener(receiver.pos(), feed);
            feed.listening = true;
        }
        LevelChunk chunk = loadedChunk(level, receiver.pos());
        feed.chunk = chunk;
        if (chunk == null) {
            feed.handler = null;
            feed.owner = null;
            return false;
        }
        BlockState state = chunk.getBlockState(receiver.pos());
        BlockEntity blockEntity = state.hasBlockEntity() ? chunk.getBlockEntity(receiver.pos()) : null;
        feed.handler = sidesHandler(level, receiver, state, blockEntity);
        // a part answers as its body (r4: a Recycler's intake, having no block entity of its own - an empty one since
        // 2026-12-09, UpperHalfBlockEntity - was asked as nobody's: a stranger's intake touching a claimed cable was
        // powered while the body was refused); the body stands in the same column, so in the same chunk
        feed.owner = state.getBlock() instanceof Part part ? chunk.getBlockEntity(part.body(state, receiver.pos())) : blockEntity;
        return true;
    }

    /** The handler of the receiver standing as {@code state}, with {@code blockEntity}, through each touched side. */
    private static @Nullable EnergyHandler sidesHandler(ServerLevel level, Receiver receiver, BlockState state, @Nullable BlockEntity blockEntity) {
        List<EnergyHandler> handlers = new ArrayList<>(receiver.sides().size());
        for (Direction side : receiver.sides()) {
            EnergyHandler handler = level.getCapability(Capabilities.Energy.BLOCK, receiver.pos(), state, blockEntity, side);
            // once each: a machine that gives every side the same store (ours do) took a cable touching two sides twice
            // over, past what it takes in a tick
            if (handler != null && handlers.stream().noneMatch(h -> h == handler)) {
                handlers.add(handler);
            }
        }
        if (handlers.size() <= 1) {
            return handlers.isEmpty() ? null : handlers.get(0);
        }
        EnergyHandler first = handlers.get(0);
        return new EnergyHandler() {
            @Override
            public long getAmountAsLong() {
                return first.getAmountAsLong();
            }

            @Override
            public long getCapacityAsLong() {
                return first.getCapacityAsLong();
            }

            @Override
            public int insert(int amount, TransactionContext transaction) {
                int accepted = 0;
                for (EnergyHandler handler : handlers) {
                    if (accepted >= amount) {
                        break;
                    }
                    accepted += handler.insert(amount - accepted, transaction);
                }
                return accepted;
            }

            @Override
            public int extract(int amount, TransactionContext transaction) {
                int taken = 0;
                for (EnergyHandler handler : handlers) {
                    if (taken >= amount) {
                        break;
                    }
                    taken += handler.extract(amount - taken, transaction);
                }
                return taken;
            }
        };
    }

    /**
     * A cable network as walked from one of its cables: the cables walked, every energy handler they touch with the
     * sides touched, and whether cables were still to follow when the walk stopped at the reach. Shared by every
     * generator beside it and every insert another mod makes into it, until it goes stale or runs out its time.
     */
    private static final class Network {
        final List<Receiver> receivers;
        /** The generators of ours the cables touch (they take no power in, so are no receivers): for PowerNetworks. */
        final List<BlockPos> generators;
        /** Each receiver's feed, in the same order. */
        final List<Feed> feeds;
        final boolean cut;
        final long until;
        boolean stale;
        /**
         * The tick a push looked through all of them and none had room: the others of that tick need not look again. A base
         * stands so most of the time - its machines full, its Generators too - and 64 Generators by 64 furnaces were
         * 4,096 looks a tick for nothing (the review of 2026-12-24).
         */
        long fullAt = -1;

        Network(List<Receiver> receivers, List<Feed> feeds, List<BlockPos> generators, boolean cut, long until) {
            this.receivers = receivers;
            this.feeds = feeds;
            this.generators = generators;
            this.cut = cut;
            this.until = until;
        }

        boolean fresh(long now) {
            return !this.stale && now < this.until;
        }
    }

    /**
     * Where one origin - a generator, or a cable another mod puts power into - sends: what touches it straight on,
     * and the networks of the cables beside it (or its own), as one list. Fresh while they all are.
     */
    private static final class Reach {
        final List<Receiver> receivers;
        /** Each receiver's feed, in the same order. */
        final List<Feed> feeds;
        final List<Network> networks;
        final boolean cut;
        final long until;
        boolean stale;

        Reach(List<Receiver> receivers, List<Feed> feeds, List<Network> networks, boolean cut, long until) {
            this.receivers = receivers;
            this.feeds = feeds;
            this.networks = networks;
            this.cut = cut;
            this.until = until;
        }

        /** The one network whose list this is, or null: another's too, or a machine touched straight on. */
        @Nullable Network only() {
            return this.networks.size() == 1 && this.networks.getFirst().receivers == this.receivers ? this.networks.getFirst() : null;
        }

        boolean fresh(long now) {
            if (this.stale || now >= this.until) {
                return false;
            }
            for (Network network : this.networks) {
                if (!network.fresh(now)) {
                    return false;
                }
            }
            return true;
        }
    }

    /** What is kept for one level: each walked cable's network, each origin's reach, each receiver's feed. Server thread only. */
    private static final class Kept {
        final Map<BlockPos, Network> byCable = new HashMap<>();
        final Map<BlockPos, Reach> byOrigin = new HashMap<>();
        final Map<Receiver, Feed> feeds = new HashMap<>();
        long sweptAt;
    }

    private static final Map<ResourceKey<Level>, Kept> KEPT = new HashMap<>();
    /** The least a walk is trusted with nothing changing on it: another mod's machine that changed unseen is found by then. */
    private static final int KEEP = 20;
    /** How often what has run out its time is cleared away, so networks no longer used do not pile up. */
    private static final int SWEEP = 600;

    /**
     * When a walk from {@code start} runs out: {@link #KEEP} ticks and up to as many again, by place - so that the
     * networks of a big base are walked again at different ticks, not all in the same one.
     */
    private static long until(long now, BlockPos start) {
        return now + KEEP + Math.floorMod(start.hashCode(), KEEP);
    }

    /**
     * Something at {@code pos} changed the energy network - a cable set down, broken, or a side of it turned off or on;
     * a machine of ours set down or broken: the networks on or beside it, and the reach of whatever sends from beside
     * it, are walked again when next used. Nothing elsewhere is touched.
     */
    public static void networkChanged(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        Kept kept = KEPT.get(server.dimension());
        if (kept == null) {
            return;
        }
        forget(kept, pos);
        for (Direction dir : Direction.values()) {
            forget(kept, pos.relative(dir));
        }
    }

    /** Every network everywhere is stale: the reach setting changed. */
    public static void networkChanged() {
        for (Kept kept : KEPT.values()) {
            kept.byCable.values().forEach(network -> network.stale = true);
            kept.byOrigin.values().forEach(reach -> reach.stale = true);
            kept.byCable.clear();
            kept.byOrigin.clear();
        }
    }

    private static void forget(Kept kept, BlockPos pos) {
        Network network = kept.byCable.remove(pos);
        if (network != null) {
            network.stale = true;
        }
        Reach reach = kept.byOrigin.remove(pos);
        if (reach != null) {
            reach.stale = true;
        }
    }

    /**
     * Every non-cable energy handler reachable from {@code origin}: its direct neighbours and anything connected
     * through Energy Cables, up to the reach of the {@code energyCableReach} setting. {@code origin} itself is never
     * included, nor a Generator (which takes no power in). Each receiver's handler is kept as found until NeoForge says
     * it may have changed ({@link Feed}).
     */
    public static List<Receiver> receivers(ServerLevel level, BlockPos origin) {
        return reach(level, origin).receivers;
    }

    /**
     * Whether a network from {@code origin} runs on past the reach, so that the machines further along get nothing
     * from it. A Generator says so on its screen.
     */
    public static boolean cutShort(ServerLevel level, BlockPos origin) {
        return reach(level, origin).cut;
    }

    /**
     * The generators of ours (Generator, Diesel Generator, Creative Generator) on the networks of the cables beside
     * {@code origin} (or of the cable there), as walked and kept: {@code origin} itself among them when it is one.
     */
    public static List<BlockPos> generators(ServerLevel level, BlockPos origin) {
        Set<BlockPos> found = new java.util.LinkedHashSet<>();
        LevelChunk here = loadedChunk(level, origin);
        if (here != null && isGenerator(here.getBlockEntity(origin))) {
            found.add(origin.immutable());
        }
        for (Network network : reach(level, origin).networks) {
            found.addAll(network.generators);
        }
        return List.copyOf(found);
    }

    private static boolean isGenerator(@Nullable BlockEntity blockEntity) {
        return blockEntity instanceof GeneratorBlockEntity || blockEntity instanceof DieselGeneratorBlockEntity
                || blockEntity instanceof CreativeGeneratorBlockEntity;
    }

    private static Reach reach(ServerLevel level, BlockPos origin) {
        Kept kept = KEPT.computeIfAbsent(level.dimension(), k -> new Kept());
        long now = level.getGameTime();
        sweep(kept, now);
        Reach known = kept.byOrigin.get(origin);
        if (known != null && known.fresh(now)) {
            return known;
        }
        Map<BlockPos, List<Direction>> found = new LinkedHashMap<>();
        List<Network> networks = new ArrayList<>();
        LevelChunk chunk = loadedChunk(level, origin);
        if (chunk != null && chunk.getBlockState(origin).getBlock() instanceof EnergyCableBlock) {
            networks.add(networkAt(level, kept, origin, now)); // a cable sends into its own network
        } else if (chunk != null) {
            for (Direction dir : Direction.values()) {
                BlockPos next = origin.relative(dir);
                LevelChunk nextChunk = loadedChunk(level, next);
                if (nextChunk == null) {
                    continue;
                }
                BlockState nextState = nextChunk.getBlockState(next);
                if (nextState.getBlock() instanceof EnergyCableBlock) {
                    if (!PipeSides.isOff(nextState, dir.getOpposite())) {
                        Network network = networkAt(level, kept, next, now);
                        if (networks.stream().noneMatch(n -> n == network)) {
                            networks.add(network);
                        }
                    }
                } else if (receives(level, nextChunk, next, nextState, dir.getOpposite())) {
                    addSide(found, next, dir.getOpposite());
                }
            }
        }
        if (found.isEmpty() && networks.size() == 1) {
            Network only = networks.getFirst();
            if (only.receivers.stream().noneMatch(receiver -> receiver.pos().equals(origin))) {
                // a Generator on a line and nothing else: the line's own lists, not a copy for each of its Generators
                Reach reach = new Reach(only.receivers, only.feeds, List.of(only), only.cut, until(now, origin));
                kept.byOrigin.put(origin.immutable(), reach);
                return reach;
            }
        }
        boolean cut = false;
        for (Network network : networks) {
            cut |= network.cut;
            for (Receiver receiver : network.receivers) {
                if (!receiver.pos().equals(origin)) {
                    for (Direction side : receiver.sides()) {
                        addSide(found, receiver.pos(), side);
                    }
                }
            }
        }
        List<Receiver> receivers = receivers(found);
        Reach reach = new Reach(receivers, feeds(kept, receivers), List.copyOf(networks), cut, until(now, origin));
        kept.byOrigin.put(origin.immutable(), reach);
        return reach;
    }

    private static List<Receiver> receivers(Map<BlockPos, List<Direction>> found) {
        List<Receiver> receivers = new ArrayList<>(found.size());
        found.forEach((pos, sides) -> receivers.add(new Receiver(pos, List.copyOf(sides))));
        return List.copyOf(receivers);
    }

    private static List<Feed> feeds(Kept kept, List<Receiver> receivers) {
        List<Feed> feeds = new ArrayList<>(receivers.size());
        for (Receiver receiver : receivers) {
            feeds.add(kept.feeds.computeIfAbsent(receiver, r -> new Feed()));
        }
        return List.copyOf(feeds);
    }

    /** The network of the cable at {@code cable}: as kept, or walked now from there. */
    /** The network the cable at {@code cable} is part of, as kept now: one object for every cable of it, while it lasts. */
    public static Object networkOf(ServerLevel level, BlockPos cable) {
        Kept kept = KEPT.computeIfAbsent(level.dimension(), k -> new Kept());
        return networkAt(level, kept, cable, level.getGameTime());
    }

    private static Network networkAt(ServerLevel level, Kept kept, BlockPos cable, long now) {
        Network network = kept.byCable.get(cable);
        return network != null && network.fresh(now) ? network : walk(level, kept, cable.immutable(), now);
    }

    /** Clears away, now and then, what has run out its time and was not walked again. */
    private static void sweep(Kept kept, long now) {
        if (now - kept.sweptAt >= 0 && now - kept.sweptAt < SWEEP) {
            return;
        }
        kept.sweptAt = now;
        kept.byCable.values().removeIf(network -> !network.fresh(now));
        kept.byOrigin.values().removeIf(reach -> !reach.fresh(now));
        // a feed nothing has asked for a while: its listener goes with it (NeoForge holds listeners weakly)
        kept.feeds.values().removeIf(feed -> now - feed.usedAt >= SWEEP || now < feed.usedAt);
    }

    /** Forgets every kept walk: the next world opened in this game must not see this one's. */
    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        KEPT.clear();
        toldOfCut = false;
    }

    /** Walks the cables from {@code start}, up to the reach, and keeps the network for every cable walked. */
    private static Network walk(ServerLevel level, Kept kept, BlockPos start, long now) {
        Map<BlockPos, List<Direction>> found = new LinkedHashMap<>();
        Set<BlockPos> generators = new java.util.LinkedHashSet<>();
        Set<BlockPos> seen = new HashSet<>();
        List<BlockPos> walked = new ArrayList<>();
        ArrayDeque<BlockPos> cables = new ArrayDeque<>();
        seen.add(start);
        cables.add(start);
        int reach = NookworksConfig.ENERGY_CABLE_REACH.getAsInt();
        while (!cables.isEmpty() && walked.size() < reach) {
            BlockPos cable = cables.poll();
            walked.add(cable);
            visit(level, cable, seen, cables, found, generators);
        }
        boolean cut = !cables.isEmpty();
        if (cut && !toldOfCut) {
            toldOfCut = true;
            LOGGER.info("The Energy Cable network at {} runs on past {} cables, the most one is followed through (the energyCableReach"
                    + " setting): machines further along get no power from it. Said once a run.", start.toShortString(), reach);
        }
        List<Receiver> receivers = receivers(found);
        Network network = new Network(receivers, feeds(kept, receivers), List.copyOf(generators), cut, until(now, start));
        for (BlockPos cable : walked) {
            kept.byCable.put(cable, network);
        }
        return network;
    }

    /**
     * A side of a cable not joined, not turned off, facing a block entity that is no cable: if that block has an energy
     * handler now - another mod's that put it up with no block changed (a pipe set to extract by its wrench, a conduit
     * added to a bundle already there) - the cable is set to look at its sides again on its next tick
     * ({@link EnergyCableBlock}'s tick), and the network is walked again then. A cable joins what stands beside it when
     * it is set down and when a neighbour's block changes, and such a side stayed unjoined for good (found by the
     * 1.21.1 port with Pipez and EnderIO, 2026-11-17).
     */
    private static void lateJoin(ServerLevel level, BlockPos cable, BlockState state, Direction dir) {
        if (PipeSides.isOff(state, dir)) {
            return;
        }
        BlockPos next = cable.relative(dir);
        LevelChunk nextChunk = loadedChunk(level, next);
        if (nextChunk == null || nextChunk.getBlockEntity(next) == null || nextChunk.getBlockState(next).getBlock() instanceof EnergyCableBlock) {
            return;
        }
        if (level.getCapability(Capabilities.Energy.BLOCK, next, dir.getOpposite()) != null && !level.getBlockTicks().hasScheduledTick(cable, state.getBlock())) {
            level.scheduleTick(cable, state.getBlock(), 1);
        }
    }

    /**
     * Looks round the cable at {@code cable}: through each side it is joined on, a cable to walk on to (unless its
     * side this way is off) or something that takes power. A cable is walked only once, but a machine is recorded with
     * each side a cable touches. Nothing in an unloaded chunk is looked at.
     */
    private static void visit(ServerLevel level, BlockPos cable, Set<BlockPos> seen, ArrayDeque<BlockPos> cables,
            Map<BlockPos, List<Direction>> found, Set<BlockPos> generators) {
        LevelChunk chunk = loadedChunk(level, cable);
        BlockState state = chunk == null ? null : chunk.getBlockState(cable);
        if (state == null || !(state.getBlock() instanceof EnergyCableBlock)) {
            return;
        }
        for (Direction dir : Direction.values()) {
            if (!PipeSides.joined(state, dir)) {
                lateJoin(level, cable, state, dir);
                continue; // a cable carries on only through the sides it is joined on
            }
            BlockPos next = cable.relative(dir);
            LevelChunk nextChunk = loadedChunk(level, next);
            if (nextChunk == null) {
                continue;
            }
            BlockState nextState = nextChunk.getBlockState(next);
            if (nextState.getBlock() instanceof EnergyCableBlock) {
                if (!PipeSides.isOff(nextState, dir.getOpposite()) && seen.add(next)) {
                    cables.add(next);
                }
            } else if (receives(level, nextChunk, next, nextState, dir.getOpposite())) {
                addSide(found, next, dir.getOpposite());
            } else if (nextState.hasBlockEntity() && isGenerator(nextChunk.getBlockEntity(next))) {
                generators.add(next.immutable());
            }
        }
    }

    /**
     * Whether the block {@code state} at {@code pos}, in its loaded {@code chunk}, has an energy handler on {@code side}
     * that power can be sent to. A Generator (or Diesel Generator, or Creative Generator) takes none in: walked as a
     * receiver it would only be asked every tick.
     */
    private static boolean receives(ServerLevel level, LevelChunk chunk, BlockPos pos, BlockState state, Direction side) {
        BlockEntity blockEntity = state.hasBlockEntity() ? chunk.getBlockEntity(pos) : null;
        return !(blockEntity instanceof GeneratorBlockEntity || blockEntity instanceof DieselGeneratorBlockEntity
                || blockEntity instanceof CreativeGeneratorBlockEntity)
                && level.getCapability(Capabilities.Energy.BLOCK, pos, state, blockEntity, side) != null;
    }

    private static void addSide(Map<BlockPos, List<Direction>> found, BlockPos pos, Direction side) {
        List<Direction> sides = found.computeIfAbsent(pos.immutable(), p -> new ArrayList<>());
        if (!sides.contains(side)) {
            sides.add(side);
        }
    }

    /**
     * Pushes up to {@code max} FE from {@code source} to every receiver around {@code origin}: an even share first (so
     * one hungry machine cannot starve the rest), then what is left to whoever still takes it. Each tick the turn
     * starts further along, and from a different place for each origin, so that when there is less than a share for
     * every machine, every machine still gets its turn - not the first ones found, every tick. None goes to a receiver
     * claims keep it from ({@link DrawRights#mayMove}, the block at {@code origin} giving it). Returns FE sent.
     */
    public static int pushEnergy(ServerLevel level, BlockPos origin, EnergyHandler source, int max) {
        if (Math.min(max, source.getAmountAsLong()) <= 0) {
            return 0; // an empty store walks no cables
        }
        Reach reach = reach(level, origin);
        if (reach.receivers.isEmpty()) {
            return 0;
        }
        Network only = reach.only();
        if (only != null && only.fullAt == level.getGameTime()) {
            return 0; // looked through already this tick, and nobody hungry
        }
        LevelChunk here = loadedChunk(level, origin);
        BlockEntity giver = here == null ? null : here.getBlockEntity(origin);
        Takers takers = new Takers(level, reach, origin, giver);
        int sent = share(source, takers, (int) Math.min(max, source.getAmountAsLong()));
        if (only != null && takers.nobody()) {
            only.fullAt = level.getGameTime(); // (one hungry later in this tick is served in the next)
        }
        return sent;
    }

    /**
     * The receivers of one push that take power now, in the order they are offered it: those with room, from a place
     * further along each tick (and a different one for each origin), then those that keep none (another mod's cable
     * passing power straight on: asked too, after the rest, as handlerOf keeps it on purpose - it never counted as hungry
     * and got nothing, r21, 2026-11-06). One store reached through two blocks (a Recycler cabled at its body and its
     * intake) is come to once.
     * <p>
     * Each is looked up and weighed only when it is come to. The whole network was, for every generator every tick, though
     * a budget is placed with the first few hungry machines: 64 Generators on a network of 64 Electric Furnaces looked up
     * and weighed 4,096 receivers a tick to send to some 256 (the performance pass, 2026-12-10). The first ones a push
     * shares among are weighed before anything is sent, as all of them were; one further on is weighed once those before
     * it have been sent to, which only tells apart a store that the sending filled - and a transfer to that found it
     * full, and moved nothing, all the same.
     */
    private static final class Takers {
        private final ServerLevel level;
        private final Reach reach;
        private final BlockPos origin;
        private final @Nullable BlockEntity giver;
        private final int start;
        /** How many receivers have been come to. */
        private int passed;
        /** Every target come to, hungry or not. */
        private final it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet<EnergyHandler> seen = new it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet<>();
        private final List<EnergyHandler> found = new ArrayList<>();
        private @Nullable List<EnergyHandler> through;
        private int throughGiven;
        /** Whether one was passed over that another giver may still reach: a claim's, or one with no handler just now. */
        private boolean kept;

        Takers(ServerLevel level, Reach reach, BlockPos origin, @Nullable BlockEntity giver) {
            this.level = level;
            this.reach = reach;
            this.origin = origin;
            this.giver = giver;
            this.start = Math.floorMod(level.getGameTime() + origin.hashCode(), reach.receivers.size());
        }

        /** Whether every receiver has been come to, and each was full: so it is for whoever asks next, too. */
        boolean nobody() {
            return this.passed >= this.reach.receivers.size() && this.found.isEmpty() && this.through == null && !this.kept;
        }

        /** The taker at {@code index} in the order, or null when there are not so many. */
        @Nullable EnergyHandler get(int index) {
            while (this.found.size() <= index) {
                EnergyHandler next = this.next();
                if (next == null) {
                    return null;
                }
                this.found.add(next);
            }
            return this.found.get(index);
        }

        private @Nullable EnergyHandler next() {
            List<Receiver> receivers = this.reach.receivers;
            while (this.passed < receivers.size()) {
                int at = (this.start + this.passed++) % receivers.size();
                EnergyHandler target = given(this.level, this.reach.feeds.get(at), receivers.get(at), this.origin, this.giver);
                if (target == null) {
                    this.kept = true;
                    continue;
                }
                if (!this.seen.add(target)) {
                    continue;
                }
                if (target.getAmountAsLong() < target.getCapacityAsLong()) {
                    return target;
                }
                if (target.getCapacityAsLong() == 0) {
                    if (this.through == null) {
                        this.through = new ArrayList<>(1);
                    }
                    this.through.add(target);
                }
            }
            return this.through != null && this.throughGiven < this.through.size() ? this.through.get(this.throughGiven++) : null;
        }
    }

    /** The least a machine is sent at once: a budget too small to give each that much goes round fewer a tick, in turn. */
    static final int MIN_SHARE = 50;

    /**
     * Sends {@code budget} FE from {@code source} among {@code takers}, in their order: an even share, then the rest.
     * Only to as many as get {@link #MIN_SHARE} or more - the order turns each tick, so each has its turn - and never to
     * one that is full. Spread in crumbs over every machine, it cost a transaction for each, every tick: 40 Generators on
     * 40 Electric Furnaces opened 1,600 a tick, half the base's tick time (r7 load measurement).
     */
    private static int share(EnergyHandler source, Takers takers, int budget) {
        if (budget <= 0) {
            return 0;
        }
        int most = Math.max(1, budget / MIN_SHARE);
        int reach = 0;
        while (reach < most && takers.get(reach) != null) {
            reach++;
        }
        if (reach == 0) {
            return 0;
        }
        int sent = 0;
        int share = budget / reach;
        for (int i = 0; i < reach && sent < budget; i++) {
            sent += transfer(source, takers.get(i), Math.min(share, budget - sent));
        }
        for (int i = 0; sent < budget; i++) {
            EnergyHandler target = takers.get(i);
            if (target == null) {
                break;
            }
            sent += transfer(source, target, budget - sent);
        }
        return sent;
    }

    /**
     * Moves up to {@code amount} FE atomically: only what the target accepts leaves the source, and no more than the
     * source gives. When it gives less than the target would take, the smaller amount is moved: another mod's source
     * may give less than it was asked, and asking the two sides to agree on the larger moved nothing at all to a lone
     * Laser (r7 review).
     */
    public static int transfer(EnergyHandler from, EnergyHandler to, int amount) {
        try (Transaction tx = Transaction.openRoot()) {
            int accepted = to.insert(amount, tx);
            if (accepted <= 0) {
                return 0;
            }
            int taken = from.extract(accepted, tx);
            if (taken == accepted) {
                tx.commit();
                return Math.max(0, taken - tx.energyShort()); // PORT: another mod's machine may take less than its faces said
            }
            amount = taken; // closing without commit rolls both sides back; then once more, at what the source gives
        }
        if (amount <= 0) {
            return 0;
        }
        try (Transaction tx = Transaction.openRoot()) {
            if (to.insert(amount, tx) != amount || from.extract(amount, tx) != amount) {
                return 0;
            }
            tx.commit();
            return Math.max(0, amount - tx.energyShort());
        }
    }

    private MachineIO() {}
}

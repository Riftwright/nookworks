package dev.nookworks.machine;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.jspecify.annotations.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.nookworks.port.storage.ValueInput;
import dev.nookworks.port.storage.ValueOutput;
import dev.nookworks.port.transfer.Capabilities;
import dev.nookworks.port.transfer.ItemResource;
import dev.nookworks.port.transfer.Transaction;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Another mod's block set against a machine of ours to take out what it makes: Create's funnel
 * (dev.nookworks.compat.create.CreateOutlets), set here only when Create is installed, and any other mod's pipe, by its
 * asking ({@link Asks}). PORT: the 26.3 line has its own since 2df6c585, by the same names, its pipes asking otherwise.
 * <p>
 * A machine with no container under it lets what it makes go the tick it is made ({@link MachineIO#dropOut}), as meant.
 * A funnel looks in on its own turn and found it gone: everything fell under the machine beside the outlet its player had
 * set (the owner, 2026-12-20: 「クリエイトのファンネルで出口を作ってあげても、無視して下にアイテム落とすね。」). What such an
 * outlet is there to take waits in the machine for it, and is let go of only where it would have been dropped: a container
 * under the machine, or a cart, is still filled first.
 */
public final class ForeignOutlets {
    private ForeignOutlets() {}

    /** What another mod's outlets answer. */
    public interface Hook {
        /**
         * Whether the block at {@code at}, on the {@code side} of a machine, is set to take {@code stack} out of it: now, or
         * once what holds it up is over (stopped by redstone, its belt still, a thing lying in front of it).
         */
        boolean takes(ServerLevel level, BlockPos at, Direction side, ItemStack stack);

        /** Whether {@link #takes} says all there is to say of this block, so that its asking ({@link Asks}) counts for nothing. */
        boolean answersFor(BlockState state);
    }

    private static volatile @Nullable Hook hook;

    public static void set(Hook outlets) {
        hook = outlets;
    }

    /**
     * A machine built of other blocks that hands out at any of them (an add-on's furnace of bricks): an outlet set on one of
     * those is an outlet of the machine, whose block entity stands elsewhere.
     */
    public interface Built {
        /** Where the machine is that the block at {@code pos} is part of, or null: of none of these. */
        @Nullable BlockPos body(Level level, BlockPos pos, BlockState state);

        /** The other blocks of the machine at {@code body}; none if there is no such machine. */
        Collection<BlockPos> blocks(ServerLevel level, BlockPos body);
    }

    private static final List<Built> BUILT = new CopyOnWriteArrayList<>();

    /** Registered once, as the add-on is made ready. */
    public static void add(Built machines) {
        BUILT.add(machines);
    }

    /**
     * Whether an outlet stands against the block at {@code pos}, or asks of it, that will take {@code stack} out of it - one it can have
     * {@code stack} from: what the machine gives to no pipe (a crafter's strays, an ingredient) is let go as ever.
     */
    public static boolean takes(ServerLevel level, BlockPos pos, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        Hook outlets = hook;
        if (outlets != null) {
            if (hooked(outlets, level, pos, stack)) {
                return true;
            }
            for (Built machines : BUILT) {
                for (BlockPos block : machines.blocks(level, pos)) {
                    if (hooked(outlets, level, block, stack)) {
                        return true;
                    }
                }
            }
        }
        return askedFor(level, pos, stack);
    }

    private static boolean hooked(Hook outlets, ServerLevel level, BlockPos pos, ItemStack stack) {
        for (Direction side : Direction.values()) {
            BlockPos at = pos.relative(side);
            if (level.isLoaded(at) && outlets.takes(level, at, side, stack) && gives(level, pos, side, stack)) {
                return true;
            }
        }
        return false;
    }

    // ---- other mods' pipes, by their asking

    /** A pipe that asked to draw within this many ticks is there still. The slowest asks every 40 (Mekanism's, nothing to be had). */
    private static final int ASKING = 100;
    /** One that only looked, within this many. The slowest looks every 40 (Applied Energistics 2's import bus, idle). */
    private static final int LOOKING = 60;
    /** What was made waits so long for one that only looks to draw it, and after that for none such for {@link #REST}. */
    private static final int TRIAL = 60;
    private static final int REST = 200;
    private static final int REST_SIDELESS = 12000;
    /** The seventh, after the six sides: one who asks from none. */
    private static final int SIDELESS = 6;
    private static final long NEVER = Long.MIN_VALUE / 2;
    /** Kinds remembered of one machine before those not asked about for so many ticks are let go. */
    private static final int KINDS = 64;
    private static final int FORGET = 1200;
    private static final Map<ServerLevel, Long2ObjectMap<Asks>> ASKED = new WeakHashMap<>();

    /**
     * What other mods asked one machine's item handler for, and when, side by side: a pipe of theirs set to draw is known
     * by its drawing (all come through {@code port.transfer.LegacyOut}), not mod by mod. Most ask to draw, slot by slot,
     * whether there is anything or not (Mekanism, Pipez, EnderIO): what the machine makes waits for them, as behind a
     * funnel, for as long as they ask. Some look first and draw only what they see (Industrial Foregoing, Applied
     * Energistics 2, Refined Storage): as their looking may be anyone's, a thing made waits for it a while; drawn, they
     * are known. Each kind of thing has its own while: a pipe may want the one and not the other. Let fall, a kind waits for
     * no looking for {@link #REST}; looked at from no side (Jade, a machine in a player's view) for {@link #REST_SIDELESS},
     * and the like of it, every enchanted book a kind of its own, only till it was looked at: a pipe takes as it looks. A side that is put into is not one that looks: every pipe looks where it puts.
     * <p>
     * What was drawn out of a side is remembered by its {@link Kind}, and saved with the machine ({@link ForeignOutlets#save}):
     * it waits there for as long as that side still looks at it (the import bus of a full network does no more than that), and
     * {@link #ASKING} from the start of each wait, for a pipe that has yet to come round. But a side that has gone on drawing
     * other things for {@link #REST} meanwhile has room, and passes this over now, its filter set or changed since; and one
     * that fills the machine now draws no more, though it looks in as it does (26.3's rules of 2026-12-22: both stayed for
     * good, and stopped the machine). And a thing that a side looked at and left, with nothing else there to draw, has had its
     * turn: while others are drawn there it is not taken to wait for one. So long as that, too, waits what was waiting as the machine stood still, its
     * player gone beyond the simulation distance, and what it held when it was read from a save
     * ({@link ForeignOutlets#loaded}), for whoever looks at it: the machine may run before the pipe does, and dropped a
     * backed-up line's work.
     */
    public static final class Asks {
        private final Map<ItemResource, Kind> kinds = new HashMap<>();
        /** Items let fall though looked at from no side: until then the like of them waits only to be looked at. */
        private final Map<Item, Long> passedOver = new HashMap<>();
        /** What each side had drawn when the machine was saved, by item: its kinds begin with it. */
        private final Map<Item, boolean[]> drawnBefore = new HashMap<>();
        private @Nullable WeakReference<BlockEntity> machine;
        private final long[] drew = new long[7];
        private final long[] looked = new long[7];
        private final long[] put = new long[7];

        private Asks() {
            Arrays.fill(this.drew, NEVER);
            Arrays.fill(this.looked, NEVER);
            Arrays.fill(this.put, NEVER);
        }

        /** What is remembered of the things made is the machine's that stands here now, not of one that stood here before. */
        private void of(@Nullable BlockEntity entity) {
            if (this.machine == null || this.machine.get() != entity) {
                if (this.machine != null) {
                    this.kinds.clear();
                    this.passedOver.clear();
                    this.drawnBefore.clear();
                }
                this.machine = new WeakReference<>(entity);
            }
        }

        private Kind kind(ItemResource thing, long now) {
            Kind kind = this.kinds.get(thing);
            if (kind == null) {
                if (this.kinds.size() >= KINDS) { // enchanted books, each its own
                    this.kinds.values().removeIf(old -> !old.loaded && now - Math.max(old.drawn, old.tried) > FORGET);
                }
                kind = new Kind();
                boolean[] before = this.drawnBefore.get(thing.getItem());
                if (before != null) {
                    System.arraycopy(before, 0, kind.took, 0, before.length);
                    kind.drawn = now;
                }
                this.kinds.put(thing, kind);
            }
            return kind;
        }

        /** The items drawn at side {@code i} and not let fall since. */
        private List<ResourceLocation> drawnAt(int i) {
            Set<Item> items = new HashSet<>();
            this.drawnBefore.forEach((item, sides) -> {
                if (sides[i]) {
                    items.add(item);
                }
            });
            this.kinds.forEach((thing, kind) -> {
                if (kind.took[i]) {
                    items.add(thing.getItem());
                }
            });
            return items.stream().map(BuiltInRegistries.ITEM::getKey).sorted().toList();
        }

        /**
         * Whether side {@code i} is a pipe's that draws {@code kind} (null: made just now), or may yet: it asked lately, and has
         * not looked at this and left it since; or it asked for this; or it looks still at what it drew before.
         */
        private boolean draws(int i, @Nullable Kind kind, long now) {
            if (now - this.drew[i] <= ASKING && (kind == null || kind.seen[i] <= this.drew[i])) {
                return true;
            }
            return kind != null && kind.took[i] && (now - kind.drawn <= ASKING || now - kind.seen[i] <= LOOKING && this.drew[i] - kind.since <= REST
                    && (now - this.put[i] > LOOKING || this.drew[i] >= this.put[i] - ASKING));
        }

        /** Whether side {@code i} looks in, and not to fill the machine. */
        private boolean looks(int i, long now) {
            return now - this.looked[i] <= LOOKING && now - this.put[i] > LOOKING;
        }

        /** Whether {@code kind} is to wait on for one that only looks: at a side, or from none. */
        private boolean waitsForALook(Kind kind, Item item, boolean looks, boolean looksSideless, long now) {
            if (now - kind.since > TRIAL) {
                return false;
            }
            boolean lookedAtAndLeft = kind.seen[SIDELESS] >= kind.since && now < this.passedOver.getOrDefault(item, NEVER);
            return looks && now >= kind.rest || looksSideless && now >= kind.restSideless && !lookedAtAndLeft;
        }

        /**
         * {@code thing} is let fall: what was drawn of it is forgotten, and it waits for no looking for a while. When each side
         * last saw it is kept: asked again in the same tick, a machine is to hear the same.
         */
        private void falls(ItemResource thing, @Nullable Kind kind, boolean looks, boolean looksSideless, long now) {
            this.drawnBefore.remove(thing.getItem());
            if (kind == null) {
                return;
            }
            Kind fell = new Kind();
            System.arraycopy(kind.seen, 0, fell.seen, 0, fell.seen.length);
            fell.rest = looks && now >= kind.rest ? now + REST : kind.rest;
            fell.restSideless = looksSideless && now >= kind.restSideless ? now + REST_SIDELESS : kind.restSideless;
            this.kinds.put(thing, fell);
            if (looksSideless) {
                this.passedOver.values().removeIf(until -> until <= now);
                this.passedOver.put(thing.getItem(), now + REST_SIDELESS);
            }
        }
    }

    /** One kind of thing that waits in a machine, was drawn out of it, or was held by it when it was read in. */
    private static final class Kind {
        /** The sides it was drawn from, and when each last saw it. */
        private final boolean[] took = new boolean[7];
        private final long[] seen = new long[7];
        private long drawn = NEVER;
        /** Held when the machine was read in: the pipe it waited for may come round after the machine runs. */
        private boolean loaded;
        /** When the wait in hand began, and when the machine last asked whether to wait: while it stands still it does not. */
        private long since = NEVER;
        private long tried = NEVER;
        /** The wait in hand goes on from one before: the machine stood still meanwhile, or the thing was taken. */
        private boolean goesOn;
        /** Until then it waits for nobody who only looks: at a side, and from none. */
        private long rest = NEVER;
        private long restSideless = NEVER;

        private Kind() {
            Arrays.fill(this.seen, NEVER);
        }

        /** The machine asks now whether to wait; whether a pipe known of may yet come round, {@link #ASKING} from its first asking. */
        private boolean expected(long now) {
            if (now - this.tried > 2L * OutputRetry.BEAT) {
                this.since = now; // the first of a new wait, or of one gone on with
                this.goesOn = this.tried != NEVER;
            }
            this.tried = now;
            return (this.goesOn || this.loaded || this.drawn != NEVER) && now - this.since <= ASKING;
        }
    }

    /** One side of a machine as another mod's handler reports to it. */
    public record Watch(ServerLevel level, BlockPos pos, Asks asks, int side) {
        public void drew() {
            told(this.asks.drew);
        }

        /** Some of {@code thing} came out, or would have. */
        public void took(ItemResource thing) {
            long now = this.level.getGameTime();
            if (this.asks.drew[this.side] == now) { // not a Hook's block
                Kind kind = this.asks.kind(thing, now);
                kind.took[this.side] = true;
                kind.seen[this.side] = now;
                kind.drawn = now;
                kind.rest = NEVER;
                kind.restSideless = NEVER;
            }
        }

        /** {@code thing} was seen in a slot, or (empty) an empty slot was. */
        public void looked(ItemResource thing) {
            if (told(this.asks.looked) && !thing.isEmpty() && !this.asks.kinds.isEmpty()) {
                Kind kind = this.asks.kinds.get(thing);
                if (kind != null) {
                    kind.seen[this.side] = this.level.getGameTime();
                }
            }
        }

        public void put() {
            told(this.asks.put);
        }

        /** Writes the time down, once a tick; not for a block a {@link Hook} answers for: gone, it would be taken for a pipe. */
        private boolean told(long[] when) {
            long now = this.level.getGameTime();
            if (when[this.side] == now) {
                return true;
            }
            Hook outlets = hook;
            if (outlets != null && this.side != SIDELESS) {
                BlockPos at = this.pos.relative(Direction.from3DDataValue(this.side));
                if (this.level.isLoaded(at) && outlets.answersFor(this.level.getBlockState(at))) {
                    return false;
                }
            }
            when[this.side] = now;
            return true;
        }
    }

    /** For the handler another mod is given of the block at {@code pos}: none on a client, or for what is no machine. */
    public static @Nullable Watch watch(@Nullable Level level, BlockPos pos, BlockState state, @Nullable BlockEntity entity, @Nullable Direction side) {
        if (!(level instanceof ServerLevel server)) {
            return null;
        }
        BlockPos body = state.getBlock() instanceof MachineIO.Part part ? part.body(state, pos) : MachineAlerts.isMachine(entity) ? pos : null;
        for (int i = 0; body == null && i < BUILT.size(); i++) {
            body = BUILT.get(i).body(level, pos, state);
        }
        return body == null ? null : new Watch(server, pos.immutable(), asks(server, body), side == null ? SIDELESS : side.get3DDataValue());
    }

    private static Asks asks(ServerLevel level, BlockPos pos) {
        synchronized (ASKED) {
            return ASKED.computeIfAbsent(level, l -> new Long2ObjectOpenHashMap<>()).computeIfAbsent(pos.asLong(), p -> new Asks());
        }
    }

    /** The items a side has drawn and waits for still, as they are saved (26.3's key and form). */
    private record Drawn(int side, List<ResourceLocation> items) {
        private static final Codec<List<Drawn>> CODEC = RecordCodecBuilder.<Drawn>create(drawn -> drawn.group(
                Codec.intRange(0, SIDELESS).fieldOf("side").forGetter(Drawn::side), ResourceLocation.CODEC.listOf().fieldOf("items").forGetter(Drawn::items))
                .apply(drawn, Drawn::new)).listOf();
    }

    /** Read with a machine that is in no level yet, until {@link #loaded}. */
    private static final Map<BlockEntity, List<Drawn>> READ = new WeakHashMap<>();

    /**
     * Saves with {@code machine} what each side has drawn: whoever looked in as the world opened was taken to have drawn all
     * that waited, and what a pipe's filter passes over stayed from then on.
     */
    public static void save(BlockEntity machine, ValueOutput output) {
        Asks asks = machine.getLevel() instanceof ServerLevel level ? known(level, machine.getBlockPos()) : null;
        if (asks == null || asks.machine != null && asks.machine.get() != machine) {
            return; // nothing asked yet, or of one that stood here before
        }
        List<Drawn> drawn = new ArrayList<>();
        for (int side = 0; side <= SIDELESS; side++) {
            List<ResourceLocation> items = asks.drawnAt(side);
            if (!items.isEmpty()) {
                drawn.add(new Drawn(side, items));
            }
        }
        if (!drawn.isEmpty()) {
            output.store("drawn", Drawn.CODEC, drawn);
        }
    }

    /** Reads what {@link #save} wrote. */
    public static void load(BlockEntity machine, ValueInput input) {
        List<Drawn> drawn = input.read("drawn", Drawn.CODEC).orElse(List.of());
        if (!drawn.isEmpty()) {
            synchronized (READ) {
                READ.put(machine, drawn);
            }
        }
    }

    /**
     * {@code machine}, read from a save (its chunk loaded, or set down with what it held), is in the level: what it made
     * and still holds waits for a pipe that has yet to come round, from the first time the machine would let it go - its
     * chunk may be loaded long before it runs. From its onLoad.
     */
    public static void loaded(BlockEntity machine) {
        List<Drawn> read;
        synchronized (READ) {
            read = READ.remove(machine);
        }
        if (read != null && machine.getLevel() instanceof ServerLevel level) {
            Asks asks = asks(level, machine.getBlockPos());
            asks.of(machine);
            for (Drawn drawn : read) {
                for (ResourceLocation id : drawn.items) {
                    BuiltInRegistries.ITEM.getOptional(id).ifPresent(item ->
                            asks.drawnBefore.computeIfAbsent(item, i -> new boolean[SIDELESS + 1])[drawn.side] = true);
                }
            }
        }
        if (machine instanceof Container box && machine.getLevel() instanceof ServerLevel level) {
            for (int slot = 0; slot < box.getContainerSize(); slot++) {
                ItemStack stack = box.getItem(slot);
                if (!stack.isEmpty()) {
                    Asks asks = asks(level, machine.getBlockPos());
                    asks.of(machine);
                    asks.kind(ItemResource.of(stack), level.getGameTime()).loaded = true;
                }
            }
        }
    }

    private static @Nullable Asks known(ServerLevel level, BlockPos pos) {
        synchronized (ASKED) {
            Long2ObjectMap<Asks> here = ASKED.get(level);
            return here == null ? null : here.get(pos.asLong());
        }
    }

    private static boolean askedFor(ServerLevel level, BlockPos pos, ItemStack stack) {
        Asks asks = known(level, pos);
        if (asks == null) {
            return false;
        }
        long now = level.getGameTime();
        asks.of(level.getBlockEntity(pos));
        ItemResource thing = ItemResource.of(stack);
        Kind kind = asks.drawnBefore.containsKey(stack.getItem()) ? asks.kind(thing, now) : asks.kinds.get(thing);
        boolean expected = kind != null && kind.expected(now);
        boolean waits = false;
        boolean looks = false;
        boolean looksSideless = false;
        for (int i = 0; i < 7; i++) {
            boolean draws = expected || asks.draws(i, kind, now);
            if (!draws && !asks.looks(i, now)) {
                continue;
            }
            Direction side = i == SIDELESS ? null : Direction.from3DDataValue(i);
            if (!gives(level, pos, side, stack)) {
                continue;
            }
            if (draws) {
                waits = true;
                break;
            }
            looks |= i != SIDELESS;
            looksSideless |= i == SIDELESS;
        }
        if (kind == null && (waits || looks || looksSideless)) {
            kind = asks.kind(thing, now);
            kind.expected(now); // one yet to have its turn at the pipe is remembered too
        }
        if (waits || kind != null && asks.waitsForALook(kind, stack.getItem(), looks, looksSideless, now)) {
            return true;
        }
        asks.falls(thing, kind, looks, looksSideless, now);
        return false;
    }

    /** Whether the block at {@code pos} gives {@code stack} on its {@code side}: asked, and taken back. */
    private static boolean gives(ServerLevel level, BlockPos pos, @Nullable Direction side, ItemStack stack) {
        var handler = level.getCapability(Capabilities.Item.BLOCK, pos, side);
        if (handler == null) {
            return false;
        }
        Transaction current = Transaction.current();
        try (Transaction asked = current != null ? Transaction.open(current) : Transaction.openRoot()) {
            return handler.extract(ItemResource.of(stack), 1, asked) > 0;
        }
    }
}

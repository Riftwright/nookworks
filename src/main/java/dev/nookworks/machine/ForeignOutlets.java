package dev.nookworks.machine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import org.jspecify.annotations.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.item.ItemResource;

/**
 * Another mod's pipe, funnel or arm set on a machine of ours to take out what it makes.
 * <p>
 * A machine with no container under it lets what it makes go the tick it is made ({@link MachineIO#dropOut}), as meant.
 * A pipe looks in on its own turn and found it gone: everything fell under the machine beside the outlet its player had
 * set (found on the 1.21.1 edition; the user, 2026-12-20: mended here alike). What such an outlet takes waits in the
 * machine for it now, held back only where it would have been dropped: a container under the machine, or a cart, is still
 * filled first, and with no outlet it falls as ever.
 * <p>
 * An outlet is known by its asking, not mod by mod: every one of them draws through the one handler a machine gives out
 * ({@link Watch}; ours is ModCapabilities.AnyFace, an add-on's own tells it alike). They all look first and ask only for
 * what they see there and want (NeoForge's own {@code ResourceHandlerUtil#move} does, and so does an old
 * {@code IItemHandler} over it), so each thing made is judged by itself:
 * <ul>
 * <li>asked for within {@link #ASKING}: it waits, for as long as it is asked for. With no room at the pipe's other end
 * too: most find out whether a thing comes out before they look for room for it;
 * <li>drawn before by a side that still sees it there: it waits. That is a pipe that looks for room first, and has none. One
 * that has gone on drawing other things for {@link #REST} has room, and passes this over now - its filter was set, or
 * changed, since - and it falls: it stayed for good, and stopped the machine (found by reading, 2026-12-22);
 * <li>not yet asked for, while something looks in: it waits {@link #TRIAL} to be taken. Not taken, whoever looks is no
 * outlet for it, and it falls; nothing waits for mere looking again for {@link #REST} - or {@link #REST_SIDELESS}, looked
 * at from no side, as Jade does for a player who only has the machine in view;
 * <li>the like of one so left by a look from no side (enchanted books, each its own): it waits only to be looked at. A
 * pipe takes as it looks; Jade had every book wait out its trial;
 * <li>not asked for, while a pipe draws other things: it waits its turn, until the pipe looks at it with nothing else to
 * take and leaves it - a filter that passes it over - and then falls, or the machine would fill up with it and stop.
 * An outlet that has drawn and then no longer looks at all, but stands where it stood ({@link Stands}), is at its turn
 * still: Create's funnel does not look in while what it put out last lies before it, and all else fell after five seconds
 * (found by Nook Technology's session, 2026-12-22). Taken away, or another block in its place, it is an outlet no more.
 * </ul>
 * A thing once drawn out of this machine waits {@link #ASKING} for the pipe to come round again, and so does one that was
 * waiting when the machine stood still, its player gone beyond the simulation distance. One read in with the machine from a
 * save waits as long from when the machine first runs, which may be long after its chunk is loaded: the machine may run
 * before the pipe does, and dropped a backed-up line's work at every loading. Of all this the outlets that stand there and
 * what each side has drawn are saved ({@link #save}).
 * <p>
 * A side that is put into is not one that looks: whoever fills a machine looks in as well.
 */
public final class ForeignOutlets {
    private ForeignOutlets() {}

    /** A thing asked for within this many ticks is wanted still. The slowest pipes known ask every 40. */
    private static final int ASKING = 100;
    /** One who looked within this many is there still. */
    private static final int LOOKING = 60;
    /** What was made waits so long for one who only looks to take it, and after that for none such for {@link #REST}. */
    private static final int TRIAL = 60;
    private static final int REST = 200;
    private static final int REST_SIDELESS = 12000;
    /** Kinds remembered of one machine before the old are let go. */
    private static final int KINDS = 64;
    private static final int FORGET = 1200;
    private static final long NEVER = Long.MIN_VALUE / 2;
    /** The six sides, and a seventh for one who asks from none. */
    private static final int SIDES = 7;
    private static final int SIDELESS = 6;

    private static final Map<BlockEntity, Asks> ASKED = new WeakHashMap<>();

    /** One kind of thing a machine makes: who asked for it, and how long it has waited. */
    private static final class Kind {
        /** When it was last asked for and to be had. */
        private long asked = NEVER;
        /** When each side last looked at it. */
        private final long[] seen = never();
        /** The sides it has been drawn from. */
        private final boolean[] took = new boolean[SIDES];
        /** Read in with the machine, waiting here - for whom, is not saved - and the machine has not run yet; when it first did. */
        private boolean readIn;
        private long loaded = NEVER;
        /** When the wait in hand began, and when the machine last asked whether to wait (never: it fell the last time). */
        private long since = NEVER;
        private long tried = NEVER;
        /** The wait in hand goes on from one before: the machine stood still meanwhile, or the thing was taken. */
        private boolean goesOn;
        /** Until then it waits for nobody who only looks: at a side, and from none. */
        private long rest = NEVER;
        private long restSideless = NEVER;

        /** The machine asks whether to wait. */
        private void ask(long now) {
            if (this.readIn) {
                this.readIn = false;
                this.loaded = now;
            }
            if (now - this.tried > 2L * OutputRetry.BEAT) {
                this.since = now; // the first of a new wait
                this.goesOn = this.tried != NEVER;
            }
            this.tried = now;
        }
    }

    /** The block an outlet drew through, beside the machine: {@code was} is what stood {@code at} it. */
    private record Stands(BlockPos at, Block was) {
        /** What stands there and may be an outlet: a block of some working, but no container, which is drawn from or fills. */
        static @Nullable Stands of(ServerLevel level, BlockPos at) {
            BlockEntity there = level.isLoaded(at) ? level.getBlockEntity(at) : null;
            return there == null || there instanceof Container ? null : new Stands(at, there.getBlockState().getBlock());
        }

        /** It does so still; out of what is loaded it is not asked after. */
        boolean still(ServerLevel level) {
            return !level.isLoaded(this.at) || level.getBlockState(this.at).is(this.was);
        }
    }

    /** An outlet as it is saved with its machine: the side it drew at, where it stands as seen from there, and what it is. */
    private record Kept(int side, BlockPos from, Identifier block) {
        private static final Codec<List<Kept>> CODEC = RecordCodecBuilder.<Kept>create(kept -> kept.group(
                Codec.intRange(0, SIDELESS - 1).fieldOf("side").forGetter(Kept::side), BlockPos.CODEC.fieldOf("from").forGetter(Kept::from),
                Identifier.CODEC.fieldOf("block").forGetter(Kept::block)).apply(kept, Kept::new)).listOf();
    }

    /** The items a side has drawn and waits for still, as they are saved. */
    private record Drawn(int side, List<Identifier> items) {
        private static final Codec<List<Drawn>> CODEC = RecordCodecBuilder.<Drawn>create(drawn -> drawn.group(
                Codec.intRange(0, SIDES - 1).fieldOf("side").forGetter(Drawn::side), Identifier.CODEC.listOf().fieldOf("items").forGetter(Drawn::items))
                .apply(drawn, Drawn::new)).listOf();
    }

    /**
     * Saves with {@code machine} the outlets that stand on it, if any: one that does not look in while it is jammed (Create's
     * funnel over a full belt) is not known again by its asking, and what waited for it fell at every loading. And what each
     * side has drawn: whoever looked in as the world opened was taken to have drawn all that waited, and what a pipe's filter
     * passes over stayed from then on.
     */
    public static void save(BlockEntity machine, ValueOutput output) {
        Asks asks;
        synchronized (ASKED) {
            asks = ASKED.get(machine);
        }
        List<Kept> kept = new ArrayList<>();
        for (int side = 0; asks != null && side < SIDELESS; side++) {
            Stands outlet = asks.outlets[side];
            if (outlet != null) {
                kept.add(new Kept(side, outlet.at.subtract(machine.getBlockPos()), BuiltInRegistries.BLOCK.getKey(outlet.was)));
            }
        }
        if (!kept.isEmpty()) {
            output.store("outlets", Kept.CODEC, kept);
        }
        List<Drawn> drawn = new ArrayList<>();
        for (int side = 0; asks != null && side < SIDES; side++) {
            List<Identifier> items = asks.drawnAt(side);
            if (!items.isEmpty()) {
                drawn.add(new Drawn(side, items));
            }
        }
        if (!drawn.isEmpty()) {
            output.store("drawn", Drawn.CODEC, drawn);
        }
    }

    /** Reads what {@link #save} wrote. Whether each stands there still is looked at when the machine first asks. */
    public static void load(BlockEntity machine, ValueInput input) {
        for (Kept kept : input.read("outlets", Kept.CODEC).orElse(List.of())) {
            BuiltInRegistries.BLOCK.getOptional(kept.block).ifPresent(block ->
                    asks(machine).outlets[kept.side] = new Stands(machine.getBlockPos().offset(kept.from).immutable(), block));
        }
        for (Drawn drawn : input.read("drawn", Drawn.CODEC).orElse(List.of())) {
            for (Identifier id : drawn.items) {
                BuiltInRegistries.ITEM.getOptional(id).ifPresent(item ->
                        asks(machine).drawnBefore.computeIfAbsent(item, i -> new boolean[SIDES])[drawn.side] = true);
            }
        }
    }

    /** What was asked of one machine's items, side by side. Holds nothing of the machine: the map would keep it. */
    private static final class Asks {
        private final long[] looked = never();
        private final long[] put = never();
        private final long[] drew = never();
        /** What stood at each side as it last drew there; null where nothing did, and for one who asks from none. */
        private final @Nullable Stands[] outlets = new Stands[SIDES];
        private final Map<ItemResource, Kind> kinds = new HashMap<>();
        /** Items let fall though looked at from no side: until then the like of them waits only to be looked at. */
        private final Map<Item, Long> passedOver = new HashMap<>();
        /** What each side had drawn when the machine was saved, by item: its kinds begin with it. */
        private final Map<Item, boolean[]> drawnBefore = new HashMap<>();

        /** The items drawn at {@code side} and not let fall since. */
        private List<Identifier> drawnAt(int side) {
            java.util.Set<Item> items = new java.util.HashSet<>();
            this.drawnBefore.forEach((item, sides) -> {
                if (sides[side]) {
                    items.add(item);
                }
            });
            this.kinds.forEach((thing, kind) -> {
                if (kind.took[side]) {
                    items.add(thing.getItem());
                }
            });
            return items.stream().map(BuiltInRegistries.ITEM::getKey).sorted().toList();
        }

        private Kind kind(ItemResource thing, long now) {
            Kind kind = this.kinds.get(thing);
            if (kind == null) {
                if (this.kinds.size() >= KINDS) { // enchanted books, each its own
                    this.kinds.values().removeIf(old -> !old.readIn && now - Math.max(old.loaded, Math.max(old.asked, old.tried)) > FORGET);
                }
                kind = new Kind();
                boolean[] before = this.drawnBefore.get(thing.getItem());
                if (before != null) {
                    System.arraycopy(before, 0, kind.took, 0, SIDES);
                }
                this.kinds.put(thing, kind);
            }
            return kind;
        }

        /** Whether {@code stack} is to wait in the machine now; asked again and again while it does. */
        private boolean waits(BlockEntity machine, ItemStack stack, long now) {
            boolean looks = false;
            boolean draws = false;
            for (int side = 0; side < SIDELESS; side++) {
                looks |= this.looks(side, now);
            }
            for (int side = 0; side < SIDES; side++) {
                draws |= this.draws(side, machine, now);
            }
            boolean looksSideless = this.looks(SIDELESS, now);
            ItemResource thing = ItemResource.of(stack);
            Kind kind = this.kinds.get(thing);
            if (kind == null) {
                if (!looks && !looksSideless && !draws) {
                    return false;
                }
                kind = this.kind(thing, now);
            }
            kind.ask(now);
            looks &= now >= kind.rest;
            looksSideless &= now >= kind.restSideless;
            boolean lookedAtAndLeft = kind.seen[SIDELESS] >= kind.since && now < this.passedOver.getOrDefault(thing.getItem(), NEVER);
            if ((now - kind.asked <= ASKING || this.comesFor(kind, now)
                    || (looks || looksSideless && !lookedAtAndLeft) && now - kind.since <= TRIAL
                    || this.itsTurnComes(kind, machine, now)) && gives(machine, stack)) {
                return true;
            }
            Arrays.fill(kind.took, false);
            this.drawnBefore.remove(thing.getItem());
            kind.tried = NEVER;
            if (looks) {
                kind.rest = now + REST;
            }
            if (looksSideless) {
                kind.restSideless = now + REST_SIDELESS;
                this.passedOver.values().removeIf(until -> until <= now);
                this.passedOver.put(thing.getItem(), kind.restSideless);
            }
            return false;
        }

        private boolean looks(int side, long now) {
            return now - this.looked[side] <= LOOKING && now - this.put[side] > LOOKING;
        }

        /** Whether an outlet draws at {@code side}: it did just now, or it did once and stands there still. */
        private boolean draws(int side, BlockEntity machine, long now) {
            if (now - this.drew[side] <= ASKING) {
                return true;
            }
            if (this.outlets[side] != null && !(machine.getLevel() instanceof ServerLevel level && this.outlets[side].still(level))) {
                this.outlets[side] = null;
            }
            return this.outlets[side] != null;
        }

        /**
         * Whether a pipe may come round for {@code kind} again: it has been drawn out of here, or waited before, and the
         * wait is new; or the side that drew it sees it still, and has not gone on drawing other things all this while. A
         * side that only fills the machine now draws nothing any more, though it looks in as it does.
         */
        private boolean comesFor(Kind kind, long now) {
            boolean fresh = now - kind.since <= ASKING;
            if (now - kind.loaded <= ASKING || kind.goesOn && fresh) {
                return true;
            }
            for (int side = 0; side < SIDES; side++) {
                if (kind.took[side] && (fresh || now - kind.seen[side] <= LOOKING) && this.drew[side] - kind.since <= REST
                        && (now - this.put[side] > LOOKING || this.drew[side] >= this.put[side] - ASKING)) {
                    return true;
                }
            }
            return false;
        }

        /** Whether a side that draws has yet to look at {@code kind} and leave it, with nothing else to take. */
        private boolean itsTurnComes(Kind kind, BlockEntity machine, long now) {
            for (int side = 0; side < SIDES; side++) {
                if (kind.seen[side] <= this.drew[side] && this.draws(side, machine, now)) {
                    return true;
                }
            }
            return false;
        }
    }

    private static long[] never() {
        long[] when = new long[SIDES];
        Arrays.fill(when, NEVER);
        return when;
    }

    /**
     * One side of a machine, as the item handler given out of it tells what is asked there. Only the asking of others
     * counts: what a machine looks up in its own slots does not come through here.
     */
    public static final class Watch {
        private final BlockEntity machine;
        private final Asks asks;
        private final int side;
        /** Where one who asks at this side stands; null where that is not known. */
        private final @Nullable BlockPos from;

        private Watch(BlockEntity machine, Asks asks, int side, @Nullable BlockPos from) {
            this.machine = machine;
            this.asks = asks;
            this.side = side;
            this.from = from;
        }

        /** {@code thing} was seen in a slot, or (empty) an empty slot was. */
        public void looked(ItemResource thing) {
            long now = this.now();
            this.asks.looked[this.side] = now;
            Kind kind = thing.isEmpty() || this.asks.kinds.isEmpty() ? null : this.asks.kinds.get(thing);
            if (kind != null) {
                kind.seen[this.side] = now;
            }
        }

        /** {@code thing} was asked for, and some of it came out - or would have: most ask whether it would before they take it. */
        public void drew(ItemResource thing) {
            long now = this.now();
            this.asks.drew[this.side] = now;
            this.asks.outlets[this.side] = this.from != null && this.machine.getLevel() instanceof ServerLevel level ? Stands.of(level, this.from) : null;
            Kind kind = this.asks.kind(thing, now);
            kind.asked = now;
            kind.seen[this.side] = now;
            kind.took[this.side] = true;
            kind.rest = NEVER;
            kind.restSideless = NEVER;
            if (this.side == SIDELESS) {
                this.asks.passedOver.remove(thing.getItem());
            }
        }

        /** Something was put in, or would have been. */
        public void put() {
            this.asks.put[this.side] = this.now();
            this.asks.outlets[this.side] = null; // turned about, a funnel fills from now on
        }

        private long now() {
            return this.machine.getLevel() instanceof ServerLevel level ? level.getGameTime() : NEVER;
        }
    }

    /**
     * For the item handler given out of {@code machine} on {@code side} (null for none): tell it what is asked there. Null
     * on a client, and for what is no machine ({@link MachineAlerts#isMachine}). For a machine of two blocks, the block
     * entity that holds its items; but which of its blocks is asked is to be told then ({@link #watch(BlockEntity, Direction,
     * BlockPos)}, and better always), or an outlet that no longer looks is forgotten though it stands there.
     */
    public static @Nullable Watch watch(@Nullable BlockEntity machine, @Nullable Direction side) {
        return watch(machine, side, null);
    }

    /** The same for the handler given out at the block {@code at}, the machine's own or another of its blocks. */
    public static @Nullable Watch watch(@Nullable BlockEntity machine, @Nullable Direction side, @Nullable BlockPos at) {
        if (machine == null || !(machine.getLevel() instanceof ServerLevel) || !MachineAlerts.isMachine(machine)) {
            return null;
        }
        return new Watch(machine, asks(machine), side == null ? SIDELESS : side.get3DDataValue(),
                side == null || at == null ? null : at.relative(side).immutable());
    }

    private static Asks asks(BlockEntity machine) {
        synchronized (ASKED) {
            return ASKED.computeIfAbsent(machine, m -> new Asks());
        }
    }

    /**
     * {@code machine}, read from a save (its chunk loaded, or set down with what it held), is in the level: what it made
     * and still holds waits for a pipe that has yet to come round, from when the machine first runs: its chunk may be
     * loaded long before that, beyond the simulation distance. From its onLoad.
     */
    public static void loaded(BlockEntity machine) {
        if (machine instanceof Container box && machine.getLevel() instanceof ServerLevel level) {
            for (int slot = 0; slot < box.getContainerSize(); slot++) {
                ItemStack stack = box.getItem(slot);
                if (!stack.isEmpty() && gives(box, slot, stack)) {
                    asks(machine).kind(ItemResource.of(stack), level.getGameTime()).readIn = true;
                }
            }
        }
    }

    /**
     * Whether {@code stack}, made by the machine at {@code pos} and with no container to go into, is to wait in it for
     * another mod's outlet. Asked where it would be dropped, at every try ({@link OutputRetry}).
     */
    public static boolean takes(ServerLevel level, BlockPos pos, ItemStack stack) {
        BlockEntity machine = stack.isEmpty() ? null : level.getBlockEntity(pos);
        Asks asks;
        synchronized (ASKED) {
            asks = machine == null ? null : ASKED.get(machine);
        }
        return asks != null && asks.waits(machine, stack, level.getGameTime());
    }

    /** Whether the machine has {@code stack} in a slot a pipe can have it from: not a crafter's strays, nor what is put in. */
    private static boolean gives(BlockEntity machine, ItemStack stack) {
        if (!(machine instanceof Container box)) {
            return true; // an add-on's, with a handler of its own: not to be told from here
        }
        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            ItemStack held = box.getItem(slot);
            if (ItemStack.isSameItemSameComponents(held, stack) && gives(box, slot, held)) {
                return true;
            }
        }
        return false;
    }

    private static boolean gives(Container box, int slot, ItemStack stack) {
        if (!(box instanceof WorldlyContainer faces)) {
            return true;
        }
        for (Direction face : Direction.values()) {
            for (int at : faces.getSlotsForFace(face)) {
                if (at == slot && faces.canTakeItemThroughFace(slot, stack, face)) {
                    return true;
                }
            }
        }
        return false;
    }
}

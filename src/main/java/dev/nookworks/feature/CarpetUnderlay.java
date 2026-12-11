package dev.nookworks.feature;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import dev.nookworks.Nookworks;
import dev.nookworks.block.RugBlock;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.MossyCarpetBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentSyncHandler;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * A carpet under the bed and the seats on it (the author 2026-12-10/11, after a prototype: 「普通に考えて、置いてあるベッドの下に
 * カーペットは引けないもんね」, narrowed to 「ベットと机、椅子」 with stools and benches). A bed, chair, stool, bench or desk
 * ({@link #STANDS_ON_CARPET}) placed onto a laid carpet - its top clicked, or aimed into its square from a side - goes into
 * the carpet's square and the carpet stays, kept here per chunk by position and drawn under it on the client
 * ({@code client.CarpetUnderlayClient}). Anything else is placed on a carpet as vanilla places it. Furniture already
 * standing gets none slid under it: it is picked up and set down again. The carpets laid under are {@link #CARPETS}: the
 * wool carpets, the moss carpet and the pale moss carpet (the author, 2026-12-11: 「敷けるようにして、生えてくる苔は自己責任
 * でしょ」), whose moss creeping up a wall beside it goes on being drawn there, as vanilla grows it ({@link #drawn}); and any
 * other mod's carpet made as vanilla's are (a {@link CarpetBlock} keeping nothing in it), our rugs among them, which join
 * one another through the furniture standing on them (the author, 2026-12-11, asked whether other mods' carpets could be:
 * 「このまま入れてよい」). What stands on one stands where it always does, its legs in the carpet.
 * <p>
 * The carpet follows what happens to the square: the thing taken off (broken, picked up, moved away by a piston) leaves the
 * carpet as an ordinary carpet block, or drops it when nothing below would hold one; blown up, the carpet drops; anything
 * that leaves a block there that may not stand on a carpet (water, fire, a piston pushing in, a command) drops it too.
 * Nothing is lost and nothing doubled.
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public final class CarpetUnderlay {
    /** The carpets that are laid under things: {@code #minecraft:wool_carpets}, the moss and pale moss carpets (packs may add theirs; other mods' carpet blocks are taken without). */
    public static final TagKey<Block> CARPETS = TagKey.create(Registries.BLOCK, Nookworks.id("underlay_carpets"));
    /** What stands on a laid carpet, the carpet kept under it: beds and our chairs, stools, benches and desks. */
    public static final TagKey<Block> STANDS_ON_CARPET = TagKey.create(Registries.BLOCK, Nookworks.id("stands_on_carpet"));
    /** Carpets of other mods that are made as carpets but must not be laid under things (a pack lists them). */
    public static final TagKey<Block> NOT_CARPETS = TagKey.create(Registries.BLOCK, Nookworks.id("not_underlay_carpets"));
    /** The client's list of carpets under things, for drawing (client.CarpetUnderlayClient sets it). */
    public static volatile java.util.function.Function<BlockPos, @Nullable BlockState> clientUnder = pos -> null;

    /** The room a carpet takes in its square. */
    private static final VoxelShape CARPET_BOX = Block.box(0.0, 0.0, 0.0, 16.0, 1.0, 16.0);

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, Nookworks.MODID);

    private record Entry(long pos, BlockState carpet) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("pos").forGetter(Entry::pos),
                BlockState.CODEC.fieldOf("carpet").forGetter(Entry::carpet)).apply(i, Entry::new));
    }

    private static final MapCodec<Long2ObjectOpenHashMap<BlockState>> MAP_CODEC = Entry.CODEC.listOf().fieldOf("carpets").xmap(list -> {
        Long2ObjectOpenHashMap<BlockState> map = new Long2ObjectOpenHashMap<>();
        list.forEach(e -> map.put(e.pos(), e.carpet()));
        return map;
    }, map -> {
        List<Entry> list = new ArrayList<>();
        map.long2ObjectEntrySet().forEach(e -> list.add(new Entry(e.getLongKey(), e.getValue())));
        return list;
    });

    private static final StreamCodec<io.netty.buffer.ByteBuf, BlockState> STATE = ByteBufCodecs.idMapper(Block.BLOCK_STATE_REGISTRY::byIdOrThrow,
            Block.BLOCK_STATE_REGISTRY::getIdOrThrow);

    private static final StreamCodec<RegistryFriendlyByteBuf, Long2ObjectOpenHashMap<BlockState>> STREAM_CODEC = StreamCodec.of((buf, map) -> {
        buf.writeVarInt(map.size());
        map.long2ObjectEntrySet().forEach(e -> {
            buf.writeLong(e.getLongKey());
            STATE.encode(buf, e.getValue());
        });
    }, buf -> {
        int size = buf.readVarInt();
        Long2ObjectOpenHashMap<BlockState> map = new Long2ObjectOpenHashMap<>(Math.min(size, 4096));
        for (int i = 0; i < size; i++) {
            map.put(buf.readLong(), STATE.decode(buf));
        }
        return map;
    });

    /** Told on the client when a chunk's carpets arrive (before, now): set by the client, nothing on a server. */
    public interface Synced {
        void accept(LevelChunk chunk, @Nullable Long2ObjectMap<BlockState> before, Long2ObjectMap<BlockState> now);
    }

    public static volatile Synced synced = (chunk, before, now) -> {};

    /** Carpets laid under things in a chunk, by position (BlockPos#asLong). Treat as immutable: replace, never change. */
    public static final Supplier<AttachmentType<Long2ObjectOpenHashMap<BlockState>>> LAID = ATTACHMENT_TYPES.register("carpet_underlay",
            () -> AttachmentType.builder(() -> new Long2ObjectOpenHashMap<BlockState>())
                    .serialize(MAP_CODEC, map -> !map.isEmpty())
                    .sync(new AttachmentSyncHandler<Long2ObjectOpenHashMap<BlockState>>() {
                        @Override
                        public void write(RegistryFriendlyByteBuf buf, Long2ObjectOpenHashMap<BlockState> map, boolean initialSync) {
                            STREAM_CODEC.encode(buf, map);
                        }

                        @Override
                        public Long2ObjectOpenHashMap<BlockState> read(IAttachmentHolder holder, RegistryFriendlyByteBuf buf,
                                @Nullable Long2ObjectOpenHashMap<BlockState> previous) {
                            Long2ObjectOpenHashMap<BlockState> map = STREAM_CODEC.decode(buf);
                            if (holder instanceof LevelChunk chunk) {
                                synced.accept(chunk, previous, map);
                            }
                            return map;
                        }
                    })
                    .build());

    private CarpetUnderlay() {}

    // ---- the rules ----

    /**
     * Whether new carpets are laid under things: the part {@code carpet_underlay}, which a pack or a world can switch off
     * (features.json). Switched off, a carpet is placed on as vanilla's is; those already under things stay and are given
     * back as ever, so nothing is lost.
     */
    public static boolean enabled() {
        return Features.enabled("carpet_underlay");
    }

    /**
     * A carpet that things are set on: it stays, under them. Not the pale moss that only creeps up a wall above its carpet
     * (no bottom of its own): what is set there goes as vanilla places it.
     */
    public static boolean laysUnder(BlockState state) {
        if (state.is(CARPETS)) {
            return !state.hasProperty(BlockStateProperties.BOTTOM) || state.getValue(BlockStateProperties.BOTTOM);
        }
        // another mod's carpet, made as vanilla's carpets are: a block of its own and nothing kept in it
        return state.getBlock() instanceof CarpetBlock && !state.hasBlockEntity() && !state.is(NOT_CARPETS);
    }

    /**
     * The carpet as it is kept under a thing: a pale moss carpet lying flat, its moss up the walls beside it left to be
     * worked out from the walls where it is drawn ({@link #drawn}) and when it comes back ({@link #standing}) - so a wall
     * taken away meanwhile leaves no moss drawn on nothing.
     */
    static BlockState flat(BlockState carpet) {
        if (carpet.getBlock() instanceof MossyCarpetBlock) {
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                EnumProperty<WallSide> side = MossyCarpetBlock.getPropertyForFace(direction);
                if (side != null && carpet.hasProperty(side)) {
                    carpet = carpet.setValue(side, WallSide.NONE);
                }
            }
        }
        return carpet;
    }

    /**
     * The carpet under the thing at {@code pos} as it is drawn: a pale moss carpet with its moss up each wall beside it it
     * can cling to, low as vanilla's carpet grows it there (its moss one square higher, which needs the carpet below, went
     * when the thing was set down).
     */
    public static BlockState drawn(BlockGetter level, BlockPos pos, BlockState carpet) {
        if (carpet.getBlock() instanceof RugBlock rug) {
            return rug.joined(level, pos, carpet); // a big rug's border round the outside only
        }
        if (!(carpet.getBlock() instanceof MossyCarpetBlock)) {
            return carpet;
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            EnumProperty<WallSide> side = MossyCarpetBlock.getPropertyForFace(direction);
            if (side != null && carpet.hasProperty(side)) {
                carpet = carpet.setValue(side, MultifaceBlock.canAttachTo(level, pos, direction) ? WallSide.LOW : WallSide.NONE);
            }
        }
        return carpet;
    }

    /** The carpet put back as a block at {@code pos}: a pale moss carpet grows its moss up the walls beside it again. */
    private static BlockState standing(Level level, BlockPos pos, BlockState carpet) {
        return Block.updateFromNeighbourShapes(carpet, level, pos);
    }

    /** Whether {@code thing} stands on a carpet, the carpet kept under it: a bed or a seat, not holding water. */
    public static boolean standsOnCarpet(BlockState thing) {
        return thing.is(STANDS_ON_CARPET) && thing.getFluidState().isEmpty();
    }

    /**
     * Whether the carpet under {@code thing} shows: not under one whose base fills the bottom of its square (another mod's
     * a pack adds), where its thin sides would only fight the block's own faces.
     */
    public static boolean shows(BlockGetter level, BlockPos pos, BlockState thing) {
        if (thing.isAir()) {
            return true; // the thing was just taken off, and the carpet put back is on its way
        }
        return standsOnCarpet(thing) && Shapes.joinIsNotEmpty(CARPET_BOX, thing.getShape(level, pos), BooleanOp.ONLY_FIRST);
    }

    /**
     * Whether the laid carpet {@code carpet} gives way to what {@code context} places, which then goes into its square
     * ({@code BlockStateCarpetMixin}): a player's block that may stand on a carpet. Not for a dispenser's or another
     * machine's placing, which fires no placing event to keep the carpet by.
     */
    public static boolean takes(BlockState carpet, BlockPlaceContext context) {
        return laysUnder(carpet) && context.getPlayer() != null && context.getItemInHand().getItem() instanceof BlockItem item
                && standsOnCarpet(item.getBlock().defaultBlockState()) && enabled();
    }

    // ---- reading ----

    /**
     * The carpet laid under whatever stands at {@code pos} in a level, or in a section being drawn on the client; or null.
     * On the client, what the client knows, the carpets it keeps while its own bed or seat goes down included: the squares
     * beside a desk set on a big rug look here as the client places it, before the server's word, and drew the rug's
     * border round the desk for that moment (the author, 2026-12-11: 「一瞬模様が出て消える」).
     */
    public static @Nullable BlockState underAnywhere(BlockGetter level, BlockPos pos) {
        return level instanceof Level real && !real.isClientSide() ? under(real, pos) : clientUnder.apply(pos);
    }

    /** The carpet laid under whatever stands at {@code pos}, or null. Never loads a chunk. */
    public static @Nullable BlockState under(Level level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return null;
        }
        Long2ObjectOpenHashMap<BlockState> map = level.getChunkAt(pos).getExistingDataOrNull(LAID);
        return map == null ? null : map.get(pos.asLong());
    }

    private static void put(Level level, BlockPos pos, @Nullable BlockState carpet) {
        LevelChunk chunk = level.getChunkAt(pos);
        Long2ObjectOpenHashMap<BlockState> current = chunk.getExistingDataOrNull(LAID);
        BlockState was = current == null ? null : current.get(pos.asLong());
        if (was == carpet) {
            return;
        }
        Long2ObjectOpenHashMap<BlockState> next = current == null ? new Long2ObjectOpenHashMap<>() : new Long2ObjectOpenHashMap<>(current);
        if (carpet == null) {
            next.remove(pos.asLong());
        } else {
            next.put(pos.asLong(), carpet);
        }
        chunk.setData(LAID, next); // marks the chunk dirty and syncs it
        if (!level.isClientSide()) {
            track(level, chunk, !next.isEmpty());
        }
        // the carpets beside it that join what lies under things (a big rug) see the change
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos by = pos.relative(direction);
            BlockState beside = level.getBlockState(by);
            if (beside.getBlock() instanceof RugBlock) {
                BlockState joined = Block.updateFromNeighbourShapes(beside, level, by);
                if (joined != beside) {
                    level.setBlock(by, joined, Block.UPDATE_ALL);
                }
            }
        }
    }

    // ---- placing ----

    /**
     * A block placed into a carpet's square keeps the carpet under it; the carpet goes into the chunk's list, the block
     * replaced it in the world. Heard last, after a claim mod: a refused placing puts the carpet back itself.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.isCanceled() || Permission.asking() || !(event.getLevel() instanceof Level level) || level.isClientSide()) {
            return;
        }
        if (event instanceof BlockEvent.EntityMultiPlaceEvent several) {
            // a bed's or a door's other half: each square has its own carpet, or none
            for (BlockSnapshot snapshot : several.getReplacedBlockSnapshots()) {
                placed(level, snapshot.getPos(), snapshot.getState());
            }
        } else {
            placed(level, event.getPos(), event.getBlockSnapshot().getState());
        }
    }

    private static void placed(Level level, BlockPos pos, BlockState replaced) {
        BlockState kept = under(level, pos);
        if (kept != null && !standsOnCarpet(replaced)) {
            // a carpet still listed for a square whose thing went without a word (a command that tells no neighbours):
            // given back, not drawn under what comes next
            put(level, pos, null);
            drop(level, pos, kept);
        }
        if (laysUnder(replaced) && standsOnCarpet(level.getBlockState(pos))) {
            put(level, pos, flat(replaced));
        }
        // Anything else that names a carpet's square is another mod's: asking whether it may place there (the carpet still
        // there), or putting something else in its place, the carpet then its to give back or not, as when it overwrites
        // any block. A carpet dropped here as well was a second one (r113).
    }

    // ---- the thing gone ----

    /**
     * Every change that tells the blocks around comes through here: a carpet whose square no longer holds a thing that may
     * stand on it is put back as a block (the thing taken off) or dropped (blown up, washed over, burnt, pushed into); and
     * one whose floor went drops, as a carpet block would.
     */
    @SubscribeEvent
    static void onNeighborNotify(BlockEvent.NeighborNotifyEvent event) {
        if (!(event.getLevel() instanceof Level level) || level.isClientSide()) {
            return;
        }
        BlockPos pos = event.getPos();
        if (moving(level, pos)) {
            return; // a piston's: settled once it has moved (afterPiston)
        }
        BlockState now = event.getState();
        BlockState carpet = under(level, pos);
        if (carpet != null && !standsOnCarpet(now)) {
            leave(level, pos, now, carpet);
        }
        BlockPos up = pos.above();
        BlockState above = under(level, up);
        if (above != null && !above.canSurvive(level, up)) {
            put(level, up, null);
            drop(level, up, above);
        }
    }

    /** The thing on {@code carpet} at {@code pos} is gone, {@code now} there: the carpet stays as a block, or drops. */
    private static void leave(Level level, BlockPos pos, BlockState now, BlockState carpet) {
        put(level, pos, null);
        if (now.isAir() && !exploded(level, pos) && carpet.canSurvive(level, pos)) {
            level.setBlock(pos, standing(level, pos, carpet), Block.UPDATE_ALL);
        } else {
            drop(level, pos, carpet);
        }
    }

    private static void drop(Level level, BlockPos pos, BlockState carpet) {
        if (level instanceof ServerLevel server) {
            Block.dropResources(carpet, server, pos); // its loot table, as the block broken would give
        }
    }

    // ---- explosions: what a blast takes, its carpet drops with ----

    private static final Map<ResourceKey<Level>, LongOpenHashSet> EXPLODING = new HashMap<>();

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDetonate(ExplosionEvent.Detonate event) {
        Level level = event.getLevel();
        if (level.isClientSide()) {
            return;
        }
        for (BlockPos pos : event.getAffectedBlocks()) {
            if (under(level, pos) != null) {
                EXPLODING.computeIfAbsent(level.dimension(), k -> new LongOpenHashSet()).add(pos.asLong());
            }
        }
    }

    private static boolean exploded(Level level, BlockPos pos) {
        LongOpenHashSet set = EXPLODING.get(level.dimension());
        return set != null && set.contains(pos.asLong());
    }

    @SubscribeEvent
    static void afterTick(ServerTickEvent.Post event) {
        EXPLODING.clear(); // a blast's list holds what it reached; what it did not take keeps its carpet
        PENDING.clear(); // a piston whose move failed (too much to push) is told no Post: its squares are not left waiting
        if (event.getServer().getTickCount() % CHECK_TICKS == 0) {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                settleQuietlyGone(level);
            }
        }
    }

    // ---- what went without a word ----

    /** How often the laid squares are looked over for a thing gone without a word: once a second. */
    public static final int CHECK_TICKS = 20;

    /** The chunks holding laid carpets, by level: loaded ones only, kept as chunks come and go and as carpets are laid. */
    private static final Map<ResourceKey<Level>, LongOpenHashSet> WITH_CARPETS = new HashMap<>();

    private static void track(Level level, LevelChunk chunk, boolean any) {
        if (any) {
            WITH_CARPETS.computeIfAbsent(level.dimension(), k -> new LongOpenHashSet()).add(chunk.getPos().pack());
        } else {
            LongOpenHashSet set = WITH_CARPETS.get(level.dimension());
            if (set != null) {
                set.remove(chunk.getPos().pack());
            }
        }
    }

    @SubscribeEvent
    static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level) {
            Long2ObjectOpenHashMap<BlockState> map = event.getChunk().getExistingDataOrNull(LAID);
            track(level, event.getChunk(), map != null && !map.isEmpty());
        }
    }

    @SubscribeEvent
    static void onChunkUnload(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            track(level, event.getChunk(), false);
        }
    }

    /**
     * A thing taken off a carpet tells the blocks round it, which settles its carpet ({@link #onNeighborNotify}); one
     * taken without a word - a strict /setblock, /fill or /clone, another mod moving blocks off quietly, a piston whose
     * push failed in a blast's tick - left its carpet listed under an empty square, drawn but not there to walk on or
     * break (r113). Looked over once a second, such a carpet is settled as a thing taken off: back as a block, or dropped.
     */
    static void settleQuietlyGone(ServerLevel level) {
        LongOpenHashSet chunks = WITH_CARPETS.get(level.dimension());
        if (chunks == null || chunks.isEmpty()) {
            return;
        }
        List<BlockPos> gone = new ArrayList<>();
        for (long key : chunks.toLongArray()) {
            int cx = ChunkPos.getX(key);
            int cz = ChunkPos.getZ(key);
            if (!level.hasChunk(cx, cz)) {
                continue;
            }
            Long2ObjectOpenHashMap<BlockState> map = level.getChunk(cx, cz).getExistingDataOrNull(LAID);
            if (map == null) {
                continue;
            }
            for (long at : map.keySet()) {
                BlockPos pos = BlockPos.of(at);
                BlockState now = level.getBlockState(pos);
                if (!standsOnCarpet(now) && !now.is(Blocks.MOVING_PISTON) && !moving(level, pos)) {
                    gone.add(pos);
                }
            }
        }
        for (BlockPos pos : gone) {
            BlockState carpet = under(level, pos);
            if (carpet != null) {
                leave(level, pos, level.getBlockState(pos), carpet);
            }
        }
    }

    // ---- pistons ----

    private record Key(ResourceKey<Level> dimension, BlockPos piston) {}

    /** Squares with a carpet under what a piston is moving, by piston, from before the move to after it. */
    private static final Map<Key, List<BlockPos>> PENDING = new HashMap<>();

    private static boolean moving(Level level, BlockPos pos) {
        if (PENDING.isEmpty()) {
            return false;
        }
        for (Map.Entry<Key, List<BlockPos>> move : PENDING.entrySet()) {
            if (move.getKey().dimension() == level.dimension() && move.getValue().contains(pos)) {
                return true;
            }
        }
        return false;
    }

    /** How far a piston's move reaches: the twelve blocks it pushes, and the one it moves into. */
    private static final int PISTON_REACH = 13;

    /**
     * Before a piston moves, every laid square within its reach is noted, to be settled once it has moved. Not by the
     * move's own list: a retracting piston's is worked out with its head still in the way, and comes out empty.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void beforePiston(PistonEvent.Pre event) {
        if (event.isCanceled() || !(event.getLevel() instanceof Level level) || level.isClientSide()) {
            return;
        }
        Key key = new Key(level.dimension(), event.getPos().immutable());
        BlockPos piston = event.getPos();
        List<BlockPos> laid = new ArrayList<>();
        for (int cx = (piston.getX() - PISTON_REACH) >> 4; cx <= (piston.getX() + PISTON_REACH) >> 4; cx++) {
            for (int cz = (piston.getZ() - PISTON_REACH) >> 4; cz <= (piston.getZ() + PISTON_REACH) >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    continue;
                }
                Long2ObjectOpenHashMap<BlockState> map = level.getChunk(cx, cz).getExistingDataOrNull(LAID);
                if (map == null) {
                    continue;
                }
                for (long at : map.keySet()) {
                    BlockPos pos = BlockPos.of(at);
                    if (pos.distChessboard(piston) <= PISTON_REACH) {
                        laid.add(pos);
                    }
                }
            }
        }
        if (laid.isEmpty()) {
            PENDING.remove(key);
        } else {
            PENDING.put(key, laid);
        }
    }

    /**
     * Once moved: a square the thing left empty keeps its carpet as a block (if it holds one there); a square something
     * was pushed into drops it, as vanilla's carpets are broken by a push.
     */
    @SubscribeEvent
    static void afterPiston(PistonEvent.Post event) {
        if (!(event.getLevel() instanceof Level level) || level.isClientSide()) {
            return;
        }
        List<BlockPos> laid = PENDING.remove(new Key(level.dimension(), event.getPos()));
        if (laid == null) {
            return;
        }
        for (BlockPos pos : laid) {
            BlockState carpet = under(level, pos);
            BlockState now = level.getBlockState(pos);
            if (carpet != null && !standsOnCarpet(now)) {
                leave(level, pos, now, carpet);
            }
        }
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        PENDING.clear();
        EXPLODING.clear();
        WITH_CARPETS.clear();
    }
}

package dev.nookworks.client;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.feature.CarpetUnderlay;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.nookworks.feature.SyncedMarks;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.AddSectionGeometryEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * The client's side of {@link CarpetUnderlay}: the carpets laid under things, drawn into their sections' meshes with the
 * carpet's own model ({@link AddSectionGeometryEvent}, which Sodium runs too).
 * <p>
 * Section meshes are built on worker threads, so what they read is kept here in a map safe from any thread, each chunk's
 * list replaced whole when the server sends it.
 */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class CarpetUnderlayClient {
    /** Each loaded chunk's carpets (ChunkPos#toLong), by position; a list is never changed once put here. */
    private static final ConcurrentHashMap<Long, Long2ObjectMap<BlockState>> CHUNKS = new ConcurrentHashMap<>();

    /**
     * Carpets the client saw in a square it has just set a bed or seat into itself (it places before the server answers),
     * drawn there until the server's list for the square comes - without them the carpet blinks out for that while, about
     * half a second in a single-player game. Kept {@link #HOLD_NANOS} at most: a placing the server refused puts the
     * carpet block back, which draws none of these.
     */
    private static final ConcurrentHashMap<Long, Held> HELD = new ConcurrentHashMap<>();
    private static final long HOLD_NANOS = 3_000_000_000L;

    /**
     * A carpet the server's list has just let go of, its thing taken off: the list comes at once, the carpet's block
     * (put back) a tick later with the other changed blocks, and between them the square showed no carpet - a blink as a
     * chair was broken, or for someone watching (r113). Drawn on for this long, or until its block comes.
     */
    private static final long GOING_NANOS = 250_000_000L;

    /** A carpet kept drawn: for a bed or seat this client is placing ({@code going} false), or one let go of (true). */
    private record Held(BlockState carpet, long until, boolean going) {}

    private CarpetUnderlayClient() {}

    /** Hooks the common side's word of a chunk's carpets arriving. Called once, from the client's set-up. */
    public static void install() {
        CarpetUnderlay.synced = CarpetUnderlayClient::synced;
        CarpetUnderlay.clientUnder = CarpetUnderlayClient::at;
    }

    private static void synced(LevelChunk chunk, @Nullable Long2ObjectMap<BlockState> before, Long2ObjectMap<BlockState> now) {
        if (!(chunk.getLevel() instanceof ClientLevel level)) {
            return;
        }
        long key = chunk.getPos().toLong();
        if (!HELD.isEmpty()) {
            for (long at : now.keySet()) {
                HELD.remove(at); // the server's word has come for these
            }
        }
        if (before != null) {
            long until = System.nanoTime() + GOING_NANOS;
            for (Long2ObjectMap.Entry<BlockState> e : before.long2ObjectEntrySet()) {
                if (!now.containsKey(e.getLongKey())) {
                    BlockState there = level.getBlockState(BlockPos.of(e.getLongKey()));
                    if (there.isAir() || CarpetUnderlay.standsOnCarpet(there)) {
                        HELD.put(e.getLongKey(), new Held(e.getValue(), until, true)); // until its block comes
                    }
                }
            }
        }
        if (now.isEmpty()) {
            CHUNKS.remove(key);
        } else {
            CHUNKS.put(key, Long2ObjectMaps.unmodifiable(new Long2ObjectOpenHashMap<>(now)));
        }
        // the sections where a carpet came, went or changed are drawn again
        LongOpenHashSet sections = new LongOpenHashSet();
        if (before != null) {
            for (Long2ObjectMap.Entry<BlockState> e : before.long2ObjectEntrySet()) {
                if (now.get(e.getLongKey()) != e.getValue()) {
                    sections.add(SectionPos.asLong(BlockPos.of(e.getLongKey())));
                }
            }
        }
        for (Long2ObjectMap.Entry<BlockState> e : now.long2ObjectEntrySet()) {
            if (before == null || before.get(e.getLongKey()) != e.getValue()) {
                sections.add(SectionPos.asLong(BlockPos.of(e.getLongKey())));
            }
        }
        Minecraft minecraft = Minecraft.getInstance();
        Runnable redraw = () -> sections.forEach(section -> level.setSectionDirtyWithNeighbors(
                SectionPos.x(section), SectionPos.y(section), SectionPos.z(section)));
        if (minecraft.isSameThread()) {
            redraw.run();
        } else {
            minecraft.execute(redraw);
        }
    }

    /**
     * The carpet under {@code pos}, as the server last said, or as this client saw it where its own bed or seat is going
     * down ({@link #HELD}); safe from any thread.
     */
    public static @Nullable BlockState at(BlockPos pos) {
        if (!CHUNKS.isEmpty()) {
            Long2ObjectMap<BlockState> chunk = CHUNKS.get(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
            BlockState listed = chunk == null ? null : chunk.get(pos.asLong());
            if (listed != null) {
                return listed;
            }
        }
        if (HELD.isEmpty()) {
            return null;
        }
        Held held = HELD.get(pos.asLong());
        return held != null && held.until() - System.nanoTime() >= 0 ? held.carpet() : null;
    }

    /**
     * A bed or seat about to be set into a laid carpet's square by this client - its own placing runs before the server's -
     * keeps the carpet drawn there until the server's list says so ({@link #HELD}): a bed's head square as well.
     */
    @SubscribeEvent
    static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        if (!level.isClientSide() || !(event.getItemStack().getItem() instanceof BlockItem item)) {
            return;
        }
        BlockPlaceContext context = new BlockPlaceContext(event.getEntity(), event.getHand(), event.getItemStack(), event.getHitVec());
        BlockPos pos = context.getClickedPos();
        hold(level, pos, context);
        if (item.getBlock() instanceof BedBlock) {
            hold(level, pos.relative(context.getHorizontalDirection()), context);
        }
    }

    private static void hold(Level level, BlockPos pos, BlockPlaceContext context) {
        BlockState there = level.getBlockState(pos);
        if (CarpetUnderlay.takes(there, context)) {
            long now = System.nanoTime();
            HELD.values().removeIf(held -> held.until() - now < 0);
            HELD.put(pos.asLong(), new Held(there, now + HOLD_NANOS, false));
        }
    }

    /** A carpet to draw; {@code placing}: held for a bed or seat this client is placing, drawn only under one. */
    private record Laid(BlockPos pos, BlockState carpet, boolean placing) {}

    /** A section being built gets the carpets laid in it, each drawn with its own model where it shows. */
    @SubscribeEvent
    static void onSectionGeometry(AddSectionGeometryEvent event) {
        if (CHUNKS.isEmpty() && HELD.isEmpty()) {
            return;
        }
        if (event.getLevel() != Minecraft.getInstance().level) {
            return; // another level drawn by the same means (a guide book's scene): the lists here are the player's world's
        }
        BlockPos origin = event.getSectionOrigin();
        Long2ObjectMap<BlockState> chunk = CHUNKS.get(ChunkPos.asLong(origin.getX() >> 4, origin.getZ() >> 4));
        List<Laid> laid = new ArrayList<>();
        if (chunk != null) {
            for (Long2ObjectMap.Entry<BlockState> e : chunk.long2ObjectEntrySet()) {
                BlockPos pos = BlockPos.of(e.getLongKey());
                if (inSection(pos, origin)) {
                    laid.add(new Laid(pos, e.getValue(), false));
                }
            }
        }
        long now = System.nanoTime();
        for (var e : HELD.entrySet()) {
            BlockPos pos = BlockPos.of(e.getKey());
            if (e.getValue().until() - now >= 0 && inSection(pos, origin) && (chunk == null || !chunk.containsKey(e.getKey().longValue()))) {
                laid.add(new Laid(pos, e.getValue().carpet(), !e.getValue().going()));
            }
        }
        if (!laid.isEmpty()) {
            event.addRenderer(context -> draw(context, laid));
        }
    }

    private static void draw(AddSectionGeometryEvent.SectionRenderingContext context, List<Laid> laid) {
        BlockAndTintGetter region = context.getRegion();
        BlockRenderDispatcher blocks = Minecraft.getInstance().getBlockRenderer();
        PoseStack pose = context.getPoseStack();
        RandomSource random = RandomSource.create();
        for (Laid carpet : laid) {
            BlockPos pos = carpet.pos();
            BlockState thing = region.getBlockState(pos);
            if (carpet.placing() && !CarpetUnderlay.standsOnCarpet(thing)) {
                continue; // held for a bed or seat that is not there (the placing refused): none drawn
            }
            if (!CarpetUnderlay.shows(region, pos, thing)) {
                continue;
            }
            BlockState drawn = CarpetUnderlay.drawn(region, pos, carpet.carpet());
            // PORT: 1.21.1's model says which layers it is drawn in, and is drawn once for each
            BakedModel model = blocks.getBlockModel(drawn);
            ModelData data = model.getModelData(region, pos, drawn, ModelData.EMPTY);
            long seed = drawn.getSeed(pos);
            random.setSeed(seed);
            pose.pushPose();
            pose.translate(SectionPos.sectionRelative(pos.getX()), SectionPos.sectionRelative(pos.getY()), SectionPos.sectionRelative(pos.getZ()));
            for (RenderType layer : model.getRenderTypes(drawn, random, data)) {
                blocks.getModelRenderer().tesselateBlock(region, model, drawn, pos, pose, context.getOrCreateChunkBuffer(layer), true,
                        random, seed, OverlayTexture.NO_OVERLAY, data, layer);
            }
            pose.popPose();
        }
    }

    /**
     * A held carpet whose time is up is drawn no more: its section is drawn again (nothing else may come to redraw it - a
     * chair blown up leaves its square empty, the carpet dropped).
     */
    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        if (HELD.isEmpty()) {
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        long now = System.nanoTime();
        for (var e : HELD.entrySet()) {
            if (e.getValue().until() - now < 0 && HELD.remove(e.getKey(), e.getValue()) && level != null) {
                BlockPos pos = BlockPos.of(e.getKey());
                level.setSectionDirtyWithNeighbors(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getY()),
                        SectionPos.blockToSectionCoord(pos.getZ()));
            }
        }
    }

    private static boolean inSection(BlockPos pos, BlockPos origin) {
        return pos.getX() >> 4 == origin.getX() >> 4 && pos.getZ() >> 4 == origin.getZ() >> 4
                && pos.getY() >= origin.getY() && pos.getY() < origin.getY() + 16;
    }

    @SubscribeEvent
    static void onChunkUnload(ChunkEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            CHUNKS.remove(event.getChunk().getPos().toLong());
        }
    }

    /**
     * A chunk come again: what was known of it goes, and the server's list, if there is one, comes right behind. A client
     * is not told of a chunk leaving when its player jumped away (a pearl, a respawn), so a carpet taken up meanwhile lay
     * on for them; an emptied list is not sent. The other marks a chunk carries go with it for the same reason.
     */
    @SubscribeEvent
    static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel().isClientSide()) {
            CHUNKS.remove(event.getChunk().getPos().toLong());
            SyncedMarks.forget(event.getChunk());
        }
    }

    @SubscribeEvent
    static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            CHUNKS.clear(); // another dimension's chunks have the same numbers
            HELD.clear();
        }
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        CHUNKS.clear();
        HELD.clear();
    }
}

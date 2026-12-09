package dev.nookworks.client.dev.vision;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.nookworks.Nookworks;
import dev.nookworks.client.dev.bot.Bot;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/**
 * NookAI's eyes (agentClient only): the game's own frame, read back from the GPU a dozen or so times a second, made
 * small and handed to a local process through a memory-mapped file, {@code run-agent/vision/stream.bin}, with what the
 * game knows about that exact frame - the camera, the depth buffer (as metres), what block or entity each depth sample
 * landed on, the entities in view with their boxes on screen, the player's state and the keys held. The same file
 * carries a line back: what the watching process saw ({@link VisionSignal}).
 *
 * <p>Not a window capture: it works with the window hidden, costs the game a blit and two copies a frame it takes, and
 * nothing when off. Switched on by {@code -Dnookworks.vision=HZ} (the run's {@code -PagentVision=HZ}) or the agent
 * command {@code vision on [HZ]}; {@code vision off} stops it.
 *
 * <p>The file (little-endian): a 64 KiB header - magic {@code NKV1}, version, slot count, slot size, the latest
 * finished frame's sequence number and slot, the writer's clock; at 4096 the back channel (sequence, length, JSON) -
 * then the slots. A slot: its sequence number (0 while being written), the meta JSON's length, the sizes (colour w h,
 * depth/label w h), at 64 the meta JSON, then RGB (top row first), the depth as float32 metres along the view axis
 * (+inf for the sky), the block class per depth sample (see {@link #blockClass}), the entity index per depth sample (0:
 * none, else 1 + the entity's place in the meta's list) and the block palette index per depth sample (uint16, into the
 * meta's {@code palette}). {@code tools/vision/nkv.py} reads it.
 */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class VisionStream {
    private static final boolean AGENT = Boolean.getBoolean("nookworks.agentInput");
    static final int MAGIC = 0x31564B4E; // "NKV1"
    static final int VERSION = 1;
    static final int HEADER = 65536;
    static final int BACK = 4096;
    static final int BACK_MAX = HEADER - BACK - 16;
    static final int SLOTS = 6;
    static final int META_MAX = 48 * 1024;
    /** The colour frame's width; its height follows the window's shape. The depth and label maps are half each way. */
    static final int W = 384;

    /** The small float texture the depth is read into: one channel, no depth of its own. */
    static final RenderPassLayout DEPTH_LAYOUT = RenderPassLayout.simple("Nookworks vision depth", GpuFormat.R32_FLOAT);

    /** The depth texture read at the sample points into a float texture: vanilla's blit, a float target. */
    static final RenderPipeline DEPTH_BLIT = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withLocation(Nookworks.id("pipeline/vision_depth"))
            .withVertexShader("core/screentriangle")
            .withFragmentShader("core/blit_screen")
            .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(Optional.empty(), ColorTargetState.WRITE_RED))
            .build();

    private static volatile boolean on = AGENT && Integer.getInteger("nookworks.vision", 0) > 0;
    private static volatile int hz = Math.max(1, Math.min(30, Integer.getInteger("nookworks.vision", 15)));
    private static long lastCaptureNs;
    private static long seq;
    private static int inFlight;
    private static @Nullable Capture pending;
    private static @Nullable GpuTexture depthSmall;
    private static @Nullable GpuTextureView depthSmallView;
    private static int depthSmallW;
    private static int depthSmallH;
    private static @Nullable GpuTexture small;
    private static @Nullable GpuTextureView smallView;
    private static @Nullable GpuTexture half;
    private static @Nullable GpuTextureView halfView;
    private static int smallW;
    private static int smallH;
    private static final ArrayDeque<GpuBuffer> COLOR_POOL = new ArrayDeque<>();
    private static final ArrayDeque<GpuBuffer> DEPTH_POOL = new ArrayDeque<>();
    private static long colorBufSize;
    private static long depthBufSize;
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Nookworks vision writer");
        t.setDaemon(true);
        return t;
    });
    private static volatile @Nullable MappedByteBuffer map;
    private static int slotSize;
    /** Render-thread time spent on the last capture, in nanoseconds (in the next frame's meta). */
    private static volatile long lastCostNs;
    private static volatile long written;
    private static volatile long dropped;

    private VisionStream() {
    }

    /** {@code vision on [HZ]} / {@code vision off} / {@code vision} (what it is doing, as the result line). */
    public static String command(String[] a) {
        if (a.length >= 2 && a[1].equals("off")) {
            on = false;
            return "vision off";
        }
        if (a.length >= 2 && a[1].equals("on")) {
            if (a.length >= 3) {
                hz = Math.max(1, Math.min(30, Integer.parseInt(a[2])));
            }
            on = true;
            inFlight = 0; // anything lost to a fault before
        }
        return "vision " + (on ? "on " + hz + " Hz" : "off") + ", frames " + written + ", dropped " + dropped
                + ", last cost " + String.format("%.2f", lastCostNs / 1e6) + " ms";
    }

    public static boolean isOn() {
        return on;
    }

    static Path dir() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("vision");
    }

    // -------------------------------------------------------------------------------------------------------------
    // the capture: depth copied at the end of the level (before the hand and the HUD clear it), colour at the frame's end

    /** One frame on its way out: filled by two GPU copies' callbacks on the render thread, written out by the writer. */
    private static final class Capture {
        long seq;
        long tMs;
        int targetW;
        int targetH;
        int w;
        int h;
        int dw;
        int dh;
        JsonObject meta;
        Vec3 cam;
        Matrix4f invProj;
        Matrix3f camToWorld;
        boolean zeroToOne;
        float depthFar;
        List<AABB> boxes = new ArrayList<>();
        @Nullable GpuBuffer depthBuf;
        @Nullable GpuBuffer colorBuf;
        float[] depth;
        byte[] cls;
        byte[] ent;
        short[] pal;
        List<String> palette = new ArrayList<>();
        byte[] rgba;
        int done;
        long costNs;
        long[] parts = new long[4]; // capture+meta, colour blit, colour read, depth read
    }

    @SubscribeEvent
    static void registerPipelines(RegisterRenderPipelinesEvent event) {
        if (AGENT) {
            event.registerStaticPipeline(DEPTH_BLIT, DEPTH_LAYOUT);
        }
    }

    /** A fault in the eyes stops them, never the game. */
    private static void fault(String where, RuntimeException e) {
        on = false;
        pending = null;
        Nookworks.LOGGER.error("[vision] stopped: {} failed", where, e);
    }

    @SubscribeEvent
    static void afterLevel(RenderLevelStageEvent.AfterLevel event) {
        if (!on) {
            return;
        }
        try {
            capture(event);
        } catch (RuntimeException e) {
            fault("the depth capture", e);
        }
    }

    private static void capture(RenderLevelStageEvent.AfterLevel event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        long now = System.nanoTime();
        if (now - lastCaptureNs < 800_000_000L / hz) {
            return;
        }
        if (inFlight >= 3) {
            dropped++;
            return;
        }
        long t0 = System.nanoTime();
        RenderTarget main = mc.gameRenderer.mainRenderTarget();
        GpuTexture depthTex = main.getDepthTexture();
        if (depthTex == null || main.getColorTexture() == null || depthTex.getFormat() != GpuFormat.D32_FLOAT) {
            return;
        }
        lastCaptureNs = now;
        GpuDevice device = RenderSystem.getDevice();
        Capture c = new Capture();
        c.seq = ++seq;
        c.tMs = System.currentTimeMillis();
        c.targetW = main.width;
        c.targetH = main.height;
        c.w = W;
        c.h = Math.max(2, Math.round((float) W * main.height / main.width) & ~1);
        c.dw = c.w / 2;
        c.dh = c.h / 2;
        CameraRenderState cam = event.getLevelRenderState().cameraRenderState;
        c.cam = cam.pos;
        c.invProj = new Matrix4f(cam.projectionMatrix).invert();
        c.camToWorld = new Matrix3f(cam.viewRotationMatrix).transpose();
        c.zeroToOne = device.getDeviceInfo().isZZeroToOne();
        c.depthFar = cam.depthFar;
        // the depth drawn into a small float texture at the sample points (a shader's nearest read of the depth texture):
        // the depth texture's own copy to a buffer leaves the GL read buffer off, and every colour copy after it fails
        if (depthSmall == null || depthSmallW != c.dw || depthSmallH != c.dh) {
            if (depthSmall != null) {
                depthSmallView.close();
                depthSmall.close();
            }
            depthSmall = device.createTexture("Nookworks vision depth", 10, GpuFormat.R32_FLOAT, c.dw, c.dh, 1, 1);
            depthSmallView = device.createTextureView(depthSmall);
            depthSmallW = c.dw;
            depthSmallH = c.dh;
        }
        try (RenderPass pass = device.createCommandEncoder().createRenderPass(() -> "Nookworks vision depth", DEPTH_LAYOUT, depthSmallView,
                Optional.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            pass.setPipeline(RenderSystem.getCompiledPipeline(DEPTH_BLIT, pass.activeSubpass()));
            pass.setUniform("InSampler", main.getDepthTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.draw(3, 1, 0, 0);
        }
        long depthSize = (long) c.dw * c.dh * 4;
        if (depthSize != depthBufSize) {
            DEPTH_POOL.forEach(GpuBuffer::close);
            DEPTH_POOL.clear();
            depthBufSize = depthSize;
        }
        GpuBuffer db = DEPTH_POOL.poll();
        c.depthBuf = db != null ? db : device.createBuffer(() -> "Nookworks vision depth", 13, depthSize);
        inFlight++;
        device.createCommandEncoder().copyTextureToBuffer(depthSmall, c.depthBuf, 0L, 0);
        RenderSystem.queueFencedTask(() -> onDepth(c)); // read once the GPU has done the copy (26.4: a fence, not the copy's callback)
        c.meta = meta(mc, cam, c, event.getLevelRenderState().worldPartialTicks);
        pending = c;
        c.parts[0] = System.nanoTime() - t0;
        c.costNs += c.parts[0];
    }

    @SubscribeEvent
    static void frameEnd(RenderFrameEvent.Post event) {
        Capture c = pending;
        pending = null;
        if (c == null) {
            return;
        }
        try {
            captureColor(c);
        } catch (RuntimeException e) {
            fault("the colour capture", e);
        }
    }

    private static void captureColor(Capture c) {
        long t0 = System.nanoTime();
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.gameRenderer.mainRenderTarget();
        GpuDevice device = RenderSystem.getDevice();
        // the frame made small on the GPU in two linear halvings (to 2w x 2h, then w x h: the second an exact 2x2 average),
        // so only the small frame is read back
        int bw = c.w * 2;
        int bh = c.h * 2;
        if (small == null || smallW != bw || smallH != bh) {
            if (small != null) {
                smallView.close();
                small.close();
                halfView.close();
                half.close();
            }
            small = device.createTexture("Nookworks vision frame 2x", 14, GpuFormat.RGBA8_UNORM, bw, bh, 1, 1);
            smallView = device.createTextureView(small);
            half = device.createTexture("Nookworks vision frame", 10, GpuFormat.RGBA8_UNORM, c.w, c.h, 1, 1);
            halfView = device.createTextureView(half);
            smallW = bw;
            smallH = bh;
            COLOR_POOL.forEach(GpuBuffer::close);
            COLOR_POOL.clear();
            colorBufSize = (long) c.w * c.h * 4;
        }
        blit(device, main.getColorTextureView(), smallView, "Nookworks vision blit 2x");
        blit(device, smallView, halfView, "Nookworks vision blit");
        GpuBuffer cb = COLOR_POOL.poll();
        c.colorBuf = cb != null ? cb : device.createBuffer(() -> "Nookworks vision colour", 13, colorBufSize);
        device.createCommandEncoder().copyTextureToBuffer(half, c.colorBuf, 0L, 0);
        RenderSystem.queueFencedTask(() -> onColor(c));
        // what is on screen over the world, as of the frame's end
        var screen = mc.gui.screen();
        c.meta.addProperty("screen", screen == null ? "" : screen.getClass().getSimpleName());
        c.parts[1] = System.nanoTime() - t0;
        c.costNs += c.parts[1];
    }

    private static void blit(GpuDevice device, GpuTextureView from, GpuTextureView to, String label) {
        try (RenderPass pass = device.createCommandEncoder().createRenderPass(() -> label, RenderPassLayouts.COLOR_ONLY, to, Optional.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            pass.setPipeline(RenderSystem.getCompiledPipeline(RenderPipelines.TRACY_BLIT, pass.activeSubpass()));
            pass.setUniform("InSampler", from, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(3, 1, 0, 0);
        }
    }

    private static void onColor(Capture c) {
        try {
            readColor(c);
        } catch (RuntimeException e) {
            fault("the colour read", e);
        }
    }

    private static void onDepth(Capture c) {
        try {
            readDepth(c);
        } catch (RuntimeException e) {
            fault("the depth read", e);
        }
    }

    private static void readColor(Capture c) {
        long t0 = System.nanoTime();
        GpuBuffer buf = c.colorBuf;
        try (GpuBufferSlice.MappedView view = buf.map(true, false)) {
            ByteBuffer data = view.data();
            c.rgba = new byte[(int) colorBufSize];
            data.get(0, c.rgba);
        }
        if (buf.size() == colorBufSize) {
            COLOR_POOL.add(buf);
        } else {
            buf.close();
        }
        c.colorBuf = null;
        c.parts[2] = System.nanoTime() - t0;
        c.costNs += c.parts[2];
        finish(c);
    }

    private static void readDepth(Capture c) {
        long t0 = System.nanoTime();
        GpuBuffer buf = c.depthBuf;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        int n = c.dw * c.dh;
        c.depth = new float[n];
        c.cls = new byte[n];
        c.ent = new byte[n];
        c.pal = new short[n];
        try (GpuBufferSlice.MappedView view = buf.map(true, false)) {
            ByteBuffer data = view.data().order(ByteOrder.nativeOrder());
            Vector3f wv = new Vector3f();
            float[] rays = rays(c);
            // view z from the depth: clip z = m22 z + m32, clip w = -z, so z = -m32 / (ndc + m22) (reverse Z or not)
            Matrix4f proj = new Matrix4f(c.invProj).invert();
            float m22 = proj.m22();
            float m32 = proj.m32();
            Map<String, Integer> palette = new HashMap<>();
            java.util.IdentityHashMap<BlockState, Integer> seen = new java.util.IdentityHashMap<>();
            BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos();
            net.minecraft.world.level.chunk.LevelChunk chunk = null;
            int chunkX = 0;
            int chunkZ = 0;
            AABB[] boxes = new AABB[Math.min(254, c.boxes.size())];
            for (int e = 0; e < boxes.length; e++) {
                boxes[e] = c.boxes.get(e).inflate(0.05);
            }
            for (int r = 0; r < c.dh; r++) {
                int sy = c.dh - 1 - r; // the copy's rows run bottom up
                for (int col = 0; col < c.dw; col++) {
                    float d = data.getFloat((col + sy * c.dw) * 4);
                    int i = col + r * c.dw;
                    float ndcZ = c.zeroToOne ? d : d * 2.0F - 1.0F;
                    float lin = m32 / (ndcZ + m22);
                    if (!(lin > 0.0F) || lin > c.depthFar * 0.95F) {
                        c.depth[i] = Float.POSITIVE_INFINITY;
                        continue;
                    }
                    c.depth[i] = lin;
                    if (level == null) {
                        continue;
                    }
                    // the world point the sample landed on, a hair further along the ray: the block that was drawn there
                    wv.set(rays[i * 2] * lin, rays[i * 2 + 1] * lin, -lin);
                    c.camToWorld.transform(wv);
                    float len = wv.length();
                    double k = 1.0 + 0.03 / Math.max(0.05, len);
                    double wx = c.cam.x + wv.x * k;
                    double wy = c.cam.y + wv.y * k;
                    double wz = c.cam.z + wv.z * k;
                    for (int e = 0; e < boxes.length; e++) {
                        if (boxes[e].contains(wx, wy, wz)) {
                            c.ent[i] = (byte) (e + 1);
                            break;
                        }
                    }
                    bp.set(Math.floor(wx), Math.floor(wy), Math.floor(wz));
                    int cx = bp.getX() >> 4;
                    int cz = bp.getZ() >> 4;
                    if (chunk == null || cx != chunkX || cz != chunkZ) {
                        chunk = level.getChunk(cx, cz); // the last chunk kept: most samples in a row fall in one
                        chunkX = cx;
                        chunkZ = cz;
                    }
                    BlockState st = chunk.getBlockState(bp);
                    Integer packed = seen.get(st);
                    if (packed == null) {
                        // the class and palette place, worked out once a frame for each block state seen
                        String id = BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString();
                        Integer idx = palette.get(id);
                        if (idx == null) {
                            idx = palette.size();
                            palette.put(id, idx);
                            c.palette.add(id);
                        }
                        packed = (blockClass(level, bp, st) & 0xFF) | idx << 8;
                        seen.put(st, packed);
                    }
                    c.cls[i] = (byte) (packed & 0xFF);
                    c.pal[i] = (short) (packed >>> 8);
                }
            }
        }
        if (buf.size() == depthBufSize) {
            DEPTH_POOL.add(buf);
        } else {
            buf.close();
        }
        c.depthBuf = null;
        c.parts[3] = System.nanoTime() - t0;
        c.costNs += c.parts[3];
        finish(c);
    }

    private static float @Nullable [] rayCache;
    private static @Nullable Matrix4f rayCacheProj;

    /** The view-space x and y of each depth sample's ray at z = -1 (kept while the projection stays the same). */
    private static float[] rays(Capture c) {
        if (rayCache != null && rayCache.length == c.dw * c.dh * 2 && c.invProj.equals(rayCacheProj, 1e-6F)) {
            return rayCache;
        }
        float[] r = new float[c.dw * c.dh * 2];
        Vector3f p = new Vector3f();
        for (int row = 0; row < c.dh; row++) {
            for (int col = 0; col < c.dw; col++) {
                c.invProj.transformProject((col + 0.5F) / c.dw * 2.0F - 1.0F, 1.0F - (row + 0.5F) / c.dh * 2.0F, 0.5F, p);
                int i = col + row * c.dw;
                r[i * 2] = p.x / -p.z;
                r[i * 2 + 1] = p.y / -p.z;
            }
        }
        rayCache = r;
        rayCacheProj = new Matrix4f(c.invProj);
        return r;
    }

    /**
     * What kind of thing a depth sample landed on: 0 nothing (air, the sky), 1 a solid block, 2 water, 3 lava, 4 a
     * container (a chest, barrel, hopper...), 5 a light (torches, lanterns, glowstone...), 6 leaves, 7 something one
     * walks through (grass, flowers, rails, a ladder).
     */
    static byte blockClass(ClientLevel level, BlockPos pos, BlockState st) {
        FluidState fluid = st.getFluidState();
        if (fluid.is(FluidTags.LAVA)) {
            return 3;
        }
        if (fluid.is(FluidTags.WATER) && st.getBlock() instanceof LiquidBlock) {
            return 2;
        }
        if (st.isAir()) {
            return 0;
        }
        if (st.hasBlockEntity() && level.getBlockEntity(pos) instanceof Container) {
            return 4;
        }
        if (st.getLightEmission() > 0) {
            return 5;
        }
        if (st.is(BlockTags.LEAVES)) {
            return 6;
        }
        if (st.getCollisionShape(level, pos).isEmpty()) {
            return 7;
        }
        return 1;
    }

    private static void finish(Capture c) {
        if (++c.done < 2) {
            return;
        }
        inFlight--;
        lastCostNs = c.costNs;
        WRITER.execute(() -> write(c));
    }

    // -------------------------------------------------------------------------------------------------------------
    // what the game knows about the frame

    private static JsonObject meta(Minecraft mc, CameraRenderState cam, Capture c, float partial) {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        JsonObject m = new JsonObject();
        m.addProperty("seq", c.seq);
        m.addProperty("t", c.tMs);
        m.addProperty("tick", level.getGameTime());
        m.addProperty("partial", partial);
        m.addProperty("costPrevMs", lastCostNs / 1e6);
        m.addProperty("fps", mc.getFps());
        JsonObject size = new JsonObject();
        size.addProperty("target", c.targetW + "x" + c.targetH);
        size.addProperty("w", c.w);
        size.addProperty("h", c.h);
        size.addProperty("dw", c.dw);
        size.addProperty("dh", c.dh);
        m.add("size", size);
        JsonObject camera = new JsonObject();
        camera.add("pos", vec(cam.pos.x, cam.pos.y, cam.pos.z));
        camera.addProperty("yaw", cam.yRot);
        camera.addProperty("pitch", cam.xRot);
        camera.addProperty("fovy", Math.toDegrees(2.0 * Math.atan(1.0 / cam.projectionMatrix.m11())));
        camera.addProperty("aspect", cam.projectionMatrix.m11() / cam.projectionMatrix.m00());
        camera.addProperty("depthFar", cam.depthFar);
        camera.addProperty("zZeroToOne", c.zeroToOne);
        camera.addProperty("fog", cam.fogType.name());
        camera.add("proj", mat(cam.projectionMatrix));
        camera.add("view", mat(cam.viewRotationMatrix));
        m.add("cam", camera);

        JsonObject p = new JsonObject();
        p.add("pos", vec(player.getX(), player.getY(), player.getZ()));
        Vec3 vel = player.getDeltaMovement();
        p.add("vel", vec(vel.x, vel.y, vel.z));
        p.addProperty("eye", player.getEyeHeight());
        p.addProperty("onGround", player.onGround());
        p.addProperty("crouching", player.isCrouching());
        p.addProperty("sprinting", player.isSprinting());
        p.addProperty("swimming", player.isSwimming());
        p.addProperty("inWater", player.isInWater());
        p.addProperty("eyeInWater", player.isEyeInFluid(FluidTags.WATER));
        p.addProperty("inLava", player.isInLava());
        p.addProperty("health", player.getHealth());
        p.addProperty("food", player.getFoodData().getFoodLevel());
        p.addProperty("air", player.getAirSupply());
        p.addProperty("hurtTime", player.hurtTime);
        p.addProperty("dead", player.isDeadOrDying());
        p.addProperty("fall", player.fallDistance);
        p.addProperty("held", BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()).toString());
        p.addProperty("slot", player.getInventory().getSelectedSlot());
        BlockPos eye = BlockPos.containing(player.getEyePosition());
        p.addProperty("blockLight", level.getBrightness(LightLayer.BLOCK, eye));
        p.addProperty("skyLight", level.getBrightness(LightLayer.SKY, eye));
        m.add("player", p);
        m.addProperty("dim", level.dimension().identifier().toString());
        m.addProperty("dayTime", level.getDefaultClockTime() % 24000L);

        JsonObject keys = new JsonObject();
        var o = mc.options;
        keys.addProperty("forward", o.keyUp.isDown());
        keys.addProperty("back", o.keyDown.isDown());
        keys.addProperty("left", o.keyLeft.isDown());
        keys.addProperty("right", o.keyRight.isDown());
        keys.addProperty("jump", o.keyJump.isDown());
        keys.addProperty("sneak", o.keyShift.isDown());
        keys.addProperty("sprint", o.keySprint.isDown());
        keys.addProperty("attack", o.keyAttack.isDown());
        keys.addProperty("use", o.keyUse.isDown());
        keys.addProperty("destroying", mc.gameMode != null && mc.gameMode.isDestroying());
        keys.addProperty("usingItem", player.isUsingItem());
        m.add("keys", keys);
        String[] bot = Bot.visionStatus();
        JsonObject b = new JsonObject();
        b.addProperty("task", bot[0]);
        b.addProperty("walker", bot[1]);
        b.addProperty("step", bot[2]);
        m.add("bot", b);

        // the entities in view, their boxes projected as the frame draws them
        Matrix4f viewProj = new Matrix4f(cam.projectionMatrix).mul(cam.viewRotationMatrix);
        JsonArray ents = new JsonArray();
        Vector4f q = new Vector4f();
        for (Entity e : level.entitiesForRendering()) {
            if (ents.size() >= 64 || (e == mc.getCameraEntity() && cam.isFirstPerson)) {
                continue;
            }
            Vec3 at = e.getPosition(partial);
            if (at.distanceToSqr(cam.pos) > 64 * 64) {
                continue;
            }
            AABB box = e.getBoundingBox().move(at.subtract(e.position()));
            float x0 = Float.MAX_VALUE;
            float y0 = Float.MAX_VALUE;
            float x1 = -Float.MAX_VALUE;
            float y1 = -Float.MAX_VALUE;
            int front = 0;
            for (int k = 0; k < 8; k++) {
                double bx = (k & 1) == 0 ? box.minX : box.maxX;
                double by = (k & 2) == 0 ? box.minY : box.maxY;
                double bz = (k & 4) == 0 ? box.minZ : box.maxZ;
                q.set((float) (bx - cam.pos.x), (float) (by - cam.pos.y), (float) (bz - cam.pos.z), 1.0F);
                viewProj.transform(q);
                if (q.w <= 0.05F) {
                    continue;
                }
                front++;
                float sx = (q.x / q.w * 0.5F + 0.5F) * c.w;
                float sy = (1.0F - (q.y / q.w * 0.5F + 0.5F)) * c.h;
                x0 = Math.min(x0, sx);
                y0 = Math.min(y0, sy);
                x1 = Math.max(x1, sx);
                y1 = Math.max(y1, sy);
            }
            if (front == 0) {
                continue;
            }
            x0 = Math.max(0, x0);
            y0 = Math.max(0, y0);
            x1 = Math.min(c.w, x1);
            y1 = Math.min(c.h, y1);
            if (x1 - x0 < 1 || y1 - y0 < 1) {
                continue;
            }
            JsonObject ej = new JsonObject();
            ej.addProperty("i", ents.size() + 1);
            ej.addProperty("id", e.getId());
            ej.addProperty("type", BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString());
            ej.addProperty("hostile", e instanceof Enemy);
            ej.addProperty("living", e instanceof LivingEntity);
            ej.addProperty("dist", at.distanceTo(cam.pos));
            JsonArray bb = new JsonArray();
            bb.add(x0);
            bb.add(y0);
            bb.add(x1);
            bb.add(y1);
            ej.add("box", bb);
            ej.addProperty("cut", front < 8);
            ej.add("pos", vec(at.x, at.y, at.z));
            if (e instanceof ItemEntity item) {
                ej.addProperty("item", BuiltInRegistries.ITEM.getKey(item.getItem().getItem()).toString());
            }
            ents.add(ej);
            c.boxes.add(box);
        }
        m.add("entities", ents);
        return m;
    }

    private static JsonArray vec(double x, double y, double z) {
        JsonArray a = new JsonArray();
        a.add(x);
        a.add(y);
        a.add(z);
        return a;
    }

    private static JsonArray mat(Matrix4f m) {
        float[] f = new float[16];
        m.get(f); // column-major, as JOML and OpenGL keep it
        JsonArray a = new JsonArray();
        for (float v : f) {
            a.add(v);
        }
        return a;
    }

    // -------------------------------------------------------------------------------------------------------------
    // the file

    private static synchronized @Nullable MappedByteBuffer file(int need) {
        if (map != null && slotSize >= need) {
            return map;
        }
        try {
            Files.createDirectories(dir());
            slotSize = (int) Math.max(need, 2L * 1024 * 1024);
            long length = HEADER + (long) SLOTS * slotSize;
            try (RandomAccessFile raf = new RandomAccessFile(dir().resolve("stream.bin").toFile(), "rw");
                 FileChannel ch = raf.getChannel()) {
                if (raf.length() < length) {
                    raf.setLength(length);
                }
                map = ch.map(FileChannel.MapMode.READ_WRITE, 0, length);
            }
            map.order(ByteOrder.LITTLE_ENDIAN);
            map.putInt(0, MAGIC);
            map.putInt(4, VERSION);
            map.putInt(8, SLOTS);
            map.putInt(12, slotSize);
            map.putLong(16, 0L);
            map.putInt(24, -1);
            return map;
        } catch (IOException e) {
            Nookworks.LOGGER.warn("[vision] cannot open the stream file", e);
            on = false;
            return null;
        }
    }

    /** The mapped file, if open (the back channel reads from it). */
    static @Nullable MappedByteBuffer mapped() {
        return map;
    }

    private static void write(Capture c) {
        try {
            JsonArray pal = new JsonArray();
            c.palette.forEach(pal::add);
            c.meta.add("palette", pal);
            JsonArray cost = new JsonArray();
            for (long part : c.parts) {
                cost.add(Math.round(part / 1e4) / 100.0);
            }
            c.meta.add("costMs", cost); // this frame's render-thread time: capture+meta, colour blit, colour read, depth read
            byte[] meta = c.meta.toString().getBytes(StandardCharsets.UTF_8);
            if (meta.length > META_MAX) {
                c.meta.remove("entities");
                c.meta.addProperty("entitiesDropped", true);
                meta = c.meta.toString().getBytes(StandardCharsets.UTF_8);
            }
            int n = c.dw * c.dh;
            int need = 64 + META_MAX + c.w * c.h * 3 + n * 4 + n + n + n * 2;
            MappedByteBuffer f = file(need);
            if (f == null || meta.length > META_MAX) {
                dropped++;
                return;
            }
            int slot = (int) (c.seq % SLOTS);
            int base = HEADER + slot * slotSize;
            ByteBuffer s = f.duplicate().order(ByteOrder.LITTLE_ENDIAN);
            s.putLong(base, 0L); // being written
            s.putInt(base + 8, meta.length);
            s.putInt(base + 12, c.w);
            s.putInt(base + 16, c.h);
            s.putInt(base + 20, c.dw);
            s.putInt(base + 24, c.dh);
            s.put(base + 64, meta);
            // RGB, top row first (the copy runs bottom up)
            int pos = base + 64 + META_MAX;
            byte[] rgb = new byte[c.w * c.h * 3];
            for (int y = 0; y < c.h; y++) {
                int r0 = (c.h - 1 - y) * c.w * 4;
                for (int x = 0; x < c.w; x++) {
                    int a = r0 + x * 4;
                    int o = (x + y * c.w) * 3;
                    rgb[o] = c.rgba[a];
                    rgb[o + 1] = c.rgba[a + 1];
                    rgb[o + 2] = c.rgba[a + 2];
                }
            }
            s.put(pos, rgb);
            pos += rgb.length;
            for (int i = 0; i < n; i++) {
                s.putFloat(pos + i * 4, c.depth[i]);
            }
            pos += n * 4;
            s.put(pos, c.cls);
            pos += n;
            s.put(pos, c.ent);
            pos += n;
            for (int i = 0; i < n; i++) {
                s.putShort(pos + i * 2, c.pal[i]);
            }
            s.putLong(base, c.seq); // done
            s.putLong(16, c.seq);
            s.putInt(24, slot);
            s.putLong(32, System.currentTimeMillis());
            written++;
        } catch (RuntimeException e) {
            Nookworks.LOGGER.warn("[vision] frame not written", e);
            dropped++;
        }
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!on) {
            return;
        }
        // the frame rate is not cut to 10 for want of real input after ten minutes: the bot's input is not the mouse's
        Minecraft.getInstance().getFramerateLimitTracker().onInputReceived();
        VisionSignal.poll();
    }
}

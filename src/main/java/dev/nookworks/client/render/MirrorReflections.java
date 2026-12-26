package dev.nookworks.client.render;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;

import dev.nookworks.Nookworks;
import dev.nookworks.decor.MirrorSight;
import dev.nookworks.decor.StandingMirrorBlockEntity;
import dev.nookworks.mixin.client.EntityRendererAccessor;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.FrameGraphSetupEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * What Standing Mirrors show. Each frame the nearest few mirrors in view (the glass facing the camera, near enough) are
 * given a picture each, as big as the screen: the world before the glass seen from the camera's place reflected through
 * it - the sky, the blocks round the mirror, the block entities among them, and the entities (the player looking in
 * too) - drawn before the world is, and the glass then shows its own part of that picture, pixel for pixel where it is
 * on the screen.
 *
 * <p>It is drawn from the camera reflected in the glass, turned the right way round so that faces are culled as they are
 * in the world (the picture comes out flipped left to right, and the glass reads it back so), with the near plane laid
 * on the glass, so nothing behind the mirror comes between. Only what is near the mirror is drawn: the blocks of the
 * sections within {@link #SECTION_RADIUS} of its own (from meshes of the mirrors' own, {@link MirrorScenes}), the
 * entities and block entities within {@link #ENTITY_REACH}; beyond that is the fog's colour. A mirror's picture is not
 * drawn in another mirror's (its glass there is the model's silver). Under an Iris shader pack the picture is drawn with
 * the game's own programs all the same ({@link IrisHooks}), and the glass over the pack's finished picture; what lights
 * the picture then is the pack's own light, measured from the pack on the glass itself ({@link MirrorLight}).
 */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class MirrorReflections {
    /** How many mirrors are drawn at once: the nearest. */
    static final int SLOTS = 2;
    /** The camera within this many blocks of a glass, for it to be drawn. */
    static final double REACH = 32;
    /** Sections round the mirror's drawn in it, each way. */
    private static final int SECTION_RADIUS = 3;
    /** And up and down. */
    private static final int SECTION_HEIGHT = 2;
    /** Entities and block entities within this many blocks of the glass are drawn in it. */
    private static final double ENTITY_REACH = 24;

    /**
     * The glass as the game draws a block: fogged by the world's fog between the eye and it (MIRROR_FOG), as the frame
     * beside it is - from under water, the water's (the user, 2026-11-12: seen from under water the glass was a flat
     * navy, its picture drawn in the water's fog though it stands in the air, and stood out clear at any distance).
     */
    public static final RenderPipeline GLASS = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withLocation(Nookworks.id("pipeline/mirror_glass"))
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withBindGroupLayout(BindGroupLayouts.FOG)
            .withShaderDefine("MIRROR_FOG")
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withVertexShader(Nookworks.id("core/mirror_glass"))
            .withFragmentShader(Nookworks.id("core/mirror_glass"))
            .withVertexBinding(0, DefaultVertexFormat.POSITION)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withDepthStencilState(DepthStencilState.DEFAULT)
            .build();

    /**
     * The glass under an Iris shader pack, drawn over the pack's finished picture: as {@link #GLASS}, tested against the
     * world's depth (which Iris leaves the game's way round, reversed) but writing none.
     */
    public static final RenderPipeline GLASS_OVER_SHADERS = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withLocation(Nookworks.id("pipeline/mirror_glass_over_shaders"))
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withVertexShader(Nookworks.id("core/mirror_glass"))
            .withFragmentShader(Nookworks.id("core/mirror_glass"))
            .withVertexBinding(0, DefaultVertexFormat.POSITION)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
            .build();

    /** A glass to draw over the pack's picture this frame: where, and its slot's picture. */
    private record Over(BlockPos lower, Direction facing, int slot) {}

    private static final List<Over> overShaders = new ArrayList<>();
    private static @Nullable ProjectionMatrixBuffer overProjection;
    private static @Nullable ByteBufferBuilder overBytes;

    /** A mirror in view this frame, as its renderer saw it. */
    record Glass(BlockPos lower, Direction facing, double distance) {}

    private static final List<Glass> offered = new ArrayList<>();
    private static final Slot[] slots = new Slot[SLOTS];
    private static boolean chosen;

    private static @Nullable RenderBuffers buffers;
    private static @Nullable FeatureRenderDispatcher features;
    private static final SubmitNodeStorage submits = new SubmitNodeStorage();
    private static @Nullable FogRenderer fog;

    private MirrorReflections() {}

    @SubscribeEvent
    static void registerPipelines(RegisterRenderPipelinesEvent event) {
        // the glass is drawn with the world, and over the pack's picture, both onto the game's main picture and depth
        event.registerStaticPipeline(GLASS, RenderPassLayouts.COLOR_DEPTH);
        event.registerStaticPipeline(GLASS_OVER_SHADERS, RenderPassLayouts.COLOR_DEPTH);
        event.registerStaticPipeline(MirrorLight.READ, MirrorLight.LAYOUT);
        event.registerStaticPipeline(MirrorLight.START, MirrorLight.LAYOUT);
    }

    /** Where the glass's face is: the plane it reflects in, through its middle. */
    static Vec3 glassCentre(BlockPos lower, Direction facing) {
        return MirrorSight.glassCentre(lower, facing);
    }

    /** The glass's face, half a pixel in front of the block's middle (as the model has it). */
    static final float GLASS_OUT = MirrorSight.GLASS_OUT;

    /** A mirror's renderer, extracting it: it is in view, and may be drawn. */
    static void offer(BlockPos lower, Direction facing, Vec3 camera) {
        Vec3 centre = glassCentre(lower, facing);
        Vec3 normal = Vec3.atLowerCornerOf(facing.getUnitVec3i());
        double distance = camera.distanceTo(centre);
        if (camera.subtract(centre).dot(normal) > 0.01 && distance < REACH && offered.stream().noneMatch(glass -> glass.lower.equals(lower))
                && !veiledUnderAPack(lower, facing, camera)) {
            offered.add(new Glass(lower.immutable(), facing, distance));
        }
    }

    /**
     * Under a shader pack: whether water, glass or the like lies between the eye and this glass ({@link MirrorSight}).
     * The glass could not be painted behind them there, and the board the pack's light is measured on showed through
     * them; such a mirror is not drawn, and its silver shows. Without a pack the glass is drawn with the world, and the
     * water over it.
     */
    private static boolean veiledUnderAPack(BlockPos lower, Direction facing, Vec3 camera) {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && IrisHooks.shaderPackInUse()
                && MirrorSight.veiled(level, lower, facing, camera, MirrorReflections::drawnSeeThrough);
    }

    /**
     * A block a pack may draw in its see-through pass: one with a translucent texture (stained glass, ice, slime), and
     * plain glass and panes, which the game cuts out but packs draw as glass (Complementary does).
     */
    private static boolean drawnSeeThrough(BlockState state) {
        return state.is(Tags.BlockItems.GLASS_BLOCKS.block()) || state.is(Tags.BlockItems.GLASS_PANES.block())
                || Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state).hasMaterialFlag(BakedQuad.FLAG_TRANSLUCENT);
    }

    /** A mirror's picture this frame, for its glass: the render type that reads it where it is on the screen, and its slot. */
    record Reflection(RenderType type, int slot) {}

    /**
     * The picture a mirror's glass shows this frame, or null if it is not drawn (its silver shows). Asked first, the
     * nearest mirrors offered are given their pictures, made ready for the screen's size.
     */
    static @Nullable Reflection glass(BlockPos lower) {
        var target = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        if (target.width <= 0 || target.height <= 0 || !IrisHooks.mirrorsDrawable()) {
            return null;
        }
        if (!chosen) {
            chosen = true;
            offered.sort(Comparator.comparingDouble(Glass::distance));
            for (int i = 0; i < SLOTS; i++) {
                if (i < offered.size()) {
                    if (slots[i] == null) {
                        slots[i] = new Slot(i);
                    }
                    slots[i].glass = offered.get(i);
                    slots[i].fit(target.width, target.height);
                } else if (slots[i] != null) {
                    slots[i].glass = null;
                }
            }
        }
        for (Slot slot : slots) {
            if (slot != null && slot.glass != null && slot.glass.lower.equals(lower)) {
                return new Reflection(slot.type, slot.index);
            }
        }
        return null;
    }

    /** Before the world is drawn: each chosen mirror's picture. */
    @SubscribeEvent
    static void onFrameGraph(FrameGraphSetupEvent event) {
        for (Slot slot : slots) {
            if (slot != null && slot.glass != null) {
                IrisHooks.vanilla(() -> draw(slot, event.getCameraState()));
            }
        }
    }

    /** Under a shader pack: this glass is drawn over the pack's picture, once the world is ({@link #onAfterLevel}). */
    static void overShaders(BlockPos lower, Direction facing, int slot) {
        overShaders.add(new Over(lower.immutable(), facing, slot));
    }

    /**
     * The world drawn, and the pack's picture of it finished: the glasses left for it, over it, each reading its own
     * picture where it is on the screen. The world's depth hides them where something stands before the glass.
     */
    @SubscribeEvent
    static void onAfterLevel(RenderLevelStageEvent.AfterLevel event) {
        if (overShaders.isEmpty()) {
            return;
        }
        CameraRenderState camera = event.getLevelRenderState().cameraRenderState;
        IrisHooks.vanilla(() -> drawOverShaders(camera));
        overShaders.clear();
    }

    /**
     * On positions relative to the camera: the glass's face of the mirror at {@code lower}, {@link StandingMirrorRenderer#OUT}
     * before its middle, brought {@code out} before it, where it is on the screen ({@link MirrorSight#nearer}).
     */
    static Matrix4f nearer(CameraRenderState camera, BlockPos lower, Direction facing, float out) {
        // the eye itself, which the view's shaking moves off the camera's place while walking or hurt
        Vector3f eye = view(camera).invert().getTranslation(new Vector3f());
        double before = (camera.pos.x + eye.x - lower.getX() - 0.5) * facing.getStepX() + (camera.pos.z + eye.z - lower.getZ() - 0.5) * facing.getStepZ();
        return MirrorSight.nearer(eye, before, StandingMirrorRenderer.OUT, out);
    }

    private static void drawOverShaders(CameraRenderState camera) {
        if (overBytes == null) {
            overProjection = new ProjectionMatrixBuffer("Nookworks mirror glass over shaders");
            overBytes = new ByteBufferBuilder(SLOTS * 4 * DefaultVertexFormat.POSITION.getVertexSize() * 4);
        }
        BufferBuilder builder = new BufferBuilder(overBytes, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION);
        PoseStack pose = new PoseStack();
        for (Over over : overShaders) {
            pose.pushPose();
            pose.mulPose(nearer(camera, over.lower, over.facing, StandingMirrorRenderer.OUT_OVER_SHADERS));
            pose.translate(over.lower.getX() - camera.pos.x, over.lower.getY() - camera.pos.y, over.lower.getZ() - camera.pos.z);
            StandingMirrorRenderer.faceOverShaders(pose.last(), builder, over.facing);
            pose.popPose();
        }
        GpuBuffer vertices;
        try (MeshData mesh = builder.buildOrThrow()) {
            vertices = RenderSystem.getDevice().createBuffer(() -> "Nookworks mirror glass over shaders", GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
        }
        var quads = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        GpuBuffer indices = quads.getBuffer(6 * overShaders.size());
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(overProjection.getBuffer(camera.projectionMatrix), ProjectionType.PERSPECTIVE);
        GpuBufferSlice transform = RenderSystem.getDynamicUniforms().writeTransform(view(camera));
        var main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        ClientLevel level = Minecraft.getInstance().level;
        if (MirrorLight.mode() == MirrorLight.Mode.ON && level != null) {
            // the pack's picture is finished and the glasses are not yet painted over it: each one's board is read, for
            // the pictures to come
            for (Over over : overShaders) {
                Slot slot = slots[over.slot];
                if (slot.light == null) {
                    slot.light = new MirrorLight.Table(slot.index);
                }
                MirrorLight.read(slot.light, main.getColorTextureView(), main.getDepthTextureView(), camera, over.lower, over.facing,
                        MirrorLight.shade(level.cardinalLighting()));
            }
        }
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Nookworks mirror glass over shaders",
                RenderPassLayouts.COLOR_DEPTH, main.getColorTextureView(), Optional.empty(), main.getDepthTextureView(), OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            pass.setPipeline(RenderSystem.getCompiledPipeline(GLASS_OVER_SHADERS, pass.activeSubpass()));
            pass.setUniform("DynamicTransforms", transform);
            pass.setVertexBuffer(0, vertices.slice());
            pass.setIndexBuffer(indices, quads.type());
            for (int i = 0; i < overShaders.size(); i++) {
                Slot slot = slots[overShaders.get(i).slot];
                pass.setUniform("Sampler0", slot.target.getColorTextureView(), sampler);
                pass.drawIndexed(6, 1, 6 * i, 0, 0);
            }
        } finally {
            RenderSystem.restoreProjectionMatrix();
            vertices.close();
        }
    }

    /** Leaving the world: the mirrors' meshes of it go with it, and the pictures they were drawn into (r19). */
    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        MirrorScenes.forget();
        for (Slot slot : slots) {
            if (slot != null) {
                slot.release();
            }
        }
    }

    /** Sections no mirror wants are let go though none is drawn (one broken, or walked away from). */
    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        MirrorScenes.tick();
    }

    /** The frame done: the next one's mirrors are offered afresh. */
    @SubscribeEvent
    static void onFrameEnd(RenderFrameEvent.Post event) {
        MirrorScenes.frameDone();
        offered.clear();
        overShaders.clear();
        chosen = false;
        for (Slot slot : slots) {
            if (slot != null) {
                slot.glass = null;
            }
        }
        if (buffers != null) {
            buffers.endFrame();
        }
        if (fog != null) {
            fog.endFrame();
        }
    }

    private static void draw(Slot slot, CameraRenderState camera) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            return;
        }
        if (features == null) {
            buffers = new RenderBuffers(0);
            features = new FeatureRenderDispatcher(buffers, mc.getModelManager(), mc.getAtlasManager(), mc.font, mc.gameRenderer.gameRenderState());
            fog = new FogRenderer();
        }
        Glass glass = slot.glass;
        Vec3 cam = camera.pos;
        Vec3 centre = glassCentre(glass.lower, glass.facing);
        Vector3f n = new Vector3f(glass.facing.getStepX(), 0, glass.facing.getStepZ());
        Vector3f o = new Vector3f((float) (centre.x - cam.x), (float) (centre.y - cam.y), (float) (centre.z - cam.z));
        float d = n.dot(o);
        // the reflection through the glass, on positions relative to the camera: p - 2 ((p - o) . n) n
        Matrix4f reflect = new Matrix4f(
                1 - 2 * n.x * n.x, -2 * n.x * n.y, -2 * n.x * n.z, 0,
                -2 * n.y * n.x, 1 - 2 * n.y * n.y, -2 * n.y * n.z, 0,
                -2 * n.z * n.x, -2 * n.z * n.y, 1 - 2 * n.z * n.z, 0,
                2 * d * n.x, 2 * d * n.y, 2 * d * n.z, 1);
        // seen from there and turned the right way round (flipped left to right; the glass reads it back so), shaken as the
        // view is while walking or hurt, or the picture would slide about in the glass
        Matrix4f view = new Matrix4f().scale(-1, 1, 1).mul(view(camera)).mul(reflect);
        // the glass as the near plane: what is behind it (n . p < d) is not drawn
        Vector4f plane = new Vector4f(n.x, n.y, n.z, -d + 0.002F);
        new Matrix4f(view).invert().transpose().transform(plane);
        // the game's depth runs reversed (the near plane at 1); under an Iris shader pack too, as this is drawn (IrisHooks)
        Matrix4f projection = oblique(new Matrix4f(camera.projectionMatrix), plane,
                RenderSystem.getDevice().getDeviceInfo().isZZeroToOne());
        if (projection == null) {
            return;
        }

        // the blocks: the sections before the glass, in meshes of the mirrors' own
        SectionPos at = SectionPos.of(glass.lower);
        Vec3 normal = new Vec3(n.x, n.y, n.z);
        List<SectionPos> wanted = new ArrayList<>();
        for (int dx = -SECTION_RADIUS; dx <= SECTION_RADIUS; dx++) {
            for (int dy = -SECTION_HEIGHT; dy <= SECTION_HEIGHT; dy++) {
                for (int dz = -SECTION_RADIUS; dz <= SECTION_RADIUS; dz++) {
                    SectionPos section = at.offset(dx, dy, dz);
                    if (inFront(new AABB(section.minBlockX(), section.minBlockY(), section.minBlockZ(), section.maxBlockX() + 1,
                            section.maxBlockY() + 1, section.maxBlockZ() + 1), centre, normal)
                            && level.getChunkSource().getChunk(section.x(), section.z(), false) != null) {
                        wanted.add(section);
                    }
                }
            }
        }
        Vec3 eye = cam.subtract(normal.scale(2 * normal.dot(cam.subtract(centre)))); // the camera reflected
        MirrorSight.Window window = window(glass, camera.projectionMatrix, view, cam);
        ChunkSectionsToRender chunks = MirrorScenes.prepare(level, wanted, section -> window == null || window.shows(new AABB(section.minBlockX(),
                section.minBlockY(), section.minBlockZ(), section.maxBlockX() + 1, section.maxBlockY() + 1, section.maxBlockZ() + 1).inflate(1)),
                new Vector3d(eye.x, eye.y, eye.z), view);

        // the entities and block entities before the glass
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        PoseStack pose = new PoseStack();
        AABB near = new AABB(centre, centre).inflate(ENTITY_REACH);
        EntityRenderDispatcher entities = mc.getEntityRenderDispatcher();
        for (Entity entity : level.getEntities((Entity) null, near, e -> true)) {
            if (normal.dot(entity.position().subtract(centre)) < -0.5) {
                continue; // behind the mirror
            }
            if (window != null && !shows(window, entities.getRenderer(entity), entity, partial)) {
                continue; // not in the glass
            }
            EntityRenderState state = entities.extractEntity(entity, partial);
            state.nameTag = null; // it would face the camera, not the glass, and read backwards
            state.scoreText = null; // (a server's score under the name, drawn by itself)
            if (state instanceof PunchingBagModel.State bag) {
                bag.numbers.clear(); // so would the damage written beside it
            }
            entities.submit(state, camera, state.x - cam.x, state.y - cam.y, state.z - cam.z, pose, submits);
        }
        BlockEntityRenderDispatcher blockEntities = mc.getBlockEntityRenderDispatcher();
        int reach = (int) Math.ceil(ENTITY_REACH);
        for (int cx = SectionPos.blockToSectionCoord(centre.x - reach); cx <= SectionPos.blockToSectionCoord(centre.x + reach); cx++) {
            for (int cz = SectionPos.blockToSectionCoord(centre.z - reach); cz <= SectionPos.blockToSectionCoord(centre.z + reach); cz++) {
                LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, false);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    BlockPos pos = blockEntity.getBlockPos();
                    if (blockEntity instanceof StandingMirrorBlockEntity || !near.contains(Vec3.atCenterOf(pos))
                            || normal.dot(Vec3.atCenterOf(pos).subtract(centre)) < -0.5) {
                        continue;
                    }
                    var renderer = blockEntities.getRenderer(blockEntity);
                    if (renderer == null) {
                        continue;
                    }
                    BlockEntityRenderState state = seen(renderer, blockEntity, partial, cam, window);
                    if (state != null) {
                        pose.pushPose();
                        pose.translate(pos.getX() - cam.x, pos.getY() - cam.y, pos.getZ() - cam.z);
                        blockEntities.submit(state, pose, submits, camera);
                        pose.popPose();
                    }
                }
            }
        }

        // and all of it into the slot's picture: the fog's colour, the sky as the reflected camera sees it, the rest - in
        // the fog of where the glass looks out, not of where the eye is (from under water, a mirror in the air)
        FogType seen = fogTypeAt(level, glass.lower.relative(glass.facing));
        FogData pictureFog = seen == camera.fogType ? camera.fogData : fogFor(seen, level, mc);
        TextureTarget target = slot.target;
        Vector4f fogColour = pictureFog.color;
        RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(target.getColorTexture(),
                new Vector4f(fogColour.x, fogColour.y, fogColour.z, 1.0F), target.getDepthTexture(), 0.0);
        GpuBufferSlice fogBefore = RenderSystem.getShaderFog();
        RenderSystem.backupProjectionMatrix();
        fog.updateBuffer(pictureFog);
        GpuBufferSlice worldFog = fog.getBuffer(FogRenderer.FogMode.WORLD);
        var modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        SkyRenderState sky = mc.gameRenderer.gameRenderState().levelRenderState.skyRenderState;
        if (sky.skybox != DimensionType.Skybox.NONE && seen != FogType.POWDER_SNOW && seen != FogType.LAVA
                && !camera.entityRenderState.doesMobEffectBlockSky) {
            // the sky only turns: the reflection's turn without its shift, and the camera's own frustum; in a pass of its
            // own, as 26.3's sky renderer drew it (26.4's draws into the pass it is given)
            modelView.set(new Matrix4f(view).setTranslation(0, 0, 0));
            RenderSystem.setProjectionMatrix(slot.projection.getBuffer(camera.projectionMatrix), ProjectionType.PERSPECTIVE);
            RenderSystem.setShaderFog(worldFog);
            slot.sky.prepare(sky);
            try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Nookworks mirror sky",
                    slot.layout, target.getColorTextureView(), Optional.empty(), target.getDepthTextureView(), OptionalDouble.empty())) {
                RenderSystem.bindDefaultUniforms(pass);
                slot.sky.render(sky, pass, fogColour);
            }
        }
        // under a shader pack, lit as the pack lights: by the table measured from it, once there is one (MirrorLight)
        boolean lit = IrisHooks.shaderPackInUse() && MirrorLight.mode() == MirrorLight.Mode.ON && slot.light != null && slot.light.measured;
        RenderSystem.setProjectionMatrix(slot.skyless.getBuffer(projection), ProjectionType.PERSPECTIVE);
        RenderSystem.setShaderFog(worldFog);
        modelView.set(view);
        mc.gameRenderer.lighting().setupFor(Lighting.Entry.LEVEL);
        GpuTextureView atlas = mc.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).textureView();
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        MirrorLight.use(lit ? slot.light.view : null);
        try (FeatureRenderDispatcher.PreparedFrame frame = features.prepareFrame(submits)) {
            // the water kept out of a boat (26.4 masks it by a picture of the boats' insides, which the water's draw reads)
            boolean waterMask = frame.hasAnyWaterMask();
            if (waterMask) {
                RenderSystem.getDevice().createCommandEncoder().clearColorTexture(slot.waterMask.getColorTexture(), new Vector4f(-1.0F));
                try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Nookworks mirror water mask",
                        RenderPassLayouts.WATER_MASK, slot.waterMask.getColorTextureView())) {
                    RenderSystem.bindDefaultUniforms(pass);
                    frame.executeWaterMask(pass);
                }
            }
            try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Nookworks mirror",
                    slot.layout, target.getColorTextureView(), Optional.empty(), target.getDepthTextureView(), OptionalDouble.empty())) {
                RenderSystem.bindDefaultUniforms(pass);
                if (waterMask) {
                    pass.setUniform("WaterMaskSampler", slot.waterMask.getColorTextureView(),
                            RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                }
                // the blocks fogged the classic way (no sky blended in, as 26.4's improved fog has it), no wireframe
                chunks.renderGroup(ChunkSectionLayerGroup.OPAQUE, pass, sampler, atlas, null, false, waterMask);
                frame.executeSolid(pass);
                chunks.renderGroup(ChunkSectionLayerGroup.TRANSLUCENT, pass, sampler, atlas, null, false, waterMask);
                frame.executeTranslucent(pass);
                frame.executeTranslucentAfterTerrain(pass);
            }
        } finally {
            MirrorLight.use(null);
            modelView.popMatrix();
            RenderSystem.restoreProjectionMatrix();
            if (fogBefore != null) {
                RenderSystem.setShaderFog(fogBefore);
            }
        }
    }

    /**
     * What {@code glass} can show this frame: from the very eye its picture is drawn for - the camera's reflected, the
     * shaking of the view with it - which is the one point the two matrices bring to nothing.
     */
    private static MirrorSight.@Nullable Window window(Glass glass, Matrix4fc projection, Matrix4fc view, Vec3 cam) {
        Vector4f eye = new Matrix4f(projection).mul(view).invert().transform(new Vector4f(0, 0, 1, 0));
        Vec3 at = cam.add(eye.x / eye.w, eye.y / eye.w, eye.z / eye.w);
        return Double.isFinite(at.x) && Double.isFinite(at.y) && Double.isFinite(at.z) ? MirrorSight.window(glass.lower, glass.facing, at) : null;
    }

    /**
     * Whether {@code window} shows any of {@code entity}, as its renderer's own shouldRender works it out - which is not
     * asked: Sodium (in the series' pack) answers it first by what the player's own screen shows, and a mirror showed no
     * animal, player or armor stand behind them. One on a lead, or whose renderer has a rule of its own (a Guardian's
     * beam reaches far beyond it), is always drawn.
     */
    private static boolean shows(MirrorSight.Window window, EntityRenderer<?, ?> renderer, Entity entity, float partial) {
        EntityRendererAccessor asked = (EntityRendererAccessor) renderer;
        if (OWN_RULE.get(renderer.getClass()) || !asked.nookworks$affectedByCulling(entity)
                || entity instanceof Leashable leashed && leashed.getLeashHolder() != null) {
            return true;
        }
        AABB box = asked.nookworks$boxForCulling(entity, partial).inflate(0.5);
        return box.hasNaN() || box.isInfinite() || window.shows(box);
    }

    /** Whether a renderer says by a rule of its own when it is drawn. */
    private static final ClassValue<Boolean> OWN_RULE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> renderer) {
            try {
                return renderer.getMethod("shouldRender", Entity.class, Frustum.class, double.class, double.class, double.class, float.class)
                        .getDeclaringClass() != EntityRenderer.class;
            } catch (NoSuchMethodException e) {
                return true;
            }
        }
    };

    /**
     * What {@code renderer} draws of {@code blockEntity}, {@code null} for nothing: asked of the renderer itself, as the
     * dispatcher asks it. Asked of the dispatcher, Entity Culling (in the series' pack) left out whatever was not on the
     * player's own screen, so a mirror showed no chest behind them.
     */
    private static <E extends BlockEntity, S extends BlockEntityRenderState> @Nullable S seen(BlockEntityRenderer<E, S> renderer,
            E blockEntity, float partial, Vec3 cam, MirrorSight.@Nullable Window window) {
        if (window != null && !renderer.shouldRenderOffScreen()) {
            AABB box = renderer.getRenderBoundingBox(blockEntity);
            if (!box.isInfinite() && !window.shows(box.inflate(0.5))) {
                return null; // not in the glass
            }
        }
        if (!blockEntity.hasLevel() || !blockEntity.getType().isValid(blockEntity.getBlockState()) || !renderer.shouldRender(blockEntity, cam)) {
            return null;
        }
        S state = renderer.createRenderState();
        renderer.extractRenderState(blockEntity, state, partial, cam, null);
        return state;
    }

    /** The fog of a place: the water's in water, lava's in lava, the air's anywhere else. */
    static FogType fogTypeAt(ClientLevel level, BlockPos pos) {
        var fluid = level.getFluidState(pos);
        return fluid.is(net.minecraft.tags.FluidTags.WATER) ? FogType.WATER
                : fluid.is(net.minecraft.tags.FluidTags.LAVA) ? FogType.LAVA : FogType.ATMOSPHERIC;
    }

    /**
     * The fog the camera would have, were it in {@code type} where it is: its colour and distances worked out as the
     * game works out its own (FogRenderer#setupFog), from the environment for that place - the air's, the water's - so a
     * mirror in the air seen from under water shows the air's sky and distance, and one in water the water's.
     */
    static FogData fogFor(FogType type, ClientLevel level, Minecraft mc) {
        net.minecraft.client.Camera real = mc.gameRenderer.mainCamera();
        int chunks = mc.options.getEffectiveRenderDistance();
        float blocks = chunks * 16;
        var tracker = mc.getDeltaTracker();
        var environment = type == FogType.WATER ? new net.minecraft.client.renderer.fog.environment.WaterFogEnvironment()
                : type == FogType.LAVA ? new net.minecraft.client.renderer.fog.environment.LavaFogEnvironment()
                : new net.minecraft.client.renderer.fog.environment.AtmosphericFogEnvironment();
        FogData data = new FogData();
        var colour = environment.getBaseColor(level, real, chunks, tracker.getGameTimeDeltaPartialTick(false));
        data.color.set(colour.x(), colour.y(), colour.z(), 1.0F);
        environment.setupFog(data, real, level, blocks, tracker);
        float span = Math.clamp(blocks / 10.0F, 4.0F, 64.0F);
        data.renderDistanceStart = blocks - span;
        data.renderDistanceEnd = blocks;
        return data;
    }

    /**
     * What is before the projection as the world is drawn this frame, on positions relative to the camera: turned as the
     * camera looks, and shaken. The game keeps the shaking with the projection, and its camera's matrix is the turning
     * alone; under a shader pack Iris puts the shaking into that matrix (its MixinModelViewBobbing), and shaken a second
     * time here the glass left its frame at every step, the light's board showing beside it (2026-12-15).
     */
    static Matrix4f view(CameraRenderState camera) {
        Matrix4f view = new Matrix4f(camera.viewRotationMatrix);
        if (IrisHooks.shaderPackInUse()
                && !view.equals(new Matrix4f().rotation(camera.orientation.conjugate(new Quaternionf())), 1.0E-5F)) {
            return view; // more than the turning: shaken already
        }
        return bob(camera).mul(view);
    }

    /**
     * How the view is shaken this frame, as the game shakes it (GameRenderer's bobHurt and bobView, put before the
     * projection): tilted while hurt or dying, bobbed while walking if the options say so.
     */
    private static Matrix4f bob(CameraRenderState camera) {
        PoseStack pose = new PoseStack();
        var entity = camera.entityRenderState;
        var options = Minecraft.getInstance().gameRenderer.gameRenderState().optionsRenderState;
        if (entity.isLiving) {
            if (entity.isDeadOrDying) {
                pose.rotateDegrees(Axis.ZP, 40.0F - 8000.0F / (Math.min(entity.deathTime, 20.0F) + 200.0F));
            }
            if (entity.hurtTime >= 0.0F && !entity.preventFlinch) {
                float hurt = entity.hurtTime / entity.hurtDuration;
                hurt = Mth.sin(hurt * hurt * hurt * hurt * Mth.PI);
                pose.rotateDegrees(Axis.YP, -entity.hurtDir);
                pose.rotateDegrees(Axis.ZP, (float) (-hurt * 14.0 * options.damageTiltStrength));
                pose.rotateDegrees(Axis.YP, entity.hurtDir);
            }
        }
        if (options.bobView && entity.isPlayer) {
            float walked = entity.backwardsInterpolatedWalkDistance * Mth.PI;
            pose.translate(Mth.sin(walked) * entity.bob * 0.5F, -Math.abs(Mth.cos(walked) * entity.bob), 0.0F);
            pose.rotateDegrees(Axis.ZP, Mth.sin(walked) * entity.bob * 3.0F);
            pose.rotateDegrees(Axis.XP, Math.abs(Mth.cos(walked - 0.2F) * entity.bob) * 5.0F);
        }
        return new Matrix4f(pose.last().pose());
    }

    /** Whether any of the box is on the glass's front side. */
    private static boolean inFront(AABB box, Vec3 centre, Vec3 normal) {
        double reach = Math.abs(normal.x) * box.getXsize() / 2 + Math.abs(normal.z) * box.getZsize() / 2;
        return normal.dot(box.getCenter().subtract(centre)) + reach > 0;
    }

    /**
     * {@code projection} with its near plane moved onto {@code plane} (in view space, the side to be drawn positive), its
     * far plane tilted to keep the frustum's far corner (E. Lengyel's oblique near-plane clipping); null if the plane is
     * not in view. The projection is the game's: reversed depth, the near plane at 1.
     */
    static @Nullable Matrix4f oblique(Matrix4f projection, Vector4f plane, boolean zZeroToOne) {
        // the frustum's corner farthest out along the plane, in view space
        Vector4f clipPlane = new Vector4f(plane);
        new Matrix4f(projection).invert().transpose().transform(clipPlane);
        Vector4f corner = new Vector4f(Math.signum(clipPlane.x), Math.signum(clipPlane.y), zZeroToOne ? 0 : -1, 1);
        new Matrix4f(projection).invert().transform(corner);
        Vector4f w = new Vector4f(projection.m03(), projection.m13(), projection.m23(), projection.m33());
        float along = plane.dot(corner);
        if (along <= 1e-6F) {
            return null;
        }
        float k = (zZeroToOne ? 1 : 2) * w.dot(corner) / along;
        // the depth row becomes w - k C: near (w - z >= 0) is then the plane, far keeps the corner
        projection.m02(w.x - k * plane.x);
        projection.m12(w.y - k * plane.y);
        projection.m22(w.z - k * plane.z);
        projection.m32(w.w - k * plane.w);
        return projection;
    }

    /** A picture a mirror is drawn into, and the render type its glass reads it with. */
    private static final class Slot {
        final Identifier id;
        final int index;
        final RenderType type;
        /** The camera's own projection, for the sky; and the one with its near plane on the glass, for the rest. */
        final ProjectionMatrixBuffer projection;
        final ProjectionMatrixBuffer skyless;
        final Picture picture = new Picture();
        @Nullable Glass glass;
        @Nullable TextureTarget target;
        /** How the target's picture and depth are laid out, for the passes drawing into it. */
        @Nullable RenderPassLayout layout;
        /** Where boats keep the water out, as deep as their insides are (the target's size; 26.4's water mask). */
        @Nullable TextureTarget waterMask;
        @Nullable SkyRenderer sky;
        /** Under a shader pack: the pack's light as measured at this slot's glass. */
        MirrorLight.@Nullable Table light;
        /** The resources {@link #sky} was made from, by the models baked of them. */
        private @Nullable Object skyOf;

        Slot(int index) {
            this.index = index;
            this.id = Nookworks.id("mirror/" + index);
            this.projection = new ProjectionMatrixBuffer("Nookworks mirror sky " + index);
            this.skyless = new ProjectionMatrixBuffer("Nookworks mirror " + index);
            this.type = RenderType.create("nookworks_mirror_glass_" + index, RenderSetup.nonOitBuilder(GLASS)
                    .withTexture("Sampler0", this.id, () -> RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR))
                    .createRenderSetup());
            // lent to the texture manager, which never closes it (and has nothing of it to dump)
            Minecraft.getInstance().getTextureManager().registerProvider(this.id, new ExternalTextureProvider(this.picture, (id, dir) -> {}));
        }

        /** As big as the screen: made again if it is not. */
        void fit(int width, int height) {
            Minecraft mc = Minecraft.getInstance();
            // the sun's and moon's places in their atlas are read as a sky is made: made again when the resources are
            // (another pack's sun showed the wrong part of the picture until the world was left), as the game makes its
            // own - asked before the size, which an F3+T alone leaves as it was
            Object resources = mc.getModelManager().getBlockStateModelSet();
            if (this.sky != null && this.skyOf != null && this.skyOf != resources) {
                this.sky.close();
                this.sky = new SkyRenderer(mc.getTextureManager(), mc.getAtlasManager());
            }
            this.skyOf = resources;
            if (this.target != null && this.target.width == width && this.target.height == height) {
                return;
            }
            if (this.target == null) {
                GpuFormat depthFormat = mc.gameRenderer.mainRenderTarget().getDepthTexture().getFormat();
                this.target = new TextureTarget("Nookworks mirror", width, height, GpuFormat.RGBA8_UNORM, depthFormat);
                this.layout = RenderPassLayout.simple("Nookworks mirror", GpuFormat.RGBA8_UNORM, depthFormat);
                this.waterMask = new TextureTarget("Nookworks mirror water mask", width, height, GpuFormat.R32_FLOAT, null);
                this.sky = new SkyRenderer(mc.getTextureManager(), mc.getAtlasManager());
            } else {
                this.target.resize(width, height);
                this.waterMask.resize(width, height);
            }
            this.picture.show(this.target.getColorTextureView());
        }

        /** Its picture and sky let go; made again the next time a mirror is drawn into it. */
        void release() {
            if (this.target != null) {
                this.picture.show(null);
                this.target.destroyBuffers();
                this.target = null;
                this.layout = null;
                this.waterMask.destroyBuffers();
                this.waterMask = null;
            }
            if (this.sky != null) {
                this.sky.close();
                this.sky = null;
            }
            if (this.light != null) {
                this.light.close();
                this.light = null;
            }
        }
    }

    /** A slot's picture as the texture manager has it: the slot owns it, and nothing else closes it. */
    private static final class Picture implements TextureHandle {
        /** 26.3's AbstractTexture's own sampler, which this picture had there. */
        private static final GpuSampler SAMPLER = RenderSystem.getSamplerCache()
                .getSampler(AddressMode.REPEAT, AddressMode.REPEAT, FilterMode.NEAREST, FilterMode.LINEAR, false);
        private @Nullable GpuTextureView view;

        void show(@Nullable GpuTextureView view) {
            this.view = view;
        }

        @Override
        public GpuTextureView textureView() {
            if (this.view == null) {
                throw new IllegalStateException("Texture view does not exist, can't get it before something initializes it");
            }
            return this.view;
        }

        @Override
        public GpuSampler sampler() {
            return SAMPLER;
        }
    }
}

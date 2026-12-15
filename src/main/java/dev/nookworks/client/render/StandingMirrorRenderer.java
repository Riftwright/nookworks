package dev.nookworks.client.render;

import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import dev.nookworks.decor.ChevalMirrorBlock;
import dev.nookworks.decor.StandingMirrorBlockEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A Standing Mirror's glass, over the model's silver: what is before it, from {@link MirrorReflections}, while it is one
 * of the few near enough to be drawn; otherwise the silver shows. Under an Iris shader pack it is drawn over the pack's
 * finished picture instead, so the pack neither lights nor blooms it; beneath it, for the pack to light, goes the board
 * the pack's light is measured on ({@link MirrorLight}).
 */
public class StandingMirrorRenderer implements BlockEntityRenderer<StandingMirrorBlockEntity, StandingMirrorRenderer.State> {
    /** The glass in the two blocks' picture, as the model has it: columns and rows, ends exclusive. */
    static final int LEFT = 3;
    static final int RIGHT = 13;
    static final int TOP = 3;
    static final int BOTTOM = 29;
    /** A little in front of the model's glass. */
    static final float OUT = MirrorReflections.GLASS_OUT + 0.002F;
    /**
     * Over a pack's picture, further out: before the board the pack's light is measured on (MirrorLight). Both are brought
     * there along the lines to the eye, so they are on the screen where the glass is ({@link MirrorReflections#nearer}).
     */
    static final float OUT_OVER_SHADERS = MirrorReflections.GLASS_OUT + 0.016F;

    public StandingMirrorRenderer(BlockEntityRendererProvider.Context context) {
    }

    public static final class State extends BlockEntityRenderState {
        Direction facing = Direction.NORTH;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(StandingMirrorBlockEntity mirror, State state, float partialTicks, Vec3 camera,
            ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(mirror, state, partialTicks, camera, breakProgress);
        var block = mirror.getBlockState();
        state.facing = block.hasProperty(ChevalMirrorBlock.FACING) ? block.getValue(ChevalMirrorBlock.FACING) : Direction.NORTH;
        MirrorReflections.offer(mirror.getBlockPos(), state.facing, camera);
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (IrisHooks.shadowPass()) {
            return; // the frame casts the shadow; the glass is drawn in the view only
        }
        MirrorReflections.Reflection glass = MirrorReflections.glass(state.blockPos);
        if (glass == null) {
            return;
        }
        if (IrisHooks.shaderPackInUse()) {
            if (MirrorLight.mode() != MirrorLight.Mode.OFF) {
                // for the pack to light: read where the glass is once its picture is finished, then painted over
                pose.pushPose();
                Matrix4f at = pose.last().pose(); // from the mirror's block to the camera
                MirrorReflections.nearer(camera, state.blockPos, state.facing, MirrorLight.OUT).mul(at, at);
                collector.submitCustomGeometry(pose, MirrorLight.BOARD, (p, buffer) -> MirrorLight.board(p, buffer, state.facing));
                pose.popPose();
            }
            if (MirrorLight.mode() != MirrorLight.Mode.SHOW) {
                MirrorReflections.overShaders(state.blockPos, state.facing, glass.slot()); // drawn over the pack's picture, after it
            }
        } else {
            collector.submitCustomGeometry(pose, glass.type(), (p, buffer) -> PixelFaces.bare(p, buffer, state.facing, OUT, LEFT, RIGHT, TOP, BOTTOM));
        }
    }

    /**
     * The glass's face on {@code buffer} as drawn over a shader pack's picture: its four corners, for a mirror at
     * {@code pose}'s block facing {@code facing}; the pose brings it a little further out (BSL's depth lost it to the
     * model's glass beneath when seen from aside).
     */
    static void faceOverShaders(PoseStack.Pose pose, VertexConsumer buffer, Direction facing) {
        PixelFaces.bare(pose, buffer, facing, OUT, LEFT, RIGHT, TOP, BOTTOM);
    }

    /** Both halves: the glass stands two blocks high. */
    @Override
    public AABB getRenderBoundingBox(StandingMirrorBlockEntity mirror) {
        return new AABB(mirror.getBlockPos()).expandTowards(0, 1, 0);
    }
}

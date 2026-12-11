package dev.nookworks.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.nookworks.furniture.NewCushion;
import dev.nookworks.registry.ModRugs;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.object.cushion.CushionModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.CushionRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.decoration.Cushion;

/** A cushion in a colour vanilla lacks: vanilla's cushion model in its white cushion's texture, tinted (registry.ModRugs). */
public class NewCushionRenderer extends EntityRenderer<Cushion, NewCushionRenderer.State> {
    private static final Identifier WHITE = Identifier.withDefaultNamespace("textures/entity/cushion/white_cushion.png");
    private final CushionModel model;

    public static class State extends CushionRenderState {
        public int tint = -1;
    }

    public NewCushionRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.model = new CushionModel(context.bakeLayer(ModelLayers.CUSHION));
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(Cushion cushion, State state, float partialTicks) {
        super.extractRenderState(cushion, state, partialTicks);
        state.direction = Direction.fromYRot(cushion.getYRot());
        state.texture = WHITE;
        int shade = cushion instanceof NewCushion ours ? ours.shade() : 0;
        state.tint = 0xFF000000 | ModRugs.SHADES.get(shade).rgb();
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        poseStack.rotateDegrees(Axis.YP, 180.0F - state.direction.toYRot());
        poseStack.rotateDegrees(Axis.XP, 180.0F);
        poseStack.translate(0.0, -0.25, 0.0);
        collector.submitModel(model, state, poseStack, model.renderType(state.texture), state.lightCoords, OverlayTexture.NO_OVERLAY,
                state.tint, null, state.outlineColor);
        poseStack.popPose();
        super.submit(state, poseStack, collector, camera);
    }
}

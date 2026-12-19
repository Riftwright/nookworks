package dev.nookworks.client.carry;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import dev.nookworks.Nookworks;
import dev.nookworks.rope.ChestVehicles;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.AbstractBoatRenderer;
import net.minecraft.client.renderer.entity.AbstractMinecartRenderer;
import net.minecraft.client.renderer.entity.state.BoatRenderState;
import net.minecraft.client.renderer.entity.state.MinecartRenderState;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.entity.vehicle.boat.ChestRaft;
import net.neoforged.neoforge.client.renderstate.RegisterRenderStateModifiersEvent;

/**
 * The rope round a chest a boat or minecart carries, tied up ({@link ChestVehicles}): the wrap a Tied Load wears
 * ({@link RopeWrapRendering}), round the chest where the vehicle's model draws it - BoatModel's chest at the boat's
 * back, RaftModel's higher, the block a minecart carries. Called from the renderers (mixin/client/AbstractBoatRendererMixin,
 * AbstractMinecartRendererMixin) with their pose as they draw the chest.
 */
public final class ChestVehicleRendering {
    private ChestVehicleRendering() {}

    /** 0 for no wrap, 1 round a boat's chest, 2 round a raft's, 3 round a minecart's. */
    public static final ContextKey<Integer> WRAP = new ContextKey<>(Nookworks.id("tied_chest"));
    private static final int BOAT = 1;
    private static final int RAFT = 2;
    private static final int CART = 3;
    private static final float PX = 1 / 16F;

    /** Where the rope tied on to the chest ends (the bottom of its lowest length), in the world; none when none is. */
    public static final ContextKey<Float> ROPE_END = new ContextKey<>(Nookworks.id("tied_chest_rope"));

    public static void registerRenderState(RegisterRenderStateModifiersEvent event) {
        event.registerEntityModifier(AbstractBoatRenderer.class, (boat, state) -> {
            state.setRenderData(WRAP, ChestVehicles.isTied(boat) ? boat instanceof ChestRaft ? RAFT : BOAT : 0);
            state.setRenderData(ROPE_END, ChestVehicles.rope(boat).map(end -> (float) end.getY()).orElse(null));
        });
        event.registerEntityModifier(rawMinecartRenderer(), (cart, state) -> {
            state.setRenderData(WRAP, ChestVehicles.isTied(cart) ? CART : 0);
            state.setRenderData(ROPE_END, ChestVehicles.rope(cart).map(end -> (float) end.getY()).orElse(null));
        });
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Class<? extends net.minecraft.client.renderer.entity.EntityRenderer<? extends net.minecraft.world.entity.vehicle.minecart.AbstractMinecart, ? extends MinecartRenderState>> rawMinecartRenderer() {
        return (Class) AbstractMinecartRenderer.class;
    }

    /**
     * In the boat's model space (AbstractBoatRenderer#submit, as it draws the model: turned and flipped): the wrap round
     * its chest. Undone to the boat's own upright space, where BoatModel's chest stands 12 pixels square, from 3 under the
     * renderer's middle to 9 over, 2 to 14 back (RaftModel's 2.1 to 14.1 over).
     */
    public static void submitBoat(BoatRenderState state, PoseStack pose, SubmitNodeCollector collector) {
        int wrap = state.getRenderDataOrDefault(WRAP, 0);
        if (wrap != BOAT && wrap != RAFT) {
            return;
        }
        pose.pushPose();
        pose.rotateDegrees(Axis.YP, -90.0F);
        pose.scale(-1.0F, -1.0F, 1.0F);
        float y0 = wrap == RAFT ? 2.1F * PX : -3.0F * PX;
        RopeWrapRendering.submitAround(-6 * PX, y0, 2 * PX, 6 * PX, y0 + 12 * PX, 14 * PX, pose, collector, state.lightCoords);
        Float end = state.getRenderData(ROPE_END);
        if (end != null) {
            // up to the rope's end from the knot: the boat's own space stands 0.375 over where it is
            RopeWrapRendering.submitCord(0, 8 * PX, RopeWrapRendering.knotTop(y0 + 12 * PX), (float) (end - state.y - 0.375),
                    pose, collector, state.lightCoords);
        }
        pose.popPose();
    }

    /** In the space of the block a minecart carries (AbstractMinecartRenderer#submit): the wrap round its chest. */
    public static void submitCart(MinecartRenderState state, PoseStack pose, SubmitNodeCollector collector, int light) {
        if (state.getRenderDataOrDefault(WRAP, 0) != CART) {
            return;
        }
        RopeWrapRendering.submitAround(PX, 0, PX, 15 * PX, 14 * PX, 15 * PX, pose, collector, light);
        Float end = state.getRenderData(ROPE_END);
        if (end != null) {
            // up to the rope's end from the knot: the carried block's space stands 0.375 over the cart, drawn at 3/4
            RopeWrapRendering.submitCord(0.5F, 0.5F, RopeWrapRendering.knotTop(14 * PX), (float) ((end - state.y - 0.375) / 0.75),
                    pose, collector, light);
        }
    }
}

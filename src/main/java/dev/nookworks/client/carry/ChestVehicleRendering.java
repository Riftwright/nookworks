package dev.nookworks.client.carry;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import dev.nookworks.port.render.SubmitNodeCollector;
import dev.nookworks.rope.ChestVehicles;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;

/**
 * The rope round a chest a boat or minecart carries, tied up ({@link ChestVehicles}): the wrap a Tied Load wears
 * ({@link RopeWrapRendering}), round the chest where the vehicle's model draws it - ChestBoatModel's chest at the boat's
 * back, ChestRaftModel's higher, the block a minecart carries. Called from the renderers (mixin/client/BoatRendererMixin,
 * MinecartRendererMixin) with their pose as they draw the chest. PORT: 1.21.1's renderers draw from the entity itself, so
 * whether it is tied, and where its rope ends, is asked of it there (26.3 puts both on its render state).
 */
public final class ChestVehicleRendering {
    private ChestVehicleRendering() {}

    private static final float PX = 1 / 16F;

    /**
     * In the boat's model space (BoatRenderer#render, as it draws the model: turned and flipped): the wrap round its
     * chest. Undone to the boat's own upright space, where ChestBoatModel's chest stands 12 pixels square, from 3 under the
     * renderer's middle to 9 over, 2 to 14 back (ChestRaftModel's 2.1 to 14.1 over).
     */
    public static void drawBoat(Boat boat, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        if (!ChestVehicles.isTied(boat)) {
            return;
        }
        SubmitNodeCollector collector = new SubmitNodeCollector(buffers);
        pose.pushPose();
        dev.nookworks.port.render.Poses.rotateDegrees(pose, Axis.YP, -90.0F);
        pose.scale(-1.0F, -1.0F, 1.0F);
        float y0 = boat.getVariant().isRaft() ? 2.1F * PX : -3.0F * PX;
        RopeWrapRendering.submitAround(-6 * PX, y0, 2 * PX, 6 * PX, y0 + 12 * PX, 14 * PX, pose, collector, light);
        ChestVehicles.rope(boat).ifPresent(end ->
                // up to the rope's end from the knot: the boat's own space stands 0.375 over where it is
                RopeWrapRendering.submitCord(0, 8 * PX, RopeWrapRendering.knotTop(y0 + 12 * PX), (float) (end.getY() - y(boat, partialTick) - 0.375),
                        pose, collector, light));
        pose.popPose();
    }

    /** In the space of the block a minecart carries (MinecartRenderer#render): the wrap round its chest. */
    public static void drawCart(AbstractMinecart cart, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        if (!ChestVehicles.isTied(cart)) {
            return;
        }
        SubmitNodeCollector collector = new SubmitNodeCollector(buffers);
        RopeWrapRendering.submitAround(PX, 0, PX, 15 * PX, 14 * PX, 15 * PX, pose, collector, light);
        ChestVehicles.rope(cart).ifPresent(end ->
                // up to the rope's end from the knot: the carried block's space stands 0.375 over the cart, drawn at 3/4
                RopeWrapRendering.submitCord(0.5F, 0.5F, RopeWrapRendering.knotTop(14 * PX),
                        (float) ((end.getY() - y(cart, partialTick) - 0.375) / 0.75), pose, collector, light));
    }

    private static double y(Entity vehicle, float partialTick) {
        return Mth.lerp(partialTick, vehicle.yOld, vehicle.getY());
    }
}

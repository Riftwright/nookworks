package dev.nookworks.client.render;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import dev.nookworks.cooking.PlacedBowlsBlock;
import dev.nookworks.decor.SmallThingsBlock;
import dev.nookworks.decor.SmallThingsBlockEntity;
import dev.nookworks.port.render.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import dev.nookworks.port.render.ModelFeatureRenderer;
import dev.nookworks.port.render.ItemModelResolver;
import dev.nookworks.port.render.ItemStackRenderState;
import dev.nookworks.port.render.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Of small things standing mixed on a block, what their model ({@link SmallThingsModel}) does not draw: the flowers in the
 * vessels and bottles ({@link VaseRenderer}), the dishes in bowls, drawn as where they stand alone
 * ({@link PlacedBowlsRenderer}), and an add-on's thing drawn as its item's model.
 */
public class SmallThingsRenderer extends VaseRenderer<SmallThingsBlockEntity> {
    /** A bowl's own room, in pixels: it is alone in it. */
    private static final float ROOM = 7;
    /** A little turn to each, by its place, in degrees: things set down by hand do not stand like soldiers. */
    private static final float[] TWIST = {-6, 8, 5, -9};

    /** A thing drawn here: where it stands, a dish or its item's model, and its turn. */
    private record Thing(double x, double z, TableLots.@Nullable Lot dish, @Nullable ItemStackRenderState item, float twist) {}

    public static final class SetState extends State {
        Direction facing = Direction.SOUTH;
        final List<Thing> things = new ArrayList<>();
    }

    private final ItemModelResolver itemModels;

    public SmallThingsRenderer(BlockEntityRendererProvider.Context context) {
        super(dev.nookworks.port.render.ItemModelResolver.get());
        this.itemModels = dev.nookworks.port.render.ItemModelResolver.get();
    }

    @Override
    public State createRenderState() {
        return new SetState();
    }

    @Override
    public void extractRenderState(SmallThingsBlockEntity set, State state, float partialTicks, Vec3 camera,
            ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        super.extractRenderState(set, state, partialTicks, camera, breakProgress);
        SetState drawn = (SetState) state;
        drawn.things.clear();
        var block = set.getBlockState();
        drawn.facing = block.hasProperty(SmallThingsBlock.FACING) ? block.getValue(SmallThingsBlock.FACING) : Direction.SOUTH;
        List<SmallThingsBlockEntity.Shown> shown = set.shown();
        int seed = (int) set.getBlockPos().asLong();
        for (int place = 0; place < shown.size(); place++) {
            SmallThingsBlockEntity.Shown thing = shown.get(place);
            if (thing.look() != null) {
                continue;
            }
            if (thing.asItem()) {
                ItemStackRenderState item = new ItemStackRenderState();
                this.itemModels.updateForTopItem(item, thing.thing(), ItemDisplayContext.NONE, set.getLevel(), null, seed + place);
                drawn.things.add(new Thing(thing.x(), thing.z(), null, item, TWIST[place]));
            } else {
                drawn.things.add(new Thing(thing.x(), thing.z(), TableLots.lot(thing.thing(), 0, this.itemModels, set.getLevel(), seed + place),
                        null, TWIST[place]));
            }
        }
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        super.submit(state, pose, collector, camera);
        SetState drawn = (SetState) state;
        for (Thing thing : drawn.things) {
            pose.pushPose();
            pose.translate(thing.x() / 16, 0, thing.z() / 16);
            dev.nookworks.port.render.Poses.rotate(pose, Axis.YP.rotationDegrees(-drawn.facing.toYRot()));
            if (thing.dish() != null) {
                TableLots.draw(thing.dish(), PlacedBowlsBlock.SCALE, ROOM, ROOM, thing.twist(), false, state.lightCoords, pose, collector);
            } else if (thing.item() != null) {
                dev.nookworks.port.render.Poses.rotate(pose, Axis.YP.rotationDegrees(thing.twist()));
                pose.translate(0, 0.5F, 0);
                thing.item().submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            }
            pose.popPose();
        }
    }

    @Override
    protected double[][] spots(SmallThingsBlockEntity set) {
        return set.spots();
    }

    @Override
    protected double rim(SmallThingsBlockEntity set) {
        return 0;
    }

    @Override
    protected double rim(SmallThingsBlockEntity set, int place) {
        return set.rims()[place];
    }

    @Override
    protected ItemStack shown(SmallThingsBlockEntity set, int place) {
        return set.flower(place);
    }

    @Override
    protected float turn(SmallThingsBlockEntity set, int place) {
        return set.turn(place);
    }
}

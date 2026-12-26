package dev.nookworks.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import dev.nookworks.Nookworks;
import dev.nookworks.client.NookworksClientConfig;
import dev.nookworks.punchingbag.BagNumbers;
import dev.nookworks.punchingbag.PunchingBagEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.WingsLayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.Unit;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Quaternionf;

/** A Punching Bag set up: leaning as it was struck, with what it wears, and the damage in the air beside it. */
public class PunchingBagRenderer extends LivingEntityRenderer<PunchingBagEntity, PunchingBagModel.State, PunchingBagModel> {
    public static final ModelLayerLocation BAG = new ModelLayerLocation(Nookworks.id("punching_bag"), "main");
    public static final ModelLayerLocation FOOT = new ModelLayerLocation(Nookworks.id("punching_bag"), "foot");
    public static final ModelLayerLocation CHAIN = new ModelLayerLocation(Nookworks.id("punching_bag"), "chain");
    public static final ModelLayerLocation MOUNT = new ModelLayerLocation(Nookworks.id("punching_bag"), "mount");
    /** Where the straps meet over the bag, and how high over the ground its stand bends, in blocks. */
    private static final float RING = 35.0F / 16.0F;
    private static final float BEND = 3.0F / 16.0F;
    /** How much farther back its back is than a player's: an elytra hangs behind it. */
    private static final float BACK = 3.0F / 16.0F;
    /** From its middle to where a number beside it begins, past what it wears, and the widest number and more, in blocks. */
    private static final float BESIDE = 0.62F;
    private static final float WIDEST = 2.6F;
    /** A pixel of a number, in blocks. */
    private static final float PIXEL = 0.045F;

    private final Model.Simple foot;
    private final Model.Simple chain;
    private final Model.Simple mount;
    private final Font font;

    public PunchingBagRenderer(EntityRendererProvider.Context context) {
        super(context, new PunchingBagModel(context.bakeLayer(BAG)), 0.4F);
        this.foot = new Model.Simple(context.bakeLayer(FOOT), RenderTypes::entityCutout);
        this.chain = new Model.Simple(context.bakeLayer(CHAIN), RenderTypes::entityCutout);
        this.mount = new Model.Simple(context.bakeLayer(MOUNT), RenderTypes::entityCutout);
        this.font = context.getFont();
        this.addLayer(new HumanoidArmorLayer<>(this,
                ArmorModelSet.bake(ModelLayers.ZOMBIE_ARMOR, context.getModelSet(), PunchingBagModel::new), context.getEquipmentRenderer()));
        this.addLayer(new CustomHeadLayer<>(this, context.getModelSet(), context.getPlayerSkinRenderCache()));
        this.addLayer(new WingsLayer<PunchingBagModel.State, PunchingBagModel>(this, context.getModelSet(), context.getEquipmentRenderer()) {
            @Override
            public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, PunchingBagModel.State state, float yRot, float xRot) {
                poseStack.pushPose();
                poseStack.translate(0.0F, 0.0F, BACK);
                super.submit(poseStack, collector, light, state, yRot, xRot);
                poseStack.popPose();
            }
        });
    }

    @Override
    public Identifier getTextureLocation(PunchingBagModel.State state) {
        return state.leather.texture();
    }

    @Override
    public PunchingBagModel.State createRenderState() {
        return new PunchingBagModel.State();
    }

    /** The name it was given, for whoever looks at it, as a mob's. */
    @Override
    protected boolean shouldShowName(PunchingBagEntity bag, double distanceToCameraSq) {
        return super.shouldShowName(bag, distanceToCameraSq)
                && (bag.shouldShowName() || bag.hasCustomName() && bag == this.entityRenderDispatcher.crosshairPickEntity);
    }

    /** Its lean, on the longest chain above all, that chain and the numbers beside it go past the box it is struck in. */
    @Override
    protected AABB getBoundingBoxForCulling(PunchingBagEntity bag, float partialTicks) {
        return super.getBoundingBoxForCulling(bag, partialTicks).inflate(2.8, 3.0, 2.8);
    }

    @Override
    public void extractRenderState(PunchingBagEntity bag, PunchingBagModel.State state, float partialTicks) {
        super.extractRenderState(bag, state, partialTicks);
        HumanoidMobRenderer.extractHumanoidRenderState(bag, state, partialTicks, this.itemModelResolver);
        state.hasRedOverlay = false; // it is struck all day
        state.isUpsideDown = false; // whatever it is called: its foot and its chain would not turn over with it
        state.walkAnimationPos = 0.0F;
        state.walkAnimationSpeed = 0.0F;
        state.leather = bag.leather();
        state.hanging = bag.hanging();
        state.chain = bag.chain();
        state.leanX = bag.swing().x(partialTicks);
        state.leanZ = bag.swing().z(partialTicks);
        state.numbers.clear();
        if (NookworksClientConfig.PUNCHING_BAG_NUMBERS.get()) {
            for (BagNumbers.Shown number : bag.numbers().shown()) {
                state.numbers.add(new PunchingBagModel.Number(number, number.age() + partialTicks));
            }
        }
        if (!state.numbers.isEmpty()) {
            state.far = Math.min(4.0F, 1.0F + Math.max(0.0F, Mth.sqrt((float) state.distanceToCameraSq) - 12.0F) * 0.03F);
            state.roomLeft = this.room(bag, BESIDE + WIDEST * state.far);
            state.roomRight = this.room(bag, -BESIDE - WIDEST * state.far);
        }
    }

    /** How far it is to the nearest wall, no farther than {@code left} blocks to the left of it as it is looked at (less than nothing: to the right). */
    private float room(PunchingBagEntity bag, float left) {
        Camera camera = this.entityRenderDispatcher.camera;
        if (camera == null) {
            return Math.abs(left);
        }
        Vec3 from = bag.position().add(0.0, bag.getBbHeight() * 0.75, 0.0);
        Vec3 to = from.add(camera.leftVector().x() * left, 0.0, camera.leftVector().z() * left);
        return (float) bag.level().clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()))
                .getLocation().distanceTo(from);
    }

    /** Leaned the way it was pushed: on its stand about the spring, on its chain about the ceiling (the bag goes, the top stays). */
    private static void lean(PunchingBagModel.State state, PoseStack poseStack) {
        float lean = Mth.sqrt(state.leanX * state.leanX + state.leanZ * state.leanZ);
        if (lean > 0.01F) {
            float about = state.hanging ? state.boundingBoxHeight + state.chain : BEND;
            poseStack.translate(0.0F, about, 0.0F);
            poseStack.rotate(new Quaternionf().rotateAxis((state.hanging ? -lean : lean) * Mth.DEG_TO_RAD, state.leanZ / lean, 0.0F, -state.leanX / lean));
            poseStack.translate(0.0F, -about, 0.0F);
        }
    }

    @Override
    protected void setupRotations(PunchingBagModel.State state, PoseStack poseStack, float bodyRot, float scale) {
        lean(state, poseStack);
        super.setupRotations(state, poseStack, bodyRot, scale);
    }

    private static void part(Model.Simple part, PunchingBagModel.State state, PoseStack poseStack, SubmitNodeCollector collector) {
        collector.submitModel(part, Unit.INSTANCE, poseStack, state.leather.texture(), state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
    }

    @Override
    public void submit(PunchingBagModel.State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        super.submit(state, poseStack, collector, camera);
        if (!state.isInvisible) {
            poseStack.pushPose();
            if (state.hanging) {
                this.hangUp(state, poseStack, collector);
            } else {
                poseStack.rotateDegrees(Axis.YP, 180.0F - state.bodyRot);
                poseStack.scale(-1.0F, -1.0F, 1.0F);
                poseStack.translate(0.0F, -1.501F, 0.0F);
                part(this.foot, state, poseStack, collector);
            }
            poseStack.popPose();
        }
        for (PunchingBagModel.Number number : state.numbers) {
            this.number(number, state, poseStack, collector, camera);
        }
    }

    /** The chain, as long as it is, in whole pieces of half a block or near it, and what holds it under the ceiling. */
    private void hangUp(PunchingBagModel.State state, PoseStack poseStack, SubmitNodeCollector collector) {
        poseStack.pushPose();
        poseStack.translate(0.0F, state.boundingBoxHeight + state.chain, 0.0F);
        poseStack.scale(-1.0F, -1.0F, 1.0F);
        part(this.mount, state, poseStack, collector);
        poseStack.popPose();
        lean(state, poseStack);
        poseStack.rotateDegrees(Axis.YP, 180.0F - state.bodyRot);
        poseStack.scale(-1.0F, -1.0F, 1.0F);
        poseStack.translate(0.0F, -RING, 0.0F);
        float length = state.boundingBoxHeight + state.chain - RING;
        int pieces = Math.max(1, Math.round(length * 2.0F));
        for (int i = 0; i < pieces; i++) {
            poseStack.pushPose();
            poseStack.translate(0.0F, -length * i / pieces, 0.0F);
            poseStack.scale(1.0F, length * 2.0F / pieces, 1.0F);
            part(this.chain, state, poseStack, collector);
            poseStack.popPose();
        }
    }

    private void number(PunchingBagModel.Number number, PunchingBagModel.State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        BagNumbers.Shown shown = number.of();
        float t = number.age() / BagNumbers.LIFE;
        if (t >= 1.0F) {
            return;
        }
        // jumps out big, settles, rises ever slower, and shrinks away at the end
        float pop = number.age() < 5.0F ? 1.0F + 0.7F * (1.0F - number.age() / 5.0F) : t < 0.75F ? 1.0F : (1.0F - t) / 0.25F;
        float rise = 1.15F * (1.0F - (1.0F - t) * (1.0F - t));
        float size = PIXEL * shown.size() * state.far;
        // beside the bag, on either side in turn: over it they would go into the ceiling. Where a wall leaves no room for
        // it, on the other side; with one on both, before the bag
        float wide = this.font.width(shown.text) * size;
        boolean right = !shown.second;
        if ((right ? state.roomRight : state.roomLeft) < BESIDE + wide) {
            right = !right;
        }
        float spare = (right ? state.roomRight : state.roomLeft) - BESIDE - wide;
        boolean before = spare < 0.0F;
        if (before) {
            right = !shown.second;
        }
        float out = before ? Math.max(0.0F, 0.45F - wide / 2.0F) : BESIDE + wide * Math.max(1.0F, pop) / 2.0F + Math.min(shown.out, spare);
        // a little towards the eye, past the bag's own front - but not behind the eye of who stands right at it
        float up = state.boundingBoxHeight * 0.6F + rise * 0.6F;
        Vec3 eye = camera.pos.subtract(state.x, state.y + up, state.z);
        eye = eye.normalize().scale(Math.min(before ? 0.9 : 0.35, eye.length() * 0.35));
        poseStack.pushPose();
        poseStack.translate(eye.x, up + eye.y, eye.z);
        poseStack.rotate(camera.orientation);
        poseStack.translate(right ? out : -out, 0.0F, number.age() * -0.005F); // the newest over the others
        poseStack.scale(size * pop, -size * pop, size * pop);
        collector.submitText(poseStack, -this.font.width(shown.text) / 2.0F, -4.0F, Component.literal(shown.text).getVisualOrderText(), false,
                Font.DisplayMode.NORMAL, LightCoordsUtil.FULL_BRIGHT, 0xFF000000 | shown.kind.color(), 0, 0xFF1A1210);
        poseStack.popPose();
    }
}

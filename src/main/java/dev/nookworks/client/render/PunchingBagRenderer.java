package dev.nookworks.client.render;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import dev.nookworks.Nookworks;
import dev.nookworks.client.NookworksClientConfig;
import dev.nookworks.punchingbag.BagNumbers;
import dev.nookworks.punchingbag.PunchingBagEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.layers.ElytraLayer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * A Punching Bag set up: leaning as it was struck, with what it wears, and the damage in the air beside it. PORT: written
 * for 1.21.1's mobs' renderer, which draws the mob itself and not a picture taken of it.
 */
public class PunchingBagRenderer extends LivingEntityRenderer<PunchingBagEntity, PunchingBagModel> {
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

    private final ModelPart foot;
    private final ModelPart chain;
    private final ModelPart mount;

    public PunchingBagRenderer(EntityRendererProvider.Context context) {
        super(context, new PunchingBagModel(context.bakeLayer(BAG)), 0.4F);
        this.foot = context.bakeLayer(FOOT);
        this.chain = context.bakeLayer(CHAIN);
        this.mount = context.bakeLayer(MOUNT);
        this.addLayer(new HumanoidArmorLayer<PunchingBagEntity, PunchingBagModel, HumanoidModel<PunchingBagEntity>>(this,
                new HumanoidModel<>(context.bakeLayer(ModelLayers.ZOMBIE_INNER_ARMOR)),
                new HumanoidModel<>(context.bakeLayer(ModelLayers.ZOMBIE_OUTER_ARMOR)), context.getModelManager()) {
            @Override
            protected void setPartVisibility(HumanoidModel<PunchingBagEntity> model, EquipmentSlot slot) {
                super.setPartVisibility(model, slot);
                model.rightArm.visible = model.leftArm.visible = false; // no sleeves: it has no arms
            }
        });
        this.addLayer(new CustomHeadLayer<>(this, context.getModelSet(), context.getItemInHandRenderer()));
        this.addLayer(new ElytraLayer<PunchingBagEntity, PunchingBagModel>(this, context.getModelSet()) {
            @Override
            public void render(PoseStack poseStack, MultiBufferSource buffers, int light, PunchingBagEntity bag, float limbSwing, float limbSwingAmount,
                    float partialTicks, float ageInTicks, float netHeadYaw, float headPitch) {
                poseStack.pushPose();
                poseStack.translate(0.0F, 0.0F, BACK);
                super.render(poseStack, buffers, light, bag, limbSwing, limbSwingAmount, partialTicks, ageInTicks, netHeadYaw, headPitch);
                poseStack.popPose();
            }
        });
    }

    @Override
    public ResourceLocation getTextureLocation(PunchingBagEntity bag) {
        return bag.leather().texture();
    }

    /** The name it was given, for whoever looks at it, as a mob's. */
    @Override
    protected boolean shouldShowName(PunchingBagEntity bag) {
        return super.shouldShowName(bag)
                && (bag.shouldShowName() || bag.hasCustomName() && bag == this.entityRenderDispatcher.crosshairPickEntity);
    }

    /** How far it is to the nearest wall, no farther than {@code left} blocks to the left of it as it is looked at (less than nothing: to the right). */
    private float room(PunchingBagEntity bag, float left) {
        Camera camera = this.entityRenderDispatcher.camera;
        if (camera == null) {
            return Math.abs(left);
        }
        Vector3f along = camera.getLeftVector();
        Vec3 from = bag.position().add(0.0, bag.getBbHeight() * 0.75, 0.0);
        Vec3 to = from.add(along.x() * left, 0.0, along.z() * left);
        return (float) bag.level().clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()))
                .getLocation().distanceTo(from);
    }

    /** Leaned the way it was pushed: on its stand about the spring, on its chain about the ceiling (the bag goes, the top stays). */
    private static void lean(PunchingBagEntity bag, float partialTicks, PoseStack poseStack) {
        float leanX = bag.swing().x(partialTicks);
        float leanZ = bag.swing().z(partialTicks);
        float lean = Mth.sqrt(leanX * leanX + leanZ * leanZ);
        if (lean > 0.01F) {
            float about = bag.hanging() ? bag.getBbHeight() + bag.chain() : BEND;
            poseStack.translate(0.0F, about, 0.0F);
            poseStack.mulPose(new Quaternionf().rotateAxis((bag.hanging() ? -lean : lean) * Mth.DEG_TO_RAD, leanZ / lean, 0.0F, -leanX / lean));
            poseStack.translate(0.0F, -about, 0.0F);
        }
    }

    /** Whatever it is called: its foot and its chain would not turn over with it. */
    @Override
    protected void setupRotations(PunchingBagEntity bag, PoseStack poseStack, float bob, float bodyRot, float partialTicks, float scale) {
        lean(bag, partialTicks, poseStack);
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - bodyRot));
    }

    private static void part(ModelPart part, PunchingBagEntity bag, PoseStack poseStack, MultiBufferSource buffers, int light) {
        part.render(poseStack, buffers.getBuffer(RenderType.entityCutoutNoCull(bag.leather().texture())), light, OverlayTexture.NO_OVERLAY);
    }

    @Override
    public void render(PunchingBagEntity bag, float yaw, float partialTicks, PoseStack poseStack, MultiBufferSource buffers, int light) {
        int hurtTime = bag.hurtTime;
        bag.hurtTime = 0; // it is struck all day: not red
        super.render(bag, yaw, partialTicks, poseStack, buffers, light);
        bag.hurtTime = hurtTime;
        if (this.isBodyVisible(bag)) {
            float bodyRot = Mth.rotLerp(partialTicks, bag.yBodyRotO, bag.yBodyRot);
            poseStack.pushPose();
            if (bag.hanging()) {
                this.hangUp(bag, bodyRot, partialTicks, poseStack, buffers, light);
            } else {
                poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - bodyRot));
                poseStack.scale(-1.0F, -1.0F, 1.0F);
                poseStack.translate(0.0F, -1.501F, 0.0F);
                part(this.foot, bag, poseStack, buffers, light);
            }
            poseStack.popPose();
        }
        // not in a mirror's picture, where they would be read backwards
        if (NookworksClientConfig.PUNCHING_BAG_NUMBERS.get() && !bag.numbers().shown().isEmpty() && !MirrorReflections.drawing()) {
            float far = Math.min(4.0F, 1.0F + Math.max(0.0F, Mth.sqrt((float) this.entityRenderDispatcher.distanceToSqr(bag)) - 12.0F) * 0.03F);
            float roomLeft = this.room(bag, BESIDE + WIDEST * far);
            float roomRight = this.room(bag, -BESIDE - WIDEST * far);
            for (BagNumbers.Shown number : bag.numbers().shown()) {
                this.number(number, number.age() + partialTicks, bag, partialTicks, far, roomLeft, roomRight, poseStack, buffers);
            }
        }
    }

    /** The chain, as long as it is, in whole pieces of half a block or near it, and what holds it under the ceiling. */
    private void hangUp(PunchingBagEntity bag, float bodyRot, float partialTicks, PoseStack poseStack, MultiBufferSource buffers, int light) {
        poseStack.pushPose();
        poseStack.translate(0.0F, bag.getBbHeight() + bag.chain(), 0.0F);
        poseStack.scale(-1.0F, -1.0F, 1.0F);
        part(this.mount, bag, poseStack, buffers, light);
        poseStack.popPose();
        lean(bag, partialTicks, poseStack);
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - bodyRot));
        poseStack.scale(-1.0F, -1.0F, 1.0F);
        poseStack.translate(0.0F, -RING, 0.0F);
        float length = bag.getBbHeight() + bag.chain() - RING;
        int pieces = Math.max(1, Math.round(length * 2.0F));
        for (int i = 0; i < pieces; i++) {
            poseStack.pushPose();
            poseStack.translate(0.0F, -length * i / pieces, 0.0F);
            poseStack.scale(1.0F, length * 2.0F / pieces, 1.0F);
            part(this.chain, bag, poseStack, buffers, light);
            poseStack.popPose();
        }
    }

    /**
     * One number, {@code age} ticks old. {@code far}: how much larger than it stands there it is drawn, to be read from far
     * off; {@code roomLeft} and {@code roomRight}: from the bag's middle to the nearest wall on either side, as its looker
     * sees it, in blocks - as far as a number reaches.
     */
    private void number(BagNumbers.Shown shown, float age, PunchingBagEntity bag, float partialTicks, float far, float roomLeft, float roomRight,
            PoseStack poseStack, MultiBufferSource buffers) {
        float t = age / BagNumbers.LIFE;
        if (t >= 1.0F) {
            return;
        }
        // jumps out big, settles, rises ever slower, and shrinks away at the end
        float pop = age < 5.0F ? 1.0F + 0.7F * (1.0F - age / 5.0F) : t < 0.75F ? 1.0F : (1.0F - t) / 0.25F;
        float rise = 1.15F * (1.0F - (1.0F - t) * (1.0F - t));
        float size = PIXEL * shown.size() * far;
        // beside the bag, on either side in turn: over it they would go into the ceiling. Where a wall leaves no room for
        // it, on the other side; with one on both, before the bag
        Font font = this.getFont();
        float wide = font.width(shown.text) * size;
        boolean right = !shown.second;
        if ((right ? roomRight : roomLeft) < BESIDE + wide) {
            right = !right;
        }
        float spare = (right ? roomRight : roomLeft) - BESIDE - wide;
        boolean before = spare < 0.0F;
        if (before) {
            right = !shown.second;
        }
        float out = before ? Math.max(0.0F, 0.45F - wide / 2.0F) : BESIDE + wide * Math.max(1.0F, pop) / 2.0F + Math.min(shown.out, spare);
        // a little towards the eye, past the bag's own front - but not behind the eye of who stands right at it
        float up = bag.getBbHeight() * 0.6F + rise * 0.6F;
        Vec3 eye = this.entityRenderDispatcher.camera.getPosition().subtract(bag.getPosition(partialTicks)).subtract(0.0, up, 0.0);
        eye = eye.normalize().scale(Math.min(before ? 0.9 : 0.35, eye.length() * 0.35));
        poseStack.pushPose();
        poseStack.translate(eye.x, up + eye.y, eye.z);
        poseStack.mulPose(this.entityRenderDispatcher.cameraOrientation());
        poseStack.translate(right ? out : -out, 0.0F, age * -0.005F); // the newest over the others
        poseStack.scale(size * pop, -size * pop, size * pop);
        font.drawInBatch8xOutline(Component.literal(shown.text).getVisualOrderText(), -font.width(shown.text) / 2.0F, -4.0F,
                0xFF000000 | shown.kind.color(), 0xFF1A1210, poseStack.last().pose(), buffers, LightTexture.FULL_BRIGHT);
        poseStack.popPose();
    }
}

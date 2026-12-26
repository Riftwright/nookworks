package dev.nookworks.client.render;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

import dev.nookworks.punchingbag.BagLeather;
import dev.nookworks.punchingbag.BagNumbers;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/**
 * An eight-sided punching bag, on a sprung stand or on a chain. The same shape is in tools/textures/gen_punching_bag.py,
 * where its pictures and its item's model come from: change both. A helmet and a chestplate on it are drawn with a second
 * one of these, of the armour's own parts, stretched to go round it.
 */
public class PunchingBagModel extends HumanoidModel<PunchingBagModel.State> {
    private static final float EIGHTH = (float) (Math.PI / 4);
    /** From the axis to a side: of the bag (sides 4 wide) and of the plate it stands on (6 wide). */
    private static final float HALF = (float) (2.0 / Math.tan(Math.PI / 8));
    private static final float BASE_HALF = (float) (3.0 / Math.tan(Math.PI / 8));

    /** What one of the two ways of setting it up shows and the other does not. Null in the model armour is drawn with. */
    private final @Nullable ModelPart standing;
    private final @Nullable ModelPart straps;

    public static class State extends HumanoidRenderState {
        public BagLeather leather = BagLeather.BLACK;
        public boolean hanging;
        /** From the top of its box to the ceiling, in blocks. */
        public float chain;
        /** Degrees, to the east and to the south. */
        public float leanX;
        public float leanZ;
        public final List<Number> numbers = new ArrayList<>();
        /** How much larger than it stands there a number is drawn, to be read from far off. */
        public float far = 1.0F;
        /** From its middle to the nearest wall on either side, as its looker sees it, in blocks - as far as a number reaches. */
        public float roomLeft;
        public float roomRight;
    }

    public record Number(BagNumbers.Shown of, float age) {}

    public PunchingBagModel(ModelPart root) {
        super(root);
        this.standing = root.hasChild("standing") ? root.getChild("standing") : null;
        this.straps = root.hasChild("straps") ? root.getChild("straps") : null;
    }

    public static LayerDefinition bag() {
        MeshDefinition mesh = HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F);
        PartDefinition root = mesh.getRoot();
        for (String part : List.of("head", "body", "right_arm", "left_arm", "right_leg", "left_leg")) {
            root.addOrReplaceChild(part, CubeListBuilder.create(), PartPose.ZERO); // no body of its own: only where armour goes
        }
        root.getChild("head").addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);

        for (int i = 0; i < 8; i++) {
            root.addOrReplaceChild("side" + i, CubeListBuilder.create().texOffs(4 * i - 1, -1)
                    .addBox(-2.0F, -7.0F, -HALF, 4.0F, 24.0F, 1.0F, EnumSet.of(Direction.NORTH)), PartPose.rotation(0.0F, -EIGHTH * i, 0.0F));
        }
        lid(root, "rim", 32, 0, -7.2F, 4, 10);
        lid(root, "dome", 0, 49, -8.1F, 3, 7);
        lid(root, "bottom", 32, 11, 16.4F, 4, 10);

        PartDefinition standing = root.addOrReplaceChild("standing", CubeListBuilder.create()
                .texOffs(24, 41).addBox(-2.0F, -11.1F, 0.0F, 4.0F, 3.0F, 0.0F)
                .texOffs(0, 41).addBox(-1.0F, 16.0F, -1.0F, 2.0F, 6.0F, 2.0F), PartPose.ZERO);
        for (int k = 0; k < 3; k++) {
            standing.addOrReplaceChild("coil" + k, CubeListBuilder.create().texOffs(8, 41)
                    .addBox(-2.0F, 19.7F - 1.3F * k, -2.0F, 4.0F, 1.0F, 4.0F), PartPose.rotation(0.0F, EIGHTH * (k % 2), 0.0F));
        }
        PartDefinition straps = root.addOrReplaceChild("straps", CubeListBuilder.create(), PartPose.ZERO);
        for (int k = 0; k < 4; k++) {
            straps.addOrReplaceChild("strap" + k, CubeListBuilder.create(), PartPose.rotation(0.0F, EIGHTH * 2 * k, 0.0F))
                    .addOrReplaceChild("leather", CubeListBuilder.create().texOffs(44, 41)
                            .addBox(-0.5F, -6.0F, -0.5F, 1.0F, 6.0F, 1.0F), PartPose.offsetAndRotation(0.0F, -7.0F, -4.3F, -EIGHTH, 0.0F, 0.0F));
        }
        return LayerDefinition.create(mesh, 64, 64);
    }

    /** The plate it stands on: it stays on the ground while the bag rocks. */
    public static LayerDefinition foot() {
        MeshDefinition mesh = new MeshDefinition();
        for (int i = 0; i < 8; i++) {
            mesh.getRoot().addOrReplaceChild("side" + i, CubeListBuilder.create().texOffs(43, 23)
                    .addBox(-3.0F, 22.0F, -BASE_HALF, 6.0F, 2.0F, 1.0F, EnumSet.of(Direction.NORTH)), PartPose.rotation(0.0F, -EIGHTH * i, 0.0F));
        }
        lid(mesh.getRoot(), "plate", 0, 24, 21.0F, 6, 15);
        return LayerDefinition.create(mesh, 64, 64);
    }

    /** Half a block of chain, from y = 0 up: links across each other. */
    public static LayerDefinition chain() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("a", CubeListBuilder.create().texOffs(34, 41)
                .addBox(-1.5F, -8.0F, 0.0F, 3.0F, 8.0F, 0.0F), PartPose.rotation(0.0F, EIGHTH, 0.0F));
        mesh.getRoot().addOrReplaceChild("b", CubeListBuilder.create().texOffs(39, 41)
                .addBox(-1.5F, -8.0F, 0.0F, 3.0F, 8.0F, 0.0F), PartPose.rotation(0.0F, -EIGHTH, 0.0F));
        return LayerDefinition.create(mesh, 64, 64);
    }

    /** What holds the chain, under the ceiling at y = 0. */
    public static LayerDefinition mount() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("mount", CubeListBuilder.create().texOffs(8, 41)
                .addBox(-2.0F, 0.0F, -2.0F, 4.0F, 1.0F, 4.0F), PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64);
    }

    /** Eight-sided and one high: four boxes across each other, a hair apart in height. */
    private static void lid(PartDefinition root, String name, int u, int v, float y, int width, int across) {
        for (int k = 0; k < 4; k++) {
            root.addOrReplaceChild(name + k, CubeListBuilder.create().texOffs(u, v)
                    .addBox(-width / 2.0F, y - 0.01F * k, -across / 2.0F, width, 1.0F, across), PartPose.rotation(0.0F, EIGHTH * k, 0.0F));
        }
    }

    @Override
    public void setupAnim(State state) {
        super.setupAnim(state);
        // it looks nowhere and walks nowhere; what it wears goes round it
        this.head.resetPose();
        this.body.resetPose();
        this.head.xScale = this.head.zScale = 1.14F;
        this.body.xScale = 1.14F;
        this.body.zScale = 1.9F;
        this.rightArm.visible = this.leftArm.visible = this.rightLeg.visible = this.leftLeg.visible = false;
        if (this.standing != null && this.straps != null) {
            this.standing.visible = !state.hanging;
            this.straps.visible = state.hanging;
        }
    }
}

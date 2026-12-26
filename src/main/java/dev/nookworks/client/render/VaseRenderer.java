package dev.nookworks.client.render;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import dev.nookworks.decor.CutFlowers;
import dev.nookworks.decor.VaseFlowers;
import dev.nookworks.registry.ModItems;
import net.minecraft.client.Minecraft;
import dev.nookworks.port.render.SubmitNodeCollector;
import dev.nookworks.port.render.BlockStateModelPart;
import dev.nookworks.port.render.BlockEntityRenderer;
import dev.nookworks.port.render.BlockEntityRenderState;
import dev.nookworks.port.render.ModelFeatureRenderer;
import dev.nookworks.port.render.ItemModelResolver;
import dev.nookworks.port.render.ItemStackRenderState;
import dev.nookworks.port.render.CameraRenderState;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import dev.nookworks.port.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import dev.nookworks.port.render.StandaloneModelKey;

/**
 * Draws what stands in a set of vases - set-down bottles, wine glasses, mugs - as cut flowers of their own (DishModels,
 * the folders of {@link VaseFlowers}; a Dead Twig, or a cut flower wilted away, as the twig), each stem down its
 * vessel's neck, turned to face whoever put it in, at the height its cuts and its place in the set give it
 * ({@link VaseFlowers#rise}) and at a lean: in a set, fanned out as an arrangement is ({@link VaseFlowers#lean}); alone, a
 * little its own way. Of the two planes a flower is drawn on, one seen edge-on is left out: it would be a ragged seam
 * down the middle of the bloom. A flower with no model of ours (another mod's) is drawn as its own plant, small, its
 * foot in the neck, tinted as in the world - or as its item, when it is not a plant drawn crossed.
 * <p>
 * The models stand a bottle's neck: their stem leaves it {@link #NECK} up. A vessel whose rim is higher or lower has them
 * raised to it, and their lean pivots there.
 */
public abstract class VaseRenderer<B extends BlockEntity> implements BlockEntityRenderer<B, VaseRenderer.State> {
    private static final int MAX = 4;
    /** The most tints read of another mod's plant (its model's tint indices may be any number). */
    private static final int MOST_TINTS = 16;
    /** Another mod's flower drawn as its own plant: its size, and where its foot stands, in blocks. */
    private static final float PLANT_SIZE = 0.45F;
    private static final float PLANT_FOOT = 3.0F / 16;
    /** Another mod's flower that is not a plant, drawn as its item: its size, and how high its middle stands. */
    private static final float ITEM_SIZE = 0.3F;
    private static final float ITEM_RISE = 6.5F / 16;
    /** A step of a flower's height (a cut of the Fine Shears, or raised at the back of a set): a pixel and a half. */
    private static final float STEP = 1.5F / 16;
    /** A bottle's mouth, where the models' stems leave it, in pixels. */
    private static final double NECK = 4.5;
    /** How far a flower alone leans at most, in degrees: a cut flower is never quite upright in its vessel. */
    private static final float LEAN = 7.0F;
    /** A plane seen nearer edge-on than fifteen degrees is left out (the sine and cosine of that). */
    private static final double EDGE_ON = Math.sin(Math.toRadians(15));
    private static final double FACE_ON = Math.cos(Math.toRadians(15));

    /** A flower to draw this frame; one for each place, kept from frame to frame. */
    static final class Vase {
        boolean shown;
        float turn;
        /** Its height, as an index of VaseFlowers.HEIGHTS. */
        int height;
        float toward;
        float lean;
        @Nullable StandaloneModelKey<BlockStateModelPart> whole;
        @Nullable StandaloneModelKey<BlockStateModelPart> front;
        @Nullable StandaloneModelKey<BlockStateModelPart> side;
        @Nullable StandaloneModelKey<BlockStateModelPart> glowFront;
        @Nullable StandaloneModelKey<BlockStateModelPart> glowSide;
        boolean frontSeen;
        boolean sideSeen;
        /** Another mod's flower drawn as its plant: the parts of its block's model, and its tints. */
        final List<BlockStateModelPart> plant = new ArrayList<>();
        int[] tints = new int[0];
        final ItemStackRenderState item = new ItemStackRenderState();
        boolean asItem;
    }

    public static class State extends BlockEntityRenderState {
        final Vase[] vases = new Vase[MAX];
        final boolean[] shown = new boolean[MAX];
        final float[] turns = new float[MAX];
        double[][] spots = new double[0][];
        /** How far above a bottle's neck each vessel's rim is, in pixels. */
        final double[] lifts = new double[MAX];

        State() {
            for (int i = 0; i < this.vases.length; i++) {
                this.vases[i] = new Vase();
            }
        }
    }

    private final ItemModelResolver itemModels;
    private final RandomSource random = RandomSource.create();

    protected VaseRenderer(ItemModelResolver itemModels) {
        this.itemModels = itemModels;
    }

    /** Where each vessel stands, in pixels. */
    protected abstract double[][] spots(B vessels);

    /** The vessels' rim, where a stem leaves them, in pixels up. */
    protected abstract double rim(B vessels);

    /** The rim of the vessel at {@code place}, where the vessels of a set are not all alike. */
    protected double rim(B vessels, int place) {
        return this.rim(vessels);
    }

    /** What stands in the vessel at {@code place} now; empty when nothing does. */
    protected abstract ItemStack shown(B vessels, int place);

    protected abstract float turn(B vessels, int place);

    @Override
    public State createRenderState() {
        return new State();
    }

    /** As far as a block's own model is seen at a normal view distance: a vase does not lose its flower before its vessel. */
    @Override
    public int getViewDistance() {
        return 128;
    }

    /**
     * The model of {@code flower} of the kind {@code part} (one of VaseFlowers.PARTS) at height {@code height}: the
     * nearest height a pack has toward the whole stem's, or null.
     */
    static @Nullable StandaloneModelKey<BlockStateModelPart> model(Item flower, String part, int height) {
        int toward = height < VaseFlowers.WHOLE ? 1 : -1;
        for (int at = height; ; at += toward) {
            StandaloneModelKey<BlockStateModelPart> key = DishModels.of(flower, part + VaseFlowers.HEIGHTS.get(at));
            if (key != null || at == VaseFlowers.WHOLE) {
                return key;
            }
        }
    }

    /** What {@code stack} is drawn as: a cut flower as the flower it was cut from, anything else as itself. */
    static Item drawnAs(ItemStack stack) {
        Item flower = stack.is(ModItems.CUT_FLOWER.get()) ? CutFlowers.flowerOf(stack) : null;
        return flower != null ? flower : stack.getItem();
    }

    @Override
    public void extractRenderState(B vessels, State state, float partialTicks, Vec3 camera, ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(vessels, state, partialTicks, camera, breakProgress);
        state.spots = this.spots(vessels);
        ItemStack[] stacks = new ItemStack[MAX];
        for (int place = 0; place < MAX; place++) {
            stacks[place] = place < state.spots.length ? this.shown(vessels, place) : ItemStack.EMPTY;
            state.shown[place] = !stacks[place].isEmpty();
            state.turns[place] = state.shown[place] ? this.turn(vessels, place) : 0;
            state.lifts[place] = state.shown[place] ? this.rim(vessels, place) - NECK : 0;
        }
        for (int place = 0; place < MAX; place++) {
            Vase vase = state.vases[place];
            vase.shown = state.shown[place];
            if (!vase.shown) {
                continue;
            }
            ItemStack stack = stacks[place];
            Item flower = drawnAs(stack);
            vase.turn = state.turns[place];
            vase.height = VaseFlowers.height(CutFlowers.stemCut(stack), VaseFlowers.rise(place, state.shown, state.turns, state.spots));
            float[] fanned = VaseFlowers.lean(place, state.shown, state.turns, state.spots);
            if (fanned != null) {
                vase.toward = fanned[0];
                vase.lean = fanned[1];
            } else {
                // alone, a lean of its own, the same each time it is drawn (from where it stands)
                long seed = state.blockPos.asLong() * 31 + place;
                vase.toward = (float) ((seed * 0x9E3779B97F4A7C15L >>> 40) % 360);
                vase.lean = LEAN * (0.35F + 0.65F * ((seed * 0xC2B2AE3D27D4EB4FL >>> 40) % 1000) / 1000.0F);
            }
            vase.whole = model(flower, "vase_flower", vase.height);
            vase.front = model(flower, "vase_flower_front", vase.height);
            vase.side = model(flower, "vase_flower_side", vase.height);
            vase.glowFront = model(flower, "vase_flower_glow_front", vase.height);
            vase.glowSide = model(flower, "vase_flower_glow_side", vase.height);
            // which of its planes is seen near edge-on, from where the camera is
            double[] facing = VaseFlowers.facing(vase.turn);
            double dx = camera.x - (state.blockPos.getX() + state.spots[place][0] / 16);
            double dz = camera.z - (state.blockPos.getZ() + state.spots[place][1] / 16);
            double far = Math.sqrt(dx * dx + dz * dz);
            double ahead = far < 1.0E-3 ? 0.5 : Math.abs(dx * facing[0] + dz * facing[1]) / far;
            vase.frontSeen = ahead >= EDGE_ON;
            vase.sideSeen = ahead <= FACE_ON;
            vase.plant.clear();
            vase.asItem = false;
            if (vase.whole == null && vase.front == null && vase.side == null) {
                this.plant(vessels, new ItemStack(flower), place, vase);
            }
        }
    }

    /** Another mod's flower, with no model of ours: its block's model, tinted as in the world, or else its item. */
    private void plant(B vessels, ItemStack flower, int place, Vase vase) {
        if (flower.getItem() instanceof BlockItem block) {
            BlockState plant = block.getBlock().defaultBlockState();
            if (plant.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
                plant = plant.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER); // its flower
            }
            // a plant drawn crossed, not a cube (a block of leaves with flowers on it): a cube in a vessel three pixels
            // across is no cut flower
            if (!Block.isShapeFullBlock(plant.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO))) {
                this.random.setSeed(42L);
                // PORT: a 1.21.1 model is one part; its tints are asked of the block's colours, an index at a time
                Minecraft mc = Minecraft.getInstance();
                BlockStateModelPart model = BoxLight.kept(mc.getBlockRenderer().getBlockModel(plant), plant); // as light as it is planted
                int layers = 0;
                List<BakedQuad> quads = model.allQuads();
                for (BakedQuad quad : quads) {
                    layers = Math.max(layers, quad.getTintIndex() + 1);
                }
                if (!quads.isEmpty()) {
                    vase.plant.add(model);
                }
                vase.tints = new int[Math.min(layers, MOST_TINTS)];
                for (int layer = 0; layer < vase.tints.length; layer++) {
                    vase.tints[layer] = 0xFF000000 | mc.getBlockColors().getColor(plant, vessels.getLevel(), vessels.getBlockPos(), layer);
                }
            }
        }
        if (vase.plant.isEmpty()) {
            vase.asItem = true;
            this.itemModels.updateForTopItem(vase.item, flower, ItemDisplayContext.FIXED, vessels.getLevel(), null,
                    (int) vessels.getBlockPos().asLong() + place);
        }
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        for (int place = 0; place < MAX; place++) {
            Vase vase = state.vases[place];
            if (!vase.shown) {
                continue;
            }
            double[] at = state.spots[place];
            pose.pushPose();
            pose.translate(at[0] / 16, state.lifts[place] / 16, at[1] / 16);
            // the lean pivots at the rim
            pose.translate(0, NECK / 16, 0);
            dev.nookworks.port.render.Poses.rotate(pose, Axis.YP.rotationDegrees(vase.toward));
            dev.nookworks.port.render.Poses.rotate(pose, Axis.XP.rotationDegrees(vase.lean));
            dev.nookworks.port.render.Poses.rotate(pose, Axis.YP.rotationDegrees(-vase.toward));
            pose.translate(0, -NECK / 16, 0);
            dev.nookworks.port.render.Poses.rotate(pose, Axis.YP.rotationDegrees(-vase.turn));
            if (vase.whole != null) {
                DishModels.draw(vase.whole, 1.0F, state.lightCoords, pose, collector);
            }
            if (vase.front != null && vase.frontSeen) {
                DishModels.draw(vase.front, 1.0F, state.lightCoords, pose, collector);
                if (vase.glowFront != null) {
                    DishModels.draw(vase.glowFront, 1.0F, LightCoordsUtil.FULL_BRIGHT, pose, collector);
                }
            }
            if (vase.side != null && vase.sideSeen) {
                DishModels.draw(vase.side, 1.0F, state.lightCoords, pose, collector);
                if (vase.glowSide != null) {
                    DishModels.draw(vase.glowSide, 1.0F, LightCoordsUtil.FULL_BRIGHT, pose, collector);
                }
            }
            float steps = (VaseFlowers.WHOLE - vase.height) * STEP; // raised (or, below none, cut back)
            if (!vase.plant.isEmpty()) {
                pose.translate(0, PLANT_FOOT + steps, 0);
                pose.scale(PLANT_SIZE, PLANT_SIZE, PLANT_SIZE);
                pose.translate(-0.5F, 0, -0.5F);
                collector.submitMultiLayerBlockModel(pose, vase.plant, false, vase.tints, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            } else if (vase.asItem) {
                pose.translate(0, ITEM_RISE + steps, 0);
                pose.scale(ITEM_SIZE, ITEM_SIZE, ITEM_SIZE);
                vase.item.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            }
            pose.popPose();
        }
    }
}

package dev.nookworks.client.render;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;

import dev.nookworks.Nookworks;
import dev.nookworks.port.render.BlockStateModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Which way a model's faces are lit from, where it is not the chunk that draws them. A box of a model may say it takes none of
 * the shade a block's sides are given ({@code "shade": false}, as vanilla's plants and torches do; 26.3 names the way instead,
 * {@code "shade_direction_override": "up"}), but only the chunk heeds it: a face drawn by a renderer or as an item's is lit by
 * its normal, and a flower in a vase, its planes upright, came out at half to three quarters of a planted one's light (the user,
 * 2026-12-24). Here such a face's normal is made to point up.
 * <p>
 * PORT: 26.3 rewrites a model's faces as it is baked. 1.21.1's models are asked for their faces each time, so they are wrapped
 * ({@link Lit}); and what a Wine Glass or a Mug carried in the hand or on a tray holds, in 26.3 a layer of its item's model of a
 * type of its own ({@code nookworks:poured}), is here one of the models its item turns to ({@link Vessel}).
 */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class BoxLight {
    /** The sides a model keeps its faces by, and none. */
    private static final @Nullable Direction[] SIDES = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
    /** What {@link #kept} made of a block's model, by its state; a reload gives other models, and the part is made anew. */
    private static final Map<BlockState, Kept> KEPT = new ConcurrentHashMap<>();
    /** A normal that points up, as a corner of a face has it: three bytes of 127 to one. */
    private static final int UP = 127 << 8;

    private record Kept(BakedModel of, BlockStateModelPart part) {}

    private BoxLight() {}

    /** {@code model}, its faces lit from above where their boxes ask it; the same model if none of them does. */
    static BakedModel asAsked(BakedModel model) {
        return asks(model, null) ? new Lit(model, new WeakHashMap<>()) : model;
    }

    /** The same for a part of a block's model, asked for every frame: made once. */
    static BlockStateModelPart kept(BakedModel model, BlockState state) {
        Kept kept = KEPT.get(state);
        if (kept == null || kept.of() != model) {
            kept = new Kept(model, new BlockStateModelPart(asks(model, state) ? new Lit(model, new WeakHashMap<>()) : model, state));
            KEPT.put(state, kept);
        }
        return kept.part();
    }

    private static boolean asks(BakedModel model, @Nullable BlockState state) {
        for (Direction side : SIDES) {
            for (BakedQuad face : model.getQuads(state, side, RandomSource.create(42L), ModelData.EMPTY, null)) {
                if (!face.isShade()) {
                    return true;
                }
            }
        }
        return false;
    }

    /** {@code face} with every corner's normal up. */
    private static BakedQuad fromAbove(BakedQuad face) {
        int[] corners = face.getVertices().clone();
        for (int corner = 0; corner < 4; corner++) {
            int at = corner * IQuadTransformer.STRIDE + IQuadTransformer.NORMAL;
            corners[at] = corners[at] & 0xFF000000 | UP;
        }
        return new BakedQuad(corners, face.getTintIndex(), face.getDirection(), face.getSprite(), face.isShade(), face.hasAmbientOcclusion());
    }

    /** A model whose faces that take no shade are lit from above, and so those of each of its passes as an item. */
    private static final class Lit extends BakedModelWrapper<BakedModel> {
        /** Each such face made over once; one the model gives no more goes. */
        private final Map<BakedQuad, BakedQuad> faces;

        Lit(BakedModel of, Map<BakedQuad, BakedQuad> faces) {
            super(of);
            this.faces = faces instanceof WeakHashMap ? Collections.synchronizedMap(faces) : faces;
        }

        private List<BakedQuad> lit(List<BakedQuad> quads) {
            if (quads.stream().allMatch(BakedQuad::isShade)) {
                return quads;
            }
            List<BakedQuad> lit = new ArrayList<>(quads.size());
            for (BakedQuad face : quads) {
                lit.add(face.isShade() ? face : this.faces.computeIfAbsent(face, BoxLight::fromAbove));
            }
            return lit;
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
            return this.lit(super.getQuads(state, side, random));
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
            return this.lit(super.getQuads(state, side, random, data, type));
        }

        @Override
        public BakedModel applyTransform(ItemDisplayContext context, PoseStack pose, boolean leftHand) {
            BakedModel to = super.applyTransform(context, pose, leftHand);
            return to == this.originalModel ? this : new Lit(to, this.faces);
        }

        @Override
        public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) {
            return super.getRenderPasses(stack, fabulous).stream().map(pass -> (BakedModel) new Lit(pass, this.faces)).toList();
        }
    }

    /** The item of a vessel one drinks from: the models it turns to with a drink in it are {@link Lit}. */
    private static final class Vessel extends BakedModelWrapper<BakedModel> {
        private final Map<BakedModel, BakedModel> filled = new ConcurrentHashMap<>();
        private final ItemOverrides overrides = new ItemOverrides() {
            @Override
            public @Nullable BakedModel resolve(BakedModel model, ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity holder, int seed) {
                BakedModel turned = Vessel.this.originalModel.getOverrides().resolve(model, stack, level, holder, seed);
                return turned == null || turned == model ? turned : Vessel.this.filled.computeIfAbsent(turned, to -> new Lit(to, new WeakHashMap<>()));
            }
        };

        Vessel(BakedModel of) {
            super(of);
        }

        @Override
        public ItemOverrides getOverrides() {
            return this.overrides;
        }
    }

    @SubscribeEvent
    static void wrapVessels(ModelEvent.ModifyBakingResult event) {
        for (String vessel : List.of("wine_glass", "mug")) {
            event.getModels().computeIfPresent(ModelResourceLocation.inventory(Nookworks.id(vessel)), (id, model) -> new Vessel(model));
        }
    }
}

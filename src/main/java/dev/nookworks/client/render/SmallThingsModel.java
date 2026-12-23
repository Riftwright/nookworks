package dev.nookworks.client.render;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.decor.BottleLook;
import dev.nookworks.decor.SmallThings;
import dev.nookworks.decor.SmallThingsBlockEntity;
import dev.nookworks.decor.SmallThingsBlockEntity.Shown;
import dev.nookworks.decor.TablewareDrinks;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModDataComponents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.util.TriState;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.DelegateBlockStateModel;

/**
 * Small things standing mixed on a block ({@link dev.nookworks.decor.SmallThingsBlock}) as part of the world's own mesh:
 * each is the model of the block it stands in alone, one of it - vanilla's candle, a glass and the drink in it, as a
 * resource pack has them - moved to where it stands here. So a glass looks the same when a candle is set beside it.
 * Dishes in bowls and flowers are drawn by {@link SmallThingsRenderer}, as they are elsewhere.
 */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class SmallThingsModel extends DelegateBlockStateModel {
    /** The tint indices each thing has: a glass's water and its liquid; its place times this comes before them. */
    private static final int TINTS = 2;

    private final Map<BlockState, BlockStateModel> models;

    private SmallThingsModel(BlockStateModel delegate, Map<BlockState, BlockStateModel> models) {
        super(delegate);
        this.models = models;
    }

    @SubscribeEvent
    static void wrap(ModelEvent.ModifyBakingResult event) {
        Map<BlockState, BlockStateModel> models = event.getBakingResult().blockStateModels();
        models.replaceAll((state, model) -> state.is(ModBlocks.SMALL_THINGS.get()) ? new SmallThingsModel(model, models) : model);
    }

    /** What stands at {@code pos}: from the block's model data, or its block entity where a world has none (a contraption's). */
    private static List<Shown> shown(BlockAndTintGetter level, BlockPos pos) {
        List<Shown> shown = level.getModelData(pos).get(SmallThingsBlockEntity.SHOWN);
        return shown != null ? shown : level.getBlockEntity(pos) instanceof SmallThingsBlockEntity set ? set.shown() : List.of();
    }

    private @Nullable BlockStateModel model(Shown thing) {
        return thing.look() == null ? null : this.models.get(thing.look());
    }

    @Override
    public void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, List<BlockStateModelPart> out) {
        List<Shown> shown = shown(level, pos);
        for (int place = 0; place < shown.size(); place++) {
            Shown thing = shown.get(place);
            BlockStateModel model = this.model(thing);
            if (model == null) {
                continue;
            }
            // an egg or a sea pickle is turned one of four ways: its own each, the same whenever it is drawn
            List<BlockStateModelPart> parts = new ArrayList<>();
            model.collectParts(level, pos, thing.look(), RandomSource.create(state.getSeed(pos) + 31L * place), parts);
            double[] foot = thing.foot() != null ? thing.foot() : middle(parts);
            for (BlockStateModelPart part : parts) {
                out.add(new Moved(part, (float) (thing.x() - foot[0]) / 16, (float) (thing.z() - foot[1]) / 16, place * TINTS));
            }
        }
    }

    /** The middle of what {@code parts} draw, {x, z} in pixels. */
    private static double[] middle(List<BlockStateModelPart> parts) {
        float x0 = Float.MAX_VALUE;
        float z0 = Float.MAX_VALUE;
        float x1 = -Float.MAX_VALUE;
        float z1 = -Float.MAX_VALUE;
        for (BlockStateModelPart part : parts) {
            for (int side = 0; side <= Direction.values().length; side++) {
                for (BakedQuad quad : part.getQuads(side == Direction.values().length ? null : Direction.values()[side])) {
                    for (int vertex = 0; vertex < BakedQuad.VERTEX_COUNT; vertex++) {
                        Vector3fc at = quad.position(vertex);
                        x0 = Math.min(x0, at.x());
                        z0 = Math.min(z0, at.z());
                        x1 = Math.max(x1, at.x());
                        z1 = Math.max(z1, at.z());
                    }
                }
            }
        }
        return x0 > x1 ? new double[] {8, 8} : new double[] {(x0 + x1) * 8, (z0 + z1) * 8};
    }

    /** The bits of a broken set are the first thing's. */
    @Override
    public Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        for (Shown thing : shown(level, pos)) {
            BlockStateModel model = this.model(thing);
            if (model != null) {
                return model.particleMaterial(level, pos, thing.look());
            }
        }
        return super.particleMaterial(level, pos, state);
    }

    @Override
    public int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        int flags = 0;
        for (Shown thing : shown(level, pos)) {
            BlockStateModel model = this.model(thing);
            if (model != null) {
                flags |= model.materialFlags(level, pos, thing.look());
            }
        }
        return flags;
    }

    /**
     * A part of a thing's model moved across the block, its tint indices made the thing's own. Its underside still lies on
     * the block below and is left out with it; a side that stood at the block's edge does so no longer, and is always drawn.
     */
    private static final class Moved implements BlockStateModelPart {
        private final BlockStateModelPart part;
        private final List<BakedQuad> under;
        private final List<BakedQuad> rest;

        Moved(BlockStateModelPart part, float dx, float dz, int tints) {
            this.part = part;
            this.under = new ArrayList<>();
            this.rest = new ArrayList<>();
            for (Direction side : Direction.values()) {
                for (BakedQuad quad : part.getQuads(side)) {
                    (side == Direction.DOWN ? this.under : this.rest).add(move(quad, dx, dz, tints));
                }
            }
            for (BakedQuad quad : part.getQuads(null)) {
                this.rest.add(move(quad, dx, dz, tints));
            }
        }

        private static BakedQuad move(BakedQuad quad, float dx, float dz, int tints) {
            BakedQuad.MaterialInfo was = quad.materialInfo();
            BakedQuad.MaterialInfo material = !was.isTinted() ? was : new BakedQuad.MaterialInfo(was.sprite(), was.layer(), was.itemRenderType(),
                    was.itemGlintRenderType(), was.itemGlintSpecialRenderType(), tints + Math.min(was.tintIndex(), TINTS - 1),
                    was.shadeDirectionOverride(), was.lightEmission(), was.ambientOcclusion());
            return new BakedQuad(move(quad.position0(), dx, dz), move(quad.position1(), dx, dz), move(quad.position2(), dx, dz),
                    move(quad.position3(), dx, dz), quad.packedUV0(), quad.packedUV1(), quad.packedUV2(), quad.packedUV3(), quad.direction(),
                    material, quad.bakedNormals(), quad.bakedColors());
        }

        private static Vector3fc move(Vector3fc at, float dx, float dz) {
            return new Vector3f(at.x() + dx, at.y(), at.z() + dz);
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable Direction side) {
            return side == null ? this.rest : side == Direction.DOWN ? this.under : List.of();
        }

        @Override
        @Deprecated
        public boolean useAmbientOcclusion() {
            return this.part.useAmbientOcclusion();
        }

        @Override
        public TriState ambientOcclusion() {
            return this.part.ambientOcclusion();
        }

        @Override
        public Material.Baked particleMaterial() {
            return this.part.particleMaterial();
        }

        @Override
        public int materialFlags() {
            return this.part.materialFlags();
        }
    }

    /** For each place, the tints of what stands there: a vessel's water and its liquid, a bottle's liquid, else its block's own. */
    static List<BlockTintSource> tints(BlockTintSource water) {
        List<BlockTintSource> tints = new ArrayList<>();
        for (int i = 0; i < SmallThings.MOST * TINTS; i++) {
            int place = i / TINTS;
            int index = i % TINTS;
            tints.add(new BlockTintSource() {
                @Override
                public int color(BlockState state) {
                    return -1;
                }

                @Override
                public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
                    List<Shown> shown = shown(level, pos);
                    if (place >= shown.size()) {
                        return -1;
                    }
                    Shown thing = shown.get(place);
                    if (SmallThings.VESSEL.is(thing.thing())) {
                        var poured = thing.thing().get(ModDataComponents.POURED.get());
                        return index == 0 ? water.colorInWorld(state, level, pos) : poured == null ? -1 : TablewareDrinks.color(poured.value());
                    }
                    if (SmallThings.BOTTLE.is(thing.thing())) {
                        return BottleLook.liquid(thing.thing());
                    }
                    if (thing.look() == null) {
                        return -1;
                    }
                    List<BlockTintSource> own = Minecraft.getInstance().getBlockColors().getTintSources(thing.look());
                    return index < own.size() && own.get(index) != null ? own.get(index).colorInWorld(thing.look(), level, pos) : -1;
                }

                @Override
                public int colorAsTerrainParticle(BlockState state, BlockAndTintGetter level, BlockPos pos) {
                    return -1;
                }
            });
        }
        return tints;
    }
}

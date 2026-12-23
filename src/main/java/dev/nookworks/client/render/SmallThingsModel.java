package dev.nookworks.client.render;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.decor.BottleLook;
import dev.nookworks.decor.SmallThings;
import dev.nookworks.decor.SmallThingsBlockEntity;
import dev.nookworks.decor.SmallThingsBlockEntity.Shown;
import dev.nookworks.decor.TablewareDrinks;
import dev.nookworks.port.render.BlockTintSource;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModDataComponents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.common.util.TriState;

/**
 * Small things standing mixed on a block ({@link dev.nookworks.decor.SmallThingsBlock}) as part of the world's own mesh:
 * each is the model of the block it stands in alone, one of it - vanilla's candle, a glass and the drink in it, as a
 * resource pack has them - moved to where it stands here. So a glass looks the same when a candle is set beside it.
 * Dishes in bowls and flowers are drawn by {@link SmallThingsRenderer}, as they are elsewhere.
 *
 * <p>PORT: 26.3 hands its models out in parts, each with its own layer. 1.21.1's model is asked for its quads layer by
 * layer, so what stands here is looked up once a build, in {@link #getModelData}, and each thing's model asked for that
 * layer, the layers of all of them being this block's.
 */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class SmallThingsModel extends BakedModelWrapper<BakedModel> {
    /** The tint indices each thing has: a glass's water and its liquid; its place times this comes before them. */
    private static final int TINTS = 2;
    private static final ModelProperty<List<Placed>> PLACED = new ModelProperty<>();
    /** A vertex's length in a quad's numbers, and where its x and z are among them. */
    private static final int VERTEX = 8;
    private static final int X = 0;
    private static final int Z = 2;

    private final Map<ModelResourceLocation, BakedModel> models;

    /** A thing's model where it stands: how far it is moved (in blocks), and what it is asked for its quads with. */
    private record Placed(BakedModel model, BlockState look, ModelData data, long seed, float dx, float dz, int tints) {
        /** An egg or a sea pickle is turned one of four ways: its own each, the same whenever it is drawn. */
        RandomSource random() {
            return RandomSource.create(this.seed);
        }

        boolean in(@Nullable RenderType type) {
            return type == null || this.model.getRenderTypes(this.look, this.random(), this.data).contains(type);
        }

        List<BakedQuad> quads(@Nullable Direction side, @Nullable RenderType type) {
            return this.model.getQuads(this.look, side, this.random(), this.data, type);
        }
    }

    private SmallThingsModel(BakedModel model, Map<ModelResourceLocation, BakedModel> models) {
        super(model);
        this.models = models;
    }

    @SubscribeEvent
    static void wrap(ModelEvent.ModifyBakingResult event) {
        Map<ModelResourceLocation, BakedModel> models = event.getModels();
        for (BlockState state : ModBlocks.SMALL_THINGS.get().getStateDefinition().getPossibleStates()) {
            models.computeIfPresent(BlockModelShaper.stateToModelLocation(state), (at, model) -> new SmallThingsModel(model, models));
        }
    }

    /** What stands at {@code pos}: from the block's model data, or its block entity where a world has none (a contraption's). */
    private static List<Shown> shown(BlockAndTintGetter level, BlockPos pos, ModelData data) {
        List<Shown> shown = data.get(SmallThingsBlockEntity.SHOWN);
        return shown != null ? shown : level.getBlockEntity(pos) instanceof SmallThingsBlockEntity set ? set.shown() : List.of();
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData modelData) {
        ModelData data = super.getModelData(level, pos, state, modelData);
        List<Shown> shown = shown(level, pos, modelData);
        List<Placed> placed = new ArrayList<>();
        for (int place = 0; place < shown.size(); place++) {
            Shown thing = shown.get(place);
            BakedModel model = thing.look() == null ? null : this.models.get(BlockModelShaper.stateToModelLocation(thing.look()));
            if (model == null) {
                continue;
            }
            Placed there = new Placed(model, thing.look(), model.getModelData(level, pos, thing.look(), ModelData.EMPTY),
                    state.getSeed(pos) + 31L * place, 0, 0, place * TINTS);
            double[] foot = thing.foot() != null ? thing.foot() : middle(there);
            placed.add(new Placed(there.model, there.look, there.data, there.seed, (float) (thing.x() - foot[0]) / 16,
                    (float) (thing.z() - foot[1]) / 16, there.tints));
        }
        return data.derive().with(PLACED, List.copyOf(placed)).build();
    }

    private static List<Placed> placed(ModelData data) {
        List<Placed> placed = data.get(PLACED);
        return placed == null ? List.of() : placed;
    }

    /** The middle of what {@code thing}'s model draws, {x, z} in pixels. */
    private static double[] middle(Placed thing) {
        float x0 = Float.MAX_VALUE;
        float z0 = Float.MAX_VALUE;
        float x1 = -Float.MAX_VALUE;
        float z1 = -Float.MAX_VALUE;
        for (int side = 0; side <= Direction.values().length; side++) {
            for (BakedQuad quad : thing.quads(side == Direction.values().length ? null : Direction.values()[side], null)) {
                int[] numbers = quad.getVertices();
                for (int vertex = 0; vertex + VERTEX <= numbers.length; vertex += VERTEX) {
                    float x = Float.intBitsToFloat(numbers[vertex + X]);
                    float z = Float.intBitsToFloat(numbers[vertex + Z]);
                    x0 = Math.min(x0, x);
                    z0 = Math.min(z0, z);
                    x1 = Math.max(x1, x);
                    z1 = Math.max(z1, z);
                }
            }
        }
        return x0 > x1 ? new double[] {8, 8} : new double[] {(x0 + x1) * 8, (z0 + z1) * 8};
    }

    /**
     * The things' quads, moved. Their undersides still lie on the block below and are left out with it; a side that stood at
     * the block's edge does so no longer, and is always drawn.
     */
    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data,
            @Nullable RenderType type) {
        if (side != null && side != Direction.DOWN) {
            return List.of();
        }
        List<BakedQuad> quads = new ArrayList<>();
        for (Placed thing : placed(data)) {
            if (!thing.in(type)) {
                continue;
            }
            boolean shaded = thing.model.useAmbientOcclusion(thing.look, thing.data, type == null ? RenderType.solid() : type) != TriState.FALSE;
            if (side == Direction.DOWN) {
                thing.quads(Direction.DOWN, type).forEach(quad -> quads.add(move(quad, thing, shaded)));
                continue;
            }
            for (Direction from : Direction.values()) {
                if (from != Direction.DOWN) {
                    thing.quads(from, type).forEach(quad -> quads.add(move(quad, thing, shaded)));
                }
            }
            thing.quads(null, type).forEach(quad -> quads.add(move(quad, thing, shaded)));
        }
        return quads;
    }

    /** {@code quad} moved across the block, its tint index made the thing's own. */
    private static BakedQuad move(BakedQuad quad, Placed thing, boolean shaded) {
        int[] numbers = quad.getVertices().clone();
        for (int vertex = 0; vertex + VERTEX <= numbers.length; vertex += VERTEX) {
            numbers[vertex + X] = Float.floatToRawIntBits(Float.intBitsToFloat(numbers[vertex + X]) + thing.dx);
            numbers[vertex + Z] = Float.floatToRawIntBits(Float.intBitsToFloat(numbers[vertex + Z]) + thing.dz);
        }
        return new BakedQuad(numbers, quad.isTinted() ? thing.tints + Math.min(quad.getTintIndex(), TINTS - 1) : -1, quad.getDirection(),
                quad.getSprite(), quad.isShade(), shaded && quad.hasAmbientOcclusion());
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        List<Placed> placed = placed(data);
        return placed.isEmpty() ? super.getRenderTypes(state, random, data)
                : ChunkRenderTypeSet.union(placed.stream().map(thing -> thing.model.getRenderTypes(thing.look, thing.random(), thing.data)).toList());
    }

    /** The bits of a broken set are the first thing's. */
    @Override
    public TextureAtlasSprite getParticleIcon(ModelData data) {
        List<Placed> placed = placed(data);
        return placed.isEmpty() ? super.getParticleIcon(data) : placed.getFirst().model.getParticleIcon(placed.getFirst().data);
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
                    List<Shown> shown = shown(level, pos, level.getModelData(pos));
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
                    return thing.look() == null ? -1 : Minecraft.getInstance().getBlockColors().getColor(thing.look(), level, pos, index);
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

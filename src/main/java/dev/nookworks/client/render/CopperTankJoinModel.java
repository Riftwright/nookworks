package dev.nookworks.client.render;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.fluid.LineContent;
import dev.nookworks.fluid.WindowFluid;
import dev.nookworks.registry.ModBlocks;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

/**
 * Copper Tanks one on another drawn as one tank, as they are one ({@link dev.nookworks.fluid.CopperTankColumn}; the look
 * the user set for nookTechnology's, 2026-10-31: stacked, each one's black plinth and lid between them read as a pile of
 * tanks - 「土台の黒いところをけして、代わりに上下でうまく繋がるように、繋がってるって分かるように」): a tank with one over it
 * drops its lid, one with one under it its plinth, and where two meet a riveted copper collar a half pixel proud of the
 * vessel shows the joint - the joined bodies (tools/gen_machine_models.py's copper_tank_join) in place of the plain one,
 * the sight glass left as it is.
 *
 * <p>Two tanks are drawn joined where one of them is empty or both hold the same liquid - the liquid itself, which the
 * client is told for its window ({@link WindowFluid}), not the window's picture: wood vinegar, coal tar and creosote all
 * show the window's "other" picture, and were drawn joined though they are two tanks (nookTechnology's first look,
 * 2026-12-01). What is not drawn: a run of more than sixteen cut into columns (the chunk being drawn sees only the blocks
 * near it), and tanks of strangers on either side of a claim's edge (the client does not know owners) - both drawn as
 * one.
 *
 * <p>PORT: 26.3 hands its models out in parts and puts a joined body in the plain one's place. 1.21.1's model gives its
 * quads at once, so the plain body's quads are told by what they are - the plain body, the one part of the blockstate
 * that is always drawn and never turned, is baked on its own too - and left out, the joined body's given instead. How a
 * tank is joined is looked up once a build, in {@link #getModelData}.
 */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class CopperTankJoinModel extends BakedModelWrapper<BakedModel> {
    private static final List<String> JOINS = List.of("bottom", "middle", "top");
    private static final ModelResourceLocation PLAIN = ModelResourceLocation.standalone(Nookworks.id("block/copper_tank"));
    private static final List<ModelResourceLocation> JOINED = JOINS.stream()
            .map(name -> ModelResourceLocation.standalone(joinId(name))).toList();
    /** What a tank holding another mod's liquid is joined by before the client is told which: nothing but an empty tank. */
    private static final Object UNTOLD = new Object();
    /** Which of the joined bodies a tank is drawn with; none for the plain one. */
    private static final ModelProperty<Integer> JOIN = new ModelProperty<>();

    private final BakedModel plain;
    /** The joined bodies: with a tank over it only, with one over and under it, with one under it only. */
    private final List<BakedModel> joined;

    private CopperTankJoinModel(BakedModel model, BakedModel plain, List<BakedModel> joined) {
        super(model);
        this.plain = plain;
        this.joined = joined;
    }

    private static ResourceLocation joinId(String name) {
        return Nookworks.id("block/copper_tank_join/" + name);
    }

    @SubscribeEvent
    static void models(ModelEvent.RegisterAdditional event) {
        event.register(PLAIN);
        JOINED.forEach(event::register);
    }

    @SubscribeEvent
    static void wrap(ModelEvent.ModifyBakingResult event) {
        Map<ModelResourceLocation, BakedModel> models = event.getModels();
        BakedModel plain = models.get(PLAIN);
        List<BakedModel> joined = new ArrayList<>();
        for (ModelResourceLocation at : JOINED) {
            BakedModel body = models.get(at);
            if (body == null || plain == null) {
                return; // a pack took them away: every tank drawn as it stands alone
            }
            joined.add(body);
        }
        for (BlockState state : ModBlocks.COPPER_TANK.get().getStateDefinition().getPossibleStates()) {
            ModelResourceLocation at = BlockModelShaper.stateToModelLocation(state);
            BakedModel model = models.get(at);
            if (model != null) {
                models.put(at, new CopperTankJoinModel(model, plain, joined));
            }
        }
    }

    /**
     * What the tank at {@code pos} holds, as tanks are joined by it: null for none (it joins any), its window's content
     * where that names one liquid, the liquid itself for "other" ({@link #UNTOLD} until the client is told it).
     */
    private static @Nullable Object held(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        LineContent content = state.getValue(LineContent.PROPERTY);
        if (content == LineContent.EMPTY) {
            return null;
        }
        if (content != LineContent.OTHER) {
            return content;
        }
        Fluid fluid = level.getBlockEntity(pos) instanceof WindowFluid window ? window.windowFluid() : Fluids.EMPTY;
        return fluid == Fluids.EMPTY ? UNTOLD : fluid;
    }

    /** Whether the tank at {@code pos} is joined to one on its {@code side}: a Copper Tank holding the same liquid, or one of them none. */
    static boolean joins(BlockAndTintGetter level, BlockPos pos, BlockState state, Direction side) {
        BlockPos at = pos.relative(side);
        BlockState other = level.getBlockState(at);
        if (!other.is(ModBlocks.COPPER_TANK.get()) || !state.hasProperty(LineContent.PROPERTY) || !other.hasProperty(LineContent.PROPERTY)) {
            return false;
        }
        Object mine = held(level, pos, state);
        Object theirs = held(level, at, other);
        return mine == null || theirs == null || mine != UNTOLD && mine.equals(theirs);
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData modelData) {
        ModelData data = super.getModelData(level, pos, state, modelData);
        boolean over = joins(level, pos, state, Direction.UP);
        boolean under = joins(level, pos, state, Direction.DOWN);
        return over || under ? data.derive().with(JOIN, over && under ? 1 : over ? 0 : 2).build() : data;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data,
            @Nullable RenderType type) {
        List<BakedQuad> own = super.getQuads(state, side, random, data, type);
        Integer join = data.get(JOIN);
        if (join == null || state == null) {
            return own;
        }
        List<BakedQuad> body = this.plain.getQuads(state, side, random, ModelData.EMPTY, null);
        List<BakedQuad> quads = new ArrayList<>(own.size());
        for (BakedQuad quad : own) {
            if (!among(body, quad)) {
                quads.add(quad);
            }
        }
        BakedModel instead = this.joined.get(join);
        if (type == null || instead.getRenderTypes(state, random, ModelData.EMPTY).contains(type)) {
            quads.addAll(instead.getQuads(state, side, random, ModelData.EMPTY, type));
        }
        return quads;
    }

    private static boolean among(List<BakedQuad> body, BakedQuad quad) {
        for (BakedQuad plain : body) {
            if (plain == quad || plain.getDirection() == quad.getDirection() && Arrays.equals(plain.getVertices(), quad.getVertices())) {
                return true;
            }
        }
        return false;
    }
}

package dev.nookworks.client.render;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.fluid.LineContent;
import dev.nookworks.fluid.WindowFluid;
import dev.nookworks.registry.ModBlocks;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.DelegateBlockStateModel;
import net.neoforged.neoforge.client.model.standalone.SimpleUnbakedStandaloneModel;
import net.neoforged.neoforge.client.model.standalone.StandaloneModelKey;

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
 */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class CopperTankJoinModel extends DelegateBlockStateModel {
    private static final List<String> JOINS = List.of("bottom", "middle", "top");
    private static final List<StandaloneModelKey<BlockStateModelPart>> KEYS = JOINS.stream()
            .map(name -> new StandaloneModelKey<BlockStateModelPart>(() -> Nookworks.MODID + ":copper_tank_join/" + name)).toList();
    /** The plain body's texture, by which its part is told from the sight glass's and the pipe ports'. */
    private static final Identifier BODY = Nookworks.id("block/copper_tank_side");
    /** What a tank holding another mod's liquid is joined by before the client is told which: nothing but an empty tank. */
    private static final Object UNTOLD = new Object();

    /** The joined bodies: with a tank over it only, with one over and under it, with one under it only. */
    private final List<BlockStateModelPart> joined;

    private CopperTankJoinModel(BlockStateModel delegate, List<BlockStateModelPart> joined) {
        super(delegate);
        this.joined = joined;
    }

    @SubscribeEvent
    static void models(ModelEvent.RegisterStandalone event) {
        for (int i = 0; i < JOINS.size(); i++) {
            event.register(KEYS.get(i), SimpleUnbakedStandaloneModel.simpleModelWrapper(Nookworks.id("block/copper_tank_join/" + JOINS.get(i))));
        }
    }

    @SubscribeEvent
    static void wrap(ModelEvent.ModifyBakingResult event) {
        List<BlockStateModelPart> joined = new ArrayList<>();
        for (StandaloneModelKey<BlockStateModelPart> key : KEYS) {
            BlockStateModelPart part = event.getBakingResult().standaloneModels().get(key);
            if (part == null) {
                return; // a pack took them away: every tank drawn as it stands alone
            }
            joined.add(part);
        }
        event.getBakingResult().blockStateModels().replaceAll((state, model) ->
                state.is(ModBlocks.COPPER_TANK.get()) ? new CopperTankJoinModel(model, joined) : model);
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
    public void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, List<BlockStateModelPart> out) {
        boolean over = joins(level, pos, state, Direction.UP);
        boolean under = joins(level, pos, state, Direction.DOWN);
        if (!over && !under) {
            super.collectParts(level, pos, state, random, out);
            return;
        }
        BlockStateModelPart body = this.joined.get(over && under ? 1 : over ? 0 : 2);
        List<BlockStateModelPart> own = new ArrayList<>();
        super.collectParts(level, pos, state, random, own);
        for (BlockStateModelPart part : own) {
            out.add(BODY.equals(part.particleMaterial().sprite().contents().name()) ? body : part);
        }
    }
}

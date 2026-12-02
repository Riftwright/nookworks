package dev.nookworks.client.dev;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.MultiPartBakedModel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Checks of the loaded block models, run from the agent client ({@code clientcheck multipart}): a test server loads no
 * model. Development only.
 */
public final class ModelChecks {
    private ModelChecks() {}

    /**
     * Each multipart block - ours, the add-on's, the game's own - has one baked model for all its states
     * (mixin.client.MultiPartBakeMixin), not one a state.
     */
    public static List<String> multipartShared() {
        var shaper = Minecraft.getInstance().getModelManager().getBlockModelShaper();
        List<String> problems = new ArrayList<>();
        int blocks = 0;
        int ours = 0;
        int states = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
            if (!(shaper.getBlockModel(block.defaultBlockState()) instanceof MultiPartBakedModel)) {
                continue;
            }
            Set<BakedModel> models = Collections.newSetFromMap(new IdentityHashMap<>());
            List<BlockState> possible = block.getStateDefinition().getPossibleStates();
            for (BlockState state : possible) {
                models.add(shaper.getBlockModel(state));
            }
            blocks++;
            states += possible.size();
            if (id.getNamespace().equals("nookworks") || id.getNamespace().equals("nooktech")) {
                ours++;
            }
            if (models.size() != 1) {
                problems.add(id + ": " + models.size() + " models for " + possible.size() + " states");
            }
        }
        if (ours == 0) {
            problems.add("no multipart block of ours found");
        }
        dev.nookworks.Nookworks.LOGGER.info("[agent-input] {} multipart blocks ({} of ours), {} states, one model each", blocks, ours, states);
        return problems;
    }
}

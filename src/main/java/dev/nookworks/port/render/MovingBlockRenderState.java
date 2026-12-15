package dev.nookworks.port.render;

import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.RenderTypeHelper;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * 26.3's {@code MovingBlockRenderState}: a block drawn away from its cell as the world would draw it in a cell -
 * {@link #blockPos}'s tint and light, shaded by its neighbours there. 1.21.1 draws it as its falling block renderer does,
 * from the client's world; the biome and light engine 26.3 is handed are the world's own here.
 */
public class MovingBlockRenderState {
    public BlockPos randomSeedPos = BlockPos.ZERO;
    public BlockPos blockPos = BlockPos.ZERO;
    public BlockState blockState = Blocks.AIR.defaultBlockState();
    public @Nullable Holder<Biome> biome;

    /** The block entity a tint of the block finds at {@code pos}: none, unless the one drawing says so; the world's then. */
    public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    void submit(PoseStack poseStack, MultiBufferSource buffers) {
        ClientLevel world = Minecraft.getInstance().level;
        if (world == null) {
            return;
        }
        BlockAndTintGetter level = new Seen(world);
        BlockRenderDispatcher dispatcher = Minecraft.getInstance().getBlockRenderer();
        BakedModel model = dispatcher.getBlockModel(this.blockState);
        long seed = this.blockState.getSeed(this.randomSeedPos);
        for (RenderType type : model.getRenderTypes(this.blockState, RandomSource.create(seed), ModelData.EMPTY)) {
            dispatcher.getModelRenderer().tesselateBlock(level, model, this.blockState, this.blockPos, poseStack,
                    buffers.getBuffer(RenderTypeHelper.getMovingBlockRenderType(type)), false, RandomSource.create(), seed,
                    OverlayTexture.NO_OVERLAY, ModelData.EMPTY, type);
        }
    }

    /** The client's world, with {@link #getBlockEntity} asked first. */
    private final class Seen implements BlockAndTintGetter {
        private final ClientLevel world;

        Seen(ClientLevel world) {
            this.world = world;
        }

        @Override
        public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
            BlockEntity own = MovingBlockRenderState.this.getBlockEntity(pos);
            return own != null ? own : this.world.getBlockEntity(pos);
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            return this.world.getBlockState(pos);
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return this.world.getFluidState(pos);
        }

        @Override
        public float getShade(Direction direction, boolean shade) {
            return this.world.getShade(direction, shade);
        }

        @Override
        public float getShade(float x, float y, float z, boolean shade) {
            return this.world.getShade(x, y, z, shade);
        }

        @Override
        public LevelLightEngine getLightEngine() {
            return this.world.getLightEngine();
        }

        @Override
        public int getBlockTint(BlockPos pos, ColorResolver colour) {
            return this.world.getBlockTint(pos, colour);
        }

        @Override
        public int getHeight() {
            return this.world.getHeight();
        }

        @Override
        public int getMinBuildHeight() {
            return this.world.getMinBuildHeight();
        }
    }
}

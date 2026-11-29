package dev.nookworks.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import dev.nookworks.port.render.RegisterColorHandlersEvent;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * PORT: the bits a block throws when broken, walked or landed on are tinted as 26.3 tints them: by the block's
 * {@code colorAsTerrainParticle} (dev.nookworks.port.render.BlockTintSource), not by its colour in the world. 26.3 asks
 * that of every block; 1.21.1 takes the block's colour at tint index 0, so a Sight Glass's brass bits came out dark blue
 * (water's tint), black with coal tar, and a Copper Tank's and set-down bottles' in their liquid's colour. Only the
 * blocks registered through the port's tint sources are asked; every other block keeps 1.21.1's colour.
 */
@Mixin(TerrainParticle.class)
abstract class TerrainParticleTintMixin {
    @WrapOperation(method = "<init>(Lnet/minecraft/client/multiplayer/ClientLevel;DDDDDDLnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/color/block/BlockColors;getColor(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;I)I"))
    private int nookworks$particleTint(BlockColors colors, BlockState state, BlockAndTintGetter level, BlockPos pos, int tintIndex,
            Operation<Integer> original) {
        Integer ours = tintIndex == 0 ? RegisterColorHandlersEvent.BlockTintSources.terrainParticle(state, level, pos) : null;
        return ours != null ? ours : original.call(colors, state, level, pos, tintIndex);
    }
}

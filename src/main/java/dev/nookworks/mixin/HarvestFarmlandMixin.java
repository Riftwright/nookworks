package dev.nookworks.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.nookworks.block.FertileSoilBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.behavior.HarvestFarmland;

/** A farmer sows Nourished Soil that is tilled, as he does farmland: loose, it is kept for saplings and flowers. */
@Mixin(HarvestFarmland.class)
abstract class HarvestFarmlandMixin {
    @ModifyReturnValue(method = "validPos(Lnet/minecraft/core/BlockPos;Lnet/minecraft/server/level/ServerLevel;)Z", at = @At("RETURN"))
    private boolean nookworks$tilledAlone(boolean valid, BlockPos pos, ServerLevel level) {
        return valid && !(level.getBlockState(pos).isAir() && FertileSoilBlock.loose(level.getBlockState(pos.below())));
    }
}

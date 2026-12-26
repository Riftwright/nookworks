package dev.nookworks.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.google.common.collect.ImmutableSet;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import dev.nookworks.block.FertileSoilBlock;
import net.minecraft.world.entity.ai.sensing.SecondaryPoiSensor;
import net.minecraft.world.level.block.Blocks;

/**
 * A farmer works a field only with farmland near him, and vanilla's own block alone counts, not NeoForge's
 * #neoforge:villager_farmlands, which he sows by: a field of nothing but Nourished Soil was never tended.
 */
@Mixin(SecondaryPoiSensor.class)
abstract class SecondaryPoiSensorMixin {
    @WrapOperation(method = "doTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/npc/villager/Villager;)V",
            at = @At(value = "INVOKE", target = "Lcom/google/common/collect/ImmutableSet;contains(Ljava/lang/Object;)Z"))
    private boolean nookworks$nourishedSoil(ImmutableSet<?> worked, Object block, Operation<Boolean> original) {
        return original.call(worked, block) || block instanceof FertileSoilBlock && original.call(worked, Blocks.FARMLAND);
    }
}

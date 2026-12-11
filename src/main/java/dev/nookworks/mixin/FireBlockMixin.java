package dev.nookworks.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import dev.nookworks.feature.Fireproofing;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Coated blocks (see {@link Fireproofing}) never burn away, never feed fire spread and cannot hold fire. */
@Mixin(FireBlock.class)
abstract class FireBlockMixin {
    @Inject(method = "checkBurnOut", at = @At("HEAD"), cancellable = true)
    private void nookworks$coatedDoesNotBurnOut(Level level, BlockPos pos, int chance, RandomSource random, int age,
            Direction face, CallbackInfo ci) {
        if (Fireproofing.isCoated(level, pos)) {
            ci.cancel();
        }
    }

    @WrapOperation(method = "getIgniteOdds(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)I",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getIgniteOdds(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)I"))
    private int nookworks$coatedDoesNotSpreadFire(BlockState state, BlockGetter level, BlockPos pos, Direction face,
            Operation<Integer> original) {
        return Fireproofing.isCoated(level, pos) ? 0 : original.call(state, level, pos, face);
    }

    /**
     * NeoForge 26.4 (26.4.0.16-beta) moved FireBlock's canCatchFire to {@code FireBlockExtension.canBurn}, a default
     * method of an interface, which a mixin on FireBlock cannot reach: each of FireBlock's own asks is wrapped instead.
     */
    @WrapOperation(method = {"getStateForPlacement(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;",
            "tick", "isValidFireLocation"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/FireBlock;canBurn(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z"))
    private boolean nookworks$coatedCannotCatchFire(FireBlock fire, BlockGetter level, BlockPos pos, Direction face, Operation<Boolean> original) {
        return !Fireproofing.isCoated(level, pos) && original.call(fire, level, pos, face);
    }
}

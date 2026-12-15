package dev.nookworks.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.nookworks.feature.ExtraBreaks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Holds back the crumble-and-sound of the blocks a fell or a sweep breaks beyond its nearest few, and of what falls off
 * with them (vines, cocoa), while {@link ExtraBreaks#quietly} runs: every block's break, however it comes, is told to the
 * players near through here (level event 2001), and a felled jungle giant's ran the client's sounds out.
 * <p>
 * PORT: 1.21.1's levelEvent takes the Player it leaves out, where 26.3's takes an Entity.
 */
@Mixin(ServerLevel.class)
abstract class ServerLevelBreakEffectsMixin {
    @Inject(method = "levelEvent(Lnet/minecraft/world/entity/player/Player;ILnet/minecraft/core/BlockPos;I)V", at = @At("HEAD"),
            cancellable = true)
    private void nookworks$quietBreaks(@Nullable Player source, int type, BlockPos pos, int data, CallbackInfo ci) {
        if (ExtraBreaks.holdsBack(type, pos)) {
            ci.cancel();
        }
    }
}

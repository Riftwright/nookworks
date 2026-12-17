package dev.nookworks.mixin.compat.industrialforegoing;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.buuz135.industrial.utils.apihandlers.plant.SweetBerriesPlantRecollectable;

import dev.nookworks.crop.RiceBlock;
import dev.nookworks.crop.RicePaniclesBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Industrial Foregoing's Plant Gatherer knows a sweet berry bush by its age alone (0 to 3, at 3), so our rice, grown up
 * or with green heads on it, was a bush to it and went whole, plant and water. Its harvest is ours to say
 * ({@link dev.nookworks.compat.industrialforegoing.IndustrialForegoingCompat}). Added only with Industrial Foregoing
 * installed (CompatMixins).
 */
@Mixin(value = SweetBerriesPlantRecollectable.class, remap = false)
abstract class SweetBerriesMixin {
    @Inject(method = "canBeHarvested", at = @At("HEAD"), cancellable = true)
    private void nookworks$riceIsNoBush(Level level, BlockPos pos, BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (state.getBlock() instanceof RiceBlock || state.getBlock() instanceof RicePaniclesBlock) {
            cir.setReturnValue(false);
        }
    }
}

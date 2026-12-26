package dev.nookworks.mixin;

import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.nookworks.punchingbag.PunchingBagEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.warden.Warden;

/**
 * A Warden goes for whatever living thing it hears, an armour stand and its own kind aside: not for a Punching Bag, which
 * the other mobs let be by what it says of itself. PORT: 26.3's asks the bag too whether they are on one side; 1.21.1's
 * asks only the Warden's own team.
 */
@Mixin(Warden.class)
abstract class WardenMixin {
    @Inject(method = "canTargetEntity", at = @At("HEAD"), cancellable = true)
    private void nookworks$notABag(@Nullable Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (entity instanceof PunchingBagEntity) {
            cir.setReturnValue(false);
        }
    }
}

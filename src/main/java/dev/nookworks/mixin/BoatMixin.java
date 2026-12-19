package dev.nookworks.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.nookworks.rope.ChestVehicles;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.Boat;

/**
 * PORT: a boat that breaks as it lands from high (1.21.1's does, 26.3's does not) goes by {@code kill()} and not by
 * {@code destroy}, where {@link ChestBoatMixin} drops the rope of a tied chest: dropped here too, with its planks. Where
 * another mod has written the landing over, the rope goes as it did rather than the game not starting ({@code require = 0}).
 */
@Mixin(Boat.class)
public abstract class BoatMixin {
    @Inject(method = "checkFallDamage", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/vehicle/Boat;kill()V"))
    private void nookworks$ropeAsItLands(CallbackInfo ci) {
        Entity boat = (Entity) (Object) this;
        if (boat.level() instanceof ServerLevel level) {
            ChestVehicles.broken(level, boat);
        }
    }
}

package dev.nookworks.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.nookworks.NookworksConfig;
import net.minecraft.core.Holder;
import net.minecraft.world.level.saveddata.maps.MapDecorationType;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

/**
 * However far one is off an ordinary map, one's dot stays at its edge, the small one an explorer's map has (the user,
 * 2026-12-30: 「変えていいよ」): vanilla drops it at two and a half maps' breadth, where the way back is hardest to tell. The
 * dot alone; a banner is marked where the map shows it. {@code dev.nookworks.client.MapLight} falls from it.
 */
@Mixin(MapItemSavedData.class)
abstract class MapItemSavedDataMixin {
    @Inject(method = "decorationTypeForPlayerOutsideMap", at = @At("RETURN"), cancellable = true)
    private void nookworks$farOff(float right, float down, CallbackInfoReturnable<Holder<MapDecorationType>> cir) {
        if (cir.getReturnValue() == null && NookworksConfig.SPEC.isLoaded() && NookworksConfig.FAR_MAP_DOTS.get()) {
            cir.setReturnValue(MapDecorationTypes.PLAYER_OFF_LIMITS);
        }
    }
}

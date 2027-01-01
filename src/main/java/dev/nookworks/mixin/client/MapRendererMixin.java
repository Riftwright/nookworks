package dev.nookworks.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.blaze3d.vertex.PoseStack;

import dev.nookworks.client.MapLight;
import net.minecraft.client.renderer.MapRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.MapRenderState;

/**
 * One's own marker on a map in the hand throws a light the way one faces ({@link MapLight}). NeoForge has a renderer for a
 * marker's kind, but one alone: a second mod that asks for the players' ends the game as it starts.
 */
@Mixin(MapRenderer.class)
abstract class MapRendererMixin {
    @Inject(method = "submit", at = @At("TAIL"))
    private void nookworks$light(MapRenderState map, PoseStack pose, SubmitNodeCollector collector, boolean onlyFrame, int light, CallbackInfo ci) {
        if (!onlyFrame) {
            MapLight.draw(map, pose, collector, light);
        }
    }
}

package dev.nookworks.mixin.client;

import org.lwjgl.sdl.SDLEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.mojang.renderpearl.backend.opengl.GlBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanBackend;

/**
 * What the system has told the game's windows is read before another window is made. NeoForge's loading window is up while
 * the game makes its own, and a click that brings it to the front waits until somebody reads it. Read within SDL's making
 * of a window (3.4.14, Windows), it sends SDL to the clipboard by way of its newest window, the one being made, which
 * holds nothing yet: the game died there, with no crash report (docs/gotchas.md, SDL3.dll+15d921).
 */
@Mixin({GlBackend.class, VulkanBackend.class})
abstract class GpuBackendMixin {
    @Inject(method = "createWindow", at = @At(value = "INVOKE", target = "Lorg/lwjgl/sdl/SDLVideo;SDL_CreateWindow(Ljava/lang/CharSequence;IIJ)J"))
    private void nookworks$readFirst(CallbackInfoReturnable<Long> made) {
        SDLEvents.SDL_PumpEvents();
    }
}

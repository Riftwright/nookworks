package dev.nookworks.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import dev.nookworks.client.ChristmasChests;
import net.minecraft.client.renderer.blockentity.ChestRenderer;

/** A chest standing in the world keeps its usual look over Christmas where the player says so ({@link ChristmasChests}). */
@Mixin(ChestRenderer.class)
abstract class ChestRendererMixin {
    @ModifyVariable(method = "getChestMaterial", at = @At("HEAD"), argsOnly = true)
    private static boolean nookworks$usualLook(boolean presents) {
        return presents && !ChristmasChests.usualLook();
    }
}

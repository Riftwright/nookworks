package dev.nookworks.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.nookworks.client.ChristmasChests;
import net.minecraft.client.renderer.block.model.properties.conditional.IsXmas;

/** A chest drawn as a block model (a minecart's) keeps its usual look over Christmas where the player says so ({@link ChristmasChests}). */
@Mixin(IsXmas.class)
abstract class IsXmasMixin {
    @ModifyReturnValue(method = "get", at = @At("RETURN"))
    private boolean nookworks$usualLook(boolean presents) {
        return presents && !ChristmasChests.usualLook();
    }
}

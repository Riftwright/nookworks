package dev.nookworks.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import dev.nookworks.client.ChristmasChests;
import net.minecraft.client.renderer.Sheets;

/** A chest keeps its usual look over Christmas where the player says so, wherever it is drawn ({@link ChristmasChests}). */
@Mixin(Sheets.class)
abstract class SheetsMixin {
    @ModifyVariable(method = "chooseMaterial(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/level/block/state/properties/ChestType;Z)Lnet/minecraft/client/resources/model/Material;",
            at = @At("HEAD"), argsOnly = true)
    private static boolean nookworks$usualLook(boolean presents) {
        return ChristmasChests.presents(presents, ChristmasChests.usualLook());
    }
}

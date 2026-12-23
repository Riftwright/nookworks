package dev.nookworks.mixin.client;

import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;

import dev.nookworks.client.ChristmasChests;
import net.minecraft.client.renderer.item.properties.select.LocalTime;
import net.minecraft.world.item.ItemStack;

/** A chest as an item (in a slot, in the hand) keeps its usual look over Christmas where the player says so ({@link ChristmasChests}). */
@Mixin(LocalTime.class)
abstract class LocalTimeMixin {
    @ModifyReturnValue(at = @At("RETURN"),
            method = "get(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/world/entity/LivingEntity;ILnet/minecraft/world/item/ItemDisplayContext;)Ljava/lang/String;")
    private @Nullable String nookworks$usualLook(@Nullable String day, @Local(argsOnly = true) ItemStack stack) {
        return day == null ? null : ChristmasChests.dayFor(stack, day, ChristmasChests.usualLook());
    }
}

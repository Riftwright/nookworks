package dev.nookworks.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.nookworks.rope.ChestVehicles;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.transfer.item.ContainerOrHandler;
import net.neoforged.neoforge.transfer.item.VanillaInventoryCodeHooks;

/**
 * A chest boat or chest minecart whose chest is tied up with rope (ChestVehicles) is no container to whatever looks for one
 * there, but a thing with no room: it is taken as a container itself, not through the item capability that keeps the pipes
 * out, so it is told here. One untied beside it is found the next time round.
 * <p>
 * Here, where NeoForge looks for one, and not only in the hopper's own method that asks: Lithium's hoppers go round that
 * one, and emptied a tied chest (the review of 2026-12-24). To vanilla's own there is nothing at all: HopperBlockEntityMixin.
 */
@Mixin(VanillaInventoryCodeHooks.class)
abstract class VanillaInventoryCodeHooksMixin {
    @ModifyReturnValue(method = "getEntityContainerOrHandler(Lnet/minecraft/world/level/Level;DDDLnet/minecraft/core/Direction;)Lnet/neoforged/neoforge/transfer/item/ContainerOrHandler;",
            at = @At("RETURN"))
    private static ContainerOrHandler nookworks$notTied(ContainerOrHandler found) {
        return found.container() instanceof Entity entity && ChestVehicles.isTied(entity) ? ChestVehicles.KEPT_SHUT : found;
    }
}

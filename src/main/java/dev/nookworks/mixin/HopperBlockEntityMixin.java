package dev.nookworks.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.nookworks.rope.ChestVehicles;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.neoforged.neoforge.transfer.item.ContainerOrHandler;

/**
 * A hopper, a hopper minecart, a dropper or a crafter finds nothing at a chest boat or chest minecart whose chest is tied up
 * with rope, as it finds nothing in a tied load: a dropper throws its thing out, and a hopper takes up what lies there. What
 * NeoForge answers (VanillaInventoryCodeHooksMixin) is a container with no room, for the machines that would wait at one.
 * The second method is where a hopper looks above itself: Lithium's asks NeoForge from inside it.
 */
@Mixin(HopperBlockEntity.class)
abstract class HopperBlockEntityMixin {
    @ModifyReturnValue(method = {
            "getContainerOrHandlerAt(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;DDDLnet/minecraft/core/Direction;)Lnet/neoforged/neoforge/transfer/item/ContainerOrHandler;",
            "getSourceContainerOrHandler(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/block/entity/Hopper;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Lnet/neoforged/neoforge/transfer/item/ContainerOrHandler;"},
            at = @At("RETURN"))
    private static ContainerOrHandler nookworks$nothingTied(ContainerOrHandler found) {
        return found == ChestVehicles.KEPT_SHUT ? ContainerOrHandler.EMPTY : found;
    }
}

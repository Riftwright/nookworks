package dev.nookworks.mixin;

import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import dev.nookworks.rope.ChestVehicles;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.neoforged.neoforge.transfer.item.ContainerOrHandler;

/**
 * A hopper, a hopper minecart or a dropper finds nothing in a chest boat or chest minecart whose chest is tied up with
 * rope (ChestVehicles), as it finds nothing in a tied load: it takes such a vehicle as a container itself, not through
 * the item capability that keeps the pipes out, so it is told here. One untied beside it is found the next time round.
 */
@Mixin(HopperBlockEntity.class)
abstract class HopperBlockEntityMixin {
    @WrapOperation(method = "getContainerOrHandlerAt(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;DDDLnet/minecraft/core/Direction;)Lnet/neoforged/neoforge/transfer/item/ContainerOrHandler;",
            at = @At(value = "INVOKE", target = "Lnet/neoforged/neoforge/transfer/item/VanillaInventoryCodeHooks;getEntityContainerOrHandler(Lnet/minecraft/world/level/Level;DDDLnet/minecraft/core/Direction;)Lnet/neoforged/neoforge/transfer/item/ContainerOrHandler;"))
    private static ContainerOrHandler nookworks$notTied(Level level, double x, double y, double z, @Nullable Direction side, Operation<ContainerOrHandler> original) {
        ContainerOrHandler found = original.call(level, x, y, z, side);
        return found.container() instanceof Entity entity && ChestVehicles.isTied(entity) ? ContainerOrHandler.EMPTY : found;
    }
}

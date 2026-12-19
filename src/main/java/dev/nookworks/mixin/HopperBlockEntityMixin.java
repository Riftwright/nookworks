package dev.nookworks.mixin;

import java.util.List;
import java.util.function.Predicate;

import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import dev.nookworks.rope.ChestVehicles;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.AABB;

/**
 * A hopper, a hopper minecart or a dropper finds nothing in a chest boat or chest minecart whose chest is tied up with
 * rope (ChestVehicles), as it finds nothing in a tied load: it takes such a vehicle as a container itself, not through
 * the item capability that keeps the pipes out, so it is told here. PORT: NeoForge 21.1 asks an entity there for its
 * capability first, and is told the same in mixin/VanillaInventoryCodeHooksMixin.
 */
@Mixin(HopperBlockEntity.class)
abstract class HopperBlockEntityMixin {
    @WrapOperation(method = "getEntityContainer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;"
                    + "Ljava/util/function/Predicate;)Ljava/util/List;"))
    private static List<Entity> nookworks$notTied(Level level, @Nullable Entity except, AABB box, Predicate<? super Entity> filter,
            Operation<List<Entity>> original) {
        return ChestVehicles.untied(original.call(level, except, box, filter));
    }
}

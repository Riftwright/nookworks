package dev.nookworks.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.nookworks.feature.CarpetUnderlay;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A laid carpet gives way to a bed, chair, stool, bench or desk a player places onto it, as grass does: it goes into the
 * carpet's square, by a click on its top or aimed into its square from a side, and {@link CarpetUnderlay} keeps the carpet
 * under it. Anything else keeps vanilla's placing one square up.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class BlockStateCarpetMixin {
    @ModifyReturnValue(method = "canBeReplaced(Lnet/minecraft/world/item/context/BlockPlaceContext;)Z", at = @At("RETURN"))
    private boolean nookworks$ontoCarpet(boolean replaced, BlockPlaceContext context) {
        return replaced || CarpetUnderlay.takes((BlockState) (Object) this, context);
    }
}

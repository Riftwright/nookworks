package dev.nookworks.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.dispenser.IgniteDispenseBehavior;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ItemAbilities;

/**
 * A dispenser's flint and steel lights a block as the block says it is lit. NeoForge's 26.4 builds (26.4.0.0-beta too) ask the block
 * what it becomes (the fire-starting ability) and then set {@code lit} on the block as it was instead, which throws -
 * stopping the server - for a block lit by turning into another (an Unlit Lantern becomes a Lantern), and skips what else
 * lighting changes. Here the block's own answer is used, as 26.3 did. Once NeoForge sets that answer itself this hook finds
 * no place, and the test run's injection count says it can go.
 */
@Mixin(IgniteDispenseBehavior.class)
abstract class IgniteDispenseBehaviorMixin {
    @WrapOperation(method = "tryIgnite", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;setValue(Lnet/minecraft/world/level/block/state/properties/Property;Ljava/lang/Comparable;)Ljava/lang/Object;"))
    private static Object nookworks$litAsTheBlockSays(BlockState target, Property<?> property, Comparable<?> value, Operation<Object> original,
            @Local(argsOnly = true) ItemStack dispensed, @Local(argsOnly = true) ServerLevel level,
            @Local(argsOnly = true) BlockPos pos, @Local(argsOnly = true) Direction facing) {
        UseOnContext context = new UseOnContext(level, null, InteractionHand.MAIN_HAND, dispensed,
                new BlockHitResult(Vec3.atCenterOf(pos), facing.getOpposite(), pos, false));
        BlockState lit = target.getToolModifiedState(context, ItemAbilities.FIRESTARTER_LIGHT, true);
        return lit != null ? lit : original.call(target, property, value);
    }
}

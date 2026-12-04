package dev.nookworks.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * What the Fine Shears need of a mob that vanilla keeps to the class ({@code dev.nookworks.item.WoolShearsItem}): taking
 * off its saddle, harness, carpet or armor as vanilla's shears do, on a mob on a lead - where the Fine Shears do the
 * click themselves, so as not to cut the lead as vanilla's click does first.
 */
@Mixin(Mob.class)
public interface MobAccessor {
    @Invoker("canShearEquipment")
    boolean nookworks$canShearEquipment(Player player);

    @Invoker("attemptToShearEquipment")
    boolean nookworks$attemptToShearEquipment(Player player, InteractionHand hand, ItemStack heldItem);
}

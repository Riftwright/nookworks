package dev.nookworks.mixin;

import java.util.List;

import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.nookworks.rope.ChestVehicles;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecartContainer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.IShearable;

/**
 * A chest minecart whose chest is tied up with rope (ChestVehicles): untied by a dispenser firing shears at it, as a tied
 * load is; broken, its rope dropped with the rest. (On the container minecarts' class, the one that breaks: a hopper
 * minecart's is never tied, and says so.)
 */
@Mixin(AbstractMinecartContainer.class)
public abstract class AbstractMinecartContainerMixin implements IShearable {
    @Inject(method = "destroy(Lnet/minecraft/world/damagesource/DamageSource;)V", at = @At("HEAD"))
    private void nookworks$dropRope(DamageSource source, CallbackInfo ci) {
        Entity cart = (Entity) (Object) this;
        if (cart.level() instanceof ServerLevel level) {
            ChestVehicles.broken(level, cart);
        }
    }

    /** However it is asked to open (a lead in hand on a minecart, another mod's key), a tied chest has no screen. */
    @Inject(method = "createMenu(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/inventory/AbstractContainerMenu;",
            at = @At("HEAD"), cancellable = true)
    private void nookworks$noScreen(int containerId, Inventory inventory, Player player, CallbackInfoReturnable<AbstractContainerMenu> cir) {
        if (ChestVehicles.isTied((Entity) (Object) this)) {
            cir.setReturnValue(null);
        }
    }

    /** One open as the chest is tied closes, as a block's does. */
    @Inject(method = "stillValid", at = @At("HEAD"), cancellable = true)
    private void nookworks$closedByRope(Player player, CallbackInfoReturnable<Boolean> cir) {
        if (ChestVehicles.isTied((Entity) (Object) this)) {
            cir.setReturnValue(false);
        }
    }

    @Override
    public boolean isShearable(@Nullable Player player, ItemStack item, Level level, BlockPos pos) {
        return level instanceof ServerLevel && ChestVehicles.isTied((Entity) (Object) this);
    }

    @Override
    public List<ItemStack> onSheared(@Nullable Player player, ItemStack item, Level level, BlockPos pos) {
        return ChestVehicles.shorn((Entity) (Object) this);
    }
}

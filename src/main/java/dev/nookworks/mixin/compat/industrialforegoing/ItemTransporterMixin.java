package dev.nookworks.mixin.compat.industrialforegoing;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import com.buuz135.industrial.block.transportstorage.transporter.TransporterItemType;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Industrial Foregoing's item Transporter stays at the first slot with something in it until that slot is empty, also
 * when the slot gives nothing: drawing from a machine of ours with cobblestone still to crush it stood at the
 * cobblestone for good and the gravel never came. Told there is nothing to be had, it goes on to the next slot. Added
 * only with Industrial Foregoing installed (CompatMixins).
 */
@Mixin(value = TransporterItemType.class, remap = false)
abstract class ItemTransporterMixin {
    @Shadow
    private int extractSlot;

    @WrapOperation(method = "update", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/neoforged/neoforge/items/IItemHandler;extractItem(IIZ)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack nookworks$pastWhatStays(IItemHandler from, int slot, int amount, boolean simulate, Operation<ItemStack> extract) {
        ItemStack given = extract.call(from, slot, amount, simulate);
        if (given.isEmpty()) {
            this.extractSlot = slot + 1 < from.getSlots() ? slot + 1 : 0;
        }
        return given;
    }
}

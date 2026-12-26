package dev.nookworks.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.nookworks.registry.ModRugs;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.item.ItemStack;

/**
 * PORT: a llama wears no carpet of ours. Until 1.21.4 it takes whatever is in {@code #minecraft:wool_carpets} on its back and
 * draws the sixteen colours it knows: one of our eight, in that tag to be sorted as a carpet, would lie on it unseen. On
 * 26.3 a carpet itself says that it is worn, and ours do not.
 */
@Mixin(Llama.class)
abstract class LlamaCarpetMixin {
    @ModifyReturnValue(method = "isBodyArmorItem", at = @At("RETURN"))
    private boolean nookworks$notOurs(boolean worn, ItemStack stack) {
        return worn && ModRugs.PLAIN_ITEMS.stream().noneMatch(stack::is);
    }
}

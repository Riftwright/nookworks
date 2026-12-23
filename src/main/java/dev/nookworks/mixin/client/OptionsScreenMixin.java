package dev.nookworks.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.nookworks.client.WorldFeaturesClient;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.screens.options.OptionsScreen;

/**
 * PORT: Options, opened in a world, gets the way to this world's settings beside the difficulty
 * ({@link WorldFeaturesClient#beside}). It goes into the screen's own layout, which places its widgets again when the
 * window changes size: NeoForge's event comes after the layout is made.
 */
@Mixin(OptionsScreen.class)
abstract class OptionsScreenMixin {
    @ModifyReturnValue(method = "createOnlineButton", at = @At("RETURN"))
    private LayoutElement nookworks$worldSettingsBeside(LayoutElement online) {
        return WorldFeaturesClient.beside(online);
    }
}

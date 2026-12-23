package dev.nookworks.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.sugar.Local;

import dev.nookworks.client.WorldFeaturesClient;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.screens.WorldOptionsScreen;

/**
 * The pause menu's World Options gets the button to this world's settings under vanilla's own general options
 * ({@link WorldFeaturesClient#addButton(GridLayout.RowHelper)}). It scrolls with them, so it goes into their grid as the
 * screen lays it out, for which NeoForge has no event.
 */
@Mixin(WorldOptionsScreen.class)
abstract class WorldOptionsScreenMixin {
    @Inject(method = "generalOptions", at = @At("TAIL"))
    private void nookworks$addWorldSettingsButton(CallbackInfo ci, @Local GridLayout.RowHelper rows) {
        WorldFeaturesClient.addButton(rows);
    }
}

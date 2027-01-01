package dev.nookworks.mixin.client;

import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;

import dev.nookworks.client.JukeboxMusic;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.MusicManager;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.SoundSource;

/** The game's music fades out while a disc is heard, and none starts over it ({@link JukeboxMusic}). */
@Mixin(MusicManager.class)
abstract class MusicManagerMixin {
    @Shadow
    @Final
    private Minecraft minecraft;
    @Shadow
    private @Nullable SoundInstance currentMusic;
    @Shadow
    private float currentGain;
    @Shadow
    private int nextSongDelay;

    /** How loud a disc is this tick, 0 where none is heard. */
    @Unique
    private float nookworks$disc;

    @Inject(method = "tick", at = @At("HEAD"))
    private void nookworks$listenForADisc(CallbackInfo ci) {
        float before = nookworks$disc;
        nookworks$disc = JukeboxMusic.heard(minecraft);
        if (currentMusic != null) {
            return;
        }
        if (nookworks$disc > 0.0F) {
            nextSongDelay = Math.max(nextSongDelay, JukeboxMusic.QUIET_AFTER);
        } else if (before > 0.0F) {
            // vanilla leaves the volume where the fading ended, and the next song would begin unheard
            currentGain = minecraft.getMusicVolume();
            minecraft.getSoundManager().updateCategoryVolume(SoundSource.MUSIC, currentGain);
        }
    }

    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;getMusicVolume()F"))
    private float nookworks$giveWay(float volume) {
        return nookworks$disc > 0.0F ? volume * JukeboxMusic.musicKeeps(nookworks$disc) : volume;
    }

    /** Music with no wait of its own, a boss's say, would not stay away for the delay alone. */
    @WrapWithCondition(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/MusicManager;startPlaying(Lnet/minecraft/sounds/Music;)V"))
    private boolean nookworks$notOverADisc(MusicManager manager, Music music) {
        return nookworks$disc <= 0.0F;
    }
}

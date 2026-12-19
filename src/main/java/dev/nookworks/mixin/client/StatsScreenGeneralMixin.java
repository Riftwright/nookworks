package dev.nookworks.mixin.client;

import java.util.Iterator;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.google.common.collect.Iterators;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import dev.nookworks.registry.ModStats;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.stats.Stat;

/**
 * The statistics screen's General list leaves out a statistic of ours while what counts it is switched off in this world
 * ({@link ModStats#shown}): vanilla lists every custom statistic there is, and a world with Nookworks switched off is to
 * look as vanilla's (the user, 2026-12-17). Only a look: should another mod change the same call, every row is listed
 * as before ({@code require = 0}).
 */
@Mixin(targets = "net.minecraft.client.gui.screens.achievement.StatsScreen$GeneralStatisticsList")
abstract class StatsScreenGeneralMixin {
    @ModifyExpressionValue(method = "<init>", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/stats/StatType;iterator()Ljava/util/Iterator;"))
    private Iterator<Stat<ResourceLocation>> nookworks$shownOnly(Iterator<Stat<ResourceLocation>> all) {
        return Iterators.filter(all, stat -> ModStats.shown(stat.getValue()));
    }
}

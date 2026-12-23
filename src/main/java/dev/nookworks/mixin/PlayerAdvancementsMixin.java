package dev.nookworks.mixin;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;

import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import dev.nookworks.feature.LeftOut;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.ServerAdvancementManager;

/**
 * An advancement earned of a part that is switched off now stays in the player's file, and is there when the part is
 * switched on again ({@link LeftOut}).
 */
@Mixin(PlayerAdvancements.class)
abstract class PlayerAdvancementsMixin {
    /** As read from the file; null until one is. */
    @Unique
    private @Nullable Map<ResourceLocation, AdvancementProgress> nookworks$leftOut;

    @WrapOperation(method = "applyFrom", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/PlayerAdvancements$Data;forEach(Ljava/util/function/BiConsumer;)V"))
    private void nookworks$setAside(@Coerce Object data, BiConsumer<ResourceLocation, AdvancementProgress> each, Operation<Void> original,
            @Local(argsOnly = true) ServerAdvancementManager manager) {
        Map<ResourceLocation, AdvancementProgress> aside = new LinkedHashMap<>();
        BiConsumer<ResourceLocation, AdvancementProgress> known = (id, progress) -> {
            if (manager.get(id) == null && LeftOut.advancement(id)) {
                aside.put(id, progress);
            } else {
                each.accept(id, progress);
            }
        };
        original.call(data, known);
        this.nookworks$leftOut = aside;
    }

    @Inject(method = "asData", at = @At(value = "INVOKE", target = "Ljava/util/Map;forEach(Ljava/util/function/BiConsumer;)V"))
    private void nookworks$writeBack(CallbackInfoReturnable<?> callback, @Local Map<ResourceLocation, AdvancementProgress> map) {
        if (this.nookworks$leftOut != null) {
            map.putAll(this.nookworks$leftOut); // before the world's own, which would have the last word
        }
    }
}

package dev.nookworks.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.nookworks.feature.LeftOut;
import net.minecraft.stats.RecipeBook;

/**
 * PORT: a respawned player's book is filled from the old one here (26.3: ServerRecipeBook#copyOverData, a method of its own);
 * what the old one had set aside goes along ({@link ServerRecipeBookMixin}).
 */
@Mixin(RecipeBook.class)
abstract class RecipeBookMixin {
    @Inject(method = "copyOverData", at = @At("TAIL"))
    private void nookworks$copied(RecipeBook from, CallbackInfo callback) {
        if (this instanceof LeftOut.Holder mine && from instanceof LeftOut.Holder theirs) {
            mine.nookworks$leftOut(theirs.nookworks$leftOut());
        }
    }
}

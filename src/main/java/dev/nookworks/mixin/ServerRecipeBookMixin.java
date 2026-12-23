package dev.nookworks.mixin;

import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;

import dev.nookworks.feature.LeftOut;
import net.minecraft.resources.ResourceKey;
import net.minecraft.stats.ServerRecipeBook;
import net.minecraft.world.item.crafting.Recipe;

/**
 * A recipe learned of a part that is switched off now stays in the player's recipe book file, and is there when the part
 * is switched on again ({@link LeftOut}).
 */
@Mixin(ServerRecipeBook.class)
abstract class ServerRecipeBookMixin {
    @Shadow
    @Final
    protected java.util.Set<ResourceKey<Recipe<?>>> known;
    @Shadow
    @Final
    protected java.util.Set<ResourceKey<Recipe<?>>> highlight;
    @Unique
    private LeftOut.Recipes nookworks$leftOut = LeftOut.Recipes.NONE;

    @ModifyVariable(method = "loadUntrusted", at = @At("HEAD"), argsOnly = true)
    private ServerRecipeBook.Packed nookworks$setAside(ServerRecipeBook.Packed packed,
            @Local(argsOnly = true) Predicate<ResourceKey<Recipe<?>>> inWorld) {
        List<ResourceKey<Recipe<?>>> aside = packed.known().stream().filter(recipe -> !inWorld.test(recipe) && LeftOut.recipe(recipe)).toList();
        if (aside.isEmpty()) {
            this.nookworks$leftOut = LeftOut.Recipes.NONE;
            return packed;
        }
        java.util.Set<ResourceKey<Recipe<?>>> out = java.util.Set.copyOf(aside);
        this.nookworks$leftOut = new LeftOut.Recipes(aside, packed.highlight().stream().filter(out::contains).toList());
        return new ServerRecipeBook.Packed(packed.settings(), packed.known().stream().filter(recipe -> !out.contains(recipe)).toList(),
                packed.highlight().stream().filter(recipe -> !out.contains(recipe)).toList());
    }

    @ModifyReturnValue(method = "pack", at = @At("RETURN"))
    private ServerRecipeBook.Packed nookworks$writeBack(ServerRecipeBook.Packed packed) {
        LeftOut.Recipes aside = this.nookworks$leftOut;
        return aside.known().isEmpty() ? packed : new ServerRecipeBook.Packed(packed.settings(),
                Stream.concat(packed.known().stream(), aside.known().stream()).toList(),
                Stream.concat(packed.highlight().stream(), aside.highlight().stream()).toList());
    }

    /** A respawned player's book is the old one's, packed: what is set aside is set aside there too, not learned. */
    @Inject(method = "copyOverData", at = @At("TAIL"))
    private void nookworks$copied(ServerRecipeBook from, CallbackInfo callback) {
        this.nookworks$leftOut = ((ServerRecipeBookMixin) (Object) from).nookworks$leftOut;
        this.nookworks$leftOut.known().forEach(this.known::remove);
        this.nookworks$leftOut.highlight().forEach(this.highlight::remove);
    }
}

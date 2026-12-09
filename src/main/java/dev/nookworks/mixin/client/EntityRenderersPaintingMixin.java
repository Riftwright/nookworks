package dev.nookworks.mixin.client;

import java.util.Map;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;

import dev.nookworks.client.render.ClientRenderers;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.world.entity.EntityType;

/**
 * Vanilla's painting drawn with a frame round a framed one ({@code FramedPaintingRenderer}). Since 26.4 the renderers come
 * out of a client registry that takes no second renderer for one of vanilla's entities, so ours is swapped in where
 * vanilla builds its table of them. Missing (another mod having changed the call), paintings are drawn as vanilla draws
 * them, frameless ({@code require = 0}).
 */
@Mixin(EntityRenderers.class)
abstract class EntityRenderersPaintingMixin {
    @ModifyReturnValue(method = "createEntityRenderers", require = 0, at = @At("RETURN"))
    private static Map<EntityType<?>, EntityRenderer<?, ?>> nookworks$framedPaintings(Map<EntityType<?>, EntityRenderer<?, ?>> renderers,
            @Local(argsOnly = true) EntityRendererProvider.Context context) {
        return ClientRenderers.withFramedPaintings(renderers, context);
    }
}

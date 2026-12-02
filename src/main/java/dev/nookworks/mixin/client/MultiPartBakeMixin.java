package dev.nookworks.mixin.client;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Function;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.renderer.block.model.multipart.MultiPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;

/**
 * PORT: a multipart block model baked once, not once for every state of its block - the 1.20.1 port's mend
 * (its MultiPartBakeMixin, 2026-11-30), not brought here until 2026-12-01. 1.21.1's model bakery bakes each block state's
 * model on its own (ModelBakery.bakeModels: a top-level model a state), and a multipart blockstate gives every state of
 * the block the same unbaked MultiPart: each bake made a MultiPartBakedModel of its own, every selector's condition made
 * into new predicates and kept. With both mods that was 183,230 baked multipart models and 37 million predicates: 3.7 GB
 * of a 4 GB client's heap after loading, and a client given 3 GB ran out of memory baking them; Nookworks alone, 72,338
 * models and 1.1 GB (the lead's heap counts, 2026-12-01). Baked once a block: 0.75 GB with both, 0.53 GB alone.
 * <p>
 * The baked model does not depend on the state it was baked for: its quads are chosen by testing its selectors against
 * the state it is drawn for, and the parts' models are the bakery's own, cached by their locations. So one serves every
 * state of the block, as the game bakes it itself from 1.21.4 on. Kept by MultiPart and model state: a resource reload
 * makes new MultiParts, so nothing of an earlier one is kept.
 */
@Mixin(MultiPart.class)
abstract class MultiPartBakeMixin {
    @Unique
    private Map<ModelState, BakedModel> nookworks$baked;

    @Inject(method = "bake", at = @At("HEAD"), cancellable = true)
    private void nookworks$bakedAlready(ModelBaker baker, Function<Material, TextureAtlasSprite> sprites, ModelState state,
            CallbackInfoReturnable<BakedModel> cir) {
        synchronized (this) {
            BakedModel baked = this.nookworks$baked == null ? null : this.nookworks$baked.get(state);
            if (baked != null) {
                cir.setReturnValue(baked);
            }
        }
    }

    @Inject(method = "bake", at = @At("RETURN"))
    private void nookworks$keep(ModelBaker baker, Function<Material, TextureAtlasSprite> sprites, ModelState state,
            CallbackInfoReturnable<BakedModel> cir) {
        synchronized (this) {
            if (this.nookworks$baked == null) {
                this.nookworks$baked = new IdentityHashMap<>();
            }
            this.nookworks$baked.putIfAbsent(state, cir.getReturnValue());
        }
    }
}

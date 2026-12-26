package dev.nookworks.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

/** How big a renderer draws an entity, and whether it is ever left out for being off the screen: for a mirror's own asking. */
@Mixin(EntityRenderer.class)
public interface EntityRendererAccessor {
    @Invoker("affectedByCulling")
    boolean nookworks$affectedByCulling(Entity entity);

    @Invoker("getBoundingBoxForCulling")
    AABB nookworks$boxForCulling(Entity entity, float partialTicks);
}

package dev.nookworks.port.transfer;

import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.nookworks.rope.ChestVehicles;

import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/**
 * Stand-in for the part of NeoForge 26.3's {@code transfer.item.VanillaInventoryCodeHooks} the mod calls: what a hopper
 * would put items into at a place when no block takes them there - an entity that is a container (a chest or hopper
 * minecart, a chest boat), or one with an automation handler (another mod's cart). Written to 26.3's behaviour: the
 * living entities in the one-block box round the point, one of them chosen at random as a hopper chooses, a container
 * before a handler. The handler is the port's {@link Capabilities.Item#ENTITY_AUTOMATION}, which sees other mods'
 * 1.21.1 handlers through {@link TransferBridges}.
 */
public final class VanillaInventoryCodeHooks {
    private VanillaInventoryCodeHooks() {}

    /** 26.3's pair: the container found, or the handler, or neither. */
    public record ContainerOrHandler(@Nullable Container container, @Nullable ResourceHandler<ItemResource> itemHandler) {
        public static final ContainerOrHandler EMPTY = new ContainerOrHandler(null, null);
    }

    public static ContainerOrHandler getEntityContainerOrHandler(Level level, double x, double y, double z, @Nullable Direction side) {
        List<Entity> list = level.getEntities((Entity) null, new AABB(x - 0.5, y - 0.5, z - 0.5, x + 0.5, y + 0.5, z + 0.5),
                entity -> entity.isAlive()
                        && (entity instanceof Container || entity.getCapability(Capabilities.Item.ENTITY_AUTOMATION, side) != null));
        if (list.isEmpty()) {
            return ContainerOrHandler.EMPTY;
        }
        Entity entity = list.get(level.getRandom().nextInt(list.size()));
        if (ChestVehicles.isTied(entity)) {
            return ChestVehicles.KEPT_SHUT; // its chest tied up with rope (26.3: mixin/VanillaInventoryCodeHooksMixin)
        }
        if (entity instanceof Container container) {
            return new ContainerOrHandler(container, null);
        }
        ResourceHandler<ItemResource> handler = entity.getCapability(Capabilities.Item.ENTITY_AUTOMATION, side);
        return handler != null ? new ContainerOrHandler(null, handler) : ContainerOrHandler.EMPTY;
    }
}

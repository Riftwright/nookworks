package dev.nookworks.punchingbag;

import dev.nookworks.Nookworks;
import dev.nookworks.registry.ModEntities;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.player.CriticalHitEvent;

/** What a Punching Bag needs to be told of. */
@EventBusSubscriber(modid = Nookworks.MODID)
final class PunchingBagEvents {
    private PunchingBagEvents() {}

    @SubscribeEvent
    static void onAttributes(EntityAttributeCreationEvent event) {
        event.put(ModEntities.PUNCHING_BAG.get(), PunchingBagEntity.createAttributes().build());
    }

    /** A critical hit is told of just before its damage is dealt; heard last, when the other mods have had their say. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onCriticalHit(CriticalHitEvent event) {
        if (event.isCriticalHit() && event.getTarget() instanceof PunchingBagEntity bag && !bag.level().isClientSide()) {
            bag.expectCritical(event.getEntity());
        }
    }
}

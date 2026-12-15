package dev.nookworks.client.render;

import java.util.List;

import dev.nookworks.Nookworks;
import dev.nookworks.registry.ModRugs;
import dev.nookworks.port.render.BlockTintSources;
import dev.nookworks.port.render.ItemModelProperties;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import dev.nookworks.port.render.RegisterColorHandlersEvent;

/** The plain carpets in more colours, vanilla's white wool tinted, and the beds' blankets (registry.ModRugs). */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class RugTint {
    @SubscribeEvent
    static void blocks(RegisterColorHandlersEvent.BlockTintSources event) {
        ModRugs.PLAIN.forEach((carpet, rgb) -> event.register(List.of(BlockTintSources.constant(0xFF000000 | rgb)), carpet.get()));
        ModRugs.BEDS.forEach((bed, rgb) -> event.register(List.of(BlockTintSources.constant(0xFF000000 | rgb)), bed.get()));
    }

    /** PORT: 26.3 says these in the items' definitions, which 1.21.1 has none of. */
    @SubscribeEvent
    static void items(RegisterColorHandlersEvent.ItemTintSources event) {
        ModRugs.PLAIN.forEach((carpet, rgb) -> ItemModelProperties.addTints(carpet.getId(), List.of(ItemModelProperties.Tint.constant(rgb))));
        ModRugs.BEDS.forEach((bed, rgb) -> ItemModelProperties.addTints(bed.getId(), List.of(ItemModelProperties.Tint.constant(rgb))));
    }

    private RugTint() {}
}

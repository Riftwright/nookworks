package dev.nookworks.client.render;

import java.util.List;

import dev.nookworks.Nookworks;
import dev.nookworks.registry.ModRugs;
import net.minecraft.client.color.block.BlockTintSources;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

/** The plain carpets in more colours, vanilla's white wool tinted, and the beds' blankets (registry.ModRugs). */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class RugTint {
    @SubscribeEvent
    static void blocks(RegisterColorHandlersEvent.BlockTintSources event) {
        ModRugs.PLAIN.forEach((carpet, rgb) -> event.register(List.of(BlockTintSources.constant(0xFF000000 | rgb)), carpet.get()));
        ModRugs.BEDS.forEach((bed, rgb) -> event.register(List.of(BlockTintSources.constant(0xFF000000 | rgb)), bed.get()));
    }

    private RugTint() {}
}

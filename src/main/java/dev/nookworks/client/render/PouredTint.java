package dev.nookworks.client.render;

import com.mojang.serialization.MapCodec;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.decor.TablewareDrinks;
import dev.nookworks.registry.ModDataComponents;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The colour of what a Wine Glass, a Mug or an add-on's vessel carried in the hand or on a tray holds
 * ({@link ModDataComponents#POURED}), for its item model ({@code "type": "nookworks:poured"}): water in vanilla's water
 * colour (there is no water round an item to take it from), a liquid as it shows in a vessel set down
 * ({@link TablewareDrinks#color}). White when it holds nothing.
 */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class PouredTint implements ItemTintSource {
    public static final PouredTint INSTANCE = new PouredTint();
    public static final MapCodec<PouredTint> CODEC = MapCodec.unit(INSTANCE);
    /** Vanilla's water where a biome does not colour it (as a water bucket's picture shows it). */
    private static final int WATER = 0xFF3F76E4;

    @Override
    public int calculate(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity owner) {
        var poured = stack.get(ModDataComponents.POURED.get());
        if (poured == null) {
            return -1;
        }
        return poured.value() == Fluids.WATER ? WATER : ARGB.opaque(TablewareDrinks.color(poured.value()));
    }

    @Override
    public MapCodec<PouredTint> type() {
        return CODEC;
    }

    /** The tint source's type, in vanilla's client registry of them since 26.4. */
    @SubscribeEvent
    static void register(RegisterEvent event) {
        event.register(ClientRegistries.ITEM_TINT_SOURCE_TYPE, Nookworks.id("poured"), () -> CODEC);
    }
}

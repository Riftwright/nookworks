package dev.nookworks.mercury;

import java.util.function.Supplier;

import dev.nookworks.Nookworks;
import dev.nookworks.fluid.KeptFluid;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModItems;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.pathfinder.PathType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.SoundActions;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Liquid mercury: heavy (13.5x water), slow-flowing, silvery and toxic to touch (see {@link MercuryBlock}).
 * Only Nookworks' iron tanks and pipes move it; it is deliberately not offered to other mods' fluid handlers.
 */
public final class MercuryFluids {
    public static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(Registries.FLUID, Nookworks.MODID);

    /**
     * Thick as lava (a body keeps half its speed a tick), filled and emptied with lava's bucket sounds, hard to blow up,
     * and a spot mobs keep off on their paths; it spreads two blocks, slowly, and nothing falling onto it replaces it.
     */
    public static final Supplier<FlowingFluid> SOURCE = FLUIDS.register("mercury", () -> new KeptFluid(
            KeptFluid.properties("mercury", ModItems.MERCURY_BUCKET, 0.5F)
                    .soundEvent(SoundEvents.BUCKET_FILL_LAVA)
                    .sound(SoundActions.BUCKET_EMPTY, SoundEvents.BUCKET_EMPTY_LAVA)
                    .explosionResistance(100.0F)
                    .canDrown(false)
                    .pathType(PathType.DAMAGE_CAUTIOUS).adjacentPathType(null),
            ModBlocks.MERCURY, 2, 2, 15, 0.002, true));

    public static void register(IEventBus modEventBus) {
        FLUIDS.register(modEventBus);
    }

    private MercuryFluids() {}
}

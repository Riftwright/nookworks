package dev.nookworks.oil;

import java.util.function.Supplier;

import dev.nookworks.Nookworks;
import dev.nookworks.fluid.KeptFluid;
import dev.nookworks.registry.ModOil;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Vegetable Oil, pressed from seeds, the Biodiesel made from it, and the Methanol it is made with (distilled from wood
 * vinegar): all lighter than water, and spilt they run as far and as fast as water does. They catch from fire or lava
 * and burn away (see {@link ModOil#setup}). A bottle is a quarter of a bucket.
 */
public final class OilFluids {
    public static final int BOTTLE = 250;

    public static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(Registries.FLUID, Nookworks.MODID);

    /** Vegetable Oil: a little thicker than water (a body keeps 0.7 of its speed a tick in it, water's 0.8). */
    public static final Supplier<FlowingFluid> SOURCE = FLUIDS.register("vegetable_oil",
            () -> new KeptFluid(KeptFluid.properties("vegetable_oil", ModOil.VEGETABLE_OIL_BUCKET, 0.7F), ModOil.VEGETABLE_OIL,
                    4, 1, 5, 0.004, false));

    public static final Supplier<FlowingFluid> BIODIESEL = FLUIDS.register("biodiesel",
            () -> new KeptFluid(KeptFluid.properties("biodiesel", ModOil.BIODIESEL_BUCKET, 0.72F), ModOil.BIODIESEL_BLOCK,
                    4, 1, 5, 0.005, false));

    /**
     * Methanol as a liquid (the user, 2026-11-07: 「メタノールは液体として扱いたい」): a thin, clear spirit, lighter than
     * water and as runny - a body moves in it as in water. Its bottle is the Bottle of Methanol the Distiller has always
     * made (nookworks:methanol, the item).
     */
    public static final Supplier<FlowingFluid> METHANOL = FLUIDS.register("methanol",
            () -> new KeptFluid(KeptFluid.properties("methanol", ModOil.METHANOL_BUCKET, 0.8F), ModOil.METHANOL_BLOCK,
                    4, 1, 5, 0.010, false));

    /**
     * Wood vinegar as a liquid (the user, 2026-11-10: 「木酢液も液体として作って欲しい」): what the Sealed Retort chars out
     * of logs, mostly water - as thin as water, a clear amber-brown, heavier than the spirits and oils. Its bottle is the
     * Bottle of Wood Vinegar (nookworks:wood_vinegar, the item); it does not burn.
     */
    public static final Supplier<FlowingFluid> WOOD_VINEGAR = FLUIDS.register("wood_vinegar",
            () -> new KeptFluid(KeptFluid.properties("wood_vinegar", ModOil.WOOD_VINEGAR_BUCKET, 0.8F), ModOil.WOOD_VINEGAR_BLOCK,
                    4, 1, 5, 0.010, false));

    public static void register(IEventBus modEventBus) {
        FLUIDS.register(modEventBus);
    }

    private OilFluids() {}
}

package dev.nookworks.registry;

import java.util.List;

import com.mojang.serialization.MapCodec;

import dev.nookworks.Nookworks;
import net.minecraft.core.dispenser.DispenseBehavior;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * What our items do from a dispenser. Since 26.4 dispensing is data: a behaviour is a type registered here, and an item
 * names a list of behaviours ({@code data/nookworks/dispense_behavior/<name>.json}), tried in order until one acts - ours
 * first, then vanilla's {@code drop_item} where the item is to be thrown out when ours has nothing to do.
 */
public final class ModDispensing {
    public static final DeferredRegister<MapCodec<? extends DispenseBehavior>> TYPES =
            DeferredRegister.create(Registries.DISPENSE_BEHAVIOR_TYPE, Nookworks.MODID);

    static {
        TYPES.register("throw_dice", () -> dev.nookworks.item.DiceDispensing.Throw.MAP_CODEC);
        TYPES.register("shear_with_wool_shears", () -> dev.nookworks.item.WoolShearsItem.Dispense.MAP_CODEC);
        TYPES.register("let_out_of_mob_bottle", () -> dev.nookworks.mobcapture.MobBottleDispensing.LetOut.MAP_CODEC);
        TYPES.register("dip_in_oil", () -> dev.nookworks.quench.Quenching.Dispense.MAP_CODEC);
    }

    /** Dice: thrown to land as a die block, else thrown out. */
    public static final ResourceKey<List<DispenseBehavior>> DICE = key("dice");
    /** Wool Shears: what shears do from a dispenser, with the Wool Shears' extra wool and a cut flower. */
    public static final ResourceKey<List<DispenseBehavior>> WOOL_SHEARS = key("wool_shears");
    /** A Mob Bottle: its mob let out in front, an empty one thrown out. */
    public static final ResourceKey<List<DispenseBehavior>> MOB_BOTTLE = key("mob_bottle");
    /** A Red-Hot Velarium Ingot: dipped into a cauldron of oil in front, else thrown out. */
    public static final ResourceKey<List<DispenseBehavior>> RED_HOT_INGOT = key("red_hot_ingot");

    private static ResourceKey<List<DispenseBehavior>> key(String name) {
        return ResourceKey.create(Registries.DISPENSE_BEHAVIOR, Nookworks.id(name));
    }

    private ModDispensing() {}
}

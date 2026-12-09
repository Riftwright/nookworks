package dev.nookworks.storage;


import com.mojang.serialization.MapCodec;

import dev.nookworks.Nookworks;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.world.level.storage.loot.ValidationContext;
import org.jspecify.annotations.Nullable;

/**
 * {@code nookworks:storage_spills}: true unless the block being looted is a Storage Barrel that leaves whole. A barrel
 * too full to break by hand is never looted as an empty barrel: whatever takes it away, it leaves as one item holding
 * everything, made as it goes ({@link StorageBlockEntity#preRemoveSideEffects}), so its contents are never in a loot
 * drop - a drop worked out and thrown away, or worked out twice, can neither lose them nor copy them.
 */
public record StorageSpillsCondition() implements LootItemCondition {
    public static final MapCodec<StorageSpillsCondition> MAP_CODEC = MapCodec.unit(new StorageSpillsCondition());

    public static final DeferredRegister<MapCodec<? extends LootItemCondition>> CONDITIONS =
            DeferredRegister.create(Registries.LOOT_CONDITION_TYPE, Nookworks.MODID);

    static {
        CONDITIONS.register("storage_spills", () -> MAP_CODEC);
    }

    @Override
    public MapCodec<StorageSpillsCondition> codec() {
        return MAP_CODEC;
    }

    /** Where no block entity can be given, nothing can leave whole: it spills, always. */
    @Override
    public @Nullable Boolean constantValue(LootItemCondition.ConstantConditionEvaluationContext context) {
        return context.contextKeySet().allowed().contains(LootContextParams.BLOCK_ENTITY) ? null : true;
    }

    @Override
    public void validate(ValidationContext context) {
    }

    @Override
    public boolean test(LootContext context) {
        return !(context.getOptional(LootContextParams.BLOCK_ENTITY) instanceof StorageBlockEntity storage)
                || !storage.leavesWhole();
    }
}

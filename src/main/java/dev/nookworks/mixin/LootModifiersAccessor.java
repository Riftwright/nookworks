package dev.nookworks.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.neoforged.neoforge.common.NeoForgeEventHandler;
import net.neoforged.neoforge.common.loot.LootModifierManager;

/**
 * PORT: the loot modifiers as the game has them now, which the Sifter's pages read what an add-on's seeds come from
 * ({@link dev.nookworks.machine.LootSummaries}). 26.3 finds their manager among the server's reload listeners; NeoForge
 * 21.1 keeps it to itself.
 */
@Mixin(value = NeoForgeEventHandler.class, remap = false)
public interface LootModifiersAccessor {
    @Invoker("getLootModifierManager")
    static LootModifierManager nookworks$manager() {
        throw new AssertionError();
    }
}

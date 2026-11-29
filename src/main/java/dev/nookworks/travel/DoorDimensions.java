package dev.nookworks.travel;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;

import dev.nookworks.Nookworks;
import dev.nookworks.registry.ModStats;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * The dimensions a player has gone out to through their home Dock-a-Daemon Door, each once: the first trip to each counts
 * one more of statistic {@code nookworks:new_door_dimensions} (the pack's quest "a base with no portal": two worlds
 * through one door). Kept through death; the way back home is no trip out, and counts nothing.
 */
public final class DoorDimensions {
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, Nookworks.MODID);
    private static final MapCodec<Set<ResourceKey<Level>>> CODEC = ResourceKey.codec(Registries.DIMENSION).listOf()
            .<Set<ResourceKey<Level>>>xmap(LinkedHashSet::new, List::copyOf).fieldOf("dimensions");
    public static final Supplier<AttachmentType<Set<ResourceKey<Level>>>> TYPE = ATTACHMENT_TYPES.register("door_dimensions",
            () -> AttachmentType.<Set<ResourceKey<Level>>>builder(() -> Set.of()).serialize(CODEC.codec()).copyOnDeath().build());

    private DoorDimensions() {}

    /** {@code player} went out through their home door to {@code to}: counted if it is the first time there. */
    public static void wentOut(ServerPlayer player, ResourceKey<Level> to) {
        Set<ResourceKey<Level>> been = player.getData(TYPE);
        if (been.contains(to)) {
            return;
        }
        Set<ResourceKey<Level>> now = new LinkedHashSet<>(been);
        now.add(to);
        player.setData(TYPE, Set.copyOf(now));
        player.awardStat(Stats.CUSTOM.get(ModStats.NEW_DOOR_DIMENSIONS.get()));
    }

    /** Where {@code player} has gone out to through a door. */
    public static Set<ResourceKey<Level>> of(ServerPlayer player) {
        return player.getData(TYPE);
    }
}

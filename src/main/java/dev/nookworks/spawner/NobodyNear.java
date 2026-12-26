package dev.nookworks.spawner;

import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.phys.Vec3;

/**
 * "Player: Not needed" runs a spawner with nobody within its 16 blocks; but the game takes a monster away the moment it
 * is over 128 blocks from the nearest player ({@code Mob.checkDespawn}), so a farm that far off made four mobs a cycle,
 * all gone the next tick, for double the power. Such a spawner waits, and is not paid for (the user, 2026-12-24). With
 * nobody in its dimension at all the game takes nothing away, and it runs.
 */
final class NobodyNear {
    /** Whether a kind of mob goes when far from everybody: animals do not, nor shulkers, though they are monsters. */
    private static final Map<EntityType<?>, Boolean> GOES = new WeakHashMap<>();

    private NobodyNear() {}

    /** Whether what {@code spawner} makes now would be gone at once. */
    static boolean wasted(ServerLevel level, SpawnerBlockEntity spawner) {
        ControlledSpawner control = ControlledSpawner.of(spawner.getSpawner());
        EntityType<?> type = control.nookworks$entityType();
        if (type == null || control.nookworks$staysForGood()) {
            return false;
        }
        BlockPos pos = spawner.getBlockPos();
        Player nearest = level.getNearestPlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, -1.0, false);
        if (nearest == null) {
            return false;
        }
        double distance = distance(type);
        return nearest.distanceToSqr(Vec3.atCenterOf(pos)) > distance * distance && goes(level, type, distance * distance);
    }

    /** How near someone must be for the mobs of {@code type} to stay: 128 blocks, but 64 for the fish. */
    private static int distance(EntityType<?> type) {
        return type.getCategory().getDespawnDistance();
    }

    /** {@link #distance} for what {@code spawner} makes; 0 for one that makes nothing. */
    static int distance(SpawnerBlockEntity spawner) {
        EntityType<?> type = ControlledSpawner.of(spawner.getSpawner()).nookworks$entityType();
        return type == null ? 0 : distance(type);
    }

    private static boolean goes(ServerLevel level, EntityType<?> type, double distanceSqr) {
        return GOES.computeIfAbsent(type, t -> {
            // never set into the world: only asked. Whatever the difficulty: on Peaceful the game makes no monster, and
            // that none, kept as "it stays", had the spawner paid for in vain from then on
            Entity one = t.create(level, new EntitySpawnRequest(EntitySpawnReason.SPAWNER, true));
            return one instanceof Mob mob && mob.removeWhenFarAway(distanceSqr + 1);
        });
    }
}

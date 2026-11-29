package dev.nookworks.crop;

import dev.nookworks.registry.ModStats;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;

/**
 * The crops a player picks ripe - rice's panicles, corn, onions, the crops that come from the Sifter - counted in
 * statistic {@code nookworks:crops_harvested} (the pack's quest "a field in fruit"). Counted as the block is broken by a
 * player who gets its drops (Block#playerDestroy: not in creative, nor by a machine); corn once a plant, whichever half.
 */
public final class Harvests {
    private Harvests() {}

    public static void picked(ServerPlayer player) {
        player.awardStat(Stats.CUSTOM.get(ModStats.CROPS_HARVESTED.get()));
    }
}

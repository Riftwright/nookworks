package dev.nookworks.feature;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import dev.nookworks.Nookworks;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.stats.StatType;
import net.minecraft.stats.Stats;
import dev.nookworks.port.storage.SavedData;
import dev.nookworks.port.storage.SavedDataType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import org.jspecify.annotations.Nullable;

/**
 * What a block of ours did for its owner - the player who set it down, as {@link DrawRights} records it - counted to
 * them: a statistic, an advancement's criterion, one of {@link QuestTriggers}' events. A machine works on in a loaded
 * chunk while its owner is away (a chunk loader, a friend nearby), so what it does then is kept in the world's
 * {@code nookworks_owner_credits} and given to them when they next join, as nookTechnology keeps its own (the series
 * behaves alike). Nothing for a block of no owner (set down before owners were kept, or by a command or a machine of no
 * player).
 * <p>
 * Kept while they are away: every statistic in full; every advancement's criterion once; and of the events, what can
 * still earn something - each different job once (the machine, the recipe and the kinds of thing used up; with every
 * kind of thing such a job made, so a Sifter's varying finds are one job to each thing sifted and not one to each list
 * of finds, which took every place from the owner's other machines), up to {@link #MOST_JOBS}; the most machines one
 * Motor turned at once; and each network seen that no other seen beats, up to {@link #MOST_NETWORKS}.
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public final class OwnerCredits {
    /** Different jobs kept for one owner while they are away; past it, more of the same kinds are counted, not kept. */
    static final int MOST_JOBS = 64;
    /** Different networks kept for one owner while they are away. */
    static final int MOST_NETWORKS = 32;

    private OwnerCredits() {}

    private static @Nullable ServerPlayer online(ServerLevel level, UUID owner) {
        return level.getServer().getPlayerList().getPlayer(owner);
    }

    /** {@code amount} more of {@code stat} to {@code owner}. */
    public static void stat(ServerLevel level, @Nullable UUID owner, Stat<?> stat, int amount) {
        if (owner == null || amount <= 0) {
            return;
        }
        ServerPlayer player = online(level, owner);
        if (player != null) {
            player.awardStat(stat, amount);
            return;
        }
        String key = key(stat);
        if (key != null) {
            Owed owed = Pending.of(level.getServer()).owed(owner);
            owed.stats.merge(key, amount, (a, b) -> (int) Math.min((long) a + b, Integer.MAX_VALUE));
            Pending.of(level.getServer()).setDirty();
        }
    }

    /** {@code amount} more of our custom statistic {@code stat} to {@code owner}. */
    public static void custom(ServerLevel level, @Nullable UUID owner, DeferredHolder<ResourceLocation, ResourceLocation> stat, int amount) {
        stat(level, owner, Stats.CUSTOM.get(stat.get()), amount);
    }

    /** Advancement {@code nookworks:<id>}'s criterion to {@code owner} (ModAdvancements' own, by name). */
    public static void advancement(ServerLevel level, @Nullable UUID owner, String id, String criterion) {
        if (owner == null) {
            return;
        }
        ServerPlayer player = online(level, owner);
        if (player != null) {
            ModAdvancements.award(player, id, criterion);
            return;
        }
        if (Pending.of(level.getServer()).owed(owner).advancements.add(id + " " + criterion)) {
            Pending.of(level.getServer()).setDirty();
        }
    }

    /** A machine's job, told to {@code owner}'s {@code nookworks:machine_job} criteria. */
    public static void job(ServerLevel level, @Nullable UUID owner, QuestTriggers.Job job) {
        if (owner == null) {
            return;
        }
        ServerPlayer player = online(level, owner);
        if (player != null) {
            QuestTriggers.MACHINE_JOB.get().trigger(player, job);
            return;
        }
        Owed owed = Pending.of(level.getServer()).owed(owner);
        for (int i = 0; i < owed.jobs.size(); i++) {
            QuestTriggers.Job kept = owed.jobs.get(i);
            if (kept.sameAs(job)) { // the same work: one job kept, with every kind of thing it has made
                QuestTriggers.Job both = kept.withMade(job);
                if (both != kept) {
                    owed.jobs.set(i, both);
                    Pending.of(level.getServer()).setDirty();
                }
                return;
            }
        }
        if (owed.jobs.size() < MOST_JOBS) {
            owed.jobs.add(job);
            Pending.of(level.getServer()).setDirty();
        }
    }

    /** A Motor of {@code owner}'s turned {@code machines} through a belt at once. */
    public static void beltTurn(ServerLevel level, @Nullable UUID owner, int machines) {
        if (owner == null) {
            return;
        }
        ServerPlayer player = online(level, owner);
        if (player != null) {
            QuestTriggers.BELT_TURN.get().trigger(player, machines);
            return;
        }
        Owed owed = Pending.of(level.getServer()).owed(owner);
        if (machines > owed.belt) {
            owed.belt = machines;
            Pending.of(level.getServer()).setDirty();
        }
    }

    /** A generator of {@code owner}'s, on {@code network} as it is now. */
    public static void network(ServerLevel level, @Nullable UUID owner, QuestTriggers.Network network) {
        if (owner == null) {
            return;
        }
        ServerPlayer player = online(level, owner);
        if (player != null) {
            QuestTriggers.POWER_NETWORK.get().trigger(player, network);
            return;
        }
        Owed owed = Pending.of(level.getServer()).owed(owner);
        if (owed.networks.stream().anyMatch(kept -> kept.covers(network))) {
            return;
        }
        owed.networks.removeIf(network::covers);
        if (owed.networks.size() < MOST_NETWORKS) {
            owed.networks.add(network);
        }
        Pending.of(level.getServer()).setDirty();
    }

    /** What was kept for {@code player} while they were away, given now. */
    public static void settle(ServerPlayer player) {
        Pending pending = Pending.of(player.level().getServer());
        Owed owed = pending.byOwner.remove(player.getUUID());
        if (owed == null) {
            return;
        }
        pending.setDirty();
        owed.stats.forEach((key, amount) -> {
            Stat<?> stat = statOf(key);
            if (stat != null) {
                player.awardStat(stat, amount);
            }
        });
        for (String advancement : owed.advancements) {
            int split = advancement.indexOf(' ');
            ModAdvancements.award(player, advancement.substring(0, split), advancement.substring(split + 1));
        }
        for (QuestTriggers.Job job : owed.jobs) {
            QuestTriggers.MACHINE_JOB.get().trigger(player, job);
        }
        if (owed.belt > 0) {
            QuestTriggers.BELT_TURN.get().trigger(player, owed.belt);
        }
        for (QuestTriggers.Network network : owed.networks) {
            QuestTriggers.POWER_NETWORK.get().trigger(player, network);
        }
    }

    /** The jobs kept for {@code owner} now. For tests. */
    public static List<QuestTriggers.Job> keptJobs(MinecraftServer server, UUID owner) {
        Owed owed = Pending.of(server).byOwner.get(owner);
        return owed == null ? List.of() : List.copyOf(owed.jobs);
    }

    /** Whether anything is kept for {@code owner}. For tests. */
    public static boolean owes(MinecraftServer server, UUID owner) {
        return Pending.of(server).byOwner.containsKey(owner);
    }

    /** "type value": the statistic's type and what it is of, by id. */
    private static @Nullable String key(Stat<?> stat) {
        ResourceLocation type = BuiltInRegistries.STAT_TYPE.getKey(stat.getType());
        ResourceLocation value = valueId(stat);
        return type == null || value == null ? null : type + " " + value;
    }

    private static <T> @Nullable ResourceLocation valueId(Stat<T> stat) {
        return stat.getType().getRegistry().getKey(stat.getValue());
    }

    private static @Nullable Stat<?> statOf(String key) {
        int split = key.indexOf(' ');
        if (split < 0) {
            return null;
        }
        ResourceLocation type = ResourceLocation.tryParse(key.substring(0, split));
        ResourceLocation value = ResourceLocation.tryParse(key.substring(split + 1));
        StatType<?> statType = type == null ? null : BuiltInRegistries.STAT_TYPE.get(type);
        return statType == null || value == null ? null : statOf(statType, value);
    }

    private static <T> @Nullable Stat<T> statOf(StatType<T> type, ResourceLocation value) {
        Registry<T> registry = type.getRegistry();
        return registry.containsKey(value) ? type.get(registry.get(value)) : null;
    }

    @SubscribeEvent
    static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            settle(player);
        }
    }

    /** What is kept for one owner while they are away. */
    static final class Owed {
        final Map<String, Integer> stats = new LinkedHashMap<>();
        final Set<String> advancements = new LinkedHashSet<>();
        final List<QuestTriggers.Job> jobs = new ArrayList<>();
        int belt;
        final List<QuestTriggers.Network> networks = new ArrayList<>();

        private record Saved(Map<String, Integer> stats, List<String> advancements, List<QuestTriggers.Job> jobs, int belt,
                List<QuestTriggers.Network> networks) {}

        static final Codec<Owed> CODEC = RecordCodecBuilder.<Saved>create(i -> i.group(
                Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("stats", Map.of()).forGetter(Saved::stats),
                Codec.STRING.listOf().optionalFieldOf("advancements", List.of()).forGetter(Saved::advancements),
                QuestTriggers.Job.CODEC.listOf().optionalFieldOf("jobs", List.of()).forGetter(Saved::jobs),
                Codec.INT.optionalFieldOf("belt", 0).forGetter(Saved::belt),
                QuestTriggers.Network.CODEC.listOf().optionalFieldOf("networks", List.of()).forGetter(Saved::networks))
                .apply(i, Saved::new)).xmap(saved -> {
                    Owed owed = new Owed();
                    owed.stats.putAll(saved.stats());
                    owed.advancements.addAll(saved.advancements());
                    owed.jobs.addAll(saved.jobs());
                    owed.belt = saved.belt();
                    owed.networks.addAll(saved.networks());
                    return owed;
                }, owed -> new Saved(Map.copyOf(owed.stats), List.copyOf(owed.advancements), List.copyOf(owed.jobs), owed.belt,
                        List.copyOf(owed.networks)));
    }

    /** Everything kept, by owner. */
    static final class Pending extends SavedData {
        static final Codec<Pending> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Owed.CODEC).xmap(Pending::new, p -> p.byOwner);
        static final SavedDataType<Pending> TYPE = new SavedDataType<>(Nookworks.id("owner_credits"), Pending::new, CODEC);
        final Map<UUID, Owed> byOwner = new HashMap<>();

        Pending() {}

        Pending(Map<UUID, Owed> saved) {
            this.byOwner.putAll(saved);
        }

        Owed owed(UUID owner) {
            return this.byOwner.computeIfAbsent(owner, o -> new Owed());
        }

        static Pending of(MinecraftServer server) {
            return SavedDataType.computeIfAbsent(server, TYPE);
        }
    }
}

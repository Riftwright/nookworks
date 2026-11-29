package dev.nookworks.machine;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import dev.nookworks.feature.OwnerCredits;
import dev.nookworks.feature.QuestTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;

/**
 * What a generator's owner is told of its cable network, every {@link #EVERY} ticks (trigger {@code nookworks:power_network}:
 * the pack's quests for a workshop run on one network). The network has no "working now" of its own, so each machine of
 * ours on it says by its status (Running, as its screen shows it); another mod's machine says nothing, and is not
 * counted. Walked as the generator's power is sent (MachineIO's kept walk), so the telling costs no walk of its own.
 */
public final class PowerNetworks {
    /** How often, in ticks: every five seconds, each generator at a tick of its own. */
    public static final int EVERY = 100;

    private PowerNetworks() {}

    /** From a generator's tick: on its beat, its network told to its owner (kept for them while they are away). */
    public static void tell(ServerLevel level, BlockPos generator, @Nullable UUID owner) {
        if (owner != null && Math.floorMod(level.getGameTime() + generator.hashCode(), EVERY) == 0) {
            OwnerCredits.network(level, owner, of(level, generator));
        }
    }

    /** The network of the generator at {@code generator} as it is now. Public for tests. */
    public static QuestTriggers.Network of(ServerLevel level, BlockPos generator) {
        int running = 0;
        Set<Block> kinds = new LinkedHashSet<>();
        Set<BlockEntity> counted = Collections.newSetFromMap(new IdentityHashMap<>());
        for (MachineIO.Receiver receiver : MachineIO.receivers(level, generator)) {
            if (!level.isLoaded(receiver.pos())) {
                continue;
            }
            BlockEntity machine = level.getBlockEntity(receiver.pos());
            if (machine != null && counted.add(machine) && statusOf(machine) == MachineStatus.RUNNING) {
                running++;
                kinds.add(machine.getBlockState().getBlock());
            }
        }
        List<BlockPos> generators = MachineIO.generators(level, generator);
        Set<ResourceLocation> generatorKinds = new LinkedHashSet<>();
        for (BlockPos pos : generators) {
            generatorKinds.add(BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()));
        }
        return new QuestTriggers.Network(running, kinds.size(), Set.copyOf(generatorKinds), generators.size());
    }

    /** What a machine of ours says it is doing; null for anything else. */
    private static @Nullable MachineStatus statusOf(BlockEntity machine) {
        if (machine instanceof MachineInfo info) {
            return info.guiStatus();
        }
        if (machine instanceof MachineBlockEntity powered) {
            return powered.guiStatus();
        }
        return machine instanceof MachineAlerts.Alerting alerting ? alerting.alertStatus() : null;
    }
}

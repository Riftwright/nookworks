package dev.nookworks.machine;

import java.util.List;
import java.util.UUID;

import dev.nookworks.feature.OwnerCredits;
import dev.nookworks.feature.QuestTriggers;
import dev.nookworks.registry.ModStats;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * One job a machine of ours finished - a recipe through, a block sifted, a dish cooked, a bucket pumped, a tree felled,
 * a seed planted, a repair, a spawn paid for, a barter - and what its owner (the player who placed it, as DrawRights
 * records it) is credited with. One place for all of it, so every machine counts alike (DECISIONS, "What the quest book
 * counts"):
 * <ul>
 * <li>statistic {@code nookworks:machine_jobs} of the machine's block, one more;</li>
 * <li>statistic {@code nookworks:machine_made} of each item {@code made}, as many as were made;</li>
 * <li>trigger {@code nookworks:machine_job} (conditions {@code block}, {@code recipe}, {@code input}, {@code made}:
 * {@link QuestTriggers});</li>
 * <li>with {@code powered}, the advancement "First Spark" ({@code nookworks:generator}).</li>
 * </ul>
 * An owner away is given all of it when they next join ({@link OwnerCredits}). A machine of no owner credits nobody.
 * <p>
 * <b>API</b>, for add-ons whose machines count as ours do (nookTechnology's Electric Sifter calls it with its own block):
 * <pre>
 * MachineJobs.done(ServerLevel level, BlockPos pos, BlockState machine, @Nullable UUID owner, @Nullable ResourceLocation recipe,
 *                  List&lt;ItemStack&gt; consumed, List&lt;ItemStack&gt; made, boolean powered)
 * </pre>
 * {@code machine}: the machine's block state (its block is what {@code block} and {@code machine_jobs} name).
 * {@code recipe}: the recipe's id for a machine that works by recipes (the Electric Furnace's smelting, the Iron Pot's
 * dishes), null for one that works by a data map or by nothing (the Crusher, the Sealed Retort, the Sifter).
 * {@code consumed}: everything the job used up, each as it went in - its components too (a Mob Bottle with its mob in
 * it), its count as used; for a data map's job, the item the entry is for among them. {@code made}: everything it made
 * as items, as many as came out (a liquid made is no item: the Sealed Retort's mercury has a statistic of its own). Both
 * are copied at once: the caller may change them after. {@code powered}: the job ran on FE. {@link #doneBy} is the same
 * for a job a player did by hand at the machine (the Sifter clicked with a block).
 * <p>
 * A job done by a player's own hand is theirs, not the block's owner's: the Sifter clicked with a block, a hand-cranked
 * machine's handle turned by hand ({@link HandTurns}). Turned by a Motor, a hand-cranked machine counts no job (its turns
 * are the Motor's: "Round and Round" and {@code nookworks:belt_turn} are its owner's).
 */
public final class MachineJobs {
    private MachineJobs() {
    }

    /** One job of the machine {@code machine} at {@code pos}, for its owner: see the class's note. API. */
    public static void done(ServerLevel level, BlockPos pos, BlockState machine, @Nullable UUID owner, @Nullable ResourceLocation recipe,
                            List<ItemStack> consumed, List<ItemStack> made, boolean powered) {
        if (owner == null) {
            return;
        }
        QuestTriggers.Job job = QuestTriggers.Job.of(machine.getBlock(), recipe, consumed, made);
        OwnerCredits.stat(level, owner, ModStats.MACHINE_JOBS.get().get(machine.getBlock()), 1);
        for (ItemStack stack : job.made()) {
            OwnerCredits.stat(level, owner, ModStats.MACHINE_MADE.get().get(stack.getItem()), stack.getCount());
        }
        OwnerCredits.job(level, owner, job);
        if (powered) {
            OwnerCredits.advancement(level, owner, "generator", "job");
        }
    }

    /** {@link #done} from a machine's own work, on any level (nothing on a client). */
    public static void done(Level level, BlockPos pos, BlockState machine, @Nullable UUID owner, @Nullable ResourceLocation recipe,
                            List<ItemStack> consumed, List<ItemStack> made, boolean powered) {
        if (level instanceof ServerLevel server) {
            done(server, pos, machine, owner, recipe, consumed, made, powered);
        }
    }

    /**
     * One job a player did by hand at the machine {@code machine}: theirs, as {@link #done} is the owner's - another mod's
     * machine working as a fake player counts for the player it stands for, if any (DrawRights#ownerOf). API.
     */
    public static void doneBy(ServerPlayer player, BlockPos pos, BlockState machine, @Nullable ResourceLocation recipe,
                              List<ItemStack> consumed, List<ItemStack> made, boolean powered) {
        done(player.level(), pos, machine, dev.nookworks.feature.DrawRights.ownerOf(player), recipe, consumed, made, powered);
    }
}

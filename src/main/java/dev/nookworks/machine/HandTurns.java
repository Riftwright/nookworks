package dev.nookworks.machine;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Who is turning a hand-cranked machine's handle by hand now (the Oil Press, the Hand Quern, the Noodle Maker, the Rice
 * Polisher): a job it finishes on that turn is that player's ({@link MachineJobs#doneBy}), not its owner's - the player
 * did it. A turn by a Motor is the Motor's (its belt, "Round and Round"), and counts no job here. Server thread only.
 */
public final class HandTurns {
    private static @Nullable ServerPlayer turning;

    private HandTurns() {}

    /** Turns the handle as {@code player}'s hand does: {@code turn} is the machine's own turn. */
    public static void byHand(ServerPlayer player, Runnable turn) {
        ServerPlayer was = turning;
        turning = player;
        try {
            turn.run();
        } finally {
            turning = was;
        }
    }

    /** From a hand-cranked machine finishing a job on this turn: the turning player's, if a hand turned it. */
    public static void jobDone(BlockPos pos, BlockState machine, List<ItemStack> consumed, List<ItemStack> made) {
        ServerPlayer player = turning;
        if (player != null) {
            MachineJobs.doneBy(player, pos, machine, null, consumed, made, false);
        }
    }
}

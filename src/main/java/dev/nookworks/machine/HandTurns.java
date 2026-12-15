package dev.nookworks.machine;

import dev.nookworks.block.Clicks;
import dev.nookworks.feature.ModAdvancements;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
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

    /**
     * What a click with {@code stack} comes to once the machine has not taken it ({@code result}): it is used as on any block and the
     * handle is left alone, and with work inside that is said. A player went on clicking a loaded Rice Polisher with the next thing
     * in hand and nothing moved, nor said why (played from nothing, 2026-12-14). A block that will be set down speaks for itself.
     */
    public static ItemInteractionResult held(ItemInteractionResult result, ItemStack stack, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit) {
        // PORT: 1.21.1's PASS_TO_DEFAULT_BLOCK_INTERACTION is 26.3's TRY_WITH_EMPTY_HAND, its SKIP_DEFAULT the item's own use
        if (result != ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION || stack.isEmpty()) {
            return result;
        }
        if (!level.isClientSide() && hand == InteractionHand.MAIN_HAND && level.getBlockEntity(pos) instanceof MachineBlockEntity machine
                && !machine.getItem(0).isEmpty() && !Clicks.setsDown(stack, player, hand, hit)) {
            player.displayClientMessage(Component.translatable("nookworks.crank.empty_hand"), true);
        }
        return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
    }

    /** An advancement for what this turn did: to the player whose hand turned it, or with a Motor at the handle to the machine's {@code owner}. */
    public static void deed(ServerLevel level, @Nullable UUID owner, String advancement, String criterion) {
        if (turning != null) {
            ModAdvancements.award(turning, advancement, criterion);
        } else {
            ModAdvancements.awardOwner(level, owner, advancement, criterion);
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

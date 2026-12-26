package dev.nookworks.machine;

import dev.nookworks.Nookworks;
import dev.nookworks.block.Clicks;
import dev.nookworks.cooking.TrayBlock;
import dev.nookworks.feature.ModAdvancements;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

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
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import org.jspecify.annotations.Nullable;

/**
 * Who is turning a hand-cranked machine's handle by hand now (the Oil Press, the Hand Quern, the Noodle Maker, the Rice
 * Polisher): a job it finishes on that turn is that player's ({@link MachineJobs#doneBy}), not its owner's - the player
 * did it. A turn by a Motor is the Motor's (its belt, "Round and Round"), and counts no job here. Server thread only.
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public final class HandTurns {
    private static @Nullable ServerPlayer turning;
    /** When each player last turned a handle by hand, by the game's time. */
    private static final Map<Player, Long> TURNED = new WeakHashMap<>();
    /** For so long after a turn the player is still at the handle: a second, for clicks made one by one too. */
    private static final int AT_THE_HANDLE = 20;

    private HandTurns() {}

    /** Turns the handle as {@code player}'s hand does: {@code turn} is the machine's own turn. */
    public static void byHand(ServerPlayer player, Runnable turn) {
        TURNED.put(player, player.level().getGameTime());
        ServerPlayer was = turning;
        turning = player;
        try {
            turn.run();
        } finally {
            turning = was;
        }
    }

    /**
     * What a player picks up while turning a handle goes past the hand at it, into another free slot. What these machines make
     * falls out of their front, at the feet of whoever stands there, and picked up into that hand it stopped the work half way
     * ("Turn the handle with an empty hand": the seventh malt of twenty, Nook Cask & Cup's session, 2026-12-25). With no other
     * slot free it is in the hand, as anywhere.
     */
    @SubscribeEvent
    static void onPickedUp(ItemEntityPickupEvent.Post event) {
        Player player = event.getPlayer();
        Long turned = TURNED.get(player);
        if (turned == null || player.level().getGameTime() - turned > AT_THE_HANDLE) {
            return;
        }
        ItemStack held = player.getMainHandItem();
        ItemStack found = event.getOriginalStack();
        if (ItemStack.isSameItemSameComponents(held, found) && held.getCount() <= found.getCount() - event.getCurrentStack().getCount()) {
            TrayBlock.keepHandEmpty(player.getInventory()); // all the hand holds came just now: it was the empty one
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

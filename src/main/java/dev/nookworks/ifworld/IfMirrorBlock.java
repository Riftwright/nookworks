package dev.nookworks.ifworld;


import org.jspecify.annotations.Nullable;

import dev.nookworks.block.Clicks;
import dev.nookworks.decor.ChevalMirrorBlock;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModSounds;
import dev.nookworks.rope.HeldClick;
import dev.nookworks.travel.DaemonDestinations;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.ItemInteractionResult;
import dev.nookworks.port.core.BlockRemoval;
import dev.nookworks.port.core.RemovalHooks;

/**
 * The If Mirror: a standing glass in a Dawnwood frame, two blocks high. Thrown at six times with a Die (a click with one
 * in hand), the six faces are the number of the If it opens onto, and the If is made; from then on, a click with an
 * empty hand steps through it ({@link IfTravel}). One stands at home - anywhere but the If - and one in the If, its way
 * home; a second in either place is refused, saying where the first is. Its glass shows the faces as they are thrown,
 * and once all six are, the world beyond (the client draws both, from {@link IfMirrorBlockEntity}).
 */
public class IfMirrorBlock extends ChevalMirrorBlock implements RemovalHooks, EntityBlock {
    public IfMirrorBlock(Properties properties) {
        super(properties);
    }

    /**
     * Its glass to whoever sets it down; not where the world already has its mirror on this side. Refused so, the client,
     * which cannot know, has set it down and used it up already: its inventory is sent again, or the mirror left its hand.
     */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        if (super.getStateForPlacement(context) == null) {
            return null;
        }
        if (level instanceof ServerLevel server) {
            GlobalPos there = IfMirrors.otherThan(server, pos);
            if (there != null) {
                if (context.getPlayer() != null) {
                    context.getPlayer().displayClientMessage(Component.translatable(server.dimension().equals(IfWorld.KEY)
                            ? "message.nookworks.if_mirror.one_in_if" : "message.nookworks.if_mirror.one_at_home",
                            there.pos().getX(), there.pos().getY(), there.pos().getZ(), DaemonDestinations.name(there.dimension())), true);
                    context.getPlayer().containerMenu.sendAllDataToRemote();
                }
                return null;
            }
        }
        return super.getStateForPlacement(context);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
        super.setPlacedBy(level, pos, state, by, stack);
        if (level instanceof ServerLevel server) {
            IfMirrors.placed(server, pos);
            if (by instanceof Player player) {
                HeldClick.mark(player); // out of the other hand as well: the same press would go through it
            }
            if (by instanceof Player player && !shut(server, player)) {
                IfWorld world = IfWorld.get(server.getServer());
                player.displayClientMessage(server.dimension().equals(IfWorld.KEY) ? Component.translatable("message.nookworks.if_mirror.way_home")
                        : world.rolled() ? Component.translatable("message.nookworks.if_mirror.number", world.number())
                        : Component.translatable("message.nookworks.if_mirror.throw"), true);
            }
        }
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER ? new IfMirrorBlockEntity(pos, state)
                : new dev.nookworks.block.entity.UpperHalfBlockEntity(pos, state); // the mirror's is the lower half's
    }

    /** A Die thrown at it, while the If is not rolled: one more face. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(ModItems.DICE.get())) {
            // through the glass with an empty hand only: a block held is set down against it, not a trip. Anything else held, that is said
            // (the glass had just broken into the picture, and a click with a thing in hand did nothing: played from nothing, 2026-12-14)
            if (stack.isEmpty()) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            if (level instanceof ServerLevel server && hand == InteractionHand.MAIN_HAND && !Clicks.setsDown(stack, player, hand, hit)
                    && !shut(server, player)) {
                player.displayClientMessage(handsFirst(server), true);
            }
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        }
        if (level instanceof ServerLevel server) {
            IfWorld world = IfWorld.get(server.getServer());
            BlockPos lower = lower(state, pos);
            if (world.rolled()) {
                if (!shut(server, player)) {
                    player.displayClientMessage(handsFirst(server), true); // the Dice are still in hand when the sixth has fallen
                }
            } else if (server.dimension().equals(IfWorld.KEY) || !IfMirrors.isHome(server, lower)) {
                player.displayClientMessage(Component.translatable("message.nookworks.if_mirror.not_home"), true);
            } else {
                int face = 1 + server.getRandom().nextInt(6);
                world.addThrow(face);
                server.playSound(null, lower.above(), ModSounds.DICE_CLACK.get(), SoundSource.BLOCKS, 0.8F, 1.6F);
                if (server.getBlockEntity(lower) instanceof IfMirrorBlockEntity mirror) {
                    mirror.thrown(server.getGameTime());
                }
                if (world.rolled()) {
                    player.displayClientMessage(Component.translatable("message.nookworks.if_mirror.rolled", world.number()), true);
                    // made between ticks, not inside one (execute would run it here and now, on the server thread)
                    server.getServer().tell(new TickTask(server.getServer().getTickCount(), () -> IfLevel.open(server.getServer())));
                    server.playSound(null, lower.above(), ModSounds.IF_MIRROR_SET.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
                } else {
                    player.displayClientMessage(Component.translatable("message.nookworks.if_mirror.thrown", face, world.faces().size(),
                            IfWorld.THROWS), true);
                }
            }
        }
        return ItemInteractionResult.SUCCESS;
    }

    /**
     * Whether the mirror here is a way home that another mod keeps {@code player} from ({@link IfTravel#homeShut}): that mod
     * has said so, and it is not called a way home (it was, in Nook of the Dead's If with no way out: played, 2026-12-22).
     */
    private static boolean shut(ServerLevel level, Player player) {
        return level.dimension().equals(IfWorld.KEY) && player instanceof ServerPlayer traveller && IfTravel.homeShut(traveller);
    }

    /** To a click with something in hand: how one goes through, and where to; or what it waits for. */
    private static Component handsFirst(ServerLevel level) {
        IfWorld world = IfWorld.get(level.getServer());
        return !world.rolled() ? Component.translatable("message.nookworks.if_mirror.throw")
                : level.dimension().equals(IfWorld.KEY) ? Component.translatable("message.nookworks.if_mirror.empty_hand.home")
                : Component.translatable("message.nookworks.if_mirror.empty_hand", world.number());
    }

    /** With an empty hand: through the glass, once the If is rolled. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server && player instanceof ServerPlayer traveller) {
            if (HeldClick.emptied(player) || HeldClick.repeats(player)) {
                return InteractionResult.SUCCESS; // the press that set it up, or threw the last die: not one to go through
            }
            BlockPos lower = lower(state, pos);
            if (!IfWorld.get(server.getServer()).rolled()) {
                player.displayClientMessage(Component.translatable("message.nookworks.if_mirror.throw"), true);
            } else if (hit.getDirection() == state.getValue(FACING).getOpposite()) {
                player.displayClientMessage(Component.translatable("message.nookworks.if_mirror.back"), true); // its back is wood
            } else {
                IfTravel.through(traveller, server, lower);
            }
        }
        return InteractionResult.SUCCESS;
    }

    // PORT: 1.21.1 calls only onRemove where 26.3 calls the old block entity's preRemoveSideEffects and this
    // block's affectNeighborsAfterRemoval: BlockRemoval runs them in 26.3's order
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        BlockRemoval.onRemove(this, state, level, pos, newState, movedByPiston,
                () -> super.onRemove(state, level, pos, newState, movedByPiston));
    }
}

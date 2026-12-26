package dev.nookworks.cooking;

import org.jspecify.annotations.Nullable;

import dev.nookworks.block.Clicks;
import dev.nookworks.registry.ModBlockEntities;
import dev.nookworks.registry.ModSounds;
import dev.nookworks.rope.HeldClick;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import dev.nookworks.port.core.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.ItemInteractionResult;
import dev.nookworks.port.core.ItemInteractions;
import dev.nookworks.port.core.BlockRemoval;
import dev.nookworks.port.core.RemovalHooks;
import com.mojang.serialization.MapCodec;
import dev.nookworks.port.core.BlockCodecs;

/**
 * Nukadoko: a wooden tub of salted rice bran to pickle vegetables in (see {@link NukadokoBlockEntity}).
 * <ul>
 * <li>Use a carrot or a beetroot (anything in {@link PicklingRecipe}) on it: in it goes, four at most.</li>
 * <li>Use it with an empty hand: the pickled ones come out, or it says how the rest are coming along. Sneak: everything
 * comes out, pickled or not.</li>
 * </ul>
 */
public class NukadokoBlock extends BaseEntityBlock implements RemovalHooks {
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 11, 15);

    public NukadokoBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty() || PicklingRecipe.of(stack) == null || !(level.getBlockEntity(pos) instanceof NukadokoBlockEntity tub)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide()) {
            if (!tub.bury(stack)) {
                // said, as the pot, the grill and the tray say it
                player.displayClientMessage(Component.translatable("message.nookworks.nukadoko.full").withStyle(ChatFormatting.RED), true);
                return ItemInteractions.of(Clicks.REFUSED);
            }
            stack.consume(1, player);
            level.playSound(null, pos, ModSounds.NUKADOKO_BURY.get(), SoundSource.BLOCKS, 0.6F, 1.2F);
            level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos); // a sculk sensor hears it, as at a Plate
        }
        return ItemInteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS; // pickles are dug out by hand; anything else in hand is used as on any block
        }
        if (!level.isClientSide() && HeldClick.emptied(player)) {
            return InteractionResult.SUCCESS; // the press that put the last one there, not one to take it back
        }
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof NukadokoBlockEntity tub) {
            var out = tub.digOut(player.isSecondaryUseActive());
            if (out.isEmpty()) {
                player.displayClientMessage(tub.describe(), true);
            } else {
                for (ItemStack stack : out) {
                    if (!player.getInventory().add(stack)) {
                        player.drop(stack, false);
                    }
                }
                TrayBlock.keepHandEmpty(player.getInventory()); // as a Tray gives back: in the hand, the next click ate it
                level.playSound(null, pos, ModSounds.NUKADOKO_DIG.get(), SoundSource.BLOCKS, 0.6F, 1.2F);
                level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new NukadokoBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, ModBlockEntities.NUKADOKO.get(), NukadokoBlockEntity::serverTick);
    }

    /**
     * Broken, it tells a comparator reading it through a block, as a chest does: one there kept its last reading, the
     * block gone (r23 self-review: a removal tells comparators only when what takes its place gives a reading).
     */
    @Override
    public void affectNeighborsAfterRemoval(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos,
            boolean movedByPiston) {
        // PORT: vanilla's part of affectNeighborsAfterRemoval runs in 1.21.1's super.onRemove
        dev.nookworks.port.core.Containers.updateNeighboursAfterDestroy(state, level, pos);
    }

    /** A comparator reads how full it is ({@link ComparatorReading}). */
    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof NukadokoBlockEntity be ? ComparatorReading.of(be.itemHandler()) : 0;
    }

    /** It stands over a step high: no way through for mobs. (DECISIONS, "Mobs' way through") */
    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    // PORT: 1.21.1 calls only onRemove where 26.3 calls the old block entity's preRemoveSideEffects and this
    // block's affectNeighborsAfterRemoval: BlockRemoval runs them in 26.3's order
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        BlockRemoval.onRemove(this, state, level, pos, newState, movedByPiston,
                () -> super.onRemove(state, level, pos, newState, movedByPiston));
    }

    // PORT: 1.21.1 asks every block for a codec (26.3 has none); only the block-list data report reads it
    @Override
    protected MapCodec<? extends NukadokoBlock> codec() {
        return BlockCodecs.of(this);
    }
}

package dev.nookworks.block;

import org.jspecify.annotations.Nullable;

import dev.nookworks.block.entity.SifterBlockEntity;
import dev.nookworks.registry.ModBlockEntities;
import dev.nookworks.registry.ModSounds;
import dev.nookworks.rope.HeldClick;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import dev.nookworks.port.core.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.ItemInteractionResult;
import dev.nookworks.port.core.ItemInteractions;
import dev.nookworks.port.core.BlockRemoval;
import dev.nookworks.port.core.RemovalHooks;
import com.mojang.serialization.MapCodec;
import dev.nookworks.port.core.BlockCodecs;

/**
 * Sifter block. Right-click with a siftable block (gravel, dirt, sand...) to sift one by hand; results pop out on
 * top. Right-click with an empty hand for its screen. Hoppers automate it; see {@link SifterBlockEntity}.
 */
public class SifterBlock extends BaseEntityBlock implements RemovalHooks {
    public SifterBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SifterBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, ModBlockEntities.SIFTER.get(), SifterBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof SifterBlockEntity sifter) {
            if (HeldClick.emptied(player)) {
                return InteractionResult.SUCCESS; // the press that sifted the last of the gravel, not one for the screen
            }
            MachineBlock.openScreen(player, sifter);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level instanceof ServerLevel serverLevel)) {
            // The client cannot see loot tables, but it does see item tags.
            return stack.is(SifterBlockEntity.SIFTABLE) ? ItemInteractionResult.SUCCESS : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!SifterBlockEntity.canSift(serverLevel, stack)) {
            if (stack.is(SifterBlockEntity.SIFTABLE)) {
                // tagged to sift but with no table to sift by (a pack's tag): said, as the client already took the click
                player.displayClientMessage(Component.translatable("message.nookworks.sifter.nothing"), true);
                return ItemInteractions.of(Clicks.REFUSED);
            }
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        ItemStack one = stack.copyWithCount(1);
        // By hand the mesh is not used: what it costs is time, and sifting by hand takes none to pay with.
        java.util.List<ItemStack> found = SifterBlockEntity.sift(serverLevel, pos, one);
        if (player instanceof net.minecraft.server.level.ServerPlayer sifter) {
            // the player's own job, as the machine's is its owner's (the pack's quests: what was sifted out, how often)
            dev.nookworks.machine.MachineJobs.doneBy(sifter, pos, state, null, java.util.List.of(one), found, false);
        }
        for (ItemStack result : found) {
            // out on top as a block's drop comes out, but not a drop: with the block_drops rule off, a block's drops are
            // not made, and the dirt put in would be gone for nothing
            ItemEntity item = new ItemEntity(serverLevel, pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, result);
            item.setDefaultPickUpDelay();
            serverLevel.addFreshEntity(item);
        }
        if (one.getItem() instanceof BlockItem blockItem) {
            BlockState sifted = blockItem.getBlock().defaultBlockState();
            // the block's crumble and its break sound, both from the level event (a sound of its own after it made two)
            // PORT: 26.3's PARTICLES_DESTROY_BLOCK is 2014 (the crumble alone); 1.21.1 has no such event, and its
            // PARTICLES_DESTROY_BLOCK is 2001, the crumble with the block's break sound - as this comment says it is meant
            level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos.above(), Block.getId(sifted));
        } else { // coarse salt and the like: a rustle of grains, and a few of them
            serverLevel.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, one),
                    pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, 8, 0.2, 0.05, 0.2, 0.02);
            level.playSound(null, pos, ModSounds.SIFTER_SIFT.get(), SoundSource.BLOCKS, 0.6F, 1.3F);
        }
        level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
        stack.consume(1, player);
        return ItemInteractionResult.SUCCESS;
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

    /** A comparator reads how full its slots are, as a machine's (the 2026-11-24 audit: it gave none). */
    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return net.minecraft.world.inventory.AbstractContainerMenu.getRedstoneSignalFromBlockEntity(level.getBlockEntity(pos));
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
    protected MapCodec<? extends SifterBlock> codec() {
        return BlockCodecs.of(this);
    }
}

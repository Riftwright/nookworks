package dev.nookworks.quench;

import java.util.Locale;

import dev.nookworks.rope.HeldClick;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.ItemInteractionResult;
import dev.nookworks.port.core.BlockRemoval;
import dev.nookworks.port.core.RemovalHooks;

/**
 * A cauldron of vegetable oil, a bucket's worth in three levels as water is: filled and emptied by bucket or pipe, and
 * what Velarium is quenched in (see {@link Quenching}). Rain does not fill it, and it puts out no fire - it is oil. A
 * red-hot ingot that falls into it is quenched as one a hopper feeds. What it quenched lies in it until a hand takes it or
 * a hopper draws it out ({@link #INGOT}), as a Composter keeps its bone meal: a cauldron is no machine, and puts nothing
 * out by itself (the user, 2026-12-27).
 */
public class OilCauldronBlock extends LayeredCauldronBlock implements RemovalHooks {
    /** The ingot lying in the cauldron. */
    public enum Ingot implements StringRepresentable {
        NONE,
        TEMPERED,
        /** Tempered in the last of the oil: a cauldron with nothing but the ingot in it, whatever {@link #LEVEL} says (1). */
        TEMPERED_DRY,
        /** One that came too late, cooled into a plain ingot. */
        PLAIN;

        @Override
        public String getSerializedName() {
            return this.name().toLowerCase(Locale.ROOT);
        }
    }

    public static final EnumProperty<Ingot> INGOT = EnumProperty.create("ingot", Ingot.class);

    public OilCauldronBlock(BlockBehaviour.Properties properties) {
        super(Biome.Precipitation.NONE, Quenching.OIL, properties);
        this.registerDefaultState(this.defaultBlockState().setValue(INGOT, Ingot.NONE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(INGOT);
    }

    /** The levels of oil in it: none once an ingot took the last. */
    public static int oil(BlockState state) {
        return state.getValue(INGOT) == Ingot.TEMPERED_DRY ? 0 : state.getValue(LEVEL);
    }

    @Override
    protected double getContentHeight(BlockState state) {
        return oil(state) == 0 ? 4.0 / 16.0 : super.getContentHeight(state);
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return oil(state);
    }

    /** With an ingot in it, a click takes the ingot, whatever is in hand: a bucket fills or empties it at the next. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        return state.getValue(INGOT) != Ingot.NONE ? ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION : super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (state.getValue(INGOT) == Ingot.NONE) {
            return super.useWithoutItem(state, level, pos, player, hit);
        }
        // not with the press that dipped it: a creative player's hand, empty since
        if (!level.isClientSide() && !HeldClick.emptied(player)) {
            Quenching.takeByHand(level, pos, player);
        }
        return InteractionResult.SUCCESS;
    }

    /**
     * NeoForge refreshes a cauldron's capabilities only when it stops or starts being a cauldron at all; ours have an item
     * handler a plain cauldron has not, so a cache that asked an empty cauldron (none) or this one (a bath) is told when
     * one turns into the other (r14); and when the last of the oil goes, or comes back, with an ingot in it.
     */
    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!oldState.is(this) || oil(oldState) == 0 != (oil(state) == 0)) {
            level.invalidateCapabilities(pos);
        }
    }

    /** Broken, blown up or drained with an ingot in it, it leaves the ingot, as a chest its things; a piston takes it along. */
    @Override
    public void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        // PORT: vanilla's part of affectNeighborsAfterRemoval runs in 1.21.1's super.onRemove
        if (!level.getBlockState(pos).is(this)) {
            Quenching.forget(level, pos);
            level.invalidateCapabilities(pos);
            if (!movedByPiston && state.getValue(INGOT) != Ingot.NONE) {
                Quenching.putOut(level, pos, Quenching.lyingIn(state));
            }
        }
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (entity instanceof ItemEntity item && item.getY() < pos.getY() + this.getContentHeight(state)) {
            Quenching.fallenIn(level, pos, item);
        }
    }

    /** A middle-click picks the Cauldron, as on vanilla's filled cauldrons (r25: it picked nothing). */
    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(Items.CAULDRON);
    }

    // PORT: 1.21.1 calls only onRemove where 26.3 calls the old block entity's preRemoveSideEffects and this
    // block's affectNeighborsAfterRemoval: BlockRemoval runs them in 26.3's order
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        BlockRemoval.onRemove(this, state, level, pos, newState, movedByPiston,
                () -> super.onRemove(state, level, pos, newState, movedByPiston));
    }
}

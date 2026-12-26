package dev.nookworks.fluid;

import org.jspecify.annotations.Nullable;

import dev.nookworks.block.Clicks;
import dev.nookworks.experience.Move;
import dev.nookworks.machine.SightGlass;
import dev.nookworks.mercury.MercuryBucketItem;
import dev.nookworks.oil.OilFluids;
import dev.nookworks.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.item.context.BlockPlaceContext;
import dev.nookworks.block.BodyShapes;

/**
 * Copper Tank (see {@link CopperTankBlockEntity}): a banded copper vessel on a frame plinth, its sight glasses
 * showing what is in it. A bucket or a bottle of water, oil, biodiesel, methanol or wood vinegar pours in; an empty one
 * draws out - at a tank of a column ({@link CopperTankColumn}), into and out of the column, as a pipe there does.
 */
public class CopperTankBlock extends BaseEntityBlock {
    /**
     * What the tank supports, as its shape was until 1.12: the plinth and a square vessel on it. Its shape now follows the
     * round vessel ({@link BodyShapes#COPPER_TANK}).
     */
    private static final VoxelShape SUPPORT = Shapes.or(Block.box(0, 0, 0, 16, 3, 16), Block.box(1, 3, 1, 15, 16, 15));

    public CopperTankBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(LineContent.PROPERTY, LineContent.EMPTY).setValue(SightGlass.LEVEL, 0));
        this.registerDefaultState(PipePorts.none(this.defaultBlockState()));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LineContent.PROPERTY, SightGlass.LEVEL);
        PipePorts.add(builder, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return PipePorts.withPorts(this.defaultBlockState(), context.getLevel(), context.getClickedPos());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return PipePorts.rotate(state, rotation);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return PipePorts.mirror(state, mirror);
    }

    /** A pipe joined or taken away beside it: the port on that side shown or not ({@link PipePorts}). */
    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side,
            BlockPos neighbourPos, BlockState neighbourState, RandomSource random) {
        return PipePorts.updated(super.updateShape(state, level, ticks, pos, side, neighbourPos, neighbourState, random), side, neighbourState);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CopperTankBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level,
            BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null
                : createTickerHelper(type, ModBlockEntities.COPPER_TANK.get(), CopperTankBlockEntity::serverTick);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BodyShapes.COPPER_TANK;
    }

    @Override
    protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        return SUPPORT;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof CopperTankBlockEntity tank)) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (stack.getItem() instanceof MercuryBucketItem) {
            // turned down, as at the mercury machines: it has no fluid capability, so it fell through and was poured out
            // as a pool beside the tank (r21, 2026-11-06)
            if (!level.isClientSide()) {
                player.sendOverlayMessage(Component.translatable("message.nookworks.mercury_bucket.into_tank"));
            }
            return Clicks.REFUSED;
        }
        Fluid poured = bottleOf(stack);
        ResourceHandler<FluidResource> whole = tank.whole(); // the column it stands in, or itself
        if (level.isClientSide() && (poured != null || stack.is(Items.GLASS_BOTTLE)
                || ItemAccess.forPlayerInteraction(player, hand).getCapability(Capabilities.Fluid.ITEM) != null)) {
            // The client does not know what the tank holds: the click ends here and the server decides. Had it gone
            // on, a bucket the server had just filled would be poured out in front of the tank.
            return InteractionResult.SUCCESS;
        }
        // a bottle: a quarter of a bucket in or out
        if (poured != null) {
            if (!level.isClientSide()) {
                if (Move.insertExactly(whole, FluidResource.of(poured), OilFluids.BOTTLE)) {
                    player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, new ItemStack(Items.GLASS_BOTTLE)));
                    level.playSound(null, pos, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 0.8F, 1.0F);
                    level.gameEvent(player, GameEvent.FLUID_PLACE, pos); // as a bucket of it is heard (FluidUtil)
                } else {
                    player.sendOverlayMessage(Component.translatable("message.nookworks.copper_tank.will_not_take"));
                    return Clicks.REFUSED;
                }
            }
            return InteractionResult.SUCCESS;
        }
        if (stack.is(Items.GLASS_BOTTLE)) {
            ItemStack filled = filledBottle(whole.getResource(0).getFluid());
            if (whole.getAmountAsLong(0) < OilFluids.BOTTLE || filled.isEmpty()) {
                player.sendOverlayMessage(Component.translatable("message.nookworks.copper_tank.too_little"));
                return Clicks.REFUSED;
            }
            if (!level.isClientSide() && Move.extractExactly(whole, whole.getResource(0), OilFluids.BOTTLE)) {
                player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, filled));
                level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 0.8F, 1.0F);
                level.gameEvent(player, GameEvent.FLUID_PICKUP, pos);
            }
            return InteractionResult.SUCCESS;
        }
        // a bucket, or anything else that holds fluid: the fluid item capability, as any tank takes it
        if (FluidUtil.interactWithFluidHandler(player, hand, pos, whole, null)) {
            return InteractionResult.SUCCESS;
        }
        var held = ItemAccess.forPlayerInteraction(player, hand).getCapability(Capabilities.Fluid.ITEM);
        if (held != null) {
            boolean empty = true;
            Fluid other = null;
            for (int i = 0; i < held.size(); i++) {
                empty &= held.getAmountAsLong(i) == 0;
                Fluid fluid = held.getResource(i).getFluid();
                if (held.getAmountAsLong(i) > 0 && !CopperTankBlockEntity.holds(fluid)) {
                    other = fluid;
                }
            }
            // an empty container: the tank has too little for it (a bucket takes a whole bucket); a liquid no Copper Tank
            // holds (lava): says so by name - it said "something else is in it, or it is full" of an empty tank (the
            // user, 2026-11-14); else it holds another liquid or is full
            player.sendOverlayMessage(empty ? Component.translatable("message.nookworks.copper_tank.too_little")
                    : other != null ? Component.translatable("message.nookworks.copper_tank.cannot_hold", other.getFluidType().getDescription())
                    : Component.translatable("message.nookworks.copper_tank.will_not_take"));
            return Clicks.REFUSED; // it moved nothing: the bucket is not poured out in front of the tank either
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS; // an empty hand reads it; anything else is used on it as on any block
        }
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof CopperTankBlockEntity tank) {
            tank.readout(player::sendOverlayMessage);
        }
        return InteractionResult.SUCCESS;
    }

    /**
     * The fluid a filled bottle pours: water, oil, biodiesel, methanol, wood vinegar, liquid experience, an add-on's
     * ({@link Bottles}); null for anything else.
     */
    public static @Nullable Fluid bottleOf(ItemStack stack) {
        return Bottles.fluidOf(stack);
    }

    /** A bottle of what the tank holds, or empty for a fluid there is no bottle of ({@link Bottles}). */
    public static ItemStack filledBottle(Fluid fluid) {
        return Bottles.filled(fluid);
    }

    /**
     * Comparators reading it through a block hear that it is gone, as with vanilla's containers; and the pipes at the
     * tanks over and under it ask again, as when one is set down ({@link CopperTankBlockEntity#onLoad}): one left alone
     * is handed its own tank once more.
     */
    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
        Containers.updateNeighboursAfterDestroy(state, level, pos);
        CopperTankColumn.neighboursAskAgain(level, pos);
        CopperTankColumn.comparatorsAlong(level, pos);
    }

    /** Set down on or under other tanks: the comparators at the column it joins read again ({@link CopperTankColumn#comparatorsAlong}). */
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide() && !oldState.is(this)) {
            CopperTankColumn.comparatorsAlong(level, pos);
        }
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return level.getBlockEntity(pos) instanceof CopperTankBlockEntity tank ? tank.comparatorSignal() : 0;
    }

    /** Mobs do not try to walk through it (as vanilla's cauldron): it stands a block tall, near a block wide. */
    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }
}

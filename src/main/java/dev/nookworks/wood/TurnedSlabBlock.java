package dev.nookworks.wood;

import java.util.function.Supplier;

import dev.nookworks.block.Clicks;
import dev.nookworks.feature.Permission;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.ItemInteractionResult;
import dev.nookworks.port.core.ItemInteractions;

/**
 * A wooden slab with its boards turned to run across ({@link TurnedPlanks}): the slab in every way but the look. It
 * drops and is picked as the slab; and the slab's item set into a turned half makes a turned double, as it would make a
 * double of a plain one - the slab's own placing knows only its own block, so this does it.
 */
public class TurnedSlabBlock extends SlabBlock {
    private final Supplier<? extends Block> plain;

    public TurnedSlabBlock(Supplier<? extends Block> plain, Properties properties) {
        super(properties);
        this.plain = plain;
    }

    /** The slab this is, turned. */
    public Block plain() {
        return plain.get();
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(plain.get());
    }

    /** Named as the plain one (26.3: the properties' overrideDescription, which 1.21.1 lacks). */
    @Override
    public String getDescriptionId() {
        return plain.get().getDescriptionId();
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        SlabType type = state.getValue(TYPE);
        if (type == SlabType.DOUBLE || stack.isEmpty() || !stack.is(plain.get().asItem())) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        // the faces a slab of its own kind is set into its other half from (SlabBlock#canBeReplaced)
        boolean above = hit.getLocation().y - pos.getY() > 0.5;
        Direction face = hit.getDirection();
        boolean into = type == SlabType.BOTTOM ? face == Direction.UP || above && face.getAxis().isHorizontal()
                : face == Direction.DOWN || !above && face.getAxis().isHorizontal();
        if (!into || !player.mayBuild() || !player.mayUseItemAt(pos, face, stack)) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        return ItemInteractions.of(this.fill(stack, state, level, pos, player, face));
    }

    /** Whether {@code stack} is the slab that fills this half, {@code state}, to a double. */
    boolean takes(ItemStack stack, BlockState state) {
        return state.getValue(TYPE) != SlabType.DOUBLE && !stack.isEmpty() && stack.is(this.plain.get().asItem());
    }

    /** The slab in hand set into the other half, turned as this one is. */
    InteractionResult fill(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, Direction face) {
        BlockState doubled = state.setValue(TYPE, SlabType.DOUBLE).setValue(WATERLOGGED, false);
        if (!level.isUnobstructed(doubled, pos, player == null ? CollisionContext.empty() : CollisionContext.of(player))) {
            return Clicks.REFUSED; // somebody stands on the half: as a plain slab's own placing asks
        }
        if (level instanceof ServerLevel server) {
            if (!Permission.mayPlace(server, pos, face, player, doubled)) {
                return Clicks.REFUSED;
            }
            level.setBlock(pos, doubled, Block.UPDATE_ALL);
            SoundType sound = doubled.getSoundType(level, pos, player);
            level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
            level.gameEvent(GameEvent.BLOCK_PLACE, pos, GameEvent.Context.of(player, doubled));
            player.awardStat(Stats.ITEM_USED.get(stack.getItem()));
            stack.consume(1, player);
        }
        return InteractionResult.SUCCESS;
    }
}

package dev.nookworks.decor;

import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.nookworks.block.BlockSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A kind of small thing that stands on one block with others ({@link SmallThings}): vanilla's candles, sea pickles and
 * turtle eggs, our glasses, mugs, set-down bottles and dishes in bowls, an add-on's bottles. It says which items are of
 * the kind, how large one stands, and how the block it stands in alone is read, taken apart and put together again - for
 * things of one kind keep the block they always had, and only things of two kinds or more stand in {@link SmallThingsBlock}.
 * <p>
 * An add-on makes one for a thing of its own and registers it at setup ({@link SmallThings#register}). Its tableware
 * ({@link TablewareBlock}) needs none: every such block is a kind of ours already.
 */
public interface SmallThing {
    /** Whether {@code stack} is one of these. */
    boolean is(ItemStack stack);

    /** Half the width of the room it takes, in pixels. */
    double half(ItemStack stack);

    /** Its top, in pixels: the height a click is aimed at. */
    double top(ItemStack stack);

    /** The rim a flower's stem leaves it at, in pixels up; below 0 for a thing no flower stands in. */
    default double rim(ItemStack stack) {
        return -1;
    }

    /** What a flower standing in it stands in. */
    default Vases.Water water(ItemStack stack) {
        return Vases.Water.DRY;
    }

    /** Whether it is set down by a sneaking use, as what a plain use drinks or eats is, and not by a plain one. */
    default boolean bySneaking() {
        return false;
    }

    /** Whether using {@code stack} so sets it down beside others. */
    default boolean joins(ItemStack stack, boolean sneaking) {
        return sneaking == this.bySneaking();
    }

    /** Whether an empty hand takes it back up without sneaking. */
    default boolean lifts() {
        return false;
    }

    /** Whether it stands to the front, as whoever set the first thing down sees it, the others behind it. */
    default boolean front() {
        return false;
    }

    /** At most this many of the kind on one block. */
    default int most() {
        return SmallThings.MOST;
    }

    /** Whether it may be set beside others in this world now (a part switched off); what stands so already stays. */
    default boolean allowed() {
        return true;
    }

    /** Whether things may be mixed with it at {@code pos} (a turtle egg on sand is left to hatch). */
    default boolean fits(LevelReader level, BlockPos pos) {
        return true;
    }

    /**
     * The things standing in {@code state} at {@code pos}, by their places, when it is the block of this kind alone: null
     * when it is not, or when what stands there is not to be mixed (in water, an egg about to hatch).
     */
    @Nullable List<ItemStack> standing(LevelReader level, BlockPos pos, BlockState state);

    /**
     * Before the block of this kind at {@code pos} makes way for the mixed one: what stands in the things as vases goes to
     * {@code vases}, and nothing is left in its block entity that it would drop.
     */
    default void lift(Level level, BlockPos pos, VaseSlots vases) {}

    /**
     * The block {@code things}, all of this kind, stand in alone, facing {@code facing} (candles lit, if {@code lit}); null
     * when they cannot (candles of two colours, more than it has room for).
     */
    @Nullable BlockState alone(List<ItemStack> things, Direction facing, boolean lit);

    /** Once {@link #alone}'s block stands at {@code pos}: {@code things} and what stood in them put into its block entity. */
    default void settle(Level level, BlockPos pos, List<ItemStack> things, VaseSlots vases) {}

    /**
     * The block one of it is drawn as, alone: its model is moved to where the thing stands. Null for a thing drawn another
     * way: as the model of its item ({@link #asItem}), else as the dish it is.
     */
    @Nullable BlockState look(ItemStack stack, Direction facing, boolean lit, boolean flower);

    /** Where it stands in {@link #look}'s model, {x, z} in pixels; null for the middle of what the model draws. */
    default double @Nullable [] foot(ItemStack stack) {
        return null;
    }

    /** With no {@link #look}: drawn as its item's model at its own size, its foot at the model's, not as a dish. */
    default boolean asItem() {
        return false;
    }

    /** The sound of its being set down. */
    default void sound(Level level, BlockPos pos, ItemStack stack) {
        BlockState look = this.look(stack, Direction.NORTH, false, false);
        BlockSoundSet sounds = (look == null ? Blocks.GLASS.defaultBlockState() : look).getSounds(level);
        BlockSounds.play(level, null, pos, sounds.placeSound(), SoundSource.BLOCKS, (sounds.volume() + 1) / 2, sounds.pitch() * 0.8F);
    }
}

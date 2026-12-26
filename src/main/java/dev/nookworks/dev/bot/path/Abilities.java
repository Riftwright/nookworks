package dev.nookworks.dev.bot.path;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.ToDoubleBiFunction;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

/**
 * What the walker may do on its way, and what it costs: the planner's side of the player (its tools, its blocks to
 * build with, how far it dares to fall) and of the person it plays with (which of their blocks it must never break).
 * Plain fields, set before a search; the defaults are a careful survival player with nothing in hand.
 */
public final class Abilities {
    /** Whether blocks may be broken on the way, and which: {@link #mayBreak} says yes to a block, {@link #breakTicks}
     *  says how long it takes (infinite: it cannot be). */
    public boolean canBreak;
    public BiPredicate<BlockState, BlockPos> mayBreak = (state, pos) -> false;
    public ToDoubleBiFunction<BlockState, BlockPos> breakTicks = (state, pos) -> Double.POSITIVE_INFINITY;
    /** Why {@link #mayBreak} said no to a block, for a failed search's message ("someone's build over it", "kept dry");
     *  null: the block's name alone. */
    public java.util.function.@Nullable BiFunction<BlockState, BlockPos, String> whyNotBreak;
    /** How many blocks there are to build with on the way (bridges, pillars); none: never planned. */
    public int placeBlocks;
    /** Whether the walker may sprint (food to spare): needed for the longer jumps. */
    public boolean canSprint = true;
    /** Whether jumps over gaps are planned at all. */
    public boolean parkour = true;
    /** Whether a step up may be taken diagonally (the body with room over both cells beside it at the new height), as
     *  a person goes up a hillside with the forward key and a side key. Off, a slope rising across the grid is gone up
     *  in a zigzag of one-block jogs, and the view turned at each (A6's walks). */
    public boolean diagonalUp;
    /** A fall up to this many blocks costs nothing but time (three is safe at full health in vanilla). */
    public double safeFall = 3.0;
    /** The most it may fall at all, hurting itself beyond {@link #safeFall} (none when its health is low). */
    public double maxFall = 3.0;
    /** How far one of Nookworks' elevators reaches (its server's setting): from one to the next above or below is a step.
     *  Nought, and they are blocks like any other. */
    public int elevatorRange;
    /** Only search inside this box, when set (a test's arena, a building site); {@link #boundsWhat} names it in a
     *  failed search's message. */
    public @Nullable BoundingBox bounds;
    public String boundsWhat = "the bounds it keeps to";
    /** The most nodes one search may open before it settles for the best partial path. */
    public int maxNodes = 80_000;
    /** The most cells in a row with the head under water (a breath's worth, with room to spare; more when the way is
     *  to air itself). */
    public int maxUnderwater = Pathfinder.MAX_UNDERWATER;
    /** Cells to take for rock, whatever is there (null: none): the edge of a hall's section already dug out, which it
     *  walked off again and again (2026-11-22). */
    public java.util.function.@Nullable Predicate<BlockPos> wall;
    /** Cells the planner takes for solid rock whatever is there (null: none) - a test of the eyes only: the wrong rule of
     *  #3 (unknown and wall cells as bedrock, a floor where there was none) made on purpose ({@code bot set ghost}). */
    public java.util.function.@Nullable Predicate<BlockPos> ghost;
    /** Places to keep clear of: a hostile mob, a creeper about to go off. */
    public final List<Avoid> avoid = new ArrayList<>();

    /** Somewhere to keep away from: within {@code radius} of {@code center}, each step there costs {@code penalty}
     *  more. */
    public record Avoid(Vec3 center, double radius, double penalty) {}

    public static Abilities walkOnly() {
        Abilities ab = new Abilities();
        ab.parkour = false;
        return ab;
    }
}

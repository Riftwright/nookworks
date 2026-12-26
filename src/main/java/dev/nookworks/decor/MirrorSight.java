package dev.nookworks.decor;

import java.util.function.Predicate;

import org.joml.Matrix4f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * What lies between an eye and a Standing Mirror's glass. Asked by the client when it draws the glass under a shader
 * pack (dev.nookworks.client.render.MirrorReflections); kept apart from the client so that a test can ask it too.
 */
public final class MirrorSight {
    /** The glass's face, half a pixel in front of the block's middle (as the model has it). */
    public static final float GLASS_OUT = 0.5F / 16;
    /** Where the glass is looked at: across it and up it from its middle, within its edges. */
    private static final double[] ACROSS = {-0.28, 0.0, 0.28};
    private static final double[] UP = {-0.75, -0.375, 0.0, 0.375, 0.75};

    /** How far the pane is taken to reach from its middle, across and up: a little more than the glass does. */
    private static final double HALF_WIDE = 0.55;
    private static final double HALF_HIGH = 1.05;

    private MirrorSight() {}

    /**
     * What the glass can show: all that lies on a line from the eye reflected in it through the pane. The rest was drawn
     * into its picture each frame as well, everything in 24 blocks for a strip of wall (the review of 2026-12-24).
     */
    public static final class Window {
        private final Vec3 eye;
        private final Vec3[] sides = new Vec3[4];

        private Window(Vec3 eye, Vec3[] corners, Vec3 middle) {
            this.eye = eye;
            for (int i = 0; i < 4; i++) {
                Vec3 side = corners[i].subtract(eye).cross(corners[(i + 1) % 4].subtract(eye));
                this.sides[i] = side.dot(middle.subtract(eye)) < 0 ? side.reverse() : side;
            }
        }

        /** Whether any of {@code box} may be seen in it. (Never says no of one that is; may say yes of one just outside.) */
        public boolean shows(AABB box) {
            for (Vec3 side : this.sides) {
                double x = (side.x > 0 ? box.maxX : box.minX) - this.eye.x;
                double y = (side.y > 0 ? box.maxY : box.minY) - this.eye.y;
                double z = (side.z > 0 ? box.maxZ : box.minZ) - this.eye.z;
                if (side.x * x + side.y * y + side.z * z < 0) {
                    return false;
                }
            }
            return true;
        }
    }

    /** {@link Window} of the mirror whose lower half is at {@code lower}, for {@code eye}, reflected: behind the glass; null for one that is not. */
    public static @Nullable Window window(BlockPos lower, Direction facing, Vec3 eye) {
        Vec3 centre = glassCentre(lower, facing);
        Vec3 out = Vec3.atLowerCornerOf(facing.getUnitVec3i());
        if (!(out.dot(eye.subtract(centre)) < -1.0E-3)) {
            return null;
        }
        Vec3 across = new Vec3(-out.z, 0, out.x).scale(HALF_WIDE);
        Vec3 up = new Vec3(0, HALF_HIGH, 0);
        return new Window(eye, new Vec3[] {centre.subtract(across).subtract(up), centre.add(across).subtract(up), centre.add(across).add(up),
                centre.subtract(across).add(up)}, centre);
    }

    /** Where the glass's face is: the plane it reflects in, through its middle. */
    public static Vec3 glassCentre(BlockPos lower, Direction facing) {
        return Vec3.atLowerCornerOf(lower).add(0.5 + facing.getStepX() * GLASS_OUT, 1.0, 0.5 + facing.getStepZ() * GLASS_OUT);
    }

    /**
     * Brings what is drawn on the glass nearer the eye without moving it on the screen: every point {@code from} blocks
     * before the mirror's middle goes along its own line to {@code eye} until it is {@code to} blocks before it.
     *
     * <p>Under a shader pack the glass's picture is drawn a little before the glass, or the pack's depth loses it to the
     * glass beneath. Moved straight out it slid sideways for an eye to one side, over the inside of the frame: a thin
     * line down the glass's edge there, of what the picture holds beyond the glass (2026-12-15).
     *
     * @param eye where the eye is, in what the points are measured in
     * @param eyeOut how far before the mirror's middle the eye is
     */
    public static Matrix4f nearer(Vector3fc eye, double eyeOut, double from, double to) {
        // an eye all but on the glass: no nearer than a tenth of the way, never through the eye
        float share = (float) Math.clamp((eyeOut - to) / Math.max(eyeOut - from, 1.0E-4), 0.1, 1.0);
        return new Matrix4f().translation(eye).scale(share).translate(-eye.x(), -eye.y(), -eye.z());
    }

    /**
     * Whether something see-through - a fluid, or a block {@code seeThrough} says is drawn so (stained glass, ice, a
     * window) - lies between the eye and the glass of the mirror whose lower half is at {@code lower}.
     *
     * <p>It matters under a shader pack. There the glass is painted over the pack's finished picture, and left out
     * where the world's depth says something stands before it; water and glass are in that depth too, so behind them
     * the glass was not painted, and what the pack had drawn beneath showed through them instead - the board its light
     * is measured on, dark with a pale stripe up it (the user, 2026-11-12, of a mirror seen from under water:
     * 「壊れちゃうね」; a mirror behind a window did the same). A mirror so veiled is not drawn at all: its silver
     * shows, lit and tinted by the pack as anything behind water or glass is. A solid thing before the glass needs none
     * of this - the depth hides the glass there, as it should - so the first thing on each line of sight decides.
     */
    public static boolean veiled(BlockGetter level, BlockPos lower, Direction facing, Vec3 eye, Predicate<BlockState> seeThrough) {
        Vec3 centre = glassCentre(lower, facing);
        Vec3 out = Vec3.atLowerCornerOf(facing.getUnitVec3i());
        Vec3 across = new Vec3(-out.z, 0, out.x);
        BlockPos upper = lower.above();
        for (double u : ACROSS) {
            for (double v : UP) {
                Vec3 to = centre.add(across.scale(u)).add(0, v, 0).add(out.scale(0.03));
                boolean through = BlockGetter.traverseBlocks(eye, to, level, (world, pos) -> {
                    if (pos.equals(lower) || pos.equals(upper)) {
                        return null; // the mirror's own frame
                    }
                    FluidState fluid = world.getFluidState(pos);
                    if (!fluid.isEmpty() && fluid.getShape(world, pos).clip(eye, to, pos) != null) {
                        return Boolean.TRUE;
                    }
                    BlockState state = world.getBlockState(pos);
                    if (state.isAir()) {
                        return null;
                    }
                    VoxelShape shape = state.getShape(world, pos);
                    if (shape.isEmpty() || shape.clip(eye, to, pos) == null) {
                        return null; // the line passes it by
                    }
                    return seeThrough.test(state);
                }, world -> Boolean.FALSE);
                if (through) {
                    return true;
                }
            }
        }
        return false;
    }
}

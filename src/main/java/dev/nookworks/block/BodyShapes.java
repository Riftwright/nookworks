package dev.nookworks.block;

import java.util.Map;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * The shapes of the machines and vessels drawn smaller than their block: round tanks, columns, and cabinets lower than a
 * block with a part on top. Their outline and what is stood on follow what is drawn, so a player at a tank's edge or on a
 * Diesel Generator stands on it rather than in the air over it (the user, 2026-12-06: 「タンクも端っこぎりぎりに立つと
 * 浮いているように見えるよね」). Each is a few boxes, built once: the round bodies in steps, as their models are.
 * <p>
 * What a block gives support to (a torch, a lantern, a plate set on it) stays the full block it was: {@link #SUPPORT}.
 */
public final class BodyShapes {
    /** What the blocks below support, as before they had shapes of their own: the whole block. */
    public static final VoxelShape SUPPORT = Shapes.block();

    /**
     * The properties of a block that was a whole block before it had a shape of its own, kept as they were: it conducts
     * redstone, and a chest under it stays shut. The game reads that off the shape unless told, and a machine that stopped a
     * signal or let a chest open under it would break what players built.
     * <p>
     * Not that it suffocates: the game takes that for "no room here" and pushes a player standing on the machine's lower
     * part off it, its taller part being in the same block as their feet, and it darkens the view beside a round column
     * (1.12 to 1.13). Left to the shape, as the Copper Tank's is.
     */
    public static BlockBehaviour.Properties solid(BlockBehaviour.Properties properties) {
        return properties.isRedstoneConductor((state, level, pos) -> true);
    }

    /** The wide round body most vessels share - 14 across, its corners cut in steps - from {@code y0} to {@code y1}. */
    static VoxelShape round(double y0, double y1) {
        return Shapes.or(Block.box(1, y0, 5, 15, y1, 11), Block.box(2, y0, 3, 14, y1, 13), Block.box(3, y0, 2, 13, y1, 14),
                Block.box(5, y0, 1, 11, y1, 15));
    }

    /** One step narrower: 12 across (lids, pump heads, the Condenser's body). */
    static VoxelShape narrow(double y0, double y1) {
        return Shapes.or(Block.box(2, y0, 5, 14, y1, 11), Block.box(3, y0, 3, 13, y1, 13), Block.box(5, y0, 2, 11, y1, 14));
    }

    /** Two steps narrower: 10 across (tubes, caps, the Spawn Egg Brewer's flask). */
    static VoxelShape narrower(double y0, double y1) {
        return Shapes.or(Block.box(3, y0, 5, 13, y1, 11), Block.box(4, y0, 4, 12, y1, 12), Block.box(5, y0, 3, 11, y1, 13));
    }

    /** A machine's cabinet, the block's full width, to {@code top}. */
    static VoxelShape cabinet(double top) {
        return Block.box(0, 0, 0, 16, top, 16);
    }

    /** The Copper Tank: its square plinth and the round vessel, with its lid (a pixel narrower, a pixel high) taken at its width. */
    public static final VoxelShape COPPER_TANK = Shapes.or(Block.box(0, 0, 0, 16, 3, 16), round(3, 16));
    /** The Stirring Tank: plinth, a shorter vessel with its lid, and the motor on top. */
    public static final VoxelShape STIRRING_TANK = Shapes.or(Block.box(0, 0, 0, 16, 3, 16), round(3, 13), Block.box(5, 13, 5, 11, 16, 11));
    /** The Water Pump: its cabinet, the round head over it and the small dome. */
    public static final VoxelShape WATER_PUMP = Shapes.or(cabinet(11), narrow(11, 15), Block.box(5, 15, 5, 11, 16, 11));
    /** The Vacuum Distiller: its cabinet and the round boiler, flanged at the top. */
    public static final VoxelShape DISTILLER = Shapes.or(cabinet(8), round(8, 16));
    /** A Distillation Column: a tube between two wide flanges, taken at the flanges' width. */
    public static final VoxelShape DISTILLATION_COLUMN = round(0, 16);
    /** The Condenser: its finned body at the fins' width, the cap and the hood. */
    public static final VoxelShape CONDENSER = Shapes.or(round(0, 12), narrower(12, 14), Block.box(4, 14, 4, 12, 16, 12));
    /** The Printing Press: its cabinet and the two rollers on top. */
    public static final VoxelShape PRINTING_PRESS = Shapes.or(cabinet(12), Block.box(1, 12, 3, 15, 15, 6), Block.box(1, 12, 10, 15, 15, 13));
    /** The Compressor: its cabinet and the housing on top. */
    public static final VoxelShape COMPRESSOR = Shapes.or(cabinet(12), Block.box(3, 12, 3, 13, 16, 13));
    /** The Crusher: its cabinet, the neck and the mouth. */
    public static final VoxelShape CRUSHER = Shapes.or(cabinet(11), Block.box(2, 11, 2, 14, 13, 14), Block.box(1, 13, 1, 15, 16, 15));
    /** The Diesel Generator, by its facing: its cabinet and the exhaust stack at a back corner. */
    public static final Map<Direction, VoxelShape> DIESEL_GENERATOR = Shapes.rotateHorizontal(
            Shapes.or(cabinet(12), Block.box(2, 12, 10, 6, 16, 14)));
    /** The Spawner Controller, by its facing: the low console and the screen standing at its back. */
    public static final Map<Direction, VoxelShape> SPAWNER_CONTROLLER = Shapes.rotateHorizontal(
            Shapes.or(Block.box(0, 0, 0, 16, 5, 16), Block.box(0, 5, 13, 16, 16, 16)));
    /** The Spawn Egg Brewer: its plate, the flask and the band round its foot, its neck and stopper, the amethyst, and the rods across. */
    public static final VoxelShape SPAWN_EGG_BREWER = Shapes.or(Block.box(1, 0, 1, 15, 2, 15), narrow(2, 4), narrower(4, 10),
            Block.box(5, 10, 5, 11, 13, 11), Block.box(7, 13, 7, 9, 16, 9), Block.box(1, 2, 7, 15, 12, 9));
    /** A Glazed Flower Pot: its body and the wider rim, a pixel higher than vanilla's pot. */
    public static final VoxelShape GLAZED_FLOWER_POT = Shapes.or(Block.box(4.5, 0, 4.5, 11.5, 5, 11.5), Block.box(4, 5, 4, 12, 7, 12));

    private BodyShapes() {}
}

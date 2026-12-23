package dev.nookworks.decor;

import org.jspecify.annotations.Nullable;

import dev.nookworks.item.WoolShearsItem;
import dev.nookworks.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockItemTags;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A block entity whose vessels hold flowers as vases ({@link Vases}): the set-down bottles, the wine glasses and mugs.
 * How a player tends them is the same for all, here.
 */
public interface VaseHolder {
    /** Whether a vessel stands at {@code place}. */
    boolean holds(int place);

    /** What stands in the vessel at {@code place} now (a cut flower wilted away, its twig); empty when nothing does. */
    ItemStack flower(int place);

    /** How far its stem has been cut back. */
    int cut(int place);

    /** Stands one of {@code flower} there, turned to {@code turn}; what stood there comes back (empty if nothing). */
    ItemStack putFlower(int place, ItemStack flower, float turn);

    void turnTo(int place, float turn);

    /** Cuts its stem back a step; false when nothing stands there, or it is as short as it goes. */
    boolean cutBack(int place);

    /** What stood there, taken out; empty when nothing did. */
    ItemStack takeFlower(int place);

    /**
     * {@code held} used on the vessel at {@code place}: a cut flower or a twig stands in it, turned to face whoever put
     * it in, give or take a little (one already there comes out, into the inventory; the same one again only turns it to
     * face them); the Fine Shears cut its stem back a step; a planted flower's item is not a cut flower, and says so.
     * Sneaking or not. Not in adventure mode, as setting vessels down and taking them up is not. Null when {@code held}
     * has nothing to do with it.
     */
    static @Nullable InteractionResult tend(Level level, BlockPos pos, Player player, InteractionHand hand, ItemStack held,
            int place, VaseHolder vases) {
        if (place < 0 || !vases.holds(place)) {
            return null;
        }
        boolean flower = Vases.stands(held);
        boolean cut = held.getItem() instanceof WoolShearsItem && !vases.flower(place).isEmpty();
        boolean planted = !flower && held.is(BlockItemTags.FLOWERS.item());
        if (!flower && !cut && !planted) {
            return null;
        }
        if (!player.mayBuild()) {
            return InteractionResult.PASS;
        }
        if (planted) {
            // a flower as picked is a plant, roots and all: cut one from a planted one to stand it in here
            if (!level.isClientSide()) {
                player.sendOverlayMessage(Component.translatable("message.nookworks.vase.cut_it_first"));
            }
            return InteractionResult.CONSUME; // the end of the click: a FAIL went on to plant it beside the vessel (r26)
        }
        if (cut && vases.cut(place) >= CutFlowers.MAX_STEM_CUT) {
            return InteractionResult.PASS; // as short as it goes
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (flower) {
            // turned to face the one putting it in (the way they look, turned round), give or take a little: flowers
            // stood in from one spot do not all look quite the same way (the lean does the rest)
            float turn = player.getYRot() + 180.0F + (level.getRandom().nextFloat() - 0.5F) * 16.0F;
            if (Vases.same(held, vases.flower(place))) {
                vases.turnTo(place, turn); // the same one again: turned to face them, nothing used
            } else {
                ItemStack was = vases.putFlower(place, held, turn);
                held.consume(1, player);
                give(player, was);
            }
            level.playSound(null, pos, ModSounds.PLACED_BOTTLES_CLINK.get(), SoundSource.BLOCKS, 0.35F, 1.35F);
        } else {
            vases.cutBack(place);
            held.hurtAndBreak(1, player, hand);
            level.playSound(null, pos, SoundEvents.GROWING_PLANT_CROP, SoundSource.BLOCKS, 0.8F, 1.3F);
        }
        level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
        return InteractionResult.SUCCESS;
    }

    /** An empty hand on the vessel at {@code place} takes out what stands in it, into the inventory; false when nothing does. */
    static boolean takeOut(Level level, BlockPos pos, Player player, int place, VaseHolder vases) {
        ItemStack taken = vases.takeFlower(place);
        if (taken.isEmpty()) {
            return false;
        }
        give(player, taken);
        level.playSound(null, pos, ModSounds.PLACED_BOTTLES_CLINK.get(), SoundSource.BLOCKS, 0.3F, 1.45F);
        level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
        return true;
    }

    /** Which way what stands at {@code place} faces, in degrees as an entity's yaw. */
    float turn(int place);

    /**
     * Boxes round what stands in each vessel of a set at {@code spots} (in pixels, their rims at {@code rims}), as the
     * renderer stands and leans it ({@link VaseFlowers}): a thin one round its stem from the rim up, a wider one round its
     * bloom at the top - {x0, y0, z0, x1, y1, z1} in pixels, by vessel (none where nothing stands). What a click up among
     * the flowers lands on, so a flower in front does not stand in the way of the one behind beyond its own stem and
     * bloom (seen in the agent client, 2026-12-01: a column the width of a bloom from rim to top, round each, took the
     * clicks meant for the ones behind).
     */
    static double[][][] flowerBoxes(double[][] spots, double[] rims, VaseHolder vases) {
        boolean[] shown = new boolean[spots.length];
        float[] turns = new float[spots.length];
        for (int i = 0; i < spots.length; i++) {
            shown[i] = !vases.flower(i).isEmpty();
            turns[i] = vases.turn(i);
        }
        double[][][] boxes = new double[spots.length][][];
        for (int i = 0; i < spots.length; i++) {
            if (!shown[i]) {
                boxes[i] = new double[0][];
                continue;
            }
            double rim = rims[i];
            int height = VaseFlowers.height(vases.cut(i), VaseFlowers.rise(i, shown, turns, spots));
            double length = 10 + 1.5 * (VaseFlowers.WHOLE - height); // a whole flower's bloom is about ten pixels over the rim
            float[] lean = VaseFlowers.lean(i, shown, turns, spots);
            double off = lean == null ? 0 : length * Math.sin(Math.toRadians(lean[1]));
            double tx = spots[i][0] + (lean == null ? 0 : Math.sin(Math.toRadians(lean[0])) * off);
            double tz = spots[i][1] + (lean == null ? 0 : Math.cos(Math.toRadians(lean[0])) * off);
            double top = Math.min(16, rim + length);
            double bloom = Math.max(rim, top - 5);
            boxes[i] = new double[][] {
                    {Math.min(spots[i][0], tx) - 1, rim, Math.min(spots[i][1], tz) - 1, Math.max(spots[i][0], tx) + 1, bloom,
                            Math.max(spots[i][1], tz) + 1},
                    {tx - 2.5, bloom, tz - 2.5, tx + 2.5, top, tz + 2.5}};
        }
        return boxes;
    }

    /** The same with every rim at {@code rim}: a set of one kind (as 1.15's add-ons call it). */
    static double[][][] flowerBoxes(double[][] spots, double rim, VaseHolder vases) {
        return flowerBoxes(spots, same(rim, spots.length), vases);
    }

    /** The boxes of {@link #flowerBoxes} as a shape, within the block. */
    static net.minecraft.world.phys.shapes.VoxelShape flowerShape(double[][] spots, double rim, VaseHolder vases) {
        return flowerShape(spots, same(rim, spots.length), vases);
    }

    /** The same, each vessel's rim its own ({@code rims}, by place). */
    static net.minecraft.world.phys.shapes.VoxelShape flowerShape(double[][] spots, double[] rims, VaseHolder vases) {
        net.minecraft.world.phys.shapes.VoxelShape shape = net.minecraft.world.phys.shapes.Shapes.empty();
        for (double[][] vessel : flowerBoxes(spots, rims, vases)) {
            for (double[] box : vessel) {
                shape = net.minecraft.world.phys.shapes.Shapes.or(shape, net.minecraft.world.level.block.Block.box(
                        clamp(box[0]), clamp(box[1]), clamp(box[2]), clamp(box[3]), clamp(box[4]), clamp(box[5])));
            }
        }
        return shape;
    }

    private static double[] same(double rim, int count) {
        double[] rims = new double[count];
        java.util.Arrays.fill(rims, rim);
        return rims;
    }

    private static double clamp(double px) {
        return Math.max(0, Math.min(16, px));
    }

    /**
     * Which vessel of a set at {@code spots} (their rim at {@code rim}) a click at {@code hit} is on: the one whose
     * flower it landed on ({@link #flowerBoxes}), else the vessel nearest where it landed.
     */
    static int pick(BlockHitResult hit, BlockPos pos, double[][] spots, double rim, VaseHolder vases) {
        double hx = (hit.getLocation().x - pos.getX()) * 16;
        double hy = (hit.getLocation().y - pos.getY()) * 16;
        double hz = (hit.getLocation().z - pos.getZ()) * 16;
        if (hy > rim + 0.01) {
            int flower = flowerAt(hx, hy, hz, spots, same(rim, spots.length), vases);
            if (flower >= 0) {
                return flower;
            }
        }
        int best = 0;
        double nearest = Double.MAX_VALUE;
        for (int i = 0; i < spots.length; i++) {
            double d = (spots[i][0] - hx) * (spots[i][0] - hx) + (spots[i][1] - hz) * (spots[i][1] - hz);
            if (d < nearest) {
                nearest = d;
                best = i;
            }
        }
        return best;
    }

    /** Which vessel's flower the point {@code hx}, {@code hy}, {@code hz} (in pixels) is on ({@link #flowerBoxes}); -1 for none. */
    static int flowerAt(double hx, double hy, double hz, double[][] spots, double[] rims, VaseHolder vases) {
        int best = -1;
        double nearest = Double.MAX_VALUE;
        double[][][] boxes = flowerBoxes(spots, rims, vases);
        for (int i = 0; i < boxes.length; i++) {
            for (double[] box : boxes[i]) {
                double e = 0.05;
                if (hx >= box[0] - e && hx <= box[3] + e && hy >= box[1] - e && hy <= box[4] + e && hz >= box[2] - e && hz <= box[5] + e) {
                    double cx = (box[0] + box[3]) / 2 - hx;
                    double cy = (box[1] + box[4]) / 2 - hy;
                    double cz = (box[2] + box[5]) / 2 - hz;
                    double d = cx * cx + cy * cy + cz * cz;
                    if (d < nearest) {
                        nearest = d;
                        best = i;
                    }
                }
            }
        }
        return best;
    }

    private static void give(Player player, ItemStack stack) {
        if (!stack.isEmpty() && !player.getInventory().add(stack)) {
            player.drop(stack, false, Prediction.PREDICTED);
        }
    }
}

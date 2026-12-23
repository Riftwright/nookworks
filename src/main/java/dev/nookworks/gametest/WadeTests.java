package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.function.Supplier;

import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModOil;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Bodies move through our fluids (KeptFluid#move, WadeFluidType's until 26.4): NeoForge 26.3 left anyone in a modded fluid frozen, not even falling,
 * unless the fluid moved them itself (the user, 2026-11-04: 「植物油踏むと、全く動けなくなる」).
 */
final class WadeTests {
    private WadeTests() {}

    static void register() {
        test("a_body_sinks_and_moves_in_vegetable_oil", 60, helper -> wades(helper, ModOil.VEGETABLE_OIL::get));
        test("a_body_sinks_and_moves_in_biodiesel", 60, helper -> wades(helper, ModOil.BIODIESEL_BLOCK::get));
        test("a_body_sinks_and_moves_in_methanol", 60, helper -> wades(helper, ModOil.METHANOL_BLOCK::get));
        test("a_body_sinks_and_moves_in_liquid_experience", 60, helper -> wades(helper, ModBlocks.LIQUID_EXPERIENCE::get));
        test("a_body_sinks_and_moves_in_mercury", 60, helper -> wades(helper, ModBlocks.MERCURY::get));
        test("what_water_washes_away_drops_once", 120, helper -> washes(helper, () -> Blocks.WATER)); // the control
        test("what_vegetable_oil_washes_away_drops_once", 120, helper -> washes(helper, ModOil.VEGETABLE_OIL::get));
        test("what_biodiesel_washes_away_drops_once", 120, helper -> washes(helper, ModOil.BIODIESEL_BLOCK::get));
        test("what_methanol_washes_away_drops_once", 120, helper -> washes(helper, ModOil.METHANOL_BLOCK::get));
        test("what_wood_vinegar_washes_away_drops_once", 120, helper -> washes(helper, ModOil.WOOD_VINEGAR_BLOCK::get));
        test("what_liquid_experience_washes_away_drops_once", 120, helper -> washes(helper, ModBlocks.LIQUID_EXPERIENCE::get));
        test("what_mercury_washes_away_drops_once", 120, helper -> washes(helper, ModBlocks.MERCURY::get));
    }

    /** A torch a liquid flows over comes down as one torch (two on 26.4.0 up to 1.15.0: {@code KeptFluid#beforeDestroyingBlock} there). */
    private static void washes(GameTestHelper helper, Supplier<? extends Block> fluid) {
        for (int x = 1; x <= 4; x++) {
            for (int z = 1; z <= 3; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
                helper.setBlock(new BlockPos(x, 2, z), z == 2 && (x == 2 || x == 3) ? Blocks.AIR : Blocks.GLASS);
            }
        }
        BlockPos torch = new BlockPos(3, 2, 2);
        helper.setBlock(torch, Blocks.TORCH);
        helper.setBlock(new BlockPos(2, 2, 2), fluid.get());
        helper.startSequence().thenWaitUntil(() -> check(helper, !helper.getBlockState(torch).is(Blocks.TORCH), "it flows over the torch"))
                .thenExecuteAfter(3, () -> {
                    int torches = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                            new net.minecraft.world.phys.AABB(helper.absolutePos(torch)).inflate(2.5),
                            lying -> lying.getItem().is(net.minecraft.world.item.Items.TORCH)).stream().mapToInt(lying -> lying.getItem().getCount()).sum();
                    check(helper, torches == 1, "one torch lies there: " + torches);
                }).thenSucceed();
    }

    /** A pool three deep in a glass box; an armour stand let go near its top sinks, and pushed sideways it goes. */
    private static void wades(GameTestHelper helper, Supplier<? extends Block> fluid) {
        for (int x = 0; x <= 4; x++) {
            for (int z = 0; z <= 4; z++) {
                for (int y = 1; y <= 4; y++) {
                    boolean wall = x == 0 || x == 4 || z == 0 || z == 4;
                    helper.setBlock(new BlockPos(x, y, z), wall ? Blocks.GLASS.defaultBlockState()
                            : y <= 3 ? fluid.get().defaultBlockState() : Blocks.AIR.defaultBlockState());
                }
            }
        }
        ArmorStand stand = helper.spawn(EntityTypes.ARMOR_STAND, new Vec3(1.5, 3.3, 2.5));
        stand.setPermanentlyInvulnerable(true); // mercury poisons and hurts what is in it
        double startY = stand.getY();
        helper.runAfterDelay(25, () -> {
            double sunk = startY - stand.getY();
            check(helper, sunk > 0.5, "an armour stand sinks in it (went down " + sunk + ")");
            double startX = stand.getX();
            stand.setDeltaMovement(0.3, 0.0, 0.0);
            helper.runAfterDelay(5, () -> {
                double moved = stand.getX() - startX;
                check(helper, moved > 0.2, "pushed sideways it moves (went " + moved + ")");
                helper.succeed();
            });
        });
    }
}

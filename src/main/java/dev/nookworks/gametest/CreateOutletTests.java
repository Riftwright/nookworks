package dev.nookworks.gametest;

import static dev.nookworks.gametest.CreateTests.createBlock;
import static dev.nookworks.gametest.NookworksGameTests.check;

import java.util.ArrayList;
import java.util.List;

import com.simibubi.create.content.kinetics.belt.item.BeltConnectorItem;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.simibubi.create.content.logistics.depot.DepotBlockEntity;
import com.simibubi.create.content.logistics.funnel.BeltFunnelBlock;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.filtering.FilteringBehaviour;

import dev.nookworks.machine.CrusherBlockEntity;
import dev.nookworks.port.test.GameTestHelper;
import dev.nookworks.recycling.CompressorBlockEntity;
import dev.nookworks.recycling.RecyclerBlock;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModRecycling;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;

/**
 * PORT: what our machines make goes out by the outlet Create's player set on them (machine.ForeignOutlets,
 * compat.create.CreateOutlets), and is let go under them only with none. Each machine stands in the air, and where
 * every thing came out is read off where it lies: a count alone cannot tell the funnel's work from the machine's own
 * dropping (the test before these passed with the funnel never touched). Registered only with Create.
 */
final class CreateOutletTests {
    private CreateOutletTests() {}

    private static final BlockPos AT = new BlockPos(3, 4, 3);
    private static final int MADE = 7;

    static void register() {
        ForeignOutletTests.MACHINES.forEach((machine, slot) -> {
            for (String how : List.of("andesite_side", "brass_side", "andesite_below")) {
                test("takes_what_a_" + machine + "_made_" + how, 160, h -> takes(h, machine, slot, how));
            }
        });
        test("on_the_recyclers_intake_takes_what_it_made", 160, CreateOutletTests::onTheIntake);
        test("stopped_by_redstone_keeps_it_in_the_machine", 160, CreateOutletTests::stopped);
        test("whose_filter_passes_it_over_leaves_it_to_fall", 100, CreateOutletTests::filteredOut);
        test("set_to_put_in_leaves_it_to_fall", 100, CreateOutletTests::puttingIn);
        test("taken_away_lets_what_waited_fall", 100, CreateOutletTests::takenAway);
        test("comes_after_a_container_below", 100, CreateOutletTests::containerBelow);
        test("set_to_four_at_a_time_gets_four_of_a_crusher", 600, CreateOutletTests::fourFromCrusher);
        test("set_to_four_at_a_time_gets_four_of_a_compressor", 400, CreateOutletTests::fourFromCompressor);
        test("over_a_depot_fills_it", 160, CreateOutletTests::overDepot);
        test("over_a_belt_going_away_fills_it_and_waits_while_it_stands", 300, CreateOutletTests::overBelt);
        test("over_a_belt_coming_in_leaves_it_to_fall", 200, CreateOutletTests::overBeltComingIn);
        NookworksGameTests.test("create_outlet_chute_drawing_up_takes_what_a_crusher_made", 200, CreateOutletTests::chuteAbove);
    }

    private static void test(String name, int ticks, java.util.function.Consumer<GameTestHelper> body) {
        NookworksGameTests.test("create_outlet_funnel_" + name, ticks, body);
    }

    // ---- what lies where ----

    /** How many of {@code item} lie about the machine: under it, on top of it, and out on its east, where the funnel is. */
    private record Lying(int under, int above, int east) {
        static Lying of(GameTestHelper helper, Item item) {
            BlockPos at = helper.absolutePos(AT);
            int under = 0;
            int above = 0;
            int east = 0;
            for (ItemEntity entity : helper.getLevel().getEntities(EntityType.ITEM, new AABB(at).inflate(4, 6, 4), e -> e.getItem().is(item))) {
                int count = entity.getItem().getCount();
                if (entity.getX() - at.getX() >= 1.0) {
                    east += count;
                } else if (entity.getY() - at.getY() >= 0.9) {
                    above += count;
                } else {
                    under += count;
                }
            }
            return new Lying(under, above, east);
        }
    }

    private static Container machine(GameTestHelper helper, String id) {
        Block block = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(dev.nookworks.Nookworks.id(id));
        helper.setBlock(AT, block);
        if (block == ModRecycling.RECYCLER.get()) {
            helper.setBlock(AT.above(), block.defaultBlockState().setValue(RecyclerBlock.HALF, DoubleBlockHalf.UPPER));
        }
        return (Container) helper.getLevel().getBlockEntity(helper.absolutePos(AT));
    }

    private static Container crusherWithGravel(GameTestHelper helper) {
        Container crusher = machine(helper, "crusher");
        crusher.setItem(CrusherBlockEntity.OUTPUT, new ItemStack(Items.GRAVEL, MADE));
        return crusher;
    }

    private static FilteringBehaviour filter(GameTestHelper helper, BlockPos funnel, ItemStack stack) {
        FilteringBehaviour filter = BlockEntityBehaviour.get(helper.getLevel(), helper.absolutePos(funnel), FilteringBehaviour.TYPE);
        filter.setFilter(stack);
        return filter;
    }

    // ---- the tests ----

    /** Seven of a thing a machine has made, a funnel set on it to take out: all seven come out of the funnel, none under or on top of the machine. */
    private static void takes(GameTestHelper helper, String id, int slot, String how) {
        Container box = machine(helper, id);
        Direction side = how.endsWith("below") ? Direction.DOWN : Direction.EAST;
        CreateLogisticsTests.funnel(helper, AT.relative(side), side, true, how.startsWith("brass"));
        box.setItem(slot, new ItemStack(Items.GRAVEL, MADE));
        helper.succeedWhen(() -> {
            Lying lying = Lying.of(helper, Items.GRAVEL);
            // straight under it: a hand machine's front would have let it fall a block to the north
            boolean straight = side != Direction.DOWN || helper.getLevel().getEntities(EntityType.ITEM, new AABB(helper.absolutePos(AT)).inflate(4, 6, 4),
                    e -> e.getItem().is(Items.GRAVEL) && Math.abs(e.getZ() - helper.absolutePos(AT).getZ() - 0.5) > 0.5).isEmpty();
            check(helper, straight && (side == Direction.DOWN ? lying.under() : lying.east()) == MADE && box.getItem(slot).isEmpty(),
                    "all out by the funnel: " + lying + ", " + box.getItem(slot) + " kept");
        });
    }

    private static void onTheIntake(GameTestHelper helper) {
        Container box = machine(helper, "recycler");
        CreateLogisticsTests.funnel(helper, AT.above().east(), Direction.EAST, true, false);
        box.setItem(1, new ItemStack(Items.GRAVEL, MADE));
        helper.succeedWhen(() -> check(helper, Lying.of(helper, Items.GRAVEL).east() == MADE, "out by the funnel: " + Lying.of(helper, Items.GRAVEL)));
    }

    private static void stopped(GameTestHelper helper) {
        BlockPos funnel = AT.east();
        Container crusher = machine(helper, "crusher");
        helper.setBlock(funnel, createBlock("andesite_funnel").defaultBlockState()
                .setValue(com.simibubi.create.content.logistics.funnel.AbstractDirectionalFunnelBlock.FACING, Direction.EAST)
                .setValue(com.simibubi.create.content.logistics.funnel.FunnelBlock.EXTRACTING, true));
        helper.setBlock(funnel.above(), Blocks.REDSTONE_BLOCK);
        helper.startSequence().thenExecuteAfter(5, () -> {
            check(helper, helper.getBlockState(funnel).getValue(BlockStateProperties.POWERED), "the funnel is powered");
            crusher.setItem(CrusherBlockEntity.OUTPUT, new ItemStack(Items.GRAVEL, MADE));
        }).thenExecuteAfter(40, () -> {
            Lying lying = Lying.of(helper, Items.GRAVEL);
            check(helper, crusher.getItem(CrusherBlockEntity.OUTPUT).getCount() == MADE && lying.equals(new Lying(0, 0, 0)),
                    "it waits in the machine: " + crusher.getItem(CrusherBlockEntity.OUTPUT) + ", " + lying);
            helper.setBlock(funnel.above(), Blocks.AIR);
        }).thenWaitUntil(() -> check(helper, Lying.of(helper, Items.GRAVEL).equals(new Lying(0, 0, MADE)),
                "let go, the funnel takes it: " + Lying.of(helper, Items.GRAVEL))).thenSucceed();
    }

    private static void filteredOut(GameTestHelper helper) {
        CreateLogisticsTests.funnel(helper, AT.east(), Direction.EAST, true, true);
        filter(helper, AT.east(), new ItemStack(Items.DIAMOND));
        crusherWithGravel(helper);
        helper.succeedWhen(() -> check(helper, Lying.of(helper, Items.GRAVEL).equals(new Lying(MADE, 0, 0)),
                "a funnel for diamonds: the gravel falls as it did: " + Lying.of(helper, Items.GRAVEL)));
    }

    private static void puttingIn(GameTestHelper helper) {
        CreateLogisticsTests.funnel(helper, AT.east(), Direction.EAST, false, false);
        crusherWithGravel(helper);
        helper.succeedWhen(() -> check(helper, Lying.of(helper, Items.GRAVEL).equals(new Lying(MADE, 0, 0)),
                "a funnel that feeds it: the gravel falls as it did: " + Lying.of(helper, Items.GRAVEL)));
    }

    private static void takenAway(GameTestHelper helper) {
        // something lying before the funnel holds it up
        CreateLogisticsTests.funnel(helper, AT.east(), Direction.EAST, true, false);
        helper.setBlock(AT.east().below(), Blocks.STONE);
        Container crusher = crusherWithGravel(helper);
        helper.startSequence().thenExecuteAfter(40, () -> {
            check(helper, crusher.getItem(CrusherBlockEntity.OUTPUT).getCount() == MADE - 1 && Lying.of(helper, Items.GRAVEL).equals(new Lying(0, 0, 1)),
                    "one out and lying there, the rest waits: " + crusher.getItem(CrusherBlockEntity.OUTPUT) + ", " + Lying.of(helper, Items.GRAVEL));
            helper.setBlock(AT.east(), Blocks.AIR);
        }).thenWaitUntil(() -> check(helper, crusher.getItem(CrusherBlockEntity.OUTPUT).isEmpty() && Lying.of(helper, Items.GRAVEL).under() == MADE - 1,
                "the funnel gone, it falls: " + Lying.of(helper, Items.GRAVEL))).thenSucceed();
    }

    private static void containerBelow(GameTestHelper helper) {
        helper.setBlock(AT.below(), ModBlocks.CRATE.get());
        CreateLogisticsTests.funnel(helper, AT.east(), Direction.EAST, true, false);
        crusherWithGravel(helper);
        helper.succeedWhen(() -> {
            // the funnel may have its turn first, and take one
            int in = CreateLogisticsTests.held(helper, AT.below(), Items.GRAVEL);
            Lying lying = Lying.of(helper, Items.GRAVEL);
            check(helper, in >= MADE - 1 && lying.equals(new Lying(0, 0, MADE - in)), "into the crate under it: " + in + ", " + lying);
        });
    }

    /** A brass funnel that takes exactly four: the machine piles what it makes till there are four, and goes on working. */
    private static void fours(GameTestHelper helper, Container box, Item in, int each, Item out) {
        CreateLogisticsTests.funnel(helper, AT.east(), Direction.EAST, true, true);
        FilteringBehaviour filter = filter(helper, AT.east(), new ItemStack(out));
        filter.count = 4;
        filter.upTo = false;
        ((dev.nookworks.machine.MachineBlockEntity) box).energy().set((int) ((dev.nookworks.machine.MachineBlockEntity) box).energy().getCapacityAsLong());
        box.setItem(0, new ItemStack(in, each * 5));
        List<Integer> sizes = new ArrayList<>();
        helper.succeedWhen(() -> {
            sizes.clear();
            helper.getLevel().getEntities(EntityType.ITEM, new AABB(helper.absolutePos(AT)).inflate(4, 6, 4), e -> e.getItem().is(out))
                    .forEach(e -> sizes.add(e.getItem().getCount()));
            check(helper, sizes.equals(List.of(4)) && box.getItem(0).isEmpty() && box.getItem(1).getCount() == 1 && Lying.of(helper, out).east() == 4,
                    "four in one out by the funnel, the fifth kept: " + sizes + ", " + box.getItem(0) + " left, " + box.getItem(1) + " kept");
        });
    }

    private static void fourFromCrusher(GameTestHelper helper) {
        fours(helper, machine(helper, "crusher"), Items.COBBLESTONE, 1, Items.GRAVEL);
    }

    private static void fourFromCompressor(GameTestHelper helper) {
        fours(helper, machine(helper, "compressor"), Items.GOLD_NUGGET, dev.nookworks.recycling.Compressing.TAKES, Items.GOLD_INGOT);
    }

    private static BlockState beltFunnel(BeltFunnelBlock.Shape shape) {
        return createBlock("andesite_belt_funnel").defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST)
                .setValue(BeltFunnelBlock.SHAPE, shape);
    }

    private static void overDepot(GameTestHelper helper) {
        helper.setBlock(AT.east().below(), createBlock("depot"));
        helper.setBlock(AT.east(), beltFunnel(BeltFunnelBlock.Shape.PUSHING));
        Container crusher = crusherWithGravel(helper);
        DepotBlockEntity depot = helper.getBlockEntity(AT.east().below(), DepotBlockEntity.class);
        helper.succeedWhen(() -> check(helper, depot.getHeldItem().is(Items.GRAVEL) && Lying.of(helper, Items.GRAVEL).equals(new Lying(0, 0, 0))
                && depot.getHeldItem().getCount() + crusher.getItem(CrusherBlockEntity.OUTPUT).getCount() == MADE,
                "onto the depot, the rest waiting: " + depot.getHeldItem() + ", " + crusher.getItem(CrusherBlockEntity.OUTPUT) + ", " + Lying.of(helper, Items.GRAVEL)));
    }

    /** A belt from under the machine's east side on eastward, turned {@code rpm}; the funnel over its first block. */
    private static CreativeMotorBlockEntity belt(GameTestHelper helper, int rpm) {
        BlockPos from = AT.east().below();
        BlockPos to = from.east(); // short: what it lets off its end lies within Lying's reach
        CreateTests.shaft(helper, from, Direction.Axis.Z);
        CreateTests.shaft(helper, to, Direction.Axis.Z);
        BeltConnectorItem.createBelts(helper.getLevel(), helper.absolutePos(from), helper.absolutePos(to));
        helper.setBlock(AT.east(), beltFunnel(BeltFunnelBlock.Shape.RETRACTED));
        return CreateTests.creativeMotor(helper, from.north(), Direction.SOUTH, rpm);
    }

    private static com.simibubi.create.content.kinetics.belt.BeltBlockEntity segment(GameTestHelper helper) {
        return helper.getBlockEntity(AT.east().below(), com.simibubi.create.content.kinetics.belt.BeltBlockEntity.class);
    }

    /** The speed that carries the belt eastward: one way or the other, by Create's own reckoning. */
    private static void turn(GameTestHelper helper, CreativeMotorBlockEntity motor, Direction way) {
        if (segment(helper).getMovementFacing() != way) {
            motor.generatedSpeed.setValue(-motor.generatedSpeed.getValue());
        }
    }

    private static void overBelt(GameTestHelper helper) {
        CreativeMotorBlockEntity motor = belt(helper, 32);
        Container crusher = machine(helper, "crusher");
        BlockPos power = AT.east().below().north();
        helper.startSequence().thenExecuteAfter(20, () -> turn(helper, motor, Direction.EAST)).thenExecuteAfter(20, () -> {
            check(helper, segment(helper).getSpeed() != 0.0F && segment(helper).getMovementFacing() == Direction.EAST, "the belt goes away from the machine");
            crusher.setItem(CrusherBlockEntity.OUTPUT, new ItemStack(Items.GRAVEL, MADE));
        }).thenWaitUntil(() -> {
            Lying lying = Lying.of(helper, Items.GRAVEL);
            check(helper, lying.equals(new Lying(0, 0, MADE)), "all carried off its far end: " + lying + ", " + crusher.getItem(CrusherBlockEntity.OUTPUT) + " kept");
        }).thenExecute(() -> helper.setBlock(power, Blocks.AIR)).thenExecuteAfter(10, () -> {
            check(helper, segment(helper).getSpeed() == 0.0F, "the belt stands");
            crusher.setItem(CrusherBlockEntity.OUTPUT, new ItemStack(Items.GRAVEL, MADE));
        }).thenExecuteAfter(40, () -> check(helper, Lying.of(helper, Items.GRAVEL).equals(new Lying(0, 0, MADE)) && !crusher.getItem(CrusherBlockEntity.OUTPUT).isEmpty(),
                "the next waits for it: " + Lying.of(helper, Items.GRAVEL) + ", " + crusher.getItem(CrusherBlockEntity.OUTPUT) + " kept")).thenSucceed();
    }

    private static void overBeltComingIn(GameTestHelper helper) {
        CreativeMotorBlockEntity motor = belt(helper, 32);
        Container crusher = machine(helper, "crusher");
        helper.startSequence().thenExecuteAfter(20, () -> turn(helper, motor, Direction.WEST)).thenExecuteAfter(20, () -> {
            check(helper, segment(helper).getSpeed() != 0.0F && segment(helper).getMovementFacing() == Direction.WEST, "the belt comes to the machine");
            crusher.setItem(CrusherBlockEntity.OUTPUT, new ItemStack(Items.GRAVEL, MADE));
        }).thenWaitUntil(() -> check(helper, Lying.of(helper, Items.GRAVEL).equals(new Lying(MADE, 0, 0)),
                "a funnel that feeds it: the gravel falls as it did: " + Lying.of(helper, Items.GRAVEL))).thenSucceed();
    }

    /** A chute over a machine and a fan over it drawing up: what was made goes up, none falls. */
    private static void chuteAbove(GameTestHelper helper) {
        BlockPos chute = AT.above();
        helper.setBlock(chute, createBlock("chute"));
        helper.setBlock(chute.above(), createBlock("encased_fan").defaultBlockState().setValue(BlockStateProperties.FACING, Direction.DOWN));
        CreativeMotorBlockEntity motor = CreateTests.creativeMotor(helper, chute.above(2), Direction.DOWN, 64);
        Container crusher = machine(helper, "crusher");
        var chuteEntity = helper.getBlockEntity(chute, com.simibubi.create.content.logistics.chute.ChuteBlockEntity.class);
        helper.startSequence().thenExecuteAfter(20, () -> {
            if (chuteEntity.getItemMotion() < 0) {
                motor.generatedSpeed.setValue(-64);
            }
        }).thenExecuteAfter(30, () -> {
            check(helper, chuteEntity.getItemMotion() > 0, "the chute draws up: " + chuteEntity.getItemMotion());
            crusher.setItem(CrusherBlockEntity.OUTPUT, new ItemStack(Items.GRAVEL, MADE));
        }).thenExecuteAfter(40, () -> {
            Lying lying = Lying.of(helper, Items.GRAVEL);
            check(helper, lying.under() == 0 && crusher.getItem(CrusherBlockEntity.OUTPUT).getCount() < MADE,
                    "up the chute, none under the machine: " + lying + ", " + chuteEntity.getItem() + " in the chute, " + crusher.getItem(CrusherBlockEntity.OUTPUT) + " kept");
        }).thenSucceed();
    }
}

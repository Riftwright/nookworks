package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.List;
import java.util.function.BooleanSupplier;

import dev.nookworks.cooking.ElectricStoveBlock;
import dev.nookworks.cooking.ElectricStoveBlockEntity;
import dev.nookworks.machine.MachineStatus;
import dev.nookworks.machine.MachineTuning;
import dev.nookworks.registry.ModCooking;
import dev.nookworks.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The Wrench on another mod's block (the user, 2026-10-23: レンチはあなたの案で実装していいです): sneak-used, the block's
 * own use with a wrench comes first, as with that mod's own wrench - a machine that picks itself up does - and one that
 * takes none is turned back a step, its screen not opened. Two stand-in blocks of a namespace of no mod (registered only
 * in GameTest runs) play the other mod's. And another mod's machine on the Electric Stove, a third.
 */
final class ForeignBlockTests {
    private ForeignBlockTests() {}

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("nookworks_test");
    static final DeferredBlock<Machine> PICKED_UP = BLOCKS.registerBlock("picked_up_by_a_wrench", p -> new Machine(p, true),
            p -> p);
    static final DeferredBlock<Machine> SCREEN = BLOCKS.registerBlock("opens_a_screen", p -> new Machine(p, false),
            p -> p);
    /** Times a stand-in's screen was opened. */
    static int screens;
    static final DeferredBlock<Block> OVER_HEAT = BLOCKS.registerBlock("works_over_heat", Block::new, p -> p);
    /** Whether that one has something to heat now. */
    static boolean work;

    static void listen(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        // as an add-on answers the stove's question: by its name, with nothing of ours
        modEventBus.addListener(RegisterCapabilitiesEvent.class, event -> event.registerBlock(
                BlockCapability.createVoid(Identifier.fromNamespaceAndPath("nookworks", "wants_heat"), BooleanSupplier.class),
                (level, pos, state, entity, none) -> () -> work, OVER_HEAT.get()));
    }

    static void register() {
        test("wrench_sneaking_lets_another_mods_block_go_first", ForeignBlockTests::sneaking);
        test("stove_heats_another_mods_machine_while_it_wants_heat", ForeignBlockTests::stove);
    }

    /** Another mod's machine, facing some way: one takes a sneak-used wrench to pick itself up; both have a screen. */
    static final class Machine extends HorizontalDirectionalBlock {
        private final boolean pickedUp;

        Machine(BlockBehaviour.Properties properties, boolean pickedUp) {
            super(properties);
            this.pickedUp = pickedUp;
            this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING);
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                InteractionHand hand, BlockHitResult hit) {
            if (this.pickedUp && stack.is(Tags.Items.TOOLS_WRENCH) && player.isSecondaryUseActive()) {
                level.removeBlock(pos, false);
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            screens++;
            return InteractionResult.SUCCESS;
        }
    }

    private static void sneaking(GameTestHelper helper) {
        BlockPos machine = new BlockPos(1, 1, 1);
        BlockPos other = new BlockPos(3, 1, 1);
        helper.setBlock(machine, PICKED_UP.get().defaultBlockState());
        helper.setBlock(other, SCREEN.get().defaultBlockState());
        ServerPlayer player = MockPlayers.inLevel(helper);
        Vec3 aside = helper.absoluteVec(new Vec3(0.5, 8, 0.5));
        player.snapTo(aside.x, aside.y, aside.z);
        player.getAbilities().flying = true; // as FurnitureApartTests' wrencher: one falling to the void hangs the batch
        player.onUpdateAbilities();
        player.setShiftKeyDown(true);
        ItemStack wrench = new ItemStack(ModItems.WRENCH.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, wrench);
        int before = screens;
        use(helper, player, wrench, machine);
        check(helper, helper.getBlockState(machine).isAir(), "the machine that takes a wrench picked itself up: " + helper.getBlockState(machine));
        use(helper, player, wrench, other);
        check(helper, helper.getBlockState(other).getValue(HorizontalDirectionalBlock.FACING) != Direction.NORTH,
                "the one that takes none is turned: " + helper.getBlockState(other));
        check(helper, screens == before, "and no screen was opened");
        player.setShiftKeyDown(false);
        BlockState turned = helper.getBlockState(other);
        use(helper, player, wrench, other);
        check(helper, screens == before + 1 && helper.getBlockState(other) == turned, "not sneaking, its own use (its screen) still comes first");
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    /**
     * Another mod's machine on an Electric Stove, or on a hopper on it (the user, 2026-12-29, of Nook Cask & Cup's): dark and
     * free while it has nothing to heat, hot and paid for by the tick while it has; out of power under one that wants heat, a
     * stop to see to. What does not answer the question is not heated, nor paid for, as ever.
     */
    private static void stove(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = new BlockPos(1, 1, 1);
        int cost = MachineTuning.energy(ElectricStoveBlockEntity.FE_PER_TICK);
        for (Block on : List.of(OVER_HEAT.get(), Blocks.HOPPER, Blocks.BARREL, Blocks.AIR)) {
            boolean asked = on == OVER_HEAT.get() || on == Blocks.HOPPER;
            work = false;
            helper.setBlock(at.above(2), Blocks.AIR);
            helper.setBlock(at.above(), Blocks.AIR);
            helper.setBlock(at, Blocks.AIR);
            helper.setBlock(at, ModCooking.ELECTRIC_STOVE.get());
            helper.setBlock(at.above(), on);
            if (on == Blocks.HOPPER) {
                helper.setBlock(at.above(2), OVER_HEAT.get());
            }
            ElectricStoveBlockEntity stove = helper.getBlockEntity(at, ElectricStoveBlockEntity.class);
            stove.energy().set(ElectricStoveBlockEntity.CAPACITY);
            tick(level, stove, 10);
            check(helper, !stove.getBlockState().getValue(ElectricStoveBlock.LIT) && stove.energy().getAmountAsLong() == ElectricStoveBlockEntity.CAPACITY,
                    on + ": hot, or paid for, with nothing to heat");
            work = true;
            tick(level, stove, 10);
            check(helper, stove.getBlockState().getValue(ElectricStoveBlock.LIT) == asked
                    && stove.energy().getAmountAsLong() == ElectricStoveBlockEntity.CAPACITY - (asked ? 10L * cost : 0),
                    on + ": with something to heat: " + stove.getBlockState() + ", " + stove.energy().getAmountAsLong() + " FE");
            check(helper, stove.alertStatus() == (asked ? MachineStatus.RUNNING : MachineStatus.IDLE), on + ": " + stove.alertStatus());
            stove.energy().set(0);
            tick(level, stove, 1);
            check(helper, !stove.getBlockState().getValue(ElectricStoveBlock.LIT) && stove.alertStatus() == (asked ? MachineStatus.NO_POWER : MachineStatus.IDLE),
                    on + ": out of power: " + stove.alertStatus());
            stove.energy().set(ElectricStoveBlockEntity.CAPACITY);
            work = false;
            tick(level, stove, 1);
            check(helper, !stove.getBlockState().getValue(ElectricStoveBlock.LIT) && stove.alertStatus() == MachineStatus.IDLE, on + ": done, " + stove.alertStatus());
        }
        check(helper, ElectricStoveBlockEntity.WANTS_HEAT.name().toString().equals("nookworks:wants_heat")
                && ElectricStoveBlockEntity.WANTS_HEAT.typeClass() == BooleanSupplier.class, "add-ons know it by this name and type");
        helper.succeed();
    }

    private static void tick(ServerLevel level, ElectricStoveBlockEntity stove, int ticks) {
        for (int i = 0; i < ticks; i++) {
            ElectricStoveBlockEntity.serverTick(level, stove.getBlockPos(), stove.getBlockState(), stove);
        }
    }

    private static void use(GameTestHelper helper, ServerPlayer player, ItemStack stack, BlockPos block) {
        BlockPos at = helper.absolutePos(block);
        player.gameMode.useItemOn(player, helper.getLevel(), stack, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at).add(0, 0.5, 0), Direction.UP, at, false));
    }
}

package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import dev.nookworks.experience.Move;
import dev.nookworks.machine.MachineIO;
import dev.nookworks.port.test.GameTestHelper;
import dev.nookworks.port.transfer.Capabilities;
import dev.nookworks.port.transfer.EnergyHandler;
import dev.nookworks.port.transfer.FluidResource;
import dev.nookworks.port.transfer.FluidStacksResourceHandler;
import dev.nookworks.port.transfer.ResourceHandler;
import dev.nookworks.port.transfer.SimpleEnergyHandler;
import dev.nookworks.port.transfer.Transaction;
import dev.nookworks.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

/**
 * PORT (not in 26.3, whose handlers have transactions): power and liquid between ours and another mod's handlers, when
 * the other mod's take or give less for real than they had said ({@code port.transfer.LegacyIn}). One store seen through
 * two handler objects - a machine cabled at two of its faces, a large battery's two ports on one network, two of another
 * mod's cables - promises its one room twice in a transaction: what it does not take stays with who gave it, and what
 * it does not give is not made up (found by a review of the ports, 2026-12-26: NW-05).
 *
 * <p>The other mod's block is stood in by a lectern, given an energy handler of its own for each face.
 */
final class BridgeSettleTests {
    private BridgeSettleTests() {}

    /** Where a lectern has power handlers: one for each face named, as the bridge gives them for another mod's. */
    private static final Map<BlockPos, Map<Direction, EnergyHandler>> FACES = new ConcurrentHashMap<>();

    static void register() {
        test("bridge_a_machine_cabled_at_two_faces_is_paid_for_once", BridgeSettleTests::twoFaces);
        test("bridge_a_store_with_two_ports_on_one_network_takes_its_room_once", BridgeSettleTests::twoPorts);
        test("bridge_what_two_ports_do_not_take_comes_back_through_another_mods_cable", BridgeSettleTests::throughRelay);
        test("bridge_a_store_drawn_at_two_faces_gives_what_it_holds", BridgeSettleTests::drawnTwice);
        test("bridge_a_tank_that_takes_less_than_it_said_leaves_the_rest", BridgeSettleTests::tankTakesLess);
        test("bridge_a_tank_that_gives_less_than_it_said_is_not_made_up", BridgeSettleTests::tankGivesLess);
        test("bridge_between_two_other_mods_tanks_nothing_is_lost_or_made", BridgeSettleTests::betweenTheirs);
        for (String block : REAL) {
            if (Foreign.loaded(block.substring(0, block.indexOf(':')))) {
                test("xmod_" + block.replace(':', '_') + "_cabled_at_two_faces_is_paid_for_once", 40, h -> realTwoFaces(h, block));
            }
        }
    }

    /** Other mods' blocks that take power at more than one face, tried with the real mods. */
    private static final java.util.List<String> REAL = java.util.List.of("mekanism:crusher", "mekanism:energized_smelter",
            "industrialforegoing:plant_gatherer", "enderio:basic_capacitor_bank", "refinedstorage:controller");

    /** The stand-in's handlers, on the mod bus (called from NookworksGameTests while game tests are on). */
    static void listen(IEventBus modEventBus) {
        modEventBus.addListener(RegisterCapabilitiesEvent.class, event -> event.registerBlock(Capabilities.Energy.BLOCK,
                (level, pos, state, be, side) -> {
                    Map<Direction, EnergyHandler> faces = FACES.get(pos);
                    return faces == null || side == null ? null : faces.get(side);
                }, Blocks.LECTERN));
    }

    // ---- another mod's handlers, as 1.21.1 has them: a call is a question or it is final

    /** Another mod's store of power. */
    private static final class Store {
        final int capacity;
        int held;

        Store(int capacity, int held) {
            this.capacity = capacity;
            this.held = held;
        }
    }

    /** One face of it: a handler object of its own over the one store. */
    private static final class Face implements IEnergyStorage {
        private final Store store;

        Face(Store store) {
            this.store = store;
        }

        @Override
        public int receiveEnergy(int toReceive, boolean simulate) {
            int moved = Math.max(0, Math.min(toReceive, this.store.capacity - this.store.held));
            if (!simulate) {
                this.store.held += moved;
            }
            return moved;
        }

        @Override
        public int extractEnergy(int toExtract, boolean simulate) {
            int moved = Math.max(0, Math.min(toExtract, this.store.held));
            if (!simulate) {
                this.store.held -= moved;
            }
            return moved;
        }

        @Override
        public int getEnergyStored() {
            return this.store.held;
        }

        @Override
        public int getMaxEnergyStored() {
            return this.store.capacity;
        }

        @Override
        public boolean canExtract() {
            return true;
        }

        @Override
        public boolean canReceive() {
            return true;
        }
    }

    /** Another mod's cable that keeps nothing: what it is given goes on into {@code beyond} at once. */
    private static final class Wire implements IEnergyStorage {
        private final java.util.function.Supplier<IEnergyStorage> beyond;

        Wire(java.util.function.Supplier<IEnergyStorage> beyond) {
            this.beyond = beyond;
        }

        @Override
        public int receiveEnergy(int toReceive, boolean simulate) {
            return this.beyond.get().receiveEnergy(toReceive, simulate);
        }

        @Override
        public int extractEnergy(int toExtract, boolean simulate) {
            return 0;
        }

        @Override
        public int getEnergyStored() {
            return 0;
        }

        @Override
        public int getMaxEnergyStored() {
            return 1000;
        }

        @Override
        public boolean canExtract() {
            return false;
        }

        @Override
        public boolean canReceive() {
            return true;
        }
    }

    /** A tank that says it takes and gives as it has room and holds, and moves no more than {@code most} for real. */
    private static final class Grudging extends FluidTank {
        private final int most;

        Grudging(int capacity, int water, int most) {
            super(capacity);
            this.most = most;
            if (water > 0) {
                this.setFluid(new FluidStack(Fluids.WATER, water));
            }
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            return super.fill(action.execute() ? resource.copyWithAmount(Math.min(this.most, resource.getAmount())) : resource, action);
        }

        @Override
        public FluidStack drain(FluidStack resource, FluidAction action) {
            return super.drain(action.execute() ? resource.copyWithAmount(Math.min(this.most, resource.getAmount())) : resource, action);
        }
    }

    /** {@code real} as ours, as the bridge gives it (the bridge's own class is not open to the tests). */
    private static EnergyHandler energy(IEnergyStorage real) {
        return (EnergyHandler) bridge("energy", IEnergyStorage.class, real);
    }

    @SuppressWarnings("unchecked")
    private static ResourceHandler<FluidResource> fluids(IFluidHandler real) {
        return (ResourceHandler<FluidResource>) bridge("fluids", IFluidHandler.class, real);
    }

    private static Object bridge(String name, Class<?> type, Object real) {
        try {
            var method = Class.forName("dev.nookworks.port.transfer.LegacyIn").getDeclaredMethod(name, type);
            method.setAccessible(true);
            return method.invoke(null, real);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- power

    /**
     * A cable that runs along two faces of another mod's machine: the machine has room for 100, and each face says it takes
     * them. The generator's store pays 100, not 200.
     */
    private static void twoFaces(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos machine = new BlockPos(2, 2, 2);
        BlockPos generator = new BlockPos(1, 2, 4);
        Store store = new Store(1000, 900);
        FACES.put(helper.absolutePos(machine), Map.of(Direction.WEST, energy(new Face(store)), Direction.SOUTH, energy(new Face(store))));
        cabled(helper);
        helper.setBlock(machine, Blocks.LECTERN);
        SimpleEnergyHandler source = new SimpleEnergyHandler(1000, 1000, 1000, 1000);
        int sent = MachineIO.pushEnergy(level, helper.absolutePos(generator), source, 1000);
        FACES.remove(helper.absolutePos(machine));
        check(helper, store.held == 1000 && source.getAmountAsInt() == 900 && sent == 100, "a machine with room for 100, cabled at two faces: it holds "
                + store.held + " of 1000, the generator has " + source.getAmountAsInt() + " of its 1000 left, sent " + sent);
        helper.succeed();
    }

    /**
     * A cable at (1, 2, 3), beside the generator, and one from it to each of two faces, west and south, of a machine at (2, 2, 2) - to be
     * set down after them: a side is joined as what it faces is set down.
     */
    private static void cabled(GameTestHelper helper) {
        for (BlockPos cable : new BlockPos[] {new BlockPos(1, 2, 3), new BlockPos(1, 2, 2), new BlockPos(2, 2, 3)}) {
            helper.setBlock(cable, ModBlocks.ENERGY_CABLE.get());
        }
    }

    /**
     * Another mod's battery with two ports on one network of ours, and another mod's generator that puts 1000 into the cable:
     * the battery has room for 100, and the cable says it took 100.
     */
    private static void twoPorts(GameTestHelper helper) {
        BlockPos cable = new BlockPos(2, 2, 2);
        Store store = new Store(1000, 900);
        ports(helper, cable, store);
        IEnergyStorage ours = Foreign.energy(helper, cable, Direction.UP);
        check(helper, ours != null, "another mod sees the cable");
        int taken = ours.receiveEnergy(1000, false);
        clear(helper, cable);
        check(helper, store.held == 1000 && taken == 100, "a battery with room for 100 behind two ports: it holds " + store.held
                + " of 1000, the cable said it took " + taken);
        helper.succeed();
    }

    /**
     * The real mods' machines, all but full, with a cable of ours along two faces: what leaves our store is what theirs
     * takes in (asked of it itself), whichever face it takes power at.
     */
    private static void realTwoFaces(GameTestHelper helper, String block) {
        ServerLevel level = helper.getLevel();
        BlockPos machine = new BlockPos(2, 2, 2);
        cabled(helper);
        helper.setBlock(machine, Foreign.block(block));
        BlockEntity set = level.getBlockEntity(helper.absolutePos(machine));
        if (set != null) {
            // as a player sets it down: Mekanism's machines have which side does what from their item
            set.applyComponentsFromItemStack(new ItemStack(Foreign.block(block)));
        }
        MachineIO.receivers(level, helper.absolutePos(new BlockPos(1, 2, 4))); // the network walked: a side that came to take power since is joined a tick later
        helper.runAfterDelay(5, () -> {
            IEnergyStorage west = Foreign.energy(helper, machine, Direction.WEST);
            IEnergyStorage south = Foreign.energy(helper, machine, Direction.SOUTH);
            check(helper, west != null && south != null, block + " takes power from the west and the south: " + west + ", " + south);
            int room = west.getMaxEnergyStored() - west.getEnergyStored();
            for (int i = 0; i < 10_000 && room > 100; i++) {
                if (west.receiveEnergy(room - 100, false) <= 0) {
                    break;
                }
                room = west.getMaxEnergyStored() - west.getEnergyStored();
            }
            int before = west.getEnergyStored();
            SimpleEnergyHandler source = new SimpleEnergyHandler(100_000, 100_000, 100_000, 100_000);
            int sent = MachineIO.pushEnergy(level, helper.absolutePos(new BlockPos(1, 2, 4)), source, 100_000);
            int took = west.getEnergyStored() - before;
            int paid = 100_000 - source.getAmountAsInt();
            com.mojang.logging.LogUtils.getLogger().info("two faces of {}: one handler {}, held {} of {}, took {}, paid {}, sent {}", block, west == south, before,
                    west.getMaxEnergyStored(), took, paid, sent);
            // (Mekanism counts in Joules: an FE of rounding)
            check(helper, took > 0 && Math.abs(took - paid) <= 1 && sent == paid, block + ", held " + before + " of " + west.getMaxEnergyStored() + ": it took " + took + ", our store paid "
                    + paid + ", sent " + sent);
            helper.succeed();
        });
    }

    /** A cable with a port of {@code store} at its west and at its east end. */
    private static void ports(GameTestHelper helper, BlockPos cable, Store store) {
        helper.setBlock(cable, ModBlocks.ENERGY_CABLE.get());
        for (Direction side : new Direction[] {Direction.WEST, Direction.EAST}) {
            FACES.put(helper.absolutePos(cable.relative(side)), Map.of(side.getOpposite(), energy(new Face(store))));
            helper.setBlock(cable.relative(side), Blocks.LECTERN);
        }
    }

    private static void clear(GameTestHelper helper, BlockPos cable) {
        FACES.remove(helper.absolutePos(cable.west()));
        FACES.remove(helper.absolutePos(cable.east()));
    }

    /** The same network fed by a store of ours through another mod's cable that keeps nothing: the store pays 100. */
    private static void throughRelay(GameTestHelper helper) {
        BlockPos cable = new BlockPos(2, 2, 2);
        Store store = new Store(1000, 900);
        ports(helper, cable, store);
        EnergyHandler wire = energy(new Wire(() -> Foreign.energy(helper, cable, Direction.UP)));
        SimpleEnergyHandler source = new SimpleEnergyHandler(1000, 1000, 1000, 1000);
        int sent = MachineIO.transfer(source, wire, 1000);
        clear(helper, cable);
        check(helper, store.held == 1000 && source.getAmountAsInt() == 900 && sent == 100, "room for 100 behind two ports, past another mod's cable: held "
                + store.held + " of 1000, " + source.getAmountAsInt() + " of our 1000 left, sent " + sent);
        helper.succeed();
    }

    /** A store of 100 drawn from at two faces in one transaction gives 100, not 200. */
    private static void drawnTwice(GameTestHelper helper) {
        Store store = new Store(1000, 100);
        SimpleEnergyHandler into = new SimpleEnergyHandler(1000);
        EnergyHandler one = energy(new Face(store));
        EnergyHandler two = energy(new Face(store));
        try (Transaction tx = Transaction.openRoot()) {
            into.insert(one.extract(500, tx) + two.extract(500, tx), tx);
            tx.commit();
        }
        check(helper, store.held == 0 && into.getAmountAsInt() == 100, "100 drawn at two faces: " + store.held + " left, " + into.getAmountAsInt() + " came");
        helper.succeed();
    }

    // ---- liquid

    private static FluidStacksResourceHandler ours(int water) {
        FluidStacksResourceHandler tank = new FluidStacksResourceHandler(1, 4000);
        if (water > 0) {
            tank.set(0, WATER, water);
        }
        return tank;
    }

    private static final FluidResource WATER = FluidResource.of(Fluids.WATER);

    /** A tank that says it takes 1000 and takes 600: the other 400 stay in ours, and the move says 600. */
    private static void tankTakesLess(GameTestHelper helper) {
        Grudging theirs = new Grudging(4000, 0, 600);
        FluidStacksResourceHandler ours = ours(1000);
        int moved = Move.transfer(ours, fluids(theirs), WATER, 1000);
        check(helper, theirs.getFluidAmount() == 600 && ours.getAmountAsInt(0) == 400 && moved == 600, "1000 poured into a tank that takes 600: it holds "
                + theirs.getFluidAmount() + ", ours " + ours.getAmountAsInt(0) + ", moved " + moved);
        int put = Move.insert(fluids(theirs), WATER, 1000); // a machine that takes off what it is told went
        check(helper, theirs.getFluidAmount() == 1200 && put == 600, "and once more, from a machine's own count: it holds " + theirs.getFluidAmount()
                + ", said " + put);
        helper.succeed();
    }

    /** A tank that says it gives 1000 and gives 600: 600 in ours. */
    private static void tankGivesLess(GameTestHelper helper) {
        Grudging theirs = new Grudging(4000, 1000, 600);
        FluidStacksResourceHandler ours = ours(500);
        int moved = Move.transfer(fluids(theirs), ours, WATER, 1000);
        check(helper, theirs.getFluidAmount() == 400 && ours.getAmountAsInt(0) == 1100 && moved == 600, "1000 drawn from a tank that gives 600: it holds "
                + theirs.getFluidAmount() + ", ours " + ours.getAmountAsInt(0) + " (500 before), moved " + moved);
        helper.succeed();
    }

    /** From a tank that gives 600 of 1000 into one that takes 500 of them (a tap between two of theirs): 1000 all told, as before. */
    private static void betweenTheirs(GameTestHelper helper) {
        Grudging from = new Grudging(4000, 1000, 600);
        Grudging to = new Grudging(4000, 0, 500);
        int moved = Move.transfer(fluids(from), fluids(to), WATER, 1000);
        check(helper, from.getFluidAmount() == 500 && to.getFluidAmount() == 500 && moved == 500, "from " + from.getFluidAmount() + ", to "
                + to.getFluidAmount() + ", moved " + moved);
        helper.succeed();
    }
}

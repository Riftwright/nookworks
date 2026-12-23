package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.machine.CrusherBlockEntity;
import dev.nookworks.machine.MachineBlockEntity;
import dev.nookworks.mercury.DistillerBlockEntity;
import dev.nookworks.mercury.MercuryMachineBlockEntity;
import dev.nookworks.mercury.RetortBlockEntity;
import dev.nookworks.mercury.StirringTankBlockEntity;
import dev.nookworks.recycling.CompressorBlockEntity;
import dev.nookworks.recycling.RecyclerBlock;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModRecycling;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.ResourceHandlerUtil;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler;

/**
 * What our machines make waits for another mod's pipe that draws from them (machine.ForeignOutlets), and falls under them
 * with none. The pipes here are played by the test, through the handler every other mod is given and with NeoForge's own
 * way of moving a thing ({@link ResourceHandlerUtil#move}), which looks first and asks only for what it sees. What waits, what a jammed
 * pipe does, and that with no outlet all is as before: the user's word (2026-12-20, docs/decisions/machines.md).
 */
final class ForeignOutletTests {
    private ForeignOutletTests() {}

    private static final BlockPos AT = new BlockPos(3, 4, 3);
    private static final int MADE = 7;
    /** Every machine that lets what it makes fall, and a slot it keeps it in; those worked by hand, out of their front. */
    private static final Map<String, Integer> MACHINES = new TreeMap<>(Map.ofEntries(Map.entry("crusher", 1), Map.entry("electric_furnace", 1),
            Map.entry("compressor", 1), Map.entry("sifter", 1), Map.entry("recycler", 1), Map.entry("barter_terminal", 2), Map.entry("retort", 3),
            Map.entry("distiller", 1), Map.entry("stirring_tank", 2), Map.entry("hand_quern", 1), Map.entry("noodle_maker", 1),
            Map.entry("oil_press", 1), Map.entry("rice_polisher", 1)));

    static void register() {
        MACHINES.forEach((machine, slot) -> {
            test("draws_what_a_" + machine + "_made", 300, h -> draws(h, machine, slot, AT, Direction.EAST, 10));
            test("is_not_there_and_what_a_" + machine + "_made_falls", 60, h -> falls(h, machine, slot));
        });
        test("that_comes_by_every_two_seconds_gets_what_a_crusher_made", 600, h -> draws(h, "crusher", 1, AT, Direction.EAST, 40));
        test("that_comes_by_every_two_seconds_gets_what_a_sifter_made", 600, h -> draws(h, "sifter", 1, AT, Direction.EAST, 40));
        test("asking_from_no_side_gets_what_a_crusher_made", 300, h -> draws(h, "crusher", 1, AT, null, 10));
        test("on_the_recyclers_intake_gets_what_it_made", 300, h -> draws(h, "recycler", 1, AT.above(), Direction.EAST, 10));
        test("with_no_room_has_it_wait_and_gone_lets_it_fall", 900, ForeignOutletTests::noRoom);
        test("that_looks_for_room_first_and_has_none_has_it_wait", 900, ForeignOutletTests::noRoomLookedForFirst);
        test("with_no_room_has_the_machines_work_on", 900, ForeignOutletTests::workOn);
        test("that_passes_a_thing_over_lets_it_fall", 600, ForeignOutletTests::filtered);
        test("whose_filter_is_set_once_it_has_drawn_lets_the_rest_fall", 700, ForeignOutletTests::filteredLater);
        test("that_passes_a_thing_over_does_so_after_loading", 400, ForeignOutletTests::filteredAndLoaded);
        test("that_is_turned_about_and_looks_in_as_it_fills_lets_it_fall", 400, ForeignOutletTests::turnedAbout);
        for (String machine : new String[] {"crusher", "sifter"}) {
            test("that_comes_late_after_loading_gets_what_waited_in_a_" + machine, 400, h -> loaded(h, machine));
            test("with_no_room_as_it_loads_has_what_waited_in_a_" + machine + "_wait_on", 500, h -> loadedJammed(h, machine));
            test("is_not_there_at_loading_and_what_waited_in_a_" + machine + "_falls", 200, h -> loadedAlone(h, machine));
            test("that_stood_silent_on_a_" + machine + "_does_so_after_loading", 900, h -> loadedSilent(h, machine, true));
            test("that_stood_silent_on_a_" + machine + "_and_is_gone_after_loading_lets_it_fall", 900, h -> loadedSilent(h, machine, false));
            test("that_comes_once_a_" + machine + "_loaded_far_off_runs_gets_what_waited", 900, h -> loadedFarOff(h, machine));
        }
        test("that_fills_a_machine_just_loaded_lets_what_waited_fall", 200, ForeignOutletTests::loadedAndFilled);
        test("with_a_thing_yet_to_take_gets_it_though_the_machine_stood_still", 1200, ForeignOutletTests::stoodStill);
        test("that_only_looks_holds_it_up_now_and_then", 500, h -> onlyLooks(h, Direction.EAST));
        test("that_only_looks_from_no_side_holds_it_up_once", 500, h -> onlyLooks(h, null));
        test("that_only_looks_from_no_side_holds_each_of_many_kinds_up_no_more", 300, ForeignOutletTests::onlyLooksAtEachItsOwn);
        test("from_no_side_gets_the_one_kind_it_wants_of_many", 400, ForeignOutletTests::wantsOneOfMany);
        test("that_puts_in_has_nothing_wait", 100, ForeignOutletTests::putsIn);
        test("that_stands_there_and_no_longer_looks_has_it_wait", 900, h -> standsSilent(h, "crusher", 1, AT, (pipe, box) -> h.setBlock(AT.east(), Blocks.AIR)));
        test("that_no_longer_looks_and_gives_way_to_another_block_lets_it_fall", 900,
                h -> standsSilent(h, "crusher", 1, AT, (pipe, box) -> h.setBlock(AT.east(), Blocks.BARREL)));
        test("that_no_longer_looks_at_the_recyclers_intake_has_it_wait", 900,
                h -> standsSilent(h, "recycler", 1, AT.above(), (pipe, box) -> h.setBlock(AT.above().east(), Blocks.AIR)));
        test("that_looks_again_and_passes_it_over_lets_it_fall", 900,
                h -> standsSilent(h, "crusher", 1, AT, (pipe, box) -> pipe.draw(Items.DIAMOND)));
        test("that_is_turned_about_and_fills_lets_it_fall", 900, h -> standsSilent(h, "crusher", 1, AT, (pipe, box) -> pipe.fill(Items.COBBLESTONE)));
        test("comes_after_a_container_below", 100, ForeignOutletTests::containerBelow);
    }

    private static void test(String name, int ticks, Consumer<GameTestHelper> body) {
        NookworksGameTests.test("machine_outlet_pipe_" + name, ticks, body);
    }

    private static Container machine(GameTestHelper helper, String id) {
        Block block = BuiltInRegistries.BLOCK.getValue(Nookworks.id(id));
        helper.setBlock(AT, block);
        if (block == ModRecycling.RECYCLER.get()) {
            helper.setBlock(AT.above(), block.defaultBlockState().setValue(RecyclerBlock.HALF, DoubleBlockHalf.UPPER));
        }
        return (Container) helper.getLevel().getBlockEntity(helper.absolutePos(AT));
    }

    private static int lying(GameTestHelper helper, Item item) {
        return lying(helper.getLevel(), helper.absolutePos(AT), item);
    }

    private static int lying(ServerLevel level, BlockPos at, Item item) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(3, 6, 3), e -> e.getItem().is(item)).stream()
                .mapToInt(e -> e.getItem().getCount()).sum();
    }

    /** Another mod's pipe: it keeps the handler the machine gave it, as NeoForge has it do. */
    private static final class Pipe {
        private final BlockCapabilityCache<ResourceHandler<ItemResource>, @Nullable Direction> from;
        private final ItemStacksResourceHandler into = new ItemStacksResourceHandler(9);

        Pipe(GameTestHelper helper, BlockPos at, @Nullable Direction side) {
            this(helper.getLevel(), helper.absolutePos(at), side);
        }

        Pipe(ServerLevel level, BlockPos at, @Nullable Direction side) {
            this.from = BlockCapabilityCache.create(Capabilities.Item.BLOCK, level, at, side);
        }

        /** Its other end is full. */
        Pipe jammed() {
            for (int slot = 0; slot < this.into.size(); slot++) {
                this.into.set(slot, ItemResource.of(Items.DIRT), 64);
            }
            return this;
        }

        void draw(int most) {
            ResourceHandlerUtil.move(this.from.getCapability(), this.into, thing -> true, most, null);
        }

        void draw(Item only) {
            this.draw(thing -> thing.is(only));
        }

        void draw(Predicate<ItemResource> only) {
            ResourceHandlerUtil.move(this.from.getCapability(), this.into, only, 1, null);
        }

        void fill(Item with) {
            try (var transaction = net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()) {
                this.from.getCapability().insert(ItemResource.of(with), 1, transaction);
                transaction.commit();
            }
        }

        void look() {
            ResourceHandler<ItemResource> items = this.from.getCapability();
            for (int slot = 0; slot < items.size(); slot++) {
                items.getResource(slot);
            }
        }

        int got(Item item) {
            int got = 0;
            for (int slot = 0; slot < this.into.size(); slot++) {
                got += this.into.getResource(slot).is(item) ? this.into.getAmountAsInt(slot) : 0;
            }
            return got;
        }
    }

    private static void every(GameTestHelper helper, int ticks, Runnable act) {
        int[] tick = {0};
        helper.onEachTick(() -> {
            if (++tick[0] % ticks == 0) {
                act.run();
            }
        });
    }

    private static void draws(GameTestHelper helper, String id, int slot, BlockPos at, @Nullable Direction side, int every) {
        Container box = machine(helper, id);
        Pipe pipe = new Pipe(helper, at, side);
        every(helper, every, () -> pipe.draw(1));
        helper.startSequence().thenExecuteAfter(every * 2 + 1, () -> box.setItem(slot, new ItemStack(Items.GRAVEL, MADE)))
                .thenWaitUntil(() -> {
                    check(helper, lying(helper, Items.GRAVEL) == 0, "none falls: " + lying(helper, Items.GRAVEL) + ", " + pipe.got(Items.GRAVEL) + " drawn");
                    check(helper, pipe.got(Items.GRAVEL) == MADE && box.getItem(slot).isEmpty(),
                            "all drawn: " + pipe.got(Items.GRAVEL) + ", " + box.getItem(slot) + " kept");
                }).thenSucceed();
    }

    /** With nothing set on it, a machine lets what it makes fall as it always has. */
    private static void falls(GameTestHelper helper, String id, int slot) {
        Container box = machine(helper, id);
        helper.startSequence().thenExecuteAfter(5, () -> box.setItem(slot, new ItemStack(Items.GRAVEL, MADE)))
                .thenExecuteAfter(12, () -> check(helper, lying(helper, Items.GRAVEL) == MADE && box.getItem(slot).isEmpty(),
                        "it falls: " + lying(helper, Items.GRAVEL) + ", " + box.getItem(slot) + " kept")).thenSucceed();
    }

    /** A pipe asking with nowhere to put a thing: it waits in the machine. The pipe gone, it falls. */
    private static void noRoom(GameTestHelper helper) {
        waits(helper, new Pipe(helper, AT, Direction.EAST).jammed(), (pipe, tick) -> {
            if (tick % 20 == 0) {
                pipe.draw(64);
            }
        }, MADE);
    }

    /** One that looks whether it has room before it asks: it takes two, has no room for more, and only looks from then on. */
    private static void noRoomLookedForFirst(GameTestHelper helper) {
        waits(helper, new Pipe(helper, AT, Direction.EAST), (pipe, tick) -> {
            if (tick % 20 == 0) {
                if (pipe.got(Items.GRAVEL) < 2) {
                    pipe.draw(1);
                } else {
                    pipe.look();
                }
            }
        }, MADE - 2);
    }

    /**
     * Create's funnel, what it put out last still lying before it: it stands there and does not look in at all. What is left
     * waits, however long, and so does what is made then; until {@code end}: it is taken away, or looks and leaves it.
     */
    private static void standsSilent(GameTestHelper helper, String id, int slot, BlockPos at, BiConsumer<Pipe, Container> end) {
        Container box = machine(helper, id);
        // the test plays the pipe: this only stands where it would, a block entity with no items and no signal
        helper.setBlock(at.east(), Blocks.ENCHANTING_TABLE);
        Pipe pipe = new Pipe(helper, at, Direction.EAST);
        helper.startSequence().thenExecuteAfter(5, () -> {
            box.setItem(slot, new ItemStack(Items.GRAVEL, MADE));
            pipe.draw(1);
        }).thenExecuteAfter(320, () -> {
            check(helper, box.getItem(slot).getCount() == MADE - 1 && lying(helper, Items.GRAVEL) == 0,
                    "it waits: " + box.getItem(slot) + ", " + lying(helper, Items.GRAVEL) + " lying");
            box.setItem(slot, new ItemStack(Items.FLINT, MADE));
        }).thenExecuteAfter(200, () -> {
            check(helper, box.getItem(slot).getCount() == MADE && lying(helper, Items.FLINT) == 0,
                    "and so does what it has yet to see: " + box.getItem(slot) + ", " + lying(helper, Items.FLINT) + " lying");
            end.accept(pipe, box);
        }).thenWaitUntil(() -> check(helper, lying(helper, Items.FLINT) == MADE && box.getItem(slot).isEmpty(),
                "then it falls: " + lying(helper, Items.FLINT) + ", " + box.getItem(slot) + " kept")).thenSucceed();
    }

    private static void waits(GameTestHelper helper, Pipe pipe, BiConsumer<Pipe, Integer> act, int left) {
        Container crusher = machine(helper, "crusher");
        int[] tick = {0};
        helper.onEachTick(() -> {
            if (++tick[0] < 550) {
                act.accept(pipe, tick[0]);
            }
        });
        helper.startSequence().thenExecuteAfter(50, () -> crusher.setItem(CrusherBlockEntity.OUTPUT, new ItemStack(Items.GRAVEL, MADE)))
                .thenExecuteAfter(490, () -> check(helper, crusher.getItem(CrusherBlockEntity.OUTPUT).getCount() == left && lying(helper, Items.GRAVEL) == 0,
                        "it waits for the pipe: " + crusher.getItem(CrusherBlockEntity.OUTPUT) + ", " + lying(helper, Items.GRAVEL) + " lying"))
                .thenWaitUntil(() -> check(helper, lying(helper, Items.GRAVEL) == left && crusher.getItem(CrusherBlockEntity.OUTPUT).isEmpty(),
                        "the pipe gone, it falls: " + lying(helper, Items.GRAVEL))).thenSucceed();
    }

    /**
     * The machines that made nothing more while anything waited in them pile what waits for a pipe, and work on: the Crusher
     * and the Compressor in their one slot, the Retort, the Stirring Tank and the Distiller in theirs.
     */
    private static void workOn(GameTestHelper helper) {
        var crusher = worked(helper, new BlockPos(1, 2, 1), ModBlocks.CRUSHER.get(), CrusherBlockEntity.class);
        crusher.setItem(CrusherBlockEntity.INPUT, new ItemStack(Items.COBBLESTONE, 3));
        var compressor = worked(helper, new BlockPos(5, 2, 1), ModRecycling.COMPRESSOR.get(), CompressorBlockEntity.class);
        compressor.setItem(CompressorBlockEntity.INPUT, new ItemStack(Items.IRON_INGOT, 27));
        var retort = worked(helper, new BlockPos(1, 2, 5), ModBlocks.RETORT.get(), RetortBlockEntity.class);
        retort.setItem(RetortBlockEntity.INPUT, new ItemStack(Items.CINNABAR, 3));
        var stirrer = worked(helper, new BlockPos(5, 2, 5), ModBlocks.STIRRING_TANK.get(), StirringTankBlockEntity.class);
        stirrer.setItem(MercuryMachineBlockEntity.INPUT, new ItemStack(Items.RAW_GOLD, 3));
        MercuryTests.placeTank(helper, new BlockPos(6, 2, 5), 1_000);
        BlockPos still = new BlockPos(3, 2, 3);
        helper.setBlock(still.above(1), ModBlocks.DISTILLATION_COLUMN.get());
        helper.setBlock(still.above(2), ModBlocks.DISTILLATION_COLUMN.get());
        helper.setBlock(still.above(3), ModBlocks.CONDENSER.get());
        var distiller = worked(helper, still, ModBlocks.DISTILLER.get(), DistillerBlockEntity.class);
        distiller.setItem(MercuryMachineBlockEntity.INPUT, new ItemStack(ModItems.IRON_AMALGAM.get(), 2));
        helper.startSequence().thenWaitUntil(() -> {
            made(helper, crusher, Items.GRAVEL, 3, 3);
            made(helper, compressor, Items.IRON_BLOCK, 3, 3);
            made(helper, retort, ModItems.SULFUR_DUST.get(), 3, 3);
            made(helper, stirrer, ModItems.GOLD_AMALGAM.get(), 3, 3);
            made(helper, distiller, Items.IRON_NUGGET, 20, 24); // two more at times
        }).thenSucceed();
    }

    /** A machine with power and a jammed pipe on its top. */
    private static <T extends MachineBlockEntity> T worked(GameTestHelper helper, BlockPos at, Block block, Class<T> type) {
        helper.setBlock(at, block);
        T machine = helper.getBlockEntity(at, type);
        Pipe pipe = new Pipe(helper, at, Direction.UP).jammed();
        every(helper, 20, () -> {
            machine.energy().set((int) machine.energy().getCapacityAsLong());
            pipe.draw(64);
        });
        return machine;
    }

    private static void made(GameTestHelper helper, MachineBlockEntity machine, Item item, int least, int most) {
        int held = ((Container) machine).countItem(item);
        check(helper, held >= least && held <= most && lying(helper, item) == 0,
                machine.getBlockState().getBlock() + " piles " + item + ": " + held + ", " + lying(helper, item) + " lying");
    }

    /** A pipe that wants flint alone of what a Sifter found: the flint waits for it, the gravel falls once it has been passed over. */
    private static void filtered(GameTestHelper helper) {
        Container sifter = machine(helper, "sifter");
        Pipe pipe = new Pipe(helper, AT, Direction.EAST);
        every(helper, 10, () -> pipe.draw(Items.FLINT));
        helper.startSequence().thenExecuteAfter(21, () -> {
            sifter.setItem(1, new ItemStack(Items.GRAVEL, MADE));
            sifter.setItem(2, new ItemStack(Items.FLINT, MADE));
        }).thenWaitUntil(() -> {
            check(helper, pipe.got(Items.FLINT) == MADE && lying(helper, Items.FLINT) == 0,
                    "the flint drawn: " + pipe.got(Items.FLINT) + ", " + lying(helper, Items.FLINT) + " lying");
            check(helper, lying(helper, Items.GRAVEL) == MADE && sifter.isEmpty(), "the gravel let go: " + lying(helper, Items.GRAVEL));
        }).thenSucceed();
    }

    /** Flint for the pipe to draw, some every two seconds: it is empty-handed in between. */
    private static void flintNowAndThen(GameTestHelper helper, java.util.function.Supplier<Container> sifter) {
        every(helper, 40, () -> {
            if (sifter.get().getItem(2).isEmpty()) {
                sifter.get().setItem(2, new ItemStack(Items.FLINT, 2));
            }
        });
    }

    /** A pipe that took all, and is told to take flint alone: the gravel, which it drew before, falls and does not fill the Sifter. */
    private static void filteredLater(GameTestHelper helper) {
        Container sifter = machine(helper, "sifter");
        Pipe pipe = new Pipe(helper, AT, Direction.EAST);
        boolean[] filter = {false};
        every(helper, 10, () -> {
            if (filter[0]) {
                pipe.draw(Items.FLINT);
            } else {
                pipe.draw(64);
            }
        });
        flintNowAndThen(helper, () -> sifter);
        helper.startSequence().thenExecuteAfter(21, () -> sifter.setItem(1, new ItemStack(Items.GRAVEL, MADE)))
                .thenExecuteAfter(30, () -> {
                    check(helper, pipe.got(Items.GRAVEL) == MADE && pipe.got(Items.FLINT) > 0, "all drawn at first: " + pipe.got(Items.GRAVEL));
                    filter[0] = true;
                    sifter.setItem(1, new ItemStack(Items.GRAVEL, MADE));
                }).thenWaitUntil(() -> check(helper, lying(helper, Items.GRAVEL) == MADE && sifter.getItem(1).isEmpty(),
                        "the gravel let go: " + lying(helper, Items.GRAVEL) + " lying, " + sifter.getItem(1) + " kept"))
                .thenExecute(() -> check(helper, lying(helper, Items.FLINT) == 0 && pipe.got(Items.GRAVEL) == MADE, "and the flint drawn on")).thenSucceed();
    }

    /** The world left and opened again with a thing waiting that the pipe's filter passes over: it falls as before, and is not kept for good. */
    private static void filteredAndLoaded(GameTestHelper helper) {
        Container[] sifter = {machine(helper, "sifter")};
        Pipe pipe = new Pipe(helper, AT, Direction.EAST);
        every(helper, 10, () -> pipe.draw(Items.FLINT));
        flintNowAndThen(helper, () -> sifter[0]);
        helper.startSequence().thenExecuteAfter(55, () -> {
            check(helper, pipe.got(Items.FLINT) > 0, "the flint is drawn");
            sifter[0] = loadAnew(helper, helper.getLevel(), helper.absolutePos(AT), sifter[0]);
        }).thenExecuteAfter(160, () -> check(helper, lying(helper, Items.GRAVEL) == MADE && sifter[0].getItem(1).isEmpty(),
                "the gravel let go: " + lying(helper, Items.GRAVEL) + " lying, " + sifter[0].getItem(1) + " kept")).thenSucceed();
    }

    /** A funnel that drew, turned about: it looks into the machine as it fills it, and is no outlet any more. */
    private static void turnedAbout(GameTestHelper helper) {
        Container crusher = machine(helper, "crusher");
        Pipe pipe = new Pipe(helper, AT, Direction.EAST);
        boolean[] fills = {false};
        helper.onEachTick(() -> {
            if (fills[0]) {
                pipe.look();
                pipe.fill(Items.DIRT); // refused, and asked all the same
            }
        });
        helper.startSequence().thenExecuteAfter(5, () -> {
            crusher.setItem(CrusherBlockEntity.OUTPUT, new ItemStack(Items.GRAVEL, MADE));
            pipe.draw(1);
            fills[0] = true;
        }).thenWaitUntil(() -> check(helper, pipe.got(Items.GRAVEL) == 1 && lying(helper, Items.GRAVEL) == MADE - 1 && crusher.getItem(CrusherBlockEntity.OUTPUT).isEmpty(),
                "what is left falls: " + lying(helper, Items.GRAVEL) + " lying, " + crusher.getItem(CrusherBlockEntity.OUTPUT) + " kept")).thenSucceed();
    }

    /** A machine as it comes out of a save, with gravel it had made in its first slot for that. */
    private static Container load(GameTestHelper helper, String id) {
        BlockPos at = helper.absolutePos(AT);
        Container made = machine(helper, id);
        return loadAnew(helper, helper.getLevel(), at, made);
    }

    private static Container loadAnew(GameTestHelper helper, ServerLevel level, BlockPos at, Container made) {
        made.setItem(1, new ItemStack(Items.GRAVEL, MADE));
        var saved = ((BlockEntity) made).saveWithFullMetadata(level.registryAccess());
        level.removeBlockEntity(at);
        level.setBlockEntity(BlockEntity.loadStatic(at, level.getBlockState(at), saved, level.registryAccess()));
        Container machine = (Container) level.getBlockEntity(at);
        check(helper, machine != made && machine.countItem(Items.GRAVEL) == MADE, "loaded anew with what it had made: " + machine);
        return machine;
    }

    /** A pipe that comes round two seconds after the machine is loaded. */
    private static void loaded(GameTestHelper helper, String id) {
        load(helper, id);
        Pipe pipe = new Pipe(helper, AT, Direction.EAST);
        helper.startSequence().thenExecuteAfter(40, () -> every(helper, 10, () -> pipe.draw(1)))
                .thenWaitUntil(() -> check(helper, pipe.got(Items.GRAVEL) == MADE && lying(helper, Items.GRAVEL) == 0,
                        "all drawn: " + pipe.got(Items.GRAVEL) + ", " + lying(helper, Items.GRAVEL) + " lying")).thenSucceed();
    }

    /** One that looks for room first: it drew one, and has room for no more as the world is left and for fifteen seconds after; then it has. */
    private static void loadedJammed(GameTestHelper helper, String id) {
        Container made = machine(helper, id);
        Pipe pipe = new Pipe(helper, AT, Direction.EAST);
        made.setItem(1, new ItemStack(Items.GRAVEL, 1));
        pipe.draw(1);
        check(helper, pipe.got(Items.GRAVEL) == 1, "one is drawn");
        Container machine = loadAnew(helper, helper.getLevel(), helper.absolutePos(AT), made);
        int[] tick = {0};
        helper.onEachTick(() -> {
            if (++tick[0] % 20 == 0) {
                if (tick[0] < 320) {
                    pipe.look();
                } else {
                    pipe.draw(64);
                }
            }
        });
        helper.startSequence().thenExecuteAfter(310, () -> check(helper, machine.countItem(Items.GRAVEL) == MADE && lying(helper, Items.GRAVEL) == 0,
                        "it waits for the pipe: " + machine.countItem(Items.GRAVEL) + ", " + lying(helper, Items.GRAVEL) + " lying"))
                .thenWaitUntil(() -> check(helper, pipe.got(Items.GRAVEL) == MADE + 1, "then it is drawn: " + pipe.got(Items.GRAVEL))).thenSucceed();
    }

    /**
     * Create's funnel over a full belt, saved and loaded so: it does not look in, before or after. What waited waits on for as
     * long as the funnel stands there; with the funnel gone in the meantime it falls.
     */
    private static void loadedSilent(GameTestHelper helper, String id, boolean stands) {
        Container made = machine(helper, id);
        helper.setBlock(AT.east(), Blocks.ENCHANTING_TABLE);
        Pipe pipe = new Pipe(helper, AT, Direction.EAST);
        Container[] machine = new Container[1];
        helper.startSequence().thenExecuteAfter(5, () -> {
            made.setItem(1, new ItemStack(Items.GRAVEL, 1));
            pipe.draw(1);
        }).thenExecuteAfter(5, () -> {
            check(helper, pipe.got(Items.GRAVEL) == 1, "one is drawn");
            machine[0] = loadAnew(helper, helper.getLevel(), helper.absolutePos(AT), made);
            if (!stands) {
                helper.setBlock(AT.east(), Blocks.BARREL);
            }
        }).thenExecuteAfter(320, () -> {
            int lying = lying(helper, Items.GRAVEL);
            check(helper, stands ? machine[0].countItem(Items.GRAVEL) == MADE && lying == 0 : machine[0].isEmpty() && lying == MADE,
                    (stands ? "it waits on: " : "it falls: ") + machine[0].countItem(Items.GRAVEL) + " kept, " + lying + " lying");
        }).thenSucceed();
    }

    /** No pipe at all: what waited falls five seconds after loading, and what is made after that at once. */
    private static void loadedAlone(GameTestHelper helper, String id) {
        Container machine = load(helper, id);
        helper.startSequence().thenExecuteAfter(120, () -> {
            check(helper, lying(helper, Items.GRAVEL) == MADE && machine.isEmpty(), "it falls: " + lying(helper, Items.GRAVEL));
            machine.setItem(1, new ItemStack(Items.GRAVEL, MADE));
        }).thenExecuteAfter(12, () -> check(helper, lying(helper, Items.GRAVEL) == 2 * MADE, "the next at once: " + lying(helper, Items.GRAVEL))).thenSucceed();
    }

    /**
     * A machine in a chunk by itself, far from every test: loaded all the time, and running only while that is asked for,
     * as one between the simulation distance and the render distance is loaded and does not run.
     */
    private static final class FarOff {
        /** The first one's chunk, and how many there have been: eight chunks between them, or one kept running runs its neighbours. */
        private static @Nullable ChunkPos first;
        private static int made;

        private final ServerLevel level;
        private final ChunkPos chunk;
        private final BlockPos at;
        private final Container machine;

        FarOff(GameTestHelper helper, String id) {
            this.level = helper.getLevel();
            if (first == null) {
                BlockPos near = helper.absolutePos(BlockPos.ZERO);
                first = new ChunkPos((near.getX() >> 4) + 700, (near.getZ() >> 4) + 700);
            }
            this.chunk = new ChunkPos(first.x() + 8 * made++, first.z());
            this.level.getChunkSource().addTicketWithRadius(TicketType.PLAYER_LOADING, this.chunk, 0);
            this.level.getChunk(this.chunk.x(), this.chunk.z());
            this.at = new BlockPos((this.chunk.x() << 4) + 8, this.level.getMaxY() - 40, (this.chunk.z() << 4) + 8);
            this.level.setBlockAndUpdate(this.at.below(6), Blocks.STONE.defaultBlockState());
            this.level.setBlockAndUpdate(this.at, BuiltInRegistries.BLOCK.getValue(Nookworks.id(id)).defaultBlockState());
            this.machine = (Container) this.level.getBlockEntity(this.at);
        }

        void run(boolean runs) {
            this.level.setChunkForced(this.chunk.x(), this.chunk.z(), runs);
            if (runs) {
                NookworksGameTests.loadChunks(this.level, this.chunk.x(), this.chunk.z(), 2); // it runs only with those round it loaded
            }
        }

        void checkRuns(GameTestHelper helper, boolean runs) {
            check(helper, this.level.shouldTickBlocksAt(this.chunk.pack()) == runs, "the far chunk " + (runs ? "runs" : "stands still"));
        }

        int lying(Item item) {
            return ForeignOutletTests.lying(this.level, this.at, item);
        }

        void done() {
            this.run(false);
            this.level.removeBlock(this.at, false);
            this.level.getEntitiesOfClass(ItemEntity.class, new AABB(this.at).inflate(3, 8, 3)).forEach(ItemEntity::discard);
            this.level.getChunkSource().removeTicketWithRadius(TicketType.PLAYER_LOADING, this.chunk, 0);
        }
    }

    /** Loaded ten seconds before it runs, with its player too far off; the pipe comes round two seconds after it starts. */
    private static void loadedFarOff(GameTestHelper helper, String id) {
        FarOff far = new FarOff(helper, id);
        Container machine = loadAnew(helper, far.level, far.at, far.machine);
        Pipe pipe = new Pipe(far.level, far.at, Direction.EAST);
        helper.startSequence().thenExecuteAfter(200, () -> {
            far.checkRuns(helper, false);
            check(helper, machine.countItem(Items.GRAVEL) == MADE && !((BlockEntity) machine).isRemoved(), "it stands there with what it made");
            far.run(true);
        }).thenWaitUntil(() -> far.checkRuns(helper, true))
                .thenExecuteAfter(40, () -> every(helper, 10, () -> pipe.draw(1)))
                .thenWaitUntil(() -> check(helper, pipe.got(Items.GRAVEL) == MADE && far.lying(Items.GRAVEL) == 0,
                        "all drawn: " + pipe.got(Items.GRAVEL) + ", " + far.lying(Items.GRAVEL) + " lying")).thenExecute(far::done).thenSucceed();
    }

    /**
     * A pipe at the first of two things a Sifter found, the second waiting its turn, as the Sifter and the pipe stop for
     * ten seconds: their player gone too far off, and back. The pipe comes round two seconds after the Sifter.
     */
    private static void stoodStill(GameTestHelper helper) {
        FarOff far = new FarOff(helper, "sifter");
        Pipe pipe = new Pipe(far.level, far.at, Direction.EAST);
        boolean[] on = {false};
        every(helper, 10, () -> {
            if (on[0]) {
                pipe.draw(1);
            }
        });
        far.run(true);
        helper.startSequence().thenWaitUntil(() -> far.checkRuns(helper, true)).thenExecute(() -> {
            far.machine.setItem(0, ItemStack.EMPTY);
            on[0] = true;
        }).thenExecuteAfter(21, () -> far.machine.setItem(1, new ItemStack(Items.GRAVEL, 20))).thenExecuteAfter(31, () -> far.machine.setItem(2, new ItemStack(Items.FLINT, MADE))).thenExecuteAfter(50, () -> {
            check(helper, far.machine.countItem(Items.FLINT) == MADE && far.machine.countItem(Items.GRAVEL) > 0,
                    "the flint waits its turn: " + far.machine.countItem(Items.FLINT) + ", " + far.machine.countItem(Items.GRAVEL) + " gravel before it");
            on[0] = false;
            far.run(false);
        }).thenWaitUntil(() -> far.checkRuns(helper, false)).thenExecuteAfter(200, () -> {
            far.checkRuns(helper, false);
            check(helper, far.machine.countItem(Items.FLINT) == MADE, "it waits still: " + far.machine.countItem(Items.FLINT));
            far.run(true);
        }).thenWaitUntil(() -> far.checkRuns(helper, true)).thenExecuteAfter(40, () -> on[0] = true)
                .thenWaitUntil(() -> check(helper, pipe.got(Items.FLINT) == MADE && pipe.got(Items.GRAVEL) == 20,
                        "both drawn: " + pipe.got(Items.FLINT) + " and " + pipe.got(Items.GRAVEL) + ", " + far.lying(Items.FLINT) + " and "
                                + far.lying(Items.GRAVEL) + " lying")).thenExecute(far::done).thenSucceed();
    }

    /** One that fills the machine looks into it too, and as it is read in: it is no outlet for what waited there. */
    private static void loadedAndFilled(GameTestHelper helper) {
        load(helper, "crusher");
        var items = helper.getLevel().getCapability(Capabilities.Item.BLOCK, helper.absolutePos(AT), Direction.EAST);
        helper.onEachTick(() -> {
            for (int slot = 0; slot < items.size(); slot++) {
                items.getResource(slot);
            }
            dev.nookworks.experience.Move.insert(items, ItemResource.of(Items.DIRT), 1); // refused, and asked all the same
        });
        helper.startSequence().thenExecuteAfter(120, () -> check(helper, lying(helper, Items.GRAVEL) == MADE, "it falls: " + lying(helper, Items.GRAVEL)))
                .thenSucceed();
    }

    /**
     * A thing that reads the machine's slots and draws nothing: the first made waits three seconds for it, the next not.
     * Ten seconds on, a block beside the machine is given its chance again; what looks from no side (Jade) is not.
     */
    private static void onlyLooks(GameTestHelper helper, @Nullable Direction side) {
        Container crusher = machine(helper, "crusher");
        Pipe pipe = new Pipe(helper, AT, side);
        helper.onEachTick(pipe::look);
        Runnable make = () -> crusher.setItem(CrusherBlockEntity.OUTPUT, new ItemStack(Items.GRAVEL, MADE));
        helper.startSequence().thenExecuteAfter(10, make)
                .thenExecuteAfter(40, () -> check(helper, lying(helper, Items.GRAVEL) == 0, "it waits a while: " + lying(helper, Items.GRAVEL)))
                .thenExecuteAfter(50, () -> {
                    check(helper, lying(helper, Items.GRAVEL) == MADE, "and falls: " + lying(helper, Items.GRAVEL));
                    make.run();
                }).thenExecuteAfter(12, () -> check(helper, lying(helper, Items.GRAVEL) == 2 * MADE, "the next at once: " + lying(helper, Items.GRAVEL)))
                .thenExecuteAfter(220, make)
                .thenExecuteAfter(12, () -> check(helper, lying(helper, Items.GRAVEL) == (side == null ? 3 : 2) * MADE,
                        "ten seconds on: " + lying(helper, Items.GRAVEL)))
                .thenSucceed();
    }

    /** Gravel that is no other gravel, as every enchanted book is its own. */
    private static ItemStack itsOwn(String name) {
        ItemStack gravel = new ItemStack(Items.GRAVEL, MADE);
        gravel.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return gravel;
    }

    /** Looked at by Jade, each new kind of one item waited three seconds. The first does; the others fall once looked at. */
    private static void onlyLooksAtEachItsOwn(GameTestHelper helper) {
        Container crusher = machine(helper, "crusher");
        Pipe pipe = new Pipe(helper, AT, null);
        every(helper, 5, pipe::look);
        var all = helper.startSequence().thenExecuteAfter(10, () -> crusher.setItem(CrusherBlockEntity.OUTPUT, itsOwn("first")))
                .thenExecuteAfter(40, () -> check(helper, lying(helper, Items.GRAVEL) == 0, "the first waits a while: " + lying(helper, Items.GRAVEL)))
                .thenExecuteAfter(50, () -> check(helper, lying(helper, Items.GRAVEL) == MADE, "and falls: " + lying(helper, Items.GRAVEL)));
        for (int more = 1; more <= 4; more++) {
            int made = more;
            all.thenExecute(() -> crusher.setItem(CrusherBlockEntity.OUTPUT, itsOwn("more " + made)))
                    .thenExecuteAfter(22, () -> check(helper, lying(helper, Items.GRAVEL) == (1 + made) * MADE,
                            "number " + made + " falls once looked at: " + lying(helper, Items.GRAVEL)));
        }
        all.thenSucceed();
    }

    /** A pipe that asks from no side for one kind of an item has that one, though others of the item fell before it. */
    private static void wantsOneOfMany(GameTestHelper helper) {
        Container crusher = machine(helper, "crusher");
        Pipe pipe = new Pipe(helper, AT, null);
        ItemResource wanted = ItemResource.of(itsOwn("wanted"));
        every(helper, 20, () -> pipe.draw(wanted::equals));
        helper.startSequence().thenExecuteAfter(41, () -> crusher.setItem(CrusherBlockEntity.OUTPUT, itsOwn("first")))
                .thenExecuteAfter(90, () -> crusher.setItem(CrusherBlockEntity.OUTPUT, itsOwn("second")))
                .thenExecuteAfter(45, () -> {
                    check(helper, lying(helper, Items.GRAVEL) == 2 * MADE, "what it does not want falls: " + lying(helper, Items.GRAVEL));
                    crusher.setItem(CrusherBlockEntity.OUTPUT, itsOwn("wanted"));
                }).thenWaitUntil(() -> {
                    check(helper, lying(helper, Items.GRAVEL) == 2 * MADE, "and nothing more: " + lying(helper, Items.GRAVEL));
                    check(helper, pipe.got(Items.GRAVEL) == MADE, "what it wants is drawn: " + pipe.got(Items.GRAVEL));
                }).thenSucceed();
    }

    private static void putsIn(GameTestHelper helper) {
        Container crusher = machine(helper, "crusher");
        var items = helper.getLevel().getCapability(Capabilities.Item.BLOCK, helper.absolutePos(AT), Direction.EAST);
        helper.onEachTick(() -> {
            items.getResource(CrusherBlockEntity.INPUT);
            if (crusher.getItem(CrusherBlockEntity.INPUT).getCount() < 4) {
                dev.nookworks.experience.Move.insert(items, ItemResource.of(Items.COBBLESTONE), 1);
            } else {
                dev.nookworks.experience.Move.insert(items, ItemResource.of(Items.DIRT), 1); // refused, and asked all the same
            }
        });
        helper.startSequence().thenExecuteAfter(10, () -> crusher.setItem(CrusherBlockEntity.OUTPUT, new ItemStack(Items.GRAVEL, MADE)))
                .thenExecuteAfter(12, () -> check(helper, lying(helper, Items.GRAVEL) == MADE, "it falls as ever: " + lying(helper, Items.GRAVEL))).thenSucceed();
    }

    private static void containerBelow(GameTestHelper helper) {
        helper.setBlock(AT.below(), ModBlocks.CRATE.get());
        Container crusher = machine(helper, "crusher");
        Pipe pipe = new Pipe(helper, AT, Direction.EAST).jammed();
        helper.onEachTick(() -> pipe.draw(64));
        Container crate = (Container) helper.getLevel().getBlockEntity(helper.absolutePos(AT.below()));
        helper.startSequence().thenExecuteAfter(10, () -> crusher.setItem(CrusherBlockEntity.OUTPUT, new ItemStack(Items.GRAVEL, MADE)))
                .thenWaitUntil(() -> check(helper, crate.countItem(Items.GRAVEL) == MADE && lying(helper, Items.GRAVEL) == 0,
                        "into the crate under it: " + crate.countItem(Items.GRAVEL))).thenSucceed();
    }
}

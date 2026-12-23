package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

import org.jspecify.annotations.Nullable;

import dev.nookworks.machine.CrusherBlockEntity;
import dev.nookworks.machine.RedstoneMode;
import dev.nookworks.port.test.GameTestHelper;
import dev.nookworks.recycling.RecyclerBlock;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModRecycling;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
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

/**
 * PORT: what our machines make waits for another mod's pipe that draws from them (machine.ForeignOutlets.Asks), and is let
 * go under them with none. The pipes here are played by the test, through the handler every other mod is given: one that
 * asks to draw whether there is anything or not, one that looks first, one that only looks, one that puts in. The real
 * mods' are OtherModPipesTests' and Ae2Tests'.
 */
final class ForeignOutletTests {
    private ForeignOutletTests() {}

    static final BlockPos AT = new BlockPos(3, 4, 3);
    static final int MADE = 7;
    /** Every machine of ours that lets what it makes fall, and a slot it keeps it in; those worked by hand, out of their front. */
    static final Map<String, Integer> MACHINES = new TreeMap<>(Map.ofEntries(Map.entry("crusher", 1), Map.entry("electric_furnace", 1),
            Map.entry("compressor", 1), Map.entry("sifter", 1), Map.entry("recycler", 1), Map.entry("barter_terminal", 2), Map.entry("retort", 3),
            Map.entry("distiller", 1), Map.entry("stirring_tank", 2), Map.entry("hand_quern", 1), Map.entry("noodle_maker", 1),
            Map.entry("oil_press", 1), Map.entry("rice_polisher", 1)));

    static void register() {
        MACHINES.forEach((machine, slot) -> {
            test("draws_what_a_" + machine + "_made", 200, h -> draws(h, machine, slot, AT, 10, false));
            test("that_comes_late_after_loading_gets_what_waited_in_a_" + machine, 400, h -> loaded(h, machine, slot));
        });
        test("that_looks_first_gets_what_a_crusher_made", 300, h -> draws(h, "crusher", 1, AT, 40, true));
        test("that_looks_first_gets_what_a_sifter_made", 300, h -> draws(h, "sifter", 1, AT, 40, true));
        test("on_the_recyclers_intake_gets_what_it_made", 200, h -> draws(h, "recycler", 1, AT.above(), 10, false));
        test("with_no_room_has_it_wait_and_gone_lets_it_fall", 600, ForeignOutletTests::noRoom);
        test("that_only_looks_holds_it_up_once", 300, ForeignOutletTests::onlyLooks);
        test("that_only_looks_from_no_side_holds_each_of_many_kinds_up_no_more", 300, ForeignOutletTests::onlyLooksAtEachItsOwn);
        test("that_looks_first_gets_the_one_kind_it_wants_of_many", 400, h -> wantsOneOfMany(h, Direction.EAST));
        test("from_no_side_gets_the_one_kind_it_wants_of_many", 400, h -> wantsOneOfMany(h, null));
        test("that_puts_in_has_nothing_wait", 100, ForeignOutletTests::putsIn);
        test("comes_after_a_container_below", 100, ForeignOutletTests::containerBelow);
        test("that_draws_has_a_crusher_work_on", 800, ForeignOutletTests::worksOn);
        test("that_looks_for_room_first_and_has_none_has_it_wait", 900, ForeignOutletTests::noRoomLookedForFirst);
        test("that_passes_a_thing_over_lets_it_fall", 600, ForeignOutletTests::filtered);
        test("whose_filter_is_set_once_it_has_drawn_lets_the_rest_fall", 700, ForeignOutletTests::filteredLater);
        test("that_passes_a_thing_over_does_so_after_loading", 400, ForeignOutletTests::filteredAndLoaded);
        test("that_asks_for_a_thing_it_has_no_room_for_has_it_wait_while_it_draws_others", 700, ForeignOutletTests::noRoomForOne);
        test("with_a_filter_has_a_machine_with_a_front_drop_the_rest", 400, ForeignOutletTests::filteredAtAFront);
        test("with_no_room_comes_after_a_cart_in_front", 100, ForeignOutletTests::cartInFront);
        test("that_is_turned_about_and_looks_in_as_it_fills_lets_it_fall", 400, ForeignOutletTests::turnedAbout);
        for (String machine : new String[] {"crusher", "electric_furnace", "sifter"}) {
            test("with_no_room_as_it_loads_has_what_waited_in_a_" + machine + "_wait_on", 500, h -> loadedJammed(h, machine));
            test("is_not_there_at_loading_and_what_waited_in_a_" + machine + "_falls", 200, h -> loadedAlone(h, machine));
            test("that_comes_once_a_" + machine + "_loaded_far_off_runs_gets_what_waited", 900, h -> loadedFarOff(h, machine));
        }
        test("that_fills_a_machine_as_it_loads_has_nothing_wait_on", 300, ForeignOutletTests::loadedFilled);
        test("that_stood_still_with_the_machine_gets_what_waited", 500, ForeignOutletTests::stoodStill);
        test("with_a_thing_yet_to_take_gets_it_though_the_machine_stood_still", 1200, ForeignOutletTests::stoodStillFarOff);
    }

    private static void test(String name, int ticks, java.util.function.Consumer<GameTestHelper> body) {
        NookworksGameTests.test("machine_outlet_pipe_" + name, ticks, body);
    }

    static Container machine(GameTestHelper helper, String id) {
        Block block = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(dev.nookworks.Nookworks.id(id));
        helper.setBlock(AT, block);
        if (block == ModRecycling.RECYCLER.get()) {
            helper.setBlock(AT.above(), block.defaultBlockState().setValue(RecyclerBlock.HALF, DoubleBlockHalf.UPPER));
        }
        return (Container) helper.getLevel().getBlockEntity(helper.absolutePos(AT));
    }

    static int lying(GameTestHelper helper, Item item) {
        return lying(helper.getLevel(), helper.absolutePos(AT), item);
    }

    private static int lying(ServerLevel level, BlockPos at, Item item) {
        return level.getEntities(EntityType.ITEM, new AABB(at).inflate(4, 6, 4), e -> e.getItem().is(item)).stream()
                .mapToInt((ItemEntity e) -> e.getItem().getCount()).sum();
    }

    /** Draws one thing out of the block's east side, as a pipe does: tried first, then taken. Looking first, it asks of nothing it does not see. */
    private static int draw(GameTestHelper helper, BlockPos at, boolean looksFirst) {
        var items = Foreign.items(helper, at, Direction.EAST);
        for (int slot = 0; slot < items.getSlots(); slot++) {
            if ((!looksFirst || !items.getStackInSlot(slot).isEmpty()) && !items.extractItem(slot, 1, true).isEmpty()) {
                return items.extractItem(slot, 1, false).getCount();
            }
        }
        return 0;
    }

    private static void draws(GameTestHelper helper, String id, int slot, BlockPos at, int every, boolean looksFirst) {
        Container box = machine(helper, id);
        int[] got = {0};
        int[] tick = {0};
        helper.onEachTick(() -> {
            if (++tick[0] % every == 0) {
                got[0] += draw(helper, at, looksFirst);
            }
        });
        helper.startSequence().thenExecuteAfter(every * 2 + 1, () -> box.setItem(slot, new ItemStack(Items.GRAVEL, looksFirst ? 4 : MADE)))
                .thenWaitUntil(() -> {
                    check(helper, lying(helper, Items.GRAVEL) == 0, "none falls: " + lying(helper, Items.GRAVEL) + ", " + got[0] + " drawn");
                    check(helper, got[0] == (looksFirst ? 4 : MADE) && box.getItem(slot).isEmpty(), "all drawn: " + got[0] + ", " + box.getItem(slot) + " kept");
                }).thenSucceed();
    }

    /** A pipe asking with nowhere to put a thing: it waits in the machine. The pipe gone, it falls. */
    private static void noRoom(GameTestHelper helper) {
        Container crusher = machine(helper, "crusher");
        int[] tick = {0};
        helper.onEachTick(() -> {
            if (++tick[0] % 40 == 0 && tick[0] < 300) {
                Foreign.items(helper, AT, Direction.EAST).extractItem(CrusherBlockEntity.OUTPUT, 64, true);
            }
        });
        helper.startSequence().thenExecuteAfter(50, () -> crusher.setItem(CrusherBlockEntity.OUTPUT, new ItemStack(Items.GRAVEL, MADE)))
                .thenExecuteAfter(250, () -> check(helper, crusher.getItem(CrusherBlockEntity.OUTPUT).getCount() == MADE && lying(helper, Items.GRAVEL) == 0,
                        "it waits for the pipe: " + crusher.getItem(CrusherBlockEntity.OUTPUT) + ", " + lying(helper, Items.GRAVEL) + " lying"))
                .thenWaitUntil(() -> check(helper, lying(helper, Items.GRAVEL) == MADE && crusher.getItem(CrusherBlockEntity.OUTPUT).isEmpty(),
                        "the pipe gone, it falls: " + lying(helper, Items.GRAVEL))).thenSucceed();
    }

    /** A thing that reads the machine's slots and draws nothing: the first made waits three seconds for it, the next not. */
    private static void onlyLooks(GameTestHelper helper) {
        Container crusher = machine(helper, "crusher");
        helper.onEachTick(() -> Foreign.items(helper, AT, Direction.EAST).getStackInSlot(CrusherBlockEntity.OUTPUT));
        helper.startSequence().thenExecuteAfter(10, () -> crusher.setItem(CrusherBlockEntity.OUTPUT, new ItemStack(Items.GRAVEL, MADE)))
                .thenExecuteAfter(40, () -> check(helper, lying(helper, Items.GRAVEL) == 0, "it waits a while: " + lying(helper, Items.GRAVEL)))
                .thenExecuteAfter(50, () -> {
                    check(helper, lying(helper, Items.GRAVEL) == MADE, "and falls: " + lying(helper, Items.GRAVEL));
                    crusher.setItem(CrusherBlockEntity.OUTPUT, new ItemStack(Items.GRAVEL, MADE));
                }).thenExecuteAfter(12, () -> check(helper, lying(helper, Items.GRAVEL) == 2 * MADE, "the next at once: " + lying(helper, Items.GRAVEL)))
                .thenSucceed();
    }

    /** What draws out of the east side, seven at a time, only what it sees there and has room for: nothing once {@code got} is {@code room}. */
    private static void drawWhatFits(GameTestHelper helper, int[] got, int room) {
        var items = Foreign.items(helper, AT, Direction.EAST);
        for (int slot = 0; slot < items.getSlots(); slot++) {
            if (items.getStackInSlot(slot).is(Items.GRAVEL) && got[0] < room) {
                got[0] += items.extractItem(slot, room - got[0], false).getCount();
            }
        }
    }

    /** One that looks whether it has room before it asks (Applied Energistics 2's bus): it takes two, and only looks from then on. */
    private static void noRoomLookedForFirst(GameTestHelper helper) {
        Container crusher = machine(helper, "crusher");
        int[] got = {0};
        int[] tick = {0};
        helper.onEachTick(() -> {
            if (++tick[0] % 20 == 0 && tick[0] < 550) {
                drawWhatFits(helper, got, 2);
            }
        });
        helper.startSequence().thenExecuteAfter(50, () -> crusher.setItem(CrusherBlockEntity.OUTPUT, new ItemStack(Items.GRAVEL, MADE)))
                .thenExecuteAfter(490, () -> check(helper, crusher.getItem(CrusherBlockEntity.OUTPUT).getCount() == MADE - 2 && lying(helper, Items.GRAVEL) == 0,
                        "it waits for the pipe: " + crusher.getItem(CrusherBlockEntity.OUTPUT) + ", " + lying(helper, Items.GRAVEL) + " lying"))
                .thenWaitUntil(() -> check(helper, lying(helper, Items.GRAVEL) == MADE - 2 && crusher.getItem(CrusherBlockEntity.OUTPUT).isEmpty(),
                        "the pipe gone, it falls: " + lying(helper, Items.GRAVEL))).thenSucceed();
    }

    /** One that looks before it asks, as Applied Energistics 2's import bus does, and asks for what it is set to alone: all that there is, or one item. */
    private static final class Bus {
        private final GameTestHelper helper;
        private final Map<Item, Integer> got = new HashMap<>();
        private @Nullable Item only;

        Bus(GameTestHelper helper, int every) {
            this.helper = helper;
            int[] tick = {0};
            helper.onEachTick(() -> {
                if (++tick[0] % every == 0) {
                    this.draw();
                }
            });
        }

        Bus only(Item item) {
            this.only = item;
            return this;
        }

        private void draw() {
            var items = Foreign.items(this.helper, AT, Direction.EAST);
            for (int slot = 0; slot < items.getSlots(); slot++) {
                ItemStack seen = items.getStackInSlot(slot);
                if (!seen.isEmpty() && (this.only == null || seen.is(this.only))) {
                    ItemStack out = items.extractItem(slot, 64, false);
                    this.got.merge(out.getItem(), out.getCount(), Integer::sum);
                }
            }
        }

        int got(Item item) {
            return this.got.getOrDefault(item, 0);
        }
    }

    /** One that wants flint alone of what a Sifter found: the flint waits for it, the gravel falls once it has been passed over. */
    private static void filtered(GameTestHelper helper) {
        Container sifter = machine(helper, "sifter");
        Bus bus = new Bus(helper, 10).only(Items.FLINT);
        helper.startSequence().thenExecuteAfter(21, () -> {
            sifter.setItem(1, new ItemStack(Items.GRAVEL, MADE));
            sifter.setItem(2, new ItemStack(Items.FLINT, MADE));
        }).thenWaitUntil(() -> {
            check(helper, bus.got(Items.FLINT) == MADE && lying(helper, Items.FLINT) == 0, "the flint drawn: " + bus.got(Items.FLINT));
            check(helper, lying(helper, Items.GRAVEL) == MADE && sifter.isEmpty(), "the gravel let go: " + lying(helper, Items.GRAVEL));
        }).thenSucceed();
    }

    /** Flint for the pipe to draw, some every two seconds: it is empty-handed in between. */
    private static void flintNowAndThen(GameTestHelper helper, java.util.function.Supplier<Container> sifter) {
        int[] tick = {0};
        helper.onEachTick(() -> {
            if (++tick[0] % 40 == 0 && sifter.get().getItem(2).isEmpty()) {
                sifter.get().setItem(2, new ItemStack(Items.FLINT, 2));
            }
        });
    }

    /** One that took all, and is set to flint alone: the gravel, which it drew before, falls and does not fill the Sifter. */
    private static void filteredLater(GameTestHelper helper) {
        Container sifter = machine(helper, "sifter");
        Bus bus = new Bus(helper, 10);
        flintNowAndThen(helper, () -> sifter);
        helper.startSequence().thenExecuteAfter(21, () -> sifter.setItem(1, new ItemStack(Items.GRAVEL, MADE)))
                .thenExecuteAfter(30, () -> {
                    check(helper, bus.got(Items.GRAVEL) == MADE && bus.got(Items.FLINT) > 0, "all drawn at first: " + bus.got(Items.GRAVEL));
                    bus.only(Items.FLINT);
                    sifter.setItem(1, new ItemStack(Items.GRAVEL, MADE));
                }).thenWaitUntil(() -> check(helper, lying(helper, Items.GRAVEL) == MADE && sifter.getItem(1).isEmpty(),
                        "the gravel let go: " + lying(helper, Items.GRAVEL) + " lying, " + sifter.getItem(1) + " kept"))
                .thenExecute(() -> check(helper, lying(helper, Items.FLINT) == 0 && bus.got(Items.GRAVEL) == MADE, "and the flint drawn on")).thenSucceed();
    }

    /** The world left and opened again with a thing waiting that the pipe's filter passes over: it falls, and is not kept for good. */
    private static void filteredAndLoaded(GameTestHelper helper) {
        Container[] sifter = {machine(helper, "sifter")};
        Bus bus = new Bus(helper, 10).only(Items.FLINT);
        flintNowAndThen(helper, () -> sifter[0]);
        helper.startSequence().thenExecuteAfter(55, () -> {
            check(helper, bus.got(Items.FLINT) > 0, "the flint is drawn");
            sifter[0] = loadAnew(helper, helper.getLevel(), helper.absolutePos(AT), sifter[0], 1);
        }).thenExecuteAfter(180, () -> check(helper, lying(helper, Items.GRAVEL) == MADE && sifter[0].getItem(1).isEmpty(),
                "the gravel let go: " + lying(helper, Items.GRAVEL) + " lying, " + sifter[0].getItem(1) + " kept")).thenSucceed();
    }

    /** White rice alone is wanted of a Rice Polisher, and some comes all the while: the bran goes out in front at once, not a stack at a time. */
    private static void filteredAtAFront(GameTestHelper helper) {
        Container polisher = machine(helper, "rice_polisher");
        Item rice = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(dev.nookworks.Nookworks.id("white_rice"));
        Item bran = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(dev.nookworks.Nookworks.id("rice_bran"));
        check(helper, rice != Items.AIR && bran != Items.AIR, "both are there");
        Bus bus = new Bus(helper, 10).only(rice);
        int[] tick = {0};
        helper.onEachTick(() -> {
            if (++tick[0] % 40 == 0 && polisher.getItem(1).isEmpty()) {
                polisher.setItem(1, new ItemStack(rice, 2));
            }
        });
        helper.startSequence().thenExecuteAfter(85, () -> polisher.setItem(2, new ItemStack(bran, MADE)))
                .thenExecuteAfter(100, () -> check(helper, lying(helper, bran) == MADE && polisher.getItem(2).isEmpty() && bus.got(rice) >= 6 && lying(helper, rice) == 0,
                        "the bran let go: " + lying(helper, bran) + " lying, " + polisher.getItem(2) + " kept, " + bus.got(rice) + " rice drawn")).thenSucceed();
    }

    /** A pipe with nowhere to put a thing, on a machine with a chest cart on a rail a step down in front: the cart is filled, and at once. */
    private static void cartInFront(GameTestHelper helper) {
        Container press = machine(helper, "oil_press");
        Direction front = helper.getBlockState(AT).getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING);
        Direction pipe = front.getClockWise();
        BlockPos rail = AT.relative(front).below();
        helper.setBlock(rail.below(), Blocks.STONE);
        helper.setBlock(rail, Blocks.RAIL);
        var cart = helper.spawn(EntityType.CHEST_MINECART, rail);
        helper.onEachTick(() -> {
            var items = Foreign.items(helper, AT, pipe);
            for (int slot = 0; slot < items.getSlots(); slot++) {
                items.extractItem(slot, 64, true);
            }
        });
        helper.startSequence().thenExecuteAfter(10, () -> press.setItem(1, new ItemStack(Items.GRAVEL, MADE)))
                .thenExecuteAfter(20, () -> check(helper, cart.countItem(Items.GRAVEL) == MADE && press.getItem(1).isEmpty() && lying(helper, Items.GRAVEL) == 0,
                        "into the cart: " + cart.countItem(Items.GRAVEL) + ", " + press.getItem(1) + " kept")).thenSucceed();
    }

    /** One that asks for all there is, has room for flint alone, and looks in between: the gravel it asks for each time waits on. */
    private static void noRoomForOne(GameTestHelper helper) {
        Container sifter = machine(helper, "sifter");
        int[] flint = {0};
        int[] tick = {0};
        helper.onEachTick(() -> {
            var items = Foreign.items(helper, AT, Direction.EAST);
            for (int slot = 0; slot < items.getSlots(); slot++) {
                if (++tick[0] % 3 != 0) {
                    items.getStackInSlot(slot);
                } else if (items.extractItem(slot, 64, true).is(Items.FLINT)) {
                    flint[0] += items.extractItem(slot, 64, false).getCount();
                }
            }
        });
        flintNowAndThen(helper, () -> sifter);
        helper.startSequence().thenExecuteAfter(21, () -> sifter.setItem(1, new ItemStack(Items.GRAVEL, MADE)))
                .thenExecuteAfter(500, () -> check(helper, sifter.getItem(1).getCount() == MADE && lying(helper, Items.GRAVEL) == 0 && flint[0] > 10,
                        "it waits for the pipe: " + sifter.getItem(1) + ", " + lying(helper, Items.GRAVEL) + " lying, " + flint[0] + " flint drawn")).thenSucceed();
    }

    /** One that drew, turned about: it looks into the machine as it fills it, and is no outlet any more. */
    private static void turnedAbout(GameTestHelper helper) {
        Container crusher = machine(helper, "crusher");
        int[] got = {0};
        helper.onEachTick(() -> {
            var items = Foreign.items(helper, AT, Direction.EAST);
            if (got[0] > 0) {
                for (int slot = 0; slot < items.getSlots(); slot++) {
                    items.getStackInSlot(slot);
                    items.insertItem(slot, new ItemStack(Items.DIRT), true); // refused, and asked all the same
                }
            }
        });
        helper.startSequence().thenExecuteAfter(5, () -> {
            crusher.setItem(CrusherBlockEntity.OUTPUT, new ItemStack(Items.GRAVEL, MADE));
            drawWhatFits(helper, got, 1);
        }).thenWaitUntil(() -> check(helper, got[0] == 1 && lying(helper, Items.GRAVEL) == MADE - 1 && crusher.getItem(CrusherBlockEntity.OUTPUT).isEmpty(),
                "what is left falls: " + lying(helper, Items.GRAVEL) + " lying, " + crusher.getItem(CrusherBlockEntity.OUTPUT) + " kept")).thenSucceed();
    }

    /** A machine as it comes out of a save, with gravel it had made in {@code slot}. */
    private static Container load(GameTestHelper helper, String id, int slot) {
        return loadAnew(helper, helper.getLevel(), helper.absolutePos(AT), machine(helper, id), slot);
    }

    private static Container loadAnew(GameTestHelper helper, ServerLevel level, BlockPos at, Container made, int slot) {
        made.setItem(slot, new ItemStack(Items.GRAVEL, MADE));
        var saved = ((BlockEntity) made).saveWithFullMetadata(level.registryAccess());
        level.removeBlockEntity(at);
        level.setBlockEntity(BlockEntity.loadStatic(at, level.getBlockState(at), saved, level.registryAccess()));
        Container machine = (Container) level.getBlockEntity(at);
        check(helper, machine != made && machine.countItem(Items.GRAVEL) == MADE, "loaded anew with what it had made: " + machine);
        return machine;
    }

    /** A pipe that comes round two seconds after the machine is loaded: the machine may run before it does. */
    private static void loaded(GameTestHelper helper, String id, int slot) {
        load(helper, id, slot);
        int[] got = {0};
        int[] tick = {0};
        helper.onEachTick(() -> {
            if (++tick[0] > 40 && tick[0] % 10 == 0) {
                got[0] += draw(helper, AT, false);
            }
        });
        helper.succeedWhen(() -> check(helper, got[0] == MADE && lying(helper, Items.GRAVEL) == 0,
                "all drawn: " + got[0] + ", " + lying(helper, Items.GRAVEL) + " lying"));
    }

    /** One that looks for room first: it drew one, and has room for no more as the world is left and for fifteen seconds after; then it has. */
    private static void loadedJammed(GameTestHelper helper, String id) {
        Container made = machine(helper, id);
        int[] got = {0};
        made.setItem(1, new ItemStack(Items.GRAVEL, 1));
        drawWhatFits(helper, got, 1);
        check(helper, got[0] == 1, "one is drawn");
        Container machine = loadAnew(helper, helper.getLevel(), helper.absolutePos(AT), made, 1);
        int[] tick = {0};
        helper.onEachTick(() -> {
            if (++tick[0] % 20 == 0) {
                drawWhatFits(helper, got, tick[0] < 320 ? 0 : MADE + 1);
            }
        });
        helper.startSequence().thenExecuteAfter(310, () -> check(helper, machine.countItem(Items.GRAVEL) == MADE && lying(helper, Items.GRAVEL) == 0,
                        "it waits for the pipe: " + machine.countItem(Items.GRAVEL) + ", " + lying(helper, Items.GRAVEL) + " lying"))
                .thenWaitUntil(() -> check(helper, got[0] == MADE + 1, "then it is drawn: " + got[0])).thenSucceed();
    }

    /** No pipe at all: what waited falls five seconds after loading, and what is made after that at once. */
    private static void loadedAlone(GameTestHelper helper, String id) {
        Container machine = load(helper, id, 1);
        helper.startSequence().thenExecuteAfter(125, () -> {
            check(helper, lying(helper, Items.GRAVEL) == MADE && machine.isEmpty(), "it falls: " + lying(helper, Items.GRAVEL));
            machine.setItem(1, new ItemStack(Items.GRAVEL, MADE));
        }).thenExecuteAfter(12, () -> check(helper, lying(helper, Items.GRAVEL) == 2 * MADE, "the next at once: " + lying(helper, Items.GRAVEL))).thenSucceed();
    }

    /** One that puts in and looks as it does is not taken for the pipe that what was read in waited for. */
    private static void loadedFilled(GameTestHelper helper) {
        Container machine = load(helper, "crusher", CrusherBlockEntity.OUTPUT);
        helper.onEachTick(() -> {
            var items = Foreign.items(helper, AT, Direction.EAST);
            items.getStackInSlot(CrusherBlockEntity.OUTPUT);
            items.insertItem(CrusherBlockEntity.INPUT, new ItemStack(Items.COBBLESTONE), true);
        });
        helper.startSequence().thenExecuteAfter(125, () -> check(helper, lying(helper, Items.GRAVEL) == MADE && machine.isEmpty(),
                "it falls: " + lying(helper, Items.GRAVEL))).thenSucceed();
    }

    /**
     * Machine and pipe stood still, as both do in a chunk too far from every player to run, and go on, the machine first: a
     * machine stopped by redstone tries nothing either. What waited for the pipe, which has nowhere to put it, waits on.
     */
    private static void stoodStill(GameTestHelper helper) {
        CrusherBlockEntity crusher = (CrusherBlockEntity) machine(helper, "crusher");
        int[] got = {0};
        int[] tick = {0};
        helper.onEachTick(() -> {
            if (++tick[0] % 10 == 0 && (tick[0] < 100 || tick[0] > 330)) {
                Foreign.items(helper, AT, Direction.EAST).extractItem(CrusherBlockEntity.OUTPUT, 64, true);
            }
        });
        helper.startSequence().thenExecuteAfter(30, () -> crusher.setItem(CrusherBlockEntity.OUTPUT, new ItemStack(Items.GRAVEL, MADE)))
                .thenExecuteAfter(60, () -> crusher.setRedstoneMode(RedstoneMode.NEVER))
                .thenExecuteAfter(200, () -> crusher.setRedstoneMode(RedstoneMode.ALWAYS))
                .thenExecuteAfter(150, () -> check(helper, crusher.getItem(CrusherBlockEntity.OUTPUT).getCount() == MADE && lying(helper, Items.GRAVEL) == 0,
                        "it waits on: " + crusher.getItem(CrusherBlockEntity.OUTPUT) + ", " + lying(helper, Items.GRAVEL) + " lying")).thenSucceed();
    }

    /**
     * A machine in a chunk by itself, far from every test: loaded all the time, and running only while that is asked for,
     * as one between the simulation distance and the render distance is loaded and does not run.
     */
    private static final class FarOff {
        private static final TicketType<ChunkPos> LOADED = TicketType.create("nookworks:outlet_far", java.util.Comparator.comparingLong(ChunkPos::toLong));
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
            this.chunk = new ChunkPos(first.x + 8 * made++, first.z);
            this.level.getChunkSource().addRegionTicket(LOADED, this.chunk, 0, this.chunk);
            this.level.getChunk(this.chunk.x, this.chunk.z);
            this.at = new BlockPos((this.chunk.x << 4) + 8, this.level.getMaxBuildHeight() - 40, (this.chunk.z << 4) + 8);
            this.level.setBlockAndUpdate(this.at.below(6), Blocks.STONE.defaultBlockState());
            this.level.setBlockAndUpdate(this.at, net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(dev.nookworks.Nookworks.id(id)).defaultBlockState());
            this.machine = (Container) this.level.getBlockEntity(this.at);
        }

        void run(boolean runs) {
            this.level.setChunkForced(this.chunk.x, this.chunk.z, runs);
            if (runs) {
                NookworksGameTests.loadChunks(this.level, this.chunk.x, this.chunk.z, 2); // it runs only with those round it loaded
            }
        }

        void checkRuns(GameTestHelper helper, boolean runs) {
            check(helper, this.level.shouldTickBlocksAt(this.chunk.toLong()) == runs, "the far chunk " + (runs ? "runs" : "stands still"));
        }

        int lying(Item item) {
            return ForeignOutletTests.lying(this.level, this.at, item);
        }

        /** One thing out of its east side, the first there is, as a pipe that asks of every slot in turn draws it. */
        void draw(GameTestHelper helper, int[] gravel, int[] flint) {
            var items = Foreign.items(helper, helper.relativePos(this.at), Direction.EAST);
            for (int slot = 0; slot < items.getSlots(); slot++) {
                if (!items.extractItem(slot, 1, true).isEmpty()) {
                    (items.extractItem(slot, 1, false).is(Items.FLINT) ? flint : gravel)[0]++;
                    return;
                }
            }
        }

        void done() {
            this.run(false);
            this.level.removeBlock(this.at, false);
            this.level.getEntities(EntityType.ITEM, new AABB(this.at).inflate(4, 8, 4), e -> true).forEach(ItemEntity::discard);
            this.level.getChunkSource().removeRegionTicket(LOADED, this.chunk, 0, this.chunk);
        }
    }

    /** Loaded ten seconds before it runs, with its player too far off; the pipe comes round two seconds after it starts. */
    private static void loadedFarOff(GameTestHelper helper, String id) {
        FarOff far = new FarOff(helper, id);
        Container machine = loadAnew(helper, far.level, far.at, far.machine, 1);
        int[] got = {0};
        boolean[] on = {false};
        int[] tick = {0};
        helper.onEachTick(() -> {
            if (++tick[0] % 10 == 0 && on[0]) {
                far.draw(helper, got, got);
            }
        });
        helper.startSequence().thenExecuteAfter(200, () -> {
            far.checkRuns(helper, false);
            check(helper, machine.countItem(Items.GRAVEL) == MADE && !((BlockEntity) machine).isRemoved(), "it stands there with what it made");
            far.run(true);
        }).thenWaitUntil(() -> far.checkRuns(helper, true)).thenExecuteAfter(40, () -> on[0] = true)
                .thenWaitUntil(() -> check(helper, got[0] == MADE && far.lying(Items.GRAVEL) == 0, "all drawn: " + got[0] + ", " + far.lying(Items.GRAVEL) + " lying"))
                .thenExecute(far::done).thenSucceed();
    }

    /**
     * A pipe at the first of two things a Sifter found, the second waiting its turn, as the Sifter and the pipe stop for
     * ten seconds: their player gone too far off, and back. The pipe comes round two seconds after the Sifter.
     */
    private static void stoodStillFarOff(GameTestHelper helper) {
        FarOff far = new FarOff(helper, "sifter");
        int[] gravel = {0};
        int[] flint = {0};
        boolean[] on = {false};
        int[] tick = {0};
        helper.onEachTick(() -> {
            if (++tick[0] % 10 == 0 && on[0]) {
                far.draw(helper, gravel, flint);
            }
        });
        far.run(true);
        helper.startSequence().thenWaitUntil(() -> far.checkRuns(helper, true)).thenExecute(() -> on[0] = true)
                .thenExecuteAfter(21, () -> far.machine.setItem(1, new ItemStack(Items.GRAVEL, 20)))
                .thenExecuteAfter(31, () -> far.machine.setItem(2, new ItemStack(Items.FLINT, MADE))).thenExecuteAfter(50, () -> {
                    check(helper, far.machine.countItem(Items.FLINT) == MADE && far.machine.countItem(Items.GRAVEL) > 0,
                            "the flint waits its turn: " + far.machine.countItem(Items.FLINT) + ", " + far.machine.countItem(Items.GRAVEL) + " gravel before it");
                    on[0] = false;
                    far.run(false);
                }).thenWaitUntil(() -> far.checkRuns(helper, false)).thenExecuteAfter(200, () -> {
                    far.checkRuns(helper, false);
                    check(helper, far.machine.countItem(Items.FLINT) == MADE, "it waits still: " + far.machine.countItem(Items.FLINT));
                    far.run(true);
                }).thenWaitUntil(() -> far.checkRuns(helper, true)).thenExecuteAfter(40, () -> on[0] = true)
                .thenWaitUntil(() -> check(helper, flint[0] == MADE && gravel[0] == 20, "both drawn: " + flint[0] + " and " + gravel[0] + ", "
                        + far.lying(Items.FLINT) + " and " + far.lying(Items.GRAVEL) + " lying")).thenExecute(far::done).thenSucceed();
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
        int[] tick = {0};
        helper.onEachTick(() -> {
            if (++tick[0] % 5 == 0) {
                Foreign.items(helper, AT, null).getStackInSlot(CrusherBlockEntity.OUTPUT);
            }
        });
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

    /** A pipe that looks first and wants one kind alone has that one, though others fell before it. */
    private static void wantsOneOfMany(GameTestHelper helper, @Nullable Direction side) {
        Container crusher = machine(helper, "crusher");
        ItemStack wanted = itsOwn("wanted");
        int[] got = {0};
        int[] tick = {0};
        helper.onEachTick(() -> {
            if (++tick[0] % 20 == 0) {
                var items = Foreign.items(helper, AT, side);
                for (int slot = 0; slot < items.getSlots(); slot++) {
                    if (ItemStack.isSameItemSameComponents(items.getStackInSlot(slot), wanted)) {
                        got[0] += items.extractItem(slot, 1, false).getCount();
                    }
                }
            }
        });
        helper.startSequence().thenExecuteAfter(41, () -> crusher.setItem(CrusherBlockEntity.OUTPUT, itsOwn("first")))
                .thenExecuteAfter(90, () -> crusher.setItem(CrusherBlockEntity.OUTPUT, itsOwn("second")))
                .thenExecuteAfter(90, () -> {
                    check(helper, lying(helper, Items.GRAVEL) == 2 * MADE, "what it does not want falls: " + lying(helper, Items.GRAVEL));
                    crusher.setItem(CrusherBlockEntity.OUTPUT, wanted.copy());
                }).thenWaitUntil(() -> {
                    check(helper, lying(helper, Items.GRAVEL) == 2 * MADE, "and nothing more: " + lying(helper, Items.GRAVEL));
                    check(helper, got[0] == MADE, "what it wants is drawn: " + got[0]);
                }).thenSucceed();
    }

    private static void putsIn(GameTestHelper helper) {
        Container crusher = machine(helper, "crusher");
        helper.onEachTick(() -> {
            var items = Foreign.items(helper, AT, Direction.EAST);
            items.getStackInSlot(CrusherBlockEntity.INPUT);
            items.insertItem(CrusherBlockEntity.INPUT, new ItemStack(Items.COBBLESTONE), true);
        });
        helper.startSequence().thenExecuteAfter(10, () -> crusher.setItem(CrusherBlockEntity.OUTPUT, new ItemStack(Items.GRAVEL, MADE)))
                .thenExecuteAfter(12, () -> check(helper, lying(helper, Items.GRAVEL) == MADE, "it falls as ever: " + lying(helper, Items.GRAVEL))).thenSucceed();
    }

    private static void containerBelow(GameTestHelper helper) {
        helper.setBlock(AT.below(), ModBlocks.CRATE.get());
        Container crusher = machine(helper, "crusher");
        helper.onEachTick(() -> Foreign.items(helper, AT, Direction.EAST).extractItem(CrusherBlockEntity.OUTPUT, 64, true));
        Container crate = (Container) helper.getLevel().getBlockEntity(helper.absolutePos(AT.below()));
        helper.startSequence().thenExecuteAfter(10, () -> crusher.setItem(CrusherBlockEntity.OUTPUT, new ItemStack(Items.GRAVEL, MADE)))
                .thenWaitUntil(() -> check(helper, crate.countItem(Items.GRAVEL) == MADE && lying(helper, Items.GRAVEL) == 0,
                        "into the crate under it: " + crate.countItem(Items.GRAVEL))).thenSucceed();
    }

    /** A pipe that comes by every five seconds, less often than the Crusher has one done: it piles what it makes and works on. */
    private static void worksOn(GameTestHelper helper) {
        CrusherBlockEntity crusher = (CrusherBlockEntity) machine(helper, "crusher");
        int[] got = {0};
        int[] tick = {0};
        helper.onEachTick(() -> {
            if (++tick[0] % 90 == 0) {
                got[0] += Foreign.items(helper, AT, Direction.EAST).extractItem(CrusherBlockEntity.OUTPUT, 64, false).getCount();
            }
        });
        helper.startSequence().thenExecuteAfter(95, () -> {
            crusher.energy().set((int) crusher.energy().getCapacityAsLong());
            crusher.setItem(CrusherBlockEntity.INPUT, new ItemStack(Items.COBBLESTONE, 8));
        }).thenExecuteAfter(8 * 60 + 100, () -> check(helper, got[0] == 8 && lying(helper, Items.GRAVEL) == 0,
                "eight made in eight's time, all drawn: " + got[0] + ", " + lying(helper, Items.GRAVEL) + " lying, " + crusher.getItem(CrusherBlockEntity.INPUT) + " left"))
                .thenSucceed();
    }
}

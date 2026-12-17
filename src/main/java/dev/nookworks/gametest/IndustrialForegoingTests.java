package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import java.util.ArrayList;
import java.util.List;

import dev.nookworks.crop.CornBlock;
import dev.nookworks.crop.RiceBlock;
import dev.nookworks.crop.RicePaniclesBlock;
import dev.nookworks.experience.ExperienceFluids;
import dev.nookworks.experience.ExperienceTankBlockEntity;
import dev.nookworks.gametest.OtherModPipesTests.Kind;
import dev.nookworks.machine.CrusherBlockEntity;
import dev.nookworks.machine.GeneratorBlockEntity;
import dev.nookworks.oil.OilFluids;
import dev.nookworks.port.test.GameTestHelper;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModCrops;
import dev.nookworks.registry.ModKitchen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Industrial Foregoing on our blocks and crops, with the real mod (the owner asked whether the two get on, 2026-12-16):
 * its farm machines sow, feed and gather our crops; its Block Breaker and Fluid Collector take our blocks and liquids
 * out of the world, nothing lost and nothing made; power goes both ways through our cable; its essence is liquid
 * experience to ours. Its Transporters run through every test of {@link OtherModPipesTests} besides ({@link #pipe}).
 * A machine of its is given power and its {@code work()} called, once a place it points at; that it runs by itself on
 * our cable has a test of its own. By registry id and reflection, as the other mods' tests are.
 */
final class IndustrialForegoingTests {
    private IndustrialForegoingTests() {}

    private static final String MOD = "industrialforegoing";
    private static final BlockPos MACHINE = new BlockPos(3, 1, 3);

    static boolean loaded() {
        return Foreign.loaded(MOD);
    }

    static void register() {
        if (!loaded()) {
            return;
        }
        for (String seed : SEEDS) { // (by name: nothing is registered yet)
            NookworksGameTests.test("xmod_if_sower_plants_" + seed, 40, h -> sown(h, Foreign.item("nookworks:" + seed)));
            NookworksGameTests.test("xmod_if_sower_wastes_no_" + seed + "_on_dry_farmland", 40,
                    h -> sownDry(h, Foreign.item("nookworks:" + seed), farmland()));
            NookworksGameTests.test("xmod_if_sower_wastes_no_" + seed + "_on_dirt", 40,
                    h -> sownDry(h, Foreign.item("nookworks:" + seed), Blocks.DIRT.defaultBlockState()));
        }
        NookworksGameTests.test("xmod_if_every_seed_of_ours_is_tried", 20, IndustrialForegoingTests::everySeed);
        NookworksGameTests.test("xmod_if_gatherer_takes_ripe_onions", 20, IndustrialForegoingTests::gathersOnions);
        NookworksGameTests.test("xmod_if_gatherer_takes_ripe_corn", 20, h -> gathersCorn(h, false));
        NookworksGameTests.test("xmod_if_gatherer_takes_ripe_corn_by_its_top", 20, h -> gathersCorn(h, true));
        NookworksGameTests.test("xmod_if_gatherer_takes_ripe_rice_and_leaves_the_plant", 20, h -> gathersRice(h, false));
        NookworksGameTests.test("xmod_if_gatherer_takes_ripe_rice_by_its_panicles", 20, h -> gathersRice(h, true));
        NookworksGameTests.test("xmod_if_gatherer_with_ether_plants_no_rice_in_the_air", 20, IndustrialForegoingTests::gathersRiceWithEther);
        NookworksGameTests.test("xmod_if_gatherer_leaves_unripe_corn_and_rice", 20, IndustrialForegoingTests::leavesUnripe);
        NookworksGameTests.test("xmod_if_fertilizer_grows_corn", 20, IndustrialForegoingTests::fertilizes);
        NookworksGameTests.test("xmod_if_hydroponic_bed_grows_and_gathers_onions", 20, h -> bed(h, ModKitchen.ONION.get(), ModKitchen.ONION.get()));
        NookworksGameTests.test("xmod_if_hydroponic_bed_grows_and_gathers_corn", 20, h -> bed(h, ModKitchen.CORN_KERNELS.get(), ModKitchen.CORN.get()));
        NookworksGameTests.test("xmod_if_hydroponic_bed_bears_rice", 20, IndustrialForegoingTests::riceBed);
        NookworksGameTests.test("xmod_if_breaker_takes_a_store_and_what_is_in_it", 60, IndustrialForegoingTests::breaks);
        NookworksGameTests.test("xmod_if_breaker_takes_a_two_block_machine_once", 60, IndustrialForegoingTests::breaksTwoBlocks);
        NookworksGameTests.test("xmod_if_collector_takes_our_liquids_by_the_bucket", 20, IndustrialForegoingTests::collects);
        NookworksGameTests.test("xmod_if_machine_runs_on_our_cable", 400, IndustrialForegoingTests::runsOnOurCable);
        NookworksGameTests.test("xmod_if_our_generator_fills_its_machine_to_the_fe", 200, IndustrialForegoingTests::generatorToTheirs);
        NookworksGameTests.test("xmod_if_its_generator_feeds_our_cable", 200, IndustrialForegoingTests::theirGenerator);
        NookworksGameTests.test("xmod_if_mob_crushers_essence_joins_ours", 200, IndustrialForegoingTests::essenceIntoOurs);
        NookworksGameTests.test("xmod_if_enchantment_applicator_draws_on_our_tank", 400, IndustrialForegoingTests::applicator);
        NookworksGameTests.test("xmod_if_infinity_tools_set_off_no_felling_or_vein", 20, IndustrialForegoingTests::infinityTools);
    }

    // ---- its Transporters, as a pipe of the shared tests ----

    /**
     * A Transporter is one block: what is drawn at one face goes out at another. The shared tests' line of three pieces
     * is two of them with a chest (or a tank) between, so what is on its way is what stands in that.
     */
    static Kind pipe(String what) {
        boolean items = what.equals("items");
        return new Kind("if", what, (helper, pos) -> helper.setBlock(pos, !middle(pos) ? Foreign.block(MOD + ":transporter")
                : items ? Blocks.CHEST : OtherModPipesTests.foreignTank()),
                (helper, pos, side) -> through(helper, pos, what, side, side.getOpposite()),
                (helper, pos, side) -> through(helper, pos, what, side.getOpposite(), side));
    }

    /** The middle piece of the shared tests' lines, the level one and the one coming down on a sorter. */
    private static boolean middle(BlockPos pos) {
        return pos.equals(OtherModPipesTests.LINE.get(1)) || pos.equals(new BlockPos(3, 3, 3));
    }

    /** A Transporter set to draw from {@code from} and put out at {@code to}, as its items and its screen set it. */
    static void through(GameTestHelper helper, BlockPos pos, String what, Direction from, Direction to) {
        BlockEntity transporter = Foreign.be(helper, pos);
        Object factory = field(Foreign.item(MOD + ":" + (what.equals("items") ? "item" : "fluid") + "_transporter_type"), "factory");
        Foreign.call(transporter, "addUpgrade", from, factory);
        Foreign.call(transporter, "addUpgrade", to, factory);
        Object out = ((java.util.Map<?, ?>) Foreign.call(transporter, "getTransporterTypeMap")).get(to);
        Foreign.call(out, "toggleAction"); // (both begin as drawing)
    }

    private static Object field(Object of, String name) {
        for (Class<?> c = of.getClass(); c != null; c = c.getSuperclass()) {
            try {
                var field = c.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(of);
            } catch (NoSuchFieldException e) {
                continue;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(of.getClass() + "." + name, e);
            }
        }
        throw new IllegalStateException("no field " + of.getClass() + "." + name);
    }

    // ---- its machines ----

    private static BlockEntity machine(GameTestHelper helper, BlockPos pos, String id) {
        BlockState state = Foreign.block(MOD + ":" + id).defaultBlockState();
        for (var property : state.getProperties()) { // facing north, so a machine that works behind itself works to the south
            if (property instanceof DirectionProperty facing && facing.getPossibleValues().contains(Direction.NORTH)) {
                state = state.setValue(facing, Direction.NORTH);
            }
        }
        helper.setBlock(pos, state);
        BlockEntity machine = Foreign.be(helper, pos);
        Object energy = Foreign.call(machine, "getEnergyStorage");
        Foreign.call(energy, "setEnergyStored", Foreign.call(energy, "getMaxEnergyStored"));
        return machine;
    }

    /** The place the machine works on next, in the test's own count. */
    private static BlockPos pointed(GameTestHelper helper, BlockEntity machine) {
        return helper.relativePos((BlockPos) Foreign.call(machine, "getPointedBlockPos"));
    }

    private static void put(GameTestHelper helper, BlockPos pos, ItemStack stack) {
        ItemStack left = stack.copy();
        for (Direction side : Direction.values()) {
            IItemHandler handler = Foreign.items(helper, pos, side);
            for (int i = 0; handler != null && i < handler.getSlots() && !left.isEmpty(); i++) {
                left = handler.insertItem(i, left, false);
            }
        }
        check(helper, left.isEmpty(), helper.getBlockState(pos).getBlock() + " took " + stack + ": " + left + " left over");
    }

    /** How many of {@code item} the machine holds (its handlers on the six sides are one store seen six times) or let fall. */
    private static int inOrBy(GameTestHelper helper, BlockPos pos, Item item) {
        int most = 0;
        for (Direction side : Direction.values()) {
            IItemHandler handler = Foreign.items(helper, pos, side);
            int total = 0;
            for (int i = 0; handler != null && i < handler.getSlots(); i++) {
                total += handler.getStackInSlot(i).is(item) ? handler.getStackInSlot(i).getCount() : 0;
            }
            most = Math.max(most, total);
        }
        return most + OtherModPipesTests.loose(helper, item);
    }

    /** {@code stack} set down on top of the block at {@code floor}, as a player sets it. */
    private static void setDown(GameTestHelper helper, ItemStack stack, BlockPos floor) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos abs = helper.absolutePos(floor);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(abs).add(0, 0.5, 0), Direction.UP, abs, false)));
    }

    private static void clear(GameTestHelper helper) {
        AABB round = new AABB(helper.absolutePos(MACHINE)).inflate(8);
        for (BlockPos pos : BlockPos.betweenClosed(MACHINE.offset(-2, 0, -2), MACHINE.offset(2, 3, 2))) {
            helper.getLevel().removeBlockEntity(helper.absolutePos(pos));
            helper.getLevel().setBlock(helper.absolutePos(pos), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        helper.getLevel().getEntities(EntityType.ITEM, round, e -> true).forEach(ItemEntity::discard);
    }

    // ---- farming ----

    /** Our items that plant a bush-like plant, which the Plant Sower takes. */
    private static final List<String> SEEDS = List.of("brown_rice", "corn_kernels", "end_seed", "onion", "rare_seed", "sunflower_seeds");

    private static void everySeed(GameTestHelper helper) {
        List<String> seeds = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            var id = BuiltInRegistries.ITEM.getKey(item);
            if (id.getNamespace().equals("nookworks") && item instanceof BlockItem planted && planted.getBlock() instanceof BushBlock) {
                seeds.add(id.getPath());
            }
        }
        check(helper, seeds.stream().sorted().toList().equals(SEEDS), "the seeds of ours: " + seeds);
        helper.succeed();
    }

    private static BlockState farmland() {
        return Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7);
    }

    private static BlockState ripeOnions() {
        CropBlock onions = ModKitchen.ONION_CROP.get();
        return onions.getStateForAge(onions.getMaxAge());
    }

    /** {@code state} as it stands in a field grown up, no neighbour asked about it. */
    private static void stand(GameTestHelper helper, BlockPos pos, BlockState state) {
        helper.getLevel().setBlock(helper.absolutePos(pos), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /** Where {@code seed} grows, it is planted and stays: rice in a flooded field, the rest on tilled soil. */
    private static void sown(GameTestHelper helper, Item seed) {
        BlockEntity sower = machine(helper, MACHINE, "plant_sower");
        BlockPos at = pointed(helper, sower);
        Block plant = ((BlockItem) seed).getBlock();
        boolean rice = plant instanceof RiceBlock;
        helper.setBlock(at.below(), rice ? Blocks.DIRT.defaultBlockState() : farmland());
        if (rice) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                helper.setBlock(at.relative(side), Blocks.STONE);
            }
            helper.setBlock(at, Blocks.WATER);
        }
        put(helper, MACHINE, new ItemStack(seed, 2));
        Foreign.call(sower, "work");
        BlockState first = helper.getBlockState(at);
        helper.runAfterDelay(10, () -> {
            int left = inOrBy(helper, MACHINE, seed);
            boolean there = helper.getBlockState(at).is(plant);
            check(helper, left == (there ? 1 : 2), seed + ": placed " + first + ", now " + helper.getBlockState(at) + ", " + left + " of 2 left");
            check(helper, there, seed + " is planted and stays: " + helper.getBlockState(at));
            helper.succeed();
        });
    }

    /** On soil with no water over it nothing is lost: planted, or kept; and no water comes of it. */
    private static void sownDry(GameTestHelper helper, Item seed, BlockState soil) {
        BlockEntity sower = machine(helper, MACHINE, "plant_sower");
        BlockPos at = pointed(helper, sower);
        Block plant = ((BlockItem) seed).getBlock();
        helper.setBlock(at.below(), soil);
        put(helper, MACHINE, new ItemStack(seed, 2));
        Foreign.call(sower, "work");
        BlockState first = helper.getBlockState(at);
        helper.runAfterDelay(10, () -> {
            BlockState now = helper.getBlockState(at);
            int left = inOrBy(helper, MACHINE, seed);
            check(helper, left == (now.is(plant) ? 1 : 2), seed + ": placed " + first + ", now " + now + ", " + left + " of 2 left");
            check(helper, now.getFluidState().isEmpty() && first.getFluidState().isEmpty(),
                    seed + ": no water out of a dry field: placed " + first + ", now " + now);
            helper.succeed();
        });
    }

    private static void gathersOnions(GameTestHelper helper) {
        BlockEntity gatherer = machine(helper, MACHINE, "plant_gatherer");
        BlockPos at = pointed(helper, gatherer);
        helper.setBlock(at.below(), farmland());
        stand(helper, at, ripeOnions());
        Foreign.call(gatherer, "work");
        int got = inOrBy(helper, MACHINE, ModKitchen.ONION.get());
        check(helper, got >= 1 && helper.getBlockState(at).isAir(), "ripe onions gathered: " + got + ", " + helper.getBlockState(at));
        helper.succeed();
    }

    /** Ripe corn, pointed at by its foot or its top: two to four ears, and both its blocks gone. */
    private static void gathersCorn(GameTestHelper helper, boolean top) {
        BlockPos machine = top ? MACHINE.above() : MACHINE;
        BlockEntity gatherer = machine(helper, machine, "plant_gatherer");
        BlockPos at = pointed(helper, gatherer);
        BlockPos foot = top ? at.below() : at;
        helper.setBlock(foot.below(), farmland());
        BlockState ripe = ModKitchen.CORN_CROP.get().defaultBlockState().setValue(CornBlock.AGE, CornBlock.MAX_AGE);
        stand(helper, foot, ripe);
        stand(helper, foot.above(), ripe.setValue(CornBlock.HALF, DoubleBlockHalf.UPPER));
        Foreign.call(gatherer, "work");
        int got = inOrBy(helper, machine, ModKitchen.CORN.get());
        check(helper, got >= 2 && got <= 4, "ripe corn gathered: " + got + " ears");
        check(helper, helper.getBlockState(foot).isAir() && helper.getBlockState(foot.above()).isAir(), "the whole plant is gone: "
                + helper.getBlockState(foot) + ", " + helper.getBlockState(foot.above()));
        helper.succeed();
    }

    /** Ripe rice, pointed at by the plant in its water or the panicles over it: two to four grains, the plant left to head up again. */
    private static void gathersRice(GameTestHelper helper, boolean panicles) {
        BlockPos machine = panicles ? MACHINE.above() : MACHINE;
        BlockEntity gatherer = machine(helper, machine, "plant_gatherer");
        BlockPos at = pointed(helper, gatherer);
        BlockPos foot = panicles ? at.below() : at;
        rice(helper, foot, RicePaniclesBlock.MAX_AGE);
        Foreign.call(gatherer, "work");
        int got = inOrBy(helper, machine, ModCrops.BROWN_RICE.get());
        check(helper, got >= 2 && got <= 4, "ripe rice gathered: " + got + " grains");
        BlockState above = helper.getBlockState(foot.above());
        check(helper, helper.getBlockState(foot).is(ModCrops.RICE_CROP.get()) && (above.isAir() || above.is(ModCrops.RICE_PANICLES.get())
                && above.getValue(RicePaniclesBlock.AGE) == 0), "the plant stays, its heads cut: " + helper.getBlockState(foot) + ", " + above);
        helper.succeed();
    }

    /** With ether in it the Gatherer sows again where it emptied a cell: over a paddy that would be rice, and water, in the air. */
    private static void gathersRiceWithEther(GameTestHelper helper) {
        BlockPos machine = MACHINE.above();
        BlockEntity gatherer = machine(helper, machine, "plant_gatherer");
        BlockPos at = pointed(helper, gatherer);
        rice(helper, at.below(), RicePaniclesBlock.MAX_AGE);
        Foreign.call(field(gatherer, "etherBar"), "setProgress", 10);
        Foreign.call(gatherer, "work");
        int got = inOrBy(helper, machine, ModCrops.BROWN_RICE.get());
        BlockState over = helper.getBlockState(at);
        check(helper, got >= 2 && got <= 4 && over.getFluidState().isEmpty() && !over.is(ModCrops.RICE_CROP.get())
                && helper.getBlockState(at.below()).is(ModCrops.RICE_CROP.get()), got + " grains; over the plant: " + over);
        helper.succeed();
    }

    private static void rice(GameTestHelper helper, BlockPos foot, int age) {
        helper.setBlock(foot.below(), Blocks.DIRT);
        stand(helper, foot, ModCrops.RICE_CROP.get().defaultBlockState().setValue(RiceBlock.AGE, RiceBlock.MAX_AGE));
        stand(helper, foot.above(), ModCrops.RICE_PANICLES.get().defaultBlockState().setValue(RicePaniclesBlock.AGE, age));
    }

    private static void leavesUnripe(GameTestHelper helper) {
        BlockEntity gatherer = machine(helper, MACHINE, "plant_gatherer");
        BlockPos at = pointed(helper, gatherer);
        helper.setBlock(at.below(), farmland());
        stand(helper, at, ModKitchen.CORN_CROP.get().defaultBlockState().setValue(CornBlock.AGE, 2));
        Foreign.call(gatherer, "work");
        check(helper, helper.getBlockState(at).is(ModKitchen.CORN_CROP.get()), "young corn is left: " + helper.getBlockState(at));
        helper.setBlock(at, Blocks.AIR);
        BlockPos next = pointed(helper, gatherer);
        rice(helper, next, RicePaniclesBlock.MAX_AGE - 1);
        Foreign.call(gatherer, "work");
        BlockState heads = helper.getBlockState(next.above());
        check(helper, heads.is(ModCrops.RICE_PANICLES.get()) && heads.getValue(RicePaniclesBlock.AGE) == RicePaniclesBlock.MAX_AGE - 1,
                "unripe rice is left: " + heads);
        helper.succeed();
    }

    private static void fertilizes(GameTestHelper helper) {
        BlockEntity fertilizer = machine(helper, MACHINE, "plant_fertilizer");
        put(helper, MACHINE, new ItemStack(Items.BONE_MEAL, 16));
        BlockPos at = pointed(helper, fertilizer);
        helper.setBlock(at.below(), farmland());
        stand(helper, at, ModKitchen.CORN_CROP.get().defaultBlockState());
        for (int i = 0; i < CornBlock.MAX_AGE; i++) {
            Foreign.call(fertilizer, "work");
        }
        check(helper, helper.getBlockState(at).is(ModKitchen.CORN_CROP.get()) && helper.getBlockState(at).getValue(CornBlock.AGE) == CornBlock.MAX_AGE
                && helper.getBlockState(at.above()).is(ModKitchen.CORN_CROP.get()), "corn fed to its full height: " + helper.getBlockState(at) + ", "
                + helper.getBlockState(at.above()));
        helper.succeed();
    }

    /** A crop of ours set by hand on its Hydroponic Bed stands there, grows with its water and ether and is gathered into it. */
    private static void bed(GameTestHelper helper, Item seed, Item crop) {
        BlockEntity bed = machine(helper, MACHINE, "hydroponic_bed");
        setDown(helper, new ItemStack(seed), MACHINE);
        BlockPos at = MACHINE.above();
        Block plant = ((BlockItem) seed).getBlock();
        check(helper, helper.getBlockState(at).is(plant), seed + " on the bed: " + helper.getBlockState(at));
        Object energy = Foreign.call(bed, "getEnergyStorage");
        int worked = 0;
        for (; worked < 4_000 && inOrBy(helper, MACHINE, crop) == 0; worked++) {
            Foreign.call(energy, "setEnergyStored", Foreign.call(energy, "getMaxEnergyStored"));
            Foreign.call(field(bed, "water"), "fillForced", new FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1_000),
                    IFluidHandler.FluidAction.EXECUTE);
            // (without ether it grows them and leaves a crop that takes bone meal for a Plant Gatherer, as it does wheat)
            Foreign.call(field(bed, "etherBuffer"), "setProgress", worked < 100 ? 0 : 10);
            Foreign.call(bed, "work");
        }
        int got = inOrBy(helper, MACHINE, crop);
        check(helper, got >= 1 && got <= 6, "after " + worked + " workings " + got + " of " + crop + "; on the bed: " + helper.getBlockState(at));
        helper.succeed();
    }

    /** Rice in its water over a Hydroponic Bed, as it comes to stand there: kept, its grains gathered, its plant left. */
    private static void riceBed(GameTestHelper helper) {
        BlockEntity bed = machine(helper, MACHINE, "hydroponic_bed");
        BlockPos at = MACHINE.above();
        stand(helper, at, ModCrops.RICE_CROP.get().defaultBlockState().setValue(RiceBlock.AGE, RiceBlock.MAX_AGE));
        stand(helper, at.above(), ModCrops.RICE_PANICLES.get().defaultBlockState().setValue(RicePaniclesBlock.AGE, RicePaniclesBlock.MAX_AGE));
        Foreign.call(field(bed, "water"), "fillForced", new FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1_000),
                IFluidHandler.FluidAction.EXECUTE);
        Foreign.call(field(bed, "etherBuffer"), "setProgress", 10);
        Foreign.call(bed, "work");
        int got = inOrBy(helper, MACHINE, ModCrops.BROWN_RICE.get());
        check(helper, got >= 2 && got <= 4 && helper.getBlockState(at).is(ModCrops.RICE_CROP.get())
                && helper.getBlockState(at.above()).is(ModCrops.RICE_PANICLES.get()), got + " grains; " + helper.getBlockState(at) + ", "
                + helper.getBlockState(at.above()));
        helper.succeed();
    }

    // ---- its Block Breaker and Fluid Collector ----

    /** Each of our stores with sixty-four cobblestones in it, taken by the Block Breaker: the block once, the stones all there. */
    private static void breaks(GameTestHelper helper) {
        List<Block> stores = new ArrayList<>(List.of(ModBlocks.CRATE.get(), ModBlocks.MAGNET_CHEST.get(), ModBlocks.CRUSHER.get()));
        OtherModPipesTests.barrels().forEach(barrel -> stores.add(barrel.get()));
        for (Block store : stores) {
            BlockEntity breaker = machine(helper, MACHINE, "block_breaker");
            BlockPos at = pointed(helper, breaker);
            helper.setBlock(at, store);
            put(helper, at, new ItemStack(Items.COBBLESTONE, 64));
            Foreign.call(breaker, "work");
            check(helper, helper.getBlockState(at).isAir(), store + " is taken: " + helper.getBlockState(at));
            int blocks = inOrBy(helper, MACHINE, store.asItem());
            check(helper, blocks == 1, store + " itself comes once: " + blocks);
            int lying = inOrBy(helper, MACHINE, Items.COBBLESTONE);
            int inside = inside(helper, store.asItem(), at);
            check(helper, lying + inside == 64, store + ": of its 64 cobblestones " + lying + " came out, " + inside + " are in its item");
            clear(helper);
        }
        helper.succeed();
    }

    /** The cobblestones still in the store's item, found by setting it down again and asking the block. */
    private static int inside(GameTestHelper helper, Item store, BlockPos at) {
        ItemStack found = ItemStack.EMPTY;
        for (Direction side : Direction.values()) {
            IItemHandler handler = Foreign.items(helper, MACHINE, side);
            for (int i = 0; handler != null && i < handler.getSlots(); i++) {
                if (handler.getStackInSlot(i).is(store)) {
                    found = handler.getStackInSlot(i).copy();
                }
            }
        }
        for (ItemEntity item : helper.getLevel().getEntities(EntityType.ITEM, new AABB(helper.absolutePos(at)).inflate(6), e -> e.getItem().is(store))) {
            found = item.getItem().copy();
        }
        check(helper, !found.isEmpty(), "the item of " + store);
        helper.setBlock(at.below(), Blocks.STONE);
        setDown(helper, found, at.below());
        check(helper, helper.getBlockState(at).getBlock().asItem() == store, "set down again: " + helper.getBlockState(at));
        int held = (int) OtherModPipesTests.held(helper, at, Items.COBBLESTONE);
        if (helper.getLevel().getBlockEntity(helper.absolutePos(at)) instanceof Container container) {
            container.clearContent();
        }
        return held;
    }

    /** A two-block machine taken by its foot or its top: gone whole, one item. */
    private static void breaksTwoBlocks(GameTestHelper helper) {
        Block tall = Foreign.block("nookworks:recycler");
        for (boolean top : new boolean[] {false, true}) {
            BlockPos machine = top ? MACHINE.above() : MACHINE;
            BlockEntity breaker = machine(helper, machine, "block_breaker");
            BlockPos at = pointed(helper, breaker);
            BlockPos foot = top ? at.below() : at;
            helper.setBlock(foot.below(), Blocks.STONE);
            setDown(helper, new ItemStack(tall), foot.below());
            check(helper, helper.getBlockState(foot).is(tall) && !helper.getBlockState(foot.above()).isAir(), tall + " set down: "
                    + helper.getBlockState(foot) + ", " + helper.getBlockState(foot.above()));
            Foreign.call(breaker, "work");
            int got = inOrBy(helper, machine, tall.asItem());
            check(helper, helper.getBlockState(foot).isAir() && helper.getBlockState(foot.above()).isAir() && got == 1,
                    tall + " taken by its " + (top ? "top" : "foot") + ": " + got + " of it, left " + helper.getBlockState(foot) + ", "
                            + helper.getBlockState(foot.above()));
            clear(helper);
        }
        helper.succeed();
    }

    private static void collects(GameTestHelper helper) {
        for (Fluid fluid : List.of(ExperienceFluids.SOURCE.get(), OilFluids.SOURCE.get(), OilFluids.BIODIESEL.get(), OilFluids.METHANOL.get())) {
            BlockEntity collector = machine(helper, MACHINE, "fluid_collector");
            BlockPos at = pointed(helper, collector);
            stand(helper, at, fluid.defaultFluidState().createLegacyBlock());
            check(helper, helper.getBlockState(at).getFluidState().isSource(), fluid + " stands there: " + helper.getBlockState(at));
            Foreign.call(collector, "work");
            FluidStack held = (FluidStack) Foreign.call(field(collector, "tank"), "getFluid");
            check(helper, held.getFluid() == fluid && held.getAmount() == 1_000 && helper.getBlockState(at).getFluidState().isEmpty(),
                    "a bucket of " + BuiltInRegistries.FLUID.getKey(fluid) + " taken up: " + held.getAmount() + " of " + held.getFluid() + ", left "
                            + helper.getBlockState(at));
            clear(helper);
        }
        helper.succeed();
    }

    // ---- power ----

    private static int stored(BlockEntity machine) {
        return (int) Foreign.call(Foreign.call(machine, "getEnergyStorage"), "getEnergyStored");
    }

    /** A Creative Generator, two of our cables and a Plant Gatherer by ripe onions: it works by itself. */
    private static void runsOnOurCable(GameTestHelper helper) {
        helper.setBlock(MACHINE, Foreign.block(MOD + ":plant_gatherer"));
        BlockEntity gatherer = Foreign.be(helper, MACHINE);
        BlockPos at = pointed(helper, gatherer);
        helper.setBlock(at.below(), farmland());
        stand(helper, at, ripeOnions());
        helper.setBlock(MACHINE.above(), ModBlocks.ENERGY_CABLE.get());
        helper.setBlock(MACHINE.above(2), ModBlocks.ENERGY_CABLE.get());
        helper.setBlock(MACHINE.above(3), ModBlocks.CREATIVE_GENERATOR.get());
        helper.succeedWhen(() -> check(helper, helper.getBlockState(at).isAir() && inOrBy(helper, MACHINE, ModKitchen.ONION.get()) >= 1,
                "the onions are gathered: " + helper.getBlockState(at) + ", FE " + stored(gatherer)));
    }

    /** A Generator's 8,000 FE through our cable: what its machine holds and what is left are 8,000 together. */
    private static void generatorToTheirs(GameTestHelper helper) {
        helper.setBlock(MACHINE, Foreign.block(MOD + ":block_placer")); // (nothing to place, it spends nothing)
        helper.setBlock(MACHINE.above(), ModBlocks.ENERGY_CABLE.get());
        helper.setBlock(MACHINE.above(2), ModBlocks.GENERATOR.get());
        BlockEntity placer = Foreign.be(helper, MACHINE);
        GeneratorBlockEntity generator = helper.getBlockEntity(MACHINE.above(2), GeneratorBlockEntity.class);
        generator.energy().set(8_000);
        int room = (int) Foreign.call(Foreign.call(placer, "getEnergyStorage"), "getMaxEnergyStored");
        helper.runAfterDelay(120, () -> {
            check(helper, stored(placer) + generator.energyStored() == 8_000 && stored(placer) == Math.min(8_000, room),
                    "of 8000 FE it holds " + stored(placer) + " (room for " + room + "), " + generator.energyStored() + " left");
            helper.succeed();
        });
    }

    private static void theirGenerator(GameTestHelper helper) {
        helper.setBlock(MACHINE, Foreign.block(MOD + ":pitiful_generator"));
        BlockEntity generator = Foreign.be(helper, MACHINE);
        Foreign.call(Foreign.call(generator, "getEnergyStorage"), "setEnergyStored", 1_000);
        helper.setBlock(MACHINE.above(), ModBlocks.ENERGY_CABLE.get());
        helper.setBlock(MACHINE.above(2), ModBlocks.CRUSHER.get());
        CrusherBlockEntity crusher = helper.getBlockEntity(MACHINE.above(2), CrusherBlockEntity.class);
        helper.succeedWhen(() -> check(helper, crusher.energyStored() == 1_000 && stored(generator) == 0,
                "the crusher has " + crusher.energyStored() + " of 1000 FE, " + stored(generator) + " left in theirs"));
    }

    // ---- essence ----

    /** A Mob Crusher's essence, its Transporter beside it, our Experience Tank with ours in it: all of it joins. */
    private static void essenceIntoOurs(GameTestHelper helper) {
        BlockEntity crusher = machine(helper, MACHINE, "mob_crusher");
        Object tank = field(crusher, "tank");
        Foreign.call(tank, "fillForced", new FluidStack(OtherModLiquidsTests.fluid(MOD + ":essence"), 2_000), IFluidHandler.FluidAction.EXECUTE);
        BlockPos ours = MACHINE.above(2);
        helper.setBlock(ours, ModBlocks.EXPERIENCE_TANK.get());
        ExperienceTankBlockEntity experience = helper.getBlockEntity(ours, ExperienceTankBlockEntity.class);
        experience.fill(1_000);
        helper.setBlock(MACHINE.above(), Foreign.block(MOD + ":transporter"));
        through(helper, MACHINE.above(), "fluids", Direction.DOWN, Direction.UP);
        helper.succeedWhen(() -> check(helper, experience.amount() == 3_000 && (int) Foreign.call(tank, "getFluidAmount") == 0,
                "ours holds " + experience.amount() + " of 3000 mB, " + Foreign.call(tank, "getFluidAmount") + " left in the Mob Crusher"));
    }

    /** An Enchantment Applicator under our Experience Tank joins two enchanted swords and takes the levels' worth from the tank. */
    private static void applicator(GameTestHelper helper) {
        BlockEntity applicator = machine(helper, MACHINE, "enchantment_applicator");
        helper.setBlock(MACHINE.above(), ModBlocks.EXPERIENCE_TANK.get());
        ExperienceTankBlockEntity experience = helper.getBlockEntity(MACHINE.above(), ExperienceTankBlockEntity.class);
        experience.fill(10_000);
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        sword.enchant(helper.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS), 1);
        Foreign.call(field(applicator, "inputFirst"), "setStackInSlot", 0, sword.copy());
        Foreign.call(field(applicator, "inputSecond"), "setStackInSlot", 0, sword.copy());
        Object output = field(applicator, "output");
        helper.succeedWhen(() -> {
            Foreign.call(Foreign.call(applicator, "getEnergyStorage"), "setEnergyStored", 10_000);
            ItemStack made = (ItemStack) Foreign.call(output, "getStackInSlot", 0);
            check(helper, made.is(Items.IRON_SWORD) && made.isEnchanted() && experience.amount() < 10_000,
                    "it made " + made + ", our tank holds " + experience.amount() + " of 10000 mB");
        });
    }

    // ---- its tools ----

    /** Its Infinity Saw fells and its Infinity Drill digs an area their own way: neither is an axe or a pickaxe to ours. */
    private static void infinityTools(GameTestHelper helper) {
        for (String tool : List.of("infinity_saw", "infinity_drill", "infinity_hammer")) {
            ItemStack stack = new ItemStack(Foreign.item(MOD + ":" + tool));
            check(helper, !stack.is(ItemTags.AXES) && !stack.is(ItemTags.PICKAXES), tool + " would set off felling or vein mining of ours too");
        }
        helper.succeed();
    }
}

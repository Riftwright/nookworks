package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.List;
import java.util.function.BiConsumer;

import dev.nookworks.mercury.MercuryRecipes;
import dev.nookworks.oil.OilFluids;
import dev.nookworks.quench.OilCauldronBlock;
import dev.nookworks.quench.Quenching;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModDataComponents;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModOil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import dev.nookworks.port.transfer.Capabilities;
import dev.nookworks.port.transfer.FluidResource;
import dev.nookworks.port.transfer.ItemResource;
import dev.nookworks.port.transfer.Transaction;

/**
 * Tempering Velarium (the user, 2026-10-12): heated red-hot, too hot to hold, quenched in a cauldron of oil by hopper or
 * dispenser within half a minute; the gear made of the tempered ingot on Reinforced Rods; Velarium two and a half times
 * as common as it was.
 */
final class QuenchingTests {
    static void register() {
        test("velarium_heats_red_hot_one_at_a_time", QuenchingTests::heatsRedHot);
        test("a_red_hot_ingot_cannot_be_held_and_cools", QuenchingTests::cannotBeHeld);
        test("a_red_hot_ingot_in_a_bare_hand_burns_and_is_dropped", QuenchingTests::burnsABareHand);
        test("oil_cauldron_quenches_what_a_hopper_feeds_it", 120, QuenchingTests::quenchesFromAHopper);
        test("a_quenched_ingot_stays_in_the_cauldron_over_a_chest", 80, QuenchingTests::staysOverAChest);
        test("a_hand_takes_the_quenched_ingot_out_of_the_cauldron", QuenchingTests::handTakes);
        test("a_press_that_took_the_ingot_does_no_more_held_on", 120, QuenchingTests::heldOnTaking);
        test("a_full_creative_inventory_loses_no_quenched_ingot", QuenchingTests::fullCreative);
        test("an_oil_cauldron_that_goes_leaves_its_ingot_once", QuenchingTests::leavesItsIngot);
        test("a_piston_moves_an_oil_cauldron_with_its_ingot", 40, QuenchingTests::pistonMovesIt);
        test("a_red_hot_ingot_falling_into_the_oil_is_quenched_over_a_hopper", 100, QuenchingTests::fallsInOverAHopper);
        test("a_dispenser_dips_a_red_hot_ingot", 80, QuenchingTests::dispenserDips);
        test("velarium_gear_takes_tempered_ingots_and_reinforced_rods", QuenchingTests::gearTakesTempered);
        test("a_cached_bath_sees_the_cauldron_filled", QuenchingTests::cachedBathSeesItFilled);
        test("a_cached_bath_spends_the_oil_there_is", QuenchingTests::cachedBathSpendsTheOilThereIs);
        test("the_electric_furnace_heats_an_ingot_that_cools_in_it", 300, QuenchingTests::electricFurnaceWaitsForItToCool);
    }

    private static ItemStack redHot(ServerLevel level, long age) {
        return Quenching.stamp(new ItemStack(ModItems.RED_HOT_VELARIUM_INGOT.get()), level.getGameTime() - age);
    }

    /** Furnace and blast furnace both heat an ingot, stamped with the time it came out; it does not stack. */
    private static void heatsRedHot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        SingleRecipeInput ingot = new SingleRecipeInput(new ItemStack(ModItems.VELARIUM_INGOT.get()));
        for (var type : List.of(RecipeType.SMELTING, RecipeType.BLASTING)) {
            ItemStack out = level.getRecipeManager().getRecipeFor(type, ingot, level).map(r -> r.value().assemble(ingot, level.registryAccess())).orElse(ItemStack.EMPTY);
            Long at = out.get(ModDataComponents.HEATED_AT.get());
            check(helper, out.is(ModItems.RED_HOT_VELARIUM_INGOT.get()) && at != null && Math.abs(at - level.getGameTime()) <= 1,
                    type + " heats it red-hot, stamped now: " + out + " at " + at);
            check(helper, Quenching.isHot(out, level.getGameTime()), "and it is hot");
        }
        check(helper, new ItemStack(ModItems.RED_HOT_VELARIUM_INGOT.get()).getMaxStackSize() == 1, "one at a time: it does not stack");
        // one that cooled where nothing looked at it (a chest, a hopper) heats again; one still hot does not (r14)
        for (var type : List.of(RecipeType.SMELTING, RecipeType.BLASTING)) {
            SingleRecipeInput cooled = new SingleRecipeInput(redHot(level, Quenching.HOT_TICKS + 1));
            ItemStack again = level.getRecipeManager().getRecipeFor(type, cooled, level).map(r -> r.value().assemble(cooled, level.registryAccess())).orElse(ItemStack.EMPTY);
            check(helper, again.is(ModItems.RED_HOT_VELARIUM_INGOT.get()) && Quenching.isHot(again, level.getGameTime()),
                    type + " heats a cooled one again: " + again);
            check(helper, level.getRecipeManager().getRecipeFor(type, new SingleRecipeInput(redHot(level, 0)), level).isEmpty(),
                    type + " does not take one still hot");
        }
        var chance = MercuryRecipes.distillation(new ItemStack(ModItems.TRACE_AMALGAM.get())).velariumChance();
        var metal = MercuryRecipes.distillation(new ItemStack(ModItems.GOLD_AMALGAM.get())).velariumChance();
        check(helper, Math.abs(chance - 0.002F) < 1e-6 && Math.abs(metal - 0.001F) < 1e-6,
                "Velarium two and a half times as often: rock's amalgam " + chance + ", a metal's " + metal);
        helper.succeed();
    }

    /**
     * A joined survival player (not the helper's mock) who takes a red-hot ingot into a bare hand is burnt and lets it go,
     * as before. "Too Hot to Handle" went to nookTechnology (2026-11-29), which has the red-hot steel too: Nookworks has
     * no advancement of that name now, and the burn gives nothing of ours.
     */
    private static void burnsABareHand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        check(helper, server.getAdvancements().get(dev.nookworks.Nookworks.id("too_hot")) == null,
                "no nookworks:too_hot advancement is loaded: the joke is nookTechnology's");
        net.minecraft.server.level.ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        var aside = helper.absoluteVec(new Vec3(0.5, 8, 0.5));
        player.moveTo(aside.x, aside.y, aside.z);
        player.getAbilities().mayfly = true; // held up clear of the test: one falling to the void hangs the batch
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        MockPlayers.markClientLoaded(player); // PORT: a player just joined cannot be hurt yet (1.21.1: its spawn protection)
        float health = player.getHealth();
        player.getInventory().add(redHot(level, 0));
        player.getInventory().tick();
        check(helper, player.getInventory().countItem(ModItems.RED_HOT_VELARIUM_INGOT.get()) == 0, "it does not stay in the hand");
        check(helper, player.getHealth() < health, "it burns: " + player.getHealth() + " of " + health);
        var dropped = level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(3),
                e -> e.getItem().is(ModItems.RED_HOT_VELARIUM_INGOT.get()));
        check(helper, dropped.size() == 1, "it is dropped: " + dropped.size());
        var earned = server.getAdvancements().getAllAdvancements().stream()
                .filter(holder -> holder.id().getNamespace().equals(dev.nookworks.Nookworks.MODID)
                        && !holder.id().getPath().startsWith("recipes/") && !holder.id().getPath().startsWith("hidden/")
                        && !holder.id().getPath().startsWith("quest/"))
                .filter(holder -> player.getAdvancements().getOrStartProgress(holder).isDone())
                .map(holder -> holder.id().toString()).toList();
        check(helper, earned.isEmpty(), "and the burn earns nothing of ours: " + earned);
        server.getPlayerList().remove(player);
        helper.succeed();
    }

    /**
     * In a survival player's inventory it burns them and is dropped; on the ground it is not picked up while hot; past
     * half a minute it cools into a plain ingot, which is.
     */
    private static void cannotBeHeld(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.moveTo(helper.absoluteVec(new Vec3(2.5, 2, 2.5)));
        float health = player.getHealth();
        player.getInventory().add(redHot(level, 0));
        player.getInventory().tick();
        check(helper, player.getInventory().countItem(ModItems.RED_HOT_VELARIUM_INGOT.get()) == 0, "it does not stay in the hand");
        check(helper, player.getHealth() < health, "it burns: " + player.getHealth() + " of " + health);
        var burn = player.getLastDamageSource();
        check(helper, burn != null && burn.is(Quenching.BURN) && burn.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)
                && burn.getLocalizedDeathMessage(player).getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                && t.getKey().equals("death.attack.nookworks.red_hot_ingot"), "its own burn, and its own death message: " + burn);
        var dropped = level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(3),
                e -> e.getItem().is(ModItems.RED_HOT_VELARIUM_INGOT.get()));
        check(helper, dropped.size() == 1, "it is dropped: " + dropped.size());
        ItemEntity hot = dropped.getFirst();
        hot.setNoPickUpDelay();
        hot.playerTouch(player);
        check(helper, hot.isAlive() && player.getInventory().countItem(ModItems.RED_HOT_VELARIUM_INGOT.get()) == 0,
                "and not picked up again while it glows");

        hot.setItem(redHot(level, Quenching.HOT_TICKS + 1));
        hot.tick();
        check(helper, hot.getItem().is(ModItems.VELARIUM_INGOT.get()), "past half a minute it has cooled to a plain ingot: " + hot.getItem());
        hot.setNoPickUpDelay();
        hot.playerTouch(player);
        check(helper, player.getInventory().countItem(ModItems.VELARIUM_INGOT.get()) == 1, "which is picked up");

        // one made by a command has no time on it: it starts cooling as it lies on the ground
        hot.setItem(new ItemStack(ModItems.RED_HOT_VELARIUM_INGOT.get()));
        hot.tick();
        Long at = hot.getItem().get(ModDataComponents.HEATED_AT.get());
        check(helper, at != null && Math.abs(at - level.getGameTime()) <= 1, "an unstamped one is stamped on the ground: " + at);
        helper.succeed();
    }

    private static BlockState oil(int level, OilCauldronBlock.Ingot ingot) {
        return ModBlocks.VEGETABLE_OIL_CAULDRON.get().defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, level)
                .setValue(OilCauldronBlock.INGOT, ingot);
    }

    /** What lies loose round {@code pos}: how many of {@code item}. */
    private static int loose(GameTestHelper helper, BlockPos pos, Item item) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(pos)).inflate(1.5),
                e -> e.getItem().is(item)).stream().mapToInt(e -> e.getItem().getCount()).sum();
    }

    /**
     * A bucket of oil fills a cauldron (three levels); a hopper feeds it a red-hot ingot, which lies there tempered, a
     * level spent, until the hopper below draws it out into the chest; a cooled one comes out a plain ingot and spends
     * none; the last level spent and the ingot out, it is an empty cauldron. A simulated insert or draw changes nothing; a
     * pipe fills an empty cauldron with oil too.
     */
    private static void quenchesFromAHopper(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos cauldron = new BlockPos(1, 3, 1);
        helper.setBlock(cauldron.below(2), Blocks.CHEST);
        helper.setBlock(cauldron, Blocks.CAULDRON);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack bucket = new ItemStack(ModOil.VEGETABLE_OIL_BUCKET.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, bucket);
        click(helper, cauldron, player);
        check(helper, helper.getBlockState(cauldron) == oil(3, OilCauldronBlock.Ingot.NONE)
                && player.getMainHandItem().is(Items.BUCKET), "a bucket of oil fills the cauldron: " + helper.getBlockState(cauldron));

        var bath = Quenching.handler(level, helper.absolutePos(cauldron));
        ItemResource tempered = ItemResource.of(ModItems.TEMPERED_VELARIUM_INGOT.get());
        try (Transaction tx = Transaction.openRoot()) {
            check(helper, bath.insert(ItemResource.of(redHot(level, 0)), 1, tx) == 1, "it would take a red-hot ingot");
            check(helper, bath.insert(ItemResource.of(redHot(level, 0)), 1, tx) == 0, "and no second on top of it");
            check(helper, bath.getResource(0).equals(tempered) && bath.extract(0, tempered, 1, tx) == 1, "which could be drawn out");
        } // not committed
        check(helper, helper.getBlockState(cauldron) == oil(3, OilCauldronBlock.Ingot.NONE) && bath.getResource(0).isEmpty(),
                "a simulated quench changes nothing");
        check(helper, !bath.isValid(0, ItemResource.of(new ItemStack(ModItems.VELARIUM_INGOT.get()))), "a cold ingot is not taken");

        helper.setBlock(cauldron.above(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        helper.setBlock(cauldron.below(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        var hopper = helper.getBlockEntity(cauldron.above(), HopperBlockEntity.class);
        hopper.setItem(0, redHot(level, 0));
        helper.runAfterDelay(30, () -> {
            var chest = helper.getBlockEntity(cauldron.below(2), ChestBlockEntity.class);
            check(helper, chest.countItem(ModItems.TEMPERED_VELARIUM_INGOT.get()) == 1, "drawn out tempered, down into the chest");
            check(helper, helper.getBlockState(cauldron) == oil(2, OilCauldronBlock.Ingot.NONE), "a level of oil spent, nothing left in it: "
                    + helper.getBlockState(cauldron));
            hopper.setItem(0, redHot(level, Quenching.HOT_TICKS + 5));
            helper.runAfterDelay(30, () -> {
                check(helper, chest.countItem(ModItems.VELARIUM_INGOT.get()) == 1 && helper.getBlockState(cauldron) == oil(2, OilCauldronBlock.Ingot.NONE),
                        "a cooled one comes out a plain ingot, and spends no oil");
                helper.setBlock(cauldron, oil(1, OilCauldronBlock.Ingot.NONE));
                hopper.setItem(0, redHot(level, 0));
                helper.runAfterDelay(30, () -> {
                    check(helper, helper.getBlockState(cauldron).is(Blocks.CAULDRON) && chest.countItem(ModItems.TEMPERED_VELARIUM_INGOT.get()) == 2,
                            "the last level spent and the ingot out, an empty cauldron: " + helper.getBlockState(cauldron));
                    check(helper, loose(helper, cauldron, ModItems.TEMPERED_VELARIUM_INGOT.get()) == 0, "and none beside it");
                    var pipe = level.getCapability(Capabilities.Fluid.BLOCK, helper.absolutePos(cauldron), Direction.UP);
                    try (Transaction tx = Transaction.openRoot()) {
                        check(helper, pipe != null && pipe.insert(FluidResource.of(OilFluids.SOURCE.get()), 1000, tx) == 1000, "a pipe pours oil in");
                        tx.commit();
                    }
                    check(helper, helper.getBlockState(cauldron) == oil(3, OilCauldronBlock.Ingot.NONE), "and it is a cauldron of oil");
                    helper.succeed();
                });
            });
        });
    }

    private static void click(GameTestHelper helper, BlockPos pos, Player player) {
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(helper.absolutePos(pos)), Direction.UP, helper.absolutePos(pos), false);
        // as the game does it: the item first, then the hand
        if (helper.getBlockState(pos).useItemOn(player.getMainHandItem(), helper.getLevel(), player, InteractionHand.MAIN_HAND, hit)
                == ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION) {
            helper.getBlockState(pos).useWithoutItem(helper.getLevel(), player, hit);
        }
    }

    /**
     * A cauldron is no machine (the user, 2026-12-27): over a chest it puts nothing into it. The ingot lies in the oil, and
     * the next waits in the hopper above, no oil spent on it, until the first is out.
     */
    private static void staysOverAChest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos cauldron = new BlockPos(2, 2, 2);
        helper.setBlock(cauldron.below(), Blocks.CHEST);
        helper.setBlock(cauldron, oil(3, OilCauldronBlock.Ingot.NONE));
        helper.setBlock(cauldron.above(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        var hopper = helper.getBlockEntity(cauldron.above(), HopperBlockEntity.class);
        hopper.setItem(0, redHot(level, 0));
        hopper.setItem(1, redHot(level, 0));
        helper.runAfterDelay(40, () -> {
            check(helper, helper.getBlockState(cauldron) == oil(2, OilCauldronBlock.Ingot.TEMPERED), "one quenched, lying in the oil: "
                    + helper.getBlockState(cauldron));
            check(helper, helper.getBlockEntity(cauldron.below(), ChestBlockEntity.class).isEmpty(), "nothing in the chest below");
            check(helper, hopper.countItem(ModItems.RED_HOT_VELARIUM_INGOT.get()) == 1, "the second waits in the hopper");
            check(helper, loose(helper, cauldron, ModItems.TEMPERED_VELARIUM_INGOT.get()) == 0, "nothing on the rim");
            check(helper, Quenching.take(level, helper.absolutePos(cauldron)).is(ModItems.TEMPERED_VELARIUM_INGOT.get()), "it is taken out");
            helper.runAfterDelay(12, () -> {
                check(helper, helper.getBlockState(cauldron) == oil(1, OilCauldronBlock.Ingot.TEMPERED) && hopper.isEmpty(), "and the second goes in: "
                        + helper.getBlockState(cauldron));
                helper.succeed();
            });
        });
    }

    /**
     * A click takes the ingot, whatever is in hand, and does nothing else: the bucket of oil pours at the next. It is cool,
     * and burns nobody. Out of the last of the oil it leaves an empty cauldron, whose comparator read no oil already.
     */
    private static void handTakes(GameTestHelper helper) {
        BlockPos cauldron = new BlockPos(2, 2, 2);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        float health = player.getHealth();
        helper.setBlock(cauldron, oil(2, OilCauldronBlock.Ingot.TEMPERED));
        click(helper, cauldron, player);
        check(helper, player.getInventory().countItem(ModItems.TEMPERED_VELARIUM_INGOT.get()) == 1
                && helper.getBlockState(cauldron) == oil(2, OilCauldronBlock.Ingot.NONE), "an empty hand takes it: " + helper.getBlockState(cauldron));
        check(helper, player.getMainHandItem().isEmpty() && player.getHealth() == health, "the hand free after, and not burnt");
        click(helper, cauldron, player);
        check(helper, player.getInventory().countItem(ModItems.TEMPERED_VELARIUM_INGOT.get()) == 1, "and there is no second");

        helper.setBlock(cauldron, oil(2, OilCauldronBlock.Ingot.PLAIN));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModOil.VEGETABLE_OIL_BUCKET.get()));
        click(helper, cauldron, player);
        check(helper, player.getInventory().countItem(ModItems.VELARIUM_INGOT.get()) == 1 && player.getMainHandItem().is(ModOil.VEGETABLE_OIL_BUCKET.get())
                && helper.getBlockState(cauldron) == oil(2, OilCauldronBlock.Ingot.NONE), "a bucket in hand waits its turn: " + helper.getBlockState(cauldron));
        click(helper, cauldron, player);
        check(helper, player.getMainHandItem().is(Items.BUCKET) && helper.getBlockState(cauldron) == oil(3, OilCauldronBlock.Ingot.NONE), "and pours then");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

        helper.setBlock(cauldron, oil(1, OilCauldronBlock.Ingot.TEMPERED));
        var pipe = BlockCapabilityCache.create(Capabilities.Fluid.BLOCK, helper.getLevel(), helper.absolutePos(cauldron), Direction.UP);
        check(helper, signal(helper, cauldron) == 1 && pipe.getCapability().getAmountAsLong(0) == 333, "a level of oil left reads one");
        helper.setBlock(cauldron, oil(1, OilCauldronBlock.Ingot.TEMPERED_DRY));
        try (Transaction tx = Transaction.openRoot()) {
            check(helper, signal(helper, cauldron) == 0 && pipe.getCapability().getAmountAsLong(0) == 0
                    && pipe.getCapability().insert(FluidResource.of(OilFluids.SOURCE.get()), 1000, tx) == 0, "the last of the oil spent reads none, and takes none");
        }
        // PORT: and to another mod's pipe, which asks NeoForge 21.1's own capability
        var theirs = net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.BLOCK;
        check(helper, helper.getLevel().getCapability(theirs, helper.absolutePos(cauldron), Direction.UP).getFluidInTank(0).isEmpty(),
                "another mod's pipe reads none either");
        helper.setBlock(cauldron, oil(1, OilCauldronBlock.Ingot.TEMPERED));
        check(helper, helper.getLevel().getCapability(theirs, helper.absolutePos(cauldron), Direction.UP).getFluidInTank(0).getAmount() == 333,
                "and the oil there is, where there is any");
        helper.setBlock(cauldron, oil(1, OilCauldronBlock.Ingot.TEMPERED_DRY));
        click(helper, cauldron, player);
        check(helper, helper.getBlockState(cauldron).is(Blocks.CAULDRON) && player.getInventory().countItem(ModItems.TEMPERED_VELARIUM_INGOT.get()) == 2
                && loose(helper, cauldron, ModItems.TEMPERED_VELARIUM_INGOT.get()) == 0, "taken out of it, an empty cauldron and the one ingot");
        helper.succeed();
    }

    private static int signal(GameTestHelper helper, BlockPos pos) {
        return helper.getBlockState(pos).getAnalogOutputSignal(helper.getLevel(), helper.absolutePos(pos));
    }

    /**
     * The press that took the ingot, held on (the game clicks again every four ticks), pours no water over the oil and sets no
     * block down, on the bare cauldron its last level left either; a click made anew does. A new ingot is taken still.
     */
    private static void heldOnTaking(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        BlockPos some = new BlockPos(1, 2, 1);
        BlockPos last = new BlockPos(4, 2, 1);
        BlockPos again = new BlockPos(1, 2, 4);
        BlockPos stone = new BlockPos(4, 2, 4);
        helper.setBlock(some, oil(2, OilCauldronBlock.Ingot.TEMPERED));
        helper.setBlock(last, oil(1, OilCauldronBlock.Ingot.TEMPERED_DRY));
        helper.setBlock(again, oil(3, OilCauldronBlock.Ingot.TEMPERED));
        helper.setBlock(stone, oil(2, OilCauldronBlock.Ingot.PLAIN));
        BiConsumer<BlockPos, ItemStack> press = (at, held) -> {
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            pressOn(helper, player, at);
        };
        ItemStack water = new ItemStack(Items.WATER_BUCKET);
        ItemStack blocks = new ItemStack(Items.STONE, 5);
        press.accept(some, water);
        helper.runAfterDelay(4, () -> pressOn(helper, player, some));
        helper.runAfterDelay(8, () -> {
            pressOn(helper, player, some);
            check(helper, helper.getBlockState(some) == oil(2, OilCauldronBlock.Ingot.NONE) && player.getMainHandItem().is(Items.WATER_BUCKET), "held on: the oil stays: " + helper.getBlockState(some));
        });
        helper.runAfterDelay(20, () -> press.accept(last, water));
        helper.runAfterDelay(24, () -> {
            pressOn(helper, player, last);
            check(helper, helper.getBlockState(last).is(Blocks.CAULDRON) && player.getMainHandItem().is(Items.WATER_BUCKET), "nor into the cauldron its last oil left: " + helper.getBlockState(last));
        });
        helper.runAfterDelay(36, () -> {
            pressOn(helper, player, last);
            check(helper, helper.getBlockState(last).is(Blocks.WATER_CAULDRON), "clicked anew, it fills it (the control): " + helper.getBlockState(last));
        });
        helper.runAfterDelay(48, () -> {
            press.accept(again, ItemStack.EMPTY);
            helper.setBlock(again, oil(2, OilCauldronBlock.Ingot.TEMPERED));
        });
        helper.runAfterDelay(52, () -> {
            pressOn(helper, player, again);
            check(helper, helper.getBlockState(again) == oil(2, OilCauldronBlock.Ingot.NONE), "the next ingot is taken with the button held: " + helper.getBlockState(again));
        });
        helper.runAfterDelay(64, () -> press.accept(stone, blocks));
        helper.runAfterDelay(68, () -> {
            pressOn(helper, player, stone);
            check(helper, blocks.getCount() == 5 && helper.getBlockState(stone.above()).isAir(), "nor a block on it: " + blocks);
        });
        helper.runAfterDelay(80, () -> {
            pressOn(helper, player, stone);
            check(helper, blocks.getCount() == 4 && helper.getBlockState(stone.above()).is(Blocks.STONE), "clicked anew, it is (the control): " + blocks);
            helper.succeed();
        });
    }

    /** In creative the game has what finds no room in the inventory vanish: the ingot lies at the player's feet instead. */
    private static void fullCreative(GameTestHelper helper) {
        BlockPos cauldron = new BlockPos(2, 2, 2);
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.CREATIVE);
        player.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(cauldron.west())));
        for (int slot = 0; slot < player.getInventory().items.size(); slot++) {
            player.getInventory().setItem(slot, new ItemStack(Items.DIRT, 64));
        }
        helper.setBlock(cauldron, oil(2, OilCauldronBlock.Ingot.TEMPERED));
        pressOn(helper, player, cauldron);
        int there = helper.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(3.0), e -> e.getItem().is(ModItems.TEMPERED_VELARIUM_INGOT.get())).size();
        check(helper, helper.getBlockState(cauldron) == oil(2, OilCauldronBlock.Ingot.NONE) && there == 1, "taken, and dropped: " + there);
        helper.succeed();
    }

    /** A click as the server gets it, what listens to clicks asked first. */
    private static void pressOn(GameTestHelper helper, ServerPlayer player, BlockPos pos) {
        BlockPos at = helper.absolutePos(pos);
        player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at).add(0.0, 0.5, 0.0), Direction.UP, at, false));
    }

    /** Broken, or drained by a pipe, with an ingot in it: the ingot is left there, one of it. A drain only tried leaves none. */
    private static void leavesItsIngot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 1;
        for (OilCauldronBlock.Ingot ingot : OilCauldronBlock.Ingot.values()) {
            BlockPos cauldron = new BlockPos(1, 2, x);
            helper.setBlock(cauldron, oil(1, ingot));
            Item item = Quenching.lyingIn(helper.getBlockState(cauldron)).getItem();
            level.destroyBlock(helper.absolutePos(cauldron), false);
            var out = level.getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(cauldron)).inflate(0.5));
            check(helper, out.size() == (ingot == OilCauldronBlock.Ingot.NONE ? 0 : 1) && out.stream().allMatch(e -> e.getItem().is(item)
                    && e.getItem().getCount() == 1), ingot + " broken leaves " + out);
            out.forEach(ItemEntity::discard);
            x += 2;
        }
        BlockPos full = new BlockPos(5, 2, 3);
        helper.setBlock(full, oil(3, OilCauldronBlock.Ingot.PLAIN));
        var pipe = level.getCapability(Capabilities.Fluid.BLOCK, helper.absolutePos(full), Direction.UP);
        FluidResource oil = FluidResource.of(OilFluids.SOURCE.get());
        try (Transaction tx = Transaction.openRoot()) {
            check(helper, pipe.extract(oil, 1000, tx) == 1000, "a full one can be drained");
        }
        check(helper, helper.getBlockState(full) == oil(3, OilCauldronBlock.Ingot.PLAIN) && loose(helper, full, ModItems.VELARIUM_INGOT.get()) == 0,
                "a drain only tried changes nothing");
        try (Transaction tx = Transaction.openRoot()) {
            pipe.extract(oil, 1000, tx);
            tx.commit();
        }
        check(helper, helper.getBlockState(full).is(Blocks.CAULDRON) && loose(helper, full, ModItems.VELARIUM_INGOT.get()) == 1,
                "drained, it leaves the ingot on its rim");
        helper.succeed();
    }

    /** Pushed by a piston, the cauldron keeps its ingot, and none is left where it stood. */
    private static void pistonMovesIt(GameTestHelper helper) {
        BlockPos piston = new BlockPos(1, 2, 2);
        helper.setBlock(piston, Blocks.PISTON.defaultBlockState().setValue(DirectionalBlock.FACING, Direction.EAST));
        helper.setBlock(piston.east(), oil(2, OilCauldronBlock.Ingot.TEMPERED));
        helper.setBlock(piston.west(), Blocks.REDSTONE_BLOCK);
        helper.runAfterDelay(20, () -> {
            check(helper, helper.getBlockState(piston.east(2)) == oil(2, OilCauldronBlock.Ingot.TEMPERED), "moved with its ingot: "
                    + helper.getBlockState(piston.east(2)));
            check(helper, loose(helper, piston.east(), ModItems.TEMPERED_VELARIUM_INGOT.get()) == 0, "and none left behind");
            helper.succeed();
        });
    }

    /** Dropped into the oil over a hopper, an ingot is quenched there: the hopper draws the tempered one, not the hot one. */
    private static void fallsInOverAHopper(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos cauldron = new BlockPos(2, 3, 2);
        helper.setBlock(cauldron.below(2), Blocks.CHEST);
        helper.setBlock(cauldron.below(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        helper.setBlock(cauldron, oil(3, OilCauldronBlock.Ingot.NONE));
        for (int i = 0; i < 3; i++) {
            Vec3 at = Vec3.atCenterOf(helper.absolutePos(cauldron.above()));
            level.addFreshEntity(new ItemEntity(level, at.x, at.y + 0.3 * i, at.z, redHot(level, 0), 0, 0, 0));
        }
        helper.runAfterDelay(70, () -> {
            var chest = helper.getBlockEntity(cauldron.below(2), ChestBlockEntity.class);
            check(helper, chest.countItem(ModItems.TEMPERED_VELARIUM_INGOT.get()) == 3 && chest.countItem(ModItems.RED_HOT_VELARIUM_INGOT.get()) == 0,
                    "three dropped in, three tempered in the chest: " + chest.countItem(ModItems.TEMPERED_VELARIUM_INGOT.get()));
            check(helper, helper.getBlockState(cauldron).is(Blocks.CAULDRON), "the oil spent: " + helper.getBlockState(cauldron));
            helper.succeed();
        });
    }

    /** A dispenser facing a cauldron of oil dips the ingot, which lies in it; the next it keeps while one lies there. */
    private static void dispenserDips(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos cauldron = new BlockPos(3, 2, 3);
        BlockPos dispenser = cauldron.west();
        helper.setBlock(cauldron, oil(3, OilCauldronBlock.Ingot.NONE));
        helper.setBlock(dispenser, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST));
        var held = helper.getBlockEntity(dispenser, DispenserBlockEntity.class);
        held.setItem(0, redHot(level, 0));
        helper.setBlock(dispenser.west(), Blocks.REDSTONE_BLOCK);
        helper.runAfterDelay(10, () -> {
            check(helper, held.isEmpty(), "the dispenser let it go");
            check(helper, helper.getBlockState(cauldron) == oil(2, OilCauldronBlock.Ingot.TEMPERED), "into the oil, where it lies: " + helper.getBlockState(cauldron));
            held.setItem(0, redHot(level, 0));
            helper.setBlock(dispenser.west(), Blocks.AIR);
            helper.runAfterDelay(6, () -> {
                helper.setBlock(dispenser.west(), Blocks.REDSTONE_BLOCK);
                helper.runAfterDelay(10, () -> {
                    check(helper, held.countItem(ModItems.RED_HOT_VELARIUM_INGOT.get()) == 1
                            && helper.getBlockState(cauldron) == oil(2, OilCauldronBlock.Ingot.TEMPERED), "the next waits in the dispenser");
                    check(helper, loose(helper, cauldron, ModItems.RED_HOT_VELARIUM_INGOT.get()) == 0
                            && loose(helper, cauldron, ModItems.TEMPERED_VELARIUM_INGOT.get()) == 0, "nothing thrown out");
                    helper.succeed();
                });
            });
        });
    }

    /**
     * Velarium tools are made of tempered ingots on Reinforced Rods (a breeze rod in two brass ingots) and mended with
     * tempered ingots; plain ingots and sticks make none. The block still takes plain ingots.
     */
    private static void gearTakesTempered(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ItemStack t = new ItemStack(ModItems.TEMPERED_VELARIUM_INGOT.get());
        ItemStack v = new ItemStack(ModItems.VELARIUM_INGOT.get());
        ItemStack rod = new ItemStack(ModItems.REINFORCED_ROD.get());
        ItemStack none = ItemStack.EMPTY;
        CraftingInput tempered = CraftingInput.of(3, 3, List.of(t, t, t, none, rod, none, none, rod, none));
        CraftingInput plain = CraftingInput.of(3, 3, List.of(v, v, v, none, new ItemStack(Items.STICK), none, none, new ItemStack(Items.STICK), none));
        var recipes = level.getServer().getRecipeManager();
        check(helper, recipes.getRecipeFor(RecipeType.CRAFTING, tempered, level).map(r -> r.value().assemble(tempered, level.registryAccess()))
                .filter(s -> s.is(ModItems.VELARIUM_PICKAXE.get())).isPresent(), "tempered ingots on reinforced rods make a pickaxe");
        check(helper, recipes.getRecipeFor(RecipeType.CRAFTING, plain, level).map(r -> r.value().assemble(plain, level.registryAccess()))
                .filter(s -> s.is(ModItems.VELARIUM_PICKAXE.get())).isEmpty(), "plain ingots on sticks do not");
        for (boolean hard : new boolean[] {true, false}) { // PORT: 26.3's spear and nautilus armour are left out
            ItemStack m = hard ? t : v;
            CraftingInput barding = CraftingInput.of(3, 3, List.of(m, none, m, m, m, m, m, none, m));
            check(helper, hard == recipes.getRecipeFor(RecipeType.CRAFTING, barding, level).map(r -> r.value().assemble(barding, level.registryAccess()))
                    .filter(s -> s.is(ModItems.VELARIUM_HORSE_ARMOR.get())).isPresent(), "the horse armour is made of tempered ingots, not of plain ones");
        }
        CraftingInput rodGrid = CraftingInput.of(2, 2, List.of(new ItemStack(Items.BREEZE_ROD), new ItemStack(ModItems.BRASS_INGOT.get()),
                new ItemStack(ModItems.BRASS_INGOT.get()), none));
        check(helper, recipes.getRecipeFor(RecipeType.CRAFTING, rodGrid, level).map(r -> r.value().assemble(rodGrid, level.registryAccess()))
                .filter(s -> s.is(ModItems.REINFORCED_ROD.get())).isPresent(), "a breeze rod in two brass ingots is a reinforced rod");
        // 1.21.1 has no repairable component: what mends a tool or armour is its tier's or material's repair ingredient,
        // asked through Item.isValidRepairItem (what the anvil asks)
        var pick = new ItemStack(ModItems.VELARIUM_PICKAXE.get());
        var chest = new ItemStack(ModItems.VELARIUM_CHESTPLATE.get());
        check(helper, pick.getItem().isValidRepairItem(pick, t) && !pick.getItem().isValidRepairItem(pick, v)
                && chest.getItem().isValidRepairItem(chest, t) && !chest.getItem().isValidRepairItem(chest, v), "mended with tempered ingots, not plain");
        CraftingInput block = CraftingInput.of(3, 3, List.of(v, v, v, v, v, v, v, v, v));
        check(helper, recipes.getRecipeFor(RecipeType.CRAFTING, block, level).map(r -> r.value().assemble(block, level.registryAccess()))
                .filter(s -> s.is(ModItems.VELARIUM_BLOCK.get())).isPresent(), "the block is still of plain ingots");
        helper.succeed();
    }

    /** A capability cache another mod holds on an empty cauldron learns it is a bath once it is filled (r14, R14-CXC-002). */
    private static void cachedBathSeesItFilled(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(3, 2, 3));
        level.setBlockAndUpdate(pos, Blocks.CAULDRON.defaultBlockState());
        var cache = BlockCapabilityCache.create(Capabilities.Item.BLOCK, level, pos, Direction.UP);
        check(helper, cache.getCapability() == null, "an empty cauldron takes no items");
        level.setBlockAndUpdate(pos, ModBlocks.VEGETABLE_OIL_CAULDRON.get().defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
        check(helper, cache.getCapability() != null, "filled with oil, the cached connection finds the bath");
        level.setBlockAndUpdate(pos, Blocks.CAULDRON.defaultBlockState());
        check(helper, cache.getCapability() == null, "and emptied, loses it again");
        helper.succeed();
    }

    /**
     * A handler cached while others quench, fill and drain spends what is in the cauldron then, not what was there when
     * it was first asked: two quenches elsewhere, then the cached one's - three levels, an empty cauldron (it put two back).
     */
    private static void cachedBathSpendsTheOilThereIs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(3, 2, 3));
        level.setBlockAndUpdate(pos, ModBlocks.VEGETABLE_OIL_CAULDRON.get().defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
        var cache = BlockCapabilityCache.create(Capabilities.Item.BLOCK, level, pos, Direction.UP);
        check(helper, cache.getCapability() != null, "a bath takes items");
        for (int i = 0; i < 2; i++) {
            Quenching.dip(level, pos, redHot(level, 0));
            check(helper, !Quenching.take(level, pos).isEmpty(), "quenched and taken out");
        }
        check(helper, level.getBlockState(pos).getValue(LayeredCauldronBlock.LEVEL) == 1, "one level left");
        try (Transaction tx = Transaction.openRoot()) {
            check(helper, cache.getCapability().insert(ItemResource.of(redHot(level, 0)), 1, tx) == 1, "the cached one takes the third");
            tx.commit();
        }
        check(helper, level.getBlockState(pos) == oil(1, OilCauldronBlock.Ingot.TEMPERED_DRY), "three quenches spend three levels: "
                + level.getBlockState(pos));
        try (Transaction tx = Transaction.openRoot()) {
            check(helper, cache.getCapability().extract(ItemResource.of(ModItems.TEMPERED_VELARIUM_INGOT.get()), 1, tx) == 1, "the cached one draws it out");
            tx.commit();
        }
        check(helper, level.getBlockState(pos).is(Blocks.CAULDRON), "and the cauldron is empty: " + level.getBlockState(pos));
        try (Transaction tx = Transaction.openRoot()) {
            check(helper, cache.getCapability() == null || cache.getCapability().insert(ItemResource.of(redHot(level, 0)), 1, tx) == 0,
                    "and with no oil it takes nothing more");
        }
        // two faces in one transaction (a pipe network's) share the cauldron's one bath: the last level is spent once
        level.setBlockAndUpdate(pos, ModBlocks.VEGETABLE_OIL_CAULDRON.get().defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 1));
        try (Transaction tx = Transaction.openRoot()) {
            var up = level.getCapability(Capabilities.Item.BLOCK, pos, Direction.UP);
            var side = level.getCapability(Capabilities.Item.BLOCK, pos, Direction.NORTH);
            check(helper, up.insert(ItemResource.of(redHot(level, 0)), 1, tx) == 1
                    && side.insert(ItemResource.of(redHot(level, 0)), 1, tx) == 0, "one level, one quench, from whichever face");
        }
        helper.succeed();
    }

    /**
     * An Electric Furnace given an ingot still hot waits, and heats it once it has cooled: it does not keep the "no
     * recipe" it found for the hot one (r14 re-check: it kept it for as long as the stack stayed).
     */
    private static void electricFurnaceWaitsForItToCool(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos.below(), Blocks.CHEST); // what it smelts goes out below it
        helper.setBlock(pos, ModBlocks.ELECTRIC_FURNACE.get());
        var furnace = helper.getBlockEntity(pos, dev.nookworks.machine.ElectricFurnaceBlockEntity.class);
        furnace.energy().set((int) furnace.energy().getCapacityAsLong());
        furnace.setItem(dev.nookworks.machine.ElectricFurnaceBlockEntity.INPUT, redHot(level, Quenching.HOT_TICKS - 20));
        helper.succeedWhen(() -> {
            ItemStack out = helper.getBlockEntity(pos.below(), ChestBlockEntity.class).getItem(0);
            check(helper, out.is(ModItems.RED_HOT_VELARIUM_INGOT.get()) && Quenching.isHot(out, level.getGameTime()),
                    "it heats the cooled ingot again: " + out);
        });
    }

    private QuenchingTests() {}
}

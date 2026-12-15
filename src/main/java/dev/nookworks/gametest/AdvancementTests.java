package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import java.util.function.Predicate;

import dev.nookworks.Nookworks;
import dev.nookworks.block.MotorBlock;
import dev.nookworks.drive.BeltKind;
import dev.nookworks.drive.Belts;
import dev.nookworks.drive.DriveWheelBlock;
import dev.nookworks.drive.DriveWheelBlockEntity;
import dev.nookworks.feature.FoodPoisoning;
import dev.nookworks.machine.CrusherBlockEntity;
import dev.nookworks.machine.MachineTuning;
import dev.nookworks.machine.MotorBlockEntity;
import dev.nookworks.oil.OilPressBlockEntity;
import dev.nookworks.pearl.LodePearlItem;
import dev.nookworks.pearl.ThrownLodePearl;
import dev.nookworks.poster.PosterEntity;
import dev.nookworks.poster.Posters;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModCooking;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModOil;
import dev.nookworks.rope.RopeHanging;
import dev.nookworks.rope.RopeSpans;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The advancements of the tab rebuilt on 2026-11-29 (DECISIONS.md, "Advancements and the quest book, rebuilt from
 * zero") that the mod awards itself (ModAdvancements: their criterion is minecraft:impossible) or that ask for a deed
 * rather than an item had, each earned as a player earns it - and not for the near miss beside it: a bottle on a
 * dangling rope's end is no thing hung on a span, a poster used on the top of a block is not put up, the warning of food
 * poisoning is not the illness, a hammer through one lone block is no swing through several, an unbound Lode Pearl takes
 * nobody home, a machine on a Motor's own shaft has no belt, a powered machine of no owner credits nobody, bread is no
 * dish cooked, and a Velarium sword is no armour worn. Every name starts adv_, so they run together.
 */
final class AdvancementTests {
    private AdvancementTests() {}

    static final String ROPE = "adv_rope_for_a_thing_hung_on_a_span_not_a_ropes_end";
    static final String POSTER = "adv_poster_for_one_put_up_on_a_wall";
    static final String FOOD_POISONING = "adv_food_poisoning_when_it_strikes_not_at_the_warning";
    static final String HAMMER = "adv_hammer_for_a_swing_through_more_than_one_block";
    static final String LODE_PEARL = "adv_lode_pearl_for_a_trip_home_not_an_unbound_pearl";
    static final String OIL_PRESS = "adv_oil_press_with_the_first_oil_to_whoever_turned_it";
    static final String MOTOR = "adv_motor_for_a_belted_machine_turned_not_one_on_its_shaft";
    static final String GENERATOR = "adv_generator_for_a_powered_job_to_the_machines_owner";
    static final String MEAL = "adv_meal_for_a_home_cooked_dish_eaten_not_bread";
    static final String VELARIUM_GEAR = "adv_velarium_gear_for_armour_worn_not_a_sword_held";

    static void register() {
        NookworksGameTests.test(ROPE, AdvancementTests::rope);
        NookworksGameTests.test(POSTER, AdvancementTests::poster);
        NookworksGameTests.test(FOOD_POISONING, AdvancementTests::foodPoisoning);
        NookworksGameTests.test(HAMMER, AdvancementTests::hammer);
        NookworksGameTests.test(LODE_PEARL, AdvancementTests::lodePearl);
        NookworksGameTests.test(OIL_PRESS, AdvancementTests::oilPressed);
        NookworksGameTests.test(MOTOR, 200, AdvancementTests::motor);
        NookworksGameTests.test(GENERATOR, AdvancementTests::generator);
        NookworksGameTests.test(MEAL, AdvancementTests::meal);
        NookworksGameTests.test(VELARIUM_GEAR, AdvancementTests::velariumGear);
    }

    /** A survival player flying clear above the test, sneaking or not. */
    private static ServerPlayer player(GameTestHelper helper, boolean sneaking) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 aside = helper.absoluteVec(new Vec3(0.5, 8, 0.5));
        player.snapTo(aside.x, aside.y, aside.z);
        player.getAbilities().mayfly = true;
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.setShiftKeyDown(sneaking);
        return player;
    }

    private static Predicate<String> had(GameTestHelper helper, ServerPlayer player) {
        var server = helper.getLevel().getServer();
        return id -> {
            var holder = server.getAdvancements().get(Nookworks.id(id));
            return holder != null && player.getAdvancements().getOrStartProgress(holder).isDone();
        };
    }

    /** That the advancement is there to be had at all: without it, every "not earned" below would hold for nothing. */
    private static void loaded(GameTestHelper helper, String id) {
        check(helper, helper.getLevel().getServer().getAdvancements().get(Nookworks.id(id)) != null, "nookworks:" + id + " is loaded");
    }

    /** Right-clicks the middle of {@code face} of {@code pos} holding {@code stack}, as the game makes a click. */
    private static void click(GameTestHelper helper, ServerPlayer player, ItemStack stack, BlockPos pos, Direction face) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos at = helper.absolutePos(pos);
        Vec3 point = Vec3.atCenterOf(at).relative(face, 0.5);
        player.gameMode.useItemOn(player, helper.getLevel(), stack, InteractionHand.MAIN_HAND, new BlockHitResult(point, face, at, false));
    }

    /** The player taken out of the level, and the test passed. */
    private static void done(GameTestHelper helper, ServerPlayer player) {
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    /** A bottle hung on a Thin Rope let down from a ceiling is not it; one hung on a rope strung between two posts is. */
    private static void rope(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = RopeTests.player(helper, 16);
        var earned = had(helper, player);
        loaded(helper, "rope");
        BlockPos end = new BlockPos(5, 3, 5);
        helper.setBlock(end.above(), Blocks.STONE);
        helper.setBlock(end, ModBlocks.THIN_ROPE.get());
        check(helper, RopeHanging.underRope(level, player, helper.absolutePos(end), new ItemStack(Items.GLASS_BOTTLE)) == InteractionResult.SUCCESS,
                "a bottle hangs on the end of a rope let down from the ceiling");
        check(helper, !earned.test("rope"), "a bottle on a dangling rope's end is no thing hung on a span");

        // strung as RopeTests' hanging test strings it
        BlockPos[] posts = RopeTests.posts(helper, 2, 4);
        BlockPos a = helper.absolutePos(posts[0]);
        BlockPos b = helper.absolutePos(posts[1]);
        RopeSpans.tie(level, player, a, player.getMainHandItem());
        RopeSpans.tie(level, player, b, player.getMainHandItem());
        Vec3 target = RopeSpans.at(a, b, 0.5);
        player.snapTo(target.x, target.y - 1.62, target.z - 2.0, 0.0F, 0.0F);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE));
        InteractionResult hung = RopeHanging.onSpan(level, player, player.getMainHandItem());
        check(helper, hung == InteractionResult.SUCCESS && player.getMainHandItem().isEmpty(),
                "a bottle goes on the rope between the posts, where the player looks: " + hung + ", " + player.getMainHandItem());
        check(helper, earned.test("rope"), "a thing hung on a stretched rope earns it");
        done(helper, player);
    }

    /** A poster used on the top of a block, or a blank sheet on a wall, is not put up; a design hung on a wall is. */
    private static void poster(GameTestHelper helper) {
        ServerPlayer player = player(helper, false);
        var earned = had(helper, player);
        loaded(helper, "poster");
        Identifier design = Nookworks.id("safety_cross"); // 1x2: two blocks of wall behind it
        check(helper, Posters.get(helper.getLevel(), design) != null, "the safety cross poster is loaded");
        BlockPos wall = new BlockPos(3, 2, 3);
        helper.setBlock(wall, Blocks.STONE);
        helper.setBlock(wall.above(), Blocks.STONE);
        click(helper, player, Posters.item(design), wall.above(), Direction.UP);
        check(helper, !earned.test("poster"), "a poster used on the top of a block goes up on no wall");
        click(helper, player, new ItemStack(ModItems.POSTER.get()), wall, Direction.NORTH);
        check(helper, !earned.test("poster"), "a blank sheet is put up on no wall");
        check(helper, helper.getLevel().getEntitiesOfClass(PosterEntity.class, helper.getBounds()).isEmpty(), "nor does either hang");
        click(helper, player, Posters.item(design), wall, Direction.NORTH);
        check(helper, helper.getLevel().getEntitiesOfClass(PosterEntity.class, helper.getBounds()).size() == 1, "the poster hangs on the wall");
        check(helper, earned.test("poster"), "a poster put up on a wall earns it");
        done(helper, player);
    }

    /**
     * Raw chicken eaten: the warning a while later (a little hunger, and a word) is not yet the illness, and earns nothing;
     * the poisoning when it strikes earns the hidden advancement.
     */
    private static void foodPoisoning(GameTestHelper helper) {
        ServerPlayer player = player(helper, false);
        var earned = had(helper, player);
        loaded(helper, "food_poisoning");
        FoodPoisoning.ate(player, new ItemStack(Items.CHICKEN), 0.0F);
        check(helper, FoodPoisoning.incubating(player) > FoodPoisoning.WARNING, "raw chicken starts the clock: " + FoodPoisoning.incubating(player));
        while (FoodPoisoning.incubating(player) > FoodPoisoning.WARNING) {
            FoodPoisoning.tick(player);
        }
        check(helper, player.hasEffect(MobEffects.HUNGER) && !player.hasEffect(MobEffects.POISON), "the warning: a little hunger, no poison yet");
        check(helper, !earned.test("food_poisoning"), "the warning alone is no food poisoning");
        for (int t = FoodPoisoning.incubating(player); t > 0; t--) {
            FoodPoisoning.tick(player);
        }
        check(helper, player.hasEffect(MobEffects.POISON) && FoodPoisoning.incubating(player) == 0, "then it strikes");
        check(helper, earned.test("food_poisoning"), "struck down, the player has it");
        done(helper, player);
    }

    /**
     * A hammer through a lone block, nothing beside it in the face it is struck (MiningTests' wall, the block in the
     * middle alone), breaks that one and earns nothing; through the wall's middle, the 3x3 at one swing earns it. Hidden
     * in the tab until had: with the 3x3 off, or stood down for another hammer mod, nothing could earn it (r27).
     */
    private static void hammer(GameTestHelper helper) {
        ServerPlayer player = player(helper, false);
        var earned = had(helper, player);
        loaded(helper, "hammer");
        var swing = helper.getLevel().getServer().getAdvancements().get(Nookworks.id("hammer")).value().display();
        check(helper, swing.isPresent() && swing.get().hidden(), "In One Swing is hidden until had");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.IRON_HAMMER.get()));
        // standing west of the wall, looking straight at its middle (as MiningTests.playerFacingWall)
        Vec3 feet = helper.absoluteVec(new Vec3(1.5, MiningTests.WALL_CENTRE.getY() + 0.5 - player.getEyeHeight(), 3.5));
        player.snapTo(feet.x, feet.y, feet.z, -90.0F, 0.0F); // yaw -90 = looking towards +X
        player.setYHeadRot(-90.0F);
        helper.setBlock(MiningTests.WALL_CENTRE, Blocks.STONE);
        player.gameMode.destroyBlock(helper.absolutePos(MiningTests.WALL_CENTRE));
        helper.assertBlockNotPresent(Blocks.STONE, MiningTests.WALL_CENTRE);
        check(helper, !earned.test("hammer"), "a hammer through one lone block breaks nothing more, and earns nothing");

        var wall = MiningTests.buildWall(helper);
        player.gameMode.destroyBlock(helper.absolutePos(MiningTests.WALL_CENTRE));
        wall.forEach(p -> helper.assertBlockNotPresent(Blocks.STONE, p));
        check(helper, earned.test("hammer"), "the 3x3 broken in one swing earns it");
        done(helper, player);
    }

    /**
     * The first oil out of an Oil Press earns it, to the player whose hand turned it (played from nothing, 2026-12-14: it came only with
     * the first bottle filled); turned by a Motor, to whoever set the press down.
     */
    private static void oilPressed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        loaded(helper, "oil_press");
        ServerPlayer hand = player(helper, false);
        ServerPlayer owner = player(helper, false);
        var byHand = had(helper, hand);
        var asOwner = had(helper, owner);
        OilPressBlockEntity press = press(helper, new BlockPos(2, 1, 2));
        press.setOwner(owner.getUUID());
        for (int i = 0; i < 100 && press.stored() == 0; i++) {
            check(helper, !byHand.test("oil_press"), "not before there is oil");
            dev.nookworks.machine.HandTurns.byHand(hand, () -> press.turn(level));
        }
        check(helper, press.stored() > 0 && byHand.test("oil_press"), "the first oil earns it, to whoever turned the handle");
        check(helper, !asOwner.test("oil_press"), "not to the press's owner, who did nothing");
        for (int i = 0; i < 100 && !asOwner.test("oil_press"); i++) {
            press.turn(level); // as a Motor turns it
        }
        check(helper, asOwner.test("oil_press"), "turned by a Motor, it is the owner's");
        level.getServer().getPlayerList().remove(owner);
        done(helper, hand);
    }

    /**
     * An unbound Lode Pearl takes nobody anywhere, nor one bound to a lodestone since broken; one bound to a lodestone
     * standing takes its thrower there - home - and that earns it.
     */
    private static void lodePearl(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(helper, false);
        var earned = had(helper, player);
        loaded(helper, "lode_pearl");
        BlockPos lodestone = new BlockPos(3, 1, 3);
        helper.setBlock(lodestone, Blocks.LODESTONE);
        ThrownLodePearl.Trip unbound = ThrownLodePearl.send(player, new ItemStack(ModItems.LODE_PEARL.get()));
        check(helper, unbound == ThrownLodePearl.Trip.UNBOUND && !earned.test("lode_pearl"), "an unbound pearl takes nobody home: " + unbound);
        ThrownLodePearl.Trip gone = ThrownLodePearl.send(player,
                LodePearlItem.bound(GlobalPos.of(level.dimension(), helper.absolutePos(lodestone.east(2)))));
        check(helper, gone == ThrownLodePearl.Trip.NO_LODESTONE && !earned.test("lode_pearl"), "nor one whose lodestone is gone: " + gone);
        BlockPos home = helper.absolutePos(lodestone);
        ThrownLodePearl.Trip trip = ThrownLodePearl.send(player, LodePearlItem.bound(GlobalPos.of(level.dimension(), home)));
        check(helper, trip == ThrownLodePearl.Trip.HOME && player.blockPosition().distManhattan(home) <= 3,
                "a pearl bound to the lodestone takes its thrower there: " + trip + ", at " + player.blockPosition());
        check(helper, earned.test("lode_pearl"), "the trip home earns it");
        done(helper, player);
    }

    /** A Motor set down by {@code owner}, full of power. */
    private static MotorBlockEntity motor(GameTestHelper helper, BlockPos pos, Direction facing, ServerPlayer owner) {
        helper.setBlock(pos, ModOil.MOTOR.get().defaultBlockState().setValue(MotorBlock.FACING, facing));
        MotorBlockEntity motor = helper.getBlockEntity(pos, MotorBlockEntity.class);
        motor.energy().set((int) motor.energy().getCapacityAsLong());
        motor.setOwner(owner.getUUID()); // placed by the player, as DrawRights records it
        return motor;
    }

    private static DriveWheelBlockEntity wheel(GameTestHelper helper, BlockPos pos, Direction facing) {
        helper.setBlock(pos, ModOil.DRIVE_WHEEL.get().defaultBlockState().setValue(DriveWheelBlock.FACING, facing));
        return helper.getBlockEntity(pos, DriveWheelBlockEntity.class);
    }

    private static OilPressBlockEntity press(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, ModOil.OIL_PRESS.get());
        OilPressBlockEntity press = helper.getBlockEntity(pos, OilPressBlockEntity.class);
        press.setItem(OilPressBlockEntity.INPUT, new ItemStack(ModOil.SUNFLOWER_SEEDS.get(), 64));
        return press;
    }

    /** Whether a press has been turned at all: part way through a seed, or oil in its tray. */
    private static boolean worked(OilPressBlockEntity press) {
        return press.turns() > 0 || press.stored() > 0;
    }

    /**
     * An Oil Press set on the shaft of the player's Motor (R11DriveTests' rigs) is turned, a few times over, and earns
     * nothing: there is no belt. Then a second Motor of theirs with a Drive Wheel on its shaft, belted to another wheel
     * with a press on its far side: that press turned by the belt earns it - for the Motor's owner, who stands nowhere
     * near it.
     */
    private static void motor(GameTestHelper helper) {
        ServerPlayer player = player(helper, false);
        var earned = had(helper, player);
        loaded(helper, "motor");
        OilPressBlockEntity onShaft = press(helper, new BlockPos(1, 2, 2));
        motor(helper, new BlockPos(1, 2, 1), Direction.SOUTH, player);
        OilPressBlockEntity[] far = new OilPressBlockEntity[1];
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, worked(onShaft), "the press on the Motor's shaft is turned"))
                .thenExecuteAfter(3 * MachineTuning.time(MotorBlockEntity.TICKS_PER_TURN), () -> {
                    check(helper, !earned.test("motor"), "a machine on the Motor's own shaft, no belt, does not earn it");
                    far[0] = press(helper, new BlockPos(6, 2, 6));
                    DriveWheelBlockEntity first = wheel(helper, new BlockPos(3, 2, 5), Direction.SOUTH);
                    DriveWheelBlockEntity second = wheel(helper, new BlockPos(6, 2, 5), Direction.SOUTH);
                    motor(helper, new BlockPos(3, 2, 4), Direction.SOUTH, player);
                    check(helper, Belts.tie(helper.getLevel(), first, second, BeltKind.ROPE, null, new ItemStack(ModItems.ROPE.get())) == null,
                            "the two wheels are belted");
                })
                .thenWaitUntil(() -> check(helper, earned.test("motor"), "a machine turned by Motor and belt earns it"))
                .thenExecute(() -> check(helper, worked(far[0]), "the press on the belted wheel is turned"))
                .thenExecute(() -> helper.getLevel().getServer().getPlayerList().remove(player))
                .thenSucceed();
    }

    /** Runs the Crusher until it has crushed one more, and takes what it made out of it. */
    private static void crushOne(GameTestHelper helper, BlockPos pos, CrusherBlockEntity crusher) {
        int before = crusher.getItem(CrusherBlockEntity.INPUT).getCount();
        for (int tick = 0; tick <= MachineTuning.time(CrusherBlockEntity.TICKS_PER_ITEM) + 5
                && crusher.getItem(CrusherBlockEntity.INPUT).getCount() == before; tick++) {
            CrusherBlockEntity.serverTick(helper.getLevel(), helper.absolutePos(pos), helper.getBlockState(pos), crusher);
        }
        check(helper, crusher.getItem(CrusherBlockEntity.INPUT).getCount() == before - 1,
                "one crushed on power: " + crusher.getItem(CrusherBlockEntity.INPUT));
        crusher.setItem(CrusherBlockEntity.OUTPUT, ItemStack.EMPTY);
    }

    /**
     * A powered Crusher of no owner (set down by a command) finishes a job: the player, online beside it, is credited with
     * nothing. The same Crusher theirs, its next job earns them "First Spark", though they stand nowhere near it.
     */
    private static void generator(GameTestHelper helper) {
        ServerPlayer player = player(helper, false);
        var earned = had(helper, player);
        loaded(helper, "generator");
        BlockPos pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, ModBlocks.CRUSHER.get());
        CrusherBlockEntity crusher = helper.getBlockEntity(pos, CrusherBlockEntity.class);
        crusher.energy().set((int) crusher.energy().getCapacityAsLong());
        crusher.setItem(CrusherBlockEntity.INPUT, new ItemStack(Items.COBBLESTONE, 4));
        check(helper, crusher.owner() == null, "set down by no player, it has no owner");
        crushOne(helper, pos, crusher);
        check(helper, !earned.test("generator"), "a job done by a machine of no owner credits nobody");
        crusher.setOwner(player.getUUID());
        crusher.energy().set((int) crusher.energy().getCapacityAsLong());
        crushOne(helper, pos, crusher);
        check(helper, earned.test("generator"), "a powered machine's job done earns its owner it");
        done(helper, player);
    }

    /** Bread eaten is no dish cooked at home; a Tonkatsu (#nookworks:home_cooking) is. */
    private static void meal(GameTestHelper helper) {
        ServerPlayer player = player(helper, false);
        var earned = had(helper, player);
        loaded(helper, "meal");
        CriteriaTriggers.CONSUME_ITEM.trigger(player, new ItemStack(Items.BREAD));
        check(helper, !earned.test("meal"), "bread eaten does not earn it");
        CriteriaTriggers.CONSUME_ITEM.trigger(player, new ItemStack(ModCooking.TONKATSU.get()));
        check(helper, earned.test("meal"), "a Tonkatsu eaten earns it");
        done(helper, player);
    }

    /**
     * A Velarium sword in hand, or a Velarium helmet carried in the bag, is no armour worn; the helmet put on the head
     * earns it, one piece alone.
     */
    private static void velariumGear(GameTestHelper helper) {
        ServerPlayer player = player(helper, false);
        var earned = had(helper, player);
        loaded(helper, "velarium_gear");
        ItemStack sword = new ItemStack(ModItems.VELARIUM_SWORD.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, sword);
        CriteriaTriggers.INVENTORY_CHANGED.trigger(player, player.getInventory(), sword);
        check(helper, !earned.test("velarium_gear"), "a Velarium sword held does not earn it");
        ItemStack helmet = new ItemStack(ModItems.VELARIUM_HELMET.get());
        player.getInventory().add(helmet.copy()); // (add empties the stack it is given)
        CriteriaTriggers.INVENTORY_CHANGED.trigger(player, player.getInventory(), helmet);
        check(helper, !earned.test("velarium_gear"), "nor a Velarium helmet carried, not worn");
        player.setItemSlot(EquipmentSlot.HEAD, helmet.copy());
        CriteriaTriggers.INVENTORY_CHANGED.trigger(player, player.getInventory(), helmet);
        check(helper, earned.test("velarium_gear"), "the helmet on the head earns it: " + player.getItemBySlot(EquipmentSlot.HEAD));
        done(helper, player);
    }
}

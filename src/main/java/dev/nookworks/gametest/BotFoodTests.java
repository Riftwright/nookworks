package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.List;

import dev.nookworks.dev.bot.FoodRules;
import dev.nookworks.dev.bot.FoodRules.Option;
import dev.nookworks.dev.bot.FoodRules.Worth;
import net.minecraft.gametest.framework.GameTestHelper;

/**
 * NookAI's food judgement (dev tooling, dev.nookworks.dev.bot.FoodRules), the user's six points of 2026-12-09: stew
 * and cooked meat of its own making, a top-up left to a pause when it is safe, the chests when short, the cheap eaten
 * first, food made ready before long or dangerous work.
 */
final class BotFoodTests {
    private BotFoodTests() {}

    static void register() {
        test("bot_food_cheap_first", BotFoodTests::cheapFirst);
        test("bot_food_eats_at_a_pause_when_safe", BotFoodTests::when);
        test("bot_food_ready_before_long_work", BotFoodTests::before);
        test("bot_food_cooks_and_takes_what_it_eats", BotFoodTests::cookAndTake);
        test("bot_food_raw_not_meals_once_cooking_failed", BotFoodTests::cookFailed);
        test("bot_food_no_meal_while_chased", BotFoodTests::chased);
        test("bot_food_mushroom_broken_whole_and_picked", BotFoodTests::mushroom);
        test("bot_food_any_mob_in_sight_holds_the_meal", BotFoodTests::anyInSight);
    }

    /**
     * Round I: every hostile within 16 in its sight counts, not only the nearest. A zombie shut in stone 4 off (the
     * nearer, out of sight) and a creeper 5.7 off in the open: the creeper is seen, and the meal waits while it runs
     * clear. The nearest-only look found the zombie, out of sight, saw nothing, and ate (in solo trial 3's world: a
     * creeper 12 off in the open, a zombie in the ground 10 off).
     */
    private static void anyInSight(GameTestHelper helper) {
        // the zombie's cell: stone all round (1, 1..2, 5)
        for (int x = 0; x <= 2; x++) {
            for (int y = 1; y <= 3; y++) {
                for (int z = 4; z <= 6; z++) {
                    helper.setBlock(new net.minecraft.core.BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.STONE);
                }
            }
        }
        helper.setBlock(new net.minecraft.core.BlockPos(1, 1, 5), net.minecraft.world.level.block.Blocks.AIR);
        helper.setBlock(new net.minecraft.core.BlockPos(1, 2, 5), net.minecraft.world.level.block.Blocks.AIR);
        var zombie = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.ZOMBIE, new net.minecraft.world.phys.Vec3(1.5, 1, 5.5));
        var creeper = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.CREEPER, new net.minecraft.world.phys.Vec3(5.5, 1, 5.5));
        net.minecraft.server.level.ServerPlayer player = MockPlayers.inLevel(helper, net.minecraft.world.level.GameType.SURVIVAL);
        var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 1, 1.5));
        player.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
        // the scene as meant: the zombie the nearer and hidden, the creeper further off and in sight
        check(helper, zombie.distanceToSqr(player) < creeper.distanceToSqr(player), "the zombie is the nearer");
        check(helper, !player.hasLineOfSight(zombie), "the zombie is shut in, out of sight");
        check(helper, player.hasLineOfSight(creeper), "the creeper stands in the open, in sight");
        List<net.minecraft.world.entity.Mob> both = List.of(zombie, creeper);
        check(helper, dev.nookworks.dev.bot.BotRules.nearestInSight(player, both, 16.0) == creeper,
                "the creeper in sight is seen, though the hidden zombie is nearer");
        check(helper, dev.nookworks.dev.bot.BotRules.nearestInSight(player, List.of(zombie), 16.0) == null, "the zombie alone: nothing seen");
        check(helper, dev.nookworks.dev.bot.BotRules.nearestInSight(player, both, 5.0) == null, "the creeper past the reach: nothing seen");
        var skeleton = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.SKELETON, new net.minecraft.world.phys.Vec3(3.5, 1, 2.5));
        check(helper, dev.nookworks.dev.bot.BotRules.nearestInSight(player, List.of(zombie, creeper, skeleton), 16.0) == skeleton,
                "two in sight: the nearer of them");
        // seen this tick: chased, so the meal waits and it runs clear first
        boolean chased = FoodRules.chased(0);
        check(helper, !FoodRules.wantsToEat(15, 15.0F, true, chased, false, false), "hurt and hungry, a creeper in sight: no meal yet");
        check(helper, FoodRules.runClear(15, 15.0F, chased, false), "it runs clear of it first");
        helper.succeed();
    }

    /**
     * Fault 8 (solo trial 3): a mushroom picked is broken whole. Broken as if out of the way it counted as gone before a
     * swing (31 detours, none picked, the mushrooms still standing); broken whole, the break waits while it stands, and
     * broken for real it drops and is picked up.
     */
    private static void mushroom(GameTestHelper helper) {
        var level = helper.getLevel();
        helper.setBlock(new net.minecraft.core.BlockPos(1, 1, 1), net.minecraft.world.level.block.Blocks.PODZOL);
        net.minecraft.core.BlockPos at = new net.minecraft.core.BlockPos(1, 2, 1);
        helper.setBlock(at, net.minecraft.world.level.block.Blocks.BROWN_MUSHROOM);
        net.minecraft.core.BlockPos abs = helper.absolutePos(at);
        var state = level.getBlockState(abs);
        check(helper, state.is(net.minecraft.world.level.block.Blocks.BROWN_MUSHROOM), "a brown mushroom stands on podzol");
        check(helper, dev.nookworks.dev.bot.BotRules.breakWhole(level, abs, state), "a mushroom, a job's own target, is broken whole");
        check(helper, dev.nookworks.dev.bot.BotRules.breakDone(level, abs, state, false, null),
                "broken out of the way it counts as gone before a swing (the trial's pick-ups)");
        check(helper, !dev.nookworks.dev.bot.BotRules.breakDone(level, abs, state, true, net.minecraft.world.level.block.Blocks.BROWN_MUSHROOM),
                "broken whole, the break waits while it stands");
        net.minecraft.core.BlockPos stone = helper.absolutePos(new net.minecraft.core.BlockPos(2, 2, 1));
        helper.setBlock(new net.minecraft.core.BlockPos(2, 2, 1), net.minecraft.world.level.block.Blocks.STONE);
        check(helper, !dev.nookworks.dev.bot.BotRules.breakWhole(level, stone, level.getBlockState(stone)),
                "a solid block (the water hole's) is broken as before");
        // broken for real, and picked up
        net.minecraft.server.level.ServerPlayer player = MockPlayers.inLevel(helper, net.minecraft.world.level.GameType.SURVIVAL);
        player.gameMode.destroyBlock(abs);
        check(helper, dev.nookworks.dev.bot.BotRules.breakDone(level, abs, level.getBlockState(abs), true,
                net.minecraft.world.level.block.Blocks.BROWN_MUSHROOM), "broken: the whole break is done");
        var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(abs).inflate(2.0),
                e -> e.getItem().is(net.minecraft.world.item.Items.BROWN_MUSHROOM));
        check(helper, !drops.isEmpty(), "it dropped a brown mushroom");
        drops.getFirst().setNoPickUpDelay();
        drops.getFirst().playerTouch(player);
        check(helper, player.getInventory().countItem(net.minecraft.world.item.Items.BROWN_MUSHROOM) == 1, "picked up: one in the bag");
        level.getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    /** Hurt with a mob after it, it runs until clear, then eats: no meal begun between flights (solo trial 2: a creeper
     *  followed it, and it lifted food and ran by turns six times in 25 s). */
    private static void chased(GameTestHelper helper) {
        boolean afterFlight = FoodRules.chased(3); // the flight just over, the creeper 10 off and in sight
        check(helper, afterFlight && !FoodRules.wantsToEat(14, 12.0F, true, afterFlight, false, false),
                "hurt, the creeper 10 off and in sight: no meal, it runs on");
        check(helper, FoodRules.chased(FoodRules.CLEAR_AFTER), "the creeper just past 16 (or behind a tree) a moment: still chased");
        boolean clear = FoodRules.chased(FoodRules.CLEAR_AFTER + 1);
        check(helper, !clear && FoodRules.wantsToEat(14, 12.0F, true, clear, false, false),
                "none within 16 in sight for three seconds: clear, it eats");
        check(helper, !FoodRules.wantsToEat(6, 20.0F, true, true, false, false), "food 6 and chased: it runs first");
        check(helper, FoodRules.wantsToEat(FoodRules.STARVING, 12.0F, true, true, false, false),
                "at the edge of starving: it eats, chased or not");
        check(helper, !FoodRules.wantsToEat(FoodRules.STARVING, 12.0F, true, true, true, false), "but never with a mob at it");
        check(helper, FoodRules.runClear(14, 12.0F, true, false), "hurt, hungry and chased: it runs clear first");
        check(helper, FoodRules.RUN_CLEAR > 16.0, "and far enough to be past what a mob follows from");
        check(helper, !FoodRules.runClear(14, 12.0F, false, false), "not chased: no running, it eats");
        check(helper, !FoodRules.runClear(15, 20.0F, true, false), "a top-up only: no running for it");
        check(helper, !FoodRules.runClear(14, 12.0F, true, true), "a mob at it: the fight's or the flight's to say");
        check(helper, !FoodRules.runClear(FoodRules.STARVING, 12.0F, true, false), "starving: it eats where it is");
        helper.succeed();
    }

    /** Raw meat counts as meals only while it can cook it: once the furnace would not go down, the chest is looked in
     *  (solo trial 2: the furnace failed, 3 raw beef counted as the 3 meals wanted, the bread two blocks off left, and
     *  it went down a stair with none). */
    private static void cookFailed(GameTestHelper helper) {
        int raw = 3;
        boolean cookable = FoodRules.cookable(true, 100);
        int meals = 0 + (cookable ? raw : 0);
        check(helper, !cookable && FoodRules.take(Worth.CHEAP, false, false, cookable, meals, 3),
                "cooking failed 5 s ago: the raw beef counts for nothing, the bread taken");
        boolean before = FoodRules.cookable(true, FoodRules.REST + 1);
        check(helper, before && !FoodRules.take(Worth.CHEAP, false, false, before, 0 + (before ? raw : 0), 3),
                "a furnace in the bag, nothing failed: the raw beef is its meals, the chest left");
        check(helper, !FoodRules.cookable(false, Long.MAX_VALUE), "no fuel or furnace: raw is not meals");
        check(helper, !FoodRules.take(Worth.PLAIN, true, false, cookable, 0, 3), "nor raw meat taken from the chest after it failed");
        helper.succeed();
    }

    private static void cheapFirst(GameTestHelper helper) {
        check(helper, FoodRules.worth("minecraft:bread", 3) == Worth.CHEAP && FoodRules.worth("minecraft:dried_kelp", 30) == Worth.CHEAP,
                "bread and kelp: cheap");
        check(helper, FoodRules.worth("minecraft:golden_carrot", 5) == Worth.PRECIOUS && FoodRules.worth("minecraft:cake", 1) == Worth.PRECIOUS
                && FoodRules.worth("nookworks:fried_egg", 4) == Worth.PRECIOUS, "golden carrots, cake, the user's own dishes: precious");
        check(helper, FoodRules.worth("minecraft:golden_apple", 2) == Worth.KEPT, "golden apples: kept for healing");
        check(helper, FoodRules.worth("minecraft:cooked_beef", 4) == Worth.PLAIN && FoodRules.worth("minecraft:cooked_beef", 20) == Worth.CHEAP,
                "cooked meat: plain, cheap when there is plenty");
        List<Option> bag = List.of(new Option(0, "minecraft:golden_carrot", 6, 8, false, false),
                new Option(1, "minecraft:cooked_beef", 8, 4, false, false), new Option(2, "minecraft:bread", 5, 6, false, false),
                new Option(3, "minecraft:golden_apple", 4, 2, false, false), new Option(4, "minecraft:beef", 3, 10, true, false),
                new Option(5, "minecraft:rotten_flesh", 4, 9, false, true));
        check(helper, FoodRules.pick(bag, 6, false, false, false) == 2, "bread before the steak and the golden carrots");
        check(helper, FoodRules.pick(bag.subList(0, 2), 6, false, false, false) == 1, "no bread: the plain steak before the precious");
        check(helper, FoodRules.pick(List.of(bag.get(0), bag.get(3)), 6, false, false, false) == 0, "only the precious: eaten all the same");
        check(helper, FoodRules.pick(List.of(bag.get(0), bag.get(1)), 6, true, false, false) == 0,
                "hurt: the precious counts as plain, the least waste wins (6 of 6 missing)");
        check(helper, FoodRules.pick(List.of(bag.get(3)), 6, false, false, false) == -1, "a golden apple alone: not eaten here (healing's)");
        check(helper, FoodRules.pick(List.of(bag.get(4), bag.get(5)), 6, false, false, false) == -1, "raw and harmful only: nothing, not starving");
        check(helper, FoodRules.pick(List.of(bag.get(4), bag.get(5)), 16, false, true, false) == 5, "starving: the flesh before the raw meat");
        check(helper, FoodRules.pick(List.of(bag.get(4)), 16, false, true, false) == 4, "starving with raw meat only, no furnace: eaten raw");
        check(helper, FoodRules.pick(List.of(bag.get(4)), 16, false, true, true) == -1,
                "starving with raw meat it can cook: cooked, not eaten raw (round F's first food scene)");
        Option brown = new Option(6, "minecraft:brown_mushroom", 1, 1, true, false);
        check(helper, FoodRules.stewPart("minecraft:brown_mushroom") && FoodRules.stewPart("minecraft:red_mushroom")
                && !FoodRules.stewPart("minecraft:bread"), "mushrooms are a stew's parts");
        check(helper, FoodRules.pick(List.of(brown), 18, false, true, true) == -1, "a mushroom for stew: not eaten, even starving");
        List<Option> two = List.of(new Option(0, "minecraft:bread", 5, 6, false, false), new Option(1, "minecraft:carrot", 3, 6, false, false));
        check(helper, FoodRules.pick(two, 3, false, false, false) == 1, "both cheap: the least waste (a carrot for three missing)");
        helper.succeed();
    }

    private static void when(GameTestHelper helper) {
        check(helper, !FoodRules.wantsToEat(15, 20.0F, false, false, false, false), "safe and healthy in the middle of a job: no break for a top-up");
        check(helper, FoodRules.wantsToEat(15, 20.0F, false, false, false, true), "the same at a pause: eats");
        check(helper, !FoodRules.wantsToEat(16, 20.0F, false, false, false, true), "two drumsticks gone or less: not yet");
        check(helper, !FoodRules.wantsToEat(15, 20.0F, true, false, false, true), "a hostile within 16: the top-up waits");
        check(helper, FoodRules.wantsToEat(6, 20.0F, true, false, false, false), "food 6 (sprint gone): at once, a mob about but not after it");
        check(helper, FoodRules.wantsToEat(17, 12.0F, false, false, false, false), "hurt under 18: at once (healing wants 18)");
        check(helper, !FoodRules.wantsToEat(18, 12.0F, false, false, false, false), "hurt at 18: it heals as it is");
        check(helper, !FoodRules.wantsToEat(3, 4.0F, false, false, true, true), "never in a fight");
        helper.succeed();
    }

    private static void before(GameTestHelper helper) {
        check(helper, FoodRules.mealsFor("excavate", 400, 0, false) == 6, "a hall: six meals");
        check(helper, FoodRules.mealsFor("stairdown", 20, 0, false) == 4 && FoodRules.mealsFor("tunnel", 24, 0, false) == 3,
                "a stair down 20, a tunnel of 24: a few");
        check(helper, FoodRules.mealsFor("mine", 0, 32, false) == 0 && FoodRules.mealsFor("mine", 0, 64, false) == 3,
                "a mine near: none; far off: three");
        check(helper, FoodRules.mealsFor("goto", 0, 0, false) == 0 && FoodRules.mealsFor("goto", 0, 0, true) == 3,
                "a walk: none by day, three going out at dusk");
        check(helper, FoodRules.mealsFor("craft", 0, 0, true) == 0, "a craft at dusk: none");
        helper.succeed();
    }

    private static void cookAndTake(GameTestHelper helper) {
        check(helper, FoodRules.cookNow(true, false, 3, 10, 3), "nothing to do and raw meat in the bag: cooked");
        check(helper, !FoodRules.cookNow(false, false, 3, 0, 3), "in the middle of a job: not now");
        check(helper, FoodRules.cookNow(false, true, 3, 1, 3) && !FoodRules.cookNow(false, true, 3, 5, 3), "at a pause: when short");
        check(helper, !FoodRules.cookNow(true, true, 0, 0, 3), "nothing raw: nothing to cook");
        check(helper, FoodRules.take(Worth.CHEAP, false, false, false, 1, 3) && FoodRules.take(Worth.PLAIN, false, false, false, 1, 3),
                "short: bread, steak taken");
        check(helper, !FoodRules.take(Worth.PRECIOUS, false, false, true, 0, 3) && !FoodRules.take(Worth.KEPT, false, false, true, 0, 3),
                "never the golden carrots, the user's dishes, the golden apples");
        check(helper, FoodRules.take(Worth.PLAIN, true, false, true, 0, 3) && !FoodRules.take(Worth.PLAIN, true, false, false, 0, 3),
                "raw meat: only when it can cook it (the user's word, 2026-11-22)");
        check(helper, !FoodRules.take(Worth.CHEAP, false, true, true, 0, 3), "nothing that does harm");
        check(helper, !FoodRules.take(Worth.CHEAP, false, false, true, 3, 3), "no more than it wants");
        check(helper, FoodRules.pickMushrooms(2, 0) && !FoodRules.pickMushrooms(8, 0) && !FoodRules.pickMushrooms(2, 8),
                "mushrooms picked on the way with few meals, until there are enough for stew");
        helper.succeed();
    }
}

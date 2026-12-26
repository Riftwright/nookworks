package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.nookworks.dev.bot.BotRules;
import dev.nookworks.dev.bot.path.Abilities;
import dev.nookworks.dev.bot.path.Goal;
import dev.nookworks.dev.bot.path.Move;
import dev.nookworks.dev.bot.path.PathWorld;
import dev.nookworks.dev.bot.path.Pathfinder;
import dev.nookworks.dev.bot.path.Step;
import dev.nookworks.feature.Elevators;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModTravel;
import dev.nookworks.registry.ModWoods;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * The agent walker's planner (dev tooling: the agent client's player that walks, climbs, swims, bridges and digs its
 * own way about), on small courses built in the arena: each way of getting about found where it is needed, and the
 * walker kept from what it must not do (a long fall, lava, a build it may not break, a door it cannot open).
 */
final class BotPathTests {
    private BotPathTests() {}

    static void register() {
        test("bot_path_walks_round_a_wall", BotPathTests::aroundWall);
        test("bot_path_wall_cells_are_no_floor", BotPathTests::wallNoFloor);
        test("bot_path_ghost_floor_and_seen_empty", BotPathTests::ghostFloor);
        // the walker's natural ground (client Bot.natural) is #substrate_overworld: in 26.3 #dirt has no grass blocks
        test("bot_path_ground_tag_holds_grass", h -> {
            for (var b : new net.minecraft.world.level.block.Block[] {Blocks.DIRT, Blocks.GRASS_BLOCK, Blocks.PODZOL, Blocks.MYCELIUM,
                    Blocks.COARSE_DIRT, Blocks.ROOTED_DIRT, Blocks.MUD, Blocks.MOSS_BLOCK}) {
                check(h, b.defaultBlockState().is(BlockTags.SUBSTRATE_OVERWORLD), b + " is natural ground to dig through");
            }
            check(h, !Blocks.GRASS_BLOCK.defaultBlockState().is(BlockTags.DIRT), "#dirt alone would miss grass blocks (26.3)");
            h.succeed();
        });
        test("bot_path_climbs_a_ladder", BotPathTests::ladder);
        test("bot_path_steps_up_diagonally", BotPathTests::diagonalUp);
        test("bot_path_swims_across_deep_water", BotPathTests::swim);
        test("bot_path_jumps_up_block_steps", BotPathTests::steps);
        test("bot_path_walks_slabs_without_jumping", BotPathTests::slabs);
        test("bot_path_never_falls_too_far", BotPathTests::longFall);
        test("bot_path_goes_round_a_drop_that_hurts", BotPathTests::hurtingDrop);
        test("bot_path_falls_into_water_from_any_height", BotPathTests::fallIntoWater);
        test("bot_path_pillars_up_with_blocks_only", BotPathTests::pillar);
        test("bot_path_bridges_a_gap", BotPathTests::bridge);
        test("bot_path_jumps_a_gap", BotPathTests::parkour);
        test("bot_path_tunnels_natural_stone_not_builds", BotPathTests::tunnel);
        test("bot_path_keeps_out_of_lava", BotPathTests::lava);
        test("bot_path_goes_through_doors_a_hand_opens", BotPathTests::doors);
        test("bot_path_digs_down_safely", BotPathTests::digDown);
        test("bot_path_any_height_means_the_surface", BotPathTests::surface);
        test("bot_path_stopped_search_gives_a_leg", BotPathTests::stoppedLeg);
        test("bot_path_no_long_swim_without_air", BotPathTests::floodedTunnel);
        test("bot_path_failure_says_what_shut_it", BotPathTests::whyNot);
        test("bot_path_rides_elevators", BotPathTests::elevators);
        test("bot_path_does_not_jump_on_an_elevator", BotPathTests::elevatorJump);
        test("bot_path_goes_round_things_on_the_floor", BotPathTests::things);
        test("bot_path_climbs_a_rope", BotPathTests::rope);
        test("bot_path_rests_on_the_friends_floor", BotPathTests::rest);
    }

    /**
     * A search that finds no way says what shut the ways off: blocks not its to break, the bounds it keeps to (the hall's
     * grounds). In solo trial 2 (2026-12-10) a goto to the surface failed with "no way there (4473 places tried)" alone:
     * the hall's grounds held it below y 63, long after the room was done - they hold now only for the hall's work.
     */
    private static void whyNot(GameTestHelper helper) {
        // a shaft walled and capped with planks: none of them its to break
        fill(helper, 0, 1, 0, 6, 4, 6, Blocks.STONE.defaultBlockState());
        fill(helper, 2, 1, 2, 4, 4, 4, Blocks.OAK_PLANKS.defaultBlockState());
        fill(helper, 3, 1, 3, 3, 3, 3, Blocks.AIR.defaultBlockState());
        Pathfinder walled = search(helper, naturalDigger(), new BlockPos(3, 1, 3), new BlockPos(5, 5, 5));
        check(helper, walled.runToEnd() == Pathfinder.Status.FAILED && walled.whyNot().contains("not its to break - oak_planks"),
                "walled in by planks: says so (" + walled.whyNot() + ")");
        // control: the same shaft in stone is dug out of
        fill(helper, 2, 1, 2, 4, 4, 4, Blocks.STONE.defaultBlockState());
        fill(helper, 3, 1, 3, 3, 3, 3, Blocks.AIR.defaultBlockState());
        Pathfinder stone = search(helper, naturalDigger(), new BlockPos(3, 1, 3), new BlockPos(5, 5, 5));
        check(helper, stone.runToEnd() == Pathfinder.Status.FOUND, "in stone: dug out of, " + show(helper, stone.path()));
        // a dug stair up, open all the way, past the top of the grounds it keeps to
        fill(helper, 0, 1, 0, 6, 4, 6, Blocks.AIR.defaultBlockState());
        for (int i = 0; i < 4; i++) {
            fill(helper, 1 + i, 1, 3, 1 + i, 1 + i, 3, Blocks.STONE.defaultBlockState());
        }
        Abilities kept = Abilities.walkOnly();
        kept.bounds = BoundingBox.fromCorners(helper.absolutePos(new BlockPos(0, 0, 0)), helper.absolutePos(new BlockPos(6, 3, 6)));
        kept.boundsWhat = "the hall's grounds";
        Pathfinder low = new Pathfinder(new PathWorld(helper.getLevel(), kept), helper.absolutePos(new BlockPos(0, 1, 3)),
                Goal.at(helper.absolutePos(new BlockPos(4, 5, 3))));
        check(helper, low.runToEnd() != Pathfinder.Status.FOUND && low.whyNot().contains("outside the hall's grounds"),
                "kept below the top: says it was the hall's grounds (" + low.whyNot() + ")");
        expect(helper, Abilities.walkOnly(), new BlockPos(0, 1, 3), new BlockPos(4, 5, 3), true); // control: up the stair
        check(helper, dev.nookworks.dev.bot.BotRules.keepToHall(true) && !dev.nookworks.dev.bot.BotRules.keepToHall(false),
                "the hall's grounds held only for its own dig or resume");
        helper.succeed();
    }

    // ---- courses

    /** {@code goto X Z}: a hill with a cave under it, the column over both - the hill's top, not the cave's floor. */
    private static void surface(GameTestHelper helper) {
        fill(helper, 2, 1, 3, 6, 3, 6, Blocks.STONE.defaultBlockState());
        fill(helper, 4, 1, 3, 4, 2, 5, Blocks.AIR.defaultBlockState()); // the cave, its mouth facing the start
        helper.setBlock(new BlockPos(2, 1, 1), Blocks.STONE);
        fill(helper, 2, 1, 2, 2, 2, 2, Blocks.STONE.defaultBlockState()); // steps up the hill's side
        var level = helper.getLevel();
        BlockPos column = helper.absolutePos(new BlockPos(4, 0, 5));
        Goal.Cells open = (x, y, z) -> dev.nookworks.dev.bot.BotRules.onSurface(level, x, y, z,
                level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z), st -> st.is(Blocks.STONE));
        Abilities ab = Abilities.walkOnly();
        ab.bounds = BoundingBox.fromCorners(helper.absolutePos(new BlockPos(0, 0, 0)), helper.absolutePos(new BlockPos(6, 9, 6)));
        BlockPos from = helper.absolutePos(new BlockPos(2, 1, 0));
        Pathfinder anyCell = new Pathfinder(new PathWorld(level, ab), from, Goal.columnNear(column.getX(), column.getZ(), 0.0));
        check(helper, anyCell.runToEnd() == Pathfinder.Status.FOUND && last(helper, anyCell).getY() == 1,
                "the plain column goal ends in the cave (the course is as meant): " + show(helper, anyCell.path()));
        Pathfinder onTop = new Pathfinder(new PathWorld(level, ab), from, Goal.columnNear(column.getX(), column.getZ(), 0.0, open));
        check(helper, onTop.runToEnd() == Pathfinder.Status.FOUND && last(helper, onTop).getY() == 4,
                "on the hill's top: " + show(helper, onTop.path()));
        helper.succeed();
    }

    /** A tunnel round two sides of the arena, flooded: longer than a breath, it is not swum; dry, it is walked. */
    private static void floodedTunnel(GameTestHelper helper) {
        fill(helper, 0, 1, 0, 6, 3, 6, Blocks.STONE.defaultBlockState());
        fill(helper, 0, 1, 0, 6, 2, 0, Blocks.WATER.defaultBlockState());
        fill(helper, 6, 1, 0, 6, 2, 6, Blocks.WATER.defaultBlockState());
        fill(helper, 0, 1, 0, 0, 2, 0, Blocks.AIR.defaultBlockState());
        fill(helper, 6, 1, 6, 6, 2, 6, Blocks.AIR.defaultBlockState());
        List<Step> wet = expect(helper, Abilities.walkOnly(), new BlockPos(0, 1, 0), new BlockPos(6, 1, 6), false);
        fill(helper, 1, 1, 0, 6, 2, 0, Blocks.AIR.defaultBlockState());
        fill(helper, 6, 1, 1, 6, 2, 5, Blocks.AIR.defaultBlockState());
        expect(helper, Abilities.walkOnly(), new BlockPos(0, 1, 0), new BlockPos(6, 1, 6), true);
        helper.succeed();
    }

    /**
     * A wall cell (Abilities.wall: the hall's end wall row over a dug-out section) is no way in and no floor: a platform's
     * edge with air past it, the air marked wall, is not a place to stand. As bedrock it was a floor, and NookAI walked
     * out over the dug-out section and fell (2026-11-22).
     */
    private static void wallNoFloor(GameTestHelper helper) {
        fill(helper, 0, 1, 0, 6, 3, 2, Blocks.STONE.defaultBlockState()); // the platform, its top at y 3, its edge at z 2
        int wallZ = helper.absolutePos(new BlockPos(0, 0, 3)).getZ();
        Abilities ab = Abilities.walkOnly();
        ab.wall = p -> p.getZ() == wallZ;
        expect(helper, ab, new BlockPos(3, 4, 1), new BlockPos(3, 4, 3), false); // over the marked air: nowhere to stand
        // control: a real block there is a floor, unmarked
        helper.setBlock(new BlockPos(3, 3, 3), Blocks.STONE);
        expect(helper, Abilities.walkOnly(), new BlockPos(3, 4, 1), new BlockPos(3, 4, 3), true);
        helper.succeed();
    }

    /**
     * The eyes' test hook and what their refusal leaves: a phantom floor (Abilities.ghost) over a trench is walked over by
     * the planner - #3's wrong rule (a floor where there was none) made on purpose - and the trench's cells walled off, as
     * a step refused for the eyes walls them, send it round again.
     */
    private static void ghostFloor(GameTestHelper helper) {
        fill(helper, 0, 3, 0, 6, 3, 6, Blocks.STONE.defaultBlockState()); // the floor, its top at y 4
        fill(helper, 1, 1, 3, 5, 3, 3, Blocks.AIR.defaultBlockState()); // a trench across it at z 3, open at x 0 and 6
        java.util.Set<BlockPos> floorCells = new java.util.HashSet<>();
        java.util.Set<BlockPos> feetCells = new java.util.HashSet<>();
        for (int x = 1; x <= 5; x++) {
            floorCells.add(helper.absolutePos(new BlockPos(x, 3, 3)));
            feetCells.add(helper.absolutePos(new BlockPos(x, 4, 3)));
        }
        java.util.function.Predicate<List<Step>> overTrench = path -> path.stream().anyMatch(st -> feetCells.contains(st.to()));
        List<Step> round = expect(helper, Abilities.walkOnly(), new BlockPos(3, 4, 1), new BlockPos(3, 4, 5), true);
        check(helper, !overTrench.test(round), "no phantom: round the trench's end, " + show(helper, round));
        Abilities wrong = Abilities.walkOnly();
        wrong.ghost = floorCells::contains;
        List<Step> over = expect(helper, wrong, new BlockPos(3, 4, 1), new BlockPos(3, 4, 5), true);
        check(helper, overTrench.test(over), "the phantom floor: straight over the trench, " + show(helper, over));
        Abilities seen = Abilities.walkOnly();
        seen.ghost = floorCells::contains;
        seen.wall = feetCells::contains;
        List<Step> refused = expect(helper, seen, new BlockPos(3, 4, 1), new BlockPos(3, 4, 5), true);
        check(helper, !overTrench.test(refused), "the cells the eyes saw empty walled: round again, " + show(helper, refused));
        helper.succeed();
    }

    /** A search out of time (a long trip) ends with the best leg so far, not nothing. */
    private static void stoppedLeg(GameTestHelper helper) {
        fill(helper, 0, 1, 3, 5, 2, 3, Blocks.STONE.defaultBlockState());
        Abilities ab = Abilities.walkOnly();
        ab.bounds = BoundingBox.fromCorners(helper.absolutePos(new BlockPos(0, 0, 0)), helper.absolutePos(new BlockPos(6, 9, 6)));
        BlockPos from = helper.absolutePos(new BlockPos(1, 1, 1));
        // a goal far beyond the arena: no search finds it, the nearest cell is the arena's far side
        Pathfinder search = new Pathfinder(new PathWorld(helper.getLevel(), ab), from, Goal.at(helper.absolutePos(new BlockPos(3, 1, 60))));
        search.run(1L);
        Pathfinder.Status status = search.stop();
        check(helper, status == Pathfinder.Status.PARTIAL && !search.path().isEmpty() && last(helper, search).getZ() > 3,
                "a leg past the wall toward the goal: " + status + " " + show(helper, search.path()));
        check(helper, search.stop() == status, "stopping again changes nothing");
        helper.succeed();
    }

    private static BlockPos last(GameTestHelper helper, Pathfinder search) {
        List<Step> path = search.path();
        return path.isEmpty() ? new BlockPos(-1, -1, -1) : rel(helper, path.get(path.size() - 1).to());
    }

    private static void aroundWall(GameTestHelper helper) {
        fill(helper, 0, 1, 3, 5, 3, 3, Blocks.STONE.defaultBlockState());
        List<Step> path = expect(helper, Abilities.walkOnly(), new BlockPos(1, 1, 1), new BlockPos(1, 1, 5), true);
        check(helper, path.stream().allMatch(s -> s.breaks().isEmpty() && !s.placesBlock()), "walked round, nothing broken or set down");
        check(helper, path.stream().anyMatch(s -> rel(helper, s.to()).getX() == 6), "through the gap at the wall's end");
        helper.succeed();
    }

    private static void ladder(GameTestHelper helper) {
        fill(helper, 0, 1, 4, 6, 4, 6, Blocks.STONE.defaultBlockState());
        for (int y = 1; y <= 4; y++) {
            helper.setBlock(new BlockPos(3, y, 3), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, helper.getTestRotation().rotate(Direction.NORTH)));
        }
        List<Step> path = expect(helper, Abilities.walkOnly(), new BlockPos(3, 1, 1), new BlockPos(3, 5, 5), true);
        check(helper, path.stream().filter(s -> s.move() == Move.CLIMB).count() >= 2, "up the ladder: " + show(helper, path));
        helper.succeed();
    }

    private static void swim(GameTestHelper helper) {
        fill(helper, 0, 1, 0, 6, 2, 6, Blocks.STONE.defaultBlockState());
        fill(helper, 0, 1, 3, 6, 2, 3, Blocks.WATER.defaultBlockState());
        List<Step> path = expect(helper, Abilities.walkOnly(), new BlockPos(3, 3, 1), new BlockPos(3, 3, 5), true);
        check(helper, path.stream().anyMatch(s -> rel(helper, s.to()).getZ() == 3
                && helper.getBlockState(rel(helper, s.to())).is(Blocks.WATER)), "through the water: " + path);
        helper.succeed();
    }

    private static void steps(GameTestHelper helper) {
        helper.setBlock(new BlockPos(3, 1, 2), Blocks.STONE);
        fill(helper, 3, 1, 3, 3, 2, 3, Blocks.STONE.defaultBlockState());
        fill(helper, 3, 1, 4, 3, 3, 4, Blocks.STONE.defaultBlockState());
        fill(helper, 0, 1, 5, 6, 3, 6, Blocks.STONE.defaultBlockState());
        List<Step> path = expect(helper, Abilities.walkOnly(), new BlockPos(3, 1, 1), new BlockPos(3, 4, 5), true);
        check(helper, path.stream().filter(s -> s.move() == Move.ASCEND).count() == 3, "three jumps up: " + path);
        helper.succeed();
    }

    private static void slabs(GameTestHelper helper) {
        BlockState slab = Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        fill(helper, 0, 1, 0, 6, 9, 0, Blocks.GLASS.defaultBlockState()); // nothing round the side
        helper.setBlock(new BlockPos(3, 1, 2), slab);
        helper.setBlock(new BlockPos(3, 1, 3), Blocks.STONE);
        helper.setBlock(new BlockPos(3, 2, 4), slab);
        helper.setBlock(new BlockPos(3, 1, 4), Blocks.STONE);
        fill(helper, 0, 1, 5, 6, 2, 6, Blocks.STONE.defaultBlockState());
        Abilities ab = Abilities.walkOnly();
        List<Step> path = expect(helper, ab, new BlockPos(3, 1, 1), new BlockPos(3, 3, 5), true);
        check(helper, path.stream().noneMatch(s -> s.move() == Move.ASCEND), "half a block at a time, no jump: " + path);
        helper.succeed();
    }

    private static void longFall(GameTestHelper helper) {
        fill(helper, 0, 1, 0, 6, 4, 2, Blocks.STONE.defaultBlockState());
        // four blocks down off the platform, and no other way
        Pathfinder search = search(helper, Abilities.walkOnly(), new BlockPos(1, 5, 1), new BlockPos(1, 1, 5));
        check(helper, search.runToEnd() != Pathfinder.Status.FOUND, "no four-block fall: " + search.path());
        helper.succeed();
    }

    /**
     * Down off a ledge four high (one block past the safe fall), with a slow way round by a ledge half way down: the way
     * round, not the drop that hurts. At full health the planner may fall 11 (Bot.abilities), and in trial 4 an ordinary
     * walk down a mountain's side took drops of 4-5 blocks three times, 20 to 17 health, a fall's hurt then costing
     * 8.6 blocks' walk.
     */
    private static void hurtingDrop(GameTestHelper helper) {
        fill(helper, 0, 1, 0, 6, 4, 2, Blocks.STONE.defaultBlockState()); // the ledge, its top at 4
        fill(helper, 1, 4, 0, 6, 4, 2, Blocks.SOUL_SAND.defaultBlockState()); // slow going along its top
        fill(helper, 1, 0, 3, 6, 0, 6, Blocks.SOUL_SAND.defaultBlockState()); // and along the ground below it
        helper.setBlock(new BlockPos(6, 1, 3), Blocks.STONE); // half way down at the far end: down 3, then 1
        Abilities ab = Abilities.walkOnly();
        ab.safeFall = 3.0;
        ab.maxFall = 11.0; // as at full health
        List<Step> path = expect(helper, ab, new BlockPos(0, 5, 1), new BlockPos(0, 1, 5), true);
        double feet = 5.0;
        double worst = 0.0;
        for (Step s : path) {
            worst = Math.max(worst, feet - s.standY());
            feet = s.standY();
        }
        check(helper, worst <= 3.0 + 1e-3, "round by the ledge, no fall past 3 (fell " + worst + "): " + show(helper, path));
        // control: with no way round, the drop is still taken
        helper.setBlock(new BlockPos(6, 1, 3), Blocks.AIR);
        List<Step> only = expect(helper, ab, new BlockPos(0, 5, 1), new BlockPos(0, 1, 5), true);
        check(helper, only.stream().anyMatch(s -> s.move() == Move.DESCEND), "no way round: down the drop, " + show(helper, only));
        helper.succeed();
    }

    private static void fallIntoWater(GameTestHelper helper) {
        fill(helper, 0, 1, 0, 6, 6, 2, Blocks.STONE.defaultBlockState());
        helper.setBlock(new BlockPos(1, 1, 3), Blocks.WATER);
        List<Step> path = expect(helper, Abilities.walkOnly(), new BlockPos(1, 7, 1), new BlockPos(1, 1, 5), true);
        check(helper, path.stream().anyMatch(s -> s.move() == Move.DESCEND && rel(helper, s.to()).equals(new BlockPos(1, 1, 3))),
                "down into the pool: " + path);
        helper.succeed();
    }

    private static void pillar(GameTestHelper helper) {
        fill(helper, 0, 1, 4, 6, 3, 6, Blocks.STONE.defaultBlockState());
        Pathfinder without = search(helper, Abilities.walkOnly(), new BlockPos(3, 1, 1), new BlockPos(3, 4, 5));
        check(helper, without.runToEnd() != Pathfinder.Status.FOUND, "no way up with nothing to build with");
        Abilities ab = Abilities.walkOnly();
        ab.placeBlocks = 8;
        List<Step> path = expect(helper, ab, new BlockPos(3, 1, 1), new BlockPos(3, 4, 5), true);
        check(helper, path.stream().filter(s -> s.move() == Move.PILLAR).count() >= 2, "pillared up: " + show(helper, path));
        helper.succeed();
    }

    private static void bridge(GameTestHelper helper) {
        // too deep a gap to drop into and climb out of
        fill(helper, 0, 1, 0, 6, 5, 1, Blocks.STONE.defaultBlockState());
        fill(helper, 0, 1, 5, 6, 5, 6, Blocks.STONE.defaultBlockState());
        Abilities ab = Abilities.walkOnly();
        ab.placeBlocks = 8;
        List<Step> path = expect(helper, ab, new BlockPos(3, 6, 1), new BlockPos(3, 6, 5), true);
        check(helper, path.stream().filter(s -> s.placesBlock() && s.move() == Move.WALK).count() == 3, "bridged: " + show(helper, path));
        check(helper, path.stream().allMatch(s -> rel(helper, s.to()).getY() == 6), "never down in the gap: " + show(helper, path));
        helper.succeed();
    }

    /** A hillside rising across the grid: with diagonalUp the steps up go across the corners, as a person goes up it;
     *  never past a corner with no room at the step's height (a wall two high beside it). */
    private static void diagonalUp(GameTestHelper helper) {
        fill(helper, 2, 1, 2, 2, 1, 2, Blocks.STONE.defaultBlockState());
        fill(helper, 3, 1, 3, 3, 2, 3, Blocks.STONE.defaultBlockState());
        Abilities plain = Abilities.walkOnly();
        Pathfinder zig = search(helper, plain, new BlockPos(1, 1, 1), new BlockPos(3, 3, 3));
        check(helper, zig.runToEnd() != Pathfinder.Status.FOUND, "steps only corner to corner: no way up without diagonals");
        Abilities ab = Abilities.walkOnly();
        ab.diagonalUp = true;
        List<Step> path = expect(helper, ab, new BlockPos(1, 1, 1), new BlockPos(3, 3, 3), true);
        check(helper, path.size() == 2 && path.stream().allMatch(s -> s.move() == Move.ASCEND), "two steps up across the corners: "
                + show(helper, path));
        // a wall two high beside the first corner: that step up is taken straight
        fill(helper, 2, 1, 1, 2, 3, 1, Blocks.STONE.defaultBlockState());
        List<Step> round = expect(helper, ab, new BlockPos(1, 1, 1), new BlockPos(3, 3, 3), true);
        BlockPos first = round.stream().filter(s -> s.move() == Move.ASCEND).map(s -> rel(helper, s.to())).findFirst().orElse(null);
        check(helper, new BlockPos(2, 2, 2).equals(first) && round.stream().anyMatch(s -> rel(helper, s.to()).equals(new BlockPos(1, 1, 2))),
                "past the wall's corner straight, from beside it: " + show(helper, round));
        helper.succeed();
    }

    private static void parkour(GameTestHelper helper) {
        fill(helper, 0, 1, 0, 6, 3, 2, Blocks.STONE.defaultBlockState());
        fill(helper, 0, 1, 4, 6, 3, 6, Blocks.STONE.defaultBlockState());
        Abilities ab = new Abilities(); // nothing to build with, nothing to break: jump
        List<Step> path = expect(helper, ab, new BlockPos(3, 4, 1), new BlockPos(3, 4, 5), true);
        check(helper, path.stream().anyMatch(s -> s.move() == Move.PARKOUR), "jumped the gap: " + path);
        helper.succeed();
    }

    private static void tunnel(GameTestHelper helper) {
        fill(helper, 0, 1, 3, 6, 9, 3, Blocks.STONE.defaultBlockState());
        Abilities ab = naturalDigger();
        List<Step> path = expect(helper, ab, new BlockPos(3, 1, 1), new BlockPos(3, 1, 5), true);
        check(helper, path.stream().anyMatch(s -> !s.breaks().isEmpty()), "dug through the stone: " + path);
        fill(helper, 0, 1, 3, 6, 9, 3, Blocks.OAK_PLANKS.defaultBlockState());
        Pathfinder build = search(helper, naturalDigger(), new BlockPos(3, 1, 1), new BlockPos(3, 1, 5));
        check(helper, build.runToEnd() != Pathfinder.Status.FOUND, "a wall of planks is somebody's: left whole");
        helper.succeed();
    }

    private static void lava(GameTestHelper helper) {
        fill(helper, 0, 0, 3, 5, 0, 3, Blocks.LAVA.defaultBlockState());
        List<Step> path = expect(helper, new Abilities(), new BlockPos(1, 1, 1), new BlockPos(1, 1, 5), true);
        check(helper, path.stream().allMatch(s -> rel(helper, s.to()).getZ() != 3 || rel(helper, s.to()).getX() == 6),
                "round the lava, not over it: " + path);
        helper.succeed();
    }

    private static void doors(GameTestHelper helper) {
        fill(helper, 0, 1, 3, 6, 9, 3, Blocks.STONE.defaultBlockState());
        door(helper, Blocks.OAK_DOOR.defaultBlockState());
        List<Step> path = expect(helper, Abilities.walkOnly(), new BlockPos(3, 1, 1), new BlockPos(3, 1, 5), true);
        check(helper, path.stream().anyMatch(s -> rel(helper, s.to()).equals(new BlockPos(3, 1, 3))), "through the door: " + path);
        door(helper, Blocks.IRON_DOOR.defaultBlockState());
        Pathfinder iron = search(helper, Abilities.walkOnly(), new BlockPos(3, 1, 1), new BlockPos(3, 1, 5));
        check(helper, iron.runToEnd() != Pathfinder.Status.FOUND, "an iron door wants redstone, not a hand");
        // Nookworks' own: its Dawnwood door as any, its Dock-a-Daemon Door as a wall, shut or open - it lets out elsewhere
        door(helper, ModWoods.DAWNWOOD_DOOR.get().defaultBlockState());
        expect(helper, Abilities.walkOnly(), new BlockPos(3, 1, 0), new BlockPos(3, 1, 6), true);
        for (boolean open : new boolean[] {false, true}) {
            door(helper, ModTravel.DAEMON_DOOR.get().defaultBlockState().setValue(DoorBlock.OPEN, open));
            expect(helper, Abilities.walkOnly(), new BlockPos(3, 1, 0), new BlockPos(3, 1, 6), false);
        }
        helper.succeed();
    }

    /**
     * Two floors with no stair between, one elevator (Nookworks') in each: ridden up and down, and the plan's step ends where
     * the elevator itself sets a player down. NookAI took them for plain blocks and stood below while the player it followed
     * rode up to a laboratory in the sky (the user, 2026-12-25).
     */
    private static void elevators(GameTestHelper helper) {
        BlockPos down = new BlockPos(3, 0, 3);
        BlockPos up = new BlockPos(3, 6, 3);
        fill(helper, 0, 6, 0, 6, 6, 6, Blocks.STONE.defaultBlockState());
        helper.setBlock(down, ModBlocks.ELEVATOR.get());
        helper.setBlock(up, ModBlocks.ELEVATOR.get());
        BlockPos below = new BlockPos(0, 1, 0);
        BlockPos above = new BlockPos(6, 7, 6);
        List<Step> rise = expect(helper, rider(64), below, above, true);
        check(helper, rides(helper, rise).equals(List.of(up.above())), "one ride up: " + show(helper, rise));
        List<Step> fall = expect(helper, rider(64), above, below, true);
        check(helper, rides(helper, fall).equals(List.of(down.above())), "one ride down: " + show(helper, fall));
        // controls: elevators not reckoned with (as before), and out of their reach
        expect(helper, rider(0), below, above, false);
        expect(helper, rider(5), below, above, false);
        expect(helper, rider(6), below, above, true);
        // the plan against the elevator itself: a carpet on the upper one, stood on
        helper.setBlock(up.above(), Blocks.CARPET.red());
        Step ride = expect(helper, rider(64), below, above, true).stream().filter(s -> s.move() == Move.RIDE).findFirst().orElseThrow();
        var player = TransportTests.playerOn(helper, down);
        check(helper, Elevators.tryMove(player, true), "the elevator takes a player up");
        check(helper, player.blockPosition().equals(ride.to()) && Math.abs(player.getY() - ride.standY()) < 1e-3,
                "the player is at " + player.position() + ", the plan said " + ride.to().toShortString() + " at " + ride.standY());
        // something set down over the upper one: no way up
        helper.setBlock(up.above(), Blocks.STONE);
        expect(helper, rider(64), below, above, false);
        // one in between with no room over it is ridden past
        helper.setBlock(up.above(), Blocks.AIR);
        helper.setBlock(new BlockPos(3, 3, 3), ModBlocks.ELEVATOR.get());
        helper.setBlock(new BlockPos(3, 4, 3), Blocks.STONE);
        List<Step> past = expect(helper, rider(64), below, above, true);
        check(helper, rides(helper, past).equals(List.of(up.above())), "past the blocked one: " + show(helper, past));
        helper.succeed();
    }

    /** A step up beside an elevator: gone up from the floor round it, never with a jump off the elevator - that jump is a ride. */
    private static void elevatorJump(GameTestHelper helper) {
        BlockPos pad = new BlockPos(3, 0, 3);
        fill(helper, 0, 1, 4, 6, 1, 6, Blocks.STONE.defaultBlockState());
        fill(helper, 0, 7, 0, 6, 7, 6, Blocks.STONE.defaultBlockState());
        BlockPos from = new BlockPos(3, 1, 1);
        BlockPos to = new BlockPos(3, 2, 5);
        // control: over a plain block, straight on and up
        check(helper, jumpsFrom(helper, expect(helper, rider(64), from, to, true), from, pad.above()), "a plain floor: up from it");
        helper.setBlock(pad, ModBlocks.ELEVATOR.get());
        // control: an elevator with nowhere to go is a floor like any other
        check(helper, jumpsFrom(helper, expect(helper, rider(64), from, to, true), from, pad.above()), "alone: up from it");
        helper.setBlock(new BlockPos(3, 7, 3), ModBlocks.ELEVATOR.get());
        List<Step> path = expect(helper, rider(64), from, to, true);
        check(helper, !jumpsFrom(helper, path, from, pad.above()) && rides(helper, path).isEmpty(), "round it and up: " + show(helper, path));
        // stood on it with a wall on three sides, the step up the only way on: no way (a jump there would not end on the step)
        for (BlockPos wall : new BlockPos[] {new BlockPos(2, 1, 3), new BlockPos(4, 1, 3), new BlockPos(3, 1, 2)}) {
            fill(helper, wall.getX(), 1, wall.getZ(), wall.getX(), 3, wall.getZ(), Blocks.STONE.defaultBlockState());
        }
        fill(helper, 2, 7, 2, 4, 9, 4, Blocks.STONE.defaultBlockState());
        helper.setBlock(new BlockPos(3, 7, 3), ModBlocks.ELEVATOR.get());
        fill(helper, 3, 8, 3, 3, 9, 3, Blocks.AIR.defaultBlockState());
        expect(helper, rider(64), pad.above(), to, false);
        expect(helper, rider(0), pad.above(), to, true); // control
        // and no place to stand and wait on
        BlockPos on = helper.absolutePos(pad.above());
        check(helper, BotRules.onElevator(helper.getLevel(), on.getX(), on.getY(), on.getZ())
                && !BotRules.onElevator(helper.getLevel(), on.getX(), on.getY(), on.getZ() - 2), "on it, and beside it");
        helper.succeed();
    }

    /** Where it stops beside a friend: on their floor, not half way up to it, on the elevator, in the doorway or on a lantern. */
    private static void rest(GameTestHelper helper) {
        helper.setBlock(new BlockPos(3, 7, 3), Blocks.STONE);
        for (int y = 6; y >= 1; y--) {
            helper.setBlock(new BlockPos(3, y, 3), ModBlocks.ROPE.get());
        }
        fill(helper, 4, 4, 2, 6, 4, 4, Blocks.STONE.defaultBlockState());
        helper.setBlock(new BlockPos(5, 5, 2), Blocks.LANTERN);
        helper.setBlock(new BlockPos(6, 4, 2), ModBlocks.ELEVATOR.get());
        helper.setBlock(new BlockPos(5, 5, 4), Blocks.OAK_DOOR);
        int floor = helper.absolutePos(new BlockPos(0, 5, 0)).getY();
        check(helper, rests(helper, 5, 5, 3, floor), "beside them");
        check(helper, !rests(helper, 3, 4, 3, floor) && !rests(helper, 3, 5, 3, floor), "not on the rope to their floor");
        check(helper, rests(helper, 3, 4, 3, null), "on the rope while they climb it themselves");
        check(helper, !rests(helper, 5, 1, 3, floor) && rests(helper, 5, 1, 3, floor - 2), "not under their floor, on a step below it");
        check(helper, !rests(helper, 5, 5, 2, floor) && !rests(helper, 6, 5, 2, floor) && !rests(helper, 5, 5, 4, floor),
                "not on a lantern, an elevator or in a doorway");
        helper.succeed();
    }

    private static boolean rests(GameTestHelper helper, int x, int y, int z, @Nullable Integer floor) {
        BlockPos at = helper.absolutePos(new BlockPos(x, y, z));
        return BotRules.restSpot(helper.getLevel(), at.getX(), at.getY(), at.getZ(), floor);
    }

    /** A rope hung free from a beam, up to a floor beside it: gone up from its foot, and from under its end a block over the floor. */
    private static void rope(GameTestHelper helper) {
        helper.setBlock(new BlockPos(3, 7, 3), Blocks.STONE);
        for (int y = 6; y >= 1; y--) {
            helper.setBlock(new BlockPos(3, y, 3), ModBlocks.ROPE.get());
        }
        fill(helper, 4, 4, 2, 6, 4, 4, Blocks.STONE.defaultBlockState());
        BlockPos below = new BlockPos(0, 1, 3);
        BlockPos above = new BlockPos(6, 5, 3);
        for (int end = 1; end <= 2; end++) {
            List<Step> up = expect(helper, Abilities.walkOnly(), below, above, true);
            check(helper, up.stream().anyMatch(s -> s.move() == Move.WALK && rel(helper, s.to()).equals(new BlockPos(3, 1, 3)))
                    && up.stream().filter(s -> s.move() == Move.CLIMB).count() >= 3, "from the rope's foot, its end at " + end + ": " + show(helper, up));
            expect(helper, Abilities.walkOnly(), above, below, true);
            helper.setBlock(new BlockPos(3, end, 3), Blocks.AIR); // its end a block higher
        }
        // control: its end two blocks over the floor is out of a jump's reach
        expect(helper, Abilities.walkOnly(), below, above, false);
        helper.succeed();
    }

    /** Lanterns, beds, pots on the floor: gone round where there is room, over where there is none, and got off again. */
    private static void things(GameTestHelper helper) {
        BlockPos on = new BlockPos(3, 1, 3);
        helper.setBlock(on, Blocks.LANTERN);
        // stood on it: nine sixteenths up, and there was no way off
        expect(helper, Abilities.walkOnly(), on, new BlockPos(3, 1, 6), true);
        List<Step> round = expect(helper, Abilities.walkOnly(), new BlockPos(3, 1, 1), new BlockPos(3, 1, 5), true);
        check(helper, round.stream().noneMatch(s -> rel(helper, s.to()).equals(on)), "round it: " + show(helper, round));
        // control: with nothing there, straight on
        helper.setBlock(on, Blocks.AIR);
        List<Step> straight = expect(helper, Abilities.walkOnly(), new BlockPos(3, 1, 1), new BlockPos(3, 1, 5), true);
        check(helper, straight.stream().anyMatch(s -> rel(helper, s.to()).equals(on)), "straight on: " + show(helper, straight));
        // in a passage it fills: over it
        helper.setBlock(on, Blocks.LANTERN);
        fill(helper, 0, 1, 3, 2, 3, 3, Blocks.STONE.defaultBlockState());
        fill(helper, 4, 1, 3, 6, 3, 3, Blocks.STONE.defaultBlockState());
        List<Step> over = expect(helper, Abilities.walkOnly(), new BlockPos(3, 1, 1), new BlockPos(3, 1, 5), true);
        check(helper, over.stream().anyMatch(s -> rel(helper, s.to()).equals(on)), "over it: " + show(helper, over));
        // what is a thing, and what a floor
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        for (var b : new net.minecraft.world.level.block.Block[] {Blocks.LANTERN, Blocks.FLOWER_POT, Blocks.CAKE, Blocks.STONECUTTER,
                Blocks.BED.pick(net.minecraft.world.item.DyeColor.RED), ModBlocks.MUG.get()}) {
            helper.setBlock(new BlockPos(1, 1, 1), b);
            check(helper, BotRules.onAThing(helper.getLevel(), at.getX(), at.getY(), at.getZ()), b + " is a thing");
        }
        for (var b : new net.minecraft.world.level.block.Block[] {Blocks.AIR, Blocks.STONE_SLAB,
                Blocks.CARPET.pick(net.minecraft.world.item.DyeColor.RED), Blocks.SNOW, Blocks.SHORT_GRASS}) {
            helper.setBlock(new BlockPos(1, 1, 1), b);
            check(helper, !BotRules.onAThing(helper.getLevel(), at.getX(), at.getY(), at.getZ()), b + " is a floor, or nothing");
        }
        helper.succeed();
    }

    private static Abilities rider(int range) {
        Abilities ab = Abilities.walkOnly();
        ab.elevatorRange = range;
        return ab;
    }

    /** Where the rides of a path end, in the arena's coordinates. */
    private static List<BlockPos> rides(GameTestHelper helper, List<Step> path) {
        return path.stream().filter(s -> s.move() == Move.RIDE).map(s -> rel(helper, s.to())).toList();
    }

    /** Whether a path goes up a step from this very cell. */
    private static boolean jumpsFrom(GameTestHelper helper, List<Step> path, BlockPos start, BlockPos cell) {
        BlockPos at = start;
        for (Step s : path) {
            if (s.move() == Move.ASCEND && at.equals(cell)) {
                return true;
            }
            at = rel(helper, s.to());
        }
        return false;
    }

    private static void digDown(GameTestHelper helper) {
        fill(helper, 0, 1, 0, 6, 3, 6, Blocks.STONE.defaultBlockState());
        Abilities ab = naturalDigger();
        List<Step> path = expect(helper, ab, new BlockPos(3, 4, 3), new BlockPos(3, 1, 3), true);
        check(helper, path.stream().filter(s -> s.move() == Move.DESCEND && !s.breaks().isEmpty()).count() == 3,
                "three blocks dug straight down: " + path);
        // never down into lava
        helper.setBlock(new BlockPos(3, 0, 3), Blocks.LAVA);
        Pathfinder over = search(helper, naturalDigger(), new BlockPos(3, 4, 3), new BlockPos(3, 1, 3));
        check(helper, over.runToEnd() != Pathfinder.Status.FOUND, "no digging down onto lava: " + over.path());
        helper.succeed();
    }

    // ---- helpers

    private static Abilities naturalDigger() {
        Abilities ab = Abilities.walkOnly();
        ab.canBreak = true;
        ab.mayBreak = (state, pos) -> state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.SUBSTRATE_OVERWORLD);
        ab.breakTicks = (state, pos) -> 30.0;
        return ab;
    }

    private static void door(GameTestHelper helper, BlockState door) {
        Direction facing = helper.getTestRotation().rotate(Direction.SOUTH);
        helper.setBlock(new BlockPos(3, 1, 3), door.setValue(DoorBlock.FACING, facing).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        helper.setBlock(new BlockPos(3, 2, 3), door.setValue(DoorBlock.FACING, facing).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    private static void fill(GameTestHelper helper, int x0, int y0, int z0, int x1, int y1, int z1, BlockState state) {
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    helper.setBlock(new BlockPos(x, y, z), state);
                }
            }
        }
    }

    private static BlockPos rel(GameTestHelper helper, BlockPos absolute) {
        return helper.relativePos(absolute);
    }

    /** A path in the arena's own coordinates, for the failure messages. */
    private static String show(GameTestHelper helper, List<Step> path) {
        StringBuilder out = new StringBuilder();
        for (Step s : path) {
            out.append(s.move()).append(' ').append(rel(helper, s.to()).toShortString());
            if (!s.breaks().isEmpty()) {
                out.append(" break");
            }
            if (s.placesBlock()) {
                out.append(" place");
            }
            out.append("; ");
        }
        return out.toString();
    }

    private static Pathfinder search(GameTestHelper helper, Abilities ab, BlockPos from, BlockPos to) {
        ab.bounds = BoundingBox.fromCorners(helper.absolutePos(new BlockPos(0, 0, 0)), helper.absolutePos(new BlockPos(6, 9, 6)));
        return new Pathfinder(new PathWorld(helper.getLevel(), ab), helper.absolutePos(from), Goal.at(helper.absolutePos(to)));
    }

    private static List<Step> expect(GameTestHelper helper, Abilities ab, BlockPos from, BlockPos to, boolean found) {
        Pathfinder search = search(helper, ab, from, to);
        Pathfinder.Status status = search.runToEnd();
        check(helper, (status == Pathfinder.Status.FOUND) == found, "status " + status + " after " + search.expanded()
                + " nodes, " + from.toShortString() + " to " + to.toShortString() + ": " + show(helper, search.path()));
        return search.path();
    }
}

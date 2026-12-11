package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.List;

import dev.nookworks.dev.bot.BotRules;
import dev.nookworks.dev.bot.Hall;
import dev.nookworks.dev.bot.VisionRules;
import dev.nookworks.dev.bot.Ways;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * The agent bot's faults in solo trial 1 (2026-12-09, AI_review/nookai_trial): the false 「ツルハシがこわれちゃった」, a
 * stair down refused by the eyes, its own seals shutting the stair it came down, water shut again and again until it
 * drowned, a "done" with 18 of 396 blocks dug, and looking about while walking that the minute's score missed.
 */
final class BotTrialTests {
    private BotTrialTests() {}

    static void register() {
        test("bot_trial_pickaxe_line_only_when_one_broke", BotTrialTests::pickaxe);
        test("bot_trial_ledge_landing_held_back", BotTrialTests::ledge);
        test("bot_trial_stair_down_not_refused", BotTrialTests::stairDown);
        test("bot_trial_seals_keep_off_its_way_out", BotTrialTests::wayOut);
        test("bot_trial_water_and_air", BotTrialTests::water);
        test("bot_trial_turning_per_metre_scored", BotTrialTests::turning);
        test("bot_trial_steps_faced_one_jump_forward", BotTrialTests::steps);
        test("bot_trial_takes_back_what_it_set_down", BotTrialTests::takeBack);
        test("bot_trial_steps_view_on_the_way_line", BotTrialTests::wayLine);
        test("bot_trial_step_up_come_at_square_on", BotTrialTests::squareOn);
        test("bot_trial_table_kept_for_crafts_in_a_row", BotTrialTests::keepForNext);
        test("bot_trial_set_down_never_into_its_body", BotTrialTests::bodyOverlaps);
        test("bot_trial_block_back_thrice_left_alone", BotTrialTests::regrows);
        test("bot_trial_bridge_look_keeps_its_heading", BotTrialTests::bridgeLook);
        test("bot_trial_creeper_run_early_straight_and_through", BotTrialTests::creeperRun);
        test("bot_trial_creeper_fought_or_run_from", BotTrialTests::fightOrFlee);
        test("bot_trial_foes_fought_at_arms_length", BotTrialTests::foes);
        test("bot_trial_foes_round_n", BotTrialTests::foesN);
    }

    /**
     * Round N, from solo trial 5: a phantom chased for 30 s over 83 m; between a creeper and a zombie nine changes of mind
     * in 57 s, and "shut in" on a hillside of steps, the creeper fought with the zombie at its back (-7.5); two zombies
     * -7.5, the other zombie hit it from the side.
     */
    private static void foesN(GameTestHelper helper) {
        double reach = BotRules.MOB_REACH;
        // a flyer: struck as it comes down, never gone after
        check(helper, BotRules.mobMove(3.0, false, true, reach, true) == BotRules.MobMove.HOLD,
                "a phantom out of reach, the swing back: watched, not chased (it ran 83 m after one)");
        check(helper, BotRules.mobMove(1.0, true, true, reach, true) == BotRules.MobMove.STRIKE, "a phantom come down within reach: a blow");
        check(helper, BotRules.mobMove(0.5, true, false, reach, true) == BotRules.MobMove.HOLD, "a phantom close, the swing not back: watched");
        check(helper, BotRules.mobMove(3.0, false, true, reach, false) == BotRules.MobMove.CLOSE, "a zombie out of reach: in, as before");
        check(helper, BotRules.mobWeight(BotRules.Foe.FLYER) == 1.0, "a phantom weighs a zombie's worth");
        // more than one foe close: the step away from the nearest of them (facing +z; 90 is to its right, -x)
        boolean[] all = {true, true, true, true, true};
        check(helper, BotRules.stepAway(0.0F, new double[] {0.0}, new double[] {1.5}, all) == 0, "one foe ahead: straight back");
        int side = BotRules.stepAway(0.0F, new double[] {0.0, 0.0}, new double[] {1.5, -1.5}, all);
        check(helper, side == 3 || side == 4, "a foe ahead and one behind: aside, not back into the one behind (" + side + ")");
        check(helper, BotRules.stepAway(0.0F, new double[] {0.0, -1.2}, new double[] {1.5, -1.0}, all) == 2,
                "a foe ahead and one behind to its right: back to its left");
        check(helper, BotRules.stepAway(0.0F, new double[] {0.0, 0.0}, new double[] {1.5, -1.5}, new boolean[] {true, false, false, false, false}) == -1,
                "only the step back into the other open: it stands");
        // the choice kept for the whole meeting, not per foe
        var zombieAlone = new BotRules.Odds(5.0, 19.0F, 0.0, 0, 1, 1.0, true, false, false);
        var creeperAndZombie = new BotRules.Odds(5.0, 19.0F, 0.0, 1, 1, 1.0, true, false, false);
        check(helper, BotRules.stance(zombieAlone, BotRules.Stance.FLEE, 100, 1, false) == BotRules.Stance.FLEE,
                "running from a creeper and a zombie, changed its mind once: the zombie alone a moment later is still run from");
        check(helper, BotRules.stance(creeperAndZombie, BotRules.Stance.FIGHT, 30, 1, false) == BotRules.Stance.FLEE,
                "fighting a zombie, a creeper come: a new danger, it runs (round M: kept to, six zombie hits)");
        check(helper, BotRules.stance(creeperAndZombie, BotRules.Stance.FIGHT, 30, 1, true) == BotRules.Stance.FIGHT,
                "fighting that creeper already, a zombie come: kept to for the hold");
        // a creeper round a corner still counts
        check(helper, BotRules.creeperCounted(10.0, false, 120), "a creeper seen 6 s ago, 10 off round a corner: still coming");
        check(helper, !BotRules.creeperCounted(10.0, false, 300), "seen 15 s ago: forgotten");
        check(helper, !BotRules.creeperCounted(18.0, false, 20), "18 off: out of it");
        check(helper, BotRules.creeperCounted(9.0, true, Long.MAX_VALUE) && BotRules.creeperCounted(5.0, false, Long.MAX_VALUE),
                "in sight within 12, or within 6: counted");
        check(helper, BotRules.foeCounted(12.0, false, 60, 10.0),
                "a zombie gone behind a hill 3 s ago, 12 off: still counted (the creeper was fought alone and the zombie came up)");
        check(helper, !BotRules.foeCounted(12.0, true, Long.MAX_VALUE, 10.0), "a zombie 12 off, never near: not counted (10 for foes)");
        // room to run over the ground where no straight line runs: the way west, then south through a gap
        for (int x = 0; x <= 6; x++) {
            for (int z = 0; z <= 6; z++) {
                helper.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
            }
        }
        for (int y = 5; y <= 6; y++) {
            for (int x = 2; x <= 6; x++) {
                helper.setBlock(new BlockPos(x, y, 1), Blocks.STONE);
            }
            helper.setBlock(new BlockPos(0, y, 1), Blocks.STONE);
            helper.setBlock(new BlockPos(0, y, 0), Blocks.STONE);
            helper.setBlock(new BlockPos(4, y, 0), Blocks.STONE);
        }
        BlockPos feet = helper.absolutePos(new BlockPos(3, 5, 0));
        var creeper = helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 5, -4.5));
        check(helper, BotRules.fleeLine(helper.getLevel(), feet, creeper.x, creeper.z, BotRules.FLEE_LEG, Float.NaN) == null,
                "no straight line off (the way turns)");
        check(helper, BotRules.fleeRoom(helper.getLevel(), feet, creeper.x, creeper.z),
                "but room over the ground, west and through the gap: not shut in (it fought a creeper with a zombie at its back)");
        for (int y = 5; y <= 6; y++) {
            helper.setBlock(new BlockPos(1, y, 1), Blocks.STONE);
        }
        check(helper, !BotRules.fleeRoom(helper.getLevel(), feet, creeper.x, creeper.z), "the gap shut: shut in");
        helper.succeed();
    }

    /**
     * Round M: other foes than creepers. In round L, after a run from a creeper, a zombie fight cost 8 health (20 to 12):
     * the old fight jumped for the falling blow with a stone axe and came on into the zombie's reach. Now the choice is
     * the creeper's, by the foes' weight together (it ran from a crowd of three only at 10 or less), and the fight keeps
     * out of reach while the swing comes back; a stone sword over a stone axe.
     */
    private static void foes(GameTestHelper helper) {
        // fight or run, by weight: a zombie 1, a skeleton 1.5
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 20.0F, 0.0, 0, 1, 1.0, true, false, false), null, 1000, 0) == BotRules.Stance.FIGHT,
                "one zombie, a stone sword, full health: it fights");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 7.0F, 0.0, 0, 1, 1.0, true, false, false), null, 1000, 0) == BotRules.Stance.FIGHT,
                "one zombie at 7: it fights");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 6.0F, 0.0, 0, 1, 1.0, true, false, false), null, 1000, 0) == BotRules.Stance.FLEE,
                "one zombie at 6: it goes");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 12.0F, 0.0, 0, 3, 3.0, true, false, false), null, 1000, 0) == BotRules.Stance.FLEE,
                "three zombies at 12: it goes (it stood and fought them before, running only at 10 or less)");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 14.0F, 0.0, 0, 3, 3.0, true, false, false), null, 1000, 0) == BotRules.Stance.FIGHT,
                "three zombies at 14: it fights");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 9.0F, 0.0, 0, 2, 2.0, true, false, false), null, 1000, 0) == BotRules.Stance.FLEE,
                "two zombies at 9: it goes");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 8.0F, 0.0, 0, 1, 1.5, true, false, false), null, 1000, 0) == BotRules.Stance.FLEE,
                "a skeleton at 8: out of its sight");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 9.0F, 0.0, 0, 1, 1.5, true, false, false), null, 1000, 0) == BotRules.Stance.FIGHT,
                "a skeleton at 9: it goes for it");
        check(helper, BotRules.stance(new BotRules.Odds(1.0, 20.0F, 0.0, 0, 1, 1.0, true, false, false), null, 1000, 0) == BotRules.Stance.FLEE,
                "bare handed, a zombie: it goes");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 8.0F, 0.0, 0, 1, 1.0, true, false, true), null, 1000, 0) == BotRules.Stance.FLEE,
                "a zombie at 8 at night: it goes");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 8.0F, 0.0, 0, 1, 1.0, true, false, false), null, 1000, 0) == BotRules.Stance.FIGHT,
                "a zombie at 8 by day: it fights");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 10.0F, 0.0, 0, 3, 3.0, true, false, false), BotRules.Stance.FIGHT, 30, 0) == BotRules.Stance.FIGHT,
                "fighting three, down to 10 a moment after choosing: it keeps to it");
        check(helper, BotRules.stance(new BotRules.Odds(1.0, 8.0F, 0.0, 0, 2, 2.0, false, false, false), null, 1000, 0) == BotRules.Stance.FIGHT,
                "shut in with two zombies, bare handed: it fights");
        // the moves (a zombie's reach: a gap of 0.83 between the bodies)
        double reach = BotRules.MOB_REACH;
        check(helper, BotRules.mobMove(2.0, true, true, reach) == BotRules.MobMove.STRIKE, "in reach, the swing back: a blow");
        check(helper, BotRules.mobMove(3.0, false, true, reach) == BotRules.MobMove.CLOSE, "out of reach, the swing back: in at a sprint");
        check(helper, BotRules.mobMove(0.5, true, false, reach) == BotRules.MobMove.BACK,
                "within its reach, the swing not back: back out (the old fight stood there, or jumped in)");
        check(helper, BotRules.mobMove(1.4, true, false, reach) == BotRules.MobMove.BACK, "just past its reach, the swing not back: back, to spare");
        check(helper, BotRules.mobMove(2.5, true, false, reach) == BotRules.MobMove.CIRCLE, "clear of it, the swing not back: round it");
        check(helper, BotRules.mobMove(4.5, false, false, reach) == BotRules.MobMove.HOLD, "well clear, the swing not back: it waits");
        // the weapon: damage and swings a second
        check(helper, BotRules.fightWeapon(new double[] {9.0, 5.0}, new double[] {0.8, 1.6}) == 1,
                "a stone axe and a stone sword: the sword (4 blows 12.5 ticks apart against 3 at 25)");
        check(helper, BotRules.fightWeapon(new double[] {9.0, 4.0}, new double[] {0.8, 1.6}) == 1, "a stone axe and a wooden sword: the sword");
        check(helper, BotRules.fightWeapon(new double[] {1.0, 3.0}, new double[] {4.0, 1.2}) == 1, "bare hands and a stone pickaxe: the pickaxe");
        check(helper, BotRules.fightWeapon(new double[] {1.0, 1.0}, new double[] {4.0, 4.0}) == -1, "nothing but hands: none");
        helper.succeed();
    }

    /**
     * Round L (the user, 2026-12-10: 「状況によって戦うか逃げるか自分で選択できるくらい賢くしてあげてください」): a creeper is
     * fought or run from as a person would choose, not run from every time (trial 4 ran from a following creeper three
     * and four times over, a stone sword in hand). And the fight is a player's: in and a blow from the edge of reach, held
     * off while the swing comes back, and never in once it hisses - out past 7, where its fuse goes out.
     */
    private static void fightOrFlee(GameTestHelper helper) {
        BotRules.Odds sword = new BotRules.Odds(5.0, 20.0F, 0.0, 1, 0, true, false, false);
        check(helper, BotRules.stance(sword, null, 1000, 0) == BotRules.Stance.FIGHT,
                "one creeper, a stone sword, full health, by day: it fights (it ran from every one before)");
        check(helper, BotRules.stance(new BotRules.Odds(1.0, 20.0F, 0.0, 1, 0, true, false, false), null, 1000, 0) == BotRules.Stance.FLEE,
                "bare handed: it runs");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 8.0F, 0.0, 1, 0, true, false, false), null, 1000, 0) == BotRules.Stance.FLEE,
                "health 8: it runs");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 8.0F, 15.0, 1, 0, true, false, false), null, 1000, 0) == BotRules.Stance.FIGHT,
                "health 8 in iron armour (15): it fights");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 20.0F, 0.0, 2, 0, true, false, false), null, 1000, 0) == BotRules.Stance.FLEE,
                "two creepers: it runs");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 20.0F, 0.0, 1, 1, true, false, false), null, 1000, 0) == BotRules.Stance.FLEE,
                "a creeper and a zombie: it runs");
        check(helper, BotRules.stance(new BotRules.Odds(1.0, 6.0F, 0.0, 2, 1, false, false, false), null, 1000, 0) == BotRules.Stance.FIGHT,
                "shut in with no way off: it fights, whatever it holds");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 12.0F, 0.0, 1, 0, true, false, true), null, 1000, 0) == BotRules.Stance.FLEE,
                "health 12 at night: it runs");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 12.0F, 0.0, 1, 0, true, false, false), null, 1000, 0) == BotRules.Stance.FIGHT,
                "health 12 by day: it fights");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 9.0F, 0.0, 1, 0, true, true, false), null, 1000, 0) == BotRules.Stance.FIGHT,
                "health 9 at a job: it fights and goes back to the job");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 9.0F, 0.0, 1, 0, true, false, false), null, 1000, 0) == BotRules.Stance.FLEE,
                "health 9, nothing under way: it runs");
        check(helper, BotRules.stance(new BotRules.Odds(4.0, 11.0F, 0.0, 1, 0, true, false, false), null, 1000, 0) == BotRules.Stance.FLEE,
                "a wooden sword at 11: it runs (a weak weapon wants 2 more)");
        // kept to by a margin and for two seconds: not a run and a fight by turns
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 9.0F, 0.0, 1, 0, true, false, false), BotRules.Stance.FIGHT, 1000, 0) == BotRules.Stance.FIGHT,
                "fighting at 9 (it began at 10 or more): it fights on");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 7.0F, 0.0, 1, 0, true, false, false), BotRules.Stance.FIGHT, 1000, 0) == BotRules.Stance.FLEE,
                "fighting, down to 7: it runs");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 11.0F, 0.0, 1, 0, true, false, false), BotRules.Stance.FLEE, 1000, 0) == BotRules.Stance.FLEE,
                "running at 11: it runs on (12 to turn and fight)");
        check(helper, BotRules.stance(sword, BotRules.Stance.FLEE, 10, 0) == BotRules.Stance.FLEE,
                "half a second after choosing to run: it keeps to it");
        check(helper, BotRules.stance(new BotRules.Odds(5.0, 20.0F, 0.0, 1, 0, false, false, false), BotRules.Stance.FLEE, 10, 0) == BotRules.Stance.FIGHT,
                "running and shut in, however soon: it turns and fights");
        BotRules.Odds bareOpen = new BotRules.Odds(1.0, 20.0F, 0.0, 1, 0, true, false, false);
        check(helper, BotRules.stance(bareOpen, BotRules.Stance.FIGHT, 60, 0) == BotRules.Stance.FLEE,
                "bare handed, fighting where it was shut in, a way off now: it runs");
        check(helper, BotRules.stance(bareOpen, BotRules.Stance.FIGHT, 60, 2) == BotRules.Stance.FIGHT,
                "the same after running and being shut in again: it fights on (ten seconds), not by turns every two");
        check(helper, BotRules.stance(bareOpen, BotRules.Stance.FIGHT, 220, 2) == BotRules.Stance.FLEE, "and after ten seconds: it runs");
        check(helper, BotRules.stanceHealth(10.0F, 0.0) == 10.0 && Math.abs(BotRules.stanceHealth(10.0F, 20.0) - 18.0) < 1e-9,
                "armour 20 counts health 10 as 18");
        // the fight's moves
        check(helper, BotRules.creeperMove(6.0, false, true, false) == BotRules.CreeperMove.CLOSE, "6 off, swing ready: in at a sprint");
        check(helper, BotRules.creeperMove(3.2, true, true, false) == BotRules.CreeperMove.STRIKE, "in reach, ready: a blow");
        check(helper, BotRules.creeperMove(3.2, true, false, false) == BotRules.CreeperMove.BACK, "in reach, the swing not back: a step back");
        check(helper, BotRules.creeperMove(4.0, false, false, false) == BotRules.CreeperMove.BACK, "4 off, the swing not back: held off");
        check(helper, BotRules.creeperMove(6.0, false, false, false) == BotRules.CreeperMove.HOLD, "6 off, the swing not back: it waits");
        check(helper, BotRules.creeperMove(2.5, true, true, true) == BotRules.CreeperMove.STRIKE, "hissing in reach, ready: a blow throws it back");
        check(helper, BotRules.creeperMove(4.0, false, true, true) == BotRules.CreeperMove.BACK,
                "hissing out of reach, ready: back, never in (a blow does not put the fuse out)");
        check(helper, BotRules.creeperMove(2.5, true, false, true) == BotRules.CreeperMove.BACK, "hissing in reach, the swing not back: back");
        check(helper, BotRules.creeperMove(8.0, false, true, true) == BotRules.CreeperMove.HOLD, "hissing 8 off: its fuse goes out, it waits");
        helper.succeed();
    }

    /**
     * Round J: a creeper blew up beside NookAI in three runs of three. Now the run starts as a creeper in sight comes
     * within 7 (or one is lit within 8), goes along a straight line of open ground - aside when straight away is walled,
     * or dips into a trench and climbs out - keeps to the way it ran, takes a new way when held, and lasts until the
     * creeper is past 16 or out of sight past 10 for 3 s. On a stone stage 5 up (a drop off its edge is too deep to run on), NookAI at (3, 5, 0), the creeper
     * 5 to the north: straight away is south (+z).
     */
    private static void creeperRun(GameTestHelper helper) {
        // when to run, and when it is over
        check(helper, BotRules.creeperFlees(6.5, true, 0.0F), "a creeper in sight 6.5 off: run now, before it lights at 3");
        check(helper, !BotRules.creeperFlees(6.5, false, 0.0F), "out of sight at 6.5 (behind a wall, wandering): not yet");
        check(helper, BotRules.creeperFlees(7.5, false, 0.3F), "lit within 8: run");
        check(helper, BotRules.creeperFlees(4.5, false, 0.0F), "within 5, seen or not: run");
        check(helper, !BotRules.creeperFlees(7.5, true, 0.0F), "past 7, not lit: no run yet");
        check(helper, !BotRules.creeperClear(10.0, true, 0.0F, 0), "10 off and in sight, following: the run goes on");
        check(helper, BotRules.creeperClear(16.5, true, 0.0F, 0), "past the 16 it follows from: clear");
        check(helper, !BotRules.creeperClear(11.0, false, 0.0F, 5), "just out of sight past 10: it still goes after it, not yet");
        check(helper, BotRules.creeperClear(11.0, false, 0.0F, BotRules.CREEPER_MEMORY), "out of sight past 10 for 3 s: clear");
        check(helper, !BotRules.creeperClear(9.0, false, 0.0F, BotRules.CREEPER_MEMORY), "out of sight but within 10: not yet");
        // a run to eat in peace goes on past the creeper's reach, and starts again only once it comes within 12 (trial 4, 5c)
        check(helper, !BotRules.creeperClear(20.0, true, 0.0F, 0, dev.nookworks.dev.bot.FoodRules.RUN_CLEAR),
                "a run to eat, the creeper 20 off: on to 24");
        check(helper, BotRules.creeperClear(24.5, true, 0.0F, 0, dev.nookworks.dev.bot.FoodRules.RUN_CLEAR), "past 24: clear to eat");
        check(helper, dev.nookworks.dev.bot.FoodRules.creeperRunToEat(11.0) && !dev.nookworks.dev.bot.FoodRules.creeperRunToEat(13.0),
                "a creeper hanging about 13-16 off is waited out, not run from every two seconds; within 12, a run again");
        // a sprint off an edge: the fall it lands from, not each block down, is what hurts (trial 4, 5b)
        check(helper, BotRules.fleeSafeRun(quarters(0, 0, 0, 0, 0, 0, 0, 0), 28) >= 7.0 - 1e-6, "flat: the whole line");
        check(helper, BotRules.fleeSafeRun(quarters(0, 0, -1, -2, -3, -4, -5, -6), 28) >= 7.0 - 1e-6,
                "one down to one along: it lands every two blocks, unhurt - the whole line");
        check(helper, BotRules.fleeSafeRun(quarters(0, 0, -2, -4, -6, -8, -10, -12), 28) < 2.0,
                "two down to one along: never lands - cut before the slope");
        check(helper, BotRules.fleeSafeRun(quarters(0, 0, 0, -3, -3, -3, -3, -3), 28) >= 7.0 - 1e-6, "a drop of three onto flat: unhurt");
        check(helper, BotRules.fleeSafeRun(quarters(0, 0, 0, -3, -4, -5, -6, -7), 28) < 3.0,
                "a drop of three onto a slope down: it lands six down - cut before the drop");
        check(helper, BotRules.fleeStalled(0.3, BotRules.FLEE_STALL_TICKS), "0.3 on in 8 ticks: held, a new straight way from here");
        check(helper, !BotRules.fleeStalled(2.0, BotRules.FLEE_STALL_TICKS), "2 on in 8 ticks: running");
        check(helper, !BotRules.fleeStalled(0.3, 4), "4 ticks: too soon to tell");
        check(helper, BotRules.awaySide(0.0, 0.0, 0.0, 5.0, 0, 12) && !BotRules.awaySide(0.0, 0.0, 0.0, 5.0, 0, -12),
                "walled in, its way over any ground ends on its own side of the creeper, not past it");
        // the stage
        for (int x = 0; x <= 6; x++) {
            for (int z = 0; z <= 6; z++) {
                helper.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
            }
        }
        BlockPos feet = helper.absolutePos(new BlockPos(3, 5, 0));
        var creeper = helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 5, -4.5));
        BotRules.FleeLine open = BotRules.fleeLine(helper.getLevel(), feet, creeper.x, creeper.z, 6, Float.NaN);
        check(helper, open != null && helper.relativePos(open.end()).equals(new BlockPos(3, 5, 6)) && open.ups() == 0,
                "open ground: straight away, to the stage's far edge (" + (open == null ? "none" : helper.relativePos(open.end()).toShortString()) + ")");
        // ran into a wall that way: the next line keeps 25 off it (trial 4, 5b: the same wall three times in six ticks)
        BotRules.FleeLine other = open == null ? null : BotRules.fleeLine(helper.getLevel(), feet, creeper.x, creeper.z, 6, Float.NaN, open.yaw());
        check(helper, other != null && Math.abs(net.minecraft.util.Mth.wrapDegrees(other.yaw() - open.yaw())) >= BotRules.FLEE_AVOID,
                "after running into a wall: a line 25 or more round from that way");
        // kept to: the way it ran before, 30 off straight, is kept rather than swung back to straight
        BotRules.FleeLine side = BotRules.fleeLine(helper.getLevel(), feet, creeper.x, creeper.z, 6, open == null ? 0.0F : open.yaw() + 30.0F);
        check(helper, side != null && open != null && Math.abs(net.minecraft.util.Mth.wrapDegrees(side.yaw() - open.yaw() - 30.0F)) < 1.0F,
                "the way it ran is kept while open: no zigzag");
        // run as a person runs: on as it turns, sprinting once facing, a quick turn round, a jump at a step up
        check(helper, BotRules.fleeForward(65.0F) && !BotRules.fleeForward(80.0F), "forward once within 70 of the way");
        check(helper, BotRules.fleeSprint(25.0F) && !BotRules.fleeSprint(40.0F), "sprinting once within 30");
        check(helper, BotRules.fleeQuickTurn(120.0F) && !BotRules.fleeQuickTurn(40.0F), "a turn round of more than 60 is quick");
        // drifted off the line while turning round: it heads back onto the line, not straight at the line's end
        BotRules.FleeLine drawn = new BotRules.FleeLine(BlockPos.ZERO, new BlockPos(1, 0, 10), 10.0, 0, 0, 0.0F);
        double[] aim = BotRules.fleeAim(drawn, 1.4, 3.5);
        check(helper, Math.abs(aim[0] - 0.5) < 0.01 && Math.abs(aim[1] - 6.0) < 0.01 && Math.abs(aim[2] - 3.0) < 0.01,
                "0.9 off its line: it heads for the line 2.5 on, not the line's end (" + aim[0] + ", " + aim[1] + ")");
        check(helper, BotRules.fleeBumped(3) && !BotRules.fleeBumped(2), "three ticks against a wall: a new line");
        float runYaw = open == null ? 0.0F : open.yaw();
        check(helper, !BotRules.fleeJump(helper.getLevel(), feet, feet.getX() + 0.5, feet.getZ() + 0.5, runYaw), "level ground ahead: no jump");
        helper.setBlock(new BlockPos(3, 5, 1), Blocks.STONE);
        check(helper, BotRules.fleeJump(helper.getLevel(), feet, feet.getX() + 0.5, feet.getZ() + 0.5, runYaw), "a step up ahead: a jump");
        helper.setBlock(new BlockPos(3, 6, 1), Blocks.STONE);
        check(helper, !BotRules.fleeJump(helper.getLevel(), feet, feet.getX() + 0.5, feet.getZ() + 0.5, runYaw), "a wall two high: no jump");
        helper.setBlock(new BlockPos(3, 5, 1), Blocks.AIR);
        helper.setBlock(new BlockPos(3, 6, 1), Blocks.AIR);
        // a trench straight behind (x 3, z 2..3, a block down): straight away dips and climbs; aside runs flat
        for (int z = 2; z <= 3; z++) {
            helper.setBlock(new BlockPos(3, 4, z), Blocks.AIR);
            helper.setBlock(new BlockPos(3, 3, z), Blocks.STONE);
        }
        BotRules.FleeLine trench = BotRules.fleeLine(helper.getLevel(), feet, creeper.x, creeper.z, 6, Float.NaN);
        check(helper, trench != null && helper.relativePos(trench.end()).getX() != 3 && trench.ups() == 0 && trench.run() >= BotRules.FLEE_MIN_RUN,
                "a trench straight behind: aside over flat ground, not down and up (" + (trench == null ? "none" : helper.relativePos(trench.end()).toShortString()) + ")");
        // a drop of three straight behind (a stairwell's top): aside over flat ground, not down into it
        for (int z = 2; z <= 6; z++) {
            helper.setBlock(new BlockPos(3, 3, z), Blocks.AIR);
            helper.setBlock(new BlockPos(3, 4, z), Blocks.AIR);
            helper.setBlock(new BlockPos(3, 1, z), Blocks.STONE);
        }
        BotRules.FleeLine hole = BotRules.fleeLine(helper.getLevel(), feet, creeper.x, creeper.z, 6, Float.NaN);
        check(helper, hole != null && helper.relativePos(hole.end()).getX() != 3 && hole.run() >= BotRules.FLEE_MIN_RUN,
                "a drop of three straight behind: aside over flat ground, not down into it (" + (hole == null ? "none" : helper.relativePos(hole.end()).toShortString()) + ")");
        for (int z = 2; z <= 6; z++) {
            helper.setBlock(new BlockPos(3, 1, z), Blocks.AIR);
            helper.setBlock(new BlockPos(3, 4, z), Blocks.STONE);
        }
        // a wall two high straight behind (3, 5..6, 2): aside
        for (int z = 2; z <= 3; z++) {
            helper.setBlock(new BlockPos(3, 3, z), Blocks.AIR);
            helper.setBlock(new BlockPos(3, 4, z), Blocks.STONE);
        }
        helper.setBlock(new BlockPos(3, 5, 2), Blocks.STONE);
        helper.setBlock(new BlockPos(3, 6, 2), Blocks.STONE);
        BotRules.FleeLine wall = BotRules.fleeLine(helper.getLevel(), feet, creeper.x, creeper.z, 6, Float.NaN);
        check(helper, wall != null && helper.relativePos(wall.end()).getX() != 3 && wall.run() >= BotRules.FLEE_MIN_RUN,
                "a wall straight behind: aside, a straight run past it (" + (wall == null ? "none" : helper.relativePos(wall.end()).toShortString()) + ")");
        // its last leg ran off to one side (110 round from straight away): on that side past the wall, not back across
        float awayYaw = (float) Math.toDegrees(Math.atan2(-(feet.getX() + 0.5 - creeper.x), feet.getZ() + 0.5 - creeper.z));
        BotRules.FleeLine onward = BotRules.fleeLine(helper.getLevel(), feet, creeper.x, creeper.z, 6, awayYaw - 110.0F);
        check(helper, onward != null && net.minecraft.util.Mth.wrapDegrees(onward.yaw() - awayYaw) < 0.0F,
                "after a leg off to one side, on that side, not back across (" + (onward == null ? "none" : onward.yaw() - awayYaw) + ")");
        // the ground behind falls two to one along (5 to 3 to 1), all across the stage: no line down it at a sprint
        helper.setBlock(new BlockPos(3, 5, 2), Blocks.AIR);
        helper.setBlock(new BlockPos(3, 6, 2), Blocks.AIR);
        for (int x = 0; x <= 6; x++) {
            helper.setBlock(new BlockPos(x, 4, 2), Blocks.AIR);
            helper.setBlock(new BlockPos(x, 2, 2), Blocks.STONE);
            for (int z = 3; z <= 6; z++) {
                helper.setBlock(new BlockPos(x, 4, z), Blocks.AIR);
            }
        }
        BotRules.FleeLine slope = BotRules.fleeLine(helper.getLevel(), feet, creeper.x, creeper.z, 6, Float.NaN);
        check(helper, slope == null || feet.getY() - slope.end().getY() <= 3,
                "a slope two down to one along behind: no run down it (" + (slope == null ? "none" : helper.relativePos(slope.end()).toShortString()) + ")");
        // walled in two high all round: no straight way (the planner's way, any ground, is left)
        for (int x = 2; x <= 4; x++) {
            for (int y = 5; y <= 6; y++) {
                helper.setBlock(new BlockPos(x, y, 1), Blocks.STONE);
            }
        }
        for (int y = 5; y <= 6; y++) {
            helper.setBlock(new BlockPos(2, y, 0), Blocks.STONE);
            helper.setBlock(new BlockPos(4, y, 0), Blocks.STONE);
        }
        check(helper, BotRules.fleeLine(helper.getLevel(), feet, creeper.x, creeper.z, 6, Float.NaN) == null, "walled in: no straight way");
        helper.succeed();
    }

    /**
     * Trial 4: a step down of 2 onto a mountain's ledge landed 6-7 down, a jump up a step went over it into a gully, and a
     * stair's step down onto a floor it set over that gully went past it and in - the keys pressed on past each landing.
     * A landing with a drop past it more than 3 under the start is a ledge, and the keys hold back over it.
     */
    private static void ledge(GameTestHelper helper) {
        var level = helper.getLevel();
        // a platform (stand 5), a landing two down (stand 3), and nothing past it to the floor (stand 1)
        for (int x = 0; x <= 1; x++) {
            helper.setBlock(new BlockPos(x, 4, 3), Blocks.STONE);
        }
        helper.setBlock(new BlockPos(2, 2, 3), Blocks.STONE);
        BlockPos from = helper.absolutePos(new BlockPos(1, 5, 3));
        BlockPos down = helper.absolutePos(new BlockPos(2, 3, 3));
        check(helper, BotRules.ledgeLanding(level, from, down, from.getY()), "down 2 onto a ledge, a drop of 2 more past it: a ledge");
        helper.setBlock(new BlockPos(3, 2, 3), Blocks.STONE);
        helper.setBlock(new BlockPos(4, 2, 3), Blocks.STONE);
        check(helper, !BotRules.ledgeLanding(level, from, down, from.getY()), "ground past the landing at its height, two on: no ledge");
        helper.setBlock(new BlockPos(3, 2, 3), Blocks.AIR);
        helper.setBlock(new BlockPos(4, 2, 3), Blocks.AIR);
        helper.setBlock(new BlockPos(3, 3, 3), Blocks.STONE);
        helper.setBlock(new BlockPos(3, 4, 3), Blocks.STONE);
        check(helper, !BotRules.ledgeLanding(level, from, down, from.getY()), "a wall past the landing stops the body: no ledge");
        helper.setBlock(new BlockPos(3, 3, 3), Blocks.AIR);
        helper.setBlock(new BlockPos(3, 4, 3), Blocks.AIR);
        // a rim a block wide past the landing, at its height, and the drop past that: still a ledge (a body slides over it)
        helper.setBlock(new BlockPos(3, 2, 3), Blocks.STONE);
        helper.setBlock(new BlockPos(2, 2, 3), Blocks.AIR);
        helper.setBlock(new BlockPos(2, 3, 3), Blocks.STONE);
        helper.setBlock(new BlockPos(3, 3, 3), Blocks.STONE);
        helper.setBlock(new BlockPos(3, 2, 3), Blocks.AIR);
        BlockPos rimmed = helper.absolutePos(new BlockPos(2, 4, 3));
        check(helper, BotRules.ledgeLanding(level, from, rimmed, from.getY()),
                "a step down with a rim a block wide past it and a drop past the rim: a ledge (the stair by the gully)");
        helper.setBlock(new BlockPos(2, 3, 3), Blocks.AIR);
        helper.setBlock(new BlockPos(3, 3, 3), Blocks.AIR);
        // a stair down a slope, one a step: the next step one lower is no ledge
        helper.setBlock(new BlockPos(2, 2, 3), Blocks.AIR);
        helper.setBlock(new BlockPos(2, 3, 3), Blocks.STONE);
        helper.setBlock(new BlockPos(3, 2, 3), Blocks.STONE);
        helper.setBlock(new BlockPos(4, 1, 3), Blocks.STONE);
        BlockPos step = helper.absolutePos(new BlockPos(2, 4, 3));
        check(helper, !BotRules.ledgeLanding(level, from, step, from.getY()), "down a slope a step at a time: no ledge");
        helper.setBlock(new BlockPos(3, 2, 3), Blocks.AIR);
        check(helper, BotRules.ledgeLanding(level, from, step, from.getY()),
                "a stair's step over a gully (nothing past it to the floor, 4 under the start): a ledge");
        // the keys onto one
        check(helper, BotRules.ledgeKeys(-0.8, 0.0, true, 0.1, 0.0F) == 1, "short of the edge: forward");
        check(helper, BotRules.ledgeKeys(-0.25, 0.0, true, 0.15, 0.0F) == 0, "at the edge, moving: let go, off it slowly");
        check(helper, BotRules.ledgeKeys(-0.25, 0.0, true, 0.0, 0.0F) == 1, "stopped short of going off: a tap forward");
        check(helper, BotRules.ledgeKeys(0.1, 0.0, false, 0.2, 0.0F) == -1, "in the air past the landing's middle: back");
        check(helper, BotRules.ledgeKeys(-0.6, 0.0, false, 0.2, 0.0F) == 1, "jumped up at a step, short of it: on to it");
        check(helper, BotRules.ledgeKeys(0.4, 0.0, true, 0.1, 0.0F) == -1, "landed past the middle: a step back");
        check(helper, BotRules.ledgeKeys(-0.8, 0.0, true, 0.1, 90.0F) == 0, "the view still turning to the step's way: no forward yet");
        // trial K's jump up onto a ridge over the gully: at a walk, beside the line, it slid along the riser and fell 12
        check(helper, BotRules.ledgeKeys(-0.8, 0.0, true, 0.22, 0.0F) == 0, "near the edge at a walk: let go, slower first");
        check(helper, BotRules.ledgeKeys(-1.5, 0.0, true, 0.22, 0.0F) == 1, "well short of the edge at a walk: on");
        check(helper, BotRules.ledgeKeys(-0.8, 0.5, true, 0.05, 0.0F) == 0, "off the line on the ground: onto the line first");
        check(helper, BotRules.ledgeKeys(-0.04, -0.95, false, 0.2, 0.0F) == 0,
                "in the air a block beside the landing, along it level: no back key (it pushed the body further off)");
        check(helper, BotRules.ledgeSide(-0.95, -0.13, false) == -1, "beside the line on the left, drifting further: right");
        check(helper, BotRules.ledgeSide(0.3, 0.0, true) == 1, "right of the line: left");
        check(helper, BotRules.ledgeSide(0.1, 0.0, true) == 0, "near the line: no side key");
        check(helper, BotRules.ledgeSide(-0.22, -0.035, true) == -1, "a little left and drifting left, on the ground: right");
        helper.succeed();
    }

    /** The feet's heights every quarter block along a line, from heights a block apiece. */
    private static int[] quarters(int... perBlock) {
        int[] q = new int[perBlock.length * 4];
        for (int i = 0; i < q.length; i++) {
            q[i] = perBlock[i / 4];
        }
        return q;
    }

    /** Solo trial 2's 27-minute loop: a cell broken the third time within five minutes is left alone, with why; gravel
     *  and sand falling in block after block is not that; nor breaks far apart. No job goes on minutes without headway. */
    private static void regrows(GameTestHelper helper) {
        check(helper, !BotRules.regrows(2, 400, false), "broken twice: dug again");
        check(helper, BotRules.regrows(3, 440, false), "the third time in 22 s (the loop's pace): left alone");
        check(helper, BotRules.regrows(148, 400, false), "and every time after");
        check(helper, !BotRules.regrows(3, 440, true), "gravel falling into the same cell: dug on");
        check(helper, !BotRules.regrows(3, BotRules.REGROW_WINDOW + 1, false), "three breaks over more than five minutes: dug on");
        check(helper, BotRules.regrowWhy(true, true, false).startsWith("lava and water meet"), "a cobblestone maker named as such");
        check(helper, BotRules.regrowWhy(false, false, true).contains("its own steps"), "its own block set back by its own way");
        check(helper, !BotRules.regrowWhy(true, false, false).contains("lava and water"), "lava alone is not a maker");
        check(helper, !BotRules.noHeadway(BotRules.NO_HEADWAY_DIG, BotRules.NO_HEADWAY_DIG), "two minutes on one step: not yet");
        check(helper, BotRules.noHeadway(BotRules.NO_HEADWAY_DIG + 1, BotRules.NO_HEADWAY_DIG), "past two minutes: the stair gives up");
        check(helper, BotRules.NO_HEADWAY_DIG <= 2400 && BotRules.NO_HEADWAY_WALK <= 3600, "never the 27 minutes of the loop");
        helper.succeed();
    }

    /** Setting a bridge's block down, the face it goes against is behind the feet and two blocks down: it looks there by
     *  pitch alone, still facing ahead - and that look is within the 25 degrees the click waits for. */
    private static void bridgeLook(GameTestHelper helper) {
        // walking east on the block at x 0..1, sneaking 0.22 past its edge: eyes at x 1.22, 1.27 up; the face at x 1, 0.5 down
        double ex = 1.22;
        double ey = 1.27;
        double hx = 1.0;
        double hy = -0.5;
        float pitch = (float) -Math.toDegrees(Math.atan2(hy - ey, Math.abs(hx - ex)));
        double along = hx - ex;
        check(helper, BotRules.keepHeading(pitch, along), "the edge's face behind the feet, " + Math.round(pitch) + " degrees down: the heading kept");
        // the look ahead at that pitch against the true bearing (back west): the angle between them
        double rp = Math.toRadians(pitch);
        net.minecraft.world.phys.Vec3 ahead = new net.minecraft.world.phys.Vec3(Math.cos(rp), -Math.sin(rp), 0.0);
        net.minecraft.world.phys.Vec3 want = new net.minecraft.world.phys.Vec3(hx - ex, hy - ey, 0.0).normalize();
        double degrees = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, ahead.dot(want)))));
        check(helper, degrees < 25.0, "the look ahead is " + Math.round(degrees) + " degrees off the face: within the click's 25");
        check(helper, !BotRules.keepHeading(45.0F, -0.5), "a block behind at 45 degrees: turned to");
        check(helper, !BotRules.keepHeading(80.0F, 0.3), "ahead and steep: looked at straight, as before");
        helper.succeed();
    }

    /** A6c: the cell before a step up is reached only in line with the step, and the body is steered to a point on that
     *  line just short of the cell's middle - not along the step's face. */
    private static void squareOn(GameTestHelper helper) {
        // a step east: from the cell at (0.5, 0.5) to (1.5, 0.5)
        double[] a = BotRules.acrossStep(0.7, 0.85, 0.5, 0.5, 1.5, 0.5);
        check(helper, Math.abs(Math.abs(a[0]) - 0.35) < 1e-9 && Math.abs(a[1] - 0.2) < 1e-9, "beside the face: 0.35 across, 0.2 along");
        check(helper, Math.abs(BotRules.acrossStep(0.2, 0.6, 0.5, 0.5, 1.5, 0.5)[0]) <= BotRules.STEP_APPROACH_ACROSS,
                "a tenth across: in line");
        double[] q = BotRules.approachPoint(0.5, 0.5, 1.5, 0.5);
        check(helper, Math.abs(q[0] - 0.2) < 1e-9 && Math.abs(q[1] - 0.5) < 1e-9, "steered to 0.3 short of the middle, on the line");
        // in line only if it stays in line at its speed across
        check(helper, BotRules.squareOn(0.1, 0.0) && !BotRules.squareOn(0.1, 0.12) && BotRules.squareOn(0.15, -0.1)
                && !BotRules.squareOn(0.3, -0.1), "in line: across and a few ticks on");
        // coming onto the line fast enough to get there with the keys let go
        check(helper, BotRules.coastOnto(0.4, -0.12) && !BotRules.coastOnto(0.4, -0.02) && !BotRules.coastOnto(0.1, 0.02)
                && BotRules.coastOnto(-0.35, 0.1), "let go onto the line");
        // the keys' bearing: forward alone within 22.5 of the step, else forward and a side key at 45; a hillside's first
        // step 63 round goes 18 off with them, past the 5 that turns the view
        check(helper, BotRules.keyAngle(15.0F) == 0.0F && BotRules.keyAngle(-63.0F) == -45.0F && BotRules.keyAngle(40.0F) == 45.0F
                && Math.abs(63.0F - BotRules.keyAngle(63.0F)) > BotRules.STEP_KEYS_OFF, "the keys' bearing");
        // a diagonal step: across is measured from the diagonal
        double[] d = BotRules.acrossStep(0.5, 1.0, 0.5, 0.5, 1.5, 1.5);
        check(helper, Math.abs(Math.abs(d[0]) - Math.sqrt(0.125)) < 1e-9, "a diagonal step's line");
        // come from beside the face (north of the line, moving south along it): the point lies behind and to the side
        double[] fromSide = {0.75, -0.1};
        double bearing = Math.toDegrees(Math.atan2(-(q[0] - fromSide[0]), q[1] - fromSide[1]));
        check(helper, bearing > 0.0 && bearing < 90.0, "from beside the face, the way to the point leads away from it: " + (int) bearing);
        helper.succeed();
    }

    /** Up a hillside the view keeps the way's general line: a zigzag or a one-block jog does not move it, a corner does
     *  once near; a step is turned to only as it begins, and the keys keep at a step begun with the view on the way
     *  (A6's walks: up steps turned 26-32 degrees each against 15). */
    private static void wayLine(GameTestHelper helper) {
        double r = BotRules.WAY_LINE_REACH;
        double w = BotRules.WAY_LINE_WIDTH;
        // a zigzag east and south: the line is the diagonal through it all
        double[] zx = {1.5, 1.5, 2.5, 2.5, 3.5, 3.5};
        double[] zz = {0.5, 1.5, 1.5, 2.5, 2.5, 3.5};
        check(helper, BotRules.wayLine(0.5, 0.5, zx, zz, r, w) == 5, "a zigzag: the line on to its sixth cell, the diagonal");
        // straight on with one block's jog: the line stays within 15 degrees of straight on
        double[] jx = {0.5, 0.5, 1.5, 1.5, 1.5, 1.5};
        double[] jz = {1.5, 2.5, 2.5, 3.5, 4.5, 5.5};
        int k = BotRules.wayLine(0.5, 0.5, jx, jz, r, w);
        check(helper, k == 5 && Math.toDegrees(Math.atan2(jx[k] - 0.5, jz[k] - 0.5)) < 15.0, "a one-block jog: the line hardly moves");
        // a corner three on: the line leans 20 degrees at most toward it, then cuts in round it once near
        double[] cx = {0.5, 0.5, 0.5, 1.5, 2.5, 3.5};
        double[] cz = {1.5, 2.5, 3.5, 3.5, 3.5, 3.5};
        int c = BotRules.wayLine(0.5, 0.5, cx, cz, r, w);
        check(helper, c >= 2 && Math.toDegrees(Math.atan2(cx[c] - 0.5, cz[c] - 0.5)) < 20.0, "a corner three on: the line nearly straight on");
        double[] nx = {0.5, 1.5, 2.5, 3.5};
        double[] nz = {3.5, 3.5, 3.5, 3.5};
        int nk = BotRules.wayLine(0.5, 2.5, nx, nz, r, w);
        check(helper, nk >= 1 && Math.toDegrees(Math.atan2(nx[nk] - 0.5, nz[nk] - 2.5)) >= 45.0, "a block from the corner: the line cuts round it");
        // a zigzag east and south seen from before its first jog: the line already up the slope (south-east)
        double[] gx = {2.5, 2.5, 3.5, 3.5};
        double[] gz = {0.5, 1.5, 2.5, 3.5};
        int g = BotRules.wayLine(0.5, 0.5, gx, gz, r, w);
        double ga = Math.toDegrees(Math.atan2(gx[g] - 0.5, gz[g] - 0.5));
        check(helper, ga > 30.0 && ga < 60.0, "before a zigzag's jog: the line up the slope, " + (int) ga);
        check(helper, BotRules.wayLine(0.5, 0.5, new double[] {0.6}, new double[] {0.6}, r, w) == -1, "nothing off the body: no line");
        // the turn to a step: as it begins past 60 off the way, once begun only past 80 off the view
        check(helper, !BotRules.stepTurnIn(50.0F, true) && BotRules.stepTurnIn(65.0F, true), "as a step begins: turned to past 60");
        check(helper, !BotRules.stepTurnIn(65.0F, false) && BotRules.stepTurnIn(-85.0F, false), "once begun: only past 80");
        // the keys at a step 75 degrees round: nothing at the faced reach, forward and the side key at the way's
        double dx = -Math.sin(Math.toRadians(75.0));
        double dz = Math.cos(Math.toRadians(75.0));
        check(helper, BotRules.stepKeys(dx, dz, 0.0F, BotRules.STEP_KEYS_REACH) == 0, "faced reach: a step 75 round gets no keys");
        check(helper, BotRules.stepKeys(dx, dz, 0.0F, BotRules.STEP_KEYS_REACH_ON_WAY) == (BotRules.KEY_FORWARD | BotRules.KEY_RIGHT),
                "begun on the way: forward and the side key toward it, never the side key alone");
        // the bearing kept: a line within 20 of it does not move the view, a turn of the way does, the way's end keeps it
        check(helper, BotRules.holdLine(-45.0F, -18.0F) == -45.0F && BotRules.holdLine(-45.0F, -10.0F) == -10.0F,
                "the held line: kept within 30, taken past it");
        check(helper, BotRules.holdLine(170.0F, -165.0F) == 170.0F, "the held line: kept across north");
        check(helper, BotRules.holdLine(-45.0F, Float.NaN) == -45.0F && BotRules.holdLine(Float.NaN, 30.0F) == 30.0F,
                "the way's end keeps the held line; the first line is taken");
        // the jump at a straight step east (cell 0,0), its west face 0.8 off: only with the body carried over the face in line,
        // counting the slide along it while the feet rise; never at its corner or a side; a diagonal step from its corner
        check(helper, !BotRules.stepInLine(0, 0, -0.8, 0.6, 0.0, 0.21, 1, 0), "moving along the face: no jump, however in line");
        check(helper, BotRules.stepInLine(0, 0, -0.8, 0.5, 0.2, 0.02, 1, 0), "moving into the face in line: the jump");
        check(helper, !BotRules.stepInLine(0, 0, -0.8, 0.5, 0.1, 0.15, 1, 0), "carried past the middle by the time it gets over: no jump");
        check(helper, !BotRules.stepInLine(0, 0, -0.5, 0.55, 0.08, 0.07, 1, 0), "into the face but sliding along it as it rises: no jump");
        check(helper, !BotRules.stepInLine(0, 0, -0.5, 0.5, 0.05, 0.08, 1, 0), "more along the face than into it: no jump");
        check(helper, BotRules.stepInLine(0, 0, -0.3, 0.6, 0.0, 0.0, 1, 0) && !BotRules.stepInLine(0, 0, -0.3, 0.9, 0.0, 0.0, 1, 0),
                "against the face: by where it is");
        check(helper, !BotRules.stepInLine(0, 0, -0.4, 1.05, 0.1, 0.0, 1, 0) && BotRules.stepInLine(0, 0, -0.4, -0.4, 0.1, 0.1, 1, 1),
                "a corner: only a diagonal step is gone up from it");
        check(helper, !BotRules.stepInLine(0, 0, 0.5, -0.5, 0.0, 0.2, 1, 0), "a straight step east: not from its north side");
        // against the face, in line but still sliding along it: no jump until the slide is spent (A6c)
        check(helper, !BotRules.stepInLine(0, 0, -0.3, 0.64, 0.0, 0.1, 1, 0) && BotRules.stepInLine(0, 0, -0.3, 0.64, 0.0, -0.05, 1, 0),
                "against the face: not while the slide along it would take it onto the block beside");
        // a step too far round: the view turns only so far as brings it 45 round, toward it from where the view was
        check(helper, BotRules.stepTurnTo(-94.0F, -78.5F) == -49.0F && BotRules.stepTurnTo(100.0F, 70.0F) == 55.0F,
                "the turn to a step: to 45 short of it, where forward and a side key go straight at it");
        // a stair up begins with the view as it is when the line is near it, else on the line
        check(helper, BotRules.startLine(-28.0F, -40.0F) == -28.0F && BotRules.startLine(-28.0F, -45.0F) == -45.0F
                && BotRules.startLine(175.0F, -172.0F) == 175.0F && BotRules.startLine(10.0F, Float.NaN) == 10.0F,
                "a stair's start: the view kept within 15 of the line");
        helper.succeed();
    }

    /** Crafts and smelts in a row share the table and furnace one of them set down: taken back once the run ends (solo
     *  trial 2: the table picked up between the stone pickaxe and the stone axe, and the axe lost). */
    private static void keepForNext(GameTestHelper helper) {
        check(helper, BotRules.keepForNext(true, 2.0, 24.0), "the next job a craft, the table beside it: left standing");
        check(helper, !BotRules.keepForNext(false, 2.0, 24.0), "the next job not a craft or smelt, or none queued: taken back now");
        check(helper, !BotRules.keepForNext(true, 30.0, 24.0), "the next craft too far off to look for it: taken back now");
        check(helper, BotRules.keepForNext(true, 24.0, 24.0), "at the edge of its reach: still left");
        helper.succeed();
    }

    /** A block is never set down into a cell its own body reaches into (solo trial 2: on a ledge's edge at x -19.29, the
     *  ledge's top -19 63 -29 chosen for the table, and 80 s waited on a block the game refuses). */
    private static void bodyOverlaps(GameTestHelper helper) {
        double w = 0.3;
        double h = 1.8;
        check(helper, BotRules.bodyOverlaps(-19.29, 63.0, -28.5, w, h, -19, 63, -29),
                "trial 2: its body reaches 0.01 into -19 63 -29: not there");
        check(helper, !BotRules.bodyOverlaps(-19.29, 63.0, -28.5, w, h, -18, 63, -29), "a cell further on: free");
        check(helper, BotRules.bodyOverlaps(-19.35, 63.0, -28.5, w, h, -19, 63, -29),
                "0.05 short of the cell: within the margin round the body, not there");
        check(helper, !BotRules.bodyOverlaps(-19.45, 63.0, -28.5, w, h, -19, 63, -29), "0.15 short: free");
        check(helper, BotRules.bodyOverlaps(-19.29, 63.0, -28.5, w, h, -20, 64, -29), "the head's cell: not there");
        check(helper, !BotRules.bodyOverlaps(-19.29, 63.0, -28.5, w, h, -20, 62, -29), "the cell under its feet: not the body's");
        check(helper, !BotRules.bodyOverlaps(-19.29, 63.0, -28.5, w, h, -20, 65, -29), "the cell over its head: not the body's");
        check(helper, BotRules.bodyOverlaps(0.5, 64.0, 0.5, w, 1.5, 0, 65, 0) && !BotRules.bodyOverlaps(0.5, 64.0, 0.5, w, 1.5, 1, 65, 0),
                "crouched: its own cell and the one over it, the next free");
        helper.succeed();
    }

    /** A furnace or crafting table a step set down for itself is taken back when the step ends, but by home (round F's
     *  review: a furnace left at nearly every meal cooked in the field). */
    private static void takeBack(GameTestHelper helper) {
        check(helper, BotRules.takeBack(Double.POSITIVE_INFINITY), "no home: taken back");
        check(helper, BotRules.takeBack(30.0), "a meal cooked 30 blocks from home: the furnace taken back");
        check(helper, !BotRules.takeBack(10.0) && !BotRules.takeBack(BotRules.KEEP_BY_HOME),
                "set down by home: it stays, the home's own");
        check(helper, BotRules.takeBack(BotRules.KEEP_BY_HOME + 0.5), "just past the home's grounds: taken back");
        helper.succeed();
    }

    /**
     * A6 (the user, 2026-12-09: 「階段や普通の道は、まっすぐ登ってほしい…前向いたまま一回ジャンプすれば済むはず」): the view held
     * along a step's own way, the forward key alone once it faces it, and the glances while planning kept near the way
     * it faced - not walking on from each other into a turn round.
     */
    private static void steps(GameTestHelper helper) {
        double[] east = BotRules.stepLook(0.5, 0.5, 1, 0, 2.0);
        check(helper, east != null && Math.abs(east[0] - 3.5) < 1e-9 && Math.abs(east[1] - 0.5) < 1e-9,
                "a step east, the body in line: the view on the way two blocks past the step's middle");
        double[] aside = BotRules.stepLook(0.5, 1.4, 1, 0, 2.0);
        // the body most of a block aside (the trial's one-wide gap): the line runs back through the step's middle
        check(helper, aside != null && Math.abs((aside[1] - 0.5) * (1.5 - 0.5) - (aside[0] - 1.5) * (0.5 - 1.4)) < 1e-9
                && aside[1] < 0.5, "a body a block aside: the view on the line through the step's middle, not along the way");
        check(helper, BotRules.stepLook(1.5, 0.6, 1, 0, 2.0) == null, "on the step's middle: no way to face");
        // the view due south (yaw 0, +z); the step's middle ahead, ahead and to one side, to the side, behind
        check(helper, BotRules.stepKeys(0.0, 2.0, 0.0F) == BotRules.KEY_FORWARD, "the step ahead: the forward key alone");
        int diag = BotRules.stepKeys(1.0, 1.0, 0.0F);
        check(helper, (diag & BotRules.KEY_FORWARD) != 0 && Integer.bitCount(diag) == 2,
                "45 degrees round: forward and the side key toward it (a person's diagonal walk)");
        check(helper, BotRules.stepKeys(1.0, 0.0, 0.0F) == 0 && BotRules.stepKeys(-1.0, 0.0, 0.0F) == 0,
                "the step square to a side: no key at all - never a side key alone; the view turns first");
        check(helper, BotRules.stepKeys(0.0, -1.0, 0.0F) == 0 && BotRules.stepKeys(0.3, -0.5, 0.0F) == 0,
                "the step behind, near or not: never the back key");
        check(helper, BotRules.stepKeys(0.0, 2.0, 90.0F) == 0 && BotRules.stepKeys(-2.0, 0.0, 90.0F) == BotRules.KEY_FORWARD,
                "turned a quarter (yaw 90, facing -x): the same, by the view");
        check(helper, !BotRules.stepTurnIn(45.0F) && !BotRules.stepTurnIn(-55.0F),
                "a step 45-55 degrees round from the view (a hillside's zigzag): the view stays on the way, the keys reach it");
        check(helper, BotRules.stepTurnIn(80.0F) && BotRules.stepTurnIn(-150.0F),
                "a step further round than the forward key reaches, or behind: faced (never gone up sideways or backwards)");
        // the step's cell x 1..2, z 0..1
        check(helper, BotRules.stepInLine(1, 0, 0.7, 0.5) && BotRules.stepInLine(1, 0, 0.7, 0.3),
                "coming at it from the west within a hand's width of its middle: in line, the jump may go");
        check(helper, !BotRules.stepInLine(1, 0, 0.7, 0.8),
                "nearly half a block aside (beside a notch's step): not yet - the keys bring it in line first");
        check(helper, BotRules.stepInLine(1, 0, 1.5, -0.3) && !BotRules.stepInLine(1, 0, 1.1, -0.3),
                "coming from the north (a corner cut on the way): in line by its own face, not by the way's last cell");
        check(helper, BotRules.stepInLine(1, 0, 0.8, -0.2), "at its corner: in line (the planner keeps a corner move clear)");
        // the eyes' minute: turning per metre on steps counted (A6 with A5)
        check(helper, VisionRules.looksRight(0, 0, 0, 0, 0.0, 0, 8.0, 20.0) == 100, "steps faced, 20 deg/m on them: unmarked");
        check(helper, VisionRules.looksRight(0, 0, 0, 0, 0.0, 0, 8.0, 40.0) == 85, "40 deg/m on steps: 15 off");
        check(helper, VisionRules.looksRight(0, 0, 0, 0, 0.0, 0, 8.0, 200.0) == 80, "turning round at every step: at most 20 off");
        check(helper, VisionRules.looksRight(0, 0, 0, 0, 0.0, 0, 8.0, -1.0) == 100, "too little on steps to count: nothing off");
        check(helper, Math.abs(BotRules.glance(0.0F, 30.0F) - 30.0F) < 1e-4, "a glance within reach: where it was wanted");
        check(helper, Math.abs(BotRules.glance(0.0F, 120.0F) - BotRules.GLANCE_MAX) < 1e-4, "a glance far round: only so far");
        check(helper, Math.abs(BotRules.glance(170.0F, -170.0F) - 190.0F) < 1e-4, "across the back of the circle: the short way");
        // glances wanted ever further round (the detector's box each time off the last view) stay within reach of the way
        float view = 0.0F;
        float most = 0.0F;
        for (int i = 0; i < 12; i++) {
            view = BotRules.glance(0.0F, view + 45.0F);
            most = Math.max(most, Math.abs(view));
        }
        check(helper, most <= BotRules.GLANCE_MAX + 1e-4, "twelve glances each off the last: never past the reach, no turn round ("
                + most + ")");
        helper.succeed();
    }

    /** Only a job that needs a pickaxe, only after one broke, and the line for what happened. */
    private static void pickaxe(GameTestHelper helper) {
        check(helper, BotRules.pickaxeRemake(false, true, false) == null, "a log job: no pickaxe made, nothing said, even with one broken");
        check(helper, BotRules.pickaxeRemake(true, false, false) == null, "never had one (the trial's bare-handed start): nothing said");
        check(helper, "ツルハシがこわれちゃった、新しいの作るね！".equals(BotRules.pickaxeRemake(true, true, false)), "broke in a stone job: said so");
        check(helper, "ツルハシがすり減っちゃった、新しいの作るね！".equals(BotRules.pickaxeRemake(true, true, true)),
                "worn out (kept, not used): said as it is");
        helper.succeed();
    }

    /** The eyes read a stair block's lower half as no floor: never a veto there, nor on the way being followed down. */
    private static void stairDown(GameTestHelper helper) {
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.STONE.defaultBlockState());
        helper.setBlock(new BlockPos(2, 1, 1), Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST));
        helper.setBlock(new BlockPos(3, 1, 1), Blocks.OAK_SLAB.defaultBlockState());
        helper.setBlock(new BlockPos(4, 1, 1), Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
        var level = helper.getLevel();
        check(helper, VisionRules.wholeTop(level, helper.absolutePos(new BlockPos(1, 1, 1))), "a stone floor: whole");
        check(helper, !VisionRules.wholeTop(level, helper.absolutePos(new BlockPos(2, 1, 1))), "a stair block: not whole on top");
        check(helper, !VisionRules.wholeTop(level, helper.absolutePos(new BlockPos(3, 1, 1))), "a bottom slab: not whole");
        check(helper, VisionRules.wholeTop(level, helper.absolutePos(new BlockPos(4, 1, 1))), "a top slab: whole");
        check(helper, !VisionRules.wholeTop(level, helper.absolutePos(new BlockPos(5, 1, 1))), "air: no floor at all");
        long now = 5_000_000L;
        VisionRules.Floor seen = new VisionRules.Floor(10, 5, 20, 1, 1, "E", now);
        check(helper, VisionRules.vetoStep(seen, 10, 5, 20, now, false, false), "seen empty on a whole floor: refused, as before");
        check(helper, !VisionRules.vetoStep(seen, 10, 5, 20, now, true, false), "seen empty over a stair block: goes ahead");
        check(helper, !VisionRules.vetoStep(seen, 10, 5, 20, now, false, true), "a step of the stair it follows down: goes ahead");
        VisionRules.Floor lava = new VisionRules.Floor(10, 5, 20, 1, 1, "L", now);
        check(helper, VisionRules.vetoStep(lava, 10, 5, 20, now, true, true), "lava seen: refused all the same");
        check(helper, !VisionRules.vetoStep(seen, 10, 5, 20, now + VisionRules.MAX_AGE_MS + 1, false, false), "stale: nothing refused");
        helper.succeed();
    }

    /** Its own stair's room, and a hall's seals kept off it (the trial's stair ran down past the hall's ceiling). */
    private static void wayOut(GameTestHelper helper) {
        Ways ways = new Ways();
        String stair = ways.begin("stair", new BlockPos(0, 70, 0));
        ways.append(stair, new BlockPos(0, 69, 1));
        ways.append(stair, new BlockPos(0, 68, 2));
        check(helper, ways.onWay(new BlockPos(0, 68, 2)) && ways.onWay(new BlockPos(0, 69, 2)) && ways.onWay(new BlockPos(0, 70, 2)),
                "a step's cell, its head and the head's room on the way down");
        check(helper, !ways.onWay(new BlockPos(0, 71, 2)) && !ways.onWay(new BlockPos(1, 68, 2)) && !ways.onWay(new BlockPos(0, 67, 2)),
                "not over that, beside it or under it");
        ways.append(stair, new BlockPos(0, 67, 3));
        check(helper, ways.onWay(new BlockPos(0, 67, 3)), "a step added later is on it too");

        // a hall whose top layer's first column is open, with the way it came by in the ceiling over it
        for (BlockPos p : BlockPos.betweenClosed(0, 1, 0, 6, 8, 6)) {
            helper.setBlock(p, Blocks.STONE.defaultBlockState());
        }
        var level = helper.getLevel();
        BlockPos lo = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockPos hi = helper.absolutePos(new BlockPos(5, 6, 5));
        Hall h = new Hall(Hall.Box.of(lo.getX(), lo.getY(), lo.getZ(), hi.getX(), hi.getY(), hi.getZ()), Direction.SOUTH, Direction.EAST);
        List<BlockPos> opened = h.moves.get(0).open();
        for (BlockPos p : opened) {
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        }
        int top = hi.getY();
        BlockPos stairCell = h.cell(1, top + 1, 0); // its stair, over the ceiling
        BlockPos otherHole = h.cell(-1, top - 1, 0); // a cave in the side wall
        BlockPos source = h.cell(0, top + 1, 0); // a source in its way: still filled
        level.setBlock(stairCell, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(otherHole, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(source, Blocks.WATER.defaultBlockState(), 3);
        java.util.Set<BlockPos> way = java.util.Set.of(stairCell, source);
        List<BlockPos> all = h.toSeal(level, opened);
        check(helper, all.contains(stairCell) && all.contains(otherHole), "with no way known: both holes filled (as before): " + all);
        List<BlockPos> kept = h.toSeal(level, opened, way::contains);
        check(helper, !kept.contains(stairCell), "its way out is not filled: " + kept);
        check(helper, kept.contains(otherHole), "a cave beside still is: " + kept);
        check(helper, kept.contains(source), "a source standing in its way is filled all the same: " + kept);
        helper.succeed();
    }

    /** Air sooner under cover; water shut round one spot again and again left be. */
    private static void water(GameTestHelper helper) {
        check(helper, !BotRules.needsAir(200, true, false) && BotRules.needsAir(200, true, true),
                "two thirds of its air, rock over the water (the trial's hole under the floor): out now");
        check(helper, BotRules.needsAir(100, true, false) && !BotRules.needsAir(100, false, true), "low anywhere under water; never above it");
        check(helper, !BotRules.needsAir(250, true, true), "plenty of air: on");
        check(helper, !BotRules.waterKeepsComing(BotRules.SHUT_GIVE_UP - 1) && BotRules.waterKeepsComing(BotRules.SHUT_GIVE_UP),
                "shut " + BotRules.SHUT_GIVE_UP + " times round one spot (the trial's 3, 2, 3, 2, 3): left be");
        helper.succeed();
    }

    /** The minute's score counts the view's turning per metre walked: the trial's walks scored 90-100. */
    private static void turning(GameTestHelper helper) {
        check(helper, VisionRules.looksRight(0, 0, 0, 0, 0.0, 0, -1.0) == 100, "too little walked to count: no change");
        check(helper, VisionRules.looksRight(0, 0, 0, 0, 0.0, 0, 6.0) == 100, "a winding way, 6 degrees a metre: fine");
        int land = VisionRules.looksRight(0, 0, 0, 0, 0.0, 0, 748.0 / 54.0);
        int sea = VisionRules.looksRight(0, 0, 0, 0, 0.0, 0, 2107.0 / 51.0);
        check(helper, land < 95 && land > 80, "the trial's land walk, 13.9 degrees a metre: marked down a little: " + land);
        check(helper, sea == 60, "the trial's swim, 41 degrees a metre: 40 off at most: " + sea);
        check(helper, VisionRules.looksRight(1, 1, 0, 0, 0.0, 0) == VisionRules.looksRight(1, 1, 0, 0, 0.0, 0, -1.0), "the old count unchanged");
        helper.succeed();
    }
}

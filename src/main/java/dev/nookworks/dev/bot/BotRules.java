package dev.nookworks.dev.bot;

import java.util.List;
import java.util.function.Predicate;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * DEVELOPMENT ONLY: the agent bot's (dev.nookworks.client.dev.bot.Bot) judgements that need no game to be made - kept
 * here, out of the client package, so the GameTests check them headlessly (BotRulesTests).
 */
public final class BotRules {
    private BotRules() {}

    /** Three hearts: below this it stops fighting (it fought a skeleton down to 1.5 health with apples in its bag, and
     *  died, beside the user on 2026-10-21). */
    public static final float LOW_HEALTH = 6.0F;
    /** How near a mob must be for it to back off rather than stop to eat. */
    public static final double BACK_OFF_FROM = 10.0;
    /** Once eating, how near a mob must come to stop it (nearer than {@link #BACK_OFF_FROM}: a mob hovering at the edge
     *  turned it from eating to running and back every few ticks). */
    public static final double STOP_EATING_FROM = 5.0;

    public enum Survive {
        /** Healthy enough: fight, work, as it was. */
        CARRY_ON,
        /** Hurt, a mob near: get away from it first. */
        BACK_OFF,
        /** Hurt, nothing near: eat to heal. */
        EAT,
        /** Hurt, cornered (backing off just failed): stand and fight, nothing better to do. */
        FIGHT
    }

    /**
     * What to do about its health. {@code threat}: the distance to the nearest hostile mob (infinite: none);
     * {@code canEat}: there is food it can eat now (hungry enough, or a golden apple); {@code cornered}: backing off just
     * failed; {@code doing}: what it is at now (BACK_OFF running, EAT eating, else CARRY_ON) - kept to until done unless
     * a mob comes close, so it does not flicker between the two.
     */
    public static Survive survive(float health, double threat, boolean canEat, boolean cornered, Survive doing) {
        if (health > LOW_HEALTH) {
            return Survive.CARRY_ON;
        }
        if (doing == Survive.BACK_OFF) {
            return Survive.BACK_OFF;
        }
        if (threat < (doing == Survive.EAT ? STOP_EATING_FROM : BACK_OFF_FROM)) {
            return cornered ? Survive.FIGHT : Survive.BACK_OFF;
        }
        return canEat || doing == Survive.EAT ? Survive.EAT : Survive.CARRY_ON;
    }

    /**
     * The nearest of {@code mobs} within {@code radius} that {@code eye} can see (its line of sight, eye to eye), or
     * null: each one within reach is looked at, not only the nearest of all. Only the nearest was, before: one nearer
     * and out of sight - in the ground, behind a wall - hid one in plain sight further off, and nothing chased it
     * ({@link FoodRules#chased}). In solo trial 3's world (round I, 2026-12-10), hurt and hungry, with a creeper 12 off
     * in the open and a zombie shut in the ground 10 off, it began a meal at once; with the creeper alone it ran clear
     * first. A mob that cannot be seen from its eyes is not counted: a creeper behind a staircase's side (trial 3's scene
     * 6) is not seen by a person standing there either.
     */
    public static <E extends Entity> @Nullable E nearestInSight(LivingEntity eye, Iterable<? extends E> mobs, double radius) {
        E best = null;
        double bestD = radius * radius;
        for (E mob : mobs) {
            double d = mob.distanceToSqr(eye);
            if (d < bestD && mob != eye && eye.hasLineOfSight(mob)) {
                bestD = d;
                best = mob;
            }
        }
        return best;
    }

    /**
     * Whether to run from a creeper: one that is lit within 8 (its fuse burns while it is within 7 and sees it, and goes
     * off at 1.5 s), one in sight within 7 (it follows what it sees and lights at 3), or any within 5. Only from 5, before:
     * by then the 0.25 s it took to turn round let it come within 3, and it was lit as the run began (round J, 2026-12-10:
     * in solo trial 3's world it blew up beside NookAI in each of three runs on open ground).
     */
    public static boolean creeperFlees(double distance, boolean inSight, float swell) {
        return distance < 5.0 || swell > 0.0F && distance < 8.0 || inSight && distance < 7.0;
    }

    /** What to do about a creeper coming (round L): stand and fight it, or run. */
    public enum Stance { FIGHT, FLEE }

    /**
     * What it sees when a hostile comes: the damage of the weapon it would fight with (bare hands 1), its health and
     * armour, the creepers and the other hostiles about - how many, and how much they weigh together ({@code load},
     * {@link #mobWeight}) - whether it has room to run (a straight line of open ground away, BotRules.fleeLine), a job
     * under way, night.
     */
    public record Odds(double weapon, float health, double armor, int creepers, int others, double load, boolean room,
            boolean working, boolean night) {
        /** Each other hostile weighing one (a zombie's worth). */
        public Odds(double weapon, float health, double armor, int creepers, int others, boolean room, boolean working, boolean night) {
            this(weapon, health, armor, creepers, others, others, room, working, night);
        }
    }

    /** What kind of foe a hostile is, for how much it weighs in a fight ({@link #mobWeight}). */
    public enum Foe {
        /** A zombie, a husk, a drowned, a spider: comes in and hits. */
        MELEE,
        /** A baby zombie, a cave spider: quicker, or poisons. */
        QUICK,
        /** A skeleton, a stray, a bogged: shoots from afar. */
        ARCHER,
        /** A witch: potions. */
        CASTER,
        /** A phantom, a vex: flies, comes down to hit and goes up again (round N). */
        FLYER
    }

    /** How much a foe weighs in a fight, a zombie's worth 1. */
    public static double mobWeight(Foe foe) {
        return switch (foe) {
            case MELEE, FLYER -> 1.0;
            case QUICK, ARCHER -> 1.5;
            case CASTER -> 2.0;
        };
    }

    /**
     * Fight a creeper or run from it, as a person would choose (round L, 2026-12-10, the user: 「状況によって戦うか逃げるか
     * 自分で選択できるくらい賢くしてあげてください」). Shut in with no way off, it fights whatever it holds: a blow pushes the
     * creeper back. Bare handed (under {@link #WEAPON}) it runs: twenty blows would not kill one before its fuse. With
     * company - two creepers, or one and another hostile - it runs: it cannot keep two off at once. Alone with a weapon,
     * it fights while its health, armour counted ({@link #stanceHealth}), is at least {@link #FIGHT_HEALTH}: 4 more at
     * night (more come in the dark), 2 more with a weak weapon (a wooden or gold sword, under 5), 2 less with a job under
     * way (one creeper is dealt with and the job taken up again, not run from for minutes). Once chosen it keeps to it by
     * {@link #STANCE_MARGIN} either way, and for {@link #STANCE_HOLD} ticks unless shut in - {@link #STANCE_HOLD_AGAIN} once it
     * has changed its mind with this creeper ({@code switches}): not a run and a fight by turns (bare handed in a dead end
     * it punched the creeper back, ran as soon as a way showed, was shut in again and punched, every two seconds). {@code
     * now} is what it is doing (null for neither), {@code since} ticks since it last chose.
     */
    public static Stance stance(Odds o, @Nullable Stance now, int since, int switches) {
        return stance(o, now, since, switches, true);
    }

    /**
     * {@link #stance(Odds, Stance, int, int)}, the choice and its changes of mind kept for the whole meeting, whichever
     * foe it was weighed about: in round M they were kept per foe, and between a creeper and a zombie it changed its mind
     * nine times in 57 s (trial 5, scene 8f). But a fight is not kept to where company has come since it was chosen -
     * another foe weighed with company about, or company come up to the one it fights ({@code sameFoe} false for both):
     * a new danger, not a change of mind (round M: kept to, the creeper was fought and the zombie hit it six times).
     */
    public static Stance stance(Odds o, @Nullable Stance now, int since, int switches, boolean sameFoe) {
        if (!o.room()) {
            return Stance.FIGHT;
        }
        boolean company = o.creepers() >= 2 || o.creepers() >= 1 && o.others() >= 1;
        if (now != null && since < (switches == 0 ? STANCE_HOLD : STANCE_HOLD_AGAIN)
                && !(now == Stance.FIGHT && !sameFoe && company)) {
            return now;
        }
        if (o.weapon() < WEAPON || o.creepers() >= 2 || o.creepers() >= 1 && o.others() >= 1) {
            return Stance.FLEE;
        }
        // a creeper as above; other foes by their weight together (round M): one zombie from 7 (above the 6 at which it
        // backs off hurt, BotRules.survive), each zombie's worth more 3 more - three from 13, where it ran from a crowd of
        // three only at 10 or less before - 2 more at night
        double need = (o.creepers() >= 1 ? FIGHT_HEALTH + (o.night() ? 4.0 : 0.0)
                : MOB_HEALTH + MOB_LOAD * Math.max(1.0, o.load()) + (o.night() ? 2.0 : 0.0))
                + (o.weapon() < 5.0 ? 2.0 : 0.0) - (o.working() ? 2.0 : 0.0)
                + (now == Stance.FIGHT ? -STANCE_MARGIN : now == Stance.FLEE ? STANCE_MARGIN : 0.0);
        return stanceHealth(o.health(), o.armor()) >= need ? Stance.FIGHT : Stance.FLEE;
    }

    /** The health it fights other foes from, before their weight ({@link #MOB_LOAD} a zombie's worth). */
    public static final double MOB_HEALTH = 4.0;
    public static final double MOB_LOAD = 3.0;

    /** A move in a fight with a foe that comes in to hit (round M). */
    public enum MobMove {
        /** In, sprinting (and dodging aside, at an archer): the blow that lands sprinting throws it twice as far. */
        CLOSE,
        /** A blow. */
        STRIKE,
        /** Stand, facing it. */
        HOLD,
        /** Round it, sideways, facing it, while the swing comes back. */
        CIRCLE,
        /** A step back, facing it: out of its reach. */
        BACK
    }

    /**
     * The next move against a foe, as a player fights one: a blow only with the swing back to full (no blows half
     * charged, no jumps for the falling blow: in the air it came on into the zombie's reach and took four hits, round L);
     * the blow struck at a sprint from the edge of reach, which throws it back; while the swing comes back, out of its
     * reach ({@code mobReach}, the gap between the bodies within which its own blow lands, {@link #MOB_REACH}) with
     * {@link #MOB_CLEAR} to spare, round it sideways within {@link #MOB_CIRCLE} of that, else standing; in again once the
     * swing is back. {@code gap} is the gap between the two bodies, level, {@code inReach} whether the swing reaches.
     */
    public static MobMove mobMove(double gap, boolean inReach, boolean ready, double mobReach) {
        return mobMove(gap, inReach, ready, mobReach, false);
    }

    /**
     * {@link #mobMove(double, boolean, boolean, double)}; a {@code flyer} (a phantom) is never gone after: it is struck
     * as it comes down within reach and watched otherwise - it chased one for 30 s over 83 m, turning 38.8 deg/m, two
     * blows (trial 5, round N), running about after something out of reach.
     */
    public static MobMove mobMove(double gap, boolean inReach, boolean ready, double mobReach, boolean flyer) {
        if (flyer) {
            return ready && inReach ? MobMove.STRIKE : MobMove.HOLD;
        }
        if (ready) {
            return inReach ? MobMove.STRIKE : MobMove.CLOSE;
        }
        return gap < mobReach + MOB_CLEAR ? MobMove.BACK : gap < mobReach + MOB_CIRCLE ? MobMove.CIRCLE : MobMove.HOLD;
    }

    /**
     * Whether a creeper counts in weighing a fight (round N): in sight within 12 (or within 6, seen or not), or seen in the
     * last {@link #CREEPER_COUNTED} ticks and within 16 - gone round a corner it is still coming. Counted only while in
     * sight, a zombie with a creeper just out of sight was fought, and the creeper came back with the zombie at its side
     * (trial 5, scene 8f). {@code seenAgo} is ticks since it was last in sight (Long.MAX_VALUE for never).
     */
    public static boolean creeperCounted(double d, boolean inSight, long seenAgo) {
        return foeCounted(d, inSight, seenAgo, 12.0);
    }

    /**
     * {@link #creeperCounted} for any foe, in sight within {@code sight} (10 for foes but creepers): a zombie with a
     * creeper, gone behind a hill as it ran, was not counted, the creeper was fought alone, and the zombie came up and hit
     * it four or five times (round N, trial 5's hillside).
     */
    public static boolean foeCounted(double d, boolean inSight, long seenAgo, double sight) {
        return d < sight && (d < 6.0 || inSight) || d < 16.0 && seenAgo <= CREEPER_COUNTED;
    }

    /** How long a creeper out of sight still counts in weighing a fight (ten seconds). */
    public static final long CREEPER_COUNTED = 200;

    /** How long a flyer may stay out of reach before the fight with it is over (it went up: the job is taken up again). */
    public static final int FLYER_LET_GO = 20;

    /** The steps it may take away while the swing comes back, as turns from where it faces (0 ahead, 90 to its right). */
    public static final float[] STEP_AWAY = {180.0F, 135.0F, -135.0F, 90.0F, -90.0F};

    /**
     * With more than one foe close, the step that keeps it furthest from the nearest of them while the swing comes back
     * (round N): an index into {@link #STEP_AWAY}, or -1 to stand. Backing straight away from the one it fought, it
     * backed into the other (two zombies cost 7.5 in trial 5; one costs nothing). {@code yaw} is where it faces, {@code
     * dx}/{@code dz} each foe's place from it, {@code open} whether each step is clear (no drop, no wall).
     */
    public static int stepAway(float yaw, double[] dx, double[] dz, boolean[] open) {
        double stand = nearestOf(0.0, 0.0, dx, dz);
        int best = -1;
        double bestD = stand + 0.15;
        for (int i = 0; i < STEP_AWAY.length; i++) {
            if (!open[i]) {
                continue;
            }
            double h = Math.toRadians(yaw + STEP_AWAY[i]);
            double d = nearestOf(-Math.sin(h) * STEP, Math.cos(h) * STEP, dx, dz);
            if (d > bestD + 1e-9) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    private static final double STEP = 0.8;

    private static double nearestOf(double x, double z, double[] dx, double[] dz) {
        double best = Double.MAX_VALUE;
        for (int i = 0; i < dx.length; i++) {
            best = Math.min(best, Math.hypot(dx[i] - x, dz[i] - z));
        }
        return best;
    }

    /** The gap between the bodies within which a mob's blow lands (Mob's attack box: its own grown by 0.828). */
    public static final double MOB_REACH = 0.83;

    /** How far past its reach it steps back to while the swing comes back. */
    public static final double MOB_CLEAR = 0.8;

    /** Within how far past its reach it rounds the foe sideways while it waits. */
    public static final double MOB_CIRCLE = 2.5;

    /**
     * Which weapon to fight with, of those it has ({@code damage} and attack {@code speed}, swings a second, side by
     * side): the fewest ticks to kill a 20-health foe with blows at full strength, a long swing's waits counted half
     * again - on camera it stands while the swing comes back (round L's stone axe: 24-48 ticks stood a fight). So a stone
     * sword (4 blows 12.5 ticks apart) over a stone axe (3 blows 25 apart). -1 if none.
     */
    public static int fightWeapon(double[] damage, double[] speed) {
        int best = -1;
        double bestCost = Double.MAX_VALUE;
        for (int i = 0; i < damage.length; i++) {
            if (damage[i] <= 1.0 || speed[i] <= 0.0) {
                continue;
            }
            double wait = 20.0 / speed[i];
            double cost = (Math.ceil(20.0 / damage[i]) - 1.0) * wait + 0.5 * wait;
            if (cost < bestCost - 1e-9) {
                bestCost = cost;
                best = i;
            }
        }
        return best;
    }

    /** Health counted for a fight: armour takes off a share of a blast close by (about 4% a point at most, as the game
     *  does for a hit no bigger than twice the armour), so each point counts a twenty-fifth more. */
    public static double stanceHealth(float health, double armor) {
        return health * (1.0 + Math.min(Math.max(armor, 0.0), 20.0) / 25.0);
    }

    /** The health, armour counted, from which it fights a lone creeper with a sword by day. */
    public static final double FIGHT_HEALTH = 10.0;

    /** How much worse or better things must get to change its mind. */
    public static final double STANCE_MARGIN = 2.0;

    /** Ticks it keeps to a choice before weighing it again (but for being shut in). */
    public static final int STANCE_HOLD = 40;

    /** The same once it has changed its mind with this creeper: ten seconds. */
    public static final int STANCE_HOLD_AGAIN = 200;

    /** A move in a fight with a creeper (round L). */
    public enum CreeperMove {
        /** In, sprinting: the blow that lands sprinting throws it twice as far. */
        CLOSE,
        /** A blow. */
        STRIKE,
        /** Stand, facing it. */
        HOLD,
        /** A step back, facing it. */
        BACK
    }

    /**
     * The next move against a creeper, as a player fights one: in at a sprint and a blow from the edge of reach, the
     * creeper thrown back; held off while the swing comes back; and once it hisses, never in - one blow if it is in reach
     * and the swing is ready, else back, out past the 7 at which its fuse goes out (a blow does not put it out: the fuse
     * burns while the creeper is within 7 and sees its target, then goes off at 1.5 s). {@code d} is its distance (feet
     * to feet), {@code inReach} whether the swing reaches its body now, {@code ready} whether the swing is back to full,
     * {@code lit} whether its fuse burns.
     */
    public static CreeperMove creeperMove(double d, boolean inReach, boolean ready, boolean lit) {
        if (lit) {
            return inReach && ready ? CreeperMove.STRIKE : d < CREEPER_FUSE_OUT ? CreeperMove.BACK : CreeperMove.HOLD;
        }
        if (inReach) {
            return ready ? CreeperMove.STRIKE : CreeperMove.BACK;
        }
        if (!ready) {
            return d < CREEPER_HELD_OFF ? CreeperMove.BACK : CreeperMove.HOLD;
        }
        return CreeperMove.CLOSE;
    }

    /** Past this a lit creeper's fuse goes out (SwellGoal: 7 blocks), with a little to spare. */
    public static final double CREEPER_FUSE_OUT = 7.5;

    /** How far a creeper is held off while the swing comes back: it lights at 3. */
    public static final double CREEPER_HELD_OFF = 4.5;

    /** How long (ticks) a creeper goes after what it no longer sees: its target is kept three seconds unseen. */
    public static final int CREEPER_MEMORY = 60;

    /** Whether a run from a creeper is over: it is not lit, and it is past the 16 it follows from, or out of sight past 10
     *  for as long as it keeps an unseen target ({@code unseen} ticks). Not "10 from where the run began", as before:
     *  the creeper had followed, and the run ended with it 5 off. Nor at the moment it went out of sight: it came on round
     *  the corner and a run began again, for the 45 s of each trial (round J). */
    public static boolean creeperClear(double distance, boolean inSight, float swell, int unseen) {
        return creeperClear(distance, inSight, swell, unseen, CREEPER_CLEAR);
    }

    /** Where a run from a creeper ends: past the 16 it follows from. */
    public static final double CREEPER_CLEAR = 16.0;

    /** {@link #creeperClear} past {@code clearAt}: a run to eat in peace goes on to FoodRules.RUN_CLEAR (24), out of the
     *  creeper's reach, as its run from any other mob does - ended at 16, it began again every two seconds while the
     *  creeper hung about 13-16 off, nine runs in 18 s (trial 4, scene 5c). */
    public static boolean creeperClear(double distance, boolean inSight, float swell, int unseen, double clearAt) {
        return swell <= 0.0F && (distance >= clearAt || !inSight && distance >= 10.0 && unseen >= CREEPER_MEMORY);
    }

    /** How many ticks a run from a creeper may go without getting {@link #FLEE_STALL_MOVED} blocks on before it takes a
     *  new straight way from where it is. The walker, sprinting over steps, came off its cells (a block low, past a
     *  step's cell) and stood up to 60 ticks working back to them, and the creeper lit beside it (round J). */
    public static final int FLEE_STALL_TICKS = 8;
    public static final double FLEE_STALL_MOVED = 0.8;

    /** Whether a run from a creeper is held: {@code ticks} since it last looked, {@code moved} blocks across since. */
    public static boolean fleeStalled(double moved, int ticks) {
        return ticks >= FLEE_STALL_TICKS && moved < FLEE_STALL_MOVED;
    }

    /** How near a creeper a planned way may pass only at a great cost: a creeper lights at 3. Within the 7 the planner
     *  kept off, every cell cost the same, and a way from one went round it 1.8 off (round J). */
    public static final double CREEPER_KEEP_OFF = 3.5;
    public static final double CREEPER_KEEP_OFF_COST = 400.0;

    /** Whether cell (x, z) lies on its own side of a creeper at (cx, cz), standing at (mx, mz): a run's way over any ground
     *  ends there, not past the creeper. */
    public static boolean awaySide(double cx, double cz, double mx, double mz, int x, int z) {
        return (x + 0.5 - cx) * (mx - cx) + (z + 0.5 - cz) * (mz - cz) > 0.0;
    }

    /** How far one leg of a run from a creeper reaches, and the least worth taking. */
    public static final int FLEE_LEG = 12;
    public static final double FLEE_MIN_RUN = 4.0;
    /** The ways tried, in degrees off straight away from the creeper: straight first, the sides last. */
    private static final int[] FLEE_TURNS = {0, 30, -30, 60, -60, 90, -90};

    /** A straight run from a creeper: where it ends, how long it is (blocks across), its steps up and down, its yaw. */
    public record FleeLine(BlockPos start, BlockPos end, double run, int ups, int downs, float yaw) {}

    /** How far on along a run's line it heads for (blocks past the point beside it). */
    public static final double FLEE_LOOK = 2.5;

    /** Where a run heads now from (x, z): the point {@link #FLEE_LOOK} on along its line from the point of the line beside
     *  it - back onto the line it checked, not straight at the line's end from wherever it has drifted to: turning round
     *  on the move it came off the line by most of a block and ran into a wall the line had passed (round J). The third
     *  value is how far along the line it is. */
    public static double[] fleeAim(FleeLine line, double x, double z) {
        double sx = line.start().getX() + 0.5;
        double sz = line.start().getZ() + 0.5;
        double ux = -Math.sin(Math.toRadians(line.yaw()));
        double uz = Math.cos(Math.toRadians(line.yaw()));
        double along = (x - sx) * ux + (z - sz) * uz;
        double s = Math.min(Math.max(along, 0.0) + FLEE_LOOK, line.run());
        return new double[] {sx + ux * s, sz + uz * s, along};
    }

    /** Ticks against a wall on the ground before a run takes a new line (a jump at a step up takes it off the ground). */
    public static final int FLEE_BUMP_TICKS = 3;

    public static boolean fleeBumped(int ticks) {
        return ticks >= FLEE_BUMP_TICKS;
    }

    /**
     * The way to run from a creeper at {@code fromX, fromZ}: of the lines straight away and up to 90 degrees off it, the
     * one with the most open ground to run straight along - no wall, no step of two, no drop past 3, no water - each step
     * up, each block down and each turn off straight away counted against it, and the way it ran before ({@code keepYaw}, NaN for
     * none) counted for it, so a run does not zigzag. Null when none runs {@link #FLEE_MIN_RUN} (cornered). The planner's
     * cheapest way 10 off had taken it down into a pit and up its far side, where a step held it for 23 ticks with the
     * creeper lit beside it, and past the end of a step and back toward the creeper (round J). Down is counted by the
     * block, not the step: a line of short drops took it 15 down a stairwell, where no straight line was left.
     */
    public static @Nullable FleeLine fleeLine(BlockGetter level, BlockPos feet, double fromX, double fromZ, int reach, float keepYaw) {
        return fleeLine(level, feet, fromX, fromZ, reach, keepYaw, Float.NaN);
    }

    /** How far round from the way it ran into a wall a new line must be ({@code avoidYaw}): from the same cell the same
     *  line came back, and it ran into the same wall three times in six ticks (trial 4, scene 5b). */
    public static final float FLEE_AVOID = 25.0F;

    /** {@link #fleeLine}, no line within {@link #FLEE_AVOID} of {@code avoidYaw} (NaN for none). Each line is cut short
     *  of a sprint off an edge that would land it hurt ({@link #fleeSafeRun}). */
    public static @Nullable FleeLine fleeLine(BlockGetter level, BlockPos feet, double fromX, double fromZ, int reach, float keepYaw,
            float avoidYaw) {
        dev.nookworks.dev.bot.path.PathWorld w = new dev.nookworks.dev.bot.path.PathWorld(level, dev.nookworks.dev.bot.path.Abilities.walkOnly());
        double ax = feet.getX() + 0.5 - fromX;
        double az = feet.getZ() + 0.5 - fromZ;
        double away = Math.toDegrees(Math.atan2(-ax, az)); // a yaw: 0 faces +z, 90 faces -x
        int n = reach * 4;
        int[] gy = new int[n + 1];
        int[] gx = new int[n + 1];
        int[] gz = new int[n + 1];
        int[] gUps = new int[n + 1];
        int[] gDowns = new int[n + 1];
        int[] gDropped = new int[n + 1];
        FleeLine best = null;
        double bestScore = -Double.MAX_VALUE;
        for (int off : FLEE_TURNS) {
            float yaw = net.minecraft.util.Mth.wrapDegrees((float) (away + off));
            if (!Float.isNaN(avoidYaw) && Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - avoidYaw)) < FLEE_AVOID) {
                continue;
            }
            double dx = -Math.sin(Math.toRadians(yaw));
            double dz = Math.cos(Math.toRadians(yaw));
            int y = feet.getY();
            int lx = feet.getX();
            int lz = feet.getZ();
            int ups = 0;
            int downs = 0;
            int dropped = 0;
            gy[0] = y;
            gx[0] = lx;
            gz[0] = lz;
            gUps[0] = 0;
            gDowns[0] = 0;
            gDropped[0] = 0;
            int last = 0;
            for (int k = 1; k <= n; k++) {
                double s = 0.25 * k;
                int cx = net.minecraft.util.Mth.floor(feet.getX() + 0.5 + dx * s);
                int cz = net.minecraft.util.Mth.floor(feet.getZ() + 0.5 + dz * s);
                if (cx != lx || cz != lz) {
                    int ny = fleeStep(w, lx, lz, y, cx, cz);
                    // across a corner both cells beside it must let it by (no squeeze between two blocks)
                    if (ny != Integer.MIN_VALUE && cx != lx && cz != lz
                            && (fleeStep(w, lx, lz, y, cx, lz) == Integer.MIN_VALUE || fleeStep(w, lx, lz, y, lx, cz) == Integer.MIN_VALUE)) {
                        ny = Integer.MIN_VALUE;
                    }
                    if (ny == Integer.MIN_VALUE) {
                        break;
                    }
                    ups += ny > y ? 1 : 0;
                    downs += ny < y ? 1 : 0;
                    dropped += Math.max(0, y - ny);
                    y = ny;
                    lx = cx;
                    lz = cz;
                }
                gy[k] = y;
                gx[k] = lx;
                gz[k] = lz;
                gUps[k] = ups;
                gDowns[k] = downs;
                gDropped[k] = dropped;
                last = k;
            }
            // no further than a sprint keeps off a hurting fall
            int end = Math.min(last, (int) Math.floor(fleeSafeRun(gy, last) / 0.25 + 1e-6));
            double run = Math.hypot(gx[end] - feet.getX(), gz[end] - feet.getZ());
            if (run < FLEE_MIN_RUN) {
                continue;
            }
            double score = run - 1.0 * gUps[end] - 1.0 * gDropped[end] - Math.abs(off) / 30.0 * 0.75 - fleeTurnCost(yaw, keepYaw)
                    + (!Float.isNaN(keepYaw) && Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - keepYaw)) <= 15.0F ? 2.0 : 0.0);
            if (score > bestScore) {
                bestScore = score;
                best = new FleeLine(feet, new BlockPos(gx[end], gy[end], gz[end]), run, gUps[end], gDowns[end], yaw);
            }
        }
        return best;
    }

    /**
     * Whether it has room to run from a foe at {@code fromX}/{@code fromZ} though no straight line will do ({@link
     * #fleeLine}): over the ground step by step (up or down one, a drop of three at most, as fleeLine steps), on its own
     * side of the foe, within {@link #FLEE_ROOM_REACH}, to somewhere {@link #FLEE_ROOM} further from it. On a hillside of
     * steps no straight line runs, and it judged itself shut in and fought a creeper with a zombie at its back (trial 5,
     * scene 8f) while its run over any ground had taken it away twice already.
     */
    public static boolean fleeRoom(BlockGetter level, BlockPos feet, double fromX, double fromZ) {
        dev.nookworks.dev.bot.path.PathWorld w = new dev.nookworks.dev.bot.path.PathWorld(level, dev.nookworks.dev.bot.path.Abilities.walkOnly());
        double start = Math.hypot(feet.getX() + 0.5 - fromX, feet.getZ() + 0.5 - fromZ);
        java.util.ArrayDeque<int[]> open = new java.util.ArrayDeque<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        open.add(new int[] {feet.getX(), feet.getY(), feet.getZ()});
        seen.add(BlockPos.asLong(feet.getX(), 0, feet.getZ()));
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!open.isEmpty() && seen.size() < 600) {
            int[] at = open.poll();
            if (Math.hypot(at[0] + 0.5 - fromX, at[2] + 0.5 - fromZ) >= start + FLEE_ROOM) {
                return true;
            }
            for (int[] d : dirs) {
                int x = at[0] + d[0];
                int z = at[2] + d[1];
                if (Math.max(Math.abs(x - feet.getX()), Math.abs(z - feet.getZ())) > FLEE_ROOM_REACH
                        || !awaySide(fromX, fromZ, feet.getX() + 0.5, feet.getZ() + 0.5, x, z)
                        || !seen.add(BlockPos.asLong(x, 0, z))) {
                    continue;
                }
                int y = fleeStep(w, at[0], at[2], at[1], x, z);
                if (y != Integer.MIN_VALUE) {
                    open.add(new int[] {x, y, z});
                }
            }
        }
        return false;
    }

    /** How much further from the foe a way over the ground must reach to count as room to run, and within how far. */
    public static final double FLEE_ROOM = 5.0;
    public static final int FLEE_ROOM_REACH = 10;

    /**
     * Whether a step up or down from {@code from} to {@code to} lands where going on past it falls further than a body
     * may fall unhurt from where the step began ({@code startFeet}): on past the landing, along the step's way, no wall
     * to stop it and the ground more than 3 under the start. A body walking off an edge goes on 1.5-2 blocks as it falls
     * two or three: in trial 4 two drops of 2 a walk took down a mountain's side landed 6 and 7 down, a jump up onto a
     * step went over it into a gully, and a stair's step down onto a floor it had set over that gully went past it and in
     * (78 to 73) - each pressing on as the human hands do. A stair down a slope, one block a step, is no ledge.
     */
    public static boolean ledgeLanding(BlockGetter level, BlockPos from, BlockPos to, double startFeet) {
        int dx = Integer.signum(to.getX() - from.getX());
        int dz = Integer.signum(to.getZ() - from.getZ());
        if (dx == 0 && dz == 0) {
            return false;
        }
        // two blocks on past it: a stair's step down slid over a rim a block wide past the landing and off it (round K)
        for (int k = 1; k <= LEDGE_RUNOUT; k++) {
            BlockPos past = to.offset(dx * k, 0, dz * k);
            if (!level.getBlockState(past).getCollisionShape(level, past).isEmpty()
                    || !level.getBlockState(past.above()).getCollisionShape(level, past.above()).isEmpty()) {
                return false; // a wall stops the body
            }
            double floor = to.getY() - LEDGE_LOOK - 1;
            boolean water = false;
            for (int y = to.getY() - 1; y >= to.getY() - LEDGE_LOOK; y--) {
                BlockPos p = new BlockPos(past.getX(), y, past.getZ());
                var shape = level.getBlockState(p).getCollisionShape(level, p);
                if (!shape.isEmpty()) {
                    floor = y + shape.max(net.minecraft.core.Direction.Axis.Y);
                    break;
                }
                if (!level.getFluidState(p).isEmpty()) {
                    water = true; // into water, unhurt
                    break;
                }
            }
            if (!water && startFeet - floor > FLEE_SAFE_FALL + 1e-3) {
                return true;
            }
        }
        return false;
    }

    /** How far on past a landing a body walking off an edge may go. */
    private static final int LEDGE_RUNOUT = 2;

    /** How far down past a landing it looks for ground. */
    private static final int LEDGE_LOOK = 8;

    /**
     * The keys onto such a landing ({@link #ledgeLanding}), by how far the body's middle is along the step's way past the
     * landing's middle ({@code along}, negative before it): 1 forward, -1 back, 0 neither. Up to just short of the edge
     * forward, then let go - on the ground it slides off slowly, a tap forward if it stops short - and in the air on
     * toward the landing until over its near side, then back past its middle; landed past it, a step back. Never sprinting,
     * and only with the view within {@link #LEDGE_FACING} of the step's way ({@code off}, degrees). {@code across}, how far the
     * body's middle is to the side of the step's line: on the ground no forward while it is off the line by more than
     * {@link #LEDGE_ALIGN} (the side keys, {@link #ledgeSide}, bring it back first), nor faster than {@link #LEDGE_SPEED}
     * near the edge; in the air off to the side of the landing, forward and back only when far along or short of it.
     */
    public static int ledgeKeys(double along, double across, boolean onGround, double speed, float off) {
        int keys = ledgeKeys(along, onGround, speed);
        if (onGround && keys > 0 && (Math.abs(across) > LEDGE_ALIGN || along > -1.2 && speed > LEDGE_SPEED)) {
            // a jump up onto a ledge reached at a walk, beside its line, slid along the riser and over the drop (round K)
            keys = 0;
        }
        if (!onGround && Math.abs(across) > LEDGE_WIDTH) {
            // not over the landing: the back key there pushed the body further from it, the side key brings it over
            keys = along > 0.3 ? -1 : along < -0.6 ? 1 : 0;
        }
        // only along the step's way: forward with the view still turning to it walked off another edge (round K)
        return keys > 0 && Math.abs(off) > LEDGE_FACING || keys < 0 && Math.abs(off) > 2 * LEDGE_FACING ? 0 : keys;
    }

    /**
     * The side key onto a ledge: 1 left, -1 right, 0 neither, toward the step's line from where the body will be a moment on
     * ({@code across} plus {@code vAcross}, its motion a tick to the side, two ticks on the ground and four in the air).
     * {@code across} is positive with the body to the right of the line, looking along it.
     */
    public static int ledgeSide(double across, double vAcross, boolean onGround) {
        double ahead = across + vAcross * (onGround ? 2.0 : 4.0);
        return ahead > LEDGE_SIDE ? 1 : ahead < -LEDGE_SIDE ? -1 : 0;
    }

    /** How near the step's way the view must be for the keys onto a ledge. */
    public static final float LEDGE_FACING = 30.0F;

    /** How far off the step's line the body may be, on the ground, to go on toward a ledge. */
    static final double LEDGE_ALIGN = 0.35;

    /** How fast, blocks a tick, the body may go on toward a ledge near its edge (a walk is 0.22). */
    static final double LEDGE_SPEED = 0.15;

    /** How far off the line the body's middle still has the landing under it (half a block, less a little). */
    static final double LEDGE_WIDTH = 0.5;

    /** How far off the line the side key starts to bring the body back. */
    static final double LEDGE_SIDE = 0.2;

    static int ledgeKeys(double along, boolean onGround, double speed) {
        if (!onGround) {
            return along < -0.45 ? 1 : along > -0.1 ? -1 : 0;
        }
        if (along < -0.35) {
            return 1;
        }
        if (along < 0.0 && speed < 0.04) {
            return 1;
        }
        return along > 0.2 ? -1 : 0;
    }

    /** A sprint's speed, blocks a tick (5.6 m/s), on the ground and kept off an edge. */
    public static final double FLEE_SPRINT_PER_TICK = 0.28;
    /** The most a body falls unhurt. */
    public static final double FLEE_SAFE_FALL = 3.0;

    /**
     * How far along a line (blocks) a sprint goes before a fall that would hurt it, given the feet's height every quarter
     * block ({@code ground[0..last]}): the body run tick by tick at a sprint, off each edge with the fall's speed growing
     * as the game's does, landing where the ground under its width meets it, and the line cut a block short of the edge
     * a hurting landing went off; the whole line if none hurts. Each block down was within "down up to 3", but a sprint
     * down a slope two down to one along never lands: off the ground 60 ticks, y 72 to 54, 20 to 14.4 health (trial 4,
     * scene 5b). One down to one along lands every two blocks, two down, unhurt.
     */
    public static double fleeSafeRun(int[] ground, int last) {
        double len = 0.25 * last;
        double p = 0.0;
        double y = ground[0];
        double vy = 0.0;
        double top = y;
        double edgeAt = 0.0;
        boolean air = false;
        for (int t = 0; t < 2000 && p < len; t++) {
            p = Math.min(len, p + FLEE_SPRINT_PER_TICK);
            double under = fleeSupport(ground, last, p);
            if (!air) {
                if (under >= y - 1e-6) {
                    y = under; // on the ground, or up a step (jumped)
                    continue;
                }
                air = true;
                top = y;
                edgeAt = Math.max(0.0, p - 0.3);
                vy = 0.0;
            }
            vy = (vy - 0.08) * 0.98;
            y += vy;
            if (y <= under) {
                if (top - under > FLEE_SAFE_FALL + 1e-6) {
                    return Math.max(0.0, edgeAt - 1.0);
                }
                y = under;
                vy = 0.0;
                air = false;
            }
        }
        if (air && top - fleeSupport(ground, last, len) > FLEE_SAFE_FALL + 1e-6) {
            return Math.max(0.0, edgeAt - 1.0); // still falling at the line's end, to a hurting landing
        }
        return len;
    }

    /** The highest ground under a body 0.6 wide at {@code p} along a line's heights. */
    private static double fleeSupport(int[] ground, int last, double p) {
        int from = Math.max(0, Math.min(last, (int) Math.floor((p - 0.3) / 0.25)));
        int to = Math.max(0, Math.min(last, (int) Math.floor((p + 0.3) / 0.25)));
        int best = Integer.MIN_VALUE;
        for (int i = from; i <= to; i++) {
            best = Math.max(best, ground[i]);
        }
        return best;
    }

    /** What turning off the way it ran last costs a new line: nothing within 45, then more the further round - a leg
     *  back across the way it came is the back and forth a camera shows. Up a valley with the creeper behind, a step up
     *  had cost three: it ran across from side to side, turning 160 between legs, 26 deg/m (round J); a step up costs one
     *  now, a jump of its own. */
    public static double fleeTurnCost(float yaw, float keepYaw) {
        if (Float.isNaN(keepYaw)) {
            return 0.0;
        }
        return Math.max(0.0, Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - keepYaw)) - 45.0) / 45.0 * 2.0;
    }

    /** Whether a run from a creeper jumps now: the ground {@link #FLEE_JUMP_AHEAD} blocks ahead along {@code yaw} is a
     *  step one up from the feet's cell (the walker's step up had held it 23-38 ticks, round J). */
    public static boolean fleeJump(BlockGetter level, BlockPos feet, double x, double z, float yaw) {
        int cx = net.minecraft.util.Mth.floor(x - Math.sin(Math.toRadians(yaw)) * FLEE_JUMP_AHEAD);
        int cz = net.minecraft.util.Mth.floor(z + Math.cos(Math.toRadians(yaw)) * FLEE_JUMP_AHEAD);
        if (cx == feet.getX() && cz == feet.getZ()) {
            return false;
        }
        var w = new dev.nookworks.dev.bot.path.PathWorld(level, dev.nookworks.dev.bot.path.Abilities.walkOnly());
        return fleeStep(w, feet.getX(), feet.getZ(), feet.getY(), cx, cz) == feet.getY() + 1;
    }

    /** How far ahead a run looks for a step to jump. */
    public static final double FLEE_JUMP_AHEAD = 0.8;

    /** The keys of a run toward a bearing {@code off} degrees from where it faces: forward once within 70 (a person sets
     *  off as they turn), sprint once within 30; a turn of more than 60 left is a quick turn round, not a walk's eased one. */
    public static boolean fleeForward(float off) {
        return Math.abs(off) <= 70.0F;
    }

    public static boolean fleeSprint(float off) {
        return Math.abs(off) <= 30.0F;
    }

    public static boolean fleeQuickTurn(float off) {
        return Math.abs(off) > 60.0F;
    }

    /** Ticks a leg runs before it may count as held: the turn round at its start is not a stall. */
    public static final int FLEE_GRACE = 12;

    /** The feet's cell height after a step from column (fx, fz) at y into column (x, z): level, one up (room over the
     *  head to jump), or down up to 3; MIN_VALUE where it cannot run on (a wall, a step of two, a deeper drop, water). */
    private static int fleeStep(dev.nookworks.dev.bot.path.PathWorld w, int fx, int fz, int y, int x, int z) {
        var ground = dev.nookworks.dev.bot.path.PathWorld.Kind.GROUND;
        if (w.kind(x, y, z, false) == ground) {
            return y;
        }
        if (w.kind(x, y + 1, z, false) == ground && w.passable(fx, y + 2, fz, y + 2, y + 2.8)) {
            return y + 1;
        }
        if (!w.bodyFits(x, z, y)) {
            return Integer.MIN_VALUE; // a wall, or too low to pass
        }
        for (int down = 1; down <= 3; down++) {
            if (!w.passable(x, y - down, z, y - down, y - down + 1) && w.kind(x, y - down, z, false) != ground) {
                return Integer.MIN_VALUE; // something in the way of the drop
            }
            if (w.kind(x, y - down, z, false) == ground) {
                return y - down;
            }
        }
        return Integer.MIN_VALUE;
    }

    /** A weapon worth stepping in with: a wooden or gold sword (4) and up; bare hands are 1. */
    public static final double WEAPON = 4.0;

    /**
     * Whether it may step in to fight (defending the companion, a mob close by, an archer): with a weapon, or, bare
     * handed, only well armoured and near full health. Bare handed beside the user after a respawn, it stepped in
     * against zombies and spiders and died three times running (2026-10-21).
     */
    public static boolean mayFight(double weaponDamage, float health, double armor) {
        if (health <= LOW_HEALTH) {
            return false;
        }
        return weaponDamage >= WEAPON || health >= 16.0F && armor >= 10.0;
    }

    /** Where it goes, bare handed, from a mob close by. */
    public enum Retreat {
        /** Into the home it was given (a room: the hut). */
        HOME,
        /** To the companion's side. */
        COMPANION,
        /** Away, over dry land. */
        FLEE,
        /** Underground: up to the surface over it (away, in a cave, was deeper in: it died twice so, 2026-10-22). */
        SURFACE,
        /** Stay: it is home, or beside the companion, already - it fights only what reaches it. */
        HOLD
    }

    /** How near home (the companion) counts as there; how far it goes back to them rather than running off. */
    public static final double AT_HOME = 4.0;
    public static final double HOME_REACH = 64.0;
    public static final double COMPANION_REACH = 32.0;

    /**
     * Where to retreat to, by the distances to home and to the companion (infinite: none). Running off away from each
     * mob in turn took it, leg by leg, out of the hut's door and into the sea, where it drowned (2026-10-21).
     */
    public static Retreat retreat(double fromHome, double fromCompanion) {
        return retreat(fromHome, fromCompanion, false);
    }

    /** The same, {@code underground}: never away along a cave - up to the surface (home, or the companion, if near). */
    public static Retreat retreat(double fromHome, double fromCompanion, boolean underground) {
        if (fromHome <= AT_HOME || fromCompanion <= 3.0) {
            return Retreat.HOLD;
        }
        if (fromHome <= HOME_REACH) {
            return Retreat.HOME;
        }
        if (fromCompanion <= COMPANION_REACH) {
            return Retreat.COMPANION;
        }
        return underground ? Retreat.SURFACE : Retreat.FLEE;
    }

    /** Below the surface: under ground at least six blocks thick over the feet ({@code top}: the column's top), or well
     *  below sea level (a ravine's floor is open to the sky, and as deep as any cave). */
    public static boolean underground(int feetY, int top, int seaLevel) {
        return feetY < top - 6 || feetY < seaLevel - 8;
    }

    /** How far apart it sets torches in the dark. */
    public static final int TORCH_EVERY = 8;

    /**
     * Whether to set a torch at its feet: underground, in the dark (block light 7 or less), no torch within
     * {@link #TORCH_EVERY} of the last it set, and it has one. Lit, a cave's mobs cannot spawn about it.
     */
    public static boolean wantsTorch(boolean underground, int blockLight, double fromLastTorch, boolean hasTorch) {
        return underground && hasTorch && blockLight <= 7 && fromLastTorch >= TORCH_EVERY;
    }

    /** Night, when the dark's mobs are about (day time, ticks of 24000): from a little after sunset to dawn. */
    public static boolean night(long dayTime) {
        long t = Math.floorMod(dayTime, 24000L);
        return t >= 12500 && t < 23500;
    }

    /**
     * Whether a retreat into home ends the jobs it broke off rather than putting them aside: at night, or badly hurt -
     * taken up again, they walk it straight back out to what it ran from. At night, starving and bare handed, it went
     * home, shut the door and went out again to explore, three times in ten seconds, until a zombie killed it in the
     * doorway (2026-10-22).
     */
    public static boolean retreatEndsJobs(Retreat retreat, long dayTime, float health) {
        return retreat == Retreat.HOME && (night(dayTime) || health <= LOW_HEALTH);
    }

    /** Air (of 300) below which it stops what it does and swims up. */
    public static final int LOW_AIR = 120;
    /** Air below which it makes for air when there is no open water straight over it (rock over the water, a hole under a
     *  floor): the way out is longer than straight up. */
    public static final int LOW_AIR_COVERED = 220;

    public static boolean needsAir(int air, boolean underWater) {
        return underWater && air < LOW_AIR;
    }

    /**
     * As {@link #needsAir(int, boolean)}, sooner when the water is covered ({@code covered}: no air straight up within a
     * few blocks): in solo trial 1 (2026-12-09) it swam up in a flooded hole two blocks under the hall's floor at 40 % of
     * its air, found no way straight up, and drowned there.
     */
    public static boolean needsAir(int air, boolean underWater, boolean covered) {
        return underWater && (air < LOW_AIR || covered && air < LOW_AIR_COVERED);
    }

    /** Times water was shut round one spot in a dig after which it is left be (its source out of reach behind the wall). */
    public static final int SHUT_GIVE_UP = 5;

    /** Whether water shut {@code shutNear} times round a spot already keeps coming back: left be round it from now. */
    public static boolean waterKeepsComing(int shutNear) {
        return shutNear >= SHUT_GIVE_UP;
    }

    /** Whether feet in this cell are on dry land: neither the cell nor the one under it is water (a place to run to;
     *  a run's end in the sea was the next run's start). */
    public static boolean dry(BlockGetter level, int x, int y, int z) {
        return level.getFluidState(new BlockPos(x, y, z)).isEmpty() && level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty();
    }

    /**
     * Whether a block can be got at only from under water: every open face of it (a neighbour it could be mined from)
     * is water. A lake bed's stone is; a shore's stone, or stone deep in the rock, is not. It drowned mining stone off a
     * lake bed (2026-10-21).
     */
    public static boolean onlyUnderWater(BlockGetter level, BlockPos pos) {
        boolean open = false;
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            BlockPos n = pos.relative(d);
            BlockState s = level.getBlockState(n);
            if (!level.getFluidState(n).isEmpty()) {
                open = true;
            } else if (s.canBeReplaced() || s.getCollisionShape(level, n).isEmpty()) {
                return false; // a face open to the air
            }
        }
        return open;
    }

    /**
     * Whether a block holds up a build: the block over it (or the one over that) is solid and not of the land - planks,
     * bricks, a chest - not stone, dirt, a tree or a plant. Mining stone by the hut, the walker dug the dirt under its
     * plank floor (2026-10-22); the ground under someone's floor or wall is left.
     */
    public static boolean underBuild(BlockGetter level, BlockPos pos, Predicate<BlockState> natural) {
        for (int up = 1; up <= 2; up++) {
            BlockPos p = pos.above(up);
            BlockState s = level.getBlockState(p);
            if (s.isAir() || !s.getFluidState().isEmpty()) {
                return false;
            }
            boolean land = natural.test(s) || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.is(net.minecraft.tags.BlockTags.REPLACEABLE)
                    || s.getCollisionShape(level, p).isEmpty() || s.is(net.minecraft.world.level.block.Blocks.BEDROCK)
                    || s.is(net.neoforged.neoforge.common.Tags.BlockItems.ORES.block());
            if (!land) {
                return true;
            }
        }
        return false;
    }

    /** Whether feet in this cell stand in a doorway (a door in the cell or the one above): no place to idle in, half in
     *  and half out (it stood in the hut's doorway at night as the companion, 2026-10-21). */
    public static boolean doorway(BlockGetter level, int x, int y, int z) {
        return level.getBlockState(new BlockPos(x, y, z)).getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                || level.getBlockState(new BlockPos(x, y + 1, z)).getBlock() instanceof net.minecraft.world.level.block.DoorBlock;
    }

    /** Whether feet in this cell stand on one of Nookworks' elevators (a carpet on it or not): no place to idle on - in the way
     *  of whoever rides after it, and a jump or a crouch there carries it off. */
    public static boolean onElevator(BlockGetter level, int x, int y, int z) {
        return level.getBlockState(new BlockPos(x, y - 1, z)).is(dev.nookworks.registry.ModBlocks.ELEVATOR.get());
    }

    /** Whether feet in this cell stand on some thing set down on the floor - a lantern, a pot, a plate, a bed - rather than on a
     *  floor, a slab or a carpet: it is narrower than the block, or higher than a slab. Low enough to be stepped onto, but
     *  nobody walks over it or waits on it by choice (it ended a walk on a lantern beside a lift, 2026-12-25). */
    public static boolean onAThing(BlockGetter level, int x, int y, int z) {
        BlockPos at = new BlockPos(x, y, z);
        var shape = level.getBlockState(at).getCollisionShape(level, at);
        return !shape.isEmpty() && (shape.max(net.minecraft.core.Direction.Axis.X) - shape.min(net.minecraft.core.Direction.Axis.X) < 0.9
                || shape.max(net.minecraft.core.Direction.Axis.Z) - shape.min(net.minecraft.core.Direction.Axis.Z) < 0.9
                || shape.max(net.minecraft.core.Direction.Axis.Y) > 0.51);
    }

    /**
     * Whether a cell is one to stop in beside a friend: dry, not a doorway, an elevator nor the top of some thing. When they stand
     * on a floor ({@code floor}, its height; null while they climb, swim or fly), one on the same floor, a step or two up or down,
     * and not on a ladder or a rope: four blocks off counts as beside them, and it stopped half way up a rope to the floor they
     * stood on (2026-12-25).
     */
    public static boolean restSpot(BlockGetter level, int x, int y, int z, @Nullable Integer floor) {
        return dry(level, x, y, z) && !doorway(level, x, y, z) && !onElevator(level, x, y, z) && !onAThing(level, x, y, z)
                && (floor == null || Math.abs(y - floor) <= 2
                        && !dev.nookworks.dev.bot.path.PathWorld.climbable(level.getBlockState(new BlockPos(x, y, z))));
    }

    /** From when the sun sets to when the night's mobs come (day time, ticks of 24000). */
    public static final long DUSK = 12000;
    public static final long NIGHT = 13000;
    /** How far from home a job at dusk is broken off for the way back. */
    public static final double FAR_FROM_HOME = 32.0;

    /** Whether, at this time of day and this far from home, the job under way should be broken off for the way back
     *  (it died cutting leaves in the forest at dusk, 2026-10-21). Once a day: the caller keeps count. */
    public static boolean duskCall(long dayTime, double fromHome) {
        long t = Math.floorMod(dayTime, 24000L);
        return t >= DUSK && t < NIGHT + 1000 && fromHome > FAR_FROM_HOME;
    }

    /** How far above the ground a goto may aim before it is taken for a mistake (three numbers read as X Y Z when
     *  X Z R was meant: {@code goto -22 252 4} sent it toward y=252). */
    public static final int HIGH_ABOVE_GROUND = 24;

    /**
     * Why a goto's height looks wrong, or null if it does not. {@code ground}: the top of the column there
     * ({@link Integer#MIN_VALUE}: not known, the chunk is not loaded).
     */
    public static @Nullable String gotoHeightProblem(int x, int y, int z, int minY, int maxY, int ground) {
        String hint = " (for any height there: goto " + x + " " + z + ", or goto " + x + " ~ " + z + " R)";
        if (y < minY || y > maxY) {
            return "y=" + y + " is outside the world (" + minY + " to " + maxY + ")" + hint;
        }
        if (ground != Integer.MIN_VALUE && y > ground + HIGH_ABOVE_GROUND) {
            return "y=" + y + " is " + (y - ground) + " blocks above the ground there (y=" + ground + ")" + hint;
        }
        return null;
    }

    /**
     * Whether feet in this cell are out on the surface, for {@code goto X Z} (any height): no ground (stone, dirt -
     * {@code ground}, leaves and logs aside) over it up to {@code top}, the column's highest block, and not under
     * water. A cave floor is not (it took one 40 blocks down, 2026-10-21, and fell to 0.4 health there); a house's
     * floor is (planks over it), and so are a tree's shade and a water surface.
     */
    public static boolean onSurface(BlockGetter level, int x, int y, int z, int top, Predicate<BlockState> ground) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, y + 2, z);
        if (!level.getFluidState(p).isEmpty()) {
            return false;
        }
        for (int h = y + 2; h <= top; h++) {
            p.setY(h);
            BlockState s = level.getBlockState(p);
            if (!s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS) && ground.test(s)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Of the commands waiting in the input file (oldest first), the index of the last {@code bot now ...} or
     * {@code bot stop}, -1 if none: those before it are dropped unrun (they were what "now" means to replace), even
     * while the input waits for the bot ({@code botwait}).
     */
    public static int jumpTo(List<String> waiting) {
        return jumpTo(waiting, false);
    }

    /**
     * The same, for input whose calls each open with a {@code #batch} line ({@code batches}, once one was seen): the
     * jump goes to the start of the call the last now or stop is in, so that call's own lines before it still run (a
     * "bot set ..." or "bot chat ..." sent with a now was skipped, 2026-11-21). A now with no {@code #batch} before it
     * among the lines waiting is in the call being read: no jump.
     */
    public static int jumpTo(List<String> waiting, boolean batches) {
        int now = -1;
        for (int i = waiting.size() - 1; i >= 0 && now < 0; i--) {
            String[] w = waiting.get(i).trim().split("\\s+");
            if (w.length >= 2 && w[0].equals("bot") && (w[1].equals("now") || w[1].equals("stop"))) {
                now = i;
            }
        }
        if (now < 0 || !batches) {
            return now;
        }
        for (int i = now; i >= 0; i--) {
            if (waiting.get(i).trim().equals(BATCH)) {
                return i;
            }
        }
        return -1;
    }

    /** The line that opens each call's commands in the agent's input (tools/mcwin.ps1 agent). */
    public static final String BATCH = "#batch";

    // ---- chores: the daily round while nobody tells it what to do (NookAI alone for a day, 2026-10-22)

    public enum Chore { NONE, DEPOSIT, PICKAXE, SWORD, AXE, TORCHES, FOOD, GUARD, FARM, STOCK }

    /** Torches it keeps by it for the dark underground; fewer, and it makes more if it can. */
    public static final int FEW_TORCHES = 4;

    /** Bag slots left free that count as a full bag. */
    public static final int FULL_BAG = 2;

    /**
     * The chore most worth doing now, between jobs: a full bag emptied into the store first (nothing more can be picked
     * up, nor made: what is made has nowhere to go - what tools are made of stays in the bag), then a missing pickaxe,
     * sword, axe, then food when hungry with none in the bag. {@code tried}: chores it tried lately and that failed (or had nothing to do them
     * with), left alone for a while.
     */
    public static Chore chore(int freeSlots, boolean storeKnown, boolean pickaxe, boolean sword, boolean axe, int food, boolean hasFood,
            java.util.Set<Chore> tried) {
        return chore(freeSlots, storeKnown, pickaxe, sword, axe, FEW_TORCHES, false, food, hasFood, tried);
    }

    /** The same, with torches: fewer than {@link #FEW_TORCHES} and the coal and wood for more - made after the tools. */
    public static Chore chore(int freeSlots, boolean storeKnown, boolean pickaxe, boolean sword, boolean axe, int torches,
            boolean canMakeTorches, int food, boolean hasFood, java.util.Set<Chore> tried) {
        if (freeSlots <= FULL_BAG && storeKnown && !tried.contains(Chore.DEPOSIT)) {
            return Chore.DEPOSIT;
        }
        if (!pickaxe && !tried.contains(Chore.PICKAXE)) {
            return Chore.PICKAXE;
        }
        if (!sword && !tried.contains(Chore.SWORD)) {
            return Chore.SWORD;
        }
        if (!axe && !tried.contains(Chore.AXE)) {
            return Chore.AXE;
        }
        if (torches < FEW_TORCHES && canMakeTorches && !tried.contains(Chore.TORCHES)) {
            return Chore.TORCHES;
        }
        if (food <= 12 && !hasFood && !tried.contains(Chore.FOOD)) {
            return Chore.FOOD;
        }
        return Chore.NONE;
    }

    /**
     * Whether to stop a job and make a pickaxe, and what to say: only for a job that needs one (stone, ore - not logs),
     * and only after a pickaxe it had really broke or wore out (null: carry on). In solo trial 1 (2026-12-09) it said
     * 「ツルハシがこわれちゃった、新しいの作るね！」 four times while chopping logs bare handed, having never had one, and
     * crafted (or failed to craft) a pickaxe in the middle of the log job.
     */
    public static @Nullable String pickaxeRemake(boolean jobNeedsOne, boolean lost, boolean wornOneLeft) {
        if (!jobNeedsOne || !lost) {
            return null;
        }
        return wornOneLeft ? "ツルハシがすり減っちゃった、新しいの作るね！" : "ツルハシがこわれちゃった、新しいの作るね！";
    }

    /** Of iron, stone and wood, the best a tool can be made of with what is in the bag ({@code need} of the head's
     *  material), or null: "iron", "stone", "wooden". */
    public static @Nullable String toolTier(int iron, int stone, int planksOrMore, int need) {
        if (iron >= need) {
            return "iron";
        }
        if (stone >= need) {
            return "stone";
        }
        return planksOrMore >= need + 1 ? "wooden" : null; // a plank more for the sticks
    }

    // ---- farming (the user's first wish for NookAI's days alone, 2026-10-22: a farm for food)

    /** Ground a hoe makes farmland of - grass or dirt, not a path (someone's) - with room above: air, or a plant a hand
     *  clears (short grass). */
    public static boolean tillable(BlockGetter level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (!s.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK) && !s.is(net.minecraft.world.level.block.Blocks.DIRT)) {
            return false;
        }
        BlockState above = level.getBlockState(pos.above());
        return above.isAir() || above.canBeReplaced() && above.getFluidState().isEmpty();
    }

    /** Whether farmland here stays wet: water within 4 across, level with it or one above (the game's own reach). */
    public static boolean hydrated(BlockGetter level, BlockPos pos) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-4, 0, -4), pos.offset(4, 1, 4))) {
            if (level.getFluidState(p).is(net.minecraft.tags.FluidTags.WATER)) {
                return true;
            }
        }
        return false;
    }

    /** Ground to till within {@code r} of a spot (a level either way), nearest first; only where the farmland would stay
     *  wet unless {@code dryToo}. */
    public static List<BlockPos> tillTargets(BlockGetter level, BlockPos center, int r, boolean dryToo) {
        List<BlockPos> out = new java.util.ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -1, -r), center.offset(r, 1, r))) {
            if (p.distSqr(center) <= (r + 0.5) * (r + 0.5) + 1 && tillable(level, p) && (dryToo || hydrated(level, p))) {
                out.add(p.immutable());
            }
        }
        out.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(center)));
        return out;
    }

    /** Farmland with nothing growing on it yet, within {@code r} of a spot (a level either way), nearest first. */
    public static List<BlockPos> plantTargets(BlockGetter level, BlockPos center, int r) {
        List<BlockPos> out = new java.util.ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -1, -r), center.offset(r, 1, r))) {
            if (level.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.FarmlandBlock && level.getBlockState(p.above()).isAir()) {
                out.add(p.immutable());
            }
        }
        out.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(center)));
        return out;
    }

    /** A crop ready to pick: a vanilla-style crop at its last age, or any crop (#crops) with an age at its top - the
     *  lower half of a tall one (corn). */
    public static boolean ripe(BlockState s) {
        if (s.getBlock() instanceof net.minecraft.world.level.block.CropBlock crop) {
            return crop.isMaxAge(s);
        }
        if (!s.is(BlockTags.CROPS)) {
            return false;
        }
        if (s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF)
                && s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF)
                        != net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER) {
            return false;
        }
        for (var p : s.getProperties()) {
            if (p.getName().equals("age") && p instanceof net.minecraft.world.level.block.state.properties.IntegerProperty age) {
                return s.getValue(age) == java.util.Collections.max(age.getPossibleValues());
            }
        }
        return false;
    }

    /** Ripe crops within {@code r} of a spot (two levels either way), nearest first. */
    public static List<BlockPos> ripeCrops(BlockGetter level, BlockPos center, int r) {
        List<BlockPos> out = new java.util.ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -2, -r), center.offset(r, 2, r))) {
            if (ripe(level.getBlockState(p))) {
                out.add(p.immutable());
            }
        }
        out.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(center)));
        return out;
    }

    // ---- fishing

    /** Where to fish from: a dry cell to stand in (solid ground under it, room for the body) with open water - a source
     *  with air over it - two to five blocks out, no higher than the feet; and that water. */
    public record FishingSpot(BlockPos stand, BlockPos water) {}

    public static @Nullable FishingSpot fishingSpot(BlockGetter level, BlockPos near, int r) {
        FishingSpot best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos w : BlockPos.betweenClosed(near.offset(-r, -4, -r), near.offset(r, 2, r))) {
            var fluid = level.getFluidState(w);
            if (!fluid.is(net.minecraft.tags.FluidTags.WATER) || !fluid.isSource() || !level.getBlockState(w.above()).isAir()) {
                continue;
            }
            for (BlockPos s : BlockPos.betweenClosed(w.offset(-5, 0, -5), w.offset(5, 3, 5))) {
                double across = Math.sqrt(Math.pow(s.getX() - w.getX(), 2) + Math.pow(s.getZ() - w.getZ(), 2));
                if (across < 2.0 || across > 5.0 || s.getY() < w.getY()) {
                    continue;
                }
                double d = s.distSqr(near);
                if (d >= bestD || !standable(level, s)) {
                    continue;
                }
                bestD = d;
                best = new FishingSpot(s.immutable(), w.immutable());
            }
        }
        return best;
    }

    /** Feet can stand here: solid ground under, two free dry cells. */
    public static boolean standable(BlockGetter level, BlockPos s) {
        BlockState under = level.getBlockState(s.below());
        return !under.getCollisionShape(level, s.below()).isEmpty() && under.getFluidState().isEmpty()
                && level.getBlockState(s).getCollisionShape(level, s).isEmpty() && level.getFluidState(s).isEmpty()
                && level.getBlockState(s.above()).getCollisionShape(level, s.above()).isEmpty() && level.getFluidState(s.above()).isEmpty();
    }

    // ---- exploring

    /** The n-th corner (from 1) of a square spiral round the start, {@code step} blocks a side unit: east 1, south 1,
     *  west 2, north 2, east 3... - every place within the spiral passed near once. {dx, dz} from the start. */
    public static int[] spiralCorner(int n, int step) {
        int x = 0;
        int z = 0;
        int[][] dirs = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
        for (int i = 0; i < n; i++) {
            int len = i / 2 + 1;
            x += dirs[i % 4][0] * len * step;
            z += dirs[i % 4][1] * len * step;
        }
        return new int[] {x, z};
    }

    /** What a block says of the place, for an explorer's notes: a village's bell, bed or workstation; a lava pool;
     *  null for nothing of note. */
    public static @Nullable String landmark(BlockState s) {
        if (s.is(net.minecraft.world.level.block.Blocks.BELL)) {
            return "bell";
        }
        if (s.is(BlockTags.BEDS)) {
            return "bed";
        }
        if (s.getFluidState().is(net.minecraft.tags.FluidTags.LAVA) && s.getFluidState().isSource()) {
            return "lava";
        }
        var b = s.getBlock();
        if (b == net.minecraft.world.level.block.Blocks.COMPOSTER || b == net.minecraft.world.level.block.Blocks.LECTERN
                || b == net.minecraft.world.level.block.Blocks.SMITHING_TABLE || b == net.minecraft.world.level.block.Blocks.FLETCHING_TABLE
                || b == net.minecraft.world.level.block.Blocks.CARTOGRAPHY_TABLE || b == net.minecraft.world.level.block.Blocks.BLAST_FURNACE
                || b == net.minecraft.world.level.block.Blocks.SMOKER || b == net.minecraft.world.level.block.Blocks.LOOM
                || b == net.minecraft.world.level.block.Blocks.GRINDSTONE || b == net.minecraft.world.level.block.Blocks.STONECUTTER
                || b == net.minecraft.world.level.block.Blocks.BREWING_STAND) {
            return "workstation";
        }
        return null;
    }

    // ---- home: the house it keeps and spends its nights in (the 10-hour day alone, 2026-10-22: about twenty deaths, most
    // of them at night by the hut - dark all round, a wall a creeper had blown open, no bed, the door left open, and it
    // went out of the door to fight)

    /**
     * A house's plan ({@code bot home X Y Z FILE OX OY OZ}): the blocks it should have, where, and the box round them. The
     * room is the box less its outer walls, floor and roof.
     */
    public record Plan(java.util.Map<BlockPos, BlockState> blocks, net.minecraft.world.level.levelgen.structure.BoundingBox box) {
        public static Plan of(java.util.Map<BlockPos, BlockState> blocks) {
            net.minecraft.world.level.levelgen.structure.BoundingBox box = null;
            for (BlockPos p : blocks.keySet()) {
                box = box == null ? new net.minecraft.world.level.levelgen.structure.BoundingBox(p) : box.encapsulate(p);
            }
            if (box == null) {
                throw new IllegalArgumentException("an empty plan");
            }
            return new Plan(java.util.Map.copyOf(blocks), box);
        }

        /** Feet in this cell are in the room: off the outer walls, above the floor, under the roof. */
        public boolean inside(BlockPos feet) {
            return feet.getX() > this.box.minX() && feet.getX() < this.box.maxX() && feet.getZ() > this.box.minZ()
                    && feet.getZ() < this.box.maxZ() && feet.getY() > this.box.minY() && feet.getY() < this.box.maxY();
        }
    }

    /** A doorway in a plan's outer wall: its lower cell, and the way out. */
    public record Doorway(BlockPos pos, net.minecraft.core.Direction out) {}

    /**
     * The doorway a plan leaves in its outer wall - two cells over the floor with no block planned, walled on both sides
     * along the wall - or null.
     */
    public static @Nullable Doorway doorway(Plan plan) {
        var b = plan.box();
        int y = b.minY() + 1;
        for (int x = b.minX(); x <= b.maxX(); x++) {
            for (int z = b.minZ(); z <= b.maxZ(); z++) {
                boolean west = x == b.minX();
                boolean east = x == b.maxX();
                boolean north = z == b.minZ();
                boolean south = z == b.maxZ();
                if ((west || east) == (north || south)) {
                    continue; // inside, or a corner
                }
                BlockPos p = new BlockPos(x, y, z);
                if (plan.blocks().containsKey(p) || plan.blocks().containsKey(p.above())) {
                    continue;
                }
                net.minecraft.core.Direction along = west || east ? net.minecraft.core.Direction.SOUTH : net.minecraft.core.Direction.EAST;
                if (plan.blocks().containsKey(p.relative(along)) && plan.blocks().containsKey(p.relative(along.getOpposite()))
                        && plan.blocks().containsKey(p.below())) {
                    return new Doorway(p, west ? net.minecraft.core.Direction.WEST : east ? net.minecraft.core.Direction.EAST
                            : north ? net.minecraft.core.Direction.NORTH : net.minecraft.core.Direction.SOUTH);
                }
            }
        }
        return null;
    }

    /** Whether a house with this many of its blocks missing is mended: not when most are (not built there yet, or the
     *  world round it not loaded yet - just after joining, a whole hut read as missing). */
    public static boolean mendable(int missing, int total) {
        return missing * 2 < total;
    }

    /**
     * Whether a plan's block is missing and is to be set down again: the cell holds air, a plant, water - something a
     * block is set into - and not the block itself. Anything else there (a chest someone put in the wall, the block
     * turned another way) is someone's doing, and left. The upper half of a door and a bed's head come with the lower
     * half and the foot.
     */
    public static boolean needsRepair(BlockState want, BlockState have) {
        if (want.isAir() || have.getBlock() == want.getBlock()) {
            return false;
        }
        if (want.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF)
                && want.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF)
                        == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER) {
            return false;
        }
        if (want.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.BED_PART)
                && want.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.BED_PART)
                        == net.minecraft.world.level.block.state.properties.BedPart.HEAD) {
            return false;
        }
        return have.isAir() || have.canBeReplaced() || !have.getFluidState().isEmpty();
    }

    /** How bright (block light) the ground round home is kept: mobs spawn only in the dark (block light 0), and a torch
     *  every few blocks keeps the whole yard well above that. */
    public static final int YARD_LIGHT = 8;
    /** How far round home it keeps lit. */
    public static final int YARD = 10;
    /** A torch's light, falling by one a block. */
    public static final int TORCH_LIGHT = 14;

    /**
     * Where to set torches so that every ground cell given has at least {@code want} block light: the darkest first,
     * each torch counted as lighting the cells round it (14, less one a block - walls aside: a cell left dark behind one
     * is found dark again next time, and lit then). At most {@code max} torches. {@code light}: the ground cells (the
     * feet cell over a block a mob could stand on) and their block light now.
     */
    public static List<BlockPos> torchSpots(java.util.Map<BlockPos, Integer> light, int want, int max) {
        java.util.Map<BlockPos, Integer> lit = new java.util.HashMap<>(light);
        List<BlockPos> cells = new java.util.ArrayList<>(light.keySet());
        cells.sort(java.util.Comparator.<BlockPos>comparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ).thenComparingInt(BlockPos::getY));
        List<BlockPos> out = new java.util.ArrayList<>();
        while (out.size() < max) {
            BlockPos darkest = null;
            for (BlockPos c : cells) {
                if (lit.get(c) < want && (darkest == null || lit.get(c) < lit.get(darkest))) {
                    darkest = c;
                }
            }
            if (darkest == null) {
                break;
            }
            out.add(darkest);
            for (BlockPos c : cells) {
                lit.put(c, Math.max(lit.get(c), TORCH_LIGHT - c.distManhattan(darkest)));
            }
        }
        return out;
    }

    /** A bed's place in a room: its foot cell and the way to its head. */
    public record BedSpot(BlockPos foot, net.minecraft.core.Direction facing) {}

    /**
     * Where a bed goes in a room: a foot cell and its head beside it, both free floor ({@code free}: feet cells with a
     * floor under them and room above), the head against a wall if it can be, never in front of a door ({@code doors}:
     * their lower cells). Null if the room has no room for one.
     */
    public static @Nullable BedSpot bedSpot(java.util.Set<BlockPos> free, java.util.Set<BlockPos> doors) {
        BedSpot best = null;
        int bestScore = Integer.MIN_VALUE;
        List<BlockPos> cells = new java.util.ArrayList<>(free);
        cells.sort(java.util.Comparator.<BlockPos>comparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ).thenComparingInt(BlockPos::getY));
        for (BlockPos f : cells) {
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockPos h = f.relative(d);
                if (!free.contains(h)) {
                    continue;
                }
                boolean byDoor = false;
                for (BlockPos door : doors) {
                    if (door.distManhattan(f) <= 1 || door.distManhattan(h) <= 1) {
                        byDoor = true;
                    }
                }
                if (byDoor) {
                    continue;
                }
                int score = (free.contains(h.relative(d)) ? 0 : 2) // the head against a wall
                        + (free.contains(f.relative(d.getClockWise())) && free.contains(f.relative(d.getCounterClockWise())) ? 0 : 1); // along one
                if (score > bestScore) {
                    bestScore = score;
                    best = new BedSpot(f, d);
                }
            }
        }
        return best;
    }

    /**
     * Whether, at night with a home, it stays in: no job takes it out of the door until morning, and a fight is fought
     * from inside; out of doors, it goes in. {@code nightOut}: told it may go out ({@code bot set nightout on}).
     */
    public static boolean keepIn(long dayTime, boolean homeSet, boolean nightOut) {
        return homeSet && !nightOut && night(dayTime);
    }

    /** Whether a mob may be struck from where it stands, staying in: the mob is in the room too, or within reach (a
     *  zombie at the window, at the door). Others are left - going after them was going out. */
    public static boolean strikeFromInside(boolean mobInside, double distance, double reach) {
        return mobInside || distance <= reach;
    }

    // ---- food: kept in stock, not looked for when starving (the same day: no animals within about 100 blocks of the
    // hut, and it went hungry all day)

    /** Cooked food (bread, cooked meat and fish) kept in the bag, unless told otherwise ({@code bot set food N}). */
    public static final int FOOD_STOCK = 6;
    /** Adults of a kind kept in the pen: more are eaten when food runs short. */
    public static final int PEN_KEEP = 2;
    /** No more bred once this many are in the pen (babies too). */
    public static final int PEN_FULL = 8;
    /** Ticks between two breedings (an animal that has bred will not again for five minutes). */
    public static final int BREED_EVERY = 6000;

    /**
     * What is known for a food decision. {@code penAdults}/{@code penBabies}: in the pen; {@code breedFood}: what breeds
     * them is in the bag; {@code tempt}: what leads the kind to fetch is; {@code animalsNear}: two or more of a kind worth
     * eating within 48; {@code animalsKnown}: a place an explore saw some; {@code longDay}: time enough before dusk for a
     * long walk; {@code tried}: steps that failed lately, left a while.
     */
    public record Larder(int cooked, int want, int raw, int wheat, boolean fuel, boolean penSet, boolean penBuilt, boolean penMaterials,
            int penAdults, int penBabies, boolean breedFood, boolean bredLately, boolean tempt, boolean animalsNear,
            boolean animalsKnown, boolean longDay, boolean fishingWater, java.util.Set<FoodStep> tried) {}

    public enum FoodStep { NONE, COOK, BREAD, CULL, BREED, BUILD_PEN, FETCH, HUNT, FISH }

    /**
     * The next step to keep food in stock, nearest at hand first: raw food cooked, wheat baked, an animal more than the
     * pen keeps eaten, the pen's pair bred; the pen built if it is not yet, and two animals led into it from a place seen;
     * animals hunted; fish caught. NONE: stocked, or nothing to do it with.
     */
    public static FoodStep foodStep(Larder l) {
        if (l.cooked() >= l.want()) {
            return FoodStep.NONE;
        }
        Predicate<FoodStep> ok = s -> !l.tried().contains(s);
        if (l.raw() > 0 && l.fuel() && ok.test(FoodStep.COOK)) {
            return FoodStep.COOK;
        }
        if (l.wheat() >= 3 && ok.test(FoodStep.BREAD)) {
            return FoodStep.BREAD;
        }
        if (l.penAdults() > PEN_KEEP && ok.test(FoodStep.CULL)) {
            return FoodStep.CULL;
        }
        if (penBreeds(l.penAdults(), l.penBabies(), l.breedFood(), l.bredLately()) && ok.test(FoodStep.BREED)) {
            return FoodStep.BREED;
        }
        if (l.penSet() && !l.penBuilt() && l.penMaterials() && ok.test(FoodStep.BUILD_PEN)) {
            return FoodStep.BUILD_PEN;
        }
        if (l.penSet() && l.penBuilt() && l.penAdults() + l.penBabies() < PEN_KEEP && l.tempt() && l.longDay()
                && (l.animalsNear() || l.animalsKnown()) && ok.test(FoodStep.FETCH)) {
            return FoodStep.FETCH;
        }
        if ((l.animalsNear() || l.animalsKnown() && l.longDay()) && ok.test(FoodStep.HUNT)) {
            return FoodStep.HUNT;
        }
        if (l.fishingWater() && ok.test(FoodStep.FISH)) {
            return FoodStep.FISH;
        }
        return FoodStep.NONE;
    }

    /** Whether to breed the pen's animals: two adults or more, room in the pen, their food, not bred lately. */
    public static boolean penBreeds(int adults, int babies, boolean food, boolean bredLately) {
        return adults >= 2 && adults + babies < PEN_FULL && food && !bredLately;
    }

    /** Morning, with time enough for a long walk out and back before dusk (day time, ticks of 24000) - from when the sun
     *  is up enough to have burnt the night's skeletons (one left from the night shot it on its way out at dawn,
     *  2026-10-22). */
    public static boolean longDay(long dayTime) {
        long t = Math.floorMod(dayTime, 24000L);
        return t >= 1000 && t < 8000;
    }

    /** Whether to set out on a long walk for food: the morning, and not badly hurt (three hearts or less, one arrow on
     *  the way is the end: at home it is safe, hungry or not). */
    public static boolean farTrip(long dayTime, float health) {
        return longDay(dayTime) && health > LOW_HEALTH;
    }

    /** A pen: a fence round a 3x3 yard, its gate on the side toward home. */
    public record Pen(BlockPos centre, List<BlockPos> fence, BlockPos gate, net.minecraft.core.Direction gateSide) {
        /** Inside the fence. */
        public boolean inside(net.minecraft.core.Vec3i p) {
            return Math.abs(p.getX() - this.centre.getX()) <= 1 && Math.abs(p.getZ() - this.centre.getZ()) <= 1
                    && Math.abs(p.getY() - this.centre.getY()) <= 2;
        }

        /** The cells just outside the fence (corners aside), to stand at to feed or strike over it. */
        public List<BlockPos> ring() {
            List<BlockPos> out = new java.util.ArrayList<>();
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) == 3 && !(Math.abs(dx) == 3 && Math.abs(dz) == 3)) {
                        out.add(this.centre.offset(dx, 0, dz));
                    }
                }
            }
            return out;
        }
    }

    /** The pen round {@code centre} (the yard's middle, at the feet's level), its gate on the side facing {@code home}. */
    public static Pen pen(BlockPos centre, BlockPos home) {
        int dx = home.getX() - centre.getX();
        int dz = home.getZ() - centre.getZ();
        net.minecraft.core.Direction side = Math.abs(dx) >= Math.abs(dz) ? (dx >= 0 ? net.minecraft.core.Direction.EAST : net.minecraft.core.Direction.WEST)
                : (dz >= 0 ? net.minecraft.core.Direction.SOUTH : net.minecraft.core.Direction.NORTH);
        BlockPos gate = centre.relative(side, 2);
        List<BlockPos> fence = new java.util.ArrayList<>();
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                BlockPos p = centre.offset(x, 0, z);
                if (Math.max(Math.abs(x), Math.abs(z)) == 2 && !p.equals(gate)) {
                    fence.add(p);
                }
            }
        }
        return new Pen(centre, fence, gate, side);
    }

    /** Places an explore saw animals of a kind ({@code explore_notes.txt}: "... 3 cow at -196 73 432; 4 sheep at ..."),
     *  those with two or more first, then nearest to {@code from} first. */
    public static List<BlockPos> animalPlaces(List<String> notes, String kind, BlockPos from) {
        java.util.regex.Pattern p = java.util.regex.Pattern.compile("(\\d+) " + java.util.regex.Pattern.quote(kind) + " at (-?\\d+) (-?\\d+) (-?\\d+)");
        java.util.Map<BlockPos, Integer> seen = new java.util.LinkedHashMap<>();
        for (String line : notes) {
            var m = p.matcher(line);
            while (m.find()) {
                seen.merge(new BlockPos(Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4))),
                        Integer.parseInt(m.group(1)), Math::max);
            }
        }
        List<BlockPos> out = new java.util.ArrayList<>(seen.keySet());
        out.sort(java.util.Comparator.<BlockPos>comparingInt(b -> seen.get(b) >= 2 ? 0 : 1).thenComparingDouble(b -> b.distSqr(from)));
        return out;
    }

    // ---- the companion out at night (the user's own character, left standing outside while they were away, was killed
    // by zombies, 2026-10-22)

    /** Ticks without moving that count as away from the keyboard. */
    public static final int AWAY = 1200;
    /** Ticks between two warnings while it lasts; a mob close by is said sooner, though no more often than a third of this. */
    public static final int WARN_EVERY = 3600;

    public enum Warn { NONE, OUT_AT_NIGHT, MOB_CLOSE }

    /**
     * Whether to tell the companion, by chat, that they are out at night: night, out of doors, still for a minute; a
     * hostile mob within 8 of them makes it urgent. {@code sinceWarned}: ticks since the last warning.
     */
    public static Warn warnCompanion(long dayTime, boolean outdoors, int stillTicks, boolean mobClose, long sinceWarned) {
        if (!night(dayTime) || !outdoors || stillTicks < AWAY) {
            return Warn.NONE;
        }
        if (mobClose && sinceWarned >= WARN_EVERY / 3) {
            return Warn.MOB_CLOSE;
        }
        return sinceWarned >= WARN_EVERY ? Warn.OUT_AT_NIGHT : Warn.NONE;
    }

    /** The daily round with the home's upkeep and food: as {@link #chore}, then the home lit and mended ({@code guard}),
     *  the field and the pen tended ({@code farm}), food stocked ({@code stock}). */
    public static Chore chore(int freeSlots, boolean storeKnown, boolean pickaxe, boolean sword, boolean axe, int torches,
            boolean canMakeTorches, int food, boolean hasFood, boolean guard, boolean farm, boolean stock, java.util.Set<Chore> tried) {
        Chore first = chore(freeSlots, storeKnown, pickaxe, sword, axe, torches, canMakeTorches, food, hasFood, tried);
        if (first != Chore.NONE) {
            return first;
        }
        if (guard && !tried.contains(Chore.GUARD)) {
            return Chore.GUARD;
        }
        if (farm && !tried.contains(Chore.FARM)) {
            return Chore.FARM;
        }
        if (stock && !tried.contains(Chore.STOCK)) {
            return Chore.STOCK;
        }
        return Chore.NONE;
    }

    // ---- steps up and down (the user, 2026-12-09: 「階段や普通の道は、まっすぐ登ってほしい。1段段差があるだけでも、前向いたまま
    // 一回ジャンプすれば済むはずなのに、その場でくるくる回るのも気になってた」)

    /**
     * The point the view holds on a step up or down (and the walk up to it): on the line from the body
     * {@code (bodyX, bodyZ)} through the middle of the step's cell, {@code ahead} blocks past the middle. Facing it, the
     * keys toward the middle are the forward key alone, a block aside or not, and the jump goes up onto the step. In
     * solo trial 1 the view was the model's while the keys strafed to the step's middle: 27 of 41 rises with more than
     * 90 degrees of turning, six of them sideways or backwards up the step. Null on the middle (no way to face).
     */
    public static double @org.jspecify.annotations.Nullable [] stepLook(double bodyX, double bodyZ, int toX, int toZ, double ahead) {
        double mx = toX + 0.5;
        double mz = toZ + 0.5;
        double dx = mx - bodyX;
        double dz = mz - bodyZ;
        double len = Math.hypot(dx, dz);
        if (len < 0.3) {
            return null;
        }
        return new double[] {mx + dx / len * ahead, mz + dz / len * ahead};
    }

    public static final int KEY_FORWARD = 1;
    public static final int KEY_LEFT = 2;
    public static final int KEY_RIGHT = 4;

    /**
     * The movement keys up or down a step, toward the step's middle {@code (dx, dz)} off the body, the view at {@code yaw}:
     * the forward key while the middle is within 67.5 degrees of the view, with the side key toward it past 22.5 (a
     * person's diagonal walk while the view turns in), and nothing further round - the view turns first. Never a side
     * key alone or the back key: those went up steps sideways and backwards in solo trial 1 (A6).
     */
    public static int stepKeys(double dx, double dz, float yaw) {
        return stepKeys(dx, dz, yaw, STEP_KEYS_REACH);
    }

    /** The forward key's reach at a step (the cosine of 67.5 degrees): further round, nothing - the view turns first. */
    public static final double STEP_KEYS_REACH = 0.38;
    /** The same for a step begun with the view kept on the way (not turned to): 80 degrees. Going at a hillside's
     *  one-block jog diagonally, the step comes round beside the body as it nears it; at 67.5 the keys let go beside it. */
    public static final double STEP_KEYS_REACH_ON_WAY = 0.17;

    /** The same, with the forward key's reach given ({@code reachCos}, the cosine of the angle off the view). */
    public static int stepKeys(double dx, double dz, float yaw, double reachCos) {
        double d = Math.hypot(dx, dz);
        if (d < 1e-3) {
            return 0;
        }
        double rad = Math.toRadians(yaw);
        double fx = -Math.sin(rad);
        double fz = Math.cos(rad);
        double f = (dx * fx + dz * fz) / d;
        double r = (dx * -fz + dz * fx) / d;
        if (f <= reachCos) {
            return 0;
        }
        return KEY_FORWARD | (r > 0.38 ? KEY_RIGHT : r < -0.38 ? KEY_LEFT : 0);
    }

    /** How far round from the view (on a stair, from its way) a step's middle may lie before the view turns to face it
     *  (degrees): within it the forward key reaches the step (stepKeys' 67.5, less a margin), past it the keys alone would
     *  go sideways or back - the trial's six steps gone up 96-154 degrees off the way it went. */
    public static final float STEP_TURN_IN = 60.0F;

    /** Whether a step's middle lies far enough round from the view ({@code off} degrees) for the view to face it. */
    public static boolean stepTurnIn(float off) {
        return Math.abs(off) > STEP_TURN_IN;
    }

    /** Past this (degrees off the view) a step begun with the view on the way is turned to after all: the keys
     *  (STEP_KEYS_REACH_ON_WAY) no longer reach it. */
    public static final float STEP_TURN_IN_LATE = 80.0F;

    /**
     * Whether the view turns to a step: as the step begins, past STEP_TURN_IN off the way's view; once begun, only past
     * STEP_TURN_IN_LATE off the view itself. Judged again at every tick against 60, a one-block jog's step came round past
     * it as the body went at it diagonally, and the view turned 91 degrees in the jump and back after (A6's walks: up
     * steps 26-32 degrees each against 15).
     */
    public static boolean stepTurnIn(float off, boolean begins) {
        return Math.abs(off) > (begins ? STEP_TURN_IN : STEP_TURN_IN_LATE);
    }

    /** How far round from the view a step is brought when the view has to turn to it (degrees): 45, where the forward
     *  key and the side key take the body straight at it. At 55 (to turn less) they took it ten degrees off, up the
     *  hillside, and at a zigzag's first step its shoulder caught on the next step's block in the jump and it fell back
     *  (run 17). */
    public static final float STEP_TURN_TO = 45.0F;

    /**
     * The bearing the view turns to for a step that lies too far round ({@code toStep} its bearing, {@code off} how far
     * round from the view or the way it lies): only so far as brings it STEP_TURN_TO round, where the forward key and
     * the side key toward it take the body to it. Facing the step's middle, the view went round 80 degrees and back at a
     * hillside's jog the body had come to from half a block aside (the way's line, run 3).
     */
    public static float stepTurnTo(float toStep, float off) {
        return toStep - Math.copySign(STEP_TURN_TO, off);
    }

    /** How far across a step's line the body may be on the cell before a step up and go at the step (blocks). */
    public static final double STEP_APPROACH_ACROSS = 0.2;
    /** How far back from the middle of the cell before a step up the body is steered while not yet in line (blocks). */
    public static final double STEP_APPROACH_BACK = 0.3;

    /**
     * Where the body is against a step's line: {@code {across, along}}, across it and along it from the middle of the
     * cell the step is taken from ({@code ax, az}) toward the step's middle ({@code bx, bz}); along is negative short of
     * that middle. A6c: the model's level walk brought the body to a hillside's first step along its face, the step 80-90
     * degrees round; the view turned 40 to it, and the body slid along the face as it rose (4 of 34 steps up, A6b).
     */
    public static double[] acrossStep(double px, double pz, double ax, double az, double bx, double bz) {
        double dx = bx - ax;
        double dz = bz - az;
        double l = Math.hypot(dx, dz);
        if (l < 1e-6) {
            return new double[] {0.0, 0.0};
        }
        dx /= l;
        dz /= l;
        double rx = px - ax;
        double rz = pz - az;
        return new double[] {rx * -dz + rz * dx, rx * dx + rz * dz};
    }

    /**
     * Whether the body on the cell before a step up is in line with the step: {@code across} the line within
     * STEP_APPROACH_ACROSS, and still within it a few ticks on at its speed across ({@code vAcross}, blocks a tick) - come
     * to the line from beside it, it was taken as in line as it crossed and carried on past by a third of a block (A6c,
     * run 1).
     */
    public static boolean squareOn(double across, double vAcross) {
        return Math.abs(across) <= STEP_APPROACH_ACROSS && Math.abs(across + vAcross * 2.5) <= STEP_APPROACH_ACROSS;
    }

    /** The keys' own bearing off the view for a step {@code off} degrees round (stepKeys): the forward key alone within
     *  22.5, else forward and a side key, 45 round. */
    public static float keyAngle(float off) {
        return Math.abs(off) <= 22.5F ? 0.0F : Math.copySign(45.0F, off);
    }

    /** Past this (degrees) the keys' bearing (keyAngle) is off a step's own enough to take the body onto a block beside
     *  it, and the view turns so far as brings it straight (A6c). */
    public static final float STEP_KEYS_OFF = 5.0F;
    /** Within this of the bearing turned to for a step up with a block beside it (degrees), the keys go (Walker.holdForTurn):
     *  at 10 they went 8 off and took the body onto the block (A6c run 8). Over the hands' own AIM_DONE (3.5), where their
     *  turn stops. */
    public static final float STEP_TURN_WAIT = 4.0F;
    /** How far a step up's keys lean off its own way toward its open side when the other has a block (degrees). */
    public static final float STEP_LEAN = 5.0F;

    /** Whether the body, off a step's line by {@code across} and moving toward it at {@code vAcross} a tick, will come to
     *  rest on it with the keys let go (within STEP_APPROACH_ACROSS a few ticks on). */
    public static boolean coastOnto(double across, double vAcross) {
        return Math.abs(across + vAcross * 2.5) <= STEP_APPROACH_ACROSS && across * vAcross < 0.0;
    }

    /** The point the body is steered to on the cell before a step up while not in line with the step: on the step's
     *  line, STEP_APPROACH_BACK back from the cell's middle, so it comes to the step's face square on, not along it. */
    public static double[] approachPoint(double ax, double az, double bx, double bz) {
        double dx = bx - ax;
        double dz = bz - az;
        double l = Math.hypot(dx, dz);
        if (l < 1e-6) {
            return new double[] {ax, az};
        }
        return new double[] {ax - dx / l * STEP_APPROACH_BACK, az - dz / l * STEP_APPROACH_BACK};
    }

    /** How far the way's line on steps may come round before the view goes with it (degrees, holdLine). */
    public static final float LINE_HOLD = 30.0F;
    /** How far from the way's line the view may be as a stair up begins and still be kept (degrees, startLine). */
    public static final float LINE_START_HOLD = 15.0F;

    /**
     * The bearing a stair up begins with: the view as it is ({@code view}) when the way's line ({@code now}, NaN none) is
     * within LINE_START_HOLD of it, else the line. Turned from the walk's look onto the line each time, the view turned
     * at the foot of each stair; kept within the whole LINE_HOLD, it began a zigzag 30 degrees off its line, its first step
     * 75 round from the view.
     */
    public static float startLine(float view, float now) {
        if (Float.isNaN(now)) {
            return view;
        }
        float d = now - view;
        d -= 360.0F * (float) Math.floor((d + 180.0F) / 360.0F);
        return Math.abs(d) <= LINE_START_HOLD ? view : now;
    }

    /**
     * The bearing the view keeps on steps: the one held ({@code held}, NaN none yet) while the way's line now
     * ({@code now}, NaN none: the way's end) is within LINE_HOLD of it, else the line now. The line shifts by 20-30
     * degrees as the next few cells of a hillside's zigzag change shape, and at the way's end it points at the last cell's
     * middle from under a block: followed each tick, the view went 53 degrees round on the last step (A6's walks).
     */
    public static float holdLine(float held, float now) {
        if (Float.isNaN(now)) {
            return held;
        }
        if (Float.isNaN(held)) {
            return now;
        }
        float d = now - held;
        d -= 360.0F * (float) Math.floor((d + 180.0F) / 360.0F);
        return Math.abs(d) <= LINE_HOLD ? held : now;
    }

    /** How far on (blocks along the way) and how wide (blocks either side) the way's line on steps is drawn (wayLine). */
    public static final double WAY_LINE_REACH = 6.0;
    public static final double WAY_LINE_WIDTH = 1.5;

    /**
     * The way's general line on steps: of the next cells' middles {@code (xs[i], zs[i])} in order, within {@code reach}
     * blocks along the way from the body {@code (bx, bz)}, the farthest that every cell before it lies within
     * {@code width} of the line to (and not behind the body). -1 if none is a third of a block off the body. A
     * hillside's one-block jogs and zigzags stay inside the line, so the view on it holds; a corner leaves it until
     * the body is near (the stair's look before, the way three blocks on, swung with each zig: A6's walks).
     */
    public static int wayLine(double bx, double bz, double[] xs, double[] zs, double reach, double width) {
        int best = -1;
        double walked = 0.0;
        double ax = bx;
        double az = bz;
        for (int k = 0; k < xs.length; k++) {
            walked += Math.hypot(xs[k] - ax, zs[k] - az);
            ax = xs[k];
            az = zs[k];
            if (walked > reach) {
                break;
            }
            double dx = xs[k] - bx;
            double dz = zs[k] - bz;
            double l = Math.hypot(dx, dz);
            if (l < 0.33) {
                continue;
            }
            boolean inside = true;
            for (int j = 0; j < k && inside; j++) {
                double px = xs[j] - bx;
                double pz = zs[j] - bz;
                inside = Math.abs(px * dz - pz * dx) / l <= width && (px * dx + pz * dz) / l >= -0.5;
            }
            if (inside) {
                best = k;
            }
        }
        return best;
    }

    /** Within this of a faced step's middle (degrees) the view is on it: further off the turn to it is kept going. */
    public static final float STEP_AIMED = 22.5F;

    /**
     * Whether the body is in line with a step up's cell ({@code toX, toZ}), for the jump: coming at it across one of its
     * faces, the body within 0.25 of the cell's middle along that face - its half-width inside the cell's own width, so
     * rising it does not catch on the block beside the step. A jump nearly half a block aside went up beside a one-wide
     * notch's step, hit the wall there and came down, four times in a walk; the keys toward the middle bring the body in
     * line first. Coming at a corner, or inside the cell already: in line.
     */
    public static boolean stepInLine(int toX, int toZ, double bodyX, double bodyZ) {
        double outX = Math.max(0.0, Math.max(toX - bodyX, bodyX - (toX + 1)));
        double outZ = Math.max(0.0, Math.max(toZ - bodyZ, bodyZ - (toZ + 1)));
        if (outX > 0.0 && outZ > 0.0 || outX == 0.0 && outZ == 0.0) {
            return true;
        }
        return outX > 0.0 ? Math.abs(bodyZ - (toZ + 0.5)) <= 0.25 : Math.abs(bodyX - (toX + 0.5)) <= 0.25;
    }

    /** Within this of a step's face (blocks, the body's middle: its half-width is 0.3) the body is against it. */
    public static final double STEP_FACE_NEAR = 0.35;

    /** Ticks a jump takes to bring the feet over a block's top: held against the face till then, the body slides along it. */
    public static final double STEP_RISE_TICKS = 3.0;

    /**
     * The same with the body's motion ({@code vx, vz} a tick) and the step's own way ({@code dirX, dirZ}: from the cell
     * before it, each -1, 0 or 1). A straight step is gone up across its own face only, never from its corner or a side;
     * a diagonal one from its corner too. Short of the face, in line only if the motion carries the body across it within
     * 0.25 of the middle, counting the slide along it while the feet rise (STEP_RISE_TICKS); against the face
     * (STEP_FACE_NEAR), by where it is. Going at a hillside's jog diagonally, the body came into the face's middle band
     * still moving along the face, jumped 0.8 short of it, was carried past the step and fell back (the way's line, run
     * 2); jumping at a straight step's corner, beside a block two high, it fell back too (run 4).
     */
    public static boolean stepInLine(int toX, int toZ, double bodyX, double bodyZ, double vx, double vz, int dirX, int dirZ) {
        double outX = Math.max(0.0, Math.max(toX - bodyX, bodyX - (toX + 1)));
        double outZ = Math.max(0.0, Math.max(toZ - bodyZ, bodyZ - (toZ + 1)));
        if (outX == 0.0 && outZ == 0.0) {
            return true;
        }
        boolean diagonal = dirX != 0 && dirZ != 0;
        if (outX > 0.0 && outZ > 0.0) {
            return diagonal;
        }
        if (!diagonal && (outX > 0.0 ? dirX == 0 : dirZ == 0)) {
            return false; // at a straight step's side
        }
        double out = outX > 0.0 ? outX : outZ;
        if (out <= STEP_FACE_NEAR) {
            // against the face: where it is, and where its slide along the face takes it while the feet rise (A6c: come
            // in line still moving along the face, the jump carried it onto the next step's block beside it, and it fell
            // back)
            double slide = outX > 0.0 ? bodyZ + vz * STEP_RISE_TICKS - (toZ + 0.5) : bodyX + vx * STEP_RISE_TICKS - (toX + 0.5);
            return stepInLine(toX, toZ, bodyX, bodyZ) && Math.abs(slide) <= 0.25;
        }
        // the speed into the face, and where along it the body comes over it
        double into = outX > 0.0 ? vx * Math.signum(toX + 0.5 - bodyX) : vz * Math.signum(toZ + 0.5 - bodyZ);
        double along = outX > 0.0 ? vz : vx;
        if (into < 0.02 || Math.abs(along) > into) {
            return false; // not coming at the face (within 45 degrees of square to it)
        }
        double t = (out - 0.3) / into;
        if (t > 8.0) {
            return false; // too slow: down again before it gets there
        }
        t = Math.max(t, STEP_RISE_TICKS);
        double across = outX > 0.0 ? bodyZ + vz * t - (toZ + 0.5) : bodyX + vx * t - (toX + 0.5);
        return Math.abs(across) <= 0.25;
    }

    /** How near home (blocks) a furnace or crafting table it set down for a step may stay: the home's own. */
    public static final double KEEP_BY_HOME = 16.0;

    /**
     * Whether a furnace or crafting table a step set down for itself is taken back when the step ends: always, but by
     * home ({@code fromHome}, infinite with none). With the meals of round F a furnace went down at nearly every meal
     * cooked in the field and stayed there (round F's review, 2026-12-09: no scaffold left, the user's rule for NookAI).
     */
    public static boolean takeBack(double fromHome) {
        return fromHome > KEEP_BY_HOME;
    }

    /**
     * Whether what a craft or smelt set down (a table, a furnace) stays standing when it ends, for the job queued right
     * after: only when that job is a craft or a smelt too ({@code nextUsesIt}) and the block is within the reach it looks
     * for one in ({@code distance}, {@code nextReach}); otherwise taken back now. In solo trial 2 (2026-12-10) the table
     * was picked up between the stone pickaxe and the stone axe, set down again into its own body, and the axe, the
     * sword and the furnace were lost: a person sets the table down once for a run of crafts and picks it up after.
     */
    public static boolean keepForNext(boolean nextUsesIt, double distance, double nextReach) {
        return nextUsesIt && distance <= nextReach;
    }

    /**
     * Whether the walker keeps to the hall's grounds (its box and 30 blocks behind it, 8 under): only for that hall's own
     * work, its dig or its resume ({@code hallWork}) - no way through the caves beside it. After the room was dug,
     * a goto up to the surface from its way in was kept below y 63 by them, dug 26 blocks along their floor and failed
     * with "no way there" (solo trial 2, 2026-12-10).
     */
    public static boolean keepToHall(boolean hallWork) {
        return hallWork;
    }

    /**
     * Whether a break of the block that stood at the cell is done, by what is there now. {@code whole}: broken for itself
     * (a mushroom picked, a plant mined for seeds) - done only once it is gone; else broken out of the way, done once
     * nothing there stops the body (a plant it walks through counts as gone at once). {@code was}: the block the whole
     * break began on.
     */
    public static boolean breakDone(BlockGetter level, BlockPos pos, BlockState state,
            boolean whole, net.minecraft.world.level.block.@Nullable Block was) {
        boolean noCollision = state.getCollisionShape(level, pos).isEmpty();
        if (whole) {
            if (state.isAir() || was != null && !state.is(was) && !(state.getBlock() instanceof net.minecraft.world.level.block.FallingBlock)) {
                return true;
            }
            if (!state.getFluidState().isEmpty() && noCollision && state.canBeReplaced()) {
                return true; // water came in where it was
            }
            if (noCollision) {
                return false; // a plant: broken, not walked through
            }
        }
        if (state.isAir() || noCollision && !state.canBeReplaced() && state.getFluidState().isEmpty()) {
            return true;
        }
        return state.canBeReplaced() && noCollision; // grass, snow layers: nothing in the way
    }

    /**
     * Whether a block broken as a job's own target is broken whole: one with nothing to stand in the body's way (a
     * mushroom, a flower, a sapling) is - else the break counts it gone before a swing. In solo trial 3 (2026-12-10) 31
     * "pick up a brown mushroom" detours each ended at once, none picked, the mushrooms still standing after.
     */
    public static boolean breakWhole(BlockGetter level, BlockPos pos, BlockState state) {
        return !state.isAir() && state.getCollisionShape(level, pos).isEmpty() && !state.canBeReplaced();
    }

    /** How long (ticks) the breaks of one cell are counted together. */
    public static final long REGROW_WINDOW = 6000;

    /**
     * Whether a cell broken {@code breaks} times in {@code sinceFirst} ticks is one that comes back: the third time within
     * five minutes - not sand or gravel ({@code falls}), which comes down into the same cell block after block. In solo
     * trial 2 (2026-12-10) it broke a cobblestone at -10 65 -2 148 times in 27 minutes: a stair down held in by a hall's
     * grounds dug under its own feet, and the way back up set the block there again, round after round.
     */
    public static boolean regrows(int breaks, long sinceFirst, boolean falls) {
        return !falls && breaks >= 3 && sinceFirst <= REGROW_WINDOW;
    }

    /** Why a cell keeps coming back, said when it is left alone: lava and water meeting beside it (a cobblestone maker),
     *  its own block (a pillar or bridge of its own, set there again by its own way back), or neither known. */
    public static String regrowWhy(boolean lavaBeside, boolean waterBeside, boolean ownBlock) {
        if (lavaBeside && waterBeside) {
            return "lava and water meet there, can't dig through";
        }
        return ownBlock ? "its own steps put it back each time" : "it comes back each time";
    }

    /** Ticks a stair or tunnel goes without a new step, or a walk without getting a block nearer, before it gives up:
     *  no job repeats the same step for minutes (solo trial 2's 27-minute loop). */
    public static final long NO_HEADWAY_DIG = 2400;
    public static final long NO_HEADWAY_WALK = 3600;

    public static boolean noHeadway(long ticksWithout, long limit) {
        return ticksWithout > limit;
    }

    /** Pitch (degrees down) from which a look at a point behind the feet is taken as one ahead (the bridge's edge). */
    public static final float STEEP = 70.0F;

    /**
     * Whether a look at a point {@code pitchDown} degrees down, {@code along} blocks ahead of the eyes (behind: under 0),
     * keeps the heading and turns only the pitch. Setting a bridge's block, the face it goes against is a hand's breadth
     * behind the feet and two blocks down: looked at straight, the view swung half a turn back and forth at every block
     * (solo trial 2, 2026-12-10, "the view whirls" five and six times a minute). So steeply down, ahead or behind are a
     * few degrees apart.
     */
    public static boolean keepHeading(float pitchDown, double along) {
        return pitchDown >= STEEP && along < 0.0;
    }

    /** How far round the body (blocks, level) a cell to set a block down in must keep clear of it. */
    public static final double SET_DOWN_CLEAR = 0.1;

    /**
     * Whether the cell (cx, cy, cz) overlaps the body standing at (px, py, pz) ({@code halfWidth}, {@code height}), with
     * {@link #SET_DOWN_CLEAR} round it on the level: the game refuses a block set down into the player. In solo trial 2
     * it stood at x -19.29 on the edge of a ledge, its feet's cell -20 (floor of x) but its body reaching 0.01 into -19,
     * the ledge's top, which was chosen for the table; sneaking held it on the edge, and the table waited 80 s.
     */
    public static boolean bodyOverlaps(double px, double py, double pz, double halfWidth, double height, int cx, int cy, int cz) {
        double w = halfWidth + SET_DOWN_CLEAR;
        return px - w < cx + 1 && px + w > cx && pz - w < cz + 1 && pz + w > cz && py < cy + 1 && py + height > cy;
    }

    /** How far a glance while it stands planning may go from the way it faced (degrees): a look aside, not a turn round. */
    public static final float GLANCE_MAX = 50.0F;

    /**
     * Where a glance while it stands planning turns to: the wanted yaw, kept within {@link #GLANCE_MAX} of the yaw it
     * faced when the plan began ({@code anchor}) - not of where the last glance left it. In solo trial 1 the glances
     * walked on from each other: 231 degrees while it moved 0.1 m, planning.
     */
    public static float glance(float anchor, float wanted) {
        float off = wrap(wanted - anchor);
        return anchor + Math.max(-GLANCE_MAX, Math.min(GLANCE_MAX, off));
    }

    private static float wrap(float deg) {
        float d = deg % 360.0F;
        if (d >= 180.0F) {
            d -= 360.0F;
        }
        if (d < -180.0F) {
            d += 360.0F;
        }
        return d;
    }
}

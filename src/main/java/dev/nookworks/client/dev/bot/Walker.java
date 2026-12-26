package dev.nookworks.client.dev.bot;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.nookworks.dev.bot.path.Goal;
import dev.nookworks.dev.bot.path.Move;
import dev.nookworks.dev.bot.path.PathWorld;
import dev.nookworks.dev.bot.path.Pathfinder;
import dev.nookworks.dev.bot.path.Step;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import dev.nookworks.Clamp;
import net.minecraft.util.Mth;

/**
 * Takes the walker along a path: plans it (a slice of the search each tick), then turns each step into keys and clicks -
 * walking and sprinting, jumping up and off, swimming, climbing, running jumps, blocks broken on the way with the right
 * tool, bridges set down from a sneak at the edge, pillars jumped up, doors opened. It watches itself as it goes: a path
 * the world has changed under, a fall off it, getting stuck - and plans again from where it is.
 */
final class Walker {
    enum State { IDLE, PLANNING, MOVING, DONE, FAILED }

    private static final long PLAN_NANOS = 12_000_000L;
    private static final int MAX_REPLANS = 12;
    /** Partial paths walked on one trip, each a leg nearer the goal: a long trip is many. */
    private static final int MAX_LEGS = 40;

    private State state = State.IDLE;
    private @Nullable Goal goal;
    private @Nullable Pathfinder search;
    private List<Step> path = List.of();
    private int index;
    /** The cell the current step starts from. */
    private BlockPos from = BlockPos.ZERO;
    private Acts.@Nullable Breaker breaker;
    private int breakIndex;
    private int phaseTicks;
    /** Ticks stood ready on an elevator, and ticks waited there for whoever rode first to step off above. */
    private int rideTicks;
    private int rideWait;
    private boolean placed;
    private int stuck;
    private double bestDistance = Double.MAX_VALUE;
    private int replans;
    private int planTicks;
    private @Nullable String failure;
    private boolean mayBreak = true;
    private boolean mayPlace = true;
    private boolean ownHands;

    /** Whether this walk's plain steps are the human hands' (bot set hands human, and not a walk on its own hands). */
    private boolean human() {
        return HumanHands.on() && !this.ownHands;
    }
    /** A door or gate it opened, to close again once through (a person shuts the door behind them). */
    private @Nullable BlockPos openedDoor;
    private int closeTicks;
    /** Blocks it set down to get about (bridges, pillars), for tidying up after. */
    final List<BlockPos> scaffold = new ArrayList<>();

    State state() {
        return this.state;
    }

    @Nullable String failure() {
        return this.failure;
    }

    /** Steps left of the path (for the state file). */
    int remaining() {
        return Math.max(0, this.path.size() - this.index);
    }

    @Nullable Step current() {
        return this.index < this.path.size() ? this.path.get(this.index) : null;
    }

    List<Step> path() {
        return this.path;
    }

    /** Whether the walker is on the way to this very goal (not one another task gave it meanwhile). */
    boolean isFor(Goal goal) {
        return this.goal == goal;
    }

    void go(Goal goal) {
        this.go(goal, true);
    }

    /** {@code mayBreak}: whether blocks may be broken on the way at all (never, to pick up an item: no digging after
     *  every drop that rolls into a hole). */
    void go(Goal goal, boolean mayBreak) {
        this.go(goal, mayBreak, true);
    }

    /** {@code mayPlace}: whether blocks may be set down on the way (a run from a creeper does neither: a block broken or
     *  set down is a standstill with it lit beside it). */
    void go(Goal goal, boolean mayBreak, boolean mayPlace) {
        this.go(goal, mayBreak, mayPlace, false);
    }

    /** A walk; {@code ownHands}: on the walker's own hands even with the human hands on - a run from a creeper, where the
     *  model's slow start (sprint alone while it turned, ten ticks) let one light beside it (round J). */
    void go(Goal goal, boolean mayBreak, boolean mayPlace, boolean ownHands) {
        this.mayBreak = mayBreak;
        this.mayPlace = mayPlace;
        this.ownHands = ownHands;
        this.goal = goal;
        // (an edge crouch held over from the walk before is not this one's)
        this.edgeHold = 0;
        this.sprinting = false;
        this.replans = 0;
        this.legs = 0;
        this.failure = null;
        this.goalBest = Double.MAX_VALUE;
        this.goalBestAt = 0;
        this.walkTicks = 0;
        this.plan();
    }

    private int legs;
    /** The nearest it has got to the goal (the goal's estimate), and when: no block nearer in three minutes and the walk
     *  gives up (BotRules.noHeadway) - not one leg after another round the same cell. */
    private double goalBest = Double.MAX_VALUE;
    private long goalBestAt;
    /** Ticks walked or planned since go (not while paused or put aside). */
    private long walkTicks;

    void stop(Minecraft mc) {
        if (this.breaker != null && mc.gameMode != null) {
            mc.gameMode.stopDestroyBlock();
        }
        this.state = State.IDLE;
        this.search = null;
        this.path = List.of();
        this.breaker = null;
        this.goal = null;
    }

    private void plan() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        var ab = Bot.abilities(mc);
        ab.canBreak &= this.mayBreak;
        if (!this.mayPlace) {
            ab.placeBlocks = 0;
        }
        PathWorld world = new PathWorld(player.level(), ab);
        this.search = new Pathfinder(world, feetCell(player), this.goal);
        this.state = State.PLANNING;
        this.planTicks = 0;
    }

    private void fail(String why) {
        this.failure = why;
        this.state = State.FAILED;
        this.search = null;
    }

    static BlockPos feetCell(LocalPlayer player) {
        return BlockPos.containing(player.getX(), player.getY() + 0.01, player.getZ());
    }

    /** One tick of walking. */
    void tick(Minecraft mc, Controls c) {
        LocalPlayer player = mc.player;
        switch (this.state) {
            case IDLE, DONE, FAILED -> {
                return;
            }
            default -> {
            }
        }
        // no headway: three minutes without getting a block nearer the goal and the walk ends, whatever the legs and
        // replans say (a goal with no measure of nearness, an estimate of nought, is not watched)
        BlockPos feet = feetCell(player);
        double est = this.goal.estimate(feet.getX(), feet.getY(), feet.getZ());
        this.walkTicks++;
        if (est <= 0.0 || est < this.goalBest - Goal.PER_BLOCK) {
            this.goalBest = Math.min(this.goalBest, est);
            this.goalBestAt = this.walkTicks;
        } else if (dev.nookworks.dev.bot.BotRules.noHeadway(this.walkTicks - this.goalBestAt, dev.nookworks.dev.bot.BotRules.NO_HEADWAY_WALK)) {
            c.stopMoving();
            if (this.breaker != null && mc.gameMode != null) {
                mc.gameMode.stopDestroyBlock();
            }
            this.fail("no headway for three minutes: no nearer than " + Math.round(this.goalBest / Goal.PER_BLOCK) + " blocks off");
            return;
        }
        switch (this.state) {
            case PLANNING -> {
                c.stopMoving();
                this.planTicks++;
                if (this.human()) {
                    this.waitLook(player, c);
                }
                Pathfinder.Status status = this.search.run(PLAN_NANOS);
                if (status == Pathfinder.Status.SEARCHING) {
                    if (this.planTicks <= 200) {
                        return;
                    }
                    // out of planning time: on along the best partial path, and plan the rest from its end
                    status = this.search.stop();
                    if (status != Pathfinder.Status.PARTIAL) {
                        this.fail("planning took too long");
                        return;
                    }
                    Bot.event("path", "long way: a leg of " + this.search.path().size() + " steps first");
                }
                if (status == Pathfinder.Status.FAILED) {
                    if (this.goal.reached(feetCell(player).getX(), feetCell(player).getY(), feetCell(player).getZ())) {
                        this.state = State.DONE;
                    } else {
                        String why = this.search.whyNot();
                        this.fail("no way there (" + this.search.expanded() + " places tried)" + (why.isEmpty() ? "" : "; shut off by " + why));
                    }
                    return;
                }
                this.path = new ArrayList<>(this.search.path());
                this.search = null;
                this.index = 0;
                this.from = feetCell(player);
                this.beginStep();
                if (this.path.isEmpty()) {
                    this.state = State.DONE;
                    return;
                }
                this.state = State.MOVING;
            }
            case MOVING -> this.move(mc, c);
            default -> {
            }
        }
    }

    private void beginStep() {
        this.breaker = null;
        this.breakIndex = 0;
        this.phaseTicks = 0;
        this.rideTicks = 0;
        this.rideWait = 0;
        this.placed = false;
        this.stuck = 0;
        this.bestDistance = Double.MAX_VALUE;
    }

    private @Nullable BlockPos lastStuck;

    /** Cells it got stuck by twice, and when: the planner keeps off them for two minutes. */
    static final java.util.Map<BlockPos, Long> shunned = new java.util.HashMap<>();
    /** Cells the eyes saw no floor under, and when: walls to the planner for two minutes. */
    static final java.util.Map<BlockPos, Long> seenEmpty = new java.util.HashMap<>();
    /** Steps refused for the eyes, all told (bot_state). */
    static int vetoes;

    private void replan(String why) {
        if (++this.replans > MAX_REPLANS) {
            this.fail("kept losing the way: " + why);
            return;
        }
        Bot.event("replan", why);
        this.plan();
    }

    private void move(Minecraft mc, Controls c) {
        LocalPlayer player = mc.player;
        if (this.index >= this.path.size()) {
            BlockPos at = feetCell(player);
            if (this.goal.reached(at.getX(), at.getY(), at.getZ())) {
                c.stopMoving();
                this.state = State.DONE;
            } else if (++this.legs > MAX_LEGS) {
                this.fail("still not there after " + MAX_LEGS + " legs");
            } else {
                // a leg walked, nearer: not a way lost (those count to MAX_REPLANS)
                Bot.event("replan", "partial path walked; on toward the goal");
                this.plan();
            }
            return;
        }
        if (stepLine && stepFace) {
            this.catchUp(player);
        }
        Step step = this.path.get(this.index);
        this.phaseTicks++;
        if (this.ledgeFor != step) {
            this.ledgeFor = step; // the step itself: each step of a stair down is a way of one step, index 0 every time
            double startFeet = this.index > 0 ? this.path.get(this.index - 1).standY() : player.getY();
            this.ledge = (step.move() == Move.DESCEND || step.move() == Move.ASCEND) && step.breaks().isEmpty() && !step.placesBlock()
                    && dev.nookworks.dev.bot.BotRules.ledgeLanding(player.level(), this.from, step.to(), startFeet);
        }

        // fallen off the way, or carried off it (water, a push)
        BlockPos at = feetCell(player);
        if (at.distManhattan(step.to()) > 4 && at.distManhattan(this.from) > 4) {
            this.replan("off the path at " + at.toShortString());
            return;
        }
        // the world changed ahead: a block in the way that was not, a floor gone
        if (this.phaseTicks % 10 == 1 && !this.stillGood(player)) {
            this.replan("the way ahead changed");
            return;
        }

        // 1. blocks to break first
        while (this.breakIndex < step.breaks().size()) {
            if (this.breaker == null) {
                this.breaker = new Acts.Breaker(step.breaks().get(this.breakIndex)).way();
            }
            if (!this.breaker.tick(mc, c)) {
                return;
            }
            if (this.breaker.failure() != null) {
                this.replan(this.breaker.failure());
                return;
            }
            this.breaker = null;
            this.breakIndex++;
        }

        Vec3 target = new Vec3(step.to().getX() + 0.5, step.standY(), step.to().getZ() + 0.5);
        double horizontal = Math.hypot(target.x - player.getX(), target.z - player.getZ());
        // on top of the step's cell but a block higher than planned (a jump up a stair that took two): a new way from
        // here, not a turn after the point under its feet - spinning there it walked off and dropped two (round 3b)
        // (within a block and a half: it hops onto the block beside the step's as often as onto the step's own)
        if ((step.move() == Move.ASCEND || step.move() == Move.WALK) && player.onGround() && horizontal < 1.6
                && player.getY() - step.standY() > 0.9 && player.getY() - step.standY() < 2.5) {
            c.stopMoving();
            this.replan("on a block higher than the step at " + step.to().toShortString());
            return;
        }
        // the eyes, fresh, saw that column empty at the step's floor - rays went down through it and landed lower: the
        // step is refused and the cell walled off for two minutes, whatever the planner's rules said (in #3 a rule took
        // wall cells for bedrock, the numbers agreed with the rule, and it walked off edges the user saw at a glance)
        // (not a floor whose top is not whole - a stair block, a slab - nor a step of a stair it follows down: in solo trial
        // 1 every step down an oak stair was refused, and it wandered off the stair's side, 2026-12-09)
        if ((step.move() == Move.WALK || step.move() == Move.ASCEND || step.move() == Move.DESCEND) && !step.placesBlock()
                && step.standY() == step.to().getY() && horizontal > 0.3
                && dev.nookworks.dev.bot.VisionRules.vetoStep(dev.nookworks.client.dev.vision.VisionSignal.floor(),
                        step.to().getX(), step.to().getY(), step.to().getZ(), System.currentTimeMillis(),
                        partialFloor(player.level(), step.to()), this.stairDown(this.index))) {
            BlockPos cell = step.to().immutable();
            seenEmpty.put(cell, Minecraft.getInstance().level.getGameTime());
            vetoes++;
            c.stopMoving();
            var seen = dev.nookworks.client.dev.vision.VisionSignal.floor();
            boolean lava = seen != null && seen.at(cell.getX(), cell.getY(), cell.getZ()) == 'L';
            Bot.event("vision", (lava ? "lava seen at " : "no floor seen at ") + cell.toShortString() + ": step refused");
            this.replan("the eyes saw no floor at " + cell.toShortString());
            return;
        }
        double distance = target.distanceTo(player.position());
        if (distance < this.bestDistance - 0.04) {
            this.bestDistance = distance;
            this.stuck = 0;
        } else if (++this.stuck > 70) {
            // stuck by the same cell twice: that cell is shunned for two minutes, so the next plan goes another way (on a
            // low block, it took a step up it could not jump eleven times running, 2026-11-22)
            BlockPos cell = step.to().immutable();
            if (cell.equals(this.lastStuck)) {
                shunned.put(cell, Minecraft.getInstance().level.getGameTime());
            }
            this.lastStuck = cell;
            this.replan("stuck by " + step.to().toShortString());
            return;
        }

        c.stopMoving();
        if (this.closeDoor(mc, player, c)) {
            return;
        }
        switch (step.move()) {
            case PILLAR -> {
                if (this.pillar(mc, c, step)) {
                    this.advance(player);
                }
                return;
            }
            case CLIMB -> this.climb(player, c, step, target, horizontal);
            // (from the first step not yet passed: drifted past a cell's middle, a point from it lay behind, and it turned
            // round in the water - a whirl by the shore, round F)
            case SWIM -> this.swim(player, c, target, horizontal,
                    this.pointAhead(player, this.passed(player, this.index) ? this.index + 1 : this.index, 2.5));
            case PARKOUR -> this.parkour(player, c, step, target);
            case RIDE -> this.ride(player, c, step);
            default -> {
                if (step.placesBlock() && !this.bridge(mc, c, step)) {
                    return;
                }
                this.walk(mc, player, c, step, target, horizontal);
            }
        }
        // a little nudge when it makes no headway: a jump frees it from most corners (not on a step down: off its edge,
        // the jump made a drop of three one of four, stage C)
        // (nor crouched by an edge, nor shuffling onto the last cell: it hopped onto a block at a tunnel's end, stage C2)
        // (nor on an elevator, where a jump is a ride)
        if (this.stuck > 25 && this.stuck % 15 == 0 && (player.onGround() || player.isInWater()) && step.move() != Move.DESCEND
                && step.move() != Move.RIDE && !c.sneak
                && !(this.index + 1 >= this.path.size() && horizontal < 1.5)) {
            c.jump = true;
        }
        if (this.arrived(player, step, target, horizontal)) {
            this.advance(player);
        }
    }

    /**
     * With the human hands (A6c): the cells of the level walk the body has gone by without coming to their middles, taken
     * as walked - the step becomes the cell further on that the body is by (within 1.2 of its middle, and nearer it than
     * the step's own by 0.3), up to four on and not past a step up or down. The model's walk cuts corners: up to three
     * cells behind the body, the step's index kept the cell before a hillside's first step from being steered to (A6b).
     */
    private void catchUp(LocalPlayer player) {
        if (player.tickCount - this.handsTick > 20 || !player.onGround() || this.breaker != null || this.breakIndex != 0) {
            return;
        }
        Step step = this.path.get(this.index);
        if (step.move() != Move.WALK || !step.breaks().isEmpty() || step.placesBlock()) {
            return;
        }
        double best = Math.hypot(step.to().getX() + 0.5 - player.getX(), step.to().getZ() + 0.5 - player.getZ()) - 0.3;
        int to = -1;
        for (int j = this.index + 1; j < Math.min(this.path.size(), this.index + 5); j++) {
            Step s = this.path.get(j);
            double dy = player.getY() - s.standY();
            if (s.move() != Move.WALK || !s.breaks().isEmpty() || s.placesBlock() || dy <= -0.5 || dy >= 0.6) {
                break;
            }
            double d = Math.hypot(s.to().getX() + 0.5 - player.getX(), s.to().getZ() + 0.5 - player.getZ());
            if (j + 1 < this.path.size() && this.path.get(j + 1).move() == Move.ASCEND && d < 2.0) {
                // the cell a step up is taken from, within beforeStepUp's reach: steered to from here (the body went by a
                // block and a half aside of the way, and was by the step's face before the index came to that cell)
                to = j;
                break;
            }
            if (d < 1.2 && d < best) {
                best = d;
                to = j;
            }
        }
        while (to > this.index) {
            this.advance(player);
        }
    }

    private void advance(LocalPlayer player) {
        Step done = this.path.get(this.index);
        if (done.place() != null) {
            this.scaffold.add(done.place());
        }
        this.from = done.to();
        this.index++;
        this.beginStep();
    }

    /** Whether the next few steps can still be taken as planned. */
    private boolean stillGood(LocalPlayer player) {
        PathWorld world = new PathWorld(player.level(), Bot.abilities(Minecraft.getInstance()));
        for (int i = this.index; i < Math.min(this.path.size(), this.index + 4); i++) {
            Step s = this.path.get(i);
            if (!s.breaks().isEmpty() || s.placesBlock() || s.move() == Move.PILLAR) {
                break; // past here the plan counts on its own changes
            }
            BlockPos p = s.to();
            if (world.kind(p.getX(), p.getY(), p.getZ(), false) == PathWorld.Kind.NONE) {
                return false;
            }
            if (s.move() == Move.RIDE) {
                // the elevators still there, and nothing set down over the one it is to come up on
                BlockPos off = i == this.index ? this.from : this.path.get(i - 1).to();
                if (!p.equals(world.ride(off.getX(), world.standY(off.getX(), off.getY(), off.getZ(), false), off.getZ(), p.getY() > off.getY()))) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean arrived(LocalPlayer player, Step step, Vec3 target, double horizontal) {
        double dy = player.getY() - step.standY();
        boolean settled = player.onGround() || player.isInWater() || player.onClimbable();
        // the cell before a step up, with the human hands (A6c): reached once the body is in line with the step, so the
        // step is come at square on - taken as passed from beside the step's face, it went at it along the face
        // (not while the line lies past the keys' reach: then as before, and the step's own turn takes it; and with the
        // hands the model's though a tick was the walker's own - its answer late, about one tick in six - or the cell was
        // taken by the walker's rule then, off the line and moving across it, A6c run 4)
        if (stepLine && stepFace && player.tickCount - this.handsTick <= 20 && step.move() == Move.WALK
                && this.index + 1 < this.path.size() && this.path.get(this.index + 1).move() == Move.ASCEND
                && step.breaks().isEmpty() && !step.placesBlock() && this.approachMissed != player.tickCount) {
            double[] a = this.acrossStep(player, step, this.path.get(this.index + 1));
            return settled && dy > -0.5 && dy < 0.6 && dev.nookworks.dev.bot.BotRules.squareOn(a[0], a[2]) && a[1] > -1.0;
        }
        // the human hands do not walk to each cell's middle as the walker does: a step on the way is taken once passed (a
        // stair down was missed by a hand's width, and the view turned round to it - stage C's first run, 2026-12-07)
        if (player.tickCount - this.handsTick <= 2 && this.index + 1 < this.path.size()
                && (step.move() == Move.WALK || step.move() == Move.ASCEND || step.move() == Move.DESCEND)
                && step.breaks().isEmpty() && !step.placesBlock() && dy > -0.5 && dy < 0.6 && settled
                && (horizontal < 0.5 || this.passed(player, this.index))) {
            return true;
        }
        return switch (step.move()) {
            // a swimmer floats: a cell below the surface counts as reached from a little above it
            case SWIM -> horizontal < 0.45 && player.getY() - step.to().getY() < 1.3 && step.to().getY() - player.getY() < 0.7;
            case CLIMB -> horizontal < 0.7 && Math.abs(player.getY() - step.to().getY()) < 0.3;
            case DESCEND -> horizontal < 0.4 && dy > -0.5 && dy < 0.6 && settled;
            default -> {
                // on a straight walk, take the next cell before stopping at this one's middle; up a stair the same, the
                // next step taken once it has landed on this one (it walked to each step's middle and stood there
                // before jumping to the next: 「階段なのに、まっすぐ上らずジャンプしながら進んでくる」, 2026-11-22)
                boolean through = (step.move() == Move.WALK || step.move() == Move.ASCEND) && this.index + 1 < this.path.size()
                        && this.flowsOn(step) && (step.move() == Move.WALK || this.straightOn(step));
                yield horizontal < (through ? 0.62 : 0.33) && dy > -0.5 && dy < 0.6 && settled;
            }
        };
    }

    /** Whether the next step goes on the way this one went (a straight stair). */
    private boolean straightOn(Step step) {
        Step next = this.path.get(this.index + 1);
        int dx = step.to().getX() - this.from.getX();
        int dz = step.to().getZ() - this.from.getZ();
        return next.to().getX() - step.to().getX() == dx && next.to().getZ() - step.to().getZ() == dz;
    }

    /** Whether the next step goes on from this one without anything to stop for. */
    private boolean flowsOn(Step step) {
        Step next = this.path.get(this.index + 1);
        return next.breaks().isEmpty() && !next.placesBlock() && (next.move() == Move.WALK || next.move() == Move.ASCEND
                || next.move() == Move.DESCEND) && Math.abs(next.to().getY() - step.to().getY()) <= 1;
    }

    /**
     * When set ({@code bot policywalk X Y Z}), the plain steps' keys and turn come from the learned policy (the eyes'
     * process, VisionSignal.act): the planner and this walker still choose the way step by step - the step's cell is the
     * policy's waypoint - and do the breaking, placing, climbing and swimming themselves (NookAI vision round 2).
     */
    static volatile boolean handsOff;
    /** Ticks the edge crouch is still held after the last edge cell. */
    private int edgeHold;
    /** With hands off, whether the policy also turns the view (bot policywalk X Y Z steer); else the walker does. */
    static volatile boolean handsOffSteer;

    /** The tick the human hands last drove a step ({@link HumanHands}). */
    private int handsTick = -1000;
    /** With the human hands: whether it is on a sprint along a clear straight. */
    private boolean sprinting;
    /** Standing while it plans (human hands): when the next glance comes and the one now ends (plan ticks), and where. */
    private int nextGlance;
    private int glanceEnd;
    private float glanceYaw;
    private float glancePitch;
    private final java.util.Random glances = new java.util.Random(7L);

    /**
     * Standing while it plans, with the human hands: on a plan longer than a moment it turns toward the goal (eased, as a
     * walk turns) and holds it, and now and then glances aside - at something the eyes' detector boxed, else a little off
     * to a side - and back. Frozen for up to ten seconds while the planner searched, it was the plainest sign of a bot
     * in stage C; the model's own hands while it waits swayed, so these are the walker's.
     */
    private void waitLook(LocalPlayer player, Controls c) {
        // (a second's plan first, then the goal's way only when it lies well off the view: turned to the goal at every short
        // plan, then to the way's start, it looked about before each walk - solo trial 1, 2026-12-09)
        if (this.planTicks < WAIT_LOOK_AFTER) {
            return;
        }
        BlockPos g = this.goal != null ? this.goal.where() : null;
        float goalYaw = player.getYRot();
        if (g != null) {
            double dx = g.getX() + 0.5 - player.getX();
            double dz = g.getZ() + 0.5 - player.getZ();
            if (dx * dx + dz * dz > 2.25) {
                goalYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            }
        }
        if (this.planTicks == WAIT_LOOK_AFTER) {
            this.glanceYaw = goalYaw;
            this.nextGlance = WAIT_LOOK_AFTER + 60 + this.glances.nextInt(40);
            this.glanceEnd = 0;
            this.goalLook = Math.abs(Mth.wrapDegrees(goalYaw - player.getYRot())) > 35.0F;
            // the way it faces while it plans: the glances go from it and come back to it (they walked on from each other)
            this.anchorYaw = this.goalLook ? goalYaw : player.getYRot();
        }
        if (this.planTicks == this.nextGlance) {
            float yaw = this.anchorYaw + (this.glances.nextBoolean() ? 1 : -1) * (25 + this.glances.nextInt(25));
            float pitch = 5 + this.glances.nextInt(20);
            JsonObject seen = dev.nookworks.client.dev.vision.VisionSignal.latest(1500L);
            if (seen != null && seen.has("det") && seen.get("det").isJsonArray()) {
                double best = 0.0;
                for (var e : seen.getAsJsonArray("det")) {
                    JsonObject d = e.getAsJsonObject();
                    double b = d.has("bearing") ? d.get("bearing").getAsDouble() : 0.0;
                    double p = d.has("p") ? d.get("p").getAsDouble() : 0.0;
                    if (!"lava".equals(d.get("c").getAsString()) && Math.abs(b) > 8.0 && Math.abs(b) < 50.0 && p > best) {
                        best = p;
                        yaw = player.getYRot() + (float) b;
                        var box = d.getAsJsonArray("box");
                        // the frame is 216 high and 70 degrees tall: the box's middle, up or down from the view's
                        pitch = player.getXRot() + (float) (((box.get(1).getAsDouble() + box.get(3).getAsDouble()) / 2.0 / 216.0 - 0.5) * 70.0);
                    }
                }
            }
            this.glanceYaw = dev.nookworks.dev.bot.BotRules.glance(this.anchorYaw, yaw);
            this.glancePitch = Clamp.clamp(pitch, -30.0F, 50.0F);
            this.glanceEnd = this.planTicks + 18 + this.glances.nextInt(14);
            this.nextGlance = this.glanceEnd + 50 + this.glances.nextInt(50);
        }
        if (this.planTicks < this.glanceEnd) {
            c.turnTo(this.glanceYaw, this.glancePitch);
        } else if (this.goalLook || this.glanceEnd > 0) {
            c.turnTo(this.anchorYaw, 10.0F); // back from a glance
        }
    }

    private float anchorYaw;

    /** Plan ticks before the view turns while it stands planning. */
    private static final int WAIT_LOOK_AFTER = 20;
    /** Whether the goal lay well off the view when the plan began: then the view turns to it while it plans. */
    private boolean goalLook;

    /**
     * How far the way runs on from the player straight, level and clear (blocks): plain walking steps on its level, every
     * cell within half a block of the line out to the last, none with a hole or a drop beside it or in a one-wide
     * passage.
     */
    private double clearRun(LocalPlayer player) {
        var level = player.level();
        int y0 = feetCell(player).getY();
        double px = player.getX();
        double pz = player.getZ();
        double best = 0.0;
        for (int i = this.index; i < this.path.size() && i < this.index + 24; i++) {
            Step s = this.path.get(i);
            BlockPos p = s.to();
            if (s.move() != Move.WALK || !s.breaks().isEmpty() || s.placesBlock() || p.getY() != y0 || nearHole(level, p)
                    || nearDrop(level, p) || narrow(level, p)) {
                break;
            }
            double ex = p.getX() + 0.5 - px;
            double ez = p.getZ() + 0.5 - pz;
            double len = Math.hypot(ex, ez);
            boolean straight = true;
            for (int k = this.index; k < i && straight && len > 0.01; k++) {
                BlockPos q = this.path.get(k).to();
                double qx = q.getX() + 0.5 - px;
                double qz = q.getZ() + 0.5 - pz;
                straight = Math.abs(qx * ez - qz * ex) / len < 0.55;
            }
            if (!straight) {
                break;
            }
            best = len;
        }
        return best;
    }

    /** Whether a cell is in a one-wide passage (walled on both sides, either way). */
    private static boolean narrow(net.minecraft.world.level.BlockGetter level, BlockPos p) {
        return solid(level, p.east()) && solid(level, p.west()) || solid(level, p.north()) && solid(level, p.south());
    }

    private static boolean solid(net.minecraft.world.level.BlockGetter level, BlockPos p) {
        return !level.getBlockState(p).getCollisionShape(level, p).isEmpty();
    }

    /**
     * The point of the way {@code dist} blocks on from the player (the steps' middles from step {@code from} on joined up,
     * on the level), at the height its step stands at.
     */
    Vec3 pointAhead(LocalPlayer player, int from, double dist) {
        double left = dist;
        double ax = player.getX();
        double az = player.getZ();
        for (int i = from; i < this.path.size(); i++) {
            Step s = this.path.get(i);
            double cx = s.to().getX() + 0.5;
            double cz = s.to().getZ() + 0.5;
            double seg = Math.hypot(cx - ax, cz - az);
            if (seg >= left) {
                double k = left / seg;
                return new Vec3(ax + (cx - ax) * k, s.standY(), az + (cz - az) * k);
            }
            left -= seg;
            ax = cx;
            az = cz;
        }
        return new Vec3(ax, from < this.path.size() ? this.path.get(this.path.size() - 1).standY() : player.getY(), az);
    }

    /** The length of the way left from the player (the steps' middles from step {@code from} on joined up, on the level). */
    double wayLeft(LocalPlayer player, int from) {
        double sum = 0.0;
        double ax = player.getX();
        double az = player.getZ();
        for (int i = from; i < this.path.size(); i++) {
            double cx = this.path.get(i).to().getX() + 0.5;
            double cz = this.path.get(i).to().getZ() + 0.5;
            sum += Math.hypot(cx - ax, cz - az);
            ax = cx;
            az = cz;
        }
        return sum;
    }

    /**
     * Whether the player is past step {@code i}'s middle toward the next step's (up to two cells beyond it: the human
     * hands overshoot), within a block of the line between them (they wander off it by most of a block, and a step
     * passed so was not taken: the view turned back to it). On the level; the height is the caller's to check.
     */
    private boolean passed(LocalPlayer player, int i) {
        if (i + 1 >= this.path.size()) {
            return false;
        }
        BlockPos a = this.path.get(i).to();
        BlockPos b = this.path.get(i + 1).to();
        double dx = b.getX() - a.getX();
        double dz = b.getZ() - a.getZ();
        double len2 = dx * dx + dz * dz;
        if (len2 < 0.01) {
            return false;
        }
        double px = player.getX() - (a.getX() + 0.5);
        double pz = player.getZ() - (a.getZ() + 0.5);
        double t = (px * dx + pz * dz) / len2;
        double lateral = Math.abs(px * dz - pz * dx) / Math.sqrt(len2);
        return t > 0.0 && t < 3.0 && lateral < 1.0;
    }

    /** How far on along the way the view looks while walking flat (blocks). */
    private static final double LOOK_AHEAD = 3.0;

    /**
     * Where the view heads: on flat walking steps, the point {@link #LOOK_AHEAD} blocks on along the way from here (the
     * cells' middles joined up), so a diagonal of cells or a bend is looked down as one line. Heading for each cell's
     * middle in turn swung the view left and right at every cell of a diagonal (round 3: 18 jerks a run in the hall;
     * round 3b, with the turn eased, 9). The body still walks to each cell's middle ({@link #walkToward}): only the view
     * looks on. Elsewhere (a step up or down, a block to break or place): this step's middle, as before (a look-ahead
     * there missed stairs).
     */
    private Vec3 aimFor(LocalPlayer player, Step step, Vec3 target) {
        if (step.move() != Move.WALK || !step.breaks().isEmpty() || step.placesBlock()) {
            return target;
        }
        int y = step.to().getY();
        double left = LOOK_AHEAD;
        double ax = player.getX();
        double az = player.getZ();
        for (int i = this.index; i < this.path.size(); i++) {
            Step s = this.path.get(i);
            if (i > this.index && (s.move() != Move.WALK || !s.breaks().isEmpty() || s.placesBlock() || s.to().getY() != y)) {
                break;
            }
            double cx = s.to().getX() + 0.5;
            double cz = s.to().getZ() + 0.5;
            double seg = Math.hypot(cx - ax, cz - az);
            if (seg >= left) {
                double k = left / seg;
                return new Vec3(ax + (cx - ax) * k, target.y, az + (cz - az) * k);
            }
            left -= seg;
            ax = cx;
            az = cz;
        }
        return new Vec3(ax, target.y, az);
    }

    private void walk(Minecraft mc, LocalPlayer player, Controls c, Step step, Vec3 target, double horizontal) {
        if (this.door(mc, player, c, step.to())) {
            return;
        }
        // (a cell it walks on through is taken at 0.62 from its middle, before this: in the band to 0.7 it crouched for a
        // moment every cell, a flicker from a third person, 2026-11-22)
        boolean through = this.index + 1 < this.path.size() && this.flowsOn(step);
        // sneaking only by an edge with a drop of more than three beside it (a dug-out section's shaft), and held there
        // the whole way, not a crouch a cell: a crouch every cell in the hall was a flicker to the user (「なんか歩くとき小刻み
        // にスニークするのは何なの？」, 2026-11-22), and without any it slipped off those edges
        boolean edge = HallTasks.nearHall(mc) && (nearDrop(player.level(), feetCell(player)) || nearDrop(player.level(), step.to()));
        // the edge crouch held a second after the last edge cell: along a dug edge it went down and up at every other
        // cell (18-30 flips a run of eight routes, round 3b)
        // (with the human hands three seconds: a crouch let go for a tick between edge cells let a hop through with the
        // sneak key up, and the crouch came back - the tunnel's crouch flickers, stage C2)
        // (not over a step down: it stands to go down, and the hold crouched it again at the foot - a flicker, stage C2)
        if (step.move() == Move.DESCEND) {
            this.edgeHold = 0;
        } else if (edge) {
            this.edgeHold = this.human() ? 60 : 20;
        } else if (this.edgeHold > 0) {
            this.edgeHold--;
            edge = true;
        }
        // not for the last cell before a step down of its own way: it crouched there for half a second and stood up
        // to go down - six short crouches in eight hall routes, a flicker (round 3b)
        if (edge && step.move() == Move.WALK && this.index + 1 < this.path.size()
                && this.path.get(this.index + 1).move() == Move.DESCEND) {
            edge = false;
            this.edgeHold = 0;
        }
        if (horizontal < 0.7 && step.move() == Move.WALK && !through && !player.isInWater()) {
            // the last of the way into a cell it stops at: the keys move the body there and the view is held - turned
            // toward a point a hand's width off, it swung round and round as the body overshot (the user, watching
            // NookAI's view, 2026-11-21: 「無駄にぐるぐる回るの」). Sneaking only in the hall, where it stops by edges (it
            // slid off one and fell 17)
            shuffleToward(player, c, target.x, target.z, edge);
            return;
        }
        // hands off (bot policywalk): the policy's keys for the walking between; the walker still parks at the last
        // cell (above), crouches only by its own edge rule (round 2's policy crouched 150-500 times a run) and, unless
        // the policy is to steer too, turns the view itself (round 3)
        Vec3 aim = this.aimFor(player, step, target);
        // human hands (bot set hands human): on a plain step the human motion model moves the keys and the view, the
        // walker's rules on top; with no fresh answer from it, the walker's own hands this tick (HumanHands). It is told
        // the way from the first step it has not passed: to look three blocks on along it, to head for the point two on,
        // at walking pace until the way's end is near. The last block and a half to the way's end is the walker's: the
        // model does not stop on a cell (it walked round a last step down for a minute, stage C)
        boolean last = this.index + 1 >= this.path.size();
        if (this.human() && !this.ledge && step.breaks().isEmpty() && !step.placesBlock() && !player.isInWater()
                && (step.move() == Move.WALK || step.move() == Move.ASCEND || step.move() == Move.DESCEND) && !(last && horizontal < 1.5)) {
            int from = this.passed(player, this.index) ? this.index + 1 : this.index;
            Step next = last ? null : this.path.get(this.index + 1);
            boolean stair = step.move() != Move.WALK || next != null && next.move() != Move.WALK
                    || nearHole(player.level(), feetCell(player)) || nearHole(player.level(), step.to());
            BlockPos down = step.move() == Move.DESCEND ? step.to() : next != null && next.move() == Move.DESCEND ? next.to() : null;
            // a sprint on a straight clear for eight blocks on, kept while four are left
            double run = this.clearRun(player);
            this.sprinting = !edge && (run >= 8.0 || this.sprinting && run >= 4.0);
            // on or by a step up or down, or by a hole, the body heads for the step's own cell, as the walker's does: cutting
            // the corner toward the point two blocks on, it slid into a water hole beside a tunnel's way (stage C2)
            Step at = this.path.get(Math.min(from, this.path.size() - 1));
            Vec3 toward = stair ? new Vec3(at.to().getX() + 0.5, at.standY(), at.to().getZ() + 0.5) : this.pointAhead(player, from, 2.0);
            // a block to break on the next step, half a second off: the model is told a dig is due and which slot it takes,
            // so it can change to the tool as it comes up to it (people change by the wheel on the way)
            boolean dueAttack = false;
            int dueSlot = -1;
            Step after = this.index + 1 < this.path.size() ? this.path.get(this.index + 1) : null;
            if (after != null && !after.breaks().isEmpty() && horizontal < 2.2) {
                int tool = Inv.bestTool(player, player.level().getBlockState(after.breaks().get(0)));
                dueAttack = true;
                dueSlot = tool >= 0 ? Inv.toHotbar(mc, tool) : Inv.emptyHandSlot(player);
            }
            if (HumanHands.drive(mc, player, c, step, this.pointAhead(player, from, HumanHands.LOOK_ON), toward,
                    this.wayLeft(player, from), edge, horizontal, stair, down, this.plannedDown(player),
                    this.stepLook(player, step, from), this.sprinting, dueAttack, dueSlot)) {
                this.handsTick = player.tickCount;
                return;
            }
        }
        if (handsOff) {
            var act = dev.nookworks.client.dev.vision.VisionSignal.act(300L);
            if (act != null) {
                boolean held = PolicyTask.apply(act, player, c);
                if (!handsOffSteer) {
                    c.headFor(player, aim.x, aim.z);
                }
                c.sneak = edge || held;
                return;
            }
        }
        // with human hands, a tick the model did not answer in time: up or down a step the walker's hands keep the view
        // where the model left it (or on a step far round, stepLook) and press the step's keys (turned to its own aim and
        // strafing, it jerked the view and went up sideways)
        if (this.human() && !this.ledge && stepFace && (step.move() == Move.ASCEND || step.move() == Move.DESCEND) && step.breaks().isEmpty()
                && !step.placesBlock() && !player.isInWater()) {
            Vec3 stepAt = this.stepLook(player, step, this.passed(player, this.index) ? this.index + 1 : this.index);
            if (stepAt != null) {
                c.headFor(player, stepAt.x, stepAt.z);
            }
            stepKeys(player, c, step, horizontal);
            c.jump = step.move() == Move.ASCEND && c.forward && stepInLine(player, step)
                    && (player.onGround() || player.onClimbable()) && horizontal < 1.35 && player.getY() < step.standY() - 0.4;
            return;
        }
        c.headFor(player, aim.x, aim.z);
        walkToward(player, c, target.x, target.z, horizontal > 0.12);
        // sprint along a straight run
        // never in the hall: run at a cell by a dug-out section's edge, it overshot and fell 33 blocks (2026-11-22)
        c.sprint = c.forward && Bot.settings.sprint && player.getFoodData().getFoodLevel() > 6 && this.straightRun() >= 3 && !player.isInWater()
                && !HallTasks.nearHall(Minecraft.getInstance());
        if (step.move() == Move.ASCEND) {
            // only while still below the step and walking at it: jumping on at its height, or in place while turning
            // round to it, it hopped off the step's far side (a fall of 2 in the tunnel, round 3b)
            c.jump = (player.onGround() || player.isInWater() || player.onClimbable()) && horizontal < 1.35
                    && player.getY() < step.standY() - 0.4 && (c.forward || c.left || c.right);
        }
        if (step.move() == Move.DESCEND) {
            walkToward(player, c, target.x, target.z, horizontal > 0.22);
            c.sprint = false;
        }
        // out of the water onto the bank: swimming, or the bank above the feet - not on the level with a foot in a
        // puddle (at a tunnel's end it touched a water block for a tick, jumped, and the edge crouch went off and on
        // again, the tunnel's crouch flickers, stage C2)
        boolean swimming = player.isInWater() && !player.onGround();
        if (player.isInWater() && step.standY() > player.getY() - 0.2 && (swimming || step.standY() > player.getY() + 0.4)) {
            c.jump = true;
        }
        if (edge && step.move() != Move.DESCEND && !swimming) {
            c.sneak = true; // (not stepping down: sneaking, it would not go off the step's edge)
            c.sprint = false;
        }
        if (this.ledge && !player.isInWater()) {
            this.ontoLedge(player, c, step, target);
        }
    }

    /** Which step's ledge was judged, and whether it is onto one (BotRules.ledgeLanding). */
    private @Nullable Step ledgeFor;
    private boolean ledge;

    /**
     * A step up or down onto a landing with a drop past it (BotRules.ledgeLanding): faced along the step's way, up to the
     * edge, off it slowly and held back over the landing (BotRules.ledgeKeys) - not pressed on past it, as the human hands
     * and the walker's own keys had, landing 4-16 below (trial 4). A side key keeps it in line with the landing.
     */
    private void ontoLedge(LocalPlayer player, Controls c, Step step, Vec3 target) {
        double ux = Integer.signum(step.to().getX() - this.from.getX());
        double uz = Integer.signum(step.to().getZ() - this.from.getZ());
        double n = Math.hypot(ux, uz);
        if (n < 1e-6) {
            return;
        }
        ux /= n;
        uz /= n;
        double along = (player.getX() - target.x) * ux + (player.getZ() - target.z) * uz;
        double across = (player.getX() - target.x) * -uz + (player.getZ() - target.z) * ux;
        Vec3 v = player.getDeltaMovement();
        float way = (float) Math.toDegrees(Math.atan2(-ux, uz));
        int keys = dev.nookworks.dev.bot.BotRules.ledgeKeys(along, across, player.onGround(), Math.hypot(v.x, v.z),
                Mth.wrapDegrees(way - player.getYRot()));
        int side = dev.nookworks.dev.bot.BotRules.ledgeSide(across, v.x * -uz + v.z * ux, player.onGround());
        // turned to the step's way at once (a glance down at the ledge), then held to it: at a walk's pace the turn before
        // each careful step was most of its time, and a creeper following caught up (round K)
        if (Math.abs(Mth.wrapDegrees(way - player.getYRot())) > dev.nookworks.dev.bot.BotRules.LEDGE_FACING) {
            c.face(way, c.walkPitch);
        } else {
            c.headFor(player, target.x + ux * 3.0, target.z + uz * 3.0);
        }
        c.forward = keys > 0;
        c.back = keys < 0;
        c.left = side > 0;
        c.right = side < 0;
        c.sprint = false;
        c.sneak = false;
    }

    /** Whether the floor of feet in this cell has no whole top for the eyes to read: a stair block or a slab under it, or
     *  one in the cell itself. */
    static boolean partialFloor(net.minecraft.world.level.BlockGetter level, BlockPos cell) {
        return !dev.nookworks.dev.bot.VisionRules.wholeTop(level, cell.below()) || !level.getBlockState(cell).getCollisionShape(level, cell).isEmpty();
    }

    /**
     * The point the view holds on a step up or down (A6, the user, 2026-12-09: 「階段や普通の道は、まっすぐ登ってほしい。1段段差
     * があるだけでも、前向いたまま一回ジャンプすれば済むはず…」). As a rule none of its own: the view stays the way's - the
     * model's look ahead along it, on a stair the way three blocks on - and the keys go toward the step's middle within
     * the forward key's reach (stepKeys), never a side key alone or the back key. Only a step further round from the view
     * than BotRules.STEP_TURN_IN is faced, for the rest of that step: its middle, from where the body is, and on two blocks
     * past it (BotRules.stepLook), held once over the riser. (Facing every step, tried first, swung the view at each step
     * of a hillside's zigzag: 21-50 deg/m on steps up against 17 with the way's view, and more turning round each rise.)
     */
    private @Nullable Vec3 stepLook(LocalPlayer player, Step step, int from) {
        // up a stair the way's line; down one the way three blocks on, as in A6 (the line, seeing round a bend at a hill's
        // foot early, turned the view on the steps down: 16 deg/m on them against A6's 9)
        Vec3 way = this.stairRun(this.index) ? stepFace && stepLine && step.move() == Move.ASCEND ? this.lineAhead(player, from)
                : this.pointAhead(player, from, 3.0) : null;
        if (!stepFace || step.move() != Move.ASCEND && step.move() != Move.DESCEND) {
            stepFaced = false;
            return way;
        }
        double mx = step.to().getX() + 0.5;
        double mz = step.to().getZ() + 0.5;
        double d = Math.hypot(mx - player.getX(), mz - player.getZ());
        if (!step.to().equals(this.stepAimFor)) {
            // decided as the step begins, against the way's view; once begun, only a step the keys no longer reach
            // (BotRules.stepTurnIn: judged at every tick, a jog's step came round past 60 as the body went at it)
            boolean begins = !stepLine || !step.to().equals(this.stepSeenFor);
            this.stepSeenFor = step.to();
            float base = begins && way != null ? (float) Math.toDegrees(Math.atan2(-(way.x - player.getX()), way.z - player.getZ())) : player.getYRot();
            float toStep = (float) Math.toDegrees(Math.atan2(-(mx - player.getX()), mz - player.getZ()));
            float off = Mth.wrapDegrees(toStep - base);
            boolean turnIn = d >= 0.6 && (stepLine ? dev.nookworks.dev.bot.BotRules.stepTurnIn(off, begins) : dev.nookworks.dev.bot.BotRules.stepTurnIn(off));
            // a step up whose keys go off it toward a block beside it: the view turned so far as brings them straight at it
            // (A6c: the forward and side keys 18 degrees off a hillside's first step took the shoulder onto the next
            // step's block in the jump, and it fell back)
            // (measured from the step's own way across the grid and the view as it is: from the body's bearing to the
            // middle, 5 degrees off, it was let be, went 10 off and slid along the face, A6c run 5)
            float gridYaw = this.gridYaw(player, step);
            boolean square = false;
            float squareYaw = Float.NaN;
            if (!turnIn && stepLine && begins && step.move() == Move.ASCEND && d >= 0.6 && !Float.isNaN(gridYaw)) {
                float offGrid = Mth.wrapDegrees(gridYaw - player.getYRot());
                float keysOff = offGrid - dev.nookworks.dev.bot.BotRules.keyAngle(offGrid);
                square = Math.abs(keysOff) > dev.nookworks.dev.bot.BotRules.STEP_KEYS_OFF && this.shoulderBlocked(player, step, gridYaw - keysOff);
                squareYaw = gridYaw - dev.nookworks.dev.bot.BotRules.keyAngle(offGrid);
            }
            if (!turnIn && !square) {
                stepFaced = false;
                return way;
            }
            this.stepAimFor = step.to();
            this.stepAim = null;
            float aim = !stepLine ? Float.NaN : square ? squareYaw : dev.nookworks.dev.bot.BotRules.stepTurnTo(toStep, off);
            this.stepAimHold = false;
            int blocked = stepLine && step.move() == Move.ASCEND && !Float.isNaN(gridYaw) ? this.blockedSides(step, player) : 0;
            if (blocked != 0) {
                // a block beside the step up: the keys' way along the step's own, leaning a little to an open side (none in
                // a notch), and they wait for the turn there. (A6c: the view coming round over 0.4 s while forward and a
                // side key took the body 20 degrees off, run 6, or 8 off at the turn's end, run 8, the shoulder came
                // onto the next step's block in the jump and it fell back.)
                float ka = dev.nookworks.dev.bot.BotRules.keyAngle(Mth.wrapDegrees(gridYaw - aim));
                aim = gridYaw + this.leanAway(step, player, gridYaw, blocked) - ka;
                this.stepAimHold = true;
            }
            this.stepAimYaw = aim;
        }
        if (stepLine && !Float.isNaN(this.stepAimYaw)) {
            // turned only so far as the keys reach the step, held there; again if it goes out of their reach
            stepFaced = false;
            float toStep = (float) Math.toDegrees(Math.atan2(-(mx - player.getX()), mz - player.getZ()));
            float offView = Mth.wrapDegrees(toStep - player.getYRot());
            if (d >= 0.6 && dev.nookworks.dev.bot.BotRules.stepTurnIn(offView, false)) {
                this.stepAimYaw = dev.nookworks.dev.bot.BotRules.stepTurnTo(toStep, Mth.wrapDegrees(toStep - this.stepAimYaw));
            }
            double rad = Math.toRadians(this.stepAimYaw);
            return new Vec3(player.getX() - Math.sin(rad) * 3.0, step.standY(), player.getZ() + Math.cos(rad) * 3.0);
        }
        stepFaced = true;
        if (this.stepAim == null || d > 0.6) {
            // (with a hand's width or a block aside, the line through the middle brings the body back onto it: along the
            // step's own way, it pressed on the wall beside a step in a one-wide gap and jumped there again and again)
            double[] xz = dev.nookworks.dev.bot.BotRules.stepLook(player.getX(), player.getZ(), step.to().getX(), step.to().getZ(), 2.0);
            if (xz != null) {
                this.stepAim = new Vec3(xz[0], step.standY(), xz[1]);
            }
        }
        return this.stepAim;
    }

    /** Whether steps up and down go by A6's rules (stepLook, stepKeys, stepInLine; bot set stepface on|off): off, the
     *  keys go at the step's middle from whatever way the view faces, as before - kept to measure the two on one walk. */
    static boolean stepFace = true;

    /** The step whose middle the view holds, and the point it holds (stepLook). */
    private @Nullable BlockPos stepAimFor;
    private @Nullable Vec3 stepAim;
    /** The step whose turn was last judged (as it began), and whether the view faces the step it is on (the keys' reach). */
    private @Nullable BlockPos stepSeenFor;
    /** With stepline: the bearing the view was turned to for the step it is on (BotRules.stepTurnTo), NaN none. */
    private float stepAimYaw = Float.NaN;
    /** Whether the keys wait for that turn (a block beside the step on the side they would go). */
    private boolean stepAimHold;

    /** Whether the keys at {@code step} wait for the view's turn to it: within STEP_TURN_WAIT of it, they go. */
    boolean holdForTurn(LocalPlayer player, Step step) {
        return stepLine && this.stepAimHold && step.to().equals(this.stepAimFor) && !Float.isNaN(this.stepAimYaw) && player.onGround()
                && Math.abs(Mth.wrapDegrees(this.stepAimYaw - player.getYRot())) > dev.nookworks.dev.bot.BotRules.STEP_TURN_WAIT;
    }
    static boolean stepFaced;
    /** On steps: the view on the way's line (lineAhead), the turn to a step judged as it begins, and the keys' wider reach
     *  at a step not turned to (bot set stepline on|off; off, A6's first rules, to measure the two on one walk). */
    static boolean stepLine = true;
    /** Steps up planned diagonally across a hillside's corner (Abilities.diagonalUp; bot set diagup on|off). */
    static boolean diagUp = true;

    /**
     * On a stair: a point three blocks on along the way's general line (BotRules.wayLine), at the height of the way
     * three blocks on. The way three blocks on itself swung with every zig of a hillside's zigzag and every one-block jog,
     * and the view with it: up steps turned 26-32 degrees each in A6's walks.
     */
    private Vec3 lineAhead(LocalPlayer player, int from) {
        Vec3 near = this.pointAhead(player, from, 3.0);
        if (this.linePath != this.path) {
            this.linePath = this.path;
            this.lineYaw = Float.NaN;
            this.lineRunStart = -1;
        }
        int runStart = this.index;
        while (runStart > 0 && this.path.get(runStart - 1).move() == this.path.get(this.index).move()) {
            runStart--;
        }
        if (runStart != this.lineRunStart) {
            // a stair begins: the view as it is if near the line (BotRules.startLine), then held (holdLine) - turned from
            // the walk's look onto the line's each time, it turned at the foot of each stair (and a point held still in
            // the world, seven on, turned it all the way up: 20 deg/m on steps up)
            this.lineRunStart = runStart;
            this.lineYaw = Float.NaN;
        }
        float now = Float.NaN;
        int n = Math.min(this.path.size() - from, 12);
        if (n > 0) {
            double[] xs = new double[n];
            double[] zs = new double[n];
            for (int i = 0; i < n; i++) {
                BlockPos p = this.path.get(from + i).to();
                xs[i] = p.getX() + 0.5;
                zs[i] = p.getZ() + 0.5;
            }
            int k = dev.nookworks.dev.bot.BotRules.wayLine(player.getX(), player.getZ(), xs, zs, dev.nookworks.dev.bot.BotRules.WAY_LINE_REACH,
                    dev.nookworks.dev.bot.BotRules.WAY_LINE_WIDTH);
            if (k >= 0 && Math.hypot(xs[k] - player.getX(), zs[k] - player.getZ()) >= 1.0) {
                now = (float) Math.toDegrees(Math.atan2(-(xs[k] - player.getX()), zs[k] - player.getZ()));
            }
        }
        this.lineYaw = Float.isNaN(this.lineYaw) ? dev.nookworks.dev.bot.BotRules.startLine(Mth.wrapDegrees(player.getYRot()), now)
                : dev.nookworks.dev.bot.BotRules.holdLine(this.lineYaw, now);
        if (Float.isNaN(this.lineYaw)) {
            return near;
        }
        double rad = Math.toRadians(this.lineYaw);
        return new Vec3(player.getX() - Math.sin(rad) * 3.0, near.y, player.getZ() + Math.cos(rad) * 3.0);
    }

    /** The bearing the view keeps on steps (BotRules.holdLine), and the way it was drawn on. */
    private float lineYaw = Float.NaN;
    private @Nullable List<Step> linePath;
    private int lineRunStart = -1;

    /** Whether step {@code i} is on a stair: a step up or down with another of the same before or after it (not a lone step
     *  up a hill's block: holding the view there swung it between the stair's look and the walk's, round F's forest walk). */
    private boolean stairRun(int i) {
        if (i < 0 || i >= this.path.size()) {
            return false;
        }
        Move m = this.path.get(i).move();
        if (m != Move.ASCEND && m != Move.DESCEND) {
            return false;
        }
        return i > 0 && this.path.get(i - 1).move() == m || i + 1 < this.path.size() && this.path.get(i + 1).move() == m;
    }

    /** Whether step {@code i} is a step of a stair being followed down: a step down with another step down before or after it. */
    private boolean stairDown(int i) {
        if (i < 0 || i >= this.path.size() || this.path.get(i).move() != Move.DESCEND) {
            return false;
        }
        return i > 0 && this.path.get(i - 1).move() == Move.DESCEND || i + 1 < this.path.size() && this.path.get(i + 1).move() == Move.DESCEND;
    }

    /** The cells of the way below the feet in the next few steps: where a floor seen missing ahead is the way down itself. */
    private List<BlockPos> plannedDown(LocalPlayer player) {
        List<BlockPos> out = new ArrayList<>();
        int feet = feetCell(player).getY();
        for (int i = this.index; i < Math.min(this.path.size(), this.index + 4); i++) {
            Step s = this.path.get(i);
            if (s.move() == Move.DESCEND || s.to().getY() < feet) {
                out.add(s.to());
            }
        }
        return out;
    }

    /** Whether a cell beside this one is open with no floor under it (a hole of a block or more). */
    static boolean nearHole(net.minecraft.world.level.BlockGetter level, BlockPos p) {
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos n = p.relative(d);
            if (level.getBlockState(n).getCollisionShape(level, n).isEmpty()
                    && level.getBlockState(n.below()).getCollisionShape(level, n.below()).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** Whether a cell beside this one is open with a drop of more than three under it. */
    static boolean nearDrop(net.minecraft.world.level.BlockGetter level, BlockPos p) {
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos n = p.relative(d);
            boolean deep = true;
            for (int k = 0; k <= 3 && deep; k++) {
                BlockPos q = n.below(k);
                deep = level.getBlockState(q).getCollisionShape(level, q).isEmpty();
            }
            if (deep) {
                return true;
            }
        }
        return false;
    }

    /** How many steps on from here the way runs straight and level enough to sprint. */
    private int straightRun() {
        if (this.index + 1 >= this.path.size()) {
            return 0;
        }
        BlockPos a = this.from;
        Step first = this.path.get(this.index);
        int dx = Integer.signum(first.to().getX() - a.getX());
        int dz = Integer.signum(first.to().getZ() - a.getZ());
        int run = 0;
        BlockPos prev = a;
        for (int i = this.index; i < this.path.size() && run < 6; i++) {
            Step s = this.path.get(i);
            if (s.move() != Move.WALK || !s.breaks().isEmpty() || s.placesBlock()
                    || Integer.signum(s.to().getX() - prev.getX()) != dx || Integer.signum(s.to().getZ() - prev.getZ()) != dz) {
                break;
            }
            prev = s.to();
            run++;
        }
        return run;
    }

    /** A closed door or gate in the cell ahead: turned to and opened (an empty hand, no sneak). True while busy with it. */
    private boolean door(Minecraft mc, LocalPlayer player, Controls c, BlockPos cell) {
        for (BlockPos p : new BlockPos[] {cell, cell.above()}) {
            BlockState state = player.level().getBlockState(p);
            boolean gate = state.getBlock() instanceof FenceGateBlock;
            if ((DoorBlock.isWoodenDoor(state) || gate) && !state.getValue(BlockStateProperties.OPEN)) {
                Vec3 middle = Vec3.atCenterOf(p);
                if (player.getEyePosition().distanceTo(middle) > 3.2) {
                    return false; // walk up to it first
                }
                c.lookAt(player, middle);
                if (Controls.looking(player, middle, 12.0F) && this.phaseTicks % 6 == 0) {
                    Inv.select(mc, Inv.emptyHandSlot(player));
                    Acts.Aim aim = Acts.aimAt(player, p);
                    Acts.useOn(mc, p, aim.face(), aim.point());
                    this.openedDoor = p;
                }
                return true;
            }
        }
        return false;
    }

    /**
     * Shuts the door it came through, once it is a step past it: a turn back, a click, and on. True while doing so.
     * Not if the next steps go back through it, nor if it has walked on out of reach.
     */
    private boolean closeDoor(Minecraft mc, LocalPlayer player, Controls c) {
        BlockPos door = this.openedDoor;
        if (door == null) {
            return false;
        }
        BlockState state = player.level().getBlockState(door);
        boolean openable = DoorBlock.isWoodenDoor(state) || state.getBlock() instanceof FenceGateBlock;
        Vec3 middle = Vec3.atCenterOf(door);
        double d = player.getEyePosition().distanceTo(middle);
        BlockPos feet = feetCell(player);
        boolean inIt = feet.equals(door) || feet.equals(door.below()) || feet.above().equals(door);
        if (!openable || !state.getValue(BlockStateProperties.OPEN) || d > 4.0 || ++this.closeTicks > 40) {
            this.openedDoor = null;
            this.closeTicks = 0;
            return false;
        }
        for (int i = this.index; i < Math.min(this.path.size(), this.index + 3); i++) {
            BlockPos s = this.path.get(i).to();
            if (s.equals(door) || s.equals(door.below())) {
                return false; // through it again shortly
            }
        }
        if (inIt || horizontalTo(player, door) < 1.3) {
            this.closeTicks = 0;
            return false; // not past it yet
        }
        c.lookAt(player, middle);
        if (Controls.looking(player, middle, 12.0F)) {
            Inv.select(mc, Inv.emptyHandSlot(player));
            Acts.Aim aim = Acts.aimAt(player, door);
            Acts.useOn(mc, door, aim.face(), aim.point());
            this.openedDoor = null;
            this.closeTicks = 0;
        }
        return true;
    }

    private static double horizontalTo(LocalPlayer player, BlockPos p) {
        return Math.hypot(p.getX() + 0.5 - player.getX(), p.getZ() + 0.5 - player.getZ());
    }

    /** A swim step: headed for a point two and a half blocks on along the way, not the step's own cell - a body in water
     *  drifts past each cell's middle, and turned after every one it swung round 2107 degrees over 51 m of sea in solo
     *  trial 1 (2026-12-09). */
    private void swim(LocalPlayer player, Controls c, Vec3 target, double horizontal, Vec3 ahead) {
        c.headFor(player, ahead.x, ahead.z);
        c.forward = horizontal > 0.25;
        double feet = player.getY();
        double want = target.y; // the cell's floor; a swimmer floats a little above
        if (want > feet - 0.15 || player.getAirSupply() < 60) {
            c.jump = true;
        } else if (want < feet - 0.6) {
            c.sneak = true;
        }
    }

    /**
     * Up or down a ladder, vines or a rope, in the middle of its column: the keys go by where the body's speed is taking it, for
     * in the air they hardly brake it. A ladder's wall stops a body that comes at it on the run; a rope hangs free, and it went
     * through and out on the other side, turned round and went through again (2026-12-25). Off the floor, up, from the middle
     * and at a stand (or, where it cannot get there, all the same after a second).
     */
    private void climb(LocalPlayer player, Controls c, Step step, Vec3 target, double horizontal) {
        c.headFor(player, target.x, target.z);
        Vec3 v = player.getDeltaMovement();
        double ahead = player.onGround() ? 2.0 : 6.0;
        shuffleToward(player, c, target.x - v.x * ahead, target.z - v.z * ahead, false);
        if (step.to().getY() > this.from.getY()) {
            c.jump = !player.onGround() || horizontal < 0.25 && v.horizontalDistance() < 0.08 || this.stuck > 20;
        }
    }

    /** How long it waits on an elevator for someone stood where it would come up (ticks). */
    private static final int RIDE_WAIT = 80;

    /**
     * On one of Nookworks' elevators: from the middle of its block a jump goes up to the next one, a crouch begun there down
     * (the elevator does the rest on the server, within the tick). The key is held a moment and let go, and pressed again when
     * nothing has come of it for a second; a ride that never comes ends as any step it sticks on. Whoever rode first is let
     * step off before it comes up in the same place.
     */
    private void ride(LocalPlayer player, Controls c, Step step) {
        c.riding = true;
        if (Math.abs(player.getY() - step.standY()) < 1.0) {
            return; // there: the arrival test takes over
        }
        double x = this.from.getX() + 0.5;
        double z = this.from.getZ() + 0.5;
        if (Math.hypot(x - player.getX(), z - player.getZ()) > 0.3) {
            shuffleToward(player, c, x, z, false);
            return;
        }
        if (this.rideWait < RIDE_WAIT && player.level().players().stream().anyMatch(p -> p != player && !p.isSpectator()
                && Math.abs(p.getY() - step.standY()) < 1.8 && Math.hypot(p.getX() - x, p.getZ() - z) < 0.8)) {
            this.rideWait++;
            this.rideTicks = 0;
            this.stuck = 0;
            return;
        }
        int beat = this.rideTicks++ % 25;
        boolean press = beat >= 5 && beat < 10;
        if (step.to().getY() > this.from.getY()) {
            c.jump = press && player.onGround();
        } else {
            c.sneak = press;
        }
    }

    private void parkour(LocalPlayer player, Controls c, Step step, Vec3 target) {
        double fx = this.from.getX() + 0.5;
        double fz = this.from.getZ() + 0.5;
        double dx = Integer.signum(step.to().getX() - this.from.getX());
        double dz = Integer.signum(step.to().getZ() - this.from.getZ());
        double along = (player.getX() - fx) * dx + (player.getZ() - fz) * dz;
        c.headFor(player, target.x, target.z);
        c.forward = true;
        c.sprint = true;
        if (player.onGround() && along > 0.32 && along < 1.0) {
            c.jump = true;
        }
        // in the air: keep on; landing: the arrival test takes over
        double horizontal = Math.hypot(target.x - player.getX(), target.z - player.getZ());
        if (horizontal < 0.3 && player.onGround()) {
            c.forward = false;
            c.sprint = false;
        }
    }

    /** A bridge's block: sneak to the edge, turn to the side of the floor, set it down. True once it is there. */
    private boolean bridge(Minecraft mc, Controls c, Step step) {
        LocalPlayer player = mc.player;
        BlockPos place = step.place();
        if (!player.level().getBlockState(place).canBeReplaced()) {
            if (!this.placed) {
                this.placed = true;
            }
            return true;
        }
        if (!Inv.holdItem(mc, Inv::throwaway, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE))) {
            this.replan("nothing left to bridge with");
            return false;
        }
        Direction dir = step.face();
        double fx = this.from.getX() + 0.5;
        double fz = this.from.getZ() + 0.5;
        double along = (player.getX() - fx) * dir.getStepX() + (player.getZ() - fz) * dir.getStepZ();
        c.sneak = true;
        Vec3 hit = Vec3.atCenterOf(step.against()).add(dir.getStepX() * 0.5, 0.0, dir.getStepZ() * 0.5);
        if (along < 0.72 && this.phaseTicks < 60) {
            // edge forward, sneaking (sneak keeps it on the block), looking down at the edge
            c.headFor(player, fx + dir.getStepX() * 2.0, fz + dir.getStepZ() * 2.0);
            c.forward = true;
            if (along > 0.4) {
                lookDownAt(player, c, dir, hit);
            }
            return false;
        }
        lookDownAt(player, c, dir, hit);
        if (Controls.looking(player, hit, 25.0F) && this.phaseTicks % 3 == 0 && holdsThrowaway(player)) {
            Acts.useOn(mc, step.against(), dir, hit);
        }
        if (this.phaseTicks > 140) {
            this.replan("could not set the bridge's block down");
        }
        return false;
    }

    /**
     * Looks down at the edge's face it sets the bridge's block against, still facing the way it goes. The face is a
     * hand's breadth behind the feet and two blocks down: looked at straight, the bearing to it is backward, and the view
     * swung round half a turn and back at every block - edging forward faced ahead, the look faced back (solo trial 2,
     * 2026-12-10: "the view whirls" five and six times a minute, by its stair's loop and by its walk among the trees after).
     * Looking that steeply down, ahead or back is a few degrees apart: the pitch alone is turned (BotRules.keepHeading).
     */
    static void lookDownAt(LocalPlayer player, Controls c, Direction dir, Vec3 hit) {
        Vec3 eye = player.getEyePosition();
        double dx = hit.x - eye.x;
        double dz = hit.z - eye.z;
        float pitch = (float) -Math.toDegrees(Math.atan2(hit.y - eye.y, Math.sqrt(dx * dx + dz * dz)));
        if (dev.nookworks.dev.bot.BotRules.keepHeading(pitch, dx * dir.getStepX() + dz * dir.getStepZ())) {
            c.face(dir.toYRot(), pitch);
        } else {
            c.lookAt(player, hit);
        }
    }

    /** A pillar's block: look down, jump, set it down under the feet at the top of the jump. True once stood on it. */
    private boolean pillar(Minecraft mc, Controls c, Step step) {
        LocalPlayer player = mc.player;
        BlockPos place = step.place();
        BlockState placeState = player.level().getBlockState(place);
        boolean there = !placeState.canBeReplaced();
        if (there && placeState.getCollisionShape(player.level(), place).isEmpty()) {
            // something set down there that cannot be stood on (a torch): waiting to stand on it would never end
            this.replan("cannot stand on the " + Bot.id(placeState.getBlock()) + " at " + place.toShortString());
            return false;
        }
        if (there) {
            this.placed = true;
            if (player.onGround() && player.getY() >= place.getY() + 0.95) {
                return true;
            }
            c.face(player.getYRot(), 90.0F);
            return false;
        }
        if (!Inv.holdItem(mc, Inv::throwaway, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE))) {
            this.replan("nothing left to pillar with");
            return false;
        }
        // stand in the middle of the cell first
        double horizontal = Math.hypot(place.getX() + 0.5 - player.getX(), place.getZ() + 0.5 - player.getZ());
        c.face(player.getYRot(), 90.0F);
        if (horizontal > 0.25 && player.onGround()) {
            // shuffle in without turning: pick the key that moves toward the middle
            this.shuffleToward(player, c, place.getX() + 0.5, place.getZ() + 0.5);
            return false;
        }
        c.sneak = true; // the click sets a block down, never opens the one under the feet (a furnace, a chest)
        if (player.getXRot() < 80.0F) {
            return false; // still looking down
        }
        if (player.onGround()) {
            c.jump = true;
        } else if (player.getY() > place.getY() + 1.02 && holdsThrowaway(player)) {
            Acts.useOn(mc, step.against(), Direction.UP, new Vec3(place.getX() + 0.5, place.getY(), place.getZ() + 0.5));
        }
        if (this.phaseTicks > 120) {
            this.replan("could not pillar up");
        }
        return false;
    }

    /**
     * Whether the hand holds what bridges and pillars are made of yet. Taking it from the bag into the hand may take a
     * tick, and a click before then set down what was held: a torch under its own feet, in the hut beside the user
     * (2026-10-21), and the pillar waited on it for good.
     */
    private static boolean holdsThrowaway(LocalPlayer player) {
        return player.getAbilities().instabuild || Inv.throwaway(player.getMainHandItem());
    }

    /**
     * The keys that walk the body toward a point from the way it faces now, not the way it is turning to: forward while
     * the point is within about 67 degrees ahead, with the side key as well past about 22 (W and A together, as a
     * person walks on while turning), the side key alone off to a side, and standing to turn when it is behind. With
     * the view's turn eased (round 3b, at most 12 degrees a tick) forward alone carried the body on past a cell a
     * block off while the view came round, and it circled the cell - a whirl in the tunnel, the view round 380 degrees.
     */
    static void walkToward(LocalPlayer player, Controls c, double x, double z, boolean go) {
        c.forward = false;
        c.back = false;
        c.left = false;
        c.right = false;
        double dx = x - player.getX();
        double dz = z - player.getZ();
        double d = Math.sqrt(dx * dx + dz * dz);
        if (!go || d < 1e-3) {
            return;
        }
        double yaw = Math.toRadians(player.getYRot());
        double fx = -Math.sin(yaw);
        double fz = Math.cos(yaw);
        double f = (dx * fx + dz * fz) / d;
        double r = (dx * -fz + dz * fx) / d;
        c.forward = f > 0.38;
        // close by, a step back or aside too (the view looking on down the way, the cell can be behind the body)
        c.back = f < -0.38 && d < 1.0;
        if (f > -0.17 || d < 1.0) {
            c.right = r > 0.38;
            c.left = r < -0.38;
        }
    }

    /**
     * The keys up or down a step (A6): toward the middle of the step's cell, by BotRules.stepKeys - the forward key, a
     * side key with it while the step lies off the view's straight line, nothing while it lies further round than the
     * forward key reaches (the view turns to it, stepLook), never a side key alone or the back key.
     */
    static void stepKeys(LocalPlayer player, Controls c, Step step, double horizontal) {
        double dx = step.to().getX() + 0.5 - player.getX();
        double dz = step.to().getZ() + 0.5 - player.getZ();
        if (stepLine && !player.onGround() && !player.isInWater() && airKeys >= 0) {
            // in the air (a jump up, a drop down): the keys held as they were on the ground, as people hold them through
            // a jump. Let go mid-jump (the step come round past the keys' reach as the body slid along its face), it never
            // pushed onto the step, drifted past it and dropped into a hole (the way's line, run 4)
            c.forward = (airKeys & dev.nookworks.dev.bot.BotRules.KEY_FORWARD) != 0;
            c.left = (airKeys & dev.nookworks.dev.bot.BotRules.KEY_LEFT) != 0;
            c.right = (airKeys & dev.nookworks.dev.bot.BotRules.KEY_RIGHT) != 0;
            c.back = false;
            c.sprint = false;
            return;
        }
        if (step.move() == Move.ASCEND && Bot.walker != null && Bot.walker.holdForTurn(player, step)) {
            c.forward = false;
            c.left = false;
            c.right = false;
            c.back = false;
            c.sprint = false;
            airKeys = 0;
            return;
        }
        int keys = horizontal > 0.12 ? dev.nookworks.dev.bot.BotRules.stepKeys(dx, dz, player.getYRot(), stepLine && !stepFaced
                ? dev.nookworks.dev.bot.BotRules.STEP_KEYS_REACH_ON_WAY : dev.nookworks.dev.bot.BotRules.STEP_KEYS_REACH) : 0;
        if (Math.hypot(dx, dz) < 0.6) {
            // on the last hand's width to the middle the bearing to it swings at every move: the forward key or nothing
            // (a side key there came on 11 of 12 steps)
            keys &= dev.nookworks.dev.bot.BotRules.KEY_FORWARD;
            boolean notThere = step.move() == Move.DESCEND ? player.getY() > step.standY() + 0.5 : player.getY() < step.standY() - 0.4;
            if (keys == 0 && stepLine && notThere && horizontal > 0.12) {
                // still on the ledge over a step down (or below a step up), the middle round past the forward key: the
                // forward key with the side key toward it while it lies within 135 degrees. With nothing it stood 4 s on
                // a ledge over a drop of two, its middle 0.4 off and 99 degrees round (the way's line, run 6)
                keys = dev.nookworks.dev.bot.BotRules.stepKeys(dx, dz, player.getYRot(), -0.7);
            }
        }
        c.forward = (keys & dev.nookworks.dev.bot.BotRules.KEY_FORWARD) != 0;
        c.left = (keys & dev.nookworks.dev.bot.BotRules.KEY_LEFT) != 0;
        c.right = (keys & dev.nookworks.dev.bot.BotRules.KEY_RIGHT) != 0;
        c.back = false;
        c.sprint = false;
        if (player.onGround() || player.isInWater()) {
            airKeys = keys;
        }
    }

    /** The forward key with the side key toward a step's middle (while it lies within the keys' reach): true if set. */
    static boolean stepSideKeys(LocalPlayer player, Controls c, Step step) {
        double dx = step.to().getX() + 0.5 - player.getX();
        double dz = step.to().getZ() + 0.5 - player.getZ();
        double d = Math.hypot(dx, dz);
        double rad = Math.toRadians(player.getYRot());
        double fx = -Math.sin(rad);
        double fz = Math.cos(rad);
        if (d < 1e-3 || (dx * fx + dz * fz) / d <= dev.nookworks.dev.bot.BotRules.STEP_KEYS_REACH_ON_WAY) {
            return false;
        }
        double r = (dx * -fz + dz * fx) / d;
        c.forward = true;
        c.right = r > 0.0;
        c.left = r <= 0.0;
        c.back = false;
        return true;
    }

    /**
     * Whether a straight step up has a block beside it, at the height the body goes up to, on the side the keys' bearing
     * {@code moveYaw} takes the body off the step's own way.
     */
    /** The bearing of a straight step's own way across the grid (from the cell before it), NaN for a diagonal one. */
    private float gridYaw(LocalPlayer player, Step step) {
        BlockPos from = this.before(step, player);
        int dx = Integer.signum(step.to().getX() - from.getX());
        int dz = Integer.signum(step.to().getZ() - from.getZ());
        if (dx != 0 && dz != 0 || dx == 0 && dz == 0) {
            return Float.NaN;
        }
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    private boolean shoulderBlocked(LocalPlayer player, Step step, float moveYaw) {
        int blocked = this.blockedSides(step, player);
        return blocked != 0 && (blocked & (this.plusSide(step, player, moveYaw) ? 1 : 2)) != 0;
    }

    /** Which sides of a straight step up have a block at the height the body goes up to: 1 the side toward +z (a step
     *  along x) or +x (along z), 2 the other; 0 for a diagonal step (its corners have room: the planner saw to that). */
    private int blockedSides(Step step, LocalPlayer player) {
        BlockPos from = this.before(step, player);
        int dx = Integer.signum(step.to().getX() - from.getX());
        int dz = Integer.signum(step.to().getZ() - from.getZ());
        if (dx != 0 && dz != 0 || dx == 0 && dz == 0) {
            return 0;
        }
        BlockPos plus = dx != 0 ? step.to().offset(0, 0, 1) : step.to().offset(1, 0, 0);
        BlockPos minus = dx != 0 ? step.to().offset(0, 0, -1) : step.to().offset(-1, 0, 0);
        var level = player.level();
        return (level.getBlockState(plus).getCollisionShape(level, plus).isEmpty() ? 0 : 1)
                | (level.getBlockState(minus).getCollisionShape(level, minus).isEmpty() ? 0 : 2);
    }

    /** Whether a way at {@code yaw} goes off a straight step's own toward its "1" side (blockedSides). */
    private boolean plusSide(Step step, LocalPlayer player, float yaw) {
        BlockPos from = this.before(step, player);
        double rad = Math.toRadians(yaw);
        return step.to().getX() != from.getX() ? Math.cos(rad) > 0.0 : -Math.sin(rad) > 0.0;
    }

    /** How far round from a straight step's own way the keys' way leans (degrees): STEP_LEAN toward the open side when one
     *  side has a block, none when both have (a notch). */
    private float leanAway(Step step, LocalPlayer player, float gridYaw, int blocked) {
        if (blocked == 3) {
            return 0.0F;
        }
        float lean = dev.nookworks.dev.bot.BotRules.STEP_LEAN;
        boolean wantPlus = (blocked & 1) == 0;
        return this.plusSide(step, player, gridYaw + lean) == wantPlus ? lean : -lean;
    }

    /** The body against the step up after {@code walk} (BotRules.acrossStep): {across, along, its speed across}. */
    private double[] acrossStep(LocalPlayer player, Step walk, Step up) {
        double ax = walk.to().getX() + 0.5;
        double az = walk.to().getZ() + 0.5;
        double bx = up.to().getX() + 0.5;
        double bz = up.to().getZ() + 0.5;
        double[] a = dev.nookworks.dev.bot.BotRules.acrossStep(player.getX(), player.getZ(), ax, az, bx, bz);
        Vec3 v = player.getDeltaMovement();
        double[] w = dev.nookworks.dev.bot.BotRules.acrossStep(ax + v.x, az + v.z, ax, az, bx, bz);
        return new double[] {a[0], a[1], w[0]};
    }

    /**
     * On the cell before a step up (A6c): the keys toward the point on the step's line just short of the cell's middle
     * (BotRules.approachPoint) - the forward key, with a side key while it lies off to one side, or within 135 degrees
     * with a side key: true if set. False if it lies further round, or the body is in line already (the keys toward the
     * cell's middle then, as before).
     */
    boolean approachKeys(LocalPlayer player, Controls c, Step walk) {
        int i = this.path.indexOf(walk);
        if (i < 0 || i + 1 >= this.path.size()) {
            return false;
        }
        Step up = this.path.get(i + 1);
        double[] a = this.acrossStep(player, walk, up);
        if (dev.nookworks.dev.bot.BotRules.squareOn(a[0], a[2])) {
            return false;
        }
        if (dev.nookworks.dev.bot.BotRules.coastOnto(a[0], a[2])) {
            // coming onto the line and carried there by its speed: the keys let go, so it stops on the line rather than
            // past it (pressed on to the point, it went a third of a block past and stood there, the point behind it)
            c.forward = false;
            c.left = false;
            c.right = false;
            c.back = false;
            c.sprint = false;
            return true;
        }
        double[] q = dev.nookworks.dev.bot.BotRules.approachPoint(walk.to().getX() + 0.5, walk.to().getZ() + 0.5,
                up.to().getX() + 0.5, up.to().getZ() + 0.5);
        double dx = q[0] - player.getX();
        double dz = q[1] - player.getZ();
        int keys = dev.nookworks.dev.bot.BotRules.stepKeys(dx, dz, player.getYRot(), dev.nookworks.dev.bot.BotRules.STEP_KEYS_REACH_ON_WAY);
        if (keys == 0) {
            keys = dev.nookworks.dev.bot.BotRules.stepKeys(dx, dz, player.getYRot(), -0.7);
        }
        if (keys == 0) {
            this.approachMissed = player.tickCount;
            return false;
        }
        c.forward = (keys & dev.nookworks.dev.bot.BotRules.KEY_FORWARD) != 0;
        c.left = (keys & dev.nookworks.dev.bot.BotRules.KEY_LEFT) != 0;
        c.right = (keys & dev.nookworks.dev.bot.BotRules.KEY_RIGHT) != 0;
        c.back = false;
        c.sprint = false;
        return true;
    }

    /** The tick the point on a step's line lay past the keys' reach (approachKeys): the cell is then reached as before. */
    private int approachMissed = -1000;

    /** Whether {@code step} is a cell on the level just before a step up, the body within two blocks of its middle. */
    boolean beforeStepUp(LocalPlayer player, Step step) {
        int i = this.path.indexOf(step);
        if (i < 0 || i + 1 >= this.path.size() || this.path.get(i + 1).move() != Move.ASCEND || step.move() != Move.WALK) {
            return false;
        }
        return Math.hypot(step.to().getX() + 0.5 - player.getX(), step.to().getZ() + 0.5 - player.getZ()) < 2.0;
    }

    /** The step keys on the last tick on the ground (-1 none yet): held in the air. */
    private static int airKeys = -1;

    /** The cell the way comes to a step from: the step before it on the way, or where the feet are at the way's start. */
    BlockPos before(Step step, LocalPlayer player) {
        int i = this.path.indexOf(step);
        return i > 0 ? this.path.get(i - 1).to() : feetCell(player);
    }

    /** Whether the body is in line with a step up's cell, for the jump (BotRules.stepInLine). */
    static boolean stepInLine(LocalPlayer player, Step step) {
        if (stepLine) {
            Vec3 v = player.getDeltaMovement();
            BlockPos before = Bot.walker.before(step, player);
            int dx = Integer.signum(step.to().getX() - before.getX());
            int dz = Integer.signum(step.to().getZ() - before.getZ());
            return dev.nookworks.dev.bot.BotRules.stepInLine(step.to().getX(), step.to().getZ(), player.getX(), player.getZ(), v.x, v.z, dx, dz);
        }
        return dev.nookworks.dev.bot.BotRules.stepInLine(step.to().getX(), step.to().getZ(), player.getX(), player.getZ());
    }

    /** Presses whichever of the movement keys moves the body toward a point, the view left where it is. */
    static void shuffleToward(LocalPlayer player, Controls c, double x, double z) {
        shuffleToward(player, c, x, z, true);
    }

    /** The same, sneaking or not. */
    static void shuffleToward(LocalPlayer player, Controls c, double x, double z, boolean sneak) {
        double yaw = Math.toRadians(player.getYRot());
        // the player's forward and right on the level
        double fx = -Math.sin(yaw);
        double fz = Math.cos(yaw);
        double rx = -fz;
        double rz = fx;
        double dx = x - player.getX();
        double dz = z - player.getZ();
        double f = dx * fx + dz * fz;
        double r = dx * rx + dz * rz;
        c.forward = f > 0.08;
        c.back = f < -0.08;
        c.right = r > 0.08;
        c.left = r < -0.08;
        c.sneak = sneak;
    }
}

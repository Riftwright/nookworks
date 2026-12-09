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
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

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
    private boolean placed;
    private int stuck;
    private double bestDistance = Double.MAX_VALUE;
    private int replans;
    private int planTicks;
    private @Nullable String failure;
    private boolean mayBreak = true;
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
        this.mayBreak = mayBreak;
        this.goal = goal;
        // (an edge crouch held over from the walk before is not this one's)
        this.edgeHold = 0;
        this.sprinting = false;
        this.replans = 0;
        this.legs = 0;
        this.failure = null;
        this.plan();
    }

    private int legs;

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
            case PLANNING -> {
                c.stopMoving();
                this.planTicks++;
                if (HumanHands.on()) {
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
                        this.fail("no way there (" + this.search.expanded() + " places tried)");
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
        }
    }

    private void beginStep() {
        this.breaker = null;
        this.breakIndex = 0;
        this.phaseTicks = 0;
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
        Step step = this.path.get(this.index);
        this.phaseTicks++;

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
                this.breaker = new Acts.Breaker(step.breaks().get(this.breakIndex));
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
        if ((step.move() == Move.WALK || step.move() == Move.ASCEND || step.move() == Move.DESCEND) && !step.placesBlock()
                && step.standY() == step.to().getY() && horizontal > 0.3
                && dev.nookworks.dev.bot.VisionRules.vetoStep(dev.nookworks.client.dev.vision.VisionSignal.floor(),
                        step.to().getX(), step.to().getY(), step.to().getZ(), System.currentTimeMillis())) {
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
            case SWIM -> this.swim(player, c, target, horizontal);
            case PARKOUR -> this.parkour(player, c, step, target);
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
        if (this.stuck > 25 && this.stuck % 15 == 0 && (player.onGround() || player.isInWater()) && step.move() != Move.DESCEND && !c.sneak
                && !(this.index + 1 >= this.path.size() && horizontal < 1.5)) {
            c.jump = true;
        }
        if (this.arrived(player, step, target, horizontal)) {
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
        }
        return true;
    }

    private boolean arrived(LocalPlayer player, Step step, Vec3 target, double horizontal) {
        double dy = player.getY() - step.standY();
        boolean settled = player.onGround() || player.isInWater() || player.onClimbable();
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
        if (this.planTicks < 8) {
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
        if (this.planTicks == 8) {
            this.glanceYaw = goalYaw;
            this.nextGlance = 8 + 40 + this.glances.nextInt(40);
            this.glanceEnd = 0;
        }
        if (this.planTicks == this.nextGlance) {
            float yaw = goalYaw + (this.glances.nextBoolean() ? 1 : -1) * (25 + this.glances.nextInt(35));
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
            this.glanceYaw = yaw;
            this.glancePitch = Mth.clamp(pitch, -30.0F, 50.0F);
            this.glanceEnd = this.planTicks + 18 + this.glances.nextInt(14);
            this.nextGlance = this.glanceEnd + 50 + this.glances.nextInt(50);
        }
        if (this.planTicks < this.glanceEnd) {
            c.turnTo(this.glanceYaw, this.glancePitch);
        } else {
            c.turnTo(goalYaw, 10.0F);
        }
    }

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
            this.edgeHold = HumanHands.on() ? 60 : 20;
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
        if (HumanHands.on() && step.breaks().isEmpty() && !step.placesBlock() && !player.isInWater()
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
                    this.wayLeft(player, from), edge, horizontal, stair, down, this.sprinting, dueAttack, dueSlot)) {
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

    private void swim(LocalPlayer player, Controls c, Vec3 target, double horizontal) {
        c.headFor(player, target.x, target.z);
        c.forward = horizontal > 0.25;
        double feet = player.getY();
        double want = target.y; // the cell's floor; a swimmer floats a little above
        if (want > feet - 0.15 || player.getAirSupply() < 60) {
            c.jump = true;
        } else if (want < feet - 0.6) {
            c.sneak = true;
        }
    }

    private void climb(LocalPlayer player, Controls c, Step step, Vec3 target, double horizontal) {
        c.headFor(player, target.x, target.z);
        c.forward = horizontal > 0.3;
        if (step.to().getY() > this.from.getY()) {
            c.jump = true;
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
                c.lookAt(player, hit);
            }
            return false;
        }
        c.lookAt(player, hit);
        if (Controls.looking(player, hit, 25.0F) && this.phaseTicks % 3 == 0 && holdsThrowaway(player)) {
            Acts.useOn(mc, step.against(), dir, hit);
        }
        if (this.phaseTicks > 140) {
            this.replan("could not set the bridge's block down");
        }
        return false;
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

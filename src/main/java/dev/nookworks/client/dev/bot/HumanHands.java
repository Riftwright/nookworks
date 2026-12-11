package dev.nookworks.client.dev.bot;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.nookworks.dev.bot.HandsWatch;
import dev.nookworks.dev.bot.path.Move;
import dev.nookworks.dev.bot.path.Step;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import dev.nookworks.Clamp;

/**
 * NookAI's hands from a model of how people move (NookAI next, stage C, 2026-12-07; the default from stage E while
 * the model answers - {@link HandsWatch} - and {@code bot set hands human} forces them).
 * The walker keeps deciding what to do - the way, each step, when it has arrived; on its plain steps (walking, a step
 * up or down) a model trained on people's keys and mouse decides how ({@code tools/vision/motion_live.py}, the MineRL
 * BASALT 2022 players). Each tick this writes NookAI's intent into {@code run-agent/vision/motion.bin} - where to look
 * and where to be a second on, a click soon, the slot - with the action that was applied the tick before, and takes
 * the model's answer to the last tick's intent: the camera's turn, the keys, the slot. The model cannot see, so the
 * walker's rules stay on top: the eyes' floor check, the edge crouch and no hop by an edge or on a stair, the jump up a
 * step (the model has no terrain), no sprint by the hall, and no clicks on a walking step. With no fresh answer (the
 * model not running, or late) the walker drives that tick itself; the walker takes a step it drives once it is past
 * it, not only at the cell's middle.
 */
final class HumanHands {
    /**
     * The fastest the view turns a tick for the model (a quick turn round in half a second). Standing while the walker
     * plans, the view is not the model's: told to stay and look where it looks, it held still, turned round and round,
     * or swayed left and right a second a sway (stage C).
     */
    private static final float TURN_CAP = 18.0F;
    private static final float PITCH_CAP = 10.0F;
    /**
     * The look intent's dead band (degrees): within it the intent says "hold" (0), as a person holding the mouse still
     * gave in training; once past it, it aims until within {@link #AIM_DONE}. Aimed at the moving point ahead every tick,
     * the view never rested: 7-27 % of walking ticks still, people 39 % (stage C's review).
     */
    private static final float DEAD_BAND = 8.0F;
    private static final float AIM_DONE = 3.5F;
    /**
     * The most the view turns past the bearing it is held on or aimed at, a tick (degrees): the model turned past it in a
     * flick and came back, two or three times a second at a bend - the tunnel's jerks, 4-9 a run (stage C2).
     */
    private static final float OVERSHOOT = 4.0F;
    /**
     * The model's smallest turn (one camera bin, 0.675 degrees) is taken as none while the look is held: held, it still
     * crept by a bin in about half the ticks, and the view was still in 13-22 % of walking ticks (people 39 %).
     */
    private static final float CREEP = 1.0F;
    /** The least turn a tick toward a step the view is turned to and still far off (A6): 80 degrees a second, a person's
     *  unhurried turn to a step (the model, pressed on a notch's riser, held its view 65 degrees off for five seconds). */
    private static final float STEP_TURN_MIN = 4.0F;
    private static boolean aimingYaw;
    private static boolean aimingPitch;
    /**
     * The point looked at, held: picked {@link #LOOK_ON} blocks on along the way and kept until the way bends away from
     * it (by {@link #BEND} degrees) or it is nearly reached - picked afresh every tick, a point three blocks on swung with
     * every cell of a diagonal and the look intent was "hold" only a fifth of the time (stage C2). Seven blocks on and a
     * bend of 25: at five and 15 the view followed each S-bend of a winding way in the hall, a weave left and right the
     * jerk rule took for a bot's (8 a run).
     */
    private static @Nullable Vec3 heldLook;
    /** Whether the last tick's look was a stair up's line (Walker.lineAhead). */
    private static boolean onLineStair;
    static final double LOOK_ON = 7.0;
    private static final double BEND = 25.0;
    /** Blocks a second at a sprint (the intent's pace on a clear straight). */
    static final double SPRINT_BLOCKS = 5.6;
    /** Blocks a tick of walking, the model's unit of "go". */
    static final double WALK_TICK = 0.2159;
    /** Ticks the intent looks ahead (the model's HORIZON). */
    static final int HORIZON = 20;
    private static final int SIZE = 16384;
    private static final int ACT = 8192;
    private static final int MAX = 8192 - 16;

    private static @Nullable MappedByteBuffer map;
    private static boolean failed;
    private static long intentSeq;
    private static int lastTick = -1000;
    private static @Nullable Vec3 lastPos;
    private static float lastYaw;
    private static float lastPitch;
    /** Ticks driven by the model, and ticks it was asked and had no fresh answer (bot_state). */
    static int served;
    static int late;
    /** The model's jumps from the ground: let through, and held back by the rules (on or by a stair, by an edge). */
    static int hops;
    static int heldHops;
    /** Ticks a sprint was allowed (a clear straight), and of them the ticks the model sprinted. */
    static int sprintTicks;
    static int sprinted;
    /** Ticks the look intent said "hold", and of them the ticks the model held the view (no yaw turn at all). */
    static int holdTicks;
    static int held;

    /**
     * The work through the model (stage D): clicks let through (a dig begun, a block set down, a hit, a meal begun),
     * clicks the job took over after waiting for the model, the ticks from a click being due to the model's press, all
     * told, and the slot changes the model made.
     */
    static int clicks;
    static int forced;
    static int aimTicks;
    static int slotChanges;
    /** The tick of the last swing or right click made through the job (the game's own calls press no key): the model is
     *  told it clicked. */
    static int swungAt = -10;
    static int usedAt = -10;
    /** The time the ticks waited for the model's answers ({@link #sync}), in all. */
    static long waitNanos;

    /**
     * Whether the model answers (stage E): by default ({@code bot set hands auto}) its hands are on only while it does,
     * the walker's otherwise. Told by the answers to the hands' own asks, and, when nothing has asked for half a second
     * (the script's hands on, or no walk), by a probe twice a second ({@link #watch}).
     */
    static final HandsWatch WATCH = new HandsWatch();
    /** The sequence number of the last probe written (-1: none since an exchange). */
    private static long probeSeq = -1L;

    /** Whether the human hands are on this tick: forced by {@code bot set hands human|script}, else while the model
     *  answers. */
    static boolean on() {
        return WATCH.on(Bot.settings.hands);
    }

    /** An answer, or none, to an ask: an event when that changes whose hands they are. */
    private static void heard(boolean answered, int ticks) {
        HandsWatch.Mode mode = Bot.settings.hands;
        if (answered && WATCH.heard()) {
            Bot.event("hands", mode == HandsWatch.Mode.AUTO ? "the model answers: its hands again" : "the model answers");
        } else if (!answered && WATCH.missed(ticks)) {
            Bot.event("hands", "no answer from the model in 2 s: " + (mode == HandsWatch.Mode.AUTO
                    ? "the walker's own hands until it answers again" : "the walker drives each tick it does not answer")
                    + "; " + counts());
        }
    }

    /**
     * The model asked whether it is there, twice a second, while nothing else asks it (the walker's own hands on, or
     * the bot standing): a probe intent (motion_live answers it at once, without the model), and the answer to the last
     * one looked for. Not with {@code bot set hands script}.
     */
    static void watch(Minecraft mc, LocalPlayer p) {
        int tick = p.tickCount;
        if (Bot.settings.hands == HandsWatch.Mode.SCRIPT || tick % 10 != 0 || tick - lastTick < 10 && tick >= lastTick) {
            return;
        }
        MappedByteBuffer m = link(mc);
        if (m == null) {
            return;
        }
        ByteBuffer b = m.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        if (probeSeq >= 0L && probeSeq == intentSeq) {
            heard(readReply(b, probeSeq, true) != null, 10); // a probe's answer has no move in it
        }
        // (applied and intent as well, all still: a motion_live older than the probe runs its model on it and answers)
        JsonObject applied = new JsonObject();
        applied.addProperty("dyaw", 0.0F);
        applied.addProperty("dpitch", 0.0F);
        JsonArray keys = new JsonArray();
        for (int k = 0; k < 7; k++) {
            keys.add(0);
        }
        applied.add("keys", keys);
        JsonArray btn = new JsonArray();
        btn.add(0);
        btn.add(0);
        applied.add("btn", btn);
        int slot = p.getInventory().getSelectedSlot();
        applied.addProperty("slot", slot);
        JsonObject intent = new JsonObject();
        JsonArray look = new JsonArray();
        look.add(0.0F);
        look.add(0.0F);
        intent.add("look", look);
        JsonArray go = new JsonArray();
        go.add(0.0);
        go.add(0.0);
        intent.add("go", go);
        intent.add("click", btn.deepCopy());
        intent.addProperty("slot", slot);
        JsonObject msg = new JsonObject();
        msg.addProperty("tick", tick);
        msg.addProperty("reset", true);
        msg.addProperty("probe", true);
        msg.add("applied", applied);
        msg.add("intent", intent);
        writeIntent(b, msg);
        probeSeq = intentSeq;
    }

    /** The counts afresh (the hands taken up: each run's own, not the client's whole life). */
    static void resetCounts() {
        served = late = stale = hops = heldHops = sprintTicks = sprinted = holdTicks = held = 0;
        clicks = forced = aimTicks = slotChanges = 0;
        waitNanos = 0L;
    }

    /** The counts as a line (bot_state, and the event when the hands are given back). */
    static String counts() {
        return served + " ticks driven, " + late + " late, " + hops + " hops, " + heldHops + " held back, sprint allowed " + sprintTicks
                + " (sprinted " + sprinted + "), look held " + holdTicks + " (view still " + held + "), clicks " + clicks + " (taken over "
                + forced + ", aim " + aimTicks + " ticks), slot changes " + slotChanges
                + (sync ? String.format(java.util.Locale.ROOT, ", waited %.1f ms a tick, %d answers a tick late", waitNanos / 1e6 / Math.max(1, served + late), stale)
                        : ", a tick late");
    }

    /**
     * The look intent for a yaw error of {@code err} degrees: the error up to 6, twice it from 12 on (eased between).
     * The model learned the look intent as where the view will be a second (20 ticks) on: told the error as it stands,
     * each tick, it is told "in a second" again every tick, and puts the turn off - 10 to 17 ticks still before a turn,
     * aims of 20 ticks against people's 7-10 (stage D's dig). Twice the error asks for the turn sooner and faster; the
     * turn is never let past the error by more than a few degrees (aim(), apply()), so the view stops on the point.
     * (A first try doubled 12-30 and eased back to the error at 60: errors of 30-60 all read as 60-67.5.)
     */
    static float lookGain(float err) {
        float a = Math.abs(err);
        float g = a <= 6.0F ? 1.0F : a <= 12.0F ? 1.0F + (a - 6.0F) / 6.0F : 2.0F;
        return err * g;
    }

    /** The same for a pitch error, from 3 degrees to twice from 6: the model tilts far less readily than it turns (its
     *  pitch was learned from summed mouse moves, a guide only), and left a 13 degree tilt undone over a block. */
    static float pitchGain(float err) {
        float a = Math.abs(err);
        float g = a <= 3.0F ? 1.0F : a <= 6.0F ? 1.0F + (a - 3.0F) / 3.0F : 2.0F;
        return err * g;
    }

    /**
     * One tick of a job's aim through the model (stage D): the view turned toward {@code at} as the model turns it (the
     * look intent the error, no dead band under a degree), the click intent and the slot the job needs given, the body
     * kept still (the job moves it), the slot the model picks taken. Null when the model has no fresh answer (the job's
     * own hands this tick). {@code keep}: a dig under way - the view is not let off the point by more than a degree and a
     * half past it, so the crosshair stays on the block being broken.
     */
    static @Nullable JsonObject aim(Minecraft mc, LocalPlayer p, Controls c, Vec3 at, boolean attack, boolean use, int slot, boolean keep) {
        Vec3 eye = p.getEyePosition();
        double dx = at.x - eye.x;
        double dz = at.z - eye.z;
        float wantYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float wantPitch = (float) Math.toDegrees(Math.atan2(-(at.y - eye.y), Math.max(1e-3, Math.hypot(dx, dz))));
        float yawErr = Mth.wrapDegrees(wantYaw - p.getYRot());
        float pitchErr = wantPitch - p.getXRot();
        // short of the point and still: asked more firmly each tick it stays so (x1.5 after 8 ticks, x2 after 16, up to
        // x3) - the model stopped 5-9 degrees short of a block up to one side and sat there for two seconds (stage D)
        float urge = keep ? 1.0F : 1.0F + Math.min(aimStill, 32) / 16.0F;
        JsonObject act = exchange(mc, p, Math.abs(yawErr) < 1.0F ? 0.0F : urge * lookGain(yawErr),
                Math.abs(pitchErr) < 1.0F ? 0.0F : urge * pitchGain(pitchErr), 0.0, 0.0, attack, use, slot);
        heldLook = null; // (a walk after the job picks its point afresh)
        if (act == null) {
            return null;
        }
        boolean moved = Math.abs(act.get("dyaw").getAsFloat()) > 0.7F || Math.abs(act.get("dpitch").getAsFloat()) > 0.7F;
        aimStill = moved || Math.abs(yawErr) < 2.0F && Math.abs(pitchErr) < 2.0F ? 0 : aimStill + 1;
        float margin = keep ? 1.5F : OVERSHOOT;
        float turn = toward(yawErr, Clamp.clamp(act.get("dyaw").getAsFloat(), -TURN_CAP, TURN_CAP), margin);
        float tilt = toward(pitchErr, Clamp.clamp(act.get("dpitch").getAsFloat(), -PITCH_CAP, PITCH_CAP), margin);
        c.stopMoving();
        c.turnBy(turn, tilt);
        int s = act.get("slot").getAsInt();
        if (s >= 0 && s < 9 && s != p.getInventory().getSelectedSlot()) {
            Inv.select(mc, s);
            slotChanges++;
        }
        return act;
    }

    /** Ticks the model has stood still short of a job's point (aim()). */
    private static int aimStill;

    /**
     * A turn of {@code turn} degrees let through toward an error of {@code err}: never more than {@code band} past the
     * point, and away from it only while within {@code band} of it. (Each tick's turn was bounded by the error and a
     * margin, so a turn away of a few degrees a tick was let through every tick: aimed at a block, the model went on
     * tilting the way it had come, 2-4 degrees a tick for a second, and the crosshair drifted off a block it was digging.)
     */
    static float toward(float err, float turn, float band) {
        return err >= 0.0F ? Clamp.clamp(turn, Math.min(0.0F, err - band), err + band)
                : Clamp.clamp(turn, err - band, Math.max(0.0F, err + band));
    }

    /** Whether the model pressed attack (0) or use (1) in its answer. */
    static boolean pressed(JsonObject act, int button) {
        return act.getAsJsonArray("btn").get(button).getAsInt() == 1;
    }

    private HumanHands() {
    }

    private static @Nullable MappedByteBuffer link(Minecraft mc) {
        if (map != null || failed) {
            return map;
        }
        try {
            Path dir = mc.gameDirectory.toPath().resolve("vision");
            Files.createDirectories(dir);
            try (RandomAccessFile raf = new RandomAccessFile(dir.resolve("motion.bin").toFile(), "rw")) {
                raf.setLength(SIZE);
                map = raf.getChannel().map(FileChannel.MapMode.READ_WRITE, 0, SIZE);
            }
        } catch (IOException e) {
            failed = true;
            Bot.event("hands", "no motion link: " + e.getMessage());
        }
        return map;
    }

    /**
     * Drives this tick's step if the model has answered: true when it set the controls (the walker leaves them be).
     * {@code look} is the point of the way to look at (its height the floor's there), {@code toward} the nearer one to
     * head for, {@code wayLeft} the length of the way left; {@code edge} the walker's edge rule, {@code stair} whether
     * this step or the next is a step up or down or a hole is beside it (no hop), {@code down} the cell of this step or
     * the next if it is a step down, {@code sprint} whether the way runs on straight and clear (the intent asks for a
     * sprint's pace there, and the model's sprint key is let through); {@code dueAttack}/{@code dueSlot} a dig due on the
     * next step and the hotbar slot of its tool (-1 none) - told to the model, its press not let through while walking.
     */
    static boolean drive(Minecraft mc, LocalPlayer p, Controls c, Step step, Vec3 look, Vec3 toward, double wayLeft,
            boolean edge, double horizontal, boolean stair, net.minecraft.core.@Nullable BlockPos down,
            java.util.List<net.minecraft.core.BlockPos> plannedDown, @Nullable Vec3 stairLook, boolean sprint, boolean dueAttack, int dueSlot) {
        if (p.tickCount - lastTick > 5 || p.tickCount <= lastTick || lastPos == null || p.position().distanceTo(lastPos) > 3.0) {
            heldLook = null; // a new walk, or a teleport (as exchange() takes it)
        }
        if (stairLook != null) {
            // on a stair: the way three blocks on, not round the corner at its top; at a step far round: the step (A6)
            look = stairLook;
        }
        boolean lineStair = stairLook != null && Walker.stepFace && Walker.stepLine && step.move() == Move.ASCEND;
        if (lineStair) {
            heldLook = stairLook; // a bearing held (Walker.lineAhead), not a point: a point held still turned the view all the way up
        } else if (onLineStair && stairLook == null && heldLook != null
                && Math.abs(Mth.wrapDegrees(bearing(p, look) - p.getYRot())) <= BEND) {
            // off the top of a stair up with the walk's look within its bend of the view: a point straight on, held as the
            // walk's points are, rather than a turn onto the walk's own as the stair ends
            double rad = Math.toRadians(p.getYRot());
            heldLook = new Vec3(p.getX() - Math.sin(rad) * LOOK_ON, look.y, p.getZ() + Math.cos(rad) * LOOK_ON);
        }
        onLineStair = lineStair;
        if (heldLook == null || Math.hypot(heldLook.x - p.getX(), heldLook.z - p.getZ()) < LOOK_ON / 2.0
                || Math.abs(Mth.wrapDegrees(bearing(p, heldLook) - bearing(p, look))) > BEND || Math.abs(heldLook.y - look.y) > 0.5) {
            heldLook = look;
        }
        double dx = heldLook.x - p.getX();
        double dz = heldLook.z - p.getZ();
        double flat = Math.sqrt(dx * dx + dz * dz);
        float wantYaw = flat < 0.5 ? p.getYRot() : bearing(p, heldLook);
        // the view on the way ahead a little under eye height three blocks on: about 15 down on the level, more before a
        // step down, about level before a step up
        float wantPitch = flat < 0.5 ? p.getXRot()
                : (float) Math.toDegrees(Math.atan2(p.getEyeY() - (heldLook.y + 0.8), Math.max(Math.min(flat, 3.0), 1.0)));
        // held within the dead band, aimed past it - but on a step up or down, aimed all along: on a stair it looked about
        // in two climbs of three (a range of 112 degrees, seven turns back), solo trial 1 (2026-12-09)
        float yawErr = Mth.wrapDegrees(wantYaw - p.getYRot());
        float pitchErr = wantPitch - p.getXRot();
        boolean onStair = stairLook != null;
        aimingYaw = Math.abs(yawErr) > (onStair ? AIM_DONE : DEAD_BAND) || aimingYaw && Math.abs(yawErr) > AIM_DONE;
        aimingPitch = Math.abs(pitchErr) > DEAD_BAND || aimingPitch && Math.abs(pitchErr) > AIM_DONE;
        // where to be a second on: toward the nearer point of the way (a chord to the point a second's walk on cut the
        // corners), as far as a second's walk - a sprint's on a clear straight - or the way's end. (The length is the
        // pace: 1 is a second's walk, 4.3 blocks; the direction is all the nearer point gives.)
        double yawRad = Math.toRadians(p.getYRot());
        double gx = toward.x - p.getX();
        double gz = toward.z - p.getZ();
        double gl = Math.hypot(gx, gz);
        double pace = gl < 0.05 ? 0.0 : Math.min(wayLeft, sprint ? SPRINT_BLOCKS : WALK_TICK * HORIZON) / (WALK_TICK * HORIZON) / gl;
        double fwd = (gx * -Math.sin(yawRad) + gz * Math.cos(yawRad)) * pace;
        double right = (gx * -Math.cos(yawRad) + gz * -Math.sin(yawRad)) * pace;
        JsonObject act = exchange(mc, p, aimingYaw ? lookGain(yawErr) : 0.0F, aimingPitch ? pitchErr : 0.0F, fwd, right,
                dueAttack, false, dueSlot);
        if (act == null) {
            return false;
        }
        // the turn: capped, never far past the bearing, and none for a creep while held
        float turn = toward(yawErr, Clamp.clamp(act.get("dyaw").getAsFloat(), -TURN_CAP, TURN_CAP), OVERSHOOT);
        if (!aimingYaw && Math.abs(turn) < CREEP) {
            turn = 0.0F;
        }
        if (onStair && Walker.stepFace && Math.abs(yawErr) > dev.nookworks.dev.bot.BotRules.STEP_AIMED && Math.abs(turn) < STEP_TURN_MIN) {
            // turning to a step, the model not turning: at least a steady turn to it
            turn = Math.copySign(Math.min(Math.abs(yawErr), STEP_TURN_MIN), yawErr);
        }
        if (!aimingYaw) {
            holdTicks++;
            if (turn == 0.0F) {
                held++;
            }
        }
        apply(mc, p, c, act, turn, step, edge, horizontal, stair, down, plannedDown, sprint);
        return true;
    }

    /**
     * Whether a tick waits for the model's answer to its own intent (bot set handsync on|off; on by default, stage D).
     * Answered a tick late, as before, the model saw as "applied the tick before" its answer of two ticks back, while it
     * had learned that the last tick's applied action is its last answer. People turn on from a tick of turning, so it
     * turned on every other tick and held between - a turn and a pause, a turn and a pause (the motion traces of every
     * stage C/C2 run): half the speed of the turns it chose, and the 8-12 degree peaks of C2 against people's 18. Waited
     * for, its answer is applied in the tick it was asked, as in the recordings it learned from.
     */
    static boolean sync = true;
    /** How long a tick waits for the answer (the model answers in about 10 ms, 16 at the 90th centile, with the GPU to
     *  itself). Not in time, the answer to the last tick's intent is taken if it has come since (a tick late, as before
     *  sync), else the tick holds still: with the GPU shared with a recording the model took 20-70 ms a tick at times,
     *  and a wait of 30 ms left one tick in six or more without an answer at all. */
    private static final long SYNC_WAIT_NANOS = 20_000_000L;
    /** Ticks given the answer to the tick before's intent, the tick's own not come in time. */
    static int stale;
    /** Whether the last tick went without its own answer (so its answer, come late, is still wanted). */
    private static boolean lateWanted;

    /**
     * One tick's exchange with the model: this tick's intent written - to turn by {@code turnYaw}/{@code turnPitch}
     * degrees and be {@code fwd}/{@code right} on (in a second's walks) a second from now - with what was applied the tick
     * before, and the answer to it (null if none in time). With {@link #sync} off, the answer to the last tick's intent.
     */
    private static @Nullable JsonObject exchange(Minecraft mc, LocalPlayer p, float turnYaw, float turnPitch, double fwd, double right,
            boolean attack, boolean use, int slot) {
        MappedByteBuffer m = link(mc);
        if (m == null) {
            return null;
        }
        ByteBuffer b = m.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        int tick = p.tickCount;
        boolean reset = tick - lastTick > 5 || tick <= lastTick || lastPos == null || p.position().distanceTo(lastPos) > 3.0;
        if (reset) {
            aimingYaw = true;
            aimingPitch = true;
            heldLook = null;
        }
        // what was applied the tick before, as it happened (the model's answer or the walker's own keys)
        var o = mc.options;
        JsonObject applied = new JsonObject();
        applied.addProperty("dyaw", reset ? 0.0F : Mth.wrapDegrees(p.getYRot() - lastYaw));
        applied.addProperty("dpitch", reset ? 0.0F : p.getXRot() - lastPitch);
        JsonArray keys = new JsonArray();
        for (var k : new net.minecraft.client.KeyMapping[] {o.keyUp, o.keyLeft, o.keyDown, o.keyRight, o.keyJump, o.keyShift, o.keySprint}) {
            keys.add(k.isDown() ? 1 : 0);
        }
        applied.add("keys", keys);
        JsonArray btn = new JsonArray();
        btn.add(o.keyAttack.isDown() || mc.gameMode != null && mc.gameMode.isDestroying() || swungAt == tick - 1 ? 1 : 0);
        btn.add(o.keyUse.isDown() || p.isUsingItem() || usedAt == tick - 1 ? 1 : 0);
        applied.add("btn", btn);
        applied.addProperty("slot", p.getInventory().getSelectedSlot());

        // the answer to the last tick's intent (with sync, the answer to this tick's, below)
        JsonObject act = sync || reset ? null : readAct(b, intentSeq);
        // (with sync: the last tick's answer, if it came after that tick gave up on it)
        JsonObject late1 = sync && !reset ? readAct(b, intentSeq) : null;
        if (act != null) {
            served++;
        } else if (!reset && !sync) {
            late++;
        }

        // this tick's intent
        JsonObject intent = new JsonObject();
        JsonArray turn = new JsonArray();
        turn.add(turnYaw / 90.0F);
        turn.add(turnPitch / 45.0F);
        intent.add("look", turn);
        JsonArray go = new JsonArray();
        go.add(fwd);
        go.add(right);
        intent.add("go", go);
        JsonArray click = new JsonArray();
        click.add(attack ? 1 : 0);
        click.add(use ? 1 : 0);
        intent.add("click", click);
        intent.addProperty("slot", slot >= 0 && slot < 9 ? slot : p.getInventory().getSelectedSlot());
        JsonObject msg = new JsonObject();
        msg.addProperty("tick", tick);
        msg.addProperty("reset", reset);
        msg.add("applied", applied);
        msg.add("intent", intent);
        writeIntent(b, msg);
        if (sync) {
            long from = System.nanoTime();
            // (no wait while the model is silent: not running, it would cost every tick the wait in full)
            long until = from + (WATCH.waits() ? SYNC_WAIT_NANOS : 0L);
            while ((act = readAct(b, intentSeq)) == null && System.nanoTime() < until) {
                java.util.concurrent.locks.LockSupport.parkNanos(100_000L);
            }
            waitNanos += System.nanoTime() - from;
            if (act == null && late1 != null && lateWanted) {
                act = late1;
                stale++;
            }
            lateWanted = act == null || act == late1;
            if (act != null) {
                served++;
            } else {
                late++;
            }
        }
        heard(act != null, 1);

        lastTick = tick;
        lastPos = p.position();
        lastYaw = p.getYRot();
        lastPitch = p.getXRot();
        return act;
    }

    /**
     * No walking key that takes the body off a drop of two or more where the way does not go: the eyes' check sees a
     * floor missing only where they have looked, and the model, strafing by a dug section a cell before a planned step
     * down, went off its side - a fall of two (stage C2). The walker's own hands keep to the line between cells.
     */
    private static void dropGuard(LocalPlayer p, Controls c, Step step, net.minecraft.core.@Nullable BlockPos down) {
        if (!p.onGround() || !(c.forward || c.back || c.left || c.right)) {
            return;
        }
        double yawRad = Math.toRadians(p.getYRot());
        double fx = -Math.sin(yawRad);
        double fz = Math.cos(yawRad);
        double ax = (c.forward ? fx : 0.0) - (c.back ? fx : 0.0) + (c.left ? fz : 0.0) - (c.right ? fz : 0.0);
        double az = (c.forward ? fz : 0.0) - (c.back ? fz : 0.0) - (c.left ? fx : 0.0) + (c.right ? fx : 0.0);
        double len = Math.hypot(ax, az);
        if (len < 1e-6) {
            return;
        }
        int cx = Mth.floor(p.getX() + ax / len * 0.5);
        int cz = Mth.floor(p.getZ() + az / len * 0.5);
        if (cx == Mth.floor(p.getX()) && cz == Mth.floor(p.getZ())
                || cx == step.to().getX() && cz == step.to().getZ() || down != null && cx == down.getX() && cz == down.getZ()) {
            return;
        }
        var level = p.level();
        int y = Mth.floor(p.getY() + 0.01);
        var q = new net.minecraft.core.BlockPos.MutableBlockPos(cx, y, cz);
        if (!level.getBlockState(q).getCollisionShape(level, q).isEmpty()) {
            return; // a wall or a step up, not a drop
        }
        for (int k = 1; k <= 2; k++) {
            q.set(cx, y - k, cz);
            if (!level.getBlockState(q).getCollisionShape(level, q).isEmpty() || !level.getFluidState(q).isEmpty()) {
                return; // a floor (or water) within a block
            }
        }
        c.forward = false;
        c.back = false;
        c.left = false;
        c.right = false;
        c.sprint = false;
    }

    private static float bearing(LocalPlayer p, Vec3 at) {
        return (float) Math.toDegrees(Math.atan2(-(at.x - p.getX()), at.z - p.getZ()));
    }

    /** The model's keys, turn and slot put on the controls, the walker's rules on top. */
    private static void apply(Minecraft mc, LocalPlayer p, Controls c, JsonObject act, float turn, Step step, boolean edge, double horizontal,
            boolean stair, net.minecraft.core.@Nullable BlockPos down, java.util.List<net.minecraft.core.BlockPos> plannedDown, boolean sprint) {
        JsonArray k = act.getAsJsonArray("keys");
        c.forward = k.get(0).getAsInt() == 1;
        c.left = k.get(1).getAsInt() == 1;
        c.back = k.get(2).getAsInt() == 1;
        c.right = k.get(3).getAsInt() == 1;
        c.jump = k.get(4).getAsInt() == 1;
        // the model's own crouch is not taken: a walker crouches by an edge only (the people it learned from crouch
        // while building; walking, it crouched for a moment now and then, a flicker)
        c.sneak = false;
        c.sprint = k.get(6).getAsInt() == 1;
        boolean moving = c.forward || c.left || c.right;
        boolean hop = c.jump && p.onGround();
        if (step.move() == Move.ASCEND && !Walker.stepFace) {
            // as before A6 (bot set stepface off, to compare): the walker's keys at the step's middle, the view the model's
            Walker.walkToward(p, c, step.to().getX() + 0.5, step.to().getZ() + 0.5, horizontal > 0.12);
            c.sprint = false;
            moving = c.forward || c.left || c.right;
            c.jump = (p.onGround() || p.isInWater() || p.onClimbable()) && horizontal < 1.35 && p.getY() < step.standY() - 0.4 && moving;
        } else if (step.move() == Move.ASCEND) {
            // up a step as a person goes up one: the view on the way (a step far round faced first, Walker.stepLook), the
            // keys toward the step's middle - the forward key, with a side key while the step lies off the view's straight
            // line, never a side key alone or the back key - and one jump at the step once the body is in line with it.
            // (Before A6 the walker's keys went at the step's middle from whatever way the model's view faced, a side key
            // alone or the back key among them: 27 of the trial's 41 rises with more than 90 degrees of turning, six
            // sideways or backwards. Before that the model's keys strafed and backed off in the jump and came down a level
            // lower, stage C2. Jumping a hand's width aside, it went up beside a one-wide notch's step, hit the wall there
            // and came down, again and again.) The jump the model cannot know is needed (it has no terrain), while below
            // the step and walking at it, and no other (a hop at the step's height took it off the far side).
            Walker.stepKeys(p, c, step, horizontal);
            moving = c.forward;
            c.jump = (p.onGround() || p.isInWater() || p.onClimbable()) && horizontal < 1.35 && p.getY() < step.standY() - 0.4 && moving
                    && Walker.stepInLine(p, step);
        } else if (step.move() == Move.WALK && Walker.stepFace && Walker.stepLine && Bot.walker.beforeStepUp(p, step)) {
            // the cell before a step up: the keys toward its middle as at a step (the forward key, a side key with it,
            // never alone), so the step is come at in line. The model's keys there (a side key alone among them) brought
            // the body half a block aside, to the step's corner by a block two high: stuck against it until the view
            // turned 50 degrees to the step and back (the way's line, run 5). Not yet in line with the step, toward a point
            // on its line just short of the middle, so the face is come to square on (A6c)
            if (!Bot.walker.approachKeys(p, c, step)) {
                Walker.stepKeys(p, c, step, horizontal);
            }
            moving = c.forward;
            c.jump = false;
        } else if (edge || stair) {
            // no hop by an edge with a drop beside it, nor on or before a step down or up, nor by a hole: hopping down a
            // stair it came down beside the step and bounced off the wall for seconds (stage C's first run); hopping by a
            // hole a block deep, it came down in it (a fall of two)
            c.jump = false;
        }
        if (hop && c.jump) {
            hops++;
        } else if (hop && step.move() != Move.ASCEND) {
            heldHops++;
        }
        if (step.move() == Move.DESCEND) {
            c.sprint = false; // (and no crouch: sneaking, it would not go off the step's edge)
            if (Walker.stepFace) {
                Walker.stepKeys(p, c, step, horizontal); // down a step the same way (A6)
            }
        } else if (edge && !(p.isInWater() && !p.onGround())) {
            c.sneak = true;
            c.sprint = false;
        }
        // a sprint only on a straight clear of steps, edges, holes and one-wide passages (the walker's own never sprints
        // by the hall: run at a cell by a dug-out edge it overshot and fell 33; the clear straight is that rule here)
        if (!sprint || !c.forward || !Bot.settings.sprint || p.getFoodData().getFoodLevel() <= 6) {
            c.sprint = false;
        }
        if (sprint) {
            sprintTicks++;
            if (c.sprint) {
                sprinted++;
            }
        }
        PolicyTask.floorVeto(p, c, "hands", plannedDown, false);
        boolean keyed = c.forward || c.left || c.right;
        dropGuard(p, c, step, down);
        if (keyed && !(c.forward || c.left || c.right) && Walker.stepFace && Walker.stepLine
                && (step.move() == Move.ASCEND || step.move() == Move.DESCEND) && Walker.stepSideKeys(p, c, step)) {
            // the forward key alone toward a step went over the drop at its corner (a diagonal step down by a fall of
            // three): the side key toward the step with it, if that keeps clear (it stood 8 s with no key, run 5)
            dropGuard(p, c, step, down);
        }
        // the turn as drive() let it through: capped (a turn round of half a turn came as a flick past the way and back, two
        // or three times - whirls in the tunnel, stage C) and the pitch capped the same way
        c.turnBy(turn, Clamp.clamp(act.get("dpitch").getAsFloat(), -PITCH_CAP, PITCH_CAP));
        int slot = act.get("slot").getAsInt();
        if (slot >= 0 && slot < 9 && slot != p.getInventory().getSelectedSlot()) {
            Inv.select(mc, slot);
            slotChanges++;
        }
    }

    private static @Nullable JsonObject readAct(ByteBuffer b, long want) {
        return readReply(b, want, false);
    }

    /** The reply to the ask numbered {@code want}, if it is there whole and answers it (HandsWatch.answers). */
    private static @Nullable JsonObject readReply(ByteBuffer b, long want, boolean probe) {
        long s1 = b.getLong(ACT);
        if (s1 != want || (s1 & 1L) == 1L) {
            return null;
        }
        int len = b.getInt(ACT + 8);
        if (len <= 0 || len > MAX) {
            return null;
        }
        byte[] bytes = new byte[len];
        b.get(ACT + 16, bytes);
        if (b.getLong(ACT) != s1) {
            return null;
        }
        try {
            JsonObject act = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
            // a move short of its fields (the eyes' side between states) is no answer: read as one, its missing turn
            // threw out of the walker and ended the job round it (round L, a creeper fight's gunpowder pick-up)
            return HandsWatch.answers(act, probe) ? act : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static void writeIntent(ByteBuffer b, JsonObject msg) {
        byte[] bytes = msg.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX) {
            return;
        }
        b.putLong(0, intentSeq + 1); // odd: being written
        b.putInt(8, bytes.length);
        b.put(16, bytes);
        intentSeq += 2;
        b.putLong(0, intentSeq);
    }
}

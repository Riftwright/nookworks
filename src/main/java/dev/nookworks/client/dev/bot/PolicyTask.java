package dev.nookworks.client.dev.bot;

import com.google.gson.JsonObject;
import dev.nookworks.client.dev.vision.VisionSignal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import dev.nookworks.Clamp;

/**
 * Walking to a point by a learned policy instead of the planner and walker (stage 4 of NookAI's eyes, research): each
 * tick the keys and the turn come from the latest "act" the eyes' process sent back ({@code tools/vision/bc.py live},
 * a small network looking at the frame and the goal). {@code bot policy X Y Z [TICKS]}. Done within a block of the goal;
 * failed after TICKS (default 1200), or when no fresh act has come for five seconds. Its keys go through the same
 * {@link Controls} as the walker's, so the two can be compared on the same routes.
 */
final class PolicyTask implements Task {
    private final BlockPos goal;
    private final int maxTicks;
    private int ticks;
    private int stale;

    PolicyTask(BlockPos goal, int maxTicks) {
        this.goal = goal;
        this.maxTicks = maxTicks;
    }

    @Override
    public String describe() {
        return "policy to " + this.goal.getX() + " " + this.goal.getY() + " " + this.goal.getZ() + " (" + this.ticks + " ticks)";
    }

    @Override
    public Result tick(Minecraft mc, Controls c) {
        LocalPlayer p = mc.player;
        this.ticks++;
        double dx = this.goal.getX() + 0.5 - p.getX();
        double dz = this.goal.getZ() + 0.5 - p.getZ();
        if (dx * dx + dz * dz < 0.9 * 0.9 && Math.abs(this.goal.getY() - p.getY()) < 1.3) {
            c.stopMoving();
            c.stopTurning();
            return Result.DONE;
        }
        if (this.ticks > this.maxTicks) {
            c.stopMoving();
            Bot.fail("policy: not there after " + this.maxTicks + " ticks");
            return Result.FAILED;
        }
        JsonObject act = VisionSignal.act(300L);
        if (act == null) {
            c.stopMoving();
            if (++this.stale > 100) {
                Bot.fail("policy: no actions from the eyes");
                return Result.FAILED;
            }
            return Result.RUNNING;
        }
        this.stale = 0;
        // the policy's own "arrived" (its stop head), within 1.2 of the goal: it has walked there and stood
        if (on(act, "stop") && dx * dx + dz * dz < 1.2 * 1.2 && Math.abs(this.goal.getY() - p.getY()) < 1.3) {
            c.stopMoving();
            c.stopTurning();
            Bot.event("policy", String.format(java.util.Locale.ROOT, "stopped by its own judgement %.2f from the goal", Math.sqrt(dx * dx + dz * dz)));
            return Result.DONE;
        }
        apply(act, p, c);
        return Result.RUNNING;
    }

    @Override
    public void cancel(Minecraft mc) {
        Bot.controls.stopMoving();
    }

    private static int held;
    /** Until when (ms) the crouch is held after the safety layer held it back at an edge: else it flickered a tick at a time. */
    private static long sneakUntil;

    /** The policy's keys and turn put on the controls (shared with the walker's hands-off steps); whether the safety
     *  layer held it back from an edge (or still holds its crouch from one). */
    static boolean apply(JsonObject act, LocalPlayer p, Controls c) {
        c.forward = on(act, "f");
        c.back = on(act, "b");
        c.left = on(act, "l");
        c.right = on(act, "r");
        c.jump = on(act, "j");
        c.sneak = on(act, "s");
        c.sprint = false;
        boolean holding = floorVeto(p, c, "policy");
        float yaw = act.has("dyaw") ? act.get("dyaw").getAsFloat() : 0.0F;
        float pitch = act.has("dpitch") ? act.get("dpitch").getAsFloat() : 0.0F;
        c.face(p.getYRot() + Clamp.clamp(yaw, -30.0F, 30.0F), Clamp.clamp(p.getXRot() + Clamp.clamp(pitch, -15.0F, 15.0F), -60.0F, 70.0F));
        return holding;
    }

    /**
     * The stage 1 floor check as a safety layer over a learned driver's keys: no step onto a column the eyes saw empty
     * (or lava), whatever the network says - it crouches at the edge instead (round 2: the policy walked off in round
     * 1; driving the walker's steps, it walked off the hall's dug sections sideways). Whether it holds back (or still
     * holds its crouch from one).
     */
    static boolean floorVeto(LocalPlayer p, Controls c, String who) {
        return floorVeto(p, c, who, java.util.List.of(), true);
    }

    /**
     * As {@link #floorVeto(LocalPlayer, Controls, String)}; {@code down}, the cells below the feet the way goes to in its
     * next few steps, are not checked here: the walker looked at their columns with the eyes before taking them (checked
     * at the player's level, the planned step down was refused and the human hands stood crouched before it until the
     * walker gave up, stage C; with the one next step down only, a stair's second step was held back again and again in
     * solo trial 1). Nor is a floor whose top is not whole (a stair block, a slab: the eyes read its lower half as no
     * floor), nor a wall: walked into, the eyes have no floor under it to see, and there is no drop. Without {@code crouch} a veto
     * only stops the walking keys: the walker's edge rule crouches, held (the human hands, crouching at each veto for a
     * moment, flickered: 4-6 times a run, stage C).
     */
    static boolean floorVeto(LocalPlayer p, Controls c, String who, java.util.List<net.minecraft.core.BlockPos> down, boolean crouch) {
        if (c.forward || c.left || c.right) {
            double yawRad = Math.toRadians(p.getYRot());
            double fx = -Math.sin(yawRad);
            double fz = Math.cos(yawRad);
            double sx = c.left ? fz : c.right ? -fz : 0.0;
            double sz = c.left ? -fx : c.right ? fx : 0.0;
            double ax = (c.forward ? fx : 0.0) + sx;
            double az = (c.forward ? fz : 0.0) + sz;
            double len = Math.max(1e-6, Math.hypot(ax, az));
            int cx = Mth.floor(p.getX() + ax / len * 0.8);
            int cz = Mth.floor(p.getZ() + az / len * 0.8);
            int cy = Mth.floor(p.getY() + 0.01);
            if (!p.onGround()) {
                // in a hop: the level it stood on, not the one its feet pass (the human hands hop as they walk, and each
                // hop found "no floor" a level up and crouched for a moment, stage C)
                var level = p.level();
                net.minecraft.core.BlockPos.MutableBlockPos q = new net.minecraft.core.BlockPos.MutableBlockPos(Mth.floor(p.getX()), cy - 1, Mth.floor(p.getZ()));
                for (int k = 0; k < 3 && level.getBlockState(q).getCollisionShape(level, q).isEmpty(); k++) {
                    q.move(0, -1, 0);
                }
                cy = q.getY() + 1;
            }
            var lv = p.level();
            var probe = new net.minecraft.core.BlockPos(cx, cy, cz);
            boolean wall = !lv.getBlockState(probe).getCollisionShape(lv, probe).isEmpty();
            boolean planned = false;
            for (var d : down) {
                planned |= cx == d.getX() && cz == d.getZ() && d.getY() <= cy;
            }
            if (!wall && dev.nookworks.dev.bot.VisionRules.vetoStep(VisionSignal.floor(), cx, cy, cz, System.currentTimeMillis(),
                    Walker.partialFloor(lv, probe), planned)) {
                c.forward = false;
                c.left = false;
                c.right = false;
                if (crouch) {
                    c.sneak = true;
                    sneakUntil = System.currentTimeMillis() + 600L;
                }
                if (++held % 40 == 1) {
                    Bot.event("vision", who + ": no floor seen ahead at " + cx + ", " + cy + ", " + cz + ": held back");
                }
            }
        }
        boolean holding = crouch && System.currentTimeMillis() < sneakUntil;
        if (holding) {
            c.sneak = true;
        }
        return holding;
    }

    /** A walk (goto) whose plain steps the policy drives: hands off while it runs, back on when it ends. */
    static final class HandsOff implements Task {
        private final Task walk;
        private final boolean steer;

        HandsOff(Task walk, boolean steer) {
            this.walk = walk;
            this.steer = steer;
        }

        @Override
        public String describe() {
            return "policywalk: " + this.walk.describe();
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            Walker.handsOff = true;
            Walker.handsOffSteer = this.steer;
            Result r = this.walk.tick(mc, c);
            if (r != Result.RUNNING) {
                Walker.handsOff = false;
            }
            return r;
        }

        @Override
        public void cancel(Minecraft mc) {
            Walker.handsOff = false;
            this.walk.cancel(mc);
        }
    }

    private static boolean on(JsonObject act, String key) {
        return act.has(key) && act.get(key).getAsBoolean();
    }
}

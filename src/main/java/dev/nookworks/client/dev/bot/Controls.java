package dev.nookworks.client.dev.bot;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import dev.nookworks.Clamp;

/**
 * The walker's hands on the keyboard and mouse: the movement keys held for the next tick, and where it is turning to
 * look. Keys go through the game's own key mappings, so the player moves exactly as for a person at the keys; the view
 * turns at most {@link #turnSpeed} degrees a tick, so it looks round as a person does (and films smoothly: the turn is
 * set after the tick, and the frames between ticks ease from the old look to the new).
 */
final class Controls {
    boolean forward;
    boolean back;
    boolean left;
    boolean right;
    boolean jump;
    boolean sneak;
    boolean sprint;
    /** The jump or the crouch is meant for the elevator under the feet (Walker's ride); any other is kept off one (Bot). */
    boolean riding;
    /** Degrees a tick the view turns at most. */
    float turnSpeed = 30.0F;
    /** The pitch a walk eases toward (degrees down): a little below level, more where it watches its step. */
    float walkPitch = 10.0F;
    /** Until when (ms) turns are slowed: the eyes saw the view whirl or jerk. */
    long slowTurnsUntil;
    private @Nullable Float yaw;
    private @Nullable Float pitch;
    /** Whether the keys are the walker's: released once when it lets go, so the keys a person holds are theirs again. */
    private boolean holding;

    void stopMoving() {
        this.forward = false;
        this.back = false;
        this.left = false;
        this.right = false;
        this.jump = false;
        this.sneak = false;
        this.sprint = false;
        this.riding = false;
    }

    void face(float yaw, float pitch) {
        this.yaw = yaw;
        this.pitch = Clamp.clamp(pitch, -90.0F, 90.0F);
        this.walking = false;
    }

    /** Whether the look asked for is a walk's heading (headFor): turned no faster than {@link #WALK_TURN}. */
    private boolean walking;
    /** The view's turning speed now (degrees a tick): it speeds up and slows down, not starts and stops dead. */
    private float yawVel;
    /** Degrees a tick a walk's heading turns at most (round 3b: 20-30 swung the view round at every route's start). */
    static final float WALK_TURN = 12.0F;

    /** Turn to a look as a walk's heading turns: eased, no faster than {@link #WALK_TURN}. */
    void turnTo(float yaw, float pitch) {
        this.face(yaw, pitch);
        this.walking = true;
    }

    /** Turn to look at a point from the eyes. */
    void lookAt(LocalPlayer player, Vec3 at) {
        Vec3 eye = player.getEyePosition();
        double dx = at.x - eye.x;
        double dy = at.y - eye.y;
        double dz = at.z - eye.z;
        this.face((float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
    }

    /** Turn the body toward a point on the level, the pitch let be (or eased toward level ground ahead). */
    void headFor(LocalPlayer player, double x, double z) {
        double dx = x - player.getX();
        double dz = z - player.getZ();
        float pitchNow = this.pitch != null ? this.pitch : player.getXRot();
        float pitch = pitchNow + Clamp.clamp(this.walkPitch - pitchNow, -6.0F, 6.0F);
        this.walking = true;
        // within half a block of the point the bearing to it swings with every move of the body: the view is held, not
        // turned after it - chasing it, the walker spun round two and three times on a cell (round 3b, the hall)
        if (dx * dx + dz * dz < 0.5 * 0.5) {
            this.yaw = this.yaw != null ? this.yaw : player.getYRot();
            this.pitch = Clamp.clamp(pitch, -90.0F, 90.0F);
            return;
        }
        this.face((float) Math.toDegrees(Math.atan2(-dx, dz)), pitch);
        this.walking = true;
    }

    void stopTurning() {
        this.yaw = null;
        this.pitch = null;
        this.yawVel = 0.0F;
    }

    /** A turn this tick as it is, not eased toward a heading: the human motion model's camera (HumanHands). */
    private boolean raw;
    private float rawYaw;
    private float rawPitch;

    void turnBy(float dyaw, float dpitch) {
        this.raw = true;
        this.rawYaw = dyaw;
        this.rawPitch = dpitch;
        this.yaw = null;
        this.pitch = null;
        this.yawVel = 0.0F;
    }

    /** Whether the view has come round to where it was asked to look, within {@code degrees}. */
    boolean aimed(LocalPlayer player, float degrees) {
        if (this.yaw == null || this.pitch == null) {
            return true;
        }
        return Math.abs(Mth.wrapDegrees(this.yaw - player.getYRot())) <= degrees && Math.abs(this.pitch - player.getXRot()) <= degrees;
    }

    /** Whether the look asked for is round to the point already (within {@code degrees}), turning or not. */
    static boolean looking(LocalPlayer player, Vec3 at, float degrees) {
        Vec3 eye = player.getEyePosition();
        Vec3 want = at.subtract(eye).normalize();
        Vec3 view = player.getViewVector(1.0F);
        return Math.toDegrees(Math.acos(Clamp.clamp(want.dot(view), -1.0, 1.0))) <= degrees;
    }

    /** The keys held for the next tick, and a step of the turn (after the tick: see the class note). */
    void apply(Minecraft mc, boolean active) {
        var o = mc.options;
        if (!active) {
            if (this.holding) {
                this.holding = false;
                for (KeyMapping key : new KeyMapping[] {o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint}) {
                    key.setDown(false);
                }
            }
            return;
        }
        this.holding = true;
        o.keyUp.setDown(this.forward);
        o.keyDown.setDown(this.back);
        o.keyLeft.setDown(this.left);
        o.keyRight.setDown(this.right);
        o.keyJump.setDown(this.jump);
        o.keyShift.setDown(this.sneak);
        o.keySprint.setDown(this.sprint);
        LocalPlayer player = mc.player;
        if (player != null && this.raw) {
            this.raw = false;
            player.setYRot(player.getYRot() + this.rawYaw);
            player.setXRot(Clamp.clamp(player.getXRot() + this.rawPitch, -90.0F, 90.0F));
            player.setYHeadRot(player.getYRot());
            return;
        }
        if (player != null && this.yaw != null && this.pitch != null) {
            float dy = Mth.wrapDegrees(this.yaw - player.getYRot());
            float dp = this.pitch - player.getXRot();
            float speed = dev.nookworks.dev.bot.VisionRules.turnSpeed(this.turnSpeed, this.slowTurnsUntil > System.currentTimeMillis(), 0L);
            if (this.walking) {
                speed = Math.min(speed, WALK_TURN);
            }
            // eased both ways: the turn speeds up by at most a fifth of the top speed a tick, and slows in time to stop
            // on the heading (the speed it could still stop from, sqrt(2 a d)) - no snap round at a route's start
            float accel = Math.max(1.5F, speed * 0.2F);
            float canStop = (float) Math.sqrt(2.0F * accel * Math.abs(dy));
            float want = Math.signum(dy) * Math.min(speed, canStop);
            this.yawVel += Clamp.clamp(want - this.yawVel, -accel, accel);
            float yawStep = this.yawVel;
            if (Math.abs(dy) < 0.4F || Math.abs(yawStep) > Math.abs(dy) && Math.signum(yawStep) == Math.signum(dy)) {
                yawStep = dy;
                this.yawVel = 0.0F;
            }
            float pitchStep = Clamp.clamp(dp, -speed, speed);
            if (Math.abs(dp) < speed * 0.6F) {
                pitchStep = dp * 0.75F;
                if (Math.abs(dp) < 0.4F) {
                    pitchStep = dp;
                }
            }
            player.setYRot(player.getYRot() + yawStep);
            player.setXRot(Clamp.clamp(player.getXRot() + pitchStep, -90.0F, 90.0F));
            player.setYHeadRot(player.getYRot());
        }
    }
}

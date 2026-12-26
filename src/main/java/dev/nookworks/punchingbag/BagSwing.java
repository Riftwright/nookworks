package dev.nookworks.punchingbag;

import net.minecraft.util.Mth;

/**
 * How a Punching Bag swings: how far it leans, in degrees, to the east and to the south. On its stand it is a spring, two
 * swings a second and soon still; on its chain a heavy thing, a swing in a second and a half and a good while till it
 * hangs still. Only drawn: the box it is struck in stays where it is. Each client works it out from the blows it is told.
 */
public final class BagSwing {
    /** What of a turn (in radians) a swing goes through in a tick, and what of its speed a tick leaves. */
    private static final float SPRING = 0.6F;
    private static final float SPRING_KEEPS = 0.86F;
    private static final float CHAIN = 0.21F;
    private static final float CHAIN_KEEPS = 0.965F;
    /** Never flat on the ground, nor up at the ceiling. */
    static final float FARTHEST = 38.0F;
    /** How far a blow of no damage (a snowball) and the lightest that hurts swing it out, and what the hardest adds to that. */
    private static final float NUDGE = 4.0F;
    private static final float SCRATCH = 9.0F;
    private static final float MORE = 22.0F;
    /** The lean it is held at by someone walking against it, for each block a tick they go: some 8 degrees at a walk. */
    private static final float SHOVE = 38.0F;

    private float x;
    private float z;
    private float oldX;
    private float oldZ;
    private float speedX;
    private float speedZ;

    /** Struck by {@code damage} in all, pushed {@code way} (in radians, from the east round by the south). */
    public void strike(float way, float damage, boolean hanging) {
        float lean = damage <= 0.0F ? NUDGE : SCRATCH + MORE * (1.0F - (float) Math.exp(-damage / 14.0F));
        float speed = lean * (hanging ? 0.75F * CHAIN : SPRING);
        this.speedX += Mth.cos(way) * speed;
        this.speedZ += Mth.sin(way) * speed;
    }

    /** Someone goes through it, {@code dx} and {@code dz} blocks this tick. */
    public void shove(double dx, double dz, boolean hanging) {
        float give = SHOVE * (hanging ? CHAIN * CHAIN : SPRING * SPRING);
        this.speedX += (float) Math.clamp(dx, -1.0, 1.0) * give;
        this.speedZ += (float) Math.clamp(dz, -1.0, 1.0) * give;
    }

    public void tick(boolean hanging) {
        float swing = hanging ? CHAIN : SPRING;
        float keeps = hanging ? CHAIN_KEEPS : SPRING_KEEPS;
        this.oldX = this.x;
        this.oldZ = this.z;
        this.speedX = (this.speedX - this.x * swing * swing) * keeps;
        this.speedZ = (this.speedZ - this.z * swing * swing) * keeps;
        this.x += this.speedX;
        this.z += this.speedZ;
        float lean = this.lean();
        if (lean > FARTHEST) {
            this.x *= FARTHEST / lean;
            this.z *= FARTHEST / lean;
            // what drives it on past there is spent: kept, blows without end held it there long after the last one
            float on = (this.speedX * this.x + this.speedZ * this.z) / (FARTHEST * FARTHEST);
            if (on > 0.0F) {
                this.speedX -= on * this.x;
                this.speedZ -= on * this.z;
            }
        }
    }

    /** How far it leans now, whichever way. */
    public float lean() {
        return Mth.sqrt(this.x * this.x + this.z * this.z);
    }

    public float x(float partialTick) {
        return Mth.lerp(partialTick, this.oldX, this.x);
    }

    public float z(float partialTick) {
        return Mth.lerp(partialTick, this.oldZ, this.z);
    }
}

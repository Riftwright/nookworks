package dev.nookworks.fluid;

import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.common.SoundActions;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.registries.DeferredHolder;

/**
 * One of our liquids: vegetable oil, biodiesel, methanol, wood vinegar, mercury, liquid experience. Since 26.4 a liquid
 * is one fluid, its flowing states included (vanilla's {@code level} and {@code source}), and what NeoForge kept on a
 * separate fluid type up to 26.3 (name, sounds, the push of its current, how a body moves in it) is the fluid's own.
 * <p>
 * Kept from being washed away. NeoForge's flowing fluid does as vanilla's water does: any other fluid falling onto it
 * takes its place - so water poured down onto a pool of mercury, or a mob farm's water stream falling onto its pool of
 * Liquid Experience, quietly did away with it, a bucket of mercury or fifty points of experience at a time.
 * <ul>
 * <li>A <em>heavy</em> fluid - mercury, thirteen times as heavy as water - is never replaced: what falls onto it lies
 * on top, as water would on mercury.
 * <li>The others keep their sources; their flowing edges still give way to what falls on them, as water's do.
 * </ul>
 * Waded through ({@link #move}): NeoForge 26.3 moved an entity in a modded fluid only by the fluid's own movement, and
 * the default did nothing - no water or lava movement either - so anyone who stepped into Vegetable Oil, Biodiesel,
 * Liquid Experience or Mercury stood frozen in it, not even falling (the user, 2026-11-04: 「植物油踏むと、全く動けなくな
 * る」); 26.4's default is water's movement at water's drag. Here they move as in water, the drag each fluid's own
 * ({@link Fluid#getDrag}): oil a little thicker than water, mercury as thick as lava and heavy enough that nobody swims
 * up through it. Which of them a body swims in, and a mob floats up in, is vanilla's tags {@code #minecraft:swimmable}
 * and {@code #minecraft:entity_floatable} (all but mercury, as NeoForge's {@code canSwim} had it up to 26.3).
 */
public class KeptFluid extends BaseFlowingFluid {
    private final boolean heavy;
    private final int slopeFindDistance;
    private final int dropOff;
    private final int tickDelay;
    private final double push;

    /**
     * {@code slopeFindDistance}, {@code dropOff} and {@code tickDelay}: how far it looks for a way down, how much it
     * loses a block and how many ticks it waits to spread (water's 4, 1 and 5); {@code push}: how hard its current pushes
     * a body (water's 0.014); {@code heavy}: never replaced by a fluid falling onto it, its flowing edges included.
     */
    public KeptFluid(Fluid.Properties properties, Supplier<? extends LiquidBlock> block, int slopeFindDistance, int dropOff,
            int tickDelay, double push, boolean heavy) {
        super(properties, block);
        this.slopeFindDistance = slopeFindDistance;
        this.dropOff = dropOff;
        this.tickDelay = tickDelay;
        this.push = push;
        this.heavy = heavy;
    }

    /**
     * What our liquids share, as NeoForge's fluid type and flowing fluid gave it them up to 26.3: named as their block
     * ({@code block.nookworks.<name>}), {@code bucket} filled and emptied with water's sounds, an explosion resistance of
     * 1, a fall slowed in them (half the fall distance kept each tick, as in lava; water's 0 would take it all), walked
     * through by mobs' paths (as every liquid but lava was), drowned in, pushing bodies and carrying no boat. Change what
     * differs on what this returns.
     */
    public static Fluid.Properties properties(String name, DeferredHolder<Item, ?> bucket, float drag) {
        return Fluid.Properties.of()
                .bucketItem(bucket.key())
                .soundEvent(SoundEvents.BUCKET_FILL)
                .sound(SoundActions.BUCKET_EMPTY, SoundEvents.BUCKET_EMPTY)
                .explosionResistance(1.0F)
                .drag(drag)
                .fallDistanceMultiplier(0.5F)
                .pathfindable()
                .descriptionId("block.nookworks." + name)
                .canDrown(true).canPushEntity(true).supportsBoating(false);
    }

    @Override
    protected int getSlopeFindDistance(LevelReader level) {
        return this.slopeFindDistance;
    }

    @Override
    protected int getDropOff(LevelReader level) {
        return this.dropOff;
    }

    @Override
    public int getTickDelay(LevelReader level) {
        return this.tickDelay;
    }

    @Override
    public double getFlowScale(Level level) {
        return this.push;
    }

    /** A source is never replaced; a flowing edge gives way as water's does, unless the fluid is heavy. */
    @Override
    protected boolean canBeReplacedWith(FluidState state, BlockGetter level, BlockPos pos, FluidState other, Direction direction) {
        return !this.heavy && !state.isSource() && super.canBeReplacedWith(state, level, pos, other, direction);
    }

    /**
     * Nothing: 26.4's {@code spreadTo} drops what the liquid flows over itself, and NeoForge's own fluids did so here as well
     * until 26.4.1.3, as they had to before 26.4. A string or a torch washed away came down twice (found by the random
     * scenes, 2026-12-22). To be taken out once the line's floor is 26.4.1.3.
     */
    @Override
    protected void beforeDestroyingBlock(LevelAccessor level, BlockPos pos, BlockState state) {}

    /** {@code drag}: what is left of the speed each tick ({@link Fluid#getDrag}), water's 0.8, lava's 0.5. */
    @Override
    public boolean move(LivingEntity entity, Vec3 input, double gravity) {
        boolean falling = entity.getDeltaMovement().y <= 0.0;
        double oldY = entity.getY();
        float speed = 0.02F * (float) entity.getAttributeValue(NeoForgeMod.SWIM_SPEED);
        entity.moveRelative(speed, input);
        entity.move(MoverType.SELF, entity.getDeltaMovement());
        Vec3 movement = entity.getDeltaMovement();
        if (entity.horizontalCollision && entity.onClimbable()) {
            movement = new Vec3(movement.x, 0.2, movement.z);
        }
        float drag = this.getDrag();
        movement = movement.multiply(drag, 0.8F, drag);
        entity.setDeltaMovement(entity.getFluidFallingAdjustedMovement(gravity, falling, movement));
        // up out of it onto a bank, as out of water
        Vec3 now = entity.getDeltaMovement();
        if (entity.horizontalCollision && entity.isFree(now.x, now.y + 0.6F - entity.getY() + oldY, now.z)) {
            entity.setDeltaMovement(now.x, 0.3F, now.z);
        }
        return true;
    }
}

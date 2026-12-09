package dev.nookworks.mobcapture;

import net.minecraft.core.BlockPos;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.gameevent.GameEvent;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.dispenser.DispenseBehavior;

/**
 * A dispenser lets a filled Mob Bottle's mob out in front of it, as it lets out a bucket's fish or a spawn egg's mob, and
 * keeps the empty bottle (the user, 2026-11-24: 「どちらもそのようにして下さい」, after the audit found it threw the bottle out
 * whole). The same rules as {@link MobBottleItem#letOut}: what could not have gone in does not come out, nor a monster
 * on Peaceful - then it stays in the bottle, with the dispenser's failing click. An empty bottle is thrown out, as before.
 */
public final class MobBottleDispensing {
    private MobBottleDispensing() {}

    /** The Mob Bottle's dispenser behaviour (data/nookworks/dispense_behavior/mob_bottle.json). */
    public static final class LetOut implements DispenseBehavior {
        public static final LetOut INSTANCE = new LetOut();
        public static final MapCodec<LetOut> MAP_CODEC = MapCodec.unit(INSTANCE);

        private LetOut() {}

        @Override
        public MapCodec<LetOut> codec() {
            return MAP_CODEC;
        }

        @Override
        public DispenseResult execute(BlockSource source, ItemStack dispensed) {
            if (MobBottleItem.captured(dispensed) == null) {
                return DispenseResult.failure(); // thrown out by the next behaviour, as any item
            }
            BlockPos front = source.pos().relative(source.state().getValue(DispenserBlock.FACING));
            // standing on what floor the block in front has (a carpet, a slab), and only with room there: a mob let out
            // into a wall or the ground suffocated in it (r23 self-review) - then it stays in the bottle
            var level = source.level();
            var shape = level.getBlockState(front).getCollisionShape(level, front);
            double floor = shape.isEmpty() || shape.max(net.minecraft.core.Direction.Axis.Y) > 0.5 ? 0.0
                    : shape.max(net.minecraft.core.Direction.Axis.Y);
            var at = new net.minecraft.world.phys.Vec3(front.getX() + 0.5, front.getY() + floor, front.getZ() + 0.5);
            if (MobBottleItem.letOut(level, dispensed, at, false, true) == null) {
                return DispenseResult.stoppingFailure(); // stays in the bottle, with the failing click
            }
            source.level().playSound(null, front, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 1.0F, 0.8F);
            source.level().gameEvent(null, GameEvent.ENTITY_PLACE, front);
            return DispenseBehavior.consumeWithRemainder(source, dispensed, MobBottleItem.emptied(dispensed));
        }
    }
}

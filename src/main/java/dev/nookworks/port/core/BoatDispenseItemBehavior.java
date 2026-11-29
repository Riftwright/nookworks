package dev.nookworks.port.core;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

/**
 * Stand-in for 26.3's {@code BoatDispenseItemBehavior}, which takes the boat's entity type: 1.21.1's takes a vanilla
 * {@code Boat.Type} and makes only vanilla's boat entities, so a Dawnwood Boat (an entity type of ours,
 * {@link ItemBoat} / {@link ItemChestBoat}) needs its own. Written to the behaviour of both: the boat is set down just
 * outside the dispenser's face, turned the way it faces, on the water in front (a block higher) or on the air in front
 * over water; with neither, the item is thrown out as any other. The stack's name and other entity data go onto the
 * boat as when a player sets one down, and the dispenser sounds as for vanilla's boats.
 */
public class BoatDispenseItemBehavior extends DefaultDispenseItemBehavior {
    private final DefaultDispenseItemBehavior plain = new DefaultDispenseItemBehavior();
    private final EntityType<? extends Boat> type;

    public BoatDispenseItemBehavior(EntityType<? extends Boat> type) {
        this.type = type;
    }

    @Override
    public ItemStack execute(BlockSource source, ItemStack dispensed) {
        Direction facing = source.state().getValue(DispenserBlock.FACING);
        ServerLevel level = source.level();
        BlockPos front = source.pos().relative(facing);
        Boat boat = this.type.create(level);
        double lift;
        if (floats(boat, level.getFluidState(front))) {
            lift = 1.0;
        } else if (level.getBlockState(front).isAir() && floats(boat, level.getFluidState(front.below()))) {
            lift = 0.0;
        } else {
            return this.plain.dispense(source, dispensed);
        }
        if (boat == null) {
            return dispensed;
        }
        Vec3 centre = source.center();
        double out = 0.5625 + this.type.getWidth() / 2.0;
        boat.setPos(centre.x() + facing.getStepX() * out, centre.y() + facing.getStepY() * 1.125F + lift,
                centre.z() + facing.getStepZ() * out);
        EntityType.<Boat>createDefaultStackConfig(level, dispensed, null).accept(boat);
        boat.setYRot(facing.toYRot());
        level.addFreshEntity(boat);
        dispensed.shrink(1);
        return dispensed;
    }

    private static boolean floats(Boat boat, FluidState fluid) {
        return boat != null ? boat.canBoatInFluid(fluid) : fluid.is(net.minecraft.tags.FluidTags.WATER);
    }

    @Override
    protected void playSound(BlockSource source) {
        source.level().levelEvent(1000, source.pos(), 0); // the dispenser's click, as for vanilla's boats
    }
}

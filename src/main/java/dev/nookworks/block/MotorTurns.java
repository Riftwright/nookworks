package dev.nookworks.block;

import dev.nookworks.Nookworks;
import dev.nookworks.feature.Permission;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * What a Motor can turn - a Drive Wheel, a hand machine, another mod's shaft ({@link MotorBlock#drives}) - set by a player
 * against a Motor whose shaft has nothing to turn brings the shaft round to itself, whichever face it was set on
 * ({@link MotorBlock#turnTo}). Only what is set against the Motor: a machine put down beside one is no word about it.
 */
@EventBusSubscriber(modid = Nookworks.MODID)
final class MotorTurns {
    private MotorTurns() {}

    /** Last of all, once nobody has taken the block back. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getPlacedAgainst().getBlock() instanceof MotorBlock) || !(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof Player player) || Permission.asking()) {
            return;
        }
        BlockPos at = event.getPos();
        BlockState placed = level.getBlockState(at);
        for (Direction side : Direction.values()) {
            BlockPos motor = at.relative(side.getOpposite());
            if (level.getBlockState(motor) == event.getPlacedAgainst() && MotorBlock.drives(level, at, placed, side)
                    && MotorBlock.wouldTurnTo(level, motor, side) && Permission.mayBreak(level, motor, player)) {
                MotorBlock.turnTo(level, motor, side);
                return;
            }
        }
    }
}

package dev.nookworks.ifworld;

import java.util.Map;
import java.util.WeakHashMap;

import org.jspecify.annotations.Nullable;

import dev.nookworks.feature.Permission;
import dev.nookworks.registry.ModSounds;
import dev.nookworks.registry.ModTravel;
import dev.nookworks.travel.DaemonTravel;
import dev.nookworks.travel.TravelLog;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;

/**
 * Stepping through an If Mirror. From home, into the If: in front of the If's mirror - set down on the first trip, near
 * where the player last was in the If, or, never seen there, at the same place as home (the If is the overworld's
 * double, so it lies where home would). From the If, home: in front of the home mirror, or with none standing, at the
 * player's respawn point. One arrives facing away from the glass.
 */
public final class IfTravel {
    /** Ticks after a trip before a mirror takes the same player again. */
    private static final int PAUSE = 20;
    private static final Map<ServerPlayer, Integer> LAST = new WeakHashMap<>();

    private IfTravel() {}

    public static void through(ServerPlayer player, ServerLevel from, BlockPos mirror) {
        MinecraftServer server = from.getServer();
        Integer last = LAST.get(player);
        if (last != null && server.getTickCount() - last < PAUSE) {
            return;
        }
        LAST.put(player, server.getTickCount());
        DimensionTransition transition = from.dimension().equals(IfWorld.KEY) ? home(player, server) : into(player, from, mirror, server);
        if (transition == null) {
            return;
        }
        // the teleport takes a rider off their mount, once no mod has refused the trip: a refused one leaves them riding (r15)
        from.playSound(null, mirror.above(), ModSounds.IF_MIRROR_PASS.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
        if (IfGates.passing(() -> dev.nookworks.port.core.Teleports.teleport(player, transition)) != null) {
            ServerLevel to = transition.newLevel();
            Vec3 at = transition.pos();
            to.playSound(null, BlockPos.containing(at), ModSounds.IF_MIRROR_PASS.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
            to.sendParticles(ParticleTypes.END_ROD, at.x, at.y + 1.0, at.z, 12, 0.3, 0.6, 0.3, 0.01);
            LAST.put(player, server.getTickCount());
            DaemonTravel.arrived(player); // a door's doorway just there does not take them straight on
        }
    }

    /** From home into the If. */
    private static @Nullable DimensionTransition into(ServerPlayer player, ServerLevel from, BlockPos mirror, MinecraftServer server) {
        if (IfWorld.get(server).resetPending()) {
            player.displayClientMessage(Component.translatable("message.nookworks.if.reset_pending"), true);
            return null; // it goes at the next start: nobody is let in to be left there
        }
        ServerLevel target = IfLevel.open(server);
        if (target == null) {
            player.displayClientMessage(Component.translatable("message.nookworks.if_mirror.throw"), true);
            return null;
        }
        BlockPos there = IfMirrors.standing(target);
        if (there == null) {
            // the If's first mirror is the trip's to set down; one taken up since is set down again from the traveller's pocket
            ItemStack carried = IfWorld.get(server).ifMirrorSetDown() && !player.hasInfiniteMaterials()
                    ? DaemonTravel.carried(player, ModTravel.IF_MIRROR_ITEM.get()) : null;
            if (carried != null && carried.isEmpty()) {
                player.displayClientMessage(Component.translatable("message.nookworks.if_mirror.taken_up"), true);
                return null;
            }
            BlockPos base = TravelLog.of(player).lastPos().get(IfWorld.KEY);
            boolean firstTime = base == null;
            if (firstTime) {
                double scale = DimensionType.getTeleportationScale(from.dimensionType(), target.dimensionType());
                BlockPos same = BlockPos.containing(mirror.getX() * scale, 0, mirror.getZ() * scale);
                target.getChunk(same); // its heights are read below
                base = same.atY(target.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, same.getX(), same.getZ()));
            }
            there = DaemonTravel.setDown(target, base, firstTime, IfTravel::place, player);
            if (there == null) {
                player.displayClientMessage(Component.translatable(DaemonTravel.lastRefused() ? "message.nookworks.if_mirror.claimed"
                        : "message.nookworks.if_mirror.no_room"), true);
                return null;
            }
            if (carried != null) {
                carried.shrink(1);
            }
            IfMirrors.placed(target, there);
            clearRound(target, there, player);
        }
        DimensionTransition arrival = arriveAt(target, there, player);
        if (arrival == null) {
            player.displayClientMessage(Component.translatable("message.nookworks.if_mirror.blocked"), true);
        }
        return arrival;
    }

    /** From the If, home: to the home mirror, or the respawn point. */
    private static DimensionTransition home(ServerPlayer player, MinecraftServer server) {
        GlobalPos home = IfWorld.get(server).homeMirror();
        ServerLevel level = home == null ? null : server.getLevel(home.dimension());
        BlockPos there = level == null ? null : IfMirrors.standing(level);
        if (level == null || there == null) {
            player.displayClientMessage(Component.translatable("message.nookworks.if_mirror.no_home"), true);
            return respawn(player);
        }
        DimensionTransition arrival = arriveAt(level, there, player);
        if (arrival == null) {
            player.displayClientMessage(Component.translatable("message.nookworks.if_mirror.blocked_home"), true);
            return respawn(player); // walled in at home: out of the If all the same
        }
        return arrival;
    }

    /**
     * Whether another mod keeps {@code player} from going home out of the If now (Nook of the Dead, until its town is saved):
     * asked as the trip itself asks, and nobody goes. One that refuses says so to the player itself.
     */
    static boolean homeShut(ServerPlayer player) {
        GlobalPos home = IfWorld.get(player.level().getServer()).homeMirror();
        return IfGates.passing(() -> !CommonHooks.onTravelToDimension(player, home == null ? Level.OVERWORLD : home.dimension()));
    }

    /** The player's respawn point - or the world's spawn when that is in the If (a bed there): home is out of it. */
    public static DimensionTransition respawn(ServerPlayer player) {
        DimensionTransition respawn = player.findRespawnPositionAndUseSpawnBlock(false, DimensionTransition.DO_NOTHING);
        return respawn.newLevel().dimension().equals(IfWorld.KEY) ? new DimensionTransition(player.server.overworld(), player, DimensionTransition.DO_NOTHING) : respawn;
    }

    /** {@code player} to their respawn point (see {@link #respawn}), as one logging back into an If reset since is. */
    static void toRespawn(ServerPlayer player) {
        DimensionTransition transition = respawn(player);
        IfGates.passing(() -> dev.nookworks.port.core.Teleports.teleport(player, transition));
    }

    /**
     * In front of the mirror at {@code mirror}, facing away from the glass - or behind it, or the nearest room near it when
     * something has been built round it since, or on a {@link DaemonTravel#foothold} laid there; null with none.
     */
    private static @Nullable DimensionTransition arriveAt(ServerLevel level, BlockPos mirror, ServerPlayer traveller) {
        Direction out = level.getBlockState(mirror).getValue(IfMirrorBlock.FACING);
        BlockPos stand = DaemonTravel.standingRoom(level, mirror, out);
        if (stand == null) {
            stand = DaemonTravel.foothold(level, mirror, out, traveller);
        }
        if (stand == null) {
            return null;
        }
        Direction facing = stand.equals(mirror.relative(out.getOpposite())) ? out.getOpposite() : out;
        return new DimensionTransition(level, Vec3.atBottomCenterOf(stand), Vec3.ZERO, facing.toYRot(), 0.0F, DimensionTransition.DO_NOTHING);
    }

    /**
     * The grass round a mirror the trip has just set down at {@code mirror}, where one is about to stand and a step round that,
     * cleared away: come out in tall grass, a traveller could not see the way home beside them, and their clicks on it struck the
     * grass they stood in (played from nothing, 2026-12-14). Only plants that anything may be set down over; not where a claim says no.
     */
    public static void clearRound(ServerLevel level, BlockPos mirror, ServerPlayer player) {
        Direction out = level.getBlockState(mirror).getValue(IfMirrorBlock.FACING);
        Direction along = out.getClockWise();
        for (BlockPos cell : BlockPos.betweenClosed(mirror.relative(out, 2).relative(along), mirror.relative(along.getOpposite()).above())) {
            BlockState state = level.getBlockState(cell);
            if (state.is(BlockTags.REPLACEABLE_BY_TREES) && state.canBeReplaced() && state.getFluidState().isEmpty()
                    && state.getCollisionShape(level, cell).isEmpty() && Permission.mayPlace(level, cell.immutable(), Direction.UP, player)) {
                level.setBlock(cell, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
            }
        }
    }

    /** The If's mirror, its glass towards {@code out}. */
    private static void place(ServerLevel level, BlockPos pos, Direction out) {
        BlockState lower = ModTravel.IF_MIRROR.get().defaultBlockState().setValue(IfMirrorBlock.FACING, out)
                .setValue(IfMirrorBlock.HALF, DoubleBlockHalf.LOWER);
        DaemonTravel.setTwoHigh(level, pos, lower, lower.setValue(IfMirrorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    /** For a test or an add-on (Nook of the Dead): {@code player} home from the If now, past the pause. */
    public static void sendHome(ServerPlayer player) {
        wentHome(player);
    }

    /**
     * {@link #sendHome}, and whether they went: another mod may keep them in (Nook of the Dead, until its town is saved), and
     * says so to them itself. A method of its own, since to an add-on built already one that answers is another one.
     */
    public static boolean wentHome(ServerPlayer player) {
        LAST.remove(player);
        DimensionTransition transition = home(player, player.level().getServer());
        if (IfGates.passing(() -> dev.nookworks.port.core.Teleports.teleport(player, transition)) == null) {
            return false;
        }
        DaemonTravel.arrived(player);
        return true;
    }
}

package dev.nookworks.machine;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.NookworksConfig;
import dev.nookworks.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.gameevent.GameEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * A machine's stop heard (the user, 2026-11-10, of the sound session's survey: 「できそうなことはぜんぶやっていいよ」 - the
 * lamp showed a machine stopped, and nothing was heard): once a machine that was running has stood {@link #SETTLE} ticks
 * stopped for a reason to see to ({@link MachineStatus#alerts}), it gives {@code block.machine.stop} once, and not again
 * for {@link #COOLDOWN} ticks; when a line stops all at once, one cue in a place says it (none within {@link #NEAR} blocks
 * and two seconds of another). Each player may turn the cue off (a client setting). And with the server's setting on - off
 * by default, as it would call the Warden - a machine at work makes a vibration every {@link #VIBRATION_EVERY} ticks, for
 * sculk sensors.
 * <p>
 * Every machine built on {@link MachineBlockEntity}, ours and an add-on's, is watched from its onLoad, a
 * {@link MachineInfo} or not (an add-on's machine with a screen of its own: nookTechnology's, whose stops went unheard
 * and rang no bell - its review r1); a {@link MachineInfo} on some other base calls {@link #track} from its own. Their
 * status is read as {@link #statusOf} says. They are looked at from the level's tick every {@link #LOOK_EVERY} ticks:
 * nothing is added to a machine's own tick.
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public final class MachineAlerts {
    /** How long a machine stands stopped before the cue: a stall that clears itself at once is none. */
    public static final int SETTLE = 40;
    /** The least time between two cues of one machine. */
    public static final int COOLDOWN = 600;
    /** No cue within this many blocks of one given in the last {@link #SETTLE} ticks. */
    public static final int NEAR = 8;
    /**
     * How long a machine waiting on its line ({@link MachineStatus#waits}) stands with nothing done before the cue: longer
     * than any machine's one job, so a line that flows, however slowly, is never one (the user, 2026-12-18). Lengthened
     * with the machines' work time where that is set slower.
     */
    public static final int WAIT = 600;
    /** A game time long before any: "never", for a machine's last job. */
    public static final long NEVER = Long.MIN_VALUE / 4;
    public static final int VIBRATION_EVERY = 40;
    public static final int LOOK_EVERY = 10;
    private static final Map<Level, Map<BlockEntity, Watch>> WATCHED = new WeakHashMap<>();
    private static final Map<Level, Deque<Cue>> RECENT = new WeakHashMap<>();

    private record Cue(BlockPos pos, long at) {}

    /** What one machine has been doing, as far as the cue needs it. */
    public static final class Watch {
        boolean ran;
        long stoppedAt = -1;
        /** When it stopped for a reason that does not wait on its line; -1 while it waits: that stop is no part of this one. */
        long pressingAt = -1;
        long cuedAt = Long.MIN_VALUE / 2;
        long lastJob = NEVER;

        /** That the machine finished a job at {@code time}, game time. Public for tests. */
        public void jobDone(long time) {
            this.lastJob = time;
        }
    }

    private MachineAlerts() {}

    /**
     * A block that is no machine with a screen, yet stops for a reason to see to as one does: the Electric Stove out of
     * power under a pot (the sound audit, 2026-11-14: its ring went dark in silence, and a Machine Bell beside it
     * never rang). It says what it is doing in a machine's words, and calls {@link #track} from its onLoad.
     */
    public interface Alerting {
        MachineStatus alertStatus();
    }

    /**
     * A machine whose plain blocks stand over it, one on another - the Vacuum Distiller's Distillation Columns and Condenser:
     * a Machine Bell beside one of them rings for it (the user, 2026-12-14), where it watched a block with nothing to say.
     * An add-on's tower of the same blocks says so too.
     */
    public interface Tower {
        /** How many blocks over it are its own while its tower stands whole. */
        int blocksOver();

        /** Whether its tower stands whole. */
        boolean towerStands();
    }

    /** The tallest {@link Tower} looked for. */
    private static final int TOWER = 8;

    /**
     * The machine that stands at {@code pos}, or whose part does: its block entity there, or the {@link Tower} under a plain
     * block of one; null for none.
     */
    public static @Nullable BlockEntity at(Level level, BlockPos pos) {
        BlockEntity here = level.getBlockEntity(pos);
        if (here != null || level.getBlockState(pos).isAir()) {
            return isMachine(here) ? here : null;
        }
        for (int down = 1; down <= TOWER; down++) {
            BlockPos under = pos.below(down);
            if (level.getBlockEntity(under) instanceof BlockEntity machine) {
                return machine instanceof Tower tower && down <= tower.blocksOver() && tower.towerStands() ? machine : null;
            }
            if (level.getBlockState(under).isAir()) {
                return null;
            }
        }
        return null;
    }

    /**
     * Whether {@code entity} is a machine whose stop is heard and rung for: a {@link MachineInfo}, or any block entity
     * built on {@link MachineBlockEntity}. The Machine Bell gives such a block no signal.
     */
    public static boolean isMachine(@Nullable BlockEntity entity) {
        entity = whole(entity);
        return entity instanceof MachineInfo || entity instanceof MachineBlockEntity || entity instanceof Alerting;
    }

    /**
     * The machine {@code entity} is, or is a part of: for a block of a machine whose body stands at another place (a
     * Recycler's intake, {@link MachineIO.Part}), the body's block entity. A Machine Bell set on a Recycler's intake - the
     * half at eye level - watched a block that was no machine, and never rang (the bug hunt of 2026-12-10). A lone part
     * (set by a command) is no machine, nor the one that happens to stand where its body would.
     */
    private static @Nullable BlockEntity whole(@Nullable BlockEntity entity) {
        if (entity == null || entity.getLevel() == null || !(entity.getBlockState().getBlock() instanceof MachineIO.Part part)) {
            return entity;
        }
        BlockPos body = part.body(entity.getBlockState(), entity.getBlockPos());
        if (body.equals(entity.getBlockPos())) {
            return entity;
        }
        Level level = entity.getLevel();
        return level.isLoaded(body) && level.getBlockState(body).is(entity.getBlockState().getBlock()) ? level.getBlockEntity(body) : null;
    }

    /**
     * What {@code entity} says it is doing, as its screen says it: a {@link MachineInfo}'s {@code guiStatus()}, or a
     * {@link MachineBlockEntity}'s (which an add-on's machine with its own screen overrides); null for anything else.
     */
    public static @Nullable MachineStatus statusOf(@Nullable BlockEntity entity) {
        entity = whole(entity);
        if (entity instanceof MachineInfo info) {
            return info.guiStatus();
        }
        if (entity instanceof Alerting alerting) {
            return alerting.alertStatus();
        }
        return entity instanceof MachineBlockEntity machine ? machine.guiStatus() : null;
    }

    /**
     * Whether {@code entity} is a machine stopped for a reason to see to: its status alerts
     * ({@link MachineBlockEntity#alerts}, which a machine may narrow; else {@link MachineStatus#alerts}).
     */
    public static boolean stopped(@Nullable BlockEntity entity) {
        entity = whole(entity);
        MachineStatus status = statusOf(entity);
        return status != null && alerts(entity, status);
    }

    private static boolean alerts(@Nullable BlockEntity entity, MachineStatus status) {
        return entity instanceof MachineBlockEntity machine ? machine.alerts(status) : status.alerts();
    }

    /**
     * How long a machine stopped like this stands before its cue, and before a Machine Bell beside it rings: two seconds,
     * or - waiting on its line - {@link #WAIT} with nothing done.
     */
    public static int settle(MachineStatus status) {
        return status.waits() ? Math.max(WAIT, MachineTuning.time(WAIT)) : SETTLE;
    }

    /** When {@code entity} last finished a job, by game time; {@link #NEVER} for one that does not say. */
    public static long lastJob(@Nullable BlockEntity entity) {
        return whole(entity) instanceof MachineBlockEntity machine ? machine.lastJobAt() : NEVER;
    }

    /**
     * Whether {@code entity}, seen stopped from {@code seen} on, has stood so long enough at {@code now} to be rung for: a
     * stop to see to ({@link #stopped}) {@link #settle} ticks since it was seen stopped - or, waiting on its line, since its
     * last job if that was later (a machine that runs only a moment between its waits may be seen stopped at every look).
     */
    public static boolean stood(@Nullable BlockEntity entity, long seen, long now) {
        entity = whole(entity);
        MachineStatus status = statusOf(entity);
        if (status == null || !alerts(entity, status)) {
            return false;
        }
        return now - from(status, seen, lastJob(entity)) >= settle(status);
    }

    /** When a stop like {@code status}, seen from {@code seen}, counts from. */
    private static long from(MachineStatus status, long seen, long lastJob) {
        return status.waits() ? Math.max(seen, lastJob) : seen;
    }

    /** Watches {@code machine} ({@link #isMachine}) on the server: from its block entity's onLoad. */
    public static void track(BlockEntity machine) {
        if (isMachine(machine) && machine.getLevel() instanceof ServerLevel level) {
            WATCHED.computeIfAbsent(level, l -> new WeakHashMap<>()).putIfAbsent(machine, new Watch());
        }
    }

    /** Whether {@code machine} is watched. Public for tests. */
    public static boolean watched(BlockEntity machine) {
        Map<BlockEntity, Watch> watched = machine.getLevel() == null ? null : WATCHED.get(machine.getLevel());
        return watched != null && watched.containsKey(machine);
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime() % LOOK_EVERY != 0) {
            return;
        }
        Map<BlockEntity, Watch> watched = WATCHED.get(level);
        if (watched == null || watched.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        boolean vibrations = NookworksConfig.SPEC.isLoaded() && NookworksConfig.MACHINE_VIBRATIONS.get();
        for (Iterator<Map.Entry<BlockEntity, Watch>> it = watched.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<BlockEntity, Watch> entry = it.next();
            BlockEntity machine = entry.getKey();
            if (machine.isRemoved() || machine.getLevel() != level) {
                it.remove();
            } else if (level.isLoaded(machine.getBlockPos()) && statusOf(machine) instanceof MachineStatus status) {
                entry.getValue().lastJob = lastJob(machine);
                look(level, machine.getBlockPos(), status, alerts(machine, status), entry.getValue(), now, vibrations);
            }
        }
    }

    /**
     * One look at a machine at {@code pos} whose status is {@code status} at game time {@code now}: whether it gave its
     * cue. Public for tests.
     */
    public static boolean look(ServerLevel level, BlockPos pos, MachineStatus status, Watch watch, long now, boolean vibrations) {
        return look(level, pos, status, status.alerts(), watch, now, vibrations);
    }

    /** As above, {@code alerts} saying whether the status is a stop to see to for this machine. */
    static boolean look(ServerLevel level, BlockPos pos, MachineStatus status, boolean alerts, Watch watch, long now, boolean vibrations) {
        if (status == MachineStatus.RUNNING) {
            watch.ran = true;
            watch.stoppedAt = -1;
            watch.pressingAt = -1;
            if (vibrations && now % VIBRATION_EVERY == 0) {
                level.gameEvent(GameEvent.BLOCK_ACTIVATE, pos, GameEvent.Context.of(level.getBlockState(pos)));
            }
            return false;
        }
        if (!alerts) { // idle, held by redstone, full: as meant, nothing to see to
            watch.ran = false;
            watch.stoppedAt = -1;
            watch.pressingAt = -1;
            return false;
        }
        if (!watch.ran) {
            return false; // it was not running: a machine set down short of something says so on its screen
        }
        if (watch.stoppedAt < 0) {
            watch.stoppedAt = now;
        }
        if (status.waits()) {
            watch.pressingAt = -1;
        } else if (watch.pressingAt < 0) {
            watch.pressingAt = now;
        }
        if (now - from(status, status.waits() ? watch.stoppedAt : watch.pressingAt, watch.lastJob) < settle(status)) {
            return false;
        }
        watch.ran = false;
        watch.stoppedAt = -1;
        watch.pressingAt = -1;
        if (now - watch.cuedAt < COOLDOWN || heardNear(level, pos, now)) {
            return false;
        }
        watch.cuedAt = now;
        level.playSound(null, pos, ModSounds.MACHINE_STOP.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
        return true;
    }

    /** Whether a cue was given near {@code pos} lately; if not, this one is noted. */
    private static boolean heardNear(ServerLevel level, BlockPos pos, long now) {
        Deque<Cue> recent = RECENT.computeIfAbsent(level, l -> new ArrayDeque<>());
        while (!recent.isEmpty() && now - recent.peekFirst().at() > SETTLE) {
            recent.pollFirst();
        }
        for (Cue cue : recent) {
            if (cue.pos().closerThan(pos, NEAR)) {
                return true;
            }
        }
        recent.addLast(new Cue(pos.immutable(), now));
        return false;
    }

    /** Forgets the cues lately given, for tests. */
    public static void forgetRecent() {
        RECENT.clear();
    }
}

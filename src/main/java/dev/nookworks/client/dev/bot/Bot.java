package dev.nookworks.client.dev.bot;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.NookworksConfig;
import dev.nookworks.dev.bot.BotRules;
import dev.nookworks.dev.bot.HandsWatch;
import dev.nookworks.dev.bot.path.Abilities;
import dev.nookworks.dev.bot.path.Goal;
import dev.nookworks.feature.Elevators;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.Tags;

/**
 * DEVELOPMENT ONLY: the agent client's player as a player of its own - the agent's Mineflayer, inside the real game, so
 * it plays in a Nookworks world beside a person, and is filmed as it does. Active only in the agentClient run (the same
 * switch as {@code AgentInput}, which hands it its commands); inert in normal play and in the released mod.
 * <p>
 * Commands are queued and done one after another ({@code bot now ...} drops the queue first; a job that fails drops
 * those queued after it). Each sends an event when it
 * ends ({@code bot_events.txt}, one JSON object a line: task done or failed and why, chat, hurt, death, replans), and
 * {@code bot_state.json} says where it is and what it holds and sees, twice a second.
 * <pre>
 *   bot goto X Y Z [R]           walk there (within R)          bot goto X Z | X ~ Z [R] (any height there)
 *   bot goto player NAME [R]     to a player                    bot goto block ID [RADIUS] (the nearest of a kind)
 *   bot companion NAME|off       play beside a player: near them between jobs, defending them (armed)
 *   bot home X Y Z|off [FILE OX OY OZ]..  where it heads back to at dusk, and spends the night (in at night, the door
 *                                shut, in bed); with plans (build files, offset), the house kept to them by the chores:
 *                                mended, a bed set in it, the yard lit
 *   bot pen X Y Z|off            a 3x3 pen by home (its middle): built, animals fetched to it, bred, some eaten
 *   bot store X Y Z|off          the chest its chores empty a full bag into (bot set chores on: a full bag stored,
 *                                a missing pickaxe/sword/axe made, raw food cooked or a field picked when hungry)
 *   bot follow NAME [DIST]       keep near a player until stopped   bot come NAME: to them, once
 *   bot flee [DIST]              get away from the nearest hostile mob
 *   bot mine ID[,ID..] [N] [R]   mine N blocks of these kinds within R (block ids or #tags), picking up the drops
 *   bot collect [R] [ID]         pick up the items lying near
 *   bot place ID[STATE] X Y Z    set a block down (its state - facing, half - as asked, the click worked out to get it)
 *   bot build FILE [OX OY OZ]    set down every block of a file ("x y z block[state]" a line), offset by O
 *   bot cleanup                  break the blocks it set down to get about (bridges, pillars)
 *   bot stairdown Y [DIR]        dig a stair 3 wide, 3 high down to Y with its best hammer (one made if none), a step at a
 *                                time, lava and water looked for first (turns aside, or stops); a torch every 8 steps
 *   bot tunnel DIR [LEN]         a level tunnel 3x3, LEN (32) long, the same way; ores in the walls mined, vein and all
 *   bot ways [clear [NAME]]      the stairs and tunnels it dug (kept; trips up and down go by them)
 *   bot excavate X1 Y1 Z1 X2 Y2 Z2 [FORWARD SIDE]  a hall dug out of the box, top down, for hours (HallTasks): lanes 3x3
 *                                with its best hammer, water/lava/holes round it filled, torches every 12, hammers and
 *                                torches made, junk thrown; kept in bot_hall/ | excavate resume | excavate plan BOX
 *   bot protect X1 Z1 X2 Z2|list|clear  places no hall may come within 16 of (the base)
 *   bot till X Y Z [R] [dry]     hoe the grass and dirt within R (4) - only where water is within 4, unless dry
 *   bot plant ID X Y Z [R]       seeds on the bare farmland within R | bot harvest [R]: ripe crops picked, set again
 *   bot useon ID X Y Z           use an item on a block once (flint and steel, bone meal, a bucket)
 *   bot explore [DIST] [STEP] [stay]  a widening spiral out to DIST (96), corners every STEP (24), on the surface,
 *                                noting villages, lava, animals (event poi, explore_notes.txt); back to the start after
 *   bot findmob ID [R]           the mobs of a kind within R (48), nearest first (event findmob)
 *   bot fish [N|TICKS]           fish from a bank within 16: N (up to 100) catches, or for TICKS (a rod made if none)
 *   bot craft ID [N]             craft N (the recipe book's recipes; a crafting table found or set down when needed)
 *   bot smelt ID [N] [FUEL]      smelt N of the input in a furnace found or set down nearby
 *   bot eat | bot equip          eat the best food | put on the best armour
 *   bot attack [hostile|ID|NAME] fight the nearest such mob until it dies
 *   bot sleep                    sleep in the nearest bed
 *   bot deposit X Y Z [ID|all]   put items in the container there | bot withdraw X Y Z ID [N]
 *   bot drop ID [N|all]          throw items | bot hold ID        take an item into the hand
 *   bot give NAME [ID|all] [N]   walk up to a player and throw them items (all: but tools, weapons, armour)
 *   bot look X Y Z | bot lookat NAME | bot say TEXT | bot chat TEXT (at once, not queued) | bot wait TICKS
 *   bot stop | bot pause | bot resume | bot respawn | bot state | bot scan [R] | bot find ID [R] | bot path X Y Z
 *   bot set KEY VALUE            break none|natural|any, place, parkour, sprint, reflexes, defend, eat, cleanup on|off,
 *                                onfail drop|go, dusk on|off, chores on|off, nightout on|off, food N, turn N,
 *                                hands auto|human|script (auto, the default: the model's hands while
 *                                tools/vision/motion_live.py answers, the walker's own otherwise), handsync on|off
 *                                (the human hands wait for the model's answer), stepface on|off (up and down a
 *                                step with the keys toward it, no side key alone or back key, one jump in line;
 *                                off: as before A6, to compare), stepline on|off (on steps the view on the way's
 *                                line, a step turned to only as it begins; off: A6's first rules), diagup on|off
 *                                (a step up taken diagonally across a hillside's corner)
 *   bot guard | bot farm | bot stock   the home's upkeep, the field and pen, the larder: now, as a job
 * </pre>
 */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class Bot {
    static final boolean ENABLED = Boolean.getBoolean("nookworks.agentInput");

    /** How the walker may play. */
    static final class Settings {
        /** Cells the planner is told are rock (bot set ghost): a wrong rule on purpose, to test the eyes. */
        final java.util.Set<BlockPos> ghost = new java.util.HashSet<>();
        String breaking = "natural";
        boolean place = true;
        boolean parkour = true;
        boolean sprint = true;
        boolean reflexes = true;
        boolean defend = true;
        boolean eat = true;
        boolean cleanup = false;
        /** A job that fails drops the jobs queued after it (they were planned on it going well: a "say" that it went
         *  well, beside the user on 2026-10-21, went out after the jobs it spoke of had failed). Off: they go on. */
        boolean dropOnFail = true;
        /** The player it plays beside (bot companion NAME): kept near between jobs, and defended. */
        @Nullable String companion;
        /** Home (bot home X Y Z): where it heads at dusk from a job far off; the companion when none is set. */
        @Nullable BlockPos home;
        /** At dusk, a job far from home is broken off for the way back (event "dusk"). */
        boolean dusk = true;
        /** Between jobs, the daily round (bot set chores on): a full bag into the store, tools made, food found. */
        boolean chores = false;
        /** The chest it empties its bag into (bot store X Y Z). */
        @Nullable BlockPos store;
        /** At night with a home it stays in (jobs wait for morning, fights are fought from inside); on: it may go out. */
        boolean nightOut = false;
        /** Killed while digging a hall: respawned, back to where it fell for its things, and on with the hall (bot set
         *  comeback on; for the night's dig alone, 2026-11-21). */
        boolean comeback = false;
        /** The hall's dig leaves water and lava be: a step with either in or beside it is passed over, and nothing next
         *  to them is broken (bot set dry on; the user, 2026-11-21: 「水が出てきてるところは避けて、掘れるところだけ」). */
        boolean dry = false;
        /** What the hall's dig never throws away (bot set keep ID,ID | none): the dirt and gravel the user sifts
         *  (「ふるい機作ったから、砂利や土はちゃんと拾ってチェストに入れてね」, 2026-11-22); with the rest of what it keeps,
         *  it goes to the store chest when the bag fills. */
        final java.util.Set<Item> keep = new java.util.HashSet<>();
        /** Whether a supply trip may go up to the house (bot set uptrips off: never - the user, 2026-11-22: 「食べ物足りなく
         *  なっていちいち上に上がるのやめさせて」; the food is in the chests below). */
        boolean upTrips = true;
        /** Whether the hall's dig throws its dug-up stone away when the bag fills (bot set throw on). Off: a full bag
         *  leaves the stone lying where it falls (the user, 2026-11-22: 「インベントリがいっぱいなら丸石は拾わずに放置して
         *  おけばいいから。拾ってその場で捨てるなら意味ないでしょ」). */
        boolean throwJunk = false;
        /** Meals (cooked food) the chores keep in the bag. */
        int foodStock = BotRules.FOOD_STOCK;
        /** The middle of the pen by home (bot pen X Y Z). */
        @Nullable BlockPos pen;
        /** Whose hands walk the walker's steps and do its jobs (bot set hands auto|human|script): the human motion
         *  model's (tools/vision/motion_live.py, HumanHands) or the walker's own rules. By default (auto, stage E,
         *  2026-12-07) the model's while it answers, the walker's otherwise (HandsWatch). */
        HandsWatch.Mode hands = HandsWatch.Mode.AUTO;
    }

    /** Between jobs: near the companion (a few blocks off, looking at them when close). Not a job of its own: not
     *  counted as busy, and set aside the moment a job comes. */
    static final class Companion implements Task {
        private final MoveTasks.Follow follow;

        Companion(String name) {
            this.follow = new MoveTasks.Follow(name, 4.0);
        }

        @Override
        public String describe() {
            return "keeping " + settings.companion + " company";
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            var friend = MoveTasks.player(mc, settings.companion);
            if (HomeTasks.leashed(mc) && (friend == null || !HomeTasks.inside(mc, friend.blockPosition()))) {
                // in for the night: not out of the door after them (they are told instead, watchFriendAtNight)
                walker.stop(mc);
                if (friend != null && friend.distanceTo(mc.player) < 16) {
                    c.lookAt(mc.player, friend.getEyePosition());
                }
                return Result.RUNNING;
            }
            this.follow.tick(mc, c);
            return Result.RUNNING;
        }

        @Override
        public void cancel(Minecraft mc) {
            this.follow.cancel(mc);
        }
    }

    static final Settings settings = new Settings();
    static final Controls controls = new Controls();
    static final Walker walker = new Walker();
    private static final Deque<Task> queue = new ArrayDeque<>();
    private static @Nullable Task current;

    /** For the vision stream's frames: the task under way, the walker's state and its step. */
    public static String[] visionStatus() {
        var step = walker.current();
        return new String[] {current == null ? "" : current.describe(), walker.state().name(), step == null ? "" : step.toString()};
    }
    private static boolean paused;
    private static @Nullable String lastFailure;
    /** Tasks the reflexes put in (a fight, eating, running): their failing drops nothing queued. */
    private static final java.util.Set<Task> reflexTasks = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    /** When backing off last failed (cornered): it may fight then, hurt or not. */
    private static long fleeFailedAt = -1000;
    /** The day (game time / 24000) whose dusk has been seen to. */
    private static long duskDay = -1;
    /** When eating last failed: not tried again at once. */
    private static long eatFailedAt = -1000;
    private static long tick;

    static long tick() {
        return tick;
    }
    private static float lastHealth = -1;
    private static boolean toldDeath;
    private static boolean wasCrouching;
    private static int crouches;
    /** The way being recorded as it walks (bot ways record NAME), and the cell last put in it. */
    private static @Nullable String recording;
    private static @Nullable BlockPos recordedAt;

    private static void recordWay(Minecraft mc, LocalPlayer player) {
        BlockPos feet = Walker.feetCell(player);
        if (!feet.equals(recordedAt) && !player.isDeadOrDying()) {
            WayBook.ways(mc).append(recording, feet);
            recordedAt = feet;
        }
    }
    /** The player last seen (a new one on joining, and on each respawn), and whether it has been alive. */
    private static @Nullable LocalPlayer seenPlayer;
    private static boolean aliveSeen;
    /** The water bucket landing under way: 0 none, 1 falling with the bucket aimed down, 2 landed, picking the water up. */
    private static int mlg;
    private static @Nullable BlockPos mlgWater;

    private Bot() {}

    // ---- the tick

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        if (!ENABLED) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        tick++;
        if (recording != null) {
            recordWay(mc, player);
            if (tick % 40 == 0) {
                WayBook.save(mc);
            }
        }
        watchHealth(player);
        watchPickaxe(player);
        comeBack(mc, player);
        watchCompanion(mc);
        if (tick % 20 == 0) {
            watchFriendAtNight(mc);
        }
        if (!paused) {
            watchDusk(mc, player);
            if (tick % 20 == 0) {
                watchNight(mc, player);
            }
            if (tick % 100 == 0) {
                watchChores(mc, player);
            }
            if (tick % 10 == 0) {
                watchTools(mc, player);
            }
            if (tick % 20 == 7) {
                watchFood(mc, player);
            }
            if (tick % 100 == 53) {
                watchLeftovers(mc, player);
            }
        }
        visionTick(mc);
        HumanHands.watch(mc, player);
        boolean active = current != null || !queue.isEmpty() || mlg != 0;
        boolean screenOpen = mc.gui.screen() != null;
        if (!paused) {
            if (!screenOpen) {
                reflexes(mc);
            }
            if (!screenOpen || inScreen(current)) {
                runTasks(mc);
                strayScreen = 0;
            } else {
                controls.stopMoving();
                // a container opened by a stray click (the use key on a chest in view) holds up every job that does
                // not work in screens: shut after a second
                if (current != null && !(current instanceof Companion)
                        && mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> && ++strayScreen > 20) {
                    event("reflex", "shut a stray " + mc.gui.screen().getClass().getSimpleName());
                    mc.player.closeContainer();
                    strayScreen = 0;
                }
            }
        }
        active = active || current != null;
        if (mlg != 0) {
            mlgTick(mc);
        }
        if (active && !paused) {
            keepOffElevator(player);
        }
        controls.apply(mc, active && !paused);
        // crouches begun, counted (bot_state "crouches"): a check that the walk does not flicker into a crouch a cell at a
        // time, as it did from a third person (2026-11-22)
        boolean crouching = player.isCrouching();
        if (crouching && !wasCrouching) {
            crouches++;
        }
        wasCrouching = crouching;
        if (tick % 10 == 0) {
            writeState(mc);
        }
    }

    /** No jump, and no crouch begun, on an elevator (Nookworks') but to ride it: a fight's hop, a crouch by an edge or a nudge out
     *  of a corner there took the body to another floor. */
    private static void keepOffElevator(LocalPlayer player) {
        boolean crouch = controls.sneak && !player.isShiftKeyDown();
        if (controls.riding || !controls.jump && !crouch) {
            return;
        }
        BlockPos on = Elevators.standingOn(player);
        if (on == null) {
            return;
        }
        int range = NookworksConfig.ELEVATOR_RANGE.getAsInt();
        if (controls.jump && Elevators.findDestination(player.level(), on, true, range) != null) {
            controls.jump = false;
        }
        if (crouch && Elevators.findDestination(player.level(), on, false, range) != null) {
            controls.sneak = false;
        }
    }

    private static void runTasks(Minecraft mc) {
        // keeping a companion company is what it does between jobs: any job asked for comes first
        if (current instanceof Companion && !queue.isEmpty()) {
            current.cancel(mc);
            current = null;
        }
        if (current == null) {
            current = holdForMorning(mc) ? null : queue.pollFirst();
            if (current == null && settings.companion != null) {
                current = new Companion(settings.companion);
            }
            if (current == null) {
                controls.stopMoving();
                controls.stopTurning();
                return;
            }
            if (!(current instanceof Companion)) {
                event("start", current.describe());
            }
        }
        controls.stopMoving();
        Task task = current;
        Task.Result result;
        try {
            result = task.tick(mc, controls);
            if (task instanceof Later && current != task && current != null) {
                task = current; // made: the job itself from here on (its result is its own)
            }
        } catch (RuntimeException e) {
            Nookworks.LOGGER.warn("[bot] {} failed", task.describe(), e);
            fail(e.toString());
            result = Task.Result.FAILED;
        }
        if (result != Task.Result.RUNNING && current == task) {
            current = null;
            markPause();
            task.cancel(mc);
            controls.stopMoving();
            boolean reflex = reflexTasks.remove(task);
            if (task == choreTask && result != Task.Result.DONE) {
                lastChoreFailed = true;
            }
            if (result == Task.Result.DONE) {
                event("done", task.describe());
            } else {
                event("failed", task.describe() + ": " + lastFailure);
                if (task instanceof FightTasks.Attack attack) {
                    ignoredMobs.put(attack.target, tick + 1200); // left a minute, unless it comes right up
                } else if (task instanceof FightTasks.MobFight fight && fight.uuid != null) {
                    ignoredMobs.put(fight.uuid, tick + 1200);
                }
                if (task instanceof MoveTasks.Flee || task instanceof MoveTasks.Shelter) {
                    fleeFailedAt = tick;
                } else if (task instanceof ItemTasks.Eat) {
                    eatFailedAt = tick;
                }
                if (!reflex && settings.dropOnFail && !queue.isEmpty()) {
                    List<String> dropped = new ArrayList<>();
                    for (Task t : queue) {
                        dropped.add(t.describe());
                    }
                    queue.clear();
                    reflexTasks.clear();
                    event("dropped", dropped.size() + " queued after the failure: " + String.join(" | ", dropped));
                }
            }
        }
    }

    /** Puts a task in front of the one under way, which goes on after it. */
    static void interrupt(Minecraft mc, Task task) {
        // swimming up for air, short of it: nothing else comes first - a run from a mob, as a meal before it, took turns with
        // it every two or three ticks until it drowned (2026-11-22)
        if (current instanceof MoveTasks.Surface && !(task instanceof MoveTasks.Surface) && mc.player != null && breathless(mc.player)) {
            return;
        }
        if (current instanceof Companion) {
            current.cancel(mc);
            current = null;
        }
        if (current != null && reflexTasks.remove(current)) {
            current.cancel(mc); // a reflex put aside for another: not taken up again later (a stale run or meal)
        } else if (current != null) {
            queue.addFirst(current);
            if (!(current instanceof Resumable)) {
                current.cancel(mc);
            }
        }
        current = task;
        reflexTasks.add(task);
        event("start", task.describe() + " (interrupting)");
    }

    /** A task that may be put aside and taken up again as it was (a walk plans again from where it is anyway). */
    interface Resumable {}

    /** A task that works in a screen (a crafting table, a chest): ticked while the screen is open. */
    interface ScreenTask {}

    /** A task that runs others in turn (a chain of steps): it works in a screen when the step under way does. */
    interface Wrapper {
        @Nullable Task inner();
    }

    static boolean inScreen(@Nullable Task t) {
        return t instanceof ScreenTask || t instanceof Wrapper w && inScreen(w.inner());
    }

    static void fail(String why) {
        lastFailure = why;
    }

    /** Why the last job (or a step inside one) failed. */
    static @Nullable String lastFailure() {
        return lastFailure;
    }

    public static boolean busy() {
        return current != null && !(current instanceof Companion) || !queue.isEmpty();
    }

    // ---- staying alive

    /** In water, or short of air: no stopping to eat - in the water it ate and swam up for air by turns, three ticks
     *  each, and drowned (2026-11-22). */
    static boolean breathless(LocalPlayer player) {
        return player.isInWater() || player.isUnderWater() || player.getAirSupply() < player.getMaxAirSupply();
    }

    private static void watchHealth(LocalPlayer player) {
        float health = player.getHealth();
        if (lastHealth >= 0 && health < lastHealth - 0.01F) {
            event("hurt", String.format(java.util.Locale.ROOT, "%.1f health left (-%.1f)", health, lastHealth - health));
        }
        lastHealth = health;
        if (player != seenPlayer) {
            seenPlayer = player; // joined (or respawned): a new player
            aliveSeen = false;
        }
        if (!player.isDeadOrDying()) {
            aliveSeen = true;
        }
        if (player.isDeadOrDying()) {
            if (!toldDeath && !aliveSeen) {
                // dead on joining: it died before the client went (counted then); a second "death" in the events
                // counted it twice (02:11 in #2, 2026-11-22)
                toldDeath = true;
                event("dead", "joined dead, at " + player.blockPosition().toShortString() + " (the death was counted when it happened)");
            }
            if (!toldDeath) {
                toldDeath = true;
                event("death", "died at " + player.blockPosition().toShortString());
                if (HallTasks.digging(current) || queue.stream().anyMatch(HallTasks::digging)) {
                    comebacks.removeIf(at -> tick - at > 72000);
                    if (settings.comeback && comebacks.size() < 3) {
                        comebacks.add(tick);
                        fellAt = player.blockPosition();
                        respawnAt = tick + 60;
                        event("hall", "died while digging the hall: back to " + fellAt.toShortString() + " for its things, then on with it");
                    } else {
                        event("hall", "died while digging the hall: bot excavate resume carries on from where it was"
                                + (settings.comeback ? " (not by itself: died 3 times within the hour)" : ""));
                    }
                }
                HallTasks.active = null;
                queue.clear();
                current = null;
                walker.stop(Minecraft.getInstance());
            }
        } else {
            toldDeath = false;
        }
    }

    private static boolean companionDown;
    /** Mobs a fight was given up on (out of reach), and till when they are left alone. */
    private static final java.util.Map<java.util.UUID, Long> ignoredMobs = new java.util.HashMap<>();
    /** The comeback after a death in the hall: when to respawn, where it fell, and the deaths so far this hour. */
    private static long respawnAt = -1;
    private static @Nullable BlockPos fellAt;
    private static final List<Long> comebacks = new ArrayList<>();

    private static void comeBack(Minecraft mc, LocalPlayer player) {
        if (respawnAt < 0) {
            return;
        }
        if (player.isDeadOrDying()) {
            if (tick >= respawnAt && tick % 20 == 0) {
                player.respawn();
            }
            return;
        }
        respawnAt = -1;
        BlockPos at = fellAt;
        if (at == null) {
            return;
        }
        HallTasks.Excavate saved = HallTasks.live(mc);
        if (saved != null) {
            HallTasks.active = saved.hall; // the hall's rules on the way back (no drop over 3, no sprint round it)
            var walk = HallTasks.walkBounds(mc);
            if (walk != null && !walk.isInside(at)) {
                // died outside the hall's places (a cave beside it): its things are left there - going back for them it
                // died again and again (2026-11-22)
                event("hall", "died outside the hall (" + at.toShortString() + "): its things are left there; on with the hall");
                player.connection.sendChat("洞窟には取りに行かないでおくね…掘りにもどる！");
                queue.addLast(later("excavate resume", () -> HallTasks.command(mc, new String[] {"excavate", "resume"})));
                return;
            }
        }
        // its things lie where it fell for five minutes: there first, then the hall from where it was - into the hall by
        // its own ways (the stair it dug) and its door, not over the ground and the lake (01:25 in #2, 2026-11-22)
        Task back = HallTasks.backTo(mc, at);
        Task pick = new MoveTasks.Collect(10.0, null);
        Task dress = new ItemTasks.Equip(); // the armour it picked up goes back on
        queue.addLast(back);
        queue.addLast(pick);
        queue.addLast(dress);
        reflexTasks.add(back); // their failing drops nothing: the hall goes on
        reflexTasks.add(pick);
        reflexTasks.add(dress);
        queue.addLast(later("excavate resume", () -> HallTasks.command(mc, new String[] {"excavate", "resume"})));
        event("hall", "respawned: back to " + at.toShortString() + ", then excavate resume");
    }

    /**
     * When the companion dies, what they carried lies where they fell, for five minutes: the walker goes there and picks
     * it up (the user's wish on the first evening, 2026-10-21: 「俺が死んだら、アイテム拾ってくれたら助かるな」), and
     * says so; it gives it back when asked.
     */
    private static void watchCompanion(Minecraft mc) {
        if (settings.companion == null) {
            return;
        }
        var friend = MoveTasks.player(mc, settings.companion);
        if (friend == null || !friend.isDeadOrDying()) {
            companionDown = false;
            return;
        }
        if (companionDown) {
            return;
        }
        companionDown = true;
        BlockPos where = friend.blockPosition();
        event("companion_died", settings.companion + " at " + where.toShortString());
        queue.addFirst(new MoveTasks.Collect(10.0, null));
        queue.addFirst(new MoveTasks.Goto(Goal.near(where, 2.0), "to where " + settings.companion + " fell"));
        queue.addFirst(new MoveTasks.Say("アイテム拾いに行ってくるね！"));
        if (current instanceof Companion) {
            current.cancel(mc);
            current = null;
        }
    }

    private static long visionSpinSaid;
    private static boolean visionStuckSaid;

    /** What the eyes (tools/vision/reflexes.py) saw, put to use: see VisionRules. Nothing without them. */
    private static void visionTick(Minecraft mc) {
        if (!dev.nookworks.client.dev.vision.VisionStream.isOn()) {
            controls.walkPitch = 10.0F;
            return;
        }
        // looking where it steps round the hall's edges, so the floor ahead is in sight (the eyes' floor check needs it)
        controls.walkPitch = HallTasks.nearHall(mc) ? 28.0F : 18.0F;
        long now = System.currentTimeMillis();
        boolean spin = dev.nookworks.client.dev.vision.VisionSignal.seen("spin");
        boolean jerk = dev.nookworks.client.dev.vision.VisionSignal.seen("jerk");
        if (spin || jerk) {
            controls.slowTurnsUntil = now + 3000L;
            if (now - visionSpinSaid > 10000L) {
                visionSpinSaid = now;
                event("vision", (spin ? "the view whirls" : "the view jerks back and forth") + ": turns slowed for a while");
            }
        }
        boolean stuck = dev.nookworks.client.dev.vision.VisionSignal.seen("stuck");
        if (stuck && !visionStuckSaid) {
            event("vision", "walking but the picture stands still: stuck against something");
        }
        visionStuckSaid = stuck;
        // what the learned detector sees, when the kinds change (a mob it sees, not one it only "hears" in the entity list)
        String seen = dev.nookworks.client.dev.vision.VisionSignal.newDetectorLine();
        if (seen != null) {
            event("vision", seen.isEmpty() ? "sees no hostile mob now" : "sees " + seen);
        }
        // the middle brain's flags, when they change: for the driver, who looks at a frame itself only then
        String model = dev.nookworks.client.dev.vision.VisionSignal.newModelLine();
        if (model != null) {
            event("vision", model.isEmpty() ? "the model sees nothing amiss" : "the model sees: " + model);
        }
        var minute = dev.nookworks.client.dev.vision.VisionSignal.newMinute();
        if (minute != null) {
            int spins = minute.get("spins").getAsInt();
            int jerks = minute.get("jerks").getAsInt();
            int flickers = minute.get("flickers").getAsInt();
            int thrown = minute.get("throws").getAsInt();
            double stuckS = minute.get("stuck").getAsDouble();
            int deaths = minute.get("deaths").getAsInt();
            double turnPerM = minute.has("turnPerM") ? minute.get("turnPerM").getAsDouble() : -1.0;
            double walked = minute.has("walked") ? minute.get("walked").getAsDouble() : 0.0;
            double stepTurnPerM = minute.has("stepTurnPerM") ? minute.get("stepTurnPerM").getAsDouble() : -1.0;
            int score = dev.nookworks.dev.bot.VisionRules.looksRight(spins, jerks, flickers, thrown, stuckS, deaths, turnPerM, stepTurnPerM);
            event("vision", String.format(java.util.Locale.ROOT,
                    "looks right %d/100 this minute: whirls %d, jerks %d, crouch flickers %d, throws %d, stuck %.0f s, deaths %d, turned %s,"
                            + " at steps %s (under water %.0f s, dark %.0f s, steps refused %d, walked %.0f m)",
                    score, spins, jerks, flickers, thrown, stuckS, deaths, turnPerM < 0 ? "-" : String.format(java.util.Locale.ROOT, "%.1f deg/m", turnPerM),
                    stepTurnPerM < 0 ? "-" : String.format(java.util.Locale.ROOT, "%.1f deg/m", stepTurnPerM),
                    minute.get("uw").getAsDouble(), minute.get("dark").getAsDouble(), Walker.vetoes, walked));
        }
    }

    private static void reflexes(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (!settings.reflexes || player.getAbilities().invulnerable) {
            return;
        }
        // a long fall with a water bucket in the bag: the bucket landing
        if (mlg == 0 && !player.onGround() && !player.isInWater() && player.fallDistance > 4.5
                && player.getDeltaMovement().y < -0.5 && Inv.find(player, s -> s.is(Items.WATER_BUCKET)) >= 0) {
            mlg = 1;
            event("reflex", "water bucket landing");
        }
        // the head inside a block (sand or gravel fell on it): dug out at once - it lay at one heart for half a minute
        // and suffocated (2026-10-22)
        if (player.isInWall() && !player.isUnderWater()) {
            if (!(current instanceof MoveTasks.DigOut)) {
                interrupt(mc, new MoveTasks.DigOut());
            }
            return;
        }
        // the eyes seeing it under water with a third of its air gone count as much as its own rule
        if (dev.nookworks.dev.bot.VisionRules.needsAir(BotRules.needsAir(player.getAirSupply(), player.isUnderWater(),
                        player.isUnderWater() && !MoveTasks.Surface.openAbove(mc, player, 3)),
                dev.nookworks.client.dev.vision.VisionSignal.seen("uw"), dev.nookworks.client.dev.vision.VisionSignal.ageMs(),
                player.getAirSupply(), player.getMaxAirSupply())) {
            if (!(current instanceof MoveTasks.Surface)) {
                interrupt(mc, new MoveTasks.Surface());
            }
            return;
        }
        if (lowHealth(mc, player)) {
            return;
        }
        ignoredMobs.values().removeIf(until -> until < tick);
        // any hostile within 16 in its sight, not only the nearest of them (one nearer out of sight hid a creeper in the
        // open: round I)
        if (tick % 5 == 0) {
            noteFoes(player);
        }
        Entity seen16 = BotRules.nearestInSight(player, hostiles(player, 16.0), 16.0);
        if (seen16 != null) {
            hostileSeenAt = tick; // whatever the reflexes do next (FoodRules.chased)
            chaser = seen16;
        }
        Entity threat = nearestHostile(player, 7.0);
        if (threat != null && ignoredMobs.containsKey(threat.getUUID()) && player.distanceTo(threat) > 2.5) {
            threat = null; // a fight just given up on (it could not be reached)
        }
        // in the house at night: it stays in, and strikes only what is in the room or within reach (it went out of the
        // door after mobs and was killed there, night after night, 2026-10-22)
        boolean leashed = HomeTasks.leashed(mc);
        double reach = player.entityInteractionRange();
        int weapon = Inv.bestWeapon(player);
        boolean armed = BotRules.mayFight(weapon >= 0 ? Inv.damage(player.getInventory().getItem(weapon)) : 1.0, player.getHealth(),
                player.getArmorValue());
        if (threat == null && settings.companion != null && settings.defend && armed && player.getHealth() > 8.0F) {
            var friend = MoveTasks.player(mc, settings.companion);
            if (friend != null && friend.distanceTo(player) < 16.0) {
                Entity near = nearestHostile(friend, 6.0);
                if (near != null && !(near instanceof Creeper) && !(current instanceof FightTasks.Attack) && !(current instanceof FightTasks.MobFight)
                        && (!leashed || HomeTasks.inside(mc, friend.blockPosition()) && BotRules.strikeFromInside(HomeTasks.inside(mc, near.blockPosition()),
                                player.distanceTo(near), reach))) {
                    interrupt(mc, new FightTasks.MobFight(near)); // fought as its own foes are (round M)
                    return;
                }
            }
        }
        // Running from what chases it gets it caught from behind (a zombie, a skeleton's arrows: it died both ways on the
        // first evening with the user, 2026-10-21): it stands and fights instead, and runs only from a creeper, or from a
        // crowd. A skeleton shooting from further off is gone after rather than ignored.
        if (current instanceof FightTasks.CreeperFight || current instanceof MoveTasks.CreeperFlight) {
            // a fight or a run from a creeper weighed again every half second: things change (hurt, another comes, shut in),
            // but it keeps to its choice by a margin and for two seconds (BotRules.stance), not a run and a fight by turns
            Creeper at = creeperComing(player);
            if (at != null && tick % 10 == 0) {
                BotRules.Stance was = current instanceof FightTasks.CreeperFight ? BotRules.Stance.FIGHT : BotRules.Stance.FLEE;
                if (stance(mc, player, at) != was) {
                    meetCreeper(mc, player, at);
                    return;
                }
            }
        }
        if (current instanceof FightTasks.MobFight fight && tick % 10 == 0) {
            // a fight with another foe weighed again every half second, as one with a creeper (round M): hurt, more come
            Entity foe = mc.level.getEntity(fight.target());
            if (foe != null && foe.isAlive() && stance(mc, player, foe) == BotRules.Stance.FLEE) {
                meetFoe(mc, player, foe);
                return;
            }
        }
        if (current != null && current == foeRun && threat != null && !(threat instanceof Creeper) && tick % 10 == 0
                && stance(mc, player, threat) == BotRules.Stance.FIGHT) {
            meetFoe(mc, player, threat); // a run from foes, shut in or caught up at better odds: it turns and fights
            return;
        }
        if ((current instanceof FightTasks.Attack || current instanceof FightTasks.MobFight) && tick - creeperLeftAt >= 10) {
            // a creeper coming in a fight with another mob: weighed as any (with company, it runs) - left to the fight, it
            // was not looked at until the fight was over
            Creeper coming = creeperComing(player);
            if (coming != null) {
                meetCreeper(mc, player, coming);
                return;
            }
        }
        boolean fighting = current instanceof FightTasks.Attack || current instanceof FightTasks.CreeperFight
                || current instanceof FightTasks.MobFight || running();
        if (current instanceof MoveTasks.Flee) {
            // a run the walker's way (from a crowd, to eat in peace) with a creeper coming: the creeper's own run instead,
            // or a fight with it (round L)
            Creeper coming = creeperComing(player);
            if (coming != null) {
                meetCreeper(mc, player, coming);
                return;
            }
        }
        if (!fighting) {
            Entity creeper = nearestOf(player, Creeper.class, 5.0);
            if (creeper != null && leashed) {
                // a creeper at the wall: to the room's far side, not out of the door
                if (tick - farSideAt > 60 && !HomeTasks.inside(mc, creeper.blockPosition())) {
                    farSideAt = tick;
                    Task away = HomeTasks.awayInside(mc, creeper.position());
                    if (away != null) {
                        interrupt(mc, away);
                    }
                }
                if (!HomeTasks.inside(mc, creeper.blockPosition())) {
                    return;
                }
            }
            // from a creeper coming (BotRules.creeperFlees): a straight run over open ground until clear of it - not out of
            // the house at night for one outside it (above)
            Creeper coming = creeperComing(player);
            if (coming != null && leashed && !HomeTasks.inside(mc, coming.blockPosition())) {
                coming = null;
            }
            if (coming != null) {
                meetCreeper(mc, player, coming);
                return;
            }
            if (threat != null && leashed && !BotRules.strikeFromInside(HomeTasks.inside(mc, threat.blockPosition()), player.distanceTo(threat), reach)) {
                threat = null; // outside and out of reach: left
            }
            // a foe come within 4.5 (the crowd of three at 10 or less it ran from is in BotRules.stance now, by weight: round M)
            if (threat != null && settings.defend && player.distanceTo(threat) < 4.5 && !(threat instanceof Creeper)) {
                meetFoe(mc, player, threat);
                return;
            }
            // an archer in sight within 16 is gone after, or left out of its sight (BotRules.stance)
            Entity archer = nearestOf(player, net.minecraft.world.entity.monster.skeleton.AbstractSkeleton.class, 16.0);
            if (archer != null && ignoredMobs.containsKey(archer.getUUID())) {
                archer = null;
            }
            if (archer != null && settings.defend && player.hasLineOfSight(archer) && tick - archerRunAt > 100
                    && (!leashed || BotRules.strikeFromInside(HomeTasks.inside(mc, archer.blockPosition()), player.distanceTo(archer), reach))) {
                meetFoe(mc, player, archer);
                return;
            }
        }
        if (threat == null && (current != null || walker.state() == Walker.State.MOVING)) {
            watchDark(mc, player);
        }
        // a top-up waits for a pause when it is safe; a real need (food 6, hurt under 18) does not (the user, 2026-12-09) -
        // but not while chased either: a mob within 16 in sight in the last three seconds, or a flight under way
        Entity near16 = nearestHostile(player, 16.0);
        int food = player.getFoodData().getFoodLevel();
        boolean chased = running() || dev.nookworks.dev.bot.FoodRules.chased(tick - hostileSeenAt);
        boolean hasFood = Inv.bestFood(player, food <= 4) >= 0;
        if (settings.eat && !(current instanceof ItemTasks.Eat) && !breathless(player) && player.getFoodData().needsFood()
                && dev.nookworks.dev.bot.FoodRules.wantsToEat(food, player.getHealth(), near16 != null, chased, threat != null, pause())
                && hasFood && walker.state() != Walker.State.PLANNING && tick - eatFailedAt > 100) {
            interrupt(mc, new ItemTasks.Eat(false));
        } else if (settings.eat && hasFood && chaser != null && chaser.isAlive() && !running() && !(current instanceof ItemTasks.Eat)
                && !(current instanceof FightTasks.CreeperFight || current instanceof FightTasks.MobFight) // fighting it already (trial 5, 8g: restarted every 41 ticks)
                && tick - runClearAt > 40 && dev.nookworks.dev.bot.FoodRules.runClear(food, player.getHealth(), chased, threat != null)
                && !(chaser instanceof Creeper cr && !dev.nookworks.dev.bot.FoodRules.creeperRunToEat(player.distanceTo(cr)))) {
            // hurt and hungry with a mob after it: away out of its reach first, then the meal (solo trial 2 lifted food and
            // ran by turns, a creeper following) - or a creeper it would fight, fought first (round L)
            runClearAt = tick;
            if (chaser instanceof Creeper cr && player.hasLineOfSight(cr) && stance(mc, player, cr) == BotRules.Stance.FIGHT) {
                meetCreeper(mc, player, cr);
                return;
            }
            event("food", "hurt, food " + food + ", " + net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(chaser.getType()).getPath()
                    + " " + Math.round(player.distanceTo(chaser)) + " off and after it: runs clear before eating");
            // from a creeper, its own run (the walker's way let one catch it and blow up, round J), as far as from any other
            interrupt(mc, chaser instanceof Creeper ? new MoveTasks.CreeperFlight(chaser, dev.nookworks.dev.bot.FoodRules.RUN_CLEAR)
                    : new MoveTasks.Flee(chaser.position(), dev.nookworks.dev.bot.FoodRules.RUN_CLEAR));
        }
    }

    /** Cells that came back after their third break (BotRules.regrows): left alone for ten minutes, and why. */
    private static final java.util.Map<BlockPos, String> regrows = new java.util.HashMap<>();
    private static final java.util.Map<BlockPos, Long> regrowsAt = new java.util.HashMap<>();
    /** Each cell broken lately: how often, and when first in the window. */
    private static final java.util.Map<BlockPos, long[]> brokenAt = new java.util.HashMap<>();

    /** A block broken (Acts.Breaker): the third time the same cell in five minutes, it is left alone, and said. */
    static void noteBroken(Minecraft mc, BlockPos pos, net.minecraft.world.level.block.Block block) {
        if (brokenAt.size() > 4000) {
            brokenAt.values().removeIf(b -> tick - b[1] > BotRules.REGROW_WINDOW);
        }
        long[] b = brokenAt.computeIfAbsent(pos.immutable(), k -> new long[] {0, tick});
        if (tick - b[1] > BotRules.REGROW_WINDOW) {
            b[0] = 0;
            b[1] = tick;
        }
        b[0]++;
        if (!BotRules.regrows((int) b[0], tick - b[1], block instanceof net.minecraft.world.level.block.FallingBlock) || regrowing(pos) != null) {
            return;
        }
        HallTasks.Excavate dig = HallTasks.running;
        if (dig != null && dig.hall.box.contains(pos.getX(), pos.getY(), pos.getZ(), 1)) {
            return; // a hall's own cells are its to dig, bridged and dug again as it goes (it has its own watch)
        }
        boolean lava = false;
        boolean water = false;
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            var fluid = mc.level.getFluidState(pos.relative(d));
            lava |= fluid.is(net.minecraft.tags.FluidTags.LAVA);
            water |= fluid.is(net.minecraft.tags.FluidTags.WATER);
        }
        boolean own = walker.scaffold.contains(pos) || ownBlocks.containsKey(pos) || Inv.throwaway(new ItemStack(block));
        String why = BotRules.regrowWhy(lava, water, own);
        regrows.put(pos.immutable(), why);
        regrowsAt.put(pos.immutable(), tick);
        event("regrows", id(block) + " at " + pos.toShortString() + " broken " + b[0] + " times and back each time: " + why + " - left alone");
    }

    /** Why the cell is left alone (it came back after its third break), or null. */
    static @Nullable String regrowing(BlockPos pos) {
        Long at = regrowsAt.get(pos);
        if (at == null) {
            return null;
        }
        if (tick - at > 12000) {
            regrowsAt.remove(pos);
            regrows.remove(pos);
            brokenAt.remove(pos);
            return null;
        }
        return regrows.get(pos);
    }

    /** When it last ran clear of a mob to eat (FoodRules.runClear). */
    private static long runClearAt = -100000;
    /** When a hostile within 16 was last in its sight (FoodRules.chased), and which. */
    private static long hostileSeenAt = -100000;
    private static @Nullable Entity chaser;

    /** When a job, or a leg of one, last came to an end (a pause, Bot.markPause). */
    private static long pauseAt = -1000;

    /** A job or a leg of one done (a hall's move, a stair's step, a block mined): a moment to eat or cook in. */
    static void markPause() {
        pauseAt = tick;
    }

    /** Whether it is at a pause: nothing to do (or only keeping a friend company), or a job or leg just done. */
    /** Whether {@code t} is the job under way: not one inside another job, nor a reflex's. */
    static boolean isCurrent(Task t) {
        return current == t && !reflexTasks.contains(t);
    }

    /** The job queued next (null: none). */
    static @Nullable Task queuedNext() {
        return queue.peekFirst();
    }

    static boolean pause() {
        return current == null && queue.isEmpty() || current instanceof Companion || tick - pauseAt <= 10;
    }

    private static long foodWatchAt = -100000;

    /**
     * At a pause: a furnace or crafting table a step set down and never took back - the step broken off (a meal begun as
     * a reflex is not taken up again once a mob puts it aside) - taken back if it is near; one far off is let go.
     */
    private static void watchLeftovers(Minecraft mc, LocalPlayer player) {
        if (ItemTasks.setDown.isEmpty() || !pause() || mc.gui.screen() != null || player.isDeadOrDying() || reflexTasks.contains(current)
                || HallTasks.digging(current) || nearestHostile(player, 16.0) != null) {
            return;
        }
        boolean idle = current == null && queue.isEmpty() || current instanceof Companion;
        if (!idle) {
            return;
        }
        Task t = ItemTasks.takeBack(mc, 0, 24.0);
        if (t == null) {
            return;
        }
        event("tidy", t.describe() + ": left standing by a step broken off");
        if (current == null) {
            queue.addFirst(t);
        } else {
            interrupt(mc, t);
        }
    }

    /**
     * The food sense between jobs and at pauses (FoodTasks): mushrooms passed on a walk picked when it has few meals, the
     * raw food in the bag cooked when it has nothing else to do (or is short), and, short with nothing to make a meal of,
     * the chests near looked into. With chores off too: a habit, not a chore.
     */
    private static void watchFood(Minecraft mc, LocalPlayer player) {
        if (!settings.eat || player.getAbilities().instabuild || player.isDeadOrDying() || mc.gui.screen() != null || breathless(player)
                || reflexTasks.contains(current) || nearestHostile(player, 16.0) != null || HallTasks.digging(current)
                || current instanceof FoodTasks.Prep || current instanceof FoodTasks.Stock || queue.stream().anyMatch(t -> t instanceof FoodTasks.Prep)) {
            return;
        }
        boolean night = BotRules.night(mc.level.getDefaultClockTime());
        // a mushroom by the way (a walk, a mine trip, keeping a friend company), by day
        if (!night && (current instanceof MoveTasks.Goto || current instanceof MoveTasks.Via || current instanceof WorkTasks.Mine
                || current instanceof Companion) && walker.state() == Walker.State.MOVING) {
            Task pick = FoodTasks.mushroomNear(mc, player);
            if (pick != null) {
                event("food", pick.describe() + " (meals " + Inv.meals(player) + ")");
                interrupt(mc, pick);
                return;
            }
        }
        if (tick - foodWatchAt < 1200 || !pause()) {
            return;
        }
        boolean idle = current == null && queue.isEmpty() || current instanceof Companion;
        int meals = Inv.meals(player);
        int raw = FoodTasks.raw(player);
        boolean cook = dev.nookworks.dev.bot.FoodRules.cookNow(idle, true, raw, meals, 3) && !FoodTasks.cookResting(mc)
                && FoodTasks.canCook(mc, player);
        boolean stew = meals < 3 && !FoodTasks.stewResting(mc) && FoodTasks.canStew(player); // short: B1
        boolean shortOf = meals == 0 && player.getFoodData().getFoodLevel() <= 14;
        if (!cook && !stew && !shortOf) {
            return;
        }
        foodWatchAt = tick;
        java.util.Set<String> skip = new java.util.HashSet<>();
        if (!shortOf) {
            skip.add("chests"); // the chests only when short with nothing to make a meal of
        }
        Task t = new FoodTasks.Stock(Math.max(3, meals + (cook ? raw : 0)), skip);
        event("food", (cook ? "cook the raw food" : stew ? "make stew" : "short of food: the chests near") + " at a pause (meals " + meals
                + ", raw " + raw + ")");
        if (idle) {
            queue.addFirst(t);
        } else {
            interrupt(mc, t);
        }
    }

    /** Ends the job under way and those queued (not to be taken up again after a retreat), saying so. */
    private static void endJobs(Minecraft mc, String why) {
        List<String> ended = new ArrayList<>();
        Task hall = null;
        if (HallTasks.digging(current) && !reflexTasks.contains(current)) {
            hall = current; // a night's dig goes on after: not ended
            current.cancel(mc);
            current = null;
        }
        if (current != null && !(current instanceof Companion) && !reflexTasks.contains(current)) {
            ended.add(current.describe());
            current.cancel(mc);
            current = null;
        }
        for (Task t : queue) {
            if (!reflexTasks.contains(t) && !HallTasks.digging(t)) {
                ended.add(t.describe());
            }
        }
        queue.removeIf(t -> !reflexTasks.contains(t) && !HallTasks.digging(t));
        if (hall != null) {
            queue.addLast(hall);
        }
        if (!ended.isEmpty()) {
            lastFailure = why;
            event("dropped", why + ": " + ended.size() + " jobs ended: " + String.join(" | ", ended));
        }
    }

    /** Whether it is running from something (away, or to shelter). */
    private static boolean running() {
        return current instanceof MoveTasks.Flee || current instanceof MoveTasks.Shelter || current instanceof MoveTasks.CreeperFlight;
    }

    /** What it chose last about a creeper (BotRules.stance), and when: kept to for a while after (stanceNow). */
    private static BotRules.@Nullable Stance stanceWas;
    private static long stanceAt = -100000;
    /** When it last weighed one, and how often it has changed its mind since this creeper came (none after 20 s). */
    private static long stanceSeenAt = -100000;
    private static int stanceSwitches;
    /** The foe it was weighed about last. The choice and its changes of mind are kept for the whole meeting (round N:
     *  kept per foe, between a creeper and a zombie it changed its mind nine times in 57 s, trial 5); a fight chosen with
     *  another foe is not kept to with a creeper come with company (BotRules.stance: round M's six zombie hits). */
    private static int stanceFoe = Integer.MIN_VALUE;
    /** Foes seen lately, in sight within 12: id to the tick last seen. One gone round a corner is still coming - a zombie
     *  with a creeper just out of sight was fought, and the creeper came back with the zombie at its side; a creeper with
     *  a zombie behind a hill was fought, and the zombie came up and hit it (trial 5, round N). */
    private static final java.util.Map<Integer, Long> foesSeen = new java.util.HashMap<>();
    /** Whether company was about when it last chose (BotRules.stance: a fight not kept to where company has come since). */
    private static boolean stanceCompany;
    private static boolean lastCompany;
    /** Whether it had room to run when it last weighed a foe. */
    private static boolean lastRoom = true;
    /** When a creeper was last left to fight a nearer foe first, shut in: not weighed again for half a second. */
    private static long creeperLeftAt = -1000;

    /** A creeper come within BotRules.creeperFlees: fought or run from, as BotRules.stance weighs it (round L). */
    private static void meetCreeper(Minecraft mc, LocalPlayer player, Creeper creeper) {
        BotRules.Stance s = chose(mc, player, creeper);
        if (s == BotRules.Stance.FIGHT && !lastRoom && player.distanceTo(creeper) > BotRules.CREEPER_HELD_OFF) {
            // shut in with company: the foe nearer first while the creeper is still off (it fought the creeper with a
            // zombie at its back, which hit it three times: trial 5, scene 8f)
            Entity nearer = null;
            for (Entity e : hostiles(player, player.distanceTo(creeper) - 1.0)) {
                if (!(e instanceof Creeper) && e.isAlive() && player.hasLineOfSight(e)
                        && (nearer == null || e.distanceTo(player) < nearer.distanceTo(player))) {
                    nearer = e;
                }
            }
            if (nearer != null) {
                creeperLeftAt = tick;
                if (!(current instanceof FightTasks.MobFight fight && fight.target() == nearer.getId())) {
                    interrupt(mc, new FightTasks.MobFight(nearer));
                }
                return;
            }
        }
        interrupt(mc, s == BotRules.Stance.FIGHT ? new FightTasks.CreeperFight(creeper) : new MoveTasks.CreeperFlight(creeper));
    }

    /** Foes in sight within 12 (or within 6) noted (foesSeen), and those not seen for long forgotten. */
    private static void noteFoes(LocalPlayer player) {
        foesSeen.values().removeIf(at -> tick - at > BotRules.CREEPER_COUNTED);
        for (Entity e : hostiles(player, 12.0)) {
            if (e.distanceTo(player) < 6.0 || player.hasLineOfSight(e)) {
                foesSeen.put(e.getId(), tick);
            }
        }
    }

    /** The run from foes it chose last (BotRules.stance), weighed again while it lasts. */
    private static @Nullable Task foeRun;
    /** When it last left an archer out of its sight: not again for five seconds (it is still in sight as the run sets off). */
    private static long archerRunAt = -1000;

    /**
     * A foe but a creeper come within 4.5, or an archer in sight within 16: fought (FightTasks.MobFight) or run from (home,
     * to the companion, away over dry land: retreat), as BotRules.stance weighs it (round M). With nowhere to run to - home
     * or beside the companion already - it fights only what comes within 3.
     */
    private static void meetFoe(Minecraft mc, LocalPlayer player, Entity foe) {
        BotRules.Stance s = chose(mc, player, foe);
        if (s == BotRules.Stance.FIGHT) {
            interrupt(mc, new FightTasks.MobFight(foe));
            return;
        }
        boolean archer = foe instanceof net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
        Task away = retreat(mc, player, foe, archer ? 24.0 : 16.0);
        if (archer) {
            archerRunAt = tick;
        }
        if (away != null) {
            foeRun = away;
            interrupt(mc, away);
        } else if (player.distanceTo(foe) < 3.0) {
            interrupt(mc, new FightTasks.MobFight(foe));
        }
    }

    /** BotRules.stance for this foe now, kept (when it last chose, how often it changed its mind) and said. */
    private static BotRules.Stance chose(Minecraft mc, LocalPlayer player, Entity foe) {
        BotRules.Stance s = stance(mc, player, foe);
        if (s != stanceWas) {
            stanceSwitches = stanceWas != null && tick - stanceSeenAt < 400 ? stanceSwitches + 1 : 0;
            stanceAt = tick;
        }
        stanceFoe = foe.getId();
        stanceCompany = lastCompany;
        stanceWas = s;
        stanceSeenAt = tick;
        event("stance", (s == BotRules.Stance.FIGHT ? "fights" : "runs from") + " a "
                + net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(foe.getType()).getPath() + " "
                + Math.round(player.distanceTo(foe)) + " off: " + lastOdds);
        return s;
    }

    private static String lastOdds = "";

    /** BotRules.stance for this foe now: the weapon it would fight with and what it wears, its health, the creepers
     *  (within 12, in sight or within 6) and the other hostiles (within 10, the same) about and their weight, room to run
     *  (none just after a run failed), a job under way, night - and what it chose last, if within the last ten seconds. */
    private static BotRules.Stance stance(Minecraft mc, LocalPlayer player, Entity foe) {
        int weapon = Inv.fightWeapon(player);
        int creepers = 0;
        int others = 0;
        double load = 0.0;
        boolean counted = false;
        noteFoes(player);
        for (Entity e : hostiles(player, 16.0)) {
            double d = e.distanceTo(player);
            Long seenAt = foesSeen.get(e.getId());
            long ago = seenAt == null ? Long.MAX_VALUE : tick - seenAt;
            if (e instanceof Creeper && BotRules.creeperCounted(d, player.hasLineOfSight(e), ago)) {
                creepers++; // in sight, or seen in the last ten seconds and within 16 (round a corner, still coming)
                counted |= e == foe;
            } else if (!(e instanceof Creeper) && BotRules.foeCounted(d, player.hasLineOfSight(e), ago, 10.0)) {
                others++;
                load += BotRules.mobWeight(FightTasks.foe(e));
                counted |= e == foe;
            }
        }
        if (!counted && foe instanceof Creeper) {
            creepers++;
        } else if (!counted) {
            others++; // the archer 10-16 off, or one round a corner
            load += BotRules.mobWeight(FightTasks.foe(foe));
        }
        // room: a straight line off, or a way over the ground (a hillside of steps has no straight line: trial 5, 8f)
        boolean room = tick - fleeFailedAt >= 100 && (BotRules.fleeLine(mc.level, Walker.feetCell(player), foe.getX(), foe.getZ(),
                BotRules.FLEE_LEG, Float.NaN, Float.NaN) != null || BotRules.fleeRoom(mc.level, Walker.feetCell(player), foe.getX(), foe.getZ()));
        lastRoom = room;
        boolean working = !queue.isEmpty() || current != null && !reflexTasks.contains(current);
        var odds = new BotRules.Odds(weapon >= 0 ? Inv.damage(player.getInventory().getItem(weapon)) : 1.0, player.getHealth(),
                player.getArmorValue(), creepers, others, load, room, working, BotRules.night(mc.level.getDefaultClockTime()));
        lastCompany = creepers >= 2 || creepers >= 1 && others >= 1;
        boolean same = foe.getId() == stanceFoe && !(lastCompany && !stanceCompany);
        BotRules.Stance now = current instanceof FightTasks.CreeperFight || current instanceof FightTasks.MobFight ? BotRules.Stance.FIGHT
                : current instanceof MoveTasks.CreeperFlight || current != null && current == foeRun ? BotRules.Stance.FLEE
                : tick - stanceAt < 200 ? stanceWas : null;
        lastOdds = String.format(java.util.Locale.ROOT, "weapon %.0f, health %.0f, armour %d, %d creeper%s, %d other%s (weight %.1f)%s%s%s",
                odds.weapon(), odds.health(), (int) odds.armor(), odds.creepers(), odds.creepers() == 1 ? "" : "s", odds.others(),
                odds.others() == 1 ? "" : "s", load, room ? "" : ", shut in", working ? ", at a job" : "", odds.night() ? ", night" : "");
        return BotRules.stance(odds, now, (int) Math.min(Integer.MAX_VALUE, tick - stanceAt), tick - stanceSeenAt < 400 ? stanceSwitches : 0,
                same);
    }

    /** The nearest creeper to run from now (BotRules.creeperFlees), or null. */
    private static @Nullable Creeper creeperComing(LocalPlayer player) {
        Creeper best = null;
        double bestD = Double.MAX_VALUE;
        for (Entity e : Minecraft.getInstance().level.entitiesForRendering()) {
            if (e instanceof Creeper c && c.isAlive() && !c.isInvisible()) {
                double d = c.distanceTo(player);
                if (d < 8.0 && d < bestD && BotRules.creeperFlees(d, player.hasLineOfSight(c), c.getSwelling(1.0F))) {
                    bestD = d;
                    best = c;
                }
            }
        }
        return best;
    }

    /** Where to go, bare handed or hurt, from a mob: home, the companion, away over dry land - or null, to stay put
     *  (home, or beside the companion, already). */
    private static @Nullable Task retreat(Minecraft mc, LocalPlayer player, Entity from, double distance) {
        if (HomeTasks.leashed(mc)) {
            return null; // in the house at night: there already
        }
        double home = settings.home == null ? Double.POSITIVE_INFINITY : player.position().distanceTo(Vec3.atBottomCenterOf(settings.home));
        var friend = settings.companion != null ? MoveTasks.player(mc, settings.companion) : null;
        double near = friend == null || friend.isDeadOrDying() ? Double.POSITIVE_INFINITY : player.distanceTo(friend);
        BotRules.Retreat where = BotRules.retreat(home, near, underground(mc, player));
        if (HallTasks.active != null && (where == BotRules.Retreat.HOME || where == BotRules.Retreat.SURFACE)) {
            where = BotRules.Retreat.FLEE; // digging the hall: away across it, not up to the surface or home at night
        }
        if (BotRules.retreatEndsJobs(where, mc.level.getDefaultClockTime(), player.getHealth())) {
            endJobs(mc, BotRules.night(mc.level.getDefaultClockTime()) ? "night: went home" : "badly hurt: went home");
        }
        return switch (where) {
            case HOME -> new MoveTasks.Shelter(MoveTasks.travel(mc, Goal.near(settings.home, 1.0), settings.home,
                    "into home at " + settings.home.toShortString()), true);
            case COMPANION -> new MoveTasks.Shelter(Goal.near(friend.blockPosition(), 2.0), "to " + settings.companion + "'s side", false);
            case FLEE -> new MoveTasks.Flee(from.position(), distance);
            case SURFACE -> {
                var level = mc.level;
                BlockPos at = player.blockPosition();
                var up = WayBook.ways(mc).wayUp(Walker.feetCell(player));
                if (up != null) {
                    // up the stair it dug: the way it knows
                    event("path", "up its own way: " + up.size() + " waypoints to " + up.get(up.size() - 1).toShortString());
                    yield new MoveTasks.Shelter(new MoveTasks.Via(up, Goal.near(up.get(up.size() - 1), 1.5), "up its own way"), false);
                }
                int sea = level.getSeaLevel();
                yield new MoveTasks.Shelter(Goal.columnNear(at.getX(), at.getZ(), 6.0, (x, y, z) -> y >= sea - 2 && BotRules.dry(level, x, y, z)
                        && BotRules.onSurface(level, x, y, z, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z),
                                Bot::natural)), "up to the surface", false);
            }
            case HOLD -> null;
        };
    }

    static boolean underground(Minecraft mc, LocalPlayer player) {
        BlockPos at = player.blockPosition();
        return BotRules.underground(at.getY(), mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                at.getX(), at.getZ()), mc.level.getSeaLevel());
    }

    /** Where it set its last torch. */
    private static @Nullable BlockPos lastTorch;

    /** A torch set by a job of its own (a dig's, to one side): the next at its feet no nearer than 8 to it. */
    static void torchSetAt(BlockPos at) {
        lastTorch = at;
    }

    /** In the dark underground: a torch at its feet now and then (it died twice in a dark cave, 2026-10-22) - not along
     *  its own ways, lit as they were dug (the first trip home up one set 12 more down its middle). */
    private static void watchDark(Minecraft mc, LocalPlayer player) {
        if (!player.onGround() || player.isInWater() || current instanceof MoveTasks.SetTorch || current instanceof FightTasks.Attack
                || current instanceof FightTasks.MobFight || current instanceof FightTasks.CreeperFight
                || current instanceof DigTasks.Dig || HallTasks.digging(current) || current instanceof MoveTasks.Via || running()
                || walker.state() == Walker.State.PLANNING) {
            return;
        }
        BlockPos feet = Walker.feetCell(player);
        int light = mc.level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, feet);
        double from = lastTorch == null || !lastTorch.closerThan(feet, 64) ? Double.MAX_VALUE : Math.sqrt(lastTorch.distSqr(feet));
        boolean has = Inv.find(player, s -> s.is(Items.TORCH)) >= 0;
        if (!BotRules.wantsTorch(underground(mc, player), light, from, has)) {
            return;
        }
        BlockState below = mc.level.getBlockState(feet.below());
        if (!mc.level.getBlockState(feet).isAir() || !below.isFaceSturdy(mc.level, feet.below(), net.minecraft.core.Direction.UP)) {
            return;
        }
        lastTorch = feet;
        interrupt(mc, new MoveTasks.SetTorch(feet));
    }

    /** Chores tried and failed lately, with when: left alone for five minutes. */
    private static final java.util.Map<BotRules.Chore, Long> choreTried = new java.util.EnumMap<>(BotRules.Chore.class);
    private static @Nullable Task choreTask;
    private static BotRules.Chore choreKind = BotRules.Chore.NONE;

    /**
     * Between jobs, with chores on: the daily round, one chore at a time (event "chore"), so a day alone does not end
     * with a full bag, a broken pickaxe or an empty stomach. Jobs asked for come first: none starts while it is busy.
     */
    private static void watchChores(Minecraft mc, LocalPlayer player) {
        if (choreTask != null && (current == choreTask || queue.contains(choreTask))) {
            return; // one under way
        }
        if (choreTask != null && lastChoreFailed && choreKind != BotRules.Chore.GUARD && choreKind != BotRules.Chore.FARM
                && choreKind != BotRules.Chore.STOCK) {
            choreTried.put(choreKind, tick); // (the home's, the field's and the larder's parts keep their own count)
        }
        choreTask = null;
        if (!settings.chores || busy() || player.getAbilities().instabuild || player.isDeadOrDying()) {
            return;
        }
        if (settings.home != null && BotRules.night(mc.level.getDefaultClockTime())) {
            return; // with a home, nights are spent in it: a chore would walk it out among the mobs
        }
        choreTried.values().removeIf(at -> tick - at > 6000);
        int free = 0;
        for (int i = 0; i < 36; i++) {
            if (player.getInventory().getItem(i).isEmpty()) {
                free++;
            }
        }
        // a worn-out tool is as good as none: kept, never used (Inv.wornOut)
        boolean pickaxe = Inv.find(player, s -> s.is(net.minecraft.tags.ItemTags.PICKAXES) && !Inv.wornOut(s)) >= 0;
        boolean sword = Inv.find(player, s -> s.is(net.minecraft.tags.ItemTags.SWORDS) && !Inv.wornOut(s)) >= 0;
        boolean axe = Inv.find(player, s -> s.is(net.minecraft.tags.ItemTags.AXES) && !Inv.wornOut(s)) >= 0;
        int torches = count(player, s -> s.is(Items.TORCH));
        boolean canTorch = count(player, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL)) > 0
                && count(player, s -> s.is(Items.STICK) || s.is(net.minecraft.tags.ItemTags.PLANKS) || s.is(net.minecraft.tags.ItemTags.LOGS)) > 0;
        boolean hasFood = Inv.bestFood(player, false) >= 0;
        Task guard = null;
        Task farm = null;
        Task stock = null;
        if (BotRules.chore(free, settings.store != null, pickaxe, sword, axe, torches, canTorch, player.getFoodData().getFoodLevel(), hasFood,
                choreTried.keySet()) == BotRules.Chore.NONE) {
            guard = HomeTasks.guard(mc);
            farm = guard == null ? HomeTasks.farm(mc) : null;
            stock = guard == null && farm == null ? HomeTasks.stock(mc) : null;
        }
        BotRules.Chore chore = BotRules.chore(free, settings.store != null, pickaxe, sword, axe, torches, canTorch,
                player.getFoodData().getFoodLevel(), hasFood, guard != null, farm != null, stock != null, choreTried.keySet());
        Task task = switch (chore) {
            case DEPOSIT -> new ItemTasks.Deposit(settings.store, "loot");
            case PICKAXE -> tool(player, "pickaxe", 3);
            case SWORD -> tool(player, "sword", 2);
            case AXE -> tool(player, "axe", 3);
            case TORCHES -> new Crafting.Craft(Items.TORCH, Math.min(16, 4 * count(player, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL))));
            case FOOD -> food(mc, player);
            case GUARD -> guard;
            case FARM -> farm;
            case STOCK -> stock;
            case NONE -> null;
        };
        if (chore != BotRules.Chore.NONE && task == null) {
            choreTried.put(chore, tick); // nothing to do it with: not asked again for a while
            event("chore", chore.name().toLowerCase() + ": nothing to do it with");
            return;
        }
        if (task != null) {
            choreTask = task;
            choreKind = chore;
            lastChoreFailed = false;
            event("chore", chore.name().toLowerCase() + ": " + task.describe());
            queue.addLast(task);
        }
    }

    private static long toolTriedAt = -100000;
    /** Whether a usable pickaxe was in the bag at the last look, and whether the last one since broke or wore out (a death's
     *  empty bag is no loss: nothing broke). */
    private static boolean hadPickaxe;
    static boolean pickaxeLost;
    private static boolean pickaxeWornLeft;
    /** The uses left in the most worn usable pickaxe at the last look (one gone with few left broke; with many, it was put
     *  away, given or taken). */
    private static int pickaxeUsesLeft;

    /** Kept every tick: whether the last usable pickaxe has just gone - worn out (and kept), or broken - not put away. */
    private static void watchPickaxe(LocalPlayer player) {
        if (player.isDeadOrDying()) {
            hadPickaxe = false;
            pickaxeLost = false;
            return;
        }
        int left = Integer.MAX_VALUE;
        for (int i = 0; i < 36; i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (s.is(net.minecraft.tags.ItemTags.PICKAXES) && !Inv.wornOut(s)) {
                left = Math.min(left, s.getMaxDamage() - s.getDamageValue());
            }
        }
        boolean has = left != Integer.MAX_VALUE;
        if (has) {
            hadPickaxe = true;
            pickaxeLost = false;
            pickaxeUsesLeft = left;
        } else if (hadPickaxe) {
            hadPickaxe = false;
            pickaxeWornLeft = Inv.find(player, s -> s.is(net.minecraft.tags.ItemTags.PICKAXES)) >= 0;
            pickaxeLost = pickaxeWornLeft || pickaxeUsesLeft <= 8;
            event("tools", pickaxeWornLeft ? "its last pickaxe is worn out" : pickaxeLost ? "its last pickaxe broke"
                    : "its last pickaxe is gone from the bag (put away or given, not broken)");
        }
    }

    /** Whether the job under way needs a pickaxe now: a mine of stone or ore (not logs), a build or a clean-up. */
    static boolean needsPickaxe(@Nullable Task t) {
        if (t instanceof WorkTasks.Mine m) {
            return m.needsPickaxe();
        }
        return t instanceof WorkTasks.Build || t instanceof WorkTasks.Cleanup;
    }

    /** Whether a lost pickaxe is about to be made again (watchTools): a mine with no tool for its block waits for it. */
    static boolean pickaxeComing(LocalPlayer player) {
        return pickaxeLost && tick - toolTriedAt >= 2400 && tool(player, "pickaxe", 3) != null;
    }

    /**
     * A pickaxe broken or worn out in the middle of a job that needs one (a mine of stone or ore, a build, a clean-up): a
     * new one made from what it carries, and the job taken up again (the user, 2026-11-22: 「ツルハシ壊れたら自分で作らせて。
     * こいつすぐ止まるんだけど」 - it went on by hand, a block a minute). Said only when one really went
     * ({@link BotRules#pickaxeRemake}).
     */
    private static void watchTools(Minecraft mc, LocalPlayer player) {
        if (paused || player.getAbilities().instabuild || player.isDeadOrDying() || tick - toolTriedAt < 2400
                || !(current instanceof WorkTasks.Build || current instanceof WorkTasks.Mine || current instanceof WorkTasks.Cleanup)
                || mc.gui.screen() != null) {
            return;
        }
        String say = BotRules.pickaxeRemake(needsPickaxe(current), pickaxeLost, pickaxeWornLeft);
        if (say == null || Inv.find(player, s -> s.is(net.minecraft.tags.ItemTags.PICKAXES) && !Inv.wornOut(s)) >= 0) {
            return;
        }
        Task make = tool(player, "pickaxe", 3);
        if (make == null) {
            return;
        }
        toolTriedAt = tick;
        event("tools", "its pickaxe " + (pickaxeWornLeft ? "wore out" : "broke") + " in the middle of " + current.describe() + ": making one");
        player.connection.sendChat(say);
        interrupt(mc, make);
    }

    private static boolean lastChoreFailed;
    private static int strayScreen;

    /** A tool of the best material in the bag, or null. */
    private static @Nullable Task tool(LocalPlayer player, String kind, int need) {
        int iron = count(player, s -> s.is(Items.IRON_INGOT));
        int stone = count(player, s -> s.is(net.minecraft.tags.ItemTags.STONE_TOOL_MATERIALS));
        int wood = count(player, s -> s.is(net.minecraft.tags.ItemTags.PLANKS)) + 4 * count(player, s -> s.is(net.minecraft.tags.ItemTags.LOGS));
        String tier = BotRules.toolTier(iron, stone, wood, need);
        return tier == null ? null : new Crafting.Craft(item("minecraft:" + tier + "_" + kind), 1);
    }

    /** Hungry with no food in the bag: raw food cooked, bread baked, a ripe field picked - or null. */
    private static @Nullable Task food(Minecraft mc, LocalPlayer player) {
        for (Item raw : new Item[] {Items.BEEF, Items.PORKCHOP, Items.MUTTON, Items.CHICKEN, Items.COD, Items.SALMON, Items.POTATO, Items.RABBIT}) {
            int n = count(player, s -> s.is(raw));
            if (n > 0) {
                return new ItemTasks.Smelt(raw, Math.min(n, 8), null);
            }
        }
        if (count(player, s -> s.is(Items.WHEAT)) >= 3 && Crafting.canCraft(mc, Items.BREAD)) {
            return new Crafting.Craft(Items.BREAD, count(player, s -> s.is(Items.WHEAT)) / 3);
        }
        if (!BotRules.ripeCrops(mc.level, player.blockPosition(), 16).isEmpty()) {
            return new FarmTasks.Harvest(16);
        }
        return null;
    }

    private static int count(LocalPlayer player, java.util.function.Predicate<ItemStack> kind) {
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (kind.test(s)) {
                n += s.getCount();
            }
        }
        return n;
    }

    /**
     * At dusk, a job far from home (or from the companion, with no home set) is broken off and it heads back - once a
     * day; the event "dusk" says so. Not when just keeping the companion company: it is beside them already.
     */
    private static void watchDusk(Minecraft mc, LocalPlayer player) {
        long time = mc.level.getDefaultClockTime();
        long day = Math.floorDiv(time, 24000L);
        if (!settings.dusk || day == duskDay || player.getAbilities().invulnerable) {
            return;
        }
        if (HallTasks.digging(current) || queue.stream().anyMatch(HallTasks::digging)) {
            return; // the hall is dug through the night, underground
        }
        Vec3 home = settings.home != null ? Vec3.atBottomCenterOf(settings.home) : null;
        var friend = settings.companion != null ? MoveTasks.player(mc, settings.companion) : null;
        if (home == null && friend != null) {
            home = friend.position();
        }
        if (home == null || !BotRules.duskCall(time, player.position().distanceTo(home))) {
            return;
        }
        duskDay = day;
        if (!busy() && settings.home == null) {
            event("dusk", "night falls " + (int) player.position().distanceTo(home) + " blocks from home");
            return;
        }
        if (!busy()) {
            // idle far off (a hunt that found nothing ended out there): home before dark all the same
            event("dusk", "night falls " + (int) player.position().distanceTo(home) + " blocks from home: heading back");
            if (current instanceof Companion) {
                current.cancel(mc);
                current = null;
            }
            queue.addLast(new MoveTasks.Goto(Goal.near(settings.home, 3.0), "back home to " + settings.home.toShortString()));
            return;
        }
        String broken = current != null ? current.describe() : "the queue";
        stopAll(mc);
        Task back = settings.home != null ? MoveTasks.travel(mc, Goal.near(settings.home, 3.0), settings.home, "back home to " + settings.home.toShortString())
                : new MoveTasks.Goto(Goal.near(friend.blockPosition(), 3.0), "back to " + settings.companion);
        queue.addLast(back);
        event("dusk", "night falls " + (int) player.position().distanceTo(home) + " blocks from home: broke off " + broken
                + ", heading back");
    }

    // ---- nights at home

    private static long goInAt = -1000;
    private static long sleepTriedAt = -1000;
    private static long farSideAt = -1000;
    private static boolean heldSaid;

    /**
     * At night with a home (unless {@code bot set nightout on}): out of doors, it goes in (the job under way waits for
     * morning); in, a job that would take it out is put back to wait, the doors are shut, and it goes to bed if the
     * house has one. On the day alone, 2026-10-22, it died by the hut night after night: out of the door to fight, out
     * to the store chest after a respawn, the door left open.
     */
    private static void watchNight(Minecraft mc, LocalPlayer player) {
        boolean hall = HallTasks.digging(current) || queue.stream().anyMatch(HallTasks::digging);
        // the hall's jobs keep the night rule above ground whatever nightout says: three of #2's deaths were its trips
        // over the ground in the dark - to the trees, by the lake, to its own door (2026-11-22)
        if (!BotRules.keepIn(mc.level.getDefaultClockTime(), settings.home != null, settings.nightOut && !hall) || player.isDeadOrDying()
                || player.getAbilities().invulnerable || player.isSleeping() || mlg != 0) {
            heldSaid = false;
            return;
        }
        if (hall && HallTasks.underground(mc, player)) {
            return; // digging the hall: underground, the night is no matter
        }
        boolean inside = HomeTasks.inside(mc, Walker.feetCell(player));
        boolean reflex = current != null && reflexTasks.contains(current);
        if (!inside) {
            if (reflex || current instanceof FightTasks.Sleep || current instanceof HomeTasks.ShutDoor || tick - goInAt < 200) {
                return;
            }
            goInAt = tick;
            event("night", "out at night, " + (int) player.position().distanceTo(Vec3.atBottomCenterOf(settings.home)) + " from home: going in");
            interrupt(mc, new MoveTasks.Shelter(Goal.near(settings.home, 1.0), "in for the night to " + settings.home.toShortString(), true));
            return;
        }
        if (current != null && !(current instanceof Companion) && !reflex && !indoor(mc, current)) {
            String what = current.describe();
            current.cancel(mc);
            queue.addFirst(current);
            current = null;
            walker.stop(mc);
            event("night", "in for the night: " + what + " waits for morning");
            return;
        }
        if (current != null && !(current instanceof Companion) || !queue.isEmpty() && !holdForMorning(mc)) {
            return;
        }
        BlockPos open = HomeTasks.openDoor(mc);
        Task next = null;
        if (open != null) {
            next = new HomeTasks.ShutDoor(open);
        } else if (tick - sleepTriedAt > 600 && Math.floorMod(mc.level.getDefaultClockTime(), 24000L) < 23000 && HomeTasks.bed(mc) != null
                && nearestHostile(player, 8.0) == null) {
            sleepTriedAt = tick;
            next = new FightTasks.Sleep();
        }
        if (next != null) {
            if (current instanceof Companion) {
                current.cancel(mc);
                current = null;
            }
            queue.addFirst(next);
            reflexTasks.add(next); // its failing drops nothing waiting for morning
        }
    }

    /** At night with a home: whether the next job waits for morning (one that would take it out of the house). */
    private static boolean holdForMorning(Minecraft mc) {
        boolean hall = queue.stream().anyMatch(HallTasks::digging);
        if (hall && mc.player != null && HallTasks.underground(mc, mc.player)) {
            return false; // on its way back to the hall underground: the night is no matter
        }
        Task next = queue.peekFirst();
        // (from the house, the way back to the hall after a death waits for morning: nightout or not)
        if (next == null || !BotRules.keepIn(mc.level.getDefaultClockTime(), settings.home != null, settings.nightOut && !hall)
                || indoor(mc, next)) {
            if (next == null || !BotRules.night(mc.level.getDefaultClockTime())) {
                heldSaid = false;
            }
            return false;
        }
        // fights and runs put aside are stale by morning
        queue.removeIf(t -> reflexTasks.contains(t) && (t instanceof FightTasks.Attack || t instanceof FightTasks.MobFight || t instanceof MoveTasks.Flee));
        next = queue.peekFirst();
        if (next == null || indoor(mc, next)) {
            return false;
        }
        if (!heldSaid) {
            heldSaid = true;
            event("night", queue.size() + " jobs wait for morning, first: " + next.describe());
        }
        return true;
    }

    /** Jobs done in the house: they may go on at night. */
    static boolean indoor(Minecraft mc, Task t) {
        if (t instanceof ItemTasks.AtContainer at) {
            return HomeTasks.inside(mc, at.pos);
        }
        return t instanceof MoveTasks.Say || t instanceof MoveTasks.Wait || t instanceof MoveTasks.Look || t instanceof ItemTasks.Eat
                || t instanceof ItemTasks.Equip || t instanceof ItemTasks.Hold || t instanceof ItemTasks.Drop || t instanceof FightTasks.Sleep
                || t instanceof Crafting.Craft || t instanceof ItemTasks.Smelt || t instanceof HomeTasks.ShutDoor || t instanceof MoveTasks.Shelter
                || t instanceof MoveTasks.DigOut || t instanceof MoveTasks.Surface || t instanceof FightTasks.Attack || t instanceof FightTasks.MobFight
                || HallTasks.digging(t); // underground all night: no call indoors for it
    }

    private static @Nullable Vec3 friendSeen;
    private static int friendStill;
    private static long warnedAt = -100000;

    /**
     * The companion out of doors at night, standing still a minute (away from the keyboard, likely): told so by chat,
     * again every few minutes, and at once when a mob comes close to them. The user's own character, left standing
     * outside while they were away, was killed by zombies (2026-10-22).
     */
    private static void watchFriendAtNight(Minecraft mc) {
        if (settings.companion == null) {
            return;
        }
        var friend = MoveTasks.player(mc, settings.companion);
        if (friend == null || friend.isDeadOrDying()) {
            friendSeen = null;
            friendStill = 0;
            return;
        }
        Vec3 at = friend.position();
        if (friendSeen != null && friendSeen.distanceTo(at) < 0.5) {
            friendStill += 20;
        } else {
            friendSeen = at;
            friendStill = 0;
        }
        BlockPos head = friend.blockPosition().above();
        boolean outdoors = !HomeTasks.inside(mc, friend.blockPosition())
                && mc.level.getBrightness(net.minecraft.world.level.LightLayer.SKY, head) >= 10;
        boolean mob = nearestHostile(friend, 8.0) != null;
        String text = switch (BotRules.warnCompanion(mc.level.getDefaultClockTime(), outdoors, friendStill, mob, tick - warnedAt)) {
            case OUT_AT_NIGHT -> settings.companion + "、夜なのに外で止まってるよ！モンスターが出るから、家に入ってね";
            case MOB_CLOSE -> settings.companion + "、すぐそばにモンスターがいるよ！気をつけて！";
            case NONE -> null;
        };
        if (text != null) {
            warnedAt = tick;
            mc.player.connection.sendChat(text);
            event("warned", settings.companion + " out at night at " + friend.blockPosition().toShortString() + (mob ? ", a mob close" : ""));
        }
    }

    /**
     * Hurt (three hearts or less): no fighting on. A mob near: get away from it; none: eat, if it can (a golden apple
     * even when not hungry). Cornered - backing off just failed - it fights after all. True when it acted.
     */
    private static boolean lowHealth(Minecraft mc, LocalPlayer player) {
        Entity near = nearestHostile(player, BotRules.BACK_OFF_FROM);
        boolean canEat = Inv.healingFood(player) >= 0 && tick - eatFailedAt > 100;
        boolean cornered = tick - fleeFailedAt < 100;
        BotRules.Survive doing = running() ? BotRules.Survive.BACK_OFF
                : current instanceof ItemTasks.Eat ? BotRules.Survive.EAT : BotRules.Survive.CARRY_ON;
        switch (BotRules.survive(player.getHealth(), near == null ? Double.POSITIVE_INFINITY : player.distanceTo(near), canEat, cornered, doing)) {
            case BACK_OFF -> {
                if (near != null && !running()) {
                    Task away = retreat(mc, player, near, 16.0);
                    dropFights(mc);
                    if (away != null) {
                        interrupt(mc, away);
                    } else if (canEat && !(current instanceof ItemTasks.Eat) && !breathless(player)) {
                        interrupt(mc, new ItemTasks.Eat(true)); // home already: heal where it is
                    }
                }
                return true;
            }
            case EAT -> {
                if (!(current instanceof ItemTasks.Eat) && walker.state() != Walker.State.PLANNING && !breathless(player)) {
                    dropFights(mc);
                    interrupt(mc, new ItemTasks.Eat(true));
                }
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /** Gives up the fights under way and put aside: too hurt for them. */
    private static void dropFights(Minecraft mc) {
        if (current instanceof FightTasks.Attack || current instanceof FightTasks.MobFight || current instanceof FightTasks.CreeperFight) {
            event("failed", current.describe() + ": too hurt to fight on");
            current.cancel(mc);
            reflexTasks.remove(current);
            current = null;
        }
        queue.removeIf(t -> t instanceof FightTasks.Attack || t instanceof FightTasks.MobFight || t instanceof FightTasks.CreeperFight);
    }

    /** The water bucket landing: look down, pour a block or two above the ground, pick the water up after. */
    private static void mlgTick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (mlg == 1) {
            if (player.onGround() || player.isInWater()) {
                mlg = mlgWater != null ? 2 : 0;
                return;
            }
            controls.face(player.getYRot(), 90.0F);
            BlockPos below = player.blockPosition();
            int ground = -1;
            for (int d = 1; d <= 4; d++) {
                if (!player.level().getBlockState(below.below(d)).getCollisionShape(player.level(), below.below(d)).isEmpty()) {
                    ground = d;
                    break;
                }
            }
            if (ground > 0 && ground <= 3 && player.getXRot() > 75.0F) {
                Inv.hold(mc, Inv.find(player, s -> s.is(Items.WATER_BUCKET)));
                Acts.useItem(mc);
                mlgWater = below.below(ground - 1);
                event("reflex", "water poured at " + mlgWater.toShortString());
            }
        } else if (mlg == 2) {
            BlockPos water = mlgWater;
            if (water == null || !player.level().getBlockState(water).getFluidState().isSource()) {
                mlg = 0;
                mlgWater = null;
                return;
            }
            Vec3 at = Vec3.atCenterOf(water);
            controls.lookAt(player, at);
            if (Controls.looking(player, at, 15.0F)) {
                int bucket = Inv.find(player, s -> s.is(Items.BUCKET));
                if (bucket >= 0) {
                    Inv.hold(mc, bucket);
                    Acts.useItem(mc);
                }
                mlg = 0;
                mlgWater = null;
            }
        }
    }

    static int hostilesWithin(Entity player, double radius) {
        int n = 0;
        for (Entity e : Minecraft.getInstance().level.entitiesForRendering()) {
            if (e instanceof Enemy && e.isAlive() && e.distanceToSqr(player) < radius * radius) {
                n++;
            }
        }
        return n;
    }

    static @Nullable Entity nearestOf(Entity player, Class<?> kind, double radius) {
        Entity best = null;
        double bestD = radius * radius;
        for (Entity e : Minecraft.getInstance().level.entitiesForRendering()) {
            if (kind.isInstance(e) && e.isAlive()) {
                double d = e.distanceToSqr(player);
                if (d < bestD) {
                    bestD = d;
                    best = e;
                }
            }
        }
        return best;
    }

    /** A mob that leaves you be unless provoked, and is not provoked: an enderman not screaming, a zombified piglin -
     *  struck, it fought back and killed NookAI, already ill (2026-11-22). */
    static boolean calm(Entity e) {
        if (e instanceof net.minecraft.world.entity.monster.Enderman em) {
            return !em.isCreepy();
        }
        return e instanceof net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;
    }

    /** A hostile mob to mind: alive, not invisible, not one that leaves you be ({@link #calm}). */
    static boolean hostileMob(Entity e) {
        return e instanceof Enemy && e instanceof LivingEntity living && living.isAlive() && !e.isInvisible() && !calm(e);
    }

    /** Every hostile mob ({@link #hostileMob}) within {@code radius}. */
    static List<Entity> hostiles(Entity player, double radius) {
        List<Entity> found = new ArrayList<>();
        for (Entity e : Minecraft.getInstance().level.entitiesForRendering()) {
            if (hostileMob(e) && e.distanceToSqr(player) < radius * radius) {
                found.add(e);
            }
        }
        return found;
    }

    static @Nullable Entity nearestHostile(Entity player, double radius) {
        Entity best = null;
        double bestD = radius * radius;
        for (Entity e : Minecraft.getInstance().level.entitiesForRendering()) {
            if (hostileMob(e)) {
                double d = e.distanceToSqr(player);
                if (d < bestD) {
                    bestD = d;
                    best = e;
                }
            }
        }
        return best;
    }

    // ---- what the planner is allowed

    static Abilities abilities(Minecraft mc) {
        LocalPlayer player = mc.player;
        Abilities ab = new Abilities();
        boolean creative = player.getAbilities().instabuild;
        ab.canBreak = !settings.breaking.equals("none");
        ab.mayBreak = (state, pos) -> mayBreak(mc, state, pos);
        ab.whyNotBreak = (state, pos) -> whyNotBreak(mc, state, pos);
        ab.breakTicks = (state, pos) -> Inv.breakTicks(player, state, pos);
        // no pillars in the hall - but out of the water: in a flooded shaft of its own by the hall (round F, a fresh room in
        // the trial's aquifer) it bobbed for minutes, the shore out of reach without a block or two under it
        boolean outOfWater = current instanceof MoveTasks.Surface;
        ab.placeBlocks = settings.place && (outOfWater || !HallTasks.inHall(mc)) ? Inv.throwawayCount(player) : 0;
        ab.parkour = settings.parkour;
        ab.diagonalUp = Walker.diagUp && Walker.stepFace && Walker.stepLine;
        if (outOfWater) {
            ab.maxUnderwater = 32; // swimming for air: the nearest air, however far under (no worse than staying)
        }
        ab.canSprint = settings.sprint && (creative || player.getFoodData().getFoodLevel() > 6);
        ab.elevatorRange = NookworksConfig.ELEVATOR_RANGE.getAsInt();
        if (player.getAbilities().invulnerable) {
            ab.safeFall = 256;
            ab.maxFall = 256;
        } else {
            ab.safeFall = 3.0;
            ab.maxFall = 3.0 + Math.max(0.0, player.getHealth() - 12.0);
            if (Inv.find(player, s -> s.is(Items.WATER_BUCKET)) >= 0 && settings.reflexes) {
                ab.maxFall = Math.max(ab.maxFall, 24.0); // the bucket landing
            }
            if (HallTasks.inHall(mc)) {
                var hall = HallTasks.rulesHall(mc);
                // the end wall's row, above the floor's layer, is rock to it: past it the section before lies dug out
                // and the row before the section under way: the section before it lies dug out to the floor beyond it,
                // and walking down by the new section's stair it slipped off that edge too (z 118, 2026-11-22)
                var dig = HallTasks.running;
                int edge = dig != null && dig.index < hall.moves.size() && hall.sections.size() > 1
                        ? hall.moves.get(dig.index).section() * hall.sectionLength - 1 : -1;
                ab.wall = p -> (hall.along(p) == -1 || hall.along(p) == edge) && !hall.doorway(p) && p.getY() > hall.box.y1() + 2;
            }
            // the hall's grounds only for the hall's own work: after the room, a goto to the surface from its way in
            // was kept below y 63 - it dug 26 blocks along the grounds' floor and failed (solo trial 2, 2026-12-10)
            var walk = BotRules.keepToHall(HallTasks.running != null || HallTasks.holdsToGrounds(current)
                    || queue.stream().anyMatch(HallTasks::holdsToGrounds)) ? HallTasks.walkBounds(mc) : null;
            ab.boundsWhat = "the hall's grounds";
            BlockPos at = Walker.feetCell(player);
            if (walk != null && walk.isInside(at)) {
                ab.bounds = walk; // in the hall's own places, it keeps to them: no way through the caves beside it
            } else if (walk != null && walk.inflatedBy(4).isInside(at)) {
                // just out of them (a fight, a fall to the wall's far side): bounds that take in where it stands, to get back
                ab.bounds = new net.minecraft.world.level.levelgen.structure.BoundingBox(Math.min(walk.minX(), at.getX()),
                        Math.min(walk.minY(), at.getY() - 1), Math.min(walk.minZ(), at.getZ()), Math.max(walk.maxX(), at.getX()),
                        Math.max(walk.maxY(), at.getY() + 2), Math.max(walk.maxZ(), at.getZ()));
            }
            if (HallTasks.nearHall(mc)) {
                // in and round the hall no drop is a way down: it took an 11-block one by a dug-out section, fell further
                // and died (2026-11-21); on its way back after a death, by the sections dug before, again (2026-11-22)
                ab.maxFall = 3.0;
            }
        }
        long now = Minecraft.getInstance().level.getGameTime();
        Walker.seenEmpty.values().removeIf(at -> now - at > 2400);
        if (!Walker.seenEmpty.isEmpty()) {
            java.util.Set<BlockPos> empty = new java.util.HashSet<>(Walker.seenEmpty.keySet());
            java.util.function.Predicate<BlockPos> seen = p -> empty.contains(p);
            ab.wall = ab.wall == null ? seen : ab.wall.or(seen);
        }
        if (!settings.ghost.isEmpty()) {
            java.util.Set<BlockPos> ghost = new java.util.HashSet<>(settings.ghost);
            ab.ghost = p -> ghost.contains(p);
        }
        Walker.shunned.values().removeIf(at -> now - at > 2400);
        for (BlockPos cell : Walker.shunned.keySet()) {
            ab.avoid.add(new Abilities.Avoid(Vec3.atBottomCenterOf(cell), 0.7, 200.0));
        }
        // the flooded pockets it nearly drowned in are walls to the planner (as a cost, it still walked through one on its way
        // to another move and stuck there three times, 2026-11-22) - but for getting out of one it is in
        if (!HallTasks.wetZones.isEmpty() && !HallTasks.nearWetZone(Walker.feetCell(player))) {
            java.util.function.Predicate<BlockPos> wet = HallTasks::wetWall;
            ab.wall = ab.wall == null ? wet : ab.wall.or(wet);
        }
        for (Entity e : Minecraft.getInstance().level.entitiesForRendering()) {
            if (e instanceof Enemy && e.isAlive() && e.distanceToSqr(player) < 32 * 32) {
                ab.avoid.add(new Abilities.Avoid(e.position(), e instanceof Creeper ? 7.0 : 4.5, e instanceof Creeper ? 80.0 : 25.0));
                if (e instanceof Creeper) {
                    ab.avoid.add(new Abilities.Avoid(e.position(), BotRules.CREEPER_KEEP_OFF, BotRules.CREEPER_KEEP_OFF_COST));
                }
            }
        }
        return ab;
    }

    /** The blocks it set down itself (a build's, a seal, a floor), and which: what is still there may be taken up again. */
    private static final java.util.LinkedHashMap<BlockPos, net.minecraft.world.level.block.Block> ownBlocks = new java.util.LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<BlockPos, net.minecraft.world.level.block.Block> eldest) {
            return this.size() > 8192;
        }
    };

    /** A block it has just set down (WorkTasks.Build). */
    static void setDownOwn(BlockPos pos, BlockState state) {
        ownBlocks.put(pos.immutable(), state.getBlock());
    }

    /** Whether the block there is one it set down itself and is still there. */
    static boolean ownBlock(BlockPos pos, BlockState state) {
        return ownBlocks.get(pos) == state.getBlock() && !state.isAir();
    }

    /** What may stand in its own way's room and be cleared out of it: ground, rock, gravel and sand fallen in, a block of
     *  the kinds it fills with (cobblestone, dirt), one it set down itself - not a chest, a door, a bed or a build's block. */
    private static boolean clearableFromWay(BlockState state, BlockPos pos) {
        return natural(state) || ownBlock(pos, state) || state.getBlock().asItem() instanceof net.minecraft.world.item.BlockItem
                && Inv.throwaway(new ItemStack(state.getBlock())) || state.is(Tags.BlockItems.GRAVELS.block()) || state.is(BlockTags.SAND);
    }

    /** Whether the walker may break this block on its way: natural ground and rock by default, never a build. */
    static boolean mayBreak(Minecraft mc, BlockState state, BlockPos pos) {
        if (state.hasBlockEntity() || state.is(BlockTags.BEDS) || state.getDestroySpeed(mc.level, pos) < 0) {
            return false;
        }
        if (regrowing(pos) != null) {
            return false; // it came back after its third break: dug no more (solo trial 2's 27-minute loop)
        }
        // its own stair or tunnel: what stands in it now is in its way out, and is cleared whatever the hall's rules say -
        // in solo trial 1 the hall's seals shut the stair it had dug down to it, and no order, not even "set break any",
        // got it out (2026-12-09)
        if (!settings.breaking.equals("none") && WayBook.ways(mc).onWay(pos) && clearableFromWay(state, pos)) {
            return true;
        }
        // a block it set down itself may be taken up again - but not one holding water or lava back
        if (!settings.breaking.equals("none") && ownBlock(pos, state) && !dev.nookworks.dev.bot.Hall.wetBy(mc.level, pos)) {
            return true;
        }
        var hall = HallTasks.active;
        if (hall != null && (settings.dry || HallTasks.nearWetZone(pos)) && HallTasks.inHall(mc) && dev.nookworks.dev.bot.Hall.wetBy(mc.level, pos)) {
            return false; // the dry dig: nothing next to water or lava is opened, on its way either
        }
        if (hall != null && !hall.mayDig(pos) && HallTasks.inHall(mc)) {
            return false; // a hall under way: its walls, ceiling and floor are kept whole (out of it, it may dig back in)
        }
        if (!settings.breaking.equals("none") && walker.scaffold.contains(pos) && state.getBlock().asItem() instanceof net.minecraft.world.item.BlockItem
                && Inv.throwaway(new ItemStack(state.getBlock()))) {
            return true; // a pillar or bridge block of its own still there: no wall to it (boxed in by its own pillars in a
                         // doorway, every goto failed for an hour, 2026-10-22)
        }
        return switch (settings.breaking) {
            case "any" -> true;
            case "natural" -> natural(state) && !BotRules.underBuild(mc.level, pos, Bot::natural);
            default -> false;
        };
    }

    /** Why {@link #mayBreak} says no to a block, in a few words, for a failed search's message (its branches in turn). */
    static String whyNotBreak(Minecraft mc, BlockState state, BlockPos pos) {
        String name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        if (state.hasBlockEntity() || state.is(BlockTags.BEDS)) {
            return "someone's " + name;
        }
        if (state.getDestroySpeed(mc.level, pos) < 0) {
            return name + ", unbreakable";
        }
        String back = regrowing(pos);
        if (back != null) {
            return name + " came back after three breaks: " + back;
        }
        var hall = HallTasks.active;
        if (hall != null && (settings.dry || HallTasks.nearWetZone(pos)) && HallTasks.inHall(mc) && dev.nookworks.dev.bot.Hall.wetBy(mc.level, pos)) {
            return "kept dry: water or lava beside " + name;
        }
        if (hall != null && !hall.mayDig(pos) && HallTasks.inHall(mc)) {
            return "the hall's walls, ceiling and floor";
        }
        return switch (settings.breaking) {
            case "natural" -> !natural(state) ? (state.is(Tags.BlockItems.ORES.block()) ? "an ore, " + name : "not natural ground, " + name)
                    : "someone's build over " + name;
            case "none" -> "breaking is off";
            default -> name;
        };
    }

    /** Natural ground and rock the walker may dig through on its way. Not ores: those are mined on purpose (a path
     *  through them would break them and leave what they drop behind). The ground is 26.3's #substrate_overworld: its
     *  #dirt is dirt, coarse and rooted dirt only - grass blocks, podzol and mycelium are #grass_blocks, with mud and moss
     *  besides (the main session, 2026-11-23). */
    static boolean natural(BlockState state) {
        if (state.is(Tags.BlockItems.ORES.block())) {
            return false;
        }
        return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER)
                || state.is(BlockTags.SUBSTRATE_OVERWORLD)
                || state.is(BlockTags.SAND) || state.is(Tags.BlockItems.GRAVELS.block())
                || state.is(Tags.BlockItems.NETHERRACKS.block()) || state.is(Tags.BlockItems.END_STONES.block()) || state.is(BlockTags.SNOW)
                || state.is(BlockTags.LEAVES) || state.is(net.minecraft.world.level.block.Blocks.CLAY);
    }

    // ---- commands

    /** A {@code bot ...} line from AgentInput. Throws on a bad command (written to agent_output as failed). */
    public static void command(Minecraft mc, String[] a) {
        if (!ENABLED || mc.player == null) {
            throw new IllegalStateException("no player");
        }
        if (a.length == 0) {
            throw new IllegalArgumentException("bot what?");
        }
        boolean now = a[0].equals("now");
        if (now) {
            a = Arrays.copyOfRange(a, 1, a.length);
            if (beforeBatch != null) {
                stopBefore(mc, beforeBatch);
            } else {
                stopAll(mc);
            }
        }
        LocalPlayer player = mc.player;
        String[] args = a;
        Task task = switch (a[0]) {
            // what depends on the world as it will be when the job starts (a field the till before it makes, where a
            // player has got to, the nearest mob) is looked at then: checked when the line was read, a plant queued
            // after a till was refused at once, as no farmland was there yet (2026-10-22)
            case "goto" -> later(String.join(" ", args), () -> MoveTasks.goTo(mc, args));
            case "come" -> later("come " + a[1], () -> MoveTasks.goTo(mc, new String[] {"goto", "player", args[1], "2"}));
            case "follow" -> new MoveTasks.Follow(a[1], a.length > 2 ? Double.parseDouble(a[2]) : 3.0);
            case "flee" -> {
                Entity threat = nearestHostile(player, 32.0);
                Vec3 from = threat != null ? threat.position() : player.position();
                yield new MoveTasks.Flee(from, a.length > 1 ? Double.parseDouble(a[1]) : 16.0);
            }
            // walking by the learned policy of NookAI's eyes (tools/vision/bc.py live): policy X Y Z [TICKS]
            case "policy" -> new PolicyTask(pos(a, 1), a.length > 4 ? Integer.parseInt(a[4]) : 1200);
            // the planner's way, the policy's feet: policywalk X Y Z (the walker's plain steps driven by the policy)
            case "policywalk" -> new PolicyTask.HandsOff(MoveTasks.goTo(mc, new String[] {"goto", a[1], a[2], a[3]}),
                    a.length > 4 && a[4].equals("steer"));
            case "collect" -> new MoveTasks.Collect(a.length > 1 ? Double.parseDouble(a[1]) : 8.0, a.length > 2 ? item(a[2]) : null);
            case "mine" -> new WorkTasks.Mine(WorkTasks.blocks(a[1]), a.length > 2 ? Integer.parseInt(a[2]) : 1,
                    a.length > 3 ? Integer.parseInt(a[3]) : 32);
            case "place" -> new WorkTasks.Build(List.of(WorkTasks.target(a[1], pos(a, 2))), "place " + a[1]);
            case "build" -> WorkTasks.buildFile(mc, a);
            case "cleanup" -> new WorkTasks.Cleanup();
            case "stairdown" -> later(String.join(" ", args), () -> DigTasks.stairDown(args));
            case "tunnel" -> later(String.join(" ", args), () -> DigTasks.tunnel(args));
            case "excavate" -> {
                if (a.length > 1 && (a[1].equals("plan") || a[1].equals("wet"))) {
                    HallTasks.command(mc, args);
                    yield null;
                }
                yield later(String.join(" ", args), () -> HallTasks.command(mc, args));
            }
            case "protect" -> {
                HallTasks.Protect.command(mc, args);
                yield null;
            }
            case "ways" -> {
                var ways = WayBook.ways(mc);
                if (a.length > 1 && a[1].equals("record")) {
                    // a way it walks, kept as it goes (bot ways record NAME, then a goto, then bot ways stop): from the
                    // house to its stair's top, so the trips home go by it too (from 39 off, too far to join the stair)
                    if (a.length < 3 || ways.all().containsKey(a[2])) {
                        throw new IllegalArgumentException("ways record NAME (a name not used yet)");
                    }
                    recording = a[2];
                    recordedAt = null;
                    event("ways", "recording " + recording + " from " + Walker.feetCell(player).toShortString());
                    yield null;
                }
                if (a.length > 1 && a[1].equals("stop")) {
                    if (recording != null) {
                        recordWay(mc, player);
                        WayBook.save(mc);
                        var cells = ways.all().get(recording);
                        event("ways", recording + " kept: " + (cells == null ? 0 : cells.size()) + " cells");
                    }
                    recording = null;
                    yield null;
                }
                if (a.length > 1 && a[1].equals("clear")) {
                    if (a.length > 2) {
                        ways.remove(a[2]);
                    } else {
                        ways.clear();
                    }
                    WayBook.save(mc);
                }
                List<String> list = new ArrayList<>();
                for (var e : ways.all().entrySet()) {
                    var cells = e.getValue();
                    list.add(e.getKey() + " " + cells.get(0).toShortString() + " -> " + cells.get(cells.size() - 1).toShortString() + " (" + cells.size() + ")");
                }
                event("ways", list.isEmpty() ? "none" : String.join(" | ", list));
                yield null;
            }
            case "till" -> later(String.join(" ", args), () -> FarmTasks.till(mc, args));
            case "plant" -> later(String.join(" ", args), () -> FarmTasks.plant(mc, args));
            case "harvest" -> new FarmTasks.Harvest(a.length > 1 ? Integer.parseInt(a[1]) : 8);
            case "useon" -> new FarmTasks.UseOn(item(a[1]), pos(a, 2));
            case "explore" -> {
                List<String> rest = new ArrayList<>(Arrays.asList(a).subList(1, a.length));
                boolean stay = rest.remove("stay");
                yield new ExploreTasks.Explore(rest.size() > 0 ? Integer.parseInt(rest.get(0)) : 96,
                        rest.size() > 1 ? Integer.parseInt(rest.get(1)) : 24, stay);
            }
            case "findmob" -> {
                ExploreTasks.findMob(mc, a[1], a.length > 2 ? Integer.parseInt(a[2]) : 48);
                yield null;
            }
            case "fish" -> {
                if (Inv.find(player, st -> st.is(Items.FISHING_ROD)) < 0 && !player.getAbilities().instabuild) {
                    queue.addLast(new Crafting.Craft(Items.FISHING_ROD, 1)); // no rod: one made first
                }
                yield new FishTasks.Fish(a.length > 1 ? Integer.parseInt(a[1]) : 10);
            }
            case "craft" -> new Crafting.Craft(item(a[1]), a.length > 2 ? Integer.parseInt(a[2]) : 1);
            case "smelt" -> new ItemTasks.Smelt(item(a[1]), a.length > 2 ? Integer.parseInt(a[2]) : 1, a.length > 3 ? item(a[3]) : null);
            case "eat" -> new ItemTasks.Eat(false);
            case "equip" -> new ItemTasks.Equip();
            case "hold" -> new ItemTasks.Hold(item(a[1]));
            case "give" -> new ItemTasks.Give(a[1], a.length > 2 && !a[2].equals("all") ? item(a[2]) : null,
                    a.length > 3 ? Integer.parseInt(a[3]) : Integer.MAX_VALUE);
            case "drop" -> new ItemTasks.Drop(item(a[1]), a.length > 2 ? a[2] : "all");
            case "deposit" -> new ItemTasks.Deposit(pos(a, 1), a.length > 4 ? a[4] : "all");
            case "withdraw" -> new ItemTasks.Withdraw(pos(a, 1), item(a[4]), a.length > 5 ? Integer.parseInt(a[5]) : 64);
            case "attack" -> later(String.join(" ", args), () -> FightTasks.attack(mc, args.length > 1 ? args[1] : "hostile"));
            case "sleep" -> new FightTasks.Sleep();
            case "look" -> new MoveTasks.Look(Vec3.atCenterOf(pos(a, 1)), null);
            case "lookat" -> new MoveTasks.Look(null, a[1]);
            case "say" -> new MoveTasks.Say(String.join(" ", Arrays.copyOfRange(a, 1, a.length)));
            case "chat" -> {
                // said at once, not queued: a line while a long job runs (a "say" waited behind the night's dig for good)
                player.connection.sendChat(String.join(" ", Arrays.copyOfRange(a, 1, a.length)));
                yield null;
            }
            case "wait" -> new MoveTasks.Wait(Integer.parseInt(a[1]));
            case "stop" -> {
                stopAll(mc);
                yield null;
            }
            case "pause" -> {
                paused = true;
                yield null;
            }
            case "resume" -> {
                paused = false;
                yield null;
            }
            case "respawn" -> {
                player.respawn();
                yield null;
            }
            case "store" -> {
                settings.store = a[1].equals("off") ? null : pos(a, 1);
                event("store", settings.store == null ? "off" : settings.store.toShortString());
                yield null;
            }
            case "home" -> {
                settings.home = a[1].equals("off") ? null : pos(a, 1);
                if (settings.home != null) {
                    HomeTasks.setPlans(mc, a, 4);
                } else {
                    HomeTasks.plans.clear();
                    HomeTasks.doors.clear();
                }
                event("home", settings.home == null ? "off" : settings.home.toShortString() + " (" + HomeTasks.plans.size() + " plans, "
                        + HomeTasks.doors.size() + " doors)");
                yield null;
            }
            case "pen" -> {
                settings.pen = a[1].equals("off") ? null : pos(a, 1);
                event("pen", settings.pen == null ? "off" : settings.pen.toShortString());
                yield null;
            }
            case "guard", "farm", "stock" -> {
                if (settings.home == null && !a[0].equals("stock")) {
                    throw new IllegalArgumentException("no home (bot home X Y Z [FILE OX OY OZ])");
                }
                Task t = a[0].equals("guard") ? HomeTasks.guard(mc) : a[0].equals("farm") ? HomeTasks.farm(mc) : HomeTasks.stock(mc);
                if (t == null) {
                    event(a[0], "nothing to do (or nothing to do it with)");
                }
                yield t;
            }
            case "companion" -> {
                settings.companion = a[1].equals("off") ? null : a[1];
                if (current instanceof Companion) {
                    current.cancel(mc);
                    current = null;
                }
                event("companion", settings.companion == null ? "off" : "keeping " + a[1] + " company");
                yield null;
            }
            case "set" -> {
                set(a[1], a[2]);
                yield null;
            }
            case "state" -> {
                writeState(mc);
                yield null;
            }
            case "scan" -> {
                Scan.scan(mc, a.length > 1 ? Integer.parseInt(a[1]) : 24);
                yield null;
            }
            case "find" -> {
                Scan.find(mc, WorkTasks.blocks(a[1]), a.length > 2 ? Integer.parseInt(a[2]) : 48);
                yield null;
            }
            case "path" -> {
                Scan.path(mc, Goal.at(pos(a, 1)));
                yield null;
            }
            default -> throw new IllegalArgumentException("unknown bot command " + a[0]);
        };
        if (task != null) {
            int want = settings.eat ? mealsFor(mc, player, a) : 0;
            if (want > 0) {
                queue.addLast(new FoodTasks.Prep(want, a[0], player.blockPosition()));
            }
            queue.addLast(task);
        }
    }

    /** Meals a job asked for wants in the bag before it starts (FoodRules.mealsFor): the job's kind and length read from
     *  its line, dusk from the clock (away from home). */
    private static int mealsFor(Minecraft mc, LocalPlayer player, String[] a) {
        int size = 0;
        int radius = 0;
        try {
            switch (a[0]) {
                case "stairdown" -> size = a.length > 1 ? Math.max(0, player.getBlockY() - Integer.parseInt(a[1])) : 16;
                case "tunnel" -> size = a.length > 2 ? Integer.parseInt(a[2]) : 16;
                case "excavate" -> size = 400;
                case "mine" -> radius = a.length > 3 ? Integer.parseInt(a[3]) : 32;
                default -> {
                }
            }
        } catch (NumberFormatException e) {
            size = 16;
        }
        if (a[0].equals("excavate") && a.length > 1 && (a[1].equals("plan") || a[1].equals("wet") || a[1].equals("door"))) {
            return 0;
        }
        long time = Math.floorMod(mc.level.getDefaultClockTime(), 24000L);
        boolean dusk = time >= 11000 && time < 13000 && (settings.home == null || !settings.home.closerThan(player.blockPosition(), 32));
        if (dusk && (a[0].equals("goto") || a[0].equals("follow"))) {
            // a walk at dusk is "going out" only away from home: none with no home known, none on the way home
            BlockPos to = null;
            try {
                to = a[0].equals("goto") && a.length >= 3 ? (a.length >= 4 ? pos(a, 1) : new BlockPos(Integer.parseInt(a[1]), player.getBlockY(),
                        Integer.parseInt(a[2]))) : null;
            } catch (RuntimeException e) {
                to = null;
            }
            dusk = settings.home != null && to != null && !settings.home.closerThan(to, 32)
                    && to.distSqr(settings.home) > player.blockPosition().distSqr(settings.home);
        }
        return dev.nookworks.dev.bot.FoodRules.mealsFor(a[0], size, radius, dusk);
    }

    /** A job made when its turn comes (a bad one fails then, saying why), from a line read now. */
    private static Task later(String what, java.util.function.Supplier<Task> make) {
        return new Later(what, make);
    }

    /** Stands in the queue for a job made when its turn comes; once made, the job takes its place (so a fight is a
     *  fight to the reflexes, a walk a walk). */
    static final class Later implements Task {
        private final String what;
        private final java.util.function.Supplier<Task> make;

        Later(String what, java.util.function.Supplier<Task> make) {
            this.what = what;
            this.make = make;
        }

        @Override
        public String describe() {
            return this.what;
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            Task made;
            try {
                made = this.make.get();
            } catch (IllegalArgumentException e) {
                fail(e.getMessage());
                return Result.FAILED;
            }
            if (current == this) {
                current = made;
            }
            return made.tick(mc, c);
        }

        @Override
        public void cancel(Minecraft mc) {
        }
    }

    /** What was queued, and under way, when the bridge began reading the call now being read (its #batch line): what a
     *  bot now in that call drops. Its own lines before the now stay (they were lost: settings, chat, 2026-11-21). */
    private static java.util.@Nullable Set<Task> beforeBatch;

    /** The bridge has begun reading a call's commands (tools/mcwin.ps1 agent). */
    public static void batchBegins() {
        java.util.Set<Task> s = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        if (current != null) {
            s.add(current);
        }
        s.addAll(queue);
        beforeBatch = s;
    }

    /** A now's stop: the jobs from before this call (under way and queued) dropped; the call's own kept, in order. */
    private static void stopBefore(Minecraft mc, java.util.Set<Task> old) {
        if (current != null && old.contains(current)) {
            current.cancel(mc);
            current = null;
            walker.stop(mc);
            mlg = 0;
            controls.stopMoving();
            controls.stopTurning();
        }
        queue.removeIf(old::contains);
        reflexTasks.removeIf(old::contains);
        if (!HallTasks.digging(current) && queue.stream().noneMatch(HallTasks::digging)) {
            HallTasks.active = null;
        }
        old.clear();
    }

    static void stopAll(Minecraft mc) {
        Walker.handsOff = false;
        beforeBatch = null;
        if (current != null) {
            current.cancel(mc);
        }
        HallTasks.active = null;
        current = null;
        queue.clear();
        reflexTasks.clear();
        walker.stop(mc);
        mlg = 0;
        controls.stopMoving();
        controls.stopTurning();
    }

    private static void set(String key, String value) {
        boolean on = value.equals("on") || value.equals("true");
        switch (key) {
            case "break" -> {
                if (!List.of("none", "natural", "any").contains(value)) {
                    throw new IllegalArgumentException("break none|natural|any");
                }
                settings.breaking = value;
            }
            case "place" -> settings.place = on;
            case "parkour" -> settings.parkour = on;
            case "sprint" -> settings.sprint = on;
            case "reflexes" -> settings.reflexes = on;
            case "defend" -> settings.defend = on;
            case "eat" -> settings.eat = on;
            case "cleanup" -> settings.cleanup = on;
            case "onfail" -> settings.dropOnFail = value.equals("drop");
            case "dusk" -> settings.dusk = on;
            case "chores" -> settings.chores = on;
            case "nightout" -> settings.nightOut = on;
            case "comeback" -> settings.comeback = on;
            case "dry" -> settings.dry = on;
            case "uptrips" -> settings.upTrips = on;
            case "handsync" -> HumanHands.sync = on;
            case "stepface" -> Walker.stepFace = on;
            case "stepline" -> Walker.stepLine = on;
            case "diagup" -> Walker.diagUp = on;
            case "hands" -> {
                HandsWatch.Mode mode = HandsWatch.Mode.parse(value);
                if (mode == null) {
                    throw new IllegalArgumentException("hands auto|human|script");
                }
                if (HumanHands.on() && mode == HandsWatch.Mode.SCRIPT) {
                    event("hands", "given back: " + HumanHands.counts());
                }
                if (settings.hands != HandsWatch.Mode.HUMAN && mode == HandsWatch.Mode.HUMAN) {
                    HumanHands.resetCounts();
                }
                if (mode != settings.hands) {
                    HumanHands.WATCH.reset(); // (heard afresh: the first answer, or two seconds of none, says)
                }
                settings.hands = mode;
            }
            case "throw" -> settings.throwJunk = on;
            case "keep" -> {
                settings.keep.clear();
                if (!value.equals("none")) {
                    for (String id : value.split(",")) {
                        settings.keep.add(item(id.contains(":") ? id : "minecraft:" + id));
                    }
                }
            }
            case "food" -> settings.foodStock = Integer.parseInt(value);
            case "turn" -> controls.turnSpeed = Float.parseFloat(value);
            // a phantom floor for the planner over X Y Z (to X2 Y2 Z2): the eyes' test (bot set ghost -21,1,97,-19,1,98)
            case "ghost" -> {
                settings.ghost.clear();
                if (!value.equals("off")) {
                    String[] n = value.split(",");
                    BlockPos p1 = new BlockPos(Integer.parseInt(n[0]), Integer.parseInt(n[1]), Integer.parseInt(n[2]));
                    BlockPos p2 = n.length >= 6 ? new BlockPos(Integer.parseInt(n[3]), Integer.parseInt(n[4]), Integer.parseInt(n[5])) : p1;
                    for (BlockPos p : BlockPos.betweenClosed(p1, p2)) {
                        settings.ghost.add(p.immutable());
                    }
                }
            }
            default -> throw new IllegalArgumentException("unknown setting " + key);
        }
    }

    static BlockPos pos(String[] a, int at) {
        if (a.length < at + 3) {
            throw new IllegalArgumentException(a[0] + " needs X Y Z");
        }
        return new BlockPos((int) Math.floor(Double.parseDouble(a[at])), (int) Math.floor(Double.parseDouble(a[at + 1])),
                (int) Math.floor(Double.parseDouble(a[at + 2])));
    }

    static Item item(String id) {
        Identifier key = Identifier.parse(id);
        Item item = BuiltInRegistries.ITEM.getValue(key);
        if (item == Items.AIR && !key.getPath().equals("air")) {
            throw new IllegalArgumentException("no item " + id);
        }
        return item;
    }

    // ---- files

    static Path dir() {
        return Minecraft.getInstance().gameDirectory.toPath();
    }

    /** One line of bot_events.txt. */
    static void event(String type, String detail) {
        String line = new Json().put("tick", tick).put("type", type).put("detail", detail) + "\n";
        try {
            Files.writeString(dir().resolve("bot_events.txt"), line, StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (IOException e) {
            Nookworks.LOGGER.warn("[bot] cannot write an event: {}", e.toString());
        }
        Nookworks.LOGGER.info("[bot] {}: {}", type, detail);
    }

    @SubscribeEvent
    static void onChat(ClientChatReceivedEvent event) {
        if (!ENABLED) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (event instanceof ClientChatReceivedEvent.Player said && mc.getConnection() != null) {
            var info = mc.getConnection().getPlayerInfo(event.getSender());
            String from = info != null ? info.getProfile().name() : "?";
            String words = said.getPlayerChatMessage().decoratedContent().getString();
            boolean mine = mc.player != null && from.equals(mc.player.getName().getString());
            // a person's words, one JSON line each: what the agent watches for (its own lines are "said")
            event(mine ? "said" : "talk", from + ": " + words);
            return;
        }
        event("chat", event.getMessage().getString());
    }

    static void writeState(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        Json j = new Json();
        j.put("tick", tick);
        j.put("x", player.getX()).put("y", player.getY()).put("z", player.getZ());
        j.put("yaw", player.getYRot()).put("pitch", player.getXRot());
        j.put("dimension", player.level().dimension().identifier().toString());
        j.put("health", player.getHealth()).put("food", player.getFoodData().getFoodLevel())
                .put("saturation", player.getFoodData().getSaturationLevel()).put("air", player.getAirSupply())
                .put("xpLevel", player.experienceLevel);
        j.put("onGround", player.onGround()).put("inWater", player.isInWater()).put("dead", player.isDeadOrDying());
        j.put("gamemode", mc.gameMode.getPlayerMode().getName());
        j.put("dayTime", mc.level.getDefaultClockTime() % 24000);
        j.put("screen", mc.gui.screen() == null ? "" : mc.gui.screen().getClass().getSimpleName());
        Inventory inv = player.getInventory();
        j.put("selected", inv.getSelectedSlot());
        j.put("hands", (settings.hands == HandsWatch.Mode.AUTO ? "auto: " : "")
                + (HumanHands.on() ? "human (" + HumanHands.counts() + ")" : "script")
                + (settings.hands == HandsWatch.Mode.SCRIPT ? "" : HumanHands.WATCH.answering() ? "" : ", the model silent"));
        List<String> items = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty()) {
                items.add(new Json().put("slot", i).put("id", BuiltInRegistries.ITEM.getKey(s.getItem()).toString())
                        .put("count", s.getCount()).put("damage", s.isDamageableItem() ? s.getDamageValue() : 0).toString());
            }
        }
        j.raw("inventory", Json.array(items));
        List<String> worn = new ArrayList<>();
        for (var slot : new net.minecraft.world.entity.EquipmentSlot[] {net.minecraft.world.entity.EquipmentSlot.HEAD,
                net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.entity.EquipmentSlot.LEGS,
                net.minecraft.world.entity.EquipmentSlot.FEET, net.minecraft.world.entity.EquipmentSlot.OFFHAND}) {
            ItemStack s = player.getItemBySlot(slot);
            if (!s.isEmpty()) {
                worn.add(Json.str(slot.getName() + ":" + BuiltInRegistries.ITEM.getKey(s.getItem())));
            }
        }
        j.raw("worn", Json.array(worn));
        j.put("task", current == null ? "" : current.describe()).put("queued", queue.size()).put("paused", paused).put("crouches", crouches)
                .put("underground", HallTasks.underground(mc, player));
        j.put("walker", walker.state().name()).put("stepsLeft", walker.remaining());
        var step = walker.current();
        j.put("step", step == null ? "" : step.toString());
        j.put("lastFailure", lastFailure == null ? "" : lastFailure);
        HitResult hit = mc.hitResult;
        if (hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK) {
            BlockState s = player.level().getBlockState(b.getBlockPos());
            j.put("lookingAt", BuiltInRegistries.BLOCK.getKey(s.getBlock()) + " " + b.getBlockPos().toShortString());
        } else if (hit instanceof EntityHitResult e) {
            j.put("lookingAt", e.getEntity().getType().toShortString() + " " + e.getEntity().getName().getString());
        } else {
            j.put("lookingAt", "");
        }
        List<Entity> around = new ArrayList<>();
        for (Entity e : Minecraft.getInstance().level.entitiesForRendering()) {
            if (e != player && e.distanceToSqr(player) <= 24 * 24) {
                around.add(e);
            }
        }
        around.sort(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(player))); // the nearest: in a room full of frames a zombie went untold
        List<String> near = new ArrayList<>();
        for (Entity e : around.subList(0, Math.min(24, around.size()))) {
            Json ej = new Json().put("id", e.getId()).put("type", e.getType().toShortString()).put("name", e.getName().getString())
                    .put("x", e.getX()).put("y", e.getY()).put("z", e.getZ()).put("dist", e.distanceTo(player))
                    .put("hostile", e instanceof Enemy);
            if (e instanceof LivingEntity living) {
                ej.put("health", living.getHealth());
            }
            if (e instanceof Enemy) {
                ej.put("inSight", player.hasLineOfSight(e)); // what it saw, kept in a trial's samples (round I)
            }
            if (e instanceof net.minecraft.world.entity.item.ItemEntity item) {
                ej.put("item", BuiltInRegistries.ITEM.getKey(item.getItem().getItem()) + " x" + item.getItem().getCount());
            }
            near.add(ej.toString());
        }
        j.raw("entities", Json.array(near));
        j.put("settings", "break=" + settings.breaking + " place=" + settings.place + " parkour=" + settings.parkour
                + " sprint=" + settings.sprint + " reflexes=" + settings.reflexes + " defend=" + settings.defend
                + " eat=" + settings.eat + " cleanup=" + settings.cleanup + " onfail=" + (settings.dropOnFail ? "drop" : "go") + " dusk=" + settings.dusk + " chores=" + settings.chores
                + " store=" + (settings.store == null ? "" : settings.store.toShortString())
                + " home=" + (settings.home == null ? "" : settings.home.toShortString() + " plans=" + HomeTasks.plans.size())
                + " pen=" + (settings.pen == null ? "" : settings.pen.toShortString()) + " nightout=" + settings.nightOut
                + " comeback=" + settings.comeback + " dry=" + settings.dry + " keep=" + settings.keep.size()
                + " food=" + settings.foodStock + " turn=" + controls.turnSpeed);
        try {
            Path tmp = dir().resolve("bot_state.json.tmp");
            Files.writeString(tmp, j.toString(), StandardCharsets.UTF_8);
            Files.move(tmp, dir().resolve("bot_state.json"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            // the file is busy being read: next time
        }
    }

    static String name(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    static String id(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).toString();
    }
}

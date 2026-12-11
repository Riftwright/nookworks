package dev.nookworks.client.dev.bot;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import dev.nookworks.dev.bot.path.Goal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Fighting, and sleeping the night through. */
final class FightTasks {
    private FightTasks() {}

    /** {@code attack hostile} (the nearest hostile mob), {@code attack ID} (the nearest of a kind), or a player's name. */
    static Task attack(Minecraft mc, String spec) {
        LocalPlayer me = mc.player;
        Entity target = null;
        if (spec.equals("hostile")) {
            target = Bot.nearestHostile(me, 24.0);
        } else if (spec.contains(":")) {
            // any kind, those in water too (fish: cod, salmon, squid), within 48; the nearest seen at all said if further
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(spec))
                    .orElseThrow(() -> new IllegalArgumentException("no entity type " + spec));
            double best = Double.MAX_VALUE;
            Entity nearest = null;
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e.getType() == type && e.isAlive() && e.distanceToSqr(me) < best) {
                    best = e.distanceToSqr(me);
                    nearest = e;
                }
            }
            if (nearest == null) {
                throw new IllegalArgumentException("nothing to attack: no " + spec + " in sight (none loaded round the player)");
            }
            if (best > 48 * 48) {
                throw new IllegalArgumentException("nothing to attack: the nearest " + spec + " is " + (int) Math.sqrt(best)
                        + " blocks off, at " + nearest.blockPosition().toShortString() + " (go nearer first)");
            }
            target = nearest;
        } else {
            target = MoveTasks.player(mc, spec);
            if (target == null) {
                throw new IllegalArgumentException("nothing to attack: no player " + spec
                        + " (a mob kind needs its id with the namespace, minecraft:cod)");
            }
        }
        if (target == null) {
            throw new IllegalArgumentException("nothing to attack: no hostile mob within 24");
        }
        return new Attack(target.getUUID(), 56.0);
    }

    /**
     * Fights one mob until it dies: walks within reach, turns to it, strikes with the best weapon each time the swing has
     * come back to full strength - from a jump when it can, for the critical hit. Gives up if it runs off too far.
     */
    static final class Attack implements Task {
        final UUID target;
        private final double giveUp;
        private @Nullable BlockPos heading;
        private int ticks;
        private int hits;
        /** With the human hands: ticks in reach since the model's last strike (two seconds and the walker's hands strike). */
        private int handsWait;

        Attack(UUID target, double giveUp) {
            this.target = target;
            this.giveUp = giveUp;
        }

        @Override
        public String describe() {
            return "fight (" + this.hits + " hits)";
        }

        private @Nullable Entity find(Minecraft mc) {
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e.getUUID().equals(this.target)) {
                    return e;
                }
            }
            return null;
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            LocalPlayer me = mc.player;
            Entity e = this.find(mc);
            if (e == null || !e.isAlive() || e instanceof LivingEntity l && l.isDeadOrDying()) {
                Bot.walker.stop(mc);
                return Result.DONE;
            }
            double d = me.distanceTo(e);
            if (d > this.giveUp || ++this.ticks > 2400) {
                Bot.walker.stop(mc);
                Bot.fail("it got away");
                return Result.FAILED;
            }
            if (HallTasks.active != null && this.hits == 0 && this.ticks > 400) {
                // digging the hall: one it cannot get at (up a hole in the ceiling, behind rock) is left - chased for two
                // minutes, it was hit from behind and killed (2026-11-21)
                Bot.walker.stop(mc);
                Bot.fail("cannot get at it");
                return Result.FAILED;
            }
            double reach = me.entityInteractionRange();
            Vec3 aim = e.getBoundingBox().getCenter().add(0, e.getBbHeight() * 0.2, 0);
            // in the hall's places it fights from where it is: no chase out of them, no stepping in or jumping for the
            // falling strike by the dug-out edges (it fought its way 4 out into the cave beside the hall, 2026-11-22)
            var walk = HallTasks.walkBounds(mc);
            boolean hall = walk != null && walk.isInside(Walker.feetCell(me));
            if (hall && d > reach - 0.4 && !walk.isInside(e.blockPosition())) {
                Bot.walker.stop(mc);
                Bot.fail("outside the hall");
                return Result.FAILED;
            }
            if (d > reach - 0.4 && HomeTasks.leashed(mc) && !HomeTasks.inside(mc, e.blockPosition())) {
                Bot.walker.stop(mc);
                return Result.DONE; // in for the night, the mob outside and out of reach: left (going after it was going out)
            }
            if (d > reach - 0.4) {
                BlockPos at = e.blockPosition();
                if (this.heading == null || this.heading.distManhattan(at) > 1 || Bot.walker.state() != Walker.State.MOVING
                        && Bot.walker.state() != Walker.State.PLANNING) {
                    this.heading = at;
                    Bot.walker.go(Goal.near(at, 1.5));
                }
                Bot.walker.tick(mc, c);
                if (d < 6) {
                    c.lookAt(me, aim);
                }
                c.sprint = !hall;
                return Result.RUNNING;
            }
            if (this.heading != null) {
                Bot.walker.stop(mc);
                this.heading = null;
            }
            int weapon = Inv.bestWeapon(me);
            // with the human hands the model aims, changes to the weapon and presses; its press strikes only this mob,
            // with the crosshair on it (stage D). Two seconds in reach without a press and the walker's own hands strike.
            com.google.gson.JsonObject act = null;
            if (HumanHands.on() && this.handsWait <= 40) {
                act = HumanHands.aim(mc, me, c, aim, true, false, weapon >= 0 ? Inv.toHotbar(mc, weapon) : -1, false);
                if (act != null) {
                    HumanHands.aimTicks++;
                }
                if (++this.handsWait > 40) {
                    HumanHands.forced++;
                }
            }
            if (act == null) {
                if (weapon >= 0) {
                    Inv.hold(mc, weapon);
                }
                c.lookAt(me, aim);
            }
            // step in a little if it backs off; keep facing it
            c.forward = d > reach - 0.9 && !hall;
            float strength = me.getAttackStrengthScale(0.5F);
            boolean critReady = !me.onGround() && me.getDeltaMovement().y < -0.08 && !me.isInWater() && !me.onClimbable();
            if (me.onGround() && strength > 0.7F && !(e instanceof Player) && !me.isInWater() && !hall) {
                c.jump = true; // for the falling strike
            }
            boolean on = act == null ? Controls.looking(me, aim, 18.0F)
                    : HumanHands.pressed(act, 0) && Controls.looking(me, aim, (float) Math.max(6.0, Math.toDegrees(Math.atan2(e.getBbWidth() * 0.6, d))));
            if (on && strength >= 0.95F && (critReady || me.onGround() && strength >= 1.0F && (act != null || this.ticks % 4 == 0)
                    || me.isInWater())) {
                Acts.attack(mc, e);
                this.hits++;
                if (act != null) {
                    HumanHands.clicks++;
                    HumanHands.swungAt = me.tickCount;
                    this.handsWait = 0;
                }
            }
            return Result.RUNNING;
        }

        @Override
        public void cancel(Minecraft mc) {
            Bot.walker.stop(mc);
        }
    }

    /** Whether a step that way (degrees off the view: 180 back, 90 right, -90 left) would go over an edge of more than 2,
     *  or into the open air of one (the cell 0.9 on from the feet). */
    static boolean dropAt(Minecraft mc, LocalPlayer me, float off) {
        double yaw = Math.toRadians(me.getYRot() + off);
        double bx = me.getX() - Math.sin(yaw) * 0.9;
        double bz = me.getZ() + Math.cos(yaw) * 0.9;
        BlockPos feet = BlockPos.containing(bx, me.getY() + 0.01, bz);
        for (int down = 1; down <= 3; down++) {
            BlockPos p = feet.below(down);
            if (!mc.level.getBlockState(p).getCollisionShape(mc.level, p).isEmpty() || !mc.level.getFluidState(p).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    static boolean dropBehind(Minecraft mc, LocalPlayer me) {
        return dropAt(mc, me, 180.0F);
    }

    /** Whether the swing reaches the box now (the eyes to its nearest point, within the reach less a little). */
    static boolean inReach(LocalPlayer me, net.minecraft.world.phys.AABB box) {
        Vec3 eye = me.getEyePosition();
        Vec3 near = new Vec3(Math.clamp(eye.x, box.minX, box.maxX), Math.clamp(eye.y, box.minY, box.maxY), Math.clamp(eye.z, box.minZ, box.maxZ));
        return eye.distanceTo(near) <= me.entityInteractionRange() - 0.1;
    }

    /** The gap between two bodies, level. */
    static double gap(net.minecraft.world.phys.AABB a, net.minecraft.world.phys.AABB b) {
        double gx = Math.max(0.0, Math.max(a.minX - b.maxX, b.minX - a.maxX));
        double gz = Math.max(0.0, Math.max(a.minZ - b.maxZ, b.minZ - a.maxZ));
        return Math.hypot(gx, gz);
    }

    /** What kind of foe it is, for its weight in a fight (BotRules.mobWeight). */
    static dev.nookworks.dev.bot.BotRules.Foe foe(Entity e) {
        if (e instanceof net.minecraft.world.entity.monster.Phantom || e instanceof net.minecraft.world.entity.monster.Vex) {
            return dev.nookworks.dev.bot.BotRules.Foe.FLYER;
        }
        if (e instanceof net.minecraft.world.entity.monster.skeleton.AbstractSkeleton) {
            return dev.nookworks.dev.bot.BotRules.Foe.ARCHER;
        }
        if (e instanceof net.minecraft.world.entity.monster.Witch) {
            return dev.nookworks.dev.bot.BotRules.Foe.CASTER;
        }
        if (e instanceof net.minecraft.world.entity.monster.spider.CaveSpider || e instanceof LivingEntity l && l.isBaby()) {
            return dev.nookworks.dev.bot.BotRules.Foe.QUICK;
        }
        return dev.nookworks.dev.bot.BotRules.Foe.MELEE;
    }

    /**
     * A foe that comes in to hit - a zombie, a spider, a drowned - or a skeleton, fought as a player fights (round M,
     * BotRules.stance chose it; BotRules.mobMove): the fight weapon held (BotRules.fightWeapon, a sword over a slow axe)
     * and the view on the foe throughout; a blow only with the swing back to full, struck at a sprint from the edge of
     * reach so the foe is thrown back; while the swing comes back out of its reach, round it sideways, or standing; never
     * a jump for the falling blow (in the air it came on into a zombie's reach and took four hits, round L). At an
     * archer it comes in dodging side to side, a shield up while it draws if it has one. A shield in the off hand is
     * raised while a foe is close and the swing not ready. It does not follow one into water, out of the house at night
     * or out of a hall's grounds. The nearest foe in reach is taken next once one dies, or one nearer by much; a creeper
     * is the reflexes' (BotRules.stance). Its fight is logged as a "fight" event: blows, health lost, metres, degrees
     * turned and per metre, ticks stood.
     */
    static final class MobFight implements Task {
        private static final int GIVE_UP = 1200;
        private int id;
        UUID uuid;
        private String what;
        private int ticks;
        private int hits;
        private int kills;
        private float startHealth = -1.0F;
        private float lastHealth;
        private float taken;
        private int side = 1;
        private int sideAt;
        private boolean shield;
        private int flyerAway;
        private final MoveTasks.FlightLog log = new MoveTasks.FlightLog("fight");

        MobFight(Entity foe) {
            this.aim(foe);
        }

        private void aim(Entity foe) {
            this.id = foe.getId();
            this.uuid = foe.getUUID();
            this.what = name(foe);
        }

        private static String name(Entity e) {
            return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
        }

        /** The mob fought now (it may change: the next one once one dies). */
        int target() {
            return this.id;
        }

        @Override
        public String describe() {
            return "fight a " + this.what + " (" + this.hits + " blows)";
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            LocalPlayer me = mc.player;
            if (this.startHealth < 0.0F) {
                this.startHealth = me.getHealth();
                this.lastHealth = this.startHealth;
                Bot.walker.stop(mc);
            }
            this.taken += Math.max(0.0F, this.lastHealth - me.getHealth());
            this.lastHealth = me.getHealth();
            this.ticks++;
            this.log.measure(mc);
            Entity e = mc.level.getEntity(this.id);
            if (!(e instanceof LivingEntity foe) || !foe.isAlive() || foe.isDeadOrDying()) {
                if (e instanceof LivingEntity dead && dead.isDeadOrDying()) {
                    this.kills++;
                }
                Entity next = this.next(me, null, 6.0);
                if (next == null) {
                    return this.end(mc, c, this.kills > 0 ? "killed it" : "it is gone");
                }
                this.aim(next);
                return Result.RUNNING;
            }
            Entity nearer = this.next(me, foe, 4.0);
            if (nearer != null && nearer.distanceTo(me) < foe.distanceTo(me) - 1.5) {
                this.aim(nearer); // one come nearer by much: it first
                return Result.RUNNING;
            }
            double d = me.distanceTo(foe);
            if (this.ticks > GIVE_UP || d > 20.0) {
                return this.end(mc, c, d > 20.0 ? "it went off" : "given up");
            }
            int weapon = Inv.fightWeapon(me);
            if (weapon >= 0) {
                Inv.hold(mc, weapon);
            }
            var box = foe.getBoundingBox();
            boolean inReach = inReach(me, box);
            boolean ready = me.getAttackStrengthScale(0.5F) >= 0.95F;
            if (ready && !inReach) {
                // the swing back and another in reach, this one not: that one (two zombies: the one at its side hit it)
                for (Entity o : Bot.hostiles(me, 5.0)) {
                    if (o != foe && !(o instanceof net.minecraft.world.entity.monster.Creeper) && o.isAlive() && inReach(me, o.getBoundingBox())
                            && me.hasLineOfSight(o)) {
                        this.aim(o);
                        return Result.RUNNING;
                    }
                }
            }
            double gap = gap(me.getBoundingBox(), box);
            boolean archer = foe instanceof net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
            boolean flyer = foe(foe) == dev.nookworks.dev.bot.BotRules.Foe.FLYER;
            // a flyer out of reach a second: gone up (or round), and the fight with it over - it comes down again, and is
            // struck then (it was chased for 30 s over 83 m: trial 5)
            this.flyerAway = flyer && !inReach && d > 4.5 ? this.flyerAway + 1 : 0;
            if (this.flyerAway > dev.nookworks.dev.bot.BotRules.FLYER_LET_GO) {
                return this.end(mc, c, "it flew up");
            }
            Vec3 aim = box.getCenter();
            c.lookAt(me, aim);
            c.stopMoving();
            var move = dev.nookworks.dev.bot.BotRules.mobMove(gap, inReach, ready, dev.nookworks.dev.bot.BotRules.MOB_REACH, flyer);
            // held where it is: not into water after a drowned, not out of the house at night, not out of a hall's grounds
            var walk = HallTasks.walkBounds(mc);
            boolean stay = foe.isInWater() && !me.isInWater() || HomeTasks.leashed(mc) && !HomeTasks.inside(mc, foe.blockPosition())
                    || walk != null && walk.isInside(Walker.feetCell(me)) && !walk.isInside(foe.blockPosition());
            if (move == dev.nookworks.dev.bot.BotRules.MobMove.CLOSE && stay) {
                move = dev.nookworks.dev.bot.BotRules.MobMove.HOLD;
            }
            boolean facing = Controls.looking(me, aim, 25.0F);
            boolean hasShield = me.getOffhandItem().is(net.minecraft.world.item.Items.SHIELD);
            boolean drawing = archer && foe.isUsingItem();
            if (this.ticks - this.sideAt > (archer ? 12 : 40)) {
                this.sideAt = this.ticks;
                this.side = -this.side; // side to side: at an archer each draw, round a foe now and then
            }
            switch (move) {
                case CLOSE -> {
                    boolean slow = archer && drawing && hasShield;
                    c.forward = facing && !dropAt(mc, me, 0.0F);
                    c.sprint = c.forward && !slow && me.getFoodData().getFoodLevel() > 6;
                    c.jump = me.onGround() && me.horizontalCollision && c.forward;
                    if (archer && d > 4.0) {
                        this.strafe(mc, me, c);
                    }
                }
                case STRIKE -> {
                    if (Controls.looking(me, aim, 20.0F)) {
                        Acts.attack(mc, foe);
                        this.hits++;
                    }
                    c.forward = me.isSprinting();
                    c.sprint = me.isSprinting();
                }
                case BACK, CIRCLE -> {
                    if (!this.stepAway(mc, me, foe, c)) {
                        if (move == dev.nookworks.dev.bot.BotRules.MobMove.BACK) {
                            c.back = true;
                            c.sneak = dropBehind(mc, me);
                        } else {
                            this.strafe(mc, me, c);
                        }
                    }
                }
                case HOLD -> {
                }
            }
            this.raise(mc, hasShield && move != dev.nookworks.dev.bot.BotRules.MobMove.STRIKE
                    && (!ready && gap < dev.nookworks.dev.bot.BotRules.MOB_REACH + 1.2 || drawing && d > 3.0));
            return Result.RUNNING;
        }

        /**
         * With another foe close besides this one (within 5), the step that keeps furthest from the nearest of them while
         * the swing comes back (BotRules.stepAway), or standing; false with this one alone (its back and round as before).
         */
        private boolean stepAway(Minecraft mc, LocalPlayer me, Entity foe, Controls c) {
            java.util.List<Entity> near = new java.util.ArrayList<>();
            for (Entity o : Bot.hostiles(me, 5.0)) {
                if (o.isAlive() && foe(o) != dev.nookworks.dev.bot.BotRules.Foe.FLYER) {
                    near.add(o);
                }
            }
            if (!near.contains(foe)) {
                near.add(foe);
            }
            if (near.size() < 2) {
                return false;
            }
            double[] dx = new double[near.size()];
            double[] dz = new double[near.size()];
            for (int i = 0; i < near.size(); i++) {
                dx[i] = near.get(i).getX() - me.getX();
                dz[i] = near.get(i).getZ() - me.getZ();
            }
            float[] steps = dev.nookworks.dev.bot.BotRules.STEP_AWAY;
            boolean[] open = new boolean[steps.length];
            for (int i = 0; i < steps.length; i++) {
                open[i] = !dropAt(mc, me, steps[i]);
            }
            int i = dev.nookworks.dev.bot.BotRules.stepAway(me.getYRot(), dx, dz, open);
            if (i >= 0) {
                float off = steps[i];
                c.back = Math.abs(off) > 100.0F;
                c.right = off > 10.0F;
                c.left = off < -10.0F;
            }
            return true;
        }

        /** A step sideways, the side changed where it would go over an edge (and none if both would). */
        private void strafe(Minecraft mc, LocalPlayer me, Controls c) {
            if (dropAt(mc, me, this.side * 90.0F)) {
                this.side = -this.side;
                if (dropAt(mc, me, this.side * 90.0F)) {
                    return;
                }
            }
            c.right = this.side > 0;
            c.left = this.side < 0;
        }

        /** The nearest hostile but creepers (and {@code not}) within {@code radius} and in sight. */
        private @Nullable Entity next(LocalPlayer me, @Nullable Entity not, double radius) {
            Entity best = null;
            double bestD = radius;
            for (Entity e : Bot.hostiles(me, radius)) {
                if (e != not && !(e instanceof net.minecraft.world.entity.monster.Creeper) && me.hasLineOfSight(e) && e.distanceTo(me) < bestD) {
                    bestD = e.distanceTo(me);
                    best = e;
                }
            }
            return best;
        }

        private void raise(Minecraft mc, boolean up) {
            if (up != this.shield) {
                this.shield = up;
                mc.options.keyUse.setDown(up);
            }
        }

        private Result end(Minecraft mc, Controls c, String how) {
            this.raise(mc, false);
            Bot.walker.stop(mc);
            c.stopMoving();
            this.log.said(String.format(java.util.Locale.ROOT, "%s, %d killed, %d blow%s, %.1f damage taken", how, this.kills, this.hits,
                    this.hits == 1 ? "" : "s", this.taken), "fight a " + this.what);
            return how.startsWith("given") ? Result.FAILED : Result.DONE;
        }

        @Override
        public void cancel(Minecraft mc) {
            this.raise(mc, false);
            this.log.said(String.format(java.util.Locale.ROOT, "put aside, %d killed, %d blows, %.1f damage taken", this.kills, this.hits,
                    this.taken), "fight a " + this.what);
            Bot.walker.stop(mc);
            Bot.controls.stopMoving();
        }
    }

    /**
     * A creeper fought as a player fights one (round L, BotRules.stance chose it): the best weapon held and the view on
     * it throughout, in at a sprint and a blow from the edge of reach, held off while the swing comes back, and once it
     * hisses never in - a blow if the swing is ready and it is in reach, else back out past the 7 at which its fuse goes
     * out (BotRules.creeperMove). Backing toward a drop it crouches, as a player does at an edge, so as not to go over;
     * a shield in the off hand is raised while it hisses and the swing is not ready. Killed, it picks up the gunpowder.
     * Its fight is logged as a "fight" event (ticks, blows, health lost, metres, degrees turned and per metre, ticks stood).
     */
    static final class CreeperFight implements Task {
        private static final int GIVE_UP = 900;
        private final int id;
        private int ticks;
        private int hits;
        private float startHealth = -1.0F;
        private float lastHealth;
        private float taken;
        private int killedAt = -1;
        private @Nullable Task pick;
        private boolean shield;
        private final MoveTasks.FlightLog log = new MoveTasks.FlightLog("fight");

        CreeperFight(Entity creeper) {
            this.id = creeper.getId();
        }

        @Override
        public String describe() {
            return "fight a creeper (" + this.hits + " blows)";
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            LocalPlayer me = mc.player;
            if (this.startHealth < 0.0F) {
                this.startHealth = me.getHealth();
                this.lastHealth = this.startHealth;
                Bot.walker.stop(mc);
            }
            this.taken += Math.max(0.0F, this.lastHealth - me.getHealth());
            this.lastHealth = me.getHealth();
            this.ticks++;
            if (this.pick != null) {
                // the gunpowder it dropped, a few seconds at most
                Result r = this.pick.tick(mc, c);
                if (r != Result.RUNNING || this.ticks - this.killedAt > 160) {
                    this.pick.cancel(mc);
                    return this.end(mc, c, "killed it");
                }
                return Result.RUNNING;
            }
            this.log.measure(mc);
            Entity e = mc.level.getEntity(this.id);
            if (e instanceof net.minecraft.world.entity.monster.Creeper dying && dying.isDeadOrDying() || this.killedAt >= 0) {
                if (this.killedAt < 0) {
                    this.killedAt = this.ticks;
                    this.raise(mc, false);
                }
                c.stopMoving();
                if (this.ticks - this.killedAt >= 6) {
                    this.pick = new MoveTasks.Collect(8.0, net.minecraft.world.item.Items.GUNPOWDER);
                }
                return Result.RUNNING;
            }
            if (!(e instanceof net.minecraft.world.entity.monster.Creeper creeper) || !creeper.isAlive()) {
                return this.end(mc, c, "it is gone (blown up, or out of range)");
            }
            double d = me.distanceTo(creeper);
            if (this.ticks > GIVE_UP || d > 16.0) {
                return this.end(mc, c, d > 16.0 ? "it went off" : "given up");
            }
            int weapon = Inv.fightWeapon(me);
            if (weapon >= 0) {
                Inv.hold(mc, weapon);
            }
            var box = creeper.getBoundingBox();
            boolean inReach = inReach(me, box);
            boolean ready = me.getAttackStrengthScale(0.5F) >= 0.95F;
            boolean lit = creeper.getSwellDir() > 0 || creeper.getSwelling(1.0F) > 0.0F;
            Vec3 aim = box.getCenter();
            c.lookAt(me, aim);
            c.stopMoving();
            var move = dev.nookworks.dev.bot.BotRules.creeperMove(d, inReach, ready, lit);
            boolean facing = Controls.looking(me, aim, 25.0F);
            switch (move) {
                case CLOSE -> {
                    c.forward = facing;
                    c.sprint = facing && me.getFoodData().getFoodLevel() > 6;
                    c.jump = me.onGround() && me.horizontalCollision && c.forward;
                }
                case STRIKE -> {
                    if (Controls.looking(me, aim, 20.0F)) {
                        Acts.attack(mc, creeper);
                        this.hits++;
                    }
                    c.forward = me.isSprinting();
                    c.sprint = me.isSprinting();
                }
                case BACK -> {
                    c.back = true;
                    c.sneak = dropBehind(mc, me);
                }
                case HOLD -> {
                }
            }
            this.raise(mc, lit && move != dev.nookworks.dev.bot.BotRules.CreeperMove.STRIKE && d < 6.0
                    && me.getOffhandItem().is(net.minecraft.world.item.Items.SHIELD));
            return Result.RUNNING;
        }


        /** The shield up (the use key held, as ItemTasks holds it for a bow) or down. */
        private void raise(Minecraft mc, boolean up) {
            if (up != this.shield) {
                this.shield = up;
                mc.options.keyUse.setDown(up);
            }
        }

        private Result end(Minecraft mc, Controls c, String how) {
            this.raise(mc, false);
            Bot.walker.stop(mc);
            c.stopMoving();
            this.log.said(String.format(java.util.Locale.ROOT, "%s, %d blow%s, %.1f damage taken", how, this.hits, this.hits == 1 ? "" : "s",
                    this.taken), "fight a creeper");
            return how.startsWith("killed") ? Result.DONE : how.startsWith("given") ? Result.FAILED : Result.DONE;
        }

        @Override
        public void cancel(Minecraft mc) {
            this.raise(mc, false);
            if (this.pick != null) {
                this.pick.cancel(mc);
            }
            this.log.said("put aside, " + this.hits + " blows", "fight a creeper");
            Bot.walker.stop(mc);
            Bot.controls.stopMoving();
        }
    }

    /** Sleeps in the nearest bed (walking to it), until morning. */
    static final class Sleep implements Task, Bot.ScreenTask {
        private @Nullable BlockPos bed;
        private @Nullable Goal goal;
        private int tries;
        private int asleep;

        @Override
        public String describe() {
            return this.asleep > 0 ? "asleep" : "go to bed";
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            LocalPlayer me = mc.player;
            if (me.isSleeping()) {
                this.asleep++;
                return Result.RUNNING;
            }
            if (this.asleep > 0) {
                return Result.DONE; // woken: morning
            }
            if (this.bed == null) {
                this.bed = Scan.nearest(mc, s -> s.is(BlockTags.BEDS), 32, java.util.Set.of());
                if (this.bed == null) {
                    Bot.fail("no bed within 32");
                    return Result.FAILED;
                }
                this.goal = new WorkTasks.ReachGoal(this.bed);
                Bot.walker.go(this.goal);
            }
            if (Bot.walker.state() != Walker.State.DONE) {
                if (!Bot.walker.isFor(this.goal)) {
                    Bot.walker.go(this.goal);
                }
                Bot.walker.tick(mc, c);
                if (Bot.walker.state() == Walker.State.FAILED) {
                    Bot.fail("cannot get to the bed");
                    return Result.FAILED;
                }
                return Result.RUNNING;
            }
            if (!ItemTasks.useBlock(mc, c, this.bed, ++this.tries)) {
                Bot.fail("could not sleep (not night, or monsters near)");
                return Result.FAILED;
            }
            if (this.tries > 60) {
                Bot.fail("could not sleep (not night, or monsters near)");
                return Result.FAILED;
            }
            return Result.RUNNING;
        }

        @Override
        public void cancel(Minecraft mc) {
            Bot.walker.stop(mc);
        }
    }

    static boolean hostile(Entity e) {
        return e instanceof Enemy;
    }
}

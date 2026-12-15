package dev.nookworks.client.dev.bot;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import dev.nookworks.dev.bot.FoodRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;

/**
 * NookAI's food sense (dev tooling, the agent bot): the user's six points of 2026-12-09 ({@link FoodRules}). Raw meat,
 * fish and potatoes cooked at a pause; mushroom stew made from what it carries or picks up on its way; food taken from
 * the chests it knows when it runs short (the cheap, never the precious); and before a long or dangerous job, the meals
 * the job wants made ready and a full bar eaten first.
 */
final class FoodTasks {
    private FoodTasks() {}

    /** When it last said it was getting food ready (once in ten minutes at most, not before every job). */
    private static long saidAt = -100000;
    /** When each way of getting food last came to nothing (not tried again for two minutes). */
    private static long cookFailedAt = -100000;
    private static long stewFailedAt = -100000;
    private static long chestsFailedAt = -100000;
    /** Mushrooms passed over (out of reach, failed). */
    private static final Set<BlockPos> mushroomSkip = new HashSet<>();

    static int raw(LocalPlayer p) {
        return Inv.count(p, HomeTasks::isRaw);
    }

    static int mushrooms(LocalPlayer p) {
        return Inv.count(p, s -> s.is(Items.BROWN_MUSHROOM) || s.is(Items.RED_MUSHROOM));
    }

    /** Whether it can cook: fuel, and a furnace or smoker near, one in the bag, or the stone for one. */
    static boolean canCook(Minecraft mc, LocalPlayer p) {
        if (ItemTasks.bestFuel(p) < 0) {
            return false;
        }
        return Inv.find(p, s -> s.is(Items.FURNACE) || s.is(Items.SMOKER)) >= 0
                || Inv.count(p, s -> s.is(ItemTags.STONE_CRAFTING_MATERIALS)) >= 8
                || Scan.nearest(mc, ItemTasks::isFurnace, 24, java.util.Set.of()) != null;
    }

    private static long cookCheckedAt = -100000;
    private static boolean cookCached;

    /** As {@link #canCook}, the furnace near looked for once in five seconds at most (asked when it is starving). */
    static boolean canCookCached(Minecraft mc, LocalPlayer p) {
        long now = mc.level.getGameTime();
        if (now - cookCheckedAt > 100 || now < cookCheckedAt) {
            cookCheckedAt = now;
            cookCached = canCook(mc, p);
        }
        return cookCached;
    }

    /** Whether it can make stew: a brown and a red mushroom, and a bowl or the planks for bowls. */
    static boolean canStew(LocalPlayer p) {
        return Inv.count(p, s -> s.is(Items.BROWN_MUSHROOM)) > 0 && Inv.count(p, s -> s.is(Items.RED_MUSHROOM)) > 0
                && (Inv.count(p, s -> s.is(Items.BOWL)) > 0 || HallTasks.woodUnits(p) >= 3);
    }

    /** Raw food in the bag cooked: the kind there is most of, all of it (up to 16). */
    static Task cook(LocalPlayer p) {
        Item most = null;
        int n = 0;
        for (Item raw : HomeTasks.RAW) {
            int k = Inv.count(p, s -> s.is(raw));
            if (k > n) {
                n = k;
                most = raw;
            }
        }
        // a furnace of its own set down here when it has one or the stone, before a walk to one far off (round F: 60 m
        // there and back down a stair for two steaks)
        boolean own = Inv.find(p, s -> s.is(Items.FURNACE)) >= 0 || Inv.count(p, s -> s.is(ItemTags.STONE_CRAFTING_MATERIALS)) >= 8;
        return new ItemTasks.Smelt(most, Math.min(16, n), null, own ? 10 : 24);
    }

    /** Stew from the mushrooms it carries, bowls made first if it has too few. */
    static Task stew(LocalPlayer p) {
        int brown = Inv.count(p, s -> s.is(Items.BROWN_MUSHROOM));
        int red = Inv.count(p, s -> s.is(Items.RED_MUSHROOM));
        int bowls = Inv.count(p, s -> s.is(Items.BOWL));
        int n = Math.min(brown, red);
        List<java.util.function.Supplier<Task>> steps = new ArrayList<>();
        if (bowls < n) {
            steps.add(() -> new Crafting.Craft(Items.BOWL, 1)); // (four a craft)
        }
        int make = Math.min(n, Math.max(bowls, 4));
        steps.add(() -> new Crafting.Craft(Items.MUSHROOM_STEW, make));
        return new FarmTasks.Chain("make mushroom stew", steps);
    }

    /** The chests and barrels it knows near: the store, those round it and home, and any within twelve blocks. */
    static List<BlockPos> chests(Minecraft mc, LocalPlayer p) {
        return chests(mc, p, null);
    }

    /** As {@link #chests(Minecraft, LocalPlayer)}, those round {@code from} too: where it was asked (in round F's food
     *  scene the furnace's crafting took it 25 blocks off, and the chest by where it stood was never looked in). */
    static List<BlockPos> chests(Minecraft mc, LocalPlayer p, @Nullable BlockPos from) {
        List<BlockPos> out = new ArrayList<>();
        java.util.function.Consumer<BlockPos> look = centre -> {
            for (BlockPos q : BlockPos.betweenClosed(centre.offset(-12, -4, -12), centre.offset(12, 4, 12))) {
                var be = mc.level.getBlockEntity(q);
                if (be instanceof BaseContainerBlockEntity && !(be instanceof AbstractFurnaceBlockEntity) && !out.contains(q)) {
                    out.add(q.immutable());
                }
            }
        };
        if (Bot.settings.store != null) {
            out.add(Bot.settings.store);
            look.accept(Bot.settings.store);
        }
        if (Bot.settings.home != null && Bot.settings.home.closerThan(p.blockPosition(), 64)) {
            look.accept(Bot.settings.home);
        }
        look.accept(p.blockPosition());
        if (from != null) {
            look.accept(from);
        }
        long now = mc.level.getGameTime();
        HallTasks.gaveNothing.values().removeIf(at -> now - at > 72000);
        out.removeIf(HallTasks.gaveNothing::containsKey);
        out.removeIf(q -> !q.closerThan(p.blockPosition(), 48));
        BlockPos at = p.blockPosition();
        out.sort(java.util.Comparator.comparingDouble(q -> q.distSqr(at)));
        return out.size() > 4 ? new ArrayList<>(out.subList(0, 4)) : out;
    }

    /** What it takes from a chest, short of {@code want} meals: the cheap and plain food it will eat (raw only if it can
     *  cook it), and mushrooms and bowls for stew - never the precious, nor more than it wants. */
    static boolean wanted(Minecraft mc, LocalPlayer p, ItemStack s, int want, boolean canCook) {
        int meals = Inv.meals(p) + (canCook ? raw(p) : 0);
        if (Inv.nutrition(s) > 0 && !s.is(Items.BROWN_MUSHROOM) && !s.is(Items.RED_MUSHROOM)) {
            String id = BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
            // (raw chicken does harm as it is, not cooked: taken to cook like the rest of the raw meat)
            return Inv.nutrition(s) >= 4 || HomeTasks.isRaw(s) ? FoodRules.take(FoodRules.worth(id, Inv.count(p, x -> x.is(s.getItem()))),
                    HomeTasks.isRaw(s), Inv.harmful(s) && !HomeTasks.isRaw(s), canCook, meals, want) : false;
        }
        if (s.is(Items.BROWN_MUSHROOM) || s.is(Items.RED_MUSHROOM) || s.is(Items.BOWL)) {
            return meals < want && Inv.count(p, x -> x.is(s.getItem())) < 8;
        }
        return false;
    }

    /** The chests near looked into for food, nearest first, or null with none to look in. */
    static @Nullable Task fromChests(Minecraft mc, LocalPlayer p, int want, @Nullable BlockPos from) {
        List<BlockPos> chests = chests(mc, p, from);
        if (chests.isEmpty()) {
            return null;
        }
        boolean canCook = FoodRules.cookable(canCook(mc, p), mc.level.getGameTime() - cookFailedAt);
        List<java.util.function.Supplier<Task>> steps = new ArrayList<>();
        for (BlockPos at : chests) {
            steps.add(() -> Inv.meals(mc.player) >= want ? new MoveTasks.Wait(1)
                    : new ItemTasks.TakeWhat(at, st -> wanted(mc, mc.player, st, want, canCook), "food"));
        }
        return new FarmTasks.Chain("food from the chests near", steps);
    }

    /**
     * The next thing to do toward {@code want} meals, or null when there is nothing more it can do: the raw food in the
     * bag cooked, stew made, the chests near looked into - then what the chests gave cooked or stewed in turn.
     */
    static @Nullable Task nextStep(Minecraft mc, LocalPlayer p, int want, Set<String> tried, @Nullable BlockPos from) {
        if (Inv.meals(p) >= want) {
            return null;
        }
        long now = mc.level.getGameTime();
        for (int round = 1; round <= 2; round++) {
            if (tried.add("cook" + round) && raw(p) > 0 && FoodRules.cookable(canCook(mc, p), now - cookFailedAt)) {
                return cook(p);
            }
            if (tried.add("stew" + round) && canStew(p) && now - stewFailedAt > 2400) {
                return stew(p);
            }
            if (round == 1 && tried.add("chests") && now - chestsFailedAt > 2400) {
                Task t = fromChests(mc, p, want, from);
                if (t != null) {
                    return t;
                }
            }
        }
        return null;
    }

    /** Whether cooking or stew came to nothing in the last two minutes (the food watch does not start them again). */
    static boolean cookResting(Minecraft mc) {
        return mc.level.getGameTime() - cookFailedAt <= FoodRules.REST;
    }

    static boolean stewResting(Minecraft mc) {
        return mc.level.getGameTime() - stewFailedAt <= 2400;
    }

    /** Notes a step that came to nothing, so it is not tried again for a while. */
    static void failed(Minecraft mc, Task step) {
        long now = mc.level.getGameTime();
        String d = step.describe();
        if (step instanceof ItemTasks.Smelt) {
            cookFailedAt = now;
        } else if (d.startsWith("make mushroom stew")) {
            stewFailedAt = now;
        } else if (d.startsWith("food from the chests")) {
            chestsFailedAt = now;
        }
    }

    /**
     * Before a long or dangerous job (FoodRules.mealsFor): the meals it wants made ready - cooked, stewed, taken from the
     * chests near where it was asked - and a full bar eaten, the meals counted again after that meal, then back to where
     * its job begins (the job is about that place). Said once in a while (「先にご飯用意するね」). Never fails: short of
     * food after all it says so in the events and the job goes on.
     * <p>Where the job begins is where it stood when the prep began: for a job queued behind another, where that one left
     * it. In solo trial 2 (2026-12-10) the prep for {@code excavate ahead}, queued behind a stair down, went back up to
     * where the two were asked and the hall was laid out there, the stair for nothing.
     */
    static final class Prep implements Task, Bot.Wrapper, Bot.ScreenTask {
        private final int want;
        private final String job;
        private final Set<String> tried = new HashSet<>();
        private @Nullable Task leg;
        private boolean started;
        private int eats;
        private int mealsAtStart;
        /** Where it was asked (the chests round it looked into too). */
        private final BlockPos from;
        /** Where its job begins: where it stood when this began. */
        private @Nullable BlockPos begin;
        private boolean again;
        private boolean back;
        /** The meals it had when it was done (-1 not yet): what its "done" says. */
        private int had = -1;

        Prep(int want, String job, BlockPos from) {
            this.want = want;
            this.job = job;
            this.from = from.immutable();
        }

        @Override
        public @Nullable Task inner() {
            return this.leg;
        }

        @Override
        public String describe() {
            // what it has once done, not what it wanted ("done food ready for stairdown (3 meals)" with none, solo trial 2)
            return (this.had < 0 ? "food ready for " + this.job + " (" + this.want + " meals)" : "food for " + this.job + ": " + this.had
                    + " of " + this.want + " meals") + (this.leg == null ? "" : ": " + this.leg.describe());
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            LocalPlayer p = mc.player;
            if (this.leg != null) {
                Result r = this.leg.tick(mc, c);
                if (r == Result.RUNNING) {
                    return r;
                }
                this.leg.cancel(mc);
                if (r == Result.FAILED) {
                    failed(mc, this.leg);
                    Bot.event("food", this.leg.describe() + " came to nothing: " + Bot.lastFailure());
                }
                this.leg = null;
                return Result.RUNNING;
            }
            if (!this.started) {
                this.started = true;
                this.begin = p.blockPosition().immutable();
                this.mealsAtStart = Inv.meals(p);
                if (this.mealsAtStart >= this.want && p.getFoodData().getFoodLevel() >= 18 || p.getAbilities().instabuild) {
                    return Result.DONE; // ready already: nothing said
                }
            }
            Task step = nextStep(mc, p, this.want, this.tried, this.from);
            if (step != null) {
                long now = mc.level.getGameTime();
                if (now - saidAt > 12000) {
                    saidAt = now;
                    p.connection.sendChat("先にご飯用意するね");
                }
                this.leg = step;
                return Result.RUNNING;
            }
            // a full bar before it sets off (it eats what is cheap first) - on land: eating afloat, it sank and had to swim
            // up for air (round F's first walk)
            if (p.getFoodData().getFoodLevel() < 18 && this.eats < 4 && Inv.bestFood(p, false) >= 0 && !Bot.breathless(p)) {
                this.eats++;
                this.leg = new ItemTasks.Eat(false);
                return Result.RUNNING;
            }
            int meals = Inv.meals(p);
            if (meals < this.want && !this.again && this.eats > 0) {
                // what it ate came out of the meals made: once more round the stores (round F: it ate its stew, then set
                // off one short)
                this.again = true;
                this.tried.clear();
                return Result.RUNNING;
            }
            if (!this.back) {
                this.back = true;
                this.had = meals;
                Bot.event("food", "for " + this.job + ": " + meals + " meals (wanted " + this.want + ", " + (meals - this.mealsAtStart >= 0 ? "+" : "")
                        + (meals - this.mealsAtStart) + "), food " + p.getFoodData().getFoodLevel()
                        + (meals < this.want ? " - short: nothing more to cook, stew or take near" : ""));
                BlockPos to = this.begin != null ? this.begin : this.from;
                if (!p.blockPosition().closerThan(to, 4)) {
                    this.leg = new MoveTasks.Goto(dev.nookworks.dev.bot.path.Goal.near(to, 1.5), "back to where its job begins");
                    return Result.RUNNING;
                }
            }
            return Result.DONE;
        }

        @Override
        public void cancel(Minecraft mc) {
            if (this.leg != null) {
                this.leg.cancel(mc);
                this.leg = null;
            }
        }
    }

    /** Food got without a job to prepare for (the food watch): as Prep, without the full bar. */
    static final class Stock implements Task, Bot.Wrapper, Bot.ScreenTask {
        private final int want;
        private final Set<String> tried = new HashSet<>();
        private @Nullable Task leg;
        private @Nullable BlockPos from;

        Stock(int want, Set<String> skip) {
            this.want = want;
            this.tried.addAll(skip);
        }

        @Override
        public @Nullable Task inner() {
            return this.leg;
        }

        @Override
        public String describe() {
            return "food in (" + this.want + " meals)" + (this.leg == null ? "" : ": " + this.leg.describe());
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            if (this.leg != null) {
                Result r = this.leg.tick(mc, c);
                if (r == Result.RUNNING) {
                    return r;
                }
                this.leg.cancel(mc);
                if (r == Result.FAILED) {
                    failed(mc, this.leg);
                    Bot.event("food", this.leg.describe() + " came to nothing: " + Bot.lastFailure());
                }
                this.leg = null;
                return Result.RUNNING;
            }
            if (this.from == null) {
                this.from = mc.player.blockPosition();
            }
            Task step = nextStep(mc, mc.player, this.want, this.tried, this.from);
            if (step == null) {
                return Result.DONE;
            }
            this.leg = step;
            return Result.RUNNING;
        }

        @Override
        public void cancel(Minecraft mc) {
            if (this.leg != null) {
                this.leg.cancel(mc);
                this.leg = null;
            }
        }
    }

    /** A mushroom it passes, picked (few meals: stew later). */
    static @Nullable Task mushroomNear(Minecraft mc, LocalPlayer p) {
        if (!FoodRules.pickMushrooms(Inv.meals(p), mushrooms(p))) {
            return null;
        }
        boolean wantBrown = Inv.count(p, s -> s.is(Items.BROWN_MUSHROOM)) <= Inv.count(p, s -> s.is(Items.RED_MUSHROOM));
        BlockPos at = Scan.nearest(mc, s -> s.is(Blocks.BROWN_MUSHROOM) || s.is(Blocks.RED_MUSHROOM), 5, mushroomSkip);
        if (at == null || Math.abs(at.getY() - p.getBlockY()) > 2) {
            return null;
        }
        boolean brown = mc.level.getBlockState(at).is(Blocks.BROWN_MUSHROOM);
        if (brown != wantBrown && Inv.count(p, s -> s.is(brown ? Items.BROWN_MUSHROOM : Items.RED_MUSHROOM)) >= 4) {
            return null; // enough of that one: the other kind is wanted
        }
        BlockPos pick = at.immutable();
        mushroomSkip.add(pick);
        if (mushroomSkip.size() > 256) {
            mushroomSkip.clear();
        }
        return new FarmTasks.Chain("pick up a " + (brown ? "brown" : "red") + " mushroom at " + pick.toShortString(),
                List.of(() -> new FarmTasks.BreakAt(pick), () -> new MoveTasks.Collect(3.0, brown ? Items.BROWN_MUSHROOM : Items.RED_MUSHROOM)));
    }
}

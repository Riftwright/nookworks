package dev.nookworks.client.dev.bot;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.nookworks.dev.bot.path.Goal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Things in the hands and the bags: crafting, smelting, eating, armour, holding, throwing, chests. */
final class ItemTasks {
    private ItemTasks() {}

    /** A cell beside the player to set a block down in: air, with a floor, not where it stands. */
    static @Nullable BlockPos freeSpot(Minecraft mc) {
        return freeSpot(mc, java.util.Set.of());
    }

    /**
     * A place near to set a block down (a table, a furnace): on firm ground, in sight from the eyes, with room above to
     * use it, not on its own ways (a stair or tunnel it dug) and not one of {@code skip}. Its level first. In round F a
     * furnace went for a cell over a ledge it could not see nor get to, and the meat stayed raw.
     */
    static @Nullable BlockPos freeSpot(Minecraft mc, java.util.Set<BlockPos> skip) {
        BlockPos p = freeSpot(mc, skip, false);
        return p != null ? p : freeSpot(mc, skip, true);
    }

    /**
     * One pass of freeSpot. Never a cell the body reaches into (BotRules.bodyOverlaps: the game refuses a block set down
     * into the player). The second ({@code wider}) reaches 4 out and 2 up or down, lets a block stand over the cell (a
     * table or a furnace opens from its side) and takes a cell on its own ways where what goes down will be taken back
     * (away from home): in a pit or a stairwell it dug, where the first finds nothing (solo trial 2, 2026-12-10).
     */
    private static @Nullable BlockPos freeSpot(Minecraft mc, java.util.Set<BlockPos> skip, boolean wider) {
        LocalPlayer player = mc.player;
        BlockPos feet = player.blockPosition();
        dev.nookworks.dev.bot.Ways ways = WayBook.ways(mc);
        net.minecraft.world.phys.Vec3 eye = player.getEyePosition();
        for (int r = 1; r <= (wider ? 4 : 3); r++) {
            for (int dy : wider ? new int[] {0, -1, 1, -2, 2} : new int[] {0, -1, 1}) {
                // straight out before the corners of each ring: a cell at a corner (diagonal to it) has no side to face
                // it from but by a hair, and one beside a chest was faced from the chest's side - it stood 15 s stuck
                // and gave the place up (trial 5, scene 6)
                for (int sum = r; sum <= 2 * r; sum++)
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r || Math.abs(dx) + Math.abs(dz) != sum) {
                            continue;
                        }
                        BlockPos p = feet.offset(dx, dy, dz);
                        BlockState s = mc.level.getBlockState(p);
                        BlockState below = mc.level.getBlockState(p.below());
                        if (!s.canBeReplaced() || !s.getFluidState().isEmpty() || !below.isFaceSturdy(mc.level, p.below(), net.minecraft.core.Direction.UP)
                                || p.equals(feet) || p.equals(feet.above()) || skip.contains(p)
                                || dev.nookworks.dev.bot.BotRules.bodyOverlaps(player.getX(), player.getY(), player.getZ(), player.getBbWidth() / 2.0,
                                        player.getBbHeight(), p.getX(), p.getY(), p.getZ())
                                || ways.onWay(p) && !(wider && dev.nookworks.dev.bot.BotRules.takeBack(fromHome(p)))
                                || !wider && !mc.level.getBlockState(p.above()).getCollisionShape(mc.level, p.above()).isEmpty()) {
                            continue;
                        }
                        net.minecraft.world.phys.Vec3 at = net.minecraft.world.phys.Vec3.atCenterOf(p);
                        var hit = mc.level.clip(new net.minecraft.world.level.ClipContext(eye, at, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                                net.minecraft.world.level.ClipContext.Fluid.NONE, player));
                        if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS || hit.getBlockPos().equals(p)) {
                            return p;
                        }
                    }
                }
            }
        }
        return null;
    }

    /** Turns to a block and right-clicks it with an empty hand, not sneaking (a door, a chest, a table, a bed). True
     *  while it should be waited on; false once it has tried too long. */
    static boolean useBlock(Minecraft mc, Controls c, BlockPos pos, int tries) {
        LocalPlayer player = mc.player;
        Acts.Aim aim = Acts.aimAt(player, pos);
        c.lookAt(player, aim.point());
        c.sneak = false;
        if (Controls.looking(player, aim.point(), 8.0F) && tries % 10 == 5) {
            Inv.select(mc, Inv.emptyHandSlot(player));
            Acts.useOn(mc, pos, aim.face(), aim.point());
        }
        if (tries > 80) {
            Bot.fail("it would not open: " + pos.toShortString());
            return false;
        }
        return true;
    }

    static void closeScreen(Minecraft mc) {
        if (mc.gui.screen() instanceof AbstractContainerScreen<?>) {
            mc.player.closeContainer();
        }
    }

    // ---- what a step set down for itself, taken back

    /** Cells where a step set down a furnace or a crafting table of its own, in order: the step that began before them
     *  takes them back when it ends (takeBack). */
    static final List<BlockPos> setDown = new ArrayList<>();

    /**
     * The task that takes back what was set down since {@code mark} (setDown's size when the step began), or null if
     * nothing is to be: a furnace or table still standing where it was put, and not by home (BotRules.takeBack). In round
     * F's review: a furnace set down for each meal cooked in the field, and the table for a bowl, were left where they
     * stood - litter in the user's world and on camera.
     */
    static @Nullable Task takeBack(Minecraft mc, int mark) {
        return takeBack(mc, mark, Double.POSITIVE_INFINITY);
    }

    /** How far a cell is from home (infinite with none). */
    static double fromHome(BlockPos p) {
        return Bot.settings.home == null ? Double.POSITIVE_INFINITY : Math.sqrt(p.distSqr(Bot.settings.home));
    }

    /** The job what was set down since {@link #handMark} was left standing for (endOf), and that mark. */
    private static @Nullable Task handTo;
    private static int handMark;

    /** Where a craft or smelt counts what it sets down from: setDown's size now, or the mark the job before it handed on. */
    static int markFor(Task t) {
        int mark = setDown.size();
        if (handTo == t) {
            mark = Math.min(handMark, mark);
            handTo = null;
        }
        return mark;
    }

    /**
     * At the end of a craft or smelt {@code t}: what it set down since {@code mark} (and what was handed to it) left
     * standing for the job queued right after, if {@code t} is the job under way, it went well, and that job is a craft or
     * a smelt with all of it within the reach it looks in (BotRules.keepForNext) - that job takes them back when it ends.
     * Otherwise the task that takes them back now (null: nothing to).
     */
    static @Nullable Task endOf(Minecraft mc, Task t, int mark, Task.Result r) {
        if (r == Task.Result.DONE && mark < setDown.size() && Bot.isCurrent(t)) {
            Task next = Bot.queuedNext();
            int reach = next instanceof Crafting.Craft cr ? cr.reach() : next instanceof Smelt sm ? sm.reach : -1;
            boolean keep = true;
            List<String> what = new ArrayList<>();
            for (BlockPos p : setDown.subList(Math.max(0, mark), setDown.size())) {
                keep &= dev.nookworks.dev.bot.BotRules.keepForNext(reach >= 0, Math.sqrt(mc.player.blockPosition().distSqr(p)), reach);
                what.add(Bot.id(mc.level.getBlockState(p).getBlock()) + " at " + p.toShortString());
            }
            if (keep) {
                handTo = next;
                handMark = Math.max(0, mark);
                Bot.event("keep", String.join(", ", what) + " left standing for the next job: " + next.describe());
                return null;
            }
        }
        return takeBack(mc, mark);
    }

    /** The same, letting go of those farther than {@code near} from it (left standing, said). */
    static @Nullable Task takeBack(Minecraft mc, int mark, double near) {
        if (mark >= setDown.size()) {
            return null;
        }
        List<BlockPos> mine = new ArrayList<>(setDown.subList(Math.max(0, mark), setDown.size()));
        setDown.subList(Math.max(0, mark), setDown.size()).clear();
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : mine) {
            if (!mc.player.blockPosition().closerThan(p, near)) {
                Bot.event("skip", "a block it set down at " + p.toShortString() + " is too far off to go back for: left");
                continue;
            }
            BlockState s = mc.level.getBlockState(p);
            if ((isFurnace(s) || s.is(Blocks.CRAFTING_TABLE)) && dev.nookworks.dev.bot.BotRules.takeBack(fromHome(p))) {
                out.add(p);
            }
        }
        return out.isEmpty() ? null : new TakeBack(out);
    }

    /** Takes back blocks it set down: a furnace emptied into the bag first, each broken with the tool for it and what
     *  drops picked up. One it has no tool to get back (a furnace, the pickaxe gone) is left, and said. */
    static final class TakeBack implements Task, Bot.ScreenTask {
        private final List<BlockPos> cells;
        private @Nullable BlockPos at;
        private @Nullable Item item;
        private boolean emptied;
        private int opened;
        private @Nullable Goal goal;
        private Acts.@Nullable Breaker breaker;
        private @Nullable Task sub;
        private int ticks;

        TakeBack(List<BlockPos> cells) {
            this.cells = new ArrayList<>(cells);
        }

        @Override
        public String describe() {
            return "take back " + (this.item != null ? Bot.name(this.item) : "what it set down");
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            LocalPlayer player = mc.player;
            if (++this.ticks > 1200) {
                closeScreen(mc);
                return Result.DONE;
            }
            if (this.sub != null) {
                if (this.sub.tick(mc, c) == Result.RUNNING) {
                    return Result.RUNNING;
                }
                this.sub.cancel(mc);
                this.sub = null;
                return Result.RUNNING;
            }
            if (this.breaker != null) {
                if (!this.breaker.tick(mc, c)) {
                    return Result.RUNNING;
                }
                this.breaker = null;
                this.sub = new MoveTasks.Collect(6.0, this.item);
                return Result.RUNNING;
            }
            if (player.containerMenu instanceof AbstractFurnaceMenu menu) {
                // what is left in it (fuel, an input not done, an output) into the bag, as a person empties it first
                for (int i = 0; i < 3; i++) {
                    if (!menu.getSlot(i).getItem().isEmpty()) {
                        Inv.click(mc, menu, i, 0, ContainerInput.QUICK_MOVE);
                    }
                }
                closeScreen(mc);
                this.emptied = true;
                return Result.RUNNING;
            }
            if (this.at == null) {
                while (!this.cells.isEmpty()) {
                    BlockPos p = this.cells.remove(0);
                    BlockState s = mc.level.getBlockState(p);
                    if (!isFurnace(s) && !s.is(Blocks.CRAFTING_TABLE)) {
                        continue;
                    }
                    int tool = Inv.bestTool(player, s);
                    if (s.requiresCorrectToolForDrops() && (tool < 0 || !player.getInventory().getItem(tool).isCorrectToolForDrops(s))) {
                        Bot.event("skip", "no tool to take back the " + Bot.id(s.getBlock()) + " at " + p.toShortString() + ": left");
                        continue;
                    }
                    this.at = p;
                    this.item = s.getBlock().asItem();
                    this.emptied = !isFurnace(s);
                    this.opened = 0;
                    this.goal = null;
                    break;
                }
                if (this.at == null) {
                    return Result.DONE;
                }
            }
            if (this.goal == null || !Bot.walker.isFor(this.goal)) {
                this.goal = new WorkTasks.ReachGoal(this.at);
                Bot.walker.go(this.goal);
            }
            if (Bot.walker.state() != Walker.State.DONE) {
                Bot.walker.tick(mc, c);
                if (Bot.walker.state() == Walker.State.FAILED) {
                    Bot.event("skip", "cannot get back to the " + Bot.name(this.item) + " at " + this.at.toShortString() + ": left");
                    this.at = null;
                }
                return Result.RUNNING;
            }
            if (!this.emptied) {
                if (!useBlock(mc, c, this.at, ++this.opened)) {
                    this.emptied = true; // it would not open: broken as it is
                }
                return Result.RUNNING;
            }
            this.breaker = new Acts.Breaker(this.at);
            this.at = null;
            return Result.RUNNING;
        }

        @Override
        public void cancel(Minecraft mc) {
            closeScreen(mc);
            Bot.walker.stop(mc);
            if (this.breaker != null) {
                mc.gameMode.stopDestroyBlock();
            }
            if (this.sub != null) {
                this.sub.cancel(mc);
            }
        }
    }

    // ---- smelting

    static int burnTicks(ItemStack stack) {
        if (stack.is(Items.COAL) || stack.is(Items.CHARCOAL)) {
            return 1600;
        }
        if (stack.is(Items.COAL_BLOCK)) {
            return 16000;
        }
        if (stack.is(Items.LAVA_BUCKET)) {
            return 20000;
        }
        if (stack.is(Items.BLAZE_ROD)) {
            return 2400;
        }
        if (stack.is(ItemTags.LOGS) || stack.is(ItemTags.PLANKS)) {
            return 300;
        }
        if (stack.is(Items.STICK)) {
            return 100;
        }
        return stack.has(DataComponents.COOKING_FUEL) ? 200 : 0;
    }

    /**
     * Smelts {@code count} of an input in the nearest furnace, smoker or blast furnace (one set down if it has one): the
     * input and enough fuel put in by hand, the screen kept open until the output is taken.
     */
    static final class Smelt implements Task, Bot.ScreenTask {
        private final Item input;
        private final int count;
        private final @Nullable Item fuel;
        private @Nullable BlockPos furnace;
        private @Nullable Goal goal;
        private @Nullable Task sub;
        /** Where a furnace is being set down, and the places that did not take one. */
        private @Nullable BlockPos placing;
        private final java.util.Set<BlockPos> badSpots = new java.util.HashSet<>();
        private int opened;
        private int phase;
        private int waited;
        private int taken;
        /** setDown's size when it began (-1 not yet), and what it ended with while it takes back what it set down. */
        private int mark = -1;
        private int airWait;
        private @Nullable Task takingBack;
        private Result ending = Result.DONE;

        /** How far a furnace or a crafting table is walked to: past it one is set down here. */
        private final int reach;

        Smelt(Item input, int count, @Nullable Item fuel) {
            this(input, count, fuel, 24);
        }

        Smelt(Item input, int count, @Nullable Item fuel, int reach) {
            this.input = input;
            this.count = count;
            this.fuel = fuel;
            this.reach = reach;
        }

        @Override
        public String describe() {
            return "smelt " + this.count + " " + Bot.name(this.input) + " (" + this.taken + " out)";
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            if (this.mark < 0) {
                this.mark = markFor(this);
            }
            if (this.takingBack != null) {
                if (this.takingBack.tick(mc, c) == Result.RUNNING) {
                    return Result.RUNNING;
                }
                this.takingBack.cancel(mc);
                this.takingBack = null;
                return this.ending;
            }
            Result r = this.work(mc, c);
            if (r != Result.RUNNING) {
                closeScreen(mc);
                Task back = endOf(mc, this, this.mark, r);
                if (back != null) {
                    this.takingBack = back;
                    this.ending = r;
                    return Result.RUNNING;
                }
            }
            return r;
        }

        private Result work(Minecraft mc, Controls c) {
            LocalPlayer player = mc.player;
            if (this.sub != null) {
                Result r = this.sub.tick(mc, c);
                if (r == Result.RUNNING) {
                    return r;
                }
                this.sub.cancel(mc);
                this.sub = null;
                BlockPos was = this.placing;
                this.placing = null;
                if (r == Result.DONE && was != null && isFurnace(mc.level.getBlockState(was))) {
                    setDown.add(was);
                }
                if (r == Result.FAILED && was != null && this.badSpots.size() < 3) {
                    this.badSpots.add(was); // another place tried for the furnace
                    Bot.event("skip", "the furnace would not go down at " + was.toShortString() + ": another place");
                    return Result.RUNNING;
                }
                if (r == Result.FAILED) {
                    return r;
                }
            }
            if (!(player.containerMenu instanceof AbstractFurnaceMenu menu)) {
                if (this.furnace == null || !isFurnace(mc.level.getBlockState(this.furnace))) {
                    this.furnace = Scan.nearest(mc, ItemTasks::isFurnace, this.reach, java.util.Set.of());
                    this.goal = null;
                    if (this.furnace == null) {
                        if (Inv.find(player, s -> s.is(Items.FURNACE)) >= 0 || player.getAbilities().instabuild) {
                            if (!player.onGround() && this.airWait++ < 20) {
                                return Result.RUNNING; // landed first: chosen mid-fall, nothing was near enough
                            }
                            BlockPos spot = freeSpot(mc, this.badSpots);
                            if (spot == null) {
                                Bot.fail("nowhere to set a furnace down");
                                return Result.FAILED;
                            }
                            this.placing = spot;
                            // facing it as it stands, as a furnace a person sets down does: the default (north) could be set
                            // down only from the south, and in a stairwell from nowhere it could stand (2026-12-10)
                            net.minecraft.core.Direction toIt = net.minecraft.core.Direction.getApproximateNearest(
                                    player.getX() - (spot.getX() + 0.5), 0.0, player.getZ() - (spot.getZ() + 0.5));
                            if (!mc.level.getBlockState(spot.relative(toIt)).getCollisionShape(mc.level, spot.relative(toIt)).isEmpty()) {
                                // facing a side shut by a block (a chest beside it): the other side toward the player
                                for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                                    double toward = d.getStepX() * (player.getX() - spot.getX() - 0.5) + d.getStepZ() * (player.getZ() - spot.getZ() - 0.5);
                                    if (d != toIt && toward > 0.0
                                            && mc.level.getBlockState(spot.relative(d)).getCollisionShape(mc.level, spot.relative(d)).isEmpty()) {
                                        toIt = d;
                                        break;
                                    }
                                }
                            }
                            this.sub = new WorkTasks.Build(List.of(new WorkTasks.Target(spot, Blocks.FURNACE.defaultBlockState()
                                    .setValue(net.minecraft.world.level.block.AbstractFurnaceBlock.FACING, toIt))), "set a furnace down");
                            return Result.RUNNING;
                        }
                        this.sub = new Crafting.Craft(Items.FURNACE, 1, 0, this.reach);
                        return Result.RUNNING;
                    }
                }
                if (this.goal == null || !Bot.walker.isFor(this.goal)) {
                    this.goal = new WorkTasks.ReachGoal(this.furnace);
                    Bot.walker.go(this.goal);
                }
                if (Bot.walker.state() != Walker.State.DONE) {
                    Bot.walker.tick(mc, c);
                    if (Bot.walker.state() == Walker.State.FAILED) {
                        Bot.fail("cannot get to the furnace");
                        return Result.FAILED;
                    }
                    return Result.RUNNING;
                }
                return useBlock(mc, c, this.furnace, ++this.opened) ? Result.RUNNING : Result.FAILED;
            }
            Inventory inv = player.getInventory();
            switch (this.phase) {
                case 0 -> { // the input
                    int want = this.count - menu.getSlot(AbstractFurnaceMenu.INGREDIENT_SLOT).getItem().getCount();
                    int from = Inv.find(player, s -> s.is(this.input));
                    if (from < 0 && menu.getSlot(AbstractFurnaceMenu.INGREDIENT_SLOT).getItem().isEmpty()) {
                        Bot.fail("no " + Bot.name(this.input) + " to smelt");
                        return Result.FAILED;
                    }
                    if (from >= 0 && want > 0) {
                        int slot = Inv.menuSlot(menu, inv, from);
                        moveSome(mc, menu, slot, AbstractFurnaceMenu.INGREDIENT_SLOT, want);
                    }
                    this.phase = 1;
                }
                case 1 -> { // the fuel: enough for the lot
                    ItemStack in = menu.getSlot(AbstractFurnaceMenu.FUEL_SLOT).getItem();
                    int need = (int) Math.ceil(this.count * 200.0 / Math.max(1, burnTicks(in.isEmpty() ? ItemStack.EMPTY : in))) - in.getCount();
                    if (in.isEmpty() || need > 0 && !menu.isLit()) {
                        int from = this.fuel != null ? Inv.find(player, s -> s.is(this.fuel)) : bestFuel(player);
                        if (from < 0 && in.isEmpty() && !menu.isLit()) {
                            Bot.fail("no fuel");
                            return Result.FAILED;
                        }
                        if (from >= 0) {
                            ItemStack f = inv.getItem(from);
                            int n = (int) Math.ceil(this.count * 200.0 / burnTicks(f));
                            moveSome(mc, menu, Inv.menuSlot(menu, inv, from), AbstractFurnaceMenu.FUEL_SLOT, n);
                        }
                    }
                    this.phase = 2;
                }
                default -> { // waiting, taking what comes out
                    ItemStack out = menu.getSlot(AbstractFurnaceMenu.RESULT_SLOT).getItem();
                    // the fuel gone with some left to smelt: more put in (what it was given, else its best, else what came
                    // out - a charcoal burns for eight): half-fuelled with saplings, it stopped and gave up as "too slow"
                    ItemStack left = menu.getSlot(AbstractFurnaceMenu.INGREDIENT_SLOT).getItem();
                    if (!left.isEmpty() && !menu.isLit() && menu.getSlot(AbstractFurnaceMenu.FUEL_SLOT).getItem().isEmpty() && this.waited % 20 == 5) {
                        int from = this.fuel != null ? Inv.find(player, s -> s.is(this.fuel)) : -1;
                        if (from < 0) {
                            from = bestFuel(player);
                        }
                        if (from >= 0) {
                            ItemStack f = inv.getItem(from);
                            int n = (int) Math.ceil(left.getCount() * 200.0 / Math.max(1, burnTicks(f)));
                            moveSome(mc, menu, Inv.menuSlot(menu, inv, from), AbstractFurnaceMenu.FUEL_SLOT, Math.max(1, n));
                        } else if (!out.isEmpty() && burnTicks(out) > 0) {
                            moveSome(mc, menu, AbstractFurnaceMenu.RESULT_SLOT, AbstractFurnaceMenu.FUEL_SLOT, 1);
                        }
                    }
                    if (!out.isEmpty() && (this.waited % 40 == 0 || menu.getSlot(AbstractFurnaceMenu.INGREDIENT_SLOT).getItem().isEmpty())) {
                        this.taken += out.getCount();
                        Inv.click(mc, menu, AbstractFurnaceMenu.RESULT_SLOT, 0, ContainerInput.QUICK_MOVE);
                    }
                    if (this.taken >= this.count || menu.getSlot(AbstractFurnaceMenu.INGREDIENT_SLOT).getItem().isEmpty()
                            && out.isEmpty() && !menu.isLit() && this.waited > 20) {
                        closeScreen(mc);
                        return Result.DONE;
                    }
                    if (++this.waited > 200 * this.count + 400) {
                        closeScreen(mc);
                        Bot.fail("the furnace is too slow");
                        return Result.FAILED;
                    }
                    c.lookAt(player, Vec3.atCenterOf(this.furnace));
                }
            }
            return Result.RUNNING;
        }

        @Override
        public void cancel(Minecraft mc) {
            closeScreen(mc);
            Bot.walker.stop(mc);
            if (this.sub != null) {
                this.sub.cancel(mc);
            }
            if (this.takingBack != null) {
                this.takingBack.cancel(mc);
            }
        }
    }

    static boolean isFurnace(BlockState s) {
        return s.is(Blocks.FURNACE) || s.is(Blocks.SMOKER) || s.is(Blocks.BLAST_FURNACE);
    }

    static int bestFuel(LocalPlayer player) {
        Inventory inv = player.getInventory();
        int best = -1;
        int bestTicks = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getItem(i);
            // logs are kept for planks when there is anything else
            int t = burnTicks(s) * (s.is(ItemTags.LOGS) ? 1 : 2);
            if (t > bestTicks && !s.is(Items.LAVA_BUCKET)) {
                bestTicks = t;
                best = i;
            }
        }
        return best;
    }

    /** Moves {@code n} items from one menu slot to another: picked up, put down one at a time or whole, the rest back. */
    static void moveSome(Minecraft mc, AbstractContainerMenu menu, int from, int to, int n) {
        ItemStack stack = menu.getSlot(from).getItem();
        if (stack.isEmpty() || n <= 0) {
            return;
        }
        Inv.click(mc, menu, from, 0, ContainerInput.PICKUP);
        if (n >= stack.getCount()) {
            Inv.click(mc, menu, to, 0, ContainerInput.PICKUP);
        } else {
            for (int i = 0; i < n; i++) {
                Inv.click(mc, menu, to, 1, ContainerInput.PICKUP);
            }
        }
        if (!menu.getCarried().isEmpty()) {
            Inv.click(mc, menu, from, 0, ContainerInput.PICKUP);
        }
    }

    // ---- eating, armour, holding, throwing

    /** Eats the best food for the hunger it has: the key held until it is eaten. */
    static final class Eat implements Task {
        private net.minecraft.world.item.@Nullable Item beforeItem;
        private int foodBefore;
        /** Hurt: a golden apple may be eaten, hungry or not. */
        private final boolean hurt;
        private int ticks;
        private int before = -1;

        Eat(boolean hurt) {
            this.hurt = hurt;
        }

        @Override
        public String describe() {
            return "eat";
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            LocalPlayer player = mc.player;
            if (this.before < 0) {
                int food = this.hurt ? Inv.healingFood(player) : Inv.bestFood(player, player.getFoodData().getFoodLevel() <= 4);
                if (food < 0) {
                    Bot.fail(this.hurt && !player.getFoodData().needsFood() ? "not hungry, and no golden apple" : "nothing to eat");
                    return Result.FAILED;
                }
                if (!player.getFoodData().needsFood() && !player.getAbilities().instabuild
                        && !Inv.alwaysEdible(player.getInventory().getItem(food))) {
                    return Result.DONE;
                }
                if (HumanHands.on()) {
                    // the food to the hotbar; the model changes to it and holds the use key (stage D)
                    this.handSlot = Inv.toHotbar(mc, food);
                    ItemStack meal = player.getInventory().getItem(this.handSlot >= 0 ? this.handSlot : food);
                    this.wanted = meal.getItem();
                    this.before = meal.getCount(); // (taken again from the hand when the meal begins)
                    this.beforeItem = this.wanted;
                    this.foodBefore = player.getFoodData().getFoodLevel();
                    return Result.RUNNING;
                }
                Inv.hold(mc, food);
                this.before = player.getMainHandItem().getCount();
                this.beforeItem = player.getMainHandItem().getItem();
                this.foodBefore = player.getFoodData().getFoodLevel();
                return Result.RUNNING;
            }
            if (this.handSlot >= 0 && this.handsTick(mc, player, c)) {
                return Result.RUNNING;
            }
            c.stopMoving();
            // up at the sky first: the use key held down on a chest in view opened it (and a job with a screen open
            // waits for good), on a door opened that
            c.face(player.getYRot(), -75.0F);
            if (player.getXRot() > -60.0F && this.ticks == 0) {
                return Result.RUNNING;
            }
            if (this.ticks == 1) {
                Acts.useItem(mc);
            }
            mc.options.keyUse.setDown(true);
            if (++this.ticks > 50 || this.ticks > 3 && !player.isUsingItem()) {
                mc.options.keyUse.setDown(false);
                // (a stew leaves its bowl in the hand: eaten all the same - "did not eat (bowl in hand)" was said after
                // every stew, 2026-11-22)
                if (player.getMainHandItem().getCount() < this.before || player.getMainHandItem().isEmpty()
                        || player.getMainHandItem().getItem() != this.beforeItem || player.getFoodData().getFoodLevel() > this.foodBefore) {
                    return Result.DONE;
                }
                Bot.fail("did not eat (" + Bot.name(player.getMainHandItem().getItem()) + " in hand)");
                return Result.FAILED;
            }
            return Result.RUNNING;
        }

        /** With the human hands: the hotbar slot of the food, the food, ticks waited for the model's press. */
        private int handSlot = -1;
        private net.minecraft.world.item.@Nullable Item wanted;
        private int waited;

        /**
         * A tick of the meal through the model (stage D): it looks up a little (the use key on a chest in view opens it),
         * changes to the food and presses use; its press, the food in the hand, begins the meal, and from then the use key
         * is held until it is eaten. True while the model has it; after two seconds without a press the walker's own hands
         * eat (from the next tick, as before: the food taken, the look up, the key held).
         */
        private boolean handsTick(Minecraft mc, LocalPlayer player, Controls c) {
            if (this.ticks > 0) {
                return false; // begun: held as before
            }
            if (!HumanHands.on()) {
                this.waited = 40; // the model gone silent (stage E): the walker's own hands eat, from this tick
            }
            net.minecraft.world.phys.Vec3 up = player.getEyePosition().add(player.getLookAngle().multiply(1.0, 0.0, 1.0).normalize().scale(2.0)).add(0.0, 4.0, 0.0);
            var act = HumanHands.on() ? HumanHands.aim(mc, player, c, up, false, true, this.handSlot, false) : null;
            if (act != null) {
                HumanHands.aimTicks++;
            }
            boolean inHand = player.getInventory().getSelectedSlot() == this.handSlot && this.wanted != null
                    && player.getMainHandItem().is(this.wanted);
            if (act != null && HumanHands.pressed(act, 1) && inHand && player.getXRot() < -40.0F) {
                HumanHands.clicks++;
                HumanHands.usedAt = player.tickCount;
                this.begin(mc, player);
                return true;
            }
            if (++this.waited > 40) {
                HumanHands.forced++;
                this.handSlot = -1;
                Inv.hold(mc, Inv.find(player, s -> this.wanted != null && s.is(this.wanted)));
                this.before = player.getMainHandItem().getCount();
                this.beforeItem = player.getMainHandItem().getItem();
                return false;
            }
            return true;
        }

        /** The meal begun by the model's press: the use key down from here, held as the walker's hands hold it. */
        private void begin(Minecraft mc, LocalPlayer player) {
            this.before = player.getMainHandItem().getCount();
            this.beforeItem = player.getMainHandItem().getItem();
            Acts.useItem(mc);
            mc.options.keyUse.setDown(true);
            this.ticks = 2;
        }

        @Override
        public void cancel(Minecraft mc) {
            mc.options.keyUse.setDown(false);
        }
    }

    /** Puts on the best armour it has, slot by slot (and a shield in the off hand), as clicks in the inventory. */
    static final class Equip implements Task {
        private int wait;

        @Override
        public String describe() {
            return "put on armour";
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            if (this.wait-- > 0) {
                return Result.RUNNING;
            }
            LocalPlayer player = mc.player;
            Inventory inv = player.getInventory();
            InventoryMenu menu = player.inventoryMenu;
            for (int i = 0; i < 36; i++) {
                ItemStack stack = inv.getItem(i);
                EquipmentSlot slot = Inv.wornIn(stack);
                if (slot == null) {
                    continue;
                }
                ItemStack worn = player.getItemBySlot(slot);
                boolean better = slot == EquipmentSlot.OFFHAND ? worn.isEmpty() && stack.is(Items.SHIELD)
                        : slot.isArmor() && Inv.armor(stack) > Inv.armor(worn);
                if (!better) {
                    continue;
                }
                int from = Inv.menuSlot(menu, inv, i);
                int to = slot == EquipmentSlot.OFFHAND ? InventoryMenu.SHIELD_SLOT : 8 - slot.getIndex();
                Inv.click(mc, menu, from, 0, ContainerInput.PICKUP);
                Inv.click(mc, menu, to, 0, ContainerInput.PICKUP);
                if (!menu.getCarried().isEmpty()) {
                    Inv.click(mc, menu, from, 0, ContainerInput.PICKUP);
                }
                this.wait = 2;
                return Result.RUNNING;
            }
            return Result.DONE;
        }
    }

    static final class Hold implements Task {
        private final Item item;

        Hold(Item item) {
            this.item = item;
        }

        @Override
        public String describe() {
            return "hold " + Bot.name(this.item);
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            if (Inv.holdItem(mc, s -> s.is(this.item), new ItemStack(this.item))) {
                return Result.DONE;
            }
            Bot.fail("no " + Bot.name(this.item));
            return Result.FAILED;
        }
    }

    /** Throws items out of the inventory: a number of them, or all. */
    static final class Drop implements Task {
        private final Item item;
        private final String how;
        private int thrown;

        Drop(Item item, String how) {
            this.item = item;
            this.how = how;
        }

        @Override
        public String describe() {
            return "throw " + this.how + " " + Bot.name(this.item);
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            LocalPlayer player = mc.player;
            Inventory inv = player.getInventory();
            int want = this.how.equals("all") ? Integer.MAX_VALUE : Integer.parseInt(this.how);
            int index = Inv.find(player, s -> s.is(this.item));
            if (index < 0 || this.thrown >= want) {
                return this.thrown > 0 ? Result.DONE : fail();
            }
            InventoryMenu menu = player.inventoryMenu;
            int slot = Inv.menuSlot(menu, inv, index);
            ItemStack stack = inv.getItem(index);
            if (want - this.thrown >= stack.getCount()) {
                this.thrown += stack.getCount();
                Inv.click(mc, menu, slot, 1, ContainerInput.THROW);
            } else {
                this.thrown++;
                Inv.click(mc, menu, slot, 0, ContainerInput.THROW);
            }
            return Result.RUNNING;
        }

        private Result fail() {
            Bot.fail("no " + Bot.name(this.item));
            return Result.FAILED;
        }
    }

    /**
     * Hands items to a player: walks up to them, turns to face them, and throws the items their way (all it carries but
     * its tools, weapons and armour; or one kind, or N of it). The player picks them up as they land.
     */
    static final class Give implements Task {
        private final String who;
        private final @Nullable Item item;
        private final int count;
        private @Nullable Goal goal;
        private int thrown;
        private int ticks;

        Give(String who, @Nullable Item item, int count) {
            this.who = who;
            this.item = item;
            this.count = count;
        }

        @Override
        public String describe() {
            return "give " + (this.item == null ? "things" : Bot.name(this.item)) + " to " + this.who;
        }

        private boolean wanted(ItemStack s) {
            if (s.isEmpty()) {
                return false;
            }
            if (this.item != null) {
                return s.is(this.item);
            }
            return !s.has(DataComponents.TOOL) && !s.has(DataComponents.WEAPON) && Inv.wornIn(s) == null;
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            LocalPlayer me = mc.player;
            var them = MoveTasks.player(mc, this.who);
            if (them == null || them.isDeadOrDying()) {
                if (++this.ticks > 600) {
                    Bot.fail(this.who + " is not here");
                    return Result.FAILED;
                }
                return Result.RUNNING;
            }
            if (me.distanceTo(them) > 3.0) {
                if (this.goal == null || !Bot.walker.isFor(this.goal) || Bot.walker.state() == Walker.State.DONE
                        || Bot.walker.state() == Walker.State.FAILED) {
                    this.goal = Goal.near(them.blockPosition(), 2.0);
                    Bot.walker.go(this.goal);
                }
                Bot.walker.tick(mc, c);
                return Result.RUNNING;
            }
            Bot.walker.stop(mc);
            c.lookAt(me, them.getEyePosition().add(0, -0.6, 0));
            if (!Controls.looking(me, them.getEyePosition().add(0, -0.6, 0), 10.0F) || ++this.ticks % 3 != 0) {
                return Result.RUNNING;
            }
            Inventory inv = me.getInventory();
            int index = Inv.find(me, this::wanted);
            if (index < 0 || this.thrown >= this.count) {
                return this.thrown > 0 ? Result.DONE : this.none();
            }
            InventoryMenu menu = me.inventoryMenu;
            int slot = Inv.menuSlot(menu, inv, index);
            ItemStack stack = inv.getItem(index);
            if (this.count - this.thrown >= stack.getCount()) {
                this.thrown += stack.getCount();
                Inv.click(mc, menu, slot, 1, ContainerInput.THROW);
            } else {
                this.thrown++;
                Inv.click(mc, menu, slot, 0, ContainerInput.THROW);
            }
            return Result.RUNNING;
        }

        private Result none() {
            Bot.fail("nothing to give");
            return Result.FAILED;
        }

        @Override
        public void cancel(Minecraft mc) {
            Bot.walker.stop(mc);
        }
    }

    // ---- chests

    /** Opens the container at a place (walking there first); then {@link #work} until it says it is done. */
    abstract static class AtContainer implements Task, Bot.ScreenTask {
        final BlockPos pos;
        private @Nullable Goal goal;
        private int opened;
        private int worked;

        AtContainer(BlockPos pos) {
            this.pos = pos;
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            LocalPlayer player = mc.player;
            if (player.containerMenu == player.inventoryMenu) {
                if (this.goal == null || !Bot.walker.isFor(this.goal)) {
                    this.goal = new WorkTasks.ReachGoal(this.pos);
                    Bot.walker.go(this.goal);
                }
                if (Bot.walker.state() != Walker.State.DONE) {
                    Bot.walker.tick(mc, c);
                    if (Bot.walker.state() == Walker.State.FAILED) {
                        Bot.fail("cannot get to " + this.pos.toShortString());
                        return Result.FAILED;
                    }
                    return Result.RUNNING;
                }
                return useBlock(mc, c, this.pos, ++this.opened) ? Result.RUNNING : Result.FAILED;
            }
            if (this.worked++ % 2 == 1) {
                return Result.RUNNING; // a tick between clicks, for the server
            }
            if (this.work(mc, player.containerMenu)) {
                closeScreen(mc);
                return Result.DONE;
            }
            return Result.RUNNING;
        }

        /** One click's worth of work; true when done. */
        abstract boolean work(Minecraft mc, AbstractContainerMenu menu);

        @Override
        public void cancel(Minecraft mc) {
            closeScreen(mc);
            Bot.walker.stop(mc);
        }
    }

    static final class Deposit extends AtContainer {
        private final String which;

        Deposit(BlockPos pos, String which) {
            super(pos);
            this.which = which;
        }

        @Override
        public String describe() {
            return "put " + this.which + " into " + this.pos.toShortString();
        }

        /** Whether menu slot {@code at} holds the first stack of its kind among the player's own slots. */
        private static boolean firstStack(AbstractContainerMenu menu, Inventory inv, int at, ItemStack s) {
            for (int j = 0; j < at; j++) {
                Slot other = menu.slots.get(j);
                if (other.container == inv && ItemStack.isSameItem(other.getItem(), s)) {
                    return false;
                }
            }
            return true;
        }

        @Override
        boolean work(Minecraft mc, AbstractContainerMenu menu) {
            Inventory inv = mc.player.getInventory();
            // "keepings": the hall's - what "loot" puts in, but not the dug-up stone nor worn-out tools (the store is kept
            // for the dirt, gravel and ores, 2026-11-22)
            boolean keepings = this.which.equals("keepings");
            // "stone": the hall's dug-up stone and worn-out tools, into its own stone chests (but the first stack of what
            // seals, for the holes and the hammers)
            boolean stone = this.which.equals("stone");
            // "cobble": its cobblestone and cobbled deepslate only - into the barrel over the crusher's hopper (the user,
            // 2026-11-22: 「粉砕機の上のホッパーの上の樽に、余った丸石や深層岩の丸石をどんどん入れる」)
            boolean cobble = this.which.equals("cobble");
            if (stone || cobble) {
                for (int i = 0; i < menu.slots.size(); i++) {
                    Slot slot = menu.slots.get(i);
                    ItemStack s = slot.getItem();
                    if (cobble && !s.is(Items.COBBLESTONE) && !s.is(Items.COBBLED_DEEPSLATE)) {
                        continue;
                    }
                    if (slot.container == inv && !s.isEmpty() && HallTasks.junk(s) && !Bot.settings.keep.contains(s.getItem())
                            && !(Inv.throwaway(s) && firstStack(menu, inv, i, s)) && slot.getContainerSlot() != inv.getSelectedSlot()) {
                        Inv.click(mc, menu, i, 0, ContainerInput.QUICK_MOVE);
                        if (!slot.getItem().isEmpty() && slot.getItem().getCount() == s.getCount()) {
                            return true; // the chest is full
                        }
                        return false;
                    }
                }
                return true;
            }
            boolean loot = this.which.equals("loot") || keepings;
            Item only = this.which.equals("all") || loot ? null : Bot.item(this.which);
            for (int i = 0; i < menu.slots.size(); i++) {
                Slot slot = menu.slots.get(i);
                ItemStack s = slot.getItem();
                // what it works with stays: "all" keeps the hotbar's tools, weapons and food; "loot" (the chores' full
                // bag) keeps them wherever they are, and armour, torches, buckets, what tools are made of, and the
                // first stack of each kind of block it builds pillars and bridges of
                boolean gear = s.has(DataComponents.TOOL) || s.has(DataComponents.WEAPON) || s.has(DataComponents.FOOD);
                boolean hotbarTool = slot.container == inv && only == null && (loot
                        ? gear || s.has(DataComponents.EQUIPPABLE) || s.is(Items.TORCH) || s.getItem() instanceof net.minecraft.world.item.BucketItem
                                || s.is(net.minecraft.tags.ItemTags.LOGS) || s.is(net.minecraft.tags.ItemTags.PLANKS) || s.is(Items.STICK)
                                || s.is(Items.IRON_INGOT) || s.is(Items.COAL) || s.is(Items.CHARCOAL) || s.is(Items.STRING)
                                || s.is(net.minecraft.tags.ItemTags.SAPLINGS) // fuel for a furnace (the logs burnt for charcoal, 2026-11-22)
                                || Inv.throwaway(s) && firstStack(menu, inv, i, s) && !Bot.settings.keep.contains(s.getItem())
                        : slot.getContainerSlot() < 9 && gear);
                if (keepings && HallTasks.junk(s) && !Bot.settings.keep.contains(s.getItem())) {
                    continue;
                }
                if (slot.container == inv && !s.isEmpty() && !hotbarTool && (only == null || s.is(only))) {
                    Inv.click(mc, menu, i, 0, ContainerInput.QUICK_MOVE);
                    if (!slot.getItem().isEmpty() && slot.getItem().getCount() == s.getCount()) {
                        return true; // the container is full
                    }
                    return false;
                }
            }
            return true;
        }
    }

    /** Takes from a container what {@code wanted} says, a stack at a time, while the bag has room (two slots kept). */
    static final class TakeWhat extends AtContainer {
        private final java.util.function.Predicate<ItemStack> wanted;
        private final String what;
        private int taken;

        TakeWhat(BlockPos pos, java.util.function.Predicate<ItemStack> wanted, String what) {
            super(pos);
            this.wanted = wanted;
            this.what = what;
        }

        @Override
        public String describe() {
            return "take " + this.what + " from " + this.pos.toShortString() + (this.taken > 0 ? " (" + this.taken + " stacks)" : "");
        }

        int taken() {
            return this.taken;
        }

        @Override
        boolean work(Minecraft mc, AbstractContainerMenu menu) {
            Inventory inv = mc.player.getInventory();
            int free = 0;
            for (int i = 0; i < 36; i++) {
                if (inv.getItem(i).isEmpty()) {
                    free++;
                }
            }
            if (free <= 2) {
                return true;
            }
            for (int i = 0; i < menu.slots.size(); i++) {
                Slot slot = menu.slots.get(i);
                ItemStack s = slot.getItem();
                if (slot.container != inv && !s.isEmpty() && this.wanted.test(s)) {
                    int before = s.getCount();
                    Inv.click(mc, menu, i, 0, ContainerInput.QUICK_MOVE);
                    if (!slot.getItem().isEmpty() && slot.getItem().getCount() == before) {
                        return true; // no room for it
                    }
                    this.taken++;
                    return false;
                }
            }
            return true;
        }
    }

    static final class Withdraw extends AtContainer {
        private final Item item;
        private final int count;
        private int taken;

        Withdraw(BlockPos pos, Item item, int count) {
            super(pos);
            this.item = item;
            this.count = count;
        }

        @Override
        public String describe() {
            return "take " + this.taken + "/" + this.count + " " + Bot.name(this.item) + " from " + this.pos.toShortString();
        }

        @Override
        boolean work(Minecraft mc, AbstractContainerMenu menu) {
            Inventory inv = mc.player.getInventory();
            if (this.taken >= this.count) {
                return true;
            }
            for (int i = 0; i < menu.slots.size(); i++) {
                Slot slot = menu.slots.get(i);
                if (slot.container != inv && slot.getItem().is(this.item)) {
                    int n = slot.getItem().getCount();
                    if (n <= this.count - this.taken) {
                        Inv.click(mc, menu, i, 0, ContainerInput.QUICK_MOVE);
                        this.taken += n;
                    } else {
                        // just some: picked up, the rest put back one at a time
                        Inv.click(mc, menu, i, 0, ContainerInput.PICKUP);
                        int back = n - (this.count - this.taken);
                        for (int k = 0; k < back; k++) {
                            Inv.click(mc, menu, i, 1, ContainerInput.PICKUP);
                        }
                        int free = Inv.menuSlot(menu, inv, inv.getFreeSlot());
                        if (free >= 0) {
                            Inv.click(mc, menu, free, 0, ContainerInput.PICKUP);
                        }
                        this.taken = this.count;
                    }
                    return false;
                }
            }
            return true;
        }
    }
}

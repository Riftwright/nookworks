package dev.nookworks.client.dev.bot;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.NookworksConfig;
import dev.nookworks.dev.bot.Hall;
import dev.nookworks.dev.bot.Stairs;
import dev.nookworks.dev.bot.path.Goal;
import dev.nookworks.item.Hammers;
import dev.nookworks.registry.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;

/**
 * {@code bot excavate X1 Y1 Z1 X2 Y2 Z2 [FORWARD SIDE]}: a hall dug out of the box, from the top down, alone for hours
 * (the plan is {@link Hall}'s). Each move is walked to, looked at (lava by it: then a block at a time), struck with the
 * best hammer it carries, cleared of what the blow left, and looked round: water, lava and holes round what it opened
 * filled with a block ({@link Hall#toSeal}), a floor set where there is none, a torch on the grid. Each layer done is
 * looked over (what fell in, what was left, a dark spot) before the stair down to the next.
 * <p>
 * Between moves it keeps itself going: stone hammers made when the last wears out (three at a time; the crafting table
 * it sets down picked up again, so none is left floating in the hall), torches made from coal it digs, the dug-up stone
 * thrown away when the bag fills (ores, coal, food, tools and three stacks of stone to fill with are kept), a rest when
 * badly hurt. Where it got to is kept in {@code bot_hall/<world>.txt}, so {@code bot excavate resume} carries on after a
 * client start; events of type {@code hall} say how it goes (the numbers for the video: blocks dug, ores, water and lava
 * shut off, holes filled, torches).
 * <p>
 * While a hall is under way the walker breaks blocks only inside it and in the end wall its way in comes through
 * ({@link Hall#mayDig}), the dusk walk home and the night's call indoors leave it be, and a retreat stays in the hall.
 */
final class HallTasks {
    private HallTasks() {}

    /** The hall being dug, while its job runs or waits in the queue: the walker digs only in it. */
    static @Nullable Hall active;

    /** Stone hammers made at a time. */
    static final int HAMMER_BATCH = 3;
    /** Stacks of stone kept to fill water, lava and holes with. */
    static final int SEAL_STACKS = 3;

    /** Whether the job is a hall's dig (or one waiting in the queue to be made). */
    /** Whether the player is in the hall under way (the box, or the end wall its way in comes through). */
    /** The hall whose rules hold for the walker: the job's, else the last dug this session (a job stopped by hand - a
     *  "bot now sleep" from the hall walked it off a section's edge with none of them, 2026-11-22). */
    static @Nullable Hall rulesHall(Minecraft mc) {
        if (active == null && lastHall == null && !lastHallLoaded && mc.level != null) {
            lastHallLoaded = true; // after a client start, the saved hall's
            Excavate saved = load(mc);
            if (saved != null) {
                lastHall = saved.hall;
            }
        }
        return active != null ? active : lastHall;
    }

    private static boolean lastHallLoaded;

    static boolean inHall(Minecraft mc) {
        Hall h = rulesHall(mc);
        if (h == null || mc.player == null) {
            return false;
        }
        BlockPos feet = Walker.feetCell(mc.player);
        return h.mayDig(feet) || h.mayDig(feet.above());
    }

    /** Under the ground: in the hall, or where no sky light reaches, four blocks or more under the surface (not the
     *  house) - where the hall's jobs go on at night. (By the depth alone, a respawn at a cliff's foot counted, and the
     *  way back to the hall set off at night, 2026-11-22.) */
    static boolean underground(Minecraft mc, LocalPlayer player) {
        if (inHall(mc)) {
            return true;
        }
        BlockPos feet = Walker.feetCell(player);
        if (HomeTasks.inside(mc, feet) || mc.level.getBrightness(LightLayer.SKY, feet) > 0) {
            return false;
        }
        int top = mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, feet.getX(), feet.getZ());
        return feet.getY() < top - 4;
    }

    /** Near the hall under way: within 24 blocks round its box, so the sections dug before it count - the walker takes no
     *  drop over 3 there and does not sprint (by the dug-out sections' edges it fell to its death, 2026-11-21/22). */
    static boolean nearHall(Minecraft mc) {
        // (the last hall too, its job stopped: a withdraw sent by hand from the hall took an 8-block drop by the dug-out
        // section with the rules off, 2026-11-22)
        Hall h = active != null ? active : lastHall;
        if (h == null || mc.player == null) {
            return false;
        }
        BlockPos f = Walker.feetCell(mc.player);
        Hall.Box b = h.box;
        return f.getX() >= b.x1() - 24 && f.getX() <= b.x2() + 24 && f.getZ() >= b.z1() - 24 && f.getZ() <= b.z2() + 24
                && f.getY() >= b.y1() - 6 && f.getY() <= b.y2() + 8;
    }

    /**
     * Where the walker may go while the hall's job is on and it is in there: the box, the sections dug before it (30
     * along, back the way the hall came), its door and the rooms by it - not the caves round it. Through and into a cave
     * by the hall's east side it ran from zombies, fell into the deep cave under it and died there six times over, going
     * back for its things (2026-11-22). Null: no limit.
     */
    static net.minecraft.world.level.levelgen.structure.@Nullable BoundingBox walkBounds(Minecraft mc) {
        Hall h = rulesHall(mc);
        if (h == null) {
            return null;
        }
        Hall.Box b = h.box;
        int x1 = b.x1() - 1;
        int x2 = b.x2();
        int z1 = b.z1() - 1;
        int z2 = b.z2();
        Direction back = h.forward.getOpposite();
        x1 = Math.min(x1, x1 + 30 * Math.min(0, back.getStepX()));
        x2 = Math.max(x2, x2 + 30 * Math.max(0, back.getStepX()));
        z1 = Math.min(z1, z1 + 30 * Math.min(0, back.getStepZ()));
        z2 = Math.max(z2, z2 + 30 * Math.max(0, back.getStepZ()));
        Excavate e = running;
        if (e != null && e.door != null) {
            x1 = Math.min(x1, e.door.getX() - 8);
            x2 = Math.max(x2, e.door.getX() + 8);
            z1 = Math.min(z1, e.door.getZ() - 10);
            z2 = Math.max(z2, e.door.getZ() + 10);
        }
        return new net.minecraft.world.level.levelgen.structure.BoundingBox(x1, b.y1() - 8, z1, x2, b.y2() + 1, z2);
    }

    /** The hall last dug this session (its rules for the walker round it stay when its job is stopped). */
    static @Nullable Hall lastHall;

    /** The job under way, while it runs (for bot excavate door). */
    static @Nullable Excavate running;

    /** The hall's job: the one running, else the saved one (null: none). */
    static @Nullable Excavate live(Minecraft mc) {
        return running != null && active == running.hall ? running : load(mc);
    }

    /** The saved hall's door (bot excavate door), or null. */
    static @Nullable BlockPos savedDoor(Minecraft mc) {
        Excavate e = live(mc);
        return e == null ? null : e.door;
    }

    /**
     * The way back to where it fell: into the saved hall by its own ways and the hall's door, then to the place, when
     * it fell in the hall; else straight there (by its ways if they serve).
     */
    static Task backTo(Minecraft mc, BlockPos at) {
        Excavate e = live(mc);
        String what = "back to where it fell at " + at.toShortString();
        Hall.Box b = e == null ? null : e.hall.box;
        if (e == null || e.door == null || !Hall.Box.of(b.x1() - 2, b.y1() - 2, b.z1() - 2, b.x2() + 2, b.y2() + 2, b.z2() + 2).contains(at)
                || e.door.closerThan(at, 6)) {
            return MoveTasks.travel(mc, Goal.near(at, 2.0), at, what);
        }
        BlockPos door = e.door;
        return new FarmTasks.Chain(what, List.of(
                () -> MoveTasks.travel(mc, Goal.near(door, 2.0), door, "to the hall's door at " + door.toShortString()),
                () -> new MoveTasks.Goto(Goal.near(at, 2.0), what)));
    }

    /** Said at once in the chat, not queued behind the job (the events note it as "said" when the chat shows it). */
    static void say(Minecraft mc, String text) {
        if (mc.player != null) {
            mc.player.connection.sendChat(text);
        }
    }

    /** A Build that stands only on the hall's floor (or in the way in), never pillars, sets no helper blocks. */
    static WorkTasks.Build build(Hall h, List<WorkTasks.Target> targets, String what) {
        return new WorkTasks.Build(targets, what).only(p -> h.box.contains(p) || h.doorway(p));
    }

    /** Work of the hall whose grounds the walker keeps to (walkBounds): its dig, or its resume - not a new hall queued (its
     *  grounds are not laid out yet: a stair down queued before one was held above y 51 by the last hall's, and placed and
     *  broke a block in its last step's cell for minutes, 2026-12-10). */
    static boolean holdsToGrounds(@Nullable Task t) {
        return t instanceof Excavate || t instanceof Bot.Later l && l.describe().startsWith("excavate resume");
    }

    static boolean digging(@Nullable Task t) {
        return t instanceof Excavate || t instanceof Bot.Later l && l.describe().startsWith("excavate");
    }

    /** {@code excavate X1 Y1 Z1 X2 Y2 Z2 [FORWARD SIDE] | resume | plan X1 Y1 Z1 X2 Y2 Z2 [FORWARD SIDE]}. */
    static @Nullable Task command(Minecraft mc, String[] a) {
        if (a.length < 2) {
            throw new IllegalArgumentException("excavate X1 Y1 Z1 X2 Y2 Z2 [FORWARD SIDE] | excavate resume | excavate plan ...");
        }
        if (a[1].equals("resume")) {
            Excavate e = load(mc);
            if (e == null) {
                throw new IllegalArgumentException("no hall to resume (" + file(mc) + ")");
            }
            return e;
        }
        if (a[1].equals("wet")) {
            if (a.length == 3 && a[2].equals("clear")) {
                // bot excavate wet clear: the water it left be (where it swam up, flows that kept coming back) tried again
                Bot.event("hall", wetZones.size() + " places of water left be: cleared");
                wetZones.clear();
                return null;
            }
            // a place to leave the water be round (where it drowned): bot excavate wet X Y Z
            BlockPos w = a.length >= 5 ? Bot.pos(a, 2) : Walker.feetCell(mc.player);
            wetZones.add(w);
            Bot.event("hall", "water left be within 5 of " + w.toShortString());
            return null;
        }
        if (a[1].equals("door")) {
            // where its own ways (the stair it dug) meet the hall: trips home and back from the hall go by it
            Excavate e = live(mc);
            if (e == null) {
                throw new IllegalArgumentException("no hall to give a door to (" + file(mc) + ")");
            }
            e.door = a.length >= 5 ? Bot.pos(a, 2) : Walker.feetCell(mc.player);
            e.save(mc);
            Bot.event("hall", "the hall's door: " + e.door.toShortString() + " (trips home and back go by it and its ways)");
            return null;
        }
        boolean plan = a[1].equals("plan");
        int at = plan ? 2 : 1;
        int section = 0;
        boolean climbBack = false;
        for (int k = at; k < a.length; k++) {
            if (a[k].equals("climbback")) {
                climbBack = true;
                String[] rest = new String[a.length - 1];
                System.arraycopy(a, 0, rest, 0, k);
                System.arraycopy(a, k + 1, rest, k, a.length - k - 1);
                a = rest;
                break;
            }
        }
        for (int k = at; k + 1 < a.length; k++) {
            if (a[k].equals("section")) {
                section = Integer.parseInt(a[k + 1]);
                String[] rest = new String[a.length - 2];
                System.arraycopy(a, 0, rest, 0, k);
                System.arraycopy(a, k + 2, rest, k, a.length - k - 2);
                a = rest;
                break;
            }
        }
        Hall hall;
        Hall.Box box;
        if (a.length > at && a[at].equals("ahead")) {
            // from where it stands: its feet the way in, the hall ahead of it, its lanes to the right (or left)
            if (a.length < at + 4) {
                throw new IllegalArgumentException("excavate ahead WIDTH HEIGHT LENGTH [left|right] [DIR]");
            }
            int w = Integer.parseInt(a[at + 1]);
            int h = Integer.parseInt(a[at + 2]);
            int l = Integer.parseInt(a[at + 3]);
            boolean left = false;
            Direction forward = mc.player.getDirection();
            for (int k = at + 4; k < a.length; k++) {
                if (a[k].equals("left") || a[k].equals("right")) {
                    left = a[k].equals("left");
                } else if (Stairs.direction(a[k]) != null) {
                    forward = Stairs.direction(a[k]);
                } else {
                    throw new IllegalArgumentException("left, right or a direction, not " + a[k]);
                }
            }
            BlockPos feet = Walker.feetCell(mc.player);
            hall = Hall.ahead(feet, forward, left ? forward.getCounterClockWise() : forward.getClockWise(), w, h, l, section);
            box = hall.box;
        } else {
        if (a.length < at + 6) {
            throw new IllegalArgumentException("the box: X1 Y1 Z1 X2 Y2 Z2, or ahead WIDTH HEIGHT LENGTH");
        }
        BlockPos p1 = Bot.pos(a, at);
        BlockPos p2 = Bot.pos(a, at + 3);
        box = Hall.Box.of(p1.getX(), p1.getY(), p1.getZ(), p2.getX(), p2.getY(), p2.getZ());
        if (a.length >= at + 8) {
            Direction f = Stairs.direction(a[at + 6]);
            Direction s = Stairs.direction(a[at + 7]);
            if (f == null || s == null) {
                throw new IllegalArgumentException("FORWARD and SIDE: north, south, east or west");
            }
            hall = new Hall(box, f, s, section, climbBack);
        } else {
            hall = Hall.plan(box, Walker.feetCell(mc.player), section);
        }
        }
        String near = Protect.near(mc, box);
        if (near != null) {
            throw new IllegalArgumentException("the box comes within " + Protect.MARGIN + " of a protected place: " + near);
        }
        if (plan) {
            Bot.event("hall", "plan: " + box + ", " + hall.width + " across x " + hall.length + " along x " + box.sizeY() + " high, "
                    + hall.layers.size() + " layers, " + hall.lanes.length + " lanes, " + hall.sections.size() + " sections of "
                    + hall.sectionLength + ", " + hall.moves.size() + " moves; forward "
                    + hall.forward.getName() + ", side " + hall.side.getName() + "; the way in ends at " + hall.entry().toShortString()
                    + " (feet), first blow " + hall.moves.get(0).step().aim().toShortString() + "; excavate " + box + " "
                    + hall.forward.getName() + " " + hall.side.getName() + (hall.sections.size() > 1 ? " section " + hall.sectionLength : "")
                    + " digs it");
            return null;
        }
        Excavate saved = load(mc);
        if (saved != null && saved.hall.box.equals(box) && saved.hall.forward == hall.forward && saved.hall.side == hall.side
                && saved.hall.sectionLength == hall.sectionLength && saved.hall.climbBack == hall.climbBack) {
            Bot.event("hall", "the same hall as the one saved: carrying on from move " + saved.index);
            return saved;
        }
        if (saved != null) {
            try {
                Files.move(file(mc), file(mc).resolveSibling(file(mc).getFileName() + ".old"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                Nookworks.LOGGER.warn("[bot] cannot put the old hall aside: {}", e.toString());
            }
        }
        Excavate fresh = new Excavate(hall);
        fresh.door = saved != null ? saved.door : null; // the same place: the door is where its ways come in
        if (saved != null) {
            fresh.stoneChests.addAll(saved.stoneChests);
        }
        return fresh;
    }

    // ---- the file

    static Path file(Minecraft mc) {
        return Bot.dir().resolve("bot_hall").resolve(WayBook.key(mc) + ".txt");
    }

    static @Nullable Excavate load(Minecraft mc) {
        Path f = file(mc);
        if (!Files.exists(f)) {
            return null;
        }
        try {
            Map<String, String> kv = new HashMap<>();
            for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                int eq = line.indexOf('=');
                if (eq > 0) {
                    kv.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
                }
            }
            String[] b = kv.get("box").split(" ");
            Hall.Box box = Hall.Box.of(Integer.parseInt(b[0]), Integer.parseInt(b[1]), Integer.parseInt(b[2]), Integer.parseInt(b[3]),
                    Integer.parseInt(b[4]), Integer.parseInt(b[5]));
            Hall hall = new Hall(box, Stairs.direction(kv.get("forward")), Stairs.direction(kv.get("side")),
                    Integer.parseInt(kv.getOrDefault("section", "0")), Boolean.parseBoolean(kv.getOrDefault("climbback", "false")));
            Excavate e = new Excavate(hall);
            e.index = Math.min(hall.moves.size(), Integer.parseInt(kv.getOrDefault("index", "0")));
            e.dug = Long.parseLong(kv.getOrDefault("dug", "0"));
            e.water = Integer.parseInt(kv.getOrDefault("water", "0"));
            e.lava = Integer.parseInt(kv.getOrDefault("lava", "0"));
            e.holes = Integer.parseInt(kv.getOrDefault("holes", "0"));
            e.torches = Integer.parseInt(kv.getOrDefault("torches", "0"));
            e.hammers = Integer.parseInt(kv.getOrDefault("hammers", "0"));
            e.worked = Long.parseLong(kv.getOrDefault("worked", "0"));
            e.swept = Integer.parseInt(kv.getOrDefault("swept", "-1"));
            for (String sc : kv.getOrDefault("stonechests", "").split(";")) {
                String[] d = sc.trim().split(" ");
                if (d.length == 3) {
                    e.stoneChests.add(new BlockPos(Integer.parseInt(d[0]), Integer.parseInt(d[1]), Integer.parseInt(d[2])));
                }
            }
            if (!kv.getOrDefault("door", "").isEmpty()) {
                String[] d = kv.get("door").split(" ");
                e.door = new BlockPos(Integer.parseInt(d[0]), Integer.parseInt(d[1]), Integer.parseInt(d[2]));
            }
            for (String pm : kv.getOrDefault("passed", "").split(";")) {
                int c = pm.indexOf(':');
                if (c > 0) {
                    e.passed.put(Integer.parseInt(pm.substring(0, c).trim()), pm.substring(c + 1).trim());
                }
            }
            String ores = kv.getOrDefault("ores", "");
            for (String o : ores.split(",")) {
                int c = o.indexOf(':');
                if (c > 0) {
                    e.ores.put(o.substring(0, c), Integer.parseInt(o.substring(c + 1)));
                }
            }
            return e;
        } catch (IOException | RuntimeException ex) {
            Nookworks.LOGGER.warn("[bot] cannot read {}: {}", f, ex.toString());
            return null;
        }
    }

    // ---- what is kept

    /** Stone and ground the dig brings up in heaps: thrown away when the bag fills (but {@link #SEAL_STACKS} stacks of
     *  what fills a hole). */
    static boolean junk(ItemStack s) {
        if (Bot.settings.keep.contains(s.getItem())) {
            return false; // asked for (bot set keep ...): the dirt and gravel for the Sifter, 2026-11-22
        }
        if (stewPart(s)) {
            return false; // a meal to be
        }
        if (s.is(Items.ROTTEN_FLESH) || s.is(net.minecraft.tags.ItemTags.SAPLINGS) || s.is(Items.FLINT)) {
            return true; // what the dig and the dark's mobs leave that it has no use for
        }
        if (s.isDamageableItem() && Inv.wornOut(s)) {
            return true; // worn-out hammers and pickaxes, kept and never used, filled the bag by midnight (2026-11-21)
        }
        if (!(s.getItem() instanceof BlockItem b)) {
            return false;
        }
        BlockState st = b.getBlock().defaultBlockState();
        if (st.is(Tags.BlockItems.ORES.block()) || st.hasBlockEntity()) {
            return false;
        }
        return Stairs.deepRock(st) || Bot.natural(st) || st.is(Tags.BlockItems.COBBLESTONES.block()) || st.is(Blocks.COBBLED_DEEPSLATE)
                || st.is(BlockTags.SAND) || st.is(Blocks.POINTED_DRIPSTONE) || st.is(Blocks.TUFF) || st.is(Blocks.CALCITE);
    }

    /** The inventory index of a stack to throw away, -1 if none: junk, but the fullest few stacks of what seals. */
    static int junkSlot(LocalPlayer player) {
        var inv = player.getInventory();
        List<Integer> keep = new ArrayList<>();
        List<Integer> seal = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && junk(s) && Inv.throwaway(s)) {
                seal.add(i);
            }
        }
        seal.sort((x, y) -> inv.getItem(y).getCount() - inv.getItem(x).getCount());
        keep.addAll(seal.subList(0, Math.min(SEAL_STACKS, seal.size())));
        // full stacks first, then the biggest: a stack just begun is left to fill (thrown as it came, it threw after every
        // blow - the user, 2026-11-21: 「一回掘るごとにアイテム捨てる動きがすごく無駄じゃない？」)
        int best = -1;
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty() || !junk(s) || keep.contains(i) || i == inv.getSelectedSlot()) {
                continue;
            }
            if (best < 0) {
                best = i;
                continue;
            }
            ItemStack b = inv.getItem(best);
            boolean full = s.getCount() >= s.getMaxStackSize();
            boolean bestFull = b.getCount() >= b.getMaxStackSize();
            if (full && !bestFull || full == bestFull && s.getCount() > b.getCount()) {
                best = i;
            }
        }
        return best;
    }

    /** Slots free when it starts throwing junk away, and how many a round of throwing frees. */
    static final int THROW_AT = 1;
    /** (All of it: every stack of junk but the three that seal. Thrown until four slots were free, the next blow's mixed
     *  stone filled them again, and it threw nearly every blow - the user, again, 2026-11-22: 「一つ掘るたびにアイテム
     *  捨てるの意味ないからやめろって言ったよね？」) */
    static final int THROW_TO = 36;

    static int freeSlots(LocalPlayer player) {
        int n = 0;
        for (int i = 0; i < 36; i++) {
            if (player.getInventory().getItem(i).isEmpty()) {
                n++;
            }
        }
        return n;
    }

    /** Whether breaking the block with the best tool it carries gives what it drops (ores that want iron do not, to stone). */
    static boolean harvestable(LocalPlayer player, BlockState state) {
        // only ores are worth leaving standing: stone broken by hand for nothing (no hammer left) is still out of the way
        return !state.is(Tags.BlockItems.ORES.block()) || !state.requiresCorrectToolForDrops() || player.getAbilities().instabuild
                || Inv.bestTool(player, state) != -2;
    }

    /** The block to fill with: the fullest stack of plain stone or ground (not what falls). */
    static @Nullable Block sealBlock(LocalPlayer player) {
        int best = -1;
        int count = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (Inv.throwaway(s) && s.getItem() instanceof BlockItem b && b.getBlock().defaultBlockState().isSolid() && s.getCount() > count) {
                best = i;
                count = s.getCount();
            }
        }
        return best < 0 ? null : ((BlockItem) player.getInventory().getItem(best).getItem()).getBlock();
    }

    /** Meals in the bag (food items, of anything that fills more than two points). */
    static int meals(LocalPlayer player) {
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (Inv.nutrition(s) > 2 && !Inv.harmful(s)) {
                n += s.getCount();
            }
        }
        return n;
    }

    /** Throws junk ({@link #junkSlot}) behind it. */
    static final class Throw implements Task {
        private final Direction back;
        private final int most;
        private int ticks;
        private int thrown;

        Throw(Direction back, int most) {
            this.back = back;
            this.most = most;
        }

        @Override
        public String describe() {
            return "throw away dug-up stone (" + this.thrown + " stacks)";
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            LocalPlayer player = mc.player;
            int slot = junkSlot(player);
            if (slot < 0 || this.thrown >= this.most || this.thrown > 0 && freeSlots(player) >= THROW_TO || ++this.ticks > 300) {
                return Result.DONE;
            }
            // thrown back along the lane it has dug, a few blocks off: dropped at its feet, it picked all of it up again
            // two seconds later while it still stood there blowing, and its bag was full again at once (2026-11-22)
            c.face(this.back.toYRot(), -25.0F);
            if (c.aimed(player, 8.0F) && this.ticks % 2 == 0) {
                var menu = player.inventoryMenu;
                Inv.click(mc, menu, Inv.menuSlot(menu, player.getInventory(), slot), 1, ContainerInput.THROW);
                this.thrown++;
            }
            return Result.RUNNING;
        }
    }

    private enum Phase { NEXT, GO, LOOK, BLOW, CLEAR, SEAL, FLOOR, TORCH, SWEEP }

    static final class Excavate implements Task, Bot.Resumable, Bot.ScreenTask {
        final Hall hall;
        /** The first move not yet done. */
        int index;
        long dug;
        final Map<String, Integer> ores = new TreeMap<>();
        int water;
        int lava;
        int holes;
        int torches;
        int hammers;
        /** Game ticks spent digging, over every run of this hall. */
        long worked;
        /** The last layer looked over when done. */
        int swept = -1;
        /** Where its own ways meet the hall (bot excavate door X Y Z): trips home and back go by it. */
        @Nullable BlockPos door;
        /** The chests it set down for its dug-up stone, by the store. */
        final List<BlockPos> stoneChests = new ArrayList<>();
        private long tripTriedAt = -100000;
        private long doorTriedAt = -100000;
        private long nightTripDay = -1;
        private boolean tripGotNothing;
        private boolean stairTried;
        private long swordTriedAt = -100000;
        private long lowSaidAt = -100000;

        private Phase phase = Phase.NEXT;
        private Hall.@Nullable Move move;
        private @Nullable Task sub;
        private boolean subMayFail;
        private @Nullable Runnable afterSub;
        private Acts.@Nullable Breaker breaker;
        private boolean lavaMode;
        private boolean started;
        private long lastTick = -1;
        private int goFails;
        private int skippedInARow;
        private int sealRounds;
        private int floorTries;
        private int clears;
        private int phaseTicks;
        private int shuffle;
        private int still;
        private int settle;
        private @Nullable Block struck;
        private boolean toldOneBlock;
        private final Set<BlockPos> left = new HashSet<>();
        private final Set<BlockPos> unsealable = new HashSet<>();
        /** The moves passed over and why ("water", "out of reach", "no headway", "trouble"): tried once more at the end,
         *  and what is left then said plainly - in solo trial 1 (2026-12-09) the dig said "done" with 18 of 396 blocks dug. */
        final Map<Integer, String> passed = new TreeMap<>();
        private final java.util.ArrayDeque<Integer> retry = new java.util.ArrayDeque<>();
        private boolean retryPass;
        private boolean retried;
        /** Over the whole dig: how often water was shut in each cell, and how often a block could not be set in one. The same
         *  flows came back again and again in solo trial 1 (shut 3, 2, 3, 2, 3 by one spot in 230 ticks), and one cell was
         *  tried eight times ("no way to set it down facing right"). */
        private final Map<BlockPos, Integer> shutAt = new HashMap<>();
        private final Map<BlockPos, Integer> notSetAt = new HashMap<>();
        private final Map<Block, Integer> before = new LinkedHashMap<>();
        private final Map<BlockPos, String> oresBefore = new HashMap<>();
        private int solidBefore;
        private long hammerTriedAt = -100000;
        private long torchTriedAt = -100000;
        private long shovelTriedAt = -100000;
        private long pickaxeTriedAt = -100000;
        private long fullToldAt = -100000;
        private long stashTriedAt = -100000;
        private int wetSkipped;
        private boolean stashGotNothing;
        private long noTorchToldAt = -100000;
        private long lastProgress = -1;
        private int progressIndex = -1;
        private int progressSweep = -1;
        private @Nullable BlockPos progressPos;
        private long foodToldAt = -100000;
        private boolean toldNoHammer;
        private final Set<String> toldNoTool = new HashSet<>();
        private int movesThisRun;
        // the look over a finished layer
        private @Nullable List<BlockPos> sweepList;
        private int sweepPass;
        private int sweepLayer = -1;
        private int sweepTorches;

        Excavate(Hall hall) {
            this.hall = hall;
        }

        @Override
        public String describe() {
            Hall.Move m = this.hall.moves.get(Math.min(this.index, this.hall.moves.size() - 1));
            return "excavate " + this.hall.box + ": " + this.where(m.segment()) + ", move " + this.index + "/" + this.hall.moves.size() + ", "
                    + this.dug + " blocks dug";
        }

        /** "section 2/9, layer 3/14 (y 32..34)" (no section with one). */
        String where(int segment) {
            int n = this.hall.layers.size();
            Hall.Layer l = this.hall.layers.get(segment % n);
            return (this.hall.sections.size() > 1 ? "section " + (segment / n + 1) + "/" + this.hall.sections.size() + ", " : "") + "layer "
                    + (segment % n + 1) + "/" + n + " (y " + l.bottom() + ".." + l.top() + ")";
        }

        private String numbers() {
            StringBuilder ore = new StringBuilder();
            for (var e : this.ores.entrySet()) {
                ore.append(ore.isEmpty() ? "" : ", ").append(e.getKey()).append(' ').append(e.getValue());
            }
            return this.dug + " blocks dug; ores: " + (ore.isEmpty() ? "none" : ore) + "; sealed: water " + this.water + ", lava " + this.lava
                    + ", holes " + this.holes + "; torches " + this.torches + "; hammers made " + this.hammers + "; " + this.worked / 1200 + " min";
        }

        void save(Minecraft mc) {
            StringBuilder ore = new StringBuilder();
            for (var e : this.ores.entrySet()) {
                ore.append(ore.isEmpty() ? "" : ",").append(e.getKey()).append(':').append(e.getValue());
            }
            List<String> lines = List.of("box=" + this.hall.box, "forward=" + this.hall.forward.getName(), "side=" + this.hall.side.getName(),
                    "section=" + (this.hall.sections.size() > 1 ? this.hall.sectionLength : 0), "climbback=" + this.hall.climbBack,
                    "index=" + this.index, "moves=" + this.hall.moves.size(), "dug=" + this.dug, "ores=" + ore, "water=" + this.water,
                    "lava=" + this.lava, "holes=" + this.holes, "torches=" + this.torches, "hammers=" + this.hammers, "worked=" + this.worked,
                    "swept=" + this.swept, "entry=" + this.hall.entry().toShortString().replace(",", ""),
                    "door=" + (this.door == null ? "" : this.door.toShortString().replace(",", "")),
                    "passed=" + String.join(";", this.passed.entrySet().stream().map(e -> e.getKey() + ":" + e.getValue()).toList()),
                    "stonechests=" + String.join(";", this.stoneChests.stream().map(p -> p.toShortString().replace(",", "")).toList()));
            Path f = file(mc);
            try {
                Files.createDirectories(f.getParent());
                Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
                Files.write(tmp, lines, StandardCharsets.UTF_8);
                Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                Nookworks.LOGGER.warn("[bot] cannot write {}: {}", f, e.toString());
            }
        }

        private void run(Task task, boolean mayFail, @Nullable Runnable after) {
            this.sub = task;
            this.subMayFail = mayFail;
            this.afterSub = after;
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            LocalPlayer player = mc.player;
            active = this.hall;
            lastHall = this.hall;
            running = this;
            long now = mc.level.getGameTime();
            if (this.lastTick >= 0 && now > this.lastTick && now - this.lastTick < 40) {
                this.worked += now - this.lastTick;
            }
            this.lastTick = now;
            if (!this.started) {
                this.started = true;
                Bot.event("hall", (this.index == 0 ? "start: " : "carry on at move " + this.index + ": ") + this.hall.box + " ("
                        + this.hall.width + " across, " + this.hall.length + " along, " + this.hall.box.sizeY() + " high; " + this.hall.layers.size()
                        + " layers, " + this.hall.moves.size() + " moves), the way in at " + this.hall.entry().toShortString());
            }
            if (mc.gui.screen() != null && !(this.sub instanceof Bot.ScreenTask)) {
                player.closeContainer(); // a stray one: nothing of the dig's
                return Result.RUNNING;
            }
            // nothing done for three minutes (a loop no one foresaw): said, and the move passed over - the night goes on
            int at = this.move != null ? this.move.index() : this.index;
            if (this.lastProgress < 0 || this.sub instanceof SupplyTrip || at != this.progressIndex || this.phase == Phase.SWEEP && this.sweepList != null
                    && this.sweepList.size() != this.progressSweep || this.progressPos == null
                    || this.progressPos.distSqr(player.blockPosition()) > 16) {
                this.lastProgress = this.worked;
                this.progressIndex = at;
                this.progressSweep = this.sweepList == null ? -1 : this.sweepList.size();
                this.progressPos = player.blockPosition(); // (a long walk back is headway too)
            } else if (this.worked - this.lastProgress > (this.retryPass ? 1200 : 3600)) {
                // (a minute in the last try at the moves passed over: they were tried once already - round F's check
                // walked back and forth by the water three minutes for one)
                this.lastProgress = this.worked;
                Bot.event("hall", "no headway for " + (this.retryPass ? "a minute" : "3 minutes") + " at move " + this.index + " (" + this.phase + ", at "
                        + player.blockPosition().toShortString() + "): passed over");
                if (this.breaker != null) {
                    mc.gameMode.stopDestroyBlock();
                    this.breaker = null;
                }
                if (this.phase == Phase.SWEEP) {
                    this.sweepPass = 3;
                    this.sweepList = new ArrayList<>();
                    this.sweepTorches = 99;
                } else if (this.move == null) {
                    if (!this.retryPass) {
                        this.index++; // stuck between moves (upkeep): on to the next all the same
                    }
                    this.hammerTriedAt = now;
                    this.torchTriedAt = now;
                    this.phase = Phase.NEXT;
                } else {
                    this.doneMove(mc, "no headway");
                }
                if (this.sub != null) {
                    this.sub.cancel(mc);
                    this.sub = null;
                    this.afterSub = null;
                }
                return Result.RUNNING;
            }
            if (this.sub != null) {
                Result r = this.sub.tick(mc, c);
                if (r == Result.RUNNING) {
                    return r;
                }
                Task done = this.sub;
                this.sub = null;
                done.cancel(mc);
                Runnable after = this.afterSub;
                this.afterSub = null;
                if (r == Result.FAILED && !this.subMayFail) {
                    Bot.fail(done.describe() + " failed");
                    return this.stop(mc, Result.FAILED);
                }
                if (after != null) {
                    after.run();
                }
                return Result.RUNNING;
            }
            try {
                return switch (this.phase) {
                    case NEXT -> this.next(mc, player);
                    case GO -> this.go(mc, player, c);
                    case LOOK -> this.look(mc);
                    case BLOW -> this.blow(mc, player, c);
                    case CLEAR -> this.clear(mc, player, c);
                    case SEAL -> this.seal(mc, player);
                    case FLOOR -> this.floor(mc, player);
                    case TORCH -> this.torch(mc, player);
                    case SWEEP -> this.sweep(mc, player, c);
                };
            } catch (RuntimeException e) {
                Nookworks.LOGGER.warn("[bot] excavate", e);
                Bot.event("hall", "trouble at move " + this.index + " (" + e + "): skipped");
                this.doneMove(mc, "trouble");
                return Result.RUNNING;
            }
        }

        private Result stop(Minecraft mc, Result r) {
            this.save(mc);
            if (active == this.hall) {
                active = null;
            }
            if (running == this) {
                running = null;
            }
            return r;
        }

        // ---- between moves

        private Result next(Minecraft mc, LocalPlayer player) {
            if (this.index >= this.hall.moves.size()) {
                int lastSeg = this.hall.moves.get(this.hall.moves.size() - 1).segment();
                if (this.swept < lastSeg) {
                    return this.startSweep(lastSeg);
                }
                // the moves passed over (water, out of reach, no headway): one more try at each, then a plain word - and
                // any move whose cells still stand, passed or not (a dig saved by an older build knew no passed moves: the
                // trial's room, 18 of 396 dug, came back "done", then "not finished" with nothing tried)
                if (!this.retried) {
                    for (Hall.Move mv : this.hall.moves) {
                        if (!this.passed.containsKey(mv.index()) && !this.clearAlready(mc, mv)) {
                            this.passed.put(mv.index(), "still standing");
                        }
                    }
                }
                if (!this.passed.isEmpty() && !this.retried) {
                    this.retried = true;
                    this.retryPass = true;
                    this.retry.clear();
                    this.retry.addAll(this.passed.keySet());
                    Bot.event("hall", this.passed.size() + " moves passed over (" + this.whyPassed() + "): one more try at each");
                }
                while (this.retryPass && !this.retry.isEmpty()) {
                    Hall.Move r = this.hall.moves.get(this.retry.peekFirst());
                    if (this.clearAlready(mc, r)) {
                        this.retry.pollFirst();
                        this.passed.remove(r.index());
                        continue;
                    }
                    // passed for water and wet still: not swum into again (it tried, and the water won) - in round F's
                    // check, the trial's room (an aquifer from y 47 to 51) took it under eight times and to 2 hearts
                    if ("water".equals(this.passed.get(r.index())) && (Hall.wet(mc.level, r.step()) || Hall.wetBy(mc.level, r.stand())
                            || Hall.wetBy(mc.level, r.stand().above()) || nearWetZone(r.stand()))) {
                        this.retry.pollFirst();
                        continue;
                    }
                    if (this.upkeep(mc, player, r)) {
                        return Result.RUNNING;
                    }
                    this.retry.pollFirst();
                    return this.begin(r);
                }
                return this.finish(mc);
            }
            Hall.Move m = this.hall.moves.get(this.index);
            if (this.index > 0) {
                Hall.Move prev = this.hall.moves.get(this.index - 1);
                if (prev.segment() != m.segment() && this.swept < prev.segment()) {
                    return this.startSweep(prev.segment());
                }
            }
            if (this.upkeep(mc, player, m)) {
                return Result.RUNNING;
            }
            // away from the hall (home after a death, a client start there): back to its door by its own ways first - a
            // walk straight there went over the ground and the lake (2026-11-22)
            BlockPos feet = Walker.feetCell(player);
            if (this.door != null && !inHall(mc) && !this.hall.box.contains(feet) && feet.distSqr(this.door) > 36
                    && mc.level.getGameTime() - this.doorTriedAt > 1200) {
                this.doorTriedAt = mc.level.getGameTime();
                BlockPos d = this.door;
                this.run(MoveTasks.travel(mc, Goal.near(d, 2.0), d, "back to the hall's door at " + d.toShortString() + " by its own way"), true, null);
                return Result.RUNNING;
            }
            // moves already done (resumed, or a cave did them) are passed over, many a tick
            for (int k = 0; k < 64 && this.index < this.hall.moves.size(); k++) {
                m = this.hall.moves.get(this.index);
                if (!this.clearAlready(mc, m)) {
                    break;
                }
                if (this.index + 1 < this.hall.moves.size() && this.hall.moves.get(this.index + 1).segment() != m.segment()) {
                    this.index++;
                    return Result.RUNNING; // the next layer starts with the look over this one
                }
                this.index++;
            }
            if (this.index >= this.hall.moves.size()) {
                return Result.RUNNING;
            }
            m = this.hall.moves.get(this.index);
            if (m.index() == 0 || this.hall.moves.get(m.index() - 1).segment() != m.segment()) {
                Bot.event("hall", this.where(m.segment()) + " begins" + (m.part() == Hall.Part.IN ? " (in, and up the stair across it)" : "")
                        + "; " + this.numbers());
            }
            return this.begin(m);
        }

        /** Why the moves passed over were: "water 12, out of reach 3". */
        private String whyPassed() {
            Map<String, Integer> n = new TreeMap<>();
            for (String why : this.passed.values()) {
                n.merge(why, 1, Integer::sum);
            }
            StringBuilder b = new StringBuilder();
            for (var e : n.entrySet()) {
                b.append(b.isEmpty() ? "" : ", ").append(e.getKey()).append(' ').append(e.getValue());
            }
            return b.toString();
        }

        /**
         * The end of the dig: "done" only when the box is dug out - but for blocks it chose to leave (no tool that gets them,
         * a few that would not clear). Else it fails and says what is left and why, and {@code bot excavate resume} tries the
         * moves passed over once more.
         */
        private Result finish(Minecraft mc) {
            this.retryPass = false;
            int total = 0;
            int standing = 0;
            int leftStanding = 0;
            int unloaded = 0;
            Hall.Box b = this.hall.box;
            for (BlockPos p : BlockPos.betweenClosed(b.x1(), b.y1(), b.z1(), b.x2(), b.y2(), b.z2())) {
                total++;
                if (!mc.level.hasChunkAt(p)) {
                    unloaded++;
                } else if (clearable(mc, p)) {
                    if (this.left.contains(p)) {
                        leftStanding++;
                    } else {
                        standing++;
                    }
                }
            }
            // (all that stands is counted: the cells it left be, by water or with no tool, are said apart - not "0 of 396
            // standing" for a room of water, as round F's first word had it)
            String leftBe = leftStanding == 0 ? "" : " (" + leftStanding + " of them left be: water by them, no tool for them, or they filled again)";
            if (this.passed.isEmpty() && standing <= Math.max(2, total / 100)) {
                Bot.event("hall", "done: " + this.hall.box + " dug out" + (leftStanding == 0 ? "" : " but " + leftStanding
                        + " blocks left be (no tool for them, or they filled again)") + "; " + this.numbers());
                return this.stop(mc, Result.DONE);
            }
            standing += leftStanding;
            String why = this.passed.isEmpty() ? "missed by the moves" : "moves passed over: " + this.whyPassed();
            Bot.event("hall", "not finished: " + standing + " of " + total + " blocks still standing" + leftBe + (unloaded > 0 ? " (" + unloaded + " not loaded)" : "")
                    + "; " + why + "; " + this.numbers());
            boolean wet = this.passed.containsValue("water");
            say(mc, wet ? "部屋、全部は掘れなかった…水が止まらないところが残ってる" : "部屋、全部は掘れなかった…届かないところが残ってる");
            Bot.fail("excavate not finished: " + standing + " of " + total + " blocks still standing (" + why + ")"
                    + (this.passed.isEmpty() ? ": off the moves' reach" : ": bot excavate resume tries them again"));
            return this.stop(mc, Result.FAILED);
        }

        /** A move begun: walked to, struck, cleared, sealed, floored and lit. */
        private Result begin(Hall.Move m) {
            this.move = m;
            this.stairTried = false;
            this.unsealable.clear();
            this.goFails = 0;
            this.sealRounds = 0;
            this.floorTries = 0;
            this.clears = 0;
            this.phase = Phase.GO;
            return Result.RUNNING;
        }

        /** Whether every cell the move opens is open already (and loaded: an unloaded one reads as air). */
        private boolean clearAlready(Minecraft mc, Hall.Move m) {
            for (BlockPos p : m.open()) {
                if (!mc.level.hasChunkAt(p)) {
                    return false;
                }
                if (clearable(mc, p) && !this.left.contains(p) || mc.level.getFluidState(p).isSource()) {
                    return false;
                }
            }
            return true;
        }

        /** A block to break: neither open to walk through nor a fluid (water is filled first, then dug). */
        private static boolean clearable(Minecraft mc, BlockPos p) {
            BlockState s = mc.level.getBlockState(p);
            return !Stairs.passable(mc.level, p, s) && s.getFluidState().isEmpty() && !s.is(Blocks.TORCH) && !s.is(Blocks.WALL_TORCH);
        }

        /** Keeping itself going between moves: true when a chore was started. */
        private boolean upkeep(Minecraft mc, LocalPlayer player, Hall.Move m) {
            long now = mc.level.getGameTime();
            if (Bot.settings.throwJunk && freeSlots(player) <= THROW_AT && junkSlot(player) >= 0) {
                this.run(new Throw(m.step().dir().getOpposite(), 36), true, null);
                return true;
            }
            // the bag nearly full: one walk to the chest room - what it keeps (dirt, gravel, ores) into the store, the dug-up
            // stone and worn-out tools into stone chests of its own, made from its logs as they fill; nothing left on the
            // ground (the user, 2026-11-22: 「なんかチェストとか木箱とかに入れれば？ワールド重くなるし」)
            if (!Bot.settings.throwJunk && freeSlots(player) <= 3 && Bot.settings.store != null
                    && now - this.stashTriedAt > (this.stashGotNothing ? 24000 : 1200)) {
                this.stashTriedAt = now;
                int freeBefore = freeSlots(player);
                Bot.event("hall", "bag nearly full: to the chest room (keepings to " + Bot.settings.store.toShortString() + ", stone to its stone chests)");
                this.run(new StoneStash(this, true), true, () -> {
                    this.stashGotNothing = freeSlots(mc.player) <= freeBefore;
                    Bot.event("hall", "chest room: " + (freeSlots(mc.player) - freeBefore) + " slots emptied; stone chests "
                            + this.stoneChests.size() + (this.stashGotNothing ? " (" + Bot.lastFailure() + ")" : ""));
                    this.stashTriedAt = mc.level.getGameTime();
                    this.save(mc);
                });
                return true;
            }
            if (freeSlots(player) == 0 && now - this.fullToldAt > 12000) {
                this.fullToldAt = now;
                Bot.event("hall", "bag full of what it keeps: what it digs lies where it falls (put things in a chest for it)");
            }
            boolean creative = player.getAbilities().instabuild;
            // hammers made while one is still left (with none, it broke stone by hand for minutes: the pickaxe wore out
            // with them), three at a time, room made for them first
            int usable = Inv.count(player, s -> s.is(Hammers.TAG) && !Inv.wornOut(s));
            if (!creative && usable <= 1 && now - this.hammerTriedAt > (usable == 0 ? 300 : 1200)) {
                this.hammerTriedAt = now;
                int stone = Inv.count(player, s -> s.is(net.minecraft.tags.ItemTags.STONE_TOOL_MATERIALS));
                int wood = Inv.count(player, s -> s.is(Items.STICK)) / 2 + Inv.count(player, s -> s.is(net.minecraft.tags.ItemTags.PLANKS))
                        + 4 * Inv.count(player, s -> s.is(net.minecraft.tags.ItemTags.LOGS));
                int n = Math.min(HAMMER_BATCH, Math.min(stone / 5, wood));
                // room for the table, the sticks and the hammers: as many made as there is room for (thrown at its
                // feet to make room, the junk was picked straight up again, and it threw and crafted in a loop for an hour,
                // 2026-11-22); none, and none left: what it keeps taken to the store chest
                if (n > 0 && freeSlots(player) < 3 && usable == 0) {
                    if (Bot.settings.store != null && now - this.stashTriedAt > 1200) {
                        this.stashTriedAt = now;
                        this.hammerTriedAt = now - 1200;
                        Bot.event("hall", "no room to make hammers: taking what it keeps to the chest at " + Bot.settings.store.toShortString());
                        this.run(new ItemTasks.Deposit(Bot.settings.store, "loot"), true, null);
                        return true;
                    }
                }
                n = Math.min(n, freeSlots(player) - 2);
                if (n > 0) {
                    int had = Inv.count(player, s -> s.is(ModItems.STONE_HAMMER.get()) && !Inv.wornOut(s));
                    Bot.event("hall", (usable == 0 ? "the hammer is worn out" : "one hammer left") + ": making " + n + " stone ones");
                    this.craftHere(mc, ModItems.STONE_HAMMER.get(), n, () -> this.hammers += Math.max(0,
                            Inv.count(mc.player, s -> s.is(ModItems.STONE_HAMMER.get()) && !Inv.wornOut(s)) - had));
                    return true;
                }
                if (usable == 0 && !this.toldNoHammer) {
                    this.toldNoHammer = true;
                    Bot.event("hall", freeSlots(player) <= 1 ? "no room in the bag to make a hammer: a block at a time"
                            : "no hammer, nor what makes one (5 stone, wood): a block at a time");
                }
            }
            // a shovel for the gravel and sand that fall out of the ceiling (the hammer takes them at a hand's pace)
            if (!creative && Inv.find(player, s -> s.is(net.minecraft.tags.ItemTags.SHOVELS) && !Inv.wornOut(s)) < 0 && now - this.shovelTriedAt > 6000
                    && Inv.count(player, s -> s.is(net.minecraft.tags.ItemTags.STONE_TOOL_MATERIALS)) >= 1
                    && Inv.count(player, s -> s.is(Items.STICK) || s.is(net.minecraft.tags.ItemTags.PLANKS) || s.is(net.minecraft.tags.ItemTags.LOGS)) > 0) {
                this.shovelTriedAt = now;
                this.craftHere(mc, Items.STONE_SHOVEL, 1, () -> {});
                return true;
            }
            // a sword: the dark hall's zombies beat it bare-handed again and again (2026-11-22) - iron if it has two ingots,
            // else stone
            if (!creative && Inv.find(player, s -> s.is(net.minecraft.tags.ItemTags.SWORDS) && !Inv.wornOut(s)) < 0 && now - this.swordTriedAt > 6000
                    && Inv.count(player, s -> s.is(Items.STICK) || s.is(net.minecraft.tags.ItemTags.PLANKS) || s.is(net.minecraft.tags.ItemTags.LOGS)) > 0
                    && freeSlots(player) >= 2) {
                this.swordTriedAt = now;
                if (Inv.count(player, s -> s.is(Items.IRON_INGOT)) >= 2) {
                    this.craftHere(mc, Items.IRON_SWORD, 1, () -> {});
                    return true;
                }
                if (Inv.count(player, s -> s.is(net.minecraft.tags.ItemTags.STONE_TOOL_MATERIALS)) >= 2) {
                    this.craftHere(mc, Items.STONE_SWORD, 1, () -> {});
                    return true;
                }
            }
            int torchesHeld = Inv.count(player, s -> s.is(Items.TORCH));
            if (!creative && torchesHeld < 6 && now - this.torchTriedAt > 1200) {
                this.torchTriedAt = now;
                int coal = Inv.count(player, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL));
                boolean wood = Inv.count(player, s -> s.is(Items.STICK) || s.is(net.minecraft.tags.ItemTags.PLANKS) || s.is(net.minecraft.tags.ItemTags.LOGS)) > 0;
                if (coal > 0 && wood) {
                    this.run(new Crafting.Craft(Items.TORCH, Math.min(32, 4 * coal)), true, null);
                    return true;
                }
                // no coal: charcoal from its logs at a furnace (one made and set down by it if none is near) - the dark
                // hall's zombies knocked it off the edges (2026-11-22)
                int log = Inv.find(player, s -> s.is(net.minecraft.tags.ItemTags.LOGS));
                boolean furnace = Inv.find(player, s -> s.is(Items.FURNACE)) >= 0
                        || Inv.count(player, s -> s.is(net.minecraft.tags.ItemTags.STONE_CRAFTING_MATERIALS)) >= 8
                        || Scan.nearest(mc, ItemTasks::isFurnace, 24, java.util.Set.of()) != null;
                if (coal == 0 && torchesHeld == 0 && log >= 0 && player.getInventory().getItem(log).getCount() >= 4 && freeSlots(player) >= 2
                        && furnace) {
                    net.minecraft.world.item.Item logItem = player.getInventory().getItem(log).getItem();
                    int sapling = Inv.find(player, s -> s.is(net.minecraft.tags.ItemTags.SAPLINGS));
                    Bot.event("hall", "no torches nor coal: charcoal from " + Bot.name(logItem));
                    this.run(new ItemTasks.Smelt(logItem, 3, sapling >= 0 ? player.getInventory().getItem(sapling).getItem() : null), true,
                            () -> {
                                if (Inv.count(mc.player, s -> s.is(Items.CHARCOAL)) == 0) {
                                    // (not tried again till the torch round comes back: retried at once, it failed every three
                                    // ticks with no stone for the furnace, 2026-11-22)
                                    Bot.event("hall", "no charcoal made: " + Bot.lastFailure());
                                    this.torchTriedAt = mc.level.getGameTime();
                                } else {
                                    this.torchTriedAt = mc.level.getGameTime() - 1200; // torches made at once
                                }
                            });
                    return true;
                }
                if (torchesHeld == 0 && now - this.noTorchToldAt > 12000) {
                    this.noTorchToldAt = now;
                    Bot.event("hall", "no torches left, nor coal and wood for more");
                }
            }
            if (!creative && meals(player) <= 2 && now - this.foodToldAt > 12000) {
                this.foodToldAt = now;
                Bot.event("hall", "food low: " + meals(player) + " left (food " + player.getFoodData().getFoodLevel() + ")");
            }
            if (!creative && this.trip(mc, player, now)) {
                return true;
            }
            // hurt, it eats up to the 18 that heals (left at 15 food, it stayed at half health for good, 2026-11-21)
            if (!creative && player.getHealth() < 16.0F && player.getFoodData().getFoodLevel() < 18 && Inv.bestFood(player, false) >= 0
                    && Bot.nearestHostile(player, 12.0) == null) {
                this.run(new ItemTasks.Eat(false), true, null);
                return true;
            }
            if (!creative && player.getHealth() < 10.0F && player.getFoodData().getFoodLevel() >= 18 && Bot.nearestHostile(player, 12.0) == null) {
                this.run(new MoveTasks.Wait(100), true, null); // healing (it eats by itself when hungry)
                return true;
            }
            return false;
        }

        /**
         * Short of what keeps the dig going (food, or wood for the next hammers): a supply trip ({@link SupplyTrip}),
         * by day to the store's chests and home, at night to the chests only, once. True when one was started.
         */
        private boolean trip(Minecraft mc, LocalPlayer player, long now) {
            // (not while it is full: two carrots and a full stomach sent it up to the house in front of the user)
            // (and badly hurt with nothing to eat: at 5 health and 16 food it does not heal, and it went on up to the zombies)
            boolean food = meals(player) < FOOD_TRIP && (player.getFoodData().getFoodLevel() < 16 || player.getHealth() < 12.0F);
            int usable = Inv.count(player, s -> s.is(Hammers.TAG) && !Inv.wornOut(s));
            boolean wood = usable <= 1 && woodUnits(player) < 1;
            // no torches and nothing to make them of: the hall goes dark, and the dark hall's zombies knocked it off the
            // edges (2026-11-22)
            boolean light = Inv.count(player, s -> s.is(Items.TORCH)) == 0 && Inv.count(player, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL)) == 0;
            if (!food && !wood && !light) {
                return false;
            }
            long time = mc.level.getDefaultClockTime();
            long day = Math.floorDiv(time, 24000L);
            boolean byDay = dev.nookworks.dev.bot.BotRules.farTrip(time, player.getHealth());
            // (counted from the last trip's end: from its start, a trip of five minutes was followed by the next at once)
            if (byDay ? now - this.tripTriedAt < (this.tripGotNothing ? 24000 : 6000) : this.nightTripDay == day) {
                if (food && now - this.lowSaidAt > 12000) {
                    this.lowSaidAt = now;
                    say(mc, meals(player) == 0 ? "ごはん、もうないよ…" : "ごはん、残り少ないよ…");
                }
                return false;
            }
            this.tripTriedAt = now;
            if (!byDay) {
                this.nightTripDay = day; // the chests only, once a night
            }
            this.lowSaidAt = now;
            BlockPos feet = Walker.feetCell(player);
            boolean fromHome = Bot.settings.home != null && !inHall(mc) && feet.closerThan(Bot.settings.home, 16);
            Bot.event("hall", "short of " + (food ? "food (" + meals(player) + " meals) " : "") + (wood ? "wood for hammers " : "")
                    + (light ? "torches " : "") + ": a supply trip" + (fromHome ? " from home" : byDay ? " to the chests and home" : " to the chests"));
            say(mc, food ? (byDay ? "ごはんが少なくなってきたから、取ってくるね！" : "ごはん少ないから、チェスト見てくるね！")
                    : wood ? "ハンマーの材料がないから、取ってくるね！" : "松明がなくなっちゃったから、取ってくるね！");
            int mealsBefore = meals(player);
            int woodBefore = woodUnits(player);
            SupplyTrip t = new SupplyTrip(this.door, fromHome);
            t.towardHall = this.hall.forward;
            t.dig = this;
            this.run(t, true, () -> {
                this.tripTriedAt = mc.level.getGameTime();
                this.tripGotNothing = meals(mc.player) <= mealsBefore && woodUnits(mc.player) <= woodBefore;
                // the chests were seen on this trip: not again tonight (a day trip that ended after 8000 was followed by a
                // trip to the chests at once)
                this.nightTripDay = Math.floorDiv(mc.level.getDefaultClockTime(), 24000L);
            });
            return true;
        }

        /** An iron pickaxe made for an ore the stone tools would break for nothing: true when the craft was started. */
        private boolean mayMakePickaxe(Minecraft mc, LocalPlayer player) {
            long now = mc.level.getGameTime();
            if (player.getAbilities().instabuild || now - this.pickaxeTriedAt < 6000 || Inv.count(player, s -> s.is(Items.IRON_INGOT)) < 3
                    || freeSlots(player) < 1) {
                return false;
            }
            this.pickaxeTriedAt = now;
            Bot.event("hall", "an ore the stone tools would break for nothing: making an iron pickaxe");
            this.craftHere(mc, Items.IRON_PICKAXE, 1, () -> {});
            return true;
        }

        /** Crafts with a table set down by the dig, and picks the table up again after (none left floating in the hall). */
        private void craftHere(Minecraft mc, net.minecraft.world.item.Item item, int n, Runnable then) {
            this.craftHere(mc, item, n, then, false);
        }

        private void craftHere(Minecraft mc, net.minecraft.world.item.Item item, int n, Runnable then, boolean tableMade) {
            Set<BlockPos> tables = tablesNear(mc);
            // no table by it nor in the bag: one made from its wood first (in the hand's grid), so that it too is set down
            // beside it - the craft's own table went wherever the craft walked it to
            if (tables.isEmpty() && !tableMade && Inv.find(mc.player, s -> s.is(Items.CRAFTING_TABLE)) < 0 && woodUnits(mc.player) >= 4
                    && this.tableSpot(mc) != null) {
                this.run(new Crafting.Craft(Items.CRAFTING_TABLE, 1), true, () -> this.craftHere(mc, item, n, then, true));
                return;
            }
            // its own table set down beside it on the hall's floor first, as the hall's other blocks are (the craft's own
            // way to a table walked it off a dug-out section's edge twice, 2026-11-22)
            BlockPos spot = this.tableSpot(mc);
            if (tables.isEmpty() && spot != null && Inv.find(mc.player, s -> s.is(Items.CRAFTING_TABLE)) >= 0) {
                this.run(build(this.hall, List.of(new WorkTasks.Target(spot, Blocks.CRAFTING_TABLE.defaultBlockState())), "a crafting table"), true,
                        () -> this.craftWith(mc, item, n, then, tables));
                return;
            }
            this.craftWith(mc, item, n, then, tables);
        }

        /** A cell beside the feet, in the hall, open, on its floor: where its crafting table goes. */
        private @Nullable BlockPos tableSpot(Minecraft mc) {
            BlockPos feet = Walker.feetCell(mc.player);
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos p = feet.relative(d);
                if (this.hall.box.contains(p) && mc.level.getBlockState(p).isAir()
                        && mc.level.getBlockState(p.below()).isFaceSturdy(mc.level, p.below(), Direction.UP)) {
                    return p;
                }
            }
            return null;
        }

        private void craftWith(Minecraft mc, net.minecraft.world.item.Item item, int n, Runnable then, Set<BlockPos> tables) {
            this.run(new Crafting.Craft(item, n), true, () -> {
                then.run();
                List<BlockPos> ours = new ArrayList<>();
                for (BlockPos p : tablesNear(mc)) {
                    if (!tables.contains(p) && this.hall.box.contains(p)) {
                        ours.add(p);
                    }
                }
                if (!ours.isEmpty()) {
                    this.run(new PickUp(ours, Items.CRAFTING_TABLE), true, null);
                }
            });
        }

        private static Set<BlockPos> tablesNear(Minecraft mc) {
            Set<BlockPos> out = new HashSet<>();
            BlockPos at = mc.player.blockPosition();
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-6, -3, -6), at.offset(6, 3, 6))) {
                if (mc.level.getBlockState(p).is(Blocks.CRAFTING_TABLE)) {
                    out.add(p.immutable());
                }
            }
            return out;
        }

        // ---- a move

        private Result go(Minecraft mc, LocalPlayer player, Controls c) {
            Hall.Move m = this.move;
            BlockPos feet = Walker.feetCell(player);
            if (feet.equals(m.stand()) && (player.onGround() || player.isInWater())) {
                this.floorTries = 0;
                this.phase = Phase.LOOK;
                return Result.RUNNING;
            }
            // (the way into a section - the stair up - is dug and its water shut even so: passed over, it left the
            // next section's top out of reach, and NookAI stood idle on the floor, 2026-11-21)
            boolean way = m.part() == Hall.Part.IN || m.part() == Hall.Part.UP || m.part() == Hall.Part.ENTRY;
            boolean wetHere = Hall.wet(mc.level, m.step()) || Hall.wetBy(mc.level, m.stand()) || Hall.wetBy(mc.level, m.stand().above());
            // (dry off, water is shut and dug through - but not where it had to swim up for air: there it cannot keep up)
            // (in a flooded pocket's zone, wet now or not: the move is left - it walked in for one and stuck there, 2026-11-22)
            if ((Bot.settings.dry && wetHere || nearWetZone(m.stand())) && !way) {
                this.left.addAll(m.open());
                this.wetSkipped++;
                if (this.wetSkipped % 20 == 1) {
                    Bot.event("hall", "water by move " + m.index() + " at " + m.step().to().toShortString() + ": left be (" + this.wetSkipped
                            + " moves left so far)");
                }
                this.doneMove(mc, "water");
                return Result.RUNNING;
            }
            if (this.goFails >= 3) {
                Bot.event("hall", "could not get to " + m.stand().toShortString() + " for move " + m.index() + " (" + m.part() + "): passed over");
                this.doneMove(mc, "out of reach");
                return Result.RUNNING;
            }
            // nothing to stand on there (a lane over the stair up, a cave): a floor set down first, from the floor beside
            BlockPos under = m.stand().below();
            // (the way in over a section already dug out had none: it fell 36 blocks, 2026-11-21)
            if ((this.hall.box.contains(under) || under.getY() == this.hall.box.y1() - 1 || this.hall.mayDig(under)) && this.floorTries < 2
                    && mc.level.getBlockState(under).getCollisionShape(mc.level, under).isEmpty()) {
                this.floorTries++;
                Block block = sealBlock(player);
                if (block != null) {
                    this.run(build(this.hall, List.of(new WorkTasks.Target(under, block.defaultBlockState())), "a floor at " + under.toShortString()),
                            true, null);
                    return Result.RUNNING;
                }
            }
            // far below the move (on the floor after a death): up the section's own stair - a way up it dug for itself
            // ran by the dug-out section's edge, and it slipped off four times running (2026-11-22)
            // (not for the stair's own moves: the stair not cut yet, it dug a way of its own up through the rock to it, a
            // block and a turn round at a time - 「一回掘るごとに一回転してから次を掘る」, 2026-11-22)
            if (m.stand().getY() - feet.getY() > 4 && !this.stairTried && m.part() != Hall.Part.IN && m.part() != Hall.Part.UP) {
                List<BlockPos> stair = new ArrayList<>();
                for (Hall.Move u : this.hall.moves) {
                    if (u.section() == m.section() && (u.part() == Hall.Part.IN || u.part() == Hall.Part.UP)
                            && u.stand().getY() <= m.stand().getY() && (stair.isEmpty() || !stair.get(stair.size() - 1).equals(u.stand()))) {
                        stair.add(u.stand());
                    }
                }
                if (!stair.isEmpty()) {
                    this.stairTried = true;
                    List<BlockPos> points = new ArrayList<>();
                    for (int i = 0; i < stair.size(); i++) {
                        if (i % 3 == 0 || i == stair.size() - 1) {
                            points.add(stair.get(i));
                        }
                    }
                    Bot.event("hall", "up the section's stair to move " + m.index() + " (" + points.size() + " waypoints from "
                            + points.get(0).toShortString() + ")");
                    this.run(new MoveTasks.Via(points, Goal.at(m.stand()), "up the section's stair to move " + m.index()), true, () -> {
                        LocalPlayer me = mc.player;
                        if (!Walker.feetCell(me).equals(m.stand())) {
                            this.goFails++;
                        }
                    });
                    return Result.RUNNING;
                }
            }
            this.run(new MoveTasks.Goto(Goal.at(m.stand()), "to move " + m.index()), true, () -> {
                LocalPlayer me = mc.player;
                if (!Walker.feetCell(me).equals(m.stand()) || !me.onGround() && !me.isInWater()) {
                    this.goFails++;
                }
            });
            return Result.RUNNING;
        }

        private Result look(Minecraft mc) {
            Hall.Move m = this.move;
            this.lavaMode = Hall.lavaBy(mc.level, m.step());
            this.before.clear();
            this.oresBefore.clear();
            this.solidBefore = 0;
            for (BlockPos p : m.open()) {
                if (clearable(mc, p)) {
                    this.solidBefore++;
                    String ore = Hall.oreName(mc.level.getBlockState(p));
                    if (ore != null) {
                        this.oresBefore.put(p, ore);
                    }
                }
            }
            if (this.lavaMode) {
                Bot.event("hall", "lava by move " + m.index() + " at " + m.step().to().toShortString() + ": a block at a time, the lava shut as it shows");
            }
            this.phaseTicks = 0;
            this.shuffle = 0;
            this.still = 0;
            this.settle = 0;
            this.struck = null;
            this.phase = this.lavaMode ? Phase.CLEAR : Phase.BLOW;
            return Result.RUNNING;
        }

        /** One blow of the hammer at the middle of the 3x3 ahead (as the stair dig strikes). */
        private Result blow(Minecraft mc, LocalPlayer player, Controls c) {
            Stairs.Step s = this.move.step();
            BlockState aim = mc.level.getBlockState(s.aim());
            int hammer = DigTasks.bestHammer(player);
            if (this.struck != null) {
                aim = this.struck.defaultBlockState();
            }
            if (Stairs.passable(mc.level, s.aim(), aim) && this.struck == null || hammer < 0 || player.getAbilities().instabuild || !Stairs.hammerTakes(aim)
                    || !player.getInventory().getItem(hammer).isCorrectToolForDrops(aim) || !this.hall.box.contains(s.aim())) {
                this.phase = Phase.CLEAR;
                return Result.RUNNING;
            }
            BlockPos stand = s.from();
            double off = Math.hypot(stand.getX() + 0.5 - player.getX(), stand.getZ() + 0.5 - player.getZ());
            if (off > 0.3 && this.shuffle++ < 40) {
                Walker.shuffleToward(player, c, stand.getX() + 0.5, stand.getZ() + 0.5, Walker.nearDrop(mc.level, stand));
                return Result.RUNNING;
            }
            if (!player.getMainHandItem().is(Hammers.TAG) || Inv.wornOut(player.getMainHandItem())) {
                Inv.hold(mc, hammer);
            }
            boolean sneak = Stairs.sneakForHammer(NookworksConfig.HAMMER_ACTIVATION.get());
            c.sneak = sneak;
            if (player.isShiftKeyDown() != sneak && this.struck == null) {
                return Result.RUNNING; // a tick for the sneak of the walk in to let go: struck still sneaking, the hammer took one block
            }
            if (this.struck == null) {
                this.struck = aim.getBlock();
            }
            Vec3 point = Stairs.aimPoint(s);
            c.lookAt(player, point);
            if (++this.phaseTicks > 600) {
                mc.gameMode.stopDestroyBlock();
                this.phase = Phase.CLEAR;
                return Result.RUNNING;
            }
            this.still = player.isShiftKeyDown() == sneak ? this.still + 1 : 0;
            boolean standing = !Stairs.passable(mc.level, s.aim(), mc.level.getBlockState(s.aim()));
            if (standing && this.still >= 4 && player.getMainHandItem().is(Hammers.TAG) && Controls.looking(player, point, 2.5F)
                    && Acts.inReach(player, point)) {
                mc.gameMode.continueDestroyBlock(s.aim(), s.face());
                Acts.swing(mc, true);
            }
            if (standing) {
                return Result.RUNNING;
            }
            mc.gameMode.stopDestroyBlock();
            int leftOf = 0;
            for (BlockPos p : s.open()) {
                if (mc.level.getBlockState(p).is(this.struck)) {
                    leftOf++;
                }
            }
            if (leftOf > 0 && ++this.settle < 10) {
                return Result.RUNNING; // the rest of the 3x3 as the server's word of it comes
            }
            if (leftOf >= 4 && !this.toldOneBlock) {
                this.toldOneBlock = true;
                Bot.event("hall", "the hammer took one block only (" + leftOf + " of " + Bot.id(this.struck) + " left at " + s.aim().toShortString()
                        + "): is hammer.activation set otherwise?");
            }
            this.phase = Phase.CLEAR;
            return Result.RUNNING;
        }

        /** What the blow left, a block at a time (top first: what falls comes down into cells still to clear); by lava,
         *  each one's lava shut before the next. */
        private Result clear(Minecraft mc, LocalPlayer player, Controls c) {
            Hall.Move m = this.move;
            if (this.breaker != null) {
                if (!this.breaker.tick(mc, c)) {
                    return Result.RUNNING;
                }
                String why = this.breaker.failure();
                BlockPos p = this.breaker.pos;
                this.breaker = null;
                if (why != null) {
                    if (why.startsWith("out of reach")) {
                        this.goFails++;
                        this.phase = Phase.GO; // put off its stand meanwhile
                        return Result.RUNNING;
                    }
                    this.left.add(p);
                    Bot.event("hall", "left " + Bot.id(mc.level.getBlockState(p).getBlock()) + " at " + p.toShortString() + ": " + why);
                }
                if (this.lavaMode) {
                    this.sealRounds = 0;
                    this.phase = Phase.SEAL; // shut what this one let show, then the next
                    this.afterSealPhase = Phase.CLEAR;
                    return Result.RUNNING;
                }
            }
            for (BlockPos p : m.open()) {
                if (clearable(mc, p) && !this.left.contains(p)) {
                    if (++this.clears > 40) {
                        this.left.add(p);
                        Bot.event("hall", "could not clear " + p.toShortString() + " (it fills again): left");
                        continue;
                    }
                    BlockState st = mc.level.getBlockState(p);
                    if (!harvestable(player, st)) {
                        // never broken for nothing (gold ore broken with stone tools, the user saw, 2026-11-21): an iron
                        // pickaxe made if there is iron, else the block left standing
                        if (this.mayMakePickaxe(mc, player)) {
                            return Result.RUNNING;
                        }
                        this.left.add(p);
                        if (this.toldNoTool.add(Bot.id(st.getBlock()))) {
                            Bot.event("hall", "left " + Bot.id(st.getBlock()) + " at " + p.toShortString() + ": no tool that gets it (an iron pickaxe)");
                        }
                        continue;
                    }
                    this.breaker = new Acts.Breaker(p);
                    return Result.RUNNING;
                }
            }
            this.sealRounds = 0;
            this.afterSealPhase = Phase.FLOOR;
            this.phase = Phase.SEAL;
            return Result.RUNNING;
        }

        private Phase afterSealPhase = Phase.FLOOR;

        /** Water, lava and holes round what was opened, filled with a block. */
        private Result seal(Minecraft mc, LocalPlayer player) {
            Hall.Move m = this.move;
            // round the cells open now (by lava, the rest are still rock: what lies behind them is not to be got at yet)
            List<BlockPos> opened = new ArrayList<>();
            for (BlockPos p : m.open()) {
                if (!clearable(mc, p) || this.left.contains(p)) {
                    opened.add(p);
                }
            }
            List<BlockPos> want = new ArrayList<>();
            // never on its own way out (the stair it came down by): in solo trial 1 its seals shut it in (2026-12-09)
            var ways = WayBook.ways(mc);
            for (BlockPos p : this.hall.toSeal(mc.level, opened, ways::onWay)) {
                if (!this.unsealable.contains(p) && mc.level.hasChunkAt(p) && this.notSetAt.getOrDefault(p, 0) < 2) {
                    want.add(p);
                }
            }
            // water shut by here again and again (its source out of reach, a lake behind the wall): left be round it, the
            // moves near it passed over, said once - not shut every move until it drowns (solo trial 1)
            for (BlockPos p : want) {
                if (Hall.sealKind(mc.level, p) != Hall.Seal.WATER || nearWetZone(p)) {
                    continue;
                }
                int near = 0;
                for (var e : this.shutAt.entrySet()) {
                    if (e.getKey().closerThan(p, 2.5)) {
                        near += e.getValue();
                    }
                }
                if (dev.nookworks.dev.bot.BotRules.waterKeepsComing(near)) {
                    wetZones.add(p.immutable());
                    Bot.event("hall", "water keeps coming back by " + p.toShortString() + " (shut " + near + " times round it): its source is"
                            + " out of reach - the dig leaves round it be");
                    break;
                }
            }
            // a move by such water is passed over at once (but the way in and up): in round F's check it shut the same
            // flow by its feet forty times more, a minute of blocks set into running water, after it had said it would leave it
            boolean wayMove = m.part() == Hall.Part.IN || m.part() == Hall.Part.UP || m.part() == Hall.Part.ENTRY;
            if (!wayMove && nearWetZone(m.stand())) {
                this.left.addAll(m.open());
                this.wetSkipped++;
                this.doneMove(mc, "water");
                return Result.RUNNING;
            }
            want.removeIf(p -> Hall.sealKind(mc.level, p) == Hall.Seal.WATER && nearWetZone(p) && !m.stand().closerThan(p, 1.5));
            if (want.isEmpty() || this.sealRounds >= 4) {
                this.unsealable.addAll(want);
                boolean refill = false;
                for (BlockPos p : m.open()) {
                    refill |= clearable(mc, p) && !this.left.contains(p);
                }
                // a source filled in the hall itself is dug again (the lava's own cell was the next to clear, by lava)
                this.phase = refill && this.afterSealPhase == Phase.FLOOR && this.clears < 40 ? Phase.CLEAR : this.afterSealPhase;
                return Result.RUNNING;
            }
            this.sealRounds++;
            Block block = sealBlock(player);
            if (block == null && !player.getAbilities().instabuild) {
                Bot.event("hall", "nothing left to fill " + want.size() + " cells with (first " + want.get(0).toShortString() + ")");
                this.unsealable.addAll(want);
                return Result.RUNNING;
            }
            if (block == null) {
                block = Blocks.COBBLESTONE;
            }
            BlockState state = block.defaultBlockState();
            Map<BlockPos, Hall.Seal> kinds = new HashMap<>();
            List<WorkTasks.Target> targets = new ArrayList<>();
            for (BlockPos p : want) {
                kinds.put(p, Hall.sealKind(mc.level, p));
                targets.add(new WorkTasks.Target(p, state));
            }
            // lava at its feet: a step back first
            BlockPos feet = Walker.feetCell(player);
            if (mc.level.getFluidState(feet).is(net.minecraft.tags.FluidTags.LAVA) || mc.level.getFluidState(feet.above()).is(net.minecraft.tags.FluidTags.LAVA)) {
                BlockPos back = m.stand().relative(m.step().dir().getOpposite(), 2);
                this.run(new MoveTasks.Goto(Goal.near(back, 1.0), "back from the lava"), true, null);
                return Result.RUNNING;
            }
            this.run(build(this.hall, targets, "shut " + this.describeSeal(kinds.values())), true, () -> {
                for (var e : kinds.entrySet()) {
                    BlockState now = mc.level.getBlockState(e.getKey());
                    if (now.getFluidState().isEmpty() && !Stairs.passable(mc.level, e.getKey(), now)) {
                        switch (e.getValue()) {
                            case LAVA -> this.lava++;
                            case WATER -> {
                                this.water++;
                                this.shutAt.merge(e.getKey().immutable(), 1, Integer::sum);
                            }
                            case HOLE -> this.holes++;
                        }
                    } else {
                        // not set (no face to set it against from where it may stand): tried twice over the dig, then left
                        this.notSetAt.merge(e.getKey().immutable(), 1, Integer::sum);
                    }
                }
                long lavaN = kinds.values().stream().filter(k -> k == Hall.Seal.LAVA).count();
                long waterN = kinds.values().stream().filter(k -> k == Hall.Seal.WATER).count();
                if (lavaN + waterN > 0) {
                    Bot.event("hall", "shut " + (lavaN > 0 ? lavaN + " lava " : "") + (waterN > 0 ? waterN + " water " : "") + "by "
                            + m.step().to().toShortString());
                }
            });
            return Result.RUNNING;
        }

        private String describeSeal(java.util.Collection<Hall.Seal> kinds) {
            long l = kinds.stream().filter(k -> k == Hall.Seal.LAVA).count();
            long w = kinds.stream().filter(k -> k == Hall.Seal.WATER).count();
            long h = kinds.stream().filter(k -> k == Hall.Seal.HOLE).count();
            return (l > 0 ? l + " lava " : "") + (w > 0 ? w + " water " : "") + (h > 0 ? h + " holes" : "");
        }

        private Result floor(Minecraft mc, LocalPlayer player) {
            Stairs.Step s = this.move.step();
            BlockPos under = s.floor();
            boolean ours = this.hall.box.contains(under) || under.getY() == this.hall.box.y1() - 1;
            if (!ours || !Stairs.needsFloor(mc.level, s) || player.getAbilities().instabuild || this.floorTries >= 2) {
                this.phase = Phase.TORCH;
                return Result.RUNNING;
            }
            this.floorTries++;
            Block block = sealBlock(player);
            if (block == null) {
                Bot.event("hall", "no block for a floor at " + under.toShortString());
                this.phase = Phase.TORCH;
                return Result.RUNNING;
            }
            this.run(build(this.hall, List.of(new WorkTasks.Target(under, block.defaultBlockState())), "a floor at " + under.toShortString()),
                    true, null);
            return Result.RUNNING;
        }

        private Result torch(Minecraft mc, LocalPlayer player) {
            BlockPos t = this.hall.torchAt(this.move);
            this.doneMove(mc, null);
            if (t != null && mc.level.getBlockState(t).isAir() && mc.level.getBlockState(t.below()).isFaceSturdy(mc.level, t.below(), Direction.UP)
                    && (Inv.find(player, st -> st.is(Items.TORCH)) >= 0 || player.getAbilities().instabuild)) {
                Bot.torchSetAt(t);
                this.run(build(this.hall, List.of(new WorkTasks.Target(t, Blocks.TORCH.defaultBlockState())), "a torch at " + t.toShortString()),
                        true, () -> {
                            if (mc.level.getBlockState(t).is(Blocks.TORCH)) {
                                this.torches++;
                            }
                        });
            }
            return Result.RUNNING;
        }

        /** The move done, or passed over ({@code passedFor} why): counted, and on to the next. */
        private void doneMove(Minecraft mc, @Nullable String passedFor) {
            boolean skipped = passedFor != null;
            Hall.Move m = this.move;
            Bot.markPause(); // a moment to eat between moves (the user's food rules, 2026-12-09)
            if (m != null) {
                if (skipped) {
                    this.passed.put(m.index(), passedFor);
                } else {
                    this.passed.remove(m.index());
                }
            }
            if (m != null && !skipped) {
                int after = 0;
                for (BlockPos p : m.open()) {
                    if (clearable(mc, p)) {
                        after++;
                    }
                }
                this.dug += Math.max(0, this.solidBefore - after);
                for (var e : this.oresBefore.entrySet()) {
                    if (!clearable(mc, e.getKey())) {
                        this.ores.merge(e.getValue(), 1, Integer::sum);
                    }
                }
                this.skippedInARow = 0;
            } else {
                this.skippedInARow++;
            }
            this.oresBefore.clear();
            this.index = m == null || this.retryPass ? this.index : m.index() + 1;
            this.move = null;
            this.phase = Phase.NEXT;
            this.movesThisRun++;
            if (this.movesThisRun % 5 == 0 || skipped) {
                this.save(mc);
            }
            if (this.movesThisRun % 60 == 0) {
                Bot.event("hall", "move " + this.index + "/" + this.hall.moves.size() + ": " + this.numbers());
            }
            if (this.skippedInARow == 30) {
                Bot.event("hall", "30 moves passed over in a row, at " + mc.player.blockPosition().toShortString() + ": the look over the layer"
                        + " sees to them later");
            }
        }

        // ---- a layer done: looked over

        private Result startSweep(int layer) {
            this.sweepLayer = layer;
            this.sweepList = null;
            this.sweepPass = 0;
            this.sweepTorches = 0;
            this.phase = Phase.SWEEP;
            return Result.RUNNING;
        }

        private Result sweep(Minecraft mc, LocalPlayer player, Controls c) {
            if (this.breaker != null) {
                if (!this.breaker.tick(mc, c)) {
                    return Result.RUNNING;
                }
                if (this.breaker.failure() != null) {
                    this.left.add(this.breaker.pos);
                } else {
                    this.dug++; // the look-over's blocks count too (it seemed to stand still for five minutes, 118 broken)
                }
                this.breaker = null;
                return Result.RUNNING;
            }
            if (this.sweepList == null) {
                this.sweepList = new ArrayList<>();
                for (BlockPos p : this.hall.layerCells(this.sweepLayer)) {
                    if (Bot.settings.dry && Hall.wetBy(mc.level, p) || nearWetZone(p)) {
                        continue;
                    }
                    if (mc.level.hasChunkAt(p) && (clearable(mc, p) && !this.left.contains(p) || mc.level.getFluidState(p).isSource())) {
                        this.sweepList.add(p);
                    }
                }
                if (!this.sweepList.isEmpty()) {
                    Bot.event("hall", this.where(this.sweepLayer) + " looked over: " + this.sweepList.size() + " cells to see to");
                }
            }
            // its upkeep between cells here too: a worn-out hammer is made again (with none, it went over a layer's 133
            // cells by hand, a block at a time - the user, 2026-11-22: 「ちゃんとハンマー使って掘らせて。ハンマー無くなったら
            // 自分で作らせて」), it eats, its keepings go to the store
            if (this.upkeep(mc, player, this.hall.moves.get(Math.min(this.index, this.hall.moves.size() - 1)))) {
                return Result.RUNNING;
            }
            if (!this.sweepList.isEmpty() && this.sweepPass < 3) {
                BlockPos here = player.blockPosition();
                this.sweepList.removeIf(p -> !(clearable(mc, p) && !this.left.contains(p) || mc.level.getFluidState(p).isSource()));
                if (this.sweepList.isEmpty()) {
                    this.sweepPass++;
                    this.sweepList = null;
                    return Result.RUNNING;
                }
                this.sweepList.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(here)));
                BlockPos p = this.sweepList.remove(0);
                if (mc.level.getFluidState(p).isSource()) {
                    Block block = sealBlock(player);
                    if (block != null) {
                        Hall.Seal kind = Hall.sealKind(mc.level, p);
                        this.run(build(this.hall, List.of(new WorkTasks.Target(p, block.defaultBlockState())), "fill a source at " + p.toShortString()),
                                true, () -> {
                                    if (mc.level.getFluidState(p).isEmpty()) {
                                        if (kind == Hall.Seal.LAVA) {
                                            this.lava++;
                                        } else {
                                            this.water++;
                                        }
                                    }
                                });
                    }
                    return Result.RUNNING;
                }
                if (!harvestable(player, mc.level.getBlockState(p))) {
                    this.left.add(p); // nothing that gets it: left standing, not broken for nothing
                    return Result.RUNNING;
                }
                Acts.Aim aim = Acts.aimAt(player, p);
                if (Acts.inReach(player, aim.point())) {
                    this.breaker = new Acts.Breaker(p);
                } else {
                    this.run(new MoveTasks.Goto(new WorkTasks.ReachGoal(p), "to " + p.toShortString()), true, () -> {
                        if (!Acts.inReach(mc.player, Acts.aimAt(mc.player, p).point())) {
                            this.left.add(p);
                        } else {
                            this.breaker = new Acts.Breaker(p);
                        }
                    });
                }
                return Result.RUNNING;
            }
            if (this.sweepList != null && this.sweepList.isEmpty() && this.sweepPass < 3) {
                this.sweepPass++;
                this.sweepList = null;
                return Result.RUNNING;
            }
            // the floor's torches, and a dark spot left
            if (this.sweepTorches < 12 && (Inv.find(player, st -> st.is(Items.TORCH)) >= 0 || player.getAbilities().instabuild)) {
                int feet = this.hall.layers.get(this.sweepLayer % this.hall.layers.size()).bottom();
                for (BlockPos t : this.hall.torchPlaces(this.sweepLayer)) {
                    if (mc.level.hasChunkAt(t) && mc.level.getBlockState(t).isAir()
                            && mc.level.getBlockState(t.below()).isFaceSturdy(mc.level, t.below(), Direction.UP)
                            && mc.level.getBrightness(LightLayer.BLOCK, t) < 8 && t.getY() == feet) {
                        this.sweepTorches++;
                        this.run(build(this.hall, List.of(new WorkTasks.Target(t, Blocks.TORCH.defaultBlockState())), "a torch at " + t.toShortString()),
                                true, () -> {
                                    if (mc.level.getBlockState(t).is(Blocks.TORCH)) {
                                        this.torches++;
                                    }
                                });
                        return Result.RUNNING;
                    }
                }
            }
            this.swept = this.sweepLayer;
            Bot.event("hall", this.where(this.sweepLayer) + " done; " + this.numbers());
            this.save(mc);
            this.phase = Phase.NEXT;
            return Result.RUNNING;
        }

        @Override
        public void cancel(Minecraft mc) {
            Bot.walker.stop(mc);
            if (this.breaker != null || this.phase == Phase.BLOW) {
                mc.gameMode.stopDestroyBlock();
            }
            if (this.sub != null) {
                this.sub.cancel(mc);
            }
            this.breaker = null;
            // a blow under way is begun again after (the swing's state is the game's)
            if (this.phase == Phase.BLOW) {
                this.phase = Phase.LOOK;
            }
            if (this.phase == Phase.GO) {
                this.sub = null;
            }
            this.save(mc);
        }
    }

    /** Breaks a few blocks (a table it set down) and picks up what they drop. */
    static final class PickUp implements Task {
        private final List<BlockPos> cells;
        private final net.minecraft.world.item.Item item;
        private Acts.@Nullable Breaker breaker;
        private @Nullable Task sub;
        private int ticks;

        PickUp(List<BlockPos> cells, net.minecraft.world.item.Item item) {
            this.cells = new ArrayList<>(cells);
            this.item = item;
        }

        @Override
        public String describe() {
            return "pick up " + Bot.name(this.item);
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            if (++this.ticks > 1200) {
                return Result.DONE;
            }
            if (this.sub != null) {
                if (this.sub.tick(mc, c) == Result.RUNNING) {
                    return Result.RUNNING;
                }
                this.sub.cancel(mc);
                this.sub = null;
                return this.cells.isEmpty() ? Result.DONE : Result.RUNNING;
            }
            if (this.breaker != null) {
                if (!this.breaker.tick(mc, c)) {
                    return Result.RUNNING;
                }
                this.breaker = null;
                if (this.cells.isEmpty()) {
                    this.sub = new MoveTasks.Collect(6.0, this.item);
                }
                return Result.RUNNING;
            }
            if (this.cells.isEmpty()) {
                return Result.DONE;
            }
            BlockPos p = this.cells.remove(0);
            if (!mc.level.getBlockState(p).is(Blocks.CRAFTING_TABLE)) {
                return Result.RUNNING;
            }
            this.breaker = new Acts.Breaker(p);
            return Result.RUNNING;
        }

        @Override
        public void cancel(Minecraft mc) {
            if (this.breaker != null) {
                mc.gameMode.stopDestroyBlock();
            }
            if (this.sub != null) {
                this.sub.cancel(mc);
            }
        }
    }

    /** Places the dig keeps away from (the base, a friend's cave): {@code bot protect X1 Z1 X2 Z2 | list | clear},
     *  kept in {@code bot_protect/<world>.txt}. A hall that comes within {@link #MARGIN} of one is refused. */
    /** Places in the hall it had to swim up for air from: the dig leaves the cells within five of them be (this run). */
    static final List<BlockPos> wetZones = new ArrayList<>();

    /** A wall to the walker: within 3.5 of a flooded pocket it nearly drowned in, but never a cell of the hall's own stairs
     *  (a wall of radius 7 took in section 2's stair, and it could not get up, 2026-11-22). */
    static boolean wetWall(BlockPos p) {
        boolean near = false;
        for (BlockPos w : wetZones) {
            if (w.closerThan(p, 3.5)) {
                near = true;
                break;
            }
        }
        if (!near) {
            return false;
        }
        if (Minecraft.getInstance().level != null && WayBook.ways(Minecraft.getInstance()).onWay(p)) {
            return false; // its own stair or tunnel: its way out, wet or not
        }
        Hall h = active != null ? active : lastHall;
        return h == null || !stairCells(h).contains(p);
    }

    private static @Nullable Hall stairsOf;
    private static Set<BlockPos> stairs = new HashSet<>();

    /** The cells the hall's ways in and stairs up open (the IN and UP moves'), with the cells over them. */
    static Set<BlockPos> stairCells(Hall h) {
        if (stairsOf != h) {
            stairsOf = h;
            stairs = new HashSet<>();
            for (Hall.Move m : h.moves) {
                if (m.part() == Hall.Part.IN || m.part() == Hall.Part.UP || m.part() == Hall.Part.ENTRY) {
                    for (BlockPos q : m.open()) {
                        stairs.add(q);
                        stairs.add(q.above());
                    }
                    stairs.add(m.stand());
                    stairs.add(m.stand().above());
                }
            }
        }
        return stairs;
    }

    static boolean nearWetZone(BlockPos p) {
        for (BlockPos w : wetZones) {
            if (w.closerThan(p, 7.5)) {
                return true;
            }
        }
        return false;
    }

    /** Meals in the bag under which the dig goes for food. */
    static final int FOOD_TRIP = 3;
    /** When the larder last had nothing to do at home (game time). */
    static long larderNothingAt = -100000;

    /** Wood in the bag as planks (a log four, a stick a half). */
    static int woodUnits(LocalPlayer player) {
        return Inv.count(player, s -> s.is(Items.STICK)) / 2 + Inv.count(player, s -> s.is(net.minecraft.tags.ItemTags.PLANKS))
                + 4 * Inv.count(player, s -> s.is(net.minecraft.tags.ItemTags.LOGS));
    }

    /** What the dig takes from the chests: food, wood, coal, torches, a crafting table, the tools it lacks - up to what it
     *  can use. */
    static boolean wanted(LocalPlayer p, ItemStack s) {
        if (HomeTasks.isRaw(s)) {
            return meals(p) < 12; // to cook (a raw potato counts for little as it is)
        }
        if (Inv.nutrition(s) > 2 && !Inv.harmful(s)) {
            return meals(p) < 16;
        }
        if (s.is(net.minecraft.tags.ItemTags.LOGS) || s.is(net.minecraft.tags.ItemTags.PLANKS) || s.is(Items.STICK)) {
            return woodUnits(p) < 64; // sixteen logs: hammers, torches' sticks, charcoal, a table, for a long while
        }
        if (s.is(Items.COAL) || s.is(Items.CHARCOAL)) {
            return Inv.count(p, x -> x.is(Items.COAL) || x.is(Items.CHARCOAL)) < 16;
        }
        if (s.is(Items.TORCH)) {
            return Inv.count(p, x -> x.is(Items.TORCH)) < 32;
        }
        if (s.is(Items.CRAFTING_TABLE)) {
            return Inv.count(p, x -> x.is(Items.CRAFTING_TABLE)) == 0;
        }
        // mushrooms and bowls, for stew (the user, 2026-11-22: 「チェストにあるのを使え」 - the stew from the chest's mushrooms)
        if (stewPart(s)) {
            return meals(p) < 12 && Inv.count(p, HallTasks::stewPart) < 24;
        }
        if (s.is(EGGS)) {
            return meals(p) < 12 && Inv.count(p, x -> x.is(EGGS)) < 16;
        }
        if (s.is(net.minecraft.tags.ItemTags.STONE_TOOL_MATERIALS)) {
            // stone for the first hammers (a bag emptied by a death has none, and with no hammer it digs a block at a time)
            return Inv.count(p, x -> x.is(net.minecraft.tags.ItemTags.STONE_TOOL_MATERIALS)) < 15;
        }
        if (Inv.wornOut(s)) {
            return false;
        }
        if (s.is(Hammers.TAG)) {
            return Inv.count(p, x -> x.is(Hammers.TAG) && !Inv.wornOut(x)) < 3;
        }
        for (var tag : List.of(net.minecraft.tags.ItemTags.PICKAXES, net.minecraft.tags.ItemTags.SHOVELS, net.minecraft.tags.ItemTags.SWORDS)) {
            if (s.is(tag)) {
                return Inv.count(p, x -> x.is(tag) && !Inv.wornOut(x)) == 0;
            }
        }
        return false;
    }

    /** A mushroom or a bowl: what stew is made of. */
    static boolean stewPart(ItemStack s) {
        if (s.is(Items.BOWL) || s.is(Items.BROWN_MUSHROOM) || s.is(Items.RED_MUSHROOM)) {
            return true;
        }
        var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem());
        return id.getPath().endsWith("_mushroom");
    }

    /** The chests and barrels round the store chest and the hall's door (within eight blocks), the store first: the
     *  food was in the chests by the door, seven from the store (2026-11-22). */
    static List<BlockPos> chestsByStore(Minecraft mc, @Nullable BlockPos door) {
        List<BlockPos> out = new ArrayList<>();
        BlockPos store = Bot.settings.store;
        if (store != null) {
            out.add(store);
        }
        for (BlockPos centre : new BlockPos[] {store, door}) {
            if (centre == null) {
                continue;
            }
            for (BlockPos p : BlockPos.betweenClosed(centre.offset(-8, -3, -8), centre.offset(8, 3, 8))) {
                if (!out.contains(p) && mc.level.getBlockEntity(p) instanceof net.minecraft.world.level.block.entity.BaseContainerBlockEntity) {
                    out.add(p.immutable());
                }
            }
        }
        // nearest the door first, and none that gave nothing within the hour (twenty were all it looked in, crates first,
        // and the chests with the logs and the mushrooms were never reached, 2026-11-22)
        BlockPos from = door != null ? door : store;
        long now = mc.level.getGameTime();
        gaveNothing.values().removeIf(at -> now - at > 72000);
        out.removeIf(gaveNothing::containsKey);
        if (from != null) {
            out.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(from)));
        }
        return out;
    }

    /** Containers a supply trip took nothing from, and when: passed over for an hour. */
    static final Map<BlockPos, Long> gaveNothing = new HashMap<>();

    /** Eggs (fried into a meal at a furnace when the stew runs out: the user's way, 2026-11-22). */
    static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> EGGS = net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.ITEM, net.minecraft.resources.Identifier.parse("c:eggs"));

    /**
     * What keeps the dig going, run short - food, or wood for hammers - fetched (#2 had no food after 23:00, and three of
     * its deaths were trips over the ground in the dark, 2026-11-22). From the hall: to its door, the chests by the store
     * (underground: what they hold of it taken, the loot left there first); then, by day only and still short, home by
     * its own ways (the stair it dug, then the short way over the ground) for the larder's round - cooked, hunted, fished
     * - and some logs, and back the same way to the door. Started at home, home's part comes first, then the door and
     * the chests. At night it never goes up: it digs on with what it has.
     */
    static final class SupplyTrip implements Task, Bot.Resumable, Bot.ScreenTask, Bot.Wrapper {
        private enum Stage { TO_DOOR, CHESTS, HOME, LARDER, WOOD, BACK }

        private final @Nullable BlockPos door;
        private final List<Stage> stages;
        private int at;
        private @Nullable Task leg;
        private @Nullable List<BlockPos> chests;
        private int chest;
        private boolean deposited;
        private boolean madeRoom;
        private ItemTasks.@Nullable TakeWhat lastTake;
        private @Nullable BlockPos lastTakeAt;
        private @Nullable Direction towardHall;
        private @Nullable Excavate dig;
        private boolean stewed;
        private boolean fried;
        private boolean charred;
        private boolean cookedRaw;
        private int rounds;
        private int mealsAtStart = -1;

        SupplyTrip(@Nullable BlockPos door, boolean fromHome) {
            this.door = door;
            this.stages = fromHome ? List.of(Stage.LARDER, Stage.WOOD, Stage.BACK, Stage.CHESTS)
                    : List.of(Stage.TO_DOOR, Stage.CHESTS, Stage.HOME, Stage.LARDER, Stage.WOOD, Stage.BACK);
        }

        @Override
        public @Nullable Task inner() {
            return this.leg;
        }

        @Override
        public String describe() {
            return "supply trip" + (this.at < this.stages.size() ? " (" + this.stages.get(this.at).name().toLowerCase() + ")" : "")
                    + (this.leg == null ? "" : ": " + this.leg.describe());
        }

        private static boolean shortOf(LocalPlayer player) {
            return meals(player) < FOOD_TRIP * 2 || woodUnits(player) < 4;
        }

        /** Late in the day: the home part ends and it goes back (by 10000, light left for the way). */
        private static boolean late(Minecraft mc) {
            return Math.floorMod(mc.level.getDefaultClockTime(), 24000L) >= 10000;
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            LocalPlayer player = mc.player;
            if (this.mealsAtStart < 0) {
                this.mealsAtStart = meals(player);
            }
            if (this.leg != null) {
                Result r = this.leg.tick(mc, c);
                if (r == Result.RUNNING) {
                    return r;
                }
                if (r == Result.FAILED) {
                    Bot.event("hall", "supply trip: " + this.leg.describe() + " failed: " + Bot.lastFailure());
                }
                if (this.lastTake != null && this.lastTakeAt != null) {
                    Bot.event("hall", "supply trip: " + this.lastTake.taken() + " stacks from " + this.lastTakeAt.toShortString() + " ("
                            + freeSlots(player) + " slots free; meals " + meals(player) + ", wood " + woodUnits(player) + ")");
                    if (this.lastTake.taken() == 0 && freeSlots(player) > 2) {
                        gaveNothing.put(this.lastTakeAt, mc.level.getGameTime());
                    }
                    this.lastTake = null;
                    this.lastTakeAt = null;
                }
                this.leg.cancel(mc);
                this.leg = null;
                return Result.RUNNING;
            }
            if (this.at >= this.stages.size()) {
                int got = meals(player) - this.mealsAtStart;
                Bot.event("hall", "supply trip done: " + meals(player) + " meals (" + (got >= 0 ? "+" : "") + got + "), wood " + woodUnits(player));
                if (meals(player) < FOOD_TRIP && got <= 0) {
                    say(mc, Bot.settings.companion != null && MoveTasks.player(mc, Bot.settings.companion) != null
                            ? "ごはん、見つからなかった…" + Bot.settings.companion + "、何か持ってたらちょうだい！" : "ごはん、見つからなかった…");
                } else {
                    say(mc, "ただいま！続きを掘るね！");
                }
                return Result.DONE;
            }
            BlockPos home = Bot.settings.home;
            Stage s = this.stages.get(this.at);
            switch (s) {
                case TO_DOOR -> {
                    this.at++;
                    if (this.door != null && !Walker.feetCell(player).closerThan(this.door, 3)) {
                        BlockPos d = this.door;
                        this.leg = inHall(mc) ? new MoveTasks.Goto(Goal.near(d, 2.0), "to the hall's door at " + d.toShortString())
                                : MoveTasks.travel(mc, Goal.near(d, 2.0), d, "to the hall's door at " + d.toShortString());
                    }
                }
                case CHESTS -> {
                    if (this.door == null && this.stages.get(0) == Stage.LARDER) {
                        this.at++; // from home with no door: the chests are not walked to over the ground
                        return Result.RUNNING;
                    }
                    if (this.chests == null) {
                        if (meals(player) == 0 || woodUnits(player) == 0) {
                            // out of food or wood (after a death, its bag empty): every chest looked in again - one that gave
                            // nothing while it had enough wood held the logs it now needed (2026-11-22)
                            gaveNothing.clear();
                        }
                        this.chests = chestsByStore(mc, this.door);
                    }
                    if (!this.deposited && Bot.settings.store != null) {
                        this.deposited = true;
                        this.leg = new ItemTasks.Deposit(Bot.settings.store, "keepings");
                        return Result.RUNNING;
                    }
                    // the bag still full of dug-up stone (the chest full too): a few stacks left here, toward the hall, to take
                    // the food and wood it came for - with no room it took nothing (2026-11-22). Only here, on a trip.
                    if (!this.madeRoom && freeSlots(player) < 6 && junkSlot(player) >= 0 && this.dig != null) {
                        this.madeRoom = true;
                        this.leg = new StoneStash(this.dig, false);
                        return Result.RUNNING;
                    }
                    if (this.chest < this.chests.size()) {
                        BlockPos at = this.chests.get(this.chest++);
                        ItemTasks.TakeWhat take = new ItemTasks.TakeWhat(at, st -> wanted(mc.player, st), "food, wood and tools");
                        this.leg = new FarmTasks.Chain("take from " + at.toShortString(), List.of(() -> take, () -> new MoveTasks.Wait(1)));
                        this.lastTake = take;
                        this.lastTakeAt = at;
                        return Result.RUNNING;
                    }
                    // stew from the mushrooms and bowls it took, as many as it can make
                    int bowls = Inv.count(player, st -> st.is(Items.BOWL));
                    if (!this.stewed && bowls > 0 && meals(player) < 12 && Crafting.canCraft(mc, Items.MUSHROOM_STEW)
                            && Crafting.fromBag(mc, Items.MUSHROOM_STEW, 0)) {
                        this.stewed = true;
                        this.leg = new Crafting.Craft(Items.MUSHROOM_STEW, Math.min(bowls, 4));
                        return Result.RUNNING;
                    }
                    // raw meat from the user's chests cooked first (「俺のチェストに入っている肉類は、お腹すいたら焼いて
                    // 食べていいよ」, 2026-11-22)
                    int raw = Inv.find(player, HomeTasks::isRaw);
                    if (!this.cookedRaw && raw >= 0) {
                        this.cookedRaw = true;
                        net.minecraft.world.item.Item rawItem = player.getInventory().getItem(raw).getItem();
                        int sapling = Inv.find(player, st -> st.is(net.minecraft.tags.ItemTags.SAPLINGS));
                        this.leg = new ItemTasks.Smelt(rawItem, Math.min(16, Inv.count(player, st -> st.is(rawItem))),
                                sapling >= 0 ? player.getInventory().getItem(sapling).getItem() : null);
                        return Result.RUNNING;
                    }
                    // still short: eggs fried at a furnace (one made and set down by it if none is near), a sapling to
                    // burn ("ポプラの苗木を燃料に卵を焼いて、目玉焼きにして食べていいよ")
                    int egg = Inv.find(player, st -> st.is(EGGS));
                    // no torches, no coal: charcoal from its logs (a furnace set down by it if none is near)
                    int log = Inv.find(player, st -> st.is(net.minecraft.tags.ItemTags.LOGS));
                    if (!this.charred && log >= 0 && player.getInventory().getItem(log).getCount() >= 3 && Inv.count(player, st -> st.is(Items.TORCH)) < 8
                            && Inv.count(player, st -> st.is(Items.COAL) || st.is(Items.CHARCOAL)) == 0) {
                        this.charred = true;
                        net.minecraft.world.item.Item logItem = player.getInventory().getItem(log).getItem();
                        int sapling = Inv.find(player, st -> st.is(net.minecraft.tags.ItemTags.SAPLINGS));
                        this.leg = new ItemTasks.Smelt(logItem, Math.min(6, Inv.count(player, st -> st.is(logItem)) - 2),
                                sapling >= 0 ? player.getInventory().getItem(sapling).getItem() : null);
                        return Result.RUNNING;
                    }
                    if (!this.fried && egg >= 0 && meals(player) < FOOD_TRIP) {
                        this.fried = true;
                        net.minecraft.world.item.Item eggItem = player.getInventory().getItem(egg).getItem();
                        int sapling = Inv.find(player, st -> st.is(net.minecraft.tags.ItemTags.SAPLINGS));
                        this.leg = new ItemTasks.Smelt(eggItem, Math.min(8, Inv.count(player, st -> st.is(eggItem))),
                                sapling >= 0 ? player.getInventory().getItem(sapling).getItem() : null);
                        return Result.RUNNING;
                    }
                    this.at++;
                }
                case HOME -> {
                    long time = mc.level.getDefaultClockTime();
                    // food alone, and the larder found nothing to do at home lately (no animals, no water to fish): not
                    // up the stair for nothing
                    boolean forFood = woodUnits(player) >= 4;
                    // (wood too: the chests below hold hundreds of logs - the user, again: 「いちいち上に上がるのやめさせて」)
                    if (!Bot.settings.upTrips) {
                        Bot.event("hall", "supply trip: not up to the house (uptrips off): what the chests had will do");
                        this.at = this.stages.size();
                    } else if (forFood && mc.level.getGameTime() - larderNothingAt < 24000) {
                        Bot.event("hall", "supply trip: nothing at home for food lately: not up to the house");
                        this.at = this.stages.size();
                    } else if (!shortOf(player) || home == null || this.door == null) {
                        this.at = this.stages.size(); // enough from the chests (or no way home known): back to the dig
                    } else if (!dev.nookworks.dev.bot.BotRules.farTrip(time, player.getHealth())) {
                        Bot.event("hall", "supply trip: not up to the house at this hour (" + Math.floorMod(time, 24000L) + "): in the morning");
                        say(mc, "もう暗いから、朝になったら家まで取りに行くね！");
                        this.at = this.stages.size();
                    } else {
                        this.at++;
                        this.leg = MoveTasks.travel(mc, Goal.near(home, 3.0), home, "home for food and wood");
                    }
                }
                case LARDER -> {
                    Task t = late(mc) || this.rounds >= 16 || meals(player) >= 12 ? null : HomeTasks.stock(mc);
                    if (t == null) {
                        if (this.rounds == 0 && meals(player) < FOOD_TRIP) {
                            larderNothingAt = mc.level.getGameTime();
                            Bot.event("hall", "supply trip: the larder has nothing to do at home (no animals seen, nothing to fish or cook)");
                        }
                        this.at++;
                    } else {
                        this.rounds++;
                        this.leg = t;
                    }
                }
                case WOOD -> {
                    this.at++;
                    if (woodUnits(player) < 12 && !late(mc)) {
                        this.leg = new WorkTasks.Mine(WorkTasks.blocks("#minecraft:logs"), 6, 32);
                    }
                }
                case BACK -> {
                    this.at++;
                    if (this.door != null) {
                        BlockPos d = this.door;
                        this.leg = MoveTasks.travel(mc, Goal.near(d, 2.0), d, "back to the hall's door at " + d.toShortString() + " by its own way");
                    }
                }
            }
            return Result.RUNNING;
        }

        @Override
        public void cancel(Minecraft mc) {
            if (this.leg != null) {
                this.leg.cancel(mc);
                // a walk is begun again when it is taken up (the night put it aside); a chest's or a hunt's too
                this.leg = null;
                if (this.at > 0) {
                    this.at--;
                }
            }
        }
    }

    /**
     * A walk to the chest room with the bag nearly full: what it keeps into the store ({@code store}), then the dug-up
     * stone and worn-out tools into its stone chests, nearest first; with none, or all full, a chest crafted from its logs
     * and set down by the store (at most two a walk). Nothing is left on the ground (the user, 2026-11-22).
     */
    static final class StoneStash implements Task, Bot.Resumable, Bot.ScreenTask, Bot.Wrapper {
        private final Excavate dig;
        private int stage;
        private @Nullable Task leg;
        private int next;
        private int made;
        private @Nullable BlockPos placing;

        StoneStash(Excavate dig, boolean store) {
            this.dig = dig;
            this.stage = store ? 0 : 5;
        }

        private boolean fuelled;

        @Override
        public @Nullable Task inner() {
            return this.leg;
        }

        @Override
        public String describe() {
            return "to the chest room with the stone" + (this.leg == null ? "" : ": " + this.leg.describe());
        }

        @Override
        public Result tick(Minecraft mc, Controls c) {
            LocalPlayer player = mc.player;
            if (this.leg != null) {
                Result r = this.leg.tick(mc, c);
                if (r == Result.RUNNING) {
                    return r;
                }
                if (r == Result.FAILED) {
                    Bot.event("hall", "chest room: " + this.leg.describe() + " failed: " + Bot.lastFailure());
                }
                this.leg.cancel(mc);
                this.leg = null;
                if (this.placing != null) {
                    if (!mc.level.getBlockState(this.placing).is(Blocks.CHEST)) {
                        badChestSpots.add(this.placing);
                    }
                    if (mc.level.getBlockState(this.placing).is(Blocks.CHEST)) {
                        this.dig.stoneChests.add(this.placing);
                        this.made++;
                        this.next = this.dig.stoneChests.size() - 1;
                        Bot.event("hall", "a stone chest set down at " + this.placing.toShortString());
                    }
                    this.placing = null;
                    this.stage = 1;
                }
                return Result.RUNNING;
            }
            switch (this.stage) {
                case 0 -> {
                    this.stage = 7;
                    this.leg = new ItemTasks.Deposit(Bot.settings.store, "keepings");
                }
                case 7 -> {
                    // the barrel at the bottom of the machines (under the sifter) emptied, so it never fills and stops them
                    // (the user, 2026-11-22: 「一番下の樽もいっぱいになると詰まっちゃうから、たまに別のチェストに移動して欲しい」)
                    this.stage = 5;
                    BlockPos out = outputBarrel(mc);
                    if (out != null && freeSlots(player) > 4) {
                        Bot.event("hall", "chest room: the machines' bottom barrel at " + out.toShortString() + " emptied into the store");
                        this.stage = 8;
                        this.leg = new ItemTasks.TakeWhat(out, s -> true, "what the machines made");
                    }
                }
                case 8 -> {
                    this.stage = 5;
                    this.leg = new ItemTasks.Deposit(Bot.settings.store, "keepings");
                }
                case 5 -> {
                    // the cobblestone into the barrel that feeds the crusher, if there is one by the store
                    this.stage = 1;
                    BlockPos barrel = crusherBarrel(mc);
                    if (barrel != null && Inv.find(player, s -> s.is(Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE)) >= 0) {
                        Bot.event("hall", "chest room: cobblestone into the crusher's barrel at " + barrel.toShortString());
                        this.leg = new ItemTasks.Deposit(barrel, "cobble");
                    }
                }
                case 6 -> {
                    // the generator by the store fuelled now and then (「たまに発電機に燃料を補給する」) with the coal the
                    // sifter makes, taken out of the bottom barrel just before - logs burn out at once, and coal from the sifter
                    // keeps the machines going by themselves (the user, 2026-11-22: 「ふるいから出た石炭を入れて。それで永久機関に
                    // なるはずだから」); charcoal if there is no coal, never its logs
                    if (!this.fuelled) {
                        this.fuelled = true;
                        BlockPos gen = generator(mc);
                        int f = Inv.find(player, s -> s.is(Items.COAL));
                        if (f < 0) {
                            f = Inv.find(player, s -> s.is(Items.CHARCOAL));
                        }
                        if (gen != null && f >= 0) {
                            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(player.getInventory().getItem(f).getItem()).toString();
                            Bot.event("hall", "chest room: fuel for the generator at " + gen.toShortString() + " (" + id + ")");
                            this.leg = new ItemTasks.Deposit(gen, id);
                            return Result.RUNNING;
                        }
                    }
                    return Result.DONE;
                }
                case 1 -> {
                    if (junkSlot(player) < 0 || freeSlots(player) >= 12) {
                        this.stage = 6;
                        return Result.RUNNING;
                    }
                    while (this.next < this.dig.stoneChests.size()) {
                        BlockPos p = this.dig.stoneChests.get(this.next++);
                        if (mc.level.getBlockState(p).is(Blocks.CHEST)) {
                            this.leg = new ItemTasks.Deposit(p, "stone");
                            return Result.RUNNING;
                        }
                    }
                    this.stage = 2;
                }
                case 2 -> {
                    if (this.made >= 2) {
                        this.stage = 6;
                        return Result.RUNNING;
                    }
                    if (Inv.find(player, s -> s.is(Items.CHEST)) >= 0) {
                        this.stage = 3;
                    } else if (woodUnits(player) >= 8) {
                        this.stage = 3;
                        this.leg = new Crafting.Craft(Items.CHEST, 1);
                    } else {
                        Bot.event("hall", "chest room: no wood for a stone chest (8 planks)");
                        this.stage = 6;
                        return Result.RUNNING;
                    }
                }
                case 3 -> {
                    BlockPos spot = stoneChestSpot(mc, this.dig);
                    if (spot == null || Inv.find(player, s -> s.is(Items.CHEST)) < 0) {
                        Bot.event("hall", spot == null ? "chest room: no place for a stone chest by the store" : "chest room: no chest made");
                        this.stage = 6;
                        return Result.RUNNING;
                    }
                    this.placing = spot;
                    this.leg = new WorkTasks.Build(List.of(new WorkTasks.Target(spot, Blocks.CHEST.defaultBlockState())), "a chest for the stone");
                }
                default -> {
                    return Result.DONE;
                }
            }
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

    /**
     * Where a new stone chest goes: by the store (within six), on a sturdy floor with air over it (so it opens), against a
     * wall but not in a corridor (one wall, or two at a corner), three or more from the door, not in the hall's dig nor on
     * its ways, and touching no other container (no double chest made with someone's).
     */
    /** The nearest block of this id within {@code r} of the store (null: none, or no store). */
    static @Nullable BlockPos nearStore(Minecraft mc, String id, int r) {
        BlockPos store = Bot.settings.store;
        Block block = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.parse(id));
        if (store == null || block == Blocks.AIR) {
            return null;
        }
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(store.offset(-r, -4, -r), store.offset(r, 8, r))) {
            if (mc.level.getBlockState(p).is(block) && p.distSqr(store) < bestD) {
                bestD = p.distSqr(store);
                best = p.immutable();
            }
        }
        return best;
    }

    /** The barrel over the hopper over the crusher by the store, or null. */
    static @Nullable BlockPos crusherBarrel(Minecraft mc) {
        BlockPos crusher = nearStore(mc, "nookworks:crusher", 16);
        if (crusher == null) {
            return null;
        }
        for (int up = 1; up <= 3; up++) {
            BlockPos p = crusher.above(up);
            if (mc.level.getBlockState(p).is(Blocks.BARREL)) {
                return p;
            }
            if (!mc.level.getBlockState(p).is(Blocks.HOPPER) && up == 1) {
                return null;
            }
        }
        return null;
    }

    /** The barrel (or chest) at the bottom of the machines: under the sifter by the store, within four. */
    static @Nullable BlockPos outputBarrel(Minecraft mc) {
        BlockPos from = nearStore(mc, "nookworks:sifter", 16);
        if (from == null) {
            from = nearStore(mc, "nookworks:crusher", 16);
        }
        if (from == null) {
            return null;
        }
        for (int down = 1; down <= 4; down++) {
            BlockPos p = from.below(down);
            BlockState s = mc.level.getBlockState(p);
            if (s.is(Blocks.BARREL) || s.is(Blocks.CHEST)) {
                return p;
            }
            if (!s.is(Blocks.HOPPER)) {
                return null;
            }
        }
        return null;
    }

    /** The generator by the store, or null. */
    static @Nullable BlockPos generator(Minecraft mc) {
        return nearStore(mc, "nookworks:generator", 16);
    }

    /** Places a stone chest could not be set down on. */
    static final Set<BlockPos> badChestSpots = new HashSet<>();

    static @Nullable BlockPos stoneChestSpot(Minecraft mc, Excavate dig) {
        BlockPos store = Bot.settings.store;
        if (store == null) {
            return null;
        }
        java.util.Set<BlockPos> ways = new HashSet<>();
        for (List<BlockPos> w : WayBook.ways(mc).all().values()) {
            ways.addAll(w);
        }
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        // on the store's own floor only, and never where setting one down failed (someone's thing was there, 2026-11-22)
        for (BlockPos q : BlockPos.betweenClosed(store.offset(-6, 0, -6), store.offset(6, 0, 6))) {
            BlockPos p = q.immutable();
            if (badChestSpots.contains(p) || !mc.level.getBlockState(p).isAir() || !mc.level.getBlockState(p.above()).isAir()
                    || !mc.level.getBlockState(p.below()).isFaceSturdy(mc.level, p.below(), Direction.UP)) {
                continue;
            }
            if (dig.door != null && p.distManhattan(dig.door) < 3 || dig.hall.box.contains(p) || dig.hall.mayDig(p) || ways.contains(p)) {
                continue;
            }
            int walls = 0;
            boolean opposite = false;
            boolean container = false;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = p.relative(d);
                if (mc.level.getBlockState(n).isFaceSturdy(mc.level, n, d.getOpposite())) {
                    walls++;
                    BlockPos o = p.relative(d.getOpposite());
                    if (mc.level.getBlockState(o).isFaceSturdy(mc.level, o, d)) {
                        opposite = true;
                    }
                }
                if (mc.level.getBlockEntity(n) instanceof net.minecraft.world.level.block.entity.BaseContainerBlockEntity) {
                    container = true;
                }
            }
            if (walls == 0 || walls > 2 || opposite || container) {
                continue;
            }
            double d = p.distSqr(store);
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    static final class Protect {
        static final int MARGIN = 16;

        static Path file(Minecraft mc) {
            return Bot.dir().resolve("bot_protect").resolve(WayBook.key(mc) + ".txt");
        }

        static List<int[]> all(Minecraft mc) {
            List<int[]> out = new ArrayList<>();
            Path f = file(mc);
            if (!Files.exists(f)) {
                return out;
            }
            try {
                for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                    String[] p = line.trim().split("\\s+");
                    if (p.length >= 4) {
                        int x1 = Integer.parseInt(p[0]);
                        int z1 = Integer.parseInt(p[1]);
                        int x2 = Integer.parseInt(p[2]);
                        int z2 = Integer.parseInt(p[3]);
                        out.add(new int[] {Math.min(x1, x2), Math.min(z1, z2), Math.max(x1, x2), Math.max(z1, z2)});
                    }
                }
            } catch (IOException | RuntimeException e) {
                Nookworks.LOGGER.warn("[bot] cannot read {}: {}", f, e.toString());
            }
            return out;
        }

        static @Nullable String near(Minecraft mc, Hall.Box box) {
            for (int[] r : all(mc)) {
                if (box.x1() <= r[2] + MARGIN && box.x2() >= r[0] - MARGIN && box.z1() <= r[3] + MARGIN && box.z2() >= r[1] - MARGIN) {
                    return "x " + r[0] + ".." + r[2] + ", z " + r[1] + ".." + r[3];
                }
            }
            return null;
        }

        static void command(Minecraft mc, String[] a) {
            Path f = file(mc);
            List<String> lines = new ArrayList<>();
            for (int[] r : all(mc)) {
                lines.add(r[0] + " " + r[1] + " " + r[2] + " " + r[3]);
            }
            if (a.length >= 2 && a[1].equals("clear")) {
                lines.clear();
            } else if (a.length >= 5) {
                lines.add(Integer.parseInt(a[1]) + " " + Integer.parseInt(a[2]) + " " + Integer.parseInt(a[3]) + " " + Integer.parseInt(a[4]));
            } else if (!(a.length >= 2 && a[1].equals("list"))) {
                throw new IllegalArgumentException("protect X1 Z1 X2 Z2 | list | clear");
            }
            try {
                Files.createDirectories(f.getParent());
                Files.write(f, lines, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new IllegalStateException("cannot write " + f + ": " + e);
            }
            Bot.event("protect", lines.isEmpty() ? "none" : String.join(" | ", lines));
        }
    }
}

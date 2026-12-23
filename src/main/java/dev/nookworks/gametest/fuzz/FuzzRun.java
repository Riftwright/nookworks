package dev.nookworks.gametest.fuzz;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.experience.ExperienceFluids;
import dev.nookworks.feature.CarpetUnderlay;
import dev.nookworks.registry.ModBlocks;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level.ExplosionInteraction;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** One kind's seeds, one after another in the one place ({@link FuzzTests}). */
final class FuzzRun {
    private static final int WIDE = 7;
    private static final int HIGH = 6;
    private static final int STEPS = Integer.getInteger("nookworks.fuzzSteps", 250);
    /** What the fault to shrink has in it ({@code -PfuzzShrink=text}; empty for the seed's first), or null: not shrinking. */
    private static final @Nullable String SHRINK = System.getProperty("nookworks.fuzzShrink");
    /** A scene that has gone wrong this often is left for the next. */
    private static final int MOST_FAULTS = 8;

    private final GameTestHelper helper;
    private final FuzzTests.Kind kind;
    private final ServerLevel level;
    private final Census census;
    private final BlockPos corner;
    private final List<BlockPos> cells = new ArrayList<>();
    private final Path folder = Path.of(System.getProperty("nookworks.fuzzDir", "fuzz")).toAbsolutePath();
    private final Map<String, String> faults = new LinkedHashMap<>();
    private final Map<String, Integer> times = new TreeMap<>();
    private final Map<String, Integer> did = new TreeMap<>();
    private final List<String> problems = new ArrayList<>();
    private final int last;
    private List<FuzzPlayer> players = List.of();
    private int seed;
    private int step;
    /** Whether lava stood in the scene as things were last counted. */
    private boolean lava;
    private int wait;
    private int sceneFaults;
    private Random random = new Random();
    private List<String> log = new ArrayList<>();
    private String now = "";
    private boolean mayLose;
    private Map<String, Long> before = Map.of();
    /** What may go in this step: a block destroyed with no tool. */
    private final Map<String, Long> spare = new TreeMap<>();
    private boolean done;
    /** The first steps only place blocks. */
    private int building;
    /** Shrinking: the fault looked for, the steps still played, how many are tried without and from which. */
    private String wanted = "";
    private List<Integer> kept = List.of();
    private List<Integer> tried = List.of();
    private int without;
    private int from;
    private boolean hit;
    private String found = "";

    FuzzRun(GameTestHelper helper, FuzzTests.Kind kind) {
        this.helper = helper;
        this.kind = kind;
        this.level = helper.getLevel();
        this.census = new Census(this.level, kind.powered());
        this.corner = helper.absolutePos(BlockPos.ZERO);
        for (BlockPos rel : BlockPos.betweenClosed(0, 1, 0, WIDE - 1, HIGH, WIDE - 1)) {
            this.cells.add(helper.absolutePos(rel).immutable());
        }
        String[] range = System.getProperty("nookworks.fuzz").split("-");
        this.seed = Integer.parseInt(range[0]) - 1;
        this.last = Integer.parseInt(range[range.length - 1]);
    }

    void begin() {
        for (BlockPos rel : BlockPos.betweenClosed(-1, 0, -1, WIDE, HIGH + 1, WIDE)) {
            boolean wall = rel.getX() < 0 || rel.getZ() < 0 || rel.getX() >= WIDE || rel.getZ() >= WIDE || rel.getY() > HIGH || rel.getY() == 0;
            if (wall) {
                this.level.setBlock(this.helper.absolutePos(rel), (rel.getY() == 0 ? Blocks.BEDROCK : Blocks.BARRIER).defaultBlockState(), 2);
            }
        }
        this.players = List.of(FuzzPlayer.join(this.level, 1), FuzzPlayer.join(this.level, 2));
        try {
            Files.createDirectories(this.folder);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        this.listen();
        this.nextSeed();
        this.helper.startSequence().thenExecuteFor(20_000_000, this::tick); // (onEachTick sets down an entry for every tick there may be)
    }

    /** Whatever the game logs as a warning or worse while a scene runs is a fault of the step it comes at. */
    private void listen() {
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        AbstractAppender appender = new AbstractAppender("NookworksFuzz-" + this.kind.name(), null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                if (!FuzzRun.this.done && event.getLevel().isMoreSpecificThan(Level.WARN) && !event.getMessage().getFormattedMessage().startsWith("Can't keep up")) {
                    Throwable thrown = event.getThrown();
                    synchronized (FuzzRun.this.problems) {
                        FuzzRun.this.problems.add(event.getLevel() + " [" + event.getLoggerName() + "] " + event.getMessage().getFormattedMessage()
                                + (thrown == null ? "" : " " + where(thrown)));
                    }
                }
            }
        };
        appender.start();
        context.getConfiguration().getRootLogger().addAppender(appender, Level.WARN, null);
        context.updateLoggers();
    }

    private static String where(Throwable thrown) {
        Throwable cause = thrown;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        StringBuilder out = new StringBuilder(cause.toString());
        int frames = 0;
        for (StackTraceElement frame : cause.getStackTrace()) {
            boolean ours = frame.getClassName().startsWith("dev.nookworks") && !frame.getClassName().contains("gametest");
            if (frames++ < 6 || ours && frames < 40) {
                out.append(" < ").append(frame);
            }
        }
        return out.toString();
    }

    /** A line of the scene's story, on disk at once: what a crash leaves is NAME_now.txt, its last line the step that did it. */
    private void note(String line) {
        this.log.add(line);
        try {
            Files.writeString(this.folder.resolve(this.kind.name() + "_now.txt"), line + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private void write(String name, String text) {
        try {
            Files.writeString(this.folder.resolve(name), text);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- a scene ----

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.getOptional(id.contains(":") ? Identifier.parse(id) : Nookworks.id(id)).orElseThrow(() -> new IllegalArgumentException(id));
    }

    private void nextSeed() {
        if (this.sceneFaults > 0) {
            this.write(this.kind.name() + "_" + this.seed + ".txt", String.join("\n", this.log));
        }
        this.seed++;
        if (this.seed > this.last) {
            this.finish();
            return;
        }
        this.start();
    }

    /**
     * {@code -PfuzzShrink}, one seed: its first fault (or the first that has the text given) looked for again and again with steps left out - halves,
     * then quarters, then one by one - as long as it still comes: what is left is about the shortest way to it.
     */
    private void shrink() {
        if (this.wanted.isEmpty()) {
            if (!this.hit) {
                this.finish();
                return;
            }
            this.wanted = this.found;
            this.kept = java.util.stream.IntStream.rangeClosed(1, this.step).boxed().toList();
            this.without = Math.max(1, this.kept.size() / 2);
            this.from = 0;
        } else if (this.hit) {
            this.kept = this.tried.stream().filter(n -> n <= this.step).toList();
            this.write(this.kind.name() + "_" + this.seed + "_short.txt", String.join("\n", this.log));
        } else {
            this.from += this.without;
        }
        while (this.from >= this.kept.size()) {
            if (this.without == 1) {
                this.finish();
                return;
            }
            this.without = this.without / 2;
            this.from = 0;
        }
        List<Integer> fewer = new ArrayList<>(this.kept);
        fewer.subList(this.from, Math.min(fewer.size(), this.from + this.without)).clear();
        this.tried = fewer;
        this.start();
    }

    private void start() {
        this.hit = false;
        this.log = new ArrayList<>();
        this.step = 0;
        this.wait = 0;
        this.sceneFaults = 0;
        try {
            Files.deleteIfExists(this.folder.resolve(this.kind.name() + "_now.txt"));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        this.clear();
        this.random = new Random(this.seed * 7919L + this.kind.name().hashCode());
        this.level.getRandom().setSeed(this.seed);
        this.note("seed " + this.seed + " of " + this.kind.name());
        List<ItemStack> pool = new ArrayList<>();
        for (int i = 4 + this.random.nextInt(5); i > 0; i--) {
            pool.add(new ItemStack(item(this.kind.blocks().get(this.random.nextInt(this.kind.blocks().size())))));
        }
        for (int i = 3 + this.random.nextInt(6); i > 0; i--) {
            List<String> from = this.random.nextInt(3) == 0 && !this.kind.name().equals(FuzzTests.CONTROL) ? FuzzTests.HANDY : this.kind.items();
            pool.add(new ItemStack(item(from.get(this.random.nextInt(from.size())))));
        }
        for (FuzzPlayer player : this.players) {
            for (int i = 0; i < 36; i++) {
                if (i < 9 || this.random.nextInt(3) == 0) {
                    ItemStack stack = pool.get(this.random.nextInt(pool.size())).copy();
                    stack.setCount(1 + this.random.nextInt(stack.getMaxStackSize()));
                    player.getInventory().setItem(i, stack);
                }
            }
        }
        this.note("  things: " + pool.stream().map(s -> Census.id(s.getItem())).distinct().toList());
        this.before = this.count();
        this.building = 12 + this.random.nextInt(24);
        for (int i = this.kind.powered() ? 7 : 0; i > 0; i--) {
            this.level.setBlockAndUpdate(this.corner.offset(1 + this.random.nextInt(5), 1 + this.random.nextInt(3), 1 + this.random.nextInt(5)), ModBlocks.CREATIVE_GENERATOR.get().defaultBlockState());
        }
    }

    /** One of the scene's first steps: a block placed as a player places it. */
    private void build(FuzzPlayer player) {
        if (this.step > this.building * 2 / 3) { // the last of them put things into what stands there: an empty box has little to lose
            this.pipe(this.anyHolder(), false);
            return;
        }
        for (int tries = 0; tries < 9; tries++) {
            int slot = this.random.nextInt(9);
            if (player.getInventory().getItem(slot).getItem() instanceof BlockItem) {
                player.getInventory().setSelectedSlot(slot);
                Direction face = Direction.values()[this.random.nextInt(6)];
                // mostly against what is there already: what stands alone has nothing to do with anything
                if (this.step < 3 || this.random.nextInt(5) == 0) {
                    this.useOn(player, this.corner.offset(1 + this.random.nextInt(5), 0, 1 + this.random.nextInt(5)), Direction.UP, InteractionHand.MAIN_HAND, true);
                } else {
                    this.useOn(player, this.anyCell(true), face, InteractionHand.MAIN_HAND, true);
                }
                return;
            }
        }
    }

    private void clear() {
        for (FuzzPlayer player : this.players) {
            player.containerMenu.setCarried(ItemStack.EMPTY);
            player.stopRiding();
            player.closeContainer();
            player.stopUsingItem();
            player.getInventory().clearContent();
            player.inventoryMenu.getCraftSlots().clearContent();
            player.inventoryMenu.setCarried(ItemStack.EMPTY);
            player.setShiftKeyDown(false);
            player.removeAllEffects();
            player.setExperienceLevels(0);
            player.setExperiencePoints(0);
            player.steady();
            this.hover(player, Vec3.atCenterOf(this.corner.offset(3, 4, 3)), Direction.UP);
        }
        for (int pass = 0; pass < 2; pass++) {
            for (Entity entity : this.entities()) {
                entity.discard();
            }
            for (BlockPos cell : this.cells) {
                this.level.removeBlockEntity(cell);
                this.level.setBlock(cell, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_KNOWN_SHAPE);
                this.level.getChunkAt(cell).getExistingData(CarpetUnderlay.LAID).ifPresent(laid -> laid.remove(cell.asLong()));
            }
        }
        synchronized (this.problems) {
            this.problems.clear();
        }
    }

    private List<Entity> entities() {
        List<Entity> all = new ArrayList<>();
        for (Entity entity : this.level.getAllEntities()) {
            if (!(entity instanceof Player) && !entity.isRemoved()) {
                all.add(entity);
            }
        }
        all.sort(Comparator.comparingInt(Entity::getId));
        return all;
    }

    private Map<String, Long> count() {
        return this.census.count(this.cells, this.players);
    }

    // ---- the steps ----

    private void tick() {
        if (this.done) {
            return;
        }
        this.compare("the tick after " + this.now);
        this.mayLose = false;
        if (this.wait-- > 0) {
            return;
        }
        do {
            this.step++;
        } while (!this.wanted.isEmpty() && this.step <= STEPS && !this.tried.contains(this.step));
        if (this.step > STEPS || this.sceneFaults >= MOST_FAULTS || SHRINK != null && this.hit) {
            if (SHRINK != null) {
                this.step--;
                this.shrink();
            } else {
                this.nextSeed();
            }
            return;
        }
        this.random = new Random((this.seed * 7919L + this.kind.name().hashCode()) * 31L + this.step); // each step its own dice: it is the same without those before it
        this.wait = this.step > this.building && this.random.nextInt(4) == 0 ? this.random.nextInt(12) : 0;
        this.now = "nothing";
        try {
            FuzzPlayer player = this.players.get(this.random.nextInt(2));
            if (this.step <= this.building) {
                this.build(player);
            } else {
                this.act(player);
            }
        } catch (RuntimeException | StackOverflowError e) {
            this.fault("throws " + kindOf(this.now), this.now + ": " + where(e));
        }
        String[] words = this.now.split(" ");
        this.did.merge(words[0].equals("interact") ? "at " + words[2] : words[0].equals("hit") ? "hit " + words[1] : words[0], 1, Integer::sum);
        this.note(this.step + " " + this.now);
        this.compare(this.now);
        for (FuzzPlayer player : this.players) {
            player.steady();
            player.doTick();
        }
        this.compare("the players' tick after " + this.now);
        this.spare.clear();
    }

    /** What was done, without its places and numbers: two faults of one kind are told once. */
    private static String kindOf(String did) {
        return did.replaceAll(" by -?\\d+,-?\\d+,-?\\d+", "").replaceAll("-?\\d+", "#");
    }

    private void compare(String what) {
        Map<String, Long> after = this.count();
        Map<String, Long> diff = Census.difference(this.before, after);
        boolean lavaNow = this.cells.stream().anyMatch(cell -> this.level.getFluidState(cell).is(FluidTags.LAVA));
        boolean lava = lavaNow || this.lava; // the tick in which it drains away burns things still
        this.lava = lavaNow;
        if (!diff.isEmpty()) {
            diff.entrySet().removeIf(e -> e.getValue() < 0 && (lava || -e.getValue() <= this.spare.getOrDefault(e.getKey(), 0L)));
            // a player's experience is levels and a fraction: counted back in points it is a point out now and then
            diff.computeIfPresent("liquid liquid_experience", (key, n) -> Math.abs(n) <= 2L * ExperienceFluids.millibuckets(1) ? null : n);
            diff.entrySet().removeIf(e -> (e.getValue() < 0 ? this.kind.mayGo() : this.kind.mayCome()).contains(e.getKey()));
            this.before = after;
        }
        if (!diff.isEmpty()) {
            if (!this.mayLose || diff.values().stream().anyMatch(n -> n > 0)) {
                this.fault(kindOf(diff.toString()) + (what.startsWith("the ") ? " later" : " at once"), what + ": " + diff);
            }
        }
        List<String> said;
        synchronized (this.problems) {
            said = List.copyOf(this.problems);
            this.problems.clear();
        }
        for (String problem : said) {
            this.fault("log " + kindOf(problem), "at " + what + ": " + problem);
        }
    }

    private void fault(String signature, String detail) {
        this.sceneFaults++;
        this.note("    !!! " + detail);
        if (SHRINK != null && !this.hit && (this.wanted.isEmpty() ? (signature + detail).contains(SHRINK) : signature.equals(this.wanted))) {
            this.hit = true;
            this.found = signature;
        }
        this.times.merge(signature, 1, Integer::sum);
        this.faults.putIfAbsent(signature, "seed " + this.seed + " step " + this.step + ": " + detail);
    }

    private void finish() {
        // the control: one thing from nowhere, lying there or in a box in a box, is seen
        this.before = this.count();
        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.EMERALD))));
        this.level.addFreshEntity(new ItemEntity(this.level, this.corner.getX() + 3.5, this.corner.getY() + 5.5, this.corner.getZ() + 3.5, box));
        Map<String, Long> seen = Census.difference(this.before, this.count());
        if (!seen.equals(Map.of("shulker_box", 1L, "emerald", 1L))) {
            this.fault("the control", "an emerald in a shulker box from nowhere is seen as " + seen);
        }
        this.clear(); // what was left running would drop its work into the next kind's count
        this.done = true;
        this.players.forEach(player -> this.level.getServer().getPlayerList().remove(player));
        StringBuilder out = new StringBuilder(this.kind.name() + ": " + this.did + "\n");
        this.faults.forEach((signature, detail) -> out.append(this.times.get(signature)).append("x ").append(detail).append("\n"));
        this.write("faults_" + this.kind.name() + ".txt", out.toString());
        Nookworks.LOGGER.info("FUZZ {}: {} kinds of fault, {}", this.kind.name(), this.faults.size(), this.folder);
        if (this.faults.isEmpty()) {
            this.helper.succeed();
        } else {
            this.helper.fail(Component.literal(this.faults.size() + " kinds of fault, the first " + this.faults.values().iterator().next()));
        }
    }

    // ---- what is done ----

    private BlockPos anyCell(boolean filled) {
        if (filled) {
            List<BlockPos> full = this.cells.stream().filter(cell -> !this.level.getBlockState(cell).isAir()).toList();
            if (!full.isEmpty()) {
                return full.get(this.random.nextInt(full.size()));
            }
        }
        return this.cells.get(this.random.nextInt(this.cells.size()));
    }

    /** A block with a block entity, if there is one: there is more to be done with it. */
    private BlockPos anyHolder() {
        List<BlockPos> holders = this.cells.stream().filter(cell -> this.level.getBlockState(cell).hasBlockEntity()).toList();
        return holders.isEmpty() ? this.anyCell(true) : holders.get(this.random.nextInt(holders.size()));
    }

    private String at(BlockPos pos) {
        BlockPos rel = pos.subtract(this.corner);
        return BuiltInRegistries.BLOCK.getKey(this.level.getBlockState(pos).getBlock()).getPath() + " by " + rel.getX() + "," + rel.getY() + "," + rel.getZ();
    }

    /** The player's eyes three blocks off {@code point}, looking at it. */
    private void hover(FuzzPlayer player, Vec3 point, Direction face) {
        Vec3 eye = point.add(face.getStepX() * 3.0 + 0.01, face.getStepY() * 3.0, face.getStepZ() * 3.0 + 0.01);
        // within the walls: from without, a bucket would be poured out there
        eye = new Vec3(Math.clamp(eye.x, this.corner.getX() + 0.1, this.corner.getX() + WIDE - 0.1), Math.clamp(eye.y, this.corner.getY() + 1.1, this.corner.getY() + HIGH + 0.9),
                Math.clamp(eye.z, this.corner.getZ() + 0.1, this.corner.getZ() + WIDE - 0.1));
        player.snapTo(eye.x, eye.y - player.getEyeHeight(), eye.z);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, point);
        player.setYHeadRot(player.getYRot());
    }

    private void useOn(FuzzPlayer player, BlockPos at, Direction face, InteractionHand hand, boolean sneaking) {
        double a = this.random.nextDouble() * 0.96 - 0.48;
        double b = this.random.nextDouble() * 0.96 - 0.48;
        Vec3 middle = Vec3.atCenterOf(at).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        Vec3 point = switch (face.getAxis()) {
            case X -> middle.add(0, a, b);
            case Y -> middle.add(a, 0, b);
            case Z -> middle.add(a, b, 0);
        };
        this.hover(player, point, face);
        player.setShiftKeyDown(sneaking);
        ItemStack stack = player.getItemInHand(hand);
        this.now = "use " + Census.id(stack.getItem()) + (sneaking ? " sneaking" : "") + " on " + this.at(at) + " " + face;
        for (BlockPos cell : List.of(at, at.relative(face))) { // a block set in a pool takes its place, as vanilla's do
            if ((stack.getItem() instanceof BlockItem || stack.getItem() instanceof BucketItem) && !this.level.getFluidState(cell).isEmpty() && this.level.getBlockState(cell).canBeReplaced()) {
                this.census.worth(this.level.getBlockState(cell), this.spare, 1);
            }
        }
        if (stack.getItem() instanceof BucketItem) { // poured, it is aimed anew from the eye, and may land in any pool there is
            for (BlockPos cell : this.cells) {
                if (this.level.getFluidState(cell).isSource() && this.level.getBlockState(cell).canBeReplaced()) {
                    Map<String, Long> pool = new TreeMap<>();
                    this.census.worth(this.level.getBlockState(cell), pool, 1);
                    this.spare.putAll(pool);
                }
            }
        }
        var result = player.gameMode.useItemOn(player, this.level, stack, hand, new BlockHitResult(point, face, at, false));
        if (!result.consumesAction() && !player.getItemInHand(hand).isEmpty()) {
            this.now += " then in the air";
            player.gameMode.useItem(player, this.level, player.getItemInHand(hand), hand);
        }
        player.setShiftKeyDown(false);
    }

    private void act(FuzzPlayer player) {
        AbstractContainerMenu menu = player.containerMenu;
        if (menu != player.inventoryMenu && this.random.nextInt(3) != 0) {
            if (this.random.nextInt(12) == 0) {
                this.now = "close the screen";
                player.closeContainer();
            } else {
                this.click(player, menu);
            }
            return;
        }
        int what = this.random.nextInt(105) - 5;
        if (what < 0) {
            this.pipe(this.anyHolder(), this.random.nextInt(5) < 2);
        } else if (what < 45) {
            if (this.random.nextInt(3) != 0) {
                player.getInventory().setSelectedSlot(this.random.nextInt(9));
            }
            Direction face = Direction.values()[this.random.nextInt(6)];
            int where = this.random.nextInt(10);
            BlockPos at = where == 0 ? this.anyCell(false).relative(face.getOpposite()) : where < 5 ? this.anyHolder() : this.anyCell(true);
            this.useOn(player, at, face, this.random.nextInt(8) == 0 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, this.random.nextInt(3) == 0);
        } else if (what < 57) {
            this.breakBlock(player, this.anyCell(true));
        } else if (what < 69) {
            this.entity(player);
        } else if (what < 74) {
            this.set(this.anyCell(false), Blocks.REDSTONE_BLOCK, "power");
        } else if (what < 79) {
            this.take(Blocks.REDSTONE_BLOCK, true, "power off");
        } else if (what < 82) {
            this.set(this.anyCell(false), Blocks.WATER, "water");
        } else if (what < 85) {
            this.take(Blocks.WATER, false, "dry");
        } else if (what == 85 && this.random.nextInt(2) == 0) {
            BlockPos at = this.anyCell(false);
            this.now = "explode by " + at.subtract(this.corner).toShortString();
            this.mayLose = true;
            this.level.explode(null, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 1.5F + this.random.nextFloat() * 2, ExplosionInteraction.TNT);
        } else if (what < 88) {
            this.reload();
        } else if (what < 94) {
            this.pipe(this.anyHolder(), this.random.nextInt(5) < 2);
        } else if (what < 96) {
            player.getInventory().setSelectedSlot(this.random.nextInt(9));
            this.now = "drop " + player.getMainHandItem();
            player.drop(this.random.nextBoolean());
        } else if (what < 98) {
            BlockPos at = this.anyCell(true);
            this.now = "random tick " + this.at(at);
            this.level.getBlockState(at).randomTick(this.level, at, this.level.getRandom());
        } else {
            BlockPos at = this.anyCell(true);
            if (!this.own(at)) {
                this.now = "destroy " + this.at(at);
                this.census.worth(this.level.getBlockState(at), this.spare, 1); // no silk touch: the block itself may give less
                this.level.destroyBlock(at, true);
            }
        }
    }

    private void set(BlockPos at, Block block, String name) {
        if (this.level.getBlockState(at).isAir()) {
            this.now = name + " by " + at.subtract(this.corner).toShortString();
            this.level.setBlockAndUpdate(at, block.defaultBlockState());
        }
    }

    private void take(Block block, boolean one, String name) {
        for (BlockPos cell : this.cells) {
            if (this.level.getBlockState(cell).is(block)) {
                this.now = name + " by " + cell.subtract(this.corner).toShortString();
                this.level.setBlockAndUpdate(cell, Blocks.AIR.defaultBlockState());
                if (one) {
                    return;
                }
            }
        }
    }

    private void entity(FuzzPlayer player) {
        List<Entity> all = this.entities();
        if (all.isEmpty()) {
            return;
        }
        List<Entity> others = all.stream().filter(each -> !(each instanceof ItemEntity)).toList();
        Entity entity = !others.isEmpty() && this.random.nextInt(3) != 0 ? others.get(this.random.nextInt(others.size())) : all.get(this.random.nextInt(all.size()));
        this.hover(player, entity.getBoundingBox().getCenter(), Direction.UP);
        String name = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath();
        if (entity instanceof ItemEntity item) {
            this.now = "pick up " + item.getItem();
            item.setNoPickUpDelay();
            item.playerTouch(player);
        } else if (this.random.nextInt(4) == 0) {
            this.now = "hit " + name + " with " + Census.id(player.getMainHandItem().getItem());
            player.attack(entity);
        } else {
            player.setShiftKeyDown(this.random.nextInt(3) == 0);
            InteractionHand hand = this.random.nextInt(8) == 0 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            this.now = "interact with " + name + (player.isShiftKeyDown() ? " sneaking" : "") + " holding " + Census.id(player.getItemInHand(hand).getItem());
            player.interactOn(entity, hand, new Vec3(0, entity.getBbHeight() * this.random.nextDouble(), 0));
            player.setShiftKeyDown(false);
            if (player.isPassenger() && this.random.nextInt(2) == 0) {
                player.stopRiding();
            }
        }
    }

    /** Whether the block is the harness's own, counted as nothing. */
    private boolean own(BlockPos at) {
        BlockState state = this.level.getBlockState(at);
        return state.is(Blocks.REDSTONE_BLOCK) || state.is(Blocks.MOVING_PISTON) || state.is(ModBlocks.CREATIVE_GENERATOR.get());
    }

    private void breakBlock(FuzzPlayer player, BlockPos at) {
        if (this.level.getBlockState(at).isAir() || this.own(at)) {
            return;
        }
        this.hover(player, Vec3.atCenterOf(at), Direction.UP);
        boolean sneaking = this.random.nextInt(3) == 0;
        this.now = "break " + this.at(at) + (sneaking ? " sneaking" : "");
        if (this.level.getBlockState(at).getBlock() instanceof AbstractCauldronBlock) {
            this.census.worth(this.level.getBlockState(at), this.spare, 1); // broken, its liquid is gone, as vanilla's is
        }
        ItemStack held = player.getMainHandItem();
        ItemStack tool = new ItemStack(Items.NETHERITE_PICKAXE);
        tool.enchant(this.level.registryAccess().getOrThrow(Enchantments.SILK_TOUCH), 1);
        player.getInventory().setSelectedItem(tool);
        player.setShiftKeyDown(sneaking);
        try {
            player.gameMode.destroyBlock(at);
        } finally {
            player.setShiftKeyDown(false);
            player.getInventory().setSelectedItem(held);
        }
    }

    private void click(FuzzPlayer player, AbstractContainerMenu menu) {
        String name = menu.getClass().getSimpleName();
        if (!menu.stillValid(player)) {
            this.now = "look at a screen no longer good " + name;
            return;
        }
        int what = this.random.nextInt(20);
        if (what < 2) {
            int[] ids = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 20, 21, 22, 23, 24, 30, 31, 32, 100, 101, 200, 201, 202, 216, -1, -2, this.random.nextInt(400) - 200};
            int button = ids[this.random.nextInt(ids.length)];
            this.now = "press " + name + " button " + button;
            menu.clickMenuButton(player, button);
        } else if (what < 4) {
            int type = this.random.nextInt(2);
            List<Integer> over = new ArrayList<>();
            for (int k = this.random.nextInt(6); k > 0; k--) {
                over.add(this.random.nextInt(menu.slots.size()));
            }
            this.now = "drag in " + name + " " + type + " over " + over;
            menu.clicked(-999, AbstractContainerMenu.getQuickcraftMask(0, type), ContainerInput.QUICK_CRAFT, player);
            over.forEach(slot -> menu.clicked(slot, AbstractContainerMenu.getQuickcraftMask(1, type), ContainerInput.QUICK_CRAFT, player));
            menu.clicked(-999, AbstractContainerMenu.getQuickcraftMask(2, type), ContainerInput.QUICK_CRAFT, player);
        } else {
            ContainerInput[] inputs = {ContainerInput.PICKUP, ContainerInput.PICKUP, ContainerInput.PICKUP, ContainerInput.QUICK_MOVE, ContainerInput.QUICK_MOVE,
                    ContainerInput.SWAP, ContainerInput.THROW, ContainerInput.PICKUP_ALL};
            ContainerInput input = inputs[this.random.nextInt(inputs.length)];
            int slot = this.random.nextInt(30) == 0 && input == ContainerInput.PICKUP ? -999 : this.random.nextInt(menu.slots.size());
            int button = input == ContainerInput.SWAP ? (this.random.nextInt(4) == 0 ? 40 : this.random.nextInt(9)) : this.random.nextInt(2);
            this.now = "click " + name + " " + input + " slot " + slot + " button " + button + " carrying " + menu.getCarried();
            menu.clicked(slot, button, input, player);
        }
        menu.broadcastChanges();
    }

    /** Another mod's pipe: takes out of or puts into a block's side, now and then thinking better of it. */
    private void pipe(BlockPos at, boolean out) {
        Direction side = this.random.nextInt(7) == 6 ? null : Direction.values()[this.random.nextInt(6)];
        ResourceHandler<ItemResource> handler = this.level.getCapability(Capabilities.Item.BLOCK, at, side);
        if (handler == null || handler.size() == 0) {
            return;
        }
        boolean commit = this.random.nextInt(3) != 0;
        boolean whole = this.random.nextBoolean();
        int amount = 1 + this.random.nextInt(this.random.nextBoolean() ? 8 : 200);
        int index = this.random.nextInt(handler.size());
        String tail = " " + this.at(at) + " " + side + (commit ? "" : " called off");
        if (out) {
            ItemResource resource = handler.getResource(index);
            if (resource.isEmpty()) {
                return;
            }
            int took;
            try (Transaction transaction = Transaction.openRoot()) {
                took = whole ? handler.extract(resource, amount, transaction) : handler.extract(index, resource, amount, transaction);
                if (commit) {
                    transaction.commit();
                } else {
                    took = 0;
                }
            }
            this.now = "pipe out of" + tail + " " + took + " " + Census.id(resource.getItem());
            while (took > 0) {
                int some = Math.min(took, resource.toStack(1).getMaxStackSize());
                this.level.addFreshEntity(new ItemEntity(this.level, this.corner.getX() + 3.5, this.corner.getY() + 5.5, this.corner.getZ() + 3.5, resource.toStack(some)));
                took -= some;
            }
        } else {
            FuzzPlayer giver = this.players.get(this.random.nextInt(2));
            int slot = this.random.nextInt(36);
            ItemStack stack = giver.getInventory().getItem(slot);
            if (stack.isEmpty()) {
                return;
            }
            int put;
            try (Transaction transaction = Transaction.openRoot()) {
                ItemResource resource = ItemResource.of(stack);
                int most = Math.min(amount, stack.getCount());
                put = whole ? handler.insert(resource, most, transaction) : handler.insert(index, resource, most, transaction);
                if (commit) {
                    transaction.commit();
                } else {
                    put = 0;
                }
            }
            this.now = "pipe into" + tail + " " + put + " " + Census.id(stack.getItem());
            giver.getInventory().removeItem(slot, put);
        }
    }

    /** Every block entity and entity saved and loaded in place, as when its chunk goes and comes back. */
    private void reload() {
        this.now = "reload";
        for (FuzzPlayer player : this.players) {
            player.stopRiding();
            player.closeContainer(); // nobody has a screen open on a chunk that is gone
        }
        var registries = this.level.registryAccess();
        for (BlockPos cell : this.cells) {
            BlockEntity old = this.level.getBlockEntity(cell);
            if (old == null || old.getType() == BlockEntityTypes.PISTON) {
                continue;
            }
            CompoundTag saved = old.saveWithFullMetadata(registries);
            old.onChunkUnloaded();
            BlockEntity fresh = BlockEntity.loadStatic(cell, this.level.getBlockState(cell), saved.copy(), registries);
            if (fresh == null) {
                this.fault("reload none " + kindOf(this.at(cell)), this.at(cell) + " does not load");
                continue;
            }
            CompoundTag again = fresh.saveWithFullMetadata(registries);
            if (!saved.equals(again)) {
                this.fault("reload differs " + kindOf(this.at(cell)), this.at(cell) + " saved " + saved + " loads as " + again);
            }
            this.level.removeBlockEntity(cell);
            this.level.setBlockEntity(fresh);
        }
        for (Entity entity : this.entities()) {
            if (entity.isPassenger() || entity.isVehicle()) {
                continue;
            }
            TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
            if (!entity.save(out)) {
                continue;
            }
            CompoundTag saved = out.buildResult();
            entity.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            Entity fresh = EntityType.loadEntityRecursive(saved.copy(), this.level, new EntitySpawnRequest(EntitySpawnReason.LOAD, false), e -> e);
            if (fresh == null) {
                this.fault("reload none " + entity.getType(), entity + " does not load: " + saved);
                continue;
            }
            this.level.addWithUUID(fresh);
        }
    }
}

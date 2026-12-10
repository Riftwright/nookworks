package dev.nookworks.gametest;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;

import com.mojang.authlib.GameProfile;

import dev.nookworks.Nookworks;
import dev.nookworks.block.entity.SifterBlockEntity;
import dev.nookworks.feature.DrawRights;
import dev.nookworks.fluid.CopperTankBlockEntity;
import dev.nookworks.fluid.Tanks;
import dev.nookworks.label.LabelEntity;
import dev.nookworks.label.LabelItem;
import dev.nookworks.machine.CrusherBlockEntity;
import dev.nookworks.machine.CrushingRecipe;
import dev.nookworks.machine.ElectricFurnaceBlockEntity;
import dev.nookworks.machine.GeneratorBlockEntity;
import dev.nookworks.machine.MachineBlockEntity;
import dev.nookworks.machine.StoneMakerBlockEntity;
import dev.nookworks.machine.Electrolysis;
import dev.nookworks.machine.ElectrolyticCellBlockEntity;
import dev.nookworks.mercury.RetortBlockEntity;
import dev.nookworks.mercury.StirringTankBlockEntity;
import dev.nookworks.recycling.CompressorBlockEntity;
import dev.nookworks.registry.ModRecycling;
import dev.nookworks.experience.Move;
import dev.nookworks.fluid.WaterPumpBlockEntity;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import dev.nookworks.photo.Photo;
import dev.nookworks.photo.PhotoPrints;
import dev.nookworks.poster.PosterEntity;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModItems;
import dev.nookworks.rope.HungItemEntity;
import dev.nookworks.rope.RopeKnotEntity;
import dev.nookworks.rope.RopeSpans;
import dev.nookworks.storage.StorageBlockEntity;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.transfer.item.ItemResource;

/**
 * What a big base of ours costs the server each tick, kind by kind: a benchmark, not a check. Never part of the normal
 * run - registered only when {@code -PonlyTests} names it ({@code -PonlyTests=perf_}), and run in a batch of its own.
 * <p>
 * It sets down, far from every test, one site per kind: 64 of each ticking block of ours with nothing to do; working
 * rows of the main machines (fed, powered, a chest under each); 64 Generators sharing one cable network with 64 Electric
 * Furnaces; a 200-pipe Copper Pipe line flowing and one empty; hoppers on a wall of full Storage Barrels (and on vanilla
 * chests, to compare); and 50 rope spans with lanterns, 100 labels and 64 posters. The block sites are loaded but not
 * ticked by the game (a ticket that loads without simulating): the test ticks each kind's block entities itself, with
 * {@link System#nanoTime} around each kind's 64, so every kind is timed alone and nothing is ticked twice. The entity
 * sites tick as the game ticks them, each entity's tick timed between NeoForge's EntityTickEvent Pre and Post.
 * <p>
 * Each site has a spectator player of its own standing over it (one spectators-don't-load-chunks player: it loads and
 * simulates nothing), on a connection that keeps what it is sent: what reaches it while the site is measured is what a
 * player standing in that part of the base would be sent. Sites stand four chunks apart, past the reach of a sound or a
 * particle and the watcher's view, so what one hears is its own site's.
 * <p>
 * The report goes to the log and to {@code run-gametest/perf/perf_<time>.txt}: per kind the median and mean time of a
 * tick of the whole site, per block, the bytes allocated a tick, and the packets a tick its watcher was sent.
 */
final class PerfTests {
    private PerfTests() {}

    static final String PREFIX = "perf_";
    /** Ticks to wait once built: chunks sent to the watchers, entities loaded. */
    private static final int SETTLE = 40;
    /** Ticks run before measuring, for the JIT to settle. */
    private static final int WARM = 300;
    /** Ticks measured. */
    private static final int MEASURE = 600;
    /** Chunks between two sites: past a sound's, a particle's and a watcher's reach. */
    private static final int SPACING = 4;
    private static final int SITES_ACROSS = 10;
    private static final int Y = 140;
    private static final int ROW = 8; // 8 x 8 = 64 of a kind, a block apart
    private static final UUID OWNER = UUID.fromString("00000000-0000-4000-8000-0000000b0a5e");

    private static final DeferredRegister<TicketType> TICKETS = DeferredRegister.create(Registries.TICKET_TYPE, Nookworks.MODID);
    /** Loads a chunk, simulating nothing: the game neither ticks its block entities nor its entities. */
    private static final DeferredHolder<TicketType, TicketType> LOADED = TICKETS.register("perf_loaded",
            () -> new TicketType(0L, TicketType.FLAG_LOADING));

    /** Whether the run names the benchmarks: {@code -PonlyTests} with a prefix starting "perf". */
    static boolean wanted() {
        for (String prefix : System.getProperty("nookworks.onlyTests", "").split(",")) {
            if (prefix.startsWith("perf")) {
                return true;
            }
        }
        return false;
    }

    static void register() {
        NookworksGameTests.test("perf_base", WARM + MEASURE + SETTLE + 400, PerfTests::base);
    }

    /** In a run that names the benchmarks only: the ticket type, and the timers round each entity's tick and the level's. */
    static void listen(IEventBus modBus) {
        if (!wanted()) {
            return;
        }
        TICKETS.register(modBus);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, EntityTickEvent.Pre.class, PerfTests::entityStarts);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, EntityTickEvent.Post.class, PerfTests::entityEnds);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, LevelTickEvent.Post.class, event -> {
            if (bench != null && event.getLevel() == bench.level) {
                levelHooksStart = System.nanoTime();
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LevelTickEvent.Post.class, event -> {
            if (bench != null && event.getLevel() == bench.level && levelHooksStart != 0) {
                levelHooks += System.nanoTime() - levelHooksStart;
                levelHooksStart = 0;
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ServerTickEvent.Post.class, event -> {
            if (bench != null) {
                serverHooksStart = System.nanoTime();
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ServerTickEvent.Post.class, event -> {
            if (bench != null && serverHooksStart != 0) {
                serverHooks += System.nanoTime() - serverHooksStart;
                serverHooksStart = 0;
            }
        });
    }

    // ---- timing what the game ticks itself ----

    private static @Nullable Bench bench;
    private static final Map<Entity, Group> TIMED = new IdentityHashMap<>();
    private static @Nullable Entity ticking;
    private static long tickStarted;
    private static long levelHooksStart;
    private static long levelHooks;
    private static long serverHooksStart;
    private static long serverHooks;

    private static void entityStarts(EntityTickEvent.Pre event) {
        if (!TIMED.isEmpty() && TIMED.containsKey(event.getEntity())) {
            ticking = event.getEntity();
            tickStarted = System.nanoTime();
        }
    }

    private static void entityEnds(EntityTickEvent.Post event) {
        if (ticking == event.getEntity()) {
            long spent = System.nanoTime() - tickStarted;
            Group group = TIMED.get(event.getEntity());
            if (group != null) {
                group.entityNanos += spent;
            }
            ticking = null;
        }
    }

    // ---- allocation, where the JVM tells it ----

    private static final java.lang.management.ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();
    private static final @Nullable Method ALLOCATED = allocatedMethod();

    private static @Nullable Method allocatedMethod() {
        try {
            Method method = Class.forName("com.sun.management.ThreadMXBean").getMethod("getCurrentThreadAllocatedBytes");
            method.invoke(THREADS);
            return method;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    private static long allocated() {
        if (ALLOCATED == null) {
            return -1;
        }
        try {
            return (long) ALLOCATED.invoke(THREADS);
        } catch (ReflectiveOperationException e) {
            return -1;
        }
    }

    // ---- the sites and the kinds timed in them ----

    /** A chunk column of the base with the player that watches it. */
    private static final class Site {
        final String name;
        final int chunkX;
        final int chunkZ;
        final boolean simulated;
        @Nullable ServerPlayer watcher;
        @Nullable EmbeddedChannel channel;
        final Map<String, Integer> packets = new TreeMap<>();
        int worldPackets;

        Site(String name, int chunkX, int chunkZ, boolean simulated) {
            this.name = name;
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
            this.simulated = simulated;
        }

        BlockPos at(int x, int y, int z) {
            return new BlockPos(this.chunkX * 16 + x, Y + y, this.chunkZ * 16 + z);
        }

        AABB box() {
            return new AABB(this.chunkX * 16 - 8, Y - 16, this.chunkZ * 16 - 8, this.chunkX * 16 + 24, Y + 32, this.chunkZ * 16 + 24);
        }
    }

    /** One kind timed: its block entities, ticked by the test, or its entities, ticked by the game. */
    private static final class Group {
        final String name;
        final Site site;
        final List<BlockEntity> blockEntities = new ArrayList<>();
        final List<Entity> entities = new ArrayList<>();
        /** Done before each tick, outside the timing: fuel, power and input topped up, outputs taken away. */
        @Nullable Runnable topUp;
        final long[] nanos = new long[MEASURE];
        long bytes;
        long entityNanos;
        @Nullable String failed;

        Group(String name, Site site) {
            this.name = name;
            this.site = site;
        }

        int size() {
            return this.blockEntities.size() + this.entities.size();
        }
    }

    private static final class Bench {
        final GameTestHelper helper;
        final ServerLevel level;
        final int baseChunkX;
        final int baseChunkZ;
        final List<Site> sites = new ArrayList<>();
        final List<Group> groups = new ArrayList<>();
        final Map<BlockState, BlockEntityTicker<BlockEntity>> tickers = new IdentityHashMap<>();
        final List<String> notes = new ArrayList<>();
        /** Entity sites waiting for their chunk's entities to be in: what is added before is not found by a search. */
        final Map<Site, Runnable> waiting = new java.util.LinkedHashMap<>();
        final boolean spectatorsLoaded;
        int tick;
        long levelHooksTotal;
        long serverHooksTotal;
        long tickedBlockEntitiesNanos;

        Bench(GameTestHelper helper) {
            this.helper = helper;
            this.level = helper.getLevel();
            BlockPos far = helper.absolutePos(BlockPos.ZERO).offset(64_000, 0, 64_000);
            this.baseChunkX = far.getX() >> 4;
            this.baseChunkZ = far.getZ() >> 4;
            this.spectatorsLoaded = this.level.getGameRules().get(GameRules.SPECTATORS_GENERATE_CHUNKS);
        }

        Site site(String name, boolean simulated) {
            int index = this.sites.size();
            Site site = new Site(name, this.baseChunkX + index % SITES_ACROSS * SPACING, this.baseChunkZ + index / SITES_ACROSS * SPACING,
                    simulated);
            this.sites.add(site);
            ChunkPos pos = new ChunkPos(site.chunkX, site.chunkZ);
            if (simulated) {
                this.level.setChunkForced(site.chunkX, site.chunkZ, true);
            } else {
                this.level.getChunkSource().addTicketWithRadius(LOADED.get(), pos, 0);
            }
            this.level.getChunk(site.chunkX, site.chunkZ);
            // what an earlier run left there (its entities: blocks are set again over the old)
            this.level.getEntities((Entity) null, site.box(), entity -> !(entity instanceof ServerPlayer)).forEach(Entity::discard);
            return site;
        }

        Group group(Site site, String name) {
            Group group = new Group(name, site);
            this.groups.add(group);
            return group;
        }

        void set(BlockPos pos, BlockState state) {
            this.level.setBlock(pos, state, Block.UPDATE_ALL);
        }

        <T extends BlockEntity> T put(Group group, BlockPos pos, BlockState state, Class<T> type) {
            this.set(pos, state);
            BlockEntity there = this.level.getBlockEntity(pos);
            if (!type.isInstance(there)) {
                throw new IllegalStateException(group.name + ": no " + type.getSimpleName() + " at " + pos + " but " + there);
            }
            if (there instanceof DrawRights.Owned owned) {
                owned.setOwner(OWNER); // one player's base
            }
            group.blockEntities.add(there);
            return type.cast(there);
        }

        @Nullable BlockEntityTicker<BlockEntity> ticker(BlockState state, BlockEntity blockEntity) {
            return this.tickers.computeIfAbsent(state, s -> {
                @SuppressWarnings("unchecked")
                BlockEntityTicker<BlockEntity> found = (BlockEntityTicker<BlockEntity>) s.getTicker(this.level, blockEntity.getType());
                return found;
            });
        }
    }

    // ---- the benchmark ----

    private static void base(GameTestHelper helper) {
        Bench b = new Bench(helper);
        bench = b;
        AfterTest.undo(helper, () -> finish(b));
        b.level.getGameRules().set(GameRules.SPECTATORS_GENERATE_CHUNKS, false, b.level.getServer());
        build(b);
        for (Site site : b.sites) {
            watch(b, site);
        }
        helper.onEachTick(() -> tick(b));
    }

    private static void tick(Bench b) {
        int t = b.tick++;
        ServerLevel level = b.level;
        for (Site site : b.sites) {
            if (site.watcher != null) {
                site.watcher.connection.chunkSender.onChunkBatchReceivedByClient(64.0F); // as a client says it has them
            }
        }
        int measuring = t - SETTLE - WARM;
        b.waiting.entrySet().removeIf(entry -> {
            Site site = entry.getKey();
            if (!level.areEntitiesLoaded(ChunkPos.pack(site.chunkX, site.chunkZ)) || !level.isPositionEntityTicking(site.at(8, 0, 8))) {
                return false;
            }
            entry.getValue().run();
            return true;
        });
        if (t == SETTLE) {
            b.waiting.keySet().forEach(site -> b.notes.add("site " + site.name + ": never filled, its entities not loaded"));
            for (Site site : b.sites) {
                if (!level.areEntitiesLoaded(ChunkPos.pack(site.chunkX, site.chunkZ))) {
                    b.notes.add("site " + site.name + ": entities not loaded after " + SETTLE + " ticks");
                }
                if (!site.simulated && level.shouldTickBlocksAt(ChunkPos.pack(site.chunkX, site.chunkZ))) {
                    b.notes.add("site " + site.name + " is ticked by the game too: its numbers are not alone");
                }
            }
        }
        for (Group group : b.groups) {
            if (group.topUp != null && group.failed == null) {
                group.topUp.run();
            }
        }
        if (measuring == 0) {
            levelHooks = 0;
            serverHooks = 0;
            for (Group group : b.groups) {
                group.entityNanos = 0;
            }
        }
        long before = System.nanoTime();
        for (Group group : b.groups) {
            if (!group.blockEntities.isEmpty() && group.failed == null) {
                tickBlockEntities(b, group, measuring);
            }
        }
        if (measuring >= 0 && measuring < MEASURE) {
            b.tickedBlockEntitiesNanos += System.nanoTime() - before;
        }
        // the entities were ticked by the game since the last call: that tick's time is this one's
        for (Group group : b.groups) {
            if (!group.entities.isEmpty()) {
                if (measuring >= 1 && measuring <= MEASURE) {
                    group.nanos[measuring - 1] = group.entityNanos;
                }
                group.entityNanos = 0;
            }
        }
        for (Site site : b.sites) {
            drain(site, measuring >= 1 && measuring <= MEASURE);
        }
        if (measuring == MEASURE) {
            b.levelHooksTotal = levelHooks;
            b.serverHooksTotal = serverHooks;
            report(b);
            b.helper.succeed();
        }
    }

    private static void tickBlockEntities(Bench b, Group group, int measuring) {
        int n = group.blockEntities.size();
        BlockEntity[] entities = new BlockEntity[n];
        BlockState[] states = new BlockState[n];
        @SuppressWarnings("unchecked")
        BlockEntityTicker<BlockEntity>[] tickers = new BlockEntityTicker[n];
        int count = 0;
        for (BlockEntity entity : group.blockEntities) {
            if (entity.isRemoved()) {
                continue;
            }
            BlockState state = entity.getBlockState();
            BlockEntityTicker<BlockEntity> ticker = b.ticker(state, entity);
            if (ticker != null && entity.getType().isValid(state)) {
                entities[count] = entity;
                states[count] = state;
                tickers[count] = ticker;
                count++;
            }
        }
        ServerLevel level = b.level;
        long bytes = allocated();
        long start = System.nanoTime();
        try {
            for (int i = 0; i < count; i++) {
                tickers[i].tick(level, entities[i].getBlockPos(), states[i], entities[i]);
            }
        } catch (RuntimeException e) {
            group.failed = e.toString();
            Nookworks.LOGGER.error("perf: {} failed", group.name, e);
            return;
        }
        long spent = System.nanoTime() - start;
        long made = allocated() - bytes;
        if (measuring >= 0 && measuring < MEASURE) {
            group.nanos[measuring] = spent;
            group.bytes += made;
        }
    }

    // ---- watching what each site sends ----

    /** Kinds of packet that say nothing of the site: the watcher's own joining, time, chunks sent. */
    private static final List<String> BACKGROUND = List.of("ClientboundSetTimePacket", "ClientboundKeepAlivePacket",
            "ClientboundPlayerInfoUpdatePacket", "ClientboundPlayerInfoRemovePacket", "ClientboundChunkBatchStartPacket",
            "ClientboundChunkBatchFinishedPacket", "ClientboundLevelChunkWithLightPacket", "ClientboundForgetLevelChunkPacket",
            "ClientboundSetChunkCacheCenterPacket", "ClientboundSetChunkCacheRadiusPacket", "ClientboundSetSimulationDistancePacket",
            "ClientboundTickingStatePacket", "ClientboundTickingStepPacket");

    private static void watch(Bench b, Site site) {
        MinecraftServer server = b.level.getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "perf-watcher"), false);
        ServerPlayer player = new ServerPlayer(server, b.level, cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SPECTATOR); // with spectators loading nothing: it simulates no chunk
        BlockPos over = site.at(8, 6, 8);
        player.snapTo(over.getX() + 0.5, over.getY(), over.getZ() + 0.5);
        b.level.getChunkSource().move(player);
        site.watcher = player;
        site.channel = channel;
    }

    private static void drain(Site site, boolean count) {
        EmbeddedChannel channel = site.channel;
        if (channel == null) {
            return;
        }
        channel.runPendingTasks();
        channel.flushOutbound();
        for (Object sent = channel.readOutbound(); sent != null; sent = channel.readOutbound()) {
            if (count) {
                countPacket(site, sent);
            }
        }
    }

    private static void countPacket(Site site, Object packet) {
        if (packet instanceof BundlePacket<?> bundle) {
            for (Object inner : bundle.subPackets()) {
                countPacket(site, inner);
            }
            return;
        }
        String name = packet.getClass().getSimpleName();
        if (BACKGROUND.contains(name)) {
            return;
        }
        site.packets.merge(name, 1, Integer::sum);
        site.worldPackets++;
    }

    // ---- building ----

    private static void build(Bench b) {
        idleKinds(b);
        vanillaIdle(b, Blocks.FURNACE, "vanilla furnace");
        vanillaIdle(b, Blocks.HOPPER, "vanilla hopper");
        furnacesWorking(b);
        crushersWorking(b);
        stoneMakersWorking(b);
        siftersWorking(b);
        moreWorking(b);
        pumpsWorking(b);
        powerNetwork(b);
        pipeLine(b, true, false);
        pipeLine(b, true, true);
        pipeLine(b, false, false);
        fullTanks(b);
        hoppersOnStorage(b, true);
        hoppersOnStorage(b, false);
        ropeSpans(b);
        labels(b);
        posters(b);
    }

    /** The places of 64 things a block apart in a site's chunk, at height {@code y}. */
    private static void grid(Site site, int y, Consumer<BlockPos> each) {
        for (int a = 0; a < ROW; a++) {
            for (int c = 0; c < ROW; c++) {
                each.accept(site.at(1 + 2 * a, y, 1 + 2 * c));
            }
        }
    }

    /** Every block of ours with a block entity that ticks on the server: 64 of each, set down alone with nothing to do. */
    private static void idleKinds(Bench b) {
        BuiltInRegistries.BLOCK.listElements().forEach(holder -> {
            Block block = holder.value();
            if (!holder.key().identifier().getNamespace().equals(Nookworks.MODID) || !(block instanceof EntityBlock entityBlock)) {
                return;
            }
            BlockState state = block.defaultBlockState();
            BlockEntity sample;
            try {
                sample = entityBlock.newBlockEntity(BlockPos.ZERO, state);
            } catch (RuntimeException e) {
                b.notes.add(holder.key().identifier().getPath() + ": no block entity made alone (" + e + ")");
                return;
            }
            if (sample == null || state.getTicker(b.level, sample.getType()) == null) {
                return;
            }
            String name = holder.key().identifier().getPath();
            Site site = b.site(name + " idle", false);
            Group group = b.group(site, name + " (idle)");
            grid(site, 0, pos -> {
                b.set(pos.below(), Blocks.STONE.defaultBlockState());
                b.put(group, pos, state, BlockEntity.class);
                if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
                    b.set(pos.above(), state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
                }
            });
        });
    }

    private static void vanillaIdle(Bench b, Block block, String name) {
        Site site = b.site(name + " idle", false);
        Group group = b.group(site, name + " (idle, to compare)");
        grid(site, 0, pos -> {
            b.set(pos.below(), Blocks.STONE.defaultBlockState());
            b.put(group, pos, block.defaultBlockState(), BlockEntity.class);
        });
    }

    /** Power filled up to what it holds, outside the timing: as if a generator kept it so. */
    private static void powered(MachineBlockEntity machine) {
        int capacity = machine.guiEnergyCapacity();
        if (machine.energyStored() < capacity) {
            machine.energy().set(capacity);
        }
    }

    /** {@code slot} of {@code machine} kept stocked with {@code what}. */
    private static void stocked(MachineBlockEntity machine, int slot, ItemStack what) {
        ItemStack held = machine.getItem(slot);
        if (held.getCount() < what.getMaxStackSize() / 2) {
            machine.setItem(slot, what.copyWithCount(what.getMaxStackSize()));
        }
    }

    /** A row of 64 machines at work, each powered, stocked, with a chest under it for what it makes. */
    private static <T extends MachineBlockEntity> List<T> working(Bench b, String name, Block block, Class<T> type) {
        Site site = b.site(name + " working", false);
        Group group = b.group(site, name + " (working, chest under)");
        List<T> machines = new ArrayList<>();
        grid(site, 1, pos -> {
            b.set(pos.below(), Blocks.CHEST.defaultBlockState());
            machines.add(b.put(group, pos, block.defaultBlockState(), type));
        });
        return machines;
    }

    private static Group last(Bench b) {
        return b.groups.get(b.groups.size() - 1);
    }

    private static void furnacesWorking(Bench b) {
        List<ElectricFurnaceBlockEntity> furnaces = working(b, "electric_furnace", ModBlocks.ELECTRIC_FURNACE.get(), ElectricFurnaceBlockEntity.class);
        last(b).topUp = () -> furnaces.forEach(furnace -> {
            powered(furnace);
            stocked(furnace, ElectricFurnaceBlockEntity.INPUT, new ItemStack(Items.RAW_IRON));
        });
    }

    private static void crushersWorking(Bench b) {
        ItemStack input = new ItemStack(Items.COBBLESTONE);
        for (ItemStack candidate : List.of(new ItemStack(Items.COBBLESTONE), new ItemStack(Items.GRAVEL), new ItemStack(Items.STONE))) {
            if (CrushingRecipe.of(candidate) != null) {
                input = candidate;
                break;
            }
        }
        b.notes.add("crushers crush " + input.getItem());
        ItemStack fed = input;
        List<CrusherBlockEntity> crushers = working(b, "crusher", ModBlocks.CRUSHER.get(), CrusherBlockEntity.class);
        last(b).topUp = () -> crushers.forEach(crusher -> {
            powered(crusher);
            stocked(crusher, CrusherBlockEntity.INPUT, fed);
        });
    }

    private static void stoneMakersWorking(Bench b) {
        List<StoneMakerBlockEntity> makers = working(b, "stone_maker", ModBlocks.STONE_MAKER.get(), StoneMakerBlockEntity.class);
        makers.forEach(StoneMakerTests::filled);
        last(b).topUp = () -> makers.forEach(PerfTests::powered);
    }

    private static void siftersWorking(Bench b) {
        Site site = b.site("sifter working", false);
        Group group = b.group(site, "sifter (working, chest under)");
        List<SifterBlockEntity> sifters = new ArrayList<>();
        grid(site, 1, pos -> {
            b.set(pos.below(), Blocks.CHEST.defaultBlockState());
            sifters.add(b.put(group, pos, ModBlocks.SIFTER.get().defaultBlockState(), SifterBlockEntity.class));
        });
        group.topUp = () -> sifters.forEach(sifter -> {
            if (sifter.getItem(SifterBlockEntity.INPUT).getCount() < 32) {
                sifter.setItem(SifterBlockEntity.INPUT, new ItemStack(Items.GRAVEL, 64));
            }
        });
    }

    /**
     * The other machines whose jobs run over many ticks, at work: the Compressor pressing nine of an ingot, the Retort
     * boiling cinnabar (its mercury let out each tick, as a tank beside it would take it), the Stirring Tank making mud,
     * and the Electrolytic Cell on a recipe that needs no mercury - each powered and stocked, outside the timing.
     */
    private static void moreWorking(Bench b) {
        ItemStack pressed = null;
        for (Item item : List.of(Items.IRON_INGOT, Items.COPPER_INGOT, Items.GOLD_INGOT, Items.REDSTONE, Items.COAL)) {
            if (!CompressorBlockEntity.resultOf(b.level, new ItemStack(item)).isEmpty()) {
                pressed = new ItemStack(item, 64);
                break;
            }
        }
        if (pressed == null) {
            b.notes.add("compressor: nothing found to press");
        } else {
            b.notes.add("compressors press " + pressed.getItem());
            ItemStack fed = pressed;
            List<CompressorBlockEntity> presses = working(b, "compressor", ModRecycling.COMPRESSOR.get(), CompressorBlockEntity.class);
            last(b).topUp = () -> presses.forEach(press -> {
                powered(press);
                stocked(press, CompressorBlockEntity.INPUT, fed);
            });
        }
        List<RetortBlockEntity> retorts = working(b, "retort", ModBlocks.RETORT.get(), RetortBlockEntity.class);
        last(b).topUp = () -> retorts.forEach(retort -> {
            powered(retort);
            stocked(retort, 0, new ItemStack(Items.CINNABAR));
            retort.mercuryStore().set(0);
        });
        List<StirringTankBlockEntity> stirrers = working(b, "stirring_tank", ModBlocks.STIRRING_TANK.get(), StirringTankBlockEntity.class);
        last(b).topUp = () -> stirrers.forEach(stirrer -> {
            powered(stirrer);
            stocked(stirrer, 0, new ItemStack(Items.DIRT));
            if (stirrer.waterStored() < 2_000) {
                Move.insert(stirrer.fluidHandler(), FluidResource.of(Fluids.WATER), 4_000);
            }
        });
        ItemStack celled = null;
        for (Item item : BuiltInRegistries.ITEM) {
            Electrolysis recipe = Electrolysis.of(new ItemStack(item));
            if (recipe != null && !recipe.needsMercury() && recipe.mercury() == 0) {
                celled = new ItemStack(item, item.getDefaultMaxStackSize());
                break;
            }
        }
        if (celled == null) {
            b.notes.add("electrolytic_cell: no recipe found that needs no mercury");
        } else {
            b.notes.add("electrolytic cells work on " + celled.getItem());
            ItemStack fed = celled;
            List<ElectrolyticCellBlockEntity> cells = working(b, "electrolytic_cell", ModBlocks.ELECTROLYTIC_CELL.get(),
                    ElectrolyticCellBlockEntity.class);
            last(b).topUp = () -> cells.forEach(cell -> {
                powered(cell);
                stocked(cell, 0, fed);
                if (cell.waterStored() < 2_000) {
                    Move.insert(cell.waterHandler(), FluidResource.of(Fluids.WATER), 4_000);
                }
            });
        }
    }

    /**
     * 49 Water Pumps on a pool of sources that refills itself, each pump's tank emptied outside the timing (none at the
     * chunk's edge: a pump there waits, unable to see the chunk next door).
     */
    private static void pumpsWorking(Bench b) {
        Site site = b.site("water_pump working", false);
        Group group = b.group(site, "water_pump (working, on a pool)");
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                b.set(site.at(x, -1, z), Blocks.STONE.defaultBlockState());
                b.set(site.at(x, 0, z), Blocks.WATER.defaultBlockState());
            }
        }
        List<WaterPumpBlockEntity> pumps = new ArrayList<>();
        for (int a = 0; a < 7; a++) {
            for (int c = 0; c < 7; c++) {
                pumps.add(b.put(group, site.at(1 + 2 * a, 1, 1 + 2 * c), ModBlocks.WATER_PUMP.get().defaultBlockState(),
                        WaterPumpBlockEntity.class));
            }
        }
        group.topUp = () -> pumps.forEach(pump -> {
            powered(pump);
            if (pump.stored() > 0) {
                Move.extract(pump.fluidHandler(), FluidResource.of(Fluids.WATER), pump.stored());
            }
        });
    }

    /**
     * 64 Generators burning coal and 64 Electric Furnaces smelting, all on one network: a plane of 256 Energy Cables over
     * the furnaces, the generators standing on it. Each furnace has a chest under it.
     */
    private static void powerNetwork(Bench b) {
        Site site = b.site("power network", false);
        Group generators = b.group(site, "generator (64 on one network with 64 furnaces)");
        Group furnaces = b.group(site, "electric_furnace (64 fed by that network)");
        List<GeneratorBlockEntity> gens = new ArrayList<>();
        List<ElectricFurnaceBlockEntity> fed = new ArrayList<>();
        grid(site, 0, pos -> {
            b.set(pos, Blocks.CHEST.defaultBlockState());
            fed.add(b.put(furnaces, pos.above(), ModBlocks.ELECTRIC_FURNACE.get().defaultBlockState(), ElectricFurnaceBlockEntity.class));
        });
        List<BlockPos> cables = new ArrayList<>();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                BlockPos at = site.at(x, 2, z);
                b.set(at, ModBlocks.ENERGY_CABLE.get().defaultBlockState());
                cables.add(at);
            }
        }
        grid(site, 3, pos -> gens.add(b.put(generators, pos, ModBlocks.GENERATOR.get().defaultBlockState(), GeneratorBlockEntity.class)));
        shape(b, cables);
        generators.topUp = () -> gens.forEach(gen -> stocked(gen, 0, new ItemStack(Items.COAL)));
        furnaces.topUp = () -> fed.forEach(furnace -> stocked(furnace, ElectricFurnaceBlockEntity.INPUT, new ItemStack(Items.RAW_IRON)));
    }

    /** Each block at {@code places} joined to what is round it, as it would have been set down by hand. */
    private static void shape(Bench b, List<BlockPos> places) {
        for (BlockPos pos : places) {
            BlockState was = b.level.getBlockState(pos);
            BlockState shaped = Block.updateFromNeighbourShapes(was, b.level, pos);
            if (shaped != was) {
                b.set(pos, shaped);
            }
        }
    }

    /**
     * A Copper Pipe line of 200 pipes, snaking through the site in two layers: with a Copper Tank kept full pouring into
     * its start and one kept empty at its end ({@code flowing}), or with nothing on it.
     */
    /**
     * A line of 200 Copper Pipes, flowing (a tank kept full pouring in at one end, a tank kept empty at the other), or
     * {@code slow}: full from the start, its end tank drained 50 mB a tick, as a line feeding a machine that uses less than
     * it brings stands backed up - or empty.
     */
    private static void pipeLine(Bench b, boolean flowing, boolean slow) {
        Site site = b.site(!flowing ? "copper pipe line empty" : slow ? "copper pipe line backed up" : "copper pipe line flowing", false);
        Group pipes = b.group(site, !flowing ? "copper_pipe (200 in a line, empty)"
                : slow ? "copper_pipe (200 in a line, backed up, 50 mB/t out)" : "copper_pipe (200 in a line, water flowing)");
        List<int[]> snake = new ArrayList<>(); // x, z: rows two apart, joined at alternate ends
        for (int row = 0; row < 8; row++) {
            int z = row * 2;
            for (int i = 0; i < 15; i++) {
                snake.add(new int[] {row % 2 == 0 ? i : 14 - i, z});
            }
            if (row < 7) {
                snake.add(new int[] {row % 2 == 0 ? 14 : 0, z + 1});
            }
        }
        List<BlockPos> path = new ArrayList<>();
        for (int[] cell : snake) {
            path.add(site.at(cell[0], 0, cell[1]));
        }
        int[] end = snake.get(snake.size() - 1);
        path.add(site.at(end[0], 1, end[1])); // the riser
        int upper = 0;
        for (int i = snake.size() - 1; i >= 0 && path.size() < 200; i--, upper++) {
            path.add(site.at(snake.get(i)[0], 2, snake.get(i)[1]));
        }
        for (BlockPos pos : path) {
            BlockEntity pipe = b.put(pipes, pos, ModBlocks.COPPER_PIPE.get().defaultBlockState(), BlockEntity.class);
            if (slow && pipe instanceof dev.nookworks.fluid.FluidPipeBlockEntity filled) {
                Move.insert(filled.handlerFor(null), FluidResource.of(Fluids.WATER), 1_000);
            }
        }
        List<BlockPos> shaped = new ArrayList<>(path);
        if (flowing) {
            Group ends = b.group(site, slow ? "copper_tank (the backed-up line's two ends)" : "copper_tank (the line's two ends)");
            BlockPos sourceAt = path.get(0).above();
            int[] after = snake.get(snake.size() - 1 - upper);
            BlockPos sinkAt = site.at(after[0], 2, after[1]);
            CopperTankBlockEntity source = b.put(ends, sourceAt, ModBlocks.COPPER_TANK.get().defaultBlockState(), CopperTankBlockEntity.class);
            CopperTankBlockEntity sink = b.put(ends, sinkAt, ModBlocks.COPPER_TANK.get().defaultBlockState(), CopperTankBlockEntity.class);
            shaped.add(sourceAt);
            shaped.add(sinkAt);
            if (slow) {
                Tanks.set(sink.fluidHandler(), Fluids.WATER, CopperTankBlockEntity.CAPACITY);
                ends.topUp = () -> {
                    Tanks.set(source.fluidHandler(), Fluids.WATER, CopperTankBlockEntity.CAPACITY);
                    Tanks.set(sink.fluidHandler(), Fluids.WATER, Math.max(0, sink.amount() - 50));
                };
            } else ends.topUp = () -> {
                Tanks.set(source.fluidHandler(), Fluids.WATER, CopperTankBlockEntity.CAPACITY);
                if (sink.amount() > 0) {
                    b.notes.add("water reached the line's end by tick " + b.tick);
                    Tanks.set(sink.fluidHandler(), Fluids.WATER, 0);
                    ends.topUp = () -> {
                        Tanks.set(source.fluidHandler(), Fluids.WATER, CopperTankBlockEntity.CAPACITY);
                        Tanks.set(sink.fluidHandler(), Fluids.WATER, 0);
                    };
                }
            };
        }
        shape(b, shaped);
        int open = 0;
        for (int i = 1; i < path.size(); i++) {
            BlockPos from = path.get(i - 1);
            BlockPos to = path.get(i);
            Direction way = Direction.getApproximateNearest(to.getX() - from.getX(), to.getY() - from.getY(), to.getZ() - from.getZ());
            if (!dev.nookworks.block.PipeSides.joined(b.level.getBlockState(from), way)) {
                open++;
            }
        }
        if (open > 0) {
            b.notes.add(site.name + ": " + open + " joints of the line not joined");
        }
    }

    /** 64 Copper Tanks full of water, in sixteen columns of four: storage standing full, each tank over a full one. */
    private static void fullTanks(Bench b) {
        Site site = b.site("copper tanks full", false);
        Group group = b.group(site, "copper_tank (64 full, in columns of four)");
        List<BlockPos> placed = new ArrayList<>();
        for (int a = 0; a < 4; a++) {
            for (int c = 0; c < 4; c++) {
                b.set(site.at(1 + 3 * a, -1, 1 + 3 * c), Blocks.STONE.defaultBlockState());
                for (int y = 0; y < 4; y++) {
                    BlockPos pos = site.at(1 + 3 * a, y, 1 + 3 * c);
                    CopperTankBlockEntity tank = b.put(group, pos, ModBlocks.COPPER_TANK.get().defaultBlockState(), CopperTankBlockEntity.class);
                    Tanks.set(tank.fluidHandler(), Fluids.WATER, CopperTankBlockEntity.CAPACITY);
                    placed.add(pos);
                }
            }
        }
        shape(b, placed);
    }

    /**
     * Hoppers on a wall of 64 Diamond Storage Barrels full of cobblestone ({@code storage}), or on vanilla chests full of
     * it: one over each, trying to push more in, one under each drawing it out.
     */
    private static void hoppersOnStorage(Bench b, boolean storage) {
        String what = storage ? "diamond storage barrel" : "vanilla chest";
        Site site = b.site("hoppers on " + what, false);
        Group above = b.group(site, "vanilla hopper over a full " + what);
        Group below = b.group(site, "vanilla hopper under a full " + what);
        grid(site, 1, pos -> {
            if (storage) {
                b.set(pos, ModBlocks.DIAMOND_STORAGE.get().defaultBlockState());
                var barrel = (StorageBlockEntity) b.level.getBlockEntity(pos);
                var inventory = barrel.inventory();
                for (int i = 0; i < inventory.size(); i++) {
                    inventory.set(i, ItemResource.of(Items.COBBLESTONE), (int) inventory.getCapacityAsLong(i, ItemResource.of(Items.COBBLESTONE)));
                }
                barrel.setChanged();
            } else {
                b.set(pos, Blocks.CHEST.defaultBlockState());
                var chest = (net.minecraft.world.Container) b.level.getBlockEntity(pos);
                for (int i = 0; i < chest.getContainerSize(); i++) {
                    chest.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
                }
            }
            HopperBlockEntity over = b.put(above, pos.above(), Blocks.HOPPER.defaultBlockState(), HopperBlockEntity.class);
            over.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
            b.put(below, pos.below(), Blocks.HOPPER.defaultBlockState(), HopperBlockEntity.class);
        });
        below.topUp = () -> below.blockEntities.forEach(hopper -> {
            var container = (HopperBlockEntity) hopper;
            if (!container.getItem(4).isEmpty()) {
                container.clearContent(); // taken on down the line
            }
        });
    }

    /** 50 rope spans between fence posts, each with a lantern hung in the middle. */
    private static void ropeSpans(Bench b) {
        Site site = b.site("rope spans", true);
        Group knots = b.group(site, "rope_knot (100, ends of 50 spans)");
        Group lanterns = b.group(site, "hung lantern (50 on those spans)");
        b.waiting.put(site, () -> ropeSpans(b, site, knots, lanterns));
    }

    private static void ropeSpans(Bench b, Site site, Group knots, Group lanterns) {
        ServerPlayer tier = MockPlayers.inLevel(b.helper, GameType.SURVIVAL);
        int spans = 0;
        for (int layer = 0; spans < 50; layer++) {
            for (int z = 0; z < 16 && spans < 50; z += 2) {
                for (int x0 : new int[] {1, 9}) {
                    if (spans >= 50) {
                        break;
                    }
                    BlockPos a = site.at(x0, layer * 4, z);
                    BlockPos c = a.east(6);
                    for (BlockPos post : List.of(a, c)) {
                        b.set(post.below(), Blocks.STONE.defaultBlockState());
                        b.set(post, Blocks.OAK_FENCE.defaultBlockState());
                    }
                    tier.snapTo(a.getX() + 3.5, a.getY(), a.getZ() + 1.5);
                    tier.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.THIN_ROPE.get(), 16));
                    RopeSpans.tie(b.level, tier, a, tier.getMainHandItem());
                    RopeSpans.tie(b.level, tier, c, tier.getMainHandItem());
                    HungItemEntity lantern = HungItemEntity.onSpan(b.level, a, c, 0.5, new ItemStack(Items.LANTERN));
                    b.level.addFreshEntity(lantern);
                    lanterns.entities.add(lantern);
                    for (BlockPos post : List.of(a, c)) {
                        RopeKnotEntity knot = RopeKnotEntity.at(b.level, post);
                        if (knot != null) {
                            knots.entities.add(knot);
                        }
                    }
                    spans++;
                }
            }
        }
        b.level.getServer().getPlayerList().remove(tier);
        if (knots.entities.size() != 100) {
            b.notes.add("rope spans: " + knots.entities.size() + " knots, not 100");
        }
        knots.entities.forEach(knot -> TIMED.put(knot, knots));
        lanterns.entities.forEach(lantern -> TIMED.put(lantern, lanterns));
    }

    /** 100 labels, one on the front of each of 100 Iron Storage Barrels. */
    private static void labels(Bench b) {
        Site site = b.site("labels", true);
        Group labels = b.group(site, "label (100 on barrels)");
        b.waiting.put(site, () -> labels(b, site, labels));
    }

    private static void labels(Bench b, Site site, Group labels) {
        for (int layer = 0; layer < 2 && labels.entities.size() < 100; layer++) {
            int y = layer * 2;
            grid(site, y, pos -> {
                if (labels.entities.size() >= 100) {
                    return;
                }
                b.set(pos, ModBlocks.IRON_STORAGE.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.SOUTH));
                Vec3 hit = new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 1.0);
                LabelEntity label = LabelItem.place(b.level, pos, Direction.SOUTH, hit, new ItemStack(Items.COBBLESTONE));
                if (label != null) {
                    b.level.addFreshEntity(label);
                    labels.entities.add(label);
                }
            });
        }
        if (labels.entities.size() != 100) {
            b.notes.add("labels: " + labels.entities.size() + " placed, not 100");
        }
        labels.entities.forEach(label -> TIMED.put(label, labels));
    }

    /** 64 posters (one-block prints) on stone. */
    private static void posters(Bench b) {
        Site site = b.site("posters", true);
        Group posters = b.group(site, "poster (64 on a wall)");
        b.waiting.put(site, () -> posters(b, site, posters));
    }

    private static void posters(Bench b, Site site, Group posters) {
        grid(site, 0, pos -> {
            b.set(pos, Blocks.STONE.defaultBlockState());
            PosterEntity poster = new PosterEntity(b.level, pos.north(), Direction.NORTH, PhotoPrints.id(42, new Photo.Size(1, 1)));
            if (poster.survives()) {
                b.level.addFreshEntity(poster);
                posters.entities.add(poster);
            }
        });
        if (posters.entities.size() != 64) {
            b.notes.add("posters: " + posters.entities.size() + " hung, not 64");
        }
        posters.entities.forEach(poster -> TIMED.put(poster, posters));
    }

    // ---- the report, and putting things back ----

    private static void report(Bench b) {
        List<String> lines = new ArrayList<>();
        lines.add("Nookworks server cost by kind - " + LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
        lines.add(MEASURE + " ticks measured after " + (SETTLE + WARM) + "; times in microseconds a tick for the whole site's kind"
                + " (median / mean), per block in nanoseconds (median), bytes allocated a tick (mean), packets a tick sent to a"
                + " player over the site (block, entity, sound, particle and payload packets; per site)");
        lines.add(String.format("%-58s %5s %10s %10s %9s %10s %9s", "kind", "count", "med us/t", "mean us/t", "ns/block", "B/tick", "pkt/tick"));
        for (Group group : b.groups) {
            if (group.failed != null) {
                lines.add(String.format("%-58s %5d  FAILED: %s", group.name, group.size(), group.failed));
                continue;
            }
            long[] sorted = group.nanos.clone();
            Arrays.sort(sorted);
            double median = sorted[MEASURE / 2] / 1000.0;
            double mean = Arrays.stream(group.nanos).average().orElse(0) / 1000.0;
            double perBlock = group.size() == 0 ? 0 : sorted[MEASURE / 2] / (double) group.size();
            String bytes = group.blockEntities.isEmpty() || ALLOCATED == null ? "-" : String.valueOf(group.bytes / MEASURE);
            boolean firstOfSite = b.groups.stream().filter(g -> g.site == group.site).findFirst().orElse(null) == group;
            String packets = firstOfSite ? String.format("%.2f", group.site.worldPackets / (double) MEASURE) : "\"";
            lines.add(String.format("%-58s %5d %10.1f %10.1f %9.0f %10s %9s", group.name, group.size(), median, mean, perBlock, bytes, packets));
        }
        lines.add("");
        lines.add(String.format("all block entities ticked by the test: %.1f us/tick", b.tickedBlockEntitiesNanos / 1000.0 / MEASURE));
        lines.add(String.format("LevelTickEvent.Post listeners (every mod's, the overworld): %.1f us/tick", b.levelHooksTotal / 1000.0 / MEASURE));
        lines.add(String.format("ServerTickEvent.Post listeners (every mod's): %.1f us/tick", b.serverHooksTotal / 1000.0 / MEASURE));
        lines.add("");
        lines.add("packets by site (a tick):");
        for (Site site : b.sites) {
            if (site.worldPackets == 0) {
                continue;
            }
            StringBuilder kinds = new StringBuilder();
            site.packets.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(6)
                    .forEach(e -> kinds.append(String.format(" %s %.2f", e.getKey().replace("Clientbound", "").replace("Packet", ""), e.getValue() / (double) MEASURE)));
            lines.add(String.format("  %-40s %.2f:%s", site.name, site.worldPackets / (double) MEASURE, kinds));
        }
        if (!b.notes.isEmpty()) {
            lines.add("");
            lines.add("notes:");
            b.notes.forEach(note -> lines.add("  " + note));
        }
        lines.forEach(line -> Nookworks.LOGGER.info("perf: {}", line));
        try {
            Path dir = Path.of("perf");
            Files.createDirectories(dir);
            Path file = dir.resolve("perf_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".txt");
            Files.write(file, lines, StandardCharsets.UTF_8);
            Nookworks.LOGGER.info("perf: written to {}", file.toAbsolutePath());
        } catch (IOException e) {
            Nookworks.LOGGER.error("perf: report not written", e);
        }
    }

    private static void finish(Bench b) {
        bench = null;
        TIMED.clear();
        MinecraftServer server = b.level.getServer();
        for (Site site : b.sites) {
            if (site.watcher != null && server.getPlayerList().getPlayer(site.watcher.getUUID()) == site.watcher) {
                server.getPlayerList().remove(site.watcher);
            }
            b.level.getEntities((Entity) null, site.box(), entity -> !(entity instanceof ServerPlayer)).forEach(Entity::discard);
            if (site.simulated) {
                b.level.setChunkForced(site.chunkX, site.chunkZ, false);
            } else {
                b.level.getChunkSource().removeTicketWithRadius(LOADED.get(), new ChunkPos(site.chunkX, site.chunkZ), 0);
            }
        }
        b.level.getGameRules().set(GameRules.SPECTATORS_GENERATE_CHUNKS, b.spectatorsLoaded, server);
    }
}

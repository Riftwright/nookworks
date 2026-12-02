package dev.nookworks.gametest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import dev.nookworks.Nookworks;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * PORT: a game joining a server builds every block state's cache again as the server's tags arrive
 * ({@code Blocks.rebuildCache}, on the game's main thread, before the player is in), asking each state's shapes some
 * twenty times; a server waits fifteen seconds for an answer and lets the player go as timed out. A singleplayer game
 * skips it, so a slow block shows only there: the add-on's Monitor Controller, 32,768 states each making its shape on
 * every ask, held a joining game for about twenty seconds (2026-12-01). Each block of ours (and of the add-on, in its runs
 * with these tests) is timed building its states' caches; the table, with the game's own blocks for scale, goes to
 * {@code state_cache.txt} in the run's folder.
 */
final class StateCacheTests {
    private StateCacheTests() {}

    private static final Set<String> NAMESPACES = Set.of(Nookworks.MODID, "nooktech");
    /**
     * No block of ours may take longer than this to build its states' caches, nor all of ours together longer than
     * {@link #ALL_MS}. Measured on the 1.21.1 test server (2026-12-01): the game's own 26,684 states about 0.2 s together;
     * Nookworks' 64,162 about 0.5 s, its slowest the Experience Pipe (8,192 states) about 70 ms; the add-on's 111,640 about
     * 1.5 s, its slowest the Catwalk (8,192) and the Monitor Controller (32,768) about 0.3 s each - the controller 13 s
     * before its shapes were made once. The margins are wide, so a busy machine does not fail it; what it is for is a
     * block like that one.
     */
    private static final double LIMIT_MS = 1000;
    private static final double ALL_MS = 5000;

    static void register() {
        NookworksGameTests.test("every_block_of_ours_builds_its_state_caches_quickly", StateCacheTests::quick);
    }

    private record Timed(ResourceLocation id, int states, double ms) {}

    static void quick(GameTestHelper helper) {
        List<Timed> ours = new ArrayList<>();
        Map<String, double[]> byNamespace = new LinkedHashMap<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
            List<BlockState> states = block.getStateDefinition().getPossibleStates();
            // the better of two, so a collection in the middle of one does not count against the block
            double ms = Math.min(time(states), time(states));
            double[] sum = byNamespace.computeIfAbsent(id.getNamespace(), n -> new double[2]);
            sum[0] += states.size();
            sum[1] += ms;
            if (NAMESPACES.contains(id.getNamespace())) {
                ours.add(new Timed(id, states.size(), ms));
            }
        }
        ours.sort(Comparator.comparingDouble(Timed::ms).reversed());
        List<String> lines = new ArrayList<>();
        lines.add("Building every state's cache, by mod (states, ms):");
        byNamespace.forEach((namespace, sum) -> lines.add(String.format("  %s: %d states, %.1f ms", namespace, (long) sum[0], sum[1])));
        lines.add("Ours, slowest first (states, ms):");
        ours.forEach(t -> lines.add(String.format("  %s: %d, %.2f", t.id(), t.states(), t.ms())));
        try {
            Files.write(Path.of("state_cache.txt"), lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            Nookworks.LOGGER.warn("Could not write state_cache.txt", e);
        }
        List<String> slow = new ArrayList<>(ours.stream().filter(t -> t.ms() > LIMIT_MS)
                .map(t -> String.format("%s (%d states, %.0f ms)", t.id(), t.states(), t.ms())).toList());
        double all = ours.stream().mapToDouble(Timed::ms).sum();
        if (all > ALL_MS) {
            slow.add(String.format("all of ours together (%.0f ms)", all));
        }
        if (slow.isEmpty()) {
            helper.succeed();
        } else {
            helper.fail(Component.literal("slow to build their states' caches, so slow to join a server with: " + String.join(", ", slow)));
        }
    }

    private static double time(List<BlockState> states) {
        long start = System.nanoTime();
        for (BlockState state : states) {
            state.initCache();
        }
        return (System.nanoTime() - start) / 1.0E6;
    }
}

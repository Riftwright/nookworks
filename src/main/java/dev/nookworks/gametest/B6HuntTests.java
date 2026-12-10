package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import dev.nookworks.feature.OwnerCredits;
import dev.nookworks.feature.QuestTriggers;
import dev.nookworks.registry.ModBlocks;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The second bug hunt of 2026-12-10, the parts of the mod, other mods' hooks, ventilation and advancements: what it mended. */
final class B6HuntTests {
    private B6HuntTests() {}

    static void register() {
        NookworksGameTests.test("b6_a_sifters_varying_finds_leave_room_for_an_away_owners_other_machines", B6HuntTests::siftersFindsLeaveRoom);
    }

    /**
     * An owner away, their Sifter working on: each block of gravel turns up something else, and each was kept as a
     * different job - a hundred sifts took every place there is (64), and the Crusher's first job after them was kept
     * nowhere, so the pack's quest for it was not counted at the owner's next login. One input sifted is one job kept,
     * whatever it found, and holds every kind of find: a quest on any one of them is still counted, the Crusher's too.
     */
    private static void siftersFindsLeaveRoom(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        UUID away = UUID.randomUUID();
        List<Item> finds = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (item != Items.AIR && item != Items.GRAVEL && finds.size() < 100) {
                finds.add(item);
            }
        }
        for (int i = 0; i < finds.size(); i++) { // one find, then two: every list of finds another
            List<ItemStack> made = i % 2 == 0 ? List.of(new ItemStack(finds.get(i)))
                    : List.of(new ItemStack(finds.get(i)), new ItemStack(finds.get(i - 1), 2));
            OwnerCredits.job(helper.getLevel(), away, QuestTriggers.Job.of(ModBlocks.SIFTER.get(), null, List.of(new ItemStack(Items.GRAVEL)), made));
        }
        OwnerCredits.job(helper.getLevel(), away, QuestTriggers.Job.of(ModBlocks.SIFTER.get(), null, List.of(new ItemStack(Items.SOUL_SOIL)),
                List.of(new ItemStack(Items.QUARTZ))));
        QuestTriggers.Job crushed = QuestTriggers.Job.of(ModBlocks.CRUSHER.get(), null, List.of(new ItemStack(Items.COBBLESTONE)),
                List.of(new ItemStack(Items.GRAVEL)));
        OwnerCredits.job(helper.getLevel(), away, crushed);
        List<QuestTriggers.Job> kept = OwnerCredits.keptJobs(server, away);
        var ops = helper.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        var codec = QuestTriggers.MACHINE_JOB.get().codec();
        var crusher = codec.parse(ops, JsonParser.parseString("{\"block\": \"nookworks:crusher\", \"made\": {\"items\": \"minecraft:gravel\"}}"))
                .getOrThrow();
        check(helper, kept.stream().anyMatch(job -> crusher.matches(job.blockValue(), job)),
                "the Crusher's first job is kept after a hundred sifts: " + kept.size() + " jobs kept");
        check(helper, kept.size() == 3, "gravel sifted, Soul Soil sifted, cobblestone crushed: three jobs, not " + kept.size());
        for (Item find : List.of(finds.getFirst(), finds.get(63), finds.get(64), finds.getLast())) { // the first, and those past the 64 places
            String id = BuiltInRegistries.ITEM.getKey(find).toString();
            var quest = codec.parse(ops, JsonParser.parseString("{\"block\": \"nookworks:sifter\", \"input\": {\"items\": \"minecraft:gravel\"},"
                    + " \"made\": {\"items\": \"" + id + "\"}}")).getOrThrow();
            check(helper, kept.stream().anyMatch(job -> quest.matches(job.blockValue(), job)), "a quest on " + id + " sifted out of gravel is still counted");
        }
        var soul = codec.parse(ops, JsonParser.parseString("{\"block\": \"nookworks:sifter\", \"input\": {\"items\": \"minecraft:soul_soil\"},"
                + " \"made\": {\"items\": \"" + BuiltInRegistries.ITEM.getKey(finds.getFirst()) + "\"}}")).getOrThrow();
        check(helper, kept.stream().noneMatch(job -> soul.matches(job.blockValue(), job)), "what gravel gave is not told of Soul Soil");
        var two = codec.parse(ops, JsonParser.parseString("{\"block\": \"nookworks:sifter\", \"made\": {\"items\": \""
                + BuiltInRegistries.ITEM.getKey(finds.getFirst()) + "\", \"count\": {\"min\": 2}}}")).getOrThrow();
        check(helper, kept.stream().anyMatch(job -> two.matches(job.blockValue(), job)), "the most of a kind found at once is kept: two of the first");
        var back = MockPlayers.joining(helper, net.minecraft.world.level.GameType.SURVIVAL, away);
        check(helper, !OwnerCredits.owes(server, away), "nothing kept after the owner joined");
        server.getPlayerList().remove(back);
        helper.succeed();
    }
}

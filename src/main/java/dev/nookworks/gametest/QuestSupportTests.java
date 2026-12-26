package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import dev.nookworks.Nookworks;
import dev.nookworks.barter.BarterTerminalBlockEntity;
import dev.nookworks.block.DiceBlock;
import dev.nookworks.block.entity.ItemWarpSenderBlockEntity;
import dev.nookworks.block.entity.MagnetChestBlockEntity;
import dev.nookworks.block.entity.SifterBlockEntity;
import dev.nookworks.cooking.ElectricStoveBlockEntity;
import dev.nookworks.cooking.IronPotBlockEntity;
import dev.nookworks.cooking.PlateBlockEntity;
import dev.nookworks.cooking.PotRecipe;
import dev.nookworks.decor.PlacedBottlesBlock;
import dev.nookworks.experience.AbsorptionPadBlockEntity;
import dev.nookworks.experience.ExperienceFluids;
import dev.nookworks.experience.RepairBoxBlockEntity;
import dev.nookworks.feature.DrawRights;
import dev.nookworks.feature.OwnerCredits;
import dev.nookworks.feature.QuestTriggers;
import dev.nookworks.feature.Rootbound;
import dev.nookworks.feature.WrenchRecovery;
import dev.nookworks.fluid.CopperTankBlockEntity;
import dev.nookworks.furniture.FullTable;
import dev.nookworks.ifworld.IfWorld;
import dev.nookworks.item.WrenchItem;
import dev.nookworks.item.WrenchMode;
import dev.nookworks.machine.CrusherBlockEntity;
import dev.nookworks.machine.DieselGeneratorBlockEntity;
import dev.nookworks.machine.MachineStatus;
import dev.nookworks.machine.MachineTuning;
import dev.nookworks.machine.PowerNetworks;
import dev.nookworks.mobcapture.MobBottleItem;
import dev.nookworks.oil.OilPressBlockEntity;
import dev.nookworks.photo.Photo;
import dev.nookworks.photo.PhotoPrints;
import dev.nookworks.photo.Photos;
import dev.nookworks.poster.Posters;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModCooking;
import dev.nookworks.registry.ModDataComponents;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModKitchen;
import dev.nookworks.registry.ModOil;
import dev.nookworks.registry.ModRope;
import dev.nookworks.registry.ModStats;
import dev.nookworks.registry.ModTrading;
import dev.nookworks.registry.ModWoods;
import dev.nookworks.rope.HungItemEntity;
import dev.nookworks.rope.RopeSignals;
import dev.nookworks.rope.RopeSpans;
import dev.nookworks.rope.TiedLoadEntity;
import dev.nookworks.rope.TiedLoads;
import dev.nookworks.sorter.SorterBlockEntity;
import dev.nookworks.spawner.SpawnerControllerBlockEntity;
import dev.nookworks.spawner.SpawnerSettings;
import dev.nookworks.trading.TradingCounterBlock;
import dev.nookworks.trading.TradingCounterBlockEntity;
import dev.nookworks.travel.DoorDimensions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.stats.Stats;
import net.minecraft.tags.TagKey;
import dev.nookworks.port.storage.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.material.Fluids;
import dev.nookworks.port.storage.TagValueInput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredHolder;
import dev.nookworks.port.transfer.FluidResource;
import dev.nookworks.port.transfer.Transaction;
import dev.nookworks.port.storage.ValueIO;
import dev.nookworks.port.storage.Nbt;

/**
 * What the pack's quest book counts that nothing counted before (DECISIONS, "What the quest book counts"): the owners of
 * the blocks that had none, the statistics of machines' work and of players' deeds, the triggers and the display-less
 * quest advancements - each counted or earned by the deed, and not by the near miss beside it. Every name starts qs_.
 */
final class QuestSupportTests {
    private QuestSupportTests() {}

    static final String SPAWNS = "qs_spawner_spawns_count_mobs_made_on_the_controllers_power";
    static final String ABSORBED = "qs_experience_absorbed_counts_orbs_not_a_players_levels";

    static void register() {
        NookworksGameTests.test("qs_owners_kept_by_the_blocks_that_had_none", QuestSupportTests::owners);
        NookworksGameTests.test("qs_machine_job_counts_for_the_owner_not_for_nobody", QuestSupportTests::machineJob);
        NookworksGameTests.test("qs_owner_away_is_given_the_credits_at_login", QuestSupportTests::ownerAway);
        NookworksGameTests.test("qs_machine_job_trigger_conditions_tell_the_job", QuestSupportTests::jobConditions);
        NookworksGameTests.test("qs_sifter_counts_for_its_owner_and_a_hand_for_the_sifter", QuestSupportTests::sifter);
        NookworksGameTests.test("qs_hand_cranked_job_is_the_turning_players_not_a_motors", QuestSupportTests::handCranked);
        NookworksGameTests.test("qs_belt_turn_and_power_network_conditions", QuestSupportTests::beltAndNetworkConditions);
        NookworksGameTests.test("qs_power_network_counts_the_machines_working_on_it", 120, QuestSupportTests::powerNetwork);
        NookworksGameTests.test("qs_hammer_extra_blocks_and_ripe_crops_counted", QuestSupportTests::hammerAndCrops);
        NookworksGameTests.test("qs_items_sorted_warped_and_pulled_in_for_the_owner", 80, QuestSupportTests::itemsMoved);
        NookworksGameTests.test("qs_repair_retort_and_diesel_count_for_the_owner", 200, QuestSupportTests::repairRetortDiesel);
        NookworksGameTests.test("qs_counter_trades_are_the_owners_not_vanillas", QuestSupportTests::counterTrades);
        NookworksGameTests.test("qs_piglin_barters_counted_for_the_terminals_owner", 400, QuestSupportTests::barters);
        NookworksGameTests.test(SPAWNS, 300, QuestSupportTests::spawnerSpawns);
        NookworksGameTests.test(ABSORBED, 60, QuestSupportTests::absorbed);
        NookworksGameTests.test("qs_new_door_dimensions_count_each_once", QuestSupportTests::doorDimensions);
        NookworksGameTests.test("qs_tags_spawn_eggs_and_cookers", QuestSupportTests::tags);
        NookworksGameTests.test("qs_placed_bottles_and_books_are_placed_blocks_and_used", QuestSupportTests::placedBottlesAndBooks);
        NookworksGameTests.test("qs_wood_vinegar_and_oil_can_count_as_used_where_they_work", QuestSupportTests::usedWhereTheyWork);
        NookworksGameTests.test("qs_photo_and_bottle_keep_their_dimension", QuestSupportTests::dimensionsKept);
        NookworksGameTests.test("qs_quest_advancements_are_loaded_and_have_no_display", QuestSupportTests::questAdvancementsLoad);
        NookworksGameTests.test("qs_load_lifted_by_pulling_up_not_letting_down", QuestSupportTests::loadLifted);
        NookworksGameTests.test("qs_lit_line_for_four_lights_on_a_signal_not_three", QuestSupportTests::litLine);
        NookworksGameTests.test("qs_dice_by_redstone_for_a_signal_not_a_click", 200, QuestSupportTests::diceByRedstone);
        NookworksGameTests.test("qs_two_dishes_taken_from_one_pot", 700, QuestSupportTests::twoDishes);
        NookworksGameTests.test("qs_tap_kitchen_for_tap_water_on_a_stove_not_a_hands", 1000, QuestSupportTests::tapKitchen);
        NookworksGameTests.test("qs_tank_filled_through_a_pipe_not_by_hand", 200, QuestSupportTests::tankFilled);
        NookworksGameTests.test("qs_tank_filled_by_an_add_ons_pipe_handler", QuestSupportTests::tankFilledByAnAddOn);
        NookworksGameTests.test("qs_tank_filled_in_a_column_through_a_pipe", 200, QuestSupportTests::tankFilledInAColumn);
        NookworksGameTests.test("qs_replanted_by_rootbound_not_without_saplings", 60, QuestSupportTests::replanted);
        NookworksGameTests.test("qs_moved_machine_with_its_contents_not_an_empty_one", QuestSupportTests::movedMachine);
        NookworksGameTests.test("qs_printed_photo_for_who_pressed_print_not_a_poster", 120, QuestSupportTests::printedPhoto);
        NookworksGameTests.test("qs_bottled_enchanting_for_a_bottle_made", QuestSupportTests::bottledEnchanting);
        NookworksGameTests.test("qs_full_table_for_four_dishes_not_three", QuestSupportTests::fullTable);
        NookworksGameTests.test("qs_rescued_trader_for_a_villager_from_the_if", QuestSupportTests::rescuedTrader);
    }

    // ---- helpers ----

    /** A survival player flying clear above the arena. */
    private static ServerPlayer player(GameTestHelper helper) {
        return flying(helper, MockPlayers.inLevel(helper, GameType.SURVIVAL), 8);
    }

    private static ServerPlayer flying(GameTestHelper helper, ServerPlayer player, double y) {
        Vec3 aside = helper.absoluteVec(new Vec3(0.5, y, 0.5));
        player.moveTo(aside.x, aside.y, aside.z);
        player.getAbilities().mayfly = true;
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        return player;
    }

    private static int stat(ServerPlayer player, Stat<?> stat) {
        return player.getStats().getValue(stat);
    }

    private static int custom(ServerPlayer player, DeferredHolder<ResourceLocation, ResourceLocation> stat) {
        return stat(player, Stats.CUSTOM.get(stat.get()));
    }

    private static int jobs(ServerPlayer player, Block machine) {
        return stat(player, ModStats.MACHINE_JOBS.get().get(machine));
    }

    private static int made(ServerPlayer player, Item item) {
        return stat(player, ModStats.MACHINE_MADE.get().get(item));
    }

    private static boolean has(GameTestHelper helper, ServerPlayer player, String id) {
        var holder = helper.getLevel().getServer().getAdvancements().get(Nookworks.id(id));
        check(helper, holder != null, "nookworks:" + id + " is loaded");
        return player.getAdvancements().getOrStartProgress(holder).isDone();
    }

    private static boolean quest(GameTestHelper helper, ServerPlayer player, String name) {
        return has(helper, player, "quest/" + name);
    }

    private static void click(GameTestHelper helper, ServerPlayer player, ItemStack stack, BlockPos pos, Direction face) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos at = helper.absolutePos(pos);
        player.gameMode.useItemOn(player, helper.getLevel(), stack, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at).relative(face, 0.5), face, at, false));
    }

    private static void done(GameTestHelper helper, ServerPlayer... players) {
        for (ServerPlayer player : players) {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /** A Crusher at {@code pos} (on the floor: what it makes stays in it), full of power and cobblestone. */
    private static CrusherBlockEntity crusher(GameTestHelper helper, BlockPos pos, @org.jspecify.annotations.Nullable UUID owner) {
        helper.setBlock(pos, ModBlocks.CRUSHER.get());
        CrusherBlockEntity crusher = helper.getBlockEntity(pos, CrusherBlockEntity.class);
        crusher.energy().set((int) crusher.energy().getCapacityAsLong());
        crusher.setItem(CrusherBlockEntity.INPUT, new ItemStack(Items.COBBLESTONE, 8));
        crusher.setOwner(owner);
        return crusher;
    }

    /** Runs the Crusher until it has crushed one more. */
    private static void crushOne(GameTestHelper helper, BlockPos pos, CrusherBlockEntity crusher) {
        int before = crusher.getItem(CrusherBlockEntity.INPUT).getCount();
        for (int tick = 0; tick <= MachineTuning.time(CrusherBlockEntity.TICKS_PER_ITEM) + 5
                && crusher.getItem(CrusherBlockEntity.INPUT).getCount() == before; tick++) {
            CrusherBlockEntity.serverTick(helper.getLevel(), helper.absolutePos(pos), helper.getBlockState(pos), crusher);
        }
        check(helper, crusher.getItem(CrusherBlockEntity.INPUT).getCount() == before - 1, "one crushed: " + crusher.getItem(CrusherBlockEntity.INPUT));
        crusher.setItem(CrusherBlockEntity.OUTPUT, ItemStack.EMPTY);
    }

    private static <T> T decode(GameTestHelper helper, com.mojang.serialization.Codec<T> codec, String json) {
        var ops = RegistryOps.create(JsonOps.INSTANCE, helper.getLevel().registryAccess());
        return codec.parse(ops, JsonParser.parseString(json)).getOrThrow(error -> new IllegalStateException(error + " in " + json));
    }

    // ---- owners, jobs and credits ----

    /**
     * The Sifter, both Sorters, the Magnet Chest, the Spawner Controller, the Electric Stove and the Spawn Egg Brewer, set
     * down by a player's click, are theirs, saved under "owner" and read back; one set down by no player is no one's.
     */
    private static void owners(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        player.getAbilities().mayBuild = true;
        List<Block> blocks = List.of(ModBlocks.SIFTER.get(), ModBlocks.ITEM_SORTER.get(), ModBlocks.PRECISION_SORTER.get(),
                ModBlocks.MAGNET_CHEST.get(), ModBlocks.SPAWNER_CONTROLLER.get(), ModCooking.ELECTRIC_STOVE.get(), ModBlocks.SPAWN_EGG_BREWER.get());
        var registries = helper.getLevel().registryAccess();
        BlockPos aside = new BlockPos(5, 1, 6); // clear of the clicked ones, inside the arena (7 by 7): not at x 7 or 8, in the gap
        for (int i = 0; i < blocks.size(); i++) {
            Block block = blocks.get(i);
            BlockPos floor = new BlockPos(i % 4 + 1, 0, i / 4 * 2 + 1);
            click(helper, player, new ItemStack(block.asItem()), floor, Direction.UP);
            BlockPos at = floor.above();
            check(helper, helper.getBlockState(at).is(block), block + " is set down by the click: " + helper.getBlockState(at));
            var owned = helper.getLevel().getBlockEntity(helper.absolutePos(at));
            check(helper, owned instanceof DrawRights.Owned o && player.getUUID().equals(o.owner()), block + " is the player's");
            CompoundTag saved = owned.saveWithoutMetadata(registries);
            check(helper, saved.contains("owner") && !saved.contains("Owner"), block + " saves its owner under \"owner\": " + Nbt.keySet(saved));
            helper.setBlock(aside, block); // set down by no one
            var copy = helper.getLevel().getBlockEntity(helper.absolutePos(aside));
            check(helper, copy instanceof DrawRights.Owned o && o.owner() == null, block + " set down by no player has no owner");
            ValueIO.loadWithComponents(copy, TagValueInput.create(ProblemReporter.DISCARDING, registries, saved));
            check(helper, ((DrawRights.Owned) copy).owner().equals(player.getUUID()), block + " reads its owner back");
            helper.setBlock(aside, Blocks.AIR);
        }
        done(helper, player);
    }

    /**
     * A powered Crusher of no owner credits nobody; the player's own, a job: one more of machine_jobs for the Crusher and
     * the gravel in machine_made, and First Spark.
     */
    private static void machineJob(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        BlockPos pos = new BlockPos(2, 1, 2);
        CrusherBlockEntity crusher = crusher(helper, pos, null);
        crushOne(helper, pos, crusher);
        check(helper, jobs(player, ModBlocks.CRUSHER.get()) == 0 && made(player, Items.GRAVEL) == 0, "a machine of no owner credits nobody");
        crusher.setOwner(player.getUUID());
        crushOne(helper, pos, crusher);
        check(helper, jobs(player, ModBlocks.CRUSHER.get()) == 1, "its owner's job: " + jobs(player, ModBlocks.CRUSHER.get()));
        check(helper, made(player, Items.GRAVEL) == 1, "the gravel it made: " + made(player, Items.GRAVEL));
        check(helper, has(helper, player, "generator"), "a powered job: First Spark");
        done(helper, player);
    }

    /**
     * An owner away: their Crusher's job and a Motor's belt are kept for them, and given when they join - the statistics,
     * the advancement - and nothing is kept after.
     */
    private static void ownerAway(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        UUID away = UUID.randomUUID();
        BlockPos pos = new BlockPos(2, 1, 2);
        CrusherBlockEntity crusher = crusher(helper, pos, away);
        crushOne(helper, pos, crusher);
        crushOne(helper, pos, crusher);
        OwnerCredits.beltTurn(helper.getLevel(), away, 3);
        check(helper, OwnerCredits.owes(server, away), "what the machine did is kept for its owner away");
        ServerPlayer back = flying(helper, MockPlayers.joining(helper, GameType.SURVIVAL, away), 8);
        check(helper, jobs(back, ModBlocks.CRUSHER.get()) == 2 && made(back, Items.GRAVEL) == 2,
                "given at login: two jobs, two gravel: " + jobs(back, ModBlocks.CRUSHER.get()) + ", " + made(back, Items.GRAVEL));
        check(helper, has(helper, back, "generator"), "and First Spark");
        check(helper, !OwnerCredits.owes(server, away), "nothing kept after");
        done(helper, back);
    }

    /**
     * The trigger's conditions, read as a pack writes them: the Sealed Retort's data-map job (pitch to graphite) by its
     * input and what it made, a find sifted out of Soul Soil, a recipe's id, a list of machines - and each refuses the
     * job beside it.
     */
    private static void jobConditions(GameTestHelper helper) {
        var codec = QuestTriggers.MACHINE_JOB.get().codec();
        var retort = decode(helper, codec, "{\"block\": \"nookworks:retort\", \"input\": {\"items\": \"minecraft:coal_block\"},"
                + " \"made\": {\"items\": \"minecraft:charcoal\"}}");
        var coal = QuestTriggers.Job.of(ModBlocks.RETORT.get(), null, List.of(new ItemStack(Items.COAL_BLOCK)), List.of(new ItemStack(Items.CHARCOAL, 2)));
        check(helper, retort.matches(ModBlocks.RETORT.get(), coal), "the retort's job by input and output");
        check(helper, !retort.matches(ModBlocks.CRUSHER.get(), QuestTriggers.Job.of(ModBlocks.CRUSHER.get(), null, coal.consumed(), coal.made())),
                "not another machine's");
        check(helper, !retort.matches(ModBlocks.RETORT.get(), QuestTriggers.Job.of(ModBlocks.RETORT.get(), null,
                List.of(new ItemStack(Items.WATER_BUCKET)), coal.made())), "nor another input's");
        var soul = decode(helper, codec, "{\"block\": \"nookworks:sifter\", \"input\": {\"items\": \"minecraft:soul_soil\"}, \"made\": {}}");
        check(helper, soul.matches(ModBlocks.SIFTER.get(), QuestTriggers.Job.of(ModBlocks.SIFTER.get(), null,
                List.of(new ItemStack(Items.SOUL_SOIL)), List.of(new ItemStack(Items.GHAST_TEAR)))), "a find sifted out of Soul Soil");
        check(helper, !soul.matches(ModBlocks.SIFTER.get(), QuestTriggers.Job.of(ModBlocks.SIFTER.get(), null,
                List.of(new ItemStack(Items.SOUL_SOIL)), List.of())), "not a block of it sifted for nothing");
        var smelted = decode(helper, codec, "{\"block\": [\"nookworks:electric_furnace\", \"nookworks:crusher\"], \"recipe\": \"minecraft:glass\"}");
        ResourceLocation glass = ResourceLocation.withDefaultNamespace("glass");
        check(helper, smelted.matches(ModBlocks.ELECTRIC_FURNACE.get(), QuestTriggers.Job.of(ModBlocks.ELECTRIC_FURNACE.get(), glass,
                List.of(new ItemStack(Items.SAND)), List.of(new ItemStack(Items.GLASS)))), "a recipe's id, one of a list of machines");
        check(helper, !smelted.matches(ModBlocks.ELECTRIC_FURNACE.get(), QuestTriggers.Job.of(ModBlocks.ELECTRIC_FURNACE.get(),
                ResourceLocation.withDefaultNamespace("stone"), List.of(), List.of())), "not another recipe");
        var any = decode(helper, codec, "{}");
        check(helper, any.matches(ModBlocks.CRUSHER.get(), QuestTriggers.Job.of(ModBlocks.CRUSHER.get(), null, List.of(), List.of())),
                "no condition: any job");
        helper.succeed();
    }

    /**
     * The player's own Sifter sifting by itself is their job - its input and finds - but no powered one (no First Spark);
     * another player sifting at it by hand counts the job for themselves, not for its owner. A Sifter of no owner sifting
     * credits nobody.
     */
    private static void sifter(GameTestHelper helper) {
        ServerPlayer owner = player(helper);
        ServerPlayer hand = flying(helper, MockPlayers.inLevel(helper, GameType.SURVIVAL), 9);
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, ModBlocks.SIFTER.get());
        SifterBlockEntity sifter = helper.getBlockEntity(pos, SifterBlockEntity.class);
        sifter.setItem(SifterBlockEntity.INPUT, new ItemStack(Items.GRAVEL, 4));
        SifterBlockEntity.serverTick(helper.getLevel(), helper.absolutePos(pos), helper.getBlockState(pos), sifter);
        check(helper, sifter.getItem(SifterBlockEntity.INPUT).getCount() == 3, "one sifted by itself");
        check(helper, jobs(owner, ModBlocks.SIFTER.get()) == 0, "a Sifter of no owner credits nobody");
        sifter.setOwner(owner.getUUID());
        for (int tick = 0; tick < 400 && sifter.getItem(SifterBlockEntity.INPUT).getCount() == 3; tick++) {
            SifterBlockEntity.serverTick(helper.getLevel(), helper.absolutePos(pos), helper.getBlockState(pos), sifter);
        }
        check(helper, jobs(owner, ModBlocks.SIFTER.get()) == 1, "the owner's Sifter: one job: " + jobs(owner, ModBlocks.SIFTER.get()));
        check(helper, !has(helper, owner, "generator"), "a Sifter is not powered: no First Spark");
        click(helper, hand, new ItemStack(Items.GRAVEL, 2), pos, Direction.UP);
        check(helper, jobs(hand, ModBlocks.SIFTER.get()) == 1, "sifted by hand: the sifting player's job");
        check(helper, jobs(owner, ModBlocks.SIFTER.get()) == 1, "not the owner's");
        done(helper, owner, hand);
    }

    /**
     * An Oil Press turned by a player's clicks until a seed is pressed: their job. Turned without a hand, as a Motor turns
     * it, its job is nobody's here (the Motor's owner has the belt).
     */
    private static void handCranked(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, ModOil.OIL_PRESS.get());
        OilPressBlockEntity press = helper.getBlockEntity(pos, OilPressBlockEntity.class);
        press.setOwner(UUID.randomUUID()); // someone else's press
        press.setItem(OilPressBlockEntity.INPUT, new ItemStack(ModOil.SUNFLOWER_SEEDS.get(), 4));
        for (int turn = 0; turn < 64 && press.getItem(OilPressBlockEntity.INPUT).getCount() == 4; turn++) {
            press.turn(helper.getLevel()); // as a Motor turns it
        }
        check(helper, press.getItem(OilPressBlockEntity.INPUT).getCount() == 3, "a seed pressed without a hand");
        check(helper, jobs(player, ModOil.OIL_PRESS.get()) == 0, "and no one's job");
        for (int turn = 0; turn < 64 && press.getItem(OilPressBlockEntity.INPUT).getCount() == 3; turn++) {
            click(helper, player, ItemStack.EMPTY, pos, Direction.NORTH);
        }
        check(helper, press.getItem(OilPressBlockEntity.INPUT).getCount() == 2, "a seed pressed by the player's hand");
        check(helper, jobs(player, ModOil.OIL_PRESS.get()) == 1, "the turning player's job: " + jobs(player, ModOil.OIL_PRESS.get()));
        done(helper, player);
    }

    /**
     * belt_turn's machines, the least turned at once; power_network's running, kinds, generators and generator_count; and
     * of networks seen while an owner is away, only what no other kept beats is kept.
     */
    private static void beltAndNetworkConditions(GameTestHelper helper) {
        var belt = decode(helper, QuestTriggers.BELT_TURN.get().codec(), "{\"machines\": 4}");
        check(helper, belt.machines() == 4, "machines read: " + belt.machines());
        var network = QuestTriggers.POWER_NETWORK.get().codec();
        ResourceLocation diesel = BuiltInRegistries.BLOCK.getKey(ModBlocks.DIESEL_GENERATOR.get());
        ResourceLocation generator = BuiltInRegistries.BLOCK.getKey(ModBlocks.GENERATOR.get());
        var oneDiesel = decode(helper, network, "{\"running\": 6, \"generators\": [\"nookworks:diesel_generator\"], \"generator_count\": {\"min\": 1, \"max\": 1}}");
        check(helper, oneDiesel.matches(new QuestTriggers.Network(6, 2, Set.of(diesel), 1)), "six working on one Diesel Generator");
        check(helper, !oneDiesel.matches(new QuestTriggers.Network(5, 2, Set.of(diesel), 1)), "not five");
        check(helper, !oneDiesel.matches(new QuestTriggers.Network(6, 2, Set.of(diesel), 2)), "nor on two Diesel Generators");
        check(helper, !oneDiesel.matches(new QuestTriggers.Network(6, 2, Set.of(diesel, generator), 2)), "nor beside a Generator");
        var kinds = decode(helper, network, "{\"kinds\": 5}");
        check(helper, kinds.matches(new QuestTriggers.Network(5, 5, Set.of(generator), 3)) && !kinds.matches(new QuestTriggers.Network(9, 4, Set.of(generator), 3)),
                "five kinds working, not four however many");
        // kept for an owner away: the better network kept, what it beats dropped
        UUID away = UUID.randomUUID();
        var server = helper.getLevel().getServer();
        OwnerCredits.network(helper.getLevel(), away, new QuestTriggers.Network(2, 1, Set.of(generator), 1));
        OwnerCredits.network(helper.getLevel(), away, new QuestTriggers.Network(4, 2, Set.of(generator), 1));
        OwnerCredits.network(helper.getLevel(), away, new QuestTriggers.Network(3, 1, Set.of(generator), 1));
        check(helper, OwnerCredits.owes(server, away), "kept for the owner away");
        ServerPlayer back = flying(helper, MockPlayers.joining(helper, GameType.SURVIVAL, away), 8);
        check(helper, !OwnerCredits.owes(server, away), "given at login");
        done(helper, back);
    }

    /**
     * A Generator, a cable and three Crushers on it, two working: its network is two machines working, of one kind, on
     * one Generator. The idle one, and a Crusher off the network, are not counted.
     */
    private static void powerNetwork(GameTestHelper helper) {
        for (int x = 1; x <= 5; x++) {
            helper.setBlock(new BlockPos(x, 1, 3), ModBlocks.ENERGY_CABLE.get());
        }
        helper.setBlock(new BlockPos(1, 1, 2), ModBlocks.GENERATOR.get());
        CrusherBlockEntity[] working = {crusher(helper, new BlockPos(2, 1, 2), null), crusher(helper, new BlockPos(3, 1, 2), null)};
        crusher(helper, new BlockPos(4, 1, 2), null).setItem(CrusherBlockEntity.INPUT, ItemStack.EMPTY); // idle
        crusher(helper, new BlockPos(5, 1, 5), null); // working, on no cable
        helper.succeedWhen(() -> {
            for (CrusherBlockEntity crusher : working) {
                check(helper, crusher.guiStatus() == MachineStatus.RUNNING, "the crusher works: " + crusher.guiStatus());
            }
            QuestTriggers.Network network = PowerNetworks.of(helper.getLevel(), helper.absolutePos(new BlockPos(1, 1, 2)));
            check(helper, network.running() == 2 && network.kinds() == 1, "two working, one kind: " + network);
            check(helper, network.generators().equals(Set.of(BuiltInRegistries.BLOCK.getKey(ModBlocks.GENERATOR.get())))
                    && network.generatorCount() == 1, "on one Generator: " + network);
        });
    }

    // ---- custom statistics ----

    /** A hammer through a 3x3 counts the eight past the first; one lone block counts none. A ripe onion picked counts; one not ripe does not. */
    private static void hammerAndCrops(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.IRON_HAMMER.get()));
        Vec3 feet = helper.absoluteVec(new Vec3(1.5, MiningTests.WALL_CENTRE.getY() + 0.5 - player.getEyeHeight(), 3.5));
        player.getAbilities().flying = false;
        player.moveTo(feet.x, feet.y, feet.z, -90.0F, 0.0F);
        player.setYHeadRot(-90.0F);
        helper.setBlock(MiningTests.WALL_CENTRE, Blocks.STONE);
        player.gameMode.destroyBlock(helper.absolutePos(MiningTests.WALL_CENTRE));
        check(helper, custom(player, ModStats.HAMMER_EXTRA_BLOCKS) == 0, "a lone block: none past the first");
        MiningTests.buildWall(helper);
        player.gameMode.destroyBlock(helper.absolutePos(MiningTests.WALL_CENTRE));
        check(helper, custom(player, ModStats.HAMMER_EXTRA_BLOCKS) == 8, "the 3x3: eight past the first: " + custom(player, ModStats.HAMMER_EXTRA_BLOCKS));

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        BlockPos green = new BlockPos(1, 1, 1);
        BlockPos ripe = new BlockPos(1, 1, 5);
        for (BlockPos crop : List.of(green, ripe)) {
            helper.setBlock(crop.below(), Blocks.FARMLAND);
        }
        CropBlock onion = ModKitchen.ONION_CROP.get();
        helper.setBlock(green, onion.getStateForAge(1));
        helper.setBlock(ripe, onion.getStateForAge(onion.getMaxAge()));
        player.gameMode.destroyBlock(helper.absolutePos(green));
        check(helper, custom(player, ModStats.CROPS_HARVESTED) == 0, "an onion not ripe is no harvest");
        player.gameMode.destroyBlock(helper.absolutePos(ripe));
        check(helper, custom(player, ModStats.CROPS_HARVESTED) == 1, "a ripe one is: " + custom(player, ModStats.CROPS_HARVESTED));
        done(helper, player);
    }

    /** What the player's Sorter sent to an outlet, their Item Warp delivered and their Magnet Chest pulled in; nobody's counts for nobody. */
    private static void itemsMoved(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        ServerLevel level = helper.getLevel();
        // the Sorter, as StorageTests' routes: diamonds out to the right
        SorterBlockEntity sorter = StorageTests.placeSorter(helper, ModBlocks.ITEM_SORTER.get(), false);
        helper.setBlock(StorageTests.SORTER_POS.west(), Blocks.CHEST);
        sorter.setOwner(player.getUUID());
        sorter.setItem(0, new ItemStack(Items.DIAMOND, 2));
        // the Item Warp: a sender, its receiver up the column over a chest
        BlockPos sender = new BlockPos(1, 1, 1);
        helper.setBlock(sender, ModBlocks.ITEM_WARP_SENDER.get());
        helper.setBlock(sender.above(3), Blocks.CHEST);
        helper.setBlock(sender.above(4), ModBlocks.ITEM_WARP_RECEIVER.get());
        var warp = helper.getBlockEntity(sender, ItemWarpSenderBlockEntity.class);
        warp.setOwner(player.getUUID());
        warp.setItem(0, new ItemStack(Items.COBBLESTONE, 10));
        ItemWarpSenderBlockEntity.serverTick(level, helper.absolutePos(sender), helper.getBlockState(sender), warp);
        check(helper, custom(player, ModStats.ITEMS_WARPED) == 10, "ten delivered: " + custom(player, ModStats.ITEMS_WARPED));
        // the Magnet Chest: one of nobody's first, then the player's
        BlockPos magnet = new BlockPos(5, 1, 1);
        helper.setBlock(magnet, ModBlocks.MAGNET_CHEST.get());
        var chest = helper.getBlockEntity(magnet, MagnetChestBlockEntity.class);
        ItemEntity apples = new ItemEntity(level, helper.absoluteVec(new Vec3(5.5, 1.2, 2.5)).x, helper.absoluteVec(new Vec3(5.5, 1.2, 2.5)).y,
                helper.absoluteVec(new Vec3(5.5, 1.2, 2.5)).z, new ItemStack(Items.APPLE, 3));
        apples.setNoPickUpDelay();
        level.addFreshEntity(apples);
        chest.collect(level);
        check(helper, custom(player, ModStats.ITEMS_PULLED_IN) == 0, "a Magnet Chest of no owner counts for nobody");
        ItemEntity more = new ItemEntity(level, apples.getX(), apples.getY(), apples.getZ(), new ItemStack(Items.APPLE, 5));
        more.setNoPickUpDelay();
        level.addFreshEntity(more);
        chest.setOwner(player.getUUID());
        chest.collect(level);
        check(helper, custom(player, ModStats.ITEMS_PULLED_IN) == 5, "five pulled in: " + custom(player, ModStats.ITEMS_PULLED_IN));
        helper.succeedWhen(() -> check(helper, custom(player, ModStats.ITEMS_SORTED) == 2,
                "two diamonds sorted to their outlet: " + custom(player, ModStats.ITEMS_SORTED)));
    }

    /**
     * The player's Repair Box: the durability it mends; their Sealed Retort: the mercury it roasts out of cinnabar; their
     * Diesel Generator: the FE it makes. A plain Generator of theirs makes none of that.
     */
    private static void repairRetortDiesel(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        BlockPos boxAt = new BlockPos(1, 1, 1);
        helper.setBlock(boxAt, ModBlocks.REPAIR_BOX.get());
        var box = helper.getBlockEntity(boxAt, RepairBoxBlockEntity.class);
        box.setOwner(player.getUUID());
        box.energy().set((int) box.energy().getCapacityAsLong());
        try (var transaction = Transaction.openRoot()) {
            box.fluidHandler().insert(FluidResource.of(ExperienceFluids.SOURCE.get()), RepairBoxBlockEntity.TANK, transaction);
            transaction.commit();
        }
        ItemStack bow = new ItemStack(Items.BOW);
        bow.setDamageValue(20);
        box.setItem(0, bow);

        BlockPos retortAt = new BlockPos(3, 1, 1);
        helper.setBlock(retortAt, ModBlocks.RETORT.get());
        var retort = helper.getBlockEntity(retortAt, dev.nookworks.mercury.RetortBlockEntity.class);
        retort.setOwner(player.getUUID());
        retort.energy().set((int) retort.energy().getCapacityAsLong());
        retort.setItem(dev.nookworks.mercury.RetortBlockEntity.INPUT, new ItemStack(dev.nookworks.registry.ModItems.CINNABAR.get(), 1));

        BlockPos dieselAt = new BlockPos(5, 1, 1);
        helper.setBlock(dieselAt, ModBlocks.DIESEL_GENERATOR.get());
        var diesel = helper.getBlockEntity(dieselAt, DieselGeneratorBlockEntity.class);
        diesel.setOwner(player.getUUID());
        check(helper, diesel.pour(1000), "biodiesel poured in");
        helper.succeedWhen(() -> {
            check(helper, custom(player, ModStats.DURABILITY_REPAIRED) == 20 && !bow.isDamaged(),
                    "the bow mended, twenty: " + custom(player, ModStats.DURABILITY_REPAIRED));
            check(helper, jobs(player, ModBlocks.REPAIR_BOX.get()) == 1, "mended whole: a job");
            check(helper, custom(player, ModStats.MERCURY_MADE) > 0, "mercury roasted out of cinnabar: " + custom(player, ModStats.MERCURY_MADE));
            check(helper, jobs(player, ModBlocks.RETORT.get()) == 1, "and the roasting a job");
            check(helper, custom(player, ModStats.DIESEL_ENERGY) > 0, "FE made of biodiesel: " + custom(player, ModStats.DIESEL_ENERGY));
            done(helper, player);
        });
    }

    /** A trade the player's Trading Counter makes counts for them as counter_trades, not as vanilla's trade with a villager. */
    private static void counterTrades(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        BlockPos counterAt = new BlockPos(3, 1, 2);
        helper.setBlock(counterAt, ModTrading.TRADING_COUNTER.get().defaultBlockState().setValue(TradingCounterBlock.FACING, Direction.NORTH));
        TradingCounterBlockEntity counter = helper.getBlockEntity(counterAt, TradingCounterBlockEntity.class);
        counter.setOwner(player.getUUID());
        Villager v = helper.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(3, 1, 3));
        v.setVillagerData(v.getVillagerData().setProfession(
                net.minecraft.world.entity.npc.VillagerProfession.ARMORER).setLevel(1));
        v.getOffers().clear();
        v.getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD, 2), Optional.empty(), new ItemStack(Items.BREAD, 3), 0, 4, 2, 0.05F, 0));
        counter.toggle(0);
        counter.setItem(0, new ItemStack(Items.EMERALD, 1));
        counter.work(helper.getLevel(), counter.getBlockPos(), counter.getBlockState());
        check(helper, custom(player, ModStats.COUNTER_TRADES) == 0, "unpaid, no trade");
        counter.setItem(0, new ItemStack(Items.EMERALD, 2));
        counter.work(helper.getLevel(), counter.getBlockPos(), counter.getBlockState());
        check(helper, custom(player, ModStats.COUNTER_TRADES) == 1, "a trade made: " + custom(player, ModStats.COUNTER_TRADES));
        check(helper, stat(player, Stats.CUSTOM.get(Stats.TRADED_WITH_VILLAGER)) == 0, "not vanilla's trade statistic");
        done(helper, player);
    }

    /** Gold handed to a piglin in the player's Barter Terminal's room, and given back for: a barter of theirs. */
    private static void barters(GameTestHelper helper) {
        ServerPlayer player = flying(helper, MockPlayers.inLevel(helper, GameType.SURVIVAL), 9);
        BlockPos fan = BarterTests.room(helper, 1, 1, 2);
        BarterTerminalBlockEntity terminal = BarterTests.terminal(helper, fan.east());
        terminal.setOwner(player.getUUID());
        var piglin = helper.spawn(EntityType.PIGLIN, new BlockPos(1, 2, 1));
        piglin.setBaby(false);
        piglin.setPersistenceRequired();
        terminal.setItem(BarterTerminalBlockEntity.GOLD, new ItemStack(Items.GOLD_INGOT, 1));
        check(helper, custom(player, ModStats.PIGLIN_BARTERS) == 0, "nothing bartered yet");
        helper.succeedWhen(() -> {
            check(helper, custom(player, ModStats.PIGLIN_BARTERS) == 1, "one barter for one ingot: " + custom(player, ModStats.PIGLIN_BARTERS));
            check(helper, jobs(player, ModBarterBlock.terminal()) == 1, "and a job of the terminal's");
        });
    }

    /** The terminal's block, for the job counted. */
    private static final class ModBarterBlock {
        static Block terminal() {
            return dev.nookworks.registry.ModBarter.BARTER_TERMINAL.get();
        }
    }

    /** A Spawner Controller of the player's, powered, its spawner making pigs: each counted for them as it is made. */
    private static void spawnerSpawns(GameTestHelper helper) {
        ServerPlayer player = flying(helper, MockPlayers.inLevel(helper, GameType.SURVIVAL), 9);
        SpawnerControllerBlockEntity controller = StorageTests.buildControl(helper,
                SpawnerSettings.DEFAULT.withInterval(20).withCount(2).withAnyLight(true).withNeedsPlayer(false), 20_000);
        controller.setOwner(player.getUUID());
        helper.succeedWhen(() -> {
            int pigs = StorageTests.pigsAround(helper);
            int counted = custom(player, ModStats.SPAWNER_SPAWNS);
            check(helper, pigs > 0 && counted > 0 && counted <= pigs, "pigs made on its power, each counted: " + counted + " of " + pigs);
            check(helper, jobs(player, ModBlocks.SPAWNER_CONTROLLER.get()) == counted, "each a job of the controller's");
        });
    }

    /** An orb swallowed by the player's Absorption Pad counts its points; a player's levels it drains count none. */
    private static void absorbed(GameTestHelper helper) {
        ServerPlayer owner = flying(helper, MockPlayers.inLevel(helper, GameType.SURVIVAL), 30); // out of the orbs' reach
        BlockPos padAt = new BlockPos(3, 1, 3);
        helper.setBlock(padAt, ModBlocks.ABSORPTION_PAD.get());
        var pad = helper.getBlockEntity(padAt, AbsorptionPadBlockEntity.class);
        pad.setOwner(owner.getUUID());
        // first a player standing on it, drained of some of their levels
        ServerPlayer standing = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 on = helper.absoluteVec(new Vec3(3.5, 1.1, 3.5));
        standing.moveTo(on.x, on.y, on.z);
        standing.giveExperienceLevels(5);
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, pad.stored() > 0, "the player on it is drained: " + standing.experienceLevel))
                .thenExecute(() -> {
                    check(helper, custom(owner, ModStats.EXPERIENCE_ABSORBED) == 0, "a player's levels drained count none");
                    helper.getLevel().getServer().getPlayerList().remove(standing);
                    Vec3 orbAt = helper.absoluteVec(new Vec3(3.5, 1.3, 3.5));
                    helper.getLevel().addFreshEntity(new ExperienceOrb(helper.getLevel(), orbAt.x, orbAt.y, orbAt.z, 7));
                })
                .thenWaitUntil(() -> check(helper, custom(owner, ModStats.EXPERIENCE_ABSORBED) == 7,
                        "the orb's seven points: " + custom(owner, ModStats.EXPERIENCE_ABSORBED)))
                .thenExecute(() -> helper.getLevel().getServer().getPlayerList().remove(owner))
                .thenSucceed();
    }

    /** Each dimension gone out to through a door counts once: the second trip there counts nothing more. */
    private static void doorDimensions(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        DoorDimensions.wentOut(player, Level.NETHER);
        DoorDimensions.wentOut(player, Level.NETHER);
        check(helper, custom(player, ModStats.NEW_DOOR_DIMENSIONS) == 1, "the Nether once: " + custom(player, ModStats.NEW_DOOR_DIMENSIONS));
        DoorDimensions.wentOut(player, IfWorld.KEY);
        check(helper, custom(player, ModStats.NEW_DOOR_DIMENSIONS) == 2 && DoorDimensions.of(player).size() == 2, "and the If: two");
        done(helper, player);
    }

    /** #nookworks:spawn_eggs holds every spawn egg of vanilla's and nothing that is no spawn egg; #nookworks:cookers the Iron Pot and the Grill. */
    private static void tags(GameTestHelper helper) {
        TagKey<Item> eggs = TagKey.create(Registries.ITEM, Nookworks.id("spawn_eggs"));
        int count = 0;
        for (Item item : BuiltInRegistries.ITEM) {
            // an add-on's own eggs join the tag by a file of its own (docs/compat.md): run beside one, they are in it too
            boolean egg = item instanceof SpawnEggItem;
            boolean vanillas = egg && BuiltInRegistries.ITEM.getKey(item).getNamespace().equals("minecraft");
            boolean held = item.builtInRegistryHolder().is(eggs);
            check(helper, held || !vanillas, item + " is a spawn egg out of the tag");
            check(helper, egg || !held, item + " is in the tag, no spawn egg");
            count += vanillas ? 1 : 0;
        }
        check(helper, count > 70, "vanilla's eggs found: " + count);
        TagKey<Block> cookers = TagKey.create(Registries.BLOCK, Nookworks.id("cookers"));
        check(helper, ModCooking.IRON_POT.get().defaultBlockState().is(cookers) && ModCooking.GRILL.get().defaultBlockState().is(cookers)
                && !Blocks.CAMPFIRE.defaultBlockState().is(cookers), "the Iron Pot and the Grill are cookers, a campfire not");
        helper.succeed();
    }

    /** A bottle set down by a sneaking click is a block placed - vanilla's placed_block trigger and used statistic - as a book is. */
    private static void placedBottlesAndBooks(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        player.getAbilities().mayBuild = true;
        BlockPos floor = new BlockPos(2, 0, 2);
        ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE, 2);
        check(helper, PlacedBottlesBlock.setDown(helper.getLevel(), helper.absolutePos(floor), Direction.UP, player, bottle),
                "the bottle set down");
        check(helper, stat(player, Stats.ITEM_USED.get(Items.GLASS_BOTTLE)) == 1, "used once: " + stat(player, Stats.ITEM_USED.get(Items.GLASS_BOTTLE)));
        ItemStack book = new ItemStack(Items.BOOK, 2);
        BlockPos other = new BlockPos(4, 0, 2);
        check(helper, dev.nookworks.decor.PlacedBooksBlock.setDown(helper.getLevel(), helper.absolutePos(other), Direction.UP, 0.0F, player, book),
                "the book laid down");
        check(helper, stat(player, Stats.ITEM_USED.get(Items.BOOK)) == 1, "the book used once");
        // the trigger, as the pack's hidden advancement for a shelf dressed asks it: placed_block of placed_bottles
        var criterion = decode(helper, net.minecraft.advancements.CriteriaTriggers.PLACED_BLOCK.codec(),
                // PORT: as a 1.21.1 pack writes it: a list of conditions, each keyed "condition" (26.3: one, keyed "type")
                "{\"location\": [{\"condition\": \"minecraft:location_check\", \"predicate\": {\"block\": {\"blocks\": \"nookworks:placed_bottles\"}}}]}");
        check(helper, criterion != null, "a placed_block criterion for set-down bottles reads");
        done(helper, player);
    }

    /**
     * Vanilla's used statistic already counts a Wood Vinegar bottle sprinkled on a field and an Oil Can used on a piston
     * (the quests C#12 and D#30): one each, and none where they do nothing - on stone, on a piston already oiled.
     */
    private static void usedWhereTheyWork(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
        click(helper, player, new ItemStack(ModOil.WOOD_VINEGAR.get()), new BlockPos(1, 1, 1), Direction.UP);
        check(helper, stat(player, Stats.ITEM_USED.get(ModOil.WOOD_VINEGAR.get())) == 0, "on stone it does nothing, and is not used");
        helper.setBlock(new BlockPos(3, 1, 3), Blocks.FARMLAND);
        click(helper, player, new ItemStack(ModOil.WOOD_VINEGAR.get()), new BlockPos(3, 1, 3), Direction.UP);
        check(helper, stat(player, Stats.ITEM_USED.get(ModOil.WOOD_VINEGAR.get())) == 1, "sprinkled on farmland: used once: "
                + stat(player, Stats.ITEM_USED.get(ModOil.WOOD_VINEGAR.get())));
        helper.setBlock(new BlockPos(5, 1, 5), Blocks.PISTON);
        click(helper, player, new ItemStack(ModOil.OIL_CAN.get()), new BlockPos(5, 1, 5), Direction.UP);
        check(helper, stat(player, Stats.ITEM_USED.get(ModOil.OIL_CAN.get())) == 1, "a piston oiled: used once");
        click(helper, player, new ItemStack(ModOil.OIL_CAN.get()), new BlockPos(5, 1, 5), Direction.UP);
        check(helper, stat(player, Stats.ITEM_USED.get(ModOil.OIL_CAN.get())) == 1, "oiled already: not used again");
        done(helper, player);
    }

    /** A photo keeps the dimension it was taken in, read from a print of it; a design's poster has none. A bottle keeps where its mob was bottled. */
    private static void dimensionsKept(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        int number = Photos.add(server, new Photo(new byte[Photo.BYTES], "tester", UUID.randomUUID(), 0, false, Optional.of(IfWorld.KEY)));
        int old = Photos.add(server, new Photo(new byte[Photo.BYTES], "tester", UUID.randomUUID(), 0, false));
        check(helper, number > 0 && old > 0, "photos kept");
        ItemStack print = Posters.item(PhotoPrints.id(number, Photo.SIZES.getFirst()));
        check(helper, Photos.dimensionOf(server, print).equals(Optional.of(IfWorld.KEY)), "a print of it says the If: " + Photos.dimensionOf(server, print));
        check(helper, Photos.dimensionOf(server, Posters.item(PhotoPrints.id(old, Photo.SIZES.getFirst()))).isEmpty(), "a photo from before says none");
        check(helper, Photos.dimensionOf(server, Posters.item(Nookworks.id("safety_cross"))).isEmpty(), "a design's poster none");
        Photo read = Photos.get(server, number);
        check(helper, read != null && read.asPrinted().dimension().equals(Optional.of(IfWorld.KEY)), "printed, it keeps it");
        Villager villager = helper.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(3, 1, 3));
        ItemStack bottle = MobBottleItem.filled(villager);
        check(helper, helper.getLevel().dimension().equals(MobBottleItem.bottledIn(bottle)), "a bottle says where its mob was bottled");
        check(helper, MobBottleItem.bottledIn(MobBottleItem.emptied(bottle)) == null, "emptied, it says nothing");
        helper.succeed();
    }

    /** Every quest advancement loads (no part of the mod is switched off in the tests), with no display and its one criterion. */
    private static void questAdvancementsLoad(GameTestHelper helper) {
        List<String> names = List.of("load_lifted", "lit_line", "dice_by_redstone", "two_dishes", "tap_kitchen", "tank_filled", "replanted",
                "moved_machine", "printed_photo", "bottled_enchanting", "full_table", "rescued_trader");
        for (String name : names) {
            var holder = helper.getLevel().getServer().getAdvancements().get(Nookworks.id("quest/" + name));
            check(helper, holder != null, "quest/" + name + " is loaded");
            check(helper, holder.value().display().isEmpty() && holder.value().criteria().containsKey("done"), "quest/" + name + " shows nothing, asks for done");
        }
        helper.succeed();
    }

    // ---- the quest advancements ----

    /** A chest tied under a rope: let down a block, nothing; pulled up a block by hand, load_lifted. */
    private static void loadLifted(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(helper);
        player.getAbilities().mayBuild = true;
        helper.setBlock(new BlockPos(3, 6, 3), Blocks.STONE);
        for (int y = 5; y >= 4; y--) {
            helper.setBlock(new BlockPos(3, y, 3), ModBlocks.ROPE.get());
        }
        helper.setBlock(new BlockPos(3, 3, 3), Blocks.CHEST);
        TiedLoadEntity load = TiedLoads.tie(level, helper.absolutePos(new BlockPos(3, 3, 3)), null);
        check(helper, load != null && load.held(), "tied, held by the rope");
        click(helper, player, new ItemStack(ModItems.ROPE.get(), 4), new BlockPos(3, 5, 3), Direction.NORTH);
        check(helper, !quest(helper, player, "load_lifted"), "let down is no lift");
        click(helper, player, ItemStack.EMPTY, new BlockPos(3, 5, 3), Direction.NORTH);
        check(helper, quest(helper, player, "load_lifted"), "pulled up a block: lifted");
        done(helper, player);
    }

    /** Three lights switched on by a post's signal: nothing; four: lit_line for those within 16 blocks, not one farther. */
    private static void litLine(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer near = RopeTests.player(helper, 20);
        ServerPlayer far = flying(helper, MockPlayers.inLevel(helper, GameType.SURVIVAL), 40);
        BlockPos[] posts = RopeTests.posts(helper, 2, 5);
        BlockPos a = helper.absolutePos(posts[0]);
        BlockPos b = helper.absolutePos(posts[1]);
        RopeSpans.tie(level, near, a, near.getMainHandItem());
        RopeSpans.tie(level, near, b, near.getMainHandItem());
        java.util.List<HungItemEntity> lights = new java.util.ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            HungItemEntity bulb = HungItemEntity.onSpan(level, a, b, 0.18 * i, new ItemStack(ModRope.FILAMENT_BULB_ITEM.get()));
            level.addFreshEntity(bulb);
            bulb.switchLight(level, false);
            lights.add(bulb);
        }
        lights.getLast().discard();
        check(helper, RopeSignals.switchLines(level, a, true) == 3, "three lit");
        check(helper, !quest(helper, near, "lit_line"), "three is no lit street");
        RopeSignals.switchLines(level, a, false);
        HungItemEntity fourth = HungItemEntity.onSpan(level, a, b, 0.72, new ItemStack(ModRope.FILAMENT_BULB_ITEM.get()));
        level.addFreshEntity(fourth);
        fourth.switchLight(level, false);
        check(helper, RopeSignals.switchLines(level, a, true) == 4, "four lit at once");
        check(helper, quest(helper, near, "lit_line"), "four is: for the player near");
        check(helper, !quest(helper, far, "lit_line"), "not for one far off");
        done(helper, near, far);
    }

    /** A die rolled by a click comes to rest: nothing; rolled by a redstone signal: dice_by_redstone for those near. */
    private static void diceByRedstone(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        BlockPos die = new BlockPos(3, 1, 3);
        helper.setBlock(die, ModBlocks.DICE.get());
        click(helper, player, ItemStack.EMPTY, die, Direction.UP);
        check(helper, helper.getBlockState(die).getValue(DiceBlock.ROLL) > 0, "a click rolls it");
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, helper.getBlockState(die).getValue(DiceBlock.ROLL) == 0, "at rest"))
                .thenExecute(() -> {
                    check(helper, !quest(helper, player, "dice_by_redstone"), "a roll by hand is no contraption");
                    helper.setBlock(die.east(), Blocks.REDSTONE_BLOCK);
                    check(helper, helper.getBlockState(die).getValue(DiceBlock.ROLL) > 0, "a signal rolls it");
                })
                .thenWaitUntil(() -> check(helper, helper.getBlockState(die).getValue(DiceBlock.ROLL) == 0, "at rest again"))
                .thenExecute(() -> check(helper, quest(helper, player, "dice_by_redstone"), "rolled by redstone, come to rest: earned"))
                .thenExecute(() -> helper.getLevel().getServer().getPlayerList().remove(player))
                .thenSucceed();
    }

    /** One kind of dish taken out of a pot: nothing; two different dishes done in one pot, taken out: two_dishes. */
    private static void twoDishes(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        BlockPos single = new BlockPos(1, 2, 1);
        BlockPos mixed = new BlockPos(5, 2, 5);
        IronPotBlockEntity one = pot(helper, single, PotRecipe.Liquid.OIL, 1_000);
        IronPotBlockEntity two = pot(helper, mixed, PotRecipe.Liquid.OIL, 1_000);
        check(helper, one.addIngredient(new ItemStack(ModCooking.BREADED_PORK.get())) && one.addIngredient(new ItemStack(ModCooking.BREADED_PORK.get())),
                "two of one dish in the first");
        check(helper, two.addIngredient(new ItemStack(ModCooking.BREADED_PORK.get())) && two.addIngredient(new ItemStack(ModCooking.COATED_FISH.get())),
                "two dishes' makings in the second");
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, one.count() == 0 && two.count() == 0, "all fried"))
                .thenExecute(() -> {
                    click(helper, player, ItemStack.EMPTY, single, Direction.UP);
                    check(helper, player.getInventory().countItem(ModCooking.TONKATSU.get()) == 2, "the tonkatsu taken out");
                    check(helper, !quest(helper, player, "two_dishes"), "one kind is no two dishes");
                    click(helper, player, ItemStack.EMPTY, mixed, Direction.UP);
                    check(helper, quest(helper, player, "two_dishes"), "a tonkatsu and a fried fish from one pot: earned");
                })
                .thenExecute(() -> helper.getLevel().getServer().getPlayerList().remove(player))
                .thenSucceed();
    }

    /** A pot at {@code pos} over a lit magma block, with {@code mB} of {@code liquid}. */
    private static IronPotBlockEntity pot(GameTestHelper helper, BlockPos pos, PotRecipe.Liquid liquid, int mB) {
        helper.setBlock(pos.below(), Blocks.MAGMA_BLOCK);
        helper.setBlock(pos, ModCooking.IRON_POT.get());
        IronPotBlockEntity pot = helper.getBlockEntity(pos, IronPotBlockEntity.class);
        pot.addLiquid(liquid, mB);
        return pot;
    }

    /** An Electric Stove of {@code owner} at {@code pos}, full of power, an Iron Pot on it; the pot. */
    private static IronPotBlockEntity onStove(GameTestHelper helper, BlockPos pos, UUID owner) {
        helper.setBlock(pos.below(), ModCooking.ELECTRIC_STOVE.get());
        ElectricStoveBlockEntity stove = helper.getBlockEntity(pos.below(), ElectricStoveBlockEntity.class);
        stove.energy().set(ElectricStoveBlockEntity.CAPACITY);
        stove.setOwner(owner);
        helper.setBlock(pos, ModCooking.IRON_POT.get());
        IronPotBlockEntity pot = helper.getBlockEntity(pos, IronPotBlockEntity.class);
        pot.setOwner(owner);
        return pot;
    }

    /**
     * An egg boiled on an Electric Stove in water poured by hand: a powered job of the stove's (First Spark for its owner),
     * but no tap kitchen. The same in water run in from a tank through a Kitchen Tap: tap_kitchen for those within ten
     * blocks.
     */
    private static void tapKitchen(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        IronPotBlockEntity byHand = onStove(helper, new BlockPos(5, 2, 5), player.getUUID());
        byHand.addLiquid(PotRecipe.Liquid.WATER, 250);
        byHand.addIngredient(new ItemStack(Items.EGG));
        BlockPos tank = new BlockPos(2, 3, 3);
        BlockPos tap = tank.north();
        BlockPos potAt = tap.below();
        helper.setBlock(tank.below(), Blocks.STONE);
        helper.setBlock(tank, ModBlocks.COPPER_TANK.get());
        var source = helper.getBlockEntity(tank, CopperTankBlockEntity.class);
        IronPotBlockEntity tapped = onStove(helper, potAt, player.getUUID());
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, !byHand.dish().isEmpty(), "the egg by hand boiled"))
                .thenExecute(() -> {
                    check(helper, !byHand.fromTap() && !quest(helper, player, "tap_kitchen"), "water by hand: no tap kitchen");
                    check(helper, jobs(player, ModCooking.ELECTRIC_STOVE.get()) == 1 && has(helper, player, "generator"),
                            "a powered job of the stove's for its owner");
                    check(helper, jobs(player, ModCooking.IRON_POT.get()) == 1, "and the dish the pot's job");
                    try (var transaction = Transaction.openRoot()) {
                        source.handlerFor(null).insert(FluidResource.of(Fluids.WATER), 1_000, transaction);
                        transaction.commit();
                    }
                    helper.setBlock(tap, dev.nookworks.registry.ModCooking.KITCHEN_TAP.get().defaultBlockState()
                            .setValue(dev.nookworks.cooking.KitchenTapBlock.FACING, Direction.NORTH)
                            .setValue(dev.nookworks.cooking.KitchenTapBlock.OPEN, true));
                })
                .thenWaitUntil(() -> check(helper, tapped.amount() >= 50 && tapped.fromTap(), "water run in from the tap"))
                .thenExecute(() -> tapped.addIngredient(new ItemStack(Items.EGG)))
                .thenWaitUntil(() -> check(helper, !tapped.dish().isEmpty(), "the egg in tap water boiled"))
                .thenExecute(() -> check(helper, quest(helper, player, "tap_kitchen"), "tap water on a stove: a kitchen with running water"))
                .thenExecute(() -> helper.getLevel().getServer().getPlayerList().remove(player))
                .thenSucceed();
    }

    /** A Copper Tank filled to the brim by hand: nothing; another filled to the brim through a pipe: tank_filled for those near. */
    private static void tankFilled(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        BlockPos byHand = new BlockPos(5, 1, 5);
        helper.setBlock(byHand, ModBlocks.COPPER_TANK.get());
        var full = helper.getBlockEntity(byHand, CopperTankBlockEntity.class);
        try (var transaction = Transaction.openRoot()) {
            full.handlerFor(null).insert(FluidResource.of(Fluids.WATER), CopperTankBlockEntity.CAPACITY, transaction);
            transaction.commit();
        }
        check(helper, full.amount() == CopperTankBlockEntity.CAPACITY && !quest(helper, player, "tank_filled"), "filled by hand: nothing");
        // a tank above a pipe pours into it; the pipe gives into the tank beside it, a bucket short of full
        BlockPos source = new BlockPos(2, 2, 2);
        BlockPos pipe = source.below();
        BlockPos target = pipe.east();
        helper.setBlock(pipe, ModBlocks.COPPER_PIPE.get());
        helper.setBlock(target, ModBlocks.COPPER_TANK.get());
        helper.setBlock(source, ModBlocks.COPPER_TANK.get());
        var into = helper.getBlockEntity(target, CopperTankBlockEntity.class);
        try (var transaction = Transaction.openRoot()) {
            into.handlerFor(null).insert(FluidResource.of(Fluids.WATER), CopperTankBlockEntity.CAPACITY - 1_000, transaction);
            helper.getBlockEntity(source, CopperTankBlockEntity.class).handlerFor(null).insert(FluidResource.of(Fluids.WATER), 2_000, transaction);
            transaction.commit();
        }
        helper.succeedWhen(() -> {
            check(helper, into.amount() == CopperTankBlockEntity.CAPACITY, "filled through the pipe: " + into.amount());
            check(helper, quest(helper, player, "tank_filled"), "to the brim through a pipe: earned");
        });
    }

    /**
     * Two tanks stacked, seen by a Copper Pipe as one column (CopperTankColumn): a tank above the pipe pours into it, the
     * pipe gives into the column's lower tank from its side, a bucket short of full - filled to the brim through the
     * pipe, it is the quest, as one tank alone is (the column tells each of its tanks the liquid came by pipe).
     */
    private static void tankFilledInAColumn(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        BlockPos source = new BlockPos(2, 2, 2);
        BlockPos pipe = source.below();
        helper.setBlock(new BlockPos(3, 1, 2), ModBlocks.COPPER_TANK.get());
        helper.setBlock(new BlockPos(3, 2, 2), ModBlocks.COPPER_TANK.get());
        var lower = helper.getBlockEntity(new BlockPos(3, 1, 2), CopperTankBlockEntity.class);
        try (var transaction = Transaction.openRoot()) {
            lower.fluidHandler().insert(FluidResource.of(Fluids.WATER), CopperTankBlockEntity.CAPACITY - 1_000, transaction);
            transaction.commit();
        }
        helper.setBlock(pipe, ModBlocks.COPPER_PIPE.get());
        helper.setBlock(source, ModBlocks.COPPER_TANK.get());
        try (var transaction = Transaction.openRoot()) {
            helper.getBlockEntity(source, CopperTankBlockEntity.class).fluidHandler().insert(FluidResource.of(Fluids.WATER), 2_000, transaction);
            transaction.commit();
        }
        check(helper, !quest(helper, player, "tank_filled"), "not yet full: nothing");
        helper.succeedWhen(() -> {
            check(helper, lower.amount() == CopperTankBlockEntity.CAPACITY, "the lower tank filled through the pipe: " + lower.amount());
            check(helper, quest(helper, player, "tank_filled"), "to the brim through a pipe, in a column: earned");
        });
    }

    /** An add-on's own handler fills a tank to the brim: earned once it says pipedIn. */
    private static void tankFilledByAnAddOn(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        BlockPos at = new BlockPos(2, 1, 2);
        helper.setBlock(at, ModBlocks.COPPER_TANK.get());
        var tank = helper.getBlockEntity(at, CopperTankBlockEntity.class);
        try (var transaction = Transaction.openRoot()) {
            tank.handlerFor(null).insert(FluidResource.of(Fluids.WATER), CopperTankBlockEntity.CAPACITY - 1_000, transaction);
            transaction.commit();
        }
        check(helper, !quest(helper, player, "tank_filled"), "most of the way, by a handler of no pipe: nothing");
        tank.pipedIn();
        try (var transaction = Transaction.openRoot()) {
            tank.handlerFor(null).insert(FluidResource.of(Fluids.WATER), 1_000, transaction);
            transaction.commit();
        }
        check(helper, tank.amount() == CopperTankBlockEntity.CAPACITY && quest(helper, player, "tank_filled"),
                "to the brim after pipedIn: earned");
        helper.succeed();
    }

    private static Holder<Enchantment> rootbound(GameTestHelper helper) {
        return helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Rootbound.KEY);
    }

    /** An oak felled by a Rootbound axe with no sapling at hand: nothing set again, nothing earned; with saplings: replanted. */
    private static void replanted(GameTestHelper helper) {
        ItemStack axe = new ItemStack(Items.DIAMOND_AXE);
        axe.enchant(rootbound(helper), 1);
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, axe);
        BlockPos bare = new BlockPos(1, 0, 1);
        BlockPos stocked = new BlockPos(5, 0, 5);
        for (BlockPos column : List.of(bare, stocked)) {
            helper.setBlock(column.atY(1), Blocks.DIRT);
            for (int y = 2; y <= 5; y++) {
                helper.setBlock(column.atY(y), Blocks.OAK_LOG);
            }
            for (BlockPos near : BlockPos.betweenClosed(column.offset(-1, 6, -1), column.offset(1, 6, 1))) {
                helper.setBlock(near.immutable(), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, false).setValue(LeavesBlock.DISTANCE, 1));
            }
        }
        if (!dev.nookworks.compat.FeatureGate.timber()) {
            // PORT: beside another mod's tree felling (FallingTree, TreeChop) ours stands down, and Rootbound with it
            // (it replants under our felling only): the other mod fells, and nothing of ours is earned
            player.getInventory().add(new ItemStack(Items.OAK_SAPLING, 3));
            player.gameMode.destroyBlock(helper.absolutePos(stocked.atY(2)));
            helper.startSequence().thenExecuteAfter(3, () -> check(helper, !quest(helper, player, "replanted"),
                            "standing down for another mod's felling, Rootbound earns nothing"))
                    .thenExecute(() -> helper.getLevel().getServer().getPlayerList().remove(player))
                    .thenSucceed();
            return;
        }
        player.gameMode.destroyBlock(helper.absolutePos(bare.atY(2)));
        helper.startSequence()
                .thenExecuteAfter(3, () -> {
                    check(helper, helper.getBlockState(bare.atY(2)).isAir() && !quest(helper, player, "replanted"), "no sapling at hand: nothing set again");
                    player.getInventory().add(new ItemStack(Items.OAK_SAPLING, 3));
                    player.gameMode.destroyBlock(helper.absolutePos(stocked.atY(2)));
                })
                .thenExecuteAfter(3, () -> {
                    check(helper, helper.getBlockState(stocked.atY(2)).is(Blocks.OAK_SAPLING), "a sapling set where it grew");
                    check(helper, quest(helper, player, "replanted"), "replanted: earned");
                })
                .thenExecute(() -> helper.getLevel().getServer().getPlayerList().remove(player))
                .thenSucceed();
    }

    /**
     * An empty Crusher taken up by the Wrench and set down: nothing; a Diesel Generator taken up with its power and fuel in
     * it, set down again: moved_machine for the player who set it down, and the mark gone with it.
     */
    private static void movedMachine(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        player.getAbilities().mayBuild = true;
        ItemStack wrench = new ItemStack(ModItems.WRENCH.get());
        WrenchItem.setMode(wrench, WrenchMode.RECOVER);
        BlockPos empty = new BlockPos(1, 1, 1);
        helper.setBlock(empty, ModBlocks.CRUSHER.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, wrench);
        WrenchRecovery.recover(helper.getLevel(), helper.absolutePos(empty), player, InteractionHand.MAIN_HAND);
        ItemStack crusher = take(player, ModItems.CRUSHER.get());
        check(helper, !crusher.isEmpty() && !crusher.has(ModDataComponents.RECOVERED.get()), "an empty machine's item is not marked");
        click(helper, player, crusher, new BlockPos(1, 0, 4), Direction.UP);
        check(helper, helper.getBlockState(new BlockPos(1, 1, 4)).is(ModBlocks.CRUSHER.get()) && !quest(helper, player, "moved_machine"),
                "an empty machine set down again: nothing");
        BlockPos full = new BlockPos(4, 1, 1);
        helper.setBlock(full, ModBlocks.DIESEL_GENERATOR.get());
        var diesel = helper.getBlockEntity(full, DieselGeneratorBlockEntity.class);
        diesel.energy().set(4000);
        player.setItemInHand(InteractionHand.MAIN_HAND, wrench);
        WrenchRecovery.recover(helper.getLevel(), helper.absolutePos(full), player, InteractionHand.MAIN_HAND);
        ItemStack generator = take(player, ModItems.DIESEL_GENERATOR.get());
        check(helper, generator.has(ModDataComponents.RECOVERED.get()), "taken up with its power: marked");
        check(helper, !quest(helper, player, "moved_machine"), "not yet: only taken up");
        click(helper, player, generator, new BlockPos(4, 0, 4), Direction.UP);
        check(helper, helper.getBlockState(new BlockPos(4, 1, 4)).is(ModBlocks.DIESEL_GENERATOR.get()), "set down again");
        check(helper, quest(helper, player, "moved_machine"), "a machine moved with what it held: earned");
        var placed = helper.getBlockEntity(new BlockPos(4, 1, 4), DieselGeneratorBlockEntity.class);
        check(helper, placed.energyStored() == 4000, "its power with it");
        check(helper, !placed.collectComponents().has(ModDataComponents.RECOVERED.get()), "the mark does not stay with the machine");
        done(helper, player);
    }

    /** The first stack of {@code item} in the player's inventory, taken out. */
    private static ItemStack take(ServerPlayer player, Item item) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (inventory.getItem(slot).is(item)) {
                return inventory.removeItemNoUpdate(slot);
            }
        }
        return ItemStack.EMPTY;
    }

    /** A poster design printed: nothing; a photo printed by the press's button: printed_photo for who pressed it. */
    private static void printedPhoto(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        var server = helper.getLevel().getServer();
        int number = Photos.add(server, new Photo(new byte[Photo.BYTES], "tester", player.getUUID(), 0, false));
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, ModBlocks.PRINTING_PRESS.get());
        var press = helper.getBlockEntity(pos, dev.nookworks.poster.PrintingPressBlockEntity.class);
        press.energy().set((int) press.energy().getCapacityAsLong());
        press.setItem(dev.nookworks.poster.PrintingPressBlockEntity.PAPER, new ItemStack(ModItems.FINE_PAPER.get(), 16));
        for (int ink = 0; ink < dev.nookworks.poster.PosterVariant.PROCESS_INKS.size(); ink++) {
            press.setItem(dev.nookworks.poster.PrintingPressBlockEntity.FIRST_INK + ink, new ItemStack(dev.nookworks.poster.PosterVariant.PROCESS_INKS.get(ink), 64));
        }
        press.selectPhoto(number);
        press.setRunning(true, player);
        helper.succeedWhen(() -> {
            check(helper, !press.getItem(dev.nookworks.poster.PrintingPressBlockEntity.OUTPUT).isEmpty(), "the photo printed");
            check(helper, quest(helper, player, "printed_photo"), "printed by who pressed the button: earned");
            check(helper, jobs(player, ModBlocks.PRINTING_PRESS.get()) == 0, "the press is no one's: no job counted");
        });
    }

    /** The table's other choice refused: nothing; a Liquid Experience Bottle made a Bottle o' Enchanting: bottled_enchanting. */
    private static void bottledEnchanting(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        var menu = new EnchantmentMenu(1, player.getInventory(), ContainerLevelAccess.create(helper.getLevel(), helper.absolutePos(new BlockPos(2, 1, 2))));
        menu.getSlot(0).set(new ItemStack(ModItems.LIQUID_EXPERIENCE_BOTTLE.get()));
        menu.getSlot(1).set(new ItemStack(Items.LAPIS_LAZULI, 3));
        menu.slotsChanged(menu.getSlot(0).container);
        check(helper, !menu.clickMenuButton(player, 1) && !quest(helper, player, "bottled_enchanting"), "the second choice refused: nothing");
        check(helper, menu.clickMenuButton(player, 0) && menu.getSlot(0).getItem().is(Items.EXPERIENCE_BOTTLE), "a Bottle o' Enchanting made");
        check(helper, quest(helper, player, "bottled_enchanting"), "earned");
        done(helper, player);
    }

    /** Sat at a desk whose plates hold three dishes: nothing; four different dishes: full_table. */
    private static void fullTable(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        BlockPos chair = new BlockPos(1, 1, 3);
        helper.setBlock(chair, ModWoods.CHAIRS.get("oak").get());
        List<Item> dishes = List.of(ModCooking.TONKATSU.get(), ModCooking.KARAAGE.get(), ModCooking.FRIED_FISH.get(), ModCooking.FRIED_EGG.get());
        for (int i = 0; i < 4; i++) {
            BlockPos desk = new BlockPos(2 + i, 1, 3); // a long table, one plate a desk
            helper.setBlock(desk, ModWoods.DESKS.get("oak").get());
            helper.setBlock(desk.above(), ModKitchen.PLATE.get());
            if (i < 3) {
                helper.getBlockEntity(desk.above(), PlateBlockEntity.class).place(new ItemStack(dishes.get(i)), null);
            }
        }
        BlockPos at = helper.absolutePos(chair);
        check(helper, FullTable.dishesBeside(helper.getLevel(), at) == 3, "three dishes on the table");
        check(helper, dev.nookworks.furniture.SeatEntity.sit(helper.getLevel(), at, player), "sat down");
        check(helper, !quest(helper, player, "full_table"), "three dishes: no feast");
        player.stopRiding();
        helper.getBlockEntity(new BlockPos(5, 2, 3), PlateBlockEntity.class).place(new ItemStack(dishes.get(3)), null);
        check(helper, FullTable.dishesBeside(helper.getLevel(), at) == 4, "four now, across the long table");
        check(helper, dev.nookworks.furniture.SeatEntity.sit(helper.getLevel(), at, player), "sat down again");
        check(helper, quest(helper, player, "full_table"), "four different dishes on the table sat at: earned");
        done(helper, player);
    }

    /** A villager bottled here and let out at a counter: nothing; one bottled in the If and let out there: rescued_trader. */
    private static void rescuedTrader(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        BlockPos counterAt = new BlockPos(3, 1, 2);
        helper.setBlock(counterAt, ModTrading.TRADING_COUNTER.get().defaultBlockState().setValue(TradingCounterBlock.FACING, Direction.NORTH));
        Villager template = helper.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(5, 1, 5));
        ItemStack here = MobBottleItem.filled(template);
        ItemStack fromTheIf = here.copy();
        fromTheIf.set(ModDataComponents.BOTTLED_IN.get(), IfWorld.KEY);
        template.discard();
        click(helper, player, here, counterAt, Direction.UP);
        var counter = helper.getBlockEntity(counterAt, TradingCounterBlockEntity.class);
        Villager behind = TradingCounterBlockEntity.behind(helper.getLevel(), helper.absolutePos(counterAt), counter.getBlockState());
        check(helper, behind != null, "let out behind the counter");
        check(helper, !quest(helper, player, "rescued_trader"), "a villager bottled here: nothing");
        behind.discard();
        click(helper, player, fromTheIf, counterAt, Direction.UP);
        check(helper, TradingCounterBlockEntity.behind(helper.getLevel(), helper.absolutePos(counterAt), counter.getBlockState()) != null,
                "the one from the If let out behind it");
        check(helper, quest(helper, player, "rescued_trader"), "brought home from the If and set to work: earned");
        done(helper, player);
    }
}

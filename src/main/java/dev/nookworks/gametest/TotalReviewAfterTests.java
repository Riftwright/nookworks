package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.ArrayList;
import java.util.List;

import dev.nookworks.block.FertileSoilBlock;
import dev.nookworks.carry.Carrying;
import dev.nookworks.decor.CutFlowers;
import dev.nookworks.item.WandMode;
import dev.nookworks.mobcapture.MobBottleItem;
import dev.nookworks.mobcapture.SpawnEggBrewerBlockEntity;
import dev.nookworks.pearl.LodestoneNames;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModDataComponents;
import dev.nookworks.rope.HeldClick;
import dev.nookworks.rope.HungItemEntity;
import dev.nookworks.wood.TurnedPlanks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.behavior.HarvestFarmland;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.sensing.SecondaryPoiSensor;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** What was found by reading the mends of the review of everything (2026-12-24) once more, with fresh eyes. */
final class TotalReviewAfterTests {
    static void register() {
        test("after_farmer_works_a_field_of_nourished_soil", TotalReviewAfterTests::farmerWorksNourishedSoil);
        test("after_crops_sown_on_loose_soil_stay", TotalReviewAfterTests::cropsOnLooseSoil);
        test("after_turned_half_closes_on_nobody", TotalReviewAfterTests::turnedHalfClosesOnNobody);
        test("after_wand_gives_a_lodestone_its_name_back", TotalReviewAfterTests::wandGivesTheNameBack);
        test("after_wand_gives_a_cut_flower_back_cut", TotalReviewAfterTests::wandGivesTheFlowerBackCut);
        test("after_wand_drops_leaves_a_sprig_was_cut_from", TotalReviewAfterTests::wandDropsLeavesCutFrom);
        test("after_carried_lodestone_keeps_a_players_name", TotalReviewAfterTests::carriedLodestoneKeepsItsName);
        test("after_made_up_worlds_are_not_kept", TotalReviewAfterTests::madeUpWorldsAreNotKept);
        test("after_egg_brewer_gives_the_bucket_back", TotalReviewAfterTests::eggBrewerGivesTheBucketBack);
        test("after_lantern_just_hung_is_not_put_out", 100, TotalReviewAfterTests::lanternJustHung);
    }

    private TotalReviewAfterTests() {}

    /**
     * A farmer with nothing but Nourished Soil about sees a field in it (vanilla counts its own farmland alone), sows
     * what is tilled, and leaves the loose, kept for saplings, alone.
     */
    private static void farmerWorksNourishedSoil(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos soil = new BlockPos(3, 1, 3);
        BlockState loose = ModBlocks.FERTILE_SOIL.get().defaultBlockState();
        Villager farmer = helper.spawn(EntityTypes.VILLAGER, soil.above());
        farmer.setNoAi(true);
        farmer.setVillagerData(farmer.getVillagerData().withProfession(level.registryAccess(), VillagerProfession.FARMER));
        farmer.getInventory().addItem(new ItemStack(Items.WHEAT_SEEDS, 8));
        List<String> now = new ArrayList<>();
        for (BlockState state : List.of(loose, loose.setValue(FertileSoilBlock.TILLED, true).setValue(FertileSoilBlock.MOISTURE, 7))) {
            helper.setBlock(soil, state);
            var sensor = new SecondaryPoiSensor();
            for (int tick = 0; tick < 41; tick++) {
                sensor.tick(level, farmer);
            }
            boolean field = farmer.getBrain().hasMemoryValue(MemoryModuleType.SECONDARY_JOB_SITE);
            var work = new HarvestFarmland();
            boolean started = work.tryStart(level, farmer, 1_000);
            if (started) {
                work.tickOrStop(level, farmer, 1_001);
            }
            now.add(field + " " + started + " " + helper.getBlockState(soil.above()).is(Blocks.WHEAT));
        }
        check(helper, now.get(1).equals("true true true"), "a tilled field is seen, and sown: " + now);
        check(helper, now.get(0).equals("true false false"), "loose soil is not: " + now);
        helper.succeed();
    }

    /** Whoever sows by the common tag alone: the soil turns over under every crop, a pitcher pod's as much as wheat. */
    private static void cropsOnLooseSoil(GameTestHelper helper) {
        BlockPos soil = new BlockPos(3, 1, 3);
        for (Block crop : List.of(Blocks.WHEAT, Blocks.PITCHER_CROP, Blocks.MELON_STEM)) {
            helper.setBlock(soil.above(), Blocks.AIR);
            helper.setBlock(soil, ModBlocks.FERTILE_SOIL.get());
            helper.setBlock(soil.above(), crop);
            helper.setBlock(soil.above().east(), Blocks.STONE); // a change beside it, at which one that cannot stand goes
            check(helper, helper.getBlockState(soil).getValue(FertileSoilBlock.TILLED) && helper.getBlockState(soil.above()).is(crop),
                    crop + " stays, the soil turned over under it");
            helper.setBlock(soil.above().east(), Blocks.AIR);
        }
        helper.setBlock(soil.above(), Blocks.AIR);
        helper.setBlock(soil, ModBlocks.FERTILE_SOIL.get());
        helper.setBlock(soil.above(), Blocks.OAK_SAPLING);
        check(helper, !helper.getBlockState(soil).getValue(FertileSoilBlock.TILLED), "a sapling's stays loose");
        helper.succeed();
    }

    /** A slab set into a turned half somebody stands on goes nowhere, as into a plain one. */
    private static void turnedHalfClosesOnNobody(GameTestHelper helper) {
        List<String> now = new ArrayList<>();
        for (Block half : List.of(Blocks.OAK_SLAB, TurnedPlanks.SLABS.get("oak").get())) {
            int z = half == Blocks.OAK_SLAB ? 1 : 5;
            BlockPos at = new BlockPos(2, 1, z);
            helper.setBlock(at, half);
            helper.setBlock(at.east(), Blocks.STONE);
            ServerPlayer player = PlayTests.survivor(helper, new Vec3(2.5, 1.5, z + 0.5));
            for (BlockPos clicked : List.of(at.east(), at)) {
                ItemStack slabs = new ItemStack(Items.OAK_SLAB, 2);
                player.setItemInHand(InteractionHand.MAIN_HAND, slabs);
                BlockPos wall = helper.absolutePos(clicked);
                player.gameMode.useItemOn(player, helper.getLevel(), slabs, InteractionHand.MAIN_HAND, new BlockHitResult(
                        Vec3.atLowerCornerOf(wall).add(clicked.equals(at) ? 0.5 : 0.0, clicked.equals(at) ? 0.5 : 0.75, 0.5),
                        clicked.equals(at) ? Direction.UP : Direction.WEST, wall, false));
                now.add(helper.getBlockState(at).getValue(BlockStateProperties.SLAB_TYPE) + " " + slabs.getCount());
            }
            player.discard();
        }
        check(helper, now.stream().allMatch((SlabType.BOTTOM + " 2")::equals), "beside it and on it, plain and turned: " + now);
        helper.succeed();
    }

    /** The reinforced wand in Replace, oak planks to put in, and what digs stone and leaves whole. */
    private static ServerPlayer replacing(GameTestHelper helper) {
        ServerPlayer player = WandTests.reinforced(helper, new ArrayList<>());
        player.getMainHandItem().set(ModDataComponents.WAND_MODE.get(), WandMode.REPLACE);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.OAK_PLANKS, 16));
        for (var tool : List.of(Items.DIAMOND_PICKAXE, Items.DIAMOND_HOE)) {
            ItemStack silk = new ItemStack(tool);
            silk.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), 1);
            player.getInventory().setItem(tool == Items.DIAMOND_PICKAXE ? 5 : 6, silk);
        }
        return player;
    }

    private static void wandGivesTheNameBack(GameTestHelper helper) {
        ServerPlayer player = replacing(helper);
        BlockPos stone = new BlockPos(3, 1, 3);
        helper.setBlock(stone, Blocks.LODESTONE);
        GlobalPos at = GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(stone));
        LodestoneNames.setDown(helper.getLevel(), at.pos(), "Home");
        WandTests.click(helper, player, stone, Direction.UP);
        check(helper, helper.getBlockState(stone).is(Blocks.OAK_PLANKS) && LodestoneNames.of(at).isEmpty(), "replaced, and its name gone with it");
        WandTests.air(player, true);
        check(helper, helper.getBlockState(stone).is(Blocks.LODESTONE), "taken back");
        check(helper, LodestoneNames.of(at).map(n -> n.getString().equals("Home")).orElse(false), "called what it was: " + LodestoneNames.of(at));
        LodestoneNames.forget(helper.getLevel(), at.pos());
        helper.succeed();
    }

    /** A bush cut from, replaced and taken back, is the bush it was: not whole, to be cut again without end. */
    private static void wandGivesTheFlowerBackCut(GameTestHelper helper) {
        ServerPlayer player = replacing(helper);
        BlockPos flower = new BlockPos(3, 2, 3);
        helper.setBlock(flower.below(), Blocks.DIRT);
        helper.setBlock(flower, Blocks.BLUE_ORCHID);
        BlockPos at = helper.absolutePos(flower);
        CutFlowers.cut(helper.getLevel(), at, null, Direction.UP);
        int left = CutFlowers.left(helper.getLevel(), at);
        WandTests.click(helper, player, flower, Direction.UP);
        check(helper, helper.getBlockState(flower).is(Blocks.OAK_PLANKS), "replaced");
        WandTests.air(player, true);
        check(helper, helper.getBlockState(flower).is(Blocks.BLUE_ORCHID), "taken back");
        check(helper, left == 1 && CutFlowers.everCut(helper.getLevel(), at) && CutFlowers.left(helper.getLevel(), at) == left,
                "with what it had left to give: " + CutFlowers.left(helper.getLevel(), at));
        helper.succeed();
    }

    /** Leaves drop as leaves do, a sprig cut from them or not. */
    private static void wandDropsLeavesCutFrom(GameTestHelper helper) {
        ServerPlayer player = replacing(helper);
        BlockPos leaves = new BlockPos(3, 2, 3);
        helper.setBlock(leaves, Blocks.CHERRY_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
        CutFlowers.cut(helper.getLevel(), helper.absolutePos(leaves), null, Direction.UP);
        check(helper, CutFlowers.everCut(helper.getLevel(), helper.absolutePos(leaves)), "a sprig is cut");
        WandTests.click(helper, player, leaves, Direction.UP);
        check(helper, helper.getBlockState(leaves).is(Blocks.OAK_PLANKS), "replaced");
        check(helper, player.getInventory().countItem(Items.CHERRY_LEAVES) == 1, "dug with Silk Touch: "
                + player.getInventory().countItem(Items.CHERRY_LEAVES));
        helper.succeed();
    }

    /** Tied up and set down again, where it stood or elsewhere, a lodestone is called what a player called it. */
    private static void carriedLodestoneKeepsItsName(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos from = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos to = helper.absolutePos(new BlockPos(5, 2, 5));
        ResourceKey<net.minecraft.world.level.Level> here = level.dimension();
        for (String given : new String[] {"Home", null}) {
            level.setBlockAndUpdate(from, Blocks.LODESTONE.defaultBlockState());
            LodestoneNames.setDown(level, from, given);
            var carried = Carrying.take(level, from, null).orElseThrow();
            check(helper, LodestoneNames.of(GlobalPos.of(here, from)).isEmpty(), "none where it stood");
            check(helper, Carrying.put(level, to, net.minecraft.world.level.block.Rotation.NONE, carried, null) == Carrying.Put.PLACED, "set down");
            String name = LodestoneNames.of(GlobalPos.of(here, to)).map(n -> n.getString()).orElse("");
            check(helper, given != null ? name.equals(given) : !name.isEmpty() && !name.equals("Home"), given + " is called " + name);
            level.setBlockAndUpdate(to, Blocks.AIR.defaultBlockState());
            LodestoneNames.forget(level, to);
        }
        helper.succeed();
    }

    /** A place in a world there is not is answered and not kept: a client could name as many as it liked. */
    private static void madeUpWorldsAreNotKept(GameTestHelper helper) {
        ServerPlayer player = PlayTests.survivor(helper, new Vec3(3.5, 2, 3.5));
        GlobalPos there = GlobalPos.of(ResourceKey.create(Registries.DIMENSION, net.minecraft.resources.Identifier.fromNamespaceAndPath("nookworks_test", "made_up")),
                BlockPos.ZERO);
        GlobalPos here = GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(BlockPos.ZERO));
        LodestoneNames.asked(player, List.of(there, here));
        check(helper, LodestoneNames.toldOf(player, here), "a place here is (the control)");
        check(helper, !LodestoneNames.toldOf(player, there), "one in no world is not");
        helper.succeed();
    }

    /** Another mod's brewing fuel that comes in a bucket leaves the bucket, as in a Brewing Stand. */
    private static void eggBrewerGivesTheBucketBack(GameTestHelper helper) {
        BlockPos pos = new BlockPos(3, 1, 3);
        helper.setBlock(pos, ModBlocks.SPAWN_EGG_BREWER.get());
        var brewer = helper.getBlockEntity(pos, SpawnEggBrewerBlockEntity.class);
        ItemStack fuel = new ItemStack(Items.LAVA_BUCKET);
        fuel.set(DataComponents.BREWING_FUEL, new ItemStack(Items.BLAZE_POWDER).get(DataComponents.BREWING_FUEL));
        brewer.setItem(SpawnEggBrewerBlockEntity.BOTTLE, MobBottleItem.filled(EntityTypes.ZOMBIE));
        brewer.setItem(SpawnEggBrewerBlockEntity.EGG, new ItemStack(Items.EGG));
        brewer.setItem(SpawnEggBrewerBlockEntity.FUEL, fuel);
        SpawnEggBrewerBlockEntity.serverTick(helper.getLevel(), helper.absolutePos(pos), helper.getBlockState(pos), brewer);
        check(helper, brewer.fuel() > 0 && brewer.getItem(SpawnEggBrewerBlockEntity.FUEL).is(Items.BUCKET),
                "burnt, its bucket left: " + brewer.getItem(SpawnEggBrewerBlockEntity.FUEL));
        helper.succeed();
    }

    /** The last lantern hung with the sneak key down, the button held a moment too long: it stays lit. */
    private static void lanternJustHung(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos end = new BlockPos(2, 4, 2);
        helper.setBlock(end.above(), Blocks.STONE);
        helper.setBlock(end, ModBlocks.THIN_ROPE.get());
        ServerPlayer player = PlayTests.survivor(helper, new Vec3(2.5, 2, 4.5));
        var lantern = HungItemEntity.underRope(level, helper.absolutePos(end), new ItemStack(Items.LANTERN), 0.0F);
        level.addFreshEntity(lantern);
        HeldClick.mark(player); // (as hanging it does)
        player.setShiftKeyDown(true);
        helper.runAfterDelay(4, () -> {
            player.interactOn(lantern, InteractionHand.MAIN_HAND, Vec3.ZERO);
            check(helper, lantern.item().is(Items.LANTERN), "held on, it stays lit");
            helper.runAfterDelay(12, () -> {
                player.interactOn(lantern, InteractionHand.MAIN_HAND, Vec3.ZERO);
                check(helper, !lantern.item().is(Items.LANTERN) && !lantern.isRemoved(), "a new press puts it out (the control): " + lantern.item());
                helper.succeed();
            });
        });
    }
}

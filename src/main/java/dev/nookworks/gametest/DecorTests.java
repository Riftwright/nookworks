package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.List;

import dev.nookworks.decor.BookendBlock;
import dev.nookworks.decor.BookendBlockEntity;
import dev.nookworks.decor.BottleLook;
import dev.nookworks.decor.ChevalMirrorBlock;
import dev.nookworks.decor.CutFlowers;
import dev.nookworks.decor.StandingMirrorBlockEntity;
import dev.nookworks.decor.Lanterns;
import dev.nookworks.decor.MirrorSight;
import dev.nookworks.decor.PlacedBooksBlock;
import dev.nookworks.decor.PlacedBooksBlockEntity;
import dev.nookworks.decor.PlacedBottlesBlock;
import dev.nookworks.decor.PlacedBottlesBlockEntity;
import dev.nookworks.decor.VaseFlowers;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModDataComponents;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModOil;
import dev.nookworks.registry.ModTravel;
import dev.nookworks.registry.ModWoods;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The decorations of 2026-10-12: lanterns put out and lit again, and small bottles set down on a block (the user:
 * "置けるタイプの瓶", "消えてるランタン"); books and bookends after; the Standing Mirror (2026-10-28, "普通の鏡").
 */
final class DecorTests {
    static void register() {
        test("lantern_goes_out_and_lights_again", DecorTests::lanternOutAndLit);
        test("copper_lantern_out_keeps_its_copper", DecorTests::copperLanternOut);
        test("bottles_set_down_and_taken_back", DecorTests::bottlesSetDown);
        test("a_flower_stands_in_a_set_down_bottle", DecorTests::budVase);
        test("every_flower_has_a_cut_flower_of_its_own", DecorTests::budVaseModels);
        test("flowers_in_a_set_stand_as_an_arrangement", DecorTests::budVaseArrangement);
        test("fine_shears_cut_flowers_from_planted_ones", DecorTests::cutFromPlanted);
        test("a_cut_flower_wilts_out_of_water", DecorTests::cutFlowerWilts);
        test("a_cut_flower_stands_in_a_glass_or_mug", DecorTests::cutFlowerInTableware);
        test("water_poured_into_glasses_and_mugs", DecorTests::waterInTableware);
        test("a_drink_in_its_vessel_is_of_its_own_colour_all_round", DecorTests::drinksUnshaded);
        test("a_flower_in_a_vase_is_as_light_as_a_planted_one", DecorTests::vaseFlowersUnshaded);
        test("an_addons_drink_poured_into_glasses_and_mugs", DecorTests::addonDrinkInTableware);
        test("a_glass_taken_up_with_its_drink_goes_on_a_tray", DecorTests::vesselTakenUpWithItsDrink);
        test("a_vessel_of_a_liquid_gone_from_the_world_is_emptied", DecorTests::goneLiquidEmptied);
        test("experience_works_wonders_on_what_stands_in_it", DecorTests::experienceVase);
        test("bottles_of_experience_give_light", 100, DecorTests::experienceLight);
        test("gas_lamp_stands_and_never_goes_out", 100, DecorTests::gasLamp);
        test("a_flower_cut_from_drops_nothing_however_it_breaks", DecorTests::cutFlowerBreaks);
        test("a_vase_is_seen_only_from_in_front_with_nothing_between", DecorTests::vaseSeen);
        test("books_laid_down_and_taken_back", DecorTests::booksLaidDown);
        test("books_leant_against_a_wall", DecorTests::booksLeantAgainstAWall);
        test("bookend_holds_books", DecorTests::bookendHoldsBooks);
        test("standing_mirror_stands_whole", DecorTests::standingMirrorStandsWhole);
        test("standing_mirror_recipe_without_dice", DecorTests::standingMirrorRecipe);
        test("standing_mirror_is_veiled_by_water_and_glass", DecorTests::standingMirrorVeiled);
        test("standing_mirror_glass_is_brought_nearer_in_its_place", DecorTests::standingMirrorNearer);
    }

    private static void use(GameTestHelper helper, ServerPlayer player, BlockPos pos, Direction face, ItemStack held) {
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        BlockPos at = helper.absolutePos(pos);
        Vec3 hit = Vec3.atCenterOf(at).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        player.gameMode.useItemOn(player, helper.getLevel(), held, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, at, false));
    }

    /** A click with {@code held} on the bottle at {@code place} of the set-down bottles at {@code pos}. */
    private static net.minecraft.world.InteractionResult useOnBottle(GameTestHelper helper, ServerPlayer player, BlockPos pos, int place, ItemStack held) {
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        BlockPos at = helper.absolutePos(pos);
        double[] xz = PlacedBottlesBlock.AT[place];
        Vec3 hit = new Vec3(at.getX() + xz[0] / 16, at.getY() + 2.0 / 16, at.getZ() + xz[1] / 16);
        return player.gameMode.useItemOn(player, helper.getLevel(), held, InteractionHand.MAIN_HAND, new BlockHitResult(hit, Direction.NORTH, at, false));
    }

    /** Whether {@code stack} is a Cut Flower of {@code flower}. */
    private static boolean cutOf(ItemStack stack, net.minecraft.world.item.Item flower) {
        return stack.is(ModItems.CUT_FLOWER.get()) && CutFlowers.flowerOf(stack) == flower;
    }

    /** How many Cut Flowers of {@code flower} lie about {@code pos}. */
    private static int cutsDropped(GameTestHelper helper, BlockPos pos, net.minecraft.world.item.Item flower) {
        return helper.getEntities(EntityTypes.ITEM, pos, 2).stream().filter(e -> cutOf(e.getItem(), flower))
                .mapToInt(e -> e.getItem().getCount()).sum();
    }

    /**
     * A bud vase (the user, 2026-11-30: 一輪挿し; 2026-12-01: 切り花): a Cut Flower used on a set-down bottle stands in the
     * one clicked, turned to face whoever put it in, and the bottle loses its cork; another in its place hands the first
     * back. A planted flower's item is not one. The Fine Shears cut its stem back a step at a time, twice, a use each -
     * vanilla's shears do not - and the cut goes with it, taken out and put back. An empty hand takes the flower out of
     * the bottle clicked; on a bottle with none it takes up that bottle, the last one set down taking its place, flower
     * and all. In honey a cut flower is a twig at once. Saved and loaded with what it was; broken, the flowers drop with
     * the bottles. Not in adventure mode.
     */
    private static void budVase(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos table = new BlockPos(2, 1, 2);
        BlockPos at = table.above();
        helper.setBlock(table, Blocks.STONE);
        @SuppressWarnings("removal")
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(2.5, 2, 4.5));
        player.snapTo(near.x, near.y, near.z);
        player.setYRot(180.0F); // looking north, at the bottles
        player.setShiftKeyDown(true);
        use(helper, player, table, Direction.UP, PotionContents.createItemStack(Items.POTION, Potions.WATER));
        use(helper, player, table, Direction.UP, new ItemStack(Items.GLASS_BOTTLE));
        player.setShiftKeyDown(false);
        var bottles = (PlacedBottlesBlockEntity) level.getBlockEntity(helper.absolutePos(at));
        check(helper, bottles != null && bottles.count() == 2, "two bottles set down");

        ItemStack planted = new ItemStack(Items.POPPY, 2);
        check(helper, useOnBottle(helper, player, at, 1, planted).consumesAction() && bottles.flower(1).isEmpty() && planted.getCount() == 2,
                "a poppy as picked is a plant, not a cut flower - and the click ends there, not planting it beside (r26)");
        ItemStack poppies = CutFlowers.of(Items.POPPY).copyWithCount(2);
        useOnBottle(helper, player, at, 1, poppies);
        check(helper, cutOf(bottles.flower(1), Items.POPPY) && bottles.flower(0).isEmpty() && poppies.getCount() == 1,
                "the cut poppy stands in the bottle clicked, one used: " + bottles.flower(0) + " / " + bottles.flower(1));
        BlockState state = helper.getBlockState(at);
        check(helper, state.getValue(PlacedBottlesBlock.FLOWER.get(1)) && !state.getValue(PlacedBottlesBlock.FLOWER.get(0)),
                "that bottle has no cork, the other still has: " + state);
        float facing = net.minecraft.util.Mth.wrapDegrees(bottles.turn(1) - 0.0F);
        check(helper, Math.abs(facing) <= 8.5F, "it faces whoever put it in (south), give or take a little: " + facing);
        check(helper, state.getShape(level, helper.absolutePos(at)).toAabbs().stream().anyMatch(box -> box.maxY >= 13.0 / 16)
                && state.getCollisionShape(level, helper.absolutePos(at)).toAabbs().stream().allMatch(box -> box.maxY <= 0.375),
                "a bottle with a flower is aimed at up its bloom, but walked against as a bottle");

        player.getInventory().clearContent();
        useOnBottle(helper, player, at, 1, CutFlowers.of(Items.CORNFLOWER));
        check(helper, cutOf(bottles.flower(1), Items.CORNFLOWER) && player.getInventory().getNonEquipmentItems().stream().anyMatch(i -> cutOf(i, Items.POPPY)),
                "another flower takes its place, the first handed back");
        useOnBottle(helper, player, at, 0, CutFlowers.of(Items.SUNFLOWER));
        check(helper, cutOf(bottles.flower(0), Items.SUNFLOWER), "a tall flower too");
        useOnBottle(helper, player, at, 0, new ItemStack(Items.STICK));
        check(helper, cutOf(bottles.flower(0), Items.SUNFLOWER), "not a stick");

        ItemStack fine = new ItemStack(ModItems.WOOL_SHEARS.get());
        useOnBottle(helper, player, at, 1, fine);
        useOnBottle(helper, player, at, 1, fine);
        check(helper, bottles.cut(1) == 2 && fine.getDamageValue() == 2, "the Fine Shears cut the stem back a step a time: "
                + bottles.cut(1) + ", worn " + fine.getDamageValue());
        useOnBottle(helper, player, at, 1, fine);
        check(helper, bottles.cut(1) == PlacedBottlesBlockEntity.CUTS && fine.getDamageValue() == 2, "no further than two, and not worn for it");
        ItemStack plain = new ItemStack(Items.SHEARS);
        useOnBottle(helper, player, at, 0, plain);
        check(helper, bottles.cut(0) == 0 && plain.getDamageValue() == 0, "vanilla's shears cut no stem");
        ItemStack again = CutFlowers.of(Items.CORNFLOWER).copyWithCount(3);
        again.set(ModDataComponents.STEM_CUT.get(), 2);
        player.setYRot(90.0F); // now from the west
        useOnBottle(helper, player, at, 1, again);
        float turned = net.minecraft.util.Mth.wrapDegrees(bottles.turn(1) - 270.0F);
        check(helper, again.getCount() == 3 && bottles.cut(1) == 2 && Math.abs(turned) <= 8.5F,
                "the same flower, as short, only turns it to face them, nothing used: " + again.getCount() + ", turned " + turned);
        player.setYRot(180.0F);
        player.setShiftKeyDown(true);
        useOnBottle(helper, player, at, 0, CutFlowers.of(Items.POPPY));
        check(helper, cutOf(bottles.flower(0), Items.POPPY), "sneaking too, as a player setting bottles down is");
        useOnBottle(helper, player, at, 0, CutFlowers.of(Items.SUNFLOWER));
        player.setShiftKeyDown(false);

        var saved = net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING,
                level.registryAccess());
        bottles.saveCustomOnly(saved);
        var reloaded = new PlacedBottlesBlockEntity(helper.absolutePos(at), helper.getBlockState(at));
        reloaded.loadCustomOnly(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,
                level.registryAccess(), saved.buildResult()));
        check(helper, cutOf(reloaded.vases().flower(0), Items.SUNFLOWER) && cutOf(reloaded.vases().flower(1), Items.CORNFLOWER)
                && reloaded.cut(1) == 2 && reloaded.turn(1) == bottles.turn(1) && reloaded.bottle(0).is(Items.POTION),
                "saved and loaded as it was");

        player.setGameMode(GameType.ADVENTURE);
        useOnBottle(helper, player, at, 0, CutFlowers.of(Items.DANDELION));
        check(helper, cutOf(bottles.flower(0), Items.SUNFLOWER), "not in adventure mode");
        player.setGameMode(GameType.SURVIVAL);

        player.getInventory().clearContent();
        useOnBottle(helper, player, at, 0, ItemStack.EMPTY);
        check(helper, bottles.flower(0).isEmpty() && bottles.count() == 2
                && player.getInventory().getNonEquipmentItems().stream().anyMatch(i -> cutOf(i, Items.SUNFLOWER)),
                "an empty hand takes the flower out of the bottle clicked, the bottle left");
        check(helper, !helper.getBlockState(at).getValue(PlacedBottlesBlock.FLOWER.get(0)), "and its cork is back");
        player.getInventory().clearContent();
        useOnBottle(helper, player, at, 0, ItemStack.EMPTY);
        check(helper, bottles.count() == 1 && player.getInventory().countItem(Items.POTION) == 1
                && bottles.bottle(0).is(Items.GLASS_BOTTLE) && cutOf(bottles.flower(0), Items.CORNFLOWER) && bottles.cut(0) == 2,
                "on a bottle with none, that bottle comes up; the last one set down takes its place, its flower as it was");

        player.getInventory().clearContent();
        useOnBottle(helper, player, at, 0, ItemStack.EMPTY);
        ItemStack shortened = player.getInventory().getNonEquipmentItems().stream().filter(i -> cutOf(i, Items.CORNFLOWER)).findFirst().orElse(ItemStack.EMPTY);
        check(helper, CutFlowers.stemCut(shortened) == 2, "taken out, its stem is as short as it was cut: " + shortened);
        useOnBottle(helper, player, at, 0, shortened);
        check(helper, bottles.cut(0) == 2, "and put back it stands so, not grown again");

        // honey is no water for a flower: a twig at once
        player.setShiftKeyDown(true);
        use(helper, player, table, Direction.UP, new ItemStack(Items.HONEY_BOTTLE));
        player.setShiftKeyDown(false);
        ItemStack daisy = CutFlowers.of(Items.OXEYE_DAISY);
        useOnBottle(helper, player, at, 1, daisy);
        check(helper, bottles.count() == 2 && bottles.flower(1).is(ModItems.DEAD_TWIG.get()) && daisy.isEmpty(),
                "in a honey bottle a cut flower is a dead twig at once: " + bottles.flower(1));
        level.destroyBlock(helper.absolutePos(at), true);
        List<ItemEntity> dropped = helper.getEntities(EntityTypes.ITEM, at, 2);
        check(helper, dropped.stream().anyMatch(e -> cutOf(e.getItem(), Items.CORNFLOWER))
                && dropped.stream().anyMatch(e -> e.getItem().is(ModItems.DEAD_TWIG.get()))
                && dropped.stream().anyMatch(e -> e.getItem().is(Items.GLASS_BOTTLE))
                && dropped.stream().anyMatch(e -> e.getItem().is(Items.HONEY_BOTTLE)) && dropped.size() == 4,
                "broken, the bottles and what stood in them drop: " + dropped.stream().map(ItemEntity::getItem).toList());
        dropped.forEach(ItemEntity::discard);
        helper.succeed();
    }

    /**
     * The Fine Shears on a planted flower cut a Cut Flower from it (the user, 2026-12-01): a poppy gives one and is gone,
     * nothing of it left; a rose bush gives four, standing till the last. One cut from gives nothing broken, however; it
     * grows back what was cut in time, and bone meal brings one back at once - whole again, bone meal is vanilla's (a
     * rose bush gives one more). Leaves give a sprig or two and stay; a bed of pink petals is a cluster smaller a cut.
     * Vanilla's shears do none of it.
     */
    private static void cutFromPlanted(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        @SuppressWarnings("removal")
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(3.5, 2, 5.5));
        player.snapTo(near.x, near.y, near.z);
        for (int x = 0; x < 7; x++) {
            helper.setBlock(new BlockPos(x, 1, 2), Blocks.GRASS_BLOCK);
        }
        ItemStack fine = new ItemStack(ModItems.WOOL_SHEARS.get());

        BlockPos poppy = new BlockPos(0, 2, 2);
        helper.setBlock(poppy, Blocks.POPPY);
        use(helper, player, poppy, Direction.UP, new ItemStack(Items.SHEARS));
        check(helper, helper.getBlockState(poppy).is(Blocks.POPPY) && cutsDropped(helper, poppy, Items.POPPY) == 0, "vanilla's shears cut none");
        use(helper, player, poppy, Direction.UP, fine);
        check(helper, helper.getBlockState(poppy).isAir() && cutsDropped(helper, poppy, Items.POPPY) == 1
                && helper.getEntities(EntityTypes.ITEM, poppy, 2).stream().noneMatch(e -> e.getItem().is(Items.POPPY))
                && fine.getDamageValue() == 1, "a poppy gives one cut flower and is gone, nothing of it left");
        helper.getEntities(EntityTypes.ITEM, poppy, 3).forEach(ItemEntity::discard);

        BlockPos rose = new BlockPos(2, 2, 2);
        helper.setBlock(rose, Blocks.ROSE_BUSH.defaultBlockState().setValue(net.minecraft.world.level.block.DoublePlantBlock.HALF, DoubleBlockHalf.LOWER));
        helper.setBlock(rose.above(), Blocks.ROSE_BUSH.defaultBlockState().setValue(net.minecraft.world.level.block.DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
        BlockPos root = helper.absolutePos(rose);
        for (int i = 0; i < 3; i++) {
            use(helper, player, rose.above(), Direction.SOUTH, fine);
        }
        check(helper, helper.getBlockState(rose).is(Blocks.ROSE_BUSH) && CutFlowers.left(level, root) == 1
                && cutsDropped(helper, rose, Items.ROSE_BUSH) == 3, "a rose bush gives three of four and stands: " + CutFlowers.left(level, root));
        ItemStack meal = new ItemStack(Items.BONE_MEAL, 2);
        net.minecraft.world.item.BoneMealItem.applyBonemeal(meal, level, root, player);
        check(helper, CutFlowers.left(level, root) == 2 && meal.getCount() == 1, "bone meal brings one back: " + CutFlowers.left(level, root));
        Identifier bush = BuiltInRegistries.BLOCK.getKey(Blocks.ROSE_BUSH);
        CutFlowers.keep(level, root, new CutFlowers.Cut(bush, 1, level.getGameTime() - 2L * CutFlowers.REGROW));
        check(helper, CutFlowers.left(level, root) == 3, "and time grows them back, one by one: " + CutFlowers.left(level, root));
        CutFlowers.keep(level, root, new CutFlowers.Cut(bush, 0, level.getGameTime() - 9L * CutFlowers.REGROW));
        check(helper, CutFlowers.left(level, root) == 4, "up to what it had whole");
        helper.getEntities(EntityTypes.ITEM, rose, 3).forEach(ItemEntity::discard);
        net.minecraft.world.item.BoneMealItem.applyBonemeal(meal, level, root, player);
        check(helper, helper.getEntities(EntityTypes.ITEM, rose, 3).stream().anyMatch(e -> e.getItem().is(Items.ROSE_BUSH)),
                "whole again, bone meal is vanilla's: a rose bush gives one more");
        helper.getEntities(EntityTypes.ITEM, rose, 3).forEach(ItemEntity::discard);
        level.destroyBlock(root, true);
        check(helper, helper.getBlockState(rose).isAir() && helper.getEntities(EntityTypes.ITEM, rose, 3).isEmpty(),
                "one cut from gives nothing when broken");

        BlockPos leaves = new BlockPos(4, 2, 2);
        helper.setBlock(leaves, Blocks.CHERRY_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
        for (int i = 0; i < 3; i++) {
            use(helper, player, leaves, Direction.SOUTH, fine);
        }
        check(helper, helper.getBlockState(leaves).is(Blocks.CHERRY_LEAVES) && cutsDropped(helper, leaves, Items.CHERRY_LEAVES) == 2,
                "cherry leaves give two sprigs and stay leaves: " + cutsDropped(helper, leaves, Items.CHERRY_LEAVES));
        helper.getEntities(EntityTypes.ITEM, leaves, 2).forEach(ItemEntity::discard);

        BlockPos petals = new BlockPos(6, 2, 2);
        helper.setBlock(petals, Blocks.PINK_PETALS.defaultBlockState().setValue(net.minecraft.world.level.block.FlowerBedBlock.AMOUNT, 3));
        use(helper, player, petals, Direction.UP, fine);
        check(helper, helper.getBlockState(petals).getValue(net.minecraft.world.level.block.FlowerBedBlock.AMOUNT) == 2
                && cutsDropped(helper, petals, Items.PINK_PETALS) == 1, "a bed of pink petals is a cluster smaller a cut");
        helper.getEntities(EntityTypes.ITEM, petals, 2).forEach(ItemEntity::discard);
        helper.succeed();
    }

    /**
     * A cut flower in water keeps; in an empty vessel it lasts a day and wilts to a twig, the time it spent there used up
     * when it is taken out; in anything else it is a twig at once; a twig stays one (the user, 2026-12-01).
     */
    private static void cutFlowerWilts(GameTestHelper helper) {
        var slots = new dev.nookworks.decor.VaseSlots(2);
        int life = dev.nookworks.decor.Vases.LIFE;
        slots.put(0, CutFlowers.of(Items.POPPY), 0, 1000, dev.nookworks.decor.Vases.Water.DRY);
        check(helper, !slots.withered(0, 1000 + life - 1, dev.nookworks.decor.Vases.Water.DRY)
                && slots.withered(0, 1000 + life, dev.nookworks.decor.Vases.Water.DRY)
                && slots.shown(0, 1000 + life, dev.nookworks.decor.Vases.Water.DRY).is(ModItems.DEAD_TWIG.get()),
                "in an empty vessel it lasts a day, then wilts to a twig");
        ItemStack half = slots.take(0, 1000 + life / 2, dev.nookworks.decor.Vases.Water.DRY);
        check(helper, cutOf(half, Items.POPPY) && dev.nookworks.decor.Vases.freshness(half) == life / 2,
                "taken out halfway, it has half a day left: " + dev.nookworks.decor.Vases.freshness(half));
        slots.put(0, half, 0, 5000, dev.nookworks.decor.Vases.Water.DRY);
        check(helper, slots.withered(0, 5000 + life / 2, dev.nookworks.decor.Vases.Water.DRY), "and put back, the rest of it");
        slots.take(0, 0, dev.nookworks.decor.Vases.Water.DRY);
        slots.put(1, half, 0, 0, dev.nookworks.decor.Vases.Water.WATER);
        ItemStack watered = slots.take(1, 10L * life, dev.nookworks.decor.Vases.Water.WATER);
        check(helper, cutOf(watered, Items.POPPY) && dev.nookworks.decor.Vases.freshness(watered) == life
                && !watered.has(ModDataComponents.FRESHNESS.get()), "in water it keeps, and comes out fresh");
        slots.put(1, half, 0, 0, dev.nookworks.decor.Vases.Water.WONDER);
        check(helper, !slots.withered(1, 10L * life, dev.nookworks.decor.Vases.Water.WONDER)
                && dev.nookworks.decor.Vases.freshness(slots.take(1, 10L * life, dev.nookworks.decor.Vases.Water.WONDER)) == life,
                "in experience it keeps as in water, and comes out fresh");
        slots.put(0, CutFlowers.of(Items.POPPY), 0, 0, dev.nookworks.decor.Vases.Water.DRY);
        ItemStack moment = slots.take(0, 20, dev.nookworks.decor.Vases.Water.DRY);
        check(helper, ItemStack.isSameItemSameComponents(moment, CutFlowers.of(Items.POPPY)),
                "taken straight back out it is fresh still, and stacks with its kind (r26: kept to the tick, it never did)");
        slots.put(0, CutFlowers.of(Items.POPPY), 0, 0, dev.nookworks.decor.Vases.Water.DRY);
        check(helper, dev.nookworks.decor.Vases.freshness(slots.take(0, 13000, dev.nookworks.decor.Vases.Water.DRY)) == 10800,
                "freshness is kept to the nearest minute");
        slots.put(1, CutFlowers.of(Items.POPPY), 0, 0, dev.nookworks.decor.Vases.Water.SPOILS);
        check(helper, slots.flower(1).is(ModItems.DEAD_TWIG.get()), "in anything else, a twig at once");
        slots.put(0, new ItemStack(ModItems.DEAD_TWIG.get()), 0, 0, dev.nookworks.decor.Vases.Water.WATER);
        check(helper, slots.shown(0, 10L * life, dev.nookworks.decor.Vases.Water.WATER).is(ModItems.DEAD_TWIG.get()), "a twig stays a twig");
        helper.succeed();
    }

    /**
     * A cut flower stands in a wine glass or a mug as in a bottle (the user, 2026-12-01: コップやワイングラス、瓶には植え
     * られる): it goes in the vessel clicked, stays with that vessel when another is set beside it, and drops with them.
     */
    private static void cutFlowerInTableware(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        @SuppressWarnings("removal")
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(2.5, 2, 4.5));
        player.snapTo(near.x, near.y, near.z);
        player.setYRot(180.0F);
        BlockPos table = new BlockPos(2, 1, 2);
        BlockPos at = table.above();
        helper.setBlock(table, Blocks.STONE);
        helper.setBlock(at, ModBlocks.MUG.get().defaultBlockState().setValue(dev.nookworks.decor.TablewareBlock.COUNT, 2));
        var mugs = (dev.nookworks.decor.TablewareBlockEntity) level.getBlockEntity(helper.absolutePos(at));
        double[] second = dev.nookworks.decor.TablewareBlock.spots(helper.getBlockState(at))[1];
        BlockPos abs = helper.absolutePos(at);
        player.setItemInHand(InteractionHand.MAIN_HAND, CutFlowers.of(Items.ALLIUM));
        player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(new Vec3(abs.getX() + second[0] / 16, abs.getY() + 0.25, abs.getZ() + second[1] / 16), Direction.NORTH, abs, false));
        check(helper, mugs != null && cutOf(mugs.flower(1), Items.ALLIUM) && mugs.flower(0).isEmpty(), "the allium stands in the mug clicked");
        check(helper, helper.getBlockState(at).getShape(level, abs).toAabbs().stream().anyMatch(box -> box.maxY >= 13.0 / 16),
                "aimed at up its bloom");
        helper.setBlock(at, helper.getBlockState(at).setValue(dev.nookworks.decor.TablewareBlock.COUNT, 3));
        check(helper, cutOf(mugs.flower(1), Items.ALLIUM), "a third mug beside them, it stays in its own");
        level.destroyBlock(abs, true);
        List<ItemEntity> dropped = helper.getEntities(EntityTypes.ITEM, at, 2);
        check(helper, dropped.stream().anyMatch(e -> cutOf(e.getItem(), Items.ALLIUM))
                && dropped.stream().filter(e -> e.getItem().is(ModItems.MUG.get())).mapToInt(e -> e.getItem().getCount()).sum() == 3,
                "broken, the mugs and the flower drop: " + dropped.stream().map(ItemEntity::getItem).toList());
        dropped.forEach(ItemEntity::discard);
        helper.succeed();
    }

    /**
     * Every flower vanilla has (#minecraft:flowers, 31 in 26.3) can stand in a bottle, and is drawn as a cut flower of
     * our own at every height - raised twice, whole, cut back twice - none of them as its item: its planes (front and
     * side) or its boxes (the chorus sprig), models/vase_flower*&#47;minecraft/, whose pictures AssetAudit follows.
     */
    private static void budVaseModels(GameTestHelper helper) {
        var flowers = BuiltInRegistries.ITEM.get(net.minecraft.tags.BlockItemTags.FLOWERS.item()).orElseThrow();
        check(helper, flowers.size() >= 31, "vanilla's flowers: " + flowers.size());
        for (var flower : flowers) {
            Identifier id = BuiltInRegistries.ITEM.getKey(flower.value());
            check(helper, CutFlowers.of(flower.value()).is(PlacedBottlesBlock.VASE_FLOWERS), id + " cut stands in a bottle");
            if (!id.getNamespace().equals("minecraft")) {
                continue; // another mod's, drawn as its item until it has one
            }
            for (String height : VaseFlowers.HEIGHTS) {
                String planes = "/assets/nookworks/models/vase_flower_front" + height + "/minecraft/" + id.getPath() + ".json";
                String side = "/assets/nookworks/models/vase_flower_side" + height + "/minecraft/" + id.getPath() + ".json";
                String whole = "/assets/nookworks/models/vase_flower" + height + "/minecraft/" + id.getPath() + ".json";
                check(helper, DecorTests.class.getResource(planes) != null && DecorTests.class.getResource(side) != null
                        || DecorTests.class.getResource(whole) != null, id + " is drawn at height '" + height + "'");
            }
        }
        helper.succeed();
    }

    /**
     * What is in a wine glass, a mug or a set-down bottle has none of the shade a block's sides are given: behind the glass
     * it made honey and wine a muddy brown (Nook Cask &amp; Cup's session saw it; the user, 2026-12-24).
     */
    private static void drinksUnshaded(GameTestHelper helper) {
        List<String> names = new java.util.ArrayList<>();
        for (int place = 0; place < 4; place++) {
            names.add("placed_bottle_liquid_" + place);
            for (int standing = place + 1; standing <= 4; standing++) {
                for (String drink : List.of("wine_glass_water_", "wine_glass_liquid_", "mug_water_", "mug_liquid_")) {
                    names.add(drink + standing + "_" + place);
                }
            }
        }
        for (String name : names) {
            check(helper, unshaded(helper, "block/" + name), "missing " + name);
        }
        // carried in the hand or on a tray, a vessel's item draws its drink by nookworks:poured, which heeds the same
        for (String vessel : List.of("wine_glass", "mug")) {
            try (var in = DecorTests.class.getResourceAsStream("/assets/nookworks/items/" + vessel + ".json")) {
                String item = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).replaceAll("\\s", "");
                for (String drink : List.of("_water_1_0", "_liquid_1_0")) {
                    check(helper, item.contains("{\"type\":\"nookworks:poured\",\"model\":\"nookworks:block/" + vessel + drink + "\""),
                            vessel + drink + ", carried, takes a block's shade");
                }
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
        }
        helper.succeed();
    }

    /** Whether we have a model {@code name}; if we do, none of its boxes takes the shade of a block's sides: each is lit from above. */
    private static boolean unshaded(GameTestHelper helper, String name) {
        try (var in = DecorTests.class.getResourceAsStream("/assets/nookworks/models/" + name + ".json")) {
            if (in == null) {
                return false;
            }
            var boxes = com.google.gson.JsonParser.parseString(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonArray("elements");
            check(helper, !boxes.isEmpty(), name + " has boxes");
            for (var box : boxes) {
                var word = box.getAsJsonObject().get("shade_direction_override");
                check(helper, word != null && word.getAsString().equals("up"), name + ": a box takes a block's shade");
            }
            return true;
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * A flower in a vessel is as light as a planted one: every box of its models, at each height and its glow's too, says it
     * is lit from above, as vanilla's plants do (client/render/BoxLight heeds that where the chunk does not draw), and the
     * twig's with them (the user, 2026-12-24).
     */
    private static void vaseFlowersUnshaded(GameTestHelper helper) {
        List<Identifier> stands = new java.util.ArrayList<>(List.of(BuiltInRegistries.ITEM.getKey(ModItems.DEAD_TWIG.get())));
        for (var flower : BuiltInRegistries.ITEM.get(net.minecraft.tags.BlockItemTags.FLOWERS.item()).orElseThrow()) {
            stands.add(BuiltInRegistries.ITEM.getKey(flower.value()));
        }
        int seen = 0;
        for (Identifier id : stands) {
            for (String folder : VaseFlowers.folders()) {
                seen += unshaded(helper, folder + "/" + id.getNamespace() + "/" + id.getPath()) ? 1 : 0;
            }
        }
        check(helper, seen >= 340, "looked at every model of a flower in a vase: " + seen);
        helper.succeed();
    }

    /** A click with {@code held} on vessel {@code place} of the tableware at {@code at}. */
    private static net.minecraft.world.InteractionResult useOnVessel(GameTestHelper helper, ServerPlayer player, BlockPos at, int place, ItemStack held) {
        BlockPos abs = helper.absolutePos(at);
        double[] spot = dev.nookworks.decor.TablewareBlock.spots(helper.getBlockState(at))[place];
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        return player.gameMode.useItemOn(player, helper.getLevel(), held, InteractionHand.MAIN_HAND,
                new BlockHitResult(new Vec3(abs.getX() + spot[0] / 16, abs.getY() + 0.15, abs.getZ() + spot[1] / 16), Direction.NORTH, abs, false));
    }

    /**
     * Water poured into wine glasses and mugs (the user, 2026-12-01: ワイングラスやマグに水を入れられるようにする): a
     * bottle of water fills the one clicked and is left empty, a glass bottle takes it back up. A bucket pours into none
     * of them, a fish's neither, and spills nothing (the user, 2026-12-08: 「やめる」; it had filled every empty one). A
     * cut flower standing in water keeps; the time it spent there does not count against it when the water is taken
     * away. Not in adventure mode.
     */
    private static void waterInTableware(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        @SuppressWarnings("removal")
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(2.5, 2, 4.5));
        player.snapTo(near.x, near.y, near.z);
        BlockPos table = new BlockPos(2, 1, 2);
        BlockPos at = table.above();
        helper.setBlock(table, Blocks.STONE);
        helper.setBlock(at, ModBlocks.WINE_GLASS.get().defaultBlockState().setValue(dev.nookworks.decor.TablewareBlock.COUNT, 3));
        var drink = dev.nookworks.decor.TablewareBlock.DRINK;
        var glasses = (dev.nookworks.decor.TablewareBlockEntity) level.getBlockEntity(helper.absolutePos(at));

        ItemStack water = PotionContents.createItemStack(Items.POTION, Potions.WATER);
        useOnVessel(helper, player, at, 1, water);
        check(helper, helper.getBlockState(at).getValue(drink.get(1)) == dev.nookworks.decor.TablewareBlock.Drink.WATER
                && helper.getBlockState(at).getValue(drink.get(0)) == dev.nookworks.decor.TablewareBlock.Drink.EMPTY
                && player.getMainHandItem().is(Items.GLASS_BOTTLE), "a bottle of water fills the glass clicked, left empty");
        useOnVessel(helper, player, at, 1, CutFlowers.of(Items.ALLIUM));
        check(helper, glasses.water(1) == dev.nookworks.decor.Vases.Water.WATER
                && !glasses.vases().withered(1, level.getGameTime() + 10L * dev.nookworks.decor.Vases.LIFE, glasses.water(1)),
                "a cut flower in it keeps");
        useOnVessel(helper, player, at, 1, new ItemStack(Items.GLASS_BOTTLE));
        check(helper, helper.getBlockState(at).getValue(drink.get(1)) == dev.nookworks.decor.TablewareBlock.Drink.EMPTY
                && player.getMainHandItem().is(Items.POTION), "a glass bottle takes it back up");
        check(helper, !glasses.vases().withered(1, level.getGameTime() + dev.nookworks.decor.Vases.LIFE - 1, glasses.water(1))
                && glasses.vases().withered(1, level.getGameTime() + dev.nookworks.decor.Vases.LIFE, glasses.water(1)),
                "out of water it has its day from now, as fresh as water left it");
        var none = dev.nookworks.decor.TablewareBlock.Drink.EMPTY;
        check(helper, useOnVessel(helper, player, at, 0, new ItemStack(Items.WATER_BUCKET)).consumesAction()
                && player.getMainHandItem().is(Items.WATER_BUCKET) && helper.getBlockState(at).getValue(drink.get(0)) == none
                && helper.getBlockState(at).getValue(drink.get(2)) == none,
                "a bucket pours into no glass, and the click ends there: no water on the floor (r26)");
        useOnVessel(helper, player, at, 0, new ItemStack(Items.COD_BUCKET));
        check(helper, player.getMainHandItem().is(Items.COD_BUCKET) && helper.getBlockState(at).getValue(drink.get(0)) == none,
                "nor one with a fish in it");
        for (int i = 0; i < 3; i++) {
            useOnVessel(helper, player, at, i, PotionContents.createItemStack(Items.POTION, Potions.WATER));
        }
        BlockState full = helper.getBlockState(at);
        check(helper, full.getValue(drink.get(0)) == dev.nookworks.decor.TablewareBlock.Drink.WATER
                && full.getValue(drink.get(1)) == dev.nookworks.decor.TablewareBlock.Drink.WATER
                && full.getValue(drink.get(2)) == dev.nookworks.decor.TablewareBlock.Drink.WATER, "a bottle each fills them");
        ItemStack again = PotionContents.createItemStack(Items.POTION, Potions.WATER);
        check(helper, useOnVessel(helper, player, at, 0, again).consumesAction() && player.getMainHandItem().is(Items.POTION),
                "a full glass takes no more, and the click ends there: no drink begun (r26: a FAIL went on to drink it)");
        ItemStack bucket = new ItemStack(Items.WATER_BUCKET);
        check(helper, useOnVessel(helper, player, at, 1, bucket).consumesAction() && player.getMainHandItem().is(Items.WATER_BUCKET),
                "a bucket on a full set pours nothing, and the click ends there: no water on the floor (r26)");
        player.setGameMode(GameType.ADVENTURE);
        useOnVessel(helper, player, at, 2, new ItemStack(Items.GLASS_BOTTLE));
        check(helper, helper.getBlockState(at).getValue(drink.get(2)) == dev.nookworks.decor.TablewareBlock.Drink.WATER,
                "not in adventure mode");
        helper.succeed();
    }

    /**
     * A mug loaded holding an add-on's liquid that is gone from the world (the add-on taken out: its liquid_0 dropped on
     * load) is emptied at its first tick, its water beside it kept; while the liquid is still served, nothing changes
     * (the Nook Drink review, 2026-12-08, N-4: it showed an untinted grey drink nothing could pour into or draw from).
     */
    private static void goneLiquidEmptied(GameTestHelper helper) {
        var methanol = dev.nookworks.oil.OilFluids.METHANOL.get();
        dev.nookworks.decor.TablewareDrinks.register(methanol, (who, liquid, vessels) -> true);
        ServerLevel level = helper.getLevel();
        @SuppressWarnings("removal")
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(2.5, 2, 4.5));
        player.snapTo(near.x, near.y, near.z);
        BlockPos table = new BlockPos(2, 1, 2);
        BlockPos at = table.above();
        helper.setBlock(table, Blocks.STONE);
        helper.setBlock(at, ModBlocks.MUG.get().defaultBlockState().setValue(dev.nookworks.decor.TablewareBlock.COUNT, 2));
        var drink = dev.nookworks.decor.TablewareBlock.DRINK;
        var liquid = dev.nookworks.decor.TablewareBlock.Drink.LIQUID;
        var water = dev.nookworks.decor.TablewareBlock.Drink.WATER;
        var empty = dev.nookworks.decor.TablewareBlock.Drink.EMPTY;
        BlockPos abs = helper.absolutePos(at);
        var mugs = (dev.nookworks.decor.TablewareBlockEntity) level.getBlockEntity(abs);
        try {
            useOnVessel(helper, player, at, 0, new ItemStack(ModOil.METHANOL.get()));
            level.setBlock(abs, helper.getBlockState(at).setValue(drink.get(1), water), Block.UPDATE_ALL);
            check(helper, helper.getBlockState(at).getValue(drink.get(0)) == liquid && mugs.liquid(0) == methanol,
                    "a mug of the add-on's drink beside a mug of water: " + helper.getBlockState(at));
            mugs.onLoad(); // loaded while the drink is still served: the control
        } catch (RuntimeException e) {
            dev.nookworks.decor.TablewareDrinks.unregister(methanol);
            throw e;
        }
        helper.runAfterDelay(3, () -> {
            check(helper, helper.getBlockState(at).getValue(drink.get(0)) == liquid, "while the drink is served it stays: " + helper.getBlockState(at));
            dev.nookworks.decor.TablewareDrinks.unregister(methanol); // the add-on gone
            mugs.onLoad();
            helper.runAfterDelay(3, () -> {
                BlockState now = helper.getBlockState(at);
                check(helper, now.getValue(drink.get(0)) == empty && mugs.liquid(0) == null, "its liquid gone, the mug is emptied: " + now);
                check(helper, now.getValue(drink.get(1)) == water && now.getValue(dev.nookworks.decor.TablewareBlock.COUNT) == 2,
                        "the mug of water beside it, and both mugs, kept: " + now);
                helper.succeed();
            });
        });
    }

    /**
     * An add-on's drink in wine glasses and mugs (2026-12-08, for the drinks add-on): a liquid with a sip registered
     * ({@link dev.nookworks.decor.TablewareDrinks}) pours from its bottle into the vessel clicked (from its bucket into
     * none, as water's), is taken back up with a glass bottle, is kept by name when the block is saved, shows in its
     * bottle's colour, spoils a flower as its bottle does, and is drunk with an empty hand - the sip told who drank what,
     * the vessel left empty. A liquid nobody registered is not poured. Methanol stands in for the add-on's drink here.
     */
    private static void addonDrinkInTableware(GameTestHelper helper) {
        var methanol = dev.nookworks.oil.OilFluids.METHANOL.get();
        List<String> drunk = new java.util.ArrayList<>();
        dev.nookworks.decor.TablewareDrinks.register(methanol, (who, liquid, vessels) -> {
            drunk.add(who.getName().getString() + ":" + BuiltInRegistries.FLUID.getKey(liquid).getPath());
            return true;
        });
        try {
            ServerLevel level = helper.getLevel();
            @SuppressWarnings("removal")
            ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
            Vec3 near = helper.absoluteVec(new Vec3(2.5, 2, 4.5));
            player.snapTo(near.x, near.y, near.z);
            BlockPos table = new BlockPos(2, 1, 2);
            BlockPos at = table.above();
            helper.setBlock(table, Blocks.STONE);
            helper.setBlock(at, ModBlocks.MUG.get().defaultBlockState().setValue(dev.nookworks.decor.TablewareBlock.COUNT, 3));
            var drink = dev.nookworks.decor.TablewareBlock.DRINK;
            var liquid = dev.nookworks.decor.TablewareBlock.Drink.LIQUID;
            var empty = dev.nookworks.decor.TablewareBlock.Drink.EMPTY;
            BlockPos abs = helper.absolutePos(at);
            var mugs = (dev.nookworks.decor.TablewareBlockEntity) level.getBlockEntity(abs);

            useOnVessel(helper, player, at, 1, new ItemStack(ModOil.METHANOL.get()));
            check(helper, helper.getBlockState(at).getValue(drink.get(1)) == liquid && helper.getBlockState(at).getValue(drink.get(0)) == empty
                    && mugs.liquid(1) == methanol && player.getMainHandItem().is(Items.GLASS_BOTTLE),
                    "a bottle of the drink fills the mug clicked, left empty: " + helper.getBlockState(at));
            check(helper, dev.nookworks.decor.TablewareBlock.liquid(level, abs, 1) == methanol
                    && dev.nookworks.decor.TablewareBlock.liquid(level, abs, 0) == null, "and the mug is read as holding it");
            check(helper, mugs.water(1) == dev.nookworks.decor.Vases.of(new ItemStack(ModOil.METHANOL.get())), "a flower in it does as in its bottle: " + mugs.water(1));
            check(helper, dev.nookworks.decor.TablewareDrinks.color(methanol) == BottleLook.liquid(new ItemStack(ModOil.METHANOL.get())),
                    "it shows in its bottle's colour");
            var saved = mugs.saveWithoutMetadata(level.registryAccess());
            check(helper, saved.getString("liquid_1").orElse("").equals("nookworks:methanol") && saved.getString("liquid_0").isEmpty(),
                    "it is saved by name, where it is: " + saved);
            useOnVessel(helper, player, at, 1, new ItemStack(Items.GLASS_BOTTLE));
            check(helper, helper.getBlockState(at).getValue(drink.get(1)) == empty && mugs.liquid(1) == null
                    && player.getMainHandItem().is(ModOil.METHANOL.get()), "a glass bottle takes it back up as its bottle");
            useOnVessel(helper, player, at, 0, new ItemStack(ModOil.METHANOL_BUCKET.get()));
            check(helper, helper.getBlockState(at).getValue(drink.get(0)) == empty && player.getMainHandItem().is(ModOil.METHANOL_BUCKET.get()),
                    "its bucket pours into no mug, as water's does not");
            useOnVessel(helper, player, at, 2, new ItemStack(ModOil.METHANOL.get()));
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            double[] spot = dev.nookworks.decor.TablewareBlock.spots(helper.getBlockState(at))[2];
            player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                    new BlockHitResult(new Vec3(abs.getX() + spot[0] / 16, abs.getY() + 0.15, abs.getZ() + spot[1] / 16), Direction.NORTH, abs, false));
            check(helper, drunk.size() == 1 && drunk.getFirst().endsWith(":methanol") && helper.getBlockState(at).getValue(drink.get(2)) == empty
                    && mugs.liquid(2) == null, "an empty hand drinks it, the sip told, the mug left empty: " + drunk);

            dev.nookworks.decor.TablewareDrinks.unregister(methanol);
            ItemStack vinegar = new ItemStack(ModOil.WOOD_VINEGAR.get());
            useOnVessel(helper, player, at, 2, vinegar);
            check(helper, helper.getBlockState(at).getValue(drink.get(2)) == empty, "a liquid nobody serves is not poured");
            useOnVessel(helper, player, at, 2, new ItemStack(ModOil.METHANOL.get()));
            check(helper, helper.getBlockState(at).getValue(drink.get(2)) == empty, "nor one whose sip was taken away");
        } finally {
            dev.nookworks.decor.TablewareDrinks.unregister(methanol);
        }
        helper.succeed();
    }

    /**
     * A glass taken up with its drink (the drinks add-on, 2026-12-08: 「NWのトレイに乗せたり」): sneaking, an empty hand
     * takes up the glass clicked with what it holds, into the inventory, the last one set down taking its place with its
     * drink; set down again it holds it still; it goes on a Wooden Tray with it; an empty one comes up empty; the last one
     * taken, the block goes. Methanol stands in for the add-on's drink.
     */
    private static void vesselTakenUpWithItsDrink(GameTestHelper helper) {
        var methanol = dev.nookworks.oil.OilFluids.METHANOL.get();
        dev.nookworks.decor.TablewareDrinks.register(methanol, (who, liquid, vessels) -> true);
        try {
            ServerLevel level = helper.getLevel();
            @SuppressWarnings("removal")
            ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
            Vec3 near = helper.absoluteVec(new Vec3(2.5, 2, 4.5));
            player.snapTo(near.x, near.y, near.z);
            BlockPos table = new BlockPos(2, 1, 2);
            BlockPos at = table.above();
            helper.setBlock(table, Blocks.STONE);
            helper.setBlock(at, ModBlocks.WINE_GLASS.get().defaultBlockState().setValue(dev.nookworks.decor.TablewareBlock.COUNT, 3));
            var drink = dev.nookworks.decor.TablewareBlock.DRINK;
            var count = dev.nookworks.decor.TablewareBlock.COUNT;
            var liquid = dev.nookworks.decor.TablewareBlock.Drink.LIQUID;
            var water = dev.nookworks.decor.TablewareBlock.Drink.WATER;
            var empty = dev.nookworks.decor.TablewareBlock.Drink.EMPTY;
            BlockPos abs = helper.absolutePos(at);
            useOnVessel(helper, player, at, 0, PotionContents.createItemStack(Items.POTION, Potions.WATER));
            useOnVessel(helper, player, at, 2, new ItemStack(ModOil.METHANOL.get()));
            player.getInventory().clearContent();
            java.util.function.Function<net.minecraft.world.level.material.Fluid, Integer> carried = fluid -> {
                int n = 0;
                for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
                    var poured = stack.get(ModDataComponents.POURED.get());
                    if (stack.is(ModBlocks.WINE_GLASS.get().asItem())
                            && (fluid == null ? poured == null : poured != null && poured.value() == fluid)) {
                        n += stack.getCount();
                    }
                }
                return n;
            };

            player.setShiftKeyDown(true);
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD)); // as everyone has: it made the click skip the block (r28)
            useOnVessel(helper, player, at, 0, ItemStack.EMPTY);
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            BlockState left = helper.getBlockState(at);
            check(helper, carried.apply(net.minecraft.world.level.material.Fluids.WATER) == 1 && player.getMainHandItem().isEmpty(),
                    "sneaking, an empty hand takes the glass of water up with its water, the hand kept empty: " + player.getInventory().getNonEquipmentItems());
            check(helper, left.getValue(count) == 2 && left.getValue(drink.get(0)) == liquid && left.getValue(drink.get(1)) == empty
                    && dev.nookworks.decor.TablewareBlock.liquid(level, abs, 0) == methanol,
                    "the last one set down takes its place with its drink: " + left);

            player.setShiftKeyDown(false);
            ItemStack glass = ItemStack.EMPTY;
            for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
                if (stack.has(ModDataComponents.POURED.get())) {
                    glass = stack.copy();
                    stack.setCount(0);
                }
            }
            useOnVessel(helper, player, at, 0, glass);
            BlockState back = helper.getBlockState(at);
            check(helper, back.getValue(count) == 3 && back.getValue(drink.get(2)) == water && player.getMainHandItem().isEmpty(),
                    "set down again beside the others, it holds its water still: " + back);

            player.setShiftKeyDown(true);
            useOnVessel(helper, player, at, 0, ItemStack.EMPTY);
            check(helper, carried.apply(methanol) == 1, "the glass of the drink comes up with the drink in it");
            BlockPos trayAt = new BlockPos(4, 2, 2);
            helper.setBlock(trayAt.below(), Blocks.OAK_PLANKS);
            helper.setBlock(trayAt, dev.nookworks.registry.ModKitchen.WOODEN_TRAY.get());
            var tray = helper.getBlockEntity(trayAt, dev.nookworks.cooking.TrayBlockEntity.class);
            ItemStack served = ItemStack.EMPTY;
            for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
                if (stack.has(ModDataComponents.POURED.get())) {
                    served = stack;
                }
            }
            player.setShiftKeyDown(false);
            BlockHitResult onTray = new BlockHitResult(Vec3.atCenterOf(helper.absolutePos(trayAt)), Direction.UP, helper.absolutePos(trayAt), false);
            check(helper, helper.getBlockState(trayAt).useItemOn(served, level, player, InteractionHand.MAIN_HAND, onTray).consumesAction()
                    && tray.items().stream().anyMatch(stack -> stack.is(ModBlocks.WINE_GLASS.get().asItem())
                            && stack.get(ModDataComponents.POURED.get()) != null && stack.get(ModDataComponents.POURED.get()).value() == methanol),
                    "it goes on a Wooden Tray with its drink: " + tray.items());

            player.getInventory().clearContent();
            player.setShiftKeyDown(true);
            BlockState two = helper.getBlockState(at);
            int bare = two.getValue(drink.get(0)) == empty ? 0 : 1;
            useOnVessel(helper, player, at, bare, ItemStack.EMPTY);
            check(helper, carried.apply(null) == 1 && helper.getBlockState(at).getValue(count) == 1,
                    "an empty one comes up empty: " + player.getInventory().getNonEquipmentItems());
            useOnVessel(helper, player, at, 0, ItemStack.EMPTY);
            check(helper, carried.apply(net.minecraft.world.level.material.Fluids.WATER) == 1 && helper.getBlockState(at).isAir(),
                    "the last one taken, the block goes: " + helper.getBlockState(at));
        } finally {
            dev.nookworks.decor.TablewareDrinks.unregister(methanol);
        }
        helper.succeed();
    }

    /**
     * Experience works wonders on what stands in it (the user, 2026-12-01: 経験値入りの瓶に花を挿した時には特殊な効果を):
     * in a bottle of liquid experience or a Bottle o' Enchanting a cut flower keeps as in water; now and then, while
     * nobody looks, it is another flower, its stem as long, and a twig comes back as a cut flower. Water, honey and the
     * rest are as they were. Each bottle's kind is its data map entry's "vase", or goes by what is in it.
     */
    private static void experienceVase(GameTestHelper helper) {
        check(helper, dev.nookworks.decor.Vases.of(new ItemStack(ModItems.LIQUID_EXPERIENCE_BOTTLE.get())) == dev.nookworks.decor.Vases.Water.WONDER
                && dev.nookworks.decor.Vases.of(new ItemStack(Items.EXPERIENCE_BOTTLE)) == dev.nookworks.decor.Vases.Water.WONDER
                && dev.nookworks.decor.Vases.of(PotionContents.createItemStack(Items.POTION, Potions.WATER)) == dev.nookworks.decor.Vases.Water.WATER
                && dev.nookworks.decor.Vases.of(PotionContents.createItemStack(Items.POTION, Potions.HEALING)) == dev.nookworks.decor.Vases.Water.SPOILS
                && dev.nookworks.decor.Vases.of(new ItemStack(Items.GLASS_BOTTLE)) == dev.nookworks.decor.Vases.Water.DRY
                && dev.nookworks.decor.Vases.of(new ItemStack(Items.HONEY_BOTTLE)) == dev.nookworks.decor.Vases.Water.SPOILS
                && dev.nookworks.decor.Vases.of(new ItemStack(dev.nookworks.registry.ModOil.WOOD_VINEGAR.get())) == dev.nookworks.decor.Vases.Water.SPOILS,
                "experience works wonders, water keeps, an empty bottle is dry, the rest spoil");

        ServerLevel level = helper.getLevel();
        @SuppressWarnings("removal")
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(2.5, 2, 4.5));
        player.snapTo(near.x, near.y, near.z);
        player.setYRot(180.0F);
        BlockPos table = new BlockPos(2, 1, 2);
        BlockPos at = table.above();
        helper.setBlock(table, Blocks.STONE);
        player.setShiftKeyDown(true);
        use(helper, player, table, Direction.UP, new ItemStack(ModItems.LIQUID_EXPERIENCE_BOTTLE.get()));
        use(helper, player, table, Direction.UP, PotionContents.createItemStack(Items.POTION, Potions.WATER));
        use(helper, player, table, Direction.UP, new ItemStack(Items.EXPERIENCE_BOTTLE));
        use(helper, player, table, Direction.UP, new ItemStack(Items.HONEY_BOTTLE));
        player.setShiftKeyDown(false);
        var bottles = (PlacedBottlesBlockEntity) level.getBlockEntity(helper.absolutePos(at));
        check(helper, bottles != null && bottles.count() == 4, "four bottles set down");

        ItemStack poppy = CutFlowers.of(Items.POPPY);
        poppy.set(ModDataComponents.STEM_CUT.get(), 1);
        useOnBottle(helper, player, at, 0, poppy);
        useOnBottle(helper, player, at, 1, CutFlowers.of(Items.ALLIUM));
        ItemStack twig = new ItemStack(ModItems.DEAD_TWIG.get());
        twig.set(ModDataComponents.STEM_CUT.get(), 2);
        useOnBottle(helper, player, at, 2, twig);
        useOnBottle(helper, player, at, 3, CutFlowers.of(Items.CORNFLOWER));
        check(helper, cutOf(bottles.flower(0), Items.POPPY) && bottles.flower(2).is(ModItems.DEAD_TWIG.get())
                && bottles.flower(3).is(ModItems.DEAD_TWIG.get()),
                "in experience a cut flower stands as it is, in honey it is a twig at once: " + bottles.flower(0) + " / " + bottles.flower(3));
        float turned = bottles.turn(0);
        BlockState state = helper.getBlockState(at);
        check(helper, state.isRandomlyTicking() && !ModBlocks.PLACED_BOTTLES.get().defaultBlockState().isRandomlyTicking(),
                "bottles with a flower in something tick now and then; bottles alone do not");

        var random = net.minecraft.util.RandomSource.create(7);
        check(helper, !bottles.wonder(random, 1, () -> false) && cutOf(bottles.flower(0), Items.POPPY)
                && bottles.flower(2).is(ModItems.DEAD_TWIG.get()), "while someone looks, nothing changes");
        check(helper, bottles.wonder(random, 1, () -> true), "unseen, it does");
        ItemStack changed = bottles.flower(0);
        check(helper, changed.is(ModItems.CUT_FLOWER.get()) && CutFlowers.flowerOf(changed) != null
                && CutFlowers.flowerOf(changed) != Items.POPPY && CutFlowers.stemCut(changed) == 1 && bottles.turn(0) == turned,
                "the poppy is another flower, its stem as short, turned as it was: " + changed);
        ItemStack revived = bottles.flower(2);
        check(helper, revived.is(ModItems.CUT_FLOWER.get()) && CutFlowers.flowerOf(revived) != null && CutFlowers.stemCut(revived) == 2,
                "the twig is a cut flower again, as short: " + revived);
        check(helper, cutOf(bottles.flower(1), Items.ALLIUM) && bottles.flower(3).is(ModItems.DEAD_TWIG.get()),
                "in water and honey nothing changes");
        java.util.Set<net.minecraft.world.item.Item> seen = new java.util.HashSet<>();
        for (int i = 0; i < 40; i++) {
            bottles.wonder(random, 1, () -> true);
            seen.add(CutFlowers.flowerOf(bottles.flower(0)));
            check(helper, bottles.flower(0).is(ModItems.CUT_FLOWER.get()) && CutFlowers.stemCut(bottles.flower(0)) == 1,
                    "it stays a cut flower, as short");
        }
        check(helper, seen.size() >= 10, "and it is any of the flowers there are: " + seen.size());
        check(helper, !bottles.vases().withered(0, level.getGameTime() + 10L * dev.nookworks.decor.Vases.LIFE, bottles.water(0)),
                "in experience it keeps");
        player.getInventory().clearContent();
        useOnBottle(helper, player, at, 0, ItemStack.EMPTY);
        ItemStack out = ItemStack.EMPTY;
        for (int slot = 0; slot < player.getInventory().getContainerSize() && out.isEmpty(); slot++) {
            if (player.getInventory().getItem(slot).is(ModItems.CUT_FLOWER.get())) {
                out = player.getInventory().getItem(slot);
            }
        }
        check(helper, out.is(ModItems.CUT_FLOWER.get()) && !out.has(ModDataComponents.FRESHNESS.get()), "taken out, it is fresh: " + out);
        helper.succeed();
    }

    /**
     * Bottles of experience give light as a torch does (the user, 2026-12-01: 「経験値入りの瓶やエンチャント瓶を置いたときに、
     * めちゃくちゃ光るように…松明と同じくらい」): set down, a Bottle o' Enchanting or a bottle of Liquid Experience lights the
     * block at 14 while it stands there, a bottle of water not at all, and taken up its light goes; one set down before
     * bottles gave light is lit once loaded; hung on a rope, one lights the air it hangs in.
     */
    private static void experienceLight(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        @SuppressWarnings("removal")
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(2.5, 2, 4.5));
        player.snapTo(near.x, near.y, near.z);
        player.setYRot(180.0F);
        BlockPos table = new BlockPos(2, 1, 2);
        BlockPos at = table.above();
        helper.setBlock(table, Blocks.STONE);
        player.setShiftKeyDown(true);
        use(helper, player, table, Direction.UP, PotionContents.createItemStack(Items.POTION, Potions.WATER));
        check(helper, helper.getBlockState(at).is(ModBlocks.PLACED_BOTTLES.get()) && helper.getBlockState(at).getLightEmission() == 0,
                "a bottle of water set down gives no light");
        use(helper, player, table, Direction.UP, new ItemStack(Items.EXPERIENCE_BOTTLE));
        check(helper, BottleLook.LIGHT == 14 && helper.getBlockState(at).getLightEmission() == BottleLook.LIGHT,
                "a Bottle o' Enchanting set down beside it lights the block as a torch: " + helper.getBlockState(at).getLightEmission());
        player.setShiftKeyDown(false);
        player.getInventory().clearContent();
        useOnBottle(helper, player, at, 1, ItemStack.EMPTY);
        check(helper, helper.getBlockState(at).getValue(PlacedBottlesBlock.BOTTLES) == 1 && helper.getBlockState(at).getLightEmission() == 0,
                "taken up, its light goes with it");
        player.setShiftKeyDown(true);
        use(helper, player, table, Direction.UP, new ItemStack(ModItems.LIQUID_EXPERIENCE_BOTTLE.get()));
        player.setShiftKeyDown(false);
        check(helper, helper.getBlockState(at).getLightEmission() == BottleLook.LIGHT, "a bottle of Liquid Experience lights it too");

        // set down before bottles gave light: unlit in its save, lit once loaded
        BlockPos old = new BlockPos(5, 2, 2);
        helper.setBlock(old.below(), Blocks.STONE);
        helper.setBlock(old, ModBlocks.PLACED_BOTTLES.get());
        var oldBottles = (PlacedBottlesBlockEntity) level.getBlockEntity(helper.absolutePos(old));
        check(helper, oldBottles != null && oldBottles.add(new ItemStack(Items.EXPERIENCE_BOTTLE)), "an old stand of one bottle");
        check(helper, helper.getBlockState(old).getLightEmission() == 0, "its state as saved, unlit");
        oldBottles.onLoad();

        // hung on a rope let down from a ceiling - inside the arena (7 wide): at x 8 it hung in the gap beside it, now
        // and then in a chunk no arena kept ticking, where a hung thing never ticks and so lit nothing (2026-12-10)
        ServerPlayer roper = RopeTests.player(helper, 16);
        BlockPos end = new BlockPos(5, 4, 5);
        helper.setBlock(end.above(), Blocks.STONE);
        helper.setBlock(end, ModBlocks.THIN_ROPE.get());
        check(helper, dev.nookworks.rope.RopeHanging.underRope(level, roper, helper.absolutePos(end), new ItemStack(Items.EXPERIENCE_BOTTLE))
                == net.minecraft.world.InteractionResult.SUCCESS, "a Bottle o' Enchanting hangs on the rope's end");
        var hung = level.getEntitiesOfClass(dev.nookworks.rope.HungItemEntity.class,
                new net.minecraft.world.phys.AABB(helper.absolutePos(end)).inflate(1.5), e -> e.item().is(Items.EXPERIENCE_BOTTLE));
        check(helper, hung.size() == 1 && hung.get(0).glow() == BottleLook.LIGHT, "hung, it glows as set down: " + hung);
        helper.runAfterDelay(25, () -> {
            check(helper, helper.getBlockState(old).getLightEmission() == BottleLook.LIGHT, "the old stand lit once loaded");
            BlockPos lit = hung.get(0).litAt();
            check(helper, lit != null && level.getBlockState(lit).is(dev.nookworks.registry.ModRope.HUNG_LIGHT.get())
                    && level.getBlockState(lit).getValue(net.minecraft.world.level.block.LightBlock.LEVEL) == BottleLook.LIGHT,
                    "and lights the air it hangs in: " + lit + " (ticked " + hung.get(0).tickCount + ", its chunk ticking "
                    + level.isPositionEntityTicking(hung.get(0).blockPosition()) + ")");
            check(helper, level.getBrightness(LightLayer.BLOCK, helper.absolutePos(at)) >= BottleLook.LIGHT - 1,
                    "the world is lit round the set-down bottle: " + level.getBrightness(LightLayer.BLOCK, helper.absolutePos(at)));
            level.getServer().getPlayerList().remove(roper);
            helper.succeed();
        });
    }

    /**
     * The Gas Lamp (the user, 2026-12-01: 「ガスランプもいいよね。でも消えちゃうのは使いにくいな」 - 「試作作ってみて」 - an
     * antique table lamp, 「なんかこういう感じのアンティークな奴を想像してた」): used on a block's top it stands there, lit, at a
     * lantern's 15, its knob toward whoever set it; used on a side with nothing under it, it is not set. A click with
     * anything in hand turns it off and on; a redstone signal coming lights it, going puts it out. Nothing puts it out by
     * itself - it takes no random ticks and is still lit later. What it stands on taken away, it drops.
     */
    private static void gasLamp(GameTestHelper helper) {
        @SuppressWarnings("removal")
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(5.5, 2, 6.5));
        player.snapTo(near.x, near.y, near.z);
        player.setYRot(180.0F);
        net.minecraft.world.level.block.Block lamp = ModBlocks.GAS_LAMP.get();
        var LIT = dev.nookworks.block.GasLampBlock.LIT;

        BlockPos floor = new BlockPos(2, 1, 2);
        helper.setBlock(floor, Blocks.STONE);
        use(helper, player, floor, Direction.UP, new ItemStack(ModItems.GAS_LAMP.get()));
        BlockPos standing = floor.above();
        BlockState stood = helper.getBlockState(standing);
        check(helper, stood.is(lamp) && stood.getLightEmission() == 15
                && stood.getValue(dev.nookworks.block.GasLampBlock.FACING) == player.getDirection().getOpposite(),
                "used on a top, it stands there lit, at a lantern's light, its knob toward the player: " + stood);

        BlockPos wall = new BlockPos(5, 3, 2);
        helper.setBlock(wall, Blocks.STONE);
        use(helper, player, wall, Direction.SOUTH, new ItemStack(ModItems.GAS_LAMP.get()));
        check(helper, !helper.getBlockState(wall.south()).is(lamp), "on a side with nothing under it, it is not set");

        use(helper, player, standing, Direction.UP, ItemStack.EMPTY);
        check(helper, !helper.getBlockState(standing).getValue(LIT) && helper.getBlockState(standing).getLightEmission() == 0,
                "a click turns its gas off: no light");
        use(helper, player, standing, Direction.UP, new ItemStack(Items.STICK));
        check(helper, helper.getBlockState(standing).getLightEmission() == 15, "a click with anything in hand turns it on again");
        use(helper, player, standing, Direction.UP, ItemStack.EMPTY);
        helper.setBlock(standing.east(), Blocks.REDSTONE_BLOCK);
        check(helper, helper.getBlockState(standing).getValue(LIT), "a signal coming lights it");
        helper.setBlock(standing.east(), Blocks.AIR);
        check(helper, !helper.getBlockState(standing).getValue(LIT), "the signal gone puts it out");
        use(helper, player, standing, Direction.UP, ItemStack.EMPTY);
        check(helper, !stood.isRandomlyTicking(), "nothing runs down in it");

        BlockPos other = new BlockPos(1, 1, 5); // inside the arena (7 by 7): x 8 was in the gap beside it
        helper.setBlock(other, Blocks.STONE);
        use(helper, player, other, Direction.UP, new ItemStack(ModItems.GAS_LAMP.get()));
        check(helper, helper.getBlockState(other.above()).is(lamp), "a second lamp set down");
        helper.setBlock(other, Blocks.AIR);
        check(helper, !helper.getBlockState(other.above()).is(lamp), "what it stands on taken away, it comes off");
        helper.runAfterDelay(60, () -> {
            check(helper, helper.getBlockState(standing).getLightEmission() == 15, "and later, still lit");
            helper.succeed();
        });
    }

    /** Whether a cut is kept for the flower at {@code pos} (absolute). */
    private static boolean kept(ServerLevel level, BlockPos pos) {
        var chunk = level.getChunkAt(pos);
        return chunk.hasData(CutFlowers.CUT) && chunk.getData(CutFlowers.CUT).containsKey(pos.asLong());
    }

    /**
     * The r26 review's faults with cut flowers: a tall flower cut from drops nothing broken by its top half first (by a
     * player at eye level), nor in an explosion; one broken in creative, and leaves broken, are forgotten; a sprig cut
     * from leaves comes out of the face cut at; a top half alone is cut by itself, not the block under it; a cut keeps
     * what had grown toward the next one.
     */
    private static void cutFlowerBreaks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        @SuppressWarnings("removal")
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(3.5, 2, 5.5));
        player.snapTo(near.x, near.y, near.z);
        for (int x = 0; x < 7; x++) {
            helper.setBlock(new BlockPos(x, 1, 2), Blocks.GRASS_BLOCK);
        }
        ItemStack fine = new ItemStack(ModItems.WOOL_SHEARS.get());
        BlockState lower = Blocks.ROSE_BUSH.defaultBlockState().setValue(net.minecraft.world.level.block.DoublePlantBlock.HALF, DoubleBlockHalf.LOWER);
        BlockState upper = lower.setValue(net.minecraft.world.level.block.DoublePlantBlock.HALF, DoubleBlockHalf.UPPER);

        BlockPos rose = new BlockPos(0, 2, 2);
        helper.setBlock(rose, lower);
        helper.setBlock(rose.above(), upper);
        use(helper, player, rose.above(), Direction.SOUTH, fine);
        helper.getEntities(EntityTypes.ITEM, rose, 3).forEach(ItemEntity::discard);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.gameMode.destroyBlock(helper.absolutePos(rose.above()));
        check(helper, helper.getBlockState(rose).isAir()
                && helper.getEntities(EntityTypes.ITEM, rose, 3).stream().noneMatch(e -> e.getItem().is(Items.ROSE_BUSH))
                && !kept(level, helper.absolutePos(rose)), "a cut rose bush broken by its top half drops nothing, and is forgotten");

        BlockPos lone = new BlockPos(2, 2, 2);
        helper.setBlock(lone, upper);
        use(helper, player, lone, Direction.SOUTH, fine);
        check(helper, cutsDropped(helper, lone, Items.ROSE_BUSH) == 1 && helper.getBlockState(lone.below()).is(Blocks.GRASS_BLOCK)
                && helper.getEntities(EntityTypes.ITEM, lone, 3).stream().noneMatch(e -> cutOf(e.getItem(), Items.GRASS_BLOCK)),
                "a top half alone is cut by itself; the grass under it stays");
        helper.getEntities(EntityTypes.ITEM, lone, 3).forEach(ItemEntity::discard);

        BlockPos leaf = new BlockPos(1, 2, 0);
        helper.setBlock(leaf, Blocks.CHERRY_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
        use(helper, player, leaf, Direction.SOUTH, fine);
        BlockPos leafAt = helper.absolutePos(leaf);
        check(helper, kept(level, leafAt) && helper.getEntities(EntityTypes.ITEM, leaf, 3).stream()
                        .anyMatch(e -> cutOf(e.getItem(), Items.CHERRY_LEAVES) && e.getZ() > leafAt.getZ() + 1.0),
                "a sprig cut from the leaves' south face comes out of it, not inside them");
        helper.getEntities(EntityTypes.ITEM, leaf, 3).forEach(ItemEntity::discard);
        player.gameMode.destroyBlock(leafAt);
        check(helper, !kept(level, leafAt), "leaves broken, what was cut of them goes too");

        BlockPos orchid = new BlockPos(3, 2, 2);
        helper.setBlock(orchid, Blocks.BLUE_ORCHID);
        use(helper, player, orchid, Direction.UP, fine);
        helper.getEntities(EntityTypes.ITEM, orchid, 2).forEach(ItemEntity::discard);
        player.setGameMode(GameType.CREATIVE);
        player.gameMode.destroyBlock(helper.absolutePos(orchid));
        player.setGameMode(GameType.SURVIVAL);
        check(helper, helper.getBlockState(orchid).isAir() && !kept(level, helper.absolutePos(orchid)), "broken in creative, it is forgotten");

        BlockPos lilac = new BlockPos(4, 2, 2);
        BlockState lilacLower = Blocks.LILAC.defaultBlockState().setValue(net.minecraft.world.level.block.DoublePlantBlock.HALF, DoubleBlockHalf.LOWER);
        helper.setBlock(lilac, lilacLower);
        helper.setBlock(lilac.above(), lilacLower.setValue(net.minecraft.world.level.block.DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
        BlockPos lilacAt = helper.absolutePos(lilac);
        long now = level.getGameTime();
        CutFlowers.keep(level, lilacAt, new CutFlowers.Cut(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(Blocks.LILAC), 2, now - 11000));
        use(helper, player, lilac, Direction.SOUTH, fine);
        CutFlowers.Cut after = level.getChunkAt(lilacAt).getData(CutFlowers.CUT).get(lilacAt.asLong());
        check(helper, after != null && after.left() == 1 && after.at() == now - 11000,
                "a cut keeps what had grown toward the next: " + after);
        helper.getEntities(EntityTypes.ITEM, lilac, 3).forEach(ItemEntity::discard);

        BlockPos blast = new BlockPos(6, 2, 2);
        helper.setBlock(blast, Blocks.BLUE_ORCHID);
        use(helper, player, blast, Direction.UP, fine);
        helper.getEntities(EntityTypes.ITEM, blast, 2).forEach(ItemEntity::discard);
        BlockPos blastAt = helper.absolutePos(blast);
        level.explode(null, blastAt.getX() + 0.5, blastAt.getY() + 0.5, blastAt.getZ() + 0.5, 1.0F, net.minecraft.world.level.Level.ExplosionInteraction.BLOCK);
        check(helper, helper.getBlockState(blast).isAir()
                && helper.getEntities(EntityTypes.ITEM, blast, 3).stream().noneMatch(e -> e.getItem().is(Items.BLUE_ORCHID))
                && !kept(level, blastAt), "in an explosion a cut orchid drops nothing, and is forgotten");
        helper.succeed();
    }

    /**
     * What stands in experience changes only while nobody could be looking at it: a player near it, facing it, with
     * nothing solid between, sees it; one with their back to it, or behind a wall, or far off, does not.
     */
    private static void vaseSeen(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos table = new BlockPos(2, 1, 2);
        BlockPos at = table.above();
        helper.setBlock(table, Blocks.STONE);
        helper.setBlock(at, ModBlocks.PLACED_BOTTLES.get());
        BlockPos vase = helper.absolutePos(at);
        @SuppressWarnings("removal")
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(2.5, 2, 6.5));
        player.snapTo(near.x, near.y, near.z, 180.0F, 10.0F); // south of it, looking north at it
        check(helper, dev.nookworks.decor.Vases.seenBy(player, level, vase), "facing it, a player sees it");
        player.snapTo(near.x, near.y, near.z, 0.0F, 10.0F);
        check(helper, !dev.nookworks.decor.Vases.seenBy(player, level, vase), "with their back to it, not");
        player.snapTo(near.x, near.y, near.z, 90.0F, 0.0F);
        check(helper, dev.nookworks.decor.Vases.seenBy(player, level, vase), "looking to the side it is in sight still (a camera behind them would see it)");
        player.snapTo(near.x, near.y, near.z, 180.0F, 10.0F);
        for (int x = 0; x <= 4; x++) {
            for (int y = 1; y <= 4; y++) {
                helper.setBlock(new BlockPos(x, y, 4), Blocks.STONE);
            }
        }
        check(helper, !dev.nookworks.decor.Vases.seenBy(player, level, vase), "behind a wall, not");
        for (int x = 0; x <= 4; x++) {
            for (int y = 1; y <= 4; y++) {
                helper.setBlock(new BlockPos(x, y, 4), Blocks.GLASS);
            }
        }
        check(helper, dev.nookworks.decor.Vases.seenBy(player, level, vase), "through glass, it is seen");
        Vec3 far = Vec3.atCenterOf(vase).add(0, 0.5, dev.nookworks.decor.Vases.SIGHT + 10);
        player.snapTo(far.x, far.y, far.z, 180.0F, 0.0F);
        check(helper, !dev.nookworks.decor.Vases.seenBy(player, level, vase), "too far off, not");
        helper.succeed();
    }

    /**
     * The flowers in a set of bottles stand as an arrangement (the second review, 2026-12-01: the back two hid behind the
     * front two): seen from the side they were put in from, the ones behind stand taller, and lean in between the ones in
     * front and away; the ones in front lean out. From a corner the far one stands tallest, the two beside it a step
     * lower. A flower alone, or beside the others, stands as it is, its lean its own.
     */
    private static void budVaseArrangement(GameTestHelper helper) {
        boolean[] four = {true, true, true, true};
        float[] south = {0, 0, 0, 0}; // each turned to face a player to the south
        int[] rises = new int[4];
        for (int place = 0; place < 4; place++) {
            rises[place] = VaseFlowers.rise(place, four, south);
        }
        check(helper, rises[0] == 2 && rises[1] == 2 && rises[2] == 0 && rises[3] == 0,
                "from the south, the two at the back stand two steps taller: " + java.util.Arrays.toString(rises));
        float[] backLeft = VaseFlowers.lean(0, four, south);
        float[] frontLeft = VaseFlowers.lean(2, four, south);
        check(helper, backLeft != null && backLeft[1] == VaseFlowers.BACK_LEAN && Math.sin(Math.toRadians(backLeft[0])) > 0.5
                        && Math.cos(Math.toRadians(backLeft[0])) < 0,
                "the back left one leans in (east) and away (north): " + java.util.Arrays.toString(backLeft));
        check(helper, frontLeft != null && frontLeft[1] == VaseFlowers.FRONT_LEAN && Math.sin(Math.toRadians(frontLeft[0])) < -0.5
                        && Math.cos(Math.toRadians(frontLeft[0])) > 0,
                "the front left one leans out (west) and toward (south): " + java.util.Arrays.toString(frontLeft));
        float[] corner = {315, 315, 315, 315}; // put in from the south-east
        int far = VaseFlowers.rise(0, four, corner);
        int beside = VaseFlowers.rise(1, four, corner);
        int near = VaseFlowers.rise(3, four, corner);
        check(helper, far == 2 && beside == 1 && near == 0, "from a corner: " + far + ", " + beside + ", " + near);
        boolean[] alone = {true, false, false, false};
        boolean[] pair = {true, true, false, false};
        check(helper, VaseFlowers.rise(0, alone, south) == 0 && VaseFlowers.lean(0, alone, south) == null,
                "a flower alone stands as it is");
        check(helper, VaseFlowers.rise(0, pair, south) == 0 && VaseFlowers.rise(1, pair, south) == 0
                && VaseFlowers.lean(1, pair, south) == null, "two side by side stand as they are");
        check(helper, VaseFlowers.height(2, 2) == VaseFlowers.WHOLE && VaseFlowers.height(0, 2) == 0
                && VaseFlowers.height(2, 0) == VaseFlowers.HEIGHTS.size() - 1, "a cut and a rise make up the height");
        helper.succeed();
    }

    /**
     * A sneaking empty hand puts a lantern out - hanging, it stays hanging - and the unlit one gives no light; flint and
     * steel lights it again (a use of its durability), a fire charge too (spent). Without sneaking nothing happens, and
     * an unlit lantern broken gives itself.
     */
    private static void lanternOutAndLit(GameTestHelper helper) {
        BlockPos ceiling = new BlockPos(1, 4, 1);
        BlockPos hanging = ceiling.below();
        BlockPos floor = new BlockPos(3, 1, 1);
        BlockPos standing = floor.above();
        helper.setBlock(ceiling, Blocks.STONE);
        helper.setBlock(floor, Blocks.STONE);
        helper.setBlock(hanging, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        helper.setBlock(standing, Blocks.SOUL_LANTERN.defaultBlockState());
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(2.5, 2, 3.5));
        player.snapTo(near.x, near.y, near.z);

        use(helper, player, hanging, Direction.NORTH, ItemStack.EMPTY);
        check(helper, helper.getBlockState(hanging).is(Blocks.LANTERN), "without sneaking it stays lit");
        player.setShiftKeyDown(true);
        use(helper, player, hanging, Direction.NORTH, ItemStack.EMPTY);
        use(helper, player, standing, Direction.NORTH, ItemStack.EMPTY);
        BlockState out = helper.getBlockState(hanging);
        check(helper, out.is(ModBlocks.UNLIT_LANTERN.get()) && out.getValue(LanternBlock.HANGING), "it goes out, still hanging: " + out);
        check(helper, helper.getBlockState(standing).is(ModBlocks.UNLIT_SOUL_LANTERN.get())
                && !helper.getBlockState(standing).getValue(LanternBlock.HANGING), "the soul lantern too, standing");
        check(helper, out.getLightEmission() == 0 && helper.getBlockState(standing).getLightEmission() == 0, "no light");
        // the world's light is worked out after the tick, and a lantern in a test beside this one may light the spot a
        // little: a few ticks on, it no longer has a lantern's own full light (r15 fix check: seen still lit at times)
        helper.runAfterDelay(5, () -> {
            int light = helper.getLevel().getBrightness(LightLayer.BLOCK, helper.absolutePos(hanging));
            check(helper, light < Blocks.LANTERN.defaultBlockState().getLightEmission(), "the light is gone from the world too: " + light);

            player.setShiftKeyDown(false);
            ItemStack flint = new ItemStack(Items.FLINT_AND_STEEL);
            use(helper, player, hanging, Direction.NORTH, flint);
            check(helper, helper.getBlockState(hanging).is(Blocks.LANTERN) && helper.getBlockState(hanging).getValue(LanternBlock.HANGING),
                    "flint and steel lights it again, hanging");
            check(helper, flint.getDamageValue() == 1, "a use of the flint and steel: " + flint.getDamageValue());
            ItemStack charges = new ItemStack(Items.FIRE_CHARGE, 2);
            use(helper, player, standing, Direction.NORTH, charges);
            check(helper, helper.getBlockState(standing).is(Blocks.SOUL_LANTERN) && charges.getCount() == 1, "a fire charge lights it, spent");

            BlockState unlit = ModBlocks.UNLIT_LANTERN.get().defaultBlockState();
            check(helper, Block.getDrops(unlit, helper.getLevel(), helper.absolutePos(standing), null, null, ItemStack.EMPTY).stream()
                    .anyMatch(s -> s.is(ModItems.UNLIT_LANTERN.get())), "broken, it gives itself");
            helper.succeed();
        });
    }

    /**
     * Each of the eight copper lanterns goes out into its own unlit one - its weathering and its wax kept, hanging kept -
     * and lights again into the same lit one. Out, it weathers as a lit one does (the next stage, through to oxidized; a
     * waxed one not at all), a honeycomb waxes it and an axe scrapes the wax and then the weathering off.
     */
    private static void copperLanternOut(GameTestHelper helper) {
        check(helper, ModBlocks.UNLIT_COPPER_LANTERNS.size() == 8, "eight: " + ModBlocks.UNLIT_COPPER_LANTERNS.keySet());
        ModBlocks.UNLIT_COPPER_LANTERNS.forEach((lit, out) -> {
            Block vanilla = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(lit));
            check(helper, Lanterns.unlit(vanilla) == out.get() && Lanterns.lit(out.get()) == vanilla, "paired: " + lit);
        });
        Block plain = unlitCopper("copper_lantern");
        Block exposed = unlitCopper("exposed_copper_lantern");
        Block weathered = unlitCopper("weathered_copper_lantern");
        Block oxidized = unlitCopper("oxidized_copper_lantern");
        check(helper, WeatheringCopper.getNext(plain).orElse(null) == exposed && WeatheringCopper.getNext(exposed).orElse(null) == weathered
                && WeatheringCopper.getNext(weathered).orElse(null) == oxidized && WeatheringCopper.getNext(oxidized).isEmpty(),
                "out, it weathers stage by stage");
        check(helper, weathered.defaultBlockState().isRandomlyTicking() && !oxidized.defaultBlockState().isRandomlyTicking()
                && !unlitCopper("waxed_copper_lantern").defaultBlockState().isRandomlyTicking(), "until oxidized; waxed, not at all");
        check(helper, WeatheringCopper.getFirst(oxidized) == plain, "lightning takes it back to bare copper");

        BlockPos ceiling = new BlockPos(1, 4, 1);
        BlockPos hanging = ceiling.below();
        BlockPos floor = new BlockPos(3, 1, 1);
        BlockPos standing = floor.above();
        helper.setBlock(ceiling, Blocks.STONE);
        helper.setBlock(floor, Blocks.STONE);
        helper.setBlock(hanging, Blocks.COPPER_LANTERN.waxed().exposed().defaultBlockState().setValue(LanternBlock.HANGING, true));
        helper.setBlock(standing, Blocks.COPPER_LANTERN.weathering().weathered().defaultBlockState());
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(2.5, 2, 3.5));
        player.snapTo(near.x, near.y, near.z);
        player.setShiftKeyDown(true);
        use(helper, player, hanging, Direction.NORTH, ItemStack.EMPTY);
        use(helper, player, standing, Direction.NORTH, ItemStack.EMPTY);
        player.setShiftKeyDown(false);
        BlockState out = helper.getBlockState(hanging);
        check(helper, out.is(unlitCopper("waxed_exposed_copper_lantern")) && out.getValue(LanternBlock.HANGING) && out.getLightEmission() == 0,
                "a waxed exposed one goes out waxed and exposed, still hanging: " + out);
        check(helper, helper.getBlockState(standing).is(weathered), "a weathered one weathered");

        ItemStack honeycomb = new ItemStack(Items.HONEYCOMB, 2);
        use(helper, player, standing, Direction.NORTH, honeycomb);
        check(helper, helper.getBlockState(standing).is(unlitCopper("waxed_weathered_copper_lantern")) && honeycomb.getCount() == 1,
                "a honeycomb waxes it: " + helper.getBlockState(standing));
        ItemStack axe = new ItemStack(Items.IRON_AXE);
        use(helper, player, standing, Direction.NORTH, axe);
        check(helper, helper.getBlockState(standing).is(weathered), "an axe scrapes the wax off: " + helper.getBlockState(standing));
        use(helper, player, standing, Direction.NORTH, axe);
        check(helper, helper.getBlockState(standing).is(exposed), "and then the weathering: " + helper.getBlockState(standing));
        // a hanging one keeps hanging through the axe (NeoForge's own transform set the default state: it fell, 2026-10-18)
        BlockPos ceiling2 = new BlockPos(5, 4, 1);
        helper.setBlock(ceiling2, Blocks.STONE);
        helper.setBlock(ceiling2.below(), unlitCopper("waxed_exposed_copper_lantern").defaultBlockState().setValue(LanternBlock.HANGING, true));
        use(helper, player, ceiling2.below(), Direction.NORTH, axe);
        BlockState unwaxed = helper.getBlockState(ceiling2.below());
        check(helper, unwaxed.is(exposed) && unwaxed.getValue(LanternBlock.HANGING), "a hanging one has its wax off, still hanging: " + unwaxed);
        use(helper, player, ceiling2.below(), Direction.NORTH, axe);
        BlockState scraped = helper.getBlockState(ceiling2.below());
        check(helper, scraped.is(plain) && scraped.getValue(LanternBlock.HANGING), "and is scraped back, still hanging: " + scraped);

        use(helper, player, hanging, Direction.NORTH, new ItemStack(Items.FLINT_AND_STEEL));
        BlockState lit = helper.getBlockState(hanging);
        check(helper, lit.is(Blocks.COPPER_LANTERN.waxed().exposed()) && lit.getValue(LanternBlock.HANGING) && lit.getLightEmission() == 15,
                "lit again, the same waxed exposed lantern: " + lit);
        check(helper, Block.getDrops(out, helper.getLevel(), helper.absolutePos(hanging), null, null, ItemStack.EMPTY).stream()
                .anyMatch(s -> s.is(out.getBlock().asItem())), "broken, an unlit one gives itself");
        helper.succeed();
    }

    private static Block unlitCopper(String lit) {
        return ModBlocks.UNLIT_COPPER_LANTERNS.get(lit).get();
    }

    /**
     * Sneaking, books are laid on a block's top, three in a pile, each keeping itself (an enchanted book its enchantment,
     * a written book its title), the cover shown by kind; a fourth is not taken, nor anything not a book. An empty hand
     * takes the top one back; broken, the pile drops what is left; its support gone, it goes.
     */
    private static void booksLaidDown(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos desk = new BlockPos(1, 1, 1);
        BlockPos at = desk.above();
        helper.setBlock(desk, Blocks.STONE);
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(1.5, 2, 3.5));
        player.snapTo(near.x, near.y, near.z);
        var block = ModBlocks.PLACED_BOOKS.get();

        use(helper, player, desk, Direction.UP, new ItemStack(Items.BOOK));
        check(helper, helper.getBlockState(at).isAir(), "not without sneaking");
        player.setShiftKeyDown(true);
        ItemStack books = new ItemStack(Items.BOOK, 3);
        use(helper, player, desk, Direction.UP, books);
        check(helper, helper.getBlockState(at).is(block) && books.getCount() == 2, "laid on top");

        ItemStack enchanted = new ItemStack(Items.ENCHANTED_BOOK);
        var sharpness = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS);
        var stored = new net.minecraft.world.item.enchantment.ItemEnchantments.Mutable(net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
        stored.set(sharpness, 3);
        enchanted.set(DataComponents.STORED_ENCHANTMENTS, stored.toImmutable());
        ItemStack written = new ItemStack(Items.WRITTEN_BOOK);
        written.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Field notes"));
        use(helper, player, at, Direction.NORTH, enchanted);
        use(helper, player, desk, Direction.UP, written);
        BlockState four = helper.getBlockState(at);
        check(helper, four.getValue(PlacedBooksBlock.BOOKS) == PlacedBooksBlock.MAX && enchanted.isEmpty() && written.isEmpty(),
                "three in a pile: " + four);
        var pile = (PlacedBooksBlockEntity) level.getBlockEntity(helper.absolutePos(at));
        check(helper, PlacedBooksBlock.Kind.of(pile.book(0)) == PlacedBooksBlock.Kind.PLAIN
                && PlacedBooksBlock.Kind.of(pile.book(1)) == PlacedBooksBlock.Kind.ENCHANTED
                && PlacedBooksBlock.Kind.of(pile.book(2)) == PlacedBooksBlock.Kind.WRITTEN
                && PlacedBooksBlock.Kind.of(new ItemStack(Items.WRITABLE_BOOK)) == PlacedBooksBlock.Kind.WRITABLE, "each cover shows what it is");
        for (int i = 0; i < PlacedBooksBlock.MAX; i++) {
            check(helper, Math.abs(pile.dx(i)) <= PlacedBooksBlockEntity.REACH && Math.abs(pile.dz(i)) <= PlacedBooksBlockEntity.REACH
                    && pile.dx(i) * 2 == Math.round(pile.dx(i) * 2), "each lies within reach of the middle, on half pixels: " + pile.dx(i));
        }
        use(helper, player, desk, Direction.UP, books);
        check(helper, books.getCount() == 2, "no fourth");
        check(helper, PlacedBooksBlock.placeFor(level, helper.absolutePos(desk), Direction.UP, new ItemStack(Items.PAPER)) == null,
                "only books");

        check(helper, pile.book(1).get(DataComponents.STORED_ENCHANTMENTS).getLevel(sharpness) == 3, "the enchanted book keeps its enchantment");
        check(helper, pile.book(2).getHoverName().getString().equals("Field notes"), "the written one its name");
        check(helper, four.getCloneItemStack(level, helper.absolutePos(at), true).is(Items.WRITTEN_BOOK), "the pick key gives the top one");

        player.setShiftKeyDown(false);
        player.getInventory().clearContent();
        use(helper, player, at, Direction.NORTH, ItemStack.EMPTY);
        check(helper, player.getInventory().countItem(Items.WRITTEN_BOOK) == 1
                && helper.getBlockState(at).getValue(PlacedBooksBlock.BOOKS) == 2, "an empty hand takes the top one back, as it was");
        // saved and loaded, each lies as it did
        var saved = pile.saveWithoutMetadata(level.registryAccess());
        BlockPos other = new BlockPos(4, 1, 4);
        helper.setBlock(other.below(), Blocks.STONE);
        helper.setBlock(other, ModBlocks.PLACED_BOOKS.get());
        var copy = (PlacedBooksBlockEntity) level.getBlockEntity(helper.absolutePos(other));
        copy.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,
                level.registryAccess(), saved));
        check(helper, copy.count() == 2 && copy.yaw(1) == pile.yaw(1) && copy.dz(1) == pile.dz(1), "saved, they lie as they did");
        helper.setBlock(other, Blocks.AIR);
        helper.getEntities(EntityTypes.ITEM, other, 2).forEach(e -> e.discard());

        level.destroyBlock(helper.absolutePos(at), true);
        List<ItemEntity> dropped = helper.getEntities(EntityTypes.ITEM, at, 2);
        check(helper, dropped.size() == 2 && dropped.stream().anyMatch(e -> e.getItem().is(Items.ENCHANTED_BOOK)
                && e.getItem().get(DataComponents.STORED_ENCHANTMENTS).getLevel(sharpness) == 3),
                "broken, the two drop as they were, nothing more: " + dropped.stream().map(ItemEntity::getItem).toList());
        dropped.forEach(e -> e.discard());

        player.setShiftKeyDown(true);
        use(helper, player, desk, Direction.UP, new ItemStack(Items.BOOK));
        helper.setBlock(desk, Blocks.AIR);
        helper.runAfterDelay(2, () -> { // it falls a tick later
            check(helper, helper.getBlockState(at).isAir(), "its support gone, it goes");
            check(helper, helper.getEntities(EntityTypes.ITEM, at, 2).stream().anyMatch(e -> e.getItem().is(Items.BOOK)), "and its book drops");
            helper.succeed();
        });
    }

    /**
     * A Bookend set down on a block's top faces the player, its upright on the half of the block clicked (left, as they
     * see it); books used on it stand in it, sneaking or not (a written book is stood, not opened), nothing but books,
     * five to the block, then on in a Row of Books in the block past it while there is floor; a book used anywhere on
     * the row goes to its end, and an empty hand takes the end's last one back as it was (a row's block left empty
     * goes). The bookend gone, the row past it falls; its floor gone, it drops itself and its books.
     */
    private static void bookendHoldsBooks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos floor = new BlockPos(1, 1, 1);
        BlockPos at = floor.above();
        BlockPos next = at.east(); // the row runs east: spines south, the upright to the west
        BlockPos floor2 = new BlockPos(1, 1, 3);
        helper.setBlock(floor, Blocks.STONE);
        helper.setBlock(next.below(), Blocks.STONE);
        helper.setBlock(floor2, Blocks.STONE);
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(2.5, 2, 5.5));
        player.snapTo(near.x, near.y, near.z, 180.0F, 30.0F); // looking north: west is their left
        var bookend = ModBlocks.BOOKEND.get();
        var row = ModBlocks.BOOK_ROW.get();

        placeAt(helper, player, floor, -0.3, new ItemStack(ModItems.BOOKEND.get()));
        BlockState state = helper.getBlockState(at);
        check(helper, state.is(bookend) && state.getValue(BookendBlock.FACING) == Direction.SOUTH
                && state.getValue(BookendBlock.HINGE) == DoorHingeSide.LEFT, "facing the player, upright on the left half clicked: " + state);
        placeAt(helper, player, floor2, 0.3, new ItemStack(ModItems.BOOKEND.get()));
        check(helper, helper.getBlockState(floor2.above()).getValue(BookendBlock.HINGE) == DoorHingeSide.RIGHT, "or the right");

        ItemStack written = new ItemStack(Items.WRITTEN_BOOK);
        use(helper, player, at, Direction.SOUTH, written);
        check(helper, written.isEmpty(), "a written book stood in it, not opened");
        use(helper, player, at, Direction.SOUTH, new ItemStack(Items.PAPER));
        var books = (BookendBlockEntity) level.getBlockEntity(helper.absolutePos(at));
        check(helper, books.count() == 1, "nothing but books");
        ItemStack plain = new ItemStack(Items.BOOK, 2);
        use(helper, player, at, Direction.UP, plain);
        use(helper, player, at, Direction.WEST, plain);
        player.setShiftKeyDown(true);
        ItemStack enchanted = new ItemStack(Items.ENCHANTED_BOOK);
        enchanted.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Field notes"));
        use(helper, player, at, Direction.SOUTH, enchanted);
        ItemStack more = new ItemStack(Items.WRITABLE_BOOK, 9);
        use(helper, player, at, Direction.SOUTH, more);
        check(helper, books.count() == BookendBlock.MAX && helper.getBlockState(at).getValue(BookendBlock.BOOKS) == 5
                && helper.getBlockState(next).isAir(), "sneaking too, five to the block: " + books.count());
        check(helper, PlacedBooksBlock.Kind.of(books.book(0)) == PlacedBooksBlock.Kind.WRITTEN
                && "Field notes".equals(books.book(3).getHoverName().getString()), "each as it was, in order");

        use(helper, player, at, Direction.SOUTH, more);
        check(helper, helper.getBlockState(next).is(row) && helper.getBlockState(next).getValue(BookendBlock.FACING) == Direction.SOUTH,
                "the sixth stands in the block past it, a row going on: " + helper.getBlockState(next));
        player.setShiftKeyDown(false);
        for (int i = 0; i < 5; i++) {
            use(helper, player, i % 2 == 0 ? at : next, Direction.SOUTH, more);
        }
        var rowBooks = (BookendBlockEntity) level.getBlockEntity(helper.absolutePos(next));
        check(helper, rowBooks.count() == BookendBlock.MAX && more.getCount() == 3 && helper.getBlockState(next.east()).isAir(),
                "from either block to the row's end, five to it, and not past the floor: " + rowBooks.count() + ", " + more.getCount());

        use(helper, player, at, Direction.SOUTH, ItemStack.EMPTY);
        check(helper, rowBooks.count() == 4 && books.count() == 5 && player.getInventory().contains(s -> s.is(Items.WRITABLE_BOOK)),
                "an empty hand takes the row's last one back");
        for (int i = 0; i < 4; i++) {
            use(helper, player, next, Direction.SOUTH, ItemStack.EMPTY);
        }
        check(helper, helper.getBlockState(next).isAir() && books.count() == 5, "a row's block left empty goes");
        use(helper, player, at, Direction.SOUTH, ItemStack.EMPTY);
        use(helper, player, at, Direction.SOUTH, ItemStack.EMPTY);
        check(helper, player.getInventory().contains(s -> "Field notes".equals(s.getHoverName().getString())), "as it was");

        for (int i = 0; i < 4; i++) {
            use(helper, player, at, Direction.SOUTH, more.isEmpty() ? new ItemStack(Items.BOOK) : more);
        }
        check(helper, helper.getBlockState(next).is(row), "a row again");
        helper.setBlock(floor, Blocks.AIR);
        helper.runAfterDelay(4, () -> { // a tick for the bookend, another for the row after it
            check(helper, helper.getBlockState(at).isAir() && helper.getBlockState(next).isAir(), "its floor gone, it goes, and the row past it");
            List<ItemEntity> dropped = helper.getEntities(EntityTypes.ITEM, at, 3);
            check(helper, dropped.stream().filter(e -> e.getItem().is(ModItems.BOOKEND.get())).count() == 1
                    && dropped.stream().filter(e -> e.getItem().is(PlacedBooksBlock.PLACEABLE)).mapToInt(e -> e.getItem().getCount()).sum() == 7,
                    "and drops itself and its books, the row's too: " + dropped.stream().map(e -> e.getItem().toString()).toList());
            helper.succeed();
        });
    }

    /** Uses {@code held} on {@code pos}'s top, {@code across} blocks east of its middle. */
    private static void placeAt(GameTestHelper helper, ServerPlayer player, BlockPos pos, double across, ItemStack held) {
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        BlockPos abs = helper.absolutePos(pos);
        Vec3 hit = Vec3.atCenterOf(abs).add(across, 0.5, 0.0);
        player.gameMode.useItemOn(player, helper.getLevel(), held, InteractionHand.MAIN_HAND, new BlockHitResult(hit, Direction.UP, abs, false));
    }

    /**
     * Sneaking, a book used on a wall's side stands in front of it, leant against it, facing out; three at most, a book
     * kept as it was; the wall taken away, they fall. Not where there is no floor.
     */
    private static void booksLeantAgainstAWall(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos wall = new BlockPos(2, 2, 1);
        BlockPos at = wall.south();
        helper.setBlock(wall.below(), Blocks.STONE);
        helper.setBlock(at.below(), Blocks.STONE);
        helper.setBlock(wall, Blocks.STONE);
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(2.5, 2, 4.5));
        player.snapTo(near.x, near.y, near.z);
        player.setShiftKeyDown(true);
        ItemStack books = new ItemStack(Items.BOOK, 4);
        use(helper, player, wall, Direction.SOUTH, books);
        BlockState stand = helper.getBlockState(at);
        check(helper, stand.is(ModBlocks.PLACED_BOOKS.get()) && stand.getValue(PlacedBooksBlock.STANDING)
                && stand.getValue(PlacedBooksBlock.FACING) == Direction.SOUTH && books.getCount() == 3, "leant against the wall, facing out: " + stand);
        use(helper, player, at, Direction.SOUTH, books);
        use(helper, player, wall, Direction.SOUTH, books);
        use(helper, player, at, Direction.UP, books);
        check(helper, helper.getBlockState(at).getValue(PlacedBooksBlock.BOOKS) == PlacedBooksBlock.MAX && books.getCount() == 1,
                "three at most, on the books or the wall: " + helper.getBlockState(at));
        var pile = (PlacedBooksBlockEntity) level.getBlockEntity(helper.absolutePos(at));
        check(helper, pile.lean() >= 12 && pile.lean() <= 18, "leant back twelve to eighteen degrees: " + pile.lean());
        BlockPos air = new BlockPos(5, 2, 1);
        helper.setBlock(air, Blocks.STONE);
        check(helper, PlacedBooksBlock.placeFor(level, helper.absolutePos(air), Direction.SOUTH, new ItemStack(Items.BOOK)) == null,
                "not where there is no floor");
        helper.setBlock(wall, Blocks.AIR);
        helper.runAfterDelay(2, () -> { // a tick later
            check(helper, helper.getBlockState(at).isAir(), "the wall gone, they fall");
            check(helper, helper.getEntities(EntityTypes.ITEM, at, 2).stream().mapToInt(e -> e.getItem().getCount()).sum() == 3,
                    "and the three drop");
            helper.succeed();
        });
    }

    /**
     * Sneaking, a bottle goes down on top of a block, and more beside it up to four, each as it was (a potion keeps its
     * potion) and coloured by what is in it; not without sneaking, nor on a block's side, nor into water (so a glass
     * bottle aimed at a river bed still fills). An empty hand takes back the one clicked, the pick key gives the last
     * one set down, and broken - its support gone, or washed off by water - they all drop.
     */
    private static void bottlesSetDown(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos table = new BlockPos(1, 1, 1);
        BlockPos at = table.above();
        helper.setBlock(table, Blocks.STONE);
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(1.5, 2, 3.5));
        player.snapTo(near.x, near.y, near.z);
        PlacedBottlesBlock block = ModBlocks.PLACED_BOTTLES.get();

        ItemStack honey = new ItemStack(Items.HONEY_BOTTLE, 3);
        use(helper, player, table, Direction.UP, honey);
        check(helper, helper.getBlockState(at).isAir() && honey.getCount() == 3, "not without sneaking");
        player.setShiftKeyDown(true);
        use(helper, player, table, Direction.NORTH, honey);
        check(helper, helper.getBlockState(at).isAir() && honey.getCount() == 3, "not on a block's side");
        use(helper, player, table, Direction.UP, honey);
        check(helper, helper.getBlockState(at).is(block) && honey.getCount() == 2, "set down on top");

        ItemStack healing = PotionContents.createItemStack(Items.POTION, Potions.HEALING);
        use(helper, player, at, Direction.NORTH, healing);
        use(helper, player, table, Direction.UP, new ItemStack(Items.GLASS_BOTTLE));
        use(helper, player, table, Direction.UP, new ItemStack(ModOil.VEGETABLE_OIL_BOTTLE.get()));
        BlockState four = helper.getBlockState(at);
        check(helper, healing.isEmpty() && four.getValue(PlacedBottlesBlock.BOTTLES) == 4, "four beside it, on the bottles or the block under them");
        check(helper, four.getValue(PlacedBottlesBlock.FILLED.get(0)) && four.getValue(PlacedBottlesBlock.FILLED.get(1))
                && !four.getValue(PlacedBottlesBlock.FILLED.get(2)) && four.getValue(PlacedBottlesBlock.FILLED.get(3)), "the empty one shows empty: " + four);
        use(helper, player, table, Direction.UP, honey);
        check(helper, honey.getCount() == 2, "no fifth");

        var bottles = (PlacedBottlesBlockEntity) level.getBlockEntity(helper.absolutePos(at));
        check(helper, bottles.bottle(1).is(Items.POTION) && bottles.bottle(1).get(DataComponents.POTION_CONTENTS).is(Potions.HEALING),
                "a potion stays that potion");
        check(helper, BottleLook.liquid(bottles.bottle(0)) == 0xFFF0A42C, "honey's colour: " + Integer.toHexString(BottleLook.liquid(bottles.bottle(0))));
        check(helper, BottleLook.liquid(bottles.bottle(1)) == (PotionContents.createItemStack(Items.POTION, Potions.HEALING)
                .get(DataComponents.POTION_CONTENTS).getColor() | 0xFF000000), "a potion its own colour");
        check(helper, BottleLook.liquid(bottles.bottle(2)) == -1, "a glass bottle is empty");
        check(helper, BottleLook.of(new ItemStack(Items.MILK_BUCKET)) == null && BottleLook.of(new ItemStack(Items.WATER_BUCKET)) == null,
                "only bottles");
        check(helper, four.getCloneItemStack(level, helper.absolutePos(at), false).is(ModOil.VEGETABLE_OIL_BOTTLE.get()), "the pick key gives the last one");

        player.setShiftKeyDown(false);
        player.getInventory().clearContent();
        useOnBottle(helper, player, at, 3, ItemStack.EMPTY);
        check(helper, player.getInventory().countItem(ModOil.VEGETABLE_OIL_BOTTLE.get()) == 1
                && helper.getBlockState(at).getValue(PlacedBottlesBlock.BOTTLES) == 3, "an empty hand takes the one clicked back");
        check(helper, player.getMainHandItem().isEmpty(), "into the inventory, the hand left empty");

        // water: a glass bottle aimed at the bed under it is left to fill
        BlockPos bed = new BlockPos(4, 1, 1);
        helper.setBlock(bed, Blocks.STONE);
        helper.setBlock(bed.above(), Blocks.WATER);
        check(helper, PlacedBottlesBlock.placeFor(level, helper.absolutePos(bed), Direction.UP, new ItemStack(Items.GLASS_BOTTLE)) == null,
                "not into water");

        level.destroyBlock(helper.absolutePos(at), true);
        List<ItemEntity> dropped = helper.getEntities(EntityTypes.ITEM, at, 2);
        check(helper, dropped.stream().filter(e -> e.getItem().is(Items.HONEY_BOTTLE)).count() == 1
                && dropped.stream().anyMatch(e -> e.getItem().is(Items.POTION)) && dropped.stream().anyMatch(e -> e.getItem().is(Items.GLASS_BOTTLE))
                && dropped.size() == 3, "broken, the three drop, nothing more: " + dropped.stream().map(ItemEntity::getItem).toList());
        dropped.forEach(e -> e.discard());

        player.setShiftKeyDown(true);
        use(helper, player, table, Direction.UP, new ItemStack(Items.GLASS_BOTTLE));
        helper.setBlock(table, Blocks.AIR);
        check(helper, helper.getBlockState(at).isAir(), "its support gone, it goes");
        check(helper, helper.getEntities(EntityTypes.ITEM, at, 2).stream().anyMatch(e -> e.getItem().is(Items.GLASS_BOTTLE)), "and its bottle drops");

        // water poured on them (from beside, it runs for the nearest drop, which in the arena is not here)
        BlockPos shore = new BlockPos(1, 1, 4);
        helper.setBlock(shore, Blocks.STONE);
        use(helper, player, shore, Direction.UP, new ItemStack(Items.HONEY_BOTTLE));
        check(helper, helper.getBlockState(shore.above()).is(block), "set down by the shore");
        helper.setBlock(shore.above(2), Blocks.WATER);
        helper.succeedWhen(() -> {
            check(helper, helper.getBlockState(shore.above()).is(Blocks.WATER), "water washes it off");
            check(helper, helper.getEntities(EntityTypes.ITEM, shore.above(), 4).stream().anyMatch(e -> e.getItem().is(Items.HONEY_BOTTLE)),
                    "and the bottle drops");
        });
    }

    private DecorTests() {}

    /**
     * A Standing Mirror set down stands two blocks high, its glass to whoever set it down; an empty hand on the glass
     * takes nobody anywhere; broken from its upper half in survival, both halves go and one mirror drops.
     */
    private static void standingMirrorStandsWhole(GameTestHelper helper) {
        BlockPos floor = new BlockPos(2, 1, 2);
        BlockPos at = floor.above();
        helper.setBlock(floor, Blocks.STONE);
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 standing = helper.absoluteVec(new Vec3(2.5, 2, 5.5));
        player.snapTo(standing.x, standing.y, standing.z, 180.0F, 30.0F); // south of it, looking north
        use(helper, player, floor, Direction.UP, new ItemStack(ModItems.STANDING_MIRROR.get()));
        BlockState lower = helper.getBlockState(at);
        BlockState upper = helper.getBlockState(at.above());
        check(helper, lower.is(ModBlocks.STANDING_MIRROR.get()) && lower.getValue(ChevalMirrorBlock.HALF) == DoubleBlockHalf.LOWER,
                "the lower half stands on the floor: " + lower);
        check(helper, upper.is(ModBlocks.STANDING_MIRROR.get()) && upper.getValue(ChevalMirrorBlock.HALF) == DoubleBlockHalf.UPPER,
                "the upper half above it: " + upper);
        check(helper, lower.getValue(ChevalMirrorBlock.FACING) == Direction.SOUTH, "its glass faces whoever set it down: " + lower);
        check(helper, helper.getLevel().getBlockEntity(helper.absolutePos(at)) instanceof StandingMirrorBlockEntity,
                "the lower half has the block entity the glass is drawn from");
        Vec3 before = player.position();
        use(helper, player, at.above(), Direction.SOUTH, ItemStack.EMPTY);
        check(helper, player.level() == helper.getLevel() && player.position().equals(before), "an empty hand on the glass goes nowhere");
        player.gameMode.destroyBlock(helper.absolutePos(at.above()));
        helper.succeedWhen(() -> {
            check(helper, helper.getBlockState(at).isAir() && helper.getBlockState(at.above()).isAir(), "both halves go");
            int dropped = helper.getEntities(EntityTypes.ITEM).stream().filter(item -> item.getItem().is(ModItems.STANDING_MIRROR.get()))
                    .mapToInt(item -> item.getItem().getCount()).sum();
            check(helper, dropped == 1, "one mirror drops: " + dropped);
        });
    }

    /**
     * Under a shader pack a mirror's picture is drawn a little before its glass. Brought there along the lines to the
     * eye ({@link MirrorSight#nearer}), each corner is seen where the glass's own is, from wherever one stands; moved
     * straight out it was beside it, over the frame, and a thin line showed down the glass's edge (2026-12-15).
     */
    private static void standingMirrorNearer(GameTestHelper helper) {
        double from = MirrorSight.GLASS_OUT + 0.002;
        double to = MirrorSight.GLASS_OUT + 0.016;
        for (org.joml.Vector3f eye : List.of(new org.joml.Vector3f(0, 1.6F, 2), new org.joml.Vector3f(1.6F, 1.6F, 0.4F),
                new org.joml.Vector3f(-0.9F, 2.6F, 0.2F), new org.joml.Vector3f(6, 0.4F, 20))) {
            org.joml.Matrix4f nearer = MirrorSight.nearer(eye, eye.z, from, to);
            for (float x : new float[] {-0.3125F, 0.3125F}) {
                for (float y : new float[] {0.1875F, 1.8125F}) {
                    org.joml.Vector3f corner = new org.joml.Vector3f(x, y, (float) from); // the glass looks +z, the eye before it
                    org.joml.Vector3f moved = nearer.transformPosition(corner, new org.joml.Vector3f());
                    check(helper, Math.abs(moved.z - to) < 1.0E-5, "as far out as asked: " + moved.z + " from " + eye);
                    float apart = corner.sub(eye, new org.joml.Vector3f()).angle(moved.sub(eye, new org.joml.Vector3f()));
                    check(helper, apart < 1.0E-3, "seen where the glass's corner is: " + apart + " off from " + eye);
                }
            }
        }
        // an eye nearer than the picture is to be: brought as near as can be, not through the eye
        org.joml.Vector3f close = new org.joml.Vector3f(0, 1, (float) (from + 0.005));
        float z = MirrorSight.nearer(close, close.z, from, to).transformPosition(new org.joml.Vector3f(0, 1, (float) from)).z;
        check(helper, z > from && z < close.z, "between the glass and the eye: " + z);
        helper.succeed();
    }

    /**
     * What the client asks before it draws a mirror's glass under a shader pack: water or glass between the eye and the
     * glass veils it (the glass could not be painted behind them, and the board the pack's light is measured on showed
     * through - the user's mirror seen from under water, 2026-11-12); a wall of stone does not (the depth hides the
     * glass there), nor glass that stands aside, nor nothing at all.
     */
    private static void standingMirrorVeiled(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = new BlockPos(2, 2, 1);
        helper.setBlock(at.below(), Blocks.STONE);
        BlockPos lower = helper.absolutePos(at);
        BlockPos ahead = helper.absolutePos(at.south());
        Direction facing = Direction.getApproximateNearest(ahead.getX() - lower.getX(), 0, ahead.getZ() - lower.getZ());
        BlockState mirror = ModBlocks.STANDING_MIRROR.get().defaultBlockState().setValue(ChevalMirrorBlock.FACING, facing);
        level.setBlock(lower, mirror, Block.UPDATE_CLIENTS);
        level.setBlock(lower.above(), mirror.setValue(ChevalMirrorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
        Vec3 out = Vec3.atLowerCornerOf(facing.getUnitVec3i());
        Vec3 eye = MirrorSight.glassCentre(lower, facing).add(out.scale(3.4)).add(0, 0.3, 0);
        java.util.function.Predicate<BlockState> glassy = state -> state.is(net.neoforged.neoforge.common.Tags.BlockItems.GLASS_BLOCKS.block())
                || state.is(net.neoforged.neoforge.common.Tags.BlockItems.GLASS_PANES.block());
        BlockPos between = lower.relative(facing, 2);
        BlockPos aside = between.relative(facing.getClockWise(), 2);
        check(helper, !MirrorSight.veiled(level, lower, facing, eye, glassy), "nothing before the glass: it is drawn");
        record Case(Block block, BlockPos where, boolean veils, String what) {}
        for (Case c : List.of(
                new Case(Blocks.STONE, between, false, "a wall of stone before it is the depth's to hide"),
                new Case(Blocks.GLASS, between, true, "a window before it veils it"),
                new Case(Blocks.GLASS_PANE, between, true, "a pane before it veils it"),
                new Case(Blocks.WATER, between, true, "water before it veils it"),
                new Case(Blocks.GLASS, aside, false, "glass that stands aside does not"),
                new Case(Blocks.WATER, BlockPos.containing(eye), true, "an eye in water sees it veiled"))) {
            level.setBlock(c.where(), c.block().defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(c.where().above(), c.block().defaultBlockState(), Block.UPDATE_CLIENTS);
            boolean veiled = MirrorSight.veiled(level, lower, facing, eye, glassy);
            level.setBlock(c.where().above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(c.where(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            check(helper, veiled == c.veils(), c.what() + ": " + veiled);
        }
        helper.succeed();
    }

    /** The If Mirror's recipe with no Die: Dawnwood planks round a glass pane, a Mercury Bucket below. With a Die, the If Mirror. */
    private static void standingMirrorRecipe(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ItemStack planks = new ItemStack(ModWoods.DAWNWOOD_PLANKS.get());
        ItemStack pane = new ItemStack(Items.GLASS_PANE);
        ItemStack mercury = new ItemStack(ModItems.MERCURY_BUCKET.get());
        for (ItemStack top : List.of(ItemStack.EMPTY, new ItemStack(ModItems.DICE.get()))) {
            CraftingInput grid = CraftingInput.of(3, 3, List.of(planks, top, planks, planks, pane, planks, planks, mercury, planks));
            ItemStack made = level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level)
                    .map(holder -> holder.value().assemble(grid)).orElse(ItemStack.EMPTY);
            var wanted = top.isEmpty() ? ModItems.STANDING_MIRROR.get() : ModTravel.IF_MIRROR_ITEM.get();
            check(helper, made.is(wanted), (top.isEmpty() ? "no Die" : "a Die") + " in the top's middle makes " + wanted + ": " + made);
        }
        helper.succeed();
    }
}

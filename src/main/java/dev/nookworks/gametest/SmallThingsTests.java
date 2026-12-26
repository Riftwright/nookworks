package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.jspecify.annotations.Nullable;

import dev.nookworks.decor.CutFlowers;
import dev.nookworks.decor.PlacedBottlesBlock;
import dev.nookworks.decor.PlacedBottlesBlockEntity;
import dev.nookworks.decor.SmallThing;
import dev.nookworks.decor.SmallThings;
import dev.nookworks.decor.SmallThingsBlock;
import dev.nookworks.decor.SmallThingsBlockEntity;
import dev.nookworks.decor.SmallThingsLayout;
import dev.nookworks.decor.TablewareBlock;
import dev.nookworks.decor.TablewareDrinks;
import dev.nookworks.feature.WorldFeatures;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModCooking;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModKitchen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.SeaPickleBlock;
import net.minecraft.world.level.block.TurtleEggBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import dev.nookworks.port.storage.ValueIO;
import dev.nookworks.port.storage.Nbt;

/**
 * Small things of different kinds on one block (the user, 2026-12-22): set down by real clicks beside one another, each
 * worked as where it stands alone, none lost, and in their own block again when one kind is left. The model they are drawn
 * by is the client's, looked at in the game.
 */
final class SmallThingsTests {
    private static final BlockPos AT = new BlockPos(2, 2, 2);

    private SmallThingsTests() {}

    static void register() {
        test("small_things_mix_on_one_block_and_part_again", SmallThingsTests::mixAndPart);
        test("small_things_candles_of_two_colours_are_lit_together", SmallThingsTests::candles);
        test("small_things_of_one_kind_keep_their_own_block", SmallThingsTests::oneKind);
        test("small_things_leave_eggs_on_sand_and_things_in_water_alone", SmallThingsTests::leftAlone);
        test("small_things_bottle_stands_beside_a_glass_sneaking_and_pours_otherwise", SmallThingsTests::bottleBeside);
        test("small_things_bottle_the_world_sets_down_nowhere_is_poured_sneaking_too", SmallThingsTests::bottleNotSetDown);
        test("small_things_give_back_a_flower_from_what_holds_none_any_more", SmallThingsTests::flowerInWhatHoldsNone);
        test("small_things_two_bowls_at_most_stand_in_front", SmallThingsTests::bowls);
        test("small_things_drop_everything_when_they_go", SmallThingsTests::drops);
        test("small_things_are_saved_with_what_is_in_them", SmallThingsTests::saved);
        test("small_things_never_overlap_or_leave_their_block", SmallThingsTests::layout);
        test("small_things_part_off_leaves_vanillas_things_unmixed", SmallThingsTests::partOff);
        test("small_things_take_an_add_ons_kind_and_its_taking", SmallThingsTests::addOns);
        test("small_things_lose_nothing_in_any_order_of_clicks", SmallThingsTests::anyOrder);
    }

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        player.setYRot(180); // looking north: what is set down faces south
        return player;
    }

    /** {@code held} in {@code player}'s hand, used on {@code pos} at {@code x}, {@code y}, {@code z} (pixels), by the game's own way. */
    private static InteractionResult use(GameTestHelper helper, ServerPlayer player, ItemStack held, boolean sneaking, BlockPos pos, double x, double y, double z) {
        BlockPos at = helper.absolutePos(pos);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        player.setShiftKeyDown(sneaking);
        InteractionResult result = player.gameMode.useItemOn(player, helper.getLevel(), held, InteractionHand.MAIN_HAND,
                new BlockHitResult(new Vec3(at.getX() + x / 16, at.getY() + y / 16, at.getZ() + z / 16), Direction.UP, at, false));
        player.setShiftKeyDown(false);
        return result;
    }

    /** Used on the top of the block under {@link #AT}. */
    private static InteractionResult onTable(GameTestHelper helper, ServerPlayer player, ItemStack held, boolean sneaking) {
        return use(helper, player, held, sneaking, AT.below(), 8, 16, 8);
    }

    /** Used on the thing at {@code place} of the mixed set at {@link #AT}. */
    private static InteractionResult onThing(GameTestHelper helper, ServerPlayer player, ItemStack held, boolean sneaking, int place) {
        double[] at = set(helper).spots()[place];
        return use(helper, player, held, sneaking, AT, at[0], 2, at[1]);
    }

    private static SmallThingsBlockEntity set(GameTestHelper helper) {
        check(helper, helper.getBlockState(AT).is(ModBlocks.SMALL_THINGS.get()), "a mixed set stands there: " + helper.getBlockState(AT));
        return helper.getBlockEntity(AT, SmallThingsBlockEntity.class);
    }

    private static String names(SmallThingsBlockEntity set) {
        return set.things().stream().map(thing -> BuiltInRegistries.ITEM.getKey(thing.getItem()).getPath()).toList().toString();
    }

    private static ItemStack water() {
        return PotionContents.createItemStack(Items.POTION, Potions.WATER);
    }

    private static void mixAndPart(GameTestHelper helper) {
        helper.setBlock(AT.below(), Blocks.OAK_PLANKS);
        ServerPlayer player = player(helper);
        onTable(helper, player, new ItemStack(ModItems.WINE_GLASS.get()), false);
        helper.assertBlockPresent(ModBlocks.WINE_GLASS.get(), AT);
        use(helper, player, water(), false, AT, 8, 3, 8);
        ItemStack flower = CutFlowers.of(Items.ALLIUM);
        use(helper, player, flower, false, AT, 8, 3, 8);
        check(helper, TablewareBlock.liquid(helper.getLevel(), helper.absolutePos(AT), 0) == Fluids.WATER, "a glass of water to begin with");

        ItemStack mugs = new ItemStack(ModItems.MUG.get(), 2);
        check(helper, use(helper, player, mugs, false, AT, 8, 3, 8).consumesAction() && mugs.getCount() == 1, "a mug goes beside the glass: " + mugs);
        SmallThingsBlockEntity set = set(helper);
        check(helper, names(set).equals("[wine_glass, mug]"), "both stand there: " + names(set));
        check(helper, set.liquid(0) == Fluids.WATER && set.liquid(1) == null, "the glass has its water still, the mug none");
        check(helper, !set.flower(0).isEmpty() && set.flower(1).isEmpty(), "and its flower");
        check(helper, helper.getBlockState(AT).getValue(SmallThingsBlock.FACING) == Direction.SOUTH, "as the glass faced: " + helper.getBlockState(AT));

        onThing(helper, player, water(), false, 1);
        check(helper, set.liquid(1) == Fluids.WATER && player.getMainHandItem().is(Items.GLASS_BOTTLE), "water poured into the mug aimed at");
        onThing(helper, player, new ItemStack(Items.GLASS_BOTTLE), false, 1);
        check(helper, set.liquid(1) == null && set.liquid(0) == Fluids.WATER, "and taken up from it, not from the glass");
        ItemStack bucket = new ItemStack(Items.WATER_BUCKET);
        onThing(helper, player, bucket, false, 1);
        check(helper, bucket.is(Items.WATER_BUCKET) && helper.getBlockState(AT.above()).isAir() && set(helper).count() == 2, "a bucket is poured over nothing");

        ItemStack candle = new ItemStack(Items.CANDLE);
        net.minecraft.world.item.BlockItem.setBlockEntityData(candle, dev.nookworks.registry.ModBlockEntities.SMALL_THINGS.get(),
                set(helper).saveCustomOnly(helper.getLevel().registryAccess()));
        onTable(helper, player, candle, false);
        check(helper, ItemStack.isSameItemSameComponents(set(helper).thing(2), new ItemStack(Items.CANDLE)),
                "a candle picked with its set's data stands there as any other: " + set(helper).thing(2).getComponentsPatch());
        ItemStack honey = new ItemStack(Items.HONEY_BOTTLE);
        onTable(helper, player, honey, true);
        check(helper, names(set(helper)).equals("[wine_glass, mug, candle, honey_bottle]") && honey.isEmpty(),
                "a candle and, sneaking, a bottle, used on the table's top: " + names(set(helper)));
        for (ItemStack fifth : List.of(new ItemStack(Items.SEA_PICKLE), new ItemStack(ModItems.MUG.get()))) {
            onThing(helper, player, fifth, false, 2);
            check(helper, fifth.getCount() == 1 && set(helper).count() == 4, "there is no room for a fifth: " + fifth);
        }
        ItemStack another = new ItemStack(Items.HONEY_BOTTLE);
        check(helper, onThing(helper, player, another, true, 0).consumesAction() && another.getCount() == 1, "nor for a bottle, and the click ends there");

        player.getInventory().clearContent();
        onThing(helper, player, ItemStack.EMPTY, true, 0);
        check(helper, set(helper).count() == 4 && set(helper).flower(0).isEmpty() && player.getInventory().countItem(ModItems.CUT_FLOWER.get()) == 1,
                "an empty hand takes the flower first");
        check(helper, onThing(helper, player, ItemStack.EMPTY, false, 1) == InteractionResult.PASS && set(helper).count() == 4, "a mug stays for a plain empty hand");
        onThing(helper, player, ItemStack.EMPTY, true, 1);
        check(helper, names(set(helper)).equals("[wine_glass, candle, honey_bottle]") && player.getInventory().countItem(ModItems.MUG.get()) == 1,
                "sneaking, it is taken, and the others close up: " + names(set(helper)));
        onThing(helper, player, ItemStack.EMPTY, false, 2);
        check(helper, player.getInventory().countItem(Items.HONEY_BOTTLE) == 1, "a bottle comes up to a plain one");
        onThing(helper, player, ItemStack.EMPTY, true, 1);
        BlockState left = helper.getBlockState(AT);
        check(helper, left.is(ModBlocks.WINE_GLASS.get()) && left.getValue(TablewareBlock.COUNT) == 1
                && left.getValue(TablewareBlock.FACING) == Direction.SOUTH && TablewareBlock.liquid(helper.getLevel(), helper.absolutePos(AT), 0) == Fluids.WATER,
                "the glass left is a glass as it was, its water in it: " + left);
        check(helper, helper.getEntities(net.minecraft.world.entity.EntityType.ITEM).isEmpty(), "and nothing fell on the way");
        helper.succeed();
    }

    private static void candles(GameTestHelper helper) {
        helper.setBlock(AT.below(), Blocks.OAK_PLANKS);
        helper.setBlock(AT, Blocks.CANDLE);
        ServerPlayer player = player(helper);
        use(helper, player, new ItemStack(Items.CANDLE), false, AT, 8, 6, 8);
        check(helper, helper.getBlockState(AT).is(Blocks.CANDLE) && helper.getBlockState(AT).getValue(CandleBlock.CANDLES) == 2, "two of one colour are vanilla's");
        ItemStack red = new ItemStack(BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.withDefaultNamespace("red_candle")));
        use(helper, player, red, false, AT, 8, 6, 8);
        check(helper, names(set(helper)).equals("[candle, candle, red_candle]"), "a red one beside them: " + names(set(helper)));
        BlockPos at = helper.absolutePos(AT);
        check(helper, helper.getBlockState(AT).getLightEmission(helper.getLevel(), at) == 0, "none is lit yet");
        ItemStack flint = new ItemStack(Items.FLINT_AND_STEEL);
        onThing(helper, player, flint, false, 2);
        check(helper, helper.getBlockState(AT).getValue(SmallThingsBlock.LIT) && helper.getBlockState(AT).getLightEmission(helper.getLevel(), at) == 9
                && flint.getDamageValue() == 1, "flint and steel lights all three, three of light each: " + helper.getBlockState(AT));
        use(helper, player, new ItemStack(ModItems.MUG.get()), false, AT, 8, 6, 8);
        check(helper, set(helper).count() == 4 && helper.getBlockState(AT).getValue(SmallThingsBlock.LIT), "they burn on with a mug among them");
        check(helper, onThing(helper, player, ItemStack.EMPTY, false, 0).consumesAction() && !helper.getBlockState(AT).getValue(SmallThingsBlock.LIT),
                "an empty hand puts them out");
        onThing(helper, player, new ItemStack(Items.FLINT_AND_STEEL), false, 3);
        onThing(helper, player, ItemStack.EMPTY, true, 3);
        onThing(helper, player, ItemStack.EMPTY, true, 2);
        BlockState left = helper.getBlockState(AT);
        check(helper, left.is(Blocks.CANDLE) && left.getValue(CandleBlock.CANDLES) == 2 && left.getValue(CandleBlock.LIT),
                "two of one colour left are vanilla's again, burning: " + left);
        // asked with a thing that lights nothing, as another mod may ask
        helper.setBlock(AT, Blocks.CANDLE);
        use(helper, player, new ItemStack(ModItems.MUG.get()), false, AT, 8, 6, 8);
        for (ItemStack held : List.of(new ItemStack(Items.STICK), new ItemStack(Items.FLINT_AND_STEEL))) {
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            BlockState lit = helper.getBlockState(AT).getToolModifiedState(new net.minecraft.world.item.context.UseOnContext(player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false)), net.neoforged.neoforge.common.ItemAbilities.FIRESTARTER_LIGHT, true);
            check(helper, (lit != null) == held.is(Items.FLINT_AND_STEEL), "lit with " + held + ": " + lit);
        }
        // no candle, no fire
        helper.setBlock(AT, ModBlocks.WINE_GLASS.get());
        use(helper, player, new ItemStack(ModItems.MUG.get()), false, AT, 8, 3, 8);
        onThing(helper, player, new ItemStack(Items.FLINT_AND_STEEL), false, 0);
        check(helper, !helper.getBlockState(AT).getValue(SmallThingsBlock.LIT), "a glass and a mug are not lit");
        helper.succeed();
    }

    /** What is alone, or more of the same, never becomes ours. */
    private static void oneKind(GameTestHelper helper) {
        helper.setBlock(AT.below(), Blocks.OAK_PLANKS);
        ServerPlayer player = player(helper);
        Map<ItemStack, Block> plain = Map.of(new ItemStack(Items.CANDLE, 9), Blocks.CANDLE, new ItemStack(Items.SEA_PICKLE, 9), Blocks.SEA_PICKLE,
                new ItemStack(Items.TURTLE_EGG, 9), Blocks.TURTLE_EGG, new ItemStack(ModItems.WINE_GLASS.get(), 9), ModBlocks.WINE_GLASS.get(),
                new ItemStack(ModItems.MUG.get(), 9), ModBlocks.MUG.get());
        plain.forEach((held, block) -> {
            helper.setBlock(AT, Blocks.AIR);
            for (int i = 0; i < 6; i++) {
                onTable(helper, player, held, false);
                check(helper, helper.getBlockState(AT).is(block), held + " set down " + (i + 1) + " times is " + helper.getBlockState(AT));
            }
            check(helper, held.getCount() == 5, "four of them stood there, no more: " + held);
        });
        Map<ItemStack, Block> sneaking = Map.of(new ItemStack(Items.HONEY_BOTTLE, 9), ModBlocks.PLACED_BOTTLES.get(),
                new ItemStack(Items.BOWL, 9), ModKitchen.PLACED_BOWLS.get());
        sneaking.forEach((held, block) -> {
            helper.setBlock(AT, Blocks.AIR);
            for (int i = 0; i < 6; i++) {
                onTable(helper, player, held, true);
                check(helper, helper.getBlockState(AT).is(block), held + " set down " + (i + 1) + " times is " + helper.getBlockState(AT));
            }
            check(helper, held.getCount() == (held.is(Items.BOWL) ? 7 : 5), "as many as ever stood there: " + held);
        });
        helper.succeed();
    }

    private static void leftAlone(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        ItemStack mug = new ItemStack(ModItems.MUG.get());
        ItemStack egg = new ItemStack(Items.TURTLE_EGG);
        helper.setBlock(AT.below(), Blocks.SAND);
        helper.setBlock(AT, Blocks.TURTLE_EGG);
        use(helper, player, mug, false, AT, 8, 6, 8);
        check(helper, helper.getBlockState(AT).is(Blocks.TURTLE_EGG) && mug.getCount() == 1, "an egg on sand is left to hatch");
        helper.setBlock(AT, ModBlocks.WINE_GLASS.get());
        use(helper, player, egg, false, AT, 8, 3, 8);
        check(helper, helper.getBlockState(AT).is(ModBlocks.WINE_GLASS.get()), "and none is laid beside a glass there");
        helper.setBlock(AT.above(), Blocks.AIR); // vanilla lays one in the air over anything
        egg = new ItemStack(Items.TURTLE_EGG);
        helper.setBlock(AT, Blocks.AIR);
        helper.setBlock(AT.below(), Blocks.OAK_PLANKS);
        helper.setBlock(AT, Blocks.TURTLE_EGG.defaultBlockState().setValue(TurtleEggBlock.HATCH, 1));
        use(helper, player, mug, false, AT, 8, 6, 8);
        check(helper, helper.getBlockState(AT).is(Blocks.TURTLE_EGG) && mug.getCount() == 1, "nor is anything beside a cracked one");
        helper.setBlock(AT, Blocks.SEA_PICKLE); // as it is by default, in water
        check(helper, helper.getBlockState(AT).getValue(SeaPickleBlock.WATERLOGGED), "in water");
        use(helper, player, mug, false, AT, 8, 5, 8);
        check(helper, helper.getBlockState(AT).is(Blocks.SEA_PICKLE) && mug.getCount() == 1, "nor in water");
        // the same on planks, whole and dry: they mix
        helper.setBlock(AT, Blocks.AIR);
        onTable(helper, player, egg, false);
        use(helper, player, mug, false, AT, 8, 6, 8);
        use(helper, player, new ItemStack(Items.SEA_PICKLE), false, AT, 8, 3, 8);
        check(helper, names(set(helper)).equals("[turtle_egg, mug, sea_pickle]"), "on planks they stand together: " + names(set(helper)));
        check(helper, helper.getBlockState(AT).getLightEmission(helper.getLevel(), helper.absolutePos(AT)) == 0, "a sea pickle out of water gives no light");
        // an egg among other things is not trodden on, whoever falls on it
        helper.getBlockState(AT).getBlock().fallOn(helper.getLevel(), helper.getBlockState(AT), helper.absolutePos(AT), player, 5);
        check(helper, set(helper).count() == 3, "nor are they trodden on");
        helper.succeed();
    }

    private static void bottleBeside(GameTestHelper helper) {
        helper.setBlock(AT.below(), Blocks.OAK_PLANKS);
        ServerPlayer player = player(helper);
        BlockPos at = helper.absolutePos(AT);
        helper.setBlock(AT, ModBlocks.WINE_GLASS.get());
        ItemStack bottle = water();
        use(helper, player, bottle, true, AT, 8, 3, 8);
        check(helper, names(set(helper)).equals("[wine_glass, potion]") && set(helper).liquid(0) == null && bottle.isEmpty(),
                "sneaking, a water bottle stands beside the glass, which stays empty: " + names(set(helper)));
        helper.setBlock(AT, Blocks.AIR);
        helper.setBlock(AT, ModBlocks.WINE_GLASS.get());
        use(helper, player, water(), false, AT, 8, 3, 8);
        check(helper, helper.getBlockState(AT).is(ModBlocks.WINE_GLASS.get()) && TablewareBlock.liquid(helper.getLevel(), at, 0) == Fluids.WATER,
                "not sneaking, it is poured in");
        // set down first, the bottle: a glass beside it with a plain click, and the flower in the bottle stays in it
        helper.setBlock(AT, Blocks.AIR);
        onTable(helper, player, water(), true);
        use(helper, player, CutFlowers.of(Items.ALLIUM), false, AT, 5, 5, 5);
        check(helper, helper.getBlockEntity(AT, PlacedBottlesBlockEntity.class).flower(0).is(ModItems.CUT_FLOWER.get()), "a flower in the bottle");
        use(helper, player, new ItemStack(ModItems.WINE_GLASS.get()), false, AT, 5, 5, 5);
        check(helper, names(set(helper)).equals("[potion, wine_glass]") && set(helper).flower(0).is(ModItems.CUT_FLOWER.get()), "still in it beside a glass");
        onThing(helper, player, ItemStack.EMPTY, true, 1);
        BlockState left = helper.getBlockState(AT);
        check(helper, left.is(ModBlocks.PLACED_BOTTLES.get()) && left.getValue(PlacedBottlesBlock.BOTTLES) == 1
                && helper.getBlockEntity(AT, PlacedBottlesBlockEntity.class).flower(0).is(ModItems.CUT_FLOWER.get()), "and in the bottle left alone: " + left);
        // a bottle that glows lights a mixed set as it does bottles
        helper.setBlock(AT, ModBlocks.MUG.get());
        use(helper, player, new ItemStack(Items.EXPERIENCE_BOTTLE), true, AT, 8, 3, 8);
        check(helper, helper.getBlockState(AT).getLightEmission(helper.getLevel(), at) == 14, "a bottle of experience shines there: " + helper.getBlockState(AT));
        helper.succeed();
    }

    /** With the part that sets bottles down off, a sneaking player's bottle is poured, as into glasses alone: it was drunk. */
    private static void bottleNotSetDown(GameTestHelper helper) {
        helper.setBlock(AT.below(), Blocks.OAK_PLANKS);
        ServerPlayer player = player(helper);
        WorldFeatures.Choice was = WorldFeatures.current();
        try {
            WorldFeatures.restore(new WorldFeatures.Choice(null, Map.of("placed_items", false)));
            helper.setBlock(AT, ModBlocks.WINE_GLASS.get());
            use(helper, player, new ItemStack(ModItems.MUG.get()), false, AT, 8, 3, 8);
            InteractionResult poured = onThing(helper, player, water(), true, 1);
            check(helper, poured.consumesAction() && set(helper).liquid(1) == Fluids.WATER && player.getMainHandItem().is(Items.GLASS_BOTTLE),
                    "sneaking, it is poured into the mug: " + poured + ", " + player.getMainHandItem());
        } finally {
            WorldFeatures.restore(was);
        }
        helper.succeed();
    }

    /** A pack's bottle with a flower in it, and the pack changed: the thing holds no flower any more, and the hand gets it back. */
    private static void flowerInWhatHoldsNone(GameTestHelper helper) {
        helper.setBlock(AT.below(), Blocks.OAK_PLANKS);
        ServerPlayer player = player(helper);
        helper.setBlock(AT, ModBlocks.WINE_GLASS.get());
        use(helper, player, new ItemStack(ModItems.MUG.get()), false, AT, 8, 3, 8);
        onThing(helper, player, CutFlowers.of(Items.ALLIUM), false, 1);
        var registries = helper.getLevel().registryAccess();
        CompoundTag tag = set(helper).saveCustomOnly(registries);
        Nbt.getCompoundOrEmpty(Nbt.getListOrEmpty(tag, "Items"), 1).putString("id", "minecraft:stick");
        ValueIO.loadCustomOnly(set(helper), dev.nookworks.port.storage.TagValueInput.create(dev.nookworks.port.storage.ProblemReporter.DISCARDING, registries, tag));
        check(helper, names(set(helper)).equals("[wine_glass, stick]") && !set(helper).holds(1) && set(helper).vases().has(1), "a flower in a stick: " + tag);
        onThing(helper, player, ItemStack.EMPTY, false, 1);
        check(helper, player.getInventory().countItem(ModItems.CUT_FLOWER.get()) == 1 && !set(helper).vases().has(1), "the flower comes out to an empty hand");
        onThing(helper, player, ItemStack.EMPTY, true, 1);
        check(helper, player.getInventory().countItem(Items.STICK) == 1, "and then the thing itself");
        helper.assertBlockPresent(ModBlocks.WINE_GLASS.get(), AT);
        helper.succeed();
    }

    private static void bowls(GameTestHelper helper) {
        helper.setBlock(AT.below(), Blocks.OAK_PLANKS);
        ServerPlayer player = player(helper);
        helper.setBlock(AT, ModBlocks.MUG.get().defaultBlockState().setValue(TablewareBlock.FACING, Direction.WEST));
        ItemStack stew = new ItemStack(Items.MUSHROOM_STEW);
        use(helper, player, stew, false, AT, 8, 3, 8);
        check(helper, helper.getBlockState(AT).is(ModBlocks.MUG.get()) && stew.getCount() == 1, "a stew is not set down but sneaking");
        use(helper, player, stew, true, AT, 8, 3, 8);
        check(helper, names(set(helper)).equals("[mug, mushroom_stew]") && stew.isEmpty(), "sneaking, it stands beside the mug: " + names(set(helper)));
        use(helper, player, new ItemStack(Items.CANDLE), false, AT, 8, 3, 8);
        double[][] spots = set(helper).spots();
        check(helper, spots[1][0] < spots[0][0] - 3 && spots[1][0] < spots[2][0] - 3, "the dish in front, to the west: " + java.util.Arrays.deepToString(spots));
        ItemStack bowl = new ItemStack(Items.BOWL, 2);
        onThing(helper, player, bowl, false, 1);
        check(helper, set(helper).count() == 4 && bowl.getCount() == 1, "a bowl used on a bowl goes beside it, not sneaking too: " + names(set(helper)));
        onThing(helper, player, ItemStack.EMPTY, true, 0);
        check(helper, onThing(helper, player, bowl, true, 0).consumesAction() && bowl.getCount() == 1 && set(helper).count() == 3, "no third bowl, with room for one thing more");
        onThing(helper, player, new ItemStack(ModItems.MUG.get()), false, 0);
        check(helper, set(helper).count() == 4, "which a mug takes");
        player.getInventory().clearContent();
        int dish = set(helper).things().stream().map(ItemStack::getItem).toList().indexOf(Items.MUSHROOM_STEW);
        onThing(helper, player, ItemStack.EMPTY, false, dish);
        check(helper, player.getInventory().countItem(Items.MUSHROOM_STEW) == 1, "a plain empty hand takes the dish up");
        helper.succeed();
    }

    private static Map<String, Integer> fallen(GameTestHelper helper) {
        Map<String, Integer> fallen = new TreeMap<>();
        for (ItemEntity item : helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(AT)).inflate(3))) {
            fallen.merge(BuiltInRegistries.ITEM.getKey(item.getItem().getItem()).getPath(), item.getItem().getCount(), Integer::sum);
        }
        return fallen;
    }

    private static void drops(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        for (int way = 0; way < 3; way++) {
            helper.setBlock(AT.below(), Blocks.OAK_PLANKS);
            helper.setBlock(AT, ModBlocks.WINE_GLASS.get());
            use(helper, player, water(), false, AT, 8, 3, 8);
            use(helper, player, CutFlowers.of(Items.ALLIUM), false, AT, 8, 3, 8);
            use(helper, player, new ItemStack(Items.TURTLE_EGG), false, AT, 8, 3, 8);
            use(helper, player, new ItemStack(Items.MUSHROOM_STEW), true, AT, 8, 3, 8);
            use(helper, player, new ItemStack(Items.HONEY_BOTTLE), true, AT, 8, 3, 8);
            check(helper, set(helper).count() == 4 && fallen(helper).isEmpty(), "four stand there: " + names(set(helper)));
            if (way == 0) {
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                player.gameMode.destroyBlock(helper.absolutePos(AT));
            } else if (way == 1) {
                helper.setBlock(AT.below(), Blocks.AIR);
            } else {
                helper.getLevel().destroyBlock(helper.absolutePos(AT), true);
            }
            helper.assertBlockNotPresent(ModBlocks.SMALL_THINGS.get(), AT);
            Map<String, Integer> fallen = fallen(helper);
            check(helper, fallen.equals(Map.of("wine_glass", 1, "cut_flower", 1, "turtle_egg", 1, "mushroom_stew", 1, "honey_bottle", 1)),
                    "each drops once (way " + way + "): " + fallen);
            for (ItemEntity item : helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(AT)).inflate(3))) {
                check(helper, !item.getItem().is(ModItems.WINE_GLASS.get()) || item.getItem().getComponentsPatch().isEmpty(), "the glass empty, to stack");
                item.discard();
            }
        }
        helper.succeed();
    }

    private static void saved(GameTestHelper helper) {
        helper.setBlock(AT.below(), Blocks.OAK_PLANKS);
        ServerPlayer player = player(helper);
        helper.setBlock(AT, ModBlocks.WINE_GLASS.get());
        use(helper, player, water(), false, AT, 8, 3, 8);
        use(helper, player, CutFlowers.of(Items.ALLIUM), false, AT, 8, 3, 8);
        use(helper, player, new ItemStack(ModItems.MUG.get()), false, AT, 8, 3, 8);
        use(helper, player, PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS), true, AT, 8, 3, 8);
        SmallThingsBlockEntity set = set(helper);
        var registries = helper.getLevel().registryAccess();
        CompoundTag tag = set.saveWithFullMetadata(registries);
        SmallThingsBlockEntity again = (SmallThingsBlockEntity) BlockEntity.loadStatic(set.getBlockPos(), set.getBlockState(), tag, registries);
        check(helper, again != null && names(again).equals("[wine_glass, mug, potion]"), "the things are kept: " + tag);
        check(helper, again.liquid(0) == Fluids.WATER && again.liquid(1) == null && !again.flower(0).isEmpty()
                && ItemStack.isSameItemSameComponents(again.thing(2), set.thing(2)), "the water, the flower and the potion too: " + tag);
        check(helper, Nbt.getString(tag, "liquid_0").orElse("").equals("minecraft:water"), "the drink by its name: " + tag);
        // a drink whose add-on is gone, and a thing whose mod is: an empty glass, and no gap
        tag.putString("liquid_0", "gone:wine");
        Nbt.getCompoundOrEmpty(Nbt.getListOrEmpty(tag, "Items"), 1).putString("id", "gone:cup");
        again = (SmallThingsBlockEntity) BlockEntity.loadStatic(set.getBlockPos(), set.getBlockState(), tag, registries);
        check(helper, again != null && names(again).equals("[wine_glass, potion]") && again.liquid(0) == null && !again.flower(0).isEmpty(),
                "with a mod gone the rest is kept: " + (again == null ? tag : names(again)));
        helper.succeed();
    }

    /** Every set of up to four things there can be, by their widths, facing each way: apart, on the block, dishes in front. */
    private static void layout(GameTestHelper helper) {
        double[] widths = {1, 1.5, 1.75, 2, 2.5, 3, 3.4}; // the last a bowl
        List<int[]> sets = new ArrayList<>();
        for (int n = 1; n <= SmallThings.MOST; n++) {
            for (int code = 0; code < Math.pow(widths.length, n); code++) {
                int[] set = new int[n];
                int bowls = 0;
                for (int i = 0, rest = code; i < n; i++, rest /= widths.length) {
                    set[i] = rest % widths.length;
                    bowls += set[i] == widths.length - 1 ? 1 : 0;
                }
                if (bowls <= 2) {
                    sets.add(set);
                }
            }
        }
        check(helper, sets.size() > 2000, "every set is tried: " + sets.size());
        for (int[] set : sets) {
            double[] half = new double[set.length];
            boolean[] front = new boolean[set.length];
            for (int i = 0; i < set.length; i++) {
                half[i] = widths[set[i]];
                front[i] = set[i] == widths.length - 1;
            }
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                double[][] at = SmallThingsLayout.spots(half, front, facing);
                String what = java.util.Arrays.toString(half) + " facing " + facing + ": " + java.util.Arrays.deepToString(at);
                for (int i = 0; i < at.length; i++) {
                    check(helper, at[i][0] - half[i] >= 0 && at[i][0] + half[i] <= 16 && at[i][1] - half[i] >= 0 && at[i][1] + half[i] <= 16,
                            "off the block, " + what);
                    for (int j = 0; j < i; j++) {
                        double apart = Math.max(Math.abs(at[i][0] - at[j][0]), Math.abs(at[i][1] - at[j][1])) - half[i] - half[j];
                        check(helper, apart > 0.05, "one in another by " + -apart + ", " + what);
                        if (at.length > 2 && front[i] != front[j]) {
                            double ahead = (at[i][0] - at[j][0]) * facing.getStepX() + (at[i][1] - at[j][1]) * facing.getStepZ();
                            // three beside a bowl: the third stands next to it in front
                            check(helper, (front[i] ? ahead : -ahead) > -1, "a dish behind, " + what);
                        }
                    }
                }
            }
        }
        helper.succeed();
    }

    private static void partOff(GameTestHelper helper) {
        helper.setBlock(AT.below(), Blocks.OAK_PLANKS);
        ServerPlayer player = player(helper);
        WorldFeatures.Choice was = WorldFeatures.current();
        try {
            WorldFeatures.restore(new WorldFeatures.Choice(null, Map.of(SmallThings.PART, false)));
            helper.setBlock(AT, ModBlocks.WINE_GLASS.get());
            for (ItemStack held : List.of(new ItemStack(Items.CANDLE), new ItemStack(Items.SEA_PICKLE), new ItemStack(Items.TURTLE_EGG))) {
                use(helper, player, held, false, AT, 8, 3, 8);
                check(helper, helper.getBlockState(AT).is(ModBlocks.WINE_GLASS.get()), held + " is not mixed with the part off");
                helper.setBlock(AT.above(), Blocks.AIR); // where vanilla lays an egg used on a glass
            }
            helper.setBlock(AT, Blocks.CANDLE);
            ItemStack mug = new ItemStack(ModItems.MUG.get());
            use(helper, player, mug, false, AT, 8, 6, 8);
            check(helper, helper.getBlockState(AT).is(Blocks.CANDLE) && mug.getCount() == 1, "nor anything beside a candle");
            helper.setBlock(AT, ModBlocks.WINE_GLASS.get());
            use(helper, player, mug, false, AT, 8, 3, 8);
            check(helper, names(set(helper)).equals("[wine_glass, mug]"), "ours are: " + names(set(helper)));
            WorldFeatures.restore(new WorldFeatures.Choice(null, Map.of()));
            use(helper, player, new ItemStack(Items.CANDLE), false, AT, 8, 3, 8);
            check(helper, set(helper).count() == 3, "and with it on, a candle among them");
            WorldFeatures.restore(new WorldFeatures.Choice(null, Map.of(SmallThings.PART, false)));
            onThing(helper, player, ItemStack.EMPTY, true, 2);
            check(helper, set(helper).count() == 2 && player.getInventory().countItem(Items.CANDLE) == 1, "what stood mixed stays, and is taken with it off");
        } finally {
            WorldFeatures.restore(was);
        }
        helper.succeed();
    }

    /** A thing of an add-on's: here a button, set down plain, on a block of its own that is a stone button's. */
    private static final class Buttons implements SmallThing {
        @Override
        public boolean is(ItemStack stack) {
            return stack.is(Items.STICK);
        }

        @Override
        public double half(ItemStack stack) {
            return 2.5;
        }

        @Override
        public double top(ItemStack stack) {
            return 11.5;
        }

        @Override
        public int most() {
            return 1;
        }

        @Override
        public @Nullable List<ItemStack> standing(LevelReader level, BlockPos pos, BlockState state) {
            return state.is(Blocks.OAK_SAPLING) ? List.of(new ItemStack(Items.STICK)) : null;
        }

        @Override
        public @Nullable BlockState alone(List<ItemStack> things, Direction facing, boolean lit) {
            return things.size() == 1 ? Blocks.TORCH.defaultBlockState() : null;
        }

        @Override
        public @Nullable BlockState look(ItemStack stack, Direction facing, boolean lit, boolean flower) {
            return null;
        }

        @Override
        public boolean asItem() {
            return true;
        }
    }

    private static void addOns(GameTestHelper helper) {
        helper.setBlock(AT.below(), Blocks.OAK_PLANKS);
        ServerPlayer player = player(helper);
        SmallThing kind = new Buttons();
        // only on this test's block: others run beside it
        TablewareDrinks.Taking taking = (level, pos, who, place) -> {
            if (!pos.equals(helper.absolutePos(AT)) || TablewareBlock.liquid(level, pos, place) != Fluids.WATER) {
                return null;
            }
            if (!level.isClientSide()) {
                who.setItemInHand(InteractionHand.MAIN_HAND, SmallThings.take(level, pos, place));
            }
            return InteractionResult.SUCCESS;
        };
        SmallThings.register(kind);
        TablewareDrinks.register(taking);
        try {
            helper.setBlock(AT, ModBlocks.MUG.get());
            ItemStack sticks = new ItemStack(Items.STICK, 2);
            use(helper, player, sticks, false, AT, 8, 3, 8);
            check(helper, names(set(helper)).equals("[mug, stick]") && sticks.getCount() == 1, "an add-on's thing beside a mug: " + names(set(helper)));
            onThing(helper, player, sticks, false, 0);
            check(helper, set(helper).count() == 2 && sticks.getCount() == 1, "no more of them than it says");
            BlockHitResult hit = new BlockHitResult(Vec3.atLowerCornerOf(helper.absolutePos(AT))
                    .add(set(helper).spots()[0][0] / 16, 0.2, set(helper).spots()[0][1] / 16), Direction.UP, helper.absolutePos(AT), false);
            check(helper, TablewareBlock.placeAt(helper.getLevel(), helper.absolutePos(AT), hit) == 0, "an add-on finds the mug aimed at");
            check(helper, TablewareBlock.fill(helper.getLevel(), helper.absolutePos(AT), 0, Fluids.WATER)
                    && !TablewareBlock.fill(helper.getLevel(), helper.absolutePos(AT), 0, Fluids.WATER)
                    && !TablewareBlock.fill(helper.getLevel(), helper.absolutePos(AT), 1, Fluids.WATER), "and fills it once, and not the other thing");
            onThing(helper, player, ItemStack.EMPTY, false, 0);
            check(helper, player.getMainHandItem().is(ModItems.MUG.get()) && !player.getMainHandItem().getComponentsPatch().isEmpty(),
                    "its way of taking a drink is asked: " + player.getMainHandItem());
            check(helper, helper.getBlockState(AT).is(Blocks.TORCH), "and its thing left alone has its own block: " + helper.getBlockState(AT));
            // the full mug goes back beside, sneaking, and holds its water still
            helper.setBlock(AT, Blocks.CANDLE);
            use(helper, player, player.getMainHandItem(), true, AT, 8, 6, 8);
            check(helper, set(helper).liquid(1) == Fluids.WATER, "a full mug set down sneaking keeps what is in it");
        } finally {
            SmallThings.unregister(kind);
            TablewareDrinks.unregister(taking);
        }
        helper.succeed();
    }

    /** Hundreds of clicks at random on one block, with every kind of thing and an empty hand: nothing is lost or made. */
    private static void anyOrder(GameTestHelper helper) {
        helper.setBlock(AT.below(), Blocks.OAK_PLANKS);
        ServerPlayer player = player(helper);
        RandomSource random = RandomSource.create(helper.getLevel().getGameTime() * 31 + 7);
        List<ItemStack> all = List.of(new ItemStack(Items.CANDLE, 6), new ItemStack(BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation
                .withDefaultNamespace("blue_candle")), 6), new ItemStack(Items.SEA_PICKLE, 6), new ItemStack(Items.TURTLE_EGG, 6),
                new ItemStack(ModItems.WINE_GLASS.get(), 6), new ItemStack(ModItems.MUG.get(), 6), new ItemStack(Items.HONEY_BOTTLE, 6),
                new ItemStack(Items.EXPERIENCE_BOTTLE, 6), new ItemStack(Items.BOWL, 6), new ItemStack(ModCooking.COOKED_RICE.get(), 6),
                CutFlowers.of(Items.ALLIUM).copyWithCount(6));
        all.forEach(stack -> player.getInventory().add(stack.copy()));
        Map<String, Integer> before = every(helper, player);
        int mixed = 0;
        int most = 0;
        StringBuilder done = new StringBuilder();
        for (int click = 0; click < 600; click++) {
            if (helper.getBlockState(AT.above()).is(Blocks.TURTLE_EGG)) { // vanilla lays one in the air over anything
                player.getInventory().add(new ItemStack(Items.TURTLE_EGG, helper.getBlockState(AT.above()).getValue(TurtleEggBlock.EGGS)));
                helper.setBlock(AT.above(), Blocks.AIR);
            }
            // four of one kind are vanilla's own block: nothing goes on it and no hand takes from it, and every click left
            // would be on it (450 of the 600 once, 2026-12-23), so it is broken and the clicks go on
            BlockState full = helper.getBlockState(AT);
            if (count(full) == 4) {
                player.getInventory().add(new ItemStack(full.getBlock(), 4));
                helper.setBlock(AT, Blocks.AIR);
            }
            // the slot chosen, or an empty one, is the hand, so that what comes up or goes down is in the inventory
            int slot = random.nextInt(3) == 0 ? -1 : random.nextInt(all.size());
            int found = slot < 0 ? player.getInventory().getFreeSlot() : player.getInventory().findSlotMatchingItem(all.get(slot));
            if (found < 0) {
                continue;
            }
            ItemStack held = player.getInventory().getItem(found);
            player.getInventory().setItem(found, ItemStack.EMPTY);
            ItemStack stood = player.getMainHandItem();
            boolean sneaking = random.nextBoolean();
            boolean table = random.nextInt(4) == 0 || helper.getBlockState(AT).isAir();
            done.append(held).append(sneaking ? " sneaking" : "").append(table ? " on the table; " : "; ");
            use(helper, player, held, sneaking, table ? AT.below() : AT, 1 + random.nextInt(15), table ? 16 : random.nextInt(8), 1 + random.nextInt(15));
            if (!stood.isEmpty()) {
                player.getInventory().add(stood);
            }
            Map<String, Integer> now = every(helper, player);
            check(helper, now.equals(before), "after " + click + " clicks " + now + ", not " + before + ": ..."
                    + done.substring(Math.max(0, done.length() - 300)) + " " + helper.getBlockState(AT));
            if (helper.getBlockState(AT).is(ModBlocks.SMALL_THINGS.get())) {
                mixed++;
                SmallThingsBlockEntity set = set(helper);
                most = Math.max(most, set.count());
                check(helper, set.count() >= 2 && set.count() <= 4 && set.things().stream().filter(SmallThings.BOWL::is).count() <= 2, "a set of " + names(set));
                check(helper, helper.getBlockState(AT).getValue(SmallThingsBlock.CANDLES) == set.things().stream().filter(SmallThings.CANDLE::is).count(),
                        "its candles counted: " + helper.getBlockState(AT) + names(set));
            }
        }
        check(helper, mixed > 150 && most == 4, "mixed sets stood there after " + mixed + " clicks, of " + most + " at most");
        helper.succeed();
    }

    /** How many candles, sea pickles or turtle eggs vanilla's block of them has; 0 for another block. */
    private static int count(BlockState state) {
        for (var number : List.of(CandleBlock.CANDLES, SeaPickleBlock.PICKLES, TurtleEggBlock.EGGS)) {
            if (state.hasProperty(number) && !state.is(ModBlocks.SMALL_THINGS.get())) {
                return state.getValue(number);
            }
        }
        return 0;
    }

    /** All there is of each item: with the player, standing on the block, and fallen. */
    private static Map<String, Integer> every(GameTestHelper helper, ServerPlayer player) {
        Map<String, Integer> every = fallen(helper);
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            count(every, player.getInventory().getItem(slot));
        }
        BlockState above = helper.getBlockState(AT.above());
        if (above.is(Blocks.TURTLE_EGG)) {
            count(every, new ItemStack(Items.TURTLE_EGG, above.getValue(TurtleEggBlock.EGGS)));
        }
        BlockState state = helper.getBlockState(AT);
        BlockEntity at = helper.getLevel().getBlockEntity(helper.absolutePos(AT));
        if (at instanceof SmallThingsBlockEntity set) {
            for (int place = 0; place < set.count(); place++) {
                count(every, set.thing(place));
                count(every, set.flower(place));
            }
        } else if (at instanceof PlacedBottlesBlockEntity bottles) {
            for (int place = 0; place < bottles.count(); place++) {
                count(every, bottles.bottle(place));
                count(every, bottles.flower(place));
            }
        } else if (at instanceof dev.nookworks.cooking.PlacedBowlsBlockEntity bowls) {
            for (int place = 0; place < bowls.count(); place++) {
                count(every, bowls.bowl(place));
            }
        } else if (state.is(Blocks.SEA_PICKLE)) {
            count(every, new ItemStack(Items.SEA_PICKLE, state.getValue(SeaPickleBlock.PICKLES)));
        } else if (state.is(Blocks.TURTLE_EGG)) {
            count(every, new ItemStack(Items.TURTLE_EGG, state.getValue(TurtleEggBlock.EGGS)));
        } else if (state.getBlock() instanceof CandleBlock candle) {
            count(every, new ItemStack(candle, state.getValue(CandleBlock.CANDLES)));
        } else if (state.getBlock() instanceof TablewareBlock ware) {
            count(every, new ItemStack(ware, state.getValue(TablewareBlock.COUNT)));
            if (at instanceof dev.nookworks.decor.TablewareBlockEntity vessels) {
                for (int place = 0; place < state.getValue(TablewareBlock.COUNT); place++) {
                    count(every, vessels.flower(place));
                }
            }
        }
        return every;
    }

    private static void count(Map<String, Integer> every, ItemStack stack) {
        if (!stack.isEmpty()) {
            // a flower may have wilted, in a dry glass: it is one still
            String name = stack.is(ModItems.DEAD_TWIG.get()) ? "cut_flower" : BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
            every.merge(name, stack.getCount(), Integer::sum);
        }
    }
}

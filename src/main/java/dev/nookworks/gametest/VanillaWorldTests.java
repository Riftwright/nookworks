package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import dev.nookworks.Nookworks;
import dev.nookworks.NookworksConfig;
import dev.nookworks.experience.ExperienceFluids;
import dev.nookworks.feature.Earthmover;
import dev.nookworks.feature.Features;
import dev.nookworks.feature.LeftOut;
import dev.nookworks.feature.PartGraph;
import dev.nookworks.feature.PickOneFunction;
import dev.nookworks.feature.Squinting;
import dev.nookworks.feature.VillageMap;
import dev.nookworks.mercury.MercuryFluids;
import dev.nookworks.oil.LeftoverRecipe;
import dev.nookworks.oil.OilFluids;
import dev.nookworks.pearl.LodestoneNames;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModConditions;
import dev.nookworks.registry.ModStats;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.ServerRecipeBook;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.conditions.ICondition;
import dev.nookworks.port.storage.Nbt;

/**
 * A world with every part of the features list switched off is vanilla's with Nookworks installed (the user, 2026-12-17:
 * 「「Nookworksを入れても、バニラと同じにできる」くらいにしたいところです」): nothing of ours to be had, no tab, no statistics, and
 * vanilla's things doing as vanilla's do - each checked with the parts on as well, so a check that cannot fail is seen.
 */
final class VanillaWorldTests {
    private VanillaWorldTests() {}

    static void register() {
        NookworksGameTests.test("a_world_with_every_part_off_has_nothing_of_ours", VanillaWorldTests::nothingOfOurs);
        NookworksGameTests.test("vanilla_things_stay_vanilla_with_every_part_off", VanillaWorldTests::vanillaThings);
        NookworksGameTests.test("the_creative_tabs_have_nothing_of_ours_with_every_part_off", VanillaWorldTests::creativeTabs);
        NookworksGameTests.test("what_nothing_makes_keeps_no_tab_and_no_part", VanillaWorldTests::neverMade);
        NookworksGameTests.test("with_every_part_off_the_commands_are_there_for_what_is_left", VanillaWorldTests::commands);
        NookworksGameTests.test("every_advancement_under_our_tab_goes_with_it", VanillaWorldTests::advancementsGoWithTheTab);
        NookworksGameTests.test("a_recipe_made_of_nothing_of_ours_has_a_condition", VanillaWorldTests::recipesOfNothingOfOurs);
        NookworksGameTests.test("every_wandering_trader_has_his_rare_trade", VanillaWorldTests::rareTrade);
        NookworksGameTests.test("what_was_earned_and_learned_waits_for_its_part", VanillaWorldTests::earnedWaits);
        NookworksGameTests.test("the_liquids_go_with_their_buckets_and_bottles", VanillaWorldTests::liquids);
    }

    /**
     * Runs {@code run} with every row of the features list off, as its top switch leaves a world - every part, and the
     * switches and parts' settings with them - and puts all back after.
     */
    private static void allOff(Runnable run) {
        Map<String, Boolean> off = new HashMap<>();
        Features.PARTS.keySet().forEach(part -> off.put(part, false));
        List<net.neoforged.neoforge.common.ModConfigSpec.BooleanValue> settings = new java.util.ArrayList<>();
        Features.SWITCHES.values().forEach(s -> settings.add(NookworksConfig.bool(s.setting())));
        Features.PART_SETTINGS.values().forEach(path -> settings.add(NookworksConfig.bool(path)));
        List<Boolean> were = settings.stream().map(net.neoforged.neoforge.common.ModConfigSpec.BooleanValue::get).toList();
        dev.nookworks.feature.WorldFeatures.Choice was = dev.nookworks.feature.WorldFeatures.current();
        try {
            dev.nookworks.feature.WorldFeatures.restore(new dev.nookworks.feature.WorldFeatures.Choice(null, off));
            settings.forEach(value -> value.set(false));
            run.run();
        } finally {
            for (int i = 0; i < settings.size(); i++) {
                settings.get(i).set(were.get(i));
            }
            dev.nookworks.feature.WorldFeatures.restore(was);
        }
    }

    private static void nothingOfOurs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        // the list itself: every switch names an on/off world setting, every row has a picture
        Features.SWITCHES.values().forEach(s -> NookworksConfig.bool(s.setting()));
        Features.PART_SETTINGS.values().forEach(NookworksConfig::bool);
        Features.LAYOUT.values().forEach(ids -> ids.forEach(id -> check(helper, Features.icon(id) != null, "the list draws something by " + id)));
        ModStats.customs().forEach(stat -> check(helper, ModStats.counted().contains(stat.getId().getPath()),
                "the statistics screen knows what counts " + stat.getId()));
        PickOneFunction goods = PickOneFunction.MAP_CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"choices\": [{\"item\": \"nookworks:dice\", \"count\": 1, \"extra_cost\": 2}]}")).getOrThrow();
        LootContext loot = new LootContext.Builder(new LootParams.Builder(level).create(LootContextParamSets.EMPTY)).create(Optional.empty());
        CraftingInput sunflower = CraftingInput.of(1, 1, List.of(new ItemStack(Items.SUNFLOWER)));
        var dyeing = level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, sunflower, level).orElseThrow();
        check(helper, dyeing.value() instanceof LeftoverRecipe, "the sunflower's yellow dye is ours, which can leave seeds: " + dyeing);
        LeftoverRecipe dye = (LeftoverRecipe) dyeing.value();

        allOff(() -> {
            List<String> had = PartGraph.ITEMS.stream().filter(Features::available).toList();
            check(helper, had.isEmpty(), "nothing of ours can be had: " + had);
            check(helper, !new ModConditions.Anything().test(ICondition.IContext.EMPTY), "the advancement tab's root does not load");
            List<String> stats = ModStats.customs().stream().map(s -> s.getId()).filter(ModStats::shown).map(Object::toString).toList();
            check(helper, stats.isEmpty(), "no statistic of ours is listed: " + stats);
            check(helper, !Earthmover.offered(), "Earthmover is offered nowhere, nor shown in the creative tab");
            check(helper, goods.apply(new ItemStack(Items.STICK), loot).isEmpty(), "the trader has no goods of ours: his offer is dropped");
            check(helper, dye.getRemainingItems(sunflower).getFirst().isEmpty(), "a sunflower gives vanilla's yellow dye and no seeds");
        });
        check(helper, new ModConditions.Anything().test(ICondition.IContext.EMPTY) && ModStats.shown(ModStats.MERCURY_MADE.getId())
                && Earthmover.offered(), "with the parts on, the tab, the statistics and Earthmover are back");
        check(helper, goods.apply(new ItemStack(Items.STICK), loot).is(Items.STICK) == false, "and the trader sells the Dice");
        check(helper, !dye.getRemainingItems(sunflower).getFirst().isEmpty(), "and the sunflower leaves its seeds");
        helper.succeed();
    }

    /**
     * Creative mode's Generator, which nothing makes, says nothing of whether anything of ours is had, nor of whether
     * its part is left with anything (CLI review 2026-12-17, 8): with the Generators on and the Machine Chassis off,
     * the Nookworks advancement tab does not load and the Generators show taken; with the chassis on, both are back.
     */
    private static void neverMade(GameTestHelper helper) {
        check(helper, !PartGraph.everHad("nookworks:creative_generator") && PartGraph.everHad("nookworks:generator"),
                "the creative Generator is made by nothing, the Generator is");
        dev.nookworks.feature.WorldFeatures.Choice was = dev.nookworks.feature.WorldFeatures.current();
        try {
            for (boolean chassis : new boolean[] {false, true}) {
                Map<String, Boolean> parts = new HashMap<>();
                Features.PARTS.keySet().forEach(part -> parts.put(part, part.equals("generators") || chassis && part.equals("machine_chassis")));
                dev.nookworks.feature.WorldFeatures.restore(new dev.nookworks.feature.WorldFeatures.Choice(null, parts));
                java.util.function.Predicate<String> on = part -> parts.getOrDefault(part, true);
                java.util.Set<String> lost = PartGraph.lost(on, List.of());
                boolean taken = dev.nookworks.feature.PartsChange.taken("generators", on, lost);
                boolean tab = new ModConditions.Anything().test(ICondition.IContext.EMPTY);
                check(helper, chassis ? !taken && tab : taken && !tab,
                        "the Generators alone" + (chassis ? ", the chassis on" : "") + ": taken " + taken + ", the tab " + tab);
            }
        } finally {
            dev.nookworks.feature.WorldFeatures.restore(was);
        }
        helper.succeed();
    }

    /**
     * With every part off, /nookworks is there only for what the world still holds: an If already made, a photo already
     * taken (switched off, they took the commands that see to them: the review before 1.15.0). What tells is the world's
     * folder, as the commands are made before there is a level: it is looked at as the game itself fills it.
     */
    private static void commands(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        java.nio.file.Path here = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT);
        java.nio.file.Path bare;
        try {
            bare = java.nio.file.Files.createTempDirectory("nookworks-bare-world");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        int number = dev.nookworks.photo.Photos.add(server, new dev.nookworks.photo.Photo(new byte[dev.nookworks.photo.Photo.BYTES], "tester",
                java.util.UUID.randomUUID(), 0, false));
        check(helper, number > 0, "a photo taken in this world");
        // this world's data packs listed again, as it opened: another test may have opened one of its own since
        dev.nookworks.feature.WorldFeatures.Choice was = dev.nookworks.feature.WorldFeatures.current();
        net.minecraft.server.packs.repository.ServerPacksSource.createPackRepository(
                ((dev.nookworks.mixin.MinecraftServerAccessor) server).nookworks$getStorageSource());
        java.nio.file.Path asked = dev.nookworks.feature.WorldFeatures.folder();
        dev.nookworks.feature.WorldFeatures.restore(was);
        check(helper, asked != null && asked.toAbsolutePath().normalize().equals(here.toAbsolutePath().normalize()), "the world asked about is this one: " + asked);
        boolean[] parts = {dev.nookworks.ifworld.IfCommands.offered((java.nio.file.Path) null), dev.nookworks.photo.PhotoCommands.offered((java.nio.file.Path) null)};
        check(helper, parts[0] && parts[1], "with the parts on, both are there in any world, one being made too");
        allOff(() -> {
            check(helper, !dev.nookworks.ifworld.IfCommands.offered(bare) && !dev.nookworks.photo.PhotoCommands.offered(bare)
                    && !dev.nookworks.ifworld.IfCommands.offered((java.nio.file.Path) null) && !dev.nookworks.photo.PhotoCommands.offered((java.nio.file.Path) null),
                    "with them off, neither in a world that never had them");
            check(helper, dev.nookworks.photo.PhotoCommands.offered(here), "/nookworks photo where a photo is kept");
            java.nio.file.Path made = net.minecraft.world.level.dimension.DimensionType.getStorageFolder(dev.nookworks.ifworld.IfWorld.KEY, bare);
            check(helper, made.equals(bare.resolve("dimensions").resolve("nookworks").resolve(dev.nookworks.ifworld.IfWorld.KEY.location().getPath())), "the If's folder: " + made);
            check(helper, made.toFile().mkdirs() && dev.nookworks.ifworld.IfCommands.offered(bare), "/nookworks if where an If is kept");
        });
        for (java.nio.file.Path p = net.minecraft.world.level.dimension.DimensionType.getStorageFolder(dev.nookworks.ifworld.IfWorld.KEY, bare);
                p != null && p.startsWith(bare); p = p.getParent()) {
            p.toFile().delete();
        }
        helper.succeed();
    }

    /** Every advancement with one of ours for parent has a condition, as the tab's root has: without it, it was a fault in the log once the root was gone. */
    private static void advancementsGoWithTheTab(GameTestHelper helper) {
        var found = helper.getLevel().getServer().getResourceManager().listResources("advancement",
                id -> id.getNamespace().equals(dev.nookworks.Nookworks.MODID) && id.getPath().endsWith(".json"));
        int[] ours = {0};
        found.forEach((id, resource) -> {
            try (var reader = resource.openAsReader()) {
                var json = JsonParser.parseReader(reader).getAsJsonObject();
                if (json.has("parent") && json.get("parent").getAsString().startsWith("nookworks:")) {
                    ours[0]++;
                    check(helper, json.has("neoforge:conditions"), id + " stays when its parent goes");
                }
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
        check(helper, ours[0] > 20, "looked at our tab's: " + ours[0]);
        helper.succeed();
    }

    /**
     * PORT: a recipe of ours that asks for no item of ours goes by a condition, or it would stay in a world with every part
     * off (the ways from flour, which another mod's flour makes: the ports' review before 1.15.0).
     */
    private static void recipesOfNothingOfOurs(GameTestHelper helper) {
        var found = helper.getLevel().getServer().getResourceManager().listResources("recipe",
                id -> id.getNamespace().equals(dev.nookworks.Nookworks.MODID) && id.getPath().endsWith(".json"));
        List<String> stay = new java.util.ArrayList<>();
        found.forEach((id, resource) -> {
            try (var reader = resource.openAsReader()) {
                var json = JsonParser.parseReader(reader).getAsJsonObject();
                boolean condition = json.has("neoforge:conditions");
                List.of("type", "result").forEach(json::remove);
                if (!condition && !json.toString().contains("nookworks:")) {
                    stay.add(id.getPath());
                }
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
        check(helper, found.size() > 300 && stay.isEmpty(), "of " + found.size() + " recipes, made of nothing of ours and always there: " + stay);
        helper.succeed();
    }

    /**
     * PORT: 1.21.1's trader draws his one rare trade once and goes without where it gives none (26.3's draws on), so ours,
     * with nothing left to sell, gives another of the same pool: no listing of the pool ever gives nothing. (Asked of the
     * pool: the test server's traders use the trade rebalance's lists, its every experiment being on.)
     */
    private static void rareTrade(GameTestHelper helper) {
        for (boolean on : new boolean[] {false, true}) {
            int[] nothing = {0};
            java.util.Set<String> sold = new java.util.TreeSet<>();
            Runnable draws = () -> {
                WanderingTrader trader = net.minecraft.world.entity.EntityType.WANDERING_TRADER.create(helper.getLevel());
                var pool = net.minecraft.world.entity.npc.VillagerTrades.WANDERING_TRADER_TRADES.get(2);
                for (int i = 0; i < 1400; i++) {
                    var offer = pool[i % pool.length].getOffer(trader, trader.getRandom());
                    if (offer == null) {
                        nothing[0]++;
                    } else {
                        sold.add(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(offer.getResult().getItem()).toString());
                    }
                }
            };
            if (on) {
                draws.run();
            } else {
                allOff(draws);
            }
            boolean ours = sold.stream().anyMatch(id -> id.startsWith("nookworks:"));
            check(helper, nothing[0] == 0 && ours == on && sold.contains("minecraft:podzol"), "with the parts " + (on ? "on" : "off")
                    + ", of 1400 draws " + nothing[0] + " gave nothing; sold " + sold);
        }
        helper.succeed();
    }

    /**
     * The creative tabs built as the creative screen builds them: with every part off no tab holds a thing of ours, nor
     * a book of our enchantments in vanilla's Ingredients tab (and the building does not throw); with them on, both are there.
     */
    private static void creativeTabs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        allOff(() -> {
            List<String> ours = tabsHold(level);
            check(helper, ours.isEmpty(), "with every part off the tabs hold nothing of ours: " + ours.stream().limit(8).toList());
        });
        List<String> ours = tabsHold(level);
        check(helper, ours.contains("book:" + Earthmover.KEY.location()) && ours.contains("book:" + dev.nookworks.feature.Rootbound.KEY.location())
                        == dev.nookworks.feature.Rootbound.offered() // beside another mod that fells trees it stands down
                && ours.contains("nookworks:crusher"),
                "with the parts on, the tabs hold our things and the Earthmover book: " + ours.size());
        net.minecraft.world.item.CreativeModeTabs.tryRebuildTabContents(level.enabledFeatures(), true, level.registryAccess());
        helper.succeed();
    }

    /** Our items, and books of our enchantments, in every creative tab and the search, built afresh. */
    private static List<String> tabsHold(ServerLevel level) {
        // built with another "has permissions" than last time, so it is built again and not kept from before
        net.minecraft.world.item.CreativeModeTabs.tryRebuildTabContents(level.enabledFeatures(), false, level.registryAccess());
        net.minecraft.world.item.CreativeModeTabs.tryRebuildTabContents(level.enabledFeatures(), true, level.registryAccess());
        java.util.Set<String> ours = new java.util.TreeSet<>();
        for (var tab : net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB) {
            java.util.List<ItemStack> all = new java.util.ArrayList<>(tab.getDisplayItems());
            all.addAll(tab.getSearchTabDisplayItems());
            for (ItemStack stack : all) {
                var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
                if (id.getNamespace().equals(dev.nookworks.Nookworks.MODID)) {
                    ours.add(id.toString());
                }
                var stored = stack.get(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS);
                if (stored != null) {
                    stored.keySet().forEach(e -> e.unwrapKey().filter(k -> k.location().getNamespace().equals(dev.nookworks.Nookworks.MODID))
                            .ifPresent(k -> ours.add("book:" + k.location())));
                }
            }
        }
        return List.copyOf(ours);
    }

    private static void vanillaThings(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos ceiling = new BlockPos(1, 4, 1);
        BlockPos lantern = ceiling.below();
        BlockPos shelf = new BlockPos(3, 1, 1);
        BlockPos cauldron = new BlockPos(5, 1, 1);
        BlockPos dispenser = new BlockPos(4, 1, 1);
        BlockPos lodestoneBase = new BlockPos(1, 1, 3);
        helper.setBlock(ceiling, Blocks.STONE);
        helper.setBlock(shelf, Blocks.STONE);
        helper.setBlock(lodestoneBase, Blocks.STONE);
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(2.5, 2, 3.5));
        player.moveTo(near.x, near.y, near.z);
        WanderingTrader trader = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.WANDERING_TRADER, new BlockPos(6, 1, 4));

        allOff(() -> check(helper, !happens(helper, player, lantern, shelf, cauldron, dispenser, lodestoneBase, trader, "off"),
                "with every part off, nothing of ours happens to vanilla's things"));
        // the same with the parts on: each of them does happen, so the checks above could have failed
        check(helper, happens(helper, player, lantern, shelf, cauldron, dispenser, lodestoneBase, trader, "on"),
                "with the parts on, each of them happens");
        level.getServer().getPlayerList().remove(player);
        trader.discard();
        helper.succeed();
    }

    /**
     * Does each thing of ours to vanilla's things, from a clean start; whether every one of them happened (with {@code
     * expect} "on") or whether any did (with "off"), each told in the check's words.
     */
    private static boolean happens(GameTestHelper helper, ServerPlayer player, BlockPos lantern, BlockPos shelf, BlockPos cauldron,
            BlockPos dispenser, BlockPos lodestoneBase, WanderingTrader trader, String expect) {
        ServerLevel level = helper.getLevel();
        boolean on = expect.equals("on");
        java.util.List<String> did = new java.util.ArrayList<>();
        java.util.List<String> didNot = new java.util.ArrayList<>();
        java.util.function.BiConsumer<String, Boolean> note = (what, happened) -> (happened ? did : didNot).add(what);

        // a lantern put out by a sneaking empty hand
        helper.setBlock(lantern, Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true));
        player.setShiftKeyDown(true);
        use(helper, player, lantern, Direction.NORTH, ItemStack.EMPTY);
        note.accept("lantern put out", helper.getBlockState(lantern).is(ModBlocks.UNLIT_LANTERN.get()));
        // a book set down on a block
        helper.setBlock(shelf.above(), Blocks.AIR);
        use(helper, player, shelf, Direction.UP, new ItemStack(Items.BOOK));
        note.accept("book set down", helper.getBlockState(shelf.above()).is(ModBlocks.PLACED_BOOKS.get()));
        player.setShiftKeyDown(false);
        // a lodestone set down is named
        helper.setBlock(lodestoneBase.above(), Blocks.AIR);
        use(helper, player, lodestoneBase, Direction.UP, new ItemStack(Items.LODESTONE));
        note.accept("lodestone named", helper.getBlockState(lodestoneBase.above()).is(Blocks.LODESTONE)
                && LodestoneNames.of(GlobalPos.of(level.dimension(), helper.absolutePos(lodestoneBase.above()))).isPresent());
        // kelp eaten
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.KELP));
        player.stopUsingItem();
        player.getFoodData().setFoodLevel(10);
        player.getMainHandItem().use(level, player, InteractionHand.MAIN_HAND);
        if (dev.nookworks.NookworksStartupConfig.EDIBLE_RAW_FOODS.getAsBoolean()) { // PORT: off unless a pack turns it on
            note.accept("kelp eaten", player.isUsingItem());
        }
        player.stopUsingItem();
        // and clicked with: the click passes on to the other hand, as vanilla's does
        boolean clicked = player.gameMode.useItem(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND) != net.minecraft.world.InteractionResult.PASS;
        if (dev.nookworks.NookworksStartupConfig.EDIBLE_RAW_FOODS.getAsBoolean()) { // PORT: as above
            note.accept("kelp takes the click", clicked);
        }
        player.stopUsingItem();
        // a fish hung in the sun
        var fish = dev.nookworks.rope.HungItemEntity.onSpan(level, helper.absolutePos(lantern), helper.absolutePos(lantern.east(2)), 0.5, new ItemStack(Items.COD));
        fish.dry(level, 12_000, true);
        note.accept("fish dried", !fish.item().is(Items.COD));
        // a flower cut with the Fine Shears, from a dispenser or a hand
        BlockPos flower = shelf.above();
        helper.setBlock(flower, Blocks.POPPY);
        note.accept("flower cut", dev.nookworks.decor.CutFlowers.cut(level, helper.absolutePos(flower), null, Direction.UP));
        helper.setBlock(flower, Blocks.AIR);
        // squinting
        Squinting.set(player, true);
        note.accept("squinting", player.getData(Squinting.SQUINTING));
        Squinting.set(player, false);
        // a trader's village map, for a player who has never been in one
        // (decided at all: with no village near the test there is no map to sell either way)
        trader.getPersistentData().remove("nookworks:village_map_decided");
        VillageMap.offerTo(trader, player, 0.0);
        note.accept("village map decided", Nbt.getBooleanOr(trader.getPersistentData(), "nookworks:village_map_decided", false));
        // a dispenser's water bucket into the cauldron in front of it
        helper.setBlock(cauldron, Blocks.CAULDRON);
        helper.setBlock(dispenser, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST));
        BlockPos at = helper.absolutePos(dispenser);
        if (level.getBlockEntity(at) instanceof DispenserBlockEntity box) {
            box.setItem(0, new ItemStack(Items.WATER_BUCKET));
            level.getBlockState(at).tick(level, at, level.getRandom());
        }
        note.accept("cauldron filled", helper.getBlockState(cauldron).is(Blocks.WATER_CAULDRON));
        if (on ? !didNot.isEmpty() : !did.isEmpty()) {
            helper.fail("with the parts " + expect + ": " + (on ? "these did not happen: " + didNot : "these happened: " + did));
        }
        return on;
    }

    private static void use(GameTestHelper helper, ServerPlayer player, BlockPos pos, Direction face, ItemStack held) {
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        BlockPos at = helper.absolutePos(pos);
        Vec3 hit = Vec3.atCenterOf(at).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        player.gameMode.useItemOn(player, helper.getLevel(), held, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, at, false));
    }

    /**
     * A world opened with a part off and then on again (played, 2026-12-22: 33 advancements and 350 recipes were gone for
     * good): what the player earned and learned of the part is read back from the file; what the mod has no more is dropped.
     */
    private static void earnedWaits(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper);
        MinecraftServer server = helper.getLevel().getServer();
        ResourceLocation earned = Nookworks.id("lode_pearl");
        ResourceLocation gone = Nookworks.id("no_such_advancement");
        for (String broken : List.of("[]", "{}", "1", "null")) { // a pack's condition with no name for its type: the world would not open
            check(helper, LeftOut.ours(JsonParser.parseString("[{\"type\": " + broken + "}, {\"type\": \"nookworks:feature_enabled\"}]"))
                    && !LeftOut.ours(JsonParser.parseString("[{\"type\": " + broken + "}]")), "ours is found beside a type of " + broken);
        }
        ServerAdvancementManager none = new ServerAdvancementManager(server.registryAccess());
        check(helper, server.getAdvancements().get(earned) != null && none.get(earned) == null, "the advancement is there with its part on, not with it off");
        try {
            Path file = Files.createTempFile("nookworks-earned", ".json");
            try {
                Files.writeString(file, "{\"" + earned + "\": {\"criteria\": {\"home\": \"2026-12-01 12:00:00 +0900\"}, \"done\": true}, \"" + gone
                        + "\": {\"criteria\": {\"home\": \"2026-12-01 12:00:00 +0900\"}, \"done\": true}, \"DataVersion\": "
                        + SharedConstants.getCurrentVersion().getDataVersion().getVersion() + "}");
                new PlayerAdvancements(server.getFixerUpper(), server.getPlayerList(), none, file, player).save(); // opened with it off, and saved
                String kept = Files.readString(file);
                check(helper, kept.contains(earned.toString()) && !kept.contains(gone.toString()), "kept in the file, what is no more dropped: " + kept);
                PlayerAdvancements back = new PlayerAdvancements(server.getFixerUpper(), server.getPlayerList(), server.getAdvancements(), file, player);
                check(helper, back.getOrStartProgress(server.getAdvancements().get(earned)).isDone(), "and earned with the part on again");
            } finally {
                Files.deleteIfExists(file);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        ResourceLocation learned = Nookworks.id("wrench");
        CompoundTag saved = new CompoundTag(); // PORT: 1.21.1's book is read from a tag and written to one
        saved.put("recipes", ids(learned, Nookworks.id("no_such_recipe")));
        saved.put("toBeDisplayed", ids(learned));
        check(helper, server.getRecipeManager().byKey(learned).isPresent(), "the Wrench has a recipe");
        ServerRecipeBook book = new ServerRecipeBook();
        book.fromNbt(saved, new RecipeManager(server.registryAccess()));
        check(helper, !book.contains(learned), "with its part off the recipe is not known");
        check(helper, book.toNbt().get("recipes").equals(ids(learned)) && book.toNbt().get("toBeDisplayed").equals(ids(learned)), "and is saved: " + book.toNbt());
        ServerRecipeBook respawned = new ServerRecipeBook();
        respawned.copyOverData(book);
        check(helper, !respawned.contains(learned) && respawned.toNbt().get("recipes").equals(ids(learned)), "after a death too: " + respawned.toNbt());
        ServerRecipeBook after = new ServerRecipeBook();
        after.fromNbt(respawned.toNbt(), server.getRecipeManager());
        check(helper, after.contains(learned) && after.toNbt().get("recipes").equals(ids(learned)), "and known with the part on again: " + after.toNbt());
        helper.succeed();
    }

    private static ListTag ids(ResourceLocation... ids) {
        ListTag list = new ListTag();
        java.util.stream.Stream.of(ids).forEach(id -> list.add(StringTag.valueOf(id.toString())));
        return list;
    }

    /** JEI lists every liquid by itself: ours are out of its list while neither their bucket nor their bottle can be had, and in it otherwise. */
    private static void liquids(GameTestHelper helper) {
        check(helper, Features.disabledFluids().isEmpty(), "with the parts on every liquid is listed: " + Features.disabledFluids());
        allOff(() -> check(helper, java.util.Set.copyOf(Features.disabledFluids()).equals(java.util.Set.of(MercuryFluids.SOURCE.get(), ExperienceFluids.SOURCE.get(),
                OilFluids.SOURCE.get(), OilFluids.BIODIESEL.get(), OilFluids.METHANOL.get(), OilFluids.WOOD_VINEGAR.get())),
                "with every part off none of ours is, and vanilla's are: " + Features.disabledFluids()));
        helper.succeed();
    }
}

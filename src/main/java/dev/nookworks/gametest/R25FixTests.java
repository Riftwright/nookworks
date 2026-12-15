package dev.nookworks.gametest;

import static dev.nookworks.gametest.MercuryTests.readAsset;
import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonParser;

import dev.nookworks.Decimals;
import dev.nookworks.Nookworks;
import dev.nookworks.anchor.WarpAnchorBlock;
import dev.nookworks.block.MachineBlock;
import dev.nookworks.block.SconceBlock;
import dev.nookworks.block.WallSconceBlock;
import dev.nookworks.block.WindChimeBlock;
import dev.nookworks.block.TrashCanBlock;
import dev.nookworks.block.RepairBoxBlock;
import dev.nookworks.block.entity.NestedTimerBlockEntity;
import dev.nookworks.cooking.HandMachineBlock;
import dev.nookworks.cooking.KitchenTapBlock;
import dev.nookworks.cooking.NukadokoBlock;
import dev.nookworks.crop.RicePolisherBlock;
import dev.nookworks.decor.ChevalMirrorBlock;
import dev.nookworks.drive.DriveWheelBlock;
import dev.nookworks.fluid.ValveBlock;
import dev.nookworks.furniture.ChairBlock;
import dev.nookworks.furniture.HangingPlanterBlock;
import dev.nookworks.furniture.StoolBlock;
import dev.nookworks.furniture.WallShelfBlock;
import dev.nookworks.mercury.CondenserBlock;
import dev.nookworks.mercury.DistillationColumnBlock;
import dev.nookworks.mobcapture.SpawnEggBrewerBlock;
import dev.nookworks.oil.OilPressBlock;
import dev.nookworks.registry.ModWoods;
import dev.nookworks.rope.FilamentBulbBlock;
import dev.nookworks.spawner.SpawnerControllerBlock;
import dev.nookworks.ventilation.ChimneyBlock;
import dev.nookworks.wood.SupportBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SculkSensorBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.block.state.properties.SculkSensorPhase;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The r25 review (2026-11-28: how each thing of ours sits beside vanilla's), each finding kept fixed: mobs no longer
 * walk into our standing blocks, the Velarium Pickaxe and the hammers get a cluster's full shards, Supports stay wet in
 * water, wooden workstations burn, furniture shows its wood on a map, chimneys sound and play as masonry, a planter's
 * leaves burn, the tags other mods and vanilla read, pick-block on cauldrons and strands, vibrations for things changed
 * by hand, and decimals written as each language writes them.
 */
final class R25FixTests {
    private R25FixTests() {}

    static void register() {
        test("r25_standing_blocks_are_no_way_through_and_stools_still_are", R25FixTests::wayThrough);
        test("r25_velarium_pickaxe_and_hammers_get_a_cluster_s_full_shards", R25FixTests::clusters);
        test("r25_a_support_set_in_water_stays_wet", R25FixTests::wetSupport);
        test("r25_wooden_workstations_and_chips_burn_and_more_foods_compost", R25FixTests::fuelAndCompost);
        test("r25_furniture_and_supports_show_their_wood_on_a_map", R25FixTests::mapColours);
        test("r25_chimneys_and_gravels_sound_and_play_as_their_vanilla_twins", R25FixTests::soundsAndInstruments);
        test("r25_a_hanging_planter_s_leaves_burn_as_vines", R25FixTests::leavesBurn);
        test("r25_tags_vanilla_and_other_mods_read", R25FixTests::tags);
        test("r25_a_sconce_on_a_wall_raises_its_post", R25FixTests::sconceOnWall);
        test("r25_pick_block_on_our_cauldrons_and_a_planter_s_strands", R25FixTests::pickBlock);
        test("r25_food_put_on_a_tray_is_heard_by_a_sculk_sensor", 120, R25FixTests::trayHeard);
        test("r25_a_valve_turned_by_hand_is_heard_by_a_sculk_sensor", 120, R25FixTests::valveHeard);
        test("r25_decimals_are_written_as_each_language_writes_them", R25FixTests::decimals);
        test("r25_texts_no_longer_tell_of_what_changed", R25FixTests::texts);
    }

    private static Block block(String id) {
        Block block = BuiltInRegistries.BLOCK.get(Nookworks.id(id));
        if (block == Blocks.AIR) {
            throw new IllegalStateException("no block " + id);
        }
        return block;
    }

    private static Item item(String id) {
        Item item = BuiltInRegistries.ITEM.get(Nookworks.id(id));
        if (item == Items.AIR) {
            throw new IllegalStateException("no item " + id);
        }
        return item;
    }

    private static <T> TagKey<T> tag(net.minecraft.resources.ResourceKey<? extends net.minecraft.core.Registry<T>> registry, String id) {
        return TagKey.create(registry, ResourceLocation.parse(id));
    }

    /**
     * What stands in a block's space over a step high is no way through (DECISIONS, "Mobs' way through"), every state of
     * every block of these kinds; a stool or a bench, as low as a step, is still walked over.
     */
    private static void wayThrough(GameTestHelper helper) {
        var land = PathComputationType.LAND;
        List<Class<?>> standing = List.of(ChimneyBlock.class, ChevalMirrorBlock.class, TrashCanBlock.class, RepairBoxBlock.class,
                WarpAnchorBlock.class, OilPressBlock.class, RicePolisherBlock.class, NukadokoBlock.class, HandMachineBlock.class,
                SpawnEggBrewerBlock.class, DriveWheelBlock.class, WallShelfBlock.class, ChairBlock.class, FilamentBulbBlock.class,
                HangingPlanterBlock.class, MachineBlock.class, DistillationColumnBlock.class, CondenserBlock.class,
                SpawnerControllerBlock.class, WindChimeBlock.class, KitchenTapBlock.class, SconceBlock.class, WallSconceBlock.class);
        List<Class<?>> found = new ArrayList<>();
        int checked = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals(Nookworks.MODID)) {
                continue;
            }
            if (block instanceof StoolBlock) {
                check(helper, block.defaultBlockState().isPathfindable(land), block + " (a stool or bench) is walked over still");
                continue;
            }
            for (Class<?> kind : standing) {
                if (kind.isInstance(block)) {
                    found.add(kind);
                    for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                        check(helper, !state.isPathfindable(land), state + " should be no way through");
                        checked++;
                    }
                }
            }
        }
        for (Class<?> kind : standing) {
            check(helper, found.contains(kind), "no block of " + kind.getSimpleName() + " was checked");
        }
        check(helper, checked > 100, "only " + checked + " states checked");
        helper.succeed();
    }

    /** An amethyst cluster mined with the Velarium Pickaxe or any hammer gives a pickaxe's four shards; a stick gives two. */
    private static void clusters(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockState cluster = Blocks.AMETHYST_CLUSTER.defaultBlockState();
        List<Item> tools = new ArrayList<>(List.of(item("velarium_pickaxe")));
        BuiltInRegistries.ITEM.getTagOrEmpty(tag(Registries.ITEM, "nookworks:hammers")).forEach(h -> tools.add(h.value()));
        check(helper, tools.size() >= 8, "the hammers are found: " + tools);
        for (Item tool : tools) {
            check(helper, new ItemStack(tool).is(tag(Registries.ITEM, "minecraft:cluster_max_harvestables")), tool + " is a cluster harvester");
            int shards = shards(Block.getDrops(cluster, level, at, null, null, new ItemStack(tool)));
            check(helper, shards == 4, tool + " got " + shards + " shards, not 4");
        }
        int byStick = shards(Block.getDrops(cluster, level, at, null, null, new ItemStack(Items.STICK)));
        check(helper, byStick == 2, "a stick got " + byStick + " shards, not 2"); // the loot table is the one read
        helper.succeed();
    }

    private static int shards(List<ItemStack> drops) {
        return drops.stream().filter(s -> s.is(Items.AMETHYST_SHARD)).mapToInt(ItemStack::getCount).sum();
    }

    /** A Support set down in water by a player keeps the water in its block, as a fence does; set in air it is dry. */
    private static void wetSupport(GameTestHelper helper) {
        BlockPos floor = new BlockPos(1, 1, 1);
        BlockPos wet = floor.above();
        BlockPos dryFloor = new BlockPos(3, 1, 1);
        helper.setBlock(floor, Blocks.STONE);
        helper.setBlock(dryFloor, Blocks.STONE);
        helper.setBlock(wet, Blocks.WATER);
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.CREATIVE);
        place(helper, player, floor, new ItemStack(ModWoods.SUPPORT_ITEMS.get("spruce").get()));
        place(helper, player, dryFloor, new ItemStack(ModWoods.SUPPORT_ITEMS.get("spruce").get()));
        BlockState inWater = helper.getBlockState(wet);
        check(helper, inWater.getBlock() instanceof SupportBlock && inWater.getValue(SupportBlock.WATERLOGGED), "the post in water is wet: " + inWater);
        check(helper, inWater.getFluidState().is(Fluids.WATER), "and holds water");
        BlockState inAir = helper.getBlockState(dryFloor.above());
        check(helper, inAir.getBlock() instanceof SupportBlock && !inAir.getValue(SupportBlock.WATERLOGGED), "the post in air is dry: " + inAir);
        check(helper, SupportBlock.WATERLOGGED.getPossibleValues().size() == 2
                && !ModWoods.SUPPORTS.get("oak").get().defaultBlockState().getValue(SupportBlock.WATERLOGGED),
                "an old world's support loads dry");
        helper.succeed();
    }

    private static void place(GameTestHelper helper, ServerPlayer player, BlockPos on, ItemStack held) {
        BlockPos abs = helper.absolutePos(on);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        player.gameMode.useItemOn(player, helper.getLevel(), held, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(abs).add(0, 0.5, 0), Direction.UP, abs, false));
    }

    private static void fuelAndCompost(GameTestHelper helper) {
        String table = fuel(Items.CRAFTING_TABLE);
        for (String id : List.of("rice_polisher", "nukadoko", "trading_counter")) {
            check(helper, table.equals(fuel(item(id))), id + " burns as a crafting table: " + fuel(item(id)));
        }
        check(helper, fuel(Items.OAK_SLAB).equals(fuel(item("wooden_tray"))), "the Wooden Tray burns as a wooden slab");
        check(helper, fuel(Items.BAMBOO).equals(fuel(item("wood_chips"))), "a wood chip burns as bamboo");
        check(helper, item("crate").builtInRegistryHolder().getData(net.neoforged.neoforge.registries.datamaps.builtin.NeoForgeDataMaps.FURNACE_FUELS) == null, "the Crate, with its contents kept, still does not");
        for (String id : List.of("donut_dough", "french_fries", "salt_onigiri", "carrot_nukazuke", "beetroot_nukazuke", "flour", "breadcrumbs")) {
            check(helper, item(id).builtInRegistryHolder().getData(net.neoforged.neoforge.registries.datamaps.builtin.NeoForgeDataMaps.COMPOSTABLES) != null, id + " goes into a composter");
        }
        check(helper, item("salmon_onigiri").builtInRegistryHolder().getData(net.neoforged.neoforge.registries.datamaps.builtin.NeoForgeDataMaps.COMPOSTABLES) == null, "fish does not, as in vanilla");
        helper.succeed();
    }

    private static String fuel(Item item) {
        return String.valueOf(new ItemStack(item).getBurnTime(net.minecraft.world.item.crafting.RecipeType.SMELTING)); // PORT: 1.21.1's fuel is a data map
    }

    private static void mapColours(GameTestHelper helper) {
        for (String wood : List.of("spruce", "birch", "crimson", "bamboo")) {
            var planks = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(wood + "_planks")).defaultMapColor();
            for (Block block : List.of(ModWoods.CHAIRS.get(wood).get(), ModWoods.DESKS.get(wood).get(), ModWoods.SUPPORTS.get(wood).get(),
                    ModWoods.WALL_SHELVES.get(wood).get(), ModWoods.BENCHES.get(wood).get())) {
                check(helper, block.defaultMapColor() == planks, block + " shows " + wood + "'s planks on a map");
            }
        }
        check(helper, ModWoods.CHAIRS.get("dawnwood").get().defaultMapColor() == ModWoods.DAWNWOOD_PLANKS.get().defaultMapColor(),
                "a Dawnwood chair shows Dawnwood");
        check(helper, ModWoods.CHAIRS.get("spruce").get().defaultMapColor() != ModWoods.CHAIRS.get("birch").get().defaultMapColor(),
                "two woods are told apart");
        helper.succeed();
    }

    private static void soundsAndInstruments(GameTestHelper helper) {
        for (String id : List.of("chimney", "brick_flue")) {
            check(helper, block(id).defaultBlockState().getSoundType() == Blocks.BRICKS.defaultBlockState().getSoundType(),
                    id + " sounds as bricks");
        }
        for (String id : List.of("chimney", "stone_brick_chimney", "nether_brick_chimney", "cobblestone_chimney", "brick_flue",
                "stone_brick_flue", "nether_brick_flue", "cobblestone_flue")) {
            check(helper, block(id).defaultBlockState().instrument() == NoteBlockInstrument.BASEDRUM, id + " plays the bass drum");
        }
        for (String id : List.of("deepslate_gravel", "nether_grit", "end_gravel", "basalt_gravel")) {
            check(helper, block(id).defaultBlockState().instrument() == Blocks.GRAVEL.defaultBlockState().instrument(), id + " plays as gravel");
        }
        for (String id : List.of("iron_storage_barrel", "velarium_storage_barrel", "rice_polisher", "nukadoko", "oil_press",
                "trading_counter", "wooden_tray", "standing_mirror", "if_mirror")) {
            check(helper, block(id).defaultBlockState().instrument() == NoteBlockInstrument.BASS, id + " plays the bass, as wood");
        }
        check(helper, Blocks.STONE.defaultBlockState().getSoundType() == SoundType.STONE, "bricks' sound is stone's");
        helper.succeed();
    }

    private static void leavesBurn(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 2, 1);
        for (String id : List.of("hanging_planter_green_trail", "hanging_planter_pink_trail")) {
            BlockState strands = block(id).defaultBlockState();
            int catches = strands.getFireSpreadSpeed(helper.getLevel(), helper.absolutePos(at), Direction.UP);
            int burns = strands.getFlammability(helper.getLevel(), helper.absolutePos(at), Direction.UP);
            check(helper, catches == Blocks.VINE.defaultBlockState().getFireSpreadSpeed(helper.getLevel(), helper.absolutePos(at), Direction.UP)
                    && burns == Blocks.VINE.defaultBlockState().getFlammability(helper.getLevel(), helper.absolutePos(at), Direction.UP),
                    id + " burns as vines: " + catches + "/" + burns);
        }
        check(helper, block("hanging_planter_green").defaultBlockState().getFlammability(helper.getLevel(), helper.absolutePos(at), Direction.UP) == 0,
                "the glazed bowl does not");
        helper.succeed();
    }

    private static void tags(GameTestHelper helper) {
        BlockState log = block("dawnwood_log").defaultBlockState();
        check(helper, log.is(BlockTags.OVERWORLD_NATURAL_LOGS) && log.is(BlockTags.SNAPS_GOAT_HORN), "a goat's horn snaps on a Dawnwood log");
        // PORT: NeoForge 21.1 has no #c:natural_logs over its per-dimension parts: ours goes into the Overworld's part
        check(helper, log.is(tag(Registries.BLOCK, "c:natural_logs/overworld")), "Dawnwood Log is a natural log");
        check(helper, !block("stripped_dawnwood_log").defaultBlockState().is(BlockTags.OVERWORLD_NATURAL_LOGS), "a stripped one is not");
        check(helper, block("dawnwood_wood").defaultBlockState().is(tag(Registries.BLOCK, "c:natural_woods"))
                && new ItemStack(item("dawnwood_wood")).is(tag(Registries.ITEM, "c:natural_woods")), "Dawnwood Wood is a natural wood");
        TagKey<Item> buckets = tag(Registries.ITEM, "c:buckets");
        for (String id : List.of("mercury_bucket", "experience_bucket", "vegetable_oil_bucket", "biodiesel_bucket", "methanol_bucket",
                "wood_vinegar_bucket")) {
            check(helper, new ItemStack(item(id)).is(buckets), id + " is a bucket to other mods");
        }
        for (String id : List.of("deepslate_gravel", "nether_grit", "end_gravel", "basalt_gravel")) {
            BlockState gravel = block(id).defaultBlockState();
            check(helper, gravel.is(tag(Registries.BLOCK, "c:gravels")) && new ItemStack(item(id)).is(tag(Registries.ITEM, "c:gravels"))
                    && gravel.is(BlockTags.BAMBOO_PLANTABLE_ON) && gravel.is(BlockTags.ENDERMAN_HOLDABLE), id + " is a gravel as vanilla's is");
        }
        // PORT: 1.21.1 has no #minecraft:lanterns, and no copper lanterns (ours are left out with them): recycled only
        for (String id : List.of("unlit_lantern", "unlit_soul_lantern")) {
            check(helper, new ItemStack(item(id)).is(tag(Registries.ITEM, "nookworks:recyclable")), id + " is recycled as a lantern");
        }
        TagKey<Item> melee = tag(Registries.ITEM, "c:tools/melee_weapon");
        check(helper, new ItemStack(item("velarium_sword")).is(melee) && new ItemStack(item("velarium_axe")).is(melee),
                "the Velarium Sword and Axe are melee weapons");
        check(helper, new ItemStack(item("iron_hammer")).is(tag(Registries.ITEM, "minecraft:breaks_decorated_pots")), "a hammer shatters a pot, as a pickaxe does");
        check(helper, new ItemStack(item("golden_hammer")).is(tag(Registries.ITEM, "minecraft:piglin_loved")), "piglins love the Golden Hammer");
        check(helper, !new ItemStack(item("iron_hammer")).is(tag(Registries.ITEM, "minecraft:piglin_loved")), "not the iron one");
        check(helper, new ItemStack(item("nook_dowsing_rod")).is(tag(Registries.ITEM, "minecraft:enchantable/durability")), "the Dowsing Rod takes Unbreaking and Mending");
        for (String id : List.of("soap", "oil_can", "fireproof_coating")) {
            check(helper, !new ItemStack(item(id)).is(tag(Registries.ITEM, "minecraft:enchantable/durability")), id + " counts uses: no Mending");
        }
        helper.succeed();
    }

    /** A straight run of wall raises its post under a Sconce, as under a torch; without one it stays low. */
    private static void sconceOnWall(GameTestHelper helper) {
        BlockPos middle = new BlockPos(2, 2, 1);
        for (int x = 1; x <= 3; x++) {
            helper.setBlock(new BlockPos(x, 1, 1), Blocks.STONE);
            helper.setBlock(new BlockPos(x, 2, 1), Blocks.COBBLESTONE_WALL);
        }
        for (int x = 1; x <= 3; x++) { // each worked out from all its neighbours, as a player's wall is
            BlockPos abs = helper.absolutePos(new BlockPos(x, 2, 1));
            helper.getLevel().setBlock(abs, Block.updateFromNeighbourShapes(helper.getLevel().getBlockState(abs), helper.getLevel(), abs),
                    Block.UPDATE_ALL);
        }
        helper.runAfterDelay(2, () -> {
            check(helper, !helper.getBlockState(middle).getValue(WallBlock.UP), "a straight wall has no post");
            helper.setBlock(middle.above(), block("sconce"));
            helper.runAfterDelay(2, () -> {
                check(helper, helper.getBlockState(middle.above()).is(block("sconce")), "the sconce stands");
                check(helper, helper.getBlockState(middle).getValue(WallBlock.UP), "the wall under the sconce raised its post");
                helper.succeed();
            });
        });
    }

    private static void pickBlock(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        for (String id : List.of("vegetable_oil_cauldron", "methanol_cauldron", "wood_vinegar_cauldron", "biodiesel_cauldron",
                "liquid_experience_cauldron", "mercury_cauldron")) {
            check(helper, block(id).defaultBlockState().getBlock().getCloneItemStack(level, at, block(id).defaultBlockState()).is(Items.CAULDRON), id + " picks the Cauldron");
        }
        check(helper, block("hanging_planter_green_trail").defaultBlockState().getBlock().getCloneItemStack(level, at, block("hanging_planter_green_trail").defaultBlockState())
                .is(item("hanging_planter_green")), "green strands pick the green planter");
        check(helper, block("hanging_planter_pink_trail").defaultBlockState().getBlock().getCloneItemStack(level, at, block("hanging_planter_pink_trail").defaultBlockState())
                .is(item("hanging_planter_pink")), "pink strands pick the pink planter");
        helper.succeed();
    }

    /** A sculk sensor near a Wooden Tray hears food put on it, as it hears a book put on a chiseled bookshelf. */
    private static void trayHeard(GameTestHelper helper) {
        BlockPos tray = new BlockPos(1, 2, 1);
        BlockPos sensor = new BlockPos(4, 2, 1);
        helper.setBlock(tray.below(), Blocks.STONE);
        helper.setBlock(sensor.below(), Blocks.STONE);
        helper.setBlock(tray, block("wooden_tray"));
        helper.setBlock(sensor, Blocks.SCULK_SENSOR);
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        helper.setBlock(new BlockPos(1, 1, 3), Blocks.STONE); // stood still on, not fallen onto: a landing is heard too
        player.moveTo(helper.absoluteVec(new Vec3(1.5, 2, 3.5)));
        helper.runAfterDelay(40, () -> {
            check(helper, SculkSensorBlock.getPhase(helper.getBlockState(sensor)) == SculkSensorPhase.INACTIVE, "the sensor is quiet before");
            BlockPos abs = helper.absolutePos(tray);
            ItemStack cookie = new ItemStack(Items.COOKIE, 4);
            player.setItemInHand(InteractionHand.MAIN_HAND, cookie);
            player.gameMode.useItemOn(player, helper.getLevel(), cookie, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false));
            helper.succeedWhen(() -> check(helper, SculkSensorBlock.getPhase(helper.getBlockState(sensor)) == SculkSensorPhase.ACTIVE,
                    "the sensor heard the cookie put on the tray"));
        });
    }

    /** A Valve turned by hand is heard as a trapdoor opened is. */
    private static void valveHeard(GameTestHelper helper) {
        BlockPos valve = new BlockPos(1, 2, 1);
        BlockPos sensor = new BlockPos(4, 2, 1);
        helper.setBlock(valve.below(), Blocks.STONE);
        helper.setBlock(sensor.below(), Blocks.STONE);
        helper.setBlock(valve, block("valve"));
        helper.setBlock(sensor, Blocks.SCULK_SENSOR);
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        helper.setBlock(new BlockPos(1, 1, 3), Blocks.STONE);
        player.moveTo(helper.absoluteVec(new Vec3(1.5, 2, 3.5)));
        helper.runAfterDelay(40, () -> {
            check(helper, SculkSensorBlock.getPhase(helper.getBlockState(sensor)) == SculkSensorPhase.INACTIVE, "the sensor is quiet before");
            boolean was = helper.getBlockState(valve).getValue(ValveBlock.OPEN);
            BlockPos abs = helper.absolutePos(valve);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.gameMode.useItemOn(player, helper.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false));
            check(helper, helper.getBlockState(valve).getValue(ValveBlock.OPEN) != was, "the valve turned");
            helper.succeedWhen(() -> check(helper, SculkSensorBlock.getPhase(helper.getBlockState(sensor)) == SculkSensorPhase.ACTIVE,
                    "the sensor heard the valve turned"));
        });
    }

    private static void decimals(GameTestHelper helper) {
        check(helper, Decimals.of(0.5, 2).getString().equals("0.5"), "0.5 in English: " + Decimals.of(0.5, 2).getString());
        check(helper, Decimals.of(2.0, 2).getString().equals("2"), "a whole number plain");
        check(helper, Decimals.fixed(10, 1).getString().equals("10.0"), "fixed keeps its zero");
        check(helper, Decimals.of(1.25, 3).getString().equals("1.25"), "two places");
        Component half = Decimals.of(0.5, 2);
        check(helper, half.getContents() instanceof TranslatableContents t && t.getKey().equals("nookworks.decimal"),
                "a translatable, so each client writes it its way");
        check(helper, NestedTimerBlockEntity.time(10).getString().equals("0.5 s"), "the timer reads " + NestedTimerBlockEntity.time(10).getString());
        for (String lang : List.of("es_es", "ru_ru", "pt_br")) {
            String written = JsonParser.parseString(readAsset(helper, "/assets/nookworks/lang/" + lang + ".json")).getAsJsonObject()
                    .get("nookworks.decimal").getAsString();
            check(helper, written.equals("%s,%s"), lang + " writes a decimal comma: " + written);
        }
        // thousands too, with nookTechnology's marks (2026-11-28): "4,000 FE" beside "0,5" read as four
        check(helper, Decimals.grouped(64_000).getString().equals("64,000") && Decimals.grouped(999).getString().equals("999")
                && Decimals.grouped(-1_234_567).getString().equals("-1,234,567") && Decimals.grouped(1_000).getString().equals("1,000"),
                "thousands in English: " + Decimals.grouped(-1_234_567).getString());
        check(helper, Decimals.of(1234.5, 1).getString().equals("1,234.5"), "a fraction's whole part grouped too");
        java.util.Map<String, String> marks = java.util.Map.of("en_us", ",", "ja_jp", ",", "zh_cn", ",", "zh_tw", ",", "ko_kr", ",",
                "es_es", ".", "pt_br", ".", "ru_ru", " ");
        marks.forEach((lang, mark) -> {
            String written = JsonParser.parseString(readAsset(helper, "/assets/nookworks/lang/" + lang + ".json")).getAsJsonObject()
                    .get("nookworks.thousands").getAsString();
            check(helper, written.equals(mark), lang + " marks thousands with '" + written + "'");
        });
        check(helper, dev.nookworks.machine.LootSummaries.chanceText(1e-6).equals("1/1,000,000"), "JEI's one in a million");
        helper.succeed();
    }

    /** The texts r25 found stale no longer say what is no longer so (English; the other seven were changed with it). */
    private static void texts(GameTestHelper helper) {
        var en = JsonParser.parseString(readAsset(helper, "/assets/nookworks/lang/en_us.json")).getAsJsonObject();
        for (String key : List.of("jei.nookworks.info.distiller", "jei.nookworks.info.methanol", "gui.nookworks.machine.hint.distiller.0",
                "gui.nookworks.machine.status.distiller.tank_full.detail", "gui.nookworks.machine.status.distiller.mercury_full.detail")) {
            String text = en.get(key).getAsString();
            check(helper, text.contains("Condenser") && !text.contains("beside or under it"), key + " sends the liquid from the Condenser");
        }
        check(helper, !en.get("jei.nookworks.info.electric_furnace").getAsString().contains("faint bottle"), "the furnace's bottle slot is gone");
        check(helper, !en.get("jei.nookworks.info.cinnabar").getAsString().contains("nowhere else"), "cinnabar is sifted too");
        check(helper, en.get("tooltip.nookworks.hint.wind_chime").getAsString().contains("under a block"), "the chime hangs under a block");
        check(helper, en.get("jei.nookworks.info.spawner_control").getAsString().contains("silent"), "the controller's mob sounds");
        helper.succeed();
    }
}

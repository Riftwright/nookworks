package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import com.mojang.logging.LogUtils;

import dev.nookworks.Nookworks;
import dev.nookworks.block.MotorBlock;
import dev.nookworks.block.OilLampBlock;
import dev.nookworks.cooking.PotRecipe;
import dev.nookworks.crop.RicePolisherBlockEntity;
import dev.nookworks.feature.WoodVinegar;
import dev.nookworks.furniture.SeatEntity;
import dev.nookworks.label.LabelEntity;
import dev.nookworks.label.LabelItem;
import dev.nookworks.machine.CrankMotion;
import dev.nookworks.machine.MotorBlockEntity;
import dev.nookworks.machine.CrushingRecipe;
import dev.nookworks.mobcapture.MobBottleItem;
import dev.nookworks.oil.OilPressBlock;
import dev.nookworks.oil.OilPressBlockEntity;
import dev.nookworks.poster.PosterVariant;
import dev.nookworks.poster.PrintingPressBlockEntity;
import dev.nookworks.poster.PrintingPressMenu;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModCooking;
import dev.nookworks.registry.ModCrops;
import dev.nookworks.registry.ModEntities;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModOil;
import dev.nookworks.registry.ModWoods;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import dev.nookworks.port.storage.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarrotBlock;
import net.minecraft.world.level.block.ChestBlock;
import dev.nookworks.port.storage.TagValueInput;
import dev.nookworks.port.storage.TagValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import dev.nookworks.port.core.ColorItems;
import dev.nookworks.port.storage.ValueIO;

/** The things added to the kitchen, the fields and the house: the Oil Lamp, and those after it. */
final class FeatureTests {
    static void register() {
        NookworksGameTests.test("oil_lamp_burns_its_oil_down_and_goes_out", FeatureTests::oilLampBurnsDown);
        NookworksGameTests.test("oil_lamp_dry_sets_no_fire_beside_it", FeatureTests::dryOilLampSetsNoFire);
        NookworksGameTests.test("flour_coats_what_is_fried", FeatureTests::flourCoatsWhatIsFried);
        NookworksGameTests.test("wood_vinegar_keeps_rabbits_off_a_field", FeatureTests::woodVinegarKeepsRabbitsOff);
        NookworksGameTests.test("archaeology_gives_nothing_of_ours", FeatureTests::archaeologyGivesNothingOfOurs);
        NookworksGameTests.test("labels_print_stick_on_a_chest_and_come_off", FeatureTests::labels);
        NookworksGameTests.test("letter_labels_are_typed_printed_and_stuck", FeatureTests::letterLabels);
        NookworksGameTests.test("dawnwood_has_signs_a_shelf_and_boats", FeatureTests::dawnwoodSignsShelfBoats);
        NookworksGameTests.test("dawnwood_boat_and_sign_items_are_birch_ones_in_its_colour", FeatureTests::dawnwoodItemsTinted);
        NookworksGameTests.test("a_handle_goes_round_a_quarter_each_turn", FeatureTests::handleGoesRound);
        NookworksGameTests.test("motor_shaft_runs_up_and_down", FeatureTests::motorShaftRunsUpAndDown);
        NookworksGameTests.test("the_press_tray_shows_its_oil", FeatureTests::pressTrayShowsOil);
        NookworksGameTests.test("advancements_are_earned_as_a_player_would", FeatureTests::advancementsEarned);
    }

    /**
     * A few advancements, earned the way a player earns them: one piece of Velarium armour worn (not all four at once, and
     * not a Velarium sword carried, as the tab rebuilt on 2026-11-29 asks), sitting down on a chair, bottling a pig.
     */
    private static void advancementsEarned(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var player = MockPlayers.inLevel(helper);
        Predicate<String> done = id -> {
            var holder = server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath(Nookworks.MODID, id));
            return holder != null && player.getAdvancements().getOrStartProgress(holder).isDone();
        };
        ItemStack sword = new ItemStack(ModItems.VELARIUM_SWORD.get());
        player.getInventory().add(sword.copy()); // (add empties the stack it is given)
        CriteriaTriggers.INVENTORY_CHANGED.trigger(player, player.getInventory(), sword);
        check(helper, !done.test("velarium_gear"), "a Velarium sword carried is no armour worn");
        ItemStack boots = new ItemStack(ModItems.VELARIUM_BOOTS.get());
        player.setItemSlot(EquipmentSlot.FEET, boots.copy());
        CriteriaTriggers.INVENTORY_CHANGED.trigger(player, player.getInventory(), boots);
        check(helper, done.test("velarium_gear"), "one piece of Velarium armour worn is enough: " + player.getItemBySlot(EquipmentSlot.FEET));

        BlockPos chair = new BlockPos(1, 2, 1);
        helper.setBlock(chair, ModWoods.CHAIRS.get("oak").get());
        player.moveTo(helper.absoluteVec(new Vec3(1.5, 2, 2.5)));
        SeatEntity.sit(level, helper.absolutePos(chair), player);
        check(helper, done.test("seat"), "sitting on a chair: " + player.getVehicle());
        player.stopRiding();

        var pig = helper.spawn(EntityType.PIG, new BlockPos(3, 2, 3));
        pig.setHealth(pig.getMaxHealth() / 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.MOB_BOTTLE.get()));
        // a click with the bottle on what it does not take (a boat boarded, a frame) is no catch
        CriteriaTriggers.PLAYER_INTERACTED_WITH_ENTITY.trigger(player, player.getMainHandItem(), pig);
        check(helper, !done.test("mob_bottle"), "a bottle clicked on a mob it does not take is not bottling it");
        MobBottleItem.tryCapture(player, InteractionHand.MAIN_HAND, pig);
        check(helper, done.test("mob_bottle"), "bottling a pig");
        helper.succeed();
    }

    /** The Oil Press's tray shows the oil standing in it: none when empty, some after a few seeds, plenty past half. */
    private static void pressTrayShowsOil(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 2, 1);
        helper.setBlock(pos, ModOil.OIL_PRESS.get());
        var press = helper.getBlockEntity(pos, OilPressBlockEntity.class);
        var oil = OilPressBlock.OIL;
        check(helper, helper.getBlockState(pos).getValue(oil) == 0, "a new press is dry");
        press.setItem(OilPressBlockEntity.INPUT, new ItemStack(ModOil.SUNFLOWER_SEEDS.get(), 64));
        for (int i = 0; i < 8; i++) {
            press.turn(helper.getLevel());
        }
        check(helper, press.stored() > 0 && helper.getBlockState(pos).getValue(oil) == 1, "some oil in: " + press.stored());
        while (press.stored() < OilPressBlockEntity.TANK / 2 && !press.getItem(OilPressBlockEntity.INPUT).isEmpty()) {
            press.turn(helper.getLevel());
        }
        check(helper, helper.getBlockState(pos).getValue(oil) == 2, "plenty past half: " + press.stored());
        press.pour(press.stored());
        check(helper, press.stored() == 0 && helper.getBlockState(pos).getValue(oil) == 0, "poured out, dry again");
        helper.succeed();
    }

    /**
     * A handle worked once goes a quarter round, easing to a stop over four ticks; worked again it goes on from there.
     * Both hand-worked machines answer the turn's block event.
     */
    private static void handleGoesRound(GameTestHelper helper) {
        var motion = new CrankMotion();
        check(helper, motion.degrees(100, 0) == 0, "never worked, it stands");
        motion.turned(100);
        check(helper, motion.degrees(100, 0) == 0 && motion.degrees(102, 0) == 45 && motion.degrees(104, 0) == 90
                && motion.degrees(200, 0) == 90, "a quarter turn over four ticks: " + motion.degrees(102, 0));
        motion.turned(104);
        check(helper, motion.degrees(108, 0) == 180, "and on from there");
        BlockPos press = new BlockPos(1, 2, 1);
        BlockPos polisher = new BlockPos(3, 2, 1);
        helper.setBlock(press, ModOil.OIL_PRESS.get());
        helper.setBlock(polisher, ModCrops.RICE_POLISHER.get());
        check(helper, helper.getBlockEntity(press, OilPressBlockEntity.class).triggerEvent(CrankMotion.EVENT, 0)
                && helper.getBlockEntity(polisher, RicePolisherBlockEntity.class).triggerEvent(CrankMotion.EVENT, 0),
                "both take the turn's event");
        helper.succeed();
    }

    /**
     * A Motor's shaft, as the client turns it: running, it runs up to a quarter turn a motor's turn and goes round at
     * that; stopped, it runs down to a stand within a second, without going back. The machine it drives turns its axle
     * and handle by the same angle (CrankRenderer), so they go round as one.
     */
    private static void motorShaftRunsUpAndDown(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, ModOil.MOTOR.get());
        var motor = helper.getBlockEntity(pos, MotorBlockEntity.class);
        var level = helper.getLevel();
        var running = helper.getBlockState(pos).setValue(MotorBlock.POWERED, true);
        var stopped = running.setValue(MotorBlock.POWERED, false);
        check(helper, motor.shaftDegrees(1) == 0, "it stands until it runs");
        for (int i = 0; i < 40; i++) {
            MotorBlockEntity.clientTick(level, helper.absolutePos(pos), running, motor);
        }
        float a = motor.shaftDegrees(1);
        MotorBlockEntity.clientTick(level, helper.absolutePos(pos), running, motor);
        float b = motor.shaftDegrees(1);
        float step = ((b - a) % 360 + 360) % 360;
        check(helper, Math.abs(step - MotorBlockEntity.DEGREES_PER_TICK) < 0.01F,
                "run up, a quarter turn a motor's turn: " + step + " a tick");
        float last = b;
        boolean back = false;
        for (int i = 0; i < 20; i++) {
            MotorBlockEntity.clientTick(level, helper.absolutePos(pos), stopped, motor);
            float now = motor.shaftDegrees(1);
            back |= ((now - last) % 360 + 360) % 360 > 180;
            last = now;
        }
        MotorBlockEntity.clientTick(level, helper.absolutePos(pos), stopped, motor);
        check(helper, motor.shaftDegrees(1) == last && !back, "stopped, it runs down to a stand and never turns back");
        helper.succeed();
    }

    /**
     * Dawnwood's boats and signs, as items, are vanilla's birch ones, named, with Dawnwood's colour over them (the user;
     * the signs' on 2026-12-24), all four the same. tools/gen_wood_data.py makes the wood's files out of vanilla's and must
     * leave these alone, for tools/textures/gen_dawnwood_extras.py writes them; and the sign's own post lies over birch's.
     */
    private static void dawnwoodItemsTinted(GameTestHelper helper) {
        List<Integer> colours = new ArrayList<>();
        for (String name : List.of("boat", "chest_boat", "sign", "hanging_sign")) {
            var layers = asset(helper, "models/item/dawnwood_" + name).getAsJsonObject("textures");
            check(helper, layers.get("layer0").getAsString().equals("minecraft:item/birch_" + name), name + "'s item is vanilla's birch one: " + layers);
            check(helper, layers.has("layer1") == name.equals("sign"), name + "'s item has a post of its own only if it is the sign: " + layers);
            colours.add(tint("dawnwood_" + name));
            check(helper, colours.getLast() != null, name + "'s item takes Dawnwood's colour");
        }
        check(helper, colours.stream().distinct().count() == 1, "the four are of one colour: " + colours);
        helper.succeed();
    }

    /** PORT: 26.3's item definition names the colour; here the client's table of tints does, read off its class (no client to ask). */
    private static @org.jspecify.annotations.Nullable Integer tint(String item) {
        boolean its = false;
        for (var method : ClientHookTests.read("dev/nookworks/port/render/ItemModelProperties").methods) {
            for (var step : method.instructions) {
                if (step instanceof org.objectweb.asm.tree.LdcInsnNode told && method.name.equals("<clinit>")) {
                    if (its && told.cst instanceof Integer colour) {
                        return colour;
                    }
                    its = told.cst.equals(item);
                }
            }
        }
        return null;
    }

    private static com.google.gson.JsonObject asset(GameTestHelper helper, String name) {
        try (var in = FeatureTests.class.getResourceAsStream("/assets/nookworks/" + name + ".json")) {
            check(helper, in != null, "missing " + name);
            return com.google.gson.JsonParser.parseString(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Dawnwood's signs, hanging signs and shelf get vanilla's block entities (the types were told to take them - without
     * that the game refuses to make one), and its boats come back as their own items and burn as boats do.
     */
    private static void dawnwoodSignsShelfBoats(GameTestHelper helper) {
        var woods = List.of(ModWoods.DAWNWOOD_SIGN, ModWoods.DAWNWOOD_WALL_SIGN,
                ModWoods.DAWNWOOD_HANGING_SIGN, ModWoods.DAWNWOOD_WALL_HANGING_SIGN); // PORT: no Dawnwood shelf in 1.21.1 (no shelves)
        int i = 0;
        for (var block : woods) {
            // four to a row, two rows, inside the arena (7 by 7): in one row the fifth stood at x 8, in the gap beside it
            BlockPos pos = new BlockPos(i % 4 * 2, 2, 1 + i / 4 * 3);
            helper.setBlock(pos.above(), Blocks.OAK_PLANKS); // for the hanging sign to hang from
            helper.setBlock(pos.north(), Blocks.OAK_PLANKS); // and the wall ones to stand against
            helper.setBlock(pos, block.get().defaultBlockState());
            var entity = helper.getLevel().getBlockEntity(helper.absolutePos(pos));
            check(helper, entity != null && entity.getType().isValid(helper.getBlockState(pos)), block.getId() + " has its block entity");
            i++;
        }
        var level = helper.getLevel();
        var boat = ModEntities.DAWNWOOD_BOAT.get().create(level);
        var chestBoat = ModEntities.DAWNWOOD_CHEST_BOAT.get().create(level);
        check(helper, boat != null && boat.getPickResult().is(ModWoods.DAWNWOOD_BOAT.get())
                && chestBoat != null && chestBoat.getPickResult().is(ModWoods.DAWNWOOD_CHEST_BOAT.get()), "boats are their own items");
        // PORT: 26.3's fuel component is the neoforge:furnace_fuels data map in 1.21.1, asked as a furnace asks; the shelf left out
        check(helper, new ItemStack(ModWoods.DAWNWOOD_BOAT.get()).getBurnTime(net.minecraft.world.item.crafting.RecipeType.SMELTING) > 0, "and burn");
        helper.succeed();
    }

    /**
     * The press prints eight labels of its sample from a sheet and a drop of each ink, keeping the sample, and prints
     * what a label shows when the sample is a label. A label pressed on a chest's front lies on the chest (a pixel back
     * from the edge of its square), stays on the chest's face however near the edge it is pressed, will not overlap
     * another, keeps its place through a save, and drops as the label it was the tick the chest goes.
     */
    private static void labels(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pressPos = new BlockPos(1, 2, 1);
        helper.setBlock(pressPos, ModBlocks.PRINTING_PRESS.get());
        var press = helper.getBlockEntity(pressPos, PrintingPressBlockEntity.class);
        press.energy().set((int) press.energy().getCapacityAsLong());
        press.setItem(PrintingPressBlockEntity.PAPER, new ItemStack(ModItems.FINE_PAPER.get(), 2));
        for (int i = 0; i < PosterVariant.PROCESS_INKS.size(); i++) {
            press.setItem(PrintingPressBlockEntity.FIRST_INK + i,
                    new ItemStack(PosterVariant.PROCESS_INKS.get(i), 2));
        }
        press.select(PrintingPressBlockEntity.LABEL);
        check(helper, !press.canPrintLabels() && PrintingPressBlockEntity.labelsOf(press, "").isEmpty(),
                "no sample and no letters: nothing to print (not eight labels of air)");
        press.setItem(PrintingPressBlockEntity.SAMPLE, new ItemStack(Items.COBBLESTONE));
        Runnable print = () -> {
            press.setRunning(true);
            for (int i = 0; i < PrintingPressBlockEntity.TICKS + 2; i++) {
                PrintingPressBlockEntity.serverTick(level, helper.absolutePos(pressPos), helper.getBlockState(pressPos), press);
            }
        };
        print.run();
        ItemStack out = press.getItem(PrintingPressBlockEntity.OUTPUT);
        check(helper, out.is(ModItems.LABEL.get()) && out.getCount() == 8
                && LabelItem.shows(out).is(Items.COBBLESTONE), "eight cobblestone labels: " + out);
        check(helper, press.getItem(PrintingPressBlockEntity.SAMPLE).is(Items.COBBLESTONE)
                && press.getItem(PrintingPressBlockEntity.PAPER).getCount() == 1, "the sample stays, a sheet is used");
        check(helper, !press.canPlaceItemThroughFace(PrintingPressBlockEntity.SAMPLE, new ItemStack(Items.DIRT), Direction.UP),
                "no hopper sets the sample");
        press.setItem(PrintingPressBlockEntity.OUTPUT, ItemStack.EMPTY);
        press.setItem(PrintingPressBlockEntity.SAMPLE, LabelItem.of(new ItemStack(Items.CHEST)));
        print.run();
        out = press.getItem(PrintingPressBlockEntity.OUTPUT);
        check(helper, out.getCount() == 8 && LabelItem.shows(out).is(Items.CHEST), "a label as the sample: " + out);

        BlockPos chest = new BlockPos(3, 2, 3);
        helper.setBlock(chest, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH));
        BlockPos at = helper.absolutePos(chest);
        // pressed on the chest's front, far out to the east and the top
        Vec3 hit = new Vec3(at.getX() + 0.95, at.getY() + 0.8, at.getZ() + 15 / 16.0);
        var label = LabelItem.place(level, at, Direction.SOUTH, hit, new ItemStack(Items.IRON_INGOT));
        check(helper, label != null, "a label goes on a chest");
        var box = label.getBoundingBox();
        check(helper, Math.abs(box.minZ - (at.getZ() + 15 / 16.0)) < 1.0E-6, "it lies on the chest, not the square: " + box);
        check(helper, box.maxX <= at.getX() + 15 / 16.0 + 1.0E-6 && box.maxY <= at.getY() + 14 / 16.0 + 1.0E-6,
                "it stays on the chest's face: " + box);
        level.addFreshEntity(label);
        check(helper, LabelItem.place(level, at, Direction.SOUTH, hit, new ItemStack(Items.GOLD_INGOT)) == null,
                "no label over another");
        check(helper, LabelItem.place(level, at, Direction.SOUTH,
                new Vec3(at.getX() + 0.2, at.getY() + 0.2, at.getZ() + 15 / 16.0), new ItemStack(Items.GOLD_INGOT)) != null,
                "one beside it is fine");

        try (var reporter = new ProblemReporter.ScopedCollector(ProblemReporter.pathOf(label), LogUtils.getLogger())) {
            var output = TagValueOutput.createWithContext(reporter, level.registryAccess());
            ValueIO.saveWithoutId(label, output);
            var copy = new LabelEntity(ModEntities.LABEL.get(), level);
            ValueIO.load(copy, TagValueInput.create(reporter, level.registryAccess(), output.buildResult()));
            check(helper, copy.getPos().equals(at) && copy.getDirection() == Direction.SOUTH && copy.shows().is(Items.IRON_INGOT)
                    && copy.getBoundingBox().distanceToSqr(box.getCenter()) < 1.0E-9 && copy.getBoundingBox().getSize() - box.getSize() < 1.0E-9,
                    "saved and loaded: " + copy.getBoundingBox() + " was " + box);
        }

        // By hand: the label goes on, and the chest does not open instead.
        BlockPos other = new BlockPos(5, 2, 3);
        helper.setBlock(other, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH));
        BlockPos otherAt = helper.absolutePos(other);
        var player = MockPlayers.inLevel(helper);
        player.setItemInHand(InteractionHand.MAIN_HAND, LabelItem.of(new ItemStack(Items.WHEAT)));
        player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(new Vec3(otherAt.getX() + 0.5, otherAt.getY() + 0.3, otherAt.getZ() + 15 / 16.0), Direction.SOUTH, otherAt, false));
        check(helper, player.containerMenu == player.inventoryMenu, "the chest did not open");
        check(helper, level.getEntitiesOfClass(LabelEntity.class, new AABB(otherAt).inflate(0.2))
                .stream().anyMatch(l -> l.shows().is(Items.WHEAT)), "the label went on");

        helper.setBlock(chest, Blocks.AIR);
        helper.runAfterDelay(5, () -> { // a label looks behind it every fourth tick
            check(helper, label.isRemoved(), "the chest gone, the label comes off within a moment");
            var drops = helper.getEntities(EntityType.ITEM, chest, 2.0);
            check(helper, drops.stream().anyMatch(item -> LabelItem.shows(item.getItem()).is(Items.IRON_INGOT)),
                    "and drops as the label it was");
            helper.succeed();
        });
    }

    /**
     * Letters typed into the press's screen come a button a letter, only A-Z, a-z, 0-9 and spaces, eight at most, and
     * go back to the screen through the menu's data. Typed, they are printed instead of the sample. A letter label goes
     * on by hand, keeps its letters through a save, and drops with them.
     */
    private static void letterLabels(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pressPos = new BlockPos(1, 2, 1);
        helper.setBlock(pressPos, ModBlocks.PRINTING_PRESS.get());
        var press = helper.getBlockEntity(pressPos, PrintingPressBlockEntity.class);
        press.energy().set((int) press.energy().getCapacityAsLong());
        press.setItem(PrintingPressBlockEntity.PAPER, new ItemStack(ModItems.FINE_PAPER.get(), 2));
        for (int i = 0; i < PosterVariant.PROCESS_INKS.size(); i++) {
            press.setItem(PrintingPressBlockEntity.FIRST_INK + i,
                    new ItemStack(PosterVariant.PROCESS_INKS.get(i), 2));
        }
        press.setItem(PrintingPressBlockEntity.SAMPLE, new ItemStack(Items.COBBLESTONE));
        press.select(PrintingPressBlockEntity.LABEL);

        var player = MockPlayers.inLevel(helper);
        var menu = (PrintingPressMenu) press.createMenu(1, player.getInventory(), player);
        check(helper, menu.clickMenuButton(player, PrintingPressMenu.BUTTON_TEXT_CLEAR), "clear");
        for (char c : "Ore  9!xyzW".toCharArray()) {
            menu.clickMenuButton(player, PrintingPressMenu.letterButton(c));
        }
        check(helper, press.labelText().equals("Ore  9xy"), "only letters, digits and spaces, eight at most: '" + press.labelText() + "'");
        check(helper, menu.labelText().equals("Ore  9xy"), "the screen reads it back from the menu's data: '" + menu.labelText() + "'");
        menu.clickMenuButton(player, PrintingPressMenu.BUTTON_TEXT_CLEAR);
        for (char c : "Ores ".toCharArray()) {
            menu.clickMenuButton(player, PrintingPressMenu.letterButton(c));
        }
        check(helper, press.labelText().equals("Ores"), "a space at the end is not printed: '" + press.labelText() + "'");

        press.setRunning(true);
        for (int i = 0; i < PrintingPressBlockEntity.TICKS + 2; i++) {
            PrintingPressBlockEntity.serverTick(level, helper.absolutePos(pressPos), helper.getBlockState(pressPos), press);
        }
        ItemStack out = press.getItem(PrintingPressBlockEntity.OUTPUT);
        check(helper, out.getCount() == 8 && LabelItem.text(out).equals("Ores")
                && LabelItem.shows(out).isEmpty(), "eight labels saying Ores, not cobblestone: " + out);
        check(helper, out.getHoverName().getString().contains("Ores"), "named for what it says: " + out.getHoverName().getString());
        for (int i = 0; i < PosterVariant.PROCESS_INKS.size(); i++) {
            Item ink = PosterVariant.PROCESS_INKS.get(i);
            int left = press.getItem(PrintingPressBlockEntity.FIRST_INK + i).getCount();
            check(helper, left == (ink == ColorItems.DYE.pick(DyeColor.BLACK) ? 1 : 2),
                    "letters take a drop of black and no other ink: " + ink + " left " + left);
        }
        check(helper, LabelItem.of(out).is(ModItems.LABEL.get())
                && LabelItem.text(LabelItem.of(out)).equals("Ores"), "a letter label as a sample prints its letters");
        check(helper, LabelItem.ofText("!!").isEmpty(), "nothing printable, no label");

        try (var reporter = new ProblemReporter.ScopedCollector(ProblemReporter.pathOf(press), LogUtils.getLogger())) {
            var output = TagValueOutput.createWithContext(reporter, level.registryAccess());
            ValueIO.saveWithoutMetadata(press, output);
            var copy = new PrintingPressBlockEntity(press.getBlockPos(), press.getBlockState());
            ValueIO.loadWithComponents(copy, TagValueInput.create(reporter, level.registryAccess(), output.buildResult()));
            check(helper, copy.labelText().equals("Ores"), "the press keeps its letters through a save");
        }

        BlockPos chest = new BlockPos(3, 2, 3);
        helper.setBlock(chest, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH));
        BlockPos at = helper.absolutePos(chest);
        player.setItemInHand(InteractionHand.MAIN_HAND, out.copyWithCount(1));
        player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(new Vec3(at.getX() + 0.5, at.getY() + 0.4, at.getZ() + 15 / 16.0), Direction.SOUTH, at, false));
        var stuck = level.getEntitiesOfClass(LabelEntity.class, new AABB(at).inflate(0.2));
        check(helper, stuck.size() == 1 && stuck.get(0).text().equals("Ores"), "the letter label went on: " + stuck);
        var label = stuck.get(0);
        try (var reporter = new ProblemReporter.ScopedCollector(ProblemReporter.pathOf(label), LogUtils.getLogger())) {
            var output = TagValueOutput.createWithContext(reporter, level.registryAccess());
            ValueIO.saveWithoutId(label, output);
            var copy = new LabelEntity(ModEntities.LABEL.get(), level);
            ValueIO.load(copy, TagValueInput.create(reporter, level.registryAccess(), output.buildResult()));
            check(helper, copy.text().equals("Ores"), "saved and loaded: " + copy.text());
        }
        helper.setBlock(chest, Blocks.AIR);
        helper.runAfterDelay(5, () -> {
            var drops = helper.getEntities(EntityType.ITEM, chest, 2.0);
            check(helper, drops.stream().anyMatch(item -> LabelItem.text(item.getItem()).equals("Ores")),
                    "it drops with its letters");
            helper.succeed();
        });
    }

    /**
     * The Crusher grinds wheat to flour and crumbles bread. What is fried is got ready at the crafting table first (the
     * cooking review, 2026-11-14, as tonkatsu was since 2026-10-12): a chicken and flour coat into two Coated Chicken, a
     * cod and flour into two Coated Fish, two flour, sugar and an egg knead into four Doughnut Dough; in the pot's oil each
     * fries into one karaage, fried fish or doughnut. The raw things and the flour no longer go into the oil themselves.
     */
    private static void flourCoatsWhatIsFried(GameTestHelper helper) {
        var wheat = CrushingRecipe.of(new ItemStack(Items.WHEAT));
        check(helper, wheat != null && wheat.output().is(ModCooking.FLOUR.get()), "wheat grinds to flour");
        var bread = CrushingRecipe.of(new ItemStack(Items.BREAD));
        check(helper, bread != null && bread.output().is(ModCooking.BREADCRUMBS.get()) && bread.output().getCount() == 2,
                "a loaf crumbles to two breadcrumbs");
        var registries = helper.getLevel();
        var oil = PotRecipe.Liquid.OIL;
        var table = helper.getLevel();
        java.util.function.BiFunction<Integer, List<ItemStack>, ItemStack> craft = (width, items) -> {
            var grid = net.minecraft.world.item.crafting.CraftingInput.of(width, items.size() / width, items);
            return table.getServer().getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, grid, table)
                    .map(recipe -> recipe.value().assemble(grid, helper.getLevel().registryAccess())).orElse(ItemStack.EMPTY);
        };
        ItemStack flour = new ItemStack(ModCooking.FLOUR.get());
        ItemStack chicken = craft.apply(2, List.of(new ItemStack(Items.CHICKEN), flour.copy()));
        check(helper, chicken.is(ModCooking.COATED_CHICKEN.get()) && chicken.getCount() == 2, "a chicken and flour: two Coated Chicken, " + chicken);
        ItemStack cod = craft.apply(2, List.of(new ItemStack(Items.COD), flour.copy()));
        check(helper, cod.is(ModCooking.COATED_FISH.get()) && cod.getCount() == 2, "a cod and flour: two Coated Fish, " + cod);
        ItemStack dough = craft.apply(2, List.of(flour.copy(), flour.copy(), new ItemStack(Items.SUGAR), new ItemStack(Items.EGG)));
        check(helper, dough.is(ModCooking.DONUT_DOUGH.get()) && dough.getCount() == 4, "two flour, sugar and an egg: four Doughnut Dough, " + dough);
        for (var fry : List.of(java.util.Map.entry(ModCooking.COATED_CHICKEN.get(), ModCooking.KARAAGE.get()),
                java.util.Map.entry(ModCooking.COATED_FISH.get(), ModCooking.FRIED_FISH.get()),
                java.util.Map.entry(ModCooking.DONUT_DOUGH.get(), dev.nookworks.registry.ModKitchen.DONUT.get()))) {
            var found = PotRecipe.find(registries, List.of(new ItemStack(fry.getKey())), oil, 1_000);
            check(helper, found != null && found.value().result().stack(1).is(fry.getValue()) && found.value().result().count() == 1
                    && !found.value().pan(), fry.getKey() + " fries in the pot's oil, one for one");
        }
        check(helper, PotRecipe.find(registries, List.of(new ItemStack(Items.CHICKEN)), oil, 1_000) == null
                && PotRecipe.find(registries, List.of(new ItemStack(Items.CHICKEN), flour.copy()), oil, 1_000) == null
                && PotRecipe.find(registries, List.of(new ItemStack(Items.COD), flour.copy()), oil, 1_000) == null,
                "a raw chicken or cod, in flour or not, no longer goes into the oil itself");
        // tonkatsu is coated at the bench and only fried in the pot (the user, 2026-10-12)
        var level = helper.getLevel();
        var coating = net.minecraft.world.item.crafting.CraftingInput.of(2, 2, List.of(new ItemStack(Items.PORKCHOP),
                new ItemStack(ModCooking.FLOUR.get()), new ItemStack(Items.EGG), new ItemStack(ModCooking.BREADCRUMBS.get())));
        ItemStack breaded = level.getServer().getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, coating, level)
                .map(recipe -> recipe.value().assemble(coating, helper.getLevel().registryAccess())).orElse(ItemStack.EMPTY);
        check(helper, breaded.is(ModCooking.BREADED_PORK.get()) && breaded.getCount() == 2, "a porkchop coats into two Breaded Pork: " + breaded);
        var katsu = PotRecipe.find(registries, List.of(new ItemStack(ModCooking.BREADED_PORK.get())), oil, 1_000);
        check(helper, katsu != null && katsu.value().result().stack(1).is(ModCooking.TONKATSU.get())
                && katsu.value().result().count() == 1, "each fries into a tonkatsu");
        check(helper, PotRecipe.find(registries, List.of(new ItemStack(Items.PORKCHOP), new ItemStack(ModCooking.FLOUR.get()),
                new ItemStack(Items.EGG), new ItemStack(ModCooking.BREADCRUMBS.get())), oil, 1_000) == null,
                "the coat's makings no longer go into the oil themselves");
        helper.succeed();
    }

    /**
     * A bottle used on a field treats the farmland in the 5x5 square about it and comes back empty; a rabbit looking
     * for carrots to raid passes over a treated bed, not an untreated one past the edge of it.
     */
    private static void woodVinegarKeepsRabbitsOff(GameTestHelper helper) {
        for (int x = 0; x <= 6; x++) {
            for (int z = 0; z <= 4; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.FARMLAND);
            }
        }
        BlockPos treated = new BlockPos(2, 1, 2);
        BlockPos beyond = new BlockPos(6, 1, 2); // four squares out: past the 5x5
        for (BlockPos soil : List.of(treated, beyond)) {
            helper.setBlock(soil.above(), Blocks.CARROTS.defaultBlockState().setValue(CarrotBlock.AGE, 7));
        }
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack bottle = new ItemStack(ModOil.WOOD_VINEGAR.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, bottle);
        bottle.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hitTop(helper, treated.above())));
        check(helper, player.getMainHandItem().is(Items.GLASS_BOTTLE), "the bottle comes back empty");
        var level = helper.getLevel();
        check(helper, WoodVinegar.isTreated(level, helper.absolutePos(treated)), "the bed under the carrot is treated");
        check(helper, WoodVinegar.isTreated(level, helper.absolutePos(new BlockPos(0, 1, 0))), "and the corner of the 5x5");
        check(helper, !WoodVinegar.isTreated(level, helper.absolutePos(beyond)), "not past it");
        var rabbit = helper.spawn(EntityType.RABBIT, new BlockPos(4, 2, 2));
        try {
            Object raid = null;
            for (var wrapped : rabbit.goalSelector.getAvailableGoals()) {
                if (wrapped.getGoal().getClass().getSimpleName().equals("RaidGardenGoal")) {
                    raid = wrapped.getGoal();
                }
            }
            check(helper, raid != null, "the rabbit has its garden goal: " + rabbit.goalSelector.getAvailableGoals().stream()
                    .map(g -> g.getGoal().getClass().getName()).toList());
            Field wants = raid.getClass().getDeclaredField("wantsToRaid");
            wants.setAccessible(true);
            Method valid = raid.getClass().getDeclaredMethod("isValidTarget", LevelReader.class, BlockPos.class);
            valid.setAccessible(true);
            wants.setBoolean(raid, true);
            check(helper, !(boolean) valid.invoke(raid, level, helper.absolutePos(treated)), "the rabbit will not go for the treated bed");
            wants.setBoolean(raid, true);
            check(helper, (boolean) valid.invoke(raid, level, helper.absolutePos(beyond)), "it would for the one past the edge");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        helper.succeed();
    }

    /**
     * Nothing of ours is dug up: vanilla's archaeology keeps its own finds (the user, 2026-10-02). The Rare Seed came out
     * of the trail ruins' suspicious gravel now and then; it no longer does, nor does anything else of ours, from any of
     * the archaeology tables - every roll is still a single item.
     */
    private static void archaeologyGivesNothingOfOurs(GameTestHelper helper) {
        var level = helper.getLevel();
        var params = new LootParams.Builder(level)
                .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(helper.absolutePos(BlockPos.ZERO)))
                .withParameter(LootContextParams.THIS_ENTITY, helper.makeMockPlayer(GameType.SURVIVAL))
                .withParameter(LootContextParams.TOOL, new ItemStack(Items.BRUSH))
                .withLuck(0).create(LootContextParamSets.ARCHAEOLOGY);
        var tables = level.getServer().reloadableRegistries().get().registryOrThrow(Registries.LOOT_TABLE).registryKeySet().stream()
                .filter(key -> key.location().getNamespace().equals("minecraft") && key.location().getPath().startsWith("archaeology/"))
                .toList();
        check(helper, tables.size() >= 5, "the archaeology tables are there: " + tables);
        for (var id : tables) {
            var table = level.getServer().reloadableRegistries().getLootTable(id);
            for (int i = 0; i < 400; i++) {
                var loot = table.getRandomItems(params, level.getRandom().nextLong());
                check(helper, loot.size() <= 1, id + ": one item a brushing, got " + loot.size());
                check(helper, loot.stream().noneMatch(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals(Nookworks.MODID)),
                        id + " gave " + loot);
            }
        }
        helper.succeed();
    }

    private static BlockHitResult hitTop(GameTestHelper helper, BlockPos pos) {
        return new BlockHitResult(Vec3.atCenterOf(helper.absolutePos(pos)), Direction.UP, helper.absolutePos(pos), false);
    }

    /**
     * Flint and steel on a dry dish's side: told there is no oil, and no fire set on the square beside it (it was, on the
     * wooden table, 2026-12-14); with oil in, the same click lights the dish.
     */
    private static void dryOilLampSetsNoFire(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 2, 2);
        for (BlockPos floor : BlockPos.betweenClosed(1, 1, 1, 3, 1, 3)) {
            helper.setBlock(floor, Blocks.OAK_PLANKS);
        }
        helper.setBlock(pos, ModBlocks.OIL_LAMP.get());
        java.util.List<net.minecraft.network.chat.Component> said = new java.util.ArrayList<>();
        var player = MockPlayers.hearing(helper, GameType.SURVIVAL, said);
        Vec3 near = helper.absoluteVec(new Vec3(4.5, 2, 2.5));
        player.moveTo(near.x, near.y, near.z);
        Runnable light = () -> {
            ItemStack flint = new ItemStack(Items.FLINT_AND_STEEL);
            player.setItemInHand(InteractionHand.MAIN_HAND, flint);
            BlockPos at = helper.absolutePos(pos);
            player.gameMode.useItemOn(player, helper.getLevel(), flint, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(at).add(0.25, -0.4, 0), Direction.EAST, at, false));
        };
        light.run();
        check(helper, helper.getBlockState(pos.east()).isAir(), "no fire beside a dry dish: " + helper.getBlockState(pos.east()));
        check(helper, said.size() == 1 && !helper.getBlockState(pos).getValue(OilLampBlock.LIT), "it says there is no oil, once: " + said);
        helper.setBlock(pos, helper.getBlockState(pos).setValue(OilLampBlock.OIL, OilLampBlock.BOTTLE));
        light.run();
        check(helper, helper.getBlockState(pos).getValue(OilLampBlock.LIT) && helper.getBlockState(pos.east()).isAir() && said.size() == 1,
                "with oil in, the same click lights it");
        helper.succeed();
    }

    /**
     * Two bottles of oil fill the dish, and another goes in once there is room for a whole one (the user, 2026-12-04);
     * lit, a bottle burns ten minutes, half at a time, a full dish a day, and the dish goes out when it is dry. It needs
     * something to stand on.
     */
    private static void oilLampBurnsDown(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos.below(), Blocks.STONE);
        helper.setBlock(pos, ModBlocks.OIL_LAMP.get());
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        java.util.function.Supplier<ItemStack> pour = () -> {
            ItemStack bottle = new ItemStack(ModOil.VEGETABLE_OIL_BOTTLE.get());
            player.setItemInHand(InteractionHand.MAIN_HAND, bottle);
            helper.getBlockState(pos).useItemOn(bottle, helper.getLevel(), player, InteractionHand.MAIN_HAND, hitTop(helper, pos));
            return player.getMainHandItem();
        };
        Runnable burnHalf = () -> {
            for (int step = 0; step < OilLampBlock.STEPS; step++) {
                helper.getBlockState(pos).tick(helper.getLevel(), helper.absolutePos(pos), helper.getLevel().getRandom());
            }
        };
        java.util.function.IntSupplier oil = () -> helper.getBlockState(pos).getValue(OilLampBlock.OIL);
        check(helper, OilLampBlock.BOTTLE * OilLampBlock.BURN == 12_000 && OilLampBlock.FULL * OilLampBlock.BURN == 24_000,
                "a bottle burns ten minutes, a full dish a day");
        check(helper, pour.get().is(Items.GLASS_BOTTLE) && oil.getAsInt() == OilLampBlock.BOTTLE, "a bottle in, and the bottle comes back empty");
        check(helper, pour.get().is(Items.GLASS_BOTTLE) && oil.getAsInt() == OilLampBlock.FULL, "two bottles fill the dish");
        check(helper, pour.get().is(ModOil.VEGETABLE_OIL_BOTTLE.get()) && oil.getAsInt() == OilLampBlock.FULL, "a third is refused");
        helper.setBlock(pos, helper.getBlockState(pos).setValue(OilLampBlock.LIT, true));
        check(helper, helper.getLevel().getBlockTicks().hasScheduledTick(helper.absolutePos(pos), ModBlocks.OIL_LAMP.get()),
                "lit, it starts to burn down");
        burnHalf.run();
        check(helper, oil.getAsInt() == OilLampBlock.FULL - 1 && pour.get().is(ModOil.VEGETABLE_OIL_BOTTLE.get()),
                "half a bottle burnt: no room for a whole one yet, so none goes in");
        burnHalf.run();
        check(helper, pour.get().is(Items.GLASS_BOTTLE) && oil.getAsInt() == OilLampBlock.FULL, "a bottle burnt: another tops it up");
        for (int half = 0; half < OilLampBlock.FULL - 1; half++) {
            burnHalf.run();
        }
        check(helper, oil.getAsInt() == 1 && helper.getBlockState(pos).getValue(OilLampBlock.LIT), "half a bottle left, still alight");
        burnHalf.run();
        check(helper, oil.getAsInt() == 0 && !helper.getBlockState(pos).getValue(OilLampBlock.LIT), "dry, it goes out");
        helper.setBlock(pos.below(), Blocks.AIR);
        check(helper, helper.getBlockState(pos).isAir(), "with nothing under it, it falls");
        helper.succeed();
    }
}

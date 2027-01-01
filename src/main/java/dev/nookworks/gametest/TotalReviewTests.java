package dev.nookworks.gametest;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.settleLight;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.nookworks.Nookworks;
import dev.nookworks.anchor.WarpAnchorBlock;
import dev.nookworks.anchor.WarpAnchorBlockEntity;
import dev.nookworks.block.entity.NestedTimerBlockEntity;
import dev.nookworks.cooking.GrillBlockEntity;
import dev.nookworks.cooking.KitchenTapBlock;
import dev.nookworks.cooking.NukadokoBlockEntity;
import dev.nookworks.cooking.TrayBlockEntity;
import dev.nookworks.decor.BookendBlock;
import dev.nookworks.decor.BookendBlockEntity;
import dev.nookworks.decor.CutFlowers;
import dev.nookworks.decor.MirrorSight;
import dev.nookworks.decor.PlacedBottlesBlockEntity;
import dev.nookworks.drive.BeltKind;
import dev.nookworks.drive.Belts;
import dev.nookworks.drive.DriveWheelBlock;
import dev.nookworks.drive.DriveWheelBlockEntity;
import dev.nookworks.experience.ExperienceTankBlockEntity;
import dev.nookworks.experience.Move;
import dev.nookworks.feature.FastLeafDecay;
import dev.nookworks.feature.Fireproofing;
import dev.nookworks.fluid.FluidPipeBlockEntity;
import dev.nookworks.fluid.KeptFluid;
import dev.nookworks.ifworld.IfGates;
import dev.nookworks.ifworld.IfWorld;
import dev.nookworks.inventory.GhostSlots;
import dev.nookworks.item.SoapItem;
import dev.nookworks.item.WandBox;
import dev.nookworks.item.WandMode;
import dev.nookworks.machine.GeneratorBlockEntity;
import dev.nookworks.machine.LaserBlockEntity;
import dev.nookworks.machine.MachineBlockEntity;
import dev.nookworks.machine.MachineIO;
import dev.nookworks.machine.MachineLayout;
import dev.nookworks.machine.MachineStatus;
import dev.nookworks.machine.MachineTuning;
import dev.nookworks.machine.OutputRetry;
import dev.nookworks.mercury.DistillerBlockEntity;
import dev.nookworks.mercury.MercuryHandler;
import dev.nookworks.mercury.MercuryRecipes;
import dev.nookworks.mercury.StirringTankBlockEntity;
import dev.nookworks.mobcapture.MobBottleItem;
import dev.nookworks.oil.OilFluids;
import dev.nookworks.pearl.LodestoneNames;
import dev.nookworks.photo.Photo;
import dev.nookworks.photo.Photos;
import dev.nookworks.poster.PaintingFrames;
import dev.nookworks.poster.PrintingPressBlockEntity;
import dev.nookworks.recycling.RecyclingRecipe;
import dev.nookworks.registry.GlazedPots;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModCooking;
import dev.nookworks.registry.ModDataComponents;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModKitchen;
import dev.nookworks.registry.ModOil;
import dev.nookworks.registry.ModRope;
import dev.nookworks.rope.ChestVehicles;
import dev.nookworks.rope.HeldClick;
import dev.nookworks.rope.HungItemEntity;
import dev.nookworks.rope.TiedLoadEntity;
import dev.nookworks.sorter.SorterBlockEntity;
import dev.nookworks.sorter.SorterMenu;
import dev.nookworks.spawner.SpawnerControllerBlockEntity;
import dev.nookworks.spawner.SpawnerLinkReceiverBlockEntity;
import dev.nookworks.spawner.SpawnerLinkSenderBlock;
import dev.nookworks.spawner.SpawnerSettings;
import dev.nookworks.travel.DaemonDoorBlock;
import dev.nookworks.travel.TravelLog;
import dev.nookworks.wood.TurnedPlanks;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.ReportedException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.commands.FillBiomeCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.entity.decoration.painting.PaintingVariants;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SculkSensorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SculkSensorPhase;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.block.CropGrowEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.transfer.energy.SimpleEnergyHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.fluid.FluidStacksResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler;
import net.neoforged.neoforge.transfer.item.VanillaInventoryCodeHooks;

/** What the whole review of 2026-12-24 found (AI_review/total_1224), each as the scene a player meets it in. */
final class TotalReviewTests {
    static void register() {
        test("total_nested_timer_count_is_saved_as_it_runs", TotalReviewTests::timerCountSaved);
        test("total_player_in_the_if_is_marked_before_they_log_out", TotalReviewTests::markedOnArrival);
        test("total_if_number_is_written_down_at_once", TotalReviewTests::numberWrittenAtOnce);
        test("total_lodestone_named_what_it_calls_itself_in_english", TotalReviewTests::lodestoneNamedItsOwn);
        test("total_held_press_is_known_on_a_slow_server", TotalReviewTests::heldPressOnASlowServer);
        test("total_a_chunk_come_again_forgets_its_marks", TotalReviewTests::chunkForgetsItsMarks);
        test("total_travel_log_sends_only_the_destination", TotalReviewTests::travelLogKeepsItsPlaces);
        test("total_laden_tray_is_no_fuel", TotalReviewTests::ladenTrayIsNoFuel);
        test("total_generator_with_oil_makes_no_diesel_generator", TotalReviewTests::oiledGeneratorIsNotUsedUp);
        test("total_ghost_keeps_no_heavy_data", TotalReviewTests::ghostKeepsNoHeavyData);
        test("total_our_entities_data_is_an_operators", TotalReviewTests::entityDataIsAnOperators);
        test("total_lodestone_named_no_longer_than_a_box_names_it", TotalReviewTests::lodestoneNameCut);
        test("total_lodestones_are_told_to_those_who_meet_them", TotalReviewTests::lodestonesToldToWhoMeetsThem);
        test("total_client_asks_for_a_lodestones_name_once", TotalReviewTests::clientAsksOnce);
        test("total_camera_deletes_no_one_elses_photo", TotalReviewTests::cameraKeepsOthersPhotos);
        test("total_wand_takes_a_lodestones_name_back_too", TotalReviewTests::wandForgetsTheName);
        test("total_wand_fills_no_unloaded_place", TotalReviewTests::wandLeavesTheUnloaded);
        test("total_door_leaf_asks_for_the_door", TotalReviewTests::leafAsksForTheDoor);
        test("total_wand_does_not_hand_back_what_was_used_up", TotalReviewTests::wandKeepsWhatWasUsedUp);
        test("total_wand_makes_no_water", TotalReviewTests::wandMakesNoWater);
        test("total_wand_gives_no_flower_cut_from", TotalReviewTests::wandGivesNoFlowerCutFrom);
        NookworksGameTests.test("total_warp_anchor_leaves_a_spawner_its_dark", 200, helper -> spawnerDark(helper,
                ModBlocks.WARP_ANCHOR.get().defaultBlockState().setValue(WarpAnchorBlock.ON, true)));
        NookworksGameTests.test("total_spawner_link_leaves_a_spawner_its_dark", 200, helper -> spawnerDark(helper,
                ModBlocks.SPAWNER_LINK_SENDER.get().defaultBlockState().setValue(SpawnerLinkSenderBlock.LIT, true)));
        test("total_not_needed_waits_while_everybody_is_far", TotalReviewTests::notNeededWaits);
        NookworksGameTests.test("total_old_glow_goes_as_it_loads", 200, TotalReviewTests::oldGlowGoes);
        NookworksGameTests.test("total_experience_pipe_pulls_another_mods_experience", 100, TotalReviewTests::pullsOthersExperience);
        test("total_recycler_leaves_what_holds_brass", TotalReviewTests::recyclerLeavesBrass);
        test("total_distiller_says_it_wants_more_wood_vinegar", TotalReviewTests::distillerWantsMore);
        test("total_laser_charging_to_cut_says_what_it_draws", TotalReviewTests::laserSaysWhatItDraws);
        test("total_leaves_below_is_under_the_outputs", TotalReviewTests::leavesBelowUnderTheOutputs);
        test("total_generators_of_one_line_share_its_list", TotalReviewTests::generatorsShareTheList);
        test("total_line_with_nobody_hungry_is_looked_through_once", TotalReviewTests::nobodyHungryAskedOnce);
        test("total_dry_mercury_line_is_asked_a_beat_later", TotalReviewTests::dryMercuryLineRests);
        test("total_marks_of_one_tick_are_one_set", TotalReviewTests::marksOfOneTick);
        test("total_crown_is_read_once_for_all_its_leaves", TotalReviewTests::crownReadOnce);
        test("total_mirror_draws_what_its_glass_shows", TotalReviewTests::mirrorWindow);
        test("total_photo_cut_short_counts_as_gone", TotalReviewTests::photoCutShort);
        test("total_if_bears_a_biome_not_vanillas", TotalReviewTests::ifBearsAnotherBiome);
        test("total_retort_liquid_is_never_empty", TotalReviewTests::retortLiquidNeverEmpty);
        test("total_blast_that_breaks_nothing_leaves_a_cut_flower", TotalReviewTests::windLeavesACutFlower);
        test("total_tied_chest_cart_is_found_by_no_hopper", TotalReviewTests::tiedCartFoundByNoHopper);
        test("total_spawner_another_mod_drops_is_not_doubled", TotalReviewTests::spawnerNotDoubled);
        test("total_retort_reagents_are_sent_as_items", TotalReviewTests::reagentsSentAsItems);
        test("total_kitchen_tap_pours_what_the_machine_gives", 200, TotalReviewTests::tapPoursWhatIsGiven);
        test("total_farmers_sow_nourished_soil", TotalReviewTests::farmersSowNourishedSoil);
        test("total_recipes_take_the_common_tags", TotalReviewTests::recipesTakeCommonTags);
        test("total_sorter_asks_a_long_store_to_its_end", TotalReviewTests::sorterAsksALongStore);
        test("total_wind_chime_on_a_rope_is_rung_by_the_server", TotalReviewTests::hungChimeRungByTheServer);
        test("total_painting_frame_waits_for_a_claims_answer", TotalReviewTests::paintingFrameWaits);
        test("total_grill_and_nukadoko_leave_the_hand_empty", TotalReviewTests::takenOffTheHand);
        test("total_held_press_pulls_no_rope_up", 100, TotalReviewTests::heldPressPullsNoRopeUp);
        test("total_held_press_unties_no_load", 100, TotalReviewTests::heldPressUntiesNoLoad);
        test("total_belts_come_off_with_a_shield_in_the_other_hand", TotalReviewTests::beltsOffWithAShield);
        test("total_label_sample_stays_on_a_double_click", TotalReviewTests::sampleStaysOnADoubleClick);
        test("total_generators_empties_miss_the_hopper_on_it", 100, TotalReviewTests::emptiesMissTheHopper);
        test("total_soap_washes_wool_stairs_and_slabs", TotalReviewTests::soapWashesWoolStairs);
        test("total_bottles_close_up_without_a_lost_mods", TotalReviewTests::bottlesCloseUp);
        test("total_full_bookend_spends_the_click", TotalReviewTests::fullBookendSpendsTheClick);
        test("total_slab_fills_a_turned_half_from_beside", TotalReviewTests::slabFillsATurnedHalf);
        test("total_planters_strands_ask_the_growth_event", TotalReviewTests::strandsAskTheGrowthEvent);
        test("total_kitchen_tap_turned_is_heard", 200, TotalReviewTests::tapTurnedIsHeard);
        test("total_empty_pipe_asks_a_refuser_once_a_beat", TotalReviewTests::pipeAsksOnceABeat);
        test("total_lodestone_carried_off_leaves_no_name", TotalReviewTests::carriedLodestoneLeavesNoName);
        test("total_wheel_counts_whole_notches", TotalReviewTests::wheelCountsNotches);
        test("total_sorter_pages_name_what_the_screen_shows", TotalReviewTests::sorterPagesNameTheSign);
        test("total_status_line_says_how_many_piglins", TotalReviewTests::statusSaysHowMany);
        test("total_big_figures_are_written_as_the_language_does", TotalReviewTests::figuresAreGrouped);
        test("total_recipe_choice_is_shown_anew_in_another_colour", TotalReviewTests::choiceShownAnew);
        test("total_wheel_stops_over_a_ghost", TotalReviewTests::wheelStopsOverAGhost);
        test("total_held_press_does_one_thing", 200, TotalReviewTests::heldPressDoesOneThing);
        test("total_barrel_upgraded_is_not_opened_by_the_same_press", 100, TotalReviewTests::upgradedNotOpened);
        test("total_recycler_waits_for_the_next_chunks_entities", TotalReviewTests::openBesideIsShared);
    }

    private TotalReviewTests() {}

    /** A long count in a chunk where nothing else is at work: the chunk is to be saved as it goes, or the count starts over. */
    private static void timerCountSaved(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos.below(), Blocks.STONE);
        helper.setBlock(pos, ModBlocks.NESTED_TIMER.get());
        NestedTimerBlockEntity timer = helper.getBlockEntity(pos, NestedTimerBlockEntity.class);
        timer.setInterval(72_000);
        BlockPos at = helper.absolutePos(pos);
        LevelChunk chunk = level.getChunkAt(at);
        chunk.tryMarkSaved();
        for (int i = 0; i < 200; i++) {
            NestedTimerBlockEntity.serverTick(level, at, helper.getBlockState(pos), timer);
        }
        check(helper, chunk.isUnsaved(), "ten seconds of its count are to be saved");
        helper.succeed();
    }

    /** A 26.3 server that stops saves its players without logging them out: the If they are in is known all the same. */
    private static void markedOnArrival(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel ifLevel = R7TravelIfTests.rolled(server);
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 in = Vec3.atBottomCenterOf(new BlockPos(0, ifLevel.getMaxY() - 8, 0));
        IfGates.passing(() -> player.teleport(new TeleportTransition(ifLevel, in, Vec3.ZERO, 0, 0, TeleportTransition.DO_NOTHING)));
        check(helper, player.level() == ifLevel, "set down in the If");
        int mark = player.getPersistentData().getIntOr("nookworks:left_in_if", -1);
        check(helper, mark == IfWorld.get(server).generation(), "marked as being there while they are: " + mark);
        helper.succeed();
    }

    /** The sixth Die has fallen: the If's number is on the disk before anything of the If is (a hard kill mixes two Ifs). */
    private static void numberWrittenAtOnce(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        R7TravelIfTests.rolled(server);
        Path file = server.getWorldPath(LevelResource.DATA).resolve("nookworks").resolve("if_world.dat");
        helper.succeedWhen(() -> check(helper, written(file) == IfWorld.THROWS, "all six throws are on the disk: " + written(file)));
    }

    /** How many throws {@code file} has of the If's number; -1 for no file yet. */
    private static int written(Path file) {
        try {
            return Files.isRegularFile(file) ? NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).getCompoundOrEmpty("data")
                    .getListOrEmpty("faces").size() : -1;
        } catch (IOException e) {
            return -1; // being written
        }
    }

    /**
     * The name box closed with Done and nothing changed sends nothing (LodestoneNameScreen), so what comes is a name they
     * typed: also the very words the server reads for the lodestone's own name, which a dedicated one reads in English
     * whatever the player's game is in - someone reading 平原 typed "Plains", and nothing happened. It is a name they gave,
     * and the next lodestone is not called the same.
     */
    private static void lodestoneNamedItsOwn(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos first = new BlockPos(1, 2, 2);
        BlockPos second = new BlockPos(4, 2, 2);
        helper.setBlock(first, Blocks.LODESTONE);
        Component own = LodestoneNames.ensure(level, helper.absolutePos(first));
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        player.snapTo(helper.absoluteVec(new Vec3(2.5, 2, 2.5)));
        check(helper, LodestoneNames.given(level, helper.absolutePos(first)) == null, "the name it gave itself is not theirs");
        check(helper, LodestoneNames.rename(player, helper.absolutePos(first), own.getString()), "what they typed is heard");
        Component after = LodestoneNames.of(GlobalPos.of(level.dimension(), helper.absolutePos(first))).orElseThrow();
        check(helper, own.getString().equals(LodestoneNames.given(level, helper.absolutePos(first))) && after.getString().equals(own.getString()),
                "it is a name they gave: " + after);
        helper.setBlock(second, Blocks.LODESTONE);
        Component next = LodestoneNames.ensure(level, helper.absolutePos(second));
        check(helper, !next.getString().equals(after.getString()), "the next one is not called the same: " + next.getString());
        helper.succeed();
    }

    /** The game clicks again each fifth of a second while the button is held, however long the server's ticks are. */
    private static void heldPressOnASlowServer(GameTestHelper helper) {
        for (int ticks = 0; ticks <= 12; ticks++) {
            check(helper, HeldClick.onBeat(ticks, 50) == (ticks >= 3 && ticks <= 6), "at full pace, " + ticks + " ticks on");
        }
        check(helper, HeldClick.onBeat(2, 100), "at ten ticks a second a held button's next click comes two ticks on");
        check(helper, HeldClick.onBeat(1, 200), "at five, one");
        check(helper, HeldClick.onBeat(8, 25), "at forty, eight");
        check(helper, !HeldClick.onBeat(0, 200) && !HeldClick.onBeat(8, 100), "not two in one tick, nor one long after");
        helper.succeed();
    }

    /** A client's chunk come again carries nothing from before: what the server has to say of it comes behind it. */
    private static void chunkForgetsItsMarks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        var chunk = new net.minecraft.world.level.chunk.LevelChunk(level, new net.minecraft.world.level.ChunkPos(at.getX() >> 4, at.getZ() >> 4));
        chunk.setData(dev.nookworks.feature.Fireproofing.COATED, new it.unimi.dsi.fastutil.longs.LongOpenHashSet(new long[] {at.asLong()}));
        var laid = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<BlockState>();
        laid.put(at.asLong(), Blocks.MOSS_CARPET.defaultBlockState());
        chunk.setData(dev.nookworks.feature.CarpetUnderlay.LAID, laid);
        check(helper, chunk.hasData(dev.nookworks.feature.CarpetUnderlay.LAID), "a carpet laid there, the control");
        dev.nookworks.feature.SyncedMarks.forget(chunk);
        check(helper, !chunk.hasData(dev.nookworks.feature.CarpetUnderlay.LAID) && !chunk.hasData(dev.nookworks.feature.Fireproofing.COATED), "forgotten");
        helper.succeed();
    }

    /** The first sync of a player's travel log goes to everyone who sees them: what it writes must hold no place. */
    private static void travelLogKeepsItsPlaces(GameTestHelper helper) {
        TravelLog log = TravelLog.EMPTY.withVisit(Level.NETHER).withLastPos(Level.OVERWORLD, new BlockPos(100, 64, -200))
                .withDestination(Optional.of(Level.NETHER));
        ByteBuf buf = Unpooled.buffer();
        TravelLog.STREAM_CODEC.encode(buf, log);
        TravelLog read = TravelLog.STREAM_CODEC.decode(buf);
        check(helper, read.destination().equals(log.destination()), "the destination goes out, for the panel");
        check(helper, read.lastPos().isEmpty() && read.visited().isEmpty(), "no place does: " + read);
        helper.succeed();
    }

    /** A Wooden Tray lifted with a meal on it: no furnace takes it as fuel, by hopper or by shift-click, and burns the meal. */
    private static void ladenTrayIsNoFuel(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos.below(), Blocks.STONE);
        helper.setBlock(pos, ModKitchen.WOODEN_TRAY.get());
        TrayBlockEntity tray = helper.getBlockEntity(pos, TrayBlockEntity.class);
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        tray.place(helper.getLevel(), player, new ItemStack(Items.BREAD));
        ItemStack lifted = tray.lift();
        check(helper, lifted.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItemCopyStream().count() == 1,
                "the bread is lifted with it: " + lifted);
        BlockPos at = new BlockPos(4, 2, 2);
        helper.setBlock(at, Blocks.FURNACE);
        FurnaceBlockEntity furnace = helper.getBlockEntity(at, FurnaceBlockEntity.class);
        check(helper, !furnace.canPlaceItem(1, lifted), "a furnace does not take the laden tray as fuel");
        helper.succeed();
    }

    /** A Generator taken up with oil in it is not used up, oil and all, by the Diesel Generator's recipe; a dry one is. */
    private static void oiledGeneratorIsNotUsedUp(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (int amount : new int[] {0, 1_000}) {
            BlockPos at = new BlockPos(1, 1, 1);
            helper.setBlock(at, Blocks.AIR);
            helper.setBlock(at, ModBlocks.GENERATOR.get());
            GeneratorBlockEntity generator = helper.getBlockEntity(at, GeneratorBlockEntity.class);
            if (amount > 0) {
                Move.insert(generator.fluidHandler(), FluidResource.of(OilFluids.SOURCE.get()), amount);
            }
            ItemStack taken = Block.getDrops(helper.getBlockState(at), level, helper.absolutePos(at), generator, null,
                    new ItemStack(Items.IRON_PICKAXE)).stream().filter(s -> s.is(ModItems.GENERATOR.get())).findFirst().orElseThrow();
            check(helper, taken.has(ModDataComponents.HELD_FLUIDS.get()) == amount > 0, "it keeps its oil: " + taken.getComponents());
            ItemStack iron = new ItemStack(Items.IRON_INGOT);
            ItemStack brass = new ItemStack(ModItems.BRASS_INGOT.get());
            CraftingInput grid = CraftingInput.of(3, 3, List.of(iron, new ItemStack(ModItems.COPPER_TANK.get()), iron, brass, taken, brass,
                    iron, new ItemStack(Items.IRON_BLOCK), iron));
            ItemStack made = level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level)
                    .map(recipe -> recipe.value().assemble(grid)).orElse(ItemStack.EMPTY);
            check(helper, made.is(ModItems.DIESEL_GENERATOR.get()) == (amount == 0), amount + " mB of oil in it: " + made);
        }
        helper.succeed();
    }

    /** An item dragged onto a sorter's filter with data nested as deep as a packet may bring it: its chunk still reads back. */
    private static void ghostKeepsNoHeavyData(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, ModBlocks.PRECISION_SORTER.get());
        SorterBlockEntity sorter = helper.getBlockEntity(pos, SorterBlockEntity.class);
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        player.snapTo(helper.absoluteVec(new Vec3(2.5, 2, 0.5)));
        SorterMenu menu = (SorterMenu) sorter.createMenu(1, player.getInventory(), player);
        player.containerMenu = menu;
        CompoundTag deep = new CompoundTag();
        for (int i = 1; i < 508; i++) {
            CompoundTag out = new CompoundTag();
            out.put("a", deep);
            deep = out;
        }
        ItemStack stone = new ItemStack(Items.STONE);
        stone.set(DataComponents.CUSTOM_DATA, CustomData.of(deep));
        GhostSlots.dropped(player, menu.containerId, 0, stone);
        String read;
        try {
            ListTag list = new ListTag();
            list.add(sorter.saveWithFullMetadata(helper.getLevel().registryAccess()));
            CompoundTag chunk = new CompoundTag();
            chunk.put("block_entities", list);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            NbtIo.write(chunk, new DataOutputStream(out));
            NbtIo.read(new DataInputStream(new ByteArrayInputStream(out.toByteArray())));
            read = "reads";
        } catch (Exception | StackOverflowError e) {
            read = e.getClass().getSimpleName();
        } finally {
            player.containerMenu = player.inventoryMenu;
        }
        check(helper, sorter.filter().getItem(0).is(Items.STONE), "the filter is stone");
        check(helper, read.equals("reads"), "and its chunk reads back: " + read);
        helper.succeed();
    }

    /** What our entities keep may hold a block or a name of any kind: an egg's or an item's data for them is an operator's only. */
    private static void entityDataIsAnOperators(GameTestHelper helper) {
        List<String> open = new ArrayList<>();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if (id.getNamespace().equals("nookworks") && !type.onlyOpCanSetNbt()) {
                open.add(id.getPath());
            }
        }
        for (String id : List.of("tied_load", "rope_knot", "hung_item", "hung_banner", "poster", "label")) {
            check(helper, !open.contains(id), id + " is open to anyone's data, as are: " + open);
        }
        helper.succeed();
    }

    /** A Lodestone set down with a name no anvil gives: kept as the name box would, plain and fifty letters at most. */
    private static void lodestoneNameCut(GameTestHelper helper) {
        ServerPlayer player = PlayTests.survivor(helper, new Vec3(3.5, 2, 3.5));
        ItemStack named = new ItemStack(Items.LODESTONE);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("x".repeat(10_000)).append(Component.literal("y")));
        PlayTests.setDown(helper, player, named, new BlockPos(1, 1, 1));
        Component name = LodestoneNames.of(GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(new BlockPos(1, 2, 1)))).orElseThrow();
        check(helper, name.getString().length() <= LodestoneNames.MAX_LENGTH && name.getSiblings().isEmpty(), "letters kept: " + name.getString().length());
        helper.succeed();
    }

    /**
     * Where lodestones stand and what they are called is told only to a player who has a pearl or a compass to them, or
     * looks at one (their game asks); and one who asks in a stream is answered a few times a second.
     */
    private static void lodestonesToldToWhoMeetsThem(GameTestHelper helper) {
        ServerPlayer owner = PlayTests.survivor(helper, new Vec3(3.5, 2, 3.5));
        ServerPlayer other = PlayTests.survivor(helper, new Vec3(3.5, 2, 4.5));
        PlayTests.setDown(helper, owner, new ItemStack(Items.LODESTONE), new BlockPos(1, 1, 1));
        BlockPos stone = helper.absolutePos(new BlockPos(1, 2, 1));
        GlobalPos at = GlobalPos.of(helper.getLevel().dimension(), stone);
        check(helper, LodestoneNames.of(at).isPresent(), "named as it was set down");
        check(helper, !LodestoneNames.toldOf(other, at), "and nobody told of it");
        other.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(dev.nookworks.registry.ModItems.LODE_PEARL.get()));
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(other, InteractionHand.MAIN_HAND, stone,
                new BlockHitResult(Vec3.atCenterOf(stone), Direction.UP, stone, false)));
        check(helper, LodestoneNames.toldOf(other, at), "who binds a pearl to it is told, and told again as it is renamed");
        check(helper, !LodestoneNames.toldOf(owner, at), "nobody else is");
        int answered = 0;
        for (int i = 0; i < 40; i++) {
            GlobalPos asked = GlobalPos.of(helper.getLevel().dimension(), stone.above(1 + i));
            LodestoneNames.asked(owner, List.of(asked));
            answered += LodestoneNames.toldOf(owner, asked) ? 1 : 0;
        }
        check(helper, answered >= 1 && answered <= 8, "forty questions at once, answered: " + answered);
        helper.succeed();
    }

    /** A client's half: a name it does not know is asked for once, not again while the answer is on its way; then it is known. */
    private static void clientAsksOnce(GameTestHelper helper) {
        GlobalPos at = GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(new BlockPos(1, 2, 1)));
        // (off the server's thread a name is read as a client reads it)
        java.util.function.Supplier<Optional<Component>> read = () -> java.util.concurrent.CompletableFuture.supplyAsync(() -> LodestoneNames.of(at)).join();
        LodestoneNames.clientForget();
        AfterTest.undo(helper, LodestoneNames::clientForget);
        check(helper, LodestoneNames.wanted(0).isEmpty(), "nothing met, nothing asked");
        check(helper, read.get().isEmpty(), "not known yet");
        check(helper, LodestoneNames.wanted(0).equals(List.of(at)), "asked for");
        read.get();
        check(helper, LodestoneNames.wanted(10).isEmpty(), "and not again at once");
        check(helper, LodestoneNames.wanted(200).equals(List.of(at)), "again when no answer came");
        LodestoneNames.received(java.util.Map.of(at, Optional.empty()));
        read.get();
        check(helper, LodestoneNames.wanted(400).isEmpty(), "answered with no name: not asked for again");
        LodestoneNames.received(java.util.Map.of(at, Optional.of(Component.literal("biome.some_mod." + "x".repeat(40)))));
        check(helper, LodestoneNames.nameText(at).length() == LodestoneNames.MAX_LENGTH, "no more of a long name than its box holds: "
                + LodestoneNames.nameText(at));
        LodestoneNames.received(java.util.Map.of(at, Optional.of(Component.literal("Home"))));
        check(helper, read.get().map(Component::getString).equals(Optional.of("Home")), "and a name that comes later is shown");
        helper.succeed();
    }

    /** A camera with others' photo numbers in it (borrowed, or made in creative) pushes out only its photographer's own. */
    private static void cameraKeepsOthersPhotos(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ServerPlayer first = CameraTests.withCamera(helper);
        ServerPlayer second = CameraTests.withCamera(helper);
        int theirs = CameraTests.shoot(first, 1);
        List<Integer> nine = new ArrayList<>(List.of(theirs));
        while (nine.size() < dev.nookworks.photo.Photos.KEPT) {
            nine.add(1_000_000 + nine.size());
        }
        second.getMainHandItem().set(dev.nookworks.registry.ModDataComponents.CAMERA_PHOTOS.get(), List.copyOf(nine));
        int own = CameraTests.shoot(second, 2);
        check(helper, own > 0 && !dev.nookworks.photo.CameraItem.photos(second.getMainHandItem()).contains(theirs), "the number is pushed out");
        check(helper, dev.nookworks.photo.Photos.get(server, theirs) != null, "the photo, another player's, is not deleted");
        helper.succeed();
    }

    /** Lodestones a wand spread and took back leave no name behind, so the next one set down is not called after ten that are gone. */
    private static void wandForgetsTheName(GameTestHelper helper) {
        ServerPlayer player = WandTests.reinforced(helper, new ArrayList<>());
        for (int x = 2; x <= 4; x++) {
            for (int z = 2; z <= 4; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.LODESTONE);
            }
        }
        player.getInventory().setItem(1, new ItemStack(Items.LODESTONE, 20));
        WandTests.click(helper, player, new BlockPos(3, 1, 3), Direction.UP);
        GlobalPos at = GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(new BlockPos(3, 2, 3)));
        check(helper, LodestoneNames.of(at).isPresent(), "named as it was set down");
        WandTests.air(player, true);
        check(helper, helper.getBlockState(new BlockPos(3, 2, 3)).isAir(), "taken back");
        check(helper, LodestoneNames.of(at).isEmpty(), "and its name forgotten: " + LodestoneNames.of(at));
        helper.succeed();
    }

    /** A box marked out, then its owner far away: the wand neither loads the place nor builds there. */
    private static void wandLeavesTheUnloaded(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = WandTests.reinforced(helper, new ArrayList<>());
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.STONE, 64));
        ItemStack wand = player.getMainHandItem();
        wand.set(ModDataComponents.WAND_MODE.get(), WandMode.FILL);
        BlockPos far = helper.absolutePos(new BlockPos(0, 1, 0)).north(4_096);
        check(helper, !level.isLoaded(far), "nothing is loaded there");
        wand.set(ModDataComponents.WAND_BOX.get(), new WandBox(GlobalPos.of(level.dimension(), far), Optional.of(far.east(2)),
                Blocks.STONE.defaultBlockState()));
        WandTests.air(player, false);
        helper.runAfterDelay(5, () -> {
            check(helper, player.getOffhandItem().getCount() == 64, "no stone goes: " + player.getOffhandItem().getCount());
            check(helper, !level.isLoaded(far), "and the place is still not loaded");
            helper.succeed();
        });
    }

    /** A Dock-a-Daemon Door's leaf slid over a wall outside its claim: a click there asks for the door, and shuts nothing refused. */
    private static void leafAsksForTheDoor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        TravelTests.forgetAllDoors(level);
        ServerPlayer player = TravelTests.player(helper);
        TravelTests.placeDoor(helper, player, new BlockPos(2, 1, 2));
        BlockPos home = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockState shut = level.getBlockState(home);
        ((DoorBlock) shut.getBlock()).setOpen(null, level, shut, home, true);
        BlockState open = level.getBlockState(home);
        Direction front = DaemonDoorBlock.front(open);
        BlockPos wall = home.relative(DaemonDoorBlock.slideSide(open)).above();
        Consumer<PlayerInteractEvent.RightClickBlock> claim = event -> {
            if (event.getPos().equals(home) || event.getPos().equals(home.above())) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.RightClickBlock.class, claim);
        AfterTest.undo(helper, () -> NeoForge.EVENT_BUS.unregister(claim));
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        Vec3 before = Vec3.atCenterOf(wall).relative(front, 2);
        player.snapTo(before.x, before.y - 1, before.z);
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, wall,
                new BlockHitResult(Vec3.atCenterOf(wall).relative(front, 0.5), front, wall, false)));
        boolean stillOpen = level.getBlockState(home).getValue(DoorBlock.OPEN);
        TravelTests.forgetAllDoors(level);
        check(helper, stillOpen, "the claimed door stays open");
        helper.succeed();
    }

    /** TNT set into a powered square is lit as it goes down, a sponge soaks as it does: neither comes back to the hand as it was. */
    private static void wandKeepsWhatWasUsedUp(GameTestHelper helper) {
        ServerPlayer player = WandTests.reinforced(helper, new ArrayList<>());
        helper.setBlock(new BlockPos(1, 2, 1), Blocks.TNT);
        helper.setBlock(new BlockPos(3, 2, 1), Blocks.REDSTONE_BLOCK);
        player.getInventory().setItem(1, new ItemStack(Items.TNT, 2));
        WandTests.click(helper, player, new BlockPos(1, 2, 1), Direction.EAST);
        helper.getLevel().getEntitiesOfClass(PrimedTnt.class, new AABB(helper.absolutePos(new BlockPos(2, 2, 1))).inflate(3)).forEach(Entity::discard);
        check(helper, helper.getBlockState(new BlockPos(2, 2, 1)).isAir() && player.getInventory().countItem(Items.TNT) == 1, "set and lit at once: "
                + player.getInventory().countItem(Items.TNT));
        WandTests.air(player, true);
        int tnt = player.getInventory().countItem(Items.TNT);
        helper.setBlock(new BlockPos(1, 2, 1), Blocks.AIR);
        helper.setBlock(new BlockPos(3, 2, 1), Blocks.AIR);
        check(helper, tnt == 1, "the lit one is not handed back: " + tnt);
        helper.succeed();
    }

    /** Kelp goes only into water that is there, as by hand: a wand made a source of every dry square it set some in. */
    private static void wandMakesNoWater(GameTestHelper helper) {
        ServerPlayer player = WandTests.reinforced(helper, new ArrayList<>());
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
        helper.setBlock(new BlockPos(2, 1, 1), Blocks.STONE);
        helper.setBlock(new BlockPos(1, 2, 1), Blocks.KELP);
        player.getInventory().setItem(1, new ItemStack(Items.KELP, 4));
        WandTests.click(helper, player, new BlockPos(1, 2, 1), Direction.EAST);
        BlockState beside = helper.getBlockState(new BlockPos(2, 2, 1));
        helper.setBlock(new BlockPos(2, 2, 1), Blocks.WATER);
        int left = player.getInventory().countItem(Items.KELP);
        WandTests.click(helper, player, new BlockPos(1, 2, 1), Direction.EAST);
        boolean goes = helper.getBlockState(new BlockPos(2, 2, 1)).is(Blocks.KELP);
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                helper.setBlock(new BlockPos(x, 2, z), Blocks.AIR);
            }
        }
        check(helper, goes, "into a source it goes (the control)");
        check(helper, !beside.is(Blocks.KELP) && left == 4, "none in a dry square: " + beside + ", kelp left " + left);
        helper.succeed();
    }

    /** A flower cut from gives nothing broken: nor does the wand hand it back whole as it takes back what it set. */
    private static void wandGivesNoFlowerCutFrom(GameTestHelper helper) {
        ServerPlayer player = WandTests.reinforced(helper, new ArrayList<>());
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.DIRT);
        helper.setBlock(new BlockPos(2, 1, 1), Blocks.DIRT);
        helper.setBlock(new BlockPos(1, 2, 1), Blocks.BLUE_ORCHID);
        player.getInventory().setItem(1, new ItemStack(Items.BLUE_ORCHID));
        WandTests.click(helper, player, new BlockPos(1, 2, 1), Direction.EAST);
        BlockPos set = helper.absolutePos(new BlockPos(2, 2, 1));
        check(helper, helper.getLevel().getBlockState(set).is(Blocks.BLUE_ORCHID), "one set down beside it");
        CutFlowers.cut(helper.getLevel(), set, null, Direction.UP);
        check(helper, CutFlowers.everCut(helper.getLevel(), set) && helper.getLevel().getBlockState(set).is(Blocks.BLUE_ORCHID), "cut from, and still there");
        WandTests.air(player, true);
        check(helper, player.getInventory().countItem(Items.BLUE_ORCHID) == 0, "not handed back whole");
        helper.succeed();
    }

    /**
     * A spawner in the middle of a dark room, nine by nine: of the places it tries (vanilla's own draw), as many are dark
     * enough with {@code beside} on top of it as without. Built high over the arena, where no other test is.
     */
    private static void spawnerDark(GameTestHelper helper, BlockState beside) {
        ServerLevel level = helper.getLevel();
        BlockPos spawner = helper.absolutePos(new BlockPos(3, 2, 3)).above(40);
        List<BlockPos> room = new ArrayList<>();
        BlockPos.betweenClosed(spawner.offset(-5, -2, -5), spawner.offset(5, 4, 5)).forEach(p -> room.add(p.immutable()));
        for (BlockPos p : room) {
            boolean wall = Math.abs(p.getX() - spawner.getX()) == 5 || Math.abs(p.getZ() - spawner.getZ()) == 5
                    || p.getY() == spawner.getY() - 2 || p.getY() == spawner.getY() + 4;
            level.setBlock(p, wall ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        AfterTest.undo(helper, () -> room.forEach(p -> level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS)));
        level.setBlock(spawner, Blocks.SPAWNER.defaultBlockState(), Block.UPDATE_CLIENTS);
        double[] alone = new double[1];
        helper.startSequence().thenExecuteAfter(40, () -> {
            settleRoom(helper, room, spawner); // the light worked out, in time and not in ticks
            alone[0] = dark(level, spawner);
            level.setBlock(spawner.above(), beside, Block.UPDATE_CLIENTS);
        }).thenExecuteAfter(40, () -> {
            settleRoom(helper, room, spawner);
            double with = dark(level, spawner);
            check(helper, alone[0] > 0.9, "a dark room by itself (the control): " + alone[0]);
            check(helper, with > alone[0] * 0.95, "as dark with it: " + Math.round(100 * with) + " % of the tries, "
                    + Math.round(100 * alone[0]) + " % without");
        }).thenSucceed();
    }

    /** The light of every chunk the room stands in. */
    private static void settleRoom(GameTestHelper helper, List<BlockPos> room, BlockPos middle) {
        room.stream().filter(p -> Math.abs(p.getX() - middle.getX()) == 5 && Math.abs(p.getZ() - middle.getZ()) == 5 && p.getY() == middle.getY())
                .forEach(corner -> settleLight(helper, helper.relativePos(corner)));
    }

    /** The share of a spawner's tries that come out dark enough for a zombie: BaseSpawner.serverTick's draw of the place. */
    private static double dark(ServerLevel level, BlockPos pos) {
        RandomSource random = RandomSource.create(20261224L);
        int range = 4;
        int fit = 0;
        for (int i = 0; i < 4_000; i++) {
            BlockPos at = BlockPos.containing(pos.getX() + (random.nextDouble() - random.nextDouble()) * range + 0.5,
                    pos.getY() + random.nextInt(3) - 1, pos.getZ() + (random.nextDouble() - random.nextDouble()) * range + 0.5);
            if (Monster.isDarkEnoughToSpawn(level, at, random)) {
                fit++;
            }
        }
        return fit / 4_000.0;
    }

    /** "Player: Not needed" with the nearest player over 128 blocks off: its zombies would be gone at once, so it waits and pays nothing. */
    private static void notNeededWaits(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos spawner = helper.absolutePos(new BlockPos(1, 2, 1)).west(3_000);
        LevelChunk chunk = level.getChunkAt(spawner);
        level.setChunkForced(chunk.getPos().x(), chunk.getPos().z(), true);
        AfterTest.undo(helper, () -> {
            level.removeBlock(spawner, false);
            level.removeBlock(spawner.above(), false);
            level.setChunkForced(chunk.getPos().x(), chunk.getPos().z(), false);
        });
        level.setBlockAndUpdate(spawner, Blocks.SPAWNER.defaultBlockState());
        level.setBlockAndUpdate(spawner.above(), ModBlocks.SPAWNER_LINK_SENDER.get().defaultBlockState());
        SpawnerControllerBlockEntity controller = StorageTests.buildControl(helper, SpawnerSettings.DEFAULT.withNeedsPlayer(false), 10_000);
        helper.getBlockEntity(new BlockPos(0, 1, 0), SpawnerLinkReceiverBlockEntity.class)
                .setLink(GlobalPos.of(level.dimension(), spawner.above()), 0L);
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        int each = SpawnerControllerBlockEntity.PERIOD * SpawnerSettings.DEFAULT.withNeedsPlayer(false).energyPerTick();
        player.snapTo(Vec3.atCenterOf(spawner).add(0, 0, 100));
        check(helper, paid(level, controller, spawner, EntityTypes.ZOMBIE) == each, "100 blocks off it runs and is paid for");
        player.snapTo(Vec3.atCenterOf(spawner).add(0, 0, 140));
        check(helper, paid(level, controller, spawner, EntityTypes.ZOMBIE) == 0, "140 off it waits, at no cost");
        net.minecraft.world.Difficulty was = level.getDifficulty();
        level.getServer().setDifficulty(net.minecraft.world.Difficulty.PEACEFUL, true);
        try {
            check(helper, paid(level, controller, spawner, EntityTypes.HUSK) == 0, "first asked about on Peaceful, where the game makes none");
        } finally {
            level.getServer().setDifficulty(was, true);
        }
        check(helper, paid(level, controller, spawner, EntityTypes.ZOMBIE) == 0, "and it waits still");
        check(helper, controller.allWait() && controller.linked() == 1 && controller.costPerTick() == 0, "and says so");
        check(helper, controller.within() == 128 && told(controller).contains("128"), "and how near is near enough: " + told(controller));
        player.snapTo(Vec3.atCenterOf(spawner).add(0, 0, 100));
        check(helper, paid(level, controller, spawner, EntityTypes.COD) == 0 && controller.within() == 64 && told(controller).contains("64")
                && !told(controller).contains("128"), "a cod is gone past 64 already, and that is what it says: " + told(controller));
        player.snapTo(Vec3.atCenterOf(spawner).add(0, 0, 60));
        check(helper, paid(level, controller, spawner, EntityTypes.COD) == each, "60 off its cod stay: it runs");
        player.snapTo(Vec3.atCenterOf(spawner).add(0, 0, 140));
        check(helper, paid(level, controller, spawner, EntityTypes.PIG) == each, "a pig stays however far: it runs");
        check(helper, paid(level, controller, spawner, EntityTypes.SHULKER) == each, "so does a shulker, a monster");
        check(helper, !controller.allWait(), "and it says nothing of waiting");
        helper.succeed();
    }

    /** What the controller says of itself to one who looks at it. */
    private static String told(SpawnerControllerBlockEntity controller) {
        List<String> lines = new ArrayList<>();
        controller.readout(line -> lines.add(line.getString()));
        return String.join(" / ", lines);
    }

    /** What one of the controller's periods takes with a spawner of {@code type}. */
    private static long paid(ServerLevel level, SpawnerControllerBlockEntity controller, BlockPos spawner, EntityType<?> type) {
        ((SpawnerBlockEntity) level.getBlockEntity(spawner)).setEntityId(type, level.getRandom());
        long before = controller.energy().getAmountAsLong();
        controller.update(level);
        return before - controller.energy().getAmountAsLong();
    }

    /** A Warp Anchor from a world of 1.16.2, its light of 7 saved with the chunk: the glow goes as it loads, not only when it is broken. */
    private static void oldGlowGoes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(3, 2, 3)).above(40);
        level.setBlockAndUpdate(at, Blocks.GLOWSTONE.defaultBlockState());
        AfterTest.undo(helper, () -> level.removeBlock(at, false));
        BlockState anchor = ModBlocks.WARP_ANCHOR.get().defaultBlockState();
        helper.startSequence().thenExecuteAfter(20, () -> {
            settleLight(helper, helper.relativePos(at)); // the glowstone's light there, in time and not in ticks
            // set straight into the section, as a chunk is read: no light is asked about
            LevelChunk chunk = level.getChunkAt(at);
            chunk.getSection(chunk.getSectionIndex(at.getY())).setBlockState(at.getX() & 15, at.getY() & 15, at.getZ() & 15, anchor);
        }).thenExecuteAfter(20, () -> {
            check(helper, level.getBrightness(LightLayer.BLOCK, at.above()) == 14, "the light as it was saved (the control)");
            WarpAnchorBlockEntity entity = new WarpAnchorBlockEntity(at, anchor);
            level.getChunkAt(at).addAndRegisterBlockEntity(entity);
            entity.onLoad();
            settleLight(helper, helper.relativePos(at));
        }).thenWaitUntil(() -> check(helper, level.getBrightness(LightLayer.BLOCK, at.above()) == 0,
                "gone once it has loaded: " + level.getBrightness(LightLayer.BLOCK, at.above()))).thenSucceed();
    }

    // another mod's liquid experience, in the tag through a data pack of its own (testpacks/others): GameTest runs only
    private static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(Registries.FLUID, "nookworks_test");
    private static final Supplier<Fluid> OTHERS_EXPERIENCE = FLUIDS.register("experience", () -> new KeptFluid(
            KeptFluid.properties("liquid_experience", ModItems.EXPERIENCE_BUCKET, 0.8F)
                    .bucketItem(Items.HONEY_BOTTLE.builtInRegistryHolder().key()), ModBlocks.LIQUID_EXPERIENCE, 3, 1, 5, 0.008, false));

    static void listen(IEventBus modEventBus) {
        FLUIDS.register(modEventBus);
        modEventBus.addListener(AddPackFindersEvent.class, event -> {
            if (event.getPackType() == PackType.SERVER_DATA) {
                event.addPackFinders(Nookworks.id("testpacks/others"), PackType.SERVER_DATA, Component.literal("GameTest stand-ins"),
                        PackSource.BUILT_IN, true, Pack.Position.TOP);
            }
        });
    }

    /** Liquid experience not our own ({@link #OTHERS_EXPERIENCE}, in the tag as ours is) drawn from tank to tank. */
    private static void pullsOthersExperience(GameTestHelper helper) {
        BlockPos from = new BlockPos(1, 2, 1);
        BlockPos into = from.east(2);
        helper.setBlock(from, ModBlocks.EXPERIENCE_TANK.get());
        helper.setBlock(into, ModBlocks.EXPERIENCE_TANK.get());
        LiquidCauldronTests.pipe(helper, from.east(), ModBlocks.EXPERIENCE_PIPE.get());
        FluidResource others = FluidResource.of(OTHERS_EXPERIENCE.get());
        var full = helper.getBlockEntity(from, ExperienceTankBlockEntity.class);
        var begun = helper.getBlockEntity(into, ExperienceTankBlockEntity.class);
        check(helper, Move.insert(full.fluidHandler(), others, 8_000) == 8_000 && Move.insert(begun.fluidHandler(), others, 500) == 500,
                "both hold the other's");
        var puller = helper.getBlockEntity(from.east(), FluidPipeBlockEntity.class);
        check(helper, puller.cycle(helper.getLevel(), Direction.WEST) == FluidPipeBlockEntity.SideSetting.PULLING, "it pulls from the full one");
        helper.runAfterDelay(60, () -> {
            check(helper, begun.amount() > 500, "some of it goes over: " + begun.amount());
            helper.succeed();
        });
    }

    /** Settled 2026-10-20: nothing with brass in it is shredded, whose brass would be lost. */
    private static void recyclerLeavesBrass(GameTestHelper helper) {
        List<String> taken = new ArrayList<>();
        for (Block block : List.of(ModBlocks.ITEM_WARP_SENDER.get(), ModBlocks.ITEM_WARP_RECEIVER.get(),
                ModBlocks.HORIZONTAL_ITEM_WARP_SENDER.get(), ModBlocks.HORIZONTAL_ITEM_WARP_RECEIVER.get())) {
            if (RecyclingRecipe.of(new ItemStack(block)) != null) {
                taken.add(BuiltInRegistries.BLOCK.getKey(block).getPath());
            }
        }
        // and whatever else is on the list: none of ours is made with a brass ingot
        for (var recipe : helper.getLevel().getServer().getRecipeManager().getRecipes()) {
            if (recipe.value() instanceof ShapedRecipe || recipe.value() instanceof ShapelessRecipe) {
                CraftingRecipe crafting = (CraftingRecipe) recipe.value();
                boolean brass = crafting.placementInfo().ingredients().stream()
                        .anyMatch(ingredient -> ingredient.test(new ItemStack(ModItems.BRASS_INGOT.get())));
                ItemStack made = brass ? crafting.assemble(CraftingInput.EMPTY) : ItemStack.EMPTY;
                if (!made.isEmpty() && RecyclingRecipe.of(made) != null) {
                    taken.add(recipe.id().identifier().toString());
                }
            }
        }
        check(helper, taken.isEmpty(), "the Recycler takes none of them: " + taken);
        helper.succeed();
    }

    /** A bottle or two of Wood Vinegar in the tank, not a run's worth: the screen does not say there is nothing to work on. */
    private static void distillerWantsMore(GameTestHelper helper) {
        BlockPos base = new BlockPos(2, 1, 2);
        helper.setBlock(base, ModBlocks.DISTILLER.get());
        helper.setBlock(base.above(), ModBlocks.DISTILLATION_COLUMN.get());
        helper.setBlock(base.above(2), ModBlocks.DISTILLATION_COLUMN.get());
        helper.setBlock(base.above(3), ModBlocks.CONDENSER.get());
        var machine = helper.getBlockEntity(base, DistillerBlockEntity.class);
        machine.energy().set((int) machine.energy().getCapacityAsLong());
        machine.setItem(0, new ItemStack(ModOil.WOOD_VINEGAR.get()));
        helper.runAfterDelay(10, () -> {
            check(helper, machine.getItem(0).isEmpty(), "the bottle is poured in");
            check(helper, machine.guiStatus() != MachineStatus.IDLE, "250 mB in its tank: " + machine.guiStatus());
            helper.succeed();
        });
    }

    /** The Laser's gauge while it fills to cut a melon or a pumpkin, its beam off: what it draws standing by. */
    private static void laserSaysWhatItDraws(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 2, 5);
        LaserFruitTests.grown(helper, at.east(3), Blocks.PUMPKIN, Blocks.ATTACHED_PUMPKIN_STEM);
        var laser = LaserFruitTests.laser(helper, at);
        laser.energy().set(MachineTuning.energy(LaserBlockEntity.FE_PER_CUT));
        LaserFruitTests.tick(helper, at, laser, 2);
        check(helper, laser.guiStatus() == MachineStatus.CHARGING_CUT, "it fills for the cut: " + laser.guiStatus());
        check(helper, laser.guiEnergyRate() == MachineTuning.energy(LaserBlockEntity.FE_STANDBY), "FE a tick it says it uses: " + laser.guiEnergyRate());
        helper.succeed();
    }

    /**
     * The arrow that says "leaves below" stands in the middle under the outputs it is about, on every machine: as it is in
     * this game, and with add-ons' tanks in its row, whether one is in or not. Two more tanks push the Stirring Tank's output
     * down to the floor of the bay, and with no room under it the arrow stands beside it, at its middle.
     */
    private static void leavesBelowUnderTheOutputs(GameTestHelper helper) {
        List<String> off = new ArrayList<>();
        for (MachineLayout layout : MachineLayout.values()) {
            leavesBelow(layout.toString(), layout.spots(), layout.belowX(), layout.belowY(), off);
        }
        var in = MachineLayout.Flow.IN;
        var stirring = MachineLayout.crowdedStirringTank(List.of(in, in));
        leavesBelow("STIRRING_TANK and two tanks", stirring.spots(), stirring.belowX(), stirring.belowY(), off);
        var generator = MachineLayout.generatorWithTank(in);
        leavesBelow("GENERATOR and a tank", generator.spots(), generator.belowX(), generator.belowY(), off);
        check(helper, off.isEmpty(), "pixels off: " + off);
        helper.succeed();
    }

    private static void leavesBelow(String machine, List<MachineLayout.Spot> spots, int x, int y, List<String> off) {
        var outputs = spots.stream().filter(MachineLayout.Spot::output).toList();
        if (x < 0 || outputs.isEmpty()) {
            return;
        }
        var across = outputs.stream().mapToInt(MachineLayout.Spot::x).summaryStatistics();
        var down = outputs.stream().mapToInt(MachineLayout.Spot::y).summaryStatistics();
        int bottom = down.getMax() + 16;
        // the arrow is 7 wide and 4 high, and stands 4 off
        boolean under = bottom + 4 + 4 <= MachineLayout.BAY_BOTTOM;
        double aside = under ? x + 3.5 - (across.getMin() + across.getMax() + 16) / 2.0 : x - (across.getMax() + 16 + 4);
        double deep = under ? y - (bottom + 4) : y + 2 - (down.getMin() + bottom) / 2.0;
        if (Math.abs(aside) > 1 || Math.abs(deep) > 1) {
            off.add(machine + " " + aside + ", " + deep + (under ? "" : " (beside)"));
        }
    }

    /** Two Generators on one line of cable: one list of what takes power between them, not one made anew for each. */
    private static void generatorsShareTheList(GameTestHelper helper) {
        BlockPos a = new BlockPos(1, 1, 1);
        BlockPos b = new BlockPos(3, 1, 2);
        helper.setBlock(a, ModBlocks.GENERATOR.get());
        helper.setBlock(b, ModBlocks.GENERATOR.get());
        helper.setBlock(new BlockPos(4, 1, 1), ModBlocks.CRUSHER.get());
        LiquidCauldronTests.pipe(helper, new BlockPos(2, 1, 1), ModBlocks.ENERGY_CABLE.get());
        LiquidCauldronTests.pipe(helper, new BlockPos(3, 1, 1), ModBlocks.ENERGY_CABLE.get());
        var first = MachineIO.receivers(helper.getLevel(), helper.absolutePos(a));
        var second = MachineIO.receivers(helper.getLevel(), helper.absolutePos(b));
        check(helper, first.size() == 1 && first.equals(second), "the Crusher for both (the control): " + first + ", " + second);
        check(helper, first == second, "one list");
        helper.succeed();
    }

    /** Generators on one line, its machine full: the first one's look is the tick's; one hungry again is served in the next. */
    private static void nobodyHungryAskedOnce(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos a = new BlockPos(1, 1, 1);
        BlockPos b = new BlockPos(3, 1, 2);
        BlockPos machine = new BlockPos(4, 1, 1);
        helper.setBlock(a, ModBlocks.GENERATOR.get());
        helper.setBlock(b, ModBlocks.GENERATOR.get());
        helper.setBlock(machine, ModBlocks.CRUSHER.get());
        LiquidCauldronTests.pipe(helper, new BlockPos(2, 1, 1), ModBlocks.ENERGY_CABLE.get());
        LiquidCauldronTests.pipe(helper, new BlockPos(3, 1, 1), ModBlocks.ENERGY_CABLE.get());
        SimpleEnergyHandler store = new SimpleEnergyHandler(1_000_000, 1_000_000, 1_000_000, 1_000_000);
        MachineBlockEntity block = helper.getBlockEntity(machine, MachineBlockEntity.class);
        check(helper, MachineIO.pushEnergy(level, helper.absolutePos(a), store, 100) == 100, "a hungry one is sent some (the control)");
        block.energy().set((int) block.energy().getCapacityAsLong());
        check(helper, MachineIO.pushEnergy(level, helper.absolutePos(a), store, 100) == 0, "full: nothing goes");
        block.energy().set(0);
        check(helper, MachineIO.pushEnergy(level, helper.absolutePos(b), store, 100) == 0, "the other Generator of the line does not look again in that tick");
        helper.runAfterDelay(1, () -> {
            block.energy().set(0);
            check(helper, MachineIO.pushEnergy(level, helper.absolutePos(b), store, 100) == 100, "in the next it is served");
            helper.succeed();
        });
    }

    /** A Stirring Tank on a dry line asks again a hopper's beat later, not every tick; and is filled then. */
    private static void dryMercuryLineRests(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos stirring = new BlockPos(1, 1, 1);
        BlockPos tank = new BlockPos(3, 1, 1);
        helper.setBlock(stirring, ModBlocks.STIRRING_TANK.get());
        helper.setBlock(tank, ModBlocks.MERCURY_TANK.get());
        LiquidCauldronTests.pipe(helper, new BlockPos(2, 1, 1), ModBlocks.MERCURY_PIPE.get());
        StirringTankBlockEntity machine = helper.getBlockEntity(stirring, StirringTankBlockEntity.class);
        MercuryHandler store = (MercuryHandler) level.getBlockEntity(helper.absolutePos(tank));
        BlockPos at = helper.absolutePos(stirring);
        StirringTankBlockEntity.serverTick(level, at, helper.getBlockState(stirring), machine);
        store.fillMercury(1_000, false);
        StirringTankBlockEntity.serverTick(level, at, helper.getBlockState(stirring), machine);
        check(helper, machine.mercury() == 0, "found dry a moment ago, the line is not asked again yet: " + machine.mercury());
        helper.runAfterDelay(OutputRetry.BEAT + 2, () -> {
            check(helper, machine.mercury() > 0, "a beat later it draws");
            helper.succeed();
        });
    }

    /** Many blocks' marks changed in one tick (a blast, a piston) are one new set, sent at its end, not one for each. */
    private static void marksOfOneTick(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        LevelChunk chunk = level.getChunkAt(at);
        LongOpenHashSet before = chunk.getExistingDataOrNull(Fireproofing.COATED.get());
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.OAK_PLANKS);
        helper.setBlock(new BlockPos(1, 2, 1), Blocks.OAK_PLANKS);
        check(helper, Fireproofing.coat(level, at), "one is marked");
        LongOpenHashSet first = chunk.getExistingDataOrNull(Fireproofing.COATED.get());
        check(helper, first != before, "the set from before is left as it was");
        Fireproofing.coat(level, at.above());
        check(helper, chunk.getExistingDataOrNull(Fireproofing.COATED.get()) == first, "the tick's second goes into the same set");
        check(helper, Fireproofing.isCoated(level, at) && Fireproofing.isCoated(level, at.above()), "and both are marked");
        helper.runAfterDelay(2, () -> {
            Fireproofing.uncoat(level, at);
            check(helper, chunk.getExistingDataOrNull(Fireproofing.COATED.get()) != first, "a later tick makes its own");
            check(helper, !Fireproofing.isCoated(level, at) && Fireproofing.isCoated(level, at.above()), "without the one taken off");
            helper.succeed();
        });
    }

    /** Which leaves a felled crown keeps, found for all at once: the same as looked for a leaf at a time, by far fewer reads. */
    private static void crownReadOnce(GameTestHelper helper) {
        Random random = new Random(12);
        BlockState leaf = Blocks.OAK_LEAVES.defaultBlockState();
        for (int round = 0; round < 40; round++) {
            Map<BlockPos, BlockState> crown = new HashMap<>();
            for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 8, 8, 8)) {
                int roll = random.nextInt(1_000);
                crown.put(pos.immutable(), roll < 4 ? Blocks.OAK_LOG.defaultBlockState() : roll < 550 ? leaf : Blocks.AIR.defaultBlockState());
            }
            List<BlockPos> leaves = crown.entrySet().stream().filter(e -> e.getValue() == leaf).map(Map.Entry::getKey).toList();
            int[] reads = new int[1];
            Function<BlockPos, BlockState> at = pos -> {
                reads[0]++;
                return crown.getOrDefault(pos, Blocks.AIR.defaultBlockState());
            };
            Set<BlockPos> stay = FastLeafDecay.anchored(at, leaves);
            int together = reads[0];
            Set<BlockPos> one = new HashSet<>();
            for (BlockPos pos : leaves) {
                if (!FastLeafDecay.anchored(at, List.of(pos)).isEmpty()) {
                    one.add(pos);
                }
            }
            check(helper, stay.equals(one), "round " + round + ": " + stay.size() + " stay, one at a time " + one.size());
            Set<BlockPos> walked = new HashSet<>();
            for (BlockPos pos : leaves) {
                if (stepsToLog(crown, leaf, pos) <= 6) {
                    walked.add(pos);
                }
            }
            check(helper, stay.equals(walked), "round " + round + ": as vanilla counts, " + walked.size());
            check(helper, together <= 7 * leaves.size(), "each place read once: " + together + " reads for " + leaves.size() + " leaves");
        }
        helper.succeed();
    }

    /** How many steps {@code from} is from a log, through leaves; 7 for more than six (counted out plainly, for the test above). */
    private static int stepsToLog(Map<BlockPos, BlockState> crown, BlockState leaf, BlockPos from) {
        Set<BlockPos> reached = new HashSet<>(Set.of(from));
        for (int step = 1; step <= 6; step++) {
            Set<BlockPos> next = new HashSet<>(reached);
            for (BlockPos pos : reached) {
                for (Direction dir : Direction.values()) {
                    BlockState state = crown.getOrDefault(pos.relative(dir), Blocks.AIR.defaultBlockState());
                    if (state.is(Blocks.OAK_LOG)) {
                        return step;
                    }
                    if (state == leaf) {
                        next.add(pos.relative(dir));
                    }
                }
            }
            reached = next;
        }
        return 7;
    }

    /** What a Standing Mirror's picture is drawn with: whatever lies on a line from the eye reflected through the pane, no more. */
    private static void mirrorWindow(GameTestHelper helper) {
        Random random = new Random(7);
        BlockPos lower = new BlockPos(100, 64, -40);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            Vec3 centre = MirrorSight.glassCentre(lower, facing);
            Vec3 out = Vec3.atLowerCornerOf(facing.getUnitVec3i());
            Vec3 across = new Vec3(-out.z, 0, out.x);
            check(helper, MirrorSight.window(lower, facing, centre.add(out)) == null, "an eye before the glass, not reflected, has none");
            for (int i = 0; i < 500; i++) {
                Vec3 eye = centre.subtract(out.scale(0.3 + 8 * random.nextDouble())).add(across.scale(8 * random.nextDouble() - 4))
                        .add(0, 3 * random.nextDouble() - 1.5, 0);
                MirrorSight.Window window = MirrorSight.window(lower, facing, eye);
                Vec3 pane = centre.add(across.scale(0.9 * random.nextDouble() - 0.45)).add(0, 1.9 * random.nextDouble() - 0.95, 0);
                Vec3 seen = eye.add(pane.subtract(eye).scale(1 + 6 * random.nextDouble()));
                check(helper, window.shows(new AABB(seen, seen).inflate(0.01)), "on a line through the pane it is shown: " + seen + " from " + eye);
            }
            Vec3 eye = centre.subtract(out.scale(3));
            MirrorSight.Window window = MirrorSight.window(lower, facing, eye);
            check(helper, window.shows(AABB.ofSize(centre.add(out.scale(5)), 1, 1, 1)), "five blocks out, straight on, it is shown");
            check(helper, !window.shows(AABB.ofSize(centre.add(out.scale(5)).add(across.scale(10)), 1, 1, 1)), "ten to the side it is not");
            check(helper, !window.shows(AABB.ofSize(centre.add(out.scale(5)).add(0, 12, 0), 1, 1, 1)), "nor twelve up");
        }
        helper.succeed();
    }

    /** A photo's file cut short (a world copied or synced in part): the photo is gone, and what asks for it goes on. */
    private static void photoCutShort(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        byte[] pixels = new byte[Photo.BYTES];
        new Random(1).nextBytes(pixels); // (one plain colour packs so small that half the file reads whole)
        Photo photo = new Photo(pixels, "test", UUID.randomUUID(), 0, false);
        List<Path> made = new ArrayList<>();
        String thrown = null;
        try {
            Path whole = Photos.file(server, Photos.add(server, photo));
            made.add(whole);
            byte[] bytes = Files.readAllBytes(whole);
            int cut = Photos.nextNumber(server);
            Path half = Photos.file(server, cut);
            made.add(half);
            Files.write(half, Arrays.copyOf(bytes, bytes.length / 2));
            made.add(Photos.file(server, Photos.add(server, photo))); // passes over the number: given out, never read
            check(helper, Photos.nextNumber(server) == cut + 2, "the number of the one cut short is given out");
            try {
                check(helper, Photos.get(server, cut) == null, "none is made of half a file");
            } catch (ReportedException e) {
                thrown = e.getClass().getSimpleName();
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } finally {
            for (Path file : made) {
                try {
                    Files.deleteIfExists(file);
                } catch (IOException ignored) {
                    // a test world's
                }
            }
        }
        check(helper, thrown == null, "it counts as gone, and nothing is thrown: " + thrown);
        helper.succeed();
    }

    /** A biome vanilla has not got, set in the If by an operator or another mod: what spawns there is asked, and answered. */
    private static void ifBearsAnotherBiome(GameTestHelper helper) {
        ServerLevel level = R7TravelIfTests.rolled(helper.getLevel().getServer());
        BlockPos at = new BlockPos(8, 64, 8);
        level.getChunkAt(at);
        Holder<Biome> was = level.getBiome(at);
        BlockPos from = at.offset(-4, -4, -4);
        BlockPos to = at.offset(4, 4, 4);
        String thrown = null;
        check(helper, FillBiomeCommand.fill(level, from, to, Holder.direct(was.value())).left().isPresent(), "the biome is changed");
        try {
            level.getChunkSource().getGenerator().getMobsAt(level, level.structureManager(), MobCategory.MONSTER, at);
        } catch (RuntimeException e) {
            thrown = e.toString();
        } finally {
            FillBiomeCommand.fill(level, from, to, was); // in the same tick: nothing saved or sent
        }
        check(helper, thrown == null, "what spawns there is told: " + thrown);
        helper.succeed();
    }

    /** A data pack's Retort entry that gives off "nothing": refused as the pack loads, not met when the batch ends. */
    private static void retortLiquidNeverEmpty(GameTestHelper helper) {
        var codec = MercuryRecipes.Liquid.CODEC;
        check(helper, codec.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"id\":\"minecraft:water\",\"amount\":250}")).isSuccess(),
                "water is taken (the control)");
        check(helper, codec.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"id\":\"minecraft:empty\",\"amount\":250}")).isError(),
                "an empty liquid is refused");
        helper.succeed();
    }

    /** A Wind Charge, or a creeper with mobGriefing off, breaks no block: nor a flower cut from (TNT does: the control). */
    private static void windLeavesACutFlower(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos foot = new BlockPos(2, 2, 2);
        helper.setBlock(foot.below(), Blocks.GRASS_BLOCK);
        BlockState bush = Blocks.ROSE_BUSH.defaultBlockState();
        helper.setBlock(foot, bush);
        helper.setBlock(foot.above(), bush.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
        check(helper, CutFlowers.cut(level, helper.absolutePos(foot), null, Direction.UP), "a rose is cut from it");
        Vec3 beside = Vec3.atCenterOf(helper.absolutePos(foot.east()));
        for (Level.ExplosionInteraction kind : List.of(Level.ExplosionInteraction.NONE, Level.ExplosionInteraction.TRIGGER)) {
            level.explode(null, beside.x, beside.y, beside.z, 2.0F, kind);
            check(helper, helper.getBlockState(foot).is(Blocks.ROSE_BUSH) && helper.getBlockState(foot.above()).is(Blocks.ROSE_BUSH),
                    "a blast that breaks no blocks (" + kind + ") leaves it standing: " + helper.getBlockState(foot));
        }
        level.explode(null, beside.x, beside.y, beside.z, 2.0F, Level.ExplosionInteraction.TNT);
        check(helper, helper.getBlockState(foot).isAir(), "TNT takes it");
        helper.succeed();
    }

    /** What every hopper asks, a mod's own hopper too (Lithium's goes round the hopper's own method): never the chest, nor a slot. */
    private static void tiedCartFoundByNoHopper(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var cart = ChestVehicleTests.vehicle(helper, EntityTypes.CHEST_MINECART, new BlockPos(2, 2, 2));
        Vec3 at = cart.getBoundingBox().getCenter();
        check(helper, VanillaInventoryCodeHooks.getEntityContainerOrHandler(level, at.x, at.y, at.z, Direction.DOWN).container() == cart,
                "one not tied is found (the control)");
        ChestVehicles.tie(level, cart, null);
        var found = VanillaInventoryCodeHooks.getEntityContainerOrHandler(level, at.x, at.y, at.z, Direction.DOWN);
        cart.discard();
        check(helper, found.container() == null && (found.itemHandler() == null || found.itemHandler().size() == 0),
                "tied up, its chest is found by nothing: " + found);
        helper.succeed();
    }

    /** A data pack or another mod that already gives a spawner to Silk Touch: ours remembers its mob in that one. */
    private static void spawnerNotDoubled(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var spawner = StorageTests.placeSpawner(helper, EntityTypes.ZOMBIE);
        Vec3 at = Vec3.atCenterOf(spawner.getBlockPos());
        List<ItemEntity> drops = new ArrayList<>(List.of(new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.SPAWNER))));
        NeoForge.EVENT_BUS.post(new BlockDropsEvent(level, spawner.getBlockPos(), spawner.getBlockState(), spawner, drops, null,
                StorageTests.silkTouched(helper, ModItems.DIAMOND_HAMMER.get())));
        int spawners = drops.stream().filter(drop -> drop.getItem().is(Items.SPAWNER)).mapToInt(drop -> drop.getItem().getCount()).sum();
        check(helper, spawners == 1, "one spawner broken gives one: " + spawners);
        check(helper, drops.getFirst().getItem().get(ModDataComponents.SPAWNER_ENTITY.get()) == EntityTypes.ZOMBIE, "and it remembers the zombie");
        helper.succeed();
    }

    /**
     * A Retort entry that names a tag is sent as the tag's items: a /reload sends the data maps before the new tags, and a
     * client that meets a tag it does not know is thrown out ("Missing tag").
     */
    private static void reagentsSentAsItems(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        var logs = access.lookupOrThrow(Registries.ITEM).getOrThrow(ItemTags.LOGS);
        var entry = new MercuryRecipes.Retorting(0, Items.CHARCOAL.builtInRegistryHolder(), 1, Optional.empty(), List.of(logs), 0.0F, Optional.empty());
        String sent = MercuryRecipes.RETORTING.networkCodec().encodeStart(access.createSerializationContext(JsonOps.INSTANCE), entry)
                .getOrThrow().toString();
        check(helper, !sent.contains("#"), "no tag goes over the network: " + sent);
        check(helper, sent.contains("minecraft:oak_log"), "its items do: " + sent);
        helper.succeed();
    }

    /** A Stirring Tank with oil going in and biodiesel done: the tap gives the biodiesel, not nothing for the oil's sake. */
    private static void tapPoursWhatIsGiven(GameTestHelper helper) {
        BlockPos mixed = new BlockPos(1, 3, 3);
        BlockPos alone = new BlockPos(4, 3, 3);
        for (BlockPos at : List.of(mixed, alone)) {
            helper.setBlock(at, ModBlocks.STIRRING_TANK.get());
            helper.setBlock(at.north().below(), ModBlocks.COPPER_TANK.get());
            helper.setBlock(at.north(), ModCooking.KITCHEN_TAP.get().defaultBlockState().setValue(KitchenTapBlock.FACING, Direction.NORTH)
                    .setValue(KitchenTapBlock.OPEN, true));
            var tank = helper.getBlockEntity(at, StirringTankBlockEntity.class);
            ((FluidStacksResourceHandler) tank.gaugeTank(1)).set(0, FluidResource.of(OilFluids.BIODIESEL.get()), 1_000);
            if (at == mixed) {
                check(helper, Move.insert(tank.fluidHandler(), FluidResource.of(OilFluids.SOURCE.get()), 500) == 500, "oil goes in");
            }
        }
        helper.runAfterDelay(100, () -> {
            long control = held(helper, alone.north().below());
            check(helper, control > 0, "with nothing but biodiesel in it, it pours (the control)");
            long poured = held(helper, mixed.north().below());
            check(helper, poured == control, "with oil in it as well, it pours as much: " + poured + " of " + control);
            helper.succeed();
        });
    }

    private static long held(GameTestHelper helper, BlockPos tank) {
        var handler = helper.getLevel().getCapability(Capabilities.Fluid.BLOCK, helper.absolutePos(tank), Direction.UP);
        long amount = 0;
        for (int i = 0; handler != null && i < handler.size(); i++) {
            amount += handler.getAmountAsLong(i);
        }
        return amount;
    }

    /** A farmer reaps a ripe crop from any soil, and sows again only where this tag (or farmland) says he may. */
    private static void farmersSowNourishedSoil(GameTestHelper helper) {
        check(helper, ModBlocks.FERTILE_SOIL.get().defaultBlockState().is(Tags.Blocks.VILLAGER_FARMLANDS), "a farmer sows it as he reaps it");
        helper.succeed();
    }

    /** docs/compat.md: vanilla's copper ingot, glass, string, barrel or dye is asked for by its common tag. */
    private static void recipesTakeCommonTags(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        int read = 0;
        for (var recipe : helper.getLevel().getServer().getRecipeManager().getRecipes()) {
            Identifier id = recipe.id().identifier();
            if (!id.getNamespace().equals("nookworks") || id.getPath().equals("iron_storage_barrel_from_upgrade")) {
                continue; // (the upgrade keeps what the very barrel holds: vanilla's alone)
            }
            for (var ingredient : recipe.value().placementInfo().ingredients()) {
                read++;
                if (ingredient.isCustom() || ingredient.getValues().unwrapKey().isPresent()) {
                    continue;
                }
                ingredient.items().map(item -> item.unwrapKey().orElseThrow().identifier())
                        .filter(item -> item.getNamespace().equals("minecraft") && (item.getPath().endsWith("_dye")
                                || Set.of("copper_ingot", "glass", "string", "barrel").contains(item.getPath())))
                        .forEach(item -> wrong.add(id.getPath() + " " + item.getPath()));
            }
        }
        check(helper, read > 500, "our recipes were read: " + read);
        check(helper, wrong.isEmpty(), wrong.size() + " ingredient(s) of vanilla's alone: " + wrong);
        helper.succeed();
    }

    /** A store of more slots than are asked, the first of them kept for other items: not one that never takes this. */
    private static void sorterAsksALongStore(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(2, 2, 2));
        var store = new ItemStacksResourceHandler(100) {
            @Override
            public boolean isValid(int index, ItemResource resource) {
                return index == 99;
            }
        };
        var none = new ItemStacksResourceHandler(100) {
            @Override
            public boolean isValid(int index, ItemResource resource) {
                return false;
            }
        };
        ItemStack iron = new ItemStack(Items.IRON_INGOT);
        check(helper, SorterBlockEntity.refuses(helper.getLevel(), at, Direction.EAST, iron, none), "one that takes it nowhere refuses it (the control)");
        check(helper, !SorterBlockEntity.refuses(helper.getLevel(), at, Direction.EAST, iron, store), "one that takes it in its hundredth slot does not");
        helper.succeed();
    }

    /** Heard whichever way its hearer looks: a client may not tick what is not on its screen (Entity Culling does not). */
    private static void hungChimeRungByTheServer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos end = new BlockPos(2, 4, 2);
        helper.setBlock(end.above(), Blocks.STONE);
        helper.setBlock(end, ModBlocks.THIN_ROPE.get());
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 1, 4))));
        var chime = HungItemEntity.underRope(level, helper.absolutePos(end), new ItemStack(ModRope.WIND_CHIME.get()), 0.0F);
        level.addFreshEntity(chime);
        BlockTests.chimesHeard(player);
        for (int tick = 0; tick < 24_000; tick++) { // twenty times its mean under a roof
            chime.tick();
        }
        check(helper, !chime.isRemoved(), "it hangs there still");
        int heard = BlockTests.chimesHeard(player);
        chime.discard();
        check(helper, heard > 0, "in a day's ticks it is heard: " + heard);
        helper.succeed();
    }

    /** A claim mod that listens as most do (no priority named), after us: a painting's frame stays on for a stranger. */
    private static void paintingFrameWaits(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos wall = new BlockPos(2, 3, 3);
        helper.setBlock(wall, Blocks.STONE);
        var kebab = level.registryAccess().lookupOrThrow(Registries.PAINTING_VARIANT).getOrThrow(PaintingVariants.KEBAB);
        var painting = new Painting(level, helper.absolutePos(wall.north()), Direction.NORTH, kebab);
        level.addFreshEntity(painting);
        PaintingFrames.setFrame(painting, new ItemStack(Items.ITEM_FRAME));
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        player.setShiftKeyDown(true);
        Consumer<PlayerInteractEvent.EntityInteract> claim = event -> {
            if (event.getEntity() == player) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(claim);
        try {
            player.interactOn(painting, InteractionHand.MAIN_HAND, Vec3.ZERO);
        } finally {
            NeoForge.EVENT_BUS.unregister(claim);
        }
        check(helper, PaintingFrames.frame(painting).is(Items.ITEM_FRAME), "the claim said no, and the frame stays on");
        player.interactOn(painting, InteractionHand.MAIN_HAND, Vec3.ZERO);
        check(helper, PaintingFrames.frame(painting).isEmpty(), "with no claim it comes off (the control)");
        painting.discard();
        helper.succeed();
    }

    /** Right-clicks the middle of {@code face} of {@code pos} with {@code stack} in the main hand. */
    private static InteractionResult press(GameTestHelper helper, ServerPlayer player, ItemStack stack, BlockPos pos, Direction face) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos at = helper.absolutePos(pos);
        return player.gameMode.useItemOn(player, helper.getLevel(), stack, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at).relative(face, 0.5), face, at, false));
    }

    /** What is taken off with an empty hand goes elsewhere than into that hand, so the next click takes the next. */
    private static void takenOffTheHand(GameTestHelper helper) {
        ServerPlayer player = PlayTests.survivor(helper, new Vec3(2.5, 2, 4.5));
        BlockPos grillAt = new BlockPos(1, 2, 1);
        BlockPos tubAt = new BlockPos(4, 2, 1);
        for (BlockPos at : List.of(grillAt, tubAt)) {
            helper.setBlock(at.below(), Blocks.STONE);
        }
        helper.setBlock(grillAt, ModCooking.GRILL.get());
        helper.setBlock(tubAt, ModCooking.NUKADOKO.get());
        var grill = helper.getBlockEntity(grillAt, GrillBlockEntity.class);
        var tub = helper.getBlockEntity(tubAt, NukadokoBlockEntity.class);
        grill.items().set(0, new ItemStack(Items.COOKED_BEEF));
        grill.items().set(1, new ItemStack(Items.COOKED_BEEF));
        tub.items().set(0, new ItemStack(Items.CARROT));
        List<String> inHand = new ArrayList<>();
        for (BlockPos at : List.of(grillAt, tubAt)) {
            player.getInventory().clearContent();
            player.getInventory().setSelectedSlot(0);
            player.setShiftKeyDown(at == tubAt); // sneaking, the tub gives what is not done too
            press(helper, player, ItemStack.EMPTY, at, Direction.UP);
            int got = player.getInventory().countItem(Items.COOKED_BEEF) + player.getInventory().countItem(Items.CARROT);
            check(helper, got == 1, "one comes off " + helper.getBlockState(at) + ": " + got);
            if (!player.getMainHandItem().isEmpty()) {
                inHand.add(helper.getBlockState(at).getBlock().getName().getString() + ": " + player.getMainHandItem());
            }
        }
        check(helper, inHand.isEmpty(), "and not into the clicking hand: " + inHand);
        helper.succeed();
    }

    /** Held on as the last piece of rope is let down: the same press does not pull it up again. A new one does. */
    private static void heldPressPullsNoRopeUp(GameTestHelper helper) {
        ServerPlayer player = PlayTests.survivor(helper, new Vec3(2.5, 2, 4.5));
        BlockPos top = new BlockPos(2, 4, 2);
        helper.setBlock(top.above(), Blocks.STONE);
        helper.setBlock(top, ModBlocks.ROPE.get());
        press(helper, player, new ItemStack(ModItems.ROPE.get()), top, Direction.NORTH);
        check(helper, helper.getBlockState(top.below()).is(ModBlocks.ROPE.get()), "the last piece is let down");
        helper.runAfterDelay(4, () -> {
            press(helper, player, ItemStack.EMPTY, top, Direction.NORTH);
            check(helper, helper.getBlockState(top.below()).is(ModBlocks.ROPE.get()), "held on, it stays down");
            helper.runAfterDelay(12, () -> {
                press(helper, player, ItemStack.EMPTY, top, Direction.NORTH);
                check(helper, helper.getBlockState(top.below()).isAir(), "a new press pulls it up (the control)");
                helper.succeed();
            });
        });
    }

    /** Held on as the last Rope ties a chest up: the same press does not untie it. A new one does. */
    private static void heldPressUntiesNoLoad(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = PlayTests.survivor(helper, new Vec3(2.5, 2, 4.5));
        BlockPos chest = new BlockPos(2, 2, 2);
        helper.setBlock(chest.below(), Blocks.STONE);
        helper.setBlock(chest, Blocks.CHEST);
        player.setShiftKeyDown(true);
        press(helper, player, new ItemStack(ModItems.ROPE.get()), chest, Direction.UP);
        AABB here = helper.getBounds();
        List<TiedLoadEntity> loads = level.getEntitiesOfClass(TiedLoadEntity.class, here);
        check(helper, loads.size() == 1 && player.getMainHandItem().isEmpty(), "the chest is tied with the last Rope: " + loads.size());
        TiedLoadEntity load = loads.getFirst();
        helper.runAfterDelay(4, () -> {
            player.interactOn(load, InteractionHand.MAIN_HAND, Vec3.ZERO);
            check(helper, !load.isRemoved(), "held on, it stays tied");
            helper.runAfterDelay(12, () -> {
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                player.interactOn(load, InteractionHand.MAIN_HAND, Vec3.ZERO);
                check(helper, load.isRemoved() && helper.getBlockState(chest).is(Blocks.CHEST), "a new press unties it (the control)");
                helper.runAfterDelay(4, () -> {
                    press(helper, player, ItemStack.EMPTY, chest, Direction.UP);
                    check(helper, player.containerMenu == player.inventoryMenu, "held on, the chest set down is not opened");
                    helper.runAfterDelay(12, () -> {
                        press(helper, player, ItemStack.EMPTY, chest, Direction.UP);
                        check(helper, player.containerMenu != player.inventoryMenu, "a new press opens it (the control)");
                        player.closeContainer();
                        helper.succeed();
                    });
                });
            });
        });
    }

    /** "Sneak and use a wheel with an empty hand to take its belts off": with a shield in the other hand too. */
    private static void beltsOffWithAShield(GameTestHelper helper) {
        List<Boolean> off = new ArrayList<>();
        for (boolean shield : new boolean[] {false, true}) {
            BlockPos one = new BlockPos(1, 2, shield ? 5 : 1);
            List<DriveWheelBlockEntity> wheels = new ArrayList<>();
            for (BlockPos at : List.of(one, one.east(4))) {
                helper.setBlock(at, ModOil.DRIVE_WHEEL.get().defaultBlockState().setValue(DriveWheelBlock.FACING, Direction.NORTH));
                wheels.add(helper.getBlockEntity(at, DriveWheelBlockEntity.class));
            }
            Component why = Belts.tie(helper.getLevel(), wheels.get(0), wheels.get(1), BeltKind.ROPE, null, new ItemStack(ModItems.ROPE.get()));
            check(helper, why == null && !wheels.get(0).belts().isEmpty(), "a belt between the two: " + why);
            ServerPlayer player = PlayTests.survivor(helper, new Vec3(3.5, 2, 3.5));
            player.setItemInHand(InteractionHand.OFF_HAND, shield ? new ItemStack(Items.SHIELD) : ItemStack.EMPTY);
            player.setShiftKeyDown(true);
            press(helper, player, ItemStack.EMPTY, one, Direction.NORTH);
            off.add(wheels.get(0).belts().isEmpty());
        }
        check(helper, off.get(0), "with both hands empty it comes off (the control)");
        check(helper, off.get(1), "and with a shield in the other");
        helper.succeed();
    }

    /** On a page that does not show the label's sample, a double-click gathers from the slots it shows alone. */
    private static void sampleStaysOnADoubleClick(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 2, 1);
        helper.setBlock(pos, ModBlocks.PRINTING_PRESS.get());
        var press = helper.getBlockEntity(pos, PrintingPressBlockEntity.class);
        press.setItem(PrintingPressBlockEntity.SAMPLE, new ItemStack(Items.DIAMOND));
        ServerPlayer player = PlayTests.survivor(helper, new Vec3(2.5, 2, 4.5));
        player.getInventory().setItem(10, new ItemStack(Items.DIAMOND, 5));
        var menu = press.createMenu(1, player.getInventory(), player);
        menu.setCarried(new ItemStack(Items.DIAMOND));
        menu.clicked(PrintingPressBlockEntity.SLOTS, 0, ContainerInput.PICKUP_ALL, player);
        int carried = menu.getCarried().getCount();
        check(helper, carried >= 6, "the double-click gathers the inventory's (the control): " + carried);
        check(helper, press.getItem(PrintingPressBlockEntity.SAMPLE).is(Items.DIAMOND), "the sample stays: " + carried + " in hand");
        helper.succeed();
    }

    /** With a hopper feeding a Generator from above, the emptied bottles go where that hopper does not take them. */
    private static void emptiesMissTheHopper(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = new BlockPos(2, 2, 2);
        helper.setBlock(at.below(), Blocks.STONE);
        helper.setBlock(at, ModBlocks.GENERATOR.get());
        helper.setBlock(at.above(), Blocks.HOPPER);
        var generator = helper.getBlockEntity(at, GeneratorBlockEntity.class);
        for (int i = 0; i < 20; i++) {
            BlockTests.callPrivate(generator, "putAside", new Class<?>[] {ServerLevel.class, ItemStack.class}, level, new ItemStack(Items.GLASS_BOTTLE));
        }
        helper.runAfterDelay(30, () -> {
            int taken = helper.getBlockEntity(at.above(), HopperBlockEntity.class).countItem(Items.GLASS_BOTTLE);
            int lying = helper.getEntities(EntityTypes.ITEM, at, 4).stream().filter(e -> e.getItem().is(Items.GLASS_BOTTLE))
                    .mapToInt(e -> e.getItem().getCount()).sum();
            check(helper, taken + lying == 20, "all twenty are somewhere: " + taken + " + " + lying);
            check(helper, taken == 0, "none in the hopper that feeds it: " + taken);
            helper.succeed();
        });
    }

    /** 26.3's dyed wool stairs and slabs wash white as the wool does. */
    private static void soapWashesWoolStairs(GameTestHelper helper) {
        check(helper, SoapItem.washed(Blocks.WOOL.pick(DyeColor.RED)) == Blocks.WOOL.pick(DyeColor.WHITE), "wool does (the control)");
        check(helper, SoapItem.washed(Blocks.WOOL_STAIRS.pick(DyeColor.RED)) == Blocks.WOOL_STAIRS.pick(DyeColor.WHITE), "its stairs");
        check(helper, SoapItem.washed(Blocks.WOOL_SLAB.pick(DyeColor.RED)) == Blocks.WOOL_SLAB.pick(DyeColor.WHITE), "and its slabs");
        helper.succeed();
    }

    /** The first bottle of a set was another mod's, and that mod is gone: the others close up, none out of reach. */
    private static void bottlesCloseUp(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos table = new BlockPos(2, 1, 2);
        helper.setBlock(table, Blocks.STONE);
        ServerPlayer player = PlayTests.survivor(helper, new Vec3(2.5, 2, 4.5));
        player.setShiftKeyDown(true);
        for (int i = 0; i < 3; i++) {
            press(helper, player, new ItemStack(Items.HONEY_BOTTLE), table, Direction.UP);
        }
        var set = helper.getBlockEntity(table.above(), PlacedBottlesBlockEntity.class);
        check(helper, set.count() == 3, "three bottles set down: " + set.count());
        CompoundTag tag = set.saveWithFullMetadata(level.registryAccess());
        tag.getListOrEmpty("Items").getCompoundOrEmpty(0).putString("id", "gone:bottle");
        var again = (PlacedBottlesBlockEntity) BlockEntity.loadStatic(set.getBlockPos(), set.getBlockState(), tag, level.registryAccess());
        check(helper, again != null && again.count() == 2, "with the first one's mod gone, two: " + (again == null ? tag : again.count()));
        helper.succeed();
    }

    /** A row with no room left says so, and that is all the click does: a written book held to it is not opened. */
    private static void fullBookendSpendsTheClick(GameTestHelper helper) {
        BlockPos at = new BlockPos(2, 2, 2);
        for (int x = 0; x <= 4; x++) {
            helper.setBlock(new BlockPos(x, 1, 2), Blocks.STONE);
            helper.setBlock(new BlockPos(x, 2, 2), x == 2 ? Blocks.AIR : Blocks.STONE); // a wall at each end
        }
        helper.setBlock(at, ModBlocks.BOOKEND.get().defaultBlockState().setValue(BookendBlock.FACING, Direction.SOUTH));
        ServerPlayer player = PlayTests.survivor(helper, new Vec3(2.5, 2, 4.5));
        for (int i = 0; i < BookendBlock.MAX; i++) {
            press(helper, player, new ItemStack(Items.BOOK), at, Direction.SOUTH);
        }
        check(helper, helper.getBlockEntity(at, BookendBlockEntity.class).count() == BookendBlock.MAX, "the row is full");
        InteractionResult result = press(helper, player, new ItemStack(Items.WRITTEN_BOOK), at, Direction.SOUTH);
        check(helper, result.consumesAction() && player.getMainHandItem().is(Items.WRITTEN_BOOK), "the click is spent: " + result);
        helper.succeed();
    }

    /** A slab clicked onto the block beside a half goes into that half, turned (docs/decisions/machines.md) as plain. */
    private static void slabFillsATurnedHalf(GameTestHelper helper) {
        List<String> now = new ArrayList<>();
        ServerPlayer player = PlayTests.survivor(helper, new Vec3(0.5, 2, 3.5));
        for (Block half : List.of(Blocks.OAK_SLAB, TurnedPlanks.SLABS.get("oak").get())) {
            BlockPos at = new BlockPos(2, 1, half == Blocks.OAK_SLAB ? 1 : 5);
            helper.setBlock(at, half);
            helper.setBlock(at.east(), Blocks.STONE);
            ItemStack slabs = new ItemStack(Items.OAK_SLAB, 2);
            player.setItemInHand(InteractionHand.MAIN_HAND, slabs);
            BlockPos wall = helper.absolutePos(at.east());
            player.gameMode.useItemOn(player, helper.getLevel(), slabs, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atLowerCornerOf(wall).add(0.0, 0.75, 0.5), Direction.WEST, wall, false));
            now.add(helper.getBlockState(at).getOptionalValue(BlockStateProperties.SLAB_TYPE).map(Object::toString).orElse("none"));
        }
        check(helper, now.get(0).equals("double"), "a plain half becomes a double (the control): " + now);
        check(helper, now.get(1).equals("double"), "and a turned one: " + now);
        helper.succeed();
    }

    /** A season or greenhouse mod that says no to growing says no to a Hanging Planter's strands as well. */
    private static void strandsAskTheGrowthEvent(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos planter = new BlockPos(2, 6, 2);
        helper.setBlock(planter.above(), Blocks.OAK_PLANKS);
        helper.setBlock(planter, GlazedPots.HANGING_GREEN.get());
        BlockPos at = helper.absolutePos(planter);
        AABB here = helper.getBounds();
        Consumer<CropGrowEvent.Pre> no = event -> {
            if (here.contains(Vec3.atCenterOf(event.getPos()))) {
                event.setResult(CropGrowEvent.Pre.Result.DO_NOT_GROW);
            }
        };
        NeoForge.EVENT_BUS.addListener(CropGrowEvent.Pre.class, no);
        boolean grew;
        try {
            for (int tick = 0; tick < 2_000; tick++) {
                level.getBlockState(at).randomTick(level, at, level.getRandom());
            }
            grew = !helper.getBlockState(planter.below()).isAir();
        } finally {
            NeoForge.EVENT_BUS.unregister(no);
        }
        for (int tick = 0; tick < 2_000; tick++) {
            level.getBlockState(at).randomTick(level, at, level.getRandom());
        }
        check(helper, !helper.getBlockState(planter.below()).isAir(), "with nobody saying no it grows (the control)");
        check(helper, !grew, "told not to, it does not");
        helper.succeed();
    }

    /** A Kitchen Tap turned by hand is heard by a sculk sensor, as a Valve is. */
    private static void tapTurnedIsHeard(GameTestHelper helper) {
        BlockPos tap = new BlockPos(1, 2, 1);
        BlockPos sensor = new BlockPos(4, 2, 1);
        helper.setBlock(tap.south(), ModBlocks.COPPER_TANK.get());
        helper.setBlock(sensor.below(), Blocks.STONE);
        helper.setBlock(tap, ModCooking.KITCHEN_TAP.get().defaultBlockState().setValue(KitchenTapBlock.FACING, Direction.NORTH)
                .setValue(KitchenTapBlock.OPEN, false));
        helper.setBlock(sensor, Blocks.SCULK_SENSOR);
        helper.setBlock(new BlockPos(1, 1, 5), Blocks.STONE);
        ServerPlayer player = PlayTests.survivor(helper, new Vec3(1.5, 2, 5.5));
        helper.runAfterDelay(40, () -> {
            check(helper, SculkSensorBlock.getPhase(helper.getBlockState(sensor)) == SculkSensorPhase.INACTIVE, "the sensor is quiet before");
            press(helper, player, ItemStack.EMPTY, tap, Direction.NORTH);
            check(helper, helper.getBlockState(tap).getValue(KitchenTapBlock.OPEN), "the tap is turned on");
            helper.succeedWhen(() -> check(helper, SculkSensorBlock.getPhase(helper.getBlockState(sensor)) == SculkSensorPhase.ACTIVE,
                    "the sensor heard it"));
        });
    }

    /**
     * An empty Copper Pipe beside a machine that takes nothing asked it for every liquid there is, every tick (Nook Cask
     * &amp; Cup's session counted 24 transactions a tick). Its "no" stands for a hopper's beat; once it takes one, that is
     * the first asked about.
     */
    private static void pipeAsksOnceABeat(GameTestHelper helper) {
        BlockPos at = new BlockPos(2, 2, 2);
        LiquidCauldronTests.pipe(helper, at, ModBlocks.COPPER_PIPE.get());
        FluidPipeBlockEntity pipe = helper.getBlockEntity(at, FluidPipeBlockEntity.class);
        int[] asked = {0};
        boolean[] open = {false};
        var neighbour = new net.neoforged.neoforge.transfer.fluid.FluidStacksResourceHandler(1, 1_000) {
            @Override
            public int insert(int slot, FluidResource resource, int amount, net.neoforged.neoforge.transfer.transaction.TransactionContext tx) {
                asked[0]++;
                return open[0] ? super.insert(slot, resource, amount, tx) : 0;
            }
        };
        Class<?>[] types = {ServerLevel.class, Direction.class, net.neoforged.neoforge.transfer.ResourceHandler.class};
        java.util.function.BooleanSupplier takes = () -> (boolean) BlockTests.callPrivate(pipe, "takes", types, helper.getLevel(), Direction.EAST, neighbour);
        check(helper, !takes.getAsBoolean() && asked[0] > 1, "asked for each of them once: " + asked[0]);
        int all = asked[0];
        for (int i = 0; i < 5; i++) {
            check(helper, !takes.getAsBoolean(), "still no");
        }
        check(helper, asked[0] == all, "not asked again at once: " + asked[0] + " for " + all);
        helper.runAfterDelay(9, () -> {
            open[0] = true;
            check(helper, takes.getAsBoolean(), "asked again a beat later, it takes one (the control)");
            asked[0] = 0;
            check(helper, takes.getAsBoolean() && asked[0] == 1, "and is asked about that one first: " + asked[0]);
            helper.succeed();
        });
    }

    /** A named lodestone tied up and carried off: its name goes, as one broken. */
    private static void carriedLodestoneLeavesNoName(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = new BlockPos(2, 2, 2);
        helper.setBlock(at.below(), Blocks.STONE);
        helper.setBlock(at, Blocks.LODESTONE);
        BlockPos pos = helper.absolutePos(at);
        net.minecraft.core.GlobalPos place = net.minecraft.core.GlobalPos.of(level.dimension(), pos);
        dev.nookworks.pearl.LodestoneNames.ensure(level, pos);
        check(helper, dev.nookworks.pearl.LodestoneNames.of(place).isPresent(), "it has a name");
        check(helper, dev.nookworks.carry.Carrying.take(level, pos, null).isPresent(), "it is taken");
        check(helper, dev.nookworks.pearl.LodestoneNames.of(place).isEmpty(), "and its name with it");
        helper.succeed();
    }

    /** A touchpad's swipe comes in tenths of a notch: ten of them are one step, and turning back starts again. */
    private static void wheelCountsNotches(GameTestHelper helper) {
        var wheel = new dev.nookworks.client.gui.WheelSteps();
        int steps = 0;
        for (int i = 0; i < 10; i++) {
            steps += wheel.add(0.1);
        }
        check(helper, steps == 1, "ten tenths are one: " + steps);
        check(helper, new dev.nookworks.client.gui.WheelSteps().add(1.0) == 1 && new dev.nookworks.client.gui.WheelSteps().add(-2.0) == -2,
                "an ordinary wheel's notches as they come");
        check(helper, wheel.add(0.6) == 0 && wheel.add(-0.6) == 0 && wheel.add(-0.6) == -1, "turned back, what was held is let go");
        helper.succeed();
    }

    /** The Sorters' pages told of "the row's title", which the screen has none of: a red sign stands at the row's left. */
    private static void sorterPagesNameTheSign(GameTestHelper helper) {
        for (var word : java.util.Map.of("en_us", "title", "es_es", "título", "pt_br", "título", "ru_ru", "заголов").entrySet()) {
            JsonObject lang = lang(word.getKey());
            for (String page : List.of("jei.nookworks.info.item_sorter", "jei.nookworks.info.precision_sorter")) {
                check(helper, !lang.get(page).getAsString().contains(word.getValue()), word.getKey() + " " + page + ": " + lang.get(page).getAsString());
            }
        }
        helper.succeed();
    }

    private static JsonObject lang(String name) {
        try (InputStream in = TotalReviewTests.class.getResourceAsStream("/assets/nookworks/lang/" + name + ".json")) {
            return com.google.gson.JsonParser.parseString(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** What the screen says of a Barter Terminal at work, Jade says too: how many piglins it holds, of how many. */
    private static void statusSaysHowMany(GameTestHelper helper) {
        Component line = dev.nookworks.machine.MachineStatusText.line(dev.nookworks.machine.MachineLayout.BARTER_TERMINAL,
                dev.nookworks.machine.MachineStatus.RUNNING, 0, 0, 3 | 8 << 16, () -> ItemStack.EMPTY);
        check(helper, line.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents words
                && words.getKey().endsWith("barter_terminal.running") && List.of(words.getArgs()).equals(List.of(3, 8)), "three of eight: " + line);
        helper.succeed();
    }

    /**
     * No block of ours reads out a number of four figures or more bare ("8192"): each goes through Decimals, which puts
     * the language's own mark in it. Every block entity of ours, its tanks and its power full.
     */
    private static void figuresAreGrouped(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = new BlockPos(3, 2, 3);
        BlockPos pos = helper.absolutePos(at);
        helper.setBlock(at.below(), Blocks.STONE);
        List<String> bare = new ArrayList<>();
        int read = 0;
        List<net.minecraft.world.level.material.Fluid> liquids = new ArrayList<>(List.of(net.minecraft.world.level.material.Fluids.WATER,
                net.minecraft.world.level.material.Fluids.LAVA));
        net.minecraft.core.registries.BuiltInRegistries.FLUID.stream().filter(f -> f.isSource(f.defaultFluidState())
                && net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(f).getNamespace().equals(dev.nookworks.Nookworks.MODID)).forEach(liquids::add);
        for (Block block : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
            if (!net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals(dev.nookworks.Nookworks.MODID)
                    || !(block instanceof net.minecraft.world.level.block.EntityBlock)) {
                continue;
            }
            helper.setBlock(at, Blocks.AIR);
            level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
            BlockEntity entity = level.getBlockEntity(pos);
            if (!(entity instanceof dev.nookworks.machine.Readout) && !(entity instanceof dev.nookworks.machine.MachineInfo)) {
                continue;
            }
            fill(level, pos, liquids);
            List<Component> lines = new ArrayList<>();
            if (entity instanceof dev.nookworks.machine.Readout readout) {
                readout.readout(lines::add);
                readout.jade(lines::add);
            }
            if (entity instanceof dev.nookworks.machine.MachineInfo machine) {
                lines.add(dev.nookworks.machine.MachineStatusText.line(machine));
            }
            read++;
            for (Component line : lines) {
                bare(line, found -> bare.add(block.getDescriptionId() + ": " + found + " in " + line));
            }
        }
        helper.setBlock(at, Blocks.AIR);
        check(helper, read > 15, "the blocks that say something: " + read);
        check(helper, bare.isEmpty(), "bare figures: " + bare);
        List<String> control = new ArrayList<>();
        bare(Component.translatable("nookworks.test", 8192), control::add);
        check(helper, control.size() == 1, "one would be found (the control)");
        helper.succeed();
    }

    private static void fill(ServerLevel level, BlockPos pos, List<net.minecraft.world.level.material.Fluid> liquids) {
        for (Direction side : Direction.values()) {
            var power = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.Energy.BLOCK, pos, side);
            for (int i = 0; power != null && i < 400; i++) {
                try (var tx = net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()) {
                    if (power.insert(1_000_000, tx) == 0) {
                        break;
                    }
                    tx.commit();
                }
            }
            var tank = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.Fluid.BLOCK, pos, side);
            for (var liquid : tank == null ? List.<net.minecraft.world.level.material.Fluid>of() : liquids) {
                try (var tx = net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()) {
                    tank.insert(net.neoforged.neoforge.transfer.fluid.FluidResource.of(liquid), 1_000_000, tx);
                    tx.commit();
                }
            }
        }
    }

    /** Every number of a thousand or more written bare in {@code line}, however deep. */
    private static void bare(Component line, Consumer<String> found) {
        if (line.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents words) {
            for (Object arg : words.getArgs()) {
                if (arg instanceof Component inner) {
                    bare(inner, found);
                } else if (arg instanceof Number n && Math.abs(n.doubleValue()) >= 1000) {
                    // (nookworks.decimal's own parts are what the language's mark goes between)
                    found.accept(String.valueOf(n));
                } else if (arg instanceof String s && s.matches(".*\\d{4,}.*")) {
                    found.accept(s);
                }
            }
        }
        line.getSiblings().forEach(inner -> bare(inner, found));
    }

    /** Two recipes offered, and a dye changed in the grid: the same recipes, but the pictures on the button are others. */
    private static void choiceShownAnew(GameTestHelper helper) {
        try {
            Class<?> offer = Class.forName("dev.nookworks.inventory.RecipeChoice$Offer");
            var made = offer.getDeclaredConstructors()[0];
            made.setAccessible(true);
            var says = offer.getDeclaredMethod("says", offer);
            says.setAccessible(true);
            ItemStack red = new ItemStack(Items.LEATHER_HELMET);
            red.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new net.minecraft.world.item.component.DyedItemColor(0xFF0000));
            ItemStack blue = new ItemStack(Items.LEATHER_HELMET);
            blue.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new net.minecraft.world.item.component.DyedItemColor(0x0000FF));
            Object one = made.newInstance(1, List.of(), List.of(red), 0);
            check(helper, (boolean) says.invoke(one, made.newInstance(1, List.of(), List.of(red.copy()), 0)), "the same again says nothing new");
            check(helper, !(boolean) says.invoke(one, made.newInstance(1, List.of(), List.of(blue), 0)), "in another colour it is sent again");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        helper.succeed();
    }

    /** The wheel over a Sorter's filled entry stops at the screen, where Mouse Tweaks would click it; over a Crate's things it goes on. */
    private static void wheelStopsOverAGhost(GameTestHelper helper) {
        ServerPlayer player = PlayTests.survivor(helper, new Vec3(2.5, 2, 4.5));
        var kept = new java.util.HashMap<Boolean, Boolean>();
        for (boolean ghosts : new boolean[] {true, false}) {
            BlockPos at = new BlockPos(ghosts ? 1 : 4, 2, 2);
            helper.setBlock(at, ghosts ? ModBlocks.ITEM_SORTER.get() : Blocks.CHEST);
            var provider = helper.getBlockState(at).getMenuProvider(helper.getLevel(), helper.absolutePos(at));
            var menu = provider == null && helper.getLevel().getBlockEntity(helper.absolutePos(at)) instanceof net.minecraft.world.MenuProvider own
                    ? own.createMenu(5, player.getInventory(), player) : provider.createMenu(5, player.getInventory(), player);
            var slot = menu.slots.stream().filter(net.minecraft.world.inventory.Slot::isActive)
                    .filter(s -> ghosts != s.mayPickup(player)).findFirst().orElseThrow();
            slot.set(new ItemStack(Items.DIRT));
            kept.put(ghosts, wheelKept(menu, player, slot));
        }
        check(helper, kept.get(true), "over a filter's entry it stops there");
        check(helper, !kept.get(false), "over a thing that can be taken it goes on (the control)");
        helper.succeed();
    }

    private static boolean wheelKept(net.minecraft.world.inventory.AbstractContainerMenu menu, ServerPlayer player, net.minecraft.world.inventory.Slot under) {
        return dev.nookworks.inventory.GhostSlots.keepsWheel(menu, player, slot -> slot == under);
    }

    /**
     * A press held on past the click that did something does not go on to the next: a mob let out of its bottle is not
     * caught again, the oil's last bottle does not open the Generator. A press made anew does.
     */
    private static void heldPressDoesOneThing(GameTestHelper helper) {
        ServerPlayer player = PlayTests.survivor(helper, new Vec3(2.5, 2, 5.5));
        BlockPos floor = new BlockPos(2, 1, 2);
        helper.setBlock(floor, Blocks.STONE);
        var cow = helper.spawn(EntityTypes.COW, new BlockPos(2, 2, 2));
        cow.setNoAi(true);
        cow.setHealth(1.0F);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.MOB_BOTTLE.get()));
        player.interactOn(cow, InteractionHand.MAIN_HAND, Vec3.ZERO);
        ItemStack bottle = player.getMainHandItem();
        check(helper, cow.isRemoved() && MobBottleItem.captured(bottle) != null, "the cow is in the bottle: " + bottle);
        BlockPos generator = new BlockPos(6, 2, 2);
        helper.runAfterDelay(4, () -> {
            press(helper, player, bottle, floor, Direction.UP);
            check(helper, MobBottleItem.captured(player.getMainHandItem()) != null, "held on, it stays in the bottle");
            helper.runAfterDelay(12, () -> {
                press(helper, player, player.getMainHandItem(), floor, Direction.UP);
                check(helper, MobBottleItem.captured(player.getMainHandItem()) == null, "a new press lets it out (the control)");
                helper.setBlock(generator, ModBlocks.GENERATOR.get());
                helper.runAfterDelay(12, () -> {
                    press(helper, player, new ItemStack(dev.nookworks.registry.ModOil.VEGETABLE_OIL_BOTTLE.get()), generator, Direction.SOUTH);
                    check(helper, player.getMainHandItem().is(Items.GLASS_BOTTLE), "the oil is in: " + player.getMainHandItem());
                    helper.runAfterDelay(4, () -> {
                        check(helper, !opens(helper, player, player.getMainHandItem(), generator), "held on, no screen comes");
                        helper.runAfterDelay(12, () -> {
                            check(helper, opens(helper, player, player.getMainHandItem(), generator), "a new press opens it (the control)");
                            helper.succeed();
                        });
                    });
                });
            });
        });
    }

    /** Whether a press on {@code pos} opens a screen: a test's stand-in cannot be sent one with data of its own, and says so. */
    private static boolean opens(GameTestHelper helper, ServerPlayer player, ItemStack held, BlockPos pos) {
        try {
            press(helper, player, held, pos, Direction.SOUTH);
        } catch (UnsupportedOperationException e) {
            return true;
        }
        boolean open = player.containerMenu != player.inventoryMenu;
        player.closeContainer();
        return open;
    }

    /** The last Storage Upgrade fitted by a press held on: the barrel is not opened by it. */
    private static void upgradedNotOpened(GameTestHelper helper) {
        ServerPlayer player = PlayTests.survivor(helper, new Vec3(2.5, 2, 4.5));
        BlockPos at = new BlockPos(2, 2, 2);
        helper.setBlock(at, Blocks.BARREL);
        press(helper, player, new ItemStack(ModItems.IRON_STORAGE_UPGRADE.get()), at, Direction.SOUTH);
        check(helper, helper.getBlockState(at).getBlock() instanceof dev.nookworks.block.StorageBlock && player.getMainHandItem().isEmpty(),
                "upgraded with the last one: " + helper.getBlockState(at));
        helper.runAfterDelay(4, () -> {
            check(helper, !opens(helper, player, ItemStack.EMPTY, at), "held on, it stays shut");
            helper.runAfterDelay(12, () -> {
                check(helper, opens(helper, player, ItemStack.EMPTY, at), "a new press opens it (the control)");
                helper.succeed();
            });
        });
    }

    /** The Recycler sets its things down beside it by the machines' own look: no side in water, on a rail, or walled. */
    private static void openBesideIsShared(GameTestHelper helper) {
        BlockPos at = new BlockPos(3, 2, 3);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            helper.setBlock(at.relative(side).below(), Blocks.STONE);
            helper.setBlock(at.relative(side), Blocks.STONE);
        }
        ServerLevel level = helper.getLevel();
        check(helper, MachineIO.openBeside(level, helper.absolutePos(at)) == null, "walled in, none");
        helper.setBlock(at.north(), Blocks.RAIL);
        check(helper, MachineIO.openBeside(level, helper.absolutePos(at)) == null, "nor onto a rail");
        helper.setBlock(at.east(), Blocks.AIR);
        check(helper, helper.absolutePos(at.east()).equals(MachineIO.openBeside(level, helper.absolutePos(at))), "the open side");
        helper.succeed();
    }
}

package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.nookworks.Nookworks;
import dev.nookworks.anchor.WarpAnchors;
import dev.nookworks.block.MachineBlock;
import dev.nookworks.block.MotorBlock;
import dev.nookworks.block.SconceBlock;
import dev.nookworks.block.entity.CrateBlockEntity;
import dev.nookworks.drive.BeltKind;
import dev.nookworks.drive.Belts;
import dev.nookworks.drive.DriveWheelBlock;
import dev.nookworks.drive.DriveWheelBlockEntity;
import dev.nookworks.furniture.ChairBlock;
import dev.nookworks.furniture.SeatEntity;
import dev.nookworks.label.LabelEntity;
import dev.nookworks.label.LabelItem;
import dev.nookworks.machine.MachineBlockEntity;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModOil;
import dev.nookworks.registry.ModRope;
import dev.nookworks.registry.ModRugs;
import dev.nookworks.registry.ModSounds;
import dev.nookworks.registry.ModWoods;
import dev.nookworks.rope.HookBlock;
import dev.nookworks.rope.RopeHanging;
import dev.nookworks.rope.TiedLoadEntity;
import dev.nookworks.rope.TiedLoads;
import dev.nookworks.storage.StorageBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

/**
 * The mod's sounds: each defined, subtitled in every language, playing files or a vanilla sound that is there; the machines'
 * working sounds heard while they work, not while they stand; and what is handled heard as the user picked it (2026-12-26),
 * or not at all where they wanted no sound.
 */
final class SoundTests {
    /** Where a test listens, on whose ground, and what it has heard there: our sounds by their names, others with their mod's. */
    private record Ear(Level level, AABB ground, List<String> heard) {}

    private static Ear ear;
    /** Our sounds the server has played since it started, whoever tried what: the ones no test hears are told at its end. */
    private static final Set<String> PLAYED = new TreeSet<>();

    static void register() {
        NookworksGameTests.test("sounds_are_whole", SoundTests::soundsAreWhole);
        NookworksGameTests.test("machines_sound_only_while_they_work", SoundTests::machinesSoundWhileTheyWork);
        NookworksGameTests.test("lights_and_hooks_sound_as_picked", SoundTests::lightsAndHooks);
        NookworksGameTests.test("boxes_books_and_labels_sound_as_picked", SoundTests::boxesBooksAndLabels);
        NookworksGameTests.test("ropes_belts_and_tools_sound_as_picked", SoundTests::ropesBeltsAndTools);
        NookworksGameTests.test("quiet_things_make_no_sound", SoundTests::quietThings);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PlayLevelSoundEvent.AtPosition.class,
                event -> listen(event.getLevel(), event.getPosition(), event.getSound()));
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PlayLevelSoundEvent.AtEntity.class,
                event -> listen(event.getLevel(), event.getEntity().position(), event.getSound()));
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            if (System.getProperty("nookworks.onlyTests", "").isBlank()) {
                Set<String> never = new TreeSet<>();
                ModSounds.SOUND_EVENTS.getEntries().forEach(sound -> never.add(sound.getId().getPath()));
                never.removeAll(PLAYED);
                Nookworks.LOGGER.info("Sounds of ours the server played in no test (a client's own are among them): {}", never);
            }
        });
    }

    private static void listen(Level level, Vec3 at, Holder<SoundEvent> sound) {
        if (level.isClientSide() || sound == null) {
            return;
        }
        Identifier id = sound.value().location();
        boolean ours = id.getNamespace().equals(Nookworks.MODID);
        if (ours) {
            PLAYED.add(id.getPath());
        }
        if (ear != null && ear.level() == level && ear.ground().contains(at)) {
            ear.heard().add(ours ? id.getPath() : id.toString());
        }
    }

    /** What is heard on this test's ground while {@code act} runs, in order. */
    static List<String> heard(GameTestHelper helper, Runnable act) {
        List<String> heard = new ArrayList<>();
        ear = new Ear(helper.getLevel(), helper.getBounds().inflate(1.0, 8.0, 1.0), heard);
        try {
            act.run();
        } finally {
            ear = null;
        }
        return heard;
    }

    /** {@code act} is heard as {@code sounds}, and as nothing else. */
    static void sounds(GameTestHelper helper, String what, Runnable act, String... sounds) {
        List<String> heard = heard(helper, act);
        check(helper, heard.equals(List.of(sounds)), what + " is heard as " + List.of(sounds) + ": " + heard);
    }

    /** One standing in the test, in survival and not falling, a slot free for whatever is given back. */
    private static ServerPlayer someone(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(3.5, 2, 5.5));
        player.snapTo(near.x, near.y, near.z);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.getInventory().clearContent();
        player.getInventory().setSelectedSlot(0);
        return player;
    }

    private static void click(GameTestHelper helper, ServerPlayer player, ItemStack held, BlockPos pos, Direction face) {
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        BlockPos at = helper.absolutePos(pos);
        player.gameMode.useItemOn(player, helper.getLevel(), held, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at).relative(face, 0.5), face, at, false));
    }

    /** An empty hand's click by one who had nothing to do with the thing before: no press held on from the last click. */
    private static void bare(GameTestHelper helper, BlockPos pos, Direction face, boolean sneaking) {
        ServerPlayer player = someone(helper);
        player.setShiftKeyDown(sneaking);
        click(helper, player, ItemStack.EMPTY, pos, face);
        helper.getLevel().getServer().getPlayerList().remove(player);
    }

    /** A lantern and berries on a hook, a Sconce, a lantern out and lit, a bulb: each with its own sound and no other. */
    private static void lightsAndHooks(GameTestHelper helper) {
        ServerPlayer player = someone(helper);
        BlockPos hook = new BlockPos(2, 3, 2);
        helper.setBlock(hook.west(), Blocks.STONE);
        helper.setBlock(hook, ModRope.HOOK.get().defaultBlockState().setValue(HookBlock.FACE, AttachFace.WALL).setValue(HookBlock.FACING, Direction.EAST));
        sounds(helper, "sweet berries hung", () -> click(helper, player, new ItemStack(Items.SWEET_BERRIES, 2), hook, Direction.SOUTH), "block.hook.hang_plant");
        sounds(helper, "berries taken off", () -> bare(helper, hook, Direction.SOUTH, false), "block.hook.pick_plant");
        sounds(helper, "a lantern hung", () -> click(helper, player, new ItemStack(Items.LANTERN, 2), hook, Direction.SOUTH), "block.hook.hang_lantern");
        sounds(helper, "it put out there", () -> bare(helper, hook, Direction.SOUTH, true), "block.light.snuff");
        sounds(helper, "lit again", () -> click(helper, player, new ItemStack(Items.FLINT_AND_STEEL), hook, Direction.SOUTH), "block.light.strike");
        sounds(helper, "and taken off", () -> bare(helper, hook, Direction.SOUTH, false), "block.hook.take_lantern");

        BlockPos sconce = new BlockPos(4, 2, 2);
        helper.setBlock(sconce.below(), Blocks.STONE);
        helper.setBlock(sconce, ModBlocks.SCONCE.get().defaultBlockState().setValue(SconceBlock.LIT, true));
        sounds(helper, "a Sconce put out", () -> bare(helper, sconce, Direction.SOUTH, false), "block.light.snuff");

        BlockPos lantern = new BlockPos(5, 2, 2);
        helper.setBlock(lantern.below(), Blocks.STONE);
        helper.setBlock(lantern, ModBlocks.UNLIT_LANTERN.get());
        sounds(helper, "a lantern lit", () -> click(helper, player, new ItemStack(Items.FLINT_AND_STEEL), lantern, Direction.SOUTH), "block.light.strike");
        check(helper, helper.getBlockState(lantern).is(Blocks.LANTERN), "lit: " + helper.getBlockState(lantern));
        sounds(helper, "and put out", () -> bare(helper, lantern, Direction.SOUTH, true), "block.light.snuff");

        BlockPos bulb = new BlockPos(3, 3, 4);
        helper.setBlock(bulb.above(), Blocks.STONE);
        helper.setBlock(bulb, ModRope.FILAMENT_BULB.get());
        sounds(helper, "a bulb switched off", () -> bare(helper, bulb, Direction.NORTH, false), "block.filament_bulb.off");
        sounds(helper, "and on", () -> bare(helper, bulb, Direction.NORTH, false), "block.filament_bulb.on");
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    /** A Crate and a Storage Barrel opened and shut, a book laid down and taken, a flower cut, a Label on and off, a Cushion. */
    private static void boxesBooksAndLabels(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = someone(helper);
        BlockPos crate = new BlockPos(1, 2, 1);
        helper.setBlock(crate, ModBlocks.CRATE.get());
        CrateBlockEntity box = helper.getBlockEntity(crate, CrateBlockEntity.class);
        sounds(helper, "a Crate opened", () -> box.startOpen(player), "block.crate.open");
        sounds(helper, "a Crate shut", () -> box.stopOpen(player), "block.crate.close");
        BlockPos barrel = new BlockPos(3, 2, 1);
        BuiltInRegistries.BLOCK.getOptional(Nookworks.id("iron_storage_barrel")).ifPresentOrElse(b -> helper.setBlock(barrel, b),
                () -> check(helper, false, "there is an Iron Storage Barrel"));
        StorageBlockEntity store = helper.getBlockEntity(barrel, StorageBlockEntity.class);
        sounds(helper, "a Storage Barrel opened", () -> store.startOpen(player), "block.storage_barrel.open");
        sounds(helper, "a Storage Barrel shut", () -> store.stopOpen(player), "block.storage_barrel.close");

        BlockPos desk = new BlockPos(5, 1, 1);
        helper.setBlock(desk, Blocks.STONE);
        player.setShiftKeyDown(true);
        sounds(helper, "a book laid down", () -> click(helper, player, new ItemStack(Items.BOOK, 2), desk, Direction.UP), "block.placed_books.put");
        player.setShiftKeyDown(false);
        sounds(helper, "and taken", () -> bare(helper, desk.above(), Direction.NORTH, false), "block.placed_books.take");

        BlockPos poppy = new BlockPos(1, 2, 4);
        helper.setBlock(poppy.below(), Blocks.GRASS_BLOCK);
        helper.setBlock(poppy, Blocks.POPPY);
        List<String> cut = heard(helper, () -> click(helper, player, new ItemStack(ModItems.WOOL_SHEARS.get()), poppy, Direction.UP));
        check(helper, cut.contains("block.plant.snip") && !cut.contains("minecraft:block.growing_plant.crop"), "a flower cut is heard as a snip: " + cut);

        BlockPos shelf = new BlockPos(3, 2, 4);
        helper.setBlock(shelf, Blocks.BARREL);
        ItemStack letters = LabelItem.ofText("Ores").copyWithCount(2);
        sounds(helper, "a Label stuck on", () -> click(helper, player, letters, shelf, Direction.WEST), "entity.label.stick");
        List<LabelEntity> stuck = level.getEntitiesOfClass(LabelEntity.class, new AABB(helper.absolutePos(shelf)).inflate(0.2));
        check(helper, stuck.size() == 1, "it is on the barrel: " + stuck);
        sounds(helper, "and struck off", () -> stuck.getFirst().hurtServer(level, level.damageSources().playerAttack(player), 1.0F), "entity.label.peel");

        BlockPos floor = new BlockPos(5, 1, 4);
        helper.setBlock(floor, Blocks.STONE);
        sounds(helper, "a Cushion laid down", () -> click(helper, player, new ItemStack(ModRugs.CUSHION_ITEMS.getFirst().get(), 2), floor, Direction.UP),
                "entity.cushion.place");
        level.getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    private static DriveWheelBlockEntity wheel(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, ModOil.DRIVE_WHEEL.get().defaultBlockState().setValue(DriveWheelBlock.FACING, Direction.NORTH));
        return helper.getBlockEntity(pos, DriveWheelBlockEntity.class);
    }

    /** A chest untied and cut loose, belts of rope and of chain put on and taken off, benches parted, a pearl bound, armour put on. */
    private static void ropesBeltsAndTools(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = someone(helper);
        BlockPos chest = new BlockPos(3, 1, 3);
        helper.setBlock(chest, Blocks.CHEST);
        TiedLoadEntity load = TiedLoads.tie(level, helper.absolutePos(chest), null);
        check(helper, load != null, "tied");
        sounds(helper, "a chest untied", () -> TiedLoads.untie(load, player), "entity.rope.untie");
        TiedLoadEntity again = TiedLoads.tie(level, helper.absolutePos(chest), null);
        check(helper, again != null, "tied again");
        sounds(helper, "one cut loose by a dispenser's shears",
                () -> again.onSheared(null, new ItemStack(Items.SHEARS), level, again.blockPosition()), "entity.rope.untie", "entity.rope.cut");

        for (BeltKind kind : BeltKind.values()) {
            DriveWheelBlockEntity a = wheel(helper, new BlockPos(1, 2, 1));
            DriveWheelBlockEntity b = wheel(helper, new BlockPos(5, 2, 1));
            ItemStack of = new ItemStack(kind == BeltKind.CHAIN ? ModRope.THIN_CHAIN.get() : ModItems.ROPE.get(), 16);
            sounds(helper, "a belt of " + kind + " put on", () -> check(helper, Belts.tie(level, a, b, kind, null, of) == null, "tied"),
                    "block.drive_belt.fit_" + kind.getSerializedName());
            player.setShiftKeyDown(true);
            sounds(helper, "and taken off", () -> click(helper, player, ItemStack.EMPTY, new BlockPos(1, 2, 1), Direction.NORTH),
                    "block.drive_belt.snap_" + kind.getSerializedName());
            check(helper, a.belts().isEmpty() && b.belts().isEmpty(), "both ends are free");
            player.setShiftKeyDown(false);
            helper.setBlock(new BlockPos(1, 2, 1), Blocks.AIR);
            helper.setBlock(new BlockPos(5, 2, 1), Blocks.AIR);
        }

        BlockPos bench = new BlockPos(2, 1, 5);
        BlockState facing = ModWoods.BENCHES.get("oak").get().defaultBlockState().setValue(ChairBlock.FACING, Direction.NORTH);
        for (BlockPos place : List.of(bench, bench.east())) {
            BlockPos at = helper.absolutePos(place);
            level.setBlock(at, facing, 3);
            facing.getBlock().setPlacedBy(level, at, level.getBlockState(at), player, ItemStack.EMPTY);
        }
        player.setShiftKeyDown(true);
        ItemStack wrench = new ItemStack(ModItems.WRENCH.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, wrench);
        BlockPos west = helper.absolutePos(bench);
        sounds(helper, "two benches parted", () -> player.gameMode.useItemOn(player, level, wrench, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atLowerCornerOf(west).add(0.9, 0.4, 0.5), Direction.UP, west, false)), "item.wrench.join");
        player.setShiftKeyDown(false);

        BlockPos lodestone = new BlockPos(5, 1, 5);
        helper.setBlock(lodestone, Blocks.LODESTONE);
        sounds(helper, "a pearl bound to a lodestone", () -> click(helper, player, new ItemStack(Items.ENDER_PEARL, 2), lodestone, Direction.UP), "block.lodestone.bind");

        Holder<SoundEvent> worn = new ItemStack(ModItems.VELARIUM_CHESTPLATE.get()).get(net.minecraft.core.component.DataComponents.EQUIPPABLE).equipSound().orElseThrow();
        check(helper, worn.value() == ModSounds.ARMOR_EQUIP_VELARIUM.get(), "Velarium armour is put on with its own sound: " + worn);
        player.doTick(); // one who has not ticked yet is dressed without a sound, as a mob spawned in armour is
        List<String> clad = heard(helper, () -> player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModItems.VELARIUM_CHESTPLATE.get())));
        check(helper, clad.equals(List.of("item.armor.equip_velarium")), "heard as it is put on: " + clad);
        level.getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    /** What the user wanted no sound for (2026-12-26): a Support shaped with an axe, a seat sat on, a thing hung on a rope and taken down, a warp stopped, a Camera raised. */
    private static void quietThings(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = someone(helper);
        BlockPos support = new BlockPos(1, 1, 1);
        helper.setBlock(support, ModWoods.SUPPORTS.get("oak").get());
        BlockState before = helper.getBlockState(support);
        sounds(helper, "a Support shaped", () -> click(helper, player, new ItemStack(Items.IRON_AXE), support, Direction.UP));
        check(helper, helper.getBlockState(support) != before, "it is shaped another way");

        BlockPos chair = new BlockPos(5, 1, 5);
        helper.setBlock(chair, ModWoods.CHAIRS.get("oak").get());
        sounds(helper, "a chair sat on", () -> check(helper, SeatEntity.sit(level, helper.absolutePos(chair), player), "sat down"));
        player.stopRiding();
        Vec3 near = helper.absoluteVec(new Vec3(3.5, 2, 5.5));
        player.snapTo(near.x, near.y, near.z);

        BlockPos rope = new BlockPos(3, 4, 3);
        helper.setBlock(rope.above(), Blocks.STONE);
        helper.setBlock(rope, ModBlocks.THIN_ROPE.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COD, 2));
        sounds(helper, "a fish hung from a rope's end", () -> RopeHanging.underRope(level, player, helper.absolutePos(rope), player.getMainHandItem()));
        var hung = level.getEntitiesOfClass(dev.nookworks.rope.HungItemEntity.class, helper.getBounds().inflate(1));
        check(helper, hung.size() == 1, "it hangs there: " + hung);
        ServerPlayer other = someone(helper);
        sounds(helper, "and taken down", () -> hung.getFirst().interact(other, InteractionHand.MAIN_HAND, hung.getFirst().position()));
        check(helper, hung.getFirst().isRemoved(), "it is down");
        level.getServer().getPlayerList().remove(other);

        sounds(helper, "a warp stopped", () -> WarpAnchors.stopped(player));
        ItemStack camera = new ItemStack(ModItems.CAMERA.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, camera);
        sounds(helper, "a Camera raised and let down", () -> {
            player.gameMode.useItem(player, level, camera, InteractionHand.MAIN_HAND);
            check(helper, player.isUsingItem(), "it is up");
            player.releaseUsingItem();
        });
        level.getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    /**
     * Every sound event of ours is in sounds.json, and nothing else is; its subtitle is written in every language (a
     * missing one shows its key in the subtitles); a vanilla event it plays exists (a wrong name plays nothing at all).
     */
    private static void soundsAreWhole(GameTestHelper helper) {
        JsonObject sounds = read("/assets/" + Nookworks.MODID + "/sounds.json");
        List<Set<String>> languages = DataTests.ALL_LANGUAGES.stream().map(DataTests::lang).toList();
        var registered = ModSounds.SOUND_EVENTS.getEntries();
        for (var holder : registered) {
            String name = holder.getId().getPath();
            check(helper, sounds.has(name), name + " is in sounds.json");
            JsonObject entry = sounds.getAsJsonObject(name);
            String subtitle = entry.has("subtitle") ? entry.get("subtitle").getAsString() : "";
            check(helper, !subtitle.isEmpty() && languages.stream().allMatch(lang -> lang.contains(subtitle)),
                    name + " has a subtitle every language writes: " + subtitle);
            for (JsonElement element : entry.getAsJsonArray("sounds")) {
                JsonObject sound = element.getAsJsonObject();
                if (sound.has("type") && sound.get("type").getAsString().equals("event")) {
                    Identifier event = Identifier.parse(sound.get("name").getAsString());
                    check(helper, BuiltInRegistries.SOUND_EVENT.containsKey(event), name + " plays " + event + ", which is there");
                } else {
                    // a file of ours: there (a missing one plays nothing), and mono - a stereo sound is not placed where
                    // it plays but heard everywhere at full volume
                    Identifier file = Identifier.parse(sound.get("name").getAsString());
                    int channels = oggChannels("/assets/" + file.getNamespace() + "/sounds/" + file.getPath() + ".ogg");
                    check(helper, channels == 1, name + "'s file " + file + " is there and mono, has " + channels + " channels");
                }
            }
        }
        check(helper, sounds.size() == registered.size(), "sounds.json defines nothing that is not registered: "
                + sounds.size() + " entries, " + registered.size() + " sounds");
        helper.succeed();
    }

    /**
     * Every machine that shows it is working (its lamp, its fire) has a sound for it, and none while it stands - but the
     * Motor, whose hum is held on while it runs (client/MotorHum), not a sound now and then: none either way here.
     */
    private static void machinesSoundWhileTheyWork(GameTestHelper helper) {
        int checked = 0;
        for (var block : BuiltInRegistries.BLOCK) {
            if (!(block instanceof MachineBlock machine) || !BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals(Nookworks.MODID)) {
                continue;
            }
            BlockState state = block.defaultBlockState();
            BooleanProperty working = block instanceof MotorBlock ? MotorBlock.POWERED // its coil glows while it runs
                    : state.hasProperty(MachineBlockEntity.RUNNING) ? MachineBlockEntity.RUNNING
                    : state.hasProperty(BlockStateProperties.LIT) ? BlockStateProperties.LIT : null;
            if (working == null) {
                continue; // nothing shows it working: it says nothing either
            }
            check(helper, machine.workSound(state.setValue(working, false)) == null, block + " is quiet while it stands");
            if (block instanceof MotorBlock) {
                check(helper, machine.workSound(state.setValue(working, true)) == null, "the Motor hums on instead, not now and then");
                checked++;
                continue;
            }
            check(helper, machine.workSound(state.setValue(working, true)) != null, block + " sounds while it works");
            checked++;
        }
        check(helper, checked >= 11, "the machines with a lamp or a fire, " + checked + " of them");
        helper.succeed();
    }

    /** The channels an Ogg Vorbis file has, from its identification header; -1 for no such file. */
    private static int oggChannels(String path) {
        try (var in = Nookworks.class.getResourceAsStream(path)) {
            if (in == null) {
                return -1;
            }
            byte[] head = in.readNBytes(128);
            for (int i = 0; i + 11 < head.length; i++) {
                if (head[i] == 1 && head[i + 1] == 'v' && head[i + 2] == 'o' && head[i + 3] == 'r' && head[i + 4] == 'b'
                        && head[i + 5] == 'i' && head[i + 6] == 's') {
                    return head[i + 11]; // after the type, "vorbis" and four bytes of version
                }
            }
            return 0;
        } catch (IOException e) {
            throw new IllegalStateException("cannot read " + path, e);
        }
    }

    private static JsonObject read(String path) {
        try (var in = Nookworks.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("no " + path);
            }
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            throw new IllegalStateException("cannot read " + path, e);
        }
    }

    private SoundTests() {}
}

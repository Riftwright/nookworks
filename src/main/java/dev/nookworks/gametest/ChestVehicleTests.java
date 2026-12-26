package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import dev.nookworks.carry.CarriedBlock;
import dev.nookworks.carry.Carrying;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModItems;
import dev.nookworks.rope.ChestVehicles;
import dev.nookworks.rope.TiedLoadEntity;
import dev.nookworks.rope.TiedLoads;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import dev.nookworks.port.storage.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import dev.nookworks.port.storage.TagValueInput;
import dev.nookworks.port.storage.TagValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import dev.nookworks.port.transfer.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.BlockEvent.BreakEvent;
import dev.nookworks.port.transfer.VanillaInventoryCodeHooks;
import dev.nookworks.port.core.EntityClicks;
import dev.nookworks.port.storage.ValueIO;
import dev.nookworks.port.storage.Nbt;

/**
 * A chest boat's or chest minecart's chest tied up with rope, craned out and let down into a boat or minecart (the user,
 * 2026-12-18: 「クレーンのように上に持ち上げるイメージだった」, 「今の仕様の延長線上でどうだろ」; ChestVehicles).
 */
final class ChestVehicleTests {
    private ChestVehicleTests() {}

    static void register() {
        test("chest_vehicle_tied_by_rope_opens_no_more_and_unties", ChestVehicleTests::tieByHand);
        test("chest_vehicle_tied_keeps_hoppers_and_pipes_out", 160, ChestVehicleTests::hopper);
        test("chest_vehicle_chest_is_craned_out_and_let_back_in", 120, ChestVehicleTests::crane);
        test("chest_vehicle_takes_one_plain_chest_with_its_name", 60, ChestVehicleTests::loading);
        test("chest_vehicle_tied_is_untied_by_a_dispenser_with_shears", 100, ChestVehicleTests::dispenser);
        test("chest_vehicle_tied_broken_drops_its_rope", ChestVehicleTests::broken);
        test("chest_vehicle_tied_that_breaks_as_it_lands_drops_its_rope", ChestVehicleTests::landedHard);
        test("chest_vehicle_every_chest_boat_has_its_plain_boat", ChestVehicleTests::counterparts);
        test("chest_vehicle_chest_goes_by_rope_into_a_minecart_and_out", 60, ChestVehicleTests::cartByRope);
        test("chest_vehicle_chest_goes_to_a_carrier_and_back_without_rope", ChestVehicleTests::carrier);
        test("chest_vehicle_loot_chest_goes_to_a_carrier_unopened", ChestVehicleTests::carrierLoot);
        test("chest_vehicle_chest_full_of_full_shulker_boxes_is_tied_craned_and_carried", ChestVehicleTests::anySize);
        test("chest_vehicle_carrier_is_refused_and_told_why", ChestVehicleTests::carrierRefused);
        test("chest_vehicle_carrier_asks_the_claim_and_survives_a_refused_swap", ChestVehicleTests::carrierClaims);
        test("chest_vehicle_moored_to_a_fence_stays_moored", 60, ChestVehicleTests::moored);
        test("chest_vehicle_tied_takes_nothing_from_our_machines", ChestVehicleTests::machines);
        test("chest_vehicle_tied_has_no_room_for_another_mods_machines", 100, ChestVehicleTests::othersMachines);
        test("chest_vehicle_tied_has_no_screen_whatever_is_in_hand", 60, ChestVehicleTests::noScreen);
        test("chest_vehicle_is_tied_and_untied_by_whoever_may_take_its_chest", ChestVehicleTests::tieClaims);
        test("chest_vehicle_over_a_claims_edge_is_asked_about_on_both_sides", ChestVehicleTests::overTheEdge);
        test("chest_vehicle_chest_comes_up_into_nobody_and_goes_down_into_no_block", ChestVehicleTests::inTheWay);
        test("chest_vehicle_with_more_room_than_a_chest_keeps_it", ChestVehicleTests::roomier);
    }

    // ---- helpers ----

    private static ServerPlayer player(GameTestHelper helper, List<Component> said) {
        ServerPlayer player = MockPlayers.hearing(helper, GameType.SURVIVAL, said);
        Vec3 aside = helper.absoluteVec(new Vec3(0.5, 8, 0.5));
        player.moveTo(aside.x, aside.y, aside.z);
        player.getAbilities().flying = true; // one falling to the void would hang the batch
        player.onUpdateAbilities();
        return player;
    }

    private static boolean saidKey(List<Component> said, String key) {
        return said.stream().anyMatch(c -> c.getContents() instanceof TranslatableContents t && key.equals(t.getKey()));
    }

    /** A {@code type} standing on the floor of {@code chestRel}'s row, its chest (or where one would be) in {@code chestRel}. */
    static <T extends Entity> T vehicle(GameTestHelper helper, EntityType<T> type, BlockPos chestRel) {
        ServerLevel level = helper.getLevel();
        T made = type.create(level);
        BlockPos at = helper.absolutePos(chestRel);
        made.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        Vec3 middle = ChestVehicles.chestMiddle(made);
        made.moveTo(made.getX() + at.getX() + 0.5 - middle.x, at.getY(), made.getZ() + at.getZ() + 0.5 - middle.z, 0, 0);
        level.addFreshEntity(made);
        return made;
    }

    private static void use(GameTestHelper helper, ServerPlayer player, BlockPos rel) {
        BlockPos at = helper.absolutePos(rel);
        player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at).add(0, 0, -0.5), Direction.NORTH, at, false));
    }

    private static void click(ServerPlayer player, Entity target) {
        EntityClicks.interactOn(player, target, InteractionHand.MAIN_HAND, Vec3.ZERO);
    }

    private static <T extends Entity> List<T> near(GameTestHelper helper, Class<T> kind) {
        return helper.getLevel().getEntitiesOfClass(kind, helper.getBounds().inflate(2), e -> !e.isRemoved());
    }

    private static int dropped(GameTestHelper helper, net.minecraft.world.item.Item item) {
        return near(helper, ItemEntity.class).stream().filter(e -> e.getItem().is(item)).mapToInt(e -> e.getItem().getCount()).sum();
    }

    /** How many {@code item} a carried chest holds. */
    private static int holds(GameTestHelper helper, CarriedBlock carried, net.minecraft.world.item.Item item) {
        CompoundTag data = carried.parts().get(0).data();
        var entity = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(BlockPos.ZERO, carried.state(), data,
                helper.getLevel().registryAccess());
        int count = 0;
        if (entity instanceof ChestBlockEntity chest) {
            for (int i = 0; i < chest.getContainerSize(); i++) {
                if (chest.getItem(i).is(item)) {
                    count += chest.getItem(i).getCount();
                }
            }
        }
        return count;
    }

    private static int holds(ContainerEntity box, net.minecraft.world.item.Item item) {
        return box.getItemStacks().stream().filter(s -> s.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    private static void ropeDown(GameTestHelper helper, int x, int z, int top, int end) {
        helper.setBlock(new BlockPos(x, top + 1, z), Blocks.STONE);
        for (int y = top; y >= end; y--) {
            helper.setBlock(new BlockPos(x, y, z), ModBlocks.ROPE.get());
        }
    }

    // ---- the tests ----

    /** Sneak and use Rope: tied, a rope used; tied, no click and no inventory key opens it; untied by hand or shears. */
    private static void tieByHand(GameTestHelper helper) {
        List<Component> said = new ArrayList<>();
        ServerPlayer player = player(helper, said);
        ChestBoat boat = vehicle(helper, EntityType.CHEST_BOAT, new BlockPos(3, 1, 3));
        boat.setItem(0, new ItemStack(Items.DIAMOND, 3));
        player.setShiftKeyDown(true);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ROPE.get(), 2));
        click(player, boat);
        check(helper, ChestVehicles.isTied(boat) && player.getMainHandItem().getCount() == 1, "sneak and use rope: tied, a rope used");
        // sneaking with something else in hand, vanilla's click would open the chest: told it is tied
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        click(player, boat);
        check(helper, player.containerMenu == player.inventoryMenu && saidKey(said, "message.nookworks.tied_load.tied"),
                "not opened by a click, said it is tied");
        boat.openCustomInventoryScreen(player); // the inventory key of one riding in it
        check(helper, player.containerMenu == player.inventoryMenu, "nor by the inventory key");
        // sneak with an empty hand: untied, the rope back in the inventory
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        click(player, boat);
        check(helper, !ChestVehicles.isTied(boat) && player.getInventory().countItem(ModItems.ROPE.get()) == 1, "untied by hand, the rope back");
        // shears untie it too, the rope cut off and dropped
        player.getInventory().clearContent();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ROPE.get()));
        click(player, boat);
        check(helper, ChestVehicles.isTied(boat), "tied again");
        player.setShiftKeyDown(false);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
        click(player, boat);
        check(helper, !ChestVehicles.isTied(boat) && dropped(helper, ModItems.ROPE.get()) == 1
                && player.getMainHandItem().getDamageValue() == 1 && boat.getPassengers().isEmpty(),
                "shears untie it, the rope dropped, the shears worn, nobody boarded");
        check(helper, holds(boat, Items.DIAMOND) == 3, "its diamonds still in it");
        // a chest minecart: every click opens it, so a tied one refuses every click
        helper.setBlock(new BlockPos(5, 1, 5), Blocks.RAIL);
        MinecartChest cart = vehicle(helper, EntityType.CHEST_MINECART, new BlockPos(5, 1, 5));
        ChestVehicles.tie(helper.getLevel(), cart, null);
        said.clear();
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        click(player, cart);
        check(helper, player.containerMenu == player.inventoryMenu && saidKey(said, "message.nookworks.tied_load.tied"),
                "a tied chest minecart is not opened either");
        helper.succeed();
    }

    /** Tied, a chest minecart over a hopper gives it nothing, and a pipe asking for its items finds none; untied, they flow. */
    private static void hopper(GameTestHelper helper) {
        helper.setBlock(new BlockPos(2, 1, 2), Blocks.HOPPER);
        helper.setBlock(new BlockPos(2, 2, 2), Blocks.RAIL);
        MinecartChest cart = vehicle(helper, EntityType.CHEST_MINECART, new BlockPos(2, 2, 2));
        cart.setItem(0, new ItemStack(Items.DIAMOND, 2));
        ChestVehicles.tie(helper.getLevel(), cart, null);
        var pipe = cart.getCapability(Capabilities.Item.ENTITY_AUTOMATION, null);
        check(helper, pipe != null && pipe.size() == 0, "a pipe asking finds no slots: " + (pipe == null ? "none" : pipe.size()));
        helper.runAfterDelay(40, () -> {
            HopperBlockEntity hopper = helper.getBlockEntity(new BlockPos(2, 1, 2), HopperBlockEntity.class);
            check(helper, hopper.isEmpty() && holds(cart, Items.DIAMOND) == 2, "tied: the hopper took nothing");
            ChestVehicles.untie(helper.getLevel(), cart);
            var open = cart.getCapability(Capabilities.Item.ENTITY_AUTOMATION, null);
            check(helper, open != null && open.size() == 27, "untied: a pipe finds its 27 slots");
            helper.succeedWhen(() -> check(helper, holds(cart, Items.DIAMOND) == 0, "untied: the hopper takes the diamonds"));
        });
    }

    /**
     * The crane: a rope let down onto a tied chest in a boat ties on and holds the boat; pulled up, the chest comes out as
     * a load with all it held, the boat a plain one with its rider and name; let down again, it goes back in, still tied.
     */
    private static void crane(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<Component> said = new ArrayList<>();
        ServerPlayer player = player(helper, said);
        ropeDown(helper, 3, 3, 4, 3); // the rope's end two blocks over the boat's chest
        ChestBoat boat = vehicle(helper, EntityType.CHEST_BOAT, new BlockPos(3, 1, 3));
        boat.setItem(4, new ItemStack(Items.DIAMOND, 3));
        boat.setCustomName(Component.literal("Kept"));
        Pig pig = helper.spawn(EntityType.PIG, new BlockPos(3, 1, 3));
        pig.startRiding(boat, true);
        ChestVehicles.tie(level, boat, null);
        check(helper, ChestVehicles.rope(boat).isEmpty(), "tied, no rope on it yet");
        // let down a length: its end right over the chest, tied on
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ROPE.get(), 4));
        use(helper, player, new BlockPos(3, 4, 3));
        BlockPos end = helper.absolutePos(new BlockPos(3, 2, 3));
        check(helper, helper.getBlockState(new BlockPos(3, 2, 3)).is(ModBlocks.ROPE.get())
                && ChestVehicles.rope(boat).filter(end::equals).isPresent(), "let down onto the chest: tied on");
        use(helper, player, new BlockPos(3, 4, 3));
        check(helper, saidKey(said, "message.nookworks.rope.no_lower") && player.getMainHandItem().getCount() == 3,
                "no further down through the chest, nothing used");
        // held under the rope, as on a lead
        boat.setDeltaMovement(0.6, 0, 0.4);
        helper.runAfterDelay(10, () -> {
            check(helper, ChestVehicles.chestCell(boat).equals(end.below()), "held: its chest still under the rope's end, " + ChestVehicles.chestCell(boat));
            // pulled up: the chest comes out, the boat a plain one
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            use(helper, player, new BlockPos(3, 4, 3));
            TiedLoadEntity load = TiedLoads.at(level, end);
            check(helper, load != null && load.carried() != null && holds(helper, load.carried(), Items.DIAMOND) == 3,
                    "lifted out: a tied chest with its diamonds, where the rope's end was");
            check(helper, load.held() && !helper.getBlockState(new BlockPos(3, 2, 3)).is(ModBlocks.ROPE.get()), "hanging from the rope a length shorter");
            check(helper, boat.isRemoved(), "the chest boat gone");
            List<Boat> boats = near(helper, Boat.class);
            check(helper, boats.size() == 1 && boats.get(0).getType() == EntityType.BOAT && boats.get(0).getVariant() == Boat.Type.OAK, "a plain oak boat where it stood: " + boats);
            Boat plain = boats.get(0);
            check(helper, pig.getVehicle() == plain && "Kept".equals(plain.getCustomName().getString()), "its rider and name kept");
            check(helper, dropped(helper, Items.DIAMOND) == 0, "nothing spilled");
            // let down again: back into the boat, still tied, the rope tied on
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ROPE.get(), 4));
            use(helper, player, new BlockPos(3, 4, 3));
            List<ChestBoat> chests = near(helper, ChestBoat.class);
            check(helper, load.isRemoved() && chests.size() == 1 && chests.get(0).getType() == EntityType.CHEST_BOAT, "let back in: a chest boat again");
            ChestBoat again = chests.get(0);
            check(helper, holds(again, Items.DIAMOND) == 3 && ChestVehicles.isTied(again)
                    && ChestVehicles.rope(again).filter(end::equals).isPresent(), "with its diamonds, tied, the rope tied on");
            check(helper, pig.getVehicle() == again && "Kept".equals(again.getCustomName().getString()) && plain.isRemoved(), "its rider and name kept again");
            // untied by hand there: open again, the rope let go
            player.setShiftKeyDown(true);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            click(player, again);
            check(helper, !ChestVehicles.isTied(again) && ChestVehicles.rope(again).isEmpty(), "untied");
            helper.succeed();
        });
    }

    /**
     * Only one plain chest goes into a boat or minecart, with a seat for it; a chest let in and lifted out again keeps its
     * name with its items.
     */
    private static void loading(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<Component> said = new ArrayList<>();
        ServerPlayer player = player(helper, said);
        // a named chest, tied under a rope's end, right over a plain boat with two riders
        ropeDown(helper, 2, 2, 4, 3);
        helper.setBlock(new BlockPos(2, 2, 2), Blocks.CHEST);
        ChestBlockEntity chest = helper.getBlockEntity(new BlockPos(2, 2, 2), ChestBlockEntity.class);
        try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(com.mojang.logging.LogUtils.getLogger())) {
            TagValueOutput named = TagValueOutput.createWithContext(reporter, level.registryAccess());
            named.putString("CustomName", Component.Serializer.toJson(Component.literal("Pantry"), level.registryAccess()));
            ValueIO.loadCustomOnly(chest, TagValueInput.create(reporter, level.registryAccess(), named.buildResult()));
        }
        chest.setItem(0, new ItemStack(Items.EMERALD, 5));
        TiedLoadEntity load = TiedLoads.tie(level, helper.absolutePos(new BlockPos(2, 2, 2)), null);
        check(helper, load != null && load.held(), "the chest tied under the rope");
        Boat boat = vehicle(helper, EntityType.BOAT, new BlockPos(2, 1, 2));
        Pig front = helper.spawn(EntityType.PIG, new BlockPos(2, 1, 2));
        Pig back = helper.spawn(EntityType.PIG, new BlockPos(2, 1, 2));
        front.startRiding(boat, true);
        back.startRiding(boat, true);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ROPE.get(), 8));
        use(helper, player, new BlockPos(2, 4, 2));
        check(helper, saidKey(said, "message.nookworks.tied_load.boat_full") && !load.isRemoved() && !boat.isRemoved(),
                "both seats taken: not let in, said why");
        back.stopRiding();
        back.discard();
        use(helper, player, new BlockPos(2, 4, 2));
        List<ChestBoat> chests = near(helper, ChestBoat.class);
        check(helper, load.isRemoved() && chests.size() == 1 && holds(chests.get(0), Items.EMERALD) == 5
                && front.getVehicle() == chests.get(0), "one rider: let in, the emeralds in it, the rider kept");
        // lifted out again and untied where it hangs: a chest with its name and emeralds
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        use(helper, player, new BlockPos(2, 4, 2));
        TiedLoadEntity out = TiedLoads.at(level, helper.absolutePos(new BlockPos(2, 2, 2)));
        check(helper, out != null && TiedLoads.untie(out, null).placed(), "lifted out and untied");
        ChestBlockEntity back2 = helper.getBlockEntity(new BlockPos(2, 2, 2), ChestBlockEntity.class);
        check(helper, back2.getItem(0).is(Items.EMERALD) && back2.getItem(0).getCount() == 5
                && back2.getCustomName() != null && "Pantry".equals(back2.getCustomName().getString()), "its emeralds and its name kept");
        // a barrel is no chest for a minecart
        helper.setBlock(new BlockPos(5, 1, 5), Blocks.RAIL);
        Entity cart = vehicle(helper, EntityType.MINECART, new BlockPos(5, 1, 5));
        ropeDown(helper, 5, 5, 4, 3);
        helper.setBlock(new BlockPos(5, 2, 5), Blocks.BARREL);
        TiedLoadEntity barrel = TiedLoads.tie(level, helper.absolutePos(new BlockPos(5, 2, 5)), null);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ROPE.get(), 8));
        said.clear();
        use(helper, player, new BlockPos(5, 4, 5));
        check(helper, barrel != null && !barrel.isRemoved() && !cart.isRemoved() && saidKey(said, "message.nookworks.tied_load.not_one_chest"),
                "a barrel is not let into a minecart, said why");
        helper.succeed();
    }

    /** A dispenser firing shears at a tied chest minecart unties it, as it unties a tied load. */
    private static void dispenser(GameTestHelper helper) {
        helper.setBlock(new BlockPos(3, 1, 3), Blocks.RAIL);
        MinecartChest cart = vehicle(helper, EntityType.CHEST_MINECART, new BlockPos(3, 1, 3));
        ChestVehicles.tie(helper.getLevel(), cart, null);
        BlockPos dispenser = new BlockPos(2, 1, 3);
        helper.setBlock(dispenser, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST));
        helper.getBlockEntity(dispenser, DispenserBlockEntity.class).setItem(0, new ItemStack(Items.SHEARS));
        helper.setBlock(dispenser.north(), Blocks.REDSTONE_BLOCK);
        helper.succeedWhen(() -> {
            check(helper, !ChestVehicles.isTied(cart), "untied by the dispenser");
            check(helper, dropped(helper, ModItems.ROPE.get()) == 1, "its rope dropped");
            check(helper, helper.getBlockEntity(dispenser, DispenserBlockEntity.class).getItem(0).getDamageValue() == 1, "the shears worn");
        });
    }

    /** A tied chest boat broken spills its chest as ever, and drops its rope besides. */
    private static void broken(GameTestHelper helper) {
        ChestBoat boat = vehicle(helper, EntityType.CHEST_BOAT, new BlockPos(3, 1, 3));
        boat.setItem(0, new ItemStack(Items.DIAMOND, 2));
        ChestVehicles.tie(helper.getLevel(), boat, null);
        boat.hurt(helper.getLevel().damageSources().generic(), 100.0F);
        check(helper, boat.isRemoved(), "broken");
        check(helper, dropped(helper, ModItems.ROPE.get()) == 1 && dropped(helper, Items.DIAMOND) == 2
                && dropped(helper, Items.OAK_CHEST_BOAT) == 1, "its rope, its diamonds and the boat dropped");
        helper.succeed();
    }

    /**
     * PORT: 1.21.1's boat can break as it lands from high (26.3's does not), by another way than a blow does: its rope drops
     * there too, once; and /kill drops none, as it drops no boat.
     */
    private static void landedHard(GameTestHelper helper) {
        ChestBoat boat = vehicle(helper, EntityType.CHEST_BOAT, new BlockPos(3, 1, 3));
        boat.setItem(0, new ItemStack(Items.DIAMOND, 2));
        ChestVehicles.tie(helper.getLevel(), boat, null);
        helper.runAfterDelay(10, () -> {
            check(helper, !boat.isRemoved() && boat.onGround(), "on the ground");
            boat.fallDistance = 12.0F;
        });
        helper.runAfterDelay(13, () -> {
            check(helper, boat.isRemoved() && dropped(helper, Items.OAK_PLANKS) == 3 && dropped(helper, Items.DIAMOND) == 2, "broken as it landed");
            check(helper, dropped(helper, ModItems.ROPE.get()) == 1, "its rope dropped: " + dropped(helper, ModItems.ROPE.get()));
            ChestBoat other = vehicle(helper, EntityType.CHEST_BOAT, new BlockPos(5, 1, 5));
            ChestVehicles.tie(helper.getLevel(), other, null);
            other.kill();
            check(helper, other.isRemoved() && dropped(helper, ModItems.ROPE.get()) == 1, "/kill: no rope");
            helper.succeed();
        });
    }

    /**
     * Every chest boat and raft - vanilla's, Dawnwood's - has its plain one and back, and a minecart its chest one; a tied
     * chest boat is saved tied, with the rope tied on to it.
     */
    private static void counterparts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int seen = 0;
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            String path = BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath();
            if (!path.endsWith("chest_boat") && !path.endsWith("chest_raft")) {
                continue;
            }
            Entity chestBoat = type.create(level);
            check(helper, chestBoat instanceof ChestBoat, path + " is a chest boat");
            EntityType<?> plainType = ChestVehicles.counterpart(chestBoat, false);
            Entity plain = plainType == null ? null : plainType.create(level);
            check(helper, plain != null && ChestVehicles.carriesNoChest(plain), path + ": its plain one, " + plainType);
            check(helper, ChestVehicles.counterpart(plain, true) == type, path + ": and back");
            seen++;
        }
        check(helper, seen >= 2, "the chest boats looked at: " + seen); // vanilla's and Dawnwood's
        // PORT: vanilla's woods, the raft among them, are one boat's: each goes over with it, out and in again
        for (Boat.Type wood : Boat.Type.values()) {
            ChestBoat of = vehicle(helper, EntityType.CHEST_BOAT, new BlockPos(5, 1, 5));
            of.setVariant(wood);
            CarriedBlock chest = ChestVehicles.takeOut(level, of, null).orElseThrow();
            Boat bare = near(helper, Boat.class).get(0);
            check(helper, of.isRemoved() && bare.getVariant() == wood && !(bare instanceof ChestBoat), wood + ": a plain one of its wood, " + bare.getVariant());
            check(helper, ChestVehicles.putIn(level, bare, chest, null) && near(helper, ChestBoat.class).get(0).getVariant() == wood, wood + ": and back");
            near(helper, ChestBoat.class).forEach(Entity::discard);
        }
        Entity cart = EntityType.MINECART.create(level);
        check(helper, ChestVehicles.counterpart(cart, true) == EntityType.CHEST_MINECART, "a minecart's chest one");
        // saved tied and tied on, loaded so
        ChestBoat boat = vehicle(helper, EntityType.CHEST_BOAT, new BlockPos(2, 1, 2));
        BlockPos end = helper.absolutePos(new BlockPos(2, 2, 2));
        boat.setData(ChestVehicles.TIED, new ChestVehicles.Tied(true, java.util.Optional.of(end)));
        try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(com.mojang.logging.LogUtils.getLogger())) {
            TagValueOutput output = TagValueOutput.createWithContext(reporter, level.registryAccess());
            ValueIO.saveWithoutId(boat, output);
            Entity loaded = EntityType.CHEST_BOAT.create(level);
            ValueIO.load(loaded, TagValueInput.create(reporter, level.registryAccess(), output.buildResult()));
            check(helper, ChestVehicles.isTied(loaded) && ChestVehicles.rope(loaded).filter(end::equals).isPresent(), "saved tied and tied on");
        }
        boat.discard();
        helper.succeed();
    }

    /** By rope into a minecart on its rail - the chest in the rail's own cell - and out again. */
    private static void cartByRope(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(helper, new ArrayList<>());
        helper.setBlock(new BlockPos(3, 1, 3), Blocks.RAIL);
        Entity cart = vehicle(helper, EntityType.MINECART, new BlockPos(3, 1, 3));
        ropeDown(helper, 3, 3, 4, 3);
        helper.setBlock(new BlockPos(3, 2, 3), Blocks.CHEST);
        helper.getBlockEntity(new BlockPos(3, 2, 3), ChestBlockEntity.class).setItem(0, new ItemStack(Items.EMERALD, 5));
        check(helper, TiedLoads.tie(level, helper.absolutePos(new BlockPos(3, 2, 3)), null) != null, "the chest tied");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ROPE.get(), 4));
        use(helper, player, new BlockPos(3, 4, 3));
        List<MinecartChest> carts = near(helper, MinecartChest.class);
        check(helper, cart.isRemoved() && carts.size() == 1 && holds(carts.get(0), Items.EMERALD) == 5 && ChestVehicles.isTied(carts.get(0)),
                "let into the minecart, tied, its emeralds in it: " + carts);
        check(helper, helper.getBlockState(new BlockPos(3, 1, 3)).is(Blocks.RAIL), "the rail still there");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        use(helper, player, new BlockPos(3, 4, 3));
        TiedLoadEntity load = TiedLoads.at(level, helper.absolutePos(new BlockPos(3, 2, 3)));
        check(helper, carts.get(0).isRemoved() && near(helper, Minecart.class).size() == 1 && load != null && load.carried() != null
                && holds(helper, load.carried(), Items.EMERALD) == 5, "and lifted out of it");
        helper.succeed();
    }

    /** A single chest named "Pantry", locked, with {@code emeralds} in it, as a carrier would have taken it from the world. */
    private static CarriedBlock pantry(GameTestHelper helper, BlockPos at, int emeralds) {
        ServerLevel level = helper.getLevel();
        helper.setBlock(at, Blocks.CHEST);
        ChestBlockEntity chest = helper.getBlockEntity(at, ChestBlockEntity.class);
        try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(com.mojang.logging.LogUtils.getLogger())) {
            TagValueOutput named = TagValueOutput.createWithContext(reporter, level.registryAccess());
            named.putString("CustomName", Component.Serializer.toJson(Component.literal("Pantry"), level.registryAccess()));
            named.putString("Lock", "Hook"); // PORT: 1.21.1's lock is the name of what opens it
            ValueIO.loadCustomOnly(chest, TagValueInput.create(reporter, level.registryAccess(), named.buildResult()));
        }
        chest.setItem(7, new ItemStack(Items.EMERALD, emeralds));
        return Carrying.take(level, helper.absolutePos(at), null).orElseThrow();
    }

    private static CompoundTag data(CarriedBlock carried) {
        return carried.parts().get(0).data();
    }

    /**
     * An add-on's carrier (nookTechnology's Hand Truck; the user, 2026-12-18): a chest put into a plain boat and taken out
     * again with no rope about, the rider, lead and name staying with the boat, the chest's name and lock going with it.
     */
    private static void carrier(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = player(helper, new ArrayList<>());
        player.setYRot(90); // west: the chest taken out faces east, to them
        CarriedBlock chest = pantry(helper, new BlockPos(5, 1, 5), 6);
        Boat boat = vehicle(helper, EntityType.BOAT, new BlockPos(3, 1, 3));
        boat.setVariant(Boat.Type.BAMBOO); // PORT: 1.21.1's raft is a boat's wood
        boat.setCustomName(Component.literal("Kept"));
        Pig pig = helper.spawn(EntityType.PIG, new BlockPos(3, 1, 3));
        pig.startRiding(boat, true);
        Pig holder = helper.spawn(EntityType.PIG, new BlockPos(1, 1, 1));
        boat.setLeashedTo(holder, true);
        check(helper, ChestVehicles.mayPutIn(level, boat, chest, player) && ChestVehicles.putIn(level, boat, chest, player), "put in");
        List<ChestBoat> made = near(helper, ChestBoat.class);
        check(helper, boat.isRemoved() && made.size() == 1 && made.get(0).getType() == EntityType.CHEST_BOAT && made.get(0).getVariant().isRaft(), "a chest raft: " + made);
        ChestBoat raft = made.get(0);
        check(helper, holds(raft, Items.EMERALD) == 6 && raft.getItem(7).is(Items.EMERALD) && !ChestVehicles.isTied(raft), "its emeralds where they were, not tied");
        check(helper, pig.getVehicle() == raft && "Kept".equals(raft.getCustomName().getString()) && raft.getLeashHolder() == holder,
                "rider, name and lead with the raft");
        check(helper, ChestVehicles.mayTakeOut(level, raft, player), "may be taken out");
        CarriedBlock back = ChestVehicles.takeOut(level, raft, player).orElseThrow();
        check(helper, back.state().is(Blocks.CHEST) && back.state().getValue(ChestBlock.FACING) == Direction.EAST && holds(helper, back, Items.EMERALD) == 6,
                "taken out: a chest facing them, its emeralds in it, " + back.state());
        check(helper, data(back).get("CustomName").equals(data(chest).get("CustomName")) && data(chest).get("Lock") != null
                && data(chest).get("Lock").equals(data(back).get("Lock")), "its name and lock with it: " + data(back));
        List<Boat> plain = near(helper, Boat.class);
        check(helper, raft.isRemoved() && plain.size() == 1 && plain.get(0).getType() == EntityType.BOAT && plain.get(0).getVariant().isRaft() && pig.getVehicle() == plain.get(0)
                && "Kept".equals(plain.get(0).getCustomName().getString()) && plain.get(0).getLeashHolder() == holder, "a plain raft, rider, name and lead kept");
        check(helper, plain.get(0).getExistingDataOrNull(ChestVehicles.EXTRA) == null && plain.get(0).getExistingDataOrNull(ChestVehicles.TIED) == null,
                "nothing of the chest left on it");
        check(helper, near(helper, ItemEntity.class).isEmpty() && near(helper, TiedLoadEntity.class).isEmpty(), "nothing dropped, no load made");
        // set down, a chest as any: locked, named
        check(helper, Carrying.put(level, helper.absolutePos(new BlockPos(5, 1, 5)), net.minecraft.world.level.block.Rotation.NONE, back, null).placed()
                && "Pantry".equals(helper.getBlockEntity(new BlockPos(5, 1, 5), ChestBlockEntity.class).getCustomName().getString()), "set down with its name");
        helper.succeed();
    }

    /** A chest minecart never opened: its loot table goes with the chest, and into another cart, still to open. */
    private static void carrierLoot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        helper.setBlock(new BlockPos(3, 1, 3), Blocks.RAIL);
        MinecartChest cart = vehicle(helper, EntityType.CHEST_MINECART, new BlockPos(3, 1, 3));
        var loot = net.minecraft.world.level.storage.loot.BuiltInLootTables.ABANDONED_MINESHAFT;
        cart.setLootTable(loot);
        cart.setLootTableSeed(42);
        CarriedBlock chest = ChestVehicles.takeOut(level, cart, null).orElseThrow();
        check(helper, Nbt.getStringOr(data(chest), "LootTable", "").equals(loot.location().toString()) && !data(chest).contains("Items"),
                "taken out unopened: " + data(chest));
        List<Minecart> plain = near(helper, Minecart.class);
        check(helper, cart.isRemoved() && plain.size() == 1 && ChestVehicles.putIn(level, plain.get(0), chest, null), "a plain cart, and the chest into it");
        List<MinecartChest> again = near(helper, MinecartChest.class);
        check(helper, again.size() == 1 && loot.equals(again.get(0).getLootTable()) && again.get(0).getLootTableSeed() == 42,
                "its loot table still to open: " + again);
        check(helper, helper.getBlockState(new BlockPos(3, 1, 3)).is(Blocks.RAIL), "the rail still there");
        helper.succeed();
    }

    /** A boat's chest goes however much it holds, as a block does (the user, 2026-12-19): by the rope and by an add-on's carrier. */
    private static void anySize(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<Component> said = new ArrayList<>();
        ServerPlayer player = player(helper, said);
        ChestBoat boat = vehicle(helper, EntityType.CHEST_BOAT, new BlockPos(3, 1, 3));
        CarryTests.fillWithFullShulkers(boat);
        List<ItemStack> were = boat.getItemStacks().stream().map(ItemStack::copy).toList();
        player.setShiftKeyDown(true);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ROPE.get(), 2));
        click(player, boat);
        check(helper, ChestVehicles.isTied(boat) && player.getMainHandItem().getCount() == 1 && said.isEmpty(), "tied by hand, nothing to say: " + said);
        check(helper, ChestVehicles.liftOut(level, boat, helper.absolutePos(new BlockPos(3, 3, 3)), player), "lifted out");
        TiedLoadEntity load = TiedLoads.at(level, helper.absolutePos(new BlockPos(3, 3, 3)));
        check(helper, load != null && load.carried().bytes() > 4 * CarriedBlock.MAX_BYTES, "a load with all of it");
        Boat plain = near(helper, Boat.class).get(0);
        check(helper, ChestVehicles.loadInto(level, load, plain, helper.absolutePos(new BlockPos(3, 3, 3))), "let back in");
        ChestBoat again = near(helper, ChestBoat.class).get(0);
        ChestVehicles.untie(level, again);
        // and by a carrier with no rope
        check(helper, ChestVehicles.mayTakeOut(level, again, player) && said.isEmpty(), "a carrier may take it: " + said);
        CarriedBlock chest = ChestVehicles.takeOut(level, again, player).orElseThrow();
        check(helper, ChestVehicles.putIn(level, near(helper, Boat.class).get(0), chest, player), "and put it in");
        List<ItemStack> now = near(helper, ChestBoat.class).get(0).getItemStacks();
        for (int i = 0; i < were.size(); i++) {
            check(helper, ItemStack.matches(were.get(i), now.get(i)), "slot " + i + " as it was");
        }
        check(helper, near(helper, ItemEntity.class).isEmpty() && near(helper, TiedLoadEntity.class).isEmpty(), "nothing dropped, no load left");
        helper.succeed();
    }

    /** What a carrier may not take or put in: told why, nothing changed. */
    private static void carrierRefused(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<Component> said = new ArrayList<>();
        ServerPlayer player = player(helper, said);
        // out: a plain boat, a tied chest
        Boat boat = vehicle(helper, EntityType.BOAT, new BlockPos(2, 1, 2));
        notOut(helper, boat, player, said, "message.nookworks.tied_load.no_plain_vehicle");
        ChestBoat chestBoat = vehicle(helper, EntityType.CHEST_BOAT, new BlockPos(5, 1, 2));
        chestBoat.setItem(0, new ItemStack(Items.DIAMOND, 3));
        ChestVehicles.tie(level, chestBoat, null);
        notOut(helper, chestBoat, player, said, "message.nookworks.tied_load.tied");
        check(helper, ChestVehicles.isTied(chestBoat) && holds(chestBoat, Items.DIAMOND) == 3, "still tied, its diamonds in it");
        ChestVehicles.untie(level, chestBoat);
        chestBoat.clearChestVehicleContent();
        // in: anything but one plain chest; a vehicle with a chest already; both seats taken; a cart ridden
        CarriedBlock chest = pantry(helper, new BlockPos(5, 1, 6), 6);
        helper.setBlock(new BlockPos(5, 1, 6), Blocks.BARREL);
        CarriedBlock barrel = Carrying.take(level, helper.absolutePos(new BlockPos(5, 1, 6)), null).orElseThrow();
        helper.setBlock(new BlockPos(5, 1, 6), Blocks.TRAPPED_CHEST);
        CarriedBlock trapped = Carrying.take(level, helper.absolutePos(new BlockPos(5, 1, 6)), null).orElseThrow();
        helper.setBlock(new BlockPos(5, 1, 6), Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE, ChestType.LEFT));
        helper.setBlock(new BlockPos(6, 1, 6), Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE, ChestType.RIGHT));
        CarriedBlock large = Carrying.take(level, helper.absolutePos(new BlockPos(5, 1, 6)), null).orElseThrow();
        check(helper, large.parts().size() == 2, "a large chest, both halves");
        for (CarriedBlock other : List.of(barrel, trapped, large)) {
            notIn(helper, boat, other, player, said, "message.nookworks.tied_load.not_one_chest");
        }
        notIn(helper, chestBoat, chest, player, said, "message.nookworks.tied_load.no_chest_vehicle");
        Pig front = helper.spawn(EntityType.PIG, new BlockPos(2, 1, 2));
        Pig back = helper.spawn(EntityType.PIG, new BlockPos(2, 1, 2));
        front.startRiding(boat, true);
        back.startRiding(boat, true);
        notIn(helper, boat, chest, player, said, "message.nookworks.tied_load.boat_full");
        check(helper, boat.getPassengers().size() == 2, "both riders still in it");
        helper.setBlock(new BlockPos(2, 1, 5), Blocks.RAIL);
        Entity cart = vehicle(helper, EntityType.MINECART, new BlockPos(2, 1, 5));
        back.stopRiding();
        back.startRiding(cart, true);
        notIn(helper, cart, chest, player, said, "message.nookworks.tied_load.cart_ridden");
        // a chest whose data cannot be read is not let in empty: its carrier keeps it
        CompoundTag broken = data(chest);
        broken.putString("id", "nookworks:no_such_thing");
        CarriedBlock unread = new CarriedBlock(List.of(new CarriedBlock.Part(BlockPos.ZERO, chest.state(), broken)));
        check(helper, !ChestVehicles.putIn(level, boat, unread, null) && !boat.isRemoved(), "not to be read: not put in");
        helper.succeed();
    }

    private static void notOut(GameTestHelper helper, Entity vehicle, ServerPlayer player, List<Component> said, String key) {
        said.clear();
        check(helper, !ChestVehicles.mayTakeOut(helper.getLevel(), vehicle, player) && saidKey(said, key), vehicle + ": refused, said " + key + ", was " + said);
        said.clear();
        check(helper, ChestVehicles.takeOut(helper.getLevel(), vehicle, player).isEmpty() && !vehicle.isRemoved() && said.isEmpty(),
                vehicle + ": not taken, left as it was, nothing more said");
    }

    private static void notIn(GameTestHelper helper, Entity vehicle, CarriedBlock chest, ServerPlayer player, List<Component> said, String key) {
        said.clear();
        check(helper, !ChestVehicles.mayPutIn(helper.getLevel(), vehicle, chest, player) && saidKey(said, key), vehicle + ": refused, said " + key + ", was " + said);
        check(helper, !ChestVehicles.putIn(helper.getLevel(), vehicle, chest, player) && !vehicle.isRemoved(), vehicle + ": not put in, left as it was");
    }

    /** Another's claim is asked where the chest is; a swap the world refuses leaves the vehicle and its chest as they were. */
    private static void carrierClaims(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<Component> said = new ArrayList<>();
        ServerPlayer player = player(helper, said);
        ChestBoat full = vehicle(helper, EntityType.CHEST_BOAT, new BlockPos(2, 1, 2));
        full.setItem(0, new ItemStack(Items.DIAMOND, 3));
        Boat plain = vehicle(helper, EntityType.BOAT, new BlockPos(5, 1, 5));
        CarriedBlock chest = pantry(helper, new BlockPos(2, 1, 6), 6);
        BlockPos fullCell = ChestVehicles.chestCell(full);
        BlockPos plainCell = ChestVehicles.chestCell(plain);
        Consumer<BreakEvent> breaking = event -> {
            if (event.getPos().equals(fullCell)) {
                event.setCanceled(true);
            }
        };
        Consumer<BlockEvent.EntityPlaceEvent> placing = event -> {
            if (event.getPos().equals(plainCell)) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(BreakEvent.class, breaking);
        NeoForge.EVENT_BUS.addListener(BlockEvent.EntityPlaceEvent.class, placing);
        try {
            notOut(helper, full, player, said, "message.nookworks.carry.not_yours");
            notIn(helper, plain, chest, player, said, "message.nookworks.carry.not_here");
            check(helper, ChestVehicles.takeOut(level, full, null).isEmpty() && !ChestVehicles.putIn(level, plain, chest, null), "nor for nobody known");
        } finally {
            NeoForge.EVENT_BUS.unregister(breaking);
            NeoForge.EVENT_BUS.unregister(placing);
        }
        Pig pig = helper.spawn(EntityType.PIG, new BlockPos(2, 1, 2));
        pig.startRiding(full, true);
        Consumer<EntityJoinLevelEvent> refuse = event -> {
            if (event.getEntity() instanceof Boat) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, refuse);
        try {
            check(helper, ChestVehicles.takeOut(level, full, player).isEmpty() && !ChestVehicles.putIn(level, plain, chest, player), "the world refuses the new boat");
        } finally {
            NeoForge.EVENT_BUS.unregister(refuse);
        }
        check(helper, !full.isRemoved() && holds(full, Items.DIAMOND) == 3 && pig.getVehicle() == full && !plain.isRemoved(), "both boats as they were, chest, rider and all");
        check(helper, ChestVehicles.takeOut(level, full, player).isPresent() && ChestVehicles.putIn(level, plain, chest, player), "and with nothing in the way, both go");
        helper.succeed();
    }

    /**
     * A chest boat on a lead to a fence, the only thing on that post: its chest taken out and put back, the boat is still
     * moored (the old boat let go first took the fence's knot away on 26.3, and the lead lay in the water: the review before
     * 1.15.0). PORT: 26.3's test leads a pig by the boat too; 1.21.1 ties no lead to a boat.
     */
    private static void moored(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos post = new BlockPos(1, 1, 3);
        helper.setBlock(post, Blocks.OAK_FENCE);
        ChestBoat boat = vehicle(helper, EntityType.CHEST_BOAT, new BlockPos(3, 1, 3));
        var knot = net.minecraft.world.entity.decoration.LeashFenceKnotEntity.getOrCreateKnot(level, helper.absolutePos(post));
        boat.setLeashedTo(knot, true);
        CarriedBlock chest = ChestVehicles.takeOut(level, boat, null).orElseThrow();
        helper.runAfterDelay(10, () -> {
            Boat plain = near(helper, Boat.class).get(0);
            moored(helper, plain, knot, "its chest out");
            check(helper, ChestVehicles.putIn(level, plain, chest, null), "put back");
            helper.runAfterDelay(10, () -> {
                moored(helper, near(helper, Boat.class).get(0), knot, "its chest back in");
                helper.succeed();
            });
        });
    }

    private static void moored(GameTestHelper helper, Boat boat, Entity knot, String when) {
        check(helper, !knot.isRemoved() && boat.getLeashHolder() == knot, when + ": moored still, to " + boat.getLeashHolder());
        check(helper, dropped(helper, Items.LEAD) == 0, when + ": no lead dropped");
    }

    /** What our machines' way out finds at a chest minecart: its 27 slots, and tied, a chest that takes and gives nothing. */
    private static void machines(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rail = new BlockPos(3, 1, 3);
        helper.setBlock(rail, Blocks.RAIL);
        MinecartChest cart = vehicle(helper, EntityType.CHEST_MINECART, rail);
        cart.setItem(0, new ItemStack(Items.DIAMOND, 2));
        var open = dev.nookworks.machine.MachineIO.itemsAt(level, helper.absolutePos(rail), Direction.UP);
        check(helper, open != null && open.size() == 27, "untied: its slots");
        ChestVehicles.tie(level, cart, null);
        var tied = dev.nookworks.machine.MachineIO.itemsAt(level, helper.absolutePos(rail), Direction.UP);
        check(helper, tied != null && tied.size() == 0, "tied: something there, with no room, so what would go in waits: " + tied);
        helper.succeed();
    }

    /**
     * Another mod's machine that asks NeoForge for a container finds one with no room at a tied chest minecart, not none: Nook
     * Technology 1.6.0 waits at the first, and with none sets down beside it what it would have put in. To vanilla's own there
     * is none, as ever: a dropper throws its thing out, and a hopper under the cart takes up what lies there.
     */
    private static void othersMachines(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rail = new BlockPos(3, 2, 3);
        BlockPos dropper = rail.west();
        helper.setBlock(rail.below(), Blocks.HOPPER);
        helper.setBlock(rail, Blocks.RAIL);
        helper.setBlock(rail.east(), Blocks.GLASS);
        helper.setBlock(dropper, Blocks.DROPPER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST));
        helper.getBlockEntity(dropper, DispenserBlockEntity.class).setItem(0, new ItemStack(Items.EMERALD));
        MinecartChest cart = vehicle(helper, EntityType.CHEST_MINECART, rail);
        cart.setItem(0, new ItemStack(Items.DIAMOND, 2));
        Vec3 at = Vec3.atCenterOf(helper.absolutePos(rail));
        check(helper, VanillaInventoryCodeHooks.getEntityContainerOrHandler(level, at.x, at.y, at.z, Direction.UP).container() == cart
                && HopperBlockEntity.getContainerAt(level, helper.absolutePos(rail)) == cart,
                "untied: the cart, to both (the control)");
        ChestVehicles.tie(level, cart, null);
        var found = VanillaInventoryCodeHooks.getEntityContainerOrHandler(level, at.x, at.y, at.z, Direction.UP);
        check(helper, found.container() == null && found.itemHandler() != null && found.itemHandler().size() == 0,
                "tied, another mod's machine finds a container with no room: " + found);
        check(helper, HopperBlockEntity.getContainerAt(level, helper.absolutePos(rail)) == null, "and a dropper finds none");
        helper.setBlock(dropper.above(), Blocks.REDSTONE_BLOCK);
        helper.spawnItem(Items.GOLD_INGOT, 3.5F, 2.2F, 3.5F);
        helper.runAfterDelay(60, () -> {
            HopperBlockEntity hopper = helper.getBlockEntity(rail.below(), HopperBlockEntity.class);
            check(helper, helper.getBlockEntity(dropper, DispenserBlockEntity.class).isEmpty(), "the dropper threw its emerald out");
            check(helper, holds(cart, Items.DIAMOND) == 2 && holds(cart, Items.EMERALD) == 0, "nothing went into the chest, nor out of it");
            check(helper, hopper.countItem(Items.DIAMOND) == 0 && hopper.countItem(Items.GOLD_INGOT) == 1, "the hopper took up what lay there");
            check(helper, hopper.countItem(Items.EMERALD) + dropped(helper, Items.EMERALD) == 1, "and the emerald is there once");
            helper.succeed();
        });
    }

    /**
     * A tied chest minecart does not open to a click with a lead in hand (a cart takes none); a chest boat's chest open as
     * it is tied closes.
     */
    private static void noScreen(GameTestHelper helper) {
        List<Component> said = new ArrayList<>();
        ServerPlayer player = player(helper, said);
        BlockPos rail = new BlockPos(5, 1, 5);
        helper.setBlock(rail, Blocks.RAIL);
        MinecartChest cart = vehicle(helper, EntityType.CHEST_MINECART, rail);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LEAD));
        click(player, cart);
        check(helper, player.containerMenu != player.inventoryMenu, "untied, a click with a lead opens it: this test sees it open");
        player.closeContainer();
        ChestVehicles.tie(helper.getLevel(), cart, null);
        click(player, cart);
        check(helper, player.containerMenu == player.inventoryMenu && saidKey(said, "message.nookworks.tied_load.tied"), "tied, it does not, and says so");
        for (Entity vehicle : new Entity[] {vehicle(helper, EntityType.CHEST_BOAT, new BlockPos(2, 1, 2)), cart}) {
            ChestVehicles.untie(helper.getLevel(), vehicle);
            player.moveTo(vehicle.getX(), vehicle.getY() + 1, vehicle.getZ());
            player.openMenu((net.minecraft.world.MenuProvider) vehicle);
            check(helper, player.containerMenu != player.inventoryMenu && player.containerMenu.stillValid(player), "open in a player's hands: " + vehicle);
            ChestVehicles.tie(helper.getLevel(), vehicle, null);
            check(helper, !player.containerMenu.stillValid(player), "tied, the open screen closes: " + vehicle);
            player.closeContainer();
            player.openMenu((net.minecraft.world.MenuProvider) vehicle);
            check(helper, player.containerMenu == player.inventoryMenu, "and none opens, however asked: " + vehicle);
        }
        helper.succeed();
    }

    /**
     * Tying, untying and tying a rope on ask whose the chest is, as taking it out does; and a mod that refuses the click
     * itself, however late it is heard among the usual ones, is heard before anything is tied.
     */
    private static void tieClaims(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<Component> said = new ArrayList<>();
        ServerPlayer player = player(helper, said);
        player.setShiftKeyDown(true);
        ropeDown(helper, 3, 3, 4, 2);
        ChestBoat boat = vehicle(helper, EntityType.CHEST_BOAT, new BlockPos(3, 1, 3));
        BlockPos cell = ChestVehicles.chestCell(boat);
        Consumer<BreakEvent> breaking = event -> {
            if (event.getPos().equals(cell)) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(BreakEvent.class, breaking);
        try {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ROPE.get(), 2));
            click(player, boat);
            check(helper, !ChestVehicles.isTied(boat) && player.getMainHandItem().getCount() == 2 && saidKey(said, "message.nookworks.tied_load.not_yours"),
                    "another's boat: not tied, no rope used, told why");
            boat.setData(ChestVehicles.TIED, new ChestVehicles.Tied(true, java.util.Optional.empty())); // its owner's rope
            use(helper, player, new BlockPos(3, 4, 3));
            check(helper, ChestVehicles.rope(boat).isEmpty(), "nor a rope tied on to it");
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            click(player, boat);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
            click(player, boat);
            check(helper, ChestVehicles.isTied(boat) && player.getMainHandItem().getDamageValue() == 0 && dropped(helper, ModItems.ROPE.get()) == 0,
                    "nor untied, by hand or with shears");
        } finally {
            NeoForge.EVENT_BUS.unregister(breaking);
        }
        Consumer<net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract> clicking = event -> {
            if (event.getTarget() == boat) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract.class, clicking);
        try {
            click(player, boat);
            check(helper, ChestVehicles.isTied(boat), "the click refused by a mod registered after ours: still tied");
        } finally {
            NeoForge.EVENT_BUS.unregister(clicking);
        }
        click(player, boat);
        check(helper, !ChestVehicles.isTied(boat), "and with nobody against it, untied");
        helper.succeed();
    }

    /** A boat in a claim whose chest rides over its edge, half a block behind: nothing is taken from it, tied or let in by a stranger. */
    private static void overTheEdge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<Component> said = new ArrayList<>();
        ServerPlayer player = player(helper, said);
        ChestBoat full = vehicle(helper, EntityType.CHEST_BOAT, new BlockPos(2, 1, 2));
        Boat plain = vehicle(helper, EntityType.BOAT, new BlockPos(5, 1, 5));
        CarriedBlock chest = pantry(helper, new BlockPos(2, 1, 6), 6);
        List<BlockPos> hulls = List.of(full.blockPosition(), plain.blockPosition());
        check(helper, !hulls.get(0).equals(ChestVehicles.chestCell(full)) && !hulls.get(1).equals(ChestVehicles.chestCell(plain)), "each chest is in the cell behind its boat");
        Consumer<BreakEvent> breaking = event -> {
            if (hulls.contains(event.getPos())) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(BreakEvent.class, breaking);
        try {
            notOut(helper, full, player, said, "message.nookworks.carry.not_yours");
            notIn(helper, plain, chest, player, said, "message.nookworks.carry.not_here");
            player.setShiftKeyDown(true);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ROPE.get()));
            click(player, full);
            check(helper, !ChestVehicles.isTied(full) && !ChestVehicles.mayTakeOut(level, full, helper.absolutePos(new BlockPos(2, 3, 2)), player)
                    && !ChestVehicles.mayLoadThere(level, plain, player), "nor tied, craned out or let in by rope");
        } finally {
            NeoForge.EVENT_BUS.unregister(breaking);
        }
        check(helper, ChestVehicles.takeOut(level, full, player).isPresent() && ChestVehicles.putIn(level, plain, chest, player), "with no claim there, both go");
        helper.succeed();
    }

    /**
     * A chest is not lifted out into someone in the cell it comes to (one clinging to the rope's end), the boat's own
     * rider aside; and one hanging is not let down into a boat through a block pushed into its cell.
     */
    private static void inTheWay(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<Component> said = new ArrayList<>();
        ServerPlayer player = player(helper, said);
        ropeDown(helper, 3, 3, 4, 2);
        ChestBoat boat = vehicle(helper, EntityType.CHEST_BOAT, new BlockPos(3, 1, 3));
        Pig rider = helper.spawn(EntityType.PIG, new BlockPos(3, 1, 3));
        rider.startRiding(boat, true);
        ChestVehicles.tie(level, boat, null);
        BlockPos end = helper.absolutePos(new BlockPos(3, 2, 3));
        check(helper, ChestVehicles.rope(boat).filter(end::equals).isPresent(), "tied on to the rope over it");
        Pig clinging = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 2, 3));
        clinging.setNoGravity(true);
        check(helper, !ChestVehicles.mayLiftOut(level, player, end, boat) && saidKey(said, "message.nookworks.tied_load.no_room"), "one at the rope's end is in the way");
        use(helper, player, new BlockPos(3, 4, 3));
        check(helper, !boat.isRemoved() && TiedLoads.at(level, end) == null, "so pulled up, nothing comes out");
        clinging.discard();
        use(helper, player, new BlockPos(3, 4, 3));
        TiedLoadEntity load = TiedLoads.at(level, end);
        check(helper, boat.isRemoved() && load != null, "with them gone, it does");
        // a piston pushes a block into the hanging chest's cell
        said.clear();
        helper.setBlock(new BlockPos(3, 2, 3), Blocks.GOLD_BLOCK);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ROPE.get(), 2));
        use(helper, player, new BlockPos(3, 4, 3));
        check(helper, helper.getBlockState(new BlockPos(3, 2, 3)).is(Blocks.GOLD_BLOCK) && !load.isRemoved() && player.getMainHandItem().getCount() == 2
                && saidKey(said, "message.nookworks.rope.no_lower"), "the block in the rope's way stays, the chest not let down");
        helper.setBlock(new BlockPos(3, 2, 3), Blocks.AIR);
        use(helper, player, new BlockPos(3, 4, 3));
        check(helper, load.isRemoved() && near(helper, ChestBoat.class).size() == 1, "with it gone, the chest goes into the boat");
        helper.succeed();
    }

    /** Another mod's chest boat with more room than a chest: what is past it would be lost, so its chest stays in it. */
    private static void roomier(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<Component> said = new ArrayList<>();
        ServerPlayer player = player(helper, said);
        var big = new ChestBoat(EntityType.CHEST_BOAT, level) {
            private final net.minecraft.core.NonNullList<ItemStack> stacks = net.minecraft.core.NonNullList.withSize(54, ItemStack.EMPTY);

            @Override
            public int getContainerSize() {
                return 54;
            }

            @Override
            public net.minecraft.core.NonNullList<ItemStack> getItemStacks() {
                return this.stacks;
            }
        };
        Vec3 at = helper.absoluteVec(new Vec3(3.5, 1, 3.5));
        big.moveTo(at.x, at.y, at.z, 0, 0);
        level.addFreshEntity(big);
        big.setItem(50, new ItemStack(Items.DIAMOND, 4));
        notOut(helper, big, player, said, "message.nookworks.tied_load.no_plain_vehicle");
        check(helper, !big.isRemoved() && big.getItem(50).getCount() == 4, "as it was, its diamonds past the 27th slot in it");
        helper.succeed();
    }
}

package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import dev.nookworks.Nookworks;
import dev.nookworks.sorter.SorterBlockEntity;
import dev.nookworks.sorter.SorterMenu;
import dev.nookworks.storage.StorageBlockEntity;
import dev.nookworks.storage.StorageInventory;
import dev.nookworks.storage.StorageMenu;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import dev.nookworks.port.transfer.ItemResource;

/**
 * Every container screen of ours clicked at random, as a client - a modified one too - may click it: every kind of
 * click (plain, shift, number keys, the off-hand key, Q, drags, double-clicks, the creative middle click) on every slot
 * with every button number, and the screen's buttons with ids of every sort, by two players at once at the same block.
 * After each click the things in the block, in both players' inventories, on their cursors and thrown on the floor
 * are counted: none may be made, none may vanish, no player's stack may be larger than a stack. Then the block is
 * broken under the open screens: they are no longer valid, and what it held and what the screens' own slots held
 * is on the floor or back with the players.
 */
final class MenuFuzzTests {
    private MenuFuzzTests() {}

    /** The blocks with a screen that holds things, by id. */
    private static final List<String> BLOCKS = List.of("crate", "iron_storage_barrel", "netherite_storage_barrel", "item_sorter",
            "precision_sorter", "printing_press", "repair_box", "magnet_chest", "spawn_egg_brewer", "trading_counter", "planter",
            "generator", "diesel_generator", "crusher", "stone_maker", "sifter", "retort", "stirring_tank", "distiller",
            "electric_furnace", "electrolytic_cell", "barter_terminal", "compressor", "recycler");
    /** Blocks whose things stay inside their item when broken: what lies on the floor is not counted for them. */
    private static final Set<String> KEEPS_CONTENTS = Set.of("crate", "iron_storage_barrel", "netherite_storage_barrel",
            "minecraft:shulker_box");

    private static final int ROUNDS = Integer.getInteger("nookworks.menuFuzzRounds", 6);
    private static final int CLICKS = 500;

    static void register() {
        for (String id : BLOCKS) {
            test("menu_fuzz_" + id, 200, helper -> fuzz(helper, id, false));
        }
        test("menu_fuzz_repair_box_pair", 200, helper -> fuzz(helper, "repair_box", true));
        test("payloads_a_client_makes_up_change_nothing", MenuFuzzTests::madeUpPayloads);
        test("menus_send_what_their_screens_need", MenuFuzzTests::sendsWhatScreensNeed);
        // vanilla's own, which the Sort button sorts (ChestSorting)
        test("menu_fuzz_vanilla_barrel", 200, helper -> fuzz(helper, "minecraft:barrel", false));
        test("menu_fuzz_vanilla_chest_pair", 200, helper -> fuzz(helper, "minecraft:chest", true));
        test("menu_fuzz_vanilla_shulker_box", 200, helper -> fuzz(helper, "minecraft:shulker_box", false));
    }

    /**
     * The screens whose client side needs more than their slots send it with the menu ({@code DataMenuProvider}), the way
     * both NeoForge 26.3 and 26.4 take it (26.4's betas took away {@code openMenu(provider, data)}): a machine its layout,
     * a Repair Box whether it is one of a pair. A barrel, which needs nothing more, sends nothing (the control).
     */
    private static void sendsWhatScreensNeed(GameTestHelper helper) {
        BlockPos pos = new BlockPos(3, 1, 3);
        for (String id : List.of("crusher", "repair_box", "minecraft:barrel")) {
            Block block = BuiltInRegistries.BLOCK.get(id.contains(":") ? net.minecraft.resources.ResourceLocation.parse(id) : Nookworks.id(id));
            helper.setBlock(pos, block);
            Fuzzer player = player(helper, pos);
            player.getInventory().setItem(player.getInventory().selected, ItemStack.EMPTY);
            var hit = new BlockHitResult(Vec3.atCenterOf(helper.absolutePos(pos)), Direction.UP, helper.absolutePos(pos), false);
            helper.getLevel().getBlockState(helper.absolutePos(pos)).useWithoutItem(helper.getLevel(), player, hit);
            check(helper, player.containerMenu != player.inventoryMenu, id + ": no screen opened");
            BlockEntity entity = helper.getLevel().getBlockEntity(helper.absolutePos(pos));
            var read = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.wrappedBuffer(player.sent));
            switch (id) {
                case "crusher" -> check(helper, player.sent.length > 0 && entity instanceof dev.nookworks.machine.MachineInfo machine
                        && read.readVarInt() == machine.layout().ordinal(), "the Crusher's screen sent its layout: " + player.sent.length + " bytes");
                case "repair_box" -> check(helper, player.sent.length > 0 && read.readVarInt() == 1,
                        "the Repair Box's screen sent that it is one box: " + player.sent.length + " bytes");
                default -> check(helper, player.sent.length == 0, "the control: a barrel's screen sends nothing more, " + player.sent.length + " bytes");
            }
            player.closeContainer();
        }
        helper.succeed();
    }

    /**
     * What a modified client may send of our own payloads, with numbers no screen of ours sends: a lodestone renamed
     * from across the world, out of the world or where nothing is loaded; a photo of the wrong size, and photos asked
     * for by numbers never given out; a recipe picked, a grid asked for again, a chest sorted and a ghost dropped in a
     * menu that is not open, or is not that kind of menu; a wand stepped with no wand in hand. Nothing throws, nothing
     * changes.
     */
    private static void madeUpPayloads(GameTestHelper helper) {
        BlockPos stone = new BlockPos(3, 1, 3);
        helper.setBlock(stone, net.minecraft.world.level.block.Blocks.LODESTONE);
        Fuzzer player = player(helper, stone);
        player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
        var server = helper.getLevel().getServer();
        BlockPos here = helper.absolutePos(stone);
        for (BlockPos pos : List.of(here.offset(40, 0, 0), new BlockPos(29_999_999, 64, 29_999_999), new BlockPos(here.getX(), -5000, here.getZ()),
                new BlockPos(here.getX(), 5000, here.getZ()), new BlockPos(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE),
                here.above())) {
            check(helper, !dev.nookworks.pearl.LodestoneNames.rename(player, pos, "x".repeat(200)), "a lodestone renamed at " + pos);
        }
        check(helper, dev.nookworks.pearl.LodestoneNames.rename(player, here, "Home"), "the control: the lodestone at hand is renamed");
        int next = dev.nookworks.photo.Photos.nextNumber(server);
        for (byte[] pixels : List.of(new byte[0], new byte[1], new byte[dev.nookworks.photo.Photo.BYTES - 1], new byte[dev.nookworks.photo.Photo.BYTES])) {
            check(helper, dev.nookworks.photo.Photos.take(player, pixels) == 0, "a photo taken with no camera in hand");
        }
        check(helper, dev.nookworks.photo.Photos.nextNumber(server) == next, "a photo's number given out");
        int read = dev.nookworks.photo.Photos.readCount(server);
        for (int number : new int[] {0, -1, Integer.MIN_VALUE, Integer.MAX_VALUE, next, next + 1000}) {
            dev.nookworks.photo.Photos.ask(player, number);
            check(helper, dev.nookworks.photo.Photos.get(server, number) == null, "photo " + number + " is there");
        }
        check(helper, dev.nookworks.photo.Photos.readCount(server) == read, "numbers never given out were looked for on the disk");
        for (int containerId : new int[] {0, 1, -1, Integer.MAX_VALUE, player.containerMenu.containerId}) {
            for (int index : new int[] {0, -1, 64, Integer.MAX_VALUE, Integer.MIN_VALUE}) {
                dev.nookworks.inventory.RecipeChoice.pick(player, containerId, index);
                dev.nookworks.inventory.RecipeChoice.showAgain(player, containerId);
                check(helper, !dev.nookworks.inventory.ChestSorting.sortOpen(player, containerId, index, true), "the inventory sorted as a chest");
                check(helper, !dev.nookworks.inventory.GhostSlots.dropped(player, containerId, index, new ItemStack(Items.DIAMOND)),
                        "a ghost dropped into the inventory's own screen");
            }
        }
        for (int steps : new int[] {0, 1, -1, Integer.MAX_VALUE, Integer.MIN_VALUE}) {
            dev.nookworks.item.BuildingWandItem.stepMode(player, player.getMainHandItem(), Integer.signum(steps));
        }
        dev.nookworks.feature.Squinting.set(player, true);
        dev.nookworks.feature.Squinting.set(player, false);
        check(helper, player.getInventory().getItem(0).is(Items.DIAMOND) && player.getInventory().getItem(0).getCount() == 7
                && player.getInventory().getItem(0).getComponentsPatch().isEmpty(), "what the player held changed: " + player.getInventory().getItem(0));
        check(helper, player.dropped.isEmpty(), "something was dropped: " + player.dropped);
        helper.succeed();
    }

    /** A player whose drops are kept in a list, not thrown into the world. */
    private static final class Fuzzer extends ServerPlayer {
        final List<ItemStack> dropped = new ArrayList<>();
        private int opened;

        Fuzzer(MinecraftServer server, net.minecraft.server.level.ServerLevel level, CommonListenerCookie cookie) {
            super(server, level, cookie.gameProfile(), cookie.clientInformation());
        }

        /** What the last screen opened sent along for the client to make its side of the screen. */
        byte[] sent = new byte[0];

        /** A screen opened without telling a client there is none of; what it would send the client kept in {@link #sent}. */
        @Override
        public java.util.OptionalInt openMenu(net.minecraft.world.MenuProvider provider) {
            if (provider == null) {
                return java.util.OptionalInt.empty();
            }
            if (this.containerMenu != this.inventoryMenu) {
                this.doCloseContainer();
            }
            AbstractContainerMenu menu = provider.createMenu(++this.opened, this.getInventory(), this);
            if (menu == null) {
                return java.util.OptionalInt.empty();
            }
            this.sent = net.neoforged.neoforge.common.util.FriendlyByteBufUtil.writeCustomData(
                    buffer -> provider.writeClientSideData(menu, buffer), this.registryAccess());
            this.containerMenu = menu;
            return java.util.OptionalInt.of(this.opened);
        }

        @Override
        public ItemEntity drop(ItemStack stack, boolean around, boolean named) {
            if (!stack.isEmpty()) {
                this.dropped.add(stack.copy());
            }
            return null;
        }
    }

    private static Fuzzer player(GameTestHelper helper, BlockPos by) {
        MinecraftServer server = helper.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        Fuzzer player = new Fuzzer(server, helper.getLevel(), cookie);
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        MockPlayers.takesNeoForgesOwn(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        BlockPos at = helper.absolutePos(by);
        player.moveTo(at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5);
        AfterTest.undo(helper, () -> {
            if (server.getPlayerList().getPlayer(player.getUUID()) == player) {
                server.getPlayerList().remove(player);
            }
        });
        return player;
    }

    private static List<ItemStack> pool() {
        List<ItemStack> pool = new ArrayList<>();
        for (Item item : List.of(Items.COBBLESTONE, Items.DIRT, Items.DIAMOND, Items.IRON_INGOT, Items.GOLD_INGOT, Items.COAL,
                Items.GLASS_BOTTLE, Items.BUCKET, Items.WATER_BUCKET, Items.LAVA_BUCKET, Items.ENDER_PEARL, Items.EGG, Items.PAPER,
                Items.BLAZE_POWDER, Items.SOUL_SOIL, Items.WHEAT_SEEDS, Items.OAK_SAPLING, Items.SAND, Items.GRAVEL, Items.EMERALD,
                Items.RAW_IRON, Items.OAK_LOG, Items.DIAMOND_PICKAXE, Items.IRON_SWORD, Items.BUNDLE, Items.POTION, Items.CARROT,
                Items.GOLD_BLOCK, Items.SNOWBALL, Items.ICE, Items.HONEY_BOTTLE, Items.ROTTEN_FLESH, Items.LEATHER_BOOTS)) {
            pool.add(new ItemStack(item));
        }
        ItemStack worn = new ItemStack(Items.IRON_PICKAXE);
        worn.setDamageValue(40);
        pool.add(worn);
        // everything of ours that is an item on its own: gears, meshes, inks, dusts, bottles, the blocks' items
        for (Item item : BuiltInRegistries.ITEM) {
            if (BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(Nookworks.MODID)) {
                pool.add(new ItemStack(item));
            }
        }
        return pool;
    }

    private static void count(ItemStack stack, long times, Map<Item, Long> into) {
        if (stack.isEmpty()) {
            return;
        }
        // a bucket or bottle of something is its bucket or bottle: the Liquid tab fills and empties them
        Item key = stack.getItem();
        if (dev.nookworks.menu.tab.LiquidTab.fluidIn(stack) != null) {
            key = BuiltInRegistries.ITEM.getKey(key).getPath().contains("bucket") ? Items.BUCKET : Items.GLASS_BOTTLE;
        }
        into.merge(key, stack.getCount() * times, Long::sum);
        var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) {
            bundle.itemsCopy().forEach(inner -> count(inner, stack.getCount() * times, into));
        }
        var held = stack.get(DataComponents.CONTAINER);
        if (held != null) {
            held.nonEmptyItemsCopy().forEach(inner -> count(inner, stack.getCount() * times, into));
        }
    }

    /** Whether slot {@code slot} of {@code menu} shows a copy, not a thing. */
    private static boolean ghost(AbstractContainerMenu menu, Slot slot) {
        return menu instanceof SorterMenu && (slot.index < SorterMenu.GEAR_SLOT || slot.index == SorterMenu.SAMPLE_SLOT
                || slot.index >= SorterMenu.DENY_SLOT && slot.index < SorterMenu.DENY_SLOT + SorterBlockEntity.DENY_SLOTS);
    }

    /** Everything there is: in the block and the screens' own slots, with the players, on their cursors, dropped. */
    private static Map<Item, Long> everything(List<Fuzzer> players, BlockEntity entity, boolean withBlock) {
        Map<Item, Long> all = new HashMap<>();
        Map<Container, Set<Integer>> seen = new IdentityHashMap<>();
        StorageInventory barrel = entity instanceof StorageBlockEntity storage ? storage.inventory() : null;
        if (barrel != null && withBlock) {
            for (int i = 0; i < barrel.size(); i++) {
                ItemResource resource = barrel.getResource(i);
                if (!resource.isEmpty()) {
                    count(resource.toStack(1), barrel.getAmountAsInt(i), all);
                }
            }
        }
        if (withBlock && barrel == null && entity instanceof Container whole && entity.getLevel() != null) {
            List<Container> halves = new ArrayList<>(List.of(whole));
            if (entity.getLevel().getBlockEntity(entity.getBlockPos().east()) instanceof Container other
                    && other.getClass() == whole.getClass()) {
                halves.add(other); // the other half of a pair (nothing else stands east of the block in these tests)
            }
            for (Container half : halves) {
                for (int i = 0; i < half.getContainerSize(); i++) {
                    if (seen.computeIfAbsent(half, c -> new java.util.HashSet<>()).add(i)) {
                        count(half.getItem(i), 1, all);
                    }
                }
            }
        }
        // a stack counted once, however many screens show it: an add-on's slot may be a view made for each screen of
        // one thing the machine holds (nookTechnology's upgrade slot), which two players' screens counted twice
        Set<ItemStack> shown = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        for (Fuzzer player : players) {
            AbstractContainerMenu menu = player.containerMenu;
            for (Slot slot : menu.slots) {
                if (slot.container instanceof Inventory || ghost(menu, slot) || slot instanceof StorageMenu.StorageSlot) {
                    continue;
                }
                // a pair's slots are its two halves', counted above (each screen has a joined container of its own)
                if (slot.container instanceof net.minecraft.world.CompoundContainer) {
                    continue;
                }
                boolean own = !(slot.container instanceof BlockEntity);
                if ((withBlock || own) && seen.computeIfAbsent(slot.container, c -> new java.util.HashSet<>()).add(slot.getContainerSlot())
                        && (slot.getItem().isEmpty() || shown.add(slot.getItem()))) {
                    count(slot.getItem(), 1, all);
                }
            }
            for (ItemStack stack : dev.nookworks.port.core.ContainerItems.of(player.getInventory())) {
                count(stack, 1, all);
            }
            count(menu.getCarried(), 1, all);
            player.dropped.forEach(stack -> count(stack, 1, all));
        }
        return all;
    }

    private static String difference(Map<Item, Long> before, Map<Item, Long> after) {
        StringBuilder out = new StringBuilder();
        Set<Item> items = new java.util.HashSet<>(before.keySet());
        items.addAll(after.keySet());
        for (Item item : items) {
            long a = before.getOrDefault(item, 0L);
            long b = after.getOrDefault(item, 0L);
            if (a != b) {
                out.append(BuiltInRegistries.ITEM.getKey(item)).append(' ').append(a).append("->").append(b).append("; ");
            }
        }
        return out.toString();
    }

    private static void fuzz(GameTestHelper helper, String id, boolean pair) {
        Block block = BuiltInRegistries.BLOCK.getOptional(id.contains(":") ? net.minecraft.resources.ResourceLocation.parse(id) : Nookworks.id(id)).orElse(null);
        check(helper, block != null, "no block " + id);
        List<ItemStack> pool = pool();
        BlockPos pos = new BlockPos(3, 1, 3);
        boolean moved = false; // the control: clicks that never moved a thing would prove nothing
        for (int round = 0; round < ROUNDS; round++) {
            long seed = id.hashCode() * 31L + round + (pair ? 7777 : 0);
            Random random = new Random(seed);
            helper.setBlock(pos, block);
            if (pair) {
                helper.setBlock(pos.east(), block);
                var type = net.minecraft.world.level.block.state.properties.BlockStateProperties.CHEST_TYPE;
                if (block.defaultBlockState().hasProperty(type)) { // a large chest, a pair of Repair Boxes: the two joined
                    helper.setBlock(pos, block.defaultBlockState().setValue(type, net.minecraft.world.level.block.state.properties.ChestType.LEFT));
                    helper.setBlock(pos.east(), block.defaultBlockState().setValue(type, net.minecraft.world.level.block.state.properties.ChestType.RIGHT));
                }
            }
            BlockEntity entity = helper.getLevel().getBlockEntity(helper.absolutePos(pos));
            check(helper, entity != null, id + " has no block entity");
            List<Fuzzer> players = List.of(player(helper, pos), player(helper, pos));
            for (Fuzzer player : players) {
                for (int i = 0; i < 41; i++) {
                    if (random.nextInt(3) != 0 && !(i >= 36 && i < 40)) {
                        ItemStack stack = pool.get(random.nextInt(pool.size())).copy();
                        stack.setCount(1 + random.nextInt(stack.getMaxStackSize()));
                        player.getInventory().setItem(i, stack);
                    }
                }
                var hit = new BlockHitResult(Vec3.atCenterOf(helper.absolutePos(pos)), Direction.UP, helper.absolutePos(pos), false);
                ItemStack inHand = player.getMainHandItem().copy();
                player.getInventory().setItem(player.getInventory().selected, ItemStack.EMPTY);
                helper.getLevel().getBlockState(helper.absolutePos(pos)).useWithoutItem(helper.getLevel(), player, hit);
                player.getInventory().setItem(player.getInventory().selected, inHand);
                check(helper, player.containerMenu != player.inventoryMenu, id + ": a click with an empty hand opens no screen");
            }
            // the block filled as its slots allow, its outputs with anything
            AbstractContainerMenu first = players.getFirst().containerMenu;
            if (entity instanceof StorageBlockEntity storage) {
                StorageInventory barrel = storage.inventory();
                for (int i = 0; i < barrel.size(); i++) {
                    ItemStack stack = pool.get(random.nextInt(pool.size()));
                    ItemResource resource = ItemResource.of(stack);
                    if (random.nextInt(3) == 0 && barrel.isValid(i, resource)) {
                        int most = barrel.tier().slotCapacity(stack.getMaxStackSize());
                        barrel.set(i, resource, random.nextBoolean() ? 1 + random.nextInt(most) : 1 + random.nextInt(Math.min(most, 70)));
                    }
                }
            } else {
                for (Slot slot : first.slots) {
                    if (slot.container instanceof Inventory || ghost(first, slot) || random.nextBoolean()) {
                        continue;
                    }
                    for (int tries = 0; tries < 40; tries++) {
                        ItemStack stack = pool.get(random.nextInt(pool.size())).copy();
                        boolean output = slot.container instanceof BlockEntity && !slot.mayPlace(stack) && tries > 30
                                && stack.getMaxStackSize() > 1 && !stack.has(DataComponents.BUNDLE_CONTENTS);
                        if (slot.mayPlace(stack) || output) {
                            stack.setCount(1 + random.nextInt(Math.max(1, Math.min(stack.getMaxStackSize(), slot.getMaxStackSize(stack)))));
                            slot.container.setItem(slot.getContainerSlot(), stack);
                            break;
                        }
                    }
                }
            }
            Map<Item, Long> before = everything(players, entity, true);
            long withPlayers = players.stream().flatMap(p -> java.util.stream.StreamSupport.stream(
                            dev.nookworks.port.core.ContainerItems.of(p.getInventory()).spliterator(), false))
                    .mapToLong(ItemStack::getCount).sum();
            Deque<String> log = new ArrayDeque<>();
            for (int n = 0; n < CLICKS; n++) {
                Fuzzer player = players.get(random.nextInt(players.size()));
                AbstractContainerMenu menu = player.containerMenu;
                if (menu == player.inventoryMenu || !menu.stillValid(player)) {
                    continue;
                }
                String did = "";
                List<ItemStack> was = new ArrayList<>();
                for (Slot slot : menu.slots) {
                    was.add(slot.getItem().copy());
                }
                try {
                int what = random.nextInt(20);
                if (what == 19 && menu instanceof dev.nookworks.menu.tab.TabbedMenu tabbed) {
                    did = "a second of the tabs";
                    for (int t = 0; t < 20; t++) {
                        tabbed.tabs().tick(player);
                    }
                } else if (what == 18 && dev.nookworks.inventory.ChestSorting.sortable(menu)) {
                    int order = random.nextInt(8) - 2;
                    did = "sort " + order;
                    dev.nookworks.inventory.ChestSorting.sortOpen(player, random.nextInt(9) == 0 ? -1 : menu.containerId, order, random.nextBoolean());
                } else if (what == 18 && menu instanceof dev.nookworks.inventory.GhostSlots) {
                    // an item dragged from JEI's list, as its packet tells it: any slot number, any item
                    int slot = random.nextInt(menu.slots.size() + 40) - 20;
                    ItemStack ghost = pool.get(random.nextInt(pool.size())).copyWithCount(1 + random.nextInt(64));
                    did = "ghost " + slot + " " + ghost;
                    dev.nookworks.inventory.GhostSlots.dropped(player, menu.containerId, slot, ghost);
                } else if (what < 2) {
                    int[] ids = {-5, -4, -3, -2, -1, 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 20, 21, 22, 23, 24, 30, 31, 32, 33, 34, 100, 101,
                            200, 201, 202, 203, 204, 216, 217, 218, -100, -101, -130, -300, -301, -1000, -1001, 4095, 4096, 64, 65, 127, 128,
                            129, 192, random.nextInt(), random.nextInt(400) - 200};
                    int button = ids[random.nextInt(ids.length)];
                    did = "button " + button;
                    menu.clickMenuButton(player, button);
                } else if (what < 4) {
                    // a drag: begun, over a few slots, ended
                    int type = random.nextInt(3);
                    did = "drag " + type;
                    menu.clicked(-999, AbstractContainerMenu.getQuickcraftMask(0, type), ClickType.QUICK_CRAFT, player);
                    for (int k = random.nextInt(6); k > 0; k--) {
                        int slot = random.nextInt(menu.slots.size());
                        did += " " + slot;
                        menu.clicked(slot, AbstractContainerMenu.getQuickcraftMask(1, type), ClickType.QUICK_CRAFT, player);
                    }
                    menu.clicked(-999, AbstractContainerMenu.getQuickcraftMask(2, type), ClickType.QUICK_CRAFT, player);
                } else {
                    int pick = random.nextInt(menu.slots.size() + 2);
                    int slot = pick == menu.slots.size() ? -999 : pick == menu.slots.size() + 1 ? -1 : pick;
                    ClickType input = ClickType.values()[random.nextInt(ClickType.values().length)];
                    if (slot < 0 && (input == ClickType.SWAP || input == ClickType.QUICK_CRAFT)) {
                        continue; // vanilla's own number-key click and drag ask for slot -999 of the menu: not ours to mend
                    }
                    int[] buttons = {0, 0, 0, 1, 1, 2, 3, 4, 5, 6, 7, 8, 9, 40, 40, 41, -1, 127, -128, 36, 39};
                    int button = buttons[random.nextInt(buttons.length)];
                    did = input + " slot " + slot + " button " + button + " carrying " + menu.getCarried();
                    menu.clicked(slot, button, input, player);
                }
                } catch (RuntimeException | Error e) {
                    Throwable cause = e;
                    while (cause.getCause() != null && cause.getCause() != cause) {
                        cause = cause.getCause();
                    }
                    StringBuilder where = new StringBuilder();
                    for (int f = 0; f < Math.min(8, cause.getStackTrace().length); f++) {
                        where.append(" < ").append(cause.getStackTrace()[f]);
                    }
                    check(helper, false, id + " (seed " + seed + ", click " + n + "): " + cause + where + " at " + did + " after " + log);
                }
                // nothing put where the slot would not take it: an output, another machine's kind of thing
                for (Slot slot : menu.slots) {
                    ItemStack is = slot.getItem();
                    ItemStack had = was.get(slot.index);
                    boolean blocks = slot.container instanceof BlockEntity || slot.container instanceof net.minecraft.world.CompoundContainer;
                    if (blocks && !ghost(menu, slot) && !(slot instanceof StorageMenu.StorageSlot) && !is.isEmpty()
                            && (!ItemStack.isSameItemSameComponents(is, had) || is.getCount() > had.getCount())) {
                        // asked with the slot empty: some take a thing only while they hold none (the Stone Maker's bucket)
                        ItemStack out = slot.container.removeItemNoUpdate(slot.getContainerSlot());
                        boolean takes = slot.mayPlace(is);
                        slot.container.setItem(slot.getContainerSlot(), out);
                        check(helper, takes, id + " (seed " + seed + ", click " + n + "): " + is + " went into slot " + slot.index
                                + ", which takes none (it held " + had + "), at " + did);
                        check(helper, is.getCount() <= slot.getMaxStackSize(is), id + " (seed " + seed + ", click " + n + "): " + is
                                + " in slot " + slot.index + ", which holds " + slot.getMaxStackSize(is) + ", at " + did);
                    }
                }
                menu.broadcastChanges();
                log.addLast(did);
                if (log.size() > 12) {
                    log.removeFirst();
                }
                moved |= withPlayers != players.stream().flatMap(p -> java.util.stream.StreamSupport.stream(
                            dev.nookworks.port.core.ContainerItems.of(p.getInventory()).spliterator(), false))
                        .mapToLong(ItemStack::getCount).sum();
                Map<Item, Long> now = everything(players, entity, true);
                check(helper, before.equals(now), id + " (seed " + seed + ", click " + n + "): " + difference(before, now) + "after " + log);
                for (Fuzzer each : players) {
                    for (ItemStack stack : dev.nookworks.port.core.ContainerItems.of(each.getInventory())) {
                        check(helper, stack.getCount() <= stack.getMaxStackSize(), id + " (seed " + seed + ", click " + n
                                + "): a stack of " + stack + " in a player's inventory after " + log);
                    }
                    ItemStack carried = each.containerMenu.getCarried();
                    check(helper, carried.getCount() <= carried.getMaxStackSize(), id + " (seed " + seed + ", click " + n
                            + "): " + carried + " on the cursor after " + log);
                }
            }
            // the control: one diamond more is seen
            players.getFirst().dropped.add(new ItemStack(Items.DIAMOND));
            check(helper, !before.equals(everything(players, entity, true)), id + ": a diamond from nowhere went unseen");
            players.getFirst().dropped.removeLast();
            // broken under the open screens
            Map<Item, Long> held = everything(players, entity, false);
            Map<Item, Long> whole = everything(players, entity, true);
            AABB around = new AABB(helper.absolutePos(pos)).inflate(3.0);
            helper.getLevel().getEntitiesOfClass(ItemEntity.class, around).forEach(ItemEntity::discard);
            helper.getLevel().destroyBlock(helper.absolutePos(pos), true);
            if (pair) {
                helper.getLevel().destroyBlock(helper.absolutePos(pos.east()), true);
            }
            for (Fuzzer player : players) {
                check(helper, !player.containerMenu.stillValid(player), id + ": its screen is still good with the block broken");
                player.closeContainer();
            }
            Map<Item, Long> after = new HashMap<>();
            for (Fuzzer player : players) {
                for (ItemStack stack : dev.nookworks.port.core.ContainerItems.of(player.getInventory())) {
                    count(stack, 1, after);
                }
                player.dropped.forEach(stack -> count(stack, 1, after));
            }
            if (KEEPS_CONTENTS.contains(id)) {
                check(helper, held.equals(after), id + " (seed " + seed + "): closing the screens of the broken block, " + difference(held, after));
            } else {
                Item self = block.asItem();
                for (ItemEntity item : helper.getLevel().getEntitiesOfClass(ItemEntity.class, around)) {
                    count(item.getItem(), 1, after);
                }
                after.merge(self, pair ? -2L : -1L, Long::sum);
                after.remove(self, 0L);
                check(helper, whole.equals(after), id + " (seed " + seed + "): broken with its screens open, " + difference(whole, after));
            }
            helper.getLevel().getEntitiesOfClass(ItemEntity.class, around).forEach(ItemEntity::discard);
            for (Fuzzer player : players) {
                helper.getLevel().getServer().getPlayerList().remove(player);
            }
        }
        check(helper, moved, id + ": no click moved anything between a player and the screen");
        helper.succeed();
    }
}

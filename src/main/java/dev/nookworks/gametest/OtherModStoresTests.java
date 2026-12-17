package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import java.util.ArrayList;
import java.util.List;

import dev.nookworks.machine.CrusherBlockEntity;
import dev.nookworks.machine.MachineIO;
import dev.nookworks.port.test.GameTestHelper;
import dev.nookworks.port.transfer.ItemResource;
import dev.nookworks.port.transfer.Transaction;
import dev.nookworks.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/**
 * Other mods' stores that hold far more than a stack in a slot (tried 2026-12-17 with Functional Storage's drawers and
 * Sophisticated Storage's barrels, with the real mods), and a store shown by two blocks (a drawer and its controller,
 * a barrel and its controller): what our blocks put in and take out through our handlers (the port's bridge to
 * NeoForge 21.1's, {@code port.transfer.LegacyIn}) is counted to the last item, and a machine's output goes in whole.
 * Registered only with the mod of each.
 */
final class OtherModStoresTests {
    private OtherModStoresTests() {}

    record Store(String tag, String block) {}

    static List<Store> stores() {
        List<Store> out = new ArrayList<>();
        if (Foreign.loaded("functionalstorage")) {
            out.add(new Store("fs", "functionalstorage:oak_1"));
            out.add(new Store("fs", "functionalstorage:oak_4"));
        }
        if (Foreign.loaded("sophisticatedstorage")) {
            out.add(new Store("ss", "sophisticatedstorage:barrel"));
            out.add(new Store("ss", "sophisticatedstorage:limited_barrel_1"));
        }
        return out;
    }

    static void register() {
        for (Store store : stores()) {
            String name = "xmod_store_" + store.tag() + "_" + store.block().substring(store.block().indexOf(':') + 1);
            NookworksGameTests.test(name + "_counted_through_our_handler", 20, h -> counted(h, store));
            NookworksGameTests.test(name + "_takes_a_machines_output_whole", 20, h -> intoBelow(h, store));
            NookworksGameTests.test(name + "_under_a_crusher_takes_what_it_made", 200, h -> underCrusher(h, store));
        }
        if (Foreign.loaded("functionalstorage")) {
            NookworksGameTests.test("xmod_store_fs_a_drawer_through_its_controller", 40,
                    h -> throughController(h, "functionalstorage:oak_1", "functionalstorage:storage_controller", true));
        }
        if (Foreign.loaded("sophisticatedstorage")) {
            NookworksGameTests.test("xmod_store_ss_a_barrel_through_its_controller", 40,
                    h -> throughController(h, "sophisticatedstorage:barrel", "sophisticatedstorage:controller", false));
        }
    }

    static final BlockPos AT = new BlockPos(2, 1, 2);

    /** Puts {@code amount} of {@code item} into the block at {@code pos} through its own 21.1 handler; how many went. */
    static int fill(GameTestHelper helper, BlockPos pos, Item item, int amount) {
        var handler = Foreign.items(helper, pos, null);
        check(helper, handler != null, "the store has an item handler");
        int left = amount;
        for (int i = 0; i < handler.getSlots() && left > 0; i++) {
            while (left > 0) {
                int want = Math.min(64, left);
                int put = want - handler.insertItem(i, new ItemStack(item, want), false).getCount();
                if (put == 0) {
                    break;
                }
                left -= put;
            }
        }
        return amount - left;
    }

    /** What our handler from above reads, takes and puts, against what the store's own handler holds after. */
    private static void counted(GameTestHelper helper, Store store) {
        helper.setBlock(AT, Foreign.block(store.block()));
        int in = fill(helper, AT, Items.COBBLESTONE, 1_000);
        check(helper, in == 1_000 && Foreign.count(helper, AT, Items.COBBLESTONE) == 1_000,
                "1000 cobblestone in the " + store.block() + ": " + in + ", it holds " + Foreign.count(helper, AT, Items.COBBLESTONE));
        var ours = MachineIO.itemsAt(helper.getLevel(), helper.absolutePos(AT), Direction.UP);
        check(helper, ours != null, "our blocks find a handler on it");
        long read = 0;
        for (int i = 0; i < ours.size(); i++) {
            if (ours.getResource(i).is(Items.COBBLESTONE)) {
                read += ours.getAmountAsLong(i);
            }
        }
        check(helper, read == 1_000, "our handler reads the 1000: " + read);
        ItemResource cobble = ItemResource.of(Items.COBBLESTONE);
        int took;
        try (Transaction tx = Transaction.openRoot()) {
            took = ours.extract(cobble, 130, tx);
            tx.commit();
        }
        check(helper, took == 130 && Foreign.count(helper, AT, Items.COBBLESTONE) == 870,
                "130 taken: " + took + ", the store holds " + Foreign.count(helper, AT, Items.COBBLESTONE));
        try (Transaction tx = Transaction.openRoot()) {
            took = ours.extract(cobble, 500, tx); // not committed: nothing leaves
        }
        check(helper, Foreign.count(helper, AT, Items.COBBLESTONE) == 870, "a take not committed leaves all: "
                + Foreign.count(helper, AT, Items.COBBLESTONE));
        int put;
        try (Transaction tx = Transaction.openRoot()) {
            put = ours.insert(cobble, 70, tx);
            tx.commit();
        }
        check(helper, put == 70 && Foreign.count(helper, AT, Items.COBBLESTONE) == 940,
                "70 put back: " + put + ", the store holds " + Foreign.count(helper, AT, Items.COBBLESTONE));
        try (Transaction tx = Transaction.openRoot()) {
            took = ours.extract(cobble, 5_000, tx);
            tx.commit();
        }
        check(helper, took == 940 && Foreign.count(helper, AT, Items.COBBLESTONE) == 0,
                "all of it asked for: " + took + " came, " + Foreign.count(helper, AT, Items.COBBLESTONE) + " left");
        helper.succeed();
    }

    /** A stack handed into it from above as a machine hands its output down: what went in and what came back are all of it. */
    private static void intoBelow(GameTestHelper helper, Store store) {
        helper.setBlock(AT, Foreign.block(store.block()));
        fill(helper, AT, Items.GRAVEL, 500);
        long before = Foreign.count(helper, AT, Items.GRAVEL);
        ItemStack back = MachineIO.intoBelow(helper.getLevel(), helper.absolutePos(AT.above()), new ItemStack(Items.GRAVEL, 64));
        long after = Foreign.count(helper, AT, Items.GRAVEL);
        check(helper, after - before + back.getCount() == 64, "64 handed down: " + (after - before) + " went in, " + back.getCount()
                + " came back");
        helper.succeed();
    }

    /** A Crusher on top of it, walled in: the gravel it had made goes down into the store, none lying about. */
    private static void underCrusher(GameTestHelper helper, Store store) {
        helper.setBlock(AT, Foreign.block(store.block()));
        BlockPos crusherAt = AT.above();
        helper.setBlock(crusherAt, ModBlocks.CRUSHER.get());
        for (BlockPos wall : List.of(crusherAt.above(), crusherAt.east(), crusherAt.west(), crusherAt.north(), crusherAt.south())) {
            helper.setBlock(wall, Blocks.STONE);
        }
        CrusherBlockEntity crusher = helper.getBlockEntity(crusherAt, CrusherBlockEntity.class);
        crusher.setItem(CrusherBlockEntity.OUTPUT, new ItemStack(Items.GRAVEL, 7));
        helper.succeedWhen(() -> {
            long in = Foreign.count(helper, AT, Items.GRAVEL);
            long lying = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(AT)).inflate(4)).size();
            check(helper, in == 7 && crusher.getItem(CrusherBlockEntity.OUTPUT).isEmpty() && lying == 0,
                    "the 7 gravel went down: " + in + " in the store, " + crusher.getItem(CrusherBlockEntity.OUTPUT) + " in the Crusher, "
                            + lying + " lying");
        });
    }

    /**
     * A store and its controller side by side, both reached: our handler on the controller takes from the store behind
     * it, exactly, and the two show one store (what one gives the other no longer holds).
     */
    private static void throughController(GameTestHelper helper, String storeId, String controllerId, boolean link) {
        BlockPos store = AT;
        BlockPos controller = AT.east();
        helper.setBlock(store, Foreign.block(storeId));
        helper.setBlock(controller, Foreign.block(controllerId));
        if (link) { // Functional Storage's controller is linked to its drawers by its Linking Tool
            Foreign.call(Foreign.be(helper, controller), "addConnectedDrawers",
                    Foreign.constant("com.buuz135.functionalstorage.item.LinkingToolItem$ActionMode", "ADD"),
                    new BlockPos[] {helper.absolutePos(store)});
        } else { // Sophisticated Storage's looks round itself when a player places it (setPlacedBy), not when set down
            Foreign.call(Foreign.be(helper, controller), "searchAndAddBoundables");
        }
        fill(helper, store, Items.OAK_PLANKS, 300);
        helper.startSequence().thenWaitUntil(() -> check(helper, Foreign.count(helper, controller, Items.OAK_PLANKS) == 300,
                "the controller shows the store's 300 planks: " + Foreign.count(helper, controller, Items.OAK_PLANKS))).thenExecute(() -> {
            var ours = MachineIO.itemsAt(helper.getLevel(), helper.absolutePos(controller), Direction.UP);
            check(helper, ours != null, "our blocks find a handler on the controller");
            int took;
            try (Transaction tx = Transaction.openRoot()) {
                took = ours.extract(ItemResource.of(Items.OAK_PLANKS), 1_000, tx);
                tx.commit();
            }
            check(helper, took == 300 && Foreign.count(helper, store, Items.OAK_PLANKS) == 0 && Foreign.count(helper, controller, Items.OAK_PLANKS) == 0,
                    "all 300 through the controller, once: " + took + "; the store holds " + Foreign.count(helper, store, Items.OAK_PLANKS));
        }).thenSucceed();
    }
}

package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.mojang.authlib.GameProfile;

import dev.nookworks.Nookworks;
import dev.nookworks.feature.DrawRights;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.trading.TradingCounterBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.EventHooks;

/** What an item's data or a client's packet says of itself is not taken at its word (found by Nook Technology, 2026-12-15). */
final class TrustTests {
    static void register() {
        test("a_block_is_its_placers_whatever_its_item_names", TrustTests::owners);
        test("a_hit_out_of_reach_loads_no_land", TrustTests::farHit);
    }

    /**
     * Every block of ours that keeps an owner, and a dispenser, set down from an item whose block data names another
     * player (one picked in creative with Ctrl held): it is whoever's set it down, and nobody's when a machine of no known
     * player did. One that stood there and is changed by someone's use keeps its owner.
     */
    private static void owners(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.moveTo(near.x, near.y, near.z);
        var machine = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "[Test machine]"));
        UUID other = UUID.randomUUID();
        BlockPos floor = new BlockPos(3, 1, 3);
        BlockPos wall = new BlockPos(3, 3, 5);
        int seen = 0;
        List<String> missed = new ArrayList<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            boolean ours = Nookworks.MODID.equals(BuiltInRegistries.BLOCK.getKey(block).getNamespace());
            if (!(ours || block == Blocks.DISPENSER) || !(block instanceof EntityBlock holder) || block.asItem().getDefaultInstance().isEmpty()) {
                continue;
            }
            BlockEntity named = holder.newBlockEntity(BlockPos.ZERO, block.defaultBlockState());
            if (named == null || !keepsOwner(named)) {
                continue;
            }
            setOwner(named, other);
            check(helper, other.equals(owner(named)), block + " keeps the owner it is given");
            ItemStack stack = new ItemStack(block.asItem());
            net.minecraft.world.item.BlockItem.setBlockEntityData(stack, named.getType(), named.saveCustomOnly(level.registryAccess()));
            for (Player by : new Player[] {player, machine}) {
                BlockEntity placed = place(helper, by, stack.copy(), floor, Blocks.STONE, Direction.UP);
                if (placed == null || !keepsOwner(placed)) {
                    placed = place(helper, by, stack.copy(), wall, Blocks.CAULDRON, Direction.NORTH); // the Kitchen Tap, on what gives water
                }
                if (placed == null || !keepsOwner(placed)) {
                    missed.add(block + " by " + by.getName().getString());
                    continue;
                }
                UUID expected = by == player ? player.getUUID() : null;
                check(helper, Objects.equals(expected, owner(placed)), block + " set down by " + (by == player ? "a player" : "a machine of no known player")
                        + " is " + (by == player ? "theirs" : "nobody's") + ", whoever its item names: " + owner(placed));
                seen++;
            }
        }
        clear(helper);
        check(helper, missed.isEmpty() && seen >= 40, "every one of them was set down: " + seen + ", missed " + missed);

        // not a setting down: what stands there changed by somebody's use is told as a placing too
        helper.setBlock(floor.above(), ModBlocks.CRUSHER.get());
        BlockEntity crusher = level.getBlockEntity(helper.absolutePos(floor.above()));
        setOwner(crusher, other);
        EventHooks.onBlockPlace(player, BlockSnapshot.create(level.dimension(), level, helper.absolutePos(floor.above())), Direction.UP);
        check(helper, other.equals(owner(crusher)), "a machine turned where it stands stays its owner's");
        helper.succeed();
    }

    private static @Nullable BlockEntity place(GameTestHelper helper, Player by, ItemStack stack, BlockPos on, Block against, Direction face) {
        clear(helper);
        ServerLevel level = helper.getLevel();
        helper.setBlock(on, against);
        BlockPos at = helper.absolutePos(on);
        by.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.useOn(new UseOnContext(by, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at).relative(face, 0.5), face, at, false)));
        by.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        return level.getBlockEntity(at.relative(face));
    }

    private static void clear(GameTestHelper helper) {
        for (BlockPos pos : BlockPos.betweenClosed(1, 1, 1, 5, 5, 5)) {
            helper.getLevel().setBlock(helper.absolutePos(pos), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
        }
    }

    private static boolean keepsOwner(BlockEntity entity) {
        return entity instanceof DrawRights.Owned || entity instanceof TradingCounterBlockEntity || entity instanceof DispenserBlockEntity;
    }

    private static @Nullable UUID owner(BlockEntity entity) {
        return entity instanceof DrawRights.Owned owned ? owned.owner()
                : entity instanceof TradingCounterBlockEntity counter ? counter.owner()
                : entity.hasData(DrawRights.PLACED_BY) ? entity.getData(DrawRights.PLACED_BY) : null;
    }

    private static void setOwner(BlockEntity entity, UUID owner) {
        if (entity instanceof DrawRights.Owned owned) {
            owned.setOwner(owner);
        } else if (entity instanceof TradingCounterBlockEntity counter) {
            counter.setOwner(owner);
        } else {
            entity.setData(DrawRights.PLACED_BY, owner);
        }
    }

    /** A changed client's hit on a block far off: the game takes no such hit, and nothing of ours reads the land there. */
    private static void farHit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Vec3 near = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.moveTo(near.x, near.y, near.z);
        BlockPos far = helper.absolutePos(BlockPos.ZERO).offset(40_000, 0, 40_000);
        check(helper, !level.isLoaded(far), "the land far off is not loaded to begin with");
        // PORT: run beside other mods too, whose own answers to a hit may read the land there; the land is loaded within the
        // call that reads it, so whose it was is in the stack as it comes in
        List<String> ours = new java.util.ArrayList<>();
        java.util.function.Consumer<net.neoforged.neoforge.event.level.ChunkEvent.Load> loaded = event -> {
            if (event.getLevel() == level && event.getChunk().getPos().equals(new net.minecraft.world.level.ChunkPos(far))) {
                for (StackTraceElement frame : new Throwable().getStackTrace()) {
                    // ours, not the test's own: the tests and their runner (NookworksGameTests) are in every such stack
                    if (frame.getClassName().startsWith("dev.nookworks.") && !frame.getClassName().startsWith("dev.nookworks.gametest.")
                            && !frame.getClassName().startsWith("dev.nookworks.port.test.")) {
                        ours.add(frame.toString());
                    }
                }
            }
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.NORMAL, false,
                net.neoforged.neoforge.event.level.ChunkEvent.Load.class, loaded);
        try {
            player.gameMode.handleBlockBreakAction(far, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, Direction.NORTH, (level.getMaxBuildHeight() - 1), 0);
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(loaded);
        }
        boolean others = net.neoforged.fml.ModList.get().getMods().stream().anyMatch(mod -> !java.util.Set.of("minecraft", "neoforge", "nookworks",
                "nooktech", "jei", "jade", "create", "flywheel", "ponder", "registrate", "farmersdelight").contains(mod.getModId()));
        check(helper, ours.isEmpty() && (others || !level.isLoaded(far) && !level.getChunkSource().hasChunk(far.getX() >> 4, far.getZ() >> 4)),
                "a hit there loads none of it: " + ours);
        helper.succeed();
    }

    private TrustTests() {}
}

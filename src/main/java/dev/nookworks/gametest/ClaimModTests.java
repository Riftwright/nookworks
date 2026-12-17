package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.UUID;

import dev.nookworks.Nookworks;
import dev.nookworks.feature.Permission;
import dev.nookworks.fluid.CopperTankBlockEntity;
import dev.nookworks.fluid.FluidPipeBlockEntity;
import dev.nookworks.port.test.GameTestHelper;
import dev.nookworks.port.transfer.FluidResource;
import dev.nookworks.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;

/**
 * A real claim mod's claims, made through its own code (2026-12-17: Open Parties and Claims 0.34.1, which the test
 * server could not start beside until it was given a cache of players' names, mixin.dev.GameTestProfileCacheMixin):
 * what our blocks ask before they break, place or take across a claim's edge is answered by it - a stranger's machine
 * is refused inside, the claim's owner's is let, open land is open - and a stranger's pipe takes nothing out of the
 * claim. The rest of what asks (cables, Motors, mercury, the Repair Box) asks the same question, tried against a
 * stand-in claim in every run (R15ClaimTests). Registered only with the mod; each test runs in a batch of its own, as
 * a claim covers the whole chunk its arena starts in.
 */
final class ClaimModTests {
    private ClaimModTests() {}

    static final String PREFIX = "xmod_claims_";

    static void register() {
        if (Foreign.loaded("openpartiesandclaims")) {
            test(PREFIX + "opac_answers_what_our_blocks_ask", 200, h -> inClaim(h, ClaimModTests::asks));
            test(PREFIX + "opac_a_strangers_pipe_takes_nothing_out", 400, h -> inClaim(h, ClaimModTests::pipe));
        }
    }

    // ---- Open Parties and Claims, by reflection (its jar is only in a run that has it) ----

    private static Object claims(ServerLevel level) {
        Object api = Foreign.callStatic("xaero.pac.common.server.api.OpenPACServerAPI", "get", level.getServer());
        return Foreign.call(api, "getServerClaimsManager");
    }

    private static void claim(ServerLevel level, int cx, int cz, UUID owner) {
        Object made = Foreign.call(claims(level), "claim", level.dimension().location(), owner, 0, cx, cz, false);
        check0(made != null, "Open Parties and Claims made no claim of chunk " + cx + "," + cz);
    }

    private static void unclaim(ServerLevel level, int cx, int cz) {
        Foreign.call(claims(level), "unclaim", level.dimension().location(), cx, cz);
    }

    private static String ownerAt(ServerLevel level, BlockPos pos) {
        Object claim = Foreign.call(claims(level), "get", level.dimension().location(), pos);
        return claim == null ? "none" : String.valueOf(Foreign.call(claim, "getPlayerId"));
    }

    private static void check0(boolean ok, String message) {
        if (!ok) {
            throw new IllegalStateException(message);
        }
    }

    // ---- the frame ----

    /**
     * The chunk the arena starts in, A, claimed by {@code claimant} (and the one south of it, which the arena reaches
     * into); B, east of A, open land. {@code a(dx)} is a place on the line across A's east edge, at the arena's height:
     * dx 0 and less in A, 1 and more in B.
     */
    record Frame(GameTestHelper helper, ServerLevel level, int edgeX, int y, int z, UUID claimant, UUID stranger) {
        BlockPos a(int dx) {
            return new BlockPos(this.edgeX + dx, this.y, this.z);
        }
    }

    private static void inClaim(GameTestHelper helper, java.util.function.Consumer<Frame> body) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(1, 2, 1));
        int cx = base.getX() >> 4;
        int cz = base.getZ() >> 4;
        Frame f = new Frame(helper, level, (cx << 4) + 15, base.getY(), base.getZ(), UUID.randomUUID(), UUID.randomUUID());
        // The line reaches out of the arena into B: B kept loaded and ticking (and A, if the runner had not). Not let go
        // here: the runner lets every forced chunk go as a batch ends, and these tests each run alone in theirs. What a
        // test is told after it ends comes once the runner has set the next batch up in the same place - letting its
        // chunks go then, the next test never started, and the run hung (2026-12-17) - so the blocks are taken away by
        // the test itself (clear), and only the claims after it.
        for (int x = cx; x <= cx + 1; x++) {
            level.setChunkForced(x, cz, true);
        }
        AfterTest.undo(helper, () -> {
            unclaim(level, cx, cz);
            unclaim(level, cx, cz + 1);
        });
        claim(level, cx, cz, f.claimant());
        claim(level, cx, cz + 1, f.claimant());
        check(helper, f.claimant().toString().equals(ownerAt(level, f.a(0))), "chunk A is the claimant's: " + ownerAt(level, f.a(0)));
        check(helper, "none".equals(ownerAt(level, f.a(1))), "chunk B is open land: " + ownerAt(level, f.a(1)));
        whenTicking(helper, 0, () -> body.accept(f), f.a(-1), f.a(0), f.a(1), f.a(3));
    }

    /** Runs {@code then} once every place is ticking (the line reaches out of the arena), waiting at most 150 ticks. */
    private static void whenTicking(GameTestHelper helper, int waited, Runnable then, BlockPos... at) {
        boolean all = java.util.Arrays.stream(at).allMatch(helper.getLevel()::isPositionEntityTicking);
        if (all || waited >= 150) {
            Nookworks.LOGGER.info("xmod_claims: the line's chunks ticking {} after {} ticks", all, waited);
            helper.runAfterDelay(2, then);
            return;
        }
        helper.runAfterDelay(5, () -> whenTicking(helper, waited + 5, then, at));
    }

    /** Takes away what a test set down on the line, before it passes (see inClaim). */
    private static void clear(Frame f) {
        for (int dx = -1; dx <= 3; dx++) {
            f.level().setBlockAndUpdate(f.a(dx), Blocks.AIR.defaultBlockState());
            f.level().setBlockAndUpdate(f.a(dx).above(), Blocks.AIR.defaultBlockState());
        }
    }

    // ---- the checks ----

    /** Breaking and placing as a stranger's machine, the claimant's, one of no owner, and in open land. */
    private static void asks(Frame f) {
        ServerLevel level = f.level();
        BlockPos in = f.a(0);
        BlockPos out = f.a(1);
        level.setBlockAndUpdate(in, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(out, Blocks.STONE.defaultBlockState());
        boolean stranger = Permission.mayBreak(level, in, Permission.actor(level, f.stranger()));
        boolean claimant = Permission.mayBreak(level, in, Permission.actor(level, f.claimant()));
        boolean openLand = Permission.mayBreak(level, out, Permission.actor(level, f.stranger()));
        Nookworks.LOGGER.info("xmod_claims: may break in the claim: stranger {}, claimant {}; in open land: stranger {}", stranger, claimant, openLand);
        check(f.helper(), !stranger, "the claim mod refuses a stranger's machine in the claim");
        check(f.helper(), claimant, "the claim mod lets the claimant's");
        check(f.helper(), openLand, "open land is open");
        check(f.helper(), level.getBlockState(in).is(Blocks.STONE), "asking broke nothing");
        BlockPos above = in.above();
        boolean placeStranger = Permission.mayPlace(level, above, Direction.UP, Permission.actor(level, f.stranger()));
        boolean placeClaimant = Permission.mayPlace(level, above, Direction.UP, Permission.actor(level, f.claimant()));
        check(f.helper(), !placeStranger && placeClaimant, "placing in the claim: the stranger's " + placeStranger + ", the claimant's " + placeClaimant);
        check(f.helper(), level.getBlockState(above).isAir(), "asking set nothing down");
        clear(f);
        f.helper().succeed();
    }

    /**
     * The claimant's tank in A; a stranger's pipe in B pulling from it, into the stranger's tank: nothing comes, the
     * tank keeps it. Then the pipe and tank made the claimant's: it comes (the claim was what stopped it).
     */
    private static void pipe(Frame f) {
        ServerLevel level = f.level();
        BlockPos tankAt = f.a(0);
        BlockPos pipeAt = f.a(1);
        BlockPos theirAt = f.a(2);
        level.setBlockAndUpdate(tankAt, ModBlocks.COPPER_TANK.get().defaultBlockState());
        level.setBlockAndUpdate(pipeAt, ModBlocks.COPPER_PIPE.get().defaultBlockState());
        level.setBlockAndUpdate(theirAt, ModBlocks.COPPER_TANK.get().defaultBlockState());
        level.setBlock(pipeAt, Block.updateFromNeighbourShapes(level.getBlockState(pipeAt), level, pipeAt), Block.UPDATE_ALL);
        var tank = (CopperTankBlockEntity) level.getBlockEntity(tankAt);
        var pipe = (FluidPipeBlockEntity) level.getBlockEntity(pipeAt);
        var theirs = (CopperTankBlockEntity) level.getBlockEntity(theirAt);
        tank.setOwner(f.claimant());
        pipe.setOwner(f.stranger());
        theirs.setOwner(f.stranger());
        tank.fluidHandler().set(0, FluidResource.of(Fluids.WATER), 4_000);
        check(f.helper(), pipe.cycle(level, Direction.WEST) == FluidPipeBlockEntity.SideSetting.PULLING, "the stranger's pipe pulls west");
        f.helper().runAfterDelay(60, () -> {
            check(f.helper(), theirs.amount() == 0 && tank.amount() == 4_000,
                    "a stranger's pipe across the claim's edge took " + theirs.amount() + " mB; the claimed tank keeps " + tank.amount());
            pipe.setOwner(f.claimant());
            theirs.setOwner(f.claimant());
            f.helper().runAfterDelay(60, () -> {
                check(f.helper(), theirs.amount() > 0, "the claimant's own pipe there takes: " + theirs.amount() + " mB");
                clear(f);
                f.helper().succeed();
            });
        });
    }
}

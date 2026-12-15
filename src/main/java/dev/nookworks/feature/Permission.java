package dev.nookworks.feature;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockEvent.BreakEvent;

/**
 * Asking before changing the world on someone's behalf. Vanilla only checks the block a player clicks; anything we
 * break or place further off (a rope's far end, a laser's target, leaves falling after a felled tree) asks here, so
 * spawn protection, the world border and claim mods that listen to NeoForge's events get their say.
 * <p>
 * A machine asks as a fake player carrying its owner's id, so a claim mod lets it work inside its owner's claim and
 * nowhere else; a machine placed before owners were recorded asks as an anonymous one.
 */
public final class Permission {
    /** Server thread only. */
    private static boolean asking;
    /** Server thread only: the asking is {@link #mayTake}'s, whose a block is, not whether it may come down. */
    private static boolean taking;
    /** The id asked as for a machine of nobody's: {@link #actor} gives the anonymous one for it, as for null. */
    public static final UUID NOBODY = UUID.fromString("6e6f6f6b-776f-726b-7300-6d6163686e65");
    private static final GameProfile ANONYMOUS = new GameProfile(NOBODY, "[Nookworks]");

    /** Someone to ask as for a machine owned by {@code owner} (or by nobody we know). */
    public static FakePlayer actor(ServerLevel level, @Nullable UUID owner) {
        return FakePlayerFactory.get(level, owner == null || owner.equals(NOBODY) ? ANONYMOUS : new GameProfile(owner, "[Nookworks]"));
    }

    /**
     * Whether {@code actor} may break the block at {@code pos}. This posts the break event, as mining it would. It is
     * asked right before breaking a block (a rope's end, a laser's tree, leaves falling), and also as a question of
     * whose a block is, with nothing broken: the Barter Terminal's room, the Spawner Controller's spawners, what our
     * blocks take from or give into ({@link DrawRights}). So every break listener of ours checks {@link #asking()} and
     * does nothing then (a lodestone asked about lost its name), and a question is asked only when its answer is needed -
     * something there to take - and the answer kept a while: other mods' listeners (a logging mod) hear each one.
     * <p>
     * It may be asked inside another mod's transaction, as that mod puts power into a cable: a break listener that opened
     * a root transaction of its own then would throw into that mod's insert. None of ours does (r15 fix check 4, N4).
     */
    public static boolean mayBreak(ServerLevel level, BlockPos pos, Player actor) {
        if (!level.mayInteract(actor, pos)) {
            return false;
        }
        return ask(level, pos, actor, false);
    }

    /** Posts the break event as a question, {@code take} if it is {@link #mayTake}'s: the flags as they were after. */
    private static boolean ask(ServerLevel level, BlockPos pos, Player actor, boolean take) {
        if (!level.mayInteract(actor, pos)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        boolean wasAsking = asking;
        boolean wasTaking = taking;
        asking = true;
        taking = take; // a question of another's asked inside this one is its own: a mayBreak in a mayTake is no taking
        try {
            return !NeoForge.EVENT_BUS.post(new BreakEvent(level, pos, state, actor)).isCanceled();
        } finally {
            asking = wasAsking;
            taking = wasTaking;
        }
    }

    /**
     * Whether {@code actor} may take from, or put into, the block at {@code pos} as one who could break it: asked as
     * {@link #mayBreak} is, by the break event, for the claims to answer - but a block's own refusal to come down (a
     * Storage Barrel too full to break, StorageBreakGuard) is no say in it: that barrel is still its owner's to take
     * from (nookTechnology's find, 2026-11-01: next to another's block, it read as inside a claim). {@link DrawRights}
     * asks this.
     */
    public static boolean mayTake(ServerLevel level, BlockPos pos, Player actor) {
        return ask(level, pos, actor, true);
    }

    /** Whether the asking now ({@link #asking}) is {@link #mayTake}'s: whose a block is, not whether it may come down. */
    public static boolean taking() {
        return asking && taking;
    }

    /**
     * Whether the break or place event now being posted is only this class asking. Our own handlers (timber, hammers,
     * the coating and oil marks, lodestone names, a Storage Barrel's word to whoever hits it) must not treat it as a
     * block really mined or put down: a leaf falling after a felled tree would swing a hammer, a post a rope was asked
     * about lost its fireproof coat, and a lodestone beside a Repair Box its name.
     */
    public static boolean asking() {
        return asking;
    }

    /**
     * Whether {@code actor} may place something at {@code pos} (a rope let down, a door's frame, a mob let out) - asked
     * with a block of stone standing for it. See {@link #mayPlace(ServerLevel, BlockPos, Direction, Player, BlockState)}.
     */
    public static boolean mayPlace(ServerLevel level, BlockPos pos, Direction against, Player actor) {
        return mayPlace(level, pos, against, actor, Blocks.STONE.defaultBlockState());
    }

    /**
     * Whether {@code actor} may put {@code placing} at {@code pos}, asked as vanilla asks: the place event is posted with
     * the block standing in an empty cell, as a player's placing posts it (the block set, the cell's state before it
     * kept) - and the cell is put back as it was at once, block entity and all, quietly. Claim mods read the block placed
     * from the world: asked before anything was there, they saw air, and some let air through. Open Parties and Claims
     * does: a Planter set by one player outside another's claim planted that player's claimed field (found in play,
     * 2026-10-05); asked this way, it keeps to its own side. Our own place handlers see {@link #asking()} and leave
     * their marks as they are.
     * <p>
     * The cell is changed in its chunk, not through the level, which also drops a point of interest and makes it again
     * when its block comes back - free: a bed or a workstation a villager had claimed was anyone's after the asking (a
     * bed washed from its foot, a Trading Counter's villager standing in a composter). {@code against} is the face
     * clicked, as a hand's placing passes it: the event's block placed against is the one {@code pos} stands against.
     */
    public static boolean mayPlace(ServerLevel level, BlockPos pos, Direction against, Player actor, BlockState placing) {
        if (!level.mayInteract(actor, pos)) {
            return false;
        }
        boolean outer = asking; // put back as found: asked inside another question, that one is still asking (r27)
        asking = true;
        if (!level.isLoaded(pos)) {
            try { // asked as it stands, not changed for the asking (the snapshot reads the block, which loads the chunk: callers load it first)
                return !EventHooks.onBlockPlace(actor, BlockSnapshot.create(level.dimension(), level, pos), against);
            } finally {
                asking = outer;
            }
        }
        // PORT: the cell is changed in its chunk section and put back there, so that no block's code runs at all. 26.3
        // changes it through the chunk with flags that switch every side effect off and makes its block entity again
        // from a snapshot; 1.21.1's chunk has no such flags - it runs the old block's onRemove and the new one's
        // onPlace - so asked through the chunk, the block standing in the cell had its removal run each time we asked
        // (another mod's machine in front of a Laser, the floor under a Barter Terminal: a multiblock coming apart, a
        // network told a part had left). The section's own setter only writes the state: the block entity, the light,
        // the heightmaps and the points of interest are never touched, and the state is back before anything but the
        // event's listeners can look.
        BlockPos cell = pos.immutable();
        LevelChunk chunk = level.getChunkAt(cell);
        LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(cell.getY()));
        int x = cell.getX() & 15;
        int y = cell.getY() & 15;
        int z = cell.getZ() & 15;
        BlockState before = section.getBlockState(x, y, z);
        try {
            section.setBlockState(x, y, z, Blocks.AIR.defaultBlockState());
            BlockSnapshot empty = BlockSnapshot.create(level.dimension(), level, cell);
            section.setBlockState(x, y, z, placing);
            return !EventHooks.onBlockPlace(actor, empty, against);
        } finally {
            section.setBlockState(x, y, z, before);
            asking = outer;
        }
    }

    private Permission() {}
}

package dev.nookworks.block.entity;

import dev.nookworks.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The upper half's of a two-block block of ours whose own block entity is the lower half's (the Standing Mirror, the
 * If Mirror, the Daemon Door, the Recycler): it holds nothing, draws nothing and does nothing. It is there because the
 * game expects a block entity in every state of a block that has them: world generation (a structure's template, as
 * Nook of the Dead's towns set our blocks) puts a placeholder at each, and the loaded chunk asks the block for its
 * entity there - an upper half with none left "Tried to load a block entity ... but failed" in the server's log
 * (2026-12-09). Vanilla's beds have one in both halves for the same reason.
 */
public class UpperHalfBlockEntity extends BlockEntity {
    public UpperHalfBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.UPPER_HALF.get(), pos, state);
    }
}

package dev.nookworks.experience;

import java.util.ArrayList;
import java.util.List;

import dev.nookworks.fluid.FluidPipeBlockEntity;
import dev.nookworks.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;
import dev.nookworks.port.transfer.FluidResource;
import dev.nookworks.port.core.BlockFlags;
import dev.nookworks.port.core.PreRemoveSideEffects;

/**
 * Experience Pipe: a short length of glass that carries Liquid Experience one step at a time. See
 * {@link FluidPipeBlockEntity} for how it moves.
 */
public class ExperiencePipeBlockEntity extends FluidPipeBlockEntity implements PreRemoveSideEffects {
    /**
     * A bucket, as the Copper Pipe holds: what it hands on in a tick, and what a cauldron takes at once. It was 400 mB
     * until 1.5, which could never fill a Liquid Experience Cauldron (the user, 2026-11-10: raised, and faster with it).
     */
    public static final int BUFFER = 1_000;
    /**
     * How long the glass goes on showing green after the pipe last held any experience: it moves along a line a step at
     * a time, so a pipe in use holds some only now and then, and its glass must not flicker (nor send a block update
     * every tick).
     */
    public static final int SHOW_FOR = 20;
    private static final int FLAGS = Block.UPDATE_CLIENTS
            | Block.UPDATE_KNOWN_SHAPE | BlockFlags.UPDATE_SKIP_ON_PLACE;
    private int showing;

    public ExperiencePipeBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.EXPERIENCE_PIPE.get(), pos, state, BUFFER);
    }

    @Override
    protected boolean carries(FluidResource resource) {
        return resource.typeHolder().is(ExperienceFluids.EXPERIENCE);
    }

    /** Ours first, then every other in the tag: asked about ours alone, a tank of another mod's was no place to go. */
    @Override
    protected FluidResource heldAs(FluidResource held, FluidResource incoming) {
        return ExperienceKinds.as(held, incoming); // other mods' experience worth the same joins what is there
    }

    @Override
    protected List<Fluid> candidates() {
        List<Fluid> all = new ArrayList<>(List.of(ExperienceFluids.SOURCE.get()));
        for (Holder<Fluid> fluid : BuiltInRegistries.FLUID.getTagOrEmpty(ExperienceFluids.EXPERIENCE)) {
            if (!all.contains(fluid.value())) {
                all.add(fluid.value());
            }
        }
        return all;
    }

    /** The glass shows its green while there is experience in it, and for {@link #SHOW_FOR} ticks after. */
    @Override
    protected void ticked(ServerLevel level) {
        this.showing = this.stored() > 0 ? SHOW_FOR : Math.max(0, this.showing - 1);
        boolean filled = this.showing > 0;
        BlockState state = this.getBlockState();
        if (state.hasProperty(ExperiencePipeBlock.FILLED) && state.getValue(ExperiencePipeBlock.FILLED) != filled) {
            level.setBlock(this.worldPosition, state.setValue(ExperiencePipeBlock.FILLED, filled), FLAGS);
        }
    }

    /** Flushed with a Wrench, it lets its experience out as orbs, as when it is broken. */
    @Override
    protected void spill(ServerLevel level, FluidStack held) {
        ExperienceFluids.spillAsOrbs(level, this.worldPosition, held.getAmount());
    }

    /** Broken, it pours what it held out as orbs. */
    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        PreRemoveSideEffects.super.preRemoveSideEffects(pos, state);
        if (this.level instanceof ServerLevel server) {
            ExperienceFluids.spillAsOrbs(server, pos, this.stored());
        }
    }
}

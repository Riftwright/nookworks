package dev.nookworks.anchor;

import java.util.function.Consumer;

import dev.nookworks.machine.Readout;
import dev.nookworks.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Keeps a Warp Anchor in {@link WarpAnchors}' list while it is loaded, on the server; the client draws it from it. */
public class WarpAnchorBlockEntity extends BlockEntity implements Readout {
    public WarpAnchorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WARP_ANCHOR.get(), pos, state);
    }

    /** On or off: a click turns it, and a player who clicked it to see what it has to say had switched it off (played from nothing, 2026-12-14). */
    @Override
    public void readout(Consumer<Component> lines) {
        lines.accept(Component.translatable(this.getBlockState().getValue(WarpAnchorBlock.ON) ? "options.on" : "options.off"));
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level != null && !this.level.isClientSide()) {
            WarpAnchors.add(this.level, this.worldPosition);
            dev.nookworks.spawner.SpawnersDark.look(this.level, this.worldPosition);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (this.level != null && !this.level.isClientSide()) {
            WarpAnchors.remove(this.level, this.worldPosition);
        }
    }
}

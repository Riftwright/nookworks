package dev.nookworks.decor;

import com.mojang.logging.LogUtils;

import dev.nookworks.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * What stands in the wine glasses or mugs on a block ({@link TablewareBlock}), one to a vessel by its place in the set
 * ({@link VaseSlots}). A cut flower keeps in one with water in it ({@link TablewareBlock#DRINK}), and in an empty one
 * lasts a day and wilts ({@link Vases}).
 */
public class TablewareBlockEntity extends BlockEntity implements VaseHolder {
    private final VaseSlots vases = new VaseSlots(4);

    public TablewareBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TABLEWARE.get(), pos, state);
    }

    public VaseSlots vases() {
        return this.vases;
    }

    /** How many vessels stand: the block's count. */
    public int count() {
        BlockState state = this.getBlockState();
        return state.hasProperty(TablewareBlock.COUNT) ? state.getValue(TablewareBlock.COUNT) : 0;
    }

    /** What the vessel at {@code place} holds, for a flower in it. */
    public Vases.Water water(int place) {
        return TablewareBlock.drink(this.getBlockState(), place) == TablewareBlock.Drink.WATER ? Vases.Water.WATER : Vases.Water.DRY;
    }

    private long now() {
        return this.level == null ? 0 : this.level.getGameTime();
    }

    @Override
    public boolean holds(int place) {
        return place >= 0 && place < this.count();
    }

    @Override
    public ItemStack flower(int place) {
        return this.holds(place) ? this.vases.shown(place, this.now(), this.water(place)) : ItemStack.EMPTY;
    }

    public float turn(int place) {
        return this.vases.turn(place);
    }

    @Override
    public int cut(int place) {
        return this.vases.cut(place);
    }

    @Override
    public ItemStack putFlower(int place, ItemStack flower, float turn) {
        if (!this.holds(place)) {
            return ItemStack.EMPTY;
        }
        ItemStack was = this.vases.put(place, flower, turn, this.now(), this.water(place));
        this.updated();
        return was;
    }

    @Override
    public void turnTo(int place, float turn) {
        if (this.holds(place) && this.vases.has(place)) {
            this.vases.turnTo(place, turn);
            this.updated();
        }
    }

    @Override
    public boolean cutBack(int place) {
        if (!this.holds(place) || !this.vases.cutBack(place)) {
            return false;
        }
        this.updated();
        return true;
    }

    @Override
    public ItemStack takeFlower(int place) {
        if (!this.holds(place) || !this.vases.has(place)) {
            return ItemStack.EMPTY;
        }
        ItemStack taken = this.vases.take(place, this.now(), this.water(place));
        this.updated();
        return taken;
    }

    private void updated() {
        this.setChanged();
        if (this.level != null) {
            this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), Block.UPDATE_ALL);
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (this.level != null && !this.level.isClientSide()) {
            for (ItemStack flower : this.vases.takeAll(this.now(), this::water)) {
                Containers.dropItemStack(this.level, pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, flower);
            }
        }
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        this.vases.save(output);
    }

    /**
     * Only on vessels that stand (a set's flowers carried by creative pick-block onto one glass kept them all, drawn on
     * none but the first and dropped when it broke: r26). On a client the block is drawn again, as the bottles' is: a
     * glass set down before 1.11.0 has no block entity until its first flower, after its section was drawn without one,
     * so that flower did not show (r26).
     */
    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        int count = this.count();
        this.vases.load(input, place -> place < count);
        if (this.level != null && this.level.isClientSide()) {
            this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), Block.UPDATE_IMMEDIATE);
        }
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(this.problemPath(), LogUtils.getLogger())) {
            TagValueOutput output = TagValueOutput.createWithContext(reporter, registries);
            this.vases.save(output);
            return output.buildResult();
        }
    }
}

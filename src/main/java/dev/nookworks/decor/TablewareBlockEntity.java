package dev.nookworks.decor;

import com.mojang.logging.LogUtils;

import dev.nookworks.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import dev.nookworks.port.storage.ProblemReporter;
import dev.nookworks.port.core.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import dev.nookworks.port.storage.TagValueOutput;
import dev.nookworks.port.storage.ValueInput;
import dev.nookworks.port.storage.ValueOutput;
import dev.nookworks.port.core.PreRemoveSideEffects;
import dev.nookworks.port.storage.ValueIO;

/**
 * What stands in the wine glasses or mugs on a block ({@link TablewareBlock}), one to a vessel by its place in the set
 * ({@link VaseSlots}). A cut flower keeps in one with water in it ({@link TablewareBlock#DRINK}), and in an empty one
 * lasts a day and wilts ({@link Vases}). Since the drinks API (2026-12-08) it also names the liquid of an add-on's each vessel holds whose
 * state is {@link TablewareBlock.Drink#LIQUID} ({@link TablewareDrinks}), saved as {@code liquid_<place>}.
 */
public class TablewareBlockEntity extends BlockEntity implements PreRemoveSideEffects, VaseHolder {
    private final VaseSlots vases = new VaseSlots(4);
    /** The liquid in each vessel whose state says it holds one; null for none. */
    private final net.minecraft.world.level.material.Fluid[] liquids = new net.minecraft.world.level.material.Fluid[4];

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

    /** What the vessel at {@code place} holds, for a flower in it: water keeps, nothing is dry, a liquid as in its bottle. */
    public Vases.Water water(int place) {
        return switch (TablewareBlock.drink(this.getBlockState(), place)) {
            case WATER -> Vases.Water.WATER;
            case LIQUID -> TablewareDrinks.vase(this.liquid(place));
            default -> Vases.Water.DRY;
        };
    }

    /** The liquid of an add-on's in the vessel at {@code place}, or null (nothing, or water: the block's state says). */
    public net.minecraft.world.level.material.@org.jspecify.annotations.Nullable Fluid liquid(int place) {
        return place >= 0 && place < this.liquids.length
                && TablewareBlock.drink(this.getBlockState(), place) == TablewareBlock.Drink.LIQUID ? this.liquids[place] : null;
    }

    /** Names the liquid in the vessel at {@code place}; the caller sets the block's state to match. */
    void setLiquid(int place, net.minecraft.world.level.material.@org.jspecify.annotations.Nullable Fluid liquid) {
        if (place >= 0 && place < this.liquids.length) {
            this.liquids[place] = liquid;
        }
    }

    /**
     * The vessel at {@code place} taken up: the last one set down takes its place, as it is (what it holds, the flower in
     * it), as a set of bottles closes up ({@link PlacedBottlesBlockEntity#take(int)}). The caller sets the block's state.
     */
    void closeUp(int place, int last) {
        if (place != last) {
            this.liquids[place] = this.liquids[last];
            this.vases.move(last, place);
        }
        this.liquids[last] = null;
    }

    /**
     * What a vessel set down holds ({@link dev.nookworks.registry.ModDataComponents#POURED}) is read by its block
     * ({@link TablewareBlock#setPlacedBy}): taken here, it is not also kept as a component of the block entity's.
     */
    @Override
    protected void applyImplicitComponents(DataComponentInput components) {
        super.applyImplicitComponents(components);
        components.get(dev.nookworks.registry.ModDataComponents.POURED.get());
    }

    private void saveLiquids(ValueOutput output) {
        for (int i = 0; i < this.liquids.length; i++) {
            if (this.liquids[i] != null) {
                output.putString("liquid_" + i, net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(this.liquids[i]).toString());
            }
        }
    }

    private void loadLiquids(ValueInput input) {
        for (int i = 0; i < this.liquids.length; i++) {
            this.liquids[i] = input.getString("liquid_" + i)
                    .map(net.minecraft.resources.ResourceLocation::tryParse)
                    .flatMap(id -> id == null ? java.util.Optional.empty() : net.minecraft.core.registries.BuiltInRegistries.FLUID.getOptional(id))
                    .filter(fluid -> fluid != net.minecraft.world.level.material.Fluids.EMPTY)
                    .orElse(null);
        }
    }

    /**
     * Whether a vessel's state says it holds a liquid that is not there to be held: one of an add-on taken out of the
     * world since (its {@code liquid_<n>} dropped on load, as an unknown fluid is), or no longer served in glasses.
     */
    boolean holdsGoneLiquid() {
        for (int place = 0; place < this.count(); place++) {
            if (TablewareBlock.drink(this.getBlockState(), place) == TablewareBlock.Drink.LIQUID
                    && !TablewareDrinks.servable(this.liquids[place])) {
                return true;
            }
        }
        return false;
    }

    /**
     * Loaded holding a liquid gone from the world, the vessel is emptied at its first tick ({@link TablewareBlock#tick}),
     * not during the chunk's load: else it showed an untinted grey drink that nothing could be poured into or drawn
     * from (the Nook Drink review, 2026-12-08, N-4).
     */
    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level instanceof net.minecraft.server.level.ServerLevel server && this.holdsGoneLiquid()) {
            server.scheduleTick(this.worldPosition, this.getBlockState().getBlock(), 1);
        }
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
        PreRemoveSideEffects.super.preRemoveSideEffects(pos, state);
        if (this.level != null && !this.level.isClientSide()) {
            for (ItemStack flower : this.vases.takeAll(this.now(), this::water)) {
                Containers.dropItemStack(this.level, pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, flower);
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag portTag, HolderLookup.Provider portLookup) {
        ValueOutput output = ValueIO.output(this, portTag, portLookup); // PORT: 1.21.1 hands a tag
        super.saveAdditional(portTag, portLookup);
        this.vases.save(output);
        this.saveLiquids(output);
    }

    /**
     * Only on vessels that stand (a set's flowers carried by creative pick-block onto one glass kept them all, drawn on
     * none but the first and dropped when it broke: r26). On a client the block is drawn again, as the bottles' is: a
     * glass set down before 1.11.0 has no block entity until its first flower, after its section was drawn without one,
     * so that flower did not show (r26).
     */
    @Override
    protected void loadAdditional(CompoundTag portTag, HolderLookup.Provider portLookup) {
        ValueInput input = ValueIO.input(this, portTag, portLookup); // PORT: 1.21.1 hands a tag
        super.loadAdditional(portTag, portLookup);
        int count = this.count();
        this.vases.load(input, place -> place < count);
        this.loadLiquids(input);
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
        try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(ProblemReporter.pathOf(this), LogUtils.getLogger())) {
            TagValueOutput output = TagValueOutput.createWithContext(reporter, registries);
            this.vases.save(output);
            this.saveLiquids(output);
            return output.buildResult();
        }
    }
}

package dev.nookworks.decor;

import com.mojang.logging.LogUtils;

import dev.nookworks.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import dev.nookworks.port.storage.ProblemReporter;
import net.minecraft.util.RandomSource;
import dev.nookworks.port.storage.ContainerHelper;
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
 * The bottles standing on a block, one to a place, each kept as it was set down (a potion stays that potion), and what
 * stands in each as a vase ({@link VaseSlots}): a cut flower or a twig, the way it was turned, when it was put in. The
 * client is told all of it, for the colour of what is in the bottles and for the flowers drawn in them.
 */
public class PlacedBottlesBlockEntity extends BlockEntity implements PreRemoveSideEffects, VaseHolder {
    /** How many times a flower's stem can be cut back with the Fine Shears, a step shorter each time. */
    public static final int CUTS = CutFlowers.MAX_STEM_CUT;

    private final NonNullList<ItemStack> bottles = NonNullList.withSize(PlacedBottlesBlock.MAX, ItemStack.EMPTY);
    private final VaseSlots vases = new VaseSlots(PlacedBottlesBlock.MAX);

    public PlacedBottlesBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PLACED_BOTTLES.get(), pos, state);
    }

    public ItemStack bottle(int place) {
        return this.bottles.get(place);
    }

    /** The flowers standing in the bottles, by place. */
    public VaseSlots vases() {
        return this.vases;
    }

    @Override
    public boolean holds(int place) {
        return place >= 0 && place < this.count();
    }

    /** What the bottle at {@code place} holds, for a flower in it. */
    public Vases.Water water(int place) {
        return Vases.of(this.bottles.get(place));
    }

    private long now() {
        return this.level == null ? 0 : this.level.getGameTime();
    }

    /** What stands in the bottle at {@code place} now (a cut flower wilted away, its twig); empty when nothing does. */
    @Override
    public ItemStack flower(int place) {
        return place < this.count() ? this.vases.shown(place, this.now(), this.water(place)) : ItemStack.EMPTY;
    }

    /** Which way it faces, in degrees as an entity's yaw: whoever put it in, looking at it. */
    public float turn(int place) {
        return this.vases.turn(place);
    }

    /** How far its stem has been cut back, 0 (whole) to {@link #CUTS}. */
    @Override
    public int cut(int place) {
        return this.vases.cut(place);
    }

    /**
     * Stands one of {@code flower} in the bottle at {@code place}, turned to {@code turn}; what stood there before is
     * handed back (empty if nothing did). Empty too, and nothing changed, when there is no bottle there.
     */
    @Override
    public ItemStack putFlower(int place, ItemStack flower, float turn) {
        if (place < 0 || place >= this.count()) {
            return ItemStack.EMPTY;
        }
        ItemStack was = this.vases.put(place, flower, turn, this.now(), this.water(place));
        this.updated();
        return was;
    }

    /** Turns what stands at {@code place} to {@code turn}, as it is otherwise. */
    @Override
    public void turnTo(int place, float turn) {
        if (place >= 0 && place < this.count() && this.vases.has(place)) {
            this.vases.turnTo(place, turn);
            this.updated();
        }
    }

    /** What stood in the bottle at {@code place}, taken out (see {@link VaseSlots#take}); empty when nothing did. */
    @Override
    public ItemStack takeFlower(int place) {
        if (place < 0 || place >= this.count() || !this.vases.has(place)) {
            return ItemStack.EMPTY;
        }
        ItemStack taken = this.vases.take(place, this.now(), this.water(place));
        this.updated();
        return taken;
    }

    /**
     * Experience at work ({@link Vases.Water#WONDER}): each bottle of it with something standing in it, one time in
     * {@code odds}, has it changed ({@link VaseSlots#wonder}) - only if {@code unseen} says nobody is looking, asked
     * once one is due. Whether anything changed.
     */
    public boolean wonder(RandomSource random, int odds, java.util.function.BooleanSupplier unseen) {
        int count = this.count();
        boolean[] due = new boolean[count];
        boolean any = false;
        for (int place = 0; place < count; place++) {
            if (this.vases.has(place) && this.water(place) == Vases.Water.WONDER && random.nextInt(odds) == 0) {
                due[place] = true;
                any = true;
            }
        }
        if (!any || !unseen.getAsBoolean()) {
            return false;
        }
        boolean changed = false;
        for (int place = 0; place < count; place++) {
            if (due[place]) {
                changed |= this.vases.wonder(place, this.now(), random);
            }
        }
        if (changed) {
            this.updated();
        }
        return changed;
    }

    /** Cuts the stem at {@code place} back a step; false when nothing stands there, or it is as short as it goes. */
    @Override
    public boolean cutBack(int place) {
        if (place < 0 || place >= this.count() || !this.vases.cutBack(place)) {
            return false;
        }
        this.updated();
        return true;
    }

    public int count() {
        int n = 0;
        while (n < PlacedBottlesBlock.MAX && !this.bottles.get(n).isEmpty()) {
            n++;
        }
        return n;
    }

    /** Sets one down in the next place; false when all four are taken. */
    public boolean add(ItemStack bottle) {
        int n = this.count();
        if (n >= PlacedBottlesBlock.MAX) {
            return false;
        }
        this.bottles.set(n, bottle.copyWithCount(1));
        this.updated();
        return true;
    }

    /** The last one set down, taken up, with nothing standing in it; empty when there is none, or something stands in it. */
    public ItemStack take() {
        int n = this.count();
        if (n == 0 || this.vases.has(n - 1)) {
            return ItemStack.EMPTY;
        }
        ItemStack taken = this.bottles.get(n - 1);
        this.bottles.set(n - 1, ItemStack.EMPTY);
        this.updated();
        return taken;
    }

    /**
     * The bottle at {@code place} taken up, if nothing stands in it: the last one set down takes its place, as it is
     * (what stands in it with it, turned and cut as it was), so the rest of the set stays as it stands. Empty when there
     * is no bottle there, or something stands in it (take that out first).
     */
    public ItemStack take(int place) {
        int last = this.count() - 1;
        if (place < 0 || place > last || this.vases.has(place)) {
            return ItemStack.EMPTY;
        }
        if (place == last) {
            return this.take();
        }
        ItemStack taken = this.bottles.get(place);
        this.bottles.set(place, this.bottles.get(last));
        this.bottles.set(last, ItemStack.EMPTY);
        this.vases.move(last, place);
        this.updated();
        return taken;
    }

    /** The bottles go to stand among other things ({@link SmallThings}), which has them now: none is left here to drop. */
    void leave() {
        this.bottles.clear();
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
                Containers.dropItemStack(this.level, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, flower);
            }
            for (ItemStack bottle : this.bottles) {
                Containers.dropItemStack(this.level, pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5, bottle.copy());
            }
            this.bottles.clear(); // dropped, so gone from here (the dupe audit's hardening note)
        }
    }

    @Override
    protected void saveAdditional(CompoundTag portTag, HolderLookup.Provider portLookup) {
        ValueOutput output = ValueIO.output(this, portTag, portLookup); // PORT: 1.21.1 hands a tag
        super.saveAdditional(portTag, portLookup);
        ContainerHelper.saveAllItems(output, this.bottles, true);
        this.vases.save(output);
    }

    /**
     * Bottles that glow set down before they gave light (experience, before 1.11.0), or a datapack's that glow now or no
     * longer do: the block's light set to match once it is loaded.
     */
    @Override
    public void onLoad() {
        super.onLoad();
        SetPlaces.matchCount(this, PlacedBottlesBlock.BOTTLES, this::count);
        if (this.level instanceof net.minecraft.server.level.ServerLevel server) {
            net.minecraft.core.BlockPos pos = this.worldPosition;
            server.getServer().execute(() -> {
                net.minecraft.world.level.block.state.BlockState state = server.getBlockState(pos);
                // as PipePorts.showOnLoad sets a machine's ports right once its chunk is in
                if (!this.isRemoved() && server.getBlockEntity(pos) == this && this.count() > 0 && state.hasProperty(PlacedBottlesBlock.LIT)
                        && state.getValue(PlacedBottlesBlock.LIT) != PlacedBottlesBlock.lit(this)) {
                    server.setBlock(pos, state.setValue(PlacedBottlesBlock.LIT, PlacedBottlesBlock.lit(this)),
                            net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
                }
            });
        }
    }

    @Override
    protected void loadAdditional(CompoundTag portTag, HolderLookup.Provider portLookup) {
        ValueInput input = ValueIO.input(this, portTag, portLookup); // PORT: 1.21.1 hands a tag
        super.loadAdditional(portTag, portLookup);
        this.bottles.clear();
        ContainerHelper.loadAllItems(input, this.bottles);
        this.vases.load(input, place -> !this.bottles.get(place).isEmpty());
        SetPlaces.closeUp(this.bottles, this.vases::move); // over a bottle whose mod is gone
        if (this.level != null && this.level.isClientSide()) {
            // the colours are drawn from these: draw the block again, whichever of it and its state came first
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
            ContainerHelper.saveAllItems(output, this.bottles, true);
            this.vases.save(output);
            return output.buildResult();
        }
    }
}

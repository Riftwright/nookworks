package dev.nookworks.decor;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import com.mojang.logging.LogUtils;

import dev.nookworks.registry.ModBlockEntities;
import dev.nookworks.registry.ModDataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import dev.nookworks.port.storage.ProblemReporter;
import net.minecraft.util.RandomSource;
import dev.nookworks.port.storage.ContainerHelper;
import dev.nookworks.port.core.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import dev.nookworks.port.storage.TagValueOutput;
import dev.nookworks.port.storage.ValueInput;
import dev.nookworks.port.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import dev.nookworks.port.core.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import dev.nookworks.port.core.PreRemoveSideEffects;
import dev.nookworks.port.storage.ValueIO;

/**
 * The small things standing mixed on a block ({@link SmallThingsBlock}), by their places in the order they were set down:
 * each its item (a potion that potion, a glass with the drink poured in it), and what stands in it as a vase
 * ({@link VaseSlots}). The client is told all of it, and draws each where {@link SmallThingsLayout} has it.
 */
public class SmallThingsBlockEntity extends BlockEntity implements PreRemoveSideEffects, VaseHolder {
    /** What the block's model draws: a list that is not changed once given, as it is read while a section is built. */
    public static final ModelProperty<List<Shown>> SHOWN = new ModelProperty<>();

    /**
     * A thing as it is drawn: where it stands, in pixels; the block it is drawn as (null: its renderer draws it) and
     * where that has it (null: in the middle of its model); without one, whether as its item's model or as a dish.
     */
    public record Shown(ItemStack thing, double x, double z, @Nullable BlockState look, double @Nullable [] foot, boolean asItem) {}

    private final NonNullList<ItemStack> things = NonNullList.withSize(SmallThings.MOST, ItemStack.EMPTY);
    private final VaseSlots vases = new VaseSlots(SmallThings.MOST);
    /** Worked out from the things and the way the block faces; null until asked for, and when either has changed. */
    private double @Nullable [][] spots;
    private @Nullable VoxelShape outline;
    private @Nullable VoxelShape solid;

    public SmallThingsBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SMALL_THINGS.get(), pos, state);
    }

    /** How many things stand here. */
    public int count() {
        int n = 0;
        while (n < this.things.size() && !this.things.get(n).isEmpty()) {
            n++;
        }
        return n;
    }

    /** The thing at {@code place}, with what is poured in it; empty when none stands there. */
    public ItemStack thing(int place) {
        return place >= 0 && place < this.things.size() ? this.things.get(place) : ItemStack.EMPTY;
    }

    /** The things standing here, in the order they were set down. */
    public List<ItemStack> things() {
        return new ArrayList<>(this.things.subList(0, this.count()));
    }

    public VaseSlots vases() {
        return this.vases;
    }

    private Direction facing() {
        BlockState state = this.getBlockState();
        return state.hasProperty(SmallThingsBlock.FACING) ? state.getValue(SmallThingsBlock.FACING) : Direction.SOUTH;
    }

    /** Where each thing stands, {x, z} in pixels. */
    public double[][] spots() {
        double[][] at = this.spots;
        if (at == null) {
            int count = this.count();
            double[] half = new double[count];
            boolean[] front = new boolean[count];
            for (int i = 0; i < count; i++) {
                SmallThing kind = SmallThings.kind(this.things.get(i));
                half[i] = kind.half(this.things.get(i));
                front[i] = kind.front();
            }
            this.spots = at = SmallThingsLayout.spots(half, front, this.facing());
        }
        return at;
    }

    /** The rim a flower stands at in each thing, in pixels up (0 where none can stand). */
    public double[] rims() {
        double[] rims = new double[this.count()];
        for (int i = 0; i < rims.length; i++) {
            rims[i] = Math.max(0, SmallThings.kind(this.things.get(i)).rim(this.things.get(i)));
        }
        return rims;
    }

    /** The box round the thing at {@code place}: {x0, y0, z0, x1, y1, z1} in pixels, within the block. */
    private double[] box(int place) {
        double[] at = this.spots()[place];
        ItemStack thing = this.things.get(place);
        SmallThing kind = SmallThings.kind(thing);
        double half = kind.half(thing);
        return new double[] {Math.max(0, at[0] - half), 0, Math.max(0, at[1] - half), Math.min(16, at[0] + half), Math.min(16, kind.top(thing)),
                Math.min(16, at[1] + half)};
    }

    /** Walked against: the things, not the flowers in them. */
    VoxelShape solid() {
        VoxelShape shape = this.solid;
        if (shape == null) {
            shape = Shapes.empty();
            for (int i = 0; i < this.count(); i++) {
                double[] box = this.box(i);
                shape = Shapes.or(shape, Block.box(box[0], box[1], box[2], box[3], box[4], box[5]));
            }
            this.solid = shape;
        }
        return shape;
    }

    /** Aimed at: the things, and each flower standing in one. */
    VoxelShape outline() {
        VoxelShape shape = this.outline;
        if (shape == null) {
            this.outline = shape = Shapes.or(this.solid(), VaseHolder.flowerShape(this.spots(), this.rims(), this));
        }
        return shape;
    }

    /** Which thing a click at {@code hit} is on: the one whose box it is in, else whose flower, else the nearest. -1 for none. */
    public int placeAt(BlockHitResult hit) {
        int count = this.count();
        double x = (hit.getLocation().x - this.worldPosition.getX()) * 16;
        double y = (hit.getLocation().y - this.worldPosition.getY()) * 16;
        double z = (hit.getLocation().z - this.worldPosition.getZ()) * 16;
        double e = 0.02;
        int nearest = -1;
        double least = Double.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            double[] box = this.box(i);
            double dx = Math.max(0, Math.max(box[0] - x, x - box[3]));
            double dz = Math.max(0, Math.max(box[2] - z, z - box[5]));
            if (dx <= e && dz <= e && y <= box[4] + e) {
                return i;
            }
            if (dx * dx + dz * dz < least) {
                least = dx * dx + dz * dz;
                nearest = i;
            }
        }
        int flower = VaseHolder.flowerAt(x, y, z, this.spots(), this.rims(), this);
        return flower >= 0 ? flower : nearest;
    }

    /** What is poured in the vessel at {@code place} (water, an add-on's liquid); null for nothing, or no vessel. */
    public @Nullable Fluid liquid(int place) {
        ItemStack thing = this.thing(place);
        return SmallThings.VESSEL.is(thing) ? SmallThings.poured(thing) : null;
    }

    /** The vessel at {@code place} comes to hold {@code liquid}, or nothing for null, and a flower in it stands in that. */
    void setLiquid(int place, @Nullable Fluid liquid) {
        if (!SmallThings.VESSEL.is(this.thing(place))) {
            return;
        }
        Vases.Water was = this.water(place);
        this.things.set(place, SmallThings.pour(this.things.get(place), liquid));
        this.vases.rewater(place, this.now(), was, this.water(place));
        this.updated();
    }

    /** These things and what stands in them, in place of whatever was here. */
    void set(List<ItemStack> things, VaseSlots vases) {
        this.things.clear();
        for (int i = 0; i < Math.min(things.size(), this.things.size()); i++) {
            this.things.set(i, things.get(i).copyWithCount(1));
        }
        vases.giveTo(this.vases);
        this.updated();
    }

    boolean add(ItemStack thing) {
        int n = this.count();
        if (n >= this.things.size() || thing.isEmpty()) {
            return false;
        }
        this.things.set(n, thing.copyWithCount(1));
        this.updated();
        return true;
    }

    /** The thing at {@code place} out of the set, the ones after it moving up with their flowers; empty if one stands in it. */
    ItemStack remove(int place) {
        int count = this.count();
        if (place < 0 || place >= count || this.vases.has(place)) {
            return ItemStack.EMPTY;
        }
        ItemStack taken = this.things.get(place);
        this.things.set(place, ItemStack.EMPTY);
        this.closeUp();
        this.updated();
        return taken;
    }

    /** No gaps between the places: each thing moves up over one that is gone, what stands in it with it. */
    private void closeUp() {
        int to = 0;
        for (int from = 0; from < this.things.size(); from++) {
            if (!this.things.get(from).isEmpty()) {
                if (from != to) {
                    this.things.set(to, this.things.get(from));
                    this.things.set(from, ItemStack.EMPTY);
                    this.vases.move(from, to);
                }
                to++;
            }
        }
    }

    /** Nothing left here: the things go (whoever calls has them), what stood in them to {@code vases}. */
    void clearInto(VaseSlots vases) {
        this.vases.giveTo(vases);
        this.things.clear();
        this.changed();
    }

    private long now() {
        return this.level == null ? 0 : this.level.getGameTime();
    }

    /** What a flower in the thing at {@code place} stands in. */
    public Vases.Water water(int place) {
        ItemStack thing = this.thing(place);
        return thing.isEmpty() ? Vases.Water.DRY : SmallThings.kind(thing).water(thing);
    }

    /** Whether a thing a flower can stand in is at {@code place}. */
    @Override
    public boolean holds(int place) {
        ItemStack thing = this.thing(place);
        return !thing.isEmpty() && SmallThings.kind(thing).rim(thing) >= 0;
    }

    @Override
    public ItemStack flower(int place) {
        return this.holds(place) ? this.vases.shown(place, this.now(), this.water(place)) : ItemStack.EMPTY;
    }

    @Override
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
        if (!this.vases.has(place)) { // also out of a thing that holds none any more: a pack's bottle, the pack changed
            return ItemStack.EMPTY;
        }
        ItemStack taken = this.vases.take(place, this.now(), this.water(place));
        this.updated();
        return taken;
    }

    /** Experience at work on what stands in a bottle of it, as in bottles alone ({@link PlacedBottlesBlockEntity#wonder}). */
    void wonder(RandomSource random, int odds, java.util.function.BooleanSupplier unseen) {
        for (int place = 0; place < this.count(); place++) {
            if (this.vases.has(place) && this.water(place) == Vases.Water.WONDER && random.nextInt(odds) == 0 && unseen.getAsBoolean()
                    && this.vases.wonder(place, this.now(), random)) {
                this.updated();
            }
        }
    }

    /** The shapes and the drawing are worked out anew. */
    private void changed() {
        this.spots = null;
        this.outline = null;
        this.solid = null;
        if (this.level != null && this.level.isClientSide()) {
            this.requestModelDataUpdate();
        }
    }

    private void updated() {
        this.changed();
        this.setChanged();
        if (this.level != null) {
            this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), Block.UPDATE_ALL);
        }
    }

    /** Turned, or its candles lit: laid out and drawn anew. */
    @Override
    public void setBlockState(BlockState state) {
        super.setBlockState(state);
        this.changed();
    }

    /** Each thing as it is drawn. */
    public List<Shown> shown() {
        BlockState state = this.getBlockState();
        boolean lit = state.hasProperty(SmallThingsBlock.LIT) && state.getValue(SmallThingsBlock.LIT);
        double[][] at = this.spots();
        List<Shown> shown = new ArrayList<>();
        for (int i = 0; i < at.length; i++) {
            ItemStack thing = this.things.get(i);
            SmallThing kind = SmallThings.kind(thing);
            shown.add(new Shown(thing.copy(), at[i][0], at[i][1], kind.look(thing, this.facing(), lit, !this.flower(i).isEmpty()), kind.foot(thing),
                    kind.asItem()));
        }
        return List.copyOf(shown);
    }

    @Override
    public ModelData getModelData() {
        return ModelData.builder().with(SHOWN, this.shown()).build();
    }

    /** Broken, everything drops: a drink is spilt, as from a glass broken alone. */
    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        PreRemoveSideEffects.super.preRemoveSideEffects(pos, state);
        if (this.level != null && !this.level.isClientSide()) {
            for (ItemStack flower : this.vases.takeAll(this.now(), this::water)) {
                Containers.dropItemStack(this.level, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, flower);
            }
            for (ItemStack thing : this.things()) {
                Containers.dropItemStack(this.level, pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5,
                        SmallThings.VESSEL.is(thing) ? SmallThings.pour(thing, null) : thing.copy());
            }
            this.things.clear(); // dropped, so gone from here
        }
    }

    /**
     * The things without what is poured in them, that by name beside them: a glass of a drink whose add-on is gone is an
     * empty glass then, where an item naming it would not be read at all.
     */
    private void save(ValueOutput output) {
        NonNullList<ItemStack> bare = NonNullList.withSize(this.things.size(), ItemStack.EMPTY);
        for (int i = 0; i < this.things.size(); i++) {
            ItemStack thing = this.things.get(i);
            var poured = thing.get(ModDataComponents.POURED.get());
            if (poured != null) {
                output.putString("liquid_" + i, BuiltInRegistries.FLUID.getKey(poured.value()).toString());
            }
            bare.set(i, poured == null ? thing : SmallThings.pour(thing, null));
        }
        ContainerHelper.saveAllItems(output, bare, true);
        this.vases.save(output);
    }

    @Override
    protected void saveAdditional(CompoundTag portTag, HolderLookup.Provider portLookup) {
        ValueOutput output = ValueIO.output(this, portTag, portLookup); // PORT: 1.21.1 hands a tag
        super.saveAdditional(portTag, portLookup);
        this.save(output);
    }

    @Override
    protected void loadAdditional(CompoundTag portTag, HolderLookup.Provider portLookup) {
        ValueInput input = ValueIO.input(this, portTag, portLookup); // PORT: 1.21.1 hands a tag
        super.loadAdditional(portTag, portLookup);
        this.things.clear();
        ContainerHelper.loadAllItems(input, this.things);
        for (int i = 0; i < this.things.size(); i++) {
            Fluid liquid = input.getString("liquid_" + i).map(ResourceLocation::tryParse)
                    .flatMap(id -> id == null ? java.util.Optional.empty() : BuiltInRegistries.FLUID.getOptional(id)).orElse(null);
            if (liquid != null && SmallThings.VESSEL.is(this.things.get(i))) {
                this.things.set(i, SmallThings.pour(this.things.get(i), liquid));
            }
        }
        this.vases.load(input, place -> !this.things.get(place).isEmpty());
        this.closeUp(); // over a thing whose mod is gone
        this.changed();
        if (this.level != null && this.level.isClientSide()) {
            this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), Block.UPDATE_IMMEDIATE);
        }
    }

    /** What stands here may no longer be what the block was saved with (a mod gone, a pack's bottle that glows now). */
    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level instanceof net.minecraft.server.level.ServerLevel server) {
            BlockPos pos = this.worldPosition;
            server.getServer().execute(() -> {
                if (!this.isRemoved() && server.getBlockEntity(pos) == this && server.getBlockState(pos).getBlock() instanceof SmallThingsBlock) {
                    SmallThings.settle(server, pos, this);
                }
            });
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
            this.save(output);
            return output.buildResult();
        }
    }
}

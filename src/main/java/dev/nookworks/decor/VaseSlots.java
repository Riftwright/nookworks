package dev.nookworks.decor;

import java.util.Arrays;
import java.util.function.IntFunction;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import dev.nookworks.registry.ModDataComponents;
import dev.nookworks.registry.ModItems;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * The flowers standing in a set of vases - the bottles set down on a block, or the wine glasses or mugs there - one to
 * a vase ({@link Vases}): what stands in each, as it was put in, the way it was turned to face whoever put it in, and
 * when it was put in, which with the vessel's {@link Vases.Water} says whether a cut flower has wilted by now. Nothing
 * ticks: wilting is worked out when it is looked at (drawn, taken out, dropped), on either side, from the game's time.
 */
public final class VaseSlots {
    /** A flower in the vase at {@code place}: as saved, one entry for each vase that has one. */
    record Entry(int place, ItemStack flower, float turn, long since) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, 15).fieldOf("place").forGetter(Entry::place),
                ItemStack.CODEC.fieldOf("flower").forGetter(Entry::flower),
                Codec.FLOAT.optionalFieldOf("turn", 0.0F).forGetter(Entry::turn),
                Codec.LONG.optionalFieldOf("since", 0L).forGetter(Entry::since)
        ).apply(i, Entry::new));
    }

    private final ItemStack[] flowers;
    private final float[] turns;
    private final long[] since;

    public VaseSlots(int size) {
        this.flowers = new ItemStack[size];
        Arrays.fill(this.flowers, ItemStack.EMPTY);
        this.turns = new float[size];
        this.since = new long[size];
    }

    public int size() {
        return this.flowers.length;
    }

    /** What stands in the vase at {@code place}, as it was put in (empty: nothing); see {@link #shown} for what it is now. */
    public ItemStack flower(int place) {
        return this.flowers[place];
    }

    public boolean has(int place) {
        return !this.flowers[place].isEmpty();
    }

    /** Which way it faces, in degrees as an entity's yaw: whoever put it in, looking at it. */
    public float turn(int place) {
        return this.turns[place];
    }

    /** How far its stem is cut back, 0 to 2. */
    public int cut(int place) {
        return CutFlowers.stemCut(this.flowers[place]);
    }

    /** Whether the cut flower at {@code place} has wilted by {@code now}, standing in {@code water}. */
    public boolean withered(int place, long now, Vases.Water water) {
        ItemStack flower = this.flowers[place];
        return water == Vases.Water.DRY && flower.is(ModItems.CUT_FLOWER.get()) && now - this.since[place] >= Vases.freshness(flower);
    }

    /** What stands at {@code place} by {@code now}: a cut flower wilted away is its twig. */
    public ItemStack shown(int place, long now, Vases.Water water) {
        return this.withered(place, now, water) ? Vases.twig(this.flowers[place]) : this.flowers[place];
    }

    /**
     * Stands one of {@code held} at {@code place}, turned to {@code turn}, from {@code now}, in {@code water} (a cut
     * flower put in anything but water or nothing is a twig at once); what stood there is handed back, as {@link #take}
     * gives it (empty if nothing did).
     */
    public ItemStack put(int place, ItemStack held, float turn, long now, Vases.Water water) {
        ItemStack was = this.take(place, now, water);
        ItemStack flower = held.copyWithCount(1);
        if (water == Vases.Water.SPOILS && flower.is(ModItems.CUT_FLOWER.get())) {
            flower = Vases.twig(flower);
        }
        this.flowers[place] = flower;
        this.turns[place] = turn;
        this.since[place] = now;
        return was;
    }

    /**
     * What stands at {@code place}, taken out at {@code now}: a cut flower with the time it spent out of water used up
     * (fresh again from water), or its twig if it wilted there. Empty when nothing stood there.
     */
    public ItemStack take(int place, long now, Vases.Water water) {
        ItemStack flower = this.flowers[place];
        if (flower.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack taken;
        if (this.withered(place, now, water)) {
            taken = Vases.twig(flower);
        } else if (flower.is(ModItems.CUT_FLOWER.get()) && water.keeps()) {
            taken = Vases.withFreshness(flower.copy(), Vases.LIFE);
        } else if (flower.is(ModItems.CUT_FLOWER.get()) && water == Vases.Water.DRY) {
            taken = Vases.withFreshness(flower.copy(), Vases.freshness(flower) - (now - this.since[place]));
        } else {
            taken = flower.copy();
        }
        this.flowers[place] = ItemStack.EMPTY;
        return taken;
    }

    /**
     * The vessel at {@code place} came to hold {@code becomes} at {@code now}, where it held {@code was} (water poured in
     * or taken out): what stands in it goes on from now - a cut flower wilted already stays a twig, one taken from water
     * starts its day afresh, one given water keeps.
     */
    public void rewater(int place, long now, Vases.Water was, Vases.Water becomes) {
        ItemStack flower = this.flowers[place];
        if (flower.isEmpty()) {
            return;
        }
        if (this.withered(place, now, was)) {
            this.flowers[place] = Vases.twig(flower);
        } else if (flower.is(ModItems.CUT_FLOWER.get())) {
            long left = was.keeps() ? Vases.LIFE : Vases.freshness(flower) - (now - this.since[place]);
            flower = Vases.withFreshness(flower.copy(), becomes.keeps() ? Vases.LIFE : left);
            this.flowers[place] = becomes == Vases.Water.SPOILS ? Vases.twig(flower) : flower;
        }
        this.since[place] = now;
    }

    /**
     * What stands at {@code place} becomes another flower (experience's wonder, {@link Vases.Water#WONDER}): a cut flower
     * one of any other there is, a twig one of any; its stem as long as it was, turned as it was, fresh. False when what
     * stands there is neither (a pack's), or nothing does.
     */
    public boolean wonder(int place, long now, RandomSource random) {
        ItemStack was = this.flowers[place];
        if (!was.is(ModItems.CUT_FLOWER.get()) && !was.is(ModItems.DEAD_TWIG.get())) {
            return false;
        }
        Identifier from = was.is(ModItems.CUT_FLOWER.get()) ? was.get(ModDataComponents.FLOWER.get()) : null;
        java.util.List<ItemStack> others = CutFlowers.all().stream()
                .filter(stack -> !java.util.Objects.equals(stack.get(ModDataComponents.FLOWER.get()), from)).toList();
        if (others.isEmpty()) {
            return false;
        }
        ItemStack becomes = others.get(random.nextInt(others.size())).copy();
        int stem = CutFlowers.stemCut(was);
        if (stem > 0) {
            becomes.set(ModDataComponents.STEM_CUT.get(), stem);
        }
        this.flowers[place] = becomes;
        this.since[place] = now;
        return true;
    }

    public void turnTo(int place, float turn) {
        if (this.has(place)) {
            this.turns[place] = turn;
        }
    }

    /** Cuts the stem at {@code place} back a step; false when nothing stands there, or it is as short as it goes. */
    public boolean cutBack(int place) {
        int cut = this.cut(place);
        if (!this.has(place) || cut >= CutFlowers.MAX_STEM_CUT) {
            return false;
        }
        this.flowers[place].set(ModDataComponents.STEM_CUT.get(), cut + 1);
        return true;
    }

    /** Moves what stands at {@code from} to {@code to}, as it is, leaving {@code from} empty. */
    public void move(int from, int to) {
        this.flowers[to] = this.flowers[from];
        this.turns[to] = this.turns[from];
        this.since[to] = this.since[from];
        this.flowers[from] = ItemStack.EMPTY;
    }

    /** What stands in each vase to the same place of {@code other}, as it stands, in place of what was there; then none stands here. */
    void giveTo(VaseSlots other) {
        for (int place = 0; place < Math.min(this.flowers.length, other.flowers.length); place++) {
            other.flowers[place] = this.flowers[place];
            other.turns[place] = this.turns[place];
            other.since[place] = this.since[place];
        }
        this.clear();
    }

    public void clear() {
        Arrays.fill(this.flowers, ItemStack.EMPTY);
    }

    /** Everything standing, as it would be taken out at {@code now}, each vase's water by its place; then none stands. */
    public java.util.List<ItemStack> takeAll(long now, IntFunction<Vases.Water> water) {
        java.util.List<ItemStack> all = new java.util.ArrayList<>();
        for (int place = 0; place < this.flowers.length; place++) {
            ItemStack taken = this.take(place, now, water.apply(place));
            if (!taken.isEmpty()) {
                all.add(taken);
            }
        }
        return all;
    }

    public void save(ValueOutput output) {
        ValueOutput.TypedOutputList<Entry> list = output.list("flowers", Entry.CODEC);
        for (int place = 0; place < this.flowers.length; place++) {
            if (this.has(place)) {
                list.add(new Entry(place, this.flowers[place], this.turns[place], this.since[place]));
            }
        }
    }

    /** Reads what {@link #save} wrote; a vase {@code exists} says has gone keeps nothing. */
    public void load(ValueInput input, java.util.function.IntPredicate exists) {
        this.clear();
        for (Entry entry : input.listOrEmpty("flowers", Entry.CODEC)) {
            if (entry.place() < this.flowers.length && exists.test(entry.place())) {
                this.flowers[entry.place()] = entry.flower();
                this.turns[entry.place()] = entry.turn();
                this.since[entry.place()] = entry.since();
            }
        }
    }
}

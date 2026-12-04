package dev.nookworks.decor;

import com.mojang.serialization.Codec;

import dev.nookworks.Nookworks;
import dev.nookworks.registry.ModDataComponents;
import dev.nookworks.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What stands in a vase - a set-down bottle, a wine glass, a mug - and how long it lasts there (the user, 2026-12-01).
 * A Cut Flower ({@link CutFlowers}) or a Dead Twig stands in any of them. In water it keeps; in an empty vessel it lasts
 * {@link #LIFE} and wilts to a twig; in experience it keeps and now and then, unseen, turns into another flower, a twig
 * coming back as one ({@link Water#WONDER}, the user, 2026-12-01); in anything else - honey, oil, wood vinegar, a potion
 * that is not water - it is a twig at once. A twig stays a twig wherever it stands but in experience.
 * <p>
 * How fresh a cut flower is rides on the item ({@link ModDataComponents#FRESHNESS}): the time it spent in an empty
 * vessel is used up, taken out or not, and water gives it back - so it cannot be kept by being taken out and put back.
 * It keeps as it is anywhere else: in a hand, a chest, a hopper.
 */
public final class Vases {
    /** How long a cut flower lasts out of water: a day, put in one morning and wilted by the next. */
    public static final int LIFE = 24000;
    /** What stands in a vase: a Cut Flower, a Dead Twig (and whatever a pack adds, drawn as its item). */
    public static final TagKey<Item> STANDS = TagKey.create(Registries.ITEM, Nookworks.id("vase_flowers"));

    /**
     * What a vessel holds, as far as a flower standing in it goes: for a set-down bottle, its {@link BottleLook}'s
     * {@code vase} if it names one ({@link #of}).
     */
    public enum Water implements StringRepresentable {
        /** Water: a flower keeps. */
        WATER("water"),
        /** Nothing: it lasts {@link #LIFE}. */
        DRY("dry"),
        /** Anything else: it is a twig at once. */
        SPOILS("spoils"),
        /**
         * Experience (the user, 2026-12-01: 経験値入りの瓶に花を挿した時には特殊な効果を - ちょっと不思議・ランダム要素): a flower
         * keeps, as in water, and now and then, while nobody sees it ({@link #seen}), it is another flower; a twig in it
         * comes back as one ({@link VaseSlots#wonder}).
         */
        WONDER("wonder");

        public static final Codec<Water> CODEC = StringRepresentable.fromEnum(Water::values);
        private final String name;

        Water(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return this.name;
        }

        /** Whether a cut flower keeps in it: water, or experience. */
        public boolean keeps() {
            return this == WATER || this == WONDER;
        }
    }

    /**
     * How often what stands in experience changes: one random tick of the bottles in this many, for each bottle - at the
     * default random tick speed a block's random tick comes about every 1,365 ticks, so about every half a day (12,000
     * ticks) of the bottles going unseen near a player.
     */
    public static final int WONDER_ODDS = 8;
    /** How far a player is taken to see a vase at all: further off, a flower is a speck. */
    public static final double SIGHT = 96;

    private Vases() {}

    /** Whether {@code stack} stands in a vase. */
    public static boolean stands(ItemStack stack) {
        return stack.is(STANDS);
    }

    /**
     * What a set-down bottle holds, for a flower in it: what its {@link BottleLook} says ({@code "vase"}), else a potion
     * by what is in it (water, or not), an empty bottle (a glass bottle, or one set down with no colour) nothing, and any
     * other something that spoils a flower.
     */
    public static Water of(ItemStack bottle) {
        BottleLook look = BottleLook.of(bottle);
        if (look != null && look.vase().isPresent()) {
            return look.vase().get();
        }
        PotionContents contents = bottle.get(DataComponents.POTION_CONTENTS);
        if (contents != null) {
            return contents.is(Potions.WATER) ? Water.WATER : Water.SPOILS;
        }
        return bottle.is(Items.GLASS_BOTTLE) || look != null && look.color().isEmpty() ? Water.DRY : Water.SPOILS;
    }

    /**
     * Whether any player could be looking at the vase at {@code pos}: one near enough, facing it (within about a right
     * angle either side of where they look, so a camera behind them in third person counts too), with nothing solid to
     * the eye between - a pane or glass is seen through. What stands in experience changes only when nobody is.
     */
    public static boolean seen(ServerLevel level, BlockPos pos) {
        for (Player player : level.players()) {
            if (seenBy(player, level, pos)) {
                return true;
            }
        }
        return false;
    }

    /** Whether {@code player} could be looking at the vase at {@code pos} ({@link #seen}). */
    public static boolean seenBy(Player player, Level level, BlockPos pos) {
        if (!player.isAlive() || player.level() != level) {
            return false;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle(); // where they look (getViewVector goes by the head, which a player's may lag)
        // the bottles, and the flowers' blooms over them
        for (Vec3 at : new Vec3[] {new Vec3(pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5),
                new Vec3(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5)}) {
            Vec3 to = at.subtract(eye);
            double far = to.length();
            if (far > SIGHT) {
                continue;
            }
            if (far < 1.0) {
                return true;
            }
            if (look.dot(to) / far < -0.2) {
                continue; // behind them
            }
            BlockHitResult hit = level.clip(new ClipContext(eye, at, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
            if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos)) {
                return true;
            }
        }
        return false;
    }

    /** How long {@code stack} (a cut flower) has left out of water. */
    public static int freshness(ItemStack stack) {
        return Math.max(0, Math.min(LIFE, stack.getOrDefault(ModDataComponents.FRESHNESS.get(), LIFE)));
    }

    /**
     * How finely freshness is kept: to the nearest minute, so cut flowers of a kind stack again (to the tick, one put in
     * an empty mug for a moment never went back on its stack: r26), and one taken straight back out is still fresh.
     */
    public static final int FRESH_STEP = 1200;

    /** {@code stack} with {@code ticks} left out of water, to the nearest {@link #FRESH_STEP}: a fresh one carries no mark. */
    static ItemStack withFreshness(ItemStack stack, long ticks) {
        ticks = Math.round(ticks / (double) FRESH_STEP) * FRESH_STEP;
        if (ticks >= LIFE) {
            stack.remove(ModDataComponents.FRESHNESS.get());
        } else {
            stack.set(ModDataComponents.FRESHNESS.get(), (int) Math.max(0, ticks));
        }
        return stack;
    }

    /** The Dead Twig {@code flower} comes to, its stem as long as it was. */
    public static ItemStack twig(ItemStack flower) {
        ItemStack twig = new ItemStack(ModItems.DEAD_TWIG.get());
        Integer cut = flower.get(ModDataComponents.STEM_CUT.get());
        if (cut != null) {
            twig.set(ModDataComponents.STEM_CUT.get(), cut);
        }
        return twig;
    }

    /**
     * Whether {@code a} and {@code b} are the same thing to stand in a vase: the same flower with its stem as long (how
     * fresh is not seen), the same twig, or the same item.
     */
    public static boolean same(ItemStack a, ItemStack b) {
        if (!a.is(b.getItem())) {
            return false;
        }
        if (a.is(ModItems.CUT_FLOWER.get()) || a.is(ModItems.DEAD_TWIG.get())) {
            return CutFlowers.stemCut(a) == CutFlowers.stemCut(b)
                    && java.util.Objects.equals(a.get(ModDataComponents.FLOWER.get()), b.get(ModDataComponents.FLOWER.get()));
        }
        return ItemStack.isSameItemSameComponents(a, b);
    }
}

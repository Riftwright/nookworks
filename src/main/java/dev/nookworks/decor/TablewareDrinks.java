package dev.nookworks.decor;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.fluid.Bottles;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/**
 * Add-ons' drinks in Wine Glasses, Mugs and any other {@link TablewareBlock} (2026-12-08, for the drinks add-on: the
 * user wants its wine, beer, tea and coffee poured into Nookworks' glasses and mugs). A liquid that may be served is
 * one in the fluid tag {@code #nookworks:served_in_tableware}, or one an add-on registers a {@link Sip} for. It is poured
 * from its bottle ({@link Bottles}) into the vessel clicked (never from a bucket, as water is not), and taken back up
 * with a glass bottle; it shows in its bottle's colour (the item data map {@code nookworks:placed_bottle}), and a cut
 * flower standing in it does what one does in its bottle ({@link Vases#of}). An empty hand on a vessel holding a
 * liquid that has a sip drinks it: the vessel is left empty and the add-on's sip says what drinking it does.
 */
public final class TablewareDrinks {
    /** Liquids that may be poured into tableware, beside the ones with a sip; empty in Nookworks. */
    public static final TagKey<Fluid> SERVED = TagKey.create(Registries.FLUID, Nookworks.id("served_in_tableware"));

    /** What drinking a liquid from a set-down vessel does, for the player who drinks it. */
    @FunctionalInterface
    public interface Sip {
        /**
         * {@code player} drinks {@code liquid} from one of {@code vessels} (the block's state before it is emptied), on
         * the server. False leaves the vessel full: nothing was drunk.
         */
        boolean drink(Player player, Fluid liquid, BlockState vessels);
    }

    /** What an empty hand on a vessel of a mixed set ({@link SmallThingsBlock}) does in place of drinking from it there. */
    @FunctionalInterface
    public interface Taking {
        /**
         * {@code player}'s empty hand is on the vessel at {@code place} of the set at {@code pos}, on either side: what came
         * of it, or null to have it drunk from as it stands. {@link TablewareBlock#liquid} says what it holds, and
         * {@link SmallThings#take} gives it, on the server, out of the set.
         */
        @Nullable InteractionResult take(Level level, BlockPos pos, Player player, int place);
    }

    private static final java.util.List<Taking> TAKINGS = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** An add-on's {@link Taking}: drinks taken up into the hand. At setup. */
    public static void register(Taking taking) {
        TAKINGS.add(taking);
    }

    /** Takes one away again (for tests). */
    public static void unregister(Taking taking) {
        TAKINGS.remove(taking);
    }

    static @Nullable InteractionResult taken(Level level, BlockPos pos, Player player, int place) {
        for (Taking taking : TAKINGS) {
            InteractionResult result = taking.take(level, pos, player, place);
            if (result != null) {
                return result;
            }
        }
        return null;
    }

    private static final Map<Fluid, Sip> SIPS = new ConcurrentHashMap<>();

    private TablewareDrinks() {}

    /** {@code liquid} may be served in tableware, and drinking it does what {@code sip} does. At setup. */
    public static void register(Fluid liquid, Sip sip) {
        SIPS.put(source(liquid), sip);
    }

    /** Takes a sip away again (for tests). */
    public static void unregister(Fluid liquid) {
        SIPS.remove(source(liquid));
    }

    /** The still form of {@code liquid}, which vessels hold. */
    public static Fluid source(Fluid liquid) {
        return liquid instanceof FlowingFluid flowing ? flowing.getSource() : liquid;
    }

    /** Whether {@code liquid} may be poured into tableware: water, a liquid in the tag, or one with a sip. */
    public static boolean servable(@Nullable Fluid liquid) {
        if (liquid == null || liquid == Fluids.EMPTY) {
            return false;
        }
        Fluid still = source(liquid);
        return still.isSame(Fluids.WATER) || SIPS.containsKey(still) || still.defaultFluidState().is(SERVED);
    }

    /** The sip registered for {@code liquid}, or null when drinking it from tableware does nothing. */
    public static @Nullable Sip sip(Fluid liquid) {
        return SIPS.get(source(liquid));
    }

    /** {@code liquid}'s bottle, which a glass bottle takes it back up as; empty when it has none. */
    public static ItemStack bottle(Fluid liquid) {
        return Bottles.filled(source(liquid));
    }

    /** The colour {@code liquid} shows in a vessel, opaque RGB: its bottle's ({@link BottleLook#liquid}); a grey without one. */
    public static int color(@Nullable Fluid liquid) {
        if (liquid == null) {
            return -1;
        }
        int color = BottleLook.liquid(bottle(liquid));
        return color == -1 ? 0xFF9A9A9A : color;
    }

    /** What a cut flower standing in {@code liquid} does: what it does in the liquid's bottle. */
    public static Vases.Water vase(@Nullable Fluid liquid) {
        if (liquid == null) {
            return Vases.Water.DRY;
        }
        if (source(liquid).isSame(Fluids.WATER)) {
            return Vases.Water.WATER;
        }
        ItemStack bottle = bottle(liquid);
        return bottle.isEmpty() ? Vases.Water.SPOILS : Vases.of(bottle);
    }
}

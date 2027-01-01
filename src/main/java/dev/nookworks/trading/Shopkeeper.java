package dev.nookworks.trading;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * For add-ons: one who trades and lives in a house of its own, and minds a {@link TradingCounterBlockEntity Trading
 * Counter} set in that house (the user, 2026-12-29, of Nook Endear's small endermen). A villager stands behind its
 * counter for good; one of these goes about, and comes when there is something to sell: payment in for a ticked trade,
 * the counter {@link #come calls} it, it walks to the cell behind the counter, and sells from there.
 *
 * <p>Which houses there are, and who lives in them, an add-on says by its {@link Houses}, given to
 * {@link Shopkeepers#register}. All of it is asked on the server's own thread.
 */
public interface Shopkeeper {
    /** Whoever it is, in the world: its name, its offers, whether a player trades with it are read off it. */
    AbstractVillager body();

    /** Why it sells nothing over a counter {@code owner} set down (null: nobody did), or null if it does. */
    @Nullable Refusal refuses(@Nullable UUID owner);

    /**
     * There is a trade to make at the counter before {@code cell}: to come and stand there. Said again every second for as
     * long as there is, while it is on its way and while it sells.
     */
    void come(BlockPos cell);

    /**
     * {@code offer} was sold over a counter, and its use is counted already: what else a trade is to it - its experience,
     * when its stock comes back. No player traded, so not by {@code notifyTrade}, which tells other mods of one.
     */
    void sold(MerchantOffer offer);

    /** In how many ticks its stock is whole again; 0 while it is. */
    long restocksIn();

    /** How many of what {@code offer} asks first it wants from {@code owner}. */
    default int price(MerchantOffer offer, @Nullable UUID owner) {
        return offer.getItemCostA().count();
    }

    /**
     * Whether what it deals in may be drawn anew, as a villager's never traded with is by its counter's button; null if its
     * trades are not drawn by lot, and then its counter has no such button. That it has none, or that a player trades with it
     * just then, the counter sees for itself.
     */
    default @Nullable Redraw redraws() {
        return null;
    }

    /** It draws its trades anew: only while {@link #redraws} says {@link Redraw#MAY}, and whoever clicked may deal on the land. */
    default void redraw() {}

    enum Redraw {
        /** Nobody has traded with it yet. */
        MAY,
        /** Somebody has: its trades stay as they are. */
        TRADED
    }

    enum Refusal {
        /** Its house is none any more. */
        HOUSE_AMISS,
        /** With whoever set the counter down. */
        UPSET
    }

    /** A house as a counter finds it, and who lives there: null for nobody, or nobody who is about. */
    record House(@Nullable Shopkeeper keeper) {}

    /** An add-on's houses. */
    interface Houses {
        /**
         * The house {@code cell} lies in, the place behind a counter; null if in none. Asked every few seconds by each
         * counter without a villager, so it may look at a whole room.
         */
        @Nullable House at(ServerLevel level, BlockPos cell);

        /** Whether {@code type} is of those who live in such houses: let out of a Mob Bottle at a counter, one moves in. */
        boolean takes(EntityType<?> type);

        /** {@code newcomer}, just let out in {@code cell}, lives in the house there from now on: nobody else does. */
        void moveIn(ServerLevel level, BlockPos cell, Entity newcomer);

        /**
         * What to do at {@code cell} so that one of them sells over the counter before it, said in the counter's empty list
         * while it has no trades to show: the house is none yet, nobody lives there, or whoever does deals in nothing. Null
         * where the counter's own words will do - in no house those are a villager's, so where one of these is likelier
         * wanted, in their own dimension or in a room half made for them, this says so. Room for nine lines of 111 pixels.
         * Asked every few seconds by each counter in no house with no villager, and by one whose screen is open.
         */
        default @Nullable Component hint(ServerLevel level, BlockPos cell) {
            return null;
        }
    }
}

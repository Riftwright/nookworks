package dev.nookworks.trading;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;

/** The houses add-ons know of, whose dwellers mind the Trading Counters in them: see {@link Shopkeeper}. */
public final class Shopkeepers {
    private static final List<Shopkeeper.Houses> HOUSES = new CopyOnWriteArrayList<>();

    /** For add-ons: from now on a counter in one of these houses is minded by whoever lives there. As the mod is set up. */
    public static void register(Shopkeeper.Houses houses) {
        HOUSES.add(houses);
    }

    /** The house {@code cell} lies in, or null. */
    static Shopkeeper.@Nullable House at(ServerLevel level, BlockPos cell) {
        for (Shopkeeper.Houses houses : HOUSES) {
            Shopkeeper.House house = houses.at(level, cell);
            if (house != null) {
                return house;
            }
        }
        return null;
    }

    /** What to do at {@code cell} for one of theirs to sell there, or null: see {@link Shopkeeper.Houses#hint}. */
    static @Nullable Component hint(ServerLevel level, BlockPos cell) {
        for (Shopkeeper.Houses houses : HOUSES) {
            Component hint = houses.hint(level, cell);
            if (hint != null) {
                return hint;
            }
        }
        return null;
    }

    /** Whose houses {@code type} lives in, or null for one that lives in none. */
    static Shopkeeper.@Nullable Houses of(EntityType<?> type) {
        for (Shopkeeper.Houses houses : HOUSES) {
            if (houses.takes(type)) {
                return houses;
            }
        }
        return null;
    }

    private Shopkeepers() {}
}

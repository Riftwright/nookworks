package dev.nookworks.gametest.fuzz;

import java.util.OptionalInt;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.GameType;

/** A player in survival who hovers, takes no harm, and opens screens without telling a client there is none of. */
final class FuzzPlayer extends ServerPlayer {
    private int opened;

    private FuzzPlayer(MinecraftServer server, ServerLevel level, CommonListenerCookie cookie) {
        super(server, level, cookie.gameProfile(), cookie.clientInformation());
    }

    static FuzzPlayer join(ServerLevel level, int number) {
        MinecraftServer server = level.getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(new UUID(0x4E6F6F6BL, number), "fuzz-" + number), false);
        FuzzPlayer player = new FuzzPlayer(server, level, cookie);
        var connection = new net.minecraft.network.Connection(PacketFlow.SERVERBOUND); // in full: a player has a Connection of its own (a waypoint's)
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.steady();
        return player;
    }

    void steady() {
        this.getAbilities().mayfly = true;
        this.getAbilities().flying = true;
        this.getAbilities().invulnerable = true;
        this.setDeltaMovement(0, 0, 0);
        this.setHealth(this.getMaxHealth());
        this.getFoodData().setFoodLevel(20);
    }

    @Override
    public OptionalInt openMenu(MenuProvider provider) {
        if (provider == null) {
            return OptionalInt.empty();
        }
        if (this.containerMenu != this.inventoryMenu) {
            this.doCloseContainer();
        }
        AbstractContainerMenu menu = provider.createMenu(++this.opened, this.getInventory(), this);
        if (menu == null) {
            return OptionalInt.empty();
        }
        this.containerMenu = menu;
        return OptionalInt.of(this.opened);
    }
}

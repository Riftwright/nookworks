package dev.nookworks.gametest;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import org.jspecify.annotations.Nullable;

/**
 * Players for the tests, in the level as a joining player is. Unlike the helper's own mock (deprecated), whose game mode
 * is creative whatever it is set to - a test that set it to survival or spectator still had a creative player, and
 * passed whether or not the code under test looked - this one is in the game mode it is set to. It is creative to begin
 * with, as the helper's was. And it is taken out of the level when the test ends, passed or failed: one left behind
 * lets vanilla's despawning and spawners near it run.
 */
public final class MockPlayers {
    private MockPlayers() {}

    public static ServerPlayer inLevel(GameTestHelper helper) {
        return inLevel(helper, GameType.CREATIVE);
    }

    public static ServerPlayer inLevel(GameTestHelper helper, GameType mode) {
        return join(helper, mode, null);
    }

    /** {@link #inLevel}, putting each line it is shown over its hotbar into {@code said} (a refused click's reason). */
    public static ServerPlayer hearing(GameTestHelper helper, GameType mode, List<Component> said) {
        return join(helper, mode, said, UUID.randomUUID());
    }

    /** {@link #hearing}, with each line of the game's that it is shown in the chat put into {@code chat}. */
    public static ServerPlayer hearing(GameTestHelper helper, GameType mode, List<Component> said, List<Component> chat) {
        return join(helper, mode, said, chat, UUID.randomUUID());
    }

    /** {@link #inLevel}, as the player of {@code id} joining: one who was away, coming back (what was kept for them is given). */
    public static ServerPlayer joining(GameTestHelper helper, GameType mode, UUID id) {
        return join(helper, mode, null, id);
    }

    /** How many sleep: the game tells everyone in the dimension as someone lies down, in whatever test that is. */
    private static boolean ofTheNight(Component message) {
        return message.getContents() instanceof TranslatableContents words && words.getKey().startsWith("sleep.");
    }

    private static ServerPlayer join(GameTestHelper helper, GameType mode, @Nullable List<Component> said) {
        return join(helper, mode, said, UUID.randomUUID());
    }

    private static ServerPlayer join(GameTestHelper helper, GameType mode, @Nullable List<Component> said, UUID id) {
        return join(helper, mode, said, null, id);
    }

    private static ServerPlayer join(GameTestHelper helper, GameType mode, @Nullable List<Component> said, @Nullable List<Component> chat, UUID id) {
        MinecraftServer server = helper.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, "test-mock-player"), false);
        ServerPlayer player = said == null ? new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation())
                : new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation()) {
                    @Override
                    public void sendOverlayMessage(Component message) {
                        if (!ofTheNight(message)) {
                            said.add(message);
                        }
                        super.sendOverlayMessage(message);
                    }

                    @Override
                    public void sendSystemMessage(Component message) {
                        if (chat != null) {
                            chat.add(message);
                        }
                        super.sendSystemMessage(message);
                    }
                };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(mode);
        // Facing south, head and all. 26.4 turns a new living thing any way round (26.3 at most 6 degrees: radians taken
        // for degrees), and a test aims its player with snapTo, which leaves the head - and the view, which follows the
        // head - where it was.
        player.setYRot(0.0F);
        player.setYBodyRot(0.0F);
        player.setYHeadRot(0.0F);
        player.yHeadRotO = 0.0F;
        player.setOldPosAndRot();
        AfterTest.undo(helper, () -> {
            if (server.getPlayerList().getPlayer(player.getUUID()) == player) {
                server.getPlayerList().remove(player); // unless the test took it out itself
            }
        });
        return player;
    }
}

package dev.nookworks.ifworld;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;

import org.jspecify.annotations.Nullable;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import dev.nookworks.Nookworks;
import dev.nookworks.travel.DaemonDestinations;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.dimension.DimensionType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.minecraft.commands.CommandPermissionLevels;

/**
 * {@code /nookworks if}, for operators: {@code info} (its number and where its mirrors stand), {@code home <players>}
 * (out of the If and home, for whoever is lost there), and {@code reset} (the If taken away at the next start, so its
 * mirror can be rolled again; whoever is in it now is sent home first).
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public final class IfCommands {
    private IfCommands() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        if (!offered(dev.nookworks.feature.WorldFeatures.folder())) {
            return;
        }
        tree(event.getDispatcher());
    }

    /** The command put into {@code dispatcher}; also by the test that has the game build 26.4's tree of it. */
    public static void tree(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(Nookworks.MODID).requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("if")
                        .then(Commands.literal("info").executes(c -> info(c.getSource())))
                        .then(Commands.literal("home").then(Commands.argument("players", EntityArgument.players())
                                .executes(c -> home(c.getSource(), EntityArgument.getPlayers(c, "players")))))
                        .then(Commands.literal("reset").executes(c -> reset(c.getSource())))));
    }

    /**
     * Whether the world in folder {@code world} (null: none yet) has an If to see to: the part on, or one made before it was
     * switched off - whoever logged out there is still in it (the review before 1.15.0). Asked as the world's data packs
     * load, its parts known and its folder there, but no level yet. Public for tests.
     */
    public static boolean offered(@Nullable Path world) {
        return dev.nookworks.feature.Features.enabled("if_world")
                || world != null && Files.isDirectory(DimensionType.getStorageFolder(IfWorld.KEY, world));
    }

    private static int info(CommandSourceStack source) {
        MinecraftServer server = source.getServer();
        IfWorld world = IfWorld.get(server);
        if (world.resetPending()) {
            source.sendSuccess(() -> Component.translatable("commands.nookworks.if.reset_pending", world.number()), false);
        } else if (world.rolled()) {
            source.sendSuccess(() -> Component.translatable("commands.nookworks.if.number", world.number()), false);
        } else {
            source.sendSuccess(() -> Component.translatable("commands.nookworks.if.not_rolled", world.faces().size(), IfWorld.THROWS), false);
        }
        for (GlobalPos mirror : new GlobalPos[] {world.homeMirror(), world.mirrorFor(IfWorld.KEY)}) {
            if (mirror != null) {
                BlockPos at = mirror.pos();
                source.sendSuccess(() -> Component.translatable("commands.nookworks.if.mirror", DaemonDestinations.name(mirror.dimension()),
                        at.getX(), at.getY(), at.getZ()), false);
            }
        }
        return world.faces().size();
    }

    private static int home(CommandSourceStack source, Collection<ServerPlayer> players) {
        List<ServerPlayer> inside = players.stream().filter(player -> player.level().dimension().equals(IfWorld.KEY)).toList();
        List<ServerPlayer> sent = inside.stream().filter(IfTravel::wentHome).toList();
        source.sendSuccess(() -> Component.translatable("commands.nookworks.if.home", sent.size()), true);
        sayWhoStays(source, inside, sent);
        return sent.size();
    }

    /** Tells the operator who of {@code inside} did not go home with {@code sent}: they were counted as gone (a review, 2026-12-26). */
    private static void sayWhoStays(CommandSourceStack source, List<ServerPlayer> inside, List<ServerPlayer> sent) {
        List<ServerPlayer> stay = inside.stream().filter(player -> !sent.contains(player)).toList();
        if (!stay.isEmpty()) {
            source.sendFailure(Component.translatable("commands.nookworks.if.stays", ComponentUtils.formatList(stay, ServerPlayer::getDisplayName)));
        }
    }

    private static int reset(CommandSourceStack source) throws CommandSyntaxException {
        MinecraftServer server = source.getServer();
        IfWorld world = IfWorld.get(server);
        if (!world.rolled()) {
            source.sendFailure(Component.translatable("commands.nookworks.if.not_rolled", world.faces().size(), IfWorld.THROWS));
            return 0;
        }
        ServerLevel level = server.getLevel(IfWorld.KEY);
        List<ServerPlayer> inside = level == null ? List.of() : List.copyOf(level.players());
        // asked for first: a mod that keeps players in the If can see, as each is sent home, that it is to go (and nothing takes
        // them back in: IfGates)
        world.requestReset();
        List<ServerPlayer> sent = inside.stream().filter(IfTravel::wentHome).toList();
        sent.forEach(player -> player.sendSystemMessage(Component.translatable("message.nookworks.if.reset_sent_home"))); // (r15: nothing was said)
        source.sendSuccess(() -> Component.translatable("commands.nookworks.if.reset", world.number(), sent.size()), true);
        sayWhoStays(source, inside, sent);
        return 1;
    }
}

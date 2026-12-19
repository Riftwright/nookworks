package dev.nookworks.photo;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

import com.mojang.brigadier.CommandDispatcher;

import dev.nookworks.Nookworks;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.minecraft.commands.CommandPermissionLevels;

/**
 * {@code /nookworks photo}, for operators: {@code info <number>} (who took it, which day, whether it was printed) and
 * {@code remove <number>} (taken out of the world: every poster of it shows blank paper from then on). A photo's number
 * is in its poster's tooltip with advanced tooltips on (F3+H).
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public final class PhotoCommands {
    private PhotoCommands() {}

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
                .then(Commands.literal("photo")
                        .then(Commands.literal("info").then(Commands.argument("number", IntegerArgument.integer(1))
                                .executes(c -> info(c.getSource(), IntegerArgument.getInteger(c, "number")))))
                        .then(Commands.literal("remove").then(Commands.argument("number", IntegerArgument.integer(1))
                                .executes(c -> remove(c.getSource(), IntegerArgument.getInteger(c, "number")))))));
    }

    /**
     * Whether the world in folder {@code world} (null: none yet) has photos to see to: the part on, or one taken before it
     * was switched off, whose posters still hang (the review before 1.15.0). Asked as the world's data packs load. Public
     * for tests.
     */
    public static boolean offered(@Nullable Path world) {
        return dev.nookworks.feature.Features.enabled("printing") || world != null && Photos.kept(world);
    }

    private static int info(CommandSourceStack source, int number) {
        Photo photo = Photos.get(source.getServer(), number);
        if (photo == null) {
            source.sendFailure(Component.translatable("commands.nookworks.photo.none", number));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(photo.printed() ? "commands.nookworks.photo.info.printed" : "commands.nookworks.photo.info",
                number, photo.author(), photo.day()), false);
        return 1;
    }

    private static int remove(CommandSourceStack source, int number) {
        switch (Photos.remove(source.getServer(), number)) {
            case NONE -> {
                source.sendFailure(Component.translatable("commands.nookworks.photo.none", number));
                return 0;
            }
            case FAILED -> {
                source.sendFailure(Component.translatable("commands.nookworks.photo.remove_failed", number));
                return 0;
            }
            default -> {
                source.sendSuccess(() -> Component.translatable("commands.nookworks.photo.removed", number), true);
                return 1;
            }
        }
    }
}

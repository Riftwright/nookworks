package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import java.util.List;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import dev.nookworks.ifworld.IfCommands;
import dev.nookworks.photo.PhotoCommands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.ParseContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;

/**
 * NeoForge's faults in its 26.4 builds (the user, 2026-12-08: work round them until its public 26.4, and watch). Its first
 * test build set liquids down still and registered no mod's commands; 26.4.0.0-beta mends both, and these tests hold it
 * to that. The dispenser's flint and steel on an Unlit Lantern still crashes the beta's server: that stopgap
 * ({@code IgniteDispenseBehaviorMixin}) is {@code dispenser_flint_and_steel_lights_an_unlit_lantern}.
 */
final class NeoForgeStopgapTests {
    static void register() {
        NookworksGameTests.test("stopgap_a_liquid_set_down_flows", NeoForgeStopgapTests::liquidFlows);
        NookworksGameTests.test("stopgap_our_commands_are_26_4s", NeoForgeStopgapTests::commandTree);
        NookworksGameTests.test("stopgap_our_commands_are_on_the_server", NeoForgeStopgapTests::commandsRegistered);
    }

    /**
     * Water set down as a bucket sets it (no neighbour changing afterwards) runs out over the floor; and lava set down
     * beside water still turns to obsidian at once. NeoForge's first 26.4 build asked for the first tick only where the
     * liquid met another, so a liquid set down stood still until a neighbour changed.
     */
    private static void liquidFlows(GameTestHelper helper) {
        for (int x = 0; x <= 6; x++) {
            for (int z = 0; z <= 4; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            }
        }
        helper.setBlock(new BlockPos(4, 2, 4), Blocks.WATER);
        helper.setBlock(new BlockPos(5, 2, 4), Blocks.LAVA);
        check(helper, helper.getBlockState(new BlockPos(5, 2, 4)).is(Blocks.OBSIDIAN),
                "lava set down beside water is obsidian: " + helper.getBlockState(new BlockPos(5, 2, 4)));
        BlockPos spring = new BlockPos(1, 2, 1);
        helper.setBlock(spring, Blocks.WATER);
        helper.runAfterDelay(20, () -> {
            // it runs for the nearest drop, whichever side that is: somewhere round it
            boolean ran = Direction.Plane.HORIZONTAL.stream()
                    .anyMatch(side -> helper.getLevel().getFluidState(helper.absolutePos(spring.relative(side))).is(FluidTags.WATER));
            check(helper, ran, "the water ran out over the floor");
            helper.succeed();
        });
    }

    /**
     * {@code /nookworks if} and {@code /nookworks photo} are taken by 26.4's command tree: the game turns every command
     * into it at start and refuses Brigadier's raw argument types and raw suggestions, crashing the server (Nook Arms'
     * port found the suggestions). The tree is built here as the game builds it, and whole lines are parsed by it.
     * Control: a tree with Brigadier's raw integer is refused.
     */
    private static void commandTree(GameTestHelper helper) {
        Commands commands = null;
        String refused = "";
        try {
            commands = new Commands(dispatcher -> {
                IfCommands.tree(dispatcher);
                PhotoCommands.tree(dispatcher);
            });
        } catch (RuntimeException e) {
            refused = e.toString();
        }
        check(helper, commands != null, "our commands' tree is 26.4's (refused: " + refused + ")");
        CommandSourceStack source = helper.getLevel().getServer().createCommandSourceStack();
        for (String line : List.of("nookworks if info", "nookworks if home @a", "nookworks if reset",
                "nookworks photo info 3", "nookworks photo remove 3")) {
            try {
                commands.parseBox().parse(line, ParseContext.of(source)).unpack();
            } catch (CommandSyntaxException e) {
                check(helper, false, "\"" + line + "\" is taken by that tree: " + e.getMessage());
            }
        }
        boolean rawRefused;
        try {
            new Commands(dispatcher -> dispatcher.register(Commands.literal("nookworks_raw")
                    .then(Commands.argument("number", IntegerArgumentType.integer(1)).executes(c -> 1))));
            rawRefused = false;
        } catch (RuntimeException e) {
            rawRefused = true;
        }
        check(helper, rawRefused, "control: a tree with Brigadier's raw integer is refused");
        helper.succeed();
    }

    /**
     * The server this test runs on has {@code /nookworks if} and {@code /nookworks photo}: NeoForge fires the event mods
     * register their commands from (its first 26.4 test build never did, leaving every mod without its commands).
     */
    private static void commandsRegistered(GameTestHelper helper) {
        Commands server = helper.getLevel().getServer().getCommands();
        CommandSourceStack source = helper.getLevel().getServer().createCommandSourceStack();
        for (String line : List.of("nookworks if info", "nookworks photo info 3")) {
            try {
                server.parseBox().parse(line, ParseContext.of(source)).unpack();
            } catch (CommandSyntaxException e) {
                check(helper, false, "the server takes \"" + line + "\": " + e.getMessage());
            }
        }
        boolean unknownRefused;
        try {
            server.parseBox().parse("nookworks no_such_part", ParseContext.of(source)).unpack();
            unknownRefused = false;
        } catch (CommandSyntaxException e) {
            unknownRefused = true;
        }
        check(helper, unknownRefused, "control: the server refuses a line it has no command for");
        helper.succeed();
    }

    private NeoForgeStopgapTests() {}
}

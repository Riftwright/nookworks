package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.List;

import dev.nookworks.poster.PrintingPressBlockEntity;
import dev.nookworks.poster.PrintingPressMenu;
import dev.nookworks.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;

/** The second bug hunt of 2026-12-10, the client's side (B7): what the screens ask of their menus. */
final class B7ClientTests {
    private B7ClientTests() {}

    static void register() {
        test("b7_every_design_of_the_press_can_be_chosen", B7ClientTests::everyDesignChosen);
    }

    /**
     * The Printing Press's screen chooses a design by a menu button. Those were the design's place in the list plus one,
     * and the menu asks its tabs first: 20 (shut the tabs) and 21 (open Settings) are the tabs' own, so the nineteenth and
     * twentieth posters of the grid could not be chosen - the click sounded and nothing happened. Every entry's button
     * chooses that entry, and opens no tab.
     */
    private static void everyDesignChosen(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, ModBlocks.PRINTING_PRESS.get());
        var press = helper.getBlockEntity(pos, PrintingPressBlockEntity.class);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        var menu = (PrintingPressMenu) press.createMenu(1, player.getInventory(), player);
        List<ResourceLocation> designs = menu.designs();
        check(helper, designs.size() > 24, "enough designs to reach the tabs' buttons: " + designs.size());
        for (int i = 0; i < designs.size(); i++) {
            ResourceLocation design = designs.get(i);
            if (PrintingPressBlockEntity.PHOTO.equals(design)) {
                continue; // a photo has its own buttons, which say which photo
            }
            press.select(null);
            boolean taken = menu.clickMenuButton(player, PrintingPressMenu.designButton(i));
            check(helper, taken && design.equals(press.selected()),
                    "entry " + i + " (" + design + ") chosen by its button: " + press.selected());
            check(helper, menu.tabs().open() == null, "and no tab opened by entry " + i);
        }
        helper.succeed();
    }
}

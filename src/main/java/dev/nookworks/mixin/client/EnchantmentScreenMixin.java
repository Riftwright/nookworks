package dev.nookworks.mixin.client;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.nookworks.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.inventory.EnchantmentOptionButton;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.EnchantmentScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.EnchantmentMenu;

/**
 * The Enchanting Table's first option with a Liquid Experience Bottle in it ({@code mixin/EnchantmentMenuMixin} makes
 * the bottle): an option to take whenever there is a lapis to pay with (or the player is creative), levels or none -
 * vanilla would leave it greyed out without a level, and say it has no enchantment. Its tooltip says what it makes and
 * what it costs - a lapis, and no levels; {@link EnchantmentOptionButtonMixin} draws it. Since 26.4 the options are
 * buttons the screen sets up every tick, and this follows vanilla's setting up. Should another mod change the same
 * call, vanilla's is left rather than the game not starting ({@code require = 0}): the option then shows as vanilla's
 * and takes a level in hand to press.
 */
@Mixin(EnchantmentScreen.class)
abstract class EnchantmentScreenMixin extends AbstractContainerScreen<EnchantmentMenu> {
    @Shadow
    @Final
    private EnchantmentOptionButton[] enchantmentOptions;

    private EnchantmentScreenMixin(EnchantmentMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Inject(method = "tickTooltipAndActiveState", at = @At("TAIL"), require = 0)
    private void nookworks$bottleOption(CallbackInfo ci) {
        if (!this.menu.getSlot(0).getItem().is(ModItems.LIQUID_EXPERIENCE_BOTTLE.get())) {
            return;
        }
        EnchantmentOptionButton option = this.enchantmentOptions[0];
        boolean creative = this.minecraft.player.getAbilities().instabuild;
        Component name = Component.translatable("gui.nookworks.enchanting.bottle").withStyle(ChatFormatting.WHITE);
        option.setMessage(name); // what is narrated, as vanilla's clue
        option.active = this.menu.getGoldCount() >= 1 || creative; // a lapis in its slot, or a creative player
        if (creative) {
            option.setTooltip(Tooltip.create(name, null));
            return;
        }
        Component costs = CommonComponents.joinLines(
                Component.translatable("container.enchant.lapis.one")
                        .withStyle(this.menu.getGoldCount() >= 1 ? ChatFormatting.GRAY : ChatFormatting.RED),
                Component.translatable("gui.nookworks.enchanting.no_levels").withStyle(ChatFormatting.GRAY));
        option.setTooltip(Tooltip.create(CommonComponents.joinLines(name, CommonComponents.EMPTY, costs), costs));
    }
}

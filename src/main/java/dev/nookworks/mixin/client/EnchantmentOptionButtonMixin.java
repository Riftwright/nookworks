package dev.nookworks.mixin.client;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import dev.nookworks.registry.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.inventory.EnchantmentOptionButton;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.EnchantmentMenu;

/**
 * The Enchanting Table's first option with a Liquid Experience Bottle in it, drawn ({@link EnchantmentScreenMixin} says
 * when it can be taken): the option's frame as vanilla's, its first level's mark, and what it makes in plain letters
 * rather than the table's runes - no level cost beside them. Only a look: should another mod change the same calls,
 * vanilla's drawing is left rather than the game not starting ({@code require = 0}).
 */
@Mixin(EnchantmentOptionButton.class)
abstract class EnchantmentOptionButtonMixin extends Button {
    @Shadow
    @Final
    private static Identifier[] ENABLED_LEVEL_SPRITES;
    @Shadow
    @Final
    private static Identifier[] DISABLED_LEVEL_SPRITES;
    @Shadow
    @Final
    private EnchantmentMenu menu;
    @Shadow
    @Final
    private int index;

    private EnchantmentOptionButtonMixin(int x, int y, int width, int height, Component message, Button.OnPress onPress,
            Button.CreateNarration narration) {
        super(x, y, width, height, message, onPress, narration);
    }

    private boolean nookworks$bottle() {
        return this.index == 0 && this.menu.getSlot(0).getItem().is(ModItems.LIQUID_EXPERIENCE_BOTTLE.get());
    }

    /**
     * Vanilla's drawing sees no cost for the bottle's option, and draws only its frame (lit while it can be taken and
     * is pointed at); the rest is {@link #nookworks$bottleOption}'s. The menu's own costs (the book opens for the
     * bottle, the button works) are left as they are.
     */
    @ModifyExpressionValue(method = "extractContents", require = 0,
            at = @At(value = "FIELD", target = "Lnet/minecraft/world/inventory/EnchantmentMenu;costs:[I"))
    private int[] nookworks$noRunes(int[] costs) {
        return this.nookworks$bottle() ? new int[] {0, costs[1], costs[2]} : costs;
    }

    @Inject(method = "extractContents", at = @At("TAIL"), require = 0)
    private void nookworks$bottleOption(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (!this.nookworks$bottle()) {
            return;
        }
        boolean ready = this.isActive();
        graphics.blitSprite(GuiPipeline.TEXTURED, (ready ? ENABLED_LEVEL_SPRITES : DISABLED_LEVEL_SPRITES)[0], this.getX() + 1, this.getY(), 16, 16);
        int colour = !ready ? 0xFF342F25 : this.isHighlighted() ? 0xFFFFFF80 : 0xFF685E4A; // vanilla's own
        graphics.textWithWordWrap(Minecraft.getInstance().font, Component.translatable("gui.nookworks.enchanting.bottle"), this.getX() + 20,
                this.getY() + 2, 86, colour, false);
    }
}

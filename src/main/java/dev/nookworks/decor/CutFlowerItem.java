package dev.nookworks.decor;

import java.util.function.Consumer;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/**
 * A Cut Flower (dev.nookworks.decor.CutFlowers): named after the flower it was cut from ("Cut Poppy"), and saying how far
 * its stem is cut back and whether it is wilting. A plain item, not a block's: it is planted nowhere - not in the
 * ground, not in a flower pot - and stands only in a vase.
 */
public class CutFlowerItem extends Item {
    public CutFlowerItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        Item flower = CutFlowers.flowerOf(stack);
        return flower == null ? super.getName(stack)
                : Component.translatable("item.nookworks.cut_flower.of", flower.getName(new ItemStack(flower)));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> builder,
            TooltipFlag flag) {
        int cut = CutFlowers.stemCut(stack);
        if (cut > 0) {
            builder.accept(Component.translatable("tooltip.nookworks.cut_flower.cut_" + cut).withStyle(ChatFormatting.GRAY));
        }
        if (Vases.freshness(stack) < Vases.LIFE / 2) {
            builder.accept(Component.translatable("tooltip.nookworks.cut_flower.wilting").withStyle(ChatFormatting.GRAY));
        }
    }
}

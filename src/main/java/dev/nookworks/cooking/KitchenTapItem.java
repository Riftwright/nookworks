package dev.nookworks.cooking;

import java.util.function.Consumer;

import dev.nookworks.Decimals;
import dev.nookworks.registry.ModDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.fluids.SimpleFluidContent;

/** A Kitchen Tap as an item: what its cup held when it was taken away, if anything (a Copper Tank's words for it). */
public class KitchenTapItem extends BlockItem {
    public KitchenTapItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> builder,
            TooltipFlag flag) {
        SimpleFluidContent held = stack.getOrDefault(ModDataComponents.FLUID_CONTENTS.get(), SimpleFluidContent.EMPTY);
        if (!held.isEmpty()) {
            builder.accept(Component.translatable("nookworks.copper_tank.holds", held.copy().getHoverName(), Decimals.grouped(held.getAmount()),
                    Decimals.grouped(KitchenTapBlockEntity.CAPACITY)).withStyle(ChatFormatting.GRAY));
        }
    }
}

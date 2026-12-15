package dev.nookworks.rope;

import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;

/**
 * Rope, the thick one that is climbed. Used on the side of a post, where nothing can come of it, it says which rope is strung between
 * posts: told by an advancement to hang a thing on a rope between two, a player made Rope and clicked both with it, and nothing was
 * said (played from nothing, 2026-12-14).
 */
public class RopeItem extends BlockItem {
    public RopeItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        InteractionResult result = super.useOn(context);
        if (!result.consumesAction() && !context.getLevel().isClientSide() && context.getPlayer() != null
                && RopeSpans.isPost(context.getLevel().getBlockState(context.getClickedPos()))) {
            context.getPlayer().displayClientMessage(Component.translatable("message.nookworks.rope.thin_for_posts"), true);
        }
        return result;
    }
}

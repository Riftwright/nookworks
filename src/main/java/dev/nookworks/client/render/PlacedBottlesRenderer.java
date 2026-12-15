package dev.nookworks.client.render;

import dev.nookworks.decor.PlacedBottlesBlock;
import dev.nookworks.decor.PlacedBottlesBlockEntity;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.item.ItemStack;

/**
 * Draws what stands in set-down bottles as bud vases ({@link PlacedBottlesBlock}, {@link VaseRenderer}); the bottles
 * themselves are the block's own model. A bottle's neck is what the flowers' models are made for.
 */
public class PlacedBottlesRenderer extends VaseRenderer<PlacedBottlesBlockEntity> {
    /** The bottles' mouth, in pixels up. */
    private static final double MOUTH = 4.5;

    public PlacedBottlesRenderer(BlockEntityRendererProvider.Context context) {
        super(dev.nookworks.port.render.ItemModelResolver.get());
    }

    @Override
    protected double[][] spots(PlacedBottlesBlockEntity bottles) {
        return java.util.Arrays.copyOf(PlacedBottlesBlock.AT, bottles.count());
    }

    @Override
    protected double rim(PlacedBottlesBlockEntity bottles) {
        return MOUTH;
    }

    @Override
    protected ItemStack shown(PlacedBottlesBlockEntity bottles, int place) {
        return bottles.flower(place);
    }

    @Override
    protected float turn(PlacedBottlesBlockEntity bottles, int place) {
        return bottles.turn(place);
    }
}

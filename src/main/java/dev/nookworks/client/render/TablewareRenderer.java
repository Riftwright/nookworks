package dev.nookworks.client.render;

import dev.nookworks.decor.TablewareBlock;
import dev.nookworks.decor.TablewareBlockEntity;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.item.ItemStack;

/**
 * Draws what stands in wine glasses and mugs ({@link TablewareBlock}, {@link VaseRenderer}): each flower stands in its
 * vessel where the block's model has it, its stem leaving it at the rim - a glass's bowl, a mug's lip.
 */
public class TablewareRenderer extends VaseRenderer<TablewareBlockEntity> {
    public TablewareRenderer(BlockEntityRendererProvider.Context context) {
        super(dev.nookworks.port.render.ItemModelResolver.get());
    }

    @Override
    protected double[][] spots(TablewareBlockEntity vessels) {
        return vessels.getBlockState().getBlock() instanceof TablewareBlock ? TablewareBlock.spots(vessels.getBlockState()) : new double[0][];
    }

    @Override
    protected double rim(TablewareBlockEntity vessels) {
        return TablewareBlock.rim(vessels.getBlockState());
    }

    @Override
    protected ItemStack shown(TablewareBlockEntity vessels, int place) {
        return vessels.flower(place);
    }

    @Override
    protected float turn(TablewareBlockEntity vessels, int place) {
        return vessels.turn(place);
    }
}

package dev.nookworks.client.render;

import java.util.ArrayList;
import java.util.List;

import dev.nookworks.Nookworks;
import dev.nookworks.decor.BottleLook;
import dev.nookworks.decor.PlacedBottlesBlock;
import dev.nookworks.decor.PlacedBottlesBlockEntity;
import dev.nookworks.registry.ModBlocks;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

/**
 * What is in each set-down bottle, in its colour: tint index i is the liquid of the bottle in place i. The bits broken
 * bottles throw are glass and take no tint (they took the first bottle's liquid's colour, as a Sight Glass's took water's).
 */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class BottleTint {
    @SubscribeEvent
    static void blocks(RegisterColorHandlersEvent.BlockTintSources event) {
        List<BlockTintSource> places = new ArrayList<>();
        for (int i = 0; i < PlacedBottlesBlock.MAX; i++) {
            int place = i;
            places.add(new BlockTintSource() {
                @Override
                public int color(BlockState state) {
                    return -1;
                }

                @Override
                public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
                    return level.getBlockEntity(pos) instanceof PlacedBottlesBlockEntity bottles
                            ? BottleLook.liquid(bottles.bottle(place)) : -1;
                }

                @Override
                public int colorAsTerrainParticle(BlockState state, BlockAndTintGetter level, BlockPos pos) {
                    return -1;
                }
            });
        }
        event.register(places, ModBlocks.PLACED_BOTTLES.get());
        // water poured into a wine glass or a mug is the water round it, as a cauldron's is; the bits a broken one throws
        // are glass and china, untinted (vanilla's water source gave them the water's blue, empty or not: r26)
        BlockTintSource water = net.minecraft.client.color.block.BlockTintSources.water();
        event.register(List.of(new BlockTintSource() {
            @Override
            public int color(BlockState state) {
                return water.color(state);
            }

            @Override
            public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
                return water.colorInWorld(state, level, pos);
            }

            @Override
            public int colorAsTerrainParticle(BlockState state, BlockAndTintGetter level, BlockPos pos) {
                return -1;
            }

            @Override
            public java.util.Set<net.minecraft.world.level.block.state.properties.Property<?>> relevantProperties() {
                return water.relevantProperties();
            }
        }), ModBlocks.WINE_GLASS.get(), ModBlocks.MUG.get());
    }

    private BottleTint() {}
}

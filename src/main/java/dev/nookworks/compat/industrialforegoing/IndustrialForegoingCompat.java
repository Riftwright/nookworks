package dev.nookworks.compat.industrialforegoing;

import java.util.List;

import com.buuz135.industrial.registry.IFRegistries;
import com.buuz135.industrial.api.plant.PlantRecollectable;

import dev.nookworks.Nookworks;
import dev.nookworks.crop.CornBlock;
import dev.nookworks.crop.RiceBlock;
import dev.nookworks.crop.RicePaniclesBlock;
import dev.nookworks.registry.ModCrops;
import dev.nookworks.registry.ModKitchen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Industrial Foregoing's Plant Gatherer (and Hydroponic Bed) on the crops of ours that are not vanilla's kind: corn, two
 * blocks tall, and rice, whose heads are cut and whose plant stays. Onions are vanilla's kind of crop and it knows them
 * by itself. Reached by name, only with Industrial Foregoing installed (the owner's question
 * whether the two get on, 2026-12-16).
 */
public final class IndustrialForegoingCompat {
    private IndustrialForegoingCompat() {}

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(IndustrialForegoingCompat::onRegister);
    }

    private static void onRegister(RegisterEvent event) {
        event.register(IFRegistries.PLANT_RECOLLECTABLES_REGISTRY_KEY, Nookworks.id("corn"), Corn::new);
        event.register(IFRegistries.PLANT_RECOLLECTABLES_REGISTRY_KEY, Nookworks.id("rice"), Rice::new);
    }

    /** Ripe corn, by its foot or its top: the foot's ears, once, and both blocks gone. */
    private static final class Corn extends PlantRecollectable {
        Corn() {
            super("nookworks_corn");
        }

        @Override
        public boolean canBeHarvested(Level level, BlockPos pos, BlockState state) {
            return state.getBlock() instanceof CornBlock && state.getValue(CornBlock.AGE) >= CornBlock.MAX_AGE
                    && foot(level, pos, state) != null;
        }

        private static BlockPos foot(Level level, BlockPos pos, BlockState state) {
            BlockPos foot = state.getValue(CornBlock.HALF) == DoubleBlockHalf.LOWER ? pos : pos.below();
            BlockState there = level.getBlockState(foot);
            return there.is(state.getBlock()) && there.getValue(CornBlock.HALF) == DoubleBlockHalf.LOWER ? foot : null;
        }

        @Override
        public List<ItemStack> doHarvestOperation(Level level, BlockPos pos, BlockState state) {
            BlockPos foot = level instanceof ServerLevel && state.getBlock() instanceof CornBlock ? foot(level, pos, state) : null;
            if (foot == null) {
                return List.of();
            }
            List<ItemStack> ears = Block.getDrops(level.getBlockState(foot), (ServerLevel) level, foot, null);
            BlockPos top = foot.above();
            if (level.getBlockState(top).is(state.getBlock())) {
                level.setBlock(top, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
            }
            level.setBlock(foot, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
            return ears;
        }

        @Override
        public boolean shouldCheckNextPlant(Level level, BlockPos pos, BlockState state) {
            return true;
        }

        @Override
        public ItemStack getSeedDrop(Level level, BlockPos pos, BlockState state) {
            return new ItemStack(ModKitchen.CORN_KERNELS.get());
        }

        @Override
        public List<String> getRecollectablesNames() {
            return List.of(ModKitchen.CORN_CROP.get().getDescriptionId());
        }
    }

    /**
     * Ripe rice, by its heads or the plant under them: the grains, the heads cut back to green ones. (Not taken away:
     * with ether in it the Gatherer plants the first seed it got into the cell it emptied, whatever is under it, and a
     * rice plant in the air over its paddy is a spring there.)
     */
    private static final class Rice extends PlantRecollectable {
        Rice() {
            super("nookworks_rice");
        }

        @Override
        public boolean canBeHarvested(Level level, BlockPos pos, BlockState state) {
            return heads(level, pos, state) != null;
        }

        /** Where the ripe heads are of the rice at {@code pos}, either block of it; null with none. */
        private static BlockPos heads(Level level, BlockPos pos, BlockState state) {
            BlockPos at = state.getBlock() instanceof RiceBlock ? pos.above() : state.getBlock() instanceof RicePaniclesBlock ? pos : null;
            if (at == null) {
                return null;
            }
            BlockState heads = level.getBlockState(at);
            return heads.getBlock() instanceof RicePaniclesBlock && heads.getValue(RicePaniclesBlock.AGE) >= RicePaniclesBlock.MAX_AGE ? at : null;
        }

        @Override
        public List<ItemStack> doHarvestOperation(Level level, BlockPos pos, BlockState state) {
            BlockPos at = level instanceof ServerLevel ? heads(level, pos, state) : null;
            if (at == null) {
                return List.of();
            }
            BlockState heads = level.getBlockState(at);
            List<ItemStack> grains = Block.getDrops(heads, (ServerLevel) level, at, null);
            level.setBlock(at, heads.setValue(RicePaniclesBlock.AGE, 0), Block.UPDATE_ALL);
            return grains;
        }

        @Override
        public boolean shouldCheckNextPlant(Level level, BlockPos pos, BlockState state) {
            return true;
        }

        @Override
        public ItemStack getSeedDrop(Level level, BlockPos pos, BlockState state) {
            return new ItemStack(ModCrops.BROWN_RICE.get());
        }

        @Override
        public List<String> getRecollectablesNames() {
            return List.of(ModCrops.RICE_CROP.get().getDescriptionId());
        }
    }
}

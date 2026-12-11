package dev.nookworks.registry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import dev.nookworks.Nookworks;
import dev.nookworks.block.RugBlock;
import dev.nookworks.furniture.NewCushionItem;
import dev.nookworks.mixin.FireBlockAccessor;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

/**
 * Rugs and carpets in more colours (the author 2026-12-11, shown a prototype of each: 「どれも素敵…全部いれていいよ」).
 * The six patterned rugs join into one big rug ({@link RugBlock}); the eight plain carpets are vanilla's white wool tinted
 * ({@code client.render.RugTint}). Each is made of four carpets and two dyes (a flower for the floral rug), four at a
 * time. Textures, models, recipes, loot tables and the vanilla tags they share with wool carpets: tools/textures/gen_rugs.py.
 * They burn as carpets do (FuelAndCompost) and lie under furniture as other mods' carpets do (CarpetUnderlay).
 * <p>
 * The same eight colours for beds and cushions (prototype, the author: 「ついでだから、ベットやクッションもカラバリ増やしても
 * いいかな」): vanilla's white bed with its blanket tinted, and vanilla's white cushion tinted ({@link NewCushionItem}).
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public final class ModRugs {
    /** A colour vanilla lacks: its name, its tint (0xRRGGBB), its map colour and the dye nearest it (a bed's, a cushion's crumbs). */
    public record Shade(String name, int rgb, MapColor map, DyeColor nearest) {}

    /** The eight colours, in the creative tab's order. Kept in step with gen_rugs.py's PLAIN. */
    public static final List<Shade> SHADES = List.of(
            new Shade("beige", 0xE8D4AE, MapColor.SAND, DyeColor.WHITE),
            new Shade("terracotta", 0xD47250, MapColor.TERRACOTTA_ORANGE, DyeColor.ORANGE),
            new Shade("navy", 0x3C4A7C, MapColor.TERRACOTTA_BLUE, DyeColor.BLUE),
            new Shade("wine", 0x8A2E40, MapColor.TERRACOTTA_RED, DyeColor.RED),
            new Shade("sage", 0xA4BE8E, MapColor.TERRACOTTA_LIGHT_GREEN, DyeColor.GREEN),
            new Shade("mustard", 0xCE982C, MapColor.TERRACOTTA_YELLOW, DyeColor.YELLOW),
            new Shade("dusty_rose", 0xE0A4A4, MapColor.TERRACOTTA_PINK, DyeColor.PINK),
            new Shade("slate", 0x7A8A9C, MapColor.TERRACOTTA_LIGHT_BLUE, DyeColor.LIGHT_GRAY));

    public static final List<DeferredBlock<RugBlock>> RUGS = new ArrayList<>();
    public static final List<DeferredItem<BlockItem>> RUG_ITEMS = new ArrayList<>();
    /** The plain carpets and their tint (0xRRGGBB). */
    public static final Map<DeferredBlock<CarpetBlock>, Integer> PLAIN = new LinkedHashMap<>();
    public static final List<DeferredItem<BlockItem>> PLAIN_ITEMS = new ArrayList<>();
    /** The beds and their blanket's tint. */
    public static final Map<DeferredBlock<BedBlock>, Integer> BEDS = new LinkedHashMap<>();
    public static final List<DeferredItem<BlockItem>> BED_ITEMS = new ArrayList<>();
    public static final List<DeferredItem<NewCushionItem>> CUSHION_ITEMS = new ArrayList<>();

    static {
        rug("medallion", MapColor.COLOR_RED);
        rug("kilim", MapColor.COLOR_ORANGE);
        rug("floral", MapColor.SAND);
        rug("striped", MapColor.SAND);
        rug("gingham", MapColor.COLOR_RED);
        rug("bordered", MapColor.COLOR_GREEN);
        for (Shade shade : SHADES) {
            plain(shade);
        }
        for (Shade shade : SHADES) {
            bed(shade);
        }
        for (int i = 0; i < SHADES.size(); i++) {
            int index = i;
            CUSHION_ITEMS.add(ModItems.ITEMS.registerItem(SHADES.get(i).name() + "_cushion", p -> new NewCushionItem(p, index),
                    p -> p.stacksTo(16)));
        }
    }

    private static void rug(String name, MapColor map) {
        DeferredBlock<RugBlock> rug = ModBlocks.BLOCKS.registerBlock(name + "_rug", RugBlock::new,
                p -> p.mapColor(map).strength(0.1F).sound(BlockSoundSets.WOOL).ignitedByLava());
        RUGS.add(rug);
        RUG_ITEMS.add(ModItems.ITEMS.registerSimpleBlockItem(rug));
    }

    private static void plain(Shade shade) {
        DeferredBlock<CarpetBlock> carpet = ModBlocks.BLOCKS.registerBlock(shade.name() + "_carpet", CarpetBlock::new,
                p -> p.mapColor(shade.map()).strength(0.1F).sound(BlockSoundSets.WOOL).ignitedByLava());
        PLAIN.put(carpet, shade.rgb());
        PLAIN_ITEMS.add(ModItems.ITEMS.registerSimpleBlockItem(carpet));
    }

    /** A bed as vanilla's are, its foot this colour on the map. */
    private static void bed(Shade shade) {
        DeferredBlock<BedBlock> bed = ModBlocks.BLOCKS.registerBlock(shade.name() + "_bed", p -> new BedBlock(shade.nearest(), p),
                p -> p.mapColor(state -> state.getValue(BedBlock.PART) == BedPart.FOOT ? shade.map() : MapColor.WOOL)
                        .sound(BlockSoundSets.WOOD).strength(0.2F).bounceRestitution(0.75F).fallDistanceReduction(0.5F)
                        .noOcclusion().ignitedByLava().pushReaction(PushReaction.POPPED));
        BEDS.put(bed, shade.rgb());
        BED_ITEMS.add(ModItems.ITEMS.registerItem(shade.name() + "_bed", p -> new BlockItem(bed.get(), p),
                p -> p.stacksTo(1).useBlockDescriptionPrefix()));
    }

    /** Rugs and the plain carpets catch fire and burn away as vanilla's wool carpets do (its 60 and 20; r113: they never did). */
    @SubscribeEvent
    static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            FireBlockAccessor fire = (FireBlockAccessor) (FireBlock) Blocks.FIRE;
            RUGS.forEach(rug -> fire.nookworks$setFlammable(rug.get(), 60, 20));
            PLAIN.keySet().forEach(carpet -> fire.nookworks$setFlammable(carpet.get(), 60, 20));
        });
    }

    /** Loads this class, so its blocks are registered with the rest. */
    public static void init() {
        Nookworks.LOGGER.debug("{} rugs, {} carpets, {} beds", RUGS.size(), PLAIN.size(), BEDS.size());
    }

    private ModRugs() {}
}

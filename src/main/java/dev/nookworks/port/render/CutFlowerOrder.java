package dev.nookworks.port.render;

import java.util.List;

import net.minecraft.resources.ResourceLocation;

/**
 * PORT: the flowers a cut flower has a picture of its own for, in the order of models/item/cut_flower.json's overrides
 * (tools/port1211/convert_resources.py; held to it by the test cut_flower_models_are_in_step). 1.21.1's item models pick
 * by a number ({@link ItemModelProperties}): the place in this list, from 1, over {@link #STEPS}. Apart from the client's
 * classes, for the tests, which run on a server.
 */
public final class CutFlowerOrder {
    public static final List<String> FLOWERS = List.of("dandelion", "poppy", "blue_orchid", "allium", "azure_bluet", "oxeye_daisy",
            "cornflower", "lily_of_the_valley", "wither_rose", "torchflower", "sunflower", "lilac", "peony", "rose_bush",
            "pitcher_plant", "flowering_azalea", "cherry_leaves", "pink_petals", "chorus_flower", "spore_blossom",
            "mangrove_propagule", "red_tulip", "orange_tulip", "white_tulip", "pink_tulip");
    public static final int STEPS = 64;

    private CutFlowerOrder() {}

    /** {@code flower}'s number; 0 for none of them, drawn as the plain one. */
    static float of(ResourceLocation flower) {
        return flower.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) ? (FLOWERS.indexOf(flower.getPath()) + 1) / (float) STEPS : 0.0F;
    }
}

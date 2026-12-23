package dev.nookworks.compat.jei;

import dev.nookworks.Nookworks;
import dev.nookworks.compat.recipes.MachinePages;
import mezz.jei.api.recipe.types.IRecipeType;

/**
 * The Sifter's page by its name in JEI, for a mod whose machine is another station of it: Nook Technology's Electric Sifter
 * reads it here, so it stays where it is. The page itself is {@link MachinePages#SIFTING}.
 *
 * <p>The name is said here over again, and not asked of the page: JEI makes that mod's plugin, which reads it, while the mods
 * are being made, and the pages want our items, which are not there yet. (Read then, the pages fail for good, every one.)
 */
public final class SiftingCategory {
    public static final IRecipeType<MachinePages.Sifting> TYPE = IRecipeType.create(Nookworks.id("sifting"), MachinePages.Sifting.class);

    private SiftingCategory() {}
}

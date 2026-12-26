package dev.nookworks.compat.recipes;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import dev.nookworks.client.gui.MachineStyle;
import dev.nookworks.client.gui.SpawnEggBrewerScreen;
import dev.nookworks.feature.Features;
import dev.nookworks.machine.MachineLayout;
import dev.nookworks.registry.ModCooking;
import dev.nookworks.registry.ModDataComponents;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModRecycling;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.material.Fluid;

/**
 * Every page of ours, in the order a viewer lists them, and what else each viewer is to be told alike: our machines among the
 * stations of the game's own pages, what a machine's arrow opens, and what its list leaves out.
 */
public final class RecipePages {
    public static final List<RecipePage<?>> ALL = List.of(MachinePages.CRUSHING, MachinePages.RECYCLING, MachinePages.ELECTROLYSIS,
            MachinePages.SIFTING, MachinePages.BREWING, MercuryPages.RETORTING, MercuryPages.AMALGAMATION, MercuryPages.DISTILLATION,
            MercuryPages.BIODIESEL, MercuryPages.MUD, KitchenPages.POT, KitchenPages.PAN, KitchenPages.PRESSING, KitchenPages.PICKLING,
            KitchenPages.POLISHING, MachinePages.PRINTING, KitchenPages.MILLING, KitchenPages.NOODLE_MAKING, KitchenPages.DRYING, KitchenPages.RISING);

    /** A page a click can open: one of ours, or one of the game's own. */
    public sealed interface Opens permits RecipePage, Vanilla {}

    /** The game's own pages our machines are stations of. */
    public enum Vanilla implements Opens {
        CRAFTING(ModItems.IRON_WORKBENCH.get(), ModItems.BRASS_WORKBENCH.get()),
        SMELTING(ModItems.ELECTRIC_FURNACE.get()),
        /** The Generator burns what a furnace burns. */
        FUEL(ModItems.GENERATOR.get()),
        /** The Grill cooks what a campfire cooks, in the same time. */
        CAMPFIRE(ModCooking.GRILL_ITEM.get());

        private final List<ItemLike> machines;

        Vanilla(ItemLike... machines) {
            this.machines = List.of(machines);
        }

        /** Those of our machines whose part is on. */
        public List<List<ItemLike>> stations() {
            return on(List.of(this.machines));
        }
    }

    /** Where a machine's arrow or flame is on its screen, from the screen's top left corner. */
    public record Area(int x, int y, int width, int height) {}

    private RecipePages() {}

    /** A station of a part switched off is no station. */
    static List<List<ItemLike>> on(List<List<ItemLike>> stations) {
        return stations.stream().map(group -> group.stream().filter(station -> Features.enabled(station.asItem())).toList())
                .filter(group -> !group.isEmpty()).toList();
    }

    /**
     * The pages a click on the gauge of a machine with {@code layout} opens, as a furnace's arrow opens smelting, and the
     * Generator's flame what burns in it (r21, 2026-11-06: nookTechnology's machines did, ours did not); none while its part
     * is switched off.
     */
    public static List<Opens> openedBy(MachineLayout layout) {
        record Pages(ItemLike machine, List<Opens> pages) {}
        Pages pages = switch (layout) {
            case CRUSHER -> new Pages(ModItems.CRUSHER.get(), List.of(MachinePages.CRUSHING));
            case SIFTER -> new Pages(ModItems.SIFTER.get(), List.of(MachinePages.SIFTING));
            case RETORT -> new Pages(ModItems.RETORT.get(), List.of(MercuryPages.RETORTING));
            case STIRRING_TANK -> new Pages(ModItems.STIRRING_TANK.get(), List.of(MercuryPages.AMALGAMATION, MercuryPages.BIODIESEL, MercuryPages.MUD));
            case DISTILLER -> new Pages(ModItems.DISTILLER.get(), List.of(MercuryPages.DISTILLATION));
            case ELECTRIC_FURNACE -> new Pages(ModItems.ELECTRIC_FURNACE.get(), List.of(Vanilla.SMELTING));
            case ELECTROLYTIC_CELL -> new Pages(ModItems.ELECTROLYTIC_CELL.get(), List.of(MachinePages.ELECTROLYSIS));
            case RECYCLER -> new Pages(ModRecycling.RECYCLER_ITEM.get(), List.of(MachinePages.RECYCLING));
            case GENERATOR -> new Pages(ModItems.GENERATOR.get(), List.of(Vanilla.FUEL));
            default -> null;
        };
        return pages == null || !Features.enabled(pages.machine().asItem()) ? List.of() : pages.pages();
    }

    /** The Spawn Egg Brewer's arrow, on a screen of its own: what it opens, and where it is. */
    public static List<Opens> openedByBrewer() {
        return Features.enabled(ModItems.SPAWN_EGG_BREWER.get().asItem()) ? List.of(MachinePages.BREWING) : List.of();
    }

    public static Area brewerArrow() {
        return new Area(SpawnEggBrewerScreen.ARROW_X, SpawnEggBrewerScreen.ARROW_Y, MachineStyle.ARROW_W, MachineStyle.ARROW_H);
    }

    /** Where that click goes: the arrow or the flame, where the machine's screen draws it. */
    public static Area gauge(MachineLayout layout) {
        // the Stirring Tank crowded by an add-on's tanks points its arrow down (r23 self-review)
        boolean down = layout.arrowDown();
        int w = layout.gauge() == MachineLayout.Gauge.FLAME ? 16 : down ? MachineStyle.ARROW_H : MachineStyle.ARROW_W;
        int h = down ? MachineStyle.ARROW_DOWN_H : MachineStyle.ARROW_H;
        return new Area(layout.gaugeX(), layout.gaugeY(), w, h);
    }

    /**
     * What a viewer's list holds one by one of an item, by what they carry: a poster by its design, a label by the item it
     * shows, a filled bottle by the mob in it.
     */
    public static void apart(BiConsumer<Item, DataComponentType<?>[]> item) {
        item.accept(ModItems.POSTER.get(), by(ModDataComponents.POSTER.get()));
        item.accept(ModItems.LABEL.get(), by(ModDataComponents.LABEL.get()));
        // its mob, and the model an add-on gives its own bottle (nookTechnology's Reinforced Mob Bottle: its own entry in
        // the list, with its own page; r21)
        item.accept(ModItems.MOB_BOTTLE.get(), by(ModDataComponents.CAPTURED_ENTITY.get(), DataComponents.ITEM_MODEL));
        // a cut flower by the flower it was cut from (not by its stem's cut, nor how fresh it is)
        item.accept(ModItems.CUT_FLOWER.get(), by(ModDataComponents.FLOWER.get()));
        item.accept(ModItems.PUNCHING_BAG.get(), by(ModDataComponents.PUNCHING_BAG_LEATHER.get()));
    }

    private static DataComponentType<?>[] by(DataComponentType<?>... components) {
        return components;
    }

    /**
     * Not in a viewer's list: 0.2.0's tiered sorters, made no more (set down, they become Item Sorters with a gear), and the
     * items of every part of the mod a pack has switched off.
     */
    public static List<ItemStack> hidden() {
        List<ItemStack> hidden = new ArrayList<>(List.of(
                new ItemStack(ModItems.GOLD_SORTER.get()), new ItemStack(ModItems.DIAMOND_SORTER.get()), new ItemStack(ModItems.NETHERITE_SORTER.get())));
        Features.disabledItems().forEach(item -> hidden.add(new ItemStack(item)));
        return hidden;
    }

    /** The liquids not in the list, by the same rule; a viewer lists every liquid itself. */
    public static List<Fluid> hiddenLiquids() {
        return Features.disabledFluids();
    }
}

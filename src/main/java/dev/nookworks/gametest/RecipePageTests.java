package dev.nookworks.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import io.netty.buffer.Unpooled;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import dev.nookworks.Nookworks;
import dev.nookworks.NookworksNetwork;
import dev.nookworks.compat.recipes.InfoPages;
import dev.nookworks.compat.recipes.KitchenPages;
import dev.nookworks.compat.recipes.MachinePages;
import dev.nookworks.compat.recipes.MercuryPages;
import dev.nookworks.compat.recipes.PageLayout;
import dev.nookworks.compat.recipes.RecipePage;
import dev.nookworks.compat.recipes.RecipePages;
import dev.nookworks.cooking.PotRecipe;
import dev.nookworks.feature.WorldFeatures;
import dev.nookworks.machine.MachineLayout;
import dev.nookworks.registry.ModCooking;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModOil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.ItemLike;

import static dev.nookworks.gametest.NookworksGameTests.check;

/**
 * The recipe pages every recipe viewer draws ({@link RecipePages}), looked over without one: each has its recipes, and each
 * recipe is laid out whole - nothing empty, off the page or over something else.
 */
final class RecipePageTests {
    private RecipePageTests() {}

    static void register() {
        NookworksGameTests.test("recipe_pages_are_laid_out_whole", RecipePageTests::laidOutWhole);
        NookworksGameTests.test("recipe_pages_show_what_the_machines_make", RecipePageTests::whatTheMachinesMake);
        NookworksGameTests.test("recipe_pages_open_from_the_machines", RecipePageTests::openFromTheMachines);
        NookworksGameTests.test("recipe_viewer_lists_and_information", RecipePageTests::listsAndInformation);
        NookworksGameTests.test("recipe_pages_leave_out_what_is_switched_off", RecipePageTests::switchedOff);
        NookworksGameTests.test("recipe_pages_show_a_pot_recipe_of_eight_whole", RecipePageTests::eightInAPot);
        NookworksGameTests.test("recipe_pages_have_the_pot_recipes_as_items_ahead_of_the_tags", RecipePageTests::potRecipesAhead);
        NookworksGameTests.test("recipe_viewer_classes_load_before_items", RecipePageTests::loadBeforeItems);
    }

    /**
     * JEI makes every mod's plugin while the mods themselves are being made, before there is one item of ours, and an add-on's
     * plugin may read a name of ours as it loads (Nook Technology's reads the Sifter's page). What such a class sets up as it
     * loads therefore takes nothing from the pages or the registries: read that early they fail, and stay failed, for every
     * page. A test has its items long since, so this one reads the classes themselves.
     */
    private static void loadBeforeItems(GameTestHelper helper) {
        List<Object> told = new ArrayList<>();
        for (String name : List.of("SiftingCategory", "CjkLines", "NookworksJeiPlugin")) {
            ClassNode read = new ClassNode();
            try (InputStream in = RecipePageTests.class.getClassLoader().getResourceAsStream("dev/nookworks/compat/jei/" + name + ".class")) {
                check(helper, in != null, name + " is there");
                new ClassReader(in).accept(read, 0);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            for (MethodNode method : read.methods) {
                if (!method.name.equals("<clinit>")) {
                    continue;
                }
                for (AbstractInsnNode step : method.instructions) {
                    String owner = step instanceof FieldInsnNode field ? field.owner : step instanceof MethodInsnNode call ? call.owner : "";
                    check(helper, !owner.startsWith("dev/nookworks/") || owner.equals(read.name) || owner.equals("dev/nookworks/Nookworks"),
                            name + " asks " + owner + " as it loads");
                    if (name.equals("SiftingCategory") && step instanceof LdcInsnNode constant) {
                        told.add(constant.cst instanceof Type type ? type.getClassName() : constant.cst);
                    }
                }
            }
        }
        check(helper, told.equals(List.of(MachinePages.SIFTING.id().getPath(), MachinePages.SIFTING.type().getName())),
                "the Sifter's page by the name and the recipes it has: " + told);
        helper.succeed();
    }

    /** A box on a page. */
    private record Box(String what, int x, int y, int width, int height) {
        boolean over(Box other) {
            return this.x < other.x + other.width && other.x < this.x + this.width && this.y < other.y + other.height && other.y < this.y + this.height;
        }

        /** (A line's room starts a pixel in and may be as wide as the page: the panel's own edge is outside both.) */
        boolean on(RecipePage<?> page) {
            return this.x >= 0 && this.y >= 0 && this.x + this.width <= page.width() + 1 && this.y + this.height <= page.height();
        }
    }

    private static void laidOutWhole(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Set<Object> names = new HashSet<>();
        for (RecipePage<?> page : RecipePages.ALL) {
            check(helper, names.add(page.id()), "two pages named " + page.id());
            written(page.title(), page.id() + "'s title", problems);
            if (page.stations().isEmpty()) {
                problems.add(page.id() + " is done nowhere");
            }
            List<String> here = new ArrayList<>();
            look(helper, page, here);
            problems.addAll(here.subList(0, Math.min(2, here.size()))); // two of a page are enough to go by
        }
        check(helper, problems.isEmpty(), String.join(" | ", problems));
        helper.succeed();
    }

    private static <T> void look(GameTestHelper helper, RecipePage<T> page, List<String> problems) {
        look(page, page.recipes(helper.getLevel()), problems);
    }

    private static <T> void look(RecipePage<T> page, List<T> recipes, List<String> problems) {
        if (recipes.isEmpty()) {
            problems.add(page.id() + " has no recipes");
        }
        for (int n = 0; n < recipes.size(); n++) {
            String where = page.id().getPath() + " " + n + ": ";
            PageLayout layout = page.lay(recipes.get(n));
            List<Box> boxes = new ArrayList<>();
            int in = 0;
            int out = 0;
            for (PageLayout.Slot slot : layout.slots()) {
                int edge = slot.isLarge() ? 4 : 1; // the large frame's outermost pixel may touch the line under it, as on the Electrolytic Cell's page
                boxes.add(new Box("slot at " + slot.x + "," + slot.y, slot.x - edge, slot.y - edge, 16 + 2 * edge, 16 + 2 * edge));
                if (slot.role == PageLayout.Role.INPUT) {
                    in++;
                } else {
                    out++;
                }
                if (slot.fluid() == null ? slot.items().isEmpty() || slot.items().stream().anyMatch(ItemStack::isEmpty) : slot.amount() <= 0 || slot.amount() > slot.full()) {
                    problems.add(where + "nothing in the slot at " + slot.x + "," + slot.y);
                }
                slot.items().forEach(stack -> slot.tips(stack).forEach(line -> written(line, where + "a tooltip", problems)));
            }
            if (in == 0 || out == 0) {
                problems.add(where + in + " in, " + out + " out");
            }
            layout.arrows().forEach(arrow -> boxes.add(new Box("arrow", arrow.x(), arrow.y(), 24, 17)));
            layout.texts().forEach(text -> {
                // no font to measure by here: six pixels a letter, as most are in English
                boxes.add(new Box("text", text.x(), text.y(), Math.min(text.width(), 6 * text.text().getString().length()), 8));
                written(text.text(), where + "a text", problems);
            });
            for (int i = 0; i < boxes.size(); i++) {
                if (!boxes.get(i).on(page)) {
                    problems.add(where + boxes.get(i) + " leaves the page");
                }
                for (int j = i + 1; j < boxes.size(); j++) {
                    if (boxes.get(i).over(boxes.get(j))) {
                        problems.add(where + boxes.get(i) + " over " + boxes.get(j));
                    }
                }
            }
            layout.together().forEach(pair -> {
                if (pair.get(0).items().size() != pair.get(1).items().size()) {
                    problems.add(where + "two slots that turn together hold unlike numbers");
                }
            });
        }
    }

    private static void written(Component text, String what, List<String> problems) {
        if (text.getContents() instanceof TranslatableContents key && !Language.getInstance().has(key.getKey())) {
            problems.add(what + " is not written: " + key.getKey());
        }
    }

    private static void whatTheMachinesMake(GameTestHelper helper) {
        var level = helper.getLevel();
        check(helper, MachinePages.CRUSHING.recipes(level).stream().anyMatch(r -> r.input().is(Items.COBBLESTONE)), "cobblestone is crushed");
        // every log's distillation is one page, all of them turning through its slot
        var logs = MercuryPages.RETORTING.recipes(level).stream().filter(r -> r.inputs().stream().anyMatch(s -> s.is(Items.OAK_LOG))).toList();
        check(helper, logs.size() == 1 && logs.getFirst().inputs().stream().anyMatch(s -> s.is(Items.BIRCH_LOG)), "one page for the logs: " + logs.size());
        // a page that gives a liquid is found from its bucket and its bottle
        var seed = KitchenPages.PRESSING.recipes(level).getFirst();
        var unseen = KitchenPages.PRESSING.lay(seed).unseen();
        check(helper, unseen.stream().anyMatch(u -> u.role() == PageLayout.Role.OUTPUT && u.items().size() == 2), "oil's bucket and bottle: " + unseen);
        check(helper, KitchenPages.POT.recipes(level).stream().noneMatch(r -> r.pan()) && KitchenPages.PAN.recipes(level).stream().allMatch(r -> r.pan()),
                "the pot's recipes and the pan's each on their own page");
        check(helper, KitchenPages.POT.recipes(null).isEmpty(), "and none outside a world");
        // the odds are those of the thing shown
        var sifted = MachinePages.SIFTING.recipes(level).getFirst();
        var results = MachinePages.SIFTING.lay(sifted).slots().stream().filter(s -> s.role == PageLayout.Role.OUTPUT).toList();
        check(helper, results.getFirst().tips(results.getFirst().items().getFirst()).size() == 1 && results.getFirst().tips(ItemStack.EMPTY).isEmpty(),
                "one line of odds, for what is there");
        // how many of each the Vacuum Distiller gives, as the Sifter's page has it: it said one of everything
        var amalgam = MercuryPages.DISTILLATION.recipes(level).stream().filter(r -> r.input().is(ModItems.TRACE_AMALGAM.get())).findFirst().orElseThrow();
        List<String> counts = new ArrayList<>();
        for (PageLayout.Slot slot : MercuryPages.DISTILLATION.lay(amalgam).slots()) {
            for (ItemStack made : slot.items()) {
                slot.tips(made).forEach(line -> counts.add(made.getItem() + " " + ((TranslatableContents) line.getContents()).getArgs()[0]));
            }
        }
        check(helper, counts.contains("minecraft:gold_nugget 2-5") && counts.contains("minecraft:diamond 1"), "as many as the machine gives: " + counts);
        helper.succeed();
    }

    /** A world without the ropes, and one without the kitchen: nothing dries on a Thin Rope, and no Iron Pot is told of as a way to Scrap. */
    private static void switchedOff(GameTestHelper helper) {
        var level = helper.getLevel();
        WorldFeatures.Choice was = WorldFeatures.current();
        try {
            WorldFeatures.restore(new WorldFeatures.Choice(null, Map.of()));
            check(helper, !KitchenPages.DRYING.recipes(level).isEmpty() && MachinePages.RECYCLING.recipes(level).stream()
                    .anyMatch(r -> r.input().is(ModCooking.IRON_POT_ITEM.get())), "both are there with every part on");
            WorldFeatures.restore(new WorldFeatures.Choice(null, Map.of("ropes", false)));
            check(helper, KitchenPages.DRYING.recipes(level).isEmpty(), "no rope, nothing dried: " + KitchenPages.DRYING.recipes(level));
            WorldFeatures.restore(new WorldFeatures.Choice(null, Map.of("kitchen", false)));
            check(helper, MachinePages.RECYCLING.recipes(level).stream().noneMatch(r -> r.input().is(ModCooking.IRON_POT_ITEM.get()))
                    && MachinePages.RECYCLING.recipes(level).stream().anyMatch(r -> r.input().is(Items.IRON_PICKAXE)), "no kitchen, no pot recycled; a pickaxe still");
        } finally {
            WorldFeatures.restore(was);
        }
        helper.succeed();
    }

    private static PotRecipe pot(List<Ingredient> of) {
        return new PotRecipe(of.stream().map(ingredient -> new PotRecipe.Part(ingredient, 1)).toList(), PotRecipe.Liquid.WATER, 1000, 200,
                Optional.of(Items.BOWL.builtInRegistryHolder()), new PotRecipe.Result(Items.RABBIT_STEW.builtInRegistryHolder(), 1));
    }

    /** A pack's recipe may have eight ingredients, and the pot eight slots: the page showed six, and by it nothing cooked. */
    private static void eightInAPot(GameTestHelper helper) {
        List<Item> eight = List.of(Items.CARROT, Items.POTATO, Items.BEETROOT, Items.APPLE, Items.BREAD, Items.EGG, Items.SUGAR, Items.KELP);
        for (int many = 6; many <= 8; many++) {
            PotRecipe recipe = pot(eight.subList(0, many).stream().map(Ingredient::of).toList());
            List<String> problems = new ArrayList<>();
            look(KitchenPages.POT, List.of(recipe), problems);
            check(helper, problems.isEmpty(), many + " of them: " + problems);
            List<Item> shown = KitchenPages.POT.lay(recipe).slots().stream().filter(s -> s.role == PageLayout.Role.INPUT)
                    .flatMap(s -> s.items().stream()).map(ItemStack::getItem).toList();
            check(helper, shown.containsAll(eight.subList(0, many)), "all " + many + " shown: " + shown);
        }
        helper.succeed();
    }

    /**
     * What a client is sent of the pot recipes before the game's own: read back whole, and with no tag in it, which on a
     * /reload the client may not know yet; what no item makes now is left out.
     */
    private static void potRecipesAhead(GameTestHelper helper) {
        var level = helper.getLevel();
        var all = PotRecipe.all(level);
        var sent = new NookworksNetwork.PotRecipes(PotRecipe.ahead(all));
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        NookworksNetwork.PotRecipes.STREAM_CODEC.encode(buffer, sent);
        int bytes = buffer.readableBytes();
        var read = NookworksNetwork.PotRecipes.STREAM_CODEC.decode(buffer);
        check(helper, !all.isEmpty() && read.recipes().size() == all.size() && buffer.readableBytes() == 0 && bytes < 1 << 18,
                "every one of " + all.size() + " is read back: " + read.recipes().size() + ", " + bytes + " bytes");
        int tags = 0;
        var written = all.iterator();
        for (var holder : read.recipes()) {
            var was = written.next();
            check(helper, holder.id().equals(was.id()) && holder.value().result().equals(was.value().result()) && holder.value().pan() == was.value().pan(),
                    "in its place: " + holder.id() + ", " + was.id());
            for (int i = 0; i < was.value().ingredients().size(); i++) {
                Ingredient before = was.value().ingredients().get(i).ingredient();
                Ingredient after = holder.value().ingredients().get(i).ingredient();
                tags += !before.isCustom() && before.getValues().unwrapKey().isPresent() ? 1 : 0;
                check(helper, !after.isCustom() && after.getValues().unwrapKey().isEmpty() && after.items().toList().equals(before.items().toList()),
                        holder.id() + " by its items: " + after.items().toList());
            }
        }
        check(helper, tags > 0, "some are written with tags");
        Ingredient custom = net.neoforged.neoforge.common.crafting.DifferenceIngredient.of(Ingredient.of(Items.CARROT, Items.POTATO), Ingredient.of(Items.POTATO));
        Ingredient none = net.neoforged.neoforge.common.crafting.DifferenceIngredient.of(Ingredient.of(Items.CARROT), Ingredient.of(Items.CARROT));
        var made = PotRecipe.ahead(List.of(new RecipeHolder<>(ResourceKey.create(Registries.RECIPE, Nookworks.id("custom")), pot(List.of(custom))),
                new RecipeHolder<>(ResourceKey.create(Registries.RECIPE, Nookworks.id("none")), pot(List.of(custom, none)))));
        check(helper, made.size() == 1 && made.getFirst().value().ingredients().getFirst().ingredient().equals(Ingredient.of(Items.CARROT)),
                "another mod's kind of ingredient too: " + made);
        helper.succeed();
    }

    private static void openFromTheMachines(GameTestHelper helper) {
        int opening = 0;
        for (MachineLayout layout : MachineLayout.values()) {
            for (RecipePages.Opens opened : RecipePages.openedBy(layout)) {
                opening++;
                check(helper, layout.gauge() == MachineLayout.Gauge.ARROW || layout.gauge() == MachineLayout.Gauge.FLAME, layout + " has nothing to click");
                List<List<ItemLike>> stations = switch (opened) {
                    case RecipePage<?> ours -> ours.stations();
                    case RecipePages.Vanilla vanilla -> vanilla.stations();
                };
                check(helper, !stations.isEmpty(), layout + " opens a page done nowhere");
            }
        }
        check(helper, opening == 11, "nine machines open eleven pages: " + opening);
        check(helper, KitchenPages.MILLING.stations().getFirst().contains(ModOil.MOTOR_ITEM.get()), "a Motor turns a Hand Quern too");
        helper.succeed();
    }

    private static void listsAndInformation(GameTestHelper helper) {
        List<Item> apart = new ArrayList<>();
        RecipePages.apart((Item item, DataComponentType<?>[] by) -> apart.add(item));
        check(helper, apart.containsAll(List.of(ModItems.POSTER.get(), ModItems.LABEL.get(), ModItems.MOB_BOTTLE.get(), ModItems.CUT_FLOWER.get())),
                "told apart by what they carry: " + apart);
        check(helper, RecipePages.hidden().stream().anyMatch(s -> s.is(ModItems.GOLD_SORTER.get())), "the old sorters are not listed");
        List<ItemStack> on = new ArrayList<>();
        InfoPages.shown((stack, text) -> on.add(stack));
        check(helper, on.stream().noneMatch(ItemStack::isEmpty) && on.stream().anyMatch(s -> s.is(ModItems.SIFTER.get())), "information pages on real things");
        check(helper, on.stream().filter(s -> s.is(ModItems.CUT_FLOWER.get())).count() > 5, "a page on each cut flower");
        check(helper, InfoPages.fitted(Component.literal("粉砕機は石を砕く"), 4, String::length).getString().contains("\n"), "Japanese is broken into lines");
        Component english = Component.literal("The Crusher grinds stone");
        check(helper, InfoPages.fitted(english, 4, String::length) == english, "what has spaces is left to the viewer");
        helper.succeed();
    }
}

package dev.nookworks.client.dev;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

import dev.nookworks.Nookworks;
import dev.nookworks.compat.recipes.RecipePages;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotRichTooltipCallback;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.registration.IIngredientAliasRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.material.Fluid;

/**
 * DEVELOPMENT ONLY (left out of the jar, as this whole package is). JEI's side of the bridge's {@code pages} command: writes down
 * everything our plugin tells JEI - each category, its recipes, and for each recipe every slot, liquid, tooltip line, arrow and
 * text with its place, the stations, the information pages and the words to search by - so that a change to how the pages are made can be shown to have changed none of them; and opens
 * a page by its category and number, for a picture beside another viewer's.
 */
@JeiPlugin
public class JeiPages implements IModPlugin {
    private static IJeiRuntime runtime;

    @Override
    public Identifier getPluginUid() {
        return Nookworks.id("dev_pages");
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime available) {
        runtime = available;
    }

    /** {@code pages dump FILE}, {@code pages open CATEGORY N} (its N-th recipe), {@code pages sheet N} (the N-th of each) or {@code pages info ITEM}. */
    static void command(Minecraft mc, String[] a) {
        if (a[1].equals("dump")) {
            Path out = mc.gameDirectory.toPath().resolve(a[2]);
            try {
                Files.write(out, dump(new dev.nookworks.compat.jei.NookworksJeiPlugin()));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            Nookworks.LOGGER.info("[agent-input] JEI's pages written to {}", out.getFileName());
        } else if (a[1].equals("sheet")) {
            int n = Integer.parseInt(a[2]);
            mc.gui.setScreen(new PageSheetScreen(RecipePages.ALL.stream().map(page -> drawn(category(page.id().getPath()), n)).toList()));
        } else if (a[1].equals("info")) {
            ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(a[2])));
            var focus = runtime.getJeiHelpers().getFocusFactory().createFocus(mezz.jei.api.recipe.RecipeIngredientRole.INPUT,
                    mezz.jei.api.constants.VanillaTypes.ITEM_STACK, stack);
            var info = runtime.getRecipeManager().getRecipeCategory(RecipeTypes.INFORMATION);
            var recipes = runtime.getRecipeManager().createRecipeLookup(RecipeTypes.INFORMATION).limitFocus(List.of(focus)).get().toList();
            runtime.getRecipesGui().showRecipes(info, recipes, List.of(focus));
        } else {
            open(category(a[2]), Integer.parseInt(a[3]));
        }
    }

    private static <T> PageSheetScreen.Page drawn(IRecipeCategory<T> category, int n) {
        var manager = runtime.getRecipeManager();
        List<T> recipes = manager.createRecipeLookup(category.getRecipeType()).get().toList();
        var layout = manager.createRecipeLayoutDrawableOrShowError(category, recipes.get(n % recipes.size()),
                runtime.getJeiHelpers().getFocusFactory().getEmptyFocusGroup());
        return new PageSheetScreen.Page(category.getWidth(), category.getHeight(), (graphics, x, y) -> {
            layout.setPosition(x + PageSheetScreen.EDGE, y + PageSheetScreen.EDGE);
            layout.drawRecipe(graphics, -1, -1);
        });
    }

    private static <T> void open(IRecipeCategory<T> category, int n) {
        List<T> recipes = runtime.getRecipeManager().createRecipeLookup(category.getRecipeType()).get().toList();
        runtime.getRecipesGui().showRecipes(category, List.of(recipes.get(n)), List.of());
    }

    private static IRecipeCategory<?> category(String path) {
        return runtime.getRecipeManager().createRecipeCategoryLookup().get()
                .filter(c -> c.getRecipeType().getUid().equals(Nookworks.id(path))).findFirst().orElseThrow();
    }

    /** All {@code plugin} tells JEI, asked of it again with something in JEI's place that notes it. */
    static List<String> dump(IModPlugin plugin) {
        List<String> out = new ArrayList<>();
        List<IRecipeCategory<?>> categories = new ArrayList<>();
        plugin.registerCategories(noting(IRecipeCategoryRegistration.class, (method, args) -> categories.addAll(Arrays.asList((IRecipeCategory<?>[]) args[0]))));
        Map<IRecipeType<?>, List<?>> recipes = new HashMap<>();
        List<String> information = new ArrayList<>();
        plugin.registerRecipes(noting(IRecipeRegistration.class, (method, args) -> {
            if (method.equals("addRecipes")) {
                recipes.put((IRecipeType<?>) args[0], (List<?>) args[1]);
            } else {
                information.add(name(args[0] instanceof ItemStack stack ? stack : new ItemStack((ItemLike) args[0])) + ": "
                        + Arrays.stream((Component[]) args[args.length - 1]).map(Component::getString).collect(Collectors.joining("|")).replace("\n", "\\n"));
            }
        }));
        List<String> stations = new ArrayList<>();
        plugin.registerRecipeCatalysts(noting(IRecipeCatalystRegistration.class, (method, args) -> stations.add(((IRecipeType<?>) args[0]).getUid() + ": "
                + Arrays.stream((ItemLike[]) args[1]).map(item -> name(new ItemStack(item))).collect(Collectors.joining(", ")))));
        for (IRecipeCategory<?> category : categories) {
            out.add("== " + category.getRecipeType().getUid() + " \"" + category.getTitle().getString() + "\" " + category.getWidth() + "x" + category.getHeight());
            recipes(category, recipes.get(category.getRecipeType()), out);
        }
        out.add("== stations");
        stations.stream().sorted().forEach(out::add); // each kind of page's own, in the order given
        out.add("== information");
        out.addAll(information);
        out.add("== told apart, and found by");
        plugin.registerItemSubtypes(noting(ISubtypeRegistration.class, (method, args) -> out.add(name(new ItemStack((ItemLike) args[0])) + " by "
                + Arrays.toString((Object[]) args[1]))));
        plugin.registerIngredientAliases(noting(IIngredientAliasRegistration.class, (method, args) -> out.add(
                name(args[0] instanceof ItemStack stack ? stack : new ItemStack((ItemLike) args[0])) + " as "
                        + (args[1] instanceof Collection<?> words ? words : List.of(args[1])))));
        return out;
    }

    /** Something in place of one of JEI's registrations that passes on what is registered. */
    private static <R> R noting(Class<R> type, BiConsumer<String, Object[]> registered) {
        return type.cast(Proxy.newProxyInstance(JeiPages.class.getClassLoader(), new Class<?>[] {type}, (self, method, args) -> {
            if (method.getName().equals("getJeiHelpers")) {
                return runtime.getJeiHelpers();
            }
            registered.accept(method.getName(), args);
            return null;
        }));
    }

    private static <T> void recipes(IRecipeCategory<T> category, List<?> recipes, List<String> out) {
        IFocusGroup none = runtime.getJeiHelpers().getFocusFactory().getEmptyFocusGroup();
        int n = 0;
        for (Object any : recipes) {
            T recipe = category.getRecipeType().getRecipeClass().cast(any);
            Trace trace = new Trace();
            category.setRecipe((IRecipeLayoutBuilder) trace.of(IRecipeLayoutBuilder.class, trace.root("layout")), recipe, none);
            category.createRecipeExtras((IRecipeExtrasBuilder) trace.of(IRecipeExtrasBuilder.class, trace.root("extras")), recipe, none);
            out.add("-- " + n++);
            trace.write(out);
        }
    }

    private static String name(ItemStack stack) {
        return stack.getCount() + " " + BuiltInRegistries.ITEM.getKey(stack.getItem())
                + (stack.getComponentsPatch().isEmpty() ? "" : stack.getComponentsPatch().toString());
    }

    /**
     * Stands in for JEI's builders and notes what is asked of them, one line for each thing put on the page. The order things are
     * put on is not noted (JEI draws none over another), nor which of JEI's many ways to give a slot an item was used.
     */
    private static final class Trace {
        private static final class Thing {
            final String kind;
            final List<String> said = new ArrayList<>();
            final List<ItemStack> items = new ArrayList<>();
            final List<IRecipeSlotRichTooltipCallback> tips = new ArrayList<>();
            String at = "";

            Thing(String kind) {
                this.kind = kind;
            }
        }

        private final List<Thing> things = new ArrayList<>();
        private final Map<Object, Thing> made = new IdentityHashMap<>();
        private final List<String> links = new ArrayList<>();

        Thing root(String kind) {
            return new Thing(kind);
        }

        Object of(Class<?> type, Thing thing) {
            Object proxy = Proxy.newProxyInstance(JeiPages.class.getClassLoader(), new Class<?>[] {type}, (self, method, args) -> call(self, thing, method, args));
            this.made.put(proxy, thing);
            return proxy;
        }

        private Object call(Object self, Thing thing, Method method, Object[] args) {
            String name = method.getName();
            if (name.equals("hashCode")) {
                return System.identityHashCode(self);
            } else if (name.equals("equals")) {
                return self == args[0];
            } else if (name.equals("toString")) {
                return thing.kind;
            }
            Class<?> gives = method.getReturnType();
            if (thing.kind.equals("layout") || thing.kind.equals("extras")) {
                if (name.equals("createFocusLink")) {
                    this.links.add(Arrays.stream((Object[]) args[0]).map(slot -> this.made.get(slot).at).collect(Collectors.joining(" with ")));
                    return null;
                }
                Thing next = new Thing(name);
                this.things.add(next);
                if (args != null) {
                    for (Object arg : args) {
                        if (name.endsWith("Slot") && arg instanceof Integer) {
                            next.at += arg + ","; // addInputSlot(x, y)
                        } else {
                            next.said.add(say(arg));
                        }
                    }
                }
                return gives == void.class ? null : of(gives, next);
            }
            if (name.equals("setPosition")) {
                thing.at = Arrays.stream(args).map(String::valueOf).collect(Collectors.joining(",", "", ","));
            } else if (name.equals("addRichTooltipCallback")) {
                thing.tips.add((IRecipeSlotRichTooltipCallback) args[0]);
            } else if (name.startsWith("add") && put(thing, args)) {
                // noted as items
            } else {
                thing.said.add(name + (args == null ? "" : Arrays.stream(args).map(Trace::say).collect(Collectors.joining(", ", "(", ")"))));
            }
            return gives == void.class ? null : self;
        }

        private static boolean put(Thing thing, Object[] args) {
            if (args.length != 1) {
                return false;
            }
            switch (args[0]) {
                case ItemStack stack -> thing.items.add(stack);
                case ItemLike item -> thing.items.add(new ItemStack(item));
                case Ingredient ingredient -> ingredient.items().forEach(item -> thing.items.add(new ItemStack(item)));
                case List<?> list -> list.forEach(stack -> thing.items.add((ItemStack) stack));
                default -> {
                    return false;
                }
            }
            return true;
        }

        private static String say(Object arg) {
            return switch (arg) {
                case Component text -> "\"" + text.getString() + "\" " + text.getStyle();
                case FormattedText text -> "\"" + text.getString(Integer.MAX_VALUE) + "\"";
                case List<?> list -> list.stream().map(Trace::say).collect(Collectors.joining(", ", "[", "]"));
                case Fluid fluid -> BuiltInRegistries.FLUID.getKey(fluid).toString();
                case ItemStack stack -> name(stack);
                default -> String.valueOf(arg);
            };
        }

        /** What the slot's tooltip says of each thing it shows in turn. */
        private static List<String> tips(Thing thing) {
            List<String> lines = new ArrayList<>();
            for (Object shown : thing.items.isEmpty() ? List.of("the liquid") : thing.items) {
                List<String> said = new ArrayList<>();
                IRecipeSlotView view = (IRecipeSlotView) Proxy.newProxyInstance(JeiPages.class.getClassLoader(), new Class<?>[] {IRecipeSlotView.class},
                        (self, method, args) -> {
                            if (method.getName().equals("getDisplayedItemStack")) {
                                return shown instanceof ItemStack stack ? Optional.of(stack) : Optional.empty();
                            }
                            throw new UnsupportedOperationException(method.getName());
                        });
                ITooltipBuilder tooltip = (ITooltipBuilder) Proxy.newProxyInstance(JeiPages.class.getClassLoader(), new Class<?>[] {ITooltipBuilder.class},
                        (self, method, args) -> {
                            said.add(say(args[0]));
                            return null;
                        });
                thing.tips.forEach(tip -> tip.onRichTooltip(view, tooltip));
                lines.add(String.join(" / ", said));
            }
            return lines;
        }

        void write(List<String> out) {
            List<String> lines = new ArrayList<>();
            for (Thing thing : this.things) {
                lines.add("   " + thing.kind + " " + thing.at + " " + thing.items.stream().map(JeiPages::name).collect(Collectors.joining(" | "))
                        + " " + thing.said.stream().sorted().collect(Collectors.joining(" "))
                        + (thing.tips.isEmpty() ? "" : " tips " + tips(thing)));
            }
            this.links.forEach(link -> lines.add("   link " + link));
            lines.stream().sorted().forEach(out::add);
        }
    }
}

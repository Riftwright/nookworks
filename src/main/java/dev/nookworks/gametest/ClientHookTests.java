package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;
import java.util.zip.ZipFile;

import org.jspecify.annotations.Nullable;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import dev.nookworks.port.test.GameTestHelper;

/**
 * Our hooks in the client's code. The test run is a server: it never loads the classes they are in, so its count of the
 * hooks (CompatSweepTests) says nothing of them, and a player's game leaves one out without a word when a Minecraft
 * update moved its place. The chests' look at Christmas would be missed on three days of a year. So the classes are read
 * here, ours and the game's: each method a hook names is there, with the call or field it waits for.
 */
final class ClientHookTests {
    private ClientHookTests() {}

    static void register() {
        NookworksGameTests.test("client_hooks_have_their_places_in_the_game", ClientHookTests::places);
    }

    /** Whether a method of the game's class {@code in} calls {@code owner.name}. */
    static boolean calls(String in, String owner, String name) {
        ClassNode node = read(in);
        return node != null && node.methods.stream().flatMap(method -> Stream.of(method.instructions.toArray()))
                .anyMatch(step -> step instanceof MethodInsnNode call && call.owner.equals(owner) && call.name.equals(name));
    }

    private static void places(GameTestHelper helper) {
        JsonObject config = AssetAudit.asset("nookworks.mixins.json");
        check(helper, config != null, "our mixin config is there");
        int hooks = 0;
        List<String> lost = new ArrayList<>();
        for (JsonElement each : config.getAsJsonArray("client")) {
            ClassNode mixin = read(config.get("package").getAsString().replace('.', '/') + "/" + each.getAsString().replace('.', '/'));
            check(helper, mixin != null, each + " is a class of ours");
            hooks += (int) mixin.methods.stream().filter(method -> hook(method) != null).count();
            lost.addAll(lost(mixin, ClientHookTests::read));
        }
        check(helper, hooks >= 19, "the hooks read: " + hooks);
        check(helper, lost.isEmpty(), "hooks with no place in this Minecraft: " + String.join(" | ", lost));
        // and one whose place went is told: the same hooks over game classes with nothing in them
        for (String name : List.of("SheetsMixin", "StatsScreenGeneralMixin", "BoatRendererMixin", "MinecartRendererMixin")) {
            ClassNode mixin = read("dev/nookworks/mixin/client/" + name);
            check(helper, lost(mixin, game -> new ClassNode()).size() == targets(mixin).size(), name + " without its method is told");
        }
        check(helper, lost(read("dev/nookworks/mixin/client/StatsScreenGeneralMixin"), ClientHookTests::withoutCalls).size() == 1,
                "a call gone from its method is told");
        helper.succeed();
    }

    /** What the hooks of {@code mixin} look for and do not find in the game's classes as {@code game} reads them. */
    private static List<String> lost(ClassNode mixin, Function<String, @Nullable ClassNode> game) {
        List<String> lost = new ArrayList<>();
        for (String target : targets(mixin)) {
            ClassNode in = game.apply(target);
            for (MethodNode handler : mixin.methods) {
                AnnotationNode hook = hook(handler);
                if (hook == null) {
                    continue;
                }
                for (Object named : (List<?>) value(hook, "method")) {
                    String place = mixin.name.substring(mixin.name.lastIndexOf('/') + 1) + ": " + target + "." + named;
                    List<MethodNode> found = in == null ? List.of() : in.methods.stream()
                            .filter(method -> named.equals(method.name) || named.equals(method.name + method.desc)).toList();
                    if (found.isEmpty()) {
                        lost.add(place);
                        continue;
                    }
                    for (AnnotationNode at : ats(hook)) {
                        if (value(at, "target") instanceof String wanted && !wanted.isEmpty()
                                && found.stream().noneMatch(method -> Stream.of(method.instructions.toArray()).anyMatch(step -> wanted.equals(name(step))))) {
                            lost.add(place + " with " + wanted);
                        }
                    }
                    if (hook.desc.endsWith("/ModifyVariable;")) { // told by its type alone: one argument of it, no more
                        Type type = Type.getReturnType(handler.desc);
                        if (found.stream().noneMatch(method -> Arrays.stream(Type.getArgumentTypes(method.desc)).filter(type::equals).count() == 1)) {
                            lost.add(place + " with one " + type.getClassName());
                        }
                    }
                }
            }
        }
        return lost;
    }

    /** The game's class with no call and no field read left in it. */
    private static @Nullable ClassNode withoutCalls(String name) {
        ClassNode node = read(name);
        if (node != null) {
            node.methods.forEach(method -> Stream.of(method.instructions.toArray()).filter(step -> name(step) != null).forEach(method.instructions::remove));
        }
        return node;
    }

    /** A call or a field as a hook's "target" writes it. */
    private static @Nullable String name(AbstractInsnNode step) {
        return switch (step) {
            case MethodInsnNode call -> "L" + call.owner + ";" + call.name + call.desc;
            case FieldInsnNode field -> "L" + field.owner + ";" + field.name + ":" + field.desc;
            default -> null;
        };
    }

    private static List<String> targets(ClassNode mixin) {
        List<String> targets = new ArrayList<>();
        for (AnnotationNode each : both(mixin.visibleAnnotations, mixin.invisibleAnnotations)) {
            if (each.desc.endsWith("/Mixin;")) {
                if (value(each, "value") instanceof List<?> classes) {
                    classes.forEach(type -> targets.add(((Type) type).getInternalName()));
                }
                if (value(each, "targets") instanceof List<?> names) {
                    names.forEach(name -> targets.add(name.toString().replace('.', '/')));
                }
            }
        }
        return targets;
    }

    /** The annotation that makes {@code method} a hook: the one that names methods of the game. */
    private static @Nullable AnnotationNode hook(MethodNode method) {
        return both(method.visibleAnnotations, method.invisibleAnnotations).stream()
                .filter(each -> value(each, "method") instanceof List<?>).findFirst().orElse(null);
    }

    private static List<AnnotationNode> ats(AnnotationNode hook) {
        Object at = value(hook, "at");
        return at instanceof List<?> many ? many.stream().map(AnnotationNode.class::cast).toList() : at instanceof AnnotationNode one ? List.of(one) : List.of();
    }

    private static List<AnnotationNode> both(@Nullable List<AnnotationNode> visible, @Nullable List<AnnotationNode> invisible) {
        return Stream.of(visible, invisible).filter(java.util.Objects::nonNull).flatMap(List::stream).toList();
    }

    private static @Nullable Object value(AnnotationNode annotation, String name) {
        List<Object> values = annotation.values == null ? List.of() : annotation.values;
        for (int i = 0; i < values.size(); i += 2) {
            if (values.get(i).equals(name)) {
                return values.get(i + 1);
            }
        }
        return null;
    }

    static @Nullable ClassNode read(String name) {
        // (PORT: the game's classes by the game's own loader: the jar AssetAudit opens has 1.21.1's assets alone)
        try (InputStream in = name.startsWith("net/minecraft/") ? net.minecraft.world.level.block.Blocks.class.getResourceAsStream("/" + name + ".class")
                : AssetAudit.open(name + ".class")) {
            if (in == null) {
                return null;
            }
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, 0);
            return node;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}

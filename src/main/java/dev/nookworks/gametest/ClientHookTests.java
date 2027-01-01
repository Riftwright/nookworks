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

import net.minecraft.gametest.framework.GameTestHelper;

/**
 * Our hooks in the client's code. The test run is a server: it never loads the classes they are in, so its count of the
 * hooks (CompatSweepTests) says nothing of them, and a player's game leaves one out without a word when a Minecraft
 * update moved its place. The chests' look at Christmas would be missed on three days of a year. So the classes are read
 * here, ours and the game's: each method a hook names is there, with the call or field it waits for, and each field and
 * method of the game's that a hook uses as its own (a shadow: one gone ends the game as it starts).
 */
final class ClientHookTests {
    private ClientHookTests() {}

    static void register() {
        NookworksGameTests.test("client_hooks_have_their_places_in_the_game", ClientHookTests::places);
        NookworksGameTests.test("every_window_of_the_game_is_made_with_nothing_left_unread", ClientHookTests::windows);
    }

    /**
     * Whatever makes a window in the game's code is a class {@code GpuBackendMixin} hooks, before the call: with NeoForge's
     * loading window up, one made elsewhere could end the game as that window comes to the front.
     */
    private static void windows(GameTestHelper helper) {
        String make = "SDL_CreateWindow";
        ZipFile jar = AssetAudit.gameJar();
        check(helper, jar != null, "the game's jar is there");
        List<String> makers = jar.stream().map(entry -> entry.getName()).filter(name -> name.startsWith("com/mojang/") && name.endsWith(".class"))
                .map(name -> read(name.substring(0, name.length() - ".class".length())))
                .filter(node -> node.methods.stream().flatMap(method -> Stream.of(method.instructions.toArray()))
                        .anyMatch(step -> step instanceof MethodInsnNode call && call.name.startsWith(make)))
                .map(node -> node.name).sorted().toList();
        ClassNode mixin = read("dev/nookworks/mixin/client/GpuBackendMixin");
        check(helper, !makers.isEmpty() && makers.equals(targets(mixin).stream().sorted().toList()),
                "windows are made in " + makers + ", read first in " + targets(mixin));
        AnnotationNode hook = mixin.methods.stream().map(ClientHookTests::hook).filter(java.util.Objects::nonNull).findFirst().orElseThrow();
        check(helper, ats(hook).stream().allMatch(at -> value(at, "shift") == null), "read before the call, not after it");
        helper.succeed();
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
            lost.addAll(shadowsGone(mixin, ClientHookTests::read));
        }
        check(helper, hooks >= 23, "the hooks read: " + hooks);
        check(helper, lost.isEmpty(), "hooks with no place in this Minecraft: " + String.join(" | ", lost));
        // and one whose place went is told: the same hooks over game classes with nothing in them
        for (String name : List.of("ChestRendererMixin", "IsXmasMixin", "LocalTimeMixin", "StatsScreenGeneralMixin", "GpuBackendMixin", "MapRendererMixin")) {
            ClassNode mixin = read("dev/nookworks/mixin/client/" + name);
            check(helper, lost(mixin, game -> new ClassNode()).size() == targets(mixin).size(), name + " without its method is told");
        }
        check(helper, lost(read("dev/nookworks/mixin/client/StatsScreenGeneralMixin"), ClientHookTests::withoutCalls).size() == 1,
                "a call gone from its method is told");
        ClassNode music = read("dev/nookworks/mixin/client/MusicManagerMixin");
        check(helper, lost(music, ClientHookTests::withoutCalls).size() == 2 && shadowsGone(music, game -> new ClassNode()).size() == 4,
                "the music's two calls and four fields, gone, are told");
        helper.succeed();
    }

    /** The game's fields and methods {@code mixin} uses as its own (shadows) that are not in the game's class as {@code game} reads it. */
    private static List<String> shadowsGone(ClassNode mixin, Function<String, @Nullable ClassNode> game) {
        List<String> wanted = Stream.concat(
                mixin.fields.stream().filter(field -> shadow(field.visibleAnnotations, field.invisibleAnnotations)).map(field -> field.name + ":" + field.desc),
                mixin.methods.stream().filter(method -> shadow(method.visibleAnnotations, method.invisibleAnnotations)).map(method -> method.name + method.desc)).toList();
        List<String> gone = new ArrayList<>();
        for (String target : targets(mixin)) {
            ClassNode in = game.apply(target);
            for (String each : wanted) {
                if (in == null || Stream.concat(in.fields.stream().map(field -> field.name + ":" + field.desc),
                        in.methods.stream().map(method -> method.name + method.desc)).noneMatch(each::equals)) {
                    gone.add(mixin.name.substring(mixin.name.lastIndexOf('/') + 1) + ": " + target + "." + each);
                }
            }
        }
        return gone;
    }

    private static boolean shadow(@Nullable List<AnnotationNode> visible, @Nullable List<AnnotationNode> invisible) {
        return both(visible, invisible).stream().anyMatch(each -> each.desc.endsWith("/Shadow;"));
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

    private static @Nullable ClassNode read(String name) {
        try (InputStream in = AssetAudit.open(name + ".class")) {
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

package dev.nookworks.port.util;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import org.jspecify.annotations.Nullable;

import net.minecraft.world.item.TooltipFlag;

/**
 * PORT: NeoForge's {@code TooltipFlag#shouldDisplayAllInformation} - a tooltip read for a search, not shown - asked only
 * where there is one: it came in the course of 21.1, after the oldest NeoForge the mods run on (gradle.properties,
 * neo_version_floor). There no such question is answered yes: a recipe viewer's search reads what is shown.
 */
public final class TooltipFlags {
    private static final @Nullable MethodHandle ALL = find();

    private TooltipFlags() {}

    private static @Nullable MethodHandle find() {
        try {
            return MethodHandles.publicLookup().findVirtual(TooltipFlag.class, "shouldDisplayAllInformation", MethodType.methodType(boolean.class));
        } catch (NoSuchMethodException | IllegalAccessException e) {
            return null;
        }
    }

    /** Whether {@code flag}'s tooltip is asked for with everything it can say. */
    public static boolean everything(TooltipFlag flag) {
        if (ALL == null) {
            return false;
        }
        try {
            return (boolean) ALL.invokeExact(flag);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    /** Whether this NeoForge has the question at all (for the tests). */
    public static boolean known() {
        return ALL != null;
    }
}

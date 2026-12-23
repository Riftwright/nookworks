package dev.nookworks.feature;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import net.minecraft.resources.ResourceLocation;

/**
 * What a change of parts takes with it, for the parts list (the user, 2026-11-01: 「「これをオフにしたら、これとコレが作れなくなるよ」
 * って警告を出したうえで、オフにすること自体はできる」): the items it leaves nothing to reach, and the parts left with nothing
 * of theirs to be had. Here, not in the screen, so the GameTests can ask it.
 */
public final class PartsChange {
    private PartsChange() {}

    /**
     * The items still on by their own switches after the change that cannot be had any more, which could be had before
     * it: what switching off {@code before}'s parts that {@code after} has off takes besides their own items - those
     * nothing reaches any more, and those that need a part switched off ({@code _needs}: the Velarium Hammer with Velarium
     * off; r27, they went unnamed). Sorted.
     */
    public static List<String> newlyLost(Predicate<String> before, Predicate<String> after, Collection<String> kept) {
        Set<String> lostBefore = PartGraph.lost(before, kept);
        Set<String> lost = new java.util.TreeSet<>();
        for (String id : PartGraph.lost(after, kept)) {
            if (!lostBefore.contains(id) && Features.enabledByPart(id, before)) {
                lost.add(id);
            }
        }
        for (String id : Features.takenByNeeds(before, after)) {
            if (!lostBefore.contains(id)) { // the start-up config's kept items bring back what nothing reaches, not these
                lost.add(id);
            }
        }
        return new ArrayList<>(lost);
    }

    /** What switching a part off takes besides its own items: other parts' items, and other mods' recipes by mod. */
    public record Loss(List<String> items, Map<String, Integer> addons) {
        public boolean none() {
            return this.items.isEmpty() && this.addons.isEmpty();
        }
    }

    /**
     * What switching part {@code part} off takes, the parts {@code on} has on before it: the items of other parts
     * nothing reaches any more, and by mod the other mods' recipes of {@code gates} it stops - for a part's start-up
     * switch (the settings screen's Modpack Parts), asked as the world's parts list asks (the user, 2026-12-04, through
     * the add-on's session: 「tecが入っている環境で、ヴェラリウムを無効にすると『NookTechnologyの一部の機械が作成できなくなります』
     * といったアラートが出るようにしてほしい」).
     */
    public static Loss switchingOff(String part, Predicate<String> on, Collection<String> kept, List<AddonImpact.Gate> gates) {
        Predicate<String> after = other -> !other.equals(part) && on.test(other);
        return new Loss(newlyLost(on, after, kept), AddonImpact.newlyStopped(gates, on, after, kept));
    }

    /**
     * The parts switched off ({@code on}) that took part {@code part}: each would alone, switched on again, give something
     * to make its items with. Empty where more than one has to come back.
     */
    public static List<String> takenBy(String part, Predicate<String> on, Collection<String> kept) {
        return Features.PARTS.keySet().stream().filter(other -> !other.equals(part) && !on.test(other)).filter(other -> {
            Predicate<String> with = p -> p.equals(other) || p.equals(part) || on.test(p);
            return !taken(part, with, PartGraph.lost(with, kept));
        }).toList();
    }

    /**
     * Whether part {@code part}, on as {@code on} has it, is left with nothing of its own to be had - every item of it
     * in {@code lost} (the Printing Press and its posters and labels with the Electrolytic Cell off): shown off.
     */
    public static boolean taken(String part, Predicate<String> on, Set<String> lost) {
        // what nothing makes even with every part on (creative mode's Generator) counts neither way (CLI review 2026-12-17, 8)
        List<String> items = Features.PARTS.getOrDefault(part, List.of()).stream().map(ResourceLocation::toString).filter(PartGraph::everHad).toList();
        return !items.isEmpty() && Features.enabled(part, on) && items.stream().allMatch(lost::contains);
    }
}

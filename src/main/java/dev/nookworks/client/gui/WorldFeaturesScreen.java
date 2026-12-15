package dev.nookworks.client.gui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.jspecify.annotations.Nullable;

import dev.nookworks.feature.AddonImpact;
import dev.nookworks.feature.Features;
import dev.nookworks.feature.WorldFeatures;
import dev.nookworks.feature.PartGraph;
import dev.nookworks.feature.PartsChange;
import dev.nookworks.feature.WorldPartsEditing;
import dev.nookworks.ifworld.NookOfTheDeadWarning;
import dev.nookworks.client.SettingsGroups;
import dev.nookworks.client.gui.settings.ListScreen;
import dev.nookworks.client.gui.settings.SettingsLook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;

/**
 * Which parts of the mod a world has ({@link WorldFeatures}): a switch a part, two abreast, what the one under the pointer
 * is at the foot, and All on / All off (the user, 2026-10-26; in the settings screen's look since 2026-12-14). The parts
 * stand in groups, each under its heading with a switch for all of it (the user, 2026-11-01).
 * A part the start-up config switches off is shown off and cannot be switched on (the modpack's say); one that goes
 * with another - the Barter Terminal with the Mob Bottle - is off while that is, and so is one none of whose items
 * anything reaches any more (the Printing Press and its posters, with the Electrolytic Cell off: {@link PartGraph}).
 * Done with a change that takes more than the parts switched off asks first, naming every item it takes
 * ({@link PartsLossScreen}; the user, 2026-11-01: 「「これをオフにしたら、これとコレが作れなくなるよ」って警告を出したうえで、オフに
 * すること自体はできる」).
 * <p>
 * Opened from the Create World screen's More tab, Done with a change loads the world's data packs again, as a change of
 * data packs does, so its recipes and advancements are the chosen ones. Opened in a world from the mod's settings
 * (the user, 2026-10-31), Done sends the choice to the server, which writes it into the world's file for the next time
 * the world opens; one who may not change it (not an operator, on a server) sees it without the switches working.
 */
public final class WorldFeaturesScreen extends ListScreen {
    /** The Create World screen, which loads its data packs again for a new choice ({@code CreateWorldScreenMixin}). */
    public interface Host {
        /** Loads the data packs again; {@code failed} if they could not be (the screen it returns to is seen to). */
        void nookworks$reloadDataPacks(Runnable failed);
    }

    private static final Component INFO = Component.translatable("nookworks.world_features.info");
    private static final Component INFO_IN_GAME = Component.translatable("nookworks.world_features.info_in_game");
    private static final Component VIEW_ONLY = Component.translatable("nookworks.world_features.view_only");
    private static final Component PACK_SETS = Component.translatable("nookworks.settings.world_parts.off");
    private static final int MAX_H = 330;
    private final Screen parent;
    /** What the world had when the screen opened, and what is switched here (a locked part as it was). */
    private final Map<String, Boolean> before;
    private final Map<String, Boolean> chosen;
    /** What Done does with a changed choice: loads the new world's packs, or sends it to the server. */
    private final Consumer<Map<String, Boolean>> apply;
    /** Opened in a world (not on the Create World screen); and whether the one looking may change it there. */
    private final boolean inGame;
    private final boolean editable;
    /** Which parts the start-up config lets a world have: this game's on the Create World screen, the server's in a world. */
    private final Predicate<String> offered;
    /** Whether that config lets worlds choose at all. */
    private final boolean menu;
    private final List<Runnable> refresh = new ArrayList<>();
    /** What nothing reaches any more with the parts as switched here, worked out again at each change. */
    private Set<String> lost = Set.of();
    /**
     * The parts left with nothing that can be had, whichever way their own box is: one switched off is asked as if it
     * were on, so a box that cannot take is never one to tick and see go blank (the re-check of a91bf6aa).
     */
    private Set<String> taken = Set.of();
    /** The part last pointed at, its words at the foot. */
    private @Nullable String shown;
    private int left;
    private int top;
    private int wide;
    private int high;

    /** On the Create World screen {@code parent}, for the world being made. */
    public static WorldFeaturesScreen creating(Screen parent) {
        return new WorldFeaturesScreen(parent, WorldFeatures.choosing(), false, true, WorldFeatures::offered, true, chosen -> {
            WorldFeatures.Choice was = WorldFeatures.current();
            WorldFeatures.choose(chosen);
            ((Host) parent).nookworks$reloadDataPacks(() -> WorldFeatures.restore(was));
        });
    }

    /**
     * In a world, from the mod's settings: what its server shows, {@code view} - its file's choice, sent back by {@code
     * apply} on Done, and what the server's start-up config allows, whatever this game's own says (r19).
     */
    public static WorldFeaturesScreen playing(Screen parent, WorldPartsEditing.View view, Consumer<Map<String, Boolean>> apply) {
        return new WorldFeaturesScreen(parent, view.parts(), true, view.editable() && view.menu(),
                part -> view.offered().getOrDefault(part, true), view.menu(), chosen -> {
            apply.accept(chosen);
            Minecraft.getInstance().gui.setScreen(parent);
        });
    }

    private WorldFeaturesScreen(Screen parent, Map<String, Boolean> parts, boolean inGame, boolean editable,
            Predicate<String> offered, boolean menu, Consumer<Map<String, Boolean>> apply) {
        super(Component.translatable("nookworks.world_features.title"));
        this.parent = parent;
        this.before = new LinkedHashMap<>();
        Features.PARTS.keySet().forEach(part -> this.before.put(part, parts.getOrDefault(part, true)));
        this.chosen = new LinkedHashMap<>(this.before);
        this.inGame = inGame;
        this.editable = editable;
        this.offered = offered;
        this.menu = menu;
        this.apply = apply;
    }

    @Override
    protected void init() {
        this.refresh.clear();
        this.refresh.add(this::workOut);
        this.clearWidgets();
        this.lines.clear();
        this.wide = Math.min(this.width - 2 * PAD, MAX_W);
        this.high = Math.min(this.height - SettingsLook.TOP - PAD, MAX_H);
        this.left = (this.width - this.wide) / 2;
        this.top = SettingsLook.TOP + (this.height - SettingsLook.TOP - PAD - this.high) / 2;
        int foot = this.top + this.high - 6 - 16;
        this.frame(this.left, this.wide, this.top + 7, foot - 4, 48); // a title and three lines
        int y = 0;
        for (Map.Entry<String, List<String>> group : Features.GROUPS.entrySet()) {
            y = this.addGroup(y, group.getKey(), group.getValue());
        }
        this.linesDone();
        int w = Math.min(90, (this.wide - 12 - 3 * 4) / 4);
        int x = this.left + 6;
        SettingsLook.Key allOn = this.addRenderableWidget(new SettingsLook.Key(x, foot, w, 16,
                Component.translatable("nookworks.world_features.all_on"), () -> this.setAll(true)));
        SettingsLook.Key allOff = this.addRenderableWidget(new SettingsLook.Key(x + w + 4, foot, w, 16,
                Component.translatable("nookworks.world_features.all_off"), () -> this.setAll(false)));
        allOn.active = this.editable;
        allOff.active = this.editable;
        int right = this.left + this.wide - 6;
        this.addRenderableWidget(new SettingsLook.Key(right - 2 * w - 4, foot, w, 16, CommonComponents.GUI_CANCEL, this::onClose));
        this.addRenderableWidget(new SettingsLook.Key(right - w, foot, w, 16, CommonComponents.GUI_DONE, this::done));
        this.refresh.forEach(Runnable::run);
    }

    /** A group from {@code y} down: its heading, with a switch for every part of it that may be, and its parts; where it ends. */
    private int addGroup(int y, String group, List<String> parts) {
        Component name = Component.translatable("nookworks.world_features.group." + group);
        SettingsLook.Switch all = new SettingsLook.Switch(this.listX, 0, this.listW, HEADING, name, this.allChosen(parts), value -> {
            parts.stream().filter(this::free).forEach(part -> this.chosen.put(part, value));
            this.refresh.forEach(Runnable::run);
        });
        this.refresh.add(() -> {
            boolean whole = this.allChosen(parts);
            all.show(whole, !whole && parts.stream().filter(this::free).anyMatch(part -> this.chosen.getOrDefault(part, true)));
            all.active = this.editable && parts.stream().anyMatch(this::free);
        });
        y += y == 0 ? 0 : 5;
        this.lines.add(new Line(null, name, null, true, all, null, this.listX, this.listW, y, HEADING));
        y += HEADING;
        int col = 0;
        for (String part : parts) {
            boolean half = this.fitsHalf(Component.translatable(SettingsGroups.PART_KEY + part));
            if (col == 1 && !half) {
                y += ROW;
                col = 0;
            }
            int w = half ? this.halfW() : this.listW;
            this.lines.add(this.line(part, this.listX + col * (w + 8), w, y));
            y += half && col == 0 ? 0 : ROW;
            col = half && col == 0 ? 1 : 0;
        }
        return y + (col == 1 ? ROW : 0);
    }

    /** Whether every part of {@code parts} that may be switched is switched on here. */
    private boolean allChosen(List<String> parts) {
        return parts.stream().filter(this::free).allMatch(part -> this.chosen.getOrDefault(part, true));
    }

    /** What nothing reaches with the parts as switched, and which parts that leaves with nothing. */
    private void workOut() {
        List<String> kept = WorldFeatures.kept();
        this.lost = PartGraph.lost(this::on, kept);
        Set<String> taken = new java.util.HashSet<>();
        for (String part : Features.PARTS.keySet()) {
            if (this.on(part)) {
                if (PartsChange.taken(part, this::on, this.lost)) {
                    taken.add(part);
                }
            } else if (this.offered.test(part)) {
                Predicate<String> withIt = other -> other.equals(part) || this.on(other);
                if (PartsChange.taken(part, withIt, PartGraph.lost(withIt, kept))) {
                    taken.add(part);
                }
            }
        }
        this.taken = taken;
    }

    /** A part's row: the first of its items, its name and its switch. */
    private Line line(String part, int x, int w, int y) {
        Component name = Component.translatable("nookworks.configuration.features." + part);
        SettingsLook.Switch on = new SettingsLook.Switch(x, 0, w, ROW, name, this.shownOn(part), value -> {
            this.chosen.put(part, value);
            this.refresh.forEach(Runnable::run); // a part that goes with this one follows it
        });
        this.refresh.add(() -> {
            on.show(this.shownOn(part), false);
            on.active = this.free(part) && this.editable;
        });
        List<Identifier> items = Features.PARTS.getOrDefault(part, List.of());
        return new Line(part, name, items.isEmpty() ? null : items.getFirst().toString(), false, on, null, x, w, y, ROW);
    }

    /** All on or All off: every part that may be switched here (one the start-up config switches off stays off). */
    private void setAll(boolean on) {
        Features.PARTS.keySet().stream().filter(this.offered).forEach(part -> this.chosen.put(part, on));
        this.refresh.forEach(Runnable::run);
    }

    /**
     * Whether part {@code part} may be switched here: the start-up config leaves it on, the parts it needs are on, and
     * something still reaches its items.
     */
    private boolean free(String part) {
        return this.offered.test(part) && this.needsOn(part) && !this.taken(part);
    }

    /** Whether nothing reaches any item of part {@code part} with the others as switched here. */
    private boolean taken(String part) {
        return this.taken.contains(part);
    }

    /** Whether part {@code part} was on when the screen opened, its own switch alone. */
    private boolean wasOn(String part) {
        return this.offered.test(part) && this.before.getOrDefault(part, true);
    }

    private boolean needsOn(String part) {
        return Features.NEEDS.getOrDefault(part, List.of()).stream().allMatch(need -> Features.enabled(need, this::on));
    }

    /** Whether part {@code part} would be on in the world, its own switch alone. */
    private boolean on(String part) {
        return this.offered.test(part) && this.chosen.getOrDefault(part, true);
    }

    private boolean shownOn(String part) {
        return this.on(part) && this.needsOn(part) && !this.taken(part);
    }

    /** Why a part cannot be switched here, or null when it can. */
    private @Nullable Component why(String part) {
        if (!this.offered.test(part)) {
            Component locked = Component.translatable("nookworks.world_features.locked");
            // the If locked off by the start-up config, with Nook of the Dead installed: say what it costs
            return part.equals(NookOfTheDeadWarning.PART) && NookOfTheDeadWarning.present()
                    ? locked.copy().append("\n").append(Component.translatable("message.nookworks.notd_if_off"))
                    : locked;
        }
        List<String> off = Features.NEEDS.getOrDefault(part, List.of()).stream()
                .filter(need -> !Features.enabled(need, this::on)).toList();
        if (!off.isEmpty()) {
            MutableComponent names = Component.translatable("nookworks.configuration.features." + off.getFirst());
            for (int i = 1; i < off.size(); i++) {
                names.append(Component.translatable("nookworks.list.separator"))
                        .append(Component.translatable("nookworks.configuration.features." + off.get(i)));
            }
            return Component.translatable("nookworks.world_features.needs", names);
        }
        if (this.taken(part)) {
            return Component.translatable("nookworks.world_features.taken");
        }
        return null;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        SettingsLook.wall(g, this.font, this.width, this.height, this.title, 8, -1);
        SettingsLook.panel(g, this.left, this.top, this.wide, this.high, false);
        this.bays(g);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractRenderState(g, mouseX, mouseY, a);
        Line at = this.drawList(g, mouseX, mouseY, a);
        if (at != null && at.of() instanceof String part) {
            this.shown = part;
        }
        if (this.shown != null) {
            this.note(g, mouseX, mouseY, 0, Component.translatable("nookworks.configuration.features." + this.shown), null,
                    this.why(this.shown), SettingsGroups.partNote(this.shown));
        } else {
            this.note(g, mouseX, mouseY, 0, Component.translatable("nookworks.settings.world_parts"), null, null,
                    !this.inGame ? INFO : !this.menu ? PACK_SETS : this.editable ? INFO_IN_GAME : VIEW_ONLY);
        }
    }

    /**
     * With a change, the world's data packs load again with it; back on the Create World screen either way. With Nook of
     * the Dead installed, switching the If off is asked first: that add-on reaches its world through the If. A change
     * that takes more with it than the parts switched off - items nothing reaches any more - shows them, by name, to be
     * confirmed or gone back from.
     */
    private void done() {
        if (this.chosen.equals(this.before)) {
            this.onClose();
            return;
        }
        List<String> lost = PartsChange.newlyLost(this::wasOn, this::on, WorldFeatures.kept());
        // other mods' recipes the change stops (nookTechnology's, with the Motor off), counted by mod
        Map<String, Integer> addons = AddonImpact.newlyStopped(AddonImpact.gates(), this::wasOn, this::on, WorldFeatures.kept());
        Runnable save = lost.isEmpty() && addons.isEmpty() ? this::apply
                : () -> this.minecraft.gui.setScreen(new PartsLossScreen(this, lost, addons, this::apply));
        if (NookOfTheDeadWarning.present() && !this.on(NookOfTheDeadWarning.PART) && this.wasOn(NookOfTheDeadWarning.PART)) {
            this.minecraft.gui.setScreen(new ConfirmScreen(yes -> {
                if (yes) {
                    save.run();
                } else {
                    this.minecraft.gui.setScreen(this);
                }
            }, Component.translatable("nookworks.world_features.notd.title"), Component.translatable("nookworks.world_features.notd.message")));
            return;
        }
        save.run();
    }

    private void apply() {
        this.apply.accept(Map.copyOf(this.chosen));
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(this.parent);
    }
}

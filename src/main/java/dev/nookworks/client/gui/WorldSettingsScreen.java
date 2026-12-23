package dev.nookworks.client.gui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.NookworksConfig;
import dev.nookworks.NookworksNetwork;
import dev.nookworks.client.SettingsGroups;
import dev.nookworks.client.gui.settings.SettingsLook;
import dev.nookworks.client.gui.settings.SettingsScreen;
import dev.nookworks.client.settings.SettingsModel.Group;
import dev.nookworks.client.settings.SettingsModel.Opt;
import dev.nookworks.client.settings.SettingsModel.Scope;
import dev.nookworks.feature.AddonImpact;
import dev.nookworks.feature.Features;
import dev.nookworks.feature.PartGraph;
import dev.nookworks.feature.PartsChange;
import dev.nookworks.feature.WorldFeatures;
import dev.nookworks.feature.WorldPartsEditing;
import dev.nookworks.feature.WorldSettingsFile;
import dev.nookworks.ifworld.NookOfTheDeadWarning;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.LockIconButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * This World's Settings (the user, 2026-12-17: 「その他のタブに入ってるやつと、ゲーム中に開ける設定を一緒にはできないの？」 -
 * DECISIONS, "Each world its own settings, and a lock"): one screen for a world, the same from the Create World screen's
 * More tab and in a world (the mod's settings, its key "This World's Settings"). Its features come first - which parts of
 * the mod the world has ({@link WorldFeatures}), in their groups, each with a switch for all of it - and then its own
 * settings ({@link SettingsGroups#worldGroups}), by what they are about. Under the groups, vanilla's padlock, as the
 * difficulty has: locked, nothing here changes in the world any more.
 * <p>
 * On the Create World screen the world's settings are not loaded (there is no world): what is shown and changed is
 * {@link WorldSettingsFile}'s, written into the new world's own copy as it is made; a change of its parts loads the
 * screen's data packs again, as a change of data packs does; the padlock opens and closes freely, the world made as it
 * stands. In a world, its settings are its own copy, loaded; its parts go to the server as the screen closes, for the
 * world's next opening ({@link WorldPartsEditing}); the padlock asks first. On another's server the settings are the
 * server's and shown only, the parts changed by an operator, and there is no padlock (a single player's world's, as the
 * difficulty lock is).
 * <p>
 * A part the start-up config switches off is shown off and cannot be switched on (the modpack's say); one that goes
 * with another - the Barter Terminal with the Mob Bottle - is off while that is, and so is one none of whose items
 * anything reaches any more ({@link PartGraph}). A change of parts that takes more than the parts switched off is asked
 * first, naming every item it takes ({@link PartsLossScreen}).
 */
public final class WorldSettingsScreen extends SettingsScreen {
    /** The Create World screen, which loads its data packs again for a new choice ({@code CreateWorldScreenMixin}). */
    public interface Host {
        /** Loads the data packs again; {@code failed} if they could not be (the screen it returns to is seen to). */
        void nookworks$reloadDataPacks(Runnable failed);
    }

    private static final String FEATURES = "features";
    private static final Component INFO = Component.translatable("nookworks.world_features.info");
    private static final Component INFO_IN_GAME = Component.translatable("nookworks.world_features.info_in_game");
    private static final Component VIEW_ONLY = Component.translatable("nookworks.world_features.view_only");
    private static final Component PACK_CHOOSES = Component.translatable("nookworks.world_features.pack_chooses");
    private static final Component LOCKED = Component.translatable("nookworks.world_settings.locked");

    /** Made for the world on the Create World screen, not one being played. */
    private final boolean creating;
    /** What the world had when the screen opened, and what is switched here. */
    private final Map<String, Boolean> before;
    private final Map<String, Boolean> chosen;
    /** Which parts the start-up config lets a world have: this game's on the Create World screen, the server's in a world. */
    private final Predicate<String> offered;
    /** Whether the pack lets worlds choose their parts (and lock): with it off, the screen has its settings alone. */
    private final boolean menu;
    /** Whether the one looking may change the world's parts here. */
    private final boolean partsEditable;
    /** Whether this player may lock the world (its single player owner), or on the Create World screen, close the padlock. */
    private final boolean lockable;
    /** In a world: it is locked. On the Create World screen: the world is to be made locked. */
    private boolean locked;
    private final boolean lockedBefore;
    private final List<Runnable> refresh = new ArrayList<>();
    /** On the Create World screen: the world's settings as changed before this screen opened, put back if its change is undone. */
    private final Map<String, Object> settingsBefore;
    /** What nothing reaches any more with the parts as switched here, and the parts left with nothing. */
    private Set<String> lost = Set.of();
    private Set<String> taken = Set.of();
    private final Map<String, Component> takenBy = new HashMap<>();
    private @Nullable LockIconButton padlock;
    /** The world settings the features list switches: each switch's, and each part's that has one, by name. */
    private final Map<String, Opt> settings = new LinkedHashMap<>();

    /** On the Create World screen {@code parent}, for the world being made. */
    public static WorldSettingsScreen creating(Screen parent) {
        return new WorldSettingsScreen(parent, true, WorldFeatures.choosing(), WorldFeatures::offered, WorldFeatures.menuShown(),
                WorldFeatures.menuShown(), WorldFeatures.menuShown(), WorldFeatures.choosingLocked());
    }

    /** In a world, from the mod's settings: what its server says of it, {@code view}. */
    public static WorldSettingsScreen playing(Screen parent, WorldPartsEditing.View view) {
        return new WorldSettingsScreen(parent, false, view.parts(), part -> view.offered().getOrDefault(part, true), view.menu(),
                view.editable() && view.menu(), view.mayLock(), view.locked());
    }

    private WorldSettingsScreen(Screen parent, boolean creating, Map<String, Boolean> parts, Predicate<String> offered, boolean menu,
            boolean partsEditable, boolean lockable, boolean locked) {
        super(ModList.get().getModContainerById(Nookworks.MODID).orElseThrow(), parent, Component.translatable("nookworks.world_settings.title"),
                "nookworks.settings.", groups(menu));
        this.creating = creating;
        this.before = new LinkedHashMap<>();
        Features.PARTS.keySet().forEach(part -> this.before.put(part, parts.getOrDefault(part, true)));
        this.chosen = new LinkedHashMap<>(this.before);
        this.offered = offered;
        this.menu = menu;
        this.partsEditable = partsEditable;
        this.lockable = lockable && menu;
        // in a world the server's word: a locked world stays so with the pack's worldMenu switched off since (CLI review 1)
        this.locked = creating ? locked && menu : locked;
        this.settingsBefore = creating ? WorldSettingsFile.chosen() : Map.of();
        this.lockedBefore = this.locked;
        Features.SWITCHES.forEach((id, s) -> this.settings.put(id, setting(s.setting(), s.icon())));
        Features.PART_SETTINGS.forEach((part, path) -> this.settings.put(part, setting(path, null)));
    }

    private static Opt setting(String path, @Nullable String icon) {
        return new Opt(NookworksConfig.bool(path), NookworksConfig.SPEC, Scope.WORLD, icon, dev.nookworks.client.settings.SettingsModel.Unit.PLAIN);
    }

    private static List<Group> groups(boolean menu) {
        List<Group> groups = new ArrayList<>();
        // its rows are this screen's own: the parts (as the pack has them, where worlds may not choose) and the switches
        groups.add(new Group(FEATURES, "nookworks:machine_chassis", List.of(), true));
        groups.addAll(SettingsGroups.worldGroups());
        return groups;
    }

    /** Whether this screen is for the world being played (not one being made). */
    public boolean inGame() {
        return !this.creating;
    }

    /** Whether nothing here may change: a world played that is locked. (The padlock closed on the Create World screen locks the world once made.) */
    private boolean frozen() {
        return !this.creating && this.locked;
    }

    // ---- the world's own settings

    @Override
    protected Object now(Opt opt) {
        return this.creating && opt.scope() == Scope.WORLD ? WorldSettingsFile.shown(opt.value()) : super.now(opt);
    }

    @Override
    protected void store(Opt opt, Object value) {
        if (this.creating && opt.scope() == Scope.WORLD) {
            WorldSettingsFile.choose(opt.value(), value);
        } else {
            super.store(opt, value);
        }
    }

    @Override
    protected boolean editable(Opt opt) {
        return this.creating || !this.frozen() && super.editable(opt);
    }

    @Override
    protected @Nullable Component warning(Opt opt) {
        Component shut = this.creating ? null : this.frozen() ? LOCKED : super.warning(opt);
        return shut != null ? shut : SettingsGroups.featureOff(opt, this::rowOn); // how something works that this world has not
    }

    @Override
    protected int picture(GuiGraphicsExtractor g, Opt opt, int x, int y, int h) {
        return NookworksConfigScreen.drawPicture(g, this.font, opt, x, y, h);
    }

    @Override
    protected @Nullable Component groupNote(Group g) {
        if (this.frozen()) {
            return LOCKED;
        }
        if (g.id().equals(FEATURES)) {
            // the pack's worldMenu off: the parts are its, the switches still this world's (CLI review 3)
            if (!this.menu) {
                return this.settings.values().stream().anyMatch(this::editable) ? PACK_CHOOSES : VIEW_ONLY;
            }
            return this.creating ? INFO : this.partsEditable ? INFO_IN_GAME : VIEW_ONLY;
        }
        return super.groupNote(g);
    }

    // ---- the foot: the padlock and Done

    @Override
    protected int footHeight() {
        return 20;
    }

    @Override
    protected void addFoot(int x, int y, int w, int h) {
        int done = x;
        if (this.lockable) {
            this.padlock = this.addRenderableWidget(new LockIconButton(x, y, button -> this.padlockPressed()));
            this.showPadlock();
            done = x + 23;
        }
        this.addRenderableWidget(new SettingsLook.Key(done, y, x + w - done, h, CommonComponents.GUI_DONE, this::onClose));
    }

    private void showPadlock() {
        if (this.padlock == null) {
            return;
        }
        this.padlock.setLocked(this.locked);
        this.padlock.active = !this.frozen();
        this.padlock.setTooltip(Tooltip.create(Component.translatable(this.creating
                ? this.locked ? "nookworks.world_settings.lock.create_on" : "nookworks.world_settings.lock.create"
                : this.locked ? "nookworks.world_settings.locked" : "nookworks.world_settings.lock")));
    }

    /**
     * On the Create World screen the padlock opens and closes; in a world it locks, once asked - the parts switched here
     * sent first, as Done would send them, and what was changed of the settings written.
     */
    private void padlockPressed() {
        if (this.creating) {
            this.locked = !this.locked;
            this.showPadlock();
            return;
        }
        if (this.frozen()) {
            return;
        }
        this.minecraft.gui.setScreen(new ConfirmScreen(yes -> {
            if (!yes) {
                this.minecraft.gui.setScreen(this);
                return;
            }
            this.saveNow();
            // the parts go with the lock, written at once; the screen shows it locked when the server says it is (heard)
            this.commitParts(true, () -> this.minecraft.gui.setScreen(this));
        }, Component.translatable("nookworks.world_settings.lock.title"), NookworksConfigScreen.asked(this.font, this.width, "nookworks.world_settings.lock.message")));
    }

    /** The server's word on the world, {@code view}, came while this screen was open (after locking it): shown as it now is. */
    public void heard(WorldPartsEditing.View view) {
        this.saveNow();
        this.minecraft.gui.setScreen(playing(this.parent(), view));
    }

    // ---- the world's features: rows of this screen's own

    @Override
    protected boolean ownRows(Group g, String wanted) {
        if (!g.id().equals(FEATURES)) {
            return false;
        }
        this.refresh.clear();
        this.refresh.add(this::workOut);
        int y = this.contentH();
        List<String> every = Features.LAYOUT.values().stream().flatMap(List::stream).toList();
        if (wanted.isEmpty()) {
            Component all = Component.translatable("nookworks.world_features.title");
            y = this.heading(y, all, every);
            for (Map.Entry<String, List<String>> group : Features.LAYOUT.entrySet()) {
                y = this.heading(y + 3, Component.translatable("nookworks.world_features.group." + group.getKey()), group.getValue());
                y = this.rows(y, group.getValue());
            }
        } else {
            List<String> found = every.stream().filter(id -> this.found(id, wanted)).toList();
            if (!found.isEmpty()) {
                this.lines.add(new Line(null, this.text("group." + FEATURES), "nookworks:machine_chassis", true, null, null, this.listX, this.listW,
                        y == 0 ? y : y + 3, HEADING));
                int first = this.lines.size();
                this.rows((y == 0 ? y : y + 3) + HEADING, found);
                // found by the name of one of its things: that thing is its picture
                for (int i = first; i < this.lines.size(); i++) {
                    String id = (String) this.lines.get(i).of();
                    Identifier thing = SettingsGroups.allIn(own(id), wanted) ? null : SettingsGroups.thing(id, wanted);
                    if (thing != null) {
                        this.lines.set(i, this.lines.get(i).pictured(thing.toString()));
                    }
                }
            }
        }
        this.refresh.forEach(Runnable::run);
        return true;
    }

    private boolean found(String id, String wanted) {
        return SettingsGroups.allIn(own(id) + "\n" + SettingsGroups.thingNames(id), wanted);
    }

    /** The words of row {@code id} itself: its name and what it says it is. */
    private static String own(String id) {
        return Component.translatable(SettingsGroups.PART_KEY + id).getString() + "\n" + SettingsGroups.partNote(id).getString();
    }

    /** A heading at {@code y} with a switch for every row of {@code ids} that may be switched; where it ends. */
    private int heading(int y, Component name, List<String> ids) {
        SettingsLook.Switch all = new SettingsLook.Switch(this.listX, 0, this.listW, HEADING, name, this.headingOf(ids).on(), value -> {
            this.switchAll(ids, value);
            this.refresh.forEach(Runnable::run);
        });
        this.refresh.add(() -> {
            SettingsGroups.Heading shown = this.headingOf(ids);
            all.show(shown.on(), shown.partly());
            all.active = ids.stream().anyMatch(this::switchable);
        });
        this.lines.add(new Line(null, name, null, true, all, null, this.listX, this.listW, y, HEADING));
        return y + HEADING;
    }

    /** The rows of {@code ids} (parts and switches) from {@code y} down, two abreast where they fit; where they end. */
    private int rows(int y, List<String> ids) {
        int col = 0;
        for (String id : ids) {
            boolean half = this.fitsHalf(Component.translatable(SettingsGroups.PART_KEY + id));
            if (col == 1 && !half) {
                y += ROW;
                col = 0;
            }
            int w = half ? this.halfW() : this.listW;
            this.lines.add(this.row(id, this.listX + col * (w + 8), w, y));
            y += half && col == 0 ? 0 : ROW;
            col = half && col == 0 ? 1 : 0;
        }
        return y + (col == 1 ? ROW : 0);
    }

    /** A row: a part's first item or a switch's picture, its name and its switch. */
    private Line row(String id, int x, int w, int y) {
        Component name = Component.translatable(SettingsGroups.PART_KEY + id);
        SettingsLook.Switch on = new SettingsLook.Switch(x, 0, w, ROW, name, this.rowOn(id), value -> {
            this.switchRow(id, value);
            this.refresh.forEach(Runnable::run); // a part that goes with this one follows it
        });
        this.refresh.add(() -> {
            on.show(this.rowOn(id), false);
            on.active = this.switchable(id);
        });
        return new Line(id, name, Features.icon(id), false, on, null, x, w, y, ROW);
    }

    /** Whether row {@code id} is on: its part, and the setting it switches (a switch is its setting alone). */
    private boolean rowOn(String id) {
        Opt setting = this.settings.get(id);
        boolean set = setting == null || Boolean.TRUE.equals(this.now(setting));
        return Features.PARTS.containsKey(id) ? this.shownOn(id) && set : set;
    }

    /**
     * Whether row {@code id} may be switched here: a part as the pack and what it needs allow, by one who may change the
     * world's parts; a setting where this screen may change the world's settings. A part's setting that cannot be changed
     * here and is off (a server's own) leaves its row as it is.
     */
    private boolean switchable(String id) {
        if (this.frozen()) {
            return false;
        }
        Opt setting = this.settings.get(id);
        if (!Features.PARTS.containsKey(id)) {
            return setting != null && this.editable(setting);
        }
        if (this.partSwitchable(id)) {
            return setting == null || this.editable(setting) || Boolean.TRUE.equals(this.now(setting));
        }
        // the part is not to be switched here (the pack's, the server's): its setting alone, while the part is on
        return setting != null && this.editable(setting) && this.shownOn(id);
    }

    /** Whether part {@code id} itself may be switched here. */
    private boolean partSwitchable(String id) {
        return this.free(id) && this.partsEditable;
    }

    /**
     * Switches every row of {@code ids} that may be switched: those that may be now all at once, then those that this
     * frees (a part switched on with the part it needs), until none is left. One by one, a part whose need went first
     * would be passed over and stay chosen, and come back with that need (the Barter Terminal with the Mob Bottle).
     */
    private void switchAll(List<String> ids, boolean value) {
        Set<String> done = new HashSet<>();
        for (List<String> now = ids.stream().filter(this::switchable).toList(); !now.isEmpty();
                now = ids.stream().filter(id -> !done.contains(id)).filter(this::switchable).toList()) {
            now.forEach(id -> this.switchRow(id, value));
            done.addAll(now);
            this.workOut();
        }
    }

    private void switchRow(String id, boolean value) {
        if (Features.PARTS.containsKey(id) && this.partSwitchable(id)) {
            this.chosen.put(id, value);
        }
        Opt setting = this.settings.get(id);
        if (setting != null && this.editable(setting)) {
            this.set(setting, value);
        }
    }

    @Override
    protected boolean otherNote(GuiGraphicsExtractor g, int mouseX, int mouseY, Object of) {
        if (!(of instanceof String part) || !Features.PARTS.containsKey(part) && !Features.SWITCHES.containsKey(part)) {
            return false;
        }
        Opt setting = this.settings.get(part);
        Component why = this.frozen() ? LOCKED : Features.PARTS.containsKey(part) ? this.why(part) : this.warning(setting);
        if (why == null && setting != null && !this.switchable(part)) {
            why = this.warning(setting); // greyed for its setting (a server's): say why (CLI review 12)
        }
        // the picture its setting had on the settings' list (the Building Wand's, the hammers' 3x3), where it has one
        int pictured = setting == null ? 0 : this.picture(g, setting, this.rightX + 11, this.noteTop + 5, this.noteH < 76 ? 50 : this.noteH - 10);
        // when a switch takes hold, beside its name: a part at the world's next opening, a setting at once
        Component when = this.creating || !this.switchable(part) ? null : Component.translatable("nookworks.world_features.when."
                + (Features.PARTS.containsKey(part) && this.partSwitchable(part) ? "next" : "now"));
        this.note(g, mouseX, mouseY, pictured == 0 ? 0 : pictured + 3, Component.translatable(SettingsGroups.PART_KEY + part), when, why,
                SettingsGroups.partNote(part));
        return true;
    }

    /** How the switch over the rows {@code ids} shows. */
    private SettingsGroups.Heading headingOf(List<String> ids) {
        return SettingsGroups.heading(ids, this::switchable, this::rowOn);
    }

    /** What nothing reaches with the parts as switched, and which parts that leaves with nothing. */
    private void workOut() {
        List<String> kept = WorldFeatures.kept();
        this.lost = PartGraph.lost(this::on, kept);
        Set<String> taken = new HashSet<>();
        for (String part : Features.PARTS.keySet()) {
            if (this.on(part)) {
                if (PartsChange.taken(part, this::on, this.lost)) {
                    taken.add(part);
                }
            } else if (this.offered.test(part)) {
                // one switched off is asked as if it were on, so a box that cannot take is never one to tick and see go blank
                Predicate<String> withIt = other -> other.equals(part) || this.on(other);
                if (PartsChange.taken(part, withIt, PartGraph.lost(withIt, kept))) {
                    taken.add(part);
                }
            }
        }
        this.taken = taken;
        this.takenBy.clear();
    }

    /** Why part {@code part} is taken, worked out when first asked: which part switched off took it, where one alone did. */
    private Component takenWhy(String part) {
        return this.takenBy.computeIfAbsent(part, p -> {
            List<String> by = PartsChange.takenBy(p, this::on, WorldFeatures.kept());
            return by.isEmpty() ? Component.translatable("nookworks.world_features.taken")
                    : Component.translatable("nookworks.world_features.taken_by", SettingsGroups.names(by));
        });
    }

    /** Whether part {@code part} may be switched here: the start-up config leaves it on, what it needs is on, and something still reaches its items. */
    private boolean free(String part) {
        return this.offered.test(part) && this.needsOn(part) && !this.taken.contains(part);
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
        return this.on(part) && this.needsOn(part) && !this.taken.contains(part);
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
        List<String> off = Features.NEEDS.getOrDefault(part, List.of()).stream().filter(need -> !Features.enabled(need, this::on)).toList();
        if (!off.isEmpty()) {
            return Component.translatable("nookworks.world_features.needs", SettingsGroups.names(off));
        }
        return this.taken.contains(part) ? this.takenWhy(part) : null;
    }

    // ---- closing

    /**
     * Runs {@code then} once the parts switched here are on their way: with Nook of the Dead installed, switching the If
     * off is asked first (that add-on reaches its world through it); a change that takes more with it than the parts
     * switched off shows what, by name, to be confirmed or gone back from (back to this screen, and {@code then} not run).
     * On the Create World screen the data packs load again with the new choice; in a world it goes to the server, for the
     * world's next opening.
     */
    private void commitParts(Runnable then) {
        this.commitParts(false, then);
    }

    /** As {@link #commitParts(Runnable)}; with {@code lock}, the world locked by the same message, with the parts. */
    private void commitParts(boolean lock, Runnable then) {
        boolean changed = !this.chosen.equals(this.before) && this.partsEditable;
        if (!changed) {
            if (lock) {
                ClientPacketDistributor.sendToServer(new NookworksNetwork.LockWorld(Map.of()));
            }
            then.run();
            return;
        }
        List<String> lost = PartsChange.newlyLost(this::wasOn, this::on, WorldFeatures.kept());
        // other mods' recipes the change stops (nookTechnology's, with the Motor off), counted by mod
        Map<String, Integer> addons = AddonImpact.newlyStopped(AddonImpact.gates(), this::wasOn, this::on, WorldFeatures.kept());
        Runnable send = () -> {
            if (!this.creating) {
                ClientPacketDistributor.sendToServer(lock ? new NookworksNetwork.LockWorld(Map.copyOf(this.chosen))
                        : new NookworksNetwork.SetWorldParts(Map.copyOf(this.chosen)));
            }
            then.run();
        };
        Runnable save = lost.isEmpty() && addons.isEmpty() ? send : () -> this.minecraft.gui.setScreen(new PartsLossScreen(this, lost, addons, send));
        if (NookOfTheDeadWarning.present() && !this.on(NookOfTheDeadWarning.PART) && this.wasOn(NookOfTheDeadWarning.PART)) {
            this.minecraft.gui.setScreen(new ConfirmScreen(yes -> {
                if (yes) {
                    save.run();
                } else {
                    this.minecraft.gui.setScreen(this);
                }
            }, Component.translatable("nookworks.world_features.notd.title"),
                    NookworksConfigScreen.asked(this.font, this.width, "nookworks.world_features.notd.message")));
            return;
        }
        save.run();
    }

    @Override
    public void onClose() {
        if (this.creating) {
            boolean partsChanged = this.partsEditable && !this.chosen.equals(this.before);
            if (!partsChanged) {
                if (this.locked != this.lockedBefore) {
                    WorldFeatures.choose(WorldFeatures.choosing(), this.locked);
                }
                this.minecraft.gui.setScreen(this.parent());
                return;
            }
            this.commitParts(() -> {
                WorldFeatures.Choice was = WorldFeatures.current();
                WorldFeatures.choose(Map.copyOf(this.chosen), this.locked);
                // undone (a data pack that would not load): the parts as they were, and the settings changed here too (CLI review 9)
                ((Host) this.parent()).nookworks$reloadDataPacks(() -> {
                    WorldFeatures.restore(was);
                    WorldSettingsFile.restoreChosen(this.settingsBefore);
                });
            });
            return;
        }
        this.commitParts(super::onClose);
    }
}

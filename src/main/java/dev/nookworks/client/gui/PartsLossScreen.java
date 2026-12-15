package dev.nookworks.client.gui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import dev.nookworks.feature.AddonImpact;
import dev.nookworks.ifworld.NookOfTheDeadWarning;
import dev.nookworks.client.gui.settings.ListScreen;
import dev.nookworks.client.gui.settings.SettingsLook;
import dev.nookworks.port.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Items;

/**
 * Asked before a change of parts is saved that takes more with it than the parts switched off (the user, 2026-11-01:
 * 「「これをオフにしたら、これとコレが作れなくなるよ」って警告を出したうえで、オフにすること自体はできる」): every item nothing reaches
 * any more, each with its picture and name, under a line saying so - and, with Nook of the Dead installed and the If's
 * mirror among them, what that costs - and other mods' recipes it stops, counted by mod ({@link AddonImpact}: with the
 * Motor off most of nookTechnology goes; the user, 2026-11-03). Switch off anyway, or go back to the list. Asked too as a
 * part's start-up switch is turned off on the settings screen (2026-12-04), which may be on the title screen: there items
 * cannot be made yet (26.3 binds their components with a world's registries), so each is named without its picture.
 */
public final class PartsLossScreen extends ListScreen {
    private static final int WIDE = 340;

    private final Screen parent;
    private final List<Thing> lost;
    private final boolean notd;
    private final Map<String, Integer> addons;
    private final Runnable confirmed;
    private final List<Said> said = new ArrayList<>();
    private int left;
    private int top;
    private int high;

    /** A line of the words over the list, and its colour. */
    private record Said(FormattedCharSequence words, int colour, int y) {}

    /**
     * Over {@code parent}: {@code lost}, by id, would be had no more, and {@code addons} that many of each mod's recipes
     * stopped; {@code confirmed} saves the change.
     */
    public PartsLossScreen(Screen parent, List<String> lost, Map<String, Integer> addons, Runnable confirmed) {
        super(Component.translatable("nookworks.world_features.loss.title"));
        this.parent = parent;
        this.lost = lost.stream()
                .filter(id -> BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)) != Items.AIR)
                .map(id -> new Thing(id, itemsReady() ? stack(id).getHoverName()
                        : Component.translatable(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)).getDescriptionId())))
                .sorted(Comparator.comparing(thing -> thing.name().getString()))
                .toList();
        this.notd = NookOfTheDeadWarning.present() && lost.contains(NookOfTheDeadWarning.MIRROR);
        this.addons = addons;
        this.confirmed = confirmed;
    }

    @Override
    protected void init() {
        this.clearWidgets();
        this.lines.clear();
        this.said.clear();
        int wide = Math.min(this.width - 2 * PAD, WIDE);
        this.high = this.height - SettingsLook.TOP - PAD;
        this.left = (this.width - wide) / 2;
        this.top = SettingsLook.TOP;
        int y = this.top + 9;
        if (!this.addons.isEmpty()) {
            y = this.say(Component.translatable("nookworks.world_features.loss.addons"), SettingsLook.TEXT, y, wide);
            for (Map.Entry<String, Integer> addon : this.addons.entrySet()) {
                y = this.say(Component.translatable("nookworks.world_features.loss.addon", AddonImpact.name(addon.getKey()), addon.getValue()),
                        SettingsLook.TITLE, y, wide);
            }
            y += 3;
        }
        if (!this.lost.isEmpty()) {
            y = this.say(Component.translatable("nookworks.world_features.loss.message", this.lost.size()), SettingsLook.TEXT, y, wide);
        }
        if (this.notd) {
            y = this.say(Component.translatable("nookworks.world_features.loss.notd"), SettingsLook.TITLE, y + 2, wide);
        }
        int foot = this.top + this.high - 6 - 16;
        this.frame(this.left, wide, Math.min(y + 4, foot - 4 - 40), foot - 4, 0);
        int w = (this.listW - 8) / 2;
        for (int i = 0; i < this.lost.size(); i++) {
            Thing thing = this.lost.get(i);
            this.lines.add(new Line(null, thing.name(), thing.id(), false, null, null, this.listX + i % 2 * (w + 8), w, i / 2 * ROW, ROW));
        }
        this.linesDone();
        int half = (wide - 12 - 4) / 2;
        this.addRenderableWidget(new SettingsLook.Key(this.left + 6, foot, half, 16,
                Component.translatable("nookworks.world_features.loss.confirm"), this.confirmed));
        this.addRenderableWidget(new SettingsLook.Key(this.left + 6 + half + 4, foot, half, 16,
                Component.translatable("nookworks.world_features.loss.back"), this::onClose));
    }

    private int say(Component words, int colour, int y, int wide) {
        for (FormattedCharSequence line : SettingsLook.wrap(this.font, words, wide - 20)) {
            this.said.add(new Said(line, colour, y));
            y += 10;
        }
        return y;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        SettingsLook.wall(g, this.font, this.width, this.height, this.title, 8, -1);
        SettingsLook.panel(g, this.left, this.top, this.rightW, this.high, false);
        this.bays(g);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractRenderState(g, mouseX, mouseY, a);
        for (Said line : this.said) {
            g.text(this.font, line.words(), this.left + 10, line.y(), line.colour(), false);
        }
        this.drawList(g, mouseX, mouseY, a);
    }

    /** Back to the parts list, the change not saved. */
    @Override
    public void onClose() {
        this.minecraft.setScreen(this.parent);
    }

    /** An item that would be lost, and its name. */
    private record Thing(String id, Component name) {}
}

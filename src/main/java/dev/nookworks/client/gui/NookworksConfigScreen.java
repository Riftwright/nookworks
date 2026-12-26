package dev.nookworks.client.gui;

import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.NookworksConfig;
import dev.nookworks.NookworksNetwork;
import dev.nookworks.NookworksStartupConfig;
import dev.nookworks.client.SettingsGroups;
import dev.nookworks.client.Squint;
import dev.nookworks.client.gui.settings.SettingsLook;
import dev.nookworks.client.gui.settings.SettingsScreen;
import dev.nookworks.client.settings.SettingsModel.Entry;
import dev.nookworks.client.settings.SettingsModel.Header;
import dev.nookworks.client.settings.SettingsModel.Opt;
import dev.nookworks.client.settings.SettingsModel.Scope;
import dev.nookworks.compat.jei.CjkLines;
import dev.nookworks.feature.AddonImpact;
import dev.nookworks.feature.Features;
import dev.nookworks.feature.PartsChange;
import dev.nookworks.feature.WorldFeatures;
import dev.nookworks.ifworld.NookOfTheDeadWarning;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Mods > Nookworks > Config: the player's own settings and the start-up ones on one screen of its own (the user,
 * 2026-11-22: 「設定項目は、確かにもう少し作り込めるよね。説明だけではなく、アイコンや写真なども場合によっては入れていいかも」; its look
 * and workings the series' {@link SettingsScreen} since 2026-12-14). A world's own settings are on its screen, This World's
 * Settings ({@link WorldSettingsScreen}; the user, 2026-12-17), opened by the key over Done - asked of the server, which
 * says what this player may change. What is Nookworks' alone is here: what a part switched off takes with it is asked
 * first, and the pictures some explanations have.
 */
public final class NookworksConfigScreen extends SettingsScreen {
    private static final int TEXT = 0xFFFFFFFF;

    public NookworksConfigScreen(ModContainer mod, @Nullable Screen parent) {
        super(mod, parent, Component.translatable("nookworks.configuration.title"), "nookworks.settings.", SettingsGroups.modGroups());
    }

    /** The squint's heading says the key it is on now. */
    @Override
    protected Component words(Header header) {
        return header.key().endsWith(".squint") ? Component.translatable(header.key(), Squint.KEY.getTranslatedKeyMessage())
                : super.words(header);
    }

    @Override
    protected boolean restartNeeded() {
        return NookworksStartupConfig.restartNeeded(); // not for one switched and switched back
    }

    /** Room over Done for the key to this world's own screen. */
    @Override
    protected int aboveFoot() {
        return 20;
    }

    @Override
    protected void addAboveFoot(int x, int y, int w) {
        Component why = this.worldShut();
        SettingsLook.Key world = new SettingsLook.Key(x, y, w, 16, Component.translatable("nookworks.settings.world"),
                () -> ClientPacketDistributor.sendToServer(new NookworksNetwork.AskWorldParts()));
        world.active = why == null;
        world.setTooltip(MachineStyle.hover(why != null ? why : Component.translatable("nookworks.world_settings.title")));
        this.addRenderableWidget(world);
    }

    /** Why this world's screen cannot be opened now (out of a world: a new one's are set on the Create World screen), or null. */
    private @Nullable Component worldShut() {
        if (this.minecraft.getConnection() != null && this.minecraft.getConnection().hasChannel(NookworksNetwork.AskWorldParts.TYPE)) {
            return null;
        }
        return Component.translatable("nookworks.settings.world.shut");
    }

    /** NeoForge's own list would change a locked world's settings: shut while it is (a single player's world, kept in this game). */
    @Override
    protected @Nullable Component allShut() {
        return this.minecraft.hasSingleplayerServer() && WorldFeatures.locked() ? Component.translatable("nookworks.world_settings.locked") : null;
    }

    /** A part's start-up switch says what the part is, as the world's own choice of parts does. */
    @Override
    protected Component explanation(Entry entry) {
        return entry instanceof Opt opt && opt.key().startsWith(SettingsGroups.PART_KEY)
                ? SettingsGroups.partNote(opt.key().substring(SettingsGroups.PART_KEY.length())) : super.explanation(entry);
    }

    /** A part on for every world, and off in the one being played by its own choice: the list said no more than "on" of it. */
    @Override
    protected @Nullable Component aside(Opt opt) {
        if (this.minecraft.level == null) {
            return null;
        }
        String part = partOf(opt);
        if (part == null) {
            return SettingsGroups.featureOff(opt, NookworksConfigScreen::onHere); // how something works that this world has not
        }
        return startupOn(part) && !Features.switchedOn(part) ? Component.translatable("nookworks.settings.world_parts.off_here") : null;
    }

    /** Whether the world being played has feature {@code id}, a part or a switch, on. */
    private static boolean onHere(String id) {
        Features.Switch s = Features.SWITCHES.get(id);
        if (s != null) {
            return !NookworksConfig.SPEC.isLoaded() || NookworksConfig.bool(s.setting()).get();
        }
        String setting = Features.PART_SETTINGS.get(id);
        List<Identifier> things = Features.PARTS.getOrDefault(id, List.of());
        return Features.enabled(id) && (setting == null || !NookworksConfig.SPEC.isLoaded() || NookworksConfig.bool(setting).get())
                && (things.isEmpty() || things.stream().anyMatch(thing -> Features.available(thing.toString())));
    }

    /** A part is found by the names of its things. */
    @Override
    protected String alsoFound(Entry entry) {
        String part = entry instanceof Opt opt ? partOf(opt) : null;
        return part == null ? "" : SettingsGroups.thingNames(part);
    }

    /**
     * An on/off setting changed. A part's start-up switch turned off is asked first, as the world's parts list asks
     * (the user, 2026-12-04, through the add-on's session: 「tecが入っている環境で、ヴェラリウムを無効にすると
     * 『NookTechnologyの一部の機械が作成できなくなります』といったアラートが出るようにしてほしい」 - this screen set it with no word):
     * with Nook of the Dead installed, the If; then what it takes besides its own items - other parts' items nothing
     * reaches any more, other mods' recipes it stops (nookTechnology's Heavy Hammer and Weighted Core with Velarium off)
     * - on {@link PartsLossScreen}. Switched off from there, or left on: coming back builds the rows again from the
     * settings as they are.
     */
    @Override
    protected void switchTo(Opt opt, boolean on) {
        String part = on ? null : partOf(opt);
        if (part == null) {
            this.set(opt, on);
            return;
        }
        PartsChange.Loss loss = PartsChange.switchingOff(part, NookworksConfigScreen::startupOn, NookworksStartupConfig.keptItems(),
                AddonImpact.gates());
        Runnable off = () -> {
            this.set(opt, false);
            this.minecraft.gui.setScreen(this);
        };
        Runnable shown = loss.none() ? off : () -> this.minecraft.gui.setScreen(new PartsLossScreen(this, loss.items(), loss.addons(), off));
        if (part.equals(NookOfTheDeadWarning.PART) && NookOfTheDeadWarning.present()) {
            this.minecraft.gui.setScreen(new ConfirmScreen(yes -> {
                if (yes) {
                    shown.run();
                } else {
                    this.minecraft.gui.setScreen(this);
                }
            }, Component.translatable("nookworks.world_features.notd.title"), asked(this.font, this.width, "nookworks.world_features.notd.message")));
        } else if (loss.none()) {
            this.set(opt, false);
        } else {
            shown.run();
        }
    }

    /**
     * The question {@code key} for the game's yes/no screen, {@code width} wide. That screen breaks Japanese and Chinese
     * between any two characters (a line of the lock's question began with its full stop, 2026-12-22): broken here first.
     */
    static Component asked(net.minecraft.client.gui.Font font, int width, String key) {
        Component question = Component.translatable(key);
        String text = question.getString();
        return CjkLines.needed(text) ? Component.literal(CjkLines.wrap(text, width - 50, font::width)) : question;
    }

    /** The part {@code opt} is the start-up switch of, or null. */
    private static @Nullable String partOf(Opt opt) {
        if (opt.scope() != Scope.STARTUP) {
            return null;
        }
        for (String part : Features.PARTS.keySet()) {
            if (NookworksStartupConfig.feature(part) == opt.value()) {
                return part;
            }
        }
        return null;
    }

    /** A part's start-up switch as this screen has it (changed here and not yet written, too). */
    private static boolean startupOn(String part) {
        ModConfigSpec.BooleanValue value = NookworksStartupConfig.feature(part);
        return value == null || (NookworksStartupConfig.SPEC.isLoaded() ? value.getRaw() : value.getDefault());
    }

    // ---- the pictures

    /** The size the pictures drawn on the spot are laid out at, scaled to the room they get. */
    private static final int LIVE_W = 192;
    private static final int LIVE_H = 108;

    /**
     * The setting's picture ({@link SettingsGroups#PICTURES}), 16:9: a shot from the game (textures/gui/settings/NAME.png)
     * or, for what has words in it, drawn here by the game itself so its words are in the player's language.
     */
    @Override
    protected int picture(GuiGraphicsExtractor g, Opt opt, int px, int py, int ph) {
        return drawPicture(g, this.font, opt, px, py, ph);
    }

    /** {@link #picture}, for this world's screen too: how wide it came out, 0 for none. */
    static int drawPicture(GuiGraphicsExtractor g, Font font, Opt opt, int px, int py, int ph) {
        String name = SettingsGroups.PICTURES.get(opt.key());
        if (name == null) {
            return 0;
        }
        int pw = ph * 16 / 9;
        if (name.startsWith("@")) {
            g.fill(px, py, px + pw, py + ph, 0xFF202226);
            g.enableScissor(px, py, px + pw, py + ph);
            g.pose().pushMatrix();
            g.pose().translate(px, py);
            g.pose().scale(pw / (float) LIVE_W, ph / (float) LIVE_H);
            switch (name) {
                case "@chest_sort" -> liveChestSort(g, font);
                case "@world_menu" -> liveWorldMenu(g, font);
                default -> { }
            }
            g.pose().popMatrix();
            g.disableScissor();
        } else {
            Identifier id = Nookworks.id("textures/gui/settings/" + name + ".png");
            if (Minecraft.getInstance().getResourceManager().getResource(id).isEmpty()) {
                return 0;
            }
            g.blit(id, px, py, px + pw, py + ph, 0.0F, 1.0F, 0.0F, 1.0F);
        }
        g.outline(px - 1, py - 1, pw + 2, ph + 2, 0x60FFFFFF);
        return pw;
    }

    private static final Identifier BUTTON = Identifier.withDefaultNamespace("widget/button");
    private static final Identifier BUTTON_OFF = Identifier.withDefaultNamespace("widget/button_disabled");
    private static final Identifier ORDER_ICONS = Nookworks.id("textures/gui/sort_orders.png");
    private static final int POINT = 0xFFFFD24A;

    /** A vanilla button's face with its words, as the game draws one. */
    private static void button(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, Component text, boolean active) {
        g.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, active ? BUTTON : BUTTON_OFF, x, y, w, h);
        g.centeredText(font, text, x + w / 2, y + (h - 8) / 2, active ? TEXT : 0xFFA0A0A0);
    }

    /** A chest's screen, its top rows: the order, direction and Sort buttons at its top right, pointed out. */
    private static void liveChestSort(GuiGraphicsExtractor g, Font font) {
        int x = 8;
        int y = 10;
        int w = 176;
        GuiDraw.panel(g, x, y, w, 120);
        g.text(font, Component.translatable("container.chest"), x + 8, y + 6, 0xFF404040, false);
        ItemStack[] things = !itemsReady() ? new ItemStack[0] : new ItemStack[] {new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.OAK_LOG, 12), new ItemStack(Items.COAL, 30),
                new ItemStack(Items.IRON_INGOT, 7), new ItemStack(Items.WHEAT_SEEDS, 20), new ItemStack(Items.COBBLESTONE, 33),
                new ItemStack(Items.BREAD, 5), new ItemStack(Items.OAK_LOG, 40), new ItemStack(Items.TORCH, 16)};
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 9; col++) {
                int sx = x + 7 + col * 18;
                int sy = y + 17 + row * 18;
                GuiDraw.slot(g, sx, sy);
                int i = row * 9 + col;
                if ((i * 7) % 5 < 2 && i / 2 < things.length) {
                    ItemStack stack = things[(i * 3) % things.length];
                    g.fakeItem(stack, sx + 1, sy + 1);
                    g.itemDecorations(font, stack, sx + 1, sy + 1);
                }
            }
        }
        Component sort = Component.translatable("gui.nookworks.storage.sort");
        int sw = font.width(sort) + 10;
        int sx = x + w - 7 - sw;
        int by = y + 3;
        button(g, font, sx, by, sw, 13, sort, true);
        int turnX = sx - SortDirectionButton.WIDTH - 2;
        g.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, BUTTON, turnX, by, SortDirectionButton.WIDTH, 13);
        g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, SortDirectionButton.ICONS, turnX + 3, by + 3, 0, 0, 8, 8, 16, 8);
        int orderX = turnX - 13 - 2;
        g.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, BUTTON, orderX, by, 13, 13);
        g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, ORDER_ICONS, orderX + 3, by + 3, 0, 0, 8, 8, 32, 8);
        // the three pointed out
        g.outline(orderX - 2, by - 2, sx + sw - orderX + 4, 17, POINT);
        g.outline(orderX - 3, by - 3, sx + sw - orderX + 6, 19, POINT);
    }

    /** The Create World screen's More tab: vanilla's buttons there, and Nookworks Parts under them, pointed out. */
    private static void liveWorldMenu(GuiGraphicsExtractor g, Font font) {
        g.centeredText(font, Component.translatable("createWorld.tab.more.title").withStyle(ChatFormatting.UNDERLINE), LIVE_W / 2, 5, TEXT);
        int bw = 150;
        int bx = (LIVE_W - bw) / 2;
        button(g, font, bx, 17, bw, 20, Component.translatable("selectWorld.gameRules"), false);
        button(g, font, bx, 39, bw, 20, Component.translatable("selectWorld.experiments"), false);
        button(g, font, bx, 61, bw, 20, Component.translatable("selectWorld.dataPacks"), false);
        button(g, font, bx, 85, bw, 20, Component.translatable("nookworks.world_features.button"), true);
        g.outline(bx - 2, 83, bw + 4, 24, POINT);
        g.outline(bx - 3, 82, bw + 6, 26, POINT);
    }
}

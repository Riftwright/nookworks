package dev.nookworks.client.gui;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Decimals;
import dev.nookworks.NookworksConfig;
import dev.nookworks.client.gui.tab.ScreenTabs;
import dev.nookworks.client.gui.tab.TabbedScreen;
import dev.nookworks.machine.Electrolysis;
import dev.nookworks.machine.ElectrolyticCellBlockEntity;
import dev.nookworks.machine.GuiTank;
import dev.nookworks.machine.MachineLayout;
import dev.nookworks.machine.MachineMenu;
import dev.nookworks.machine.MachineStatus;
import dev.nookworks.machine.MachineTuning;
import dev.nookworks.menu.tab.TabSlot;
import dev.nookworks.mercury.RetortBlockEntity;
import dev.nookworks.mercury.StirringTankBlockEntity;
import dev.nookworks.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.input.MouseButtonEvent;

/**
 * The screen of every FE machine, drawn from its {@link MachineLayout}: a recessed bay holding power down the left, the
 * work in the middle (an arrow from inputs to outputs, a flame, a beam) and the machine's tanks on the right, each gauge
 * headed by an icon for what it measures; under the bay a status display saying what the machine is doing - or why it
 * is not. Empty slots that take one particular thing show it, faded. On its right edge, the tabs (the user's design,
 * 2026-11-08; {@link ScreenTabs}): Settings with the redstone mode, the Liquid tab where a machine has tanks, the Add-on
 * tab where an add-on put something.
 */
public class MachineScreen extends AbstractContainerScreen<MachineMenu> implements TabbedScreen {
    private static final int ENERGY_X = 8;
    /** Icons stand in the top of the bay; gauges run from under them to its bottom. */
    private static final int ICON_Y = MachineLayout.BAY_TOP + 3;
    private static final int GAUGE_Y = ICON_Y + 10;
    private static final int GAUGE_H = MachineLayout.BAY_BOTTOM - 3 - GAUGE_Y;
    private static final int TANK_W = 14;
    private static final int DISPLAY_X = 7;
    private static final int DISPLAY_H = 12;

    /** Where the screen's left edge is: REI asks where on it the arrow is that opens the machine's recipe pages. */
    public int left() {
        return this.leftPos;
    }

    /** Where the screen's top edge is. */
    public int top() {
        return this.topPos;
    }

    /**
     * A tank an add-on gives a machine, drawn in the bay's row after the machine's own ({@link MachineLayout#addTanks})
     * as they are: its icon, the flow mark, the glass gauge in its liquid's colour, and on hover the same lines. What
     * it holds comes by the add-on's own sync.
     */
    public interface AddOnGauge {
        /** Its icon over the gauge, faded while empty, as the machine's own ({@code MachineStyle.icon}). */
        void icon(GuiGraphicsExtractor g, int x, int y, boolean empty);

        /** What it holds, for the tooltip's first line. */
        Component name();

        int amount(MachineMenu menu);

        int capacity(MachineMenu menu);

        /** The liquid's colour in the gauge, and its lighter shade along the top ({@code MachineStyle.colour}, {@code lit}). */
        int colour();

        int lit();

        /** A line of its own under the tooltip's, or null. */
        default @Nullable Component hint() {
            return null;
        }

        /**
         * Whether it is filled and emptied in the machine's Liquids tab, as the machine's own tanks are: the tooltip says
         * so unless the add-on's tank is not (r23 self-review: it said so of every add-on's tank).
         */
        default boolean inLiquidsTab() {
            return true;
        }
    }

    private static final Map<MachineLayout, List<AddOnGauge>> ADD_ON_GAUGES = new EnumMap<>(MachineLayout.class);

    /**
     * How an add-on's tanks on {@code layout} are drawn, in the order {@link MachineLayout#addTanks} gave their flows;
     * called once on the client as the add-on sets up.
     */
    public static void addGauges(MachineLayout layout, List<AddOnGauge> gauges) {
        // after another add-on's, as their tanks were given (a second call took the first's place)
        List<AddOnGauge> all = new java.util.ArrayList<>(ADD_ON_GAUGES.getOrDefault(layout, List.of()));
        all.addAll(gauges);
        if (all.size() > layout.addOnTanks().size()) {
            throw new IllegalArgumentException(layout + " has room for " + layout.addOnTanks().size() + " add-on tanks, not " + all.size());
        }
        ADD_ON_GAUGES.put(layout, List.copyOf(all));
    }

    private static @Nullable AddOnGauge addOnGauge(MachineLayout layout, int i) {
        List<AddOnGauge> gauges = ADD_ON_GAUGES.getOrDefault(layout, List.of());
        return i < gauges.size() ? gauges.get(i) : null;
    }

    /** Set while drawing when the status or the title had to be cut short: its tooltip shows the whole. */
    private boolean statusCut;
    private boolean titleCut;
    private ScreenTabs tabs;

    public MachineScreen(MachineMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, MachineLayout.WIDTH, MachineLayout.HEIGHT);
        this.inventoryLabelY = MachineLayout.INVENTORY_Y - 11;
        this.titleLabelX = 8;
        this.titleLabelY = 6;
    }

    @Override
    protected void init() {
        super.init();
        this.tabs = new ScreenTabs(this, this.menu.tabs());
        // the redstone mode lives in the Settings tab (the user's design, 2026-11-08), its mode named beside it
        this.tabs.addSetting(this.addRenderableWidget(new RedstoneButton(0, 0, this.menu::redstoneMode,
                () -> this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, MachineMenu.BUTTON_REDSTONE))),
                () -> Component.translatable(this.menu.redstoneMode().translationKey()));
        if (this.layout() == MachineLayout.STONE_MAKER) {
            // cobblestone or stone, shown as the block it makes (the user, 2026-11-14). With blue ice in it is basalt that is
            // made, so basalt is shown and the choice waits for water (the user, the same day: 「玄武岩作ってるのに、
            // 「作るもの：丸石」って表示されてるの、なんか変な感じするな」, and of the ways offered, the one showing what it makes)
            this.tabs.addSetting(this.addRenderableWidget(new ItemChoiceButton(0, 0, Component.translatable("gui.nookworks.stone_maker.makes.title"),
                    // the button says what it makes; only why it takes no click now needs words
                    this::stoneMakerChoice, () -> this.stoneMakerIced()
                            ? List.of(Component.translatable("gui.nookworks.stone_maker.makes.water")) : List.of(),
                    () -> this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, MachineMenu.BUTTON_OPTION),
                    () -> !this.stoneMakerIced())),
                    () -> Component.translatable("gui.nookworks.stone_maker.makes", this.stoneMakerChoice().getHoverName()));
        }
        this.tabs.liquidChoices(new ScreenTabs.LiquidChoices() {
            @Override
            public void icon(GuiGraphicsExtractor g, int tank, int x, int y) {
                MachineStyle.icon(g, MachineScreen.icon(MachineScreen.this.menu.tankKind(tank)), x, y, false);
            }

            @Override
            public Component name(int tank) {
                return Component.translatable(MachineScreen.this.menu.tankKind(tank).translationKey());
            }

            @Override
            public ItemStack drawHint() {
                return MachineHints.emptyContainer();
            }

            @Override
            public ItemStack pourHint() {
                return MachineHints.filledContainer(MachineScreen.this.menu);
            }
        });
        this.leftPos -= this.tabs.fit(this.children()); // an open tab kept inside a small window
    }

    /** Slots drawn as ours: an empty one that takes one particular thing shows it, faded ({@link #drawSlot}). */
    @Override
    protected void updateSlotWidgets() {
        this.setSlotWidgets(DrawnSlot.all(this, this::drawSlot));
    }

    @Override
    public ScreenTabs tabs() {
        return this.tabs;
    }

    /** Where the title has to stop: the panel's edge, the top bar holding nothing else since the tabs came (1.5). */
    private int titleEnd() {
        return this.imageWidth - 4;
    }

    /** A click on a tab is no click outside the screen: it throws nothing. */
    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY) {
        return super.hasClickedOutside(mouseX, mouseY) && !this.tabs.inside(mouseX, mouseY);
    }

    /** A widget before the slots lying round it ({@link DrawnSlot#widgetFirst}). */
    @Override
    public Optional<GuiEventListener> getChildAt(double x, double y) {
        return DrawnSlot.widgetFirst(this.children(), x, y);
    }

    /** Where the Laser's beam ends: the screen's edge, or short of a tank (its hover area as long as it is drawn). */
    private int beamEnd(MachineLayout layout) {
        return layout.tanks().isEmpty() ? this.imageWidth - 10 : layout.tanks().get(0).x() - 4;
    }

    private MachineLayout layout() {
        return this.menu.layout();
    }

    // ---- drawing ----

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        this.leftPos -= this.tabs.fit(this.children()); // first: all that follows is drawn from the left edge
        super.extractBackground(g);
        int x = this.leftPos;
        int y = this.topPos;
        MachineLayout layout = this.layout();
        this.tabs.extractBackground(g, mouseX, mouseY); // under the panel, which covers their inner edge
        MachineStyle.panel(g, x, y, this.imageWidth, this.imageHeight);
        MachineStyle.bay(g, x + 5, y + MachineLayout.BAY_TOP, this.imageWidth - 10, MachineLayout.BAY_BOTTOM - MachineLayout.BAY_TOP);
        MachineStyle.display(g, x + DISPLAY_X, y + MachineLayout.STATUS_Y, this.imageWidth - 2 * DISPLAY_X, DISPLAY_H,
                this.menu.status().tone());
        for (int i = 0; i < this.menu.slots.size(); i++) {
            Slot slot = this.menu.slots.get(i);
            if (slot instanceof TabSlot) {
                continue; // the tabs frame their own
            }
            if (i < layout.slotCount() && layout.spots().get(i).fitting()) {
                MachineStyle.fittingSlot(g, x + slot.x - 1, y + slot.y - 1, slot.hasItem());
            } else {
                MachineStyle.slot(g, x + slot.x - 1, y + slot.y - 1);
            }
        }
        if (this.menu.energyCapacity() > 0) {
            MachineStyle.icon(g, MachineStyle.Icon.ENERGY, x + ENERGY_X + 1, y + ICON_Y, this.menu.energy() <= 0);
            MachineStyle.energy(g, x + ENERGY_X, y + GAUGE_Y, GAUGE_H, this.menu.energy(), this.menu.energyCapacity(),
                    this.energyTone());
        }
        int gx = x + layout.gaugeX();
        int gy = y + layout.gaugeY();
        float done = this.menu.progressMax() > 0 ? Math.min(1.0F, (float) this.menu.progress() / this.menu.progressMax()) : 0.0F;
        int beamEnd = this.beamEnd(layout);
        switch (layout.gauge()) {
            // still while a Distiller works its tank's wood vinegar, a liquid into liquids (its extra says so)
            case ARROW -> {
                if (layout.arrowDown()) {
                    MachineStyle.arrowDown(g, gx, gy, done);
                } else {
                    MachineStyle.arrow(g, gx, gy, layout == MachineLayout.DISTILLER && this.menu.extra() == 1 ? 0.0F : done);
                }
                if (layout.meets()) {
                    MachineStyle.arrowLeft(g, x + MachineLayout.WIDTH - layout.gaugeX() - MachineStyle.ARROW_W, gy, done);
                }
            }
            case FLAME -> MachineStyle.flame(g, gx, gy, done);
            case BEAM -> MachineStyle.beam(g, gx, gy, beamEnd - layout.gaugeX(), done, this.menu.status() == MachineStatus.RUNNING);
            case NONE -> {}
        }
        for (int i = 0; i < layout.tanks().size(); i++) {
            MachineLayout.TankSpot spot = layout.tanks().get(i);
            GuiTank.Kind kind = this.menu.tankKind(i);
            int amount = this.menu.tankAmount(i);
            MachineStyle.icon(g, icon(kind), x + spot.x() + 1, y + ICON_Y, amount <= 0);
            MachineStyle.flowMark(g, x + spot.x() + 10, y + ICON_Y + 1, spot.flow());
            MachineStyle.tank(g, x + spot.x(), y + GAUGE_Y, GAUGE_H, amount, this.menu.tankCapacity(i), MachineStyle.colour(kind),
                    MachineStyle.lit(kind));
        }
        for (int i = 0; i < layout.addOnTanks().size(); i++) {
            AddOnGauge gauge = addOnGauge(layout, i);
            if (gauge == null) {
                continue;
            }
            MachineLayout.TankSpot spot = layout.addOnTanks().get(i);
            int amount = gauge.amount(this.menu);
            gauge.icon(g, x + spot.x() + 1, y + ICON_Y, amount <= 0);
            MachineStyle.flowMark(g, x + spot.x() + 10, y + ICON_Y + 1, spot.flow());
            MachineStyle.tank(g, x + spot.x(), y + GAUGE_Y, GAUGE_H, amount, gauge.capacity(this.menu), gauge.colour(), gauge.lit());
        }
        if (layout.belowX() >= 0) {
            MachineStyle.below(g, x + layout.belowX(), y + layout.belowY());
        }
        this.markCause(g, x, y, layout);
    }

    /** Frames the part of the bay a stopped machine's status is about: where to look, before what to read. */
    private void markCause(GuiGraphicsExtractor g, int x, int y, MachineLayout layout) {
        MachineStatus status = this.menu.status();
        switch (status) {
            case NO_POWER -> MachineStyle.mark(g, x + ENERGY_X, y + GAUGE_Y, 10, GAUGE_H, status.tone());
            case LOW_WATER -> this.markTank(g, x, y, layout, GuiTank.Kind.WATER);
            case LOW_OIL -> this.markTank(g, x, y, layout, GuiTank.Kind.VEGETABLE_OIL);
            case LOW_METHANOL -> this.markTank(g, x, y, layout, GuiTank.Kind.METHANOL);
            case NO_MERCURY, MERCURY_FULL -> this.markTank(g, x, y, layout, GuiTank.Kind.MERCURY);
            case TANK_FULL -> {
                // what it makes has nowhere to go: the fullest of the tanks that empty into the pipes
                int fullest = -1;
                float most = 0.0F;
                for (int i = 0; i < layout.tanks().size(); i++) {
                    MachineLayout.Flow flow = layout.tanks().get(i).flow();
                    float full = (float) this.menu.tankAmount(i) / Math.max(1, this.menu.tankCapacity(i));
                    if ((flow == MachineLayout.Flow.OUT || flow == MachineLayout.Flow.UP) && full > most) {
                        fullest = i;
                        most = full;
                    }
                }
                if (fullest >= 0) {
                    MachineStyle.mark(g, x + layout.tanks().get(fullest).x(), y + GAUGE_Y, TANK_W, GAUGE_H, status.tone());
                }
            }
            case OUTPUT_BLOCKED, NO_REAGENT -> {
                boolean outputs = status == MachineStatus.OUTPUT_BLOCKED;
                for (int i = 0; i < layout.slotCount(); i++) {
                    MachineLayout.Spot spot = layout.spots().get(i);
                    Slot slot = this.menu.slots.get(i);
                    if (spot.output() == outputs && !spot.fitting() && slot.hasItem() == outputs) {
                        MachineStyle.mark(g, x + slot.x - 1, y + slot.y - 1, 18, 18, status.tone());
                    }
                }
            }
            default -> {}
        }
    }

    private void markTank(GuiGraphicsExtractor g, int x, int y, MachineLayout layout, GuiTank.Kind kind) {
        for (int i = 0; i < layout.tanks().size(); i++) {
            if (this.menu.tankKind(i) == kind) {
                MachineStyle.mark(g, x + layout.tanks().get(i).x(), y + GAUGE_Y, TANK_W, GAUGE_H, this.menu.status().tone());
            }
        }
    }

    private static MachineStyle.Icon icon(GuiTank.Kind kind) {
        return switch (kind) {
            case MERCURY -> MachineStyle.Icon.MERCURY;
            case WATER -> MachineStyle.Icon.WATER;
            case VEGETABLE_OIL -> MachineStyle.Icon.VEGETABLE_OIL;
            case BIODIESEL -> MachineStyle.Icon.BIODIESEL;
            case LIQUID_FUEL -> MachineStyle.Icon.LIQUID_FUEL;
            case EXPERIENCE -> MachineStyle.Icon.EXPERIENCE;
            case NETHER_AIR -> MachineStyle.Icon.NETHER_AIR;
            case METHANOL -> MachineStyle.Icon.METHANOL;
            case WOOD_VINEGAR -> MachineStyle.Icon.WOOD_VINEGAR;
        };
    }

    /** Empty slots that take one thing show that thing, faded: the Sifter's mesh, the Stirring Tank's caustic soda. */
    private void drawSlot(GuiGraphicsExtractor g, DrawnSlot drawn) {
        Slot slot = drawn.slot();
        if (slot instanceof TabSlot && !slot.hasItem()) {
            ItemStack hint = this.tabs.hint(slot);
            if (hint.isEmpty() && this.layout() == MachineLayout.STONE_MAKER && slot.getContainerSlot() == dev.nookworks.machine.StoneMakerBlockEntity.SOUL_SOIL
                    && slot.container != this.minecraft.player.getInventory()) {
                hint = new ItemStack(net.minecraft.world.item.Items.SOUL_SOIL); // the Stone Maker's own slot in its Extra Slots tab
            }
            if (!hint.isEmpty()) {
                MachineStyle.ghost(g, hint, slot.x, slot.y);
                return;
            }
        }
        if (slot.index < this.layout().slotCount() && !slot.hasItem()) {
            ItemStack hint = MachineHints.hint(this.layout(), slot.index, this.menu);
            if (!hint.isEmpty()) {
                MachineStyle.ghost(g, hint, slot.x, slot.y);
                return;
            }
        }
        drawn.drawItem(g);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g) {
        int titleRoom = this.titleEnd() - 4 - this.titleLabelX;
        this.titleCut = MachineStyle.fitText(g, this.font, this.title, this.titleLabelX, this.titleLabelY, titleRoom, MachineStyle.TITLE, true);
        g.text(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, MachineStyle.DIM, false);
        if (this.layout().gauge() == MachineLayout.Gauge.BEAM) {
            // the beam's reach written under it, not only on hover: the Laser's bay read as empty (r21, 2026-11-06)
            g.text(this.font, Component.translatable("gui.nookworks.machine.beam", this.menu.progress(), this.menu.progressMax()),
                    this.layout().gaugeX(), this.layout().gaugeY() + 10, MachineStyle.DIM, false);
        }
        MachineStatus status = this.menu.status();
        int room = this.imageWidth - 2 * DISPLAY_X - 14;
        if (this.statusDetail() != null) {
            MachineStyle.more(g, this.font, DISPLAY_X, MachineLayout.STATUS_Y, this.imageWidth - 2 * DISPLAY_X);
            room -= MachineStyle.MORE_W;
        }
        this.statusCut = MachineStyle.fitText(g, this.font, this.statusLine(), DISPLAY_X + 11, MachineLayout.STATUS_Y + 2, room,
                MachineStyle.toneColour(status.tone()), false);
    }

    private Component statusLine() {
        MachineStatus status = this.menu.status();
        if (this.layout() == MachineLayout.BARTER_TERMINAL && (status == MachineStatus.RUNNING || status == MachineStatus.IDLE
                || status == MachineStatus.CROWDED)) {
            // how many piglins the room holds, of how many it takes
            int piglins = this.menu.extra() & 0xFFFF;
            int room = this.menu.extra() >>> 16;
            return Component.translatable("gui.nookworks.machine.status.barter_terminal." + status.name().toLowerCase(Locale.ROOT),
                    piglins, room);
        }
        if (status == MachineStatus.RUNNING && this.layout().gauge() == MachineLayout.Gauge.ARROW && this.menu.progressMax() > 0) {
            return Component.translatable("gui.nookworks.machine.running_percent", MachineTuning.percent(this.menu.progress(), this.menu.progressMax()));
        }
        if (status == MachineStatus.NO_MERCURY && this.layout() == MachineLayout.ELECTROLYTIC_CELL) {
            // How much it wants standing in it; that a run loses only a little of that is told on hovering (statusDetail).
            return Component.translatable("gui.nookworks.machine.status.no_mercury.cell",
                    Math.max(ElectrolyticCellBlockEntity.MERCURY_NEEDED, this.mercuryARun()));
        }
        return Component.translatable(status.translationKey());
    }

    /** On an Electrolytic Cell: what a run of what lies in it uses up of the mercury. */
    private int mercuryARun() {
        var recipe = Electrolysis.of(this.menu.slots.get(0).getItem());
        return recipe == null ? 0 : recipe.mercury();
    }

    /** More about the status than its line has room for, shown when the pointer is on it; null for most. */
    private @Nullable Component statusDetail() {
        if (this.menu.status() == MachineStatus.TOO_MANY_CABLES) {
            return Component.translatable("gui.nookworks.machine.status.too_many_cables.detail",
                    NookworksConfig.ENERGY_CABLE_REACH.getAsInt());
        }
        if (this.menu.status() == MachineStatus.NO_REAGENT) {
            // which reagent, as the cell says how much mercury: "Missing a reagent" alone left it to be worked out
            Component needed = switch (this.layout()) {
                case RETORT -> RetortBlockEntity.missingNames(List.of(this.menu.slots.get(RetortBlockEntity.INPUT).getItem(),
                        this.menu.slots.get(RetortBlockEntity.INPUT + 1).getItem(), this.menu.slots.get(RetortBlockEntity.INPUT + 2).getItem()));
                case STIRRING_TANK -> new ItemStack(ModItems.CAUSTIC_SODA.get()).getHoverName();
                default -> null;
            };
            if (needed != null) {
                return Component.translatable("gui.nookworks.machine.status.no_reagent.detail", needed);
            }
        }
        if (this.menu.status() == MachineStatus.NO_POWER && this.menu.energyRate() > 0) {
            // a broken cable or too few Generators: both read "Not enough power" (one Generator under a mercury line, the
            // play-test of 2026-10-19, looked like a broken cable)
            return Component.translatable("gui.nookworks.machine.status.no_power.detail", this.menu.energyRate());
        }
        if (this.menu.status() == MachineStatus.NO_POWER) {
            return null; // its detail needs the rate, which this machine does not show
        }
        if (this.menu.status() == MachineStatus.INCOMPLETE) {
            // what the tower lacks: "Tower incomplete" alone left a player who built it wrong guessing (play-test, 2026-10-19)
            return Component.translatable("nookworks.machine.distiller.incomplete");
        }
        if (this.menu.status() == MachineStatus.LOW_OIL) {
            // how much a batch takes, as the cell says how much mercury it wants
            return Component.translatable("gui.nookworks.machine.status.low_oil.detail", StirringTankBlockEntity.OIL_PER_BATCH);
        }
        if (this.menu.status() == MachineStatus.NO_MERCURY && this.layout() == MachineLayout.ELECTROLYTIC_CELL) {
            // "not enough mercury" alone read as though a run took the whole 250 mB
            return Component.translatable("gui.nookworks.machine.status.no_mercury.cell.detail", this.mercuryARun());
        }
        if (this.menu.status() == MachineStatus.LOW_METHANOL) {
            return Component.translatable("gui.nookworks.machine.status.low_methanol.detail", StirringTankBlockEntity.METHANOL_PER_BATCH);
        }
        // what more a status has to say: the Barter Terminal's own lines first (its crowded room), then the status's
        String key = this.menu.status().translationKey() + ".detail";
        String own = "gui.nookworks.machine.status." + this.layout().name().toLowerCase(Locale.ROOT) + "."
                + this.menu.status().name().toLowerCase(Locale.ROOT) + ".detail";
        return Language.getInstance().has(own) ? Component.translatable(own)
                : Language.getInstance().has(key) ? Component.translatable(key) : null;
    }

    /** Green while there is power for the work, amber when it is running low, red when it cannot run. */
    private MachineStatus.Tone energyTone() {
        int energy = this.menu.energy();
        int capacity = this.menu.energyCapacity();
        if (this.layout().generates()) {
            return energy > 0 ? MachineStatus.Tone.GOOD : MachineStatus.Tone.WARN;
        }
        if (energy < Math.max(1, this.menu.energyRate())) {
            return MachineStatus.Tone.BAD;
        }
        return energy < capacity / 5 ? MachineStatus.Tone.WARN : MachineStatus.Tone.GOOD;
    }

    // ---- tooltips ----

    /** The screen's own tooltips are set before the slots' (the first one set is the one shown). */
    @Override
    protected void extractSlots(GuiGraphicsExtractor g) {
        this.extractTooltip(g, g.mouseX(), g.mouseY());
        super.extractSlots(g);
    }

    private void extractTooltip(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        List<Component> lines = this.tooltipAt(mouseX, mouseY);
        if (!lines.isEmpty() && this.menu.getCarried().isEmpty()) {
            g.setTooltipForNextFrame(MachineStyle.wrap(this.font, lines), mouseX, mouseY);
            return;
        }
    }

    /**
     * That a tank's pipe goes on top is drawn nowhere, so it is said. Into it or out of it the arrow at the gauge shows, and
     * the Liquids tab stands open to see: a tank's hover said all of that too, four paragraphs of it (until 1.13).
     */
    private static void flowUp(List<Component> lines, MachineLayout.TankSpot spot) {
        if (spot.flow() == MachineLayout.Flow.UP) {
            lines.add(Component.translatable("gui.nookworks.machine.flow.up").withStyle(ChatFormatting.GRAY));
        }
    }

    private List<Component> tooltipAt(int mouseX, int mouseY) {
        List<Component> lines = new ArrayList<>(this.tabs.tooltip(mouseX, mouseY));
        if (!lines.isEmpty()) {
            return lines;
        }
        MachineLayout layout = this.layout();
        String k = "gui.nookworks.machine.";
        if (this.menu.energyCapacity() > 0 && this.isHovering(ENERGY_X, ICON_Y, 10, GAUGE_Y + GAUGE_H - ICON_Y, mouseX, mouseY)) {
            lines.add(Component.translatable(k + "energy", number(this.menu.energy()), number(this.menu.energyCapacity())));
            int rate = this.menu.energyRate();
            if (layout.generates()) {
                lines.add(Component.translatable(k + "makes", number(rate)).withStyle(ChatFormatting.GRAY));
            } else if (layout == MachineLayout.PLANTER) {
                lines.add(Component.translatable(k + "uses_per_plant", number(rate)).withStyle(ChatFormatting.GRAY));
            } else if (rate > 0) {
                lines.add(Component.translatable(k + "uses", number(rate)).withStyle(ChatFormatting.GRAY));
                lines.add(Component.translatable(k + "lasts", number(this.menu.energy() / rate / 20)).withStyle(ChatFormatting.GRAY));
            }
            return lines;
        }
        if (layout.gauge() != MachineLayout.Gauge.NONE && this.overGauge(layout, mouseX, mouseY)) {
            int max = Math.max(1, this.menu.progressMax());
            switch (layout.gauge()) {
                case ARROW -> lines.add(Component.translatable(k + "progress", MachineTuning.percent(this.menu.progress(), max)));
                case FLAME -> lines.add(Component.translatable(k + "burning", number(this.menu.progress() / 20)));
                case BEAM -> lines.add(Component.translatable(k + "beam", this.menu.progress(), this.menu.progressMax()));
                case NONE -> {}
            }
            return lines;
        }
        for (int i = 0; i < layout.tanks().size(); i++) {
            MachineLayout.TankSpot spot = layout.tanks().get(i);
            if (this.isHovering(spot.x(), ICON_Y, TANK_W, GAUGE_Y + GAUGE_H - ICON_Y, mouseX, mouseY)) {
                if (this.menu.tankKind(i) == GuiTank.Kind.NETHER_AIR) {
                    // air is not measured out in buckets: how long it lasts with nothing making more
                    int seconds = this.menu.tankAmount(i) / 20;
                    lines.add(Component.translatable(k + "air", Component.translatable(this.menu.tankKind(i).translationKey()),
                            seconds / 60, String.format(Locale.ROOT, "%02d", seconds % 60)));
                } else {
                    lines.add(Component.translatable(k + "tank", Component.translatable(this.menu.tankKind(i).translationKey()),
                            number(this.menu.tankAmount(i)), number(this.menu.tankCapacity(i))));
                }
                flowUp(lines, spot);
                String hint = "gui.nookworks.machine.hint." + layout.name().toLowerCase(Locale.ROOT) + "." + i;
                if (Language.getInstance().has(hint)) {
                    lines.add(Component.translatable(hint).withStyle(ChatFormatting.GRAY));
                }
                return lines;
            }
        }
        for (int i = 0; i < layout.addOnTanks().size(); i++) {
            AddOnGauge gauge = addOnGauge(layout, i);
            MachineLayout.TankSpot spot = layout.addOnTanks().get(i);
            if (gauge != null && this.isHovering(spot.x(), ICON_Y, TANK_W, GAUGE_Y + GAUGE_H - ICON_Y, mouseX, mouseY)) {
                lines.add(Component.translatable(k + "tank", gauge.name(), number(gauge.amount(this.menu)), number(gauge.capacity(this.menu))));
                flowUp(lines, spot);
                Component hint = gauge.hint();
                if (hint != null) {
                    lines.add(hint.copy().withStyle(ChatFormatting.GRAY));
                }
                return lines;
            }
        }
        if (layout.belowX() >= 0 && this.isHovering(layout.belowX() - 4, layout.belowY() - 2, 15, 9, mouseX, mouseY)) {
            // a machine whose results do not drop out (the Stone Maker keeps its cobblestone) says so in its own line
            String own = k + "below." + layout.name().toLowerCase(Locale.ROOT);
            lines.add(Component.translatable(Language.getInstance().has(own) ? own : k + "below"));
            return lines;
        }
        Component detail = this.statusDetail();
        if ((this.statusCut || detail != null)
                && this.isHovering(DISPLAY_X, MachineLayout.STATUS_Y, this.imageWidth - 2 * DISPLAY_X, DISPLAY_H, mouseX, mouseY)) {
            if (this.statusCut) {
                lines.add(this.statusLine()); // what the display already says in full is not said again
            }
            if (detail != null) {
                lines.add(this.statusCut ? detail.copy().withStyle(ChatFormatting.GRAY) : detail);
            }
            return lines;
        }
        if (this.titleCut && this.isHovering(this.titleLabelX, this.titleLabelY, this.titleEnd() - 4 - this.titleLabelX, 9, mouseX, mouseY)) {
            lines.add(this.title);
            return lines;
        }
        Slot hovered = this.getRawHoveredSlot();
        if (hovered != null && hovered.index < layout.slotCount() && !hovered.hasItem()) {
            ItemStack hint = MachineHints.hint(layout, hovered.index, this.menu);
            if (!hint.isEmpty()) {
                lines.add(Component.translatable(k + "slot_takes", hint.getHoverName()).withStyle(ChatFormatting.GRAY));
            }
        }
        return lines;
    }

    /** The tabs first: a click on one opens it, on the Liquid tab's choices picks the liquid drawn. */
    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return this.tabs.mouseClicked(event) || super.mouseClicked(event, doubleClick);
    }

    /** The release of a press a tab took is the tab's: the tab shut, it may come up outside the screen. */
    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        return this.tabs.mouseReleased(event) || super.mouseReleased(event);
    }

    /** The Stone Maker's choice, as the block: stone or cobblestone. */
    private ItemStack stoneMakerChoice() {
        return new ItemStack(this.stoneMakerIced() ? net.minecraft.world.item.Items.BASALT
                : this.menu.extra() == 1 ? net.minecraft.world.item.Items.STONE : net.minecraft.world.item.Items.COBBLESTONE);
    }

    /** Whether the Stone Maker's left slot holds blue ice: what it makes is basalt then, whatever the choice. */
    private boolean stoneMakerIced() {
        net.minecraft.world.inventory.Slot first = this.menu.getSlot(0);
        for (net.minecraft.world.inventory.Slot slot : this.menu.slots) {
            if (slot.container == first.container && slot.getContainerSlot() == dev.nookworks.machine.StoneMakerBlockEntity.COOLER) {
                return slot.getItem().is(net.minecraft.world.item.Items.BLUE_ICE);
            }
        }
        return false;
    }

    private boolean overGauge(MachineLayout layout, int mouseX, int mouseY) {
        return switch (layout.gauge()) {
            case ARROW -> layout.arrowDown()
                    ? this.isHovering(layout.gaugeX(), layout.gaugeY(), MachineStyle.ARROW_H, MachineStyle.ARROW_DOWN_H, mouseX, mouseY)
                    : this.isHovering(layout.gaugeX(), layout.gaugeY(), MachineStyle.ARROW_W, MachineStyle.ARROW_H, mouseX, mouseY)
                    || layout.meets() && this.isHovering(MachineLayout.WIDTH - layout.gaugeX() - MachineStyle.ARROW_W, layout.gaugeY(),
                            MachineStyle.ARROW_W, MachineStyle.ARROW_H, mouseX, mouseY);
            case FLAME -> this.isHovering(layout.gaugeX(), layout.gaugeY(), 16, 16, mouseX, mouseY);
            case BEAM -> this.isHovering(layout.gaugeX(), layout.gaugeY() - 6, this.beamEnd(layout) - layout.gaugeX(), 14, mouseX, mouseY);
            case NONE -> false;
        };
    }

    private static Component number(int n) {
        return Decimals.grouped(n);
    }
}

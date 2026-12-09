package dev.nookworks.client.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.inventory.SlotGroup;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * A slot a screen of ours draws in itself. Since 26.4 every slot is a widget of its own and a screen's
 * {@code extractSlot} is gone: the screen gives these in its {@code updateSlotWidgets} ({@link #all}) and draws in its
 * {@link Painter} what its {@code extractSlot} drew - with its panel's corner at the origin, as then (a slot's item
 * area at slot.x, slot.y), between the back and the front of the hover highlight, as vanilla draws a slot.
 */
public class DrawnSlot extends SlotWidget {
    /** How a screen draws what is in a slot. */
    public interface Painter {
        /** Draws {@code slot}'s contents: {@link DrawnSlot#drawItem} for vanilla's own, or something in its place. */
        void draw(GuiGraphicsExtractor g, DrawnSlot slot);
    }

    private final Painter painter;
    private final int containerWidth;
    /** What a stack dragged across slots would leave in this one, while it is dragged over; null else. */
    private @Nullable ItemStack dragged;
    /** The count drawn for {@link #dragged}: vanilla's yellow figure where the slot can take no more; null else. */
    private @Nullable String draggedCount;

    public DrawnSlot(Slot slot, Minecraft minecraft, int containerWidth, int leftPos, int topPos, SlotWidget.TooltipProvider tooltips,
            Painter painter) {
        super(slot, minecraft, containerWidth, leftPos, topPos, tooltips);
        this.containerWidth = containerWidth;
        this.painter = painter;
    }

    /** A widget for each of {@code screen}'s slots, drawn by {@code painter}, with vanilla's tooltips. */
    public static List<SlotWidget> all(AbstractContainerScreen<?> screen, Painter painter) {
        return all(screen, SlotWidget.defaultTooltip(Minecraft.getInstance()), painter);
    }

    /** A widget for each of {@code screen}'s slots, drawn by {@code painter}, with {@code tooltips}. */
    public static List<SlotWidget> all(AbstractContainerScreen<?> screen, SlotWidget.TooltipProvider tooltips, Painter painter) {
        List<SlotWidget> out = new ArrayList<>();
        for (Slot slot : screen.getMenu().slots) {
            out.add(new DrawnSlot(slot, Minecraft.getInstance(), screen.getImageWidth(), screen.getLeftPos(), screen.getTopPos(), tooltips,
                    painter));
        }
        return out;
    }

    /**
     * For a screen's {@code getChildAt}: the widget under (x, y) before the slots. Since 26.4 a screen's slots of a
     * kind are one group as wide as they lie, ahead of the screen's widgets, and a click in it that missed its slots
     * went nowhere - not to a button lying among them (an add-on's in a machine's Settings tab, beside the Liquid tab's
     * slots). Widgets come first, as the screen asked them first before 26.4; then the slots.
     */
    public static Optional<GuiEventListener> widgetFirst(List<? extends GuiEventListener> children, double x, double y) {
        for (GuiEventListener child : children) {
            if (!(child instanceof SlotGroup) && child.isMouseOver(x, y)) {
                return Optional.of(child);
            }
        }
        for (GuiEventListener child : children) {
            if (child instanceof SlotGroup && child.isMouseOver(x, y)) {
                return Optional.of(child);
            }
        }
        return Optional.empty();
    }

    /** What a drag across slots would leave in this one while it is dragged over, or null. */
    public @Nullable ItemStack dragged() {
        return this.dragged;
    }

    /** Whether the drag over this slot fills it: vanilla writes its count in yellow then. */
    public boolean draggedFull() {
        return this.draggedCount != null;
    }

    @Override
    public void overrideItemToRender(@Nullable ItemStack stack, @Nullable String count) {
        super.overrideItemToRender(stack, count);
        this.dragged = stack;
        this.draggedCount = count;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
        Slot slot = this.slot();
        if (!slot.isActive()) {
            return;
        }
        this.extractSlotHighlight(g, SLOT_HIGHLIGHT_BACK_SPRITE);
        g.pose().pushMatrix();
        g.pose().translate(this.getX() + 1 - slot.x, this.getY() + 1 - slot.y); // the panel's corner
        this.painter.draw(g, this);
        g.pose().popMatrix();
        this.extractSlotHighlight(g, SLOT_HIGHLIGHT_FRONT_SPRITE);
    }

    /**
     * What is in the slot, drawn as vanilla draws it (from the panel's corner): an empty slot's own icon, or its item and
     * count - a stack dragged over it on the light ground, as what it would hold.
     */
    public void drawItem(GuiGraphicsExtractor g) {
        Slot slot = this.slot();
        ItemStack stack = this.dragged != null ? this.dragged : slot.getItem();
        if (stack.isEmpty()) {
            Identifier icon = slot.getNoItemIcon();
            if (icon != null) {
                g.blitSprite(GuiPipeline.TEXTURED, icon, slot.x, slot.y, 16, 16);
                return;
            }
        }
        if (this.dragged != null) {
            g.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, 0x80FFFFFF);
        }
        int seed = slot.x + slot.y * this.containerWidth;
        if (slot.isFake()) {
            g.fakeItem(stack, slot.x, slot.y, seed);
        } else {
            g.item(stack, slot.x, slot.y, seed);
        }
        g.itemDecorations(this.minecraft.font, stack, slot.x, slot.y, this.draggedCount);
    }
}

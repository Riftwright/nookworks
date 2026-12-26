package dev.nookworks.client.gui;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;

import dev.nookworks.port.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import dev.nookworks.port.gui.KeyEvent;
import dev.nookworks.port.gui.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.Util;
import org.jspecify.annotations.Nullable;


/**
 * A slider over a fixed number of steps, in the machine screens' style: a groove with a notch at each step and a brass
 * knob that is dragged (or clicked to, or moved with the arrow keys) from notch to notch. It shows the server's
 * value, except while it is being dragged, when it shows where the mouse has put it, and a step just sent until the
 * server has it; each new step is sent at once.
 */
public class StepSlider extends dev.nookworks.port.gui.PortWidget {
    private static final int EDGE = 0xFF121418;
    private static final int GROOVE = 0xFF15171B;
    private static final int NOTCH = 0xFF5A616B;
    private static final int FILL = 0xFF7A5F2E;
    private static final int POINTER = 0xFFE2C27A;
    private static final int POINTER_DARK = 0xFFB08A3E;

    private final int steps;
    private final IntSupplier current;
    private final IntConsumer choose;
    private int dragged = -1;
    /**
     * The step last sent, shown until the server's value is it (or a second has gone by, the step refused): the knob fell
     * back to the old value for a moment after a drag, and arrow keys pressed faster than the server answered were lost,
     * each counted from the old value (round two of r21).
     */
    private int sent = -1;
    private long sentAt;
    private @Nullable IntFunction<Component> words;

    public StepSlider(int x, int y, int width, int steps, Component name, IntSupplier current, IntConsumer choose) {
        super(x, y, width, 12, name);
        this.steps = steps;
        this.current = current;
        this.choose = choose;
    }

    /** What each step is called, for the narrator: it reads the name and the value, as it does vanilla's sliders. */
    public StepSlider named(IntFunction<Component> words) {
        this.words = words;
        return this;
    }

    /** The step on show: where it is being dragged to, the step just sent, or the value the server has. */
    public int shown() {
        if (this.dragged >= 0) {
            return this.dragged;
        }
        int server = Math.max(0, Math.min(this.steps - 1, this.current.getAsInt()));
        long since = Util.getMillis() - this.sentAt;
        // a quarter second at least, so the server's answers to steps already left (a drag out and back) go by first
        if (this.sent >= 0 && (this.sent == server && since > 250 || since > 1000)) {
            this.sent = -1;
        }
        return this.sent >= 0 ? this.sent : server;
    }

    private int xOf(int step) {
        return this.getX() + 3 + (int) Math.round((this.width - 7) * (double) step / Math.max(1, this.steps - 1));
    }

    private int stepAt(double mouseX) {
        double t = (mouseX - this.getX() - 3) / (this.width - 7);
        return (int) Math.max(0, Math.min(this.steps - 1, Math.round(t * (this.steps - 1))));
    }

    private void moveTo(int step) {
        if (step != this.shown()) {
            this.choose.accept(step);
            this.sent = step;
            this.sentAt = Util.getMillis();
        }
    }

    /** Whether the slider counts for anything now (the gap, with one pulse, does not): greyed out and still, if not. */
    public void setActive(boolean active) {
        this.active = active;
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        this.moveTo(this.stepAt(event.x()));
        this.dragged = this.stepAt(event.x());
    }

    @Override
    protected void onDrag(MouseButtonEvent event, double dx, double dy) {
        this.moveTo(this.stepAt(event.x()));
        this.dragged = this.stepAt(event.x());
    }

    @Override
    public void onRelease(MouseButtonEvent event) {
        this.dragged = -1;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isLeft() || event.isRight()) {
            int step = Math.max(0, Math.min(this.steps - 1, this.shown() + (event.isLeft() ? -1 : 1)));
            this.moveTo(step);
            return true;
        }
        return false;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        int x = this.getX();
        int mid = this.getY() + 6;
        int right = x + this.width;
        g.fill(x + 1, mid - 2, right - 1, mid + 2, EDGE);
        g.fill(x + 2, mid - 1, right - 2, mid + 1, GROOVE);
        int at = this.xOf(this.shown());
        if (!this.active) { // nothing to set: the groove alone, empty, and no knob
            for (int s = 0; s < this.steps; s++) {
                g.fill(this.xOf(s), mid + 3, this.xOf(s) + 1, mid + 5, EDGE);
            }
            return;
        }
        g.fill(x + 2, mid - 1, at, mid + 1, FILL); // the groove filled up to the pointer
        for (int s = 0; s < this.steps; s++) {
            int nx = this.xOf(s);
            g.fill(nx, mid + 3, nx + 1, mid + 5, NOTCH);
        }
        g.fill(x, mid - 4, x + 1, mid + 4, NOTCH);   // |
        g.fill(right - 1, mid - 4, right, mid + 4, NOTCH);
        boolean lit = this.isHovered() || this.dragged >= 0 || this.isFocused();
        // the knob: a small rounded bar standing across the groove, centred on its notch
        int left = at - 2;
        int top = mid - 5;
        g.fill(left, top + 1, left + 5, top + 9, EDGE);
        g.fill(left + 1, top, left + 4, top + 10, EDGE);
        g.fill(left + 1, top + 1, left + 4, top + 9, lit ? POINTER : POINTER_DARK);
        g.fill(left + 1, top + 1, left + 4, top + 2, lit ? 0xFFF4E2B0 : POINTER);   // lit along its top
        g.fill(left + 2, top + 3, left + 3, top + 7, lit ? POINTER_DARK : 0xFF8A6A2E); // a grip line down its middle
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, Component.translatable("gui.narrate.slider", this.words == null ? this.getMessage()
                : CommonComponents.optionNameValue(this.getMessage(), this.words.apply(this.shown()))));
    }
}

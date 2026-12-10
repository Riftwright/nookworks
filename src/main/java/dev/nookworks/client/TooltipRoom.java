package dev.nookworks.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.mojang.datafixers.util.Either;

import dev.nookworks.Nookworks;
import dev.nookworks.compat.jei.CjkLines;
import net.minecraft.client.Minecraft;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * Keeps a tooltip of ours right of the pointer over an inventory, as vanilla's short ones stay. Vanilla puts a tooltip
 * left of the pointer when it does not fit on the right, and in a narrow window that is most of the creative tab's
 * columns even for a name or a line of 160 px: the tooltips jumped from side to side from item to item (the user,
 * 2026-11-26: 「クリエタブの説明が右に出たり左に出たりして目障りな問題、全然治ってないじゃん」). So every text line wider than
 * the room right of the pointer is broken to that room: Japanese and Chinese between words ({@link CjkLines}), the
 * rest by the font's splitter, each piece in its line's style. One rule with nookTechnology, which does the same for
 * its own; both on one stack is harmless, as a tooltip that fits is left alone.
 * <p>
 * Only while drawn ({@code GatherComponents} is not read by the creative search) and only over the screen's own panel:
 * a recipe list at the screen's edge has no room on the right and is left as the game places it.
 */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class TooltipRoom {
    /** Vanilla moves a tooltip left when {@code x + 12 + width} passes the screen's edge; 4 more for its frame. */
    private static final int MARGIN = 16;
    /** Less room than this and broken lines would be a tall column: left as the game places it. */
    public static final int LEAST = 48;
    /** What vanilla 26.4 breaks an item's tooltip lines to ({@code Tooltip.splitTooltip}). */
    public static final int VANILLA_WIDTH = 170;

    /**
     * Since 26.4 the game breaks an item's tooltip lines at {@link #VANILLA_WIDTH} wherever its splitter likes, which in
     * Japanese and Chinese is between any two characters: the Red-Hot Ingot's 「まだ熱い（…あと30秒）」 had its closing
     * bracket on a line of its own. Ours that are wider are broken here first, between words ({@link CjkLines}), so the
     * game finds nothing left to break; other languages it breaks at spaces, and they are left to it. Last of the
     * tooltip's handlers, after every line of ours is in; on the render thread over an open inventory only, as the
     * creative search reads tooltips too, off that thread.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onItemTooltip(ItemTooltipEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!ours(event.getItemStack()) || !minecraft.isSameThread()
                || !(minecraft.gui.screen() instanceof AbstractContainerScreen<?>)) {
            return;
        }
        // over the panel, the room right of the pointer: 26.4 draws a slot's tooltip from lines already broken, and
        // asks no GatherComponents of them (onGather below), so they are broken to that room here, before the game
        // breaks them at its 170 px - or the tooltip flips left of the pointer again where the room is less
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) minecraft.gui.screen();
        double mouseX = minecraft.mouseHandler.getScaledXPos(minecraft.getWindow());
        int room = mouseX >= screen.getLeftPos() && mouseX < screen.getLeftPos() + screen.getImageWidth()
                ? minecraft.getWindow().getGuiScaledWidth() - Mth.floor(mouseX) - MARGIN : VANILLA_WIDTH;
        List<Component> broken = forItem(event.getToolTip(), room, minecraft.font.getSplitter());
        if (broken != null) {
            event.getToolTip().clear();
            event.getToolTip().addAll(broken);
        }
    }

    /**
     * {@link #forRoom} for an item's own tooltip lines, the name kept one line: its pieces are joined by line breaks,
     * which the game's splitter keeps. The creative screen puts the tab's name (and in a search, tags) at the list's
     * second place, and the game draws the first as the title: a name broken into list lines had the tab's name drawn
     * between its pieces (V2, 2026-12-10). Null when nothing changes.
     */
    public static @org.jspecify.annotations.Nullable List<Component> forItem(List<Component> lines, int room, StringSplitter splitter) {
        if (lines.isEmpty()) {
            return null;
        }
        List<Component> name = forRoom(lines.subList(0, 1), room, splitter);
        List<Component> rest = forRoom(lines.subList(1, lines.size()), room, splitter);
        if (name == null && rest == null) {
            return null;
        }
        List<Component> out = new ArrayList<>();
        if (name == null) {
            out.add(lines.getFirst());
        } else {
            net.minecraft.network.chat.MutableComponent whole = Component.empty();
            for (int i = 0; i < name.size(); i++) {
                if (i > 0) {
                    whole.append("\n");
                }
                whole.append(name.get(i));
            }
            out.add(whole);
        }
        out.addAll(rest == null ? lines.subList(1, lines.size()) : rest);
        return out;
    }

    /**
     * {@code lines} as they go to the game with {@code room} right of the pointer: each line wider than the room broken
     * to it ({@link #fit}), while the room is less than the game's own {@link #VANILLA_WIDTH} and not under
     * {@link #LEAST}; else only {@link #breakForVanilla}'s. Null when nothing changes.
     */
    public static @org.jspecify.annotations.Nullable List<Component> forRoom(List<Component> lines, int room, StringSplitter splitter) {
        if (room < LEAST || room >= VANILLA_WIDTH) {
            return breakForVanilla(lines, splitter);
        }
        List<Either<FormattedText, TooltipComponent>> elements = new ArrayList<>();
        for (Component line : lines) {
            elements.add(Either.left(line));
        }
        List<Either<FormattedText, TooltipComponent>> fitted = fit(elements, room, splitter);
        if (fitted == null) {
            return null;
        }
        List<Component> out = new ArrayList<>();
        for (Either<FormattedText, TooltipComponent> element : fitted) {
            element.ifLeft(text -> out.add(component(text)));
        }
        return out;
    }

    /** A piece of a broken line as a component, each part in its own style. */
    private static Component component(FormattedText text) {
        if (text instanceof Component component) {
            return component;
        }
        net.minecraft.network.chat.MutableComponent out = Component.empty();
        text.visitUnbounded((style, part) -> {
            out.append(Component.literal(part).withStyle(style));
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    /**
     * {@code lines} with each Chinese, Japanese or Korean one wider than {@link #VANILLA_WIDTH} broken to it between words,
     * in its first style; null when there is none.
     */
    public static @org.jspecify.annotations.Nullable List<Component> breakForVanilla(List<Component> lines, StringSplitter splitter) {
        List<Component> out = null;
        for (int i = 0; i < lines.size(); i++) {
            Component line = lines.get(i);
            String plain = line.getString(Integer.MAX_VALUE);
            if (width(splitter, line) <= VANILLA_WIDTH || !CjkLines.needed(plain)) {
                if (out != null) {
                    out.add(line);
                }
                continue;
            }
            if (out == null) {
                out = new ArrayList<>(lines.subList(0, i));
            }
            out.addAll(cjkPieces(line, plain, VANILLA_WIDTH, splitter));
        }
        return out;
    }

    @SubscribeEvent
    static void onGather(RenderTooltipEvent.GatherComponents event) {
        ItemStack stack = event.getItemStack();
        if (!ours(stack)) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (!(minecraft.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
            return;
        }
        double mouseX = minecraft.mouseHandler.getScaledXPos(minecraft.getWindow());
        if (mouseX < screen.getLeftPos() || mouseX >= screen.getLeftPos() + screen.getImageWidth()) {
            return;
        }
        int room = event.getScreenWidth() - Mth.floor(mouseX) - MARGIN;
        List<Either<FormattedText, TooltipComponent>> fitted = fit(event.getTooltipElements(), room, minecraft.font.getSplitter());
        if (fitted != null) {
            event.getTooltipElements().clear();
            event.getTooltipElements().addAll(fitted);
        }
    }

    /** Ours: an item of Nookworks, or a vanilla one we add a hint to (the lodestone). */
    private static boolean ours(ItemStack stack) {
        return !stack.isEmpty() && (Nookworks.MODID.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace())
                || HintTooltips.hinted(stack));
    }

    /**
     * {@code elements} with every text line wider than {@code room} broken to it, as {@code splitter} measures; null
     * when nothing is wider, or the room is under {@link #LEAST}. Images are kept as they are.
     */
    public static @org.jspecify.annotations.Nullable List<Either<FormattedText, TooltipComponent>> fit(
            List<Either<FormattedText, TooltipComponent>> elements, int room, StringSplitter splitter) {
        if (room < LEAST || elements.stream().noneMatch(e -> e.left().filter(text -> width(splitter, text) > room).isPresent())) {
            return null;
        }
        List<Either<FormattedText, TooltipComponent>> out = new ArrayList<>();
        for (Either<FormattedText, TooltipComponent> element : elements) {
            Optional<FormattedText> left = element.left();
            if (left.isEmpty() || width(splitter, left.get()) <= room) {
                out.add(element);
                continue;
            }
            for (FormattedText piece : split(left.get(), room, splitter)) {
                out.add(Either.left(piece));
            }
        }
        return out;
    }

    private static List<FormattedText> split(FormattedText text, int room, StringSplitter splitter) {
        String plain = text.getString(Integer.MAX_VALUE); // the whole line
        if (!CjkLines.needed(plain)) {
            return splitter.splitLines(text, room, Style.EMPTY);
        }
        return List.copyOf(cjkPieces(text, plain, room, splitter));
    }

    /** {@code text} (its plain string {@code plain}) broken to {@code room} between words, each piece in its first style. */
    private static List<Component> cjkPieces(FormattedText text, String plain, int room, StringSplitter splitter) {
        // CjkLines breaks plain text: the pieces take the line's first style (a name's colour, a hint's grey)
        Style style = text.visitUnbounded((s, part) -> part.isEmpty() ? Optional.empty() : Optional.of(s), Style.EMPTY).orElse(Style.EMPTY);
        List<Component> pieces = new ArrayList<>();
        for (String line : CjkLines.wrap(plain, room, s -> Mth.ceil(splitter.stringWidth(s))).split("\n")) {
            pieces.add(Component.literal(line).withStyle(style));
        }
        return pieces;
    }

    private static int width(StringSplitter splitter, FormattedText text) {
        return Mth.ceil(splitter.stringWidth(text));
    }

    private TooltipRoom() {}
}

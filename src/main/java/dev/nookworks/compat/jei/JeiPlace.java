package dev.nookworks.compat.jei;

import mezz.jei.api.gui.placement.IPlaceable;
import mezz.jei.api.gui.widgets.ITextWidget;

/**
 * PORT: a text set in its place on a page by the method every JEI of the port has, {@link IPlaceable}'s. A newer JEI has
 * one of the text's own besides, and a jar compiled against that one found no such method on the oldest the mods take
 * (gradle.properties, jei_version_floor): the page was not drawn. tools/port1211/floor_refs.py looks for the like.
 */
public final class JeiPlace {
    private JeiPlace() {}

    public static ITextWidget at(ITextWidget text, int x, int y) {
        IPlaceable<?> placed = text;
        placed.setPosition(x, y);
        return text;
    }
}

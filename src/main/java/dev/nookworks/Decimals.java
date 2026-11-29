package dev.nookworks;

import java.math.BigDecimal;
import java.math.RoundingMode;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * Numbers written the way the reader's language writes them: a fraction with a point in English and a comma in
 * Spanish, Russian and Portuguese (r25: a Sorter Gear's tooltip said 0.2 where the JEI page in the same language said
 * 0,2), and thousands marked with a comma in English and the East Asian languages, a point in Spanish and Portuguese
 * and a space in Russian (2026-11-28, with nookTechnology, whose figures read alike: "4,000 FE" beside "0,5" read as
 * four). Both marks are translatable texts ({@code nookworks.decimal}, {@code nookworks.thousands}), so a figure put
 * together on the server - a Nested Timer's readout, a Dowsing Rod's distance - still reads right on each client. For
 * add-ons too, from Nookworks 1.9.1 on.
 */
public final class Decimals {
    private Decimals() {}

    /** {@code value} to at most {@code places} decimal places, the zeros at the end left off ("2", "0.5", "1.25"). */
    public static Component of(double value, int places) {
        return written(BigDecimal.valueOf(value).setScale(places, RoundingMode.HALF_UP).stripTrailingZeros());
    }

    /** {@code value} to exactly {@code places} decimal places ("10.0", "7.5"). */
    public static Component fixed(double value, int places) {
        return written(BigDecimal.valueOf(value).setScale(places, RoundingMode.HALF_UP));
    }

    /** A whole number with its thousands marked: "64,000", "64.000" in Spanish and Portuguese, "64 000" in Russian. */
    public static Component grouped(long n) {
        String digits = Long.toString(n);
        return digits.startsWith("-") ? grouped("-", digits.substring(1)) : grouped("", digits);
    }

    private static Component written(BigDecimal number) {
        String plain = number.toPlainString();
        int point = plain.indexOf('.');
        String whole = point < 0 ? plain : plain.substring(0, point);
        Component wholePart = whole.startsWith("-") ? grouped("-", whole.substring(1)) : grouped("", whole);
        return point < 0 ? wholePart : Component.translatable("nookworks.decimal", wholePart, plain.substring(point + 1));
    }

    /** {@code digits} (no sign) in groups of three from the right, each mark the reader's language's. */
    private static Component grouped(String sign, String digits) {
        int first = digits.length() % 3 == 0 ? 3 : digits.length() % 3;
        if (digits.length() <= 3) {
            return Component.literal(sign + digits);
        }
        MutableComponent out = Component.literal(sign + digits.substring(0, first));
        for (int i = first; i < digits.length(); i += 3) {
            out.append(Component.translatable("nookworks.thousands")).append(digits.substring(i, i + 3));
        }
        return out;
    }
}

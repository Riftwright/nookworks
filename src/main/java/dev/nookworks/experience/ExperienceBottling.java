package dev.nookworks.experience;


/**
 * How much liquid experience a container holds: a bucket takes 1,000 mB, a bottle 250 mB - twelve and a half points, which the Enchanting Table turns
 * into a Bottle o' Enchanting (see {@code mixin/EnchantmentMenuMixin}) - about seven points: nothing comes of it for
 * free.
 */
public final class ExperienceBottling {
    public static final int BUCKET = 1_000;
    public static final int BOTTLE = 250;

    private ExperienceBottling() {}
}

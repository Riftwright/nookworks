package dev.nookworks.punchingbag;

import java.util.Locale;

import com.mojang.serialization.Codec;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;

/**
 * The leathers a Punching Bag comes in, each by the dye that gives it: four (the user, 2026-12-25). Saved by name, on the
 * item ({@code nookworks:punching_bag_leather}) and on the bag set up; one freshly made is black.
 */
public enum BagLeather implements StringRepresentable {
    BLACK(DyeColor.BLACK),
    BROWN(DyeColor.BROWN),
    WHITE(DyeColor.WHITE),
    GREEN(DyeColor.GREEN);

    public static final Codec<BagLeather> CODEC = StringRepresentable.fromEnum(BagLeather::values);
    public static final StreamCodec<ByteBuf, BagLeather> STREAM_CODEC = ByteBufCodecs.idMapper(BagLeather::byId, BagLeather::ordinal);

    private final String name = this.name().toLowerCase(Locale.ROOT);
    private final DyeColor dye;
    private final ResourceLocation texture = Nookworks.id("textures/item/punching_bag_" + this.name + ".png");

    BagLeather(DyeColor dye) {
        this.dye = dye;
    }

    @Override
    public String getSerializedName() {
        return this.name;
    }

    public DyeColor dye() {
        return this.dye;
    }

    /** The bag's picture, the item's and the set-up one's alike. */
    public ResourceLocation texture() {
        return this.texture;
    }

    static BagLeather byId(int id) {
        return values()[Math.floorMod(id, values().length)];
    }

    /** The leather {@code stack} would dye a bag, or null for what is no dye of these. */
    static @Nullable BagLeather dyedBy(ItemStack stack) {
        DyeColor color = DyeColor.getColor(stack);
        for (BagLeather leather : values()) {
            if (leather.dye == color) {
                return leather;
            }
        }
        return null;
    }
}

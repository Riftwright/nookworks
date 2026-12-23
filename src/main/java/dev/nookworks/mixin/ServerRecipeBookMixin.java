package dev.nookworks.mixin;

import java.util.ArrayList;
import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;

import dev.nookworks.feature.LeftOut;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.stats.ServerRecipeBook;
import net.minecraft.world.item.crafting.RecipeManager;

/**
 * A recipe learned of a part that is switched off now stays in the player's recipe book file, and is there when the part
 * is switched on again ({@link LeftOut}).
 *
 * <p>PORT: 1.21.1 reads and writes the book as a tag of two lists of ids; the ids set aside are taken out before it is read
 * (the game would say of each that it is removed) and put back as it is written.
 */
@Mixin(ServerRecipeBook.class)
abstract class ServerRecipeBookMixin implements LeftOut.Holder {
    @Unique
    private static final String NOOKWORKS$KNOWN = "recipes";
    @Unique
    private static final String NOOKWORKS$HIGHLIGHT = "toBeDisplayed";
    @Unique
    private LeftOut.Recipes nookworks$leftOut = LeftOut.Recipes.NONE;

    @Override
    public LeftOut.Recipes nookworks$leftOut() {
        return this.nookworks$leftOut;
    }

    @Override
    public void nookworks$leftOut(LeftOut.Recipes recipes) {
        this.nookworks$leftOut = recipes;
    }

    @ModifyVariable(method = "fromNbt", at = @At("HEAD"), argsOnly = true)
    private CompoundTag nookworks$setAside(CompoundTag book, @Local(argsOnly = true) RecipeManager recipes) {
        List<ResourceLocation> known = new ArrayList<>();
        ListTag kept = nookworks$without(book.getList(NOOKWORKS$KNOWN, Tag.TAG_STRING), known,
                id -> recipes.byKey(id).isEmpty() && LeftOut.recipe(id));
        if (known.isEmpty()) {
            this.nookworks$leftOut = LeftOut.Recipes.NONE;
            return book;
        }
        List<ResourceLocation> highlight = new ArrayList<>();
        ListTag shown = nookworks$without(book.getList(NOOKWORKS$HIGHLIGHT, Tag.TAG_STRING), highlight, new java.util.HashSet<>(known)::contains);
        this.nookworks$leftOut = new LeftOut.Recipes(List.copyOf(known), List.copyOf(highlight));
        CompoundTag read = book.copy();
        read.put(NOOKWORKS$KNOWN, kept);
        read.put(NOOKWORKS$HIGHLIGHT, shown);
        return read;
    }

    /** {@code ids} without those that go {@code aside}, which are added to {@code out}. */
    @Unique
    private static ListTag nookworks$without(ListTag ids, List<ResourceLocation> out, java.util.function.Predicate<ResourceLocation> aside) {
        ListTag kept = new ListTag();
        for (int i = 0; i < ids.size(); i++) {
            ResourceLocation id = ResourceLocation.tryParse(ids.getString(i));
            if (id != null && aside.test(id)) {
                out.add(id);
            } else {
                kept.add(ids.get(i));
            }
        }
        return kept;
    }

    @ModifyReturnValue(method = "toNbt", at = @At("RETURN"))
    private CompoundTag nookworks$writeBack(CompoundTag book) {
        this.nookworks$leftOut.known().forEach(id -> book.getList(NOOKWORKS$KNOWN, Tag.TAG_STRING).add(StringTag.valueOf(id.toString())));
        this.nookworks$leftOut.highlight().forEach(id -> book.getList(NOOKWORKS$HIGHLIGHT, Tag.TAG_STRING).add(StringTag.valueOf(id.toString())));
        return book;
    }
}

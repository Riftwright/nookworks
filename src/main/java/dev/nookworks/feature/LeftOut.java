package dev.nookworks.feature;

import java.io.IOException;
import java.io.Reader;
import java.util.List;

import org.jspecify.annotations.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import dev.nookworks.Nookworks;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * What a player earned and learned of a part that is switched off now. The game drops an advancement or a recipe the
 * world does not know as it reads the player's file, and writes the file without it: a world opened once with a part off
 * lost its advancements, and its recipes in the recipe book, for good, though everything built stayed (played,
 * 2026-12-22). What a condition of ours left out is told here from what is gone from the data packs, and is written back
 * as it was ({@code PlayerAdvancementsMixin}, {@code ServerRecipeBookMixin}) - an add-on's under our parts too.
 */
public final class LeftOut {
    /** The recipes of a recipe book that the parts switched off left out: those known, and those of them still shown as new. */
    public record Recipes(List<ResourceLocation> known, List<ResourceLocation> highlight) {
        public static final Recipes NONE = new Recipes(List.of(), List.of());
    }

    /** PORT: a recipe book that keeps them ({@code ServerRecipeBookMixin}). */
    public interface Holder {
        Recipes nookworks$leftOut();

        void nookworks$leftOut(Recipes recipes);
    }

    private LeftOut() {}

    /** Whether {@code advancement}, which the world does not know, is in its data packs, left out by a condition of ours. */
    public static boolean advancement(ResourceLocation advancement) {
        return byOurs(Registries.elementsDirPath(Registries.ADVANCEMENT), advancement);
    }

    /** Whether {@code recipe}, which the world does not know, is in its data packs, left out by a condition of ours. */
    public static boolean recipe(ResourceLocation recipe) {
        return byOurs(Registries.elementsDirPath(Registries.RECIPE), recipe);
    }

    private static boolean byOurs(String folder, ResourceLocation id) {
        var server = ServerLifecycleHooks.getCurrentServer();
        Resource file = server == null ? null
                : server.getResourceManager().getResource(id.withPath(path -> folder + "/" + path + ".json")).orElse(null);
        if (file == null) {
            return false; // gone from the mod: dropped, as the game does
        }
        try (Reader reader = file.openAsReader()) {
            JsonElement json = JsonParser.parseReader(reader);
            return json.isJsonObject() && ours(json.getAsJsonObject().get("neoforge:conditions"));
        } catch (IOException | JsonParseException e) {
            return false; // a broken file: the game has said so
        }
    }

    /** Whether a condition of ours is among {@code conditions}, or inside one of them (a "not", an "or"). */
    public static boolean ours(@Nullable JsonElement conditions) {
        if (conditions == null || conditions.isJsonPrimitive() || conditions.isJsonNull()) {
            return false;
        }
        if (conditions.isJsonArray()) {
            return conditions.getAsJsonArray().asList().stream().anyMatch(LeftOut::ours);
        }
        JsonObject condition = conditions.getAsJsonObject();
        JsonElement type = condition.get("type");
        return type != null && type.isJsonPrimitive() && type.getAsString().startsWith(Nookworks.MODID + ":")
                || condition.asMap().values().stream().anyMatch(LeftOut::ours);
    }
}

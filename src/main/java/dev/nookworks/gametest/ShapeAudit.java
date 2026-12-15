package dev.nookworks.gametest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import dev.nookworks.Nookworks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;

/**
 * Every block of ours is stood on where it is drawn: over each pixel of its top, the top of what one collides with is
 * the top of its model, within a pixel - not a full block over a low cabinet, nor a square over a round tank's corners
 * (the user, 2026-12-06, of a chair sat in: 「椅子に座ったらめり込む気がする」, then 「タンクも端っこぎりぎりに立つと浮いているように見える
 * よね」). Measured on each block's default state turned to every way it faces, its model read as {@link AssetAudit} reads
 * them (each element's box, turned as the blockstate turns it). A block drawn by a renderer has no model to measure.
 * <p>
 * The outermost pixel of the top is not measured: a cabinet's panels are set a pixel in between its corner posts, which
 * no foot shows. And no shape of ours is many boxes (counted as the game splits it): each is built once and the game
 * keeps it as a grid, so it costs little, but not as little with many.
 */
final class ShapeAudit {
    /** How far off a pixel of the top may be (in pixels), and over how much of the top (of 256) before it shows. */
    static final double OFF = 2.0;
    static final int AREA = 12;
    /** The most boxes a shape of ours is split into (a liquid cauldron of ours, as vanilla's, is fifteen; a Workbench seventeen). */
    static final int MOST_BOXES = 20;

    /** Blocks whose top is not their model's, on purpose: by name, or by the start or end of their name, and why. */
    static final Map<String, String> AS_MEANT = Map.ofEntries(
            Map.entry("trading_counter", "fence-high, so no villager or mob climbs over it"),
            Map.entry("dawnwood_fence", "fence-high, as vanilla's fences"),
            Map.entry("dawnwood_fence_gate", "fence-high, as vanilla's fence gates"),
            Map.entry("*_cauldron", "one stands down in the liquid, as in vanilla's cauldrons"),
            Map.entry("*_chair", "the back, taller than a block, stops a mob at a block's height; nobody stands on a back"),
            Map.entry("glazed_potted_*", "the plant has no collision, as in vanilla's pots"),
            Map.entry("potted_dawnwood_sapling", "the sapling has no collision, as in vanilla's pots"),
            Map.entry("hand_quern", "the upper stone turns, drawn by its renderer, inside the shape"),
            Map.entry("oil_press", "the press plate and screw move, drawn by its renderer, inside the shape"),
            Map.entry("motor", "the shaft and drum turn, drawn by its renderer, inside the shape"),
            Map.entry("motor_shaft", "PORT (with Create only): a Create Shaft, with Create's own shape, a pixel over the bar it draws"),
            Map.entry("elevator", "a 2 px recess in its top, inside a rim at full height that the feet rest on"),
            Map.entry("rice_polisher", "its crank turns, drawn by its renderer, inside the shape"),
            Map.entry("noodle_maker", "its crank turns, drawn by its renderer, inside the shape"),
            Map.entry("standing_mirror", "the glass is drawn by its renderer, inside the shape"),
            Map.entry("if_mirror", "the glass is drawn by its renderer, inside the shape"),
            Map.entry("machine_chassis", "a frame, stood on whole as scaffolding is"),
            Map.entry("valve", "its pipe ends are drawn only where a pipe joins them; the shape keeps them"),
            Map.entry("range_hood", "hung over a stove: nobody stands on it"),
            // small things, a step over their rims, handles or glass: left as they were (the user, 2026-12-06)
            Map.entry("frying_pan", "a small thing on a table, its box over its rim"),
            Map.entry("iron_pot", "a small thing on a stove, its box over its rim"),
            Map.entry("plate", "a small thing on a table, its box over its rim"),
            Map.entry("mug", "a small thing on a table, its box over its handle"),
            Map.entry("placed_bottles", "small things on a table, their box over their necks"),
            Map.entry("gas_lamp", "a lamp, its box over its glass"),
            Map.entry("oil_lamp", "a lamp, its box over its dish"),
            Map.entry("filament_bulb", "a hanging bulb, its box over its glass"),
            Map.entry("baler", "three pixels at most over part of its top"),
            // bumped into since 1.12 (the user, 2026-12-06), each by its outline: nothing stands on these
            Map.entry("sconce", "a candle in its dish, bumped into by its outline round both"),
            Map.entry("wall_sconce", "set on a wall, bumped into by its outline"),
            Map.entry("kitchen_tap", "set on the side of a block, bumped into by its outline"),
            Map.entry("wind_chime", "hung under a block, bumped into by its outline round its tubes"));

    static List<String> run() {
        List<String> problems = new ArrayList<>();
        Set<String> differing = new LinkedHashSet<>();
        Set<String> measured = new LinkedHashSet<>();
        for (var entry : BuiltInRegistries.BLOCK.entrySet()) {
            var id = entry.getKey().location();
            if (!id.getNamespace().equals(Nookworks.MODID)) {
                continue;
            }
            String name = id.getPath();
            for (BlockState state : states(entry.getValue())) {
                List<AABB> boxes;
                try {
                    boxes = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs();
                } catch (RuntimeException e) {
                    continue; // a shape asked of the world around it
                }
                if (boxes.size() > MOST_BOXES) {
                    problems.add(state + ": a shape of " + boxes.size() + " boxes (at most " + MOST_BOXES + ")");
                }
                List<double[]> model = modelBoxes(name, state);
                if (boxes.isEmpty() || model == null || model.isEmpty()) {
                    continue;
                }
                measured.add(name);
                int floats = 0;
                int sinks = 0;
                double worst = 0;
                for (int x = 1; x < 15; x++) {
                    for (int z = 1; z < 15; z++) {
                        double px = x + 0.5;
                        double pz = z + 0.5;
                        Double collides = null;
                        for (AABB box : boxes) {
                            if (box.minX * 16 <= px && px <= box.maxX * 16 && box.minZ * 16 <= pz && pz <= box.maxZ * 16) {
                                collides = collides == null ? box.maxY * 16 : Math.max(collides, box.maxY * 16);
                            }
                        }
                        if (collides == null) {
                            continue;
                        }
                        Double drawn = null;
                        for (double[] m : model) {
                            if (m[0] <= px && px <= m[3] && m[2] <= pz && pz <= m[5]) {
                                drawn = drawn == null ? m[4] : Math.max(drawn, m[4]);
                            }
                        }
                        if (drawn == null || collides - drawn >= OFF) {
                            floats++;
                            worst = Math.max(worst, collides - (drawn == null ? 0 : drawn));
                        } else if (drawn - collides >= OFF) {
                            sinks++;
                        }
                    }
                }
                if (floats >= AREA || sinks >= AREA) {
                    differing.add(name);
                    if (meant(name) == null) {
                        problems.add(state + ": stood on, one floats " + OFF + "+ px over " + floats + " px of its top (worst "
                                + worst + " px) and sinks " + OFF + "+ px into " + sinks + " px of it");
                    }
                    break;
                }
            }
        }
        for (String name : measured) {
            if (!differing.contains(name) && AS_MEANT.containsKey(name)) {
                problems.add(name + " stands where it is drawn now: take it off ShapeAudit.AS_MEANT");
            }
        }
        return problems;
    }

    /** Why the block's top differs from its model on purpose, or null. */
    static @Nullable String meant(String name) {
        for (var entry : AS_MEANT.entrySet()) {
            String key = entry.getKey();
            if (key.equals(name) || key.startsWith("*") && name.endsWith(key.substring(1))
                    || key.endsWith("*") && name.startsWith(key.substring(0, key.length() - 1))) {
                return entry.getValue();
            }
        }
        return null;
    }

    /** The default state, turned to each horizontal way when it faces one. */
    private static List<BlockState> states(Block block) {
        List<BlockState> states = new ArrayList<>();
        BlockState state = block.defaultBlockState();
        states.add(state);
        for (Property<?> property : state.getProperties()) {
            if (property.getName().equals("facing") && property instanceof EnumProperty<?> enumProperty
                    && enumProperty.getValueClass() == Direction.class) {
                @SuppressWarnings("unchecked")
                EnumProperty<Direction> facing = (EnumProperty<Direction>) enumProperty;
                for (Direction way : Direction.Plane.HORIZONTAL) {
                    if (facing.getPossibleValues().contains(way) && state.getValue(facing) != way) {
                        states.add(state.setValue(facing, way));
                    }
                }
            }
        }
        return states;
    }

    /** The boxes of the models a blockstate shows for {@code state}, in pixels, turned as it turns them; null with none. */
    private static @Nullable List<double[]> modelBoxes(String name, BlockState state) {
        JsonObject blockstate = AssetAudit.asset("assets/" + Nookworks.MODID + "/blockstates/" + name + ".json");
        if (blockstate == null) {
            return null;
        }
        Map<String, String> values = new HashMap<>();
        for (Property<?> property : state.getProperties()) {
            values.put(property.getName(), value(state, property));
        }
        List<JsonObject> applied = new ArrayList<>();
        if (blockstate.has("variants")) {
            for (var variant : blockstate.getAsJsonObject("variants").entrySet()) {
                boolean all = true;
                for (String pair : variant.getKey().isEmpty() ? new String[0] : variant.getKey().split(",")) {
                    String[] kv = pair.split("=");
                    all &= kv[1].equals(values.get(kv[0]));
                }
                if (all) {
                    applied.add(first(variant.getValue()));
                    break;
                }
            }
        }
        if (blockstate.has("multipart")) {
            for (JsonElement part : blockstate.getAsJsonArray("multipart")) {
                JsonObject p = part.getAsJsonObject();
                if (!p.has("when") || holds(p.getAsJsonObject("when"), values)) {
                    applied.add(first(p.get("apply")));
                }
            }
        }
        List<double[]> boxes = new ArrayList<>();
        for (JsonObject apply : applied) {
            JsonArray elements = elements(apply.get("model").getAsString(), 0);
            if (elements == null) {
                continue;
            }
            int turnX = apply.has("x") ? apply.get("x").getAsInt() : 0;
            int turnY = apply.has("y") ? apply.get("y").getAsInt() : 0;
            for (JsonElement element : elements) {
                JsonArray from = element.getAsJsonObject().getAsJsonArray("from");
                JsonArray to = element.getAsJsonObject().getAsJsonArray("to");
                double[] box = {from.get(0).getAsDouble(), from.get(1).getAsDouble(), from.get(2).getAsDouble(),
                        to.get(0).getAsDouble(), to.get(1).getAsDouble(), to.get(2).getAsDouble()};
                for (int i = 0; i < Math.floorMod(turnX / 90, 4); i++) { // about x: (y, z) to (z, 16 - y)
                    box = new double[] {box[0], box[2], 16 - box[4], box[3], box[5], 16 - box[1]};
                }
                for (int i = 0; i < Math.floorMod(turnY / 90, 4); i++) { // about y, clockwise from above: (x, z) to (16 - z, x)
                    box = new double[] {16 - box[5], box[1], box[0], 16 - box[2], box[4], box[3]};
                }
                boxes.add(box);
            }
        }
        return boxes;
    }

    private static JsonObject first(JsonElement apply) {
        return apply.isJsonArray() ? apply.getAsJsonArray().get(0).getAsJsonObject() : apply.getAsJsonObject();
    }

    /** A multipart condition: OR, AND, or each named property one of the values listed (with "!" for none of them). */
    private static boolean holds(JsonObject when, Map<String, String> values) {
        if (when.has("OR")) {
            for (JsonElement any : when.getAsJsonArray("OR")) {
                if (holds(any.getAsJsonObject(), values)) {
                    return true;
                }
            }
            return false;
        }
        if (when.has("AND")) {
            for (JsonElement each : when.getAsJsonArray("AND")) {
                if (!holds(each.getAsJsonObject(), values)) {
                    return false;
                }
            }
            return true;
        }
        for (var condition : when.entrySet()) {
            String wanted = condition.getValue().getAsString();
            boolean not = wanted.startsWith("!");
            boolean any = List.of((not ? wanted.substring(1) : wanted).split("\\|")).contains(values.get(condition.getKey()));
            if (any == not) {
                return false;
            }
        }
        return true;
    }

    /** A model's elements, from it or the nearest parent that has some. */
    private static @Nullable JsonArray elements(String model, int depth) {
        JsonObject json = depth > 10 ? null : AssetAudit.asset(AssetAudit.modelAsset(model));
        if (json == null) {
            return null;
        }
        if (json.has("elements")) {
            return json.getAsJsonArray("elements");
        }
        return json.has("parent") ? elements(json.get("parent").getAsString(), depth + 1) : null;
    }

    private static <T extends Comparable<T>> String value(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }

    private ShapeAudit() {}
}

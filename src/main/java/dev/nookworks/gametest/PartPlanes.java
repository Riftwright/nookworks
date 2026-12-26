package dev.nookworks.gametest;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import javax.imageio.ImageIO;

import org.jspecify.annotations.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * The faces of a multipart block's parts that show together (a pipe's core and arms, an Absorption Pad's risers), looked
 * at for two in one plane, facing one way, that show different pictures where they lie over each other: the depth test
 * cannot tell them apart and they flicker. {@link AssetAudit} looks within one model; this looks across the parts, each
 * turned as its blockstate turns it, and compares the texels themselves, so parts made to run on into each other pass. What
 * nobody sees is let be: a face under a solid box of the same two parts, or on the block's own edge, where the thing the
 * part runs on into stands against it.
 */
final class PartPlanes {
    /** A face as it stands in the block: what it is flat along, which way it looks, and its corners with their texels. */
    private record Face(int axis, boolean far, float at, double[][] corners, double[][] uv, BufferedImage picture, String of) {}

    /** {@code solid} is its boxes nothing is seen through, each its least and greatest corner. */
    private record Part(@Nullable JsonObject when, List<Face> faces, List<double[][]> solid, String name) {}

    private final Function<String, @Nullable InputStream> files;
    private final Map<String, @Nullable BufferedImage> pictures = new HashMap<>();

    PartPlanes(Function<String, @Nullable InputStream> files) {
        this.files = files;
    }

    /** What is wrong with {@code blockstate}'s parts, {@code id}'s; nothing for a block of variants. */
    Set<String> problems(String id, JsonObject blockstate) {
        Set<String> out = new LinkedHashSet<>();
        if (!blockstate.has("multipart")) {
            return out;
        }
        List<Part> parts = new ArrayList<>();
        for (JsonElement element : blockstate.getAsJsonArray("multipart")) {
            JsonObject part = element.getAsJsonObject();
            JsonElement apply = part.get("apply");
            JsonObject variant = apply.isJsonArray() ? apply.getAsJsonArray().get(0).getAsJsonObject() : apply.getAsJsonObject();
            if (variant.has("uvlock") && variant.get("uvlock").getAsBoolean()) {
                continue; // its texels are the world's, not the model's
            }
            String model = variant.get("model").getAsString();
            int x = variant.has("x") ? variant.get("x").getAsInt() : 0;
            int y = variant.has("y") ? variant.get("y").getAsInt() : 0;
            List<double[][]> solid = new ArrayList<>();
            parts.add(new Part(part.has("when") ? part.getAsJsonObject("when") : null, this.faces(model, x, y, solid), solid,
                    model.substring(model.lastIndexOf('/') + 1) + (x == 0 && y == 0 ? "" : " x" + x + " y" + y)));
        }
        for (int i = 0; i < parts.size(); i++) {
            for (int j = i + 1; j < parts.size(); j++) {
                if (together(parts.get(i).when, parts.get(j).when)) {
                    this.compare(id, parts.get(i), parts.get(j), out);
                }
            }
        }
        return out;
    }

    private void compare(String id, Part a, Part b, Set<String> out) {
        for (Face one : a.faces) {
            for (Face two : b.faces) {
                if (one.axis != two.axis || one.far != two.far || Math.abs(one.at - two.at) > 0.001F
                        || Math.abs(one.at - (one.far ? 16 : 0)) < 0.001F) {
                    continue;
                }
                int u = one.axis == 0 ? 2 : 0;
                int v = one.axis == 1 ? 2 : 1;
                double fromU = Math.max(low(one, u), low(two, u)), toU = Math.min(high(one, u), high(two, u));
                double fromV = Math.max(low(one, v), low(two, v)), toV = Math.min(high(one, v), high(two, v));
                if (toU - fromU < 0.05 || toV - fromV < 0.05) {
                    continue;
                }
                int looked = 0;
                int other = 0;
                for (int su = 0; su < 8; su++) {
                    for (int sv = 0; sv < 8; sv++) {
                        double pu = fromU + (toU - fromU) * (su + 0.5) / 8;
                        double pv = fromV + (toV - fromV) * (sv + 0.5) / 8;
                        looked++;
                        double[] before = new double[3];
                        before[one.axis] = one.at + (one.far ? 0.01 : -0.01);
                        before[u] = pu;
                        before[v] = pv;
                        if (!covered(a, before) && !covered(b, before) && texel(one, u, v, pu, pv)
                                != texel(two, u, v, pu, pv)) {
                            other++;
                        }
                    }
                }
                if (other > 0) {
                    out.add(String.format(Locale.ROOT, "%s: %s and %s lie in one plane, %.1fx%.1f px, and %d of %d points differ (%s, %s)", id, a.name,
                            b.name, toU - fromU, toV - fromV, other, looked, one.of, two.of));
                }
            }
        }
    }

    private static boolean covered(Part part, double[] point) {
        for (double[][] box : part.solid) {
            boolean in = true;
            for (int k = 0; k < 3; k++) {
                in &= point[k] > box[0][k] && point[k] < box[1][k];
            }
            if (in) {
                return true;
            }
        }
        return false;
    }

    private static double low(Face face, int axis) {
        double least = Double.MAX_VALUE;
        for (double[] corner : face.corners) {
            least = Math.min(least, corner[axis]);
        }
        return least;
    }

    private static double high(Face face, int axis) {
        double most = -Double.MAX_VALUE;
        for (double[] corner : face.corners) {
            most = Math.max(most, corner[axis]);
        }
        return most;
    }

    /** The colour {@code face} shows at a point of its plane; everything see-through is one colour. */
    private static int texel(Face face, int u, int v, double pu, double pv) {
        // corner 0 is where the uv starts, 1 the next along the picture's v, 3 along its u: the two edges are a frame
        double[] o = face.corners[0], down = face.corners[1], right = face.corners[3];
        double du = pu - o[u], dv = pv - o[v];
        double alongDown = (du * (down[u] - o[u]) + dv * (down[v] - o[v])) / (sq(down[u] - o[u]) + sq(down[v] - o[v]));
        double alongRight = (du * (right[u] - o[u]) + dv * (right[v] - o[v])) / (sq(right[u] - o[u]) + sq(right[v] - o[v]));
        double tu = face.uv[0][0] + alongRight * (face.uv[3][0] - face.uv[0][0]) + alongDown * (face.uv[1][0] - face.uv[0][0]);
        double tv = face.uv[0][1] + alongRight * (face.uv[3][1] - face.uv[0][1]) + alongDown * (face.uv[1][1] - face.uv[0][1]);
        int w = face.picture.getWidth();
        int x = Math.clamp((int) Math.floor(tu / 16 * w), 0, w - 1);
        int y = Math.clamp((int) Math.floor(tv / 16 * w), 0, face.picture.getHeight() - 1); // (an animated one's first frame)
        int argb = face.picture.getRGB(x, y);
        return argb >>> 24 == 0 ? 0 : argb;
    }

    private static double sq(double v) {
        return v * v;
    }

    /** Whether some state shows both: no property asked of the one that the other asks otherwise. */
    private static boolean together(@Nullable JsonObject a, @Nullable JsonObject b) {
        for (JsonObject one : ways(a)) {
            for (JsonObject two : ways(b)) {
                boolean clash = false;
                for (var asked : one.entrySet()) {
                    if (two.has(asked.getKey())) {
                        Set<String> both = new HashSet<>(List.of(asked.getValue().getAsString().split("\\|")));
                        both.retainAll(List.of(two.get(asked.getKey()).getAsString().split("\\|")));
                        clash |= both.isEmpty();
                    }
                }
                if (!clash) {
                    return true;
                }
            }
        }
        return false;
    }

    private static List<JsonObject> ways(@Nullable JsonObject when) {
        if (when == null) {
            return List.of(new JsonObject());
        }
        if (when.has("OR")) {
            List<JsonObject> out = new ArrayList<>();
            when.getAsJsonArray("OR").forEach(each -> out.addAll(ways(each.getAsJsonObject())));
            return out;
        }
        if (when.has("AND")) {
            JsonObject all = new JsonObject();
            when.getAsJsonArray("AND").forEach(each -> each.getAsJsonObject().entrySet().forEach(e -> all.add(e.getKey(), e.getValue())));
            return List.of(all);
        }
        return List.of(when);
    }

    private List<Face> faces(String model, int turnX, int turnY, List<double[][]> solid) {
        Map<String, String> textures = new HashMap<>();
        JsonArray elements = null;
        for (String current = model; current != null;) {
            JsonObject json = this.json("assets/" + space(current) + "/models/" + path(current) + ".json");
            if (json == null) {
                break;
            }
            if (json.has("textures")) {
                json.getAsJsonObject("textures").entrySet().forEach(e -> {
                    if (e.getValue().isJsonPrimitive()) {
                        textures.putIfAbsent(e.getKey(), e.getValue().getAsString());
                    }
                });
            }
            if (elements == null && json.has("elements")) {
                elements = json.getAsJsonArray("elements");
            }
            current = json.has("parent") ? json.get("parent").getAsString() : null;
        }
        List<Face> out = new ArrayList<>();
        if (elements == null) {
            return out;
        }
        for (JsonElement each : elements) {
            JsonObject element = each.getAsJsonObject();
            if (element.has("rotation")) {
                continue;
            }
            float[] f = floats(element.getAsJsonArray("from")), t = floats(element.getAsJsonArray("to"));
            boolean opaque = true;
            for (var entry : element.getAsJsonObject("faces").entrySet()) {
                JsonObject face = entry.getValue().getAsJsonObject();
                String texture = face.get("texture").getAsString();
                for (int hops = 0; texture != null && texture.startsWith("#") && hops < 8; hops++) {
                    texture = textures.get(texture.substring(1));
                }
                BufferedImage picture = texture == null || texture.startsWith("#") ? null : this.picture(texture);
                opaque &= picture != null && opaque(picture);
                if (picture == null) {
                    continue;
                }
                double[][] corners = corners(entry.getKey(), f, t);
                double[][] uv = uv(entry.getKey(), face, f, t);
                for (double[] corner : corners) {
                    turn(corner, turnX, turnY);
                }
                int axis = 0;
                for (int k = 0; k < 3; k++) {
                    if (corners[0][k] == corners[1][k] && corners[0][k] == corners[2][k]) {
                        axis = k;
                    }
                }
                double[] looks = looks(entry.getKey());
                turn(looks, turnX, turnY);
                out.add(new Face(axis, looks[axis] > 8, (float) corners[0][axis], corners, uv, picture, entry.getKey()));
            }
            if (opaque) {
                double[] a = {f[0], f[1], f[2]}, b = {t[0], t[1], t[2]};
                turn(a, turnX, turnY);
                turn(b, turnX, turnY);
                double[] least = new double[3], most = new double[3];
                for (int k = 0; k < 3; k++) {
                    least[k] = Math.min(a[k], b[k]);
                    most[k] = Math.max(a[k], b[k]);
                }
                solid.add(new double[][] {least, most});
            }
        }
        return out;
    }

    private static boolean opaque(BufferedImage picture) {
        for (int x = 0; x < picture.getWidth(); x++) {
            for (int y = 0; y < picture.getHeight(); y++) {
                if (picture.getRGB(x, y) >>> 24 != 255) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The corners of a face as vanilla's FaceInfo lists them: the picture's top left, bottom left, bottom right, top right. */
    private static double[][] corners(String side, float[] f, float[] t) {
        return switch (side) {
            case "down" -> new double[][] {{f[0], f[1], t[2]}, {f[0], f[1], f[2]}, {t[0], f[1], f[2]}, {t[0], f[1], t[2]}};
            case "up" -> new double[][] {{f[0], t[1], f[2]}, {f[0], t[1], t[2]}, {t[0], t[1], t[2]}, {t[0], t[1], f[2]}};
            case "north" -> new double[][] {{t[0], t[1], f[2]}, {t[0], f[1], f[2]}, {f[0], f[1], f[2]}, {f[0], t[1], f[2]}};
            case "south" -> new double[][] {{f[0], t[1], t[2]}, {f[0], f[1], t[2]}, {t[0], f[1], t[2]}, {t[0], t[1], t[2]}};
            case "west" -> new double[][] {{f[0], t[1], f[2]}, {f[0], f[1], f[2]}, {f[0], f[1], t[2]}, {f[0], t[1], t[2]}};
            default -> new double[][] {{t[0], t[1], t[2]}, {t[0], f[1], t[2]}, {t[0], f[1], f[2]}, {t[0], t[1], f[2]}};
        };
    }

    private static double[] looks(String side) {
        return switch (side) {
            case "down" -> new double[] {8, 0, 8};
            case "up" -> new double[] {8, 16, 8};
            case "north" -> new double[] {8, 8, 0};
            case "south" -> new double[] {8, 8, 16};
            case "west" -> new double[] {0, 8, 8};
            default -> new double[] {16, 8, 8};
        };
    }

    private static double[][] uv(String side, JsonObject face, float[] f, float[] t) {
        float[] uv = face.has("uv") ? floats(face.getAsJsonArray("uv")) : switch (side) {
            case "down" -> new float[] {f[0], 16 - t[2], t[0], 16 - f[2]};
            case "up" -> new float[] {f[0], f[2], t[0], t[2]};
            case "north" -> new float[] {16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]};
            case "south" -> new float[] {f[0], 16 - t[1], t[0], 16 - f[1]};
            case "west" -> new float[] {f[2], 16 - t[1], t[2], 16 - f[1]};
            default -> new float[] {16 - t[2], 16 - t[1], 16 - f[2], 16 - f[1]};
        };
        double[][] plain = {{uv[0], uv[1]}, {uv[0], uv[3]}, {uv[2], uv[3]}, {uv[2], uv[1]}};
        int turned = face.has("rotation") ? face.get("rotation").getAsInt() / 90 : 0;
        double[][] out = new double[4][];
        for (int i = 0; i < 4; i++) {
            out[i] = plain[(i + turned) % 4];
        }
        return out;
    }

    /** As a blockstate turns a model: about x first (north goes down at 90), then about y (north goes east at 90). */
    private static void turn(double[] p, int x, int y) {
        for (int i = 0; i < x / 90; i++) {
            double was = p[1];
            p[1] = p[2];
            p[2] = 16 - was;
        }
        for (int i = 0; i < y / 90; i++) {
            double was = p[0];
            p[0] = 16 - p[2];
            p[2] = was;
        }
    }

    private @Nullable BufferedImage picture(String texture) {
        return this.pictures.computeIfAbsent(texture, name -> {
            try (InputStream in = this.files.apply("assets/" + space(name) + "/textures/" + path(name) + ".png")) {
                return in == null ? null : ImageIO.read(in);
            } catch (IOException e) {
                return null; // (a missing or broken one is AssetAudit's to report)
            }
        });
    }

    private @Nullable JsonObject json(String path) {
        try (InputStream in = this.files.apply(path)) {
            return in == null ? null : com.google.gson.JsonParser.parseString(new String(in.readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            return null;
        }
    }

    private static float[] floats(JsonArray array) {
        float[] out = new float[array.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = array.get(i).getAsFloat();
        }
        return out;
    }

    private static String space(String id) {
        return id.contains(":") ? id.substring(0, id.indexOf(':')) : "minecraft";
    }

    private static String path(String id) {
        return id.substring(id.indexOf(':') + 1);
    }
}

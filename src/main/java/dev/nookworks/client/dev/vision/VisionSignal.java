package dev.nookworks.client.dev.vision;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.nookworks.dev.bot.VisionRules;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.charset.StandardCharsets;
import org.jspecify.annotations.Nullable;

/**
 * The line back from NookAI's eyes: what the watching process ({@code tools/vision/}) made of the frames, written as
 * JSON into the stream file's back channel (at {@link VisionStream#BACK}: a sequence number, odd while it is being
 * written, the length, the text). Read once a client tick; the bot asks {@link #latest} for it.
 */
public final class VisionSignal {
    private static long lastSeq;
    private static @Nullable JsonObject latest;
    private static long receivedMs;
    /** When the frame the latest signal was made from was captured (the game's clock, ms). */
    private static long frameMs;
    private static VisionRules.@Nullable Floor floor;
    private static int minuteSeen;

    private VisionSignal() {
    }

    static void poll() {
        MappedByteBuffer m = VisionStream.mapped();
        if (m == null) {
            return;
        }
        ByteBuffer b = m.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        long s1 = b.getLong(VisionStream.BACK);
        if (s1 == lastSeq || (s1 & 1L) == 1L) {
            return;
        }
        int len = b.getInt(VisionStream.BACK + 8);
        if (len <= 0 || len > VisionStream.BACK_MAX) {
            return;
        }
        byte[] bytes = new byte[len];
        b.get(VisionStream.BACK + 16, bytes);
        if (b.getLong(VisionStream.BACK) != s1) {
            return; // rewritten while read: next tick
        }
        try {
            JsonObject j = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
            latest = j;
            lastSeq = s1;
            receivedMs = System.currentTimeMillis();
            frameMs = j.has("t") ? j.get("t").getAsLong() : receivedMs;
            JsonElement f = j.get("floor");
            if (f != null && f.isJsonObject()) {
                JsonObject o = f.getAsJsonObject();
                floor = new VisionRules.Floor(o.get("x0").getAsInt(), o.get("y0").getAsInt(), o.get("z0").getAsInt(),
                        o.get("size").getAsInt(), o.get("levels").getAsInt(), o.get("cells").getAsString(), frameMs);
            } else {
                floor = null;
            }
        } catch (RuntimeException e) {
            // half a line: next tick
        }
    }

    /** The floor round the player as last seen, or null (no eyes); its own time says how fresh it is. */
    public static VisionRules.@Nullable Floor floor() {
        return VisionStream.isOn() ? floor : null;
    }

    /** How long ago the frame of the latest signal was captured (ms); very long with no eyes. */
    public static long ageMs() {
        return VisionStream.isOn() && latest != null ? System.currentTimeMillis() - frameMs : Long.MAX_VALUE / 2;
    }

    /** Whether the latest fresh signal raised this flag (uw, dark, death, gui, spin, jerk, flicker, stuck). */
    public static boolean seen(String flag) {
        JsonObject j = latest(VisionRules.MAX_AGE_MS + 600L);
        return j != null && j.has(flag) && j.get(flag).isJsonPrimitive() && j.get(flag).getAsBoolean();
    }

    /** A minute's counts the eyes finished since last asked (spins, jerks, flickers, throws, stuck, deaths...), once. */
    public static @Nullable JsonObject newMinute() {
        JsonObject j = latest(5000L);
        if (j == null || !j.has("minute") || !j.get("minute").isJsonObject()) {
            return null;
        }
        JsonObject m = j.getAsJsonObject("minute");
        int id = m.has("id") ? m.get("id").getAsInt() : 0;
        if (id == minuteSeen) {
            return null;
        }
        minuteSeen = id;
        return m;
    }

    private static String modelSaid = "";

    private static String detSaid = "";
    /** For each hostile kind the detector has seen: since when without a break, last when, and how near (metres). */
    private static final java.util.Map<String, double[]> detSeen = new java.util.TreeMap<>();
    private static long detSeq = -1;

    /**
     * The hostile mobs the learned detector (stage 2) sees, as a line ("zombie 6 m, creeper 3 m"), when the kinds seen
     * changed since last asked; else null. "" when none are seen any more. A kind counts once seen for 0.4 s running and
     * stops counting 1.5 s after it was last seen (frame by frame the boxes come and go, and the line flickered).
     */
    public static @Nullable String newDetectorLine() {
        JsonObject j = latest(VisionRules.MAX_AGE_MS + 600L);
        long now = System.currentTimeMillis();
        if (j != null && j.has("det") && j.get("det").isJsonArray() && lastSeq != detSeq) {
            detSeq = lastSeq;
            java.util.Set<String> here = new java.util.HashSet<>();
            for (JsonElement e : j.getAsJsonArray("det")) {
                JsonObject d = e.getAsJsonObject();
                String c = d.get("c").getAsString();
                if (!java.util.Set.of("zombie", "skeleton", "creeper", "spider", "enderman", "drowned").contains(c)) {
                    continue;
                }
                double dist = d.has("d") && !d.get("d").isJsonNull() ? d.get("d").getAsDouble() : 99.0;
                double[] s = detSeen.get(c);
                if (s == null || now - s[1] > 600) {
                    s = new double[] {now, now, dist};
                    detSeen.put(c, s);
                } else if (!here.contains(c)) {
                    s[1] = now;
                    s[2] = dist;
                } else {
                    s[2] = Math.min(s[2], dist);
                }
                here.add(c);
            }
        }
        detSeen.values().removeIf(s -> now - s[1] > 1500);
        java.util.TreeMap<String, Double> near = new java.util.TreeMap<>();
        detSeen.forEach((c, s) -> {
            if (s[1] - s[0] >= 400) {
                near.put(c, s[2]);
            }
        });
        String kinds = String.join(",", near.keySet());
        if (kinds.equals(detSaid)) {
            return null;
        }
        detSaid = kinds;
        StringBuilder b = new StringBuilder();
        near.forEach((c, dist) -> b.append(b.length() == 0 ? "" : ", ").append(c).append(dist < 90 ? String.format(java.util.Locale.ROOT, " %.0f m", dist) : ""));
        return b.toString();
    }

    /** The learned policy's latest keys and turn (tools/vision/bc.py live), if fresh; else null. */
    public static @Nullable JsonObject act(long maxAgeMs) {
        JsonObject j = latest(maxAgeMs);
        return j != null && j.has("act") && j.get("act").isJsonObject() ? j.getAsJsonObject("act") : null;
    }

    /**
     * What the middle brain (tools/vision/vlm.py, a small vision-language model about once a second) now flags, as a
     * line - when it changed since last asked; else null. "" when it flags nothing any more.
     */
    public static @Nullable String newModelLine() {
        JsonObject j = latest(2000L);
        if (j == null || !j.has("vlm") || !j.get("vlm").isJsonObject()) {
            return null;
        }
        JsonObject v = j.getAsJsonObject("vlm");
        StringBuilder b = new StringBuilder();
        for (String flag : new String[] {"underwater", "dark", "death", "menu", "edge", "stuck"}) {
            if (v.has(flag) && v.get(flag).isJsonPrimitive() && v.get(flag).getAsBoolean()) {
                b.append(b.length() == 0 ? "" : ", ").append(flag);
            }
        }
        if (v.has("natural") && v.get("natural").isJsonPrimitive() && !v.get("natural").getAsBoolean()) {
            b.append(b.length() == 0 ? "" : ", ").append("motion not natural");
        }
        if (v.has("mobs") && v.get("mobs").isJsonArray() && !v.getAsJsonArray("mobs").isEmpty()) {
            b.append(b.length() == 0 ? "" : ", ").append("mobs ").append(v.getAsJsonArray("mobs").toString().replace("\"", ""));
        }
        String line = b.toString();
        if (line.equals(modelSaid)) {
            return null;
        }
        modelSaid = line;
        String note = v.has("note") && v.get("note").isJsonPrimitive() ? v.get("note").getAsString() : "";
        return line.isEmpty() ? "" : line + (note.isEmpty() ? "" : " (" + note + ")");
    }

    /** The latest signal, if it came in the last {@code maxAgeMs} and vision is on; else null (no eyes: go by the rest). */
    public static @Nullable JsonObject latest(long maxAgeMs) {
        if (!VisionStream.isOn() || latest == null || System.currentTimeMillis() - receivedMs > maxAgeMs) {
            return null;
        }
        return latest;
    }
}

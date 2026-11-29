package dev.nookworks.gametest;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.IdentityHashMap;
import java.util.Map;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * A table of every block and item of ours, and vanilla's beside them, for an audit of how each sits beside vanilla:
 * its sounds, hardness, the tool it wants, whether it burns, its map colour, what a piston does to it, its tags, an
 * item's components (stack size, fuel, compost, food, tool). Run only on its own: {@code runGameTestServer
 * -PblockAudit -PonlyTests=block_audit} writes {@code build/block_audit.json}; a plain test run does not have it.
 */
final class BlockAudit {
    private BlockAudit() {}

    static void register() {
        String out = System.getProperty("nookworks.blockAudit");
        if (out != null) {
            NookworksGameTests.test("block_audit", helper -> dump(helper, Path.of(out)));
        }
    }

    private static void dump(GameTestHelper helper, Path out) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        Map<SoundType, String> sounds = soundNames();
        JsonArray blocks = new JsonArray();
        for (Block block : BuiltInRegistries.BLOCK) {
            String id = BuiltInRegistries.BLOCK.getKey(block).toString();
            if (!id.startsWith("nookworks:") && !id.startsWith("minecraft:")) {
                continue;
            }
            BlockState state = block.defaultBlockState();
            JsonObject b = new JsonObject();
            b.addProperty("id", id);
            b.addProperty("class", block.getClass().getName());
            SoundType sound = state.getSoundType();
            b.addProperty("sound", sounds.getOrDefault(sound, "custom:" + sound.getBreakSound().getLocation()));
            b.addProperty("hardness", block.defaultDestroyTime());
            b.addProperty("resistance", block.getExplosionResistance());
            b.addProperty("needs_tool", state.requiresCorrectToolForDrops());
            b.addProperty("map_color", state.getMapColor(level, pos).id);
            b.addProperty("push", state.getPistonPushReaction().name());
            b.addProperty("light", state.getLightEmission());
            b.addProperty("flammability", state.getFlammability(level, pos, Direction.UP));
            b.addProperty("fire_spread", state.getFireSpreadSpeed(level, pos, Direction.UP));
            b.addProperty("lava_ignites", state.ignitedByLava());
            b.addProperty("occludes", state.canOcclude());
            b.addProperty("collides", !state.getCollisionShape(level, pos).isEmpty());
            b.addProperty("full_shape", Block.isShapeFullBlock(state.getShape(level, pos)));
            b.addProperty("walkable_path", state.isPathfindable(PathComputationType.LAND));
            b.addProperty("random_ticks", state.isRandomlyTicking());
            b.addProperty("block_entity", state.hasBlockEntity());
            b.addProperty("instrument", state.instrument().getSerializedName());
            b.addProperty("waterloggable", state.hasProperty(BlockStateProperties.WATERLOGGED));
            b.addProperty("replaceable", state.canBeReplaced());
            b.addProperty("friction", block.getFriction());
            b.addProperty("speed_factor", block.getSpeedFactor());
            JsonArray props = new JsonArray();
            state.getProperties().forEach(p -> props.add(p.getName()));
            b.add("properties", props);
            JsonArray tags = new JsonArray();
            block.builtInRegistryHolder().tags().forEach(t -> tags.add(t.location().toString()));
            b.add("tags", tags);
            b.addProperty("loot_table", java.util.Optional.of(block.getLootTable()) // PORT: 1.21.1's is never empty
                    .map(key -> level.getServer().reloadableRegistries().getLootTable(key) == LootTable.EMPTY ? "missing" : key.location().toString())
                    .orElse("none"));
            Item item = block.asItem();
            b.addProperty("item", item == net.minecraft.world.item.Items.AIR ? "" : BuiltInRegistries.ITEM.getKey(item).toString());
            blocks.add(b);
        }
        JsonArray items = new JsonArray();
        for (Item item : BuiltInRegistries.ITEM) {
            String id = BuiltInRegistries.ITEM.getKey(item).toString();
            if (!id.startsWith("nookworks:") && !id.startsWith("minecraft:")) {
                continue;
            }
            ItemStack stack = new ItemStack(item);
            JsonObject i = new JsonObject();
            i.addProperty("id", id);
            i.addProperty("class", item.getClass().getName());
            i.addProperty("components", stack.getComponents().toString());
            JsonArray tags = new JsonArray();
            item.builtInRegistryHolder().tags().forEach(t -> tags.add(t.location().toString()));
            i.add("tags", tags);
            items.add(i);
        }
        JsonObject all = new JsonObject();
        all.add("blocks", blocks);
        all.add("items", items);
        try {
            Files.createDirectories(out.getParent());
            Files.writeString(out, new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(all),
                    StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("could not write " + out, e);
        }
        helper.succeed();
    }

    /** Vanilla's named sound types, by the object each field holds. */
    private static Map<SoundType, String> soundNames() {
        Map<SoundType, String> names = new IdentityHashMap<>();
        for (Field field : SoundType.class.getFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == SoundType.class) {
                try {
                    names.putIfAbsent((SoundType) field.get(null), field.getName());
                } catch (IllegalAccessException e) {
                    // a public field: not reached
                }
            }
        }
        return names;
    }
}

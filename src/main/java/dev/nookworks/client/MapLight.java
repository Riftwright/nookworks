package dev.nookworks.client;

import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import dev.nookworks.Nookworks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.MapRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.renderstate.RegisterRenderStateModifiersEvent;

/**
 * A light on a map in the hand, from one's own marker the way one is facing (the user, 2026-12-29: 「自分の位置の矢印がどちらを
 * 向いているか、すごくわかりにくい。…向いてる方がライト照らしたみたいに表示すればいいと思うんだ」). It turns with one's eyes, where vanilla's
 * marker turns by sixteenths and a moment late. For oneself alone ({@link OwnMarker}); none in the Nether, where a map
 * tells no direction and the markers spin. Off the map it falls from the dot at the map's edge, over the paper and past it:
 * there one knows the way least of all (「自分が地図の範囲の外にいるとき 一番方角わからない」). A player's own setting
 * ({@link NookworksClientConfig#MAP_LIGHT}). {@code MapRendererMixin} draws it.
 */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class MapLight {
    /** The light on one map: where it starts, in pixels of the map, and which way it goes, from the right, down. */
    private record Beam(float x, float y, float ahead) {}

    private static final ContextKey<Beam> BEAM = new ContextKey<>(Nookworks.id("map_light"));
    private static final OwnMarker OWN = new OwnMarker();

    /** The side of its picture, in pixels of the map; the light starts at the middle of its left edge (tools/textures/gen_map_light.py). */
    private static final float SIDE = 40.0F;
    /** Over the map (-0.01) and under its markers (-0.02 and nearer). */
    private static final float DEPTH = -0.015F;

    private MapLight() {}

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            OWN.forget();
        } else {
            OWN.add(player.getX(), player.getZ(), player.getYRot());
        }
    }

    @SubscribeEvent
    static void onLeave(ClientPlayerNetworkEvent.Clone event) {
        for (ItemStack stack : event.getOldPlayer().getInventory()) {
            MapId id = stack.get(DataComponents.MAP_ID);
            MapItemSavedData map = id == null ? null : event.getNewPlayer().level().getMapData(id);
            if (map != null) {
                OWN.leave(map.getDecorations());
            }
        }
    }

    @SubscribeEvent
    static void onRegister(RegisterRenderStateModifiersEvent event) {
        event.registerMapModifier((map, state) -> state.setRenderData(BEAM, beam(map)));
    }

    private static @Nullable Beam beam(MapItemSavedData map) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || player.level().dimension() == Level.NETHER
                || !NookworksClientConfig.SPEC.isLoaded() || !NookworksClientConfig.MAP_LIGHT.get()) {
            return null;
        }
        OWN.here(player.getX(), player.getZ(), player.getYRot());
        MapDecoration own = OWN.on(map.getDecorations(), map.scale);
        return own == null ? null : new Beam(own.x() / 2.0F + 64.0F, own.y() / 2.0F + 64.0F,
                (player.getViewYRot(minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true)) + 90.0F) * Mth.DEG_TO_RAD);
    }

    /** The light over a map just drawn. After every map and marker (the order), so that where two maps are held it covers neither: its depth keeps it under the markers. */
    public static void draw(MapRenderState map, PoseStack pose, SubmitNodeCollector collector, int light) {
        Beam beam = map.getRenderData(BEAM);
        if (beam != null) {
            collector.order(1).submitCustomGeometry(pose, Picture.TYPE, (last, buffer) -> draw(last, buffer, beam, light));
        }
    }

    private static void draw(PoseStack.Pose pose, VertexConsumer buffer, Beam beam, int light) {
        vertex(pose, buffer, beam, 0.0F, 0.0F, light);
        vertex(pose, buffer, beam, 0.0F, 1.0F, light);
        vertex(pose, buffer, beam, 1.0F, 1.0F, light);
        vertex(pose, buffer, beam, 1.0F, 0.0F, light);
    }

    /** A corner of its picture, {@code u} on and {@code v} across. */
    private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, Beam beam, float u, float v, int light) {
        float on = u * SIDE;
        float across = (v - 0.5F) * SIDE;
        float right = Mth.cos(beam.ahead);
        float down = Mth.sin(beam.ahead);
        buffer.addVertex(pose, beam.x + right * on - down * across, beam.y + down * on + right * across, DEPTH).setColor(-1)
                .setUv(u, v).setLight(light);
    }

    /** By itself, as it is not to be made before the game's own. */
    private static final class Picture {
        private static final RenderType TYPE = RenderTypes.text(Nookworks.id("textures/misc/map_light.png"));
    }
}

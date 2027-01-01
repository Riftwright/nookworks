package dev.nookworks.client;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.NookworksNetwork;
import dev.nookworks.feature.BehindFrames;
import dev.nookworks.label.LabelEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * The client's side of what hangs on a block's face. Using a label is using the block it is stuck on - a label on a
 * chest's front must not be in the way of opening the chest; so is using an item frame or a wall sign on something that
 * opens, by {@link BehindFrames}, where the player's settings leave that on. Hitting them does what it always did. (What
 * a label item prints is drawn by its model, client/render/LabelIconRenderer.)
 */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class ClickBehind {
    /** The held button's next click comes four ticks on; one so soon after a click on the frame or the sign itself is that press still. */
    private static final int BEAT = 5;
    /** The frame (its id) or the sign (its place) last clicked itself, and when, by the player's age. */
    private static @Nullable Object clicked;
    private static int clickedAt;

    private ClickBehind() {}

    private static boolean on() {
        return NookworksClientConfig.SPEC.isLoaded() && NookworksClientConfig.OPEN_BEHIND_FRAMES.get();
    }

    @SubscribeEvent
    static void onJoin(ClientPlayerNetworkEvent.LoggingIn event) {
        BehindFrames.set(event.getPlayer().getUUID(), on());
        if (!on()) { // on is what the server takes it for
            ClientPacketDistributor.sendToServer(new NookworksNetwork.OpensBehindFrames(false));
        }
    }

    /** The setting changed, in the settings screen or in its file: the server is told as well. */
    @SubscribeEvent
    static void onConfig(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() != NookworksClientConfig.SPEC) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.player != null && mc.getConnection() != null && BehindFrames.on(mc.player) != on()) {
                BehindFrames.set(mc.player.getUUID(), on());
                ClientPacketDistributor.sendToServer(new NookworksNetwork.OpensBehindFrames(on()));
            }
        });
    }

    /**
     * Fired for each hand before the game decides what a right click is aimed at. With a label under the crosshair,
     * the aim is moved to the block behind it, at the same point of its face, and the game goes on from there as if
     * the block had been clicked - the same checks, the same packets, the same sounds.
     * <p>
     * A label is an entity, and an entity is only in reach within three blocks, a block within four and a half: from
     * further off the game finds the label, finds it out of reach, and makes the click a miss - and the chest behind
     * it, well in reach, would not open. So a miss is looked along again for a label within a block's reach, with
     * nothing else in front of it. An item frame the same.
     */
    @SubscribeEvent
    static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (!event.isUseItem() || mc.player == null || mc.hitResult == null) {
            return;
        }
        HitResult aim = mc.hitResult.getType() == HitResult.Type.MISS ? BehindFrames.hungInBlockReach(mc.player) : mc.hitResult;
        BlockHitResult behind = aim == null ? null : behind(mc.player, event.getHand(), aim);
        if (behind != null) {
            mc.hitResult = behind;
        }
    }

    private static @Nullable BlockHitResult behind(LocalPlayer player, InteractionHand hand, HitResult aim) {
        if (aim instanceof EntityHitResult hit && hit.getEntity() instanceof LabelEntity label) {
            Vec3 onFace = hit.getLocation().relative(label.getDirection(), -LabelEntity.DEPTH);
            return new BlockHitResult(onFace, label.getDirection(), label.getPos(), false);
        }
        if (!on()) {
            return null;
        }
        if (aim instanceof EntityHitResult hit && hit.getEntity() instanceof ItemFrame frame) {
            return unlessHeld(player, frame.getId(), BehindFrames.behindFrame(player, frame, hit.getLocation()));
        }
        return aim instanceof BlockHitResult hit ? unlessHeld(player, hit.getBlockPos(), BehindFrames.behindSign(player, hand, hit)) : null;
    }

    /**
     * {@code behind}, or null in the same press as a click on the frame or the sign itself: the button held a moment too
     * long put something into a frame, and would open the chest behind it as well.
     */
    private static @Nullable BlockHitResult unlessHeld(LocalPlayer player, Object target, @Nullable BlockHitResult behind) {
        int since = player.tickCount - clickedAt;
        if (behind == null || target.equals(clicked) && since >= 0 && since <= BEAT) {
            clicked = target;
            clickedAt = player.tickCount;
            return null;
        }
        return behind;
    }
}

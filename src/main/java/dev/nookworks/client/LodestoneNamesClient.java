package dev.nookworks.client;

import java.util.List;

import dev.nookworks.Nookworks;
import dev.nookworks.NookworksNetwork;
import dev.nookworks.pearl.LodestoneNames;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.LodestoneTracker;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * Asks the server for the names of the lodestones this client meets ({@link LodestoneNames}): whatever a tooltip or a name
 * wanted and did not have, and - before anybody points at them - those the pearls and compasses carried or lying in the
 * open screen point to.
 */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class LodestoneNamesClient {
    /** Ticks between two looks through what the player carries. */
    private static final int LOOK_EVERY = 20;
    private static int ticks;

    private LodestoneNamesClient() {}

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.getConnection() == null
                || !minecraft.getConnection().hasChannel(NookworksNetwork.AskLodestoneNames.TYPE)) {
            return;
        }
        ticks++;
        if (ticks % LOOK_EVERY == 0 && dev.nookworks.feature.Features.enabled("lode_pearl")) {
            for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
                meet(stack);
            }
            meet(player.getOffhandItem());
            for (Slot slot : player.containerMenu.slots) {
                meet(slot.getItem());
            }
        }
        List<GlobalPos> wanted = LodestoneNames.wanted(ticks);
        if (!wanted.isEmpty()) {
            ClientPacketDistributor.sendToServer(new NookworksNetwork.AskLodestoneNames(wanted));
        }
    }

    private static void meet(ItemStack stack) {
        LodestoneTracker tracker = stack.get(DataComponents.LODESTONE_TRACKER);
        if (tracker != null) {
            tracker.target().ifPresent(LodestoneNames::of);
        }
    }
}

package dev.nookworks.port.core;

import dev.nookworks.Nookworks;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * A player's right click on an entity as 26.3's {@code Player.interactOn(entity, hand, location)} makes it, on 1.21.1.
 *
 * <p>26.3 has one call, which asks the entity ({@code interact(player, hand, location)}) and then the item in hand.
 * 1.21.1's client sends the click twice: first {@code entity.interactAt(player, location, hand)}, and only when that
 * does not take the click, {@code player.interactOn(entity, hand)} (the entity's {@code interact}, then the item).
 * Our entities' 26.3 {@code interact} became {@code interactAt} (tx/core.py), so this does what the game does.
 * {@code location} is relative to the entity's position in both versions.
 *
 * <p>26.3 also asks every mod of the one call, by {@code PlayerInteractEvent.EntityInteract}: that is where a claim refuses it
 * and where a Mob Bottle or the shears take it first. 1.21.1 asks by an event of its own before {@code interactAt}, which not
 * every claim mod answers (FTB Chunks hears the first alone), and by {@code EntityInteract} only once the entity has passed:
 * a poster, a hung thing or a Punching Bag was gone by then. So for an entity that is {@link AtAPoint} it is asked first here.
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public final class EntityClicks {
    private EntityClicks() {}

    /** An entity of ours, or an add-on's, that takes a click in {@code interactAt}, where 26.3's takes it in {@code interact}. */
    public interface AtAPoint {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void askFirst(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getTarget() instanceof AtAPoint) {
            InteractionResult told = CommonHooks.onInteractEntity(event.getEntity(), event.getTarget(), event.getHand());
            if (told != null) {
                event.setCanceled(true);
                event.setCancellationResult(told);
            }
        }
    }

    public static InteractionResult interactOn(Player player, Entity entity, InteractionHand hand, Vec3 location) {
        InteractionResult told = CommonHooks.onInteractEntityAt(player, entity, location, hand);
        if (told != null) {
            return told;
        }
        InteractionResult at = entity.interactAt(player, location, hand);
        if (at.consumesAction()) {
            return at;
        }
        return player.interactOn(entity, hand);
    }

    /**
     * 26.3's {@code entity.interact(player, hand, location)} called on the entity itself (the entity's part of a click,
     * not the item's): 1.21.1's {@code interactAt}, then, when that does not take the click, its {@code interact} - where
     * vanilla's entities (an item frame) keep what 26.3 moved into the one call.
     */
    public static InteractionResult interact(Entity entity, Player player, InteractionHand hand, Vec3 location) {
        InteractionResult at = entity.interactAt(player, location, hand);
        if (at.consumesAction()) {
            return at;
        }
        return entity.interact(player, hand);
    }
}

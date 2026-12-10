package dev.nookworks;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;

/**
 * A raised shield blocks only what comes from the way it faces. NeoForge's 26.4.0.0-beta counts a hit from the side or
 * behind as blocked though the shield took nothing off it: vanilla 26.4's {@code BlocksAttacks.resolveBlockedDamage}
 * says "nothing blocked" with an empty Optional, NeoForge's patched {@code LivingEntity.applyItemBlocking} turns that
 * into a block of 0 (its event starts blocked), and {@code hurtServer} counts any block as blocked. So the holder takes
 * the whole hit yet hears the shield instead of being shown the hurt, is hardly pushed back (the block's pull towards
 * the attacker takes most of the knock off: 0.15 for 0.4, measured by Nook of the Dead; the attacker is not moved), an
 * axe from behind can disable the shield, and a projectile in the back gives "Not Today, Thank You". In 26.3, and in
 * vanilla 26.4, a hit the shield took nothing from is not blocked, and so it is again here, for every attack and every
 * mob - the series' stopgap (Nook Arms found it for its bullets, 2026-12-09), kept until NeoForge's 26.4 release mends
 * it (the author, 2026-12-08: work round NeoForge's faults until its public 26.4, and watch). Last of all, so another
 * mod's own decision about the block is left as it is unless it left the block at nothing.
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public final class ShieldBlockStopgap {
    private ShieldBlockStopgap() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onShieldBlock(LivingShieldBlockEvent event) {
        if (event.getBlocked() && event.getOriginalBlockedDamage() <= 0.0F && event.getBlockedDamage() <= 0.0F) {
            event.setBlocked(false);
        }
    }
}

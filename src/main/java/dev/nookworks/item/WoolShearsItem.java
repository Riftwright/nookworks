package dev.nookworks.item;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.mixin.MobAccessor;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.IShearable;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.dispenser.DispenseBehavior;

/**
 * Fine Shears (上質なハサミ; the id stays wool_shears): spring shears with brass handles, vanilla's shears made better
 * (the user, 2026-11-30: 「上質ハサミはバニラのハサミの上位互換として機能するように設計したい。バニラのハサミでできることは全部
 * できる（リード外す以外）」). Everything vanilla's shears do, they do - leaves, cobwebs, wool and vines mined and dropped,
 * pumpkins carved, beehives harvested, tripwire disarmed, mooshrooms, snow golems, bogged and the rest shorn, saddles and
 * armor taken off, tied loads untied, a growing plant's tip trimmed, the same in a dispenser - but never cut or let go a
 * lead. On top: more uses (320 to vanilla's 238); a sheep on a lead shorn with the lead left on, and now and then a wool
 * more ({@link #BONUS_ODDS}, Fortune rolling again a level); a vine cut so it stops spreading
 * ({@link dev.nookworks.feature.TrimmedVines}, theirs alone); a Hanging Planter or hung glow berries stopped, as any
 * shears do.
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public class WoolShearsItem extends ShearsItem {
    /** Each roll for a wool more comes up one time in this many. */
    public static final int BONUS_ODDS = 3;

    public WoolShearsItem(Properties properties) {
        super(properties);
    }

    /** Fortune goes on them, by anvil and at the enchanting table, besides what vanilla's shears take. */
    @Override
    public boolean supportsEnchantment(ItemStack stack, Holder<Enchantment> enchantment) {
        return enchantment.is(Enchantments.FORTUNE) || super.supportsEnchantment(stack, enchantment);
    }

    @Override
    public boolean isPrimaryItemFor(ItemStack stack, Holder<Enchantment> enchantment) {
        return enchantment.is(Enchantments.FORTUNE) || super.isPrimaryItemFor(stack, enchantment);
    }

    /** How many wool more a shearing gives with {@code fortune}: one roll, and one more a level, each at one in {@link #BONUS_ODDS}. */
    public static int bonus(RandomSource random, int fortune) {
        int more = 0;
        for (int roll = 0; roll <= fortune; roll++) {
            if (random.nextInt(BONUS_ODDS) == 0) {
                more++;
            }
        }
        return more;
    }

    /**
     * Shears {@code sheep} with {@code shears} as vanilla does - its own wool, by its shearing loot table - and the wool
     * more on top, dropped as vanilla drops wool. Whatever it is leashed by is left alone. False if it has no wool to
     * give (shorn already, or a lamb). The shears are not worn here: whoever uses them does that.
     */
    public static boolean shear(ServerLevel level, Sheep sheep, @Nullable Player player, ItemStack shears) {
        BlockPos pos = sheep.blockPosition();
        if (!sheep.isShearable(player, shears, level, pos)) {
            return false;
        }
        List<ItemStack> drops = new ArrayList<>(sheep.onSheared(player, shears, level, pos));
        if (!drops.isEmpty()) {
            var fortune = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.FORTUNE);
            int more = bonus(sheep.getRandom(), EnchantmentHelper.getItemEnchantmentLevel(fortune, shears));
            for (int i = 0; i < more; i++) {
                drops.add(drops.getFirst().copyWithCount(1));
            }
        }
        for (ItemStack drop : drops) {
            sheep.spawnShearedDrop(level, pos, drop);
        }
        sheep.gameEvent(GameEvent.SHEAR, player);
        return true;
    }

    /** A lead is on {@code entity}, or tied to it (a mob it leads, a fence knot's mobs). */
    static boolean leashed(Entity entity) {
        return entity instanceof Leashable leashable && leashable.isLeashed() || !Leashable.leashableLeashedTo(entity).isEmpty();
    }

    /**
     * A click with them on a mob or other entity, before the game's own handling of it. A sheep with wool is shorn here,
     * whatever leads it. Anything else with a lead on it or tied to it is done here too, as vanilla's click would do it
     * but for its first step, which cuts the lead (and an empty-handed one, which lets a mob you lead go): its saddle,
     * harness, carpet or armor taken off, else it shorn, else nothing - the lead stays, and the click ends there (the
     * other hand not tried). With no lead about, the game's own handling is vanilla's shears', which these are.
     */
    // low, as the Mob Bottle's capture is: the shearing is done in here, so a claim mod listening at the usual priority
    // is heard first
    @SubscribeEvent(priority = EventPriority.LOW)
    static void onInteract(PlayerInteractEvent.EntityInteract event) {
        ItemStack stack = event.getItemStack();
        Entity target = event.getTarget();
        Player player = event.getEntity();
        Level level = event.getLevel();
        InteractionHand hand = event.getHand();
        if (hand == InteractionHand.MAIN_HAND && stack.isEmpty() && player.getOffhandItem().getItem() instanceof WoolShearsItem
                && leashed(target) && hasWork(target, player, player.getOffhandItem(), level)
                && !(player.isSecondaryUseActive() && dev.nookworks.rope.ChestVehicles.isTied(target))) { // untied by the bare hand
            // the Fine Shears in the other hand get their turn: the empty hand's click would let a mob you lead go first
            // (r26: a led sheep walked off, its wool on), as the tied loads' shears do
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.PASS);
            return;
        }
        if (!(stack.getItem() instanceof WoolShearsItem) || dev.nookworks.rope.ChestVehicles.isTied(target)) {
            return; // a vehicle's tied chest is ChestVehicles' to untie
        }
        if (target instanceof Sheep sheep && sheep.isShearable(player, stack, level, sheep.blockPosition())) {
            event.setCanceled(true);
            if (level instanceof ServerLevel server) {
                shear(server, sheep, player, stack);
                stack.hurtAndBreak(1, player, hand);
                event.setCancellationResult(InteractionResult.SUCCESS_SERVER);
            } else {
                event.setCancellationResult(InteractionResult.SUCCESS);
            }
            return;
        }
        if (!leashed(target)) {
            return;
        }
        event.setCanceled(true);
        // nothing to do on a mob you lead, or on a fence's knot, is still the end of the click: a pass would have the
        // client try the other hand, and an empty one lets go a mob you lead (seen in the agent client, 2026-11-30) or
        // takes the knot's mobs. On anything else - a wandering trader with his llamas, a boat tied up, a horse on a post
        // - the other hand gets its turn, to trade, board or ride, as with any other item; no lead is cut (r26: the
        // trader could not be traded with, shears in hand)
        boolean held = target instanceof net.minecraft.world.entity.decoration.LeashFenceKnotEntity
                || target instanceof Leashable leashable && leashable.getLeashHolder() == player;
        InteractionResult result = held ? InteractionResult.CONSUME : InteractionResult.PASS;
        if (target instanceof Mob mob && !player.isSecondaryUseActive() && ((MobAccessor) mob).nookworks$canShearEquipment(player)
                && ((MobAccessor) mob).nookworks$attemptToShearEquipment(player, hand, stack)) {
            result = InteractionResult.SUCCESS;
        } else if (target instanceof IShearable shearable && shearable.isShearable(player, stack, level, target.blockPosition())) {
            BlockPos pos = target.blockPosition();
            List<ItemStack> drops = shearable.onSheared(player, stack, level, pos);
            if (level instanceof ServerLevel server) {
                drops.forEach(drop -> shearable.spawnShearedDrop(server, pos, drop));
                stack.hurtAndBreak(1, player, hand.asEquipmentSlot());
            }
            target.gameEvent(GameEvent.SHEAR, player);
            result = InteractionResult.SUCCESS;
        }
        event.setCancellationResult(result);
    }

    /** Whether the Fine Shears {@code shears} have something to do to {@code target}: wool, equipment, or a shearing. */
    static boolean hasWork(Entity target, Player player, ItemStack shears, Level level) {
        return target instanceof Sheep sheep && sheep.isShearable(player, shears, level, sheep.blockPosition())
                || target instanceof Mob mob && ((MobAccessor) mob).nookworks$canShearEquipment(player)
                || target instanceof IShearable shearable && shearable.isShearable(player, shears, level, target.blockPosition());
    }

    /**
     * From a dispenser, what vanilla's shears do from one, leads left on: a block's harvest by shears (another mod's,
     * through NeoForge), a full beehive's honeycomb, a cut flower from a planted one (dev.nookworks.decor.CutFlowers),
     * then the first entity in front that can be shorn - a sheep with the wool more, a mooshroom, a tied load - where
     * vanilla's cut the first lead they find instead.
     */
    public static final class Dispense implements DispenseBehavior {
        public static final Dispense INSTANCE = new Dispense();
        public static final MapCodec<Dispense> MAP_CODEC = MapCodec.unit(INSTANCE);

        private Dispense() {}

        @Override
        public MapCodec<Dispense> codec() {
            return MAP_CODEC;
        }

        @Override
        public DispenseResult execute(BlockSource source, ItemStack stack) {
            ServerLevel level = source.level();
            Direction facing = source.state().getValue(DispenserBlock.FACING);
            BlockPos pos = source.pos().relative(facing);
            boolean done = CommonHooks.tryDispenseShearsHarvestBlock(source, stack, level, pos) || shearBeehive(level, stack, pos)
                    || dev.nookworks.decor.CutFlowers.cut(level, pos, null, facing.getOpposite()) || shearEntity(level, pos, stack);
            if (!done) {
                return DispenseResult.failure();
            }
            stack.hurtAndBreak(1, level, null, item -> {});
            return DispenseResult.success(stack);
        }

        private static boolean shearBeehive(ServerLevel level, ItemStack stack, BlockPos pos) {
            BlockState state = level.getBlockState(pos);
            if (!state.is(BlockTags.BEEHIVES) || !(state.getBlock() instanceof BeehiveBlock hive)
                    || !state.hasProperty(BeehiveBlock.HONEY_LEVEL) || state.getValue(BeehiveBlock.HONEY_LEVEL) < BeehiveBlock.MAX_HONEY_LEVELS) {
                return false;
            }
            level.playSound(null, pos, ModSounds.WOOL_SHEARS_COMB.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
            BeehiveBlock.dropHoneycomb(level, stack, state, level.getBlockEntity(pos), null, pos);
            hive.releaseBeesAndResetHoneyLevel(level, state, pos, null, BeehiveBlockEntity.BeeReleaseStatus.BEE_RELEASED);
            level.gameEvent(null, GameEvent.SHEAR, pos);
            return true;
        }

        private static boolean shearEntity(ServerLevel level, BlockPos pos, ItemStack stack) {
            for (Entity entity : level.getEntitiesOfClass(Entity.class, new AABB(pos), EntitySelector.NO_SPECTATORS)) {
                if (entity instanceof Sheep sheep) {
                    if (shear(level, sheep, null, stack)) {
                        return true;
                    }
                } else if (entity instanceof IShearable shearable && shearable.isShearable(null, stack, level, pos)) {
                    shearable.onSheared(null, stack, level, pos).forEach(drop -> shearable.spawnShearedDrop(level, pos, drop));
                    level.gameEvent(null, GameEvent.SHEAR, pos);
                    return true;
                }
            }
            return false;
        }
    }
}

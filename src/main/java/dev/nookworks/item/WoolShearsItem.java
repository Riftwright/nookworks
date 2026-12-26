package dev.nookworks.item;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.OptionalDispenseItemBehavior;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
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
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.IShearable;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Fine Shears (上質なハサミ; the id stays wool_shears): spring shears with brass handles, vanilla's shears made better
 * (the user, 2026-11-30: 「上質ハサミはバニラのハサミの上位互換として機能するように設計したい。バニラのハサミでできることは全部
 * できる（リード外す以外）」). Everything vanilla's shears do, they do - leaves, cobwebs, wool and vines mined and dropped,
 * pumpkins carved, beehives harvested, tripwire disarmed, mooshrooms, snow golems, bogged and the rest shorn, a wolf's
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

    /** What mends them in an anvil (26.3: the properties' repairable). */
    public static final net.minecraft.tags.TagKey<Item> REPAIRS =
            net.minecraft.tags.TagKey.create(Registries.ITEM, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("c", "ingots/brass"));

    public WoolShearsItem(Properties properties) {
        super(properties);
    }

    /** Mended with brass (1.21.1 has no repairable property: the item says). */
    @Override
    public boolean isValidRepairItem(ItemStack stack, ItemStack repair) {
        return repair.is(REPAIRS);
    }

    /** As 26.3's enchantable(10) (1.21.1 has no enchantable property: the item says). */
    @Override
    public int getEnchantmentValue() {
        return 10;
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

    /** How far round a mob or a knot the mobs on its leads are looked for (PORT: 26.3 asks vanilla, within 32 blocks' box). */
    private static final double LEAD = 16.0;

    /** A lead is on {@code entity}, or tied to it (a mob it leads, a fence knot's mobs). */
    static boolean leashed(Entity entity) {
        return entity instanceof Leashable leashable && leashable.isLeashed() || !entity.level().getEntities(entity,
                entity.getBoundingBox().inflate(LEAD), other -> other instanceof Leashable tied && tied.getLeashHolder() == entity).isEmpty();
    }

    /**
     * A click with them on a mob or other entity, before the game's own handling of it. A sheep with wool is shorn here,
     * whatever leads it. Anything else with a lead on it or tied to it is done here too, as vanilla's click would do it
     * but for its first step, which lets a mob you lead go: its armor taken off (PORT: a wolf's), else it shorn, else nothing - the lead stays, and the click ends there (the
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
                stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
                event.setCancellationResult(InteractionResult.SUCCESS); // 26.3: SUCCESS_SERVER, the server's swing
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
        if (armorOff(target, player)) {
            if (!level.isClientSide()) {
                takeArmor((Wolf) target, player, hand, stack);
            }
            result = InteractionResult.SUCCESS;
        } else if (target instanceof IShearable shearable && shearable.isShearable(player, stack, level, target.blockPosition())) {
            BlockPos pos = target.blockPosition();
            List<ItemStack> drops = shearable.onSheared(player, stack, level, pos);
            if (level instanceof ServerLevel server) {
                drops.forEach(drop -> shearable.spawnShearedDrop(server, pos, drop));
                stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
            }
            target.gameEvent(GameEvent.SHEAR, player);
            result = InteractionResult.SUCCESS;
        }
        event.setCancellationResult(result);
    }

    /**
     * Whether shears take the armor off {@code target}, clicked by {@code player}.
     * PORT: what vanilla's shears take off a mob in 1.21.1 is a wolf's armor, for its owner alone (26.3: a saddle, harness,
     * carpet or armor, asked of the mob itself); done here as the wolf's own click does it, which a lead you hold it by
     * never lets it come to.
     */
    private static boolean armorOff(Entity target, Player player) {
        return target instanceof Wolf wolf && wolf.isTame() && wolf.isOwnedBy(player) && wolf.hasArmor()
                && (player.isCreative() || !EnchantmentHelper.has(wolf.getBodyArmorItem(), EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE));
    }

    private static void takeArmor(Wolf wolf, Player player, InteractionHand hand, ItemStack shears) {
        shears.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
        wolf.playSound(SoundEvents.ARMOR_UNEQUIP_WOLF);
        ItemStack armor = wolf.getBodyArmorItem();
        wolf.setBodyArmorItem(ItemStack.EMPTY);
        wolf.spawnAtLocation(armor);
    }

    /** Whether the Fine Shears {@code shears} have something to do to {@code target}: wool, equipment, or a shearing. */
    static boolean hasWork(Entity target, Player player, ItemStack shears, Level level) {
        return target instanceof Sheep sheep && sheep.isShearable(player, shears, level, sheep.blockPosition())
                || armorOff(target, player)
                || target instanceof IShearable shearable && shearable.isShearable(player, shears, level, target.blockPosition());
    }

    @SubscribeEvent
    static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> DispenserBlock.registerBehavior(ModItems.WOOL_SHEARS.get(), new Dispense()));
    }

    /**
     * From a dispenser, what vanilla's shears do from one, leads left on: a block's harvest by shears (another mod's,
     * through NeoForge), a full beehive's honeycomb, a cut flower from a planted one (dev.nookworks.decor.CutFlowers),
     * then the first entity in front that can be shorn - a sheep with the wool more, a mooshroom, a tied load - where
     * vanilla's cut the first lead they find instead.
     */
    static final class Dispense extends OptionalDispenseItemBehavior {
        @Override
        protected ItemStack execute(BlockSource source, ItemStack stack) {
            ServerLevel level = source.level();
            Direction facing = source.state().getValue(DispenserBlock.FACING);
            BlockPos pos = source.pos().relative(facing);
            boolean done = CommonHooks.tryDispenseShearsHarvestBlock(source, stack, level, pos) || shearBeehive(level, stack, pos)
                    || dev.nookworks.decor.CutFlowers.cut(level, pos, null, facing.getOpposite()) || shearEntity(level, pos, stack);
            this.setSuccess(done);
            if (done) {
                stack.hurtAndBreak(1, level, null, item -> {});
            }
            return stack;
        }

        private static boolean shearBeehive(ServerLevel level, ItemStack stack, BlockPos pos) {
            BlockState state = level.getBlockState(pos);
            if (!state.is(BlockTags.BEEHIVES) || !(state.getBlock() instanceof BeehiveBlock hive)
                    || !state.hasProperty(BeehiveBlock.HONEY_LEVEL) || state.getValue(BeehiveBlock.HONEY_LEVEL) < BeehiveBlock.MAX_HONEY_LEVELS) {
                return false;
            }
            level.playSound(null, pos, ModSounds.WOOL_SHEARS_COMB.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
            BeehiveBlock.dropHoneycomb(level, pos);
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

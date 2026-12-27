package dev.nookworks.quench;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

import dev.nookworks.Nookworks;
import dev.nookworks.block.Clicks;
import dev.nookworks.oil.OilFluids;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModDataComponents;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModOil;
import dev.nookworks.rope.HeldClick;
import net.minecraft.core.BlockPos;
import net.minecraft.core.cauldron.CauldronInteraction;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCookingSerializer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import dev.nookworks.port.transfer.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.fluids.RegisterCauldronFluidContentEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.fluids.capability.templates.EmptyFluidHandler;
import dev.nookworks.port.transfer.ResourceHandler;
import dev.nookworks.port.transfer.ItemResource;
import dev.nookworks.port.transfer.SnapshotJournal;
import dev.nookworks.port.transfer.Transaction;
import dev.nookworks.port.transfer.TransactionContext;
import org.jspecify.annotations.Nullable;
import dev.nookworks.port.core.BlockFlags;

/**
 * Tempering Velarium (the user, 2026-10-12: "焼き入れがいいな。ただし、鍋でやるのは無理がありるから、大釜とか使わせたい";
 * "赤熱したベラリウムは熱くて手では持てない。ので、ホッパーやディスペンサーで大釜に入れる必要がある。しかも熱いうちに入れなければ
 * いけないので、時間制限がある"). A Velarium Ingot heated in a furnace, blast furnace or Electric Furnace comes out red-hot,
 * one at a time; it burns a hand that takes it and is dropped, and cannot be picked up while it glows. Fed into a
 * cauldron of vegetable oil within {@link #HOT_TICKS} - by a hopper, a dropper, a dispenser, or falling in - it is
 * quenched into a Tempered Velarium Ingot, a level of the oil spent. Cooled first, it is a plain ingot again: heat it
 * again. It lies in the cauldron, which takes no other, until a hopper draws it out or a hand takes it (the user,
 * 2026-12-27: 「大釜は機械じゃないじゃん。ホッパーとかロングホッパーで吸い出すカタチにするのが自然だよね？」; until then it went
 * into a container under the cauldron, or onto its rim).
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public final class Quenching {
    /** A hand burnt on a red-hot ingot: fire (fire resistance stops it), through any armour, with a death message of its own. */
    public static final ResourceKey<DamageType> BURN = ResourceKey.create(Registries.DAMAGE_TYPE, Nookworks.id("red_hot_ingot"));

    /** How long a red-hot ingot stays hot enough to temper: half a minute, time for a hopper line, not for a walk. */
    public static final int HOT_TICKS = 600;

    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, Nookworks.MODID);
    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<HeatingRecipe>> HEATING =
            SERIALIZERS.register("heating", () -> new SimpleCookingSerializer<>(HeatingRecipe::new, 200));
    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<BlastHeatingRecipe>> BLAST_HEATING =
            SERIALIZERS.register("blast_heating", () -> new SimpleCookingSerializer<>(BlastHeatingRecipe::new, 100));

    /** What a bucket, a hopper and the rest do with a cauldron of oil (registered under nookworks:vegetable_oil). */
    // PORT: 26.3's Dispatcher registered by event is 1.21.1's InteractionMap, which registers itself by its name
    public static final CauldronInteraction.InteractionMap OIL = CauldronInteraction.newInteractionMap(Nookworks.id("vegetable_oil").toString());

    /** The time the ingot came out of the fire, from the server's clock; with none, a creative copy, it counts as hot. */
    public static ItemStack stamp(ItemStack stack, long now) {
        stack.set(ModDataComponents.HEATED_AT.get(), now);
        return stack;
    }

    /**
     * Whether {@code stack}, whatever it is, carries a heating stamp still within {@link #HOT_TICKS}: an add-on's red-hot
     * ingot heated by our recipes as ours is (nookTechnology's steel). The fire turns it away while it is hot, as it
     * turns ours away (r21, 2026-11-06: a loop through a furnace kept a red-hot steel ingot hot for ever).
     */
    public static boolean stampedHot(ItemStack stack, long now) {
        Long heated = stack.get(ModDataComponents.HEATED_AT.get());
        return heated != null && now - heated < HOT_TICKS;
    }

    public static boolean isHot(ItemStack stack, long now) {
        if (!stack.is(ModItems.RED_HOT_VELARIUM_INGOT.get())) {
            return false;
        }
        Long heated = stack.get(ModDataComponents.HEATED_AT.get());
        return heated == null || now - heated < HOT_TICKS;
    }

    /** Ticks a red-hot ingot has left before it is too cool to temper; 0 once it is. */
    public static long heatLeft(ItemStack stack, long now) {
        Long heated = stack.get(ModDataComponents.HEATED_AT.get());
        return heated == null ? HOT_TICKS : Math.max(0, HOT_TICKS - (now - heated));
    }

    /** What a red-hot ingot is once it has cooled in the air. */
    public static ItemStack cooled(ItemStack stack) {
        return new ItemStack(ModItems.VELARIUM_INGOT.get(), stack.getCount());
    }

    /** What lies in the cauldron {@code state}: empty for none, and for a block that is no cauldron of oil. */
    public static ItemStack lyingIn(BlockState state) {
        if (!state.is(ModBlocks.VEGETABLE_OIL_CAULDRON.get())) {
            return ItemStack.EMPTY;
        }
        return switch (state.getValue(OilCauldronBlock.INGOT)) {
            case NONE -> ItemStack.EMPTY;
            case TEMPERED, TEMPERED_DRY -> new ItemStack(ModItems.TEMPERED_VELARIUM_INGOT.get());
            case PLAIN -> new ItemStack(ModItems.VELARIUM_INGOT.get());
        };
    }

    /** A cauldron of oil's item handler: takes a red-hot ingot, one at a time, and gives what came of it. */
    public static ResourceHandler<ItemResource> handler(Level level, BlockPos pos) {
        return BATHS.computeIfAbsent(level, l -> new HashMap<>()).computeIfAbsent(pos.immutable(), p -> new Bath(level, p));
    }

    /**
     * One bath per cauldron, so a transaction reaching it from two faces (a pipe network's) sees what the other has
     * spent (r14 re-check: two handlers each spent the last level). Forgotten when the cauldron goes, with its level.
     */
    private static final Map<Level, Map<BlockPos, Bath>> BATHS = java.util.Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * A bath holds its level, so its level's entry would never go from the weak map: every bath is forgotten with its
     * level, and all of them when the server stops (r15: a world closed stayed in memory, one more with each opened).
     */
    @SubscribeEvent
    static void onLevelUnload(LevelEvent.Unload event) {
        BATHS.remove(event.getLevel());
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        BATHS.clear();
    }

    static void forget(Level level, BlockPos pos) {
        Map<BlockPos, Bath> baths = BATHS.get(level);
        if (baths != null) {
            baths.remove(pos);
        }
    }

    /**
     * One slot: a red-hot ingot goes in while nothing lies there, and what came of it is drawn out, from any side. Both are
     * worked out in the transaction as the state the cauldron would be in, and done on commit: the state set, and for a
     * quench the hiss and the steam. A simulated one (a pipe trying first) changes nothing. The cauldron is read from the
     * block each time: a handler another mod caches outlives any number of quenches, fillings and drainings by others
     * (r14: a cached one put back oil they had spent).
     */
    private static final class Bath implements ResourceHandler<ItemResource> {
        private final Level level;
        private final BlockPos pos;

        /** What this transaction has made of the cauldron so far; {@code state} null while it is as it stands. */
        private record Pending(@Nullable BlockState state, boolean quenched) {
            static final Pending NOTHING = new Pending(null, false);
        }

        private Pending pending = Pending.NOTHING;
        private final SnapshotJournal<Pending> journal = new SnapshotJournal<>() {
            @Override
            protected Pending createSnapshot() {
                return Bath.this.pending;
            }

            @Override
            protected void revertToSnapshot(Pending snapshot) {
                Bath.this.pending = snapshot;
            }

            @Override
            protected void onRootCommit(Pending original) {
                Bath.this.commit();
            }
        };

        Bath(Level level, BlockPos pos) {
            this.level = level;
            this.pos = pos;
        }

        /** The cauldron as this transaction has left it so far. */
        private BlockState state() {
            return this.pending.state() != null ? this.pending.state() : this.level.getBlockState(this.pos);
        }

        /** Whether a red-hot ingot can go in: oil in the cauldron, and nothing lying in it. */
        private boolean free() {
            BlockState state = this.state();
            return state.is(ModBlocks.VEGETABLE_OIL_CAULDRON.get()) && state.getValue(OilCauldronBlock.INGOT) == OilCauldronBlock.Ingot.NONE;
        }

        @Override
        public int size() {
            return 1;
        }

        @Override
        public ItemResource getResource(int index) {
            return ItemResource.of(lyingIn(this.state()));
        }

        @Override
        public long getAmountAsLong(int index) {
            return lyingIn(this.state()).getCount();
        }

        /** Room for one, asked of nothing in particular (a hopper asks so before it tries) as of a red-hot ingot. */
        @Override
        public long getCapacityAsLong(int index, ItemResource resource) {
            return this.state().is(ModBlocks.VEGETABLE_OIL_CAULDRON.get()) && (resource.isEmpty() || this.isValid(index, resource)) ? 1 : 0;
        }

        @Override
        public boolean isValid(int index, ItemResource resource) {
            return resource.is(ModItems.RED_HOT_VELARIUM_INGOT.get()) && this.state().is(ModBlocks.VEGETABLE_OIL_CAULDRON.get());
        }

        @Override
        public int insert(int index, ItemResource resource, int amount, TransactionContext transaction) {
            if (amount <= 0 || !this.isValid(index, resource) || !this.free()) {
                return 0;
            }
            boolean hot = isHot(resource.toStack(1), this.level.getGameTime());
            BlockState state = this.state();
            int oil = state.getValue(LayeredCauldronBlock.LEVEL);
            BlockState after = !hot ? state.setValue(OilCauldronBlock.INGOT, OilCauldronBlock.Ingot.PLAIN)
                    : oil > 1 ? state.setValue(LayeredCauldronBlock.LEVEL, oil - 1).setValue(OilCauldronBlock.INGOT, OilCauldronBlock.Ingot.TEMPERED)
                            : state.setValue(OilCauldronBlock.INGOT, OilCauldronBlock.Ingot.TEMPERED_DRY);
            this.journal.updateSnapshots(transaction);
            this.pending = new Pending(after, this.pending.quenched() || hot);
            return 1;
        }

        @Override
        public int extract(int index, ItemResource resource, int amount, TransactionContext transaction) {
            BlockState state = this.state();
            ItemStack lying = lyingIn(state);
            if (amount <= 0 || lying.isEmpty() || !resource.matches(lying)) {
                return 0;
            }
            this.journal.updateSnapshots(transaction);
            this.pending = new Pending(OilCauldronBlock.oil(state) == 0 ? Blocks.CAULDRON.defaultBlockState()
                    : state.setValue(OilCauldronBlock.INGOT, OilCauldronBlock.Ingot.NONE), this.pending.quenched());
            return 1;
        }

        private void commit() {
            Pending now = this.pending;
            this.pending = Pending.NOTHING;
            if (now.state() == null || !(this.level instanceof ServerLevel server)) {
                return;
            }
            BlockState before = server.getBlockState(this.pos);
            if (!before.is(ModBlocks.VEGETABLE_OIL_CAULDRON.get())) {
                // something else stands there by now: that stays, and what went in lies on it
                if (now.state().is(ModBlocks.VEGETABLE_OIL_CAULDRON.get()) && !lyingIn(now.state()).isEmpty()) {
                    putOut(server, this.pos, lyingIn(now.state()));
                }
                return;
            }
            if (!now.state().is(before.getBlock()) && !lyingIn(before).isEmpty()) {
                // drawn out of the last of the oil: the ingot is gone already, not left behind by the block that goes
                server.setBlock(this.pos, before.setValue(OilCauldronBlock.INGOT, OilCauldronBlock.Ingot.NONE), BlockFlags.UPDATE_SKIP_ON_PLACE);
            }
            server.setBlockAndUpdate(this.pos, now.state());
            server.gameEvent(GameEvent.BLOCK_CHANGE, this.pos, GameEvent.Context.of(now.state()));
            if (now.quenched()) {
                server.playSound(null, this.pos, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.8F, 1.4F);
                server.sendParticles(ParticleTypes.LARGE_SMOKE, this.pos.getX() + 0.5, this.pos.getY() + 1.0, this.pos.getZ() + 0.5,
                        8, 0.2, 0.1, 0.2, 0.02);
            }
        }
    }

    /** Sets {@code stack} on the rim of the cauldron at {@code pos}, or where it stood. */
    static void putOut(ServerLevel level, BlockPos pos, ItemStack stack) {
        ItemEntity entity = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, stack, 0, 0.15, 0);
        entity.setDefaultPickUpDelay();
        level.addFreshEntity(entity);
    }

    /** Takes what lies in the cauldron at {@code pos} out of it, as a hopper would; empty where nothing does. */
    public static ItemStack take(Level level, BlockPos pos) {
        ItemStack lying = lyingIn(level.getBlockState(pos));
        if (!lying.isEmpty()) {
            try (Transaction transaction = Transaction.openRoot()) {
                if (handler(level, pos).extract(0, ItemResource.of(lying), 1, transaction) == 1) {
                    transaction.commit();
                    return lying;
                }
            }
        }
        return ItemStack.EMPTY;
    }

    /** A click on a cauldron with an ingot in it: into the player's inventory, an empty hand staying free for the next. */
    static void takeByHand(Level level, BlockPos pos, Player player) {
        ItemStack taken = take(level, pos);
        if (taken.isEmpty()) {
            return;
        }
        if (!(player instanceof FakePlayer)) { // a machine that clicks has no button to hold
            HeldClick.mark(player);
        }
        boolean empty = player.getMainHandItem().isEmpty();
        boolean room = !player.hasInfiniteMaterials() || player.getInventory().getFreeSlot() >= 0; // without any, creative has it vanish
        if (!room || !player.getInventory().add(taken)) {
            player.drop(taken, false);
        } else if (empty) {
            dev.nookworks.cooking.TrayBlock.keepHandEmpty(player.getInventory());
        }
        // the sound of a thing picked up, as when it lay on the rim
        level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.2F, 1.4F + level.getRandom().nextFloat() * 0.8F);
    }

    /** Puts one red-hot ingot of {@code stack} into the oil at {@code pos}; true, and the stack one smaller, if it went. */
    public static boolean dip(Level level, BlockPos pos, ItemStack stack) {
        if (!level.getBlockState(pos).is(ModBlocks.VEGETABLE_OIL_CAULDRON.get()) || stack.isEmpty()) {
            return false;
        }
        try (Transaction transaction = Transaction.openRoot()) {
            if (handler(level, pos).insert(ItemResource.of(stack), 1, transaction) == 1) {
                transaction.commit();
                stack.shrink(1);
                return true;
            }
        }
        return false;
    }

    // ---- registration ----

    @EventBusSubscriber(modid = Nookworks.MODID)
    static final class Registration {
        /**
         * The press that took the ingot, held on: over the oil, or the bare cauldron its last level left, it does no more. A water
         * bucket in hand was poured over the oil, and a block set down against the cauldron.
         */
        @SubscribeEvent
        static void heldOn(PlayerInteractEvent.RightClickBlock event) {
            if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) {
                return;
            }
            BlockState state = event.getLevel().getBlockState(event.getPos());
            if ((state.is(Blocks.CAULDRON) || state.is(ModBlocks.VEGETABLE_OIL_CAULDRON.get()) && lyingIn(state).isEmpty()) && HeldClick.repeats(player)) {
                event.setCancellationResult(Clicks.REFUSED);
                event.setCanceled(true);
                player.containerMenu.sendAllDataToRemote(); // the client, which cannot know, has used it up already
            }
        }

        // PORT: 26.3 fills the dispatchers in RegisterCauldronInteractionEvent; 1.21.1 has no such event, so the maps are
        // filled at common setup (setup below), "to all" being every map 1.21.1 knows by then
        static void interactions() {
            // a bucket of oil fills any cauldron, as a bucket of water or lava does; an empty bucket takes a full one back
            CauldronInteraction fill = (state, level, pos, player, hand, held) -> CauldronInteraction.emptyBucket(
                    level, pos, player, hand, held,
                    ModBlocks.VEGETABLE_OIL_CAULDRON.get().defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3), SoundEvents.BUCKET_EMPTY);
            for (CauldronInteraction.InteractionMap map : CauldronInteraction.INTERACTIONS.values()) {
                map.map().put(ModOil.VEGETABLE_OIL_BUCKET.get(), fill);
            }
            CauldronInteraction.addDefaultInteractions(OIL.map());
            OIL.map().put(Items.BUCKET, (state, level, pos, player, hand, held) -> CauldronInteraction.fillBucket(state, level, pos, player, hand,
                    held, new ItemStack(ModOil.VEGETABLE_OIL_BUCKET.get()), s -> s.getValue(LayeredCauldronBlock.LEVEL) == 3, SoundEvents.BUCKET_FILL));
            // in creative a red-hot ingot can be held: dipped by hand
            OIL.map().put(ModItems.RED_HOT_VELARIUM_INGOT.get(), (state, level, pos, player, hand, held) ->
                    level.isClientSide() || dip(level, pos, held) ? ItemInteractionResult.SUCCESS : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION);
        }

        /** Pipes and tanks fill and drain it as they would a cauldron of water: a bucket's worth, three levels. */
        @SubscribeEvent
        static void fluid(RegisterCauldronFluidContentEvent event) {
            event.register(ModBlocks.VEGETABLE_OIL_CAULDRON.get(), OilFluids.SOURCE.get(), 1000, LayeredCauldronBlock.LEVEL);
        }

        @SubscribeEvent
        static void capabilities(RegisterCapabilitiesEvent event) {
            event.registerBlock(Capabilities.Item.BLOCK, (level, pos, state, be, side) -> handler(level, pos),
                    ModBlocks.VEGETABLE_OIL_CAULDRON.get());
        }

        /**
         * With only an ingot left in it, it holds no liquid and takes none: NeoForge's cauldron handler reads a third of a
         * bucket off its level. Before that one, which every cauldron of a liquid has.
         */
        @SubscribeEvent(priority = EventPriority.HIGHEST)
        static void dry(RegisterCapabilitiesEvent event) {
            // PORT: on 21.1's own capability, where its cauldron handler is; one on ours would keep the bridge
            // (TransferBridges) from asking that one when there is oil, and other mods' pipes would never ask it
            event.registerBlock(net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.BLOCK, (level, pos, state, be, side) ->
                    OilCauldronBlock.oil(state) == 0 ? EmptyFluidHandler.INSTANCE : null, ModBlocks.VEGETABLE_OIL_CAULDRON.get());
        }

        @SubscribeEvent
        static void setup(FMLCommonSetupEvent event) {
            event.enqueueWork(() -> {
                DispenserBlock.registerBehavior(ModItems.RED_HOT_VELARIUM_INGOT.get(), new Dispense());
                interactions();
            });
        }

        private Registration() {}
    }

    /** A dispenser facing a cauldron of oil dips the ingot in, and waits while it cannot; facing anything else, throws it. */
    static final class Dispense extends DefaultDispenseItemBehavior {
        @Override
        protected ItemStack execute(BlockSource source, ItemStack stack) {
            BlockPos front = source.pos().relative(source.state().getValue(DispenserBlock.FACING));
            if (source.level().getBlockState(front).is(ModBlocks.VEGETABLE_OIL_CAULDRON.get())) {
                dip(source.level(), front, stack);
                return stack;
            }
            return super.execute(source, stack);
        }
    }

    /** A red-hot ingot on the ground is not picked up while it glows (survival; creative players take what they like). */
    @SubscribeEvent
    static void pickup(ItemEntityPickupEvent.Pre event) {
        ItemStack stack = event.getItemEntity().getItem();
        if (isHot(stack, event.getItemEntity().level().getGameTime()) && !event.getPlayer().isCreative()) {
            event.setCanPickup(TriState.FALSE);
        }
    }

    /** The block a red-hot ingot dropped into it falls in: quenched there as if a hopper had fed it. */
    static void fallenIn(Level level, BlockPos pos, ItemEntity entity) {
        ItemStack stack = entity.getItem();
        if (!level.isClientSide() && stack.is(ModItems.RED_HOT_VELARIUM_INGOT.get()) && dip(level, pos, stack) && stack.isEmpty()) {
            entity.discard();
        }
    }

    private Quenching() {}
}

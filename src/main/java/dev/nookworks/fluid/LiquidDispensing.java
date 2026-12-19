package dev.nookworks.fluid;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.jspecify.annotations.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import dev.nookworks.Nookworks;
import dev.nookworks.experience.Move;
import dev.nookworks.feature.DrawRights;
import dev.nookworks.mercury.MercuryBucketItem;
import dev.nookworks.mercury.MercuryHandler;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModOil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DispenseBehavior;
import net.minecraft.core.dispenser.DispenseBehaviorIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.SoundActions;
import net.neoforged.neoforge.event.ModifyDefaultComponentsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/**
 * Buckets and bottles in a dispenser (the user, 2026-11-10: 「ディスペンサーに液体入りバケツ入れたら、レッドストーンで水みたい
 * に出したり戻したりできたら楽しいな」; and 「ディスペンサーに空の瓶とか入れてタンクに向けて置いておく→RS信号入れたら、瓶詰に
 * してディスペンサーのインベントリに戻す」):
 * <ul>
 * <li>a bucket of any of our liquids pours it out in front, as a water bucket does - a pool of oil, of mercury, of liquid
 * experience - and an empty bucket takes a pool of ours back up, as vanilla's takes water (vanilla's own pickup);</li>
 * <li>facing anything that holds liquid - a Copper Tank, a cauldron, a machine, another mod's tank - a filled bucket or
 * bottle pours into it, the empty one kept in the dispenser, and an empty bucket or glass bottle is filled from it, the
 * filled one put back into the dispenser (dropped in front when it is full). A bucket takes a bucket, a bottle a
 * quarter ({@link Bottles}); what will not go in or come out stays in the dispenser, which clicks as when empty;</li>
 * <li>the Mercury Bucket, which no fluid handler takes, pours into a Mercury Tank or machine in front and fills an
 * empty cauldron with mercury; an empty bucket draws a bucket of mercury from them.</li>
 * </ul>
 * Vanilla's water and lava buckets, empty bucket, glass bottle and Water Bottle keep their own behaviour wherever no
 * liquid holder stands in front. Nothing moves across a claim's edge, into or out of what stands there or poured out
 * there ({@link DrawRights#mayReach}: asked about as the player who set the dispenser down, or as nobody).
 * <p>
 * Since 26.4 a dispenser does with an item what the item's {@code minecraft:dispense_behavior} names: a list of
 * behaviours in the datapack registry of that name, each tried in turn until one acts. Ours is one behaviour type,
 * {@code nookworks:liquid_dispensing} ({@link Pour}), and the lists that use it are ours
 * ({@code data/nookworks/dispense_behavior/liquid_*.json}): vanilla's own lists are left as they are, and the items -
 * vanilla's five and our buckets and bottles - are pointed at ours when the game sets items' default components
 * ({@link #components}). The lists for vanilla's items go on to vanilla's list of the same name when nothing in front
 * holds liquid, whatever a pack has made of it.
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public final class LiquidDispensing {
    public static final int BUCKET = 1_000;

    /** A bucket of ours or an add-on's: into what holds liquid in front, else poured out there, else thrown out. */
    public static final ResourceKey<List<DispenseBehavior>> LIQUID_BUCKET = list("liquid_bucket");
    /** A bottle {@link Bottles} knows: into what holds liquid in front, else thrown out as any item. */
    public static final ResourceKey<List<DispenseBehavior>> LIQUID_BOTTLE = list("liquid_bottle");
    /** Vanilla's, wrapped: into what holds liquid in front, else vanilla's list of the same name. */
    private static final ResourceKey<List<DispenseBehavior>> FILLED_BUCKET = list("liquid_filled_bucket");
    private static final ResourceKey<List<DispenseBehavior>> EMPTY_BUCKET = list("liquid_empty_bucket");
    private static final ResourceKey<List<DispenseBehavior>> GLASS_BOTTLE = list("liquid_glass_bottle");
    private static final ResourceKey<List<DispenseBehavior>> POTION = list("liquid_potion");

    /** Given ours by {@link #bucket} and {@link #bottle}; read when items' components are set, at every world load. */
    private static final Set<Item> BUCKETS = ConcurrentHashMap.newKeySet();
    private static final Set<Item> BOTTLES = ConcurrentHashMap.newKeySet();

    private LiquidDispensing() {}

    private static ResourceKey<List<DispenseBehavior>> list(String name) {
        return ResourceKey.create(Registries.DISPENSE_BEHAVIOR, Nookworks.id(name));
    }

    @SubscribeEvent
    static void registerType(RegisterEvent event) {
        event.register(Registries.DISPENSE_BEHAVIOR_TYPE, Nookworks.id("liquid_dispensing"), () -> Pour.CODEC);
    }

    @SubscribeEvent
    static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(LiquidDispensing::giveOurs);
    }

    private static void giveOurs() {
        for (Item bucket : List.of(ModOil.VEGETABLE_OIL_BUCKET.get(), ModOil.BIODIESEL_BUCKET.get(), ModOil.METHANOL_BUCKET.get(),
                ModOil.WOOD_VINEGAR_BUCKET.get(), ModItems.EXPERIENCE_BUCKET.get(), ModItems.MERCURY_BUCKET.get())) {
            bucket(bucket);
        }
        for (Item bottle : Bottles.all()) {
            bottle(bottle);
        }
    }

    /**
     * The items' dispenser behaviour: vanilla's five pointed at our lists that wrap theirs; the buckets and bottles given
     * ours by {@link #bucket} and {@link #bottle} at ours, unless they name a list of their own.
     */
    @SubscribeEvent
    static void components(ModifyDefaultComponentsEvent event) {
        dispensed(event, Items.WATER_BUCKET, DispenseBehaviorIds.FILLED_BUCKET, FILLED_BUCKET);
        dispensed(event, Items.LAVA_BUCKET, DispenseBehaviorIds.FILLED_BUCKET, FILLED_BUCKET);
        dispensed(event, Items.BUCKET, DispenseBehaviorIds.EMPTY_BUCKET, EMPTY_BUCKET);
        dispensed(event, Items.GLASS_BOTTLE, DispenseBehaviorIds.GLASS_BOTTLE, GLASS_BOTTLE);
        dispensed(event, Items.POTION, DispenseBehaviorIds.POTION, POTION);
        event.modifyMatching((item, components) -> BUCKETS.contains(item) && noneOfItsOwn(components, true),
                (components, context, item) -> components.set(DataComponents.DISPENSE_BEHAVIOR, context.getOrThrow(LIQUID_BUCKET)));
        event.modifyMatching((item, components) -> BOTTLES.contains(item) && noneOfItsOwn(components, false),
                (components, context, item) -> components.set(DataComponents.DISPENSE_BEHAVIOR, context.getOrThrow(LIQUID_BOTTLE)));
    }

    /**
     * {@code item} pointed at our {@code list}, which goes on to vanilla's {@code vanilla} - only while the item still has
     * vanilla's own list: another mod that gave it a behaviour of its own before us keeps it (26.3 wrapped whatever the
     * item had; a mod setting it after us wins, as one registering after us did in 26.3).
     */
    private static void dispensed(ModifyDefaultComponentsEvent event, Item item, ResourceKey<List<DispenseBehavior>> vanilla,
            ResourceKey<List<DispenseBehavior>> list) {
        event.modifyMatching((it, components) -> it == item && vanillas(components, vanilla),
                (components, context, it) -> components.set(DataComponents.DISPENSE_BEHAVIOR, context.getOrThrow(list)));
    }

    /** Whether an item's dispenser behaviour is still vanilla's {@code vanilla} list (or none at all). */
    public static boolean vanillas(DataComponentGetter components, ResourceKey<List<DispenseBehavior>> vanilla) {
        Holder<List<DispenseBehavior>> behaviour = components.get(DataComponents.DISPENSE_BEHAVIOR);
        return behaviour == null || behaviour.is(vanilla);
    }

    /**
     * Whether an item's dispenser behaviour is only what every item gets ({@code minecraft:default}: equip a sulfur cube,
     * else throw it out) or, for a bucket, vanilla's filled bucket's, which ours goes on to.
     */
    private static boolean noneOfItsOwn(DataComponentGetter components, boolean bucket) {
        Holder<List<DispenseBehavior>> behaviour = components.get(DataComponents.DISPENSE_BEHAVIOR);
        return behaviour == null || behaviour.is(DispenseBehaviorIds.DEFAULT) || bucket && behaviour.is(DispenseBehaviorIds.FILLED_BUCKET);
    }

    /**
     * Gives {@code bucket} (a {@link BucketItem} of a liquid: ours, or an add-on's) the dispenser behaviour of ours: into
     * what holds liquid in front, else poured out there as a water bucket is ({@link #LIQUID_BUCKET}). Unless it has a
     * behaviour of its own: a {@code minecraft:dispense_behavior} other than vanilla's default or filled-bucket list.
     * Main thread, at setup; it takes effect as the game sets items' components, when a world loads.
     */
    public static void bucket(Item bucket) {
        BUCKETS.add(bucket);
    }

    /** As {@link #bucket}, for a bottle {@link Bottles} knows: into what holds liquid in front, else thrown out as any item. */
    public static void bottle(Item bottle) {
        BOTTLES.add(bottle);
    }

    /** What happened: the stack the dispenser keeps, and whether it went (a click) or failed (the empty click). */
    private record Done(ItemStack stack, boolean ok) {}

    /**
     * Into or out of what holds liquid in front ({@code nookworks:liquid_dispensing}). When nothing there does, the list
     * goes on to its next behaviour, or first to {@code otherwise} (a list of its own, vanilla's for vanilla's items).
     * {@code pour_out_within_claims}: a filled bucket is not poured out in the open across a claim's edge either (ours;
     * vanilla's own buckets are vanilla's to pour).
     */
    public record Pour(boolean pourOutWithinClaims, Optional<Holder<List<DispenseBehavior>>> otherwise) implements DispenseBehavior {
        public static final MapCodec<Pour> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.BOOL.optionalFieldOf("pour_out_within_claims", false).forGetter(Pour::pourOutWithinClaims),
                DispenseBehavior.CODEC.optionalFieldOf("otherwise").forGetter(Pour::otherwise)
        ).apply(i, Pour::new));

        @Override
        public DispenseResult execute(BlockSource source, ItemStack stack) {
            if (!dev.nookworks.feature.Features.enabled("dispenser_liquids")) {
                // a world without this (the parts list): as if nothing in front held liquid, vanilla's bucket or bottle
                return this.otherwise.map(list -> tryEach(list.value(), source, stack)).orElse(DispenseResult.failure());
            }
            Done done = handle(source, stack);
            BlockPos front = source.pos().relative(source.state().getValue(DispenserBlock.FACING));
            if (done == null && this.pourOutWithinClaims && stack.getItem() instanceof BucketItem bucket && bucket.getContent() != Fluids.EMPTY
                    && source.level().isLoaded(front) && !DrawRights.mayReach(source.level(), source.pos(), source.blockEntity(), front, null)) {
                done = new Done(stack, false); // a bucket of ours poured out over a claim's edge: not
            }
            if (done == null) {
                return this.otherwise.map(list -> tryEach(list.value(), source, stack)).orElse(DispenseResult.failure());
            }
            source.level().levelEvent(done.ok() ? 1000 : 1001, source.pos(), 0);
            if (done.ok()) {
                source.level().levelEvent(2000, source.pos(), source.state().getValue(DispenserBlock.FACING).get3DDataValue());
            }
            return done.ok() ? DispenseResult.success(done.stack()) : DispenseResult.stoppingFailure();
        }

        // the clicks and the puff: played above for what this does (none for a refusal but the empty click, as before),
        // and by each of `otherwise` for what that does

        @Override
        public void playSuccessSound(BlockSource source) {}

        @Override
        public void playFailureSound(BlockSource source) {}

        @Override
        public void playAnimation(BlockSource source, Direction direction) {}

        @Override
        public MapCodec<Pour> codec() {
            return CODEC;
        }
    }

    /** {@code behaviours} tried in turn, as a dispenser tries an item's list: the first that acts, with its sounds. */
    private static DispenseBehavior.DispenseResult tryEach(List<DispenseBehavior> behaviours, BlockSource source, ItemStack stack) {
        Direction facing = source.state().getValue(DispenserBlock.FACING);
        for (DispenseBehavior behaviour : behaviours) {
            DispenseBehavior.DispenseResult result = behaviour.execute(source, stack);
            if (result.shouldStop()) {
                behaviour.playAnimation(source, facing);
                if (result instanceof DispenseBehavior.DispenseResult.Success) {
                    behaviour.playSuccessSound(source);
                } else {
                    behaviour.playFailureSound(source);
                }
                return result;
            }
        }
        return DispenseBehavior.DispenseResult.failure();
    }

    /** {@code stack} less the one used, with {@code remainder} put back into the dispenser (or out in front when it is full). */
    private static ItemStack consume(BlockSource source, ItemStack stack, ItemStack remainder) {
        return DispenseBehavior.consumeWithRemainder(source, stack, remainder) instanceof DispenseBehavior.DispenseResult.Success(ItemStack left)
                ? left : stack;
    }

    /** Into or out of what holds liquid in front; null when nothing there does (the rest of the list's turn). */
    private static @Nullable Done handle(BlockSource source, ItemStack stack) {
        ServerLevel level = source.level();
        Direction facing = source.state().getValue(DispenserBlock.FACING);
        BlockPos front = source.pos().relative(facing);
        if (!level.isLoaded(front)) {
            return null;
        }
        BlockEntity there = level.getBlockEntity(front);
        if (stack.getItem() instanceof MercuryBucketItem || stack.is(Items.BUCKET) && holdsMercury(level, front, there)) {
            return mercury(source, stack, front, there);
        }
        ResourceHandler<FluidResource> handler = level.getCapability(Capabilities.Fluid.BLOCK, front, facing.getOpposite());
        if (handler == null) {
            return null;
        }
        boolean bucket = stack.getItem() instanceof BucketItem;
        Fluid poured = stack.getItem() instanceof BucketItem filled ? filled.getContent() : Bottles.fluidOf(stack);
        if (poured != null && poured != Fluids.EMPTY) {
            if (!stack.is(Items.POTION) || poured == Fluids.WATER) {
                return pour(source, stack, handler, front, there, poured, bucket ? BUCKET : Bottles.AMOUNT, bucket);
            }
            return null; // a potion of something else: vanilla's
        }
        if (stack.is(Items.BUCKET) || stack.is(Items.GLASS_BOTTLE)) {
            return draw(source, stack, handler, front, there, stack.is(Items.BUCKET));
        }
        return null;
    }

    private static Done pour(BlockSource source, ItemStack stack, ResourceHandler<FluidResource> handler, BlockPos front,
            @Nullable BlockEntity there, Fluid fluid, int amount, boolean bucket) {
        ServerLevel level = source.level();
        if (!DrawRights.mayReach(level, source.pos(), source.blockEntity(), front, there)
                || !Move.insertExactly(handler, FluidResource.of(fluid), amount)) {
            return new Done(stack, false);
        }
        SoundEvent sound = bucket ? fluid.getSound(SoundActions.BUCKET_EMPTY) : SoundEvents.BOTTLE_EMPTY;
        if (sound != null) {
            level.playSound(null, front, sound, SoundSource.BLOCKS, 1.0F, 1.0F);
        }
        level.gameEvent(null, GameEvent.FLUID_PLACE, front);
        return new Done(consume(source, stack, new ItemStack(bucket ? Items.BUCKET : Items.GLASS_BOTTLE)), true);
    }

    private static Done draw(BlockSource source, ItemStack stack, ResourceHandler<FluidResource> handler, BlockPos front,
            @Nullable BlockEntity there, boolean bucket) {
        ServerLevel level = source.level();
        if (!DrawRights.mayReach(level, source.pos(), source.blockEntity(), front, there)) {
            return new Done(stack, false);
        }
        int amount = bucket ? BUCKET : Bottles.AMOUNT;
        for (int i = 0; i < handler.size(); i++) {
            FluidResource resource = handler.getResource(i);
            if (resource.isEmpty() || handler.getAmountAsLong(i) < amount) {
                continue;
            }
            Fluid fluid = resource.getFluid();
            ItemStack filled = bucket ? new ItemStack(BuiltInRegistries.ITEM.getValue(fluid.getBucket().identifier())) : Bottles.filled(fluid);
            if (filled.isEmpty() || filled.is(Items.AIR) || !resource.isComponentsPatchEmpty()) {
                continue;
            }
            try (Transaction tx = Transaction.openRoot()) {
                if (handler.extract(resource, amount, tx) != amount) {
                    continue;
                }
                tx.commit();
            }
            SoundEvent sound = bucket ? fluid.getPickupSound().orElse(null) : SoundEvents.BOTTLE_FILL;
            if (sound != null) {
                level.playSound(null, front, sound, SoundSource.BLOCKS, 1.0F, 1.0F);
            }
            level.gameEvent(null, GameEvent.FLUID_PICKUP, front);
            return new Done(consume(source, stack, filled), true);
        }
        return new Done(stack, false);
    }

    /**
     * Whether an empty bucket at {@code front} draws mercury: a mercury cauldron, or a Mercury Tank or machine with a
     * bucket of it to give (one with none - a Retort between charges - is left to its fluid handler, its wood vinegar).
     */
    private static boolean holdsMercury(ServerLevel level, BlockPos front, @Nullable BlockEntity there) {
        return level.getBlockState(front).is(ModBlocks.MERCURY_CAULDRON.get())
                || there instanceof MercuryHandler tank && tank.drainMercury(BUCKET, true) == BUCKET;
    }

    /** The Mercury Bucket into a Mercury Tank or machine, or an empty cauldron; an empty bucket back out of them. */
    private static @Nullable Done mercury(BlockSource source, ItemStack stack, BlockPos front, @Nullable BlockEntity there) {
        ServerLevel level = source.level();
        BlockState state = level.getBlockState(front);
        boolean full = stack.getItem() instanceof MercuryBucketItem;
        boolean held = there instanceof MercuryHandler || full && state.is(Blocks.CAULDRON) || !full && state.is(ModBlocks.MERCURY_CAULDRON.get());
        if (held && !DrawRights.mayReach(level, source.pos(), source.blockEntity(), front, there)) {
            return new Done(stack, false);
        }
        if (there instanceof MercuryHandler tank) {
            boolean moved = (full ? tank.fillMercury(BUCKET, true) == BUCKET && tank.fillMercury(BUCKET, false) == BUCKET
                    : tank.drainMercury(BUCKET, true) == BUCKET && tank.drainMercury(BUCKET, false) == BUCKET);
            if (!moved) {
                return new Done(stack, false);
            }
            there.setChanged();
        } else if (full && state.is(Blocks.CAULDRON)) {
            level.setBlockAndUpdate(front, LiquidCauldrons.full(ModBlocks.MERCURY_CAULDRON.get()));
        } else if (!full && state.is(ModBlocks.MERCURY_CAULDRON.get())) {
            if (state.getValue(LayeredCauldronBlock.LEVEL) != 3) {
                return new Done(stack, false);
            }
            level.setBlockAndUpdate(front, Blocks.CAULDRON.defaultBlockState());
        } else {
            return null; // in the open: poured out as a pool, as any bucket
        }
        level.playSound(null, front, full ? SoundEvents.BUCKET_EMPTY_LAVA : SoundEvents.BUCKET_FILL_LAVA, SoundSource.BLOCKS, 1.0F, 1.2F);
        level.gameEvent(null, full ? GameEvent.FLUID_PLACE : GameEvent.FLUID_PICKUP, front);
        return new Done(consume(source, stack, new ItemStack(full ? Items.BUCKET : ModItems.MERCURY_BUCKET.get())), true);
    }
}

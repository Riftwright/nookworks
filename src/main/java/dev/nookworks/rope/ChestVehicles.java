package dev.nookworks.rope;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import dev.nookworks.Nookworks;
import dev.nookworks.block.Clicks;
import dev.nookworks.carry.CarriedBlock;
import dev.nookworks.carry.CarriedLook;
import dev.nookworks.feature.Permission;
import dev.nookworks.port.transfer.EmptyResourceHandler;
import dev.nookworks.port.transfer.VanillaInventoryCodeHooks;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModSounds;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import dev.nookworks.port.storage.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.GameRules;
import dev.nookworks.port.storage.TagValueInput;
import dev.nookworks.port.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.items.wrapper.EmptyItemHandler;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.minecraft.world.entity.LivingEntity;
import dev.nookworks.port.storage.ValueIO;

/**
 * A chest boat's or a chest minecart's chest tied up with rope, craned out, and let down into a boat or minecart (the
 * user, 2026-12-18: 「クレーンのように上に持ち上げるイメージだった」, 「今の仕様の延長線上でどうだろ」, 「ロープでボートに乗せるのも
 * 面白いね」, 「チェスト付きトロッコもできると面白いかも」). As a block is tied ({@link TiedLoads}), and only up and down, as
 * every load goes - sideways is the add-on's (the user: 横に置くなら「普通のチェストもロープで横に動かせないとおかしい」):
 * <ul>
 * <li>Sneak and use Rope on the boat or cart: its chest is tied where it rides, one rope used. Tied, it does not open
 * and no hopper or pipe reaches it. Sneak with an empty hand, or use shears (a dispenser's too), to untie it.</li>
 * <li>A Rope let down to just over the tied chest ties on to it; while it is, the boat or cart stays where it is, its
 * chest under the rope's end, as on a lead.</li>
 * <li>That rope pulled up by hand lifts the chest out as a Tied Load, with all it held, the boat or cart left a plain
 * one, its riders and lead kept.</li>
 * <li>The other way, a tied chest - one plain chest, as the game's chest boats and carts carry - hung on a Rope and let
 * down onto a plain boat or minecart goes into it: a chest boat or chest minecart, the chest still tied, the rope tied
 * on. Not into a boat with both seats taken, nor a cart someone rides.</li>
 * </ul>
 * The chest's name and the like, which a vehicle's chest has no place for, are kept with the vehicle ({@link #EXTRA})
 * and given back when it is lifted out.
 * PORT: 1.21.1 has no lead or shears sounds of their own: the leash knot's and the sheep's, as for a load ({@link TiedLoads}).
 * <p>
 * Both ways are open to an add-on's carrier without any rope ({@link #takeOut}, {@link #putIn}, {@link #mayTakeOut(ServerLevel,
 * Entity, Player)}, {@link #mayPutIn}): nookTechnology's Hand Truck (the user, 2026-12-18); the rope's stand on the same.
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public final class ChestVehicles {
    private ChestVehicles() {}

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, Nookworks.MODID);

    /** Whether a vehicle's chest is tied, and the end of the Rope tied on to it, if one is. */
    public record Tied(boolean tied, Optional<BlockPos> rope) {
        public static final Tied NONE = new Tied(false, Optional.empty());
        static final MapCodec<Tied> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Codec.BOOL.fieldOf("tied").forGetter(Tied::tied),
                BlockPos.CODEC.optionalFieldOf("rope").forGetter(Tied::rope)).apply(instance, Tied::new));
        static final StreamCodec<ByteBuf, Tied> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Tied::tied,
                ByteBufCodecs.optional(BlockPos.STREAM_CODEC), Tied::rope,
                Tied::new);
    }

    /** Saved and sent to clients (the rope drawn round the chest, the boat held under the rope where it is steered). */
    public static final Supplier<AttachmentType<Tied>> TIED = ATTACHMENT_TYPES.register("tied_chest",
            () -> AttachmentType.builder(() -> Tied.NONE).serialize(Tied.CODEC.codec(), tied -> tied.tied()).sync(Tied.STREAM_CODEC).build());

    /**
     * What a chest let down into a vehicle had besides its items (its name, a lock, another mod's data), for the vehicle's
     * chest has no place for it: given back to the chest lifted out. Server only.
     */
    public static final Supplier<AttachmentType<CompoundTag>> EXTRA = ATTACHMENT_TYPES.register("chest_extra",
            () -> AttachmentType.builder(() -> new CompoundTag()).serialize(CompoundTag.CODEC.fieldOf("data").codec(), tag -> !tag.isEmpty()).build());

    /** How high over a vehicle's position its chest's middle is, and how far behind (a boat's chest rides at the back). */
    private static final double BOAT_CHEST_UP = 0.5625;
    private static final double RAFT_CHEST_UP = 0.88;
    private static final double BOAT_CHEST_BACK = 0.5;
    private static final double CART_CHEST_UP = 0.7;
    /** How many stacks one chest holds. */
    private static final int CHESTFUL = 27;

    /** What a chest's own data carries that is not its items (the rest goes with the vehicle, {@link #EXTRA}). */
    private static final List<String> NOT_EXTRA = List.of("id", "x", "y", "z", "Items", "LootTable", "LootTableSeed");
    /** What a vehicle's save says that its swap must not copy: the new one's own id, the chest, riders, the lead. */
    private static final List<String> NOT_COPIED = List.of("UUID", "Items", "LootTable", "LootTableSeed", "Passengers", "leash");

    // ---- what is what ----

    /** A vehicle carrying a plain chest: a chest boat or raft (ours, vanilla's, another mod's), a chest minecart. */
    public static boolean holdsChest(Entity entity) {
        return entity instanceof ChestBoat || entity instanceof MinecartChest;
    }

    public static boolean isTied(Entity entity) {
        return holdsChest(entity) && tiedOf(entity).tied();
    }

    /** The end of the rope tied on to {@code entity}'s chest, if one is. */
    public static Optional<BlockPos> rope(Entity entity) {
        return holdsChest(entity) ? tiedOf(entity).rope() : Optional.empty();
    }

    /** As it is, none set on it by asking (getData would set the default on every vehicle asked about). */
    private static Tied tiedOf(Entity entity) {
        Tied tied = entity.getExistingDataOrNull(TIED);
        return tied == null ? Tied.NONE : tied;
    }

    /** A vehicle a chest could be let down into: a plain boat or raft, a plain minecart. */
    public static boolean carriesNoChest(Entity entity) {
        return entity instanceof Boat && !(entity instanceof ChestBoat) || entity instanceof Minecart;
    }

    /**
     * Where the middle of {@code vehicle}'s chest is, or would be: at a boat's back, as its model draws it (BoatModel's
     * chest, RaftModel's higher), over a cart's middle, as its renderer draws the chest it carries.
     */
    public static Vec3 chestMiddle(Entity vehicle) {
        if (vehicle instanceof Boat boat) {
            double up = boat.getVariant().isRaft() ? RAFT_CHEST_UP : BOAT_CHEST_UP; // PORT: 1.21.1's raft is a boat's wood
            float yaw = vehicle.getYRot() * Mth.DEG_TO_RAD;
            return vehicle.position().add(BOAT_CHEST_BACK * Mth.sin(yaw), up, -BOAT_CHEST_BACK * Mth.cos(yaw));
        }
        return vehicle.position().add(0, CART_CHEST_UP, 0);
    }

    /** The cell {@code vehicle}'s chest is in, or would be in. */
    public static BlockPos chestCell(Entity vehicle) {
        return BlockPos.containing(chestMiddle(vehicle));
    }

    /**
     * The same vehicle with a chest ({@code withChest}) or without: a minecart's is vanilla's; a boat's is found by name,
     * as vanilla, Nookworks and most mods name them ({@code boat}, {@code chest_boat}; {@code dawnwood_boat},
     * {@code dawnwood_chest_boat}; a raft so too). Null when there is none. PORT: vanilla's is one boat for every wood, which
     * wood it is goes over with its data ({@link #swap}).
     */
    public static @Nullable EntityType<?> counterpart(Entity vehicle, boolean withChest) {
        if (vehicle instanceof Minecart || vehicle instanceof MinecartChest) {
            return withChest ? net.minecraft.world.entity.EntityType.CHEST_MINECART : net.minecraft.world.entity.EntityType.MINECART;
        }
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType());
        String path = id.getPath();
        String other = null;
        for (String kind : List.of("boat", "raft")) {
            boolean chested = named(path, "chest_" + kind);
            if (withChest && named(path, kind) && !chested) {
                other = path.substring(0, path.length() - kind.length()) + "chest_" + kind;
            } else if (!withChest && chested) {
                other = path.substring(0, path.length() - ("chest_" + kind).length()) + kind;
            }
        }
        if (other == null) {
            return null;
        }
        return BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath(id.getNamespace(), other)).orElse(null);
    }

    /** Whether {@code path} is {@code kind}, or ends in it as a word of its own. */
    private static boolean named(String path, String kind) {
        return path.equals(kind) || path.endsWith("_" + kind);
    }

    /** Whether {@code chestVehicle} holds what one chest does: another mod's holding more would lose the rest, craned out. */
    private static boolean holdsAChestful(Entity chestVehicle) {
        return chestVehicle instanceof ContainerEntity box && box.getContainerSize() == CHESTFUL;
    }

    /** One plain chest, as a vehicle carries: not a large chest, a trapped chest, a barrel or anything else. */
    static boolean isPlainChest(CarriedLook look) {
        return look.parts().size() == 1 && isPlainChest(look.state());
    }

    static boolean isPlainChest(CarriedBlock carried) {
        return carried.parts().size() == 1 && isPlainChest(carried.state());
    }

    private static boolean isPlainChest(BlockState state) {
        return state.is(Blocks.CHEST) && state.getValue(ChestBlock.TYPE) == ChestType.SINGLE;
    }

    // ---- the chest out of a vehicle and into one, by any carrier (the rope below, an add-on's) ----

    /**
     * Whether {@code actor} (a player, a machine's fake player, or null for nobody known) may take {@code vehicle}'s chest
     * out of it without a rope: a chest vehicle with a plain one to become, its chest not tied ({@link #isTied}: untied
     * first), and theirs to take, asked where the chest is. A player is told why not. However much it holds, as for a
     * chest tied up: a carrier that makes an item of it asks its size itself ({@link CarriedBlock#MAX_BYTES}).
     */
    public static boolean mayTakeOut(ServerLevel level, Entity vehicle, @Nullable Player actor) {
        return allowed(actor, whyNotOut(level, vehicle, actor));
    }

    /**
     * Takes {@code vehicle}'s chest out of it: one plain chest with its items (or its loot table, still to open), its name
     * and lock, its front to {@code actor}; the vehicle made a plain one where it stands, its riders, lead and name kept.
     * Asks again what {@link #mayTakeOut(ServerLevel, Entity, Player)} asks, saying nothing. Empty, nothing changed, when it
     * may not be or the world refused the plain one. No sound: the carrier plays its own, as for {@code Carrying.take}.
     */
    public static Optional<CarriedBlock> takeOut(ServerLevel level, Entity vehicle, @Nullable Player actor) {
        return whyNotOut(level, vehicle, actor) == null ? out(level, vehicle, actor) : Optional.empty();
    }

    /**
     * Whether {@code actor} (or null) may put {@code chest} into {@code vehicle}: one plain chest, into a boat or minecart
     * that has a chest version, with a seat for it (not a boat with both taken, nor a cart someone rides), and where they
     * may place, asked - on the server - where its chest will be. A player is told why not.
     */
    public static boolean mayPutIn(Level level, Entity vehicle, CarriedBlock chest, @Nullable Player actor) {
        Component why = whyNotIn(vehicle, isPlainChest(chest));
        if (why == null && level instanceof ServerLevel server) {
            why = whyNotThere(server, vehicle, actor);
        }
        return allowed(level.isClientSide() ? null : actor, why);
    }

    /**
     * Puts {@code chest} into {@code vehicle}: the vehicle made its chest version where it stands, holding what the chest
     * held (its loot table still to open, or its items), the chest's name and lock kept with it for the chest taken out
     * again; not tied. Asks again what {@link #mayPutIn} asks, saying nothing. False, nothing changed - {@code chest} still
     * the carrier's - when it may not be or the world refused the chest version. No sound: the carrier plays its own.
     */
    public static boolean putIn(ServerLevel level, Entity vehicle, CarriedBlock chest, @Nullable Player actor) {
        return whyNotIn(vehicle, isPlainChest(chest)) == null && whyNotThere(level, vehicle, actor) == null && in(level, vehicle, chest) != null;
    }

    /** Whether nothing speaks against it; {@code actor}, a player, told what does. */
    private static boolean allowed(@Nullable Player actor, @Nullable Component why) {
        if (why != null) {
            tell(actor, why);
        }
        return why == null;
    }

    private static @Nullable Component whyNotOut(ServerLevel level, Entity vehicle, @Nullable Player actor) {
        if (!holdsChest(vehicle) || vehicle.isRemoved() || counterpart(vehicle, false) == null || !holdsAChestful(vehicle)) {
            return Component.translatable("message.nookworks.tied_load.no_plain_vehicle");
        }
        if (isTied(vehicle)) {
            return Component.translatable("message.nookworks.tied_load.tied");
        }
        return theirs(level, vehicle, asker(level, actor)) ? null : Component.translatable("message.nookworks.carry.not_yours");
    }

    /** Why a chest - {@code onePlain}, or anything else - cannot go into {@code vehicle}, whoever asks. */
    private static @Nullable Component whyNotIn(Entity vehicle, boolean onePlain) {
        if (!onePlain) {
            return Component.translatable("message.nookworks.tied_load.not_one_chest");
        }
        if (!carriesNoChest(vehicle) || vehicle.isRemoved() || counterpart(vehicle, true) == null) {
            return Component.translatable("message.nookworks.tied_load.no_chest_vehicle");
        }
        if (vehicle instanceof Boat && vehicle.getPassengers().size() > 1) {
            return Component.translatable("message.nookworks.tied_load.boat_full"); // the chest takes the back seat
        }
        if (vehicle instanceof Minecart && !vehicle.getPassengers().isEmpty()) {
            return Component.translatable("message.nookworks.tied_load.cart_ridden");
        }
        return null;
    }

    private static @Nullable Component whyNotThere(ServerLevel level, Entity vehicle, @Nullable Player actor) {
        return mayLoadThere(level, vehicle, asker(level, actor)) ? null : Component.translatable("message.nookworks.carry.not_here");
    }

    /**
     * Whether {@code vehicle}'s chest is {@code player}'s to take: asked where the chest is and where the vehicle is, as a
     * boat's chest rides half a block behind it and a claim's edge may run between the two (Nook Technology's review,
     * 2026-12-19).
     */
    private static boolean theirs(ServerLevel level, Entity vehicle, Player player) {
        return Permission.mayTake(level, chestCell(vehicle), player) && hullTheirs(level, vehicle, player);
    }

    private static boolean hullTheirs(ServerLevel level, Entity vehicle, Player player) {
        BlockPos hull = vehicle.blockPosition();
        return hull.equals(chestCell(vehicle)) || Permission.mayTake(level, hull, player);
    }

    /** Nobody known is asked about as an anonymous fake player, as for a block carried. */
    private static Player asker(ServerLevel level, @Nullable Player actor) {
        return actor != null ? actor : Permission.actor(level, null);
    }

    /** {@link #takeOut}, nothing asked: the chest tied or not, its rope the caller's. */
    private static Optional<CarriedBlock> out(ServerLevel level, Entity vehicle, @Nullable Player actor) {
        EntityType<?> plain = counterpart(vehicle, false);
        if (plain == null || !holdsChest(vehicle)) {
            return Optional.empty();
        }
        CarriedBlock chest = chestOf(level, vehicle, actor != null ? actor.getDirection().getOpposite() : Direction.fromYRot(vehicle.getYRot()));
        Entity made = swap(level, vehicle, plain);
        if (made == null) {
            return Optional.empty();
        }
        made.removeData(TIED);
        made.removeData(EXTRA);
        return Optional.of(chest);
    }

    /** {@link #putIn}, nothing asked: the vehicle with the chest in it, not tied. Null, nothing changed, when it could not be had. */
    private static @Nullable Entity in(ServerLevel level, Entity vehicle, CarriedBlock carried) {
        EntityType<?> withChest = counterpart(vehicle, true);
        if (withChest == null || !isPlainChest(carried)) {
            return null;
        }
        CompoundTag data = carried.parts().get(0).data();
        BlockEntity held = data == null ? null : BlockEntity.loadStatic(BlockPos.ZERO, carried.state(), data, level.registryAccess());
        if (data != null && !(held instanceof ChestBlockEntity)) {
            return null; // not to be read: kept by its carrier, not let in empty
        }
        Entity made = swap(level, vehicle, withChest);
        if (!(made instanceof ContainerEntity box)) {
            return null;
        }
        if (held instanceof ChestBlockEntity chest) {
            if (chest.getLootTable() != null) {
                box.setLootTable(chest.getLootTable());
                box.setLootTableSeed(chest.getLootTableSeed());
            } else {
                for (int i = 0; i < Math.min(chest.getContainerSize(), box.getContainerSize()); i++) {
                    box.setItem(i, chest.getItem(i).copy());
                }
            }
            CompoundTag extra = data.copy();
            NOT_EXTRA.forEach(extra::remove);
            if (!extra.isEmpty()) {
                made.setData(EXTRA, extra);
            }
        }
        return made;
    }

    // ---- tying and untying ----

    /**
     * Sneak and use Rope on a chest boat or chest minecart: its chest tied. Sneak with an empty hand, or use shears, on one
     * tied: untied. A click that would open a tied chest is told it is tied instead (a lead is still put on or taken off,
     * where the vehicle takes one: a minecart does not). Low, so a claim mod listening at the usual priority is heard
     * first, and whose the chest is asked as for one taken out (the review before 1.15.0: a stranger could tie the chest
     * minecart of another's unloading station, and its hoppers stopped).
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void click(PlayerInteractEvent.EntityInteract event) {
        Entity vehicle = event.getTarget();
        if (!holdsChest(vehicle)) {
            return;
        }
        Player player = event.getEntity();
        InteractionHand hand = event.getHand();
        ItemStack stack = event.getItemStack();
        InteractionResult result = null;
        if (!vehicle.level().isClientSide() && HeldClick.repeats(player)) {
            result = InteractionResult.SUCCESS; // the button held on from tying it, or untying: not a click to do the next thing
        } else if (!isTied(vehicle)) {
            if (stack.is(ModItems.ROPE.get()) && player.isSecondaryUseActive() && player.mayBuild()) {
                result = InteractionResult.SUCCESS;
                if (vehicle.level() instanceof ServerLevel level) {
                    if (mayTie(level, vehicle, player)) {
                        tie(level, vehicle, player);
                        HeldClick.mark(player); // the last rope gone, the same press would untie it
                        stack.consume(1, player); // none in creative
                    } else {
                        result = Clicks.REFUSED;
                    }
                }
            }
        } else {
            boolean shears = stack.is(Tags.Items.TOOLS_SHEAR);
            boolean bare = hand == InteractionHand.MAIN_HAND && stack.isEmpty() && player.isSecondaryUseActive();
            if ((shears || bare) && player.mayBuild()) {
                result = InteractionResult.SUCCESS;
                if (vehicle.level() instanceof ServerLevel level && !mayTie(level, vehicle, player)) {
                    result = Clicks.REFUSED;
                } else if (vehicle.level() instanceof ServerLevel level) {
                    untie(level, vehicle);
                    HeldClick.mark(player); // untied, the same press would open it
                    ItemStack rope = new ItemStack(ModItems.ROPE.get());
                    if (shears) {
                        level.playSound(null, vehicle.getX(), vehicle.getY() + 0.5, vehicle.getZ(), ModSounds.ROPE_CUT.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
                        vehicle.spawnAtLocation(rope, 0.8F); // cut: the rope falls off
                        stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
                    } else if (!player.hasInfiniteMaterials()) {
                        if (!player.getInventory().add(rope)) {
                            player.drop(rope, false);
                        } else {
                            dev.nookworks.cooking.TrayBlock.keepHandEmpty(player.getInventory()); // as a load's rope comes back
                        }
                    }
                }
            } else if (!(stack.is(Items.LEAD) && vehicle instanceof Leashable) && wouldOpen(vehicle, player)) {
                if (hand == InteractionHand.MAIN_HAND && !vehicle.level().isClientSide()) {
                    tell(player, Component.translatable("message.nookworks.tied_load.tied"));
                }
                result = Clicks.REFUSED;
            }
        }
        if (result != null) {
            event.setCanceled(true);
            event.setCancellationResult(result);
        }
    }

    /** Whether {@code player} may tie or untie {@code vehicle}'s chest: as one who may take it. Told so, if not. */
    private static boolean mayTie(ServerLevel level, Entity vehicle, Player player) {
        if (theirs(level, vehicle, player)) {
            return true;
        }
        tell(player, Component.translatable("message.nookworks.tied_load.not_yours"));
        return false;
    }

    /** Whether vanilla's click would open {@code vehicle}'s chest: a cart's always; a boat's sneaking, or with its seat taken. */
    private static boolean wouldOpen(Entity vehicle, Player player) {
        return vehicle instanceof MinecartChest || player.isSecondaryUseActive() || !vehicle.getPassengers().isEmpty();
    }

    /** Ties {@code vehicle}'s chest as {@code player} (or null): a loot table it still has is opened as for one looking in. */
    public static void tie(ServerLevel level, Entity vehicle, @Nullable Player player) {
        if (vehicle instanceof ContainerEntity box) {
            box.unpackChestVehicleLootTable(player);
        }
        vehicle.setData(TIED, new Tied(true, Optional.empty()));
        level.playSound(null, vehicle.getX(), vehicle.getY() + 0.5, vehicle.getZ(), SoundEvents.LEASH_KNOT_PLACE, SoundSource.BLOCKS, 1.0F, 0.9F);
        level.gameEvent(player, GameEvent.ENTITY_INTERACT, vehicle.position());
        // tied right under a rope's end, it is tied on to that rope at once, as a block tied there hangs from it
        BlockPos over = chestCell(vehicle).above();
        if (isRopeEnd(level, over)) {
            tieOn(vehicle, over);
        }
    }

    /** Unties {@code vehicle}'s chest: it opens again, the rope that was tied on to it let go. Gives no rope: the caller does. */
    public static void untie(ServerLevel level, Entity vehicle) {
        vehicle.setData(TIED, Tied.NONE);
        level.playSound(null, vehicle.getX(), vehicle.getY() + 0.5, vehicle.getZ(), ModSounds.ROPE_UNTIE.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
    }

    // ---- the crane ----

    /** Whether {@code pos} is a Rope's bottom end (Thin Rope holds no chest, as it holds no load). */
    private static boolean isRopeEnd(Level level, BlockPos pos) {
        return level.isLoaded(pos) && level.getBlockState(pos).is(ModBlocks.ROPE.get()) && !level.getBlockState(pos.below()).is(ModBlocks.ROPE.get());
    }

    /** The vehicle whose chest is in {@code cell}, if any. */
    static @Nullable Entity chestIn(Level level, BlockPos cell) {
        List<Entity> found = level.getEntities((Entity) null, new AABB(cell).inflate(1.5),
                e -> holdsChest(e) && !e.isRemoved() && chestCell(e).equals(cell));
        return found.isEmpty() ? null : found.get(0);
    }

    /** The vehicle a Rope ending at {@code bottom} is tied on to, if one is. */
    public static @Nullable Entity tiedOnTo(Level level, BlockPos bottom) {
        Entity vehicle = chestIn(level, bottom.below());
        if (vehicle == null) {
            List<Entity> near = level.getEntities((Entity) null, new AABB(bottom).inflate(2.5),
                    e -> holdsChest(e) && !e.isRemoved() && rope(e).filter(bottom::equals).isPresent());
            vehicle = near.isEmpty() ? null : near.get(0);
        }
        return vehicle != null && isTied(vehicle) && rope(vehicle).filter(bottom::equals).isPresent() ? vehicle : null;
    }

    private static void tieOn(Entity vehicle, BlockPos ropeEnd) {
        vehicle.setData(TIED, new Tied(true, Optional.of(ropeEnd.immutable())));
        hold(vehicle, ropeEnd);
    }

    /**
     * More rope used on a Rope whose end hangs right over a vehicle's chest: tied on to the chest, if it is tied (no rope
     * used), or no further down, as onto a block. Null when no vehicle's chest is there: the rope goes on as ever.
     */
    public static @Nullable InteractionResult ropeOntoChest(Level level, BlockPos bottom, Player player) {
        Entity vehicle = chestIn(level, bottom.below());
        if (vehicle == null) {
            return null;
        }
        if (!isTied(vehicle) || rope(vehicle).filter(bottom::equals).isPresent()) {
            if (!level.isClientSide()) {
                player.displayClientMessage(Component.translatable("message.nookworks.rope.no_lower"), true);
            }
            return Clicks.REFUSED;
        }
        if (level instanceof ServerLevel server) {
            if (!mayTie(server, vehicle, player)) {
                return Clicks.REFUSED;
            }
            tieOn(vehicle, bottom);
            server.playSound(null, bottom, SoundEvents.LEASH_KNOT_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
        }
        return InteractionResult.SUCCESS;
    }

    /** A Rope let down a length to {@code end}: a tied vehicle's chest right under it is tied on to it. */
    public static void ropeReached(ServerLevel level, BlockPos end) {
        Entity vehicle = chestIn(level, end.below());
        if (vehicle != null && isTied(vehicle) && rope(vehicle).isEmpty()) {
            tieOn(vehicle, end);
            level.playSound(null, end, SoundEvents.LEASH_KNOT_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
        }
    }

    /**
     * Whether the Rope ending at {@code bottom} may be pulled up with {@code vehicle}'s chest on it: not its last length,
     * as for a load ({@link TiedLoads#mayPullUp}), nor up into someone in the cell it comes to (one clinging to the rope's
     * end), and a boat or cart with no chest to be had besides. Says why not.
     */
    public static boolean mayLiftOut(Level level, Player player, BlockPos bottom, Entity vehicle) {
        if (!level.getBlockState(bottom.above()).is(ModBlocks.ROPE.get())) {
            if (!level.isClientSide()) {
                tell(player, Component.translatable("message.nookworks.tied_load.at_top"));
            }
            return false;
        }
        if (!level.getEntities(vehicle, new AABB(bottom), e -> e.blocksBuilding && !e.isRemoved() && e.getRootVehicle() != vehicle).isEmpty()) {
            if (!level.isClientSide()) {
                tell(player, Component.translatable("message.nookworks.tied_load.no_room"));
            }
            return false;
        }
        if (counterpart(vehicle, false) == null || !holdsAChestful(vehicle)) {
            if (!level.isClientSide()) {
                tell(player, Component.translatable("message.nookworks.tied_load.no_plain_vehicle"));
            }
            return false;
        }
        return true;
    }

    /** Whether {@code player} may take the chest out of {@code vehicle} up into {@code bottom}: asked where each is. */
    public static boolean mayTakeOut(ServerLevel level, Entity vehicle, BlockPos bottom, Player player) {
        return theirs(level, vehicle, player) && Permission.mayPlace(level, bottom, Direction.UP, player);
    }

    /**
     * Lifts {@code vehicle}'s chest out into {@code bottom}, the cell the rope's end leaves as it is pulled up: a Tied Load
     * there with all the chest held, hanging from the rope, its front to {@code player}; the vehicle a plain one. False,
     * nothing changed, when the plain one could not be had.
     */
    public static boolean liftOut(ServerLevel level, Entity vehicle, BlockPos bottom, @Nullable Player player) {
        Optional<CarriedBlock> taken = out(level, vehicle, player);
        if (taken.isEmpty()) {
            return false;
        }
        CarriedBlock carried = taken.get();
        TiedLoadEntity load = TiedLoads.spawn(level, Vec3.atBottomCenterOf(bottom), carried);
        load.moveRows(0); // the rope has it: let go, it falls, as a load wound up does
        level.playSound(null, bottom, carried.state().getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.8F, 0.9F);
        return true;
    }

    /** {@code vehicle}'s chest as a plain chest: what it holds - its loot table still to open, if it has one - and {@link #EXTRA}. */
    private static CarriedBlock chestOf(ServerLevel level, Entity vehicle, Direction front) {
        HolderLookup.Provider registries = level.registryAccess();
        CompoundTag extra = vehicle.getExistingDataOrNull(EXTRA);
        BlockState state = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, front);
        ChestBlockEntity chest = new ChestBlockEntity(BlockPos.ZERO, state);
        if (extra != null && !extra.isEmpty()) {
            try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(LogUtils.getLogger())) {
                ValueIO.loadWithComponents(chest, TagValueInput.create(reporter, registries, extra));
            }
        }
        ContainerEntity box = (ContainerEntity) vehicle; // holdsChest
        if (box.getLootTable() != null) {
            chest.setLootTable(box.getLootTable());
            chest.setLootTableSeed(box.getLootTableSeed());
        } else {
            NonNullList<ItemStack> items = box.getItemStacks();
            for (int i = 0; i < Math.min(items.size(), chest.getContainerSize()); i++) {
                chest.setItem(i, items.get(i).copy());
            }
        }
        return new CarriedBlock(List.of(new CarriedBlock.Part(BlockPos.ZERO, state, chest.saveWithFullMetadata(registries))));
    }

    /** The plain boat or minecart right under {@code load}, to be let down into, if any. */
    public static @Nullable Entity carrierUnder(Level level, TiedLoadEntity load) {
        if (!load.aligned()) {
            return null;
        }
        BlockPos at = load.base();
        BlockPos under = at.below();
        List<Entity> found = level.getEntities(load, new AABB(under).inflate(1.5), e -> carriesNoChest(e) && !e.isRemoved()
                && (chestCell(e).equals(under) || chestCell(e).equals(at)));
        return found.isEmpty() ? null : found.get(0);
    }

    /** Whether {@code load} may be let down into {@code vehicle}: one plain chest, a seat for it, a chest version. Says why not. */
    public static boolean mayLoad(Level level, TiedLoadEntity load, Entity vehicle, Player player) {
        return allowed(level.isClientSide() ? null : player, whyNotIn(vehicle, isPlainChest(load.look())));
    }

    /** Whether {@code player} may put a chest into {@code vehicle}: asked where its chest will be, and where it is itself. */
    public static boolean mayLoadThere(ServerLevel level, Entity vehicle, Player player) {
        return Permission.mayPlace(level, chestCell(vehicle), Direction.UP, player) && hullTheirs(level, vehicle, player);
    }

    /**
     * Lets {@code load} down into {@code vehicle}, the rope's end coming to {@code ropeEnd}: the vehicle made its chest
     * version holding what the chest held, the chest still tied and the rope tied on, the load gone. False, nothing
     * changed, when that could not be had.
     */
    public static boolean loadInto(ServerLevel level, TiedLoadEntity load, Entity vehicle, BlockPos ropeEnd) {
        CarriedBlock carried = load.carried();
        Entity made = carried == null ? null : in(level, vehicle, carried);
        if (made == null) {
            return false;
        }
        load.takeCarried();
        load.discard();
        tieOn(made, ropeEnd);
        level.playSound(null, made.getX(), made.getY() + 0.5, made.getZ(), carried.state().getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.8F, 0.9F);
        return true;
    }

    /**
     * {@code old} made a {@code to} where it stands, as it was - its name, damage, the other mods' data on it - with its
     * riders and its lead moved over; not the chest's contents (the caller's), nor its id. The old one's chest is emptied
     * before it goes, so nothing spills. Null, {@code old} untouched, if the new one is no such vehicle or the world refused it.
     */
    static @Nullable Entity swap(ServerLevel level, Entity old, EntityType<?> to) {
        Entity made = to.create(level);
        if (made == null || (holdsChest(old) ? !carriesNoChest(made) || !holdsAChestful(old) : !holdsChest(made) || !holdsAChestful(made))) {
            return null; // another mod's, named as a boat and no such thing, or with more or less room than a chest
        }
        try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(ProblemReporter.pathOf(old), LogUtils.getLogger())) {
            TagValueOutput output = TagValueOutput.createWithContext(reporter, level.registryAccess());
            ValueIO.saveWithoutId(old, output);
            CompoundTag tag = output.buildResult();
            for (String key : NOT_COPIED) {
                tag.remove(key);
            }
            ValueIO.load(made, TagValueInput.create(reporter, level.registryAccess(), tag));
        }
        made.moveTo(old.getX(), old.getY(), old.getZ(), old.getYRot(), old.getXRot());
        if (!level.addFreshEntity(made)) {
            return null;
        }
        List<Entity> riders = List.copyOf(old.getPassengers());
        for (Entity rider : riders) {
            rider.stopRiding();
        }
        // the new one on the lead before the old one is let go of it: a fence's knot nothing is tied to any more goes at once,
        // and the lead fell into the water, the boat adrift (the review before 1.15.0)
        Entity holder = old instanceof Leashable leashed && leashed.isLeashed() ? leashed.getLeashHolder() : null;
        if (holder != null) {
            if (made instanceof Leashable leashable) {
                leashable.setLeashedTo(holder, true);
            }
            ((Leashable) old).dropLeash(true, false); // moved over, not dropped
        }
        // PORT: 26.3 moves what is led by the old one over too (an animal's lead tied to the boat); 1.21.1 ties no lead to a boat
        if (old instanceof ContainerEntity box) {
            box.clearChestVehicleContent(); // taken already: nothing to spill as it goes
        }
        old.discard();
        for (Entity rider : riders) {
            rider.startRiding(made, true);
        }
        return made;
    }

    // ---- held under the rope ----

    /**
     * A vehicle whose chest a rope is tied on to stays with its chest under the rope's end, turning round it if steered,
     * as on a lead - on the side that moves it (the server, or the client of one steering a boat). Tied on to no rope's
     * end any more (pulled up, cut, the boat sunk away from it), it is let go.
     */
    @SubscribeEvent
    static void tick(EntityTickEvent.Post event) {
        Entity vehicle = event.getEntity();
        if (!holdsChest(vehicle)) {
            return;
        }
        Tied tied = tiedOf(vehicle);
        if (!tied.tied() || tied.rope().isEmpty()) {
            return;
        }
        BlockPos end = tied.rope().get();
        Level level = vehicle.level();
        int drop = end.getY() - chestCell(vehicle).getY();
        if (!level.isLoaded(end)) {
            return;
        }
        if (!isRopeEnd(level, end) || drop < 1 || drop > 2) {
            if (!level.isClientSide()) {
                vehicle.setData(TIED, new Tied(true, Optional.empty()));
            }
            return;
        }
        if (vehicle.isControlledByLocalInstance()) {
            hold(vehicle, end);
        }
    }

    /** Puts {@code vehicle} where its chest's middle is right under {@code end}'s, still. */
    private static void hold(Entity vehicle, BlockPos end) {
        Vec3 middle = chestMiddle(vehicle);
        double dx = end.getX() + 0.5 - middle.x;
        double dz = end.getZ() + 0.5 - middle.z;
        Vec3 motion = vehicle.getDeltaMovement();
        if (Math.abs(dx) > 1.0E-4 || Math.abs(dz) > 1.0E-4) {
            vehicle.setPos(vehicle.getX() + dx, vehicle.getY(), vehicle.getZ() + dz);
        }
        if (motion.x != 0 || motion.z != 0) {
            vehicle.setDeltaMovement(0, motion.y, 0);
        }
    }

    // ---- nothing takes from a tied chest ----

    /**
     * Said of a tied vehicle where a machine of ours or an add-on's asks for a container (port.transfer.VanillaInventoryCodeHooks):
     * one with no slot, as a pipe is told ({@link #registerCapabilities}). It holds what it would have put in until the rope is
     * off; told there is none, Nook Technology 1.6.0 set it down beside the vehicle (2026-12-26). Vanilla's hopper, dropper and
     * crafter find none (mixin/HopperBlockEntityMixin, mixin/VanillaInventoryCodeHooksMixin).
     */
    public static final VanillaInventoryCodeHooks.ContainerOrHandler KEPT_SHUT = new VanillaInventoryCodeHooks.ContainerOrHandler(null, EmptyResourceHandler.instance());

    /**
     * Pipes (another mod's, asking for an entity's items) find nothing in a tied vehicle's chest: asked before NeoForge's
     * own answer for the vanilla ones, and for any mod's, by what the entity is rather than its type. A hopper takes
     * the vehicle as a container itself: mixin/HopperBlockEntityMixin. PORT: on NeoForge 21.1's own capabilities, the
     * IItemHandler ones other mods' pipes ask; our own are told in port.transfer.TransferBridges and ModCapabilities (one
     * registered here for every type would have the bridge take every entity's for ours).
     */
    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            event.registerEntity(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.ENTITY, type,
                    (entity, none) -> isTied(entity) ? EmptyItemHandler.INSTANCE : null);
            event.registerEntity(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.ENTITY_AUTOMATION, type,
                    (entity, side) -> isTied(entity) ? EmptyItemHandler.INSTANCE : null);
        }
    }

    /** {@code found}, entities a hopper or dropper would take for containers, without the vehicles whose chest is tied. */
    public static List<Entity> untied(List<Entity> found) {
        return found.stream().anyMatch(ChestVehicles::isTied) ? new java.util.ArrayList<>(found.stream().filter(e -> !isTied(e)).toList()) : found;
    }

    /** Registers {@link #registerCapabilities} ahead of NeoForge's own (registered at normal priority). */
    public static void listen(net.neoforged.bus.api.IEventBus modEventBus) {
        ATTACHMENT_TYPES.register(modEventBus);
        modEventBus.addListener(EventPriority.HIGH, ChestVehicles::registerCapabilities);
    }

    // ---- a dispenser's shears, a vehicle broken (mixin/ChestBoatMixin, AbstractMinecartContainerMixin) ----

    /** Untied by a dispenser firing shears at it: the rope given back to drop. Empty when it was not tied. */
    public static List<ItemStack> shorn(Entity vehicle) {
        if (!(vehicle.level() instanceof ServerLevel level) || !isTied(vehicle)) {
            return List.of();
        }
        untie(level, vehicle);
        vehicle.playSound(ModSounds.ROPE_CUT.get(), 1.0F, 1.0F);
        return List.of(new ItemStack(ModItems.ROPE.get()));
    }

    /** The inventory key of one riding in a tied chest boat: told it is tied, the chest not opened. */
    public static boolean refuseOpening(Entity vehicle, Player player) {
        if (!isTied(vehicle)) {
            return false;
        }
        tell(player, Component.translatable("message.nookworks.tied_load.tied"));
        return true;
    }

    /** A tied vehicle broken, its chest spilling as ever: its rope dropped too, as a tied load broken drops its own. */
    public static void broken(ServerLevel level, Entity vehicle) {
        if (isTied(vehicle) && level.getGameRules().getBoolean(GameRules.RULE_DOENTITYDROPS)) {
            vehicle.spawnAtLocation(new ItemStack(ModItems.ROPE.get()));
        }
    }

    private static void tell(@Nullable Player player, Component reason) {
        if (player != null && !(player instanceof net.neoforged.neoforge.common.util.FakePlayer)) {
            player.displayClientMessage(reason.copy().withStyle(ChatFormatting.RED), true);
        }
    }
}

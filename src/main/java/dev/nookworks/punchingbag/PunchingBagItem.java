package dev.nookworks.punchingbag;

import dev.nookworks.block.Clicks;
import dev.nookworks.feature.Permission;
import dev.nookworks.registry.ModDataComponents;
import dev.nookworks.registry.ModEntities;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModSounds;
import dev.nookworks.rope.HeldClick;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;
import net.minecraft.world.InteractionResultHolder;
import dev.nookworks.port.core.ItemUse;

/**
 * Stands a Punching Bag on the block clicked, or hangs one from its underside, facing the player in one of sixteen
 * directions. As it is set up, a line over the hotbar says how it is taken down again, which nobody would find out:
 * striking it, as one takes down an armour stand, is what it is for.
 */
public class PunchingBagItem extends Item {
    /** The shortest and the longest chain, in blocks, and how far off the floor it hangs where that lets it. */
    private static final double SHORTEST = 0.3;
    private static final double LONGEST = 2.5;
    private static final double OFF_THE_FLOOR = 0.25;

    public PunchingBagItem(Properties properties) {
        super(properties);
    }

    public static ItemStack of(BagLeather leather) {
        ItemStack stack = new ItemStack(ModItems.PUNCHING_BAG.get());
        stack.set(ModDataComponents.PUNCHING_BAG_LEATHER.get(), leather);
        return stack;
    }

    /** The leather of the bag {@code stack} is. */
    public static BagLeather leather(ItemStack stack) {
        return stack.getOrDefault(ModDataComponents.PUNCHING_BAG_LEATHER.get(), BagLeather.BLACK);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player != null && HeldClick.repeats(player)) {
            return Clicks.REFUSED; // the button held on: "no room" for a second one took the place of how the first comes down
        }
        ItemStack stack = context.getItemInHand();
        Direction face = context.getClickedFace();
        BlockPos pos = new BlockPlaceContext(context).getClickedPos();
        boolean hanging = face == Direction.DOWN;
        Vec3 at = hanging ? under(level, pos) : Vec3.atBottomCenterOf(pos);
        EntityType<PunchingBagEntity> type = ModEntities.PUNCHING_BAG.get();
        if (at == null || !isRoom(level, type.getDimensions().makeBoundingBox(at))) {
            if (player != null && !level.isClientSide()) {
                player.displayClientMessage(Component.translatable("message.nookworks.punching_bag.no_room"), true);
            }
            return InteractionResult.FAIL;
        }
        if (!(level instanceof ServerLevel server)) {
            return InteractionResult.SUCCESS; // the server uses it up: a claim may refuse it
        }
        if (player != null && !Permission.mayPlace(server, pos, face, player)) {
            return InteractionResult.FAIL;
        }
        PunchingBagEntity bag = type.create(server, EntityType.createDefaultStackConfig(server, stack, player), pos,
                MobSpawnType.SPAWN_EGG, true, true);
        if (bag == null) {
            return InteractionResult.FAIL;
        }
        float yaw = Mth.floor((Mth.wrapDegrees(context.getRotation() - 180.0F) + 11.25F) / 22.5F) * 22.5F;
        bag.setLeather(leather(stack));
        bag.setHanging(hanging);
        bag.moveTo(at.x, hanging ? at.y : bag.getY(), at.z, yaw, 0.0F);
        bag.setYBodyRot(yaw);
        if (!server.addFreshEntity(bag)) {
            return Clicks.notSetDown(player);
        }
        level.playSound(null, bag.getX(), bag.getY(), bag.getZ(),
                (hanging ? ModSounds.PUNCHING_BAG_HANG : ModSounds.PUNCHING_BAG_PLACE).get(), SoundSource.BLOCKS, 1.0F, 1.0F);
        bag.gameEvent(GameEvent.ENTITY_PLACE, player);
        if (player != null) {
            player.displayClientMessage(Component.translatable("message.nookworks.punching_bag.placed"), true);
            HeldClick.mark(player);
        }
        stack.consume(1, player);
        return InteractionResult.SUCCESS;
    }

    /** Nothing by itself: the press that set one up goes on over the sky or a cow, and is the same one still at the next floor. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        HeldClick.repeats(player);
        return ItemUse.holder(super.use(level, player, hand), player, hand);
    }

    /**
     * Where one hung under what is over {@code pos} is: low over the floor, as gyms hang them, on as long a chain as that
     * takes and no longer than there is. Null where nothing is over the middle of {@code pos} (an open trapdoor), or the
     * ceiling is too low.
     */
    static @Nullable Vec3 under(Level level, BlockPos pos) {
        Vec3 low = Vec3.atBottomCenterOf(pos);
        BlockHitResult over = clip(level, low, low.add(0.0, 2.0, 0.0));
        if (over.getType() == HitResult.Type.MISS || over.isInside()) {
            return null;
        }
        double ceiling = over.getLocation().y;
        double height = ModEntities.PUNCHING_BAG.get().getHeight();
        Vec3 top = new Vec3(low.x, ceiling - 0.01, low.z);
        BlockHitResult floor = clip(level, top, top.add(0.0, -height - LONGEST - 1.0, 0.0));
        double y = floor.getType() == HitResult.Type.MISS ? ceiling - height - 1.0 : floor.getLocation().y + OFF_THE_FLOOR;
        return new Vec3(low.x, Math.clamp(y, ceiling - height - LONGEST, ceiling - height - SHORTEST), low.z);
    }

    private static BlockHitResult clip(Level level, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
    }

    /** No block and nobody in the way; what lies about on the floor is not. */
    private static boolean isRoom(Level level, AABB box) {
        return level.noCollision(null, box) && level.getEntities((Entity) null, box, e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator()).isEmpty();
    }
}

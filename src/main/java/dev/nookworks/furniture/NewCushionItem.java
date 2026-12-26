package dev.nookworks.furniture;

import dev.nookworks.block.Clicks;
import dev.nookworks.registry.ModEntities;
import dev.nookworks.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PostSpawnProcessor;
import net.minecraft.world.entity.decoration.Cushion;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A cushion in one of the colours vanilla lacks: placed on a block's top as vanilla's cushion is (onto the shape one sits
 * on, for the blocks of {@code #minecraft:cushion_uses_collision_shape}), as a {@link NewCushion} of that colour.
 */
public class NewCushionItem extends Item {
    private final int shade;

    public NewCushionItem(Item.Properties properties, int shade) {
        super(properties);
        this.shade = shade;
    }

    public int shade() {
        return shade;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        UseOnContext onShape = onCollisionShape(context);
        Level level = context.getLevel();
        if (onShape.getClickedFace() != Direction.UP) {
            return InteractionResult.FAIL;
        }
        BlockPlaceContext place = new BlockPlaceContext(onShape);
        BlockPos pos = place.getClickedPos();
        EntityType<Cushion> type = ModEntities.NEW_CUSHION.get();
        Vec3 at = Vec3.atCenterOfWithY(pos, onShape.getClickLocation().y);
        AABB box = type.getSpawnAABB(at);
        if (!Cushion.canBePlacedAt(level, box)) {
            return InteractionResult.FAIL;
        }
        ItemStack stack = context.getItemInHand();
        if (level instanceof ServerLevel server) {
            if (!server.getEntitiesOfClass(Cushion.class, box).isEmpty()) {
                return InteractionResult.FAIL;
            }
            PostSpawnProcessor<Cushion> config = EntityType.createDefaultStackConfig(server, stack, context.getPlayer());
            Cushion cushion = type.create(server, config, pos, EntitySpawnReason.SPAWN_ITEM_USE, true, true);
            if (!(cushion instanceof NewCushion ours)) {
                return InteractionResult.FAIL;
            }
            ours.setShade(shade);
            ours.snapTo(at, Direction.fromYRot(place.getRotation()).toYRot(), 0.0F);
            if (!server.addFreshEntity(ours)) {
                return Clicks.notSetDown(context.getPlayer());
            }
            ours.destroyIfInFire(server);
            level.playSound(null, ours.getX(), ours.getY(), ours.getZ(), ModSounds.CUSHION_PLACE.get(), SoundSource.BLOCKS, 0.75F, 1.0F);
            ours.gameEvent(GameEvent.ENTITY_PLACE, context.getPlayer());
            stack.consume(1, place.getPlayer());
        }
        return InteractionResult.SUCCESS;
    }

    /** A click on a block whose drawn shape is not the one sat on, moved onto the shape sat on (vanilla's cushion's way). */
    private static UseOnContext onCollisionShape(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) {
            return context;
        }
        Level level = context.getLevel();
        BlockPos clicked = context.getClickedPos();
        BlockState state = level.getBlockState(clicked);
        if (!state.is(BlockTags.CUSHION_USES_COLLISION_SHAPE)) {
            return context;
        }
        Vec3 from = player.getEyePosition();
        Vec3 ray = context.getClickLocation().subtract(from);
        Vec3 to = context.getClickLocation().add(ray.normalize().scale(0.001));
        BlockHitResult hit = state.getCollisionShape(level, clicked).clip(from, to, clicked);
        return hit == null ? context : new UseOnContext(player, context.getHand(), hit);
    }
}

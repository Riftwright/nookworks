package dev.nookworks.feature;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.jspecify.annotations.Nullable;

import dev.nookworks.Nookworks;
import dev.nookworks.label.LabelEntity;
import dev.nookworks.machine.MachineInfo;
import dev.nookworks.poster.NookItemFrame;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.SignApplicator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A chest opens through the item frame or the sign on its front (the user, 2026-12-29). A right click on a frame with
 * something in it, or on a wall sign, is a click on what it hangs on, where that opens a screen; sneaking, it is a click
 * on the frame or the sign as before. What is put into an empty frame goes in, and dye, a glow ink sac and honeycomb go
 * on a sign. Posters, photos and paintings are paper hung over the whole of it, and are not reached through (the user:
 * the poster would tear); nor is a map in a frame, which covers the block as they do.
 * <p>
 * Which click is meant for what is behind is told here; the player's game moves its aim by it ({@code client/ClickBehind}),
 * and the server gets a click on the block like any other, with every check on one.
 */
public final class BehindFrames {
    /**
     * Blocks that open a screen but do not show it by their block entity or their menu, for {@link #opens}: vanilla's Ender
     * Chest, a machine whose clicked part has no block entity of its own; an add-on's or another mod's go in as well.
     */
    public static final TagKey<Block> OPENS = TagKey.create(Registries.BLOCK, Nookworks.id("opens_behind_frames"));

    /**
     * Who has it switched off. It is each player's own setting, and their game moves the aim; the server is told of it
     * ({@code NookworksNetwork.OpensBehindFrames}) for what it does itself, in {@link SneakEmptyHand}.
     */
    private static final Set<UUID> SWITCHED_OFF = ConcurrentHashMap.newKeySet();

    private BehindFrames() {}

    /** {@code player} has it on or off, by their own settings; on for whoever said nothing. */
    public static void set(UUID player, boolean on) {
        if (on) {
            SWITCHED_OFF.remove(player);
        } else {
            SWITCHED_OFF.add(player);
        }
    }

    public static boolean on(Player player) {
        return !SWITCHED_OFF.contains(player.getUUID());
    }

    /** Whether a click on the block at {@code pos} opens a screen: a chest, a crafting table, a furnace, a machine. */
    public static boolean opens(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            return false;
        }
        BlockEntity entity = level.getBlockEntity(pos);
        if (state.is(OPENS) || entity instanceof MenuProvider || entity instanceof MachineInfo) {
            return true;
        }
        try {
            return state.getMenuProvider(level, pos) != null;
        } catch (RuntimeException e) {
            return false; // another mod's block that makes its menu on the server only: the frame is clicked as ever
        }
    }

    /**
     * The click on the block behind {@code frame} that {@code player}'s click at {@code location} on it is, or null where
     * the frame itself is meant.
     */
    public static @Nullable BlockHitResult behindFrame(Player player, ItemFrame frame, Vec3 location) {
        if (player.isSecondaryUseActive() || !ours(frame) || frame.hasFramedMap()) {
            return null;
        }
        if (frame.getItem().isEmpty() && !(player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty())) {
            return null; // an empty frame takes what is held, in either hand
        }
        return behind(player, frame.getPos(), frame.getDirection(), location);
    }

    /**
     * The click on the block behind the wall sign that {@code player}'s click {@code hit} with {@code hand} is on, or null
     * where it is no wall sign, or the sign itself is meant.
     */
    public static @Nullable BlockHitResult behindSign(Player player, InteractionHand hand, BlockHitResult hit) {
        Level level = player.level();
        BlockState state = level.getBlockState(hit.getBlockPos());
        if (player.isSecondaryUseActive() || !(state.getBlock() instanceof WallSignBlock)
                || !(level.getBlockEntity(hit.getBlockPos()) instanceof SignBlockEntity sign)) {
            return null;
        }
        if (!sign.isWaxed() && player.mayBuild() && player.getItemInHand(hand).getItem() instanceof SignApplicator) {
            return null; // dye, ink and honeycomb go on the sign
        }
        if (doesSomething(sign, player)) {
            return null;
        }
        return behind(player, hit.getBlockPos(), state.getValue(WallSignBlock.FACING), hit.getLocation());
    }

    /**
     * A map maker's sign that does something when clicked. Waxed or not, as vanilla has it: its own question
     * ({@code canExecuteClickCommands}) is of waxed ones alone, and the signs of maps older than 1.20 are all unwaxed.
     */
    private static boolean doesSomething(SignBlockEntity sign, Player player) {
        for (Component line : sign.getText(sign.getSlotPlayerIsFacing(player)).getMessages(player.isTextFilteringEnabled())) {
            ClickEvent event = line.getStyle().getClickEvent();
            if (event instanceof ClickEvent.RunCommand || event instanceof ClickEvent.ShowDialog || event instanceof ClickEvent.Custom) {
                return true;
            }
        }
        return false;
    }

    /**
     * The label or the frame {@code player} looks at within a block's reach, for a click the game made a miss of: an entity is
     * in reach within three blocks only, a block within four and a half. Null with a mob or anything else one can aim at nearer
     * than it: that is what the game found, and nothing behind it is clicked through it. (A block nearer would have been the aim.)
     */
    public static @Nullable EntityHitResult hungInBlockReach(Player player) {
        double reach = player.blockInteractionRange();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F).scale(reach);
        EntityHitResult nearest = ProjectileUtil.getEntityHitResult(player, eye, eye.add(look),
                player.getBoundingBox().expandTowards(look).inflate(1.0), EntitySelector.CAN_BE_PICKED, reach * reach);
        return nearest != null && (nearest.getEntity() instanceof LabelEntity || nearest.getEntity() instanceof ItemFrame) ? nearest : null;
    }

    /**
     * Whether the block at {@code pos} is a wall sign on something that opens. Sneaking is the way to its text there, and
     * vanilla skips a sneaking player's use of a block with a shield or a torch in the other hand ({@link SneakEmptyHand}).
     */
    public static boolean signOnOpening(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof WallSignBlock && opens(level, pos.relative(state.getValue(WallSignBlock.FACING).getOpposite()));
    }

    /** Vanilla's two item frames and our four: another mod's may do something of its own with a click. */
    private static boolean ours(ItemFrame frame) {
        return frame instanceof NookItemFrame || frame.getType() == EntityTypes.ITEM_FRAME || frame.getType() == EntityTypes.GLOW_ITEM_FRAME;
    }

    /** The same point on the face of the block that what is at {@code pos}, facing {@code facing}, hangs on, if that opens. */
    private static @Nullable BlockHitResult behind(Player player, BlockPos pos, Direction facing, Vec3 location) {
        BlockPos on = pos.relative(facing.getOpposite());
        if (!opens(player.level(), on)) {
            return null;
        }
        Direction.Axis axis = facing.getAxis();
        double face = on.get(axis) + (facing.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1.0 : 0.0);
        return new BlockHitResult(location.with(axis, face), facing, on, false);
    }
}

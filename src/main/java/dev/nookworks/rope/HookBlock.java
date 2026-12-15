package dev.nookworks.rope;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

import com.google.common.base.Suppliers;

import dev.nookworks.Nookworks;
import dev.nookworks.cooking.TrayBlock;
import dev.nookworks.decor.Lanterns;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Hook: a small iron hook screwed into a wall or under a ceiling, with nothing to walk into. Thin Rope ties to it as to
 * a fence post ({@link RopeSpans}: a line across a room, wall to wall), and one thing hangs on it ({@link #SPRIG}):
 * <ul>
 * <li>sweet berries - a sprig of the bush drooping down the wall or from the ceiling, that pricks whatever moves
 * through it as the bush does: a spider climbing the wall past it is hurt, and slowed;
 * <li>glow berries - strands of the cave vine with their berries alight, a lamp for a wall or a beam, as the vine is
 * one in a cave ({@link #GLOW_LIGHT});
 * <li>a lantern - vanilla's lantern, soul lantern and copper lanterns, and ours gone out - by its ring, giving its own
 * light; it is put out and lit where it hangs as one set down is ({@link Lanterns}).
 * </ul>
 * An empty hand takes it back off.
 * <p>
 * {@link #FACING} is the way a wall hook points, out from its wall; a ceiling hook's bend is turned that way too.
 */
public class HookBlock extends FaceAttachedHorizontalDirectionalBlock implements SimpleWaterloggedBlock {
    public static final EnumProperty<Sprig> SPRIG = EnumProperty.create("sprig", Sprig.class);
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    /** A sprig of glow berries lights as the cave vine bearing them does. */
    public static final int GLOW_LIGHT = 14;

    /** The hook itself, to aim at: under a ceiling, and on a wall (drawn pointing north, its wall to the south). */
    private static final VoxelShape CEILING = Block.box(6, 9, 6, 10, 16, 10);
    private static final Map<Direction, VoxelShape> WALL = Shapes.rotateHorizontal(Block.box(6, 7, 11, 10, 12, 16));
    /** And with a sprig on it, down to where the sprig reaches: what the sweet berries prick. */
    private static final VoxelShape CEILING_SPRIG = Block.box(3, 0, 3, 13, 16, 13);
    /** Stood on a floor - only by a command: a placed hook goes on a wall or a ceiling - it is the ceiling's upside down. */
    private static final VoxelShape FLOOR = Block.box(6, 0, 6, 10, 7, 10);
    private static final VoxelShape FLOOR_SPRIG = Block.box(3, 0, 3, 13, 16, 13);
    private static final Map<Direction, VoxelShape> WALL_SPRIG = Shapes.rotateHorizontal(Block.box(2, 0, 10, 14, 13, 16));
    /** With a lantern on it: the lantern as it is drawn (tools/textures/gen_hook.py), and the hook. */
    private static final Map<Direction, VoxelShape> CEILING_LANTERN = Shapes.rotateHorizontal(Block.box(5, 1, 4.5, 11, 16, 10.5));
    private static final Map<Direction, VoxelShape> FLOOR_LANTERN = Shapes.rotateHorizontal(Block.box(5, 0, 4.5, 11, 15, 10.5));
    private static final Map<Direction, VoxelShape> WALL_LANTERN = Shapes.rotateHorizontal(Block.box(5, 0, 9, 11, 12, 16));

    /**
     * What hangs on a hook, besides a rope tied to it: named for the berries it first took. The lanterns are by their
     * items' ids, so a lantern and the same one gone out ("unlit_" before it) are two values.
     */
    public enum Sprig implements StringRepresentable {
        NONE("none", () -> Items.AIR, 0, SoundEvents.SWEET_BERRY_BUSH.placeSound().orElseThrow().value(), SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES),
        SWEET_BERRIES("sweet_berries", () -> Items.SWEET_BERRIES, 0, SoundEvents.SWEET_BERRY_BUSH.placeSound().orElseThrow().value(), SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES),
        GLOW_BERRIES("glow_berries", () -> Items.GLOW_BERRIES, GLOW_LIGHT, SoundEvents.CAVE_VINES.placeSound().orElseThrow().value(), SoundEvents.CAVE_VINES_PICK_BERRIES),
        LANTERN("lantern", 15),
        SOUL_LANTERN("soul_lantern", 10),
        COPPER_LANTERN("copper_lantern", 15),
        EXPOSED_COPPER_LANTERN("exposed_copper_lantern", 15),
        WEATHERED_COPPER_LANTERN("weathered_copper_lantern", 15),
        OXIDIZED_COPPER_LANTERN("oxidized_copper_lantern", 15),
        WAXED_COPPER_LANTERN("waxed_copper_lantern", 15),
        WAXED_EXPOSED_COPPER_LANTERN("waxed_exposed_copper_lantern", 15),
        WAXED_WEATHERED_COPPER_LANTERN("waxed_weathered_copper_lantern", 15),
        WAXED_OXIDIZED_COPPER_LANTERN("waxed_oxidized_copper_lantern", 15),
        UNLIT_LANTERN("unlit_lantern", 0),
        UNLIT_SOUL_LANTERN("unlit_soul_lantern", 0),
        UNLIT_COPPER_LANTERN("unlit_copper_lantern", 0),
        UNLIT_EXPOSED_COPPER_LANTERN("unlit_exposed_copper_lantern", 0),
        UNLIT_WEATHERED_COPPER_LANTERN("unlit_weathered_copper_lantern", 0),
        UNLIT_OXIDIZED_COPPER_LANTERN("unlit_oxidized_copper_lantern", 0),
        UNLIT_WAXED_COPPER_LANTERN("unlit_waxed_copper_lantern", 0),
        UNLIT_WAXED_EXPOSED_COPPER_LANTERN("unlit_waxed_exposed_copper_lantern", 0),
        UNLIT_WAXED_WEATHERED_COPPER_LANTERN("unlit_waxed_weathered_copper_lantern", 0),
        UNLIT_WAXED_OXIDIZED_COPPER_LANTERN("unlit_waxed_oxidized_copper_lantern", 0);

        private static final Supplier<Map<Item, Sprig>> BY_ITEM = Suppliers.memoize(() -> {
            Map<Item, Sprig> hung = new IdentityHashMap<>();
            for (Sprig sprig : values()) {
                hung.put(sprig.item(), sprig);
            }
            return hung;
        });

        private final String name;
        private final Supplier<Item> item;
        private final int light;
        private final boolean lantern;
        private final SoundEvent hung;
        private final SoundEvent taken;

        Sprig(String name, Supplier<Item> item, int light, SoundEvent hung, SoundEvent taken) {
            this.name = name;
            this.item = item;
            this.light = light;
            this.lantern = false;
            this.hung = hung;
            this.taken = taken;
        }

        /** A lantern: the item of that id, vanilla's lit ones and ours gone out; {@code light} is what its block gives. */
        Sprig(String name, int light) {
            this.name = name;
            this.item = Suppliers.memoize(() -> BuiltInRegistries.ITEM.getValue(
                    light > 0 ? Identifier.withDefaultNamespace(name) : Identifier.fromNamespaceAndPath(Nookworks.MODID, name)));
            this.light = light;
            this.lantern = true;
            this.hung = SoundEvents.LANTERN.placeSound().orElseThrow().value();
            this.taken = SoundEvents.LANTERN.breakSound().orElseThrow().value();
        }

        /** What {@code stack} hangs on a hook as, or NONE when it is nothing that does. */
        public static Sprig of(ItemStack stack) {
            return of(stack.getItem());
        }

        /** What {@code item} hangs on a hook as, or NONE when it is nothing that does. */
        public static Sprig of(Item item) {
            return BY_ITEM.get().getOrDefault(item, NONE);
        }

        /** The berries or the lantern it is, given back when it is taken off. */
        public Item item() {
            return this.item.get();
        }

        public boolean isLantern() {
            return this.lantern;
        }

        @Override
        public String getSerializedName() {
            return this.name;
        }
    }

    public HookBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACE, AttachFace.WALL).setValue(FACING, Direction.NORTH)
                .setValue(SPRIG, Sprig.NONE).setValue(WATERLOGGED, false));
    }

    /** The light of a hook as it is: a sprig of glow berries is a lamp, and a lantern gives its own. */
    public static int light(BlockState state) {
        return state.getValue(SPRIG).light;
    }

    /**
     * {@code state} with the lantern on it as {@code to} makes of it - its unlit one, or its lit one ({@link Lanterns}) -
     * or null when nothing hangs there that {@code to} knows.
     */
    public static @Nullable BlockState withLantern(BlockState state, Function<Block, @Nullable Block> to) {
        Block other = state.getValue(SPRIG).isLantern() ? to.apply(Block.byItem(state.getValue(SPRIG).item())) : null;
        Sprig sprig = other == null ? Sprig.NONE : Sprig.of(other.asItem());
        return sprig == Sprig.NONE ? null : state.setValue(SPRIG, sprig);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACE, FACING, SPRIG, WATERLOGGED);
    }

    /** Where a rope is tied on the hook at {@code pos}: the middle of its knot, round the foot of the upright. */
    public static Vec3 eye(BlockState state, BlockPos pos) {
        // The knot, KNOT_HEIGHT high, wound round the foot of the hook's upright and lying on the iron across under it
        // (the user, 2026-10-02: tied round the end of the shank, it looked threaded through the hook). Under a
        // ceiling round the shank, on the bend (its top at 11 pixels); on a wall round the point, on the shank (its
        // top at 9.5), the point 4.5 to 5.5 pixels out from the middle towards the wall. A tenth of a pixel sunk in,
        // so no face of the knot lies on one of the iron's.
        if (state.getValue(FACE) == AttachFace.CEILING) {
            return new Vec3(pos.getX() + 0.5, pos.getY() + (10.9 + KNOT_HEIGHT / 2) / 16, pos.getZ() + 0.5);
        }
        if (state.getValue(FACE) == AttachFace.FLOOR) { // only by a command: the ceiling's hook, stood on end
            return new Vec3(pos.getX() + 0.5, pos.getY() + (5.1 - KNOT_HEIGHT / 2) / 16, pos.getZ() + 0.5);
        }
        Direction wall = state.getValue(FACING).getOpposite();
        return new Vec3(pos.getX() + 0.5 + wall.getStepX() * 5.0 / 16, pos.getY() + (9.4 + KNOT_HEIGHT / 2) / 16,
                pos.getZ() + 0.5 + wall.getStepZ() * 5.0 / 16);
    }

    /**
     * The knot of a rope on a hook, in pixels: as high as the cord is thick, and {@code 2 * KNOT_HALF} across - a little
     * wider than the iron it is wound round, and clear of the point beside the shank under a ceiling.
     */
    public static final double KNOT_HALF = 0.9;
    public static final double KNOT_HEIGHT = 1.0;

    /** On a wall or under a ceiling: a hook stood on the floor would only trip someone. */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        boolean water = context.getLevel().getFluidState(context.getClickedPos()).isSourceOfType(Fluids.WATER);
        for (Direction direction : context.getNearestLookingDirections()) {
            if (direction == Direction.DOWN) {
                continue;
            }
            BlockState state = direction == Direction.UP
                    ? this.defaultBlockState().setValue(FACE, AttachFace.CEILING).setValue(FACING, context.getHorizontalDirection().getOpposite())
                    : this.defaultBlockState().setValue(FACE, AttachFace.WALL).setValue(FACING, direction.getOpposite());
            if (state.canSurvive(context.getLevel(), context.getClickedPos())) {
                return state.setValue(WATERLOGGED, water);
            }
        }
        return null;
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side,
            BlockPos neighbourPos, BlockState neighbourState, RandomSource random) {
        if (state.getValue(WATERLOGGED)) {
            ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        return super.updateShape(state, level, ticks, pos, side, neighbourPos, neighbourState, random);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource() : super.getFluidState(state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (state.getValue(SPRIG).isLantern()) {
            return (switch (state.getValue(FACE)) {
                case WALL -> WALL_LANTERN;
                case CEILING -> CEILING_LANTERN;
                case FLOOR -> FLOOR_LANTERN;
            }).get(state.getValue(FACING));
        }
        boolean sprig = state.getValue(SPRIG) != Sprig.NONE;
        if (state.getValue(FACE) == AttachFace.CEILING) {
            return sprig ? CEILING_SPRIG : CEILING;
        }
        if (state.getValue(FACE) == AttachFace.FLOOR) {
            return sprig ? FLOOR_SPRIG : FLOOR;
        }
        return (sprig ? WALL_SPRIG : WALL).get(state.getValue(FACING));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    /** Sweet berries prick only what is in the sprig, not the whole block round it; glow berries prick nothing. */
    @Override
    protected VoxelShape getEntityInsideCollisionShape(BlockState state, BlockGetter level, BlockPos pos, Entity entity) {
        return state.getValue(SPRIG) == Sprig.SWEET_BERRIES ? this.getShape(state, level, pos, CollisionContext.empty()) : Shapes.empty();
    }

    /**
     * A sprig of sweet berries does what the bush does: it slows what pushes through it, and pricks it if it moves -
     * up and down as well as across, so a spider climbing the wall is hurt as well as a mob walking into it. Foxes and
     * bees go through berry bushes unharmed, and through this.
     */
    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean precise) {
        if (state.getValue(SPRIG) != Sprig.SWEET_BERRIES || !(entity instanceof LivingEntity) || entity.is(EntityTypes.FOX)
                || entity.is(EntityTypes.BEE)) {
            return;
        }
        entity.makeStuckInBlock(state, new Vec3(0.8F, 0.75, 0.8F));
        if (level instanceof ServerLevel server) {
            Vec3 moved = entity.isClientAuthoritative() ? entity.getKnownMovement() : entity.oldPosition().subtract(entity.position());
            if (Math.abs(moved.x) >= 0.003 || Math.abs(moved.y) >= 0.003 || Math.abs(moved.z) >= 0.003) {
                entity.hurtServer(server, level.damageSources().sweetBerryBush(), 1.0F);
            }
        }
    }

    /** Mobs keep out of a sweet berry sprig as they keep out of the bush (vanilla's {@code pathfinding/damaging}). */
    @Override
    public @Nullable PathType getBlockPathType(BlockState state, BlockGetter level, BlockPos pos, @Nullable Mob mob) {
        return state.getValue(SPRIG) == Sprig.SWEET_BERRIES ? PathType.DAMAGING : super.getBlockPathType(state, level, pos, mob);
    }

    /**
     * Berries or a lantern hang on an empty hook; Thin Rope is tied by the rope itself (ThinRopeItem). A lantern is hung
     * and taken off only by a player who may build, as one hung on a rope is and as one is set down and broken: in
     * adventure mode a map's lights were there for the taking (r28). Berries are picked by anyone, as a bush's are.
     */
    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit) {
        Sprig sprig = Sprig.of(stack);
        if (sprig == Sprig.NONE || state.getValue(SPRIG) != Sprig.NONE) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (sprig.isLantern() && !player.mayBuild()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            level.setBlock(pos, state.setValue(SPRIG, sprig), Block.UPDATE_ALL);
            stack.consume(1, player);
            level.playSound(null, pos, sprig.hung, SoundSource.BLOCKS, 1.0F, 1.0F);
            level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
        }
        return InteractionResult.SUCCESS;
    }

    /**
     * An empty hand takes what hangs there back off, and the hook is bare again. Sneaking, it puts a lantern out instead
     * ({@link Lanterns}, before this is asked); and an unlit one it leaves to what is in the off hand, if that lights it.
     */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        Sprig sprig = state.getValue(SPRIG);
        if (sprig == Sprig.NONE || !player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS; // something in hand is used as it would be anywhere
        }
        if (sprig.isLantern() && !player.mayBuild()) {
            return InteractionResult.PASS;
        }
        if (withLantern(state, Lanterns::lit) != null && Lanterns.lighter(player.getOffhandItem())) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide() && (HeldClick.emptied(player) || HeldClick.repeats(player))) {
            return InteractionResult.SUCCESS; // the press that put the last one there or put the lantern out, not one to take it back
        }
        if (!level.isClientSide()) {
            level.setBlock(pos, state.setValue(SPRIG, Sprig.NONE), Block.UPDATE_ALL);
            // to the hand, as a Plate gives back: popResource drops nothing with block_drops off (round two of r21)
            ItemStack back = new ItemStack(sprig.item());
            if (!player.getInventory().add(back)) {
                player.drop(back, false, Prediction.PREDICTED);
            } else {
                // off the hand, as a Tray gives back: in it, the next click hung them on the hook again (seen on a server)
                TrayBlock.keepHandEmpty(player.getInventory());
            }
            level.playSound(null, pos, sprig.taken, SoundSource.BLOCKS, 1.0F, 1.0F);
            level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
        }
        return InteractionResult.SUCCESS;
    }
}

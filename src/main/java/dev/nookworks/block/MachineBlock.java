package dev.nookworks.block;

import dev.nookworks.machine.MachineBlockEntity;
import dev.nookworks.machine.WorkSounds;
import dev.nookworks.machine.MachineIO;
import dev.nookworks.machine.MachineInfo;
import dev.nookworks.machine.MachineMenu;
import dev.nookworks.mercury.MercuryNetwork;
import dev.nookworks.registry.ModSounds;
import dev.nookworks.rope.HeldClick;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import dev.nookworks.port.core.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import dev.nookworks.port.core.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;
import net.minecraft.world.ItemInteractionResult;
import dev.nookworks.port.core.ItemInteractions;
import dev.nookworks.port.core.BlockRemoval;
import dev.nookworks.port.core.RemovalHooks;

/**
 * Shared behaviour of Nookworks machines: a right-click opens a machine's screen whatever is in hand, and nothing goes
 * in by a click - it is filled through the screen, or by hoppers and pipes (the user, 2026-11-05: 「基本的には何か入れる
 * 時はGUI開いて入れる、もしくはホッパーなどの物流経由で入れる」). A machine without a screen shows its status in the
 * action bar to an empty hand; one worked by hand (a Hand Quern, the Oil Press) takes what it works on by a click, but
 * never gear - anything with durability, enchantments or a name.
 */
public abstract class MachineBlock extends BaseEntityBlock implements RemovalHooks {
    /**
     * The chance a working machine sounds when the client looks at it for particles - as vanilla's furnace crackles, at
     * its rate: every few seconds beside it, now and then from across the room, not a drone.
     */
    public static final float WORK_SOUND_CHANCE = 0.1F;

    protected MachineBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    /** No way through for mobs: it stands in their way (DECISIONS, "Mobs' way through"). */
    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    /** What the machine sounds of now and then while it works, as its block state shows; null while it stands. */
    public @Nullable SoundEvent workSound(BlockState state) {
        return null;
    }

    /**
     * Whether its sound keeps one pitch: a motor's does, as a pitch that wanders reads as a motor changing speed (the
     * user, 2026-10-11). Other machines' vary a little, as vanilla's campfire does.
     */
    protected boolean steadyPitch() {
        return false;
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        soundNowAndThen(level, pos, random, this.workSound(state), this.steadyPitch());
    }

    /** One of a working machine's sounds, now and then; see {@link #WORK_SOUND_CHANCE}. */
    public static void soundNowAndThen(Level level, BlockPos pos, RandomSource random, @Nullable SoundEvent sound) {
        soundNowAndThen(level, pos, random, sound, false);
    }

    /**
     * As {@link #soundNowAndThen(Level, BlockPos, RandomSource, SoundEvent)}, at one pitch if {@code steady}. How loud and
     * how often go by the player's settings, and no more than a few start in a second (dev.nookworks.machine.WorkSounds).
     */
    public static void soundNowAndThen(Level level, BlockPos pos, RandomSource random, @Nullable SoundEvent sound, boolean steady) {
        if (sound == null || !level.isClientSide() || random.nextFloat() >= WorkSounds.chance(WORK_SOUND_CHANCE)) {
            return;
        }
        float volume = WorkSounds.volume();
        if (volume > 0.0F && WorkSounds.mayStart(level.getGameTime())) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, sound, SoundSource.BLOCKS, volume,
                    steady ? 1.0F : 0.9F + random.nextFloat() * 0.2F, false);
        }
    }

    /**
     * A working machine's sound in step with what it shows - a press's stroke, a knife going in - and so at that moment,
     * not now and then: as loud as the player's setting for machines' work sounds asks (0 is off), with no limit on how
     * many start, its own motion being one. Client side; for an add-on's machines too (the sound audit, 2026-11-14:
     * nookTechnology's strokes, played of their own, went on at full with that setting at nothing).
     */
    public static void soundInStep(Level level, BlockPos pos, SoundEvent sound) {
        if (!level.isClientSide()) {
            return;
        }
        float volume = WorkSounds.volume();
        if (volume > 0.0F) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, sound, SoundSource.BLOCKS, volume,
                    0.95F + level.getRandom().nextFloat() * 0.1F, false);
        }
    }

    /** The ticker of a machine with a status lamp: the machine's own tick, then the lamp set from how it went. */
    protected static <E extends MachineBlockEntity> BlockEntityTicker<E> withLamp(
            BlockEntityTicker<E> tick) {
        return (level, pos, state, machine) -> {
            tick.tick(level, pos, state, machine);
            machine.showLamp(level, pos);
        };
    }

    /**
     * Whether its machine holds mercury, so that setting it down or taking it away changes the mercury lines too. Every
     * machine said so, and the dimension's every mercury walk was made again for a Crusher set down anywhere (the
     * performance audit, 2026-10-19).
     */
    protected boolean holdsMercury() {
        return false;
    }

    /** A machine set down or taken away changes what the energy network reaches. */
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!oldState.is(state.getBlock())) {
            MachineIO.networkChanged(level, pos);
            if (this.holdsMercury()) {
                MercuryNetwork.changed(level);
            }
        }
    }

    @Override
    public void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        // PORT: vanilla's part of affectNeighborsAfterRemoval runs in 1.21.1's super.onRemove
        Containers.updateNeighboursAfterDestroy(state, level, pos);
        MachineIO.networkChanged(level, pos);
        if (this.holdsMercury()) {
            MercuryNetwork.changed(level);
        }
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        // A machine with a screen is filled through it, or by hoppers and pipes: a click opens it whatever is held, as
        // vanilla's furnace does (the user, 2026-11-05). One worked by hand has none, and takes what goes in by a click.
        if (!(level.getBlockEntity(pos) instanceof MachineBlockEntity machine) || machine instanceof MachineInfo
                || !machine.canPlaceItem(0, stack) || isGear(stack)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        ItemStack held = machine.getItem(0);
        if (!held.isEmpty() && (!ItemStack.isSameItemSameComponents(held, stack) || held.getCount() >= held.getMaxStackSize())) {
            // something else is in the slot, or it is full: said, as at a tank (r21: the arm swung and nothing happened)
            if (!level.isClientSide()) {
                player.displayClientMessage(Component.translatable("message.nookworks.machine.will_not_take"), true);
            }
            return ItemInteractions.of(Clicks.REFUSED);
        }
        if (!level.isClientSide()) {
            // in creative the hand keeps its stack, as it does feeding a composter or a furnace: a copy goes in
            boolean keep = player.hasInfiniteMaterials();
            ItemStack slot = machine.getItem(0);
            if (slot.isEmpty()) {
                machine.setItem(0, keep ? stack.copy() : stack.split(stack.getCount()));
            } else if (ItemStack.isSameItemSameComponents(slot, stack)) {
                int move = Math.min(stack.getCount(), slot.getMaxStackSize() - slot.getCount());
                slot.grow(move);
                if (!keep) {
                    stack.shrink(move);
                }
                machine.setChanged();
            }
            // set in with a soft sound, as on the Grill or a Plate (r21: the hand machines took it in silence)
            level.playSound(null, pos, ModSounds.MACHINE_PUT.get(), SoundSource.BLOCKS, 0.6F, 1.0F);
            level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos); // a sculk sensor hears it, as at a Plate
        }
        return ItemInteractionResult.SUCCESS;
    }

    /** Something a player keeps rather than feeds a machine: worn, enchanted or named. */
    public static boolean isGear(ItemStack stack) {
        return stack.has(DataComponents.MAX_DAMAGE) || stack.isEnchanted()
                || stack.has(DataComponents.STORED_ENCHANTMENTS)
                || stack.has(DataComponents.CUSTOM_NAME);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        BlockEntity entity = level.getBlockEntity(pos);
        if (!(entity instanceof MachineInfo) && !player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS; // no screen, only a status line: what is in hand is used, a pipe set against it
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (entity instanceof MachineInfo) {
            if (HeldClick.repeats(player)) {
                return InteractionResult.SUCCESS; // the button held on from pouring the last bottle in, not a click for the screen
            }
            openScreen(player, entity);
        } else if (entity instanceof MachineBlockEntity machine) {
            player.displayClientMessage(machine.status(), true);
        }
        return InteractionResult.SUCCESS;
    }

    /** Opens the screen of a block entity that has one. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void openScreen(Player player, BlockEntity entity) {
        if (entity instanceof MachineInfo) {
            MachineMenu.open(player, (BlockEntity & MachineInfo) entity);
        }
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return AbstractContainerMenu.getRedstoneSignalFromBlockEntity(level.getBlockEntity(pos));
    }

    // PORT: 1.21.1 calls only onRemove where 26.3 calls the old block entity's preRemoveSideEffects and this
    // block's affectNeighborsAfterRemoval: BlockRemoval runs them in 26.3's order
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        BlockRemoval.onRemove(this, state, level, pos, newState, movedByPiston,
                () -> super.onRemove(state, level, pos, newState, movedByPiston));
    }
}

package dev.nookworks.block;

import java.util.Optional;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;

/**
 * Playing a block's own sounds as 26.4 keeps them: a {@code BlockSoundSet} out of a data registry, any of whose sounds may
 * be left out. A sound the set has not got is not played.
 */
public final class BlockSounds {
    /** Plays {@code sound}, if there is one, at the middle of {@code pos}. */
    public static void play(LevelAccessor level, @Nullable Entity except, BlockPos pos, Optional<Holder<SoundEvent>> sound,
            SoundSource source, float volume, float pitch) {
        sound.ifPresent(s -> level.playSound(except, pos, s, source, volume, pitch));
    }

    /** Plays {@code sound}, if there is one, at a point. */
    public static void play(Level level, @Nullable Entity except, double x, double y, double z, Optional<Holder<SoundEvent>> sound,
            SoundSource source, float volume, float pitch) {
        sound.ifPresent(s -> level.playSound(except, x, y, z, s, source, volume, pitch));
    }

    /**
     * One of vanilla's block sounds where a plain {@link SoundEvent} is wanted: 26.4 keeps them as
     * {@code SoundEvents.WOOD.placeSound()} and the like, each optional though vanilla's are always there.
     */
    public static SoundEvent event(Optional<Holder<SoundEvent>> sound) {
        return sound.map(Holder::value).orElseThrow();
    }

    private BlockSounds() {}
}

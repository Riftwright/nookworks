package dev.nookworks.client;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import dev.nookworks.Nookworks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.sound.PlayStreamingSourceEvent;

/**
 * The game's own music gives way to a jukebox (the user, 2026-12-29: 「ジュークボックスで音楽ならしたら、ワールドBGMフェードアウト
 * すればいいのに。うるさくない？」). Vanilla ties the two together nowhere: a disc plays over the music, and new music starts over a
 * disc. While a disc is heard here, the music playing fades out as vanilla fades it in the Pale Garden, and no other starts
 * ({@code MusicManagerMixin}). A player's own setting ({@link NookworksClientConfig#JUKEBOX_FADES_MUSIC}).
 * <p>
 * A disc is known by how it is played, not by the block: a long sound (streamed) under the Jukebox/Note Blocks slider. So
 * another mod's jukebox, one carried in a pack say, counts too, and note blocks and goat horns, which are short, do not.
 */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class JukeboxMusic {
    /** How long after a disc the next music may start at the soonest, in ticks: the disc can be changed in quiet. */
    public static final int QUIET_AFTER = 200;

    /** From this part of its full loudness on, a disc silences the music; a fainter one, far off, only lowers it. */
    private static final float SILENCES = 0.25F;

    /** The discs playing, added by the sound thread as each starts. */
    private static final Set<SoundInstance> PLAYING = ConcurrentHashMap.newKeySet();

    private JukeboxMusic() {}

    @SubscribeEvent
    static void onStream(PlayStreamingSourceEvent event) {
        if (event.getSound().getSource() == SoundSource.RECORDS) {
            PLAYING.add(event.getSound());
        }
    }

    /** How loud the loudest disc is where the player listens, 0 (none, or the player lets both play) to 1. */
    public static float heard(Minecraft minecraft) {
        if (PLAYING.isEmpty()) {
            return 0.0F;
        }
        SoundManager sounds = minecraft.getSoundManager();
        PLAYING.removeIf(disc -> !sounds.isActive(disc));
        if (!NookworksClientConfig.SPEC.isLoaded() || !NookworksClientConfig.JUKEBOX_FADES_MUSIC.get()
                || minecraft.options.getFinalSoundSourceVolume(SoundSource.RECORDS) <= 0.0F // turned right down: not heard
                || minecraft.gui.screen() != null && minecraft.gui.screen().getBackgroundMusic() != null) { // the credits have music of their own
            return 0.0F;
        }
        float loudest = 0.0F;
        for (SoundInstance disc : PLAYING) {
            loudest = Math.max(loudest, loudness(disc, sounds.getListenerTransform().position()));
        }
        return loudest;
    }

    private static float loudness(SoundInstance disc, Vec3 listener) {
        if (disc.getSound() == null) {
            return 0.0F;
        }
        float volume = disc.getVolume();
        double distance = disc.getAttenuation() == SoundInstance.Attenuation.NONE ? 0.0
                : new Vec3(disc.getX(), disc.getY(), disc.getZ()).distanceTo(disc.isRelative() ? Vec3.ZERO : listener);
        return loudness(volume, distance, disc.getSound().getAttenuationDistance(volume));
    }

    /** How loud a sound of {@code volume} is {@code distance} away, 0 to 1, as the sound engine has it: evenly down to nothing at {@code reach}. */
    public static float loudness(float volume, double distance, float reach) {
        return (float) (Math.clamp(volume, 0.0F, 1.0F) * Math.clamp(1.0 - distance / reach, 0.0, 1.0));
    }

    /** How much of its volume the music keeps beside a disc this loud ({@link #heard}). */
    public static float musicKeeps(float heard) {
        return 1.0F - Math.min(heard / SILENCES, 1.0F);
    }
}

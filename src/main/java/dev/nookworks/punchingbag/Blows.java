package dev.nookworks.punchingbag;

import java.util.ArrayList;
import java.util.List;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.syncher.EntityDataSerializer;

/**
 * The blows a Punching Bag took in a tick, as those who watch it are told of them, in the entity's own data: a recorded
 * game played back then rocks and counts as the game did. {@code number} goes up with each telling, so two tellings
 * alike are still two.
 */
public record Blows(int number, List<Blow> blows) {
    public static final Blows NONE = new Blows(0, List.of());
    /** Told in one tick at most: nobody reads more. */
    static final int MOST = 32;

    public static final StreamCodec<ByteBuf, Blows> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Blows::number,
            Blow.STREAM_CODEC.apply(ByteBufCodecs.list(MOST)), Blows::blows, Blows::new);
    public static final EntityDataSerializer<Blows> ENTITY_SERIALIZER = EntityDataSerializer.forValueType(STREAM_CODEC);

    /** What struck, as its number is coloured. */
    public enum Kind {
        PLAIN(0xFFFFFF),
        /** An add-on's word: a gun's shot to the head ({@link PunchingBagEntity#weakPoint}). */
        WEAK_POINT(0xFFB52E),
        CRITICAL(0xFF4B3A),
        FIRE(0xFF8A2B),
        MAGIC(0xC77DFF),
        BLAST(0xFFD75E),
        COLD(0x8FE3FF),
        LIGHTNING(0xFFF27A),
        /** Nobody's: a cactus, an anvil come down on it, a dispenser's arrow. */
        OTHER(0xC9C9C9);

        static final StreamCodec<ByteBuf, Kind> STREAM_CODEC = ByteBufCodecs.idMapper(id -> values()[Math.floorMod(id, values().length)], Kind::ordinal);

        private final int color;

        Kind(int color) {
            this.color = color;
        }

        public int color() {
            return this.color;
        }

        /** Drawn a size larger. */
        public boolean strong() {
            return this == WEAK_POINT || this == CRITICAL;
        }
    }

    /** One blow: the damage it did, and the way it pushed, in radians, from the east round by the south. */
    public record Blow(Kind kind, float damage, float way) {
        static final StreamCodec<ByteBuf, Blow> STREAM_CODEC = StreamCodec.composite(Kind.STREAM_CODEC, Blow::kind,
                ByteBufCodecs.FLOAT, Blow::damage, ByteBufCodecs.FLOAT, Blow::way, Blow::new);
    }

    /**
     * Those of these that are news to who last saw telling {@code seen}, with {@code many} blows in it: one told in parts,
     * as more came before it was sent, shows none twice. Public for tests.
     */
    public List<Blow> since(int seen, int many) {
        return this.blows.subList(this.number == seen ? Math.min(many, this.blows.size()) : 0, this.blows.size());
    }

    /** These and one more, told together. */
    Blows and(Blow blow) {
        if (this.blows.size() >= MOST) {
            return this;
        }
        List<Blow> more = new ArrayList<>(this.blows);
        more.add(blow);
        return new Blows(this.number, List.copyOf(more));
    }

    /** The next telling, of one blow so far. */
    Blows next(Blow blow) {
        return new Blows(this.number + 1, List.of(blow));
    }
}

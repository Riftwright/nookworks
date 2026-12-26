package dev.nookworks.registry;

import java.util.function.Supplier;

import dev.nookworks.Nookworks;
import dev.nookworks.furniture.SeatEntity;
import dev.nookworks.label.LabelEntity;
import dev.nookworks.pearl.ThrownLodePearl;
import dev.nookworks.poster.NookItemFrame;
import dev.nookworks.poster.PosterEntity;
import dev.nookworks.punchingbag.PunchingBagEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.entity.vehicle.boat.ChestBoat;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, Nookworks.MODID);

    public static final Supplier<EntityType<PosterEntity>> POSTER = ENTITY_TYPES.register("poster",
            () -> EntityType.Builder.<PosterEntity>of(PosterEntity::new, MobCategory.MISC)
                    .setOnlyOpCanSetNbt(true) // (no item of ours carries its data)
                    .sized(0.5F, 0.5F)
                    .clientTrackingRange(10)
                    .updateInterval(Integer.MAX_VALUE) // hanging entities never move on their own
                    .build(ResourceKey.create(Registries.ENTITY_TYPE, Nookworks.id("poster"))));

    /** Item frames of dark oak and of brass, and their glowing forms, built as vanilla's item frame is: see {@link NookItemFrame}. */
    public static final Supplier<EntityType<NookItemFrame>> DARK_OAK_ITEM_FRAME = itemFrame("dark_oak_item_frame");
    public static final Supplier<EntityType<NookItemFrame>> DARK_OAK_GLOW_ITEM_FRAME = itemFrame("dark_oak_glow_item_frame");
    public static final Supplier<EntityType<NookItemFrame>> BRASS_ITEM_FRAME = itemFrame("brass_item_frame");
    public static final Supplier<EntityType<NookItemFrame>> BRASS_GLOW_ITEM_FRAME = itemFrame("brass_glow_item_frame");

    private static Supplier<EntityType<NookItemFrame>> itemFrame(String name) {
        return ENTITY_TYPES.register(name, () -> EntityType.Builder.<NookItemFrame>of(NookItemFrame::new, MobCategory.MISC)
                .noLootTable()
                .sized(0.5F, 0.5F)
                .eyeHeight(0.0F)
                .clientTrackingRange(10)
                .noUpdateInterval()
                .dontTrackDeltas()
                .build(ResourceKey.create(Registries.ENTITY_TYPE, Nookworks.id(name))));
    }

    public static final Supplier<EntityType<LabelEntity>> LABEL = ENTITY_TYPES.register("label",
            () -> EntityType.Builder.<LabelEntity>of(LabelEntity::new, MobCategory.MISC)
                    .setOnlyOpCanSetNbt(true) // (no item of ours carries its data)
                    .sized(0.5F, 0.5F)
                    .clientTrackingRange(10)
                    .updateInterval(Integer.MAX_VALUE)
                    .build(ResourceKey.create(Registries.ENTITY_TYPE, Nookworks.id("label"))));

    /** Dawnwood's boats, sized and tracked as vanilla's are; each drops its own item. */
    public static final Supplier<EntityType<Boat>> DAWNWOOD_BOAT = ENTITY_TYPES.register("dawnwood_boat",
            () -> EntityType.Builder.<Boat>of(
                            (type, level) -> new Boat(type, level, () -> ModWoods.DAWNWOOD_BOAT.get()),
                            MobCategory.MISC)
                    .noLootTable().sized(1.375F, 0.5625F).eyeHeight(0.5625F).clientTrackingRange(10)
                    .build(ResourceKey.create(Registries.ENTITY_TYPE, Nookworks.id("dawnwood_boat"))));
    public static final Supplier<EntityType<ChestBoat>> DAWNWOOD_CHEST_BOAT = ENTITY_TYPES.register(
            "dawnwood_chest_boat",
            () -> EntityType.Builder.<ChestBoat>of(
                            (type, level) -> new ChestBoat(type, level, () -> ModWoods.DAWNWOOD_CHEST_BOAT.get()),
                            MobCategory.MISC)
                    .noLootTable().sized(1.375F, 0.5625F).eyeHeight(0.5625F).clientTrackingRange(10)
                    .build(ResourceKey.create(Registries.ENTITY_TYPE, Nookworks.id("dawnwood_chest_boat"))));

    /** A thrown Lode Pearl, sized and tracked as vanilla's ender pearl is. */
    public static final Supplier<EntityType<ThrownLodePearl>> LODE_PEARL = ENTITY_TYPES.register("lode_pearl",
            () -> EntityType.Builder.<ThrownLodePearl>of(ThrownLodePearl::new, MobCategory.MISC)
                    .noLootTable().sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(10)
                    .build(ResourceKey.create(Registries.ENTITY_TYPE, Nookworks.id("lode_pearl"))));

    /**
     * The seat a chair puts under a player.
     * <p>
     * It has to be saveable even though it is meant to be throwaway: the server refuses to mount anything whose
     * type cannot serialize. One that does come back from a save discards itself on its first tick, because by
     * then it has neither a rider nor a chair under it.
     */
    /** Vanilla's cushion in a colour vanilla lacks, sized and tracked as vanilla's (registry.ModRugs). */
    public static final Supplier<EntityType<net.minecraft.world.entity.decoration.Cushion>> NEW_CUSHION = ENTITY_TYPES.register("cushion",
            () -> EntityType.Builder.<net.minecraft.world.entity.decoration.Cushion>of(dev.nookworks.furniture.NewCushion::new, MobCategory.MISC)
                    .noLootTable()
                    .sized(1.0F, 0.25F)
                    .clientTrackingRange(10)
                    .updateInterval(Integer.MAX_VALUE)
                    .dontTrackDeltas()
                    .build(ResourceKey.create(Registries.ENTITY_TYPE, Nookworks.id("cushion"))));

    public static final Supplier<EntityType<SeatEntity>> SEAT = ENTITY_TYPES.register("seat",
            () -> EntityType.Builder.<SeatEntity>of(SeatEntity::new, MobCategory.MISC)
                    .sized(0.001F, 0.001F)
                    .noSummon()
                    .clientTrackingRange(8)
                    .build(ResourceKey.create(Registries.ENTITY_TYPE, Nookworks.id("seat"))));

    /**
     * A Punching Bag (dev.nookworks.punchingbag): as big as a zombie, its eyes at its neck, so that a shot at or above
     * the eyes - a headshot, where a gun mod knows them - is one to the head one sees.
     */
    public static final Supplier<EntityType<PunchingBagEntity>> PUNCHING_BAG = ENTITY_TYPES.register("punching_bag",
            () -> EntityType.Builder.<PunchingBagEntity>of(PunchingBagEntity::new, MobCategory.MISC)
                    .noLootTable().sized(0.6F, 1.95F).eyeHeight(PunchingBagEntity.NECK).clientTrackingRange(10)
                    .build(ResourceKey.create(Registries.ENTITY_TYPE, Nookworks.id("punching_bag"))));

    private ModEntities() {}
}

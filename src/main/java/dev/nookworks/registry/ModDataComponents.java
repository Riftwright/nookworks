package dev.nookworks.registry;

import java.util.List;
import java.util.function.Supplier;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

import dev.nookworks.Nookworks;
import dev.nookworks.carry.CarriedBlock;
import dev.nookworks.item.WandBox;
import dev.nookworks.item.WandMode;
import dev.nookworks.label.LabelText;
import dev.nookworks.photo.Photos;
import dev.nookworks.storage.StorageContents;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.Unit;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModDataComponents {
    public static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Nookworks.MODID);

    /**
     * A block carried with its block entity (dev.nookworks.carry.CarriedBlock), for any mod's item to hold - the add-on's
     * packed loads. Saved and sent whole, so nothing over CarriedBlock.MAX_BYTES goes in: Carrying.take keeps to it, a
     * value from a tied load or a chest boat may not.
     */
    public static final Supplier<DataComponentType<CarriedBlock>> CARRIED_BLOCK = COMPONENTS.registerComponentType("carried_block",
            b -> b.persistent(CarriedBlock.CODEC).networkSynchronized(CarriedBlock.STREAM_CODEC));

    /** Storage Chest contents carried by the item when the chest is broken. */
    public static final Supplier<DataComponentType<StorageContents>> STORAGE = COMPONENTS.registerComponentType("storage",
            b -> b.persistent(StorageContents.CODEC).networkSynchronized(StorageContents.STREAM_CODEC));

    /** The mob type of a spawner picked up with a Silk Touch hammer. */
    public static final Supplier<DataComponentType<EntityType<?>>> SPAWNER_ENTITY = COMPONENTS.registerComponentType("spawner_entity",
            b -> b.persistent(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.byNameCodec())
                    .networkSynchronized(ByteBufCodecs.registry(Registries.ENTITY_TYPE)));

    /** The Reinforced Building Wand's mode (BuildingWandItem); the plain wand has none. */
    public static final Supplier<DataComponentType<WandMode>> WAND_MODE = COMPONENTS.registerComponentType("wand_mode",
            b -> b.persistent(WandMode.CODEC).networkSynchronized(WandMode.STREAM_CODEC));

    /** The box the Reinforced Building Wand is marking out, while it is. */
    public static final Supplier<DataComponentType<WandBox>> WAND_BOX = COMPONENTS.registerComponentType("wand_box",
            b -> b.persistent(WandBox.CODEC).networkSynchronized(WandBox.STREAM_CODEC));

    /** Mercury (mB) in a Mercury Tank item. */
    public static final Supplier<DataComponentType<Integer>> MERCURY = COMPONENTS.registerComponentType("mercury",
            b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));

    /** What a Copper Tank item holds, kept when the tank is broken. */
    public static final Supplier<DataComponentType<SimpleFluidContent>> FLUID_CONTENTS =
            COMPONENTS.registerComponentType("fluid_contents", b -> b.persistent(SimpleFluidContent.CODEC)
                    .networkSynchronized(SimpleFluidContent.STREAM_CODEC));

    /**
     * The liquids a machine held when it was broken - mercury, oil, fuel, water - kept in its item as a Copper Tank
     * keeps its contents, and poured back in when it is set down again.
     */
    public static final Supplier<DataComponentType<List<SimpleFluidContent>>> HELD_FLUIDS =
            COMPONENTS.registerComponentType("held_fluids", b -> b.persistent(SimpleFluidContent.CODEC.listOf(1, 8))
                    .networkSynchronized(SimpleFluidContent.STREAM_CODEC.apply(ByteBufCodecs.list(8))));

    /**
     * The power a machine held when it was broken, kept in its item as its liquids are and put back when it is set
     * down again (see {@link dev.nookworks.machine.MachineBlockEntity#keepEnergy}).
     */
    public static final Supplier<DataComponentType<Integer>> HELD_ENERGY =
            COMPONENTS.registerComponentType("held_energy", b -> b.persistent(ExtraCodecs.NON_NEGATIVE_INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT));

    /**
     * The batches of biodiesel the caustic soda a Stirring Tank already took in still serves, kept in its item when it
     * is broken as its power and liquids are (see {@link dev.nookworks.mercury.StirringTankBlockEntity#catalystLeft}).
     */
    public static final Supplier<DataComponentType<Integer>> CATALYST_LEFT =
            COMPONENTS.registerComponentType("catalyst_left", b -> b.persistent(ExtraCodecs.NON_NEGATIVE_INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT));

    /**
     * The brews the blaze powder a Spawn Egg Brewer already took in still serves, kept in its item when it is broken, as
     * the Stirring Tank's soda is (the dupe and loss audit, 2026-10-19: up to nine brews were lost on every move).
     */
    public static final Supplier<DataComponentType<Integer>> BREWS_LEFT =
            COMPONENTS.registerComponentType("brews_left", b -> b.persistent(ExtraCodecs.NON_NEGATIVE_INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT));

    /** The tag a Precision Sorter's tag entry stands for (see {@link dev.nookworks.sorter.SorterTags}). */
    public static final Supplier<DataComponentType<TagKey<Item>>> SORTER_TAG =
            COMPONENTS.registerComponentType("sorter_tag", b -> b.persistent(TagKey.codec(Registries.ITEM))
                    // 26.3's TagKey.streamCodec: the tag's id, as the 1.21.1 codec writes it
                    .networkSynchronized(net.minecraft.resources.ResourceLocation.STREAM_CODEC
                            .map(id -> TagKey.create(Registries.ITEM, id), TagKey::location)));

    /**
     * The mod a Precision Sorter's mod entry stands for, by the namespace of its items' ids ("minecraft" for vanilla's):
     * the entry catches every item of it (see {@link dev.nookworks.sorter.SorterTags#modEntry}).
     */
    public static final Supplier<DataComponentType<String>> SORTER_MOD =
            COMPONENTS.registerComponentType("sorter_mod", b -> b.persistent(Codec.STRING.validate(ModDataComponents::namespace))
                    .networkSynchronized(ByteBufCodecs.STRING_UTF8));

    /** Which design a Poster item carries; absent means a blank sheet. */
    public static final Supplier<DataComponentType<ResourceLocation>> POSTER = COMPONENTS.registerComponentType("poster",
            b -> b.persistent(ResourceLocation.CODEC).networkSynchronized(ResourceLocation.STREAM_CODEC));

    /** What a Label is printed with: the item whose picture it shows. */
    public static final Supplier<DataComponentType<Holder<Item>>> LABEL =
            COMPONENTS.registerComponentType("label", b -> b.persistent(BuiltInRegistries.ITEM.holderByNameCodec())
                    .networkSynchronized(ByteBufCodecs.holderRegistry(Registries.ITEM)));

    /**
     * What a Wine Glass, a Mug or an add-on's vessel taken up from a table holds: water, or an add-on's drink
     * ({@link dev.nookworks.decor.TablewareBlock}). Set down again it holds it still; on a Wooden Tray it shows it.
     */
    public static final Supplier<DataComponentType<Holder<net.minecraft.world.level.material.Fluid>>> POURED =
            COMPONENTS.registerComponentType("poured", b -> b.persistent(BuiltInRegistries.FLUID.holderByNameCodec())
                    .networkSynchronized(ByteBufCodecs.holderRegistry(Registries.FLUID)));

    /** What a letter label says; see {@link dev.nookworks.label.LabelText}. */
    /** The game time a red-hot ingot came out of the fire (dev.nookworks.quench.Quenching): it cools from then. */
    public static final Supplier<DataComponentType<Long>> HEATED_AT = COMPONENTS.registerComponentType("heated_at",
            b -> b.persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.VAR_LONG));
    public static final Supplier<DataComponentType<String>> LABEL_TEXT = COMPONENTS.registerComponentType("label_text",
            b -> b.persistent(Codec.string(1, LabelText.MAX))
                    .networkSynchronized(ByteBufCodecs.stringUtf8(LabelText.MAX)));

    /** Whether a Magnet is switched on. */
    public static final Supplier<DataComponentType<Boolean>> MAGNET_ACTIVE = COMPONENTS.registerComponentType("magnet_active",
            b -> b.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));

    /** A Silk Touch axe's leaf gathering switched off (LeafGathering); absent, it is on. */
    public static final Supplier<DataComponentType<Boolean>> GATHERS_LEAVES = COMPONENTS.registerComponentType("gathers_leaves",
            b -> b.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));

    /** A Wrench's mode (Adjust or Recover); absent, it is Adjust. */
    public static final Supplier<DataComponentType<dev.nookworks.item.WrenchMode>> WRENCH_MODE = COMPONENTS.registerComponentType("wrench_mode",
            b -> b.persistent(dev.nookworks.item.WrenchMode.CODEC).networkSynchronized(dev.nookworks.item.WrenchMode.STREAM_CODEC));

    /** A Punching Bag's leather, by name; one freshly made is black. */
    public static final Supplier<DataComponentType<dev.nookworks.punchingbag.BagLeather>> PUNCHING_BAG_LEATHER = COMPONENTS.registerComponentType(
            "punching_bag_leather", b -> b.persistent(dev.nookworks.punchingbag.BagLeather.CODEC).networkSynchronized(dev.nookworks.punchingbag.BagLeather.STREAM_CODEC));

    /** The mob inside a filled Mob Bottle. */
    public static final Supplier<DataComponentType<EntityType<?>>> CAPTURED_ENTITY = COMPONENTS.registerComponentType("captured_entity",
            b -> b.persistent(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.byNameCodec())
                    .networkSynchronized(ByteBufCodecs.registry(Registries.ENTITY_TYPE)));

    /**
     * Everything about the mob in a filled Mob Bottle - its name, health, age, trades, what it carries - as the game
     * saves an entity. Released, the same mob comes back out. Absent on bottles filled before it existed (the type
     * alone, released as a fresh mob of that kind) and on the ones JEI shows.
     */
    public static final Supplier<DataComponentType<CustomData>> CAPTURED_DATA =
            COMPONENTS.registerComponentType("captured_data", b -> b.persistent(CustomData.CODEC)
                    .networkSynchronized(CustomData.STREAM_CODEC));

    /** The Spawner Link Sender a Spawner Link Receiver is paired with. */
    public static final Supplier<DataComponentType<GlobalPos>> SPAWNER_LINK = COMPONENTS.registerComponentType("spawner_link",
            b -> b.persistent(GlobalPos.CODEC).networkSynchronized(GlobalPos.STREAM_CODEC));
    /** Which setting-down of the paired sender the link was made with (see {@link dev.nookworks.spawner.SpawnerLinkSenderBlockEntity}). */
    public static final Supplier<DataComponentType<Long>> SPAWNER_LINK_STAMP = COMPONENTS.registerComponentType("spawner_link_stamp",
            b -> b.persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.VAR_LONG));

    /** The Horizontal Item Warp Sender a receiver is paired with (see {@link dev.nookworks.block.entity.HorizontalItemWarpReceiverBlockEntity}). */
    public static final Supplier<DataComponentType<GlobalPos>> WARP_LINK = COMPONENTS.registerComponentType("warp_link",
            b -> b.persistent(GlobalPos.CODEC).networkSynchronized(GlobalPos.STREAM_CODEC));
    /** Which setting-down of the paired warp sender the link was made with, as {@link #SPAWNER_LINK_STAMP} for spawners. */
    public static final Supplier<DataComponentType<Long>> WARP_LINK_STAMP = COMPONENTS.registerComponentType("warp_link_stamp",
            b -> b.persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.VAR_LONG));

    /** The photos a Camera keeps, by number, oldest first (see {@link dev.nookworks.photo.Photos}). */
    public static final Supplier<DataComponentType<List<Integer>>> CAMERA_PHOTOS = COMPONENTS.registerComponentType("camera_photos",
            b -> b.persistent(ExtraCodecs.POSITIVE_INT.listOf(0, Photos.KEPT))
                    .networkSynchronized(ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(Photos.KEPT))));

    /**
     * The dimension a Mob Bottle's mob was bottled in (MobBottleItem#filled), for the pack's quests: a villager rescued
     * from the If and set to work at home (quest advancement {@code rescued_trader}). Bottles filled before it have none.
     */
    public static final Supplier<DataComponentType<ResourceKey<Level>>> BOTTLED_IN = COMPONENTS.registerComponentType("bottled_in",
            b -> b.persistent(ResourceKey.codec(Registries.DIMENSION)).networkSynchronized(ResourceKey.streamCodec(Registries.DIMENSION)));

    /**
     * On a machine's item the Wrench's Recover mode took up with what it held still in it (WrenchRecovery): the machine
     * set down from it tells its placer (quest advancement {@code moved_machine}), and the mark goes with that.
     */
    public static final Supplier<DataComponentType<Unit>> RECOVERED = COMPONENTS.registerComponentType("recovered",
            b -> b.persistent(Unit.CODEC).networkSynchronized(net.minecraft.network.codec.StreamCodec.unit(Unit.INSTANCE)));

    /**
     * The flower a Cut Flower was cut from, by its item's id (dev.nookworks.decor.CutFlowers): its name, its look in the
     * hand and in a vase.
     */
    public static final Supplier<DataComponentType<ResourceLocation>> FLOWER = COMPONENTS.registerComponentType("flower",
            b -> b.persistent(ResourceLocation.CODEC).networkSynchronized(ResourceLocation.STREAM_CODEC));

    /** How far a Cut Flower's or a Dead Twig's stem has been cut back by the Fine Shears in a vase: one step or two. */
    public static final Supplier<DataComponentType<Integer>> STEM_CUT = COMPONENTS.registerComponentType("stem_cut",
            b -> b.persistent(Codec.intRange(1, 2)).networkSynchronized(ByteBufCodecs.VAR_INT));

    /**
     * How long a Cut Flower has left out of water, in ticks, when it has stood a while in an empty vessel; a fresh one
     * has none (dev.nookworks.decor.Vases#LIFE).
     */
    public static final Supplier<DataComponentType<Integer>> FRESHNESS = COMPONENTS.registerComponentType("freshness",
            b -> b.persistent(ExtraCodecs.NON_NEGATIVE_INT).networkSynchronized(ByteBufCodecs.VAR_INT));

    /** An id's namespace as the game allows one (lower case, digits, {@code _ . -}), or an error. */
    private static DataResult<String> namespace(String namespace) {
        return !namespace.isEmpty() && ResourceLocation.isValidNamespace(namespace) ? DataResult.success(namespace)
                : DataResult.error(() -> "Not a namespace: " + namespace);
    }

    private ModDataComponents() {}
}

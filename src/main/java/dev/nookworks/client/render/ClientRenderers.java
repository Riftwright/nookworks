package dev.nookworks.client.render;

import dev.nookworks.Nookworks;
import dev.nookworks.registry.ModBlockEntities;
import dev.nookworks.registry.ModEntities;
import dev.nookworks.registry.ModRope;
import dev.nookworks.registry.ModTravel;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.object.boat.BoatModel;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.BoatRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.client.event.ModelEvent;

/** Every entity and block entity renderer of the mod, their model layers and the standalone models they draw. */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public final class ClientRenderers {
    /** Dawnwood's boats: vanilla's boat models, with the textures at textures/entity/boat/ and chest_boat/dawnwood.png. */
    private static final ModelLayerLocation DAWNWOOD_BOAT =
            new ModelLayerLocation(Nookworks.id("boat/dawnwood"), "main");
    private static final ModelLayerLocation DAWNWOOD_CHEST_BOAT =
            new ModelLayerLocation(Nookworks.id("chest_boat/dawnwood"), "main");

    @SubscribeEvent
    static void registerLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(DAWNWOOD_BOAT, BoatModel::createBoatModel);
        event.registerLayerDefinition(DAWNWOOD_CHEST_BOAT, BoatModel::createChestBoatModel);
        event.registerLayerDefinition(RepairBoxModel.LAYERS.single(), RepairBoxModel::single);
        event.registerLayerDefinition(RepairBoxModel.LAYERS.left(), RepairBoxModel::left);
        event.registerLayerDefinition(RepairBoxModel.LAYERS.right(), RepairBoxModel::right);
        event.registerLayerDefinition(PunchingBagRenderer.BAG, PunchingBagModel::bag);
        event.registerLayerDefinition(PunchingBagRenderer.FOOT, PunchingBagModel::foot);
        event.registerLayerDefinition(PunchingBagRenderer.CHAIN, PunchingBagModel::chain);
        event.registerLayerDefinition(PunchingBagRenderer.MOUNT, PunchingBagModel::mount);
    }

    /**
     * Every renderer, in vanilla's client registries (26.4), keyed by its entity or block entity type's own id as
     * vanilla's {@code EntityRenderers.bootstrap} keys its. The types are registered before any client registry.
     * Vanilla's painting gets {@link FramedPaintingRenderer} through {@link #withFramedPaintings}: the registry takes no
     * second renderer for one of vanilla's types.
     */
    @SubscribeEvent
    static void registerRenderers(RegisterEvent event) {
        event.register(ClientRegistries.ENTITY_RENDERER, entities -> {
            entity(entities, ModEntities.POSTER.get(), PosterRenderer::new);
            entity(entities, ModEntities.DARK_OAK_ITEM_FRAME.get(), NookItemFrameRenderer::new);
            entity(entities, ModEntities.DARK_OAK_GLOW_ITEM_FRAME.get(), NookItemFrameRenderer::new);
            entity(entities, ModEntities.BRASS_ITEM_FRAME.get(), NookItemFrameRenderer::new);
            entity(entities, ModEntities.BRASS_GLOW_ITEM_FRAME.get(), NookItemFrameRenderer::new);
            entity(entities, ModEntities.SEAT.get(), SeatRenderer::new);
            entity(entities, ModEntities.NEW_CUSHION.get(), NewCushionRenderer::new);
            entity(entities, ModEntities.LABEL.get(), LabelRenderer::new);
            entity(entities, ModEntities.PUNCHING_BAG.get(), PunchingBagRenderer::new);
            entity(entities, ModEntities.LODE_PEARL.get(), ThrownItemRenderer::new);
            entity(entities, ModEntities.DAWNWOOD_BOAT.get(), c -> new BoatRenderer(c, DAWNWOOD_BOAT));
            entity(entities, ModEntities.DAWNWOOD_CHEST_BOAT.get(), c -> new BoatRenderer(c, DAWNWOOD_CHEST_BOAT));
            entity(entities, ModRope.ROPE_KNOT.get(), RopeKnotRenderer::new);
            entity(entities, ModRope.HUNG_ITEM.get(), HungItemRenderer::new);
            entity(entities, ModRope.HUNG_BANNER.get(), HungBannerRenderer::new);
            entity(entities, ModRope.TIED_LOAD.get(), TiedLoadRenderer::new);
        });
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, blockEntities -> {
            blockEntity(blockEntities, ModBlockEntities.LASER.get(), LaserBeamRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.REPAIR_BOX.get(), RepairBoxRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.MOTOR.get(), MotorRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.DRIVE_WHEEL.get(), DriveWheelRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.GRILL.get(), GrillRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.IRON_POT.get(), IronPotRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.KITCHEN_TAP.get(), KitchenTapRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.NUKADOKO.get(), NukadokoRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.OIL_PRESS.get(), c -> new CrankRenderer<>(c, CrankRenderer.OIL_PRESS));
            blockEntity(blockEntities, ModBlockEntities.RICE_POLISHER.get(), c -> new CrankRenderer<>(c, CrankRenderer.RICE_POLISHER));
            blockEntity(blockEntities, ModBlockEntities.HAND_QUERN.get(), c -> new CrankRenderer<>(c, CrankRenderer.HAND_QUERN));
            blockEntity(blockEntities, ModBlockEntities.VENT_FAN.get(), VentFanRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.TRAY.get(), TrayRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.DICE.get(), DiceRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.WARP_ANCHOR.get(), WarpAnchorRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.PLATE.get(), PlateRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.PLACED_BOWLS.get(), PlacedBowlsRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.PLACED_BOTTLES.get(), PlacedBottlesRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.TABLEWARE.get(), TablewareRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.SMALL_THINGS.get(), SmallThingsRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.PLACED_BOOKS.get(), PlacedBooksRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.BOOKEND.get(), BookendRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.NOODLE_MAKER.get(), c -> new CrankRenderer<>(c, CrankRenderer.NOODLE_MAKER));
            blockEntity(blockEntities, ModTravel.DAEMON_DOOR_ENTITY.get(), DaemonDoorRenderer::new);
            blockEntity(blockEntities, ModTravel.IF_MIRROR_ENTITY.get(), IfMirrorRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.STANDING_MIRROR.get(), StandingMirrorRenderer::new);
            blockEntity(blockEntities, ModBlockEntities.COPPER_PIPE.get(), c -> new PipePullRenderer<>(c, PipePullRenderer.COPPER));
            blockEntity(blockEntities, ModBlockEntities.EXPERIENCE_PIPE.get(), c -> new PipePullRenderer<>(c, PipePullRenderer.EXPERIENCE));
        });
    }

    private static <T extends Entity> void entity(RegisterEvent.RegisterHelper<EntityRendererProvider<?>> entities,
            EntityType<? extends T> type, EntityRendererProvider<T> renderer) {
        entities.register(BuiltInRegistries.ENTITY_TYPE.getKey(type), renderer);
    }

    private static <T extends BlockEntity, S extends BlockEntityRenderState> void blockEntity(
            RegisterEvent.RegisterHelper<BlockEntityRendererProvider<?, ?>> blockEntities, BlockEntityType<? extends T> type,
            BlockEntityRendererProvider<T, S> renderer) {
        blockEntities.register(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type), renderer);
    }

    /**
     * The entity renderers vanilla made, with vanilla's painting drawn by {@link FramedPaintingRenderer} (a frame round
     * a framed painting). For a client mixin on {@code EntityRenderers.createEntityRenderers}' return: 26.4's
     * entity_renderer registry refuses a second renderer for {@code minecraft:painting}.
     */
    public static Map<EntityType<?>, EntityRenderer<?, ?>> withFramedPaintings(Map<EntityType<?>, EntityRenderer<?, ?>> renderers,
            EntityRendererProvider.Context context) {
        Map<EntityType<?>, EntityRenderer<?, ?>> swapped = new HashMap<>(renderers);
        swapped.put(EntityTypes.PAINTING, new FramedPaintingRenderer(context));
        return Map.copyOf(swapped);
    }

    @SubscribeEvent
    static void registerModels(ModelEvent.RegisterStandalone event) {
        CrankRenderer.registerModels(event);
        MotorRenderer.registerModels(event);
        DriveWheelRenderer.registerModels(event);
        VentFanRenderer.registerModels(event);
        TableLots.registerModels(event);
        DiceRenderer.registerModels(event);
        WarpAnchorRenderer.registerModels(event);
        DishModels.registerModels(event);
        IronPotRenderer.registerModels(event);
        PlacedBooksRenderer.registerModels(event);
        HungItemRenderer.registerModels(event);
        PipePullRenderer.registerModels(event);
        NookItemFrameRenderer.registerModels(event);
    }

    private ClientRenderers() {}
}

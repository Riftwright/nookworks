package dev.nookworks.client.render;

import org.joml.Matrix4fc;

import com.mojang.math.Transformation;
import com.mojang.serialization.MapCodec;

import dev.nookworks.Nookworks;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.client.resources.model.sprite.TextureSlots;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * What a Wine Glass, a Mug or an add-on's vessel carried in the hand or on a tray holds, as a layer of its item's model
 * ({@code "type": "nookworks:poured"}, written otherwise as vanilla's {@code minecraft:model}): its faces are lit from where
 * their boxes ask ({@link BoxLight}), so the drink is of its own colour all round, as in a vessel set down.
 */
@EventBusSubscriber(modid = Nookworks.MODID, value = Dist.CLIENT)
public record PouredItemModel(CuboidItemModelWrapper.Unbaked plain) implements ItemModel.Unbaked {
    public static final MapCodec<PouredItemModel> CODEC = CuboidItemModelWrapper.Unbaked.MAP_CODEC.xmap(PouredItemModel::new, PouredItemModel::plain);

    @Override
    public void resolveDependencies(ResolvableModel.Resolver resolver) {
        this.plain.resolveDependencies(resolver);
    }

    /** As vanilla bakes a plain model, but for the light. */
    @Override
    public ItemModel bake(ItemModel.BakingContext context, Matrix4fc transformation) {
        ModelBaker baker = context.blockModelBaker();
        ResolvedModel model = baker.getModel(this.plain.model());
        TextureSlots textures = model.getTopTextureSlots();
        return new CuboidItemModelWrapper(this.plain.tints(),
                BoxLight.asAsked(model.bakeTopGeometry(textures, baker, BlockModelRotation.IDENTITY)),
                ModelRenderProperties.fromResolvedModel(baker, model, textures),
                Transformation.compose(transformation, this.plain.transformation()));
    }

    @Override
    public MapCodec<PouredItemModel> type() {
        return CODEC;
    }

    /** The model's type, in vanilla's client registry of them since 26.4. */
    @SubscribeEvent
    static void register(RegisterEvent event) {
        event.register(ClientRegistries.ITEM_MODEL_TYPE, Nookworks.id("poured"), () -> CODEC);
    }
}

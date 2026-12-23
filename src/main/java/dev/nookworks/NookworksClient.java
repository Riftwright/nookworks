package dev.nookworks;

import dev.nookworks.client.CameraView;
import dev.nookworks.client.PhotoTextures;
import dev.nookworks.client.PotLines;
import dev.nookworks.client.RecipeChoiceClient;
import dev.nookworks.client.Squint;
import dev.nookworks.client.gui.TradingCounterScreen;
import net.minecraft.client.Minecraft;
import dev.nookworks.client.gui.LodestoneNameScreen;
import dev.nookworks.pearl.LodestoneNames;
import dev.nookworks.client.LiquidLooks;
import dev.nookworks.client.NookworksClientConfig;
import dev.nookworks.client.gui.CrateScreen;
import dev.nookworks.client.gui.DestinationPanelScreen;
import dev.nookworks.client.gui.MachineScreen;
import dev.nookworks.client.gui.NestedTimerScreen;
import dev.nookworks.client.gui.PrintingPressScreen;
import dev.nookworks.client.gui.RepairBoxScreen;
import dev.nookworks.client.gui.SorterScreen;
import dev.nookworks.client.gui.SpawnEggBrewerScreen;
import dev.nookworks.client.gui.SpawnerControllerScreen;
import dev.nookworks.client.gui.StorageScreen;
import dev.nookworks.client.render.LabelIconRenderer;
import dev.nookworks.client.render.PhotoIconRenderer;
import dev.nookworks.client.render.RedHotLook;
import dev.nookworks.client.render.UnlitCampfireLook;
import dev.nookworks.client.render.RepairBoxItemRenderer;
import dev.nookworks.darkmatter.DarkMatter;
import dev.nookworks.experience.ExperienceFluids;
import dev.nookworks.machine.LootSummaries;
import dev.nookworks.mercury.MercuryFluids;
import dev.nookworks.oil.OilFluids;
import dev.nookworks.registry.ModMenus;
import net.minecraft.client.multiplayer.ClientLevel;
import dev.nookworks.port.render.FluidModel;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.Material;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import dev.nookworks.port.render.RegisterFluidModelsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import dev.nookworks.port.render.RegisterConditionalItemModelPropertyEvent;
import dev.nookworks.port.render.RegisterSpecialModelRendererEvent;
import dev.nookworks.port.render.FluidTintSource;
import dev.nookworks.client.gui.NookworksConfigScreen;
import dev.nookworks.feature.WorldPartsEditing;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = Nookworks.MODID, dist = Dist.CLIENT)
public class NookworksClient {
    public NookworksClient(ModContainer container, IEventBus modEventBus) {
        modEventBus.addListener(NookworksClient::registerScreens);
        modEventBus.addListener(NookworksClient::registerFluidModels);
        modEventBus.addListener(LiquidLooks::register);
        RecipeChoiceClient.init(); // the server's word on what a crafting grid could make reaches it
        modEventBus.addListener(Squint::registerKeys);
        // PORT: 1.21.1 draws a sign from the wood type's own sign textures, which the client is told of at setup
        modEventBus.addListener((net.neoforged.fml.event.lifecycle.FMLClientSetupEvent event) -> event.enqueueWork(
                () -> net.minecraft.client.renderer.Sheets.addWoodType(dev.nookworks.registry.ModWoods.DAWNWOOD_TYPE)));
        // PORT: Squint and TrayCarry pose the arms from RenderPlayerEvent.Pre (subscribed in their classes): 1.21.1 has no
        // render state modifiers
        // the Camera: its viewfinder, the photos the server sends, and a photo poster's item showing its picture
        modEventBus.addListener(CameraView::registerLayer);
        PhotoTextures.init();
        PotLines.init(); // an Iron Pot's contents on the action bar, fitted to the screen
        RedHotLook.register(modEventBus); // a red-hot ingot cooling in a chest, and its heat left
        UnlitCampfireLook.register(modEventBus); // a campfire item unlit while campfires are set down unlit
        modEventBus.addListener((RegisterSpecialModelRendererEvent event) -> event.register(
                PhotoIconRenderer.TYPE, PhotoIconRenderer.Unbaked.MAP_CODEC));
        modEventBus.addListener((RegisterConditionalItemModelPropertyEvent event) -> event.register(
                PhotoIconRenderer.TYPE, PhotoIconRenderer.IsPhoto.MAP_CODEC));
        // a label's item shows what it prints (items/label.json lays it over the plain card)
        modEventBus.addListener((RegisterSpecialModelRendererEvent event) -> event.register(
                LabelIconRenderer.TYPE, LabelIconRenderer.Unbaked.MAP_CODEC));
        // the Repair Box's item, with the handle its lid has in the world (vanilla's chest item model has none)
        modEventBus.addListener((RegisterSpecialModelRendererEvent event) -> event.register(
                RepairBoxItemRenderer.TYPE, RepairBoxItemRenderer.Unbaked.MAP_CODEC));
        // a Plate lifted with its food shows the food on its item
        modEventBus.addListener((RegisterSpecialModelRendererEvent event) -> event.register(
                dev.nookworks.client.render.PlateItemRenderer.TYPE, dev.nookworks.client.render.PlateItemRenderer.Unbaked.MAP_CODEC));
        // a Wooden Tray lifted with its food shows the food on its item
        modEventBus.addListener((RegisterSpecialModelRendererEvent event) -> event.register(
                dev.nookworks.client.render.TrayItemRenderer.TYPE, dev.nookworks.client.render.TrayItemRenderer.Unbaked.MAP_CODEC));
        container.registerConfig(ModConfig.Type.CLIENT, NookworksClientConfig.SPEC);
        // the loot tables and the pot recipes a server sent are its own: the next one, or a world of one's own, sends its
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
            LootSummaries.forget();
            dev.nookworks.cooking.PotRecipe.received(java.util.List.of());
        });
        // Dark Matter's disc coming or going: the sections it reaches, and their neighbours' smooth light, are drawn again.
        DarkMatter.redraw = (level, centre) -> {
            if (level instanceof ClientLevel client) {
                int r = DarkMatter.RADIUS + 1;
                // PORT: 26.3's ClientLevel.setSectionRangeDirty, as 1.21.1's renderer marks one section at a time
                var sections = Minecraft.getInstance().levelRenderer;
                for (int x = (centre.getX() - r) >> 4; x <= (centre.getX() + r) >> 4; x++) {
                    for (int y = (centre.getY() - DarkMatter.BELOW - 1) >> 4; y <= (centre.getY() + DarkMatter.ABOVE + 1) >> 4; y++) {
                        for (int z = (centre.getZ() - r) >> 4; z <= (centre.getZ() + r) >> 4; z++) {
                            sections.setSectionDirty(x, y, z);
                        }
                    }
                }
            }
        };
        // carpets laid under things: a chunk's list arriving draws its sections again
        dev.nookworks.client.CarpetUnderlayClient.install();
        // lodestones' names: the box to rename one, and another world's names forgotten on leaving
        LodestoneNames.editor = pos -> Minecraft.getInstance().setScreen(new LodestoneNameScreen(pos));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> LodestoneNames.clientForget());
        // Mods > Nookworks > Config: the configs (labels from nookworks.configuration.* lang keys) and, in a world, its parts
        container.registerExtensionPoint(IConfigScreenFactory.class, NookworksConfigScreen::new);
        // the server's word on this world: its screen of settings, or that screen again as it now is (locked from it)
        WorldPartsEditing.shown = view -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.screen instanceof dev.nookworks.client.gui.WorldSettingsScreen open && open.inGame()) {
                open.heard(view);
            } else {
                minecraft.setScreen(dev.nookworks.client.gui.WorldSettingsScreen.playing(minecraft.screen, view));
            }
        };
    }

    /**
     * Our liquids are drawn with their own still/flowing textures (no tint); what they look like from inside is
     * {@link dev.nookworks.client.LiquidLooks}. PORT: 26.3's material names a block-atlas texture; 1.21.1's names the atlas too.
     */
    private static void registerFluidModels(RegisterFluidModelsEvent event) {
        event.register(new FluidModel.Unbaked(
                new Material(TextureAtlas.LOCATION_BLOCKS, Nookworks.id("block/mercury_still")),
                new Material(TextureAtlas.LOCATION_BLOCKS, Nookworks.id("block/mercury_flow")),
                null, (FluidTintSource) null),
                MercuryFluids.SOURCE.get(), MercuryFluids.FLOWING.get());
        event.register(new FluidModel.Unbaked(
                new Material(TextureAtlas.LOCATION_BLOCKS, Nookworks.id("block/liquid_experience_still")),
                new Material(TextureAtlas.LOCATION_BLOCKS, Nookworks.id("block/liquid_experience_flow")),
                null, (FluidTintSource) null),
                ExperienceFluids.SOURCE.get(), ExperienceFluids.FLOWING.get());
        event.register(new FluidModel.Unbaked(
                new Material(TextureAtlas.LOCATION_BLOCKS, Nookworks.id("block/vegetable_oil_still")),
                new Material(TextureAtlas.LOCATION_BLOCKS, Nookworks.id("block/vegetable_oil_flow")),
                null, (FluidTintSource) null),
                OilFluids.SOURCE.get(), OilFluids.FLOWING.get());
        event.register(new FluidModel.Unbaked(
                new Material(TextureAtlas.LOCATION_BLOCKS, Nookworks.id("block/biodiesel_still")),
                new Material(TextureAtlas.LOCATION_BLOCKS, Nookworks.id("block/biodiesel_flow")),
                null, (FluidTintSource) null),
                OilFluids.BIODIESEL.get(), OilFluids.FLOWING_BIODIESEL.get());
        event.register(new FluidModel.Unbaked(
                new Material(TextureAtlas.LOCATION_BLOCKS, Nookworks.id("block/methanol_still")),
                new Material(TextureAtlas.LOCATION_BLOCKS, Nookworks.id("block/methanol_flow")),
                null, (FluidTintSource) null),
                OilFluids.METHANOL.get(), OilFluids.FLOWING_METHANOL.get());
        event.register(new FluidModel.Unbaked(
                new Material(TextureAtlas.LOCATION_BLOCKS, Nookworks.id("block/wood_vinegar_still")),
                new Material(TextureAtlas.LOCATION_BLOCKS, Nookworks.id("block/wood_vinegar_flow")),
                null, (FluidTintSource) null),
                OilFluids.WOOD_VINEGAR.get(), OilFluids.FLOWING_WOOD_VINEGAR.get());
    }

    private static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.SORTER.get(), SorterScreen::new);
        event.register(ModMenus.STORAGE.get(), StorageScreen::new);
        event.register(ModMenus.SPAWNER_CONTROLLER.get(), SpawnerControllerScreen::new);
        event.register(ModMenus.SPAWN_EGG_BREWER.get(), SpawnEggBrewerScreen::new);
        event.register(ModMenus.PRINTING_PRESS.get(), PrintingPressScreen::new);
        event.register(ModMenus.REPAIR_BOX.get(), RepairBoxScreen::new);
        event.register(ModMenus.MACHINE.get(), MachineScreen::new);
        event.register(ModMenus.CRATE.get(), CrateScreen::new);
        event.register(ModMenus.NESTED_TIMER.get(), NestedTimerScreen::new);
        event.register(ModMenus.DESTINATION_PANEL.get(), DestinationPanelScreen::new);
        event.register(ModMenus.TRADING_COUNTER.get(), TradingCounterScreen::new);
    }
}

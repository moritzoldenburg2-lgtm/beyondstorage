package de.mts.beyondstorage.neoforge.client;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import de.mts.beyondstorage.neoforge.client.model.NetworkCableDynamicModel;
import de.mts.beyondstorage.neoforge.client.model.ServerRackDynamicModel;
import de.mts.beyondstorage.neoforge.client.network.ClientPayloadHandlers;
import de.mts.beyondstorage.neoforge.client.renderer.AccessPointRangeRenderer;
import de.mts.beyondstorage.neoforge.client.renderer.CableBusHighlightRenderer;
import de.mts.beyondstorage.neoforge.client.renderer.ClientRackAnimationTracker;
import de.mts.beyondstorage.neoforge.client.renderer.RackFrontHighlightRenderer;
import de.mts.beyondstorage.neoforge.client.renderer.ServerRackBlockEntityRenderer;
import de.mts.beyondstorage.neoforge.client.screen.AccessPointScreen;
import de.mts.beyondstorage.neoforge.client.screen.CondensateExtractorScreen;
import de.mts.beyondstorage.neoforge.client.screen.MachineGateScreen;
import de.mts.beyondstorage.neoforge.client.screen.ServerRackScreen;
import de.mts.beyondstorage.neoforge.network.AccessPointTelemetryPayload;
import de.mts.beyondstorage.neoforge.network.ExtractorTelemetryPayload;
import de.mts.beyondstorage.neoforge.network.MachineGateTelemetryPayload;
import de.mts.beyondstorage.neoforge.network.RackTelemetryPayload;
import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
import de.mts.beyondstorage.neoforge.registry.ModFluids;
import de.mts.beyondstorage.neoforge.registry.ModMenus;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterBlockStateModels;
import net.neoforged.neoforge.client.event.RegisterFluidModelsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.fluid.FluidTintSources;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Client-only entrypoint registering tinted fluid models, dynamic 16U rack model, slide BER,
 * front-face highlight renderer, AP chunk range overlay, container screens, and clientbound payload handlers.
 * Isolated behind {@link Dist#CLIENT} so dedicated servers never load client classes.
 */
@Mod(value = BeyondStorageMod.MOD_ID, dist = Dist.CLIENT)
public final class BeyondStorageClient {
    private static final Material WATER_STILL = new Material(Identifier.withDefaultNamespace("block/water_still"));
    private static final Material WATER_FLOW = new Material(Identifier.withDefaultNamespace("block/water_flow"));
    private static final Material WATER_OVERLAY = new Material(Identifier.withDefaultNamespace("block/water_overlay"));

    public BeyondStorageClient(IEventBus modEventBus) {
        modEventBus.addListener(BeyondStorageClient::onRegisterFluidModels);
        modEventBus.addListener(BeyondStorageClient::onRegisterBlockStateModels);
        modEventBus.addListener(BeyondStorageClient::onRegisterSelectItemModelProperties);
        modEventBus.addListener(BeyondStorageClient::onRegisterRenderers);
        modEventBus.addListener(BeyondStorageClient::onRegisterMenuScreens);
        modEventBus.addListener(BeyondStorageClient::onRegisterClientPayloads);
        modEventBus.addListener(de.mts.beyondstorage.neoforge.datagen.ModDataGenerators::registerClientProviders);

        ServerRackBlockEntity.setClientAnimationRegistrar(ClientRackAnimationTracker::track);
        NeoForge.EVENT_BUS.addListener(ClientRackAnimationTracker::onClientTickPost);
        NeoForge.EVENT_BUS.addListener(RackFrontHighlightRenderer::onExtractBlockOutline);
        NeoForge.EVENT_BUS.addListener(CableBusHighlightRenderer::onExtractBlockOutline);
        NeoForge.EVENT_BUS.addListener(AccessPointRangeRenderer::onExtractLevelRenderState);
        NeoForge.EVENT_BUS.addListener(AccessPointRangeRenderer::onSubmitCustomGeometry);
        NeoForge.EVENT_BUS.addListener(BeyondStorageClient::onItemTooltip);
    }

    private static void onItemTooltip(net.neoforged.neoforge.event.entity.player.ItemTooltipEvent event) {
        Long partitionId = event.getItemStack().get(de.mts.beyondstorage.neoforge.registry.ModDataComponents.DRIVE_PARTITION.get());
        if (partitionId != null && partitionId > 0L) {
            event.getToolTip().add(
                    net.minecraft.network.chat.Component.translatable("beyondstorage.tooltip.drive.partition", partitionId)
                            .withColor(de.mts.beyondstorage.neoforge.client.ui.UiTokens.ACCENT_CYAN)
            );
        }
        de.mts.beyondstorage.neoforge.component.ServerHardwareComponent serverHardware =
                event.getItemStack().get(de.mts.beyondstorage.neoforge.registry.ModDataComponents.SERVER_HARDWARE.get());
        if (serverHardware != null && serverHardware.bezelId().isPresent()) {
            Identifier bezelId = serverHardware.bezelId().get();
            if (de.mts.beyondstorage.neoforge.hardware.BezelCatalog.isBezelItemId(bezelId)) {
                event.getToolTip().add(
                        net.minecraft.network.chat.Component.translatable(
                                "tooltip.beyondstorage.server_bezel",
                                net.minecraft.network.chat.Component.translatable("item.beyondstorage." + bezelId.getPath())
                        ).withStyle(net.minecraft.ChatFormatting.GRAY)
                );
            }
        }
    }

    private static void onRegisterSelectItemModelProperties(
            net.neoforged.neoforge.client.event.RegisterSelectItemModelPropertyEvent event
    ) {
        event.register(
                de.mts.beyondstorage.neoforge.client.item.ServerBezelSelectProperty.ID,
                de.mts.beyondstorage.neoforge.client.item.ServerBezelSelectProperty.TYPE
        );
    }

    private static void onRegisterBlockStateModels(RegisterBlockStateModels event) {
        event.registerModel(ServerRackDynamicModel.MODEL_ID, ServerRackDynamicModel.Unbaked.MAP_CODEC);
        event.registerModel(NetworkCableDynamicModel.MODEL_ID, NetworkCableDynamicModel.Unbaked.MAP_CODEC);
        event.registerModel(
                de.mts.beyondstorage.neoforge.client.model.CondensateExtractorDynamicModel.MODEL_ID,
                de.mts.beyondstorage.neoforge.client.model.CondensateExtractorDynamicModel.Unbaked.MAP_CODEC
        );
    }

    private static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModBlockEntities.SERVER_RACK.get(), ServerRackBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(
                ModBlockEntities.CONDENSATE_BASIN.get(),
                de.mts.beyondstorage.neoforge.client.renderer.CondensateBasinBlockEntityRenderer::new
        );
        event.registerBlockEntityRenderer(
                ModBlockEntities.WAFER_PRESS.get(),
                de.mts.beyondstorage.neoforge.client.renderer.WaferPressBlockEntityRenderer::new
        );
        event.registerBlockEntityRenderer(
                ModBlockEntities.RESEARCH_BAY.get(),
                de.mts.beyondstorage.neoforge.client.renderer.ResearchBayBlockEntityRenderer::new
        );
    }

    private static void onRegisterMenuScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.SERVER_RACK.get(), ServerRackScreen::new);
        event.register(ModMenus.MACHINE_GATE.get(), MachineGateScreen::new);
        event.register(ModMenus.CONDENSATE_EXTRACTOR.get(), CondensateExtractorScreen::new);
        event.register(ModMenus.ACCESS_POINT.get(), AccessPointScreen::new);
        event.register(ModMenus.TERMINAL.get(), de.mts.beyondstorage.neoforge.client.screen.TerminalScreen::new);
        event.register(ModMenus.WAFER_PRESS.get(), de.mts.beyondstorage.neoforge.client.screen.WaferPressScreen::new);
        event.register(ModMenus.SERVER_BENCH.get(), de.mts.beyondstorage.neoforge.client.screen.ServerBenchScreen::new);
        event.register(ModMenus.RESEARCH_BAY.get(), de.mts.beyondstorage.neoforge.client.screen.ResearchBayScreen::new);
        event.register(ModMenus.ROUTER_CONFIG.get(), de.mts.beyondstorage.neoforge.client.screen.RouterConfigScreen::new);
    }

    private static void onRegisterClientPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(RackTelemetryPayload.TYPE, ClientPayloadHandlers::handleRackTelemetry);
        event.register(MachineGateTelemetryPayload.TYPE, ClientPayloadHandlers::handleGateTelemetry);
        event.register(ExtractorTelemetryPayload.TYPE, ClientPayloadHandlers::handleExtractorTelemetry);
        event.register(AccessPointTelemetryPayload.TYPE, ClientPayloadHandlers::handleApTelemetry);
        event.register(de.mts.beyondstorage.neoforge.network.TerminalSnapshotPayload.TYPE, ClientPayloadHandlers::handleTerminalSnapshot);
        event.register(de.mts.beyondstorage.neoforge.network.WaferPressTelemetryPayload.TYPE, ClientPayloadHandlers::handleWaferPressTelemetry);
        event.register(de.mts.beyondstorage.neoforge.network.ResearchBayTelemetryPayload.TYPE, ClientPayloadHandlers::handleResearchBayTelemetry);
        event.register(de.mts.beyondstorage.neoforge.network.RouterConfigTelemetryPayload.TYPE, ClientPayloadHandlers::handleRouterConfigTelemetry);
    }

    private static void onRegisterFluidModels(RegisterFluidModelsEvent event) {
        event.register(
                new FluidModel.Unbaked(WATER_STILL, WATER_FLOW, WATER_OVERLAY,
                        FluidTintSources.constant(ModFluids.COLOR_LIQUID_MONOSILICON)),
                ModFluids.LIQUID_MONOSILICON_SOURCE,
                ModFluids.LIQUID_MONOSILICON_FLOWING
        );
        event.register(
                new FluidModel.Unbaked(WATER_STILL, WATER_FLOW, WATER_OVERLAY,
                        FluidTintSources.constant(ModFluids.COLOR_DOPED_PHOTONIC_FLUID)),
                ModFluids.DOPED_PHOTONIC_FLUID_SOURCE,
                ModFluids.DOPED_PHOTONIC_FLUID_FLOWING
        );
        event.register(
                new FluidModel.Unbaked(WATER_STILL, WATER_FLOW, WATER_OVERLAY,
                        FluidTintSources.constant(ModFluids.COLOR_DIELECTRIC_COOLANT)),
                ModFluids.DIELECTRIC_COOLANT_SOURCE,
                ModFluids.DIELECTRIC_COOLANT_FLOWING
        );
    }
}

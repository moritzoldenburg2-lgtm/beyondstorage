package de.mts.beyondstorage.neoforge.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Common network payload registration (protocol version {@code "1"}).
 * Client-only handlers are registered separately in {@code BeyondStorageClient} to preserve
 * strict dedicated-server isolation.
 */
public final class ModNetworking {
    public static final String PROTOCOL_VERSION = "1";

    private ModNetworking() {
    }

    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL_VERSION);
        registrar.playToClient(RackTelemetryPayload.TYPE, RackTelemetryPayload.STREAM_CODEC);
        registrar.playToServer(RackActionPayload.TYPE, RackActionPayload.STREAM_CODEC, RackActionPayload::handleOnServer);
        registrar.playToClient(MachineGateTelemetryPayload.TYPE, MachineGateTelemetryPayload.STREAM_CODEC);
        registrar.playToServer(MachineGateActionPayload.TYPE, MachineGateActionPayload.STREAM_CODEC, MachineGateActionPayload::handleOnServer);
        registrar.playToClient(ExtractorTelemetryPayload.TYPE, ExtractorTelemetryPayload.STREAM_CODEC);
        registrar.playToServer(ExtractorActionPayload.TYPE, ExtractorActionPayload.STREAM_CODEC, ExtractorActionPayload::handleOnServer);
        registrar.playToClient(AccessPointTelemetryPayload.TYPE, AccessPointTelemetryPayload.STREAM_CODEC);
        registrar.playToServer(AccessPointActionPayload.TYPE, AccessPointActionPayload.STREAM_CODEC, AccessPointActionPayload::handleOnServer);
        registrar.playToClient(
                de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageDeltaPayload.TYPE,
                de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageDeltaPayload.STREAM_CODEC
        );
        registrar.playToClient(
                de.mts.beyondstorage.neoforge.network.terminal.TerminalComputeDeltaPayload.TYPE,
                de.mts.beyondstorage.neoforge.network.terminal.TerminalComputeDeltaPayload.STREAM_CODEC
        );
        registrar.playToClient(
                de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload.TYPE,
                de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload.STREAM_CODEC
        );
        registrar.playToClient(
                de.mts.beyondstorage.neoforge.network.terminal.TerminalRecipesDeltaPayload.TYPE,
                de.mts.beyondstorage.neoforge.network.terminal.TerminalRecipesDeltaPayload.STREAM_CODEC
        );
        registrar.playToClient(
                de.mts.beyondstorage.neoforge.network.terminal.TerminalPlanPreviewPayload.TYPE,
                de.mts.beyondstorage.neoforge.network.terminal.TerminalPlanPreviewPayload.STREAM_CODEC
        );
        registrar.playToServer(
                de.mts.beyondstorage.neoforge.network.terminal.TerminalActionPayload.TYPE,
                de.mts.beyondstorage.neoforge.network.terminal.TerminalActionPayload.STREAM_CODEC,
                de.mts.beyondstorage.neoforge.network.terminal.TerminalActionPayload::handleOnServer
        );
        registrar.playToClient(WaferPressTelemetryPayload.TYPE, WaferPressTelemetryPayload.STREAM_CODEC);
        registrar.playToClient(ServerBenchTelemetryPayload.TYPE, ServerBenchTelemetryPayload.STREAM_CODEC);
        registrar.playToServer(ServerBenchActionPayload.TYPE, ServerBenchActionPayload.STREAM_CODEC, ServerBenchActionPayload::handleOnServer);
        registrar.playToClient(ResearchBayTelemetryPayload.TYPE, ResearchBayTelemetryPayload.STREAM_CODEC);
        registrar.playToServer(ResearchBayActionPayload.TYPE, ResearchBayActionPayload.STREAM_CODEC, ResearchBayActionPayload::handleOnServer);
        registrar.playToClient(RouterConfigTelemetryPayload.TYPE, RouterConfigTelemetryPayload.STREAM_CODEC);
        registrar.playToServer(RouterConfigActionPayload.TYPE, RouterConfigActionPayload.STREAM_CODEC, RouterConfigActionPayload::handleOnServer);
        registrar.playToServer(KvmOpenTerminalPayload.TYPE, KvmOpenTerminalPayload.STREAM_CODEC, KvmOpenTerminalPayload::handleOnServer);
        registrar.playToServer(TopLoaderActionPayload.TYPE, TopLoaderActionPayload.STREAM_CODEC, TopLoaderActionPayload::handleOnServer);
        registrar.playToClient(TopLoaderGridTelemetryPayload.TYPE, TopLoaderGridTelemetryPayload.STREAM_CODEC);
        registrar.playToServer(TopLoaderInspectPayload.Request.TYPE, TopLoaderInspectPayload.Request.STREAM_CODEC, TopLoaderInspectPayload.Request::handleOnServer);
        registrar.playToClient(TopLoaderInspectPayload.TYPE, TopLoaderInspectPayload.STREAM_CODEC);
        registrar.playToClient(CreativeBenchmarkTelemetryPayload.TYPE, CreativeBenchmarkTelemetryPayload.STREAM_CODEC);
        registrar.playToServer(CreativeBenchmarkActionPayload.TYPE, CreativeBenchmarkActionPayload.STREAM_CODEC, CreativeBenchmarkActionPayload::handleOnServer);
        registrar.playToServer(CreativeBenchmarkInspectRequestPayload.TYPE, CreativeBenchmarkInspectRequestPayload.STREAM_CODEC, CreativeBenchmarkInspectRequestPayload::handleOnServer);
        registrar.playToClient(
                de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload.TYPE,
                de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload.STREAM_CODEC
        );
        registrar.playToServer(
                de.mts.beyondstorage.neoforge.network.terminal.TerminalHsmActionPayload.TYPE,
                de.mts.beyondstorage.neoforge.network.terminal.TerminalHsmActionPayload.STREAM_CODEC,
                de.mts.beyondstorage.neoforge.network.terminal.TerminalHsmActionPayload::handleOnServer
        );
        registrar.playToServer(
                de.mts.beyondstorage.neoforge.network.terminal.BulkAssignStorageTierPayload.TYPE,
                de.mts.beyondstorage.neoforge.network.terminal.BulkAssignStorageTierPayload.STREAM_CODEC,
                de.mts.beyondstorage.neoforge.network.terminal.BulkAssignStorageTierPayload::handleOnServer
        );
        registrar.playToClient(
                de.mts.beyondstorage.neoforge.network.controlplane.ControlPlaneDeltaPayload.TYPE,
                de.mts.beyondstorage.neoforge.network.controlplane.ControlPlaneDeltaPayload.STREAM_CODEC
        );
        registrar.playToServer(
                de.mts.beyondstorage.neoforge.network.controlplane.ControlPlaneActionPayload.TYPE,
                de.mts.beyondstorage.neoforge.network.controlplane.ControlPlaneActionPayload.STREAM_CODEC,
                de.mts.beyondstorage.neoforge.network.controlplane.ControlPlaneActionPayload::handleOnServer
        );
        registrar.playToClient(
                de.mts.beyondstorage.neoforge.network.controlplane.RouteTraceResultPayload.TYPE,
                de.mts.beyondstorage.neoforge.network.controlplane.RouteTraceResultPayload.STREAM_CODEC
        );
        registrar.playToClient(
                de.mts.beyondstorage.neoforge.network.controlplane.PatchToolPopupOpenPayload.TYPE,
                de.mts.beyondstorage.neoforge.network.controlplane.PatchToolPopupOpenPayload.STREAM_CODEC
        );
        registrar.playToServer(
                de.mts.beyondstorage.neoforge.network.controlplane.PatchToolActionPayload.TYPE,
                de.mts.beyondstorage.neoforge.network.controlplane.PatchToolActionPayload.STREAM_CODEC,
                de.mts.beyondstorage.neoforge.network.controlplane.PatchToolActionPayload::handleOnServer
        );
    }
}

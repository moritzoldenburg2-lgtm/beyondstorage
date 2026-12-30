package de.mts.beyondstorage.neoforge.client.network;

import de.mts.beyondstorage.neoforge.client.screen.AccessPointScreen;
import de.mts.beyondstorage.neoforge.client.screen.CondensateExtractorScreen;
import de.mts.beyondstorage.neoforge.client.screen.MachineGateScreen;
import de.mts.beyondstorage.neoforge.client.screen.ServerRackScreen;
import de.mts.beyondstorage.neoforge.client.screen.TerminalScreen;
import de.mts.beyondstorage.neoforge.network.AccessPointTelemetryPayload;
import de.mts.beyondstorage.neoforge.network.ExtractorTelemetryPayload;
import de.mts.beyondstorage.neoforge.network.MachineGateTelemetryPayload;
import de.mts.beyondstorage.neoforge.network.RackTelemetryPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalComputeDeltaPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalPlanPreviewPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalRecipesDeltaPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageDeltaPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jspecify.annotations.Nullable;

/**
 * Client-side payload handlers and single-slot caches for incoming pull-delta telemetry packets.
 */
public final class ClientPayloadHandlers {
    private static @Nullable RackTelemetryPayload cachedRackTelemetry;
    private static @Nullable ExtractorTelemetryPayload cachedExtractorTelemetry;
    private static @Nullable AccessPointTelemetryPayload cachedApTelemetry;

    private ClientPayloadHandlers() {
    }

    public static void handleRackTelemetry(RackTelemetryPayload payload, IPayloadContext context) {
        cachedRackTelemetry = payload;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof ServerRackScreen screen
                && screen.getMenu().getRackPos().equals(payload.rackPos())) {
            screen.applyTelemetry(payload);
        }
    }

    public static @Nullable RackTelemetryPayload consumeCachedTelemetry(BlockPos rackPos) {
        RackTelemetryPayload cached = cachedRackTelemetry;
        return (cached != null && cached.rackPos().equals(rackPos)) ? cached : null;
    }

    public static void clearCache(BlockPos rackPos) {
        RackTelemetryPayload cached = cachedRackTelemetry;
        if (cached != null && cached.rackPos().equals(rackPos)) {
            cachedRackTelemetry = null;
        }
    }

    public record GateKey(BlockPos pos, byte sideIndex) {
    }

    private static final java.util.Map<GateKey, MachineGateTelemetryPayload> cachedGateTelemetry = new java.util.HashMap<>();

    public static void handleGateTelemetry(MachineGateTelemetryPayload payload, IPayloadContext context) {
        cachedGateTelemetry.put(new GateKey(payload.pos(), payload.sideIndex()), payload);
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof MachineGateScreen screen
                && screen.getMenu().getGatePos().equals(payload.pos())
                && screen.getMenu().getSideIndex() == payload.sideIndex()) {
            screen.applyTelemetry(payload);
        }
    }

    public static @Nullable MachineGateTelemetryPayload consumeCachedGateTelemetry(BlockPos pos, byte sideIndex) {
        return cachedGateTelemetry.get(new GateKey(pos, sideIndex));
    }

    public static @Nullable MachineGateTelemetryPayload consumeCachedGateTelemetry(BlockPos pos) {
        return consumeCachedGateTelemetry(pos, (byte) -1);
    }

    public static void clearGateCache(BlockPos pos, byte sideIndex) {
        cachedGateTelemetry.remove(new GateKey(pos, sideIndex));
    }

    public static void clearGateCache(BlockPos pos) {
        cachedGateTelemetry.keySet().removeIf(k -> k.pos().equals(pos));
    }

    public static void handleExtractorTelemetry(ExtractorTelemetryPayload payload, IPayloadContext context) {
        cachedExtractorTelemetry = payload;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof CondensateExtractorScreen screen
                && screen.getMenu().getExtractorPos().equals(payload.pos())) {
            screen.applyTelemetry(payload);
        }
    }

    public static @Nullable ExtractorTelemetryPayload consumeCachedExtractorTelemetry(BlockPos pos) {
        ExtractorTelemetryPayload cached = cachedExtractorTelemetry;
        return (cached != null && cached.pos().equals(pos)) ? cached : null;
    }

    public static void clearExtractorCache(BlockPos pos) {
        ExtractorTelemetryPayload cached = cachedExtractorTelemetry;
        if (cached != null && cached.pos().equals(pos)) {
            cachedExtractorTelemetry = null;
        }
    }

    public static void handleApTelemetry(AccessPointTelemetryPayload payload, IPayloadContext context) {
        cachedApTelemetry = payload;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof AccessPointScreen screen
                && screen.getMenu().getAccessPointPos().equals(payload.pos())) {
            screen.applyTelemetry(payload);
        }
    }

    public static @Nullable AccessPointTelemetryPayload consumeCachedApTelemetry(BlockPos pos) {
        AccessPointTelemetryPayload cached = cachedApTelemetry;
        return (cached != null && cached.pos().equals(pos)) ? cached : null;
    }

    public static void clearApCache(BlockPos pos) {
        AccessPointTelemetryPayload cached = cachedApTelemetry;
        if (cached != null && cached.pos().equals(pos)) {
            cachedApTelemetry = null;
        }
    }

    private static @Nullable TerminalStorageDeltaPayload cachedTerminalStorage;
    private static @Nullable TerminalComputeDeltaPayload cachedTerminalCompute;
    private static @Nullable TerminalTopologyDeltaPayload cachedTerminalTopology;
    private static @Nullable TerminalRecipesDeltaPayload cachedTerminalRecipes;
    private static @Nullable TerminalPlanPreviewPayload cachedTerminalPlanPreview;
    private static de.mts.beyondstorage.neoforge.network.terminal.@Nullable TerminalStorageTreeDeltaPayload cachedTerminalStorageTree;

    public static void handleTerminalStorageDelta(TerminalStorageDeltaPayload payload, IPayloadContext context) {
        cachedTerminalStorage = payload;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof TerminalScreen screen) {
            screen.applyStorageDelta(payload);
        }
    }

    public static void handleTerminalComputeDelta(TerminalComputeDeltaPayload payload, IPayloadContext context) {
        cachedTerminalCompute = payload;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof TerminalScreen screen) {
            screen.applyComputeDelta(payload);
        }
    }

    public static void handleTerminalTopologyDelta(TerminalTopologyDeltaPayload payload, IPayloadContext context) {
        cachedTerminalTopology = payload;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof TerminalScreen screen) {
            screen.applyTopologyDelta(payload);
        }
    }

    public static void handleTerminalRecipesDelta(TerminalRecipesDeltaPayload payload, IPayloadContext context) {
        cachedTerminalRecipes = payload;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof TerminalScreen screen) {
            screen.applyRecipesDelta(payload);
        }
    }

    public static void handleTerminalPlanPreview(TerminalPlanPreviewPayload payload, IPayloadContext context) {
        cachedTerminalPlanPreview = payload;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof TerminalScreen screen) {
            screen.applyPlanPreview(payload);
        }
    }

    public static void handleTerminalStorageTreeDelta(
            de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload payload,
            IPayloadContext context
    ) {
        cachedTerminalStorageTree = payload;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof TerminalScreen screen) {
            screen.applyStorageTreeDelta(payload);
        }
    }

    public static @Nullable TerminalStorageDeltaPayload consumeCachedTerminalStorage() {
        return cachedTerminalStorage;
    }

    public static @Nullable TerminalComputeDeltaPayload consumeCachedTerminalCompute() {
        return cachedTerminalCompute;
    }

    public static @Nullable TerminalTopologyDeltaPayload consumeCachedTerminalTopology() {
        return cachedTerminalTopology;
    }

    public static @Nullable TerminalRecipesDeltaPayload consumeCachedTerminalRecipes() {
        return cachedTerminalRecipes;
    }

    public static @Nullable TerminalPlanPreviewPayload consumeCachedTerminalPlanPreview() {
        return cachedTerminalPlanPreview;
    }

    public static de.mts.beyondstorage.neoforge.network.terminal.@Nullable TerminalStorageTreeDeltaPayload consumeCachedTerminalStorageTree() {
        return cachedTerminalStorageTree;
    }

    public static void clearTerminalCache() {
        cachedTerminalStorage = null;
        cachedTerminalCompute = null;
        cachedTerminalTopology = null;
        cachedTerminalRecipes = null;
        cachedTerminalPlanPreview = null;
        cachedTerminalStorageTree = null;
    }

    private static de.mts.beyondstorage.neoforge.network.@Nullable WaferPressTelemetryPayload cachedWaferPressTelemetry;

    public static void handleWaferPressTelemetry(
            de.mts.beyondstorage.neoforge.network.WaferPressTelemetryPayload payload,
            IPayloadContext context
    ) {
        cachedWaferPressTelemetry = payload;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof de.mts.beyondstorage.neoforge.client.screen.WaferPressScreen screen
                && screen.getMenu().getPressPos().equals(payload.pos())) {
            screen.applyTelemetry(payload);
        }
    }

    public static de.mts.beyondstorage.neoforge.network.@Nullable WaferPressTelemetryPayload consumeCachedWaferPressTelemetry(BlockPos pos) {
        de.mts.beyondstorage.neoforge.network.WaferPressTelemetryPayload cached = cachedWaferPressTelemetry;
        return (cached != null && cached.pos().equals(pos)) ? cached : null;
    }

    public static void clearWaferPressCache(BlockPos pos) {
        de.mts.beyondstorage.neoforge.network.WaferPressTelemetryPayload cached = cachedWaferPressTelemetry;
        if (cached != null && cached.pos().equals(pos)) {
            cachedWaferPressTelemetry = null;
        }
    }

    private static de.mts.beyondstorage.neoforge.network.@Nullable ResearchBayTelemetryPayload cachedResearchBayTelemetry;

    public static void handleResearchBayTelemetry(
            de.mts.beyondstorage.neoforge.network.ResearchBayTelemetryPayload payload,
            IPayloadContext context
    ) {
        cachedResearchBayTelemetry = payload;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof de.mts.beyondstorage.neoforge.client.screen.ResearchBayScreen screen
                && screen.getMenu().getResearchBayPos().equals(payload.pos())) {
            screen.applyTelemetry(payload);
        }
    }

    public static de.mts.beyondstorage.neoforge.network.@Nullable ResearchBayTelemetryPayload consumeCachedResearchBayTelemetry(BlockPos pos) {
        de.mts.beyondstorage.neoforge.network.ResearchBayTelemetryPayload cached = cachedResearchBayTelemetry;
        return (cached != null && cached.pos().equals(pos)) ? cached : null;
    }

    public static void clearResearchBayCache(BlockPos pos) {
        de.mts.beyondstorage.neoforge.network.ResearchBayTelemetryPayload cached = cachedResearchBayTelemetry;
        if (cached != null && cached.pos().equals(pos)) {
            cachedResearchBayTelemetry = null;
        }
    }

    public record RouterKey(BlockPos rackPos, int routerBaseU) {
    }

    private static final java.util.Map<RouterKey, de.mts.beyondstorage.neoforge.network.RouterConfigTelemetryPayload> cachedRouterTelemetry =
            new java.util.HashMap<>();

    public static void handleRouterConfigTelemetry(
            de.mts.beyondstorage.neoforge.network.RouterConfigTelemetryPayload payload,
            IPayloadContext context
    ) {
        cachedRouterTelemetry.put(new RouterKey(payload.rackPos(), payload.routerBaseU()), payload);
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof de.mts.beyondstorage.neoforge.client.screen.RouterConfigScreen screen
                && screen.getMenu().getRackPos().equals(payload.rackPos())
                && screen.getMenu().getRouterBaseU() == payload.routerBaseU()) {
            screen.applyTelemetry(payload);
        }
    }

    public static de.mts.beyondstorage.neoforge.network.@Nullable RouterConfigTelemetryPayload consumeCachedRouterTelemetry(
            BlockPos rackPos,
            int routerBaseU
    ) {
        return cachedRouterTelemetry.get(new RouterKey(rackPos, routerBaseU));
    }

    public static void clearRouterCache(BlockPos rackPos, int routerBaseU) {
        cachedRouterTelemetry.remove(new RouterKey(rackPos, routerBaseU));
    }

    private static de.mts.beyondstorage.neoforge.network.@Nullable TopLoaderGridTelemetryPayload cachedTopLoaderTelemetry;

    public static void handleTopLoaderGridTelemetry(
            de.mts.beyondstorage.neoforge.network.TopLoaderGridTelemetryPayload payload,
            IPayloadContext context
    ) {
        cachedTopLoaderTelemetry = payload;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof de.mts.beyondstorage.neoforge.client.screen.TopLoaderGridScreen screen
                && screen.getMenu().getDrawerPos().equals(payload.drawerPos())) {
            screen.applyTelemetry(payload);
        }
    }

    public static de.mts.beyondstorage.neoforge.network.@Nullable TopLoaderGridTelemetryPayload consumeCachedTopLoaderTelemetry(
            BlockPos drawerPos
    ) {
        de.mts.beyondstorage.neoforge.network.TopLoaderGridTelemetryPayload cached = cachedTopLoaderTelemetry;
        return (cached != null && cached.drawerPos().equals(drawerPos)) ? cached : null;
    }

    public static void clearTopLoaderCache(BlockPos drawerPos) {
        de.mts.beyondstorage.neoforge.network.TopLoaderGridTelemetryPayload cached = cachedTopLoaderTelemetry;
        if (cached != null && cached.drawerPos().equals(drawerPos)) {
            cachedTopLoaderTelemetry = null;
        }
    }

    public static void handleTopLoaderInspect(
            de.mts.beyondstorage.neoforge.network.TopLoaderInspectPayload payload,
            IPayloadContext context
    ) {
        de.mts.beyondstorage.neoforge.client.renderer.TopLoaderClientOverlay.applyInspectPayload(payload);
    }

    private static de.mts.beyondstorage.neoforge.network.@Nullable ServerBenchTelemetryPayload cachedServerBenchTelemetry;

    public static void handleServerBenchTelemetry(
            de.mts.beyondstorage.neoforge.network.ServerBenchTelemetryPayload payload,
            IPayloadContext context
    ) {
        cachedServerBenchTelemetry = payload;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof de.mts.beyondstorage.neoforge.client.screen.ServerBenchScreen screen
                && screen.getMenu().getBenchPos() != null
                && screen.getMenu().getBenchPos().equals(payload.pos())) {
            screen.applyTelemetry(payload);
        } else if (minecraft.screen instanceof de.mts.beyondstorage.neoforge.client.screen.ServerBenchScreen screen) {
            screen.applyTelemetry(payload);
        }
    }

    public static de.mts.beyondstorage.neoforge.network.@Nullable ServerBenchTelemetryPayload consumeCachedServerBenchTelemetry(
            BlockPos pos
    ) {
        de.mts.beyondstorage.neoforge.network.ServerBenchTelemetryPayload cached = cachedServerBenchTelemetry;
        return (cached != null && cached.pos().equals(pos)) ? cached : null;
    }

    public static de.mts.beyondstorage.neoforge.network.@Nullable ServerBenchTelemetryPayload consumeCachedServerBenchTelemetry() {
        return cachedServerBenchTelemetry;
    }

    public static void clearServerBenchCache() {
        cachedServerBenchTelemetry = null;
    }

    private static de.mts.beyondstorage.neoforge.network.@Nullable CreativeBenchmarkTelemetryPayload cachedBenchmarkTelemetry;

    public static void handleCreativeBenchmarkTelemetry(
            de.mts.beyondstorage.neoforge.network.CreativeBenchmarkTelemetryPayload payload,
            IPayloadContext context
    ) {
        cachedBenchmarkTelemetry = payload;
        de.mts.beyondstorage.neoforge.client.renderer.CreativeBenchmarkHudOverlay.applyTelemetry(payload);
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof de.mts.beyondstorage.neoforge.client.screen.CreativeBenchmarkScreen screen
                && screen.getMenu().getBlockPos().equals(payload.pos())) {
            screen.applyTelemetry(payload);
        }
    }

    public static de.mts.beyondstorage.neoforge.network.@Nullable CreativeBenchmarkTelemetryPayload consumeCachedBenchmarkTelemetry(
            BlockPos pos
    ) {
        de.mts.beyondstorage.neoforge.network.CreativeBenchmarkTelemetryPayload cached = cachedBenchmarkTelemetry;
        return (cached != null && cached.pos().equals(pos)) ? cached : null;
    }

    public static void clearBenchmarkCache(BlockPos pos) {
        de.mts.beyondstorage.neoforge.network.CreativeBenchmarkTelemetryPayload cached = cachedBenchmarkTelemetry;
        if (cached != null && cached.pos().equals(pos)) {
            cachedBenchmarkTelemetry = null;
        }
    }

    private static de.mts.beyondstorage.neoforge.network.controlplane.@Nullable ControlPlaneDeltaPayload cachedControlPlaneDelta;
    private static de.mts.beyondstorage.neoforge.network.controlplane.@Nullable RouteTraceResultPayload cachedRouteTraceResult;
    private static volatile java.util.function.@Nullable Consumer<de.mts.beyondstorage.neoforge.network.controlplane.ControlPlaneDeltaPayload> controlPlaneDeltaListener;
    private static volatile java.util.function.@Nullable Consumer<de.mts.beyondstorage.neoforge.network.controlplane.RouteTraceResultPayload> routeTraceResultListener;
    private static volatile java.util.function.@Nullable Consumer<de.mts.beyondstorage.neoforge.network.controlplane.PatchToolPopupOpenPayload> patchToolPopupOpener;

    public static void handleControlPlaneDelta(
            de.mts.beyondstorage.neoforge.network.controlplane.ControlPlaneDeltaPayload payload,
            IPayloadContext context
    ) {
        cachedControlPlaneDelta = payload;
        java.util.function.Consumer<de.mts.beyondstorage.neoforge.network.controlplane.ControlPlaneDeltaPayload> listener =
                controlPlaneDeltaListener;
        if (listener != null) {
            listener.accept(payload);
        }
    }

    public static de.mts.beyondstorage.neoforge.network.controlplane.@Nullable ControlPlaneDeltaPayload consumeCachedControlPlaneDelta() {
        return cachedControlPlaneDelta;
    }

    public static void clearControlPlaneDelta() {
        cachedControlPlaneDelta = null;
    }

    public static void setControlPlaneDeltaListener(
            java.util.function.@Nullable Consumer<de.mts.beyondstorage.neoforge.network.controlplane.ControlPlaneDeltaPayload> listener
    ) {
        controlPlaneDeltaListener = listener;
    }

    public static void handleRouteTraceResult(
            de.mts.beyondstorage.neoforge.network.controlplane.RouteTraceResultPayload payload,
            IPayloadContext context
    ) {
        cachedRouteTraceResult = payload;
        java.util.function.Consumer<de.mts.beyondstorage.neoforge.network.controlplane.RouteTraceResultPayload> listener =
                routeTraceResultListener;
        if (listener != null) {
            listener.accept(payload);
        }
    }

    public static de.mts.beyondstorage.neoforge.network.controlplane.@Nullable RouteTraceResultPayload consumeCachedRouteTraceResult() {
        return cachedRouteTraceResult;
    }

    public static void clearRouteTraceResult() {
        cachedRouteTraceResult = null;
    }

    public static void setRouteTraceResultListener(
            java.util.function.@Nullable Consumer<de.mts.beyondstorage.neoforge.network.controlplane.RouteTraceResultPayload> listener
    ) {
        routeTraceResultListener = listener;
    }

    public static void handlePatchToolPopupOpen(
            de.mts.beyondstorage.neoforge.network.controlplane.PatchToolPopupOpenPayload payload,
            IPayloadContext context
    ) {
        java.util.function.Consumer<de.mts.beyondstorage.neoforge.network.controlplane.PatchToolPopupOpenPayload> opener =
                patchToolPopupOpener;
        if (opener != null) {
            opener.accept(payload);
        }
    }

    public static void setPatchToolPopupOpener(
            java.util.function.@Nullable Consumer<de.mts.beyondstorage.neoforge.network.controlplane.PatchToolPopupOpenPayload> opener
    ) {
        patchToolPopupOpener = opener;
    }
}

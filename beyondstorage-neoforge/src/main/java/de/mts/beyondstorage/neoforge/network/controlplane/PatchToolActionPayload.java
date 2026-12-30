package de.mts.beyondstorage.neoforge.network.controlplane;

import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.controlplane.ControlPlaneDevice;
import de.mts.beyondstorage.core.controlplane.DevicePortDescriptor;
import de.mts.beyondstorage.core.controlplane.PhysicalPortLink;
import de.mts.beyondstorage.core.controlplane.PortEndpoint;
import de.mts.beyondstorage.core.controlplane.PortNegotiator;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.component.PatchToolSelectionComponent;
import de.mts.beyondstorage.neoforge.controlplane.NetworkControlPlaneManager;
import de.mts.beyondstorage.neoforge.item.NetworkPatchToolItem;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jspecify.annotations.Nullable;

/**
 * C2S payload for handheld {@code network_patch_tool} popup interactions.
 */
public record PatchToolActionPayload(
        byte action,
        long targetDeviceNodeId,
        int targetPortIndex,
        String cableSpecId,
        long cableMaxMbps
) implements CustomPacketPayload {
    public static final byte SELECT_SOURCE_PORT = 0;
    public static final byte COMMIT_PATCH_LINK = 1;
    public static final byte UNPATCH_PORT = 2;
    public static final byte CLEAR_SELECTION = 3;

    private static final int MAX_TEXT_LEN = 128;

    public static final CustomPacketPayload.Type<PatchToolActionPayload> TYPE =
            new CustomPacketPayload.Type<>(
                    Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "patch_tool_action")
            );

    public static final StreamCodec<FriendlyByteBuf, PatchToolActionPayload> STREAM_CODEC =
            StreamCodec.of(PatchToolActionPayload::encode, PatchToolActionPayload::decode);

    public PatchToolActionPayload {
        cableSpecId = clampText(cableSpecId);
        cableMaxMbps = Math.max(0L, cableMaxMbps);
    }

    public static PatchToolActionPayload selectSourcePort(long deviceNodeId, int portIndex) {
        return new PatchToolActionPayload(SELECT_SOURCE_PORT, deviceNodeId, portIndex, "", 0L);
    }

    public static PatchToolActionPayload commitPatchLink(long targetDeviceNodeId, int targetPortIndex) {
        return new PatchToolActionPayload(COMMIT_PATCH_LINK, targetDeviceNodeId, targetPortIndex, "", 0L);
    }

    public static PatchToolActionPayload commitPatchLink(
            long targetDeviceNodeId,
            int targetPortIndex,
            String cableSpecId,
            long cableMaxMbps
    ) {
        return new PatchToolActionPayload(
                COMMIT_PATCH_LINK, targetDeviceNodeId, targetPortIndex, cableSpecId, cableMaxMbps
        );
    }

    public static PatchToolActionPayload unpatchPort(long deviceNodeId, int portIndex) {
        return new PatchToolActionPayload(UNPATCH_PORT, deviceNodeId, portIndex, "", 0L);
    }

    public static PatchToolActionPayload clearSelection() {
        return new PatchToolActionPayload(CLEAR_SELECTION, 0L, -1, "", 0L);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(FriendlyByteBuf buf, PatchToolActionPayload p) {
        buf.writeByte(p.action);
        ByteBufCodecs.VAR_LONG.encode(buf, p.targetDeviceNodeId);
        ByteBufCodecs.VAR_INT.encode(buf, p.targetPortIndex);
        ByteBufCodecs.STRING_UTF8.encode(buf, p.cableSpecId);
        ByteBufCodecs.VAR_LONG.encode(buf, p.cableMaxMbps);
    }

    public static PatchToolActionPayload decode(FriendlyByteBuf buf) {
        return new PatchToolActionPayload(
                buf.readByte(),
                ByteBufCodecs.VAR_LONG.decode(buf),
                ByteBufCodecs.VAR_INT.decode(buf),
                ByteBufCodecs.STRING_UTF8.decode(buf),
                ByteBufCodecs.VAR_LONG.decode(buf)
        );
    }

    public static void handleOnServer(PatchToolActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime == null) {
                return;
            }
            NetworkControlPlaneManager manager = runtime.getControlPlaneManager();
            ItemStack toolStack = findHeldPatchTool(player);
            try {
                dispatch(player, manager, toolStack, payload);
            } catch (RuntimeException ex) {
                BeyondStorageMod.LOGGER.warn("Patch-tool action {} failed: {}", payload.action, ex.getMessage());
                player.sendOverlayMessage(
                        Component.literal("Patch error: " + safeMessage(ex)).withColor(UiTokens.STATUS_CRIMSON)
                );
            }
        });
    }

    private static void dispatch(
            ServerPlayer player,
            NetworkControlPlaneManager manager,
            ItemStack toolStack,
            PatchToolActionPayload p
    ) {
        switch (p.action) {
            case SELECT_SOURCE_PORT -> {
                if (toolStack.isEmpty()) {
                    return;
                }
                ControlPlaneDevice dev = manager.getDevice(p.targetDeviceNodeId);
                String devLabel = (dev != null) ? dev.hostname() : ("node-" + p.targetDeviceNodeId);
                DevicePortDescriptor port = (dev != null) ? dev.port(p.targetPortIndex) : null;
                String portLabel = (port != null) ? port.label() : ("P" + (p.targetPortIndex + 1));
                NodePos pos = manager.getDevicePosition(p.targetDeviceNodeId);
                long posLong = (pos != null) ? pos.toBlockPos().asLong() : 0L;
                String dimId = (pos != null) ? pos.dimension() : "";
                PatchToolSelectionComponent selection = new PatchToolSelectionComponent(
                        p.targetDeviceNodeId,
                        p.targetPortIndex,
                        devLabel,
                        portLabel,
                        posLong,
                        dimId
                );
                NetworkPatchToolItem.setSelection(toolStack, selection);
                player.sendOverlayMessage(
                        Component.literal("Source selected: " + devLabel + " / " + portLabel)
                                .withColor(UiTokens.ACCENT_CYAN)
                );
            }
            case COMMIT_PATCH_LINK -> {
                if (toolStack.isEmpty()) {
                    return;
                }
                PatchToolSelectionComponent sel = NetworkPatchToolItem.getSelection(toolStack);
                if (!sel.hasSelection()) {
                    player.sendOverlayMessage(
                            Component.literal("No source port selected").withColor(UiTokens.STATUS_AMBER)
                    );
                    return;
                }
                ControlPlaneDevice srcDev = manager.getDevice(sel.pendingDeviceNodeId());
                ControlPlaneDevice dstDev = manager.getDevice(p.targetDeviceNodeId);
                boolean sameColumn = srcDev != null && dstDev != null
                        && srcDev.rackColumnIndex() >= 0
                        && srcDev.rackColumnIndex() == dstDev.rackColumnIndex();

                String specId = p.cableSpecId;
                long maxMbps = p.cableMaxMbps;
                if (specId.isEmpty()) {
                    specId = sameColumn ? PortNegotiator.CABLE_RACK_PATCH_COPPER : CablePalette.CAT_6A_10G.id();
                }
                if (maxMbps <= 0L) {
                    maxMbps = sameColumn
                            ? PortNegotiator.RACK_PATCH_COPPER_MAX_MBPS
                            : CablePalette.CAT_6A_10G.capacityMbps();
                }

                PhysicalPortLink link = manager.patchPorts(
                        new PortEndpoint(sel.pendingDeviceNodeId(), sel.pendingPortIndex()),
                        new PortEndpoint(p.targetDeviceNodeId(), p.targetPortIndex()),
                        specId,
                        maxMbps,
                        0L
                );
                NetworkPatchToolItem.setSelection(toolStack, PatchToolSelectionComponent.EMPTY);
                manager.rebuildNow();
                ControlPlaneDeltaPayload.sendToPlayer(player, manager, null);
                player.sendOverlayMessage(
                        Component.literal("Patched link #" + link.linkId() + " (" + link.negotiatedMbps() + " Mbps)")
                                .withColor(UiTokens.ACCENT_CYAN)
                );
            }
            case UNPATCH_PORT -> {
                boolean removed = manager.unpatchPort(p.targetDeviceNodeId, p.targetPortIndex);
                if (removed) {
                    manager.rebuildNow();
                    ControlPlaneDeltaPayload.sendToPlayer(player, manager, null);
                    PatchToolSelectionComponent current = toolStack.isEmpty()
                            ? PatchToolSelectionComponent.EMPTY
                            : NetworkPatchToolItem.getSelection(toolStack);
                    PatchToolPopupOpenPayload refreshed = PatchToolPopupOpenPayload.fromDevice(
                            manager, p.targetDeviceNodeId, current
                    );
                    if (refreshed != null) {
                        PacketDistributor.sendToPlayer(player, refreshed);
                    }
                    player.sendOverlayMessage(
                            Component.literal("Port unpatched").withColor(UiTokens.STATUS_AMBER)
                    );
                }
            }
            case CLEAR_SELECTION -> {
                if (!toolStack.isEmpty()) {
                    NetworkPatchToolItem.setSelection(toolStack, PatchToolSelectionComponent.EMPTY);
                }
                player.sendOverlayMessage(
                        Component.literal("Patch selection cleared").withColor(UiTokens.ACCENT_CYAN)
                );
            }
            default -> {
                BeyondStorageMod.LOGGER.warn("Unknown patch-tool action: {}", p.action);
            }
        }
    }

    private static ItemStack findHeldPatchTool(ServerPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof NetworkPatchToolItem) {
            return main;
        }
        ItemStack off = player.getOffhandItem();
        if (off.getItem() instanceof NetworkPatchToolItem) {
            return off;
        }
        return ItemStack.EMPTY;
    }

    private static String clampText(@Nullable String s) {
        if (s == null) {
            return "";
        }
        return s.length() > MAX_TEXT_LEN ? s.substring(0, MAX_TEXT_LEN) : s;
    }

    private static String safeMessage(RuntimeException ex) {
        String msg = ex.getMessage();
        if (msg == null || msg.isBlank()) {
            return ex.getClass().getSimpleName();
        }
        return msg.length() > 96 ? msg.substring(0, 96) : msg;
    }
}

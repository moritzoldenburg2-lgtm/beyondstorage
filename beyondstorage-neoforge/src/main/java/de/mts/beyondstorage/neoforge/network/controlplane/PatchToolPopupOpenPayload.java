package de.mts.beyondstorage.neoforge.network.controlplane;

import de.mts.beyondstorage.core.controlplane.CompiledControlPlaneSnapshot;
import de.mts.beyondstorage.core.controlplane.ControlPlaneDevice;
import de.mts.beyondstorage.core.controlplane.DevicePortDescriptor;
import de.mts.beyondstorage.core.controlplane.PhysicalPortLink;
import de.mts.beyondstorage.core.controlplane.PortEndpoint;
import de.mts.beyondstorage.core.controlplane.PortOperationalStatus;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.component.PatchToolSelectionComponent;
import de.mts.beyondstorage.neoforge.controlplane.NetworkControlPlaneManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * S2C payload instructing the client to open the handheld {@code PatchToolPopupScreen}
 * for the targeted device and its physical ports.
 */
public record PatchToolPopupOpenPayload(
        long targetDeviceNodeId,
        String hostname,
        String modelId,
        boolean hasPendingSource,
        long pendingSourceDeviceNodeId,
        int pendingSourcePortIndex,
        String pendingSourceDeviceLabel,
        String pendingSourcePortLabel,
        List<PortSummaryEntry> ports
) implements CustomPacketPayload {
    private static final int MAX_PORTS = 256;
    private static final int MAX_TEXT_LEN = 128;

    public static final CustomPacketPayload.Type<PatchToolPopupOpenPayload> TYPE =
            new CustomPacketPayload.Type<>(
                    Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "patch_tool_popup_open")
            );

    public static final StreamCodec<FriendlyByteBuf, PatchToolPopupOpenPayload> STREAM_CODEC =
            StreamCodec.of(PatchToolPopupOpenPayload::encode, PatchToolPopupOpenPayload::decode);

    public record PortSummaryEntry(
            int portIndex,
            String label,
            boolean uplink,
            String mediaLabel,
            long maxMbps,
            boolean poeCapable,
            String statusLabel,
            String peerLabel
    ) {
        public PortSummaryEntry {
            portIndex = Math.max(0, portIndex);
            label = clampText(label);
            mediaLabel = clampText(mediaLabel);
            maxMbps = Math.max(0L, maxMbps);
            statusLabel = clampText(statusLabel);
            peerLabel = clampText(peerLabel);
        }
    }

    public PatchToolPopupOpenPayload {
        hostname = clampText(hostname);
        modelId = clampText(modelId);
        pendingSourceDeviceLabel = clampText(pendingSourceDeviceLabel);
        pendingSourcePortLabel = clampText(pendingSourcePortLabel);
        if (ports == null || ports.isEmpty()) {
            ports = List.of();
        } else {
            ports = List.copyOf(ports.size() > MAX_PORTS ? ports.subList(0, MAX_PORTS) : ports);
        }
    }

    public static @Nullable PatchToolPopupOpenPayload fromDevice(
            NetworkControlPlaneManager manager,
            long targetDeviceNodeId,
            @Nullable PatchToolSelectionComponent pendingSelection
    ) {
        ControlPlaneDevice device = manager.getDevice(targetDeviceNodeId);
        if (device == null) {
            return null;
        }
        CompiledControlPlaneSnapshot snap = manager.getActiveSnapshot();
        Map<Integer, String> peerByPort = new HashMap<>();
        for (PhysicalPortLink link : manager.getLinks()) {
            PortEndpoint peer = null;
            int localPort = -1;
            if (link.endpointA().deviceNodeId() == targetDeviceNodeId) {
                localPort = link.endpointA().portIndex();
                peer = link.endpointB();
            } else if (link.endpointB().deviceNodeId() == targetDeviceNodeId) {
                localPort = link.endpointB().portIndex();
                peer = link.endpointA();
            }
            if (peer != null && localPort >= 0) {
                ControlPlaneDevice peerDev = manager.getDevice(peer.deviceNodeId());
                String peerHost = (peerDev != null) ? peerDev.hostname() : ("node-" + peer.deviceNodeId());
                DevicePortDescriptor peerPort = (peerDev != null) ? peerDev.port(peer.portIndex()) : null;
                String peerPortLabel = (peerPort != null) ? peerPort.label() : ("P" + (peer.portIndex() + 1));
                peerByPort.put(localPort, peerHost + ":" + peerPortLabel);
            }
        }

        List<PortSummaryEntry> summaries = new ArrayList<>(device.ports().size());
        for (DevicePortDescriptor port : device.ports()) {
            PortOperationalStatus status = snap.getPortStatus(targetDeviceNodeId, port.portIndex());
            String peerLabel = peerByPort.getOrDefault(port.portIndex(), "");
            summaries.add(new PortSummaryEntry(
                    port.portIndex(),
                    port.label(),
                    port.uplink(),
                    port.mediaKind().name(),
                    port.maxMbps(),
                    port.poeCapable(),
                    status.name(),
                    peerLabel
            ));
        }

        PatchToolSelectionComponent sel = (pendingSelection == null)
                ? PatchToolSelectionComponent.EMPTY
                : pendingSelection;
        return new PatchToolPopupOpenPayload(
                targetDeviceNodeId,
                device.hostname(),
                device.modelId(),
                sel.hasSelection(),
                sel.pendingDeviceNodeId(),
                sel.pendingPortIndex(),
                sel.pendingDeviceLabel(),
                sel.pendingPortLabel(),
                summaries
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(FriendlyByteBuf buf, PatchToolPopupOpenPayload p) {
        ByteBufCodecs.VAR_LONG.encode(buf, p.targetDeviceNodeId);
        ByteBufCodecs.STRING_UTF8.encode(buf, p.hostname);
        ByteBufCodecs.STRING_UTF8.encode(buf, p.modelId);
        buf.writeBoolean(p.hasPendingSource);
        ByteBufCodecs.VAR_LONG.encode(buf, p.pendingSourceDeviceNodeId);
        ByteBufCodecs.VAR_INT.encode(buf, p.pendingSourcePortIndex);
        ByteBufCodecs.STRING_UTF8.encode(buf, p.pendingSourceDeviceLabel);
        ByteBufCodecs.STRING_UTF8.encode(buf, p.pendingSourcePortLabel);
        ByteBufCodecs.VAR_INT.encode(buf, p.ports.size());
        for (PortSummaryEntry port : p.ports) {
            ByteBufCodecs.VAR_INT.encode(buf, port.portIndex);
            ByteBufCodecs.STRING_UTF8.encode(buf, port.label);
            buf.writeBoolean(port.uplink);
            ByteBufCodecs.STRING_UTF8.encode(buf, port.mediaLabel);
            ByteBufCodecs.VAR_LONG.encode(buf, port.maxMbps);
            buf.writeBoolean(port.poeCapable);
            ByteBufCodecs.STRING_UTF8.encode(buf, port.statusLabel);
            ByteBufCodecs.STRING_UTF8.encode(buf, port.peerLabel);
        }
    }

    public static PatchToolPopupOpenPayload decode(FriendlyByteBuf buf) {
        long targetDeviceNodeId = ByteBufCodecs.VAR_LONG.decode(buf);
        String hostname = ByteBufCodecs.STRING_UTF8.decode(buf);
        String modelId = ByteBufCodecs.STRING_UTF8.decode(buf);
        boolean hasPending = buf.readBoolean();
        long pendingDev = ByteBufCodecs.VAR_LONG.decode(buf);
        int pendingPort = ByteBufCodecs.VAR_INT.decode(buf);
        String pendingDevLabel = ByteBufCodecs.STRING_UTF8.decode(buf);
        String pendingPortLabel = ByteBufCodecs.STRING_UTF8.decode(buf);
        int count = Math.min(Math.max(0, ByteBufCodecs.VAR_INT.decode(buf)), MAX_PORTS);
        List<PortSummaryEntry> ports = (count == 0) ? List.of() : new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ports.add(new PortSummaryEntry(
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    buf.readBoolean(),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    buf.readBoolean(),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf)
            ));
        }
        return new PatchToolPopupOpenPayload(
                targetDeviceNodeId,
                hostname,
                modelId,
                hasPending,
                pendingDev,
                pendingPort,
                pendingDevLabel,
                pendingPortLabel,
                ports
        );
    }

    private static String clampText(@Nullable String s) {
        if (s == null) {
            return "";
        }
        return s.length() > MAX_TEXT_LEN ? s.substring(0, MAX_TEXT_LEN) : s;
    }
}

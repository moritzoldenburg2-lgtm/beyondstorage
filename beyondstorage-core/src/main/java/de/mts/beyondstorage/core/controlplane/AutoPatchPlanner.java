package de.mts.beyondstorage.core.controlplane;

import de.mts.beyondstorage.core.cabling.CablePalette;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Pure deterministic planner that generates explicit intra-rack {@link PhysicalPortLink}s
 * patching unpatched servers onto free active Top-of-Rack switch downlink ports, alternating
 * across MLAG peer switches for multi-port NIC redundancy.
 */
public final class AutoPatchPlanner {
    private static final Comparator<ControlPlaneDevice> SWITCH_ORDER =
            Comparator.comparingInt(ControlPlaneDevice::baseU).reversed()
                    .thenComparingLong(ControlPlaneDevice::deviceNodeId);

    private static final Comparator<ControlPlaneDevice> SERVER_ORDER =
            Comparator.comparingInt(ControlPlaneDevice::baseU)
                    .thenComparingLong(ControlPlaneDevice::deviceNodeId);

    private static final Comparator<DevicePortDescriptor> PORT_INDEX_ORDER =
            Comparator.comparingInt(DevicePortDescriptor::portIndex);

    private AutoPatchPlanner() {
    }

    /**
     * Plans explicit patch links for unpatched servers grouped by {@code rackColumnIndex}.
     * Devices with {@code rackColumnIndex < 0} are ignored. Existing patched endpoints are
     * never reused, and only powered {@link DeviceRole#SWITCH} devices with free non-uplink
     * physical ports are selected as targets.
     */
    public static List<PhysicalPortLink> planColumn(
            List<ControlPlaneDevice> columnDevices,
            Collection<PhysicalPortLink> existingLinks,
            long nextLinkIdStart
    ) {
        if (columnDevices == null || columnDevices.isEmpty()) {
            return List.of();
        }

        Set<PortEndpoint> occupied = new HashSet<>();
        if (existingLinks != null) {
            for (PhysicalPortLink link : existingLinks) {
                if (link != null) {
                    occupied.add(link.endpointA());
                    occupied.add(link.endpointB());
                }
            }
        }

        Map<Integer, List<ControlPlaneDevice>> byColumn = new TreeMap<>();
        for (ControlPlaneDevice device : columnDevices) {
            if (device == null || device.rackColumnIndex() < 0) {
                continue;
            }
            byColumn.computeIfAbsent(device.rackColumnIndex(), ignored -> new ArrayList<>()).add(device);
        }

        List<PhysicalPortLink> planned = new ArrayList<>();
        long nextLinkId = nextLinkIdStart;

        for (Map.Entry<Integer, List<ControlPlaneDevice>> entry : byColumn.entrySet()) {
            int columnIndex = entry.getKey();
            List<ControlPlaneDevice> devices = entry.getValue();

            List<ControlPlaneDevice> activeSwitches = new ArrayList<>();
            List<ControlPlaneDevice> servers = new ArrayList<>();
            for (ControlPlaneDevice device : devices) {
                if (device.role() == DeviceRole.SWITCH && device.devicePowered()) {
                    activeSwitches.add(device);
                } else if (device.role() == DeviceRole.SERVER) {
                    servers.add(device);
                }
            }
            if (activeSwitches.isEmpty() || servers.isEmpty()) {
                continue;
            }

            activeSwitches.sort(SWITCH_ORDER);
            servers.sort(SERVER_ORDER);

            List<List<DevicePortDescriptor>> freeSwitchPorts = new ArrayList<>(activeSwitches.size());
            for (ControlPlaneDevice sw : activeSwitches) {
                List<DevicePortDescriptor> downlinks = new ArrayList<>();
                for (DevicePortDescriptor port : sw.ports()) {
                    if (port.uplink() || port.mediaKind() == PortMediaKind.VIRTUAL_BACKPLANE) {
                        continue;
                    }
                    PortEndpoint ep = new PortEndpoint(sw.deviceNodeId(), port.portIndex());
                    if (!occupied.contains(ep)) {
                        downlinks.add(port);
                    }
                }
                downlinks.sort(PORT_INDEX_ORDER);
                freeSwitchPorts.add(downlinks);
            }

            int switchCount = activeSwitches.size();
            int serverOrdinal = 0;

            for (ControlPlaneDevice server : servers) {
                List<DevicePortDescriptor> serverPorts = new ArrayList<>();
                for (DevicePortDescriptor port : server.ports()) {
                    if (port.mediaKind() == PortMediaKind.VIRTUAL_BACKPLANE) {
                        continue;
                    }
                    PortEndpoint ep = new PortEndpoint(server.deviceNodeId(), port.portIndex());
                    if (!occupied.contains(ep)) {
                        serverPorts.add(port);
                    }
                }
                serverPorts.sort(PORT_INDEX_ORDER);
                if (serverPorts.isEmpty()) {
                    continue;
                }

                int baseSwitchIdx = serverOrdinal % switchCount;
                int portOrdinal = 0;
                for (DevicePortDescriptor serverPort : serverPorts) {
                    int preferredSwitchIdx = (baseSwitchIdx + portOrdinal) % switchCount;
                    SwitchPick pick = selectSwitchPort(
                            activeSwitches, freeSwitchPorts, preferredSwitchIdx, serverPort);
                    if (pick == null) {
                        portOrdinal++;
                        continue;
                    }

                    ControlPlaneDevice targetSwitch = activeSwitches.get(pick.switchListIndex);
                    DevicePortDescriptor switchPort = freeSwitchPorts.get(pick.switchListIndex).remove(pick.portListIndex);

                    PortEndpoint epA = new PortEndpoint(server.deviceNodeId(), serverPort.portIndex());
                    PortEndpoint epB = new PortEndpoint(targetSwitch.deviceNodeId(), switchPort.portIndex());
                    occupied.add(epA);
                    occupied.add(epB);

                    boolean useCopperPatch = serverPort.mediaKind() == PortMediaKind.RJ45_COPPER
                            && switchPort.mediaKind() == PortMediaKind.RJ45_COPPER;
                    String cableSpecId = useCopperPatch
                            ? PortNegotiator.CABLE_RACK_PATCH_COPPER
                            : CablePalette.DAC_100G.id();
                    long cableMaxMbps = useCopperPatch
                            ? PortNegotiator.RACK_PATCH_COPPER_MAX_MBPS
                            : CablePalette.DAC_100G.capacityMbps();

                    long negotiatedMbps = PortNegotiator.negotiateMbps(serverPort, switchPort, cableMaxMbps);
                    boolean carriesPoe = PortNegotiator.canCarryPoe(
                            serverPort, switchPort, cableSpecId, false, false);
                    long pathHash = computePathHash(columnIndex, epA, epB, cableSpecId);

                    planned.add(new PhysicalPortLink(
                            nextLinkId++,
                            epA,
                            epB,
                            cableSpecId,
                            negotiatedMbps,
                            carriesPoe,
                            pathHash,
                            true
                    ));
                    portOrdinal++;
                }
                serverOrdinal++;
            }
        }

        return planned;
    }

    private static SwitchPick selectSwitchPort(
            List<ControlPlaneDevice> activeSwitches,
            List<List<DevicePortDescriptor>> freeSwitchPorts,
            int preferredSwitchIdx,
            DevicePortDescriptor serverPort
    ) {
        int switchCount = activeSwitches.size();
        boolean serverIsCopper = serverPort.mediaKind() == PortMediaKind.RJ45_COPPER;

        // First pass: prefer media-class match (copper<->copper or non-copper<->non-copper) starting at MLAG peer.
        for (int offset = 0; offset < switchCount; offset++) {
            int swIdx = (preferredSwitchIdx + offset) % switchCount;
            List<DevicePortDescriptor> ports = freeSwitchPorts.get(swIdx);
            for (int i = 0; i < ports.size(); i++) {
                boolean switchIsCopper = ports.get(i).mediaKind() == PortMediaKind.RJ45_COPPER;
                if (serverIsCopper == switchIsCopper) {
                    return new SwitchPick(swIdx, i);
                }
            }
        }

        // Second pass: fall back to any available free downlink port starting at MLAG peer.
        for (int offset = 0; offset < switchCount; offset++) {
            int swIdx = (preferredSwitchIdx + offset) % switchCount;
            List<DevicePortDescriptor> ports = freeSwitchPorts.get(swIdx);
            if (!ports.isEmpty()) {
                return new SwitchPick(swIdx, 0);
            }
        }

        return null;
    }

    private static long computePathHash(
            int columnIndex,
            PortEndpoint epA,
            PortEndpoint epB,
            String cableSpecId
    ) {
        long h = 0x9E3779B97F4A7C15L * (columnIndex + 1L);
        h = mix64(h ^ epA.deviceNodeId());
        h = mix64(h ^ (epA.portIndex() * 0xBF58476D1CE4E5B9L));
        h = mix64(h ^ epB.deviceNodeId());
        h = mix64(h ^ (epB.portIndex() * 0x94D049BB133111EBL));
        h = mix64(h ^ cableSpecId.hashCode());
        return h;
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private record SwitchPick(int switchListIndex, int portListIndex) {
    }
}

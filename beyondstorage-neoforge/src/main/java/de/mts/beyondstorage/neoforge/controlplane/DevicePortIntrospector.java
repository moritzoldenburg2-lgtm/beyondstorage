package de.mts.beyondstorage.neoforge.controlplane;

import de.mts.beyondstorage.core.controlplane.ApHardwareTier;
import de.mts.beyondstorage.core.controlplane.ControlPlaneDevice;
import de.mts.beyondstorage.core.controlplane.DevicePortDescriptor;
import de.mts.beyondstorage.core.controlplane.DeviceRole;
import de.mts.beyondstorage.core.controlplane.PortMediaKind;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.fabric.SwitchLinkCatalog;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Derives exact {@link DevicePortDescriptor} lists, PoE budgets/draws, and backplane/L3 ratings
 * for all managed Beyond Storage device classes: servers, switches, core L3 routers, access
 * points, terminals, and peripheral gates.
 */
public final class DevicePortIntrospector {
    public static final long DEFAULT_SERVER_NIC_MBPS = 1_000L;
    public static final long TERMINAL_MAX_MBPS = 1_000L;
    public static final long TERMINAL_POE_DRAW_FE_PER_TICK = 0L;
    public static final long PERIPHERAL_GATE_MAX_MBPS = 1_000L;

    public static final long POE_BUDGET_T1_FE_PER_TICK = 120L;
    public static final long POE_BUDGET_T2_FE_PER_TICK = 240L;
    public static final long POE_BUDGET_T3_FE_PER_TICK = 360L;
    public static final long POE_BUDGET_T4_PLUS_FE_PER_TICK = 480L;

    /**
     * Summary of introspected port descriptors and power/throughput parameters for a single device.
     */
    public record DeviceIntrospection(
            DeviceRole role,
            List<DevicePortDescriptor> ports,
            long poeBudgetFePerTick,
            long poeDrawFePerTick,
            long backplaneMbps,
            long l3ThroughputMbps
    ) {
        public DeviceIntrospection {
            Objects.requireNonNull(role, "role");
            ports = List.copyOf(Objects.requireNonNull(ports, "ports"));
        }

        /**
         * Builds a {@link ControlPlaneDevice} combining this introspection with placement and IP state.
         */
        public ControlPlaneDevice toDevice(
                long deviceNodeId,
                String hostname,
                String modelId,
                int rackColumnIndex,
                long rackId,
                int baseU,
                boolean devicePowered,
                int staticIpv4,
                int staticPrefixLen,
                int staticGatewayIpv4
        ) {
            return new ControlPlaneDevice(
                    deviceNodeId,
                    this.role,
                    hostname,
                    modelId,
                    rackColumnIndex,
                    rackId,
                    baseU,
                    devicePowered,
                    this.poeBudgetFePerTick,
                    this.poeDrawFePerTick,
                    this.backplaneMbps,
                    this.l3ThroughputMbps,
                    this.ports,
                    staticIpv4,
                    staticPrefixLen,
                    staticGatewayIpv4
            );
        }
    }

    private DevicePortIntrospector() {
    }

    /**
     * Introspects a server module's onboard board NICs and installed PCIe NIC cards.
     * Bare boards with zero onboard or add-in NIC ports default to {@code 1x 1G RJ45 eth0}
     * ({@code poeCapable = false}) so every assembled server is always patchable.
     */
    public static DeviceIntrospection introspectServer(
            long deviceNodeId,
            @Nullable ServerHardwareComponent hardware,
            @Nullable HardwareLookup lookup
    ) {
        List<DevicePortDescriptor> ports = new ArrayList<>();
        int nextPortIndex = 0;
        int ethCounter = 0;
        int sfpCounter = 0;
        int qsfpCounter = 0;
        long aggregateMbps = 0L;

        if (hardware != null && lookup != null) {
            // 1. Onboard NIC ports from the motherboard definition (if any)
            Optional<HardwareDefinition> boardDef = lookup.findByItem(hardware.boardId());
            if (boardDef.isPresent()) {
                HardwareDefinition.Stats stats = boardDef.get().stats();
                if (stats.nicPorts() > 0) {
                    long mbps = stats.nicPortMbps() > 0 ? stats.nicPortMbps() : DEFAULT_SERVER_NIC_MBPS;
                    PortMediaKind media = inferServerNicMedia(hardware.boardId().getPath(), mbps);
                    for (int i = 0; i < stats.nicPorts(); i++) {
                        String label = nextNicLabel(media, ethCounter, sfpCounter, qsfpCounter);
                        if (media == PortMediaKind.RJ45_COPPER) {
                            ethCounter++;
                        } else if (media == PortMediaKind.QSFP_HIGH_SPEED) {
                            qsfpCounter++;
                        } else {
                            sfpCounter++;
                        }
                        ports.add(new DevicePortDescriptor(
                                nextPortIndex,
                                label,
                                false,
                                media,
                                mbps,
                                false,
                                DevicePortDescriptor.generateMac(deviceNodeId, nextPortIndex)
                        ));
                        nextPortIndex++;
                        aggregateMbps += mbps;
                    }
                }
            }

            // 2. Add-in PCIe NIC cards
            List<Identifier> cards = hardware.cardIds();
            for (int c = 0; c < cards.size(); c++) {
                Identifier cardId = cards.get(c);
                Optional<HardwareDefinition> cardDef = lookup.findByItem(cardId);
                if (cardDef.isEmpty()) {
                    continue;
                }
                HardwareDefinition.Stats stats = cardDef.get().stats();
                if (stats.nicPorts() <= 0) {
                    continue;
                }
                long mbps = stats.nicPortMbps() > 0 ? stats.nicPortMbps() : DEFAULT_SERVER_NIC_MBPS;
                PortMediaKind media = inferServerNicMedia(cardId.getPath(), mbps);
                for (int i = 0; i < stats.nicPorts(); i++) {
                    String label = nextNicLabel(media, ethCounter, sfpCounter, qsfpCounter);
                    if (media == PortMediaKind.RJ45_COPPER) {
                        ethCounter++;
                    } else if (media == PortMediaKind.QSFP_HIGH_SPEED) {
                        qsfpCounter++;
                    } else {
                        sfpCounter++;
                    }
                    ports.add(new DevicePortDescriptor(
                            nextPortIndex,
                            label,
                            false,
                            media,
                            mbps,
                            false,
                            DevicePortDescriptor.generateMac(deviceNodeId, nextPortIndex)
                    ));
                    nextPortIndex++;
                    aggregateMbps += mbps;
                }
            }
        }

        // Bare board fallback: guarantee every server has at least 1x 1G RJ45 eth0.
        if (ports.isEmpty()) {
            ports.add(new DevicePortDescriptor(
                    0,
                    "eth0",
                    false,
                    PortMediaKind.RJ45_COPPER,
                    DEFAULT_SERVER_NIC_MBPS,
                    false,
                    DevicePortDescriptor.generateMac(deviceNodeId, 0)
            ));
            aggregateMbps = DEFAULT_SERVER_NIC_MBPS;
        }

        return new DeviceIntrospection(
                DeviceRole.SERVER,
                ports,
                0L,
                0L,
                aggregateMbps,
                0L
        );
    }

    /**
     * Introspects a switch or core L3 router using {@link SwitchLinkCatalog}.
     * Returns {@code null} if {@code itemIdOrPath} is not recognized as a switch or router module.
     */
    public static @Nullable DeviceIntrospection introspectSwitchOrRouter(
            long deviceNodeId,
            @Nullable String itemIdOrPath
    ) {
        SwitchLinkCatalog.SwitchLinkSpec spec = SwitchLinkCatalog.lookup(itemIdOrPath);
        if (spec == null) {
            return null;
        }
        return spec.isL3Router()
                ? introspectRouter(deviceNodeId, spec)
                : introspectSwitch(deviceNodeId, spec);
    }

    /**
     * Introspects a Layer 2/access/leaf/spine switch from its {@link SwitchLinkCatalog.SwitchLinkSpec}.
     */
    public static DeviceIntrospection introspectSwitch(
            long deviceNodeId,
            SwitchLinkCatalog.SwitchLinkSpec spec
    ) {
        Objects.requireNonNull(spec, "spec");
        PortMediaKind downlinkMedia = spec.downlinkMedia();
        PortMediaKind uplinkMedia = spec.uplinkMedia();
        long downlinkMbps = Math.max(1L, spec.downlinkMbps() > 0 ? spec.downlinkMbps() : spec.linkClassMbps());
        long uplinkMbps = Math.max(1L, spec.uplinkMbps() > 0 ? spec.uplinkMbps() : spec.linkClassMbps());
        long poeBudget = Math.max(0L, spec.poeBudgetFePerTick());
        boolean downlinkPoe = poeBudget > 0L && downlinkMedia == PortMediaKind.RJ45_COPPER;

        int downlinks = Math.max(0, spec.downlinkPorts());
        int uplinks = Math.max(0, spec.uplinkPorts());
        List<DevicePortDescriptor> ports = new ArrayList<>(downlinks + uplinks);

        int idx = 0;
        for (int d = 1; d <= downlinks; d++) {
            ports.add(new DevicePortDescriptor(
                    idx,
                    switchDownlinkLabel(downlinkMedia, downlinkMbps, d),
                    false,
                    downlinkMedia,
                    downlinkMbps,
                    downlinkPoe,
                    DevicePortDescriptor.generateMac(deviceNodeId, idx)
            ));
            idx++;
        }
        for (int u = 1; u <= uplinks; u++) {
            ports.add(new DevicePortDescriptor(
                    idx,
                    switchUplinkLabel(uplinkMedia, uplinkMbps, u),
                    true,
                    uplinkMedia,
                    uplinkMbps,
                    false,
                    DevicePortDescriptor.generateMac(deviceNodeId, idx)
            ));
            idx++;
        }

        return new DeviceIntrospection(
                DeviceRole.SWITCH,
                ports,
                poeBudget,
                0L,
                Math.max(0L, spec.backplaneMbps()),
                0L
        );
    }

    /**
     * Introspects a Core L3 router ({@code router_core_Np_*} or legacy {@code router_module}).
     * Legacy {@code router_module} exposes a minimum of {@code 2} routed ports ({@code P1}, {@code P2}).
     */
    public static DeviceIntrospection introspectRouter(
            long deviceNodeId,
            SwitchLinkCatalog.SwitchLinkSpec spec
    ) {
        Objects.requireNonNull(spec, "spec");
        int portCount = Math.max(2, spec.totalPorts());
        long portMbps = Math.max(1L, spec.uplinkMbps() > 0
                ? spec.uplinkMbps()
                : (spec.downlinkMbps() > 0 ? spec.downlinkMbps() : spec.linkClassMbps()));
        PortMediaKind media = spec.uplinkPorts() > 0 ? spec.uplinkMedia() : spec.downlinkMedia();

        List<DevicePortDescriptor> ports = new ArrayList<>(portCount);
        for (int i = 0; i < portCount; i++) {
            ports.add(new DevicePortDescriptor(
                    i,
                    routerPortLabel(media, portMbps, i + 1),
                    true,
                    media,
                    portMbps,
                    false,
                    DevicePortDescriptor.generateMac(deviceNodeId, i)
            ));
        }

        long throughput = spec.l3ThroughputMbps() > 0L
                ? spec.l3ThroughputMbps()
                : portCount * portMbps;

        return new DeviceIntrospection(
                DeviceRole.L3_ROUTER,
                ports,
                0L,
                0L,
                Math.max(spec.backplaneMbps(), throughput),
                throughput
        );
    }

    /**
     * Introspects a wireless Access Point using its {@link ApHardwareTier}.
     * Uses {@link PortMediaKind#RJ45_COPPER} with {@code poeCapable = true} across all tiers so
     * copper twisted-pair links ({@code cat_6a_10g}, {@code cat_7_25g}, {@code rack_patch_copper})
     * cleanly deliver PoE/PoE++ power.
     */
    public static DeviceIntrospection introspectAccessPoint(long deviceNodeId, ApHardwareTier tier) {
        Objects.requireNonNull(tier, "tier");
        String portLabel = switch (tier) {
            case WIFI6_1G -> "eth0";
            case WIFI7_10G -> "sfp0";
            case ENTERPRISE_25G -> "sfp28_0";
        };
        List<DevicePortDescriptor> ports = List.of(new DevicePortDescriptor(
                0,
                portLabel,
                true,
                PortMediaKind.RJ45_COPPER,
                tier.maxMbps(),
                true,
                DevicePortDescriptor.generateMac(deviceNodeId, 0)
        ));
        return new DeviceIntrospection(
                DeviceRole.ACCESS_POINT,
                ports,
                0L,
                tier.poeDrawFePerTick(),
                tier.maxMbps(),
                0L
        );
    }

    /**
     * Introspects a wired {@code terminal} or {@code rack_terminal} endpoint.
     */
    public static DeviceIntrospection introspectTerminal(long deviceNodeId) {
        List<DevicePortDescriptor> ports = List.of(new DevicePortDescriptor(
                0,
                "eth0",
                false,
                PortMediaKind.RJ45_COPPER,
                TERMINAL_MAX_MBPS,
                false,
                DevicePortDescriptor.generateMac(deviceNodeId, 0)
        ));
        return new DeviceIntrospection(
                DeviceRole.TERMINAL,
                ports,
                0L,
                TERMINAL_POE_DRAW_FE_PER_TICK,
                TERMINAL_MAX_MBPS,
                0L
        );
    }

    /**
     * Introspects a {@code machine_gate} peripheral endpoint.
     */
    public static DeviceIntrospection introspectPeripheralGate(long deviceNodeId) {
        List<DevicePortDescriptor> ports = List.of(new DevicePortDescriptor(
                0,
                "eth0",
                false,
                PortMediaKind.RJ45_COPPER,
                PERIPHERAL_GATE_MAX_MBPS,
                false,
                DevicePortDescriptor.generateMac(deviceNodeId, 0)
        ));
        return new DeviceIntrospection(
                DeviceRole.PERIPHERAL_GATE,
                ports,
                0L,
                0L,
                PERIPHERAL_GATE_MAX_MBPS,
                0L
        );
    }

    /**
     * Returns the realistic PoE PSE budget in FE/t for a copper switch tier.
     */
    public static long poeBudgetForTier(int tier) {
        if (tier <= 1) {
            return POE_BUDGET_T1_FE_PER_TICK;
        }
        if (tier == 2) {
            return POE_BUDGET_T2_FE_PER_TICK;
        }
        if (tier == 3) {
            return POE_BUDGET_T3_FE_PER_TICK;
        }
        return POE_BUDGET_T4_PLUS_FE_PER_TICK;
    }

    private static String switchDownlinkLabel(PortMediaKind media, long mbps, int oneBasedIndex) {
        return switch (media) {
            case RJ45_COPPER -> String.valueOf(oneBasedIndex);
            case SFP_OPTICAL_OR_DAC -> "SFP" + oneBasedIndex;
            case QSFP_HIGH_SPEED -> (mbps >= 800_000L ? "OSFP" : "QSFP") + oneBasedIndex;
            case VIRTUAL_BACKPLANE -> "V" + oneBasedIndex;
        };
    }

    private static String switchUplinkLabel(PortMediaKind media, long mbps, int oneBasedIndex) {
        return switch (media) {
            case RJ45_COPPER -> "U" + oneBasedIndex;
            case SFP_OPTICAL_OR_DAC -> "SFP-U" + oneBasedIndex;
            case QSFP_HIGH_SPEED -> (mbps >= 800_000L ? "OSFP-U" : "QSFP-U") + oneBasedIndex;
            case VIRTUAL_BACKPLANE -> "V-U" + oneBasedIndex;
        };
    }

    private static String routerPortLabel(PortMediaKind media, long mbps, int oneBasedIndex) {
        return switch (media) {
            case RJ45_COPPER, VIRTUAL_BACKPLANE -> "P" + oneBasedIndex;
            case SFP_OPTICAL_OR_DAC -> "SFP" + oneBasedIndex;
            case QSFP_HIGH_SPEED -> (mbps >= 800_000L ? "OSFP" : "QSFP") + oneBasedIndex;
        };
    }

    private static PortMediaKind inferServerNicMedia(String itemPath, long mbps) {
        String lower = itemPath.toLowerCase(Locale.ROOT);
        if (lower.contains("rj45") || mbps <= 2_500L) {
            return PortMediaKind.RJ45_COPPER;
        }
        if (lower.contains("qsfp") || lower.contains("osfp") || mbps >= 100_000L) {
            return PortMediaKind.QSFP_HIGH_SPEED;
        }
        return PortMediaKind.SFP_OPTICAL_OR_DAC;
    }

    private static String nextNicLabel(PortMediaKind media, int ethCounter, int sfpCounter, int qsfpCounter) {
        return switch (media) {
            case RJ45_COPPER -> "eth" + ethCounter;
            case QSFP_HIGH_SPEED -> "qsfp" + qsfpCounter;
            case SFP_OPTICAL_OR_DAC -> "sfp" + sfpCounter;
            case VIRTUAL_BACKPLANE -> "veth" + ethCounter;
        };
    }
}

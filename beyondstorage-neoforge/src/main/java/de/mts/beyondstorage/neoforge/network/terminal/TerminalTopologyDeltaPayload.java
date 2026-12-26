package de.mts.beyondstorage.neoforge.network.terminal;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * S2C pull-delta payload for Tab 2 ({@code TOPOLOGY}). Sent strictly while {@code activeTab == 2}.
 */
public record TerminalTopologyDeltaPayload(
        TerminalHeaderSnapshot header,
        int portsUsed,
        int portsProvided,
        int rackLinkPorts,
        int serverPorts,
        int gateCount,
        int terminalCount,
        int accessPointCount,
        int extractorCount,
        int researchBayCount,
        int serverBenchCount,
        long currentBwSubUnits,
        long maxBwSubUnits,
        long feDemandPerTick,
        long storedFe,
        long upsCapacityFe,
        boolean upsDischarging,
        long autonomyTicks,
        List<RackHealthView> racks,
        List<SubnetView> subnets,
        boolean creativePowered,
        long ingressBwSubUnitsPerTick,
        long egressBwSubUnitsPerTick,
        long totalBwSubUnitsPerTick,
        long maxBwSubUnitsPerTick,
        long driveBwUsedSubUnitsPerTick,
        long driveBwCapacitySubUnitsPerTick,
        List<ServerUtilizationView> servers
) implements CustomPacketPayload {
    public TerminalTopologyDeltaPayload(
            TerminalHeaderSnapshot header,
            int portsUsed,
            int portsProvided,
            int rackLinkPorts,
            int serverPorts,
            int gateCount,
            int terminalCount,
            int accessPointCount,
            int extractorCount,
            int researchBayCount,
            long currentBwSubUnits,
            long maxBwSubUnits,
            long feDemandPerTick,
            long storedFe,
            long upsCapacityFe,
            boolean upsDischarging,
            long autonomyTicks,
            List<RackHealthView> racks,
            List<SubnetView> subnets
    ) {
        this(
                header, portsUsed, portsProvided, rackLinkPorts, serverPorts,
                gateCount, terminalCount, accessPointCount, extractorCount, researchBayCount,
                currentBwSubUnits, maxBwSubUnits, feDemandPerTick, storedFe, upsCapacityFe,
                upsDischarging, autonomyTicks, racks, subnets, false
        );
    }

    public TerminalTopologyDeltaPayload(
            TerminalHeaderSnapshot header,
            int portsUsed,
            int portsProvided,
            int rackLinkPorts,
            int serverPorts,
            int gateCount,
            int terminalCount,
            int accessPointCount,
            int extractorCount,
            int researchBayCount,
            long currentBwSubUnits,
            long maxBwSubUnits,
            long feDemandPerTick,
            long storedFe,
            long upsCapacityFe,
            boolean upsDischarging,
            long autonomyTicks,
            List<RackHealthView> racks,
            List<SubnetView> subnets,
            boolean creativePowered
    ) {
        this(
                header, portsUsed, portsProvided, rackLinkPorts, serverPorts,
                gateCount, terminalCount, accessPointCount, extractorCount, researchBayCount, 0,
                currentBwSubUnits, maxBwSubUnits, feDemandPerTick, storedFe, upsCapacityFe,
                upsDischarging, autonomyTicks, racks, subnets, creativePowered,
                0L, 0L, currentBwSubUnits, maxBwSubUnits, 0L, 0L, List.of()
        );
    }

    public static final int MAX_RACKS = 256;
    public static final int MAX_SUBNETS = 128;
    public static final int MAX_SERVERS = 512;

    public static final CustomPacketPayload.Type<TerminalTopologyDeltaPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "terminal_topology_delta"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TerminalTopologyDeltaPayload> STREAM_CODEC =
            StreamCodec.of(TerminalTopologyDeltaPayload::encode, TerminalTopologyDeltaPayload::decode);

    /**
     * Returns the exact sum of all port breakdown components in this payload.
     */
    public int sumPortBreakdown() {
        return this.rackLinkPorts
                + this.serverPorts
                + this.gateCount
                + this.terminalCount
                + this.accessPointCount
                + this.extractorCount
                + this.researchBayCount
                + this.serverBenchCount;
    }

    public record RackHealthView(
            long rackId,
            BlockPos pos,
            boolean anchorHost,
            int usedU,
            int currentHeatHu,
            int idleHeatHu,
            int maxHeatHu,
            int coolingCapacityHu,
            double efficiency,
            byte coolingMode,
            boolean hasCoolingTower,
            boolean activeCoolingTower
    ) {
        public static final int URGENCY_CRITICAL = 0;
        public static final int URGENCY_WARNING = 1;
        public static final int URGENCY_NOMINAL = 2;

        public int urgencyTier(boolean networkPowered) {
            if (!networkPowered
                    || this.efficiency < 0.999999
                    || (this.currentHeatHu > this.coolingCapacityHu && this.currentHeatHu > 0)) {
                return URGENCY_CRITICAL;
            }
            if (this.coolingCapacityHu > 0
                    && (long) this.currentHeatHu * 100L > (long) this.coolingCapacityHu * 85L) {
                return URGENCY_WARNING;
            }
            return URGENCY_NOMINAL;
        }

        public double heatUtilizationRatio() {
            if (this.coolingCapacityHu <= 0) {
                return (this.currentHeatHu > 0) ? Double.MAX_VALUE : 0.0;
            }
            return (double) this.currentHeatHu / (double) this.coolingCapacityHu;
        }

        public static void encode(RegistryFriendlyByteBuf buf, RackHealthView r) {
            ByteBufCodecs.VAR_LONG.encode(buf, r.rackId);
            BlockPos.STREAM_CODEC.encode(buf, r.pos);
            int flags = (r.anchorHost ? 1 : 0)
                    | (r.hasCoolingTower ? 2 : 0)
                    | (r.activeCoolingTower ? 4 : 0);
            buf.writeByte(flags);
            ByteBufCodecs.VAR_INT.encode(buf, r.usedU);
            ByteBufCodecs.VAR_INT.encode(buf, r.currentHeatHu);
            ByteBufCodecs.VAR_INT.encode(buf, r.idleHeatHu);
            ByteBufCodecs.VAR_INT.encode(buf, r.maxHeatHu);
            ByteBufCodecs.VAR_INT.encode(buf, r.coolingCapacityHu);
            buf.writeDouble(r.efficiency);
            buf.writeByte(r.coolingMode);
        }

        public static RackHealthView decode(RegistryFriendlyByteBuf buf) {
            long rackId = ByteBufCodecs.VAR_LONG.decode(buf);
            BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
            int flags = buf.readUnsignedByte();
            int usedU = ByteBufCodecs.VAR_INT.decode(buf);
            int curHeat = ByteBufCodecs.VAR_INT.decode(buf);
            int idleHeat = ByteBufCodecs.VAR_INT.decode(buf);
            int maxHeat = ByteBufCodecs.VAR_INT.decode(buf);
            int coolCap = ByteBufCodecs.VAR_INT.decode(buf);
            double eff = buf.readDouble();
            byte mode = buf.readByte();
            return new RackHealthView(
                    rackId, pos,
                    (flags & 1) != 0,
                    usedU, curHeat, idleHeat, maxHeat, coolCap, eff, mode,
                    (flags & 2) != 0,
                    (flags & 4) != 0
            );
        }
    }

    public record SubnetView(
            long routerId,
            long mainNetworkId,
            long subNetworkId,
            boolean cycleBlocked,
            int hopDepth,
            boolean feBridgeEnabled,
            long maxFeBridgePerTick,
            long lastTransferredSubUnits,
            int inboundRuleCount,
            int outboundRuleCount
    ) {
        public static void encode(RegistryFriendlyByteBuf buf, SubnetView s) {
            ByteBufCodecs.VAR_LONG.encode(buf, s.routerId);
            ByteBufCodecs.VAR_LONG.encode(buf, s.mainNetworkId);
            ByteBufCodecs.VAR_LONG.encode(buf, s.subNetworkId);
            int flags = (s.cycleBlocked ? 1 : 0) | (s.feBridgeEnabled ? 2 : 0);
            buf.writeByte(flags);
            ByteBufCodecs.VAR_INT.encode(buf, s.hopDepth);
            ByteBufCodecs.VAR_LONG.encode(buf, s.maxFeBridgePerTick);
            ByteBufCodecs.VAR_LONG.encode(buf, s.lastTransferredSubUnits);
            ByteBufCodecs.VAR_INT.encode(buf, s.inboundRuleCount);
            ByteBufCodecs.VAR_INT.encode(buf, s.outboundRuleCount);
        }

        public static SubnetView decode(RegistryFriendlyByteBuf buf) {
            long routerId = ByteBufCodecs.VAR_LONG.decode(buf);
            long mainId = ByteBufCodecs.VAR_LONG.decode(buf);
            long subId = ByteBufCodecs.VAR_LONG.decode(buf);
            int flags = buf.readUnsignedByte();
            int hop = ByteBufCodecs.VAR_INT.decode(buf);
            long maxFe = ByteBufCodecs.VAR_LONG.decode(buf);
            long lastBw = ByteBufCodecs.VAR_LONG.decode(buf);
            int inCount = ByteBufCodecs.VAR_INT.decode(buf);
            int outCount = ByteBufCodecs.VAR_INT.decode(buf);
            return new SubnetView(
                    routerId, mainId, subId,
                    (flags & 1) != 0, hop, (flags & 2) != 0,
                    maxFe, lastBw, inCount, outCount
            );
        }
    }

    public record ServerUtilizationView(
            long moduleId,
            long rackId,
            BlockPos rackPos,
            Direction rackFacing,
            byte baseU,
            byte heightU,
            String label,
            byte frontVariant,
            long driveBwUsedSubUnits,
            long driveBwCapSubUnits,
            long storageUsed,
            long storageCap,
            int currentHeatHu,
            int maxHeatHu
    ) {
        public ServerUtilizationView {
            rackFacing = (rackFacing == null) ? Direction.NORTH : rackFacing;
            label = (label == null) ? "" : label;
        }

        public double driveBwUtilizationRatio() {
            return (this.driveBwCapSubUnits > 0L)
                    ? ((double) this.driveBwUsedSubUnits / (double) this.driveBwCapSubUnits)
                    : 0.0;
        }

        public double storageFillRatio() {
            return (this.storageCap > 0L)
                    ? ((double) this.storageUsed / (double) this.storageCap)
                    : 0.0;
        }

        public static void encode(RegistryFriendlyByteBuf buf, ServerUtilizationView s) {
            ByteBufCodecs.VAR_LONG.encode(buf, s.moduleId);
            ByteBufCodecs.VAR_LONG.encode(buf, s.rackId);
            BlockPos.STREAM_CODEC.encode(buf, s.rackPos);
            buf.writeByte(s.rackFacing.get3DDataValue());
            buf.writeByte(s.baseU);
            buf.writeByte(s.heightU);
            ByteBufCodecs.STRING_UTF8.encode(buf, s.label);
            buf.writeByte(s.frontVariant);
            ByteBufCodecs.VAR_LONG.encode(buf, s.driveBwUsedSubUnits);
            ByteBufCodecs.VAR_LONG.encode(buf, s.driveBwCapSubUnits);
            ByteBufCodecs.VAR_LONG.encode(buf, s.storageUsed);
            ByteBufCodecs.VAR_LONG.encode(buf, s.storageCap);
            ByteBufCodecs.VAR_INT.encode(buf, s.currentHeatHu);
            ByteBufCodecs.VAR_INT.encode(buf, s.maxHeatHu);
        }

        public static ServerUtilizationView decode(RegistryFriendlyByteBuf buf) {
            long moduleId = ByteBufCodecs.VAR_LONG.decode(buf);
            long rackId = ByteBufCodecs.VAR_LONG.decode(buf);
            BlockPos rackPos = BlockPos.STREAM_CODEC.decode(buf);
            Direction rackFacing = Direction.from3DDataValue(buf.readUnsignedByte() % 6);
            byte baseU = buf.readByte();
            byte heightU = buf.readByte();
            String label = ByteBufCodecs.STRING_UTF8.decode(buf);
            byte frontVariant = buf.readByte();
            long driveBwUsed = ByteBufCodecs.VAR_LONG.decode(buf);
            long driveBwCap = ByteBufCodecs.VAR_LONG.decode(buf);
            long storageUsed = ByteBufCodecs.VAR_LONG.decode(buf);
            long storageCap = ByteBufCodecs.VAR_LONG.decode(buf);
            int curHeat = ByteBufCodecs.VAR_INT.decode(buf);
            int maxHeat = ByteBufCodecs.VAR_INT.decode(buf);
            return new ServerUtilizationView(
                    moduleId, rackId, rackPos, rackFacing, baseU, heightU,
                    label, frontVariant, driveBwUsed, driveBwCap, storageUsed, storageCap, curHeat, maxHeat
            );
        }
    }

    public static Comparator<ServerUtilizationView> serverUtilizationComparator() {
        return Comparator.comparingDouble(ServerUtilizationView::driveBwUtilizationRatio).reversed()
                .thenComparing(Comparator.comparingDouble(ServerUtilizationView::storageFillRatio).reversed())
                .thenComparing(Comparator.comparingInt(ServerUtilizationView::currentHeatHu).reversed())
                .thenComparingLong(ServerUtilizationView::rackId)
                .thenComparingInt(s -> Byte.toUnsignedInt(s.baseU()));
    }

    public static List<ServerUtilizationView> sortServersByUtilization(List<ServerUtilizationView> servers) {
        if (servers == null || servers.isEmpty()) {
            return List.of();
        }
        if (servers.size() == 1) {
            return List.copyOf(servers);
        }
        List<ServerUtilizationView> sorted = new ArrayList<>(servers);
        sorted.sort(serverUtilizationComparator());
        return List.copyOf(sorted);
    }

    public static Comparator<RackHealthView> urgencyComparator(boolean networkPowered) {
        return Comparator.comparingInt((RackHealthView r) -> r.urgencyTier(networkPowered))
                .thenComparingDouble(RackHealthView::efficiency)
                .thenComparing(Comparator.comparingDouble(RackHealthView::heatUtilizationRatio).reversed())
                .thenComparing(Comparator.comparingInt(RackHealthView::currentHeatHu).reversed())
                .thenComparingLong(RackHealthView::rackId);
    }

    public static List<RackHealthView> sortByUrgency(List<RackHealthView> racks, boolean networkPowered) {
        if (racks.size() <= 1) {
            return List.copyOf(racks);
        }
        List<RackHealthView> sorted = new ArrayList<>(racks);
        sorted.sort(urgencyComparator(networkPowered));
        return List.copyOf(sorted);
    }

    public TerminalTopologyDeltaPayload {
        racks = (racks.size() > MAX_RACKS) ? List.copyOf(racks.subList(0, MAX_RACKS)) : List.copyOf(racks);
        subnets = (subnets.size() > MAX_SUBNETS) ? List.copyOf(subnets.subList(0, MAX_SUBNETS)) : List.copyOf(subnets);
        servers = (servers == null)
                ? List.of()
                : ((servers.size() > MAX_SERVERS) ? List.copyOf(servers.subList(0, MAX_SERVERS)) : List.copyOf(servers));
    }

    private static void encode(RegistryFriendlyByteBuf buf, TerminalTopologyDeltaPayload p) {
        TerminalHeaderSnapshot.encode(buf, p.header);
        ByteBufCodecs.VAR_INT.encode(buf, p.portsUsed);
        ByteBufCodecs.VAR_INT.encode(buf, p.portsProvided);
        ByteBufCodecs.VAR_INT.encode(buf, p.rackLinkPorts);
        ByteBufCodecs.VAR_INT.encode(buf, p.serverPorts);
        ByteBufCodecs.VAR_INT.encode(buf, p.gateCount);
        ByteBufCodecs.VAR_INT.encode(buf, p.terminalCount);
        ByteBufCodecs.VAR_INT.encode(buf, p.accessPointCount);
        ByteBufCodecs.VAR_INT.encode(buf, p.extractorCount);
        ByteBufCodecs.VAR_INT.encode(buf, p.researchBayCount);
        ByteBufCodecs.VAR_INT.encode(buf, p.serverBenchCount);
        ByteBufCodecs.VAR_LONG.encode(buf, p.currentBwSubUnits);
        ByteBufCodecs.VAR_LONG.encode(buf, p.maxBwSubUnits);
        ByteBufCodecs.VAR_LONG.encode(buf, p.feDemandPerTick);
        ByteBufCodecs.VAR_LONG.encode(buf, p.storedFe);
        ByteBufCodecs.VAR_LONG.encode(buf, p.upsCapacityFe);
        buf.writeBoolean(p.upsDischarging);
        ByteBufCodecs.VAR_LONG.encode(buf, p.autonomyTicks);
        ByteBufCodecs.VAR_INT.encode(buf, p.racks.size());
        for (RackHealthView r : p.racks) {
            RackHealthView.encode(buf, r);
        }
        ByteBufCodecs.VAR_INT.encode(buf, p.subnets.size());
        for (SubnetView s : p.subnets) {
            SubnetView.encode(buf, s);
        }
        buf.writeBoolean(p.creativePowered);
        ByteBufCodecs.VAR_LONG.encode(buf, p.ingressBwSubUnitsPerTick);
        ByteBufCodecs.VAR_LONG.encode(buf, p.egressBwSubUnitsPerTick);
        ByteBufCodecs.VAR_LONG.encode(buf, p.totalBwSubUnitsPerTick);
        ByteBufCodecs.VAR_LONG.encode(buf, p.maxBwSubUnitsPerTick);
        ByteBufCodecs.VAR_LONG.encode(buf, p.driveBwUsedSubUnitsPerTick);
        ByteBufCodecs.VAR_LONG.encode(buf, p.driveBwCapacitySubUnitsPerTick);
        ByteBufCodecs.VAR_INT.encode(buf, p.servers.size());
        for (ServerUtilizationView sv : p.servers) {
            ServerUtilizationView.encode(buf, sv);
        }
    }

    private static TerminalTopologyDeltaPayload decode(RegistryFriendlyByteBuf buf) {
        TerminalHeaderSnapshot header = TerminalHeaderSnapshot.decode(buf);
        int portsUsed = ByteBufCodecs.VAR_INT.decode(buf);
        int portsProvided = ByteBufCodecs.VAR_INT.decode(buf);
        int rackLink = ByteBufCodecs.VAR_INT.decode(buf);
        int serverPorts = ByteBufCodecs.VAR_INT.decode(buf);
        int gateCount = ByteBufCodecs.VAR_INT.decode(buf);
        int termCount = ByteBufCodecs.VAR_INT.decode(buf);
        int apCount = ByteBufCodecs.VAR_INT.decode(buf);
        int extCount = ByteBufCodecs.VAR_INT.decode(buf);
        int resCount = ByteBufCodecs.VAR_INT.decode(buf);
        int benchCount = ByteBufCodecs.VAR_INT.decode(buf);
        long curBw = ByteBufCodecs.VAR_LONG.decode(buf);
        long maxBw = ByteBufCodecs.VAR_LONG.decode(buf);
        long feDemand = ByteBufCodecs.VAR_LONG.decode(buf);
        long storedFe = ByteBufCodecs.VAR_LONG.decode(buf);
        long upsCap = ByteBufCodecs.VAR_LONG.decode(buf);
        boolean upsDischarging = buf.readBoolean();
        long autonomy = ByteBufCodecs.VAR_LONG.decode(buf);
        int rackCount = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, MAX_RACKS);
        List<RackHealthView> racks = new ArrayList<>(rackCount);
        for (int i = 0; i < rackCount; i++) {
            racks.add(RackHealthView.decode(buf));
        }
        int subCount = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, MAX_SUBNETS);
        List<SubnetView> subnets = new ArrayList<>(subCount);
        for (int i = 0; i < subCount; i++) {
            subnets.add(SubnetView.decode(buf));
        }
        boolean creativePowered = buf.readBoolean();
        long inBw = ByteBufCodecs.VAR_LONG.decode(buf);
        long outBw = ByteBufCodecs.VAR_LONG.decode(buf);
        long totalBw = ByteBufCodecs.VAR_LONG.decode(buf);
        long maxBwPerTick = ByteBufCodecs.VAR_LONG.decode(buf);
        long driveBwUsed = ByteBufCodecs.VAR_LONG.decode(buf);
        long driveBwCap = ByteBufCodecs.VAR_LONG.decode(buf);
        int serverCount = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, MAX_SERVERS);
        List<ServerUtilizationView> servers = new ArrayList<>(serverCount);
        for (int i = 0; i < serverCount; i++) {
            servers.add(ServerUtilizationView.decode(buf));
        }
        return new TerminalTopologyDeltaPayload(
                header, portsUsed, portsProvided, rackLink, serverPorts,
                gateCount, termCount, apCount, extCount, resCount, benchCount,
                curBw, maxBw, feDemand, storedFe, upsCap, upsDischarging, autonomy,
                racks, subnets, creativePowered,
                inBw, outBw, totalBw, maxBwPerTick, driveBwUsed, driveBwCap, servers
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

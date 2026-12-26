package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Server-to-client pull-delta snapshot for players with an open {@code ServerRackMenu}.
 *
 * <p>Contains zero raw {@code ItemStack}s or stored inventory listings — only compact numeric
 * telemetry and pre-trimmed labels for up to 16 rack slots.
 */
public record RackTelemetryPayload(
        BlockPos rackPos,
        long networkId,
        long rackId,
        boolean anchorHost,
        int occupiedMask,
        boolean powered,
        boolean hasPortDeficit,
        int idleHeatHu,
        int currentHeatHu,
        int maxHeatHu,
        int internalCoolingHu,
        int externalCoolingHu,
        boolean hasCoolingTower,
        byte coolingMode,
        int efficiencyPercent,
        List<RackModuleUiEntry> modules,
        int rackCount,
        int totalPortsUsed,
        int totalPortsProvided,
        int rackLinkPorts,
        int serverPorts,
        int externalNodePorts,
        long totalBandwidthPerTick,
        long usedBandwidthSubUnits,
        long totalFeDemand,
        long netFeDelta,
        long totalUpsStoredFe,
        long totalUpsCapacityFe,
        boolean upsDischarging,
        long autonomyTicks,
        long totalItemUsed,
        long totalItemCapacity,
        long totalFluidUsed,
        long totalFluidCapacity,
        boolean activeCoolingTower,
        int pulloutMask,
        int openDrawerBaseU,
        boolean creativePowered
) implements CustomPacketPayload {
    public RackTelemetryPayload(
            BlockPos rackPos,
            long networkId,
            long rackId,
            boolean anchorHost,
            int occupiedMask,
            boolean powered,
            boolean hasPortDeficit,
            int idleHeatHu,
            int currentHeatHu,
            int maxHeatHu,
            int internalCoolingHu,
            int externalCoolingHu,
            boolean hasCoolingTower,
            byte coolingMode,
            int efficiencyPercent,
            List<RackModuleUiEntry> modules,
            int rackCount,
            int totalPortsUsed,
            int totalPortsProvided,
            int rackLinkPorts,
            int serverPorts,
            int externalNodePorts,
            long totalBandwidthPerTick,
            long usedBandwidthSubUnits,
            long totalFeDemand,
            long netFeDelta,
            long totalUpsStoredFe,
            long totalUpsCapacityFe,
            boolean upsDischarging,
            long autonomyTicks,
            long totalItemUsed,
            long totalItemCapacity,
            long totalFluidUsed,
            long totalFluidCapacity
    ) {
        this(
                rackPos, networkId, rackId, anchorHost, occupiedMask, powered, hasPortDeficit,
                idleHeatHu, currentHeatHu, maxHeatHu, internalCoolingHu, externalCoolingHu,
                hasCoolingTower, coolingMode, efficiencyPercent, modules, rackCount,
                totalPortsUsed, totalPortsProvided, rackLinkPorts, serverPorts, externalNodePorts,
                totalBandwidthPerTick, usedBandwidthSubUnits, totalFeDemand, netFeDelta,
                totalUpsStoredFe, totalUpsCapacityFe, upsDischarging, autonomyTicks,
                totalItemUsed, totalItemCapacity, totalFluidUsed, totalFluidCapacity, false,
                0, -1, false
        );
    }

    public RackTelemetryPayload(
            BlockPos rackPos,
            long networkId,
            long rackId,
            boolean anchorHost,
            int occupiedMask,
            boolean powered,
            boolean hasPortDeficit,
            int idleHeatHu,
            int currentHeatHu,
            int maxHeatHu,
            int internalCoolingHu,
            int externalCoolingHu,
            boolean hasCoolingTower,
            byte coolingMode,
            int efficiencyPercent,
            List<RackModuleUiEntry> modules,
            int rackCount,
            int totalPortsUsed,
            int totalPortsProvided,
            int rackLinkPorts,
            int serverPorts,
            int externalNodePorts,
            long totalBandwidthPerTick,
            long usedBandwidthSubUnits,
            long totalFeDemand,
            long netFeDelta,
            long totalUpsStoredFe,
            long totalUpsCapacityFe,
            boolean upsDischarging,
            long autonomyTicks,
            long totalItemUsed,
            long totalItemCapacity,
            long totalFluidUsed,
            long totalFluidCapacity,
            boolean activeCoolingTower
    ) {
        this(
                rackPos, networkId, rackId, anchorHost, occupiedMask, powered, hasPortDeficit,
                idleHeatHu, currentHeatHu, maxHeatHu, internalCoolingHu, externalCoolingHu,
                hasCoolingTower, coolingMode, efficiencyPercent, modules, rackCount,
                totalPortsUsed, totalPortsProvided, rackLinkPorts, serverPorts, externalNodePorts,
                totalBandwidthPerTick, usedBandwidthSubUnits, totalFeDemand, netFeDelta,
                totalUpsStoredFe, totalUpsCapacityFe, upsDischarging, autonomyTicks,
                totalItemUsed, totalItemCapacity, totalFluidUsed, totalFluidCapacity, activeCoolingTower,
                0, -1, false
        );
    }

    public RackTelemetryPayload(
            BlockPos rackPos,
            long networkId,
            long rackId,
            boolean anchorHost,
            int occupiedMask,
            boolean powered,
            boolean hasPortDeficit,
            int idleHeatHu,
            int currentHeatHu,
            int maxHeatHu,
            int internalCoolingHu,
            int externalCoolingHu,
            boolean hasCoolingTower,
            byte coolingMode,
            int efficiencyPercent,
            List<RackModuleUiEntry> modules,
            int rackCount,
            int totalPortsUsed,
            int totalPortsProvided,
            int rackLinkPorts,
            int serverPorts,
            int externalNodePorts,
            long totalBandwidthPerTick,
            long usedBandwidthSubUnits,
            long totalFeDemand,
            long netFeDelta,
            long totalUpsStoredFe,
            long totalUpsCapacityFe,
            boolean upsDischarging,
            long autonomyTicks,
            long totalItemUsed,
            long totalItemCapacity,
            long totalFluidUsed,
            long totalFluidCapacity,
            boolean activeCoolingTower,
            int pulloutMask,
            int openDrawerBaseU
    ) {
        this(
                rackPos, networkId, rackId, anchorHost, occupiedMask, powered, hasPortDeficit,
                idleHeatHu, currentHeatHu, maxHeatHu, internalCoolingHu, externalCoolingHu,
                hasCoolingTower, coolingMode, efficiencyPercent, modules, rackCount,
                totalPortsUsed, totalPortsProvided, rackLinkPorts, serverPorts, externalNodePorts,
                totalBandwidthPerTick, usedBandwidthSubUnits, totalFeDemand, netFeDelta,
                totalUpsStoredFe, totalUpsCapacityFe, upsDischarging, autonomyTicks,
                totalItemUsed, totalItemCapacity, totalFluidUsed, totalFluidCapacity, activeCoolingTower,
                pulloutMask, openDrawerBaseU, false
        );
    }

    public RackTelemetryPayload withTopLoaderState(int nextPulloutMask, int nextOpenDrawerBaseU) {
        if (this.pulloutMask == nextPulloutMask && this.openDrawerBaseU == nextOpenDrawerBaseU) {
            return this;
        }
        return new RackTelemetryPayload(
                this.rackPos, this.networkId, this.rackId, this.anchorHost, this.occupiedMask,
                this.powered, this.hasPortDeficit, this.idleHeatHu, this.currentHeatHu, this.maxHeatHu,
                this.internalCoolingHu, this.externalCoolingHu, this.hasCoolingTower, this.coolingMode,
                this.efficiencyPercent, this.modules, this.rackCount, this.totalPortsUsed,
                this.totalPortsProvided, this.rackLinkPorts, this.serverPorts, this.externalNodePorts,
                this.totalBandwidthPerTick, this.usedBandwidthSubUnits, this.totalFeDemand,
                this.netFeDelta, this.totalUpsStoredFe, this.totalUpsCapacityFe, this.upsDischarging,
                this.autonomyTicks, this.totalItemUsed, this.totalItemCapacity, this.totalFluidUsed,
                this.totalFluidCapacity, this.activeCoolingTower, nextPulloutMask, nextOpenDrawerBaseU,
                this.creativePowered
        );
    }

    public boolean isPulloutCapableAt(int baseU) {
        return baseU >= 0 && baseU < CoreConstants.RACK_UNITS && (this.pulloutMask & (1 << baseU)) != 0;
    }

    public boolean isDrawerOpenAt(int baseU) {
        return baseU >= 0 && this.openDrawerBaseU == baseU;
    }

    public static final CustomPacketPayload.Type<RackTelemetryPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "rack_telemetry"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RackTelemetryPayload> STREAM_CODEC =
            StreamCodec.of(RackTelemetryPayload::encode, RackTelemetryPayload::decode);

    public RackTelemetryPayload {
        if (modules == null) {
            modules = List.of();
        } else {
            if (modules.size() > CoreConstants.RACK_UNITS) {
                throw new IllegalArgumentException("Too many rack modules in payload: " + modules.size());
            }
            modules = List.copyOf(modules);
        }
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(FriendlyByteBuf buf, RackTelemetryPayload p) {
        BlockPos.STREAM_CODEC.encode(buf, p.rackPos);
        buf.writeVarLong(p.networkId);
        buf.writeVarLong(p.rackId);
        buf.writeBoolean(p.anchorHost);
        buf.writeVarInt(p.occupiedMask);
        buf.writeBoolean(p.powered);
        buf.writeBoolean(p.hasPortDeficit);
        buf.writeVarInt(p.idleHeatHu);
        buf.writeVarInt(p.currentHeatHu);
        buf.writeVarInt(p.maxHeatHu);
        buf.writeVarInt(p.internalCoolingHu);
        buf.writeVarInt(p.externalCoolingHu);
        buf.writeBoolean(p.hasCoolingTower);
        buf.writeByte(p.coolingMode);
        buf.writeVarInt(p.efficiencyPercent);

        buf.writeByte(p.modules.size());
        for (RackModuleUiEntry entry : p.modules) {
            RackModuleUiEntry.encode(buf, entry);
        }

        buf.writeVarInt(p.rackCount);
        buf.writeVarInt(p.totalPortsUsed);
        buf.writeVarInt(p.totalPortsProvided);
        buf.writeVarInt(p.rackLinkPorts);
        buf.writeVarInt(p.serverPorts);
        buf.writeVarInt(p.externalNodePorts);
        buf.writeVarLong(p.totalBandwidthPerTick);
        buf.writeVarLong(p.usedBandwidthSubUnits);
        buf.writeVarLong(p.totalFeDemand);
        buf.writeVarLong(p.netFeDelta);
        buf.writeVarLong(p.totalUpsStoredFe);
        buf.writeVarLong(p.totalUpsCapacityFe);
        buf.writeBoolean(p.upsDischarging);
        buf.writeLong(p.autonomyTicks);
        buf.writeVarLong(p.totalItemUsed);
        buf.writeVarLong(p.totalItemCapacity);
        buf.writeVarLong(p.totalFluidUsed);
        buf.writeVarLong(p.totalFluidCapacity);
        buf.writeBoolean(p.activeCoolingTower);
        buf.writeVarInt(p.pulloutMask);
        buf.writeVarInt(p.openDrawerBaseU);
        buf.writeBoolean(p.creativePowered);
    }

    public static RackTelemetryPayload decode(FriendlyByteBuf buf) {
        BlockPos rackPos = BlockPos.STREAM_CODEC.decode(buf);
        long networkId = buf.readVarLong();
        long rackId = buf.readVarLong();
        boolean anchorHost = buf.readBoolean();
        int occupiedMask = buf.readVarInt();
        boolean powered = buf.readBoolean();
        boolean hasPortDeficit = buf.readBoolean();
        int idleHeatHu = buf.readVarInt();
        int currentHeatHu = buf.readVarInt();
        int maxHeatHu = buf.readVarInt();
        int internalCoolingHu = buf.readVarInt();
        int externalCoolingHu = buf.readVarInt();
        boolean hasCoolingTower = buf.readBoolean();
        byte coolingMode = buf.readByte();
        int efficiencyPercent = buf.readVarInt();

        int moduleCount = buf.readUnsignedByte();
        if (moduleCount > CoreConstants.RACK_UNITS) {
            throw new IllegalArgumentException("Decoded rack module count exceeds 16: " + moduleCount);
        }
        List<RackModuleUiEntry> modules = new ArrayList<>(moduleCount);
        for (int i = 0; i < moduleCount; i++) {
            modules.add(RackModuleUiEntry.decode(buf));
        }

        int rackCount = buf.readVarInt();
        int totalPortsUsed = buf.readVarInt();
        int totalPortsProvided = buf.readVarInt();
        int rackLinkPorts = buf.readVarInt();
        int serverPorts = buf.readVarInt();
        int externalNodePorts = buf.readVarInt();
        long totalBandwidthPerTick = buf.readVarLong();
        long usedBandwidthSubUnits = buf.readVarLong();
        long totalFeDemand = buf.readVarLong();
        long netFeDelta = buf.readVarLong();
        long totalUpsStoredFe = buf.readVarLong();
        long totalUpsCapacityFe = buf.readVarLong();
        boolean upsDischarging = buf.readBoolean();
        long autonomyTicks = buf.readLong();
        long totalItemUsed = buf.readVarLong();
        long totalItemCapacity = buf.readVarLong();
        long totalFluidUsed = buf.readVarLong();
        long totalFluidCapacity = buf.readVarLong();
        boolean activeCoolingTower = buf.readBoolean();
        int pulloutMask = buf.readVarInt();
        int openDrawerBaseU = buf.readVarInt();
        boolean creativePowered = buf.readBoolean();

        return new RackTelemetryPayload(
                rackPos,
                networkId,
                rackId,
                anchorHost,
                occupiedMask,
                powered,
                hasPortDeficit,
                idleHeatHu,
                currentHeatHu,
                maxHeatHu,
                internalCoolingHu,
                externalCoolingHu,
                hasCoolingTower,
                coolingMode,
                efficiencyPercent,
                modules,
                rackCount,
                totalPortsUsed,
                totalPortsProvided,
                rackLinkPorts,
                serverPorts,
                externalNodePorts,
                totalBandwidthPerTick,
                usedBandwidthSubUnits,
                totalFeDemand,
                netFeDelta,
                totalUpsStoredFe,
                totalUpsCapacityFe,
                upsDischarging,
                autonomyTicks,
                totalItemUsed,
                totalItemCapacity,
                totalFluidUsed,
                totalFluidCapacity,
                activeCoolingTower,
                pulloutMask,
                openDrawerBaseU,
                creativePowered
        );
    }
}

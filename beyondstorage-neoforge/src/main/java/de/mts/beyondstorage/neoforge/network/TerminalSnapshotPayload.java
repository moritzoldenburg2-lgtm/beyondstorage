package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStackTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * S2C pull-delta snapshot sent strictly while {@code TerminalMenu} is open (5-tick delta poll).
 * Carries data for all 3 tabs: {@code STORAGE}, {@code CRAFTING}, and {@code NETWORK INFO}.
 */
public record TerminalSnapshotPayload(
        // Header & Access Status
        byte accessMode,
        long networkId,
        boolean online,
        boolean powered,
        boolean hasPortDeficit,
        int apDistanceChunks,
        int apRangeChunks,
        // Tab 1: STORAGE
        List<TerminalStockEntry> stockEntries,
        long itemUsed,
        long itemCapacity,
        long fluidUsed,
        long fluidCapacity,
        int mountedDriveCount,
        long usedBwSubUnits,
        long totalBwPerTick,
        // Tab 2: CRAFTING
        int allocatedHcCores,
        int totalHcCores,
        int allocatedMcCores,
        int totalMcCores,
        long activePlanRamMb,
        long pinnedPlanRamMb,
        long loadedKernelRamMb,
        long totalRamMb,
        int gpuBatchMultiplier,
        long effectiveGcuPerSec,
        int pinnedPlanCount,
        List<TerminalJobEntry> activeJobs,
        // Tab 3: NETWORK INFO
        int totalPortsUsed,
        int totalPortsProvided,
        int rackCount,
        int rackLinkPorts,
        int serverPorts,
        int gateCount,
        int terminalCount,
        int apCount,
        int extractorCount,
        long feDemand,
        long netFeDelta,
        long upsStoredFe,
        long upsCapacityFe,
        boolean upsDischarging,
        long autonomyTicks,
        List<TerminalRackHealthEntry> rackHealth,
        List<TerminalSubnetEntry> subnets
) implements CustomPacketPayload {
    public static final int MAX_STOCK_ENTRIES = 512;

    public static final CustomPacketPayload.Type<TerminalSnapshotPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "terminal_snapshot"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TerminalSnapshotPayload> STREAM_CODEC =
            StreamCodec.of(TerminalSnapshotPayload::encode, TerminalSnapshotPayload::decode);

    public record TerminalStockEntry(
            long resourceKey,
            byte resourceKind,
            long amount,
            Optional<ItemStackTemplate> itemTemplate,
            Identifier registryId,
            String displayName
    ) {
        public static void encode(RegistryFriendlyByteBuf buf, TerminalStockEntry e) {
            ByteBufCodecs.VAR_LONG.encode(buf, e.resourceKey);
            ByteBufCodecs.BYTE.encode(buf, e.resourceKind);
            ByteBufCodecs.VAR_LONG.encode(buf, e.amount);
            buf.writeBoolean(e.itemTemplate.isPresent());
            e.itemTemplate.ifPresent(t -> ItemStackTemplate.STREAM_CODEC.encode(buf, t));
            Identifier.STREAM_CODEC.encode(buf, e.registryId);
            ByteBufCodecs.STRING_UTF8.encode(buf, e.displayName);
        }

        public static TerminalStockEntry decode(RegistryFriendlyByteBuf buf) {
            long key = ByteBufCodecs.VAR_LONG.decode(buf);
            byte kind = ByteBufCodecs.BYTE.decode(buf);
            long amount = ByteBufCodecs.VAR_LONG.decode(buf);
            Optional<ItemStackTemplate> tmpl = buf.readBoolean()
                    ? Optional.of(ItemStackTemplate.STREAM_CODEC.decode(buf))
                    : Optional.empty();
            Identifier regId = Identifier.STREAM_CODEC.decode(buf);
            String name = ByteBufCodecs.STRING_UTF8.decode(buf);
            return new TerminalStockEntry(key, kind, amount, tmpl, regId, name);
        }
    }

    public record TerminalJobEntry(
            long jobId,
            String targetName,
            long completedAmount,
            long totalAmount,
            byte jobStatus
    ) {
        public static void encode(RegistryFriendlyByteBuf buf, TerminalJobEntry e) {
            ByteBufCodecs.VAR_LONG.encode(buf, e.jobId);
            ByteBufCodecs.STRING_UTF8.encode(buf, e.targetName);
            ByteBufCodecs.VAR_LONG.encode(buf, e.completedAmount);
            ByteBufCodecs.VAR_LONG.encode(buf, e.totalAmount);
            ByteBufCodecs.BYTE.encode(buf, e.jobStatus);
        }

        public static TerminalJobEntry decode(RegistryFriendlyByteBuf buf) {
            return new TerminalJobEntry(
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    ByteBufCodecs.BYTE.decode(buf)
            );
        }
    }

    public record TerminalRackHealthEntry(
            long rackId,
            BlockPos pos,
            boolean anchorHost,
            int usedU,
            int currentHeatHu,
            int coolingCapHu,
            int efficiencyPercent,
            byte coolingMode
    ) {
        public static void encode(RegistryFriendlyByteBuf buf, TerminalRackHealthEntry e) {
            ByteBufCodecs.VAR_LONG.encode(buf, e.rackId);
            BlockPos.STREAM_CODEC.encode(buf, e.pos);
            buf.writeBoolean(e.anchorHost);
            ByteBufCodecs.VAR_INT.encode(buf, e.usedU);
            ByteBufCodecs.VAR_INT.encode(buf, e.currentHeatHu);
            ByteBufCodecs.VAR_INT.encode(buf, e.coolingCapHu);
            ByteBufCodecs.VAR_INT.encode(buf, e.efficiencyPercent);
            ByteBufCodecs.BYTE.encode(buf, e.coolingMode);
        }

        public static TerminalRackHealthEntry decode(RegistryFriendlyByteBuf buf) {
            return new TerminalRackHealthEntry(
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    BlockPos.STREAM_CODEC.decode(buf),
                    buf.readBoolean(),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.BYTE.decode(buf)
            );
        }
    }

    public record TerminalSubnetEntry(
            long gateId,
            long subNetworkId,
            boolean feBridge,
            long lastTransferredSubUnits
    ) {
        public static void encode(RegistryFriendlyByteBuf buf, TerminalSubnetEntry e) {
            ByteBufCodecs.VAR_LONG.encode(buf, e.gateId);
            ByteBufCodecs.VAR_LONG.encode(buf, e.subNetworkId);
            buf.writeBoolean(e.feBridge);
            ByteBufCodecs.VAR_LONG.encode(buf, e.lastTransferredSubUnits);
        }

        public static TerminalSubnetEntry decode(RegistryFriendlyByteBuf buf) {
            return new TerminalSubnetEntry(
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    buf.readBoolean(),
                    ByteBufCodecs.VAR_LONG.decode(buf)
            );
        }
    }

    public TerminalSnapshotPayload {
        stockEntries = List.copyOf(stockEntries);
        activeJobs = List.copyOf(activeJobs);
        rackHealth = List.copyOf(rackHealth);
        subnets = List.copyOf(subnets);
    }

    private static void encode(RegistryFriendlyByteBuf buf, TerminalSnapshotPayload p) {
        buf.writeByte(p.accessMode);
        ByteBufCodecs.VAR_LONG.encode(buf, p.networkId);
        buf.writeBoolean(p.online);
        buf.writeBoolean(p.powered);
        buf.writeBoolean(p.hasPortDeficit);
        ByteBufCodecs.VAR_INT.encode(buf, p.apDistanceChunks);
        ByteBufCodecs.VAR_INT.encode(buf, p.apRangeChunks);

        ByteBufCodecs.VAR_INT.encode(buf, p.stockEntries.size());
        for (TerminalStockEntry e : p.stockEntries) {
            TerminalStockEntry.encode(buf, e);
        }
        ByteBufCodecs.VAR_LONG.encode(buf, p.itemUsed);
        ByteBufCodecs.VAR_LONG.encode(buf, p.itemCapacity);
        ByteBufCodecs.VAR_LONG.encode(buf, p.fluidUsed);
        ByteBufCodecs.VAR_LONG.encode(buf, p.fluidCapacity);
        ByteBufCodecs.VAR_INT.encode(buf, p.mountedDriveCount);
        ByteBufCodecs.VAR_LONG.encode(buf, p.usedBwSubUnits);
        ByteBufCodecs.VAR_LONG.encode(buf, p.totalBwPerTick);

        ByteBufCodecs.VAR_INT.encode(buf, p.allocatedHcCores);
        ByteBufCodecs.VAR_INT.encode(buf, p.totalHcCores);
        ByteBufCodecs.VAR_INT.encode(buf, p.allocatedMcCores);
        ByteBufCodecs.VAR_INT.encode(buf, p.totalMcCores);
        ByteBufCodecs.VAR_LONG.encode(buf, p.activePlanRamMb);
        ByteBufCodecs.VAR_LONG.encode(buf, p.pinnedPlanRamMb);
        ByteBufCodecs.VAR_LONG.encode(buf, p.loadedKernelRamMb);
        ByteBufCodecs.VAR_LONG.encode(buf, p.totalRamMb);
        ByteBufCodecs.VAR_INT.encode(buf, p.gpuBatchMultiplier);
        ByteBufCodecs.VAR_LONG.encode(buf, p.effectiveGcuPerSec);
        ByteBufCodecs.VAR_INT.encode(buf, p.pinnedPlanCount);
        ByteBufCodecs.VAR_INT.encode(buf, p.activeJobs.size());
        for (TerminalJobEntry j : p.activeJobs) {
            TerminalJobEntry.encode(buf, j);
        }

        ByteBufCodecs.VAR_INT.encode(buf, p.totalPortsUsed);
        ByteBufCodecs.VAR_INT.encode(buf, p.totalPortsProvided);
        ByteBufCodecs.VAR_INT.encode(buf, p.rackCount);
        ByteBufCodecs.VAR_INT.encode(buf, p.rackLinkPorts);
        ByteBufCodecs.VAR_INT.encode(buf, p.serverPorts);
        ByteBufCodecs.VAR_INT.encode(buf, p.gateCount);
        ByteBufCodecs.VAR_INT.encode(buf, p.terminalCount);
        ByteBufCodecs.VAR_INT.encode(buf, p.apCount);
        ByteBufCodecs.VAR_INT.encode(buf, p.extractorCount);
        ByteBufCodecs.VAR_LONG.encode(buf, p.feDemand);
        ByteBufCodecs.VAR_LONG.encode(buf, p.netFeDelta);
        ByteBufCodecs.VAR_LONG.encode(buf, p.upsStoredFe);
        ByteBufCodecs.VAR_LONG.encode(buf, p.upsCapacityFe);
        buf.writeBoolean(p.upsDischarging);
        ByteBufCodecs.VAR_LONG.encode(buf, p.autonomyTicks);

        ByteBufCodecs.VAR_INT.encode(buf, p.rackHealth.size());
        for (TerminalRackHealthEntry r : p.rackHealth) {
            TerminalRackHealthEntry.encode(buf, r);
        }
        ByteBufCodecs.VAR_INT.encode(buf, p.subnets.size());
        for (TerminalSubnetEntry s : p.subnets) {
            TerminalSubnetEntry.encode(buf, s);
        }
    }

    private static TerminalSnapshotPayload decode(RegistryFriendlyByteBuf buf) {
        byte accessMode = buf.readByte();
        long networkId = ByteBufCodecs.VAR_LONG.decode(buf);
        boolean online = buf.readBoolean();
        boolean powered = buf.readBoolean();
        boolean hasPortDeficit = buf.readBoolean();
        int apDist = ByteBufCodecs.VAR_INT.decode(buf);
        int apRange = ByteBufCodecs.VAR_INT.decode(buf);

        int stockCount = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, MAX_STOCK_ENTRIES);
        List<TerminalStockEntry> stock = new ArrayList<>(stockCount);
        for (int i = 0; i < stockCount; i++) {
            stock.add(TerminalStockEntry.decode(buf));
        }
        long itemUsed = ByteBufCodecs.VAR_LONG.decode(buf);
        long itemCap = ByteBufCodecs.VAR_LONG.decode(buf);
        long fluidUsed = ByteBufCodecs.VAR_LONG.decode(buf);
        long fluidCap = ByteBufCodecs.VAR_LONG.decode(buf);
        int driveCount = ByteBufCodecs.VAR_INT.decode(buf);
        long usedBw = ByteBufCodecs.VAR_LONG.decode(buf);
        long totalBw = ByteBufCodecs.VAR_LONG.decode(buf);

        int allocHc = ByteBufCodecs.VAR_INT.decode(buf);
        int totalHc = ByteBufCodecs.VAR_INT.decode(buf);
        int allocMc = ByteBufCodecs.VAR_INT.decode(buf);
        int totalMc = ByteBufCodecs.VAR_INT.decode(buf);
        long activeRam = ByteBufCodecs.VAR_LONG.decode(buf);
        long pinnedRam = ByteBufCodecs.VAR_LONG.decode(buf);
        long kernelRam = ByteBufCodecs.VAR_LONG.decode(buf);
        long totalRam = ByteBufCodecs.VAR_LONG.decode(buf);
        int gpuBatch = ByteBufCodecs.VAR_INT.decode(buf);
        long effGcu = ByteBufCodecs.VAR_LONG.decode(buf);
        int pinnedPlans = ByteBufCodecs.VAR_INT.decode(buf);
        int jobCount = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, 128);
        List<TerminalJobEntry> jobs = new ArrayList<>(jobCount);
        for (int i = 0; i < jobCount; i++) {
            jobs.add(TerminalJobEntry.decode(buf));
        }

        int portsUsed = ByteBufCodecs.VAR_INT.decode(buf);
        int portsProvided = ByteBufCodecs.VAR_INT.decode(buf);
        int rackCount = ByteBufCodecs.VAR_INT.decode(buf);
        int rackLinkPorts = ByteBufCodecs.VAR_INT.decode(buf);
        int serverPorts = ByteBufCodecs.VAR_INT.decode(buf);
        int gateCount = ByteBufCodecs.VAR_INT.decode(buf);
        int terminalCount = ByteBufCodecs.VAR_INT.decode(buf);
        int apCount = ByteBufCodecs.VAR_INT.decode(buf);
        int extractorCount = ByteBufCodecs.VAR_INT.decode(buf);
        long feDemand = ByteBufCodecs.VAR_LONG.decode(buf);
        long netFeDelta = ByteBufCodecs.VAR_LONG.decode(buf);
        long upsStored = ByteBufCodecs.VAR_LONG.decode(buf);
        long upsCap = ByteBufCodecs.VAR_LONG.decode(buf);
        boolean upsDischarging = buf.readBoolean();
        long autonomyTicks = ByteBufCodecs.VAR_LONG.decode(buf);

        int rackHealthCount = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, 256);
        List<TerminalRackHealthEntry> rackHealth = new ArrayList<>(rackHealthCount);
        for (int i = 0; i < rackHealthCount; i++) {
            rackHealth.add(TerminalRackHealthEntry.decode(buf));
        }
        int subnetCount = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, 128);
        List<TerminalSubnetEntry> subnets = new ArrayList<>(subnetCount);
        for (int i = 0; i < subnetCount; i++) {
            subnets.add(TerminalSubnetEntry.decode(buf));
        }

        return new TerminalSnapshotPayload(
                accessMode, networkId, online, powered, hasPortDeficit, apDist, apRange,
                stock, itemUsed, itemCap, fluidUsed, fluidCap, driveCount, usedBw, totalBw,
                allocHc, totalHc, allocMc, totalMc, activeRam, pinnedRam, kernelRam, totalRam,
                gpuBatch, effGcu, pinnedPlans, jobs,
                portsUsed, portsProvided, rackCount, rackLinkPorts, serverPorts,
                gateCount, terminalCount, apCount, extractorCount,
                feDemand, netFeDelta, upsStored, upsCap, upsDischarging, autonomyTicks,
                rackHealth, subnets
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

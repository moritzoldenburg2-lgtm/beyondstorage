package de.mts.beyondstorage.neoforge.network;

import net.minecraft.network.FriendlyByteBuf;

/**
 * Compact, stack-free UI telemetry entry describing a single installed module inside a 16U rack.
 */
public record RackModuleUiEntry(
        int baseU,
        int heightU,
        byte moduleKind,
        byte frontVariant,
        byte statusColor,
        String typeTag,
        String displayName,
        String shortMetric,
        int fePerTick,
        int currentHeatHu,
        int maxHeatHu,
        int coolingCapacityHu,
        int portsProvided,
        int portsUsedOrConsumed,
        int bandwidthPerTick,
        int cores,
        int clockMhz,
        long ramMb,
        int gpuBatchFactor,
        long gpuGcuPerSec,
        int activeDriveBays,
        int maxDriveBays,
        int driveFillPercent,
        long driveUsedAmount,
        long driveTotalCapacity,
        long upsStoredFe,
        long upsCapacityFe,
        long upsIoPerTick,
        boolean creativePower
) {
    private static final int MAX_STRING_LEN = 128;

    public RackModuleUiEntry(
            int baseU,
            int heightU,
            byte moduleKind,
            byte frontVariant,
            byte statusColor,
            String typeTag,
            String displayName,
            String shortMetric,
            int fePerTick,
            int currentHeatHu,
            int maxHeatHu,
            int coolingCapacityHu,
            int portsProvided,
            int portsUsedOrConsumed,
            int bandwidthPerTick,
            int cores,
            int clockMhz,
            long ramMb,
            int gpuBatchFactor,
            long gpuGcuPerSec,
            int activeDriveBays,
            int maxDriveBays,
            int driveFillPercent,
            long driveUsedAmount,
            long driveTotalCapacity,
            long upsStoredFe,
            long upsCapacityFe,
            long upsIoPerTick
    ) {
        this(
                baseU, heightU, moduleKind, frontVariant, statusColor,
                typeTag, displayName, shortMetric, fePerTick, currentHeatHu,
                maxHeatHu, coolingCapacityHu, portsProvided, portsUsedOrConsumed,
                bandwidthPerTick, cores, clockMhz, ramMb, gpuBatchFactor,
                gpuGcuPerSec, activeDriveBays, maxDriveBays, driveFillPercent,
                driveUsedAmount, driveTotalCapacity, upsStoredFe, upsCapacityFe,
                upsIoPerTick, false
        );
    }

    public RackModuleUiEntry {
        typeTag = (typeTag == null) ? "" : typeTag;
        displayName = (displayName == null) ? "" : displayName;
        shortMetric = (shortMetric == null) ? "" : shortMetric;
    }

    public static void encode(FriendlyByteBuf buf, RackModuleUiEntry entry) {
        buf.writeByte(entry.baseU);
        buf.writeByte(entry.heightU);
        buf.writeByte(entry.moduleKind);
        buf.writeByte(entry.frontVariant);
        buf.writeByte(entry.statusColor);
        buf.writeUtf(entry.typeTag, MAX_STRING_LEN);
        buf.writeUtf(entry.displayName, MAX_STRING_LEN);
        buf.writeUtf(entry.shortMetric, MAX_STRING_LEN);
        buf.writeVarInt(entry.fePerTick);
        buf.writeVarInt(entry.currentHeatHu);
        buf.writeVarInt(entry.maxHeatHu);
        buf.writeVarInt(entry.coolingCapacityHu);
        buf.writeVarInt(entry.portsProvided);
        buf.writeVarInt(entry.portsUsedOrConsumed);
        buf.writeVarInt(entry.bandwidthPerTick);
        buf.writeVarInt(entry.cores);
        buf.writeVarInt(entry.clockMhz);
        buf.writeVarLong(entry.ramMb);
        buf.writeVarInt(entry.gpuBatchFactor);
        buf.writeVarLong(entry.gpuGcuPerSec);
        buf.writeVarInt(entry.activeDriveBays);
        buf.writeVarInt(entry.maxDriveBays);
        buf.writeByte(entry.driveFillPercent);
        buf.writeVarLong(entry.driveUsedAmount);
        buf.writeVarLong(entry.driveTotalCapacity);
        buf.writeVarLong(entry.upsStoredFe);
        buf.writeVarLong(entry.upsCapacityFe);
        buf.writeVarLong(entry.upsIoPerTick);
        buf.writeBoolean(entry.creativePower);
    }

    public static RackModuleUiEntry decode(FriendlyByteBuf buf) {
        return new RackModuleUiEntry(
                buf.readByte(),
                buf.readByte(),
                buf.readByte(),
                buf.readByte(),
                buf.readByte(),
                buf.readUtf(MAX_STRING_LEN),
                buf.readUtf(MAX_STRING_LEN),
                buf.readUtf(MAX_STRING_LEN),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarLong(),
                buf.readVarInt(),
                buf.readVarLong(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readUnsignedByte(),
                buf.readVarLong(),
                buf.readVarLong(),
                buf.readVarLong(),
                buf.readVarLong(),
                buf.readVarLong(),
                buf.readBoolean()
        );
    }
}

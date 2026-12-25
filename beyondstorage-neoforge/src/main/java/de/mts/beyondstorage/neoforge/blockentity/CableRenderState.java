package de.mts.beyondstorage.neoforge.blockentity;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.mts.beyondstorage.neoforge.block.CablePartRaycast;
import de.mts.beyondstorage.neoforge.block.CableStatus;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.model.data.ModelProperty;

/**
 * Compact immutable visual snapshot passed via {@link ModelProperty} to the dynamic
 * {@code network_cable} chunk model (cable load status + up to 6 attached {@code machine_gate}
 * buses with 2-bit mode and 2-bit status codes packed per direction).
 */
public record CableRenderState(
        byte cableStatus,
        int attachedMask,
        int packedBusModes,
        int packedBusStatuses
) {
    public static final ModelProperty<CableRenderState> PROPERTY = new ModelProperty<>();

    public static final CableRenderState DEFAULT = new CableRenderState(CableStatus.OFFLINE, 0, 0, 0);

    public static final Codec<CableRenderState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BYTE.optionalFieldOf("cable_status", CableStatus.OFFLINE).forGetter(CableRenderState::cableStatus),
            Codec.INT.optionalFieldOf("attached_mask", 0).forGetter(CableRenderState::attachedMask),
            Codec.INT.optionalFieldOf("bus_modes", 0).forGetter(CableRenderState::packedBusModes),
            Codec.INT.optionalFieldOf("bus_statuses", 0).forGetter(CableRenderState::packedBusStatuses)
    ).apply(instance, CableRenderState::new));

    public CableRenderState {
        attachedMask &= 0x3F;
        packedBusModes &= 0x0FFF;
        packedBusStatuses &= 0x0FFF;
    }

    public boolean hasAttachment(Direction side) {
        return (this.attachedMask & CablePartRaycast.bit(side)) != 0;
    }

    public int busMode(Direction side) {
        return (this.packedBusModes >>> (side.get3DDataValue() * 2)) & 0x3;
    }

    public int busStatus(Direction side) {
        return (this.packedBusStatuses >>> (side.get3DDataValue() * 2)) & 0x3;
    }

    public static int pack2Bit(int packed, Direction side, int value2Bit) {
        int shift = side.get3DDataValue() * 2;
        return (packed & ~(0x3 << shift)) | ((value2Bit & 0x3) << shift);
    }
}

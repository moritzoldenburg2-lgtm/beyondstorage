package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.component.GateConfigComponent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * S2C pull-delta telemetry snapshot sent only while {@code MachineGateMenu} is open.
 */
public record MachineGateTelemetryPayload(
        BlockPos pos,
        byte sideIndex,
        long networkId,
        long gateId,
        byte mode,
        byte filterMode,
        int priority,
        List<Optional<Identifier>> filterSlots,
        byte gateStatus,
        String targetBlockName,
        String targetFaceName,
        boolean feBridgeEnabled,
        long maxFeBridgePerTick,
        long linkedSubnetId,
        boolean routerPresent
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<MachineGateTelemetryPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "machine_gate_telemetry"));

    private static final StreamCodec<io.netty.buffer.ByteBuf, List<Optional<Identifier>>> FILTERS_CODEC =
            ByteBufCodecs.optional(Identifier.STREAM_CODEC).apply(ByteBufCodecs.list(GateConfigComponent.MAX_FILTERS));

    public static final StreamCodec<RegistryFriendlyByteBuf, MachineGateTelemetryPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public MachineGateTelemetryPayload decode(RegistryFriendlyByteBuf buf) {
            BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
            byte sideIndex = ByteBufCodecs.BYTE.decode(buf);
            long networkId = ByteBufCodecs.VAR_LONG.decode(buf);
            long gateId = ByteBufCodecs.VAR_LONG.decode(buf);
            byte mode = ByteBufCodecs.BYTE.decode(buf);
            byte filterMode = ByteBufCodecs.BYTE.decode(buf);
            int priority = ByteBufCodecs.VAR_INT.decode(buf);
            List<Optional<Identifier>> filters = FILTERS_CODEC.decode(buf);
            byte status = ByteBufCodecs.BYTE.decode(buf);
            String targetBlock = ByteBufCodecs.STRING_UTF8.decode(buf);
            String targetFace = ByteBufCodecs.STRING_UTF8.decode(buf);
            boolean feBridge = ByteBufCodecs.BOOL.decode(buf);
            long maxFe = ByteBufCodecs.VAR_LONG.decode(buf);
            long subnetId = ByteBufCodecs.VAR_LONG.decode(buf);
            boolean routerPresent = ByteBufCodecs.BOOL.decode(buf);
            return new MachineGateTelemetryPayload(
                    pos, sideIndex, networkId, gateId, mode, filterMode, priority, filters, status,
                    targetBlock, targetFace, feBridge, maxFe, subnetId, routerPresent
            );
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, MachineGateTelemetryPayload p) {
            BlockPos.STREAM_CODEC.encode(buf, p.pos);
            ByteBufCodecs.BYTE.encode(buf, p.sideIndex);
            ByteBufCodecs.VAR_LONG.encode(buf, p.networkId);
            ByteBufCodecs.VAR_LONG.encode(buf, p.gateId);
            ByteBufCodecs.BYTE.encode(buf, p.mode);
            ByteBufCodecs.BYTE.encode(buf, p.filterMode);
            ByteBufCodecs.VAR_INT.encode(buf, p.priority);
            FILTERS_CODEC.encode(buf, p.filterSlots);
            ByteBufCodecs.BYTE.encode(buf, p.gateStatus);
            ByteBufCodecs.STRING_UTF8.encode(buf, p.targetBlockName);
            ByteBufCodecs.STRING_UTF8.encode(buf, p.targetFaceName);
            ByteBufCodecs.BOOL.encode(buf, p.feBridgeEnabled);
            ByteBufCodecs.VAR_LONG.encode(buf, p.maxFeBridgePerTick);
            ByteBufCodecs.VAR_LONG.encode(buf, p.linkedSubnetId);
            ByteBufCodecs.BOOL.encode(buf, p.routerPresent);
        }
    };

    public MachineGateTelemetryPayload {
        List<Optional<Identifier>> copy = new ArrayList<>(GateConfigComponent.MAX_FILTERS);
        for (int i = 0; i < GateConfigComponent.MAX_FILTERS; i++) {
            copy.add(i < filterSlots.size() ? filterSlots.get(i) : Optional.empty());
        }
        filterSlots = List.copyOf(copy);
        filterMode = (filterMode == GateConfigComponent.FILTER_MODE_BLACKLIST)
                ? GateConfigComponent.FILTER_MODE_BLACKLIST
                : GateConfigComponent.FILTER_MODE_WHITELIST;
        targetBlockName = (targetBlockName == null) ? "—" : targetBlockName;
        targetFaceName = (targetFaceName == null) ? "NORTH" : targetFaceName;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

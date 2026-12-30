package de.mts.beyondstorage.neoforge.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Immutable selection state persisted on {@code network_patch_tool} items while patching
 * one physical device port to another.
 */
public record PatchToolSelectionComponent(
        long pendingDeviceNodeId,
        int pendingPortIndex,
        String pendingDeviceLabel,
        String pendingPortLabel,
        long pendingBlockPosLong,
        String pendingDimensionId
) {
    public static final PatchToolSelectionComponent EMPTY =
            new PatchToolSelectionComponent(0L, -1, "", "", 0L, "");

    public static final Codec<PatchToolSelectionComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.optionalFieldOf("pending_device_node_id", 0L)
                    .forGetter(PatchToolSelectionComponent::pendingDeviceNodeId),
            Codec.INT.optionalFieldOf("pending_port_index", -1)
                    .forGetter(PatchToolSelectionComponent::pendingPortIndex),
            Codec.STRING.optionalFieldOf("pending_device_label", "")
                    .forGetter(PatchToolSelectionComponent::pendingDeviceLabel),
            Codec.STRING.optionalFieldOf("pending_port_label", "")
                    .forGetter(PatchToolSelectionComponent::pendingPortLabel),
            Codec.LONG.optionalFieldOf("pending_block_pos_long", 0L)
                    .forGetter(PatchToolSelectionComponent::pendingBlockPosLong),
            Codec.STRING.optionalFieldOf("pending_dimension_id", "")
                    .forGetter(PatchToolSelectionComponent::pendingDimensionId)
    ).apply(instance, PatchToolSelectionComponent::new));

    public static final StreamCodec<ByteBuf, PatchToolSelectionComponent> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public PatchToolSelectionComponent decode(ByteBuf buf) {
            long deviceNodeId = ByteBufCodecs.VAR_LONG.decode(buf);
            int portIndex = ByteBufCodecs.VAR_INT.decode(buf);
            String deviceLabel = ByteBufCodecs.STRING_UTF8.decode(buf);
            String portLabel = ByteBufCodecs.STRING_UTF8.decode(buf);
            long blockPosLong = ByteBufCodecs.VAR_LONG.decode(buf);
            String dimensionId = ByteBufCodecs.STRING_UTF8.decode(buf);
            return new PatchToolSelectionComponent(
                    deviceNodeId, portIndex, deviceLabel, portLabel, blockPosLong, dimensionId
            );
        }

        @Override
        public void encode(ByteBuf buf, PatchToolSelectionComponent value) {
            ByteBufCodecs.VAR_LONG.encode(buf, value.pendingDeviceNodeId);
            ByteBufCodecs.VAR_INT.encode(buf, value.pendingPortIndex);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.pendingDeviceLabel);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.pendingPortLabel);
            ByteBufCodecs.VAR_LONG.encode(buf, value.pendingBlockPosLong);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.pendingDimensionId);
        }
    };

    public PatchToolSelectionComponent {
        pendingDeviceLabel = (pendingDeviceLabel == null) ? "" : pendingDeviceLabel;
        pendingPortLabel = (pendingPortLabel == null) ? "" : pendingPortLabel;
        pendingDimensionId = (pendingDimensionId == null) ? "" : pendingDimensionId;
    }

    public boolean hasSelection() {
        return this.pendingDeviceNodeId > 0L && this.pendingPortIndex >= 0;
    }

    public boolean isEmpty() {
        return !hasSelection();
    }

    public BlockPos blockPos() {
        return BlockPos.of(this.pendingBlockPosLong);
    }
}

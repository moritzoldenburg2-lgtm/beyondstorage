package de.mts.beyondstorage.neoforge.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.mts.beyondstorage.core.network.ExtractorNode;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Objects;

/**
 * Installed extractor cores for {@code condensate_extractor} (max 4 slots; no {@code networkId} or batch timer).
 */
public record ExtractorCoresComponent(
        List<ExtractorCoreSlotData> slots
) {
    public static final int MAX_SLOTS = ExtractorNode.SLOT_COUNT;
    public static final ExtractorCoresComponent EMPTY = new ExtractorCoresComponent(List.of());

    public static final Codec<ExtractorCoresComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ExtractorCoreSlotData.CODEC.listOf(0, MAX_SLOTS).optionalFieldOf("slots", List.of()).forGetter(ExtractorCoresComponent::slots)
    ).apply(instance, ExtractorCoresComponent::new));

    public static final StreamCodec<ByteBuf, ExtractorCoresComponent> STREAM_CODEC = StreamCodec.composite(
            ExtractorCoreSlotData.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_SLOTS)), ExtractorCoresComponent::slots,
            ExtractorCoresComponent::new
    );

    public ExtractorCoresComponent {
        slots = List.copyOf(slots);
        if (slots.size() > MAX_SLOTS) {
            throw new IllegalArgumentException("Extractor cannot have more than " + MAX_SLOTS + " core slots");
        }
    }

    public record ExtractorCoreSlotData(
            int slotIndex,
            Identifier coreItemId,
            Identifier targetFluidId
    ) {
        public static final Codec<ExtractorCoreSlotData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.intRange(0, MAX_SLOTS - 1).fieldOf("slot_index").forGetter(ExtractorCoreSlotData::slotIndex),
                Identifier.CODEC.fieldOf("core_item_id").forGetter(ExtractorCoreSlotData::coreItemId),
                Identifier.CODEC.fieldOf("target_fluid_id").forGetter(ExtractorCoreSlotData::targetFluidId)
        ).apply(instance, ExtractorCoreSlotData::new));

        public static final StreamCodec<ByteBuf, ExtractorCoreSlotData> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, ExtractorCoreSlotData::slotIndex,
                Identifier.STREAM_CODEC, ExtractorCoreSlotData::coreItemId,
                Identifier.STREAM_CODEC, ExtractorCoreSlotData::targetFluidId,
                ExtractorCoreSlotData::new
        );

        public ExtractorCoreSlotData {
            if (slotIndex < 0 || slotIndex >= MAX_SLOTS) {
                throw new IllegalArgumentException("slotIndex must be in 0.." + (MAX_SLOTS - 1) + ": " + slotIndex);
            }
            Objects.requireNonNull(coreItemId, "coreItemId");
            Objects.requireNonNull(targetFluidId, "targetFluidId");
        }
    }
}

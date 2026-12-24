package de.mts.beyondstorage.neoforge.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

import java.util.Objects;
import java.util.Optional;

/**
 * Installed transceiver item ID for {@code access_point} blocks/items.
 */
public record ApTransceiverComponent(
        Optional<Identifier> transceiverItemId
) {
    public static final ApTransceiverComponent EMPTY = new ApTransceiverComponent(Optional.empty());

    public static final Codec<ApTransceiverComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Identifier.CODEC.optionalFieldOf("transceiver_item_id").forGetter(ApTransceiverComponent::transceiverItemId)
    ).apply(instance, ApTransceiverComponent::new));

    public static final StreamCodec<ByteBuf, ApTransceiverComponent> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(Identifier.STREAM_CODEC), ApTransceiverComponent::transceiverItemId,
            ApTransceiverComponent::new
    );

    public ApTransceiverComponent {
        Objects.requireNonNull(transceiverItemId, "transceiverItemId");
    }
}

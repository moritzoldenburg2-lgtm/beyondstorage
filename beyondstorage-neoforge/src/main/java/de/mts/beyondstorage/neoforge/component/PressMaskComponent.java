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
 * Installed die mask item ID for {@code wafer_press} blocks/items.
 */
public record PressMaskComponent(
        Optional<Identifier> maskItemId
) {
    public static final PressMaskComponent EMPTY = new PressMaskComponent(Optional.empty());

    public static final Codec<PressMaskComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Identifier.CODEC.optionalFieldOf("mask_item_id").forGetter(PressMaskComponent::maskItemId)
    ).apply(instance, PressMaskComponent::new));

    public static final StreamCodec<ByteBuf, PressMaskComponent> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(Identifier.STREAM_CODEC), PressMaskComponent::maskItemId,
            PressMaskComponent::new
    );

    public PressMaskComponent {
        Objects.requireNonNull(maskItemId, "maskItemId");
    }
}

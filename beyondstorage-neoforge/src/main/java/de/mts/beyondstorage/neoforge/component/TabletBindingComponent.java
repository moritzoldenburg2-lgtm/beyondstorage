package de.mts.beyondstorage.neoforge.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Network binding metadata stored on {@code network_tablet} items.
 */
public record TabletBindingComponent(
        long networkId,
        Identifier dimensionId
) {
    public static final Codec<TabletBindingComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.fieldOf("network_id").forGetter(TabletBindingComponent::networkId),
            Identifier.CODEC.fieldOf("dimension_id").forGetter(TabletBindingComponent::dimensionId)
    ).apply(instance, TabletBindingComponent::new));

    public static final StreamCodec<ByteBuf, TabletBindingComponent> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, TabletBindingComponent::networkId,
            Identifier.STREAM_CODEC, TabletBindingComponent::dimensionId,
            TabletBindingComponent::new
    );

    public TabletBindingComponent {
        Objects.requireNonNull(dimensionId, "dimensionId");
    }
}

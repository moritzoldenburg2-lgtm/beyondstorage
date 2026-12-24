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
 * Simple single-fluid tank state component for machines such as {@code wafer_press}.
 */
public record FluidTankComponent(
        Optional<Identifier> fluidId,
        int amountMb
) {
    public static final FluidTankComponent EMPTY = new FluidTankComponent(Optional.empty(), 0);

    public static final Codec<FluidTankComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Identifier.CODEC.optionalFieldOf("fluid_id").forGetter(FluidTankComponent::fluidId),
            Codec.intRange(0, Integer.MAX_VALUE).fieldOf("amount_mb").forGetter(FluidTankComponent::amountMb)
    ).apply(instance, FluidTankComponent::new));

    public static final StreamCodec<ByteBuf, FluidTankComponent> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(Identifier.STREAM_CODEC), FluidTankComponent::fluidId,
            ByteBufCodecs.VAR_INT, FluidTankComponent::amountMb,
            FluidTankComponent::new
    );

    public FluidTankComponent {
        Objects.requireNonNull(fluidId, "fluidId");
        if (amountMb < 0) {
            throw new IllegalArgumentException("amountMb must be >= 0: " + amountMb);
        }
    }
}

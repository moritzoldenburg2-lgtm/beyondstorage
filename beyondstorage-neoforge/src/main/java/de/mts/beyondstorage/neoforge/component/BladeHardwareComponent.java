package de.mts.beyondstorage.neoforge.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * Flat hardware definition for a blade node ({@code blade_node_e5} / {@code blade_node_m5}).
 * Strictly contains only CPU and RAM identifiers (no drives, no PCIe slots, no nested boards/blades).
 */
public record BladeHardwareComponent(
        List<Identifier> cpuIds,
        List<Identifier> ramIds
) {
    public static final BladeHardwareComponent EMPTY = new BladeHardwareComponent(List.of(), List.of());

    public static final Codec<BladeHardwareComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Identifier.CODEC.listOf().optionalFieldOf("cpu_ids", List.of()).forGetter(BladeHardwareComponent::cpuIds),
            Identifier.CODEC.listOf().optionalFieldOf("ram_ids", List.of()).forGetter(BladeHardwareComponent::ramIds)
    ).apply(instance, BladeHardwareComponent::new));

    public static final StreamCodec<ByteBuf, BladeHardwareComponent> STREAM_CODEC = StreamCodec.composite(
            Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()), BladeHardwareComponent::cpuIds,
            Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()), BladeHardwareComponent::ramIds,
            BladeHardwareComponent::new
    );

    public BladeHardwareComponent {
        cpuIds = List.copyOf(cpuIds);
        ramIds = List.copyOf(ramIds);
    }
}

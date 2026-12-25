package de.mts.beyondstorage.neoforge.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * Persistent configuration for {@code machine_gate} items/blocks (no {@code networkId}).
 */
public record GateConfigComponent(
        byte mode,
        int priority,
        List<Identifier> filterIds,
        byte filterMode,
        List<ManualProcessingPattern> processingPatterns
) {
    public static final int MIN_PRIORITY = -99;
    public static final int MAX_PRIORITY = 99;
    public static final int MAX_FILTERS = 9;
    public static final int MAX_PROCESSING_PATTERNS = 16;
    public static final byte FILTER_MODE_WHITELIST = 0;
    public static final byte FILTER_MODE_BLACKLIST = 1;

    public static final GateConfigComponent DEFAULT =
            new GateConfigComponent((byte) 0, 0, List.of(), FILTER_MODE_WHITELIST, List.of());

    public static final Codec<GateConfigComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BYTE.fieldOf("mode").forGetter(GateConfigComponent::mode),
            Codec.intRange(MIN_PRIORITY, MAX_PRIORITY).fieldOf("priority").forGetter(GateConfigComponent::priority),
            Identifier.CODEC.listOf(0, MAX_FILTERS).optionalFieldOf("filter_ids", List.of()).forGetter(GateConfigComponent::filterIds),
            Codec.BYTE.optionalFieldOf("filter_mode", FILTER_MODE_WHITELIST).forGetter(GateConfigComponent::filterMode),
            ManualProcessingPattern.CODEC.listOf(0, MAX_PROCESSING_PATTERNS)
                    .optionalFieldOf("processing_patterns", List.of())
                    .forGetter(GateConfigComponent::processingPatterns)
    ).apply(instance, GateConfigComponent::new));

    public static final StreamCodec<ByteBuf, GateConfigComponent> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BYTE, GateConfigComponent::mode,
            ByteBufCodecs.VAR_INT, GateConfigComponent::priority,
            Identifier.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_FILTERS)), GateConfigComponent::filterIds,
            ByteBufCodecs.BYTE, GateConfigComponent::filterMode,
            ManualProcessingPattern.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_PROCESSING_PATTERNS)), GateConfigComponent::processingPatterns,
            GateConfigComponent::new
    );

    public GateConfigComponent(byte mode, int priority, List<Identifier> filterIds) {
        this(mode, priority, filterIds, FILTER_MODE_WHITELIST, List.of());
    }

    public GateConfigComponent(byte mode, int priority, List<Identifier> filterIds, byte filterMode) {
        this(mode, priority, filterIds, filterMode, List.of());
    }

    public GateConfigComponent {
        if (priority < MIN_PRIORITY || priority > MAX_PRIORITY) {
            throw new IllegalArgumentException(
                    "priority must be in [" + MIN_PRIORITY + ", " + MAX_PRIORITY + "]: " + priority
            );
        }
        filterIds = List.copyOf(filterIds);
        if (filterIds.size() > MAX_FILTERS) {
            throw new IllegalArgumentException("filterIds cannot exceed " + MAX_FILTERS + " entries");
        }
        filterMode = (filterMode == FILTER_MODE_BLACKLIST) ? FILTER_MODE_BLACKLIST : FILTER_MODE_WHITELIST;
        if (processingPatterns == null || processingPatterns.isEmpty()) {
            processingPatterns = List.of();
        } else if (processingPatterns.size() > MAX_PROCESSING_PATTERNS) {
            processingPatterns = List.copyOf(processingPatterns.subList(0, MAX_PROCESSING_PATTERNS));
        } else {
            processingPatterns = List.copyOf(processingPatterns);
        }
    }

    public GateConfigComponent withProcessingPatterns(List<ManualProcessingPattern> patterns) {
        List<ManualProcessingPattern> normalized = (patterns == null) ? List.of() : patterns;
        return new GateConfigComponent(this.mode, this.priority, this.filterIds, this.filterMode, normalized);
    }
}

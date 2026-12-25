package de.mts.beyondstorage.neoforge.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Objects;

/**
 * Manual processing recipe pattern stored on a {@code machine_gate} (via {@link GateConfigComponent})
 * for Phase 3.0A autocrafting dispatch to external machines.
 */
public record ManualProcessingPattern(
        Identifier patternId,
        List<PatternResourceEntry> inputs,
        PatternResourceEntry output,
        int baseStepTicks,
        long baseFeCost
) {
    public static final int MAX_INPUTS = 6;
    public static final int DEFAULT_STEP_TICKS = 40;

    public static final Codec<ManualProcessingPattern> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Identifier.CODEC.fieldOf("pattern_id").forGetter(ManualProcessingPattern::patternId),
            PatternResourceEntry.CODEC.listOf(0, MAX_INPUTS)
                    .optionalFieldOf("inputs", List.of())
                    .forGetter(ManualProcessingPattern::inputs),
            PatternResourceEntry.CODEC.fieldOf("output").forGetter(ManualProcessingPattern::output),
            Codec.INT.optionalFieldOf("base_step_ticks", DEFAULT_STEP_TICKS).forGetter(ManualProcessingPattern::baseStepTicks),
            Codec.LONG.optionalFieldOf("base_fe_cost", 0L).forGetter(ManualProcessingPattern::baseFeCost)
    ).apply(instance, ManualProcessingPattern::new));

    public static final StreamCodec<ByteBuf, ManualProcessingPattern> STREAM_CODEC = StreamCodec.composite(
            Identifier.STREAM_CODEC, ManualProcessingPattern::patternId,
            PatternResourceEntry.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_INPUTS)), ManualProcessingPattern::inputs,
            PatternResourceEntry.STREAM_CODEC, ManualProcessingPattern::output,
            ByteBufCodecs.VAR_INT, ManualProcessingPattern::baseStepTicks,
            ByteBufCodecs.VAR_LONG, ManualProcessingPattern::baseFeCost,
            ManualProcessingPattern::new
    );

    public ManualProcessingPattern {
        if (inputs == null || inputs.isEmpty()) {
            inputs = List.of();
        } else if (inputs.size() > MAX_INPUTS) {
            inputs = List.copyOf(inputs.subList(0, MAX_INPUTS));
        } else {
            inputs = List.copyOf(inputs);
        }
        baseStepTicks = Math.max(1, baseStepTicks);
        baseFeCost = Math.max(0L, baseFeCost);
    }

    /**
     * Returns {@code true} if this pattern has a non-null identifier, at least one positive input,
     * and a non-null positive output.
     */
    public boolean isValid() {
        if (this.patternId == null || this.output == null || this.output.amount() <= 0L) {
            return false;
        }
        if (this.inputs.isEmpty()) {
            return false;
        }
        for (PatternResourceEntry entry : this.inputs) {
            if (entry == null || entry.resourceId() == null || entry.amount() <= 0L) {
                return false;
            }
        }
        return true;
    }

    /**
     * Single typed resource ingredient or result inside a {@link ManualProcessingPattern}.
     */
    public record PatternResourceEntry(
            Identifier resourceId,
            byte resourceKind,
            long amount
    ) {
        public static final Codec<PatternResourceEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Identifier.CODEC.fieldOf("resource_id").forGetter(PatternResourceEntry::resourceId),
                Codec.BYTE.fieldOf("resource_kind").forGetter(PatternResourceEntry::resourceKind),
                Codec.LONG.fieldOf("amount").forGetter(PatternResourceEntry::amount)
        ).apply(instance, PatternResourceEntry::new));

        public static final StreamCodec<ByteBuf, PatternResourceEntry> STREAM_CODEC = StreamCodec.composite(
                Identifier.STREAM_CODEC, PatternResourceEntry::resourceId,
                ByteBufCodecs.BYTE, PatternResourceEntry::resourceKind,
                ByteBufCodecs.VAR_LONG, PatternResourceEntry::amount,
                PatternResourceEntry::new
        );

        public PatternResourceEntry {
            Objects.requireNonNull(resourceId, "resourceId");
            amount = Math.max(0L, amount);
        }
    }
}

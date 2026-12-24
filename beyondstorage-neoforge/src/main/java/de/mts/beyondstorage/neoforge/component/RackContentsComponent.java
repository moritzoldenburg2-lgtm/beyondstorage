package de.mts.beyondstorage.neoforge.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.mts.beyondstorage.core.CoreConstants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStackTemplate;

import java.util.List;
import java.util.Objects;

/**
 * Lossless rack module inventory persisted on broken {@code server_rack} items.
 * Never carries runtime {@code networkId}, anchor flags, or thermal caches.
 */
public record RackContentsComponent(
        List<RackSlotEntry> entries
) {
    public static final RackContentsComponent EMPTY = new RackContentsComponent(List.of());

    public static final Codec<RackContentsComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            RackSlotEntry.CODEC.listOf(0, CoreConstants.RACK_UNITS).optionalFieldOf("entries", List.of()).forGetter(RackContentsComponent::entries)
    ).apply(instance, RackContentsComponent::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, RackContentsComponent> STREAM_CODEC = StreamCodec.composite(
            RackSlotEntry.STREAM_CODEC.apply(ByteBufCodecs.list(CoreConstants.RACK_UNITS)), RackContentsComponent::entries,
            RackContentsComponent::new
    );

    public RackContentsComponent {
        entries = List.copyOf(entries);
        if (entries.size() > CoreConstants.RACK_UNITS) {
            throw new IllegalArgumentException("Rack cannot hold more than " + CoreConstants.RACK_UNITS + " entries");
        }
    }

    public record RackSlotEntry(
            int baseU,
            int heightU,
            ItemStackTemplate moduleItem
    ) {
        public static final Codec<RackSlotEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.intRange(0, CoreConstants.RACK_UNITS - 1).fieldOf("base_u").forGetter(RackSlotEntry::baseU),
                Codec.intRange(1, CoreConstants.RACK_UNITS).fieldOf("height_u").forGetter(RackSlotEntry::heightU),
                ItemStackTemplate.CODEC.fieldOf("module_item").forGetter(RackSlotEntry::moduleItem)
        ).apply(instance, RackSlotEntry::new));

        public static final StreamCodec<RegistryFriendlyByteBuf, RackSlotEntry> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, RackSlotEntry::baseU,
                ByteBufCodecs.VAR_INT, RackSlotEntry::heightU,
                ItemStackTemplate.STREAM_CODEC, RackSlotEntry::moduleItem,
                RackSlotEntry::new
        );

        public RackSlotEntry {
            if (baseU < 0 || heightU < 1 || baseU + heightU > CoreConstants.RACK_UNITS) {
                throw new IllegalArgumentException("Invalid rack slot span: baseU=" + baseU + ", heightU=" + heightU);
            }
            Objects.requireNonNull(moduleItem, "moduleItem");
        }
    }
}

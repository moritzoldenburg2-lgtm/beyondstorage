package de.mts.beyondstorage.neoforge.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;

import java.util.Objects;
import java.util.Optional;

/**
 * Immutable configuration Data Component shared by {@code creative_item_pool} and
 * {@code creative_item_drain}.
 *
 * <p>The optional {@code filterItem} is always normalized to {@code count = 1}.
 * {@code maxItemsPerTick == 0} means uncapped (full switch and drive bandwidth).
 */
public record CreativeBenchmarkComponent(
        Optional<ItemStackTemplate> filterItem,
        boolean directCableTransfer,
        int maxItemsPerTick
) {
    public static final int[] RATE_CAP_PRESETS = {0, 16, 64, 256, 1024, 16384};
    public static final int MAX_RATE_CAP = 1_000_000;

    public static final CreativeBenchmarkComponent DEFAULT =
            new CreativeBenchmarkComponent(Optional.empty(), true, 0);

    public static final Codec<CreativeBenchmarkComponent> CODEC = Codec.lazyInitialized(() -> RecordCodecBuilder.create(instance ->
            instance.group(
                    ItemStackTemplate.CODEC.optionalFieldOf("filter_item")
                            .forGetter(CreativeBenchmarkComponent::filterItem),
                    Codec.BOOL.optionalFieldOf("direct_cable_transfer", true)
                            .forGetter(CreativeBenchmarkComponent::directCableTransfer),
                    Codec.INT.optionalFieldOf("max_items_per_tick", 0)
                            .forGetter(CreativeBenchmarkComponent::maxItemsPerTick)
            ).apply(instance, CreativeBenchmarkComponent::new)
    ));

    public static final StreamCodec<RegistryFriendlyByteBuf, CreativeBenchmarkComponent> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public CreativeBenchmarkComponent decode(RegistryFriendlyByteBuf buf) {
                    Optional<ItemStackTemplate> filter = buf.readBoolean()
                            ? Optional.of(ItemStackTemplate.STREAM_CODEC.decode(buf))
                            : Optional.empty();
                    boolean direct = buf.readBoolean();
                    int cap = ByteBufCodecs.VAR_INT.decode(buf);
                    return new CreativeBenchmarkComponent(filter, direct, cap);
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, CreativeBenchmarkComponent value) {
                    if (value.filterItem().isPresent()) {
                        buf.writeBoolean(true);
                        ItemStackTemplate.STREAM_CODEC.encode(buf, value.filterItem().get());
                    } else {
                        buf.writeBoolean(false);
                    }
                    buf.writeBoolean(value.directCableTransfer());
                    ByteBufCodecs.VAR_INT.encode(buf, value.maxItemsPerTick());
                }
            };

    public CreativeBenchmarkComponent {
        Objects.requireNonNull(filterItem, "filterItem");
        filterItem = normalizeFilter(filterItem);
        maxItemsPerTick = sanitizeRateCap(maxItemsPerTick);
    }

    public static Optional<ItemStackTemplate> normalizeFilter(Optional<ItemStackTemplate> raw) {
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        ItemStackTemplate template = raw.get();
        return Optional.of(template.count() == 1 ? template : template.withCount(1));
    }

    public static Optional<ItemStackTemplate> fromStack(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return Optional.empty();
        }
        ItemStack single = stack.copyWithCount(1);
        return Optional.of(ItemStackTemplate.fromNonEmptyStack(single));
    }

    public static int sanitizeRateCap(int value) {
        if (value <= 0) {
            return 0;
        }
        return Math.min(value, MAX_RATE_CAP);
    }

    public static int nextRateCap(int current) {
        int sanitized = sanitizeRateCap(current);
        for (int i = 0; i < RATE_CAP_PRESETS.length; i++) {
            if (RATE_CAP_PRESETS[i] == sanitized) {
                return RATE_CAP_PRESETS[(i + 1) % RATE_CAP_PRESETS.length];
            }
        }
        return RATE_CAP_PRESETS[0];
    }

    public boolean isDefault() {
        return this.filterItem.isEmpty() && this.directCableTransfer && this.maxItemsPerTick == 0;
    }

    public CreativeBenchmarkComponent withFilterItem(Optional<ItemStackTemplate> nextFilter) {
        return new CreativeBenchmarkComponent(nextFilter, this.directCableTransfer, this.maxItemsPerTick);
    }

    public CreativeBenchmarkComponent withDirectCableTransfer(boolean enabled) {
        return new CreativeBenchmarkComponent(this.filterItem, enabled, this.maxItemsPerTick);
    }

    public CreativeBenchmarkComponent withMaxItemsPerTick(int cap) {
        return new CreativeBenchmarkComponent(this.filterItem, this.directCableTransfer, cap);
    }
}

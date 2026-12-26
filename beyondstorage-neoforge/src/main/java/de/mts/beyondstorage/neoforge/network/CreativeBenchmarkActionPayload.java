package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.blockentity.AbstractCreativeBenchmarkBlockEntity;
import de.mts.beyondstorage.neoforge.component.CreativeBenchmarkComponent;
import de.mts.beyondstorage.neoforge.menu.CreativeBenchmarkMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStackTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Objects;
import java.util.Optional;

/**
 * C2S action payload for {@code CreativeBenchmarkMenu}.
 */
public record CreativeBenchmarkActionPayload(
        BlockPos pos,
        byte action,
        int value,
        Optional<ItemStackTemplate> filterItem
) implements CustomPacketPayload {
    public static final byte ACTION_SET_FILTER = 0;
    public static final byte ACTION_CLEAR_FILTER = 1;
    public static final byte ACTION_TOGGLE_DIRECT_CABLE = 2;
    public static final byte ACTION_SET_RATE_CAP = 3;
    public static final byte ACTION_RESET_STATS = 4;

    public static final CustomPacketPayload.Type<CreativeBenchmarkActionPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "creative_benchmark_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CreativeBenchmarkActionPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public CreativeBenchmarkActionPayload decode(RegistryFriendlyByteBuf buf) {
                    BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
                    byte action = ByteBufCodecs.BYTE.decode(buf);
                    int value = ByteBufCodecs.VAR_INT.decode(buf);
                    Optional<ItemStackTemplate> filter = buf.readBoolean()
                            ? Optional.of(ItemStackTemplate.STREAM_CODEC.decode(buf))
                            : Optional.empty();
                    return new CreativeBenchmarkActionPayload(pos, action, value, filter);
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, CreativeBenchmarkActionPayload payload) {
                    BlockPos.STREAM_CODEC.encode(buf, payload.pos());
                    ByteBufCodecs.BYTE.encode(buf, payload.action());
                    ByteBufCodecs.VAR_INT.encode(buf, payload.value());
                    if (payload.filterItem().isPresent()) {
                        buf.writeBoolean(true);
                        ItemStackTemplate.STREAM_CODEC.encode(buf, payload.filterItem().get());
                    } else {
                        buf.writeBoolean(false);
                    }
                }
            };

    public CreativeBenchmarkActionPayload {
        Objects.requireNonNull(pos, "pos");
        Objects.requireNonNull(filterItem, "filterItem");
        filterItem = CreativeBenchmarkComponent.normalizeFilter(filterItem);
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(CreativeBenchmarkActionPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        if (!(player.containerMenu instanceof CreativeBenchmarkMenu menu)
                || !menu.getBlockPos().equals(payload.pos())) {
            return;
        }
        AbstractCreativeBenchmarkBlockEntity be = menu.getBlockEntity();
        if (be == null || !menu.stillValid(player)) {
            return;
        }
        switch (payload.action()) {
            case ACTION_SET_FILTER -> be.setBenchmarkConfig(be.getBenchmarkConfig().withFilterItem(payload.filterItem()));
            case ACTION_CLEAR_FILTER -> be.clearFilter();
            case ACTION_TOGGLE_DIRECT_CABLE -> be.toggleDirectCableTransfer();
            case ACTION_SET_RATE_CAP -> be.setMaxItemsPerTick(payload.value());
            case ACTION_RESET_STATS -> be.resetStats();
            default -> {
                return;
            }
        }
        menu.sendTelemetryNow(player);
    }
}

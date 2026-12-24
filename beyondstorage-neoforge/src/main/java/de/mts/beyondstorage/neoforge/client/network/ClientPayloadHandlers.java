package de.mts.beyondstorage.neoforge.client.network;

import de.mts.beyondstorage.neoforge.client.screen.ServerRackScreen;
import de.mts.beyondstorage.neoforge.network.RackTelemetryPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jspecify.annotations.Nullable;

/**
 * Client-side payload handlers and single-slot cache for incoming rack telemetry deltas.
 */
public final class ClientPayloadHandlers {
    private static @Nullable RackTelemetryPayload cachedRackTelemetry;

    private ClientPayloadHandlers() {
    }

    public static void handleRackTelemetry(RackTelemetryPayload payload, IPayloadContext context) {
        cachedRackTelemetry = payload;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof ServerRackScreen screen
                && screen.getMenu().getRackPos().equals(payload.rackPos())) {
            screen.applyTelemetry(payload);
        }
    }

    public static @Nullable RackTelemetryPayload consumeCachedTelemetry(BlockPos rackPos) {
        RackTelemetryPayload cached = cachedRackTelemetry;
        if (cached != null && cached.rackPos().equals(rackPos)) {
            return cached;
        }
        return null;
    }

    public static void clearCache(BlockPos rackPos) {
        RackTelemetryPayload cached = cachedRackTelemetry;
        if (cached != null && cached.rackPos().equals(rackPos)) {
            cachedRackTelemetry = null;
        }
    }
}

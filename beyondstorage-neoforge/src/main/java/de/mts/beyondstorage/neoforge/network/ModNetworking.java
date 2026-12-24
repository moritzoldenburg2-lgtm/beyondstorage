package de.mts.beyondstorage.neoforge.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Common network payload registration (protocol version {@code "1"}).
 * Client-only handlers are registered separately in {@code BeyondStorageClient} to preserve
 * strict dedicated-server isolation.
 */
public final class ModNetworking {
    public static final String PROTOCOL_VERSION = "1";

    private ModNetworking() {
    }

    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL_VERSION);
        registrar.playToClient(RackTelemetryPayload.TYPE, RackTelemetryPayload.STREAM_CODEC);
        registrar.playToServer(RackActionPayload.TYPE, RackActionPayload.STREAM_CODEC, RackActionPayload::handleOnServer);
    }
}

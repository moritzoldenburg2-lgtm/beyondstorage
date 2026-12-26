package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Pull-delta server-to-client telemetry payload sent every 5 ticks only while
 * {@code ServerBenchMenu} is open.
 */
public record ServerBenchTelemetryPayload(
        BlockPos pos,
        long networkId,
        boolean online,
        boolean powered,
        boolean hasPortDeficit,
        boolean autoRefillEnabled,
        String selectedBlueprintId,
        int batchMultiplier,
        String lastStatusCode,
        List<BlueprintSummaryEntry> blueprints,
        List<BomEntry> selectedBom,
        String customServerName,
        List<NetworkComponentEntry> networkComponents
) implements CustomPacketPayload {
    public static final int MAX_BLUEPRINT_ENTRIES = 64;
    public static final int MAX_BOM_ENTRIES = 128;
    public static final int MAX_DRAWER_ENTRIES = 768;

    public static final Type<ServerBenchTelemetryPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "server_bench_telemetry"));

    public record BlueprintSummaryEntry(
            UUID blueprintId,
            String name,
            String heightLabel,
            int missingTypes,
            boolean ready
    ) {
        public BlueprintSummaryEntry {
            name = (name == null) ? "" : name;
            heightLabel = (heightLabel == null) ? "?U" : heightLabel;
            missingTypes = Math.max(0, missingTypes);
        }
    }

    public record BomEntry(
            Identifier itemId,
            int requiredPerUnit,
            long inNetwork,
            int inInventory,
            long missing,
            boolean craftable
    ) {
        public BomEntry {
            requiredPerUnit = Math.max(0, requiredPerUnit);
            inNetwork = Math.max(0L, inNetwork);
            inInventory = Math.max(0, inInventory);
            missing = Math.max(0L, missing);
        }
    }

    public record NetworkComponentEntry(
            Identifier itemId,
            long count
    ) {
        public NetworkComponentEntry {
            count = Math.max(0L, count);
        }
    }

    public ServerBenchTelemetryPayload(
            BlockPos pos,
            long networkId,
            boolean online,
            boolean powered,
            boolean hasPortDeficit,
            boolean autoRefillEnabled,
            String selectedBlueprintId,
            int batchMultiplier,
            String lastStatusCode,
            List<BlueprintSummaryEntry> blueprints,
            List<BomEntry> selectedBom
    ) {
        this(
                pos, networkId, online, powered, hasPortDeficit, autoRefillEnabled,
                selectedBlueprintId, batchMultiplier, lastStatusCode, blueprints, selectedBom,
                "", List.of()
        );
    }

    public ServerBenchTelemetryPayload {
        selectedBlueprintId = (selectedBlueprintId == null) ? "" : selectedBlueprintId;
        lastStatusCode = (lastStatusCode == null) ? "" : lastStatusCode;
        blueprints = (blueprints == null) ? List.of() : List.copyOf(blueprints);
        selectedBom = (selectedBom == null) ? List.of() : List.copyOf(selectedBom);
        customServerName = de.mts.beyondstorage.core.rack.ServerIdentity.sanitizeCustomName(customServerName);
        networkComponents = (networkComponents == null) ? List.of() : List.copyOf(networkComponents);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, ServerBenchTelemetryPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public ServerBenchTelemetryPayload decode(RegistryFriendlyByteBuf buf) {
                    BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
                    long networkId = ByteBufCodecs.VAR_LONG.decode(buf);
                    boolean online = buf.readBoolean();
                    boolean powered = buf.readBoolean();
                    boolean hasPortDeficit = buf.readBoolean();
                    boolean autoRefillEnabled = buf.readBoolean();
                    String selectedBlueprintId = ByteBufCodecs.STRING_UTF8.decode(buf);
                    int batchMultiplier = ByteBufCodecs.VAR_INT.decode(buf);
                    String lastStatusCode = ByteBufCodecs.STRING_UTF8.decode(buf);

                    int bpCount = Math.min(MAX_BLUEPRINT_ENTRIES, Math.max(0, ByteBufCodecs.VAR_INT.decode(buf)));
                    List<BlueprintSummaryEntry> blueprints = new ArrayList<>(bpCount);
                    for (int i = 0; i < bpCount; i++) {
                        UUID id = UUID.fromString(ByteBufCodecs.STRING_UTF8.decode(buf));
                        String name = ByteBufCodecs.STRING_UTF8.decode(buf);
                        String heightLabel = ByteBufCodecs.STRING_UTF8.decode(buf);
                        int missingTypes = ByteBufCodecs.VAR_INT.decode(buf);
                        boolean ready = buf.readBoolean();
                        blueprints.add(new BlueprintSummaryEntry(id, name, heightLabel, missingTypes, ready));
                    }

                    int bomCount = Math.min(MAX_BOM_ENTRIES, Math.max(0, ByteBufCodecs.VAR_INT.decode(buf)));
                    List<BomEntry> selectedBom = new ArrayList<>(bomCount);
                    for (int i = 0; i < bomCount; i++) {
                        Identifier itemId = Identifier.STREAM_CODEC.decode(buf);
                        int requiredPerUnit = ByteBufCodecs.VAR_INT.decode(buf);
                        long inNetwork = ByteBufCodecs.VAR_LONG.decode(buf);
                        int inInventory = ByteBufCodecs.VAR_INT.decode(buf);
                        long missing = ByteBufCodecs.VAR_LONG.decode(buf);
                        boolean craftable = buf.readBoolean();
                        selectedBom.add(new BomEntry(itemId, requiredPerUnit, inNetwork, inInventory, missing, craftable));
                    }

                    String customServerName = ByteBufCodecs.STRING_UTF8.decode(buf);
                    int drawerCount = Math.min(MAX_DRAWER_ENTRIES, Math.max(0, ByteBufCodecs.VAR_INT.decode(buf)));
                    List<NetworkComponentEntry> networkComponents = new ArrayList<>(drawerCount);
                    for (int i = 0; i < drawerCount; i++) {
                        Identifier itemId = Identifier.STREAM_CODEC.decode(buf);
                        long count = ByteBufCodecs.VAR_LONG.decode(buf);
                        networkComponents.add(new NetworkComponentEntry(itemId, count));
                    }

                    return new ServerBenchTelemetryPayload(
                            pos, networkId, online, powered, hasPortDeficit,
                            autoRefillEnabled, selectedBlueprintId, batchMultiplier,
                            lastStatusCode, blueprints, selectedBom,
                            customServerName, networkComponents
                    );
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, ServerBenchTelemetryPayload value) {
                    BlockPos.STREAM_CODEC.encode(buf, value.pos);
                    ByteBufCodecs.VAR_LONG.encode(buf, value.networkId);
                    buf.writeBoolean(value.online);
                    buf.writeBoolean(value.powered);
                    buf.writeBoolean(value.hasPortDeficit);
                    buf.writeBoolean(value.autoRefillEnabled);
                    ByteBufCodecs.STRING_UTF8.encode(buf, value.selectedBlueprintId);
                    ByteBufCodecs.VAR_INT.encode(buf, value.batchMultiplier);
                    ByteBufCodecs.STRING_UTF8.encode(buf, value.lastStatusCode);

                    int bpCount = Math.min(MAX_BLUEPRINT_ENTRIES, value.blueprints.size());
                    ByteBufCodecs.VAR_INT.encode(buf, bpCount);
                    for (int i = 0; i < bpCount; i++) {
                        BlueprintSummaryEntry e = value.blueprints.get(i);
                        ByteBufCodecs.STRING_UTF8.encode(buf, e.blueprintId.toString());
                        ByteBufCodecs.STRING_UTF8.encode(buf, e.name);
                        ByteBufCodecs.STRING_UTF8.encode(buf, e.heightLabel);
                        ByteBufCodecs.VAR_INT.encode(buf, e.missingTypes);
                        buf.writeBoolean(e.ready);
                    }

                    int bomCount = Math.min(MAX_BOM_ENTRIES, value.selectedBom.size());
                    ByteBufCodecs.VAR_INT.encode(buf, bomCount);
                    for (int i = 0; i < bomCount; i++) {
                        BomEntry e = value.selectedBom.get(i);
                        Identifier.STREAM_CODEC.encode(buf, e.itemId);
                        ByteBufCodecs.VAR_INT.encode(buf, e.requiredPerUnit);
                        ByteBufCodecs.VAR_LONG.encode(buf, e.inNetwork);
                        ByteBufCodecs.VAR_INT.encode(buf, e.inInventory);
                        ByteBufCodecs.VAR_LONG.encode(buf, e.missing);
                        buf.writeBoolean(e.craftable);
                    }

                    ByteBufCodecs.STRING_UTF8.encode(buf, value.customServerName);
                    int drawerCount = Math.min(MAX_DRAWER_ENTRIES, value.networkComponents.size());
                    ByteBufCodecs.VAR_INT.encode(buf, drawerCount);
                    for (int i = 0; i < drawerCount; i++) {
                        NetworkComponentEntry e = value.networkComponents.get(i);
                        Identifier.STREAM_CODEC.encode(buf, e.itemId);
                        ByteBufCodecs.VAR_LONG.encode(buf, e.count);
                    }
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

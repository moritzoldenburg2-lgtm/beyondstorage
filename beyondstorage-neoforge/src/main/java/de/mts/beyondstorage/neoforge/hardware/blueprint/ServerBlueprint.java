package de.mts.beyondstorage.neoforge.hardware.blueprint;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.mts.beyondstorage.core.rack.ServerIdentity;
import de.mts.beyondstorage.neoforge.component.BladeHardwareComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Pure, FML-free server build blueprint persisted in {@code BeyondStorageSavedData}.
 *
 * <p>Stores hardware layout references only — strictly <b>zero</b> drive {@code partitionId}s
 * or stored inventory data. Every auto-fill populates fresh blank components.
 */
public record ServerBlueprint(
        UUID blueprintId,
        String name,
        Identifier chassisId,
        Identifier boardId,
        List<Identifier> cpuIds,
        List<BlueprintBlade> blades,
        List<Identifier> ramIds,
        List<Identifier> gpuIds,
        List<Identifier> cardIds,
        List<Identifier> frontModules,
        List<BlueprintDriveEntry> drives,
        Optional<Identifier> bezelId,
        int storagePriority,
        String customServerName
) {
    public static final int MAX_BLUEPRINTS = 64;
    public static final int MIN_NAME_LENGTH = 1;
    public static final int MAX_NAME_LENGTH = 32;
    public static final String DEFAULT_NAME = "Server";

    private static final Codec<UUID> UUID_STRING_CODEC = Codec.STRING.xmap(UUID::fromString, UUID::toString);

    public static final Codec<ServerBlueprint> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUID_STRING_CODEC.fieldOf("blueprint_id").forGetter(ServerBlueprint::blueprintId),
            Codec.STRING.fieldOf("name").forGetter(ServerBlueprint::name),
            Identifier.CODEC.fieldOf("chassis_id").forGetter(ServerBlueprint::chassisId),
            Identifier.CODEC.fieldOf("board_id").forGetter(ServerBlueprint::boardId),
            Identifier.CODEC.listOf().optionalFieldOf("cpu_ids", List.of()).forGetter(ServerBlueprint::cpuIds),
            BlueprintBlade.CODEC.listOf().optionalFieldOf("blades", List.of()).forGetter(ServerBlueprint::blades),
            Identifier.CODEC.listOf().optionalFieldOf("ram_ids", List.of()).forGetter(ServerBlueprint::ramIds),
            Identifier.CODEC.listOf().optionalFieldOf("gpu_ids", List.of()).forGetter(ServerBlueprint::gpuIds),
            Identifier.CODEC.listOf().optionalFieldOf("card_ids", List.of()).forGetter(ServerBlueprint::cardIds),
            Identifier.CODEC.listOf().optionalFieldOf("front_modules", List.of()).forGetter(ServerBlueprint::frontModules),
            BlueprintDriveEntry.CODEC.listOf().optionalFieldOf("drives", List.of()).forGetter(ServerBlueprint::drives),
            Identifier.CODEC.optionalFieldOf("bezel_id").forGetter(ServerBlueprint::bezelId),
            Codec.INT.optionalFieldOf("storage_priority", 0).forGetter(ServerBlueprint::storagePriority),
            Codec.STRING.optionalFieldOf("custom_server_name", "").forGetter(ServerBlueprint::customServerName)
    ).apply(instance, ServerBlueprint::new));

    private static final StreamCodec<ByteBuf, List<Identifier>> ID_LIST_CODEC =
            Identifier.STREAM_CODEC.apply(ByteBufCodecs.list());

    public static final StreamCodec<ByteBuf, ServerBlueprint> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ServerBlueprint decode(ByteBuf buf) {
            UUID blueprintId = UUID.fromString(ByteBufCodecs.STRING_UTF8.decode(buf));
            String name = ByteBufCodecs.STRING_UTF8.decode(buf);
            Identifier chassisId = Identifier.STREAM_CODEC.decode(buf);
            Identifier boardId = Identifier.STREAM_CODEC.decode(buf);
            List<Identifier> cpuIds = ID_LIST_CODEC.decode(buf);
            int bladeCount = ByteBufCodecs.VAR_INT.decode(buf);
            List<BlueprintBlade> blades = new ArrayList<>(Math.max(0, bladeCount));
            for (int i = 0; i < bladeCount; i++) {
                blades.add(BlueprintBlade.STREAM_CODEC.decode(buf));
            }
            List<Identifier> ramIds = ID_LIST_CODEC.decode(buf);
            List<Identifier> gpuIds = ID_LIST_CODEC.decode(buf);
            List<Identifier> cardIds = ID_LIST_CODEC.decode(buf);
            List<Identifier> frontModules = ID_LIST_CODEC.decode(buf);
            int driveCount = ByteBufCodecs.VAR_INT.decode(buf);
            List<BlueprintDriveEntry> drives = new ArrayList<>(Math.max(0, driveCount));
            for (int i = 0; i < driveCount; i++) {
                drives.add(BlueprintDriveEntry.STREAM_CODEC.decode(buf));
            }
            Optional<Identifier> bezelId = ByteBufCodecs.optional(Identifier.STREAM_CODEC).decode(buf);
            int storagePriority = ByteBufCodecs.VAR_INT.decode(buf);
            String customServerName = ByteBufCodecs.STRING_UTF8.decode(buf);
            return new ServerBlueprint(
                    blueprintId, name, chassisId, boardId, cpuIds, blades,
                    ramIds, gpuIds, cardIds, frontModules, drives, bezelId, storagePriority, customServerName
            );
        }

        @Override
        public void encode(ByteBuf buf, ServerBlueprint value) {
            ByteBufCodecs.STRING_UTF8.encode(buf, value.blueprintId.toString());
            ByteBufCodecs.STRING_UTF8.encode(buf, value.name);
            Identifier.STREAM_CODEC.encode(buf, value.chassisId);
            Identifier.STREAM_CODEC.encode(buf, value.boardId);
            ID_LIST_CODEC.encode(buf, value.cpuIds);
            ByteBufCodecs.VAR_INT.encode(buf, value.blades.size());
            for (BlueprintBlade blade : value.blades) {
                BlueprintBlade.STREAM_CODEC.encode(buf, blade);
            }
            ID_LIST_CODEC.encode(buf, value.ramIds);
            ID_LIST_CODEC.encode(buf, value.gpuIds);
            ID_LIST_CODEC.encode(buf, value.cardIds);
            ID_LIST_CODEC.encode(buf, value.frontModules);
            ByteBufCodecs.VAR_INT.encode(buf, value.drives.size());
            for (BlueprintDriveEntry drive : value.drives) {
                BlueprintDriveEntry.STREAM_CODEC.encode(buf, drive);
            }
            ByteBufCodecs.optional(Identifier.STREAM_CODEC).encode(buf, value.bezelId);
            ByteBufCodecs.VAR_INT.encode(buf, value.storagePriority);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.customServerName);
        }
    };

    public ServerBlueprint(
            UUID blueprintId,
            String name,
            Identifier chassisId,
            Identifier boardId,
            List<Identifier> cpuIds,
            List<BlueprintBlade> blades,
            List<Identifier> ramIds,
            List<Identifier> gpuIds,
            List<Identifier> cardIds,
            List<Identifier> frontModules,
            List<BlueprintDriveEntry> drives,
            Optional<Identifier> bezelId,
            int storagePriority
    ) {
        this(blueprintId, name, chassisId, boardId, cpuIds, blades, ramIds, gpuIds, cardIds,
                frontModules, drives, bezelId, storagePriority, "");
    }

    public ServerBlueprint {
        Objects.requireNonNull(blueprintId, "blueprintId");
        name = sanitizeName(name);
        Objects.requireNonNull(chassisId, "chassisId");
        Objects.requireNonNull(boardId, "boardId");
        cpuIds = (cpuIds == null) ? List.of() : List.copyOf(cpuIds);
        blades = (blades == null) ? List.of() : List.copyOf(blades);
        ramIds = (ramIds == null) ? List.of() : List.copyOf(ramIds);
        gpuIds = (gpuIds == null) ? List.of() : List.copyOf(gpuIds);
        cardIds = (cardIds == null) ? List.of() : List.copyOf(cardIds);
        frontModules = (frontModules == null) ? List.of() : List.copyOf(frontModules);
        drives = (drives == null) ? List.of() : List.copyOf(drives);
        bezelId = (bezelId == null) ? Optional.empty() : bezelId;
        storagePriority = Math.clamp(
                storagePriority,
                ServerHardwareComponent.MIN_STORAGE_PRIORITY,
                ServerHardwareComponent.MAX_STORAGE_PRIORITY
        );
        customServerName = ServerIdentity.sanitizeCustomName(customServerName);
    }

    public static String sanitizeName(@Nullable String raw) {
        if (raw == null) {
            return DEFAULT_NAME;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return DEFAULT_NAME;
        }
        return (trimmed.length() > MAX_NAME_LENGTH) ? trimmed.substring(0, MAX_NAME_LENGTH) : trimmed;
    }

    /**
     * Converts an assembled {@link ServerHardwareComponent} into a reusable blueprint, strictly
     * stripping all drive {@code partitionId} references while preserving {@code customName}.
     */
    public static ServerBlueprint fromHardwareComponent(
            UUID blueprintId,
            String name,
            ServerHardwareComponent hw
    ) {
        Objects.requireNonNull(hw, "hw");
        List<Identifier> cpus = new ArrayList<>();
        List<BlueprintBlade> blades = new ArrayList<>();
        for (ServerHardwareComponent.InstalledBlade entry : hw.cpuOrBladeIds()) {
            if (entry.bladeHardware().isPresent()) {
                BladeHardwareComponent bladeHw = entry.bladeHardware().get();
                blades.add(new BlueprintBlade(entry.itemId(), bladeHw.cpuIds(), bladeHw.ramIds()));
            } else {
                cpus.add(entry.itemId());
            }
        }

        List<BlueprintDriveEntry> driveEntries = new ArrayList<>(hw.drives().size());
        Set<Integer> usedBays = new HashSet<>();
        int nextFreeBay = 0;
        for (ServerHardwareComponent.DriveRef ref : hw.drives()) {
            int bay = ref.bayIndex();
            if (bay < 0 || bay >= 60 || usedBays.contains(bay)) {
                while (usedBays.contains(nextFreeBay) && nextFreeBay < 60) {
                    nextFreeBay++;
                }
                bay = nextFreeBay;
            }
            if (bay < 60) {
                usedBays.add(bay);
                driveEntries.add(new BlueprintDriveEntry(bay, ref.driveItemId()));
            }
        }

        return new ServerBlueprint(
                blueprintId,
                name,
                hw.chassisId(),
                hw.boardId(),
                cpus,
                blades,
                hw.ramIds(),
                hw.gpuIds(),
                hw.cardIds(),
                hw.frontModules(),
                driveEntries,
                hw.bezelId(),
                hw.storagePriority(),
                hw.customName()
        );
    }

    /**
     * Aggregates the exact blank component counts required to build one server from this blueprint.
     */
    public Map<Identifier, Integer> computeRequiredComponents() {
        Map<Identifier, Integer> req = new LinkedHashMap<>();
        addCount(req, this.chassisId);
        addCount(req, this.boardId);
        for (Identifier cpu : this.cpuIds) {
            addCount(req, cpu);
        }
        for (BlueprintBlade blade : this.blades) {
            addCount(req, blade.bladeItemId());
            for (Identifier cpu : blade.cpuIds()) {
                addCount(req, cpu);
            }
            for (Identifier ram : blade.ramIds()) {
                addCount(req, ram);
            }
        }
        for (Identifier ram : this.ramIds) {
            addCount(req, ram);
        }
        for (Identifier gpu : this.gpuIds) {
            addCount(req, gpu);
        }
        for (Identifier card : this.cardIds) {
            addCount(req, card);
        }
        for (Identifier front : this.frontModules) {
            addCount(req, front);
        }
        for (BlueprintDriveEntry drive : this.drives) {
            addCount(req, drive.driveItemId());
        }
        this.bezelId.ifPresent(id -> addCount(req, id));
        return req;
    }

    public String inferHeightLabel() {
        String path = this.chassisId.getPath();
        if (path.contains("4u")) return "4U";
        if (path.contains("3u")) return "3U";
        if (path.contains("2u")) return "2U";
        if (path.contains("1u")) return "1U";
        return "?U";
    }

    private static void addCount(Map<Identifier, Integer> map, Identifier id) {
        map.merge(id, 1, Integer::sum);
    }

    /**
     * Depth-1 blade template inside a {@link ServerBlueprint}.
     */
    public record BlueprintBlade(
            Identifier bladeItemId,
            List<Identifier> cpuIds,
            List<Identifier> ramIds
    ) {
        public static final Codec<BlueprintBlade> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Identifier.CODEC.fieldOf("blade_item_id").forGetter(BlueprintBlade::bladeItemId),
                Identifier.CODEC.listOf().optionalFieldOf("cpu_ids", List.of()).forGetter(BlueprintBlade::cpuIds),
                Identifier.CODEC.listOf().optionalFieldOf("ram_ids", List.of()).forGetter(BlueprintBlade::ramIds)
        ).apply(instance, BlueprintBlade::new));

        public static final StreamCodec<ByteBuf, BlueprintBlade> STREAM_CODEC = StreamCodec.composite(
                Identifier.STREAM_CODEC, BlueprintBlade::bladeItemId,
                ID_LIST_CODEC, BlueprintBlade::cpuIds,
                ID_LIST_CODEC, BlueprintBlade::ramIds,
                BlueprintBlade::new
        );

        public BlueprintBlade {
            Objects.requireNonNull(bladeItemId, "bladeItemId");
            cpuIds = (cpuIds == null) ? List.of() : List.copyOf(cpuIds);
            ramIds = (ramIds == null) ? List.of() : List.copyOf(ramIds);
        }
    }

    /**
     * Physical drive bay entry without any {@code partitionId} reference.
     */
    public record BlueprintDriveEntry(
            int bayIndex,
            Identifier driveItemId
    ) {
        public static final Codec<BlueprintDriveEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.fieldOf("bay_index").forGetter(BlueprintDriveEntry::bayIndex),
                Identifier.CODEC.fieldOf("drive_item_id").forGetter(BlueprintDriveEntry::driveItemId)
        ).apply(instance, BlueprintDriveEntry::new));

        public static final StreamCodec<ByteBuf, BlueprintDriveEntry> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, BlueprintDriveEntry::bayIndex,
                Identifier.STREAM_CODEC, BlueprintDriveEntry::driveItemId,
                BlueprintDriveEntry::new
        );

        public BlueprintDriveEntry {
            bayIndex = Math.clamp(bayIndex, 0, 59);
            Objects.requireNonNull(driveItemId, "driveItemId");
        }
    }
}

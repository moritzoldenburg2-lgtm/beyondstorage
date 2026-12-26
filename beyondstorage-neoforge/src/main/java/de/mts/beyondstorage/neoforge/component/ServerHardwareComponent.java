package de.mts.beyondstorage.neoforge.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Flat hardware definition for assembled servers ({@code server_1u..4u}).
 *
 * <p>Drives store only compact {@link DriveRef} references ({@code partitionId}) — never raw stored
 * inventory stacks. Blade nodes may carry a {@link BladeHardwareComponent} at strictly depth 1.
 */
public record ServerHardwareComponent(
        Identifier chassisId,
        Identifier boardId,
        List<InstalledBlade> cpuOrBladeIds,
        List<Identifier> ramIds,
        List<Identifier> gpuIds,
        List<Identifier> cardIds,
        List<DriveRef> drives,
        Optional<Identifier> bezelId,
        List<Identifier> frontModules,
        int storagePriority
) {
    public static final int MIN_STORAGE_PRIORITY = -100;
    public static final int MAX_STORAGE_PRIORITY = 100;

    public static final Codec<ServerHardwareComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Identifier.CODEC.fieldOf("chassis_id").forGetter(ServerHardwareComponent::chassisId),
            Identifier.CODEC.fieldOf("board_id").forGetter(ServerHardwareComponent::boardId),
            InstalledBlade.CODEC.listOf().optionalFieldOf("cpu_or_blade_ids", List.of()).forGetter(ServerHardwareComponent::cpuOrBladeIds),
            Identifier.CODEC.listOf().optionalFieldOf("ram_ids", List.of()).forGetter(ServerHardwareComponent::ramIds),
            Identifier.CODEC.listOf().optionalFieldOf("gpu_ids", List.of()).forGetter(ServerHardwareComponent::gpuIds),
            Identifier.CODEC.listOf().optionalFieldOf("card_ids", List.of()).forGetter(ServerHardwareComponent::cardIds),
            DriveRef.CODEC.listOf().optionalFieldOf("drives", List.of()).forGetter(ServerHardwareComponent::drives),
            Identifier.CODEC.optionalFieldOf("bezel_id").forGetter(ServerHardwareComponent::bezelId),
            Identifier.CODEC.listOf().optionalFieldOf("front_modules", List.of()).forGetter(ServerHardwareComponent::frontModules),
            Codec.INT.optionalFieldOf("storage_priority", 0).forGetter(ServerHardwareComponent::storagePriority)
    ).apply(instance, ServerHardwareComponent::new));

    public static final StreamCodec<ByteBuf, ServerHardwareComponent> STREAM_CODEC = StreamCodec.composite(
            Identifier.STREAM_CODEC, ServerHardwareComponent::chassisId,
            Identifier.STREAM_CODEC, ServerHardwareComponent::boardId,
            InstalledBlade.STREAM_CODEC.apply(ByteBufCodecs.list()), ServerHardwareComponent::cpuOrBladeIds,
            Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()), ServerHardwareComponent::ramIds,
            Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()), ServerHardwareComponent::gpuIds,
            Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()), ServerHardwareComponent::cardIds,
            DriveRef.STREAM_CODEC.apply(ByteBufCodecs.list()), ServerHardwareComponent::drives,
            ByteBufCodecs.optional(Identifier.STREAM_CODEC), ServerHardwareComponent::bezelId,
            Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()), ServerHardwareComponent::frontModules,
            ByteBufCodecs.VAR_INT, ServerHardwareComponent::storagePriority,
            ServerHardwareComponent::new
    );

    public ServerHardwareComponent(
            Identifier chassisId,
            Identifier boardId,
            List<InstalledBlade> cpuOrBladeIds,
            List<Identifier> ramIds,
            List<Identifier> gpuIds,
            List<Identifier> cardIds,
            List<DriveRef> drives
    ) {
        this(chassisId, boardId, cpuOrBladeIds, ramIds, gpuIds, cardIds, drives, Optional.empty(), List.of(), 0);
    }

    public ServerHardwareComponent(
            Identifier chassisId,
            Identifier boardId,
            List<InstalledBlade> cpuOrBladeIds,
            List<Identifier> ramIds,
            List<Identifier> gpuIds,
            List<Identifier> cardIds,
            List<DriveRef> drives,
            Optional<Identifier> bezelId
    ) {
        this(chassisId, boardId, cpuOrBladeIds, ramIds, gpuIds, cardIds, drives, bezelId, List.of(), 0);
    }

    public ServerHardwareComponent {
        Objects.requireNonNull(chassisId, "chassisId");
        Objects.requireNonNull(boardId, "boardId");
        cpuOrBladeIds = List.copyOf(cpuOrBladeIds);
        ramIds = List.copyOf(ramIds);
        gpuIds = List.copyOf(gpuIds);
        cardIds = List.copyOf(cardIds);
        drives = List.copyOf(drives);
        Objects.requireNonNull(bezelId, "bezelId");
        frontModules = (frontModules == null) ? List.of() : List.copyOf(frontModules);
        storagePriority = Math.clamp(storagePriority, MIN_STORAGE_PRIORITY, MAX_STORAGE_PRIORITY);
    }

    public ServerHardwareComponent withBezel(Optional<Identifier> bezel) {
        Optional<Identifier> normalized = Objects.requireNonNull(bezel, "bezel");
        if (this.bezelId.equals(normalized)) {
            return this;
        }
        return new ServerHardwareComponent(
                this.chassisId,
                this.boardId,
                this.cpuOrBladeIds,
                this.ramIds,
                this.gpuIds,
                this.cardIds,
                this.drives,
                normalized,
                this.frontModules,
                this.storagePriority
        );
    }

    public ServerHardwareComponent withDrives(List<DriveRef> newDrives) {
        Objects.requireNonNull(newDrives, "newDrives");
        return new ServerHardwareComponent(
                this.chassisId,
                this.boardId,
                this.cpuOrBladeIds,
                this.ramIds,
                this.gpuIds,
                this.cardIds,
                newDrives,
                this.bezelId,
                this.frontModules,
                this.storagePriority
        );
    }

    public ServerHardwareComponent withFrontModules(List<Identifier> newFrontModules) {
        Objects.requireNonNull(newFrontModules, "newFrontModules");
        return new ServerHardwareComponent(
                this.chassisId,
                this.boardId,
                this.cpuOrBladeIds,
                this.ramIds,
                this.gpuIds,
                this.cardIds,
                this.drives,
                this.bezelId,
                newFrontModules,
                this.storagePriority
        );
    }

    public ServerHardwareComponent withStoragePriority(int newPriority) {
        int clamped = Math.clamp(newPriority, MIN_STORAGE_PRIORITY, MAX_STORAGE_PRIORITY);
        if (this.storagePriority == clamped) {
            return this;
        }
        return new ServerHardwareComponent(
                this.chassisId,
                this.boardId,
                this.cpuOrBladeIds,
                this.ramIds,
                this.gpuIds,
                this.cardIds,
                this.drives,
                this.bezelId,
                this.frontModules,
                clamped
        );
    }

    /**
     * Either a bare CPU or a depth-1 blade node with its own flat {@link BladeHardwareComponent}.
     */
    public record InstalledBlade(
            Identifier itemId,
            Optional<BladeHardwareComponent> bladeHardware
    ) {
        public static final Codec<InstalledBlade> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Identifier.CODEC.fieldOf("item_id").forGetter(InstalledBlade::itemId),
                BladeHardwareComponent.CODEC.optionalFieldOf("blade_hardware").forGetter(InstalledBlade::bladeHardware)
        ).apply(instance, InstalledBlade::new));

        public static final StreamCodec<ByteBuf, InstalledBlade> STREAM_CODEC = StreamCodec.composite(
                Identifier.STREAM_CODEC, InstalledBlade::itemId,
                ByteBufCodecs.optional(BladeHardwareComponent.STREAM_CODEC), InstalledBlade::bladeHardware,
                InstalledBlade::new
        );

        public InstalledBlade {
            Objects.requireNonNull(itemId, "itemId");
            Objects.requireNonNull(bladeHardware, "bladeHardware");
        }

        public static InstalledBlade cpu(Identifier cpuItemId) {
            return new InstalledBlade(cpuItemId, Optional.empty());
        }

        public static InstalledBlade blade(Identifier bladeItemId, BladeHardwareComponent hardware) {
            return new InstalledBlade(bladeItemId, Optional.of(Objects.requireNonNull(hardware, "hardware")));
        }
    }

    /**
     * Compact storage-drive reference carrying the drive item ID, its core {@code partitionId},
     * and an optional physical {@code bayIndex} ({@code -1} when unassigned/legacy).
     */
    public record DriveRef(
            Identifier driveItemId,
            long partitionId,
            int bayIndex
    ) {
        public static final Codec<DriveRef> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Identifier.CODEC.fieldOf("drive_item_id").forGetter(DriveRef::driveItemId),
                Codec.LONG.fieldOf("partition_id").forGetter(DriveRef::partitionId),
                Codec.INT.optionalFieldOf("bay_index", -1).forGetter(DriveRef::bayIndex)
        ).apply(instance, DriveRef::new));

        public static final StreamCodec<ByteBuf, DriveRef> STREAM_CODEC = StreamCodec.composite(
                Identifier.STREAM_CODEC, DriveRef::driveItemId,
                ByteBufCodecs.VAR_LONG, DriveRef::partitionId,
                ByteBufCodecs.VAR_INT, DriveRef::bayIndex,
                DriveRef::new
        );

        public DriveRef(Identifier driveItemId, long partitionId) {
            this(driveItemId, partitionId, -1);
        }

        public DriveRef {
            Objects.requireNonNull(driveItemId, "driveItemId");
        }

        public DriveRef withBayIndex(int newBayIndex) {
            if (this.bayIndex == newBayIndex) {
                return this;
            }
            return new DriveRef(this.driveItemId, this.partitionId, newBayIndex);
        }
    }
}

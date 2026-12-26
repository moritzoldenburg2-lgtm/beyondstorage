package de.mts.beyondstorage.core.rack;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.compute.ComputeProfile;
import de.mts.beyondstorage.core.storage.StoragePartition;

/**
 * Immutable primitive-parameterized specification of an installed rack module (no tier enums).
 */
public final class RackModuleSpec {
    private static final long[] EMPTY_LONG_ARRAY = new long[0];

    private final long moduleId;
    private final byte kind;
    private final byte frontVariant;
    private final int heightU;
    private final int portsProvided;
    private final int portsConsumed;
    private final int bandwidthPerTick;
    private final int idleHeatHu;
    private final int maxHeatHu;
    private final int coolingCapacityHu;
    private final int fePerTick;
    private final long energyCapacityFe;
    private final long energyIoPerTick;
    private final long[] partitionIds;
    private final ComputeProfile computeProfile;
    private final int chassisBaseHeatHu;
    private final int internalFanCoolingHu;
    private final int storagePriority;
    private final long maxStorageBwUnitsPerTick;
    private final boolean pulloutCapable;
    private final boolean creativePower;
    private final String customName;

    public RackModuleSpec(
            long moduleId,
            byte kind,
            byte frontVariant,
            int heightU,
            int portsProvided,
            int portsConsumed,
            int bandwidthPerTick,
            int idleHeatHu,
            int maxHeatHu,
            int coolingCapacityHu,
            int fePerTick,
            long energyCapacityFe,
            long energyIoPerTick,
            long[] partitionIds
    ) {
        this(
                moduleId,
                kind,
                frontVariant,
                heightU,
                portsProvided,
                portsConsumed,
                bandwidthPerTick,
                idleHeatHu,
                maxHeatHu,
                coolingCapacityHu,
                fePerTick,
                energyCapacityFe,
                energyIoPerTick,
                partitionIds,
                ComputeProfile.NONE,
                0,
                0,
                0,
                0L,
                false,
                false
        );
    }

    public RackModuleSpec(
            long moduleId,
            byte kind,
            byte frontVariant,
            int heightU,
            int portsProvided,
            int portsConsumed,
            int bandwidthPerTick,
            int idleHeatHu,
            int maxHeatHu,
            int coolingCapacityHu,
            int fePerTick,
            long energyCapacityFe,
            long energyIoPerTick,
            long[] partitionIds,
            ComputeProfile computeProfile
    ) {
        this(
                moduleId,
                kind,
                frontVariant,
                heightU,
                portsProvided,
                portsConsumed,
                bandwidthPerTick,
                idleHeatHu,
                maxHeatHu,
                coolingCapacityHu,
                fePerTick,
                energyCapacityFe,
                energyIoPerTick,
                partitionIds,
                computeProfile,
                0,
                0,
                0,
                0L,
                false,
                false
        );
    }

    public RackModuleSpec(
            long moduleId,
            byte kind,
            byte frontVariant,
            int heightU,
            int portsProvided,
            int portsConsumed,
            int bandwidthPerTick,
            int idleHeatHu,
            int maxHeatHu,
            int coolingCapacityHu,
            int fePerTick,
            long energyCapacityFe,
            long energyIoPerTick,
            long[] partitionIds,
            ComputeProfile computeProfile,
            int chassisBaseHeatHu,
            int internalFanCoolingHu,
            int storagePriority,
            long maxStorageBwUnitsPerTick,
            boolean pulloutCapable
    ) {
        this(
                moduleId,
                kind,
                frontVariant,
                heightU,
                portsProvided,
                portsConsumed,
                bandwidthPerTick,
                idleHeatHu,
                maxHeatHu,
                coolingCapacityHu,
                fePerTick,
                energyCapacityFe,
                energyIoPerTick,
                partitionIds,
                computeProfile,
                chassisBaseHeatHu,
                internalFanCoolingHu,
                storagePriority,
                maxStorageBwUnitsPerTick,
                pulloutCapable,
                false
        );
    }

    public RackModuleSpec(
            long moduleId,
            byte kind,
            byte frontVariant,
            int heightU,
            int portsProvided,
            int portsConsumed,
            int bandwidthPerTick,
            int idleHeatHu,
            int maxHeatHu,
            int coolingCapacityHu,
            int fePerTick,
            long energyCapacityFe,
            long energyIoPerTick,
            long[] partitionIds,
            ComputeProfile computeProfile,
            int chassisBaseHeatHu,
            int internalFanCoolingHu,
            int storagePriority,
            long maxStorageBwUnitsPerTick,
            boolean pulloutCapable,
            boolean creativePower
    ) {
        this(
                moduleId, kind, frontVariant, heightU, portsProvided, portsConsumed,
                bandwidthPerTick, idleHeatHu, maxHeatHu, coolingCapacityHu, fePerTick,
                energyCapacityFe, energyIoPerTick, partitionIds, computeProfile,
                chassisBaseHeatHu, internalFanCoolingHu, storagePriority,
                maxStorageBwUnitsPerTick, pulloutCapable, creativePower, ""
        );
    }

    public RackModuleSpec(
            long moduleId,
            byte kind,
            byte frontVariant,
            int heightU,
            int portsProvided,
            int portsConsumed,
            int bandwidthPerTick,
            int idleHeatHu,
            int maxHeatHu,
            int coolingCapacityHu,
            int fePerTick,
            long energyCapacityFe,
            long energyIoPerTick,
            long[] partitionIds,
            ComputeProfile computeProfile,
            int chassisBaseHeatHu,
            int internalFanCoolingHu,
            int storagePriority,
            long maxStorageBwUnitsPerTick,
            boolean pulloutCapable,
            boolean creativePower,
            String customName
    ) {
        if (!RackModuleKind.isValid(kind)) {
            throw new IllegalArgumentException("Invalid RackModuleKind: " + kind);
        }
        if (!ServerFrontVariant.isValid(frontVariant)) {
            throw new IllegalArgumentException("Invalid ServerFrontVariant: " + frontVariant);
        }
        if (heightU < 1 || heightU > CoreConstants.RACK_UNITS) {
            throw new IllegalArgumentException("heightU must be in 1.." + CoreConstants.RACK_UNITS + ": " + heightU);
        }
        if (portsProvided < 0 || portsConsumed < 0) {
            throw new IllegalArgumentException("ports must be >= 0: provided=" + portsProvided + ", consumed=" + portsConsumed);
        }
        if (bandwidthPerTick < 0) {
            throw new IllegalArgumentException("bandwidthPerTick must be >= 0: " + bandwidthPerTick);
        }
        if (idleHeatHu < 0) {
            throw new IllegalArgumentException("idleHeatHu must be >= 0: " + idleHeatHu);
        }
        if (maxHeatHu < idleHeatHu) {
            throw new IllegalArgumentException("maxHeatHu (" + maxHeatHu + ") must be >= idleHeatHu (" + idleHeatHu + ")");
        }
        if (coolingCapacityHu < 0) {
            throw new IllegalArgumentException("coolingCapacityHu must be >= 0: " + coolingCapacityHu);
        }
        if (fePerTick < 0) {
            throw new IllegalArgumentException("fePerTick must be >= 0: " + fePerTick);
        }
        if (energyCapacityFe < 0L || energyIoPerTick < 0L) {
            throw new IllegalArgumentException("energy values must be >= 0: cap=" + energyCapacityFe + ", io=" + energyIoPerTick);
        }
        if (chassisBaseHeatHu < 0) {
            throw new IllegalArgumentException("chassisBaseHeatHu must be >= 0: " + chassisBaseHeatHu);
        }
        if (internalFanCoolingHu < 0) {
            throw new IllegalArgumentException("internalFanCoolingHu must be >= 0: " + internalFanCoolingHu);
        }
        if (maxStorageBwUnitsPerTick < 0L) {
            throw new IllegalArgumentException("maxStorageBwUnitsPerTick must be >= 0: " + maxStorageBwUnitsPerTick);
        }

        this.moduleId = moduleId;
        this.kind = kind;
        this.frontVariant = frontVariant;
        this.heightU = heightU;
        this.portsProvided = portsProvided;
        this.portsConsumed = portsConsumed;
        this.bandwidthPerTick = bandwidthPerTick;
        this.idleHeatHu = idleHeatHu;
        this.maxHeatHu = maxHeatHu;
        this.coolingCapacityHu = coolingCapacityHu;
        this.fePerTick = fePerTick;
        this.energyCapacityFe = energyCapacityFe;
        this.energyIoPerTick = energyIoPerTick;
        this.partitionIds = (partitionIds == null || partitionIds.length == 0)
                ? EMPTY_LONG_ARRAY
                : partitionIds.clone();
        this.computeProfile = (computeProfile == null) ? ComputeProfile.NONE : computeProfile;
        this.chassisBaseHeatHu = chassisBaseHeatHu;
        this.internalFanCoolingHu = internalFanCoolingHu;
        this.storagePriority = Math.clamp(storagePriority, StoragePartition.MIN_PRIORITY, StoragePartition.MAX_PRIORITY);
        this.maxStorageBwUnitsPerTick = maxStorageBwUnitsPerTick;
        this.pulloutCapable = pulloutCapable;
        this.creativePower = creativePower;
        this.customName = ServerIdentity.sanitizeCustomName(customName);
    }

    public static RackModuleSpec server(
            long moduleId,
            byte frontVariant,
            int heightU,
            int portsConsumed,
            int idleHeatHu,
            int maxHeatHu,
            int fePerTick,
            long... partitionIds
    ) {
        return server(moduleId, frontVariant, heightU, portsConsumed, idleHeatHu, maxHeatHu, fePerTick, ComputeProfile.NONE, partitionIds);
    }

    public static RackModuleSpec server(
            long moduleId,
            byte frontVariant,
            int heightU,
            int portsConsumed,
            int idleHeatHu,
            int maxHeatHu,
            int fePerTick,
            ComputeProfile computeProfile,
            long... partitionIds
    ) {
        return server(
                moduleId,
                frontVariant,
                heightU,
                portsConsumed,
                idleHeatHu,
                maxHeatHu,
                fePerTick,
                computeProfile,
                0,
                0,
                0,
                0L,
                false,
                partitionIds
        );
    }

    public static RackModuleSpec server(
            long moduleId,
            byte frontVariant,
            int heightU,
            int portsConsumed,
            int idleHeatHu,
            int maxHeatHu,
            int fePerTick,
            ComputeProfile computeProfile,
            int chassisBaseHeatHu,
            int internalFanCoolingHu,
            int storagePriority,
            long maxStorageBwUnitsPerTick,
            boolean pulloutCapable,
            long... partitionIds
    ) {
        return new RackModuleSpec(
                moduleId,
                RackModuleKind.SERVER,
                frontVariant,
                heightU,
                0,
                portsConsumed,
                0,
                idleHeatHu,
                maxHeatHu,
                0,
                fePerTick,
                0L,
                0L,
                partitionIds,
                computeProfile,
                chassisBaseHeatHu,
                internalFanCoolingHu,
                storagePriority,
                maxStorageBwUnitsPerTick,
                pulloutCapable
        );
    }

    public static RackModuleSpec networkSwitch(
            long moduleId,
            int heightU,
            int portsProvided,
            int bandwidthPerTick,
            int idleHeatHu,
            int maxHeatHu,
            int fePerTick
    ) {
        return new RackModuleSpec(
                moduleId,
                RackModuleKind.SWITCH,
                ServerFrontVariant.NONE,
                heightU,
                portsProvided,
                0,
                bandwidthPerTick,
                idleHeatHu,
                maxHeatHu,
                0,
                fePerTick,
                0L,
                0L,
                EMPTY_LONG_ARRAY
        );
    }

    public static RackModuleSpec router(
            long moduleId,
            int heightU,
            int portsConsumed,
            int idleHeatHu,
            int maxHeatHu,
            int fePerTick
    ) {
        return new RackModuleSpec(
                moduleId,
                RackModuleKind.ROUTER,
                ServerFrontVariant.NONE,
                heightU,
                0,
                portsConsumed,
                0,
                idleHeatHu,
                maxHeatHu,
                0,
                fePerTick,
                0L,
                0L,
                EMPTY_LONG_ARRAY
        );
    }

    public static RackModuleSpec cooling(
            long moduleId,
            int heightU,
            int coolingCapacityHu,
            int fePerTick
    ) {
        return new RackModuleSpec(
                moduleId,
                RackModuleKind.COOLING,
                ServerFrontVariant.NONE,
                heightU,
                0,
                0,
                0,
                0,
                0,
                coolingCapacityHu,
                fePerTick,
                0L,
                0L,
                EMPTY_LONG_ARRAY
        );
    }

    public static RackModuleSpec power(
            long moduleId,
            int heightU,
            long energyCapacityFe,
            long energyIoPerTick,
            int idleHeatHu,
            int maxHeatHu
    ) {
        return new RackModuleSpec(
                moduleId,
                RackModuleKind.POWER,
                ServerFrontVariant.NONE,
                heightU,
                0,
                0,
                0,
                idleHeatHu,
                maxHeatHu,
                0,
                0,
                energyCapacityFe,
                energyIoPerTick,
                EMPTY_LONG_ARRAY
        );
    }

    public static RackModuleSpec creativePower(long moduleId, int heightU) {
        return new RackModuleSpec(
                moduleId,
                RackModuleKind.POWER,
                ServerFrontVariant.NONE,
                heightU,
                0,
                0,
                0,
                0,
                0,
                0,
                0,
                0L,
                0L,
                EMPTY_LONG_ARRAY,
                ComputeProfile.NONE,
                0,
                0,
                0,
                0L,
                false,
                true
        );
    }

    public static RackModuleSpec terminal(
            long moduleId,
            int heightU,
            int fePerTick,
            int idleHeatHu,
            int maxHeatHu
    ) {
        return new RackModuleSpec(
                moduleId,
                RackModuleKind.TERMINAL,
                ServerFrontVariant.NONE,
                heightU,
                0,
                1,
                0,
                idleHeatHu,
                maxHeatHu,
                0,
                fePerTick,
                0L,
                0L,
                EMPTY_LONG_ARRAY
        );
    }

    public long getModuleId() {
        return this.moduleId;
    }

    public byte getKind() {
        return this.kind;
    }

    public byte getFrontVariant() {
        return this.frontVariant;
    }

    public int getHeightU() {
        return this.heightU;
    }

    public int getPortsProvided() {
        return this.portsProvided;
    }

    public int getPortsConsumed() {
        return this.portsConsumed;
    }

    public int getBandwidthPerTick() {
        return this.bandwidthPerTick;
    }

    public int getIdleHeatHu() {
        return this.idleHeatHu;
    }

    public int getMaxHeatHu() {
        return this.maxHeatHu;
    }

    public int getCoolingCapacityHu() {
        return this.coolingCapacityHu;
    }

    public int getFePerTick() {
        return this.fePerTick;
    }

    public long getEnergyCapacityFe() {
        return this.energyCapacityFe;
    }

    public long getEnergyIoPerTick() {
        return this.energyIoPerTick;
    }

    public int getPartitionCount() {
        return this.partitionIds.length;
    }

    public long getPartitionIdAt(int index) {
        return this.partitionIds[index];
    }

    public long[] getPartitionIds() {
        return this.partitionIds.length == 0 ? EMPTY_LONG_ARRAY : this.partitionIds.clone();
    }

    public ComputeProfile getComputeProfile() {
        return this.computeProfile;
    }

    public int getChassisBaseHeatHu() {
        return this.chassisBaseHeatHu;
    }

    public int getInternalFanCoolingHu() {
        return this.internalFanCoolingHu;
    }

    public int getStoragePriority() {
        return this.storagePriority;
    }

    public long getMaxStorageBwUnitsPerTick() {
        return this.maxStorageBwUnitsPerTick;
    }

    public boolean isPulloutCapable() {
        return this.pulloutCapable;
    }

    public boolean isCreativePower() {
        return this.creativePower;
    }

    public String getCustomName() {
        return this.customName;
    }

    public RackModuleSpec withCustomName(String newCustomName) {
        String sanitized = ServerIdentity.sanitizeCustomName(newCustomName);
        if (this.customName.equals(sanitized)) {
            return this;
        }
        return new RackModuleSpec(
                this.moduleId,
                this.kind,
                this.frontVariant,
                this.heightU,
                this.portsProvided,
                this.portsConsumed,
                this.bandwidthPerTick,
                this.idleHeatHu,
                this.maxHeatHu,
                this.coolingCapacityHu,
                this.fePerTick,
                this.energyCapacityFe,
                this.energyIoPerTick,
                this.partitionIds,
                this.computeProfile,
                this.chassisBaseHeatHu,
                this.internalFanCoolingHu,
                this.storagePriority,
                this.maxStorageBwUnitsPerTick,
                this.pulloutCapable,
                this.creativePower,
                sanitized
        );
    }

    long[] rawPartitionIds() {
        return this.partitionIds;
    }
}

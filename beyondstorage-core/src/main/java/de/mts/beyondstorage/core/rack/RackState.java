package de.mts.beyondstorage.core.rack;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import de.mts.beyondstorage.core.storage.hsm.StorageLayerRole;

import java.util.Arrays;
import java.util.Objects;

/**
 * 16U physical rack state with O(1) bitmask slot placement and allocation-free thermal evaluation.
 *
 * <p>Slot indices run from {@code U = 0} (bottom) to {@code U = 15} (top).
 */
public final class RackState {
    public static final int FULL_MASK = CoreConstants.RACK_FULL_MASK;

    private final long rackId;
    private int occupiedMask;
    private final RackModuleSpec[] slotsByBaseU = new RackModuleSpec[CoreConstants.RACK_UNITS];
    private final byte[] ownerBaseUBySlot = new byte[CoreConstants.RACK_UNITS];
    private int moduleCount;
    private boolean hasComputeOrGpuModules;

    private boolean hasCoolingTower;
    private boolean coolantModeRequested;
    private byte activeCoolingMode = CoolingMode.OFF;
    private int activeExternalCoolingHu;
    private int externalAirCoolingHu = CoreConstants.COOLING_TOWER_AIR_HU;
    private int externalFluidCoolingHu = CoreConstants.COOLING_TOWER_COOLANT_HU;
    private int externalCoolantBatchMb = CoreConstants.COOLING_TOWER_COOLANT_BATCH_MB;
    private int externalTowerFePerTick = CoreConstants.COOLING_TOWER_FE_PER_TICK;

    private int extraComputeHeatHu;
    private int lastCurrentHeatHu;
    private int lastCoolingCapacityHu;
    private double lastEfficiency = 1.0;

    private long revision;
    private long topologyRevision;
    private byte openDrawerBaseU = -1;
    private boolean powerIsolated;
    private boolean towerExternallyPowered;

    public RackState(long rackId) {
        this.rackId = rackId;
        Arrays.fill(this.ownerBaseUBySlot, (byte) -1);
    }

    public static int spanMask(int baseU, int heightU) {
        if (baseU < 0 || heightU < 1 || baseU + heightU > CoreConstants.RACK_UNITS) {
            throw new IllegalArgumentException("Invalid rack span: baseU=" + baseU + ", heightU=" + heightU);
        }
        return ((1 << heightU) - 1) << baseU;
    }

    public boolean canPlace(int baseU, int heightU) {
        if (baseU < 0 || heightU < 1 || baseU + heightU > CoreConstants.RACK_UNITS) {
            return false;
        }
        return (this.occupiedMask & spanMask(baseU, heightU)) == 0;
    }

    public int findFirstFit(int heightU) {
        if (heightU < 1 || heightU > CoreConstants.RACK_UNITS) {
            return -1;
        }
        int maxBase = CoreConstants.RACK_UNITS - heightU;
        int pattern = (1 << heightU) - 1;
        for (int baseU = 0; baseU <= maxBase; baseU++) {
            if ((this.occupiedMask & (pattern << baseU)) == 0) {
                return baseU;
            }
        }
        return -1;
    }

    public boolean place(int baseU, RackModuleSpec module) {
        Objects.requireNonNull(module, "module");
        int heightU = module.getHeightU();
        if (!canPlace(baseU, heightU)) {
            return false;
        }
        long moduleId = module.getModuleId();
        for (int i = 0; i < CoreConstants.RACK_UNITS; i++) {
            RackModuleSpec existing = this.slotsByBaseU[i];
            if (existing != null && existing.getModuleId() == moduleId) {
                return false;
            }
        }

        int mask = spanMask(baseU, heightU);
        this.occupiedMask |= mask;
        this.slotsByBaseU[baseU] = module;
        for (int u = baseU; u < baseU + heightU; u++) {
            this.ownerBaseUBySlot[u] = (byte) baseU;
        }
        this.moduleCount++;
        if (module.getComputeProfile().hasComputeOrGpu()) {
            this.hasComputeOrGpuModules = true;
        }
        this.revision++;
        this.topologyRevision++;
        return true;
    }

    public RackModuleSpec removeAt(int u) {
        if (u < 0 || u >= CoreConstants.RACK_UNITS) {
            return null;
        }
        int baseU = this.ownerBaseUBySlot[u];
        if (baseU < 0) {
            return null;
        }
        RackModuleSpec removed = this.slotsByBaseU[baseU];
        if (removed == null) {
            return null;
        }
        int heightU = removed.getHeightU();
        this.occupiedMask &= ~spanMask(baseU, heightU);
        this.slotsByBaseU[baseU] = null;
        for (int slot = baseU; slot < baseU + heightU; slot++) {
            this.ownerBaseUBySlot[slot] = (byte) -1;
        }
        if (this.openDrawerBaseU == baseU) {
            this.openDrawerBaseU = -1;
        }
        this.moduleCount--;
        if (removed.getComputeProfile().hasComputeOrGpu()) {
            boolean found = false;
            for (int i = 0; i < CoreConstants.RACK_UNITS; i++) {
                RackModuleSpec s = this.slotsByBaseU[i];
                if (s != null && s.getComputeProfile().hasComputeOrGpu()) {
                    found = true;
                    break;
                }
            }
            this.hasComputeOrGpuModules = found;
        }
        this.revision++;
        this.topologyRevision++;
        return removed;
    }

    public int getOpenDrawerBaseU() {
        return this.openDrawerBaseU;
    }

    public void setOpenDrawerBaseU(int baseU) {
        if (baseU < -1 || baseU >= CoreConstants.RACK_UNITS) {
            throw new IllegalArgumentException(
                    "openDrawerBaseU must be -1 or in 0.." + (CoreConstants.RACK_UNITS - 1) + ": " + baseU);
        }
        byte next = (byte) baseU;
        if (this.openDrawerBaseU != next) {
            this.openDrawerBaseU = next;
            this.revision++;
        }
    }

    public void clearOpenDrawer() {
        setOpenDrawerBaseU(-1);
    }

    public boolean hasComputeOrGpuModules() {
        return this.hasComputeOrGpuModules;
    }

    public RackModuleSpec getModuleAt(int u) {
        if (u < 0 || u >= CoreConstants.RACK_UNITS) {
            return null;
        }
        int baseU = this.ownerBaseUBySlot[u];
        return baseU < 0 ? null : this.slotsByBaseU[baseU];
    }

    public RackModuleSpec getModuleAtBaseU(int baseU) {
        return (baseU >= 0 && baseU < CoreConstants.RACK_UNITS) ? this.slotsByBaseU[baseU] : null;
    }

    public int getBaseUAt(int u) {
        return (u >= 0 && u < CoreConstants.RACK_UNITS) ? this.ownerBaseUBySlot[u] : -1;
    }

    public int getIdleHeatHu(StoragePool pool) {
        int total = 0;
        final RackModuleSpec[] slots = this.slotsByBaseU;
        for (int i = 0; i < CoreConstants.RACK_UNITS; i++) {
            RackModuleSpec mod = slots[i];
            if (mod == null) {
                continue;
            }
            int raw = mod.getIdleHeatHu();
            if (pool != null) {
                long[] partIds = mod.rawPartitionIds();
                for (int p = 0; p < partIds.length; p++) {
                    StoragePartition part = pool.getPartition(partIds[p]);
                    if (part != null) {
                        raw = saturatingAddInt(raw, part.getIdleHeatHu());
                    }
                }
            }
            total = saturatingAddInt(total, applyServerFan(mod, raw));
        }
        return total;
    }

    public int getMaxHeatHu(StoragePool pool) {
        int total = 0;
        final RackModuleSpec[] slots = this.slotsByBaseU;
        for (int i = 0; i < CoreConstants.RACK_UNITS; i++) {
            RackModuleSpec mod = slots[i];
            if (mod == null) {
                continue;
            }
            int raw = mod.getMaxHeatHu();
            if (pool != null) {
                long[] partIds = mod.rawPartitionIds();
                for (int p = 0; p < partIds.length; p++) {
                    StoragePartition part = pool.getPartition(partIds[p]);
                    if (part != null) {
                        raw = saturatingAddInt(raw, part.getMaxHeatHu());
                    }
                }
            }
            total = saturatingAddInt(total, applyServerFan(mod, raw));
        }
        return total;
    }

    public int getCurrentHeatHu(StoragePool pool, int extraComputeHeatHu) {
        int total = Math.max(0, extraComputeHeatHu);
        final RackModuleSpec[] slots = this.slotsByBaseU;
        final int openDrawer = this.openDrawerBaseU;
        for (int i = 0; i < CoreConstants.RACK_UNITS; i++) {
            RackModuleSpec mod = slots[i];
            if (mod == null) {
                continue;
            }
            int raw = mod.getIdleHeatHu();
            if (pool != null) {
                boolean hsmRelief = pool.getHsmEngine().isThermalReliefEnabled();
                long lastTick = pool.getHsmEngine().getLastTickSeen();
                long[] partIds = mod.rawPartitionIds();
                for (int p = 0; p < partIds.length; p++) {
                    StoragePartition part = pool.getPartition(partIds[p]);
                    if (part != null) {
                        int partHeat = (hsmRelief && part.getLayerRoleCode() == StorageLayerRole.COLD_BULK.code())
                                ? RackThermalCalculator.computeHsmAdjustedPartitionHeatHu(
                                        part, lastTick, RackThermalCalculator.DEFAULT_COLD_IDLE_SPINDOWN_TICKS)
                                : part.getCurrentHeatHu();
                        raw = saturatingAddInt(raw, partHeat);
                    }
                }
            }
            int effectiveHeat = applyServerFan(mod, raw);
            if (i == openDrawer) {
                int penalty = (effectiveHeat == 0) ? 0 : (int) (((long) effectiveHeat + 3L) / 4L);
                effectiveHeat = saturatingAddInt(effectiveHeat, penalty);
            }
            total = saturatingAddInt(total, effectiveHeat);
        }
        return total;
    }

    private static int applyServerFan(RackModuleSpec mod, int raw) {
        if (mod.getKind() == RackModuleKind.SERVER
                && (mod.getChassisBaseHeatHu() != 0 || mod.getInternalFanCoolingHu() != 0)) {
            long cooled = (long) raw - (long) mod.getInternalFanCoolingHu();
            return (int) Math.max(mod.getChassisBaseHeatHu(), cooled);
        }
        return raw;
    }

    public int getTotalCoolingCapacityHu(boolean powered) {
        if (!powered) {
            return 0;
        }
        int total = this.hasCoolingTower ? Math.max(0, this.activeExternalCoolingHu) : 0;
        final RackModuleSpec[] slots = this.slotsByBaseU;
        for (int i = 0; i < CoreConstants.RACK_UNITS; i++) {
            RackModuleSpec mod = slots[i];
            if (mod != null && mod.getKind() == RackModuleKind.COOLING) {
                total = saturatingAddInt(total, mod.getCoolingCapacityHu());
            }
        }
        return total;
    }

    public double getThermalEfficiency(boolean powered, int currentHeatHu) {
        if (currentHeatHu <= 0) {
            return 1.0;
        }
        if (!powered) {
            return CoreConstants.MIN_THERMAL_EFFICIENCY;
        }
        int coolingCap = getTotalCoolingCapacityHu(true);
        double ratio = (double) coolingCap / (double) currentHeatHu;
        return Math.min(1.0, Math.max(CoreConstants.MIN_THERMAL_EFFICIENCY, ratio));
    }

    public boolean updateExternalCoolingState(byte coolingMode, int externalCoolingHu) {
        int clampedHu = Math.max(0, externalCoolingHu);
        if (this.activeCoolingMode == coolingMode && this.activeExternalCoolingHu == clampedHu) {
            return false;
        }
        this.activeCoolingMode = coolingMode;
        this.activeExternalCoolingHu = clampedHu;
        this.revision++;
        return true;
    }

    public boolean updateThermalSnapshot(StoragePool pool, boolean powered, int extraComputeHeatHu) {
        int heat = getCurrentHeatHu(pool, extraComputeHeatHu);
        int cooling = getTotalCoolingCapacityHu(powered);
        double eff = getThermalEfficiency(powered, heat);

        boolean changed = (heat != this.lastCurrentHeatHu)
                || (cooling != this.lastCoolingCapacityHu)
                || (Double.compare(eff, this.lastEfficiency) != 0);
        if (changed) {
            this.lastCurrentHeatHu = heat;
            this.lastCoolingCapacityHu = cooling;
            this.lastEfficiency = eff;
            this.revision++;
        }
        return changed;
    }

    public long getRackId() {
        return this.rackId;
    }

    public int getOccupiedMask() {
        return this.occupiedMask;
    }

    public boolean isFull() {
        return this.occupiedMask == FULL_MASK;
    }

    public int getModuleCount() {
        return this.moduleCount;
    }

    public boolean hasCoolingTower() {
        return this.hasCoolingTower;
    }

    public void setHasCoolingTower(boolean hasCoolingTower) {
        if (this.hasCoolingTower == hasCoolingTower) {
            return;
        }
        this.hasCoolingTower = hasCoolingTower;
        if (!hasCoolingTower) {
            this.activeCoolingMode = CoolingMode.OFF;
            this.activeExternalCoolingHu = 0;
            this.externalAirCoolingHu = CoreConstants.COOLING_TOWER_AIR_HU;
            this.externalFluidCoolingHu = CoreConstants.COOLING_TOWER_COOLANT_HU;
            this.externalCoolantBatchMb = CoreConstants.COOLING_TOWER_COOLANT_BATCH_MB;
            this.externalTowerFePerTick = CoreConstants.COOLING_TOWER_FE_PER_TICK;
        }
        this.revision++;
        this.topologyRevision++;
    }

    public void setCoolingTower(boolean present, boolean coolantRequested) {
        setCoolingTowerProfile(
                present,
                coolantRequested,
                CoreConstants.COOLING_TOWER_AIR_HU,
                CoreConstants.COOLING_TOWER_COOLANT_HU,
                CoreConstants.COOLING_TOWER_COOLANT_BATCH_MB,
                CoreConstants.COOLING_TOWER_FE_PER_TICK
        );
    }

    public void setCoolingTowerProfile(
            boolean present,
            boolean coolantRequested,
            int airHu,
            int fluidHu,
            int coolantBatchMb,
            int fePerTick
    ) {
        int nextAir = present ? Math.max(0, airHu) : CoreConstants.COOLING_TOWER_AIR_HU;
        int nextFluid = present ? Math.max(0, fluidHu) : CoreConstants.COOLING_TOWER_COOLANT_HU;
        int nextBatch = present ? Math.max(1, coolantBatchMb) : CoreConstants.COOLING_TOWER_COOLANT_BATCH_MB;
        int nextFe = present ? Math.max(0, fePerTick) : CoreConstants.COOLING_TOWER_FE_PER_TICK;
        boolean nextCoolantReq = present && coolantRequested;

        boolean topoChanged = (this.hasCoolingTower != present)
                || (this.externalTowerFePerTick != nextFe);
        boolean changed = topoChanged
                || (this.coolantModeRequested != nextCoolantReq)
                || (this.externalAirCoolingHu != nextAir)
                || (this.externalFluidCoolingHu != nextFluid)
                || (this.externalCoolantBatchMb != nextBatch);

        if (!changed) {
            return;
        }
        this.hasCoolingTower = present;
        this.coolantModeRequested = nextCoolantReq;
        this.externalAirCoolingHu = nextAir;
        this.externalFluidCoolingHu = nextFluid;
        this.externalCoolantBatchMb = nextBatch;
        this.externalTowerFePerTick = nextFe;
        if (!present) {
            this.activeCoolingMode = CoolingMode.OFF;
            this.activeExternalCoolingHu = 0;
        }
        this.revision++;
        if (topoChanged) {
            this.topologyRevision++;
        }
    }

    public boolean isCoolantModeRequested() {
        return this.coolantModeRequested;
    }

    public void setCoolantModeRequested(boolean coolantModeRequested) {
        if (this.coolantModeRequested == coolantModeRequested) {
            return;
        }
        this.coolantModeRequested = coolantModeRequested;
        this.revision++;
    }

    public byte getActiveCoolingMode() {
        return this.activeCoolingMode;
    }

    public int getActiveExternalCoolingHu() {
        return this.activeExternalCoolingHu;
    }

    public int getExternalAirCoolingHu() {
        return this.externalAirCoolingHu;
    }

    public int getExternalFluidCoolingHu() {
        return this.externalFluidCoolingHu;
    }

    public int getExternalCoolantBatchMb() {
        return this.externalCoolantBatchMb;
    }

    public int getExternalTowerFePerTick() {
        return this.externalTowerFePerTick;
    }

    public int getExtraComputeHeatHu() {
        return this.extraComputeHeatHu;
    }

    public void setExtraComputeHeatHu(int extraComputeHeatHu) {
        int clamped = Math.max(0, extraComputeHeatHu);
        if (this.extraComputeHeatHu == clamped) {
            return;
        }
        this.extraComputeHeatHu = clamped;
        this.revision++;
    }

    public int getLastCurrentHeatHu() {
        return this.lastCurrentHeatHu;
    }

    public int getLastCoolingCapacityHu() {
        return this.lastCoolingCapacityHu;
    }

    public double getLastEfficiency() {
        return this.lastEfficiency;
    }

    public boolean isPowerIsolated() {
        return this.powerIsolated;
    }

    public boolean setPowerIsolated(boolean powerIsolated) {
        if (this.powerIsolated == powerIsolated) {
            return false;
        }
        this.powerIsolated = powerIsolated;
        this.revision++;
        this.topologyRevision++;
        return true;
    }

    public boolean isTowerExternallyPowered() {
        return this.towerExternallyPowered;
    }

    public boolean setTowerExternallyPowered(boolean externallyPowered) {
        if (this.towerExternallyPowered == externallyPowered) {
            return false;
        }
        this.towerExternallyPowered = externallyPowered;
        this.revision++;
        this.topologyRevision++;
        return true;
    }

    public boolean isEffectivelyPowered(boolean networkPowered) {
        return networkPowered && !this.powerIsolated;
    }

    public long getLocalFeDemand() {
        long total = (this.hasCoolingTower && !this.towerExternallyPowered)
                ? Math.max(0, this.externalTowerFePerTick)
                : 0L;
        final RackModuleSpec[] slots = this.slotsByBaseU;
        for (int i = 0; i < CoreConstants.RACK_UNITS; i++) {
            RackModuleSpec mod = slots[i];
            if (mod != null) {
                long sum = total + Math.max(0, mod.getFePerTick());
                total = (sum < 0L) ? Long.MAX_VALUE : sum;
            }
        }
        return total;
    }

    public boolean hasLocalPowerSource() {
        final RackModuleSpec[] slots = this.slotsByBaseU;
        for (int i = 0; i < CoreConstants.RACK_UNITS; i++) {
            RackModuleSpec mod = slots[i];
            if (mod != null && mod.getKind() == RackModuleKind.POWER
                    && (mod.isCreativePower() || mod.getEnergyCapacityFe() > 0L)) {
                return true;
            }
        }
        return false;
    }

    public boolean hasCreativePowerModule() {
        final RackModuleSpec[] slots = this.slotsByBaseU;
        for (int i = 0; i < CoreConstants.RACK_UNITS; i++) {
            RackModuleSpec mod = slots[i];
            if (mod != null && mod.getKind() == RackModuleKind.POWER && mod.isCreativePower()) {
                return true;
            }
        }
        return false;
    }

    public long getRevision() {
        return this.revision;
    }

    public long getTopologyRevision() {
        return this.topologyRevision;
    }

    private static int saturatingAddInt(int a, int b) {
        long sum = (long) a + (long) b;
        return (sum > Integer.MAX_VALUE) ? Integer.MAX_VALUE : (int) sum;
    }
}

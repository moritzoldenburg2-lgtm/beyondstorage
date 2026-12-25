package de.mts.beyondstorage.core.research;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.compute.ComputePoolState;

import java.util.Arrays;
import java.util.Objects;

/**
 * Manages emulation kernel registration, destructive hardware analysis, Tier-2 recipe analysis,
 * Energy-Class A/B/C gating, resident RAM lifecycle, and modpack-reload safety.
 *
 * <p>{@link #tick(ComputePoolState, boolean)} and {@link #isRecipeVirtualizableNow(short, int)}
 * perform zero heap allocations in steady state.
 */
public final class ResearchManager {
    private static final int INITIAL_KERNEL_CAPACITY = 16;
    private static final long PROGRESS_DENOMINATOR = (long) CoreConstants.TICKS_PER_SECOND * 10_000L;

    private EmulationKernelSpec[] specsById = new EmulationKernelSpec[INITIAL_KERNEL_CAPACITY];
    private byte[] statusById = new byte[INITIAL_KERNEL_CAPACITY];
    private boolean[] researchedById = new boolean[INITIAL_KERNEL_CAPACITY];
    private IntOpenSet[] unlockedRecipesById = new IntOpenSet[INITIAL_KERNEL_CAPACITY];

    private final ResearchJobState job = new ResearchJobState();
    private byte lastAutoLoadResult = ResearchStartResult.OK;
    private long revision;

    public void registerKernel(EmulationKernelSpec spec) {
        Objects.requireNonNull(spec, "spec");
        int id = spec.getKernelId();
        ensureKernelCapacity(id);
        this.specsById[id] = spec;
        if (spec.getResearchTier() == ResearchTier.TIER_2_RECIPE_ANALYSIS && this.unlockedRecipesById[id] == null) {
            this.unlockedRecipesById[id] = new IntOpenSet(16);
        }
        this.revision++;
    }

    public byte startHardwareAnalysis(short kernelId, ComputePoolState computePool) {
        Objects.requireNonNull(computePool, "computePool");
        EmulationKernelSpec spec = getKernelSpec(kernelId);
        if (spec == null) {
            return ResearchStartResult.UNKNOWN_KERNEL;
        }
        if (!spec.isVirtualizable()) {
            return ResearchStartResult.BLOCKED_NOT_VIRTUALIZABLE;
        }
        if (spec.isExoticBlocked()) {
            return ResearchStartResult.BLOCKED_EXOTIC_NO_ADAPTER;
        }
        if (this.researchedById[kernelId]) {
            return ResearchStartResult.ALREADY_RESEARCHED;
        }
        if (this.job.isActive()) {
            return ResearchStartResult.JOB_ALREADY_ACTIVE;
        }
        if (computePool.getTotalGpuGcuPerSec() <= 0L) {
            return ResearchStartResult.NO_GPU_AVAILABLE;
        }

        this.job.start(false, kernelId, 0, spec.getHardwareResearchGcu(), spec.getAnalysisFePerTick());
        this.revision++;
        return ResearchStartResult.OK;
    }

    public byte startRecipeAnalysis(
            short kernelId,
            int recipeId,
            long requiredGcu,
            int fePerTick,
            ComputePoolState computePool
    ) {
        Objects.requireNonNull(computePool, "computePool");
        if (requiredGcu < 1L) {
            throw new IllegalArgumentException("requiredGcu must be >= 1: " + requiredGcu);
        }
        if (fePerTick < 0) {
            throw new IllegalArgumentException("fePerTick must be >= 0: " + fePerTick);
        }

        EmulationKernelSpec spec = getKernelSpec(kernelId);
        if (spec == null) {
            return ResearchStartResult.UNKNOWN_KERNEL;
        }
        if (!spec.isVirtualizable()) {
            return ResearchStartResult.BLOCKED_NOT_VIRTUALIZABLE;
        }
        if (spec.isExoticBlocked()) {
            return ResearchStartResult.BLOCKED_EXOTIC_NO_ADAPTER;
        }
        byte status = this.statusById[kernelId];
        if (status == KernelStatus.SUSPENDED) {
            return ResearchStartResult.KERNEL_SUSPENDED;
        }
        if (!this.researchedById[kernelId]) {
            return ResearchStartResult.KERNEL_NOT_UNLOCKED;
        }
        if (spec.getResearchTier() == ResearchTier.TIER_1_DIRECT) {
            return ResearchStartResult.RECIPE_ALREADY_UNLOCKED;
        }
        IntOpenSet unlocked = this.unlockedRecipesById[kernelId];
        if (unlocked == null) {
            unlocked = new IntOpenSet(16);
            this.unlockedRecipesById[kernelId] = unlocked;
        }
        if (unlocked.contains(recipeId)) {
            return ResearchStartResult.RECIPE_ALREADY_UNLOCKED;
        }
        if (this.job.isActive()) {
            return ResearchStartResult.JOB_ALREADY_ACTIVE;
        }
        if (computePool.getTotalGpuGcuPerSec() <= 0L) {
            return ResearchStartResult.NO_GPU_AVAILABLE;
        }

        // Pre-grow outside tick() so job completion in tick() performs zero heap allocations.
        unlocked.ensureCapacityForOneMore();
        this.job.start(true, kernelId, recipeId, requiredGcu, fePerTick);
        this.revision++;
        return ResearchStartResult.OK;
    }

    /**
     * Advances the active GPU research job by one tick without allocating heap memory.
     *
     * @return {@code true} when a job completes on this tick
     */
    public boolean tick(ComputePoolState computePool, boolean powered) {
        if (!this.job.isActive() || !powered) {
            return false;
        }
        long effGcu = computePool.getEffectiveGcuPerSec();
        int multBps = computePool.getTotalResearchMultiplierBps();
        if (effGcu <= 0L || multBps <= 0) {
            return false;
        }

        long prevCompleted = this.job.getCompletedGcu();
        long prevRem = this.job.getFractionalGcuRemainder();

        long wholeBlocks = effGcu / PROGRESS_DENOMINATOR;
        long remGcu = effGcu % PROGRESS_DENOMINATOR;
        long subNum = remGcu * (long) multBps + prevRem;
        long gcuDelta = saturatingAdd(saturatingMultiply(wholeBlocks, multBps), subNum / PROGRESS_DENOMINATOR);
        long newRem = subNum % PROGRESS_DENOMINATOR;

        this.job.advance(gcuDelta, newRem);
        if (this.job.getCompletedGcu() != prevCompleted || newRem != prevRem) {
            this.revision++;
        }

        if (this.job.getCompletedGcu() < this.job.getRequiredGcu()) {
            return false;
        }

        short kernelId = this.job.getTargetKernelId();
        boolean recipeAnalysis = this.job.isRecipeAnalysis();
        int recipeId = this.job.getTargetRecipeId();
        this.job.clear();

        if (!recipeAnalysis) {
            this.researchedById[kernelId] = true;
            EmulationKernelSpec spec = this.specsById[kernelId];
            if (spec != null && spec.isAllowedToVirtualize()) {
                if (computePool.tryReserveKernelRam(spec.getResidentRamMb())) {
                    this.statusById[kernelId] = KernelStatus.LOADED;
                    this.lastAutoLoadResult = ResearchStartResult.OK;
                } else {
                    this.statusById[kernelId] = KernelStatus.UNLOADED;
                    this.lastAutoLoadResult = ResearchStartResult.INSUFFICIENT_RAM_FOR_AUTOLOAD;
                }
            } else {
                this.statusById[kernelId] = KernelStatus.SUSPENDED;
                this.lastAutoLoadResult = (spec != null && spec.isExoticBlocked())
                        ? ResearchStartResult.BLOCKED_EXOTIC_NO_ADAPTER
                        : ResearchStartResult.BLOCKED_NOT_VIRTUALIZABLE;
            }
        } else {
            IntOpenSet unlocked = this.unlockedRecipesById[kernelId];
            if (unlocked != null) {
                unlocked.add(recipeId);
            }
        }

        this.revision++;
        return true;
    }

    public boolean loadKernel(short kernelId, ComputePoolState computePool) {
        Objects.requireNonNull(computePool, "computePool");
        EmulationKernelSpec spec = getKernelSpec(kernelId);
        if (spec == null || !this.researchedById[kernelId] || !spec.isAllowedToVirtualize()) {
            return false;
        }
        if (this.statusById[kernelId] != KernelStatus.UNLOADED) {
            return false;
        }
        if (!computePool.tryReserveKernelRam(spec.getResidentRamMb())) {
            return false;
        }
        this.statusById[kernelId] = KernelStatus.LOADED;
        this.revision++;
        return true;
    }

    public boolean unloadKernel(short kernelId, ComputePoolState computePool) {
        Objects.requireNonNull(computePool, "computePool");
        EmulationKernelSpec spec = getKernelSpec(kernelId);
        if (spec == null || this.statusById[kernelId] != KernelStatus.LOADED) {
            return false;
        }
        computePool.releaseKernelRam(spec.getResidentRamMb());
        this.statusById[kernelId] = KernelStatus.UNLOADED;
        this.revision++;
        return true;
    }

    /**
     * Safely applies a datapack/modpack config change without losing unlocked research or recipes.
     */
    public void applyConfigUpdate(EmulationKernelSpec updatedSpec, ComputePoolState computePool) {
        Objects.requireNonNull(updatedSpec, "updatedSpec");
        Objects.requireNonNull(computePool, "computePool");
        int id = updatedSpec.getKernelId();
        EmulationKernelSpec oldSpec = getKernelSpec(updatedSpec.getKernelId());
        if (oldSpec == null) {
            registerKernel(updatedSpec);
            return;
        }

        this.specsById[id] = updatedSpec;
        if (updatedSpec.getResearchTier() == ResearchTier.TIER_2_RECIPE_ANALYSIS
                && this.unlockedRecipesById[id] == null) {
            this.unlockedRecipesById[id] = new IntOpenSet(16);
        }

        boolean allowed = updatedSpec.isAllowedToVirtualize();
        if (!allowed && this.job.isActive() && this.job.getTargetKernelId() == id) {
            this.job.clear();
        }

        byte status = this.statusById[id];
        if (!allowed) {
            if (status == KernelStatus.LOADED) {
                computePool.releaseKernelRam(oldSpec.getResidentRamMb());
            }
            if (this.researchedById[id]) {
                this.statusById[id] = KernelStatus.SUSPENDED;
            } else {
                this.statusById[id] = KernelStatus.UNRESEARCHED;
            }
        } else {
            if (status == KernelStatus.LOADED) {
                long oldRam = oldSpec.getResidentRamMb();
                long newRam = updatedSpec.getResidentRamMb();
                if (newRam > oldRam) {
                    if (!computePool.tryReserveKernelRam(newRam - oldRam)) {
                        computePool.releaseKernelRam(oldRam);
                        this.statusById[id] = KernelStatus.UNLOADED;
                    }
                } else if (newRam < oldRam) {
                    computePool.releaseKernelRam(oldRam - newRam);
                }
            } else if (status == KernelStatus.SUSPENDED && this.researchedById[id]) {
                this.statusById[id] = KernelStatus.UNLOADED;
            }
        }

        this.revision++;
    }

    /**
     * O(1) allocation-free hot-path check determining whether a recipe may be virtualized right now.
     */
    public boolean isRecipeVirtualizableNow(short kernelId, int recipeId) {
        if (kernelId <= 0 || kernelId >= this.specsById.length) {
            return false;
        }
        EmulationKernelSpec spec = this.specsById[kernelId];
        if (spec == null || this.statusById[kernelId] != KernelStatus.LOADED) {
            return false;
        }
        if (spec.getResearchTier() == ResearchTier.TIER_1_DIRECT) {
            return true;
        }
        IntOpenSet unlocked = this.unlockedRecipesById[kernelId];
        return unlocked != null && unlocked.contains(recipeId);
    }

    public int getActiveResearchFePerTick() {
        return this.job.isActive() ? this.job.getFePerTick() : 0;
    }

    public boolean cancelActiveJob() {
        if (!this.job.isActive()) {
            return false;
        }
        this.job.clear();
        this.revision++;
        return true;
    }

    public EmulationKernelSpec getKernelSpec(short kernelId) {
        return (kernelId > 0 && kernelId < this.specsById.length) ? this.specsById[kernelId] : null;
    }

    public byte getKernelStatus(short kernelId) {
        return (kernelId > 0 && kernelId < this.statusById.length) ? this.statusById[kernelId] : KernelStatus.UNRESEARCHED;
    }

    public boolean isKernelResearched(short kernelId) {
        return kernelId > 0 && kernelId < this.researchedById.length && this.researchedById[kernelId];
    }

    public int getKernelCount() {
        int count = 0;
        int len = this.specsById.length;
        for (int id = 1; id < len; id++) {
            if (this.specsById[id] != null || this.researchedById[id] || this.statusById[id] != KernelStatus.UNRESEARCHED) {
                count++;
            }
        }
        return count;
    }

    public short getKernelIdAt(int index) {
        if (index < 0) {
            throw new IndexOutOfBoundsException("Index out of bounds: " + index);
        }
        int seen = 0;
        int len = this.specsById.length;
        for (int id = 1; id < len; id++) {
            if (this.specsById[id] != null || this.researchedById[id] || this.statusById[id] != KernelStatus.UNRESEARCHED) {
                if (seen == index) {
                    return (short) id;
                }
                seen++;
            }
        }
        throw new IndexOutOfBoundsException("Index " + index + " out of bounds for kernel count " + seen);
    }

    public int getUnlockedRecipeCount(short kernelId) {
        if (kernelId <= 0 || kernelId >= this.unlockedRecipesById.length) {
            return 0;
        }
        IntOpenSet unlocked = this.unlockedRecipesById[kernelId];
        return (unlocked == null) ? 0 : unlocked.size();
    }

    public void forEachUnlockedRecipe(short kernelId, java.util.function.IntConsumer consumer) {
        Objects.requireNonNull(consumer, "consumer");
        if (kernelId <= 0 || kernelId >= this.unlockedRecipesById.length) {
            return;
        }
        IntOpenSet unlocked = this.unlockedRecipesById[kernelId];
        if (unlocked != null) {
            unlocked.forEach(consumer);
        }
    }

    public boolean isRecipeUnlocked(short kernelId, int recipeId) {
        if (kernelId <= 0 || kernelId >= this.specsById.length || !this.researchedById[kernelId]) {
            return false;
        }
        EmulationKernelSpec spec = this.specsById[kernelId];
        if (spec == null) {
            return false;
        }
        if (spec.getResearchTier() == ResearchTier.TIER_1_DIRECT) {
            return true;
        }
        IntOpenSet unlocked = this.unlockedRecipesById[kernelId];
        return unlocked != null && unlocked.contains(recipeId);
    }

    public ResearchJobState getActiveJob() {
        return this.job;
    }

    public byte getLastAutoLoadResult() {
        return this.lastAutoLoadResult;
    }

    public long getRevision() {
        return this.revision;
    }

    @FunctionalInterface
    public interface KernelStateConsumer {
        void accept(short kernelId, boolean researched, byte status, int[] unlockedRecipeIds);
    }

    /**
     * Exports all persisted kernel research states in ascending {@code kernelId} order.
     */
    public void exportKernelStates(KernelStateConsumer consumer) {
        Objects.requireNonNull(consumer, "consumer");
        int maxLen = this.statusById.length;
        for (int id = 1; id < maxLen; id++) {
            boolean researched = this.researchedById[id];
            byte status = this.statusById[id];
            IntOpenSet unlocked = this.unlockedRecipesById[id];
            int[] recipeIds = (unlocked != null && unlocked.size() > 0) ? unlocked.toSortedArray() : EMPTY_INT_ARRAY;
            if (researched || status != KernelStatus.UNRESEARCHED || recipeIds.length > 0) {
                consumer.accept((short) id, researched, status, recipeIds);
            }
        }
    }

    /**
     * Restores a single persisted kernel research state, reserving resident RAM when restoring
     * a {@link KernelStatus#LOADED} kernel and falling back to {@link KernelStatus#UNLOADED} if
     * the kernel is not registered, disallowed, or insufficient RAM is available.
     */
    public void restoreKernelState(
            short kernelId,
            boolean researched,
            byte status,
            int[] unlockedRecipeIds,
            ComputePoolState computePool
    ) {
        if (kernelId <= 0) {
            throw new IllegalArgumentException("kernelId must be > 0: " + kernelId);
        }
        int id = kernelId;
        ensureKernelCapacity(id);

        EmulationKernelSpec spec = this.specsById[id];
        if (this.statusById[id] == KernelStatus.LOADED && spec != null && computePool != null) {
            computePool.releaseKernelRam(spec.getResidentRamMb());
        }

        this.researchedById[id] = researched;
        if (unlockedRecipeIds != null && unlockedRecipeIds.length > 0) {
            IntOpenSet set = this.unlockedRecipesById[id];
            if (set == null) {
                set = new IntOpenSet(Math.max(16, unlockedRecipeIds.length * 2));
                this.unlockedRecipesById[id] = set;
            }
            for (int recipeId : unlockedRecipeIds) {
                set.add(recipeId);
            }
        }

        if (!researched) {
            this.statusById[id] = KernelStatus.UNRESEARCHED;
        } else if (status == KernelStatus.LOADED) {
            if (spec != null && spec.isAllowedToVirtualize() && computePool != null
                    && computePool.tryReserveKernelRam(spec.getResidentRamMb())) {
                this.statusById[id] = KernelStatus.LOADED;
            } else {
                this.statusById[id] = KernelStatus.UNLOADED;
            }
        } else if (status == KernelStatus.SUSPENDED) {
            this.statusById[id] = KernelStatus.SUSPENDED;
        } else {
            this.statusById[id] = KernelStatus.UNLOADED;
        }
        this.revision++;
    }

    private static final int[] EMPTY_INT_ARRAY = new int[0];

    private void ensureKernelCapacity(int kernelId) {
        if (kernelId < this.specsById.length) {
            return;
        }
        int newLen = this.specsById.length;
        while (newLen <= kernelId) {
            newLen <<= 1;
        }
        this.specsById = Arrays.copyOf(this.specsById, newLen);
        this.statusById = Arrays.copyOf(this.statusById, newLen);
        this.researchedById = Arrays.copyOf(this.researchedById, newLen);
        this.unlockedRecipesById = Arrays.copyOf(this.unlockedRecipesById, newLen);
    }

    private static long saturatingAdd(long a, long b) {
        long sum = a + b;
        return (sum < 0L) ? Long.MAX_VALUE : sum;
    }

    private static long saturatingMultiply(long a, long b) {
        if (a <= 0L || b <= 0L) {
            return 0L;
        }
        return (a > Long.MAX_VALUE / b) ? Long.MAX_VALUE : (a * b);
    }

    /**
     * Allocation-free primitive open-addressing set for Tier-2 unlocked {@code int} recipe IDs.
     */
    private static final class IntOpenSet {
        private static final double LOAD_FACTOR = 0.65;

        private int[] values;
        private int mask;
        private int maxFill;
        private int size;
        private boolean hasZero;

        IntOpenSet(int initialCapacity) {
            int tableSize = tableSizeFor(Math.max(16, initialCapacity));
            this.values = new int[tableSize];
            this.mask = tableSize - 1;
            this.maxFill = Math.max(1, (int) (tableSize * LOAD_FACTOR));
        }

        boolean contains(int value) {
            if (value == 0) {
                return this.hasZero;
            }
            int[] arr = this.values;
            int m = this.mask;
            int slot = mix(value) & m;
            while (true) {
                int existing = arr[slot];
                if (existing == value) {
                    return true;
                }
                if (existing == 0) {
                    return false;
                }
                slot = (slot + 1) & m;
            }
        }

        void ensureCapacityForOneMore() {
            if (this.size + 1 > this.maxFill) {
                rehash(this.values.length << 1);
            }
        }

        void add(int value) {
            if (value == 0) {
                this.hasZero = true;
                return;
            }
            int[] arr = this.values;
            int m = this.mask;
            int slot = mix(value) & m;
            while (true) {
                int existing = arr[slot];
                if (existing == value) {
                    return;
                }
                if (existing == 0) {
                    if (this.size + 1 > this.maxFill) {
                        rehash(arr.length << 1);
                        arr = this.values;
                        m = this.mask;
                        slot = mix(value) & m;
                        while (arr[slot] != 0) {
                            slot = (slot + 1) & m;
                        }
                    }
                    arr[slot] = value;
                    this.size++;
                    return;
                }
                slot = (slot + 1) & m;
            }
        }

        int size() {
            return this.size + (this.hasZero ? 1 : 0);
        }

        void forEach(java.util.function.IntConsumer consumer) {
            if (this.hasZero) {
                consumer.accept(0);
            }
            int[] arr = this.values;
            for (int i = 0; i < arr.length; i++) {
                int v = arr[i];
                if (v != 0) {
                    consumer.accept(v);
                }
            }
        }

        int[] toSortedArray() {
            int count = size();
            if (count == 0) {
                return EMPTY_INT_ARRAY;
            }
            int[] out = new int[count];
            int idx = 0;
            if (this.hasZero) {
                out[idx++] = 0;
            }
            for (int v : this.values) {
                if (v != 0) {
                    out[idx++] = v;
                }
            }
            Arrays.sort(out);
            return out;
        }

        private void rehash(int newSize) {
            int[] old = this.values;
            int[] next = new int[newSize];
            int newMask = newSize - 1;
            for (int v : old) {
                if (v != 0) {
                    int slot = mix(v) & newMask;
                    while (next[slot] != 0) {
                        slot = (slot + 1) & newMask;
                    }
                    next[slot] = v;
                }
            }
            this.values = next;
            this.mask = newMask;
            this.maxFill = Math.max(1, (int) (newSize * LOAD_FACTOR));
        }

        private static int mix(int x) {
            int h = x * 0x9E3779B9;
            return h ^ (h >>> 16);
        }

        private static int tableSizeFor(int requested) {
            int highest = Integer.highestOneBit(requested - 1);
            return (highest == 0) ? 1 : (highest << 1);
        }
    }
}

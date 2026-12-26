package de.mts.beyondstorage.neoforge.crafting;

import de.mts.beyondstorage.core.crafting.CompiledCraftingPlan;
import de.mts.beyondstorage.core.crafting.CraftingJobSlot;
import de.mts.beyondstorage.core.crafting.RecipeEntry;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePool;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.runtime.LoadedGateEndpoint;
import de.mts.beyondstorage.neoforge.runtime.ResourceVariantRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongFunction;

/**
 * Main-thread dispatcher for {@code BridgeOpCode.DISPATCH_EXTERNAL_NODE}.
 *
 * <p>Enforces:
 * <ul>
 *     <li><b>2-phase atomic input injection:</b> simulates full insertion of ALL inputs in an
 *     uncommitted transaction before committing. Never partial-inserts or voids items.</li>
 *     <li><b>4-tick polling with zero idle overhead:</b> returns immediately when empty.</li>
 *     <li><b>Strict single-deposit invariant:</b>
 *         <ul>
 *             <li>Final root node ({@code finalRootNode == true}): extracts matching output and
 *             deposits directly into {@link StoragePool} (capped to free space), then emits
 *             {@code EXTERNAL_NODE_RESULT} with {@code outputAlreadyDeposited = true} ({@code flags = 1}).</li>
 *             <li>Intermediate DAG node ({@code finalRootNode == false}): extracts physical
 *             intermediate output into the job pipeline without depositing into {@link StoragePool},
 *             then emits {@code EXTERNAL_NODE_RESULT} with {@code outputAlreadyDeposited = false} ({@code flags = 0}).</li>
 *         </ul>
 *     </li>
 *     <li><b>Single completion callback per dispatched batch set:</b> avoids re-dispatching
 *     remaining batches and duplicating input injections.</li>
 * </ul>
 */
public final class ExternalCraftingDispatchManager {
    public static final int POLL_INTERVAL_TICKS = 4;

    public static int encodeResultFlags(boolean outputAlreadyDeposited) {
        return outputAlreadyDeposited ? 1 : 0;
    }

    public static boolean decodeOutputAlreadyDeposited(int flags) {
        return (flags & 1) != 0;
    }

    /**
     * Callback emitting {@code BridgeOpCode.EXTERNAL_NODE_RESULT} back to the worker ring buffer.
     *
     * <p>Expected ring buffer layout:
     * {@code (EXTERNAL_NODE_RESULT, networkId, jobId, completedBatches, 0L, outputAlreadyDeposited ? 1 : 0)}.
     */
    @FunctionalInterface
    public interface ResultCallback {
        boolean emitExternalNodeResult(
                long networkId,
                long jobId,
                long completedBatches,
                boolean outputAlreadyDeposited
        );
    }

    /**
     * Callback triggered when a bound gate is removed while a dispatch is still pending,
     * allowing the runtime to invoke {@code CraftingJobManager#onExternalNodeFailed}.
     */
    @FunctionalInterface
    public interface FailureCallback {
        void onExternalNodeFailed(long networkId, long jobId);
    }

    /**
     * Testable abstraction over a target machine's item/fluid capability endpoints.
     */
    public interface MachineIoTarget {
        boolean isLoaded();

        boolean simulateInsertAll(long[] inputKeys, long[] inputAmounts);

        boolean commitInsertAll(long[] inputKeys, long[] inputAmounts);

        long extractMatchingOutput(long outputKey, long maxAmount);
    }

    public record DispatchKey(long networkId, long jobId, int nodeIndex) {
    }

    public record DispatchSnapshot(
            long networkId,
            long jobId,
            long gateId,
            int nodeIndex,
            int recipeId,
            int batches,
            boolean finalRootNode,
            boolean inputsInjected,
            long extractedOutputAmount,
            long expectedOutputAmount,
            long intermediateBufferAmount
    ) {
    }

    private static final class PendingDispatch {
        final DispatchKey key;
        final long gateId;
        final int recipeId;
        final int batches;
        final boolean finalRootNode;
        final long[] scaledInputKeys;
        final long[] scaledInputAmounts;
        final long outputKey;
        final long expectedOutputAmount;

        boolean inputsInjected;
        long extractedOutputAmount;
        long intermediateBufferAmount;
        boolean resultPendingOffer;

        PendingDispatch(
                DispatchKey key,
                long gateId,
                int recipeId,
                int batches,
                boolean finalRootNode,
                long[] scaledInputKeys,
                long[] scaledInputAmounts,
                long outputKey,
                long expectedOutputAmount
        ) {
            this.key = key;
            this.gateId = gateId;
            this.recipeId = recipeId;
            this.batches = batches;
            this.finalRootNode = finalRootNode;
            this.scaledInputKeys = scaledInputKeys;
            this.scaledInputAmounts = scaledInputAmounts;
            this.outputKey = outputKey;
            this.expectedOutputAmount = expectedOutputAmount;
        }

        DispatchSnapshot toSnapshot() {
            return new DispatchSnapshot(
                    this.key.networkId(),
                    this.key.jobId(),
                    this.gateId,
                    this.key.nodeIndex(),
                    this.recipeId,
                    this.batches,
                    this.finalRootNode,
                    this.inputsInjected,
                    this.extractedOutputAmount,
                    this.expectedOutputAmount,
                    this.intermediateBufferAmount
            );
        }
    }

    /**
     * Live NeoForge {@code 26.1.2} {@link MachineIoTarget} backed by {@link Capabilities.Item#BLOCK}
     * and {@link Capabilities.Fluid#BLOCK} with {@link Transaction#openRoot()}.
     */
    public static final class LiveMachineIoTarget implements MachineIoTarget {
        private final ServerLevel level;
        private final BlockPos targetPos;
        private final Direction accessSide;
        private final ResourceVariantRegistry variants;

        public LiveMachineIoTarget(
                ServerLevel level,
                BlockPos targetPos,
                Direction accessSide,
                ResourceVariantRegistry variants
        ) {
            this.level = Objects.requireNonNull(level, "level");
            this.targetPos = Objects.requireNonNull(targetPos, "targetPos");
            this.accessSide = Objects.requireNonNull(accessSide, "accessSide");
            this.variants = Objects.requireNonNull(variants, "variants");
        }

        public static @Nullable MachineIoTarget fromEndpoint(
                @Nullable LoadedGateEndpoint endpoint,
                ResourceVariantRegistry variants
        ) {
            if (endpoint == null || !endpoint.isEndpointValid()) {
                return null;
            }
            ServerLevel level = endpoint.getServerLevel();
            if (level == null) {
                return null;
            }
            Direction facing = endpoint.getFacing();
            BlockPos targetPos = endpoint.getHostPos().relative(facing);
            return new LiveMachineIoTarget(level, targetPos, facing.getOpposite(), variants);
        }

        @Override
        public boolean isLoaded() {
            if (!this.level.isLoaded(this.targetPos)) {
                return false;
            }
            return this.level.getCapability(Capabilities.Item.BLOCK, this.targetPos, this.accessSide) != null
                    || this.level.getCapability(Capabilities.Fluid.BLOCK, this.targetPos, this.accessSide) != null;
        }

        @Override
        public boolean simulateInsertAll(long[] inputKeys, long[] inputAmounts) {
            return tryInsertAll(inputKeys, inputAmounts, false);
        }

        @Override
        public boolean commitInsertAll(long[] inputKeys, long[] inputAmounts) {
            return tryInsertAll(inputKeys, inputAmounts, true);
        }

        private boolean tryInsertAll(long[] inputKeys, long[] inputAmounts, boolean commit) {
            if (!this.level.isLoaded(this.targetPos)) {
                return false;
            }
            ResourceHandler<ItemResource> itemHandler =
                    this.level.getCapability(Capabilities.Item.BLOCK, this.targetPos, this.accessSide);
            ResourceHandler<FluidResource> fluidHandler =
                    this.level.getCapability(Capabilities.Fluid.BLOCK, this.targetPos, this.accessSide);
            if (itemHandler == null && fluidHandler == null) {
                return false;
            }

            try (Transaction tx = Transaction.openRoot()) {
                for (int i = 0; i < inputKeys.length; i++) {
                    long key = inputKeys[i];
                    long remaining = inputAmounts[i];
                    if (!ResourceKey.isValid(key) || remaining <= 0L) {
                        continue;
                    }
                    byte kind = ResourceKey.kindOf(key);
                    if (kind == ResourceKind.ITEM) {
                        if (itemHandler == null) {
                            return false;
                        }
                        ItemResource res = this.variants.getItemResource(key);
                        if (res == null || res.isEmpty()) {
                            return false;
                        }
                        while (remaining > 0L) {
                            int chunk = (int) Math.min(Integer.MAX_VALUE, remaining);
                            int accepted = itemHandler.insert(res, chunk, tx);
                            if (accepted != chunk) {
                                return false;
                            }
                            remaining -= accepted;
                        }
                    } else if (kind == ResourceKind.FLUID) {
                        if (fluidHandler == null) {
                            return false;
                        }
                        FluidResource res = this.variants.getFluidResource(key);
                        if (res == null || res.isEmpty()) {
                            return false;
                        }
                        while (remaining > 0L) {
                            int chunk = (int) Math.min(Integer.MAX_VALUE, remaining);
                            int accepted = fluidHandler.insert(res, chunk, tx);
                            if (accepted != chunk) {
                                return false;
                            }
                            remaining -= accepted;
                        }
                    } else {
                        return false;
                    }
                }
                if (commit) {
                    tx.commit();
                }
                return true;
            }
        }

        @Override
        public long extractMatchingOutput(long outputKey, long maxAmount) {
            if (maxAmount <= 0L || !ResourceKey.isValid(outputKey) || !this.level.isLoaded(this.targetPos)) {
                return 0L;
            }
            byte kind = ResourceKey.kindOf(outputKey);
            if (kind == ResourceKind.ITEM) {
                ResourceHandler<ItemResource> itemHandler =
                        this.level.getCapability(Capabilities.Item.BLOCK, this.targetPos, this.accessSide);
                ItemResource target = this.variants.getItemResource(outputKey);
                if (itemHandler == null || target == null || target.isEmpty()) {
                    return 0L;
                }
                return extractItems(itemHandler, target, maxAmount);
            }
            if (kind == ResourceKind.FLUID) {
                ResourceHandler<FluidResource> fluidHandler =
                        this.level.getCapability(Capabilities.Fluid.BLOCK, this.targetPos, this.accessSide);
                FluidResource target = this.variants.getFluidResource(outputKey);
                if (fluidHandler == null || target == null || target.isEmpty()) {
                    return 0L;
                }
                return extractFluids(fluidHandler, target, maxAmount);
            }
            return 0L;
        }

        private static long extractItems(
                ResourceHandler<ItemResource> handler,
                ItemResource target,
                long maxAmount
        ) {
            long remaining = maxAmount;
            long totalExtracted = 0L;
            try (Transaction tx = Transaction.openRoot()) {
                for (int i = 0; i < handler.size() && remaining > 0L; i++) {
                    ItemResource slotRes = handler.getResource(i);
                    if (slotRes.isEmpty() || !slotRes.equals(target)) {
                        continue;
                    }
                    long available = handler.getAmountAsLong(i);
                    int toPull = (int) Math.min(Integer.MAX_VALUE, Math.min(remaining, available));
                    if (toPull <= 0) {
                        continue;
                    }
                    int pulled = handler.extract(i, slotRes, toPull, tx);
                    if (pulled > 0) {
                        totalExtracted += pulled;
                        remaining -= pulled;
                    }
                }
                if (totalExtracted > 0L) {
                    tx.commit();
                }
            }
            return totalExtracted;
        }

        private static long extractFluids(
                ResourceHandler<FluidResource> handler,
                FluidResource target,
                long maxAmount
        ) {
            long remaining = maxAmount;
            long totalExtracted = 0L;
            try (Transaction tx = Transaction.openRoot()) {
                for (int i = 0; i < handler.size() && remaining > 0L; i++) {
                    FluidResource slotRes = handler.getResource(i);
                    if (slotRes.isEmpty() || !slotRes.equals(target)) {
                        continue;
                    }
                    long available = handler.getAmountAsLong(i);
                    int toPull = (int) Math.min(Integer.MAX_VALUE, Math.min(remaining, available));
                    if (toPull <= 0) {
                        continue;
                    }
                    int pulled = handler.extract(i, slotRes, toPull, tx);
                    if (pulled > 0) {
                        totalExtracted += pulled;
                        remaining -= pulled;
                    }
                }
                if (totalExtracted > 0L) {
                    tx.commit();
                }
            }
            return totalExtracted;
        }
    }

    private final Map<DispatchKey, PendingDispatch> pending = new LinkedHashMap<>();

    /**
     * Convenience queue entry resolving {@code nodeIndex}, {@code finalRootNode}, and
     * {@link RecipeEntry} directly from {@code netState}.
     */
    public boolean enqueueDispatch(
            long networkId,
            long jobId,
            long gateId,
            int recipeId,
            int batches,
            @Nullable NetworkState netState
    ) {
        if (netState == null) {
            return false;
        }
        CraftingJobSlot slot = netState.getCraftingJobManager().getSlotByJobId(jobId);
        RecipeEntry entry = netState.getRecipeTable().getRecipeById(recipeId);
        if (slot == null || entry == null) {
            return false;
        }
        CompiledCraftingPlan plan = slot.getPlan();
        int nodeIndex = slot.getCurrentNodeIndex();
        boolean finalRootNode = (plan != null && nodeIndex == plan.getNodeCount() - 1);
        return enqueueDispatch(networkId, jobId, gateId, recipeId, batches, nodeIndex, finalRootNode, entry, plan);
    }

    /**
     * Queues an external node dispatch for 2-phase atomic injection and output polling.
     */
    public boolean enqueueDispatch(
            long networkId,
            long jobId,
            long gateId,
            int recipeId,
            int batches,
            int nodeIndex,
            boolean finalRootNode,
            RecipeEntry entry
    ) {
        return enqueueDispatch(networkId, jobId, gateId, recipeId, batches, nodeIndex, finalRootNode, entry, null);
    }

    /**
     * Queues an external node dispatch, resolving any tag-alternative input keys against the
     * compiled plan's concrete raw/intermediate keys when available.
     */
    public boolean enqueueDispatch(
            long networkId,
            long jobId,
            long gateId,
            int recipeId,
            int batches,
            int nodeIndex,
            boolean finalRootNode,
            RecipeEntry entry,
            @Nullable CompiledCraftingPlan plan
    ) {
        if (jobId <= 0L || gateId <= 0L || batches <= 0 || entry == null) {
            return false;
        }
        DispatchKey key = new DispatchKey(networkId, jobId, nodeIndex);
        if (this.pending.containsKey(key)) {
            return true;
        }

        int inCount = entry.getInputCount();
        long[] scaledKeys = new long[inCount];
        long[] scaledAmounts = new long[inCount];
        for (int i = 0; i < inCount; i++) {
            scaledAmounts[i] = saturatingMultiply(entry.getInputAmountAt(i), batches);
            scaledKeys[i] = resolveConcreteDispatchInputKey(entry, i, scaledAmounts[i], nodeIndex, plan);
        }
        long expectedOut = saturatingMultiply(entry.getOutputAmount(), batches);

        this.pending.put(key, new PendingDispatch(
                key,
                gateId,
                recipeId,
                batches,
                finalRootNode,
                scaledKeys,
                scaledAmounts,
                entry.getOutputKey(),
                expectedOut
        ));
        return true;
    }

    private static long resolveConcreteDispatchInputKey(
            RecipeEntry entry,
            int inputIndex,
            long requiredAmount,
            int nodeIndex,
            @Nullable CompiledCraftingPlan plan
    ) {
        long primary = entry.getInputKeyAt(inputIndex);
        if (plan == null || !entry.hasInputAlternatives() || entry.getInputAlternativeCount(inputIndex) <= 1) {
            return primary;
        }
        int altCount = entry.getInputAlternativeCount(inputIndex);
        // Prefer an alternative explicitly produced by an earlier prerequisite node or reserved in rawInputKeys.
        for (int a = 0; a < altCount; a++) {
            long cand = entry.getInputAlternativeKey(inputIndex, a);
            for (int n = 0; n < Math.min(nodeIndex, plan.getNodeCount()); n++) {
                if (plan.getNodeOutputKey(n) == cand) {
                    return cand;
                }
            }
            for (int r = 0; r < plan.getRawInputCount(); r++) {
                if (plan.getRawInputKey(r) == cand && plan.getRawInputRequired(r) >= requiredAmount) {
                    return cand;
                }
            }
        }
        for (int a = 0; a < altCount; a++) {
            long cand = entry.getInputAlternativeKey(inputIndex, a);
            for (int r = 0; r < plan.getRawInputCount(); r++) {
                if (plan.getRawInputKey(r) == cand && plan.getRawInputRequired(r) > 0L) {
                    return cand;
                }
            }
        }
        return primary;
    }

    /**
     * Polls pending dispatches every {@link #POLL_INTERVAL_TICKS} ticks with zero idle overhead.
     *
     * @return the number of dispatches completed and acknowledged via {@code resultCallback}
     */
    public int tick(
            long gameTick,
            LongFunction<@Nullable MachineIoTarget> targetByGateId,
            LongFunction<@Nullable StoragePool> storageByNetworkId,
            ResultCallback resultCallback
    ) {
        if (this.pending.isEmpty()) {
            return 0;
        }
        if ((gameTick % POLL_INTERVAL_TICKS) != 0L) {
            return 0;
        }
        return pollNow(targetByGateId, storageByNetworkId, resultCallback);
    }

    /**
     * Runs one immediate polling pass across all queued dispatches (also ideal for unit tests).
     *
     * @return the number of dispatches completed and acknowledged via {@code resultCallback}
     */
    public int pollNow(
            LongFunction<@Nullable MachineIoTarget> targetByGateId,
            LongFunction<@Nullable StoragePool> storageByNetworkId,
            ResultCallback resultCallback
    ) {
        if (this.pending.isEmpty()) {
            return 0;
        }
        int completed = 0;
        Iterator<PendingDispatch> it = this.pending.values().iterator();
        while (it.hasNext()) {
            PendingDispatch d = it.next();

            if (d.resultPendingOffer) {
                if (resultCallback.emitExternalNodeResult(
                        d.key.networkId(), d.key.jobId(), d.batches, d.finalRootNode)) {
                    it.remove();
                    completed++;
                }
                continue;
            }

            MachineIoTarget target = targetByGateId.apply(d.gateId);
            if (target == null || !target.isLoaded()) {
                continue;
            }

            if (!d.inputsInjected) {
                // Phase 1: simulate full insert of ALL inputs before committing anything.
                if (!target.simulateInsertAll(d.scaledInputKeys, d.scaledInputAmounts)) {
                    continue;
                }
                // Phase 2: commit atomically.
                if (!target.commitInsertAll(d.scaledInputKeys, d.scaledInputAmounts)) {
                    continue;
                }
                d.inputsInjected = true;
            }

            long remaining = d.expectedOutputAmount - d.extractedOutputAmount;
            if (remaining > 0L) {
                if (d.finalRootNode) {
                    StoragePool storage = storageByNetworkId.apply(d.key.networkId());
                    if (storage == null) {
                        continue;
                    }
                    long freeSpace = storage.insert(d.outputKey, remaining, true);
                    long toExtract = Math.min(remaining, freeSpace);
                    if (toExtract > 0L) {
                        long extracted = target.extractMatchingOutput(d.outputKey, toExtract);
                        if (extracted > 0L) {
                            long deposited = storage.insert(d.outputKey, extracted, false);
                            d.extractedOutputAmount += deposited;
                            if (deposited < extracted) {
                                BeyondStorageMod.LOGGER.warn(
                                        "External dispatch storage accepted {} of {} for job {} key {}",
                                        deposited, extracted, d.key.jobId(), d.outputKey
                                );
                            }
                        }
                    }
                } else {
                    // Intermediate DAG node: extract physically into job pipeline WITHOUT
                    // depositing into StoragePool so outputs are never double-deposited.
                    long extracted = target.extractMatchingOutput(d.outputKey, remaining);
                    if (extracted > 0L) {
                        d.intermediateBufferAmount += extracted;
                        d.extractedOutputAmount += extracted;
                    }
                }
            }

            if (d.extractedOutputAmount >= d.expectedOutputAmount) {
                d.resultPendingOffer = true;
                if (resultCallback.emitExternalNodeResult(
                        d.key.networkId(), d.key.jobId(), d.batches, d.finalRootNode)) {
                    it.remove();
                    completed++;
                }
            }
        }
        return completed;
    }

    /**
     * Removes all pending dispatches belonging to a cancelled job.
     */
    public int onJobCancelled(long networkId, long jobId) {
        if (this.pending.isEmpty()) {
            return 0;
        }
        int removed = 0;
        Iterator<PendingDispatch> it = this.pending.values().iterator();
        while (it.hasNext()) {
            PendingDispatch d = it.next();
            if (d.key.networkId() == networkId && d.key.jobId() == jobId) {
                it.remove();
                removed++;
            }
        }
        return removed;
    }

    /**
     * Removes all pending dispatches targeting a removed gate and triggers {@code failureCallback}
     * so the worker can invoke {@code CraftingJobManager#onExternalNodeFailed} and roll back escrow.
     */
    public int onGateRemoved(long networkId, long gateId, @Nullable FailureCallback failureCallback) {
        if (this.pending.isEmpty()) {
            return 0;
        }
        List<DispatchKey> failed = new ArrayList<>();
        Iterator<PendingDispatch> it = this.pending.values().iterator();
        while (it.hasNext()) {
            PendingDispatch d = it.next();
            if (d.gateId == gateId && (networkId <= 0L || d.key.networkId() == networkId)) {
                failed.add(d.key);
                it.remove();
            }
        }
        if (failureCallback != null) {
            for (DispatchKey key : failed) {
                failureCallback.onExternalNodeFailed(key.networkId(), key.jobId());
            }
        }
        return failed.size();
    }

    public void clearAll() {
        this.pending.clear();
    }

    public int getPendingCount() {
        return this.pending.size();
    }

    public boolean hasPendingDispatch(long networkId, long jobId) {
        for (DispatchKey key : this.pending.keySet()) {
            if (key.networkId() == networkId && key.jobId() == jobId) {
                return true;
            }
        }
        return false;
    }

    public List<DispatchSnapshot> snapshotPending() {
        if (this.pending.isEmpty()) {
            return List.of();
        }
        List<DispatchSnapshot> out = new ArrayList<>(this.pending.size());
        for (PendingDispatch d : this.pending.values()) {
            out.add(d.toSnapshot());
        }
        return out;
    }

    private static long saturatingMultiply(long a, long b) {
        if (a <= 0L || b <= 0L) {
            return 0L;
        }
        return (a > Long.MAX_VALUE / b) ? Long.MAX_VALUE : (a * b);
    }
}

package de.mts.beyondstorage.neoforge.benchmark;

import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

import java.util.Objects;

/**
 * Pure, FML-free transaction-safe capability transfer tracker for {@code creative_item_pool} and
 * {@code creative_item_drain}.
 *
 * <p>Uses NeoForge's {@link SnapshotJournal} so simulated, aborted, or rolled-back nested
 * transactions never consume per-tick rate caps or pollute {@link ThroughputRingBuffer}.
 */
public final class BenchmarkCapabilityTracker {
    private final ThroughputRingBuffer throughput;
    private int transferredThisTick;
    private int committedThisTick;

    private final SnapshotJournal<Integer> journal = new SnapshotJournal<>() {
        @Override
        protected Integer createSnapshot() {
            return BenchmarkCapabilityTracker.this.transferredThisTick;
        }

        @Override
        protected void revertToSnapshot(Integer snapshot) {
            BenchmarkCapabilityTracker.this.transferredThisTick = snapshot;
        }

        @Override
        protected void onRootCommit(Integer originalState) {
            int delta = BenchmarkCapabilityTracker.this.transferredThisTick - originalState;
            if (delta > 0) {
                BenchmarkCapabilityTracker.this.throughput.recordTransfer(delta);
                BenchmarkCapabilityTracker.this.committedThisTick += delta;
            }
        }
    };

    public BenchmarkCapabilityTracker(ThroughputRingBuffer throughput) {
        this.throughput = Objects.requireNonNull(throughput, "throughput");
    }

    /**
     * Attempts a transaction-scoped transfer against this benchmark endpoint.
     */
    public int tryTransfer(
            boolean hasFilter,
            boolean resourceMatchesFilter,
            boolean isPoolSource,
            int requestedAmount,
            int maxItemsPerTick,
            TransactionContext transaction
    ) {
        if (requestedAmount <= 0) {
            return 0;
        }
        if (isPoolSource) {
            if (!hasFilter || !resourceMatchesFilter) {
                return 0;
            }
        } else {
            if (hasFilter && !resourceMatchesFilter) {
                return 0;
            }
        }
        int remaining = (maxItemsPerTick > 0)
                ? Math.max(0, maxItemsPerTick - this.transferredThisTick)
                : requestedAmount;
        int actual = Math.min(requestedAmount, remaining);
        if (actual <= 0) {
            return 0;
        }
        this.journal.updateSnapshots(transaction);
        this.transferredThisTick += actual;
        return actual;
    }

    /**
     * Returns the committed capability transfer count for the finished tick and resets counters.
     */
    public int consumeCommittedThisTickAndReset() {
        int committed = this.committedThisTick;
        this.transferredThisTick = 0;
        this.committedThisTick = 0;
        return committed;
    }

    public int getTransferredThisTick() {
        return this.transferredThisTick;
    }

    public int getCommittedThisTick() {
        return this.committedThisTick;
    }
}

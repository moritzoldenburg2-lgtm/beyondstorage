package de.mts.beyondstorage.core.network;

import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePool;

/**
 * Four-slot {@code condensate_extractor} network node operating directly against the
 * {@link StoragePool} and {@link BandwidthPool} with zero heap allocations per batch.
 */
public final class ExtractorNode {
    public static final int SLOT_COUNT = 4;
    public static final int MAX_INPUTS_PER_SLOT = 3;

    private final long nodeId;
    private final boolean[] slotInstalled = new boolean[SLOT_COUNT];
    private final long[] outputResourceKey = new long[SLOT_COUNT];
    private final long[] outputMbPerBatch = new long[SLOT_COUNT];
    private final long[] inputResourceKeys = new long[SLOT_COUNT * MAX_INPUTS_PER_SLOT];
    private final long[] inputAmountsPerBatch = new long[SLOT_COUNT * MAX_INPUTS_PER_SLOT];
    private final int[] fePerTick = new int[SLOT_COUNT];
    private final byte[] slotStatus = new byte[SLOT_COUNT];

    private long topologyRevision;
    private boolean lastBatchMutated;

    public ExtractorNode(long nodeId) {
        this.nodeId = nodeId;
    }

    public void configureSlot(
            int slot,
            long outputKey,
            long outputMbPerBatch,
            long inputKey,
            long inputAmountPerBatch,
            int fePerTick
    ) {
        configureSlot(
                slot,
                outputKey,
                outputMbPerBatch,
                inputKey,
                inputAmountPerBatch,
                ResourceKey.EMPTY,
                0L,
                ResourceKey.EMPTY,
                0L,
                fePerTick
        );
    }

    public void configureSlot(
            int slot,
            long outputKey,
            long outputMbPerBatch,
            long in0Key,
            long in0Amt,
            long in1Key,
            long in1Amt,
            long in2Key,
            long in2Amt,
            int fePerTick
    ) {
        validateSlotIndex(slot);
        if (!ResourceKey.isValid(outputKey)) {
            throw new IllegalArgumentException("Invalid outputKey: " + outputKey);
        }
        if (outputMbPerBatch <= 0L) {
            throw new IllegalArgumentException("outputMbPerBatch must be > 0: " + outputMbPerBatch);
        }
        if (fePerTick < 0) {
            throw new IllegalArgumentException("fePerTick must be >= 0: " + fePerTick);
        }
        validateInputPair(0, in0Key, in0Amt);
        validateInputPair(1, in1Key, in1Amt);
        validateInputPair(2, in2Key, in2Amt);

        int base = slot * MAX_INPUTS_PER_SLOT;
        this.slotInstalled[slot] = true;
        this.outputResourceKey[slot] = outputKey;
        this.outputMbPerBatch[slot] = outputMbPerBatch;
        this.inputResourceKeys[base] = in0Key;
        this.inputAmountsPerBatch[base] = in0Amt;
        this.inputResourceKeys[base + 1] = in1Key;
        this.inputAmountsPerBatch[base + 1] = in1Amt;
        this.inputResourceKeys[base + 2] = in2Key;
        this.inputAmountsPerBatch[base + 2] = in2Amt;
        this.fePerTick[slot] = fePerTick;
        this.slotStatus[slot] = ExtractorSlotStatus.OK;
        this.topologyRevision++;
    }

    public void configureCondensateSlot(int slot, long outputKey, long outputMbPerBatch, int fePerTick) {
        configureSlot(slot, outputKey, outputMbPerBatch, ResourceKey.EMPTY, 0L, fePerTick);
    }

    public void clearSlot(int slot) {
        validateSlotIndex(slot);
        if (!this.slotInstalled[slot]) {
            return;
        }
        int base = slot * MAX_INPUTS_PER_SLOT;
        this.slotInstalled[slot] = false;
        this.outputResourceKey[slot] = ResourceKey.EMPTY;
        this.outputMbPerBatch[slot] = 0L;
        for (int j = 0; j < MAX_INPUTS_PER_SLOT; j++) {
            this.inputResourceKeys[base + j] = ResourceKey.EMPTY;
            this.inputAmountsPerBatch[base + j] = 0L;
        }
        this.fePerTick[slot] = 0;
        this.slotStatus[slot] = ExtractorSlotStatus.EMPTY;
        this.topologyRevision++;
    }

    public int getTotalFePerTick() {
        int total = 0;
        for (int i = 0; i < SLOT_COUNT; i++) {
            if (this.slotInstalled[i]) {
                total += this.fePerTick[i];
            }
        }
        return total;
    }

    /**
     * Executes one 20-tick extraction batch across all 4 slots without allocating heap memory.
     */
    public void executeBatch(StoragePool pool, BandwidthPool bandwidthPool, boolean powered) {
        boolean mutated = false;
        for (int i = 0; i < SLOT_COUNT; i++) {
            if (!this.slotInstalled[i]) {
                mutated |= setStatus(i, ExtractorSlotStatus.EMPTY);
                continue;
            }
            if (!powered) {
                mutated |= setStatus(i, ExtractorSlotStatus.UNPOWERED);
                continue;
            }

            long outKey = this.outputResourceKey[i];
            long batchOut = this.outputMbPerBatch[i];
            int base = i * MAX_INPUTS_PER_SLOT;

            long k0 = this.inputResourceKeys[base];
            long b0 = this.inputAmountsPerBatch[base];
            long k1 = this.inputResourceKeys[base + 1];
            long b1 = this.inputAmountsPerBatch[base + 1];
            long k2 = this.inputResourceKeys[base + 2];
            long b2 = this.inputAmountsPerBatch[base + 2];

            // Deduplicate identical input keys in local registers so simulated extract never double-counts stock.
            if (k1 != ResourceKey.EMPTY && k1 == k0) {
                b0 = saturatingAdd(b0, b1);
                k1 = ResourceKey.EMPTY;
                b1 = 0L;
            }
            if (k2 != ResourceKey.EMPTY && k2 == k0) {
                b0 = saturatingAdd(b0, b2);
                k2 = ResourceKey.EMPTY;
                b2 = 0L;
            } else if (k2 != ResourceKey.EMPTY && k2 == k1) {
                b1 = saturatingAdd(b1, b2);
                k2 = ResourceKey.EMPTY;
                b2 = 0L;
            }

            boolean h0 = (k0 != ResourceKey.EMPTY && b0 > 0L);
            boolean h1 = (k1 != ResourceKey.EMPTY && b1 > 0L);
            boolean h2 = (k2 != ResourceKey.EMPTY && b2 > 0L);
            boolean anyInput = h0 || h1 || h2;

            long maxOutFromInput = batchOut;
            if (h0) {
                long avail0 = pool.extract(k0, b0, true);
                long maxOut0 = scaleFloor(batchOut, avail0, b0);
                if (avail0 <= 0L || maxOut0 <= 0L) {
                    mutated |= setStatus(i, ExtractorSlotStatus.MISSING_INPUT);
                    continue;
                }
                if (maxOut0 < maxOutFromInput) {
                    maxOutFromInput = maxOut0;
                }
            }
            if (h1) {
                long avail1 = pool.extract(k1, b1, true);
                long maxOut1 = scaleFloor(batchOut, avail1, b1);
                if (avail1 <= 0L || maxOut1 <= 0L) {
                    mutated |= setStatus(i, ExtractorSlotStatus.MISSING_INPUT);
                    continue;
                }
                if (maxOut1 < maxOutFromInput) {
                    maxOutFromInput = maxOut1;
                }
            }
            if (h2) {
                long avail2 = pool.extract(k2, b2, true);
                long maxOut2 = scaleFloor(batchOut, avail2, b2);
                if (avail2 <= 0L || maxOut2 <= 0L) {
                    mutated |= setStatus(i, ExtractorSlotStatus.MISSING_INPUT);
                    continue;
                }
                if (maxOut2 < maxOutFromInput) {
                    maxOutFromInput = maxOut2;
                }
            }

            long freeOut = pool.insert(outKey, batchOut, true);
            if (freeOut <= 0L) {
                mutated |= setStatus(i, ExtractorSlotStatus.STORAGE_FULL);
                continue;
            }

            long maxOutput = anyInput ? Math.min(freeOut, maxOutFromInput) : freeOut;
            long req0 = h0 ? scaleCeil(maxOutput, b0, batchOut) : 0L;
            long req1 = h1 ? scaleCeil(maxOutput, b1, batchOut) : 0L;
            long req2 = h2 ? scaleCeil(maxOutput, b2, batchOut) : 0L;

            byte outKind = ResourceKey.kindOf(outKey);
            byte kind0 = h0 ? ResourceKey.kindOf(k0) : 0;
            byte kind1 = h1 ? ResourceKey.kindOf(k1) : 0;
            byte kind2 = h2 ? ResourceKey.kindOf(k2) : 0;

            long totalUnits = ResourceKind.bandwidthUnitsFor(outKind, maxOutput);
            if (h0) {
                totalUnits = saturatingAdd(totalUnits, ResourceKind.bandwidthUnitsFor(kind0, req0));
            }
            if (h1) {
                totalUnits = saturatingAdd(totalUnits, ResourceKind.bandwidthUnitsFor(kind1, req1));
            }
            if (h2) {
                totalUnits = saturatingAdd(totalUnits, ResourceKind.bandwidthUnitsFor(kind2, req2));
            }

            long availableUnits = bandwidthPool.consumeUpTo(totalUnits);
            if (availableUnits <= 0L) {
                mutated |= setStatus(i, ExtractorSlotStatus.BANDWIDTH_SCALED);
                continue;
            }

            if (availableUnits >= totalUnits) {
                if (h0) {
                    pool.extract(k0, req0, false);
                }
                if (h1) {
                    pool.extract(k1, req1, false);
                }
                if (h2) {
                    pool.extract(k2, req2, false);
                }
                pool.insert(outKey, maxOutput, false);
                mutated = true;
                setStatus(i, ExtractorSlotStatus.OK);
                continue;
            }

            // Partial bandwidth: scale all inputs + output proportionally without ever producing free output.
            long actualOut = scaleFloor(maxOutput, availableUnits, totalUnits);
            long usedBw = (actualOut > 0L)
                    ? computeTotalBw(outKind, actualOut, h0, kind0, b0, h1, kind1, b1, h2, kind2, b2, batchOut)
                    : 0L;

            if (actualOut > 0L && usedBw > availableUnits) {
                long lo = 0L;
                long hi = actualOut - 1L;
                long bestOut = 0L;
                long bestBw = 0L;
                while (lo <= hi) {
                    long mid = lo + ((hi - lo) >>> 1);
                    if (mid == 0L) {
                        lo = 1L;
                        continue;
                    }
                    long midBw = computeTotalBw(outKind, mid, h0, kind0, b0, h1, kind1, b1, h2, kind2, b2, batchOut);
                    if (midBw <= availableUnits) {
                        bestOut = mid;
                        bestBw = midBw;
                        lo = mid + 1L;
                    } else {
                        hi = mid - 1L;
                    }
                }
                actualOut = bestOut;
                usedBw = bestBw;
            }

            if (actualOut <= 0L) {
                bandwidthPool.refund(availableUnits);
                mutated |= setStatus(i, ExtractorSlotStatus.BANDWIDTH_SCALED);
                continue;
            }

            long act0 = h0 ? scaleCeil(actualOut, b0, batchOut) : 0L;
            long act1 = h1 ? scaleCeil(actualOut, b1, batchOut) : 0L;
            long act2 = h2 ? scaleCeil(actualOut, b2, batchOut) : 0L;

            bandwidthPool.refund(availableUnits - usedBw);
            if (h0) {
                pool.extract(k0, act0, false);
            }
            if (h1) {
                pool.extract(k1, act1, false);
            }
            if (h2) {
                pool.extract(k2, act2, false);
            }
            pool.insert(outKey, actualOut, false);
            mutated = true;
            setStatus(i, ExtractorSlotStatus.BANDWIDTH_SCALED);
        }
        this.lastBatchMutated = mutated;
    }

    private static long computeTotalBw(
            byte outKind,
            long outAmount,
            boolean h0,
            byte kind0,
            long b0,
            boolean h1,
            byte kind1,
            long b1,
            boolean h2,
            byte kind2,
            long b2,
            long batchOut
    ) {
        long bw = ResourceKind.bandwidthUnitsFor(outKind, outAmount);
        if (h0) {
            bw = saturatingAdd(bw, ResourceKind.bandwidthUnitsFor(kind0, scaleCeil(outAmount, b0, batchOut)));
        }
        if (h1) {
            bw = saturatingAdd(bw, ResourceKind.bandwidthUnitsFor(kind1, scaleCeil(outAmount, b1, batchOut)));
        }
        if (h2) {
            bw = saturatingAdd(bw, ResourceKind.bandwidthUnitsFor(kind2, scaleCeil(outAmount, b2, batchOut)));
        }
        return bw;
    }

    public long getNodeId() {
        return this.nodeId;
    }

    public boolean isSlotInstalled(int slot) {
        validateSlotIndex(slot);
        return this.slotInstalled[slot];
    }

    public byte getSlotStatus(int slot) {
        validateSlotIndex(slot);
        return this.slotStatus[slot];
    }

    public long getOutputResourceKey(int slot) {
        validateSlotIndex(slot);
        return this.outputResourceKey[slot];
    }

    public long getOutputMbPerBatch(int slot) {
        validateSlotIndex(slot);
        return this.outputMbPerBatch[slot];
    }

    public long getInputResourceKey(int slot) {
        return getInputResourceKey(slot, 0);
    }

    public long getInputResourceKey(int slot, int inputIndex) {
        validateSlotIndex(slot);
        validateInputIndex(inputIndex);
        return this.inputResourceKeys[slot * MAX_INPUTS_PER_SLOT + inputIndex];
    }

    public long getInputAmountPerBatch(int slot) {
        return getInputAmountPerBatch(slot, 0);
    }

    public long getInputAmountPerBatch(int slot, int inputIndex) {
        validateSlotIndex(slot);
        validateInputIndex(inputIndex);
        return this.inputAmountsPerBatch[slot * MAX_INPUTS_PER_SLOT + inputIndex];
    }

    public int getSlotFePerTick(int slot) {
        validateSlotIndex(slot);
        return this.fePerTick[slot];
    }

    public long getTopologyRevision() {
        return this.topologyRevision;
    }

    boolean wasLastBatchMutated() {
        return this.lastBatchMutated;
    }

    private boolean setStatus(int slot, byte status) {
        if (this.slotStatus[slot] == status) {
            return false;
        }
        this.slotStatus[slot] = status;
        return true;
    }

    private static void validateSlotIndex(int slot) {
        if (slot < 0 || slot >= SLOT_COUNT) {
            throw new IllegalArgumentException("slot must be in 0.." + (SLOT_COUNT - 1) + ": " + slot);
        }
    }

    private static void validateInputIndex(int inputIndex) {
        if (inputIndex < 0 || inputIndex >= MAX_INPUTS_PER_SLOT) {
            throw new IllegalArgumentException(
                    "inputIndex must be in 0.." + (MAX_INPUTS_PER_SLOT - 1) + ": " + inputIndex
            );
        }
    }

    private static void validateInputPair(int inputIndex, long inputKey, long inputAmountPerBatch) {
        if (inputKey == ResourceKey.EMPTY) {
            if (inputAmountPerBatch != 0L) {
                throw new IllegalArgumentException(
                        "inputAmountPerBatch[" + inputIndex + "] must be 0 when inputKey is EMPTY"
                );
            }
        } else {
            if (!ResourceKey.isValid(inputKey)) {
                throw new IllegalArgumentException("Invalid inputKey[" + inputIndex + "]: " + inputKey);
            }
            if (inputAmountPerBatch <= 0L) {
                throw new IllegalArgumentException(
                        "inputAmountPerBatch[" + inputIndex + "] must be > 0 when inputKey is set"
                );
            }
        }
    }

    private static long saturatingAdd(long a, long b) {
        long sum = a + b;
        return (sum < 0L) ? Long.MAX_VALUE : sum;
    }

    private static long scaleFloor(long a, long b, long divisor) {
        return mulDivUnsigned(a, b, divisor, false);
    }

    private static long scaleCeil(long a, long b, long divisor) {
        return mulDivUnsigned(a, b, divisor, true);
    }

    /**
     * Exact allocation-free floor/ceil((a * b) / divisor) for non-negative {@code long} values.
     */
    private static long mulDivUnsigned(long a, long b, long divisor, boolean roundUp) {
        if (a <= 0L || b <= 0L) {
            return 0L;
        }
        if (a <= Long.MAX_VALUE / b) {
            long prod = a * b;
            long q = prod / divisor;
            if (roundUp && (prod % divisor != 0L) && q < Long.MAX_VALUE) {
                return q + 1L;
            }
            return q;
        }
        long hi = Math.unsignedMultiplyHigh(a, b);
        long lo = a * b;
        if (Long.compareUnsigned(hi, divisor) >= 0) {
            return Long.MAX_VALUE;
        }
        long rem = hi;
        long quot = 0L;
        for (int i = 0; i < 64; i++) {
            boolean remTopBit = (rem < 0L);
            rem = (rem << 1) | ((lo >>> (63 - i)) & 1L);
            quot <<= 1;
            if (remTopBit || Long.compareUnsigned(rem, divisor) >= 0) {
                rem -= divisor;
                quot |= 1L;
            }
        }
        if (quot < 0L) {
            return Long.MAX_VALUE;
        }
        if (roundUp && rem != 0L && quot < Long.MAX_VALUE) {
            return quot + 1L;
        }
        return quot;
    }
}

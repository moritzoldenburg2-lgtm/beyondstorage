package de.mts.beyondstorage.core.concurrency;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.Objects;

abstract class RingPad0 {
    long p01, p02, p03, p04, p05, p06, p07;
}

abstract class RingProducerFields extends RingPad0 {
    long tail;
    long headCache;
}

abstract class RingPad1 extends RingProducerFields {
    long p11, p12, p13, p14, p15, p16, p17;
}

abstract class RingConsumerFields extends RingPad1 {
    long head;
    long tailCache;
}

abstract class RingPad2 extends RingConsumerFields {
    long p21, p22, p23, p24, p25, p26, p27;
}

/**
 * Lock-free, zero-allocation single-producer / single-consumer (SPSC) ring buffer for crossing
 * the Main-Thread &lt;-&gt; Worker-Thread boundary.
 *
 * <p>Uses class-hierarchy cache-line padding to eliminate false sharing between {@code tail}
 * (producer) and {@code head} (consumer), and {@link VarHandle} acquire/release memory ordering
 * over parallel primitive payload arrays.
 */
public final class BridgeCommandRingBuffer extends RingPad2 {
    public static final int DEFAULT_CAPACITY = 1024;
    public static final int MIN_CAPACITY = 16;

    private static final VarHandle TAIL_VH;
    private static final VarHandle HEAD_VH;

    static {
        try {
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            TAIL_VH = lookup.findVarHandle(RingProducerFields.class, "tail", long.class);
            HEAD_VH = lookup.findVarHandle(RingConsumerFields.class, "head", long.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private final int capacity;
    private final int mask;

    private final byte[] opCodes;
    private final long[] networkIds;
    private final long[] arg0;
    private final long[] arg1;
    private final long[] arg2;
    private final int[] flags;

    public BridgeCommandRingBuffer() {
        this(DEFAULT_CAPACITY);
    }

    public BridgeCommandRingBuffer(int capacity) {
        if (capacity < MIN_CAPACITY || Integer.bitCount(capacity) != 1) {
            throw new IllegalArgumentException(
                    "capacity must be a power of two >= " + MIN_CAPACITY + ": " + capacity);
        }
        this.capacity = capacity;
        this.mask = capacity - 1;
        this.opCodes = new byte[capacity];
        this.networkIds = new long[capacity];
        this.arg0 = new long[capacity];
        this.arg1 = new long[capacity];
        this.arg2 = new long[capacity];
        this.flags = new int[capacity];
    }

    /**
     * Enqueues a command without blocking or allocating.
     *
     * @return {@code true} if accepted, {@code false} if the buffer is currently full
     */
    public boolean tryOffer(byte opCode, long networkId, long a0, long a1, long a2, int flg) {
        long currentTail = (long) TAIL_VH.getOpaque(this);
        if (currentTail - this.headCache >= this.capacity) {
            this.headCache = (long) HEAD_VH.getAcquire(this);
            if (currentTail - this.headCache >= this.capacity) {
                return false;
            }
        }
        int idx = ((int) currentTail) & this.mask;
        this.opCodes[idx] = opCode;
        this.networkIds[idx] = networkId;
        this.arg0[idx] = a0;
        this.arg1[idx] = a1;
        this.arg2[idx] = a2;
        this.flags[idx] = flg;
        TAIL_VH.setRelease(this, currentTail + 1L);
        return true;
    }

    /**
     * Drains up to {@code maxCount} commands in FIFO order without allocating.
     *
     * @return the number of commands drained
     */
    public int drain(CommandConsumer consumer, int maxCount) {
        Objects.requireNonNull(consumer, "consumer");
        if (maxCount <= 0) {
            return 0;
        }
        long currentHead = (long) HEAD_VH.getOpaque(this);
        long available = this.tailCache - currentHead;
        if (available < maxCount) {
            this.tailCache = (long) TAIL_VH.getAcquire(this);
            available = this.tailCache - currentHead;
            if (available <= 0L) {
                return 0;
            }
        }
        int toDrain = (int) Math.min(available, (long) maxCount);
        final byte[] ops = this.opCodes;
        final long[] nets = this.networkIds;
        final long[] a0Arr = this.arg0;
        final long[] a1Arr = this.arg1;
        final long[] a2Arr = this.arg2;
        final int[] flgArr = this.flags;
        final int m = this.mask;

        for (int i = 0; i < toDrain; i++) {
            long seq = currentHead + i;
            int idx = ((int) seq) & m;
            byte op = ops[idx];
            long netId = nets[idx];
            long v0 = a0Arr[idx];
            long v1 = a1Arr[idx];
            long v2 = a2Arr[idx];
            int flg = flgArr[idx];
            HEAD_VH.setRelease(this, seq + 1L);
            consumer.accept(op, netId, v0, v1, v2, flg);
        }
        return toDrain;
    }

    public int size() {
        long h = (long) HEAD_VH.getAcquire(this);
        long t = (long) TAIL_VH.getAcquire(this);
        return (int) Math.clamp(t - h, 0L, this.capacity);
    }

    public int capacity() {
        return this.capacity;
    }

    public boolean isEmpty() {
        return (long) HEAD_VH.getAcquire(this) >= (long) TAIL_VH.getAcquire(this);
    }
}

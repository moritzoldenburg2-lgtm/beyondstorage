package de.mts.beyondstorage.core.concurrency;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BridgeCommandRingBufferTest {
    @Test
    void validatesPowerOfTwoCapacity() {
        assertThrows(IllegalArgumentException.class, () -> new BridgeCommandRingBuffer(0));
        assertThrows(IllegalArgumentException.class, () -> new BridgeCommandRingBuffer(8));
        assertThrows(IllegalArgumentException.class, () -> new BridgeCommandRingBuffer(24));
        BridgeCommandRingBuffer buf = new BridgeCommandRingBuffer(16);
        assertEquals(16, buf.capacity());
        assertTrue(buf.isEmpty());
        assertEquals(0, buf.size());
    }

    @Test
    void fifoOrderWrapAroundFullRejectionAndPartialDrain() {
        BridgeCommandRingBuffer buf = new BridgeCommandRingBuffer(16);

        // Fill completely.
        for (int i = 0; i < 16; i++) {
            assertTrue(buf.tryOffer(BridgeOpCode.STORAGE_INSERT, 100L + i, i, i * 2L, i * 3L, i));
        }
        assertEquals(16, buf.size());
        assertFalse(buf.isEmpty());
        assertFalse(buf.tryOffer(BridgeOpCode.STORAGE_EXTRACT, 999L, 1L, 2L, 3L, 4));

        // Partial drain of 5 items.
        long[] expectedSeq = {0L};
        int drained = buf.drain((op, netId, a0, a1, a2, flg) -> {
            long s = expectedSeq[0]++;
            assertEquals(BridgeOpCode.STORAGE_INSERT, op);
            assertEquals(100L + s, netId);
            assertEquals(s, a0);
            assertEquals(s * 2L, a1);
            assertEquals(s * 3L, a2);
            assertEquals((int) s, flg);
        }, 5);
        assertEquals(5, drained);
        assertEquals(11, buf.size());

        // Enqueue 5 more to exercise wrap-around.
        for (int i = 16; i < 21; i++) {
            assertTrue(buf.tryOffer(BridgeOpCode.STORAGE_EXTRACT, 100L + i, i, i * 2L, i * 3L, i));
        }
        assertEquals(16, buf.size());
        assertFalse(buf.tryOffer(BridgeOpCode.START_CRAFT, 1L, 2L, 3L, 4L, 5));

        // Drain all remaining.
        int rest = buf.drain((op, netId, a0, a1, a2, flg) -> {
            long s = expectedSeq[0]++;
            byte expectedOp = (s < 16) ? BridgeOpCode.STORAGE_INSERT : BridgeOpCode.STORAGE_EXTRACT;
            assertEquals(expectedOp, op);
            assertEquals(100L + s, netId);
            assertEquals(s, a0);
            assertEquals(s * 2L, a1);
            assertEquals(s * 3L, a2);
            assertEquals((int) s, flg);
        }, 64);
        assertEquals(16, rest);
        assertEquals(21L, expectedSeq[0]);
        assertTrue(buf.isEmpty());
        assertEquals(0, buf.size());
        assertEquals(0, buf.drain((op, netId, a0, a1, a2, flg) -> {}, 10));
        assertEquals(0, buf.drain((op, netId, a0, a1, a2, flg) -> {}, 0));
    }

    @Test
    void twoThreadSpscStressTransfers250kCommandsWithExactIntegrity() throws Exception {
        final int totalMessages = 250_000;
        final BridgeCommandRingBuffer buf = new BridgeCommandRingBuffer(256);
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final AtomicLong consumedCount = new AtomicLong();

        Thread producer = new Thread(() -> {
            try {
                for (int seq = 0; seq < totalMessages; seq++) {
                    byte op = (byte) (seq % 10 + 1);
                    long netId = 1_000L + seq;
                    long a0 = seq * 13L + 7L;
                    long a1 = seq * 31L ^ 0x5A5A5A5AL;
                    long a2 = -seq - 1L;
                    int flg = seq ^ 0x12345678;
                    while (!buf.tryOffer(op, netId, a0, a1, a2, flg)) {
                        Thread.onSpinWait();
                    }
                }
            } catch (Throwable t) {
                failure.compareAndSet(null, t);
            }
        }, "spsc-producer");

        Thread consumer = new Thread(() -> {
            try {
                long[] expectedSeq = {0L};
                CommandConsumer verify = (op, netId, a0, a1, a2, flg) -> {
                    int seq = (int) expectedSeq[0]++;
                    if (op != (byte) (seq % 10 + 1)
                            || netId != 1_000L + seq
                            || a0 != seq * 13L + 7L
                            || a1 != (seq * 31L ^ 0x5A5A5A5AL)
                            || a2 != -seq - 1L
                            || flg != (seq ^ 0x12345678)) {
                        throw new AssertionError("Corrupted message at seq=" + seq);
                    }
                };
                while (expectedSeq[0] < totalMessages && failure.get() == null) {
                    int drained = buf.drain(verify, 32);
                    if (drained == 0) {
                        Thread.onSpinWait();
                    }
                }
                consumedCount.set(expectedSeq[0]);
            } catch (Throwable t) {
                failure.compareAndSet(null, t);
            }
        }, "spsc-consumer");

        producer.start();
        consumer.start();
        producer.join(10_000L);
        consumer.join(10_000L);

        assertFalse(producer.isAlive(), "Producer did not finish in time");
        assertFalse(consumer.isAlive(), "Consumer did not finish in time");
        assertNull(failure.get());
        assertEquals(totalMessages, consumedCount.get());
        assertTrue(buf.isEmpty());
    }
}

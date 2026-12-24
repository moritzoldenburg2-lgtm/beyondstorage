package de.mts.beyondstorage.core.concurrency;

/**
 * Allocation-free consumer callback invoked when draining commands from {@link BridgeCommandRingBuffer}.
 */
@FunctionalInterface
public interface CommandConsumer {
    void accept(byte opCode, long networkId, long arg0, long arg1, long arg2, int flags);
}

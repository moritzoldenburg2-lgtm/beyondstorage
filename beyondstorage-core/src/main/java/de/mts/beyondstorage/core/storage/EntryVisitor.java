package de.mts.beyondstorage.core.storage;

/**
 * Allocation-free callback for iterating stored {@code (key, amount)} pairs.
 */
@FunctionalInterface
public interface EntryVisitor {
    void accept(long key, long amount);
}

package de.mts.beyondstorage.core.resource;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * Thread-safe bidirectional mapping between {@code (kind, canonicalId)} and packed {@code long}
 * {@link ResourceKey} values.
 *
 * <p>Intended to run at the bridge boundary. Once interned, lookups are lock-free and avoid
 * mutating state. Reverse lookups for dense IDs ({@code < MAX_DENSE_LOCAL_ID}) read a volatile
 * array without boxing {@code long}.
 */
public final class ResourceKeyInterner {
    private static final int NAMESPACE_COUNT = 256;
    private static final int INITIAL_DENSE_CAPACITY = 64;
    private static final int MAX_DENSE_LOCAL_ID = 1 << 20;

    private final AtomicReferenceArray<KindNamespace> namespaces = new AtomicReferenceArray<>(NAMESPACE_COUNT);
    private final AtomicInteger totalCount = new AtomicInteger();

    @FunctionalInterface
    public interface EntryConsumer {
        void accept(long key, String canonicalId);
    }

    public long intern(byte kind, String canonicalId) {
        if (!ResourceKind.isValid(kind)) {
            throw new IllegalArgumentException("Resource kind must not be 0");
        }
        validateCanonicalId(canonicalId);

        KindNamespace ns = getOrCreateNamespace(kind);
        Long existing = ns.canonicalToKey.get(canonicalId);
        if (existing != null) {
            return existing.longValue();
        }

        synchronized (ns) {
            existing = ns.canonicalToKey.get(canonicalId);
            if (existing != null) {
                return existing.longValue();
            }

            long localId = ns.nextLocalId;
            while (localId <= ResourceKey.MAX_LOCAL_ID && ns.lookupByLocalId(localId) != null) {
                localId++;
            }
            if (localId > ResourceKey.MAX_LOCAL_ID) {
                throw new IllegalStateException("Exhausted 56-bit localId space for resource kind "
                        + ResourceKind.toUnsignedInt(kind));
            }

            long key = ResourceKey.pack(kind, localId);
            ns.storeReverse(localId, canonicalId);
            ns.canonicalToKey.put(canonicalId, key);
            ns.nextLocalId = localId + 1L;
            totalCount.incrementAndGet();
            return key;
        }
    }

    public long getKey(byte kind, String canonicalId) {
        if (!ResourceKind.isValid(kind) || canonicalId == null || canonicalId.isEmpty()) {
            return ResourceKey.EMPTY;
        }
        KindNamespace ns = namespaces.get(ResourceKind.toUnsignedInt(kind));
        if (ns == null) {
            return ResourceKey.EMPTY;
        }
        Long existing = ns.canonicalToKey.get(canonicalId);
        return existing != null ? existing.longValue() : ResourceKey.EMPTY;
    }

    public String getCanonicalId(long key) {
        if (!ResourceKey.isValid(key)) {
            return null;
        }
        KindNamespace ns = namespaces.get(ResourceKind.toUnsignedInt(ResourceKey.kindOf(key)));
        if (ns == null) {
            return null;
        }
        return ns.lookupByLocalId(ResourceKey.localIdOf(key));
    }

    /**
     * Restores an explicit {@code key -> canonicalId} binding (e.g. from {@code SavedData}).
     * Idempotent when called with an identical existing binding; throws on conflicts.
     */
    public void restore(long key, String canonicalId) {
        if (!ResourceKey.isValid(key)) {
            throw new IllegalArgumentException("Invalid ResourceKey: " + key);
        }
        validateCanonicalId(canonicalId);

        byte kind = ResourceKey.kindOf(key);
        long localId = ResourceKey.localIdOf(key);
        KindNamespace ns = getOrCreateNamespace(kind);

        synchronized (ns) {
            Long existingKey = ns.canonicalToKey.get(canonicalId);
            String existingCanonical = ns.lookupByLocalId(localId);

            if (existingKey != null && existingKey.longValue() == key && canonicalId.equals(existingCanonical)) {
                return;
            }
            if (existingKey != null) {
                throw new IllegalArgumentException("Canonical ID '" + canonicalId
                        + "' is already bound to key " + existingKey + ", cannot restore as " + key);
            }
            if (existingCanonical != null) {
                throw new IllegalArgumentException("ResourceKey " + key
                        + " is already bound to canonical ID '" + existingCanonical
                        + "', cannot restore as '" + canonicalId + "'");
            }

            ns.storeReverse(localId, canonicalId);
            ns.canonicalToKey.put(canonicalId, key);
            if (localId >= ns.nextLocalId) {
                ns.nextLocalId = (localId == ResourceKey.MAX_LOCAL_ID)
                        ? ResourceKey.MAX_LOCAL_ID + 1L
                        : localId + 1L;
            }
            totalCount.incrementAndGet();
        }
    }

    /**
     * Deterministically visits every mapping sorted by unsigned {@code kind} ascending and then
     * {@code localId} ascending.
     */
    public void exportAll(EntryConsumer consumer) {
        Objects.requireNonNull(consumer, "consumer");
        for (int unsignedKind = 1; unsignedKind < NAMESPACE_COUNT; unsignedKind++) {
            KindNamespace ns = namespaces.get(unsignedKind);
            if (ns == null) {
                continue;
            }
            synchronized (ns) {
                byte kind = ns.kind;
                String[] dense = ns.denseIdToCanonical;
                for (int i = 1; i < dense.length; i++) {
                    String canonical = dense[i];
                    if (canonical != null) {
                        consumer.accept(ResourceKey.pack(kind, i), canonical);
                    }
                }
                if (!ns.sparseIdToCanonical.isEmpty()) {
                    long[] sparseKeys = new long[ns.sparseIdToCanonical.size()];
                    int idx = 0;
                    for (Long id : ns.sparseIdToCanonical.keySet()) {
                        sparseKeys[idx++] = id.longValue();
                    }
                    Arrays.sort(sparseKeys);
                    for (long id : sparseKeys) {
                        String canonical = ns.sparseIdToCanonical.get(id);
                        if (canonical != null) {
                            consumer.accept(ResourceKey.pack(kind, id), canonical);
                        }
                    }
                }
            }
        }
    }

    public Map<Long, String> snapshot() {
        LinkedHashMap<Long, String> result = new LinkedHashMap<>(Math.max(16, totalCount.get() * 2));
        exportAll(result::put);
        return Collections.unmodifiableMap(result);
    }

    public int size() {
        return totalCount.get();
    }

    public void clear() {
        for (int unsignedKind = 1; unsignedKind < NAMESPACE_COUNT; unsignedKind++) {
            KindNamespace ns = namespaces.get(unsignedKind);
            if (ns != null) {
                synchronized (ns) {
                    int removed = ns.canonicalToKey.size();
                    ns.canonicalToKey.clear();
                    ns.sparseIdToCanonical.clear();
                    ns.denseIdToCanonical = new String[INITIAL_DENSE_CAPACITY];
                    ns.nextLocalId = 1L;
                    if (removed > 0) {
                        totalCount.addAndGet(-removed);
                    }
                }
            }
        }
    }

    private KindNamespace getOrCreateNamespace(byte kind) {
        int index = ResourceKind.toUnsignedInt(kind);
        KindNamespace ns = namespaces.get(index);
        if (ns != null) {
            return ns;
        }
        KindNamespace created = new KindNamespace(kind);
        if (namespaces.compareAndSet(index, null, created)) {
            return created;
        }
        return namespaces.get(index);
    }

    private static void validateCanonicalId(String canonicalId) {
        if (canonicalId == null || canonicalId.isEmpty()) {
            throw new IllegalArgumentException("canonicalId must not be null or empty");
        }
    }

    private static final class KindNamespace {
        final byte kind;
        final ConcurrentHashMap<String, Long> canonicalToKey = new ConcurrentHashMap<>();
        final ConcurrentHashMap<Long, String> sparseIdToCanonical = new ConcurrentHashMap<>();
        volatile String[] denseIdToCanonical = new String[INITIAL_DENSE_CAPACITY];
        long nextLocalId = 1L;

        KindNamespace(byte kind) {
            this.kind = kind;
        }

        String lookupByLocalId(long localId) {
            if (localId < MAX_DENSE_LOCAL_ID) {
                String[] dense = this.denseIdToCanonical;
                int idx = (int) localId;
                return idx < dense.length ? dense[idx] : null;
            }
            return this.sparseIdToCanonical.get(localId);
        }

        void storeReverse(long localId, String canonicalId) {
            if (localId < MAX_DENSE_LOCAL_ID) {
                int idx = (int) localId;
                String[] dense = this.denseIdToCanonical;
                if (idx >= dense.length) {
                    int newLen = dense.length;
                    while (newLen <= idx) {
                        newLen = Math.min(newLen << 1, MAX_DENSE_LOCAL_ID);
                    }
                    dense = Arrays.copyOf(dense, newLen);
                    dense[idx] = canonicalId;
                    this.denseIdToCanonical = dense;
                } else {
                    dense[idx] = canonicalId;
                }
            } else {
                this.sparseIdToCanonical.put(localId, canonicalId);
            }
        }
    }
}

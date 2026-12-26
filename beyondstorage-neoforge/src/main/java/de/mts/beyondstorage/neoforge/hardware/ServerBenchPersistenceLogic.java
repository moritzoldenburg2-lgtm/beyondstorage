package de.mts.beyondstorage.neoforge.hardware;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Pure, registry-free persistence and slot-lifecycle helpers for {@code beyondstorage:server_bench}.
 */
public final class ServerBenchPersistenceLogic {
    public static final int PERSISTED_SLOT_COUNT = ServerBenchEngine.TOTAL_PERSISTED_SLOTS;

    private ServerBenchPersistenceLogic() {
    }

    /**
     * Bench inventory persists inside {@code ServerBenchBlockEntity}; closing the menu must never
     * return or drop slots.
     */
    public static boolean returnsItemsOnMenuClose() {
        return false;
    }

    /**
     * Collects all non-empty slot entries in strict slot order {@code 0..102}.
     */
    public static <T> List<T> collectDrops(List<T> slots, Predicate<T> isEmpty) {
        Objects.requireNonNull(slots, "slots");
        Objects.requireNonNull(isEmpty, "isEmpty");
        int limit = Math.min(slots.size(), PERSISTED_SLOT_COUNT);
        List<T> drops = new ArrayList<>();
        for (int i = 0; i < limit; i++) {
            T entry = slots.get(i);
            if (!isEmpty.test(entry)) {
                drops.add(entry);
            }
        }
        return drops;
    }

    /**
     * Encodes non-empty slots in {@code 0..102} into a sparse slot-index map preserving slot order.
     */
    public static <T> Map<Integer, T> encodeSlots(List<T> slots, Predicate<T> isEmpty) {
        Objects.requireNonNull(slots, "slots");
        Objects.requireNonNull(isEmpty, "isEmpty");
        int limit = Math.min(slots.size(), PERSISTED_SLOT_COUNT);
        Map<Integer, T> encoded = new LinkedHashMap<>();
        for (int i = 0; i < limit; i++) {
            T entry = slots.get(i);
            if (!isEmpty.test(entry)) {
                encoded.put(i, entry);
            }
        }
        return encoded;
    }

    /**
     * Decodes a sparse slot-index map into a fixed-length ({@value #PERSISTED_SLOT_COUNT}) list,
     * filling unspecified slots with {@code empty}.
     */
    public static <T> List<T> decodeSlots(Map<Integer, T> encoded, T empty) {
        Objects.requireNonNull(encoded, "encoded");
        List<T> decoded = new ArrayList<>(PERSISTED_SLOT_COUNT);
        for (int i = 0; i < PERSISTED_SLOT_COUNT; i++) {
            decoded.add(empty);
        }
        for (Map.Entry<Integer, T> entry : encoded.entrySet()) {
            Integer index = entry.getKey();
            T value = entry.getValue();
            if (index != null && index >= 0 && index < PERSISTED_SLOT_COUNT && value != null) {
                decoded.set(index, value);
            }
        }
        return decoded;
    }

    /**
     * Cosmetic bezel slot ({@link ServerBenchEngine#SLOT_BEZEL}) is active exclusively in
     * {@link ServerBenchEngine.BenchMode#SERVER_MODE}.
     */
    public static boolean isBezelSlotActive(ServerBenchEngine.BenchMode mode) {
        return mode == ServerBenchEngine.BenchMode.SERVER_MODE;
    }
}

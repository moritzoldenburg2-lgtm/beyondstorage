package de.mts.beyondstorage.core.hardware;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Validated specification of a chassis riser cage defining its required chassis height and PCIe slots.
 */
public record RiserCageSpec(
        String id,
        int requiredChassisU,
        List<PcieSlotSpec> slots
) {
    private static final List<RiserCageSpec> CANONICAL_SPECS;
    private static final Map<String, RiserCageSpec> CANONICAL_BY_ID;

    static {
        List<RiserCageSpec> specs = List.of(
                build("riser_1u_butterfly_2lp", 1,
                        lpSingle(16), lpSingle(16)),
                build("riser_1u_butterfly_3lp", 1,
                        lpSingle(16), lpSingle(16), lpSingle(8)),
                build("riser_2u_dual_gpu", 2,
                        fhDouble(16), fhDouble(16), lpSingle(8), lpSingle(8)),
                build("riser_2u_quad_io", 2,
                        fhSingle(16), fhSingle(16), fhSingle(16), fhSingle(16),
                        lpSingle(8), lpSingle(8)),
                build("riser_2u_balanced", 2,
                        fhDouble(16),
                        fhSingle(8), fhSingle(8), fhSingle(8),
                        lpSingle(8)),
                build("riser_2u_storage_nvme", 2,
                        fhSingle(16), fhSingle(16), fhSingle(16), fhSingle(16),
                        lpSingle(8)),
                build("riser_2u_octa_lp", 2,
                        lpSingle(8), lpSingle(8), lpSingle(8),
                        lpSingle(8), lpSingle(8), lpSingle(8)),
                build("riser_4u_quad_gpu", 4,
                        fhDouble(16), fhDouble(16), fhDouble(16), fhDouble(16),
                        fhSingle(8), fhSingle(8)),
                build("riser_4u_octa_gpu", 4,
                        fhDouble(16), fhDouble(16), fhDouble(16), fhDouble(16),
                        fhDouble(16), fhDouble(16), fhDouble(16), fhDouble(16)),
                build("riser_4u_max_io", 4,
                        fhSingle(16), fhSingle(16), fhSingle(16), fhSingle(16),
                        fhSingle(16), fhSingle(16), fhSingle(16))
        );
        CANONICAL_SPECS = specs;
        Map<String, RiserCageSpec> byId = new LinkedHashMap<>(specs.size() * 2);
        for (RiserCageSpec spec : specs) {
            byId.put(spec.id(), spec);
        }
        CANONICAL_BY_ID = Map.copyOf(byId);
    }

    public RiserCageSpec {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("RiserCageSpec id must not be null or blank");
        }
        if (requiredChassisU < 1) {
            throw new IllegalArgumentException("requiredChassisU must be >= 1: " + requiredChassisU);
        }
        Objects.requireNonNull(slots, "slots");
        if (slots.isEmpty()) {
            throw new IllegalArgumentException("RiserCageSpec must declare at least one slot: " + id);
        }
        List<PcieSlotSpec> copy = List.copyOf(slots);
        Set<Integer> seenIndices = new HashSet<>(copy.size() * 2);
        for (PcieSlotSpec slot : copy) {
            Objects.requireNonNull(slot, "slot");
            if (!seenIndices.add(slot.slotIndex())) {
                throw new IllegalArgumentException(
                        "Duplicate slotIndex " + slot.slotIndex() + " in riser cage " + id);
            }
        }
        slots = copy;
    }

    /**
     * Returns an immutable list of all 10 canonical riser cage specifications.
     */
    public static List<RiserCageSpec> canonicalSpecs() {
        return CANONICAL_SPECS;
    }

    /**
     * Finds a canonical riser cage specification by exact id, or returns {@code null} if unknown.
     */
    public static RiserCageSpec findCanonical(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        return CANONICAL_BY_ID.get(id);
    }

    private record SlotTemplate(PcieCardHeight maxHeight, PcieSlotWidth maxWidth, int maxLanes) {
    }

    private static SlotTemplate lpSingle(int maxLanes) {
        return new SlotTemplate(PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT, maxLanes);
    }

    private static SlotTemplate fhSingle(int maxLanes) {
        return new SlotTemplate(PcieCardHeight.FULL_HEIGHT, PcieSlotWidth.SINGLE_SLOT, maxLanes);
    }

    private static SlotTemplate fhDouble(int maxLanes) {
        return new SlotTemplate(PcieCardHeight.FULL_HEIGHT, PcieSlotWidth.DOUBLE_SLOT, maxLanes);
    }

    private static RiserCageSpec build(String id, int requiredChassisU, SlotTemplate... templates) {
        List<PcieSlotSpec> slots = new ArrayList<>(templates.length);
        for (int i = 0; i < templates.length; i++) {
            SlotTemplate t = templates[i];
            slots.add(new PcieSlotSpec(i, t.maxHeight(), t.maxWidth(), t.maxLanes()));
        }
        return new RiserCageSpec(id, requiredChassisU, slots);
    }
}

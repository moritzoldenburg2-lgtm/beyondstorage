package de.mts.beyondstorage.neoforge.catalog;

/**
 * The six creative mode tabs for the expanded Beyond Storage hardware catalog.
 * Strictly FML-free so catalog schemas can be inspected and validated headlessly.
 */
public enum CreativeTabId {
    INFRASTRUCTURE("infrastructure", "Beyond Storage: Racks & Chassis", "Beyond Storage: Racks & Gehäuse"),
    CPUS("cpus", "Beyond Storage: CPUs", "Beyond Storage: Prozessoren (CPUs)"),
    MAINBOARDS("mainboards", "Beyond Storage: Mainboards", "Beyond Storage: Mainboards"),
    MEMORY_STORAGE("memory_storage", "Beyond Storage: Memory & Storage", "Beyond Storage: Arbeitsspeicher & Speichermedien"),
    PCIE_EXPANSION("pcie_expansion", "Beyond Storage: PCIe Cards & GPUs", "Beyond Storage: PCIe-Karten & GPUs"),
    NETWORKING("networking", "Beyond Storage: Networking & Cabling", "Beyond Storage: Netzwerk & Verkabelung");

    private final String id;
    private final String enTitle;
    private final String deTitle;
    private final String translationKey;

    CreativeTabId(String id, String enTitle, String deTitle) {
        this.id = id;
        this.enTitle = enTitle;
        this.deTitle = deTitle;
        this.translationKey = "itemGroup.beyondstorage." + id;
    }

    public String id() {
        return this.id;
    }

    public String enTitle() {
        return this.enTitle;
    }

    public String deTitle() {
        return this.deTitle;
    }

    public String translationKey() {
        return this.translationKey;
    }
}

package de.mts.beyondstorage.core.hardware;

/**
 * Functional category of a PCIe expansion card used by {@link ServerBuildValidator}.
 */
public enum PcieCardCategory {
    GPU_COMPUTE,
    NIC_NETWORK,
    STORAGE_HBA,
    SAS_EXPANDER,
    NVME_CARRIER_CARD,
    UTILITY_CARD
}

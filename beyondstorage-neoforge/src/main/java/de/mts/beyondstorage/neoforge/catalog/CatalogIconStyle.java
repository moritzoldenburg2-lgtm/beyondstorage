package de.mts.beyondstorage.neoforge.catalog;

import java.util.Objects;

/**
 * FML-free procedural icon descriptor used by texture generation to render distinct
 * hardware sprites for catalog SKUs.
 */
public record CatalogIconStyle(
        IconArchetype archetype,
        int tier,
        int primaryAccentRgb,
        int secondaryAccentRgb,
        int formFactorCode,
        int portOrChipCount,
        int variantSeed
) {
    public CatalogIconStyle {
        Objects.requireNonNull(archetype, "archetype");
        primaryAccentRgb &= 0xFFFFFF;
        secondaryAccentRgb &= 0xFFFFFF;
    }

    public enum IconArchetype {
        CPU_INTRIX,
        CPU_AMDYNE,
        BOARD_1U_SINGLE,
        BOARD_1U_DUAL,
        BOARD_2U,
        BOARD_4U,
        RISER_CAGE,
        CHASSIS_2D,
        BLADE_NODE,
        RAM_DIMM,
        NVME_CARRIER,
        GPU_LP_SINGLE,
        GPU_FH_SINGLE,
        GPU_FH_DUAL,
        GPU_SXM,
        NIC_CARD,
        HBA_RAID_CARD,
        SAS_EXPANDER_CARD,
        RACK_SWITCH_1U,
        RACK_SPINE_2U,
        CORE_ROUTER,
        SWITCH_ASIC,
        OPTIC_TRANSCEIVER,
        CABLE_MATERIAL
    }
}

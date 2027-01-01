package de.mts.beyondstorage.neoforge.catalog;

import de.mts.beyondstorage.core.controlplane.PortMediaKind;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.fabric.SwitchLinkCatalog;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * FML-free immutable specification for a single item in the Beyond Storage hardware catalog.
 * Provides compact static factories so catalog shards construct validated {@link HardwareDefinition}
 * records matching all existing compatibility, slot, modifier, and stats conventions.
 */
public record CatalogSkuSpec(
        String id,
        int maxStackSize,
        CreativeTabId tab,
        int tabSortOrder,
        String enName,
        String deName,
        @Nullable HardwareDefinition hardwareDef,
        int progressionTier,
        List<String> itemTags,
        @Nullable SwitchLinkMetadata switchLink,
        @Nullable RiserMetadata riserMeta,
        @Nullable NicMetadata nicMeta,
        CatalogIconStyle iconStyle,
        CatalogRecipeSpec recipe
) {
    private static final String MOD_ID = "beyondstorage";

    public CatalogSkuSpec {
        Objects.requireNonNull(id, "id");
        if (id.isBlank()) {
            throw new IllegalArgumentException("SKU id must not be blank");
        }
        if (id.indexOf(':') >= 0) {
            throw new IllegalArgumentException("SKU id must be a bare path without namespace: " + id);
        }
        if (maxStackSize < 1 || maxStackSize > 64) {
            throw new IllegalArgumentException("maxStackSize must be in 1..64 for " + id + ", got " + maxStackSize);
        }
        Objects.requireNonNull(tab, "tab");
        Objects.requireNonNull(enName, "enName");
        Objects.requireNonNull(deName, "deName");
        if (enName.isBlank() || deName.isBlank()) {
            throw new IllegalArgumentException("enName and deName must not be blank for " + id);
        }
        if (progressionTier < 0 || progressionTier > 6) {
            throw new IllegalArgumentException("progressionTier must be in 0..6 for " + id + ", got " + progressionTier);
        }
        itemTags = List.copyOf(Objects.requireNonNull(itemTags, "itemTags"));
        for (String tag : itemTags) {
            if (tag == null || tag.isBlank()) {
                throw new IllegalArgumentException("itemTags must not contain null or blank entries for " + id);
            }
        }
        Objects.requireNonNull(iconStyle, "iconStyle");
        Objects.requireNonNull(recipe, "recipe");
    }

    public record SwitchLinkMetadata(
            int tier,
            boolean classB,
            boolean isL3Router,
            int linkClassMbps,
            int downlinkPorts,
            int uplinkPorts,
            long backplaneMbps,
            long l3ThroughputMbps,
            int rackUnits,
            SwitchLinkCatalog.SwitchBrand brand,
            PortMediaKind downlinkMedia,
            int downlinkMbps,
            PortMediaKind uplinkMedia,
            int uplinkMbps,
            long poeBudgetFePerTick
    ) {
        public SwitchLinkMetadata {
            if (tier < 0) {
                throw new IllegalArgumentException("tier must be >= 0, got " + tier);
            }
            if (linkClassMbps < 0) {
                throw new IllegalArgumentException("linkClassMbps must be >= 0, got " + linkClassMbps);
            }
            if (downlinkPorts < 0 || uplinkPorts < 0) {
                throw new IllegalArgumentException("ports must be >= 0");
            }
            if (backplaneMbps < 0L || l3ThroughputMbps < 0L) {
                throw new IllegalArgumentException("throughput must be >= 0");
            }
            if (rackUnits < 0) {
                throw new IllegalArgumentException("rackUnits must be >= 0, got " + rackUnits);
            }
            if (downlinkMbps < 0 || uplinkMbps < 0) {
                throw new IllegalArgumentException("port speeds must be >= 0");
            }
            if (poeBudgetFePerTick < 0L) {
                throw new IllegalArgumentException("poeBudgetFePerTick must be >= 0, got " + poeBudgetFePerTick);
            }
            Objects.requireNonNull(brand, "brand");
            Objects.requireNonNull(downlinkMedia, "downlinkMedia");
            Objects.requireNonNull(uplinkMedia, "uplinkMedia");
        }

        /**
         * Backwards-compatible 9-argument constructor preserving defaults for existing catalog switches/routers.
         */
        public SwitchLinkMetadata(
                int tier,
                boolean classB,
                boolean isL3Router,
                int linkClassMbps,
                int downlinkPorts,
                int uplinkPorts,
                long backplaneMbps,
                long l3ThroughputMbps,
                int rackUnits
        ) {
            this(
                    tier,
                    classB,
                    isL3Router,
                    linkClassMbps,
                    downlinkPorts,
                    uplinkPorts,
                    backplaneMbps,
                    l3ThroughputMbps,
                    rackUnits,
                    SwitchLinkCatalog.SwitchBrand.GENERIC,
                    defaultDownlinkMedia(tier, classB, isL3Router, linkClassMbps),
                    linkClassMbps,
                    defaultUplinkMedia(tier, classB, isL3Router, linkClassMbps),
                    linkClassMbps,
                    (!isL3Router && !classB && tier <= 2) ? defaultPoeBudgetForTier(tier) : 0L
            );
        }

        private static long defaultPoeBudgetForTier(int tier) {
            if (tier <= 1) {
                return 120L;
            }
            if (tier == 2) {
                return 240L;
            }
            if (tier == 3) {
                return 360L;
            }
            return 480L;
        }

        private static PortMediaKind defaultDownlinkMedia(int tier, boolean classB, boolean isL3Router, int mbps) {
            if (!isL3Router && !classB && tier <= 2) {
                return PortMediaKind.RJ45_COPPER;
            }
            if (mbps <= 2_500) {
                return PortMediaKind.RJ45_COPPER;
            }
            if (mbps >= 100_000) {
                return PortMediaKind.QSFP_HIGH_SPEED;
            }
            return PortMediaKind.SFP_OPTICAL_OR_DAC;
        }

        private static PortMediaKind defaultUplinkMedia(int tier, boolean classB, boolean isL3Router, int mbps) {
            if (isL3Router) {
                return defaultDownlinkMedia(tier, classB, true, mbps);
            }
            if (mbps >= 100_000 || tier >= 4) {
                return PortMediaKind.QSFP_HIGH_SPEED;
            }
            if (tier <= 1 && !classB) {
                return PortMediaKind.RJ45_COPPER;
            }
            return PortMediaKind.SFP_OPTICAL_OR_DAC;
        }
    }

    public record RiserMetadata(String riserProfileId, int requiredChassisU, int slotCount) {
        public RiserMetadata {
            Objects.requireNonNull(riserProfileId, "riserProfileId");
            if (riserProfileId.isBlank()) {
                throw new IllegalArgumentException("riserProfileId must not be blank");
            }
            if (requiredChassisU < 1) {
                throw new IllegalArgumentException("requiredChassisU must be >= 1, got " + requiredChassisU);
            }
            if (slotCount < 1) {
                throw new IllegalArgumentException("slotCount must be >= 1, got " + slotCount);
            }
        }
    }

    public record NicMetadata(int nicPorts, int nicPortMbps) {
        public NicMetadata {
            if (nicPorts < 1) {
                throw new IllegalArgumentException("nicPorts must be >= 1, got " + nicPorts);
            }
            if (nicPortMbps < 1) {
                throw new IllegalArgumentException("nicPortMbps must be >= 1, got " + nicPortMbps);
            }
        }
    }

    public static CatalogSkuSpec cpu(
            String id,
            int sortOrder,
            String enName,
            String deName,
            String socketId,
            int progressionTier,
            int cores,
            int clockMhz,
            boolean highClock,
            int pcieLanes,
            int fePerTick,
            int idleHeatHu,
            int loadHeatHu,
            CatalogIconStyle iconStyle,
            CatalogRecipeSpec recipe
    ) {
        Objects.requireNonNull(socketId, "socketId");
        HardwareDefinition def = new HardwareDefinition(
                itemId(id),
                "cpu",
                new HardwareDefinition.Compatibility(
                        1, Optional.empty(), Optional.empty(), Optional.of(socketId), List.of(),
                        Optional.empty(), Optional.empty(), 1, 0, 0, 0, false,
                        List.of(), List.of(), Optional.empty(), Optional.empty(), false
                ),
                new HardwareDefinition.Slots(0, 0, 0, 0, 0, 0, pcieLanes, 0, 0, 0, 0, 0, 0),
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(
                        0, cores, clockMhz, highClock, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fePerTick, idleHeatHu, loadHeatHu,
                        0, 0, false
                )
        );
        return new CatalogSkuSpec(
                id,
                64,
                CreativeTabId.CPUS,
                sortOrder,
                enName,
                deName,
                def,
                progressionTier,
                List.of(MOD_ID + ":cpus/tier_" + progressionTier),
                null,
                null,
                null,
                iconStyle,
                recipe
        );
    }

    public static CatalogSkuSpec board(
            String id,
            int sortOrder,
            String enName,
            String deName,
            int minChassisU,
            List<String> socketIds,
            int cpuSockets,
            String memoryType,
            int ramSlots,
            int onboardDrivePorts,
            String slotType,
            int expansionSlots,
            int pcieLanes,
            int maxGpus,
            Optional<String> requiredChassisTagOpt,
            HardwareDefinition.@Nullable Synergy sxmSynergy,
            int fePerTick,
            int idleHeatHu,
            int loadHeatHu,
            CatalogIconStyle iconStyle,
            CatalogRecipeSpec recipe
    ) {
        Objects.requireNonNull(socketIds, "socketIds");
        Objects.requireNonNull(memoryType, "memoryType");
        Objects.requireNonNull(slotType, "slotType");
        Optional<String> memOpt = memoryType.isEmpty() ? Optional.empty() : Optional.of(memoryType);
        HardwareDefinition.Synergy synergy = (sxmSynergy == null) ? HardwareDefinition.Synergy.DEFAULT : sxmSynergy;
        HardwareDefinition def = new HardwareDefinition(
                itemId(id),
                "board",
                new HardwareDefinition.Compatibility(
                        minChassisU,
                        requiredChassisTagOpt == null ? Optional.empty() : requiredChassisTagOpt,
                        Optional.empty(),
                        Optional.empty(),
                        List.copyOf(socketIds),
                        memOpt,
                        Optional.of(slotType),
                        1,
                        0,
                        maxGpus,
                        0,
                        false,
                        List.of(),
                        List.of(),
                        Optional.empty(),
                        Optional.empty(),
                        false
                ),
                new HardwareDefinition.Slots(
                        cpuSockets, ramSlots, expansionSlots, onboardDrivePorts, 0, 0,
                        pcieLanes, 0, 0, 0, 0, 0, 0
                ),
                synergy,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(
                        0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fePerTick, idleHeatHu, loadHeatHu,
                        0, 0, false
                )
        );
        return new CatalogSkuSpec(
                id,
                64,
                CreativeTabId.MAINBOARDS,
                sortOrder,
                enName,
                deName,
                def,
                clampTier(iconStyle.tier()),
                List.of(),
                null,
                null,
                null,
                iconStyle,
                recipe
        );
    }

    public static CatalogSkuSpec riserCage(
            String id,
            int sortOrder,
            String enName,
            String deName,
            String riserProfileId,
            int requiredChassisU,
            int slotCount,
            int fePerTick,
            int idleHeatHu,
            CatalogIconStyle iconStyle,
            CatalogRecipeSpec recipe
    ) {
        String slotType = requiredChassisU >= 2 ? "pcie_fh" : "pcie_lp";
        HardwareDefinition def = new HardwareDefinition(
                itemId(id),
                "expansion_card",
                new HardwareDefinition.Compatibility(
                        requiredChassisU, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                        Optional.empty(), Optional.of(slotType), 1, 0, 0, 0, false,
                        List.of(), List.of(), Optional.empty(), Optional.empty(), false
                ),
                new HardwareDefinition.Slots(0, 0, slotCount, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(
                        0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fePerTick, idleHeatHu, idleHeatHu,
                        0, 0, false
                )
        );
        return new CatalogSkuSpec(
                id,
                16,
                CreativeTabId.INFRASTRUCTURE,
                sortOrder,
                enName,
                deName,
                def,
                clampTier(iconStyle.tier()),
                List.of(),
                null,
                new RiserMetadata(riserProfileId, requiredChassisU, slotCount),
                null,
                iconStyle,
                recipe
        );
    }

    public static CatalogSkuSpec chassis(
            String id,
            int sortOrder,
            String enName,
            String deName,
            int heightU,
            int maxDriveBays,
            int frontSlots,
            int internalSataSasBays,
            int maxExpansionSlots,
            String slotType,
            Optional<String> chassisTagOpt,
            List<String> allowedFrontModules,
            boolean pulloutCapable,
            int maxGpus,
            int fePerTick,
            int idleHeatHu,
            CatalogIconStyle iconStyle,
            CatalogRecipeSpec recipe
    ) {
        Objects.requireNonNull(slotType, "slotType");
        Objects.requireNonNull(allowedFrontModules, "allowedFrontModules");
        HardwareDefinition def = new HardwareDefinition(
                itemId(id),
                "chassis",
                new HardwareDefinition.Compatibility(
                        1,
                        Optional.empty(),
                        chassisTagOpt == null ? Optional.empty() : chassisTagOpt,
                        Optional.empty(),
                        List.of(),
                        Optional.empty(),
                        Optional.of(slotType),
                        1,
                        0,
                        maxGpus,
                        0,
                        false,
                        List.of(),
                        List.copyOf(allowedFrontModules),
                        Optional.empty(),
                        Optional.empty(),
                        pulloutCapable
                ),
                new HardwareDefinition.Slots(
                        0, 0, 0, 0, maxDriveBays, maxExpansionSlots,
                        0, frontSlots, internalSataSasBays, 0, 0, 0, 0
                ),
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(
                        heightU, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fePerTick, idleHeatHu, idleHeatHu,
                        0, 0, false
                )
        );
        return new CatalogSkuSpec(
                id,
                16,
                CreativeTabId.INFRASTRUCTURE,
                sortOrder,
                enName,
                deName,
                def,
                clampTier(iconStyle.tier()),
                List.of(),
                null,
                null,
                null,
                iconStyle,
                recipe
        );
    }

    public static CatalogSkuSpec blade(
            String id,
            int sortOrder,
            String enName,
            String deName,
            String socketId,
            int cpuSockets,
            String memoryType,
            int ramSlots,
            int lanesRequired,
            int fePerTick,
            int idleHeatHu,
            int loadHeatHu,
            CatalogIconStyle iconStyle,
            CatalogRecipeSpec recipe
    ) {
        Objects.requireNonNull(socketId, "socketId");
        Objects.requireNonNull(memoryType, "memoryType");
        HardwareDefinition def = new HardwareDefinition(
                itemId(id),
                "blade",
                new HardwareDefinition.Compatibility(
                        4, Optional.of("blade"), Optional.empty(), Optional.of(socketId), List.of(),
                        Optional.of(memoryType), Optional.of("blade_bay"), 1, 0, 0, lanesRequired, false,
                        List.of(), List.of(), Optional.empty(), Optional.empty(), false
                ),
                new HardwareDefinition.Slots(cpuSockets, ramSlots, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(
                        0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fePerTick, idleHeatHu, loadHeatHu,
                        0, 0, false
                )
        );
        return new CatalogSkuSpec(
                id,
                1,
                CreativeTabId.INFRASTRUCTURE,
                sortOrder,
                enName,
                deName,
                def,
                clampTier(iconStyle.tier()),
                List.of(),
                null,
                null,
                null,
                iconStyle,
                recipe
        );
    }

    public static CatalogSkuSpec ram(
            String id,
            int sortOrder,
            String enName,
            String deName,
            String ddrGeneration,
            int progressionTier,
            long capacityMb,
            int fePerTick,
            int heatHu,
            CatalogIconStyle iconStyle,
            CatalogRecipeSpec recipe
    ) {
        Objects.requireNonNull(ddrGeneration, "ddrGeneration");
        String normalizedGen = ddrGeneration.toLowerCase(Locale.ROOT);
        HardwareDefinition def = new HardwareDefinition(
                itemId(id),
                "ram",
                new HardwareDefinition.Compatibility(
                        1, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                        Optional.of(normalizedGen), Optional.empty(), 1, 0, 0, 0, false,
                        List.of(), List.of(), Optional.empty(), Optional.empty(), false
                ),
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(
                        0, 0, 0, false, capacityMb, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fePerTick, heatHu, heatHu,
                        0, 0, false
                )
        );
        return new CatalogSkuSpec(
                id,
                64,
                CreativeTabId.MEMORY_STORAGE,
                sortOrder,
                enName,
                deName,
                def,
                progressionTier,
                List.of(MOD_ID + ":ram/" + normalizedGen),
                null,
                null,
                null,
                iconStyle,
                recipe
        );
    }

    public static CatalogSkuSpec nvmeCarrier(
            String id,
            int sortOrder,
            String enName,
            String deName,
            String slotType,
            int lanesRequired,
            int internalNvmeBays,
            int fePerTick,
            int idleHeatHu,
            int loadHeatHu,
            CatalogIconStyle iconStyle,
            CatalogRecipeSpec recipe
    ) {
        Objects.requireNonNull(slotType, "slotType");
        HardwareDefinition def = new HardwareDefinition(
                itemId(id),
                "expansion_card",
                new HardwareDefinition.Compatibility(
                        1, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                        Optional.empty(), Optional.of(slotType), 1, 0, 0, lanesRequired, false,
                        List.of(), List.of(), Optional.empty(), Optional.empty(), false
                ),
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                new HardwareDefinition.Modifiers(
                        0, 0, 1.0, 1.0, 1.0, 1.0, 0.0, 1.0, 1.0,
                        0, 0, 0, internalNvmeBays
                ),
                new HardwareDefinition.Stats(
                        0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fePerTick, idleHeatHu, loadHeatHu,
                        0, 0, false
                )
        );
        return new CatalogSkuSpec(
                id,
                64,
                CreativeTabId.MEMORY_STORAGE,
                sortOrder,
                enName,
                deName,
                def,
                clampTier(iconStyle.tier()),
                List.of(),
                null,
                null,
                null,
                iconStyle,
                recipe
        );
    }

    public static CatalogSkuSpec gpu(
            String id,
            int sortOrder,
            String enName,
            String deName,
            String slotType,
            int slotWidth,
            int minChassisU,
            int lanesRequired,
            int maxGpus,
            Optional<String> requiredChassisTagOpt,
            int gpuBatchFactor,
            long gpuGcuPerSec,
            long gpuMaxNodes,
            int fePerTick,
            int idleHeatHu,
            int loadHeatHu,
            CatalogIconStyle iconStyle,
            CatalogRecipeSpec recipe
    ) {
        Objects.requireNonNull(slotType, "slotType");
        HardwareDefinition def = new HardwareDefinition(
                itemId(id),
                "gpu",
                new HardwareDefinition.Compatibility(
                        minChassisU,
                        requiredChassisTagOpt == null ? Optional.empty() : requiredChassisTagOpt,
                        Optional.empty(),
                        Optional.empty(),
                        List.of(),
                        Optional.empty(),
                        Optional.of(slotType),
                        slotWidth,
                        0,
                        maxGpus,
                        lanesRequired,
                        false,
                        List.of(),
                        List.of(),
                        Optional.empty(),
                        Optional.empty(),
                        false
                ),
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(
                        0, 0, 0, false, 0L, gpuBatchFactor, gpuGcuPerSec, gpuMaxNodes, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fePerTick, idleHeatHu, loadHeatHu,
                        0, 0, false
                )
        );
        return new CatalogSkuSpec(
                id,
                64,
                CreativeTabId.PCIE_EXPANSION,
                sortOrder,
                enName,
                deName,
                def,
                clampTier(iconStyle.tier()),
                List.of(),
                null,
                null,
                null,
                iconStyle,
                recipe
        );
    }

    public static CatalogSkuSpec nic(
            String id,
            int sortOrder,
            String enName,
            String deName,
            String slotType,
            int lanesRequired,
            int nicPorts,
            int nicPortMbps,
            int addBandwidthPerTick,
            int fePerTick,
            int idleHeatHu,
            int loadHeatHu,
            CatalogIconStyle iconStyle,
            CatalogRecipeSpec recipe
    ) {
        Objects.requireNonNull(slotType, "slotType");
        HardwareDefinition def = new HardwareDefinition(
                itemId(id),
                "expansion_card",
                new HardwareDefinition.Compatibility(
                        1, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                        Optional.empty(), Optional.of(slotType), 1, 0, 0, lanesRequired, false,
                        List.of(), List.of(), Optional.empty(), Optional.empty(), false
                ),
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                new HardwareDefinition.Modifiers(
                        0, addBandwidthPerTick, 1.0, 1.0, 1.0, 1.0, 0.0, 1.0, 1.0,
                        0, 0, 0, 0
                ),
                new HardwareDefinition.Stats(
                        0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fePerTick, idleHeatHu, loadHeatHu,
                        0, 0, false
                )
        );
        return new CatalogSkuSpec(
                id,
                64,
                CreativeTabId.PCIE_EXPANSION,
                sortOrder,
                enName,
                deName,
                def,
                clampTier(iconStyle.tier()),
                List.of(),
                null,
                null,
                new NicMetadata(nicPorts, nicPortMbps),
                iconStyle,
                recipe
        );
    }

    public static CatalogSkuSpec hba(
            String id,
            int sortOrder,
            String enName,
            String deName,
            String slotType,
            int lanesRequired,
            int addSataPorts,
            int addSasPorts,
            int addNvmeLanes,
            int fePerTick,
            int idleHeatHu,
            int loadHeatHu,
            CatalogIconStyle iconStyle,
            CatalogRecipeSpec recipe
    ) {
        Objects.requireNonNull(slotType, "slotType");
        HardwareDefinition def = new HardwareDefinition(
                itemId(id),
                "expansion_card",
                new HardwareDefinition.Compatibility(
                        1, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                        Optional.empty(), Optional.of(slotType), 1, 0, 0, lanesRequired, false,
                        List.of(), List.of(), Optional.empty(), Optional.empty(), false
                ),
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                new HardwareDefinition.Modifiers(
                        0, 0, 1.0, 1.0, 1.0, 1.0, 0.0, 1.0, 1.0,
                        addSataPorts, addSasPorts, addNvmeLanes, 0
                ),
                new HardwareDefinition.Stats(
                        0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fePerTick, idleHeatHu, loadHeatHu,
                        0, 0, false
                )
        );
        return new CatalogSkuSpec(
                id,
                64,
                CreativeTabId.PCIE_EXPANSION,
                sortOrder,
                enName,
                deName,
                def,
                clampTier(iconStyle.tier()),
                List.of(),
                null,
                null,
                null,
                iconStyle,
                recipe
        );
    }

    public static CatalogSkuSpec sasExpander(
            String id,
            int sortOrder,
            String enName,
            String deName,
            String slotType,
            int addDriveBays,
            int addSasPorts,
            int fePerTick,
            int idleHeatHu,
            int loadHeatHu,
            CatalogIconStyle iconStyle,
            CatalogRecipeSpec recipe
    ) {
        Objects.requireNonNull(slotType, "slotType");
        HardwareDefinition def = new HardwareDefinition(
                itemId(id),
                "expansion_card",
                new HardwareDefinition.Compatibility(
                        1, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                        Optional.empty(), Optional.of(slotType), 1, 0, 0, 0, true,
                        List.of(), List.of(), Optional.empty(), Optional.empty(), false
                ),
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                new HardwareDefinition.Modifiers(
                        addDriveBays, 0, 1.0, 1.0, 1.0, 1.0, 0.0, 1.0, 1.0,
                        0, addSasPorts, 0, 0
                ),
                new HardwareDefinition.Stats(
                        0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fePerTick, idleHeatHu, loadHeatHu,
                        0, 0, false
                )
        );
        return new CatalogSkuSpec(
                id,
                64,
                CreativeTabId.PCIE_EXPANSION,
                sortOrder,
                enName,
                deName,
                def,
                clampTier(iconStyle.tier()),
                List.of(),
                null,
                null,
                null,
                iconStyle,
                recipe
        );
    }

    public static CatalogSkuSpec rackSwitch(
            String id,
            int sortOrder,
            String enName,
            String deName,
            int tier,
            boolean classB,
            int rackUnits,
            int linkClassMbps,
            int downlinkPorts,
            int uplinkPorts,
            int bandwidthPerTick,
            long backplaneMbps,
            int fePerTick,
            int idleHeatHu,
            int loadHeatHu,
            CatalogIconStyle iconStyle,
            CatalogRecipeSpec recipe
    ) {
        HardwareDefinition def = new HardwareDefinition(
                itemId(id),
                "switch",
                HardwareDefinition.Compatibility.EMPTY,
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(
                        rackUnits, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        downlinkPorts + uplinkPorts, bandwidthPerTick, 0, 0L, 0L, 0, 0,
                        fePerTick, idleHeatHu, loadHeatHu, 0, 0, false
                )
        );
        return new CatalogSkuSpec(
                id,
                1,
                CreativeTabId.NETWORKING,
                sortOrder,
                enName,
                deName,
                def,
                clampTier(tier),
                List.of(MOD_ID + ":rack_modules"),
                new SwitchLinkMetadata(tier, classB, false, linkClassMbps, downlinkPorts, uplinkPorts, backplaneMbps, 0L, rackUnits),
                null,
                null,
                iconStyle,
                recipe
        );
    }

    public static CatalogSkuSpec rackSwitch(
            String id,
            int sortOrder,
            String enName,
            String deName,
            int tier,
            boolean classB,
            int rackUnits,
            int linkClassMbps,
            int downlinkPorts,
            PortMediaKind downlinkMedia,
            int downlinkMbps,
            int uplinkPorts,
            PortMediaKind uplinkMedia,
            int uplinkMbps,
            long poeBudgetFePerTick,
            int bandwidthPerTick,
            long backplaneMbps,
            int fePerTick,
            int idleHeatHu,
            int loadHeatHu,
            CatalogIconStyle iconStyle,
            CatalogRecipeSpec recipe
    ) {
        Objects.requireNonNull(downlinkMedia, "downlinkMedia");
        Objects.requireNonNull(uplinkMedia, "uplinkMedia");
        HardwareDefinition def = new HardwareDefinition(
                itemId(id),
                "switch",
                HardwareDefinition.Compatibility.EMPTY,
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(
                        rackUnits, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        downlinkPorts + uplinkPorts, bandwidthPerTick, 0, 0L, 0L, 0, 0,
                        fePerTick, idleHeatHu, loadHeatHu, 0, 0, false
                )
        );
        return new CatalogSkuSpec(
                id,
                1,
                CreativeTabId.NETWORKING,
                sortOrder,
                enName,
                deName,
                def,
                clampTier(tier),
                List.of(MOD_ID + ":rack_modules"),
                new SwitchLinkMetadata(
                        tier,
                        classB,
                        false,
                        linkClassMbps,
                        downlinkPorts,
                        uplinkPorts,
                        backplaneMbps,
                        0L,
                        rackUnits,
                        SwitchLinkCatalog.SwitchBrand.GENERIC,
                        downlinkMedia,
                        downlinkMbps,
                        uplinkMedia,
                        uplinkMbps,
                        poeBudgetFePerTick
                ),
                null,
                null,
                iconStyle,
                recipe
        );
    }

    public static CatalogSkuSpec coreRouter(
            String id,
            int sortOrder,
            String enName,
            String deName,
            int tier,
            int rackUnits,
            int linkClassMbps,
            int ports,
            long l3ThroughputMbps,
            int fePerTick,
            int idleHeatHu,
            int loadHeatHu,
            CatalogIconStyle iconStyle,
            CatalogRecipeSpec recipe
    ) {
        HardwareDefinition def = new HardwareDefinition(
                itemId(id),
                "router",
                HardwareDefinition.Compatibility.EMPTY,
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(
                        rackUnits, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        ports, 0, 0, 0L, 0L, 0, 0,
                        fePerTick, idleHeatHu, loadHeatHu, 0, 0, false
                )
        );
        return new CatalogSkuSpec(
                id,
                1,
                CreativeTabId.NETWORKING,
                sortOrder,
                enName,
                deName,
                def,
                clampTier(tier),
                List.of(MOD_ID + ":rack_modules"),
                new SwitchLinkMetadata(tier, false, true, linkClassMbps, 0, ports, l3ThroughputMbps, l3ThroughputMbps, rackUnits),
                null,
                null,
                iconStyle,
                recipe
        );
    }

    /**
     * Constructs a branded enterprise switch supporting rack heights {@code {1, 2, 4, 8}},
     * independent downlink/uplink media and speeds, and explicit PoE budget ({@code 0L} for non-PoE).
     */
    public static CatalogSkuSpec brandedSwitch(
            String id,
            int sortOrder,
            String enName,
            String deName,
            SwitchLinkCatalog.SwitchBrand brand,
            int tier,
            boolean classB,
            int rackUnits,
            int downlinkPorts,
            PortMediaKind downlinkMedia,
            int downlinkMbps,
            int uplinkPorts,
            PortMediaKind uplinkMedia,
            int uplinkMbps,
            long poeBudgetFePerTick,
            long backplaneMbps,
            CatalogIconStyle iconStyle,
            CatalogRecipeSpec recipe
    ) {
        Objects.requireNonNull(brand, "brand");
        Objects.requireNonNull(downlinkMedia, "downlinkMedia");
        Objects.requireNonNull(uplinkMedia, "uplinkMedia");
        validateSwitchRackUnits(id, rackUnits);
        int clampedTier = clampTier(tier);
        int linkClassMbps = Math.max(downlinkMbps, uplinkMbps);
        int bandwidthPerTick = computeSwitchBandwidthPerTick(backplaneMbps, clampedTier, rackUnits);
        int fePerTick = computeSwitchFePerTick(clampedTier, rackUnits, classB, poeBudgetFePerTick);
        int idleHeatHu = computeSwitchIdleHeat(clampedTier, rackUnits, classB);
        int loadHeatHu = (int) Math.round(idleHeatHu * 1.55);

        HardwareDefinition def = new HardwareDefinition(
                itemId(id),
                "switch",
                HardwareDefinition.Compatibility.EMPTY,
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(
                        rackUnits, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        downlinkPorts + uplinkPorts, bandwidthPerTick, 0, 0L, 0L, 0, 0,
                        fePerTick, idleHeatHu, loadHeatHu, 0, 0, false
                )
        );
        return new CatalogSkuSpec(
                id,
                1,
                CreativeTabId.NETWORKING,
                sortOrder,
                enName,
                deName,
                def,
                clampedTier,
                List.of(MOD_ID + ":rack_modules"),
                new SwitchLinkMetadata(
                        clampedTier,
                        classB,
                        false,
                        linkClassMbps,
                        downlinkPorts,
                        uplinkPorts,
                        backplaneMbps,
                        0L,
                        rackUnits,
                        brand,
                        downlinkMedia,
                        downlinkMbps,
                        uplinkMedia,
                        uplinkMbps,
                        poeBudgetFePerTick
                ),
                null,
                null,
                iconStyle,
                recipe
        );
    }

    /**
     * Constructs a branded enterprise Layer 3 router supporting rack heights {@code {1, 2, 4, 8}}.
     */
    public static CatalogSkuSpec brandedRouter(
            String id,
            int sortOrder,
            String enName,
            String deName,
            SwitchLinkCatalog.SwitchBrand brand,
            int tier,
            int rackUnits,
            int ports,
            PortMediaKind media,
            int portMbps,
            long l3ThroughputMbps,
            CatalogIconStyle iconStyle,
            CatalogRecipeSpec recipe
    ) {
        Objects.requireNonNull(brand, "brand");
        Objects.requireNonNull(media, "media");
        validateSwitchRackUnits(id, rackUnits);
        int clampedTier = clampTier(tier);
        int fePerTick = computeRouterFePerTick(clampedTier, rackUnits);
        int idleHeatHu = computeRouterIdleHeat(clampedTier, rackUnits);
        int loadHeatHu = (int) Math.round(idleHeatHu * 1.55);

        HardwareDefinition def = new HardwareDefinition(
                itemId(id),
                "router",
                HardwareDefinition.Compatibility.EMPTY,
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(
                        rackUnits, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        ports, 0, 0, 0L, 0L, 0, 0,
                        fePerTick, idleHeatHu, loadHeatHu, 0, 0, false
                )
        );
        return new CatalogSkuSpec(
                id,
                1,
                CreativeTabId.NETWORKING,
                sortOrder,
                enName,
                deName,
                def,
                clampedTier,
                List.of(MOD_ID + ":rack_modules"),
                new SwitchLinkMetadata(
                        clampedTier,
                        false,
                        true,
                        portMbps,
                        0,
                        ports,
                        l3ThroughputMbps,
                        l3ThroughputMbps,
                        rackUnits,
                        brand,
                        media,
                        portMbps,
                        media,
                        portMbps,
                        0L
                ),
                null,
                null,
                iconStyle,
                recipe
        );
    }

    private static void validateSwitchRackUnits(String id, int rackUnits) {
        if (rackUnits != 1 && rackUnits != 2 && rackUnits != 4 && rackUnits != 8) {
            throw new IllegalArgumentException(
                    "rackUnits must be in {1, 2, 4, 8} for " + id + ", got " + rackUnits);
        }
    }

    private static int computeSwitchBandwidthPerTick(long backplaneMbps, int tier, int rackUnits) {
        long scaled = Math.max(16L, backplaneMbps / 250L);
        long tierFloor = switch (tier) {
            case 1 -> 16L;
            case 2 -> 96L;
            case 3 -> 320L;
            case 4 -> 1_024L;
            case 5 -> 3_072L;
            default -> 16_384L;
        };
        long val = Math.max(tierFloor, scaled) * (rackUnits >= 4 ? 2L : 1L);
        return (int) Math.min(250_000L, val);
    }

    private static int computeSwitchFePerTick(int tier, int rackUnits, boolean classB, long poeBudgetFePerTick) {
        int base = switch (tier) {
            case 1 -> 14;
            case 2 -> 42;
            case 3 -> 120;
            case 4 -> 320;
            case 5 -> 900;
            default -> 2_400;
        };
        int heightCost = rackUnits * 14;
        int spineCost = classB ? (base / 2) : 0;
        int poeOverhead = (int) Math.min(400L, poeBudgetFePerTick / 6L);
        return base + heightCost + spineCost + poeOverhead;
    }

    private static int computeSwitchIdleHeat(int tier, int rackUnits, boolean classB) {
        int base = switch (tier) {
            case 1 -> 10;
            case 2 -> 24;
            case 3 -> 44;
            case 4 -> 72;
            case 5 -> 125;
            default -> 220;
        };
        return base + (rackUnits * 14) + (classB ? 18 : 0);
    }

    private static int computeRouterFePerTick(int tier, int rackUnits) {
        int base = switch (tier) {
            case 1 -> 45;
            case 2 -> 90;
            case 3 -> 220;
            case 4 -> 560;
            case 5 -> 1_800;
            default -> 4_500;
        };
        return base + (rackUnits * 180);
    }

    private static int computeRouterIdleHeat(int tier, int rackUnits) {
        int base = switch (tier) {
            case 1 -> 20;
            case 2 -> 35;
            case 3 -> 65;
            case 4 -> 105;
            case 5 -> 190;
            default -> 310;
        };
        return base + (rackUnits * 45);
    }

    public static CatalogSkuSpec intermediate(
            String id,
            int sortOrder,
            String enName,
            String deName,
            CreativeTabId tab,
            int progressionTier,
            CatalogIconStyle iconStyle,
            CatalogRecipeSpec recipe
    ) {
        return new CatalogSkuSpec(
                id,
                64,
                tab,
                sortOrder,
                enName,
                deName,
                null,
                progressionTier,
                List.of(),
                null,
                null,
                null,
                iconStyle,
                recipe
        );
    }

    private static Identifier itemId(String id) {
        return Identifier.fromNamespaceAndPath(MOD_ID, id);
    }

    private static int clampTier(int tier) {
        return Math.max(0, Math.min(6, tier));
    }
}

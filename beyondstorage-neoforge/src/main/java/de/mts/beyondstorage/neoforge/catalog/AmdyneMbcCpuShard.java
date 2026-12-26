package de.mts.beyondstorage.neoforge.catalog;

import de.mts.beyondstorage.neoforge.catalog.CatalogIconStyle.IconArchetype;

import java.util.ArrayList;
import java.util.List;

import static de.mts.beyondstorage.neoforge.catalog.CatalogRecipeSpec.IngredientEntry.item;

/**
 * FML-free catalog shard defining 85 Amdyne MBC server CPUs across Tiers 1-6
 * (sockets {@code mbc_g1} through {@code mbc_g6}).
 *
 * <p>Covers historical Optra (Santa Rosa, Barcelona, Shanghai, Istanbul, Lisbon,
 * Valencia, Seoul, Magny-Cours, Interlagos, Abu Dhabi) and Epyk (Naples 7001,
 * Rome 7002, Milan 7003 / Milan-X, Genoa 9004 / Genoa-X, Bergamo, Siena 8004,
 * Turin 9005 Zen 5 / Zen 5c) lineups without duplicating any existing
 * {@code ModItems} CPU IDs.
 */
public final class AmdyneMbcCpuShard {
    private static final String MOD_PREFIX = "beyondstorage:";
    private static final int BASE_SORT_ORDER = 1050;
    private static final int SEED_BASE = 2000;

    private static final int FORM_STANDARD = 0;
    private static final int FORM_HIGH_CLOCK = 1;
    private static final int FORM_X_CACHE = 2;
    private static final int FORM_DENSE_OR_1P = 3;

    private AmdyneMbcCpuShard() {
    }

    private record CpuEntry(
            String id,
            String displayName,
            int cores,
            int clockMhz,
            boolean highClock,
            int pcieLanes,
            int fePerTick,
            int idleHeatHu,
            int loadHeatHu,
            int formFactorCode,
            String secondaryA,
            String secondaryB
    ) {
        private CpuEntry(
                String id,
                String displayName,
                int cores,
                int clockMhz,
                boolean highClock,
                int pcieLanes,
                int fePerTick,
                int idleHeatHu,
                int loadHeatHu,
                int formFactorCode
        ) {
            this(id, displayName, cores, clockMhz, highClock, pcieLanes, fePerTick, idleHeatHu, loadHeatHu,
                    formFactorCode, "beyondstorage:logic_die", "beyondstorage:gold_trace");
        }
    }

    public static List<CatalogSkuSpec> build() {
        List<CatalogSkuSpec> out = new ArrayList<>(85);
        addTier(out, 1, "mbc_g1", tier1Entries());
        addTier(out, 2, "mbc_g2", tier2Entries());
        addTier(out, 3, "mbc_g3", tier3Entries());
        addTier(out, 4, "mbc_g4", tier4Entries());
        addTier(out, 5, "mbc_g5", tier5Entries());
        addTier(out, 6, "mbc_g6", tier6Entries());
        return List.copyOf(out);
    }

    private static void addTier(List<CatalogSkuSpec> out, int tier, String socketId, List<CpuEntry> entries) {
        String prevId = null;
        for (int i = 0; i < entries.size(); i++) {
            CpuEntry e = entries.get(i);
            CatalogRecipeSpec recipe = (prevId == null)
                    ? CatalogRecipeSpec.of(
                            e.id(),
                            1,
                            item(MOD_PREFIX + "processor_t" + tier, 1),
                            item("beyondstorage:ceramic_substrate", 1),
                            item("beyondstorage:gold_trace", 1),
                            item("minecraft:redstone", 1),
                            item("beyondstorage:graphite_heatspreader", 1)
                    )
                    : CatalogRecipeSpec.of(
                            e.id(),
                            1,
                            item(MOD_PREFIX + prevId, 1),
                            item(e.secondaryA(), 1),
                            item(e.secondaryB(), 1)
                    );

            int primaryRgb = primaryAccentForTier(tier);
            int secondaryRgb = secondaryAccent(tier, e.formFactorCode());
            int coreBucket = coreBucketFor(e.cores());
            int sortOrder = BASE_SORT_ORDER + tier * 100 + i;
            int variantSeed = SEED_BASE + tier * 100 + i;

            CatalogIconStyle icon = new CatalogIconStyle(
                    IconArchetype.CPU_AMDYNE,
                    tier,
                    primaryRgb,
                    secondaryRgb,
                    e.formFactorCode(),
                    coreBucket,
                    variantSeed
            );

            out.add(CatalogSkuSpec.cpu(
                    e.id(),
                    sortOrder,
                    e.displayName(),
                    e.displayName(),
                    socketId,
                    tier,
                    e.cores(),
                    e.clockMhz(),
                    e.highClock(),
                    e.pcieLanes(),
                    e.fePerTick(),
                    e.idleHeatHu(),
                    e.loadHeatHu(),
                    icon,
                    recipe
            ));
            prevId = e.id();
        }
    }

    private static int primaryAccentForTier(int tier) {
        return switch (tier) {
            case 1 -> 0x2E5D3B;
            case 2 -> 0x2D6B4A;
            case 3 -> 0x1E3834;
            case 4 -> 0x5E1C22;
            case 5 -> 0x3E1117;
            default -> 0x220B12;
        };
    }

    private static int secondaryAccent(int tier, int formFactorCode) {
        if (formFactorCode == FORM_HIGH_CLOCK) {
            return 0xE0B44E;
        }
        if (formFactorCode == FORM_X_CACHE) {
            return 0xB85CFF;
        }
        if (formFactorCode == FORM_DENSE_OR_1P) {
            return 0x3898A8;
        }
        return switch (tier) {
            case 1 -> 0x8A522A;
            case 2 -> 0x7A838C;
            case 3 -> 0xC87A40;
            case 4 -> 0xC4363E;
            case 5 -> 0xE0464D;
            default -> 0xF25C3B;
        };
    }

    private static int coreBucketFor(int cores) {
        if (cores <= 4) {
            return 1;
        }
        if (cores <= 8) {
            return 2;
        }
        if (cores <= 16) {
            return 3;
        }
        if (cores <= 32) {
            return 4;
        }
        if (cores <= 64) {
            return 5;
        }
        if (cores <= 112) {
            return 6;
        }
        return 7;
    }

    // -------------------------------------------------------------------------
    // Tier 1: mbc_g1 (12 SKUs — Santa Rosa / Barcelona / Shanghai / Istanbul)
    // Existing excluded: cpu_mbc_optra_2356
    // -------------------------------------------------------------------------
    private static List<CpuEntry> tier1Entries() {
        return List.of(
                new CpuEntry("cpu_mbc_optra_2216", "Amdyne MBC Optra 2216", 2, 2400, false, 16, 48, 14, 30, FORM_STANDARD),
                new CpuEntry("cpu_mbc_optra_2218", "Amdyne MBC Optra 2218", 2, 2600, false, 16, 52, 15, 32, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_optra_2220", "Amdyne MBC Optra 2220", 2, 2800, false, 16, 56, 16, 35, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_optra_2350", "Amdyne MBC Optra 2350", 4, 2000, false, 20, 64, 18, 40, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_optra_2354", "Amdyne MBC Optra 2354", 4, 2200, false, 20, 70, 19, 43, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_optra_2376", "Amdyne MBC Optra 2376", 4, 2300, false, 20, 76, 20, 46, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_optra_2384", "Amdyne MBC Optra 2384", 4, 2700, false, 20, 84, 22, 50, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_optra_8220", "Amdyne MBC Optra 8220", 2, 2800, false, 20, 62, 17, 38, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_optra_8356", "Amdyne MBC Optra 8356", 4, 2300, false, 20, 82, 21, 48, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_optra_8378", "Amdyne MBC Optra 8378", 4, 2400, false, 24, 88, 22, 51, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_optra_8384", "Amdyne MBC Optra 8384", 4, 2700, false, 24, 96, 24, 55, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_optra_8393", "Amdyne MBC Optra 8393", 6, 3100, true, 24, 118, 27, 64, FORM_HIGH_CLOCK,
                        "beyondstorage:piezo_oscillator", "beyondstorage:graphite_heatspreader")
        );
    }

    // -------------------------------------------------------------------------
    // Tier 2: mbc_g2 (14 SKUs — Istanbul / Lisbon / Valencia / Seoul /
    // Magny-Cours / Interlagos / Abu Dhabi)
    // Existing excluded: cpu_mbc_optra_2435, cpu_mbc_optra_6276
    // -------------------------------------------------------------------------
    private static List<CpuEntry> tier2Entries() {
        return List.of(
                new CpuEntry("cpu_mbc_optra_2427", "Amdyne MBC Optra 2427", 6, 2200, false, 24, 122, 27, 62, FORM_STANDARD),
                new CpuEntry("cpu_mbc_optra_2439", "Amdyne MBC Optra 2439", 6, 2800, false, 24, 148, 31, 72, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_optra_4184", "Amdyne MBC Optra 4184", 6, 2800, false, 24, 144, 30, 70, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_optra_4284", "Amdyne MBC Optra 4284", 8, 3000, false, 24, 168, 33, 78, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_optra_4386", "Amdyne MBC Optra 4386", 8, 3100, true, 24, 178, 34, 82, FORM_HIGH_CLOCK,
                        "beyondstorage:piezo_oscillator", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_optra_6136", "Amdyne MBC Optra 6136", 8, 2400, false, 28, 172, 33, 79, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_optra_6172", "Amdyne MBC Optra 6172", 12, 2100, false, 28, 198, 36, 86, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_optra_6176", "Amdyne MBC Optra 6176", 12, 2300, false, 28, 216, 38, 91, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_optra_6180", "Amdyne MBC Optra 6180", 12, 2500, false, 28, 236, 40, 96, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_optra_6238", "Amdyne MBC Optra 6238", 12, 2600, false, 28, 244, 40, 98, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_optra_6272", "Amdyne MBC Optra 6272", 16, 2100, false, 32, 268, 43, 104, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_optra_6282", "Amdyne MBC Optra 6282", 16, 2600, false, 32, 304, 46, 112, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_optra_6348", "Amdyne MBC Optra 6348", 12, 2800, false, 32, 262, 42, 102, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_optra_6380", "Amdyne MBC Optra 6380", 16, 2500, false, 32, 312, 47, 115, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:graphite_heatspreader")
        );
    }

    // -------------------------------------------------------------------------
    // Tier 3: mbc_g3 (15 SKUs — Epyk Naples 7001 & Rome 7002 entry, 128 lanes)
    // -------------------------------------------------------------------------
    private static List<CpuEntry> tier3Entries() {
        return List.of(
                new CpuEntry("cpu_mbc_epyk_7251", "Amdyne MBC Epyk 7251", 8, 2100, false, 128, 260, 38, 92, FORM_STANDARD),
                new CpuEntry("cpu_mbc_epyk_7261", "Amdyne MBC Epyk 7261", 8, 2500, false, 128, 290, 40, 98, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_7281", "Amdyne MBC Epyk 7281", 16, 2100, false, 128, 350, 44, 108, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_7301", "Amdyne MBC Epyk 7301", 16, 2200, false, 128, 365, 45, 112, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_7351", "Amdyne MBC Epyk 7351", 16, 2400, false, 128, 390, 47, 116, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_7371", "Amdyne MBC Epyk 7371", 16, 3100, true, 128, 470, 52, 130, FORM_HIGH_CLOCK,
                        "beyondstorage:piezo_oscillator", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_7401", "Amdyne MBC Epyk 7401", 24, 2000, false, 128, 440, 50, 124, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_7451", "Amdyne MBC Epyk 7451", 24, 2300, false, 128, 495, 54, 132, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_7501", "Amdyne MBC Epyk 7501", 32, 2000, false, 128, 530, 56, 138, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_7551", "Amdyne MBC Epyk 7551", 32, 2000, false, 128, 555, 58, 142, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_7601", "Amdyne MBC Epyk 7601", 32, 2200, false, 128, 595, 60, 148, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_7232p", "Amdyne MBC Epyk 7232P", 8, 3100, false, 128, 310, 41, 100, FORM_DENSE_OR_1P,
                        "beyondstorage:logic_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_7262", "Amdyne MBC Epyk 7262", 8, 3200, true, 128, 340, 43, 106, FORM_HIGH_CLOCK,
                        "beyondstorage:piezo_oscillator", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_7272", "Amdyne MBC Epyk 7272", 12, 2900, false, 128, 385, 46, 114, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_7282", "Amdyne MBC Epyk 7282", 16, 2800, false, 128, 430, 49, 120, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:gold_trace")
        );
    }

    // -------------------------------------------------------------------------
    // Tier 4: mbc_g4 (16 SKUs — Epyk Rome 7002, Milan 7003 & Milan-X, 128 lanes)
    // Existing excluded: cpu_mbc_epyk_72f3, cpu_mbc_epyk_7543, cpu_mbc_epyk_7763
    // -------------------------------------------------------------------------
    private static List<CpuEntry> tier4Entries() {
        return List.of(
                new CpuEntry("cpu_mbc_epyk_7302", "Amdyne MBC Epyk 7302", 16, 3000, false, 128, 520, 52, 128, FORM_STANDARD),
                new CpuEntry("cpu_mbc_epyk_7352", "Amdyne MBC Epyk 7352", 24, 2300, false, 128, 580, 55, 134, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_7402", "Amdyne MBC Epyk 7402", 24, 2800, false, 128, 660, 59, 144, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_7452", "Amdyne MBC Epyk 7452", 32, 2350, false, 128, 710, 61, 148, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_7502", "Amdyne MBC Epyk 7502", 32, 2500, false, 128, 760, 63, 152, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_7532", "Amdyne MBC Epyk 7532", 32, 2400, false, 128, 790, 65, 158, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_7552", "Amdyne MBC Epyk 7552", 48, 2200, false, 128, 920, 70, 170, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_7642", "Amdyne MBC Epyk 7642", 48, 2300, false, 128, 990, 73, 176, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_7662", "Amdyne MBC Epyk 7662", 64, 2000, false, 128, 1080, 76, 182, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_7702", "Amdyne MBC Epyk 7702", 64, 2000, false, 128, 1120, 77, 185, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_7742", "Amdyne MBC Epyk 7742", 64, 2250, false, 128, 1240, 82, 196, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_7313", "Amdyne MBC Epyk 7313", 16, 3000, false, 128, 560, 54, 132, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_7343", "Amdyne MBC Epyk 7343", 16, 3200, true, 128, 630, 58, 142, FORM_HIGH_CLOCK,
                        "beyondstorage:piezo_oscillator", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_7413", "Amdyne MBC Epyk 7413", 24, 2650, false, 128, 690, 60, 146, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_7443", "Amdyne MBC Epyk 7443", 24, 2850, false, 128, 745, 62, 152, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_7373x", "Amdyne MBC Epyk 7373X", 16, 3050, false, 128, 780, 66, 162, FORM_X_CACHE,
                        "beyondstorage:interposer_3d", "beyondstorage:logic_die")
        );
    }

    // -------------------------------------------------------------------------
    // Tier 5: mbc_g5 (15 SKUs — Milan-X, Siena 8004, Genoa 9004 & Genoa-X)
    // Existing excluded: cpu_mbc_epyk_4364p, cpu_mbc_epyk_9174f,
    //                    cpu_mbc_epyk_9654, cpu_mbc_epyk_9754
    // -------------------------------------------------------------------------
    private static List<CpuEntry> tier5Entries() {
        return List.of(
                new CpuEntry("cpu_mbc_epyk_7473x", "Amdyne MBC Epyk 7473X", 24, 2800, false, 128, 920, 70, 168, FORM_X_CACHE),
                new CpuEntry("cpu_mbc_epyk_7573x", "Amdyne MBC Epyk 7573X", 32, 2800, false, 128, 1120, 76, 184, FORM_X_CACHE,
                        "beyondstorage:interposer_3d", "beyondstorage:logic_die"),
                new CpuEntry("cpu_mbc_epyk_7713", "Amdyne MBC Epyk 7713", 64, 2000, false, 128, 1340, 82, 198, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_7773x", "Amdyne MBC Epyk 7773X", 64, 2200, false, 128, 1520, 88, 212, FORM_X_CACHE,
                        "beyondstorage:interposer_3d", "beyondstorage:compute_die"),
                new CpuEntry("cpu_mbc_epyk_8124p", "Amdyne MBC Epyk 8124P", 16, 2450, false, 128, 560, 52, 124, FORM_DENSE_OR_1P,
                        "beyondstorage:logic_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_8224p", "Amdyne MBC Epyk 8224P", 24, 2550, false, 128, 720, 58, 138, FORM_DENSE_OR_1P,
                        "beyondstorage:logic_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_8324p", "Amdyne MBC Epyk 8324P", 32, 2650, false, 128, 880, 64, 152, FORM_DENSE_OR_1P,
                        "beyondstorage:compute_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_8434p", "Amdyne MBC Epyk 8434P", 48, 2500, false, 128, 1140, 72, 172, FORM_DENSE_OR_1P,
                        "beyondstorage:compute_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_8534p", "Amdyne MBC Epyk 8534P", 64, 2300, false, 128, 1380, 79, 188, FORM_DENSE_OR_1P,
                        "beyondstorage:optic_bus", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_9124", "Amdyne MBC Epyk 9124", 16, 3000, false, 128, 760, 60, 146, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_9254", "Amdyne MBC Epyk 9254", 24, 2900, false, 128, 980, 68, 164, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_9354", "Amdyne MBC Epyk 9354", 32, 3250, false, 128, 1280, 78, 188, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_9384x", "Amdyne MBC Epyk 9384X", 32, 3100, false, 128, 1460, 84, 202, FORM_X_CACHE,
                        "beyondstorage:interposer_3d", "beyondstorage:logic_die"),
                new CpuEntry("cpu_mbc_epyk_9454", "Amdyne MBC Epyk 9454", 48, 2750, false, 128, 1620, 90, 214, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_9554", "Amdyne MBC Epyk 9554", 64, 3100, false, 128, 1980, 98, 232, FORM_STANDARD,
                        "beyondstorage:optic_bus", "beyondstorage:gold_trace")
        );
    }

    // -------------------------------------------------------------------------
    // Tier 6: mbc_g6 (13 SKUs — Genoa-X, Bergamo, Turin 9005 Zen 5 / Zen 5c)
    // -------------------------------------------------------------------------
    private static List<CpuEntry> tier6Entries() {
        return List.of(
                new CpuEntry("cpu_mbc_epyk_9684x", "Amdyne MBC Epyk 9684X", 96, 2550, false, 128, 2550, 114, 260, FORM_X_CACHE),
                new CpuEntry("cpu_mbc_epyk_9734", "Amdyne MBC Epyk 9734", 112, 2200, false, 128, 2480, 110, 252, FORM_DENSE_OR_1P,
                        "beyondstorage:compute_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_9135", "Amdyne MBC Epyk 9135", 16, 3650, false, 128, 920, 68, 164, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_9175f", "Amdyne MBC Epyk 9175F", 16, 4200, true, 128, 1280, 82, 198, FORM_HIGH_CLOCK,
                        "beyondstorage:piezo_oscillator", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_9275f", "Amdyne MBC Epyk 9275F", 24, 4100, true, 128, 1520, 88, 212, FORM_HIGH_CLOCK,
                        "beyondstorage:piezo_oscillator", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_9355", "Amdyne MBC Epyk 9355", 32, 3550, false, 128, 1640, 92, 220, FORM_STANDARD,
                        "beyondstorage:logic_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_9375f", "Amdyne MBC Epyk 9375F", 32, 3800, true, 128, 1860, 98, 234, FORM_HIGH_CLOCK,
                        "beyondstorage:piezo_oscillator", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_9455", "Amdyne MBC Epyk 9455", 48, 3150, false, 128, 2020, 102, 242, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_9555", "Amdyne MBC Epyk 9555", 64, 3200, false, 144, 2360, 110, 258, FORM_STANDARD,
                        "beyondstorage:compute_die", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_9575f", "Amdyne MBC Epyk 9575F", 64, 3300, true, 144, 2580, 116, 272, FORM_HIGH_CLOCK,
                        "beyondstorage:piezo_oscillator", "beyondstorage:graphite_heatspreader"),
                new CpuEntry("cpu_mbc_epyk_9655", "Amdyne MBC Epyk 9655", 96, 2600, false, 160, 2860, 124, 288, FORM_STANDARD,
                        "beyondstorage:optic_bus", "beyondstorage:gold_trace"),
                new CpuEntry("cpu_mbc_epyk_9755", "Amdyne MBC Epyk 9755", 128, 2700, false, 160, 3240, 134, 312, FORM_STANDARD,
                        "beyondstorage:interposer_3d", "beyondstorage:optic_bus"),
                new CpuEntry("cpu_mbc_epyk_9965", "Amdyne MBC Epyk 9965", 192, 2250, false, 160, 3600, 146, 340, FORM_DENSE_OR_1P,
                        "beyondstorage:interposer_3d", "beyondstorage:graphite_heatspreader")
        );
    }
}

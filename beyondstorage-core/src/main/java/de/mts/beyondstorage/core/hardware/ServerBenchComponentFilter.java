package de.mts.beyondstorage.core.hardware;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Pure, deterministic progressive smart filter for the Server Bench left network component drawer.
 *
 * <p>Strictly excludes all non-hardware items regardless of {@code smartFilterEnabled}, and narrows
 * compatible components progressively across Stage 0 (no base), Stage 1 (chassis or standalone
 * blade inserted), and Stage 2 (chassis + mainboard inserted).</p>
 */
public final class ServerBenchComponentFilter {
    private ServerBenchComponentFilter() {
    }

    public enum DrawerCategory {
        ALL("ALL"),
        BASE("BASE"),
        BOARD("BRD"),
        CPU("CPU"),
        RAM("RAM"),
        PCIE("PCIe"),
        DRIVE("DRV"),
        FRONT("FRT");

        private final String shortLabel;

        DrawerCategory(String shortLabel) {
            this.shortLabel = shortLabel;
        }

        public String shortLabel() {
            return this.shortLabel;
        }
    }

    public enum FilterStage {
        STAGE_0_NO_BASE,
        STAGE_1_CHASSIS_ONLY,
        STAGE_1_BLADE_STANDALONE,
        STAGE_2_CHASSIS_AND_BOARD
    }

    public record ComponentCandidate(
            String itemId,
            String displayName,
            boolean serverHardware,
            DrawerCategory category,
            int heightU,
            int minChassisU,
            int maxChassisU,
            String requiredChassisTag,
            boolean sxmBoard,
            boolean bladeItem,
            boolean riserCage,
            int riserRequiredChassisU,
            Set<String> socketIds,
            Set<String> memoryTypes,
            PcieCardHeight cardHeight,
            PcieSlotWidth cardWidth,
            int lanesRequired,
            boolean requiresStorageController,
            String driveFormFactor,
            String driveInterface,
            boolean bezelItem
    ) {
        public ComponentCandidate {
            itemId = (itemId == null) ? "" : itemId;
            displayName = (displayName == null || displayName.isBlank()) ? itemId : displayName;
            category = (category == null) ? DrawerCategory.ALL : category;
            minChassisU = Math.max(1, minChassisU);
            maxChassisU = Math.max(minChassisU, maxChassisU);
            requiredChassisTag = normalizeLower(requiredChassisTag);
            socketIds = normalizeLowerSet(socketIds);
            memoryTypes = normalizeLowerSet(memoryTypes);
            lanesRequired = Math.max(0, lanesRequired);
            driveFormFactor = normalizeLower(driveFormFactor);
            driveInterface = normalizeLower(driveInterface);
        }

        public static ComponentCandidate nonHardware(String itemId) {
            return new ComponentCandidate(
                    itemId, itemId, false, DrawerCategory.ALL,
                    0, 1, 4, "", false, false, false, 0,
                    Set.of(), Set.of(), null, null, 0, false, "", "", false
            );
        }

        public static ComponentCandidate chassis(String itemId, int heightU) {
            return new ComponentCandidate(
                    itemId, itemId, true, DrawerCategory.BASE,
                    Math.max(1, heightU), 1, 4, "", false, false, false, 0,
                    Set.of(), Set.of(), null, null, 0, false, "", "", false
            );
        }

        public static ComponentCandidate board(
                String itemId,
                int minChassisU,
                int maxChassisU,
                String requiredChassisTag,
                boolean sxmBoard,
                Set<String> socketIds,
                Set<String> memoryTypes
        ) {
            return new ComponentCandidate(
                    itemId, itemId, true, DrawerCategory.BOARD,
                    0, minChassisU, maxChassisU, requiredChassisTag, sxmBoard, false, false, 0,
                    socketIds, memoryTypes, null, null, 0, false, "", "", false
            );
        }

        public static ComponentCandidate cpu(String itemId, String socketId) {
            return new ComponentCandidate(
                    itemId, itemId, true, DrawerCategory.CPU,
                    0, 1, 4, "", false, false, false, 0,
                    (socketId == null || socketId.isBlank()) ? Set.of() : Set.of(socketId),
                    Set.of(), null, null, 0, false, "", "", false
            );
        }

        public static ComponentCandidate ram(String itemId, String memoryType) {
            return new ComponentCandidate(
                    itemId, itemId, true, DrawerCategory.RAM,
                    0, 1, 4, "", false, false, false, 0,
                    Set.of(),
                    (memoryType == null || memoryType.isBlank()) ? Set.of() : Set.of(memoryType),
                    null, null, 0, false, "", "", false
            );
        }

        public static ComponentCandidate pcieCard(
                String itemId,
                int minChassisU,
                PcieCardHeight height,
                PcieSlotWidth width,
                int lanesRequired,
                boolean requiresStorageController
        ) {
            return new ComponentCandidate(
                    itemId, itemId, true, DrawerCategory.PCIE,
                    0, minChassisU, 4, "", false, false, false, 0,
                    Set.of(), Set.of(), height, width, lanesRequired, requiresStorageController, "", "", false
            );
        }

        public static ComponentCandidate riser(String itemId, int requiredChassisU) {
            int req = Math.max(1, requiredChassisU);
            return new ComponentCandidate(
                    itemId, itemId, true, DrawerCategory.PCIE,
                    0, req, req, "", false, false, true, req,
                    Set.of(), Set.of(), PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT, 0, false, "", "", false
            );
        }

        public static ComponentCandidate drive(String itemId, String formFactor, String storageInterface) {
            return new ComponentCandidate(
                    itemId, itemId, true, DrawerCategory.DRIVE,
                    0, 1, 4, "", false, false, false, 0,
                    Set.of(), Set.of(), null, null, 0, false, formFactor, storageInterface, false
            );
        }

        public static ComponentCandidate frontModule(String itemId) {
            return new ComponentCandidate(
                    itemId, itemId, true, DrawerCategory.FRONT,
                    0, 1, 4, "", false, false, false, 0,
                    Set.of(), Set.of(), null, null, 0, false, "", "", false
            );
        }

        public static ComponentCandidate bezel(String itemId) {
            return new ComponentCandidate(
                    itemId, itemId, true, DrawerCategory.FRONT,
                    0, 1, 4, "", false, false, false, 0,
                    Set.of(), Set.of(), null, null, 0, false, "", "", true
            );
        }
    }

    public record BenchFilterContext(
            boolean smartFilterEnabled,
            DrawerCategory activeCategoryTab,
            String searchQuery,
            FilterStage stage,
            int chassisHeightU,
            String chassisTag,
            boolean supportsSxm,
            Set<String> allowedFrontModules,
            boolean bladeBackplane,
            Set<String> acceptedSockets,
            String lockedMultiSocketCpuId,
            Set<String> acceptedMemoryTypes,
            List<PcieSlotSpec> freePcieSlots,
            boolean hasInstalledRiser,
            int remainingPcieLanes,
            boolean hasStorageController,
            int chassisMaxDriveBays,
            boolean allowLffSata,
            boolean allowSffSata,
            boolean allowLffSas,
            boolean allowSffSas,
            boolean allowNvme,
            boolean allowLegacyUntypedDrive
    ) {
        public BenchFilterContext {
            activeCategoryTab = (activeCategoryTab == null) ? DrawerCategory.ALL : activeCategoryTab;
            searchQuery = (searchQuery == null) ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
            stage = (stage == null) ? FilterStage.STAGE_0_NO_BASE : stage;
            chassisTag = normalizeLower(chassisTag);
            allowedFrontModules = normalizeLowerSet(allowedFrontModules);
            acceptedSockets = normalizeLowerSet(acceptedSockets);
            lockedMultiSocketCpuId = (lockedMultiSocketCpuId == null) ? "" : lockedMultiSocketCpuId;
            acceptedMemoryTypes = normalizeLowerSet(acceptedMemoryTypes);
            freePcieSlots = (freePcieSlots == null) ? List.of() : List.copyOf(freePcieSlots);
            remainingPcieLanes = Math.max(0, remainingPcieLanes);
            chassisMaxDriveBays = Math.max(0, chassisMaxDriveBays);
        }

        public static BenchFilterContext stage0Empty(boolean smartEnabled, DrawerCategory tab, String search) {
            return new BenchFilterContext(
                    smartEnabled, tab, search, FilterStage.STAGE_0_NO_BASE,
                    0, "", false, Set.of(), false,
                    Set.of(), "", Set.of(), List.of(), false,
                    0, false, 0,
                    false, false, false, false, false, false
            );
        }

        public static BenchFilterContext stage1Chassis(
                boolean smartEnabled,
                DrawerCategory tab,
                String search,
                int chassisHeightU,
                String chassisTag,
                boolean supportsSxm,
                Set<String> allowedFrontModules,
                List<PcieSlotSpec> defaultPcieSlots,
                int chassisMaxDriveBays,
                boolean allowLff,
                boolean allowSff,
                boolean allowNvme
        ) {
            return new BenchFilterContext(
                    smartEnabled, tab, search, FilterStage.STAGE_1_CHASSIS_ONLY,
                    Math.max(1, chassisHeightU), chassisTag, supportsSxm, allowedFrontModules, false,
                    Set.of(), "", Set.of(), defaultPcieSlots, false,
                    Integer.MAX_VALUE, true, chassisMaxDriveBays,
                    allowLff, allowSff, allowLff, allowSff, allowNvme, chassisMaxDriveBays > 0
            );
        }

        public static BenchFilterContext stage2ChassisAndBoard(
                boolean smartEnabled,
                DrawerCategory tab,
                String search,
                int chassisHeightU,
                String chassisTag,
                boolean supportsSxm,
                Set<String> allowedFrontModules,
                boolean bladeBackplane,
                Set<String> acceptedSockets,
                String lockedMultiSocketCpuId,
                Set<String> acceptedMemoryTypes,
                List<PcieSlotSpec> freePcieSlots,
                boolean hasInstalledRiser,
                int remainingPcieLanes,
                boolean hasStorageController,
                int chassisMaxDriveBays,
                boolean allowLffSata,
                boolean allowSffSata,
                boolean allowLffSas,
                boolean allowSffSas,
                boolean allowNvme,
                boolean allowLegacyUntypedDrive
        ) {
            return new BenchFilterContext(
                    smartEnabled, tab, search, FilterStage.STAGE_2_CHASSIS_AND_BOARD,
                    Math.max(1, chassisHeightU), chassisTag, supportsSxm, allowedFrontModules, bladeBackplane,
                    acceptedSockets, lockedMultiSocketCpuId, acceptedMemoryTypes, freePcieSlots, hasInstalledRiser,
                    remainingPcieLanes, hasStorageController, chassisMaxDriveBays,
                    allowLffSata, allowSffSata, allowLffSas, allowSffSas, allowNvme, allowLegacyUntypedDrive
            );
        }
    }

    public static List<ComponentCandidate> filter(List<ComponentCandidate> candidates, BenchFilterContext ctx) {
        Objects.requireNonNull(candidates, "candidates");
        Objects.requireNonNull(ctx, "ctx");
        List<ComponentCandidate> out = new ArrayList<>();
        for (ComponentCandidate c : candidates) {
            if (matches(c, ctx)) {
                out.add(c);
            }
        }
        return out;
    }

    public static boolean matches(ComponentCandidate c, BenchFilterContext ctx) {
        if (c == null || !c.serverHardware()) {
            return false;
        }
        if (ctx.activeCategoryTab() != DrawerCategory.ALL && c.category() != ctx.activeCategoryTab()) {
            return false;
        }
        if (!ctx.searchQuery().isEmpty()) {
            String q = ctx.searchQuery();
            String idLower = c.itemId().toLowerCase(Locale.ROOT);
            String nameLower = c.displayName().toLowerCase(Locale.ROOT);
            if (!idLower.contains(q) && !nameLower.contains(q)) {
                return false;
            }
        }
        if (!ctx.smartFilterEnabled()) {
            return true;
        }

        return switch (ctx.stage()) {
            case STAGE_0_NO_BASE ->
                    ctx.activeCategoryTab() != DrawerCategory.ALL || c.category() == DrawerCategory.BASE;
            case STAGE_1_BLADE_STANDALONE -> matchesBladeStandalone(c, ctx);
            case STAGE_1_CHASSIS_ONLY -> matchesStage1Chassis(c, ctx);
            case STAGE_2_CHASSIS_AND_BOARD -> matchesStage2Full(c, ctx);
        };
    }

    private static boolean matchesBladeStandalone(ComponentCandidate c, BenchFilterContext ctx) {
        return switch (c.category()) {
            case CPU -> !c.bladeItem()
                    && intersects(c.socketIds(), ctx.acceptedSockets())
                    && (ctx.lockedMultiSocketCpuId().isEmpty() || ctx.lockedMultiSocketCpuId().equals(c.itemId()));
            case RAM -> intersects(c.memoryTypes(), ctx.acceptedMemoryTypes());
            case BASE -> ctx.activeCategoryTab() == DrawerCategory.BASE;
            default -> false;
        };
    }

    private static boolean matchesStage1Chassis(ComponentCandidate c, BenchFilterContext ctx) {
        return switch (c.category()) {
            case BASE -> ctx.activeCategoryTab() == DrawerCategory.BASE;
            case BOARD -> c.minChassisU() <= ctx.chassisHeightU()
                    && ctx.chassisHeightU() <= c.maxChassisU()
                    && chassisTagMatches(c, ctx)
                    && (!c.sxmBoard() || ctx.supportsSxm());
            case PCIE -> matchesStage1Pcie(c, ctx);
            case FRONT -> matchesFrontOrBezel(c, ctx);
            case DRIVE -> ctx.chassisMaxDriveBays() > 0 && matchesDriveFlags(c, ctx);
            case CPU, RAM -> ctx.activeCategoryTab() == c.category();
            default -> false;
        };
    }

    private static boolean matchesStage2Full(ComponentCandidate c, BenchFilterContext ctx) {
        return switch (c.category()) {
            case BASE, BOARD -> ctx.activeCategoryTab() == c.category();
            case CPU -> {
                if (ctx.bladeBackplane()) {
                    yield c.bladeItem() && c.minChassisU() <= ctx.chassisHeightU() && chassisTagMatches(c, ctx);
                }
                yield !c.bladeItem()
                        && intersects(c.socketIds(), ctx.acceptedSockets())
                        && (ctx.lockedMultiSocketCpuId().isEmpty() || ctx.lockedMultiSocketCpuId().equals(c.itemId()));
            }
            case RAM -> !ctx.bladeBackplane() && intersects(c.memoryTypes(), ctx.acceptedMemoryTypes());
            case PCIE -> matchesStage2Pcie(c, ctx);
            case DRIVE -> matchesDriveFlags(c, ctx);
            case FRONT -> matchesFrontOrBezel(c, ctx);
            default -> false;
        };
    }

    private static boolean matchesStage1Pcie(ComponentCandidate c, BenchFilterContext ctx) {
        if (c.minChassisU() > ctx.chassisHeightU() || !chassisTagMatches(c, ctx)) {
            return false;
        }
        if (c.riserCage()) {
            return c.riserRequiredChassisU() == ctx.chassisHeightU();
        }
        if (c.cardHeight() == null || c.cardWidth() == null) {
            return true;
        }
        if (c.cardHeight() == PcieCardHeight.SXM_MEZZANINE && !ctx.supportsSxm()) {
            return false;
        }
        if (!ctx.freePcieSlots().isEmpty()) {
            for (PcieSlotSpec slot : ctx.freePcieSlots()) {
                if (slot.physicallyFits(c.cardHeight(), c.cardWidth())) {
                    return true;
                }
            }
            return false;
        }
        if (ctx.chassisHeightU() == 1) {
            return c.cardHeight() == PcieCardHeight.LOW_PROFILE && c.cardWidth() == PcieSlotWidth.SINGLE_SLOT;
        }
        return true;
    }

    private static boolean matchesStage2Pcie(ComponentCandidate c, BenchFilterContext ctx) {
        if (c.minChassisU() > ctx.chassisHeightU() || !chassisTagMatches(c, ctx)) {
            return false;
        }
        if (c.riserCage()) {
            return !ctx.hasInstalledRiser() && c.riserRequiredChassisU() == ctx.chassisHeightU();
        }
        int effLanes = c.requiresStorageController() ? 0 : c.lanesRequired();
        if (effLanes > ctx.remainingPcieLanes()) {
            return false;
        }
        if (c.requiresStorageController() && (!ctx.hasStorageController() || ctx.chassisMaxDriveBays() <= 0)) {
            return false;
        }
        if (c.cardHeight() == null || c.cardWidth() == null) {
            return true;
        }
        if (ctx.freePcieSlots().isEmpty()) {
            return false;
        }
        for (PcieSlotSpec slot : ctx.freePcieSlots()) {
            if (slot.maxLanes() <= 0) {
                if (slot.physicallyFits(c.cardHeight(), c.cardWidth())) {
                    return true;
                }
            } else if (slot.canFit(c.cardHeight(), c.cardWidth(), effLanes)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesFrontOrBezel(ComponentCandidate c, BenchFilterContext ctx) {
        if (c.bezelItem()) {
            return true;
        }
        if (ctx.allowedFrontModules().isEmpty()) {
            return true;
        }
        return ctx.allowedFrontModules().contains(c.itemId().toLowerCase(Locale.ROOT));
    }

    private static boolean matchesDriveFlags(ComponentCandidate c, BenchFilterContext ctx) {
        String ff = c.driveFormFactor();
        String iface = c.driveInterface();
        if (ff.contains("nvme") || iface.contains("nvme")) {
            return ctx.allowNvme();
        }
        if ("sas".equals(iface)) {
            return "lff".equals(ff) ? ctx.allowLffSas() : ctx.allowSffSas();
        }
        if (!ff.isEmpty() || !iface.isEmpty()) {
            return "sff".equals(ff) ? ctx.allowSffSata() : ctx.allowLffSata();
        }
        return ctx.allowLegacyUntypedDrive();
    }

    private static boolean chassisTagMatches(ComponentCandidate c, BenchFilterContext ctx) {
        return c.requiredChassisTag().isEmpty() || c.requiredChassisTag().equals(ctx.chassisTag());
    }

    private static boolean intersects(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return false;
        }
        for (String s : a) {
            if (b.contains(s)) {
                return true;
            }
        }
        return false;
    }

    public static String formatContextBanner(BenchFilterContext ctx) {
        if (!ctx.smartFilterEnabled()) {
            return "FILTER: ALL HARDWARE";
        }
        return switch (ctx.stage()) {
            case STAGE_0_NO_BASE -> "FILTER: BASE CHASSIS";
            case STAGE_1_BLADE_STANDALONE -> {
                String sock = ctx.acceptedSockets().isEmpty() ? "BLADE" : String.join("/", ctx.acceptedSockets());
                String mem = ctx.acceptedMemoryTypes().isEmpty() ? "ANY" : upperJoin(ctx.acceptedMemoryTypes());
                yield "FILTER: BLADE | " + sock + " | " + mem;
            }
            case STAGE_1_CHASSIS_ONLY -> "FILTER: " + ctx.chassisHeightU() + "U CHASSIS";
            case STAGE_2_CHASSIS_AND_BOARD -> {
                if (ctx.bladeBackplane()) {
                    yield "FILTER: " + ctx.chassisHeightU() + "U | BLADE_BAY";
                }
                String sock = ctx.acceptedSockets().isEmpty() ? "ANY" : String.join("/", ctx.acceptedSockets());
                String mem = ctx.acceptedMemoryTypes().isEmpty() ? "ANY" : upperJoin(ctx.acceptedMemoryTypes());
                yield "FILTER: " + ctx.chassisHeightU() + "U | " + sock + " | " + mem;
            }
        };
    }

    private static String upperJoin(Set<String> values) {
        StringBuilder sb = new StringBuilder();
        for (String v : values) {
            if (!sb.isEmpty()) {
                sb.append('/');
            }
            sb.append(v.toUpperCase(Locale.ROOT));
        }
        return sb.toString();
    }

    private static String normalizeLower(String raw) {
        return (raw == null) ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    private static Set<String> normalizeLowerSet(Set<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return Set.of();
        }
        Set<String> set = new LinkedHashSet<>(raw.size());
        for (String entry : raw) {
            if (entry != null) {
                String norm = entry.trim().toLowerCase(Locale.ROOT);
                if (!norm.isEmpty()) {
                    set.add(norm);
                }
            }
        }
        return set.isEmpty() ? Set.of() : Collections.unmodifiableSet(set);
    }
}

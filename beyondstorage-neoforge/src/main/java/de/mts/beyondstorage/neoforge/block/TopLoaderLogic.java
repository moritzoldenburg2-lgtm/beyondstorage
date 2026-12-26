package de.mts.beyondstorage.neoforge.block;

import de.mts.beyondstorage.neoforge.blockentity.TopLoaderRenderState;
import de.mts.beyondstorage.neoforge.client.model.FrontModuleStitcher;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareCategory;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.BezelCatalog;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Pure, headless-testable Top-Loader storage drawer port-budget, drive validation,
 * stable {@code bayIndex} assignment, and render-state builder helpers.
 *
 * <p>Has <strong>zero</strong> {@code BlockEntity}, {@code FMLLoader}, or
 * {@code BuiltInRegistries} dependencies so it executes safely in headless JUnit 5 tests.
 */
public final class TopLoaderLogic {
    private TopLoaderLogic() {
    }

    public record TopLoaderPortBudget(
            int activeSataSasPorts,
            int totalSasPorts,
            int usedSasPorts,
            int totalControllerPorts,
            int installedSataSasDrives
    ) {
        public TopLoaderPortBudget(int activeSataSasPorts, int totalSasPorts, int usedSasPorts) {
            this(activeSataSasPorts, totalSasPorts, usedSasPorts, totalSasPorts, usedSasPorts);
        }

        public int remainingSasPorts() {
            return Math.max(0, this.totalSasPorts - this.usedSasPorts);
        }

        public int sataPorts() {
            return Math.max(0, this.totalControllerPorts - this.totalSasPorts);
        }
    }

    public static TopLoaderPortBudget computeTopLoaderPortBudget(
            @Nullable ServerHardwareComponent hw,
            @Nullable HardwareLookup lookup
    ) {
        if (hw == null || lookup == null) {
            return new TopLoaderPortBudget(0, 0, 0, 0, 0);
        }
        HardwareDefinition chassis = lookup.findByItem(hw.chassisId()).orElse(null);
        HardwareDefinition board = lookup.findByItem(hw.boardId()).orElse(null);
        if (chassis == null || board == null) {
            return new TopLoaderPortBudget(0, 0, 0, 0, 0);
        }

        int frontSataSasBays = 0;
        for (Identifier frontId : hw.frontModules()) {
            HardwareDefinition frontDef = lookup.findByItem(frontId).orElse(null);
            if (frontDef != null && frontDef.parsedCategory().orElse(null) == HardwareCategory.FRONT_MODULE) {
                frontSataSasBays += Math.max(0, frontDef.slots().frontLffBays());
                frontSataSasBays += Math.max(0, frontDef.slots().frontSffBays());
            }
        }
        int totalSataSasBays = frontSataSasBays + Math.max(0, chassis.slots().internalSataSasBays());

        int addDriveBays = 0;
        int addSataPorts = 0;
        int addSasPorts = 0;
        for (Identifier cardId : hw.cardIds()) {
            HardwareDefinition cardDef = lookup.findByItem(cardId).orElse(null);
            if (cardDef != null && cardDef.parsedCategory().orElse(null) == HardwareCategory.EXPANSION_CARD) {
                addDriveBays += Math.max(0, cardDef.modifiers().addDriveBays());
                addSataPorts += Math.max(0, cardDef.modifiers().addSataPorts());
                addSasPorts += Math.max(0, cardDef.modifiers().addSasPorts());
            }
        }

        int sataPorts = Math.max(0, board.slots().onboardDrivePorts()) + addSataPorts + addDriveBays;
        int sasPorts = Math.max(0, board.slots().onboardSataSasPorts()) + addSasPorts;
        int totalControllerPorts = sataPorts + sasPorts;
        int activePorts = Math.min(TopLoaderGeometry.BAY_COUNT, Math.min(totalSataSasBays, totalControllerPorts));

        int sasDriveCount = 0;
        int sataDriveCount = 0;
        for (ServerHardwareComponent.DriveRef ref : hw.drives()) {
            if (isNvmeDrive(ref.driveItemId(), lookup)) {
                continue;
            }
            if (isSasDrive(ref.driveItemId(), lookup)) {
                sasDriveCount++;
            } else {
                sataDriveCount++;
            }
        }
        int sataOverflowToSas = Math.max(0, sataDriveCount - sataPorts);
        int usedSasPorts = Math.min(sasPorts, sasDriveCount + sataOverflowToSas);
        int installedSataSasDrives = sasDriveCount + sataDriveCount;
        return new TopLoaderPortBudget(activePorts, sasPorts, usedSasPorts, totalControllerPorts, installedSataSasDrives);
    }

    public static int[] assignStableBayIndices(List<ServerHardwareComponent.DriveRef> drives) {
        int[] result = new int[drives.size()];
        Arrays.fill(result, -1);
        boolean[] occupied = new boolean[TopLoaderGeometry.BAY_COUNT];

        // Pass 1: preserve valid explicit bayIndex assignments.
        for (int i = 0; i < drives.size(); i++) {
            int bay = drives.get(i).bayIndex();
            if (bay >= 0 && bay < TopLoaderGeometry.BAY_COUNT && !occupied[bay]) {
                occupied[bay] = true;
                result[i] = bay;
            }
        }
        // Pass 2: place legacy (-1) or colliding drives sequentially into first free slot.
        int cursor = 0;
        for (int i = 0; i < drives.size(); i++) {
            if (result[i] >= 0) {
                continue;
            }
            while (cursor < TopLoaderGeometry.BAY_COUNT && occupied[cursor]) {
                cursor++;
            }
            if (cursor < TopLoaderGeometry.BAY_COUNT) {
                occupied[cursor] = true;
                result[i] = cursor;
                cursor++;
            }
        }
        return result;
    }

    public static List<ServerHardwareComponent.DriveRef> normalizeDriveBayIndices(
            List<ServerHardwareComponent.DriveRef> drives
    ) {
        int[] assigned = assignStableBayIndices(drives);
        List<ServerHardwareComponent.DriveRef> out = new ArrayList<>(drives.size());
        for (int i = 0; i < drives.size(); i++) {
            ServerHardwareComponent.DriveRef ref = drives.get(i);
            int bay = assigned[i];
            out.add(bay >= 0 ? ref.withBayIndex(bay) : ref);
        }
        return out;
    }

    public static boolean isNvmeDrive(@Nullable Identifier driveItemId, @Nullable HardwareLookup lookup) {
        if (driveItemId == null) {
            return false;
        }
        if (driveItemId.getPath().startsWith("nvme_")) {
            return true;
        }
        if (lookup != null) {
            HardwareDefinition def = lookup.findByItem(driveItemId).orElse(null);
            if (def != null) {
                String ff = def.compatibility().formFactor().orElse("").toLowerCase(Locale.ROOT);
                String iface = def.compatibility().storageInterface().orElse("").toLowerCase(Locale.ROOT);
                return "nvme".equals(ff) || "nvme".equals(iface);
            }
        }
        return false;
    }

    public static boolean isSasDrive(@Nullable Identifier driveItemId, @Nullable HardwareLookup lookup) {
        if (driveItemId == null) {
            return false;
        }
        if (driveItemId.getPath().startsWith("sas_ssd_")) {
            return true;
        }
        if (lookup != null) {
            HardwareDefinition def = lookup.findByItem(driveItemId).orElse(null);
            if (def != null) {
                String iface = def.compatibility().storageInterface().orElse("").toLowerCase(Locale.ROOT);
                return "sas".equals(iface);
            }
        }
        return false;
    }

    public static boolean isAllowedTopLoaderDrive(@Nullable Identifier driveItemId, @Nullable HardwareLookup lookup) {
        if (driveItemId == null) {
            return false;
        }
        String path = driveItemId.getPath();
        if (path.startsWith("nvme_")) {
            return false;
        }
        if (path.startsWith("hdd_item_t") || path.startsWith("hdd_fluid_t")
                || path.startsWith("sata_ssd_item_t") || path.startsWith("sata_ssd_fluid_t")
                || path.startsWith("sas_ssd_item_t") || path.startsWith("sas_ssd_fluid_t")) {
            return true;
        }
        if (lookup != null) {
            HardwareDefinition def = lookup.findByItem(driveItemId).orElse(null);
            if (def != null && def.parsedCategory().orElse(null) == HardwareCategory.DRIVE) {
                return !isNvmeDrive(driveItemId, lookup);
            }
        }
        return false;
    }

    /**
     * Validates inserting {@code driveItemId} into empty top-loader bay {@code slotIndex}.
     *
     * @return {@code null} if allowed, or the translation key of the rejection reason.
     */
    public static @Nullable String validateTopLoaderDriveInsert(
            TopLoaderPortBudget budget,
            int slotIndex,
            @Nullable Identifier driveItemId,
            @Nullable HardwareLookup lookup
    ) {
        if (slotIndex < 0 || slotIndex >= TopLoaderGeometry.BAY_COUNT || slotIndex >= budget.activeSataSasPorts()) {
            return "beyondstorage.ui.toploader.msg_no_port";
        }
        if (driveItemId == null) {
            return "beyondstorage.ui.toploader.msg_invalid_drive";
        }
        if (isNvmeDrive(driveItemId, lookup)) {
            return "beyondstorage.ui.toploader.msg_nvme_rejected";
        }
        if (!isAllowedTopLoaderDrive(driveItemId, lookup)) {
            return "beyondstorage.ui.toploader.msg_invalid_drive";
        }
        if (isSasDrive(driveItemId, lookup) && budget.remainingSasPorts() <= 0) {
            return "beyondstorage.ui.toploader.msg_sas_port_required";
        }
        return null;
    }

    public static TopLoaderRenderState buildTopLoaderRenderState(
            int baseU,
            boolean powered,
            @Nullable ServerHardwareComponent hw,
            @Nullable HardwareLookup lookup
    ) {
        if (hw == null) {
            return TopLoaderRenderState.EMPTY;
        }
        TopLoaderPortBudget budget = computeTopLoaderPortBudget(hw, lookup);
        List<Byte> rawFront = FrontModuleStitcher.encodeRawKinds(TopLoaderGeometry.DRAWER_HEIGHT_U, hw.frontModules());
        List<Byte> frontSimple = new ArrayList<>(TopLoaderRenderState.FRONT_SLOT_COUNT);
        for (int i = 0; i < TopLoaderRenderState.FRONT_SLOT_COUNT; i++) {
            byte raw = (i < rawFront.size()) ? rawFront.get(i) : FrontModuleStitcher.RAW_BLANK;
            frontSimple.add(raw == FrontModuleStitcher.RAW_FAN ? (byte) 1 : (byte) 0);
        }

        byte[] kinds = new byte[TopLoaderGeometry.BAY_COUNT];
        byte[] tiers = new byte[TopLoaderGeometry.BAY_COUNT];
        int[] assigned = assignStableBayIndices(hw.drives());
        for (int i = 0; i < hw.drives().size(); i++) {
            int bay = assigned[i];
            if (bay < 0 || bay >= TopLoaderGeometry.BAY_COUNT) {
                continue;
            }
            Identifier id = hw.drives().get(i).driveItemId();
            kinds[bay] = TopLoaderRenderState.encodeDriveKind(id);
            tiers[bay] = TopLoaderRenderState.encodeDriveTier(id);
        }
        List<Byte> kindList = new ArrayList<>(TopLoaderGeometry.BAY_COUNT);
        List<Byte> tierList = new ArrayList<>(TopLoaderGeometry.BAY_COUNT);
        for (int i = 0; i < TopLoaderGeometry.BAY_COUNT; i++) {
            kindList.add(kinds[i]);
            tierList.add(tiers[i]);
        }
        byte bezelKind = BezelCatalog.kindOf(hw.bezelId());
        return new TopLoaderRenderState(
                baseU, powered, false, frontSimple, budget.activeSataSasPorts(), kindList, tierList, bezelKind
        );
    }
}

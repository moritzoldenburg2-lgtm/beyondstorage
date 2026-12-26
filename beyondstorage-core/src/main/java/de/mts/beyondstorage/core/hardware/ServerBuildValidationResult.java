package de.mts.beyondstorage.core.hardware;

import java.util.List;
import java.util.Objects;

/**
 * Immutable result emitted by {@link ServerBuildValidator}.
 */
public record ServerBuildValidationResult(
        boolean valid,
        List<BuildError> errors,
        int usedPcieLanes,
        int availablePcieLanes,
        int availableRamSlots,
        int totalDrivePorts,
        int installedDriveCount,
        int thermalDensitySurchargeHu,
        int totalNicPorts,
        long aggregateNicMbps,
        boolean mlagCapable
) {
    /**
     * Error codes produced during deterministic server hardware compatibility validation.
     */
    public enum BuildErrorCode {
        CHASSIS_BOARD_MISMATCH,
        RISER_CHASSIS_MISMATCH,
        MISSING_CPU,
        TOO_MANY_CPUS,
        CPU_SOCKET_MISMATCH,
        CPU_MODEL_MISMATCH_MULTI_SOCKET,
        RAM_GENERATION_MISMATCH,
        RAM_CHANNEL_LIMIT_EXCEEDED,
        HEIGHT_OR_WIDTH_EXCEEDED,
        RISER_SLOT_CAPACITY_EXCEEDED,
        PCIE_LANE_BUDGET_EXCEEDED,
        EXPANDER_WITHOUT_HBA,
        DRIVE_PORT_BUDGET_EXCEEDED
    }

    /**
     * Structured validation error entry.
     */
    public record BuildError(BuildErrorCode code, String subjectId, String message) {
        public BuildError {
            Objects.requireNonNull(code, "code");
            subjectId = subjectId == null ? "" : subjectId;
            message = message == null ? "" : message;
        }

        public BuildError(BuildErrorCode code, String message) {
            this(code, "", message);
        }
    }

    public ServerBuildValidationResult {
        Objects.requireNonNull(errors, "errors");
        errors = List.copyOf(errors);
        if (usedPcieLanes < 0) {
            throw new IllegalArgumentException("usedPcieLanes must be >= 0: " + usedPcieLanes);
        }
        if (availablePcieLanes < 0) {
            throw new IllegalArgumentException("availablePcieLanes must be >= 0: " + availablePcieLanes);
        }
        if (availableRamSlots < 0) {
            throw new IllegalArgumentException("availableRamSlots must be >= 0: " + availableRamSlots);
        }
        if (totalDrivePorts < 0) {
            throw new IllegalArgumentException("totalDrivePorts must be >= 0: " + totalDrivePorts);
        }
        if (installedDriveCount < 0) {
            throw new IllegalArgumentException("installedDriveCount must be >= 0: " + installedDriveCount);
        }
        if (thermalDensitySurchargeHu < 0) {
            throw new IllegalArgumentException("thermalDensitySurchargeHu must be >= 0: " + thermalDensitySurchargeHu);
        }
        if (totalNicPorts < 0) {
            throw new IllegalArgumentException("totalNicPorts must be >= 0: " + totalNicPorts);
        }
        if (aggregateNicMbps < 0L) {
            throw new IllegalArgumentException("aggregateNicMbps must be >= 0: " + aggregateNicMbps);
        }
    }

    /**
     * Returns {@code true} if {@link #errors()} contains at least one error with the given {@code code}.
     */
    public boolean hasError(BuildErrorCode code) {
        Objects.requireNonNull(code, "code");
        for (BuildError error : this.errors) {
            if (error.code() == code) {
                return true;
            }
        }
        return false;
    }
}

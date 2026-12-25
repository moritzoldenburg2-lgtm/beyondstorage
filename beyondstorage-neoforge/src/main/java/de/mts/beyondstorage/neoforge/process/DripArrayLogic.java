package de.mts.beyondstorage.neoforge.process;

import de.mts.beyondstorage.neoforge.block.SilicaCatalyst;
import de.mts.beyondstorage.neoforge.block.StalactiteVariant;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.Set;

/**
 * Pure, FML-free domain rules for the early-game drip array
 * ({@code silica_matrix}, {@code silicon_stalactite}, and {@code condensate_basin}).
 */
public final class DripArrayLogic {
    public static final int MAX_STALACTITE_AGE = 2;
    public static final int MAX_DRIP_SCAN_AIR_BLOCKS = 8;
    public static final int DRIP_AMOUNT_MB = 250;
    public static final int BASIN_CAPACITY_MB = 4_000;
    public static final int BOULE_FLUID_COST_MB = 1_000;
    public static final int BOULE_CRYSTALLIZATION_TICKS = 100;

    public static final Identifier LIQUID_MONOSILICON_ID =
            Identifier.fromNamespaceAndPath("beyondstorage", "liquid_monosilicon");
    public static final Identifier DOPED_PHOTONIC_FLUID_ID =
            Identifier.fromNamespaceAndPath("beyondstorage", "doped_photonic_fluid");
    public static final Identifier DIELECTRIC_COOLANT_ID =
            Identifier.fromNamespaceAndPath("beyondstorage", "dielectric_coolant");

    private static final Set<Identifier> SILICON_CATALYST_BLOCKS = Set.of(
            Identifier.fromNamespaceAndPath("minecraft", "quartz_block"),
            Identifier.fromNamespaceAndPath("minecraft", "smooth_quartz"),
            Identifier.fromNamespaceAndPath("minecraft", "chiseled_quartz_block"),
            Identifier.fromNamespaceAndPath("minecraft", "quartz_pillar"),
            Identifier.fromNamespaceAndPath("minecraft", "quartz_bricks")
    );

    private static final Set<Identifier> PHOTONIC_CATALYST_BLOCKS = Set.of(
            Identifier.fromNamespaceAndPath("minecraft", "amethyst_block"),
            Identifier.fromNamespaceAndPath("minecraft", "budding_amethyst")
    );

    private DripArrayLogic() {
    }

    public static SilicaCatalyst classifyCatalystBlock(@Nullable Identifier blockId, boolean inSilicateOresTag) {
        if (inSilicateOresTag) {
            return SilicaCatalyst.SILICON;
        }
        if (blockId == null) {
            return SilicaCatalyst.NONE;
        }
        if (SILICON_CATALYST_BLOCKS.contains(blockId)) {
            return SilicaCatalyst.SILICON;
        }
        if (PHOTONIC_CATALYST_BLOCKS.contains(blockId)) {
            return SilicaCatalyst.PHOTONIC;
        }
        return SilicaCatalyst.NONE;
    }

    public static @Nullable StalactiteVariant variantForCatalyst(SilicaCatalyst catalyst) {
        return switch (catalyst) {
            case SILICON -> StalactiteVariant.SILICON;
            case PHOTONIC -> StalactiteVariant.PHOTONIC;
            case NONE -> null;
        };
    }

    /**
     * Resolves how many millibuckets of {@code incomingFluid} a basin can accept without mixing.
     */
    public static int computeAcceptedFluidMb(
            @Nullable Identifier currentFluid,
            int currentAmountMb,
            Identifier incomingFluid,
            int incomingMb
    ) {
        if (incomingMb <= 0) {
            return 0;
        }
        int clampedCurrent = Math.max(0, Math.min(BASIN_CAPACITY_MB, currentAmountMb));
        if (clampedCurrent == 0 || currentFluid == null) {
            return Math.min(BASIN_CAPACITY_MB, incomingMb);
        }
        if (!currentFluid.equals(incomingFluid)) {
            return 0;
        }
        return Math.min(BASIN_CAPACITY_MB - clampedCurrent, incomingMb);
    }

    /**
     * Advances the passive 0-FE crystallization timer inside {@code condensate_basin}.
     */
    public static CrystallizationStepResult tickCrystallization(
            @Nullable Identifier fluidId,
            int amountMb,
            boolean hasBoule,
            int currentTimer
    ) {
        if (!hasBoule && LIQUID_MONOSILICON_ID.equals(fluidId) && amountMb >= BOULE_FLUID_COST_MB) {
            int nextTimer = Math.max(0, currentTimer) + 1;
            if (nextTimer >= BOULE_CRYSTALLIZATION_TICKS) {
                return new CrystallizationStepResult(amountMb - BOULE_FLUID_COST_MB, true, 0, true);
            }
            return new CrystallizationStepResult(amountMb, false, nextTimer, false);
        }
        return new CrystallizationStepResult(amountMb, hasBoule, 0, false);
    }

    /**
     * Scans vertically downward from a mature stalactite position through air up to
     * {@link #MAX_DRIP_SCAN_AIR_BLOCKS} blocks.
     *
     * @param columnBelowIsAir      air flags for offsets {@code 1..N} below the stalactite
     * @param columnBelowIsBasin    basin flags for offsets {@code 1..N} below the stalactite
     * @return 0-based index of the receiving basin, or {@code -1} if blocked or out of range
     */
    public static int findDripTargetIndex(boolean[] columnBelowIsAir, boolean[] columnBelowIsBasin) {
        int limit = Math.min(MAX_DRIP_SCAN_AIR_BLOCKS, Math.min(columnBelowIsAir.length, columnBelowIsBasin.length));
        for (int i = 0; i < limit; i++) {
            if (columnBelowIsAir[i]) {
                continue;
            }
            return columnBelowIsBasin[i] ? i : -1;
        }
        return -1;
    }

    public static int fluidColorArgb(@Nullable Identifier fluidId) {
        if (DOPED_PHOTONIC_FLUID_ID.equals(fluidId)) {
            return 0xFFA855F7;
        }
        if (DIELECTRIC_COOLANT_ID.equals(fluidId)) {
            return 0xFF06B6D4;
        }
        if (LIQUID_MONOSILICON_ID.equals(fluidId)) {
            return 0xFFCBD5E1;
        }
        return 0xFF38BDF8;
    }

    public record CrystallizationStepResult(int newAmountMb, boolean newHasBoule, int newTimer, boolean completedNow) {
    }
}

package de.mts.beyondstorage.core.research;

import de.mts.beyondstorage.core.compute.ComputePoolState;
import de.mts.beyondstorage.core.compute.ComputeProfile;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResearchManagerTest {
    @Test
    void complexityCalculatorMatchesFormulasAndGuardsOverflow() {
        // C = W_base + 2*I_max + 5*R_types + 3*D_avg + T_mod
        assertEquals(10L + 18L + 20L + 15L + 7L, ComplexityCalculator.calculateComplexity(10, 9, 4, 5, 7));
        assertEquals(1L, ComplexityCalculator.calculateComplexity(0, 0, 0, 0, 0));
        assertEquals(1L, ComplexityCalculator.calculateComplexity(-5, 0, 0, 0, 0));

        assertEquals(4, ComplexityCalculator.calculateExponentialCpuCores(4, 1));
        assertEquals(8, ComplexityCalculator.calculateExponentialCpuCores(4, 2));
        assertEquals(16, ComplexityCalculator.calculateExponentialCpuCores(4, 3));
        assertEquals(ComplexityCalculator.MAX_EXPONENTIAL_CPU_CORES,
                ComplexityCalculator.calculateExponentialCpuCores(4, 25));

        assertEquals(0L, ComplexityCalculator.calculateVirtualizedFeCost(0L, 20_000));
        assertEquals(200L, ComplexityCalculator.calculateVirtualizedFeCost(100L, 20_000));
        assertEquals(350L, ComplexityCalculator.calculateVirtualizedFeCost(100L, 35_000));
        assertEquals(1L, ComplexityCalculator.calculateVirtualizedFeCost(1L, 1));
        assertEquals(Long.MAX_VALUE, ComplexityCalculator.calculateVirtualizedFeCost(Long.MAX_VALUE, 20_000));

        // Phase 2.1: STEP_COST_MHZ_TICKS and stepTicksForClockMhz
        assertEquals(20_000, de.mts.beyondstorage.core.CoreConstants.STEP_COST_MHZ_TICKS);
        assertEquals(1, de.mts.beyondstorage.core.CoreConstants.stepTicksForClockMhz(0));
        assertEquals(1, de.mts.beyondstorage.core.CoreConstants.stepTicksForClockMhz(-500));
        assertEquals(8, de.mts.beyondstorage.core.CoreConstants.stepTicksForClockMhz(2_500));
        assertEquals(4, de.mts.beyondstorage.core.CoreConstants.stepTicksForClockMhz(5_000));
        assertEquals(1, de.mts.beyondstorage.core.CoreConstants.stepTicksForClockMhz(40_000));

        // Phase 2.1: GCU formulas
        assertEquals(5_000L, ComplexityCalculator.calculateHardwareRequiredGcu(0L));
        assertEquals(5_000L, ComplexityCalculator.calculateHardwareRequiredGcu(1L));
        assertEquals(Math.round(5_000.0 * Math.pow(10.0, 1.4)),
                ComplexityCalculator.calculateHardwareRequiredGcu(10L));
        assertEquals(1L, ComplexityCalculator.calculateRecipeAnalysisGcu(0, 0, 0));
        assertEquals(1_500L * (3L + 2L) * (1L + 2L),
                ComplexityCalculator.calculateRecipeAnalysisGcu(3, 1, 2));
        assertEquals(Long.MAX_VALUE,
                ComplexityCalculator.calculateRecipeAnalysisGcu(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE));

        // Phase 2.1: Parameterized 3-arg calculateExponentialCpuCores
        assertEquals(4, ComplexityCalculator.calculateExponentialCpuCores(4, 3, 10_000));
        assertEquals((int) Math.ceil(4.0 * Math.pow(1.35, 2)),
                ComplexityCalculator.calculateExponentialCpuCores(4, 3, 13_500));
        assertEquals((int) Math.ceil(4.0 * Math.pow(1.65, 2)),
                ComplexityCalculator.calculateExponentialCpuCores(4, 3, 16_500));
        assertEquals((int) Math.ceil(4.0 * Math.pow(1.85, 2)),
                ComplexityCalculator.calculateExponentialCpuCores(4, 3, 18_500));
        assertEquals(16, ComplexityCalculator.calculateExponentialCpuCores(4, 3, 20_000));
        assertEquals((int) Math.ceil(4.0 * Math.pow(2.1, 2)),
                ComplexityCalculator.calculateExponentialCpuCores(4, 3, 21_000));
        assertEquals(ComplexityCalculator.MAX_EXPONENTIAL_CPU_CORES,
                ComplexityCalculator.calculateExponentialCpuCores(4, 50, 21_000));
    }

    @Test
    void tier1HardwareAnalysisWithSlowGpuFractionalAccumulatorAndAutoLoad() {
        ComputePoolState pool = new ComputePoolState();
        // Slow 1 GCU/s GPU => takes exactly 40 ticks (2 seconds) for 2 GCU!
        pool.reconfigureTotals(4, 2, 0, 0, 1_024L, 1, 1L, 1_000L, 0);

        ResearchManager rm = new ResearchManager();
        EmulationKernelSpec furnace = new EmulationKernelSpec(
                (short) 1, EnergyClass.CLASS_A_MATERIAL_FE, ResearchTier.TIER_1_DIRECT,
                true, false, 2L, 512L, 20_000, 100, 1
        );
        rm.registerKernel(furnace);

        assertFalse(rm.isRecipeVirtualizableNow((short) 1, 42));
        assertEquals(ResearchStartResult.OK, rm.startHardwareAnalysis((short) 1, pool));
        assertEquals(ResearchStartResult.JOB_ALREADY_ACTIVE, rm.startHardwareAnalysis((short) 1, pool));
        assertEquals(100, rm.getActiveResearchFePerTick());

        // First 19 ticks: still 0 completed GCU, fractional remainder accumulates accurately.
        for (int t = 0; t < 19; t++) {
            assertFalse(rm.tick(pool, true));
        }
        assertEquals(0L, rm.getActiveJob().getCompletedGcu());
        assertTrue(rm.getActiveJob().getFractionalGcuRemainder() > 0L);

        // Power loss pauses without losing progress or remainder.
        long savedRem = rm.getActiveJob().getFractionalGcuRemainder();
        assertFalse(rm.tick(pool, false));
        assertEquals(savedRem, rm.getActiveJob().getFractionalGcuRemainder());

        // Tick 20 reaches 1 GCU.
        assertFalse(rm.tick(pool, true));
        assertEquals(1L, rm.getActiveJob().getCompletedGcu());
        assertEquals(0.5, rm.getActiveJob().getProgressRatio(), 1e-9);

        // Next 19 ticks keep at 1 GCU, tick 40 completes!
        for (int t = 0; t < 19; t++) {
            assertFalse(rm.tick(pool, true));
        }
        assertTrue(rm.tick(pool, true));
        assertFalse(rm.getActiveJob().isActive());
        assertEquals(0, rm.getActiveResearchFePerTick());
        assertEquals(KernelStatus.LOADED, rm.getKernelStatus((short) 1));
        assertEquals(ResearchStartResult.OK, rm.getLastAutoLoadResult());
        assertEquals(512L, pool.getLoadedKernelRamMb());
        assertTrue(rm.isRecipeVirtualizableNow((short) 1, 42));

        // Insufficient RAM on completion falls back safely to UNLOADED (research preserved).
        EmulationKernelSpec bigKernel = new EmulationKernelSpec(
                (short) 2, EnergyClass.CLASS_A_MATERIAL_FE, ResearchTier.TIER_1_DIRECT,
                true, false, 1L, 1_024L, 20_000, 100, 1
        );
        rm.registerKernel(bigKernel);
        assertEquals(ResearchStartResult.OK, rm.startHardwareAnalysis((short) 2, pool));
        for (int t = 0; t < 20; t++) {
            rm.tick(pool, true);
        }
        assertTrue(rm.isKernelResearched((short) 2));
        assertEquals(KernelStatus.UNLOADED, rm.getKernelStatus((short) 2));
        assertEquals(ResearchStartResult.INSUFFICIENT_RAM_FOR_AUTOLOAD, rm.getLastAutoLoadResult());
        assertFalse(rm.isRecipeVirtualizableNow((short) 2, 1));
    }

    @Test
    void tier2RequiresSeparateRecipeAnalysisAndRespectsExoticClassCGate() {
        ComputePoolState pool = new ComputePoolState();
        pool.reconfigureTotals(8, 1, 8, 4, 8_192L, 4, 200L, 10_000L, 0);

        ResearchManager rm = new ResearchManager();
        EmulationKernelSpec exoticBlocked = new EmulationKernelSpec(
                (short) 10, EnergyClass.CLASS_C_EXOTIC, ResearchTier.TIER_2_RECIPE_ANALYSIS,
                true, false, 10L, 256L, 35_000, 500, 3
        );
        EmulationKernelSpec tier2 = new EmulationKernelSpec(
                (short) 11, EnergyClass.CLASS_B_CATALYST_FLUID, ResearchTier.TIER_2_RECIPE_ANALYSIS,
                true, false, 10L, 256L, 25_000, 200, 2
        );
        rm.registerKernel(exoticBlocked);
        rm.registerKernel(tier2);

        // Class C without adapter is strictly blocked.
        assertEquals(ResearchStartResult.BLOCKED_EXOTIC_NO_ADAPTER, rm.startHardwareAnalysis((short) 10, pool));

        // Grant exotic adapter via config update -> now allowed!
        EmulationKernelSpec exoticAllowed = new EmulationKernelSpec(
                (short) 10, EnergyClass.CLASS_C_EXOTIC, ResearchTier.TIER_2_RECIPE_ANALYSIS,
                true, true, 10L, 256L, 35_000, 500, 3
        );
        rm.applyConfigUpdate(exoticAllowed, pool);
        assertEquals(ResearchStartResult.OK, rm.startHardwareAnalysis((short) 10, pool));
        assertTrue(rm.tick(pool, true));
        assertEquals(KernelStatus.LOADED, rm.getKernelStatus((short) 10));

        // Tier 2 kernel before hardware analysis rejects recipe analysis.
        assertEquals(ResearchStartResult.KERNEL_NOT_UNLOCKED,
                rm.startRecipeAnalysis((short) 11, 0, 10L, 150, pool));

        // Complete hardware analysis for Tier 2.
        assertEquals(ResearchStartResult.OK, rm.startHardwareAnalysis((short) 11, pool));
        assertTrue(rm.tick(pool, true));
        assertEquals(KernelStatus.LOADED, rm.getKernelStatus((short) 11));
        assertFalse(rm.isRecipeVirtualizableNow((short) 11, 0));
        assertFalse(rm.isRecipeVirtualizableNow((short) 11, 77));

        // Analyze recipeId 0 and verify only recipeId 0 unlocks.
        assertEquals(ResearchStartResult.OK, rm.startRecipeAnalysis((short) 11, 0, 10L, 150, pool));
        assertTrue(rm.tick(pool, true));
        assertTrue(rm.isRecipeVirtualizableNow((short) 11, 0));
        assertFalse(rm.isRecipeVirtualizableNow((short) 11, 77));
        assertEquals(ResearchStartResult.RECIPE_ALREADY_UNLOCKED,
                rm.startRecipeAnalysis((short) 11, 0, 10L, 150, pool));

        // Unload frees RAM while preserving unlocked recipes.
        assertTrue(rm.unloadKernel((short) 11, pool));
        assertEquals(KernelStatus.UNLOADED, rm.getKernelStatus((short) 11));
        assertEquals(256L, pool.getLoadedKernelRamMb()); // Only kernel 10 remains loaded.
        assertFalse(rm.isRecipeVirtualizableNow((short) 11, 0));
        assertTrue(rm.isRecipeUnlocked((short) 11, 0));

        // Reload restores immediate virtualizability.
        assertTrue(rm.loadKernel((short) 11, pool));
        assertTrue(rm.isRecipeVirtualizableNow((short) 11, 0));

        // Modpack reload disables kernel -> LOADED -> SUSPENDED, frees RAM, preserves recipes.
        EmulationKernelSpec disabled = new EmulationKernelSpec(
                (short) 11, EnergyClass.CLASS_B_CATALYST_FLUID, ResearchTier.TIER_2_RECIPE_ANALYSIS,
                false, false, 10L, 256L, 25_000, 200, 2
        );
        rm.applyConfigUpdate(disabled, pool);
        assertEquals(KernelStatus.SUSPENDED, rm.getKernelStatus((short) 11));
        assertEquals(256L, pool.getLoadedKernelRamMb());
        assertFalse(rm.isRecipeVirtualizableNow((short) 11, 0));
        assertTrue(rm.isRecipeUnlocked((short) 11, 0));
        assertEquals(ResearchStartResult.BLOCKED_NOT_VIRTUALIZABLE,
                rm.startRecipeAnalysis((short) 11, 77, 10L, 150, pool));

        // Re-enable in later modpack update -> SUSPENDED -> UNLOADED with recipes intact.
        rm.applyConfigUpdate(tier2, pool);
        assertEquals(KernelStatus.UNLOADED, rm.getKernelStatus((short) 11));
        assertTrue(rm.loadKernel((short) 11, pool));
        assertTrue(rm.isRecipeVirtualizableNow((short) 11, 0));
    }

    @Test
    void activeResearchAddsFeDemandInNetworkState() {
        NetworkState net = new NetworkState(1L);
        RackState rack = new RackState(1L);
        rack.place(0, RackModuleSpec.server(1L, ServerFrontVariant.GPU, 4, 1, 50, 100, 100,
                ComputeProfile.mbcGpu(20L, 1_000L, 2, 4_096L, 0)));
        rack.place(4, RackModuleSpec.cooling(2L, 2, 250, 50));
        net.addRack(rack);

        EmulationKernelSpec spec = new EmulationKernelSpec(
                (short) 5, EnergyClass.CLASS_A_MATERIAL_FE, ResearchTier.TIER_1_DIRECT,
                true, false, 100L, 512L, 20_000, 350, 1
        );
        net.getResearchManager().registerKernel(spec);
        net.tick(1_000L, 1L);
        assertEquals(150L, net.getTotalFeDemand());

        assertEquals(ResearchStartResult.OK,
                net.getResearchManager().startHardwareAnalysis((short) 5, net.getComputePool()));
        assertEquals(500L, net.getTotalFeDemand());

        net.tick(500L, 2L);
        assertTrue(net.getPowerGrid().isPowered());
        assertEquals(1L, net.getResearchManager().getActiveJob().getCompletedGcu());
    }

    @Test
    void snapshotGettersAndResearchBayPortAccounting() {
        ComputePoolState pool = new ComputePoolState();
        pool.reconfigureTotals(4, 2, 0, 0, 8_192L, 1, 100L, 1_000L, 0);

        ResearchManager rm = new ResearchManager();
        EmulationKernelSpec k1 = new EmulationKernelSpec(
                (short) 2, EnergyClass.CLASS_A_MATERIAL_FE, ResearchTier.TIER_1_DIRECT,
                true, true, 10L, 1_024L, 15_000, 50, 1
        );
        EmulationKernelSpec k2 = new EmulationKernelSpec(
                (short) 5, EnergyClass.CLASS_B_CATALYST_FLUID, ResearchTier.TIER_2_RECIPE_ANALYSIS,
                true, true, 20L, 2_048L, 25_000, 100, 3
        );
        rm.registerKernel(k1);
        rm.registerKernel(k2);
        rm.restoreKernelState((short) 5, true, KernelStatus.LOADED, new int[]{101, 202, 303}, pool);

        assertEquals(2, rm.getKernelCount());
        assertEquals((short) 2, rm.getKernelIdAt(0));
        assertEquals((short) 5, rm.getKernelIdAt(1));
        assertEquals(0, rm.getUnlockedRecipeCount((short) 2));
        assertEquals(3, rm.getUnlockedRecipeCount((short) 5));
        int[] sum = {0};
        rm.forEachUnlockedRecipe((short) 5, id -> sum[0] += id);
        assertEquals(606, sum[0]);

        NetworkState net = new NetworkState(1L);
        net.setResearchBayCount(2);
        assertEquals(2, net.getResearchBayCount());
        assertEquals(2, net.getTotalPortsUsed());
    }
}

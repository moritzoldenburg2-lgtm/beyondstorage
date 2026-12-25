package de.mts.beyondstorage.neoforge.process;

import de.mts.beyondstorage.neoforge.block.SilicaCatalyst;
import de.mts.beyondstorage.neoforge.block.StalactiteVariant;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DripArrayLogicTest {

    @Test
    void classifiesCatalystsAcrossQuartzOreAmethystAndOther() {
        String[] quartzBlocks = {
                "minecraft:quartz_block",
                "minecraft:smooth_quartz",
                "minecraft:chiseled_quartz_block",
                "minecraft:quartz_pillar",
                "minecraft:quartz_bricks"
        };
        for (String qb : quartzBlocks) {
            assertEquals(SilicaCatalyst.SILICON, DripArrayLogic.classifyCatalystBlock(Identifier.parse(qb), false));
        }

        // Silicate ore tag triggers SILICON regardless of block id
        assertEquals(SilicaCatalyst.SILICON,
                DripArrayLogic.classifyCatalystBlock(Identifier.parse("beyondstorage:silicate_ore"), true));
        assertEquals(SilicaCatalyst.SILICON,
                DripArrayLogic.classifyCatalystBlock(Identifier.parse("modpack:custom_silicate_ore"), true));

        assertEquals(SilicaCatalyst.PHOTONIC,
                DripArrayLogic.classifyCatalystBlock(Identifier.parse("minecraft:amethyst_block"), false));
        assertEquals(SilicaCatalyst.PHOTONIC,
                DripArrayLogic.classifyCatalystBlock(Identifier.parse("minecraft:budding_amethyst"), false));

        assertEquals(SilicaCatalyst.NONE,
                DripArrayLogic.classifyCatalystBlock(Identifier.parse("minecraft:stone"), false));
        assertEquals(SilicaCatalyst.NONE, DripArrayLogic.classifyCatalystBlock(null, false));

        assertEquals(StalactiteVariant.SILICON, DripArrayLogic.variantForCatalyst(SilicaCatalyst.SILICON));
        assertEquals(StalactiteVariant.PHOTONIC, DripArrayLogic.variantForCatalyst(SilicaCatalyst.PHOTONIC));
        assertNull(DripArrayLogic.variantForCatalyst(SilicaCatalyst.NONE));
    }

    @Test
    void dripScanReachesUpToEightAirBlocksAndStopsAtObstacle() {
        // Basin at offset 8 (7 air blocks in between) -> hits index 7
        boolean[] air8 = {true, true, true, true, true, true, true, false};
        boolean[] basin8 = {false, false, false, false, false, false, false, true};
        assertEquals(7, DripArrayLogic.findDripTargetIndex(air8, basin8));

        // Basin at offset 9 (8 air blocks before it) -> out of 8-block scan range
        boolean[] air9 = {true, true, true, true, true, true, true, true, false};
        boolean[] basin9 = {false, false, false, false, false, false, false, false, true};
        assertEquals(-1, DripArrayLogic.findDripTargetIndex(air9, basin9));

        // Solid obstacle at offset 3 blocks drip to basin at offset 5
        boolean[] airBlocked = {true, true, false, true, false};
        boolean[] basinBlocked = {false, false, false, false, true};
        assertEquals(-1, DripArrayLogic.findDripTargetIndex(airBlocked, basinBlocked));
    }

    @Test
    void basinAcceptsCompatibleFluidAndRejectsMixing() {
        assertEquals(250, DripArrayLogic.computeAcceptedFluidMb(null, 0, DripArrayLogic.LIQUID_MONOSILICON_ID, 250));
        assertEquals(150, DripArrayLogic.computeAcceptedFluidMb(
                DripArrayLogic.LIQUID_MONOSILICON_ID, 3_850, DripArrayLogic.LIQUID_MONOSILICON_ID, 250));
        assertEquals(0, DripArrayLogic.computeAcceptedFluidMb(
                DripArrayLogic.LIQUID_MONOSILICON_ID, 4_000, DripArrayLogic.LIQUID_MONOSILICON_ID, 250));
        assertEquals(0, DripArrayLogic.computeAcceptedFluidMb(
                DripArrayLogic.LIQUID_MONOSILICON_ID, 500, DripArrayLogic.DOPED_PHOTONIC_FLUID_ID, 250));
    }

    @Test
    void passiveCrystallizationTakes100TicksAndResetsWhenDrainedOrWrongFluid() {
        int amount = 1_250;
        boolean hasBoule = false;
        int timer = 0;

        for (int t = 1; t < DripArrayLogic.BOULE_CRYSTALLIZATION_TICKS; t++) {
            var res = DripArrayLogic.tickCrystallization(DripArrayLogic.LIQUID_MONOSILICON_ID, amount, hasBoule, timer);
            assertFalse(res.completedNow());
            assertFalse(res.newHasBoule());
            assertEquals(1_250, res.newAmountMb());
            assertEquals(t, res.newTimer());
            timer = res.newTimer();
        }

        // 100th tick produces 1 boule and consumes 1,000 mB
        var complete = DripArrayLogic.tickCrystallization(DripArrayLogic.LIQUID_MONOSILICON_ID, amount, hasBoule, timer);
        assertTrue(complete.completedNow());
        assertTrue(complete.newHasBoule());
        assertEquals(250, complete.newAmountMb());
        assertEquals(0, complete.newTimer());

        // Timer stays 0 while boule occupies the basin
        var occupied = DripArrayLogic.tickCrystallization(DripArrayLogic.LIQUID_MONOSILICON_ID, 2_000, true, 50);
        assertFalse(occupied.completedNow());
        assertTrue(occupied.newHasBoule());
        assertEquals(0, occupied.newTimer());

        // Draining below 1,000 mB resets progress
        var drained = DripArrayLogic.tickCrystallization(DripArrayLogic.LIQUID_MONOSILICON_ID, 750, false, 80);
        assertFalse(drained.completedNow());
        assertEquals(0, drained.newTimer());

        // Wrong fluids never crystallize
        var photonic = DripArrayLogic.tickCrystallization(DripArrayLogic.DOPED_PHOTONIC_FLUID_ID, 2_000, false, 40);
        assertEquals(0, photonic.newTimer());
        var coolant = DripArrayLogic.tickCrystallization(DripArrayLogic.DIELECTRIC_COOLANT_ID, 2_000, false, 40);
        assertEquals(0, coolant.newTimer());
    }
}

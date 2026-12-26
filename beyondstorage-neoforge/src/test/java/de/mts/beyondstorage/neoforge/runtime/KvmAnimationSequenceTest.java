package de.mts.beyondstorage.neoforge.runtime;

import de.mts.beyondstorage.neoforge.block.ActiveCoolingTowerBlock;
import de.mts.beyondstorage.neoforge.client.renderer.ActiveCoolingTowerBlockEntityRenderer;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless tests for Phase 2.4D 2-phase 26-tick KVM kinematics, delayed terminal-open
 * state machine, and {@code active_cooling_tower} constants/view distance.
 */
class KvmAnimationSequenceTest {
    @Test
    void deployCurveSlidesThenFlipsAndFadesGlowInLastFourTicks() {
        KvmAnimationLogic.KvmPose start = KvmAnimationLogic.evaluateDeploy(0.0f);
        assertEquals(1.0f, start.frontZPx(), 1e-4f);
        assertEquals(0.0f, start.angleDeg(), 1e-4f);
        assertEquals(0.0f, start.screenGlow(), 1e-4f);

        KvmAnimationLogic.KvmPose midSlide = KvmAnimationLogic.evaluateDeploy(7.0f);
        assertTrue(midSlide.frontZPx() < 1.0f && midSlide.frontZPx() > -13.0f);
        assertEquals(0.0f, midSlide.angleDeg(), 1e-4f);
        assertEquals(0.0f, midSlide.screenGlow(), 1e-4f);

        KvmAnimationLogic.KvmPose endSlide = KvmAnimationLogic.evaluateDeploy(14.0f);
        assertEquals(-13.0f, endSlide.frontZPx(), 1e-4f);
        assertEquals(0.0f, endSlide.angleDeg(), 1e-4f);
        assertEquals(0.0f, endSlide.screenGlow(), 1e-4f);

        for (int t = 15; t <= 26; t++) {
            KvmAnimationLogic.KvmPose flipPose = KvmAnimationLogic.evaluateDeploy(t);
            assertTrue(KvmAnimationLogic.computeMaxDisplayZPx(flipPose) <= -0.5f,
                    "Display rear Z must remain <= -0.5 px at t=" + t);
        }

        KvmAnimationLogic.KvmPose beforeFade = KvmAnimationLogic.evaluateDeploy(22.0f);
        assertEquals(-13.0f, beforeFade.frontZPx(), 1e-4f);
        assertTrue(beforeFade.angleDeg() > 50.0f && beforeFade.angleDeg() < 105.0f);
        assertEquals(0.0f, beforeFade.screenGlow(), 1e-4f);

        KvmAnimationLogic.KvmPose end = KvmAnimationLogic.evaluateDeploy(26.0f);
        assertEquals(1.0f, end.progress(), 1e-4f);
        assertEquals(-13.0f, end.frontZPx(), 1e-4f);
        assertEquals(105.0f, end.angleDeg(), 1e-4f);
        assertEquals(1.0f, end.screenGlow(), 1e-4f);
    }

    @Test
    void retractCurveFoldsThenSlidesBack() {
        KvmAnimationLogic.KvmPose start = KvmAnimationLogic.evaluateRetract(0.0f);
        assertEquals(-13.0f, start.frontZPx(), 1e-4f);
        assertEquals(105.0f, start.angleDeg(), 1e-4f);
        assertEquals(1.0f, start.screenGlow(), 1e-4f);

        KvmAnimationLogic.KvmPose endFold = KvmAnimationLogic.evaluateRetract(12.0f);
        assertEquals(-13.0f, endFold.frontZPx(), 1e-4f);
        assertEquals(0.0f, endFold.angleDeg(), 1e-4f);
        assertEquals(0.0f, endFold.screenGlow(), 1e-4f);

        KvmAnimationLogic.KvmPose end = KvmAnimationLogic.evaluateRetract(26.0f);
        assertEquals(1.0f, end.frontZPx(), 1e-4f);
        assertEquals(0.0f, end.angleDeg(), 1e-4f);
        assertEquals(0.0f, end.screenGlow(), 1e-4f);
    }

    @Test
    void pendingKvmOpenTrackerTriggersStrictlyOnTick26AndCancelsOnGuards() {
        BlockPos pos = new BlockPos(10, 64, -5);
        KvmAnimationLogic.PendingKvmOpenTracker tracker = new KvmAnimationLogic.PendingKvmOpenTracker();
        tracker.schedule(pos, 4);

        for (int t = 1; t <= 25; t++) {
            assertEquals(KvmAnimationLogic.StepResult.WAITING, tracker.tick(9.0, false, true),
                    "Tick " + t + " must wait");
        }
        assertEquals(KvmAnimationLogic.StepResult.TRIGGER_OPEN, tracker.tick(9.0, false, true));

        // Cancel on distance > 6 blocks
        tracker.schedule(pos, 4);
        assertEquals(KvmAnimationLogic.StepResult.CANCELLED, tracker.tick(36.01, false, true));
        assertFalse(tracker.hasPending());

        // Cancel on other screen open
        tracker.schedule(pos, 4);
        assertEquals(KvmAnimationLogic.StepResult.CANCELLED, tracker.tick(4.0, true, true));
        assertFalse(tracker.hasPending());

        // Cancel on rack/KVM invalidation
        tracker.schedule(pos, 4);
        assertEquals(KvmAnimationLogic.StepResult.CANCELLED, tracker.tick(4.0, false, false));
        assertFalse(tracker.hasPending());
    }

    @Test
    void activeCoolingTowerProfileAndRendererCullingConstants() {
        assertEquals(1_000, ActiveCoolingTowerBlock.ACTIVE_AIR_COOLING_HU);
        assertEquals(2_000, ActiveCoolingTowerBlock.ACTIVE_FLUID_COOLING_HU);
        assertEquals(300, ActiveCoolingTowerBlock.ACTIVE_COOLANT_BATCH_MB);
        assertEquals(320, ActiveCoolingTowerBlock.ACTIVE_FE_PER_TICK);
        assertEquals(48, ActiveCoolingTowerBlockEntityRenderer.VIEW_DISTANCE_BLOCKS);
        assertEquals(0.0f, ActiveCoolingTowerBlockEntityRenderer.SPEED_OFF_DEG_PER_SEC);
        assertEquals(240.0f, ActiveCoolingTowerBlockEntityRenderer.SPEED_AIR_DEG_PER_SEC);
        assertEquals(540.0f, ActiveCoolingTowerBlockEntityRenderer.SPEED_FLUID_DEG_PER_SEC);
    }
}

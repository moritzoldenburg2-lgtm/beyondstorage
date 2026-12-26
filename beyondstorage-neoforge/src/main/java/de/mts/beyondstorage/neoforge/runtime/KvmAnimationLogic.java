package de.mts.beyondstorage.neoforge.runtime;

import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

/**
 * Pure, registry-free 2-phase kinematics and delayed-open state machine for the
 * 1U {@code rack_terminal} KVM console.
 *
 * <ul>
 *     <li>Deploy ({@value #TOTAL_TICKS} ticks): slide out {@code Z = 1.0 -> -13.0 px} (ticks {@code 0..14}),
 *     then flip 3D display {@code 0° -> 105°} (ticks {@code 14..26}, emissive glow fades in during last {@value #SCREEN_FADE_TICKS} ticks).</li>
 *     <li>Retract ({@value #TOTAL_TICKS} ticks): fold 3D display {@code 105° -> 0°} (ticks {@code 0..12}),
 *     then slide closed tray back {@code Z = -13.0 -> 1.0 px} (ticks {@code 12..26}).</li>
 * </ul>
 */
public final class KvmAnimationLogic {
    public static final int TOTAL_TICKS = 26;
    public static final int SLIDE_TICKS = 14;
    public static final int FLIP_TICKS = 12;
    public static final int SCREEN_FADE_TICKS = 4;

    public static final float RETRACTED_FRONT_Z_PX = 1.0f;
    public static final float DEPLOYED_FRONT_Z_PX = -13.0f;
    public static final float SLIDE_TRAVEL_PX = RETRACTED_FRONT_Z_PX - DEPLOYED_FRONT_Z_PX; // 14.0 px
    public static final float MAX_OPEN_ANGLE_DEG = 105.0f;

    // Shared display-lid kinematics (pixels, local North-facing frame where -Z is outward into aisle).
    public static final float TRAY_DEPTH_PX = 9.6f;
    public static final float HINGE_OFFSET_FROM_FRONT_PX = 9.0f; // trayBackZ - 0.6 px
    public static final float LID_HEIGHT_PX = 8.6f;
    public static final float LID_THICKNESS_PX = 0.9f;

    public static final double MAX_INTERACTION_DISTANCE = 6.0;
    public static final double MAX_INTERACTION_DISTANCE_SQR = MAX_INTERACTION_DISTANCE * MAX_INTERACTION_DISTANCE;

    public static final KvmPose RETRACTED = new KvmPose(0.0f, 0.0f, RETRACTED_FRONT_Z_PX, 0.0f, 0.0f, 0.0f);
    public static final KvmPose DEPLOYED = new KvmPose(1.0f, 1.0f, DEPLOYED_FRONT_Z_PX, MAX_OPEN_ANGLE_DEG, 1.0f, 1.0f);

    public record KvmPose(
            float progress,
            float slide,
            float frontZPx,
            float angleDeg,
            float screenGlow,
            float overallFlip
    ) {
    }

    public enum StepResult {
        IDLE,
        WAITING,
        TRIGGER_OPEN,
        CANCELLED
    }

    public record PendingTarget(BlockPos rackPos, int baseU) {
    }

    /**
     * Pure client-side tracker ensuring the KVM terminal GUI opens strictly when the 26-tick
     * deploy animation reaches {@code progress == 1.0f}, cancelling cleanly on distance, screen
     * interruption, or rack/KVM invalidation.
     */
    public static final class PendingKvmOpenTracker {
        private @Nullable PendingTarget target;
        private int elapsedTicks;

        public void schedule(BlockPos rackPos, int baseU) {
            this.target = new PendingTarget(rackPos.immutable(), baseU);
            this.elapsedTicks = 0;
        }

        public void cancel() {
            this.target = null;
            this.elapsedTicks = 0;
        }

        public boolean hasPending() {
            return this.target != null;
        }

        public @Nullable PendingTarget getTarget() {
            return this.target;
        }

        public int getElapsedTicks() {
            return this.elapsedTicks;
        }

        public float getProgress() {
            if (this.target == null) {
                return 0.0f;
            }
            return Math.clamp((float) this.elapsedTicks / TOTAL_TICKS, 0.0f, 1.0f);
        }

        public boolean matches(BlockPos rackPos, int baseU) {
            return this.target != null
                    && this.target.baseU() == baseU
                    && this.target.rackPos().equals(rackPos);
        }

        public StepResult tick(double playerDistSqr, boolean otherScreenOpen, boolean rackAndKvmValid) {
            if (this.target == null) {
                return StepResult.IDLE;
            }
            if (!rackAndKvmValid || otherScreenOpen || playerDistSqr > MAX_INTERACTION_DISTANCE_SQR) {
                cancel();
                return StepResult.CANCELLED;
            }
            this.elapsedTicks++;
            if (this.elapsedTicks >= TOTAL_TICKS) {
                return StepResult.TRIGGER_OPEN;
            }
            return StepResult.WAITING;
        }
    }

    private KvmAnimationLogic() {
    }

    public static float cubicEaseOut(float t) {
        float clamped = Math.clamp(t, 0.0f, 1.0f);
        float inv = 1.0f - clamped;
        return 1.0f - (inv * inv * inv);
    }

    public static KvmPose evaluate(boolean deploying, float elapsedTicks) {
        return deploying ? evaluateDeploy(elapsedTicks) : evaluateRetract(elapsedTicks);
    }

    public static KvmPose evaluateDeploy(float elapsedTicks) {
        float t = Math.clamp(elapsedTicks, 0.0f, TOTAL_TICKS);
        float progress = t / TOTAL_TICKS;

        float slideRaw = Math.clamp(t / SLIDE_TICKS, 0.0f, 1.0f);
        float slide = cubicEaseOut(slideRaw);
        float frontZPx = RETRACTED_FRONT_Z_PX - SLIDE_TRAVEL_PX * slide;

        float flipRaw = (t <= SLIDE_TICKS) ? 0.0f : Math.clamp((t - SLIDE_TICKS) / FLIP_TICKS, 0.0f, 1.0f);
        float flip = cubicEaseOut(flipRaw);
        float angleDeg = MAX_OPEN_ANGLE_DEG * flip;

        float fadeStart = TOTAL_TICKS - SCREEN_FADE_TICKS;
        float screenGlow = (t <= fadeStart) ? 0.0f : Math.clamp((t - fadeStart) / SCREEN_FADE_TICKS, 0.0f, 1.0f);
        return new KvmPose(progress, slide, frontZPx, angleDeg, screenGlow, flip);
    }

    public static KvmPose evaluateRetract(float elapsedTicks) {
        float t = Math.clamp(elapsedTicks, 0.0f, TOTAL_TICKS);
        float progress = t / TOTAL_TICKS;

        float foldRaw = Math.clamp(t / FLIP_TICKS, 0.0f, 1.0f);
        float flip = 1.0f - cubicEaseOut(foldRaw);
        float angleDeg = MAX_OPEN_ANGLE_DEG * flip;

        float slideInRaw = (t <= FLIP_TICKS) ? 0.0f : Math.clamp((t - FLIP_TICKS) / SLIDE_TICKS, 0.0f, 1.0f);
        float slide = 1.0f - cubicEaseOut(slideInRaw);
        float frontZPx = DEPLOYED_FRONT_Z_PX + SLIDE_TRAVEL_PX * (1.0f - slide);

        float screenGlow = (t >= SCREEN_FADE_TICKS) ? 0.0f : Math.clamp(1.0f - (t / SCREEN_FADE_TICKS), 0.0f, 1.0f);
        return new KvmPose(progress, slide, frontZPx, angleDeg, screenGlow, flip);
    }

    /**
     * Computes the maximum (rearmost, closest to {@code U + 1} rack bezel) Z coordinate in local
     * pixels across all corners of the {@code 0.9 px} thick display lid for {@code pose}.
     * Must remain strictly {@code <= -0.5f} when deployed and tilted ({@code angleDeg > 5°}).
     */
    public static float computeMaxDisplayZPx(KvmPose pose) {
        float hingeZ = pose.frontZPx() + HINGE_OFFSET_FROM_FRONT_PX;
        float angleRad = (float) Math.toRadians(pose.angleDeg());
        float cosA = (float) Math.cos(angleRad);
        float sinA = (float) Math.sin(angleRad);
        float topZ = hingeZ - LID_HEIGHT_PX * cosA;
        float fHingeZ = hingeZ - LID_THICKNESS_PX * sinA;
        float fTopZ = topZ - LID_THICKNESS_PX * sinA;
        return Math.max(Math.max(hingeZ, topZ), Math.max(fHingeZ, fTopZ));
    }
}

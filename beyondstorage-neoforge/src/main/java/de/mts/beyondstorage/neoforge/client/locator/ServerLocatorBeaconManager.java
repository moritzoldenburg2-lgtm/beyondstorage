package de.mts.beyondstorage.neoforge.client.locator;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * Pure FML-free and OpenGL-free HP iLO Locator Beacon client state manager.
 *
 * <p>Safe to instantiate and unit-test headlessly in JUnit 5 without {@code Minecraft.getInstance()}.
 */
public final class ServerLocatorBeaconManager {
    private static final double RACK_PAD = 0.015;
    private static final double SERVER_Y_PAD = 0.008;
    private static final double SERVER_SIDE_PAD = 0.012;
    private static final double SERVER_FRONT_PAD = 0.018;

    private static final ServerLocatorBeaconManager INSTANCE = new ServerLocatorBeaconManager();

    public enum TargetKind {
        RACK,
        SERVER
    }

    public record BeaconTarget(
            TargetKind kind,
            BlockPos rackPos,
            Direction rackFacing,
            int baseU,
            int heightU,
            String label,
            Identifier dimensionId
    ) {
        public BeaconTarget {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(rackPos, "rackPos");
            Objects.requireNonNull(rackFacing, "rackFacing");
            Objects.requireNonNull(dimensionId, "dimensionId");
            rackPos = rackPos.immutable();
            label = (label == null) ? "" : label;
            baseU = Math.clamp(baseU, 0, 15);
            heightU = Math.clamp(heightU, 1, 16);
        }
    }

    private volatile @Nullable BeaconTarget activeTarget;

    public ServerLocatorBeaconManager() {
    }

    public static ServerLocatorBeaconManager getInstance() {
        return INSTANCE;
    }

    /**
     * Toggles a full-rack locator beacon at {@code pos}. Clicking the same active {@link TargetKind#RACK}
     * target toggles the beacon off; clicking while a {@link TargetKind#SERVER} or another rack is active
     * switches immediately to the full rack.
     *
     * @return {@code true} if the beacon is active after this call, {@code false} if toggled off
     */
    public boolean toggleRack(BlockPos pos, Identifier dimensionId, String label) {
        Objects.requireNonNull(pos, "pos");
        Objects.requireNonNull(dimensionId, "dimensionId");
        BeaconTarget cur = this.activeTarget;
        if (cur != null
                && cur.kind() == TargetKind.RACK
                && cur.rackPos().equals(pos)
                && cur.dimensionId().equals(dimensionId)) {
            this.activeTarget = null;
            return false;
        }
        this.activeTarget = new BeaconTarget(
                TargetKind.RACK,
                pos,
                Direction.NORTH,
                0,
                16,
                label,
                dimensionId
        );
        return true;
    }

    /**
     * Toggles a specific server U-span locator beacon at {@code (pos, baseU)}. Clicking the same active
     * {@code (pos, baseU)} {@link TargetKind#SERVER} target toggles the beacon off; clicking from a
     * {@link TargetKind#RACK} target or a different {@code baseU} / rack switches immediately.
     *
     * @return {@code true} if the beacon is active after this call, {@code false} if toggled off
     */
    public boolean toggleServer(
            BlockPos pos,
            Direction facing,
            int baseU,
            int heightU,
            Identifier dimensionId,
            String label
    ) {
        Objects.requireNonNull(pos, "pos");
        Objects.requireNonNull(facing, "facing");
        Objects.requireNonNull(dimensionId, "dimensionId");
        int clampedBase = Math.clamp(baseU, 0, 15);
        int clampedHeight = Math.clamp(heightU, 1, 16 - clampedBase);
        BeaconTarget cur = this.activeTarget;
        if (cur != null
                && cur.kind() == TargetKind.SERVER
                && cur.rackPos().equals(pos)
                && cur.baseU() == clampedBase
                && cur.dimensionId().equals(dimensionId)) {
            this.activeTarget = null;
            return false;
        }
        Direction horizontalFacing = facing.getAxis().isHorizontal() ? facing : Direction.NORTH;
        this.activeTarget = new BeaconTarget(
                TargetKind.SERVER,
                pos,
                horizontalFacing,
                clampedBase,
                clampedHeight,
                label,
                dimensionId
        );
        return true;
    }

    public void clear() {
        this.activeTarget = null;
    }

    /**
     * Auto-clears the active beacon whenever the player leaves the world ({@code currentDimensionId == null})
     * or enters a dimension other than the beacon's target dimension.
     */
    public void onClientDimensionObserved(@Nullable Identifier currentDimensionId) {
        BeaconTarget cur = this.activeTarget;
        if (cur == null) {
            return;
        }
        if (currentDimensionId == null || !currentDimensionId.equals(cur.dimensionId())) {
            this.activeTarget = null;
        }
    }

    public boolean isActive() {
        return this.activeTarget != null;
    }

    public @Nullable BeaconTarget getActiveTarget() {
        return this.activeTarget;
    }

    public boolean isActiveForRack(BlockPos pos) {
        BeaconTarget cur = this.activeTarget;
        return cur != null && cur.kind() == TargetKind.RACK && cur.rackPos().equals(pos);
    }

    public boolean isActiveForServer(BlockPos pos, int baseU) {
        BeaconTarget cur = this.activeTarget;
        return cur != null
                && cur.kind() == TargetKind.SERVER
                && cur.rackPos().equals(pos)
                && cur.baseU() == baseU;
    }

    /**
     * Pure world-space bounding box helper for rendering and headless JUnit verification.
     */
    public static AABB computeWorldBounds(BeaconTarget target) {
        Objects.requireNonNull(target, "target");
        double bx = target.rackPos().getX();
        double by = target.rackPos().getY();
        double bz = target.rackPos().getZ();

        if (target.kind() == TargetKind.RACK) {
            return new AABB(
                    bx - RACK_PAD,
                    by - RACK_PAD,
                    bz - RACK_PAD,
                    bx + 1.0 + RACK_PAD,
                    by + 1.0 + RACK_PAD,
                    bz + 1.0 + RACK_PAD
            );
        }

        double y0 = by + (target.baseU() / 16.0) - SERVER_Y_PAD;
        double y1 = by + ((target.baseU() + target.heightU()) / 16.0) + SERVER_Y_PAD;

        double westPad = (target.rackFacing() == Direction.WEST) ? SERVER_FRONT_PAD : SERVER_SIDE_PAD;
        double eastPad = (target.rackFacing() == Direction.EAST) ? SERVER_FRONT_PAD : SERVER_SIDE_PAD;
        double northPad = (target.rackFacing() == Direction.NORTH) ? SERVER_FRONT_PAD : SERVER_SIDE_PAD;
        double southPad = (target.rackFacing() == Direction.SOUTH) ? SERVER_FRONT_PAD : SERVER_SIDE_PAD;

        return new AABB(
                bx - westPad,
                y0,
                bz - northPad,
                bx + 1.0 + eastPad,
                y1,
                bz + 1.0 + southPad
        );
    }
}

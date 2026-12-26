package de.mts.beyondstorage.neoforge.runtime;

import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/**
 * Abstraction over world/graph queries required by {@link NetworkTopologyService} so both
 * live {@code ServerLevel} execution and pure JUnit graph tests share identical Merge/Split/Failover
 * and {@code cooling_tower} back-face blockade logic.
 */
public interface TopologyGraphAccess {
    boolean isNetworkNode(NodePos pos);

    boolean isServerRack(NodePos pos);

    @Nullable Direction getRackFacing(NodePos pos);

    boolean rackHasCoolingTower(NodePos pos);

    default @Nullable Direction getGateFacing(NodePos pos) {
        return null;
    }

    /**
     * Checks whether {@code pos} hosts a {@code machine_gate} clamp plate pointing along {@code side}.
     * Defaults to matching {@link #getGateFacing(NodePos)} for single-gate legacy implementations.
     */
    default boolean hasGateOnSide(NodePos pos, Direction side) {
        return getGateFacing(pos) == side;
    }

    /**
     * Checks whether two adjacent positions may link as part of the same Beyond Storage network.
     * Enforces the 1:1 {@code cooling_tower} back-face blockade and {@code machine_gate} front
     * clamp face isolation symmetrically.
     */
    default boolean canConnect(NodePos a, Direction dirFromAToB, NodePos b) {
        if (!a.dimension().equals(b.dimension()) || !b.equals(a.relative(dirFromAToB))) {
            return false;
        }
        if (!isNetworkNode(a) || !isNetworkNode(b)) {
            return false;
        }
        if (hasGateOnSide(a, dirFromAToB)) {
            return false;
        }
        if (hasGateOnSide(b, dirFromAToB.getOpposite())) {
            return false;
        }
        if (isServerRack(a) && rackHasCoolingTower(a)) {
            Direction facingA = getRackFacing(a);
            if (facingA != null && dirFromAToB == facingA.getOpposite()) {
                return false;
            }
        }
        if (isServerRack(b) && rackHasCoolingTower(b)) {
            Direction facingB = getRackFacing(b);
            if (facingB != null && dirFromAToB.getOpposite() == facingB.getOpposite()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Reports all {@code #beyondstorage:network_nodes} endpoints reachable from {@code pos}
     * across pure DATA conductors (lane-isolated {@code cable_tray} strands and freestanding
     * data {@code standalone_cable} runs). Power conductors must never bridge networks.
     */
    default void forEachBridgedNetworkNeighbor(NodePos pos, java.util.function.Consumer<NodePos> consumer) {
    }
}

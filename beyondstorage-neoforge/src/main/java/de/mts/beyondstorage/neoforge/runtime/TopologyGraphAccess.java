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

    /**
     * Checks whether two adjacent positions may link as part of the same Beyond Storage network.
     * Enforces the 1:1 {@code cooling_tower} back-face blockade symmetrically.
     */
    default boolean canConnect(NodePos a, Direction dirFromAToB, NodePos b) {
        if (!a.dimension().equals(b.dimension()) || !b.equals(a.relative(dirFromAToB))) {
            return false;
        }
        if (!isNetworkNode(a) || !isNetworkNode(b)) {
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
}

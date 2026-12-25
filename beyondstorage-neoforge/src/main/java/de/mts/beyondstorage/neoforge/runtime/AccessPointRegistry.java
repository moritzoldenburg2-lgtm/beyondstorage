package de.mts.beyondstorage.neoforge.runtime;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Chunk-independent registry of all {@code access_point} blocks across dimensions.
 * Enables wireless Chebyshev range checks and roaming strongest-signal selection even when racks
 * and access points reside in unloaded chunks.
 */
public final class AccessPointRegistry {
    public static final int DEFAULT_RANGE_CHUNKS = 4;
    public static final int DEFAULT_FE_PER_TICK = 40;

    public record AccessPointEntry(NodePos pos, long networkId, int rangeChunks, int fePerTick) {
        public AccessPointEntry {
            rangeChunks = Math.max(1, rangeChunks);
            fePerTick = Math.max(0, fePerTick);
        }

        public int chunkX() {
            return this.pos.x() >> 4;
        }

        public int chunkZ() {
            return this.pos.z() >> 4;
        }

        public AccessPointEntry withNetworkId(long newNetworkId) {
            return (this.networkId == newNetworkId)
                    ? this
                    : new AccessPointEntry(this.pos, newNetworkId, this.rangeChunks, this.fePerTick);
        }
    }

    public enum WirelessStatus {
        CONNECTED,
        UNBOUND,
        NETWORK_OFFLINE,
        UNPOWERED,
        PORT_DEFICIT,
        NO_ACCESS_POINT,
        WRONG_DIMENSION,
        OUT_OF_RANGE
    }

    public record WirelessQueryResult(
            WirelessStatus status,
            @Nullable AccessPointEntry bestAp,
            int chebyshevDistance,
            int nearestRangeChunks
    ) {
        public boolean isConnected() {
            return this.status == WirelessStatus.CONNECTED;
        }
    }

    private final Map<NodePos, AccessPointEntry> entriesByPos = new LinkedHashMap<>();

    public void upsert(NodePos pos, long networkId, int rangeChunks, int fePerTick) {
        this.entriesByPos.put(pos, new AccessPointEntry(pos, networkId, rangeChunks, fePerTick));
    }

    public void updateNetworkId(NodePos pos, long networkId) {
        AccessPointEntry existing = this.entriesByPos.get(pos);
        if (existing != null && existing.networkId() != networkId) {
            this.entriesByPos.put(pos, existing.withNetworkId(networkId));
        }
    }

    @Nullable
    public AccessPointEntry remove(NodePos pos) {
        return this.entriesByPos.remove(pos);
    }

    public void clear() {
        this.entriesByPos.clear();
    }

    @Nullable
    public AccessPointEntry getAt(NodePos pos) {
        return this.entriesByPos.get(pos);
    }

    public Collection<AccessPointEntry> getAll() {
        return Collections.unmodifiableCollection(this.entriesByPos.values());
    }

    public List<AccessPointEntry> getForNetwork(long networkId) {
        if (networkId <= 0L) {
            return List.of();
        }
        List<AccessPointEntry> result = new ArrayList<>();
        for (AccessPointEntry entry : this.entriesByPos.values()) {
            if (entry.networkId() == networkId) {
                result.add(entry);
            }
        }
        return result;
    }

    public static int chebyshevChunkDistance(int chunkAX, int chunkAZ, int chunkBX, int chunkBZ) {
        return Math.max(Math.abs(chunkAX - chunkBX), Math.abs(chunkAZ - chunkBZ));
    }

    /**
     * Evaluates wireless roaming coverage using exact Chebyshev chunk distance in the same dimension.
     * Among all in-range APs, picks the strongest signal minimizing normalized ratio
     * {@code distance / rangeChunks} via exact integer cross-multiplication.
     */
    public WirelessQueryResult querySignal(long networkId, String playerDimension, int playerChunkX, int playerChunkZ) {
        if (networkId <= 0L) {
            return new WirelessQueryResult(WirelessStatus.UNBOUND, null, -1, 0);
        }

        boolean foundAnyForNetwork = false;
        boolean foundSameDimension = false;

        AccessPointEntry bestInRange = null;
        int bestInRangeDist = Integer.MAX_VALUE;
        int bestInRangeRange = 1;

        AccessPointEntry nearestOutOfRange = null;
        int nearestOutDist = Integer.MAX_VALUE;

        for (AccessPointEntry entry : this.entriesByPos.values()) {
            if (entry.networkId() != networkId) {
                continue;
            }
            foundAnyForNetwork = true;
            if (!entry.pos().dimension().equals(playerDimension)) {
                continue;
            }
            foundSameDimension = true;

            int dist = chebyshevChunkDistance(playerChunkX, playerChunkZ, entry.chunkX(), entry.chunkZ());
            int range = entry.rangeChunks();
            if (dist <= range) {
                if (bestInRange == null) {
                    bestInRange = entry;
                    bestInRangeDist = dist;
                    bestInRangeRange = range;
                } else {
                    long lhs = (long) dist * (long) bestInRangeRange;
                    long rhs = (long) bestInRangeDist * (long) range;
                    if (lhs < rhs
                            || (lhs == rhs && dist < bestInRangeDist)
                            || (lhs == rhs && dist == bestInRangeDist && range > bestInRangeRange)) {
                        bestInRange = entry;
                        bestInRangeDist = dist;
                        bestInRangeRange = range;
                    }
                }
            } else if (dist < nearestOutDist) {
                nearestOutDist = dist;
                nearestOutOfRange = entry;
            }
        }

        if (!foundAnyForNetwork) {
            return new WirelessQueryResult(WirelessStatus.NO_ACCESS_POINT, null, -1, 0);
        }
        if (!foundSameDimension) {
            return new WirelessQueryResult(WirelessStatus.WRONG_DIMENSION, null, -1, 0);
        }
        if (bestInRange != null) {
            return new WirelessQueryResult(WirelessStatus.CONNECTED, bestInRange, bestInRangeDist, bestInRangeRange);
        }
        return new WirelessQueryResult(
                WirelessStatus.OUT_OF_RANGE,
                nearestOutOfRange,
                nearestOutDist,
                (nearestOutOfRange != null) ? nearestOutOfRange.rangeChunks() : 0
        );
    }
}

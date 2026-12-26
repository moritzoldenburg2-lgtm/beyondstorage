package de.mts.beyondstorage.neoforge.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Contract for blocks that participate in vertical 64U (4-block) rack columns.
 */
public interface IRackColumnMember {
    /**
     * Returns the horizontal front facing of this rack column member.
     */
    Direction getRackColumnFacing(BlockState state);

    /**
     * Returns {@code true} if {@code state} belongs to this member type and faces
     * {@code expectedFacing}.
     */
    boolean isSameRackColumnFacing(BlockState state, Direction expectedFacing);

    /**
     * Scans contiguous vertical positions matching {@code expectedFacing} around {@code origin},
     * ordered bottom-to-top and capped at {@link RackColumnScannerLogic#MAX_CONTIGUOUS_SCAN_BLOCKS}.
     */
    default List<BlockPos> scanVerticalColumnPositions(
            LevelReader level,
            BlockPos origin,
            Direction expectedFacing
    ) {
        int maxScan = RackColumnScannerLogic.MAX_CONTIGUOUS_SCAN_BLOCKS;
        List<BlockPos> below = new ArrayList<>();
        BlockPos cursor = origin.below();
        while (below.size() < maxScan - 1) {
            BlockState candidate = level.getBlockState(cursor);
            if (!(candidate.getBlock() instanceof IRackColumnMember member)
                    || !member.isSameRackColumnFacing(candidate, expectedFacing)) {
                break;
            }
            below.add(cursor);
            cursor = cursor.below();
        }

        List<BlockPos> result = new ArrayList<>(below.size() + 4);
        for (int i = below.size() - 1; i >= 0; i--) {
            result.add(below.get(i));
        }
        result.add(origin);

        cursor = origin.above();
        while (result.size() < maxScan) {
            BlockState candidate = level.getBlockState(cursor);
            if (!(candidate.getBlock() instanceof IRackColumnMember member)
                    || !member.isSameRackColumnFacing(candidate, expectedFacing)) {
                break;
            }
            result.add(cursor);
            cursor = cursor.above();
        }
        return result;
    }
}

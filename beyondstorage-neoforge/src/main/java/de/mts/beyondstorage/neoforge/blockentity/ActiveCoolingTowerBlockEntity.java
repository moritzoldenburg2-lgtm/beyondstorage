package de.mts.beyondstorage.neoforge.blockentity;

import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Tickless block entity backing {@code beyondstorage:active_cooling_tower}.
 * Stores only client-side rotor animation phase for smooth variable-speed fan rendering.
 */
public class ActiveCoolingTowerBlockEntity extends BlockEntity {
    public float clientAngleDeg = 0.0f;
    public long lastFrameNanos = 0L;

    public ActiveCoolingTowerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ACTIVE_COOLING_TOWER.get(), pos, state);
    }
}

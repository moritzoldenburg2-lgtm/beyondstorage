package de.mts.beyondstorage.neoforge.block;

import de.mts.beyondstorage.neoforge.blockentity.ActiveCoolingTowerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Upgraded external {@code active_cooling_tower} with hollow fan-tunnel geometry and a
 * client-side animated 3D rotor ({@code ActiveCoolingTowerBlockEntityRenderer}).
 * Provides {@code 1,000 HU} air cooling, {@code 2,000 HU} fluid cooling ({@code 300 mB / 20t}),
 * and draws {@code 320 FE/t} (0 HU unpowered). Tickless on the server.
 */
public class ActiveCoolingTowerBlock extends CoolingTowerBlock implements EntityBlock {
    public static final int ACTIVE_AIR_COOLING_HU = 1_000;
    public static final int ACTIVE_FLUID_COOLING_HU = 2_000;
    public static final int ACTIVE_COOLANT_BATCH_MB = 300;
    public static final int ACTIVE_FE_PER_TICK = 320;

    public ActiveCoolingTowerBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    public int getAirCoolingHu() {
        return ACTIVE_AIR_COOLING_HU;
    }

    @Override
    public int getFluidCoolingHu() {
        return ACTIVE_FLUID_COOLING_HU;
    }

    @Override
    public int getCoolantBatchMb() {
        return ACTIVE_COOLANT_BATCH_MB;
    }

    @Override
    public int getFePerTick() {
        return ACTIVE_FE_PER_TICK;
    }

    @Override
    public boolean isActiveTower() {
        return true;
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return false;
    }

    @Override
    protected int getLightDampening(BlockState state) {
        return 0;
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0f;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ActiveCoolingTowerBlockEntity(pos, state);
    }
}

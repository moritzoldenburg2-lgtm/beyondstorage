package de.mts.beyondstorage.neoforge.blockentity;

import de.mts.beyondstorage.neoforge.block.ActiveCoolingTowerBlock;
import de.mts.beyondstorage.neoforge.cabling.StandaloneCableBlockEntity;
import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/**
 * Tickless block entity backing {@code beyondstorage:active_cooling_tower}.
 * Stores client-side rotor animation phase and exposes a lightweight FE intake handler so
 * standalone power cables and external generators can feed the tower directly.
 */
public class ActiveCoolingTowerBlockEntity extends BlockEntity {
    public float clientAngleDeg = 0.0f;
    public long lastFrameNanos = 0L;

    private static volatile StandaloneCableBlockEntity.@Nullable ExternalEnergySink towerEnergySinkCallback;

    private final EnergyHandler energyHandler = new EnergyHandler() {
        @Override
        public long getAmountAsLong() {
            return 0L;
        }

        @Override
        public long getCapacityAsLong() {
            return ActiveCoolingTowerBlock.ACTIVE_FE_PER_TICK;
        }

        @Override
        public int insert(int amount, TransactionContext transaction) {
            TransferPreconditions.checkNonNegative(amount);
            if (amount == 0 || ActiveCoolingTowerBlockEntity.this.level == null) {
                return 0;
            }
            StandaloneCableBlockEntity.ExternalEnergySink sink = towerEnergySinkCallback;
            int accepted = Math.min(amount, ActiveCoolingTowerBlock.ACTIVE_FE_PER_TICK);
            if (sink != null) {
                return sink.receiveExternalFe(
                        ActiveCoolingTowerBlockEntity.this.level,
                        ActiveCoolingTowerBlockEntity.this.worldPosition,
                        accepted,
                        false
                );
            }
            return 0;
        }

        @Override
        public int extract(int amount, TransactionContext transaction) {
            TransferPreconditions.checkNonNegative(amount);
            return 0;
        }
    };

    public ActiveCoolingTowerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ACTIVE_COOLING_TOWER.get(), pos, state);
    }

    public static void setExternalEnergySink(StandaloneCableBlockEntity.@Nullable ExternalEnergySink callback) {
        towerEnergySinkCallback = callback;
    }

    public EnergyHandler getEnergyHandler() {
        return this.energyHandler;
    }
}

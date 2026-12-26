package de.mts.beyondstorage.neoforge.runtime;

import de.mts.beyondstorage.neoforge.fabric.CableTrayFabricBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * Central event-driven coordinator bridging {@code CableTrayBlockEntity},
 * {@code StandaloneCableBlockEntity}, and {@code ActiveCoolingTowerBlockEntity} mutations and
 * external FE injections into {@link CableTrayFabricBridge} and {@link BeyondStorageRuntimeManager}.
 */
public final class CableTopologyCoordinator {
    private CableTopologyCoordinator() {
    }

    public static void onTrayChanged(Level level, BlockPos pos) {
        if (level.isClientSide()) {
            return;
        }
        CableTrayFabricBridge.onTrayTopologyChanged(level, pos);
        if (level instanceof ServerLevel serverLevel) {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                runtime.onCableConductorMutated(serverLevel, pos);
            }
        }
    }

    public static void onStandaloneChanged(Level level, BlockPos pos) {
        if (level.isClientSide()) {
            return;
        }
        CableTrayFabricBridge.onStandaloneCableChanged(level, pos);
        if (level instanceof ServerLevel serverLevel) {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                runtime.onCableConductorMutated(serverLevel, pos);
            }
        }
    }

    public static int receiveExternalFeAtCable(Level level, BlockPos pos, int amount, boolean simulate) {
        return injectFe(level, pos, amount, simulate);
    }

    public static int receiveExternalFeAtTray(Level level, BlockPos pos, int amount, boolean simulate) {
        return injectFe(level, pos, amount, simulate);
    }

    public static int receiveExternalFeAtTower(Level level, BlockPos pos, int amount, boolean simulate) {
        return injectFe(level, pos, amount, simulate);
    }

    private static int injectFe(Level level, BlockPos pos, int amount, boolean simulate) {
        if (level.isClientSide() || amount <= 0) {
            return 0;
        }
        if (simulate) {
            return amount;
        }
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return 0;
        }
        return runtime.injectExternalCircuitFe(NodePos.of(level.dimension(), pos), amount);
    }
}

package de.mts.beyondstorage.neoforge.blockentity;

import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.neoforge.block.TerminalBlock;
import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.ManagedNetwork;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Tickless passive BlockEntity for {@link TerminalBlock}. Registers itself in
 * {@code NetworkTopologyService} for 1 Switch-Port accounting and live {@code ONLINE} state updates.
 */
public class TerminalBlockEntity extends BlockEntity {
    public TerminalBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TERMINAL.get(), pos, state);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level instanceof ServerLevel serverLevel) {
            syncToRuntime(serverLevel);
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level instanceof ServerLevel serverLevel) {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                NodePos gPos = NodePos.of(serverLevel.dimension(), pos);
                runtime.runExclusiveBarrier(topo -> {
                    topo.removeTerminal(gPos);
                    topo.onNodeRemoved(gPos, runtime.getWorldAccess());
                });
            }
        }
        super.preRemoveSideEffects(pos, state);
    }

    public void syncToRuntime(ServerLevel serverLevel) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return;
        }
        NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);
        Boolean online = runtime.withExclusiveBarrier(topo -> {
            topo.upsertTerminal(gPos);
            ManagedNetwork net = topo.getNetworkAt(gPos);
            if (net == null) {
                return Boolean.FALSE;
            }
            NetworkState state = net.getState();
            state.forceRefreshTopology();
            return state.getPowerGrid().isPowered() && !state.hasPortDeficit();
        });
        if (online != null) {
            BlockState current = getBlockState();
            if (current.hasProperty(TerminalBlock.ONLINE) && current.getValue(TerminalBlock.ONLINE) != online) {
                serverLevel.setBlock(this.worldPosition, current.setValue(TerminalBlock.ONLINE, online), Block.UPDATE_CLIENTS);
            }
        }
    }
}

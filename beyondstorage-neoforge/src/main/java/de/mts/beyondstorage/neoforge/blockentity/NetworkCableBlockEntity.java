package de.mts.beyondstorage.neoforge.blockentity;

import de.mts.beyondstorage.neoforge.block.CablePartRaycast;
import de.mts.beyondstorage.neoforge.block.CableStatus;
import de.mts.beyondstorage.neoforge.component.GateConfigComponent;
import de.mts.beyondstorage.neoforge.menu.MachineGateMenu;
import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.ManagedNetwork;
import de.mts.beyondstorage.neoforge.runtime.NetworkTopologyService;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.model.data.ModelData;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * Passive BlockEntity for {@code network_cable} with <strong>zero {@code BlockEntityTicker}s</strong>.
 * Holds up to 6 directional {@link MachineGateAttachment} cable-bus modules and synchronizes the
 * dynamic {@link CableRenderState} (cable load status + attached bus modes/statuses) via {@link ModelData}.
 */
public class NetworkCableBlockEntity extends BlockEntity {
    private final @Nullable MachineGateAttachment[] attachments = new MachineGateAttachment[6];
    private byte cableStatus = CableStatus.OFFLINE;
    private CableRenderState renderState = CableRenderState.DEFAULT;

    public NetworkCableBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.NETWORK_CABLE.get(), pos, state);
    }

    public boolean hasAttachment(Direction side) {
        return this.attachments[side.get3DDataValue()] != null;
    }

    public @Nullable MachineGateAttachment getAttachment(Direction side) {
        return this.attachments[side.get3DDataValue()];
    }

    public int getAttachedMask() {
        int mask = 0;
        for (Direction side : Direction.values()) {
            if (this.attachments[side.get3DDataValue()] != null) {
                mask |= CablePartRaycast.bit(side);
            }
        }
        return mask;
    }

    public int getAttachmentCount() {
        int count = 0;
        for (int i = 0; i < 6; i++) {
            if (this.attachments[i] != null) {
                count++;
            }
        }
        return count;
    }

    public byte getCableStatus() {
        return this.cableStatus;
    }

    public CableRenderState getRenderState() {
        return this.renderState;
    }

    /**
     * Attaches a new {@code machine_gate} bus on {@code side}. Returns {@code false} if occupied.
     */
    public boolean attachGate(
            Direction side,
            @Nullable GateConfigComponent config,
            @Nullable ServerLevel serverLevel
    ) {
        int idx = side.get3DDataValue();
        if (this.attachments[idx] != null) {
            return false;
        }
        MachineGateAttachment attachment = new MachineGateAttachment(this, side);
        if (config != null) {
            attachment.applyGateConfigComponent(config);
        }
        this.attachments[idx] = attachment;

        if (serverLevel != null) {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                ensureGateId(attachment, runtime);
                syncAttachmentToRuntime(attachment, serverLevel, runtime, true);
                runtime.registerLoadedGate(attachment);
                runtime.refreshEndpointStatus(serverLevel, attachment);
            }
        }

        rebuildRenderState();
        setChanged();
        syncToClients(Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
        return true;
    }

    /**
     * Detaches only the {@code machine_gate} bus on {@code side} and returns its configured drop stack.
     * Returns {@link ItemStack#EMPTY} if no bus is mounted on that side.
     */
    public ItemStack detachGate(Direction side, @Nullable ServerLevel serverLevel) {
        int idx = side.get3DDataValue();
        MachineGateAttachment removed = this.attachments[idx];
        if (removed == null) {
            return ItemStack.EMPTY;
        }
        this.attachments[idx] = null;
        ItemStack dropped = removed.createDroppedStack();

        if (serverLevel != null) {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                if (removed.getGateId() > 0L) {
                    runtime.unregisterLoadedGate(removed.getGateId());
                }
                NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);
                runtime.runExclusiveBarrier(topo ->
                        topo.onGateDetached(gPos, side, runtime.getWorldAccess()));
            }
        }

        rebuildRenderState();
        setChanged();
        syncToClients(Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
        return dropped;
    }

    public CableRenderState rebuildRenderState() {
        int attachedMask = 0;
        int packedModes = 0;
        int packedStatuses = 0;
        for (Direction side : Direction.values()) {
            MachineGateAttachment att = this.attachments[side.get3DDataValue()];
            if (att == null) {
                continue;
            }
            attachedMask |= CablePartRaycast.bit(side);
            packedModes = CableRenderState.pack2Bit(packedModes, side, att.getMode() & 0x3);
            packedStatuses = CableRenderState.pack2Bit(packedStatuses, side, att.getRuntimeStatus().code() & 0x3);
        }
        CableRenderState next = new CableRenderState(this.cableStatus, attachedMask, packedModes, packedStatuses);
        this.renderState = next;
        return next;
    }

    /**
     * Updates the cable's emissive load status from the runtime manager. Only triggers a client sync
     * packet &amp; chunk remesh when the value actually changed.
     */
    public void updateCableStatusFromRuntime(byte status) {
        if (this.cableStatus == status && this.renderState.cableStatus() == status) {
            return;
        }
        this.cableStatus = status;
        CableRenderState prev = this.renderState;
        CableRenderState next = rebuildRenderState();
        if (!Objects.equals(prev, next)) {
            setChanged();
            syncToClients(Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
        }
    }

    void onAttachmentConfigChanged(MachineGateAttachment attachment, ServerLevel serverLevel) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime != null) {
            ensureGateId(attachment, runtime);
            syncAttachmentToRuntime(attachment, serverLevel, runtime, false);
            runtime.refreshEndpointStatus(serverLevel, attachment);
        }
        rebuildRenderState();
        setChanged();
        syncToClients(Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
    }

    void onAttachmentVisualChanged() {
        CableRenderState prev = this.renderState;
        CableRenderState next = rebuildRenderState();
        if (!Objects.equals(prev, next)) {
            setChanged();
            syncToClients(Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
        }
    }

    private void ensureGateId(MachineGateAttachment attachment, BeyondStorageRuntimeManager runtime) {
        if (attachment.getGateId() <= 0L) {
            Long allocated = runtime.withExclusiveBarrier(NetworkTopologyService::allocateGateId);
            if (allocated != null && allocated > 0L) {
                attachment.setGateId(allocated);
                setChanged();
            }
        }
    }

    private void syncAttachmentToRuntime(
            MachineGateAttachment attachment,
            ServerLevel serverLevel,
            BeyondStorageRuntimeManager runtime,
            boolean newlyAttached
    ) {
        if (attachment.getGateId() <= 0L) {
            return;
        }
        NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);
        NetworkTopologyService.GateNodeMeta meta = new NetworkTopologyService.GateNodeMeta(
                attachment.getGateId(),
                gPos,
                attachment.getMode(),
                attachment.getPriority(),
                attachment.getActiveFilterStrings(),
                attachment.isFeBridgeEnabled(),
                attachment.getMaxFeBridgePerTick(),
                attachment.getFacing(),
                attachment.getFilterMode(),
                attachment.getProcessingPatterns()
        );
        runtime.runExclusiveBarrier(topo -> {
            if (newlyAttached) {
                topo.onGateAttached(meta, runtime.getWorldAccess());
            } else {
                topo.upsertGate(meta);
            }
            topo.setGateChunkLoaded(meta.gateId(), true);
            ManagedNetwork net = topo.getNetworkAt(gPos);
            if (net != null) {
                topo.syncSubnetUplink(meta, net);
                runtime.markNetworkRecipesDirty(net.getNetworkId());
            }
        });
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level instanceof ServerLevel serverLevel) {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                for (int i = 0; i < 6; i++) {
                    MachineGateAttachment att = this.attachments[i];
                    if (att == null) {
                        continue;
                    }
                    ensureGateId(att, runtime);
                    syncAttachmentToRuntime(att, serverLevel, runtime, false);
                    runtime.registerLoadedGate(att);
                }
                NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);
                byte status = runtime.resolveCableStatusAt(gPos);
                updateCableStatusFromRuntime(status);
                for (int i = 0; i < 6; i++) {
                    MachineGateAttachment att = this.attachments[i];
                    if (att != null) {
                        runtime.refreshEndpointStatus(serverLevel, att);
                    }
                }
            }
        }
    }

    @Override
    public void onChunkUnloaded() {
        if (this.level instanceof ServerLevel) {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                for (int i = 0; i < 6; i++) {
                    MachineGateAttachment att = this.attachments[i];
                    if (att != null && att.getGateId() > 0L) {
                        runtime.unregisterLoadedGate(att.getGateId());
                    }
                }
            }
        }
        super.onChunkUnloaded();
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level instanceof ServerLevel serverLevel) {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            for (int i = 0; i < 6; i++) {
                MachineGateAttachment att = this.attachments[i];
                if (att == null) {
                    continue;
                }
                this.attachments[i] = null;
                Block.popResource(serverLevel, pos, att.createDroppedStack());
                if (runtime != null && att.getGateId() > 0L) {
                    runtime.unregisterLoadedGate(att.getGateId());
                }
            }
            if (runtime != null) {
                NodePos gPos = NodePos.of(serverLevel.dimension(), pos);
                runtime.runExclusiveBarrier(topo ->
                        topo.onNodeRemoved(gPos, runtime.getWorldAccess()));
            }
        }
        super.preRemoveSideEffects(pos, state);
    }

    public @Nullable MenuProvider createGateMenuProvider(Direction side) {
        MachineGateAttachment attachment = getAttachment(side);
        if (attachment == null) {
            return null;
        }
        return new SimpleMenuProvider(
                (containerId, playerInventory, player) -> new MachineGateMenu(containerId, playerInventory, attachment),
                Component.translatable("block.beyondstorage.machine_gate")
        );
    }

    @Override
    public ModelData getModelData() {
        return ModelData.builder().with(CableRenderState.PROPERTY, this.renderState).build();
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("attached_mask", getAttachedMask());
        output.putByte("cable_status", this.cableStatus);
        output.store("render_state", CableRenderState.CODEC, this.renderState);
        for (int i = 0; i < 6; i++) {
            MachineGateAttachment att = this.attachments[i];
            if (att != null) {
                att.save(output);
            }
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        int mask = input.getIntOr("attached_mask", 0);
        this.cableStatus = input.getByteOr("cable_status", CableStatus.OFFLINE);
        for (Direction side : Direction.values()) {
            int idx = side.get3DDataValue();
            if ((mask & CablePartRaycast.bit(side)) != 0) {
                MachineGateAttachment att = new MachineGateAttachment(this, side);
                att.load(input);
                this.attachments[idx] = att;
            } else {
                this.attachments[idx] = null;
            }
        }
        CableRenderState rebuilt = rebuildRenderState();
        input.read("render_state", CableRenderState.CODEC).ifPresent(rs -> {
            // Keep attachment bitmask strictly consistent with deserialized attachments.
            if (rs.attachedMask() == rebuilt.attachedMask()) {
                this.renderState = rs;
                this.cableStatus = rs.cableStatus();
            }
        });
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public void handleUpdateTag(ValueInput input) {
        loadAdditional(input);
        onClientSyncReceived();
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ValueInput valueInput) {
        loadAdditional(valueInput);
        onClientSyncReceived();
    }

    private void onClientSyncReceived() {
        if (this.level == null || !this.level.isClientSide()) {
            return;
        }
        requestModelDataUpdate();
        BlockState state = getBlockState();
        this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
    }

    private void syncToClients(int flags) {
        if (this.level != null && !this.level.isClientSide()) {
            BlockState state = getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, state, state, flags);
        }
    }
}

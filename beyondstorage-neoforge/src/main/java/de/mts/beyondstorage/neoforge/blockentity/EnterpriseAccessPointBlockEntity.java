package de.mts.beyondstorage.neoforge.blockentity;

import de.mts.beyondstorage.core.controlplane.ApHardwareTier;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * Passive BlockEntity for {@code EnterpriseAccessPointBlock} with <strong>zero {@code BlockEntityTicker}</strong>.
 * Tracks control-plane identity, custom label, PoE state, active client count, and tier-gated
 * inter-dimensional relay support.
 */
public class EnterpriseAccessPointBlockEntity extends BlockEntity {
    public static final int MAX_CUSTOM_NAME_LENGTH = 28;

    private static final String TAG_AP_TIER = "ap_tier";
    private static final String TAG_DEVICE_NODE_ID = "device_node_id";
    private static final String TAG_CUSTOM_NAME = "custom_name";
    private static final String TAG_INTER_DIM_RELAY = "inter_dim_relay";
    private static final String TAG_POE_POWERED = "poe_powered";
    private static final String TAG_ACTIVE_CLIENT_COUNT = "active_client_count";

    private final ApHardwareTier tier;
    private long deviceNodeId;
    private String customName = "";
    private boolean interDimensionalRelay;
    private boolean poePowered;
    private int activeClientCount;

    public EnterpriseAccessPointBlockEntity(
            BlockEntityType<?> type,
            BlockPos pos,
            BlockState state,
            ApHardwareTier tier
    ) {
        super(type, pos, state);
        this.tier = Objects.requireNonNull(tier, "tier");
    }

    /**
     * Convenience factory helper for Wave 2B {@code BlockEntityType} registration.
     */
    public static EnterpriseAccessPointBlockEntity create(
            BlockEntityType<?> type,
            BlockPos pos,
            BlockState state,
            ApHardwareTier tier
    ) {
        return new EnterpriseAccessPointBlockEntity(type, pos, state, tier);
    }

    public ApHardwareTier getTier() {
        return this.tier;
    }

    public long getDeviceNodeId() {
        return this.deviceNodeId;
    }

    public void setDeviceNodeId(long deviceNodeId) {
        long normalized = Math.max(0L, deviceNodeId);
        if (this.deviceNodeId != normalized) {
            this.deviceNodeId = normalized;
            markDirtyAndSync();
        }
    }

    public String getCustomName() {
        return this.customName;
    }

    public void setCustomName(@Nullable String customName) {
        String sanitized = sanitizeCustomName(customName);
        if (!this.customName.equals(sanitized)) {
            this.customName = sanitized;
            markDirtyAndSync();
        }
    }

    public boolean isInterDimensionalRelay() {
        return this.tier.supportsDimRelay() && this.interDimensionalRelay;
    }

    public boolean setInterDimensionalRelay(boolean enabled) {
        boolean effective = enabled && this.tier.supportsDimRelay();
        if (this.interDimensionalRelay != effective) {
            this.interDimensionalRelay = effective;
            markDirtyAndSync();
        }
        return this.interDimensionalRelay;
    }

    public boolean isPoePowered() {
        return this.poePowered;
    }

    public void setPoePowered(boolean poePowered) {
        if (this.poePowered != poePowered) {
            this.poePowered = poePowered;
            markDirtyAndSync();
        }
    }

    public int getActiveClientCount() {
        return this.activeClientCount;
    }

    public void setActiveClientCount(int activeClientCount) {
        int clamped = Math.max(0, activeClientCount);
        if (this.activeClientCount != clamped) {
            this.activeClientCount = clamped;
            markDirtyAndSync();
        }
    }

    public String getDisplayLabel() {
        if (!this.customName.isEmpty()) {
            return this.customName;
        }
        return this.tier.itemId();
    }

    public void syncToRuntime(ServerLevel serverLevel) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return;
        }
        int rangeChunks = Math.max(1, (this.tier.rangeBlocks() + 15) / 16);
        int fePerTick = (int) Math.min(Integer.MAX_VALUE, Math.max(0L, this.tier.poeDrawFePerTick()));
        NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);
        runtime.runExclusiveBarrier(topo ->
                topo.upsertAccessPoint(gPos, rangeChunks, fePerTick));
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
                runtime.runExclusiveBarrier(topo ->
                        topo.onNodeRemoved(gPos, runtime.getWorldAccess()));
            }
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putString(TAG_AP_TIER, this.tier.name());
        output.putLong(TAG_DEVICE_NODE_ID, this.deviceNodeId);
        if (!this.customName.isEmpty()) {
            output.putString(TAG_CUSTOM_NAME, this.customName);
        }
        output.putBoolean(TAG_INTER_DIM_RELAY, this.interDimensionalRelay && this.tier.supportsDimRelay());
        output.putBoolean(TAG_POE_POWERED, this.poePowered);
        output.putInt(TAG_ACTIVE_CLIENT_COUNT, this.activeClientCount);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.deviceNodeId = Math.max(0L, input.getLongOr(TAG_DEVICE_NODE_ID, 0L));
        this.customName = sanitizeCustomName(input.getStringOr(TAG_CUSTOM_NAME, ""));
        this.interDimensionalRelay = this.tier.supportsDimRelay()
                && input.getBooleanOr(TAG_INTER_DIM_RELAY, false);
        this.poePowered = input.getBooleanOr(TAG_POE_POWERED, false);
        this.activeClientCount = Math.max(0, input.getIntOr(TAG_ACTIVE_CLIENT_COUNT, 0));
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public void handleUpdateTag(ValueInput input) {
        loadAdditional(input);
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ValueInput valueInput) {
        loadAdditional(valueInput);
    }

    private void markDirtyAndSync() {
        setChanged();
        if (this.level != null && !this.level.isClientSide()) {
            BlockState state = getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    public static String sanitizeCustomName(@Nullable String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.length() > MAX_CUSTOM_NAME_LENGTH) {
            return trimmed.substring(0, MAX_CUSTOM_NAME_LENGTH);
        }
        return trimmed;
    }
}

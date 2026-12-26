package de.mts.beyondstorage.neoforge.blockentity;

import de.mts.beyondstorage.neoforge.block.TopLoaderDrawerBlock;
import de.mts.beyondstorage.neoforge.block.TopLoaderGeometry;
import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.model.data.ModelData;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * Stateless proxy BlockEntity for an extended 4U 60-bay top-loader storage drawer.
 *
 * <p>Persists <strong>only</strong> {@code parentRackPos} and {@code baseU} ({@code 0..12}).
 * Never stores {@code ItemStack}s, {@code DriveRef}s, or {@code PartitionId}s.
 * Uses <strong>zero BlockEntity ticks</strong> (no {@code getTicker}).
 */
public class TopLoaderDrawerBlockEntity extends BlockEntity {
    public static final int ANIM_DURATION_TICKS = 8;

    private static volatile @Nullable Consumer<TopLoaderDrawerBlockEntity> clientAnimationRegistrar;

    private @Nullable BlockPos parentRackPos;
    private int baseU;
    private TopLoaderRenderState renderState = TopLoaderRenderState.EMPTY;

    // Transient server -> client animation event fields (getUpdateTag only; never saved to disk).
    private int animNonce;
    private boolean animRetracting;
    private boolean serverRetracting;

    // Client-only animation state (driven by ClientTopLoaderAnimationTracker on ClientTickEvent.Post).
    private int lastSeenAnimNonce;
    private int clientAnimTicksRemaining;
    private boolean clientAnimRetracting;

    public TopLoaderDrawerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TOPLOADER_DRAWER.get(), pos, state);
        if (state.hasProperty(TopLoaderDrawerBlock.BASE_U)) {
            this.baseU = state.getValue(TopLoaderDrawerBlock.BASE_U);
        }
    }

    public static void setClientAnimationRegistrar(@Nullable Consumer<TopLoaderDrawerBlockEntity> registrar) {
        clientAnimationRegistrar = registrar;
    }

    public @Nullable BlockPos getParentRackPos() {
        return this.parentRackPos;
    }

    public int getBaseU() {
        return this.baseU;
    }

    public void setParentBinding(BlockPos parentRackPos, int baseU) {
        this.parentRackPos = parentRackPos.immutable();
        this.baseU = Math.clamp(baseU, TopLoaderGeometry.MIN_BASE_U, TopLoaderGeometry.MAX_BASE_U);
        setChanged();
    }

    public TopLoaderRenderState getRenderState() {
        return this.renderState;
    }

    public TopLoaderRenderState getEffectiveClientRenderState() {
        return this.renderState.withAnimating(isClientAnimating());
    }

    public boolean isClientAnimating() {
        return this.clientAnimTicksRemaining > 0;
    }

    public int getClientAnimTicksRemaining() {
        return this.clientAnimTicksRemaining;
    }

    public boolean isClientAnimRetracting() {
        return this.clientAnimRetracting;
    }

    public int getClientAnimNonce() {
        return this.animNonce;
    }

    public boolean isServerRetracting() {
        return this.serverRetracting;
    }

    public void beginServerRetract() {
        if (this.serverRetracting) {
            return;
        }
        this.serverRetracting = true;
        triggerClientRetractAnimation();
    }

    /**
     * Returns normalized {@code 0..1} drawer extension progress for client-side slide animation:
     * extending goes {@code 0 -> 1}; retracting goes {@code 1 -> 0}; steady-state returns {@code 1.0f}.
     */
    public float getClientAnimProgress(float partialTick) {
        if (this.clientAnimTicksRemaining <= 0) {
            return 1.0f;
        }
        float remaining = Math.max(0.0f, this.clientAnimTicksRemaining - Math.clamp(partialTick, 0.0f, 1.0f));
        float elapsed = Math.clamp(1.0f - (remaining / (float) ANIM_DURATION_TICKS), 0.0f, 1.0f);
        // Smoothstep ease-out
        float eased = 1.0f - (1.0f - elapsed) * (1.0f - elapsed);
        return this.clientAnimRetracting ? (1.0f - eased) : eased;
    }

    /**
     * Advances the active client-side 8-tick slide animation by one tick.
     *
     * @return {@code true} while still animating, {@code false} when completed and remesh triggered.
     */
    public boolean tickClientAnimation() {
        if (this.clientAnimTicksRemaining <= 0) {
            return false;
        }
        this.clientAnimTicksRemaining--;
        if (this.clientAnimTicksRemaining <= 0) {
            this.clientAnimRetracting = false;
            this.animRetracting = false;
            if (this.level != null && this.level.isClientSide()) {
                requestModelDataUpdate();
                BlockState state = getBlockState();
                this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
            }
            return false;
        }
        return true;
    }

    public void triggerClientRetractAnimation() {
        if (this.level != null && !this.level.isClientSide()) {
            this.animNonce++;
            this.animRetracting = true;
            syncToClients(Block.UPDATE_ALL);
        }
    }

    public void setRenderStateFromParent(TopLoaderRenderState nextState, boolean triggerExtendAnim) {
        TopLoaderRenderState normalized = (nextState == null)
                ? TopLoaderRenderState.EMPTY
                : nextState.withAnimating(false);
        boolean changed = !Objects.equals(this.renderState, normalized);
        if (!changed && !triggerExtendAnim) {
            return;
        }
        this.renderState = normalized;
        if (triggerExtendAnim) {
            this.animNonce++;
            this.animRetracting = false;
        }
        setChanged();
        syncToClients(Block.UPDATE_ALL);
    }

    /**
     * Resolves and validates the owning {@link ServerRackBlockEntity}.
     *
     * <p>On the server, if the parent rack is missing, no longer holds a {@code pulloutCapable}
     * server at {@code baseU}, or disagrees on {@code openDrawerBaseU}, this proxy block silently
     * removes itself ({@code Blocks.AIR}) and returns {@code null}.
     */
    public @Nullable ServerRackBlockEntity resolveParentRack(Level level) {
        BlockPos parentPos = this.parentRackPos;
        if (parentPos == null) {
            BlockState state = getBlockState();
            if (state.hasProperty(TopLoaderDrawerBlock.FACING)) {
                parentPos = this.worldPosition.relative(state.getValue(TopLoaderDrawerBlock.FACING).getOpposite());
            }
        }
        if (parentPos == null || !level.isLoaded(parentPos)) {
            return null;
        }
        BlockEntity be = level.getBlockEntity(parentPos);
        if (be instanceof ServerRackBlockEntity rackBe
                && rackBe.isValidOpenTopLoaderAt(level, this.baseU)) {
            return rackBe;
        }
        if (!level.isClientSide()) {
            level.setBlock(this.worldPosition, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        return null;
    }

    @Override
    public ModelData getModelData() {
        return ModelData.of(TopLoaderRenderState.PROPERTY, getEffectiveClientRenderState());
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (this.level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            BlockPos parentPos = this.parentRackPos;
            if (parentPos == null && state.hasProperty(TopLoaderDrawerBlock.FACING)) {
                parentPos = pos.relative(state.getValue(TopLoaderDrawerBlock.FACING).getOpposite());
            }
            if (parentPos != null && serverLevel.isLoaded(parentPos)
                    && serverLevel.getBlockEntity(parentPos) instanceof ServerRackBlockEntity rackBe) {
                rackBe.onDrawerClosedOrDestroyed(serverLevel, this.baseU);
            }
        }
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (this.parentRackPos != null) {
            output.store("parent_rack_pos", BlockPos.CODEC, this.parentRackPos);
        }
        output.putInt("base_u", this.baseU);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.parentRackPos = input.read("parent_rack_pos", BlockPos.CODEC).orElse(null);
        this.baseU = Math.clamp(
                input.getIntOr("base_u", this.baseU),
                TopLoaderGeometry.MIN_BASE_U,
                TopLoaderGeometry.MAX_BASE_U
        );
        // Transient render & animation payload (present in network update packets only).
        input.read("render_state", TopLoaderRenderState.CODEC)
                .ifPresent(rs -> this.renderState = rs.withAnimating(false));
        this.animNonce = input.getIntOr("anim_nonce", this.animNonce);
        this.animRetracting = input.getBooleanOr("anim_retracting", false);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = saveCustomOnly(registries);
        TopLoaderRenderState.CODEC.encodeStart(NbtOps.INSTANCE, this.renderState.withAnimating(false))
                .result()
                .ifPresent(nbt -> tag.put("render_state", nbt));
        if (this.animNonce != 0) {
            tag.putInt("anim_nonce", this.animNonce);
            tag.putBoolean("anim_retracting", this.animRetracting);
        }
        return tag;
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
        if (this.animNonce != 0 && this.animNonce != this.lastSeenAnimNonce) {
            this.lastSeenAnimNonce = this.animNonce;
            this.clientAnimRetracting = this.animRetracting;
            this.clientAnimTicksRemaining = ANIM_DURATION_TICKS;
            Consumer<TopLoaderDrawerBlockEntity> registrar = clientAnimationRegistrar;
            if (registrar != null) {
                registrar.accept(this);
            }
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

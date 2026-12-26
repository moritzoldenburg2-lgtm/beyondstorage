package de.mts.beyondstorage.neoforge.cabling;

import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.core.cabling.StrandDomain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.model.data.ModelData;
import net.neoforged.neoforge.model.data.ModelProperty;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * Tickless block entity backing {@code beyondstorage:standalone_cable}.
 * Stores a single canonical {@link CablePalette} ID ({@code 1..9}) and optional disconnected side mask.
 */
public class StandaloneCableBlockEntity extends BlockEntity {
    public static final String TAG_PALETTE_ID = "palette_id";
    public static final String TAG_DISCONNECTED_MASK = "disconnected_mask";

    public record RenderData(short paletteId) {
        public static final ModelProperty<RenderData> PROPERTY = new ModelProperty<>();
        public static final RenderData DEFAULT = new RenderData(CablePalette.CAT_6A_10G.paletteId());
    }

    private static volatile @Nullable Supplier<? extends BlockEntityType<StandaloneCableBlockEntity>> typeSupplier;
    private static volatile @Nullable BiConsumer<Level, BlockPos> onTopologyChangedListener;
    private static volatile @Nullable ExternalEnergySink energySinkCallback;

    @FunctionalInterface
    public interface ExternalEnergySink {
        int receiveExternalFe(Level level, BlockPos pos, int amount, boolean simulate);
    }

    private short paletteId = CablePalette.CAT_6A_10G.paletteId();
    private int disconnectedSidesMask;
    private final CableEnergyHandler energyHandler = new CableEnergyHandler();

    public StandaloneCableBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public StandaloneCableBlockEntity(BlockPos pos, BlockState state) {
        this(requireRegisteredType(), pos, state);
    }

    public static void setTypeSupplier(@Nullable Supplier<? extends BlockEntityType<StandaloneCableBlockEntity>> supplier) {
        typeSupplier = supplier;
    }

    public static @Nullable BlockEntityType<StandaloneCableBlockEntity> getRegisteredType() {
        Supplier<? extends BlockEntityType<StandaloneCableBlockEntity>> supplier = typeSupplier;
        return supplier != null ? supplier.get() : null;
    }

    private static BlockEntityType<StandaloneCableBlockEntity> requireRegisteredType() {
        BlockEntityType<StandaloneCableBlockEntity> type = getRegisteredType();
        if (type == null) {
            throw new IllegalStateException("StandaloneCableBlockEntity type supplier has not been registered yet");
        }
        return type;
    }

    public static void setOnTopologyChangedListener(@Nullable BiConsumer<Level, BlockPos> listener) {
        onTopologyChangedListener = listener;
    }

    public static void setExternalEnergySink(@Nullable ExternalEnergySink callback) {
        energySinkCallback = callback;
    }

    public static void notifyTopologyChanged(@Nullable Level level, @Nullable BlockPos pos) {
        if (level == null || pos == null || level.isClientSide()) {
            return;
        }
        BiConsumer<Level, BlockPos> listener = onTopologyChangedListener;
        if (listener != null) {
            listener.accept(level, pos);
        }
    }

    public short getPaletteId() {
        return this.paletteId;
    }

    public @Nullable CableSpec getSpec() {
        return CablePalette.byPaletteId(this.paletteId);
    }

    public @Nullable StrandDomain getDomain() {
        CableSpec spec = getSpec();
        return spec != null ? spec.domain() : null;
    }

    public boolean isPowerCable() {
        StrandDomain domain = getDomain();
        return domain != null && domain.isPower();
    }

    public boolean isDataCable() {
        StrandDomain domain = getDomain();
        return domain != null && domain.isData();
    }

    public void setPaletteId(short paletteId) {
        CableSpec spec = CablePalette.byPaletteId(paletteId);
        if (spec == null) {
            return;
        }
        if (this.paletteId == paletteId) {
            return;
        }
        this.paletteId = paletteId;
        setChanged();
        if (this.level != null) {
            if (this.level.isClientSide()) {
                requestModelDataUpdate();
            } else {
                BlockState state = getBlockState();
                this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
                notifyTopologyChanged(this.level, this.worldPosition);
            }
        }
    }

    public int getDisconnectedSidesMask() {
        return this.disconnectedSidesMask & 0x3F;
    }

    public boolean isSideDisconnected(@Nullable Direction dir) {
        return dir != null && (this.disconnectedSidesMask & (1 << dir.get3DDataValue())) != 0;
    }

    public void setSideDisconnected(Direction dir, boolean disconnected) {
        int bit = 1 << dir.get3DDataValue();
        int next = disconnected ? (this.disconnectedSidesMask | bit) : (this.disconnectedSidesMask & ~bit);
        if (next != this.disconnectedSidesMask) {
            this.disconnectedSidesMask = next & 0x3F;
            setChanged();
            if (this.level != null && !this.level.isClientSide()) {
                BlockState state = getBlockState();
                if (state.getBlock() instanceof StandaloneCableBlock block) {
                    BlockState updated = block.computeConnections(state, this.level, this.worldPosition);
                    if (updated != state) {
                        this.level.setBlock(this.worldPosition, updated, Block.UPDATE_ALL);
                    }
                }
                this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
                notifyTopologyChanged(this.level, this.worldPosition);
            }
        }
    }

    /**
     * Exposes a pre-allocated {@link EnergyHandler} exclusively for power-domain standalone cables.
     * Data cables strictly return {@code null}.
     */
    public @Nullable EnergyHandler getEnergyHandler(@Nullable Direction side) {
        if (!isPowerCable()) {
            return null;
        }
        if (side != null && isSideDisconnected(side)) {
            return null;
        }
        return this.energyHandler;
    }

    @Override
    public ModelData getModelData() {
        return ModelData.builder()
                .with(RenderData.PROPERTY, new RenderData(this.paletteId))
                .build();
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putShort(TAG_PALETTE_ID, this.paletteId);
        output.putByte(TAG_DISCONNECTED_MASK, (byte) (this.disconnectedSidesMask & 0x3F));
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        short loaded = (short) input.getShortOr(TAG_PALETTE_ID, CablePalette.CAT_6A_10G.paletteId());
        this.paletteId = CablePalette.byPaletteId(loaded) != null ? loaded : CablePalette.CAT_6A_10G.paletteId();
        this.disconnectedSidesMask = input.getByteOr(TAG_DISCONNECTED_MASK, (byte) 0) & 0x3F;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putShort(TAG_PALETTE_ID, this.paletteId);
        tag.putByte(TAG_DISCONNECTED_MASK, (byte) (this.disconnectedSidesMask & 0x3F));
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
        if (this.level != null && this.level.isClientSide()) {
            requestModelDataUpdate();
            BlockState state = getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    private final class CableEnergyHandler implements EnergyHandler {
        private static final long PASS_THROUGH_CAPACITY = 1_000_000_000L;

        @Override
        public long getAmountAsLong() {
            return 0L;
        }

        @Override
        public long getCapacityAsLong() {
            return PASS_THROUGH_CAPACITY;
        }

        @Override
        public int insert(int amount, TransactionContext transaction) {
            TransferPreconditions.checkNonNegative(amount);
            if (amount == 0 || StandaloneCableBlockEntity.this.level == null) {
                return 0;
            }
            ExternalEnergySink callback = energySinkCallback;
            if (callback == null) {
                return 0;
            }
            // Route FE into the compiled power circuit immediately (pass-through wire).
            return callback.receiveExternalFe(
                    StandaloneCableBlockEntity.this.level,
                    StandaloneCableBlockEntity.this.worldPosition,
                    amount,
                    false
            );
        }

        @Override
        public int extract(int amount, TransactionContext transaction) {
            TransferPreconditions.checkNonNegative(amount);
            return 0;
        }
    }
}

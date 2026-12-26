package de.mts.beyondstorage.neoforge.cabling;

import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.core.cabling.StrandDomain;
import de.mts.beyondstorage.core.cabling.TrayStrand;
import de.mts.beyondstorage.core.rack.column.RackColumnId;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Tickless 8-lane (2x4) structured cable tray BlockEntity.
 *
 * <p>Uses <strong>zero server ticks</strong> (no {@code getTicker}), compact string-free sync tags
 * ({@code int[4]} packed {@code short[8]} palette IDs + {@code int[16]} packed 64-byte topology),
 * and a versioned {@link #getClientRenderCache()} slot invalidated on every mutation or sync packet.
 */
public class CableTrayBlockEntity extends BlockEntity {
    public static final String TAG_PALETTE_IDS = "palette_ids";
    public static final String TAG_TOPOLOGY = "topology";
    public static final String TAG_THEME = "theme";
    public static final String TAG_DISCONNECTED_MASK = "disconnected_mask";

    private static final String MOD_NAMESPACE = "beyondstorage";

    private static volatile @Nullable Supplier<? extends BlockEntityType<CableTrayBlockEntity>> typeSupplier;
    private static volatile @Nullable BiConsumer<Level, BlockPos> onTopologyChangedListener;
    private static volatile @Nullable Function<Short, @Nullable Item> cableItemResolver;

    private final CableBundleNode bundleNode = new CableBundleNode();
    private TrayVisualTheme theme = TrayVisualTheme.INDUSTRIAL_GALVANIZED;
    private int disconnectedSidesMask;

    // Client-side pre-baked mesh cache consumed by CableTrayBlockEntityRenderer.
    private @Nullable Object clientRenderCache;
    private long renderCacheVersion;

    public CableTrayBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        if (state.hasProperty(CableTrayBlock.THEME)) {
            this.theme = state.getValue(CableTrayBlock.THEME);
        }
    }

    public CableTrayBlockEntity(BlockPos pos, BlockState state) {
        this(requireRegisteredType(), pos, state);
    }

    public static void setTypeSupplier(@Nullable Supplier<? extends BlockEntityType<CableTrayBlockEntity>> supplier) {
        typeSupplier = supplier;
    }

    public static @Nullable BlockEntityType<CableTrayBlockEntity> getRegisteredType() {
        Supplier<? extends BlockEntityType<CableTrayBlockEntity>> supplier = typeSupplier;
        return supplier != null ? supplier.get() : null;
    }

    private static BlockEntityType<CableTrayBlockEntity> requireRegisteredType() {
        BlockEntityType<CableTrayBlockEntity> type = getRegisteredType();
        if (type == null) {
            throw new IllegalStateException("CableTrayBlockEntity type supplier has not been registered yet");
        }
        return type;
    }

    public static void setOnTopologyChangedListener(@Nullable BiConsumer<Level, BlockPos> listener) {
        onTopologyChangedListener = listener;
    }

    public static void setCableItemResolver(@Nullable Function<Short, @Nullable Item> resolver) {
        cableItemResolver = resolver;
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

    public static @Nullable Item resolveCableItem(short paletteId) {
        if (paletteId == CablePalette.EMPTY_PALETTE_ID) {
            return null;
        }
        Function<Short, @Nullable Item> resolver = cableItemResolver;
        if (resolver != null) {
            Item item = resolver.apply(paletteId);
            if (item != null) {
                return item;
            }
        }
        String path = CableTypeRegistry.getItemPath(paletteId);
        if (path == null) {
            return null;
        }
        Identifier id = Identifier.fromNamespaceAndPath(MOD_NAMESPACE, path);
        return BuiltInRegistries.ITEM.containsKey(id) ? BuiltInRegistries.ITEM.getValue(id) : null;
    }

    public static ItemStack createCableStack(short paletteId, int count) {
        if (count <= 0) {
            return ItemStack.EMPTY;
        }
        Item item = resolveCableItem(paletteId);
        return item != null ? new ItemStack(item, count) : ItemStack.EMPTY;
    }

    // --- Core state & client cache accessors ---

    public CableBundleNode getBundleNode() {
        return this.bundleNode;
    }

    public CableBundleNode getBundle() {
        return this.bundleNode;
    }

    public TrayStrand getStrand(int slot) {
        return this.bundleNode.getStrand(slot);
    }

    public TrayMountPosition getMountPosition() {
        BlockState state = getBlockState();
        if (state.hasProperty(CableTrayBlock.MOUNT_POSITION)) {
            return state.getValue(CableTrayBlock.MOUNT_POSITION);
        }
        return TrayMountPosition.FLOOR;
    }

    public TrayVisualTheme getTheme() {
        BlockState state = getBlockState();
        if (state.hasProperty(CableTrayBlock.THEME)) {
            return state.getValue(CableTrayBlock.THEME);
        }
        return this.theme;
    }

    public void setTheme(TrayVisualTheme theme) {
        TrayVisualTheme next = theme != null ? theme : TrayVisualTheme.INDUSTRIAL_GALVANIZED;
        if (this.theme == next) {
            return;
        }
        this.theme = next;
        invalidateRenderCache();
        setChanged();
        if (this.level != null && !this.level.isClientSide()) {
            BlockState state = getBlockState();
            if (state.hasProperty(CableTrayBlock.THEME) && state.getValue(CableTrayBlock.THEME) != next) {
                this.level.setBlock(this.worldPosition, state.setValue(CableTrayBlock.THEME, next), Block.UPDATE_ALL);
            }
            syncToClients();
        }
    }

    public @Nullable Object getClientRenderCache() {
        return this.clientRenderCache;
    }

    public void setClientRenderCache(@Nullable Object cache) {
        this.clientRenderCache = cache;
    }

    public void setClientRenderCache(@Nullable Object cache, long expectedVersion) {
        if (expectedVersion == this.renderCacheVersion) {
            this.clientRenderCache = cache;
        }
    }

    public long getRenderCacheVersion() {
        return this.renderCacheVersion;
    }

    public void invalidateRenderCache() {
        this.clientRenderCache = null;
        this.renderCacheVersion++;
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
            onStrandsMutated();
        }
    }

    public int countOccupiedStrands() {
        return this.bundleNode.occupiedCount();
    }

    public int countEmiHazards() {
        return TrayPullPathfinder.countEmiHazards(this.bundleNode);
    }

    // --- External exits & strand manipulation ---

    public int findExternalExitSlot(StrandDomain domain, Direction side) {
        int dir = side.get3DDataValue();
        for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
            TrayStrand strand = this.bundleNode.getStrand(slot);
            if (!strand.isEmpty() && strand.getDomain() == domain && strand.isExternalExit(dir)) {
                return slot;
            }
        }
        return -1;
    }

    public int countExternalExitsOnFace(Direction side) {
        return TrayPullPathfinder.countExternalExitsOnFace(this.bundleNode, side.get3DDataValue());
    }

    public boolean hasAnyExternalExitOnFace(Direction side) {
        return countExternalExitsOnFace(side) > 0;
    }

    public int findBindableStrandForExternalCable(StrandDomain domain, Direction side) {
        if (isSideDisconnected(side)) {
            return -1;
        }
        int maxExits = resolveMaxExternalExits(this.level, this.worldPosition.relative(side), side.getOpposite(), domain);
        return TrayPullPathfinder.findBindableStrandForExternalCable(
                this.bundleNode,
                side.get3DDataValue(),
                domain,
                maxExits
        );
    }

    /**
     * Places a single strand of {@code paletteId} into the first free lane. If {@code preferredFace}
     * points toward an external endpoint that accepts an additional exit, binds that exit cleanly.
     *
     * @return slot index ({@code 0..7}), or {@code -1} if full or invalid palette ID
     */
    public int placeSingleStrand(short paletteId, @Nullable Direction preferredFace) {
        CableSpec spec = CablePalette.byPaletteId(paletteId);
        if (spec == null) {
            return -1;
        }
        int slot = this.bundleNode.findFirstFreeSlot();
        if (slot < 0) {
            return -1;
        }
        this.bundleNode.placeStrand(slot, spec);
        if (this.level != null && preferredFace != null && !isSideDisconnected(preferredFace)) {
            BlockPos nbPos = this.worldPosition.relative(preferredFace);
            if (this.level.isLoaded(nbPos)
                    && !(this.level.getBlockEntity(nbPos) instanceof CableTrayBlockEntity)
                    && !this.level.getBlockState(nbPos).isAir()) {
                int maxExits = resolveMaxExternalExits(
                        this.level,
                        nbPos,
                        preferredFace.getOpposite(),
                        spec.domain()
                );
                TrayPullPathfinder.bindStrandToExternalExit(
                        this.bundleNode,
                        slot,
                        preferredFace.get3DDataValue(),
                        maxExits
                );
            }
        }
        onStrandsMutated();
        return slot;
    }

    /**
     * Removes and unlinks the last occupied strand (highest slot index) and returns its item stack.
     */
    public ItemStack removeLastStrandWithItem() {
        for (int slot = CableBundleNode.MAX_SLOTS - 1; slot >= 0; slot--) {
            if (!this.bundleNode.getStrand(slot).isEmpty()) {
                TrayPullPathfinder.UnlinkResult result = unlinkStrandFromAllNeighbors(slot);
                if (result.totalRemoved() > 0) {
                    return createCableStack(result.removedPaletteIds()[0], 1);
                }
            }
        }
        return ItemStack.EMPTY;
    }

    public TrayPullPathfinder.UnlinkResult unlinkStrandFromAllNeighbors(int slot) {
        if (this.level == null) {
            TrayStrand strand = this.bundleNode.getStrand(slot);
            if (strand.isEmpty()) {
                return TrayPullPathfinder.UnlinkResult.EMPTY;
            }
            short pid = strand.getCablePaletteId();
            strand.clear();
            invalidateRenderCache();
            return new TrayPullPathfinder.UnlinkResult(new short[]{pid}, 1);
        }
        LevelTrayGridAccess grid = new LevelTrayGridAccess(this.level);
        return TrayPullPathfinder.unlinkStrandFromAllNeighbors(packPos(this.worldPosition), slot, grid);
    }

    public TrayPullPathfinder.UnlinkResult unlinkAllStrands() {
        if (this.level == null) {
            short[] removed = new short[CableBundleNode.MAX_SLOTS];
            int count = 0;
            for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
                TrayStrand strand = this.bundleNode.getStrand(slot);
                if (!strand.isEmpty()) {
                    removed[count++] = strand.getCablePaletteId();
                    strand.clear();
                }
            }
            if (count == 0) {
                return TrayPullPathfinder.UnlinkResult.EMPTY;
            }
            invalidateRenderCache();
            short[] trimmed = new short[count];
            System.arraycopy(removed, 0, trimmed, 0, count);
            return new TrayPullPathfinder.UnlinkResult(trimmed, count);
        }
        LevelTrayGridAccess grid = new LevelTrayGridAccess(this.level);
        return TrayPullPathfinder.unlinkAllStrands(packPos(this.worldPosition), grid);
    }

    public void dropAllInstalledStrands(ServerLevel serverLevel) {
        TrayPullPathfinder.UnlinkResult result = unlinkAllStrands();
        for (int i = 0; i < result.totalRemoved(); i++) {
            ItemStack drop = createCableStack(result.removedPaletteIds()[i], 1);
            if (!drop.isEmpty()) {
                Containers.dropItemStack(
                        serverLevel,
                        this.worldPosition.getX() + 0.5,
                        this.worldPosition.getY() + 0.5,
                        this.worldPosition.getZ() + 0.5,
                        drop
                );
            }
        }
    }

    // --- Level-wrapped static pathfinding & LAG loop-guard helpers ---

    public static long[] findShortestTrayPullPath(Level level, BlockPos startPos, BlockPos endPos) {
        return findShortestTrayPullPath(level, startPos, endPos, TrayPullPathfinder.DEFAULT_MAX_BFS_NODES);
    }

    public static long[] findShortestTrayPullPath(Level level, BlockPos startPos, BlockPos endPos, int maxNodes) {
        LevelTrayGridAccess grid = new LevelTrayGridAccess(level);
        return TrayPullPathfinder.findShortestTrayPullPath(packPos(startPos), packPos(endPos), grid, maxNodes);
    }

    public static TrayPullPathfinder.PullResult commitPulledStrandPath(
            Level level,
            long[] path,
            short paletteId,
            int requestedCount,
            @Nullable Direction startExternalDir,
            @Nullable Direction endExternalDir
    ) {
        LevelTrayGridAccess grid = new LevelTrayGridAccess(level);
        int startDir = startExternalDir != null ? startExternalDir.get3DDataValue() : -1;
        int endDir = endExternalDir != null ? endExternalDir.get3DDataValue() : -1;
        return TrayPullPathfinder.commitPulledStrandPath(path, paletteId, requestedCount, startDir, endDir, grid);
    }

    public static boolean areTwoNodesAlreadyConnected(Level level, BlockPos nodeA, BlockPos nodeB) {
        return TrayPullPathfinder.areTwoNodesAlreadyConnected(
                packPos(nodeA),
                packPos(nodeB),
                new LevelTrayGridAccess(level)
        );
    }

    public static boolean canAddParallelLink(Level level, BlockPos nodeA, BlockPos nodeB) {
        return TrayPullPathfinder.canAddParallelLink(
                packPos(nodeA),
                packPos(nodeB),
                new LevelTrayGridAccess(level)
        );
    }

    public static long packPos(BlockPos pos) {
        return RackColumnId.packBlockPos(pos.getX(), pos.getY(), pos.getZ());
    }

    public static BlockPos unpackPos(long packedPos) {
        return new BlockPos(
                RackColumnId.unpackX(packedPos),
                RackColumnId.unpackY(packedPos),
                RackColumnId.unpackZ(packedPos)
        );
    }

    private static int resolveMaxExternalExits(
            @Nullable Level level,
            BlockPos endpointPos,
            Direction faceFromEndpoint,
            StrandDomain domain
    ) {
        if (level == null || !level.isLoaded(endpointPos)) {
            return 1;
        }
        BlockState state = level.getBlockState(endpointPos);
        if (state.getBlock() instanceof IHighDensityCableEndpoint endpoint) {
            return Math.clamp(
                    endpoint.getMaxExitsOnFace(state, faceFromEndpoint, domain),
                    1,
                    CableBundleNode.MAX_SLOTS
            );
        }
        return 1;
    }

    private static final class LevelTrayGridAccess implements TrayPullPathfinder.TrayGridAccess {
        private final Level level;
        private final BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();

        LevelTrayGridAccess(Level level) {
            this.level = level;
        }

        private BlockPos.MutableBlockPos at(long packedPos) {
            return this.scratch.set(
                    RackColumnId.unpackX(packedPos),
                    RackColumnId.unpackY(packedPos),
                    RackColumnId.unpackZ(packedPos)
            );
        }

        @Override
        public boolean isLoaded(long packedPos) {
            return this.level.isLoaded(at(packedPos));
        }

        @Override
        public @Nullable CableBundleNode getBundleAt(long packedPos) {
            BlockPos.MutableBlockPos pos = at(packedPos);
            if (!this.level.isLoaded(pos)) {
                return null;
            }
            return this.level.getBlockEntity(pos) instanceof CableTrayBlockEntity tray ? tray.getBundleNode() : null;
        }

        @Override
        public boolean isSideDisconnected(long packedPos, int dir) {
            BlockPos.MutableBlockPos pos = at(packedPos);
            if (!this.level.isLoaded(pos)) {
                return true;
            }
            if (this.level.getBlockEntity(pos) instanceof CableTrayBlockEntity tray) {
                return tray.isSideDisconnected(Direction.from3DDataValue(dir));
            }
            return false;
        }

        @Override
        public int getMaxExternalExits(long endpointPos, int faceFromEndpoint, StrandDomain domain) {
            return resolveMaxExternalExits(
                    this.level,
                    unpackPos(endpointPos),
                    Direction.from3DDataValue(faceFromEndpoint),
                    domain
            );
        }

        @Override
        public void onTrayMutated(long packedPos) {
            BlockPos pos = unpackPos(packedPos);
            if (this.level.isLoaded(pos) && this.level.getBlockEntity(pos) instanceof CableTrayBlockEntity tray) {
                tray.onStrandsMutated();
            }
        }
    }

    // --- Mutation, removal, persistence, and compact string-free sync ---

    public void onStrandsMutated() {
        invalidateRenderCache();
        setChanged();
        if (this.level != null && !this.level.isClientSide()) {
            BlockState state = getBlockState();
            if (state.getBlock() instanceof CableTrayBlock trayBlock) {
                BlockState updated = trayBlock.computeConnections(state, this.level, this.worldPosition);
                if (updated != state) {
                    this.level.setBlock(this.worldPosition, updated, Block.UPDATE_ALL);
                }
            }
            syncToClients();
            notifyTopologyChanged(this.level, this.worldPosition);
        }
    }

    private void syncToClients() {
        if (this.level != null && !this.level.isClientSide()) {
            BlockState state = getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level instanceof ServerLevel serverLevel) {
            dropAllInstalledStrands(serverLevel);
            notifyTopologyChanged(serverLevel, pos);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        writeCompactState(output);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        readCompactState(input);
        invalidateRenderCache();
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        short[] paletteIds = this.bundleNode.encodePaletteIds();
        byte[] topologyBytes = this.bundleNode.encodeTopologyBytes();
        tag.putIntArray(TAG_PALETTE_IDS, CableTypeRegistry.packPaletteIds(paletteIds));
        tag.putIntArray(TAG_TOPOLOGY, CableTypeRegistry.packTopologyBytes(topologyBytes));
        tag.putByte(TAG_THEME, (byte) getTheme().ordinal());
        tag.putByte(TAG_DISCONNECTED_MASK, (byte) (this.disconnectedSidesMask & 0x3F));
        return tag;
    }

    @Override
    public void handleUpdateTag(ValueInput input) {
        readCompactState(input);
        invalidateRenderCache();
        onClientSyncReceived();
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ValueInput valueInput) {
        readCompactState(valueInput);
        invalidateRenderCache();
        onClientSyncReceived();
    }

    private void writeCompactState(ValueOutput output) {
        short[] paletteIds = this.bundleNode.encodePaletteIds();
        byte[] topologyBytes = this.bundleNode.encodeTopologyBytes();
        output.putIntArray(TAG_PALETTE_IDS, CableTypeRegistry.packPaletteIds(paletteIds));
        output.putIntArray(TAG_TOPOLOGY, CableTypeRegistry.packTopologyBytes(topologyBytes));
        output.putByte(TAG_THEME, (byte) getTheme().ordinal());
        output.putByte(TAG_DISCONNECTED_MASK, (byte) (this.disconnectedSidesMask & 0x3F));
    }

    private void readCompactState(ValueInput input) {
        this.theme = TrayVisualTheme.byOrdinal(input.getByteOr(TAG_THEME, (byte) TrayVisualTheme.INDUSTRIAL_GALVANIZED.ordinal()));
        this.disconnectedSidesMask = input.getByteOr(TAG_DISCONNECTED_MASK, (byte) 0) & 0x3F;
        int[] packedPalettes = input.getIntArray(TAG_PALETTE_IDS).orElse(null);
        int[] packedTopology = input.getIntArray(TAG_TOPOLOGY).orElse(null);
        if (packedPalettes == null || packedTopology == null) {
            this.bundleNode.clearAll();
            return;
        }
        short[] paletteIds = CableTypeRegistry.unpackPaletteIds(packedPalettes);
        byte[] topologyBytes = CableTypeRegistry.unpackTopologyBytes(packedTopology);
        for (int i = 0; i < CableBundleNode.MAX_SLOTS; i++) {
            short pid = paletteIds[i];
            if (pid != CablePalette.EMPTY_PALETTE_ID && CablePalette.byPaletteId(pid) == null) {
                paletteIds[i] = CablePalette.EMPTY_PALETTE_ID;
            }
        }
        this.bundleNode.applyCompactSync(paletteIds, topologyBytes);
    }

    private void onClientSyncReceived() {
        if (this.level != null && this.level.isClientSide()) {
            requestModelDataUpdate();
            BlockState state = getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }
}

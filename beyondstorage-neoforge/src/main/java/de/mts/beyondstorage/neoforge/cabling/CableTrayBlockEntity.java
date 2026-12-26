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

    public boolean hasExternalExitOfCategory(Direction side, boolean power) {
        int dir = side.get3DDataValue();
        for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
            TrayStrand strand = this.bundleNode.getStrand(slot);
            if (!strand.isEmpty() && strand.isExternalExit(dir) && strand.getDomain().isPower() == power) {
                return true;
            }
        }
        return false;
    }

    public boolean hasPowerExternalExitOnFace(@Nullable Direction side) {
        return side != null && !isSideDisconnected(side) && hasExternalExitOfCategory(side, true);
    }

    /**
     * Automatically matches or binds a tray strand exiting on {@code faceTowardsCable} for an
     * adjacent {@link StandaloneCableBlockEntity} of matching domain category (power vs data).
     */
    public boolean autoBindOrMatchExternalCable(Direction faceTowardsCable, short paletteId) {
        if (isSideDisconnected(faceTowardsCable)) {
            return false;
        }
        CableSpec spec = CablePalette.byPaletteId(paletteId);
        if (spec == null) {
            return false;
        }
        boolean wantPower = spec.domain().isPower();
        if (hasExternalExitOfCategory(faceTowardsCable, wantPower)) {
            return true;
        }
        int dir = faceTowardsCable.get3DDataValue();
        int maxExits = resolveMaxExternalExits(
                this.level,
                this.worldPosition.relative(faceTowardsCable),
                faceTowardsCable.getOpposite(),
                spec.domain()
        );
        // Prefer exact paletteId match, then same category (power/data) that is not already exiting here.
        int bestSlot = -1;
        for (int pass = 0; pass < 2 && bestSlot < 0; pass++) {
            for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
                TrayStrand strand = this.bundleNode.getStrand(slot);
                if (strand.isEmpty() || strand.isLinked(dir)) {
                    continue;
                }
                if (strand.getDomain().isPower() != wantPower) {
                    continue;
                }
                if (pass == 0 && strand.getCablePaletteId() != paletteId) {
                    continue;
                }
                int currentExits = TrayPullPathfinder.countExternalExitsOnFace(this.bundleNode, dir);
                if (currentExits < maxExits) {
                    bestSlot = slot;
                    break;
                }
            }
        }
        if (bestSlot < 0) {
            return false;
        }
        int hint = TrayPullPathfinder.bindStrandToExternalExit(this.bundleNode, bestSlot, dir, maxExits);
        if (hint >= 0) {
            onStrandsMutated();
            return true;
        }
        return false;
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

    private net.neoforged.neoforge.transfer.energy.@Nullable EnergyHandler @Nullable [] faceEnergyHandlers;

    /**
     * Exposes a pre-allocated face-bound {@link net.neoforged.neoforge.transfer.energy.EnergyHandler}
     * strictly on faces carrying at least one {@code POWER_*} strand external exit.
     */
    public net.neoforged.neoforge.transfer.energy.@Nullable EnergyHandler getEnergyHandler(@Nullable Direction side) {
        if (!hasPowerExternalExitOnFace(side)) {
            return null;
        }
        net.neoforged.neoforge.transfer.energy.EnergyHandler[] handlers = this.faceEnergyHandlers;
        if (handlers == null) {
            handlers = new net.neoforged.neoforge.transfer.energy.EnergyHandler[6];
            for (int i = 0; i < 6; i++) {
                final int faceIdx = i;
                handlers[i] = new net.neoforged.neoforge.transfer.energy.EnergyHandler() {
                    @Override
                    public long getAmountAsLong() {
                        return 0L;
                    }

                    @Override
                    public long getCapacityAsLong() {
                        return 1_000_000_000L;
                    }

                    @Override
                    public int insert(int amount, net.neoforged.neoforge.transfer.transaction.TransactionContext tx) {
                        net.neoforged.neoforge.transfer.TransferPreconditions.checkNonNegative(amount);
                        if (amount == 0 || CableTrayBlockEntity.this.level == null) {
                            return 0;
                        }
                        if (!hasPowerExternalExitOnFace(Direction.from3DDataValue(faceIdx))) {
                            return 0;
                        }
                        StandaloneCableBlockEntity.ExternalEnergySink sink = trayEnergySinkCallback;
                        return sink != null
                                ? sink.receiveExternalFe(CableTrayBlockEntity.this.level, CableTrayBlockEntity.this.worldPosition, amount, false)
                                : 0;
                    }

                    @Override
                    public int extract(int amount, net.neoforged.neoforge.transfer.transaction.TransactionContext tx) {
                        net.neoforged.neoforge.transfer.TransferPreconditions.checkNonNegative(amount);
                        return 0;
                    }
                };
            }
            this.faceEnergyHandlers = handlers;
        }
        return handlers[side.get3DDataValue()];
    }

    private static volatile StandaloneCableBlockEntity.@Nullable ExternalEnergySink trayEnergySinkCallback;

    public static void setExternalEnergySink(StandaloneCableBlockEntity.@Nullable ExternalEnergySink callback) {
        trayEnergySinkCallback = callback;
    }

    private static final Direction[] AUTO_DOCK_ORDER = {
            Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.UP
    };

    public boolean isValidExternalTarget(BlockPos nbPos, Direction dirFromTray, StrandDomain domain) {
        if (this.level == null || !this.level.isLoaded(nbPos) || isSideDisconnected(dirFromTray)) {
            return false;
        }
        BlockState nbState = this.level.getBlockState(nbPos);
        if (nbState.isAir()) {
            return false;
        }
        BlockEntity nbBe = this.level.getBlockEntity(nbPos);
        if (nbBe instanceof CableTrayBlockEntity) {
            return false;
        }
        if (nbBe instanceof StandaloneCableBlockEntity sc) {
            return !sc.isSideDisconnected(dirFromTray.getOpposite()) && sc.isPowerCable() == domain.isPower();
        }
        if (domain.isPower()) {
            return nbState.getBlock() instanceof de.mts.beyondstorage.neoforge.block.ServerRackBlock
                    || nbState.getBlock() instanceof de.mts.beyondstorage.neoforge.block.ActiveCoolingTowerBlock
                    || this.level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.Energy.BLOCK,
                            nbPos, dirFromTray.getOpposite()) != null;
        }
        if (nbState.getBlock() instanceof de.mts.beyondstorage.neoforge.block.ServerRackBlock) {
            Direction rackFacing = nbState.getValue(de.mts.beyondstorage.neoforge.block.ServerRackBlock.FACING);
            if (dirFromTray.getOpposite() == rackFacing.getOpposite()) {
                BlockPos behind = nbPos.relative(rackFacing.getOpposite());
                if (this.level.getBlockState(behind).getBlock() instanceof de.mts.beyondstorage.neoforge.block.CoolingTowerBlock) {
                    return false;
                }
            }
            return true;
        }
        if (nbState.is(de.mts.beyondstorage.neoforge.registry.ModTags.Blocks.NETWORK_NODES)) {
            if (nbBe instanceof de.mts.beyondstorage.neoforge.blockentity.NetworkCableBlockEntity netCable
                    && netCable.hasAttachment(dirFromTray.getOpposite())) {
                return false;
            }
            return true;
        }
        return false;
    }

    /**
     * Resolves a valid external docking face for {@code paletteId}, preferring {@code preferredFace}
     * if it points at a valid target and otherwise falling back to an adjacent dockable target
     * (never binding phantom exits into air).
     */
    public @Nullable Direction resolveEffectiveExternalFace(@Nullable Direction preferredFace, short paletteId) {
        CableSpec spec = CablePalette.byPaletteId(paletteId);
        if (spec == null || this.level == null) {
            return null;
        }
        StrandDomain domain = spec.domain();
        if (preferredFace != null) {
            BlockPos nbPos = this.worldPosition.relative(preferredFace);
            if (isValidExternalTarget(nbPos, preferredFace, domain)) {
                int maxExits = resolveMaxExternalExits(this.level, nbPos, preferredFace.getOpposite(), domain);
                if (countExternalExitsOnFace(preferredFace) < maxExits) {
                    return preferredFace;
                }
            }
        }
        for (Direction dir : AUTO_DOCK_ORDER) {
            if (dir == preferredFace) {
                continue;
            }
            BlockPos nbPos = this.worldPosition.relative(dir);
            if (!isValidExternalTarget(nbPos, dir, domain)) {
                continue;
            }
            int maxExits = resolveMaxExternalExits(this.level, nbPos, dir.getOpposite(), domain);
            if (countExternalExitsOnFace(dir) < maxExits) {
                return dir;
            }
        }
        return null;
    }

    /**
     * Checks waiting single-link strands and binds a second external exit if a matching target
     * block (rack, cooling tower, FE block, or standalone cable) was placed adjacent to this tray.
     */
    public void tryAutoDockAdjacentEndpoints() {
        if (this.level == null || this.level.isClientSide()) {
            return;
        }
        boolean mutated = false;
        for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
            TrayStrand strand = this.bundleNode.getStrand(slot);
            if (strand.isEmpty() || strand.linkCount() >= 2) {
                continue;
            }
            StrandDomain domain = strand.getDomain();
            for (Direction dir : AUTO_DOCK_ORDER) {
                int di = dir.get3DDataValue();
                if (strand.isLinked(di) || isSideDisconnected(dir)) {
                    continue;
                }
                BlockPos nbPos = this.worldPosition.relative(dir);
                if (!isValidExternalTarget(nbPos, dir, domain)) {
                    continue;
                }
                int maxExits = resolveMaxExternalExits(this.level, nbPos, dir.getOpposite(), domain);
                int hint = TrayPullPathfinder.bindStrandToExternalExit(this.bundleNode, slot, di, maxExits);
                if (hint >= 0) {
                    mutated = true;
                    break;
                }
            }
        }
        if (mutated) {
            onStrandsMutated();
        }
    }

    /**
     * Places a single strand of {@code paletteId} into the first free lane. Automatically links
     * up to two endpoints (neighbor tray strands of the same {@code paletteId} or valid external
     * targets) without ever binding phantom exits into air.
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
        TrayStrand strand = this.bundleNode.getStrand(slot);
        int linkedCount = 0;

        if (this.level != null) {
            // 1. Prefer linking to an adjacent tray carrying an open matching-palette strand.
            for (Direction dir : AUTO_DOCK_ORDER) {
                if (linkedCount >= 2 || isSideDisconnected(dir)) {
                    continue;
                }
                BlockPos nbPos = this.worldPosition.relative(dir);
                if (!this.level.isLoaded(nbPos)) {
                    continue;
                }
                if (this.level.getBlockEntity(nbPos) instanceof CableTrayBlockEntity nbTray
                        && !nbTray.isSideDisconnected(dir.getOpposite())) {
                    int backDir = dir.getOpposite().get3DDataValue();
                    for (int nbSlot = 0; nbSlot < CableBundleNode.MAX_SLOTS; nbSlot++) {
                        TrayStrand nbStrand = nbTray.getStrand(nbSlot);
                        if (!nbStrand.isEmpty()
                                && nbStrand.getCablePaletteId() == paletteId
                                && !nbStrand.isLinked(backDir)
                                && nbStrand.linkCount() < 2) {
                            strand.setLink(dir.get3DDataValue(), (byte) nbSlot);
                            nbStrand.setLink(backDir, (byte) slot);
                            nbTray.onStrandsMutated();
                            linkedCount++;
                            break;
                        }
                    }
                }
            }

            // 2. Bind primary resolved external target face if still needing links.
            if (linkedCount < 2) {
                Direction primary = resolveEffectiveExternalFace(preferredFace, paletteId);
                if (primary != null && !strand.isLinked(primary.get3DDataValue())) {
                    BlockPos nbPos = this.worldPosition.relative(primary);
                    int maxExits = resolveMaxExternalExits(this.level, nbPos, primary.getOpposite(), spec.domain());
                    if (TrayPullPathfinder.bindStrandToExternalExit(
                            this.bundleNode, slot, primary.get3DDataValue(), maxExits) >= 0) {
                        linkedCount++;
                    }
                }
            }

            // 3. Bind a second valid external target (e.g. 1-block tray directly between two racks).
            if (linkedCount < 2) {
                for (Direction dir : AUTO_DOCK_ORDER) {
                    if (linkedCount >= 2) {
                        break;
                    }
                    int di = dir.get3DDataValue();
                    if (strand.isLinked(di) || isSideDisconnected(dir)) {
                        continue;
                    }
                    BlockPos nbPos = this.worldPosition.relative(dir);
                    if (!isValidExternalTarget(nbPos, dir, spec.domain())) {
                        continue;
                    }
                    int maxExits = resolveMaxExternalExits(this.level, nbPos, dir.getOpposite(), spec.domain());
                    if (TrayPullPathfinder.bindStrandToExternalExit(this.bundleNode, slot, di, maxExits) >= 0) {
                        linkedCount++;
                    }
                }
            }
        }

        onStrandsMutated();
        refreshAdjacentStandaloneCables(this.level, this.worldPosition);
        return slot;
    }

    private static void refreshAdjacentStandaloneCables(@Nullable Level level, BlockPos pos) {
        if (level == null || level.isClientSide()) {
            return;
        }
        for (Direction dir : Direction.values()) {
            BlockPos nbPos = pos.relative(dir);
            if (level.isLoaded(nbPos)) {
                BlockState nbState = level.getBlockState(nbPos);
                if (nbState.getBlock() instanceof StandaloneCableBlock scb) {
                    scb.refreshConnectionsAndDockTrays(level, nbPos);
                }
            }
        }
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
        Direction resolvedStart = startExternalDir;
        Direction resolvedEnd = endExternalDir;
        if (path != null && path.length > 0) {
            BlockPos startPos = unpackPos(path[0]);
            if (level.isLoaded(startPos) && level.getBlockEntity(startPos) instanceof CableTrayBlockEntity startTray) {
                resolvedStart = startTray.resolveEffectiveExternalFace(startExternalDir, paletteId);
            }
            BlockPos endPos = unpackPos(path[path.length - 1]);
            if (level.isLoaded(endPos) && level.getBlockEntity(endPos) instanceof CableTrayBlockEntity endTray) {
                resolvedEnd = endTray.resolveEffectiveExternalFace(endExternalDir, paletteId);
            }
        }
        LevelTrayGridAccess grid = new LevelTrayGridAccess(level);
        int startDir = resolvedStart != null ? resolvedStart.get3DDataValue() : -1;
        int endDir = resolvedEnd != null ? resolvedEnd.get3DDataValue() : -1;
        TrayPullPathfinder.PullResult result =
                TrayPullPathfinder.commitPulledStrandPath(path, paletteId, requestedCount, startDir, endDir, grid);
        if (result.isSuccess() && path != null && path.length > 0) {
            refreshAdjacentStandaloneCables(level, unpackPos(path[0]));
            if (path.length > 1) {
                refreshAdjacentStandaloneCables(level, unpackPos(path[path.length - 1]));
            }
        }
        return result;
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

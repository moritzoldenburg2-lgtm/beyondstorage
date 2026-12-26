package de.mts.beyondstorage.neoforge.client.renderer.tray;

import com.mojang.blaze3d.vertex.PoseStack;
import de.mts.beyondstorage.neoforge.cabling.CableTrayBlock;
import de.mts.beyondstorage.neoforge.cabling.CableTrayBlockEntity;
import de.mts.beyondstorage.neoforge.cabling.ICableTrayDockable;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Zero-allocation-per-frame {@link BlockEntityRenderer} for 8-lane structured cable trays.
 *
 * <p>Geometry is compiled ONCE into a flat-primitive {@link TrayRenderPlan} and baked into
 * {@code List<BlockStateModelPart>} cached on {@link CableTrayBlockEntity#getClientRenderCache()}.
 * Cache-hit frames perform zero {@link BlockPos} allocations, zero {@link Level#getBlockEntity}
 * lookups, and zero quad/list allocations in both {@code extractRenderState} and {@code submit}.
 */
public final class CableTrayBlockEntityRenderer
        implements BlockEntityRenderer<CableTrayBlockEntity, CableTrayRenderState> {
    public static final int VIEW_DISTANCE_BLOCKS = 64;
    private static final double MAX_DIST_SQR = VIEW_DISTANCE_BLOCKS * VIEW_DISTANCE_BLOCKS;

    private static final int[] EMPTY_TINTS = new int[0];
    private static final Direction[] DIRS = Direction.values();

    public CableTrayBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public int getViewDistance() {
        return VIEW_DISTANCE_BLOCKS;
    }

    @Override
    public boolean shouldRender(CableTrayBlockEntity be, Vec3 cameraPos) {
        BlockPos pos = be.getBlockPos();
        double dx = (pos.getX() + 0.5) - cameraPos.x;
        double dy = (pos.getY() + 0.5) - cameraPos.y;
        double dz = (pos.getZ() + 0.5) - cameraPos.z;
        return (dx * dx + dy * dy + dz * dz) <= MAX_DIST_SQR;
    }

    @Override
    public CableTrayRenderState createRenderState() {
        return new CableTrayRenderState();
    }

    @Override
    public void extractRenderState(
            CableTrayBlockEntity be,
            CableTrayRenderState state,
            float partialTick,
            Vec3 cameraPos,
            ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress
    ) {
        BlockPos pos = be.getBlockPos();
        double dx = (pos.getX() + 0.5) - cameraPos.x;
        double dy = (pos.getY() + 0.5) - cameraPos.y;
        double dz = (pos.getZ() + 0.5) - cameraPos.z;
        if ((dx * dx + dy * dy + dz * dz) > MAX_DIST_SQR) {
            state.visible = false;
            state.bakedParts = null;
            return;
        }

        BlockEntityRenderState.extractBase(be, state, breakProgress);

        Material.Baked whiteMat = de.mts.beyondstorage.neoforge.client.model.NetworkCableDynamicModel.getBakedWhiteMaterial();
        if (whiteMat == null) {
            state.visible = false;
            state.bakedParts = null;
            return;
        }

        long version = be.getRenderCacheVersion();
        BlockState blockState = be.getBlockState();
        Material.Baked trayMat = de.mts.beyondstorage.neoforge.client.model.CableMaterialAtlasHolder.getBakedTrayMaterial();
        Material.Baked[] cableMats = de.mts.beyondstorage.neoforge.client.model.CableMaterialAtlasHolder.getBakedCableMaterials();
        Object rawCache = be.getClientRenderCache();
        if (rawCache instanceof BakedTrayCache cached
                && cached.version == version
                && cached.blockState == blockState
                && cached.whiteMat == whiteMat
                && cached.trayMat == trayMat
                && cached.cableMats == cableMats) {
            state.visible = true;
            state.bakedParts = cached.parts;
            return;
        }

        BakedTrayCache rebuilt = rebuildCache(be, blockState, version, whiteMat, trayMat, cableMats);
        be.setClientRenderCache(rebuilt, version);
        state.visible = true;
        state.bakedParts = rebuilt.parts;
    }

    @Override
    public void submit(
            CableTrayRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CameraRenderState cameraState
    ) {
        List<BlockStateModelPart> parts = state.bakedParts;
        if (!state.visible || parts == null || parts.isEmpty()) {
            return;
        }
        collector.submitBlockModel(
                poseStack,
                RenderTypes.cutoutMovingBlock(),
                parts,
                EMPTY_TINTS,
                state.lightCoords,
                OverlayTexture.NO_OVERLAY,
                0
        );
    }

    /**
     * Cold-path mesh compilation invoked strictly on cache miss / sync invalidation.
     */
    private static BakedTrayCache rebuildCache(
            CableTrayBlockEntity be,
            BlockState blockState,
            long version,
            Material.Baked whiteMat,
            Material.@Nullable Baked trayMat,
            Material.@Nullable Baked @Nullable [] cableMats
    ) {
        boolean ceilingMount = be.getMountPosition().isCeiling();
        int themeOrdinal = be.getTheme().ordinal();
        boolean ceilingSupportedAbove = false;
        byte trayConnMask = 0;
        byte neighborCeilingMask = 0;
        float[] dockStubs = new float[6];

        Level level = be.getLevel();
        if (level != null) {
            BlockPos origin = be.getBlockPos();
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

            if (ceilingMount) {
                cursor.setWithOffset(origin, Direction.UP);
                if (level.isLoaded(cursor)) {
                    BlockState aboveState = level.getBlockState(cursor);
                    ceilingSupportedAbove = !aboveState.isAir()
                            && aboveState.isFaceSturdy(level, cursor, Direction.DOWN);
                }
            }

            for (Direction dir : DIRS) {
                int di = dir.get3DDataValue();
                cursor.setWithOffset(origin, dir);
                if (!level.isLoaded(cursor)) {
                    continue;
                }
                BlockState nbState = level.getBlockState(cursor);
                if (nbState.getBlock() instanceof CableTrayBlock) {
                    boolean selfBlocked = be.isSideDisconnected(dir);
                    boolean nbBlocked = level.getBlockEntity(cursor) instanceof CableTrayBlockEntity nbTray
                            && nbTray.isSideDisconnected(dir.getOpposite());
                    if (!selfBlocked && !nbBlocked) {
                        trayConnMask |= (byte) (1 << di);
                        if (nbState.hasProperty(CableTrayBlock.MOUNT_POSITION)
                                && nbState.getValue(CableTrayBlock.MOUNT_POSITION).isCeiling()) {
                            neighborCeilingMask |= (byte) (1 << di);
                        }
                    }
                } else if (nbState.getBlock() instanceof ICableTrayDockable dockable) {
                    dockStubs[di] = dockable.dockStubPx(nbState, dir);
                }
            }
        }

        TrayRenderPlanBuilder.TraySnapshotInput input = new TrayRenderPlanBuilder.TraySnapshotInput(
                be.getBundleNode(),
                ceilingMount,
                ceilingSupportedAbove,
                themeOrdinal,
                trayConnMask,
                neighborCeilingMask,
                dockStubs
        );
        TrayRenderPlan plan = TrayRenderPlanBuilder.build(input);
        List<BlockStateModelPart> bakedParts = TrayVoxelQuadBaker.bake(plan, whiteMat, trayMat, cableMats);
        return new BakedTrayCache(bakedParts, version, blockState, whiteMat, trayMat, cableMats);
    }

    private static final class BakedTrayCache {
        final List<BlockStateModelPart> parts;
        final long version;
        final BlockState blockState;
        final Material.Baked whiteMat;
        final Material.@Nullable Baked trayMat;
        final Material.@Nullable Baked @Nullable [] cableMats;

        BakedTrayCache(
                List<BlockStateModelPart> parts,
                long version,
                BlockState blockState,
                Material.Baked whiteMat,
                Material.@Nullable Baked trayMat,
                Material.@Nullable Baked @Nullable [] cableMats
        ) {
            this.parts = parts;
            this.version = version;
            this.blockState = blockState;
            this.whiteMat = whiteMat;
            this.trayMat = trayMat;
            this.cableMats = cableMats;
        }
    }
}

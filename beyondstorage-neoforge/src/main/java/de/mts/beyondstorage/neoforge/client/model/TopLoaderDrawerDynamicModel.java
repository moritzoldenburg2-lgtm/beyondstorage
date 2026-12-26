package de.mts.beyondstorage.neoforge.client.model;

import com.mojang.blaze3d.platform.Transparency;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.block.TopLoaderGeometry;
import de.mts.beyondstorage.neoforge.blockentity.TopLoaderRenderState;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelDebugName;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.DynamicBlockStateModel;
import net.neoforged.neoforge.client.model.block.CustomUnbakedBlockStateModel;
import net.neoforged.neoforge.client.model.quad.MutableQuad;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dynamic chunk-mesh {@link BlockStateModel} for the extended 4U 60-bay {@code toploader_drawer}.
 *
 * <p>Emits zero quads while {@link TopLoaderRenderState#animating()} is {@code true} so the 8-tick
 * {@code TopLoaderDrawerBlockEntityRenderer} can slide the drawer smoothly. At rest, 100% of the
 * drawer chassis, telescoping rails, stitched front faceplate, and all 60 top bays bake straight
 * into the chunk mesh with zero standing BER overhead.
 */
public final class TopLoaderDrawerDynamicModel implements DynamicBlockStateModel {
    public static final Identifier MODEL_ID = Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "toploader_drawer");
    public static final Material DRAWER_MATERIAL =
            new Material(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "block/toploader_drawer"));
    public static final Material FRONT_MODULES_MATERIAL = ServerRackDynamicModel.FRONT_MODULES_MATERIAL;
    public static final Material MODULES_MATERIAL = ServerRackDynamicModel.MODULES_MATERIAL;
    public static final Material EMISSIVE_MATERIAL = ServerRackDynamicModel.EMISSIVE_MATERIAL;

    private static final float ATLAS_W = 64.0f;
    private static final float ATLAS_H = 64.0f;
    private static final float UV_INSET = 0.05f;
    private static final int MAX_CACHE_ENTRIES = 512;

    // 16x16 cell rects in block/toploader_drawer.png (64x64).
    private static final int CELL_WALL_X0 = 0, CELL_WALL_Y0 = 0, CELL_WALL_X1 = 16, CELL_WALL_Y1 = 16;
    private static final int CELL_RAIL_X0 = 16, CELL_RAIL_Y0 = 0, CELL_RAIL_X1 = 32, CELL_RAIL_Y1 = 16;
    private static final int CELL_EMPTY_ADDR_X0 = 32, CELL_EMPTY_ADDR_Y0 = 0, CELL_EMPTY_ADDR_X1 = 48, CELL_EMPTY_ADDR_Y1 = 16;
    private static final int CELL_UNADDR_X0 = 48, CELL_UNADDR_Y0 = 0, CELL_UNADDR_X1 = 64, CELL_UNADDR_Y1 = 16;
    private static final int CELL_HDD_X0 = 0, CELL_HDD_Y0 = 16, CELL_HDD_X1 = 16, CELL_HDD_Y1 = 32;
    private static final int CELL_SATA_X0 = 16, CELL_SATA_Y0 = 16, CELL_SATA_X1 = 32, CELL_SATA_Y1 = 32;
    private static final int CELL_SAS_X0 = 32, CELL_SAS_Y0 = 16, CELL_SAS_X1 = 48, CELL_SAS_Y1 = 32;
    private static final int CELL_WHITE_X0 = 48, CELL_WHITE_Y0 = 16, CELL_WHITE_X1 = 64, CELL_WHITE_Y1 = 32;
    private static final int CELL_FRAME_X0 = 16, CELL_FRAME_Y0 = 32, CELL_FRAME_X1 = 32, CELL_FRAME_Y1 = 48;

    private static final int[] TIER_COLORS = {
            0xFF94A3B8, // T1
            0xFF22C55E, // T2
            0xFF3B82F6, // T3
            0xFFA855F7, // T4
            0xFFF59E0B, // T5
            0xFF06B6D4  // T6
    };

    private static volatile Material.@Nullable Baked lastBakedDrawerMaterial;
    private static volatile Material.@Nullable Baked lastBakedFrontModulesMaterial;
    private static volatile Material.@Nullable Baked lastBakedModulesMaterial;
    private static volatile Material.@Nullable Baked lastBakedEmissiveMaterial;

    private final Material.Baked drawerMaterial;
    private final Material.Baked frontModulesMaterial;
    private final Material.@Nullable Baked modulesMaterial;
    private final Material.@Nullable Baked emissiveMaterial;
    private final Direction facing;
    private final int baseU;
    private final Map<TopLoaderRenderState, BlockStateModelPart> partCache = new ConcurrentHashMap<>();

    public TopLoaderDrawerDynamicModel(
            Material.Baked drawerMaterial,
            Material.Baked frontModulesMaterial,
            Direction facing,
            int baseU
    ) {
        this(drawerMaterial, frontModulesMaterial, null, null, facing, baseU);
    }

    public TopLoaderDrawerDynamicModel(
            Material.Baked drawerMaterial,
            Material.Baked frontModulesMaterial,
            Material.@Nullable Baked modulesMaterial,
            Material.@Nullable Baked emissiveMaterial,
            Direction facing,
            int baseU
    ) {
        this.drawerMaterial = drawerMaterial;
        this.frontModulesMaterial = frontModulesMaterial;
        this.modulesMaterial = modulesMaterial;
        this.emissiveMaterial = emissiveMaterial;
        this.facing = facing;
        this.baseU = Math.clamp(baseU, TopLoaderGeometry.MIN_BASE_U, TopLoaderGeometry.MAX_BASE_U);
        lastBakedDrawerMaterial = drawerMaterial;
        lastBakedFrontModulesMaterial = frontModulesMaterial;
        if (modulesMaterial != null) {
            lastBakedModulesMaterial = modulesMaterial;
        }
        if (emissiveMaterial != null) {
            lastBakedEmissiveMaterial = emissiveMaterial;
        }
    }

    public static Material.@Nullable Baked getBakedDrawerMaterial() {
        return lastBakedDrawerMaterial;
    }

    public static Material.@Nullable Baked getBakedFrontModulesMaterial() {
        return lastBakedFrontModulesMaterial;
    }

    public static Material.@Nullable Baked getBakedModulesMaterial() {
        return (lastBakedModulesMaterial != null) ? lastBakedModulesMaterial : ServerRackDynamicModel.getBakedModulesMaterial();
    }

    public static Material.@Nullable Baked getBakedEmissiveMaterial() {
        return (lastBakedEmissiveMaterial != null) ? lastBakedEmissiveMaterial : ServerRackDynamicModel.getBakedEmissiveMaterial();
    }

    @Override
    public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        TopLoaderRenderState rs = resolveRenderState(level, pos);
        return new GeometryKey(this.facing, this.baseU, rs);
    }

    @Override
    public void collectParts(
            BlockAndTintGetter level,
            BlockPos pos,
            BlockState state,
            RandomSource random,
            List<BlockStateModelPart> parts
    ) {
        TopLoaderRenderState rs = resolveRenderState(level, pos);
        if (rs.animating()) {
            return;
        }
        parts.add(getOrBakePart(rs));
    }

    @Override
    public Material.Baked particleMaterial() {
        return this.drawerMaterial;
    }

    @Override
    public int materialFlags() {
        return 0;
    }

    private TopLoaderRenderState resolveRenderState(BlockAndTintGetter level, BlockPos pos) {
        TopLoaderRenderState rs = level.getModelData(pos).get(TopLoaderRenderState.PROPERTY);
        if (rs != null) {
            return rs;
        }
        return new TopLoaderRenderState(
                this.baseU,
                false,
                false,
                TopLoaderRenderState.EMPTY.frontModuleKinds(),
                0,
                TopLoaderRenderState.EMPTY.bayDriveKind(),
                TopLoaderRenderState.EMPTY.bayTier()
        );
    }

    private BlockStateModelPart getOrBakePart(TopLoaderRenderState rs) {
        BlockStateModelPart cached = this.partCache.get(rs);
        if (cached != null) {
            return cached;
        }
        QuadCollection.Builder builder = new QuadCollection.Builder();
        buildDrawerQuads(
                builder,
                this.drawerMaterial,
                this.frontModulesMaterial,
                (this.modulesMaterial != null) ? this.modulesMaterial : getBakedModulesMaterial(),
                (this.emissiveMaterial != null) ? this.emissiveMaterial : getBakedEmissiveMaterial(),
                this.facing,
                rs
        );
        BlockStateModelPart built = new SimpleModelWrapper(builder.build(), true, this.drawerMaterial);
        if (this.partCache.size() > MAX_CACHE_ENTRIES) {
            this.partCache.clear();
        }
        this.partCache.put(rs, built);
        return built;
    }

    /**
     * Emits the complete 4U 60-bay drawer geometry in block-local coordinates rotated for
     * {@code facing}. Reused by {@code TopLoaderDrawerBlockEntityRenderer} during the 8-tick slide.
     */
    public static void buildDrawerQuads(
            QuadCollection.Builder builder,
            Material.Baked drawerMaterial,
            Material.@Nullable Baked frontModulesMaterial,
            Direction facing,
            TopLoaderRenderState rs
    ) {
        buildDrawerQuads(
                builder,
                drawerMaterial,
                frontModulesMaterial,
                getBakedModulesMaterial(),
                getBakedEmissiveMaterial(),
                facing,
                rs
        );
    }

    public static void buildDrawerQuads(
            QuadCollection.Builder builder,
            Material.Baked drawerMaterial,
            Material.@Nullable Baked frontModulesMaterial,
            Material.@Nullable Baked modulesMaterial,
            Material.@Nullable Baked emissiveMaterial,
            Direction facing,
            TopLoaderRenderState rs
    ) {
        MutableQuad mq = new MutableQuad();
        int baseU = Math.clamp(rs.baseU(), TopLoaderGeometry.MIN_BASE_U, TopLoaderGeometry.MAX_BASE_U);
        float y0 = baseU / 16.0f;
        float y1 = (baseU + TopLoaderGeometry.DRAWER_HEIGHT_U) / 16.0f;

        // 1. Main drawer tray body [1, baseU, 1] -> [15, baseU + 4, 16] (side/bottom/back walls).
        float bx0 = 1.0f / 16.0f;
        float bx1 = 15.0f / 16.0f;
        float bz0 = 1.0f / 16.0f;
        float bz1 = 16.0f / 16.0f;

        // Bottom (-Y)
        addLocalQuad(builder, mq, drawerMaterial, facing,
                bx0, y0, bz1, bx0, y0, bz0, bx1, y0, bz0, bx1, y0, bz1,
                CELL_WALL_X0, CELL_WALL_Y0, CELL_WALL_X1, CELL_WALL_Y1, 0xFFFFFFFF, 0, true);
        // Back (+Z)
        addLocalQuad(builder, mq, drawerMaterial, facing,
                bx0, y1, bz1, bx0, y0, bz1, bx1, y0, bz1, bx1, y1, bz1,
                CELL_WALL_X0, CELL_WALL_Y0, CELL_WALL_X1, CELL_WALL_Y1, 0xFFFFFFFF, 0, true);
        // Left (-X)
        addLocalQuad(builder, mq, drawerMaterial, facing,
                bx0, y1, bz0, bx0, y0, bz0, bx0, y0, bz1, bx0, y1, bz1,
                CELL_WALL_X0, CELL_WALL_Y0, CELL_WALL_X1, CELL_WALL_Y1, 0xFFFFFFFF, 0, true);
        // Right (+X)
        addLocalQuad(builder, mq, drawerMaterial, facing,
                bx1, y1, bz1, bx1, y0, bz1, bx1, y0, bz0, bx1, y1, bz0,
                CELL_WALL_X0, CELL_WALL_Y0, CELL_WALL_X1, CELL_WALL_Y1, 0xFFFFFFFF, 0, true);

        // 2. Top frame rim around the [2..14, 2..12] bay grid (flush at y1, zero Z-fighting with bays).
        float gx0 = 2.0f / 16.0f;
        float gx1 = 14.0f / 16.0f;
        float gz0 = 2.0f / 16.0f;
        float gz1 = 12.0f / 16.0f;
        // Front rim
        addTopQuad(builder, mq, drawerMaterial, facing, bx0, gz0, bx1, bz0, y1,
                CELL_FRAME_X0, CELL_FRAME_Y0, CELL_FRAME_X1, CELL_FRAME_Y1, 0xFFFFFFFF, 0, true);
        // Back rim
        addTopQuad(builder, mq, drawerMaterial, facing, bx0, bz1, bx1, gz1, y1,
                CELL_FRAME_X0, CELL_FRAME_Y0, CELL_FRAME_X1, CELL_FRAME_Y1, 0xFFFFFFFF, 0, true);
        // Left rim
        addTopQuad(builder, mq, drawerMaterial, facing, bx0, gz1, gx0, gz0, y1,
                CELL_FRAME_X0, CELL_FRAME_Y0, CELL_FRAME_X1, CELL_FRAME_Y1, 0xFFFFFFFF, 0, true);
        // Right rim
        addTopQuad(builder, mq, drawerMaterial, facing, gx1, gz1, bx1, gz0, y1,
                CELL_FRAME_X0, CELL_FRAME_Y0, CELL_FRAME_X1, CELL_FRAME_Y1, 0xFFFFFFFF, 0, true);

        // 3. Stitched front faceplate at Z = 1.0/16 using rack_front_modules (powered animated vs static Col B).
        if (frontModulesMaterial != null) {
            ServerRackModuleQuadBuilder.appendFrontModuleStripQuads(
                    builder, mq, frontModulesMaterial, facing,
                    y0, TopLoaderGeometry.DRAWER_HEIGHT_U, rs.frontModuleKinds(), rs.powered(), bz0
            );
        } else {
            addLocalQuad(builder, mq, drawerMaterial, facing,
                    bx1, y1, bz0, bx1, y0, bz0, bx0, y0, bz0, bx0, y1, bz0,
                    CELL_WALL_X0, CELL_WALL_Y0, CELL_WALL_X1, CELL_WALL_Y1, 0xFFFFFFFF, 0, true);
        }

        // 3b. Attached 3D cosmetic server bezel mounted directly onto the extended drawer front face.
        if (rs.bezelKind() != de.mts.beyondstorage.neoforge.hardware.BezelCatalog.NONE && modulesMaterial != null) {
            ServerRackModuleQuadBuilder.append3dBezelQuads(
                    builder, mq, modulesMaterial, emissiveMaterial, facing,
                    y0, y1, TopLoaderGeometry.DRAWER_HEIGHT_U, rs.bezelKind(), rs.powered(), 0.0f
            );
        }

        // Front edge pull handle bar protruding slightly forward (Z = 0.55..1.0 px, or clear of bezel)
        float handleFrontZ = (rs.bezelKind() != de.mts.beyondstorage.neoforge.hardware.BezelCatalog.NONE)
                ? (0.12f / 16.0f)
                : (0.55f / 16.0f);
        float handleBackZ = (rs.bezelKind() != de.mts.beyondstorage.neoforge.hardware.BezelCatalog.NONE)
                ? (0.55f / 16.0f)
                : bz0;
        addBox6Faces(builder, mq, drawerMaterial, facing,
                5.5f / 16.0f, y0 + 0.35f / 16.0f, handleFrontZ,
                10.5f / 16.0f, y0 + 0.90f / 16.0f, handleBackZ,
                CELL_RAIL_X0, CELL_RAIL_Y0, CELL_RAIL_X1, CELL_RAIL_Y1, 0xFFFFFFFF);

        // 4. Left & right 0.5 px telescoping rails reaching back to Z = 16.
        float railY0 = y0 + (1.5f / 16.0f);
        float railY1 = y0 + (2.5f / 16.0f);
        float railZ0 = 2.0f / 16.0f;
        addBox6Faces(builder, mq, drawerMaterial, facing,
                0.5f / 16.0f, railY0, railZ0, 1.0f / 16.0f, railY1, bz1,
                CELL_RAIL_X0, CELL_RAIL_Y0, CELL_RAIL_X1, CELL_RAIL_Y1, 0xFFFFFFFF);
        addBox6Faces(builder, mq, drawerMaterial, facing,
                15.0f / 16.0f, railY0, railZ0, 15.5f / 16.0f, railY1, bz1,
                CELL_RAIL_X0, CELL_RAIL_Y0, CELL_RAIL_X1, CELL_RAIL_Y1, 0xFFFFFFFF);

        // 5. All 60 individual top bays matching TopLoaderGeometry (12 cols x 5 rows).
        boolean powered = rs.powered();
        for (int row = 0; row < TopLoaderGeometry.ROWS; row++) {
            float z0 = (2.0f + row * 2.0f) / 16.0f;
            float z1 = (4.0f + row * 2.0f) / 16.0f;
            for (int col = 0; col < TopLoaderGeometry.COLS; col++) {
                int slotIndex = row * TopLoaderGeometry.COLS + col;
                float x0 = (2.0f + col) / 16.0f;
                float x1 = (3.0f + col) / 16.0f;

                boolean addressed = rs.isBayAddressed(slotIndex);
                byte kind = rs.driveKindAt(slotIndex);
                if (!addressed) {
                    addTopQuad(builder, mq, drawerMaterial, facing, x0, z1, x1, z0, y1,
                            CELL_UNADDR_X0, CELL_UNADDR_Y0, CELL_UNADDR_X1, CELL_UNADDR_Y1, 0xFFFFFFFF, 0, true);
                    continue;
                }
                if (kind == TopLoaderRenderState.DRIVE_EMPTY) {
                    addTopQuad(builder, mq, drawerMaterial, facing, x0, z1, x1, z0, y1,
                            CELL_EMPTY_ADDR_X0, CELL_EMPTY_ADDR_Y0, CELL_EMPTY_ADDR_X1, CELL_EMPTY_ADDR_Y1, 0xFFFFFFFF, 0, true);
                    continue;
                }

                // Occupied caddy top face
                int cu0;
                int cv0;
                int cu1;
                int cv1;
                if (kind == TopLoaderRenderState.DRIVE_HDD_ITEM || kind == TopLoaderRenderState.DRIVE_HDD_FLUID) {
                    cu0 = CELL_HDD_X0; cv0 = CELL_HDD_Y0; cu1 = CELL_HDD_X1; cv1 = CELL_HDD_Y1;
                } else if (kind == TopLoaderRenderState.DRIVE_SAS_ITEM || kind == TopLoaderRenderState.DRIVE_SAS_FLUID) {
                    cu0 = CELL_SAS_X0; cv0 = CELL_SAS_Y0; cu1 = CELL_SAS_X1; cv1 = CELL_SAS_Y1;
                } else {
                    cu0 = CELL_SATA_X0; cv0 = CELL_SATA_Y0; cu1 = CELL_SATA_X1; cv1 = CELL_SATA_Y1;
                }
                addTopQuad(builder, mq, drawerMaterial, facing, x0, z1, x1, z0, y1,
                        cu0, cv0, cu1, cv1, 0xFFFFFFFF, 0, true);

                // T1-T6 tier handle accent stripe at front edge of caddy
                int tier = rs.tierAt(slotIndex);
                int handleColor = (tier >= 1 && tier <= TIER_COLORS.length) ? TIER_COLORS[tier - 1] : 0xFF94A3B8;
                addTopQuad(builder, mq, drawerMaterial, facing,
                        x0 + (0.12f / 16.0f), z0 + (0.52f / 16.0f),
                        x1 - (0.12f / 16.0f), z0 + (0.16f / 16.0f),
                        y1 + 0.002f,
                        CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1,
                        handleColor, 0, true);

                // Emissive Emerald status LED (#10B981) at rear corner of caddy
                int ledColor = powered ? UiTokens.STATUS_EMERALD : UiTokens.LED_OFF;
                addTopQuad(builder, mq, drawerMaterial, facing,
                        x0 + (0.58f / 16.0f), z1 - (0.18f / 16.0f),
                        x1 - (0.16f / 16.0f), z1 - (0.52f / 16.0f),
                        y1 + 0.003f,
                        CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1,
                        ledColor, powered ? 15 : 0, !powered);
            }
        }
    }

    private static void addTopQuad(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked material,
            Direction facing,
            float x0, float zMax, float x1, float zMin, float y,
            float u0px, float v0px, float u1px, float v1px,
            int argb,
            int emission,
            boolean shade
    ) {
        addLocalQuad(builder, mq, material, facing,
                x0, y, zMin,
                x0, y, zMax,
                x1, y, zMax,
                x1, y, zMin,
                u0px, v0px, u1px, v1px,
                argb, emission, shade);
    }

    private static void addBox6Faces(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked material,
            Direction facing,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float u0px, float v0px, float u1px, float v1px,
            int argb
    ) {
        // Front (-Z)
        addLocalQuad(builder, mq, material, facing,
                x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0,
                u0px, v0px, u1px, v1px, argb, 0, true);
        // Back (+Z)
        addLocalQuad(builder, mq, material, facing,
                x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1,
                u0px, v0px, u1px, v1px, argb, 0, true);
        // Top (+Y)
        addLocalQuad(builder, mq, material, facing,
                x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0,
                u0px, v0px, u1px, v1px, argb, 0, true);
        // Bottom (-Y)
        addLocalQuad(builder, mq, material, facing,
                x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1,
                u0px, v0px, u1px, v1px, argb, 0, true);
        // Left (-X)
        addLocalQuad(builder, mq, material, facing,
                x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1,
                u0px, v0px, u1px, v1px, argb, 0, true);
        // Right (+X)
        addLocalQuad(builder, mq, material, facing,
                x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0,
                u0px, v0px, u1px, v1px, argb, 0, true);
    }

    private static void addLocalQuad(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked material,
            Direction facing,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float u0px, float v0px, float u1px, float v1px,
            int argb,
            int emission,
            boolean shade
    ) {
        mq.reset()
                .setSprite(material, Transparency.NONE)
                .setColor(argb)
                .setShade(shade)
                .setAmbientOcclusion(shade)
                .setLightEmission(emission);
        setRotatedPos(mq, 0, facing, x0, y0, z0);
        setRotatedPos(mq, 1, facing, x1, y1, z1);
        setRotatedPos(mq, 2, facing, x2, y2, z2);
        setRotatedPos(mq, 3, facing, x3, y3, z3);

        float u0 = (u0px + UV_INSET) / ATLAS_W;
        float u1 = (u1px - UV_INSET) / ATLAS_W;
        float v0 = (v0px + UV_INSET) / ATLAS_H;
        float v1 = (v1px - UV_INSET) / ATLAS_H;
        mq.setUvFromSprite(0, u0, v0);
        mq.setUvFromSprite(1, u0, v1);
        mq.setUvFromSprite(2, u1, v1);
        mq.setUvFromSprite(3, u1, v0);
        mq.recomputeNormals(false);
        builder.addUnculledFace(mq.toBakedQuad());
    }

    private static void setRotatedPos(MutableQuad mq, int idx, Direction facing, float lx, float ly, float lz) {
        float dx = lx - 0.5f;
        float dz = lz - 0.5f;
        float wx;
        float wz;
        switch (facing) {
            case EAST -> {
                wx = 0.5f - dz;
                wz = 0.5f + dx;
            }
            case SOUTH -> {
                wx = 0.5f - dx;
                wz = 0.5f - dz;
            }
            case WEST -> {
                wx = 0.5f + dz;
                wz = 0.5f - dx;
            }
            default -> {
                wx = lx;
                wz = lz;
            }
        }
        mq.setPosition(idx, wx, ly, wz);
    }

    private record GeometryKey(Direction facing, int baseU, TopLoaderRenderState renderState) {
    }

    public record Unbaked(Direction facing, int baseU) implements CustomUnbakedBlockStateModel {
        public static final MapCodec<Unbaked> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Direction.CODEC.optionalFieldOf("facing", Direction.NORTH).forGetter(Unbaked::facing),
                Codec.intRange(TopLoaderGeometry.MIN_BASE_U, TopLoaderGeometry.MAX_BASE_U)
                        .optionalFieldOf("base_u", 0).forGetter(Unbaked::baseU)
        ).apply(instance, Unbaked::new));

        @Override
        public BlockStateModel bake(ModelBaker baker) {
            ModelDebugName debugName = () -> "beyondstorage:toploader_drawer_" + this.facing.getName() + "_u" + this.baseU;
            Material.Baked drawerMat = baker.materials().get(DRAWER_MATERIAL, debugName);
            Material.Baked frontMat = baker.materials().get(FRONT_MODULES_MATERIAL, debugName);
            Material.Baked modulesMat = baker.materials().get(MODULES_MATERIAL, debugName);
            Material.Baked emissiveMat = baker.materials().get(EMISSIVE_MATERIAL, debugName);
            return new TopLoaderDrawerDynamicModel(drawerMat, frontMat, modulesMat, emissiveMat, this.facing, this.baseU);
        }

        @Override
        public void resolveDependencies(Resolver resolver) {
        }

        @Override
        public MapCodec<? extends CustomUnbakedBlockStateModel> codec() {
            return MAP_CODEC;
        }
    }
}

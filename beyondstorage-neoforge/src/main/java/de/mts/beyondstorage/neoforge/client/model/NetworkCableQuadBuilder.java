package de.mts.beyondstorage.neoforge.client.model;

import de.mts.beyondstorage.neoforge.block.CablePartRaycast;
import de.mts.beyondstorage.neoforge.block.CableStatus;
import de.mts.beyondstorage.neoforge.block.GateMode;
import de.mts.beyondstorage.neoforge.block.MachineGateStatus;
import de.mts.beyondstorage.neoforge.blockentity.CableRenderState;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.client.model.quad.MutableQuad;

/**
 * Builds normalized {@link MutableQuad} chunk-mesh geometry for dynamic {@code network_cable}
 * blocks including cable core/arms, brushed steel coupling collars, continuous seamless emissive
 * load strips, and up to 6 attached {@code machine_gate} cable buses.
 */
public final class NetworkCableQuadBuilder {
    private static final float PX = 1.0f / 16.0f;
    private static final float UV_MIN = 0.001f;
    private static final float UV_MAX = 0.999f;

    private static final float STRIP_MIN = 7.25f;
    private static final float STRIP_MAX = 8.75f;
    private static final float STRIP_OFFSET = 0.02f;

    private static final int MODE_COLOR_IMPORTER = UiTokens.ACCENT_CYAN;
    private static final int MODE_COLOR_EXPORTER = 0xFFD4A745;
    private static final int MODE_COLOR_CRAFTING = 0xFFA855F7;
    private static final int MODE_COLOR_SUBNET = 0xFF3B82F6;

    private static final Direction[] DIRS = Direction.values();

    private NetworkCableQuadBuilder() {
    }

    public static void buildCableQuads(
            QuadCollection.Builder builder,
            Material.Baked cableMat,
            Material.Baked collarMat,
            Material.Baked whiteMat,
            Material.Baked gateMat,
            Material.Baked gatePlateMat,
            int effectiveArmMask,
            int collarMask,
            CableRenderState state
    ) {
        MutableQuad mq = new MutableQuad();
        int attachedMask = state.attachedMask();
        int connectedMask = (effectiveArmMask | attachedMask) & 0x3F;

        byte cableStatus = state.cableStatus();
        int stripColor = CableStatus.colorArgb(cableStatus);
        boolean stripEmissive = CableStatus.isEmissive(cableStatus);

        // 1. Cable core [6,6,6]->[10,10,10] (open faces only) + continuous core strip hub & connectors.
        for (Direction face : DIRS) {
            if ((connectedMask & CablePartRaycast.bit(face)) != 0) {
                continue;
            }
            addWorldBoxFace(builder, mq, cableMat, face, 6, 6, 6, 10, 10, 10, 0xFFFFFFFF, false, false);
            appendCoreFaceStrips(builder, mq, whiteMat, face, connectedMask, stripColor, stripEmissive);
        }

        // 2. Active cable arms (armMask & ~attachedMask), steel collars, and longitudinal status strips.
        for (Direction dir : DIRS) {
            int bit = CablePartRaycast.bit(dir);
            if ((effectiveArmMask & bit) == 0) {
                continue;
            }
            boolean hasCollar = (collarMask & bit) != 0;

            // Arm box in North-local space: [6,6,0]->[10,10,6].
            for (Direction lf : DIRS) {
                if (lf == Direction.SOUTH) {
                    continue; // Flush against core.
                }
                addLocalBoxFace(builder, mq, cableMat, dir, lf, 6, 6, 0, 10, 10, 6, 0xFFFFFFFF, false, false);
            }

            if (hasCollar) {
                // Brushed steel coupling cuff [5.6,5.6,0.0]->[10.4,10.4,1.2].
                for (Direction lf : DIRS) {
                    addLocalBoxFace(builder, mq, collarMat, dir, lf,
                            5.6f, 5.6f, 0.0f, 10.4f, 10.4f, 1.2f, 0xFFFFFFFF, false, true);
                }
            }

            float stripStartZ = hasCollar ? 1.2f : 0.0f;
            appendNorthLocalLongitudinalStrips(builder, mq, whiteMat, dir, stripStartZ, 6.0f, stripColor, stripEmissive);
        }

        // 3. Attached machine_gate buses (ribbed neck + 4-bolt clamp plate + status perimeter + mode accent).
        for (Direction dir : DIRS) {
            int bit = CablePartRaycast.bit(dir);
            if ((attachedMask & bit) == 0) {
                continue;
            }
            appendBusQuads(
                    builder, mq, whiteMat, gateMat, gatePlateMat, dir,
                    state.busMode(dir), state.busStatus(dir),
                    stripColor, stripEmissive
            );
        }
    }

    private static void appendCoreFaceStrips(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked whiteMat,
            Direction face,
            int connectedMask,
            int argb,
            boolean emissive
    ) {
        float off = STRIP_OFFSET;
        switch (face) {
            case DOWN -> {
                float y = 6.0f - off;
                addWorldBoxFace(builder, mq, whiteMat, face, STRIP_MIN, y, STRIP_MIN, STRIP_MAX, y, STRIP_MAX, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.WEST)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, 6.0f, y, STRIP_MIN, STRIP_MIN, y, STRIP_MAX, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.EAST)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, STRIP_MAX, y, STRIP_MIN, 10.0f, y, STRIP_MAX, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.NORTH)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, STRIP_MIN, y, 6.0f, STRIP_MAX, y, STRIP_MIN, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.SOUTH)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, STRIP_MIN, y, STRIP_MAX, STRIP_MAX, y, 10.0f, argb, emissive, true);
            }
            case UP -> {
                float y = 10.0f + off;
                addWorldBoxFace(builder, mq, whiteMat, face, STRIP_MIN, y, STRIP_MIN, STRIP_MAX, y, STRIP_MAX, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.WEST)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, 6.0f, y, STRIP_MIN, STRIP_MIN, y, STRIP_MAX, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.EAST)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, STRIP_MAX, y, STRIP_MIN, 10.0f, y, STRIP_MAX, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.NORTH)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, STRIP_MIN, y, 6.0f, STRIP_MAX, y, STRIP_MIN, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.SOUTH)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, STRIP_MIN, y, STRIP_MAX, STRIP_MAX, y, 10.0f, argb, emissive, true);
            }
            case NORTH -> {
                float z = 6.0f - off;
                addWorldBoxFace(builder, mq, whiteMat, face, STRIP_MIN, STRIP_MIN, z, STRIP_MAX, STRIP_MAX, z, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.WEST)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, 6.0f, STRIP_MIN, z, STRIP_MIN, STRIP_MAX, z, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.EAST)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, STRIP_MAX, STRIP_MIN, z, 10.0f, STRIP_MAX, z, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.DOWN)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, STRIP_MIN, 6.0f, z, STRIP_MAX, STRIP_MIN, z, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.UP)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, STRIP_MIN, STRIP_MAX, z, STRIP_MAX, 10.0f, z, argb, emissive, true);
            }
            case SOUTH -> {
                float z = 10.0f + off;
                addWorldBoxFace(builder, mq, whiteMat, face, STRIP_MIN, STRIP_MIN, z, STRIP_MAX, STRIP_MAX, z, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.WEST)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, 6.0f, STRIP_MIN, z, STRIP_MIN, STRIP_MAX, z, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.EAST)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, STRIP_MAX, STRIP_MIN, z, 10.0f, STRIP_MAX, z, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.DOWN)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, STRIP_MIN, 6.0f, z, STRIP_MAX, STRIP_MIN, z, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.UP)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, STRIP_MIN, STRIP_MAX, z, STRIP_MAX, 10.0f, z, argb, emissive, true);
            }
            case WEST -> {
                float x = 6.0f - off;
                addWorldBoxFace(builder, mq, whiteMat, face, x, STRIP_MIN, STRIP_MIN, x, STRIP_MAX, STRIP_MAX, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.NORTH)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, x, STRIP_MIN, 6.0f, x, STRIP_MAX, STRIP_MIN, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.SOUTH)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, x, STRIP_MIN, STRIP_MAX, x, STRIP_MAX, 10.0f, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.DOWN)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, x, 6.0f, STRIP_MIN, x, STRIP_MIN, STRIP_MAX, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.UP)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, x, STRIP_MAX, STRIP_MIN, x, 10.0f, STRIP_MAX, argb, emissive, true);
            }
            case EAST -> {
                float x = 10.0f + off;
                addWorldBoxFace(builder, mq, whiteMat, face, x, STRIP_MIN, STRIP_MIN, x, STRIP_MAX, STRIP_MAX, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.NORTH)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, x, STRIP_MIN, 6.0f, x, STRIP_MAX, STRIP_MIN, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.SOUTH)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, x, STRIP_MIN, STRIP_MAX, x, STRIP_MAX, 10.0f, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.DOWN)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, x, 6.0f, STRIP_MIN, x, STRIP_MIN, STRIP_MAX, argb, emissive, true);
                if ((connectedMask & CablePartRaycast.bit(Direction.UP)) != 0)
                    addWorldBoxFace(builder, mq, whiteMat, face, x, STRIP_MAX, STRIP_MIN, x, 10.0f, STRIP_MAX, argb, emissive, true);
            }
        }
    }

    private static void appendNorthLocalLongitudinalStrips(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked whiteMat,
            Direction targetDir,
            float z0,
            float z1,
            int argb,
            boolean emissive
    ) {
        float off = STRIP_OFFSET;
        addLocalBoxFace(builder, mq, whiteMat, targetDir, Direction.UP,
                STRIP_MIN, 10.0f + off, z0, STRIP_MAX, 10.0f + off, z1, argb, emissive, true);
        addLocalBoxFace(builder, mq, whiteMat, targetDir, Direction.DOWN,
                STRIP_MIN, 6.0f - off, z0, STRIP_MAX, 6.0f - off, z1, argb, emissive, true);
        addLocalBoxFace(builder, mq, whiteMat, targetDir, Direction.WEST,
                6.0f - off, STRIP_MIN, z0, 6.0f - off, STRIP_MAX, z1, argb, emissive, true);
        addLocalBoxFace(builder, mq, whiteMat, targetDir, Direction.EAST,
                10.0f + off, STRIP_MIN, z0, 10.0f + off, STRIP_MAX, z1, argb, emissive, true);
    }

    private static void appendBusQuads(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked whiteMat,
            Material.Baked gateMat,
            Material.Baked gatePlateMat,
            Direction targetDir,
            int modeCode,
            int statusCode,
            int cableStripColor,
            boolean cableStripEmissive
    ) {
        // Ribbed neck [6,6,2]->[10,10,6] (4 longitudinal faces).
        addLocalBoxFace(builder, mq, gateMat, targetDir, Direction.UP, 6, 6, 2, 10, 10, 6, 0xFFFFFFFF, false, false);
        addLocalBoxFace(builder, mq, gateMat, targetDir, Direction.DOWN, 6, 6, 2, 10, 10, 6, 0xFFFFFFFF, false, false);
        addLocalBoxFace(builder, mq, gateMat, targetDir, Direction.WEST, 6, 6, 2, 10, 10, 6, 0xFFFFFFFF, false, false);
        addLocalBoxFace(builder, mq, gateMat, targetDir, Direction.EAST, 6, 6, 2, 10, 10, 6, 0xFFFFFFFF, false, false);

        // Continuous cable status strip running along the 4 sides of the bus neck.
        appendNorthLocalLongitudinalStrips(builder, mq, whiteMat, targetDir, 2.0f, 6.0f, cableStripColor, cableStripEmissive);

        // Clamp plate [3,3,0]->[13,13,2]: gatePlateMat on front/back, gateMat on 4 thin sides.
        addLocalBoxFace(builder, mq, gatePlateMat, targetDir, Direction.NORTH, 3, 3, 0, 13, 13, 2, 0xFFFFFFFF, false, true);
        addLocalBoxFace(builder, mq, gatePlateMat, targetDir, Direction.SOUTH, 3, 3, 0, 13, 13, 2, 0xFFFFFFFF, false, true);
        addLocalBoxFace(builder, mq, gateMat, targetDir, Direction.UP, 3, 3, 0, 13, 13, 2, 0xFFFFFFFF, false, false);
        addLocalBoxFace(builder, mq, gateMat, targetDir, Direction.DOWN, 3, 3, 0, 13, 13, 2, 0xFFFFFFFF, false, false);
        addLocalBoxFace(builder, mq, gateMat, targetDir, Direction.WEST, 3, 3, 0, 13, 13, 2, 0xFFFFFFFF, false, false);
        addLocalBoxFace(builder, mq, gateMat, targetDir, Direction.EAST, 3, 3, 0, 13, 13, 2, 0xFFFFFFFF, false, false);

        // Perimeter emissive status indicator driven by MachineGateStatus code.
        byte st = (byte) (statusCode & 0x3);
        int busStatusColor = busStatusColor(st);
        boolean busEmissive = (st != MachineGateStatus.OFFLINE.code());

        float backZ = 2.0f + STRIP_OFFSET;
        addLocalBoxFace(builder, mq, whiteMat, targetDir, Direction.SOUTH, 3.5f, 12.0f, backZ, 12.5f, 12.6f, backZ, busStatusColor, busEmissive, true);
        addLocalBoxFace(builder, mq, whiteMat, targetDir, Direction.SOUTH, 3.5f, 3.4f, backZ, 12.5f, 4.0f, backZ, busStatusColor, busEmissive, true);
        addLocalBoxFace(builder, mq, whiteMat, targetDir, Direction.SOUTH, 3.4f, 4.0f, backZ, 4.0f, 12.0f, backZ, busStatusColor, busEmissive, true);
        addLocalBoxFace(builder, mq, whiteMat, targetDir, Direction.SOUTH, 12.0f, 4.0f, backZ, 12.6f, 12.0f, backZ, busStatusColor, busEmissive, true);

        // Rim status indicator band on all 4 thin clamp sides.
        addLocalBoxFace(builder, mq, whiteMat, targetDir, Direction.UP, 3.5f, 13.0f + STRIP_OFFSET, 0.7f, 12.5f, 13.0f + STRIP_OFFSET, 1.3f, busStatusColor, busEmissive, true);
        addLocalBoxFace(builder, mq, whiteMat, targetDir, Direction.DOWN, 3.5f, 3.0f - STRIP_OFFSET, 0.7f, 12.5f, 3.0f - STRIP_OFFSET, 1.3f, busStatusColor, busEmissive, true);
        addLocalBoxFace(builder, mq, whiteMat, targetDir, Direction.WEST, 3.0f - STRIP_OFFSET, 3.5f, 0.7f, 3.0f - STRIP_OFFSET, 12.5f, 1.3f, busStatusColor, busEmissive, true);
        addLocalBoxFace(builder, mq, whiteMat, targetDir, Direction.EAST, 13.0f + STRIP_OFFSET, 3.5f, 0.7f, 13.0f + STRIP_OFFSET, 12.5f, 1.3f, busStatusColor, busEmissive, true);

        // Mode accent line (emissive when bus status != OFFLINE).
        int modeColor = busModeColor((byte) (modeCode & 0x3));
        addLocalBoxFace(builder, mq, whiteMat, targetDir, Direction.SOUTH, 4.5f, 10.6f, backZ, 11.5f, 11.3f, backZ, modeColor, busEmissive, true);
        addLocalBoxFace(builder, mq, whiteMat, targetDir, Direction.SOUTH, 4.5f, 4.7f, backZ, 11.5f, 5.4f, backZ, modeColor, busEmissive, true);

        float frontZ = -STRIP_OFFSET;
        addLocalBoxFace(builder, mq, whiteMat, targetDir, Direction.NORTH, 4.5f, 10.8f, frontZ, 11.5f, 11.6f, frontZ, modeColor, busEmissive, true);
        addLocalBoxFace(builder, mq, whiteMat, targetDir, Direction.NORTH, 4.5f, 4.4f, frontZ, 11.5f, 5.2f, frontZ, modeColor, busEmissive, true);
    }

    private static int busStatusColor(byte statusCode) {
        return switch (statusCode) {
            case 1 -> UiTokens.STATUS_EMERALD; // ACTIVE
            case 2 -> UiTokens.STATUS_AMBER;   // PAUSED
            case 3 -> UiTokens.STATUS_CRIMSON; // NO_PORT
            default -> UiTokens.LED_OFF;       // OFFLINE
        };
    }

    private static int busModeColor(byte modeCode) {
        return switch (modeCode) {
            case GateMode.EXPORTER -> MODE_COLOR_EXPORTER;
            case GateMode.CRAFTING_PROVIDER -> MODE_COLOR_CRAFTING;
            case GateMode.SUBNET_UPLINK -> MODE_COLOR_SUBNET;
            default -> MODE_COLOR_IMPORTER;
        };
    }

    private static void addLocalBoxFace(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked mat,
            Direction targetDir,
            Direction localFace,
            float lx0, float ly0, float lz0,
            float lx1, float ly1, float lz1,
            int argb,
            boolean emissive,
            boolean fullSpriteUv
    ) {
        float ax = rotX(targetDir, lx0 - 8.0f, ly0 - 8.0f, lz0 - 8.0f) + 8.0f;
        float ay = rotY(targetDir, lx0 - 8.0f, ly0 - 8.0f, lz0 - 8.0f) + 8.0f;
        float az = rotZ(targetDir, lx0 - 8.0f, ly0 - 8.0f, lz0 - 8.0f) + 8.0f;

        float bx = rotX(targetDir, lx1 - 8.0f, ly1 - 8.0f, lz1 - 8.0f) + 8.0f;
        float by = rotY(targetDir, lx1 - 8.0f, ly1 - 8.0f, lz1 - 8.0f) + 8.0f;
        float bz = rotZ(targetDir, lx1 - 8.0f, ly1 - 8.0f, lz1 - 8.0f) + 8.0f;

        Direction worldFace = rotateDir(targetDir, localFace);
        addWorldBoxFace(
                builder, mq, mat, worldFace,
                Math.min(ax, bx), Math.min(ay, by), Math.min(az, bz),
                Math.max(ax, bx), Math.max(ay, by), Math.max(az, bz),
                argb, emissive, fullSpriteUv
        );
    }

    private static void addWorldBoxFace(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked mat,
            Direction worldFace,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            int argb,
            boolean emissive,
            boolean fullSpriteUv
    ) {
        mq.reset()
                .setSprite(mat)
                .setCubeFace(worldFace, x0 * PX, y0 * PX, z0 * PX, x1 * PX, y1 * PX, z1 * PX)
                .setColor(argb)
                .setShade(!emissive)
                .setAmbientOcclusion(!emissive)
                .setLightEmission(emissive ? 15 : 0);

        if (fullSpriteUv) {
            mq.setUvFromSprite(0, UV_MIN, UV_MIN);
            mq.setUvFromSprite(1, UV_MIN, UV_MAX);
            mq.setUvFromSprite(2, UV_MAX, UV_MAX);
            mq.setUvFromSprite(3, UV_MAX, UV_MIN);
        } else {
            applyPositionMappedSpriteUvs(mq, worldFace);
        }

        mq.recomputeNormals(false);
        builder.addUnculledFace(mq.toBakedQuad());
    }

    private static void applyPositionMappedSpriteUvs(MutableQuad mq, Direction face) {
        for (int i = 0; i < 4; i++) {
            float x = mq.x(i);
            float y = mq.y(i);
            float z = mq.z(i);
            float u;
            float v;
            switch (face) {
                case UP -> {
                    u = x;
                    v = z;
                }
                case DOWN -> {
                    u = x;
                    v = 1.0f - z;
                }
                case NORTH -> {
                    u = 1.0f - x;
                    v = 1.0f - y;
                }
                case SOUTH -> {
                    u = x;
                    v = 1.0f - y;
                }
                case WEST -> {
                    u = z;
                    v = 1.0f - y;
                }
                default -> {
                    u = 1.0f - z;
                    v = 1.0f - y;
                }
            }
            mq.setUvFromSprite(i, Math.clamp(u, UV_MIN, UV_MAX), Math.clamp(v, UV_MIN, UV_MAX));
        }
    }

    // Proper rotations (det = +1) mapping Direction.NORTH (0,0,-1) to targetDir.
    private static float rotX(Direction target, float dx, float dy, float dz) {
        return switch (target) {
            case SOUTH -> -dx;
            case EAST -> -dz;
            case WEST -> dz;
            default -> dx; // NORTH, UP, DOWN
        };
    }

    private static float rotY(Direction target, float dx, float dy, float dz) {
        return switch (target) {
            case UP -> -dz;
            case DOWN -> dz;
            default -> dy; // NORTH, SOUTH, EAST, WEST
        };
    }

    private static float rotZ(Direction target, float dx, float dy, float dz) {
        return switch (target) {
            case SOUTH -> -dz;
            case EAST -> dx;
            case WEST -> -dx;
            case UP -> dy;
            case DOWN -> -dy;
            default -> dz; // NORTH
        };
    }

    private static Direction rotateDir(Direction target, Direction local) {
        int rx = Math.round(rotX(target, local.getStepX(), local.getStepY(), local.getStepZ()));
        int ry = Math.round(rotY(target, local.getStepX(), local.getStepY(), local.getStepZ()));
        int rz = Math.round(rotZ(target, local.getStepX(), local.getStepY(), local.getStepZ()));
        return Direction.getNearest(rx, ry, rz, local);
    }
}

package de.mts.beyondstorage.neoforge.client.model;

import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.neoforge.blockentity.RackRenderState;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.client.model.quad.MutableQuad;

/**
 * Builds normalized {@link MutableQuad} geometry for dynamic {@code server_rack} modules using
 * the {@code 128x64} {@code block/rack_modules.png} atlas (8x4 grid of 16x16 cells).
 */
public final class ServerRackModuleQuadBuilder {
    private static final float ATLAS_W = 128.0f;
    private static final float ATLAS_H = 64.0f;
    private static final float CELL_PX = 16.0f;
    private static final float UV_INSET = 0.02f;

    // Atlas cells (cellX, cellY) matching ModTextureProvider#drawRackModulesAtlas.
    private static final int CELL_CHASSIS_X = 0, CELL_CHASSIS_Y = 0;
    private static final int CELL_STORAGE_X = 1, CELL_STORAGE_Y = 0;
    private static final int CELL_COMPUTE_X = 2, CELL_COMPUTE_Y = 0;
    private static final int CELL_GPU_X = 3, CELL_GPU_Y = 0;
    private static final int CELL_SXM_X = 4, CELL_SXM_Y = 0;
    private static final int CELL_BLADE_X = 5, CELL_BLADE_Y = 0;
    private static final int CELL_SWITCH_A_X = 6, CELL_SWITCH_A_Y = 0;
    private static final int CELL_SWITCH_B_X = 7, CELL_SWITCH_B_Y = 0;
    private static final int CELL_ROUTER_X = 0, CELL_ROUTER_Y = 1;
    private static final int CELL_COOLING_X = 1, CELL_COOLING_Y = 1;
    private static final int CELL_POWER_X = 2, CELL_POWER_Y = 1;
    private static final int CELL_WHITE_X = 3, CELL_WHITE_Y = 1;

    private static final float BODY_MIN_X = 1.0f / 16.0f;
    private static final float BODY_MAX_X = 15.0f / 16.0f;
    private static final float BODY_MIN_Z = 1.0f / 16.0f;
    private static final float BODY_MAX_Z = 15.0f / 16.0f;
    private static final float FRONT_DEPTH = 1.0f / 16.0f;
    private static final float EMISSIVE_DEPTH = 0.96f / 16.0f;

    private ServerRackModuleQuadBuilder() {
    }

    public static void appendModuleQuads(
            QuadCollection.Builder builder,
            Material.Baked modulesMaterial,
            Direction facing,
            RackRenderState.SlotVisual slot
    ) {
        MutableQuad mq = new MutableQuad();
        float y0 = slot.baseU() / 16.0f;
        float y1 = (slot.baseU() + slot.heightU()) / 16.0f;

        // World-space bounds rotated from North-facing [1, baseU, 1] -> [15, baseU + h, 15].
        float x0 = BODY_MIN_X, x1 = BODY_MAX_X;
        float z0 = BODY_MIN_Z, z1 = BODY_MAX_Z;
        if (facing == Direction.EAST || facing == Direction.WEST) {
            x0 = BODY_MIN_Z;
            x1 = BODY_MAX_Z;
            z0 = BODY_MIN_X;
            z1 = BODY_MAX_X;
        }

        // 5 chassis body faces (top, bottom, back, left, right).
        for (Direction dir : Direction.values()) {
            if (dir == facing) {
                continue;
            }
            addBodyFace(builder, mq, modulesMaterial, dir, x0, y0, z0, x1, y1, z1);
        }

        // Detailed front faceplate recessed 1 px behind the vertical steel rails (Z = 1).
        int cellX = CELL_STORAGE_X;
        int cellY = CELL_STORAGE_Y;
        switch (slot.moduleKind()) {
            case RackModuleKind.SERVER -> {
                switch (slot.frontVariant()) {
                    case ServerFrontVariant.COMPUTE -> {
                        cellX = CELL_COMPUTE_X;
                        cellY = CELL_COMPUTE_Y;
                    }
                    case ServerFrontVariant.GPU -> {
                        cellX = CELL_GPU_X;
                        cellY = CELL_GPU_Y;
                    }
                    case ServerFrontVariant.SXM -> {
                        cellX = CELL_SXM_X;
                        cellY = CELL_SXM_Y;
                    }
                    case ServerFrontVariant.BLADE -> {
                        cellX = CELL_BLADE_X;
                        cellY = CELL_BLADE_Y;
                    }
                    default -> {
                        cellX = CELL_STORAGE_X;
                        cellY = CELL_STORAGE_Y;
                    }
                }
            }
            case RackModuleKind.SWITCH -> {
                if (slot.switchVariant() == RackRenderState.SWITCH_B) {
                    cellX = CELL_SWITCH_B_X;
                    cellY = CELL_SWITCH_B_Y;
                } else {
                    cellX = CELL_SWITCH_A_X;
                    cellY = CELL_SWITCH_A_Y;
                }
            }
            case RackModuleKind.ROUTER -> {
                cellX = CELL_ROUTER_X;
                cellY = CELL_ROUTER_Y;
            }
            case RackModuleKind.COOLING -> {
                cellX = CELL_COOLING_X;
                cellY = CELL_COOLING_Y;
            }
            case RackModuleKind.POWER -> {
                cellX = CELL_POWER_X;
                cellY = CELL_POWER_Y;
            }
            default -> {
                cellX = CELL_CHASSIS_X;
                cellY = CELL_CHASSIS_Y;
            }
        }

        addSpriteFrontQuad(builder, mq, modulesMaterial, facing,
                BODY_MIN_X, y0, BODY_MAX_X, y1, FRONT_DEPTH, cellX, cellY, 0xFFFFFFFF, false);

        // Emissive/tinted micro-quads mapped onto the front bezel (relative to [1..15] px).
        int ledColor = colorForLed(slot.ledState());
        boolean ledLit = slot.ledState() != RackRenderState.LED_OFF;
        float h = y1 - y0;

        switch (slot.moduleKind()) {
            case RackModuleKind.SERVER -> {
                switch (slot.frontVariant()) {
                    case ServerFrontVariant.GPU -> {
                        if (ledLit) {
                            // Horizontal emissive cyan strip across GPU air intakes.
                            addOverlay(builder, mq, modulesMaterial, facing, y0, h,
                                    1.0f, 0.44f, 13.0f, 0.56f, UiTokens.ACCENT_CYAN, true);
                        }
                        addOverlay(builder, mq, modulesMaterial, facing, y0, h,
                                12.2f, 0.72f, 13.3f, 0.88f, ledColor, ledLit);
                    }
                    case ServerFrontVariant.SXM -> {
                        // Vertical bank of 4 GPU LEDs on right side.
                        for (int i = 0; i < 4; i++) {
                            float b = 0.16f + i * 0.20f;
                            addOverlay(builder, mq, modulesMaterial, facing, y0, h,
                                    12.2f, b, 13.2f, b + 0.12f, ledColor, ledLit);
                        }
                    }
                    case ServerFrontVariant.BLADE -> {
                        // 4 top blade status LEDs (one per 3 px blade).
                        float[] bladeLedLeft = {0.9f, 4.4f, 7.9f, 11.4f};
                        for (float bl : bladeLedLeft) {
                            addOverlay(builder, mq, modulesMaterial, facing, y0, h,
                                    bl, 0.74f, bl + 1.0f, 0.88f, ledColor, ledLit);
                        }
                    }
                    case ServerFrontVariant.COMPUTE -> {
                        // Vertical load bar proportional to fillRatio + status LED.
                        addOverlay(builder, mq, modulesMaterial, facing, y0, h,
                                11.7f, 0.72f, 12.8f, 0.88f, ledColor, ledLit);
                        if (ledLit && slot.fillRatio() > 0.0f) {
                            float barTop = 0.12f + 0.76f * Math.max(0.1f, slot.fillRatio());
                            addOverlay(builder, mq, modulesMaterial, facing, y0, h,
                                    9.8f, 0.12f, 11.0f, barTop, UiTokens.ACCENT_CYAN, true);
                        }
                    }
                    default -> addOverlay(builder, mq, modulesMaterial, facing, y0, h,
                            11.5f, 0.68f, 12.8f, 0.86f, ledColor, ledLit);
                }
            }
            case RackModuleKind.SWITCH -> {
                // 1 px T1..T6 tier accent strip on left bezel.
                addOverlay(builder, mq, modulesMaterial, facing, y0, h,
                        0.0f, 0.08f, 0.9f, 0.92f, slot.tierAccentArgb(), ledLit);
                // Status LED on right bezel.
                addOverlay(builder, mq, modulesMaterial, facing, y0, h,
                        12.4f, 0.66f, 13.5f, 0.86f, ledColor, ledLit);
            }
            case RackModuleKind.ROUTER -> {
                // WAN amber port LED (left) + LAN cyan port LED (right).
                addOverlay(builder, mq, modulesMaterial, facing, y0, h,
                        1.7f, 0.38f, 2.7f, 0.62f, ledLit ? UiTokens.STATUS_AMBER : UiTokens.LED_OFF, ledLit);
                addOverlay(builder, mq, modulesMaterial, facing, y0, h,
                        11.3f, 0.38f, 12.3f, 0.62f, ledLit ? UiTokens.ACCENT_CYAN : UiTokens.LED_OFF, ledLit);
            }
            case RackModuleKind.COOLING -> {
                // RPM status LED on right side of the 3-fan grille.
                addOverlay(builder, mq, modulesMaterial, facing, y0, h,
                        12.4f, 0.72f, 13.4f, 0.86f, ledColor, ledLit);
            }
            case RackModuleKind.POWER -> {
                // Vertical UPS charge bar on right (emerald > 50%, amber 20..50%, crimson <= 20%).
                float fill = slot.fillRatio();
                if (fill > 0.0f) {
                    int barColor = (fill > 0.5f)
                            ? UiTokens.STATUS_EMERALD
                            : (fill > 0.2f ? UiTokens.STATUS_AMBER : UiTokens.STATUS_CRIMSON);
                    float barTop = 0.12f + 0.76f * fill;
                    addOverlay(builder, mq, modulesMaterial, facing, y0, h,
                            10.6f, 0.12f, 12.9f, barTop, barColor, true);
                } else {
                    addOverlay(builder, mq, modulesMaterial, facing, y0, h,
                            10.6f, 0.12f, 12.9f, 0.20f, UiTokens.STATUS_CRIMSON, false);
                }
            }
            default -> {
            }
        }
    }

    private static void addBodyFace(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked modulesMaterial,
            Direction dir,
            float x0, float y0, float z0,
            float x1, float y1, float z1
    ) {
        mq.reset()
                .setSprite(modulesMaterial)
                .setCubeFace(dir, x0, y0, z0, x1, y1, z1)
                .setColor(0xFFFFFFFF)
                .setShade(true)
                .setAmbientOcclusion(true);
        applyCellUvs(mq, CELL_CHASSIS_X, CELL_CHASSIS_Y);
        mq.recomputeNormals(false);
        builder.addUnculledFace(mq.toBakedQuad());
    }

    private static void addOverlay(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked modulesMaterial,
            Direction facing,
            float y0,
            float heightNorm,
            float leftLocalPx,
            float bottomFrac,
            float rightLocalPx,
            float topFrac,
            int argb,
            boolean emissive
    ) {
        float left = (1.0f + leftLocalPx) / 16.0f;
        float right = (1.0f + rightLocalPx) / 16.0f;
        float bottom = y0 + heightNorm * bottomFrac;
        float top = y0 + heightNorm * topFrac;
        addSpriteFrontQuad(builder, mq, modulesMaterial, facing,
                left, bottom, right, top, EMISSIVE_DEPTH, CELL_WHITE_X, CELL_WHITE_Y, argb, emissive);
    }

    private static void addSpriteFrontQuad(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked modulesMaterial,
            Direction facing,
            float left,
            float bottom,
            float right,
            float top,
            float depth,
            int cellX,
            int cellY,
            int argb,
            boolean emissive
    ) {
        mq.reset()
                .setSprite(modulesMaterial)
                .setCubeFaceFromSpriteCoords(facing, left, bottom, right, top, depth)
                .setColor(argb)
                .setShade(!emissive)
                .setAmbientOcclusion(!emissive)
                .setLightEmission(emissive ? 15 : 0);
        applyCellUvs(mq, cellX, cellY);
        mq.recomputeNormals(false);
        builder.addUnculledFace(mq.toBakedQuad());
    }

    private static void applyCellUvs(MutableQuad mq, int cellX, int cellY) {
        float u0 = (cellX * CELL_PX + UV_INSET) / ATLAS_W;
        float u1 = ((cellX + 1) * CELL_PX - UV_INSET) / ATLAS_W;
        float v0 = (cellY * CELL_PX + UV_INSET) / ATLAS_H;
        float v1 = ((cellY + 1) * CELL_PX - UV_INSET) / ATLAS_H;
        // Vertex order of setCubeFaceFromSpriteCoords: 0=(L,T), 1=(L,B), 2=(R,B), 3=(R,T).
        mq.setUvFromSprite(0, u0, v0);
        mq.setUvFromSprite(1, u0, v1);
        mq.setUvFromSprite(2, u1, v1);
        mq.setUvFromSprite(3, u1, v0);
    }

    private static int colorForLed(byte ledState) {
        return switch (ledState) {
            case RackRenderState.LED_CYAN -> UiTokens.ACCENT_CYAN;
            case RackRenderState.LED_EMERALD -> UiTokens.STATUS_EMERALD;
            case RackRenderState.LED_AMBER -> UiTokens.STATUS_AMBER;
            case RackRenderState.LED_CRIMSON -> UiTokens.STATUS_CRIMSON;
            default -> UiTokens.LED_OFF;
        };
    }
}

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
    private static final int CELL_KVM_FRONT_X = 4, CELL_KVM_FRONT_Y = 1;
    private static final int CELL_KVM_KEYBOARD_X = 5, CELL_KVM_KEYBOARD_Y = 1;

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
            case RackModuleKind.TERMINAL -> {
                appendKvmQuads(builder, modulesMaterial, facing, slot, 0.0f);
                return;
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

    /**
     * Builds the 1U {@code rack_terminal} KVM console geometry at {@code deployProgress}
     * ({@code 0.0f} = flush retracted drawer with 0 BER cost; {@code 1.0f} = drawer slid out
     * 7 px to {@code Z = -6} and 14x10 display flipped upright to {@code 90°}).
     */
    public static void appendKvmQuads(
            QuadCollection.Builder builder,
            Material.Baked modulesMaterial,
            Direction facing,
            RackRenderState.SlotVisual slot,
            float deployProgress
    ) {
        MutableQuad mq = new MutableQuad();
        float p = Math.clamp(deployProgress, 0.0f, 1.0f);
        float y0 = slot.baseU() / 16.0f;
        float y1 = (slot.baseU() + slot.heightU()) / 16.0f;

        int ledColor = colorForLed(slot.ledState());
        boolean ledLit = slot.ledState() != RackRenderState.LED_OFF;

        // Static internal 1U housing bay inside the rack [1, baseU, 2] -> [15, baseU + 1, 15].
        float x0 = BODY_MIN_X, x1 = BODY_MAX_X;
        float z0 = (p <= 0.001f) ? BODY_MIN_Z : (2.0f / 16.0f);
        float z1 = BODY_MAX_Z;
        if (facing == Direction.EAST || facing == Direction.WEST) {
            float tx0 = z0, tx1 = z1;
            if (facing == Direction.EAST) {
                x0 = 1.0f - tx1;
                x1 = 1.0f - tx0;
            } else {
                x0 = tx0;
                x1 = tx1;
            }
            z0 = BODY_MIN_X;
            z1 = BODY_MAX_X;
        } else if (facing == Direction.SOUTH) {
            float tz0 = z0, tz1 = z1;
            z0 = 1.0f - tz1;
            z1 = 1.0f - tz0;
        }
        for (Direction dir : Direction.values()) {
            if (dir == facing && p <= 0.001f) {
                continue;
            }
            addBodyFace(builder, mq, modulesMaterial, dir, x0, y0, z0, x1, y1, z1);
        }

        if (p <= 0.001f) {
            // Retracted flush 1U front bezel at Z = 1 behind the vertical steel rails.
            addSpriteFrontQuad(builder, mq, modulesMaterial, facing,
                    BODY_MIN_X, y0, BODY_MAX_X, y1, FRONT_DEPTH,
                    CELL_KVM_FRONT_X, CELL_KVM_FRONT_Y, 0xFFFFFFFF, false);
            float h = y1 - y0;
            addOverlay(builder, mq, modulesMaterial, facing, y0, h,
                    11.8f, 0.34f, 13.0f, 0.62f, ledColor, ledLit);
            return;
        }

        // Two-phase kinematics: drawer slides out along North (-Z), then monitor flips up around hinge.
        float slide = Math.clamp(p / 0.55f, 0.0f, 1.0f);
        float flip = Math.clamp((p - 0.25f) / 0.75f, 0.0f, 1.0f);
        float slideOut = slide * (7.0f / 16.0f); // Z = 1 -> Z = -6 in front of rails
        float angleRad = flip * ((float) Math.PI * 0.5f); // 0° flat -> 90° upright

        // Local North-facing coordinates: X in [1/16, 15/16], Y upward from y0, front = -Z.
        float drawerBackZ = (1.0f / 16.0f) - (slideOut * 0.20f);
        float drawerFrontZ = (1.0f / 16.0f) - slideOut;
        float drawerTopY = y0 + (0.45f / 16.0f);

        // Slide-out keyboard drawer box [1, y0, drawerFrontZ] -> [15, drawerTopY, drawerBackZ]
        // Top face = keyboard deck texture (5, 1)
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                BODY_MIN_X, drawerTopY, drawerFrontZ,
                BODY_MIN_X, drawerTopY, drawerBackZ,
                BODY_MAX_X, drawerTopY, drawerBackZ,
                BODY_MAX_X, drawerTopY, drawerFrontZ,
                CELL_KVM_KEYBOARD_X, CELL_KVM_KEYBOARD_Y, 0xFFFFFFFF, false, true);
        // Bottom face
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                BODY_MIN_X, y0, drawerBackZ,
                BODY_MIN_X, y0, drawerFrontZ,
                BODY_MAX_X, y0, drawerFrontZ,
                BODY_MAX_X, y0, drawerBackZ,
                CELL_CHASSIS_X, CELL_CHASSIS_Y, 0xFFFFFFFF, false, true);
        // Front face (pull handle bezel)
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                BODY_MAX_X, drawerTopY, drawerFrontZ,
                BODY_MAX_X, y0, drawerFrontZ,
                BODY_MIN_X, y0, drawerFrontZ,
                BODY_MIN_X, drawerTopY, drawerFrontZ,
                CELL_KVM_FRONT_X, CELL_KVM_FRONT_Y, 0xFFFFFFFF, false, true);
        // Side faces of drawer
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                BODY_MIN_X, drawerTopY, drawerFrontZ,
                BODY_MIN_X, y0, drawerFrontZ,
                BODY_MIN_X, y0, drawerBackZ,
                BODY_MIN_X, drawerTopY, drawerBackZ,
                CELL_CHASSIS_X, CELL_CHASSIS_Y, 0xFFFFFFFF, false, true);
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                BODY_MAX_X, drawerTopY, drawerBackZ,
                BODY_MAX_X, y0, drawerBackZ,
                BODY_MAX_X, y0, drawerFrontZ,
                BODY_MAX_X, drawerTopY, drawerFrontZ,
                CELL_CHASSIS_X, CELL_CHASSIS_Y, 0xFFFFFFFF, false, true);

        // Hinged flip-up display panel (14 px wide, 10 px tall, 0.75 px thick)
        // Pivots around rear edge of the drawer: (hingeY = drawerTopY, hingeZ = drawerBackZ).
        // When angle = 0°, lid lies flat toward -Z (over keyboard); at 90°, screen faces viewer (-Z).
        float hingeY = drawerTopY;
        float hingeZ = drawerBackZ - (0.3f / 16.0f);
        float panelH = 10.0f / 16.0f;
        float panelThick = 0.75f / 16.0f;
        float cosA = (float) Math.cos(angleRad);
        float sinA = (float) Math.sin(angleRad);
        // Up vector along the display surface from hinge toward top edge: (0, sinA, -cosA)
        float topY = hingeY + panelH * sinA;
        float topZ = hingeZ - panelH * cosA;
        // Normal pointing toward the screen viewer: (0, -cosA, -sinA)
        float nY = -cosA;
        float nZ = -sinA;

        // Back (steel frame) at offset 0
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                BODY_MIN_X, topY, topZ,
                BODY_MIN_X, hingeY, hingeZ,
                BODY_MAX_X, hingeY, hingeZ,
                BODY_MAX_X, topY, topZ,
                CELL_WHITE_X, CELL_WHITE_Y, 0xFF3B4454, false, true);

        // Outer front bezel (anthracite/steel) offset toward viewer
        float bOff = panelThick;
        float fHingeY = hingeY + nY * bOff;
        float fHingeZ = hingeZ + nZ * bOff;
        float fTopY = topY + nY * bOff;
        float fTopZ = topZ + nZ * bOff;
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                BODY_MAX_X, fTopY, fTopZ,
                BODY_MAX_X, fHingeY, fHingeZ,
                BODY_MIN_X, fHingeY, fHingeZ,
                BODY_MIN_X, fTopY, fTopZ,
                CELL_WHITE_X, CELL_WHITE_Y, 0xFF3B4454, false, true);

        // Dark recessed screen area (#0F1115)
        float sOff = panelThick + 0.015f / 16.0f;
        float sx0 = 2.0f / 16.0f;
        float sx1 = 14.0f / 16.0f;
        float sh0 = 1.0f / 16.0f;
        float sh1 = 9.0f / 16.0f;
        addScreenSubQuad(builder, mq, modulesMaterial, facing, hingeY, hingeZ, sinA, cosA, nY, nZ,
                sx0, sx1, sh0, sh1, sOff, 0xFF0F1115, false);

        // Emissive Cyan display content (#22D3EE when powered/online, muted dark when off)
        float gOff = panelThick + 0.03f / 16.0f;
        int screenColor = ledLit ? UiTokens.ACCENT_CYAN : UiTokens.LED_OFF;
        addScreenSubQuad(builder, mq, modulesMaterial, facing, hingeY, hingeZ, sinA, cosA, nY, nZ,
                2.8f / 16.0f, 13.2f / 16.0f, 6.8f / 16.0f, 8.0f / 16.0f, gOff, screenColor, ledLit);
        addScreenSubQuad(builder, mq, modulesMaterial, facing, hingeY, hingeZ, sinA, cosA, nY, nZ,
                2.8f / 16.0f, 9.5f / 16.0f, 4.4f / 16.0f, 5.6f / 16.0f, gOff,
                ledLit ? 0xFF0E7490 : UiTokens.LED_OFF, ledLit);
        addScreenSubQuad(builder, mq, modulesMaterial, facing, hingeY, hingeZ, sinA, cosA, nY, nZ,
                2.8f / 16.0f, 11.2f / 16.0f, 2.2f / 16.0f, 3.2f / 16.0f, gOff,
                ledLit ? UiTokens.STATUS_EMERALD : UiTokens.LED_OFF, ledLit);
    }

    private static void addScreenSubQuad(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked modulesMaterial,
            Direction facing,
            float hingeY, float hingeZ,
            float sinA, float cosA,
            float nY, float nZ,
            float x0, float x1,
            float h0, float h1,
            float normalOff,
            int argb,
            boolean emissive
    ) {
        float y0 = hingeY + h0 * sinA + nY * normalOff;
        float z0 = hingeZ - h0 * cosA + nZ * normalOff;
        float y1 = hingeY + h1 * sinA + nY * normalOff;
        float z1 = hingeZ - h1 * cosA + nZ * normalOff;
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                x1, y1, z1,
                x1, y0, z0,
                x0, y0, z0,
                x0, y1, z1,
                CELL_WHITE_X, CELL_WHITE_Y, argb, emissive, !emissive);
    }

    private static void addRotatedLocalQuad(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked modulesMaterial,
            Direction facing,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            int cellX, int cellY,
            int argb,
            boolean emissive,
            boolean shade
    ) {
        mq.reset()
                .setSprite(modulesMaterial)
                .setColor(argb)
                .setShade(shade)
                .setAmbientOcclusion(shade)
                .setLightEmission(emissive ? 15 : 0);
        setRotatedPos(mq, 0, facing, x0, y0, z0);
        setRotatedPos(mq, 1, facing, x1, y1, z1);
        setRotatedPos(mq, 2, facing, x2, y2, z2);
        setRotatedPos(mq, 3, facing, x3, y3, z3);
        applyCellUvs(mq, cellX, cellY);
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

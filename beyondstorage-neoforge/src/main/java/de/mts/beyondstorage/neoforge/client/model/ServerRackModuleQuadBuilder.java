package de.mts.beyondstorage.neoforge.client.model;

import com.mojang.blaze3d.platform.Transparency;
import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.neoforge.blockentity.RackRenderState;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.hardware.BezelCatalog;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.client.model.quad.MutableQuad;
import org.jspecify.annotations.Nullable;

/**
 * Builds normalized {@link MutableQuad} geometry for dynamic {@code server_rack} modules using
 * the {@code 128x128} {@code block/rack_modules.png} and {@code block/rack_modules_emissive.png}
 * atlases (2 px = 1U height, 28 px active front width, legacy 16x16 cells in column 3).
 */
public final class ServerRackModuleQuadBuilder {
    private static final float ATLAS_W = 128.0f;
    private static final float ATLAS_H = 128.0f;
    private static final float UV_INSET = 0.02f;

    // Column X spans ([x0, x1) exclusive, 28 px active face width with 2 px mipmap edge repeat).
    private static final int COL0_X0 = 2, COL0_X1 = 30;
    private static final int COL1_X0 = 34, COL1_X1 = 62;
    private static final int COL2_X0 = 66, COL2_X1 = 94;
    private static final int COL3_X0 = 98, COL3_X1 = 126;

    // Vertical Y offsets inside 1..4U (28 px) and 2..4U (24 px) module/bezel groups (1 px top/bottom pad).
    private static final int[] OFFSET_1_TO_4U = {1, 5, 11, 19};
    private static final int[] OFFSET_2_TO_4U = {1, 7, 15};

    // Col 0 group bases (Y).
    private static final int BASE_STORAGE_Y = 0;
    private static final int BASE_COMPUTE_Y = 28;
    private static final int BASE_GPU_Y = 56;
    private static final int BASE_SXM_Y = 80;
    private static final int BLADE_4U_Y0 = 105, BLADE_4U_Y1 = 113;

    // Col 1 switch, router, cooling, and power Y rects.
    private static final int SWITCH_A_BASE_Y = 0;
    private static final int SWITCH_B_BASE_Y = 24;
    private static final int ROUTER_Y0 = 49, ROUTER_Y1 = 51;
    private static final int COOLING_2U_F0_Y0 = 53, COOLING_2U_F0_Y1 = 57;
    private static final int POWER_2U_Y0 = 77, POWER_2U_Y1 = 81;
    private static final int POWER_4U_Y0 = 83, POWER_4U_Y1 = 91;
    private static final int POWER_8U_Y0 = 93, POWER_8U_Y1 = 109;

    // Col 2 & Col 3 bezel group bases (Y).
    private static final int BEZEL_PROLINE_Y = 0;
    private static final int BEZEL_POWEREDGE_Y = 28;
    private static final int BEZEL_THINKSYS_Y = 56;
    private static final int BEZEL_UNIFI_ALU_Y = 84;
    private static final int BEZEL_OBSIDIAN_MESH_Y = 0;

    // Legacy 16x16 helper cells moved to Col 3 ([x0, y0, x1, y1) exclusive).
    private static final int CELL_CHASSIS_X0 = 96, CELL_CHASSIS_Y0 = 32, CELL_CHASSIS_X1 = 112, CELL_CHASSIS_Y1 = 48;
    private static final int CELL_WHITE_X0 = 112, CELL_WHITE_Y0 = 32, CELL_WHITE_X1 = 128, CELL_WHITE_Y1 = 48;
    private static final int CELL_KVM_FRONT_X0 = 96, CELL_KVM_FRONT_Y0 = 48, CELL_KVM_FRONT_X1 = 112, CELL_KVM_FRONT_Y1 = 64;
    private static final int CELL_KVM_KEYBOARD_X0 = 112, CELL_KVM_KEYBOARD_Y0 = 48, CELL_KVM_KEYBOARD_X1 = 128, CELL_KVM_KEYBOARD_Y1 = 64;

    private static final float BODY_MIN_X = 1.0f / 16.0f;
    private static final float BODY_MAX_X = 15.0f / 16.0f;
    private static final float BODY_MIN_Z = 1.0f / 16.0f;
    private static final float BODY_MAX_Z = 15.0f / 16.0f;

    // Strict anti-Z-fighting Z-staggering (depth behind front face, in block coords).
    private static final float FRONT_DEPTH = 1.00f / 16.0f;
    private static final float MODULE_EMISSIVE_DEPTH = 0.96f / 16.0f;
    private static final float LED_OVERLAY_DEPTH = 0.93f / 16.0f;
    private static final float BEZEL_DEPTH = 0.75f / 16.0f;
    private static final float BEZEL_EMISSIVE_DEPTH = 0.71f / 16.0f;

    private ServerRackModuleQuadBuilder() {
    }

    public static void appendModuleQuads(
            QuadCollection.Builder builder,
            Material.Baked modulesMaterial,
            Direction facing,
            RackRenderState.SlotVisual slot
    ) {
        appendModuleQuads(builder, modulesMaterial, null, facing, slot);
    }

    public static void appendModuleQuads(
            QuadCollection.Builder builder,
            Material.Baked modulesMaterial,
            Material.@Nullable Baked emissiveMaterial,
            Direction facing,
            RackRenderState.SlotVisual slot
    ) {
        if (slot.moduleKind() == RackModuleKind.TERMINAL) {
            appendKvmQuads(builder, modulesMaterial, emissiveMaterial, facing, slot, 0.0f);
            return;
        }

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
        int u0px;
        int v0px;
        int u1px;
        int v1px;
        int heightU = slot.heightU();
        boolean hasFrontStrip = true;

        switch (slot.moduleKind()) {
            case RackModuleKind.SERVER -> {
                switch (slot.frontVariant()) {
                    case ServerFrontVariant.COMPUTE -> {
                        int h = Math.clamp(heightU, 1, 4);
                        u0px = COL0_X0;
                        u1px = COL0_X1;
                        v0px = BASE_COMPUTE_Y + OFFSET_1_TO_4U[h - 1];
                        v1px = v0px + h * 2;
                    }
                    case ServerFrontVariant.GPU -> {
                        int h = Math.clamp(heightU, 2, 4);
                        u0px = COL0_X0;
                        u1px = COL0_X1;
                        v0px = BASE_GPU_Y + OFFSET_2_TO_4U[h - 2];
                        v1px = v0px + h * 2;
                    }
                    case ServerFrontVariant.SXM -> {
                        int h = Math.clamp(heightU, 2, 4);
                        u0px = COL0_X0;
                        u1px = COL0_X1;
                        v0px = BASE_SXM_Y + OFFSET_2_TO_4U[h - 2];
                        v1px = v0px + h * 2;
                    }
                    case ServerFrontVariant.BLADE -> {
                        u0px = COL0_X0;
                        u1px = COL0_X1;
                        v0px = BLADE_4U_Y0;
                        v1px = BLADE_4U_Y1;
                    }
                    default -> {
                        int h = Math.clamp(heightU, 1, 4);
                        u0px = COL0_X0;
                        u1px = COL0_X1;
                        v0px = BASE_STORAGE_Y + OFFSET_1_TO_4U[h - 1];
                        v1px = v0px + h * 2;
                    }
                }
            }
            case RackModuleKind.SWITCH -> {
                int tier = slot.switchTier();
                if (tier < 1 || tier > 6) {
                    tier = 1;
                }
                u0px = COL1_X0;
                u1px = COL1_X1;
                int baseY = (slot.switchVariant() == RackRenderState.SWITCH_B) ? SWITCH_B_BASE_Y : SWITCH_A_BASE_Y;
                v0px = baseY + (tier - 1) * 4 + 1;
                v1px = v0px + 2;
            }
            case RackModuleKind.ROUTER -> {
                u0px = COL1_X0;
                u1px = COL1_X1;
                v0px = ROUTER_Y0;
                v1px = ROUTER_Y1;
            }
            case RackModuleKind.COOLING -> {
                u0px = COL1_X0;
                u1px = COL1_X1;
                v0px = COOLING_2U_F0_Y0;
                v1px = COOLING_2U_F0_Y1;
            }
            case RackModuleKind.POWER -> {
                u0px = COL1_X0;
                u1px = COL1_X1;
                if (heightU < 4) {
                    v0px = POWER_2U_Y0;
                    v1px = POWER_2U_Y1;
                } else if (heightU < 8) {
                    v0px = POWER_4U_Y0;
                    v1px = POWER_4U_Y1;
                } else {
                    v0px = POWER_8U_Y0;
                    v1px = POWER_8U_Y1;
                }
            }
            default -> {
                u0px = CELL_CHASSIS_X0;
                v0px = CELL_CHASSIS_Y0;
                u1px = CELL_CHASSIS_X1;
                v1px = CELL_CHASSIS_Y1;
                hasFrontStrip = false;
            }
        }

        // Layer 1: Opaque module frontplate (depth 1.00 px).
        addSpriteFrontQuad(builder, mq, modulesMaterial, Transparency.NONE, facing,
                BODY_MIN_X, y0, BODY_MAX_X, y1, FRONT_DEPTH, u0px, v0px, u1px, v1px, 0xFFFFFFFF, false);

        int ledColor = colorForLed(slot.ledState());
        boolean ledLit = slot.ledState() != RackRenderState.LED_OFF;

        // Layer 2: Emissive module atlas overlay (depth 0.96 px, cutout, fullbright).
        if (ledLit && emissiveMaterial != null && hasFrontStrip) {
            addSpriteFrontQuad(builder, mq, emissiveMaterial, Transparency.TRANSPARENT, facing,
                    BODY_MIN_X, y0, BODY_MAX_X, y1, MODULE_EMISSIVE_DEPTH, u0px, v0px, u1px, v1px, 0xFFFFFFFF, true);
        }

        // Layer 3: Dynamic LED/bar micro-quads mapped onto the front bezel (depth 0.93 px).
        float hNorm = y1 - y0;

        switch (slot.moduleKind()) {
            case RackModuleKind.SERVER -> {
                switch (slot.frontVariant()) {
                    case ServerFrontVariant.GPU -> {
                        if (ledLit) {
                            // Horizontal emissive cyan strip across GPU air intakes.
                            addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                                    1.0f, 0.44f, 13.0f, 0.56f, UiTokens.ACCENT_CYAN, true);
                        }
                        addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                                12.2f, 0.72f, 13.3f, 0.88f, ledColor, ledLit);
                    }
                    case ServerFrontVariant.SXM -> {
                        // Vertical bank of 4 GPU LEDs on right side.
                        for (int i = 0; i < 4; i++) {
                            float b = 0.16f + i * 0.20f;
                            addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                                    12.2f, b, 13.2f, b + 0.12f, ledColor, ledLit);
                        }
                    }
                    case ServerFrontVariant.BLADE -> {
                        // 4 top blade status LEDs (one per 3 px blade).
                        float[] bladeLedLeft = {0.9f, 4.4f, 7.9f, 11.4f};
                        for (float bl : bladeLedLeft) {
                            addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                                    bl, 0.74f, bl + 1.0f, 0.88f, ledColor, ledLit);
                        }
                    }
                    case ServerFrontVariant.COMPUTE -> {
                        // Vertical load bar proportional to fillRatio + status LED.
                        addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                                11.7f, 0.72f, 12.8f, 0.88f, ledColor, ledLit);
                        if (ledLit && slot.fillRatio() > 0.0f) {
                            float barTop = 0.12f + 0.76f * Math.max(0.1f, slot.fillRatio());
                            addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                                    9.8f, 0.12f, 11.0f, barTop, UiTokens.ACCENT_CYAN, true);
                        }
                    }
                    default -> addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                            11.5f, 0.68f, 12.8f, 0.86f, ledColor, ledLit);
                }
            }
            case RackModuleKind.SWITCH -> {
                // 1 px T1..T6 tier accent strip on left bezel.
                addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                        0.0f, 0.08f, 0.9f, 0.92f, slot.tierAccentArgb(), ledLit);
                // Status LED on right bezel.
                addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                        12.4f, 0.66f, 13.5f, 0.86f, ledColor, ledLit);
            }
            case RackModuleKind.ROUTER -> {
                // WAN amber port LED (left) + LAN cyan port LED (right).
                addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                        1.7f, 0.38f, 2.7f, 0.62f, ledLit ? UiTokens.STATUS_AMBER : UiTokens.LED_OFF, ledLit);
                addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                        11.3f, 0.38f, 12.3f, 0.62f, ledLit ? UiTokens.ACCENT_CYAN : UiTokens.LED_OFF, ledLit);
            }
            case RackModuleKind.COOLING -> {
                // RPM status LED on right side of the 3-fan grille.
                addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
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
                    addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                            10.6f, 0.12f, 12.9f, barTop, barColor, true);
                } else {
                    addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                            10.6f, 0.12f, 12.9f, 0.20f, UiTokens.STATUS_CRIMSON, false);
                }
            }
            default -> {
            }
        }

        // Layers 4 & 5: Optional cosmetic server front bezel overlay + emissive layer.
        if (slot.moduleKind() == RackModuleKind.SERVER && slot.bezelKind() != BezelCatalog.NONE && heightU >= 1) {
            int bu0;
            int bu1;
            int bBaseY;
            boolean validBezel = true;
            switch (slot.bezelKind()) {
                case BezelCatalog.PROLINE -> {
                    bu0 = COL2_X0;
                    bu1 = COL2_X1;
                    bBaseY = BEZEL_PROLINE_Y;
                }
                case BezelCatalog.POWEREDGE -> {
                    bu0 = COL2_X0;
                    bu1 = COL2_X1;
                    bBaseY = BEZEL_POWEREDGE_Y;
                }
                case BezelCatalog.THINKSYS -> {
                    bu0 = COL2_X0;
                    bu1 = COL2_X1;
                    bBaseY = BEZEL_THINKSYS_Y;
                }
                case BezelCatalog.UNIFI_ALU -> {
                    bu0 = COL2_X0;
                    bu1 = COL2_X1;
                    bBaseY = BEZEL_UNIFI_ALU_Y;
                }
                case BezelCatalog.OBSIDIAN_MESH -> {
                    bu0 = COL3_X0;
                    bu1 = COL3_X1;
                    bBaseY = BEZEL_OBSIDIAN_MESH_Y;
                }
                default -> {
                    bu0 = 0;
                    bu1 = 0;
                    bBaseY = 0;
                    validBezel = false;
                }
            }
            if (validBezel) {
                int bh = Math.clamp(heightU, 1, 4);
                int bv0 = bBaseY + OFFSET_1_TO_4U[bh - 1];
                int bv1 = bv0 + bh * 2;
                // Layer 4: Shaded cutout bezel overlay (depth 0.75 px).
                addSpriteFrontQuad(builder, mq, modulesMaterial, Transparency.TRANSPARENT, facing,
                        BODY_MIN_X, y0, BODY_MAX_X, y1, BEZEL_DEPTH, bu0, bv0, bu1, bv1, 0xFFFFFFFF, false);
                // Layer 5: Fullbright cutout bezel emissive overlay (depth 0.71 px).
                if (ledLit && emissiveMaterial != null) {
                    addSpriteFrontQuad(builder, mq, emissiveMaterial, Transparency.TRANSPARENT, facing,
                            BODY_MIN_X, y0, BODY_MAX_X, y1, BEZEL_EMISSIVE_DEPTH, bu0, bv0, bu1, bv1, 0xFFFFFFFF, true);
                }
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
        appendKvmQuads(builder, modulesMaterial, null, facing, slot, deployProgress);
    }

    public static void appendKvmQuads(
            QuadCollection.Builder builder,
            Material.Baked modulesMaterial,
            Material.@Nullable Baked emissiveMaterial,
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
            addSpriteFrontQuad(builder, mq, modulesMaterial, Transparency.NONE, facing,
                    BODY_MIN_X, y0, BODY_MAX_X, y1, FRONT_DEPTH,
                    CELL_KVM_FRONT_X0, CELL_KVM_FRONT_Y0, CELL_KVM_FRONT_X1, CELL_KVM_FRONT_Y1,
                    0xFFFFFFFF, false);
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
        // Top face = keyboard deck texture (112, 48)..(128, 64)
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                BODY_MIN_X, drawerTopY, drawerFrontZ,
                BODY_MIN_X, drawerTopY, drawerBackZ,
                BODY_MAX_X, drawerTopY, drawerBackZ,
                BODY_MAX_X, drawerTopY, drawerFrontZ,
                CELL_KVM_KEYBOARD_X0, CELL_KVM_KEYBOARD_Y0, CELL_KVM_KEYBOARD_X1, CELL_KVM_KEYBOARD_Y1,
                0xFFFFFFFF, false, true);
        // Bottom face
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                BODY_MIN_X, y0, drawerBackZ,
                BODY_MIN_X, y0, drawerFrontZ,
                BODY_MAX_X, y0, drawerFrontZ,
                BODY_MAX_X, y0, drawerBackZ,
                CELL_CHASSIS_X0, CELL_CHASSIS_Y0, CELL_CHASSIS_X1, CELL_CHASSIS_Y1,
                0xFFFFFFFF, false, true);
        // Front face (pull handle bezel)
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                BODY_MAX_X, drawerTopY, drawerFrontZ,
                BODY_MAX_X, y0, drawerFrontZ,
                BODY_MIN_X, y0, drawerFrontZ,
                BODY_MIN_X, drawerTopY, drawerFrontZ,
                CELL_KVM_FRONT_X0, CELL_KVM_FRONT_Y0, CELL_KVM_FRONT_X1, CELL_KVM_FRONT_Y1,
                0xFFFFFFFF, false, true);
        // Side faces of drawer
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                BODY_MIN_X, drawerTopY, drawerFrontZ,
                BODY_MIN_X, y0, drawerFrontZ,
                BODY_MIN_X, y0, drawerBackZ,
                BODY_MIN_X, drawerTopY, drawerBackZ,
                CELL_CHASSIS_X0, CELL_CHASSIS_Y0, CELL_CHASSIS_X1, CELL_CHASSIS_Y1,
                0xFFFFFFFF, false, true);
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                BODY_MAX_X, drawerTopY, drawerBackZ,
                BODY_MAX_X, y0, drawerBackZ,
                BODY_MAX_X, y0, drawerFrontZ,
                BODY_MAX_X, drawerTopY, drawerFrontZ,
                CELL_CHASSIS_X0, CELL_CHASSIS_Y0, CELL_CHASSIS_X1, CELL_CHASSIS_Y1,
                0xFFFFFFFF, false, true);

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
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1,
                0xFF3B4454, false, true);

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
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1,
                0xFF3B4454, false, true);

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
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1,
                argb, emissive, !emissive);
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
            float u0px, float v0px, float u1px, float v1px,
            int argb,
            boolean emissive,
            boolean shade
    ) {
        mq.reset()
                .setSprite(modulesMaterial, Transparency.NONE)
                .setColor(argb)
                .setShade(shade)
                .setAmbientOcclusion(shade)
                .setLightEmission(emissive ? 15 : 0);
        setRotatedPos(mq, 0, facing, x0, y0, z0);
        setRotatedPos(mq, 1, facing, x1, y1, z1);
        setRotatedPos(mq, 2, facing, x2, y2, z2);
        setRotatedPos(mq, 3, facing, x3, y3, z3);
        applyAtlasPxUvs(mq, u0px, v0px, u1px, v1px);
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
                .setSprite(modulesMaterial, Transparency.NONE)
                .setCubeFace(dir, x0, y0, z0, x1, y1, z1)
                .setColor(0xFFFFFFFF)
                .setShade(true)
                .setAmbientOcclusion(true);
        applyAtlasPxUvs(mq, CELL_CHASSIS_X0, CELL_CHASSIS_Y0, CELL_CHASSIS_X1, CELL_CHASSIS_Y1);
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
        addSpriteFrontQuad(builder, mq, modulesMaterial, Transparency.NONE, facing,
                left, bottom, right, top, LED_OVERLAY_DEPTH,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1, argb, emissive);
    }

    private static void addSpriteFrontQuad(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked material,
            Transparency transparency,
            Direction facing,
            float left,
            float bottom,
            float right,
            float top,
            float depth,
            float u0px,
            float v0px,
            float u1px,
            float v1px,
            int argb,
            boolean emissive
    ) {
        mq.reset()
                .setSprite(material, transparency)
                .setCubeFaceFromSpriteCoords(facing, left, bottom, right, top, depth)
                .setColor(argb)
                .setShade(!emissive)
                .setAmbientOcclusion(!emissive)
                .setLightEmission(emissive ? 15 : 0);
        applyAtlasPxUvs(mq, u0px, v0px, u1px, v1px);
        mq.recomputeNormals(false);
        builder.addUnculledFace(mq.toBakedQuad());
    }

    private static void applyAtlasPxUvs(MutableQuad mq, float u0px, float v0px, float u1px, float v1px) {
        float u0 = (u0px + UV_INSET) / ATLAS_W;
        float u1 = (u1px - UV_INSET) / ATLAS_W;
        float v0 = (v0px + UV_INSET) / ATLAS_H;
        float v1 = (v1px - UV_INSET) / ATLAS_H;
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

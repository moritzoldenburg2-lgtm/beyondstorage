package de.mts.beyondstorage.neoforge.client.model;

import com.mojang.blaze3d.platform.Transparency;
import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.neoforge.block.RackStackPart;
import de.mts.beyondstorage.neoforge.blockentity.RackRenderState;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.hardware.BezelCatalog;
import de.mts.beyondstorage.neoforge.runtime.KvmAnimationLogic;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.client.model.quad.MutableQuad;
import org.jspecify.annotations.Nullable;

/**
 * Builds normalized {@link MutableQuad} geometry for dynamic {@code server_rack} modules using
 * the {@code 256x128} {@code block/rack_modules.png} and {@code block/rack_modules_emissive.png}
 * atlases (2 px = 1U height, 28 px active front width, legacy 16x16 cells in column 3).
 *
 * <p>Supports aligned dynamic LED/status/UPS overlays, true 3D extruded bezels for all 10
 * {@link BezelCatalog} designs, and the overhauled 2-phase 3D KVM console.
 */
public final class ServerRackModuleQuadBuilder {
    public static final float ATLAS_W = 256.0f;
    public static final float ATLAS_H = 128.0f;
    private static final float UV_INSET = 0.02f;

    // Column X spans ([x0, x1) exclusive, 28 px active face width with 2 px mipmap edge repeat).
    private static final int COL0_X0 = 2, COL0_X1 = 30;
    private static final int COL1_X0 = 34, COL1_X1 = 62;
    private static final int COL2_X0 = 66, COL2_X1 = 94;
    private static final int COL3_X0 = 98, COL3_X1 = 126;
    private static final int COL4_X0 = 130, COL4_X1 = 158;
    private static final int COL5_X0 = 162, COL5_X1 = 190;
    // Branded switch/router columns matching Switch3dTextureDrawer (x=194..222 and x=226..254).
    private static final int COL6_X0 = 194, COL6_X1 = 222;
    private static final int COL7_X0 = 226, COL7_X1 = 254;
    private static final int[] COL6_1U_Y = {1, 5, 9, 13, 17, 21, 25, 29};
    private static final int[] COL6_2U_Y = {36, 42, 48, 54, 60, 66};
    private static final int[] COL7_4U_Y = {2, 12, 22, 32};
    private static final int[] COL7_8U_Y = {44, 62, 80, 98};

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
    // Col 5 power extensions below Apple Xserve (Y=0..27).
    private static final int POWER_16U_Y0 = 30, POWER_16U_Y1 = 62;
    private static final int POWER_CREATIVE_8U_Y0 = 66, POWER_CREATIVE_8U_Y1 = 82;

    // Col 2..5 bezel group bases (Y).
    private static final int BEZEL_PROLINE_Y = 0;
    private static final int BEZEL_POWEREDGE_Y = 28;
    private static final int BEZEL_THINKSYS_Y = 56;
    private static final int BEZEL_UNIFI_ALU_Y = 84;
    private static final int BEZEL_OBSIDIAN_MESH_Y = 0;
    private static final int BEZEL_SUPERMICRO_Y = 0;
    private static final int BEZEL_CISCO_UCS_Y = 28;
    private static final int BEZEL_FUJITSU_PRIMERGY_Y = 56;
    private static final int BEZEL_IBM_POWER_Y = 84;
    private static final int BEZEL_APPLE_XSERVE_Y = 0;

    // Legacy 16x16 helper cells in Col 3 ([x0, y0, x1, y1) exclusive).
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
    private static final float LED_OVERLAY_FILL_DEPTH = 0.91f / 16.0f;
    private static final float BEZEL_FRONT_DEPTH = 0.55f / 16.0f;
    private static final float BEZEL_BACK_DEPTH = 0.95f / 16.0f;
    private static final float BEZEL_EAR_DEPTH = 0.25f / 16.0f;
    private static final float BEZEL_RELIEF_DEPTH = 0.30f / 16.0f;
    private static final float BEZEL_EMISSIVE_DEPTH = BEZEL_FRONT_DEPTH - 0.003f;

    public static final float FRONT_ATLAS_W = 64.0f;
    public static final float FRONT_ATLAS_H = 64.0f;
    private static final int FRONT_COL_A_X0 = 2, FRONT_COL_A_X1 = 30;
    private static final int FRONT_COL_B_X0 = 34, FRONT_COL_B_X1 = 62;
    private static final int FRONT_BLANK_Y0 = 1, FRONT_BLANK_Y1 = 3;
    private static final int FRONT_BAY_LFF_Y0 = 5, FRONT_BAY_LFF_Y1 = 7;
    private static final int FRONT_BAY_SFF_Y0 = 9, FRONT_BAY_SFF_Y1 = 11;
    private static final int FRONT_BAY_NVME_Y0 = 13, FRONT_BAY_NVME_Y1 = 15;
    private static final int FRONT_FAN_1U_Y0 = 17, FRONT_FAN_1U_Y1 = 19;
    private static final int FRONT_FAN_2U_Y0 = 21, FRONT_FAN_2U_Y1 = 25;
    private static final int FRONT_FAN_3U_Y0 = 27, FRONT_FAN_3U_Y1 = 33;
    private static final int FRONT_FAN_4U_Y0 = 35, FRONT_FAN_4U_Y1 = 43;

    private ServerRackModuleQuadBuilder() {
    }

    private static float clampModuleBottomY(RackStackPart stackPart, int baseU, float y0) {
        if ((stackPart == RackStackPart.SINGLE || stackPart == RackStackPart.BOTTOM) && baseU == 0) {
            return Math.max(y0, 0.28f / 16.0f);
        }
        return y0;
    }

    private static float clampModuleTopY(RackStackPart stackPart, int baseU, int heightU, float y1) {
        if ((stackPart == RackStackPart.SINGLE || stackPart == RackStackPart.TOP) && baseU + heightU == 16) {
            return Math.min(y1, 15.72f / 16.0f);
        }
        return y1;
    }

    public static void appendModuleQuads(
            QuadCollection.Builder builder,
            Material.Baked modulesMaterial,
            Direction facing,
            RackRenderState.SlotVisual slot
    ) {
        appendModuleQuads(builder, modulesMaterial, null, null, true, facing, RackStackPart.MIDDLE, slot);
    }

    public static void appendModuleQuads(
            QuadCollection.Builder builder,
            Material.Baked modulesMaterial,
            Material.@Nullable Baked emissiveMaterial,
            Direction facing,
            RackRenderState.SlotVisual slot
    ) {
        appendModuleQuads(builder, modulesMaterial, emissiveMaterial, null, true, facing, RackStackPart.MIDDLE, slot);
    }

    public static void appendModuleQuads(
            QuadCollection.Builder builder,
            Material.Baked modulesMaterial,
            Material.@Nullable Baked emissiveMaterial,
            Material.@Nullable Baked frontModulesMaterial,
            boolean powered,
            Direction facing,
            RackRenderState.SlotVisual slot
    ) {
        appendModuleQuads(builder, modulesMaterial, emissiveMaterial, frontModulesMaterial, powered, facing, RackStackPart.MIDDLE, slot);
    }

    public static void appendModuleQuads(
            QuadCollection.Builder builder,
            Material.Baked modulesMaterial,
            Material.@Nullable Baked emissiveMaterial,
            Material.@Nullable Baked frontModulesMaterial,
            boolean powered,
            Direction facing,
            RackStackPart stackPart,
            RackRenderState.SlotVisual slot
    ) {
        if (slot.moduleKind() == RackModuleKind.TERMINAL) {
            appendKvmQuads(builder, modulesMaterial, emissiveMaterial, facing, stackPart, slot, KvmAnimationLogic.RETRACTED);
            return;
        }

        MutableQuad mq = new MutableQuad();
        float y0 = clampModuleBottomY(stackPart, slot.baseU(), slot.baseU() / 16.0f);
        float y1 = clampModuleTopY(stackPart, slot.baseU(), slot.heightU(), (slot.baseU() + slot.heightU()) / 16.0f);

        boolean modularFrontServer = slot.moduleKind() == RackModuleKind.SERVER
                && slot.frontVariant() != ServerFrontVariant.SXM
                && slot.frontVariant() != ServerFrontVariant.BLADE;

        // Open pull-out storage drawer: render hollow dark rack bay interior + telescoping rails (no bezel).
        if (modularFrontServer && slot.drawerOpen()) {
            appendHollowOpenBayQuads(builder, mq, modulesMaterial, facing, y0, y1);
            return;
        }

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
        boolean usedStitchedFront = modularFrontServer
                && frontModulesMaterial != null
                && !slot.frontModuleKinds().isEmpty();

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
                byte brandStyle = slot.brandStyle();
                if (brandStyle > 0) {
                    if (heightU >= 8) {
                        u0px = COL7_X0;
                        u1px = COL7_X1;
                        v0px = brand8uY(brandStyle);
                        v1px = v0px + 16;
                    } else if (heightU >= 4) {
                        u0px = COL7_X0;
                        u1px = COL7_X1;
                        v0px = brand4uY(brandStyle);
                        v1px = v0px + 8;
                    } else if (heightU >= 2) {
                        u0px = COL6_X0;
                        u1px = COL6_X1;
                        v0px = brand2uY(brandStyle);
                        v1px = v0px + 4;
                    } else {
                        u0px = COL6_X0;
                        u1px = COL6_X1;
                        v0px = COL6_1U_Y[Math.clamp(brandStyle - 1, 0, COL6_1U_Y.length - 1)];
                        v1px = v0px + 2;
                    }
                } else {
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
            }
            case RackModuleKind.ROUTER -> {
                byte brandStyle = slot.brandStyle();
                if (brandStyle > 0) {
                    if (heightU >= 8) {
                        u0px = COL7_X0;
                        u1px = COL7_X1;
                        v0px = brand8uY(brandStyle);
                        v1px = v0px + 16;
                    } else if (heightU >= 4) {
                        u0px = COL7_X0;
                        u1px = COL7_X1;
                        v0px = brand4uY(brandStyle);
                        v1px = v0px + 8;
                    } else if (heightU >= 2) {
                        u0px = COL6_X0;
                        u1px = COL6_X1;
                        v0px = brand2uY(brandStyle);
                        v1px = v0px + 4;
                    } else {
                        u0px = COL6_X0;
                        u1px = COL6_X1;
                        v0px = COL6_1U_Y[Math.clamp(brandStyle - 1, 0, COL6_1U_Y.length - 1)];
                        v1px = v0px + 2;
                    }
                } else {
                    u0px = COL1_X0;
                    u1px = COL1_X1;
                    v0px = ROUTER_Y0;
                    v1px = ROUTER_Y1;
                }
            }
            case RackModuleKind.COOLING -> {
                u0px = COL1_X0;
                u1px = COL1_X1;
                v0px = COOLING_2U_F0_Y0;
                v1px = COOLING_2U_F0_Y1;
            }
            case RackModuleKind.POWER -> {
                if (slot.creativePower()) {
                    u0px = COL5_X0;
                    u1px = COL5_X1;
                    v0px = POWER_CREATIVE_8U_Y0;
                    v1px = POWER_CREATIVE_8U_Y1;
                } else if (heightU >= 16) {
                    u0px = COL5_X0;
                    u1px = COL5_X1;
                    v0px = POWER_16U_Y0;
                    v1px = POWER_16U_Y1;
                } else {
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
        if (usedStitchedFront) {
            appendFrontModuleStripQuads(
                    builder, mq, frontModulesMaterial, facing,
                    y0, heightU, slot.frontModuleKinds(), powered, FRONT_DEPTH
            );
        } else {
            addSpriteFrontQuad(builder, mq, modulesMaterial, Transparency.NONE, facing,
                    BODY_MIN_X, y0, BODY_MAX_X, y1, FRONT_DEPTH, u0px, v0px, u1px, v1px, 0xFFFFFFFF, false);
        }

        int ledColor = colorForLed(slot.ledState());
        boolean ledLit = slot.ledState() != RackRenderState.LED_OFF;

        // Layer 2: Emissive module atlas overlay (depth 0.96 px, cutout, fullbright).
        if (ledLit && emissiveMaterial != null && hasFrontStrip && !usedStitchedFront) {
            addSpriteFrontQuad(builder, mq, emissiveMaterial, Transparency.TRANSPARENT, facing,
                    BODY_MIN_X, y0, BODY_MAX_X, y1, MODULE_EMISSIVE_DEPTH, u0px, v0px, u1px, v1px, 0xFFFFFFFF, true);
        }

        // Layer 3: Aligned dynamic LED/bar micro-quads mapped onto the 28-px atlas (localBlockPx = atlasX * 0.5).
        float hNorm = y1 - y0;
        float topRowBot = 1.0f - (1.45f / Math.max(2.0f, heightU * 2.0f));
        float topRowTop = 1.0f - (0.35f / Math.max(2.0f, heightU * 2.0f));

        switch (slot.moduleKind()) {
            case RackModuleKind.SERVER -> {
                // Primary top-row power/thermal LED aligned to X_local_atlas = 26..27 (13.0..13.75 block px),
                // shining cleanly through the top-row alpha cutout of all 10 bezels.
                addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                        13.0f, topRowBot, 13.75f, topRowTop, ledColor, ledLit);

                switch (slot.frontVariant()) {
                    case ServerFrontVariant.GPU -> {
                        if (ledLit) {
                            // Subtle horizontal emissive cyan strip across GPU air intakes.
                            addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                                    1.2f, 0.44f, 12.2f, 0.54f, UiTokens.ACCENT_CYAN, true);
                        }
                    }
                    case ServerFrontVariant.SXM -> {
                        // Symmetric per-U node status LEDs at X_local_atlas = 22.4..24.0.
                        int rows = Math.max(1, heightU);
                        for (int i = 0; i < rows; i++) {
                            float rowBot = (i + 0.30f) / rows;
                            float rowTop = (i + 0.70f) / rows;
                            addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                                    11.2f, rowBot, 12.0f, rowTop, ledColor, ledLit);
                        }
                    }
                    case ServerFrontVariant.BLADE -> {
                        // 4 symmetric top blade LEDs (one per vertical blade).
                        float[] bladeLedLeft = {1.25f, 4.75f, 8.25f, 11.75f};
                        for (float bl : bladeLedLeft) {
                            addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                                    bl, topRowBot, bl + 0.8f, topRowTop, ledColor, ledLit);
                        }
                    }
                    case ServerFrontVariant.COMPUTE -> {
                        // Narrow vertical load indicator at X_local_atlas = 22..24 (11.0..12.0 block px).
                        float pad = 1.0f / Math.max(2.0f, heightU * 2.0f);
                        addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                                11.0f, pad, 12.0f, 1.0f - pad, UiTokens.LED_OFF, false);
                        if (ledLit && slot.fillRatio() > 0.0f) {
                            float span = 1.0f - 2.0f * pad;
                            float barTop = pad + span * Math.clamp(slot.fillRatio(), 0.1f, 1.0f);
                            addOverlayAtDepth(builder, mq, modulesMaterial, facing, y0, hNorm,
                                    11.0f, pad, 12.0f, barTop, LED_OVERLAY_FILL_DEPTH, UiTokens.ACCENT_CYAN, true);
                        }
                    }
                    default -> {
                    }
                }
            }
            case RackModuleKind.SWITCH -> {
                if (slot.brandStyle() > 0) {
                    // Right-end status LED aligned to reserved cavity X_local_atlas = 26..27.
                    addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                            13.0f, topRowBot, 13.75f, topRowTop, ledColor, ledLit);
                } else {
                    // Subtle left 1-px tier accent stripe.
                    addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                            0.0f, 0.08f, 0.45f, 0.92f, slot.tierAccentArgb(), ledLit);
                    // Right-end status LED aligned to X_local_atlas = 26..27 (13.0..13.75 block px).
                    addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                            13.0f, 0.28f, 13.75f, 0.72f, ledColor, ledLit);
                }
            }
            case RackModuleKind.ROUTER -> {
                if (slot.brandStyle() > 0) {
                    // Live status LED inside reserved top-right cutout X_local_atlas = 26..27.
                    addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                            13.0f, topRowBot, 13.75f, topRowTop, ledColor, ledLit);
                } else {
                    // WAN amber port LED left (X_local_atlas = 3..5) + LAN cyan/crimson port LED right (23..25).
                    addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                            1.5f, 0.30f, 2.5f, 0.70f, ledLit ? UiTokens.STATUS_AMBER : UiTokens.LED_OFF, ledLit);
                    int lanColor = !ledLit
                            ? UiTokens.LED_OFF
                            : (slot.ledState() == RackRenderState.LED_CRIMSON ? UiTokens.STATUS_CRIMSON : UiTokens.ACCENT_CYAN);
                    addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                            11.5f, 0.30f, 12.5f, 0.70f, lanColor, ledLit);
                }
            }
            case RackModuleKind.COOLING -> {
                // RPM status LED aligned at right bezel.
                addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                        13.0f, topRowBot, 13.75f, topRowTop, ledColor, ledLit);
            }
            case RackModuleKind.POWER -> {
                // Vertical segmented charge bar aligned strictly to X_local_atlas = 23..26 (11.5..13.0 block px).
                float vPad = 1.0f / Math.max(4.0f, heightU * 2.0f);
                float usable = Math.max(0.1f, 1.0f - 2.0f * vPad);
                // Always render dark cavity background first (no false glow at 0% / unpowered).
                addOverlay(builder, mq, modulesMaterial, facing, y0, hNorm,
                        11.5f, vPad, 13.0f, 1.0f - vPad, UiTokens.LED_OFF, false);

                if (slot.creativePower()) {
                    int totalSegments = Math.max(4, heightU);
                    float segStep = usable / totalSegments;
                    float segGap = segStep * 0.14f;
                    for (int s = 0; s < totalSegments; s++) {
                        float sb = vPad + s * segStep + segGap * 0.5f;
                        float st = vPad + (s + 1) * segStep - segGap * 0.5f;
                        int segColor = (s % 2 == 0) ? UiTokens.CREATIVE_VIOLET : UiTokens.CREATIVE_ROSE;
                        if (st > sb) {
                            addOverlayAtDepth(builder, mq, modulesMaterial, facing, y0, hNorm,
                                    11.5f, sb, 13.0f, st, LED_OVERLAY_FILL_DEPTH, segColor, true);
                        }
                    }
                    addOverlayAtDepth(builder, mq, modulesMaterial, facing, y0, hNorm,
                            13.1f, topRowBot, 13.7f, topRowTop, LED_OVERLAY_FILL_DEPTH, UiTokens.CREATIVE_ROSE, true);
                } else {
                    float fill = Math.clamp(slot.fillRatio(), 0.0f, 1.0f);
                    if (ledLit && fill > 0.0f) {
                        int barColor = (fill > 0.50f)
                                ? UiTokens.STATUS_EMERALD
                                : (fill >= 0.15f ? UiTokens.STATUS_AMBER : UiTokens.STATUS_CRIMSON);
                        int totalSegments = Math.max(3, heightU);
                        int litSegments = Math.max(1, (int) Math.ceil(fill * totalSegments));
                        float segStep = usable / totalSegments;
                        float segGap = segStep * 0.18f;
                        for (int s = 0; s < litSegments; s++) {
                            float sb = vPad + s * segStep + segGap * 0.5f;
                            float st = vPad + (s + 1) * segStep - segGap * 0.5f;
                            if (st > sb) {
                                addOverlayAtDepth(builder, mq, modulesMaterial, facing, y0, hNorm,
                                        11.5f, sb, 13.0f, st, LED_OVERLAY_FILL_DEPTH, barColor, true);
                            }
                        }
                    }
                    // Extra 1-px amber top-right discharging LED when the network is draining UPS.
                    if (slot.ledState() == RackRenderState.LED_AMBER) {
                        addOverlayAtDepth(builder, mq, modulesMaterial, facing, y0, hNorm,
                                13.1f, topRowBot, 13.7f, topRowTop, LED_OVERLAY_FILL_DEPTH, UiTokens.STATUS_AMBER, true);
                    }
                }
            }
            default -> {
            }
        }

        // Layers 4 & 5: True 3D extruded cosmetic server front bezel + anti-Z-fighting emissive layer.
        if (slot.moduleKind() == RackModuleKind.SERVER && slot.bezelKind() != BezelCatalog.NONE && heightU >= 1) {
            append3dBezelQuads(builder, mq, modulesMaterial, emissiveMaterial, facing, y0, y1, heightU, slot.bezelKind(), ledLit);
        }
    }

    public static void append3dBezelQuads(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked modulesMaterial,
            Material.@Nullable Baked emissiveMaterial,
            Direction facing,
            float y0,
            float y1,
            int heightU,
            byte bezelKind,
            boolean ledLit
    ) {
        append3dBezelQuads(builder, mq, modulesMaterial, emissiveMaterial, facing, y0, y1, heightU, bezelKind, ledLit, 0.0f);
    }

    public static void append3dBezelQuads(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked modulesMaterial,
            Material.@Nullable Baked emissiveMaterial,
            Direction facing,
            float y0,
            float y1,
            int heightU,
            byte bezelKind,
            boolean ledLit,
            float zShift
    ) {
        float bezelFrontDepth = BEZEL_FRONT_DEPTH + zShift;
        float bezelBackDepth = BEZEL_BACK_DEPTH + zShift;
        float bezelEarDepth = BEZEL_EAR_DEPTH + zShift;
        float bezelReliefDepth = BEZEL_RELIEF_DEPTH + zShift;
        float bezelEmissiveDepth = BEZEL_EMISSIVE_DEPTH + zShift;
        int bu0;
        int bu1;
        int bBaseY;
        int rimColor;
        int reliefColor;
        switch (bezelKind) {
            case BezelCatalog.PROLINE -> {
                bu0 = COL2_X0; bu1 = COL2_X1; bBaseY = BEZEL_PROLINE_Y;
                rimColor = 0xFF232934; reliefColor = 0xFF10B981;
            }
            case BezelCatalog.POWEREDGE -> {
                bu0 = COL2_X0; bu1 = COL2_X1; bBaseY = BEZEL_POWEREDGE_Y;
                rimColor = 0xFF1E242E; reliefColor = 0xFF94A3B8;
            }
            case BezelCatalog.THINKSYS -> {
                bu0 = COL2_X0; bu1 = COL2_X1; bBaseY = BEZEL_THINKSYS_Y;
                rimColor = 0xFF1A1E26; reliefColor = 0xFFDC2626;
            }
            case BezelCatalog.UNIFI_ALU -> {
                bu0 = COL2_X0; bu1 = COL2_X1; bBaseY = BEZEL_UNIFI_ALU_Y;
                rimColor = 0xFFB8C2D0; reliefColor = 0xFFE8EEF5;
            }
            case BezelCatalog.OBSIDIAN_MESH -> {
                bu0 = COL3_X0; bu1 = COL3_X1; bBaseY = BEZEL_OBSIDIAN_MESH_Y;
                rimColor = 0xFF0E1117; reliefColor = 0xFF232934;
            }
            case BezelCatalog.SUPERMICRO -> {
                bu0 = COL4_X0; bu1 = COL4_X1; bBaseY = BEZEL_SUPERMICRO_Y;
                rimColor = 0xFF151920; reliefColor = 0xFFDC2626;
            }
            case BezelCatalog.CISCO_UCS -> {
                bu0 = COL4_X0; bu1 = COL4_X1; bBaseY = BEZEL_CISCO_UCS_Y;
                rimColor = 0xFF475569; reliefColor = 0xFF94A3B8;
            }
            case BezelCatalog.FUJITSU_PRIMERGY -> {
                bu0 = COL4_X0; bu1 = COL4_X1; bBaseY = BEZEL_FUJITSU_PRIMERGY_Y;
                rimColor = 0xFF232934; reliefColor = 0xFFDC2626;
            }
            case BezelCatalog.IBM_POWER -> {
                bu0 = COL4_X0; bu1 = COL4_X1; bBaseY = BEZEL_IBM_POWER_Y;
                rimColor = 0xFF1A1E26; reliefColor = 0xFF2563EB;
            }
            case BezelCatalog.APPLE_XSERVE -> {
                bu0 = COL5_X0; bu1 = COL5_X1; bBaseY = BEZEL_APPLE_XSERVE_Y;
                rimColor = 0xFFC5CED9; reliefColor = 0xFFE8EEF5;
            }
            default -> {
                return;
            }
        }

        int bh = Math.clamp(heightU, 1, 4);
        int bv0 = bBaseY + OFFSET_1_TO_4U[bh - 1];
        int bv1 = bv0 + bh * 2;

        // 1. Cutout front face at Z = bezelFrontDepth.
        addSpriteFrontQuad(builder, mq, modulesMaterial, Transparency.TRANSPARENT, facing,
                BODY_MIN_X, y0, BODY_MAX_X, y1, bezelFrontDepth, bu0, bv0, bu1, bv1, 0xFFFFFFFF, false);

        // 2. Extruded thickness rims (Z = bezelFrontDepth .. bezelBackDepth) so angled views show solid 3D bezels.
        addLocalDepthBoxSidesOnly(builder, mq, modulesMaterial, facing,
                BODY_MIN_X, y0, bezelFrontDepth, BODY_MAX_X, y1, bezelBackDepth, rimColor);

        // 3. Left & right 3D snap-latch ears (Z = bezelEarDepth .. bezelFrontDepth). Kept clear of top-right LED cutout.
        float h = y1 - y0;
        float earY0 = y0 + h * 0.14f;
        float earY1 = y1 - h * 0.14f;
        float rightEarY1 = (heightU == 1) ? (y0 + h * 0.56f) : (y1 - h * 0.28f);
        addLocalBox5Faces(builder, mq, modulesMaterial, facing,
                1.0f / 16.0f, earY0, bezelEarDepth, 1.38f / 16.0f, earY1, bezelFrontDepth, rimColor);
        addLocalBox5Faces(builder, mq, modulesMaterial, facing,
                14.62f / 16.0f, earY0, bezelEarDepth, 15.0f / 16.0f, rightEarY1, bezelFrontDepth, rimColor);

        // 4. Design-specific 3D relief bar/handle protruding forward (Z = bezelReliefDepth .. bezelFrontDepth).
        switch (bezelKind) {
            case BezelCatalog.PROLINE -> addLocalBox5Faces(builder, mq, modulesMaterial, facing,
                    1.8f / 16.0f, y0 + h * 0.22f, bezelReliefDepth, 2.6f / 16.0f, y1 - h * 0.22f, bezelFrontDepth, reliefColor);
            case BezelCatalog.POWEREDGE -> addLocalBox5Faces(builder, mq, modulesMaterial, facing,
                    6.2f / 16.0f, y0 + h * 0.34f, bezelReliefDepth, 9.8f / 16.0f, y1 - h * 0.34f, bezelFrontDepth, reliefColor);
            case BezelCatalog.THINKSYS -> addLocalBox5Faces(builder, mq, modulesMaterial, facing,
                    1.6f / 16.0f, y0 + h * 0.18f, bezelReliefDepth, 2.2f / 16.0f, y1 - h * 0.18f, bezelFrontDepth, reliefColor);
            case BezelCatalog.UNIFI_ALU -> addLocalBox5Faces(builder, mq, modulesMaterial, facing,
                    2.5f / 16.0f, y1 - Math.min(0.32f / 16.0f, h * 0.26f), bezelReliefDepth,
                    13.2f / 16.0f, y1 - 0.08f / 16.0f, bezelFrontDepth, reliefColor);
            case BezelCatalog.OBSIDIAN_MESH -> addLocalBox5Faces(builder, mq, modulesMaterial, facing,
                    2.5f / 16.0f, y0 + 0.08f / 16.0f, bezelReliefDepth,
                    13.5f / 16.0f, y0 + Math.min(0.28f / 16.0f, h * 0.22f), bezelFrontDepth, reliefColor);
            case BezelCatalog.SUPERMICRO -> {
                addLocalBox5Faces(builder, mq, modulesMaterial, facing,
                        1.45f / 16.0f, y0 + h * 0.25f, bezelReliefDepth, 1.95f / 16.0f, y1 - h * 0.25f, bezelFrontDepth, reliefColor);
                addLocalBox5Faces(builder, mq, modulesMaterial, facing,
                        14.05f / 16.0f, y0 + h * 0.25f, bezelReliefDepth, 14.55f / 16.0f, y0 + h * 0.62f, bezelFrontDepth, reliefColor);
            }
            case BezelCatalog.CISCO_UCS -> addLocalBox5Faces(builder, mq, modulesMaterial, facing,
                    5.8f / 16.0f, y0 + h * 0.26f, bezelReliefDepth, 10.2f / 16.0f, y1 - h * 0.26f, bezelFrontDepth, reliefColor);
            case BezelCatalog.FUJITSU_PRIMERGY -> addLocalBox5Faces(builder, mq, modulesMaterial, facing,
                    2.2f / 16.0f, y0 + h * 0.28f, bezelReliefDepth, 5.2f / 16.0f, y0 + h * 0.56f, bezelFrontDepth, reliefColor);
            case BezelCatalog.IBM_POWER -> addLocalBox5Faces(builder, mq, modulesMaterial, facing,
                    1.8f / 16.0f, y0 + h * 0.16f, bezelReliefDepth, 2.7f / 16.0f, y1 - h * 0.16f, bezelFrontDepth, reliefColor);
            case BezelCatalog.APPLE_XSERVE -> addLocalBox5Faces(builder, mq, modulesMaterial, facing,
                    3.2f / 16.0f, y0 + h * 0.42f, bezelReliefDepth, 12.6f / 16.0f, y0 + h * 0.58f, bezelFrontDepth, reliefColor);
            default -> {
            }
        }

        // 5. Fullbright anti-Z-fighting cutout emissive overlay at Z = bezelEmissiveDepth.
        if (ledLit && emissiveMaterial != null) {
            addSpriteFrontQuad(builder, mq, emissiveMaterial, Transparency.TRANSPARENT, facing,
                    BODY_MIN_X, y0, BODY_MAX_X, y1, bezelEmissiveDepth, bu0, bv0, bu1, bv1, 0xFFFFFFFF, true);
        }
    }

    /**
     * Convenience overload mapping normalized {@code deployProgress} onto {@link KvmAnimationLogic.KvmPose}.
     */
    public static void appendKvmQuads(
            QuadCollection.Builder builder,
            Material.Baked modulesMaterial,
            Direction facing,
            RackRenderState.SlotVisual slot,
            float deployProgress
    ) {
        appendKvmQuads(builder, modulesMaterial, null, facing, RackStackPart.MIDDLE, slot, poseFromProgress(deployProgress));
    }

    public static void appendKvmQuads(
            QuadCollection.Builder builder,
            Material.Baked modulesMaterial,
            Material.@Nullable Baked emissiveMaterial,
            Direction facing,
            RackRenderState.SlotVisual slot,
            float deployProgress
    ) {
        appendKvmQuads(builder, modulesMaterial, emissiveMaterial, facing, RackStackPart.MIDDLE, slot, poseFromProgress(deployProgress));
    }

    private static KvmAnimationLogic.KvmPose poseFromProgress(float deployProgress) {
        if (deployProgress <= 0.001f) {
            return KvmAnimationLogic.RETRACTED;
        }
        if (deployProgress >= 0.999f) {
            return KvmAnimationLogic.DEPLOYED;
        }
        return KvmAnimationLogic.evaluateDeploy(deployProgress * KvmAnimationLogic.TOTAL_TICKS);
    }

    public static void appendKvmQuads(
            QuadCollection.Builder builder,
            Material.Baked modulesMaterial,
            Material.@Nullable Baked emissiveMaterial,
            Direction facing,
            RackRenderState.SlotVisual slot,
            KvmAnimationLogic.KvmPose pose
    ) {
        appendKvmQuads(builder, modulesMaterial, emissiveMaterial, facing, RackStackPart.MIDDLE, slot, pose);
    }

    /**
     * Builds the overhauled 1U {@code rack_terminal} KVM console driven by {@link KvmAnimationLogic.KvmPose}:
     * telescopic side rails, {@code 0.8 px} 3D keyboard tray sliding to {@code Z = -13.0 px} with rear
     * support deck bridging continuously to {@code Z = 2.0 px}, rear hinge block, and closed
     * {@code 12.4x8.6x0.9 px} 3D display lid tilting to {@code 105°} strictly clear of {@code U + 1}.
     */
    public static void appendKvmQuads(
            QuadCollection.Builder builder,
            Material.Baked modulesMaterial,
            Material.@Nullable Baked emissiveMaterial,
            Direction facing,
            RackStackPart stackPart,
            RackRenderState.SlotVisual slot,
            KvmAnimationLogic.KvmPose pose
    ) {
        MutableQuad mq = new MutableQuad();
        float y0 = clampModuleBottomY(stackPart, slot.baseU(), slot.baseU() / 16.0f);
        float y1 = clampModuleTopY(stackPart, slot.baseU(), slot.heightU(), (slot.baseU() + slot.heightU()) / 16.0f);

        int ledColor = colorForLed(slot.ledState());
        boolean ledLit = slot.ledState() != RackRenderState.LED_OFF;
        boolean retracted = pose.slide() <= 0.001f && pose.angleDeg() <= 0.01f;

        // Static internal 1U housing bay inside the rack [1, baseU, 2] -> [15, baseU + 1, 15].
        float x0 = BODY_MIN_X, x1 = BODY_MAX_X;
        float z0 = retracted ? BODY_MIN_Z : (2.0f / 16.0f);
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
            if (dir == facing && retracted) {
                continue;
            }
            addBodyFace(builder, mq, modulesMaterial, dir, x0, y0, z0, x1, y1, z1);
        }

        if (retracted) {
            // Retracted flush 1U front bezel at Z = 1 behind the vertical steel rails.
            addSpriteFrontQuad(builder, mq, modulesMaterial, Transparency.NONE, facing,
                    BODY_MIN_X, y0, BODY_MAX_X, y1, FRONT_DEPTH,
                    CELL_KVM_FRONT_X0, CELL_KVM_FRONT_Y0, CELL_KVM_FRONT_X1, CELL_KVM_FRONT_Y1,
                    0xFFFFFFFF, false);
            float h = y1 - y0;
            addOverlay(builder, mq, modulesMaterial, facing, y0, h,
                    13.0f, 0.28f, 13.75f, 0.72f, ledColor, ledLit);
            return;
        }

        // Local North-facing coordinates: X in [1..15 px], Y upward from y0, front = -Z.
        float frontZ = pose.frontZPx() / 16.0f;                                          // 1.0 px -> -13.0 px
        float trayBackZ = frontZ + (KvmAnimationLogic.TRAY_DEPTH_PX / 16.0f);            // -3.4 px when fully extended
        float railBackZ = 2.0f / 16.0f;
        float trayX0 = 1.5f / 16.0f;
        float trayX1 = 14.5f / 16.0f;
        float trayTopY = y0 + (0.8f / 16.0f);

        // 1. Metallic telescopic side rails spanning continuously from frontZ to Z = 2.0 px.
        addLocalBox6Faces(builder, mq, modulesMaterial, facing,
                1.0f / 16.0f, y0 + 0.15f / 16.0f, frontZ,
                1.5f / 16.0f, y0 + 0.75f / 16.0f, railBackZ, 0xFF94A3B8);
        addLocalBox6Faces(builder, mq, modulesMaterial, facing,
                14.5f / 16.0f, y0 + 0.15f / 16.0f, frontZ,
                15.0f / 16.0f, y0 + 0.75f / 16.0f, railBackZ, 0xFF94A3B8);

        // 2. Solid 0.8 px 3D keyboard tray with keyboard deck UVs on top.
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                trayX0, trayTopY, frontZ,
                trayX0, trayTopY, trayBackZ,
                trayX1, trayTopY, trayBackZ,
                trayX1, trayTopY, frontZ,
                CELL_KVM_KEYBOARD_X0, CELL_KVM_KEYBOARD_Y0, CELL_KVM_KEYBOARD_X1, CELL_KVM_KEYBOARD_Y1,
                0xFFFFFFFF, false, true);
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                trayX0, y0, trayBackZ,
                trayX0, y0, frontZ,
                trayX1, y0, frontZ,
                trayX1, y0, trayBackZ,
                CELL_CHASSIS_X0, CELL_CHASSIS_Y0, CELL_CHASSIS_X1, CELL_CHASSIS_Y1,
                0xFFFFFFFF, false, true);
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                trayX1, trayTopY, frontZ,
                trayX1, y0, frontZ,
                trayX0, y0, frontZ,
                trayX0, trayTopY, frontZ,
                CELL_KVM_FRONT_X0, CELL_KVM_FRONT_Y0, CELL_KVM_FRONT_X1, CELL_KVM_FRONT_Y1,
                0xFFFFFFFF, false, true);
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                trayX0, trayTopY, trayBackZ,
                trayX0, y0, trayBackZ,
                trayX1, y0, trayBackZ,
                trayX1, trayTopY, trayBackZ,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1,
                0xFF232934, false, true);
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                trayX0, trayTopY, frontZ,
                trayX0, y0, frontZ,
                trayX0, y0, trayBackZ,
                trayX0, trayTopY, trayBackZ,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1,
                0xFF3B4454, false, true);
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                trayX1, trayTopY, trayBackZ,
                trayX1, y0, trayBackZ,
                trayX1, y0, frontZ,
                trayX1, trayTopY, frontZ,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1,
                0xFF3B4454, false, true);

        // Rear extension support deck bridging trayBackZ cleanly back to Z = 2.0 px (no gap).
        if (trayBackZ < railBackZ - 0.001f) {
            addLocalBox6Faces(builder, mq, modulesMaterial, facing,
                    trayX0, y0 + 0.05f / 16.0f, trayBackZ,
                    trayX1, y0 + 0.55f / 16.0f, railBackZ, 0xFF1A1E26);
        }

        // Front pull-handle lip on the keyboard drawer.
        addLocalBox5Faces(builder, mq, modulesMaterial, facing,
                5.5f / 16.0f, y0 + 0.22f / 16.0f, frontZ - 0.28f / 16.0f,
                10.5f / 16.0f, y0 + 0.62f / 16.0f, frontZ, 0xFF556175);

        // 3. Rear hinge block anchoring the display lid (matches KvmAnimationLogic.HINGE_OFFSET_FROM_FRONT_PX).
        float hingeZ = frontZ + (KvmAnimationLogic.HINGE_OFFSET_FROM_FRONT_PX / 16.0f);
        float hingeZ0 = hingeZ - (0.4f / 16.0f);
        float hingeZ1 = hingeZ + (0.4f / 16.0f);
        addLocalBox6Faces(builder, mq, modulesMaterial, facing,
                2.2f / 16.0f, trayTopY, hingeZ0,
                13.8f / 16.0f, trayTopY + (0.45f / 16.0f), hingeZ1, 0xFF3B4454);

        // 4. Closed 12.4 x 8.6 x 0.9 px 3D display lid pivoting 0° -> 105° around rear hinge.
        float lidX0 = 1.8f / 16.0f;
        float lidX1 = 14.2f / 16.0f; // 12.4 px wide
        float panelH = KvmAnimationLogic.LID_HEIGHT_PX / 16.0f;
        float panelThick = KvmAnimationLogic.LID_THICKNESS_PX / 16.0f;
        float hingeY = trayTopY + (0.22f / 16.0f);

        float angleRad = (float) Math.toRadians(pose.angleDeg());
        float cosA = (float) Math.cos(angleRad);
        float sinA = (float) Math.sin(angleRad);

        // Up vector along the lid surface: (0, sinA, -cosA); normal toward viewer: (0, -cosA, -sinA).
        float topY = hingeY + panelH * sinA;
        float topZ = hingeZ - panelH * cosA;
        float nY = -cosA;
        float nZ = -sinA;

        float fHingeY = hingeY + nY * panelThick;
        float fHingeZ = hingeZ + nZ * panelThick;
        float fTopY = topY + nY * panelThick;
        float fTopZ = topZ + nZ * panelThick;

        // Back shell face (offset 0)
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                lidX0, topY, topZ,
                lidX0, hingeY, hingeZ,
                lidX1, hingeY, hingeZ,
                lidX1, topY, topZ,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1,
                0xFF2B323E, false, true);
        // Front bezel face (offset panelThick)
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                lidX1, fTopY, fTopZ,
                lidX1, fHingeY, fHingeZ,
                lidX0, fHingeY, fHingeZ,
                lidX0, fTopY, fTopZ,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1,
                0xFF3B4454, false, true);
        // Top lid rim
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                lidX0, topY, topZ,
                lidX1, topY, topZ,
                lidX1, fTopY, fTopZ,
                lidX0, fTopY, fTopZ,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1,
                0xFF556175, false, true);
        // Bottom hinge rim
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                lidX1, hingeY, hingeZ,
                lidX0, hingeY, hingeZ,
                lidX0, fHingeY, fHingeZ,
                lidX1, fHingeY, fHingeZ,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1,
                0xFF232934, false, true);
        // Left lid rim
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                lidX0, fTopY, fTopZ,
                lidX0, fHingeY, fHingeZ,
                lidX0, hingeY, hingeZ,
                lidX0, topY, topZ,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1,
                0xFF475569, false, true);
        // Right lid rim
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                lidX1, topY, topZ,
                lidX1, hingeY, hingeZ,
                lidX1, fHingeY, fHingeZ,
                lidX1, fTopY, fTopZ,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1,
                0xFF475569, false, true);

        // 5. Recessed dark glass surface (+0.002f anti-Z-fighting offset along viewer normal).
        float sOff = panelThick + 0.002f;
        addScreenSubQuad(builder, mq, modulesMaterial, facing, hingeY, hingeZ, sinA, cosA, nY, nZ,
                2.5f / 16.0f, 13.5f / 16.0f, 0.85f / 16.0f, 7.85f / 16.0f, sOff, 0xFF0F1115, 0);

        // 6. Emissive UI bars modulated by pose.screenGlow() (+0.004f anti-Z-fighting offset).
        float glow = Math.clamp(pose.screenGlow(), 0.0f, 1.0f);
        if (ledLit && glow > 0.01f) {
            float gOff = panelThick + 0.004f;
            int emission = Math.round(15.0f * glow);
            int headerColor = scaleRgb(UiTokens.ACCENT_CYAN, glow);
            int barColor = scaleRgb(0xFF0E7490, glow);
            int okColor = scaleRgb(UiTokens.STATUS_EMERALD, glow);

            addScreenSubQuad(builder, mq, modulesMaterial, facing, hingeY, hingeZ, sinA, cosA, nY, nZ,
                    3.1f / 16.0f, 12.9f / 16.0f, 6.2f / 16.0f, 7.1f / 16.0f, gOff, headerColor, emission);
            addScreenSubQuad(builder, mq, modulesMaterial, facing, hingeY, hingeZ, sinA, cosA, nY, nZ,
                    3.1f / 16.0f, 9.6f / 16.0f, 4.4f / 16.0f, 5.4f / 16.0f, gOff, barColor, emission);
            addScreenSubQuad(builder, mq, modulesMaterial, facing, hingeY, hingeZ, sinA, cosA, nY, nZ,
                    3.1f / 16.0f, 11.4f / 16.0f, 2.7f / 16.0f, 3.6f / 16.0f, gOff, barColor, emission);
            addScreenSubQuad(builder, mq, modulesMaterial, facing, hingeY, hingeZ, sinA, cosA, nY, nZ,
                    3.1f / 16.0f, 7.5f / 16.0f, 1.5f / 16.0f, 2.1f / 16.0f, gOff, okColor, emission);
        }
    }

    private static int scaleRgb(int argb, float factor) {
        int r = Math.round(((argb >>> 16) & 0xFF) * factor);
        int g = Math.round(((argb >>> 8) & 0xFF) * factor);
        int b = Math.round((argb & 0xFF) * factor);
        return (0xFF << 24) | (Math.clamp(r, 0, 255) << 16) | (Math.clamp(g, 0, 255) << 8) | Math.clamp(b, 0, 255);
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
            int emission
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
                argb, emission, emission == 0);
    }

    private static void addLocalDepthBoxSidesOnly(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked modulesMaterial,
            Direction facing,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            int argb
    ) {
        // Top
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1, argb, 0, true);
        // Bottom
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1, argb, 0, true);
        // Left
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1, argb, 0, true);
        // Right
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1, argb, 0, true);
    }

    private static void addLocalBox5Faces(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked modulesMaterial,
            Direction facing,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            int argb
    ) {
        // Front (-Z)
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1, argb, 0, true);
        addLocalDepthBoxSidesOnly(builder, mq, modulesMaterial, facing, x0, y0, z0, x1, y1, z1, argb);
    }

    private static void addLocalBox6Faces(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked modulesMaterial,
            Direction facing,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            int argb
    ) {
        addLocalBox5Faces(builder, mq, modulesMaterial, facing, x0, y0, z0, x1, y1, z1, argb);
        // Back (+Z)
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1, argb, 0, true);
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
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3,
                u0px, v0px, u1px, v1px, argb, emissive ? 15 : 0, shade);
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
            int emission,
            boolean shade
    ) {
        mq.reset()
                .setSprite(modulesMaterial, Transparency.NONE)
                .setColor(argb)
                .setShade(shade)
                .setAmbientOcclusion(shade)
                .setLightEmission(emission);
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
        addOverlayAtDepth(builder, mq, modulesMaterial, facing, y0, heightNorm,
                leftLocalPx, bottomFrac, rightLocalPx, topFrac, LED_OVERLAY_DEPTH, argb, emissive);
    }

    private static void addOverlayAtDepth(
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
            float depth,
            int argb,
            boolean emissive
    ) {
        float left = (1.0f + leftLocalPx) / 16.0f;
        float right = (1.0f + rightLocalPx) / 16.0f;
        float bottom = y0 + heightNorm * bottomFrac;
        float top = y0 + heightNorm * topFrac;
        addSpriteFrontQuad(builder, mq, modulesMaterial, Transparency.NONE, facing,
                left, bottom, right, top, depth,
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

    private static void appendHollowOpenBayQuads(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked modulesMaterial,
            Direction facing,
            float y0,
            float y1
    ) {
        float x0 = BODY_MIN_X;
        float x1 = BODY_MAX_X;
        float zBack = 14.5f / 16.0f;
        float zFront = BODY_MIN_Z;
        float wallInner = 0.002f;

        // Dark recessed rear wall inside rack facing forward (-Z)
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                x1, y1, zBack, x1, y0, zBack, x0, y0, zBack, x0, y1, zBack,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1, 0xFF0A0C10, 0, true);
        // Inner ceiling facing down (-Y)
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                x0, y1 - wallInner, zBack, x0, y1 - wallInner, zFront, x1, y1 - wallInner, zFront, x1, y1 - wallInner, zBack,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1, 0xFF101319, 0, true);
        // Inner floor facing up (+Y)
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                x0, y0 + wallInner, zFront, x0, y0 + wallInner, zBack, x1, y0 + wallInner, zBack, x1, y0 + wallInner, zFront,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1, 0xFF101319, 0, true);
        // Inner left wall facing right (+X)
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                x0 + wallInner, y1, zBack, x0 + wallInner, y0, zBack, x0 + wallInner, y0, zFront, x0 + wallInner, y1, zFront,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1, 0xFF151920, 0, true);
        // Inner right wall facing left (-X)
        addRotatedLocalQuad(builder, mq, modulesMaterial, facing,
                x1 - wallInner, y1, zFront, x1 - wallInner, y0, zFront, x1 - wallInner, y0, zBack, x1 - wallInner, y1, zBack,
                CELL_WHITE_X0, CELL_WHITE_Y0, CELL_WHITE_X1, CELL_WHITE_Y1, 0xFF151920, 0, true);

        // Left & right brushed steel telescoping slide rails inside open bay
        float railY0 = y0 + (1.5f / 16.0f);
        float railY1 = Math.min(y1 - (0.5f / 16.0f), y0 + (2.5f / 16.0f));
        float railZ0 = 0.75f / 16.0f;
        float railZ1 = 14.0f / 16.0f;
        addLocalBox6Faces(builder, mq, modulesMaterial, facing,
                x0 + wallInner, railY0, railZ0, x0 + (0.6f / 16.0f), railY1, railZ1, 0xFF64748B);
        addLocalBox6Faces(builder, mq, modulesMaterial, facing,
                x1 - (0.6f / 16.0f), railY0, railZ0, x1 - wallInner, railY1, railZ1, 0xFF64748B);
    }

    /**
     * Appends stitched front-module strips from the {@code 64x64} animated
     * {@code block/rack_front_modules} atlas across {@code X = [1..15 px]},
     * {@code Y = [baseY .. baseY + heightU / 16]}.
     */
    public static void appendFrontModuleStripQuads(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked frontModulesMaterial,
            Direction facing,
            float baseY,
            int heightU,
            java.util.List<Byte> rawKinds,
            boolean powered,
            float depth
    ) {
        java.util.List<FrontModuleStitcher.FrontStrip> strips =
                FrontModuleStitcher.stitchEncoded(heightU, rawKinds);
        for (FrontModuleStitcher.FrontStrip strip : strips) {
            float bottom = baseY + (strip.startRow() / 16.0f);
            float top = baseY + ((strip.startRow() + strip.spanRows()) / 16.0f);
            boolean isFan = switch (strip.kind()) {
                case FAN_1U, FAN_2U, FAN_3U, FAN_4U -> true;
                default -> false;
            };
            int u0px = (isFan && !powered) ? FRONT_COL_B_X0 : FRONT_COL_A_X0;
            int u1px = (isFan && !powered) ? FRONT_COL_B_X1 : FRONT_COL_A_X1;
            int v0px;
            int v1px;
            switch (strip.kind()) {
                case BAY_LFF -> { v0px = FRONT_BAY_LFF_Y0; v1px = FRONT_BAY_LFF_Y1; }
                case BAY_SFF -> { v0px = FRONT_BAY_SFF_Y0; v1px = FRONT_BAY_SFF_Y1; }
                case BAY_NVME -> { v0px = FRONT_BAY_NVME_Y0; v1px = FRONT_BAY_NVME_Y1; }
                case FAN_1U -> { v0px = FRONT_FAN_1U_Y0; v1px = FRONT_FAN_1U_Y1; }
                case FAN_2U -> { v0px = FRONT_FAN_2U_Y0; v1px = FRONT_FAN_2U_Y1; }
                case FAN_3U -> { v0px = FRONT_FAN_3U_Y0; v1px = FRONT_FAN_3U_Y1; }
                case FAN_4U -> { v0px = FRONT_FAN_4U_Y0; v1px = FRONT_FAN_4U_Y1; }
                default -> { v0px = FRONT_BLANK_Y0; v1px = FRONT_BLANK_Y1; }
            }
            mq.reset()
                    .setSprite(frontModulesMaterial, Transparency.NONE)
                    .setCubeFaceFromSpriteCoords(facing, BODY_MIN_X, bottom, BODY_MAX_X, top, depth)
                    .setColor(0xFFFFFFFF)
                    .setShade(true)
                    .setAmbientOcclusion(true)
                    .setLightEmission(0);
            applyFrontAtlasPxUvs(mq, u0px, v0px, u1px, v1px);
            mq.recomputeNormals(false);
            builder.addUnculledFace(mq.toBakedQuad());
        }
    }

    private static void applyFrontAtlasPxUvs(MutableQuad mq, float u0px, float v0px, float u1px, float v1px) {
        float u0 = (u0px + UV_INSET) / FRONT_ATLAS_W;
        float u1 = (u1px - UV_INSET) / FRONT_ATLAS_W;
        float v0 = (v0px + UV_INSET) / FRONT_ATLAS_H;
        float v1 = (v1px - UV_INSET) / FRONT_ATLAS_H;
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
            case RackRenderState.LED_VIOLET -> UiTokens.CREATIVE_VIOLET;
            default -> UiTokens.LED_OFF;
        };
    }

    private static int brand2uY(byte brandStyle) {
        return switch (brandStyle) {
            case 1 -> COL6_2U_Y[0]; // UNIFLUX
            case 2 -> COL6_2U_Y[1]; // ARUBIX
            case 3 -> COL6_2U_Y[2]; // HPEON
            case 4 -> COL6_2U_Y[3]; // NETVEAR
            case 5 -> COL6_2U_Y[4]; // CISCORE
            default -> COL6_2U_Y[5]; // ARISTIX / JUNIPEX / GENERIC
        };
    }

    private static int brand4uY(byte brandStyle) {
        return switch (brandStyle) {
            case 2 -> COL7_4U_Y[0]; // ARUBIX
            case 3 -> COL7_4U_Y[1]; // HPEON
            case 6 -> COL7_4U_Y[2]; // ARISTIX
            default -> COL7_4U_Y[3]; // GENERIC / others
        };
    }

    private static int brand8uY(byte brandStyle) {
        return switch (brandStyle) {
            case 2 -> COL7_8U_Y[0]; // ARUBIX CX8400
            case 3 -> COL7_8U_Y[1]; // HPEON FF12908
            case 5 -> COL7_8U_Y[2]; // CISCORE 8808
            default -> COL7_8U_Y[3]; // JUNIPEX PTX10008 / fallback
        };
    }
}

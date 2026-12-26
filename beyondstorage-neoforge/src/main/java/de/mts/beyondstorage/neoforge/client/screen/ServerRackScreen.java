package de.mts.beyondstorage.neoforge.client.screen;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.rack.CoolingMode;
import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.neoforge.client.network.ClientPayloadHandlers;
import de.mts.beyondstorage.neoforge.client.ui.FlatButton;
import de.mts.beyondstorage.neoforge.client.ui.SharpPanel;
import de.mts.beyondstorage.neoforge.client.ui.StatusBadge;
import de.mts.beyondstorage.neoforge.client.ui.TelemetryBar;
import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.HardwareProfileValidator;
import de.mts.beyondstorage.neoforge.hardware.HardwareValidationResult;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.menu.ServerRackMenu;
import de.mts.beyondstorage.neoforge.network.RackActionPayload;
import de.mts.beyondstorage.neoforge.network.RackModuleUiEntry;
import de.mts.beyondstorage.neoforge.network.RackTelemetryPayload;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.registry.ModTags;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Screen 2: Industrial 16U {@code server_rack} interface implementing the Beyond Storage UI
 * design system with zero per-frame string/number formatting.
 */
public final class ServerRackScreen extends AbstractContainerScreen<ServerRackMenu> {
    private static final int RACK_PANEL_X = 6;
    private static final int RACK_PANEL_Y = 24;
    private static final int RACK_PANEL_W = 144;
    private static final int RACK_PANEL_H = 206;
    private static final int RACK_GRID_TOP_Y = 37;
    private static final int RACK_ROW_H = 12;
    private static final int RACK_SCALE_X = 7;
    private static final int RACK_SCALE_W = 16;
    private static final int RACK_BAY_X = 24;
    private static final int RACK_BAY_W = 125;

    private static final int RIGHT_X = 154;
    private static final int RIGHT_W = 180;
    private static final int THERMAL_Y = 24;
    private static final int THERMAL_H = 44;
    private static final int INSPECTOR_Y = 71;
    private static final int INSPECTOR_H = 60;
    private static final int OVERVIEW_BTN_Y = 134;
    private static final int OVERVIEW_BTN_H = 14;
    private static final int INV_PANEL_Y = 150;
    private static final int INV_PANEL_H = 80;

    private static final int MODAL_W = 268;
    private static final int MODAL_H = 168;
    private static final int MODAL_CLOSE_W = 68;
    private static final int MODAL_CLOSE_H = 14;

    private static final String[] U_LABELS = {
            "00", "01", "02", "03", "04", "05", "06", "07",
            "08", "09", "10", "11", "12", "13", "14", "15"
    };

    private @Nullable RackTelemetryPayload telemetry;
    private final @Nullable CachedModuleView[] moduleByBaseU = new CachedModuleView[CoreConstants.RACK_UNITS];
    private final int[] ownerBaseUBySlot = new int[CoreConstants.RACK_UNITS];

    private int selectedBaseU = -1;
    private boolean networkOverlayOpen;
    private @Nullable FlatButton networkOverviewButton;
    private @Nullable FlatButton openTerminalButton;
    private @Nullable FlatButton openRouterButton;
    private @Nullable FlatButton toggleDrawerButton;

    // Carried item preview cache (recomputed only when carried stack changes).
    private ItemStack lastCarriedRef = ItemStack.EMPTY;
    private int lastCarriedCount = -1;
    private boolean carriedIsModule;
    private boolean carriedValid;
    private int carriedHeightU = 1;

    // Pre-formatted delta caches (updated strictly inside applyTelemetry).
    private String headerNetText = "";
    private int headerNetColor = UiTokens.TEXT_SECONDARY;
    private String roleBadgeText = "";
    private int roleBadgeColor = UiTokens.TEXT_SECONDARY;
    private final List<CachedBadge> warningBadges = new ArrayList<>(4);

    private String rackUsageLabel = "0/16U";
    private String summaryFallbackLine1 = "";
    private String summaryFallbackLine2 = "";
    private String summaryFallbackHint = "";

    private String thermalTitle = "";
    private String thermalHuReadout = "0 / 0 HU";
    private String thermalEffLabel = "100%";
    private int thermalEffColor = UiTokens.STATUS_EMERALD;
    private String thermalIdleMaxLabel = "0/0 HU";
    private String coolingTowerLine = "";
    private int coolingTowerColor = UiTokens.TEXT_SECONDARY;

    private final List<CachedRow> overviewRows = new ArrayList<>(10);
    private String overviewTitle = "";
    private String closeLabel = "";
    private String inspectorTitle = "";
    private String btnOverviewLabel = "";
    private String rackHeaderLabel = "";
    private String headerTitleLabel = "";

    public ServerRackScreen(ServerRackMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title, ServerRackMenu.IMAGE_WIDTH, ServerRackMenu.IMAGE_HEIGHT);
        Arrays.fill(this.ownerBaseUBySlot, -1);
        refreshStaticLabels();
    }

    @Override
    protected void init() {
        super.init();
        refreshStaticLabels();
        this.networkOverviewButton = addRenderableWidget(new FlatButton(
                this.leftPos + RIGHT_X,
                this.topPos + OVERVIEW_BTN_Y,
                RIGHT_W,
                OVERVIEW_BTN_H,
                Component.literal(this.btnOverviewLabel),
                this::toggleNetworkOverlay
        ));
        this.networkOverviewButton.setToggled(this.networkOverlayOpen);

        this.openTerminalButton = addRenderableWidget(new FlatButton(
                this.leftPos + RIGHT_X + 4,
                this.topPos + INSPECTOR_Y + INSPECTOR_H - 15,
                RIGHT_W - 8,
                12,
                Component.literal(I18n.get("beyondstorage.ui.rack.btn_open_terminal")),
                this::openSelectedRackTerminal
        ));
        this.openTerminalButton.visible = false;
        this.openTerminalButton.active = false;

        this.openRouterButton = addRenderableWidget(new FlatButton(
                this.leftPos + RIGHT_X + 4,
                this.topPos + INSPECTOR_Y + INSPECTOR_H - 15,
                RIGHT_W - 8,
                12,
                Component.literal(I18n.get("beyondstorage.ui.rack.btn_open_router")),
                this::openSelectedRouterConfig
        ));
        this.openRouterButton.visible = false;
        this.openRouterButton.active = false;

        this.toggleDrawerButton = addRenderableWidget(new FlatButton(
                this.leftPos + RIGHT_X + 4,
                this.topPos + INSPECTOR_Y + INSPECTOR_H - 15,
                RIGHT_W - 8,
                12,
                Component.literal(I18n.get("beyondstorage.ui.rack.btn_extend_drawer")),
                this::toggleSelectedDrawer
        ));
        this.toggleDrawerButton.visible = false;
        this.toggleDrawerButton.active = false;

        RackTelemetryPayload cached = ClientPayloadHandlers.consumeCachedTelemetry(this.menu.getRackPos());
        if (cached != null) {
            applyTelemetry(cached);
        } else {
            applyFallbackLabels();
        }
        refreshOpenTerminalButton();
    }

    private void refreshOpenTerminalButton() {
        boolean showTerminal = false;
        boolean showRouter = false;
        boolean showDrawer = false;
        boolean drawerOpen = false;
        if (!this.networkOverlayOpen && this.selectedBaseU >= 0 && this.selectedBaseU < CoreConstants.RACK_UNITS) {
            CachedModuleView v = this.moduleByBaseU[this.selectedBaseU];
            if (v != null) {
                showTerminal = (v.entry().moduleKind() == RackModuleKind.TERMINAL);
                showRouter = (v.entry().moduleKind() == RackModuleKind.ROUTER);
                if (this.telemetry != null && this.telemetry.isPulloutCapableAt(this.selectedBaseU)) {
                    showDrawer = true;
                    drawerOpen = this.telemetry.isDrawerOpenAt(this.selectedBaseU);
                }
            }
        }
        if (this.openTerminalButton != null) {
            this.openTerminalButton.visible = showTerminal;
            this.openTerminalButton.active = showTerminal;
        }
        if (this.openRouterButton != null) {
            this.openRouterButton.visible = showRouter;
            this.openRouterButton.active = showRouter;
        }
        if (this.toggleDrawerButton != null) {
            this.toggleDrawerButton.visible = showDrawer;
            this.toggleDrawerButton.active = showDrawer;
            this.toggleDrawerButton.setMessage(Component.literal(I18n.get(
                    drawerOpen
                            ? "beyondstorage.ui.rack.btn_retract_drawer"
                            : "beyondstorage.ui.rack.btn_extend_drawer"
            )));
        }
    }

    private void toggleSelectedDrawer() {
        if (this.selectedBaseU >= 0) {
            ClientPacketDistributor.sendToServer(new RackActionPayload(
                    this.menu.getRackPos(),
                    RackActionPayload.ACTION_TOGGLE_DRAWER,
                    this.selectedBaseU,
                    false
            ));
        }
    }

    private void openSelectedRackTerminal() {
        if (this.selectedBaseU < 0) {
            return;
        }
        boolean retracted = false;
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level != null
                && mc.level.getBlockEntity(this.menu.getRackPos())
                        instanceof de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity rackBe) {
            retracted = !rackBe.isKvmDeployedAtBaseU(this.selectedBaseU);
        }
        ClientPacketDistributor.sendToServer(new RackActionPayload(
                this.menu.getRackPos(),
                RackActionPayload.ACTION_OPEN_RACK_TERMINAL,
                this.selectedBaseU,
                false
        ));
        if (retracted) {
            de.mts.beyondstorage.neoforge.client.renderer.ClientRackAnimationTracker.scheduleKvmOpen(
                    this.menu.getRackPos(), this.selectedBaseU
            );
            this.onClose();
        }
    }

    private void openSelectedRouterConfig() {
        if (this.selectedBaseU >= 0) {
            ClientPacketDistributor.sendToServer(new RackActionPayload(
                    this.menu.getRackPos(),
                    RackActionPayload.ACTION_OPEN_ROUTER_CONFIG,
                    this.selectedBaseU,
                    false
            ));
        }
    }

    @Override
    public void removed() {
        ClientPayloadHandlers.clearCache(this.menu.getRackPos());
        super.removed();
    }

    private void refreshStaticLabels() {
        this.headerTitleLabel = I18n.get("beyondstorage.ui.rack.title");
        this.rackHeaderLabel = I18n.get("beyondstorage.ui.rack.section_16u");
        this.thermalTitle = I18n.get("beyondstorage.ui.rack.section_thermals");
        this.inspectorTitle = I18n.get("beyondstorage.ui.rack.section_inspector");
        this.btnOverviewLabel = I18n.get("beyondstorage.ui.rack.btn_network_overview");
        this.overviewTitle = I18n.get("beyondstorage.ui.rack.overview_title");
        this.closeLabel = I18n.get("beyondstorage.ui.rack.btn_close");
        this.summaryFallbackHint = I18n.get("beyondstorage.ui.rack.inspector_hint");
    }

    private void applyFallbackLabels() {
        this.headerNetText = " · " + I18n.get("beyondstorage.ui.rack.status_offline");
        this.headerNetColor = UiTokens.STATUS_CRIMSON;
        this.roleBadgeText = I18n.get("beyondstorage.ui.rack.badge_follower");
        this.roleBadgeColor = UiTokens.TEXT_SECONDARY;
        this.warningBadges.clear();
        this.rackUsageLabel = "0/16U";
        this.thermalHuReadout = "0 / 0 HU";
        this.thermalEffLabel = "—";
        this.thermalEffColor = UiTokens.TEXT_SECONDARY;
        this.thermalIdleMaxLabel = "0/0 HU";
        this.coolingTowerLine = I18n.get("beyondstorage.ui.rack.cooling_none");
        this.coolingTowerColor = UiTokens.TEXT_SECONDARY;
        this.summaryFallbackLine1 = I18n.get("beyondstorage.ui.rack.summary_units", 0);
        this.summaryFallbackLine2 = I18n.get("beyondstorage.ui.rack.summary_modules", 0);
        this.overviewRows.clear();
    }

    /**
     * Updates cached telemetry and precomputes all display strings once per incoming delta packet.
     */
    public void applyTelemetry(RackTelemetryPayload payload) {
        this.telemetry = payload;
        refreshStaticLabels();

        if (payload.networkId() > 0L) {
            this.headerNetText = " · NET #" + payload.networkId();
            this.headerNetColor = UiTokens.ACCENT_CYAN;
        } else {
            this.headerNetText = " · " + I18n.get("beyondstorage.ui.rack.status_offline");
            this.headerNetColor = UiTokens.STATUS_CRIMSON;
        }

        if (payload.anchorHost()) {
            this.roleBadgeText = I18n.get("beyondstorage.ui.rack.badge_host");
            this.roleBadgeColor = UiTokens.STATUS_EMERALD;
        } else {
            this.roleBadgeText = I18n.get("beyondstorage.ui.rack.badge_follower");
            this.roleBadgeColor = UiTokens.TEXT_SECONDARY;
        }

        this.warningBadges.clear();
        int totalCooling = payload.internalCoolingHu() + payload.externalCoolingHu();
        boolean throttled = payload.networkId() > 0L && payload.currentHeatHu() > totalCooling && payload.currentHeatHu() > 0;
        if (payload.creativePowered()) {
            this.warningBadges.add(new CachedBadge(I18n.get("beyondstorage.ui.rack.badge_creative"), UiTokens.CREATIVE_VIOLET));
        } else if (payload.networkId() > 0L && !payload.powered()) {
            this.warningBadges.add(new CachedBadge(I18n.get("beyondstorage.ui.rack.badge_unpowered"), UiTokens.STATUS_CRIMSON));
        }
        if (throttled) {
            this.warningBadges.add(new CachedBadge(I18n.get("beyondstorage.ui.rack.badge_throttled"), UiTokens.STATUS_CRIMSON));
        }
        if (payload.hasPortDeficit()) {
            this.warningBadges.add(new CachedBadge(I18n.get("beyondstorage.ui.rack.badge_port_deficit"), UiTokens.STATUS_CRIMSON));
        }
        if (!payload.creativePowered() && payload.upsDischarging()) {
            this.warningBadges.add(new CachedBadge(I18n.get("beyondstorage.ui.rack.badge_ups_discharge"), UiTokens.STATUS_AMBER));
        }

        int usedU = Integer.bitCount(payload.occupiedMask());
        this.rackUsageLabel = usedU + "/16U";
        this.summaryFallbackLine1 = I18n.get("beyondstorage.ui.rack.summary_units", usedU);
        this.summaryFallbackLine2 = I18n.get("beyondstorage.ui.rack.summary_modules", payload.modules().size());

        this.thermalHuReadout = UiNumberFormatter.formatThousands(payload.currentHeatHu())
                + " / " + UiNumberFormatter.formatThousands(totalCooling) + " HU";
        this.thermalIdleMaxLabel = UiNumberFormatter.formatThousands(payload.idleHeatHu())
                + "/" + UiNumberFormatter.formatThousands(payload.maxHeatHu()) + " HU";

        if (payload.efficiencyPercent() < 100 || throttled || (payload.networkId() > 0L && !payload.powered() && payload.currentHeatHu() > 0)) {
            this.thermalEffLabel = I18n.get("beyondstorage.ui.rack.throttling_pct", payload.efficiencyPercent());
            this.thermalEffColor = UiTokens.STATUS_CRIMSON;
        } else {
            this.thermalEffLabel = payload.efficiencyPercent() + " %";
            this.thermalEffColor = (totalCooling > 0 && (long) payload.currentHeatHu() * 100L > (long) totalCooling * 80L)
                    ? UiTokens.STATUS_AMBER
                    : UiTokens.STATUS_EMERALD;
        }

        if (!payload.hasCoolingTower()) {
            this.coolingTowerLine = I18n.get("beyondstorage.ui.rack.cooling_none");
            this.coolingTowerColor = UiTokens.TEXT_SECONDARY;
        } else if (!payload.powered()) {
            this.coolingTowerLine = I18n.get(payload.activeCoolingTower()
                    ? "beyondstorage.ui.rack.active_cooling_unpowered"
                    : "beyondstorage.ui.rack.cooling_unpowered");
            this.coolingTowerColor = UiTokens.STATUS_CRIMSON;
        } else if (payload.coolingMode() == CoolingMode.FLUID) {
            this.coolingTowerLine = I18n.get(payload.activeCoolingTower()
                            ? "beyondstorage.ui.rack.active_cooling_fluid"
                            : "beyondstorage.ui.rack.cooling_fluid",
                    UiNumberFormatter.formatThousands(payload.externalCoolingHu()));
            this.coolingTowerColor = UiTokens.ACCENT_CYAN;
        } else if (payload.coolingMode() == CoolingMode.AIR) {
            this.coolingTowerLine = I18n.get(payload.activeCoolingTower()
                            ? "beyondstorage.ui.rack.active_cooling_air"
                            : "beyondstorage.ui.rack.cooling_air",
                    UiNumberFormatter.formatThousands(payload.externalCoolingHu()));
            this.coolingTowerColor = UiTokens.STATUS_EMERALD;
        } else {
            this.coolingTowerLine = I18n.get(payload.activeCoolingTower()
                    ? "beyondstorage.ui.rack.active_cooling_unpowered"
                    : "beyondstorage.ui.rack.cooling_unpowered");
            this.coolingTowerColor = UiTokens.TEXT_SECONDARY;
        }

        Arrays.fill(this.moduleByBaseU, null);
        Arrays.fill(this.ownerBaseUBySlot, -1);
        for (RackModuleUiEntry entry : payload.modules()) {
            int baseU = entry.baseU();
            int heightU = entry.heightU();
            if (baseU < 0 || heightU < 1 || baseU + heightU > CoreConstants.RACK_UNITS) {
                continue;
            }
            CachedModuleView view = buildCachedModuleView(entry, payload);
            this.moduleByBaseU[baseU] = view;
            for (int u = baseU; u < baseU + heightU; u++) {
                this.ownerBaseUBySlot[u] = baseU;
            }
        }
        if (this.selectedBaseU >= 0 && (this.selectedBaseU >= CoreConstants.RACK_UNITS || this.moduleByBaseU[this.selectedBaseU] == null)) {
            this.selectedBaseU = -1;
        }

        buildOverviewRows(payload);
        refreshOpenTerminalButton();
    }

    private CachedModuleView buildCachedModuleView(RackModuleUiEntry m, RackTelemetryPayload net) {
        String span = (m.heightU() > 1)
                ? "U" + m.baseU() + "–U" + (m.baseU() + m.heightU() - 1)
                : "U" + m.baseU();
        List<CachedRow> rows = new ArrayList<>(6);
        String heatPair = UiNumberFormatter.formatThousands(m.currentHeatHu())
                + "/" + UiNumberFormatter.formatThousands(m.maxHeatHu()) + " HU";
        String feText = UiNumberFormatter.formatThousands(m.fePerTick()) + " FE/t";
        String footerHint = null;

        switch (m.moduleKind()) {
            case RackModuleKind.SERVER -> {
                rows.add(new CachedRow(I18n.get("beyondstorage.ui.rack.insp_role"), variantName(m.frontVariant()), UiTokens.ACCENT_CYAN));
                String cpuVal = (m.cores() > 0 && m.clockMhz() > 0)
                        ? m.cores() + "C × " + m.clockMhz() + " MHz"
                        : (m.cores() > 0 ? m.cores() + "C" : "—");
                rows.add(new CachedRow(I18n.get("beyondstorage.ui.rack.insp_cpu"), cpuVal, UiTokens.TEXT_PRIMARY));
                String ramVal = m.ramMb() > 0L ? UiNumberFormatter.formatRamMbSpaced(m.ramMb()) : "—";
                rows.add(new CachedRow(I18n.get("beyondstorage.ui.rack.insp_ram"), ramVal, UiTokens.TEXT_PRIMARY));
                if (m.gpuBatchFactor() > 0 || m.gpuGcuPerSec() > 0L) {
                    String gpuVal = "×" + Math.max(1, m.gpuBatchFactor()) + " · " + UiNumberFormatter.formatCompact(m.gpuGcuPerSec()) + " GCU/s";
                    rows.add(new CachedRow(I18n.get("beyondstorage.ui.rack.insp_gpu"), gpuVal, UiTokens.ACCENT_CYAN));
                }
                String baysVal = m.activeDriveBays() + "/" + m.maxDriveBays() + " (" + m.driveFillPercent() + "%)";
                rows.add(new CachedRow(I18n.get("beyondstorage.ui.rack.insp_drives"), baysVal, UiTokens.TEXT_PRIMARY));
                rows.add(new CachedRow(I18n.get("beyondstorage.ui.rack.insp_power_heat"), feText + " · " + heatPair, UiTokens.TEXT_SECONDARY));
            }
            case RackModuleKind.SWITCH -> {
                rows.add(new CachedRow(
                        I18n.get("beyondstorage.ui.rack.insp_ports"),
                        m.portsProvided() + "P (" + net.totalPortsUsed() + "/" + net.totalPortsProvided() + ")",
                        net.hasPortDeficit() ? UiTokens.STATUS_CRIMSON : UiTokens.STATUS_EMERALD
                ));
                rows.add(new CachedRow(
                        I18n.get("beyondstorage.ui.rack.insp_bw_pool"),
                        "+" + UiNumberFormatter.formatCompact(m.bandwidthPerTick()) + " BW/t",
                        UiTokens.ACCENT_CYAN
                ));
                rows.add(new CachedRow(I18n.get("beyondstorage.ui.rack.insp_power"), feText, UiTokens.TEXT_PRIMARY));
                rows.add(new CachedRow(I18n.get("beyondstorage.ui.rack.insp_heat"), heatPair, UiTokens.TEXT_SECONDARY));
            }
            case RackModuleKind.POWER -> {
                if (m.creativePower()) {
                    rows.add(new CachedRow(
                            I18n.get("beyondstorage.ui.rack.insp_ups_charge"),
                            I18n.get("beyondstorage.ui.rack.badge_creative"),
                            UiTokens.CREATIVE_VIOLET
                    ));
                    rows.add(new CachedRow(
                            I18n.get("beyondstorage.ui.rack.insp_ups_io"),
                            I18n.get("beyondstorage.ui.power.infinite") + " FE/t",
                            UiTokens.CREATIVE_VIOLET
                    ));
                    rows.add(new CachedRow(
                            I18n.get("beyondstorage.ui.rack.insp_autonomy"),
                            "∞",
                            UiTokens.CREATIVE_VIOLET
                    ));
                    rows.add(new CachedRow(I18n.get("beyondstorage.ui.rack.insp_heat"), "0/0 HU", UiTokens.STATUS_EMERALD));
                } else {
                    rows.add(new CachedRow(
                            I18n.get("beyondstorage.ui.rack.insp_ups_charge"),
                            UiNumberFormatter.formatFePair(m.upsStoredFe(), m.upsCapacityFe()),
                            net.upsDischarging() ? UiTokens.STATUS_AMBER : UiTokens.STATUS_EMERALD
                    ));
                    rows.add(new CachedRow(
                            I18n.get("beyondstorage.ui.rack.insp_ups_io"),
                            UiNumberFormatter.formatCompact(m.upsIoPerTick()) + " FE/t",
                            UiTokens.TEXT_PRIMARY
                    ));
                    rows.add(new CachedRow(
                            I18n.get("beyondstorage.ui.rack.insp_autonomy"),
                            UiNumberFormatter.formatDurationTicks(net.autonomyTicks()),
                            UiTokens.ACCENT_CYAN
                    ));
                    rows.add(new CachedRow(I18n.get("beyondstorage.ui.rack.insp_heat"), heatPair, UiTokens.TEXT_SECONDARY));
                }
            }
            case RackModuleKind.COOLING -> {
                String coolVal = net.powered()
                        ? "-" + UiNumberFormatter.formatThousands(m.coolingCapacityHu()) + " HU"
                        : "0 HU";
                rows.add(new CachedRow(
                        I18n.get("beyondstorage.ui.rack.insp_cooling"),
                        coolVal,
                        net.powered() ? UiTokens.ACCENT_CYAN : UiTokens.STATUS_CRIMSON
                ));
                rows.add(new CachedRow(I18n.get("beyondstorage.ui.rack.insp_power"), feText, UiTokens.TEXT_PRIMARY));
                rows.add(new CachedRow(I18n.get("beyondstorage.ui.rack.insp_heat"), heatPair, UiTokens.TEXT_SECONDARY));
            }
            case RackModuleKind.ROUTER -> {
                rows.add(new CachedRow(
                        I18n.get("beyondstorage.ui.rack.insp_subnet"),
                        I18n.get("beyondstorage.ui.rack.insp_router_active"),
                        UiTokens.STATUS_EMERALD
                ));
                rows.add(new CachedRow(
                        I18n.get("beyondstorage.ui.rack.insp_ports"),
                        m.portsUsedOrConsumed() + "P",
                        UiTokens.TEXT_PRIMARY
                ));
                rows.add(new CachedRow(I18n.get("beyondstorage.ui.rack.insp_power"), feText, UiTokens.TEXT_PRIMARY));
                rows.add(new CachedRow(I18n.get("beyondstorage.ui.rack.insp_heat"), heatPair, UiTokens.TEXT_SECONDARY));
            }
            case RackModuleKind.TERMINAL -> {
                rows.add(new CachedRow(
                        I18n.get("beyondstorage.ui.rack.insp_ports"),
                        m.portsUsedOrConsumed() + "P",
                        net.hasPortDeficit() ? UiTokens.STATUS_CRIMSON : UiTokens.STATUS_EMERALD
                ));
                rows.add(new CachedRow(I18n.get("beyondstorage.ui.rack.insp_power"), feText, UiTokens.TEXT_PRIMARY));
                rows.add(new CachedRow(I18n.get("beyondstorage.ui.rack.insp_heat"), heatPair, UiTokens.TEXT_SECONDARY));
            }
            default -> {
                rows.add(new CachedRow(I18n.get("beyondstorage.ui.rack.insp_power"), feText, UiTokens.TEXT_PRIMARY));
                rows.add(new CachedRow(I18n.get("beyondstorage.ui.rack.insp_heat"), heatPair, UiTokens.TEXT_SECONDARY));
            }
        }

        int statusArgb = UiTokens.colorForStatus(m.statusColor());
        return new CachedModuleView(m, span, statusArgb, List.copyOf(rows), footerHint);
    }

    private void buildOverviewRows(RackTelemetryPayload p) {
        this.overviewRows.clear();
        String netIdStr = (p.networkId() > 0L) ? "#" + p.networkId() : I18n.get("beyondstorage.ui.rack.status_offline");
        this.overviewRows.add(new CachedRow(
                I18n.get("beyondstorage.ui.rack.ov_network"),
                netIdStr + " · " + p.rackCount() + " " + I18n.get("beyondstorage.ui.rack.ov_racks"),
                p.networkId() > 0L ? UiTokens.ACCENT_CYAN : UiTokens.STATUS_CRIMSON
        ));
        this.overviewRows.add(new CachedRow(
                I18n.get("beyondstorage.ui.rack.ov_anchor"),
                p.anchorHost() ? I18n.get("beyondstorage.ui.rack.badge_host") : I18n.get("beyondstorage.ui.rack.badge_follower"),
                p.anchorHost() ? UiTokens.STATUS_EMERALD : UiTokens.TEXT_SECONDARY
        ));
        this.overviewRows.add(new CachedRow(
                I18n.get("beyondstorage.ui.rack.ov_ports"),
                p.totalPortsUsed() + " / " + p.totalPortsProvided(),
                p.hasPortDeficit() ? UiTokens.STATUS_CRIMSON : UiTokens.STATUS_EMERALD
        ));
        this.overviewRows.add(new CachedRow(
                I18n.get("beyondstorage.ui.rack.ov_port_breakdown"),
                p.rackLinkPorts() + " / " + p.serverPorts() + " / " + p.externalNodePorts(),
                UiTokens.TEXT_SECONDARY
        ));
        long usedBw = p.usedBandwidthSubUnits() / CoreConstants.SUB_UNITS_PER_BW;
        this.overviewRows.add(new CachedRow(
                I18n.get("beyondstorage.ui.rack.ov_bandwidth"),
                UiNumberFormatter.formatCompact(usedBw) + " / " + UiNumberFormatter.formatCompact(p.totalBandwidthPerTick()) + " BW/t",
                UiTokens.ACCENT_CYAN
        ));
        if (p.creativePowered()) {
            this.overviewRows.add(new CachedRow(
                    I18n.get("beyondstorage.ui.rack.ov_energy"),
                    UiNumberFormatter.formatCompact(p.totalFeDemand()) + " FE/t (∞)",
                    UiTokens.CREATIVE_VIOLET
            ));
            this.overviewRows.add(new CachedRow(
                    I18n.get("beyondstorage.ui.rack.ov_ups"),
                    p.totalUpsCapacityFe() > 0L
                            ? UiNumberFormatter.formatFePair(p.totalUpsStoredFe(), p.totalUpsCapacityFe())
                            : I18n.get("beyondstorage.ui.power.infinite"),
                    UiTokens.CREATIVE_VIOLET
            ));
            this.overviewRows.add(new CachedRow(
                    I18n.get("beyondstorage.ui.rack.ov_autonomy"),
                    "∞",
                    UiTokens.CREATIVE_VIOLET
            ));
        } else {
            String deltaPrefix = p.netFeDelta() > 0L ? "+" : "";
            this.overviewRows.add(new CachedRow(
                    I18n.get("beyondstorage.ui.rack.ov_energy"),
                    UiNumberFormatter.formatCompact(p.totalFeDemand()) + " FE/t (" + deltaPrefix + UiNumberFormatter.formatCompact(p.netFeDelta()) + ")",
                    p.powered() ? UiTokens.STATUS_EMERALD : UiTokens.STATUS_CRIMSON
            ));
            this.overviewRows.add(new CachedRow(
                    I18n.get("beyondstorage.ui.rack.ov_ups"),
                    UiNumberFormatter.formatFePair(p.totalUpsStoredFe(), p.totalUpsCapacityFe()),
                    p.upsDischarging() ? UiTokens.STATUS_AMBER : UiTokens.TEXT_PRIMARY
            ));
            this.overviewRows.add(new CachedRow(
                    I18n.get("beyondstorage.ui.rack.ov_autonomy"),
                    UiNumberFormatter.formatDurationTicks(p.autonomyTicks()),
                    UiTokens.ACCENT_CYAN
            ));
        }
        this.overviewRows.add(new CachedRow(
                I18n.get("beyondstorage.ui.rack.ov_items"),
                UiNumberFormatter.formatCompact(p.totalItemUsed()) + " / " + UiNumberFormatter.formatCompact(p.totalItemCapacity()),
                UiTokens.TEXT_PRIMARY
        ));
        this.overviewRows.add(new CachedRow(
                I18n.get("beyondstorage.ui.rack.ov_fluids"),
                UiNumberFormatter.formatBucketsFromMb(p.totalFluidUsed()) + " / " + UiNumberFormatter.formatBucketsFromMb(p.totalFluidCapacity()),
                UiTokens.ACCENT_CYAN
        ));
    }

    private static String variantName(byte frontVariant) {
        return switch (frontVariant) {
            case ServerFrontVariant.STORAGE -> "STORAGE";
            case ServerFrontVariant.COMPUTE -> "COMPUTE";
            case ServerFrontVariant.GPU -> "GPU";
            case ServerFrontVariant.SXM -> "SXM";
            case ServerFrontVariant.BLADE -> "BLADE";
            default -> "SERVER";
        };
    }

    private void toggleNetworkOverlay() {
        this.networkOverlayOpen = !this.networkOverlayOpen;
        if (this.networkOverviewButton != null) {
            this.networkOverviewButton.setToggled(this.networkOverlayOpen);
        }
        refreshOpenTerminalButton();
    }

    private void updateCarriedPreviewCache() {
        ItemStack carried = this.menu.getCarried();
        if (carried == this.lastCarriedRef && carried.getCount() == this.lastCarriedCount) {
            return;
        }
        this.lastCarriedRef = carried;
        this.lastCarriedCount = carried.getCount();
        this.carriedIsModule = false;
        this.carriedValid = false;
        this.carriedHeightU = 1;

        if (carried.isEmpty() || !carried.is(ModTags.Items.RACK_MODULES)) {
            return;
        }
        this.carriedIsModule = true;

        Minecraft mc = Minecraft.getInstance();
        HardwareLookup lookup = (mc.level != null)
                ? HardwareLookup.fromRegistry(mc.level.registryAccess())
                : id -> Optional.empty();
        Identifier itemId = BuiltInRegistries.ITEM.getKey(carried.getItem());
        Optional<HardwareDefinition> defOpt = lookup.findByItem(itemId);
        if (defOpt.isPresent()) {
            this.carriedHeightU = Math.max(1, Math.min(CoreConstants.RACK_UNITS, defOpt.get().stats().heightU()));
            this.carriedValid = true;
            return;
        }
        ServerHardwareComponent hw = carried.get(ModDataComponents.SERVER_HARDWARE.get());
        if (hw != null) {
            HardwareValidationResult res = HardwareProfileValidator.validate(hw, lookup, ScalingSnapshot.DEFAULT);
            if (res.valid()) {
                this.carriedHeightU = res.profile().orElseThrow().heightU();
                this.carriedValid = true;
            } else {
                // Still show crimson collision preview using chassis height if known.
                this.carriedHeightU = lookup.findByItem(hw.chassisId())
                        .map(d -> Math.max(1, d.stats().heightU()))
                        .orElse(1);
                this.carriedValid = false;
            }
        }
    }

    private int hoveredUAt(double mouseX, double mouseY) {
        int bayLeft = this.leftPos + RACK_BAY_X;
        int bayTop = this.topPos + RACK_GRID_TOP_Y;
        int bayRight = bayLeft + RACK_BAY_W;
        int bayBottom = bayTop + CoreConstants.RACK_UNITS * RACK_ROW_H;
        if (mouseX < bayLeft || mouseX >= bayRight || mouseY < bayTop || mouseY >= bayBottom) {
            return -1;
        }
        int rowFromTop = ((int) mouseY - bayTop) / RACK_ROW_H;
        return Math.max(0, Math.min(CoreConstants.RACK_UNITS - 1, (CoreConstants.RACK_UNITS - 1) - rowFromTop));
    }

    private int rowTopY(int baseU, int heightU) {
        int topU = baseU + heightU - 1;
        return this.topPos + RACK_GRID_TOP_Y + ((CoreConstants.RACK_UNITS - 1) - topU) * RACK_ROW_H;
    }

    private int currentOccupiedMask() {
        return (this.telemetry != null) ? this.telemetry.occupiedMask() : 0;
    }

    private boolean canPreviewPlaceAt(int baseU) {
        if (!this.carriedValid || baseU < 0 || baseU + this.carriedHeightU > CoreConstants.RACK_UNITS) {
            return false;
        }
        return (RackState.spanMask(baseU, this.carriedHeightU) & currentOccupiedMask()) == 0;
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        // Suppress vanilla dark-gray titles; all industrial headers are drawn in extractBackground.
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(g, mouseX, mouseY, partialTick);
        updateCarriedPreviewCache();

        int x = this.leftPos;
        int y = this.topPos;
        int hoveredU = this.networkOverlayOpen ? -1 : hoveredUAt(mouseX, mouseY);

        // Outer window shell with 1 px chamfered corners.
        SharpPanel.drawDeepWindow(g, x, y, this.imageWidth, this.imageHeight);

        // Header bar (20 px).
        g.fill(x + 1, y + 1, x + this.imageWidth - 1, y + UiTokens.HEADER_HEIGHT, UiTokens.PANEL_SURFACE);
        g.horizontalLine(x + 1, x + this.imageWidth - 2, y + UiTokens.HEADER_HEIGHT - 1, UiTokens.BORDER_LINE);
        g.text(this.font, this.headerTitleLabel, x + 6, y + 6, UiTokens.TEXT_PRIMARY, false);
        int netX = x + 6 + this.font.width(this.headerTitleLabel);
        g.text(this.font, this.headerNetText, netX, y + 6, this.headerNetColor, false);

        int rightEdge = x + this.imageWidth - 6;
        int badgeY = y + 4;
        rightEdge = StatusBadge.drawRight(g, this.font, rightEdge, badgeY, this.roleBadgeText, this.roleBadgeColor);
        for (CachedBadge badge : this.warningBadges) {
            rightEdge = StatusBadge.drawRight(g, this.font, rightEdge, badgeY, badge.text(), badge.color());
        }

        // Left: 16U Cabinet View.
        extractRackCabinet(g, x, y, hoveredU);

        // Right Top: Thermal Panel.
        extractThermalPanel(g, x, y);

        // Right Middle: Module Inspector.
        extractModuleInspector(g, x, y, hoveredU);

        // Right Bottom: Inventory Panel + 36 sharp slot frames.
        SharpPanel.drawPanel(g, x + RIGHT_X, y + INV_PANEL_Y, RIGHT_W, INV_PANEL_H);
        for (Slot slot : this.menu.slots) {
            SharpPanel.drawSlotFrame(g, x + slot.x, y + slot.y);
        }
    }

    private void extractRackCabinet(GuiGraphicsExtractor g, int x, int y, int hoveredU) {
        int px = x + RACK_PANEL_X;
        int py = y + RACK_PANEL_Y;
        SharpPanel.drawPanel(g, px, py, RACK_PANEL_W, RACK_PANEL_H);

        // Sub-header strip.
        g.text(this.font, this.rackHeaderLabel, px + 4, py + 3, UiTokens.TEXT_SECONDARY, false);
        int useW = this.font.width(this.rackUsageLabel);
        g.text(this.font, this.rackUsageLabel, px + RACK_PANEL_W - 4 - useW, py + 3, UiTokens.ACCENT_CYAN, false);
        g.horizontalLine(px + 1, px + RACK_PANEL_W - 2, y + RACK_GRID_TOP_Y - 1, UiTokens.BORDER_LINE);

        // Bay background + vertical divider between U-scale and module bays.
        int bayX = x + RACK_BAY_X;
        int gridTop = y + RACK_GRID_TOP_Y;
        int gridBottom = gridTop + CoreConstants.RACK_UNITS * RACK_ROW_H;
        g.fill(bayX, gridTop, bayX + RACK_BAY_W, gridBottom, UiTokens.SLOT_SURFACE);
        g.verticalLine(bayX - 1, gridTop, gridBottom - 1, UiTokens.BORDER_LINE);

        // U-scale labels (15 top -> 00 bottom) and subtle horizontal guides.
        for (int u = 0; u < CoreConstants.RACK_UNITS; u++) {
            int rowY = rowTopY(u, 1);
            int labelColor = (u == hoveredU) ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_SECONDARY;
            g.text(this.font, U_LABELS[u], x + RACK_SCALE_X + 2, rowY + 2, labelColor, false);
            if (u > 0) {
                g.horizontalLine(bayX, bayX + RACK_BAY_W - 1, rowY + RACK_ROW_H - 1, UiTokens.GRID_LINE_SUBTLE);
            }
        }

        // Installed modules spanning heightU * 12 px.
        int hoveredOwner = (hoveredU >= 0) ? this.ownerBaseUBySlot[hoveredU] : -1;
        for (int baseU = 0; baseU < CoreConstants.RACK_UNITS; baseU++) {
            CachedModuleView view = this.moduleByBaseU[baseU];
            if (view == null) {
                continue;
            }
            RackModuleUiEntry m = view.entry();
            int my = rowTopY(baseU, m.heightU());
            int mh = m.heightU() * RACK_ROW_H;
            boolean isSelected = (baseU == this.selectedBaseU);
            boolean isHovered = (baseU == hoveredOwner && !this.carriedIsModule);

            int bg = (isSelected || isHovered) ? UiTokens.MODULE_SELECTED_FILL : UiTokens.PANEL_SURFACE;
            int border = (isSelected || isHovered) ? UiTokens.ACCENT_CYAN : UiTokens.BORDER_LINE;
            g.fill(bayX, my, bayX + RACK_BAY_W, my + mh, bg);
            g.outline(bayX, my, RACK_BAY_W, mh, border);

            // 3x3 px status LED.
            g.fill(bayX + 3, my + 4, bayX + 6, my + 7, view.statusArgb());

            // Type tag.
            int tagColor = (m.moduleKind() == RackModuleKind.SERVER) ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_PRIMARY;
            g.text(this.font, m.typeTag(), bayX + 8, my + 2, tagColor, false);

            int nameX = bayX + 8 + this.font.width(m.typeTag()) + 4;
            if (m.heightU() == 1) {
                int mw = this.font.width(m.shortMetric());
                int maxNameW = (bayX + RACK_BAY_W - 3 - mw - 4) - nameX;
                if (maxNameW > 18) {
                    String clipped = clipToWidth(m.displayName(), maxNameW);
                    g.text(this.font, clipped, nameX, my + 2, UiTokens.TEXT_PRIMARY, false);
                }
                g.text(this.font, m.shortMetric(), bayX + RACK_BAY_W - 3 - mw, my + 2, UiTokens.TEXT_SECONDARY, false);
            } else {
                int maxNameW = bayX + RACK_BAY_W - 3 - nameX;
                if (maxNameW > 12) {
                    String clipped = clipToWidth(m.displayName(), maxNameW);
                    g.text(this.font, clipped, nameX, my + 2, UiTokens.TEXT_PRIMARY, false);
                }
                int line2Y = my + mh - 10;
                g.text(this.font, view.spanLabel(), bayX + 4, line2Y, UiTokens.TEXT_SECONDARY, false);
                int mw = this.font.width(m.shortMetric());
                g.text(this.font, m.shortMetric(), bayX + RACK_BAY_W - 3 - mw, line2Y, UiTokens.TEXT_PRIMARY, false);
            }
        }

        // Live translucent hover preview when holding a module on cursor.
        if (this.carriedIsModule && hoveredU >= 0) {
            boolean ok = canPreviewPlaceAt(hoveredU);
            int clampedTopU = Math.min(CoreConstants.RACK_UNITS - 1, hoveredU + this.carriedHeightU - 1);
            int visibleRows = clampedTopU - hoveredU + 1;
            int prevY = rowTopY(hoveredU, visibleRows);
            int prevH = visibleRows * RACK_ROW_H;
            g.fill(bayX, prevY, bayX + RACK_BAY_W, prevY + prevH,
                    ok ? UiTokens.HOVER_VALID_FILL : UiTokens.HOVER_INVALID_FILL);
            g.outline(bayX, prevY, RACK_BAY_W, prevH,
                    ok ? UiTokens.STATUS_EMERALD : UiTokens.STATUS_CRIMSON);
        }
    }

    private void extractThermalPanel(GuiGraphicsExtractor g, int x, int y) {
        int px = x + RIGHT_X;
        int py = y + THERMAL_Y;
        SharpPanel.drawPanel(g, px, py, RIGHT_W, THERMAL_H);

        g.text(this.font, this.thermalTitle, px + 4, py + 3, UiTokens.TEXT_SECONDARY, false);
        int huW = this.font.width(this.thermalHuReadout);
        g.text(this.font, this.thermalHuReadout, px + RIGHT_W - 4 - huW, py + 3, UiTokens.TEXT_PRIMARY, false);

        RackTelemetryPayload p = this.telemetry;
        int idle = (p != null) ? p.idleHeatHu() : 0;
        int cur = (p != null) ? p.currentHeatHu() : 0;
        int max = (p != null) ? p.maxHeatHu() : 0;
        int cool = (p != null) ? (p.internalCoolingHu() + p.externalCoolingHu()) : 0;
        boolean powered = (p != null) && p.powered();
        TelemetryBar.drawThermalThreePoint(g, px + 4, py + 13, RIGHT_W - 8, 7, idle, cur, max, cool, powered);

        g.text(this.font, this.thermalEffLabel, px + 4, py + 23, this.thermalEffColor, false);
        int imW = this.font.width(this.thermalIdleMaxLabel);
        g.text(this.font, this.thermalIdleMaxLabel, px + RIGHT_W - 4 - imW, py + 23, UiTokens.TEXT_SECONDARY, false);

        String clippedTower = clipToWidth(this.coolingTowerLine, RIGHT_W - 8);
        g.text(this.font, clippedTower, px + 4, py + 33, this.coolingTowerColor, false);
    }

    private void extractModuleInspector(GuiGraphicsExtractor g, int x, int y, int hoveredU) {
        int px = x + RIGHT_X;
        int py = y + INSPECTOR_Y;
        SharpPanel.drawPanel(g, px, py, RIGHT_W, INSPECTOR_H);

        int inspectedBaseU = -1;
        if (!this.carriedIsModule && hoveredU >= 0 && this.ownerBaseUBySlot[hoveredU] >= 0) {
            inspectedBaseU = this.ownerBaseUBySlot[hoveredU];
        } else if (this.selectedBaseU >= 0 && this.moduleByBaseU[this.selectedBaseU] != null) {
            inspectedBaseU = this.selectedBaseU;
        }

        if (inspectedBaseU < 0 || this.moduleByBaseU[inspectedBaseU] == null) {
            g.text(this.font, this.inspectorTitle, px + 4, py + 3, UiTokens.TEXT_SECONDARY, false);
            g.horizontalLine(px + 1, px + RIGHT_W - 2, py + 12, UiTokens.GRID_LINE_SUBTLE);
            g.text(this.font, this.summaryFallbackLine1, px + 4, py + 17, UiTokens.TEXT_PRIMARY, false);
            g.text(this.font, this.summaryFallbackLine2, px + 4, py + 27, UiTokens.TEXT_PRIMARY, false);
            g.text(this.font, clipToWidth(this.summaryFallbackHint, RIGHT_W - 8), px + 4, py + 43, UiTokens.TEXT_SECONDARY, false);
            return;
        }

        CachedModuleView view = this.moduleByBaseU[inspectedBaseU];
        RackModuleUiEntry m = view.entry();

        g.fill(px + 4, py + 5, px + 7, py + 8, view.statusArgb());
        String headLeft = m.typeTag() + " · " + view.spanLabel();
        g.text(this.font, headLeft, px + 9, py + 3, UiTokens.ACCENT_CYAN, false);
        int nameSpace = RIGHT_W - 14 - this.font.width(headLeft);
        if (nameSpace > 16) {
            String shortName = clipToWidth(m.displayName(), nameSpace);
            int nw = this.font.width(shortName);
            g.text(this.font, shortName, px + RIGHT_W - 4 - nw, py + 3, UiTokens.TEXT_PRIMARY, false);
        }
        g.horizontalLine(px + 1, px + RIGHT_W - 2, py + 12, UiTokens.GRID_LINE_SUBTLE);

        int rowY = py + 15;
        boolean showDrawerBadge = (this.telemetry != null && this.telemetry.isDrawerOpenAt(inspectedBaseU));
        boolean reserveDrawerButton = (this.selectedBaseU == inspectedBaseU
                && this.toggleDrawerButton != null
                && this.toggleDrawerButton.visible);
        int maxRows = (view.footerHint() != null || reserveDrawerButton) ? 3 : 5;
        if (showDrawerBadge) {
            StatusBadge.drawRight(
                    g,
                    this.font,
                    px + RIGHT_W - 4,
                    py + 14,
                    I18n.get("beyondstorage.ui.rack.badge_drawer_open"),
                    UiTokens.STATUS_AMBER
            );
        }
        int drawn = 0;
        for (CachedRow row : view.rows()) {
            if (drawn >= maxRows) {
                break;
            }
            g.text(this.font, row.label(), px + 4, rowY, UiTokens.TEXT_SECONDARY, false);
            int valueRightX = (drawn == 0 && showDrawerBadge)
                    ? px + RIGHT_W - 8 - StatusBadge.measureWidth(this.font, I18n.get("beyondstorage.ui.rack.badge_drawer_open"))
                    : px + RIGHT_W - 4;
            int vw = this.font.width(row.value());
            g.text(this.font, row.value(), valueRightX - vw, rowY, row.valueColor(), false);
            rowY += 9;
            drawn++;
        }
        if (view.footerHint() != null && !reserveDrawerButton) {
            g.text(this.font, clipToWidth(view.footerHint(), RIGHT_W - 8), px + 4, py + INSPECTOR_H - 10, UiTokens.STATUS_AMBER, false);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        if (this.networkOverlayOpen) {
            g.nextStratum();
            extractNetworkOverviewModal(g, mouseX, mouseY);
        }
    }

    private void extractNetworkOverviewModal(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        g.fill(x + 1, y + UiTokens.HEADER_HEIGHT, x + this.imageWidth - 1, y + this.imageHeight - 1, UiTokens.MODAL_BACKDROP);

        int mx = x + (this.imageWidth - MODAL_W) / 2;
        int my = y + UiTokens.HEADER_HEIGHT + ((this.imageHeight - UiTokens.HEADER_HEIGHT) - MODAL_H) / 2;
        SharpPanel.draw(g, mx, my, MODAL_W, MODAL_H, UiTokens.PANEL_SURFACE, UiTokens.ACCENT_CYAN, false);

        g.fill(mx + 1, my + 1, mx + MODAL_W - 1, my + 16, UiTokens.BG_DEEP);
        g.horizontalLine(mx + 1, mx + MODAL_W - 2, my + 16, UiTokens.BORDER_LINE);
        g.text(this.font, this.overviewTitle, mx + 6, my + 4, UiTokens.ACCENT_CYAN, false);

        int rowY = my + 22;
        for (CachedRow row : this.overviewRows) {
            g.text(this.font, row.label(), mx + 8, rowY, UiTokens.TEXT_SECONDARY, false);
            int vw = this.font.width(row.value());
            g.text(this.font, row.value(), mx + MODAL_W - 8 - vw, rowY, row.valueColor(), false);
            rowY += 12;
        }

        // Modal [SCHLIESSEN] button.
        int bx = mx + MODAL_W - MODAL_CLOSE_W - 8;
        int by = my + MODAL_H - MODAL_CLOSE_H - 6;
        boolean hovered = mouseX >= bx && mouseX < bx + MODAL_CLOSE_W && mouseY >= by && mouseY < by + MODAL_CLOSE_H;
        g.fill(bx, by, bx + MODAL_CLOSE_W, by + MODAL_CLOSE_H, hovered ? UiTokens.SLOT_SURFACE_HOVER : UiTokens.SLOT_SURFACE);
        g.outline(bx, by, MODAL_CLOSE_W, MODAL_CLOSE_H, hovered ? UiTokens.ACCENT_CYAN : UiTokens.BORDER_LINE);
        int lw = this.font.width(this.closeLabel);
        g.text(this.font, this.closeLabel, bx + (MODAL_CLOSE_W - lw) / 2, by + 3,
                hovered ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_PRIMARY, false);
    }

    @Override
    protected void extractTooltip(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (this.networkOverlayOpen) {
            return;
        }
        super.extractTooltip(g, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (this.networkOverlayOpen) {
            int mx = this.leftPos + (this.imageWidth - MODAL_W) / 2;
            int my = this.topPos + UiTokens.HEADER_HEIGHT + ((this.imageHeight - UiTokens.HEADER_HEIGHT) - MODAL_H) / 2;
            int bx = mx + MODAL_W - MODAL_CLOSE_W - 8;
            int by = my + MODAL_H - MODAL_CLOSE_H - 6;
            boolean onClose = event.x() >= bx && event.x() < bx + MODAL_CLOSE_W
                    && event.y() >= by && event.y() < by + MODAL_CLOSE_H;
            boolean insideModal = event.x() >= mx && event.x() < mx + MODAL_W
                    && event.y() >= my && event.y() < my + MODAL_H;
            if (onClose || !insideModal) {
                toggleNetworkOverlay();
            }
            return true;
        }

        int clickedU = hoveredUAt(event.x(), event.y());
        if (clickedU >= 0) {
            updateCarriedPreviewCache();
            if (this.carriedIsModule && event.button() == 0) {
                if (canPreviewPlaceAt(clickedU)) {
                    ClientPacketDistributor.sendToServer(new RackActionPayload(
                            this.menu.getRackPos(),
                            RackActionPayload.ACTION_PLACE_FROM_CARRIED,
                            clickedU,
                            false
                    ));
                }
                return true;
            }
            if (!this.carriedIsModule && this.menu.getCarried().isEmpty()) {
                int ownerBaseU = this.ownerBaseUBySlot[clickedU];
                if (ownerBaseU >= 0) {
                    if (event.button() == 0 && event.hasShiftDown()) {
                        ClientPacketDistributor.sendToServer(new RackActionPayload(
                                this.menu.getRackPos(),
                                RackActionPayload.ACTION_EXTRACT_AT_U,
                                ownerBaseU,
                                false
                        ));
                    } else if (event.button() == 1) {
                        ClientPacketDistributor.sendToServer(new RackActionPayload(
                                this.menu.getRackPos(),
                                RackActionPayload.ACTION_EXTRACT_AT_U,
                                ownerBaseU,
                                true
                        ));
                    } else if (event.button() == 0) {
                        CachedModuleView mv = this.moduleByBaseU[ownerBaseU];
                        if (doubleClick && mv != null && mv.entry().moduleKind() == RackModuleKind.TERMINAL) {
                            ClientPacketDistributor.sendToServer(new RackActionPayload(
                                    this.menu.getRackPos(),
                                    RackActionPayload.ACTION_OPEN_RACK_TERMINAL,
                                    ownerBaseU,
                                    false
                            ));
                        } else if (doubleClick && mv != null && mv.entry().moduleKind() == RackModuleKind.ROUTER) {
                            ClientPacketDistributor.sendToServer(new RackActionPayload(
                                    this.menu.getRackPos(),
                                    RackActionPayload.ACTION_OPEN_ROUTER_CONFIG,
                                    ownerBaseU,
                                    false
                            ));
                        } else {
                            this.selectedBaseU = (this.selectedBaseU == ownerBaseU) ? -1 : ownerBaseU;
                            refreshOpenTerminalButton();
                        }
                    }
                    return true;
                }
            }
            return true;
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.networkOverlayOpen && event.isEscape()) {
            toggleNetworkOverlay();
            return true;
        }
        return super.keyPressed(event);
    }

    private String clipToWidth(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "…";
        int ellW = this.font.width(ellipsis);
        int end = text.length();
        while (end > 0 && this.font.width(text.substring(0, end)) + ellW > maxWidth) {
            end--;
        }
        return (end == 0) ? ellipsis : text.substring(0, end) + ellipsis;
    }

    private record CachedBadge(String text, int color) {
    }

    private record CachedRow(String label, String value, int valueColor) {
    }

    private record CachedModuleView(
            RackModuleUiEntry entry,
            String spanLabel,
            int statusArgb,
            List<CachedRow> rows,
            @Nullable String footerHint
    ) {
    }
}

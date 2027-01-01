package de.mts.beyondstorage.neoforge.hardware;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.hardware.PcieSlotSpec;
import de.mts.beyondstorage.core.hardware.PcieSlotWidth;
import de.mts.beyondstorage.core.hardware.RiserCageSpec;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.component.BladeHardwareComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareCategory;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.fabric.SwitchLinkCatalog;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Pure, FML-free formatter that builds datacenter-styled tooltip lines for every Beyond Storage
 * hardware item from the synchronized {@code beyondstorage:hardware} registry.
 *
 * <p>Decoupled from {@code BuiltInRegistries} and {@code I18n} via functional interfaces so it is
 * directly unit-testable in headless JUnit 5 tests.
 */
public final class HardwareTooltipFormatter {
    private static final int COMPAT_WRAP_PER_LINE = 3;

    private HardwareTooltipFormatter() {
    }

    public record StyledSpan(String text, int colorArgb) {
        public StyledSpan {
            Objects.requireNonNull(text, "text");
        }
    }

    public record TooltipLine(List<StyledSpan> spans) {
        public TooltipLine {
            spans = List.copyOf(Objects.requireNonNull(spans, "spans"));
        }

        public static TooltipLine single(String text, int colorArgb) {
            return new TooltipLine(List.of(new StyledSpan(text, colorArgb)));
        }

        public static TooltipLine labeled(String label, String value, int valueColor) {
            return new TooltipLine(List.of(
                    new StyledSpan(label + ": ", UiTokens.TEXT_SECONDARY),
                    new StyledSpan(value, valueColor)
            ));
        }

        public String plainText() {
            StringBuilder sb = new StringBuilder();
            for (StyledSpan s : this.spans) {
                sb.append(s.text());
            }
            return sb.toString();
        }
    }

    @FunctionalInterface
    public interface Translator {
        String translate(String key, Object... args);
    }

    @FunctionalInterface
    public interface ItemNameResolver {
        String resolveName(Identifier itemId);
    }

    public record StackTooltipData(
            @Nullable ServerHardwareComponent serverHardware,
            @Nullable BladeHardwareComponent bladeHardware,
            long drivePartitionId,
            long storedEnergyFe,
            boolean isBezel
    ) {
        public static final StackTooltipData EMPTY = new StackTooltipData(null, null, 0L, -1L, false);
    }

    /**
     * Precomputed socket -> compatible boards/blades lookup cache rebuilt only on registry reload.
     */
    public static final class SocketBoardIndex {
        public static final SocketBoardIndex EMPTY = new SocketBoardIndex(Map.of(), List.of());

        private final Map<String, List<Identifier>> hostsBySocket;
        private final List<Identifier> bladeBackplanes;

        private SocketBoardIndex(Map<String, List<Identifier>> hostsBySocket, List<Identifier> bladeBackplanes) {
            this.hostsBySocket = hostsBySocket;
            this.bladeBackplanes = bladeBackplanes;
        }

        public static SocketBoardIndex build(Collection<HardwareDefinition> definitions) {
            if (definitions == null || definitions.isEmpty()) {
                return EMPTY;
            }
            List<HardwareDefinition> sorted = new ArrayList<>();
            for (HardwareDefinition def : definitions) {
                if (def == null) {
                    continue;
                }
                HardwareCategory cat = def.parsedCategory().orElse(null);
                if (cat == HardwareCategory.BOARD || cat == HardwareCategory.BLADE) {
                    sorted.add(def);
                }
            }
            sorted.sort(Comparator
                    .comparingInt((HardwareDefinition d) ->
                            d.parsedCategory().orElse(null) == HardwareCategory.BOARD ? 0 : 1)
                    .thenComparingInt(d -> d.compatibility().minChassisU())
                    .thenComparing(d -> d.item().toString()));

            Map<String, List<Identifier>> map = new LinkedHashMap<>();
            List<Identifier> backplanes = new ArrayList<>();
            for (HardwareDefinition def : sorted) {
                HardwareCategory cat = def.parsedCategory().orElse(null);
                if (cat == HardwareCategory.BOARD && ServerBenchEngine.isBladeBackplane(def)) {
                    backplanes.add(def.item());
                }
                for (String socket : def.compatibility().effectiveSocketIds()) {
                    String norm = socket.trim().toLowerCase(Locale.ROOT);
                    if (!norm.isEmpty() && !"blade_bay".equals(norm)) {
                        map.computeIfAbsent(norm, k -> new ArrayList<>()).add(def.item());
                    }
                }
            }

            Map<String, List<Identifier>> immutable = new HashMap<>(map.size() * 2);
            for (Map.Entry<String, List<Identifier>> e : map.entrySet()) {
                immutable.put(e.getKey(), List.copyOf(e.getValue()));
            }
            return new SocketBoardIndex(Map.copyOf(immutable), List.copyOf(backplanes));
        }

        public List<Identifier> hostsForSocket(String socketId) {
            if (socketId == null || socketId.isBlank()) {
                return List.of();
            }
            return this.hostsBySocket.getOrDefault(socketId.trim().toLowerCase(Locale.ROOT), List.of());
        }

        public List<Identifier> bladeBackplanes() {
            return this.bladeBackplanes;
        }
    }

    public static List<TooltipLine> formatTooltip(
            Identifier itemId,
            @Nullable HardwareDefinition def,
            StackTooltipData stackData,
            SocketBoardIndex index,
            HardwareLookup lookup,
            ScalingSnapshot scaling,
            Translator tr,
            ItemNameResolver names
    ) {
        Objects.requireNonNull(itemId, "itemId");
        StackTooltipData data = (stackData == null) ? StackTooltipData.EMPTY : stackData;
        SocketBoardIndex socketIndex = (index == null) ? SocketBoardIndex.EMPTY : index;
        ScalingSnapshot effectiveScaling = (scaling == null) ? ScalingSnapshot.DEFAULT : scaling;
        List<TooltipLine> lines = new ArrayList<>(8);

        // 10. Assembled Servers (no HardwareDefinition entry for server_1u..4u)
        if (data.serverHardware() != null && ServerBenchEngine.isAssembledServerItemId(itemId)) {
            formatAssembledServer(data.serverHardware(), lookup, effectiveScaling, tr, names, lines);
            return lines;
        }

        // 9h. Cosmetic Server Front Bezels
        if (data.isBezel() || BezelCatalog.isBezelItemId(itemId)) {
            lines.add(TooltipLine.single(tr.translate("beyondstorage.tooltip.bezel.summary"), UiTokens.TEXT_PRIMARY));
            lines.add(TooltipLine.single(tr.translate("beyondstorage.tooltip.bezel.usage"), UiTokens.TEXT_SECONDARY));
            return lines;
        }

        if (def == null) {
            if ("active_cooling_tower".equals(itemId.getPath())) {
                lines.add(new TooltipLine(List.of(
                        new StyledSpan("1,000 HU Air / 2,000 HU Fluid", UiTokens.ACCENT_CYAN),
                        new StyledSpan(" · ", UiTokens.TEXT_SECONDARY),
                        new StyledSpan("300 mB/20t", UiTokens.TEXT_PRIMARY)
                )));
                lines.add(new TooltipLine(List.of(
                        new StyledSpan("320 FE/t", UiTokens.STATUS_AMBER),
                        new StyledSpan(" · ", UiTokens.TEXT_SECONDARY),
                        new StyledSpan("0 HU unpowered", UiTokens.TEXT_SECONDARY)
                )));
                return lines;
            }
            if ("cooling_tower".equals(itemId.getPath())) {
                lines.add(new TooltipLine(List.of(
                        new StyledSpan("600 HU Air / 1,200 HU Fluid", UiTokens.STATUS_EMERALD),
                        new StyledSpan(" · ", UiTokens.TEXT_SECONDARY),
                        new StyledSpan("200 mB/20t", UiTokens.TEXT_PRIMARY)
                )));
                lines.add(new TooltipLine(List.of(
                        new StyledSpan("160 FE/t", UiTokens.STATUS_AMBER),
                        new StyledSpan(" · ", UiTokens.TEXT_SECONDARY),
                        new StyledSpan("0 HU unpowered", UiTokens.TEXT_SECONDARY)
                )));
                return lines;
            }
            if ("creative_item_pool".equals(itemId.getPath())) {
                lines.add(TooltipLine.single(
                        tr.translate("beyondstorage.tooltip.benchmark.creative_header"),
                        UiTokens.CREATIVE_VIOLET
                ));
                lines.add(TooltipLine.single(
                        tr.translate("beyondstorage.tooltip.benchmark.pool_desc"),
                        UiTokens.ACCENT_CYAN
                ));
                lines.add(TooltipLine.single(
                        tr.translate("beyondstorage.tooltip.benchmark.zero_overhead"),
                        UiTokens.TEXT_SECONDARY
                ));
                return lines;
            }
            if ("creative_item_drain".equals(itemId.getPath())) {
                lines.add(TooltipLine.single(
                        tr.translate("beyondstorage.tooltip.benchmark.creative_header"),
                        UiTokens.CREATIVE_VIOLET
                ));
                lines.add(TooltipLine.single(
                        tr.translate("beyondstorage.tooltip.benchmark.drain_desc"),
                        UiTokens.STATUS_AMBER
                ));
                lines.add(TooltipLine.single(
                        tr.translate("beyondstorage.tooltip.benchmark.zero_overhead"),
                        UiTokens.TEXT_SECONDARY
                ));
                return lines;
            }
            if (data.drivePartitionId() > 0L) {
                lines.add(TooltipLine.single(
                        tr.translate("beyondstorage.tooltip.drive.partition", data.drivePartitionId()),
                        UiTokens.STATUS_EMERALD
                ));
            }
            return lines;
        }

        HardwareCategory cat = def.parsedCategory().orElse(null);
        if (cat == null) {
            return lines;
        }

        switch (cat) {
            case RAM -> formatRam(def, tr, lines);
            case CPU -> formatCpu(def, socketIndex, tr, names, lines);
            case BOARD -> formatBoard(def, tr, lines);
            case GPU -> formatGpu(def, tr, lines);
            case CHASSIS -> formatChassis(def, tr, lines);
            case BLADE -> formatBlade(def, data.bladeHardware(), socketIndex, lookup, tr, names, lines);
            case EXPANSION_CARD -> formatCard(def, tr, lines);
            case DRIVE -> formatDrive(def, data.drivePartitionId(), effectiveScaling, tr, lines);
            case SWITCH -> formatSwitch(def, tr, lines);
            case ROUTER -> formatRouter(def, tr, lines);
            case RACK_TERMINAL -> formatRackTerminal(def, tr, lines);
            case COOLING -> formatCooling(def, tr, lines);
            case POWER -> formatPower(def, data.storedEnergyFe(), tr, lines);
            case TRANSCEIVER -> formatTransceiver(def, tr, lines);
            case EXTRACTOR_CORE -> formatExtractorCore(def, tr, lines);
            case FRONT_MODULE -> formatFrontModule(def, tr, lines);
        }

        return lines;
    }

    /**
     * Replaces raw registry IDs ({@code beyondstorage:*}) inside validation issue arguments with
     * localized item display names and formats socket collections cleanly.
     */
    public static Object[] localizeIssueArguments(ValidationIssue issue, ItemNameResolver names) {
        List<Object> raw = issue.arguments();
        if (raw.isEmpty()) {
            return new Object[0];
        }
        Object[] out = new Object[raw.size()];
        for (int i = 0; i < raw.size(); i++) {
            out[i] = localizeArg(raw.get(i), names);
        }
        return out;
    }

    private static Object localizeArg(Object arg, ItemNameResolver names) {
        if (arg instanceof Identifier id) {
            return names.resolveName(id);
        }
        if (arg instanceof Collection<?> col) {
            if (col.isEmpty()) {
                return "—";
            }
            List<String> parts = new ArrayList<>(col.size());
            for (Object item : col) {
                parts.add(String.valueOf(localizeArg(item, names)));
            }
            return String.join("/", parts);
        }
        if (arg instanceof String s && s.contains(":") && !s.contains(" ")) {
            Identifier parsed = Identifier.tryParse(s);
            if (parsed != null) {
                String resolved = names.resolveName(parsed);
                if (resolved != null && !resolved.isBlank()) {
                    return resolved;
                }
            }
        }
        return arg;
    }

    private static void formatRam(HardwareDefinition def, Translator tr, List<TooltipLine> lines) {
        String cap = UiNumberFormatter.formatRamMbSpaced(def.stats().ramMb());
        String type = def.compatibility().memoryType().map(s -> s.toUpperCase(Locale.ROOT)).orElse("RAM");
        lines.add(new TooltipLine(List.of(
                new StyledSpan(tr.translate("beyondstorage.tooltip.label.memory") + ": ", UiTokens.TEXT_SECONDARY),
                new StyledSpan(cap, UiTokens.ACCENT_CYAN),
                new StyledSpan(" · " + type, UiTokens.TEXT_PRIMARY)
        )));
        addPowerHeatLine(def.stats().fePerTick(), def.stats().idleHeatHu(), def.stats().loadHeatHu(), tr, lines);
    }

    private static void formatCpu(
            HardwareDefinition def,
            SocketBoardIndex index,
            Translator tr,
            ItemNameResolver names,
            List<TooltipLine> lines
    ) {
        HardwareDefinition.Stats s = def.stats();
        String profileKey = s.highClock()
                ? "beyondstorage.tooltip.cpu.profile_high_clock"
                : (s.cores() >= 16 ? "beyondstorage.tooltip.cpu.profile_many_core" : "beyondstorage.tooltip.cpu.profile_standard");
        lines.add(new TooltipLine(List.of(
                new StyledSpan(tr.translate("beyondstorage.tooltip.label.cores") + ": ", UiTokens.TEXT_SECONDARY),
                new StyledSpan(Integer.toString(s.cores()), UiTokens.ACCENT_CYAN),
                new StyledSpan(" (" + tr.translate(profileKey) + ")", UiTokens.TEXT_PRIMARY)
        )));

        String ghz = formatGhz(s.clockMhz());
        int stepTicks = CoreConstants.stepTicksForClockMhz(s.clockMhz());
        lines.add(new TooltipLine(List.of(
                new StyledSpan(tr.translate("beyondstorage.tooltip.label.clock") + ": ", UiTokens.TEXT_SECONDARY),
                new StyledSpan(ghz, UiTokens.ACCENT_CYAN),
                new StyledSpan(" · ", UiTokens.TEXT_SECONDARY),
                new StyledSpan(tr.translate("beyondstorage.tooltip.cpu.step_ticks", stepTicks), UiTokens.TEXT_PRIMARY)
        )));

        Set<String> sockets = def.compatibility().effectiveSocketIds();
        if (!sockets.isEmpty()) {
            String socketStr = String.join(", ", sockets);
            lines.add(TooltipLine.labeled(tr.translate("beyondstorage.tooltip.label.socket"), socketStr, UiTokens.TEXT_PRIMARY));

            List<Identifier> compatible = new ArrayList<>();
            for (String socket : sockets) {
                for (Identifier hostId : index.hostsForSocket(socket)) {
                    if (!compatible.contains(hostId)) {
                        compatible.add(hostId);
                    }
                }
            }
            addFitsLines(compatible, tr, names, lines);
        }

        addPowerHeatLine(s.fePerTick(), s.idleHeatHu(), s.loadHeatHu(), tr, lines);
    }

    private static void formatBoard(HardwareDefinition def, Translator tr, List<TooltipLine> lines) {
        HardwareDefinition.Compatibility c = def.compatibility();
        HardwareDefinition.Slots sl = def.slots();
        String slotTypeRaw = c.slotType().orElse("");
        boolean isBladeBackplane = ServerBenchEngine.isBladeBackplane(def);

        List<StyledSpan> formSpans = new ArrayList<>();
        formSpans.add(new StyledSpan(tr.translate("beyondstorage.tooltip.label.min_chassis") + ": ", UiTokens.TEXT_SECONDARY));
        formSpans.add(new StyledSpan(c.minChassisU() + "U", UiTokens.ACCENT_CYAN));
        c.requiredChassisTag().ifPresent(tag ->
                formSpans.add(new StyledSpan(" [" + formatTag(tag) + "]", UiTokens.STATUS_AMBER)));
        lines.add(new TooltipLine(formSpans));

        if (isBladeBackplane) {
            int maxBlades = sl.cpuSockets() > 0 ? sl.cpuSockets() : sl.expansionSlots();
            lines.add(TooltipLine.labeled(
                    tr.translate("beyondstorage.tooltip.label.blade_bays"),
                    maxBlades + "×",
                    UiTokens.ACCENT_CYAN
            ));
        } else {
            Set<String> sockets = c.effectiveSocketIds();
            String sockList = sockets.isEmpty() ? "—" : "[" + String.join(", ", sockets) + "]";
            lines.add(new TooltipLine(List.of(
                    new StyledSpan(tr.translate("beyondstorage.tooltip.label.cpu_sockets") + ": ", UiTokens.TEXT_SECONDARY),
                    new StyledSpan(sl.cpuSockets() + "× ", UiTokens.ACCENT_CYAN),
                    new StyledSpan(sockList, UiTokens.TEXT_PRIMARY)
            )));
        }

        if (sl.ramSlots() > 0) {
            Set<String> memTypes = c.effectiveMemoryTypes();
            String memType;
            if (memTypes.isEmpty()) {
                memType = "RAM";
            } else {
                List<String> upper = new ArrayList<>(memTypes.size());
                for (String m : memTypes) {
                    upper.add(m.toUpperCase(Locale.ROOT));
                }
                memType = String.join("/", upper);
            }
            lines.add(new TooltipLine(List.of(
                    new StyledSpan(tr.translate("beyondstorage.tooltip.label.memory") + ": ", UiTokens.TEXT_SECONDARY),
                    new StyledSpan(sl.ramSlots() + "× ", UiTokens.ACCENT_CYAN),
                    new StyledSpan(tr.translate("beyondstorage.tooltip.board.ram_slots", memType), UiTokens.TEXT_PRIMARY)
            )));
        } else if (isBladeBackplane) {
            lines.add(TooltipLine.labeled(
                    tr.translate("beyondstorage.tooltip.label.memory"),
                    tr.translate("beyondstorage.tooltip.board.ram_via_blades"),
                    UiTokens.TEXT_SECONDARY
            ));
        }

        lines.add(new TooltipLine(List.of(
                new StyledSpan(tr.translate("beyondstorage.tooltip.label.expansion") + ": ", UiTokens.TEXT_SECONDARY),
                new StyledSpan(sl.expansionSlots() + "× " + formatSlotType(slotTypeRaw), UiTokens.TEXT_PRIMARY),
                new StyledSpan(" · ", UiTokens.TEXT_SECONDARY),
                new StyledSpan(tr.translate("beyondstorage.tooltip.lanes_count", sl.pcieLanes()), UiTokens.ACCENT_CYAN)
        )));

        if (sl.onboardSataSasPorts() > 0) {
            lines.add(TooltipLine.labeled(
                    tr.translate("beyondstorage.tooltip.label.native_drives"),
                    sl.onboardSataSasPorts() + "× SATA/SAS",
                    UiTokens.TEXT_PRIMARY
            ));
        } else {
            lines.add(TooltipLine.labeled(
                    tr.translate("beyondstorage.tooltip.label.native_drives"),
                    tr.translate("beyondstorage.tooltip.board.onboard_bays", sl.onboardDrivePorts()),
                    sl.onboardDrivePorts() > 0 ? UiTokens.TEXT_PRIMARY : UiTokens.TEXT_SECONDARY
            ));
        }

        HardwareDefinition.Synergy syn = def.synergy();
        if (syn.minIdenticalGpus() > 0) {
            lines.add(TooltipLine.single(
                    tr.translate("beyondstorage.tooltip.board.synergy",
                            syn.minIdenticalGpus(),
                            formatMult(syn.gcuBonusMultiplier()),
                            formatMult(syn.batchBonusMultiplier()),
                            formatMult(syn.heatPenaltyMultiplier())),
                    UiTokens.STATUS_EMERALD
            ));
        }

        addPowerHeatLine(def.stats().fePerTick(), def.stats().idleHeatHu(), def.stats().loadHeatHu(), tr, lines);
    }

    private static void formatGpu(HardwareDefinition def, Translator tr, List<TooltipLine> lines) {
        String path = def.item().getPath();
        HardwareDefinition.Compatibility c = def.compatibility();
        HardwareDefinition.Stats s = def.stats();
        String slotRaw = c.slotType().orElse("pcie_fh");
        boolean isSxm = slotRaw.equalsIgnoreCase("sxm2") || slotRaw.equalsIgnoreCase("sxm5");

        String roleKey = isSxm
                ? "beyondstorage.tooltip.gpu.role_sxm"
                : (path.contains("_mbc_") ? "beyondstorage.tooltip.gpu.role_mbc" : "beyondstorage.tooltip.gpu.role_vidia");
        lines.add(TooltipLine.single(tr.translate(roleKey), isSxm ? UiTokens.STATUS_EMERALD : UiTokens.TEXT_PRIMARY));

        boolean isLp = slotRaw.equalsIgnoreCase("pcie_lp") || slotRaw.equalsIgnoreCase("lp");
        String formKey;
        if (isSxm) {
            formKey = "beyondstorage.tooltip.gpu.form_sxm";
        } else if (isLp) {
            formKey = c.slotWidth() >= 2
                    ? "beyondstorage.tooltip.gpu.form_lp_dual"
                    : "beyondstorage.tooltip.gpu.form_lp_single";
        } else {
            formKey = c.slotWidth() >= 2
                    ? "beyondstorage.tooltip.gpu.form_fh_dual"
                    : "beyondstorage.tooltip.gpu.form_fh_single";
        }
        lines.add(new TooltipLine(List.of(
                new StyledSpan(tr.translate("beyondstorage.tooltip.label.slot") + ": ", UiTokens.TEXT_SECONDARY),
                new StyledSpan(tr.translate(formKey), UiTokens.TEXT_PRIMARY),
                new StyledSpan(" · ", UiTokens.TEXT_SECONDARY),
                new StyledSpan(tr.translate("beyondstorage.tooltip.lanes_short", c.lanesRequired()), UiTokens.ACCENT_CYAN),
                new StyledSpan(" · Min " + c.minChassisU() + "U", UiTokens.TEXT_SECONDARY)
        )));

        lines.add(new TooltipLine(List.of(
                new StyledSpan(tr.translate("beyondstorage.tooltip.label.batch_factor") + ": ", UiTokens.TEXT_SECONDARY),
                new StyledSpan("×" + s.gpuBatchFactor(), UiTokens.ACCENT_CYAN),
                new StyledSpan(" · ", UiTokens.TEXT_SECONDARY),
                new StyledSpan(UiNumberFormatter.formatCompact(s.gpuGcuPerSec()) + " GCU/s", UiTokens.ACCENT_CYAN)
        )));

        lines.add(TooltipLine.labeled(
                tr.translate("beyondstorage.tooltip.label.max_nodes"),
                UiNumberFormatter.formatCompact(s.gpuMaxNodes()),
                UiTokens.TEXT_PRIMARY
        ));

        if (isSxm) {
            lines.add(TooltipLine.single(tr.translate("beyondstorage.tooltip.gpu.sxm_synergy"), UiTokens.STATUS_EMERALD));
        }

        addPowerHeatLine(s.fePerTick(), s.idleHeatHu(), s.loadHeatHu(), tr, lines);
    }

    private static void formatChassis(HardwareDefinition def, Translator tr, List<TooltipLine> lines) {
        HardwareDefinition.Compatibility c = def.compatibility();
        HardwareDefinition.Slots sl = def.slots();
        List<StyledSpan> heightSpans = new ArrayList<>();
        heightSpans.add(new StyledSpan(tr.translate("beyondstorage.tooltip.label.height") + ": ", UiTokens.TEXT_SECONDARY));
        heightSpans.add(new StyledSpan(def.stats().heightU() + "U", UiTokens.ACCENT_CYAN));
        c.chassisTag().ifPresent(tag ->
                heightSpans.add(new StyledSpan(" [" + formatTag(tag) + "]", UiTokens.STATUS_AMBER)));
        lines.add(new TooltipLine(heightSpans));

        if (sl.frontSlots() > 0) {
            lines.add(TooltipLine.labeled(
                    tr.translate("beyondstorage.tooltip.label.front_slots"),
                    sl.frontSlots() + "×",
                    UiTokens.ACCENT_CYAN
            ));
        }
        if (sl.internalSataSasBays() > 0) {
            lines.add(TooltipLine.labeled(
                    tr.translate("beyondstorage.tooltip.label.internal_bays"),
                    Integer.toString(sl.internalSataSasBays()),
                    UiTokens.TEXT_PRIMARY
            ));
        } else {
            lines.add(TooltipLine.labeled(
                    tr.translate("beyondstorage.tooltip.label.max_drive_bays"),
                    Integer.toString(sl.maxDriveBays()),
                    sl.maxDriveBays() > 0 ? UiTokens.TEXT_PRIMARY : UiTokens.TEXT_SECONDARY
            ));
        }

        String expText = sl.maxExpansionSlots() + "× " + formatSlotType(c.slotType().orElse("pcie_fh"));
        if (c.maxGpus() > 0) {
            expText += " (" + tr.translate("beyondstorage.tooltip.chassis.max_gpus", c.maxGpus()) + ")";
        }
        lines.add(TooltipLine.labeled(tr.translate("beyondstorage.tooltip.label.max_expansion"), expText, UiTokens.TEXT_PRIMARY));
        addPowerHeatLine(def.stats().fePerTick(), def.stats().idleHeatHu(), def.stats().loadHeatHu(), tr, lines);
    }

    private static void formatBlade(
            HardwareDefinition def,
            @Nullable BladeHardwareComponent bladeHw,
            SocketBoardIndex index,
            HardwareLookup lookup,
            Translator tr,
            ItemNameResolver names,
            List<TooltipLine> lines
    ) {
        HardwareDefinition.Compatibility c = def.compatibility();
        HardwareDefinition.Slots sl = def.slots();
        String fitsText = index.bladeBackplanes().isEmpty()
                ? "Board Blade Backplane"
                : joinNames(index.bladeBackplanes(), names);

        lines.add(new TooltipLine(List.of(
                new StyledSpan(tr.translate("beyondstorage.tooltip.label.form_factor") + ": ", UiTokens.TEXT_SECONDARY),
                new StyledSpan("Blade Bay (" + tr.translate("beyondstorage.tooltip.lanes_short", c.lanesRequired()) + ")", UiTokens.ACCENT_CYAN),
                new StyledSpan(" · " + tr.translate("beyondstorage.tooltip.label.fits") + ": ", UiTokens.TEXT_SECONDARY),
                new StyledSpan(fitsText, UiTokens.TEXT_PRIMARY)
        )));

        String socketStr = String.join(", ", c.effectiveSocketIds());
        String memStr = c.memoryType().map(m -> m.toUpperCase(Locale.ROOT)).orElse("DDR5");
        lines.add(TooltipLine.labeled(
                tr.translate("beyondstorage.tooltip.label.capacity"),
                tr.translate("beyondstorage.tooltip.blade.capacity", sl.cpuSockets(), socketStr, sl.ramSlots(), memStr),
                UiTokens.TEXT_PRIMARY
        ));

        addPowerHeatLine(def.stats().fePerTick(), def.stats().idleHeatHu(), def.stats().loadHeatHu(), tr, lines);

        if (bladeHw != null && (!bladeHw.cpuIds().isEmpty() || !bladeHw.ramIds().isEmpty())) {
            int totalCores = 0;
            List<String> cpuNames = new ArrayList<>(bladeHw.cpuIds().size());
            for (Identifier cpuId : bladeHw.cpuIds()) {
                cpuNames.add(names.resolveName(cpuId));
                Optional<HardwareDefinition> cpuDef = lookup.findByItem(cpuId);
                if (cpuDef.isPresent()) {
                    totalCores += Math.max(0, cpuDef.get().stats().cores());
                }
            }
            long ramMb = 0L;
            for (Identifier ramId : bladeHw.ramIds()) {
                Optional<HardwareDefinition> ramDef = lookup.findByItem(ramId);
                if (ramDef.isPresent()) {
                    ramMb += Math.max(0L, ramDef.get().stats().ramMb());
                }
            }
            lines.add(TooltipLine.labeled(
                    tr.translate("beyondstorage.tooltip.label.installed_cpus"),
                    String.join(", ", cpuNames) + " (" + totalCores + "C)",
                    UiTokens.STATUS_EMERALD
            ));
            lines.add(TooltipLine.labeled(
                    tr.translate("beyondstorage.tooltip.label.installed_ram"),
                    UiNumberFormatter.formatRamMbSpaced(ramMb),
                    ramMb > 0L ? UiTokens.ACCENT_CYAN : UiTokens.STATUS_AMBER
            ));
        }
    }

    private static void formatCard(HardwareDefinition def, Translator tr, List<TooltipLine> lines) {
        HardwareDefinition.Compatibility c = def.compatibility();
        HardwareDefinition.Modifiers m = def.modifiers();
        HardwareDefinition.Stats s = def.stats();

        RiserCageSpec riser = HardwareProfileValidator.resolveRiserCage(def);
        if (riser != null) {
            lines.add(TooltipLine.single(
                    tr.translate("beyondstorage.tooltip.riser.summary", riser.requiredChassisU(), riser.slots().size()),
                    UiTokens.ACCENT_CYAN
            ));
            lines.add(TooltipLine.labeled(
                    tr.translate("beyondstorage.tooltip.label.slots"),
                    formatRiserSlotsSummary(riser),
                    UiTokens.TEXT_PRIMARY
            ));
            addPowerHeatLine(s.fePerTick(), s.idleHeatHu(), s.loadHeatHu(), tr, lines);
            return;
        }

        String widthLabel = tr.translate(c.slotWidth() >= 2
                ? "beyondstorage.tooltip.slot_dual"
                : "beyondstorage.tooltip.slot_single");
        boolean isZeroLaneExpander = c.requiresStorageController() && c.lanesRequired() == 0;

        List<StyledSpan> slotSpans = new ArrayList<>();
        slotSpans.add(new StyledSpan(tr.translate("beyondstorage.tooltip.label.slot") + ": ", UiTokens.TEXT_SECONDARY));
        slotSpans.add(new StyledSpan(formatSlotType(c.slotType().orElse("pcie_lp")) + " (" + widthLabel + ")", UiTokens.TEXT_PRIMARY));
        slotSpans.add(new StyledSpan(" · ", UiTokens.TEXT_SECONDARY));
        if (isZeroLaneExpander) {
            slotSpans.add(new StyledSpan(tr.translate("beyondstorage.tooltip.card.zero_pcie_lanes"), UiTokens.STATUS_EMERALD));
        } else {
            slotSpans.add(new StyledSpan(tr.translate("beyondstorage.tooltip.lanes_short", c.lanesRequired()), UiTokens.ACCENT_CYAN));
        }
        if (c.maxPerServer() > 0) {
            slotSpans.add(new StyledSpan(" · " + tr.translate("beyondstorage.tooltip.card.max_per_server", c.maxPerServer()), UiTokens.STATUS_AMBER));
        }
        lines.add(new TooltipLine(slotSpans));

        if (s.nicPorts() > 0 && s.nicPortMbps() > 0) {
            lines.add(TooltipLine.single(
                    tr.translate("beyondstorage.tooltip.nic.ports", s.nicPorts(), formatNicSpeed(s.nicPortMbps())),
                    UiTokens.ACCENT_CYAN
            ));
            if (s.nicPorts() >= 2) {
                lines.add(TooltipLine.single(
                        tr.translate("beyondstorage.tooltip.nic.mlag_ready"),
                        UiTokens.STATUS_EMERALD
                ));
            }
        }

        if (m.addSataPorts() > 0) {
            lines.add(TooltipLine.single(
                    tr.translate("beyondstorage.tooltip.card.sata_ports", m.addSataPorts()),
                    UiTokens.STATUS_EMERALD
            ));
        }
        if (m.addSasPorts() > 0) {
            lines.add(TooltipLine.single(
                    tr.translate("beyondstorage.tooltip.card.sas_ports", m.addSasPorts()),
                    UiTokens.STATUS_EMERALD
            ));
        }
        if (m.addNvmeLanes() > 0) {
            lines.add(TooltipLine.single(
                    tr.translate("beyondstorage.tooltip.card.nvme_lanes", m.addNvmeLanes()),
                    UiTokens.ACCENT_CYAN
            ));
        }
        if (m.addInternalNvmeBays() > 0) {
            lines.add(TooltipLine.single(
                    tr.translate("beyondstorage.tooltip.card.nvme_carrier", m.addInternalNvmeBays()),
                    UiTokens.STATUS_EMERALD
            ));
        }
        if (m.addDriveBays() > 0) {
            if (c.requiresStorageController()) {
                lines.add(TooltipLine.single(
                        tr.translate("beyondstorage.tooltip.card.sas_expander", m.addDriveBays()),
                        UiTokens.STATUS_EMERALD
                ));
            } else {
                lines.add(TooltipLine.single(
                        tr.translate("beyondstorage.tooltip.card.hba", m.addDriveBays()),
                        UiTokens.STATUS_EMERALD
                ));
            }
        } else if (c.requiresStorageController()) {
            lines.add(TooltipLine.single(
                    tr.translate("beyondstorage.tooltip.card.sas_expander_requires_hba"),
                    UiTokens.STATUS_AMBER
            ));
        }
        if (m.addBandwidthPerTick() > 0) {
            lines.add(TooltipLine.single(
                    tr.translate("beyondstorage.tooltip.card.bandwidth", m.addBandwidthPerTick()),
                    UiTokens.ACCENT_CYAN
            ));
        }
        if (Math.abs(m.clockMultiplier() - 1.0) > 1e-6) {
            int clkPct = (int) Math.round((m.clockMultiplier() - 1.0) * 100.0);
            int fePct = (int) Math.round((m.cpuFeMultiplier() - 1.0) * 100.0);
            lines.add(TooltipLine.single(
                    tr.translate("beyondstorage.tooltip.card.overdrive", clkPct, fePct),
                    UiTokens.STATUS_AMBER
            ));
        }
        if (m.idlePowerMultiplier() < 0.999) {
            int pct = (int) Math.round((1.0 - m.idlePowerMultiplier()) * 100.0);
            lines.add(TooltipLine.single(
                    tr.translate("beyondstorage.tooltip.card.eco", pct),
                    UiTokens.STATUS_EMERALD
            ));
        }
        if (m.researchGcuBonusMultiplier() > 1e-6) {
            int pct = (int) Math.round(m.researchGcuBonusMultiplier() * 100.0);
            lines.add(TooltipLine.single(
                    tr.translate("beyondstorage.tooltip.card.research", pct),
                    UiTokens.STATUS_EMERALD
            ));
        }

        addPowerHeatLine(s.fePerTick(), s.idleHeatHu(), s.loadHeatHu(), tr, lines);
    }

    private static String formatRiserSlotsSummary(RiserCageSpec riser) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (PcieSlotSpec slot : riser.slots()) {
            String heightLabel = switch (slot.maxHeight()) {
                case LOW_PROFILE -> "LP";
                case FULL_HEIGHT -> "FH";
                case SXM_MEZZANINE -> "SXM";
            };
            String widthLabel = (slot.maxWidth() == PcieSlotWidth.DOUBLE_SLOT) ? "Dual" : "Single";
            String label = heightLabel + " " + widthLabel;
            counts.merge(label, 1, Integer::sum);
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (!sb.isEmpty()) {
                sb.append(", ");
            }
            sb.append(entry.getValue()).append("x ").append(entry.getKey());
        }
        return sb.toString();
    }

    private static String formatNicSpeed(int mbps) {
        if (mbps >= 1_000 && mbps % 1_000 == 0) {
            return (mbps / 1_000) + "G";
        }
        if (mbps >= 1_000 && mbps % 100 == 0) {
            return String.format(Locale.ROOT, "%.1fG", mbps / 1000.0);
        }
        return mbps + "M";
    }

    private static void formatDrive(
            HardwareDefinition def,
            long partitionId,
            ScalingSnapshot scaling,
            Translator tr,
            List<TooltipLine> lines
    ) {
        long scaledCap = ServerBenchEngine.scaleDriveCapacity(def, scaling);
        boolean fluid = ServerBenchEngine.isFluidDrive(def);
        if (fluid) {
            lines.add(new TooltipLine(List.of(
                    new StyledSpan(tr.translate("beyondstorage.tooltip.drive.fluid") + ": ", UiTokens.TEXT_SECONDARY),
                    new StyledSpan(UiNumberFormatter.formatBucketsFromMb(scaledCap), UiTokens.ACCENT_CYAN),
                    new StyledSpan(" (" + UiNumberFormatter.formatThousands(scaledCap) + " mB)", UiTokens.TEXT_PRIMARY)
            )));
        } else {
            lines.add(new TooltipLine(List.of(
                    new StyledSpan(tr.translate("beyondstorage.tooltip.drive.item") + ": ", UiTokens.TEXT_SECONDARY),
                    new StyledSpan(UiNumberFormatter.formatCompact(scaledCap) + " Items", UiTokens.ACCENT_CYAN)
            )));
        }
        String ff = def.compatibility().formFactor().map(s -> s.trim().toLowerCase(Locale.ROOT)).orElse("");
        String iface = def.compatibility().storageInterface().map(s -> s.trim().toLowerCase(Locale.ROOT)).orElse("");
        if (!ff.isEmpty() || !iface.isEmpty()) {
            String ffLabel = switch (ff) {
                case "lff" -> tr.translate("beyondstorage.tooltip.drive.ff_lff");
                case "sff" -> tr.translate("beyondstorage.tooltip.drive.ff_sff");
                case "nvme" -> tr.translate("beyondstorage.tooltip.drive.ff_nvme");
                default -> ff.toUpperCase(Locale.ROOT);
            };
            String ifaceLabel = switch (iface) {
                case "sata" -> "SATA";
                case "sas" -> "SAS";
                case "nvme" -> "NVMe";
                default -> iface.toUpperCase(Locale.ROOT);
            };
            List<StyledSpan> metaSpans = new ArrayList<>();
            metaSpans.add(new StyledSpan(tr.translate("beyondstorage.tooltip.label.interface") + ": ", UiTokens.TEXT_SECONDARY));
            if (!ffLabel.isEmpty() && !ifaceLabel.isEmpty()) {
                metaSpans.add(new StyledSpan(ffLabel + " · " + ifaceLabel, UiTokens.TEXT_PRIMARY));
            } else {
                metaSpans.add(new StyledSpan(ffLabel + ifaceLabel, UiTokens.TEXT_PRIMARY));
            }
            if (def.stats().driveBandwidthPerTick() > 0) {
                metaSpans.add(new StyledSpan(" · ", UiTokens.TEXT_SECONDARY));
                metaSpans.add(new StyledSpan(
                        tr.translate("beyondstorage.tooltip.label.drive_speed") + ": ",
                        UiTokens.TEXT_SECONDARY
                ));
                metaSpans.add(new StyledSpan(
                        UiNumberFormatter.formatCompact(def.stats().driveBandwidthPerTick()) + " BW/t",
                        UiTokens.ACCENT_CYAN
                ));
            }
            lines.add(new TooltipLine(metaSpans));
        } else if (def.stats().driveBandwidthPerTick() > 0) {
            lines.add(TooltipLine.labeled(
                    tr.translate("beyondstorage.tooltip.label.drive_speed"),
                    UiNumberFormatter.formatCompact(def.stats().driveBandwidthPerTick()) + " BW/t",
                    UiTokens.ACCENT_CYAN
            ));
        }
        addPowerHeatLine(def.stats().fePerTick(), def.stats().idleHeatHu(), def.stats().loadHeatHu(), tr, lines);
        if (partitionId > 0L) {
            lines.add(TooltipLine.single(
                    tr.translate("beyondstorage.tooltip.drive.partition", partitionId),
                    UiTokens.STATUS_EMERALD
            ));
        }
    }

    private static void formatFrontModule(HardwareDefinition def, Translator tr, List<TooltipLine> lines) {
        HardwareDefinition.Slots sl = def.slots();
        HardwareDefinition.Stats s = def.stats();
        boolean anySpecial = false;
        if (s.fanCoolingHu() > 0) {
            lines.add(TooltipLine.single(
                    tr.translate("beyondstorage.tooltip.front.fan", s.fanCoolingHu()),
                    UiTokens.STATUS_EMERALD
            ));
            anySpecial = true;
        }
        if (sl.frontLffBays() > 0) {
            lines.add(TooltipLine.single(
                    tr.translate("beyondstorage.tooltip.front.bay_lff", sl.frontLffBays()),
                    UiTokens.ACCENT_CYAN
            ));
            anySpecial = true;
        }
        if (sl.frontSffBays() > 0) {
            lines.add(TooltipLine.single(
                    tr.translate("beyondstorage.tooltip.front.bay_sff", sl.frontSffBays()),
                    UiTokens.ACCENT_CYAN
            ));
            anySpecial = true;
        }
        if (sl.frontNvmeBays() > 0) {
            lines.add(TooltipLine.single(
                    tr.translate("beyondstorage.tooltip.front.bay_nvme", sl.frontNvmeBays()),
                    UiTokens.ACCENT_CYAN
            ));
            anySpecial = true;
        }
        if (!anySpecial) {
            lines.add(TooltipLine.single(
                    tr.translate("beyondstorage.tooltip.front.blank"),
                    UiTokens.TEXT_SECONDARY
            ));
            return;
        }
        addPowerHeatLine(s.fePerTick(), s.idleHeatHu(), s.loadHeatHu(), tr, lines);
    }

    private static void formatSwitch(HardwareDefinition def, Translator tr, List<TooltipLine> lines) {
        HardwareDefinition.Stats s = def.stats();
        lines.add(new TooltipLine(List.of(
                new StyledSpan(s.heightU() + "U", UiTokens.TEXT_PRIMARY),
                new StyledSpan(" · ", UiTokens.TEXT_SECONDARY),
                new StyledSpan(s.portsProvided() + " Ports", UiTokens.ACCENT_CYAN),
                new StyledSpan(" · ", UiTokens.TEXT_SECONDARY),
                new StyledSpan(UiNumberFormatter.formatCompact(s.bandwidthPerTick()) + " BW/t", UiTokens.ACCENT_CYAN)
        )));
        SwitchLinkCatalog.SwitchLinkSpec spec = SwitchLinkCatalog.lookup(def.item().toString());
        if (spec != null) {
            String speed = formatNicSpeed(spec.linkClassMbps());
            if (spec.uplinkPorts() > 0 && spec.downlinkPorts() > 0) {
                lines.add(TooltipLine.labeled(
                        "Ports",
                        spec.downlinkPorts() + "x " + speed + " + " + spec.uplinkPorts() + "x " + speed + " Uplink",
                        UiTokens.ACCENT_CYAN
                ));
            } else if (spec.totalPorts() > 0) {
                lines.add(TooltipLine.labeled(
                        "Ports",
                        spec.totalPorts() + "x " + speed,
                        UiTokens.ACCENT_CYAN
                ));
            }
            long poeBudget = computeSwitchPoeBudget(spec);
            if (poeBudget > 0L) {
                lines.add(TooltipLine.labeled(
                        "AP PoE Budget",
                        UiNumberFormatter.formatThousands(poeBudget) + " FE/t",
                        UiTokens.STATUS_EMERALD
                ));
            }
        }
        addPowerHeatLine(s.fePerTick(), s.idleHeatHu(), s.loadHeatHu(), tr, lines);
    }

    private static void formatRouter(HardwareDefinition def, Translator tr, List<TooltipLine> lines) {
        HardwareDefinition.Stats s = def.stats();
        lines.add(TooltipLine.single(tr.translate("beyondstorage.tooltip.router.summary", s.heightU()), UiTokens.TEXT_PRIMARY));
        SwitchLinkCatalog.SwitchLinkSpec spec = SwitchLinkCatalog.lookup(def.item().toString());
        if (spec != null) {
            int routedPorts = Math.max(2, spec.totalPorts());
            String speed = formatNicSpeed(spec.linkClassMbps());
            long l3Mbps = spec.l3ThroughputMbps() > 0L
                    ? spec.l3ThroughputMbps()
                    : (long) routedPorts * (long) Math.max(1, spec.linkClassMbps());
            lines.add(new TooltipLine(List.of(
                    new StyledSpan("Ports: ", UiTokens.TEXT_SECONDARY),
                    new StyledSpan(routedPorts + "x " + speed + " Routed", UiTokens.ACCENT_CYAN),
                    new StyledSpan(" · ", UiTokens.TEXT_SECONDARY),
                    new StyledSpan(ServerBenchEngine.formatAggregateGbps(l3Mbps) + " L3", UiTokens.STATUS_EMERALD)
            )));
        }
        addPowerHeatLine(s.fePerTick(), s.idleHeatHu(), s.loadHeatHu(), tr, lines);
    }

    private static long computeSwitchPoeBudget(SwitchLinkCatalog.SwitchLinkSpec spec) {
        if (spec.isL3Router() || spec.classB()) {
            return 0L;
        }
        String lower = spec.itemPath().toLowerCase(Locale.ROOT);
        boolean copperPoe = lower.contains("rj45") || lower.startsWith("switch_acc_") || spec.tier() <= 2;
        if (!copperPoe) {
            return 0L;
        }
        int tier = Math.max(1, spec.tier());
        if (tier <= 1) {
            return 120L;
        }
        if (tier == 2) {
            return 240L;
        }
        if (tier == 3) {
            return 360L;
        }
        return 480L;
    }

    private static void formatRackTerminal(HardwareDefinition def, Translator tr, List<TooltipLine> lines) {
        HardwareDefinition.Stats s = def.stats();
        lines.add(TooltipLine.single(tr.translate("beyondstorage.tooltip.rack_terminal.summary", s.heightU()), UiTokens.TEXT_PRIMARY));
        addPowerHeatLine(s.fePerTick(), s.idleHeatHu(), s.loadHeatHu(), tr, lines);
    }

    private static void formatCooling(HardwareDefinition def, Translator tr, List<TooltipLine> lines) {
        HardwareDefinition.Stats s = def.stats();
        lines.add(new TooltipLine(List.of(
                new StyledSpan(s.heightU() + "U · " + tr.translate("beyondstorage.tooltip.label.cooling") + ": ", UiTokens.TEXT_SECONDARY),
                new StyledSpan("-" + s.coolingCapacityHu() + " HU", UiTokens.STATUS_EMERALD),
                new StyledSpan(" · ", UiTokens.TEXT_SECONDARY),
                new StyledSpan(s.fePerTick() + " FE/t", UiTokens.STATUS_AMBER)
        )));
    }

    private static void formatPower(HardwareDefinition def, long storedEnergyFe, Translator tr, List<TooltipLine> lines) {
        HardwareDefinition.Stats s = def.stats();
        if (s.creativePower()) {
            lines.add(new TooltipLine(List.of(
                    new StyledSpan(s.heightU() + "U · ", UiTokens.TEXT_SECONDARY),
                    new StyledSpan(tr.translate("beyondstorage.tooltip.power.creative_infinite"), UiTokens.CREATIVE_VIOLET)
            )));
            lines.add(TooltipLine.labeled(
                    tr.translate("beyondstorage.tooltip.label.heat"),
                    "0 HU",
                    UiTokens.STATUS_EMERALD
            ));
            return;
        }
        lines.add(new TooltipLine(List.of(
                new StyledSpan(s.heightU() + "U · " + tr.translate("beyondstorage.tooltip.label.capacity") + ": ", UiTokens.TEXT_SECONDARY),
                new StyledSpan(UiNumberFormatter.formatFe(s.energyCapacityFe()), UiTokens.ACCENT_CYAN),
                new StyledSpan(" · I/O: ", UiTokens.TEXT_SECONDARY),
                new StyledSpan(UiNumberFormatter.formatCompact(s.energyIoPerTick()) + " FE/t", UiTokens.TEXT_PRIMARY)
        )));
        long clampedStored = Math.max(0L, Math.min(s.energyCapacityFe(), storedEnergyFe < 0L ? 0L : storedEnergyFe));
        lines.add(TooltipLine.labeled(
                tr.translate("beyondstorage.tooltip.label.stored"),
                UiNumberFormatter.formatFePair(clampedStored, s.energyCapacityFe()),
                clampedStored > 0L ? UiTokens.STATUS_EMERALD : UiTokens.TEXT_SECONDARY
        ));
        if (s.idleHeatHu() > 0 || s.loadHeatHu() > 0) {
            addPowerHeatLine(0, s.idleHeatHu(), s.loadHeatHu(), tr, lines);
        }
    }

    private static void formatTransceiver(HardwareDefinition def, Translator tr, List<TooltipLine> lines) {
        HardwareDefinition.Stats s = def.stats();
        int diameter = s.chunkRadius() * 2 + 1;
        lines.add(new TooltipLine(List.of(
                new StyledSpan(tr.translate("beyondstorage.tooltip.label.range") + ": ", UiTokens.TEXT_SECONDARY),
                new StyledSpan(s.chunkRadius() + " Chunks", UiTokens.ACCENT_CYAN),
                new StyledSpan(" (" + diameter + "×" + diameter + ") · " + s.fePerTick() + " FE/t", UiTokens.TEXT_PRIMARY)
        )));
    }

    private static void formatExtractorCore(HardwareDefinition def, Translator tr, List<TooltipLine> lines) {
        HardwareDefinition.Stats s = def.stats();
        lines.add(new TooltipLine(List.of(
                new StyledSpan(tr.translate("beyondstorage.tooltip.label.output") + ": ", UiTokens.TEXT_SECONDARY),
                new StyledSpan(UiNumberFormatter.formatThousands(s.extractorMbPerSec()) + " mB/s", UiTokens.ACCENT_CYAN),
                new StyledSpan(" (20-Tick Batch) · " + tr.translate("beyondstorage.tooltip.extractor.base_fe", s.fePerTick()), UiTokens.TEXT_PRIMARY)
        )));
    }

    private static void formatAssembledServer(
            ServerHardwareComponent hw,
            HardwareLookup lookup,
            ScalingSnapshot scaling,
            Translator tr,
            ItemNameResolver names,
            List<TooltipLine> lines
    ) {
        if (!hw.customName().isEmpty()) {
            lines.add(TooltipLine.labeled(
                    tr.translate("beyondstorage.tooltip.label.server_name"),
                    hw.customName(),
                    UiTokens.ACCENT_CYAN
            ));
        }
        lines.add(TooltipLine.labeled(
                tr.translate("beyondstorage.tooltip.label.board"),
                names.resolveName(hw.boardId()),
                UiTokens.TEXT_PRIMARY
        ));

        HardwareValidationResult res = HardwareProfileValidator.validate(hw, lookup, scaling);
        if (res.valid() && res.profile().isPresent()) {
            ResolvedServerProfile p = res.profile().get();
            int totalCores = p.highClockCores() + p.manyCoreCores();
            int bestStep = (p.bestHighClockStepTicks() > 0 && p.bestManyCoreStepTicks() > 0)
                    ? Math.min(p.bestHighClockStepTicks(), p.bestManyCoreStepTicks())
                    : Math.max(p.bestHighClockStepTicks(), p.bestManyCoreStepTicks());
            int estMhz = ServerBenchEngine.estimateDisplayClockMhz(bestStep);

            if (p.frontVariant() == ServerFrontVariant.BLADE) {
                lines.add(TooltipLine.labeled(
                        tr.translate("beyondstorage.tooltip.label.blades"),
                        hw.cpuOrBladeIds().size() + "× Blade (" + totalCores + "C)",
                        UiTokens.ACCENT_CYAN
                ));
            } else {
                String cpuVal = hw.cpuOrBladeIds().size() + "× CPU (" + totalCores + "C"
                        + (estMhz > 0 ? " · " + formatGhz(estMhz) : "") + ")";
                lines.add(TooltipLine.labeled(tr.translate("beyondstorage.tooltip.label.cpu"), cpuVal, UiTokens.ACCENT_CYAN));
            }

            if (p.noLocalRamWarning()) {
                lines.add(TooltipLine.labeled(
                        tr.translate("beyondstorage.tooltip.label.ram"),
                        tr.translate("beyondstorage.ui.bench.no_local_ram_hint"),
                        UiTokens.STATUS_AMBER
                ));
            } else {
                lines.add(TooltipLine.labeled(
                        tr.translate("beyondstorage.tooltip.label.ram"),
                        UiNumberFormatter.formatRamMbSpaced(p.totalRamMb()),
                        UiTokens.TEXT_PRIMARY
                ));
            }

            if (!hw.gpuIds().isEmpty()) {
                String gpuVal = hw.gpuIds().size() + "× GPU (×" + p.gpuBatchFactor() + " · "
                        + UiNumberFormatter.formatCompact(p.gpuGcuPerSec()) + " GCU/s)"
                        + (p.sxmSynergyActive() ? " [SXM]" : "");
                lines.add(TooltipLine.labeled(
                        tr.translate("beyondstorage.tooltip.label.gpu"),
                        gpuVal,
                        p.sxmSynergyActive() ? UiTokens.STATUS_EMERALD : UiTokens.ACCENT_CYAN
                ));
            }

            int boundCount = 0;
            for (ServerHardwareComponent.DriveRef ref : hw.drives()) {
                if (ref.partitionId() > 0L) {
                    boundCount++;
                }
            }
            String driveVal = hw.drives().size() + "/" + p.effectiveDriveBays() + " Drives"
                    + (boundCount > 0 ? " (" + boundCount + " bound)" : "");
            lines.add(TooltipLine.labeled(tr.translate("beyondstorage.tooltip.label.drives"), driveVal, UiTokens.TEXT_PRIMARY));

            long storageBwPerTick = p.maxStorageBwUnitsPerTick() / (long) CoreConstants.SUB_UNITS_PER_BW;
            if (storageBwPerTick > 0L) {
                lines.add(TooltipLine.labeled(
                        tr.translate("beyondstorage.tooltip.label.storage_bw"),
                        UiNumberFormatter.formatCompact(storageBwPerTick) + " BW/t",
                        UiTokens.ACCENT_CYAN
                ));
            }
            if (p.storagePriority() != 0) {
                lines.add(TooltipLine.labeled(
                        tr.translate("beyondstorage.tooltip.label.priority"),
                        (p.storagePriority() > 0 ? "+" : "") + p.storagePriority(),
                        UiTokens.ACCENT_CYAN
                ));
            }
            if (p.internalFanCoolingHu() > 0) {
                lines.add(TooltipLine.single(
                        tr.translate("beyondstorage.tooltip.front.fan", p.internalFanCoolingHu()),
                        UiTokens.STATUS_EMERALD
                ));
            }

            ResolvedServerProfile.ServerNicSummary nic = p.nicSummary();
            if (nic.usingFallbackLom()) {
                lines.add(TooltipLine.labeled(
                        "Network",
                        nic.compactLabel() + " (Onboard LOM)",
                        UiTokens.TEXT_SECONDARY
                ));
            } else {
                lines.add(TooltipLine.labeled(
                        "Network",
                        nic.compactLabel() + " (" + ServerBenchEngine.formatAggregateGbps(nic.aggregateMbps()) + ")",
                        p.maxNicPortMbps() >= 40_000 ? UiTokens.ACCENT_CYAN : UiTokens.STATUS_EMERALD
                ));
            }

            addPowerHeatLine(p.fePerTick(), p.idleHeatHu(), p.maxHeatHu(), tr, lines);
        }

        hw.bezelId().ifPresent(bezelId -> {
            if (BezelCatalog.isBezelItemId(bezelId)) {
                lines.add(TooltipLine.single(
                        tr.translate("tooltip.beyondstorage.server_bezel", names.resolveName(bezelId)),
                        UiTokens.TEXT_SECONDARY
                ));
            }
        });
    }

    private static void addFitsLines(
            List<Identifier> compatible,
            Translator tr,
            ItemNameResolver names,
            List<TooltipLine> lines
    ) {
        if (compatible.isEmpty()) {
            return;
        }
        String label = tr.translate("beyondstorage.tooltip.label.fits") + ": ";
        for (int i = 0; i < compatible.size(); i += COMPAT_WRAP_PER_LINE) {
            int end = Math.min(compatible.size(), i + COMPAT_WRAP_PER_LINE);
            String joined = joinNames(compatible.subList(i, end), names);
            if (i == 0) {
                lines.add(new TooltipLine(List.of(
                        new StyledSpan(label, UiTokens.TEXT_SECONDARY),
                        new StyledSpan(joined, UiTokens.STATUS_EMERALD)
                )));
            } else {
                lines.add(TooltipLine.single("  " + joined, UiTokens.STATUS_EMERALD));
            }
        }
    }

    private static void addPowerHeatLine(int fe, int idleHu, int loadHu, Translator tr, List<TooltipLine> lines) {
        List<StyledSpan> spans = new ArrayList<>(5);
        if (fe > 0) {
            spans.add(new StyledSpan(tr.translate("beyondstorage.tooltip.label.power") + ": ", UiTokens.TEXT_SECONDARY));
            spans.add(new StyledSpan(UiNumberFormatter.formatCompact(fe) + " FE/t", UiTokens.STATUS_AMBER));
        }
        if (idleHu > 0 || loadHu > 0) {
            if (!spans.isEmpty()) {
                spans.add(new StyledSpan(" · ", UiTokens.TEXT_SECONDARY));
            }
            spans.add(new StyledSpan(tr.translate("beyondstorage.tooltip.label.heat") + ": ", UiTokens.TEXT_SECONDARY));
            String huText = (loadHu > idleHu)
                    ? idleHu + " / " + loadHu + " HU"
                    : Math.max(idleHu, loadHu) + " HU";
            spans.add(new StyledSpan(huText, UiTokens.TEXT_PRIMARY));
        }
        if (!spans.isEmpty()) {
            lines.add(new TooltipLine(spans));
        }
    }

    private static String joinNames(List<Identifier> ids, ItemNameResolver names) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(names.resolveName(ids.get(i)));
        }
        return sb.toString();
    }

    private static String formatGhz(int clockMhz) {
        return String.format(Locale.ROOT, "%.2f GHz", Math.max(0, clockMhz) / 1000.0);
    }

    private static String formatMult(double mult) {
        return String.format(Locale.ROOT, "×%.2f", mult);
    }

    private static String formatTag(String tag) {
        return tag.toUpperCase(Locale.ROOT);
    }

    public static String formatSlotType(String raw) {
        if (raw == null || raw.isBlank()) {
            return "—";
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "pcie_lp" -> "PCIe LP";
            case "pcie_fh" -> "PCIe FH";
            case "sxm2" -> "SXM2";
            case "sxm5" -> "SXM5";
            case "blade_bay" -> "Blade Bay";
            default -> raw;
        };
    }
}

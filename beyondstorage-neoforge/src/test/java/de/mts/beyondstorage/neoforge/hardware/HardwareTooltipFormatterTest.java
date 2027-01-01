package de.mts.beyondstorage.neoforge.hardware;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.HardwareTooltipFormatter.SocketBoardIndex;
import de.mts.beyondstorage.neoforge.hardware.HardwareTooltipFormatter.StackTooltipData;
import de.mts.beyondstorage.neoforge.hardware.HardwareTooltipFormatter.TooltipLine;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless JUnit 5 verification of {@link HardwareTooltipFormatter} against the real generated
 * {@code beyondstorage:hardware} datapack JSONs and {@code en_us.json} language file.
 */
class HardwareTooltipFormatterTest {
    private static final Path GENERATED_ROOT = Path.of("src/generated/resources");
    private static Map<Identifier, HardwareDefinition> defsByItem;
    private static HardwareLookup lookup;
    private static SocketBoardIndex socketIndex;
    private static Map<String, String> enUs;

    @BeforeAll
    static void loadGeneratedData() throws IOException {
        Path hwDir = GENERATED_ROOT.resolve("data/beyondstorage/beyondstorage/hardware");
        defsByItem = new HashMap<>();
        List<HardwareDefinition> list = new ArrayList<>();
        try (Stream<Path> s = Files.walk(hwDir)) {
            for (Path p : s.filter(Files::isRegularFile).filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                JsonObject json = JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8)).getAsJsonObject();
                HardwareDefinition def = HardwareDefinition.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
                defsByItem.put(def.item(), def);
                list.add(def);
            }
        }
        lookup = HardwareLookup.ofMap(defsByItem);
        socketIndex = SocketBoardIndex.build(list);

        enUs = new HashMap<>();
        JsonObject lang = JsonParser.parseString(
                Files.readString(GENERATED_ROOT.resolve("assets/beyondstorage/lang/en_us.json"), StandardCharsets.UTF_8)
        ).getAsJsonObject();
        for (Map.Entry<String, JsonElement> e : lang.entrySet()) {
            enUs.put(e.getKey(), e.getValue().getAsString());
        }
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("beyondstorage", path);
    }

    private static String translate(String key, Object... args) {
        String pattern = enUs.getOrDefault(key, key);
        if (args == null || args.length == 0) {
            return pattern;
        }
        return pattern.formatted(args);
    }

    private static String itemName(Identifier itemId) {
        String key = "item." + itemId.getNamespace() + "." + itemId.getPath();
        return enUs.getOrDefault(key, itemId.getPath());
    }

    private static String joined(List<TooltipLine> lines) {
        StringBuilder sb = new StringBuilder();
        for (TooltipLine l : lines) {
            sb.append(l.plainText()).append('\n');
        }
        return sb.toString();
    }

    @Test
    void formatsRamCapacityInGbAndGeneration() {
        String ddr1 = joined(HardwareTooltipFormatter.formatTooltip(
                id("ram_ddr1"), defsByItem.get(id("ram_ddr1")), StackTooltipData.EMPTY,
                socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(ddr1.contains("1 GB"), ddr1);
        assertTrue(ddr1.contains("DDR1"), ddr1);

        String ddr3 = joined(HardwareTooltipFormatter.formatTooltip(
                id("ram_ddr3"), defsByItem.get(id("ram_ddr3")), StackTooltipData.EMPTY,
                socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(ddr3.contains("16 GB"), ddr3);
        assertTrue(ddr3.contains("DDR3"), ddr3);

        String ddr5 = joined(HardwareTooltipFormatter.formatTooltip(
                id("ram_ddr5"), defsByItem.get(id("ram_ddr5")), StackTooltipData.EMPTY,
                socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(ddr5.contains("128 GB"), ddr5);
        assertTrue(ddr5.contains("DDR5"), ddr5);
    }

    @Test
    void resolvesCompatibleBoardsAndBladesDynamicallyForCpuSocket() {
        String cpuText = joined(HardwareTooltipFormatter.formatTooltip(
                id("cpu_mbc_epyk_9754"), defsByItem.get(id("cpu_mbc_epyk_9754")), StackTooltipData.EMPTY,
                socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(cpuText.contains("128"), cpuText);
        assertTrue(cpuText.contains("Many-Core"), cpuText);
        assertTrue(cpuText.contains("2.30 GHz"), cpuText);
        assertTrue(cpuText.contains("mbc_g5"), cpuText);
        assertTrue(cpuText.contains("Board M5 Hyper"), cpuText);
        assertTrue(cpuText.contains("Board SXM5 Octa"), cpuText);
        assertTrue(cpuText.contains("Blade Node M5"), cpuText);
        assertFalse(cpuText.contains("Board E5 Hyper"), cpuText);
    }

    @Test
    void formatsBoardLanesNativeDrivesAndSxmSynergy() {
        String m3 = joined(HardwareTooltipFormatter.formatTooltip(
                id("board_m3_dual"), defsByItem.get(id("board_m3_dual")), StackTooltipData.EMPTY,
                socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(m3.contains("48 PCIe Lanes"), m3);
        assertTrue(m3.contains("8 Onboard Bays"), m3);
        assertTrue(m3.contains("DDR3"), m3);

        String sxm5 = joined(HardwareTooltipFormatter.formatTooltip(
                id("board_sxm5_octa"), defsByItem.get(id("board_sxm5_octa")), StackTooltipData.EMPTY,
                socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(sxm5.contains("128 PCIe Lanes"), sxm5);
        assertTrue(sxm5.contains("Synergy"), sxm5);
    }

    @Test
    void formatsGpuStorageCardsAndFrontModuleTooltips() {
        String t4 = joined(HardwareTooltipFormatter.formatTooltip(
                id("gpu_vidia_t4"), defsByItem.get(id("gpu_vidia_t4")), StackTooltipData.EMPTY,
                socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(t4.contains("LP Single-Slot"), t4);
        assertTrue(t4.contains("8 Lanes"), t4);
        assertTrue(t4.contains("Single-Slot"), t4);

        String mi300x = joined(HardwareTooltipFormatter.formatTooltip(
                id("gpu_mbc_mi300x"), defsByItem.get(id("gpu_mbc_mi300x")), StackTooltipData.EMPTY,
                socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(mi300x.contains("Dual-Slot"), mi300x);
        assertTrue(mi300x.contains("16 Lanes"), mi300x);
        assertTrue(mi300x.contains("14.4K GCU/s"), mi300x);

        String sas32 = joined(HardwareTooltipFormatter.formatTooltip(
                id("card_hba_sas_32"), defsByItem.get(id("card_hba_sas_32")), StackTooltipData.EMPTY,
                socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(sas32.contains("PCIe FH"), sas32);
        assertTrue(sas32.contains("8 Lanes"), sas32);
        assertTrue(sas32.contains("+32 SAS Ports"), sas32);

        String carrier8 = joined(HardwareTooltipFormatter.formatTooltip(
                id("card_nvme_carrier_8"), defsByItem.get(id("card_nvme_carrier_8")), StackTooltipData.EMPTY,
                socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(carrier8.contains("PCIe FH"), carrier8);
        assertTrue(carrier8.contains("16 Lanes"), carrier8);
        assertTrue(carrier8.contains("+8 Internal M.2 NVMe Bays"), carrier8);

        String fan = joined(HardwareTooltipFormatter.formatTooltip(
                id("front_fan"), defsByItem.get(id("front_fan")), StackTooltipData.EMPTY,
                socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(fan.contains("-45 HU"), fan);
    }

    @Test
    void formatsDrivePartitionUpsChargeAssembledServerAndLocalizesIssues() {
        String drive = joined(HardwareTooltipFormatter.formatTooltip(
                id("hdd_fluid_t4"), defsByItem.get(id("hdd_fluid_t4")),
                new StackTooltipData(null, null, 42L, -1L, false),
                socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(drive.contains("4.1K B"), drive);
        assertTrue(drive.contains("Partition #42"), drive);

        String ups = joined(HardwareTooltipFormatter.formatTooltip(
                id("power_module_4u"), defsByItem.get(id("power_module_4u")),
                new StackTooltipData(null, null, 0L, 5_000_000L, false),
                socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(ups.contains("16.0 MFE"), ups);
        assertTrue(ups.contains("5.0 / 16.0 MFE"), ups);

        String ups16 = joined(HardwareTooltipFormatter.formatTooltip(
                id("power_module_16u"), defsByItem.get(id("power_module_16u")),
                new StackTooltipData(null, null, 0L, 512_000_000L, false),
                socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(ups16.contains("16U"), ups16);
        assertTrue(ups16.contains("1.0 GFE"), ups16);
        assertTrue(ups16.contains("2.0M FE/t"), ups16);
        assertTrue(ups16.contains("115 / 230 HU"), ups16);
        assertTrue(ups16.contains("Stored:"), ups16);

        String creative = joined(HardwareTooltipFormatter.formatTooltip(
                id("power_module_creative_8u"), defsByItem.get(id("power_module_creative_8u")),
                new StackTooltipData(null, null, 0L, 999_999L, false),
                socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(creative.contains("8U"), creative);
        assertTrue(creative.contains("CREATIVE · INFINITE FE/t"), creative);
        assertTrue(creative.contains("0 HU"), creative);
        assertFalse(creative.contains("Stored"), creative);

        ServerHardwareComponent srv = new ServerHardwareComponent(
                id("chassis_3u"),
                id("board_m5_hyper"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_mbc_epyk_9754"))),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                Optional.of(id("bezel_proline"))
        );
        String srvText = joined(HardwareTooltipFormatter.formatTooltip(
                id("server_3u"), null,
                new StackTooltipData(srv, null, 0L, -1L, false),
                socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(srvText.contains("Board M5 Hyper"), srvText);
        assertTrue(srvText.contains("128C"), srvText);
        assertTrue(srvText.contains("Net Pool"), srvText);
        assertTrue(srvText.contains("ProLine Bezel"), srvText);

        ValidationIssue issue = ValidationIssue.of(
                "beyondstorage.validation.incompatible_cpu_socket",
                "beyondstorage:cpu_exon_5160",
                List.of("exon_g1"),
                List.of("mbc_g3")
        );
        Object[] localized = HardwareTooltipFormatter.localizeIssueArguments(issue, HardwareTooltipFormatterTest::itemName);
        assertEquals("CPU Exon 5160", localized[0]);
        assertEquals("exon_g1", localized[1]);
        assertEquals("mbc_g3", localized[2]);
    }

    @Test
    void formatsAsymmetricSwitchAndUniformSpineTooltips() {
        String arubix6100 = joined(HardwareTooltipFormatter.formatTooltip(
                id("sw_arubix_cx6100_48g_4sfpp"), defsByItem.get(id("sw_arubix_cx6100_48g_4sfpp")),
                StackTooltipData.EMPTY, socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(arubix6100.contains("48x 1G RJ45 + 4x 10G SFP+ Uplink"), arubix6100);
        assertFalse(arubix6100.contains("PoE"), arubix6100);

        String arubix6300 = joined(HardwareTooltipFormatter.formatTooltip(
                id("sw_arubix_cx6300m_48sr5_poe"), defsByItem.get(id("sw_arubix_cx6300m_48sr5_poe")),
                StackTooltipData.EMPTY, socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(arubix6300.contains("48x 10G RJ45 + 4x 25G SFP28 Uplink"), arubix6300);
        assertTrue(arubix6300.contains("960 FE/t"), arubix6300);

        String hpeon5710 = joined(HardwareTooltipFormatter.formatTooltip(
                id("sw_hpeon_ff5710_48xgt_10g"), defsByItem.get(id("sw_hpeon_ff5710_48xgt_10g")),
                StackTooltipData.EMPTY, socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(hpeon5710.contains("48x 10G RJ45 + 6x 100G QSFP28 Uplink"), hpeon5710);

        String leaf48 = joined(HardwareTooltipFormatter.formatTooltip(
                id("switch_leaf_48p_10g"), defsByItem.get(id("switch_leaf_48p_10g")),
                StackTooltipData.EMPTY, socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(leaf48.contains("44x 10G RJ45 + 4x 200G QSFP56 Uplink"), leaf48);

        String arubix8325 = joined(HardwareTooltipFormatter.formatTooltip(
                id("sw_arubix_cx8325_48y8c_25g"), defsByItem.get(id("sw_arubix_cx8325_48y8c_25g")),
                StackTooltipData.EMPTY, socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(arubix8325.contains("48x 25G SFP28 + 8x 100G QSFP28 Uplink"), arubix8325);
        assertFalse(arubix8325.contains("48x 100G"), arubix8325);

        String arubix32c = joined(HardwareTooltipFormatter.formatTooltip(
                id("sw_arubix_cx8325_32c_100g"), defsByItem.get(id("sw_arubix_cx8325_32c_100g")),
                StackTooltipData.EMPTY, socketIndex, lookup, ScalingSnapshot.DEFAULT,
                HardwareTooltipFormatterTest::translate, HardwareTooltipFormatterTest::itemName));
        assertTrue(arubix32c.contains("32x 100G QSFP28"), arubix32c);
        assertFalse(arubix32c.contains("Uplink"), arubix32c);
    }
}

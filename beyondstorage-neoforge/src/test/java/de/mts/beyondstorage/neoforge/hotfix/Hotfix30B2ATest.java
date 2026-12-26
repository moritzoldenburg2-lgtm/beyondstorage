package de.mts.beyondstorage.neoforge.hotfix;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import de.mts.beyondstorage.core.research.ResearchTier;
import de.mts.beyondstorage.neoforge.block.TopLoaderGeometry;
import de.mts.beyondstorage.neoforge.block.TopLoaderLogic;
import de.mts.beyondstorage.neoforge.blockentity.TopLoaderRenderState;
import de.mts.beyondstorage.neoforge.blockentity.TopLoaderRetractScheduler;
import de.mts.beyondstorage.neoforge.client.screen.TerminalSearchFilter;
import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.crafting.NetworkRecipeSyncService;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.BezelCatalog;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.research.ResearchStationBridge;
import de.mts.beyondstorage.neoforge.runtime.KvmAnimationLogic;
import de.mts.beyondstorage.neoforge.runtime.NetworkTopologyService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless, strictly FML-free JUnit 5 verification suite for Hotfix 3.0B2-A.
 */
class Hotfix30B2ATest {
    private static HardwareLookup hardwareLookup;

    private static Identifier bs(String path) {
        return Identifier.fromNamespaceAndPath("beyondstorage", path);
    }

    @BeforeAll
    static void loadHardwareLookup() throws IOException {
        Path hwDir = Path.of("src/generated/resources/data/beyondstorage/beyondstorage/hardware");
        List<HardwareDefinition> defs = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(hwDir)) {
            for (Path file : stream.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                JsonObject json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                defs.add(HardwareDefinition.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
            }
        }
        hardwareLookup = HardwareLookup.ofDefinitions(defs);
    }

    @Test
    void fix1CanonicalStationIdsAndUnifiedKernelRecipeAllocation() {
        Identifier craftingType = Identifier.withDefaultNamespace("crafting");
        Identifier stonecuttingType = Identifier.withDefaultNamespace("stonecutting");
        Identifier craftingTable = Identifier.withDefaultNamespace("crafting_table");
        Identifier stonecutter = Identifier.withDefaultNamespace("stonecutter");

        assertEquals(craftingTable, NetworkRecipeSyncService.inferredStationForRecipeType(craftingType));
        assertEquals(stonecutter, NetworkRecipeSyncService.inferredStationForRecipeType(stonecuttingType));
        assertEquals(craftingTable, NetworkRecipeSyncService.resolveCanonicalStationId(null, craftingType));
        assertEquals(stonecutter, NetworkRecipeSyncService.resolveCanonicalStationId(null, stonecuttingType));

        NetworkTopologyService topo = new NetworkTopologyService();
        short kCraftingFromSync = topo.getOrAllocateKernelId(
                NetworkRecipeSyncService.resolveCanonicalStationId(null, craftingType)
        );
        short kCraftingFromStation = topo.getOrAllocateKernelId(craftingTable);
        assertEquals(kCraftingFromSync, kCraftingFromStation);
        assertTrue(kCraftingFromSync > 0, "Unified kernelId must be > 0 (no SYSTEMIC kernelId=0 shortcut)");

        short kStoneFromSync = topo.getOrAllocateKernelId(
                NetworkRecipeSyncService.resolveCanonicalStationId(null, stonecuttingType)
        );
        short kStoneFromStation = topo.getOrAllocateKernelId(stonecutter);
        assertEquals(kStoneFromSync, kStoneFromStation);
        assertTrue(kStoneFromSync > 0);

        int r1 = topo.getOrAllocateRecipeId(kCraftingFromSync, "minecraft:iron_ingot_from_nuggets");
        int r2 = topo.getOrAllocateRecipeId(kCraftingFromStation, "minecraft:iron_ingot_from_nuggets");
        assertEquals(r1, r2, "Sync and station lookup must share a single unified recipeId");
        assertEquals(2, topo.getKernelIdByStation().size(), "No duplicate SYSTEMIC kernel entry may be created");
    }

    @Test
    void fix4Stage2RecipeAnalysisTierGating() {
        assertFalse(ResearchStationBridge.isStage2RecipeAnalysisTier(ResearchTier.TIER_1_DIRECT));
        assertTrue(ResearchStationBridge.isStage2RecipeAnalysisTier(ResearchTier.TIER_2_RECIPE_ANALYSIS));
    }

    @Test
    void fix6TerminalSearchViewModeStockVsCraftable() {
        assertFalse(TerminalSearchFilter.matchesViewMode(TerminalSearchFilter.VIEW_STOCK_ONLY, 0L, true, false),
                "Blank query in VIEW_STOCK_ONLY must hide 0-stock craftables");
        assertFalse(TerminalSearchFilter.matchesViewMode(TerminalSearchFilter.VIEW_STOCK_ONLY, 0L, false, false),
                "Blank query in VIEW_STOCK_ONLY must hide 0-stock non-craftables");
        assertTrue(TerminalSearchFilter.matchesViewMode(TerminalSearchFilter.VIEW_STOCK_ONLY, 5L, false, false),
                "Blank query in VIEW_STOCK_ONLY must show stocked items");
        assertTrue(TerminalSearchFilter.matchesViewMode(TerminalSearchFilter.VIEW_STOCK_ONLY, 0L, true, true),
                "Non-blank query in VIEW_STOCK_ONLY must include matching 0-stock craftables");
        assertFalse(TerminalSearchFilter.matchesViewMode(TerminalSearchFilter.VIEW_STOCK_ONLY, 0L, false, true),
                "Non-blank query in VIEW_STOCK_ONLY must still hide 0-stock non-craftables");
        assertTrue(TerminalSearchFilter.matchesViewMode(TerminalSearchFilter.VIEW_CRAFTABLE, 0L, true, false));
        assertFalse(TerminalSearchFilter.matchesViewMode(TerminalSearchFilter.VIEW_CRAFTABLE, 12L, false, false));
        assertTrue(TerminalSearchFilter.matchesViewMode(TerminalSearchFilter.VIEW_ALL, 0L, false, false));
    }

    @Test
    void fix7RamFormatterUsesTerabytesAtOrAboveOneMebiByteOfMegabytes() {
        assertEquals("1TB", UiNumberFormatter.formatRamMb(1_048_576L));
        assertEquals("1 TB", UiNumberFormatter.formatRamMbSpaced(1_048_576L));
        assertEquals("17TB", UiNumberFormatter.formatRamMb(17_825_792L));
        assertEquals("17 TB", UiNumberFormatter.formatRamMbSpaced(17_825_792L));
        assertEquals("17.5TB", UiNumberFormatter.formatRamMb(17_825_792L + 524_288L));
        assertEquals("17.5 TB", UiNumberFormatter.formatRamMbSpaced(17_825_792L + 524_288L));
        assertEquals("512 MB", UiNumberFormatter.formatRamMb(512L));
        assertEquals("64GB", UiNumberFormatter.formatRamMb(65_536L));
    }

    @Test
    void fix8TopLoaderReportsFullSasPortUsageWith60Hdds() {
        List<ServerHardwareComponent.DriveRef> sixtyHdds = new ArrayList<>(TopLoaderGeometry.BAY_COUNT);
        for (int i = 0; i < TopLoaderGeometry.BAY_COUNT; i++) {
            sixtyHdds.add(new ServerHardwareComponent.DriveRef(bs("hdd_item_t1"), i + 1, i));
        }
        ServerHardwareComponent hw = new ServerHardwareComponent(
                bs("chassis_4u_storage_cluster"),
                bs("board_storage_backplane"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(bs("cpu_exon_plat_8280"))),
                List.of(bs("ram_ddr4"), bs("ram_ddr5")),
                List.of(),
                List.of(bs("card_hba_sas_32"), bs("card_hba_sas_32")),
                sixtyHdds,
                Optional.empty(),
                Collections.nCopies(4, bs("front_fan")),
                0
        );

        TopLoaderLogic.TopLoaderPortBudget budget = TopLoaderLogic.computeTopLoaderPortBudget(hw, hardwareLookup);
        assertEquals(60, budget.activeSataSasPorts());
        assertEquals(76, budget.totalSasPorts(), "12 onboard SAS + 2x 32 SAS HBA = 76 SAS ports");
        assertEquals(60, budget.usedSasPorts(), "60 HDDs installed must report 60 used SAS ports");
        assertEquals(16, budget.remainingSasPorts());
    }

    @Test
    void fix10KvmDisplayClearsRackBezelThroughoutFlipPhase() {
        for (int t = 15; t <= 26; t++) {
            KvmAnimationLogic.KvmPose pose = KvmAnimationLogic.evaluateDeploy(t);
            float maxZ = KvmAnimationLogic.computeMaxDisplayZPx(pose);
            assertTrue(maxZ < -0.5f, "Expected maxDisplayZPx < -0.5 at tick " + t + ", got " + maxZ);
        }
    }

    @Test
    void fix12TopLoaderRenderStateBezelCodecAnd8TickRetractQueue() {
        List<Byte> frontKinds = List.of((byte) 2, (byte) 2, (byte) 2, (byte) 2);
        List<Byte> bayKinds = new ArrayList<>(Collections.nCopies(TopLoaderGeometry.BAY_COUNT, (byte) 0));
        List<Byte> bayTiers = new ArrayList<>(Collections.nCopies(TopLoaderGeometry.BAY_COUNT, (byte) 0));
        bayKinds.set(0, TopLoaderRenderState.DRIVE_HDD_ITEM);
        bayTiers.set(0, (byte) 3);

        byte expectedBezel = BezelCatalog.MAX_KIND;
        TopLoaderRenderState original = new TopLoaderRenderState(
                4, true, true, frontKinds, 12, bayKinds, bayTiers, expectedBezel
        );
        JsonElement encoded = TopLoaderRenderState.CODEC.encodeStart(JsonOps.INSTANCE, original).getOrThrow();
        TopLoaderRenderState decoded = TopLoaderRenderState.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow();
        assertEquals(original, decoded);
        assertEquals(expectedBezel, decoded.bezelKind());

        TopLoaderRetractScheduler.CountdownQueue queue = new TopLoaderRetractScheduler.CountdownQueue();
        ResourceKey<Level> overworld = ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("overworld"));
        ResourceKey<Level> nether = ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("the_nether"));
        BlockPos rackPos = new BlockPos(3, 64, -7);
        queue.enqueue(overworld, rackPos, 8);
        assertEquals(1, queue.size());
        for (int tick = 1; tick <= 7; tick++) {
            assertTrue(queue.tickAndDrainReady().isEmpty(), "Must not drain before tick 8 (tick " + tick + ")");
            assertEquals(1, queue.size());
        }
        List<TopLoaderRetractScheduler.PendingEntry> ready = queue.tickAndDrainReady();
        assertEquals(1, ready.size());
        assertEquals(overworld, ready.getFirst().dimension());
        assertEquals(rackPos, ready.getFirst().rackPos());
        assertTrue(queue.isEmpty());

        // Drain-all safety (server shutdown path)
        queue.enqueue(overworld, rackPos, 8);
        queue.enqueue(nether, rackPos.above(), 4);
        assertEquals(2, queue.drainAll().size());
        assertTrue(queue.isEmpty());
    }

    @Test
    void fix13ServerRackTopTextureIsXAndYMirrorSymmetric() throws IOException {
        Path topPath = Path.of("src/generated/resources/assets/beyondstorage/textures/block/server_rack_top.png");
        BufferedImage img = ImageIO.read(topPath.toFile());
        assertEquals(16, img.getWidth());
        assertEquals(16, img.getHeight());
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int p = img.getRGB(x, y);
                assertEquals(p, img.getRGB(15 - x, y), "X-mirror mismatch at (" + x + "," + y + ")");
                assertEquals(p, img.getRGB(x, 15 - y), "Y-mirror mismatch at (" + x + "," + y + ")");
            }
        }
    }

    @Test
    void fix11NetworkCableCollarUsesCalmSolidDarkPixels() throws IOException {
        Path collarPath = Path.of("src/generated/resources/assets/beyondstorage/textures/block/network_cable_collar.png");
        BufferedImage img = ImageIO.read(collarPath.toFile());
        assertEquals(16, img.getWidth());
        assertEquals(16, img.getHeight());

        double sum = 0.0;
        double sumSq = 0.0;
        int count = 0;
        int maxLuma = 0;
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int argb = img.getRGB(x, y);
                int alpha = (argb >>> 24) & 0xFF;
                if (alpha == 0) {
                    continue;
                }
                int r = (argb >>> 16) & 0xFF;
                int g = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;
                int luma = (int) Math.round(0.299 * r + 0.587 * g + 0.114 * b);
                sum += luma;
                sumSq += (double) luma * luma;
                count++;
                if (luma > maxLuma) {
                    maxLuma = luma;
                }
            }
        }
        assertTrue(count > 0, "Collar texture must contain opaque pixels");
        double mean = sum / count;
        double variance = (sumSq / count) - (mean * mean);
        double stdDev = Math.sqrt(Math.max(0.0, variance));
        assertTrue(maxLuma < 140, "Collar must not have bright light-gray speckle (maxLuma=" + maxLuma + ")");
        assertTrue(stdDev < 25.0, "Collar must have low luminance variance (stdDev=" + stdDev + ")");
    }
}

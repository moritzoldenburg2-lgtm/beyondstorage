package de.mts.beyondstorage.neoforge.client.dev;

import com.mojang.blaze3d.platform.NativeImage;
import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.TrayStrand;
import de.mts.beyondstorage.core.controlplane.ApHardwareTier;
import de.mts.beyondstorage.core.controlplane.CompiledControlPlaneSnapshot;
import de.mts.beyondstorage.core.controlplane.ControlPlaneDevice;
import de.mts.beyondstorage.core.controlplane.DevicePortDescriptor;
import de.mts.beyondstorage.core.controlplane.DeviceRole;
import de.mts.beyondstorage.core.controlplane.Ipv4Cidr;
import de.mts.beyondstorage.core.controlplane.PortEndpoint;
import de.mts.beyondstorage.core.controlplane.PortMediaKind;
import de.mts.beyondstorage.core.controlplane.RouteDiagnosticCode;
import de.mts.beyondstorage.core.controlplane.RouteTraceResult;
import de.mts.beyondstorage.core.controlplane.RouterInterfaceBinding;
import de.mts.beyondstorage.core.controlplane.SubnetDefinition;
import de.mts.beyondstorage.core.controlplane.SwitchPortConfig;
import de.mts.beyondstorage.core.controlplane.VlanBitset;
import de.mts.beyondstorage.core.controlplane.WirelessClientSession;
import de.mts.beyondstorage.core.controlplane.WirelessSsidConfig;
import de.mts.beyondstorage.core.routing.AclFilterMode;
import de.mts.beyondstorage.core.routing.RoutePermissions;
import de.mts.beyondstorage.core.routing.RouterAclRule;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.block.EnterpriseAccessPointBlock;
import de.mts.beyondstorage.neoforge.block.RackStackPart;
import de.mts.beyondstorage.neoforge.block.ServerRackBlock;
import de.mts.beyondstorage.neoforge.block.TerminalBlock;
import de.mts.beyondstorage.neoforge.blockentity.EnterpriseAccessPointBlockEntity;
import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import de.mts.beyondstorage.neoforge.cabling.CableTrayBlock;
import de.mts.beyondstorage.neoforge.cabling.CableTrayBlockEntity;
import de.mts.beyondstorage.neoforge.cabling.TrayMountPosition;
import de.mts.beyondstorage.neoforge.cabling.TrayVisualTheme;
import de.mts.beyondstorage.neoforge.client.screen.TerminalScreen;
import de.mts.beyondstorage.neoforge.client.ui.desktop.AppWindowFrame;
import de.mts.beyondstorage.neoforge.client.ui.desktop.DesktopAppId;
import de.mts.beyondstorage.neoforge.client.ui.desktop.DesktopViewportLayout;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.component.WirelessTerminalSessionComponent;
import de.mts.beyondstorage.neoforge.controlplane.DevicePortIntrospector;
import de.mts.beyondstorage.neoforge.controlplane.NetworkControlPlaneManager;
import de.mts.beyondstorage.neoforge.controlplane.NetworkControlPlaneManager.ScannedSsid;
import de.mts.beyondstorage.neoforge.fabric.SwitchLinkCatalog;
import de.mts.beyondstorage.neoforge.item.WirelessNetworkTerminalItem;
import de.mts.beyondstorage.neoforge.menu.TerminalAccessSource;
import de.mts.beyondstorage.neoforge.menu.TerminalMenu;
import de.mts.beyondstorage.neoforge.network.controlplane.ControlPlaneDeltaPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.registry.ModItems;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.ManagedNetwork;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/**
 * Automated live Minecraft client smoke harness for BeyondOS multi-subnet datacenter verification.
 *
 * <p>Strictly inactive unless {@code -Dbeyondstorage.liveClientTest=true} is set. When enabled,
 * boots a fresh flat Creative Peaceful world, builds a real 3-subnet datacenter with 3D cable
 * trays, enterprise WiFi access points, and VLAN/ACL firewall rules, verifies live DHCP/PoE/ACL
 * routing, steps through BeyondOS desktop apps capturing OpenGL screenshots, and exits cleanly.</p>
 */
@EventBusSubscriber(modid = BeyondStorageMod.MOD_ID, value = Dist.CLIENT)
public final class LiveClientNetworkSmokeHarness {
    private static final Logger LOGGER = LoggerFactory.getLogger(LiveClientNetworkSmokeHarness.class);
    private static final boolean ENABLED = Boolean.getBoolean("beyondstorage.liveClientTest");
    private static final String LOG_PREFIX = "[BEYONDOS-LIVE-TEST]";
    private static final String WORLD_FOLDER_BASE = "beyondos_live_test";
    private static final File SCREENSHOT_OUTPUT_DIR = new File("/tmp");
    private static final int MAX_CLIENT_TICKS = 1800;
    private static final int JOIN_SETTLE_TICKS = 15;
    private static final int FRAMES_PER_APP = 12;

    private static final DesktopAppId[] APPS_TO_VERIFY = {
            DesktopAppId.NETWORK,
            DesktopAppId.ROUTING,
            DesktopAppId.WIRELESS,
            DesktopAppId.VOLUMES
    };

    private enum Phase {
        IDLE,
        WORLD_CREATING,
        WORLD_SETTLING,
        BUILDING_ON_SERVER,
        WAITING_FOR_TERMINAL_SCREEN,
        STEPPING_APPS,
        CAPTURING_WORLD_VIEW,
        FLUSHING_SCREENSHOTS,
        STOPPING,
        DONE
    }

    private static volatile Phase phase = Phase.IDLE;
    private static volatile String passSummary = "";
    private static volatile String failureReason = "";

    private static int totalClientTicks;
    private static int settleTicks;
    private static int appIndex;
    private static int appFrameCount;
    private static int worldCaptureFrames;
    private static int flushTicks;
    private static final AtomicInteger pendingScreenshots = new AtomicInteger(0);
    private static final AtomicInteger savedScreenshots = new AtomicInteger(0);

    private LiveClientNetworkSmokeHarness() {
    }

    @SubscribeEvent
    public static void onScreenInitPost(ScreenEvent.Init.Post event) {
        if (!ENABLED) {
            return;
        }
        if (phase != Phase.IDLE) {
            return;
        }
        Screen screen = event.getScreen();
        LOGGER.info("{} Screen initialized: {}", LOG_PREFIX, screen.getClass().getName());
        if (screen instanceof AccessibilityOnboardingScreen) {
            phase = Phase.WORLD_CREATING;
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                mc.options.onboardingAccessibilityFinished();
                launchFreshTestWorld(mc, screen);
            });
            return;
        }
        if (!(screen instanceof TitleScreen)) {
            return;
        }
        phase = Phase.WORLD_CREATING;
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> launchFreshTestWorld(mc, screen));
    }

    @SubscribeEvent
    public static void onClientTickPost(ClientTickEvent.Post event) {
        if (!ENABLED) {
            return;
        }
        if (phase == Phase.IDLE || phase == Phase.DONE) {
            return;
        }
        totalClientTicks++;
        if (totalClientTicks > MAX_CLIENT_TICKS) {
            failAndExit("Timed out after " + totalClientTicks + " client ticks in phase " + phase);
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (phase == Phase.WORLD_CREATING) {
            if (mc.getSingleplayerServer() != null && mc.player != null && mc.level != null) {
                LOGGER.info("{} Joined singleplayer world; settling {} ticks...", LOG_PREFIX, JOIN_SETTLE_TICKS);
                settleTicks = 0;
                phase = Phase.WORLD_SETTLING;
            }
            return;
        }

        if (phase == Phase.WORLD_SETTLING) {
            if (mc.getSingleplayerServer() == null || mc.player == null || mc.level == null) {
                return;
            }
            settleTicks++;
            if (settleTicks >= JOIN_SETTLE_TICKS) {
                IntegratedServer server = mc.getSingleplayerServer();
                UUID playerUuid = mc.player.getUUID();
                phase = Phase.BUILDING_ON_SERVER;
                TerminalScreen.requestInitialApp(DesktopAppId.NETWORK);
                server.execute(() -> buildDatacenterAndVerifyOnServer(server, playerUuid));
            }
            return;
        }

        if (phase == Phase.WAITING_FOR_TERMINAL_SCREEN) {
            if (mc.screen instanceof TerminalScreen ts) {
                LOGGER.info("{} TerminalScreen open (size={}x{}, activeApp={})",
                        LOG_PREFIX, ts.width, ts.height, ts.getActiveApp());
                appIndex = 0;
                appFrameCount = 0;
                phase = Phase.STEPPING_APPS;
            }
            return;
        }

        if (phase == Phase.FLUSHING_SCREENSHOTS) {
            flushTicks++;
            if (pendingScreenshots.get() <= 0 || flushTicks >= 60) {
                LOGGER.info("{} ALL LIVE ASSERTIONS PASSED | {} | screenshotsSaved={}",
                        LOG_PREFIX, passSummary, savedScreenshots.get());
                phase = Phase.STOPPING;
                mc.stop();
            }
        }
    }

    @SubscribeEvent
    public static void onRenderFramePost(RenderFrameEvent.Post event) {
        if (!ENABLED) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (phase == Phase.STEPPING_APPS) {
            if (!(mc.screen instanceof TerminalScreen ts)) {
                return;
            }
            DesktopAppId targetApp = APPS_TO_VERIFY[appIndex];
            if (appFrameCount == 0 && ts.getActiveApp() != targetApp) {
                clickSidebarApp(ts, targetApp);
            }
            appFrameCount++;
            if (appFrameCount == 10) {
                DesktopAppId active = ts.getActiveApp();
                if (active != targetApp) {
                    failAndExit("Expected active BeyondOS app " + targetApp + " but found " + active);
                    return;
                }
                captureScreenshot("beyondos_live_" + targetApp.name().toLowerCase(Locale.ROOT) + ".png", mc);
            } else if (appFrameCount >= FRAMES_PER_APP) {
                appIndex++;
                appFrameCount = 0;
                if (appIndex >= APPS_TO_VERIFY.length) {
                    LOGGER.info("{} Stepped through all BeyondOS desktop apps cleanly.", LOG_PREFIX);
                    ts.onClose();
                    worldCaptureFrames = 0;
                    phase = Phase.CAPTURING_WORLD_VIEW;
                } else {
                    clickSidebarApp(ts, APPS_TO_VERIFY[appIndex]);
                }
            }
            return;
        }

        if (phase == Phase.CAPTURING_WORLD_VIEW) {
            worldCaptureFrames++;
            if (worldCaptureFrames == 3) {
                captureScreenshot("beyondos_live_world.png", mc);
                flushTicks = 0;
                phase = Phase.FLUSHING_SCREENSHOTS;
            }
        }
    }

    private static void launchFreshTestWorld(Minecraft mc, Screen parentScreen) {
        try {
            String folderName = prepareFreshWorldFolder(mc.gameDirectory.toPath().resolve("saves"));
            LOGGER.info("{} Creating fresh flat Creative Peaceful world '{}'", LOG_PREFIX, folderName);
            LevelSettings.DifficultySettings diff = new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false);
            LevelSettings settings = new LevelSettings(
                    folderName,
                    GameType.CREATIVE,
                    diff,
                    true,
                    WorldDataConfiguration.DEFAULT
            );
            WorldOptions options = new WorldOptions(1337L, false, false);
            mc.createWorldOpenFlows().createFreshLevel(
                    folderName,
                    settings,
                    options,
                    WorldPresets::createFlatWorldDimensions,
                    parentScreen
            );
        } catch (Throwable t) {
            failAndExit("Failed to launch test world: " + t.getMessage(), t);
        }
    }

    private static String prepareFreshWorldFolder(Path savesDir) throws IOException {
        Files.createDirectories(savesDir);
        Path target = savesDir.resolve(WORLD_FOLDER_BASE);
        if (Files.exists(target)) {
            try (Stream<Path> walk = Files.walk(target)) {
                walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (IOException ignored) {
                    }
                });
            }
        }
        if (Files.exists(target)) {
            return WORLD_FOLDER_BASE + "_" + System.currentTimeMillis();
        }
        return WORLD_FOLDER_BASE;
    }

    private static void clickSidebarApp(TerminalScreen screen, DesktopAppId app) {
        DesktopViewportLayout layout = DesktopViewportLayout.compute(screen.width, screen.height, false);
        DesktopViewportLayout.Rect sb = layout.sidebar();
        boolean compact = layout.compactSidebar();
        int itemH = compact ? AppWindowFrame.NAV_ITEM_HEIGHT_COMPACT : AppWindowFrame.NAV_ITEM_HEIGHT_WIDE;
        double cx = sb.x() + sb.w() * 0.5;
        double cy = sb.y() + AppWindowFrame.NAV_TOP_PAD
                + app.ordinal() * (itemH + AppWindowFrame.NAV_ITEM_GAP)
                + itemH * 0.5;
        screen.mouseClicked(new MouseButtonEvent(cx, cy, new MouseButtonInfo(0, 0)), false);
        LOGGER.info("{} Clicked BeyondOS sidebar '{}' at ({}, {}) -> activeApp={}",
                LOG_PREFIX, app.name(), Math.round(cx), Math.round(cy), screen.getActiveApp());
    }

    private static void captureScreenshot(String fileName, Minecraft mc) {
        pendingScreenshots.incrementAndGet();
        File outFile = new File(SCREENSHOT_OUTPUT_DIR, fileName);
        Screenshot.takeScreenshot(mc.getMainRenderTarget(), 1, image -> {
            try (NativeImage img = image) {
                img.writeToFile(outFile);
                savedScreenshots.incrementAndGet();
                LOGGER.info("{} Saved screenshot {} ({}x{})",
                        LOG_PREFIX, outFile.getAbsolutePath(), img.getWidth(), img.getHeight());
            } catch (Throwable t) {
                LOGGER.warn("{} Failed to write screenshot {}: {}", LOG_PREFIX, outFile.getAbsolutePath(), t.getMessage());
            } finally {
                pendingScreenshots.decrementAndGet();
            }
        });
    }

    private static void buildDatacenterAndVerifyOnServer(IntegratedServer server, UUID playerUuid) {
        try {
            ServerLevel level = server.overworld();
            ServerPlayer player = server.getPlayerList().getPlayer(playerUuid);
            if (player == null) {
                failAndExit("ServerPlayer not found for UUID " + playerUuid);
                return;
            }
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime == null) {
                failAndExit("BeyondStorageRuntimeManager.getActive() returned null");
                return;
            }
            NetworkControlPlaneManager cp = runtime.getControlPlaneManager();
            String dimId = level.dimension().identifier().toString();

            // Place datacenter immediately in front of the player (within 8 blocks of TerminalBlock).
            BlockPos base = player.blockPosition();
            BlockPos origin = new BlockPos(base.getX(), base.getY(), base.getZ() - 4);
            BlockPos coreRackPos = origin;
            BlockPos terminalPos = origin.east(1);
            BlockPos factoryRackPos = origin.east(6);
            BlockPos apWifi7Pos = factoryRackPos.above(2);
            BlockPos researchRackPos = origin.east(3).north(5);
            BlockPos researchBayPos = researchRackPos.east(1);
            BlockPos apEnt25Pos = researchRackPos.above(2);

            // 1. Place physical blocks: Main Core Subnet (VLAN 10) rack + terminal.
            placeRackColumn(level, coreRackPos, Direction.SOUTH);
            BlockState termState = ModBlocks.TERMINAL.get().defaultBlockState()
                    .setValue(TerminalBlock.FACING, Direction.SOUTH)
                    .setValue(TerminalBlock.ONLINE, true);
            level.setBlock(terminalPos, termState, Block.UPDATE_ALL);

            // 2. Place physical 3D cable_tray backbone carrying fiber_om4_100g & cat_6a_10g.
            for (int dx = 2; dx <= 5; dx++) {
                BlockPos trayPos = origin.east(dx);
                Direction westLink = (dx == 2) ? null : Direction.WEST;
                Direction eastLink = (dx == 5) ? null : Direction.EAST;
                boolean branchNorth = (dx == 3);
                placeCableTray(level, trayPos, westLink, eastLink, branchNorth ? Direction.NORTH : null, null,
                        dx == 2 ? Direction.WEST : null,
                        dx == 5 ? Direction.EAST : null);
            }
            for (int dz = 1; dz <= 4; dz++) {
                BlockPos trayPos = origin.east(3).north(dz);
                Direction southLink = Direction.SOUTH;
                Direction northLink = (dz == 4) ? null : Direction.NORTH;
                placeCableTray(level, trayPos, null, null, northLink, southLink,
                        null,
                        dz == 4 ? Direction.NORTH : null);
            }

            // 3. Place Subnet 2 (VLAN 20 - Factory-North) rack + ap_wifi7_10g.
            placeRackColumn(level, factoryRackPos, Direction.SOUTH);
            BlockState ap7State = ModBlocks.AP_WIFI7_10G.get().defaultBlockState()
                    .setValue(EnterpriseAccessPointBlock.FACING, Direction.SOUTH);
            level.setBlock(apWifi7Pos, ap7State, Block.UPDATE_ALL);

            // 4. Place Subnet 3 (VLAN 30 - Research-DMZ) rack + research_bay + ap_enterprise_25g.
            placeRackColumn(level, researchRackPos, Direction.SOUTH);
            level.setBlock(researchBayPos, ModBlocks.RESEARCH_BAY.get().defaultBlockState(), Block.UPDATE_ALL);
            BlockState ap25State = ModBlocks.AP_ENTERPRISE_25G.get().defaultBlockState()
                    .setValue(EnterpriseAccessPointBlock.FACING, Direction.SOUTH);
            level.setBlock(apEnt25Pos, ap25State, Block.UPDATE_ALL);

            // Position player overlooking the datacenter and within TerminalBlock distance.
            player.teleportTo(
                    level,
                    origin.getX() + 2.5,
                    origin.getY() + 1.0,
                    origin.getZ() + 4.5,
                    java.util.Set.of(),
                    180.0f,
                    12.0f,
                    false
            );

            // Sync placed Enterprise Access Points with NetworkControlPlaneManager.
            if (!(level.getBlockEntity(apWifi7Pos) instanceof EnterpriseAccessPointBlockEntity apWifi7Be)) {
                failAndExit("Missing EnterpriseAccessPointBlockEntity at " + apWifi7Pos);
                return;
            }
            apWifi7Be.setCustomName("AP-Factory-North");
            long apWifi7Id = runtime.syncEnterpriseAccessPoint(level, apWifi7Pos, apWifi7Be);

            if (!(level.getBlockEntity(apEnt25Pos) instanceof EnterpriseAccessPointBlockEntity apEnt25Be)) {
                failAndExit("Missing EnterpriseAccessPointBlockEntity at " + apEnt25Pos);
                return;
            }
            apEnt25Be.setCustomName("AP-Research-DMZ");
            long apEnt25Id = runtime.syncEnterpriseAccessPoint(level, apEnt25Pos, apEnt25Be);

            // Give player a Wireless Network Terminal in main hand.
            ItemStack wirelessStack = new ItemStack(ModItems.WIRELESS_NETWORK_TERMINAL.get());
            player.setItemInHand(InteractionHand.MAIN_HAND, wirelessStack);

            // 5. Ensure all placed racks are registered with the runtime & assert Clean-Cut isolation.
            require(runtime.isUseExplicitControlPlane(),
                    "BeyondStorageRuntimeManager must default to explicit control-plane mode on live servers");
            ServerRackBlockEntity coreBottomBe = ensureRackRegistered(level, coreRackPos);
            ServerRackBlockEntity coreTopBe = ensureRackRegistered(level, coreRackPos.above());
            ServerRackBlockEntity factoryBe = ensureRackRegistered(level, factoryRackPos);
            ensureRackRegistered(level, factoryRackPos.above());
            ServerRackBlockEntity researchBe = ensureRackRegistered(level, researchRackPos);
            ensureRackRegistered(level, researchRackPos.above());

            NodePos coreRackNode = NodePos.of(level.dimension(), coreRackPos);
            NodePos coreTopNode = NodePos.of(level.dimension(), coreRackPos.above());
            NodePos factoryRackNode = NodePos.of(level.dimension(), factoryRackPos);
            NodePos researchRackNode = NodePos.of(level.dimension(), researchRackPos);
            NodePos terminalNode = NodePos.of(level.dimension(), terminalPos);

            long coreNetId = requireNetworkId(runtime, coreRackNode, "coreRackPos");
            long coreTopNetId = requireNetworkId(runtime, coreTopNode, "coreRackPos.above()");
            long factoryNetId = requireNetworkId(runtime, factoryRackNode, "factoryRackPos");
            long researchNetId = requireNetworkId(runtime, researchRackNode, "researchRackPos");
            require(coreTopNetId == coreNetId,
                    "Stacked core rack segments must share a ManagedNetwork (" + coreNetId + " vs " + coreTopNetId + ")");
            require(coreNetId != factoryNetId && coreNetId != researchNetId && factoryNetId != researchNetId,
                    "Clean-Cut isolation violated: racks bridged by cable_tray merged into the same ManagedNetwork ("
                            + coreNetId + ", " + factoryNetId + ", " + researchNetId + ")");

            // Mount real physical modules via tryInsertModuleFromMenu (triggers auto-discovery).
            mountModule(level, player, coreBottomBe, new ItemStack(ModItems.POWER_MODULE_CREATIVE_8U.get()), 0, "power_module_creative_8u@coreU0");
            mountModule(level, player, coreBottomBe, new ItemStack(itemByPath("router_core_8p_100g")), 8, "router_core_8p_100g@coreU8");
            mountModule(level, player, coreBottomBe, new ItemStack(itemByPath("switch_acc_24p_1g")), 10, "switch_acc_24p_1g@coreU10");

            ItemStack nvmeServer = buildServerStack("server_1u", new ServerHardwareComponent(
                    id("chassis_1u"),
                    id("board_e1_entry"),
                    List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_5160"))),
                    List.of(id("ram_ddr1"), id("ram_ddr1")),
                    List.of(),
                    List.of(id("card_nvme_expander_8")),
                    List.of(
                            new ServerHardwareComponent.DriveRef(id("nvme_item_t3"), runtime.allocatePartitionId(), 0),
                            new ServerHardwareComponent.DriveRef(id("nvme_item_t3"), runtime.allocatePartitionId(), 1)
                    ),
                    Optional.empty(),
                    List.of(id("front_bay_nvme")),
                    10,
                    "NVMe-Hot-01"
            ));
            ItemStack bulkServer = buildServerStack("server_4u", new ServerHardwareComponent(
                    id("chassis_4u_storage_cluster"),
                    id("board_storage_backplane"),
                    List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_e5_2680"))),
                    List.of(id("ram_ddr5"), id("ram_ddr5")),
                    List.of(),
                    List.of(id("card_hba_sas_32")),
                    List.of(
                            new ServerHardwareComponent.DriveRef(id("hdd_item_t6"), runtime.allocatePartitionId(), 0),
                            new ServerHardwareComponent.DriveRef(id("hdd_item_t6"), runtime.allocatePartitionId(), 1),
                            new ServerHardwareComponent.DriveRef(id("hdd_item_t6"), runtime.allocatePartitionId(), 2),
                            new ServerHardwareComponent.DriveRef(id("hdd_item_t6"), runtime.allocatePartitionId(), 3)
                    ),
                    Optional.empty(),
                    List.of(id("front_fan"), id("front_fan"), id("front_fan"), id("front_fan")),
                    -10,
                    "Bulk-Archive-01"
            ));
            mountModule(level, player, coreTopBe, nvmeServer, 0, "NVMe-Hot-01@coreTopU0");
            mountModule(level, player, coreTopBe, bulkServer, 4, "Bulk-Archive-01@coreTopU4");

            mountModule(level, player, factoryBe, new ItemStack(ModItems.POWER_MODULE_CREATIVE_8U.get()), 0, "power_module_creative_8u@factoryU0");
            mountModule(level, player, factoryBe, new ItemStack(itemByPath("switch_acc_8p_1g")), 8, "switch_acc_8p_1g@factoryU8");
            ItemStack computeServer = buildServerStack("server_2u", new ServerHardwareComponent(
                    id("chassis_2u"),
                    id("board_e2_std"),
                    List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_x5460"))),
                    List.of(id("ram_ddr2"), id("ram_ddr2")),
                    List.of(),
                    List.of(),
                    List.of(new ServerHardwareComponent.DriveRef(id("sata_ssd_item_t2"), runtime.allocatePartitionId(), 0)),
                    Optional.empty(),
                    List.of(id("front_bay_sff"), id("front_bay_sff")),
                    0,
                    "Factory-Compute-01"
            ));
            mountModule(level, player, factoryBe, computeServer, 10, "Factory-Compute-01@factoryU10");

            mountModule(level, player, researchBe, new ItemStack(ModItems.POWER_MODULE_CREATIVE_8U.get()), 0, "power_module_creative_8u@researchU0");
            mountModule(level, player, researchBe, new ItemStack(itemByPath("switch_acc_8p_1g")), 8, "switch_acc_8p_1g@researchU8");
            ItemStack gpuServer = buildServerStack("server_4u", new ServerHardwareComponent(
                    id("chassis_4u_sxm"),
                    id("board_sxm5_octa"),
                    List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_plat_8592"))),
                    List.of(id("ram_ddr5"), id("ram_ddr5"), id("ram_ddr5"), id("ram_ddr5")),
                    List.of(id("gpu_vidia_h100_sxm"), id("gpu_vidia_h100_sxm")),
                    List.of(),
                    List.of(),
                    Optional.empty(),
                    List.of(),
                    0,
                    "Research-GPU-01"
            ));
            mountModule(level, player, researchBe, gpuServer, 10, "Research-GPU-01@researchU10");

            // Ensure storage drives are stocked with real items on the core rack ManagedNetwork.
            long stockedDiamonds = insertStockedItem(runtime, coreNetId, Items.DIAMOND, 4096, level);
            long stockedIron = insertStockedItem(runtime, coreNetId, Items.IRON_INGOT, 32768, level);
            long stockedRedstone = insertStockedItem(runtime, coreNetId, Items.REDSTONE, 16384, level);
            require(stockedDiamonds == 4096L, "Expected 4096 diamonds stocked, got " + stockedDiamonds);
            require(stockedIron == 32768L, "Expected 32768 iron stocked, got " + stockedIron);
            require(stockedRedstone == 16384L, "Expected 16384 redstone stocked, got " + stockedRedstone);

            // Assert no duplicate auto-discovered control-plane nodes at any (NodePos, baseU).
            Set<String> seenSlots = new HashSet<>();
            for (ControlPlaneDevice dev : cp.getDevices()) {
                NodePos devPos = cp.getDevicePosition(dev.deviceNodeId());
                if (devPos != null && dev.baseU() >= 0) {
                    String slotKey = devPos + "@" + dev.baseU();
                    require(seenSlots.add(slotKey), "Duplicate control-plane device registered at " + slotKey);
                }
            }

            long routerId = findDeviceIdAt(cp, coreRackNode, 8, DeviceRole.L3_ROUTER);
            long leafSw1Id = findDeviceIdAt(cp, coreRackNode, 10, DeviceRole.SWITCH);
            long nvmeId = findDeviceIdAt(cp, coreTopNode, 0, DeviceRole.SERVER);
            long bulkId = findDeviceIdAt(cp, coreTopNode, 4, DeviceRole.SERVER);
            long poeSw2Id = findDeviceIdAt(cp, factoryRackNode, 8, DeviceRole.SWITCH);
            long computeId = findDeviceIdAt(cp, factoryRackNode, 10, DeviceRole.SERVER);
            long poeSw3Id = findDeviceIdAt(cp, researchRackNode, 8, DeviceRole.SWITCH);
            long gpuId = findDeviceIdAt(cp, researchRackNode, 10, DeviceRole.SERVER);

            long termNodeId = findOptionalDeviceIdAt(cp, terminalNode, -1, DeviceRole.TERMINAL);
            if (termNodeId <= 0L) {
                termNodeId = runtime.autoRegisterDeviceForRackOrBlock(
                        terminalNode, "terminal", "Core-Terminal", DeviceRole.TERMINAL,
                        -1, 0L, 0, true, null, null
                );
            }

            SwitchLinkCatalog.SwitchLinkSpec routerSpec = SwitchLinkCatalog.lookup("router_core_8p_100g");
            SwitchLinkCatalog.SwitchLinkSpec leafSpec = SwitchLinkCatalog.lookup("switch_acc_24p_1g");
            SwitchLinkCatalog.SwitchLinkSpec poeSwSpec = SwitchLinkCatalog.lookup("switch_acc_8p_1g");
            require(routerSpec != null, "Missing SwitchLinkSpec for router_core_8p_100g");
            require(leafSpec != null, "Missing SwitchLinkSpec for switch_acc_24p_1g");
            require(poeSwSpec != null, "Missing SwitchLinkSpec for switch_acc_8p_1g");

            // 6. Define 3 Subnets: VLAN 10 Core-Storage, VLAN 20 Factory-North, VLAN 30 Research-DMZ.
            SubnetDefinition coreSubnet = cp.upsertSubnet(new SubnetDefinition(
                    0, "Core-Storage", 10,
                    Ipv4Cidr.parse("10.0.10.0"), 24, Ipv4Cidr.parse("10.0.10.1"),
                    true, Ipv4Cidr.parse("10.0.10.100"), Ipv4Cidr.parse("10.0.10.250")
            ));
            SubnetDefinition factorySubnet = cp.upsertSubnet(new SubnetDefinition(
                    0, "Factory-North", 20,
                    Ipv4Cidr.parse("10.0.20.0"), 24, Ipv4Cidr.parse("10.0.20.1"),
                    true, Ipv4Cidr.parse("10.0.20.100"), Ipv4Cidr.parse("10.0.20.250")
            ));
            SubnetDefinition researchSubnet = cp.upsertSubnet(new SubnetDefinition(
                    0, "Research-DMZ", 30,
                    Ipv4Cidr.parse("10.0.30.0"), 24, Ipv4Cidr.parse("10.0.30.1"),
                    true, Ipv4Cidr.parse("10.0.30.100"), Ipv4Cidr.parse("10.0.30.250")
            ));

            // 7. Patch L1 links (fiber_om4_100g trunks + cat_6a_10g PoE drops).
            int leafUplinkPort = leafSpec.downlinkPorts();
            int poeUplinkPort = poeSwSpec.downlinkPorts();
            cp.patchPorts(new PortEndpoint(routerId, 0), new PortEndpoint(leafSw1Id, leafUplinkPort),
                    CablePalette.FIBER_OM4_100G.id(), 100_000L, 1001L);
            cp.patchPorts(new PortEndpoint(routerId, 1), new PortEndpoint(poeSw2Id, poeUplinkPort),
                    CablePalette.FIBER_OM4_100G.id(), 100_000L, 2001L);
            cp.patchPorts(new PortEndpoint(routerId, 2), new PortEndpoint(poeSw3Id, poeUplinkPort),
                    CablePalette.FIBER_OM4_100G.id(), 100_000L, 3001L);

            cp.patchPorts(new PortEndpoint(leafSw1Id, 0), new PortEndpoint(nvmeId, 0),
                    CablePalette.FIBER_OM4_100G.id(), 100_000L, 1002L);
            cp.patchPorts(new PortEndpoint(leafSw1Id, 1), new PortEndpoint(bulkId, 0),
                    CablePalette.FIBER_OM4_100G.id(), 100_000L, 1003L);
            cp.patchPorts(new PortEndpoint(leafSw1Id, 2), new PortEndpoint(termNodeId, 0),
                    CablePalette.CAT_6A_10G.id(), 10_000L, 1004L);

            cp.patchPorts(new PortEndpoint(poeSw2Id, 0), new PortEndpoint(computeId, 0),
                    CablePalette.CAT_6A_10G.id(), 10_000L, 2002L);
            cp.patchPorts(new PortEndpoint(poeSw2Id, 1), new PortEndpoint(apWifi7Id, 0),
                    CablePalette.CAT_6A_10G.id(), 10_000L, 2003L);

            cp.patchPorts(new PortEndpoint(poeSw3Id, 0), new PortEndpoint(gpuId, 0),
                    CablePalette.CAT_6A_10G.id(), 10_000L, 3002L);
            cp.patchPorts(new PortEndpoint(poeSw3Id, 1), new PortEndpoint(apEnt25Id, 0),
                    CablePalette.CAT_6A_10G.id(), 25_000L, 3003L);

            // 8. Configure 802.1Q VLANs & PoE ports.
            cp.setSwitchPortConfig(routerId, SwitchPortConfig.defaultTrunk(0, 10, false, VlanBitset.singleVlan(10)));
            cp.setSwitchPortConfig(routerId, SwitchPortConfig.defaultTrunk(1, 20, false, VlanBitset.singleVlan(20)));
            cp.setSwitchPortConfig(routerId, SwitchPortConfig.defaultTrunk(2, 30, false, VlanBitset.singleVlan(30)));
            cp.setSwitchPortConfig(leafSw1Id, SwitchPortConfig.defaultTrunk(leafUplinkPort, 10, false, VlanBitset.singleVlan(10)));
            cp.setSwitchPortConfig(leafSw1Id, SwitchPortConfig.defaultAccess(0, 10, false));
            cp.setSwitchPortConfig(leafSw1Id, SwitchPortConfig.defaultAccess(1, 10, false));
            cp.setSwitchPortConfig(leafSw1Id, SwitchPortConfig.defaultAccess(2, 10, true));

            cp.setSwitchPortConfig(poeSw2Id, SwitchPortConfig.defaultTrunk(poeUplinkPort, 20, false, VlanBitset.singleVlan(20)));
            cp.setSwitchPortConfig(poeSw2Id, SwitchPortConfig.defaultAccess(0, 20, false));
            cp.setSwitchPortConfig(poeSw2Id, SwitchPortConfig.defaultAccess(1, 20, true));

            cp.setSwitchPortConfig(poeSw3Id, SwitchPortConfig.defaultTrunk(poeUplinkPort, 30, false, VlanBitset.singleVlan(30)));
            cp.setSwitchPortConfig(poeSw3Id, SwitchPortConfig.defaultAccess(0, 30, false));
            cp.setSwitchPortConfig(poeSw3Id, SwitchPortConfig.defaultAccess(1, 30, true));

            // 9. Bind Router SVIs for all 3 subnets.
            cp.bindRouterInterface(new RouterInterfaceBinding(routerId, 0, 10, coreSubnet.subnetId(), true));
            cp.bindRouterInterface(new RouterInterfaceBinding(routerId, 1, 20, factorySubnet.subnetId(), true));
            cp.bindRouterInterface(new RouterInterfaceBinding(routerId, 2, 30, researchSubnet.subnetId(), true));

            // 10. Broadcast WiFi SSIDs on both placed enterprise APs.
            WirelessSsidConfig factorySsid = cp.upsertWirelessSsid(new WirelessSsidConfig(
                    0, apWifi7Id, "Factory-North-WiFi", 20, 10_000L, "", true
            ));
            WirelessSsidConfig researchSsid = cp.upsertWirelessSsid(new WirelessSsidConfig(
                    0, apEnt25Id, "Research-DMZ-25G", 30, 25_000L, "", true
            ));

            // First compile: verify PoE + SSID discovery + Default-Deny.
            CompiledControlPlaneSnapshot snap1 = cp.rebuildNow();
            require(snap1.isDevicePoePowered(apWifi7Id), "ap_wifi7_10g must be PoE powered");
            require(snap1.isDevicePoePowered(apEnt25Id), "ap_enterprise_25g must be PoE powered");
            apWifi7Be.setPoePowered(true);
            apEnt25Be.setPoePowered(true);

            List<ScannedSsid> scans = cp.scanNearbySsids(dimId, player.getX(), player.getY(), player.getZ(), "");
            require(scans.size() >= 2, "Expected >= 2 nearby SSIDs, got " + scans.size());

            // Allocate wireless client session IDs from deviceNodeId namespace to guarantee zero collision.
            long wirelessClientId = cp.allocateDeviceNodeId();
            long researchClientId = cp.allocateDeviceNodeId();
            ScannedSsid factoryScan = scans.stream()
                    .filter(s -> s.ssidId() == factorySsid.ssidId()).findFirst().orElse(null);
            require(factoryScan != null, "Factory-North-WiFi not found in scan results");
            ScannedSsid researchScan = scans.stream()
                    .filter(s -> s.ssidId() == researchSsid.ssidId()).findFirst().orElse(null);
            require(researchScan != null, "Research-DMZ-25G not found in scan results");

            cp.connectWirelessClient(new WirelessClientSession(
                    wirelessClientId, "Operator-WNT", apWifi7Id, factorySsid.ssidId(), 20, 0,
                    factoryScan.rssiDbm(), factoryScan.signalBars(), factoryScan.interDimensional()
            ));
            cp.connectWirelessClient(new WirelessClientSession(
                    researchClientId, "Research-Probe", apEnt25Id, researchSsid.ssidId(), 30, 0,
                    researchScan.rssiDbm(), researchScan.signalBars(), researchScan.interDimensional()
            ));

            // Rebuild with NO ACL rules -> verify DHCP IP & Default-Deny!
            CompiledControlPlaneSnapshot snapDeny = cp.rebuildNow();
            int wirelessIp = snapDeny.getEndpointIpv4(wirelessClientId);
            require(wirelessIp != 0 && factorySubnet.containsIpv4(wirelessIp),
                    "Wireless client must receive DHCP IP in 10.0.20.0/24, got " + Ipv4Cidr.format(wirelessIp));
            int researchIp = snapDeny.getEndpointIpv4(researchClientId);
            require(researchIp != 0 && researchSubnet.containsIpv4(researchIp),
                    "Research wireless client must receive DHCP IP in 10.0.30.0/24, got " + Ipv4Cidr.format(researchIp));

            require(!snapDeny.canReachStorage(wirelessClientId, nvmeId, RoutePermissions.VIEW_STOCK, 0),
                    "Default-Deny violated: VLAN 20 reached VLAN 10 without ACL");
            require(snapDeny.getReachabilityKind(wirelessClientId, nvmeId) == CompiledControlPlaneSnapshot.REACH_UNREACHABLE,
                    "Default-Deny must report REACH_UNREACHABLE for VLAN 20 -> VLAN 10");
            RouteTraceResult deny20To10 = snapDeny.traceRoute(wirelessClientId, nvmeId, RoutePermissions.VIEW_STOCK, 0, "");
            require(deny20To10.finalCode() == RouteDiagnosticCode.ACL_DENIED,
                    "Expected ACL_DENIED for VLAN 20 -> VLAN 10, got " + deny20To10.finalCode());
            RouteTraceResult deny20To30 = snapDeny.traceRoute(wirelessClientId, gpuId, RoutePermissions.VIEW_STOCK, 0, "");
            require(deny20To30.finalCode() == RouteDiagnosticCode.ACL_DENIED,
                    "Expected ACL_DENIED for VLAN 20 -> VLAN 30, got " + deny20To30.finalCode());

            // 11. Add Firewall ACL whitelist rules: VLAN 20 -> VLAN 10 (10G cap) & VLAN 30 -> VLAN 10.
            cp.upsertRouterAclRules(routerId, List.of(
                    new RouterAclRule(
                            1, 10, true, 20, 10,
                            RoutePermissions.VIEW_STOCK | RoutePermissions.ITEM_PULL,
                            AclFilterMode.ALLOW_ALL, List.of(), 10_000L
                    ),
                    new RouterAclRule(
                            2, 20, true, 30, 10,
                            RoutePermissions.VIEW_STOCK | RoutePermissions.CRAFT_PROVIDE,
                            AclFilterMode.ALLOW_ALL, List.of(), 0L
                    )
            ));

            CompiledControlPlaneSnapshot snapAllow = cp.rebuildNow();
            require(snapAllow.canReachStorage(wirelessClientId, nvmeId, RoutePermissions.VIEW_STOCK, 0),
                    "VLAN 20 -> VLAN 10 VIEW_STOCK should be ALLOWED");
            require(snapAllow.canReachStorage(wirelessClientId, nvmeId, RoutePermissions.ITEM_PULL, 0),
                    "VLAN 20 -> VLAN 10 ITEM_PULL should be ALLOWED");
            require(!snapAllow.canReachStorage(wirelessClientId, nvmeId, RoutePermissions.ITEM_PUSH, 0),
                    "VLAN 20 -> VLAN 10 ITEM_PUSH must stay DENIED");
            require(snapAllow.getReachabilityKind(wirelessClientId, nvmeId) == CompiledControlPlaneSnapshot.REACH_ROUTED,
                    "Expected REACH_ROUTED for VLAN 20 -> VLAN 10");
            long effMbps = snapAllow.getEffectiveTransferMbps(wirelessClientId, nvmeId);
            require(effMbps > 0L && effMbps <= 10_000L,
                    "Expected effective transfer Mbps in (0, 10000], got " + effMbps);

            RouteTraceResult allow20To10 = snapAllow.traceRoute(wirelessClientId, nvmeId, RoutePermissions.ITEM_PULL, 0, "");
            require(allow20To10.reachable()
                            && allow20To10.finalCode() == RouteDiagnosticCode.OK_WIRELESS_ROUTED
                            && allow20To10.matchedAclRuleId() == 1,
                    "Expected OK_WIRELESS_ROUTED rule=1 for VLAN 20 -> VLAN 10, got " + allow20To10);

            RouteTraceResult allow30To10 = snapAllow.traceRoute(researchClientId, nvmeId, RoutePermissions.CRAFT_PROVIDE, 0, "");
            require(allow30To10.reachable()
                            && allow30To10.finalCode() == RouteDiagnosticCode.OK_WIRELESS_ROUTED
                            && allow30To10.matchedAclRuleId() == 2,
                    "Expected OK_WIRELESS_ROUTED rule=2 for VLAN 30 -> VLAN 10, got " + allow30To10);

            RouteTraceResult stillDeny20To30 = snapAllow.traceRoute(wirelessClientId, gpuId, RoutePermissions.VIEW_STOCK, 0, "");
            require(stillDeny20To30.finalCode() == RouteDiagnosticCode.ACL_DENIED,
                    "Expected VLAN 20 -> VLAN 30 to remain ACL_DENIED, got " + stillDeny20To30.finalCode());

            // Attach wireless session metadata to the player's handheld wireless_network_terminal.
            WirelessNetworkTerminalItem.setSession(wirelessStack, new WirelessTerminalSessionComponent(
                    apWifi7Id, factorySsid.ssidId(), factorySsid.ssidName(), 20,
                    wirelessIp, 24, factorySubnet.gatewayIpv4(), ""
            ));
            runtime.setUseExplicitControlPlane(true);

            // Verify partitions/drives show up in HsmNetworkController / TerminalStorageTreeDeltaPayload.
            TerminalStorageTreeDeltaPayload treeDelta = runtime.buildTerminalStorageTreeDelta(coreNetId, false, 0, 0);
            int serverNodes = 0;
            for (TerminalStorageTreeDeltaPayload.VolumeView vol : treeDelta.volumes()) {
                serverNodes += vol.servers().size();
            }
            require(serverNodes >= 2, "Expected >= 2 core storage servers in TerminalStorageTreeDeltaPayload, got " + serverNodes);

            passSummary = "nets=[core:" + coreNetId + ",factory:" + factoryNetId + ",research:" + researchNetId + "]"
                    + " treeServers=" + serverNodes
                    + " stocked=[diamond:" + stockedDiamonds + ",iron:" + stockedIron + ",redstone:" + stockedRedstone + "]"
                    + " subnets=[10:10.0.10.0/24,20:10.0.20.0/24,30:10.0.30.0/24]"
                    + " wireless20Ip=" + Ipv4Cidr.format(wirelessIp)
                    + " wireless30Ip=" + Ipv4Cidr.format(researchIp)
                    + " poeWifi7=" + snapAllow.isDevicePoePowered(apWifi7Id)
                    + " poeEnt25=" + snapAllow.isDevicePoePowered(apEnt25Id)
                    + " deny20to10=" + deny20To10.finalCode()
                    + " deny20to30=" + stillDeny20To30.finalCode()
                    + " allow20to10=" + allow20To10.finalCode() + "(rule=" + allow20To10.matchedAclRuleId() + ",mbps=" + effMbps + ")"
                    + " allow30to10=" + allow30To10.finalCode() + "(rule=" + allow30To10.matchedAclRuleId() + ")";
            LOGGER.info("{} Server datacenter built & verified: {}", LOG_PREFIX, passSummary);

            // Push deltas and open BeyondOS TerminalScreen on the player.
            ControlPlaneDeltaPayload.sendToPlayer(player, cp, null);
            TerminalMenu.open(player, TerminalAccessSource.blockTerminal(terminalPos), Component.literal("BeyondOS"));
            PacketDistributor.sendToPlayer(player, treeDelta);
            phase = Phase.WAITING_FOR_TERMINAL_SCREEN;
        } catch (Throwable t) {
            failAndExit(t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName(), t);
        }
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, path);
    }

    private static Item itemByPath(String path) {
        Item item = BuiltInRegistries.ITEM.getValue(id(path));
        require(item != null && item != Items.AIR, "Unknown Beyond Storage item: " + path);
        return item;
    }

    private static ItemStack buildServerStack(String serverItemPath, ServerHardwareComponent hw) {
        ItemStack stack = new ItemStack(itemByPath(serverItemPath));
        stack.set(ModDataComponents.SERVER_HARDWARE.get(), hw);
        return stack;
    }

    private static ServerRackBlockEntity ensureRackRegistered(ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof ServerRackBlockEntity rackBe)) {
            throw new AssertionError("Missing ServerRackBlockEntity at " + pos);
        }
        if (rackBe.getRackId() <= 0L) {
            rackBe.registerWithRuntime(level);
        }
        return rackBe;
    }

    private static long requireNetworkId(BeyondStorageRuntimeManager runtime, NodePos pos, String label) {
        Long netId = runtime.withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(pos);
            return (net == null) ? 0L : net.getNetworkId();
        });
        require(netId != null && netId > 0L, "Expected active ManagedNetwork at " + label + " (" + pos + ")");
        return netId;
    }

    private static void mountModule(
            ServerLevel level,
            ServerPlayer player,
            ServerRackBlockEntity rackBe,
            ItemStack moduleStack,
            int targetU,
            String label
    ) {
        boolean ok = rackBe.tryInsertModuleFromMenu(level, player, moduleStack, targetU, true, false, false);
        require(ok, "Failed to mount rack module: " + label);
    }

    private static long insertStockedItem(
            BeyondStorageRuntimeManager runtime,
            long networkId,
            Item item,
            int totalAmount,
            ServerLevel level
    ) {
        long insertedTotal = 0L;
        int remaining = totalAmount;
        while (remaining > 0) {
            int batch = Math.min(64, remaining);
            long inserted = runtime.insertItemIntoNetwork(networkId, new ItemStack(item, batch), level.registryAccess());
            if (inserted <= 0L) {
                break;
            }
            insertedTotal += inserted;
            remaining -= (int) inserted;
        }
        return insertedTotal;
    }

    private static long findDeviceIdAt(NetworkControlPlaneManager cp, NodePos targetPos, int baseU, DeviceRole role) {
        long found = findOptionalDeviceIdAt(cp, targetPos, baseU, role);
        require(found > 0L, "Auto-discovered control-plane device missing at " + targetPos + " baseU=" + baseU + " role=" + role);
        return found;
    }

    private static long findOptionalDeviceIdAt(
            NetworkControlPlaneManager cp,
            NodePos targetPos,
            int baseU,
            DeviceRole role
    ) {
        for (ControlPlaneDevice dev : cp.getDevices()) {
            if (dev.role() != role) {
                continue;
            }
            if (baseU >= 0 && dev.baseU() != baseU) {
                continue;
            }
            if (targetPos.equals(cp.getDevicePosition(dev.deviceNodeId()))) {
                return dev.deviceNodeId();
            }
        }
        return 0L;
    }

    private static void placeRackColumn(ServerLevel level, BlockPos bottom, Direction facing) {
        BlockState b = ModBlocks.SERVER_RACK.get().defaultBlockState()
                .setValue(ServerRackBlock.FACING, facing)
                .setValue(ServerRackBlock.STACK_PART, RackStackPart.BOTTOM);
        BlockState t = ModBlocks.SERVER_RACK.get().defaultBlockState()
                .setValue(ServerRackBlock.FACING, facing)
                .setValue(ServerRackBlock.STACK_PART, RackStackPart.TOP);
        level.setBlock(bottom, b, Block.UPDATE_ALL);
        level.setBlock(bottom.above(), t, Block.UPDATE_ALL);
    }

    private static void placeCableTray(
            ServerLevel level,
            BlockPos pos,
            Direction link1,
            Direction link2,
            Direction link3,
            Direction link4,
            Direction ext1,
            Direction ext2
    ) {
        BlockState state = ModBlocks.CABLE_TRAY.get().defaultBlockState()
                .setValue(CableTrayBlock.MOUNT_POSITION, TrayMountPosition.FLOOR)
                .setValue(CableTrayBlock.THEME, TrayVisualTheme.INDUSTRIAL_GALVANIZED);
        level.setBlock(pos, state, Block.UPDATE_ALL);
        if (level.getBlockEntity(pos) instanceof CableTrayBlockEntity trayBe) {
            CableBundleNode bundle = trayBe.getBundleNode();
            bundle.placeStrand(0, CablePalette.FIBER_OM4_100G);
            bundle.placeStrand(1, CablePalette.CAT_6A_10G);
            TrayStrand fiber = bundle.getStrand(0);
            TrayStrand copper = bundle.getStrand(1);
            for (Direction d : new Direction[]{link1, link2, link3, link4}) {
                if (d != null) {
                    fiber.setLink(d.get3DDataValue(), (byte) 0);
                    copper.setLink(d.get3DDataValue(), (byte) 1);
                }
            }
            for (Direction d : new Direction[]{ext1, ext2}) {
                if (d != null) {
                    fiber.setLink(d.get3DDataValue(), TrayStrand.EXTERNAL_EXIT);
                    copper.setLink(d.get3DDataValue(), TrayStrand.EXTERNAL_EXIT);
                }
            }
            trayBe.onStrandsMutated();
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void failAndExit(String reason) {
        failAndExit(reason, null);
    }

    private static void failAndExit(String reason, Throwable error) {
        if (phase == Phase.DONE) {
            return;
        }
        failureReason = reason;
        phase = Phase.DONE;
        if (error != null) {
            LOGGER.error("{} FAILED: {}", LOG_PREFIX, reason, error);
        } else {
            LOGGER.error("{} FAILED: {}", LOG_PREFIX, reason);
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getSingleplayerServer() != null) {
            try {
                mc.getSingleplayerServer().halt(false);
            } catch (Throwable ignored) {
            }
        }
        System.exit(1);
    }
}

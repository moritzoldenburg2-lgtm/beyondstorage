package de.mts.beyondstorage.neoforge.client.dev;

import com.mojang.blaze3d.platform.NativeImage;
import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.core.cabling.TrayStrand;
import de.mts.beyondstorage.core.controlplane.CompiledControlPlaneSnapshot;
import de.mts.beyondstorage.core.controlplane.ControlPlaneDevice;
import de.mts.beyondstorage.core.controlplane.DeviceRole;
import de.mts.beyondstorage.core.controlplane.Ipv4Cidr;
import de.mts.beyondstorage.core.controlplane.PhysicalPortLink;
import de.mts.beyondstorage.core.controlplane.PortEndpoint;
import de.mts.beyondstorage.core.controlplane.PortOperationalStatus;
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
import de.mts.beyondstorage.core.storage.hsm.StorageLayerRole;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.block.EnterpriseAccessPointBlock;
import de.mts.beyondstorage.neoforge.block.RackStackPart;
import de.mts.beyondstorage.neoforge.block.ServerRackBlock;
import de.mts.beyondstorage.neoforge.block.TerminalBlock;
import de.mts.beyondstorage.neoforge.blockentity.EnterpriseAccessPointBlockEntity;
import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import de.mts.beyondstorage.neoforge.cabling.CableTrayBlock;
import de.mts.beyondstorage.neoforge.cabling.CableTrayBlockEntity;
import de.mts.beyondstorage.neoforge.cabling.StandaloneCableBlockEntity;
import de.mts.beyondstorage.neoforge.cabling.TrayMountPosition;
import de.mts.beyondstorage.neoforge.cabling.TrayVisualTheme;
import de.mts.beyondstorage.neoforge.client.screen.TerminalScreen;
import de.mts.beyondstorage.neoforge.client.ui.desktop.AppWindowFrame;
import de.mts.beyondstorage.neoforge.client.ui.desktop.DesktopAppId;
import de.mts.beyondstorage.neoforge.client.ui.desktop.DesktopViewportLayout;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.component.WirelessTerminalSessionComponent;
import de.mts.beyondstorage.neoforge.controlplane.NetworkControlPlaneManager;
import de.mts.beyondstorage.neoforge.controlplane.NetworkControlPlaneManager.ScannedSsid;
import de.mts.beyondstorage.neoforge.fabric.SwitchLinkCatalog;
import de.mts.beyondstorage.neoforge.item.WirelessNetworkTerminalItem;
import de.mts.beyondstorage.neoforge.menu.TerminalAccessSource;
import de.mts.beyondstorage.neoforge.menu.TerminalMenu;
import de.mts.beyondstorage.neoforge.network.controlplane.ControlPlaneDeltaPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModCreativeTabs;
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
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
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
import net.minecraft.world.item.CreativeModeTab;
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
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.CreativeTabsScreenPage;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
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
 * Automated live Minecraft client smoke harness for BeyondOS 20-rack, 5-subnet datacenter verification.
 *
 * <p>Strictly inactive unless {@code -Dbeyondstorage.liveClientTest=true} is set. Boots a fresh flat
 * Creative Peaceful world, builds 20 stacked 32U rack columns (40 {@code ServerRackBlock}s) across
 * 5 VLAN subnets with structured 3D {@code cable_tray} backbones, a shared multi-rack
 * {@code standalone_cable} OM4 daisy-chain, PoE enterprise WiFi APs, 3-layer HSM storage servers,
 * and L3 firewall ACL rules. Verifies live control-plane invariants, steps through BeyondOS desktop
 * apps and the side-docked Creative Networking filter panel, captures all 7 OpenGL screenshots to
 * {@code /tmp/}, and exits cleanly.</p>
 */
@EventBusSubscriber(modid = BeyondStorageMod.MOD_ID, value = Dist.CLIENT)
public final class LiveClientNetworkSmokeHarness {
    private static final Logger LOGGER = LoggerFactory.getLogger(LiveClientNetworkSmokeHarness.class);
    private static final boolean ENABLED = Boolean.getBoolean("beyondstorage.liveClientTest");
    private static final String LOG_PREFIX = "[BEYONDOS-LIVE-TEST]";
    private static final String WORLD_FOLDER_BASE = "beyondos_live_test";
    private static final File SCREENSHOT_OUTPUT_DIR = new File("/tmp");
    private static final int MAX_CLIENT_TICKS = 3600;
    private static final int JOIN_SETTLE_TICKS = 15;
    private static final int FRAMES_PER_APP = 12;
    private static final int CREATIVE_CAPTURE_FRAMES = 10;

    private static final int NUM_ROWS = 5;
    private static final int NUM_COLS = 4;
    private static final int COL_SPACING_X = 3;
    private static final int ROW_SPACING_Z = 4;

    private static final DesktopAppId[] APPS_TO_VERIFY = {
            DesktopAppId.NETWORK,
            DesktopAppId.ROUTING,
            DesktopAppId.WIRELESS,
            DesktopAppId.VOLUMES,
            DesktopAppId.TELEMETRY
    };

    private enum Phase {
        IDLE,
        WORLD_CREATING,
        WORLD_SETTLING,
        BUILDING_ON_SERVER,
        WAITING_FOR_TERMINAL_SCREEN,
        STEPPING_APPS,
        CAPTURING_CREATIVE_FILTER,
        CAPTURING_WORLD_VIEW,
        FLUSHING_SCREENSHOTS,
        STOPPING,
        DONE
    }

    private static volatile Phase phase = Phase.IDLE;
    private static volatile String passSummary = "";
    private static volatile String failureReason = "";
    private static volatile BlockPos worldOrigin = BlockPos.ZERO;

    private static int totalClientTicks;
    private static int settleTicks;
    private static int appIndex;
    private static int appFrameCount;
    private static int creativeFrameCount;
    private static boolean creativeTabSelected;
    private static int worldCaptureFrames;
    private static boolean overviewPositioned;
    private static int flushTicks;
    private static final AtomicInteger pendingScreenshots = new AtomicInteger(0);
    private static final AtomicInteger savedScreenshots = new AtomicInteger(0);

    private LiveClientNetworkSmokeHarness() {
    }

    @SubscribeEvent
    public static void onScreenInitPost(ScreenEvent.Init.Post event) {
        if (!ENABLED || phase != Phase.IDLE) {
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
        if (!ENABLED || phase == Phase.IDLE || phase == Phase.DONE) {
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
            if (pendingScreenshots.get() <= 0 || flushTicks >= 80) {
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
                    creativeFrameCount = 0;
                    creativeTabSelected = false;
                    phase = Phase.CAPTURING_CREATIVE_FILTER;
                    mc.execute(() -> openCreativeNetworkingTab(mc));
                } else {
                    clickSidebarApp(ts, APPS_TO_VERIFY[appIndex]);
                }
            }
            return;
        }

        if (phase == Phase.CAPTURING_CREATIVE_FILTER) {
            if (!(mc.screen instanceof CreativeModeInventoryScreen creative)) {
                return;
            }
            if (!creativeTabSelected) {
                creativeTabSelected = true;
                selectNetworkingCreativeTab(creative);
            }
            creativeFrameCount++;
            if (creativeFrameCount == CREATIVE_CAPTURE_FRAMES) {
                captureScreenshot("beyondos_live_creative_filter.png", mc);
            } else if (creativeFrameCount >= CREATIVE_CAPTURE_FRAMES + 2) {
                creative.onClose();
                worldCaptureFrames = 0;
                overviewPositioned = false;
                phase = Phase.CAPTURING_WORLD_VIEW;
                positionPlayerForOverview(mc);
            }
            return;
        }

        if (phase == Phase.CAPTURING_WORLD_VIEW) {
            if (!overviewPositioned) {
                overviewPositioned = true;
                positionPlayerForOverview(mc);
            }
            worldCaptureFrames++;
            if (worldCaptureFrames == 8) {
                captureScreenshot("beyondos_live_world.png", mc);
                flushTicks = 0;
                phase = Phase.FLUSHING_SCREENSHOTS;
            }
        }
    }

    private static void openCreativeNetworkingTab(Minecraft mc) {
        if (mc.player == null || mc.player.connection == null) {
            failAndExit("Missing local player/connection when opening CreativeModeInventoryScreen");
            return;
        }
        CreativeModeInventoryScreen screen = new CreativeModeInventoryScreen(
                mc.player, mc.player.connection.enabledFeatures(), true
        );
        mc.setScreen(screen);
    }

    private static void selectNetworkingCreativeTab(CreativeModeInventoryScreen screen) {
        try {
            CreativeModeTab networkingTab = ModCreativeTabs.NETWORKING_TAB.get();
            Field pagesField = CreativeModeInventoryScreen.class.getDeclaredField("pages");
            pagesField.setAccessible(true);
            @SuppressWarnings("unchecked")
            List<CreativeTabsScreenPage> pages = (List<CreativeTabsScreenPage>) pagesField.get(screen);
            if (pages != null) {
                for (CreativeTabsScreenPage page : pages) {
                    if (page.getVisibleTabs().contains(networkingTab)) {
                        screen.setCurrentPage(page);
                        break;
                    }
                }
            }
            Method selectTabMethod = CreativeModeInventoryScreen.class.getDeclaredMethod("selectTab", CreativeModeTab.class);
            selectTabMethod.setAccessible(true);
            selectTabMethod.invoke(screen, networkingTab);
            LOGGER.info("{} Selected NETWORKING Creative tab for filter sidebar capture.", LOG_PREFIX);
        } catch (Throwable t) {
            failAndExit("Failed to select NETWORKING Creative tab via reflection: " + t.getMessage(), t);
        }
    }

    private static void positionPlayerForOverview(Minecraft mc) {
        IntegratedServer server = mc.getSingleplayerServer();
        BlockPos origin = worldOrigin;
        if (server == null || mc.player == null || origin.equals(BlockPos.ZERO)) {
            return;
        }
        UUID playerUuid = mc.player.getUUID();
        double camX = origin.getX() + 14.5;
        double camY = origin.getY() + 9.5;
        double camZ = origin.getZ() + 9.5;
        // Look northwest across all 5 rows x 4 columns (footprint x=0..9, z=0..-16, y=0..2).
        float yaw = 148.0f;
        float pitch = 24.0f;
        server.execute(() -> {
            ServerPlayer sp = server.getPlayerList().getPlayer(playerUuid);
            if (sp != null) {
                sp.getAbilities().mayfly = true;
                sp.getAbilities().flying = true;
                sp.onUpdateAbilities();
                sp.teleportTo(server.overworld(), camX, camY, camZ, Set.of(), yaw, pitch, false);
                sp.setDeltaMovement(0.0, 0.0, 0.0);
            }
        });
        mc.player.getAbilities().mayfly = true;
        mc.player.getAbilities().flying = true;
        mc.player.setPos(camX, camY, camZ);
        mc.player.setDeltaMovement(0.0, 0.0, 0.0);
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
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

    // -------------------------------------------------------------------------
    // Server-side 20-Rack, 5-Subnet Datacenter Builder & Live Verification
    // -------------------------------------------------------------------------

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
            require(runtime.isUseExplicitControlPlane(),
                    "BeyondStorageRuntimeManager must default to explicit control-plane mode on live servers");

            BlockPos base = player.blockPosition();
            BlockPos origin = new BlockPos(base.getX(), base.getY(), base.getZ() - 6);
            worldOrigin = origin;

            // 1. Place all 20 stacked 32U rack columns (5 rows x 4 cols = 40 ServerRackBlocks).
            BlockPos[][] rackBottom = new BlockPos[NUM_ROWS][NUM_COLS];
            BlockPos[][] rackTop = new BlockPos[NUM_ROWS][NUM_COLS];
            ServerRackBlockEntity[][] bottomBe = new ServerRackBlockEntity[NUM_ROWS][NUM_COLS];
            ServerRackBlockEntity[][] topBe = new ServerRackBlockEntity[NUM_ROWS][NUM_COLS];
            NodePos[][] bottomNode = new NodePos[NUM_ROWS][NUM_COLS];
            NodePos[][] topNode = new NodePos[NUM_ROWS][NUM_COLS];
            long[][] rackNetIds = new long[NUM_ROWS][NUM_COLS];

            for (int row = 0; row < NUM_ROWS; row++) {
                for (int col = 0; col < NUM_COLS; col++) {
                    BlockPos pos = origin.east(col * COL_SPACING_X).north(row * ROW_SPACING_Z);
                    rackBottom[row][col] = pos;
                    rackTop[row][col] = pos.above();
                    placeRackColumn(level, pos, Direction.SOUTH);
                }
            }

            // Core Terminal adjacent to Rack 01 bottom (west side, y+0).
            BlockPos terminalPos = rackBottom[0][0].west(1);
            BlockState termState = ModBlocks.TERMINAL.get().defaultBlockState()
                    .setValue(TerminalBlock.FACING, Direction.SOUTH)
                    .setValue(TerminalBlock.ONLINE, true);
            level.setBlock(terminalPos, termState, Block.UPDATE_ALL);

            // Research Bay adjacent to Rack 13 bottom (east side, y+0).
            BlockPos researchBayPos = rackBottom[3][0].east(1);
            level.setBlock(researchBayPos, ModBlocks.RESEARCH_BAY.get().defaultBlockState(), Block.UPDATE_ALL);

            // Enterprise WiFi APs mounted directly atop vertical cat_6a_10g PoE drop risers
            // (1 block east of rack column so L1 traces the real cat_6a_10g copper strand).
            BlockPos apWifi7Pos = rackBottom[2][0].east(1).above(2);
            level.setBlock(apWifi7Pos, ModBlocks.AP_WIFI7_10G.get().defaultBlockState()
                    .setValue(EnterpriseAccessPointBlock.FACING, Direction.SOUTH), Block.UPDATE_ALL);
            placeVerticalCopperDrop(level, rackBottom[2][0].east(1));

            BlockPos apEnt25Pos = rackBottom[4][0].east(1).above(2);
            level.setBlock(apEnt25Pos, ModBlocks.AP_ENTERPRISE_25G.get().defaultBlockState()
                    .setValue(EnterpriseAccessPointBlock.FACING, Direction.SOUTH), Block.UPDATE_ALL);
            placeVerticalCopperDrop(level, rackBottom[4][0].east(1));

            // 2. Place West Spine 3D cable_tray trunk at x = origin.x - 1, y = origin.y + 1, z = 0..-16.
            //    Dedicated non-colliding lanes connect Rack 01 (Core) to Pod 2, Pod 3, Pod 4, and Pod 5:
            //    - lane 0: fiber_om4_100g Rack 01 <-> Rack 05 (row 1)
            //    - lane 1: fiber_om4_100g Rack 01 <-> Rack 09 (row 2)
            //    - lane 2: mpo_400g       Rack 01 <-> Rack 13 (row 3)
            //    - lane 3: fiber_om4_100g Rack 01 <-> Rack 17 (row 4)
            placeWestSpineTray(level, origin);

            // 3. Place intra-row structured cable_tray runs at y+1 behind Rows 0, 2, 3, 4 (z = rowZ - 1).
            placeRowChainTray(level, origin, 0, CablePalette.FIBER_OM4_100G);
            placeRowChainTray(level, origin, 2, CablePalette.FIBER_OM4_100G);
            placeRowChainTray(level, origin, 3, CablePalette.MPO_400G);
            placeRowChainTray(level, origin, 4, CablePalette.FIBER_OM4_100G);

            // 4. Place shared multi-rack standalone_cable OM4 daisy-chain at y+0 behind Row 1 (Racks 05-08).
            int row1BackZ = rackBottom[1][0].getZ() - 1;
            int row1Y = rackBottom[1][0].getY();
            for (int dx = 0; dx <= (NUM_COLS - 1) * COL_SPACING_X; dx++) {
                BlockPos cablePos = new BlockPos(origin.getX() + dx, row1Y, row1BackZ);
                level.setBlock(cablePos, ModBlocks.STANDALONE_CABLE.get().defaultBlockState(), Block.UPDATE_ALL);
                if (level.getBlockEntity(cablePos) instanceof StandaloneCableBlockEntity cableBe) {
                    cableBe.setPaletteId(CablePalette.FIBER_OM4_100G.paletteId());
                }
            }

            // Position player near terminal initially while building/opening BeyondOS.
            player.teleportTo(level, origin.getX() + 4.5, origin.getY() + 1.0, origin.getZ() + 4.0,
                    Set.of(), 180.0f, 12.0f, false);

            // Register all 40 rack segments and assert vertical column grouping.
            for (int row = 0; row < NUM_ROWS; row++) {
                for (int col = 0; col < NUM_COLS; col++) {
                    bottomBe[row][col] = ensureRackRegistered(level, rackBottom[row][col]);
                    topBe[row][col] = ensureRackRegistered(level, rackTop[row][col]);
                    bottomNode[row][col] = NodePos.of(level.dimension(), rackBottom[row][col]);
                    topNode[row][col] = NodePos.of(level.dimension(), rackTop[row][col]);
                    long bNet = requireNetworkId(runtime, bottomNode[row][col], "rack[" + row + "][" + col + "] bottom");
                    long tNet = requireNetworkId(runtime, topNode[row][col], "rack[" + row + "][" + col + "] top");
                    require(bNet == tNet,
                            "Stacked rack[" + row + "][" + col + "] segments must share a ManagedNetwork (" + bNet + " vs " + tNet + ")");
                    rackNetIds[row][col] = bNet;
                }
            }
            Set<Long> uniqueNetIds = new HashSet<>();
            for (int row = 0; row < NUM_ROWS; row++) {
                for (int col = 0; col < NUM_COLS; col++) {
                    require(uniqueNetIds.add(rackNetIds[row][col]),
                            "Clean-Cut isolation violated: two distinct rack columns merged into ManagedNetwork " + rackNetIds[row][col]);
                }
            }

            // Sync Enterprise Access Points.
            if (!(level.getBlockEntity(apWifi7Pos) instanceof EnterpriseAccessPointBlockEntity apWifi7Be)) {
                failAndExit("Missing EnterpriseAccessPointBlockEntity at " + apWifi7Pos);
                return;
            }
            apWifi7Be.setCustomName("AP-Factory-West");
            long apWifi7Id = runtime.syncEnterpriseAccessPoint(level, apWifi7Pos, apWifi7Be);

            if (!(level.getBlockEntity(apEnt25Pos) instanceof EnterpriseAccessPointBlockEntity apEnt25Be)) {
                failAndExit("Missing EnterpriseAccessPointBlockEntity at " + apEnt25Pos);
                return;
            }
            apEnt25Be.setCustomName("AP-Ops-Ent25G");
            long apEnt25Id = runtime.syncEnterpriseAccessPoint(level, apEnt25Pos, apEnt25Be);

            // Give player a Wireless Network Terminal.
            ItemStack wirelessStack = new ItemStack(ModItems.WIRELESS_NETWORK_TERMINAL.get());
            player.setItemInHand(InteractionHand.MAIN_HAND, wirelessStack);

            // 5. Mount power, routers, switches, and servers across all 20 racks.
            // Row 0: VLAN 10 Core-HSM (Racks 01-04)
            mountModule(level, player, bottomBe[0][0], new ItemStack(ModItems.POWER_MODULE_CREATIVE_8U.get()), 0, "pwr@R01U0");
            mountModule(level, player, bottomBe[0][0], new ItemStack(itemByPath("rtr_junipex_ptx10008_800g_8u")), 8, "rtr_junipex_ptx10008_800g_8u@R01U8");
            mountModule(level, player, topBe[0][0], new ItemStack(itemByPath("sw_aristix_7060dx5_32d_400g")), 0, "sw_aristix_7060dx5_32d_400g@R01topU0");
            mountModule(level, player, topBe[0][0], new ItemStack(itemByPath("sw_hpeon_pc2930f_24g_4sfpp")), 1, "sw_hpeon_pc2930f_24g_4sfpp@R01topU1");

            mountModule(level, player, bottomBe[0][1], new ItemStack(ModItems.POWER_MODULE_CREATIVE_8U.get()), 0, "pwr@R02U0");
            mountModule(level, player, bottomBe[0][1], buildNvmeHotServer(runtime, "NVMe-Hot-01", 50), 8, "NVMe-Hot-01@R02U8");
            mountModule(level, player, topBe[0][1], new ItemStack(itemByPath("sw_ciscore_nex9336c_36p_100g")), 0, "sw_ciscore_nex9336c_36p_100g@R02topU0");

            mountModule(level, player, bottomBe[0][2], new ItemStack(ModItems.POWER_MODULE_CREATIVE_8U.get()), 0, "pwr@R03U0");
            mountModule(level, player, bottomBe[0][2], buildSasWarmServer(runtime, "SAS-Warm-01", 0), 8, "SAS-Warm-01@R03U8");
            mountModule(level, player, topBe[0][2], new ItemStack(itemByPath("sw_hpeon_ff5945_32qs_100g")), 0, "sw_hpeon_ff5945_32qs_100g@R03topU0");

            mountModule(level, player, bottomBe[0][3], new ItemStack(ModItems.POWER_MODULE_CREATIVE_8U.get()), 0, "pwr@R04U0");
            mountModule(level, player, bottomBe[0][3], buildHddColdServer(runtime, "HDD-Cold-60B-01", -50), 8, "HDD-Cold-60B-01@R04U8");
            mountModule(level, player, topBe[0][3], new ItemStack(itemByPath("sw_arubix_cx8325_32c_100g")), 0, "sw_arubix_cx8325_32c_100g@R04topU0");

            // Row 1: VLAN 20 Compute-East (Racks 05-08) — shared standalone_cable OM4 daisy-chain at y+0
            String[] row1Switches = {
                    "sw_arubix_cx8325_48y8c_25g",
                    "sw_hpeon_ff5945_48s2q_25g",
                    "sw_ciscore_nex93180_48fx_25g",
                    "sw_aristix_7050sx3_48yc8_25g"
            };
            for (int col = 0; col < NUM_COLS; col++) {
                mountModule(level, player, bottomBe[1][col], new ItemStack(ModItems.POWER_MODULE_CREATIVE_8U.get()), 0, "pwr@R0" + (5 + col) + "U0");
                mountModule(level, player, bottomBe[1][col], buildComputeServer(runtime, "Compute-East-0" + (col + 1), "nic_25g_dual_sfp28_lp"), 8, "Compute-East-0" + (col + 1));
                mountModule(level, player, topBe[1][col], new ItemStack(itemByPath(row1Switches[col])), 0, row1Switches[col]);
            }

            // Row 2: VLAN 30 Factory-West (Racks 09-12) — UniFlux & NetVear + PoE ap_wifi7_10g
            String[] row2Switches = {
                    "sw_uniflux_ecs_agg_100g_2u",
                    "sw_netvear_m4500_48xf8c_100g",
                    "sw_uniflux_agg_pro_28p_25g",
                    "sw_netvear_m4500_32c_100g"
            };
            for (int col = 0; col < NUM_COLS; col++) {
                mountModule(level, player, bottomBe[2][col], new ItemStack(ModItems.POWER_MODULE_CREATIVE_8U.get()), 0, "pwr@R" + (9 + col) + "U0");
                mountModule(level, player, topBe[2][col], new ItemStack(itemByPath(row2Switches[col])), 0, row2Switches[col]);
                if (col == 0) {
                    mountModule(level, player, bottomBe[2][0], new ItemStack(itemByPath("sw_uniflux_promax_24_2_5g_poe")), 8, "sw_uniflux_promax_24_2_5g_poe@R09U8");
                    mountModule(level, player, bottomBe[2][0], buildComputeServer(runtime, "Factory-West-01", "nic_10g_dual_rj45_lp"), 10, "Factory-West-01@R09U10");
                } else {
                    mountModule(level, player, bottomBe[2][col], buildComputeServer(runtime, "Factory-West-0" + (col + 1), "nic_25g_dual_sfp28_lp"), 8, "Factory-West-0" + (col + 1));
                }
            }

            // Row 3: VLAN 40 AI-Research (Racks 13-16) — 400G MPO + 4U SXM H100 GPU servers + research_bay
            String[] row3Switches = {
                    "sw_aristix_7060dx5_32d_400g",
                    "sw_ciscore_nex9364d_64p_400g_2u",
                    "sw_hpeon_ff5960_32qd_400g_2u",
                    "sw_arubix_cx9300_32d_400g"
            };
            for (int col = 0; col < NUM_COLS; col++) {
                mountModule(level, player, bottomBe[3][col], new ItemStack(ModItems.POWER_MODULE_CREATIVE_8U.get()), 0, "pwr@R" + (13 + col) + "U0");
                mountModule(level, player, bottomBe[3][col], buildGpuServer("AI-GPU-0" + (col + 1)), 8, "AI-GPU-0" + (col + 1));
                mountModule(level, player, topBe[3][col], new ItemStack(itemByPath(row3Switches[col])), 0, row3Switches[col]);
            }

            // Row 4: VLAN 50 Wireless-Ops (Racks 17-20) — PoE ap_enterprise_25g + replica node
            String[] row4Switches = {
                    "sw_arubix_cx8100_24xf4c_10g",
                    "sw_uniflux_ecs_agg_100g_2u",
                    "sw_hpeon_ff5710_24sfpp_6qsfp",
                    "sw_ciscore_cat9500_24y4c_25g"
            };
            for (int col = 0; col < NUM_COLS; col++) {
                mountModule(level, player, bottomBe[4][col], new ItemStack(ModItems.POWER_MODULE_CREATIVE_8U.get()), 0, "pwr@R" + (17 + col) + "U0");
                mountModule(level, player, topBe[4][col], new ItemStack(itemByPath(row4Switches[col])), 0, row4Switches[col]);
                if (col == 0) {
                    mountModule(level, player, bottomBe[4][0], new ItemStack(itemByPath("sw_arubix_cx6200f_24g_poe")), 8, "sw_arubix_cx6200f_24g_poe@R17U8");
                    mountModule(level, player, bottomBe[4][0], buildComputeServer(runtime, "Ops-Replica-01", "nic_10g_dual_rj45_lp"), 10, "Ops-Replica-01@R17U10");
                } else {
                    mountModule(level, player, bottomBe[4][col], buildComputeServer(runtime, "Ops-Node-0" + (col + 1), "nic_10g_dual_sfp_lp"), 8, "Ops-Node-0" + (col + 1));
                }
            }

            // Assert no duplicate (NodePos, baseU) devices AND exactly 20 distinct rackColumnIndex values!
            Set<String> seenSlots = new HashSet<>();
            Set<Integer> distinctColumns = new HashSet<>();
            for (ControlPlaneDevice dev : cp.getDevices()) {
                NodePos devPos = cp.getDevicePosition(dev.deviceNodeId());
                if (devPos != null && dev.baseU() >= 0) {
                    require(seenSlots.add(devPos + "@" + dev.baseU()),
                            "Duplicate control-plane device registered at " + devPos + "@" + dev.baseU());
                }
                if (dev.rackColumnIndex() >= 0) {
                    distinctColumns.add(dev.rackColumnIndex());
                }
            }
            require(distinctColumns.size() == 20,
                    "Expected exactly 20 distinct rackColumnIndex values across 20 stacked racks, got " + distinctColumns.size());

            // Resolve device IDs.
            long coreRtrId = findDeviceIdAt(cp, bottomNode[0][0], 8, DeviceRole.L3_ROUTER);
            long coreSpineId = findDeviceIdAt(cp, topNode[0][0], 0, DeviceRole.SWITCH);
            long coreAccId = findDeviceIdAt(cp, topNode[0][0], 1, DeviceRole.SWITCH);

            long[][] topSwId = new long[NUM_ROWS][NUM_COLS];
            for (int row = 0; row < NUM_ROWS; row++) {
                for (int col = 0; col < NUM_COLS; col++) {
                    topSwId[row][col] = findDeviceIdAt(cp, topNode[row][col], 0, DeviceRole.SWITCH);
                }
            }
            long nvmeId = findDeviceIdAt(cp, bottomNode[0][1], 8, DeviceRole.SERVER);
            long sasId = findDeviceIdAt(cp, bottomNode[0][2], 8, DeviceRole.SERVER);
            long hddId = findDeviceIdAt(cp, bottomNode[0][3], 8, DeviceRole.SERVER);

            long[] computeIds = new long[NUM_COLS];
            for (int col = 0; col < NUM_COLS; col++) {
                computeIds[col] = findDeviceIdAt(cp, bottomNode[1][col], 8, DeviceRole.SERVER);
            }
            long r09PoeId = findDeviceIdAt(cp, bottomNode[2][0], 8, DeviceRole.SWITCH);
            long factory01Id = findDeviceIdAt(cp, bottomNode[2][0], 10, DeviceRole.SERVER);
            long[] factoryIds = new long[NUM_COLS];
            factoryIds[0] = factory01Id;
            for (int col = 1; col < NUM_COLS; col++) {
                factoryIds[col] = findDeviceIdAt(cp, bottomNode[2][col], 8, DeviceRole.SERVER);
            }
            long[] gpuIds = new long[NUM_COLS];
            for (int col = 0; col < NUM_COLS; col++) {
                gpuIds[col] = findDeviceIdAt(cp, bottomNode[3][col], 8, DeviceRole.SERVER);
            }
            long r17PoeId = findDeviceIdAt(cp, bottomNode[4][0], 8, DeviceRole.SWITCH);
            long[] opsIds = new long[NUM_COLS];
            opsIds[0] = findDeviceIdAt(cp, bottomNode[4][0], 10, DeviceRole.SERVER);
            for (int col = 1; col < NUM_COLS; col++) {
                opsIds[col] = findDeviceIdAt(cp, bottomNode[4][col], 8, DeviceRole.SERVER);
            }

            NodePos terminalNode = NodePos.of(level.dimension(), terminalPos);
            long termNodeId = findOptionalDeviceIdAt(cp, terminalNode, -1, DeviceRole.TERMINAL);
            if (termNodeId <= 0L) {
                termNodeId = runtime.autoRegisterDeviceForRackOrBlock(
                        terminalNode, "terminal", "Core-Terminal", DeviceRole.TERMINAL,
                        -1, 0L, 0, true, null, null
                );
            }
            ControlPlaneDevice termDev = cp.getDevice(termNodeId);
            require(termDev != null && termDev.poeDrawFePerTick() == 0L
                            && termDev.port(0) != null && !termDev.port(0).poeCapable(),
                    "Core-Terminal must be non-PoE with 0 FE/t PoE draw");

            // 6. Define 5 Subnets (VLAN 10, 20, 30, 40, 50).
            SubnetDefinition[] subnets = {
                    cp.upsertSubnet(new SubnetDefinition(0, "Core-HSM", 10,
                            Ipv4Cidr.parse("10.0.10.0"), 24, Ipv4Cidr.parse("10.0.10.1"),
                            true, Ipv4Cidr.parse("10.0.10.100"), Ipv4Cidr.parse("10.0.10.250"))),
                    cp.upsertSubnet(new SubnetDefinition(0, "Compute-East", 20,
                            Ipv4Cidr.parse("10.0.20.0"), 24, Ipv4Cidr.parse("10.0.20.1"),
                            true, Ipv4Cidr.parse("10.0.20.100"), Ipv4Cidr.parse("10.0.20.250"))),
                    cp.upsertSubnet(new SubnetDefinition(0, "Factory-West", 30,
                            Ipv4Cidr.parse("10.0.30.0"), 24, Ipv4Cidr.parse("10.0.30.1"),
                            true, Ipv4Cidr.parse("10.0.30.100"), Ipv4Cidr.parse("10.0.30.250"))),
                    cp.upsertSubnet(new SubnetDefinition(0, "AI-Research", 40,
                            Ipv4Cidr.parse("10.0.40.0"), 24, Ipv4Cidr.parse("10.0.40.1"),
                            true, Ipv4Cidr.parse("10.0.40.100"), Ipv4Cidr.parse("10.0.40.250"))),
                    cp.upsertSubnet(new SubnetDefinition(0, "Wireless-Ops", 50,
                            Ipv4Cidr.parse("10.0.50.0"), 24, Ipv4Cidr.parse("10.0.50.1"),
                            true, Ipv4Cidr.parse("10.0.50.100"), Ipv4Cidr.parse("10.0.50.250")))
            };

            // 7. Strict physical L1 patching with negative validation checks.
            var worldAccess = runtime.getWorldAccess();
            var conductorAccess = runtime.getConductorAccess();

            // 7a. Un-cabled cross-rack optical link (Rack 02 <-> Rack 10) MUST be rejected.
            boolean unCabledRejected = false;
            try {
                cp.patchPortsValidated(
                        new PortEndpoint(topSwId[0][1], 10),
                        new PortEndpoint(topSwId[2][1], 50),
                        worldAccess, conductorAccess, null
                );
            } catch (IllegalStateException expected) {
                unCabledRejected = true;
            }
            require(unCabledRejected, "patchPortsValidated must reject un-cabled cross-rack optical link (R02 <-> R10)");

            // Resolve uplink starting ports for switches with mixed RJ45/optical or SFP/QSFP ports.
            int coreAccUp = requireUplinkStart("sw_hpeon_pc2930f_24g_4sfpp");
            int r09PoeUp = requireUplinkStart("sw_uniflux_promax_24_2_5g_poe");
            int r17PoeUp = requireUplinkStart("sw_arubix_cx6200f_24g_poe");
            int[] r1Up = new int[NUM_COLS];
            for (int col = 0; col < NUM_COLS; col++) {
                r1Up[col] = requireUplinkStart(row1Switches[col]);
            }
            int r09Up = requireUplinkStart(row2Switches[0]);
            int r10Up = requireUplinkStart(row2Switches[1]);
            int r11Up = requireUplinkStart(row2Switches[2]);
            int r17Up = requireUplinkStart(row4Switches[0]);
            int r18Up = requireUplinkStart(row4Switches[1]);
            int r19Up = requireUplinkStart(row4Switches[2]);
            int r20Up = requireUplinkStart(row4Switches[3]);

            // Row 0: Core-HSM (VLAN 10)
            patchTrunk(cp, worldAccess, conductorAccess, coreRtrId, 0, coreSpineId, 0, 10);
            patchTrunk(cp, worldAccess, conductorAccess, coreSpineId, 1, coreAccId, coreAccUp, 10);
            patchAccess(cp, worldAccess, conductorAccess, coreAccId, 0, termNodeId, 0, 10, false);

            patchTrunk(cp, worldAccess, conductorAccess, coreSpineId, 2, topSwId[0][1], 0, 10);
            patchAccess(cp, worldAccess, conductorAccess, topSwId[0][1], 1, nvmeId, 0, 10, false);
            patchTrunk(cp, worldAccess, conductorAccess, topSwId[0][1], 2, topSwId[0][2], 0, 10);
            patchAccess(cp, worldAccess, conductorAccess, topSwId[0][2], 1, sasId, 0, 10, false);
            patchTrunk(cp, worldAccess, conductorAccess, topSwId[0][2], 2, topSwId[0][3], 0, 10);
            patchAccess(cp, worldAccess, conductorAccess, topSwId[0][3], 1, hddId, 0, 10, false);

            // Row 1: Compute-East (VLAN 20) — West Spine lane 0 + shared standalone OM4 daisy-chain at y+0!
            patchTrunk(cp, worldAccess, conductorAccess, coreRtrId, 1, topSwId[1][0], r1Up[0], 20);
            PhysicalPortLink r05R06Link = patchTrunk(cp, worldAccess, conductorAccess, topSwId[1][0], r1Up[0] + 1, topSwId[1][1], r1Up[1], 20);
            PhysicalPortLink r06R07Link = patchTrunk(cp, worldAccess, conductorAccess, topSwId[1][1], r1Up[1] + 1, topSwId[1][2], r1Up[2], 20);
            PhysicalPortLink r07R08Link = patchTrunk(cp, worldAccess, conductorAccess, topSwId[1][2], r1Up[2] + 1, topSwId[1][3], r1Up[3], 20);
            for (int col = 0; col < NUM_COLS; col++) {
                patchAccess(cp, worldAccess, conductorAccess, topSwId[1][col], 0, computeIds[col], 0, 20, false);
            }

            // 7b. Duplicate link on occupied single standalone daisy-chain span (R05 <-> R06) MUST fail ("already in use").
            boolean spanBusyRejected = false;
            try {
                cp.patchPortsValidated(
                        new PortEndpoint(topSwId[1][0], r1Up[0] + 2),
                        new PortEndpoint(topSwId[1][1], r1Up[1] + 2),
                        worldAccess, conductorAccess, null
                );
            } catch (IllegalStateException expected) {
                spanBusyRejected = expected.getMessage() != null && expected.getMessage().contains("already in use");
            }
            require(spanBusyRejected, "Duplicate optical link on occupied standalone daisy-chain span R05<->R06 must be rejected as already in use");

            // Row 2: Factory-West (VLAN 30) — West Spine lane 1 + Row 2 OM4 tray + PoE AP
            patchTrunk(cp, worldAccess, conductorAccess, coreRtrId, 2, topSwId[2][0], r09Up, 30);
            patchTrunk(cp, worldAccess, conductorAccess, topSwId[2][0], r09Up + 1, r09PoeId, r09PoeUp, 30);
            patchAccess(cp, worldAccess, conductorAccess, r09PoeId, 0, apWifi7Id, 0, 30, true);
            patchAccess(cp, worldAccess, conductorAccess, r09PoeId, 1, factoryIds[0], 0, 30, false);
            patchTrunk(cp, worldAccess, conductorAccess, topSwId[2][0], r09Up + 2, topSwId[2][1], r10Up, 30);
            patchTrunk(cp, worldAccess, conductorAccess, topSwId[2][1], r10Up + 1, topSwId[2][2], r11Up, 30);
            patchTrunk(cp, worldAccess, conductorAccess, topSwId[2][2], r11Up + 1, topSwId[2][3], 0, 30);
            patchAccess(cp, worldAccess, conductorAccess, topSwId[2][1], 0, factoryIds[1], 0, 30, false);
            patchAccess(cp, worldAccess, conductorAccess, topSwId[2][2], 0, factoryIds[2], 0, 30, false);
            patchAccess(cp, worldAccess, conductorAccess, topSwId[2][3], 1, factoryIds[3], 0, 30, false);

            // Row 3: AI-Research (VLAN 40) — West Spine lane 2 MPO 400G + Row 3 MPO 400G tray
            patchTrunk(cp, worldAccess, conductorAccess, coreRtrId, 3, topSwId[3][0], 0, 40);
            patchTrunk(cp, worldAccess, conductorAccess, topSwId[3][0], 1, topSwId[3][1], 0, 40);
            patchTrunk(cp, worldAccess, conductorAccess, topSwId[3][1], 1, topSwId[3][2], 0, 40);
            patchTrunk(cp, worldAccess, conductorAccess, topSwId[3][2], 1, topSwId[3][3], 0, 40);
            patchAccess(cp, worldAccess, conductorAccess, topSwId[3][0], 2, gpuIds[0], 0, 40, false);
            patchAccess(cp, worldAccess, conductorAccess, topSwId[3][1], 2, gpuIds[1], 0, 40, false);
            patchAccess(cp, worldAccess, conductorAccess, topSwId[3][2], 2, gpuIds[2], 0, 40, false);
            patchAccess(cp, worldAccess, conductorAccess, topSwId[3][3], 1, gpuIds[3], 0, 40, false);

            // Row 4: Wireless-Ops (VLAN 50) — West Spine lane 3 + Row 4 OM4 tray + PoE AP
            patchTrunk(cp, worldAccess, conductorAccess, coreRtrId, 4, topSwId[4][0], r17Up, 50);
            patchTrunk(cp, worldAccess, conductorAccess, topSwId[4][0], r17Up + 1, r17PoeId, r17PoeUp, 50);
            patchAccess(cp, worldAccess, conductorAccess, r17PoeId, 0, apEnt25Id, 0, 50, true);
            patchAccess(cp, worldAccess, conductorAccess, r17PoeId, 1, opsIds[0], 0, 50, false);
            patchTrunk(cp, worldAccess, conductorAccess, topSwId[4][0], r17Up + 2, topSwId[4][1], r18Up, 50);
            patchTrunk(cp, worldAccess, conductorAccess, topSwId[4][1], r18Up + 1, topSwId[4][2], r19Up, 50);
            patchTrunk(cp, worldAccess, conductorAccess, topSwId[4][2], r19Up + 1, topSwId[4][3], r20Up, 50);
            patchAccess(cp, worldAccess, conductorAccess, topSwId[4][1], 0, opsIds[1], 0, 50, false);
            patchAccess(cp, worldAccess, conductorAccess, topSwId[4][2], 0, opsIds[2], 0, 50, false);
            patchAccess(cp, worldAccess, conductorAccess, topSwId[4][3], 0, opsIds[3], 0, 50, false);

            // 8. Bind Router SVIs for all 5 subnets.
            for (int row = 0; row < NUM_ROWS; row++) {
                cp.bindRouterInterface(new RouterInterfaceBinding(coreRtrId, row, subnets[row].vlanId(), subnets[row].subnetId(), true));
            }

            // 9. Broadcast enterprise WiFi SSIDs.
            WirelessSsidConfig factorySsid = cp.upsertWirelessSsid(new WirelessSsidConfig(
                    0, apWifi7Id, "Factory-West-WiFi", 30, 10_000L, "", true
            ));
            WirelessSsidConfig opsSsid = cp.upsertWirelessSsid(new WirelessSsidConfig(
                    0, apEnt25Id, "Ops-Enterprise-25G", 50, 25_000L, "", true
            ));

            // Compile and verify daisy-chain UP + PoE + DHCP + Default-Deny.
            CompiledControlPlaneSnapshot snapDeny = cp.rebuildNow();
            require(snapDeny.getPortStatus(topSwId[1][0], r1Up[0] + 1) == PortOperationalStatus.UP
                            && snapDeny.getPortStatus(topSwId[1][1], r1Up[1]) == PortOperationalStatus.UP,
                    "Standalone daisy-chain link R05<->R06 must be UP (" + r05R06Link + ")");
            require(snapDeny.getPortStatus(topSwId[1][1], r1Up[1] + 1) == PortOperationalStatus.UP
                            && snapDeny.getPortStatus(topSwId[1][2], r1Up[2]) == PortOperationalStatus.UP,
                    "Standalone daisy-chain link R06<->R07 must be UP (" + r06R07Link + ")");
            require(snapDeny.getPortStatus(topSwId[1][2], r1Up[2] + 1) == PortOperationalStatus.UP
                            && snapDeny.getPortStatus(topSwId[1][3], r1Up[3]) == PortOperationalStatus.UP,
                    "Standalone daisy-chain link R07<->R08 must be UP (" + r07R08Link + ")");

            require(snapDeny.isDevicePoePowered(apWifi7Id), "ap_wifi7_10g must be PoE powered");
            require(snapDeny.isDevicePoePowered(apEnt25Id), "ap_enterprise_25g must be PoE powered");
            apWifi7Be.setPoePowered(true);
            apEnt25Be.setPoePowered(true);

            // Assert all 5 subnets issued DHCP leases!
            for (int row = 0; row < NUM_ROWS; row++) {
                long probeDev = switch (row) {
                    case 0 -> nvmeId;
                    case 1 -> computeIds[0];
                    case 2 -> factoryIds[0];
                    case 3 -> gpuIds[0];
                    default -> opsIds[0];
                };
                int ip = snapDeny.getEndpointIpv4(probeDev);
                require(ip != 0 && subnets[row].containsIpv4(ip),
                        "Subnet VLAN " + subnets[row].vlanId() + " failed to lease DHCP IP to dev " + probeDev + " (got " + Ipv4Cidr.format(ip) + ")");
            }

            // Default-Deny checks across isolated subnets.
            RouteTraceResult deny20To40 = snapDeny.traceRoute(computeIds[0], gpuIds[0], RoutePermissions.VIEW_STOCK, 0, "");
            require(deny20To40.finalCode() == RouteDiagnosticCode.ACL_DENIED,
                    "Expected ACL_DENIED for VLAN 20 -> VLAN 40, got " + deny20To40.finalCode());
            RouteTraceResult deny30To50 = snapDeny.traceRoute(factoryIds[0], opsIds[0], RoutePermissions.VIEW_STOCK, 0, "");
            require(deny30To50.finalCode() == RouteDiagnosticCode.ACL_DENIED,
                    "Expected ACL_DENIED for VLAN 30 -> VLAN 50, got " + deny30To50.finalCode());

            // Connect wireless client on Factory-West-WiFi (VLAN 30) & Ops-Enterprise-25G (VLAN 50).
            List<ScannedSsid> scans = cp.scanNearbySsids(dimId, player.getX(), player.getY(), player.getZ(), "");
            require(scans.size() >= 2, "Expected >= 2 nearby SSIDs, got " + scans.size());
            ScannedSsid factoryScan = scans.stream().filter(s -> s.ssidId() == factorySsid.ssidId()).findFirst().orElse(null);
            ScannedSsid opsScan = scans.stream().filter(s -> s.ssidId() == opsSsid.ssidId()).findFirst().orElse(null);
            require(factoryScan != null && opsScan != null, "Expected both enterprise SSIDs in scan results");

            long wClientFactory = cp.allocateDeviceNodeId();
            long wClientOps = cp.allocateDeviceNodeId();
            cp.connectWirelessClient(new WirelessClientSession(
                    wClientFactory, "Factory-WNT", apWifi7Id, factorySsid.ssidId(), 30, 0,
                    factoryScan.rssiDbm(), factoryScan.signalBars(), factoryScan.interDimensional()
            ));
            cp.connectWirelessClient(new WirelessClientSession(
                    wClientOps, "Ops-WNT", apEnt25Id, opsSsid.ssidId(), 50, 0,
                    opsScan.rssiDbm(), opsScan.signalBars(), opsScan.interDimensional()
            ));

            // 10. Explicit L3 ACL rules allowing VLAN 20, 30, 50 -> VLAN 10 Core-HSM (keeping 20->40 and 30->50 DENIED).
            cp.upsertRouterAclRules(coreRtrId, List.of(
                    new RouterAclRule(1, 10, true, 20, 10,
                            RoutePermissions.VIEW_STOCK | RoutePermissions.ITEM_PULL,
                            AclFilterMode.ALLOW_ALL, List.of(), 25_000L),
                    new RouterAclRule(2, 20, true, 30, 10,
                            RoutePermissions.VIEW_STOCK | RoutePermissions.ITEM_PULL,
                            AclFilterMode.ALLOW_ALL, List.of(), 10_000L),
                    new RouterAclRule(3, 30, true, 50, 10,
                            RoutePermissions.VIEW_STOCK | RoutePermissions.CRAFT_PROVIDE,
                            AclFilterMode.ALLOW_ALL, List.of(), 0L)
            ));

            CompiledControlPlaneSnapshot snapAllow = cp.rebuildNow();
            int wFactoryIp = snapAllow.getEndpointIpv4(wClientFactory);
            int wOpsIp = snapAllow.getEndpointIpv4(wClientOps);
            require(wFactoryIp != 0 && subnets[2].containsIpv4(wFactoryIp),
                    "Factory wireless client must lease VLAN 30 IP, got " + Ipv4Cidr.format(wFactoryIp));
            require(wOpsIp != 0 && subnets[4].containsIpv4(wOpsIp),
                    "Ops wireless client must lease VLAN 50 IP, got " + Ipv4Cidr.format(wOpsIp));

            require(snapAllow.canReachStorage(computeIds[0], nvmeId, RoutePermissions.VIEW_STOCK, 0),
                    "VLAN 20 -> VLAN 10 VIEW_STOCK must be ALLOWED");
            require(snapAllow.canReachStorage(wClientFactory, nvmeId, RoutePermissions.ITEM_PULL, 0),
                    "Wireless VLAN 30 -> VLAN 10 ITEM_PULL must be ALLOWED");
            require(snapAllow.canReachStorage(wClientOps, nvmeId, RoutePermissions.CRAFT_PROVIDE, 0),
                    "Wireless VLAN 50 -> VLAN 10 CRAFT_PROVIDE must be ALLOWED");
            require(snapAllow.traceRoute(computeIds[0], gpuIds[0], RoutePermissions.VIEW_STOCK, 0, "").finalCode() == RouteDiagnosticCode.ACL_DENIED,
                    "VLAN 20 -> VLAN 40 must remain ACL_DENIED");
            require(snapAllow.traceRoute(factoryIds[0], opsIds[0], RoutePermissions.VIEW_STOCK, 0, "").finalCode() == RouteDiagnosticCode.ACL_DENIED,
                    "VLAN 30 -> VLAN 50 must remain ACL_DENIED");

            // Attach wireless session metadata to player's handheld wireless_network_terminal.
            WirelessNetworkTerminalItem.setSession(wirelessStack, new WirelessTerminalSessionComponent(
                    apWifi7Id, factorySsid.ssidId(), factorySsid.ssidName(), 30,
                    wFactoryIp, 24, subnets[2].gatewayIpv4(), ""
            ));

            // 11. Stock real items from Rack 01 (which holds 0 drives!) across Tier 0 (R02), Tier 1 (R03), Tier 2 (R04).
            long coreNetId = rackNetIds[0][0];
            long stockedDiamonds = insertStockedItem(runtime, coreNetId, Items.DIAMOND, 4096, level);
            long stockedIron = insertStockedItem(runtime, coreNetId, Items.IRON_INGOT, 16384, level);
            long stockedRedstone = insertStockedItem(runtime, coreNetId, Items.REDSTONE, 8192, level);
            require(stockedDiamonds == 4096L && stockedIron == 16384L && stockedRedstone == 8192L,
                    "Expected multi-rack HSM stock inserted from Rack 01, got d=" + stockedDiamonds + " i=" + stockedIron + " r=" + stockedRedstone);

            // Explicitly assign each remote storage server to its intended HSM tier (T0/T1/T2).
            TerminalStorageTreeDeltaPayload preTree = runtime.buildTerminalStorageTreeDelta(coreNetId, false, 0, 0);
            long nvmeModId = 0L;
            long sasModId = 0L;
            long hddModId = 0L;
            for (TerminalStorageTreeDeltaPayload.VolumeView vol : preTree.volumes()) {
                for (TerminalStorageTreeDeltaPayload.ServerNodeView srv : vol.servers()) {
                    String cname = srv.customName() == null ? "" : srv.customName();
                    if (rackBottom[0][1].equals(srv.rackPos()) || cname.contains("NVMe-Hot-01")) {
                        nvmeModId = srv.serverModuleId();
                    } else if (rackBottom[0][2].equals(srv.rackPos()) || cname.contains("SAS-Warm-01")) {
                        sasModId = srv.serverModuleId();
                    } else if (rackBottom[0][3].equals(srv.rackPos()) || cname.contains("HDD-Cold-60B-01")) {
                        hddModId = srv.serverModuleId();
                    }
                }
            }
            require(nvmeModId != 0L && sasModId != 0L && hddModId != 0L,
                    "Could not resolve HSM serverModuleIds: nvme=" + nvmeModId + " sas=" + sasModId + " hdd=" + hddModId);
            final long fNvmeModId = nvmeModId;
            final long fSasModId = sasModId;
            final long fHddModId = hddModId;
            final long r02NetId = rackNetIds[0][1];
            final long r03NetId = rackNetIds[0][2];
            final long r04NetId = rackNetIds[0][3];
            runtime.runExclusiveBarrier(topo -> {
                ManagedNetwork r02Net = topo.getNetwork(r02NetId);
                ManagedNetwork r03Net = topo.getNetwork(r03NetId);
                ManagedNetwork r04Net = topo.getNetwork(r04NetId);
                require(r02Net != null && r03Net != null && r04Net != null, "Missing HSM tier rack ManagedNetworks");
                require(r02Net.getHsmController().setServerRole(fNvmeModId, StorageLayerRole.HOT_CACHE.code()),
                        "Failed to set NVMe-Hot-01 to HOT_CACHE");
                require(r03Net.getHsmController().setServerRole(fSasModId, StorageLayerRole.WARM_ACTIVE.code()),
                        "Failed to set SAS-Warm-01 to WARM_ACTIVE");
                require(r04Net.getHsmController().setServerRole(fHddModId, StorageLayerRole.COLD_BULK.code()),
                        "Failed to set HDD-Cold-60B-01 to COLD_BULK");
                r02Net.getHsmController().syncToNetwork(r02Net.getState(), runtime.getInterner());
                r03Net.getHsmController().syncToNetwork(r03Net.getState(), runtime.getInterner());
                r04Net.getHsmController().syncToNetwork(r04Net.getState(), runtime.getInterner());
            });

            TerminalStorageTreeDeltaPayload treeDelta = runtime.buildTerminalStorageTreeDelta(coreNetId, false, 0, 0);
            int serverNodes = 0;
            int t0Count = 0;
            int t1Count = 0;
            int t2Count = 0;
            for (TerminalStorageTreeDeltaPayload.VolumeView vol : treeDelta.volumes()) {
                for (TerminalStorageTreeDeltaPayload.ServerNodeView srv : vol.servers()) {
                    serverNodes++;
                    if (srv.roleCode() == StorageLayerRole.HOT_CACHE.code()) {
                        t0Count++;
                    } else if (srv.roleCode() == StorageLayerRole.WARM_ACTIVE.code()) {
                        t1Count++;
                    } else if (srv.roleCode() == StorageLayerRole.COLD_BULK.code()) {
                        t2Count++;
                    }
                }
            }
            require(serverNodes >= 3,
                    "Expected >= 3 multi-rack HSM storage servers aggregated from Rack 01 (Tier 0/1/2 across R02/R03/R04), got " + serverNodes);
            require(t0Count >= 1 && t1Count >= 1 && t2Count >= 1,
                    "Expected >= 1 server in each HSM tier (T0/T1/T2), got T0=" + t0Count + " T1=" + t1Count + " T2=" + t2Count);

            // 12. Verify physical inter-rack trunk discovery in ControlPlaneDeltaPayload.
            ControlPlaneDeltaPayload deltaPayload = ControlPlaneDeltaPayload.fromManager(cp, player, null);
            int trunkCount = deltaPayload.rackTrunks().size();
            require(trunkCount >= 19,
                    "Expected >= 19 physical inter-rack trunks in ControlPlaneDeltaPayload, got " + trunkCount);

            passSummary = "racks=20"
                    + " distinctCols=" + distinctColumns.size()
                    + " links=" + cp.getLinks().size()
                    + " trunks=" + trunkCount
                    + " hsmServers=" + serverNodes + "(T0:" + t0Count + ",T1:" + t1Count + ",T2:" + t2Count + ")"
                    + " stocked=[d:" + stockedDiamonds + ",i:" + stockedIron + ",r:" + stockedRedstone + "]"
                    + " subnets=5"
                    + " w30Ip=" + Ipv4Cidr.format(wFactoryIp)
                    + " w50Ip=" + Ipv4Cidr.format(wOpsIp)
                    + " daisyChain=UP"
                    + " deny20to40=" + deny20To40.finalCode()
                    + " deny30to50=" + deny30To50.finalCode();
            LOGGER.info("{} Server 20-rack datacenter built & verified: {}", LOG_PREFIX, passSummary);

            PacketDistributor.sendToPlayer(player, deltaPayload);
            TerminalMenu.open(player, TerminalAccessSource.blockTerminal(terminalPos), Component.literal("BeyondOS"));
            PacketDistributor.sendToPlayer(player, treeDelta);
            phase = Phase.WAITING_FOR_TERMINAL_SCREEN;
        } catch (Throwable t) {
            failAndExit(t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName(), t);
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static int requireUplinkStart(String switchId) {
        SwitchLinkCatalog.SwitchLinkSpec spec = SwitchLinkCatalog.lookup(switchId);
        require(spec != null, "Missing SwitchLinkSpec for " + switchId);
        return spec.downlinkPorts();
    }

    private static PhysicalPortLink patchTrunk(
            NetworkControlPlaneManager cp,
            de.mts.beyondstorage.neoforge.runtime.TopologyGraphAccess worldAccess,
            de.mts.beyondstorage.neoforge.cabling.CableConductorGraphAccess conductorAccess,
            long devA, int portA, long devB, int portB, int vlanId
    ) {
        PhysicalPortLink link = cp.patchPortsValidated(
                new PortEndpoint(devA, portA), new PortEndpoint(devB, portB),
                worldAccess, conductorAccess, null
        );
        cp.setSwitchPortConfig(devA, SwitchPortConfig.defaultTrunk(portA, vlanId, false, VlanBitset.singleVlan(vlanId)));
        cp.setSwitchPortConfig(devB, SwitchPortConfig.defaultTrunk(portB, vlanId, false, VlanBitset.singleVlan(vlanId)));
        return link;
    }

    private static PhysicalPortLink patchAccess(
            NetworkControlPlaneManager cp,
            de.mts.beyondstorage.neoforge.runtime.TopologyGraphAccess worldAccess,
            de.mts.beyondstorage.neoforge.cabling.CableConductorGraphAccess conductorAccess,
            long swDev, int swPort, long endDev, int endPort, int vlanId, boolean poe
    ) {
        PhysicalPortLink link = cp.patchPortsValidated(
                new PortEndpoint(swDev, swPort), new PortEndpoint(endDev, endPort),
                worldAccess, conductorAccess, null
        );
        cp.setSwitchPortConfig(swDev, SwitchPortConfig.defaultAccess(swPort, vlanId, poe));
        return link;
    }

    private static ItemStack buildNvmeHotServer(BeyondStorageRuntimeManager runtime, String name, int priority) {
        return buildServerStack("server_1u", new ServerHardwareComponent(
                id("chassis_1u"), id("board_e2_std"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_x5460"))),
                List.of(id("ram_ddr2"), id("ram_ddr2")),
                List.of(),
                List.of(id("card_nvme_expander_8"), id("nic_100g_dual_qsfp28_lp")),
                List.of(
                        new ServerHardwareComponent.DriveRef(id("nvme_item_t3"), runtime.allocatePartitionId(), 0),
                        new ServerHardwareComponent.DriveRef(id("nvme_item_t3"), runtime.allocatePartitionId(), 1)
                ),
                Optional.empty(), List.of(id("front_bay_nvme")), priority, name
        ));
    }

    private static ItemStack buildSasWarmServer(BeyondStorageRuntimeManager runtime, String name, int priority) {
        return buildServerStack("server_2u", new ServerHardwareComponent(
                id("chassis_2u"), id("board_e2_std"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_x5460"))),
                List.of(id("ram_ddr2"), id("ram_ddr2")),
                List.of(),
                List.of(id("hba_sas3_8i_lp"), id("nic_100g_dual_qsfp28_lp")),
                List.of(
                        new ServerHardwareComponent.DriveRef(id("sas_ssd_item_t3"), runtime.allocatePartitionId(), 0),
                        new ServerHardwareComponent.DriveRef(id("sas_ssd_item_t3"), runtime.allocatePartitionId(), 1)
                ),
                Optional.empty(), List.of(id("front_bay_sff"), id("front_bay_sff")), priority, name
        ));
    }

    private static ItemStack buildHddColdServer(BeyondStorageRuntimeManager runtime, String name, int priority) {
        return buildServerStack("server_4u", new ServerHardwareComponent(
                id("chassis_4u_storage_cluster"), id("board_storage_backplane"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_e5_2680"))),
                List.of(id("ram_ddr5"), id("ram_ddr5")),
                List.of(),
                List.of(id("card_hba_sas_32"), id("nic_100g_dual_qsfp28_fh")),
                List.of(
                        new ServerHardwareComponent.DriveRef(id("hdd_item_t6"), runtime.allocatePartitionId(), 0),
                        new ServerHardwareComponent.DriveRef(id("hdd_item_t6"), runtime.allocatePartitionId(), 1),
                        new ServerHardwareComponent.DriveRef(id("hdd_item_t6"), runtime.allocatePartitionId(), 2),
                        new ServerHardwareComponent.DriveRef(id("hdd_item_t6"), runtime.allocatePartitionId(), 3)
                ),
                Optional.empty(), List.of(id("front_fan"), id("front_fan"), id("front_fan"), id("front_fan")), priority, name
        ));
    }

    private static ItemStack buildComputeServer(BeyondStorageRuntimeManager runtime, String name, String nicId) {
        return buildServerStack("server_2u", new ServerHardwareComponent(
                id("chassis_2u"), id("board_e2_std"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_x5460"))),
                List.of(id("ram_ddr2"), id("ram_ddr2")),
                List.of(),
                List.of(id(nicId)),
                List.of(new ServerHardwareComponent.DriveRef(id("sata_ssd_item_t2"), runtime.allocatePartitionId(), 0)),
                Optional.empty(), List.of(id("front_bay_sff"), id("front_bay_sff")), 0, name
        ));
    }

    private static ItemStack buildGpuServer(String name) {
        return buildServerStack("server_4u", new ServerHardwareComponent(
                id("chassis_4u_sxm"), id("board_sxm5_octa"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_plat_8592"))),
                List.of(id("ram_ddr5"), id("ram_ddr5"), id("ram_ddr5"), id("ram_ddr5")),
                List.of(id("gpu_vidia_h100_sxm"), id("gpu_vidia_h100_sxm")),
                List.of(id("nic_100g_dual_qsfp28_lp")),
                List.of(),
                Optional.empty(), List.of(), 0, name
        ));
    }

    private static void placeWestSpineTray(ServerLevel level, BlockPos origin) {
        int spineX = origin.getX() - 1;
        int spineY = origin.getY() + 1;
        int maxDz = (NUM_ROWS - 1) * ROW_SPACING_Z;
        CableSpec[] laneSpecs = {
                CablePalette.FIBER_OM4_100G, // lane 0 -> row 1 (Pod 2)
                CablePalette.FIBER_OM4_100G, // lane 1 -> row 2 (Pod 3)
                CablePalette.MPO_400G,       // lane 2 -> row 3 (Pod 4)
                CablePalette.FIBER_OM4_100G  // lane 3 -> row 4 (Pod 5)
        };
        for (int dz = 0; dz <= maxDz; dz++) {
            BlockPos pos = new BlockPos(spineX, spineY, origin.getZ() - dz);
            setTrayBlock(level, pos);
            if (level.getBlockEntity(pos) instanceof CableTrayBlockEntity trayBe) {
                CableBundleNode bundle = trayBe.getBundleNode();
                for (int lane = 0; lane < laneSpecs.length; lane++) {
                    int endDz = (lane + 1) * ROW_SPACING_Z;
                    if (dz > endDz) {
                        continue;
                    }
                    bundle.placeStrand(lane, laneSpecs[lane]);
                    TrayStrand s = bundle.getStrand(lane);
                    if (dz > 0) {
                        s.setLink(Direction.SOUTH.get3DDataValue(), (byte) lane);
                    }
                    if (dz < endDz) {
                        s.setLink(Direction.NORTH.get3DDataValue(), (byte) lane);
                    }
                    if (dz == 0 || dz == endDz) {
                        s.setLink(Direction.EAST.get3DDataValue(), TrayStrand.EXTERNAL_EXIT);
                    }
                }
                trayBe.onStrandsMutated();
            }
        }
    }

    private static void placeRowChainTray(ServerLevel level, BlockPos origin, int row, CableSpec spec) {
        int trayY = origin.getY() + 1;
        int trayZ = origin.getZ() - row * ROW_SPACING_Z - 1;
        int maxDx = (NUM_COLS - 1) * COL_SPACING_X;
        for (int dx = 0; dx <= maxDx; dx++) {
            BlockPos pos = new BlockPos(origin.getX() + dx, trayY, trayZ);
            setTrayBlock(level, pos);
            if (level.getBlockEntity(pos) instanceof CableTrayBlockEntity trayBe) {
                CableBundleNode bundle = trayBe.getBundleNode();
                for (int lane = 0; lane < NUM_COLS - 1; lane++) {
                    int startDx = lane * COL_SPACING_X;
                    int endDx = (lane + 1) * COL_SPACING_X;
                    if (dx < startDx || dx > endDx) {
                        continue;
                    }
                    bundle.placeStrand(lane, spec);
                    TrayStrand s = bundle.getStrand(lane);
                    if (dx > startDx) {
                        s.setLink(Direction.WEST.get3DDataValue(), (byte) lane);
                    }
                    if (dx < endDx) {
                        s.setLink(Direction.EAST.get3DDataValue(), (byte) lane);
                    }
                    if (dx == startDx || dx == endDx) {
                        s.setLink(Direction.SOUTH.get3DDataValue(), TrayStrand.EXTERNAL_EXIT);
                    }
                }
                trayBe.onStrandsMutated();
            }
        }
    }

    private static void placeVerticalCopperDrop(ServerLevel level, BlockPos basePos) {
        placeCopperDropTray(level, basePos, null, Direction.UP, Direction.WEST);
        placeCopperDropTray(level, basePos.above(1), Direction.DOWN, null, Direction.UP);
    }

    private static void setTrayBlock(ServerLevel level, BlockPos pos) {
        BlockState state = ModBlocks.CABLE_TRAY.get().defaultBlockState()
                .setValue(CableTrayBlock.MOUNT_POSITION, TrayMountPosition.FLOOR)
                .setValue(CableTrayBlock.THEME, TrayVisualTheme.INDUSTRIAL_GALVANIZED);
        level.setBlock(pos, state, Block.UPDATE_ALL);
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

    private static void placeCopperDropTray(
            ServerLevel level,
            BlockPos pos,
            Direction link1,
            Direction link2,
            Direction ext
    ) {
        setTrayBlock(level, pos);
        if (level.getBlockEntity(pos) instanceof CableTrayBlockEntity trayBe) {
            CableBundleNode bundle = trayBe.getBundleNode();
            bundle.placeStrand(1, CablePalette.CAT_6A_10G);
            TrayStrand copper = bundle.getStrand(1);
            for (Direction d : new Direction[]{link1, link2}) {
                if (d != null) {
                    copper.setLink(d.get3DDataValue(), (byte) 1);
                }
            }
            if (ext != null) {
                copper.setLink(ext.get3DDataValue(), TrayStrand.EXTERNAL_EXIT);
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
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getSingleplayerServer() != null
                    && Thread.currentThread() != mc.getSingleplayerServer().getRunningThread()) {
                mc.getSingleplayerServer().halt(false);
            }
        } catch (Throwable ignored) {
        }
        Runtime.getRuntime().halt(1);
    }
}

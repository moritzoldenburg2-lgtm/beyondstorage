package de.mts.beyondstorage.neoforge.blockentity;

import de.mts.beyondstorage.core.compute.ComputePoolState;
import de.mts.beyondstorage.core.crafting.RecipeEntry;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.research.EmulationKernelSpec;
import de.mts.beyondstorage.core.research.KernelStatus;
import de.mts.beyondstorage.core.research.ResearchJobState;
import de.mts.beyondstorage.core.research.ResearchManager;
import de.mts.beyondstorage.core.research.ResearchStartResult;
import de.mts.beyondstorage.core.research.ResearchTier;
import de.mts.beyondstorage.neoforge.block.ResearchBayBlock;
import de.mts.beyondstorage.neoforge.data.research.ResearchProfileDefinition;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.menu.ResearchBayMenu;
import de.mts.beyondstorage.neoforge.network.ResearchBayTelemetryPayload;
import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
import de.mts.beyondstorage.neoforge.research.ResearchStationBridge;
import de.mts.beyondstorage.neoforge.research.exotic.ExoticCostAdapterRegistry;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.ManagedNetwork;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Tickless BlockEntity for {@link ResearchBayBlock}. Stores the single preview station item,
 * owns active GPU research job lifecycle cancellation on block break, and builds pull-delta
 * telemetry snapshots for {@link ResearchBayMenu}.
 */
public class ResearchBayBlockEntity extends BlockEntity implements MenuProvider {
    public static final int PREVIEW_SLOT_INDEX = 0;

    private final SimpleContainer inventory = new SimpleContainer(1) {
        @Override
        public void setChanged() {
            super.setChanged();
            ResearchBayBlockEntity.this.onPreviewSlotChanged();
        }
    };

    private boolean ownedActiveJob;
    private short ownedKernelId;
    private int ownedRecipeId;
    private boolean ownedIsRecipe;

    // Lightweight server-side cache of discovered recipes for the currently previewed station.
    private @Nullable Identifier cachedStationId;
    private List<ResearchStationBridge.DiscoveredStationRecipe> cachedRecipes = List.of();

    // Revision-gated cache for multi-machine Stage-2 UI recipe entries across 5-tick telemetry polls.
    private long cachedStage2NetId = -1L;
    private long cachedStage2RecipeVer = -1L;
    private long cachedStage2ResearchRev = -1L;
    private List<ResearchBayTelemetryPayload.RecipeUiEntry> cachedStage2Entries = List.of();

    // Client-synced state for BER holographic preview & laser sweep.
    private ItemStack clientPreviewStack = ItemStack.EMPTY;
    private boolean clientScanning;

    public ResearchBayBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.RESEARCH_BAY.get(), pos, state);
    }

    public SimpleContainer getInventory() {
        return this.inventory;
    }

    public ItemStack getPreviewStack() {
        return this.inventory.getItem(PREVIEW_SLOT_INDEX);
    }

    public ItemStack getClientPreviewStack() {
        return (this.level != null && this.level.isClientSide())
                ? this.clientPreviewStack
                : this.inventory.getItem(PREVIEW_SLOT_INDEX);
    }

    public boolean isClientScanning() {
        if (this.level != null && this.level.isClientSide()) {
            return this.clientScanning || getBlockState().getValue(ResearchBayBlock.SCANNING);
        }
        return this.ownedActiveJob || getBlockState().getValue(ResearchBayBlock.SCANNING);
    }

    public boolean hasOwnedActiveJob() {
        return this.ownedActiveJob;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level instanceof ServerLevel serverLevel) {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);
                runtime.runExclusiveBarrier(topo -> {
                    topo.upsertResearchBay(gPos);
                    topo.onNodePlaced(gPos, false, null, runtime.getWorldAccess());
                });
            }
            refreshScanningStateFromRuntime(serverLevel);
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level instanceof ServerLevel serverLevel) {
            ItemStack preview = this.inventory.getItem(PREVIEW_SLOT_INDEX);
            if (!preview.isEmpty()) {
                Containers.dropItemStack(
                        serverLevel,
                        pos.getX() + 0.5,
                        pos.getY() + 0.5,
                        pos.getZ() + 0.5,
                        preview.copy()
                );
                this.inventory.setItem(PREVIEW_SLOT_INDEX, ItemStack.EMPTY);
            }

            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                NodePos gPos = NodePos.of(serverLevel.dimension(), pos);
                final boolean wasOwner = this.ownedActiveJob;
                final short ownerKernel = this.ownedKernelId;
                final int ownerRecipe = this.ownedRecipeId;
                final boolean ownerIsRecipe = this.ownedIsRecipe;
                clearOwnedJobFlags();

                runtime.runExclusiveBarrier(topo -> {
                    if (wasOwner) {
                        ManagedNetwork net = topo.getNetworkAt(gPos);
                        if (net != null) {
                            ResearchManager rm = net.getState().getResearchManager();
                            ResearchJobState active = rm.getActiveJob();
                            if (active.isActive()
                                    && active.getTargetKernelId() == ownerKernel
                                    && active.isRecipeAnalysis() == ownerIsRecipe
                                    && (!ownerIsRecipe || active.getTargetRecipeId() == ownerRecipe)) {
                                rm.cancelActiveJob();
                            }
                        }
                    }
                    topo.removeResearchBay(gPos);
                    topo.onNodeRemoved(gPos, runtime.getWorldAccess());
                });
            } else {
                clearOwnedJobFlags();
            }
        }
        super.preRemoveSideEffects(pos, state);
    }

    /**
     * Synchronizes {@link ResearchBayBlock#SCANNING} and local job ownership flags with the
     * network's {@link ResearchManager} active job state.
     */
    public void refreshScanningStateFromRuntime(ServerLevel serverLevel) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        boolean active = false;
        if (runtime != null) {
            NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);
            Boolean result = runtime.withExclusiveBarrier(topo -> {
                topo.upsertResearchBay(gPos);
                ManagedNetwork net = topo.getNetworkAt(gPos);
                if (net == null) {
                    return Boolean.FALSE;
                }
                return net.getState().getResearchManager().getActiveJob().isActive();
            });
            active = Boolean.TRUE.equals(result);
        }

        if (!active && this.ownedActiveJob) {
            clearOwnedJobFlags();
            setChanged();
        }

        boolean shouldScan = active && this.ownedActiveJob;
        setScanningBlockState(serverLevel, shouldScan);
    }

    /**
     * Starts destructive Stage-1 hardware analysis for the preview block.
     * Consumes exactly {@code 1} item from the preview slot ONLY when
     * {@link ResearchManager#startHardwareAnalysis} returns {@link ResearchStartResult#OK}.
     */
    public byte tryStartHardwareAnalysis(ServerLevel serverLevel) {
        ItemStack preview = this.inventory.getItem(PREVIEW_SLOT_INDEX);
        if (preview.isEmpty() || !(preview.getItem() instanceof BlockItem blockItem)) {
            return ResearchStartResult.BLOCKED_NOT_VIRTUALIZABLE;
        }
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return ResearchStartResult.NO_GPU_AVAILABLE;
        }

        Identifier stationId = BuiltInRegistries.BLOCK.getKey(blockItem.getBlock());
        List<ResearchProfileDefinition> profiles = ResearchStationBridge.loadProfiles(serverLevel);
        ScalingSnapshot scaling = ScalingSnapshot.fromServerConfig();
        NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);

        byte[] resultHolder = new byte[]{ResearchStartResult.NO_GPU_AVAILABLE};
        short[] kernelHolder = new short[]{0};
        runtime.runExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(gPos);
            if (net == null) {
                resultHolder[0] = ResearchStartResult.NO_GPU_AVAILABLE;
                return;
            }
            NetworkState netState = net.getState();
            netState.forceRefreshTopology();

            ResearchStationBridge.PreviewEvaluation eval = ResearchStationBridge.evaluateStation(
                    stationId, profiles, scaling, ExoticCostAdapterRegistry.SHARED, topo
            );
            List<ResearchStationBridge.DiscoveredStationRecipe> discovered =
                    ResearchStationBridge.isStage2RecipeAnalysisTier(eval.researchTier())
                            ? ResearchStationBridge.discoverRecipesForStation(
                            serverLevel, stationId, eval.kernelSpec().getKernelId(), eval.profile(), scaling, runtime, topo)
                            : List.of();
            ResearchStationBridge.registerKernelAndRecipes(netState, eval.kernelSpec(), discovered);
            this.cachedStationId = stationId;
            this.cachedRecipes = discovered;

            short kId = eval.kernelSpec().getKernelId();
            byte startRes = netState.getResearchManager().startHardwareAnalysis(kId, netState.getComputePool());
            resultHolder[0] = startRes;
            kernelHolder[0] = kId;
        });

        byte startRes = resultHolder[0];
        if (startRes == ResearchStartResult.OK) {
            ItemStack current = this.inventory.getItem(PREVIEW_SLOT_INDEX);
            if (!current.isEmpty()) {
                current.shrink(1);
                this.inventory.setItem(PREVIEW_SLOT_INDEX, current.isEmpty() ? ItemStack.EMPTY : current);
            }
            this.ownedActiveJob = true;
            this.ownedKernelId = kernelHolder[0];
            this.ownedRecipeId = 0;
            this.ownedIsRecipe = false;
            setScanningBlockState(serverLevel, true);
            setChanged();
            syncToClient();
        }
        return startRes;
    }

    /**
     * Starts Stage-2 per-recipe analysis on an already unlocked Tier-2 kernel.
     */
    public byte tryStartRecipeAnalysis(ServerLevel serverLevel, short kernelId, int recipeId) {
        if (kernelId <= 0 || recipeId <= 0) {
            return ResearchStartResult.UNKNOWN_KERNEL;
        }
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return ResearchStartResult.NO_GPU_AVAILABLE;
        }

        List<ResearchProfileDefinition> profiles = ResearchStationBridge.loadProfiles(serverLevel);
        ScalingSnapshot scaling = ScalingSnapshot.fromServerConfig();
        NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);

        byte[] resultHolder = new byte[]{ResearchStartResult.NO_GPU_AVAILABLE};
        runtime.runExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(gPos);
            if (net == null) {
                return;
            }
            NetworkState netState = net.getState();
            netState.forceRefreshTopology();
            ResearchManager rm = netState.getResearchManager();
            EmulationKernelSpec spec = rm.getKernelSpec(kernelId);
            Identifier stationId = topo.getStationIdForKernel(kernelId);
            if (spec == null && stationId != null) {
                ResearchStationBridge.PreviewEvaluation eval = ResearchStationBridge.evaluateStation(
                        stationId, profiles, scaling, ExoticCostAdapterRegistry.SHARED, topo
                );
                spec = eval.kernelSpec();
                rm.applyConfigUpdate(spec, netState.getComputePool());
            }

            long requiredGcu = 0L;
            int analysisFe = ResearchStationBridge.computeAnalysisFePerTick(scaling);
            for (ResearchStationBridge.DiscoveredStationRecipe dr : this.cachedRecipes) {
                if (dr.kernelId() == kernelId && dr.recipeId() == recipeId) {
                    requiredGcu = dr.requiredAnalysisGcu();
                    analysisFe = dr.analysisFePerTick();
                    break;
                }
            }
            if (requiredGcu <= 0L && stationId != null) {
                ResearchStationBridge.PreviewEvaluation eval = ResearchStationBridge.evaluateStation(
                        stationId, profiles, scaling, ExoticCostAdapterRegistry.SHARED, topo
                );
                List<ResearchStationBridge.DiscoveredStationRecipe> discovered =
                        ResearchStationBridge.discoverRecipesForStation(
                                serverLevel, stationId, kernelId, eval.profile(), scaling, runtime, topo
                        );
                ResearchStationBridge.registerKernelAndRecipes(netState, eval.kernelSpec(), discovered);
                this.cachedStationId = stationId;
                this.cachedRecipes = discovered;
                for (ResearchStationBridge.DiscoveredStationRecipe dr : discovered) {
                    if (dr.recipeId() == recipeId) {
                        requiredGcu = dr.requiredAnalysisGcu();
                        analysisFe = dr.analysisFePerTick();
                        break;
                    }
                }
            }
            if (requiredGcu <= 0L) {
                RecipeEntry entry = netState.getRecipeTable().getRecipeById(recipeId);
                int inCount = (entry != null) ? entry.getInputCount() : 1;
                int tierBonus = (spec != null) ? spec.getAbstractComplexityLevel() : 1;
                requiredGcu = ResearchStationBridge.computeRecipeAnalysisGcu(null, inCount, tierBonus, scaling);
            }

            resultHolder[0] = rm.startRecipeAnalysis(kernelId, recipeId, requiredGcu, analysisFe, netState.getComputePool());
        });

        if (resultHolder[0] == ResearchStartResult.OK) {
            this.ownedActiveJob = true;
            this.ownedKernelId = kernelId;
            this.ownedRecipeId = recipeId;
            this.ownedIsRecipe = true;
            setScanningBlockState(serverLevel, true);
            setChanged();
            syncToClient();
        }
        return resultHolder[0];
    }

    /**
     * Toggles a researched emulation kernel between {@link KernelStatus#LOADED} and {@link KernelStatus#UNLOADED}.
     */
    public boolean tryToggleKernelLoad(ServerLevel serverLevel, short kernelId) {
        if (kernelId <= 0) {
            return false;
        }
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return false;
        }
        NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);
        Boolean ok = runtime.withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(gPos);
            if (net == null) {
                return Boolean.FALSE;
            }
            NetworkState netState = net.getState();
            ResearchManager rm = netState.getResearchManager();
            ComputePoolState pool = netState.getComputePool();
            byte status = rm.getKernelStatus(kernelId);
            if (status == KernelStatus.LOADED) {
                return rm.unloadKernel(kernelId, pool);
            }
            if (status == KernelStatus.UNLOADED) {
                return rm.loadKernel(kernelId, pool);
            }
            return Boolean.FALSE;
        });
        return Boolean.TRUE.equals(ok);
    }

    /**
     * Constructs the full pull-delta telemetry payload for {@link ResearchBayMenu}.
     */
    public ResearchBayTelemetryPayload buildTelemetry(ServerLevel serverLevel) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return emptyTelemetry();
        }

        ItemStack preview = this.inventory.getItem(PREVIEW_SLOT_INDEX);
        Identifier previewStationId = (!preview.isEmpty() && preview.getItem() instanceof BlockItem blockItem)
                ? BuiltInRegistries.BLOCK.getKey(blockItem.getBlock())
                : null;
        List<ResearchProfileDefinition> profiles = ResearchStationBridge.loadProfiles(serverLevel);
        ScalingSnapshot scaling = ScalingSnapshot.fromServerConfig();
        NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);

        long[] needsInitialRecipeSyncNetId = {0L};
        ResearchBayTelemetryPayload payload = buildTelemetryUnderBarrier(
                serverLevel, runtime, gPos, previewStationId, profiles, scaling, needsInitialRecipeSyncNetId, true
        );
        if (needsInitialRecipeSyncNetId[0] > 0L) {
            // First open before any terminal/recipe sync: populate RecipeTable once, then snapshot.
            runtime.triggerRecipeSync(needsInitialRecipeSyncNetId[0]);
            needsInitialRecipeSyncNetId[0] = 0L;
            payload = buildTelemetryUnderBarrier(
                    serverLevel, runtime, gPos, previewStationId, profiles, scaling, needsInitialRecipeSyncNetId, false
            );
        }

        if (payload == null) {
            return emptyTelemetry();
        }
        setScanningBlockState(serverLevel, payload.jobActive() && this.ownedActiveJob);
        return payload;
    }

    private @Nullable ResearchBayTelemetryPayload buildTelemetryUnderBarrier(
            ServerLevel serverLevel,
            BeyondStorageRuntimeManager runtime,
            NodePos gPos,
            @Nullable Identifier previewStationId,
            List<ResearchProfileDefinition> profiles,
            ScalingSnapshot scaling,
            long[] outNeedsSyncNetId,
            boolean checkEmptyRecipeTable
    ) {
        return runtime.withExclusiveBarrier(topo -> {
            topo.upsertResearchBay(gPos);
            ManagedNetwork net = topo.getNetworkAt(gPos);
            if (net == null) {
                return emptyTelemetry();
            }

            NetworkState netState = net.getState();
            if (checkEmptyRecipeTable && netState.getRecipeTable().size() == 0) {
                outNeedsSyncNetId[0] = net.getNetworkId();
                return null;
            }

            ComputePoolState pool = netState.getComputePool();
            ResearchManager rm = netState.getResearchManager();

            boolean powered = netState.getPowerGrid().isPowered();
            boolean hasPortDeficit = netState.hasPortDeficit();
            boolean online = powered && !hasPortDeficit;
            long effGcu = pool.getEffectiveGcuPerSec();
            int researchBonusBps = Math.max(0, pool.getTotalResearchMultiplierBps() - ComputePoolState.BASE_RESEARCH_MULTIPLIER_BPS);

            // Active job snapshot
            ResearchJobState job = rm.getActiveJob();
            boolean jobActive = job.isActive();
            if (!jobActive && this.ownedActiveJob) {
                clearOwnedJobFlags();
            }
            String jobTargetName = "";
            if (jobActive) {
                Identifier jobStation = topo.getStationIdForKernel(job.getTargetKernelId());
                if (job.isRecipeAnalysis()) {
                    RecipeEntry jobEntry = netState.getRecipeTable().getRecipeById(job.getTargetRecipeId());
                    Identifier outId = (jobEntry != null)
                            ? runtime.getVariantRegistry().getRegistryId(jobEntry.getOutputKey())
                            : null;
                    if (outId != null) {
                        jobTargetName = ResearchStationBridge.formatDisplayName(outId);
                    } else {
                        String key = topo.getRecipeKeyForId(job.getTargetRecipeId());
                        jobTargetName = (key != null && !key.isEmpty())
                                ? ResearchStationBridge.formatDisplayName(Identifier.tryParse(key) != null ? Identifier.tryParse(key) : Identifier.withDefaultNamespace("recipe"))
                                : ("Recipe #" + job.getTargetRecipeId());
                    }
                } else {
                    jobTargetName = (jobStation != null)
                            ? ResearchStationBridge.formatDisplayName(jobStation)
                            : ("Kernel #" + job.getTargetKernelId());
                }
            }

            // Preview evaluation
            boolean hasPreview = previewStationId != null;
            String previewIdStr = hasPreview ? previewStationId.toString() : "";
            byte previewEnergyClass = 0;
            byte previewTier = 0;
            boolean previewVirtualizable = false;
            boolean previewAlreadyResearched = false;
            byte previewStartStatus = ResearchStartResult.BLOCKED_NOT_VIRTUALIZABLE;
            long previewRequiredGcu = 0L;
            long previewResidentRamMb = 0L;
            int previewFeMultBps = 0;
            int previewCpuExpBps = 0;

            short unresearchedPreviewStage2Kernel = 0;
            String unresearchedPreviewMachineName = "";

            if (hasPreview) {
                ResearchStationBridge.PreviewEvaluation eval = ResearchStationBridge.evaluateStation(
                        previewStationId, profiles, scaling, ExoticCostAdapterRegistry.SHARED, topo
                );
                EmulationKernelSpec spec = eval.kernelSpec();
                short kId = spec.getKernelId();

                boolean isStage2 = ResearchStationBridge.isStage2RecipeAnalysisTier(eval.researchTier());
                if (isStage2) {
                    if (!previewStationId.equals(this.cachedStationId) || this.cachedRecipes.isEmpty()) {
                        this.cachedRecipes = ResearchStationBridge.discoverRecipesForStation(
                                serverLevel, previewStationId, kId, eval.profile(), scaling, runtime, topo
                        );
                        this.cachedStationId = previewStationId;
                    }
                    // Register kernel spec; only add discovered recipes if missing from RecipeTable so tag alternatives from NetworkRecipeSyncService are never clobbered!
                    netState.getResearchManager().applyConfigUpdate(spec, netState.getComputePool());
                    for (ResearchStationBridge.DiscoveredStationRecipe dr : this.cachedRecipes) {
                        if (netState.getRecipeTable().getRecipeById(dr.recipeId()) == null) {
                            netState.getRecipeTable().register(dr.coreEntry());
                        }
                    }
                } else {
                    this.cachedStationId = previewStationId;
                    this.cachedRecipes = List.of();
                    ResearchStationBridge.registerKernelAndRecipes(netState, spec, List.of());
                }

                previewEnergyClass = eval.energyClass();
                previewTier = eval.researchTier();
                previewVirtualizable = spec.isVirtualizable();
                previewAlreadyResearched = rm.isKernelResearched(kId);
                previewRequiredGcu = spec.getHardwareResearchGcu();
                previewResidentRamMb = spec.getResidentRamMb();
                previewFeMultBps = spec.getFeMultiplierBps();
                previewCpuExpBps = spec.getCpuCoreExponentBps();

                if (!spec.isVirtualizable()) {
                    previewStartStatus = ResearchStartResult.BLOCKED_NOT_VIRTUALIZABLE;
                } else if (spec.isExoticBlocked()) {
                    previewStartStatus = ResearchStartResult.BLOCKED_EXOTIC_NO_ADAPTER;
                } else if (previewAlreadyResearched) {
                    previewStartStatus = ResearchStartResult.ALREADY_RESEARCHED;
                } else if (jobActive) {
                    previewStartStatus = ResearchStartResult.JOB_ALREADY_ACTIVE;
                } else if (pool.getTotalGpuGcuPerSec() <= 0L) {
                    previewStartStatus = ResearchStartResult.NO_GPU_AVAILABLE;
                } else {
                    previewStartStatus = ResearchStartResult.OK;
                }

                if (isStage2 && !previewAlreadyResearched) {
                    unresearchedPreviewStage2Kernel = kId;
                    unresearchedPreviewMachineName = ResearchStationBridge.formatDisplayName(eval.stationId());
                }
            }

            // Collect Stage-2 recipes across every researched Stage-2 machine kernel, cached by network/table/research revisions!
            long curNetId = net.getNetworkId();
            long curRecipeVer = netState.getRecipeTable().getVersion();
            long curResearchRev = rm.getRevision();
            if (curNetId != this.cachedStage2NetId
                    || curRecipeVer != this.cachedStage2RecipeVer
                    || curResearchRev != this.cachedStage2ResearchRev) {
                this.cachedStage2Entries = ResearchStationBridge.collectResearchedStage2Recipes(
                        netState, topo, runtime.getVariantRegistry(), profiles, scaling
                );
                this.cachedStage2NetId = curNetId;
                this.cachedStage2RecipeVer = curRecipeVer;
                this.cachedStage2ResearchRev = curResearchRev;
            }

            List<ResearchBayTelemetryPayload.RecipeUiEntry> recipeEntries;
            if (unresearchedPreviewStage2Kernel > 0 && this.cachedStage2Entries.isEmpty()) {
                recipeEntries = new ArrayList<>(Math.min(this.cachedRecipes.size(), ResearchBayTelemetryPayload.MAX_RECIPE_ENTRIES));
                for (ResearchStationBridge.DiscoveredStationRecipe dr : this.cachedRecipes) {
                    if (recipeEntries.size() >= ResearchBayTelemetryPayload.MAX_RECIPE_ENTRIES) {
                        break;
                    }
                    recipeEntries.add(new ResearchBayTelemetryPayload.RecipeUiEntry(
                            unresearchedPreviewStage2Kernel,
                            unresearchedPreviewMachineName,
                            dr.recipeId(),
                            dr.displayLabel(),
                            dr.primaryOutputId().toString(),
                            dr.outputAmount(),
                            dr.requiredAnalysisGcu(),
                            false
                    ));
                }
            } else {
                recipeEntries = this.cachedStage2Entries;
            }

            // Researched / registered kernels list for Sub-Tab 2
            int kernelCount = rm.getKernelCount();
            List<ResearchBayTelemetryPayload.KernelUiEntry> kernelEntries = new ArrayList<>(kernelCount);
            for (int i = 0; i < kernelCount && kernelEntries.size() < ResearchBayTelemetryPayload.MAX_KERNEL_ENTRIES; i++) {
                short kId = rm.getKernelIdAt(i);
                EmulationKernelSpec spec = rm.getKernelSpec(kId);
                if (spec == null || !rm.isKernelResearched(kId)) {
                    continue;
                }
                Identifier stId = topo.getStationIdForKernel(kId);
                kernelEntries.add(new ResearchBayTelemetryPayload.KernelUiEntry(
                        kId,
                        (stId != null) ? stId.toString() : ("unknown:" + kId),
                        spec.getEnergyClass(),
                        spec.getResearchTier(),
                        rm.getKernelStatus(kId),
                        true,
                        spec.getResidentRamMb(),
                        spec.getFeMultiplierBps(),
                        rm.getUnlockedRecipeCount(kId)
                ));
            }
            kernelEntries.sort(Comparator.comparing(ResearchBayTelemetryPayload.KernelUiEntry::stationId));

            return new ResearchBayTelemetryPayload(
                    this.worldPosition,
                    net.getNetworkId(),
                    online,
                    powered,
                    hasPortDeficit,
                    effGcu,
                    researchBonusBps,
                    pool.getLoadedKernelRamMb(),
                    pool.getTotalRamMb(),
                    jobActive,
                    job.isRecipeAnalysis(),
                    job.getTargetKernelId(),
                    job.getTargetRecipeId(),
                    jobTargetName,
                    job.getCompletedGcu(),
                    job.getRequiredGcu(),
                    job.getFePerTick(),
                    hasPreview,
                    previewIdStr,
                    previewEnergyClass,
                    previewTier,
                    previewVirtualizable,
                    previewAlreadyResearched,
                    previewStartStatus,
                    previewRequiredGcu,
                    previewResidentRamMb,
                    previewFeMultBps,
                    previewCpuExpBps,
                    recipeEntries,
                    kernelEntries
            );
        });
    }

    private ResearchBayTelemetryPayload emptyTelemetry() {
        return new ResearchBayTelemetryPayload(
                this.worldPosition,
                0L,
                false,
                false,
                false,
                0L,
                0,
                0L,
                0L,
                false,
                false,
                (short) 0,
                0,
                "",
                0L,
                0L,
                0,
                false,
                "",
                (byte) 0,
                (byte) 0,
                false,
                false,
                ResearchStartResult.BLOCKED_NOT_VIRTUALIZABLE,
                0L,
                0L,
                0,
                0,
                List.of(),
                List.of()
        );
    }

    private void clearOwnedJobFlags() {
        this.ownedActiveJob = false;
        this.ownedKernelId = 0;
        this.ownedRecipeId = 0;
        this.ownedIsRecipe = false;
    }

    private void setScanningBlockState(ServerLevel serverLevel, boolean scanning) {
        BlockState current = getBlockState();
        if (current.hasProperty(ResearchBayBlock.SCANNING) && current.getValue(ResearchBayBlock.SCANNING) != scanning) {
            serverLevel.setBlock(this.worldPosition, current.setValue(ResearchBayBlock.SCANNING, scanning), Block.UPDATE_CLIENTS);
            syncToClient();
        }
    }

    private void onPreviewSlotChanged() {
        ItemStack stack = this.inventory.getItem(PREVIEW_SLOT_INDEX);
        if (!stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem) {
            Identifier nextId = BuiltInRegistries.BLOCK.getKey(blockItem.getBlock());
            if (!nextId.equals(this.cachedStationId)) {
                this.cachedStationId = null;
                this.cachedRecipes = List.of();
            }
        }
        setChanged();
        syncToClient();
    }

    private void syncToClient() {
        if (this.level != null && !this.level.isClientSide()) {
            BlockState state = getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_ALL);
        }
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        ItemStack stack = this.inventory.getItem(PREVIEW_SLOT_INDEX);
        if (!stack.isEmpty()) {
            output.store("preview_stack", ItemStack.CODEC, stack);
        }
        output.putBoolean("owned_job", this.ownedActiveJob);
        output.putInt("owned_kernel_id", this.ownedKernelId);
        output.putInt("owned_recipe_id", this.ownedRecipeId);
        output.putBoolean("owned_is_recipe", this.ownedIsRecipe);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.inventory.setItem(PREVIEW_SLOT_INDEX,
                input.read("preview_stack", ItemStack.CODEC).orElse(ItemStack.EMPTY));
        this.ownedActiveJob = input.getBooleanOr("owned_job", false);
        this.ownedKernelId = (short) input.getIntOr("owned_kernel_id", 0);
        this.ownedRecipeId = input.getIntOr("owned_recipe_id", 0);
        this.ownedIsRecipe = input.getBooleanOr("owned_is_recipe", false);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        ItemStack stack = this.inventory.getItem(PREVIEW_SLOT_INDEX);
        if (!stack.isEmpty()) {
            Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
            tag.putString("preview_id", itemId.toString());
            tag.putInt("preview_cnt", stack.getCount());
        }
        tag.putBoolean("scanning", this.ownedActiveJob || getBlockState().getValue(ResearchBayBlock.SCANNING));
        return tag;
    }

    @Override
    public void handleUpdateTag(ValueInput input) {
        String rawId = input.getStringOr("preview_id", "");
        int cnt = Math.max(0, input.getIntOr("preview_cnt", 0));
        if (!rawId.isEmpty() && cnt > 0) {
            Identifier id = Identifier.tryParse(rawId);
            if (id != null && BuiltInRegistries.ITEM.containsKey(id)) {
                Item item = BuiltInRegistries.ITEM.getValue(id);
                if (item != Items.AIR) {
                    this.clientPreviewStack = new ItemStack(item, Math.min(cnt, item.getDefaultMaxStackSize()));
                } else {
                    this.clientPreviewStack = ItemStack.EMPTY;
                }
            } else {
                this.clientPreviewStack = ItemStack.EMPTY;
            }
        } else {
            this.clientPreviewStack = ItemStack.EMPTY;
        }
        this.clientScanning = input.getBooleanOr("scanning", false);
    }

    @Override
    public void onDataPacket(Connection connection, ValueInput valueInput) {
        handleUpdateTag(valueInput);
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.beyondstorage.research_bay");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new ResearchBayMenu(containerId, playerInventory, this);
    }
}

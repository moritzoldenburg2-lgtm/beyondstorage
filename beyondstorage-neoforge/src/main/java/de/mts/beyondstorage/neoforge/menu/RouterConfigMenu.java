package de.mts.beyondstorage.neoforge.menu;

import de.mts.beyondstorage.core.network.RouterLink;
import de.mts.beyondstorage.core.network.RouterPermission;
import de.mts.beyondstorage.core.network.RouterRuleSet;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKeyInterner;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.routing.RouterAclRule;
import de.mts.beyondstorage.core.storage.StoragePool;
import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import de.mts.beyondstorage.neoforge.fabric.RackColumnManager;
import de.mts.beyondstorage.neoforge.fabric.SwitchLinkCatalog;
import de.mts.beyondstorage.neoforge.network.RouterConfigActionPayload;
import de.mts.beyondstorage.neoforge.network.RouterConfigTelemetryPayload;
import de.mts.beyondstorage.neoforge.network.RouterConfigTelemetryPayload.RuleUiEntry;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModMenus;
import de.mts.beyondstorage.neoforge.routing.RouterAclService;
import de.mts.beyondstorage.neoforge.routing.RouterSlotConfig;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.ManagedNetwork;
import de.mts.beyondstorage.neoforge.runtime.NetworkTopologyService;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import de.mts.beyondstorage.neoforge.runtime.ResourceVariantRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Container menu for configuring an installed {@code CORE_L3} router ({@code router_module} or
 * {@code router_core_*}) inside a {@code server_rack}.
 *
 * <p>Provides standard 36 player inventory slots and 5-tick pull-delta telemetry sync while open.</p>
 */
public final class RouterConfigMenu extends AbstractContainerMenu {
    public static final int IMAGE_WIDTH = 384;
    public static final int IMAGE_HEIGHT = 252;
    public static final int INV_LEFT_X = 112;
    public static final int INV_TOP_Y = 170;
    public static final int PLAYER_SLOT_COUNT = 36;
    public static final int MAIN_INV_END = 27;
    public static final int POLL_INTERVAL_TICKS = 5;

    private final BlockPos rackPos;
    private final int routerBaseU;
    private final @Nullable ServerRackBlockEntity rackBe;
    private final ContainerLevelAccess access;
    private final Player player;

    private int ticksSinceLastPoll;
    private boolean initialSent;
    private boolean forceSync;
    private @Nullable RouterConfigTelemetryPayload lastSentPayload;

    public RouterConfigMenu(int containerId, Inventory playerInventory, ServerRackBlockEntity rackBe, int routerBaseU) {
        super(ModMenus.ROUTER_CONFIG.get(), containerId);
        this.rackBe = rackBe;
        this.rackPos = rackBe.getBlockPos();
        this.routerBaseU = routerBaseU;
        this.player = playerInventory.player;
        this.access = (rackBe.getLevel() != null)
                ? ContainerLevelAccess.create(rackBe.getLevel(), this.rackPos)
                : ContainerLevelAccess.NULL;
        addStandardInventorySlots(playerInventory, INV_LEFT_X, INV_TOP_Y);
    }

    public RouterConfigMenu(int containerId, Inventory playerInventory, RegistryFriendlyByteBuf extraData) {
        super(ModMenus.ROUTER_CONFIG.get(), containerId);
        this.rackPos = BlockPos.STREAM_CODEC.decode(extraData);
        this.routerBaseU = extraData.readVarInt();
        this.player = playerInventory.player;
        this.rackBe = (playerInventory.player.level().getBlockEntity(this.rackPos) instanceof ServerRackBlockEntity be)
                ? be
                : null;
        this.access = ContainerLevelAccess.NULL;
        addStandardInventorySlots(playerInventory, INV_LEFT_X, INV_TOP_Y);
    }

    public static void open(ServerPlayer player, ServerRackBlockEntity rackBe, int routerBaseU) {
        BlockPos pos = rackBe.getBlockPos();
        player.openMenu(
                new SimpleMenuProvider(
                        (id, inv, p) -> new RouterConfigMenu(id, inv, rackBe, routerBaseU),
                        Component.translatable("beyondstorage.ui.router.title")
                ),
                buf -> {
                    BlockPos.STREAM_CODEC.encode(buf, pos);
                    buf.writeVarInt(routerBaseU);
                }
        );
    }

    public BlockPos getRackPos() {
        return this.rackPos;
    }

    public int getRouterBaseU() {
        return this.routerBaseU;
    }

    public @Nullable ServerRackBlockEntity getRackBlockEntity() {
        return this.rackBe;
    }

    @Override
    public boolean stillValid(Player player) {
        if (!AbstractContainerMenu.stillValid(this.access, player, ModBlocks.SERVER_RACK.get())) {
            return false;
        }
        return this.rackBe == null || this.rackBe.isRouterModuleAt(this.routerBaseU);
    }

    @Override
    public void sendAllDataToRemote() {
        super.sendAllDataToRemote();
        forcePushTelemetry();
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (!(this.player instanceof ServerPlayer serverPlayer)
                || this.rackBe == null
                || !(this.rackBe.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        this.ticksSinceLastPoll++;
        if (!this.initialSent || this.forceSync || this.ticksSinceLastPoll >= POLL_INTERVAL_TICKS) {
            this.ticksSinceLastPoll = 0;
            this.forceSync = false;
            pushTelemetryIfChanged(serverPlayer, serverLevel);
        }
    }

    public void forcePushTelemetry() {
        this.forceSync = true;
        if (this.player instanceof ServerPlayer serverPlayer
                && this.rackBe != null
                && this.rackBe.getLevel() instanceof ServerLevel serverLevel) {
            this.ticksSinceLastPoll = 0;
            this.forceSync = false;
            pushTelemetryIfChanged(serverPlayer, serverLevel);
        }
    }

    private void pushTelemetryIfChanged(ServerPlayer serverPlayer, ServerLevel serverLevel) {
        if (this.rackBe == null) {
            return;
        }
        RouterConfigTelemetryPayload current = buildTelemetry(serverLevel);
        if (!this.initialSent || !Objects.equals(current, this.lastSentPayload)) {
            this.initialSent = true;
            this.lastSentPayload = current;
            PacketDistributor.sendToPlayer(serverPlayer, current);
        }
    }

    private RouterConfigTelemetryPayload buildTelemetry(ServerLevel serverLevel) {
        if (this.rackBe == null) {
            return standbyPayload(0L, "router_module", RouterSlotConfig.EMPTY);
        }
        String modelId = this.rackBe.getRouterItemIdAt(this.routerBaseU);
        RouterSlotConfig slotCfg = this.rackBe.getRouterSlotConfig(this.routerBaseU);
        long routerModuleId = this.rackBe.getModuleIdAt(this.routerBaseU);
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null || routerModuleId <= 0L) {
            return standbyPayload(routerModuleId, modelId, slotCfg);
        }

        SwitchLinkCatalog.SwitchLinkSpec spec = SwitchLinkCatalog.lookup(modelId);
        int totalPorts = (spec != null) ? spec.totalPorts() : 0;
        long maxL3Mbps = RouterAclService.resolveRouterL3ThroughputMbps(modelId);
        RouterAclService aclService = runtime.getRouterAclService();
        RouterAclService.RouterTelemetry tel = aclService.getTelemetry(routerModuleId);
        long packedPos = RackColumnManager.packPos(this.rackPos);
        int nodeId = runtime.getRackColumnManager().getFabricNodeIdForRackUnit(packedPos, this.routerBaseU);
        long activeL3Mbps = (nodeId > 0)
                ? runtime.getFabricTopologyManager().getActiveSnapshot().getRouterAllocatedL3Mbps(nodeId)
                : tel.getActiveL3Mbps();
        tel.setActiveL3Mbps(activeL3Mbps);

        ResourceVariantRegistry variants = runtime.getVariantRegistry();
        ResourceKeyInterner interner = runtime.getInterner();
        NodePos gPos = NodePos.of(serverLevel.dimension(), this.rackPos);

        RouterConfigTelemetryPayload result = runtime.withExclusiveBarrier(topo -> {
            ManagedNetwork hostNet = topo.getNetworkAt(gPos);
            long hostNetId = (hostNet != null) ? hostNet.getNetworkId() : 0L;
            boolean online = hostNet != null && hostNet.getState().getPowerGrid().isPowered();
            Set<Integer> vlans = new TreeSet<>();
            vlans.add(1);
            if (hostNet != null) {
                StoragePool pool = hostNet.getState().getStoragePool();
                for (int i = 0; i < pool.getPartitionCount(); i++) {
                    int v = pool.getPartitionAt(i).getVlanId();
                    if (v >= 1 && v <= 4094) {
                        vlans.add(v);
                    }
                }
            }
            for (RouterAclRule r : slotCfg.rules()) {
                if (r.sourceVlanId() > 0) {
                    vlans.add(r.sourceVlanId());
                }
                if (r.targetVlanId() > 0) {
                    vlans.add(r.targetVlanId());
                }
            }
            NetworkTopologyService.RouterUplinkStatus status = topo.inspectRouterStatus(routerModuleId, hostNetId);
            RouterLink link = status.link();
            return new RouterConfigTelemetryPayload(
                    this.rackPos,
                    this.routerBaseU,
                    routerModuleId,
                    hostNetId,
                    status.mainNetworkId(),
                    status.subNetworkId(),
                    status.uplinkConnected(),
                    status.cycleBlocked(),
                    status.hopDepth(),
                    status.effectiveBwPerTick(),
                    link.getLastTransferredSubUnits(),
                    link.isFeBridgeEnabled() || slotCfg.powerBridge().isActive(),
                    slotCfg.powerBridge().isActive() ? slotCfg.powerBridge().maxTransferFePerTick() : link.getMaxFeBridgePerTick(),
                    link.getInboundRules().getMode(),
                    link.getOutboundRules().getMode(),
                    extractUiRules(link.getInboundRules(), variants, interner),
                    extractUiRules(link.getOutboundRules(), variants, interner),
                    modelId,
                    online,
                    totalPorts,
                    maxL3Mbps,
                    activeL3Mbps,
                    tel.getRoutedOkCount(),
                    tel.getAclDeniedCount(),
                    tel.getLastPowerBridgeFePerTick(),
                    new ArrayList<>(vlans),
                    slotCfg
            );
        });
        return (result != null) ? result : standbyPayload(routerModuleId, modelId, slotCfg);
    }

    private RouterConfigTelemetryPayload standbyPayload(long routerModuleId, String modelId, RouterSlotConfig slotCfg) {
        SwitchLinkCatalog.SwitchLinkSpec spec = SwitchLinkCatalog.lookup(modelId);
        int totalPorts = (spec != null) ? spec.totalPorts() : 0;
        long maxL3 = RouterAclService.resolveRouterL3ThroughputMbps(modelId);
        return new RouterConfigTelemetryPayload(
                this.rackPos, this.routerBaseU, routerModuleId, 0L, 0L, 0L,
                false, false, 0, 0L, 0L,
                slotCfg.powerBridge().isActive(), slotCfg.powerBridge().maxTransferFePerTick(),
                RouterPermission.MODE_WHITELIST, RouterPermission.MODE_WHITELIST,
                List.of(), List.of(),
                modelId, false, totalPorts, maxL3, 0L, 0L, 0L, 0L, List.of(1), slotCfg
        );
    }

    private static List<RuleUiEntry> extractUiRules(
            RouterRuleSet ruleSet,
            ResourceVariantRegistry variants,
            ResourceKeyInterner interner
    ) {
        int count = Math.min(ruleSet.getRuleCount(), RouterConfigTelemetryPayload.MAX_RULES_PER_SIDE);
        List<RuleUiEntry> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            long key = ruleSet.getRuleKeyAt(i);
            byte kind = ResourceKey.kindOf(key);
            byte perms = (byte) (ruleSet.getRulePermissionsAt(i) & RouterPermission.ALL);
            Identifier id = variants.getRegistryId(key);
            if (id == null) {
                String canonical = interner.getCanonicalId(key);
                if (canonical != null && !canonical.isEmpty()) {
                    int sep = canonical.indexOf('|');
                    id = Identifier.tryParse(sep >= 0 ? canonical.substring(0, sep) : canonical);
                }
            }
            if (id != null) {
                out.add(new RuleUiEntry(kind, id, perms));
            }
        }
        out.sort(Comparator
                .comparingInt((RuleUiEntry e) -> e.resourceKind() & 0xFF)
                .thenComparing(e -> e.resourceId().toString()));
        return out;
    }

    public void handleAction(ServerPlayer serverPlayer, RouterConfigActionPayload payload) {
        if (this.rackBe == null || !(this.rackBe.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        byte action = payload.action();
        if (action == RouterConfigActionPayload.ACTION_BACK_TO_RACK) {
            serverPlayer.openMenu(this.rackBe, this.rackPos);
            return;
        }

        if (action == RouterConfigActionPayload.ACTION_UPSERT_ACL_RULE && payload.aclRule() != null) {
            RouterSlotConfig current = this.rackBe.getRouterSlotConfig(this.routerBaseU);
            RouterSlotConfig next = current.withAddedOrUpdatedRule(payload.aclRule());
            this.rackBe.setRouterSlotConfig(this.routerBaseU, next);
            this.initialSent = false;
            forcePushTelemetry();
            return;
        }
        if (action == RouterConfigActionPayload.ACTION_DELETE_ACL_RULE) {
            RouterSlotConfig current = this.rackBe.getRouterSlotConfig(this.routerBaseU);
            RouterSlotConfig next = current.withRemovedRule(payload.targetRuleId());
            this.rackBe.setRouterSlotConfig(this.routerBaseU, next);
            this.initialSent = false;
            forcePushTelemetry();
            return;
        }
        if (action == RouterConfigActionPayload.ACTION_TOGGLE_ACL_RULE) {
            RouterSlotConfig current = this.rackBe.getRouterSlotConfig(this.routerBaseU);
            RouterSlotConfig next = current.withToggledRule(payload.targetRuleId());
            this.rackBe.setRouterSlotConfig(this.routerBaseU, next);
            this.initialSent = false;
            forcePushTelemetry();
            return;
        }
        if (action == RouterConfigActionPayload.ACTION_REORDER_ACL_RULE) {
            RouterSlotConfig current = this.rackBe.getRouterSlotConfig(this.routerBaseU);
            RouterSlotConfig next = current.withMovedRuleOrder(payload.targetRuleId(), payload.moveUp());
            this.rackBe.setRouterSlotConfig(this.routerBaseU, next);
            this.initialSent = false;
            forcePushTelemetry();
            return;
        }
        if (action == RouterConfigActionPayload.ACTION_UPDATE_POWER_BRIDGE && payload.powerBridge() != null) {
            RouterSlotConfig current = this.rackBe.getRouterSlotConfig(this.routerBaseU);
            RouterSlotConfig next = current.withPowerBridge(payload.powerBridge());
            this.rackBe.setRouterSlotConfig(this.routerBaseU, next);
            this.initialSent = false;
            forcePushTelemetry();
            return;
        }

        if (action == RouterConfigActionPayload.ACTION_APPLY_CONFIG) {
            long routerModuleId = this.rackBe.getModuleIdAt(this.routerBaseU);
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime == null || routerModuleId <= 0L) {
                return;
            }
            ResourceVariantRegistry variants = runtime.getVariantRegistry();
            NodePos gPos = NodePos.of(serverLevel.dimension(), this.rackPos);
            long clampedMaxFe = Math.max(0L, payload.maxFeBridgePerTick());

            runtime.runExclusiveBarrier(topo -> {
                ManagedNetwork hostNet = topo.getNetworkAt(gPos);
                long hostNetId = (hostNet != null) ? hostNet.getNetworkId() : 0L;
                NetworkTopologyService.RouterUplinkStatus status = topo.inspectRouterStatus(routerModuleId, hostNetId);
                RouterLink link = topo.getOrCreateRouterLink(routerModuleId, status.mainNetworkId(), hostNetId);
                link.setFeBridgeEnabled(payload.feBridgeEnabled());
                link.setMaxFeBridgePerTick(clampedMaxFe);
                applyRules(link.getInboundRules(), payload.inboundMode(), payload.inboundRules(), variants);
                applyRules(link.getOutboundRules(), payload.outboundMode(), payload.outboundRules(), variants);
            });
            this.rackBe.setChanged();
            this.initialSent = false;
            forcePushTelemetry();
        }
    }

    private static void applyRules(
            RouterRuleSet target,
            byte mode,
            List<RuleUiEntry> entries,
            ResourceVariantRegistry variants
    ) {
        target.setMode(RouterConfigTelemetryPayload.clampMode(mode));
        target.clear();
        int limit = Math.min(entries.size(), RouterConfigTelemetryPayload.MAX_RULES_PER_SIDE);
        for (int i = 0; i < limit; i++) {
            RuleUiEntry entry = entries.get(i);
            if (entry.resourceId() == null) {
                continue;
            }
            long key = (entry.resourceKind() == ResourceKind.FLUID)
                    ? variants.internPlainFluid(entry.resourceId())
                    : variants.internPlainItem(entry.resourceId());
            if (ResourceKey.isValid(key)) {
                target.setRule(key, (byte) (entry.permissions() & RouterPermission.ALL));
            }
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= this.slots.size()) {
            return ItemStack.EMPTY;
        }
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        if (index < MAIN_INV_END) {
            if (!moveItemStackTo(stack, MAIN_INV_END, PLAYER_SLOT_COUNT, false)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (!moveItemStackTo(stack, 0, MAIN_INV_END, false)) {
                return ItemStack.EMPTY;
            }
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }
}

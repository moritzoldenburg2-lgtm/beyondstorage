package de.mts.beyondstorage.neoforge.blockentity;

import de.mts.beyondstorage.neoforge.component.ApTransceiverComponent;
import de.mts.beyondstorage.neoforge.component.TabletBindingComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareCategory;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.menu.AccessPointMenu;
import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.registry.ModItems;
import de.mts.beyondstorage.neoforge.runtime.AccessPointRegistry;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.ManagedNetwork;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

/**
 * Passive BlockEntity for {@code access_point} with <strong>zero {@code BlockEntityTicker}</strong>.
 * Holds 1 transceiver slot ({@code ap_transceiver_t2..t4}) and 1 {@code network_tablet} pairing slot.
 */
public class AccessPointBlockEntity extends BlockEntity implements MenuProvider {
    private final SimpleContainer transceiverInv = new SimpleContainer(1) {
        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public void setChanged() {
            super.setChanged();
            AccessPointBlockEntity.this.setChanged();
            if (AccessPointBlockEntity.this.level instanceof ServerLevel serverLevel) {
                AccessPointBlockEntity.this.syncToRuntime(serverLevel);
            }
        }
    };

    private final SimpleContainer tabletInv = new SimpleContainer(1) {
        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public void setChanged() {
            super.setChanged();
            AccessPointBlockEntity.this.setChanged();
        }
    };

    public AccessPointBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ACCESS_POINT.get(), pos, state);
    }

    public SimpleContainer getTransceiverInventory() {
        return this.transceiverInv;
    }

    public SimpleContainer getTabletInventory() {
        return this.tabletInv;
    }

    public static boolean isValidTransceiverItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!"beyondstorage".equals(id.getNamespace())) {
            return false;
        }
        String path = id.getPath();
        return path.equals("ap_transceiver_t2")
                || path.equals("ap_transceiver_t3")
                || path.equals("ap_transceiver_t4");
    }

    public static boolean isTabletItem(ItemStack stack) {
        return !stack.isEmpty() && stack.is(ModItems.NETWORK_TABLET.get());
    }

    public int[] resolveRangeAndFe(ServerLevel serverLevel) {
        ScalingSnapshot scaling = ScalingSnapshot.fromServerConfig();
        ItemStack stack = this.transceiverInv.getItem(0);
        if (stack.isEmpty() || !isValidTransceiverItem(stack)) {
            return new int[]{
                    AccessPointRegistry.DEFAULT_RANGE_CHUNKS,
                    scaling.scaleFePerTick(AccessPointRegistry.DEFAULT_FE_PER_TICK)
            };
        }
        HardwareLookup lookup = HardwareLookup.fromRegistry(serverLevel.registryAccess());
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        Optional<HardwareDefinition> defOpt = lookup.findByItem(id);
        if (defOpt.isPresent() && defOpt.get().parsedCategory().orElse(null) == HardwareCategory.TRANSCEIVER) {
            HardwareDefinition.Stats stats = defOpt.get().stats();
            return new int[]{
                    Math.max(1, stats.chunkRadius()),
                    scaling.scaleFePerTick(Math.max(0, stats.fePerTick()))
            };
        }
        return new int[]{
                AccessPointRegistry.DEFAULT_RANGE_CHUNKS,
                scaling.scaleFePerTick(AccessPointRegistry.DEFAULT_FE_PER_TICK)
        };
    }

    public boolean tryLinkTablet(ServerLevel serverLevel) {
        ItemStack tablet = this.tabletInv.getItem(0);
        if (!isTabletItem(tablet)) {
            return false;
        }
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return false;
        }
        NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);
        Long netId = runtime.withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(gPos);
            return (net == null) ? null : net.getNetworkId();
        });
        if (netId == null || netId <= 0L) {
            return false;
        }
        tablet.set(ModDataComponents.TABLET_BINDING.get(),
                new TabletBindingComponent(netId, serverLevel.dimension().identifier()));
        this.tabletInv.setChanged();
        setChanged();
        return true;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level instanceof ServerLevel serverLevel) {
            syncToRuntime(serverLevel);
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level instanceof ServerLevel serverLevel) {
            ItemStack tablet = this.tabletInv.getItem(0);
            if (!tablet.isEmpty()) {
                this.tabletInv.setItem(0, ItemStack.EMPTY);
                Containers.dropItemStack(serverLevel, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, tablet);
            }
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                NodePos gPos = NodePos.of(serverLevel.dimension(), pos);
                runtime.runExclusiveBarrier(topo ->
                        topo.onNodeRemoved(gPos, runtime.getWorldAccess()));
            }
        }
        super.preRemoveSideEffects(pos, state);
    }

    public void syncToRuntime(ServerLevel serverLevel) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return;
        }
        int[] stats = resolveRangeAndFe(serverLevel);
        NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);
        runtime.runExclusiveBarrier(topo ->
                topo.upsertAccessPoint(gPos, stats[0], stats[1]));
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        ItemStack transceiver = this.transceiverInv.getItem(0);
        if (!transceiver.isEmpty()) {
            output.putString("transceiver_id", BuiltInRegistries.ITEM.getKey(transceiver.getItem()).toString());
        }
        ItemStack tablet = this.tabletInv.getItem(0);
        if (!tablet.isEmpty()) {
            output.putBoolean("has_tablet", true);
            TabletBindingComponent binding = tablet.get(ModDataComponents.TABLET_BINDING.get());
            if (binding != null) {
                output.putLong("tablet_net_id", binding.networkId());
                output.putString("tablet_dim", binding.dimensionId().toString());
            }
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        String raw = input.getStringOr("transceiver_id", "");
        if (!raw.isEmpty()) {
            Identifier id = Identifier.tryParse(raw);
            if (id != null && BuiltInRegistries.ITEM.containsKey(id)) {
                Item item = BuiltInRegistries.ITEM.getValue(id);
                this.transceiverInv.setItem(0, item != Items.AIR ? new ItemStack(item) : ItemStack.EMPTY);
            } else {
                this.transceiverInv.setItem(0, ItemStack.EMPTY);
            }
        } else {
            this.transceiverInv.setItem(0, ItemStack.EMPTY);
        }

        if (input.getBooleanOr("has_tablet", false)) {
            ItemStack tablet = new ItemStack(ModItems.NETWORK_TABLET.get());
            long boundNet = input.getLongOr("tablet_net_id", 0L);
            String dimRaw = input.getStringOr("tablet_dim", "");
            if (boundNet > 0L && !dimRaw.isEmpty()) {
                Identifier dimId = Identifier.tryParse(dimRaw);
                if (dimId != null) {
                    tablet.set(ModDataComponents.TABLET_BINDING.get(), new TabletBindingComponent(boundNet, dimId));
                }
            }
            this.tabletInv.setItem(0, tablet);
        } else {
            this.tabletInv.setItem(0, ItemStack.EMPTY);
        }
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        ItemStack transceiver = this.transceiverInv.getItem(0);
        if (!transceiver.isEmpty()) {
            Identifier id = BuiltInRegistries.ITEM.getKey(transceiver.getItem());
            components.set(ModDataComponents.AP_TRANSCEIVER.get(), new ApTransceiverComponent(Optional.of(id)));
        }
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter components) {
        super.applyImplicitComponents(components);
        ApTransceiverComponent comp = components.get(ModDataComponents.AP_TRANSCEIVER.get());
        if (comp != null && comp.transceiverItemId().isPresent()) {
            Identifier id = comp.transceiverItemId().get();
            if (BuiltInRegistries.ITEM.containsKey(id)) {
                Item item = BuiltInRegistries.ITEM.getValue(id);
                this.transceiverInv.setItem(0, item != Items.AIR ? new ItemStack(item) : ItemStack.EMPTY);
            }
        }
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.beyondstorage.access_point");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new AccessPointMenu(containerId, playerInventory, this);
    }
}

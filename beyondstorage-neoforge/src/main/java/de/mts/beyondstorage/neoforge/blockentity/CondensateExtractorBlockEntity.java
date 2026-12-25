package de.mts.beyondstorage.neoforge.blockentity;

import de.mts.beyondstorage.core.network.ExtractorNode;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.neoforge.component.ExtractorCoresComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareCategory;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.menu.CondensateExtractorMenu;
import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.ExtractorRecipeCatalog;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Passive BlockEntity for {@code condensate_extractor} with <strong>zero {@code BlockEntityTicker}</strong>.
 * Synchronizes its 4 {@code extractor_core_t3..t6} slots directly into the network's off-thread
 * {@link ExtractorNode} (runs continuously in unloaded chunks and persists via {@code SavedData}).
 */
public class CondensateExtractorBlockEntity extends BlockEntity implements MenuProvider {
    public static final int SLOT_COUNT = ExtractorNode.SLOT_COUNT;

    private long extractorNodeId;
    private ExtractorRenderState renderState = ExtractorRenderState.DEFAULT;
    private final Identifier[] targetFluids = new Identifier[SLOT_COUNT];
    private final SimpleContainer coreInventory = new SimpleContainer(SLOT_COUNT) {
        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public void setChanged() {
            super.setChanged();
            CondensateExtractorBlockEntity.this.setChanged();
            if (CondensateExtractorBlockEntity.this.level instanceof ServerLevel serverLevel) {
                CondensateExtractorBlockEntity.this.syncToRuntime(serverLevel);
            }
        }
    };

    public CondensateExtractorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CONDENSATE_EXTRACTOR.get(), pos, state);
        Arrays.fill(this.targetFluids, ExtractorRecipeCatalog.LIQUID_MONOSILICON);
    }

    public SimpleContainer getCoreInventory() {
        return this.coreInventory;
    }

    public long getExtractorNodeId() {
        return this.extractorNodeId;
    }

    public Identifier getTargetFluid(int slot) {
        return (slot >= 0 && slot < SLOT_COUNT) ? this.targetFluids[slot] : ExtractorRecipeCatalog.LIQUID_MONOSILICON;
    }

    public void cycleTargetFluid(int slot, ServerLevel level) {
        if (slot < 0 || slot >= SLOT_COUNT) {
            return;
        }
        this.targetFluids[slot] = ExtractorRecipeCatalog.cycleNext(this.targetFluids[slot]);
        setChanged();
        syncToRuntime(level);
    }

    public static boolean isValidCoreItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!"beyondstorage".equals(id.getNamespace())) {
            return false;
        }
        String path = id.getPath();
        return path.equals("extractor_core_t3")
                || path.equals("extractor_core_t4")
                || path.equals("extractor_core_t5")
                || path.equals("extractor_core_t6");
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
        HardwareLookup lookup = HardwareLookup.fromRegistry(serverLevel.registryAccess());
        ScalingSnapshot scaling = ScalingSnapshot.fromServerConfig();
        de.mts.beyondstorage.neoforge.runtime.ResourceVariantRegistry variants = runtime.getVariantRegistry();
        NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);

        Object[] out = new Object[2]; // [Long nodeId, ExtractorRenderState nextState]
        runtime.withExclusiveBarrier(topo -> {
            ExtractorNode node = topo.getOrCreateExtractor(gPos, this.extractorNodeId);
            for (int slot = 0; slot < SLOT_COUNT; slot++) {
                ItemStack stack = this.coreInventory.getItem(slot);
                if (stack.isEmpty() || !isValidCoreItem(stack)) {
                    node.clearSlot(slot);
                    continue;
                }
                Identifier coreId = BuiltInRegistries.ITEM.getKey(stack.getItem());
                Optional<HardwareDefinition> defOpt = lookup.findByItem(coreId);
                if (defOpt.isEmpty()) {
                    node.clearSlot(slot);
                    continue;
                }
                HardwareDefinition def = defOpt.get();
                if (def.parsedCategory().orElse(null) != HardwareCategory.EXTRACTOR_CORE) {
                    node.clearSlot(slot);
                    continue;
                }
                int mbPerSec = Math.max(1, def.stats().extractorMbPerSec());
                ExtractorRecipeCatalog.ExtractorRecipe recipe = ExtractorRecipeCatalog.byFluidId(this.targetFluids[slot]);
                int baseFe = scaling.scaleFePerTick(def.stats().fePerTick());
                int fePerTick = recipe.computeFePerTick(baseFe);

                long outKey = variants.internPlainFluid(recipe.outputFluidId());
                long[] inKeys = {ResourceKey.EMPTY, ResourceKey.EMPTY, ResourceKey.EMPTY};
                long[] inAmts = {0L, 0L, 0L};
                List<ExtractorRecipeCatalog.InputIngredient> inputs = recipe.inputs();
                for (int i = 0; i < Math.min(3, inputs.size()); i++) {
                    ExtractorRecipeCatalog.InputIngredient ing = inputs.get(i);
                    inKeys[i] = (ing.resourceKind() == de.mts.beyondstorage.core.resource.ResourceKind.FLUID)
                            ? variants.internPlainFluid(ing.id())
                            : variants.internPlainItem(ing.id());
                    inAmts[i] = ing.amountPerUnit();
                }

                node.configureCadencedSlot(
                        slot,
                        outKey,
                        mbPerSec,
                        ExtractorRecipeCatalog.UNIT_OUTPUT_MB,
                        inKeys[0], inAmts[0],
                        inKeys[1], inAmts[1],
                        inKeys[2], inAmts[2],
                        fePerTick
                );
            }
            de.mts.beyondstorage.neoforge.runtime.ManagedNetwork net = topo.getNetworkAt(gPos);
            boolean online = false;
            if (net != null) {
                topo.recomputeLinkPortsAndNotify(net);
                online = net.getState().getPowerGrid().isPowered() && !net.getState().hasPortDeficit();
            }
            out[0] = node.getNodeId();
            out[1] = buildRenderState(node, online);
            return node.getNodeId();
        });

        Long resolvedNodeId = (Long) out[0];
        if (resolvedNodeId != null && resolvedNodeId > 0L && this.extractorNodeId != resolvedNodeId) {
            this.extractorNodeId = resolvedNodeId;
            setChanged();
        }
        if (out[1] instanceof ExtractorRenderState next) {
            setRenderStateFromRuntime(next);
        }
    }

    public ExtractorRenderState buildRenderState(@Nullable ExtractorNode node, boolean networkOnline) {
        List<ExtractorRenderState.PillarVisual> pillars = new ArrayList<>(SLOT_COUNT);
        for (int i = 0; i < SLOT_COUNT; i++) {
            ItemStack stack = this.coreInventory.getItem(i);
            if (stack.isEmpty() || !isValidCoreItem(stack)) {
                pillars.add(ExtractorRenderState.EMPTY_PILLAR);
                continue;
            }
            Identifier coreId = BuiltInRegistries.ITEM.getKey(stack.getItem());
            int tierArgb = ExtractorRenderState.tierColorForCoreId(coreId);
            int fluidArgb = ExtractorRenderState.fluidColorForId(this.targetFluids[i]);
            boolean slotActive = false;
            if (networkOnline && node != null && node.isSlotInstalled(i)) {
                byte st = node.getSlotStatus(i);
                slotActive = (st == de.mts.beyondstorage.core.network.ExtractorSlotStatus.OK
                        || st == de.mts.beyondstorage.core.network.ExtractorSlotStatus.BANDWIDTH_SCALED);
            }
            pillars.add(new ExtractorRenderState.PillarVisual(true, tierArgb, fluidArgb, slotActive));
        }
        return new ExtractorRenderState(pillars);
    }

    public void setRenderStateFromRuntime(ExtractorRenderState next) {
        if (!this.renderState.equals(next)) {
            this.renderState = next;
            setChanged();
            if (this.level != null && !this.level.isClientSide()) {
                BlockState state = getBlockState();
                this.level.sendBlockUpdated(this.worldPosition, state, state, net.minecraft.world.level.block.Block.UPDATE_ALL);
            }
        }
    }

    @Override
    public net.neoforged.neoforge.model.data.ModelData getModelData() {
        return net.neoforged.neoforge.model.data.ModelData.of(ExtractorRenderState.PROPERTY, this.renderState);
    }

    @Override
    public net.minecraft.nbt.CompoundTag getUpdateTag(net.minecraft.core.HolderLookup.Provider registries) {
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        for (int i = 0; i < SLOT_COUNT; i++) {
            ExtractorRenderState.PillarVisual p = this.renderState.pillar(i);
            tag.putBoolean("p_inst_" + i, p.installed());
            tag.putInt("p_tier_" + i, p.tierAccentArgb());
            tag.putInt("p_fluid_" + i, p.fluidArgb());
            tag.putBoolean("p_act_" + i, p.active());
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(ValueInput input) {
        List<ExtractorRenderState.PillarVisual> pillars = new ArrayList<>(SLOT_COUNT);
        for (int i = 0; i < SLOT_COUNT; i++) {
            boolean inst = input.getBooleanOr("p_inst_" + i, false);
            int tier = input.getIntOr("p_tier_" + i, 0xFF1A1E26);
            int fluid = input.getIntOr("p_fluid_" + i, ExtractorRenderState.FLUID_COLOR_MONOSILICON);
            boolean act = input.getBooleanOr("p_act_" + i, false);
            pillars.add(new ExtractorRenderState.PillarVisual(inst, tier, fluid, act));
        }
        this.renderState = new ExtractorRenderState(pillars);
        requestModelDataUpdate();
        if (this.level != null) {
            BlockState st = getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, st, st, net.minecraft.world.level.block.Block.UPDATE_IMMEDIATE);
        }
    }

    @Override
    public net.minecraft.network.protocol.@Nullable Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putLong("extractor_node_id", this.extractorNodeId);
        for (int i = 0; i < SLOT_COUNT; i++) {
            ItemStack stack = this.coreInventory.getItem(i);
            if (!stack.isEmpty()) {
                output.putString("core_" + i, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            }
            output.putString("fluid_" + i, this.targetFluids[i].toString());
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.extractorNodeId = input.getLongOr("extractor_node_id", 0L);
        for (int i = 0; i < SLOT_COUNT; i++) {
            String coreRaw = input.getStringOr("core_" + i, "");
            if (!coreRaw.isEmpty()) {
                Identifier coreId = Identifier.tryParse(coreRaw);
                if (coreId != null && BuiltInRegistries.ITEM.containsKey(coreId)) {
                    Item item = BuiltInRegistries.ITEM.getValue(coreId);
                    this.coreInventory.setItem(i, item != Items.AIR ? new ItemStack(item) : ItemStack.EMPTY);
                } else {
                    this.coreInventory.setItem(i, ItemStack.EMPTY);
                }
            } else {
                this.coreInventory.setItem(i, ItemStack.EMPTY);
            }
            String fluidRaw = input.getStringOr("fluid_" + i, "");
            Identifier fluidId = fluidRaw.isEmpty() ? null : Identifier.tryParse(fluidRaw);
            this.targetFluids[i] = (fluidId != null)
                    ? ExtractorRecipeCatalog.byFluidId(fluidId).outputFluidId()
                    : ExtractorRecipeCatalog.LIQUID_MONOSILICON;
        }
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        List<ExtractorCoresComponent.ExtractorCoreSlotData> list = new ArrayList<>();
        for (int i = 0; i < SLOT_COUNT; i++) {
            ItemStack stack = this.coreInventory.getItem(i);
            if (!stack.isEmpty()) {
                Identifier coreId = BuiltInRegistries.ITEM.getKey(stack.getItem());
                list.add(new ExtractorCoresComponent.ExtractorCoreSlotData(i, coreId, this.targetFluids[i]));
            }
        }
        if (!list.isEmpty()) {
            components.set(ModDataComponents.EXTRACTOR_CORES.get(), new ExtractorCoresComponent(list));
        }
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter components) {
        super.applyImplicitComponents(components);
        ExtractorCoresComponent comp = components.get(ModDataComponents.EXTRACTOR_CORES.get());
        if (comp == null) {
            return;
        }
        for (int i = 0; i < SLOT_COUNT; i++) {
            this.coreInventory.setItem(i, ItemStack.EMPTY);
            this.targetFluids[i] = ExtractorRecipeCatalog.LIQUID_MONOSILICON;
        }
        for (ExtractorCoresComponent.ExtractorCoreSlotData slotData : comp.slots()) {
            int idx = slotData.slotIndex();
            if (BuiltInRegistries.ITEM.containsKey(slotData.coreItemId())) {
                Item item = BuiltInRegistries.ITEM.getValue(slotData.coreItemId());
                if (item != Items.AIR) {
                    this.coreInventory.setItem(idx, new ItemStack(item));
                }
            }
            this.targetFluids[idx] = ExtractorRecipeCatalog.byFluidId(slotData.targetFluidId()).outputFluidId();
        }
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.beyondstorage.condensate_extractor");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new CondensateExtractorMenu(containerId, playerInventory, this);
    }
}

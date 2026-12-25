package de.mts.beyondstorage.neoforge.blockentity;

import de.mts.beyondstorage.neoforge.block.WaferPressBlock;
import de.mts.beyondstorage.neoforge.component.FluidTankComponent;
import de.mts.beyondstorage.neoforge.component.PressMaskComponent;
import de.mts.beyondstorage.neoforge.config.BeyondStorageConfig;
import de.mts.beyondstorage.neoforge.menu.WaferPressMenu;
import de.mts.beyondstorage.neoforge.process.WaferPressLogic;
import de.mts.beyondstorage.neoforge.recipe.WaferPressingInput;
import de.mts.beyondstorage.neoforge.recipe.WaferPressingRecipe;
import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.registry.ModRecipeTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.energy.LimitingEnergyHandler;
import net.neoforged.neoforge.transfer.energy.SimpleEnergyHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.fluid.FluidStacksResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

/**
 * BlockEntity for {@code beyondstorage:wafer_press}: 4-slot lithography press with a reusable
 * catalyst mask slot (Slot 0, never consumed, never exposed to automation, preserved via
 * {@code beyondstorage:press_mask}), {@code 4,000 mB} fluid tank ({@code beyondstorage:fluid_tank}),
 * and {@code 100,000 FE} buffer ({@code 4,000 FE/t} max input).
 */
public class WaferPressBlockEntity extends BlockEntity implements MenuProvider {
    public static final int SLOT_MASK = WaferPressLogic.SLOT_MASK;
    public static final int SLOT_PRIMARY = WaferPressLogic.SLOT_PRIMARY;
    public static final int SLOT_SECONDARY = WaferPressLogic.SLOT_SECONDARY;
    public static final int SLOT_OUTPUT = WaferPressLogic.SLOT_OUTPUT;
    public static final int SLOT_COUNT = WaferPressLogic.SLOT_COUNT;

    private final SimpleContainer inventory = new SimpleContainer(SLOT_COUNT) {
        @Override
        public void setChanged() {
            super.setChanged();
            WaferPressBlockEntity.this.onInventoryChanged();
        }
    };

    private final FluidStacksResourceHandler fluidTank = new FluidStacksResourceHandler(1, WaferPressLogic.FLUID_CAPACITY_MB) {
        @Override
        protected void onContentsChanged(int index, FluidStack previous) {
            WaferPressBlockEntity.this.onTankChanged();
        }
    };

    private final SimpleEnergyHandler energyBuffer = new SimpleEnergyHandler(
            WaferPressLogic.ENERGY_CAPACITY_FE,
            WaferPressLogic.MAX_ENERGY_INSERT_PER_TICK,
            WaferPressLogic.ENERGY_CAPACITY_FE
    ) {
        @Override
        protected void onEnergyChanged(int previousAmount) {
            WaferPressBlockEntity.this.setChanged();
        }
    };

    private final EnergyHandler externalEnergyHandler = new LimitingEnergyHandler(
            this.energyBuffer,
            WaferPressLogic.MAX_ENERGY_INSERT_PER_TICK,
            0
    );

    private final ResourceHandler<ItemResource> itemWrapper = VanillaContainerWrapper.of(this.inventory);

    /**
     * External automation sees ONLY 3 slots: {@code 0 -> PRIMARY}, {@code 1 -> SECONDARY},
     * {@code 2 -> OUTPUT}. Catalyst mask Slot 0 is strictly unreachable.
     */
    private final ResourceHandler<ItemResource> automationItemHandler = new ResourceHandler<>() {
        @Override
        public int size() {
            return 3;
        }

        @Override
        public ItemResource getResource(int externalIndex) {
            int internal = WaferPressLogic.mapExternalIndexToInternalSlot(externalIndex);
            return internal >= 0 ? itemWrapper.getResource(internal) : ItemResource.EMPTY;
        }

        @Override
        public long getAmountAsLong(int externalIndex) {
            int internal = WaferPressLogic.mapExternalIndexToInternalSlot(externalIndex);
            return internal >= 0 ? itemWrapper.getAmountAsLong(internal) : 0L;
        }

        @Override
        public long getCapacityAsLong(int externalIndex, ItemResource resource) {
            int internal = WaferPressLogic.mapExternalIndexToInternalSlot(externalIndex);
            return internal >= 0 ? itemWrapper.getCapacityAsLong(internal, resource) : 0L;
        }

        @Override
        public boolean isValid(int externalIndex, ItemResource resource) {
            int internal = WaferPressLogic.mapExternalIndexToInternalSlot(externalIndex);
            return internal >= 0 && WaferPressLogic.canAutomationInsert(internal) && itemWrapper.isValid(internal, resource);
        }

        @Override
        public int insert(int externalIndex, ItemResource resource, int amount, TransactionContext tx) {
            int internal = WaferPressLogic.mapExternalIndexToInternalSlot(externalIndex);
            if (internal < 0 || !WaferPressLogic.canAutomationInsert(internal)) {
                return 0;
            }
            return itemWrapper.insert(internal, resource, amount, tx);
        }

        @Override
        public int extract(int externalIndex, ItemResource resource, int amount, TransactionContext tx) {
            int internal = WaferPressLogic.mapExternalIndexToInternalSlot(externalIndex);
            if (internal < 0 || !WaferPressLogic.canAutomationExtract(internal)) {
                return 0;
            }
            return itemWrapper.extract(internal, resource, amount, tx);
        }
    };

    private final RecipeManager.CachedCheck<WaferPressingInput, WaferPressingRecipe> recipeCheck =
            RecipeManager.createCheck(ModRecipeTypes.WAFER_PRESSING.get());

    private boolean recipeDirty = true;
    private @Nullable RecipeHolder<WaferPressingRecipe> cachedRecipe;
    private int progress;
    private int maxProgress;
    private int currentFePerTick;
    private byte status = WaferPressLogic.STATUS_IDLE;

    // Client-synced snapshot fields for BER rendering
    private boolean clientWorking;
    private int clientProgress;
    private int clientMaxProgress;
    private boolean clientHasWorkpiece;

    public WaferPressBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WAFER_PRESS.get(), pos, state);
    }

    public static boolean isValidMaskItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        return WaferPressLogic.isValidMaskId(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    public SimpleContainer getInventory() {
        return this.inventory;
    }

    public ResourceHandler<ItemResource> getAutomationItemHandler() {
        return this.automationItemHandler;
    }

    public ResourceHandler<FluidResource> getFluidHandler() {
        return this.fluidTank;
    }

    public EnergyHandler getEnergyHandler() {
        return this.externalEnergyHandler;
    }

    public int getStoredFe() {
        return this.energyBuffer.getAmountAsInt();
    }

    public int getFluidAmount() {
        return this.fluidTank.getAmountAsInt(0);
    }

    public @Nullable Identifier getFluidId() {
        FluidResource res = this.fluidTank.getResource(0);
        return res.isEmpty() ? null : BuiltInRegistries.FLUID.getKey(res.getFluid());
    }

    public FluidStack getFluidStack() {
        FluidResource res = this.fluidTank.getResource(0);
        int amt = this.fluidTank.getAmountAsInt(0);
        if (res.isEmpty() || amt <= 0) {
            return FluidStack.EMPTY;
        }
        return new FluidStack(res.getFluid(), amt);
    }

    public int getProgress() {
        return (this.level != null && this.level.isClientSide()) ? this.clientProgress : this.progress;
    }

    public int getMaxProgress() {
        return (this.level != null && this.level.isClientSide()) ? this.clientMaxProgress : this.maxProgress;
    }

    public int getCurrentFePerTick() {
        return this.currentFePerTick;
    }

    public byte getStatus() {
        return this.status;
    }

    public boolean isClientWorking() {
        return this.clientWorking;
    }

    public boolean hasWorkpiece() {
        if (this.level != null && this.level.isClientSide()) {
            return this.clientHasWorkpiece;
        }
        return !this.inventory.getItem(SLOT_PRIMARY).isEmpty();
    }

    public void serverTick(ServerLevel level, BlockState state) {
        WaferPressingInput input = new WaferPressingInput(
                this.inventory.getItem(SLOT_MASK),
                this.inventory.getItem(SLOT_PRIMARY),
                this.inventory.getItem(SLOT_SECONDARY),
                getFluidStack()
        );

        if (this.recipeDirty) {
            Optional<RecipeHolder<WaferPressingRecipe>> match = this.recipeCheck.getRecipeFor(input, level);
            RecipeHolder<WaferPressingRecipe> next = match.orElse(null);
            if (!sameRecipe(this.cachedRecipe, next)) {
                this.progress = 0;
            }
            this.cachedRecipe = next;
            this.recipeDirty = false;
        }

        if (this.cachedRecipe == null) {
            resetIdle(level, state);
            return;
        }

        WaferPressingRecipe recipe = this.cachedRecipe.value();
        if (!recipe.matches(input, level)) {
            this.cachedRecipe = null;
            this.recipeDirty = true;
            resetIdle(level, state);
            return;
        }

        this.maxProgress = recipe.ticks();
        int effectiveFe = WaferPressLogic.computeEffectiveFe(
                recipe.fe(),
                BeyondStorageConfig.FE_CONSUMPTION_MULTIPLIER.get()
        );
        this.currentFePerTick = WaferPressLogic.computeFePerTick(effectiveFe, this.maxProgress);

        ItemStack resultPreview = recipe.result().create();
        if (!canFitOutput(resultPreview)) {
            this.status = WaferPressLogic.STATUS_OUTPUT_FULL;
            setWorking(level, state, false);
            return;
        }

        int stored = this.energyBuffer.getAmountAsInt();
        if (stored < this.currentFePerTick) {
            this.status = WaferPressLogic.STATUS_NO_POWER;
            setWorking(level, state, false);
            return;
        }

        this.energyBuffer.set(stored - this.currentFePerTick);
        this.progress++;
        this.status = WaferPressLogic.STATUS_PRESSING;
        setWorking(level, state, true);

        if (this.progress >= this.maxProgress) {
            consumeInputsAndProduce(recipe, resultPreview);
            this.progress = 0;
            this.recipeDirty = true;
            setChanged();
            syncToClient();
        } else if (this.progress % 2 == 0) {
            syncToClient();
        }
    }

    private void consumeInputsAndProduce(WaferPressingRecipe recipe, ItemStack resultPreview) {
        ItemStack primary = this.inventory.getItem(SLOT_PRIMARY);
        primary.shrink(recipe.input().count());
        this.inventory.setItem(SLOT_PRIMARY, primary.isEmpty() ? ItemStack.EMPTY : primary);

        if (recipe.secondary().isPresent()) {
            ItemStack secondary = this.inventory.getItem(SLOT_SECONDARY);
            secondary.shrink(recipe.secondary().get().count());
            this.inventory.setItem(SLOT_SECONDARY, secondary.isEmpty() ? ItemStack.EMPTY : secondary);
        }

        if (recipe.fluid().isPresent()) {
            FluidResource resource = this.fluidTank.getResource(0);
            int amount = recipe.fluid().get().amount();
            try (Transaction tx = Transaction.openRoot()) {
                if (this.fluidTank.extract(resource, amount, tx) == amount) {
                    tx.commit();
                }
            }
        }

        // Catalyst mask in SLOT_MASK is NEVER consumed.
        ItemStack output = this.inventory.getItem(SLOT_OUTPUT);
        if (output.isEmpty()) {
            this.inventory.setItem(SLOT_OUTPUT, resultPreview.copy());
        } else {
            output.grow(resultPreview.getCount());
            this.inventory.setItem(SLOT_OUTPUT, output);
        }
    }

    private void resetIdle(ServerLevel level, BlockState state) {
        boolean changed = (this.progress != 0 || this.maxProgress != 0 || this.status != WaferPressLogic.STATUS_IDLE);
        this.progress = 0;
        this.maxProgress = 0;
        this.currentFePerTick = 0;
        this.status = WaferPressLogic.STATUS_IDLE;
        setWorking(level, state, false);
        if (changed) {
            setChanged();
            syncToClient();
        }
    }

    private boolean canFitOutput(ItemStack result) {
        ItemStack existing = this.inventory.getItem(SLOT_OUTPUT);
        if (existing.isEmpty()) {
            return result.getCount() <= result.getMaxStackSize();
        }
        return ItemStack.isSameItemSameComponents(existing, result)
                && existing.getCount() + result.getCount() <= existing.getMaxStackSize();
    }

    private void setWorking(ServerLevel level, BlockState state, boolean working) {
        if (state.getBlock() instanceof WaferPressBlock && state.getValue(WaferPressBlock.WORKING) != working) {
            level.setBlock(this.worldPosition, state.setValue(WaferPressBlock.WORKING, working), Block.UPDATE_CLIENTS);
            syncToClient();
        }
    }

    private static boolean sameRecipe(
            @Nullable RecipeHolder<WaferPressingRecipe> a,
            @Nullable RecipeHolder<WaferPressingRecipe> b
    ) {
        if (a == b) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        return a.id().equals(b.id());
    }

    private void onInventoryChanged() {
        this.recipeDirty = true;
        setChanged();
        syncToClient();
    }

    private void onTankChanged() {
        this.recipeDirty = true;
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
        this.fluidTank.serialize(output.child("fluid_tank"));
        this.energyBuffer.serialize(output.child("energy"));
        output.putInt("progress", this.progress);
        output.putInt("max_progress", this.maxProgress);
        output.putInt("fe_per_tick", this.currentFePerTick);
        output.putInt("status", this.status);
        for (int i = 0; i < SLOT_COUNT; i++) {
            ItemStack stack = this.inventory.getItem(i);
            if (!stack.isEmpty()) {
                output.putString("slot_id_" + i, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
                output.putInt("slot_cnt_" + i, stack.getCount());
            }
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        input.child("fluid_tank").ifPresent(this.fluidTank::deserialize);
        input.child("energy").ifPresent(this.energyBuffer::deserialize);
        this.progress = Math.max(0, input.getIntOr("progress", 0));
        this.maxProgress = Math.max(0, input.getIntOr("max_progress", 0));
        this.currentFePerTick = Math.max(0, input.getIntOr("fe_per_tick", 0));
        this.status = (byte) Math.clamp(input.getIntOr("status", 0), 0, 3);
        for (int i = 0; i < SLOT_COUNT; i++) {
            String rawId = input.getStringOr("slot_id_" + i, "");
            int cnt = input.getIntOr("slot_cnt_" + i, 0);
            if (!rawId.isEmpty() && cnt > 0) {
                Identifier id = Identifier.tryParse(rawId);
                if (id != null && BuiltInRegistries.ITEM.containsKey(id)) {
                    Item item = BuiltInRegistries.ITEM.getValue(id);
                    if (item != Items.AIR) {
                        this.inventory.setItem(i, new ItemStack(item, Math.min(cnt, item.getDefaultMaxStackSize())));
                        continue;
                    }
                }
            }
            this.inventory.setItem(i, ItemStack.EMPTY);
        }
        this.recipeDirty = true;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        Identifier fluidId = getFluidId();
        if (fluidId != null && getFluidAmount() > 0) {
            tag.putString("fluid_id", fluidId.toString());
            tag.putInt("fluid_amount", getFluidAmount());
        }
        tag.putBoolean("working", this.status == WaferPressLogic.STATUS_PRESSING);
        tag.putInt("progress", this.progress);
        tag.putInt("max_progress", this.maxProgress);
        tag.putBoolean("has_workpiece", !this.inventory.getItem(SLOT_PRIMARY).isEmpty());
        return tag;
    }

    @Override
    public void handleUpdateTag(ValueInput input) {
        String rawId = input.getStringOr("fluid_id", "");
        int amt = Math.clamp(input.getIntOr("fluid_amount", 0), 0, WaferPressLogic.FLUID_CAPACITY_MB);
        if (!rawId.isEmpty() && amt > 0) {
            Identifier id = Identifier.tryParse(rawId);
            Fluid fluid = (id != null && BuiltInRegistries.FLUID.containsKey(id))
                    ? BuiltInRegistries.FLUID.getValue(id)
                    : Fluids.EMPTY;
            this.fluidTank.set(0, fluid == Fluids.EMPTY ? FluidResource.EMPTY : FluidResource.of(fluid), fluid == Fluids.EMPTY ? 0 : amt);
        } else {
            this.fluidTank.set(0, FluidResource.EMPTY, 0);
        }
        this.clientWorking = input.getBooleanOr("working", false);
        this.clientProgress = input.getIntOr("progress", 0);
        this.clientMaxProgress = input.getIntOr("max_progress", 0);
        this.clientHasWorkpiece = input.getBooleanOr("has_workpiece", false);
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        ItemStack mask = this.inventory.getItem(SLOT_MASK);
        if (!mask.isEmpty() && isValidMaskItem(mask)) {
            components.set(
                    ModDataComponents.PRESS_MASK.get(),
                    new PressMaskComponent(java.util.Optional.of(BuiltInRegistries.ITEM.getKey(mask.getItem())))
            );
        }
        Identifier fluidId = getFluidId();
        int amt = getFluidAmount();
        if (fluidId != null && amt > 0) {
            components.set(ModDataComponents.FLUID_TANK.get(), new FluidTankComponent(java.util.Optional.of(fluidId), amt));
        }
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter components) {
        super.applyImplicitComponents(components);
        PressMaskComponent maskComp = components.get(ModDataComponents.PRESS_MASK.get());
        if (maskComp != null && maskComp.maskItemId().isPresent()) {
            Identifier maskId = maskComp.maskItemId().get();
            if (WaferPressLogic.isValidMaskId(maskId) && BuiltInRegistries.ITEM.containsKey(maskId)) {
                Item maskItem = BuiltInRegistries.ITEM.getValue(maskId);
                if (maskItem != Items.AIR) {
                    this.inventory.setItem(SLOT_MASK, new ItemStack(maskItem, 1));
                }
            }
        }
        FluidTankComponent tank = components.get(ModDataComponents.FLUID_TANK.get());
        if (tank != null && tank.fluidId().isPresent() && tank.amountMb() > 0) {
            Identifier fid = tank.fluidId().get();
            if (BuiltInRegistries.FLUID.containsKey(fid)) {
                Fluid fluid = BuiltInRegistries.FLUID.getValue(fid);
                if (fluid != Fluids.EMPTY) {
                    this.fluidTank.set(0, FluidResource.of(fluid), Math.clamp(tank.amountMb(), 0, WaferPressLogic.FLUID_CAPACITY_MB));
                }
            }
        }
        this.recipeDirty = true;
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level instanceof ServerLevel serverLevel) {
            // Strictly drop ONLY primary, secondary, and output slots; SLOT_MASK is preserved via PRESS_MASK component.
            for (int i = 0; i < SLOT_COUNT; i++) {
                if (!WaferPressLogic.shouldDropOnBreak(i)) {
                    continue;
                }
                ItemStack stack = this.inventory.getItem(i);
                if (!stack.isEmpty()) {
                    Containers.dropItemStack(serverLevel, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, stack.copy());
                    this.inventory.setItem(i, ItemStack.EMPTY);
                }
            }
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.beyondstorage.wafer_press");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new WaferPressMenu(containerId, playerInventory, this);
    }
}

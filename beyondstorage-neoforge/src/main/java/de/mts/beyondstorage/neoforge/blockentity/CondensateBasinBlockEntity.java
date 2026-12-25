package de.mts.beyondstorage.neoforge.blockentity;

import de.mts.beyondstorage.neoforge.block.StalactiteVariant;
import de.mts.beyondstorage.neoforge.component.FluidTankComponent;
import de.mts.beyondstorage.neoforge.process.DripArrayLogic;
import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.registry.ModFluids;
import de.mts.beyondstorage.neoforge.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.fluid.FluidStacksResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/**
 * BlockEntity for {@code beyondstorage:condensate_basin}: holds a {@code 4,000 mB} fluid tank
 * and passively crystallizes {@code 1,000 mB} {@code liquid_monosilicon} into {@code 1x monosilicon_boule}
 * after {@code 100} ticks at {@code 0 FE}.
 */
public class CondensateBasinBlockEntity extends BlockEntity {
    private int crystallizationTicks;

    private final FluidStacksResourceHandler fluidTank = new FluidStacksResourceHandler(1, DripArrayLogic.BASIN_CAPACITY_MB) {
        @Override
        protected void onContentsChanged(int index, FluidStack previous) {
            CondensateBasinBlockEntity.this.onTankChanged();
        }
    };

    private final ItemStacksResourceHandler bouleInventory = new ItemStacksResourceHandler(1) {
        @Override
        public int getCapacity(int index, ItemResource resource) {
            return 1;
        }

        @Override
        protected void onContentsChanged(int index, ItemStack previous) {
            CondensateBasinBlockEntity.this.setChanged();
            CondensateBasinBlockEntity.this.syncToClient();
        }
    };

    private final ResourceHandler<ItemResource> extractOnlyItemHandler = new ResourceHandler<>() {
        @Override
        public int size() {
            return 1;
        }

        @Override
        public ItemResource getResource(int index) {
            return bouleInventory.getResource(index);
        }

        @Override
        public long getAmountAsLong(int index) {
            return bouleInventory.getAmountAsLong(index);
        }

        @Override
        public long getCapacityAsLong(int index, ItemResource resource) {
            return 1L;
        }

        @Override
        public boolean isValid(int index, ItemResource resource) {
            return false;
        }

        @Override
        public int insert(int index, ItemResource resource, int amount, TransactionContext tx) {
            return 0;
        }

        @Override
        public int extract(int index, ItemResource resource, int amount, TransactionContext tx) {
            return bouleInventory.extract(index, resource, amount, tx);
        }
    };

    public CondensateBasinBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CONDENSATE_BASIN.get(), pos, state);
    }

    public ResourceHandler<FluidResource> getFluidHandler() {
        return this.fluidTank;
    }

    public ResourceHandler<ItemResource> getExtractOnlyItemHandler() {
        return this.extractOnlyItemHandler;
    }

    public int getFluidAmount() {
        return this.fluidTank.getAmountAsInt(0);
    }

    public @Nullable Identifier getFluidId() {
        FluidResource res = this.fluidTank.getResource(0);
        if (res.isEmpty()) {
            return null;
        }
        return BuiltInRegistries.FLUID.getKey(res.getFluid());
    }

    public boolean hasBoule() {
        return !this.bouleInventory.getResource(0).isEmpty() && this.bouleInventory.getAmountAsInt(0) > 0;
    }

    public void setHasBoule(boolean present) {
        if (present) {
            this.bouleInventory.set(0, ItemResource.of(ModItems.MONOSILICON_BOULE.get()), 1);
        } else {
            this.bouleInventory.set(0, ItemResource.EMPTY, 0);
        }
    }

    public int acceptDrip(StalactiteVariant variant, int amountMb) {
        Fluid fluid = (variant == StalactiteVariant.PHOTONIC)
                ? ModFluids.DOPED_PHOTONIC_FLUID_SOURCE.get()
                : ModFluids.LIQUID_MONOSILICON_SOURCE.get();
        FluidResource resource = FluidResource.of(fluid);
        try (Transaction tx = Transaction.openRoot()) {
            int inserted = this.fluidTank.insert(resource, amountMb, tx);
            if (inserted > 0) {
                tx.commit();
            }
            return inserted;
        }
    }

    public void serverTick(ServerLevel level) {
        Identifier fluidId = getFluidId();
        int amt = getFluidAmount();
        DripArrayLogic.CrystallizationStepResult result =
                DripArrayLogic.tickCrystallization(fluidId, amt, hasBoule(), this.crystallizationTicks);
        if (result.completedNow()) {
            FluidResource resource = this.fluidTank.getResource(0);
            try (Transaction tx = Transaction.openRoot()) {
                int extracted = this.fluidTank.extract(resource, DripArrayLogic.BOULE_FLUID_COST_MB, tx);
                if (extracted == DripArrayLogic.BOULE_FLUID_COST_MB) {
                    tx.commit();
                    this.crystallizationTicks = 0;
                    setHasBoule(true);
                    setChanged();
                    syncToClient();
                } else {
                    this.crystallizationTicks = 0;
                }
            }
        } else if (result.newTimer() != this.crystallizationTicks) {
            this.crystallizationTicks = result.newTimer();
            setChanged();
        }
    }

    public void harvestBouleToPlayer(Player player) {
        if (!hasBoule()) {
            return;
        }
        setHasBoule(false);
        ItemStack boule = new ItemStack(ModItems.MONOSILICON_BOULE.get(), 1);
        player.getInventory().placeItemBackInInventory(boule);
        if (this.level != null) {
            this.level.playSound(null, this.worldPosition, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.5f, 1.1f);
        }
        setChanged();
        syncToClient();
    }

    private void onTankChanged() {
        Identifier fluidId = getFluidId();
        if (!DripArrayLogic.LIQUID_MONOSILICON_ID.equals(fluidId)
                || getFluidAmount() < DripArrayLogic.BOULE_FLUID_COST_MB) {
            this.crystallizationTicks = 0;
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
        this.fluidTank.serialize(output.child("fluid_tank"));
        output.putBoolean("has_boule", hasBoule());
        output.putInt("crystallization_ticks", this.crystallizationTicks);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        input.child("fluid_tank").ifPresent(this.fluidTank::deserialize);
        boolean boule = input.getBooleanOr("has_boule", false);
        this.bouleInventory.set(0, boule ? ItemResource.of(ModItems.MONOSILICON_BOULE.get()) : ItemResource.EMPTY, boule ? 1 : 0);
        this.crystallizationTicks = input.getIntOr("crystallization_ticks", 0);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        Identifier fluidId = getFluidId();
        if (fluidId != null && getFluidAmount() > 0) {
            tag.putString("fluid_id", fluidId.toString());
            tag.putInt("fluid_amount", getFluidAmount());
        }
        tag.putBoolean("has_boule", hasBoule());
        return tag;
    }

    @Override
    public void handleUpdateTag(ValueInput input) {
        String idRaw = input.getStringOr("fluid_id", "");
        int amt = Math.clamp(input.getIntOr("fluid_amount", 0), 0, DripArrayLogic.BASIN_CAPACITY_MB);
        if (!idRaw.isEmpty() && amt > 0) {
            Identifier id = Identifier.tryParse(idRaw);
            Fluid fluid = (id != null && BuiltInRegistries.FLUID.containsKey(id))
                    ? BuiltInRegistries.FLUID.getValue(id)
                    : Fluids.EMPTY;
            this.fluidTank.set(0, fluid == Fluids.EMPTY ? FluidResource.EMPTY : FluidResource.of(fluid), fluid == Fluids.EMPTY ? 0 : amt);
        } else {
            this.fluidTank.set(0, FluidResource.EMPTY, 0);
        }
        boolean boule = input.getBooleanOr("has_boule", false);
        this.bouleInventory.set(0, boule ? ItemResource.of(ModItems.MONOSILICON_BOULE.get()) : ItemResource.EMPTY, boule ? 1 : 0);
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        Identifier fluidId = getFluidId();
        int amt = getFluidAmount();
        if (fluidId != null && amt > 0) {
            components.set(ModDataComponents.FLUID_TANK.get(), new FluidTankComponent(java.util.Optional.of(fluidId), amt));
        }
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter components) {
        super.applyImplicitComponents(components);
        FluidTankComponent tank = components.get(ModDataComponents.FLUID_TANK.get());
        if (tank != null && tank.fluidId().isPresent() && tank.amountMb() > 0) {
            Identifier fid = tank.fluidId().get();
            if (BuiltInRegistries.FLUID.containsKey(fid)) {
                Fluid fluid = BuiltInRegistries.FLUID.getValue(fid);
                if (fluid != Fluids.EMPTY) {
                    int amt = Math.clamp(tank.amountMb(), 0, DripArrayLogic.BASIN_CAPACITY_MB);
                    this.fluidTank.set(0, FluidResource.of(fluid), amt);
                }
            }
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level instanceof ServerLevel serverLevel && hasBoule()) {
            setHasBoule(false);
            Containers.dropItemStack(
                    serverLevel,
                    pos.getX() + 0.5,
                    pos.getY() + 0.5,
                    pos.getZ() + 0.5,
                    new ItemStack(ModItems.MONOSILICON_BOULE.get(), 1)
            );
        }
        super.preRemoveSideEffects(pos, state);
    }
}

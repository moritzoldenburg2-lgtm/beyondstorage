package de.mts.beyondstorage.neoforge.command;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.mts.beyondstorage.core.crafting.JobStatus;
import de.mts.beyondstorage.core.rack.CoolingMode;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.component.BladeHardwareComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.crafting.PlanRequestSnapshot;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.HardwareProfileValidator;
import de.mts.beyondstorage.neoforge.hardware.HardwareValidationResult;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.registry.ModItems;
import de.mts.beyondstorage.neoforge.registry.ModTags;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.ManagedNetwork;
import de.mts.beyondstorage.neoforge.runtime.NetworkTelemetrySnapshot;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import de.mts.beyondstorage.neoforge.runtime.RackTelemetrySnapshot;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * Gamemaster debug and QA CLI ({@code /beyondstorage ...}) for testing valid server assemblies,
 * inspecting network/rack telemetry, injecting FE, injecting items/fluids into network storage,
 * and testing Phase 3.0A autocrafting plans and jobs.
 */
public final class BeyondStorageCommands {
    private static final double INSPECT_RANGE = 6.0;

    private BeyondStorageCommands() {
    }

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal(BeyondStorageMod.MOD_ID)
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("give_demo_server")
                                .then(Commands.argument("preset", StringArgumentType.word())
                                        .suggests((ctx, builder) -> {
                                            for (String p : List.of("storage", "cluster", "compute", "gpu", "sxm", "blade")) {
                                                builder.suggest(p);
                                            }
                                            return builder.buildFuture();
                                        })
                                        .executes(BeyondStorageCommands::giveDemoServer)))
                        .then(Commands.literal("inspect")
                                .executes(BeyondStorageCommands::inspect))
                        .then(Commands.literal("inject_fe")
                                .then(Commands.argument("amount", LongArgumentType.longArg(1L))
                                        .executes(BeyondStorageCommands::injectFe)))
                        .then(Commands.literal("set_fe_rate")
                                .then(Commands.argument("fePerTick", LongArgumentType.longArg(0L))
                                        .executes(BeyondStorageCommands::setFeRate)))
                        .then(Commands.literal("inject_coolant")
                                .then(Commands.argument("amountMb", LongArgumentType.longArg(1L))
                                        .executes(BeyondStorageCommands::injectCoolant)))
                        .then(Commands.literal("inject_item")
                                .then(Commands.argument("itemId", IdentifierArgument.id())
                                        .then(Commands.argument("count", LongArgumentType.longArg(1L))
                                                .executes(BeyondStorageCommands::injectItem))))
                        .then(Commands.literal("inject_fluid")
                                .then(Commands.argument("fluidId", IdentifierArgument.id())
                                        .then(Commands.argument("amountMb", LongArgumentType.longArg(1L))
                                                .executes(BeyondStorageCommands::injectFluid))))
                        .then(Commands.literal("craft")
                                .then(Commands.literal("plan")
                                        .then(Commands.argument("itemId", IdentifierArgument.id())
                                                .then(Commands.argument("amount", LongArgumentType.longArg(1L))
                                                        .executes(BeyondStorageCommands::craftPlan))))
                                .then(Commands.literal("start")
                                        .then(Commands.argument("itemId", IdentifierArgument.id())
                                                .then(Commands.argument("amount", LongArgumentType.longArg(1L))
                                                        .executes(ctx -> craftStart(ctx, false))
                                                        .then(Commands.literal("pin")
                                                                .executes(ctx -> craftStart(ctx, true))))))
                                .then(Commands.literal("jobs")
                                        .executes(BeyondStorageCommands::craftJobs))
                                .then(Commands.literal("cancel")
                                        .then(Commands.argument("jobId", LongArgumentType.longArg(1L))
                                                .executes(BeyondStorageCommands::craftCancel))))
        );
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, path);
    }

    private static int giveDemoServer(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        String preset = StringArgumentType.getString(ctx, "preset").toLowerCase();
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            ctx.getSource().sendFailure(Component.literal("Beyond Storage runtime is not active."));
            return 0;
        }

        Item serverItem;
        ServerHardwareComponent hw;
        switch (preset) {
            case "storage" -> {
                long itemPartId = runtime.allocatePartitionId();
                long fluidPartId = runtime.allocatePartitionId();
                runtime.runExclusiveBarrier(topo -> {
                    topo.registerPartition(new StoragePartition(itemPartId, ResourceKind.ITEM, 65_536L, 1, 2));
                    topo.registerPartition(new StoragePartition(fluidPartId, ResourceKind.FLUID, 256_000L, 1, 2));
                });
                serverItem = ModItems.SERVER_1U.get();
                hw = new ServerHardwareComponent(
                        id("chassis_1u"),
                        id("board_e1_entry"),
                        List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_5160"))),
                        List.of(id("ram_ddr1"), id("ram_ddr1")),
                        List.of(),
                        List.of(),
                        List.of(
                                new ServerHardwareComponent.DriveRef(id("hdd_item_t1"), itemPartId, 0),
                                new ServerHardwareComponent.DriveRef(id("hdd_fluid_t2"), fluidPartId, 1)
                        ),
                        java.util.Optional.empty(),
                        List.of(id("front_bay_lff")),
                        0
                );
            }
            case "cluster" -> {
                long[] itemPartIds = new long[4];
                long[] fluidPartIds = new long[2];
                for (int i = 0; i < itemPartIds.length; i++) {
                    itemPartIds[i] = runtime.allocatePartitionId();
                }
                for (int i = 0; i < fluidPartIds.length; i++) {
                    fluidPartIds[i] = runtime.allocatePartitionId();
                }
                runtime.runExclusiveBarrier(topo -> {
                    for (long pid : itemPartIds) {
                        topo.registerPartition(new StoragePartition(pid, ResourceKind.ITEM, 16_777_216L, 3, 6));
                    }
                    for (long pid : fluidPartIds) {
                        topo.registerPartition(new StoragePartition(pid, ResourceKind.FLUID, 16_384_000L, 3, 6));
                    }
                });
                serverItem = ModItems.SERVER_4U.get();
                hw = new ServerHardwareComponent(
                        id("chassis_4u_storage_cluster"),
                        id("board_storage_backplane"),
                        List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_mbc_epyk_7543"))),
                        Collections.nCopies(4, id("ram_ddr4")),
                        List.of(),
                        List.of(id("card_hba_sas_32"), id("card_hba_sas_32")),
                        List.of(
                                new ServerHardwareComponent.DriveRef(id("hdd_item_t6"), itemPartIds[0], 0),
                                new ServerHardwareComponent.DriveRef(id("hdd_item_t6"), itemPartIds[1], 1),
                                new ServerHardwareComponent.DriveRef(id("hdd_item_t6"), itemPartIds[2], 2),
                                new ServerHardwareComponent.DriveRef(id("hdd_item_t6"), itemPartIds[3], 3),
                                new ServerHardwareComponent.DriveRef(id("hdd_fluid_t6"), fluidPartIds[0], 4),
                                new ServerHardwareComponent.DriveRef(id("hdd_fluid_t6"), fluidPartIds[1], 5)
                        ),
                        java.util.Optional.empty(),
                        Collections.nCopies(4, id("front_fan")),
                        0
                );
            }
            case "compute" -> {
                serverItem = ModItems.SERVER_2U.get();
                hw = new ServerHardwareComponent(
                        id("chassis_2u"),
                        id("board_e3_dual"),
                        List.of(
                                ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_e5_2643_v3")),
                                ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_e5_2680"))
                        ),
                        Collections.nCopies(4, id("ram_ddr3")),
                        List.of(),
                        List.of(),
                        List.of()
                );
            }
            case "gpu" -> {
                serverItem = ModItems.SERVER_3U.get();
                hw = new ServerHardwareComponent(
                        id("chassis_3u"),
                        id("board_m4_ent"),
                        List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_mbc_epyk_7543"))),
                        Collections.nCopies(4, id("ram_ddr4")),
                        List.of(id("gpu_vidia_a100"), id("gpu_mbc_mi210")),
                        List.of(id("card_research_coproc")),
                        List.of()
                );
            }
            case "sxm" -> {
                serverItem = ModItems.SERVER_4U.get();
                hw = new ServerHardwareComponent(
                        id("chassis_4u_sxm"),
                        id("board_sxm5_octa"),
                        List.of(
                                ServerHardwareComponent.InstalledBlade.cpu(id("cpu_mbc_epyk_9654")),
                                ServerHardwareComponent.InstalledBlade.cpu(id("cpu_mbc_epyk_9654"))
                        ),
                        Collections.nCopies(8, id("ram_ddr5")),
                        Collections.nCopies(4, id("gpu_vidia_b200_sxm")),
                        List.of(),
                        List.of()
                );
            }
            case "blade" -> {
                BladeHardwareComponent blade = new BladeHardwareComponent(
                        List.of(id("cpu_mbc_epyk_9754"), id("cpu_mbc_epyk_9754")),
                        Collections.nCopies(4, id("ram_ddr5"))
                );
                serverItem = ModItems.SERVER_4U.get();
                hw = new ServerHardwareComponent(
                        id("chassis_4u_blade"),
                        id("board_blade_backplane"),
                        List.of(
                                ServerHardwareComponent.InstalledBlade.blade(id("blade_node_m5"), blade),
                                ServerHardwareComponent.InstalledBlade.blade(id("blade_node_m5"), blade)
                        ),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of()
                );
            }
            default -> {
                ctx.getSource().sendFailure(Component.literal(
                        "Unknown preset '" + preset + "'. Allowed: storage, cluster, compute, gpu, sxm, blade"));
                return 0;
            }
        }

        HardwareLookup lookup = HardwareLookup.fromRegistry(ctx.getSource().registryAccess());
        HardwareValidationResult validation = HardwareProfileValidator.validate(hw, lookup, ScalingSnapshot.fromServerConfig());
        if (!validation.valid()) {
            ctx.getSource().sendFailure(Component.literal(
                    "Demo server '" + preset + "' is invalid: " + validation.issues()));
            return 0;
        }

        ItemStack stack = new ItemStack(serverItem);
        stack.set(ModDataComponents.SERVER_HARDWARE.get(), hw);
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
        ctx.getSource().sendSuccess(() -> Component.literal(
                "§aGranted demo server: §f" + preset + " (" + validation.profile().orElseThrow().heightU() + "U)"), true);
        return 1;
    }

    private static int inspect(CommandContext<CommandSourceStack> ctx) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            ctx.getSource().sendFailure(Component.literal("Beyond Storage runtime is not active."));
            return 0;
        }

        NodePos lookedNode = findLookedAtNetworkNode(ctx.getSource());
        if (lookedNode != null) {
            NetworkTelemetrySnapshot net = runtime.snapshotNetworkAt(lookedNode);
            if (net == null) {
                ctx.getSource().sendFailure(Component.literal("Target node does not belong to an active network."));
                return 0;
            }
            printNetworkSummary(ctx.getSource(), net);
            return 1;
        }

        List<NetworkTelemetrySnapshot> all = runtime.snapshotAllNetworks();
        if (all.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal("§7No active Beyond Storage networks."), false);
            return 1;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("§b[BeyondStorage] Active networks: §f" + all.size()), false);
        for (NetworkTelemetrySnapshot net : all) {
            printNetworkSummary(ctx.getSource(), net);
        }
        return all.size();
    }

    private static int injectFe(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            ctx.getSource().sendFailure(Component.literal("Beyond Storage runtime is not active."));
            return 0;
        }
        NodePos nodePos = requireLookedAtNetworkNode(ctx.getSource());
        long amount = LongArgumentType.getLong(ctx, "amount");
        long[] upsStats = new long[3];
        Long netId = runtime.withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(nodePos);
            if (net == null) {
                return null;
            }
            upsStats[0] = net.injectFeAndChargeUps(amount);
            upsStats[1] = net.getState().getPowerGrid().getStoredFe();
            upsStats[2] = net.getState().getTotalUpsCapacityFe();
            return net.getNetworkId();
        });
        if (netId == null) {
            ctx.getSource().sendFailure(Component.literal("Target node has no active network."));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(
                "§aInjected: §b" + amount + " FE §ainto Net #" + netId
                        + " §7(UPS: §b" + upsStats[1] + "/" + upsStats[2] + " FE§7, +" + upsStats[0] + " FE)"
        ), true);
        return 1;
    }

    private static int setFeRate(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            ctx.getSource().sendFailure(Component.literal("Beyond Storage runtime is not active."));
            return 0;
        }
        NodePos nodePos = requireLookedAtNetworkNode(ctx.getSource());
        long rate = LongArgumentType.getLong(ctx, "fePerTick");
        Long netId = runtime.withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(nodePos);
            if (net == null) {
                return null;
            }
            net.setDebugFeRatePerTick(rate);
            return net.getNetworkId();
        });
        if (netId == null) {
            ctx.getSource().sendFailure(Component.literal("Target node has no active network."));
            return 0;
        }
        if (rate == 0L) {
            ctx.getSource().sendSuccess(() -> Component.literal(
                    "§7Disabled constant debug FE input for Net #" + netId
            ), true);
        } else {
            ctx.getSource().sendSuccess(() -> Component.literal(
                    "§aSet constant debug FE input: §b" + rate + " FE/t §afor Net #" + netId
            ), true);
        }
        return 1;
    }

    private static int injectCoolant(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            ctx.getSource().sendFailure(Component.literal("Beyond Storage runtime is not active."));
            return 0;
        }
        NodePos nodePos = requireLookedAtNetworkNode(ctx.getSource());
        long amountMb = LongArgumentType.getLong(ctx, "amountMb");
        long coolantKey = runtime.getDielectricCoolantKey();

        long[] inserted = {0L};
        Long netId = runtime.withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(nodePos);
            if (net == null) {
                return null;
            }
            inserted[0] = net.getState().getStoragePool().insert(coolantKey, amountMb, false);
            return net.getNetworkId();
        });
        if (netId == null) {
            ctx.getSource().sendFailure(Component.literal("Target node has no active network."));
            return 0;
        }
        if (inserted[0] <= 0L) {
            ctx.getSource().sendFailure(Component.literal(
                    "Inserted 0 mB (is a fluid drive with free capacity mounted?)."));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(
                "§aInjected: §b" + inserted[0] + "/" + amountMb + " mB dielectric_coolant §ainto Net #" + netId), true);
        return 1;
    }

    private static int injectItem(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            ctx.getSource().sendFailure(Component.literal("Beyond Storage runtime is not active."));
            return 0;
        }
        Identifier itemId = IdentifierArgument.getId(ctx, "itemId");
        if (!BuiltInRegistries.ITEM.containsKey(itemId) || BuiltInRegistries.ITEM.getValue(itemId) == Items.AIR) {
            ctx.getSource().sendFailure(Component.literal("Unknown item ID: " + itemId));
            return 0;
        }
        NodePos nodePos = requireLookedAtNetworkNode(ctx.getSource());
        long count = LongArgumentType.getLong(ctx, "count");
        long itemKey = runtime.getVariantRegistry().internPlainItem(itemId);

        long[] inserted = {0L};
        Long netId = runtime.withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(nodePos);
            if (net == null) {
                return null;
            }
            inserted[0] = net.getState().getStoragePool().insert(itemKey, count, false);
            return net.getNetworkId();
        });
        if (netId == null) {
            ctx.getSource().sendFailure(Component.literal("Target node has no active network."));
            return 0;
        }
        if (inserted[0] <= 0L) {
            ctx.getSource().sendFailure(Component.literal(
                    "Inserted 0 items (is an item drive with free capacity mounted?)."));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(
                "§aInjected: §b" + inserted[0] + "/" + count + "x " + itemId + " §ainto Net #" + netId), true);
        return 1;
    }

    private static int injectFluid(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            ctx.getSource().sendFailure(Component.literal("Beyond Storage runtime is not active."));
            return 0;
        }
        Identifier fluidId = IdentifierArgument.getId(ctx, "fluidId");
        if (!BuiltInRegistries.FLUID.containsKey(fluidId)) {
            ctx.getSource().sendFailure(Component.literal("Unknown fluid ID: " + fluidId));
            return 0;
        }
        Fluid fluid = BuiltInRegistries.FLUID.getValue(fluidId);
        if (fluid == Fluids.EMPTY) {
            ctx.getSource().sendFailure(Component.literal("Cannot inject empty fluid: " + fluidId));
            return 0;
        }
        NodePos nodePos = requireLookedAtNetworkNode(ctx.getSource());
        long amountMb = LongArgumentType.getLong(ctx, "amountMb");
        long fluidKey = runtime.getVariantRegistry().internPlainFluid(fluidId);

        long[] inserted = {0L};
        Long netId = runtime.withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(nodePos);
            if (net == null) {
                return null;
            }
            inserted[0] = net.getState().getStoragePool().insert(fluidKey, amountMb, false);
            return net.getNetworkId();
        });
        if (netId == null) {
            ctx.getSource().sendFailure(Component.literal("Target node has no active network."));
            return 0;
        }
        if (inserted[0] <= 0L) {
            ctx.getSource().sendFailure(Component.literal(
                    "Inserted 0 mB (is a fluid drive with free capacity mounted?)."));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(
                "§aInjected: §b" + inserted[0] + "/" + amountMb + " mB " + fluidId + " §ainto Net #" + netId), true);
        return 1;
    }

    private static int craftPlan(CommandContext<CommandSourceStack> ctx) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            ctx.getSource().sendFailure(Component.literal("Beyond Storage runtime is not active."));
            return 0;
        }
        Identifier itemId = IdentifierArgument.getId(ctx, "itemId");
        if (!BuiltInRegistries.ITEM.containsKey(itemId) || BuiltInRegistries.ITEM.getValue(itemId) == Items.AIR) {
            ctx.getSource().sendFailure(Component.literal("Unknown item ID: " + itemId));
            return 0;
        }
        long netId = resolveTargetNetworkId(ctx.getSource(), runtime);
        if (netId <= 0L) {
            ctx.getSource().sendFailure(Component.literal("Look at a network node (or ensure a single active network exists)."));
            return 0;
        }
        long amount = LongArgumentType.getLong(ctx, "amount");
        PlanRequestSnapshot snap = runtime.requestCraftPlan(netId, itemId, amount);
        if (snap.failed() || !snap.ready()) {
            ctx.getSource().sendFailure(Component.literal(
                    "Craft plan failed for " + amount + "x " + itemId
                            + " (status=" + snap.compileStatus()
                            + (snap.errorMessage() != null ? ", " + snap.errorMessage() : "") + ")"));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(
                "§b[CraftPlan] Net #" + netId + " §f" + amount + "x " + itemId
                        + " §7Nodes=" + snap.totalNodeCount()
                        + " (V=" + snap.virtualNodeCount() + ", E=" + snap.externalNodeCount() + ")"
                        + " Raw=" + snap.rawInputCount() + " Missing=" + snap.missingRawCount()
                        + " RAM=" + snap.totalRamMb() + "MB Cores=" + snap.peakCoresRequired()
                        + " FE=" + snap.totalFeCost()
                        + " Est=" + snap.estimatedTotalTicks() + "t"
                        + " Time=" + snap.compileTimeMs() + "ms"
                        + (snap.compiledFromPin() ? " §a[PINNED]" : "")
        ), false);
        return 1;
    }

    private static int craftStart(CommandContext<CommandSourceStack> ctx, boolean pin) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            ctx.getSource().sendFailure(Component.literal("Beyond Storage runtime is not active."));
            return 0;
        }
        Identifier itemId = IdentifierArgument.getId(ctx, "itemId");
        if (!BuiltInRegistries.ITEM.containsKey(itemId) || BuiltInRegistries.ITEM.getValue(itemId) == Items.AIR) {
            ctx.getSource().sendFailure(Component.literal("Unknown item ID: " + itemId));
            return 0;
        }
        long netId = resolveTargetNetworkId(ctx.getSource(), runtime);
        if (netId <= 0L) {
            ctx.getSource().sendFailure(Component.literal("Look at a network node (or ensure a single active network exists)."));
            return 0;
        }
        long amount = LongArgumentType.getLong(ctx, "amount");
        long jobId = runtime.startCraftJob(netId, itemId, amount, pin);
        if (jobId <= 0L) {
            ctx.getSource().sendFailure(Component.literal(
                    "Failed to start craft job for " + amount + "x " + itemId
                            + " (missing inputs/catalysts/GPU/RAM/cores or invalid recipe)."));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(
                "§aStarted craft job §f#" + jobId + " §aon Net #" + netId
                        + " for §b" + amount + "x " + itemId
                        + (pin ? " §a[PINNED]" : "")), true);
        return 1;
    }

    private static int craftJobs(CommandContext<CommandSourceStack> ctx) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            ctx.getSource().sendFailure(Component.literal("Beyond Storage runtime is not active."));
            return 0;
        }
        long netId = resolveTargetNetworkId(ctx.getSource(), runtime);
        if (netId <= 0L) {
            ctx.getSource().sendFailure(Component.literal("Look at a network node (or ensure a single active network exists)."));
            return 0;
        }
        List<BeyondStorageRuntimeManager.ActiveCraftJobSummary> jobs = runtime.getActiveCraftJobsSummary(netId);
        if (jobs.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal(
                    "§7No active crafting jobs on Net #" + netId + "."), false);
            return 1;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(
                "§b[CraftJobs] Net #" + netId + " active: §f" + jobs.size()), false);
        for (BeyondStorageRuntimeManager.ActiveCraftJobSummary job : jobs) {
            String statusLabel = switch (job.status()) {
                case JobStatus.RUNNING -> "§aRUNNING";
                case JobStatus.CHUNK_PAUSED -> "§eCHUNK_PAUSED";
                case JobStatus.POWER_PAUSED -> "§cPOWER_PAUSED";
                default -> "§7" + job.status();
            };
            ctx.getSource().sendSuccess(() -> Component.literal(
                    "  §f#" + job.jobId() + " " + statusLabel
                            + " §f" + job.targetId()
                            + " §7" + job.done() + "/" + job.total()
            ), false);
        }
        return jobs.size();
    }

    private static int craftCancel(CommandContext<CommandSourceStack> ctx) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            ctx.getSource().sendFailure(Component.literal("Beyond Storage runtime is not active."));
            return 0;
        }
        long netId = resolveTargetNetworkId(ctx.getSource(), runtime);
        if (netId <= 0L) {
            ctx.getSource().sendFailure(Component.literal("Look at a network node (or ensure a single active network exists)."));
            return 0;
        }
        long jobId = LongArgumentType.getLong(ctx, "jobId");
        boolean cancelled = runtime.cancelCraftingJob(netId, jobId);
        if (!cancelled) {
            ctx.getSource().sendFailure(Component.literal(
                    "Could not cancel job #" + jobId + " on Net #" + netId + " (not active)."));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(
                "§eCancelled craft job §f#" + jobId + " §eon Net #" + netId + " (escrow refunded)."), true);
        return 1;
    }

    private static long resolveTargetNetworkId(CommandSourceStack source, BeyondStorageRuntimeManager runtime) {
        NodePos looked = findLookedAtNetworkNode(source);
        if (looked != null) {
            long id = runtime.resolveNetworkIdAt(looked);
            if (id > 0L) {
                return id;
            }
        }
        List<NetworkTelemetrySnapshot> all = runtime.snapshotAllNetworks();
        return (all.size() == 1) ? all.getFirst().networkId() : 0L;
    }

    private static NodePos requireLookedAtNetworkNode(CommandSourceStack source) throws CommandSyntaxException {
        NodePos pos = findLookedAtNetworkNode(source);
        if (pos == null) {
            throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument().create();
        }
        return pos;
    }

    @Nullable
    private static NodePos findLookedAtNetworkNode(CommandSourceStack source) {
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            return null;
        }
        ServerLevel level = source.getLevel();
        HitResult hit = player.pick(INSPECT_RANGE, 0.0f, false);
        if (hit instanceof BlockHitResult blockHit) {
            BlockPos pos = blockHit.getBlockPos();
            if (level.getBlockState(pos).is(ModTags.Blocks.NETWORK_NODES)) {
                return NodePos.of(level.dimension(), pos);
            }
        }
        return null;
    }

    private static void printNetworkSummary(CommandSourceStack source, NetworkTelemetrySnapshot net) {
        source.sendSuccess(() -> Component.literal(
                "§bNet #" + net.networkId()
                        + " §7(Anchor #" + net.anchorRackId() + ") "
                        + "§fRacks=" + net.rackCount()
                        + " Nodes=" + net.nodeCount()
                        + " Ports=" + net.portsUsed() + "/" + net.portsProvided()
                        + " BW=" + net.bandwidthPerTick()
                        + " FE=" + net.feDemand() + " (" + (net.powered() ? "§aON" : "§cOFF") + "§f)"
                        + " UPS=" + net.storedFe() + "/" + net.upsCapacity()
                        + " Item=" + net.totalItemUsed() + "/" + net.totalItemCap()
                        + " Fluid=" + net.totalFluidUsed() + "/" + net.totalFluidCap() + "mB"
        ), false);
        for (RackTelemetrySnapshot rack : net.racks()) {
            String mode = switch (rack.coolingMode()) {
                case CoolingMode.FLUID -> "FLUID";
                case CoolingMode.AIR -> "AIR";
                default -> "OFF";
            };
            source.sendSuccess(() -> Component.literal(
                    "  §7Rack #" + rack.rackId()
                            + (rack.anchorHost() ? " §a[HOST]" : " [FOLLOWER]")
                            + " §f" + (rack.pos() != null ? rack.pos().toShortString() : "?")
                            + " U=" + rack.usedUnits() + "/16"
                            + " Mods=" + rack.moduleCount()
                            + " HU=" + rack.idleHeatHu() + "/" + rack.currentHeatHu() + "/" + rack.maxHeatHu()
                            + " Cool=" + rack.coolingCapacityHu() + "(" + mode + ")"
                            + " Eff=" + Math.round(rack.efficiency() * 100.0) + "%"
            ), false);
        }
    }
}

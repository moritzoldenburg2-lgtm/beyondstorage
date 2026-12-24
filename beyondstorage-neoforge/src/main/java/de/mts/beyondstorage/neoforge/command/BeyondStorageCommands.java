package de.mts.beyondstorage.neoforge.command;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.mts.beyondstorage.core.rack.CoolingMode;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.block.ServerRackBlock;
import de.mts.beyondstorage.neoforge.component.BladeHardwareComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.HardwareProfileValidator;
import de.mts.beyondstorage.neoforge.hardware.HardwareValidationResult;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.registry.ModItems;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.ManagedNetwork;
import de.mts.beyondstorage.neoforge.runtime.NetworkTelemetrySnapshot;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import de.mts.beyondstorage.neoforge.runtime.RackTelemetrySnapshot;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * Gamemaster debug and QA CLI ({@code /beyondstorage ...}) for testing valid server assemblies,
 * inspecting network/rack telemetry, injecting FE, and injecting {@code dielectric_coolant}.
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
                                            for (String p : List.of("storage", "compute", "gpu", "sxm", "blade")) {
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
            ctx.getSource().sendFailure(Component.literal("Beyond Storage Runtime ist nicht aktiv."));
            return 0;
        }

        Item serverItem;
        ServerHardwareComponent hw;
        switch (preset) {
            case "storage" -> {
                long itemPartId = runtime.allocatePartitionId();
                long fluidPartId = runtime.allocatePartitionId();
                runtime.runExclusiveBarrier(topo -> {
                    topo.registerPartition(new StoragePartition(itemPartId, ResourceKind.ITEM, 4_000L, 1, 2));
                    topo.registerPartition(new StoragePartition(fluidPartId, ResourceKind.FLUID, 16_000L, 1, 3));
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
                                new ServerHardwareComponent.DriveRef(id("item_drive_t1"), itemPartId),
                                new ServerHardwareComponent.DriveRef(id("fluid_drive_t2"), fluidPartId)
                        )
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
                        "Unbekanntes Preset '" + preset + "'. Erlaubt: storage, compute, gpu, sxm, blade"));
                return 0;
            }
        }

        HardwareLookup lookup = HardwareLookup.fromRegistry(ctx.getSource().registryAccess());
        HardwareValidationResult validation = HardwareProfileValidator.validate(hw, lookup, ScalingSnapshot.fromServerConfig());
        if (!validation.valid()) {
            ctx.getSource().sendFailure(Component.literal(
                    "Demo-Server '" + preset + "' ist nicht valide: " + validation.issues()));
            return 0;
        }

        ItemStack stack = new ItemStack(serverItem);
        stack.set(ModDataComponents.SERVER_HARDWARE.get(), hw);
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
        ctx.getSource().sendSuccess(() -> Component.literal(
                "§aDemo-Server erhalten: §f" + preset + " (" + validation.profile().orElseThrow().heightU() + "U)"), true);
        return 1;
    }

    private static int inspect(CommandContext<CommandSourceStack> ctx) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            ctx.getSource().sendFailure(Component.literal("Beyond Storage Runtime ist nicht aktiv."));
            return 0;
        }

        NodePos lookedRack = findLookedAtRack(ctx.getSource());
        if (lookedRack != null) {
            NetworkTelemetrySnapshot net = runtime.snapshotNetworkAt(lookedRack);
            if (net == null) {
                ctx.getSource().sendFailure(Component.literal("Anvisiertes Rack gehört zu keinem aktiven Netzwerk."));
                return 0;
            }
            printNetworkSummary(ctx.getSource(), net);
            return 1;
        }

        List<NetworkTelemetrySnapshot> all = runtime.snapshotAllNetworks();
        if (all.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal("§7Keine aktiven Beyond-Storage-Netzwerke."), false);
            return 1;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("§b[BeyondStorage] Aktive Netzwerke: §f" + all.size()), false);
        for (NetworkTelemetrySnapshot net : all) {
            printNetworkSummary(ctx.getSource(), net);
        }
        return all.size();
    }

    private static int injectFe(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            ctx.getSource().sendFailure(Component.literal("Beyond Storage Runtime ist nicht aktiv."));
            return 0;
        }
        NodePos rackPos = requireLookedAtRack(ctx.getSource());
        long amount = LongArgumentType.getLong(ctx, "amount");
        long[] upsStats = new long[3]; // [upsDelta, storedFe, totalCapacityFe]
        Long netId = runtime.withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(rackPos);
            if (net == null) {
                return null;
            }
            upsStats[0] = net.injectFeAndChargeUps(amount);
            upsStats[1] = net.getState().getPowerGrid().getStoredFe();
            upsStats[2] = net.getState().getTotalUpsCapacityFe();
            return net.getNetworkId();
        });
        if (netId == null) {
            ctx.getSource().sendFailure(Component.literal("Anvisiertes Rack hat kein aktives Netzwerk."));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(
                "§aEingespeist: §b" + amount + " FE §ain Netz #" + netId
                        + " §7(USV: §b" + upsStats[1] + "/" + upsStats[2] + " FE§7, +" + upsStats[0] + " FE)"
        ), true);
        return 1;
    }

    private static int setFeRate(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            ctx.getSource().sendFailure(Component.literal("Beyond Storage Runtime ist nicht aktiv."));
            return 0;
        }
        NodePos rackPos = requireLookedAtRack(ctx.getSource());
        long rate = LongArgumentType.getLong(ctx, "fePerTick");
        Long netId = runtime.withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(rackPos);
            if (net == null) {
                return null;
            }
            net.setDebugFeRatePerTick(rate);
            return net.getNetworkId();
        });
        if (netId == null) {
            ctx.getSource().sendFailure(Component.literal("Anvisiertes Rack hat kein aktives Netzwerk."));
            return 0;
        }
        if (rate == 0L) {
            ctx.getSource().sendSuccess(() -> Component.literal(
                    "§7Konstante Debug-Einspeisung deaktiviert für Netz #" + netId
            ), true);
        } else {
            ctx.getSource().sendSuccess(() -> Component.literal(
                    "§aKonstante Debug-Einspeisung gesetzt: §b" + rate + " FE/t §afür Netz #" + netId
            ), true);
        }
        return 1;
    }

    private static int injectCoolant(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            ctx.getSource().sendFailure(Component.literal("Beyond Storage Runtime ist nicht aktiv."));
            return 0;
        }
        NodePos rackPos = requireLookedAtRack(ctx.getSource());
        long amountMb = LongArgumentType.getLong(ctx, "amountMb");
        long coolantKey = runtime.getDielectricCoolantKey();

        long[] inserted = {0L};
        Long netId = runtime.withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(rackPos);
            if (net == null) {
                return null;
            }
            inserted[0] = net.getState().getStoragePool().insert(coolantKey, amountMb, false);
            return net.getNetworkId();
        });
        if (netId == null) {
            ctx.getSource().sendFailure(Component.literal("Anvisiertes Rack hat kein aktives Netzwerk."));
            return 0;
        }
        if (inserted[0] <= 0L) {
            ctx.getSource().sendFailure(Component.literal(
                    "0 mB eingefüllt (fehlt ein gemountetes fluid_drive mit freier Kapazität?)."));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(
                "§aEingefüllt: §b" + inserted[0] + "/" + amountMb + " mB dielectric_coolant §ain Netz #" + netId), true);
        return 1;
    }

    private static NodePos requireLookedAtRack(CommandSourceStack source) throws CommandSyntaxException {
        NodePos pos = findLookedAtRack(source);
        if (pos == null) {
            throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument().create();
        }
        return pos;
    }

    @Nullable
    private static NodePos findLookedAtRack(CommandSourceStack source) {
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            return null;
        }
        ServerLevel level = source.getLevel();
        HitResult hit = player.pick(INSPECT_RANGE, 0.0f, false);
        if (hit instanceof BlockHitResult blockHit) {
            BlockPos pos = blockHit.getBlockPos();
            if (level.getBlockState(pos).getBlock() instanceof ServerRackBlock) {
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

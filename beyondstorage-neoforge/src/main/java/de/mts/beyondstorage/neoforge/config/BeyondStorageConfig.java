package de.mts.beyondstorage.neoforge.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Server-side ModConfigSpec ({@code beyondstorage-server.toml}) exposing the 8 modpack balancing
 * parameters specified in the Beyond Storage design freeze.
 */
public final class BeyondStorageConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.BooleanValue ENABLE_SILICATE_ORE;
    public static final ModConfigSpec.DoubleValue DRIVE_CAPACITY_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue BANDWIDTH_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue FE_CONSUMPTION_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue HEAT_GENERATION_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue GCU_COST_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue VIRTUALIZATION_FE_MULTIPLIER;
    public static final ModConfigSpec.BooleanValue ALLOW_UNPROFILED_CLASS_C;
    public static final ModConfigSpec.BooleanValue ENABLE_TRAY_EMI_CHECK;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.push("worldgen");
        ENABLE_SILICATE_ORE = builder
                .comment("Enable natural Silicate Ore and Deepslate Silicate Ore world generation.")
                .define("enable_silicate_ore", true);
        builder.pop();

        builder.push("storage");
        DRIVE_CAPACITY_MULTIPLIER = builder
                .comment("Global multiplier applied to all item and fluid storage drive capacities.")
                .defineInRange("drive_capacity_multiplier", 1.0, 0.05, 1000.0);
        builder.pop();

        builder.push("network");
        BANDWIDTH_MULTIPLIER = builder
                .comment("Global multiplier applied to switch and network bandwidth pools.")
                .defineInRange("bandwidth_multiplier", 1.0, 0.05, 1000.0);
        builder.pop();

        builder.push("energy");
        FE_CONSUMPTION_MULTIPLIER = builder
                .comment("Global multiplier applied to FE energy consumption across racks and nodes.")
                .defineInRange("fe_consumption_multiplier", 1.0, 0.0, 1000.0);
        builder.pop();

        builder.push("thermals");
        HEAT_GENERATION_MULTIPLIER = builder
                .comment("Global multiplier applied to heat generation in HU. Set to 0.0 to disable thermals.")
                .defineInRange("heat_generation_multiplier", 1.0, 0.0, 100.0);
        builder.pop();

        builder.push("research");
        GCU_COST_MULTIPLIER = builder
                .comment("Global multiplier applied to GPU compute unit (GCU) research requirements.")
                .defineInRange("gcu_cost_multiplier", 1.0, 0.05, 1000.0);
        VIRTUALIZATION_FE_MULTIPLIER = builder
                .comment("Global multiplier applied to FE cost of virtualized emulated recipes.")
                .defineInRange("virtualization_fe_multiplier", 1.0, 0.0, 1000.0);
        ALLOW_UNPROFILED_CLASS_C = builder
                .comment("Allow unprofiled Class-C exotic stations to be researched without an adapter.")
                .define("allow_unprofiled_class_c", false);
        builder.pop();

        builder.push("cabling");
        ENABLE_TRAY_EMI_CHECK = builder
                .comment("Enable optional EMI penalty checks when 230V AC power shares a vertical column with sensitive copper strands in a cable tray.")
                .define("enable_tray_emi_check", false);
        builder.pop();

        SPEC = builder.build();
    }

    private BeyondStorageConfig() {
    }
}

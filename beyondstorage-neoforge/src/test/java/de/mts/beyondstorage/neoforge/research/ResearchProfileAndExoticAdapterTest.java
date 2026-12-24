package de.mts.beyondstorage.neoforge.research;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import de.mts.beyondstorage.core.compute.ComputePoolState;
import de.mts.beyondstorage.core.research.EmulationKernelSpec;
import de.mts.beyondstorage.core.research.KernelStatus;
import de.mts.beyondstorage.core.research.ResearchManager;
import de.mts.beyondstorage.core.research.ResearchStartResult;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.neoforge.api.ExoticTranslationResult;
import de.mts.beyondstorage.neoforge.data.research.ExoticCostDefinition;
import de.mts.beyondstorage.neoforge.data.research.ResearchProfileDefinition;
import de.mts.beyondstorage.neoforge.data.research.ResearchProfileResolver;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.research.exotic.ExoticCostAdapterRegistry;
import de.mts.beyondstorage.neoforge.research.exotic.FeConversionExoticAdapter;
import de.mts.beyondstorage.neoforge.research.exotic.SubstituteFluidExoticAdapter;
import de.mts.beyondstorage.neoforge.research.exotic.SubstituteItemExoticAdapter;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResearchProfileAndExoticAdapterTest {
    private static Identifier id(String namespace, String path) {
        return Identifier.fromNamespaceAndPath(namespace, path);
    }

    @Test
    void resolverAppliesSpecificityBlockOverRecipeTypeOverMod() {
        ResearchProfileDefinition modProfile = new ResearchProfileDefinition(
                Optional.empty(), Optional.empty(), Optional.of("mekanism"),
                true, 2, "B", 2, 10_000L, 2_000L, 100L, 1_024L, 2.5, 1.5, List.of(), Optional.empty()
        );
        ResearchProfileDefinition recipeTypeProfile = new ResearchProfileDefinition(
                Optional.empty(), Optional.of(id("mekanism", "enriching")), Optional.empty(),
                true, 2, "B", 3, 20_000L, 4_000L, 200L, 2_048L, 2.8, 1.65, List.of(), Optional.empty()
        );
        ResearchProfileDefinition blockProfile = new ResearchProfileDefinition(
                Optional.of(id("mekanism", "enrichment_chamber")), Optional.empty(), Optional.empty(),
                true, 2, "A", 4, 30_000L, 6_000L, 300L, 4_096L, 3.0, 1.85, List.of(), Optional.empty()
        );

        List<ResearchProfileDefinition> profiles = List.of(modProfile, recipeTypeProfile, blockProfile);

        assertEquals(blockProfile,
                ResearchProfileResolver.resolve(profiles, id("mekanism", "enrichment_chamber"), id("mekanism", "enriching"), "mekanism").orElseThrow());
        assertEquals(recipeTypeProfile,
                ResearchProfileResolver.resolve(profiles, id("mekanism", "other_block"), id("mekanism", "enriching"), "mekanism").orElseThrow());
        assertEquals(modProfile,
                ResearchProfileResolver.resolve(profiles, id("mekanism", "other_block"), id("mekanism", "other_recipe"), "mekanism").orElseThrow());
        assertTrue(ResearchProfileResolver.resolve(profiles, id("minecraft", "furnace"), id("minecraft", "smelting"), "minecraft").isEmpty());
    }

    @Test
    void builtInExoticAdaptersTranslateWithCeilRounding() {
        ExoticCostAdapterRegistry registry = ExoticCostAdapterRegistry.createDefault();
        assertEquals(3, registry.size());

        // 1. fe_conversion
        ExoticCostDefinition feDef = new ExoticCostDefinition(
                FeConversionExoticAdapter.ID, id("botania", "mana"),
                2.5, 1L, Optional.empty(), Optional.empty(), 0.0
        );
        ExoticTranslationResult feRes = registry.findSupportedAdapter(feDef).orElseThrow()
                .translateToCoreCosts(feDef, 3L);
        assertEquals(8L, feRes.additionalFe()); // ceil(2.5 * 3) = 8
        assertTrue(feRes.substituteResourceId().isEmpty());

        // 2. substitute_item
        ExoticCostDefinition itemDef = new ExoticCostDefinition(
                SubstituteItemExoticAdapter.ID, id("botania", "mana"),
                0.0, 100L, Optional.of(id("minecraft", "amethyst_shard")), Optional.empty(), 1.5
        );
        ExoticTranslationResult itemRes = registry.findSupportedAdapter(itemDef).orElseThrow()
                .translateToCoreCosts(itemDef, 201L);
        assertEquals(Optional.of(id("minecraft", "amethyst_shard")), itemRes.substituteResourceId());
        assertEquals(ResourceKind.ITEM, itemRes.substituteResourceKind());
        assertEquals(3L, itemRes.substituteAmount()); // ceil(201 / 100) = 3
        assertEquals(302L, itemRes.additionalFe());   // ceil(1.5 * 201) = 302

        // 3. substitute_fluid
        ExoticCostDefinition fluidDef = new ExoticCostDefinition(
                SubstituteFluidExoticAdapter.ID, id("thaumcraft", "vis"),
                0.0, 250L, Optional.empty(), Optional.of(id("beyondstorage", "doped_photonic_fluid")), 0.4
        );
        ExoticTranslationResult fluidRes = registry.findSupportedAdapter(fluidDef).orElseThrow()
                .translateToCoreCosts(fluidDef, 501L);
        assertEquals(Optional.of(id("beyondstorage", "doped_photonic_fluid")), fluidRes.substituteResourceId());
        assertEquals(ResourceKind.FLUID, fluidRes.substituteResourceKind());
        assertEquals(3L, fluidRes.substituteAmount()); // ceil(501 / 250) = 3
        assertEquals(201L, fluidRes.additionalFe());   // ceil(0.4 * 501) = 201
    }

    @Test
    void missingClassCAdapterBlocksAndSuspendsInCoreResearchManager() {
        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(16, 1, 0, 0, 16_384L, 2, 1_000L, 10_000L, 0);

        ExoticCostDefinition customDef = new ExoticCostDefinition(
                id("someaddon", "astral_adapter"),
                id("someaddon", "starlight"),
                10.0, 1L, Optional.empty(), Optional.empty(), 0.0
        );
        ResearchProfileDefinition classC = new ResearchProfileDefinition(
                Optional.of(id("someaddon", "star_altar")), Optional.empty(), Optional.empty(),
                true, 2, "C", 4, 1_000L, 500L, 100L, 512L, 3.5, 1.85, List.of(), Optional.of(customDef)
        );

        // Without adapter registered -> exoticAdapterAvailable = false -> BLOCKED_EXOTIC_NO_ADAPTER
        ExoticCostAdapterRegistry emptyAdapters = ExoticCostAdapterRegistry.createEmpty();
        EmulationKernelSpec blockedSpec = ResearchProfileResolver.toKernelSpec(
                (short) 99, classC, ScalingSnapshot.DEFAULT, emptyAdapters
        );
        assertFalse(blockedSpec.isExoticAdapterAvailable());

        ResearchManager manager = new ResearchManager();
        manager.registerKernel(blockedSpec);
        assertEquals(ResearchStartResult.BLOCKED_EXOTIC_NO_ADAPTER, manager.startHardwareAnalysis((short) 99, compute));

        // With fe_conversion adapter available -> allowed, researched, loaded!
        ExoticCostDefinition supportedDef = new ExoticCostDefinition(
                FeConversionExoticAdapter.ID,
                id("someaddon", "starlight"),
                10.0, 1L, Optional.empty(), Optional.empty(), 0.0
        );
        ResearchProfileDefinition classCSupported = new ResearchProfileDefinition(
                Optional.of(id("someaddon", "star_altar")), Optional.empty(), Optional.empty(),
                true, 2, "C", 4, 50L, 500L, 100L, 512L, 3.5, 1.85, List.of(), Optional.of(supportedDef)
        );
        EmulationKernelSpec allowedSpec = ResearchProfileResolver.toKernelSpec(
                (short) 99, classCSupported, ScalingSnapshot.DEFAULT, ExoticCostAdapterRegistry.SHARED
        );
        assertTrue(allowedSpec.isExoticAdapterAvailable());
        manager.applyConfigUpdate(allowedSpec, compute);
        assertEquals(ResearchStartResult.OK, manager.startHardwareAnalysis((short) 99, compute));
        assertTrue(manager.tick(compute, true));
        assertEquals(KernelStatus.LOADED, manager.getKernelStatus((short) 99));

        // Remove adapter via config reload -> existing loaded kernel transitions to SUSPENDED without losing research!
        manager.applyConfigUpdate(blockedSpec, compute);
        assertEquals(KernelStatus.SUSPENDED, manager.getKernelStatus((short) 99));
        assertTrue(manager.isKernelResearched((short) 99));
        assertEquals(0L, compute.getLoadedKernelRamMb());
    }

    @Test
    void researchProfileCodecParsesJsonCorrectly() {
        String json = """
                {
                  "target_block": "minecraft:furnace",
                  "virtualizable": true,
                  "stage": 1,
                  "energy_class": "A",
                  "complexity_tier": 1,
                  "required_gcu": 5000,
                  "ram_mb_resident": 256,
                  "fe_multiplier": 2.0,
                  "cpu_core_exponent": 1.0,
                  "exotic_cost": {
                    "adapter": "beyondstorage:fe_conversion",
                    "energy_key": "beyondstorage:none",
                    "fe_per_unit": 4.0
                  }
                }
                """;
        ResearchProfileDefinition def = ResearchProfileDefinition.CODEC
                .parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                .getOrThrow();
        assertEquals(Optional.of(id("minecraft", "furnace")), def.targetBlock());
        assertEquals(1, def.stage());
        assertEquals("A", def.energyClass());
        assertEquals(5_000L, def.requiredGcu());
        assertTrue(def.exoticCost().isPresent());
        assertEquals(4.0, def.exoticCost().get().fePerUnit());
    }
}

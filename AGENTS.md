# AGENTS.md — Beyond Storage

Guidelines for contributors and AI coding agents working in this repository.

## Project Overview & Current Phase
- **Name:** Beyond Storage (`beyondstorage`)
- **Target:** Minecraft `26.1.2` / NeoForge `26.1.2.130`
- **License:** MIT (`LICENSE`)
- **Group / Base Package:** `de.mts.beyondstorage`
- **Current Phase:** **Phase 3.0B2-B + Power Addon (`power_module_16u` & `power_module_creative_8u`) + Creative Benchmark Addon (`creative_item_pool` & `creative_item_drain`)** — Pure Java 25 domain foundation in `:beyondstorage-core` (`79/79` tests + 4 zero-allocation gates at `0 Bytes`), full Phase 3.0A/3.0B/3.0B1-A/3.0B1-B runtime & hardware overhaul (`210` items, `138` hardware defs, `30` drives, `7` controller/carrier cards, `5` front modules, `chassis_4u_storage_cluster`, `board_storage_backplane`, 103-slot `ServerBench`, `FrontModuleStitcher`, `toploader_drawer` proxy block, **11** menus/screens incl. `TopLoaderGridMenu`/`TopLoaderGridScreen` & `CreativeBenchmarkMenu`/`CreativeBenchmarkScreen`), Hotfix 3.0B2-A (canonical station/recipe/kernel ID allocation, GPU-scaled job ETA & reversible compression ring handling, Stage-2 research tier gating, `[PIN PLAN]`, `VIEW_STOCK_ONLY` search-includes-craftables, `TB` RAM formatting, 60-HDD SAS port accounting, `-13.0 px` KVM flip clearance, `TopLoaderRenderState` bezel codec + 8-tick retract queue, mirror-symmetric `server_rack_top.png`, calm dark `network_cable_collar.png`, `active_cooling_tower` heat exchanger & grille textures/models), Phase 3.0B2-B (3-column `384×240` `TerminalScreen` with `3×3` crafting grid, exact-match Auto-Refill `ACTION_TOGGLE_CRAFT_REFILL = 12`, bounded Shift-click batch crafting `MAX_BATCH_CRAFT_OPERATIONS = 64`, lossless evacuation `ACTION_CLEAR_CRAFTING_GRID = 11`, `MiniJobEntry` pull-delta, networked `server_bench` w/ `ServerBlueprint` & `ServerBenchBlueprintService`), Power Addon (`power_module_16u` 16U industrial UPS `1.024 GFE` / `2.048 MFE/t` IO + `power_module_creative_8u` 8U creative infinite power module w/ `0 HU`, no recipe, `LED_VIOLET` & violet/rose Col-5 atlas overlays, `creativePowered` payload & UI status), plus Creative Benchmark Addon (`creative_item_pool` infinite ingress source & `creative_item_drain` infinite egress void w/ `0` Switch-Ports & `0` FE/t, no recipes, allocation-free `ThroughputRingBuffer` & `CreativeBenchmarkEngine`, transaction-safe `BenchmarkCapabilityTracker`, `CreativeBenchmarkComponent`, `300×214` `CreativeBenchmarkScreen`, and `CreativeBenchmarkHudOverlay` look-at HUD), `en_us`/`de_de` + DataGen (`1,400` HashCache files, `19` gameplay blocks, `22` blockstates), and automated headless JUnit 5 audits in `:beyondstorage-neoforge` (`193/193` tests incl. `CreativeBenchmarkBlocksTest`, `TerminalCraftingGridTest`, `ServerBlueprintAndNetworkBenchTest`, `Hotfix30B2ATest`, `KvmAnimationSequenceTest`, `FrontModuleStitcherTest`, `TopLoaderGeometryTest`, `TopLoaderLogicAndFailSafeTest`, `DataGenAuditTest`, `TextureOverhaulAuditTest`, `HardwareProfileValidatorTest`, **272/272** total).

## Architecture & Module Boundaries
This repository is a strict two-module Gradle build:

- `:beyondstorage-core` (`de.mts.beyondstorage.core`)
  - Pure **Java 25** library with **zero** Minecraft, NeoForge, Mojang, or FML dependencies.
  - Unit-tested directly with **JUnit 5** (fast, headless, no game launch).
  - Protected by the `:beyondstorage-core:verifyCoreIsolation` Gradle task (wired into `check`), which inspects both resolved compile/runtime dependencies and Java source files.
- `:beyondstorage-neoforge` (`de.mts.beyondstorage.neoforge`)
  - NeoForge `26.1.2` integration layer using `net.neoforged.moddev` (`2.0.151`).
  - Depends on `project(':beyondstorage-core')` and bundles it via `jarJar`.
  - Contains `@Mod` entrypoint and `META-INF/neoforge.mods.toml`.

## Pinned Toolchain
- **Java:** `25` (`JavaLanguageVersion.of(25)`); JDK `21` is also required in CI/local environments because ModDevGradle `2.0.151`'s NeoFormRuntimeTask currently requests Java 21.
- **Gradle:** Always use the wrapper (`./gradlew`, Gradle 9.x).
- **Minecraft:** `26.1.2` (`[26.1.2]`)
- **NeoForge:** `26.1.2.130` (`[26.1.2,]`)
- **FML Loader Range:** `[4,]`
- **ModDevGradle:** `2.0.151`
- **JUnit:** `5.12.2`

## Verification Commands
Run these before finishing any change:
```bash
./gradlew :beyondstorage-core:verifyCoreIsolation
./gradlew :beyondstorage-core:test
./gradlew check
./gradlew build
```
In CI or headless environments without full source decompilation needs, `CI=true` enables ModDevGradle's fast non-recompilation pipeline automatically.

## Rules
1. **Never break core isolation:** Do not add `net.minecraft.*`, `net.neoforged.*`, `com.mojang.*`, `cpw.mods.*`, or `de.mts.beyondstorage.neoforge.*` imports, references, or dependencies to `beyondstorage-core`.
2. **Keep Gradle configuration-cache safe:** Custom Gradle tasks must declare typed `@Input` / `@InputFiles` properties wired via providers and never reference `project` or `configurations` inside `@TaskAction`.
3. **Keep `neoforge.mods.toml` in sync with `gradle.properties`:** All placeholders are expanded by Gradle's Groovy template engine during `processResources`. Never put `${...}` syntax inside comments in `neoforge.mods.toml`.
4. **Gradle 9 + JUnit 5:** Keep `testRuntimeOnly 'org.junit.platform:junit-platform-launcher'` in test-enabled modules.
5. **Zero-allocation hot-path:** Core storage, rack, network tick, SPSC bridge, compute, research, and crafting hot-paths (`StoragePartition`, `StoragePool`, `ResourceKey`, `ResourceKind`, `RackState`, `BandwidthPool`, `PowerGridState`, `ExtractorNode`, `RouterRuleSet`, `RouterCycleGuard`, `NetworkState`, `BridgeCommandRingBuffer`, `ComputePoolState`, `ResearchManager`, `PinnedPlanCache`, `ExternalGateRegistry`, `CraftingJobManager`) must perform **0 heap allocations** in steady state (verified by `ZeroAllocationStorageTest`, `ZeroAllocationNetworkTickTest`, `ZeroAllocationComputeAndRingBufferTest`, and `ZeroAllocationCraftingTest`).
6. **No rigid tier enums:** Parameterize drives/partitions with primitive numeric fields (`capacity`, `idleHeatHu`, `maxHeatHu`, `resourceKind`) instead of hard-coded tier enums.
7. **Respect Phase scope:** Keep `:beyondstorage-neoforge` scoped to the active phase (currently runtime bridge, `SavedData`, `ResourceVariantRegistry`, all 19 gameplay blocks: `server_rack`/`toploader_drawer` (proxy block w/ 0 ticker/item/recipe/loot, `TopLoaderLogic`)/`cooling_tower`/`active_cooling_tower`/`network_cable` (+ AE2-style `machine_gate` cable-bus attachments & `CableStatus` strip)/`condensate_extractor` (+ 4-pillar dynamic model)/`access_point`/`terminal`/`rack_terminal` (26-tick 3D KVM + delayed open)/`network_tablet` (roaming wireless terminal), `silica_matrix`/`silicon_stalactite`/`condensate_basin`, `wafer_press`, persistent `server_bench` (`ServerBenchBlockEntity` 103 slots incl. BEZEL slot 98 & FRONT slots 99..102, widened `ServerBenchScreen` w/ priority controls, `DriveStackingLogic` unbound=`64`/bound=`1`), `chassis_4u_storage_cluster`, `board_storage_backplane`, 30 drives (`hdd`/`sata_ssd`/`sas_ssd`/`nvme`), 5 front modules (`front_*` w/ `FrontModuleStitcher`), 7 controller/carrier cards (`card_hba_sata_8`, `card_hba_sas_16`/`32`, `card_nvme_expander_8`/`16`, `card_nvme_carrier_4`/`8`) + PCIe lane budgets, data-driven tooltips (`HardwareTooltipFormatter`, `HardwareTooltipHandler`), 10 cosmetic 3D bezel items (`#beyondstorage:server_bezels`, `BezelCatalog`, `RackBezelLogic`, `template_bezel_3d`), `research_bay`, `silicate_ore`/`deepslate_silicate_ore`, `creative_item_pool`/`creative_item_drain` (Creative throughput benchmark blocks, 0 Switch-Ports, 0 FE/t, no recipes), `256×128` `rack_modules` + `rack_modules_emissive`, `64×256` 4-frame `rack_front_modules` + `.mcmeta`, & `64×64` `toploader_drawer` atlases with aligned dynamic LEDs & 3D extruded bezels, 3D item models + `ServerBezelSelectProperty`, modular 16×16 2D texture overhaul (`datagen.texture.*` drawers + `TextureOverhaulAuditTest`), global UI design system, all **11** menus/screens (`ServerBench`, `ServerRack`, `TopLoaderGrid`, `ResearchBay`, `RouterConfig`, `MachineGate`, `CondensateExtractor`, `AccessPoint`, `WaferPress`, 4-tab `Terminal` w/ Crafting Request Modal & `TerminalAccessSource`, `CreativeBenchmark`), tab-driven pull-delta networking (`network.terminal.*`, `KvmOpenTerminalPayload`, `TopLoader*Payload`, `CreativeBenchmark*Payload`), `TopLoaderDrawerBlockEntityRenderer`, `TopLoaderClientOverlay`, `CreativeBenchmarkHudOverlay`, `ActiveCoolingTowerBlockEntityRenderer`, `AccessPointRangeRenderer`, `CableBusHighlightRenderer`, `CondensateBasinBlockEntityRenderer`, `WaferPressBlockEntityRenderer`, `ResearchBayBlockEntityRenderer`, debug CLI, and DataGen).
8. **Always commit and push after completing a task:** At the end of every completed and successfully verified task, phase, or hotfix, automatically stage all relevant project changes (excluding `build/`, `run/`, `.cache/`, `logs/`), commit them with a clear message, and push to `origin/main` — even when the user does not explicitly mention committing or pushing in the prompt.

# AGENTS.md — Beyond Storage

Guidelines for contributors and AI coding agents working in this repository.

## Project Overview & Current Phase
- **Name:** Beyond Storage (`beyondstorage`)
- **Target:** Minecraft `26.1.2` / NeoForge `26.1.2.130`
- **License:** MIT (`LICENSE`)
- **Group / Base Package:** `de.mts.beyondstorage`
- **Current Phase:** **Phase 3.0B (4-Tab Terminal UI, Crafting Request Modal & Unified Access)** — Pure Java 25 domain foundation in `:beyondstorage-core` (68/68 tests + 4 zero-allocation gates at `0 Bytes`, completely untouched in Phase 3.0B), full Phase 3.0A autocrafting runtime bridge + Overworld `SavedDataType` persistence (14 fields incl. optional `pinned_plans`, optional `processing_patterns` on `PersistedGateRecord`, and `kernelId >= 0` recipe binding persistence), plus complete Phase 3.0B unified terminal layer: `TerminalAccessSource` (`BLOCK_TERMINAL`, 26-tick `RACK_KVM`, roaming `WIRELESS_TABLET` w/ `evaluateWirelessRoaming`), tab-driven pull-delta payloads (`TerminalHeaderSnapshot`, `TerminalStorageDeltaPayload`, `TerminalComputeDeltaPayload`, `TerminalTopologyDeltaPayload`, `TerminalRecipesDeltaPayload`, `TerminalPlanPreviewPayload`, `TerminalActionPayload` v2 actions 1–9), `TerminalSearchFilter` (`@mod`, `#tag`, `$tooltip`, multi-token AND), 4-tab `TerminalMenu`/`TerminalScreen` (`STORAGE`, `COMPUTE & JOBS`, `TOPOLOGY`, `RECIPES & KERNELS`) w/ Zero-Frame-Formatting, Crafting Request Modal (`GuiGraphicsExtractor#nextStratum()`, debounce, `Pin plan in RAM`, missing-first table, `[START JOB]` gating), bounded 5-entry `recentJobs` history on `ManagedNetwork`, bandwidth-enforced item/fluid I/O w/ cross-subnet fallback via `SubnetAccessService`, `en_us`/`de_de` terminal keys (`1,209` generated files), all Phase 2.4D runtime/UI/DataGen features (`16` gameplay blocks, `19` blockstates, `179` items, `256×128` rack atlases, **9** menus/screens, **10** 3D bezels), and automated headless JUnit 5 audits in `:beyondstorage-neoforge` (146/146 tests incl. `TerminalSearchFilterTest`, `TerminalAccessAndPayloadCodecTest`, `SubnetAccessServiceTest`, `RecipeSyncAndBlacklistTest`, `ExternalCraftingDispatchTest`, `CraftingPersistenceAndShutdownTest`, `DataGenAuditTest`, `TextureOverhaulAuditTest`, **214/214** total).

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
7. **Respect Phase scope:** Keep `:beyondstorage-neoforge` scoped to the active phase (currently runtime bridge, `SavedData`, `ResourceVariantRegistry`, all 16 gameplay blocks: `server_rack`/`cooling_tower`/`active_cooling_tower`/`network_cable` (+ AE2-style `machine_gate` cable-bus attachments & `CableStatus` strip)/`condensate_extractor` (+ 4-pillar dynamic model)/`access_point`/`terminal`/`rack_terminal` (26-tick 3D KVM + delayed open)/`network_tablet` (roaming wireless terminal), `silica_matrix`/`silicon_stalactite`/`condensate_basin`, `wafer_press`, persistent `server_bench` (`ServerBenchBlockEntity` 99 slots incl. BEZEL slot 98, widened `ServerBenchScreen`, `DriveStackingLogic` unbound=`64`/bound=`1`), `card_sas_expander_24`/`48` + PCIe lane budgets, data-driven tooltips (`HardwareTooltipFormatter`, `HardwareTooltipHandler`), 10 cosmetic 3D bezel items (`#beyondstorage:server_bezels`, `BezelCatalog`, `RackBezelLogic`, `template_bezel_3d`), `research_bay`, `silicate_ore`/`deepslate_silicate_ore`, `256×128` `rack_modules` + `rack_modules_emissive` atlases with aligned dynamic LEDs & 3D extruded bezels, 3D item models + `ServerBezelSelectProperty`, modular 16×16 2D texture overhaul (`datagen.texture.*` drawers + `TextureOverhaulAuditTest`), global UI design system, all 9 menus/screens (`ServerBench`, `ServerRack`, `ResearchBay`, `RouterConfig`, `MachineGate`, `CondensateExtractor`, `AccessPoint`, `WaferPress`, 4-tab `Terminal` w/ Crafting Request Modal & `TerminalAccessSource`), tab-driven pull-delta networking (`network.terminal.*`, `KvmOpenTerminalPayload`), `ActiveCoolingTowerBlockEntityRenderer`, `AccessPointRangeRenderer`, `CableBusHighlightRenderer`, `CondensateBasinBlockEntityRenderer`, `WaferPressBlockEntityRenderer`, `ResearchBayBlockEntityRenderer`, debug CLI, and DataGen).
8. **Always commit and push after completing a task:** At the end of every completed and successfully verified task, phase, or hotfix, automatically stage all relevant project changes (excluding `build/`, `run/`, `.cache/`, `logs/`), commit them with a clear message, and push to `origin/main` — even when the user does not explicitly mention committing or pushing in the prompt.

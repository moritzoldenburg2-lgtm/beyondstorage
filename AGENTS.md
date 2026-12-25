# AGENTS.md — Beyond Storage

Guidelines for contributors and AI coding agents working in this repository.

## Project Overview & Current Phase
- **Name:** Beyond Storage (`beyondstorage`)
- **Target:** Minecraft `26.1.2` / NeoForge `26.1.2.130`
- **License:** MIT (`LICENSE`)
- **Group / Base Package:** `de.mts.beyondstorage`
- **Current Phase:** **Phase 2.4C-1.5 (Datengetriebene Hardware-Tooltips, PCIe-Lanes, Pure-Compute-Nodes, SAS-Expander & ServerBench-UI-Fixes)** — Pure Java 25 domain foundation in `:beyondstorage-core` (61/61 tests + 4 zero-allocation gates at `0 Bytes`, unchanged in 2.4C-1 & 2.4C-1.5; incl. `RackModuleKind.TERMINAL`, `RackModuleSpec.terminal(...)`, `StoragePool.forEachEntry(byte, EntryVisitor)`, `ResearchManager` snapshot getters, `RouterRuleSet` indexed getters, mutable `RouterLink.updateEndpoints`, and `NetworkState.researchBayCount`), plus Overworld `SavedDataType` persistence (14 fields incl. grouped optional `research_and_routing`), `ResourceVariantRegistry` (lossless `DataComponentPatch` storage with recursive key-sorted canonical JSON), `BeyondStorage-Worker` daemon thread coupled via lock-free `BridgeCommandRingBuffer`s (incl. `RESEARCH_STATE_CHANGED` & non-blocking `tickRouterFeBridge`), `NetworkTopologyService` (multi-gate-per-node `EnumMap<Direction, GateNodeMeta>`, automatic purging of rackless cable-only islands, symmetric `cooling_tower` blockade, `machine_gate` clamp-face isolation + reconnect on detach, `terminal` & `research_bay` port tracking, and rule-preserving `SUBNET_UPLINK` `RouterLink`s), tickless hollow `ServerRackBlock`/`ServerRackBlockEntity` (with 1U `rack_terminal` KVM console, static chunk-mesh states, `128×128` `rack_modules` + `rack_modules_emissive` atlases with Z-staggered bezel overlays, direct bezel mount/swap via `RackBezelLogic`, and 8-tick deploy/fold animation), `CoolingTowerBlock`, tickless 6-way `NetworkCableBlock`/`NetworkCableBlockEntity` (`CableStatus` continuous emissive `1.5 px` status strip, `NetworkCableDynamicModel`/`NetworkCableQuadBuilder`, `CablePartRaycast`, `CableBusHighlightRenderer`, AE2-style `MachineGateItem`/`MachineGateAttachment` buses with up to 6 buses per cable and `LoadedGateEndpoint`), 6-way `TerminalBlock`/`TerminalBlockEntity`, legacy `MachineGateBlock`/`MachineGateBlockEntity` compat (central 4-tick `Capabilities.Item`/`Fluid` transfer loop, `WHITELIST`/`BLACKLIST` Export-All mode, immediate status badge push, `GateFilterMatcher`, directional `RouterRuleSet` enforcement for `ITEM` & `FLUID`, `RouterCycleGuard`, `ExternalGateRegistry` chunk-load tracking), 4-slot `CondensateExtractorBlock`/`CondensateExtractorBlockEntity` (`ExtractorRecipeCatalog`, 4-pillar dynamic model, off-thread synthesis in unloaded chunks), 6-way `AccessPointBlock`/`AccessPointBlockEntity` (`AccessPointRegistry`, 15s cyan `AccessPointRangeRenderer`), `NetworkTabletItem` (Chebyshev roaming signal checks), Early-Game drip array (`silica_matrix`, `silicon_stalactite`, `condensate_basin`), `wafer_press` (4-stage plunger BER), persistent tickless `server_bench` (`ServerBenchBlock`, `ServerBenchBlockEntity` w/ 99 persisted slots incl. cosmetic `BEZEL` slot 98, `ServerBenchPersistenceLogic`, `ServerBenchEngine`, 98 HW slots, atomic server/blade/bezel unpack, paged `10×2` drive bays, `DRIVE_PARTITION` 11th data component, widened `388×252` `ServerBenchScreen` w/ wrapped localized compatibility errors, live PCIe lane/bay telemetry & optional local RAM warning), PCIe lane budgets & SAS expander cards (`card_sas_expander_24`/`48`, `requires_storage_controller`, pure-compute & single-CPU blade support), data-driven client tooltips (`HardwareTooltipFormatter` w/ `SocketBoardIndex` cache + `HardwareTooltipHandler`), 5 cosmetic bezel items (`bezel_proline`/`bezel_poweredge`/`bezel_thinksys`/`bezel_unifi_alu`/`bezel_obsidian_mesh`, `#beyondstorage:server_bezels`, `BezelCatalog`, `ServerHardwareComponent.bezelId`, `ServerBezelSelectProperty` & 3D item models for switches/router/cooling/power/hollow chassis/servers), `research_bay` (`ResearchBayBlock`, `ResearchBayBlockEntity`, `ResearchStationBridge`, `ResearchBayBlockEntityRenderer` w/ `ItemModelResolver` & cyan laser), `RouterConfigMenu`/`RouterConfigScreen` (Design-Freeze Screen 4 w/ directional `[V][T][C]` rules & FE bridge), global sharp-edged UI design system, **9** container menus/screens (`ServerBench`, `ServerRack`, `ResearchBay`, `RouterConfig`, `MachineGate`, `CondensateExtractor`, `AccessPoint`, `WaferPress`, and unified 3-tab `Terminal`) with 5-tick pull-delta networking, `/beyondstorage` debug CLI (`inject_item`/`inject_fluid`), DataGen (`109` hardware JSONs, `173` items, `128×128` rack atlases, 3D item models, 16×16 datacenter textures, `en_us`/`de_de`), and automated headless JUnit 5 audits in `:beyondstorage-neoforge` (97/97 tests, **158/158** total).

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
7. **Respect Phase scope:** Keep `:beyondstorage-neoforge` scoped to the active phase (currently runtime bridge, `SavedData`, `ResourceVariantRegistry`, all 15 gameplay blocks: `server_rack`/`cooling_tower`/`network_cable` (+ AE2-style `machine_gate` cable-bus attachments & `CableStatus` strip)/`condensate_extractor` (+ 4-pillar dynamic model)/`access_point`/`terminal`/`rack_terminal`/`network_tablet`, `silica_matrix`/`silicon_stalactite`/`condensate_basin`, `wafer_press`, persistent `server_bench` (`ServerBenchBlockEntity` 99 slots incl. BEZEL slot 98, widened `ServerBenchScreen`), `card_sas_expander_24`/`48` + PCIe lane budgets, data-driven tooltips (`HardwareTooltipFormatter`, `HardwareTooltipHandler`), 5 cosmetic bezel items (`#beyondstorage:server_bezels`, `BezelCatalog`, `RackBezelLogic`), `research_bay`, `silicate_ore`/`deepslate_silicate_ore`, `128×128` `rack_modules` + `rack_modules_emissive` atlases with Z-staggered bezels, 3D item models + `ServerBezelSelectProperty`, global UI design system, all 9 menus/screens (`ServerBench`, `ServerRack`, `ResearchBay`, `RouterConfig`, `MachineGate`, `CondensateExtractor`, `AccessPoint`, `WaferPress`, `Terminal`), pull-delta networking, `AccessPointRangeRenderer`, `CableBusHighlightRenderer`, `CondensateBasinBlockEntityRenderer`, `WaferPressBlockEntityRenderer`, `ResearchBayBlockEntityRenderer`, debug CLI, and DataGen).
8. **Always commit and push after completing a task:** At the end of every completed and successfully verified task, phase, or hotfix, automatically stage all relevant project changes (excluding `build/`, `run/`, `.cache/`, `logs/`), commit them with a clear message, and push to `origin/main` — even when the user does not explicitly mention committing or pushing in the prompt.

# AGENTS.md — Beyond Storage

Guidelines for contributors and AI coding agents working in this repository.

## Project Overview & Current Phase
- **Name:** Beyond Storage (`beyondstorage`)
- **Target:** Minecraft `26.1.2` / NeoForge `26.1.2.130`
- **License:** MIT (`LICENSE`)
- **Group / Base Package:** `de.mts.beyondstorage`
- **Current Phase:** **Phase 2.4D (Stackable Drives, Bezel Fix, 10 3D Bezels, Active Cooling Tower & 3D KVM Overhaul)** — Pure Java 25 domain foundation in `:beyondstorage-core` (62/62 tests + 4 zero-allocation gates at `0 Bytes`; incl. parameterized `RackState` cooling tower profile `setCoolingTowerProfile(...)`, `RackModuleKind.TERMINAL`, `RackModuleSpec.terminal(...)`, `StoragePool.forEachEntry(byte, EntryVisitor)`, `ResearchManager` snapshot getters, `RouterRuleSet` indexed getters, mutable `RouterLink.updateEndpoints`, and `NetworkState.researchBayCount`), plus Overworld `SavedDataType` persistence (14 fields incl. optional `tower_*` cooling profile fields & grouped optional `research_and_routing`), `ResourceVariantRegistry`, `BeyondStorage-Worker` daemon thread coupled via lock-free `BridgeCommandRingBuffer`s, `NetworkTopologyService`, tickless hollow `ServerRackBlock`/`ServerRackBlockEntity` (with overhauled 1U `rack_terminal` KVM console: `Z = 1.0 → -8.5 px` telescopic side rails, `0.8 px` keyboard tray, closed `12.4×8.6×0.9 px` display lid tilted to `105°`, 26-tick 2-phase `KvmAnimationLogic` + delayed `KvmOpenTerminalPayload`, `256×128` `rack_modules` + `rack_modules_emissive` atlases with aligned dynamic LED/UPS/compute overlays, 3D extruded bezels for all 10 `BezelCatalog` designs, and bezel-preserving Creative `partitionId` sanitizer), `CoolingTowerBlock` & upgraded hollow `ActiveCoolingTowerBlock`/`ActiveCoolingTowerBlockEntity` (`1,000 HU` Air / `2,000 HU` Fluid @ `300 mB / 20t` / `320 FE/t`, distance-culled 48-block `ActiveCoolingTowerBlockEntityRenderer` 6-blade 3D rotor), tickless 6-way `NetworkCableBlock`/`NetworkCableBlockEntity` (+ AE2-style `MachineGateItem`/`MachineGateAttachment`), `TerminalBlock`, legacy `MachineGateBlock`, `CondensateExtractorBlock`, `AccessPointBlock`, `NetworkTabletItem`, Early-Game drip array (`silica_matrix`, `silicon_stalactite`, `condensate_basin`), `wafer_press`, persistent tickless `server_bench` (`99` slots incl. BEZEL slot `98`, drive bay slots enforcing `maxStackSize = 1`, `DriveStackingLogic` unbound=`64` / bound=`1`), PCIe lane budgets & SAS expander cards (`card_sas_expander_24`/`48`), data-driven client tooltips (`HardwareTooltipFormatter` + `HardwareTooltipHandler`), **10** cosmetic 3D bezel items (`#beyondstorage:server_bezels`, `template_bezel_3d`, `4×10 = 40` server bezel variants), modular 16×16 2D texture overhaul (`39` legacy/3D flat exclusions, `126` active `layer0` 2D PNGs, `32` 3D item textures incl. `11` unique `server_front_*.png`), `research_bay`, `RouterConfigMenu`/`RouterConfigScreen`, global sharp-edged UI design system, **9** container menus/screens, `/beyondstorage` debug CLI, DataGen (`16` gameplay blocks, `19` blockstates, `179` items, `1,209` generated files, `256×128` rack atlases, `en_us`/`de_de`), and automated headless JUnit 5 audits in `:beyondstorage-neoforge` (115/115 tests incl. `DriveStackingSafetyTest`, `MultiServerBezelRegressionTest`, `KvmAnimationSequenceTest`, `DataGenAuditTest`, `TextureOverhaulAuditTest`, **177/177** total).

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
7. **Respect Phase scope:** Keep `:beyondstorage-neoforge` scoped to the active phase (currently runtime bridge, `SavedData`, `ResourceVariantRegistry`, all 16 gameplay blocks: `server_rack`/`cooling_tower`/`active_cooling_tower`/`network_cable` (+ AE2-style `machine_gate` cable-bus attachments & `CableStatus` strip)/`condensate_extractor` (+ 4-pillar dynamic model)/`access_point`/`terminal`/`rack_terminal` (26-tick 3D KVM + delayed open)/`network_tablet`, `silica_matrix`/`silicon_stalactite`/`condensate_basin`, `wafer_press`, persistent `server_bench` (`ServerBenchBlockEntity` 99 slots incl. BEZEL slot 98, widened `ServerBenchScreen`, `DriveStackingLogic` unbound=`64`/bound=`1`), `card_sas_expander_24`/`48` + PCIe lane budgets, data-driven tooltips (`HardwareTooltipFormatter`, `HardwareTooltipHandler`), 10 cosmetic 3D bezel items (`#beyondstorage:server_bezels`, `BezelCatalog`, `RackBezelLogic`, `template_bezel_3d`), `research_bay`, `silicate_ore`/`deepslate_silicate_ore`, `256×128` `rack_modules` + `rack_modules_emissive` atlases with aligned dynamic LEDs & 3D extruded bezels, 3D item models + `ServerBezelSelectProperty`, modular 16×16 2D texture overhaul (`datagen.texture.*` drawers + `TextureOverhaulAuditTest`), global UI design system, all 9 menus/screens (`ServerBench`, `ServerRack`, `ResearchBay`, `RouterConfig`, `MachineGate`, `CondensateExtractor`, `AccessPoint`, `WaferPress`, `Terminal`), pull-delta networking (`KvmOpenTerminalPayload`), `ActiveCoolingTowerBlockEntityRenderer`, `AccessPointRangeRenderer`, `CableBusHighlightRenderer`, `CondensateBasinBlockEntityRenderer`, `WaferPressBlockEntityRenderer`, `ResearchBayBlockEntityRenderer`, debug CLI, and DataGen).
8. **Always commit and push after completing a task:** At the end of every completed and successfully verified task, phase, or hotfix, automatically stage all relevant project changes (excluding `build/`, `run/`, `.cache/`, `logs/`), commit them with a clear message, and push to `origin/main` — even when the user does not explicitly mention committing or pushing in the prompt.

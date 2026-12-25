# AGENTS.md — Beyond Storage

Guidelines for contributors and AI coding agents working in this repository.

## Project Overview & Current Phase
- **Name:** Beyond Storage (`beyondstorage`)
- **Target:** Minecraft `26.1.2` / NeoForge `26.1.2.130`
- **License:** MIT (`LICENSE`)
- **Group / Base Package:** `de.mts.beyondstorage`
- **Current Phase:** **Overhaul 2.3B-1.6 (AE2-Kabel-Bus `machine_gate`, Durchgehende Emissive Kabel-Statusleiste, 16×16-Textur-Overhaul & Gametest-UI-Fixes)** — Pure Java 25 domain foundation in `:beyondstorage-core` (59/59 tests + 4 zero-allocation gates at `0 Bytes`, incl. `RackModuleKind.TERMINAL`, `RackModuleSpec.terminal(...)`, and `StoragePool.forEachEntry(byte, EntryVisitor)`), plus Overworld `SavedDataType` persistence (with optional peripheral & `terminals` codecs), `ResourceVariantRegistry` (lossless `DataComponentPatch` storage with recursive key-sorted canonical JSON), `BeyondStorage-Worker` daemon thread coupled via lock-free `BridgeCommandRingBuffer`s, `NetworkTopologyService` (multi-gate-per-node `EnumMap<Direction, GateNodeMeta>`, automatic purging of rackless cable-only islands, symmetric `cooling_tower` blockade, `machine_gate` clamp-face isolation + reconnect on detach, and `terminal` port tracking), tickless hollow `ServerRackBlock`/`ServerRackBlockEntity` (with 1U `rack_terminal` KVM console, static chunk-mesh states, and 8-tick deploy/fold animation), `CoolingTowerBlock`, tickless 6-way `NetworkCableBlock`/`NetworkCableBlockEntity` (`CableStatus` continuous emissive `1.5 px` status strip, `NetworkCableDynamicModel`/`NetworkCableQuadBuilder`, `CablePartRaycast`, `CableBusHighlightRenderer`, AE2-style `MachineGateItem`/`MachineGateAttachment` buses with up to 6 buses per cable and `LoadedGateEndpoint`), 6-way `TerminalBlock`/`TerminalBlockEntity`, legacy `MachineGateBlock`/`MachineGateBlockEntity` compat (central 4-tick `Capabilities.Item`/`Fluid` transfer loop, `WHITELIST`/`BLACKLIST` Export-All mode, immediate status badge push, `GateFilterMatcher`, `SUBNET_UPLINK` `RouterLink`s with `RouterCycleGuard`, `ExternalGateRegistry` chunk-load tracking), 4-slot `CondensateExtractorBlock`/`CondensateExtractorBlockEntity` (`ExtractorRecipeCatalog`, off-thread synthesis in unloaded chunks), 6-way `AccessPointBlock`/`AccessPointBlockEntity` (`AccessPointRegistry`, 15s cyan `AccessPointRangeRenderer`), `NetworkTabletItem` (Chebyshev roaming signal checks), global sharp-edged UI design system, 5 container menus/screens (`ServerRack`, `MachineGate`, `CondensateExtractor`, `AccessPoint`, and unified 3-tab `Terminal` shared by `terminal`, `rack_terminal`, and `network_tablet`) with 5-tick pull-delta networking, `/beyondstorage` debug CLI (`inject_item`/`inject_fluid`), DataGen (`107` hardware JSONs, `166` items, 16×16 datacenter texture overhaul), and automated headless JUnit 5 audits in `:beyondstorage-neoforge` (52/52 tests).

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
7. **Respect Phase scope:** Keep `:beyondstorage-neoforge` scoped to the active phase (currently runtime bridge, `SavedData`, `ResourceVariantRegistry`, `server_rack`/`cooling_tower`/`network_cable` (+ AE2-style `machine_gate` cable-bus attachments & `CableStatus` strip)/`condensate_extractor` (+ 4-pillar dynamic model)/`access_point`/`terminal`/`rack_terminal`/`network_tablet`, `silica_matrix`/`silicon_stalactite`/`condensate_basin`, `wafer_press`, global UI design system, their 6 menus/screens, pull-delta networking, `AccessPointRangeRenderer`, `CableBusHighlightRenderer`, `CondensateBasinBlockEntityRenderer`, `WaferPressBlockEntityRenderer`, debug CLI, and DataGen); Server Bench and Research Bay menus/BlockEntities arrive in subsequent phases.
8. **Always commit and push after completing a task:** At the end of every completed and successfully verified task, phase, or hotfix, automatically stage all relevant project changes (excluding `build/`, `run/`, `.cache/`, `logs/`), commit them with a clear message, and push to `origin/main` — even when the user does not explicitly mention committing or pushing in the prompt.

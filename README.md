# Beyond Storage

Modular high-scale storage network mod for **Minecraft 26.1.2 (NeoForge)**.

> **Status:** Phase 0 — Repository bootstrap, multi-module build foundation, Core-Isolation-Gate, smoke tests, and CI. No gameplay blocks, items, or storage engines are implemented yet.

## Toolchain & Version Pins

| Component | Version / Value |
| --- | --- |
| Project Name | `beyond-storage` |
| Mod ID | `beyondstorage` |
| Group / Base Package | `de.mts.beyondstorage` |
| Java Toolchain | `25` (`JavaLanguageVersion.of(25)`) |
| Gradle | `9.x` (via `./gradlew`) |
| Minecraft | `26.1.2` (`[26.1.2]`) |
| NeoForge | `26.1.2.130` (`[26.1.2,]`) |
| FML Loader Range | `[4,]` |
| ModDevGradle Plugin | `net.neoforged.moddev` `2.0.151` |
| Test Framework | JUnit 5 (`org.junit.jupiter:junit-jupiter`) |
| License | MIT |

## Module Structure

- **`beyondstorage-core/`** — Pure Java 25 core module with zero Minecraft/NeoForge/Mojang dependencies. Includes JUnit 5 smoke tests and the `:beyondstorage-core:verifyCoreIsolation` Gradle gate task.
- **`beyondstorage-neoforge/`** — NeoForge `26.1.2` adapter module containing the `@Mod` entrypoint and `META-INF/neoforge.mods.toml`. Bundles `:beyondstorage-core` via `jarJar`.

### Core-Isolation-Gate
The custom Gradle task `:beyondstorage-core:verifyCoreIsolation` runs automatically as part of `check`. It fails the build if:
- Any resolved compile or runtime dependency of `beyondstorage-core` matches `net.minecraft`, `net.neoforged`, `com.mojang`, `cpw.mods`, or `beyondstorage-neoforge`.
- Any Java source file in `beyondstorage-core/src` (outside comments) imports or references `net.minecraft.`, `net.neoforged.`, `com.mojang.`, `cpw.mods.`, or `de.mts.beyondstorage.neoforge.`.

## Build & Verification

Ensure **JDK 25** is active (`JAVA_HOME`). Note that ModDevGradle `2.0.151`'s NeoFormRuntimeTask also requires **JDK 21** to be available on the system.

```bash
# Run core isolation check
./gradlew :beyondstorage-core:verifyCoreIsolation

# Run core JUnit 5 tests
./gradlew :beyondstorage-core:test

# Run all checks across all modules
./gradlew check

# Build all artifacts (including NeoForge mod JAR with embedded core)
./gradlew build
```

## Development Runs (NeoForge)

```bash
./gradlew :beyondstorage-neoforge:runClient
./gradlew :beyondstorage-neoforge:runServer
./gradlew :beyondstorage-neoforge:runData
```

## License

Licensed under the [MIT License](LICENSE).

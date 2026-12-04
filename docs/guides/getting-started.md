---
title: Getting started
description: Set up a fresh clone, verify every local game input against its descriptor, and run verify-fast in under five minutes.
status: stable
since: 2.0
---

# Getting started

This guide walks from a fresh clone to a passing `verify-fast` check. Every external binary,
game JAR, mapping file and mod archive stays inside the gitignored `local/` tree and is verified
by descriptor hash before running.

## Prerequisites

Install these tools on `PATH` and run commands from the repository root:

- **JDK 21**: compiles and runs the harness, contracts and default gate (CI pins `21.0.12+8` in
  `quality/jdk-pins.properties`).
- **`tokei`**: code-line counter required by the default gate's size budgets (version pinned in
  `quality/tokei-pins.properties`).
- **Python 3.11+**: runs Pack Doctor (`tools/packdoctor/pack-doctor`) and the sensitivity suite.
- **Git**: repository history checks (`CommitPolicy`) need full commit history, not a shallow clone.

## 1. Run the static gate on a fresh clone

```bash
java -Xmx1g tools/contracts/Contracts.java check
java -Xmx1g tools/harness/Gate.java
java tools/harness/Gate.java install-hooks
```

`Gate.java` needs no Mojang JARs and starts zero game processes. It validates all <!-- worldline:value manifest.entries -->36<!-- /worldline:value --> PIN hashes
and `evidence/manifest.properties`, builds every module and adapter, checks documentation frontmatter
and link indexing, runs self-tests and `CrossCheck`, and checks bytecode proof ledgers against
committed files. `install-hooks` points `core.hooksPath` at `.githooks/`.

## 2. Supply `local/` inputs from your game copy

Worldline never distributes Mojang JARs, assets, decompiled sources, loader archives or third-party
mods; `Gate.java` fails if any `.jar`, `.zip`, `.class` or `.litemod` is tracked. Place user-supplied
inputs under `local/`:

| Local path | What goes here | Descriptor & how it is verified |
| --- | --- | --- |
| `local/artifacts/` | `minecraft-b1.7.3-{client,server}.jar` and `minecraft-1.2.5-{client,server}.jar` | Exact `expected.bytes`, `expected.sha1`, and `expected.sha256` in `artifacts/minecraft-{b1.7.3,1.2.5}-{client,server}.properties`; checked by `Gate.java --runtime` (`tools/harness/RuntimeCheck.java`) |
| `local/toolchains/retromcp-java/` | Cloned RetroMCP repository and built `build/libs/RetroMCP-CLI-all.jar` | Git `origin`, pinned `HEAD` SHA (`9ece383...`), and clean status in `artifacts/toolchains/retromcp.properties`; checked by `Bootstrap.java` and `RuntimeCheck.java` |
| `local/toolchains/fernflower-patched/` | Patched Fernflower build (`build/fernflower-patched-fp-assoc.jar`) | Upstream commit, patch SHA-256s (`tools/toolchains/fernflower-fp-{nan,assoc}.patch`), and output JAR bytes/SHA-256 in `artifacts/toolchains/fernflower.properties` |
| `local/toolchains/jdk8/` | Unpacked Eclipse Temurin `1.8.0_514-b01` (canonical game JDK) | `canonical.archive.sha256` and `java -version` build string in `artifacts/toolchains/game-jdk.properties`; selected with `WORLDLINE_TWIN_JAVA=local/toolchains/jdk8` |
| `local/toolchains/jre8/`, `gradle-9.5.1/`, `xvfb/` | Optional JRE 8 (legacy ModLoader launcher), Gradle `9.5.1` (StationAPI probe build), and private Xvfb binaries | Checked by `LegacyProfilerQualificationLauncher.java`, `BuildStationApiProbe.java`, and `ClientstepWindowDisplay.java` when those tools run |
| `local/workspaces/{b1.7.3,1.2.5}/` | RetroMCP decompiled/recompiled mapped twins (`conf/mappings.tiny`, `jars/`, `libraries/`, `minecraft/bin`, `minecraft_server/bin`) | Verified against official JAR hashes and `mappings/b1.7.3/retromcp-generated.properties` (`c170d1fd...`) via `WorkspaceBootstrap.java` and domain runners |
| `local/mappings/` | Public Ornithe (`calamus-intermediary-gen2`, `feather-gen2`, `nests-*`, `raven-*`, `sparrow-*`) and `nostalgia` JARs | `expected.bytes` and `expected.sha256` in `mappings/{b1.7.3,1.2.5}/*.properties`; downloaded and verified via `AcquireMappings.java` |
| `local/mods/<sha256>/<archive>` | Loader JARs/zips, first-party probe builds, and local third-party mod archives (one file per SHA-256 bucket) | `expected.bytes` and `expected.sha256` in `artifacts/loaders/*.properties`, `artifacts/mods/worldline-probe-*.properties`, or `local/artifacts/mods/<id>.properties` (`TEMPLATE.properties.example`); verified by `mods/probes/VerifyArtifacts.java` |
| `local/resources/` | User Beta 1.7.3 `newsound/` and `music/` folders for real-window sound runs (override path with `WORLDLINE_SOUND_RESOURCES`) | File-tree sorted path + SHA-256 manifest computed by `ClientstepWindowResources.java` |
| `local/jacoco/` | `org.jacoco.agent-0.8.12-runtime.jar` and `org.jacoco.cli-0.8.12-nodeps.jar` for optional coverage runs | Verified at runtime when `WORLDLINE_LOCKSTEP_COVERAGE=1` or `coverage` commands run |
| `local/pack-doctor/`, `local/evidence/`, `local/reports/` | Third-party modpacks, per-author reports, local mod PINs/configs/traces, and ModScan outputs | Strictly local; never tracked or committed |

Acquire and build the core vanilla setup in sequence:

```bash
# Official Mojang client and server JARs (checked by bytes, SHA-1, SHA-256)
java tools/artifacts/Acquire.java b1.7.3 all
java tools/artifacts/Acquire.java 1.2.5 all

# RetroMCP CLI + patched Fernflower + decompiled/recompiled b1.7.3 workspace
java tools/toolchains/Bootstrap.java workspace

# Public mappings needed for Ornithe twins, symbol graph, or era-delta
java tools/mappings/AcquireMappings.java mappings/b1.7.3/calamus-intermediary-gen2.properties mappings/1.2.5/calamus-intermediary-gen2.properties

# Verify loader archives placed under local/mods/<sha256>/ and build/check first-party probes
java mods/probes/VerifyArtifacts.java --only loaders
```

Note: `WorkspaceBootstrap.java` bootstraps `local/workspaces/b1.7.3`; decompile/prepare
`local/workspaces/1.2.5` with `local/toolchains/retromcp-java/build/libs/RetroMCP-CLI-all.jar` if
running 1.2.5 mapped-twin verification. Set `WORLDLINE_TWIN_JAVA=local/toolchains/jdk8` when
running or verifying entries whose PIN specifies `temurin-1.8.0_514-b01` (`artifacts/toolchains/game-jdk.properties`),
such as `evidence/1.2.5/vanilla/protocol/PIN`.

## 3. Check runtime inputs against descriptors

```bash
java -Xmx1g tools/harness/Gate.java --runtime
```

`--runtime` runs the full static gate plus `RuntimeCheck --required`, failing closed on any missing
or hash-mismatched JAR, dirty RetroMCP checkout or unpatched Fernflower build.

## 4. Run `verify-fast` in under five minutes

Full verification runs both twins twice per case (`4/4`). Day-to-day checks use `verify-fast`,
which runs the untouched official JAR once per case (`mode=fast`) and compares against the frozen
hash, preceded by a fail-closed canary whose hash has one altered digit. Fast mode refuses freeze,
seal, qualify, coverage and recording commands (see [Verifying changes quickly](verifying-changes-quickly.md)).

Limit concurrent game JVMs on a workstation with `WORLDLINE_LOCKSTEP_PARALLEL=2` and
`WORLDLINE_EXTERNAL_JOBS=2`:

```bash
# Preview which oracles Gate.java --changed selects since BASE
WORLDLINE_CHANGED_PLAN=1 java -Xmx1g tools/harness/Gate.java --changed

# Run the default static gate, canary, and verify-fast on affected oracles
WORLDLINE_LOCKSTEP_PARALLEL=2 WORLDLINE_EXTERNAL_JOBS=2 \
  java -Xmx1g tools/harness/Gate.java --changed

# Verify one fast server-simulation case against its frozen SHA-256
WORLDLINE_VERIFY=fast WORLDLINE_LOCKSTEP_CASE=world-only \
  java -Xmx1g tools/harness/Gate.java --server-lockstep verify

# Fast verify individual domains directly
WORLDLINE_LOCKSTEP_PARALLEL=2 WORLDLINE_VERIFY=fast java -Xmx1g tools/harness/Gate.java --server-lockstep verify
java -Xmx1g tools/harness/clientstep/ClientLockstep.java verify:basics --fast
java -Xmx1g tools/harness/terrain/TerrainOracle.java verify --fast
java -Xmx1g tools/harness/saves/SavesOracle.java verify --fast
java -Xmx1g tools/harness/wire/WireOracle.java verify --fast
WORLDLINE_TWIN_JAVA=local/toolchains/jdk8 \
  java -Xmx1g tools/harness/protocol125/Protocol29Oracle.java verify --fast
```

In the host measurement recorded in [Verifying changes quickly](verifying-changes-quickly.md),
a targeted change to `saves` completed `Gate.java --changed` in `86 s` wall time (`44 s` default
gate, `10 s` canary, `29 s` fast `saves` verifies). Single-suite fast runs take `14 s` (`clientstep`
`basics` + `mp-login`), `9 s` (`1.2.5` `saves`), `28 s`–`51 s` (`wire`), and `60 s`–`194 s` (`worldgen`).

## Next

- [Running the oracle](running-the-oracle.md): full `4/4` recorder runs and freezes.
- [Verifying changes quickly](verifying-changes-quickly.md): oracle input discovery, sensitivity runner and receipts.
- [Using Worldline for your mod](use-it-for-your-mod.md): Pack Doctor checkups, ModLoader/Forge/StationAPI/Ornithe testing, and scenario scripts.
- [Game JDK](../reference/game-jdk.md): canonical Temurin 8 vs JDK 21 rules.
